package dev.swipelab.agent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import dev.swipelab.agent.ai.LocalModel
import dev.swipelab.agent.ai.ModelStatus
import dev.swipelab.agent.data.HistoryEntry
import dev.swipelab.agent.data.HistoryStore
import dev.swipelab.agent.data.SettingsRepository
import dev.swipelab.agent.engine.ButtonCandidate
import dev.swipelab.agent.engine.ButtonMatcher
import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.engine.Judgment
import dev.swipelab.agent.engine.ProfileExtractor
import dev.swipelab.agent.model.AgentSettings
import dev.swipelab.agent.model.AppMode
import dev.swipelab.agent.model.PhotoNav
import dev.swipelab.agent.model.Profile
import dev.swipelab.agent.model.TargetApps
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * El agente.
 *
 * 1. Cualquier evento de accesibilidad agenda una revisión (con debounce).
 * 2. Si la ventana activa es una app con modo Asistente o Automático y se ve un perfil
 *    (nombre y edad), captura la pantalla: en automático, varias fotos (las va pasando).
 * 3. La IA local (Gemma, dentro del teléfono) mira las capturas y el texto, y lo compara
 *    con lo que escribiste que buscas. Responde ❤ o ✗ y el porqué.
 * 4. Muestra la tarjeta con la decisión. En automático toca ❤ o ✗: primero busca el botón
 *    por su nombre, luego usa los puntos calibrados y, si no hay, desliza la tarjeta.
 *    Después verifica que pasó al siguiente perfil; si no, reintenta una vez y se pausa.
 *
 * En las apps con modo Apagado (y en cualquier otra app) no lee ni captura nada.
 */
class SwipeAgentService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private lateinit var repo: SettingsRepository
    private lateinit var history: HistoryStore
    private lateinit var overlay: OverlayController

    private var lastSignature: String? = null
    private var lastProfileKey: String? = null
    private var lastActedKey: String? = null
    private var pendingAction: Runnable? = null
    private var busy = false

    private val attempts = HashMap<String, Int>()
    /** Decisiones ya tomadas por la IA, por perfil (nombre|edad). */
    private val judgments = object : LinkedHashMap<String, Judgment>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Judgment>?) = size > 60
    }

    private val evaluateRunnable = Runnable { evaluateNow() }

    private data class ScreenText(val lines: List<String>, val debug: List<String>)

    override fun onServiceConnected() {
        super.onServiceConnected()
        repo = SettingsRepository.get(this)
        history = HistoryStore.get(this)
        LocalModel.refresh(this)
        overlay = OverlayController(this) { AgentState.setPaused(!AgentState.paused.value) }
        AgentState.setConnected(true)

        scope.launch {
            AgentState.paused.collect { paused ->
                if (paused) cancelPendingAction() else lastActedKey = null
                lastSignature = null
                scheduleEvaluate()
            }
        }
        scope.launch { AgentState.calibrating.collect { scheduleEvaluate() } }
        scope.launch {
            var lastDescription = repo.current.description
            repo.settings.collect {
                // Si cambias lo que buscas, la IA vuelve a juzgar desde cero.
                if (it.description != lastDescription) {
                    lastDescription = it.description
                    judgments.clear()
                }
                lastSignature = null
                scheduleEvaluate()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName == null) return
        // También llegan eventos de nuestras propias ventanas flotantes (tarjeta, ⏸).
        // No se tratan aparte: evaluateNow() mira cuál es la ventana activa de verdad
        // y solo esconde la tarjeta si es nuestro panel.
        scheduleEvaluate()
    }

    private fun scheduleEvaluate(delayMs: Long = DEBOUNCE_MS) {
        handler.removeCallbacks(evaluateRunnable)
        handler.postDelayed(evaluateRunnable, delayMs)
    }

    // ---------------------------------------------------------------- evaluación

    private fun evaluateNow() {
        if (busy || !::overlay.isInitialized) return
        val f = repo.current
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()
        if (root == null || pkg == null || pkg == packageName) {
            hideOverlay()
            return
        }

        if (handleCalibration(pkg)) return

        val mode = f.modeFor(pkg)
        if (!f.agentEnabled || mode == AppMode.OFF) {
            hideOverlay()
            return
        }

        val screen = collectScreen(root)
        val profile = ProfileExtractor.extract(screen.lines)
        if (profile.ambiguous) {
            // Dos perfiles a la vez = la tarjeta se está animando. Esperamos a que termine.
            scheduleEvaluate(SETTLE_MS)
            return
        }
        if (!profile.looksLikeProfile) {
            hideOverlay()
            return
        }

        val auto = mode == AppMode.AUTO
        val paused = AgentState.paused.value
        val appLabel = TargetApps.label(pkg)

        val limitReached = f.maxActions > 0 && AgentState.stats.value.autoActions >= f.maxActions
        if (auto && limitReached && !paused) {
            AgentState.pauseWithNotice("Llegaste al límite de ${f.maxActions} acciones. Súbelo en el panel o reinicia la sesión.")
            return // el cambio de pausa vuelve a evaluar
        }

        val judgment = judgments[profile.key]
        if (judgment == null) {
            when {
                auto && paused -> showStatus("⏸ EN PAUSA", "Toca ▶ para seguir", appLabel, auto)
                !modelOnDisk() -> showStatus(
                    "⬇ FALTA LA IA", "Descárgala desde el panel de SwipeLab (una sola vez).", appLabel, auto,
                )
                else -> startAnalysis(pkg, profile, screen.lines, photos = if (auto) f.photosPerProfile else 1)
            }
            return
        }

        val signature = profile.key + "|" + judgment + "|" + f.hashCode() + "|" + paused
        if (signature != lastSignature) {
            lastSignature = signature
            render(judgment, appLabel, auto, paused, f)
            val isNew = profile.key != lastProfileKey
            lastProfileKey = profile.key
            AgentState.publish(LiveSnapshot(appLabel, screen.debug, profile, judgment, auto), isNew)
        }

        if (auto && !paused && judgment.decision != Decision.REVIEW && profile.key != lastActedKey) {
            lastActedKey = profile.key
            scheduleAction(judgment.decision, profile.key, pkg, f.actionDelayMs.toLong())
        }
    }

    private fun modelOnDisk(): Boolean = when (LocalModel.status.value) {
        is ModelStatus.Loaded, ModelStatus.Loading, ModelStatus.Ready -> true
        else -> LocalModel.isOnDisk(this)
    }

    private fun render(j: Judgment, appLabel: String, auto: Boolean, paused: Boolean, f: AgentSettings) {
        val badgeColor = when (j.decision) {
            Decision.LIKE -> "#2E7D32"
            Decision.NOPE -> "#C62828"
            Decision.REVIEW -> "#B26A00"
        }
        val seconds = "%.1f".format(f.actionDelayMs / 1000f)
        val footer = when {
            !auto -> "$appLabel · Asistente: tú decides"
            paused -> AgentState.notice.value?.let { "$appLabel · En pausa: $it" } ?: "$appLabel · En pausa"
            j.decision == Decision.REVIEW -> "$appLabel · Automático: la IA no está segura, decide tú"
            j.decision == Decision.LIKE -> "$appLabel · Automático: ❤ en $seconds s"
            else -> "$appLabel · Automático: ✗ en $seconds s"
        }
        overlay.show(j.decision.label, badgeColor, j.reason.ifEmpty { "Sin motivo" }, footer)
        overlay.setPauseButton(if (auto) paused else null)
    }

    private fun showStatus(badge: String, text: String, appLabel: String, auto: Boolean) {
        lastSignature = null
        overlay.show(badge, "#455A64", text, appLabel)
        overlay.setPauseButton(if (auto) AgentState.paused.value else null)
    }

    private fun hideOverlay() {
        lastSignature = null
        cancelPendingAction()
        if (::overlay.isInitialized) overlay.hide()
    }

    // ---------------------------------------------------------------- análisis con IA

    /**
     * Captura [photos] pantallazos del perfil (pasando las fotos), luego pide a la IA
     * que decida. Mientras tanto el agente no hace nada más ([busy]).
     */
    private fun startAnalysis(pkg: String, profile: Profile, initialLines: List<String>, photos: Int) {
        busy = true
        cancelPendingAction()
        val appLabel = TargetApps.label(pkg)
        val nav = TargetApps.find(pkg)?.photoNav ?: PhotoNav.SCROLL
        val shots = ArrayList<ByteArray>(photos)
        val lines = ArrayList(initialLines)
        var thumb: ByteArray? = null
        var scrolled = 0

        fun abort() {
            busy = false
            lastSignature = null
            scheduleEvaluate(SETTLE_MS)
        }

        fun judge() {
            overlay.setCaptureMode(false)
            overlay.show("🤖 PENSANDO…", "#455A64", "La IA está mirando ${shots.size} foto(s) de ${profile.name}", appLabel)
            AgentState.publish(LiveSnapshot(appLabel, lines, profile, null, true), countIt = false)
            val description = repo.current.description
            val text = lines.joinToString("\n")
            scope.launch {
                val j = try {
                    LocalModel.judge(this@SwipeAgentService, shots, description, text)
                } catch (t: Throwable) {
                    Log.w(TAG, "la IA falló", t)
                    Judgment(Decision.REVIEW, "La IA falló: ${t.message ?: t.javaClass.simpleName}")
                }
                judgments[profile.key] = j
                if (j.decision != Decision.REVIEW) {
                    history.add(
                        HistoryEntry(profile.name ?: "?", profile.age, appLabel, j.decision, j.reason, null, System.currentTimeMillis()),
                        thumb,
                    )
                }
                busy = false
                lastSignature = null
                scheduleEvaluate(0)
            }
        }

        fun scrollBackThenJudge() {
            val node = if (scrolled > 0) findVerticalScrollable(pkg) else null
            if (node == null || !scroll(node, down = false)) {
                judge()
                return
            }
            scrolled--
            handler.postDelayed({ scrollBackThenJudge() }, 250)
        }

        // Declarada antes porque capture() y next() se llaman entre sí.
        lateinit var next: (Int) -> Unit

        fun capture(i: Int) {
            overlay.show("🤖 MIRANDO", "#455A64", "Foto ${i + 1} de $photos · ${profile.name}", appLabel)
            overlay.setCaptureMode(true)
            handler.postDelayed({
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val bmp = result.hardwareBuffer.use { hb ->
                            Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        }
                        overlay.setCaptureMode(false)
                        if (bmp == null) return onFailure(-1)
                        shots += Screenshots.forAi(bmp)
                        if (i == 0) thumb = Screenshots.thumbnail(bmp)
                        bmp.recycle()
                        next(i + 1)
                    }

                    override fun onFailure(errorCode: Int) {
                        overlay.setCaptureMode(false)
                        Log.w(TAG, "captura falló: $errorCode")
                        if (shots.isEmpty()) {
                            judgments[profile.key] = Judgment(Decision.REVIEW, "No pude capturar la pantalla (error $errorCode)")
                            abort()
                        } else {
                            scrollBackThenJudge()
                        }
                    }
                })
            }, CAPTURE_HIDE_MS)
        }

        /** Pasa a la siguiente foto y la captura, o termina y juzga. */
        next = next@{ i ->
            if (i >= photos) {
                scrollBackThenJudge()
                return@next
            }
            val moved = when (nav) {
                PhotoNav.TAP_RIGHT -> tapAt(0.82f, 0.38f)
                PhotoNav.SCROLL -> findVerticalScrollable(pkg)?.let { scroll(it, down = true) }?.also { if (it) scrolled++ } ?: false
            }
            if (!moved) {
                scrollBackThenJudge()
                return@next
            }
            handler.postDelayed({
                val root = rootInActiveWindow
                if (root?.packageName?.toString() != pkg) {
                    abort()
                    return@postDelayed
                }
                val now = collectScreen(root).lines
                val p = ProfileExtractor.extract(now)
                if (p.looksLikeProfile && p.key != profile.key) {
                    // El toque cambió de perfil (o la app se movió): empezar de nuevo.
                    abort()
                    return@postDelayed
                }
                now.forEach { if (it !in lines) lines += it }
                capture(i)
            }, PHOTO_SETTLE_MS)
        }

        capture(0)
    }

    private fun tapAt(fx: Float, fy: Float): Boolean {
        val size = overlay.screenSize()
        val path = Path().apply { moveTo(fx * size.x, fy * size.y) }
        return dispatchGesture(
            GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build(),
            null, null,
        )
    }

    // ---------------------------------------------------------------- calibración

    /** @return true si la pantalla actual está ocupada por la calibración. */
    private fun handleCalibration(pkg: String): Boolean {
        val target = AgentState.calibrating.value
        if (target == null) {
            if (overlay.isCalibrating) overlay.removeCalibration()
            return false
        }
        if (target != pkg) {
            // Saliste de la app que estabas calibrando: se cancela.
            if (overlay.isCalibrating) {
                overlay.removeCalibration()
                AgentState.finishCalibration()
            }
            return false
        }
        if (!overlay.isCalibrating) {
            cancelPendingAction()
            overlay.startCalibration(
                appLabel = TargetApps.label(pkg),
                onDone = { points ->
                    repo.update { it.copy(taps = it.taps + (pkg to points)) }
                    AgentState.finishCalibration()
                },
                onCancel = { AgentState.finishCalibration() },
            )
        }
        return true
    }

    private fun findVerticalScrollable(pkg: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() != pkg) return null
        var best: AccessibilityNodeInfo? = null
        var bestScore = -1L
        val r = Rect()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_DEPTH) return
            if (node.isScrollable && node.isVisibleToUser) {
                val cls = node.className?.toString().orEmpty()
                val horizontal = cls.contains("ViewPager") ||
                    node.collectionInfo?.let { it.columnCount > 1 && it.rowCount <= 1 } == true
                if (!horizontal) {
                    node.getBoundsInScreen(r)
                    val area = r.width().toLong() * r.height()
                    val vertical = node.actionList.any { it.id == AccessibilityAction.ACTION_SCROLL_DOWN.id }
                    val score = area + if (vertical) 1_000_000_000L else 0L
                    if (score > bestScore) {
                        bestScore = score
                        best = node
                    }
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return best
    }

    private fun scroll(node: AccessibilityNodeInfo, down: Boolean): Boolean {
        val directional = if (down) AccessibilityAction.ACTION_SCROLL_DOWN else AccessibilityAction.ACTION_SCROLL_UP
        if (node.actionList.any { it.id == directional.id }) return node.performAction(directional.id)
        return node.performAction(
            if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
        )
    }

    // ---------------------------------------------------------------- acciones

    private fun scheduleAction(decision: Decision, key: String, pkg: String, delayMs: Long) {
        cancelPendingAction()
        val action = Runnable { performAction(decision, key, pkg) }
        pendingAction = action
        handler.postDelayed(action, delayMs)
    }

    private fun cancelPendingAction() {
        pendingAction?.let { handler.removeCallbacks(it) }
        pendingAction = null
    }

    private fun performAction(decision: Decision, key: String, pkg: String) {
        pendingAction = null
        val f = repo.current
        if (AgentState.paused.value || !f.agentEnabled || f.modeFor(pkg) != AppMode.AUTO) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        val now = ProfileExtractor.extract(collectScreen(root).lines)
        if (now.ambiguous) { // la tarjeta se está animando: reintentar en un momento
            scheduleAction(decision, key, pkg, SETTLE_MS)
            return
        }
        if (now.key != key) { // el perfil cambió mientras esperábamos: volver a evaluar
            lastActedKey = null
            scheduleEvaluate()
            return
        }

        val like = decision == Decision.LIKE
        val method = clickByName(root, like) ?: tapCalibrated(pkg, like, f) ?: swipeCard(like)
        AgentState.recordAutoAction(decision, method)
        lastSignature = null
        scheduleEvaluate(AFTER_ACTION_MS) // no esperar a que la app avise: leer el siguiente perfil
        handler.postDelayed({ verifyAdvanced(key, pkg) }, VERIFY_MS)
    }

    /** Si seguimos en el mismo perfil, la acción no funcionó: un reintento y luego pausa. */
    private fun verifyAdvanced(key: String, pkg: String) {
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg || currentKey(root) != key) {
            attempts.remove(key)
            scheduleEvaluate()
            return
        }
        val tries = (attempts[key] ?: 0) + 1
        attempts[key] = tries
        if (tries <= 1) {
            lastActedKey = null
            lastSignature = null
            scheduleEvaluate()
        } else {
            attempts.remove(key)
            AgentState.pauseWithNotice("no logré pasar de perfil. Calibra los botones de ${TargetApps.label(pkg)} en el panel.")
        }
    }

    private fun currentKey(root: AccessibilityNodeInfo): String {
        val lines = collectScreen(root).lines
        val p: Profile = ProfileExtractor.extract(lines)
        return p.key
    }

    private fun clickByName(root: AccessibilityNodeInfo, like: Boolean): String? {
        val size = overlay.screenSize()
        val found = ArrayList<Pair<ButtonCandidate, AccessibilityNodeInfo>>()
        val r = Rect()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_DEPTH) return
            if (node.isVisibleToUser) {
                val label = node.contentDescription?.toString() ?: node.text?.toString()
                if (!label.isNullOrBlank()) {
                    val clickable = clickableSelfOrAncestor(node)
                    if (clickable != null) {
                        clickable.getBoundsInScreen(r)
                        found += ButtonCandidate(
                            label.trim(),
                            r.exactCenterX() / size.x,
                            r.exactCenterY() / size.y,
                        ) to clickable
                    }
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        val pick = ButtonMatcher.pick(found.map { it.first }, like) ?: return null
        val node = found.first { it.first == pick }.second
        return if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "botón «${pick.label}»" else null
    }

    private fun clickableSelfOrAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        var hops = 0
        while (n != null && hops < 4) {
            if (n.isClickable) return n
            n = n.parent
            hops++
        }
        return null
    }

    private fun tapCalibrated(pkg: String, like: Boolean, f: AgentSettings): String? {
        val t = f.taps[pkg] ?: return null
        val size = overlay.screenSize()
        val x = (if (like) t.likeX else t.nopeX) * size.x
        val y = (if (like) t.likeY else t.nopeY) * size.y
        val path = Path().apply { moveTo(x, y) }
        val ok = dispatchGesture(
            GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(),
            null, null,
        )
        return if (ok) "toque calibrado" else null
    }

    private fun swipeCard(like: Boolean): String {
        val size = overlay.screenSize()
        val y = size.y * 0.42f
        val path = Path().apply {
            moveTo(size.x * 0.5f, y)
            lineTo(size.x * (if (like) 0.95f else 0.05f), y + size.y * 0.02f)
        }
        dispatchGesture(
            GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 280)).build(),
            null, null,
        )
        return if (like) "deslizar →" else "deslizar ←"
    }

    // ---------------------------------------------------------------- lectura de pantalla

    /**
     * Texto y contentDescription de los nodos visibles, en orden del árbol.
     * Si el id interno de una vista delata qué dato es (p. ej. "profile_smoking"),
     * se antepone una etiqueta ("Fumar") para que el extractor sepa a qué corresponde
     * un valor suelto como "De vez en cuando".
     */
    private fun collectScreen(root: AccessibilityNodeInfo): ScreenText {
        val lines = ArrayList<String>(64)
        val debug = ArrayList<String>(64)
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_DEPTH || lines.size > MAX_LINES) return
            if (!node.isVisibleToUser) return
            val id = node.viewIdResourceName?.substringAfter(":id/")?.lowercase().orEmpty()
            labelForId(id)?.let { lines += it }
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) lines += text
            if (desc.isNotEmpty() && desc != text) lines += desc
            if (text.isNotEmpty() || desc.isNotEmpty()) {
                val shown = listOf(text, desc).filter { it.isNotEmpty() }.distinct().joinToString(" | ")
                debug += if (id.isNotEmpty()) "$shown   ‹$id›" else shown
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return ScreenText(lines, debug)
    }

    private fun labelForId(id: String): String? = when {
        id.isEmpty() -> null
        Regex("smok|cigar|tabac").containsMatchIn(id) -> "Fumar"
        Regex("kid|child|hijo").containsMatchIn(id) -> "Hijos"
        Regex("drink|alcohol").containsMatchIn(id) -> "Beber"
        Regex("looking|intent|relationship_goal|dating_goal").containsMatchIn(id) -> "Busca"
        else -> null
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.destroy()
        LocalModel.release()
        AgentState.setConnected(false)
        super.onDestroy()
    }

    private companion object {
        const val TAG = "SwipeLab"
        const val DEBOUNCE_MS = 350L
        const val SETTLE_MS = 400L
        const val AFTER_ACTION_MS = 900L
        const val VERIFY_MS = 2500L
        /** Tiempo para que la tarjeta se vuelva transparente antes de capturar. */
        const val CAPTURE_HIDE_MS = 180L
        /** Tiempo para que la app muestre la foto siguiente. */
        const val PHOTO_SETTLE_MS = 650L
        const val MAX_DEPTH = 40
        const val MAX_LINES = 300
    }
}

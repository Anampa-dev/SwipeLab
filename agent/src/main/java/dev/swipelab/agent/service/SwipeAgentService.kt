package dev.swipelab.agent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import dev.swipelab.agent.data.FilterRepository
import dev.swipelab.agent.engine.ButtonCandidate
import dev.swipelab.agent.engine.ButtonMatcher
import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.engine.Evaluation
import dev.swipelab.agent.engine.ProfileExtractor
import dev.swipelab.agent.engine.RuleEngine
import dev.swipelab.agent.engine.Verdict
import dev.swipelab.agent.model.AppMode
import dev.swipelab.agent.model.Filters
import dev.swipelab.agent.model.Profile
import dev.swipelab.agent.model.TargetApps
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * El agente.
 *
 * 1. Cualquier evento de accesibilidad agenda una revisión (con debounce).
 * 2. Si la ventana activa es una app con modo Asistente o Automático, lee el texto visible.
 * 3. En automático, si faltan datos, desplaza el perfil para leerlo completo.
 * 4. Aplica tus filtros y muestra la tarjeta con el porqué.
 * 5. En automático toca ❤ o ✗: primero busca el botón por su nombre, luego usa los
 *    puntos calibrados y, si no hay, desliza la tarjeta. Después verifica que pasó
 *    al siguiente perfil; si no, reintenta una vez y si no, se pausa y avisa.
 *
 * En las apps con modo Apagado (y en cualquier otra app) no lee nada.
 */
class SwipeAgentService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private lateinit var repo: FilterRepository
    private lateinit var overlay: OverlayController

    private var lastSignature: String? = null
    private var lastProfileKey: String? = null
    private var lastActedKey: String? = null
    private var pendingAction: Runnable? = null
    private var busy = false

    private val attempts = HashMap<String, Int>()
    private val deepCache = object : LinkedHashMap<String, List<String>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > 30
    }

    private val evaluateRunnable = Runnable { evaluateNow() }

    private data class ScreenText(val lines: List<String>, val debug: List<String>)

    override fun onServiceConnected() {
        super.onServiceConnected()
        repo = FilterRepository.get(this)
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
        scope.launch { repo.filters.collect { lastSignature = null; scheduleEvaluate() } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) {
            // Nuestro propio panel o nuestras ventanas flotantes: no hay nada que leer.
            if (!overlay.isCalibrating && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                handler.removeCallbacks(evaluateRunnable)
                hideOverlay()
            }
            return
        }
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
        var profile = ProfileExtractor.extract(screen.lines)
        if (!profile.looksLikeProfile) {
            hideOverlay()
            return
        }
        deepCache[profile.key]?.let { cached -> profile = ProfileExtractor.extract(merge(cached, screen.lines)) }

        val evaluation = RuleEngine.evaluate(profile, f)
        val auto = mode == AppMode.AUTO
        val paused = AgentState.paused.value
        val appLabel = TargetApps.label(pkg)

        val missingData = evaluation.checks.any { it.verdict == Verdict.UNKNOWN }
        if (auto && !paused && f.deepRead && missingData && profile.key !in deepCache) {
            startDeepRead(pkg, profile.key, screen.lines, appLabel)
            return
        }

        val limitReached = f.maxActions > 0 && AgentState.stats.value.autoActions >= f.maxActions
        if (auto && limitReached && !paused) {
            AgentState.pauseWithNotice("Llegaste al límite de ${f.maxActions} acciones. Súbelo en el panel o reinicia la sesión.")
            return // el cambio de pausa vuelve a evaluar
        }

        val signature = profile.signature + "|" + f.hashCode() + "|" + paused
        if (signature != lastSignature) {
            lastSignature = signature
            render(evaluation, appLabel, auto, paused, f)
            val isNew = profile.key != lastProfileKey
            lastProfileKey = profile.key
            AgentState.publish(LiveSnapshot(appLabel, screen.debug, profile, evaluation, auto), isNew)
        }

        if (auto && !paused && evaluation.decision != Decision.REVIEW && profile.key != lastActedKey) {
            lastActedKey = profile.key
            scheduleAction(evaluation.decision, profile.key, pkg, f.actionDelayMs.toLong())
        }
    }

    private fun render(e: Evaluation, appLabel: String, auto: Boolean, paused: Boolean, f: Filters) {
        val (badgeColor, badgeText) = when (e.decision) {
            Decision.LIKE -> "#2E7D32" to "${e.decision.label} · ${e.score}%"
            Decision.NOPE -> "#C62828" to "${e.decision.label} · ${e.score}%"
            Decision.REVIEW -> "#B26A00" to e.decision.label
        }
        val seconds = "%.1f".format(f.actionDelayMs / 1000f)
        val footer = when {
            !auto -> "$appLabel · Asistente: tú decides"
            paused -> AgentState.notice.value?.let { "$appLabel · En pausa: $it" } ?: "$appLabel · En pausa"
            e.decision == Decision.REVIEW -> "$appLabel · Automático: faltan datos, decide tú"
            e.decision == Decision.LIKE -> "$appLabel · Automático: ❤ en $seconds s"
            else -> "$appLabel · Automático: ✗ en $seconds s"
        }
        overlay.show(badgeText, badgeColor, e.summary, footer)
        overlay.setPauseButton(if (auto) paused else null)
    }

    private fun hideOverlay() {
        lastSignature = null
        cancelPendingAction()
        if (::overlay.isInitialized) overlay.hide()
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

    // ---------------------------------------------------------------- lectura completa

    /** Desplaza el perfil hacia abajo para leer lo que no está a la vista y vuelve arriba. */
    private fun startDeepRead(pkg: String, key: String, initial: List<String>, appLabel: String) {
        busy = true
        cancelPendingAction()
        overlay.show("… LEYENDO", "#455A64", "Revisando el perfil completo", "$appLabel · Automático")
        val acc = ArrayList(initial)

        fun finish() {
            busy = false
            deepCache[key] = acc.toList()
            lastSignature = null
            scheduleEvaluate(SETTLE_MS)
        }

        fun scrollBack(remaining: Int) {
            val node = findVerticalScrollable(pkg)
            if (remaining <= 0 || node == null || !scroll(node, down = false)) {
                finish()
                return
            }
            handler.postDelayed({ scrollBack(remaining - 1) }, 250)
        }

        fun step(done: Int) {
            val node = findVerticalScrollable(pkg)
            if (done >= MAX_SCROLLS || node == null || !scroll(node, down = true)) {
                scrollBack(done + 1)
                return
            }
            handler.postDelayed({
                val root = rootInActiveWindow
                if (root?.packageName?.toString() != pkg) {
                    finish()
                    return@postDelayed
                }
                collectScreen(root).lines.forEach { if (it !in acc) acc += it }
                step(done + 1)
            }, 450)
        }

        step(0)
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
        if (currentKey(root) != key) return // el perfil cambió mientras esperábamos

        val like = decision == Decision.LIKE
        val method = clickByName(root, like) ?: tapCalibrated(pkg, like, f) ?: swipeCard(like)
        AgentState.recordAutoAction(decision, method)
        deepCache.remove(key)
        handler.postDelayed({ verifyAdvanced(key, pkg) }, VERIFY_MS)
    }

    /** Si seguimos en el mismo perfil, la acción no funcionó: un reintento y luego pausa. */
    private fun verifyAdvanced(key: String, pkg: String) {
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg || currentKey(root) != key) {
            attempts.remove(key)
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

    private fun tapCalibrated(pkg: String, like: Boolean, f: Filters): String? {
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

    private fun merge(cached: List<String>, current: List<String>): List<String> =
        cached + current.filter { it !in cached }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.destroy()
        AgentState.setConnected(false)
        super.onDestroy()
    }

    private companion object {
        const val DEBOUNCE_MS = 350L
        const val SETTLE_MS = 400L
        const val VERIFY_MS = 2500L
        const val MAX_SCROLLS = 3
        const val MAX_DEPTH = 40
        const val MAX_LINES = 300
    }
}

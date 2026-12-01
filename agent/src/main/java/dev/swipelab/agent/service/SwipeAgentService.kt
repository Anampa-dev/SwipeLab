package dev.swipelab.agent.service

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.swipelab.agent.data.FilterRepository
import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.engine.ProfileExtractor
import dev.swipelab.agent.engine.RuleEngine
import dev.swipelab.agent.model.TargetApps

/**
 * El agente.
 *
 * 1. Cualquier evento de accesibilidad agenda una revisión (con debounce).
 * 2. Si la ventana activa es una app habilitada, lee el texto visible.
 * 3. Extrae el perfil, aplica tus filtros y muestra la capa con el porqué.
 * 4. Solo en la app demo (y con el modo automático encendido) toca X o ❤.
 *    En apps reales nunca toca nada: solo sugiere.
 *
 * Para cualquier otra app solo mira el nombre del paquete para esconder la capa;
 * no lee su contenido.
 */
class SwipeAgentService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var repo: FilterRepository
    private lateinit var overlay: OverlayController

    private var lastSignature: String? = null
    private var lastProfileKey: String? = null
    private var lastActedKey: String? = null
    private var pendingAction: Runnable? = null

    private val evaluateRunnable = Runnable { evaluateNow() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        repo = FilterRepository.get(this)
        overlay = OverlayController(this)
        AgentState.setConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) { // nuestro propio panel: no tapar la configuración
            handler.removeCallbacks(evaluateRunnable)
            hideOverlay()
            return
        }
        handler.removeCallbacks(evaluateRunnable)
        handler.postDelayed(evaluateRunnable, DEBOUNCE_MS)
    }

    private fun evaluateNow() {
        val filters = repo.current
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()

        if (root == null || pkg == null || !filters.agentEnabled || pkg !in filters.enabledApps) {
            hideOverlay()
            return
        }

        val lines = collectLines(root)
        val profile = ProfileExtractor.extract(lines)
        if (!profile.looksLikeProfile) {
            hideOverlay()
            return
        }

        val evaluation = RuleEngine.evaluate(profile, filters)
        val autoMode = filters.autoInDemo && TargetApps.canAutoAct(pkg)
        val appLabel = TargetApps.label(pkg)

        val signature = profile.signature + "|" + filters.hashCode()
        if (signature != lastSignature) {
            lastSignature = signature
            overlay.show(evaluation, appLabel, autoMode, filters.actionDelayMs)
            val isNew = profile.key != lastProfileKey
            lastProfileKey = profile.key
            AgentState.publish(LiveSnapshot(appLabel, lines, profile, evaluation, autoMode), isNew)
        }

        if (autoMode && evaluation.decision != Decision.REVIEW && profile.key != lastActedKey) {
            lastActedKey = profile.key
            scheduleAction(evaluation.decision, profile.key, filters.actionDelayMs.toLong())
        }
    }

    private fun scheduleAction(decision: Decision, profileKey: String, delayMs: Long) {
        pendingAction?.let { handler.removeCallbacks(it) }
        val action = Runnable { performDemoAction(decision, profileKey) }
        pendingAction = action
        handler.postDelayed(action, delayMs)
    }

    /** Toca el botón de la app demo, solo si seguimos viendo el mismo perfil. */
    private fun performDemoAction(decision: Decision, profileKey: String) {
        val root = rootInActiveWindow ?: return
        if (!TargetApps.canAutoAct(root.packageName?.toString())) return
        if (!repo.current.autoInDemo || !repo.current.agentEnabled) return

        val stillSame = ProfileExtractor.extract(collectLines(root)).key == profileKey
        if (!stillSame) return

        val desc = if (decision == Decision.LIKE) TargetApps.DEMO_LIKE_DESC else TargetApps.DEMO_NOPE_DESC
        val button = findClickableByDescription(root, desc) ?: return
        if (button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            AgentState.recordAutoAction(decision)
        }
    }

    private fun hideOverlay() {
        lastSignature = null
        pendingAction?.let { handler.removeCallbacks(it) }
        if (::overlay.isInitialized) overlay.hide()
    }

    /** Texto y contentDescription de los nodos visibles, en orden del árbol. */
    private fun collectLines(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>(64)
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_DEPTH || out.size > MAX_LINES) return
            if (!node.isVisibleToUser) return
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) out += text
            if (desc.isNotEmpty() && desc != text) out += desc
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out
    }

    private fun findClickableByDescription(root: AccessibilityNodeInfo, desc: String): AccessibilityNodeInfo? {
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.contentDescription?.toString() == desc) return node
            for (i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
            return null
        }
        var node = find(root)
        while (node != null && !node.isClickable) node = node.parent
        return node
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.destroy()
        AgentState.setConnected(false)
        super.onDestroy()
    }

    private companion object {
        const val DEBOUNCE_MS = 350L
        const val MAX_DEPTH = 40
        const val MAX_LINES = 300
    }
}

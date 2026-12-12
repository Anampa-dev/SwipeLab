package dev.swipelab.agent.service

import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.engine.Judgment
import dev.swipelab.agent.model.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Último perfil leído por el agente (lo usa el panel para la sección de diagnóstico). */
data class LiveSnapshot(
    val appLabel: String,
    val lines: List<String>,
    val profile: Profile,
    /** null mientras la IA está mirando el perfil. */
    val judgment: Judgment?,
    val autoMode: Boolean,
    val at: Long = System.currentTimeMillis(),
)

data class SessionStats(
    val evaluated: Int = 0,
    val suggestedLike: Int = 0,
    val suggestedNope: Int = 0,
    val review: Int = 0,
    val autoLikes: Int = 0,
    val autoNopes: Int = 0,
    /** Cómo se hizo la última acción: botón, toque calibrado o deslizar. */
    val lastMethod: String? = null,
) {
    val autoActions: Int get() = autoLikes + autoNopes
}

/** Estado en memoria compartido entre el servicio y el panel (mismo proceso). */
object AgentState {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _last = MutableStateFlow<LiveSnapshot?>(null)
    val last: StateFlow<LiveSnapshot?> = _last.asStateFlow()

    private val _stats = MutableStateFlow(SessionStats())
    val stats: StateFlow<SessionStats> = _stats.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    /** Mensaje para el usuario cuando el automático se detuvo solo (límite, botones no encontrados). */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** App en la que se está calibrando la posición de los botones. */
    private val _calibrating = MutableStateFlow<String?>(null)
    val calibrating: StateFlow<String?> = _calibrating.asStateFlow()

    fun setConnected(value: Boolean) {
        _connected.value = value
    }

    fun setPaused(value: Boolean) {
        _paused.value = value
        if (!value) _notice.value = null
    }

    fun pauseWithNotice(message: String) {
        _notice.value = message
        _paused.value = true
    }

    fun requestCalibration(pkg: String) {
        _calibrating.value = pkg
    }

    fun finishCalibration() {
        _calibrating.value = null
    }

    fun publish(snapshot: LiveSnapshot, countIt: Boolean) {
        _last.value = snapshot
        val judgment = snapshot.judgment
        if (!countIt || judgment == null) return
        _stats.update {
            when (judgment.decision) {
                Decision.LIKE -> it.copy(evaluated = it.evaluated + 1, suggestedLike = it.suggestedLike + 1)
                Decision.NOPE -> it.copy(evaluated = it.evaluated + 1, suggestedNope = it.suggestedNope + 1)
                Decision.REVIEW -> it.copy(evaluated = it.evaluated + 1, review = it.review + 1)
            }
        }
    }

    fun recordAutoAction(decision: Decision, method: String) {
        _stats.update {
            when (decision) {
                Decision.LIKE -> it.copy(autoLikes = it.autoLikes + 1, lastMethod = method)
                Decision.NOPE -> it.copy(autoNopes = it.autoNopes + 1, lastMethod = method)
                Decision.REVIEW -> it
            }
        }
    }

    fun resetStats() {
        _stats.value = SessionStats()
        _notice.value = null
    }
}

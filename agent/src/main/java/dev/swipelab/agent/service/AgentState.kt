package dev.swipelab.agent.service

import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.engine.Evaluation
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
    val evaluation: Evaluation,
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
)

/** Estado en memoria compartido entre el servicio y el panel (mismo proceso). */
object AgentState {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _last = MutableStateFlow<LiveSnapshot?>(null)
    val last: StateFlow<LiveSnapshot?> = _last.asStateFlow()

    private val _stats = MutableStateFlow(SessionStats())
    val stats: StateFlow<SessionStats> = _stats.asStateFlow()

    fun setConnected(value: Boolean) {
        _connected.value = value
    }

    fun publish(snapshot: LiveSnapshot, isNewProfile: Boolean) {
        _last.value = snapshot
        if (!isNewProfile) return
        _stats.update {
            when (snapshot.evaluation.decision) {
                Decision.LIKE -> it.copy(evaluated = it.evaluated + 1, suggestedLike = it.suggestedLike + 1)
                Decision.NOPE -> it.copy(evaluated = it.evaluated + 1, suggestedNope = it.suggestedNope + 1)
                Decision.REVIEW -> it.copy(evaluated = it.evaluated + 1, review = it.review + 1)
            }
        }
    }

    fun recordAutoAction(decision: Decision) {
        _stats.update {
            when (decision) {
                Decision.LIKE -> it.copy(autoLikes = it.autoLikes + 1)
                Decision.NOPE -> it.copy(autoNopes = it.autoNopes + 1)
                Decision.REVIEW -> it
            }
        }
    }

    fun resetStats() {
        _stats.value = SessionStats()
    }
}

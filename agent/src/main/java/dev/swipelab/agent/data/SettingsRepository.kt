package dev.swipelab.agent.data

import android.content.Context
import dev.swipelab.agent.model.AgentSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fuente única de la configuración. El panel escribe, el servicio de accesibilidad
 * lee el valor actual en cada evaluación (mismo proceso, mismo singleton).
 */
class SettingsRepository private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("swipelab_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(AgentSettings.fromJson(prefs.getString(KEY, null)))
    val settings: StateFlow<AgentSettings> = _settings.asStateFlow()

    val current: AgentSettings get() = _settings.value

    fun update(change: (AgentSettings) -> AgentSettings) {
        val next = change(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit().putString(KEY, next.toJson()).apply()
    }

    companion object {
        private const val KEY = "settings_json"

        @Volatile
        private var instance: SettingsRepository? = null

        fun get(context: Context): SettingsRepository =
            instance ?: synchronized(this) {
                instance ?: SettingsRepository(context.applicationContext).also { instance = it }
            }
    }
}

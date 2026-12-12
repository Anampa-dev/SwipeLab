package dev.swipelab.agent.data

import android.content.Context
import dev.swipelab.agent.model.Filters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fuente única de la configuración. El panel escribe, el servicio de accesibilidad
 * lee el valor actual en cada evaluación (mismo proceso, mismo singleton).
 */
class FilterRepository private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("swipelab_filters", Context.MODE_PRIVATE)
    private val _filters = MutableStateFlow(Filters.fromJson(prefs.getString(KEY, null)))
    val filters: StateFlow<Filters> = _filters.asStateFlow()

    val current: Filters get() = _filters.value

    fun update(change: (Filters) -> Filters) {
        val next = change(_filters.value)
        if (next == _filters.value) return
        _filters.value = next
        prefs.edit().putString(KEY, next.toJson()).apply()
    }

    /** Restablece los filtros, pero conserva el modo de cada app y la calibración. */
    fun reset() = update { Filters(appModes = it.appModes, taps = it.taps, agentEnabled = it.agentEnabled) }

    companion object {
        private const val KEY = "filters_json"

        @Volatile
        private var instance: FilterRepository? = null

        fun get(context: Context): FilterRepository =
            instance ?: synchronized(this) {
                instance ?: FilterRepository(context.applicationContext).also { instance = it }
            }
    }
}

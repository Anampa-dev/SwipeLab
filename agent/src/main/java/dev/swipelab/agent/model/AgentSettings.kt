package dev.swipelab.agent.model

import org.json.JSONArray
import org.json.JSONObject

/** Cómo trabaja el agente en cada app. */
enum class AppMode(val label: String) {
    OFF("Apagado"), ASSIST("Asistente"), AUTO("Automático")
}

/** Posición de los botones ❤ y ✗ en pantalla, como fracción (0..1) del ancho y alto. */
data class TapPoints(val likeX: Float, val likeY: Float, val nopeX: Float, val nopeY: Float)

/**
 * Configuración del agente. Se guarda como JSON en SharedPreferences.
 *
 * Lo central es [description]: lo que buscas, en tus palabras. La IA local
 * mira las fotos y el texto de cada perfil y decide con eso.
 */
data class AgentSettings(
    val description: String = "",
    val agentEnabled: Boolean = true,
    val appModes: Map<String, AppMode> = TargetApps.defaultModes,
    val taps: Map<String, TapPoints> = emptyMap(),
    /** Fotos que se capturan por perfil (1..4). Más fotos = mejor juicio, más lento. */
    val photosPerProfile: Int = 3,
    /** Espera antes de tocar ❤ o ✗, después de que la IA decidió. */
    val actionDelayMs: Int = 1500,
    /** 0 = sin límite. Al llegar, el modo automático se pausa. */
    val maxActions: Int = 100,
) {
    fun modeFor(pkg: String?): AppMode = appModes[pkg] ?: AppMode.OFF

    fun toJson(): String = JSONObject().apply {
        put("description", description)
        put("agentEnabled", agentEnabled)
        put("appModes", JSONObject().apply { appModes.forEach { (k, v) -> put(k, v.name) } })
        put("taps", JSONObject().apply {
            taps.forEach { (k, t) ->
                put(k, JSONArray(listOf(t.likeX.toDouble(), t.likeY.toDouble(), t.nopeX.toDouble(), t.nopeY.toDouble())))
            }
        })
        put("photosPerProfile", photosPerProfile)
        put("actionDelayMs", actionDelayMs)
        put("maxActions", maxActions)
    }.toString()

    companion object {
        const val MAX_PHOTOS = 4

        fun fromJson(json: String?): AgentSettings {
            if (json.isNullOrBlank()) return AgentSettings()
            return try {
                val o = JSONObject(json)
                val d = AgentSettings()
                AgentSettings(
                    description = o.optString("description", d.description),
                    agentEnabled = o.optBoolean("agentEnabled", d.agentEnabled),
                    appModes = d.appModes + o.optJSONObject("appModes").entries { k, v ->
                        AppMode.entries.firstOrNull { it.name == v }?.let { k to it }
                    },
                    taps = o.optJSONObject("taps").entries { k, v ->
                        (v as? JSONArray)?.takeIf { it.length() == 4 }?.let {
                            k to TapPoints(
                                it.getDouble(0).toFloat(), it.getDouble(1).toFloat(),
                                it.getDouble(2).toFloat(), it.getDouble(3).toFloat(),
                            )
                        }
                    },
                    photosPerProfile = o.optInt("photosPerProfile", d.photosPerProfile).coerceIn(1, MAX_PHOTOS),
                    actionDelayMs = o.optInt("actionDelayMs", d.actionDelayMs),
                    maxActions = o.optInt("maxActions", d.maxActions),
                )
            } catch (e: Exception) {
                AgentSettings()
            }
        }
    }
}

private fun <T> JSONObject?.entries(map: (String, Any?) -> Pair<String, T>?): Map<String, T> {
    if (this == null) return emptyMap()
    val out = LinkedHashMap<String, T>()
    keys().forEach { k -> map(k, opt(k))?.let { (key, value) -> out[key] = value } }
    return out
}

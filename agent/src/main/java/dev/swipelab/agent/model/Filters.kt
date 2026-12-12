package dev.swipelab.agent.model

import org.json.JSONArray
import org.json.JSONObject

enum class Gender(val label: String) {
    MUJER("Mujer"), HOMBRE("Hombre"), NO_BINARIO("No binario")
}

/** Lo que el perfil dice sobre fumar. */
enum class Smoking(val label: String) {
    NUNCA("no fuma"), A_VECES("fuma a veces"), SI("fumador")
}

/** Lo que tú prefieres sobre fumar. */
enum class SmokingPref(val label: String) {
    INDIFERENTE("Me da igual"),
    NO_FUMA("Que no fume"),
    OCASIONAL_OK("Ocasional está bien"),
    FUMA("Que fume")
}

enum class LookingFor(val label: String) {
    SERIO("Algo serio"),
    CASUAL("Nada serio"),
    AMISTAD("Amistad"),
    NO_SABE("Aún no lo sabe")
}

enum class Kids(val label: String) { NO_TIENE("sin hijos"), TIENE("con hijos") }

enum class KidsPref(val label: String) {
    INDIFERENTE("Me da igual"), SIN_HIJOS("Sin hijos"), CON_HIJOS("Con hijos")
}

/** Qué hacer cuando un filtro está activo pero el perfil no muestra ese dato. */
enum class UnknownPolicy(val label: String) {
    REVISAR("Avisarme"), ACEPTAR("Contar como sí"), DESCARTAR("Contar como no")
}

/** Cómo trabaja el agente en cada app. */
enum class AppMode(val label: String) {
    OFF("Apagado"), ASSIST("Asistente"), AUTO("Automático")
}

/** Posición de los botones ❤ y ✗ en pantalla, como fracción (0..1) del ancho y alto. */
data class TapPoints(val likeX: Float, val likeY: Float, val nopeX: Float, val nopeY: Float)

/**
 * Configuración completa del agente. Se guarda como JSON en SharedPreferences.
 * Edad: 18..80, donde 80 significa "sin límite superior".
 */
data class Filters(
    val genders: Set<Gender> = emptySet(),
    val ageMin: Int = AGE_FLOOR,
    val ageMax: Int = AGE_CEIL,
    val maxDistanceKm: Int? = null,
    val cities: List<String> = emptyList(),
    val smoking: SmokingPref = SmokingPref.INDIFERENTE,
    val lookingFor: Set<LookingFor> = emptySet(),
    val kids: KidsPref = KidsPref.INDIFERENTE,
    val likeKeywords: List<String> = emptyList(),
    val blockKeywords: List<String> = emptyList(),
    val unknownPolicy: UnknownPolicy = UnknownPolicy.REVISAR,
    val agentEnabled: Boolean = true,
    val appModes: Map<String, AppMode> = TargetApps.defaultModes,
    val taps: Map<String, TapPoints> = emptyMap(),
    val actionDelayMs: Int = 1500,
    /** 0 = sin límite. Al llegar, el modo automático se pausa. */
    val maxActions: Int = 100,
    /** Desplazar el perfil para leer datos que no están a la vista. */
    val deepRead: Boolean = true,
) {
    val ageFilterActive: Boolean get() = ageMin > AGE_FLOOR || ageMax < AGE_CEIL
    val ageMaxLabel: String get() = if (ageMax >= AGE_CEIL) "$AGE_CEIL+" else "$ageMax"

    fun modeFor(pkg: String?): AppMode = appModes[pkg] ?: AppMode.OFF

    fun toJson(): String = JSONObject().apply {
        put("genders", JSONArray(genders.map { it.name }))
        put("ageMin", ageMin)
        put("ageMax", ageMax)
        put("maxDistanceKm", maxDistanceKm ?: -1)
        put("cities", JSONArray(cities))
        put("smoking", smoking.name)
        put("lookingFor", JSONArray(lookingFor.map { it.name }))
        put("kids", kids.name)
        put("likeKeywords", JSONArray(likeKeywords))
        put("blockKeywords", JSONArray(blockKeywords))
        put("unknownPolicy", unknownPolicy.name)
        put("agentEnabled", agentEnabled)
        put("appModes", JSONObject().apply { appModes.forEach { (k, v) -> put(k, v.name) } })
        put("taps", JSONObject().apply {
            taps.forEach { (k, t) ->
                put(k, JSONArray(listOf(t.likeX.toDouble(), t.likeY.toDouble(), t.nopeX.toDouble(), t.nopeY.toDouble())))
            }
        })
        put("actionDelayMs", actionDelayMs)
        put("maxActions", maxActions)
        put("deepRead", deepRead)
    }.toString()

    companion object {
        const val AGE_FLOOR = 18
        const val AGE_CEIL = 80

        fun fromJson(json: String?): Filters {
            if (json.isNullOrBlank()) return Filters()
            return try {
                val o = JSONObject(json)
                val d = Filters()
                Filters(
                    genders = o.optJSONArray("genders").strings().mapNotNull { enumOrNull<Gender>(it) }.toSet(),
                    ageMin = o.optInt("ageMin", d.ageMin),
                    ageMax = o.optInt("ageMax", d.ageMax),
                    maxDistanceKm = o.optInt("maxDistanceKm", -1).takeIf { it > 0 },
                    cities = o.optJSONArray("cities").strings(),
                    smoking = enumOrNull<SmokingPref>(o.optString("smoking")) ?: d.smoking,
                    lookingFor = o.optJSONArray("lookingFor").strings().mapNotNull { enumOrNull<LookingFor>(it) }.toSet(),
                    kids = enumOrNull<KidsPref>(o.optString("kids")) ?: d.kids,
                    likeKeywords = o.optJSONArray("likeKeywords").strings(),
                    blockKeywords = o.optJSONArray("blockKeywords").strings(),
                    unknownPolicy = enumOrNull<UnknownPolicy>(o.optString("unknownPolicy")) ?: d.unknownPolicy,
                    agentEnabled = o.optBoolean("agentEnabled", d.agentEnabled),
                    appModes = d.appModes + o.optJSONObject("appModes").entries { k, v ->
                        enumOrNull<AppMode>(v as? String)?.let { k to it }
                    },
                    taps = o.optJSONObject("taps").entries { k, v ->
                        (v as? JSONArray)?.takeIf { it.length() == 4 }?.let {
                            k to TapPoints(
                                it.getDouble(0).toFloat(), it.getDouble(1).toFloat(),
                                it.getDouble(2).toFloat(), it.getDouble(3).toFloat(),
                            )
                        }
                    },
                    actionDelayMs = o.optInt("actionDelayMs", d.actionDelayMs),
                    maxActions = o.optInt("maxActions", d.maxActions),
                    deepRead = o.optBoolean("deepRead", d.deepRead),
                )
            } catch (e: Exception) {
                Filters()
            }
        }
    }
}

private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

private fun <T> JSONObject?.entries(map: (String, Any?) -> Pair<String, T>?): Map<String, T> {
    if (this == null) return emptyMap()
    val out = LinkedHashMap<String, T>()
    keys().forEach { k -> map(k, opt(k))?.let { (key, value) -> out[key] = value } }
    return out
}

private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
    enumValues<T>().firstOrNull { it.name == name }

/** Texto separado por comas -> lista limpia. */
fun parseList(text: String): List<String> =
    text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

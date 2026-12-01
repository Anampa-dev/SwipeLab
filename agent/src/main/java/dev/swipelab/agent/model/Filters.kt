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
    val autoInDemo: Boolean = true,
    val actionDelayMs: Int = 1500,
    val enabledApps: Set<String> = TargetApps.all.map { it.pkg }.toSet(),
) {
    val ageFilterActive: Boolean get() = ageMin > AGE_FLOOR || ageMax < AGE_CEIL
    val ageMaxLabel: String get() = if (ageMax >= AGE_CEIL) "$AGE_CEIL+" else "$ageMax"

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
        put("autoInDemo", autoInDemo)
        put("actionDelayMs", actionDelayMs)
        put("enabledApps", JSONArray(enabledApps.toList()))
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
                    autoInDemo = o.optBoolean("autoInDemo", d.autoInDemo),
                    actionDelayMs = o.optInt("actionDelayMs", d.actionDelayMs),
                    enabledApps = o.optJSONArray("enabledApps")?.strings()?.toSet() ?: d.enabledApps,
                )
            } catch (e: Exception) {
                Filters()
            }
        }
    }
}

private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
    enumValues<T>().firstOrNull { it.name == name }

/** Texto separado por comas -> lista limpia. */
fun parseList(text: String): List<String> =
    text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

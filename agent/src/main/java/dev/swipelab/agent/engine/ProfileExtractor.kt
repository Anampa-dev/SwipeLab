package dev.swipelab.agent.engine

import dev.swipelab.agent.model.Gender
import dev.swipelab.agent.model.Kids
import dev.swipelab.agent.model.LookingFor
import dev.swipelab.agent.model.Profile
import dev.swipelab.agent.model.Smoking
import java.text.Normalizer

/**
 * Convierte las líneas de texto visibles en pantalla (text + contentDescription de cada
 * nodo, en orden del árbol) en un [Profile].
 *
 * Es genérico a propósito: busca patrones comunes en español e inglés
 * ("Ana, 27", "En Lima", "a 5 km", "Fuma: Nunca", "No tiene hijos"...).
 * Soporta el formato "etiqueta / valor" en dos nodos, típico cuando la app
 * muestra un ícono (🚬) con su descripción y al lado el valor ("De vez en cuando").
 */
object ProfileExtractor {

    // "Ana, 27"  /  "María José, 31"
    private val nameAge = Regex("""^\s*([\p{L}][\p{L} .'\-]{0,30}?)\s*,\s*(1[89]|[2-9]\d)\s*$""")
    // Nombre y edad en nodos separados: "Ana" + "27"
    private val nameOnly = Regex("""^[\p{Lu}][\p{L}.'\-]{1,20}(?:\s[\p{Lu}][\p{L}.'\-]{1,20})?$""")
    private val ageOnly = Regex("""^(1[89]|[2-9]\d)$""")

    // Se aplica sobre texto normalizado
    private val distance = Regex("""(\d+(?:[.,]\d+)?)\s*(km|kilometros|millas|miles|mi)\b""")

    // Se aplica sobre texto original (la mayúscula de la ciudad importa)
    private val city = Regex(
        """^(?:📍\s*)?(?i:vive en|vives en|lives in|living in|tambi[eé]n es de|from|en)\s+""" +
            """([\p{Lu}][\p{L}.'\-]+(?:\s+(?:(?:de|del|la|las|los)\s+)?[\p{Lu}][\p{L}.'\-]+){0,3})""" +
            """\s*(?:$|[·,|•(\-])"""
    )

    private val genderWords = mapOf(
        "mujer" to Gender.MUJER, "woman" to Gender.MUJER, "female" to Gender.MUJER,
        "hombre" to Gender.HOMBRE, "man" to Gender.HOMBRE, "male" to Gender.HOMBRE,
        "no binario" to Gender.NO_BINARIO, "no binaria" to Gender.NO_BINARIO,
        "no-binario" to Gender.NO_BINARIO, "non-binary" to Gender.NO_BINARIO,
        "nonbinary" to Gender.NO_BINARIO,
    )
    private val genderPrefix = Regex("""^(genero|gender|soy)\s*:?\s*""")

    private val smokeKey = Regex("""fum|smok|cigarr|tabaco|🚬""")
    private val smokeLabel = Regex("""^(?:🚬\s*)?(fumar|fuma|fumas|fumador|fumadora|tabaco|smoking|smoke|smokes|cigarrillos?)\s*:?\??$""")

    private val lookLabel = Regex("""^(busca|buscando|que busca|que busco|busco|looking for|intencion|intenciones|relationship goals?)\s*:?\??$""")
    private val kidsLabel = Regex("""^(hijos|ninos|kids|children|family plans)\s*:?\??$""")

    private val yes = Regex("""\b(si|yes)\b""")

    fun extract(lines: List<String>): Profile {
        var name: String? = null
        var age: Int? = null
        var gender: Gender? = null
        var km: Double? = null
        var cityName: String? = null
        var smoking: Smoking? = null
        var looking: LookingFor? = null
        var kids: Kids? = null
        var nameAgeCount = 0

        val clean = lines.map { it.trim() }.filter { it.isNotEmpty() }
        val normalized = clean.map(::norm)

        for (i in clean.indices) {
            val raw = clean[i]
            val n = normalized[i]
            val next = normalized.getOrNull(i + 1)

            if (nameAge.matches(raw)) nameAgeCount++
            if (age == null) {
                val m = nameAge.find(raw)
                if (m != null) {
                    name = m.groupValues[1].trim()
                    age = m.groupValues[2].toInt()
                } else if (ageOnly.matches(raw) && i > 0 && nameOnly.matches(clean[i - 1])) {
                    name = clean[i - 1]
                    age = raw.toInt()
                }
            }

            if (gender == null) {
                gender = genderWords[n.replace(genderPrefix, "")]
            }

            if (km == null) {
                distance.find(n)?.let { m ->
                    val value = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                    val unit = m.groupValues[2]
                    km = if (value == null) null
                    else if (unit == "km" || unit == "kilometros") value
                    else value * 1.609
                }
            }

            if (cityName == null) {
                cityName = city.find(raw)?.groupValues?.get(1)
            }

            if (smoking == null) {
                smoking = when {
                    smokeLabel.matches(n) -> next?.let(::classifySmoking)
                    smokeKey.containsMatchIn(n) -> classifySmoking(n)
                    else -> null
                }
            }

            if (looking == null) {
                looking = if (lookLabel.matches(n)) next?.let(::classifyLooking) else classifyLooking(n)
            }

            if (kids == null) {
                kids = if (kidsLabel.matches(n)) next?.let(::classifyKidsValue) else classifyKids(n)
            }
        }

        return Profile(
            name = name,
            age = age,
            gender = gender,
            distanceKm = km,
            city = cityName,
            smoking = smoking,
            lookingFor = looking,
            kids = kids,
            fullText = normalized.joinToString("\n"),
            ambiguous = nameAgeCount > 1,
        )
    }

    fun classifySmoking(v: String): Smoking? = when {
        v == "no" || listOf(
            "no fum", "nunca", "never", "non-smoker", "non smoker", "no smok",
            "dont smoke", "don't smoke", "no, gracias",
        ).any { it in v } -> Smoking.NUNCA
        listOf(
            "de vez en cuando", "a veces", "ocasional", "social", "sometimes",
            "occasionally", "when drinking", "en fiestas",
        ).any { it in v } -> Smoking.A_VECES
        listOf("fumador", "fumadora", "fumo", "fuma", "smoker", "smokes", "regular", "diario")
            .any { it in v } || yes.containsMatchIn(v) -> Smoking.SI
        else -> null
    }

    fun classifyLooking(v: String): LookingFor? = when {
        listOf(
            "nada serio", "no busco algo serio", "algo casual", "casual", "short-term",
            "corto plazo", "sin compromiso", "pasarla bien", "diversion",
        ).any { it in v } -> LookingFor.CASUAL
        listOf(
            "aun no lo se", "aun no lo sabe", "no lo se", "no lo sabe", "lo estoy pensando",
            "figuring out", "not sure yet",
        ).any { it in v } -> LookingFor.NO_SABE
        listOf("amistad", "nuevos amigos", "hacer amigos", "friendship", "new friends")
            .any { it in v } -> LookingFor.AMISTAD
        listOf(
            "algo serio", "relacion seria", "relacion estable", "relacion larga",
            "largo plazo", "long-term", "pareja estable", "matrimonio", "relationship",
        ).any { it in v } -> LookingFor.SERIO
        else -> null
    }

    fun classifyKids(v: String): Kids? = when {
        listOf(
            "no tiene hijos", "no tengo hijos", "sin hijos", "don't have kids",
            "dont have kids", "no kids", "no children",
        ).any { it in v } -> Kids.NO_TIENE
        listOf("tiene hijos", "tengo hijos", "con hijos", "have kids", "have children")
            .any { it in v } -> Kids.TIENE
        else -> null
    }

    private fun classifyKidsValue(v: String): Kids? =
        classifyKids(v) ?: when {
            v == "no" || v == "ninguno" || v == "none" -> Kids.NO_TIENE
            yes.containsMatchIn(v) -> Kids.TIENE
            else -> null
        }

    /** minúsculas + sin tildes: "Aún no lo sé" -> "aun no lo se" */
    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .trim()
}

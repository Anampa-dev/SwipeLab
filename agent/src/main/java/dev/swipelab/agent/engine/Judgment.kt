package dev.swipelab.agent.engine

enum class Decision(val label: String) {
    LIKE("❤ LIKE"), NOPE("✗ PASAR"), REVIEW("? REVISAR")
}

/** Lo que decidió la IA sobre un perfil y por qué, en una frase. */
data class Judgment(val decision: Decision, val reason: String)

/**
 * Arma las instrucciones para la IA y entiende su respuesta.
 * Sin dependencias de Android: se prueba con tests unitarios.
 */
object JudgePrompt {

    val system: String = """
        Eres el asistente personal de citas de una persona. Ves capturas de pantalla de UN perfil
        de una app de citas (sus fotos y su texto) y decides si encaja con lo que esa persona busca.
        Reglas:
        - Juzga solo con lo que se ve en las capturas y el texto. No inventes datos.
        - Si algo de lo que busca no se puede saber por el perfil, no lo cuentes en contra salvo que la persona diga que es obligatorio.
        - Ignora botones, menús y la interfaz de la app; fíjate solo en la persona.
        - Responde exactamente en dos líneas, en español:
        DECISION: LIKE o PASS
        MOTIVO: una frase corta (máximo 15 palabras) con la razón principal.
    """.trimIndent()

    fun user(description: String, profileText: String, photoCount: Int): String = buildString {
        appendLine("Lo que busco:")
        appendLine(description.trim().ifEmpty { "(no lo especifiqué: da LIKE salvo que algo sea claramente negativo)" })
        appendLine()
        appendLine("Te paso $photoCount captura(s) del perfil. Texto que se lee en pantalla:")
        appendLine(profileText.trim().take(MAX_TEXT).ifEmpty { "(sin texto)" })
        appendLine()
        append("¿LIKE o PASS?")
    }

    private val decisionLine = Regex("""DECISI[OÓ]N\s*[:：]\s*\**\s*(LIKE|PASS|PASAR|NOPE|SI|SÍ|NO)\b""", RegexOption.IGNORE_CASE)
    private val reasonLine = Regex("""MOTIVO\s*[:：]\s*(.+)""", RegexOption.IGNORE_CASE)
    private val bareLike = Regex("""^\W*(LIKE|❤)""", RegexOption.IGNORE_CASE)
    private val barePass = Regex("""^\W*(PASS|PASAR|NOPE|✗)""", RegexOption.IGNORE_CASE)

    /** Si la respuesta no se entiende, devuelve REVISAR: nunca se toca nada a ciegas. */
    fun parse(raw: String): Judgment {
        val text = raw.trim()
        val word = decisionLine.find(text)?.groupValues?.get(1)?.uppercase()
        val decision = when {
            word == "LIKE" || word == "SI" || word == "SÍ" -> Decision.LIKE
            word != null -> Decision.NOPE
            bareLike.containsMatchIn(text) -> Decision.LIKE
            barePass.containsMatchIn(text) -> Decision.NOPE
            else -> Decision.REVIEW
        }
        val reason = reasonLine.find(text)?.groupValues?.get(1)
            ?.trim()?.trim('*', '"', ' ')?.take(MAX_REASON)
            ?: if (decision == Decision.REVIEW) "La IA no dio una respuesta clara" else ""
        return Judgment(decision, reason)
    }

    private const val MAX_TEXT = 1500
    private const val MAX_REASON = 160
}

package dev.swipelab.agent.engine

/** Un elemento tocable de la pantalla, con su centro como fracción (0..1) de la pantalla. */
data class ButtonCandidate(val label: String, val centerX: Float, val centerY: Float)

/**
 * Encuentra el botón ❤ o ✗ por su nombre accesible (contentDescription o texto).
 *
 * Reglas para no tocar lo que no es:
 * - Coincidencia exacta (sin tildes ni mayúsculas): "Like" sí, "Super Like" o "Likes" no.
 * - Solo en la mitad inferior de la pantalla, donde las apps ponen esos botones.
 */
object ButtonMatcher {

    val likeWords = setOf(
        "like", "me gusta", "dar me gusta", "megusta", "corazon", "heart", "love",
    )
    val nopeWords = setOf(
        "nope", "pass", "pasar", "descartar", "rechazar", "no me gusta", "dislike", "skip",
        "saltar", "no", "x",
    )

    fun pick(candidates: List<ButtonCandidate>, like: Boolean): ButtonCandidate? {
        val words = if (like) likeWords else nopeWords
        return candidates
            .filter { it.centerY >= 0.5f && ProfileExtractor.norm(it.label) in words }
            .maxByOrNull { it.centerY }
    }
}

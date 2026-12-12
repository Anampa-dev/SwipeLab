package dev.swipelab.agent.model

enum class Gender(val label: String) { MUJER("Mujer"), HOMBRE("Hombre"), NO_BINARIO("No binario") }
enum class Smoking(val label: String) { NUNCA("no fuma"), A_VECES("fuma a veces"), SI("fumador") }
enum class LookingFor(val label: String) {
    SERIO("algo serio"), CASUAL("nada serio"), AMISTAD("amistad"), NO_SABE("aún no lo sabe")
}
enum class Kids(val label: String) { NO_TIENE("sin hijos"), TIENE("con hijos") }

/** Lo que el extractor logró entender de la pantalla. Cualquier campo puede faltar. */
data class Profile(
    val name: String? = null,
    val age: Int? = null,
    val gender: Gender? = null,
    val distanceKm: Double? = null,
    val city: String? = null,
    val smoking: Smoking? = null,
    val lookingFor: LookingFor? = null,
    val kids: Kids? = null,
    /** Texto completo normalizado (minúsculas, sin tildes) para buscar palabras clave. */
    val fullText: String = "",
    /** Hay más de un "Nombre, edad" en pantalla: una animación entre dos perfiles. */
    val ambiguous: Boolean = false,
) {
    /** Una pantalla sin edad visible no la tratamos como perfil. */
    val looksLikeProfile: Boolean get() = age != null

    /**
     * Identifica a "esta persona" para no actuar dos veces sobre el mismo perfil.
     * Solo nombre y edad: la ciudad o la distancia pueden aparecer recién al desplazar.
     */
    val key: String get() = "$name|$age"

    /** Cambia también cuando aparecen más datos al hacer scroll. */
    val signature: String get() = "$key|${fullText.hashCode()}"
}

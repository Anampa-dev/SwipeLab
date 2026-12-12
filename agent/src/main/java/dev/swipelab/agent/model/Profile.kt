package dev.swipelab.agent.model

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

package dev.swipelab.demo

import kotlin.random.Random

/** Perfil ficticio. Ninguno corresponde a una persona real. */
data class DemoProfile(
    val name: String,
    val age: Int,
    val gender: String,
    val city: String,
    val km: Int,
    val smoking: String,
    val lookingFor: String,
    val kids: String,
    val bio: String,
    val hue: Float,
)

object DemoProfiles {

    private val womenNames = listOf(
        "Valeria", "Camila", "Lucía", "Daniela", "Andrea", "Fernanda", "Ximena", "Mariana",
        "Paola", "Rocío", "Alejandra", "Gabriela", "Natalia", "Milagros", "Jimena", "Carla",
    )
    private val menNames = listOf(
        "Diego", "Renzo", "Sebastián", "Mateo", "Gonzalo", "Andrés", "Bruno", "Joaquín",
        "Rodrigo", "Piero", "Fabricio", "Martín", "Álvaro", "Hugo",
    )
    private val nbNames = listOf("Alex", "Sam", "Ariel", "Noa", "Dani", "Cris")

    private val cities = listOf("Lima", "Lima", "Lima", "Callao", "Arequipa", "Cusco", "Trujillo")
    private val smoking = listOf("Nunca", "Nunca", "Nunca", "A veces", "Sí")
    private val looking = listOf("Algo serio", "Algo serio", "Nada serio", "Amistad", "Aún no lo sabe")
    private val kids = listOf("No tiene hijos", "No tiene hijos", "No tiene hijos", "Tiene hijos")

    private val bios = listOf(
        "Cat lover. Café de especialidad y buenas conversaciones.",
        "Fan del ceviche, el trekking y los planes improvisados.",
        "Músico los fines de semana, ingeniero entre semana.",
        "Si me llevas a comer anticuchos, ya ganaste.",
        "Perros > gatos (podemos debatirlo).",
        "Corro en la Costa Verde los domingos. ¿Me acompañas?",
        "Leo de todo, veo series de más y cocino regular.",
        "Bailo salsa mal pero con mucha actitud.",
        "Viajera. Próximo destino: Huaraz.",
        "Gamer, ramen y memes. En ese orden.",
        "Busco a alguien con quien probar huariques nuevos.",
        "Fotografía analógica y atardeceres en Barranco.",
    )

    fun generate(seed: Int = 7, count: Int = 30): List<DemoProfile> {
        val r = Random(seed)
        val women = womenNames.shuffled(r).toMutableList()
        val men = menNames.shuffled(r).toMutableList()
        val nb = nbNames.shuffled(r).toMutableList()

        return buildList {
            repeat(count) {
                val roll = r.nextInt(100)
                val (gender, pool) = when {
                    roll < 55 && women.isNotEmpty() -> "Mujer" to women
                    roll < 90 && men.isNotEmpty() -> "Hombre" to men
                    nb.isNotEmpty() -> "No binario" to nb
                    women.isNotEmpty() -> "Mujer" to women
                    else -> "Hombre" to men
                }
                if (pool.isEmpty()) return@repeat
                val city = cities.random(r)
                add(
                    DemoProfile(
                        name = pool.removeAt(0),
                        age = 19 + r.nextInt(22),
                        gender = gender,
                        city = city,
                        km = if (city == "Lima" || city == "Callao") 1 + r.nextInt(25) else 300 + r.nextInt(700),
                        smoking = smoking.random(r),
                        lookingFor = looking.random(r),
                        kids = kids.random(r),
                        bio = bios.random(r),
                        hue = r.nextInt(360).toFloat(),
                    )
                )
            }
        }
    }
}

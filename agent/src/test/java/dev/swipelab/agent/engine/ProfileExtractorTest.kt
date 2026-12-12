package dev.swipelab.agent.engine

import dev.swipelab.agent.model.Gender
import dev.swipelab.agent.model.Kids
import dev.swipelab.agent.model.LookingFor
import dev.swipelab.agent.model.Smoking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Todos los perfiles de prueba son inventados. */
class ProfileExtractorTest {

    @Test
    fun `formato de la app demo`() {
        val p = ProfileExtractor.extract(
            listOf(
                "SwipeLab Demo", "❤ 2   ✗ 5   quedan 23", "V",
                "Valeria, 27", "Mujer", "En Lima · a 4 km",
                "Cat lover. Café de especialidad y buenas conversaciones.",
                "🚬", "Fuma: A veces", "💞", "Busca: Algo serio", "👶", "Hijos: No tiene hijos",
                "Pasar", "Me gusta",
            )
        )
        assertEquals("Valeria", p.name)
        assertEquals(27, p.age)
        assertEquals(Gender.MUJER, p.gender)
        assertEquals("Lima", p.city)
        assertEquals(4.0, p.distanceKm!!, 0.01)
        assertEquals(Smoking.A_VECES, p.smoking)
        assertEquals(LookingFor.SERIO, p.lookingFor)
        assertEquals(Kids.NO_TIENE, p.kids)
    }

    @Test
    fun `etiqueta de icono y valor en nodos separados`() {
        val p = ProfileExtractor.extract(
            listOf(
                "Renata, 30", "Cosas en común", "También es de Arequipa",
                "Amante del té y los gatos", "Fumar", "De vez en cuando",
                "Hijos", "No", "Busca", "Aún no lo sé",
            )
        )
        assertEquals("Arequipa", p.city)
        assertEquals(Smoking.A_VECES, p.smoking)
        assertEquals(Kids.NO_TIENE, p.kids)
        assertEquals(LookingFor.NO_SABE, p.lookingFor)
    }

    @Test
    fun `nombre y edad en nodos separados`() {
        val p = ProfileExtractor.extract(listOf("Mateo", "29", "Vive en San Juan de Miraflores", "a 12 km de ti"))
        assertEquals("Mateo", p.name)
        assertEquals(29, p.age)
        assertEquals("San Juan de Miraflores", p.city)
        assertEquals(12.0, p.distanceKm!!, 0.01)
    }

    @Test
    fun `nada serio no se confunde con algo serio`() {
        assertEquals(LookingFor.CASUAL, ProfileExtractor.classifyLooking("no busco nada serio"))
        assertEquals(LookingFor.SERIO, ProfileExtractor.classifyLooking("busca: relacion seria"))
    }

    @Test
    fun `fumar en ingles y espanol`() {
        assertEquals(Smoking.NUNCA, ProfileExtractor.classifySmoking("smoking: never"))
        assertEquals(Smoking.NUNCA, ProfileExtractor.classifySmoking("no fumador"))
        assertEquals(Smoking.SI, ProfileExtractor.classifySmoking("fuma: si"))
        assertEquals(Smoking.A_VECES, ProfileExtractor.classifySmoking("socially"))
    }

    @Test
    fun `en busca de no es una ciudad`() {
        val p = ProfileExtractor.extract(listOf("Luis, 33", "En busca de algo serio"))
        assertNull(p.city)
        assertEquals(LookingFor.SERIO, p.lookingFor)
    }

    @Test
    fun `pantalla sin edad no es un perfil`() {
        val p = ProfileExtractor.extract(listOf("Chats", "Ajustes", "Mis matches"))
        assertFalse(p.looksLikeProfile)
    }

    @Test
    fun `dos perfiles en pantalla se marcan como animacion`() {
        val p = ProfileExtractor.extract(listOf("Lucía, 31", "En Cusco", "Bruno, 26", "En Lima"))
        assertTrue(p.ambiguous)
        assertFalse(ProfileExtractor.extract(listOf("Lucía, 31", "En Cusco")).ambiguous)
    }

    @Test
    fun `millas se convierten a km`() {
        val p = ProfileExtractor.extract(listOf("Sam, 24", "10 miles away"))
        assertTrue(p.distanceKm!! in 16.0..16.2)
    }
}

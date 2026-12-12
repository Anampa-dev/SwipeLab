package dev.swipelab.agent.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JudgePromptTest {

    @Test
    fun `respuesta en el formato pedido`() {
        val j = JudgePrompt.parse("DECISION: LIKE\nMOTIVO: Sonrisa natural, sin cigarro y busca algo casual.")
        assertEquals(Decision.LIKE, j.decision)
        assertEquals("Sonrisa natural, sin cigarro y busca algo casual.", j.reason)
    }

    @Test
    fun `pass con tilde, negritas y minúsculas`() {
        val j = JudgePrompt.parse("**Decisión:** pass\n**Motivo:** Aparece fumando en dos fotos.")
        assertEquals(Decision.NOPE, j.decision)
        assertEquals("Aparece fumando en dos fotos.", j.reason)
    }

    @Test
    fun `respuesta suelta sin etiquetas`() {
        assertEquals(Decision.LIKE, JudgePrompt.parse("LIKE - encaja bien").decision)
        assertEquals(Decision.NOPE, JudgePrompt.parse("Pasar.").decision)
    }

    @Test
    fun `respuesta que no se entiende queda en revisar`() {
        val j = JudgePrompt.parse("No estoy seguro, depende.")
        assertEquals(Decision.REVIEW, j.decision)
        assertTrue(j.reason.isNotEmpty())
    }

    @Test
    fun `el pedido incluye lo que busco y el texto del perfil`() {
        val p = JudgePrompt.user("mujer, no fumadora", "Lucía, 27\nEn Lima", 3)
        assertTrue("mujer, no fumadora" in p)
        assertTrue("Lucía, 27" in p)
        assertTrue("3 captura" in p)
    }
}

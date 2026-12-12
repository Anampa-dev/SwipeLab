package dev.swipelab.agent.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ButtonMatcherTest {

    private val screen = listOf(
        ButtonCandidate("Filtros", 0.5f, 0.06f),
        ButtonCandidate("Like", 0.5f, 0.30f),          // pestaña arriba: no debe tocarse
        ButtonCandidate("Super Like", 0.5f, 0.88f),    // cuesta dinero: nunca
        ButtonCandidate("Pasar", 0.28f, 0.90f),
        ButtonCandidate("Me gusta", 0.72f, 0.90f),
    )

    @Test
    fun `elige me gusta abajo e ignora super like`() {
        assertEquals("Me gusta", ButtonMatcher.pick(screen, like = true)?.label)
    }

    @Test
    fun `elige pasar para descartar`() {
        assertEquals("Pasar", ButtonMatcher.pick(screen, like = false)?.label)
    }

    @Test
    fun `no toca nada en la mitad superior`() {
        val top = listOf(ButtonCandidate("Like", 0.5f, 0.2f), ButtonCandidate("Nope", 0.5f, 0.3f))
        assertNull(ButtonMatcher.pick(top, like = true))
        assertNull(ButtonMatcher.pick(top, like = false))
    }

    @Test
    fun `ignora mayusculas y tildes`() {
        val c = listOf(ButtonCandidate("CORAZÓN", 0.7f, 0.9f))
        assertEquals("CORAZÓN", ButtonMatcher.pick(c, like = true)?.label)
    }
}

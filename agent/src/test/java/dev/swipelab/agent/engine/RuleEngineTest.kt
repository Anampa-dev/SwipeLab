package dev.swipelab.agent.engine

import dev.swipelab.agent.model.Filters
import dev.swipelab.agent.model.Gender
import dev.swipelab.agent.model.Kids
import dev.swipelab.agent.model.KidsPref
import dev.swipelab.agent.model.LookingFor
import dev.swipelab.agent.model.Profile
import dev.swipelab.agent.model.Smoking
import dev.swipelab.agent.model.SmokingPref
import dev.swipelab.agent.model.UnknownPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    private val profile = Profile(
        name = "Valeria", age = 27, gender = Gender.MUJER, distanceKm = 4.0, city = "Lima",
        smoking = Smoking.NUNCA, lookingFor = LookingFor.SERIO, kids = Kids.NO_TIENE,
        fullText = "valeria, 27\ncat lover. cafe de especialidad",
    )

    private val filters = Filters(
        genders = setOf(Gender.MUJER),
        ageMin = 25, ageMax = 32,
        maxDistanceKm = 20,
        cities = listOf("Lima"),
        smoking = SmokingPref.NO_FUMA,
        lookingFor = setOf(LookingFor.SERIO),
        kids = KidsPref.SIN_HIJOS,
        likeKeywords = listOf("cat lover"),
    )

    @Test
    fun `cumple todo - like con explicacion`() {
        val e = RuleEngine.evaluate(profile, filters)
        assertEquals(Decision.LIKE, e.decision)
        assertEquals(100, e.score)
        assertTrue(e.summary.contains("✓ Lima"))
        assertTrue(e.summary.contains("★ cat lover"))
    }

    @Test
    fun `fumador - pasar`() {
        val e = RuleEngine.evaluate(profile.copy(smoking = Smoking.SI), filters)
        assertEquals(Decision.NOPE, e.decision)
        assertTrue(e.summary.contains("✗ fumador"))
    }

    @Test
    fun `ocasional esta bien acepta a veces pero no fumador`() {
        val f = filters.copy(smoking = SmokingPref.OCASIONAL_OK)
        assertEquals(Decision.LIKE, RuleEngine.evaluate(profile.copy(smoking = Smoking.A_VECES), f).decision)
        assertEquals(Decision.NOPE, RuleEngine.evaluate(profile.copy(smoking = Smoking.SI), f).decision)
    }

    @Test
    fun `fuera del rango de edad`() {
        val e = RuleEngine.evaluate(profile.copy(age = 35), filters)
        assertEquals(Decision.NOPE, e.decision)
        assertTrue(e.summary.contains("✗ 35 años"))
    }

    @Test
    fun `dato faltante respeta la politica`() {
        val sinDato = profile.copy(smoking = null)
        assertEquals(Decision.REVIEW, RuleEngine.evaluate(sinDato, filters).decision)
        assertEquals(Decision.LIKE, RuleEngine.evaluate(sinDato, filters.copy(unknownPolicy = UnknownPolicy.ACEPTAR)).decision)
        assertEquals(Decision.NOPE, RuleEngine.evaluate(sinDato, filters.copy(unknownPolicy = UnknownPolicy.DESCARTAR)).decision)
    }

    @Test
    fun `palabra bloqueada descarta`() {
        val e = RuleEngine.evaluate(profile, filters.copy(blockKeywords = listOf("Café")))
        assertEquals(Decision.NOPE, e.decision)
    }

    @Test
    fun `edad 80 significa sin limite superior`() {
        val f = Filters(ageMin = 30, ageMax = Filters.AGE_CEIL)
        assertEquals(Decision.LIKE, RuleEngine.evaluate(profile.copy(age = 64), f).decision)
    }

    @Test
    fun `sin filtros pide revisar`() {
        assertEquals(Decision.REVIEW, RuleEngine.evaluate(profile, Filters()).decision)
    }
}

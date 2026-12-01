package dev.swipelab.agent.engine

import dev.swipelab.agent.model.Filters
import dev.swipelab.agent.model.Kids
import dev.swipelab.agent.model.KidsPref
import dev.swipelab.agent.model.Profile
import dev.swipelab.agent.model.Smoking
import dev.swipelab.agent.model.SmokingPref
import dev.swipelab.agent.model.UnknownPolicy
import kotlin.math.roundToInt

enum class Verdict(val symbol: String) { PASS("✓"), FAIL("✗"), UNKNOWN("?") }

data class Check(val label: String, val verdict: Verdict) {
    override fun toString() = "${verdict.symbol} $label"
}

enum class Decision(val label: String) { LIKE("❤ LIKE"), NOPE("✗ PASAR"), REVIEW("? REVISAR") }

data class Evaluation(
    val decision: Decision,
    val score: Int,
    val checks: List<Check>,
    val bonus: List<String>,
) {
    /** "✗ fumador · ✓ Lima · ✓ 31 años · ★ cat lover" */
    val summary: String
        get() = (checks.map { it.toString() } + bonus.map { "★ $it" })
            .joinToString(" · ")
            .ifEmpty { "Sin filtros configurados" }
}

/** Aplica tus filtros a un perfil y explica la decisión, regla por regla. */
object RuleEngine {

    fun evaluate(p: Profile, f: Filters): Evaluation {
        val checks = mutableListOf<Check>()

        if (f.genders.isNotEmpty()) {
            checks += when (val g = p.gender) {
                null -> Check("género", Verdict.UNKNOWN)
                else -> Check(g.label, if (g in f.genders) Verdict.PASS else Verdict.FAIL)
            }
        }

        if (f.ageFilterActive) {
            checks += when (val a = p.age) {
                null -> Check("edad", Verdict.UNKNOWN)
                else -> {
                    val ok = a >= f.ageMin && (f.ageMax >= Filters.AGE_CEIL || a <= f.ageMax)
                    Check(
                        if (ok) "$a años" else "$a años (buscas ${f.ageMin}–${f.ageMaxLabel})",
                        if (ok) Verdict.PASS else Verdict.FAIL,
                    )
                }
            }
        }

        f.maxDistanceKm?.let { max ->
            checks += when (val d = p.distanceKm) {
                null -> Check("distancia", Verdict.UNKNOWN)
                else -> Check("${d.roundToInt()} km", if (d <= max) Verdict.PASS else Verdict.FAIL)
            }
        }

        if (f.cities.isNotEmpty()) {
            checks += when (val c = p.city) {
                null -> Check("ciudad", Verdict.UNKNOWN)
                else -> {
                    val nc = ProfileExtractor.norm(c)
                    val ok = f.cities.any { ProfileExtractor.norm(it) in nc || nc in ProfileExtractor.norm(it) }
                    Check(c, if (ok) Verdict.PASS else Verdict.FAIL)
                }
            }
        }

        if (f.smoking != SmokingPref.INDIFERENTE) {
            checks += when (val s = p.smoking) {
                null -> Check("fuma?", Verdict.UNKNOWN)
                else -> {
                    val ok = when (f.smoking) {
                        SmokingPref.NO_FUMA -> s == Smoking.NUNCA
                        SmokingPref.OCASIONAL_OK -> s != Smoking.SI
                        SmokingPref.FUMA -> s != Smoking.NUNCA
                        SmokingPref.INDIFERENTE -> true
                    }
                    Check(s.label, if (ok) Verdict.PASS else Verdict.FAIL)
                }
            }
        }

        if (f.lookingFor.isNotEmpty()) {
            checks += when (val l = p.lookingFor) {
                null -> Check("qué busca", Verdict.UNKNOWN)
                else -> Check(l.label.lowercase(), if (l in f.lookingFor) Verdict.PASS else Verdict.FAIL)
            }
        }

        if (f.kids != KidsPref.INDIFERENTE) {
            checks += when (val k = p.kids) {
                null -> Check("hijos", Verdict.UNKNOWN)
                else -> {
                    val ok = (f.kids == KidsPref.SIN_HIJOS && k == Kids.NO_TIENE) ||
                        (f.kids == KidsPref.CON_HIJOS && k == Kids.TIENE)
                    Check(k.label, if (ok) Verdict.PASS else Verdict.FAIL)
                }
            }
        }

        f.blockKeywords
            .filter { it.isNotBlank() && ProfileExtractor.norm(it) in p.fullText }
            .forEach { checks += Check("“$it”", Verdict.FAIL) }

        val bonus = f.likeKeywords.filter { it.isNotBlank() && ProfileExtractor.norm(it) in p.fullText }

        val fails = checks.count { it.verdict == Verdict.FAIL }
        val unknowns = checks.count { it.verdict == Verdict.UNKNOWN }
        val passes = checks.count { it.verdict == Verdict.PASS }

        val decision = when {
            fails > 0 -> Decision.NOPE
            checks.isEmpty() && bonus.isEmpty() -> Decision.REVIEW
            unknowns > 0 -> when (f.unknownPolicy) {
                UnknownPolicy.REVISAR -> Decision.REVIEW
                UnknownPolicy.ACEPTAR -> Decision.LIKE
                UnknownPolicy.DESCARTAR -> Decision.NOPE
            }
            else -> Decision.LIKE
        }

        val known = passes + fails
        val base = if (known == 0) 0 else passes * 100 / known
        val score = (base + bonus.size * 10).coerceAtMost(100)

        return Evaluation(decision, score, checks, bonus)
    }
}

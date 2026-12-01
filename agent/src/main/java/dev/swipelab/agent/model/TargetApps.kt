package dev.swipelab.agent.model

data class TargetApp(
    val pkg: String,
    val label: String,
    /** Solo la app demo permite que el agente toque los botones por sí mismo. */
    val autoAllowed: Boolean,
)

object TargetApps {
    const val DEMO_PKG = "dev.swipelab.demo"

    /** contentDescription de los botones en la app demo (ver demo/MainActivity.kt). */
    const val DEMO_LIKE_DESC = "Me gusta"
    const val DEMO_NOPE_DESC = "Pasar"

    val all: List<TargetApp> = listOf(
        TargetApp(DEMO_PKG, "SwipeLab Demo", autoAllowed = true),
        TargetApp("com.bumble.app", "Bumble", autoAllowed = false),
        TargetApp("com.badoo.mobile", "Badoo", autoAllowed = false),
        TargetApp("com.tinder", "Tinder", autoAllowed = false),
        TargetApp("co.hinge.app", "Hinge", autoAllowed = false),
        TargetApp("com.okcupid.okcupid", "OkCupid", autoAllowed = false),
    )

    fun find(pkg: String?): TargetApp? = all.firstOrNull { it.pkg == pkg }
    fun label(pkg: String?): String = find(pkg)?.label ?: (pkg ?: "?")
    fun canAutoAct(pkg: String?): Boolean = find(pkg)?.autoAllowed == true
}

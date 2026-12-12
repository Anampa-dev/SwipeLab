package dev.swipelab.agent.model

data class TargetApp(
    val pkg: String,
    val label: String,
    val defaultMode: AppMode,
)

object TargetApps {
    const val DEMO_PKG = "dev.swipelab.demo"

    val all: List<TargetApp> = listOf(
        TargetApp(DEMO_PKG, "SwipeLab Demo", AppMode.AUTO),
        TargetApp("com.bumble.app", "Bumble", AppMode.ASSIST),
        TargetApp("com.badoo.mobile", "Badoo", AppMode.ASSIST),
        TargetApp("com.tinder", "Tinder", AppMode.ASSIST),
        TargetApp("co.hinge.app", "Hinge", AppMode.ASSIST),
        TargetApp("com.okcupid.okcupid", "OkCupid", AppMode.ASSIST),
    )

    val defaultModes: Map<String, AppMode> get() = all.associate { it.pkg to it.defaultMode }

    fun find(pkg: String?): TargetApp? = all.firstOrNull { it.pkg == pkg }
    fun label(pkg: String?): String = find(pkg)?.label ?: (pkg ?: "?")
}

package dev.swipelab.agent.model

/** Cómo se pasa de una foto a la siguiente dentro de un mismo perfil. */
enum class PhotoNav {
    /** Tocar el lado derecho de la foto (estilo Tinder). */
    TAP_RIGHT,
    /** Desplazar el perfil hacia abajo: las fotos están una debajo de otra. */
    SCROLL,
}

data class TargetApp(
    val pkg: String,
    val label: String,
    val defaultMode: AppMode,
    val photoNav: PhotoNav = PhotoNav.SCROLL,
)

object TargetApps {
    const val DEMO_PKG = "dev.swipelab.demo"

    val all: List<TargetApp> = listOf(
        TargetApp(DEMO_PKG, "SwipeLab Demo", AppMode.AUTO),
        TargetApp("com.tinder", "Tinder", AppMode.ASSIST, PhotoNav.TAP_RIGHT),
        TargetApp("com.facebook.katana", "Facebook Parejas", AppMode.ASSIST),
        TargetApp("com.bumble.app", "Bumble", AppMode.ASSIST),
        TargetApp("com.badoo.mobile", "Badoo", AppMode.ASSIST),
        TargetApp("co.hinge.app", "Hinge", AppMode.ASSIST),
        TargetApp("com.okcupid.okcupid", "OkCupid", AppMode.ASSIST),
    )

    val defaultModes: Map<String, AppMode> get() = all.associate { it.pkg to it.defaultMode }

    fun find(pkg: String?): TargetApp? = all.firstOrNull { it.pkg == pkg }
    fun label(pkg: String?): String = find(pkg)?.label ?: (pkg ?: "?")
}

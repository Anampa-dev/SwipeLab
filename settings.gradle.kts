pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SwipeLab"

// agent: el agente de accesibilidad + panel de filtros (el producto)
// demo:  app de citas simulada con perfiles ficticios (campo de pruebas)
include(":agent", ":demo")

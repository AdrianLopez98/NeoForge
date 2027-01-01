// NeoForge Android - proyecto Gradle independiente.
//
// Vive FUERA del repositorio de Forge a proposito: asi la regla de oro del
// proyecto padre (no se modifica ni un fichero de Forge) se cumple sola, sin
// tener que anyadir ni la linea del <module> al pom.xml.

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

rootProject.name = "NeoForge Android"
include(":app")

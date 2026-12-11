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

rootProject.name = "app-observer"

include(
    ":app",
    ":core-model",
    ":core-storage",
    ":collector-accessibility",
    ":collector-voice",
    ":collector-screen",
)

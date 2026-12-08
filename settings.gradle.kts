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
        // Only for the sample's dependency on aaos-hmi-components.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.namdevlondhe.aaos-hmi-components") }
        }
    }
}

rootProject.name = "hmi-mode-manager"

include(":statechart")
include(":statechart-coroutines")
include(":vehicle-modes")
include(":sample")

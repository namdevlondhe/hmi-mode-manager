import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.getSupportedKotlinVersion

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.detekt)
}

// One detekt configuration for every module.
subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")

    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.files("config/detekt/detekt.yml"))
        source.setFrom("src/main/kotlin", "src/test/kotlin")
    }

    tasks.withType<Detekt>().configureEach {
        jvmTarget = "17"
        reports {
            html.required.set(true)
            xml.required.set(false)
        }
    }

    // detekt 1.23.7 is built against Kotlin 2.0.10; keep its own classpath on that version.
    configurations.matching { it.name == "detekt" }.all {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") {
                useVersion(getSupportedKotlinVersion())
            }
        }
    }
}

// Every test in the repo: JVM modules run `test`, the Android sample runs its debug unit tests (Robolectric).
tasks.register("unitTests") {
    group = "verification"
    description = "Runs the JVM tests of the libraries and the Robolectric tests of the sample."
    dependsOn(":statechart:test", ":statechart-coroutines:test", ":vehicle-modes:test", ":sample:testDebugUnitTest")
}

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Runs a statechart in a coroutine: thread-safe sends, StateFlow of the active states, timers on delay().
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
    `maven-publish`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    withSourcesJar()
}

kotlin {
    explicitApi()
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

dependencies {
    api(project(":statechart"))
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

publishing {
    publications {
        create<MavenPublication>("release") {
            from(components["java"])
            groupId = "com.github.namdevlondhe.hmi-mode-manager"
            artifactId = "statechart-coroutines"
            version = System.getenv("VERSION") ?: "0.1.0"
        }
    }
}

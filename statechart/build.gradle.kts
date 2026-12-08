import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin with no dependencies: the engine, the DSL, validation and the diagram exporters.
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
    testImplementation(libs.junit)
}

publishing {
    publications {
        create<MavenPublication>("release") {
            from(components["java"])
            groupId = "com.github.namdevlondhe.hmi-mode-manager"
            artifactId = "statechart"
            version = System.getenv("VERSION") ?: "0.1.0"
        }
    }
}

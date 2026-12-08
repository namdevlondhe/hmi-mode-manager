import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The HMI mode statechart used by the sample app, kept on the plain JVM so every rule is unit-tested.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

val plantuml: Configuration by configurations.creating

dependencies {
    api(project(":statechart"))

    testImplementation(libs.junit)
    plantuml(libs.plantuml)
}

// The diagrams in docs/ are written by DiagramDocsTest (-DupdateDocs=true). This renders the PlantUML one to SVG
// with PlantUML's built-in Smetana layout, so Graphviz does not need to be installed.
tasks.register<JavaExec>("renderDiagrams") {
    group = "documentation"
    description = "Renders docs/*.puml to SVG."
    classpath = plantuml
    mainClass.set("net.sourceforge.plantuml.Run")
    val docs = rootProject.layout.projectDirectory.dir("docs")
    args("-tsvg", "-Playout=smetana", "-charset", "UTF-8", docs.file("hmi-modes.puml").asFile.path)
}

tasks.test {
    // `./gradlew :vehicle-modes:test -DupdateDocs=true` rewrites the generated diagrams instead of checking them.
    systemProperty("updateDocs", providers.systemProperty("updateDocs").getOrElse("false"))
    inputs.dir(rootProject.layout.projectDirectory.dir("docs"))
    inputs.file(rootProject.layout.projectDirectory.file("README.md"))
}

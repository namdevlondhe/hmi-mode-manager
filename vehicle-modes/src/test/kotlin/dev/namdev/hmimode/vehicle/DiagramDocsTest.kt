package dev.namdev.hmimode.vehicle

import dev.namdev.hmimode.statechart.export.toMermaid
import dev.namdev.hmimode.statechart.export.toPlantUml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The diagrams in docs/ and the README are generated from [hmiModeChart]. This test fails when they drift.
 * Regenerate with: ./gradlew :vehicle-modes:test -DupdateDocs=true (then :vehicle-modes:renderDiagrams for the SVG).
 */
class DiagramDocsTest {
    private val update = System.getProperty("updateDocs") == "true"
    private val chart = hmiModeChart()

    @Test
    fun `docs PlantUML diagram matches the chart`() {
        checkFile(File("../docs/hmi-modes.puml"), chart.toPlantUml())
    }

    @Test
    fun `docs Mermaid diagram matches the chart`() {
        checkFile(File("../docs/hmi-modes.mmd"), chart.toMermaid())
    }

    @Test
    fun `README Mermaid block matches the chart`() {
        val readme = File("../README.md")
        val text = readme.readText()
        val start = text.indexOf(START)
        val end = text.indexOf(END)
        assertTrue("README.md needs the markers $START and $END", start >= 0 && end > start)
        val expected = "$START\n```mermaid\n${chart.toMermaid()}```\n"
        val actual = text.substring(start, end)
        if (update && actual != expected) readme.writeText(text.substring(0, start) + expected + text.substring(end))
        assertEquals(MESSAGE, expected, readme.readText().substring(start, start + expected.length))
    }

    private fun checkFile(file: File, generated: String) {
        if (update) file.writeText(generated)
        assertEquals(MESSAGE, generated, file.readText())
    }

    private companion object {
        const val START = "<!-- hmi-modes:start -->"
        const val END = "<!-- hmi-modes:end -->"
        const val MESSAGE = "Generated diagram is out of date. Run: ./gradlew :vehicle-modes:test -DupdateDocs=true"
    }
}

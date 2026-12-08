package dev.namdev.hmimode.statechart

import dev.namdev.hmimode.statechart.export.toMermaid
import dev.namdev.hmimode.statechart.export.toPlantUml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class ExportTest {

    private val door = statechart<String, Ev>("Door") {
        initial("Closed")
        state("Closed") {
            on<Ev.Go>("Open") {
                guard("unlocked") { true }
                goTo("Opened")
                action("chime") {}
            }
            on<Ev.Tick>("Knock") { action("log") {} }
        }
        state("Opened") {
            initial("Swinging")
            history()
            onEntry("light on") {}
            onExit("light off") {}
            after(30.seconds) { goTo("Closed") }
            state("Swinging") { on<Ev.Stop> { goTo("Held open") } }
            state("Held open") { on<Ev.Back>("Close") { goTo("Closed") } }
        }
    }

    @Test
    fun `PlantUML shows nesting, history, guards, actions and compartments`() {
        val expected = """
            @startuml
            ' Generated from the "Door" statechart by hmi-mode-manager. Do not edit by hand.
            title Door
            hide empty description

            state Closed
            Closed : Knock / log
            state Opened {
              state Swinging
              state "Held open" as Held_open
              [*] --> [H]
              [H] --> Swinging
              Swinging --> Held_open : Stop
            }
            Opened : entry / light on
            Opened : exit / light off
            [*] --> Closed
            Closed --> Opened : Open [unlocked] / chime
            Opened --> Closed : after 30s
            Held_open --> Closed : Close
            @enduml

        """.trimIndent()

        assertEquals(expected, door.toPlantUml())
    }

    @Test
    fun `Mermaid lifts arrows that cross a composite border and notes the composite's actions`() {
        val expected = """
            stateDiagram-v2
                %% Generated from the "Door" statechart by hmi-mode-manager. Do not edit by hand.
                [*] --> Closed
                Closed : Closed
                Closed : Knock / log
                state Opened {
                    [*] --> Swinging : history
                    Swinging
                    state "Held open" as Held_open
                    Swinging --> Held_open : Stop
                }
                Closed --> Opened : Open [unlocked] / chime
                Opened --> Closed : after 30s
                Opened --> Closed : Close (from Held open)
                note right of Opened
                    entry / light on
                    exit / light off
                end note

        """.trimIndent()

        assertEquals(expected, door.toMermaid())
    }

    private val regions = statechart<String, Ev>("Regions") {
        initial("Par")
        parallel("Par") {
            on<Ev.Leave> { goTo("X1") }
            state("R1") {
                initial("X1")
                state("X1")
            }
            state("R2") {
                initial("X2")
                state("X2") { on<Ev.Go>("Go; now #1") { goTo("X2") } }
            }
        }
    }

    @Test
    fun `parallel regions are separated, stacked by default`() {
        val stacked = regions.toPlantUml()
        val sideBySide = regions.toPlantUml(sideBySideRegions = true)

        assertTrue(stacked, stacked.contains("    [*] --> X1\n  }\n  --\n  state R2 {"))
        assertTrue(sideBySide, sideBySide.contains("  }\n  ||\n  state R2 {"))
        assertTrue(regions.toMermaid().contains("        }\n        --\n        state R2 {"))
    }

    @Test
    fun `Mermaid lists transitions into a composite's own children in its note, and escapes text`() {
        val mermaid = regions.toMermaid()

        assertTrue(mermaid, mermaid.contains("    note right of Par\n        Leave → X1\n    end note\n"))
        assertTrue(mermaid, mermaid.contains("X2 --> X2 : Go, now #35;1"))
    }
}

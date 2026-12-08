package dev.namdev.hmimode.statechart

import org.junit.Assert.assertEquals
import org.junit.Test

class ParallelAndHistoryTest {
    private val recorder = Recorder()
    private val steps = mutableListOf<Step<String, Ev>>()

    /** Par runs regions R1 (X1, Y1) and R2 (X2, Y2); Out is outside. */
    private val regions = statechart<String, Ev>("Regions") {
        initial("Par")
        parallel("Par") {
            traced(recorder, "Par")
            on<Ev.Leave> { goTo("Out") }
            on<Ev.Stop> { goTo("Out") }
            state("R1") {
                initial("X1")
                state("X1") {
                    traced(recorder, "X1")
                    on<Ev.Tick> { goTo("Y1") }
                    on<Ev.Leave> { goTo("Y1") }
                    on<Ev.Num> {
                        guard("R2 is in Y2") { isActive("Y2") }
                        goTo("Y1")
                    }
                }
                state("Y1") {
                    traced(recorder, "Y1")
                    on<Ev.Jump> { goTo("Out") }
                }
            }
            state("R2") {
                initial("X2")
                state("X2") {
                    traced(recorder, "X2")
                    on<Ev.Tick> { goTo("Y2") }
                    on<Ev.Stop> { goTo("Y2") }
                }
                state("Y2") {
                    traced(recorder, "Y2")
                    on<Ev.Jump> { goTo("Out") }
                }
            }
        }
        state("Out") {
            traced(recorder, "Out")
            on<Ev.Back> { goTo("Y1") }
        }
    }

    private fun startRegions() = regions.start(listener = steps::add).also { recorder.take() }

    @Test
    fun `a parallel state enters every region`() {
        val machine = regions.start()

        assertEquals(listOf("Par", "R1", "X1", "R2", "X2"), machine.configuration.states)
        assertEquals(listOf("X1", "X2"), machine.configuration.leaves)
        assertEquals(listOf("enter Par", "enter X1", "enter X2"), recorder.take())
    }

    @Test
    fun `each region takes its own transition in the same step`() {
        val machine = startRegions()

        machine.send(Ev.Tick)

        assertEquals(listOf("Y1", "Y2"), machine.configuration.leaves)
        assertEquals(listOf("exit X2", "exit X1", "enter Y1", "enter Y2"), recorder.take())
        assertEquals(2, steps.last().transitions.size)
    }

    @Test
    fun `when two regions would leave the same states, the first region wins`() {
        val machine = startRegions()
        machine.send(Ev.Tick)
        recorder.take()

        machine.send(Ev.Jump)

        assertEquals(listOf(TransitionInfo("Y1", "Out", "Jump")), steps.last().transitions)
        assertEquals(listOf("exit Y2", "exit Y1", "exit Par", "enter Out"), recorder.take())
        assertEquals(listOf("Y2", "R2", "Y1", "R1", "Par"), steps.last().exited)
    }

    @Test
    fun `a deeper state's transition wins over its ancestor's`() {
        val machine = startRegions()

        // X1 handles Leave itself; R2 has nothing, so Par's Leave is selected for it, and loses to X1's.
        machine.send(Ev.Leave)

        assertEquals(listOf(TransitionInfo("X1", "Y1", "Leave")), steps.last().transitions)
        assertEquals(listOf("Y1", "X2"), machine.configuration.leaves)
    }

    @Test
    fun `a deeper transition selected later still pre-empts an ancestor's`() {
        val machine = startRegions()

        // R1 selects Par's Stop (X1 has none); R2 then selects X2's own Stop, which pre-empts it.
        machine.send(Ev.Stop)

        assertEquals(listOf(TransitionInfo("X2", "Y2", "Stop")), steps.last().transitions)
        assertEquals(listOf("X1", "Y2"), machine.configuration.leaves)
    }

    @Test
    fun `entering one region's state from outside enters the other regions by default`() {
        val machine = startRegions()
        machine.send(Ev.Tick)
        machine.send(Ev.Jump)
        recorder.take()

        machine.send(Ev.Back)

        assertEquals(listOf("exit Out", "enter Par", "enter Y1", "enter X2"), recorder.take())
        assertEquals(listOf("Y1", "X2"), machine.configuration.leaves)
    }

    @Test
    fun `a guard can depend on another region`() {
        val machine = startRegions()

        machine.send(Ev.Num(1))
        assertEquals(listOf("X1", "X2"), machine.configuration.leaves)

        machine.send(Ev.Stop) // R2 to Y2
        machine.send(Ev.Num(1))
        assertEquals(listOf("Y1", "Y2"), machine.configuration.leaves)
    }

    private val menu = statechart<String, Ev>("Menu") {
        initial("Menu")
        state("Menu") {
            initial("M1")
            history()
            on<Ev.Leave> { goTo("Away") }
            state("M1") { on<Ev.Next> { goTo("M2") } }
            state("M2") { on<Ev.Next> { goTo("M3") } }
            state("M3")
        }
        state("Away") {
            on<Ev.Back> { goTo("Menu") }
            on<Ev.Go> { goTo("M1") }
        }
    }

    @Test
    fun `history resumes the child that was active when the state was left`() {
        val machine = menu.start()
        machine.send(Ev.Next)
        machine.send(Ev.Leave)

        machine.send(Ev.Back)

        assertEquals(listOf("M2"), machine.configuration.leaves)
    }

    @Test
    fun `an explicit target ignores history`() {
        val machine = menu.start()
        machine.send(Ev.Next)
        machine.send(Ev.Leave)

        machine.send(Ev.Go)

        assertEquals(listOf("M1"), machine.configuration.leaves)
    }

    @Test
    fun `history starts from the initial child`() {
        val machine = menu.start()
        machine.send(Ev.Leave)
        machine.send(Ev.Back)

        assertEquals(listOf("M1"), machine.configuration.leaves)
    }
}

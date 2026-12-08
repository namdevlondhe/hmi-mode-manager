package dev.namdev.hmimode.statechart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticsTest {
    private val recorder = Recorder()
    private val steps = mutableListOf<Step<String, Ev>>()

    /** P(A, B) and Q: nested states with entry/exit tracing. */
    private val nested = statechart<String, Ev>("Nested") {
        initial("P")
        state("P") {
            traced(recorder, "P")
            initial("A")
            on<Ev.Go> {
                goTo("Q")
                action("act") { recorder.log += "act" }
            }
            on<Ev.Jump> { goTo("B") }
            on<Ev.Back> { goTo("P") }
            state("A") {
                traced(recorder, "A")
                on<Ev.Go> {
                    guard("never") { false }
                    goTo("B")
                }
                on<Ev.Next> { goTo("B") }
            }
            state("B") { traced(recorder, "B") }
        }
        state("Q") {
            traced(recorder, "Q")
            on<Ev.Back> { goTo("B") }
        }
    }

    private fun startNested(): StateMachine<String, Ev> = nested.start(listener = steps::add).also { recorder.take() }

    @Test
    fun `start enters the initial states parent first`() {
        val machine = nested.start(listener = steps::add)

        assertEquals(listOf("enter P", "enter A"), recorder.take())
        assertEquals(listOf("P", "A"), machine.configuration.states)
        assertEquals(listOf("A"), machine.configuration.leaves)
        assertEquals(Trigger.Start, steps.single().trigger)
        assertEquals(listOf("P", "A"), steps.single().entered)
    }

    @Test
    fun `the innermost state handles an event first`() {
        val machine = startNested()

        assertTrue(machine.send(Ev.Next))

        assertEquals(listOf("exit A", "enter B"), recorder.take())
        assertEquals(listOf("B"), machine.configuration.leaves)
    }

    @Test
    fun `when the child's guards fail the parent handles the event, actions run between exits and entries`() {
        val machine = startNested()

        machine.send(Ev.Go)

        assertEquals(listOf("exit A", "exit P", "act", "enter Q"), recorder.take())
        assertEquals(listOf(TransitionInfo("P", "Q", "Go / act")), steps.last().transitions)
        assertEquals(listOf("A", "P"), steps.last().exited)
    }

    @Test
    fun `a transition from a parent to its own child does not leave the parent`() {
        val machine = startNested()

        machine.send(Ev.Jump)

        assertEquals(listOf("exit A", "enter B"), recorder.take())
        assertTrue(machine.isActive("P"))
    }

    @Test
    fun `a transition to the state itself leaves and re-enters it`() {
        val machine = startNested()
        machine.send(Ev.Next)
        recorder.take()

        machine.send(Ev.Back)

        assertEquals(listOf("exit B", "exit P", "enter P", "enter A"), recorder.take())
    }

    @Test
    fun `entering a nested target from outside enters its ancestors first`() {
        val machine = startNested()
        machine.send(Ev.Go)
        recorder.take()

        machine.send(Ev.Back)

        assertEquals(listOf("exit Q", "enter P", "enter B"), recorder.take())
        assertEquals(listOf("P", "B"), machine.configuration.states)
    }

    @Test
    fun `an event nothing handles is reported as ignored`() {
        val machine = startNested()

        assertFalse(machine.send(Ev.Tick))

        assertTrue(steps.last().ignored)
        assertEquals(listOf("A"), machine.configuration.leaves)
        assertTrue(recorder.take().isEmpty())
    }

    @Test
    fun `stop leaves every state innermost first`() {
        val machine = startNested()

        machine.stop()

        assertEquals(listOf("exit A", "exit P"), recorder.take())
        assertTrue(machine.configuration.isEmpty())
        assertFalse(machine.isRunning)
        assertEquals(Trigger.Stop, steps.last().trigger)
        assertThrows(IllegalStateException::class.java) { machine.send(Ev.Next) }
    }

    @Test
    fun `a machine starts once and takes events only after starting`() {
        val machine = nested.newMachine()

        assertThrows(IllegalStateException::class.java) { machine.send(Ev.Next) }
        machine.start()
        assertThrows(IllegalStateException::class.java) { machine.start() }
    }

    @Test
    fun `isActive rejects states that are not in the chart`() {
        val machine = startNested()

        assertThrows(IllegalArgumentException::class.java) { machine.isActive("Z") }
    }

    @Test
    fun `events sent from an action are processed after the current step`() {
        val chart = statechart<String, Ev>("Chain") {
            initial("A")
            state("A") {
                on<Ev.Go> {
                    goTo("B")
                    action("send Next") {
                        send(Ev.Next)
                        recorder.log += "sent"
                    }
                }
            }
            state("B") {
                traced(recorder, "B")
                on<Ev.Next> { goTo("C") }
            }
            state("C")
        }
        val machine = chart.start(listener = steps::add)

        assertTrue(machine.send(Ev.Go))

        assertEquals(listOf("sent", "enter B", "exit B"), recorder.take())
        assertEquals(listOf("C"), machine.configuration.leaves)
        assertEquals(listOf(Trigger.Event(Ev.Go), Trigger.Event(Ev.Next)), steps.drop(1).map { it.trigger })
    }

    @Test
    fun `guards see the event and the active states`() {
        val chart = statechart<String, Ev>("Guards") {
            initial("A")
            state("A") {
                on<Ev.Num> {
                    guard("big") { event.value > 10 }
                    goTo("Big")
                }
                on<Ev.Num> {
                    guard("in A") { isActive("A") }
                    goTo("Small")
                }
            }
            state("Big")
            state("Small")
        }

        assertEquals(listOf("Big"), chart.start().apply { send(Ev.Num(11)) }.configuration.leaves)
        assertEquals(listOf("Small"), chart.start().apply { send(Ev.Num(3)) }.configuration.leaves)
    }

    @Test
    fun `if an action throws, the machine fails and refuses further events`() {
        val chart = statechart<String, Ev>("Failing") {
            initial("A")
            state("A") {
                on<Ev.Go> {
                    goTo("B")
                    action("explode") { error("boom") }
                }
            }
            state("B")
        }
        val machine = chart.start()

        val error = assertThrows(IllegalStateException::class.java) { machine.send(Ev.Go) }

        assertEquals("boom", error.message)
        assertFalse(machine.isRunning)
        val refused = assertThrows(IllegalStateException::class.java) { machine.send(Ev.Go) }
        assertTrue(refused.message!!.contains("failed earlier"))
    }
}

package dev.namdev.hmimode.statechart

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class TimerTest {
    private val clock = ManualScheduler()
    private val steps = mutableListOf<Step<String, Ev>>()
    private var allowed = true

    private val chart = statechart<String, Ev>("Timers") {
        initial("Idle")
        state("Idle") { on<Ev.Go> { goTo("Wait") } }
        state("Wait") {
            after(5.seconds) { goTo("Done") }
            on<Ev.Back> { goTo("Idle") }
            on<Ev.Next> { goTo("Wait") }
        }
        state("Done") {
            after(1.seconds) {
                guard("allowed") { allowed }
                goTo("Idle")
            }
        }
    }

    private val machine = chart.start(clock, steps::add)

    private fun leaves() = machine.configuration.leaves

    @Test
    fun `a timer fires once its state has been active for the delay`() {
        machine.send(Ev.Go)

        clock.advanceBy(4.seconds)
        assertEquals(listOf("Wait"), leaves())

        clock.advanceBy(1.seconds)
        assertEquals(listOf("Done"), leaves())
        assertEquals(Trigger.Timeout("Wait", 5.seconds), steps.last().trigger)
        assertEquals(listOf(TransitionInfo("Wait", "Done", "after 5s")), steps.last().transitions)
    }

    @Test
    fun `leaving the state cancels its timer`() {
        machine.send(Ev.Go)
        clock.advanceBy(3.seconds)

        machine.send(Ev.Back)

        assertEquals(0, clock.pendingCount)
        clock.advanceBy(10.seconds)
        assertEquals(listOf("Idle"), leaves())
    }

    @Test
    fun `re-entering the state restarts its timer`() {
        machine.send(Ev.Go)
        clock.advanceBy(3.seconds)

        machine.send(Ev.Next)

        clock.advanceBy(4.seconds)
        assertEquals(listOf("Wait"), leaves())
        clock.advanceBy(1.seconds)
        assertEquals(listOf("Done"), leaves())
    }

    @Test
    fun `a timer whose guard fails does nothing`() {
        allowed = false
        machine.send(Ev.Go)
        clock.advanceBy(5.seconds)
        val stepsBefore = steps.size

        clock.advanceBy(1.seconds)

        assertEquals(listOf("Done"), leaves())
        assertEquals(stepsBefore, steps.size)
    }

    @Test
    fun `timers chain within one advance, in due order`() {
        machine.send(Ev.Go)

        clock.advanceBy(6.seconds)

        assertEquals(listOf("Idle"), leaves())
        assertEquals(6.seconds, clock.now)
    }

    @Test
    fun `stopping cancels running timers`() {
        machine.send(Ev.Go)

        machine.stop()

        assertEquals(0, clock.pendingCount)
    }
}

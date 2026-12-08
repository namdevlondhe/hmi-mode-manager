package dev.namdev.hmimode.coroutines

import dev.namdev.hmimode.statechart.Step
import dev.namdev.hmimode.statechart.statechart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class StatechartRunnerTest {

    sealed interface Signal {
        data object Arm : Signal
        data object Disarm : Signal
        data object Count : Signal
    }

    private val exits = mutableListOf<String>()
    private var counted = 0

    private val alarm = statechart<String, Signal>("Alarm") {
        initial("Disarmed")
        state("Disarmed") {
            on<Signal.Arm> { goTo("Arming") }
            on<Signal.Count> { action("count") { counted++ } }
        }
        state("Arming") {
            after(10.seconds) { goTo("Armed") }
            on<Signal.Disarm> { goTo("Disarmed") }
        }
        state("Armed") {
            onExit("log") { exits += "Armed" }
            on<Signal.Disarm> { goTo("Disarmed") }
        }
    }

    @Test
    fun `configuration follows events in order`() = runTest {
        val runner = StatechartRunner(alarm, backgroundScope)
        runCurrent()
        assertEquals(listOf("Disarmed"), runner.configuration.value.leaves)

        runner.send(Signal.Arm)
        runner.send(Signal.Disarm)
        runner.send(Signal.Arm)
        runCurrent()

        assertEquals(listOf("Arming"), runner.configuration.value.leaves)
    }

    @Test
    fun `timers run on the coroutine clock`() = runTest {
        val runner = StatechartRunner(alarm, backgroundScope)
        runner.send(Signal.Arm)
        runCurrent()

        advanceTimeBy(9.seconds)
        runCurrent()
        assertEquals(listOf("Arming"), runner.configuration.value.leaves)

        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(listOf("Armed"), runner.configuration.value.leaves)
    }

    @Test
    fun `a cancelled timer never fires`() = runTest {
        val runner = StatechartRunner(alarm, backgroundScope)
        runner.send(Signal.Arm)
        runCurrent()
        advanceTimeBy(5.seconds)
        runner.send(Signal.Disarm)
        runCurrent()

        advanceTimeBy(30.seconds)
        runCurrent()

        assertEquals(listOf("Disarmed"), runner.configuration.value.leaves)
    }

    @Test
    fun `steps include ignored events`() = runTest {
        val runner = StatechartRunner(alarm, backgroundScope)
        val steps = mutableListOf<Step<String, Signal>>()
        backgroundScope.launch { runner.steps.collect { steps += it } }
        runCurrent()

        runner.send(Signal.Disarm)
        runCurrent()

        assertTrue(steps.single().ignored)
    }

    @Test
    fun `close runs exit actions and later sends are refused`() = runTest {
        val runner = StatechartRunner(alarm, backgroundScope)
        runner.send(Signal.Arm)
        runCurrent()
        advanceTimeBy(10.seconds)
        runCurrent()

        runner.close()
        runner.join()

        assertEquals(listOf("Armed"), exits)
        assertTrue(runner.configuration.value.isEmpty())
        assertFalse(runner.send(Signal.Disarm))
    }

    @Test
    fun `events sent from many threads are all processed`() = runBlocking {
        val runner = StatechartRunner(alarm, this)
        val senders = 8
        val perSender = 500

        (1..senders).map {
            async(Dispatchers.Default) { repeat(perSender) { runner.send(Signal.Count) } }
        }.awaitAll()
        runner.close()
        withTimeout(10.seconds) { runner.join() }

        assertEquals(senders * perSender, counted)
    }

    @Test
    fun `the configuration flow can be awaited`() = runTest {
        val runner = StatechartRunner(alarm, backgroundScope)
        runner.send(Signal.Arm)

        val armed = async { runner.configuration.first { "Armed" in it } }
        advanceTimeBy(11.seconds)

        assertEquals(listOf("Armed"), armed.await().leaves)
    }
}

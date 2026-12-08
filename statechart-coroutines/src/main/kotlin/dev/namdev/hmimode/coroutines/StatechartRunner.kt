package dev.namdev.hmimode.coroutines

import dev.namdev.hmimode.statechart.Cancellable
import dev.namdev.hmimode.statechart.Configuration
import dev.namdev.hmimode.statechart.StateMachine
import dev.namdev.hmimode.statechart.Statechart
import dev.namdev.hmimode.statechart.Step
import dev.namdev.hmimode.statechart.TimerScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Runs a [Statechart] inside [scope], one message at a time.
 *
 * - [send] is safe to call from any thread, for example a `CarPropertyManager` callback on a binder thread.
 *   Events are processed in the order they were sent, on [scope]'s dispatcher.
 * - `after(...)` timers use [delay], so they follow the test scheduler's virtual time in `runTest`.
 * - The machine starts in a coroutine of [scope]: with `Dispatchers.Main.immediate` (as in `viewModelScope`) that
 *   happens before the constructor returns. [close] stops it after the queued events, running exit actions;
 *   cancelling [scope] stops processing without running them.
 * - If an action or guard throws, the exception fails the coroutine, as any uncaught exception in [scope] would.
 */
public class StatechartRunner<S : Any, E : Any>(
    chart: Statechart<S, E>,
    private val scope: CoroutineScope,
    stepBufferSize: Int = DEFAULT_STEP_BUFFER,
) {
    private sealed interface Message {
        class Event(val event: Any) : Message
        class Run(val action: () -> Unit) : Message
        data object Close : Message
    }

    private val inbox = Channel<Message>(Channel.UNLIMITED)
    private val mutableConfiguration = MutableStateFlow(Configuration.empty<S>())
    private val mutableSteps = MutableSharedFlow<Step<S, E>>(
        extraBufferCapacity = stepBufferSize,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** The active states, updated after every step. Empty until the machine has started. */
    public val configuration: StateFlow<Configuration<S>> = mutableConfiguration.asStateFlow()

    /**
     * Every step, including ignored events. Slow collectors miss the oldest steps rather than slowing the
     * machine down.
     */
    public val steps: SharedFlow<Step<S, E>> = mutableSteps.asSharedFlow()

    private val machine: StateMachine<S, E> = chart.newMachine(
        scheduler = CoroutineTimerScheduler(),
        listener = { step ->
            mutableConfiguration.value = step.configuration
            mutableSteps.tryEmit(step)
        },
    )

    private val job: Job = scope.launch {
        machine.start()
        for (message in inbox) {
            when (message) {
                is Message.Event -> {
                    @Suppress("UNCHECKED_CAST")
                    machine.send(message.event as E)
                }
                is Message.Run -> message.action()
                Message.Close -> {
                    machine.stop()
                    break
                }
            }
        }
    }

    /** Queues [event]. Returns false if the runner is closed. */
    public fun send(event: E): Boolean = inbox.trySend(Message.Event(event)).isSuccess

    /** Stops the machine after the events already queued, running exit actions. Later sends are dropped. */
    public fun close() {
        inbox.trySend(Message.Close)
        inbox.close()
    }

    /** Waits until the machine has stopped, after [close]. */
    public suspend fun join() {
        job.join()
    }

    private inner class CoroutineTimerScheduler : TimerScheduler {
        override fun schedule(delay: Duration, action: () -> Unit): Cancellable {
            val timer = scope.launch {
                delay(delay)
                inbox.trySend(Message.Run(action))
            }
            return Cancellable { timer.cancel() }
        }
    }

    private companion object {
        const val DEFAULT_STEP_BUFFER = 64
    }
}

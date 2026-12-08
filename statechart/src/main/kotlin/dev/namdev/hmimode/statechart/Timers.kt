package dev.namdev.hmimode.statechart

import kotlin.time.Duration

/** A scheduled timer that can be cancelled. Cancelling twice, or after it ran, does nothing. */
public fun interface Cancellable {
    public fun cancel()
}

/**
 * Runs `after(delay)` timers for a [StateMachine].
 *
 * The machine is not thread-safe, so [schedule]'s action must run on the thread (or in the serialized context)
 * that uses the machine. `StatechartRunner` in `statechart-coroutines` does this with coroutines;
 * [ManualScheduler] does it with a virtual clock for tests.
 */
public fun interface TimerScheduler {
    public fun schedule(delay: Duration, action: () -> Unit): Cancellable

    public companion object {
        /** For charts without timers. [Statechart.newMachine] refuses it for a chart that has timers. */
        public val None: TimerScheduler = TimerScheduler { _, _ ->
            throw UnsupportedOperationException("This machine was created without a TimerScheduler")
        }
    }
}

/**
 * A virtual clock: timers run only inside [advanceBy], in due-time order, on the calling thread.
 * Use it in tests, or to drive a simulation step by step.
 */
public class ManualScheduler : TimerScheduler {
    private class Entry(val due: Duration, val sequence: Long, val action: () -> Unit)

    private val pending = mutableListOf<Entry>()
    private var nextSequence = 0L

    /** Virtual time since this scheduler was created. */
    public var now: Duration = Duration.ZERO
        private set

    /** Timers scheduled and neither run nor cancelled yet. */
    public val pendingCount: Int get() = pending.size

    override fun schedule(delay: Duration, action: () -> Unit): Cancellable {
        val entry = Entry(now + delay, nextSequence++, action)
        pending += entry
        return Cancellable { pending.remove(entry) }
    }

    /** Moves the clock forward by [duration], running every timer that falls due, earliest first. */
    public fun advanceBy(duration: Duration) {
        require(!duration.isNegative()) { "Time only moves forward" }
        val end = now + duration
        while (true) {
            val next = pending
                .filter { it.due <= end }
                .minWithOrNull(compareBy<Entry> { it.due }.thenBy { it.sequence })
                ?: break
            pending.remove(next)
            now = next.due
            next.action()
        }
        now = end
    }
}

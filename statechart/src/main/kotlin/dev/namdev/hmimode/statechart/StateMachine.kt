package dev.namdev.hmimode.statechart

import java.util.TreeSet

/**
 * A running instance of a [Statechart].
 *
 * Semantics follow UML/SCXML statecharts:
 * - **Run-to-completion.** Each event is fully processed (exit actions, transition actions, entry actions) before
 *   the next one. Events sent from actions, listeners or timers during a step are queued and processed, in order,
 *   before the outer [send] returns.
 * - **Innermost first.** For each active leaf state, the leaf's own transitions are tried first, then its
 *   parent's, and so on. In parallel regions, each region selects its own transition; if two would leave the
 *   same states, the one from the deeper state wins, then the one declared first.
 * - **Local transitions.** A transition from a compound state to one of its own descendants does not leave and
 *   re-enter the compound state. A transition to the state itself does.
 *
 * Not thread-safe: use it from one thread, or through `StatechartRunner` in `statechart-coroutines`.
 */
// The public API, the queue and the timers stay together; the set arithmetic of a step lives in StepPlanner.
@Suppress("TooManyFunctions")
public class StateMachine<S : Any, E : Any> internal constructor(
    public val chart: Statechart<S, E>,
    private val scheduler: TimerScheduler,
    private val listener: MachineListener<S, E>?,
) {
    private enum class Status { New, Running, Stopped, Failed }

    private sealed interface Pending<S : Any, E : Any> {
        class Event<S : Any, E : Any>(val event: E) : Pending<S, E>
        class Timer<S : Any, E : Any>(val handle: TimerHandle<S, E>) : Pending<S, E>
        class Stop<S : Any, E : Any> : Pending<S, E>
    }

    private class TimerHandle<S : Any, E : Any>(val transition: Transition<S, E>) {
        var cancelled = false
        var cancellable: Cancellable? = null
    }

    private var status = Status.New
    private var busy = false
    private val active = TreeSet<Node<S, E>>(compareBy { it.order })
    private val history = HashMap<Node<S, E>, Node<S, E>>()
    private val timers = HashMap<Node<S, E>, MutableList<TimerHandle<S, E>>>()
    private val queue = ArrayDeque<Pending<S, E>>()
    private val planner = StepPlanner(chart.root)

    /** The active states. Empty before [start] and after [stop]. */
    public val configuration: Configuration<S>
        get() = Configuration(
            states = active.map { it.id!! },
            leaves = active.filter { it.kind == StateKind.Atomic }.map { it.id!! },
        )

    /** True between [start] and [stop], unless an action or guard threw. */
    public val isRunning: Boolean get() = status == Status.Running

    /** Whether [state] is active. Throws if [state] is not part of the chart. */
    public fun isActive(state: S): Boolean = chart.node(state) in active

    /** Enters the initial states. Can be called once. */
    public fun start() {
        check(status == Status.New) { "The machine for \"${chart.name}\" was already started" }
        status = Status.Running
        process { enterInitialStates() }
    }

    /**
     * Processes [event] to completion. Returns true if a transition handled it. While the machine is busy (called
     * from an action, a listener or a timer), the event is queued instead, and this returns false.
     */
    public fun send(event: E): Boolean {
        checkRunning()
        if (busy) {
            queue.addLast(Pending.Event(event))
            return false
        }
        var handled = false
        process { handled = handleEvent(event) }
        return handled
    }

    /** Leaves every active state, running exit actions innermost first, and cancels all timers. */
    public fun stop() {
        if (status != Status.Running) return
        if (busy) {
            queue.addLast(Pending.Stop())
        } else {
            process { exitAll() }
        }
    }

    private fun checkRunning() {
        check(status != Status.New) { "Call start() before sending events to \"${chart.name}\"" }
        check(status != Status.Stopped) { "The machine for \"${chart.name}\" was stopped" }
        check(status != Status.Failed) { "The machine for \"${chart.name}\" failed earlier: an action or guard threw" }
    }

    /** Runs [block], then everything it queued. If anything throws, the machine is marked as failed. */
    private inline fun process(block: () -> Unit) {
        busy = true
        var completed = false
        try {
            block()
            while (status == Status.Running) {
                when (val next = queue.removeFirstOrNull() ?: break) {
                    is Pending.Event -> handleEvent(next.event)
                    is Pending.Timer -> handleTimer(next.handle)
                    is Pending.Stop -> exitAll()
                }
            }
            completed = true
        } finally {
            busy = false
            if (!completed) {
                status = Status.Failed
                queue.clear()
                cancelAllTimers()
            }
        }
    }

    private fun handleEvent(event: E): Boolean {
        val transitions = planner.removeConflicts(selectTransitions(event), active)
        microstep(Trigger.Event(event), transitions)
        return transitions.isNotEmpty()
    }

    private fun handleTimer(handle: TimerHandle<S, E>) {
        if (handle.cancelled) return
        val transition = handle.transition
        val trigger = Trigger.Timeout(transition.source.id!!, transition.delay!!)
        if (guardsPass(transition, trigger)) microstep(trigger, listOf(transition))
    }

    private fun onTimerFired(handle: TimerHandle<S, E>) {
        if (handle.cancelled || status != Status.Running) return
        if (busy) queue.addLast(Pending.Timer(handle)) else process { handleTimer(handle) }
    }

    private fun selectTransitions(event: E): List<Transition<S, E>> {
        val enabled = LinkedHashSet<Transition<S, E>>()
        for (leaf in active.filter { it.kind == StateKind.Atomic }) {
            var node: Node<S, E>? = leaf
            while (node != null && !node.isRoot) {
                val match = node.transitions.firstOrNull { it.eventType!!.isInstance(event) && guardsPass(it, event) }
                if (match != null) {
                    enabled += match
                    break
                }
                node = node.parent
            }
        }
        return enabled.toList()
    }

    private fun guardsPass(transition: Transition<S, E>, event: Any?): Boolean {
        if (transition.guards.isEmpty()) return true
        val scope = GuardScope<S, E, Any?>(event, this)
        return transition.guards.all { it.value(scope) }
    }

    private fun microstep(trigger: Trigger<S, E>, transitions: List<Transition<S, E>>) {
        val exiting = planner.exiting(transitions, active)
        exiting.filter { it.history }.forEach { state -> history[state] = state.children.first { it in active } }
        exiting.forEach { exitState(it, trigger) }

        transitions.filter { it.actions.isNotEmpty() }.forEach { transition ->
            val scope = ActionScope<S, E, Any?>(if (trigger is Trigger.Event) trigger.event else trigger, this)
            transition.actions.forEach { it.value(scope) }
        }

        val entering = planner.entering(transitions, history)
        entering.forEach { enterState(it, trigger) }

        report(trigger, transitions.map { it.info() }, exiting, entering)
    }

    private fun enterInitialStates() {
        val entering = planner.initialStates()
        entering.forEach { enterState(it, Trigger.Start) }
        report(Trigger.Start, emptyList(), emptyList(), entering)
    }

    private fun exitAll() {
        val exiting = active.sortedByDescending { it.order }
        exiting.forEach { exitState(it, Trigger.Stop) }
        status = Status.Stopped
        queue.clear()
        report(Trigger.Stop, emptyList(), exiting, emptyList())
    }

    private fun enterState(node: Node<S, E>, trigger: Trigger<S, E>) {
        active += node
        if (node.entryActions.isNotEmpty()) {
            val scope = StateActionScope(trigger, this)
            node.entryActions.forEach { it.value(scope) }
        }
        node.timers.forEach { transition ->
            val handle = TimerHandle(transition)
            timers.getOrPut(node) { mutableListOf() } += handle
            handle.cancellable = scheduler.schedule(transition.delay!!) { onTimerFired(handle) }
        }
    }

    private fun exitState(node: Node<S, E>, trigger: Trigger<S, E>) {
        timers.remove(node)?.forEach(::cancel)
        if (node.exitActions.isNotEmpty()) {
            val scope = StateActionScope(trigger, this)
            node.exitActions.forEach { it.value(scope) }
        }
        active -= node
    }

    private fun cancel(handle: TimerHandle<S, E>) {
        handle.cancelled = true
        handle.cancellable?.cancel()
    }

    private fun cancelAllTimers() {
        timers.values.flatten().forEach(::cancel)
        timers.clear()
    }

    private fun report(
        trigger: Trigger<S, E>,
        transitions: List<TransitionInfo<S>>,
        exited: List<Node<S, E>>,
        entered: List<Node<S, E>>,
    ) {
        listener?.onStep(Step(trigger, transitions, exited.map { it.id!! }, entered.map { it.id!! }, configuration))
    }
}

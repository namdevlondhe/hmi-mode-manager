package dev.namdev.hmimode.statechart

import kotlin.time.Duration

@DslMarker
public annotation class StatechartDsl

/**
 * Defines a statechart. States are values of [S] (usually an enum), events are values of [E] (usually a sealed
 * interface). The definition is checked when this function returns: see [InvalidStatechartException].
 *
 * ```
 * val chart = statechart<Mode, Event>("Doors") {
 *     initial(Closed)
 *     state(Closed) { on<Open> { guard("unlocked") { !event.locked }; goTo(Opened) } }
 *     state(Opened) { on<Close> { goTo(Closed) } }
 * }
 * ```
 */
public fun <S : Any, E : Any> statechart(name: String, block: ChartBuilder<S, E>.() -> Unit): Statechart<S, E> {
    val registry = Registry<S, E>()
    val builder = ChartBuilder(registry)
    builder.block()
    return Statechart.build(name, builder.node, registry)
}

/** Collects the states and the problems found while the DSL runs. */
internal class Registry<S : Any, E : Any> {
    val nodes = LinkedHashMap<S, Node<S, E>>()
    val problems = mutableListOf<String>()

    fun add(node: Node<S, E>) {
        val id = node.id!!
        if (nodes.containsKey(id)) problems += "State $id is declared more than once" else nodes[id] = node
    }
}

/** Declares child states. Shared by the chart itself and by every state. */
@StatechartDsl
public sealed class StateContainer<S : Any, E : Any>(
    internal val node: Node<S, E>,
    internal val registry: Registry<S, E>,
) {
    /** The child entered when this state is entered without a more specific target. */
    public fun initial(state: S) {
        if (node.initialId != null) registry.problems += "${node.name} declares initial(...) more than once"
        node.initialId = state
    }

    /** Declares an atomic state, or a compound one if [block] declares children. */
    public fun state(id: S, block: StateBuilder<S, E>.() -> Unit = {}) {
        child(id, parallel = false, block)
    }

    /** Declares a parallel state: each child is a region, and all regions are active together. */
    public fun parallel(id: S, block: StateBuilder<S, E>.() -> Unit) {
        child(id, parallel = true, block)
    }

    private fun child(id: S, parallel: Boolean, block: StateBuilder<S, E>.() -> Unit) {
        val child = Node(id, node, parallel)
        node.children += child
        registry.add(child)
        StateBuilder(child, registry).block()
    }
}

/** The top level of a chart: declare the top-level states and the initial one. */
public class ChartBuilder<S : Any, E : Any> internal constructor(
    registry: Registry<S, E>,
) : StateContainer<S, E>(Node(null, null, isParallel = false), registry)

/** Declares the behaviour of one state. */
public class StateBuilder<S : Any, E : Any> internal constructor(
    node: Node<S, E>,
    registry: Registry<S, E>,
) : StateContainer<S, E>(node, registry) {

    /**
     * Shallow history: when this compound state is entered without a more specific target, it resumes the child
     * that was active when it was last left, instead of [initial]. The first time, [initial] is used.
     */
    public fun history() {
        node.history = true
    }

    /** Runs [action] each time this state is entered. [label] is shown in diagrams. */
    public fun onEntry(label: String, action: StateActionScope<S, E>.() -> Unit) {
        node.entryActions += Labeled(label, action)
    }

    /** Runs [action] each time this state is left. [label] is shown in diagrams. */
    public fun onExit(label: String, action: StateActionScope<S, E>.() -> Unit) {
        node.exitActions += Labeled(label, action)
    }

    /**
     * Declares a transition taken when an event of type [T] arrives while this state (or a descendant without its
     * own matching transition) is active. Transitions are tried in declaration order; the first whose guards all
     * pass is taken. Without [TransitionBuilder.goTo] it is an internal transition: its actions run and no state
     * is left or entered.
     */
    public inline fun <reified T : E> on(noinline block: TransitionBuilder<S, E, T>.() -> Unit) {
        on(T::class.java, T::class.java.simpleName, block)
    }

    /** As [on], with an explicit trigger name for diagrams. */
    public inline fun <reified T : E> on(trigger: String, noinline block: TransitionBuilder<S, E, T>.() -> Unit) {
        on(T::class.java, trigger, block)
    }

    @PublishedApi
    internal fun <T : E> on(type: Class<T>, trigger: String, block: TransitionBuilder<S, E, T>.() -> Unit) {
        val builder = TransitionBuilder<S, E, T>(registry, "${node.name} on $trigger")
        builder.block()
        node.transitions += builder.build(node, type, null, trigger)
    }

    /**
     * Declares a transition taken when this state has been active for [delay]. The timer starts when the state is
     * entered and is cancelled when it is left. A chart with timers needs a [TimerScheduler].
     */
    public fun after(delay: Duration, block: TransitionBuilder<S, E, Trigger.Timeout<S>>.() -> Unit) {
        val trigger = "after $delay"
        val builder = TransitionBuilder<S, E, Trigger.Timeout<S>>(registry, "${node.name} $trigger")
        builder.block()
        if (!delay.isPositive()) registry.problems += "${node.name}: after($delay) needs a positive delay"
        node.timers += builder.build(node, null, delay, trigger)
    }
}

/** Declares guards, a target and actions of one transition. [T] is the type of the triggering event. */
@StatechartDsl
public class TransitionBuilder<S : Any, E : Any, T> internal constructor(
    private val registry: Registry<S, E>,
    private val where: String,
) {
    private val guards = mutableListOf<Labeled<GuardFn<S, E>>>()
    private val actions = mutableListOf<Labeled<ActionFn<S, E>>>()
    private var target: S? = null

    /**
     * Adds a condition. Several guards must all pass. Guards should be quick and free of side effects: they run
     * before any state changes, possibly more than once per event.
     */
    public fun guard(label: String, predicate: GuardScope<S, E, T>.() -> Boolean) {
        @Suppress("UNCHECKED_CAST")
        guards += Labeled(label, predicate as GuardFn<S, E>)
    }

    /** The state to go to. Omit it for an internal transition. */
    public fun goTo(state: S) {
        if (target != null) registry.problems += "$where: goTo(...) is called more than once"
        target = state
    }

    /** Runs [block] between leaving the old states and entering the new ones. */
    public fun action(label: String, block: ActionScope<S, E, T>.() -> Unit) {
        @Suppress("UNCHECKED_CAST")
        actions += Labeled(label, block as ActionFn<S, E>)
    }

    internal fun build(source: Node<S, E>, type: Class<*>?, delay: Duration?, trigger: String) =
        Transition(source, type, delay, trigger, guards.toList(), target, actions.toList())
}

/** What guards and actions can ask the machine. */
@StatechartDsl
public sealed class MachineScope<S : Any, E : Any>(internal val machine: StateMachine<S, E>) {
    /** Whether [state] is active right now, for example a state in another parallel region. */
    public fun isActive(state: S): Boolean = machine.isActive(state)
}

/** Receiver of a guard: the triggering [event] plus [isActive]. */
public class GuardScope<S : Any, E : Any, out T> internal constructor(
    public val event: T,
    machine: StateMachine<S, E>,
) : MachineScope<S, E>(machine)

/** Receiver of a transition action. */
public class ActionScope<S : Any, E : Any, out T> internal constructor(
    public val event: T,
    machine: StateMachine<S, E>,
) : MachineScope<S, E>(machine) {
    /** Queues [event]. It is processed after the current step has finished (run-to-completion). */
    public fun send(event: E) {
        machine.send(event)
    }
}

/** Receiver of entry and exit actions. */
public class StateActionScope<S : Any, E : Any> internal constructor(
    /** Why the state is being entered or left. */
    public val trigger: Trigger<S, E>,
    machine: StateMachine<S, E>,
) : MachineScope<S, E>(machine) {
    /** Queues [event]. It is processed after the current step has finished (run-to-completion). */
    public fun send(event: E) {
        machine.send(event)
    }
}

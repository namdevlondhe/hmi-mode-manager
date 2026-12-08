package dev.namdev.hmimode.statechart

import kotlin.time.Duration

/** What kind of state a node is. */
public enum class StateKind {
    /** Has no child states. */
    Atomic,

    /** Has child states, and exactly one of them is active while it is active. */
    Compound,

    /** Has child states (regions), and all of them are active while it is active. */
    Parallel,
}

/** Read-only description of one state, for tools and UIs such as a state tree. */
public class StateInfo<S : Any> internal constructor(
    public val id: S,
    /** The enclosing state, or null for a top-level state. */
    public val parent: S?,
    public val kind: StateKind,
    /** 0 for top-level states. */
    public val depth: Int,
    /** The child entered by default, for a compound state. */
    public val initial: S?,
    /** Whether re-entering this state resumes the child that was active when it was left. */
    public val hasHistory: Boolean,
) {
    override fun toString(): String = "StateInfo($id, $kind, depth=$depth)"
}

/** What caused a step. */
public sealed interface Trigger<out S : Any, out E : Any> {
    /** The machine entered its initial states. */
    public data object Start : Trigger<Nothing, Nothing>

    /** The machine was stopped and left every state. */
    public data object Stop : Trigger<Nothing, Nothing>

    /** An event was sent to the machine. */
    public data class Event<out E : Any>(public val event: E) : Trigger<Nothing, E>

    /** An `after(delay)` timer of [state] ran out. */
    public data class Timeout<out S : Any>(public val state: S, public val delay: Duration) : Trigger<S, Nothing>
}

/** One transition taken during a step. [target] is null for an internal transition (actions only). */
public data class TransitionInfo<S : Any>(public val source: S, public val target: S?, public val label: String)

/**
 * The result of processing one trigger: the transitions taken, the states left and entered (in the order their
 * actions ran), and the active states afterwards.
 */
public data class Step<S : Any, E : Any>(
    public val trigger: Trigger<S, E>,
    public val transitions: List<TransitionInfo<S>>,
    public val exited: List<S>,
    public val entered: List<S>,
    public val configuration: Configuration<S>,
) {
    /** True when an event arrived and no transition handled it. */
    public val ignored: Boolean get() = trigger is Trigger.Event && transitions.isEmpty()
}

/** Receives every step a machine takes, including ignored events. Called on the machine's thread. */
public fun interface MachineListener<S : Any, E : Any> {
    public fun onStep(step: Step<S, E>)
}

/** The set of active states. */
public class Configuration<S : Any> internal constructor(
    /** Every active state, parents before children, in declaration order. */
    public val states: List<S>,
    /** The active states without an active child: one per active region. */
    public val leaves: List<S>,
) {
    private val lookup = states.toHashSet()

    public operator fun contains(state: S): Boolean = state in lookup

    public fun isEmpty(): Boolean = states.isEmpty()

    override fun equals(other: Any?): Boolean = other is Configuration<*> && other.states == states

    override fun hashCode(): Int = states.hashCode()

    override fun toString(): String = leaves.joinToString(prefix = "[", postfix = "]")

    public companion object {
        /** The configuration of a machine that has not started, or has stopped. */
        public fun <S : Any> empty(): Configuration<S> = Configuration(emptyList(), emptyList())
    }
}

internal class Labeled<T>(val label: String, val value: T)

internal typealias GuardFn<S, E> = GuardScope<S, E, Any?>.() -> Boolean
internal typealias ActionFn<S, E> = ActionScope<S, E, Any?>.() -> Unit
internal typealias StateActionFn<S, E> = StateActionScope<S, E>.() -> Unit

/** One state in the definition tree. The root has no id and is never part of a configuration. */
internal class Node<S : Any, E : Any>(
    val id: S?,
    val parent: Node<S, E>?,
    val isParallel: Boolean,
) {
    val children = mutableListOf<Node<S, E>>()
    var initialId: S? = null
    var initial: Node<S, E>? = null
    var history = false
    val entryActions = mutableListOf<Labeled<StateActionFn<S, E>>>()
    val exitActions = mutableListOf<Labeled<StateActionFn<S, E>>>()
    val transitions = mutableListOf<Transition<S, E>>()
    val timers = mutableListOf<Transition<S, E>>()

    /** Position in a pre-order walk: parents before children, siblings in declaration order. */
    var order = 0
    val depth: Int = if (parent == null) -1 else parent.depth + 1

    val isRoot: Boolean get() = parent == null
    val name: String get() = id?.toString() ?: "(root)"
    val kind: StateKind
        get() = when {
            isParallel -> StateKind.Parallel
            children.isEmpty() -> StateKind.Atomic
            else -> StateKind.Compound
        }

    /** True when this node is strictly inside [other]. */
    fun isDescendantOf(other: Node<S, E>): Boolean {
        var current = parent
        while (current != null) {
            if (current === other) return true
            current = current.parent
        }
        return false
    }

    fun isSelfOrDescendantOf(other: Node<S, E>): Boolean = this === other || isDescendantOf(other)

    fun allTransitions(): List<Transition<S, E>> = transitions + timers

    override fun toString(): String = name
}

/** A transition as declared. [eventType] is null for an `after(delay)` timer. */
internal class Transition<S : Any, E : Any>(
    val source: Node<S, E>,
    val eventType: Class<*>?,
    val delay: Duration?,
    val trigger: String,
    val guards: List<Labeled<GuardFn<S, E>>>,
    val targetId: S?,
    val actions: List<Labeled<ActionFn<S, E>>>,
) {
    var target: Node<S, E>? = null

    val label: String
        get() = buildString {
            append(trigger)
            if (guards.isNotEmpty()) append(guards.joinToString(" and ", prefix = " [", postfix = "]") { it.label })
            if (actions.isNotEmpty()) append(actions.joinToString(", ", prefix = " / ") { it.label })
        }

    fun info(): TransitionInfo<S> = TransitionInfo(source.id!!, target?.id, label)

    override fun toString(): String = "${source.name} --$label--> ${target?.name ?: "(internal)"}"
}

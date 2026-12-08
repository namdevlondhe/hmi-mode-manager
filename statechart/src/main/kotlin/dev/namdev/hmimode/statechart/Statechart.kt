package dev.namdev.hmimode.statechart

/** Thrown by [statechart] when the definition has errors. [problems] lists every one of them. */
public class InvalidStatechartException(
    public val chartName: String,
    public val problems: List<String>,
) : IllegalArgumentException(
    "Statechart \"$chartName\" has ${problems.size} problem(s):\n" + problems.joinToString("\n") { "  - $it" },
)

/**
 * A checked, immutable statechart definition. Create one with [statechart], then run it with [newMachine].
 * One definition can run any number of machines.
 */
public class Statechart<S : Any, E : Any> private constructor(
    public val name: String,
    internal val root: Node<S, E>,
    internal val nodes: Map<S, Node<S, E>>,
) {
    /** Every state, parents before children, in declaration order. */
    public val states: List<StateInfo<S>> = nodes.values.map { node ->
        StateInfo(
            id = node.id!!,
            parent = node.parent?.id,
            kind = node.kind,
            depth = node.depth,
            initial = node.initial?.id,
            hasHistory = node.history,
        )
    }

    internal val hasTimers: Boolean = nodes.values.any { it.timers.isNotEmpty() }

    internal fun node(state: S): Node<S, E> =
        nodes[state] ?: throw IllegalArgumentException("$state is not a state of statechart \"$name\"")

    /**
     * Creates a machine for this chart. Call [StateMachine.start] to enter the initial states.
     * A chart with `after(...)` timers needs a real [scheduler].
     */
    public fun newMachine(
        scheduler: TimerScheduler = TimerScheduler.None,
        listener: MachineListener<S, E>? = null,
    ): StateMachine<S, E> {
        require(!hasTimers || scheduler !== TimerScheduler.None) {
            "Statechart \"$name\" uses after(...) timers: pass a TimerScheduler to newMachine()"
        }
        return StateMachine(this, scheduler, listener)
    }

    /** Creates a machine and starts it. */
    public fun start(
        scheduler: TimerScheduler = TimerScheduler.None,
        listener: MachineListener<S, E>? = null,
    ): StateMachine<S, E> = newMachine(scheduler, listener).also { it.start() }

    override fun toString(): String = "Statechart($name, ${nodes.size} states)"

    internal companion object {
        fun <S : Any, E : Any> build(name: String, root: Node<S, E>, registry: Registry<S, E>): Statechart<S, E> {
            var order = 0
            fun number(node: Node<S, E>) {
                node.order = order++
                node.children.forEach(::number)
            }
            number(root)

            val problems = registry.problems.toMutableList()
            val nodes = registry.nodes
            checkStructure(root, nodes, problems)
            if (problems.isEmpty()) {
                val reached = reachableStates(root)
                nodes.values.filter { it !in reached }.forEach {
                    problems += "State ${it.name} can never be entered: no transition or initial leads to it"
                }
            }
            if (problems.isNotEmpty()) throw InvalidStatechartException(name, problems)
            return Statechart(name, root, nodes)
        }

        private fun <S : Any, E : Any> checkStructure(
            root: Node<S, E>,
            nodes: Map<S, Node<S, E>>,
            problems: MutableList<String>,
        ) {
            if (root.children.isEmpty()) problems += "The chart declares no states"
            (listOf(root) + nodes.values).forEach { node ->
                checkInitial(node, nodes, problems)
                if (node.history && node.kind != StateKind.Compound) {
                    problems += "${node.name}: history() needs a compound state (one with child states)"
                }
                if (node.isParallel && node.children.size < 2) {
                    problems += "Parallel state ${node.name} needs at least two regions"
                }
                node.allTransitions().forEach { transition ->
                    val targetId = transition.targetId ?: return@forEach
                    transition.target = nodes[targetId]
                    if (transition.target == null) {
                        problems += "${node.name} on ${transition.trigger}: $targetId is not a state of this chart"
                    }
                }
                checkShadowing(node, problems)
            }
        }

        private fun <S : Any, E : Any> checkInitial(
            node: Node<S, E>,
            nodes: Map<S, Node<S, E>>,
            problems: MutableList<String>,
        ) {
            val initialId = node.initialId
            val where = if (node.isRoot) "The chart" else node.name
            when {
                node.kind == StateKind.Compound && initialId == null ->
                    problems += "$where has child states but no initial(...)"
                node.kind != StateKind.Compound && initialId != null ->
                    problems += "$where: initial(...) only applies to a state with child states (not parallel)"
                initialId != null -> {
                    val initial = nodes[initialId]
                    if (initial?.parent !== node) {
                        problems += "$where: initial($initialId) must name one of its direct child states"
                    } else {
                        node.initial = initial
                    }
                }
            }
        }

        /** A transition is dead if an earlier one in the same state takes the same events and has no guard. */
        private fun <S : Any, E : Any> checkShadowing(node: Node<S, E>, problems: MutableList<String>) {
            node.transitions.forEachIndexed { index, later ->
                val earlier = node.transitions.take(index).firstOrNull {
                    it.guards.isEmpty() && it.eventType!!.isAssignableFrom(later.eventType!!)
                }
                if (earlier != null) {
                    problems += "${node.name}: the transition on ${later.trigger} can never be taken, " +
                        "because the earlier transition on ${earlier.trigger} has no guard"
                }
            }
        }

        /** Every state some sequence of transitions can enter, starting from the initial states. */
        private fun <S : Any, E : Any> reachableStates(root: Node<S, E>): Set<Node<S, E>> {
            val reached = HashSet<Node<S, E>>()
            val enteredByDefault = HashSet<Node<S, E>>()

            fun enter(node: Node<S, E>, byDefault: Boolean) {
                // A state first reached as the ancestor of a target may later be targeted itself.
                if (byDefault && enteredByDefault.add(node)) node.initial?.let { enter(it, byDefault = true) }
                if (!reached.add(node)) return
                if (node.isParallel) node.children.forEach { enter(it, byDefault = true) }
                node.parent?.let { enter(it, byDefault = false) }
                if (node.parent?.isParallel == true) node.parent.children.forEach { enter(it, byDefault = true) }
                node.allTransitions().forEach { transition -> transition.target?.let { enter(it, byDefault = true) } }
            }

            enter(root, byDefault = true)
            return reached
        }
    }
}

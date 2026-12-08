package dev.namdev.hmimode.statechart.export

import dev.namdev.hmimode.statechart.Node
import dev.namdev.hmimode.statechart.Statechart
import dev.namdev.hmimode.statechart.Transition

/** What both exporters need: stable identifiers, and where each transition is drawn. */
internal class DiagramModel<S : Any, E : Any>(chart: Statechart<S, E>) {
    val root: Node<S, E> = chart.root
    private val nodes: List<Node<S, E>> = chart.nodes.values.toList()
    private val ids: Map<Node<S, E>, String> = assignIds(nodes)

    val transitions: List<Transition<S, E>> = nodes.flatMap { it.allTransitions() }

    fun id(node: Node<S, E>): String = ids.getValue(node)

    /** Entry and exit actions plus internal transitions, as UML state compartment lines. */
    fun descriptions(node: Node<S, E>): List<String> =
        node.entryActions.map { "entry / ${it.label}" } +
            node.exitActions.map { "exit / ${it.label}" } +
            node.allTransitions().filter { it.target == null }.map { it.label }

    /** The innermost state that contains both ends of [transition] (and is not one of them). */
    fun scopeOf(transition: Transition<S, E>): Node<S, E> {
        val target = transition.target!!
        var scope = transition.source.parent!!
        while (!target.isDescendantOf(scope)) scope = scope.parent!!
        return scope
    }

    /** The child of [scope] that is [node] or contains it. */
    fun childOf(scope: Node<S, E>, node: Node<S, E>): Node<S, E> {
        var current = node
        while (current.parent !== scope) current = current.parent!!
        return current
    }

    private companion object {
        private val UNSAFE = Regex("[^A-Za-z0-9_]")

        fun <S : Any, E : Any> assignIds(nodes: List<Node<S, E>>): Map<Node<S, E>, String> {
            val used = HashSet<String>()
            return nodes.associateWith { node ->
                val safe = node.name.replace(UNSAFE, "_")
                val base = if (safe.firstOrNull()?.isLetter() == true) safe else "S_$safe"
                var id = base
                var suffix = 2
                while (!used.add(id)) id = "${base}_${suffix++}"
                id
            }
        }
    }
}

package dev.namdev.hmimode.statechart.export

import dev.namdev.hmimode.statechart.Node
import dev.namdev.hmimode.statechart.StateKind
import dev.namdev.hmimode.statechart.Statechart
import dev.namdev.hmimode.statechart.Transition

/**
 * Renders the chart as a Mermaid `stateDiagram-v2`, which GitHub and many wikis draw from Markdown.
 *
 * Mermaid has limits that PlantUML does not, so this export adapts the chart and says so in the labels:
 * - An arrow can only join states declared in the same composite state. An arrow that crosses a composite's
 *   border is drawn from (or to) that composite, and its label names the real state: `after 8s (from Hold)`.
 * - A composite state cannot show text lines without losing its title, so its entry and exit actions, internal
 *   transitions and transitions to its own children go into a note next to it.
 * - There is no history symbol: the initial arrow of a composite with history is labelled `history`.
 */
public fun Statechart<*, *>.toMermaid(): String = MermaidWriter(DiagramModel(this)).write(name)

private class MermaidWriter<S : Any, E : Any>(private val model: DiagramModel<S, E>) {
    private class Arrow(val from: String, val to: String, val label: String)

    private val out = StringBuilder()
    private val arrowsByScope = HashMap<Node<S, E>, MutableList<Arrow>>()
    private val notes = HashMap<Node<S, E>, MutableList<String>>()

    init {
        model.transitions.filter { it.target != null }.forEach(::place)
    }

    fun write(title: String): String {
        line(0, "stateDiagram-v2")
        line(1, "%% Generated from the \"$title\" statechart by hmi-mode-manager. Do not edit by hand.")
        body(model.root, 1)
        return out.toString()
    }

    private fun place(transition: Transition<S, E>) {
        val source = transition.source
        val target = transition.target!!
        if (target.isDescendantOf(source)) {
            // A transition to one of the source's own children: listed in the source's note.
            noteLines(source) += "${transition.label} → ${target.name}"
            return
        }
        var scope = model.scopeOf(transition)
        while (scope.isParallel) scope = scope.parent!!
        val from = model.childOf(scope, source)
        val to = model.childOf(scope, target)
        val via = listOfNotNull(
            "from ${source.name}".takeIf { from !== source },
            "to ${target.name}".takeIf { to !== target },
        )
        val label = transition.label + if (via.isEmpty()) "" else via.joinToString(", ", " (", ")")
        arrowsByScope.getOrPut(scope) { mutableListOf() } += Arrow(model.id(from), model.id(to), label)
    }

    private fun noteLines(node: Node<S, E>) = notes.getOrPut(node) { mutableListOf() }

    private fun body(node: Node<S, E>, indent: Int) {
        node.initial?.let { initial ->
            line(indent, "[*] --> ${model.id(initial)}" + if (node.history) " : history" else "")
        }
        node.children.forEachIndexed { index, child ->
            if (index > 0 && node.isParallel) line(indent, "--")
            declare(child, indent)
        }
        arrowsByScope[node].orEmpty().forEach { line(indent, "${it.from} --> ${it.to} : ${text(it.label)}") }
        node.children.filter { it.kind != StateKind.Atomic }.forEach { child ->
            val lines = model.descriptions(child) + notes[child].orEmpty()
            if (lines.isNotEmpty()) {
                line(indent, "note right of ${model.id(child)}")
                lines.forEach { line(indent + 1, text(it)) }
                line(indent, "end note")
            }
        }
    }

    private fun declare(node: Node<S, E>, indent: Int) {
        val id = model.id(node)
        if (node.kind == StateKind.Atomic) {
            val descriptions = model.descriptions(node)
            when {
                descriptions.isNotEmpty() -> {
                    // The first description line becomes the title, so repeat the name first.
                    line(indent, "$id : ${text(node.name)}")
                    descriptions.forEach { line(indent, "$id : ${text(it)}") }
                }
                id != node.name -> line(indent, "state \"${text(node.name)}\" as $id")
                else -> line(indent, id)
            }
        } else {
            line(indent, "state $id {")
            body(node, indent + 1)
            line(indent, "}")
        }
    }

    private fun line(indent: Int, text: String) {
        out.append("    ".repeat(indent)).append(text).append('\n')
    }

    // ';' ends a Mermaid statement and '#' starts an entity code.
    private fun text(value: String) = value.replace('\n', ' ').replace(";", ",").replace("#", "#35;")
}

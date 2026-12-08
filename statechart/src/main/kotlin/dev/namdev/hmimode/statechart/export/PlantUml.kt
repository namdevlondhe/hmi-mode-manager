package dev.namdev.hmimode.statechart.export

import dev.namdev.hmimode.statechart.Node
import dev.namdev.hmimode.statechart.StateKind
import dev.namdev.hmimode.statechart.Statechart

/**
 * Renders the chart as a PlantUML state diagram: composite and parallel states, history (`[H]`), guards and
 * actions on arrows, entry/exit actions and internal transitions inside the states.
 *
 * @param sideBySideRegions draw parallel regions next to each other (`||`) instead of stacking them (`--`).
 */
public fun Statechart<*, *>.toPlantUml(sideBySideRegions: Boolean = false): String =
    PlantUmlWriter(DiagramModel(this), sideBySideRegions).write(name)

private class PlantUmlWriter<S : Any, E : Any>(
    private val model: DiagramModel<S, E>,
    private val sideBySideRegions: Boolean,
) {
    private val out = StringBuilder()

    // Arrows go in the block of the innermost state that holds both ends; across parallel regions, outside it.
    private val arrowsByScope = model.transitions.filter { it.target != null }.groupBy { transition ->
        var scope = model.scopeOf(transition)
        while (scope.isParallel) scope = scope.parent!!
        scope
    }

    fun write(title: String): String {
        line(0, "@startuml")
        line(0, "' Generated from the \"$title\" statechart by hmi-mode-manager. Do not edit by hand.")
        line(0, "title ${text(title)}")
        line(0, "hide empty description")
        line(0, "")
        body(model.root, 0)
        line(0, "@enduml")
        return out.toString()
    }

    private fun body(node: Node<S, E>, indent: Int) {
        node.children.forEachIndexed { index, child ->
            if (index > 0 && node.isParallel) line(indent, if (sideBySideRegions) "||" else "--")
            declare(child, indent)
        }
        node.initial?.let { initial ->
            if (node.history) {
                line(indent, "[*] --> [H]")
                line(indent, "[H] --> ${model.id(initial)}")
            } else {
                line(indent, "[*] --> ${model.id(initial)}")
            }
        }
        arrowsByScope[node].orEmpty().forEach { transition ->
            val arrow = "${model.id(transition.source)} --> ${model.id(transition.target!!)}"
            line(indent, "$arrow : ${text(transition.label)}")
        }
    }

    private fun declare(node: Node<S, E>, indent: Int) {
        val id = model.id(node)
        val header = if (id == node.name) "state $id" else "state \"${text(node.name)}\" as $id"
        if (node.kind == StateKind.Atomic) {
            line(indent, header)
        } else {
            line(indent, "$header {")
            body(node, indent + 1)
            line(indent, "}")
        }
        model.descriptions(node).forEach { line(indent, "$id : ${text(it)}") }
    }

    private fun line(indent: Int, text: String) {
        out.append("  ".repeat(indent)).append(text).append('\n')
    }

    private fun text(value: String) = value.replace("\n", "\\n")
}

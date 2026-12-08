package dev.namdev.hmimode.statechart

/**
 * The set arithmetic of a step, kept apart from the machine so it has no side effects: which transitions win,
 * which states they leave and which they enter. The rules are those of SCXML's algorithm, with UML local
 * transitions for a compound state that targets its own descendant.
 */
internal class StepPlanner<S : Any, E : Any>(private val root: Node<S, E>) {

    /** Of two transitions that would leave the same states, keep the one from the deeper source, else the first. */
    fun removeConflicts(enabled: List<Transition<S, E>>, active: Set<Node<S, E>>): List<Transition<S, E>> {
        val kept = mutableListOf<Transition<S, E>>()
        for (candidate in enabled) {
            val candidateExits = exitSet(candidate, active)
            val conflicting = kept.filter { exitSet(it, active).any(candidateExits::contains) }
            if (conflicting.all { candidate.source.isDescendantOf(it.source) }) {
                kept -= conflicting.toSet()
                kept += candidate
            }
        }
        return kept
    }

    /** The states [transitions] leave, innermost first. */
    fun exiting(transitions: List<Transition<S, E>>, active: Set<Node<S, E>>): List<Node<S, E>> =
        transitions.flatMap { exitSet(it, active) }.distinct().sortedByDescending { it.order }

    /** The states [transitions] enter, outermost first, given the children remembered by [history]. */
    fun entering(transitions: List<Transition<S, E>>, history: Map<Node<S, E>, Node<S, E>>): List<Node<S, E>> {
        val entering = LinkedHashSet<Node<S, E>>()
        transitions.forEach { transition ->
            val target = transition.target ?: return@forEach
            addWithDefaults(target, entering, history)
            addAncestors(target, domain(transition)!!, entering, history)
        }
        return entering.sortedBy { it.order }
    }

    /** The states entered when the machine starts. */
    fun initialStates(): List<Node<S, E>> {
        val entering = LinkedHashSet<Node<S, E>>()
        addWithDefaults(root, entering, emptyMap())
        entering -= root
        return entering.sortedBy { it.order }
    }

    private fun exitSet(transition: Transition<S, E>, active: Set<Node<S, E>>): List<Node<S, E>> {
        val domain = domain(transition) ?: return emptyList()
        return active.filter { it.isDescendantOf(domain) }
    }

    /** The state whose descendants a transition leaves and enters, or null for an internal transition. */
    private fun domain(transition: Transition<S, E>): Node<S, E>? {
        val target = transition.target ?: return null
        val source = transition.source
        val isLocal = target.isDescendantOf(source) && source.kind == StateKind.Compound
        return if (isLocal) source else nearestCompoundAncestor(source, target)
    }

    /** The nearest compound proper ancestor of [source] that also contains [target]. */
    private fun nearestCompoundAncestor(source: Node<S, E>, target: Node<S, E>): Node<S, E> {
        var ancestor = source.parent
        while (ancestor != null && (ancestor.isParallel || !target.isDescendantOf(ancestor))) {
            ancestor = ancestor.parent
        }
        return ancestor ?: root
    }

    /** Adds [node] and the descendants it enters by default: the initial child (or history), or every region. */
    private fun addWithDefaults(
        node: Node<S, E>,
        entering: MutableSet<Node<S, E>>,
        history: Map<Node<S, E>, Node<S, E>>,
    ) {
        entering += node
        when (node.kind) {
            StateKind.Atomic -> Unit
            StateKind.Compound -> {
                val child = history[node].takeIf { node.history } ?: node.initial!!
                addWithDefaults(child, entering, history)
            }
            StateKind.Parallel -> node.children.forEach { addRegionIfMissing(it, entering, history) }
        }
    }

    /** Adds the ancestors of [node] below [domain]; a parallel ancestor also enters its other regions. */
    private fun addAncestors(
        node: Node<S, E>,
        domain: Node<S, E>,
        entering: MutableSet<Node<S, E>>,
        history: Map<Node<S, E>, Node<S, E>>,
    ) {
        var ancestor = node.parent
        while (ancestor != null && ancestor !== domain) {
            entering += ancestor
            if (ancestor.isParallel) ancestor.children.forEach { addRegionIfMissing(it, entering, history) }
            ancestor = ancestor.parent
        }
    }

    private fun addRegionIfMissing(
        region: Node<S, E>,
        entering: MutableSet<Node<S, E>>,
        history: Map<Node<S, E>, Node<S, E>>,
    ) {
        if (entering.none { it.isSelfOrDescendantOf(region) }) addWithDefaults(region, entering, history)
    }
}

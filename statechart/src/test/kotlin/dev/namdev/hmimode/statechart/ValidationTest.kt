package dev.namdev.hmimode.statechart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class ValidationTest {

    private fun problemsOf(block: ChartBuilder<String, Ev>.() -> Unit): List<String> =
        assertThrows(InvalidStatechartException::class.java) { statechart("Test", block) }.problems

    @Test
    fun `a valid chart builds and lists its states parents first`() {
        val chart = statechart<String, Ev>("Valid") {
            initial("A")
            state("A") {
                initial("A1")
                state("A1") { on<Ev.Go> { goTo("B") } }
            }
            state("B")
        }

        assertEquals(listOf("A", "A1", "B"), chart.states.map { it.id })
        assertEquals(listOf(0, 1, 0), chart.states.map { it.depth })
        assertEquals(listOf(StateKind.Compound, StateKind.Atomic, StateKind.Atomic), chart.states.map { it.kind })
        assertEquals("A1", chart.states.first().initial)
    }

    @Test
    fun `duplicate states are reported`() {
        val problems = problemsOf {
            initial("A")
            state("A")
            state("A")
        }
        assertEquals(listOf("State A is declared more than once"), problems)
    }

    @Test
    fun `a compound state needs an initial child, and it must be a direct child`() {
        val problems = problemsOf {
            initial("A")
            state("A") {
                state("A1")
            }
            state("B") {
                initial("A1")
                state("B1")
            }
        }
        assertEquals(
            listOf(
                "A has child states but no initial(...)",
                "B: initial(A1) must name one of its direct child states",
            ),
            problems,
        )
    }

    @Test
    fun `the chart itself needs states and an initial one`() {
        assertEquals(listOf("The chart declares no states"), problemsOf {})
        assertEquals(listOf("The chart has child states but no initial(...)"), problemsOf { state("A") })
    }

    @Test
    fun `targets must exist`() {
        val problems = problemsOf {
            initial("A")
            state("A") { on<Ev.Go> { goTo("Nowhere") } }
        }
        assertEquals(listOf("A on Go: Nowhere is not a state of this chart"), problems)
    }

    @Test
    fun `parallel states need two regions and take no initial, and history needs children`() {
        val problems = problemsOf {
            initial("P")
            parallel("P") {
                initial("R")
                history()
                state("R")
            }
        }
        assertEquals(
            listOf(
                "P: initial(...) only applies to a state with child states (not parallel)",
                "P: history() needs a compound state (one with child states)",
                "Parallel state P needs at least two regions",
            ),
            problems,
        )
    }

    @Test
    fun `a transition after an unguarded one for the same event, or a supertype, is dead`() {
        val problems = problemsOf {
            initial("A")
            state("A") {
                on<Ev> { goTo("B") }
                on<Ev.Num> { goTo("C") }
            }
            state("B") {
                on<Ev.Go> { guard("first") { true }; goTo("A") }
                on<Ev.Go> { goTo("C") }
            }
            state("C")
        }
        assertEquals(
            listOf("A: the transition on Num can never be taken, because the earlier transition on Ev has no guard"),
            problems,
        )
    }

    @Test
    fun `states nothing leads to are reported`() {
        val problems = problemsOf {
            initial("A")
            state("A") { on<Ev.Go> { goTo("B") } }
            state("B")
            state("Island") { on<Ev.Go> { goTo("A") } }
        }
        assertEquals(listOf("State Island can never be entered: no transition or initial leads to it"), problems)
    }

    @Test
    fun `a state first reached as an ancestor still counts its initial child as reachable`() {
        statechart<String, Ev>("Ancestors") {
            initial("A")
            state("A") {
                on<Ev.Go> { goTo("C2") }
                on<Ev.Back> { goTo("C") }
            }
            state("C") {
                initial("C1")
                state("C1")
                state("C2")
            }
        }
    }

    @Test
    fun `timers need a positive delay, and goTo is called once`() {
        val problems = problemsOf {
            initial("A")
            state("A") {
                after(Duration.ZERO) { goTo("B") }
                on<Ev.Go> {
                    goTo("A")
                    goTo("B")
                }
            }
            state("B")
        }
        assertEquals(
            listOf("A on Go: goTo(...) is called more than once", "A: after(0s) needs a positive delay"),
            problems.sorted(),
        )
    }

    @Test
    fun `every problem is reported at once, in the exception message too`() {
        val error = assertThrows(InvalidStatechartException::class.java) {
            statechart<String, Ev>("Broken") {
                initial("A")
                state("A") { on<Ev.Go> { goTo("X") } }
                state("A")
            }
        }
        assertEquals(2, error.problems.size)
        assertTrue(error.message!!.startsWith("Statechart \"Broken\" has 2 problem(s):"))
    }

    @Test
    fun `a chart with timers cannot run without a scheduler`() {
        val chart = statechart<String, Ev>("Timed") {
            initial("A")
            state("A") { after(1.seconds) { goTo("B") } }
            state("B")
        }
        assertThrows(IllegalArgumentException::class.java) { chart.newMachine() }
    }
}

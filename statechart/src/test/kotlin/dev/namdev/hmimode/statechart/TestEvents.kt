package dev.namdev.hmimode.statechart

/** Events shared by the engine tests. States in these tests are plain strings. */
sealed interface Ev {
    data object Go : Ev
    data object Next : Ev
    data object Back : Ev
    data object Leave : Ev
    data object Tick : Ev
    data object Jump : Ev
    data object Stop : Ev
    data class Num(val value: Int) : Ev
}

/** Records entry, exit and transition actions in the order they run. */
class Recorder {
    val log = mutableListOf<String>()

    fun take(): List<String> = log.toList().also { log.clear() }
}

/** Adds entry and exit actions that write "enter X" and "exit X" to [recorder]. */
fun StateBuilder<String, Ev>.traced(recorder: Recorder, name: String) {
    onEntry("enter $name") { recorder.log += "enter $name" }
    onExit("exit $name") { recorder.log += "exit $name" }
}

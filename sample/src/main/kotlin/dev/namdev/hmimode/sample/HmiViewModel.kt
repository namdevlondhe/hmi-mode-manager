package dev.namdev.hmimode.sample

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.namdev.hmimode.coroutines.StatechartRunner
import dev.namdev.hmimode.sample.signals.VehicleSignals
import dev.namdev.hmimode.statechart.Configuration
import dev.namdev.hmimode.statechart.StateInfo
import dev.namdev.hmimode.statechart.Step
import dev.namdev.hmimode.statechart.Trigger
import dev.namdev.hmimode.vehicle.Gear
import dev.namdev.hmimode.vehicle.HmiState
import dev.namdev.hmimode.vehicle.HmiView
import dev.namdev.hmimode.vehicle.ValetPin
import dev.namdev.hmimode.vehicle.VehicleEvent
import dev.namdev.hmimode.vehicle.hmiModeChart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The vehicle signals as last seen, for the controls panel. */
data class VehicleInputs(val ignitionOn: Boolean = false, val gear: Gear = Gear.Park, val speedKmh: Int = 0)

/** One line of the step log: what happened, and which transitions it caused. */
data class LogLine(val id: Long, val trigger: String, val result: String, val ignored: Boolean)

data class SampleUiState(
    val view: HmiView = HmiView(),
    val active: Configuration<HmiState> = Configuration.empty(),
    val vehicle: VehicleInputs = VehicleInputs(),
    /** True when gear, speed and ignition come from the vehicle HAL rather than the on-screen simulator. */
    val liveSignals: Boolean = false,
    val log: List<LogLine> = emptyList(),
    val notice: String? = null,
)

/**
 * Feeds vehicle signals and HMI actions into the mode chart and exposes what to draw. Every decision about
 * modes is the chart's; this class only translates.
 */
class HmiViewModel(private val signals: VehicleSignals?) : ViewModel() {
    private val valet = ValetPin()
    private val chart = hmiModeChart(valet = valet)
    private val runner = StatechartRunner(chart, viewModelScope)
    private val vehicle = MutableStateFlow(VehicleInputs())
    private val log = MutableStateFlow<List<LogLine>>(emptyList())
    private val notice = MutableStateFlow<String?>(null)
    private var nextLogId = 0L
    private var signalsJob: Job? = null

    /** Every state of the chart, for the state tree. */
    val states: List<StateInfo<HmiState>> = chart.states

    val uiState: StateFlow<SampleUiState> =
        combine(runner.configuration, vehicle, log, notice) { active, inputs, lines, text ->
            SampleUiState(HmiView.from(active), active, inputs, signals != null, lines, text)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SampleUiState(liveSignals = signals != null))

    init {
        viewModelScope.launch { runner.steps.collect(::record) }
        connectSignals()
    }

    /** (Re)subscribes to the vehicle HAL, for example after the speed permission was granted. */
    fun connectSignals() {
        val source = signals ?: return
        signalsJob?.cancel()
        signalsJob = viewModelScope.launch { source.events().collect(::onVehicleSignal) }
    }

    /** The simulator's speed buttons: a step up or down from the current speed. */
    fun changeSpeed(deltaKmh: Int) {
        val speed = (vehicle.value.speedKmh + deltaKmh).coerceIn(0, MAX_SPEED_KMH)
        onVehicleSignal(VehicleEvent.SpeedChanged(speed.toFloat()))
    }

    /**
     * Ignition, gear or speed, from the vehicle HAL or the simulator. Every reading goes to the chart: the HAL
     * repeats speed several times a second, and a repeat is how the chart catches up when signals arrive out of
     * order (speed before the gear, say).
     */
    fun onVehicleSignal(event: VehicleEvent) {
        val inputs = vehicle.updateAndGet { before ->
            when (event) {
                VehicleEvent.IgnitionOn -> before.copy(ignitionOn = true)
                VehicleEvent.IgnitionOff -> before.copy(ignitionOn = false)
                is VehicleEvent.GearChanged -> before.copy(gear = event.gear)
                is VehicleEvent.SpeedChanged -> before.copy(speedKmh = event.kmh.roundToInt())
                else -> before
            }
        }
        runner.send(event)
        // The chart powers up in Parked. If the car is already in gear (or the HAL reported the gear before the
        // ignition), tell the chart what it missed while it was off.
        if (event == VehicleEvent.IgnitionOn) {
            if (inputs.gear != Gear.Park) runner.send(VehicleEvent.GearChanged(inputs.gear))
            if (inputs.speedKmh > 0) runner.send(VehicleEvent.SpeedChanged(inputs.speedKmh.toFloat()))
        }
    }

    /** Something the user did on the head unit: open an app, close the camera, start or end valet mode. */
    fun onUserAction(event: VehicleEvent) {
        notice.value = null
        runner.send(event)
    }

    private fun record(step: Step<HmiState, VehicleEvent>) {
        if (step.trigger == Trigger.Stop) return
        // A speed reading that changed nothing is not worth a line.
        if (step.ignored && (step.trigger as? Trigger.Event)?.event is VehicleEvent.SpeedChanged) return
        val line = LogLine(nextLogId++, describe(step.trigger), describeResult(step), step.ignored)
        log.update { (listOf(line) + it).take(LOG_LINES) }
        explain(step, valet.attemptsLeft)?.let { notice.value = it }
    }

    private companion object {
        const val MAX_SPEED_KMH = 130
        const val LOG_LINES = 12
    }
}

/** A hint for the user when the chart turned down something they asked for. */
internal fun explain(step: Step<HmiState, VehicleEvent>, attemptsLeft: Int): String? {
    val event = (step.trigger as? Trigger.Event)?.event ?: return null
    return when {
        event is VehicleEvent.ValetRequested && step.ignored ->
            "Valet mode starts only while parked, with a ${ValetPin.PIN_LENGTH}-digit PIN"
        event is VehicleEvent.ValetExitRequested && step.ignored -> "PIN entry is locked for now"
        event is VehicleEvent.ValetExitRequested && HmiState.PinLockout in step.entered ->
            "Too many wrong PINs: PIN entry is locked"
        event is VehicleEvent.ValetExitRequested && step.transitions.all { it.target == null } ->
            "Wrong PIN. $attemptsLeft attempt(s) left"
        else -> null
    }
}

/** Short text for the log, with PINs masked. */
internal fun describe(trigger: Trigger<HmiState, VehicleEvent>): String = when (trigger) {
    Trigger.Start -> "start"
    Trigger.Stop -> "stop"
    is Trigger.Timeout -> "after ${trigger.delay} in ${trigger.state}"
    is Trigger.Event -> when (val event = trigger.event) {
        is VehicleEvent.GearChanged -> "Gear ${event.gear.name.first()}"
        is VehicleEvent.SpeedChanged -> "Speed ${event.kmh.roundToInt()} km/h"
        is VehicleEvent.AppSelected -> "Open ${event.app}"
        is VehicleEvent.ValetRequested -> "Valet on, PIN ••••"
        is VehicleEvent.ValetExitRequested -> "Valet off, PIN ••••"
        else -> event.toString()
    }
}

internal fun describeResult(step: Step<HmiState, VehicleEvent>): String = when {
    step.trigger == Trigger.Start -> step.configuration.leaves.joinToString(" · ")
    step.ignored -> "ignored"
    else -> step.transitions.joinToString(" · ") { "${it.source} → ${it.target ?: "(stays)"}" }
}

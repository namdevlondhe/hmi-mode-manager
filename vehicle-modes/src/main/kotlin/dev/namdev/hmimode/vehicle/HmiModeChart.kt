package dev.namdev.hmimode.vehicle

import dev.namdev.hmimode.statechart.StateBuilder
import dev.namdev.hmimode.statechart.Statechart
import dev.namdev.hmimode.statechart.statechart
import dev.namdev.hmimode.vehicle.HmiState.Access
import dev.namdev.hmimode.vehicle.HmiState.Apps
import dev.namdev.hmimode.vehicle.HmiState.CameraHold
import dev.namdev.hmimode.vehicle.HmiState.CameraLive
import dev.namdev.hmimode.vehicle.HmiState.Driving
import dev.namdev.hmimode.vehicle.HmiState.Home
import dev.namdev.hmimode.vehicle.HmiState.Idling
import dev.namdev.hmimode.vehicle.HmiState.Media
import dev.namdev.hmimode.vehicle.HmiState.Moving
import dev.namdev.hmimode.vehicle.HmiState.Navigation
import dev.namdev.hmimode.vehicle.HmiState.Off
import dev.namdev.hmimode.vehicle.HmiState.On
import dev.namdev.hmimode.vehicle.HmiState.Owner
import dev.namdev.hmimode.vehicle.HmiState.Parked
import dev.namdev.hmimode.vehicle.HmiState.PinLockout
import dev.namdev.hmimode.vehicle.HmiState.RearCamera
import dev.namdev.hmimode.vehicle.HmiState.Screen
import dev.namdev.hmimode.vehicle.HmiState.Valet
import dev.namdev.hmimode.vehicle.HmiState.ValetActive
import dev.namdev.hmimode.vehicle.VehicleEvent.AppSelected
import dev.namdev.hmimode.vehicle.VehicleEvent.CameraDismissed
import dev.namdev.hmimode.vehicle.VehicleEvent.GearChanged
import dev.namdev.hmimode.vehicle.VehicleEvent.IgnitionOff
import dev.namdev.hmimode.vehicle.VehicleEvent.IgnitionOn
import dev.namdev.hmimode.vehicle.VehicleEvent.SpeedChanged
import dev.namdev.hmimode.vehicle.VehicleEvent.ValetExitRequested
import dev.namdev.hmimode.vehicle.VehicleEvent.ValetRequested
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The tunable numbers of the chart. */
object HmiRules {
    /** How long the camera stays up after shifting out of reverse into a forward gear. */
    val CameraHold: Duration = 8.seconds

    /** Above this speed the held camera gives way to the previous screen early. */
    const val CAMERA_HOLD_EXIT_KMH: Float = 10f

    /** How long PIN entry is blocked after too many wrong valet PINs. */
    val PinLockoutTime: Duration = 30.seconds
}

private typealias HmiStateBuilder = StateBuilder<HmiState, VehicleEvent>

/**
 * The HMI mode statechart of an invented head unit. While the ignition is on, three regions run in parallel:
 * - **Driving**: parked, idling or moving, from gear and speed. Moving applies UX restrictions.
 * - **Screen**: the app on screen, or the rear camera. Reverse always brings the camera up and the user cannot
 *   leave it while reversing; shifting to a forward gear holds it briefly for manoeuvring, then returns to the
 *   app that was open before (history).
 * - **Access**: owner or valet. Valet mode can only start while parked, hides personal data and needs the PIN to
 *   end. Too many wrong PINs lock PIN entry for a while. Valet mode survives an ignition cycle (history).
 */
fun hmiModeChart(
    effects: HmiEffects = HmiEffects,
    valet: ValetPin = ValetPin(),
): Statechart<HmiState, VehicleEvent> = statechart("HMI modes") {
    initial(Off)
    state(Off) {
        on<IgnitionOn> { goTo(On) }
    }
    parallel(On) {
        on<IgnitionOff> { goTo(Off) }
        drivingRegion(effects)
        screenRegion(effects)
        accessRegion(effects, valet)
    }
}

private fun HmiStateBuilder.drivingRegion(effects: HmiEffects) = state(Driving) {
    initial(Parked)
    state(Parked) {
        on<GearChanged> {
            guard("not P") { event.gear != Gear.Park }
            goTo(Idling)
        }
    }
    state(Idling) {
        on<GearChanged> {
            guard("P") { event.gear == Gear.Park }
            goTo(Parked)
        }
        on<SpeedChanged> {
            guard("speed > 0") { event.kmh > 0f }
            goTo(Moving)
        }
    }
    state(Moving) {
        onEntry("restrict UX") { effects.uxRestrictions(true) }
        onExit("lift UX restrictions") { effects.uxRestrictions(false) }
        on<SpeedChanged> {
            guard("speed = 0") { event.kmh <= 0f }
            goTo(Idling)
        }
        on<GearChanged> {
            guard("P") { event.gear == Gear.Park }
            goTo(Parked)
        }
    }
}

private fun HmiStateBuilder.screenRegion(effects: HmiEffects) = state(Screen) {
    initial(Apps)
    state(Apps) {
        initial(Home)
        history()
        on<GearChanged> {
            guard("R") { event.gear == Gear.Reverse }
            goTo(RearCamera)
        }
        App.entries.forEach { app ->
            on<AppSelected> {
                guard(app.name) { event.app == app }
                goTo(app.state)
            }
        }
        state(Home)
        state(Media)
        state(Navigation)
    }
    state(RearCamera) {
        initial(CameraLive)
        onEntry("show camera") { effects.rearCamera(true) }
        onExit("hide camera") { effects.rearCamera(false) }
        on<GearChanged> {
            guard("P") { event.gear == Gear.Park }
            goTo(Apps)
        }
        state(CameraLive) {
            on<GearChanged> {
                guard("D or N") { event.gear == Gear.Drive || event.gear == Gear.Neutral }
                goTo(CameraHold)
            }
        }
        state(CameraHold) {
            after(HmiRules.CameraHold) { goTo(Apps) }
            on<SpeedChanged> {
                guard("speed > ${HmiRules.CAMERA_HOLD_EXIT_KMH.toInt()} km/h") {
                    event.kmh > HmiRules.CAMERA_HOLD_EXIT_KMH
                }
                goTo(Apps)
            }
            on<GearChanged> {
                guard("R") { event.gear == Gear.Reverse }
                goTo(CameraLive)
            }
            on<CameraDismissed> { goTo(Apps) }
        }
    }
}

private fun HmiStateBuilder.accessRegion(effects: HmiEffects, valet: ValetPin) = state(Access) {
    initial(Owner)
    history()
    state(Owner) {
        on<ValetRequested> {
            guard("parked") { isActive(Parked) }
            guard("${ValetPin.PIN_LENGTH}-digit PIN") { valet.isWellFormed(event.pin) }
            goTo(Valet)
            action("store PIN") { valet.store(event.pin) }
        }
    }
    state(Valet) {
        initial(ValetActive)
        onEntry("hide personal data") { effects.personalDataHidden(true) }
        onExit("show personal data") { effects.personalDataHidden(false) }
        state(ValetActive) {
            // Tried in order: right PIN, then the last wrong attempt, then any other wrong attempt.
            on<ValetExitRequested> {
                guard("PIN matches") { valet.matches(event.pin) }
                goTo(Owner)
                action("clear PIN") { valet.clear() }
            }
            on<ValetExitRequested> {
                guard("last attempt") { valet.attemptsLeft <= 1 }
                goTo(PinLockout)
            }
            on<ValetExitRequested> {
                action("count wrong PIN") { valet.recordFailure() }
            }
        }
        state(PinLockout) {
            onEntry("reset attempts") { valet.resetAttempts() }
            after(HmiRules.PinLockoutTime) { goTo(ValetActive) }
        }
    }
}

/** The state that shows [this] app. */
val App.state: HmiState
    get() = when (this) {
        App.Home -> Home
        App.Media -> Media
        App.Navigation -> Navigation
    }

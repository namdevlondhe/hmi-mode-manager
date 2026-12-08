package dev.namdev.hmimode.vehicle

/** Every state of the HMI mode chart. The chart's structure is in [hmiModeChart]. */
enum class HmiState {
    Off,
    On,

    // Region: what the vehicle is doing (mirrors the AAOS driving states).
    Driving,
    Parked,
    Idling,
    Moving,

    // Region: what the centre display shows.
    Screen,
    Apps,
    Home,
    Media,
    Navigation,
    RearCamera,
    CameraLive,
    CameraHold,

    // Region: who may use the HMI.
    Access,
    Owner,
    Valet,
    ValetActive,
    PinLockout,
}

enum class Gear { Park, Reverse, Neutral, Drive }

enum class App { Home, Media, Navigation }

/** Inputs to the chart: vehicle signals (gear, speed, ignition) and user actions on the HMI. */
sealed interface VehicleEvent {
    data object IgnitionOn : VehicleEvent

    data object IgnitionOff : VehicleEvent

    data class GearChanged(val gear: Gear) : VehicleEvent

    data class SpeedChanged(val kmh: Float) : VehicleEvent

    data class AppSelected(val app: App) : VehicleEvent

    data object CameraDismissed : VehicleEvent

    data class ValetRequested(val pin: String) : VehicleEvent

    data class ValetExitRequested(val pin: String) : VehicleEvent
}

/**
 * Side effects the chart triggers on entry and exit. The sample app implements them; tests record them.
 * Each one is idempotent, so the vehicle can be in sync after any sequence of steps.
 */
interface HmiEffects {
    fun rearCamera(on: Boolean) = Unit

    fun uxRestrictions(on: Boolean) = Unit

    fun personalDataHidden(hidden: Boolean) = Unit

    /** Effects that do nothing, for diagrams and tests that only look at states. */
    companion object None : HmiEffects
}

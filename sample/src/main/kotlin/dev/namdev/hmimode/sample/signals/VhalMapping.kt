package dev.namdev.hmimode.sample.signals

import dev.namdev.hmimode.vehicle.Gear
import dev.namdev.hmimode.vehicle.VehicleEvent
import kotlin.math.abs

/**
 * Turns raw VHAL property values into chart events. Plain Kotlin, so it is tested on the JVM.
 * The constants are the VHAL enum values (`VehicleGear`, `VehicleIgnitionState`).
 */
object VhalMapping {
    // VehiclePropertyIds values.
    const val GEAR_SELECTION = 0x11400400
    const val PERF_VEHICLE_SPEED = 0x11600207
    const val IGNITION_STATE = 0x11400409

    // VehicleGear: a bit per gear; forward gears 1–9 are 0x10 and up.
    private const val GEAR_NEUTRAL = 0x1
    private const val GEAR_REVERSE = 0x2
    private const val GEAR_PARK = 0x4
    private const val GEAR_DRIVE = 0x8
    private const val GEAR_1 = 0x10

    // VehicleIgnitionState.
    private const val IGNITION_ACC = 3
    private const val IGNITION_ON = 4
    private const val IGNITION_START = 5

    private const val KMH_PER_MS = 3.6f

    /** The event for one property value, or null if it means nothing to the chart. */
    fun toEvent(propertyId: Int, value: Any?): VehicleEvent? = when (propertyId) {
        GEAR_SELECTION -> (value as? Int)?.let(::gear)?.let(VehicleEvent::GearChanged)
        PERF_VEHICLE_SPEED -> (value as? Float)?.let { VehicleEvent.SpeedChanged(kmh(it)) }
        IGNITION_STATE -> (value as? Int)?.let(::ignition)
        else -> null
    }

    fun gear(value: Int): Gear? = when {
        value == GEAR_PARK -> Gear.Park
        value == GEAR_REVERSE -> Gear.Reverse
        value == GEAR_NEUTRAL -> Gear.Neutral
        value == GEAR_DRIVE || value >= GEAR_1 -> Gear.Drive
        else -> null
    }

    /** VHAL speed is in m/s and negative when rolling backwards; the chart only needs how fast. */
    fun kmh(metresPerSecond: Float): Float = abs(metresPerSecond) * KMH_PER_MS

    /** The head unit is on in accessory mode too. */
    fun ignition(value: Int): VehicleEvent? = when (value) {
        IGNITION_ACC, IGNITION_ON, IGNITION_START -> VehicleEvent.IgnitionOn
        in 1..2 -> VehicleEvent.IgnitionOff // LOCK, OFF
        else -> null // UNDEFINED
    }
}

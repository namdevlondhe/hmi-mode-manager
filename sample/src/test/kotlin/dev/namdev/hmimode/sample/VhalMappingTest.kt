package dev.namdev.hmimode.sample

import dev.namdev.hmimode.sample.signals.VhalMapping
import dev.namdev.hmimode.vehicle.Gear
import dev.namdev.hmimode.vehicle.VehicleEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VhalMappingTest {

    @Test
    fun `gears map from VehicleGear bits, numbered forward gears count as drive`() {
        assertEquals(Gear.Park, VhalMapping.gear(0x4))
        assertEquals(Gear.Reverse, VhalMapping.gear(0x2))
        assertEquals(Gear.Neutral, VhalMapping.gear(0x1))
        assertEquals(Gear.Drive, VhalMapping.gear(0x8))
        assertEquals(Gear.Drive, VhalMapping.gear(0x20)) // GEAR_2
        assertNull(VhalMapping.gear(0)) // GEAR_UNKNOWN
    }

    @Test
    fun `speed is converted from metres per second, and rolling backwards counts as moving`() {
        assertEquals(36f, VhalMapping.kmh(10f), 0.001f)
        assertEquals(VehicleEvent.SpeedChanged(7.2f), VhalMapping.toEvent(VhalMapping.PERF_VEHICLE_SPEED, -2f))
    }

    @Test
    fun `accessory, on and start power the HMI, lock and off do not`() {
        assertEquals(VehicleEvent.IgnitionOn, VhalMapping.ignition(3))
        assertEquals(VehicleEvent.IgnitionOn, VhalMapping.ignition(4))
        assertEquals(VehicleEvent.IgnitionOn, VhalMapping.ignition(5))
        assertEquals(VehicleEvent.IgnitionOff, VhalMapping.ignition(1))
        assertEquals(VehicleEvent.IgnitionOff, VhalMapping.ignition(2))
        assertNull(VhalMapping.ignition(0))
    }

    @Test
    fun `values of the wrong type or other properties are dropped`() {
        assertEquals(VehicleEvent.GearChanged(Gear.Reverse), VhalMapping.toEvent(VhalMapping.GEAR_SELECTION, 2))
        assertNull(VhalMapping.toEvent(VhalMapping.GEAR_SELECTION, "R"))
        assertNull(VhalMapping.toEvent(0x1234, 1))
    }
}

package dev.namdev.hmimode.vehicle

import dev.namdev.hmimode.statechart.ManualScheduler
import dev.namdev.hmimode.statechart.Step
import dev.namdev.hmimode.vehicle.HmiView.CameraMode
import dev.namdev.hmimode.vehicle.VehicleEvent.AppSelected
import dev.namdev.hmimode.vehicle.VehicleEvent.CameraDismissed
import dev.namdev.hmimode.vehicle.VehicleEvent.GearChanged
import dev.namdev.hmimode.vehicle.VehicleEvent.IgnitionOff
import dev.namdev.hmimode.vehicle.VehicleEvent.IgnitionOn
import dev.namdev.hmimode.vehicle.VehicleEvent.SpeedChanged
import dev.namdev.hmimode.vehicle.VehicleEvent.ValetExitRequested
import dev.namdev.hmimode.vehicle.VehicleEvent.ValetRequested
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class HmiModeChartTest {
    private val effects = RecordingEffects()
    private val clock = ManualScheduler()
    private val steps = mutableListOf<Step<HmiState, VehicleEvent>>()
    private val machine = hmiModeChart(effects).start(clock, steps::add)

    private val view get() = HmiView.from(machine.configuration)

    private fun send(vararg events: VehicleEvent) = events.forEach { machine.send(it) }

    private fun shift(gear: Gear) = send(GearChanged(gear))

    @Test
    fun `ignition on starts parked, on the home screen, as the owner`() {
        assertFalse(view.poweredOn)

        send(IgnitionOn)

        assertEquals(listOf(HmiState.Parked, HmiState.Home, HmiState.Owner), machine.configuration.leaves)
        assertEquals(HmiView(poweredOn = true, driving = HmiState.Parked, app = App.Home), view)
    }

    @Test
    fun `reverse brings up the camera, and apps cannot be opened while reversing`() {
        send(IgnitionOn, AppSelected(App.Media))

        shift(Gear.Reverse)

        assertEquals(CameraMode.Live, view.camera)
        assertEquals(listOf("camera on"), effects.take())
        assertFalse(machine.send(AppSelected(App.Navigation)))
        assertFalse(machine.send(CameraDismissed))
        assertEquals(CameraMode.Live, view.camera)
    }

    @Test
    fun `after reverse to drive the camera holds, then returns to the app that was open`() {
        send(IgnitionOn, AppSelected(App.Navigation))
        shift(Gear.Reverse)
        effects.take()

        shift(Gear.Drive)
        assertEquals(CameraMode.Hold, view.camera)

        clock.advanceBy(HmiRules.CameraHold - 1.seconds)
        assertEquals(CameraMode.Hold, view.camera)
        clock.advanceBy(1.seconds)

        assertEquals(CameraMode.Hidden, view.camera)
        assertEquals(App.Navigation, view.app)
        assertEquals(listOf("camera off"), effects.take())
    }

    @Test
    fun `the held camera gives way early above the speed limit, or when dismissed`() {
        send(IgnitionOn)
        shift(Gear.Reverse)
        shift(Gear.Drive)

        send(SpeedChanged(HmiRules.CAMERA_HOLD_EXIT_KMH))
        assertEquals(CameraMode.Hold, view.camera)
        send(SpeedChanged(HmiRules.CAMERA_HOLD_EXIT_KMH + 1))
        assertEquals(CameraMode.Hidden, view.camera)

        shift(Gear.Reverse)
        shift(Gear.Neutral)
        send(CameraDismissed)
        assertEquals(CameraMode.Hidden, view.camera)
        assertEquals(0, clock.pendingCount)
    }

    @Test
    fun `shifting back to reverse during the hold goes live again, and park closes the camera`() {
        send(IgnitionOn)
        shift(Gear.Reverse)
        shift(Gear.Drive)

        shift(Gear.Reverse)
        assertEquals(CameraMode.Live, view.camera)

        shift(Gear.Park)
        assertEquals(CameraMode.Hidden, view.camera)
        assertEquals(HmiState.Parked, view.driving)
    }

    @Test
    fun `moving restricts the UX until the car stops`() {
        send(IgnitionOn)
        shift(Gear.Drive)
        assertEquals(HmiState.Idling, view.driving)

        send(SpeedChanged(30f))
        assertTrue(view.uxRestricted)

        send(SpeedChanged(0f))
        assertEquals(HmiState.Idling, view.driving)
        assertEquals(listOf("ux restricted", "ux unrestricted"), effects.take())
    }

    @Test
    fun `ignition off while moving lifts the restrictions and turns the HMI off`() {
        send(IgnitionOn)
        shift(Gear.Drive)
        send(SpeedChanged(30f))
        effects.take()

        send(IgnitionOff)

        assertEquals(HmiView(), view)
        assertEquals(listOf("ux unrestricted"), effects.take())
    }

    @Test
    fun `valet mode starts only while parked and with a well-formed PIN`() {
        send(IgnitionOn)
        shift(Gear.Drive)
        assertFalse(machine.send(ValetRequested("1234")))
        shift(Gear.Park)
        assertFalse(machine.send(ValetRequested("12a4")))

        assertTrue(machine.send(ValetRequested("1234")))

        assertTrue(view.valet)
        assertEquals(listOf("personal data hidden"), effects.take())
    }

    @Test
    fun `the right PIN ends valet mode`() {
        send(IgnitionOn, ValetRequested("2468"))

        send(ValetExitRequested("2468"))

        assertFalse(view.valet)
        assertEquals(listOf("personal data hidden", "personal data shown"), effects.take())
    }

    @Test
    fun `three wrong PINs lock PIN entry for a while`() {
        send(IgnitionOn, ValetRequested("2468"))
        send(ValetExitRequested("0000"), ValetExitRequested("1111"))
        assertFalse(view.pinLockout)

        send(ValetExitRequested("2222"))
        assertTrue(view.pinLockout)
        assertFalse(machine.send(ValetExitRequested("2468")))
        assertTrue(view.valet)

        clock.advanceBy(HmiRules.PinLockoutTime)
        assertFalse(view.pinLockout)
        send(ValetExitRequested("2468"))
        assertFalse(view.valet)
    }

    @Test
    fun `valet mode and the last app survive an ignition cycle`() {
        send(IgnitionOn, AppSelected(App.Media), ValetRequested("2468"), IgnitionOff)
        effects.take()

        send(IgnitionOn)

        assertTrue(view.valet)
        assertEquals(App.Media, view.app)
        assertEquals(listOf("personal data hidden"), effects.take())
    }

    @Test
    fun `the camera regions and driving regions react to the same gear event in one step`() {
        send(IgnitionOn)

        shift(Gear.Reverse)

        val step = steps.last()
        assertEquals(
            setOf(HmiState.Parked to HmiState.Idling, HmiState.Apps to HmiState.RearCamera),
            step.transitions.map { it.source to it.target }.toSet(),
        )
    }

    private class RecordingEffects : HmiEffects {
        private val log = mutableListOf<String>()

        fun take(): List<String> = log.toList().also { log.clear() }

        override fun rearCamera(on: Boolean) {
            log += if (on) "camera on" else "camera off"
        }

        override fun uxRestrictions(on: Boolean) {
            log += if (on) "ux restricted" else "ux unrestricted"
        }

        override fun personalDataHidden(hidden: Boolean) {
            log += if (hidden) "personal data hidden" else "personal data shown"
        }
    }
}

package dev.namdev.hmimode.sample

import dev.namdev.hmimode.sample.signals.VehicleSignals
import dev.namdev.hmimode.vehicle.App
import dev.namdev.hmimode.vehicle.Gear
import dev.namdev.hmimode.vehicle.HmiRules
import dev.namdev.hmimode.vehicle.HmiState
import dev.namdev.hmimode.vehicle.HmiView.CameraMode
import dev.namdev.hmimode.vehicle.VehicleEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HmiViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.simulator(): HmiViewModel = HmiViewModel(signals = null).also { runCurrent() }

    private val HmiViewModel.state get() = uiState.value

    @Test
    fun `simulator controls drive the chart and the readouts`() = runTest(dispatcher) {
        val viewModel = simulator()

        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        viewModel.onUserAction(VehicleEvent.AppSelected(App.Media))
        viewModel.onVehicleSignal(VehicleEvent.GearChanged(Gear.Reverse))
        runCurrent()

        assertEquals(CameraMode.Live, viewModel.state.view.camera)
        assertEquals(Gear.Reverse, viewModel.state.vehicle.gear)
        assertEquals("Gear R", viewModel.state.log.first().trigger)
        assertEquals("Parked → Idling · Apps → RearCamera", viewModel.state.log.first().result)
    }

    @Test
    fun `the camera hold runs on the coroutine clock and returns to the previous app`() = runTest(dispatcher) {
        val viewModel = simulator()
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        viewModel.onUserAction(VehicleEvent.AppSelected(App.Navigation))
        viewModel.onVehicleSignal(VehicleEvent.GearChanged(Gear.Reverse))
        viewModel.onVehicleSignal(VehicleEvent.GearChanged(Gear.Drive))
        runCurrent()
        assertEquals(CameraMode.Hold, viewModel.state.view.camera)

        advanceTimeBy(HmiRules.CameraHold)
        runCurrent()

        assertEquals(App.Navigation, viewModel.state.view.app)
        assertEquals("after 8s in CameraHold", viewModel.state.log.first().trigger)
    }

    @Test
    fun `refused valet requests explain why, and PINs never reach the log`() = runTest(dispatcher) {
        val viewModel = simulator()
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        viewModel.onVehicleSignal(VehicleEvent.GearChanged(Gear.Drive))
        viewModel.onUserAction(VehicleEvent.ValetRequested("2468"))
        runCurrent()

        assertEquals("Valet mode starts only while parked, with a 4-digit PIN", viewModel.state.notice)
        assertEquals("Valet on, PIN ••••", viewModel.state.log.first().trigger)
        assertTrue(viewModel.state.log.first().ignored)
    }

    @Test
    fun `a wrong PIN says how many attempts are left`() = runTest(dispatcher) {
        val viewModel = simulator()
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        viewModel.onUserAction(VehicleEvent.ValetRequested("2468"))
        viewModel.onUserAction(VehicleEvent.ValetExitRequested("1111"))
        runCurrent()

        assertTrue(viewModel.state.view.valet)
        assertEquals("Wrong PIN. 2 attempt(s) left", viewModel.state.notice)

        viewModel.onUserAction(VehicleEvent.ValetExitRequested("2468"))
        runCurrent()
        assertEquals(false, viewModel.state.view.valet)
        assertEquals(null, viewModel.state.notice)
    }

    @Test
    fun `repeated speed readings let the chart catch up, without filling the log`() = runTest(dispatcher) {
        val signals = MutableSharedFlow<VehicleEvent>()
        val viewModel = HmiViewModel(VehicleSignals { signals })
        runCurrent()

        // The HAL does not promise an order across properties: here speed arrives before the gear.
        listOf(
            VehicleEvent.IgnitionOn,
            VehicleEvent.SpeedChanged(30f),
            VehicleEvent.GearChanged(Gear.Drive),
            VehicleEvent.SpeedChanged(30.2f),
            VehicleEvent.SpeedChanged(30.1f),
        ).forEach { signals.emit(it) }
        runCurrent()

        assertTrue(viewModel.state.liveSignals)
        assertEquals(HmiState.Moving, viewModel.state.view.driving)
        assertEquals(30, viewModel.state.vehicle.speedKmh)
        assertEquals(listOf("Speed 30 km/h", "Gear D", "IgnitionOn"), viewModel.state.log.map { it.trigger })
    }

    @Test
    fun `powering up in gear puts the chart in the right driving state`() = runTest(dispatcher) {
        val viewModel = simulator()
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        viewModel.onVehicleSignal(VehicleEvent.GearChanged(Gear.Drive))
        viewModel.onVehicleSignal(VehicleEvent.SpeedChanged(50f))
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOff)
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        runCurrent()

        assertEquals(HmiState.Moving, viewModel.state.view.driving)
        assertEquals(listOf("Speed 50 km/h", "Gear D", "IgnitionOn"), viewModel.state.log.take(3).map { it.trigger })
    }

    @Test
    fun `vehicle signals do not wipe a notice meant for the driver`() = runTest(dispatcher) {
        val viewModel = simulator()
        viewModel.onVehicleSignal(VehicleEvent.IgnitionOn)
        viewModel.onVehicleSignal(VehicleEvent.GearChanged(Gear.Drive))
        viewModel.onUserAction(VehicleEvent.ValetRequested("2468"))
        viewModel.onVehicleSignal(VehicleEvent.SpeedChanged(20f))
        runCurrent()

        assertEquals("Valet mode starts only while parked, with a 4-digit PIN", viewModel.state.notice)
    }
}

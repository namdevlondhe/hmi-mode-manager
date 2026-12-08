package dev.namdev.hmimode.sample

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmi.theme.HmiThemeMode
import dev.namdev.hmimode.sample.ui.SampleActions
import dev.namdev.hmimode.sample.ui.SampleContent
import dev.namdev.hmimode.statechart.ManualScheduler
import dev.namdev.hmimode.statechart.StateMachine
import dev.namdev.hmimode.vehicle.App
import dev.namdev.hmimode.vehicle.Gear
import dev.namdev.hmimode.vehicle.HmiState
import dev.namdev.hmimode.vehicle.HmiView
import dev.namdev.hmimode.vehicle.VehicleEvent
import dev.namdev.hmimode.vehicle.hmiModeChart
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders the simulator for chart states reached by real events, on a wide head-unit sized screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1440dp-h800dp-land-mdpi")
class SampleContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val chart = hmiModeChart()
    private val machine: StateMachine<HmiState, VehicleEvent> = chart.start(ManualScheduler())

    private fun show(vararg events: VehicleEvent, actions: SampleActions = SampleActions()) {
        events.forEach { machine.send(it) }
        val state = SampleUiState(
            view = HmiView.from(machine.configuration),
            active = machine.configuration,
        )
        compose.setContent {
            HmiTheme(mode = HmiThemeMode.Night) { SampleContent(state, chart.states, actions) }
        }
    }

    @Test
    fun `the head unit is dark while the ignition is off`() {
        show()

        compose.onNodeWithText("Ignition off").assertExists()
        compose.onNodeWithContentDescription("Off active").assertExists()
    }

    @Test
    fun `reverse shows the camera and hides the app bar`() {
        show(VehicleEvent.IgnitionOn, VehicleEvent.GearChanged(Gear.Reverse))

        compose.onNodeWithText("REAR CAMERA").assertExists()
        compose.onNodeWithText("Media").assertDoesNotExist()
        compose.onNodeWithContentDescription("CameraLive active").assertExists()
    }

    @Test
    fun `the held camera can be closed`() {
        var dismissed = false
        show(
            VehicleEvent.IgnitionOn,
            VehicleEvent.GearChanged(Gear.Reverse),
            VehicleEvent.GearChanged(Gear.Drive),
            actions = SampleActions(dismissCamera = { dismissed = true }),
        )

        compose.onNodeWithText("Close").performClick()

        assertEquals(true, dismissed)
    }

    @Test
    fun `moving blocks video and marks the status bar`() {
        show(
            VehicleEvent.IgnitionOn,
            VehicleEvent.AppSelected(App.Media),
            VehicleEvent.GearChanged(Gear.Drive),
            VehicleEvent.SpeedChanged(50f),
        )

        compose.onNodeWithText("Video is paused while driving").assertExists()
        compose.onNodeWithText("Driving: restricted").assertExists()
        compose.onNodeWithContentDescription("Video").assertDoesNotExist()
    }

    @Test
    fun `the valet PIN button waits for four digits`() {
        var requested: String? = null
        show(VehicleEvent.IgnitionOn, actions = SampleActions(startValet = { requested = it }))

        val button = compose.onNodeWithText("Start valet mode")
        button.assertIsNotEnabled()
        compose.onNodeWithText("New valet PIN (4 digits)").performTextInput("24a68")
        button.assertIsEnabled().performClick()

        assertEquals("2468", requested)
    }

    @Test
    fun `valet mode hides personal data, and a lockout replaces PIN entry`() {
        show(
            VehicleEvent.IgnitionOn,
            VehicleEvent.ValetRequested("2468"),
            VehicleEvent.ValetExitRequested("0000"),
            VehicleEvent.ValetExitRequested("0000"),
            VehicleEvent.ValetExitRequested("0000"),
        )

        compose.onNodeWithText("Valet").assertExists()
        compose.onNodeWithText("Too many wrong PINs. PIN entry is locked for a while.").assertExists()
        compose.onNodeWithContentDescription("PinLockout active").assertExists()
    }

    @Test
    fun `tapping an app asks the chart for it`() {
        var opened: App? = null
        show(VehicleEvent.IgnitionOn, actions = SampleActions(openApp = { opened = it }))

        compose.onNodeWithText("Navigation").performClick()

        assertEquals(App.Navigation, opened)
    }
}

package dev.namdev.hmimode.sample

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmi.theme.HmiThemeMode
import dev.namdev.hmimode.sample.signals.VehicleSignals
import dev.namdev.hmimode.sample.ui.SampleActions
import dev.namdev.hmimode.sample.ui.SampleContent
import dev.namdev.hmimode.vehicle.VehicleEvent.AppSelected
import dev.namdev.hmimode.vehicle.VehicleEvent.CameraDismissed
import dev.namdev.hmimode.vehicle.VehicleEvent.GearChanged
import dev.namdev.hmimode.vehicle.VehicleEvent.IgnitionOff
import dev.namdev.hmimode.vehicle.VehicleEvent.IgnitionOn
import dev.namdev.hmimode.vehicle.VehicleEvent.ValetExitRequested
import dev.namdev.hmimode.vehicle.VehicleEvent.ValetRequested

class MainActivity : ComponentActivity() {

    private val viewModel: HmiViewModel by viewModels {
        viewModelFactory { initializer { HmiViewModel(VehicleSignals.forDevice(applicationContext)) } }
    }

    // Speed is a runtime permission on AAOS; gear and ignition are not. Resubscribe once it is granted.
    private val requestSpeed = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.connectSignals()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val automotive = packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
        if (automotive && checkSelfPermission(PERMISSION_CAR_SPEED) != PackageManager.PERMISSION_GRANTED) {
            requestSpeed.launch(PERMISSION_CAR_SPEED)
        }
        val actions = SampleActions(
            setIgnition = { on -> viewModel.onVehicleSignal(if (on) IgnitionOn else IgnitionOff) },
            selectGear = { gear -> viewModel.onVehicleSignal(GearChanged(gear)) },
            changeSpeed = viewModel::changeSpeed,
            openApp = { app -> viewModel.onUserAction(AppSelected(app)) },
            dismissCamera = { viewModel.onUserAction(CameraDismissed) },
            startValet = { pin -> viewModel.onUserAction(ValetRequested(pin)) },
            endValet = { pin -> viewModel.onUserAction(ValetExitRequested(pin)) },
        )
        setContent {
            HmiTheme(mode = HmiThemeMode.Night) {
                val state = viewModel.uiState.collectAsStateWithLifecycle()
                SampleContent(state.value, viewModel.states, actions)
            }
        }
    }

    private companion object {
        const val PERMISSION_CAR_SPEED = "android.car.permission.CAR_SPEED"
    }
}

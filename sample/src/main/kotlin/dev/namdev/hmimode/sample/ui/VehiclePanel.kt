package dev.namdev.hmimode.sample.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.namdev.hmi.components.HmiSegmentedControl
import dev.namdev.hmi.components.HmiStepper
import dev.namdev.hmi.components.HmiToggleTile
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmimode.sample.VehicleInputs
import dev.namdev.hmimode.vehicle.Gear

private const val SPEED_STEP_KMH = 10
private const val MAX_SPEED_KMH = 130

/**
 * The vehicle side of the simulator. With live signals (AAOS) it only shows what the vehicle HAL reports;
 * otherwise it lets you drive: ignition, gear and speed become chart events.
 */
@Composable
fun VehiclePanel(inputs: VehicleInputs, liveSignals: Boolean, actions: SampleActions, modifier: Modifier = Modifier) {
    Panel("Vehicle", modifier, badge = if (liveSignals) "vehicle HAL" else "simulated") {
        if (liveSignals) {
            Reading("Ignition", if (inputs.ignitionOn) "On" else "Off")
            Reading("Gear", inputs.gear.letter)
            Reading("Speed", "${inputs.speedKmh} km/h")
            Text(
                "Read from GEAR_SELECTION, PERF_VEHICLE_SPEED and IGNITION_STATE through CarPropertyManager.",
                color = HmiTheme.colors.onSurfaceMuted,
                fontSize = 14.sp,
                lineHeight = 18.sp,
            )
        } else {
            HmiToggleTile(
                label = "Ignition",
                checked = inputs.ignitionOn,
                onCheckedChange = actions.setIgnition,
                icon = Icons.Filled.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
            )
            HmiSegmentedControl(
                options = Gear.entries,
                selected = inputs.gear,
                onSelect = actions.selectGear,
                label = { it.letter },
                modifier = Modifier.fillMaxWidth(),
            )
            HmiStepper(
                value = "${inputs.speedKmh} km/h",
                onDecrement = { actions.changeSpeed(-SPEED_STEP_KMH) },
                onIncrement = { actions.changeSpeed(SPEED_STEP_KMH) },
                label = "Speed",
                canDecrement = inputs.speedKmh > 0,
                canIncrement = inputs.gear != Gear.Park && inputs.speedKmh < MAX_SPEED_KMH,
                decrementDescription = "Slow down",
                incrementDescription = "Speed up",
            )
        }
    }
}

@Composable
private fun Reading(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = HmiTheme.colors.onSurfaceMuted, fontSize = 20.sp)
        Text(value, color = HmiTheme.colors.onSurface, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

internal val Gear.letter: String get() = name.first().toString()

package dev.namdev.hmimode.sample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmimode.sample.SampleUiState
import dev.namdev.hmimode.statechart.StateInfo
import dev.namdev.hmimode.vehicle.App
import dev.namdev.hmimode.vehicle.Gear
import dev.namdev.hmimode.vehicle.HmiState

/** What the screen can ask for. Plain lambdas, so tests and previews pass their own. */
class SampleActions(
    val setIgnition: (Boolean) -> Unit = {},
    val selectGear: (Gear) -> Unit = {},
    val changeSpeed: (Int) -> Unit = {},
    val openApp: (App) -> Unit = {},
    val dismissCamera: () -> Unit = {},
    val startValet: (String) -> Unit = {},
    val endValet: (String) -> Unit = {},
)

/**
 * The simulator: vehicle controls and the step log on the left, the head unit in the middle, and the live state
 * tree on the right. On narrower screens the state tree replaces the step log.
 */
@Composable
fun SampleContent(state: SampleUiState, states: List<StateInfo<HmiState>>, actions: SampleActions) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(HmiTheme.colors.background)
            .padding(12.dp),
    ) {
        val wide = maxWidth >= 1100.dp
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier
                    .width(300.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VehiclePanel(state.vehicle, state.liveSignals, actions, Modifier.fillMaxWidth())
                val rest = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                if (wide) StepsPanel(state.log, rest) else StateTreePanel(states, state.active, rest)
            }
            HeadUnit(
                state,
                actions,
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            if (wide) {
                StateTreePanel(
                    states,
                    state.active,
                    Modifier
                        .width(280.dp)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

/** A side panel of the simulator: small type, since it is not part of the HMI. */
@Composable
internal fun Panel(
    title: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = HmiTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title.uppercase(), color = colors.onSurfaceMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (badge != null) Text(badge, color = colors.active, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        content()
    }
}

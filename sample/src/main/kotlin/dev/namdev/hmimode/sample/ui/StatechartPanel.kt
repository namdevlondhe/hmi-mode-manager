package dev.namdev.hmimode.sample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmimode.sample.LogLine
import dev.namdev.hmimode.statechart.Configuration
import dev.namdev.hmimode.statechart.StateInfo
import dev.namdev.hmimode.statechart.StateKind
import dev.namdev.hmimode.vehicle.HmiState

/** The chart's state tree, with the active states lit. */
@Composable
fun StateTreePanel(states: List<StateInfo<HmiState>>, active: Configuration<HmiState>, modifier: Modifier = Modifier) {
    Panel("Statechart", modifier) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            states.forEach { StateRow(it, it.id in active) }
        }
    }
}

/** The latest steps, newest first: what triggered each one and which transitions it took. */
@Composable
fun StepsPanel(log: List<LogLine>, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    // A keyed list keeps its old first item in view when lines are added above it; follow the newest instead.
    val newest = log.firstOrNull()?.id
    LaunchedEffect(newest) { list.scrollToItem(0) }
    Panel("Steps", modifier) {
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(log, key = { it.id }) { StepRow(it) }
        }
    }
}

@Composable
private fun StateRow(info: StateInfo<HmiState>, isActive: Boolean) {
    val colors = HmiTheme.colors
    val marker = when {
        info.kind == StateKind.Parallel -> "  ‖ parallel"
        info.hasHistory -> "  (H)"
        else -> ""
    }
    Row(
        Modifier
            .padding(start = (info.depth * 16).dp)
            .height(23.dp)
            // One node per row for accessibility and tests: "Parked active".
            .clearAndSetSemantics { contentDescription = "${info.id} ${if (isActive) "active" else "inactive"}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .then(
                    if (isActive) {
                        Modifier.background(colors.active, CircleShape)
                    } else {
                        Modifier.border(1.dp, colors.outline, CircleShape)
                    },
                ),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            info.id.name,
            color = if (isActive) colors.onSurface else colors.onSurfaceMuted,
            fontSize = 17.sp,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (marker.isNotEmpty()) Text(marker, color = colors.onSurfaceMuted, fontSize = 14.sp)
    }
}

@Composable
private fun StepRow(line: LogLine) {
    val colors = HmiTheme.colors
    Column {
        Text(line.trigger, color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            line.result,
            color = if (line.ignored) colors.onSurfaceMuted else colors.primary,
            fontSize = 16.sp,
            fontStyle = if (line.ignored) FontStyle.Italic else FontStyle.Normal,
        )
    }
}

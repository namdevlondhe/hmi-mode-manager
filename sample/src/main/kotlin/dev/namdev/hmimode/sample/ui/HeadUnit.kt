package dev.namdev.hmimode.sample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.namdev.hmi.components.HmiBanner
import dev.namdev.hmi.components.HmiBannerLevel
import dev.namdev.hmi.components.HmiButton
import dev.namdev.hmi.components.HmiButtonStyle
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmi.ux.ProvideUxRestrictions
import dev.namdev.hmi.ux.UxRestrictions
import dev.namdev.hmimode.sample.SampleUiState
import dev.namdev.hmimode.vehicle.App
import dev.namdev.hmimode.vehicle.HmiView

/** The centre display. Everything it shows is read from [SampleUiState.view], which the chart decides. */
@Composable
fun HeadUnit(state: SampleUiState, actions: SampleActions, modifier: Modifier = Modifier) {
    val view = state.view
    val colors = HmiTheme.colors
    Box(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black)
            .border(2.dp, colors.outline, RoundedCornerShape(20.dp)),
    ) {
        if (!view.poweredOn) {
            Text(
                "Ignition off",
                Modifier.align(Alignment.Center),
                color = colors.onSurfaceMuted,
                style = HmiTheme.typography.title,
            )
            return@Box
        }
        ProvideUxRestrictions(if (view.uxRestricted) UxRestrictions.Driving else UxRestrictions.Unrestricted) {
            Column(Modifier.fillMaxSize()) {
                StatusBar(state)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (view.camera == HmiView.CameraMode.Hidden) {
                        AppContent(view, actions)
                    } else {
                        CameraView(view.camera, actions.dismissCamera)
                    }
                }
                if (view.camera == HmiView.CameraMode.Hidden) AppBar(view.app, actions.openApp)
            }
        }
        state.notice?.let {
            HmiBanner(
                it,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 112.dp),
                level = HmiBannerLevel.Warning,
            )
        }
    }
}

@Composable
private fun StatusBar(state: SampleUiState) {
    val colors = HmiTheme.colors
    val view = state.view
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(state.vehicle.gear.letter, color = colors.primary, style = HmiTheme.typography.title)
        Text("${state.vehicle.speedKmh} km/h", color = colors.onSurface, style = HmiTheme.typography.label)
        Box(Modifier.weight(1f))
        if (view.uxRestricted) Chip("Driving: restricted", colors.warning, colors.onWarning)
        if (view.valet) Chip("Valet", colors.critical, colors.onCritical)
    }
}

@Composable
private fun Chip(text: String, container: Color, content: Color) {
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        color = content,
        style = HmiTheme.typography.caption,
    )
}

@Composable
private fun AppContent(view: HmiView, actions: SampleActions) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        when (view.app) {
            App.Media -> MediaApp(view)
            App.Navigation -> NavigationApp(view)
            App.Home, null -> HomeApp(view, actions)
        }
    }
}

@Composable
private fun AppBar(current: App?, onOpen: (App) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        App.entries.forEach { app ->
            HmiButton(
                text = app.name,
                onClick = { onOpen(app) },
                modifier = Modifier.weight(1f),
                style = if (app == current) HmiButtonStyle.Primary else HmiButtonStyle.Secondary,
                icon = when (app) {
                    App.Home -> Icons.Filled.Home
                    App.Media -> Icons.Filled.PlayArrow
                    App.Navigation -> Icons.Filled.LocationOn
                },
            )
        }
    }
}

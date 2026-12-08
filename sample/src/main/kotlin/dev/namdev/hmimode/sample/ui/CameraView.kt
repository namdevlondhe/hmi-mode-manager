package dev.namdev.hmimode.sample.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.namdev.hmi.components.HmiButton
import dev.namdev.hmi.components.HmiButtonStyle
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmimode.vehicle.HmiRules
import dev.namdev.hmimode.vehicle.HmiView.CameraMode

/**
 * A stand-in for the rear camera feed with parking guide lines. While reversing it cannot be closed; during the
 * hold after shifting forward it shows the time left and a Close button.
 */
@Composable
internal fun CameraView(mode: CameraMode, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        GuideLines()
        Text(
            "REAR CAMERA",
            Modifier
                .align(Alignment.TopStart)
                .padding(20.dp),
            color = Color.White,
            style = HmiTheme.typography.label,
        )
        if (mode == CameraMode.Live) {
            Text(
                "Check surroundings",
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp),
                color = Color.White,
                style = HmiTheme.typography.caption,
            )
        } else {
            HoldBar(
                onDismiss,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun HoldBar(onDismiss: () -> Unit, modifier: Modifier) {
    val remaining = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        remaining.animateTo(
            0f,
            tween(durationMillis = HmiRules.CameraHold.inWholeMilliseconds.toInt(), easing = LinearEasing),
        )
    }
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Holding the camera for manoeuvring", color = Color.White, style = HmiTheme.typography.caption)
            LinearProgressIndicator(
                progress = { remaining.value },
                modifier = Modifier.fillMaxWidth(),
                color = HmiTheme.colors.primary,
            )
        }
        HmiButton("Close", onDismiss, style = HmiButtonStyle.Secondary, icon = Icons.Filled.Close)
    }
}

@Composable
private fun GuideLines() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF3B4148), Color(0xFF1A1D21), Color(0xFF2A2620))))
        val bottom = size.height
        val horizon = size.height * 0.35f
        val left = size.width * 0.22f
        val right = size.width * 0.78f
        val vanishLeft = size.width * 0.40f
        val vanishRight = size.width * 0.60f
        fun xAt(fraction: Float, near: Float, far: Float) = near + (far - near) * fraction
        val bands = listOf(Color(0xFFE53935) to 0.0f, Color(0xFFFFC107) to 0.33f, Color(0xFF43A047) to 0.66f)
        bands.forEach { (color, start) ->
            val end = start + 0.33f
            val yStart = bottom - (bottom - horizon) * start
            val yEnd = bottom - (bottom - horizon) * end
            val stroke = 6.dp.toPx()
            listOf(left to vanishLeft, right to vanishRight).forEach { (near, far) ->
                drawLine(color, Offset(xAt(start, near, far), yStart), Offset(xAt(end, near, far), yEnd), stroke)
            }
            drawLine(
                color,
                Offset(xAt(end, left, vanishLeft), yEnd),
                Offset(xAt(end, left, vanishLeft) + 24.dp.toPx(), yEnd),
                stroke,
            )
            drawLine(
                color,
                Offset(xAt(end, right, vanishRight), yEnd),
                Offset(xAt(end, right, vanishRight) - 24.dp.toPx(), yEnd),
                stroke,
            )
        }
    }
}

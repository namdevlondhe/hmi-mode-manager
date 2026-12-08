package dev.namdev.hmimode.sample.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.namdev.hmi.components.HmiBanner
import dev.namdev.hmi.components.HmiBannerLevel
import dev.namdev.hmi.components.HmiButton
import dev.namdev.hmi.components.HmiListItem
import dev.namdev.hmi.components.RestrictionNotice
import dev.namdev.hmi.components.UxRestricted
import dev.namdev.hmi.theme.HmiTheme
import dev.namdev.hmimode.vehicle.HmiView
import dev.namdev.hmimode.vehicle.ValetPin

@Composable
internal fun HomeApp(view: HmiView, actions: SampleActions) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Home", color = HmiTheme.colors.onSurface, style = HmiTheme.typography.title)
        if (view.valet) {
            HmiBanner(
                "Profiles, contacts and saved places are hidden until the PIN is entered.",
                level = HmiBannerLevel.Warning,
                title = "Valet mode",
            )
            if (view.pinLockout) {
                RestrictionNotice("Too many wrong PINs. PIN entry is locked for a while.")
            } else {
                PinEntry("PIN to end valet mode", "End valet mode", actions.endValet)
            }
        } else {
            HmiListItem(
                title = "Driver profile",
                supportingText = "Seat, mirrors and favourites",
                icon = Icons.Filled.Star,
            )
            PinEntry("New valet PIN (${ValetPin.PIN_LENGTH} digits)", "Start valet mode", actions.startValet)
        }
    }
}

@Composable
private fun PinEntry(label: String, button: String, onSubmit: (String) -> Unit) {
    var pin by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val complete = pin.length == ValetPin.PIN_LENGTH
    val submit = {
        if (complete) {
            onSubmit(pin)
            pin = ""
            focus.clearFocus()
        }
    }
    UxRestricted({ it.noKeyboard }, "PIN entry is unavailable while driving") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = pin,
                onValueChange = { text -> pin = text.filter(Char::isDigit).take(ValetPin.PIN_LENGTH) },
                label = { Text(label) },
                singleLine = true,
                textStyle = HmiTheme.typography.body,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            HmiButton(
                text = button,
                onClick = submit,
                icon = Icons.Filled.Lock,
                enabled = complete,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun MediaApp(view: HmiView) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Media", color = HmiTheme.colors.onSurface, style = HmiTheme.typography.title)
        HmiListItem(title = "Sea Wall", supportingText = "Coastal Drive · track 3", icon = Icons.Filled.PlayArrow)
        UxRestricted({ it.noVideo }, "Video is paused while driving") {
            VideoPlaceholder()
        }
        if (view.valet) {
            RestrictionNotice("Your library is hidden in valet mode")
        } else {
            HmiListItem(title = "Recently played", supportingText = "Night Run · Harbour Lights")
        }
    }
}

@Composable
private fun VideoPlaceholder() {
    Box(
        Modifier
            .height(180.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF203A60), Color(0xFF5A2D6E)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(64.dp))
    }
}

@Composable
internal fun NavigationApp(view: HmiView) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Navigation", color = HmiTheme.colors.onSurface, style = HmiTheme.typography.title)
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            MapCanvas()
            Text(
                "Turn right in 300 m",
                Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(HmiTheme.colors.surfaceRaised)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = HmiTheme.colors.onSurface,
                style = HmiTheme.typography.label,
            )
        }
        if (view.valet) {
            RestrictionNotice("Saved places are hidden in valet mode")
        } else {
            HmiListItem(title = "Home", supportingText = "Saved place · 12 min", icon = Icons.Filled.Home)
        }
    }
}

@Composable
private fun MapCanvas() {
    val route = HmiTheme.colors.primary
    Canvas(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF10161E)),
    ) {
        val step = 48.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(Color(0xFF1E2A36), Offset(x, 0f), Offset(x, size.height), strokeWidth = 6f)
            x += step * 2
        }
        var y = 0f
        while (y < size.height) {
            drawLine(Color(0xFF1E2A36), Offset(0f, y), Offset(size.width, y), strokeWidth = 6f)
            y += step * 1.5f
        }
        val path = Path().apply {
            moveTo(size.width * 0.2f, size.height)
            lineTo(size.width * 0.2f, size.height * 0.55f)
            lineTo(size.width * 0.75f, size.height * 0.55f)
            lineTo(size.width * 0.75f, size.height * 0.15f)
        }
        drawPath(path, route, style = Stroke(width = 10.dp.toPx()))
        drawCircle(Color.White, radius = 12.dp.toPx(), center = Offset(size.width * 0.2f, size.height * 0.85f))
        drawCircle(route, radius = 8.dp.toPx(), center = Offset(size.width * 0.2f, size.height * 0.85f))
    }
}

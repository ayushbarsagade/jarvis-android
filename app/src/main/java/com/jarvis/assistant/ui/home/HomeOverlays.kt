package com.jarvis.assistant.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.ui.settings.MonochromeTextAction
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors

@Composable
internal fun DebugControlRow(
    selectedState: OrbState,
    audioLevel: Float,
    pulseEnabled: Boolean,
    onSelectState: (OrbState) -> Unit,
    onAudioChange: (Float) -> Unit,
    onTogglePulse: () -> Unit
) {
    val colors = LocalJarvisColors.current
    val onePx = with(LocalDensity.current) { 1.toDp() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(onePx, colors.hairline)
            .background(colors.background)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OrbState.entries.forEach { st ->
                val active = st == selectedState
                MonochromeTextAction(
                    label = st.label(),
                    secondary = !active,
                    onClick = { onSelectState(st) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MonochromeAudioSlider(
                value = audioLevel,
                onValueChange = onAudioChange,
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            MonochromeTextAction(
                label = if (pulseEnabled) "pulse:on" else "pulse:off",
                secondary = !pulseEnabled,
                onClick = onTogglePulse
            )
        }
    }
}

@Composable
private fun MonochromeAudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJarvisColors.current
    val clamped = value.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        onValueChange((offset.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        onValueChange((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
    ) {
        val cy = size.height * 0.5f
        val xThumb = size.width * clamped
        drawLine(
            color = colors.hairline,
            start = Offset(0f, cy),
            end = Offset(size.width, cy),
            strokeWidth = 2f
        )
        drawLine(
            color = colors.foreground,
            start = Offset(0f, cy),
            end = Offset(xThumb, cy),
            strokeWidth = 3f
        )
        drawCircle(
            color = colors.foreground,
            radius = 6f,
            center = Offset(xThumb, cy)
        )
    }
}

@Composable
internal fun BatteryOptimizationPrompt(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalJarvisColors.current
    val onePx = with(LocalDensity.current) { 1.toDp() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .border(onePx, colors.hairline)
            .padding(24.dp)
    ) {
        Text(
            text = "background wake word",
            style = JarvisTypography.status,
            color = colors.secondary
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Allow unrestricted battery use so Jarvis hears wake phrases while the screen is off.",
            style = JarvisTypography.body,
            color = colors.foreground
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MonochromeTextAction(
                label = "dismiss",
                secondary = true,
                onClick = onDismiss
            )
            MonochromeTextAction(
                label = "battery settings",
                onClick = onOpenSettings
            )
        }
    }
}

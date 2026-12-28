package com.jarvis.assistant.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.JarvisUiState
import com.jarvis.assistant.data.JarvisSettingsState
import com.jarvis.assistant.ui.orb.FibonacciOrb
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.ui.settings.MonochromeTextAction
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    uiState: JarvisUiState,
    settingsState: JarvisSettingsState,
    showBatteryPrompt: Boolean,
    onOrbTap: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismissBatteryPrompt: () -> Unit
) {
    val colors = LocalJarvisColors.current

    var debugVisible by remember { mutableStateOf(false) }
    var debugState by remember { mutableStateOf(OrbState.STANDBY) }
    var debugAudio by remember { mutableFloatStateOf(0.5f) }
    var debugPulse by remember { mutableStateOf(true) }

    val activeOrbState = if (debugVisible) debugState else uiState.orbState
    val activeAudio = if (debugVisible) debugAudio else uiState.audioLevel
    val activePulse = if (debugVisible) debugPulse else true

    val statusText = when {
        debugVisible -> debugState.label()
        !uiState.transientError.isNullOrBlank() -> uiState.transientError
        !settingsState.hasApiKey -> "add your api key in settings"
        else -> uiState.orbState.label()
    }

    val orbInteraction = remember { MutableInteractionSource() }
    val statusInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 24.dp, vertical = 24.dp)
    ) {
        Box(modifier = Modifier.align(Alignment.TopEnd)) {
            MonochromeTextAction(
                label = "settings",
                secondary = true,
                onClick = onOpenSettings
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FibonacciOrb(
                state = activeOrbState,
                audioLevel = activeAudio,
                pulseEnabled = activePulse,
                modifier = Modifier
                    .size(280.dp)
                    .clickable(
                        interactionSource = orbInteraction,
                        indication = null,
                        onClick = onOrbTap
                    )
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = statusText,
                style = JarvisTypography.status,
                color = colors.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .combinedClickable(
                        interactionSource = statusInteraction,
                        indication = null,
                        onClick = {},
                        onLongClick = { debugVisible = !debugVisible }
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        AnimatedVisibility(
            visible = debugVisible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            DebugControlRow(
                selectedState = debugState,
                audioLevel = debugAudio,
                pulseEnabled = debugPulse,
                onSelectState = { debugState = it },
                onAudioChange = { debugAudio = it },
                onTogglePulse = { debugPulse = !debugPulse }
            )
        }

        AnimatedVisibility(
            visible = showBatteryPrompt,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            BatteryOptimizationPrompt(
                onOpenSettings = onOpenBatterySettings,
                onDismiss = onDismissBatteryPrompt
            )
        }
    }
}

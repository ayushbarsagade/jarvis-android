package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.data.JarvisSettingsState
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors

private enum class SettingsSubView {
    MAIN,
    API_KEY,
    VOICE_PICKER,
    ACCESSIBILITY_EXPLAINER
}

@Composable
fun SettingsScreen(
    settingsState: JarvisSettingsState,
    currentApiKeyProvider: () -> String,
    previewingVoice: String?,
    previewStatus: String?,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onPlayVoice: (String) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleTheme: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    var subView by remember { mutableStateOf(SettingsSubView.MAIN) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var phoneControlOn by remember {
        mutableStateOf(JarvisAccessibilityService.isEnabled(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                phoneControlOn = JarvisAccessibilityService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AnimatedContent(
        targetState = subView,
        transitionSpec = {
            fadeIn(tween(220)) togetherWith fadeOut(tween(180))
        },
        label = "settings_subview"
    ) { target ->
        when (target) {
            SettingsSubView.MAIN -> {
                BackHandler(onBack = onClose)
                SettingsMainView(
                    settingsState = settingsState,
                    phoneControlOn = phoneControlOn,
                    onOpenApiKey = { subView = SettingsSubView.API_KEY },
                    onOpenVoicePicker = { subView = SettingsSubView.VOICE_PICKER },
                    onToggleWakeWord = onToggleWakeWord,
                    onToggleTheme = onToggleTheme,
                    onPhoneControlClick = {
                        if (!phoneControlOn) {
                            subView = SettingsSubView.ACCESSIBILITY_EXPLAINER
                        } else {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    },
                    onClose = onClose
                )
            }

            SettingsSubView.API_KEY -> {
                ApiKeyEntryView(
                    initialKey = currentApiKeyProvider(),
                    onSave = { key ->
                        onSaveApiKey(key)
                        subView = SettingsSubView.MAIN
                    },
                    onClear = onClearApiKey,
                    onCancel = { subView = SettingsSubView.MAIN }
                )
            }

            SettingsSubView.VOICE_PICKER -> {
                VoicePickerScreen(
                    selectedVoice = settingsState.voice,
                    previewingVoice = previewingVoice,
                    previewStatus = previewStatus,
                    onSelectVoice = onSelectVoice,
                    onPlayVoice = onPlayVoice,
                    onBack = { subView = SettingsSubView.MAIN }
                )
            }

            SettingsSubView.ACCESSIBILITY_EXPLAINER -> {
                AccessibilityExplainerView(
                    onBack = { subView = SettingsSubView.MAIN }
                )
            }
        }
    }
}

@Composable
private fun SettingsMainView(
    settingsState: JarvisSettingsState,
    phoneControlOn: Boolean,
    onOpenApiKey: () -> Unit,
    onOpenVoicePicker: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleTheme: (Boolean) -> Unit,
    onPhoneControlClick: () -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalJarvisColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 28.dp, vertical = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            MonochromeTextAction(
                label = "back",
                secondary = true,
                onClick = onClose
            )
        }

        Spacer(modifier = Modifier.height(56.dp))

        // Row 1 - api key
        SettingsValueRow(
            label = "api key",
            value = settingsState.maskedApiKey,
            onClick = onOpenApiKey
        )
        HairlineDivider()

        // Row 2 - voice
        SettingsValueRow(
            label = "voice",
            value = settingsState.voice.lowercase(),
            onClick = onOpenVoicePicker
        )
        HairlineDivider()

        // Row 3 - wake word
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "wake word",
                style = JarvisTypography.body,
                color = colors.foreground
            )
            MonochromeSwitch(
                checked = settingsState.wakeWordEnabled,
                onCheckedChange = onToggleWakeWord
            )
        }
        HairlineDivider()

        // Row 4 - theme
        SettingsValueRow(
            label = "theme",
            value = if (settingsState.isDarkTheme) "black" else "white",
            onClick = { onToggleTheme(!settingsState.isDarkTheme) }
        )
        HairlineDivider()

        // Row 5 - phone control
        SettingsValueRow(
            label = "phone control",
            value = if (phoneControlOn) "on" else "off",
            onClick = onPhoneControlClick
        )
    }
}

@Composable
private fun SettingsValueRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val colors = LocalJarvisColors.current
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 22.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JarvisTypography.body,
            color = colors.foreground
        )
        Text(
            text = value,
            style = JarvisTypography.status,
            color = colors.secondary
        )
    }
}

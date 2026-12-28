package com.jarvis.assistant.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors

@Composable
fun VoicePickerScreen(
    selectedVoice: String,
    previewingVoice: String?,
    previewStatus: String?,
    onSelectVoice: (String) -> Unit,
    onPlayVoice: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val colors = LocalJarvisColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 28.dp, vertical = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "voice",
                style = JarvisTypography.status,
                color = colors.secondary
            )
            MonochromeTextAction(
                label = "back",
                secondary = true,
                onClick = onBack
            )
        }

        if (!previewStatus.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = previewStatus,
                style = JarvisTypography.status,
                color = colors.secondary
            )
        } else {
            Spacer(modifier = Modifier.height(28.dp))
        }

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(JarvisConstants.ALL_VOICES) { index, voice ->
                if (index > 0) {
                    HairlineDivider()
                }
                val isSelected = voice.equals(selectedVoice, ignoreCase = true)
                val isPlaying = voice.equals(previewingVoice, ignoreCase = true)
                val isFemale = voice in JarvisConstants.FEMALE_VOICES
                val rowInteraction = remember { MutableInteractionSource() }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = rowInteraction,
                            indication = null
                        ) { onSelectVoice(voice) }
                        .padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = voice.lowercase(),
                            style = JarvisTypography.body,
                            color = if (isSelected) colors.foreground else colors.secondary
                        )
                        Text(
                            text = buildString {
                                append(if (isFemale) "female" else "male")
                                if (isSelected) append(" / active")
                            },
                            style = JarvisTypography.secondary,
                            color = colors.secondary
                        )
                    }

                    MonochromeTextAction(
                        label = if (isPlaying) "playing" else "play",
                        enabled = !isPlaying,
                        onClick = { onPlayVoice(voice) }
                    )
                }
            }
        }
    }
}

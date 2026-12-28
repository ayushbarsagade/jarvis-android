package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    val colors = LocalJarvisColors.current
    val onePx = with(LocalDensity.current) { 1.toDp() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(onePx)
            .background(colors.hairline)
    )
}

@Composable
fun MonochromeSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJarvisColors.current
    val onePx = with(LocalDensity.current) { 1.toDp() }
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .width(44.dp)
            .height(22.dp)
            .background(if (checked) colors.foreground else colors.background)
            .border(onePx, if (checked) colors.foreground else colors.secondary)
            .clickable(
                interactionSource = interaction,
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .background(if (checked) colors.background else colors.secondary)
        )
    }
}

@Composable
fun MonochromeTextAction(
    label: String,
    enabled: Boolean = true,
    secondary: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalJarvisColors.current
    val interaction = remember { MutableInteractionSource() }
    val textColor = when {
        !enabled -> colors.secondary.copy(alpha = 0.5f)
        secondary -> colors.secondary
        else -> colors.foreground
    }
    Text(
        text = label,
        style = JarvisTypography.status,
        color = textColor,
        modifier = Modifier
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 8.dp, horizontal = 2.dp)
    )
}

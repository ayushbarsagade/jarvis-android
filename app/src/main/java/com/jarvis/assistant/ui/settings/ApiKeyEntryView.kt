package com.jarvis.assistant.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.live.ApiKeyTester
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import kotlinx.coroutines.launch

@Composable
fun ApiKeyEntryView(
    initialKey: String,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit
) {
    BackHandler(onBack = onCancel)

    val colors = LocalJarvisColors.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val onePx = with(LocalDensity.current) { 1.toDp() }

    var text by remember { mutableStateOf(initialKey) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }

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
                text = "api key",
                style = JarvisTypography.status,
                color = colors.secondary
            )
            MonochromeTextAction(
                label = "cancel",
                secondary = true,
                onClick = onCancel
            )
        }

        Spacer(modifier = Modifier.height(48.dp))

        Text(
            text = "Enter your Gemini API key. Stored encrypted on this device only.",
            style = JarvisTypography.secondary,
            color = colors.secondary
        )

        Spacer(modifier = Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(onePx, colors.hairline)
                .padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            if (text.isEmpty()) {
                Text(
                    text = "AIza...",
                    style = JarvisTypography.body,
                    color = colors.secondary.copy(alpha = 0.5f)
                )
            }
            BasicTextField(
                value = text,
                onValueChange = {
                    text = it
                    testStatus = null
                },
                singleLine = true,
                textStyle = JarvisTypography.body.copy(color = colors.foreground),
                cursorBrush = SolidColor(colors.foreground),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            MonochromeTextAction(
                label = "paste",
                onClick = {
                    val clip = clipboard.getText()?.text?.trim()
                    if (!clip.isNullOrEmpty()) {
                        text = clip
                        testStatus = null
                    }
                }
            )
            MonochromeTextAction(
                label = "clear",
                secondary = true,
                onClick = {
                    text = ""
                    testStatus = null
                    onClear()
                }
            )
            MonochromeTextAction(
                label = if (isTesting) "testing" else "test",
                enabled = !isTesting && text.isNotBlank(),
                onClick = {
                    isTesting = true
                    testStatus = null
                    val candidate = text.trim()
                    scope.launch {
                        val ok = ApiKeyTester.testApiKey(candidate)
                        testStatus = if (ok) "ok" else "failed"
                        isTesting = false
                    }
                }
            )
        }

        if (testStatus != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = testStatus!!,
                style = JarvisTypography.status,
                color = if (testStatus == "ok") colors.foreground else colors.secondary
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        HairlineDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MonochromeTextAction(
                label = "cancel",
                secondary = true,
                onClick = onCancel
            )
            MonochromeTextAction(
                label = "save",
                onClick = { onSave(text.trim()) }
            )
        }
    }
}

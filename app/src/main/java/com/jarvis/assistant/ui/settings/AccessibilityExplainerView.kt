package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisColors

@Composable
fun AccessibilityExplainerView(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val colors = LocalJarvisColors.current
    val context = LocalContext.current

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
                text = "phone control",
                style = JarvisTypography.status,
                color = colors.secondary
            )
            MonochromeTextAction(
                label = "back",
                secondary = true,
                onClick = onBack
            )
        }

        Spacer(modifier = Modifier.height(40.dp))

        Text(
            text = "Jarvis needs accessibility access to read screen labels and tap, scroll, or type when you ask.",
            style = JarvisTypography.body,
            color = colors.foreground
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Banking, payment, wallet, authenticator, and password-manager apps stay blocked in code.",
            style = JarvisTypography.secondary,
            color = colors.secondary
        )

        Spacer(modifier = Modifier.height(32.dp))
        HairlineDivider()
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "android 13+ sideloaded apk steps",
            style = JarvisTypography.status,
            color = colors.secondary
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "1. Tap app info below.\n2. Tap the three dots top-right.\n3. Tap Allow restricted settings.\n4. Return and tap open accessibility, then enable Jarvis.",
            style = JarvisTypography.body,
            color = colors.foreground
        )

        Spacer(modifier = Modifier.weight(1f))
        HairlineDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MonochromeTextAction(
                label = "app info",
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            )
            MonochromeTextAction(
                label = "open accessibility",
                onClick = {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            )
        }
    }
}

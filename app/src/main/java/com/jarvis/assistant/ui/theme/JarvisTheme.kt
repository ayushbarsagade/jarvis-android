package com.jarvis.assistant.ui.theme

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@Immutable
data class JarvisColors(
    val background: Color,
    val foreground: Color,
    val secondary: Color,
    val hairline: Color,
    val isDark: Boolean
)

val DarkJarvisColors = JarvisColors(
    background = Color(0xFF000000),
    foreground = Color(0xFFFFFFFF),
    secondary = Color(0xFF808080),
    hairline = Color(0xFF262626),
    isDark = true
)

val LightJarvisColors = JarvisColors(
    background = Color(0xFFFFFFFF),
    foreground = Color(0xFF000000),
    secondary = Color(0xFF808080),
    hairline = Color(0xFFD9D9D9),
    isDark = false
)

object JarvisTypography {
    val body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 16.sp,
        lineHeight = 22.sp
    )

    val title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 20.sp,
        lineHeight = 26.sp
    )

    val secondary = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )

    val status = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        letterSpacing = 2.4.sp
    )
}

val LocalJarvisColors = staticCompositionLocalOf { DarkJarvisColors }

@Composable
fun JarvisTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkJarvisColors else LightJarvisColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val bgArgb = colors.background.toArgb()
            @Suppress("DEPRECATION")
            window.statusBarColor = bgArgb
            @Suppress("DEPRECATION")
            window.navigationBarColor = bgArgb
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalJarvisColors provides colors) {
        content()
    }
}

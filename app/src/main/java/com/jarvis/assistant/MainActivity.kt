package com.jarvis.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.jarvis.assistant.ui.home.HomeScreen
import com.jarvis.assistant.ui.settings.SettingsScreen
import com.jarvis.assistant.ui.theme.JarvisTheme

private enum class AppScreen {
    HOME,
    SETTINGS
}

class MainActivity : ComponentActivity() {
    private lateinit var controller: JarvisController

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        controller.onAppResumeOrPermissionChange()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = JarvisController.getInstance(applicationContext)
        requestStartupPermissionsIfNeeded()

        setContent {
            val uiState by controller.uiState.collectAsState()
            val settingsState by controller.preferences.state.collectAsState()
            var screen by remember { mutableStateOf(AppScreen.HOME) }

            val powerManager = remember {
                getSystemService(Context.POWER_SERVICE) as PowerManager
            }
            val needsBatteryExemption = !settingsState.batteryPromptShown &&
                !powerManager.isIgnoringBatteryOptimizations(packageName)

            JarvisTheme(darkTheme = settingsState.isDarkTheme) {
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    },
                    label = "root_screen"
                ) { current ->
                    when (current) {
                        AppScreen.HOME -> {
                            HomeScreen(
                                uiState = uiState,
                                settingsState = settingsState,
                                showBatteryPrompt = needsBatteryExemption,
                                onOrbTap = {
                                    if (!hasMicPermission()) {
                                        requestStartupPermissionsIfNeeded()
                                    } else {
                                        controller.onOrbTapped()
                                    }
                                },
                                onOpenSettings = { screen = AppScreen.SETTINGS },
                                onOpenBatterySettings = {
                                    controller.preferences.markBatteryPromptShown()
                                    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { startActivity(intent) }
                                },
                                onDismissBatteryPrompt = {
                                    controller.preferences.markBatteryPromptShown()
                                }
                            )
                        }

                        AppScreen.SETTINGS -> {
                            SettingsScreen(
                                settingsState = settingsState,
                                currentApiKeyProvider = { controller.preferences.getApiKey().orEmpty() },
                                previewingVoice = uiState.previewingVoice,
                                previewStatus = uiState.previewStatus,
                                onSaveApiKey = { controller.preferences.setApiKey(it) },
                                onClearApiKey = { controller.preferences.clearApiKey() },
                                onSelectVoice = { controller.preferences.setVoice(it) },
                                onPlayVoice = { controller.previewVoice(it) },
                                onToggleWakeWord = { controller.setWakeWordEnabled(it) },
                                onToggleTheme = { controller.preferences.setDarkTheme(it) },
                                onClose = {
                                    controller.stopPreview()
                                    screen = AppScreen.HOME
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        controller.onAppResumeOrPermissionChange()
    }

    private fun requestStartupPermissionsIfNeeded() {
        val needed = buildList {
            if (!hasMicPermission()) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
}

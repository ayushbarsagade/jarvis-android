package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class JarvisSettingsState(
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = "not set",
    val voice: String = JarvisConstants.DEFAULT_VOICE,
    val wakeWordEnabled: Boolean = true,
    val isDarkTheme: Boolean = true,
    val batteryPromptShown: Boolean = false
)

class JarvisPreferences(context: Context) {
    private val appContext = context.applicationContext

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<JarvisSettingsState> = _state.asStateFlow()

    private fun loadInitialState(): JarvisSettingsState {
        val key = getApiKey()
        val savedVoice = prefs.getString(KEY_VOICE, JarvisConstants.DEFAULT_VOICE)
            ?.let { JarvisConstants.normalizeVoiceName(it) }
            ?: JarvisConstants.DEFAULT_VOICE
        return JarvisSettingsState(
            hasApiKey = !key.isNullOrBlank(),
            maskedApiKey = maskKey(key),
            voice = savedVoice,
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD, true),
            isDarkTheme = prefs.getBoolean(KEY_DARK_THEME, true),
            batteryPromptShown = prefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)
        )
    }

    fun getApiKey(): String? {
        return runCatching {
            securePrefs.getString(KEY_API_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun setApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.isEmpty()) {
            clearApiKey()
            return
        }
        securePrefs.edit().putString(KEY_API_KEY, clean).apply()
        _state.update {
            it.copy(
                hasApiKey = true,
                maskedApiKey = maskKey(clean)
            )
        }
    }

    fun clearApiKey() {
        securePrefs.edit().remove(KEY_API_KEY).apply()
        _state.update {
            it.copy(
                hasApiKey = false,
                maskedApiKey = "not set"
            )
        }
    }

    fun getVoice(): String = _state.value.voice

    fun setVoice(rawVoice: String): String? {
        val canonical = JarvisConstants.normalizeVoiceName(rawVoice) ?: return null
        prefs.edit().putString(KEY_VOICE, canonical).apply()
        _state.update { it.copy(voice = canonical) }
        return canonical
    }

    fun isWakeWordEnabled(): Boolean = _state.value.wakeWordEnabled

    fun setWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD, enabled).apply()
        _state.update { it.copy(wakeWordEnabled = enabled) }
    }

    fun isDarkTheme(): Boolean = _state.value.isDarkTheme

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, dark).apply()
        _state.update { it.copy(isDarkTheme = dark) }
    }

    fun getUserName(): String {
        return prefs.getString(KEY_USER_NAME, "")?.trim().orEmpty().ifEmpty { "(not set)" }
    }

    fun getLanguage(): String {
        return prefs.getString(KEY_LANGUAGE, "auto")?.trim().orEmpty().ifEmpty { "auto" }
    }

    fun markBatteryPromptShown() {
        prefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, true).apply()
        _state.update { it.copy(batteryPromptShown = true) }
    }

    fun isNumberCalled(normalizedNumber: String): Boolean {
        val set = prefs.getStringSet(KEY_CALLED_NUMBERS, emptySet()) ?: emptySet()
        return set.contains(normalizedNumber)
    }

    fun markNumberCalled(normalizedNumber: String) {
        val existing = prefs.getStringSet(KEY_CALLED_NUMBERS, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        if (existing.add(normalizedNumber)) {
            prefs.edit().putStringSet(KEY_CALLED_NUMBERS, existing).apply()
        }
    }

    private fun maskKey(key: String?): String {
        if (key.isNullOrBlank()) return "not set"
        return if (key.length <= 4) {
            "........$key"
        } else {
            "........" + key.takeLast(4)
        }
    }

    companion object {
        private const val PREFS_NAME = "jarvis_prefs"
        private const val SECURE_PREFS_NAME = "jarvis_secure_prefs"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_VOICE = "voice_name"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
        private const val KEY_CALLED_NUMBERS = "called_numbers"
    }
}

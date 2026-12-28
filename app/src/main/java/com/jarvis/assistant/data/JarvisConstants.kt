package com.jarvis.assistant.data

object JarvisConstants {
    val WAKE_PHRASES = listOf("hey jarvis", "ok jarvis", "jarvis")

    const val GEMINI_LIVE_MODEL = "models/gemini-3.1-flash-live-preview"
    const val GEMINI_LIVE_WS_BASE =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    val ALL_VOICES = listOf(
        "Aoede",
        "Charon",
        "Kore",
        "Fenrir",
        "Puck",
        "Leda",
        "Orus",
        "Zephyr"
    )

    val FEMALE_VOICES = setOf("Kore", "Aoede", "Leda", "Zephyr")
    const val DEFAULT_VOICE = "Kore"

    fun normalizeVoiceName(raw: String): String? {
        val clean = raw.trim()
        return ALL_VOICES.firstOrNull { it.equals(clean, ignoreCase = true) }
    }

    fun sanitizeError(raw: String?): String {
        if (raw.isNullOrBlank()) return "connection error"
        return raw.replace(Regex("key=[^&\\s]+"), "key=***")
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .take(80)
            .lowercase()
    }
}

package com.jarvis.assistant.ui.orb

enum class OrbState {
    STANDBY,
    LISTENING,
    THINKING,
    SPEAKING;

    fun label(): String = name.lowercase()
}

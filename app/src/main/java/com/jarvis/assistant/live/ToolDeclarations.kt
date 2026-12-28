package com.jarvis.assistant.live

import com.google.gson.JsonArray
import com.google.gson.JsonObject

object ToolDeclarations {
    fun buildToolsArray(): JsonArray {
        val declarations = JsonArray().apply {
            add(fn("inspect_screen", "Inspect the current screen and return numbered visible UI elements.", emptyList()))
            add(
                fn(
                    "tap",
                    "Tap or long-press a numbered element from the latest screen list.",
                    listOf(
                        prop("number", "INTEGER", "1-based element number from the current list", required = true),
                        prop("label", "STRING", "Exact element label from the current list", required = true),
                        prop("mode", "STRING", "click or long_click", required = false),
                        prop("user_confirmed", "BOOLEAN", "True only after explicit user confirmation for risky actions", required = false)
                    )
                )
            )
            add(
                fn(
                    "type_text",
                    "Type text into an editable numbered element from the current screen list.",
                    listOf(
                        prop("number", "INTEGER", "1-based element number from the current list", required = true),
                        prop("label", "STRING", "Exact element label from the current list", required = true),
                        prop("text", "STRING", "Text to enter", required = true),
                        prop("submit", "BOOLEAN", "Whether to submit/search after typing", required = false),
                        prop("clear_first", "BOOLEAN", "Whether to replace existing text", required = false)
                    )
                )
            )
            add(
                fn(
                    "scroll",
                    "Scroll the current screen in a direction.",
                    listOf(
                        prop("direction", "STRING", "up, down, left, or right", required = true),
                        prop("amount", "STRING", "small, medium, or large", required = false)
                    )
                )
            )
            add(
                fn(
                    "press_key",
                    "Press a system navigation or action key.",
                    listOf(
                        prop("key", "STRING", "back, home, recents, notifications, or enter", required = true)
                    )
                )
            )
            add(
                fn(
                    "wait",
                    "Wait briefly for a loading screen to settle and return the updated screen.",
                    listOf(
                        prop("ms", "INTEGER", "Milliseconds to wait (100 to 5000)", required = false)
                    )
                )
            )
            add(
                fn(
                    "open_app",
                    "Launch an installed app by name.",
                    listOf(
                        prop("app_name", "STRING", "App name such as YouTube or Spotify", required = true)
                    )
                )
            )
            add(
                fn(
                    "open_url",
                    "Open a web URL directly in the browser.",
                    listOf(
                        prop("url", "STRING", "HTTP or HTTPS URL", required = true)
                    )
                )
            )
            add(
                fn(
                    "media_control",
                    "Control active media playback without opening an app.",
                    listOf(
                        prop("action", "STRING", "play, pause, toggle, next, previous, or stop", required = true)
                    )
                )
            )
            add(
                fn(
                    "set_volume",
                    "Set media volume percentage or adjust up, down, mute, or unmute.",
                    listOf(
                        prop("percent", "INTEGER", "Volume percentage 0 to 100", required = false),
                        prop("direction", "STRING", "up, down, mute, or unmute", required = false)
                    )
                )
            )
            add(
                fn(
                    "set_flashlight",
                    "Turn the phone flashlight on or off.",
                    listOf(
                        prop("on", "BOOLEAN", "True to turn flashlight on, false to turn off", required = true)
                    )
                )
            )
            add(
                fn(
                    "set_alarm",
                    "Set an alarm for an hour and minute.",
                    listOf(
                        prop("hour", "INTEGER", "Hour in 24-hour format (0-23)", required = true),
                        prop("minute", "INTEGER", "Minute (0-59)", required = true),
                        prop("label", "STRING", "Optional alarm label", required = false)
                    )
                )
            )
            add(
                fn(
                    "set_timer",
                    "Start a countdown timer in seconds.",
                    listOf(
                        prop("seconds", "INTEGER", "Duration in seconds", required = true),
                        prop("label", "STRING", "Optional timer label", required = false)
                    )
                )
            )
            add(
                fn(
                    "call_contact",
                    "Call a contact by name or phone number.",
                    listOf(
                        prop("name", "STRING", "Contact name or phone number", required = true),
                        prop("user_confirmed", "BOOLEAN", "True after user confirms calling an uncalled number", required = false)
                    )
                )
            )
            add(
                fn(
                    "set_voice",
                    "Switch Jarvis's voice to one of Aoede, Charon, Kore, Fenrir, Puck, Leda, Orus, Zephyr.",
                    listOf(
                        prop("name", "STRING", "Canonical voice name", required = true)
                    )
                )
            )
            add(
                fn(
                    "task_done",
                    "Mark the multi-step phone task complete with a short summary.",
                    listOf(
                        prop("summary", "STRING", "Short outcome summary", required = true)
                    )
                )
            )
        }

        val wrapper = JsonObject().apply {
            add("functionDeclarations", declarations)
        }
        return JsonArray().apply { add(wrapper) }
    }

    private data class ParamSpec(
        val name: String,
        val type: String,
        val description: String,
        val required: Boolean
    )

    private fun prop(
        name: String,
        type: String,
        description: String,
        required: Boolean
    ) = ParamSpec(name, type, description, required)

    private fun fn(
        name: String,
        description: String,
        params: List<ParamSpec>
    ): JsonObject {
        val properties = JsonObject()
        val requiredArr = JsonArray()
        for (p in params) {
            properties.add(
                p.name,
                JsonObject().apply {
                    addProperty("type", p.type)
                    addProperty("description", p.description)
                }
            )
            if (p.required) {
                requiredArr.add(p.name)
            }
        }
        return JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            add(
                "parameters",
                JsonObject().apply {
                    addProperty("type", "OBJECT")
                    add("properties", properties)
                    if (requiredArr.size() > 0) {
                        add("required", requiredArr)
                    }
                }
            )
        }
    }
}

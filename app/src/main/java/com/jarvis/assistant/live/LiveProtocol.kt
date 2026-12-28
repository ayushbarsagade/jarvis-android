package com.jarvis.assistant.live

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.data.JarvisPreferences

internal object LiveProtocol {
    private val gson = Gson()

    fun buildSetupPayload(preferences: JarvisPreferences, voiceName: String): String {
        val systemText = PromptBuilder.build(preferences)
        val setup = JsonObject().apply {
            addProperty("model", JarvisConstants.GEMINI_LIVE_MODEL)
            add(
                "generationConfig",
                JsonObject().apply {
                    add("responseModalities", JsonArray().apply { add("AUDIO") })
                    add(
                        "speechConfig",
                        JsonObject().apply {
                            add(
                                "voiceConfig",
                                JsonObject().apply {
                                    add(
                                        "prebuiltVoiceConfig",
                                        JsonObject().apply {
                                            addProperty("voiceName", voiceName)
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
            add(
                "systemInstruction",
                JsonObject().apply {
                    add(
                        "parts",
                        JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", systemText) })
                        }
                    )
                }
            )
            add(
                "realtimeInputConfig",
                JsonObject().apply {
                    add(
                        "automaticActivityDetection",
                        JsonObject().apply {
                            addProperty("disabled", false)
                            addProperty("silenceDurationMs", 600)
                        }
                    )
                }
            )
            add("inputAudioTranscription", JsonObject())
            add("tools", ToolDeclarations.buildToolsArray())
        }
        return gson.toJson(JsonObject().apply { add("setup", setup) })
    }

    fun buildAudioInputPayload(base64Pcm: String): String {
        return """{"realtimeInput":{"audio":{"mimeType":"audio/pcm;rate=16000","data":"$base64Pcm"}}}"""
    }

    fun buildToolResponsePayload(id: String, name: String, responseObj: JsonObject): String {
        val fnResp = JsonObject().apply {
            addProperty("id", id)
            addProperty("name", name)
            add("response", responseObj)
        }
        val wrapper = JsonObject().apply {
            add(
                "toolResponse",
                JsonObject().apply {
                    add("functionResponses", JsonArray().apply { add(fnResp) })
                }
            )
        }
        return gson.toJson(wrapper)
    }
}

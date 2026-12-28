package com.jarvis.assistant.live

import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.audio.PcmPlayer
import com.jarvis.assistant.data.JarvisConstants
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

class VoicePreviewPlayer {
    private sealed interface PreviewOutcome {
        data object Ok : PreviewOutcome
        data class Failed(val message: String) : PreviewOutcome
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeScope: CoroutineScope? = null
    private var activeSocket: WebSocket? = null
    private var activePlayer: PcmPlayer? = null

    fun play(
        apiKey: String?,
        voiceName: String,
        onFinished: (error: String?) -> Unit
    ) {
        stop()

        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) {
            onFinished("add api key first")
            return
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        activeScope = scope
        val player = PcmPlayer(
            onAudioLevel = {},
            onPlaybackStateChanged = {}
        ).also { it.start() }
        activePlayer = player

        val done = CompletableDeferred<PreviewOutcome>()
        val request = Request.Builder()
            .url("${JarvisConstants.GEMINI_LIVE_WS_BASE}?key=$key")
            .build()

        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildSetupJson(voiceName))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(webSocket, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleMessage(webSocket, bytes.utf8())
            }

            private fun handleMessage(webSocket: WebSocket, jsonText: String) {
                val obj = runCatching {
                    JsonParser.parseString(jsonText).asJsonObject
                }.getOrNull() ?: return

                if (obj.has("setupComplete")) {
                    webSocket.send(buildPreviewTurnJson())
                    return
                }

                val serverContent = obj.getAsJsonObject("serverContent") ?: return
                val modelTurn = serverContent.getAsJsonObject("modelTurn")
                val parts = modelTurn?.getAsJsonArray("parts")
                if (parts != null) {
                    for (elem in parts) {
                        val partObj = elem.asJsonObject
                        val inlineData = partObj.getAsJsonObject("inlineData") ?: continue
                        val mime = inlineData.get("mimeType")?.asString.orEmpty()
                        val data = inlineData.get("data")?.asString.orEmpty()
                        if (mime.startsWith("audio/pcm") && data.isNotEmpty()) {
                            val pcm = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()
                            if (pcm != null && pcm.isNotEmpty()) {
                                player.enqueue(pcm)
                            }
                        }
                    }
                }

                if (serverContent.get("turnComplete")?.asBoolean == true) {
                    done.complete(PreviewOutcome.Ok)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                val outcome = if (code == 1000) {
                    PreviewOutcome.Ok
                } else {
                    PreviewOutcome.Failed("ws $code")
                }
                done.complete(outcome)
                webSocket.close(1000, null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = response?.code?.let { "http $it" } ?: JarvisConstants.sanitizeError(t.message)
                done.complete(PreviewOutcome.Failed(msg))
            }
        })
        activeSocket = socket

        scope.launch {
            val outcome = withTimeoutOrNull(12_000L) { done.await() }
                ?: PreviewOutcome.Failed("preview timeout")
            if (outcome is PreviewOutcome.Ok) {
                player.awaitDrain(6_000L)
            }
            val errorMsg = (outcome as? PreviewOutcome.Failed)?.message
            cleanupInternal()
            mainHandler.post {
                onFinished(errorMsg)
            }
        }
    }

    fun stop() {
        cleanupInternal()
    }

    private fun cleanupInternal() {
        runCatching { activeSocket?.close(1000, "done") }
        activeSocket = null
        runCatching { activePlayer?.stop() }
        activePlayer = null
        activeScope?.cancel()
        activeScope = null
    }

    private fun buildSetupJson(voiceName: String): String {
        val root = JsonObject()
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
        }
        root.add("setup", setup)
        return root.toString()
    }

    private fun buildPreviewTurnJson(): String {
        val part = JsonObject().apply {
            addProperty("text", "Say only: Hi, this is my new voice.")
        }
        val turn = JsonObject().apply {
            addProperty("role", "user")
            add("parts", JsonArray().apply { add(part) })
        }
        val clientContent = JsonObject().apply {
            add("turns", JsonArray().apply { add(turn) })
            addProperty("turnComplete", true)
        }
        return JsonObject().apply { add("clientContent", clientContent) }.toString()
    }
}

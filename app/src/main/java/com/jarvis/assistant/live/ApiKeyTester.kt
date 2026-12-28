package com.jarvis.assistant.live

import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisConstants
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

object ApiKeyTester {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    suspend fun testApiKey(rawKey: String): Boolean = withContext(Dispatchers.IO) {
        val key = rawKey.trim()
        if (key.isEmpty()) return@withContext false

        val result = CompletableDeferred<Boolean>()
        val request = Request.Builder()
            .url("${JarvisConstants.GEMINI_LIVE_WS_BASE}?key=$key")
            .build()

        var socket: WebSocket? = null
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setupPayload = """
                    {
                      "setup": {
                        "model": "${JarvisConstants.GEMINI_LIVE_MODEL}",
                        "generationConfig": {
                          "responseModalities": ["AUDIO"]
                        }
                      }
                    }
                """.trimIndent()
                webSocket.send(setupPayload)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handlePayload(webSocket, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handlePayload(webSocket, bytes.utf8())
            }

            private fun handlePayload(webSocket: WebSocket, jsonText: String) {
                val ok = runCatching {
                    val obj = JsonParser.parseString(jsonText).asJsonObject
                    obj.has("setupComplete")
                }.getOrDefault(false)
                if (ok && result.complete(true)) {
                    webSocket.close(1000, "test complete")
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                result.complete(false)
                webSocket.close(1000, null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                result.complete(false)
            }
        })

        val passed = withTimeoutOrNull(9_000L) { result.await() } ?: false
        runCatching { socket.close(1000, "done") }
        passed
    }
}

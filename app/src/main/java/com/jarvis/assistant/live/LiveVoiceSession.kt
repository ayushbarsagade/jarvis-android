package com.jarvis.assistant.live

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.audio.AudioSessionRouter
import com.jarvis.assistant.audio.ChimePlayer
import com.jarvis.assistant.audio.MicRecorder
import com.jarvis.assistant.audio.PcmPlayer
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.ui.orb.OrbState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class LiveVoiceSession(
    private val context: Context,
    private val preferences: JarvisPreferences,
    private val onExecuteTool: suspend (name: String, args: JsonObject) -> JsonObject,
    private val onCancelRequested: () -> Unit,
    private val onOrbStateChanged: (OrbState) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onTransientError: (String) -> Unit,
    private val onTaskRunningChanged: (Boolean) -> Unit,
    private val onSessionEnded: () -> Unit
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioRouter = AudioSessionRouter(context)
    private val setupComplete = AtomicBoolean(false)
    private val modelSpeaking = AtomicBoolean(false)
    private val closingManually = AtomicBoolean(false)
    private val stopped = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)
    private val lastActivityMs = AtomicLong(SystemClock.elapsedRealtime())
    private val inFlightTools = ConcurrentHashMap<String, Job>()
    private val transcriptBuffer = StringBuilder()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var pendingVoiceSwitch: String? = null

    @Volatile
    private var activeVoice: String = preferences.getVoice()

    private val pcmPlayer = PcmPlayer(
        onAudioLevel = { level -> if (modelSpeaking.get()) onAudioLevel(level) },
        onPlaybackStateChanged = { speaking ->
            modelSpeaking.set(speaking)
            if (speaking) markActivity()
            refreshOrbState()
        }
    )

    private val micRecorder = MicRecorder(
        onPcmChunkBase64 = { base64 ->
            if (setupComplete.get() && !stopped.get()) {
                webSocket?.send(LiveProtocol.buildAudioInputPayload(base64))
            }
        },
        onAudioLevel = { level -> if (!modelSpeaking.get()) onAudioLevel(level) },
        onSpeechDetected = { markActivity() },
        onError = { err ->
            onTransientError(err)
            stop()
        }
    )

    fun start(): Boolean {
        val key = preferences.getApiKey()
        if (key.isNullOrBlank()) {
            onTransientError("add your api key in settings")
            onSessionEnded()
            return false
        }
        activeVoice = preferences.getVoice()
        audioRouter.acquire()
        pcmPlayer.start()
        if (!micRecorder.start()) {
            audioRouter.release()
            pcmPlayer.stop()
            onSessionEnded()
            return false
        }
        onOrbStateChanged(OrbState.LISTENING)
        scope.launch { ChimePlayer.playConnectingChime() }
        openWebSocket(key, activeVoice)
        startInactivityWatchdog()
        return true
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        closingManually.set(true)
        inFlightTools.values.forEach { it.cancel() }
        inFlightTools.clear()
        onTaskRunningChanged(false)
        runCatching { webSocket?.close(1000, "session ended") }
        webSocket = null
        micRecorder.stop()
        pcmPlayer.stop()
        audioRouter.release()
        scope.cancel()
        onAudioLevel(0f)
        onOrbStateChanged(OrbState.STANDBY)
        onSessionEnded()
    }

    private fun openWebSocket(apiKey: String, voiceName: String) {
        if (stopped.get()) return
        setupComplete.set(false)
        markActivity()
        val request = Request.Builder().url("${JarvisConstants.GEMINI_LIVE_WS_BASE}?key=$apiKey").build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(LiveProtocol.buildSetupPayload(preferences, voiceName))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingJson(webSocket, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncomingJson(webSocket, bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                if (closingManually.get() || stopped.get()) return
                handleDisconnect(httpCode = null, wsCode = code, detail = reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (closingManually.get() || stopped.get()) return
                handleDisconnect(httpCode = response?.code, wsCode = null, detail = t.message)
            }
        })
    }

    private fun handleIncomingJson(socket: WebSocket, jsonText: String) {
        if (socket !== webSocket || stopped.get()) return
        val obj = runCatching { JsonParser.parseString(jsonText).asJsonObject }.getOrNull() ?: return

        if (obj.has("setupComplete")) {
            setupComplete.set(true)
            reconnectAttempts.set(0)
            markActivity()
            refreshOrbState()
            return
        }
        if (obj.has("goAway")) {
            triggerQuietReconnect()
            return
        }
        if (obj.has("toolCall")) {
            markActivity()
            handleToolCall(obj.getAsJsonObject("toolCall"))
        }
        if (obj.has("toolCallCancellation")) {
            obj.getAsJsonObject("toolCallCancellation")?.getAsJsonArray("ids")?.forEach { elem ->
                inFlightTools.remove(elem.asString)?.cancel()
            }
        }
        if (obj.has("serverContent")) {
            markActivity()
            handleServerContent(obj.getAsJsonObject("serverContent"))
        }
    }

    private fun handleServerContent(serverContent: JsonObject) {
        if (serverContent.get("interrupted")?.asBoolean == true) {
            transcriptBuffer.clear()
            pcmPlayer.interrupt()
            modelSpeaking.set(false)
            onOrbStateChanged(OrbState.LISTENING)
            pendingVoiceSwitch?.let { newVoice ->
                pendingVoiceSwitch = null
                reconnectWithNewVoice(newVoice)
            }
            return
        }

        val chunk = serverContent.getAsJsonObject("inputTranscription")?.get("text")?.asString
        if (!chunk.isNullOrBlank()) {
            transcriptBuffer.append(' ').append(chunk.lowercase())
            if (transcriptBuffer.length > 160) transcriptBuffer.delete(0, transcriptBuffer.length - 160)
            if (isVoiceStopCommand(transcriptBuffer.toString())) {
                transcriptBuffer.clear()
                onCancelRequested()
            }
        }

        serverContent.getAsJsonObject("modelTurn")?.getAsJsonArray("parts")?.forEach { elem ->
            val inlineData = elem.asJsonObject.getAsJsonObject("inlineData") ?: return@forEach
            val mime = inlineData.get("mimeType")?.asString.orEmpty()
            val data = inlineData.get("data")?.asString.orEmpty()
            if (mime.startsWith("audio/pcm") && data.isNotEmpty()) {
                val pcm = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()
                if (pcm != null && pcm.isNotEmpty()) pcmPlayer.enqueue(pcm)
            }
        }

        if (serverContent.get("turnComplete")?.asBoolean == true) {
            transcriptBuffer.clear()
            pendingVoiceSwitch?.let { nextVoice ->
                pendingVoiceSwitch = null
                scope.launch {
                    pcmPlayer.awaitDrain(7_000L)
                    if (!stopped.get()) reconnectWithNewVoice(nextVoice)
                }
            }
        }
    }

    private fun handleToolCall(toolCall: JsonObject) {
        val calls = toolCall.getAsJsonArray("functionCalls") ?: return
        for (elem in calls) {
            val callObj = elem.asJsonObject
            val id = callObj.get("id")?.asString ?: continue
            val name = callObj.get("name")?.asString ?: continue
            val args = callObj.getAsJsonObject("args") ?: JsonObject()

            val job = scope.launch {
                try {
                    if (name in UI_TASK_TOOLS) onTaskRunningChanged(true)
                    refreshOrbState()
                    val responseObj = onExecuteTool(name, args)
                    markActivity()
                    webSocket?.send(LiveProtocol.buildToolResponsePayload(id, name, responseObj))

                    if (name == "set_voice" && responseObj.get("ok")?.asBoolean == true) {
                        responseObj.get("voice")?.asString?.takeIf { it.isNotBlank() }?.let {
                            pendingVoiceSwitch = it
                        }
                    }
                    if (name == "task_done") onTaskRunningChanged(false)
                } finally {
                    inFlightTools.remove(id)
                    refreshOrbState()
                }
            }
            inFlightTools[id] = job
        }
    }

    private fun reconnectWithNewVoice(newVoice: String) {
        if (stopped.get()) return
        activeVoice = newVoice
        val key = preferences.getApiKey() ?: return
        runCatching { webSocket?.close(1000, "voice switch") }
        openWebSocket(key, newVoice)
    }

    private fun triggerQuietReconnect() {
        if (stopped.get()) return
        if (reconnectAttempts.incrementAndGet() > MAX_RECONNECT_RETRIES) {
            onTransientError("session expired")
            stop()
            return
        }
        val key = preferences.getApiKey() ?: run { stop(); return }
        scope.launch {
            pcmPlayer.awaitDrain(3_000L)
            if (stopped.get()) return@launch
            runCatching { webSocket?.close(1000, "reconnect") }
            delay(250)
            if (!stopped.get()) openWebSocket(key, activeVoice)
        }
    }

    private fun handleDisconnect(httpCode: Int?, wsCode: Int?, detail: String?) {
        val nonRetryable = httpCode in listOf(400, 401, 403, 404) || wsCode in listOf(1002, 1003, 1007, 1008)
        if (!nonRetryable && reconnectAttempts.incrementAndGet() <= MAX_RECONNECT_RETRIES) {
            val key = preferences.getApiKey()
            if (!key.isNullOrBlank()) {
                scope.launch {
                    delay(400)
                    if (!stopped.get()) openWebSocket(key, activeVoice)
                }
                return
            }
        }
        val errLabel = when {
            httpCode != null -> "http $httpCode"
            wsCode != null -> "ws $wsCode: ${JarvisConstants.sanitizeError(detail)}"
            else -> JarvisConstants.sanitizeError(detail)
        }
        onTransientError(errLabel)
        stop()
    }

    private fun startInactivityWatchdog() {
        scope.launch {
            while (isActive && !stopped.get()) {
                delay(250)
                if (!setupComplete.get()) continue
                if (modelSpeaking.get() || inFlightTools.isNotEmpty()) {
                    markActivity()
                    continue
                }
                if (SystemClock.elapsedRealtime() - lastActivityMs.get() >= INACTIVITY_TIMEOUT_MS) {
                    stop()
                    break
                }
            }
        }
    }

    private fun markActivity() = lastActivityMs.set(SystemClock.elapsedRealtime())

    private fun refreshOrbState() {
        if (stopped.get()) return
        val next = when {
            modelSpeaking.get() -> OrbState.SPEAKING
            inFlightTools.isNotEmpty() -> OrbState.THINKING
            else -> OrbState.LISTENING
        }
        onOrbStateChanged(next)
    }

    private fun isVoiceStopCommand(text: String): Boolean {
        val clean = text.replace(Regex("[^a-z\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        return clean.endsWith("stop") || clean.endsWith("cancel") ||
            clean.endsWith("never mind") || clean.endsWith("nevermind")
    }

    companion object {
        private const val INACTIVITY_TIMEOUT_MS = 10_000L
        private const val MAX_RECONNECT_RETRIES = 2
        private val UI_TASK_TOOLS = setOf("inspect_screen", "tap", "type_text", "scroll", "press_key", "open_app")
    }
}

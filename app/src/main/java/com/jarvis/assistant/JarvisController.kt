package com.jarvis.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.live.LiveVoiceSession
import com.jarvis.assistant.live.VoicePreviewPlayer
import com.jarvis.assistant.service.JarvisForegroundService
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.wake.VoskModelLoader
import com.jarvis.assistant.wake.WakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.vosk.Model

data class JarvisUiState(
    val orbState: OrbState = OrbState.STANDBY,
    val audioLevel: Float = 0f,
    val transientError: String? = null,
    val previewingVoice: String? = null,
    val previewStatus: String? = null,
    val sessionActive: Boolean = false
)

class JarvisController private constructor(context: Context) {
    private val appContext = context.applicationContext
    val preferences = JarvisPreferences(appContext)
    private val toolDispatcher = ToolDispatcher(appContext, preferences)
    private val voicePreviewPlayer = VoicePreviewPlayer()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val micMutex = Mutex()

    private val _uiState = MutableStateFlow(JarvisUiState())
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    @Volatile
    private var voskModel: Model? = null

    @Volatile
    private var wakeEngine: WakeWordEngine? = null

    @Volatile
    private var liveSession: LiveVoiceSession? = null

    private var errorClearJob: Job? = null

    init {
        JarvisForegroundService.onStopTaskAction = {
            toolDispatcher.requestCancel()
            JarvisForegroundService.updateTaskRunning(appContext, false)
        }
        JarvisForegroundService.onServiceStarted = {
            syncWakeEngineState()
        }
    }

    fun onAppResumeOrPermissionChange() {
        syncWakeEngineState()
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        preferences.setWakeWordEnabled(enabled)
        syncWakeEngineState()
    }

    fun onOrbTapped() {
        scope.launch {
            micMutex.withLock {
                val active = liveSession
                if (active != null) {
                    active.stop()
                    liveSession = null
                } else {
                    startLiveSessionLocked()
                }
            }
        }
    }

    fun previewVoice(voiceName: String) {
        val canonical = preferences.setVoice(voiceName) ?: return
        _uiState.update { it.copy(previewingVoice = canonical, previewStatus = null) }

        voicePreviewPlayer.play(
            apiKey = preferences.getApiKey(),
            voiceName = canonical,
            onFinished = { err ->
                _uiState.update {
                    it.copy(
                        previewingVoice = null,
                        previewStatus = err
                    )
                }
            }
        )
    }

    fun stopPreview() {
        voicePreviewPlayer.stop()
        _uiState.update { it.copy(previewingVoice = null, previewStatus = null) }
    }

    private fun syncWakeEngineState() {
        scope.launch {
            micMutex.withLock {
                val micGranted = hasMicPermission()
                val wakeWanted = preferences.isWakeWordEnabled()

                if (!micGranted || !wakeWanted) {
                    wakeEngine?.stopSync()
                    wakeEngine = null
                    if (liveSession == null) {
                        JarvisForegroundService.stop(appContext)
                    }
                    return@withLock
                }

                JarvisForegroundService.start(appContext)
                if (liveSession != null) {
                    return@withLock
                }
                startWakeEngineLocked()
            }
        }
    }

    private suspend fun startWakeEngineLocked() {
        if (!hasMicPermission() || !preferences.isWakeWordEnabled()) return
        if (wakeEngine != null || liveSession != null) return

        val model = voskModel ?: runCatching {
            VoskModelLoader.loadOrUnpack(appContext).also { voskModel = it }
        }.getOrElse {
            postTransientError("wake model failed")
            return
        }

        val engine = WakeWordEngine(
            model = model,
            onWakeDetected = {
                scope.launch {
                    micMutex.withLock {
                        if (liveSession == null) {
                            startLiveSessionLocked()
                        }
                    }
                }
            },
            onError = { err ->
                postTransientError(err)
            }
        )

        if (engine.start()) {
            wakeEngine = engine
        }
    }

    private fun startLiveSessionLocked() {
        if (!hasMicPermission()) {
            postTransientError("microphone permission needed")
            return
        }
        if (preferences.getApiKey().isNullOrBlank()) {
            postTransientError("add your api key in settings")
            return
        }

        // Strict single mic owner: stop & release Vosk AudioRecord + Recognizer synchronously first
        wakeEngine?.stopSync()
        wakeEngine = null
        voicePreviewPlayer.stop()
        toolDispatcher.resetTaskState()

        lateinit var session: LiveVoiceSession
        session = LiveVoiceSession(
            context = appContext,
            preferences = preferences,
            onExecuteTool = { name, args -> toolDispatcher.dispatch(name, args) },
            onCancelRequested = {
                toolDispatcher.requestCancel()
                JarvisForegroundService.updateTaskRunning(appContext, false)
            },
            onOrbStateChanged = { orb ->
                _uiState.update { it.copy(orbState = orb) }
            },
            onAudioLevel = { level ->
                _uiState.update { it.copy(audioLevel = level) }
            },
            onTransientError = { err ->
                postTransientError(err)
            },
            onTaskRunningChanged = { running ->
                JarvisForegroundService.updateTaskRunning(appContext, running)
            },
            onSessionEnded = {
                scope.launch {
                    micMutex.withLock {
                        if (liveSession === session) {
                            liveSession = null
                        }
                        JarvisForegroundService.updateTaskRunning(appContext, false)
                        _uiState.update {
                            it.copy(
                                orbState = OrbState.STANDBY,
                                audioLevel = 0f,
                                sessionActive = false
                            )
                        }
                        startWakeEngineLocked()
                    }
                }
            }
        )

        liveSession = session
        _uiState.update { it.copy(sessionActive = true) }
        if (!session.start()) {
            liveSession = null
            _uiState.update { it.copy(sessionActive = false, orbState = OrbState.STANDBY) }
        }
    }

    private fun postTransientError(message: String) {
        errorClearJob?.cancel()
        _uiState.update { it.copy(transientError = message.lowercase()) }
        errorClearJob = scope.launch {
            delay(4_500L)
            _uiState.update { it.copy(transientError = null) }
        }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        @Volatile
        private var instance: JarvisController? = null

        fun getInstance(context: Context): JarvisController {
            return instance ?: synchronized(this) {
                instance ?: JarvisController(context).also { instance = it }
            }
        }
    }
}

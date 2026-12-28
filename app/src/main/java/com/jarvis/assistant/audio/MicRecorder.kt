package com.jarvis.assistant.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.os.SystemClock
import android.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class MicRecorder(
    private val onPcmChunkBase64: (String) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onSpeechDetected: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running.get()) return true

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("mic buffer unsupported")
            return false
        }
        val bufferBytes = maxOf(minBuf * 2, CHUNK_BYTES * 4)

        val record = openWithFallback(bufferBytes)
        if (record == null) {
            onError("mic start failed")
            return false
        }

        audioRecord = record
        attachEffects(record.audioSessionId)
        running.set(true)

        val startMs = SystemClock.elapsedRealtime()
        workerThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buffer = ByteArray(CHUNK_BYTES)
            while (running.get()) {
                val read = record.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val level = computeRmsLevel(buffer, read)
                onAudioLevel(level)
                if (level > 0.08f) {
                    onSpeechDetected()
                }

                // Mute sending for first 180 ms so the connecting chime does not echo
                if (SystemClock.elapsedRealtime() - startMs >= START_MUTE_MS) {
                    val encoded = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP)
                    onPcmChunkBase64(encoded)
                }
            }
            onAudioLevel(0f)
        }, "JarvisMicRecorder").apply { start() }

        return true
    }

    @SuppressLint("MissingPermission")
    private fun openWithFallback(bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull() ?: continue

            if (candidate.state != AudioRecord.STATE_INITIALIZED) {
                candidate.release()
                continue
            }

            val started = runCatching {
                candidate.startRecording()
                candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING
            }.getOrDefault(false)

            if (started) {
                return candidate
            }
            runCatching { candidate.stop() }
            candidate.release()
        }
        return null
    }

    private fun attachEffects(sessionId: Int) {
        if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            ns = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
    }

    fun stop() {
        running.set(false)
        runCatching { audioRecord?.stop() }
        workerThread?.let { thread ->
            runCatching { thread.join(350) }
        }
        workerThread = null
        runCatching { aec?.release() }
        aec = null
        runCatching { ns?.release() }
        ns = null
        runCatching { audioRecord?.release() }
        audioRecord = null
        onAudioLevel(0f)
    }

    private fun computeRmsLevel(bytes: ByteArray, length: Int): Float {
        val samples = length / 2
        if (samples == 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < length) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toDouble()
            sumSq += sample * sample
            i += 2
        }
        val rms = sqrt(sumSq / samples) / 32768.0
        return (rms * 4.2).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_BYTES = 640 // 20 ms at 16 kHz mono 16-bit
        private const val START_MUTE_MS = 180L
    }
}

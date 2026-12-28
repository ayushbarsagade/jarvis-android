package com.jarvis.assistant.wake

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisConstants
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicBoolean

class WakeWordEngine(
    private val model: Model,
    private val onWakeDetected: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val lock = Any()

    private var audioRecord: AudioRecord? = null
    private var recognizer: Recognizer? = null
    private var workerThread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        synchronized(lock) {
            if (running.get()) return true

            val grammar = buildGrammarJson()
            val rec = runCatching {
                Recognizer(model, SAMPLE_RATE.toFloat(), grammar)
            }.getOrElse {
                onError("wake recognizer failed")
                return false
            }

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                rec.close()
                onError("wake buffer unsupported")
                return false
            }

            val bufferBytes = maxOf(minBuf * 2, READ_BYTES * 4)
            val record = openWithFallback(bufferBytes)
            if (record == null) {
                rec.close()
                onError("wake mic failed")
                return false
            }

            recognizer = rec
            audioRecord = record
            running.set(true)

            val thread = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                val buf = ByteArray(READ_BYTES)
                while (running.get()) {
                    val read = record.read(buf, 0, buf.size)
                    if (read <= 0 || !running.get()) continue

                    // Ignore partialResult completely; only inspect finalized exact matches
                    if (rec.acceptWaveForm(buf, read)) {
                        val text = extractRecognizedText(rec.result)
                        if (text != null && text in JarvisConstants.WAKE_PHRASES) {
                            running.set(false)
                            onWakeDetected()
                            break
                        }
                    }
                }
            }, "JarvisWakeEngine")

            workerThread = thread
            thread.start()
            return true
        }
    }

    fun stopSync() {
        synchronized(lock) {
            running.set(false)
            runCatching { audioRecord?.stop() }
            workerThread?.let { thread ->
                if (Thread.currentThread() !== thread) {
                    runCatching { thread.join(600) }
                }
            }
            workerThread = null
            runCatching { audioRecord?.release() }
            audioRecord = null
            runCatching { recognizer?.close() }
            recognizer = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun openWithFallback(bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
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

    private fun buildGrammarJson(): String {
        val terms = (JarvisConstants.WAKE_PHRASES + "[unk]")
            .joinToString(prefix = "[", postfix = "]", separator = ",") { "\"$it\"" }
        return terms
    }

    private fun extractRecognizedText(resultJson: String?): String? {
        if (resultJson.isNullOrBlank()) return null
        return runCatching {
            JsonParser.parseString(resultJson).asJsonObject
                .get("text")?.asString?.trim()?.lowercase()
        }.getOrNull()
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val READ_BYTES = 3200 // 100 ms chunks at 16 kHz mono 16-bit
    }
}

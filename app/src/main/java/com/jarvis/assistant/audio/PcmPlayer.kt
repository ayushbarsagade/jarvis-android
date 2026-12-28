package com.jarvis.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlinx.coroutines.delay
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

class PcmPlayer(
    private val onAudioLevel: (Float) -> Unit,
    private val onPlaybackStateChanged: (Boolean) -> Unit
) {
    private data class AudioChunk(val generation: Long, val bytes: ByteArray)

    private val queue = LinkedBlockingQueue<AudioChunk>()
    private val generation = AtomicLong(0L)
    private val running = AtomicBoolean(false)
    private val speaking = AtomicBoolean(false)
    private val trackLock = Any()

    private var audioTrack: AudioTrack? = null
    private var workerThread: Thread? = null

    fun start() {
        if (running.get()) return
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE / 5)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        track.play()
        audioTrack = track
        running.set(true)

        workerThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (running.get()) {
                val chunk = queue.poll(80, TimeUnit.MILLISECONDS)
                if (chunk == null) {
                    if (speaking.compareAndSet(true, false)) {
                        onAudioLevel(0f)
                        onPlaybackStateChanged(false)
                    }
                    continue
                }
                if (chunk.generation != generation.get()) {
                    continue
                }

                if (speaking.compareAndSet(false, true)) {
                    onPlaybackStateChanged(true)
                }

                onAudioLevel(computeRmsLevel(chunk.bytes))
                synchronized(trackLock) {
                    if (running.get() && chunk.generation == generation.get()) {
                        audioTrack?.write(chunk.bytes, 0, chunk.bytes.size)
                    }
                }
            }
            onAudioLevel(0f)
            if (speaking.compareAndSet(true, false)) {
                onPlaybackStateChanged(false)
            }
        }, "JarvisPcmPlayer").apply { start() }
    }

    fun enqueue(pcmBytes: ByteArray) {
        if (!running.get() || pcmBytes.isEmpty()) return
        queue.offer(AudioChunk(generation.get(), pcmBytes))
    }

    fun interrupt() {
        generation.incrementAndGet()
        queue.clear()
        synchronized(trackLock) {
            audioTrack?.let { track ->
                runCatching {
                    track.pause()
                    track.flush()
                    track.play()
                }
            }
        }
        onAudioLevel(0f)
        if (speaking.compareAndSet(true, false)) {
            onPlaybackStateChanged(false)
        }
    }

    suspend fun awaitDrain(timeoutMs: Long = 8_000L) {
        val startGen = generation.get()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && running.get()) {
            if (generation.get() != startGen) return
            if (queue.isEmpty() && !speaking.get()) {
                delay(180)
                if (queue.isEmpty() && !speaking.get()) return
            }
            delay(50)
        }
    }

    fun stop() {
        running.set(false)
        generation.incrementAndGet()
        queue.clear()
        synchronized(trackLock) {
            runCatching { audioTrack?.pause() }
            runCatching { audioTrack?.flush() }
            runCatching { audioTrack?.release() }
            audioTrack = null
        }
        workerThread?.let { thread ->
            runCatching { thread.join(350) }
        }
        workerThread = null
        onAudioLevel(0f)
        if (speaking.compareAndSet(true, false)) {
            onPlaybackStateChanged(false)
        }
    }

    private fun computeRmsLevel(bytes: ByteArray): Float {
        val samples = bytes.size / 2
        if (samples == 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < bytes.size) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toDouble()
            sumSq += sample * sample
            i += 2
        }
        val rms = sqrt(sumSq / samples) / 32768.0
        return (rms * 3.8).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        const val SAMPLE_RATE = 24_000
    }
}

package com.jarvis.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

object ChimePlayer {
    private const val SAMPLE_RATE = 24_000

    suspend fun playConnectingChime() = withContext(Dispatchers.Default) {
        val pcm = buildTwoToneChime()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return@withContext

        runCatching {
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(175)
            track.stop()
        }
        runCatching { track.release() }
    }

    private fun buildTwoToneChime(): ShortArray {
        val tone1Samples = (SAMPLE_RATE * 0.065).toInt()
        val gapSamples = (SAMPLE_RATE * 0.015).toInt()
        val tone2Samples = (SAMPLE_RATE * 0.080).toInt()
        val total = tone1Samples + gapSamples + tone2Samples
        val out = ShortArray(total)

        fillTone(out, 0, tone1Samples, 587.33, 0.16)
        fillTone(out, tone1Samples + gapSamples, tone2Samples, 880.0, 0.18)
        return out
    }

    private fun fillTone(
        dst: ShortArray,
        offset: Int,
        count: Int,
        freqHz: Double,
        amplitude: Double
    ) {
        val fadeSamples = (count * 0.25).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > count - fadeSamples -> (count - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val sample = sin(2.0 * PI * freqHz * i / SAMPLE_RATE) * amplitude * env
            dst[offset + i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

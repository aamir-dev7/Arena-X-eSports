package com.example.util

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Ultra-low-latency PCM acoustic UI sound synthesizer.
 * Replaces heavy phone vibration with a delicate, crisp tap sound:
 * - `playSoftTap()`: Very subtle, feather-light micro-tap for tabs, cards, and navigation.
 * - `playSpecialClick()`: Slightly richer, crisp tactile gaming click for primary actions.
 */
object GamingSoundEngine {

    private const val SAMPLE_RATE = 44100
    private val softTapSamples: ShortArray by lazy { buildSoftTapWaveform() }
    private val specialClickSamples: ShortArray by lazy { buildSpecialClickWaveform() }

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private val audioFormat: AudioFormat by lazy {
        AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
    }

    /**
     * Feather-light micro-tap (~4.5ms, very low volume) for tabs, cards, and secondary touches.
     */
    fun playSoftTap() {
        playStaticPcm(softTapSamples, volume = 0.14f)
    }

    /**
     * Slightly fuller, crisp gaming click (~9ms, moderate volume) for primary action buttons.
     */
    fun playSpecialClick() {
        playStaticPcm(specialClickSamples, volume = 0.28f)
    }

    private fun playStaticPcm(samples: ShortArray, volume: Float) {
        try {
            val byteSize = samples.size * 2
            val minBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val track = AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(byteSize.coerceAtLeast(minBuffer))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            // Release exactly once, whichever fires first: the playback marker or
            // the safety timeout below.
            val released = AtomicBoolean(false)
            val releaseTrack = {
                if (released.compareAndSet(false, true)) {
                    try { track.stop() } catch (_: Exception) {}
                    try { track.release() } catch (_: Exception) {}
                }
            }

            track.write(samples, 0, samples.size)
            track.setVolume(volume.coerceIn(0.02f, 1.0f))
            track.setNotificationMarkerPosition(samples.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack?) {
                    releaseTrack()
                }
                override fun onPeriodicNotification(t: AudioTrack?) {}
            })
            track.play()
            // The marker callback is not guaranteed (mute, route change, vendor bug),
            // and a leaked AudioTrack exhausts the tiny system-wide track pool.
            mainHandler.postDelayed({ releaseTrack() }, 300L)
        } catch (_: Exception) {}
    }

    private fun buildSoftTapWaveform(): ShortArray {
        val durationSec = 0.005 // 5ms ultra-clean micro-tick
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            // Pitch drop from 1750Hz to 850Hz with fast exponential envelope
            val freq = 1750.0 - 900.0 * progress
            val envelope = exp(-progress * 6.5) * sin(PI * progress.coerceAtMost(0.25) * 2.0)
            val sample = sin(2.0 * PI * freq * t) * envelope
            out[i] = (sample * Short.MAX_VALUE * 0.55).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun buildSpecialClickWaveform(): ShortArray {
        val durationSec = 0.011 // 11ms crisp dual-harmonic click
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val freq1 = 1350.0 - 450.0 * progress
            val freq2 = 2550.0 - 700.0 * progress
            val envelope = exp(-progress * 5.0) * sin(PI * progress.coerceAtMost(0.2) * 2.5)
            val wave = (0.68 * sin(2.0 * PI * freq1 * t) + 0.32 * sin(2.0 * PI * freq2 * t)) * envelope
            out[i] = (wave * Short.MAX_VALUE * 0.80).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}

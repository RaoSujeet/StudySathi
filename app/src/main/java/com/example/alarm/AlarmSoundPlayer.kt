package com.example.alarm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object AlarmSoundPlayer {
    private const val TAG = "AlarmSoundPlayer"
    private const val SAMPLE_RATE = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playJob: Job? = null

    fun startChimeLoop() {
        stop()
        playJob = scope.launch {
            val chimePcm = buildPeacefulChimePcm()
            while (isActive) {
                playOnce(chimePcm)
                delay(1800L)
            }
        }
    }

    fun stop() {
        playJob?.cancel()
        playJob = null
    }

    private fun playOnce(pcm: ShortArray) {
        var track: AudioTrack? = null
        try {
            val bufferBytes = pcm.size * 2
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            val durationMs = (pcm.size * 1000L) / SAMPLE_RATE
            Thread.sleep(durationMs + 50L)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to play synthesized alarm chime", e)
        } finally {
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    // Gentle ascending pentatonic morning chime: C5 - E5 - G5 - C6 (zero external audio file)
    private fun buildPeacefulChimePcm(): ShortArray {
        val notesHz = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        val noteDurationSec = 0.42
        val totalSamples = (notesHz.size * noteDurationSec * SAMPLE_RATE).toInt()
        val samples = ShortArray(totalSamples)
        val samplesPerNote = (noteDurationSec * SAMPLE_RATE).toInt()

        for (i in 0 until totalSamples) {
            val noteIndex = (i / samplesPerNote).coerceAtMost(notesHz.lastIndex)
            val localSample = i % samplesPerNote
            val t = localSample.toDouble() / SAMPLE_RATE
            val freq = notesHz[noteIndex]

            val attack = (t / 0.02).coerceAtMost(1.0)
            val decay = exp(-4.8 * t)
            val wave = 0.72 * sin(2.0 * PI * freq * t) + 0.18 * sin(2.0 * PI * freq * 2.0 * t)
            val value = (wave * attack * decay * 0.45 * Short.MAX_VALUE).toInt()
            samples[i] = value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return samples
    }
}

package com.minesweeper.offline.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.minesweeper.offline.model.SoundEffect
import java.util.EnumMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SoundFeedbackManager(context: Context) {

    private val appContext = context.applicationContext
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val tracks = EnumMap<SoundEffect, AudioTrack>(SoundEffect::class.java)
    @Volatile
    private var released = false

    private val vibrator: Vibrator? by lazy {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    init {
        executor.execute {
            if (released) return@execute
            SoundEffect.entries.forEach { effect ->
                val pcm = synthesizePcm(effect)
                buildStaticTrack(pcm)?.let { track ->
                    synchronized(tracks) {
                        if (released) {
                            runCatching { track.release() }
                        } else {
                            tracks[effect] = track
                        }
                    }
                }
            }
        }
    }

    fun play(effect: SoundEffect, soundEnabled: Boolean, vibrationEnabled: Boolean) {
        if (released) return
        if (vibrationEnabled) {
            triggerHaptic(effect)
        }
        if (soundEnabled) {
            executor.execute {
                if (released) return@execute
                val track = synchronized(tracks) { tracks[effect] } ?: return@execute
                runCatching {
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        if (track.playState != AudioTrack.PLAYSTATE_STOPPED) {
                            track.stop()
                        }
                        track.setPlaybackHeadPosition(0)
                        track.play()
                    }
                }
            }
        }
    }

    fun release() {
        released = true
        synchronized(tracks) {
            tracks.values.forEach { track ->
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.stop()
                    }
                    track.release()
                }
            }
            tracks.clear()
        }
        runCatching { executor.shutdownNow() }
    }

    private fun triggerHaptic(effect: SoundEffect) {
        val vib = vibrator ?: return
        runCatching {
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (effect == SoundEffect.WIN) {
                    val timings = longArrayOf(0, 28, 48, 28, 48, 55)
                    val amplitudes = intArrayOf(0, 120, 0, 160, 0, 220)
                    vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                } else {
                    val (durationMs, amplitude) = when (effect) {
                        SoundEffect.REVEAL -> 12L to 75
                        SoundEffect.CASCADE -> 18L to 95
                        SoundEffect.FLAG -> 24L to 140
                        SoundEffect.HINT -> 20L to 110
                        SoundEffect.EXPLODE -> 95L to 245
                        SoundEffect.WIN -> 40L to 180
                    }
                    vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                }
            } else {
                val durationMs = when (effect) {
                    SoundEffect.REVEAL -> 12L
                    SoundEffect.CASCADE -> 18L
                    SoundEffect.FLAG -> 24L
                    SoundEffect.HINT -> 20L
                    SoundEffect.WIN -> 60L
                    SoundEffect.EXPLODE -> 95L
                }
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        }
    }

    private fun buildStaticTrack(samples: ShortArray): AudioTrack? {
        return runCatching {
            val bufferBytes = samples.size * 2
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return null
            }
            val written = track.write(samples, 0, samples.size)
            if (written < 0) {
                track.release()
                return null
            }
            track
        }.getOrNull()
    }

    private fun synthesizePcm(effect: SoundEffect): ShortArray {
        return when (effect) {
            SoundEffect.REVEAL -> generateTone(durationMs = 45, startFreq = 760.0, endFreq = 540.0, volume = 0.28)
            SoundEffect.CASCADE -> generateDualTone(
                durationMs = 115,
                freq1 = 523.25,
                freq2 = 783.99,
                volume = 0.28
            )
            SoundEffect.FLAG -> generateTone(durationMs = 42, startFreq = 420.0, endFreq = 640.0, volume = 0.34)
            SoundEffect.HINT -> generateDualTone(
                durationMs = 135,
                freq1 = 659.25,
                freq2 = 987.77,
                volume = 0.26
            )
            SoundEffect.WIN -> generateArpeggio(
                notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50),
                noteDurationMs = 105,
                volume = 0.30
            )
            SoundEffect.EXPLODE -> generateExplosion(durationMs = 280, volume = 0.45)
        }
    }

    private fun generateTone(
        durationMs: Int,
        startFreq: Double,
        endFreq: Double,
        volume: Double
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = startFreq + (endFreq - startFreq) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-4.8 * t) * attackEnvelope(i)
            val sample = sin(phase) * env * volume
            out[i] = (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun generateDualTone(
        durationMs: Int,
        freq1: Double,
        freq2: Double,
        volume: Double
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val half = count / 2
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val freq = if (i < half) freq1 else freq2
            val localT = if (i < half) i.toDouble() / half else (i - half).toDouble() / (count - half)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-3.5 * localT) * attackEnvelope(if (i < half) i else i - half)
            val sample = sin(phase) * env * volume
            out[i] = (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun generateArpeggio(
        notes: DoubleArray,
        noteDurationMs: Int,
        volume: Double
    ): ShortArray {
        val noteSamples = (SAMPLE_RATE * noteDurationMs) / 1000
        val total = noteSamples * notes.size
        val out = ShortArray(total)
        for (n in notes.indices) {
            val freq = notes[n]
            var phase = 0.0
            val offset = n * noteSamples
            val decay = if (n == notes.lastIndex) 2.5 else 4.0
            for (i in 0 until noteSamples) {
                val t = i.toDouble() / noteSamples
                phase += 2.0 * PI * freq / SAMPLE_RATE
                val env = exp(-decay * t) * attackEnvelope(i)
                val harmonic = 0.8 * sin(phase) + 0.2 * sin(phase * 2.0)
                val sample = harmonic * env * volume
                out[offset + i] = (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    private fun generateExplosion(durationMs: Int, volume: Double): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        val rng = Random(42)
        var filteredNoise = 0.0
        var lowPhase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val rawNoise = rng.nextDouble(-1.0, 1.0)
            // Simple 1-pole low-pass filter that darkens over time
            val alpha = 0.25 - 0.18 * t
            filteredNoise += alpha * (rawNoise - filteredNoise)
            val lowFreq = 115.0 - 65.0 * t
            lowPhase += 2.0 * PI * lowFreq / SAMPLE_RATE
            val rumble = sin(lowPhase)
            val env = exp(-4.2 * t) * attackEnvelope(i)
            val mixed = (0.65 * filteredNoise + 0.35 * rumble) * env * volume
            out[i] = (mixed.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun attackEnvelope(sampleIndex: Int): Double {
        val attackSamples = 45
        return if (sampleIndex < attackSamples) sampleIndex.toDouble() / attackSamples else 1.0
    }

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}

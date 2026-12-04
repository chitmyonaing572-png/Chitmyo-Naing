package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure-Android synthesized tea-shop SFX and cozy background ambiance engine.
 * Pre-renders crisp multi-harmonic PCM audio on background threads so every action
 * (orders, tray service, VIP gifts, follows, likes) always has lively audio without
 * needing external audio assets or TTS engines.
 */
class TeaShopSoundEngine(
    private val scope: CoroutineScope
) {
    private val sampleRate = 22050

    @Volatile
    private var sfxEnabled = true

    @Volatile
    private var bgmEnabled = true

    @Volatile
    private var inForeground = true

    private var bgmTrack: AudioTrack? = null
    private var bgmJob: Job? = null

    private val orderBellPcm: ShortArray by lazy {
        renderMelody(
            listOf(
                ToneNote(freq = 880.0, startSec = 0.0, durSec = 0.16, amp = 0.42),
                ToneNote(freq = 1174.66, startSec = 0.09, durSec = 0.24, amp = 0.45)
            ),
            totalSec = 0.36
        )
    }

    private val serveChimePcm: ShortArray by lazy {
        renderMelody(
            listOf(
                ToneNote(freq = 523.25, startSec = 0.0, durSec = 0.12, amp = 0.35),
                ToneNote(freq = 659.25, startSec = 0.08, durSec = 0.14, amp = 0.38),
                ToneNote(freq = 783.99, startSec = 0.16, durSec = 0.26, amp = 0.44)
            ),
            totalSec = 0.44
        )
    }

    private val vipFanfarePcm: ShortArray by lazy {
        renderMelody(
            listOf(
                ToneNote(freq = 392.00, startSec = 0.00, durSec = 0.16, amp = 0.38),
                ToneNote(freq = 493.88, startSec = 0.08, durSec = 0.16, amp = 0.40),
                ToneNote(freq = 587.33, startSec = 0.16, durSec = 0.18, amp = 0.42),
                ToneNote(freq = 783.99, startSec = 0.24, durSec = 0.32, amp = 0.50),
                ToneNote(freq = 987.77, startSec = 0.32, durSec = 0.42, amp = 0.48)
            ),
            totalSec = 0.78
        )
    }

    private val followChimePcm: ShortArray by lazy {
        renderMelody(
            listOf(
                ToneNote(freq = 659.25, startSec = 0.00, durSec = 0.14, amp = 0.35),
                ToneNote(freq = 880.00, startSec = 0.10, durSec = 0.24, amp = 0.40)
            ),
            totalSec = 0.36
        )
    }

    private val connectSuccessPcm: ShortArray by lazy {
        renderMelody(
            listOf(
                ToneNote(freq = 587.33, startSec = 0.00, durSec = 0.14, amp = 0.38),
                ToneNote(freq = 880.00, startSec = 0.09, durSec = 0.28, amp = 0.45)
            ),
            totalSec = 0.40
        )
    }

    private val likePopPcm: ShortArray by lazy {
        renderPop(startFreq = 520.0, endFreq = 920.0, durSec = 0.085, amp = 0.30)
    }

    private val bgmLoopPcm: ShortArray by lazy {
        // Gentle 6-second warm Myanmar pentatonic acoustic tea-shop chime loop
        val notes = listOf(
            ToneNote(freq = 261.63, startSec = 0.00, durSec = 0.55, amp = 0.14),
            ToneNote(freq = 329.63, startSec = 0.45, durSec = 0.50, amp = 0.13),
            ToneNote(freq = 392.00, startSec = 0.90, durSec = 0.65, amp = 0.14),
            ToneNote(freq = 440.00, startSec = 1.50, durSec = 0.55, amp = 0.13),
            ToneNote(freq = 392.00, startSec = 2.00, durSec = 0.70, amp = 0.14),
            ToneNote(freq = 329.63, startSec = 2.75, durSec = 0.55, amp = 0.12),
            ToneNote(freq = 293.66, startSec = 3.25, durSec = 0.60, amp = 0.13),
            ToneNote(freq = 392.00, startSec = 3.90, durSec = 0.55, amp = 0.13),
            ToneNote(freq = 523.25, startSec = 4.45, durSec = 0.70, amp = 0.14),
            ToneNote(freq = 440.00, startSec = 5.05, durSec = 0.55, amp = 0.12),
            ToneNote(freq = 329.63, startSec = 5.55, durSec = 0.55, amp = 0.12)
        )
        renderMelody(notes, totalSec = 6.2)
    }

    fun updateAudioConfig(sfx: Boolean, bgm: Boolean) {
        sfxEnabled = sfx
        bgmEnabled = bgm
        syncBgmState()
    }

    fun setAppForeground(foreground: Boolean) {
        inForeground = foreground
        syncBgmState()
    }

    fun playOrderBell() = playOneShot(orderBellPcm)
    fun playWaiterServe() = playOneShot(serveChimePcm)
    fun playVipFanfare() = playOneShot(vipFanfarePcm)
    fun playFollowChime() = playOneShot(followChimePcm)
    fun playLikePop() = playOneShot(likePopPcm)
    fun playConnectSuccess() = playOneShot(connectSuccessPcm)

    private fun playOneShot(pcm: ShortArray) {
        if (!sfxEnabled || !inForeground) return
        scope.launch(Dispatchers.Default) {
            try {
                val byteCount = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteCount)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.setVolume(0.75f)
                track.play()
                val durationMs = (pcm.size * 1000L / sampleRate) + 120L
                delay(durationMs)
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    private fun syncBgmState() {
        val shouldPlay = bgmEnabled && inForeground
        if (shouldPlay && bgmJob?.isActive != true) {
            startBgmLoop()
        } else if (!shouldPlay) {
            stopBgmLoop()
        }
    }

    private fun startBgmLoop() {
        bgmJob?.cancel()
        bgmJob = scope.launch(Dispatchers.Default) {
            try {
                val pcm = bgmLoopPcm
                val byteCount = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteCount)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.setLoopPoints(0, pcm.size, -1)
                track.setVolume(0.24f)
                bgmTrack = track
                track.play()
                while (isActive && bgmEnabled && inForeground) {
                    delay(500L)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    bgmTrack?.stop()
                    bgmTrack?.release()
                } catch (_: Exception) {
                }
                bgmTrack = null
            }
        }
    }

    private fun stopBgmLoop() {
        bgmJob?.cancel()
        bgmJob = null
        try {
            bgmTrack?.stop()
            bgmTrack?.release()
        } catch (_: Exception) {
        }
        bgmTrack = null
    }

    fun release() {
        sfxEnabled = false
        bgmEnabled = false
        stopBgmLoop()
    }

    private data class ToneNote(
        val freq: Double,
        val startSec: Double,
        val durSec: Double,
        val amp: Double
    )

    private fun renderMelody(notes: List<ToneNote>, totalSec: Double): ShortArray {
        val totalSamples = (totalSec * sampleRate).toInt().coerceAtLeast(1)
        val mix = DoubleArray(totalSamples)
        for (note in notes) {
            val startIdx = (note.startSec * sampleRate).toInt().coerceAtLeast(0)
            val durSamples = (note.durSec * sampleRate).toInt().coerceAtLeast(1)
            val attackSamples = (0.012 * sampleRate).toInt().coerceAtLeast(1)
            for (i in 0 until durSamples) {
                val idx = startIdx + i
                if (idx >= totalSamples) break
                val t = i.toDouble() / sampleRate
                val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
                val decay = exp(-5.0 * (i.toDouble() / durSamples))
                // Warm marimba/bell timbre: fundamental + soft 2nd harmonic
                val wave = sin(2.0 * PI * note.freq * t) * 0.80 +
                    sin(2.0 * PI * (note.freq * 2.0) * t) * 0.20
                mix[idx] += wave * note.amp * attack * decay
            }
        }
        return ShortArray(totalSamples) { i ->
            (mix[i].coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun renderPop(startFreq: Double, endFreq: Double, durSec: Double, amp: Double): ShortArray {
        val totalSamples = (durSec * sampleRate).toInt().coerceAtLeast(1)
        var phase = 0.0
        return ShortArray(totalSamples) { i ->
            val progress = i.toDouble() / totalSamples
            val freq = startFreq + (endFreq - startFreq) * progress
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(PI * progress) * exp(-2.2 * progress)
            val sample = sin(phase) * amp * env
            (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

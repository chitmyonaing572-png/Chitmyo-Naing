package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import com.example.model.Mp3Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Tea-shop audio engine:
 * - Plays up to 5 user-selected MP3 background songs continuously in a loop via MediaPlayer
 * - Falls back to synthesized cozy tea-shop ambiance when no custom MP3 is added
 * - Plays crisp multi-harmonic SFX (order bell, tray delivery, VIP fanfare, follow, like pop)
 * - Supports automatic volume ducking while Burmese TTS announces viewer orders
 */
class TeaShopSoundEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val sampleRate = 22050

    @Volatile
    private var sfxEnabled = true

    @Volatile
    private var bgmEnabled = true

    @Volatile
    private var inForeground = true

    @Volatile
    private var duckedForVoice = false

    private var playlist: List<Mp3Track> = emptyList()
    private var currentTrackIndex = 0
    private var mediaPlayer: MediaPlayer? = null

    private var bgmTrack: AudioTrack? = null
    private var bgmJob: Job? = null

    private val _currentMp3Title = MutableStateFlow<String?>(null)
    val currentMp3Title: StateFlow<String?> = _currentMp3Title.asStateFlow()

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

    @Synchronized
    fun updateAudioConfig(sfx: Boolean, bgm: Boolean, tracks: List<Mp3Track>) {
        val playlistChanged = tracks != playlist
        sfxEnabled = sfx
        bgmEnabled = bgm
        playlist = tracks.take(5)
        if (currentTrackIndex >= playlist.size) {
            currentTrackIndex = 0
        }
        if (playlistChanged) {
            stopMp3Player()
        }
        syncBgmState()
    }

    @Synchronized
    fun playMp3At(index: Int) {
        if (index !in playlist.indices) return
        currentTrackIndex = index
        stopMp3Player()
        bgmEnabled = true
        syncBgmState()
    }

    @Synchronized
    fun setDuckedForVoice(ducked: Boolean) {
        duckedForVoice = ducked
        applyCurrentBgmVolume()
    }

    @Synchronized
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
        if (!shouldPlay) {
            stopMp3Player()
            stopSynthBgm()
            _currentMp3Title.value = null
            return
        }

        if (playlist.isNotEmpty()) {
            stopSynthBgm()
            if (mediaPlayer == null) {
                startMp3Track(currentTrackIndex)
            } else {
                try {
                    if (mediaPlayer?.isPlaying == false) {
                        mediaPlayer?.start()
                    }
                    applyCurrentBgmVolume()
                } catch (_: Exception) {
                    stopMp3Player()
                    startMp3Track(currentTrackIndex)
                }
            }
        } else {
            stopMp3Player()
            _currentMp3Title.value = null
            if (bgmJob?.isActive != true) {
                startSynthBgmLoop()
            } else {
                applyCurrentBgmVolume()
            }
        }
    }

    private fun applyCurrentBgmVolume() {
        val mpVol = if (duckedForVoice) 0.14f else 0.45f
        val synthVol = if (duckedForVoice) 0.08f else 0.24f
        try {
            mediaPlayer?.setVolume(mpVol, mpVol)
        } catch (_: Exception) {
        }
        try {
            bgmTrack?.setVolume(synthVol)
        } catch (_: Exception) {
        }
    }

    private fun startMp3Track(index: Int, attemptsLeft: Int = playlist.size) {
        if (playlist.isEmpty() || attemptsLeft <= 0) {
            stopMp3Player()
            _currentMp3Title.value = null
            if (bgmEnabled && inForeground) {
                startSynthBgmLoop()
            }
            return
        }

        val safeIndex = index % playlist.size
        currentTrackIndex = safeIndex
        val track = playlist[safeIndex]
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, Uri.parse(track.uri))
                setOnPreparedListener { player ->
                    synchronized(this@TeaShopSoundEngine) {
                        if (mediaPlayer !== player || !bgmEnabled || !inForeground) {
                            return@setOnPreparedListener
                        }
                        val mpVol = if (duckedForVoice) 0.14f else 0.45f
                        player.setVolume(mpVol, mpVol)
                        player.start()
                        _currentMp3Title.value = track.title
                    }
                }
                setOnCompletionListener { player ->
                    synchronized(this@TeaShopSoundEngine) {
                        if (mediaPlayer !== player) return@setOnCompletionListener
                        stopMp3Player()
                        if (bgmEnabled && inForeground && playlist.isNotEmpty()) {
                            val next = (currentTrackIndex + 1) % playlist.size
                            startMp3Track(next, playlist.size)
                        }
                    }
                }
                setOnErrorListener { player, _, _ ->
                    synchronized(this@TeaShopSoundEngine) {
                        if (mediaPlayer !== player) return@setOnErrorListener true
                        stopMp3Player()
                        if (bgmEnabled && inForeground && playlist.isNotEmpty()) {
                            val next = (currentTrackIndex + 1) % playlist.size
                            startMp3Track(next, attemptsLeft - 1)
                        }
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            stopMp3Player()
            val next = (safeIndex + 1) % playlist.size
            startMp3Track(next, attemptsLeft - 1)
        }
    }

    private fun stopMp3Player() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    private fun startSynthBgmLoop() {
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
                track.setVolume(if (duckedForVoice) 0.08f else 0.24f)
                bgmTrack = track
                track.play()
                while (isActive && bgmEnabled && inForeground && playlist.isEmpty()) {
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

    private fun stopSynthBgm() {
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
        stopMp3Player()
        stopSynthBgm()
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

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
 * - Plays only enabled MP3 songs (up to 5 slots) in rotation via MediaPlayer
 * - Supports "TT Live စမှ နောက်ခံသီချင်း စမည်" (start BGM when Live starts, plus manual track preview)
 * - Falls back to gentle synthesized tea-shop ambiance when no custom MP3 is enabled
 * - Plays crisp multi-harmonic SFX (order bell, tray delivery, VIP fanfare, join chime, like pop)
 * - Plays Burmese voice WAV buffers (from Gemini Burmese TTS) with automatic BGM volume ducking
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
    private var bgmOnlyWhenLive = true

    @Volatile
    private var liveSessionActive = false

    @Volatile
    private var useCopyrightFreeBuiltIn = false

    @Volatile
    private var manualPreviewActive = false

    @Volatile
    private var inForeground = true

    @Volatile
    private var duckedForVoice = false

    private var activePlaylist: List<Mp3Track> = emptyList()
    private var currentTrackIndex = 0
    private var mediaPlayer: MediaPlayer? = null

    private var bgmTrack: AudioTrack? = null
    private var bgmJob: Job? = null

    private val _currentMp3Uri = MutableStateFlow<String?>(null)
    val currentMp3Uri: StateFlow<String?> = _currentMp3Uri.asStateFlow()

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
                ToneNote(freq = 523.25, startSec = 0.0, durSec = 0.12, amp = 0.38),
                ToneNote(freq = 659.25, startSec = 0.08, durSec = 0.14, amp = 0.42),
                ToneNote(freq = 783.99, startSec = 0.16, durSec = 0.28, amp = 0.48)
            ),
            totalSec = 0.46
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
        // 100% original royalty-free & copyright-free gentle Myanmar pentatonic acoustic loop
        val notes = listOf(
            ToneNote(freq = 261.63, startSec = 0.00, durSec = 0.85, amp = 0.12),
            ToneNote(freq = 329.63, startSec = 0.45, durSec = 0.70, amp = 0.11),
            ToneNote(freq = 392.00, startSec = 0.90, durSec = 0.85, amp = 0.12),
            ToneNote(freq = 440.00, startSec = 1.65, durSec = 0.70, amp = 0.12),
            ToneNote(freq = 392.00, startSec = 2.25, durSec = 0.95, amp = 0.12),
            ToneNote(freq = 329.63, startSec = 3.10, durSec = 0.70, amp = 0.11),
            ToneNote(freq = 293.66, startSec = 3.75, durSec = 0.80, amp = 0.12),
            ToneNote(freq = 392.00, startSec = 4.50, durSec = 0.75, amp = 0.11),
            ToneNote(freq = 523.25, startSec = 5.20, durSec = 0.95, amp = 0.13),
            ToneNote(freq = 440.00, startSec = 6.00, durSec = 0.75, amp = 0.11),
            ToneNote(freq = 392.00, startSec = 6.65, durSec = 0.85, amp = 0.12),
            ToneNote(freq = 329.63, startSec = 7.45, durSec = 0.80, amp = 0.11),
            ToneNote(freq = 261.63, startSec = 8.20, durSec = 0.95, amp = 0.12),
            ToneNote(freq = 293.66, startSec = 9.05, durSec = 0.75, amp = 0.11),
            ToneNote(freq = 329.63, startSec = 9.75, durSec = 0.85, amp = 0.12),
            ToneNote(freq = 392.00, startSec = 10.50, durSec = 1.10, amp = 0.12)
        )
        renderMelody(notes, totalSec = 11.8)
    }

    @Synchronized
    fun updateAudioConfig(
        sfx: Boolean,
        bgm: Boolean,
        bgmOnlyWhenLive: Boolean,
        useBuiltInCopyrightFreeBgm: Boolean,
        liveActive: Boolean,
        builtInTracks: List<Mp3Track>,
        customTracks: List<Mp3Track>
    ) {
        val enabledBuiltIn = builtInTracks.filter { it.enabled }
        val enabledCustom = if (useBuiltInCopyrightFreeBgm) {
            emptyList()
        } else {
            customTracks.take(5).filter { it.enabled }
        }
        val enabledTracks = (enabledCustom + enabledBuiltIn).distinctBy { it.uri }
        val playlistChanged = enabledTracks.map { it.uri } != activePlaylist.map { it.uri }
        val currentPlayingUri = _currentMp3Uri.value

        sfxEnabled = sfx
        this.bgmEnabled = bgm
        this.bgmOnlyWhenLive = bgmOnlyWhenLive
        this.useCopyrightFreeBuiltIn = useBuiltInCopyrightFreeBgm
        if (this.liveSessionActive && !liveActive && bgmOnlyWhenLive) {
            manualPreviewActive = false
        }
        this.liveSessionActive = liveActive
        activePlaylist = enabledTracks

        if (currentPlayingUri != null) {
            val newIdx = activePlaylist.indexOfFirst { it.uri == currentPlayingUri }
            if (newIdx >= 0) {
                currentTrackIndex = newIdx
            } else {
                currentTrackIndex = 0
                stopMp3Player()
            }
        } else if (currentTrackIndex >= activePlaylist.size) {
            currentTrackIndex = 0
        }

        if (playlistChanged && activePlaylist.isEmpty()) {
            stopMp3Player()
        }
        syncBgmState()
    }

    @Synchronized
    fun playTrackByUri(uri: String, title: String? = null) {
        val idx = activePlaylist.indexOfFirst { it.uri == uri }
        if (idx >= 0) {
            currentTrackIndex = idx
            manualPreviewActive = true
            bgmEnabled = true
            stopMp3Player()
            syncBgmState()
        } else {
            // Allow previewing even if track was just enabled asynchronously
            val previewTrack = Mp3Track(uri = uri, title = title ?: "Music", enabled = true)
            activePlaylist = (listOf(previewTrack) + activePlaylist).distinctBy { it.uri }
            currentTrackIndex = 0
            manualPreviewActive = true
            bgmEnabled = true
            stopMp3Player()
            syncBgmState()
        }
    }

    @Synchronized
    fun stopPreviewOrPause() {
        manualPreviewActive = false
        stopMp3Player()
        stopSynthBgm()
        _currentMp3Uri.value = null
        _currentMp3Title.value = null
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

    fun playWavVoiceClip(wavBytes: ByteArray) {
        if (!inForeground || wavBytes.size <= 44) return
        scope.launch(Dispatchers.Default) {
            setDuckedForVoice(true)
            var track: AudioTrack? = null
            try {
                // Gemini generateContent returns WAV (RIFF 44-byte header, 24 kHz, 16-bit PCM mono)
                val isRiff = wavBytes.size > 44 &&
                    wavBytes[0] == 'R'.code.toByte() &&
                    wavBytes[1] == 'I'.code.toByte() &&
                    wavBytes[2] == 'F'.code.toByte() &&
                    wavBytes[3] == 'F'.code.toByte()
                val headerBytes = if (isRiff) 44 else 0
                val wavRate = if (isRiff && wavBytes.size >= 28) {
                    (wavBytes[24].toInt() and 0xFF) or
                        ((wavBytes[25].toInt() and 0xFF) shl 8) or
                        ((wavBytes[26].toInt() and 0xFF) shl 16) or
                        ((wavBytes[27].toInt() and 0xFF) shl 24)
                } else 24000
                val rate = wavRate.coerceIn(16000, 48000)
                val pcmSize = wavBytes.size - headerBytes
                if (pcmSize <= 0) return@launch

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcmSize)
                    .build()

                track.write(wavBytes, headerBytes, pcmSize)
                track.setVolume(1.0f)
                track.play()
                val durationMs = (pcmSize.toLong() * 1000L) / (rate * 2L) + 150L
                delay(durationMs)
                track.stop()
            } catch (_: Exception) {
            } finally {
                try {
                    track?.release()
                } catch (_: Exception) {
                }
                setDuckedForVoice(false)
            }
        }
    }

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
                track.setVolume(0.78f)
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
        val gateOpen = !bgmOnlyWhenLive || liveSessionActive || manualPreviewActive
        val shouldPlay = bgmEnabled && inForeground && gateOpen
        if (!shouldPlay) {
            stopMp3Player()
            stopSynthBgm()
            _currentMp3Uri.value = null
            _currentMp3Title.value = null
            return
        }

        if (activePlaylist.isNotEmpty()) {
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
        } else if (useCopyrightFreeBuiltIn) {
            stopMp3Player()
            _currentMp3Uri.value = null
            _currentMp3Title.value = null
            if (bgmJob?.isActive != true) {
                startSynthBgmLoop()
            } else {
                applyCurrentBgmVolume()
            }
        } else {
            stopMp3Player()
            stopSynthBgm()
            _currentMp3Uri.value = null
            _currentMp3Title.value = null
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

    private fun startMp3Track(index: Int, attemptsLeft: Int = activePlaylist.size) {
        if (activePlaylist.isEmpty() || attemptsLeft <= 0) {
            stopMp3Player()
            _currentMp3Uri.value = null
            _currentMp3Title.value = null
            val gateOpen = !bgmOnlyWhenLive || liveSessionActive || manualPreviewActive
            if (bgmEnabled && inForeground && gateOpen) {
                startSynthBgmLoop()
            }
            return
        }

        val safeIndex = index % activePlaylist.size
        currentTrackIndex = safeIndex
        val track = activePlaylist[safeIndex]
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
                        val gateOpen = !bgmOnlyWhenLive || liveSessionActive || manualPreviewActive
                        if (mediaPlayer !== player || !bgmEnabled || !inForeground || !gateOpen) {
                            return@setOnPreparedListener
                        }
                        val mpVol = if (duckedForVoice) 0.14f else 0.45f
                        player.setVolume(mpVol, mpVol)
                        player.start()
                        _currentMp3Uri.value = track.uri
                        _currentMp3Title.value = track.title
                    }
                }
                setOnCompletionListener { player ->
                    synchronized(this@TeaShopSoundEngine) {
                        if (mediaPlayer !== player) return@setOnCompletionListener
                        stopMp3Player()
                        val gateOpen = !bgmOnlyWhenLive || liveSessionActive || manualPreviewActive
                        if (bgmEnabled && inForeground && gateOpen && activePlaylist.isNotEmpty()) {
                            val next = (currentTrackIndex + 1) % activePlaylist.size
                            startMp3Track(next, activePlaylist.size)
                        }
                    }
                }
                setOnErrorListener { player, _, _ ->
                    synchronized(this@TeaShopSoundEngine) {
                        if (mediaPlayer !== player) return@setOnErrorListener true
                        stopMp3Player()
                        val gateOpen = !bgmOnlyWhenLive || liveSessionActive || manualPreviewActive
                        if (bgmEnabled && inForeground && gateOpen && activePlaylist.isNotEmpty()) {
                            val next = (currentTrackIndex + 1) % activePlaylist.size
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
            val next = (safeIndex + 1) % activePlaylist.size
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
                while (isActive && bgmEnabled && inForeground && activePlaylist.isEmpty()) {
                    val gateOpen = !bgmOnlyWhenLive || liveSessionActive || manualPreviewActive
                    if (!gateOpen) break
                    delay(400L)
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
        manualPreviewActive = false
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

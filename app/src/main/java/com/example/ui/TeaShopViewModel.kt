package com.example.ui

import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.AiHostUiState
import com.example.ai.TeaShopAiAssistant
import com.example.audio.TeaShopSoundEngine
import com.example.data.TeaShopPreferences
import com.example.model.BridgeConnectionState
import com.example.model.DishType
import com.example.model.FloatingReaction
import com.example.model.LiveEventType
import com.example.model.Mp3Track
import com.example.model.OrderTickerItem
import com.example.model.PatronStyle
import com.example.model.SeatedCustomer
import com.example.model.ShopSettings
import com.example.model.ShopTable
import com.example.model.TeaShopUiState
import com.example.model.WaiterOrder
import com.example.model.WaiterState
import com.example.network.IncomingLiveEvent
import com.example.network.TikTokLiveBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

class TeaShopViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = TeaShopPreferences(application)
    private val bridge = TikTokLiveBridge(viewModelScope)
    private val soundEngine = TeaShopSoundEngine(application, viewModelScope)
    private val aiAssistant = TeaShopAiAssistant(application)

    private data class BuiltInTrackDef(val resId: Int, val title: String)

    private val builtInTrackDefs = listOf(
        BuiltInTrackDef(R.raw.cafe_morning_brew, "Morning Espresso Lo-Fi (မနက်ခင်း ကော်ဖီဆိုင်)"),
        BuiltInTrackDef(R.raw.cafe_yangon_rain, "Yangon Rainy Tea Shop (ရန်ကုန် မိုးအေး လက်ဖက်ရည်)"),
        BuiltInTrackDef(R.raw.cafe_golden_bossa, "Golden Palata Bossa (ပလာတာ & ကော်ဖီ Bossa)"),
        BuiltInTrackDef(R.raw.cafe_evening_acoustic, "Evening Tea House Acoustic (ညနေခင်း ဂစ်တာ)"),
        BuiltInTrackDef(R.raw.cafe_midnight_chill, "Midnight Milk Tea Chill (ညဉ့်နက် Chillout)")
    )

    fun builtInCafeTracks(states: List<Boolean> = _uiState.value.settings.builtInTrackStates): List<Mp3Track> {
        val pkg = getApplication<Application>().packageName
        return builtInTrackDefs.mapIndexed { idx, def ->
            Mp3Track(
                uri = "android.resource://$pkg/${def.resId}",
                title = def.title,
                enabled = states.getOrElse(idx) { true }
            )
        }
    }

    private val _uiState = MutableStateFlow(
        TeaShopUiState(
            tables = createInitialTables(),
            localIpAddress = bridge.getDeviceLocalIp()
        )
    )
    val uiState: StateFlow<TeaShopUiState> = _uiState.asStateFlow()

    private val _aiUiState = MutableStateFlow<AiHostUiState>(AiHostUiState.Idle)
    val aiUiState: StateFlow<AiHostUiState> = _aiUiState.asStateFlow()

    private val waiterQueue = ArrayDeque<WaiterOrder>()
    private val burmeseSpeechQueue = Channel<String>(capacity = 4)
    private val manualLiveFlow = MutableStateFlow(false)

    private var waiterJob: Job? = null
    private var autoCrowdJob: Job? = null
    private var liveTimerJob: Job? = null
    private var joinBannerJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsSupportsBurmese = false
    private var wasConnected = false
    private var activeUtterances = 0
    private var lastJoinSpeechMs = 0L
    private var lastLikeMilestone = 0

    private val avatarPalette = listOf(
        Color(0xFFE57373),
        Color(0xFF64B5F6),
        Color(0xFF81C784),
        Color(0xFFFFB74D),
        Color(0xFFBA68C8),
        Color(0xFF4DB6AC),
        Color(0xFFF06292),
        Color(0xFFA1887F)
    )

    init {
        initTts()
        observeSettingsAndBridge()
        startSeatExpirationLoop()
        startWaiterLoop()
        startBurmeseSpeechWorker()
    }

    private fun initTts(preferGoogleEngine: Boolean = true) {
        val app = getApplication<Application>()
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@OnInitListener
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setSpeechRate(1.0f)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        activeUtterances++
                        soundEngine.setDuckedForVoice(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        activeUtterances = (activeUtterances - 1).coerceAtLeast(0)
                        if (activeUtterances == 0) soundEngine.setDuckedForVoice(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        activeUtterances = (activeUtterances - 1).coerceAtLeast(0)
                        if (activeUtterances == 0) soundEngine.setDuckedForVoice(false)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        activeUtterances = (activeUtterances - 1).coerceAtLeast(0)
                        if (activeUtterances == 0) soundEngine.setDuckedForVoice(false)
                    }
                })

                val burmeseVoice = try {
                    engine.voices?.firstOrNull {
                        (it.locale.language.equals("my", ignoreCase = true) ||
                            it.locale.displayLanguage.contains("burm", ignoreCase = true) ||
                            it.locale.displayLanguage.contains("myan", ignoreCase = true)) &&
                            !it.isNetworkConnectionRequired
                    } ?: engine.voices?.firstOrNull {
                        it.locale.language.equals("my", ignoreCase = true) ||
                            it.locale.displayLanguage.contains("burm", ignoreCase = true) ||
                            it.locale.displayLanguage.contains("myan", ignoreCase = true)
                    }
                } catch (_: Exception) {
                    null
                }

                if (burmeseVoice != null) {
                    engine.voice = burmeseVoice
                    ttsSupportsBurmese = true
                } else {
                    val localesToTry = listOf(
                        Locale.forLanguageTag("my-MM"),
                        Locale("my", "MM"),
                        Locale("my")
                    )
                    var matched = false
                    for (loc in localesToTry) {
                        val res = engine.setLanguage(loc)
                        if (res >= TextToSpeech.LANG_AVAILABLE) {
                            matched = true
                            break
                        }
                    }
                    ttsSupportsBurmese = matched
                }

                if (!ttsSupportsBurmese && preferGoogleEngine && engine.defaultEngine != "com.google.android.tts") {
                    // Check system default TTS engine (e.g., if user installed a Myanmar TTS app as default)
                    engine.shutdown()
                    initTts(preferGoogleEngine = false)
                    return@OnInitListener
                }

                ttsReady = true
                _uiState.update { it.copy(ttsBurmeseReady = ttsSupportsBurmese) }
            } else if (preferGoogleEngine) {
                tts?.shutdown()
                initTts(preferGoogleEngine = false)
            }
        }

        tts = if (preferGoogleEngine) {
            try {
                TextToSpeech(app, listener, "com.google.android.tts")
            } catch (_: Exception) {
                TextToSpeech(app, listener)
            }
        } else {
            TextToSpeech(app, listener)
        }
    }

    private fun startBurmeseSpeechWorker() {
        viewModelScope.launch {
            for (phrase in burmeseSpeechQueue) {
                if (!_uiState.value.settings.ttsEnabled) continue
                if (ttsReady && ttsSupportsBurmese) {
                    val queueMode = if (activeUtterances >= 2) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    tts?.speak(phrase, queueMode, null, UUID.randomUUID().toString())
                } else {
                    // Use Gemini Burmese Voice (gemini-3.8-flash-tts) automatically so voice is ALWAYS Burmese!
                    val wav = aiAssistant.synthesizeBurmeseSpeechWav(phrase)
                    if (wav != null) {
                        soundEngine.playWavVoiceClip(wav)
                    }
                }
            }
        }
    }

    private fun speakBurmese(phrase: String, immediateFlush: Boolean = false) {
        if (!_uiState.value.settings.ttsEnabled) return
        if (ttsReady && ttsSupportsBurmese) {
            val mode = if (immediateFlush || activeUtterances >= 2) {
                TextToSpeech.QUEUE_FLUSH
            } else {
                TextToSpeech.QUEUE_ADD
            }
            tts?.speak(phrase, mode, null, UUID.randomUUID().toString())
        } else {
            if (immediateFlush) {
                while (burmeseSpeechQueue.tryReceive().isSuccess) {
                    // drain older queued items
                }
            }
            burmeseSpeechQueue.trySend(phrase)
        }
    }

    private data class BridgeAndAudioSnapshot(
        val settings: ShopSettings,
        val connState: BridgeConnectionState,
        val logs: List<String>,
        val mp3Uri: String?,
        val mp3Title: String?,
        val manualLive: Boolean,
        val liveViewerCount: Int
    )

    private fun observeSettingsAndBridge() {
        viewModelScope.launch {
            combine(
                preferences.settingsFlow,
                bridge.connectionState,
                bridge.logs,
                combine(
                    soundEngine.currentMp3Uri,
                    soundEngine.currentMp3Title,
                    manualLiveFlow,
                    bridge.liveViewerCount
                ) { uri, title, live, viewerCount ->
                    listOf(uri, title, live, viewerCount)
                }
            ) { settings, connState, logs, extras ->
                BridgeAndAudioSnapshot(
                    settings = settings,
                    connState = connState,
                    logs = logs,
                    mp3Uri = extras[0] as String?,
                    mp3Title = extras[1] as String?,
                    manualLive = extras[2] as Boolean,
                    liveViewerCount = extras[3] as Int
                )
            }.collect { snap ->
                val settings = snap.settings
                val connState = snap.connState
                val isNowConnected = connState is BridgeConnectionState.Connected
                val liveActive = isNowConnected || snap.manualLive

                if (isNowConnected && !wasConnected) {
                    soundEngine.playConnectSuccess()
                }
                wasConnected = isNowConnected

                syncLiveTimer(liveActive)

                soundEngine.updateAudioConfig(
                    sfx = settings.sfxEnabled,
                    bgm = settings.bgmEnabled,
                    bgmOnlyWhenLive = settings.bgmOnlyWhenLive,
                    useBuiltInCopyrightFreeBgm = settings.useBuiltInCopyrightFreeBgm,
                    liveActive = liveActive,
                    builtInTracks = builtInCafeTracks(settings.builtInTrackStates),
                    customTracks = settings.mp3Playlist
                )

                if (settings.localServerEnabled) {
                    bridge.startLocalWebhookServer(settings.localServerPort)
                } else {
                    bridge.stopLocalWebhookServer()
                }

                _uiState.update { state ->
                    val seatedCount = state.tables.sumOf { tbl -> tbl.seats.count { it != null } }
                    val resolvedViewers = if (snap.liveViewerCount > 0) {
                        maxOf(snap.liveViewerCount, seatedCount)
                    } else {
                        maxOf(state.totalViewersCount, seatedCount)
                    }
                    state.copy(
                        settings = settings,
                        connectionState = connState,
                        bridgeLogs = snap.logs,
                        localIpAddress = bridge.getDeviceLocalIp(),
                        currentMp3Uri = snap.mp3Uri,
                        currentMp3Title = snap.mp3Title,
                        isLiveSessionActive = liveActive,
                        totalViewersCount = resolvedViewers
                    )
                }
            }
        }

        viewModelScope.launch {
            bridge.events.collect { event ->
                handleLiveEvent(event)
            }
        }
    }

    private fun syncLiveTimer(liveActive: Boolean) {
        if (liveActive) {
            if (liveTimerJob?.isActive != true) {
                liveTimerJob = viewModelScope.launch {
                    while (isActive) {
                        delay(1000L)
                        _uiState.update { it.copy(liveElapsedSec = it.liveElapsedSec + 1L) }
                    }
                }
            }
        } else {
            liveTimerJob?.cancel()
            liveTimerJob = null
            _uiState.update { it.copy(liveElapsedSec = 0L) }
        }
    }

    private fun startSeatExpirationLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(5_000L)
                val now = System.currentTimeMillis()
                val expiryMs = _uiState.value.settings.seatDurationSec.coerceAtLeast(20) * 1000L
                _uiState.update { state ->
                    val updatedTables = state.tables.map { table ->
                        table.copy(
                            seats = table.seats.map { customer ->
                                if (customer != null && now - customer.seatedAtMs > expiryMs) null else customer
                            }
                        )
                    }
                    val trimmedReactions = state.floatingReactions.filter { now - it.createdAtMs < 3200L }
                    state.copy(tables = updatedTables, floatingReactions = trimmedReactions)
                }
            }
        }
    }

    private fun startWaiterLoop() {
        waiterJob = viewModelScope.launch {
            while (isActive) {
                val nextOrder = synchronized(waiterQueue) {
                    if (waiterQueue.isNotEmpty()) waiterQueue.removeFirst() else null
                }
                if (nextOrder == null) {
                    val currentWaiter = _uiState.value.waiter
                    if (currentWaiter.carryingDish != null || currentWaiter.targetTableId != null) {
                        _uiState.update {
                            it.copy(
                                waiter = WaiterState(
                                    normX = 0.50f,
                                    normY = 0.41f,
                                    carryingDish = null,
                                    targetTableId = null,
                                    statusBubble = null
                                )
                            )
                        }
                    }
                    delay(250L)
                    continue
                }

                val targetTable = _uiState.value.tables.find { it.id == nextOrder.tableId }
                if (targetTable != null) {
                    // Pick up dish from counter
                    _uiState.update {
                        it.copy(
                            waiter = WaiterState(
                                normX = 0.50f,
                                normY = 0.41f,
                                carryingDish = nextOrder.dish,
                                targetTableId = targetTable.id,
                                statusBubble = "${nextOrder.dish.burmeseName} လာပြီ!"
                            )
                        )
                    }
                    delay(360L)

                    // Walk down central aisle & deliver to customer's table
                    _uiState.update {
                        it.copy(
                            waiter = WaiterState(
                                normX = if (targetTable.normX < 0.5f) 0.42f else 0.58f,
                                normY = (targetTable.normY - 0.03f).coerceIn(0.41f, 0.87f),
                                carryingDish = nextOrder.dish,
                                targetTableId = targetTable.id,
                                statusBubble = "${nextOrder.viewerName} အတွက်!"
                            )
                        )
                    }
                    delay(900L)

                    // Deliver dish on table + Play tray chime & Burmese waiter delivery voice!
                    _uiState.update { state ->
                        val newTables = state.tables.map { tbl ->
                            if (tbl.id == nextOrder.tableId) {
                                val newSeats = tbl.seats.toMutableList()
                                val existing = newSeats.getOrNull(nextOrder.seatIndex)
                                if (existing != null) {
                                    newSeats[nextOrder.seatIndex] = existing.copy(
                                        orderDelivered = true,
                                        speechText = nextOrder.dish.burmeseName
                                    )
                                }
                                tbl.copy(seats = newSeats)
                            } else tbl
                        }
                        state.copy(
                            tables = newTables,
                            sessionOrdersServed = state.sessionOrdersServed + 1,
                            waiter = state.waiter.copy(
                                carryingDish = null,
                                statusBubble = "ရပါပြီ ခင်ဗျာ!"
                            )
                        )
                    }
                    soundEngine.playWaiterServe()
                    speakBurmese("${nextOrder.viewerName} အတွက် ${nextOrder.dish.burmeseName} ရပါပြီ ခင်ဗျာ")
                    preferences.incrementAllTimeOrders()
                    delay(480L)
                }
            }
        }
    }

    fun handleLiveEvent(event: IncomingLiveEvent) {
        val cleanName = event.viewerName.trim().ifEmpty { "Guest" }.take(18)
        when (event.type) {
            LiveEventType.JOIN -> {
                soundEngine.playFollowChime()
                triggerJoinWelcome("$cleanName joined • မင်္ဂလာပါ ကြိုဆိုပါတယ်!")
                seatJoiningViewer(cleanName)
                val now = System.currentTimeMillis()
                if (now - lastJoinSpeechMs > 3200L) {
                    lastJoinSpeechMs = now
                    speakBurmese("$cleanName မင်္ဂလာပါ၊ လက်ဖက်ရည်ဆိုင်မှ ကြိုဆိုပါတယ်")
                }
            }

            LiveEventType.LIKE -> {
                soundEngine.playLikePop()
                var crossedMilestone: Int? = null
                _uiState.update { state ->
                    val newLikes = state.currentLikes + event.count
                    val milestone = (newLikes / 500) * 500
                    if (milestone >= 500 && milestone > lastLikeMilestone) {
                        lastLikeMilestone = milestone
                        crossedMilestone = milestone
                    }
                    val newReactions = (0 until minOf(event.count, 5)).map {
                        FloatingReaction(
                            id = UUID.randomUUID().toString(),
                            emoji = if (Random.nextBoolean()) "❤️" else "🌹",
                            label = if (it == 0) "+${event.count}" else null,
                            normX = Random.nextFloat() * 0.7f + 0.15f,
                            isVip = false
                        )
                    }
                    state.copy(
                        currentLikes = newLikes,
                        floatingReactions = (state.floatingReactions + newReactions).takeLast(18)
                    )
                }
                crossedMilestone?.let { milestone ->
                    soundEngine.playVipFanfare()
                    triggerVipBanner("🔥 Like $milestone ပြည့်ပါပြီ! Tap Tap Like & Share ပေးပါဦး!")
                    speakBurmese("Like $milestone ပြည့်ပါပြီ! Screen ကို နှစ်ချက်ပုတ်ပြီး Like နဲ့ Share လေး ပေးကြပါဦး ခင်ဗျာ")
                }
            }

            LiveEventType.FOLLOW -> {
                soundEngine.playFollowChime()
                seatOrUpdateCustomer(
                    viewerName = cleanName,
                    dish = DishType.TEA,
                    isVip = false,
                    isFollow = true,
                    speech = "Follow ပါတယ်!",
                    actionText = "Follow ဝင်ထိုင်",
                    queueWaiter = true
                )
                speakBurmese("$cleanName Follow လုပ်ပေးလို့ ကျေးဇူးတင်ပါတယ်")
            }

            LiveEventType.GIFT -> {
                soundEngine.playVipFanfare()
                seatOrUpdateCustomer(
                    viewerName = cleanName,
                    dish = DishType.VIP_CAKE,
                    isVip = true,
                    isFollow = false,
                    speech = "VIP 🍰",
                    actionText = "🎁 ${event.giftName.ifEmpty { "Gift" }} • VIP စားပွဲ",
                    queueWaiter = true
                )
                triggerVipBanner("$cleanName မှ ${event.giftName.ifEmpty { "Gift" }} ပို့ပြီး VIP စားပွဲ ဝင်ထိုင်ပါပြီ!")
                speakBurmese("$cleanName ရွှေရောင် VIP စားပွဲ ကြိုဆိုပါတယ်")
            }

            LiveEventType.COMMENT -> {
                soundEngine.playOrderBell()
                val matchedDish = DishType.matchFromComment(event.comment)
                seatOrUpdateCustomer(
                    viewerName = cleanName,
                    dish = matchedDish,
                    isVip = false,
                    isFollow = false,
                    speech = matchedDish.burmeseName,
                    actionText = matchedDish.burmeseName,
                    queueWaiter = true
                )
                speakBurmese("$cleanName က ${matchedDish.burmeseName} မှာပါတယ်")
            }
        }
    }

    private fun seatJoiningViewer(viewerName: String) {
        val viewerKey = viewerName.lowercase()
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val mutableTables = state.tables.map { it.copy(seats = it.seats.toMutableList()) }
            var existingLoc: Pair<Int, Int>? = null
            for (tIdx in mutableTables.indices) {
                val sIdx = mutableTables[tIdx].seats.indexOfFirst { it?.viewerId == viewerKey }
                if (sIdx >= 0) {
                    existingLoc = tIdx to sIdx
                    break
                }
            }

            var assignedTableId = 1
            if (existingLoc != null) {
                val (tIdx, sIdx) = existingLoc
                val current = mutableTables[tIdx].seats[sIdx]!!
                (mutableTables[tIdx].seats as MutableList)[sIdx] = current.copy(
                    speechText = "မင်္ဂလာပါ!",
                    seatedAtMs = now
                )
                assignedTableId = mutableTables[tIdx].id
            } else {
                val slot = findSeatSlot(mutableTables, preferVip = false)
                if (slot != null) {
                    val (tIdx, sIdx) = slot
                    val avatarColor = avatarPalette[(viewerKey.hashCode().ushr(1)) % avatarPalette.size]
                    val patronStyle = PatronStyle.entries[(viewerKey.hashCode().ushr(2)) % PatronStyle.entries.size]
                    val guest = SeatedCustomer(
                        viewerId = viewerKey,
                        viewerName = viewerName,
                        dish = DishType.TEA,
                        isVip = false,
                        isFollow = false,
                        orderDelivered = true,
                        avatarColor = avatarColor,
                        patronStyle = patronStyle,
                        speechText = "မင်္ဂလာပါ!",
                        seatedAtMs = now
                    )
                    (mutableTables[tIdx].seats as MutableList)[sIdx] = guest
                    assignedTableId = mutableTables[tIdx].id
                }
            }

            val newTicker = OrderTickerItem(
                id = UUID.randomUUID().toString(),
                viewerName = viewerName,
                actionText = "👋 စားပွဲ $assignedTableId မှာ တန်းဝင်ထိုင်ပါပြီ",
                dish = null,
                isVip = false
            )
            val joinReaction = FloatingReaction(
                id = UUID.randomUUID().toString(),
                emoji = "👋",
                label = viewerName,
                normX = (mutableTables.find { it.id == assignedTableId }?.normX ?: 0.5f),
                isVip = false
            )
            val seatedCount = mutableTables.sumOf { tbl -> tbl.seats.count { it != null } }

            state.copy(
                tables = mutableTables,
                tickerItems = (listOf(newTicker) + state.tickerItems).take(6),
                floatingReactions = (state.floatingReactions + joinReaction).takeLast(18),
                totalViewersCount = maxOf(state.totalViewersCount + 1, seatedCount)
            )
        }
    }

    private fun seatOrUpdateCustomer(
        viewerName: String,
        dish: DishType,
        isVip: Boolean,
        isFollow: Boolean,
        speech: String,
        actionText: String,
        queueWaiter: Boolean
    ) {
        val viewerKey = viewerName.lowercase()
        val now = System.currentTimeMillis()
        var assignedTableId = 1
        var assignedSeatIndex = 0

        _uiState.update { state ->
            val mutableTables = state.tables.map { it.copy(seats = it.seats.toMutableList()) }

            var existingLoc: Pair<Int, Int>? = null
            for (tIdx in mutableTables.indices) {
                val sIdx = mutableTables[tIdx].seats.indexOfFirst {
                    it?.viewerId == viewerKey
                }
                if (sIdx >= 0) {
                    existingLoc = tIdx to sIdx
                    break
                }
            }

            val avatarColor = avatarPalette[(viewerKey.hashCode().ushr(1)) % avatarPalette.size]
            val patronStyle = PatronStyle.entries[(viewerKey.hashCode().ushr(2)) % PatronStyle.entries.size]

            if (existingLoc != null) {
                val (tIdx, sIdx) = existingLoc
                val currentCustomer = mutableTables[tIdx].seats[sIdx]!!

                if (isVip && !mutableTables[tIdx].isVipTable) {
                    val vipTarget = findSeatSlot(mutableTables, preferVip = true)
                    if (vipTarget != null) {
                        (mutableTables[tIdx].seats as MutableList)[sIdx] = null
                        val (vtIdx, vsIdx) = vipTarget
                        val upgraded = currentCustomer.copy(
                            dish = dish,
                            isVip = true,
                            orderDelivered = false,
                            speechText = speech,
                            seatedAtMs = now
                        )
                        (mutableTables[vtIdx].seats as MutableList)[vsIdx] = upgraded
                        assignedTableId = mutableTables[vtIdx].id
                        assignedSeatIndex = vsIdx
                    } else {
                        (mutableTables[tIdx].seats as MutableList)[sIdx] = currentCustomer.copy(
                            dish = dish,
                            isVip = true,
                            orderDelivered = false,
                            speechText = speech,
                            seatedAtMs = now
                        )
                        assignedTableId = mutableTables[tIdx].id
                        assignedSeatIndex = sIdx
                    }
                } else {
                    (mutableTables[tIdx].seats as MutableList)[sIdx] = currentCustomer.copy(
                        dish = dish,
                        isVip = currentCustomer.isVip || isVip,
                        isFollow = currentCustomer.isFollow || isFollow,
                        orderDelivered = false,
                        speechText = speech,
                        seatedAtMs = now
                    )
                    assignedTableId = mutableTables[tIdx].id
                    assignedSeatIndex = sIdx
                }
            } else {
                val slot = findSeatSlot(mutableTables, preferVip = isVip)
                if (slot != null) {
                    val (tIdx, sIdx) = slot
                    val customer = SeatedCustomer(
                        viewerId = viewerKey,
                        viewerName = viewerName,
                        dish = dish,
                        isVip = isVip,
                        isFollow = isFollow,
                        orderDelivered = false,
                        avatarColor = avatarColor,
                        patronStyle = patronStyle,
                        speechText = speech,
                        seatedAtMs = now
                    )
                    (mutableTables[tIdx].seats as MutableList)[sIdx] = customer
                    assignedTableId = mutableTables[tIdx].id
                    assignedSeatIndex = sIdx
                }
            }

            val newTicker = OrderTickerItem(
                id = UUID.randomUUID().toString(),
                viewerName = viewerName,
                actionText = actionText,
                dish = dish,
                isVip = isVip
            )
            val newReaction = FloatingReaction(
                id = UUID.randomUUID().toString(),
                emoji = if (isVip) "👑" else dish.emoji,
                label = viewerName,
                normX = (mutableTables.find { it.id == assignedTableId }?.normX ?: 0.5f),
                isVip = isVip
            )

            val seatedCount = mutableTables.sumOf { tbl -> tbl.seats.count { it != null } }

            state.copy(
                tables = mutableTables,
                tickerItems = (listOf(newTicker) + state.tickerItems).take(6),
                floatingReactions = (state.floatingReactions + newReaction).takeLast(18),
                totalViewersCount = maxOf(state.totalViewersCount, seatedCount + 5)
            )
        }

        if (queueWaiter) {
            synchronized(waiterQueue) {
                waiterQueue.addLast(
                    WaiterOrder(
                        id = UUID.randomUUID().toString(),
                        tableId = assignedTableId,
                        seatIndex = assignedSeatIndex,
                        viewerName = viewerName,
                        dish = dish,
                        isVip = isVip
                    )
                )
            }
        }
    }


    private fun findSeatSlot(tables: List<ShopTable>, preferVip: Boolean): Pair<Int, Int>? {
        val primaryIndices = if (preferVip) {
            tables.indices.filter { tables[it].isVipTable } + tables.indices.filter { !tables[it].isVipTable }
        } else {
            tables.indices.filter { !tables[it].isVipTable } + tables.indices.filter { tables[it].isVipTable }
        }

        for (tIdx in primaryIndices) {
            val emptySeat = tables[tIdx].seats.indexOfFirst { it == null }
            if (emptySeat >= 0) return tIdx to emptySeat
        }

        var oldestPair: Pair<Int, Int>? = null
        var oldestTime = Long.MAX_VALUE
        for (tIdx in primaryIndices) {
            tables[tIdx].seats.forEachIndexed { sIdx, customer ->
                if (customer != null && customer.seatedAtMs < oldestTime) {
                    if (preferVip || !tables[tIdx].isVipTable) {
                        oldestTime = customer.seatedAtMs
                        oldestPair = tIdx to sIdx
                    }
                }
            }
        }
        return oldestPair ?: (0 to 0)
    }

    private fun triggerJoinWelcome(message: String) {
        _uiState.update { it.copy(recentJoinWelcome = message) }
        joinBannerJob?.cancel()
        joinBannerJob = viewModelScope.launch {
            delay(3600L)
            _uiState.update { state ->
                if (state.recentJoinWelcome == message) state.copy(recentJoinWelcome = null) else state
            }
        }
    }

    private fun triggerVipBanner(message: String) {
        _uiState.update { it.copy(vipAnnouncement = message) }
        viewModelScope.launch {
            delay(3200L)
            _uiState.update { state ->
                if (state.vipAnnouncement == message) state.copy(vipAnnouncement = null) else state
            }
        }
    }

    fun toggleBroadcastMode() {
        _uiState.update { it.copy(broadcastMode = !it.broadcastMode) }
    }

    fun toggleLiveSession() {
        val next = !manualLiveFlow.value
        manualLiveFlow.value = next
        if (next) {
            soundEngine.playConnectSuccess()
        }
    }

    fun setCameraEnabled(enabled: Boolean) {
        _uiState.update { it.copy(cameraEnabled = enabled) }
    }

    fun toggleCameraLens() {
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun toggleAutoCrowd() {
        val next = !_uiState.value.autoCrowdEnabled
        _uiState.update { it.copy(autoCrowdEnabled = next) }
        autoCrowdJob?.cancel()
        if (next) {
            val sampleViewers = listOf(
                "Kyaw Zin", "Su Myat", "Hlaing Min", "Myo Naing", "Thandar",
                "Min Khant", "Aye Chan", "Zin Mar", "Ko Ko", "May Thu", "Win Naing"
            )
            val sampleComments = listOf(
                "လက်ဖက်ရည်", "ပလာတာ", "ကော်ဖီ တစ်ခွက်", "မုန့်ဟင်းခါး",
                "အကြော်", "ခေါက်ဆွဲ", "ထမင်း", "ကြက်ကင်"
            )
            autoCrowdJob = viewModelScope.launch {
                while (isActive) {
                    val roll = Random.nextInt(100)
                    val user = sampleViewers.random()
                    when {
                        roll < 22 -> handleLiveEvent(IncomingLiveEvent(LiveEventType.JOIN, user))
                        roll < 72 -> handleLiveEvent(
                            IncomingLiveEvent(LiveEventType.COMMENT, user, sampleComments.random())
                        )
                        roll < 84 -> handleLiveEvent(IncomingLiveEvent(LiveEventType.FOLLOW, user))
                        roll < 93 -> handleLiveEvent(
                            IncomingLiveEvent(LiveEventType.LIKE, user, count = Random.nextInt(5, 25))
                        )
                        else -> handleLiveEvent(
                            IncomingLiveEvent(LiveEventType.GIFT, user, giftName = "Rose Crown")
                        )
                    }
                    delay(2400L)
                }
            }
        }
    }

    fun submitManualOrder(input: String, defaultDish: DishType? = null) {
        val trimmed = input.trim()
        if (trimmed.isEmpty() && defaultDish == null) return
        if (trimmed.contains(":")) {
            val name = trimmed.substringBefore(":").trim().ifEmpty { "Guest" }
            val comment = trimmed.substringAfter(":").trim()
            handleLiveEvent(IncomingLiveEvent(LiveEventType.COMMENT, name, comment))
        } else if (defaultDish != null) {
            val name = trimmed.ifEmpty { "Viewer ${(10..99).random()}" }
            handleLiveEvent(IncomingLiveEvent(LiveEventType.COMMENT, name, defaultDish.burmeseName))
        } else {
            val matched = DishType.matchFromComment(trimmed)
            val isDishOnly = DishType.entries.any { d ->
                d.keywords.any { kw -> trimmed.equals(kw, ignoreCase = true) }
            }
            if (isDishOnly) {
                handleLiveEvent(
                    IncomingLiveEvent(LiveEventType.COMMENT, "Guest ${(10..99).random()}", matched.burmeseName)
                )
            } else {
                handleLiveEvent(
                    IncomingLiveEvent(LiveEventType.COMMENT, trimmed, (defaultDish ?: DishType.TEA).burmeseName)
                )
            }
        }
    }

    fun triggerQuickJoin() {
        val names = listOf("Myo Naing", "Nandar", "Ko Htet", "Ei Phyu", "Kyaw Swar")
        handleLiveEvent(IncomingLiveEvent(LiveEventType.JOIN, names.random()))
    }

    fun triggerQuickFollow() {
        val names = listOf("Nyi Nyi", "Hnin Wai", "Phyo Thu", "Shwe Yi", "Zaw Lin")
        handleLiveEvent(IncomingLiveEvent(LiveEventType.FOLLOW, names.random()))
    }

    fun triggerQuickGift() {
        val names = listOf("Ko Htet", "May Lay", "Thura", "Yoon Mi", "Aung Myo")
        val gifts = listOf("TikTok Rose", "Doughnut", "Golden Crown", "Heart Me")
        handleLiveEvent(IncomingLiveEvent(LiveEventType.GIFT, names.random(), giftName = gifts.random()))
    }

    fun triggerQuickLikeBurst() {
        handleLiveEvent(IncomingLiveEvent(LiveEventType.LIKE, "Live Fans", count = 25))
    }

    fun clearAllTables() {
        synchronized(waiterQueue) { waiterQueue.clear() }
        _uiState.update {
            it.copy(
                tables = createInitialTables(),
                tickerItems = emptyList(),
                vipAnnouncement = null,
                recentJoinWelcome = null
            )
        }
    }

    fun connectDirectTikTok(handleOrUrl: String) {
        val trimmed = handleOrUrl.trim()
        viewModelScope.launch {
            preferences.updateSettings {
                it.copy(tiktokHandle = trimmed)
            }
        }
        bridge.connectDirectTikTok(trimmed)
    }

    fun connectWebSocket(url: String, handle: String) {
        viewModelScope.launch {
            preferences.updateSettings {
                it.copy(webSocketUrl = url.trim(), tiktokHandle = handle.trim())
            }
        }
        bridge.connectWebSocket(url, handle)
    }

    fun disconnectWebSocket() {
        manualLiveFlow.value = false
        bridge.disconnectWebSocket()
    }

    fun sendBridgeSelfTest() {
        bridge.sendSelfTestWebhook(_uiState.value.settings.localServerPort)
    }

    fun toggleSoundQuick() {
        val current = _uiState.value.settings
        val anyAudioOn = current.sfxEnabled || current.bgmEnabled
        val next = !anyAudioOn
        if (next) {
            soundEngine.playOrderBell()
        }
        viewModelScope.launch {
            preferences.updateSettings {
                it.copy(sfxEnabled = next, bgmEnabled = next)
            }
        }
    }

    fun addMp3Tracks(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        val added = uris.map { uri ->
            try {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val name = resolveDisplayName(uri)
            Mp3Track(uri = uri.toString(), title = name, enabled = true)
        }
        viewModelScope.launch {
            preferences.updateSettings { current ->
                val merged = (current.mp3Playlist + added)
                    .distinctBy { it.uri }
                    .take(5)
                current.copy(
                    mp3Playlist = merged,
                    bgmEnabled = true
                )
            }
        }
        soundEngine.playConnectSuccess()
    }

    fun toggleMp3TrackEnabled(index: Int, enabled: Boolean) {
        viewModelScope.launch {
            preferences.updateSettings { current ->
                val updated = current.mp3Playlist.mapIndexed { idx, track ->
                    if (idx == index) track.copy(enabled = enabled) else track
                }
                current.copy(mp3Playlist = updated)
            }
        }
    }

    fun removeMp3Track(index: Int) {
        viewModelScope.launch {
            preferences.updateSettings { current ->
                val updated = current.mp3Playlist.filterIndexed { idx, _ -> idx != index }
                current.copy(mp3Playlist = updated)
            }
        }
    }

    fun playMp3Track(index: Int) {
        val list = _uiState.value.settings.mp3Playlist
        val target = list.getOrNull(index) ?: return
        viewModelScope.launch {
            preferences.updateSettings { current ->
                val updated = current.mp3Playlist.mapIndexed { idx, track ->
                    if (idx == index) track.copy(enabled = true) else track
                }
                current.copy(mp3Playlist = updated, bgmEnabled = true)
            }
        }
        soundEngine.playTrackByUri(target.uri, target.title)
    }

    fun toggleBuiltInTrackEnabled(index: Int, enabled: Boolean) {
        viewModelScope.launch {
            preferences.updateSettings { current ->
                val updatedStates = (0 until 5).map { idx ->
                    if (idx == index) enabled else current.builtInTrackStates.getOrElse(idx) { true }
                }
                current.copy(builtInTrackStates = updatedStates)
            }
        }
    }

    fun playBuiltInTrack(index: Int) {
        val track = builtInCafeTracks().getOrNull(index) ?: return
        viewModelScope.launch {
            preferences.updateSettings { current ->
                val updatedStates = (0 until 5).map { idx ->
                    if (idx == index) true else current.builtInTrackStates.getOrElse(idx) { true }
                }
                current.copy(builtInTrackStates = updatedStates, bgmEnabled = true)
            }
        }
        soundEngine.playTrackByUri(track.uri, track.title)
    }

    fun stopMp3Preview() {
        soundEngine.stopPreviewOrPause()
    }

    fun setBgmOnlyWhenLive(onlyWhenLive: Boolean) {
        viewModelScope.launch {
            preferences.updateSettings { it.copy(bgmOnlyWhenLive = onlyWhenLive) }
        }
    }

    fun setUseBuiltInCopyrightFreeBgm(enabled: Boolean) {
        viewModelScope.launch {
            preferences.updateSettings {
                it.copy(
                    useBuiltInCopyrightFreeBgm = enabled,
                    bgmEnabled = if (enabled) true else it.bgmEnabled
                )
            }
        }
    }

    fun triggerEngagementShoutout() {
        soundEngine.playOrderBell()
        val seated = _uiState.value.tables.sumOf { tbl -> tbl.seats.count { it != null } }
        val calls = listOf(
            "ဝင်လာတဲ့ မိတ်ဆွေအားလုံး စားပွဲမှာ တန်းဝင်ထိုင်ပြီး ကြိုက်တဲ့ မုန့်ကို Comment မှာ ရေးမှာနိုင်ပါတယ်! Screen နှစ်ချက်ပုတ် Like နဲ့ Share လေး ပေးကြပါဦး ခင်ဗျာ",
            "လက်ရှိ စားပွဲ $seated ခုံ စည်ကားနေပါပြီ! Comment မှာ လက်ဖက်ရည်၊ ပလာတာ၊ မုန့်ဟင်းခါး ရေးမှာပြီး Share လေး လုပ်ပေးကြပါဦး ခင်ဗျာ",
            "Gift ပို့ပေးရင် ရွှေရောင် VIP စားပွဲနဲ့ ကိတ်မုန့် ရရှိပါမယ်! Follow နဲ့ Tap Tap Like လေး ပေးကြပါဦး ခင်ဗျာ"
        )
        triggerJoinWelcome("📣 Like & Share ပေးပြီး Comment မှာ မှာစားပါ!")
        speakBurmese(calls.random(), immediateFlush = true)
    }

    fun testBurmeseVoice() {
        soundEngine.playOrderBell()
        val phrase = "မင်္ဂလာပါ၊ လက်ဖက်ရည်ဆိုင်မှ ကြိုဆိုပါတယ် ခင်ဗျာ"
        if (ttsReady && ttsSupportsBurmese) {
            tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
            triggerJoinWelcome("🗣️ မြန်မာအသံ စမ်းသပ်နေပါသည်")
        } else {
            viewModelScope.launch {
                triggerJoinWelcome("🗣️ မြန်မာ AI အသံ စမ်းသပ်နေပါသည်...")
                val wav = aiAssistant.synthesizeBurmeseSpeechWav(phrase)
                if (wav != null) {
                    soundEngine.playWavVoiceClip(wav)
                } else {
                    triggerJoinWelcome("⚠️ မြန်မာ TTS (my-MM) ထည့်ပါ (သို့) AI Studio APK သုံးပါ")
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val raw = cursor.getString(idx)
                        if (!raw.isNullOrBlank()) return raw.substringBeforeLast(".")
                    }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast("/")?.substringBeforeLast(".") ?: "Song"
    }

    fun setAppForeground(foreground: Boolean) {
        soundEngine.setAppForeground(foreground)
        if (foreground && !ttsSupportsBurmese) {
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Exception) {
            }
            ttsReady = false
            initTts(preferGoogleEngine = true)
        }
    }

    fun saveSettings(
        shopName: String,
        tiktokHandle: String,
        likeGoalTarget: Int,
        seatDurationSec: Int,
        sfxEnabled: Boolean,
        bgmEnabled: Boolean,
        bgmOnlyWhenLive: Boolean,
        ttsEnabled: Boolean,
        localServerEnabled: Boolean
    ) {
        viewModelScope.launch {
            preferences.updateSettings { current ->
                current.copy(
                    shopName = shopName.trim().ifEmpty { "M&T လက်ဖက်ရည်ဆိုင်" },
                    tiktokHandle = tiktokHandle.trim(),
                    likeGoalTarget = likeGoalTarget.coerceIn(100, 100000),
                    seatDurationSec = seatDurationSec.coerceIn(20, 600),
                    sfxEnabled = sfxEnabled,
                    bgmEnabled = bgmEnabled,
                    bgmOnlyWhenLive = bgmOnlyWhenLive,
                    ttsEnabled = ttsEnabled,
                    localServerEnabled = localServerEnabled
                )
            }
        }
    }

    fun askAiCoHost(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        val state = _uiState.value
        val seated = state.tables.sumOf { tbl -> tbl.seats.count { it != null } }
        viewModelScope.launch {
            aiAssistant.streamHostReply(
                prompt = trimmed,
                shopName = state.settings.shopName,
                seatedCount = seated,
                likesCount = state.currentLikes
            ).collect { aiState ->
                _aiUiState.value = aiState
            }
        }
    }

    fun serveWithAiOrder(viewerName: String, commentText: String) {
        val cleanName = viewerName.trim().ifEmpty { "Guest" }
        val cleanComment = commentText.trim()
        if (cleanComment.isEmpty()) return

        viewModelScope.launch {
            _aiUiState.value = AiHostUiState.Loading
            try {
                val result = aiAssistant.interpretViewerOrder(cleanName, cleanComment)
                seatOrUpdateCustomer(
                    viewerName = cleanName,
                    dish = result.dish,
                    isVip = false,
                    isFollow = false,
                    speech = result.dish.burmeseName,
                    actionText = "${result.dish.burmeseName} (AI)",
                    queueWaiter = true
                )
                speakBurmese("$cleanName က ${result.dish.burmeseName} မှာပါတယ်")
                _aiUiState.value = AiHostUiState.Success(
                    text = result.hostShoutout,
                    matchedDish = result.dish
                )
            } catch (e: TimeoutCancellationException) {
                Log.e("TeaShopViewModel", "AI smart order timed out", e)
                _aiUiState.value = AiHostUiState.Error("Gemini timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("TeaShopViewModel", "AI smart order failed", e)
                _aiUiState.value = AiHostUiState.Error(e.localizedMessage ?: "AI request failed.")
            }
        }
    }

    fun resetAiState() {
        _aiUiState.value = AiHostUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        autoCrowdJob?.cancel()
        waiterJob?.cancel()
        liveTimerJob?.cancel()
        joinBannerJob?.cancel()
        burmeseSpeechQueue.close()
        soundEngine.release()
        bridge.shutdown()
        tts?.stop()
        tts?.shutdown()
    }

    companion object {
        // 8 tables (2 columns x 4 rows, 2 seats per table = 16 seats), matching the exact screenshot layout!
        private fun createInitialTables(): List<ShopTable> = listOf(
            ShopTable(id = 1, isVipTable = false, normX = 0.25f, normY = 0.50f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 2, isVipTable = false, normX = 0.75f, normY = 0.49f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 3, isVipTable = false, normX = 0.24f, normY = 0.62f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 4, isVipTable = true, normX = 0.75f, normY = 0.61f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 5, isVipTable = false, normX = 0.25f, normY = 0.74f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 6, isVipTable = true, normX = 0.74f, normY = 0.73f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 7, isVipTable = false, normX = 0.26f, normY = 0.86f, maxSeats = 2, seats = List(2) { null }),
            ShopTable(id = 8, isVipTable = false, normX = 0.74f, normY = 0.85f, maxSeats = 2, seats = List(2) { null })
        )
    }
}

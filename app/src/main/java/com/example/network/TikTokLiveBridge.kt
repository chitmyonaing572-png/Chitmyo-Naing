package com.example.network

import com.example.model.BridgeConnectionState
import com.example.model.LiveEventType
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class BridgePayloadDto(
    val type: String? = null,
    val event: String? = null,
    val nickname: String? = null,
    val uniqueId: String? = null,
    val user: String? = null,
    val viewerName: String? = null,
    val comment: String? = null,
    val text: String? = null,
    val message: String? = null,
    val giftName: String? = null,
    val repeatCount: Int? = null,
    val likeCount: Int? = null,
    val count: Int? = null,
    val data: BridgePayloadDto? = null
)

data class IncomingLiveEvent(
    val type: LiveEventType,
    val viewerName: String,
    val comment: String = "",
    val giftName: String = "",
    val count: Int = 1
)

/**
 * Connects the Tea Shop stage to real TikTok Live streams via:
 * 1) Direct TikTok @username Live Room connector (room lookup + webcast im/fetch protobuf + room/info stats)
 * 2) Outbound WebSocket client (TikTok-Live-Connector / TikFinity / EulerStream / custom Node/Python relays)
 * 3) Built-in local HTTP Webhook Server on port 8765 so Termux/PC scripts can POST JSON events directly.
 */
class TikTokLiveBridge(
    private val scope: CoroutineScope
) {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val payloadAdapter = moshi.adapter(BridgePayloadDto::class.java)

    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()
    private val memoryCookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val hostKey = url.host.substringAfter("www.").substringAfter("webcast.")
            val list = cookieStore.getOrPut(hostKey) { mutableListOf() }
            synchronized(list) {
                for (cookie in cookies) {
                    list.removeAll { it.name == cookie.name }
                    list.add(cookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val hostKey = url.host.substringAfter("www.").substringAfter("webcast.")
            val list = cookieStore[hostKey] ?: return emptyList()
            return synchronized(list) { list.toList() }
        }
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(memoryCookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val httpClient = OkHttpClient.Builder()
        .cookieJar(memoryCookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private var webSocket: WebSocket? = null
    private var directLiveJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    private val _events = MutableSharedFlow<IncomingLiveEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<IncomingLiveEvent> = _events.asSharedFlow()

    private val _connectionState = MutableStateFlow<BridgeConnectionState>(BridgeConnectionState.Disconnected)
    val connectionState: StateFlow<BridgeConnectionState> = _connectionState.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _liveViewerCount = MutableStateFlow(0)
    val liveViewerCount: StateFlow<Int> = _liveViewerCount.asStateFlow()

    fun connectDirectTikTok(handleOrUrl: String) {
        disconnectAllStreams()
        val handle = TikTokProtobufDecoder.extractTikTokHandle(handleOrUrl)
        if (handle.isEmpty()) {
            _connectionState.value = BridgeConnectionState.Error("TikTok @Username ထည့်ပေးပါ")
            appendLog("Empty TikTok username")
            return
        }

        _connectionState.value = BridgeConnectionState.Connecting("@$handle")
        appendLog("Looking up TikTok Live for @$handle ...")

        directLiveJob = scope.launch(Dispatchers.IO) {
            try {
                val room = resolveLiveRoom(handle)
                if (room == null) {
                    _connectionState.value = BridgeConnectionState.Error(
                        "@$handle Live ရှာမတွေ့ပါ (Live ဖွင့်ထားခြင်း ရှိ/မရှိ စစ်ပါ)"
                    )
                    appendLog("Could not find roomId for @$handle")
                    return@launch
                }

                if (room.status == 4) {
                    _connectionState.value = BridgeConnectionState.Error(
                        "@$handle လက်ရှိ Live မလွှင့်ထားပါ (Offline)"
                    )
                    appendLog("@$handle is currently offline (room ${room.roomId})")
                    return@launch
                }

                _connectionState.value = BridgeConnectionState.Connected("Live @$handle")
                _liveViewerCount.value = room.viewerCount
                appendLog("Connected to @$handle (Room ${room.roomId})")

                var cursor = ""
                var internalExt = ""
                var lastLikeTotal = room.likeCount
                var lastStatsCheckMs = 0L
                var emptyImCount = 0
                var blockedWarningLogged = false

                while (isActive) {
                    // 1. Poll Webcast IM Protobuf comments/gifts/follows/likes
                    val batch = fetchImMessages(room.roomId, cursor, internalExt)
                    var stepDelay = 1600L

                    if (batch != null) {
                        if (batch.cursor.isNotEmpty()) cursor = batch.cursor
                        if (batch.internalExt.isNotEmpty()) internalExt = batch.internalExt
                        stepDelay = batch.fetchIntervalMs

                        if (batch.events.isNotEmpty()) {
                            emptyImCount = 0
                            batch.events.forEach { ev ->
                                _events.tryEmit(ev)
                                appendLog("${ev.type.name}: ${ev.viewerName} ${ev.comment.ifEmpty { ev.giftName }}")
                            }
                        } else {
                            emptyImCount++
                        }
                    } else {
                        emptyImCount++
                        stepDelay = 2500L
                    }

                    // 2. Periodically poll Room Info for real-time Likes & Online status
                    val now = System.currentTimeMillis()
                    if (now - lastStatsCheckMs >= 4500L) {
                        lastStatsCheckMs = now
                        val info = fetchRoomStats(room.roomId)
                        if (info != null) {
                            if (info.status == 4) {
                                appendLog("@$handle Live stream ended")
                                _connectionState.value = BridgeConnectionState.Disconnected
                                break
                            }
                            if (info.likeCount > lastLikeTotal && lastLikeTotal >= 0) {
                                val delta = (info.likeCount - lastLikeTotal).coerceIn(1, 50)
                                _events.tryEmit(
                                    IncomingLiveEvent(
                                        type = LiveEventType.LIKE,
                                        viewerName = "@$handle Fans",
                                        count = delta
                                    )
                                )
                            }
                            if (info.viewerCount > 0) {
                                _liveViewerCount.value = info.viewerCount
                            }
                            lastLikeTotal = info.likeCount
                        }
                        if (emptyImCount >= 5 && !blockedWarningLogged) {
                            blockedWarningLogged = true
                            appendLog("Room live & Likes syncing! If TikTok restricts chat fetch in this region, use a ws:// relay.")
                        }
                    }

                    delay(stepDelay)
                }
            } catch (e: Exception) {
                val msg = e.message ?: "TikTok connection error"
                _connectionState.value = BridgeConnectionState.Error(msg)
                appendLog("Direct Live error: $msg")
            }
        }
    }

    private data class ResolvedRoom(
        val roomId: String,
        val status: Int,
        val likeCount: Int,
        val viewerCount: Int = 0
    )

    private fun resolveLiveRoom(handle: String): ResolvedRoom? {
        val ua = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        // Prime cookies & inspect HTML /roomId
        val pageReq = Request.Builder()
            .url("https://www.tiktok.com/@$handle/live")
            .header("User-Agent", ua)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        var roomIdFromHtml: String? = null
        var statusFromHtml = 2
        try {
            httpClient.newCall(pageReq).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                roomIdFromHtml = Regex(""""roomId"\s*:\s*"(\d+)"""").find(html)?.groupValues?.get(1)
                    ?: Regex("""room_id=(\d+)""").find(html)?.groupValues?.get(1)
                val statusMatch = Regex(""""liveRoomStatus"\s*:\s*(\d+)""").find(html)
                    ?: Regex(""""status"\s*:\s*(\d+)[^}]*"roomId"""").find(html)
                if (statusMatch != null) {
                    statusFromHtml = statusMatch.groupValues[1].toIntOrNull() ?: 2
                }
            }
        } catch (e: Exception) {
            appendLog("Page check: ${e.message}")
        }

        // Also query TikTok's JSON room API
        val apiUrl = "https://www.tiktok.com/api-live/user/room/?aid=1988&uniqueId=${
            URLEncoder.encode(handle, "UTF-8")
        }&sourceType=54"
        val apiReq = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", ua)
            .header("Referer", "https://www.tiktok.com/@$handle/live")
            .build()

        try {
            httpClient.newCall(apiReq).execute().use { resp ->
                val json = resp.body?.string().orEmpty()
                val apiRoomId = Regex(""""roomId"\s*:\s*"(\d+)"""").find(json)?.groupValues?.get(1)
                    ?: Regex(""""id"\s*:\s*"(\d{10,})"""").find(json)?.groupValues?.get(1)
                val apiStatus = Regex(""""status"\s*:\s*(\d+)""").find(json)?.groupValues?.get(1)?.toIntOrNull()
                val likeCount = Regex(""""likeCount"\s*:\s*(\d+)""").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0

                val chosenRoom = apiRoomId ?: roomIdFromHtml
                if (!chosenRoom.isNullOrEmpty()) {
                    return ResolvedRoom(
                        roomId = chosenRoom,
                        status = apiStatus ?: statusFromHtml,
                        likeCount = likeCount
                    )
                }
            }
        } catch (e: Exception) {
            appendLog("Room API check: ${e.message}")
        }

        return if (!roomIdFromHtml.isNullOrEmpty()) {
            ResolvedRoom(roomId = roomIdFromHtml!!, status = statusFromHtml, likeCount = 0)
        } else {
            null
        }
    }

    private fun fetchImMessages(
        roomId: String,
        cursor: String,
        internalExt: String
    ): TikTokProtobufDecoder.DecodedFetchBatch? {
        val url = buildString {
            append("https://webcast.tiktok.com/webcast/im/fetch/")
            append("?aid=1988&app_name=tiktok_web&device_platform=web_pc")
            append("&room_id=").append(URLEncoder.encode(roomId, "UTF-8"))
            append("&cursor=").append(URLEncoder.encode(cursor, "UTF-8"))
            append("&internal_ext=").append(URLEncoder.encode(internalExt, "UTF-8"))
            append("&resp_content_type=protobuf")
        }
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )
            .header("Referer", "https://www.tiktok.com/")
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.isEmpty()) return null
                TikTokProtobufDecoder.decodeWebcastResponse(bytes)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchRoomStats(roomId: String): ResolvedRoom? {
        val url = "https://webcast.tiktok.com/webcast/room/info/?aid=1988&room_id=$roomId"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = resp.body?.string().orEmpty()
                val status = Regex(""""status"\s*:\s*(\d+)""").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 2
                val likes = Regex(""""like_count"\s*:\s*(\d+)""").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val viewers = Regex(""""user_count"\s*:\s*(\d+)""").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                ResolvedRoom(roomId = roomId, status = status, likeCount = likes, viewerCount = viewers)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun connectWebSocket(url: String, tiktokHandle: String) {
        disconnectAllStreams()
        val trimmed = url.trim()
        if (!trimmed.startsWith("ws://") && !trimmed.startsWith("wss://")) {
            _connectionState.value = BridgeConnectionState.Error("URL must start with ws:// or wss://")
            appendLog("Invalid WebSocket URL: $trimmed")
            return
        }
        _connectionState.value = BridgeConnectionState.Connecting(trimmed)
        appendLog("Connecting to $trimmed ...")

        val request = Request.Builder().url(trimmed).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connectionState.value = BridgeConnectionState.Connected("WS Connected")
                appendLog("WebSocket connected!")
                val cleanHandle = TikTokProtobufDecoder.extractTikTokHandle(tiktokHandle)
                if (cleanHandle.isNotEmpty()) {
                    val handshake = payloadAdapter.toJson(
                        BridgePayloadDto(type = "subscribe", uniqueId = cleanHandle)
                    )
                    webSocket.send(handshake)
                    appendLog("Subscribed to @$cleanHandle")
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                parseAndEmitJson(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = t.message ?: "Connection failed"
                _connectionState.value = BridgeConnectionState.Error(msg)
                appendLog("WS Error: $msg")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connectionState.value = BridgeConnectionState.Disconnected
                appendLog("WS Closed ($code)")
            }
        })
    }

    fun disconnectWebSocket() {
        disconnectAllStreams()
        _connectionState.value = BridgeConnectionState.Disconnected
    }

    private fun disconnectAllStreams() {
        directLiveJob?.cancel()
        directLiveJob = null
        webSocket?.close(1000, "Host disconnected")
        webSocket = null
    }

    fun sendSelfTestWebhook(port: Int) {
        scope.launch(Dispatchers.IO) {
            try {
                val json = """{"type":"comment","nickname":"Test Fan","comment":"လက်ဖက်ရည်"}"""
                val req = Request.Builder()
                    .url("http://127.0.0.1:$port/event")
                    .post(json.toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        appendLog("Local Webhook test OK (port $port)")
                    } else {
                        appendLog("Webhook test HTTP ${resp.code}")
                    }
                }
            } catch (e: Exception) {
                appendLog("Webhook test failed: ${e.message}")
            }
        }
    }

    fun startLocalWebhookServer(port: Int = 8765) {
        if (serverJob?.isActive == true) return
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket(port)
                serverSocket = ss
                appendLog("Local Webhook ready on port $port")
                while (isActive && !ss.isClosed) {
                    val socket = ss.accept()
                    launch(Dispatchers.IO) {
                        handleHttpClient(socket)
                    }
                }
            } catch (e: Exception) {
                appendLog("Local server stopped: ${e.message}")
            }
        }
    }

    fun stopLocalWebhookServer() {
        serverJob?.cancel()
        serverJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { clientSocket ->
            clientSocket.soTimeout = 3000
            val reader = BufferedReader(InputStreamReader(clientSocket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            var contentLength = 0
            while (true) {
                val header = reader.readLine() ?: break
                if (header.isEmpty()) break
                if (header.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            var handled = false
            if (requestLine.startsWith("POST")) {
                if (contentLength in 1..65536) {
                    val buf = CharArray(contentLength)
                    var readTotal = 0
                    while (readTotal < contentLength) {
                        val r = reader.read(buf, readTotal, contentLength - readTotal)
                        if (r <= 0) break
                        readTotal += r
                    }
                    val body = String(buf, 0, readTotal)
                    handled = parseAndEmitJson(body)
                }
            } else if (requestLine.startsWith("GET")) {
                val path = requestLine.split(" ").getOrNull(1) ?: "/"
                val query = path.substringAfter("?", "")
                if (query.isNotEmpty()) {
                    val params = query.split("&").mapNotNull { pair ->
                        val idx = pair.indexOf('=')
                        if (idx > 0) {
                            URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                                URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                        } else null
                    }.toMap()
                    val dto = BridgePayloadDto(
                        type = params["type"],
                        nickname = params["user"] ?: params["nickname"],
                        comment = params["text"] ?: params["comment"],
                        giftName = params["giftName"],
                        count = params["count"]?.toIntOrNull()
                    )
                    handled = emitPayload(dto)
                }
            }

            val responseJson = if (handled) """{"ok":true}""" else """{"ok":true,"status":"listening"}"""
            val out = OutputStreamWriter(clientSocket.getOutputStream(), Charsets.UTF_8)
            out.write("HTTP/1.1 200 OK\r\n")
            out.write("Content-Type: application/json\r\n")
            out.write("Access-Control-Allow-Origin: *\r\n")
            out.write("Content-Length: ${responseJson.toByteArray(Charsets.UTF_8).size}\r\n")
            out.write("Connection: close\r\n\r\n")
            out.write(responseJson)
            out.flush()
        }
    }

    fun parseAndEmitJson(raw: String): Boolean {
        return try {
            val dto = payloadAdapter.fromJson(raw) ?: return false
            emitPayload(dto)
        } catch (_: Exception) {
            appendLog("Ignored malformed payload")
            false
        }
    }

    private fun emitPayload(obj: BridgePayloadDto): Boolean {
        val data = obj.data ?: obj
        val rawType = (obj.type?.ifEmpty { null }
            ?: obj.event?.ifEmpty { null }
            ?: data.type?.ifEmpty { null }
            ?: "").lowercase()

        val viewerName = data.nickname?.ifEmpty { null }
            ?: data.uniqueId?.ifEmpty { null }
            ?: data.user?.ifEmpty { null }
            ?: data.viewerName?.ifEmpty { null }
            ?: "Guest"

        val event = when (rawType) {
            "gift", "tip" -> IncomingLiveEvent(
                type = LiveEventType.GIFT,
                viewerName = viewerName,
                giftName = data.giftName?.ifEmpty { null } ?: "Rose",
                count = (data.repeatCount ?: data.count ?: 1).coerceAtLeast(1)
            )
            "follow", "share" -> IncomingLiveEvent(
                type = LiveEventType.FOLLOW,
                viewerName = viewerName
            )
            "like" -> IncomingLiveEvent(
                type = LiveEventType.LIKE,
                viewerName = viewerName,
                count = (data.likeCount ?: data.count ?: 5).coerceIn(1, 100)
            )
            "member", "join", "enter" -> IncomingLiveEvent(
                type = LiveEventType.JOIN,
                viewerName = viewerName
            )
            "chat", "comment", "order" -> {
                val commentText = data.comment?.ifEmpty { null }
                    ?: data.text?.ifEmpty { null }
                    ?: data.message?.ifEmpty { null }
                    ?: "လက်ဖက်ရည်"
                IncomingLiveEvent(
                    type = LiveEventType.COMMENT,
                    viewerName = viewerName,
                    comment = commentText
                )
            }
            else -> {
                val commentText = data.comment?.ifEmpty { null } ?: data.text?.ifEmpty { null }
                if (!commentText.isNullOrEmpty()) {
                    IncomingLiveEvent(LiveEventType.COMMENT, viewerName, commentText)
                } else {
                    return false
                }
            }
        }

        _events.tryEmit(event)
        appendLog("${event.type.name}: ${event.viewerName} ${event.comment.ifEmpty { event.giftName }}")
        return true
    }

    private fun appendLog(entry: String) {
        val updated = (listOf(entry) + _logs.value).take(25)
        _logs.value = updated
    }

    fun getDeviceLocalIp(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    fun shutdown() {
        disconnectAllStreams()
        stopLocalWebhookServer()
    }
}

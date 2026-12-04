package com.example.network

import com.example.model.BridgeConnectionState
import com.example.model.LiveEventType
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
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
 * 1) Outbound WebSocket client (compatible with TikTok-Live-Connector / EulerStream / custom Node/Python relays)
 * 2) Built-in local HTTP Webhook Server on port 8765 so external TikTok Live readers on PC/Termux can POST JSON events directly to this device.
 */
class TikTokLiveBridge(
    private val scope: CoroutineScope
) {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val payloadAdapter = moshi.adapter(BridgePayloadDto::class.java)

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    private val _events = MutableSharedFlow<IncomingLiveEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<IncomingLiveEvent> = _events.asSharedFlow()

    private val _connectionState = MutableStateFlow<BridgeConnectionState>(BridgeConnectionState.Disconnected)
    val connectionState: StateFlow<BridgeConnectionState> = _connectionState.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    fun connectWebSocket(url: String, tiktokHandle: String) {
        disconnectWebSocket()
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
                val cleanHandle = tiktokHandle.trim().removePrefix("@")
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
        webSocket?.close(1000, "Host disconnected")
        webSocket = null
        if (_connectionState.value !is BridgeConnectionState.Disconnected) {
            _connectionState.value = BridgeConnectionState.Disconnected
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
            "chat", "comment", "order", "member" -> {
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
        disconnectWebSocket()
        stopLocalWebhookServer()
    }
}

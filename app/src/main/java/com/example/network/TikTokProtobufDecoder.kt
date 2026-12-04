package com.example.network

import com.example.model.LiveEventType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/**
 * Lightweight pure-Kotlin Protobuf wire decoder for TikTok Webcast IM payloads
 * (`webcast/im/fetch` and WebSocket frames), extracting comments, gifts, likes, and follows
 * without requiring generated .proto stubs.
 */
object TikTokProtobufDecoder {

    data class DecodedFetchBatch(
        val events: List<IncomingLiveEvent>,
        val cursor: String,
        val internalExt: String,
        val fetchIntervalMs: Long
    )

    fun extractTikTokHandle(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        val atMatch = Regex("""@([A-Za-z0-9_.]+)""").find(trimmed)
        if (atMatch != null) {
            return atMatch.groupValues[1]
        }
        val clean = trimmed
            .substringBefore("?")
            .trimEnd('/')
            .substringAfterLast("/")
            .removePrefix("@")
            .trim()
        return clean.filter { it.isLetterOrDigit() || it == '_' || it == '.' }
    }

    fun decodeWebcastResponse(bytes: ByteArray): DecodedFetchBatch {
        val raw = maybeGunzip(bytes)
        val fields = parseWireFields(raw)

        val messagePayloads = fields[1].orEmpty().mapNotNull { it.bytesValue }
        val cursor = fields[2]?.firstOrNull()?.stringValue.orEmpty()
        val fetchInterval = fields[3]?.firstOrNull()?.varintValue ?: 1500L
        val internalExt = fields[5]?.firstOrNull()?.stringValue.orEmpty()

        val events = messagePayloads.mapNotNull { msgBytes ->
            decodeSingleMessage(msgBytes)
        }

        return DecodedFetchBatch(
            events = events,
            cursor = cursor,
            internalExt = internalExt,
            fetchIntervalMs = fetchInterval.coerceIn(1000L, 6000L)
        )
    }

    private fun decodeSingleMessage(msgBytes: ByteArray): IncomingLiveEvent? {
        val msgFields = parseWireFields(msgBytes)
        val method = msgFields[1]?.firstOrNull()?.stringValue.orEmpty()
        val payload = msgFields[2]?.firstOrNull()?.bytesValue ?: return null
        val pFields = parseWireFields(payload)

        return when {
            method.contains("ChatMessage", ignoreCase = true) -> {
                val userName = extractUserNickname(pFields[2]?.firstOrNull()?.bytesValue)
                    ?: "Guest"
                val content = pFields[3]?.firstOrNull()?.stringValue?.trim().orEmpty()
                if (content.isNotEmpty()) {
                    IncomingLiveEvent(LiveEventType.COMMENT, userName, comment = content)
                } else null
            }

            method.contains("GiftMessage", ignoreCase = true) -> {
                val userName = extractUserNickname(pFields[7]?.firstOrNull()?.bytesValue)
                    ?: extractUserNickname(pFields[2]?.firstOrNull()?.bytesValue)
                    ?: "VIP Guest"
                val repeatCount = (pFields[5]?.firstOrNull()?.varintValue ?: 1L).toInt().coerceAtLeast(1)
                val giftStruct = pFields[15]?.firstOrNull()?.bytesValue
                val giftName = giftStruct?.let { parseWireFields(it)[1]?.firstOrNull()?.stringValue }
                    ?.ifEmpty { null } ?: "Gift"
                IncomingLiveEvent(
                    type = LiveEventType.GIFT,
                    viewerName = userName,
                    giftName = giftName,
                    count = repeatCount
                )
            }

            method.contains("LikeMessage", ignoreCase = true) -> {
                val userName = extractUserNickname(pFields[5]?.firstOrNull()?.bytesValue)
                    ?: extractUserNickname(pFields[2]?.firstOrNull()?.bytesValue)
                    ?: "Fan"
                val count = (pFields[2]?.firstOrNull()?.varintValue
                    ?: pFields[3]?.firstOrNull()?.varintValue
                    ?: 1L).toInt().coerceIn(1, 50)
                IncomingLiveEvent(LiveEventType.LIKE, userName, count = count)
            }

            method.contains("SocialMessage", ignoreCase = true) -> {
                val userName = extractUserNickname(pFields[2]?.firstOrNull()?.bytesValue)
                    ?: "Follower"
                IncomingLiveEvent(LiveEventType.FOLLOW, userName)
            }

            method.contains("MemberMessage", ignoreCase = true) -> {
                val userName = extractUserNickname(pFields[2]?.firstOrNull()?.bytesValue)
                    ?: return null
                IncomingLiveEvent(LiveEventType.FOLLOW, userName)
            }

            else -> null
        }
    }

    private fun extractUserNickname(userBytes: ByteArray?): String? {
        if (userBytes == null || userBytes.isEmpty()) return null
        val uFields = parseWireFields(userBytes)
        val nickname = uFields[3]?.firstOrNull()?.stringValue?.trim()
        if (!nickname.isNullOrEmpty()) return nickname
        val displayId = uFields[38]?.firstOrNull()?.stringValue?.trim()
        if (!displayId.isNullOrEmpty()) return displayId
        return uFields[2]?.firstOrNull()?.stringValue?.trim()?.ifEmpty { null }
    }

    private fun maybeGunzip(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            return try {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
                    val out = ByteArrayOutputStream()
                    gz.copyTo(out)
                    out.toByteArray()
                }
            } catch (_: Exception) {
                bytes
            }
        }
        return bytes
    }

    private class WireValue(
        val varintValue: Long? = null,
        val bytesValue: ByteArray? = null
    ) {
        val stringValue: String?
            get() = bytesValue?.toString(Charsets.UTF_8)
    }

    private fun parseWireFields(data: ByteArray): Map<Int, List<WireValue>> {
        val result = mutableMapOf<Int, MutableList<WireValue>>()
        var pos = 0
        while (pos < data.size) {
            val (tag, nextPos) = readVarint(data, pos) ?: break
            pos = nextPos
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            if (fieldNumber <= 0) break

            when (wireType) {
                0 -> { // Varint
                    val (v, p) = readVarint(data, pos) ?: break
                    pos = p
                    result.getOrPut(fieldNumber) { mutableListOf() }.add(WireValue(varintValue = v))
                }
                1 -> { // 64-bit fixed
                    if (pos + 8 > data.size) break
                    pos += 8
                }
                2 -> { // Length-delimited
                    val (len, p) = readVarint(data, pos) ?: break
                    pos = p
                    val intLen = len.toInt()
                    if (intLen < 0 || pos + intLen > data.size) break
                    val slice = data.copyOfRange(pos, pos + intLen)
                    pos += intLen
                    result.getOrPut(fieldNumber) { mutableListOf() }.add(WireValue(bytesValue = slice))
                }
                5 -> { // 32-bit fixed
                    if (pos + 4 > data.size) break
                    pos += 4
                }
                else -> break
            }
        }
        return result
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int>? {
        var pos = start
        var shift = 0
        var value = 0L
        while (pos < data.size && shift <= 63) {
            val b = data[pos++].toInt() and 0xFF
            value = value or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return value to pos
            }
            shift += 7
        }
        return null
    }
}

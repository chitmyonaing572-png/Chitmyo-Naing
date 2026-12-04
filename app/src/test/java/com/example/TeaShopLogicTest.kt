package com.example

import com.example.model.DishType
import com.example.model.LiveEventType
import com.example.network.IncomingLiveEvent
import com.example.network.TikTokLiveBridge
import com.example.network.TikTokProtobufDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class TeaShopLogicTest {

    @Test
    fun matchFromComment_recognizesBurmeseAndEnglishKeywords() {
        assertEquals(DishType.PALATA, DishType.matchFromComment("ပလာတာ တစ်ပွဲ"))
        assertEquals(DishType.COFFEE, DishType.matchFromComment("ကော်ဖီ တစ်ခွက်"))
        assertEquals(DishType.MOHINGA, DishType.matchFromComment("mohinga please"))
        assertEquals(DishType.FRITTERS, DishType.matchFromComment("အကြော်"))
        assertEquals(DishType.GRILLED_CHICKEN, DishType.matchFromComment("ကြက်ကင်"))
        assertEquals(DishType.TEA, DishType.matchFromComment("1"))
    }

    @Test
    fun bridgeJsonParser_parsesCommentAndGiftEvents() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = TikTokLiveBridge(scope)

        val firstEvent = async(start = CoroutineStart.UNDISPATCHED) { bridge.events.first() }
        val ok = bridge.parseAndEmitJson("""{"type":"comment","nickname":"Hlaing Min","comment":"အကြော်"}""")
        assertTrue(ok)
        val parsed = firstEvent.await()
        assertEquals(LiveEventType.COMMENT, parsed.type)
        assertEquals("Hlaing Min", parsed.viewerName)
        assertEquals("အကြော်", parsed.comment)

        val giftEvent = async(start = CoroutineStart.UNDISPATCHED) { bridge.events.first() }
        val okGift = bridge.parseAndEmitJson("""{"type":"gift","data":{"uniqueId":"SuMyat","giftName":"Rose","repeatCount":2}}""")
        assertTrue(okGift)
        val parsedGift = giftEvent.await()
        assertEquals(LiveEventType.GIFT, parsedGift.type)
        assertEquals("SuMyat", parsedGift.viewerName)
        assertEquals("Rose", parsedGift.giftName)
        assertEquals(2, parsedGift.count)

        scope.cancel()
    }

    @Test
    fun extractTikTokHandle_supportsUrlsAndAtPrefix() {
        assertEquals("mt_teashop", TikTokProtobufDecoder.extractTikTokHandle("@mt_teashop"))
        assertEquals("kyaw.zin99", TikTokProtobufDecoder.extractTikTokHandle("https://www.tiktok.com/@kyaw.zin99/live?enter_from=share"))
        assertEquals("su_myat", TikTokProtobufDecoder.extractTikTokHandle("su_myat"))
    }

    @Test
    fun decodeWebcastResponse_extractsChatMessageFromProtobuf() {
        fun encodeFieldBytes(fieldNum: Int, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write((fieldNum shl 3) or 2)
            var len = payload.size
            while (true) {
                if ((len and 0x7F.inv()) == 0) {
                    out.write(len)
                    break
                }
                out.write((len and 0x7F) or 0x80)
                len = len ushr 7
            }
            out.write(payload)
            return out.toByteArray()
        }

        // User(field 3 nickname = "Kyaw")
        val userBytes = encodeFieldBytes(3, "Kyaw".toByteArray(Charsets.UTF_8))
        // WebcastChatMessage(field 2 user, field 3 content = "ပလာတာ")
        val chatBytes = userBytes.let {
            encodeFieldBytes(2, it) + encodeFieldBytes(3, "ပလာတာ".toByteArray(Charsets.UTF_8))
        }
        // Message(field 1 method = "WebcastChatMessage", field 2 payload = chatBytes)
        val msgBytes = encodeFieldBytes(1, "WebcastChatMessage".toByteArray(Charsets.UTF_8)) +
            encodeFieldBytes(2, chatBytes)
        // Response(field 1 messages = msgBytes, field 2 cursor = "c_1")
        val respBytes = encodeFieldBytes(1, msgBytes) +
            encodeFieldBytes(2, "c_1".toByteArray(Charsets.UTF_8))

        val decoded = TikTokProtobufDecoder.decodeWebcastResponse(respBytes)
        assertEquals("c_1", decoded.cursor)
        assertEquals(1, decoded.events.size)
        assertEquals(LiveEventType.COMMENT, decoded.events[0].type)
        assertEquals("Kyaw", decoded.events[0].viewerName)
        assertEquals("ပလာတာ", decoded.events[0].comment)
    }

    @Test
    fun bridgeJsonParser_parsesMemberJoinEvent() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = TikTokLiveBridge(scope)

        val joinEvent = async(start = CoroutineStart.UNDISPATCHED) { bridge.events.first() }
        val ok = bridge.parseAndEmitJson("""{"type":"member","nickname":"Myo Naing"}""")
        assertTrue(ok)
        val parsed = joinEvent.await()
        assertEquals(LiveEventType.JOIN, parsed.type)
        assertEquals("Myo Naing", parsed.viewerName)

        scope.cancel()
    }

    @Test
    fun decodeWebcastResponse_extractsMemberJoinMessageFromProtobuf() {
        fun encodeFieldBytes(fieldNum: Int, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write((fieldNum shl 3) or 2)
            var len = payload.size
            while (true) {
                if ((len and 0x7F.inv()) == 0) {
                    out.write(len)
                    break
                }
                out.write((len and 0x7F) or 0x80)
                len = len ushr 7
            }
            out.write(payload)
            return out.toByteArray()
        }

        val userBytes = encodeFieldBytes(3, "Su Myat".toByteArray(Charsets.UTF_8))
        val memberBytes = encodeFieldBytes(2, userBytes)
        val msgBytes = encodeFieldBytes(1, "WebcastMemberMessage".toByteArray(Charsets.UTF_8)) +
            encodeFieldBytes(2, memberBytes)
        val respBytes = encodeFieldBytes(1, msgBytes)

        val decoded = TikTokProtobufDecoder.decodeWebcastResponse(respBytes)
        assertEquals(1, decoded.events.size)
        assertEquals(LiveEventType.JOIN, decoded.events[0].type)
        assertEquals("Su Myat", decoded.events[0].viewerName)
    }
}

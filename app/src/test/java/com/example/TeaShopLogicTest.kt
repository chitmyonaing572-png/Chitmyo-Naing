package com.example

import com.example.model.DishType
import com.example.model.LiveEventType
import com.example.network.IncomingLiveEvent
import com.example.network.TikTokLiveBridge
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
}

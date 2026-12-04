package com.example.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class DishType(
    val id: String,
    val burmeseName: String,
    val englishName: String,
    val emoji: String,
    val keywords: List<String>,
    val accentColor: Color
) {
    TEA(
        id = "tea",
        burmeseName = "လက်ဖက်ရည်",
        englishName = "Milk Tea",
        emoji = "☕",
        keywords = listOf("လက်ဖက်ရည်", "tea", "laphet", "1", "ချိုစိမ့်", "ပေါ့စိမ့်"),
        accentColor = Color(0xFFD98A3C)
    ),
    PALATA(
        id = "palata",
        burmeseName = "ပလာတာ",
        englishName = "Palata",
        emoji = "🫓",
        keywords = listOf("ပလာတာ", "palata", "paratha", "2"),
        accentColor = Color(0xFFF2B84B)
    ),
    COFFEE(
        id = "coffee",
        burmeseName = "ကော်ဖီ",
        englishName = "Coffee",
        emoji = "☕",
        keywords = listOf("ကော်ဖီ", "coffee", "3", "nescafe"),
        accentColor = Color(0xFF8D5B4C)
    ),
    RICE(
        id = "rice",
        burmeseName = "ထမင်း",
        englishName = "Fried Rice",
        emoji = "🍛",
        keywords = listOf("ထမင်း", "rice", "4", "ထမင်းကြော်"),
        accentColor = Color(0xFFE07A5F)
    ),
    MOHINGA(
        id = "mohinga",
        burmeseName = "မုန့်ဟင်းခါး",
        englishName = "Mohinga",
        emoji = "🍜",
        keywords = listOf("မုန့်ဟင်းခါး", "မုန့်ဟင်းခါး", "mohinga", "5"),
        accentColor = Color(0xFFE9A83A)
    ),
    FRITTERS(
        id = "fritters",
        burmeseName = "အကြော်",
        englishName = "Fritters",
        emoji = "🍤",
        keywords = listOf("အကြော်", "fritter", "samosa", "စမူဆာ", "ဘယာကြော်", "6"),
        accentColor = Color(0xFFF49D37)
    ),
    NOODLES(
        id = "noodles",
        burmeseName = "ခေါက်ဆွဲ",
        englishName = "Noodles",
        emoji = "🍝",
        keywords = listOf("ခေါက်ဆွဲ", "noodle", "7", "ကြာဇံ"),
        accentColor = Color(0xFFE66B4C)
    ),
    GRILLED_CHICKEN(
        id = "chicken",
        burmeseName = "ကြက်ကင်",
        englishName = "Grilled Chicken",
        emoji = "🍗",
        keywords = listOf("ကြက်ကင်", "chicken", "8", "bbq"),
        accentColor = Color(0xFFD6453A)
    ),
    VIP_CAKE(
        id = "vip_cake",
        burmeseName = "VIP ကိတ်",
        englishName = "VIP Dessert",
        emoji = "🍰",
        keywords = listOf("cake", "vip", "ကိတ်"),
        accentColor = Color(0xFFFFC845)
    );

    companion object {
        val menuDishes: List<DishType> = entries.filter { it != VIP_CAKE }

        fun matchFromComment(text: String): DishType {
            val normalized = text.trim().lowercase()
            if (normalized.isEmpty()) return TEA
            for (dish in entries) {
                if (dish.keywords.any { kw -> normalized.contains(kw.lowercase()) }) {
                    return dish
                }
            }
            // Pick a cheerful default dish deterministically from comment text if no exact match
            val defaults = listOf(TEA, PALATA, COFFEE, MOHINGA, FRITTERS, NOODLES)
            return defaults[(normalized.hashCode().ushr(1)) % defaults.size]
        }
    }
}

enum class PatronStyle {
    YOUNG_MAN,
    WOMAN_PURPLE,
    ELDER_MAN,
    WOMAN_RED
}

enum class LiveEventType {
    JOIN,
    COMMENT,
    FOLLOW,
    GIFT,
    LIKE
}

@Immutable
data class SeatedCustomer(
    val viewerId: String,
    val viewerName: String,
    val dish: DishType,
    val isVip: Boolean = false,
    val isFollow: Boolean = false,
    val orderDelivered: Boolean = false,
    val avatarColor: Color,
    val patronStyle: PatronStyle,
    val speechText: String? = null,
    val seatedAtMs: Long = System.currentTimeMillis(),
    val giftLabel: String? = null
)

@Immutable
data class ShopTable(
    val id: Int,
    val isVipTable: Boolean,
    val normX: Float, // 0f..1f across stage width
    val normY: Float, // 0f..1f across stage height
    val maxSeats: Int,
    val seats: List<SeatedCustomer?>
)

@Immutable
data class WaiterOrder(
    val id: String,
    val tableId: Int,
    val seatIndex: Int,
    val viewerName: String,
    val dish: DishType,
    val isVip: Boolean
)

@Immutable
data class WaiterState(
    val normX: Float = 0.50f,
    val normY: Float = 0.41f,
    val carryingDish: DishType? = null,
    val targetTableId: Int? = null,
    val statusBubble: String? = null
)

@Immutable
data class OrderTickerItem(
    val id: String,
    val viewerName: String,
    val actionText: String,
    val dish: DishType?,
    val isVip: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class FloatingReaction(
    val id: String,
    val emoji: String,
    val label: String?,
    val normX: Float,
    val isVip: Boolean,
    val createdAtMs: Long = System.currentTimeMillis()
)

sealed class BridgeConnectionState {
    data object Disconnected : BridgeConnectionState()
    data class Connecting(val target: String) : BridgeConnectionState()
    data class Connected(val label: String) : BridgeConnectionState()
    data class Error(val reason: String) : BridgeConnectionState()
}

@Immutable
data class Mp3Track(
    val uri: String,
    val title: String,
    val enabled: Boolean = true
)

@Immutable
data class ShopSettings(
    val shopName: String = "M&T လက်ဖက်ရည်ဆိုင်",
    val tiktokHandle: String = "",
    val webSocketUrl: String = "",
    val likeGoalTarget: Int = 2000,
    val seatDurationSec: Int = 90,
    val sfxEnabled: Boolean = true,
    val bgmEnabled: Boolean = true,
    val bgmOnlyWhenLive: Boolean = true,
    val useBuiltInCopyrightFreeBgm: Boolean = false,
    val builtInTrackStates: List<Boolean> = List(5) { true },
    val ttsEnabled: Boolean = true,
    val localServerEnabled: Boolean = true,
    val localServerPort: Int = 8765,
    val allTimeOrdersServed: Int = 0,
    val mp3Playlist: List<Mp3Track> = emptyList()
)

@Immutable
data class TeaShopUiState(
    val settings: ShopSettings = ShopSettings(),
    val tables: List<ShopTable> = emptyList(),
    val waiter: WaiterState = WaiterState(),
    val tickerItems: List<OrderTickerItem> = emptyList(),
    val floatingReactions: List<FloatingReaction> = emptyList(),
    val currentLikes: Int = 0,
    val totalViewersCount: Int = 0,
    val sessionOrdersServed: Int = 0,
    val broadcastMode: Boolean = false,
    val autoCrowdEnabled: Boolean = false,
    val isLiveSessionActive: Boolean = false,
    val liveElapsedSec: Long = 0L,
    val cameraEnabled: Boolean = false,
    val useFrontCamera: Boolean = true,
    val recentJoinWelcome: String? = null,
    val connectionState: BridgeConnectionState = BridgeConnectionState.Disconnected,
    val localIpAddress: String = "127.0.0.1",
    val bridgeLogs: List<String> = emptyList(),
    val vipAnnouncement: String? = null,
    val currentMp3Uri: String? = null,
    val currentMp3Title: String? = null,
    val ttsBurmeseReady: Boolean = false
)

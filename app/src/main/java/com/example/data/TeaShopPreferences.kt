package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ShopSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.teaShopDataStore: DataStore<Preferences> by preferencesDataStore(name = "teashop_settings")

class TeaShopPreferences(private val context: Context) {

    private object Keys {
        val SHOP_NAME = stringPreferencesKey("shop_name")
        val TIKTOK_HANDLE = stringPreferencesKey("tiktok_handle")
        val WS_URL = stringPreferencesKey("ws_url")
        val LIKE_GOAL = intPreferencesKey("like_goal")
        val SEAT_DURATION_SEC = intPreferencesKey("seat_duration_sec")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val BGM_ENABLED = booleanPreferencesKey("bgm_enabled")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val LOCAL_SERVER_ENABLED = booleanPreferencesKey("local_server_enabled")
        val ALL_TIME_ORDERS = intPreferencesKey("all_time_orders")
    }

    private fun readSettings(prefs: Preferences): ShopSettings {
        val savedWs = prefs[Keys.WS_URL].orEmpty()
        val cleanWs = if (savedWs == "ws://192.168.1.100:8081") "" else savedWs
        return ShopSettings(
            shopName = prefs[Keys.SHOP_NAME] ?: "M&T လက်ဖက်ရည်ဆိုင်",
            tiktokHandle = prefs[Keys.TIKTOK_HANDLE] ?: "",
            webSocketUrl = cleanWs,
            likeGoalTarget = prefs[Keys.LIKE_GOAL] ?: 2000,
            seatDurationSec = prefs[Keys.SEAT_DURATION_SEC] ?: 90,
            sfxEnabled = prefs[Keys.SFX_ENABLED] ?: true,
            bgmEnabled = prefs[Keys.BGM_ENABLED] ?: true,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            localServerEnabled = prefs[Keys.LOCAL_SERVER_ENABLED] ?: true,
            allTimeOrdersServed = prefs[Keys.ALL_TIME_ORDERS] ?: 0
        )
    }

    val settingsFlow: Flow<ShopSettings> = context.teaShopDataStore.data.map { prefs ->
        readSettings(prefs)
    }

    suspend fun updateSettings(transform: (ShopSettings) -> ShopSettings) {
        context.teaShopDataStore.edit { prefs ->
            val current = readSettings(prefs)
            val updated = transform(current)
            prefs[Keys.SHOP_NAME] = updated.shopName
            prefs[Keys.TIKTOK_HANDLE] = updated.tiktokHandle
            prefs[Keys.WS_URL] = updated.webSocketUrl
            prefs[Keys.LIKE_GOAL] = updated.likeGoalTarget
            prefs[Keys.SEAT_DURATION_SEC] = updated.seatDurationSec
            prefs[Keys.SFX_ENABLED] = updated.sfxEnabled
            prefs[Keys.BGM_ENABLED] = updated.bgmEnabled
            prefs[Keys.TTS_ENABLED] = updated.ttsEnabled
            prefs[Keys.LOCAL_SERVER_ENABLED] = updated.localServerEnabled
            prefs[Keys.ALL_TIME_ORDERS] = updated.allTimeOrdersServed
        }
    }

    suspend fun incrementAllTimeOrders() {
        context.teaShopDataStore.edit { prefs ->
            val current = prefs[Keys.ALL_TIME_ORDERS] ?: 0
            prefs[Keys.ALL_TIME_ORDERS] = current + 1
        }
    }
}

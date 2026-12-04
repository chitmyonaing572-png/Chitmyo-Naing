package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.Mp3Track
import com.example.model.ShopSettings
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.teaShopDataStore: DataStore<Preferences> by preferencesDataStore(name = "teashop_settings")

@JsonClass(generateAdapter = true)
data class Mp3TrackDto(
    val uri: String,
    val title: String,
    val enabled: Boolean = true
)

class TeaShopPreferences(private val context: Context) {

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val playlistType = Types.newParameterizedType(List::class.java, Mp3TrackDto::class.java)
    private val playlistAdapter = moshi.adapter<List<Mp3TrackDto>>(playlistType)

    private object Keys {
        val SHOP_NAME = stringPreferencesKey("shop_name")
        val TIKTOK_HANDLE = stringPreferencesKey("tiktok_handle")
        val WS_URL = stringPreferencesKey("ws_url")
        val LIKE_GOAL = intPreferencesKey("like_goal")
        val SEAT_DURATION_SEC = intPreferencesKey("seat_duration_sec")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val BGM_ENABLED = booleanPreferencesKey("bgm_enabled")
        val BGM_ONLY_WHEN_LIVE = booleanPreferencesKey("bgm_only_when_live")
        val COPYRIGHT_FREE_BGM = booleanPreferencesKey("copyright_free_bgm")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val LOCAL_SERVER_ENABLED = booleanPreferencesKey("local_server_enabled")
        val ALL_TIME_ORDERS = intPreferencesKey("all_time_orders")
        val MP3_PLAYLIST_JSON = stringPreferencesKey("mp3_playlist_json")
        val BUILT_IN_TRACKS_MASK = stringPreferencesKey("built_in_tracks_mask")
    }

    private fun decodeBuiltInStates(mask: String?): List<Boolean> {
        if (mask.isNullOrBlank() || mask.length < 5) return List(5) { true }
        return (0 until 5).map { idx -> mask[idx] == '1' }
    }

    private fun encodeBuiltInStates(states: List<Boolean>): String {
        return (0 until 5).joinToString("") { idx ->
            if (states.getOrElse(idx) { true }) "1" else "0"
        }
    }

    private fun decodePlaylist(raw: String?): List<Mp3Track> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            playlistAdapter.fromJson(raw)
                .orEmpty()
                .take(5)
                .map { Mp3Track(uri = it.uri, title = it.title, enabled = it.enabled) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodePlaylist(list: List<Mp3Track>): String {
        val dtos = list.take(5).map { Mp3TrackDto(uri = it.uri, title = it.title, enabled = it.enabled) }
        return playlistAdapter.toJson(dtos)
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
            bgmOnlyWhenLive = prefs[Keys.BGM_ONLY_WHEN_LIVE] ?: true,
            useBuiltInCopyrightFreeBgm = prefs[Keys.COPYRIGHT_FREE_BGM] ?: false,
            builtInTrackStates = decodeBuiltInStates(prefs[Keys.BUILT_IN_TRACKS_MASK]),
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            localServerEnabled = prefs[Keys.LOCAL_SERVER_ENABLED] ?: true,
            allTimeOrdersServed = prefs[Keys.ALL_TIME_ORDERS] ?: 0,
            mp3Playlist = decodePlaylist(prefs[Keys.MP3_PLAYLIST_JSON])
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
            prefs[Keys.BGM_ONLY_WHEN_LIVE] = updated.bgmOnlyWhenLive
            prefs[Keys.COPYRIGHT_FREE_BGM] = updated.useBuiltInCopyrightFreeBgm
            prefs[Keys.BUILT_IN_TRACKS_MASK] = encodeBuiltInStates(updated.builtInTrackStates)
            prefs[Keys.TTS_ENABLED] = updated.ttsEnabled
            prefs[Keys.LOCAL_SERVER_ENABLED] = updated.localServerEnabled
            prefs[Keys.ALL_TIME_ORDERS] = updated.allTimeOrdersServed
            prefs[Keys.MP3_PLAYLIST_JSON] = encodePlaylist(updated.mp3Playlist)
        }
    }

    suspend fun incrementAllTimeOrders() {
        context.teaShopDataStore.edit { prefs ->
            val current = prefs[Keys.ALL_TIME_ORDERS] ?: 0
            prefs[Keys.ALL_TIME_ORDERS] = current + 1
        }
    }
}

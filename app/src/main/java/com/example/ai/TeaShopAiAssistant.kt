package com.example.ai

import android.content.Context
import android.util.Log
import com.example.model.DishType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "TeaShopAiAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface AiHostUiState {
    data object Idle : AiHostUiState
    data object Loading : AiHostUiState
    data class Streaming(val text: String) : AiHostUiState
    data class Success(val text: String, val matchedDish: DishType? = null) : AiHostUiState
    data class Error(val message: String) : AiHostUiState
}

data class AiOrderResult(
    val dish: DishType,
    val hostShoutout: String
)

class TeaShopAiAssistant(
    context: Context
) {
    private val appContext: Context = context.applicationContext

    private val missingFirebaseMessage =
        "Firebase Config (google-services.json) ဤ GitHub APK ထဲတွင် မပါဝင်သေးပါ။ AI Studio → Download APK မှ ဒေါင်းပါ (သို့) GitHub Secrets တွင် GOOGLE_SERVICES_JSON ထည့်ပါ။"

    private val sharedHostInstruction = content {
        text(
            """
            You are a warm, witty, energetic Myanmar tea shop waiter and TikTok Live co-host ("စားပွဲထိုး & Live Host").
            Respond in natural, friendly Burmese (Myanmar Unicode) with occasional fun tea-shop warmth.
            Keep shoutouts and host lines concise (2-4 lines max) so the streamer can read them aloud on TikTok Live easily.
            Available dishes: tea (လက်ဖက်ရည်), palata (ပလာတာ), coffee (ကော်ဖီ), rice (ထမင်း), mohinga (မုန့်ဟင်းခါး), fritters (အကြော်), noodles (ခေါက်ဆွဲ), chicken (ကြက်ကင်).
            """.trimIndent()
        )
    }

    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = sharedHostInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryTextModel by lazy {
        createTextModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackTextModel by lazy {
        createTextModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val orderSchema = Schema.obj(
        properties = mapOf(
            "dishId" to Schema.enumeration(
                values = listOf("tea", "palata", "coffee", "rice", "mohinga", "fritters", "noodles", "chicken"),
                description = "Best matching menu dish ID for the viewer's request"
            ),
            "hostShoutout" to Schema.string(
                description = "A cheerful, short 1-2 sentence Burmese tea-shop waiter shoutout welcoming the viewer and confirming their dish"
            )
        )
    )

    private fun orderConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = orderSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryOrderModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = sharedHostInstruction,
            generationConfig = orderConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackOrderModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = sharedHostInstruction,
            generationConfig = orderConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun streamHostReply(
        prompt: String,
        shopName: String,
        seatedCount: Int,
        likesCount: Int
    ): Flow<AiHostUiState> = flow {
        emit(AiHostUiState.Loading)
        if (!ensureFirebaseInitialized(appContext)) {
            emit(AiHostUiState.Error(missingFirebaseMessage))
            return@flow
        }
        val fullPrompt = """
            Shop: $shopName | Seated viewers: $seatedCount | Likes: $likesCount
            Request: $prompt
        """.trimIndent()

        try {
            val finalText = runWithFallback(primaryTextModel, fallbackTextModel) { model ->
                val accumulated = StringBuilder()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(AiHostUiState.Streaming(accumulated.toString()))
                    }
                }
                accumulated.toString()
            }
            if (finalText.isNotBlank()) {
                emit(AiHostUiState.Success(finalText))
            } else {
                emit(AiHostUiState.Error("Gemini returned an empty response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini host stream timed out after fallback", e)
            emit(AiHostUiState.Error("Generation timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini host stream failed", e)
            emit(AiHostUiState.Error(e.localizedMessage ?: "Failed to get AI response."))
        }
    }

    suspend fun interpretViewerOrder(viewerName: String, commentText: String): AiOrderResult {
        if (!ensureFirebaseInitialized(appContext)) {
            throw IllegalStateException(missingFirebaseMessage)
        }
        val prompt = """
            Viewer "$viewerName" commented: "$commentText"
            Choose the best matching dishId from the menu and write a fun, natural Burmese tea-shop shoutout.
        """.trimIndent()

        val jsonString = runWithFallback(primaryOrderModel, fallbackOrderModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned empty JSON.")
        }

        val json = JSONObject(jsonString)
        val dishId = json.optString("dishId", "tea")
        val shoutout = json.optString("hostShoutout", "").ifBlank {
            "$viewerName အတွက် ရပါပြီ!"
        }
        val matchedDish = DishType.menuDishes.find { it.id == dishId } ?: DishType.TEA
        return AiOrderResult(dish = matchedDish, hostShoutout = shoutout)
    }

    @OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
    private val burmeseTtsModel by lazy {
        val config = generationConfig {
            responseModalities = listOf(com.google.firebase.ai.type.ResponseModality.AUDIO)
            speechConfig = com.google.firebase.ai.type.SpeechConfig(
                voice = com.google.firebase.ai.type.Voice("Kore"),
                languageCode = "my-MM"
            )
        }
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash-tts",
            generationConfig = config
        )
    }

    private val ttsWavCache = object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean {
            return size > 30
        }
    }

    suspend fun synthesizeBurmeseSpeechWav(burmeseText: String): ByteArray? {
        val clean = burmeseText.trim()
        if (clean.isEmpty()) return null
        if (!ensureFirebaseInitialized(appContext)) return null
        synchronized(ttsWavCache) {
            ttsWavCache[clean]?.let { return it }
        }
        return try {
            val response = withTimeout(15_000L) {
                val prompt = content {
                    text(clean)
                }
                burmeseTtsModel.generateContent(prompt)
            }
            val part = response.candidates.firstOrNull()?.content?.parts?.firstOrNull()
            val wav = (part as? com.google.firebase.ai.type.InlineDataPart)?.inlineData
            if (wav != null && wav.size > 44) {
                synchronized(ttsWavCache) {
                    ttsWavCache[clean] = wav
                }
                wav
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini Burmese TTS unavailable: ${e.message}")
            null
        }
    }
}

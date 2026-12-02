package online.duolap.tetviet.data.wishes

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.HarmBlockThreshold
import com.google.firebase.ai.type.HarmCategory
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.analytics.AppCrashlytics
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gọi Gemini qua Firebase AI Logic (Gemini Developer API) để tạo lời chúc Tết Đinh Mùi 2027 cá nhân hóa.
 * Tên model được đọc qua Firebase Remote Config (`ai_wish_model_name`) với mặc định `gemini-3.5-flash-lite`
 * để dễ dàng cập nhật model mà không cần phát hành lại ứng dụng.
 */
@Singleton
class AiWishGeneratorService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val quotaManager: AiWishQuotaManager
) {
    private val generateMutex = Mutex()

    @Volatile
    private var remoteConfigInitialized = false

    private fun ensureRemoteConfigDefaults() {
        if (remoteConfigInitialized) return
        runCatching {
            val rc = Firebase.remoteConfig
            rc.setConfigSettingsAsync(
                remoteConfigSettings {
                    minimumFetchIntervalInSeconds = REMOTE_CONFIG_INTERVAL_SEC
                }
            )
            rc.setDefaultsAsync(mapOf(REMOTE_CONFIG_MODEL_KEY to DEFAULT_MODEL_NAME))
            remoteConfigInitialized = true
        }.onFailure { err ->
            Log.w(TAG, "RemoteConfig init warning: ${err.message}")
        }
    }

    private suspend fun resolveActiveModelName(): String {
        ensureRemoteConfigDefaults()
        return runCatching {
            val rc = Firebase.remoteConfig
            withTimeoutOrNull(REMOTE_CONFIG_TIMEOUT_MS) {
                rc.fetchAndActivate().await()
            }
            rc.getString(REMOTE_CONFIG_MODEL_KEY).trim().ifEmpty { DEFAULT_MODEL_NAME }
        }.getOrDefault(DEFAULT_MODEL_NAME)
    }

    suspend fun generateWishes(request: AiWishRequest): AiWishResult = withContext(Dispatchers.IO) {
        val validationError = AiWishPromptBuilder.validateCustomTexts(
            customRecipient = if (request.recipientPrompt.isNotBlank()) request.recipientPrompt else null,
            customContext = request.customContext
        )
        if (validationError != null) {
            return@withContext AiWishResult.InvalidInput(validationError)
        }

        if (!isNetworkAvailable()) {
            return@withContext AiWishResult.Error(AiErrorType.NO_INTERNET)
        }

        if (!generateMutex.tryLock()) {
            return@withContext AiWishResult.Error(AiErrorType.EMPTY_RESPONSE, "request_in_progress")
        }

        try {
            val modelName = resolveActiveModelName()
            val responseSchema = Schema.obj(
                properties = mapOf(
                    "wishes" to Schema.array(
                        items = Schema.string(description = "A complete Lunar New Year wish"),
                        description = "List of 3 distinct Lunar New Year wishes"
                    )
                )
            )

            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    temperature = 0.9f
                    maxOutputTokens = 1024
                    responseMimeType = "application/json"
                    this.responseSchema = responseSchema
                },
                safetySettings = listOf(
                    SafetySetting(HarmCategory.HARASSMENT, HarmBlockThreshold.MEDIUM_AND_ABOVE),
                    SafetySetting(HarmCategory.HATE_SPEECH, HarmBlockThreshold.MEDIUM_AND_ABOVE),
                    SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, HarmBlockThreshold.MEDIUM_AND_ABOVE),
                    SafetySetting(HarmCategory.DANGEROUS_CONTENT, HarmBlockThreshold.MEDIUM_AND_ABOVE)
                ),
                systemInstruction = content {
                    text(AiWishPromptBuilder.buildSystemInstruction(request))
                }
            )

            val prompt = AiWishPromptBuilder.buildUserPrompt(request)
            val response = withTimeoutOrNull(GENERATE_TIMEOUT_MS) {
                model.generateContent(prompt)
            } ?: return@withContext AiWishResult.Error(AiErrorType.NO_INTERNET, "timeout")

            val rawText = response.text.orEmpty()
            val wishes = AiWishPromptBuilder.parseResponse(
                rawText = rawText,
                recipientLabel = request.recipientLabel,
                toneLabel = if (request.isEnglish) request.tone.name else request.tone.promptVi,
                isCardReady = request.forCardMaker || request.tone == AiWishTone.SHORT_CARD
            )

            if (wishes.isEmpty()) {
                AppAnalytics.logEvent("ai_wish_empty_response")
                return@withContext AiWishResult.Error(AiErrorType.EMPTY_RESPONSE)
            }

            // Chỉ trừ lượt sau khi đã tạo thành công
            quotaManager.consumeOneTurnOnSuccess()
            AppAnalytics.logEvent("ai_wish_generated")
            AiWishResult.Success(wishes = wishes, modelUsed = modelName)
        } catch (e: Exception) {
            Log.e(TAG, "AI wish generation failed", e)
            AppCrashlytics.recordException(e, "AiWishGeneratorService.generateWishes")
            val errorType = classifyException(e)
            AppAnalytics.logEvent("ai_wish_error_${errorType.name.lowercase()}")
            AiWishResult.Error(errorType, e.message)
        } finally {
            generateMutex.unlock()
        }
    }

    private fun classifyException(e: Exception): AiErrorType {
        val msg = (e.message ?: "") + " " + (e.cause?.message ?: "")
        val lower = msg.lowercase()
        return when {
            lower.contains("safety") || lower.contains("blocked") -> AiErrorType.SAFETY_BLOCKED
            lower.contains("quota") || lower.contains("429") || lower.contains("resource_exhausted") ->
                AiErrorType.QUOTA_EXCEEDED
            lower.contains("permission_denied") ||
                lower.contains("not enabled") ||
                lower.contains("api has not been used") ||
                lower.contains("403") -> AiErrorType.SERVICE_NOT_CONFIGURED
            lower.contains("unable to resolve host") ||
                lower.contains("network") ||
                lower.contains("timeout") ||
                lower.contains("connect") -> AiErrorType.NO_INTERNET
            else -> AiErrorType.UNKNOWN
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val TAG = "AiWishGenerator"
        private const val REMOTE_CONFIG_MODEL_KEY = "ai_wish_model_name"
        const val DEFAULT_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val REMOTE_CONFIG_INTERVAL_SEC = 3600L
        private const val REMOTE_CONFIG_TIMEOUT_MS = 2_500L
        private const val GENERATE_TIMEOUT_MS = 25_000L
    }
}

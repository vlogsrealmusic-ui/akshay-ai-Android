package com.akshayai.assistant.network

import com.akshayai.assistant.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AssistantResponse(
    val hindiReply: String,
    val intent: String,
    val requiresConfirmation: Boolean,
    val confirmationPromptHindi: String,
    val extractedPreferences: List<String>,
    val parameters: Map<String, Any?>
)

class BackendAssistantClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun sendCommand(
        text: String,
        inputMode: String,
        personaMode: String,
        voiceGender: String,
        ownerName: String,
        voiceProfileEnrolled: Boolean,
        savedPreferences: List<String>,
        recentHistory: List<Pair<String, String>>,
        speakerVerified: Boolean,
        speakerSimilarity: Float,
        accessibilityAuthorized: Boolean
    ): Result<AssistantResponse> = withContext(Dispatchers.IO) {
        val prefsArray = JSONArray().apply { savedPreferences.forEach { put(it) } }
        val historyArray = JSONArray().apply {
            recentHistory.forEach { (role, msg) ->
                put(JSONObject().apply {
                    put("role", role)
                    put("text", msg)
                })
            }
        }

        val payload = JSONObject().apply {
            put("text", text)
            put("inputMode", inputMode)
            put("personaMode", personaMode)
            put("voiceGender", voiceGender)
            put("ownerName", ownerName)
            put("voiceProfileEnrolled", voiceProfileEnrolled)
            put("companionMemory", JSONObject().apply {
                put("preferences", prefsArray)
            })
            put("history", historyArray)
            put("speakerVerified", speakerVerified)
            put("speakerSimilarity", speakerSimilarity.toDouble())
            put("accessibilityAuthorized", accessibilityAuthorized)
        }.toString()

        val maxAttempts = 3
        var lastException: Exception? = null

        for (attempt in 1..maxAttempts) {
            try {
                val request = Request.Builder()
                    .url("${BuildConfig.BACKEND_BASE_URL}/api/assistant/command")
                    .post(payload.toRequestBody(jsonType))
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()

                    if (response.code in listOf(503, 502, 504, 429) && attempt < maxAttempts) {
                        lastException = IllegalStateException(
                            mapHttpErrorToHindi(response.code, bodyString)
                        )
                    } else if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException(mapHttpErrorToHindi(response.code, bodyString))
                        )
                    } else {
                        val json = JSONObject(bodyString)
                        val paramsJson = json.optJSONObject("parameters") ?: JSONObject()
                        val paramMap = mutableMapOf<String, Any?>()
                        paramsJson.keys().forEach { key -> paramMap[key] = paramsJson.get(key) }

                        val extractedJson = json.optJSONArray("extractedPreferences") ?: JSONArray()
                        val extractedList = mutableListOf<String>()
                        for (i in 0 until extractedJson.length()) {
                            val item = extractedJson.optString(i).trim()
                            if (item.isNotEmpty()) extractedList.add(item)
                        }

                        return@withContext Result.success(
                            AssistantResponse(
                                hindiReply = json.optString("hindiReply", "जी, मैं समझ गया।"),
                                intent = json.optString("intent", "GENERAL_CHAT"),
                                requiresConfirmation = json.optBoolean("requiresConfirmation", false),
                                confirmationPromptHindi = json.optString("confirmationPromptHindi", ""),
                                extractedPreferences = extractedList,
                                parameters = paramMap
                            )
                        )
                    }
                }
            } catch (e: IOException) {
                lastException = IllegalStateException(
                    "बैकएंड सर्वर से कनेक्शन नहीं हो सका। कृपया इंटरनेट या सर्वर URL जांचें।"
                )
            } catch (e: Exception) {
                lastException = e
                break
            }

            if (attempt < maxAttempts) {
                delay(700L * attempt)
            }
        }

        Result.failure(
            lastException ?: IllegalStateException("बैकएंड से उत्तर प्राप्त नहीं हुआ।")
        )
    }

    private fun mapHttpErrorToHindi(code: Int, bodyString: String): String {
        val serverMsg = runCatching { JSONObject(bodyString).optString("error") }.getOrNull().orEmpty()
        if (serverMsg.isNotBlank()) return serverMsg
        return when (code) {
            503 -> "AI सेवा अभी अस्थायी रूप से व्यस्त है (503)। कृपया कुछ सेकंड बाद पुनः प्रयास करें।"
            429 -> "अनुरोध सीमा (429) पूरी हो गई है। कृपया थोड़ी देर बाद प्रयास करें।"
            401, 403 -> "बैकएंड API कुंजी अमान्य या अनुपलब्ध है ($code)।"
            else -> "बैकएंड सर्वर त्रुटि ($code)।"
        }
    }
}

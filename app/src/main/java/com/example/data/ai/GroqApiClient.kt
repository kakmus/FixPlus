package com.example.data.ai

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

class MissingGroqApiKeyException(message: String) : Exception(message)

data class GroqChatTurn(
    val role: String, // "system", "user", or "assistant"
    val content: String
)

class GroqApiClient {

    companion object {
        private const val TAG = "GroqApiClient"
        private const val CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val PLACEHOLDER_KEY = "GROQ_API_KEY_DEFAULT_VALUE"
    }

    fun isApiKeyConfigured(): Boolean {
        val key = BuildConfig.GROQ_API_KEY.trim()
        return key.isNotEmpty() && key != PLACEHOLDER_KEY
    }

    suspend fun generateChatCompletion(
        modelId: String,
        turns: List<GroqChatTurn>
    ): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GROQ_API_KEY.trim()
        if (apiKey.isEmpty() || apiKey == PLACEHOLDER_KEY) {
            throw MissingGroqApiKeyException(
                "GROQ_API_KEY belum dikonfigurasi. Silakan masukkan API Key Groq di panel Secrets AI Studio, atau gunakan model Gemini."
            )
        }

        val messagesJson = JSONArray()
        turns.forEach { turn ->
            messagesJson.put(
                JSONObject().apply {
                    put("role", turn.role)
                    put("content", turn.content)
                }
            )
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("messages", messagesJson)
            put("temperature", 0.4)
            put("stream", false)
        }

        val conn = (URL(CHAT_COMPLETIONS_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }

        try {
            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
                os.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = readStream(stream)

            if (code !in 200..299) {
                throw Exception(mapErrorMessage(code, body, modelId))
            }

            val root = JSONObject(body)
            val choices = root.optJSONArray("choices")
            val firstChoice = if (choices != null && choices.length() > 0) choices.getJSONObject(0) else null
            val messageObj = firstChoice?.optJSONObject("message")
            val content = messageObj?.optString("content").orEmpty().trim()
            if (content.isBlank()) {
                throw Exception("Model Groq tidak mengembalikan teks jawaban.")
            }
            content
        } catch (e: UnknownHostException) {
            throw Exception("Tidak ada koneksi internet atau gagal menjangkau api.groq.com.")
        } catch (e: SocketTimeoutException) {
            throw Exception("Koneksi ke server Groq habis waktu (timeout). Silakan coba lagi.")
        } catch (e: Exception) {
            Log.e(TAG, "Groq API request failed", e)
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun mapErrorMessage(code: Int, body: String, modelId: String): String {
        val detail = try {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("error", "")
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            400 -> "Permintaan ke Groq tidak valid (HTTP 400): ${detail.ifBlank { body.take(150) }}"
            401 -> "GROQ_API_KEY tidak valid atau kedaluwarsa (HTTP 401). Periksa kunci di panel Secrets AI Studio."
            402, 403 -> "Akses Groq ditolak (HTTP $code): $detail"
            404 -> "Model '$modelId' tidak ditemukan di Groq API (HTTP 404). $detail"
            429 -> "Batas pemanggilan (rate limit) Groq tercapai (HTTP 429). Coba lagi beberapa saat."
            else -> "Error Groq HTTP $code: ${detail.ifBlank { body.take(150) }}"
        }
    }
}

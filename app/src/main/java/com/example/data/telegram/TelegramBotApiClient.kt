package com.example.data.telegram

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

data class TelegramBotInfo(
    val id: Long,
    val firstName: String,
    val username: String
)

data class TelegramUpdate(
    val updateId: Long,
    val chatId: Long,
    val senderDisplayName: String,
    val text: String,
    val callbackQueryId: String? = null,
    val callbackData: String? = null
)

class TelegramBotApiClient {

    companion object {
        private const val TAG = "TelegramBotApiClient"
        private const val BASE_API = "https://api.telegram.org/bot"
        private const val PLACEHOLDER_TOKEN = "TELEGRAM_BOT_TOKEN_DEFAULT_VALUE"

        fun escapeHtml(raw: String): String {
            return raw
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
        }
    }

    fun isTokenConfigured(): Boolean {
        val token = BuildConfig.TELEGRAM_BOT_TOKEN.trim().trim('"', '\'')
        return token.isNotEmpty() && token != PLACEHOLDER_TOKEN && token.contains(":")
    }

    private fun currentTokenOrThrow(): String {
        val token = BuildConfig.TELEGRAM_BOT_TOKEN.trim().trim('"', '\'')
        if (!isTokenConfigured()) {
            throw IllegalStateException(
                "TELEGRAM_BOT_TOKEN belum dikonfigurasi. Tambahkan TELEGRAM_BOT_TOKEN di panel Secrets AI Studio."
            )
        }
        return token
    }

    suspend fun getMe(): Result<TelegramBotInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val root = getRequest("getMe", readTimeoutMs = 15_000)
            val result = root.getJSONObject("result")
            TelegramBotInfo(
                id = result.optLong("id", 0L),
                firstName = result.optString("first_name", "FixPlus Bot"),
                username = result.optString("username", "")
            )
        }
    }

    suspend fun setMyCommands(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val commands = JSONArray().apply {
                put(JSONObject().apply { put("command", "start"); put("description", "Menu utama layanan pelanggan") })
                put(JSONObject().apply { put("command", "cek"); put("description", "Cek status servisan (kode SRV / no HP)") })
                put(JSONObject().apply { put("command", "estimasi"); put("description", "Estimasi biaya & waktu pengerjaan") })
                put(JSONObject().apply { put("command", "jambuka"); put("description", "Lihat jam operasional toko") })
                put(JSONObject().apply { put("command", "lokasi"); put("description", "Alamat toko, Maps & kontak WhatsApp") })
                put(JSONObject().apply { put("command", "garansi"); put("description", "Syarat & informasi garansi servis") })
                put(JSONObject().apply { put("command", "bantuan"); put("description", "Panduan lengkap perintah bot") })
            }
            val payload = JSONObject().apply {
                put("commands", commands)
            }
            postRequest("setMyCommands", payload, readTimeoutMs = 15_000)
            Unit
        }
    }

    suspend fun deleteWebhook(dropPendingUpdates: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("drop_pending_updates", dropPendingUpdates)
                }
                postRequest("deleteWebhook", payload, readTimeoutMs = 15_000)
                Unit
            }
        }

    suspend fun getUpdates(offset: Long, timeoutSeconds: Int = 20): Result<List<TelegramUpdate>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    if (offset > 0L) put("offset", offset)
                    put("timeout", timeoutSeconds)
                    put("limit", 25)
                    put(
                        "allowed_updates",
                        JSONArray().apply {
                            put("message")
                            put("callback_query")
                        }
                    )
                }
                val root = postRequest(
                    method = "getUpdates",
                    payload = payload,
                    readTimeoutMs = (timeoutSeconds + 15) * 1000
                )
                val arr = root.optJSONArray("result") ?: JSONArray()
                val updates = mutableListOf<TelegramUpdate>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val updateId = item.optLong("update_id", 0L)

                    val callback = item.optJSONObject("callback_query")
                    if (callback != null) {
                        val cbId = callback.optString("id", "")
                        val cbData = callback.optString("data", "")
                        val msg = callback.optJSONObject("message")
                        val chatId = msg?.optJSONObject("chat")?.optLong("id", 0L) ?: 0L
                        val from = callback.optJSONObject("from")
                        val name = formatSenderName(from)
                        if (chatId != 0L && cbData.isNotBlank()) {
                            updates.add(
                                TelegramUpdate(
                                    updateId = updateId,
                                    chatId = chatId,
                                    senderDisplayName = name,
                                    text = cbData,
                                    callbackQueryId = cbId,
                                    callbackData = cbData
                                )
                            )
                        }
                        continue
                    }

                    val message = item.optJSONObject("message") ?: continue
                    val chatId = message.optJSONObject("chat")?.optLong("id", 0L) ?: 0L
                    val text = message.optString("text", "").trim()
                    val from = message.optJSONObject("from")
                    val name = formatSenderName(from)
                    if (chatId != 0L && text.isNotBlank()) {
                        updates.add(
                            TelegramUpdate(
                                updateId = updateId,
                                chatId = chatId,
                                senderDisplayName = name,
                                text = text
                            )
                        )
                    }
                }
                updates
            }
        }

    suspend fun sendMessage(
        chatId: Long,
        text: String,
        parseMode: String? = "HTML",
        replyMarkup: JSONObject? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("chat_id", chatId)
                put("text", text)
                if (!parseMode.isNullOrBlank()) {
                    put("parse_mode", parseMode)
                }
                put("disable_web_page_preview", true)
                if (replyMarkup != null) {
                    put("reply_markup", replyMarkup)
                }
            }
            try {
                postRequest("sendMessage", payload, readTimeoutMs = 15_000)
            } catch (e: Exception) {
                if (!parseMode.isNullOrBlank() && e.message?.contains("parse entities", ignoreCase = true) == true) {
                    payload.remove("parse_mode")
                    postRequest("sendMessage", payload, readTimeoutMs = 15_000)
                } else {
                    throw e
                }
            }
            Unit
        }
    }

    suspend fun answerCallbackQuery(callbackQueryId: String, text: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("callback_query_id", callbackQueryId)
                    if (!text.isNullOrBlank()) put("text", text)
                }
                postRequest("answerCallbackQuery", payload, readTimeoutMs = 10_000)
                Unit
            }
        }

    private fun formatSenderName(from: JSONObject?): String {
        if (from == null) return "Pelanggan"
        val first = from.optString("first_name", "").trim()
        val last = from.optString("last_name", "").trim()
        val username = from.optString("username", "").trim()
        val full = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
        return when {
            full.isNotEmpty() && username.isNotEmpty() -> "$full (@$username)"
            full.isNotEmpty() -> full
            username.isNotEmpty() -> "@$username"
            else -> "Pelanggan"
        }
    }

    private fun getRequest(method: String, readTimeoutMs: Int): JSONObject {
        val token = currentTokenOrThrow()
        val conn = (URL("$BASE_API$token/$method").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/json")
        }
        return executeConnection(conn, method)
    }

    private fun postRequest(method: String, payload: JSONObject, readTimeoutMs: Int): JSONObject {
        val token = currentTokenOrThrow()
        val conn = (URL("$BASE_API$token/$method").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { os ->
            os.write(payload.toString().toByteArray(Charsets.UTF_8))
            os.flush()
        }
        return executeConnection(conn, method)
    }

    private fun executeConnection(conn: HttpURLConnection, method: String): JSONObject {
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = readStream(stream)
            if (body.isBlank()) {
                throw Exception("Telegram API ($method) mengembalikan respons kosong (HTTP $code).")
            }
            val json = JSONObject(body)
            val ok = json.optBoolean("ok", false)
            if (!ok || code !in 200..299) {
                val desc = json.optString("description", "HTTP $code")
                throw Exception(mapTelegramError(code, desc))
            }
            return json
        } catch (e: UnknownHostException) {
            throw Exception("Tidak dapat menghubungi server Telegram (api.telegram.org). Periksa koneksi internet.")
        } catch (e: SocketTimeoutException) {
            throw Exception("Koneksi ke Telegram ($method) habis waktu (timeout).")
        } catch (e: Exception) {
            Log.w(TAG, "Telegram API $method failed: ${e.message}")
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun mapTelegramError(code: Int, description: String): String {
        return when (code) {
            401 -> "Token Bot Telegram tidak valid (HTTP 401). Periksa TELEGRAM_BOT_TOKEN di panel Secrets AI Studio."
            404 -> "Endpoint atau token Telegram tidak ditemukan (HTTP 404). Pastikan format token benar."
            409 -> "Konflik polling Telegram (HTTP 409): Bot sedang diambil oleh instance/webhook lain."
            429 -> "Terlalu banyak permintaan ke Telegram (HTTP 429): $description"
            else -> "Telegram API error ($code): $description"
        }
    }
}

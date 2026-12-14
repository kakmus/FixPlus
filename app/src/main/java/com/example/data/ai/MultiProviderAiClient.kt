package com.example.data.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

class MissingAiApiKeyException(
    val vendor: AiVendor,
    message: String
) : Exception(message)

data class AiChatTurn(
    val role: String, // "system", "user", or "assistant"
    val content: String
)

data class AutoKeyDetectionResult(
    val vendor: AiVendor,
    val models: List<DetectedAiModel>
)

class MultiProviderAiClient {

    companion object {
        private const val TAG = "MultiProviderAiClient"
        private const val ANTHROPIC_VERSION = "2023-06-01"

        private val EXCLUDED_MODEL_SUBSTRINGS = listOf(
            "whisper",
            "distil-whisper",
            "tts",
            "playai",
            "orpheus",
            "dall-e",
            "embedding",
            "embed-",
            "omni-moderation",
            "moderation",
            "rerank",
            "sora",
            "babbage",
            "davinci",
            "llama-guard",
            "guard-",
            "transcribe",
            "realtime",
            "imagen",
            "veo"
        )
    }

    suspend fun fetchAvailableModels(
        vendor: AiVendor,
        apiKey: String,
        baseUrl: String = vendor.defaultBaseUrl
    ): List<DetectedAiModel> = withContext(Dispatchers.IO) {
        if (vendor == AiVendor.FIREBASE_GEMINI) {
            return@withContext listOf(AiProviderConfigStore.defaultBuiltInFirebaseModel)
        }

        val cleanKey = apiKey.trim()
        if (vendor.requiresApiKey && cleanKey.isEmpty()) {
            throw MissingAiApiKeyException(
                vendor = vendor,
                message = "API Key ${vendor.displayName} belum diisi."
            )
        }

        val normalizedBase = normalizeBaseUrl(vendor, baseUrl)
        if (normalizedBase.isEmpty() || (!normalizedBase.startsWith("http://") && !normalizedBase.startsWith("https://"))) {
            throw Exception("Base URL ${vendor.displayName} tidak valid (harus diawali http:// atau https://).")
        }

        when (vendor) {
            AiVendor.GEMINI_API -> fetchGeminiModels(normalizedBase, cleanKey)
            AiVendor.ANTHROPIC -> fetchAnthropicModels(normalizedBase, cleanKey)
            else -> fetchOpenAiCompatibleModels(vendor, normalizedBase, cleanKey)
        }
    }

    suspend fun detectProviderAndModelsByKey(
        rawKey: String,
        preferredVendor: AiVendor? = null,
        customBaseUrl: String = ""
    ): AutoKeyDetectionResult = withContext(Dispatchers.IO) {
        val cleanKey = rawKey.trim()
        if (preferredVendor != null && preferredVendor != AiVendor.FIREBASE_GEMINI) {
            val base = customBaseUrl.ifBlank { preferredVendor.defaultBaseUrl }
            val models = fetchAvailableModels(preferredVendor, cleanKey, base)
            return@withContext AutoKeyDetectionResult(preferredVendor, models)
        }

        if (cleanKey.isEmpty()) {
            throw Exception("Masukkan API Key terlebih dahulu atau pilih Custom URL.")
        }

        val candidates = when {
            cleanKey.startsWith("gsk_") -> listOf(AiVendor.GROQ)
            cleanKey.startsWith("AIza") -> listOf(AiVendor.GEMINI_API)
            cleanKey.startsWith("sk-ant-") -> listOf(AiVendor.ANTHROPIC)
            cleanKey.startsWith("sk-or-") -> listOf(AiVendor.OPENROUTER)
            cleanKey.startsWith("sk-proj-") -> listOf(AiVendor.OPENAI)
            cleanKey.startsWith("sk-") -> listOf(AiVendor.OPENAI, AiVendor.DEEPSEEK)
            else -> listOf(AiVendor.GROQ, AiVendor.OPENAI, AiVendor.OPENROUTER, AiVendor.DEEPSEEK, AiVendor.GEMINI_API)
        }

        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                val models = fetchAvailableModels(candidate, cleanKey, candidate.defaultBaseUrl)
                if (models.isNotEmpty()) {
                    return@withContext AutoKeyDetectionResult(candidate, models)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: Exception("Tidak dapat mendeteksi provider dari API Key ini. Pilih provider secara manual.")
    }

    suspend fun generateChatCompletion(
        vendor: AiVendor,
        apiKey: String,
        baseUrl: String = vendor.defaultBaseUrl,
        modelId: String,
        turns: List<AiChatTurn>
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (vendor.requiresApiKey && cleanKey.isEmpty()) {
            throw MissingAiApiKeyException(
                vendor = vendor,
                message = "API Key ${vendor.displayName} belum diatur. Ketuk ikon Pengaturan AI untuk memasukkan API Key, atau gunakan Firebase AI (Gemini 3.8)."
            )
        }

        val normalizedBase = normalizeBaseUrl(vendor, baseUrl)
        if (normalizedBase.isEmpty()) {
            throw Exception("Base URL untuk ${vendor.displayName} belum diisi.")
        }

        when (vendor) {
            AiVendor.GEMINI_API -> generateGeminiCompletion(normalizedBase, cleanKey, modelId, turns)
            AiVendor.ANTHROPIC -> generateAnthropicCompletion(normalizedBase, cleanKey, modelId, turns)
            AiVendor.FIREBASE_GEMINI -> throw IllegalStateException("Firebase AI ditangani langsung melalui Firebase AI SDK.")
            else -> generateOpenAiCompatibleCompletion(vendor, normalizedBase, cleanKey, modelId, turns)
        }
    }

    private fun normalizeBaseUrl(vendor: AiVendor, rawBaseUrl: String): String {
        val trimmed = rawBaseUrl.trim().ifBlank { vendor.defaultBaseUrl }.trimEnd('/')
        return trimmed
            .removeSuffix("/chat/completions")
            .removeSuffix("/models")
            .removeSuffix("/messages")
            .trimEnd('/')
    }

    private fun fetchOpenAiCompatibleModels(
        vendor: AiVendor,
        baseUrl: String,
        apiKey: String
    ): List<DetectedAiModel> {
        val url = "$baseUrl/models"
        val body = executeGet(
            urlStr = url,
            headers = buildMap {
                if (apiKey.isNotEmpty()) put("Authorization", "Bearer $apiKey")
                if (vendor == AiVendor.OPENROUTER) {
                    put("HTTP-Referer", "https://fixplus.local")
                    put("X-Title", "FixPlus POS")
                }
            },
            vendor = vendor
        )

        val itemsArray: JSONArray? = try {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("data") ?: root.optJSONArray("models")
            }
        } catch (e: Exception) {
            throw Exception("Format daftar model ${vendor.displayName} tidak dikenali: ${e.message}")
        }

        if (itemsArray == null || itemsArray.length() == 0) {
            throw Exception("Provider ${vendor.displayName} tidak mengembalikan daftar model.")
        }

        val detected = mutableListOf<DetectedAiModel>()
        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").ifBlank { obj.optString("name", "") }.trim()
            if (id.isEmpty() || !isChatCapableModel(vendor, id)) continue
            val rawName = obj.optString("name", "").trim()
            val ctx = obj.optInt("context_window", 0)
                .takeIf { it > 0 }
                ?: obj.optInt("context_length", 0).takeIf { it > 0 }
            detected.add(
                DetectedAiModel(
                    vendor = vendor,
                    modelId = id,
                    displayName = rawName.ifBlank { prettifyModelName(id) },
                    contextWindow = ctx
                )
            )
        }

        val sorted = sortDetectedModels(vendor, detected.distinctBy { it.modelId })
        if (sorted.isEmpty()) {
            throw Exception("Tidak ada model chat yang kompatibel ditemukan di ${vendor.displayName}.")
        }
        return sorted
    }

    private fun fetchGeminiModels(
        baseUrl: String,
        apiKey: String
    ): List<DetectedAiModel> {
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val url = "$baseUrl/models?key=$encodedKey&pageSize=100"
        val body = executeGet(urlStr = url, headers = emptyMap(), vendor = AiVendor.GEMINI_API)
        val root = JSONObject(body)
        val arr = root.optJSONArray("models")
            ?: throw Exception("Gemini API tidak mengembalikan daftar model.")

        val detected = mutableListOf<DetectedAiModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawName = obj.optString("name", "").trim()
            val id = rawName.removePrefix("models/").trim()
            if (id.isEmpty()) continue

            val methodsArr = obj.optJSONArray("supportedGenerationMethods")
            val supportsGenerateContent = if (methodsArr != null) {
                (0 until methodsArr.length()).any { idx ->
                    methodsArr.optString(idx) == "generateContent"
                }
            } else {
                true
            }
            if (!supportsGenerateContent || !isChatCapableModel(AiVendor.GEMINI_API, id)) continue

            val displayName = obj.optString("displayName", "").trim().ifBlank { prettifyModelName(id) }
            val inputLimit = obj.optInt("inputTokenLimit", 0).takeIf { it > 0 }
            detected.add(
                DetectedAiModel(
                    vendor = AiVendor.GEMINI_API,
                    modelId = id,
                    displayName = displayName,
                    contextWindow = inputLimit
                )
            )
        }

        val sorted = sortDetectedModels(AiVendor.GEMINI_API, detected.distinctBy { it.modelId })
        if (sorted.isEmpty()) {
            throw Exception("Tidak ada model Gemini generateContent yang tersedia untuk API Key ini.")
        }
        return sorted
    }

    private fun fetchAnthropicModels(
        baseUrl: String,
        apiKey: String
    ): List<DetectedAiModel> {
        val url = "$baseUrl/models"
        val body = executeGet(
            urlStr = url,
            headers = mapOf(
                "x-api-key" to apiKey,
                "anthropic-version" to ANTHROPIC_VERSION
            ),
            vendor = AiVendor.ANTHROPIC
        )
        val root = JSONObject(body)
        val arr = root.optJSONArray("data")
            ?: throw Exception("Anthropic API tidak mengembalikan daftar model.")

        val detected = mutableListOf<DetectedAiModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) continue
            val displayName = obj.optString("display_name", "").trim().ifBlank { prettifyModelName(id) }
            detected.add(
                DetectedAiModel(
                    vendor = AiVendor.ANTHROPIC,
                    modelId = id,
                    displayName = displayName
                )
            )
        }

        val sorted = detected.distinctBy { it.modelId }
        if (sorted.isEmpty()) {
            throw Exception("Tidak ada model Claude yang tersedia untuk API Key ini.")
        }
        return sorted
    }

    private fun generateOpenAiCompatibleCompletion(
        vendor: AiVendor,
        baseUrl: String,
        apiKey: String,
        modelId: String,
        turns: List<AiChatTurn>
    ): String {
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

        val headers = buildMap {
            if (apiKey.isNotEmpty()) put("Authorization", "Bearer $apiKey")
            if (vendor == AiVendor.OPENROUTER) {
                put("HTTP-Referer", "https://fixplus.local")
                put("X-Title", "FixPlus POS")
            }
        }

        val body = executePost(
            urlStr = "$baseUrl/chat/completions",
            headers = headers,
            payload = payload.toString(),
            vendor = vendor,
            modelId = modelId
        )

        val root = JSONObject(body)
        val choices = root.optJSONArray("choices")
        val firstChoice = if (choices != null && choices.length() > 0) choices.optJSONObject(0) else null
        val messageObj = firstChoice?.optJSONObject("message")
        val contentVal = messageObj?.opt("content")
        val content = when (contentVal) {
            is String -> contentVal.trim()
            is JSONArray -> buildString {
                for (i in 0 until contentVal.length()) {
                    val part = contentVal.optJSONObject(i)
                    val txt = part?.optString("text", "")
                    if (!txt.isNullOrBlank()) append(txt)
                }
            }.trim()
            else -> firstChoice?.optString("text", "").orEmpty().trim()
        }

        if (content.isBlank()) {
            throw Exception("Model ${vendor.shortLabel} ($modelId) tidak mengembalikan teks jawaban.")
        }
        return content
    }

    private fun generateGeminiCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        turns: List<AiChatTurn>
    ): String {
        val cleanModel = modelId.removePrefix("models/").trim()
        val encodedModel = URLEncoder.encode(cleanModel, "UTF-8").replace("%2F", "/")
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val url = "$baseUrl/models/$encodedModel:generateContent?key=$encodedKey"

        val systemTexts = turns.filter { it.role == "system" }.map { it.content.trim() }.filter { it.isNotEmpty() }
        val nonSystem = turns.filter { it.role != "system" && it.content.isNotBlank() }

        val contentsArr = JSONArray()
        var lastRole: String? = null
        val mergedTurns = mutableListOf<Pair<String, String>>()
        for (turn in nonSystem) {
            val geminiRole = if (turn.role == "assistant") "model" else "user"
            if (lastRole == geminiRole && mergedTurns.isNotEmpty()) {
                val prev = mergedTurns.removeAt(mergedTurns.lastIndex)
                mergedTurns.add(geminiRole to "${prev.second}\n\n${turn.content}")
            } else {
                mergedTurns.add(geminiRole to turn.content)
                lastRole = geminiRole
            }
        }
        if (mergedTurns.isEmpty()) {
            mergedTurns.add("user" to "Halo")
        }

        mergedTurns.forEach { (role, text) ->
            contentsArr.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }

        val payload = JSONObject().apply {
            if (systemTexts.isNotEmpty()) {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemTexts.joinToString("\n\n")))
                    )
                )
            }
            put("contents", contentsArr)
            put("generationConfig", JSONObject().put("temperature", 0.4))
        }

        val body = executePost(
            urlStr = url,
            headers = emptyMap(),
            payload = payload.toString(),
            vendor = AiVendor.GEMINI_API,
            modelId = cleanModel
        )

        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates")
        val firstCand = if (candidates != null && candidates.length() > 0) candidates.optJSONObject(0) else null
        val parts = firstCand?.optJSONObject("content")?.optJSONArray("parts")
        val reply = buildString {
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val txt = part.optString("text", "")
                    if (txt.isNotEmpty()) append(txt)
                }
            }
        }.trim()

        if (reply.isBlank()) {
            throw Exception("Model Gemini ($cleanModel) tidak mengembalikan teks jawaban.")
        }
        return reply
    }

    private fun generateAnthropicCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        turns: List<AiChatTurn>
    ): String {
        val systemText = turns.filter { it.role == "system" }
            .joinToString("\n\n") { it.content.trim() }
            .trim()
        val nonSystem = turns.filter { it.role != "system" && it.content.isNotBlank() }

        val merged = mutableListOf<Pair<String, String>>()
        for (turn in nonSystem) {
            val role = if (turn.role == "assistant") "assistant" else "user"
            if (merged.isEmpty() && role == "assistant") continue
            if (merged.isNotEmpty() && merged.last().first == role) {
                val prev = merged.removeAt(merged.lastIndex)
                merged.add(role to "${prev.second}\n\n${turn.content}")
            } else {
                merged.add(role to turn.content)
            }
        }
        if (merged.isEmpty()) {
            merged.add("user" to "Halo")
        }

        val messagesArr = JSONArray()
        merged.forEach { (role, text) ->
            messagesArr.put(
                JSONObject().apply {
                    put("role", role)
                    put("content", text)
                }
            )
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", 4096)
            put("temperature", 0.4)
            if (systemText.isNotEmpty()) put("system", systemText)
            put("messages", messagesArr)
        }

        val body = executePost(
            urlStr = "$baseUrl/messages",
            headers = mapOf(
                "x-api-key" to apiKey,
                "anthropic-version" to ANTHROPIC_VERSION
            ),
            payload = payload.toString(),
            vendor = AiVendor.ANTHROPIC,
            modelId = modelId
        )

        val root = JSONObject(body)
        val contentArr = root.optJSONArray("content")
        val reply = buildString {
            if (contentArr != null) {
                for (i in 0 until contentArr.length()) {
                    val block = contentArr.optJSONObject(i) ?: continue
                    if (block.optString("type") == "text") {
                        append(block.optString("text", ""))
                    }
                }
            }
        }.trim()

        if (reply.isBlank()) {
            throw Exception("Model Claude ($modelId) tidak mengembalikan teks jawaban.")
        }
        return reply
    }

    private fun executeGet(
        urlStr: String,
        headers: Map<String, String>,
        vendor: AiVendor
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = readStream(stream)
            if (code !in 200..299) {
                throw Exception(mapErrorMessage(vendor, code, body, ""))
            }
            body
        } catch (e: UnknownHostException) {
            throw Exception("Tidak ada koneksi internet atau gagal menjangkau server ${vendor.displayName}.")
        } catch (e: SocketTimeoutException) {
            throw Exception("Koneksi ke server ${vendor.displayName} habis waktu (timeout).")
        } catch (e: Exception) {
            Log.e(TAG, "${vendor.name} GET failed", e)
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun executePost(
        urlStr: String,
        headers: Map<String, String>,
        payload: String,
        vendor: AiVendor,
        modelId: String
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 40_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = readStream(stream)
            if (code !in 200..299) {
                throw Exception(mapErrorMessage(vendor, code, body, modelId))
            }
            body
        } catch (e: UnknownHostException) {
            throw Exception("Tidak ada koneksi internet atau gagal menjangkau server ${vendor.displayName}.")
        } catch (e: SocketTimeoutException) {
            throw Exception("Koneksi ke server ${vendor.displayName} habis waktu (timeout). Silakan coba lagi.")
        } catch (e: Exception) {
            Log.e(TAG, "${vendor.name} POST failed", e)
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun mapErrorMessage(
        vendor: AiVendor,
        code: Int,
        body: String,
        modelId: String
    ): String {
        val detail = try {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: json.optString("message", "").takeIf { it.isNotBlank() }
                ?: json.optString("error", "")
        } catch (_: Exception) {
            ""
        }
        val label = vendor.displayName
        return when (code) {
            400 -> "Permintaan ke $label tidak valid (HTTP 400): ${detail.ifBlank { body.take(150) }}"
            401, 403 -> "API Key $label tidak valid atau ditolak (HTTP $code). Periksa kunci di Pengaturan AI."
            404 -> if (modelId.isNotBlank()) {
                "Model '$modelId' tidak ditemukan di $label (HTTP 404). ${detail.ifBlank { "" }}".trim()
            } else {
                "Endpoint daftar model $label tidak ditemukan (HTTP 404)."
            }
            429 -> "Batas pemanggilan / kuota $label tercapai (HTTP 429). Coba lagi beberapa saat."
            else -> "Error $label HTTP $code: ${detail.ifBlank { body.take(150) }}"
        }
    }

    private fun isChatCapableModel(vendor: AiVendor, modelId: String): Boolean {
        val lower = modelId.lowercase()
        if (EXCLUDED_MODEL_SUBSTRINGS.any { lower.contains(it) }) return false
        if (vendor == AiVendor.OPENAI) {
            // Keep primary chat/reasoning model families
            val allowedPrefix = lower.startsWith("gpt-") ||
                lower.startsWith("chatgpt-") ||
                lower.startsWith("o1") ||
                lower.startsWith("o3") ||
                lower.startsWith("o4")
            if (!allowedPrefix) return false
            if (lower.contains("instruct")) return false
        }
        return true
    }

    private fun sortDetectedModels(vendor: AiVendor, models: List<DetectedAiModel>): List<DetectedAiModel> {
        return when (vendor) {
            AiVendor.GROQ -> models.sortedWith(
                compareBy<DetectedAiModel> {
                    when {
                        it.modelId.contains("llama-3.3-70b", ignoreCase = true) -> 0
                        it.modelId.contains("gpt-oss", ignoreCase = true) -> 1
                        it.modelId.contains("llama-3.1-8b", ignoreCase = true) -> 2
                        it.modelId.contains("qwen", ignoreCase = true) -> 3
                        else -> 4
                    }
                }.thenBy { it.displayName.lowercase() }
            )
            AiVendor.GEMINI_API -> models.sortedWith(
                compareBy<DetectedAiModel> {
                    when {
                        it.modelId.contains("2.5-flash", ignoreCase = true) -> 0
                        it.modelId.contains("2.5-pro", ignoreCase = true) -> 1
                        it.modelId.contains("3", ignoreCase = true) -> 2
                        it.modelId.contains("2.0-flash", ignoreCase = true) -> 3
                        else -> 4
                    }
                }.thenBy { it.modelId.lowercase() }
            )
            AiVendor.OPENAI -> models.sortedWith(
                compareBy<DetectedAiModel> {
                    when {
                        it.modelId.startsWith("gpt-4.1") -> 0
                        it.modelId.startsWith("gpt-4o") -> 1
                        it.modelId.startsWith("o4") || it.modelId.startsWith("o3") -> 2
                        else -> 3
                    }
                }.thenBy { it.modelId.lowercase() }
            )
            else -> models.sortedBy { it.displayName.lowercase() }
        }
    }

    private fun prettifyModelName(modelId: String): String {
        val tail = modelId.substringAfterLast('/')
        return tail
            .replace("-", " ")
            .split(" ")
            .joinToString(" ") { word ->
                if (word.length <= 3 && word.all { it.isLetter() }) word.uppercase()
                else word.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase() else c.toString() }
            }
            .trim()
            .ifBlank { modelId }
    }
}

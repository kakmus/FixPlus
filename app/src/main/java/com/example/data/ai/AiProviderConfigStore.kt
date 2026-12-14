package com.example.data.ai

import android.content.Context
import com.example.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

enum class AiVendor(
    val shortLabel: String,
    val displayName: String,
    val requiresApiKey: Boolean,
    val defaultBaseUrl: String,
    val apiKeyHint: String,
    val supportsCustomBaseUrl: Boolean = false
) {
    FIREBASE_GEMINI(
        shortLabel = "Firebase AI",
        displayName = "Firebase AI (Bawaan)",
        requiresApiKey = false,
        defaultBaseUrl = "",
        apiKeyHint = "Gratis bawaan tanpa API Key"
    ),
    GROQ(
        shortLabel = "Groq",
        displayName = "Groq",
        requiresApiKey = true,
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        apiKeyHint = "gsk_..."
    ),
    GEMINI_API(
        shortLabel = "Gemini Key",
        displayName = "Google Gemini (API Key)",
        requiresApiKey = true,
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        apiKeyHint = "AIza..."
    ),
    OPENAI(
        shortLabel = "OpenAI",
        displayName = "OpenAI",
        requiresApiKey = true,
        defaultBaseUrl = "https://api.openai.com/v1",
        apiKeyHint = "sk-..."
    ),
    ANTHROPIC(
        shortLabel = "Claude",
        displayName = "Anthropic Claude",
        requiresApiKey = true,
        defaultBaseUrl = "https://api.anthropic.com/v1",
        apiKeyHint = "sk-ant-..."
    ),
    OPENROUTER(
        shortLabel = "OpenRouter",
        displayName = "OpenRouter",
        requiresApiKey = true,
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        apiKeyHint = "sk-or-..."
    ),
    DEEPSEEK(
        shortLabel = "DeepSeek",
        displayName = "DeepSeek",
        requiresApiKey = true,
        defaultBaseUrl = "https://api.deepseek.com",
        apiKeyHint = "sk-..."
    ),
    CUSTOM_OPENAI(
        shortLabel = "Custom URL",
        displayName = "Custom (OpenAI-Compatible)",
        requiresApiKey = false,
        defaultBaseUrl = "",
        apiKeyHint = "Opsional / Bearer Key",
        supportsCustomBaseUrl = true
    );

    companion object {
        val configurableVendors: List<AiVendor>
            get() = entries.filter { it != FIREBASE_GEMINI }

        fun inferFromApiKey(rawKey: String): AiVendor? {
            val key = rawKey.trim()
            if (key.isEmpty()) return null
            return when {
                key.startsWith("gsk_") -> GROQ
                key.startsWith("AIza") -> GEMINI_API
                key.startsWith("sk-ant-") -> ANTHROPIC
                key.startsWith("sk-or-") -> OPENROUTER
                key.startsWith("sk-proj-") -> OPENAI
                key.startsWith("sk-") -> OPENAI
                else -> null
            }
        }
    }
}

data class DetectedAiModel(
    val vendor: AiVendor,
    val modelId: String,
    val displayName: String,
    val contextWindow: Int? = null,
    val isBuiltInDefault: Boolean = false
) {
    val selectionKey: String
        get() = "${vendor.name}::$modelId"
}

data class ProviderConfig(
    val vendor: AiVendor,
    val customApiKey: String = "",
    val baseUrl: String = vendor.defaultBaseUrl,
    val detectedModels: List<DetectedAiModel> = emptyList(),
    val lastDetectedAt: Long = 0L,
    val lastError: String? = null
)

object AiProviderConfigStore {
    private const val PREFS_NAME = "ai_assistant_prefs"
    private const val KEY_VENDOR_CONFIGS_JSON = "multi_provider_configs_v1"
    private const val KEY_ACTIVE_VENDOR = "active_ai_vendor_v1"
    private const val KEY_ACTIVE_MODEL_ID = "active_ai_model_id_v1"
    private const val KEY_LEGACY_PROVIDER = "selected_ai_provider"
    private const val PLACEHOLDER_GROQ_KEY = "GROQ_API_KEY_DEFAULT_VALUE"

    val defaultBuiltInFirebaseModel = DetectedAiModel(
        vendor = AiVendor.FIREBASE_GEMINI,
        modelId = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        isBuiltInDefault = true
    )

    private val defaultGroqFallbackModels = listOf(
        DetectedAiModel(
            vendor = AiVendor.GROQ,
            modelId = "llama-3.3-70b-versatile",
            displayName = "Llama 3.3 70B",
            isBuiltInDefault = true
        ),
        DetectedAiModel(
            vendor = AiVendor.GROQ,
            modelId = "llama-3.1-8b-instant",
            displayName = "Llama 3.1 8B",
            isBuiltInDefault = true
        ),
        DetectedAiModel(
            vendor = AiVendor.GROQ,
            modelId = "openai/gpt-oss-120b",
            displayName = "GPT-OSS 120B",
            isBuiltInDefault = true
        )
    )

    fun hasBuiltInGroqKey(): Boolean {
        val key = BuildConfig.GROQ_API_KEY.trim()
        return key.isNotEmpty() && key != PLACEHOLDER_GROQ_KEY
    }

    fun getBuiltInGroqKey(): String {
        val key = BuildConfig.GROQ_API_KEY.trim()
        return if (key.isNotEmpty() && key != PLACEHOLDER_GROQ_KEY) key else ""
    }

    fun loadAllConfigs(context: Context): Map<AiVendor, ProviderConfig> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_VENDOR_CONFIGS_JSON, null)
        val result = AiVendor.entries.associateWith { vendor ->
            ProviderConfig(vendor = vendor, baseUrl = vendor.defaultBaseUrl)
        }.toMutableMap()

        if (!rawJson.isNullOrBlank()) {
            try {
                val root = JSONObject(rawJson)
                for (vendor in AiVendor.entries) {
                    val obj = root.optJSONObject(vendor.name) ?: continue
                    val apiKey = obj.optString("apiKey", "")
                    val baseUrl = obj.optString("baseUrl", vendor.defaultBaseUrl)
                        .ifBlank { vendor.defaultBaseUrl }
                    val lastDetectedAt = obj.optLong("lastDetectedAt", 0L)
                    val lastError = obj.optString("lastError", "").ifBlank { null }
                    val models = parseModelsArray(vendor, obj.optJSONArray("models"))
                    result[vendor] = ProviderConfig(
                        vendor = vendor,
                        customApiKey = apiKey,
                        baseUrl = baseUrl,
                        detectedModels = models,
                        lastDetectedAt = lastDetectedAt,
                        lastError = lastError
                    )
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    fun saveAllConfigs(context: Context, configs: Map<AiVendor, ProviderConfig>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = JSONObject()
        configs.values.forEach { cfg ->
            if (cfg.vendor == AiVendor.FIREBASE_GEMINI) return@forEach
            val modelsArr = JSONArray()
            cfg.detectedModels.forEach { m ->
                modelsArr.put(
                    JSONObject().apply {
                        put("id", m.modelId)
                        put("name", m.displayName)
                        if (m.contextWindow != null) put("contextWindow", m.contextWindow)
                        put("builtIn", m.isBuiltInDefault)
                    }
                )
            }
            root.put(
                cfg.vendor.name,
                JSONObject().apply {
                    put("apiKey", cfg.customApiKey)
                    put("baseUrl", cfg.baseUrl)
                    put("lastDetectedAt", cfg.lastDetectedAt)
                    put("lastError", cfg.lastError ?: "")
                    put("models", modelsArr)
                }
            )
        }
        prefs.edit().putString(KEY_VENDOR_CONFIGS_JSON, root.toString()).apply()
    }

    fun saveVendorConfig(context: Context, config: ProviderConfig) {
        val all = loadAllConfigs(context).toMutableMap()
        all[config.vendor] = config
        saveAllConfigs(context, all)
    }

    fun getEffectiveApiKey(config: ProviderConfig): String {
        val custom = config.customApiKey.trim()
        if (custom.isNotEmpty()) return custom
        return if (config.vendor == AiVendor.GROQ) getBuiltInGroqKey() else ""
    }

    fun getEffectiveApiKey(context: Context, vendor: AiVendor): String {
        val cfg = loadAllConfigs(context)[vendor] ?: ProviderConfig(vendor)
        return getEffectiveApiKey(cfg)
    }

    fun isVendorReady(config: ProviderConfig): Boolean {
        return when (config.vendor) {
            AiVendor.FIREBASE_GEMINI -> true
            AiVendor.CUSTOM_OPENAI -> config.baseUrl.trim().isNotEmpty()
            else -> getEffectiveApiKey(config).isNotEmpty()
        }
    }

    fun buildAvailableModels(configs: Map<AiVendor, ProviderConfig>): List<DetectedAiModel> {
        val list = mutableListOf<DetectedAiModel>()
        // Always include Firebase AI built-in Gemini
        list.add(defaultBuiltInFirebaseModel)

        AiVendor.configurableVendors.forEach { vendor ->
            val cfg = configs[vendor] ?: return@forEach
            val ready = isVendorReady(cfg)
            if (cfg.detectedModels.isNotEmpty()) {
                list.addAll(cfg.detectedModels)
            } else if (vendor == AiVendor.GROQ && ready) {
                list.addAll(defaultGroqFallbackModels)
            }
        }
        return list.distinctBy { it.selectionKey }
    }

    fun loadActiveSelection(context: Context): Pair<AiVendor, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedVendorName = prefs.getString(KEY_ACTIVE_VENDOR, null)
        val savedModelId = prefs.getString(KEY_ACTIVE_MODEL_ID, null)
        if (!savedVendorName.isNullOrBlank() && !savedModelId.isNullOrBlank()) {
            val vendor = AiVendor.entries.find { it.name == savedVendorName }
            if (vendor != null) {
                return vendor to savedModelId
            }
        }

        // Legacy migration (clean up deprecated key after resolving)
        val legacyName = prefs.getString(KEY_LEGACY_PROVIDER, null)
        if (!legacyName.isNullOrBlank()) {
            val migrated: Pair<AiVendor, String>? = when (legacyName) {
                "GROQ_LLAMA_70B" -> AiVendor.GROQ to "llama-3.3-70b-versatile"
                "GROQ_LLAMA_8B" -> AiVendor.GROQ to "llama-3.1-8b-instant"
                "GROQ_GPT_OSS" -> AiVendor.GROQ to "openai/gpt-oss-120b"
                "GEMINI" -> AiVendor.FIREBASE_GEMINI to defaultBuiltInFirebaseModel.modelId
                else -> null
            }
            if (migrated != null) {
                saveActiveSelection(context, migrated.first, migrated.second)
                return migrated
            } else {
                prefs.edit().remove(KEY_LEGACY_PROVIDER).apply()
            }
        }

        // Default selection: Groq if configured, else Firebase AI
        val configs = loadAllConfigs(context)
        val groqCfg = configs[AiVendor.GROQ]
        if (groqCfg != null && isVendorReady(groqCfg)) {
            val firstGroq = groqCfg.detectedModels.firstOrNull()?.modelId ?: "llama-3.3-70b-versatile"
            return AiVendor.GROQ to firstGroq
        }
        val firstConfigured = AiVendor.configurableVendors.firstNotNullOfOrNull { vendor ->
            val cfg = configs[vendor]
            if (cfg != null && isVendorReady(cfg) && cfg.detectedModels.isNotEmpty()) {
                vendor to cfg.detectedModels.first().modelId
            } else {
                null
            }
        }
        return firstConfigured ?: (AiVendor.FIREBASE_GEMINI to defaultBuiltInFirebaseModel.modelId)
    }

    fun saveActiveSelection(context: Context, vendor: AiVendor, modelId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ACTIVE_VENDOR, vendor.name)
            .putString(KEY_ACTIVE_MODEL_ID, modelId)
            .remove(KEY_LEGACY_PROVIDER)
            .apply()
    }

    private fun parseModelsArray(vendor: AiVendor, arr: JSONArray?): List<DetectedAiModel> {
        if (arr == null) return emptyList()
        val list = mutableListOf<DetectedAiModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) continue
            val name = obj.optString("name", id).ifBlank { id }
            val ctx = if (obj.has("contextWindow")) obj.optInt("contextWindow").takeIf { it > 0 } else null
            val builtIn = obj.optBoolean("builtIn", false)
            list.add(
                DetectedAiModel(
                    vendor = vendor,
                    modelId = id,
                    displayName = name,
                    contextWindow = ctx,
                    isBuiltInDefault = builtIn
                )
            )
        }
        return list
    }
}

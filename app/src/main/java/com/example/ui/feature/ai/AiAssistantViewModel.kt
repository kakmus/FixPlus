package com.example.ui.feature.ai

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppRepository
import com.example.data.RoomAppRepository
import com.example.data.ai.AiChatTurn
import com.example.data.ai.AiNoteActionParser
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiVendor
import com.example.data.ai.DatabaseAiContextBuilder
import com.example.data.ai.DatabaseSnapshotSummary
import com.example.data.ai.DetectedAiModel
import com.example.data.ai.MissingAiApiKeyException
import com.example.data.ai.MultiProviderAiClient
import com.example.data.ai.ProviderConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "AiAssistantViewModel"
private const val MAX_CHAT_MESSAGES = 60
private const val MESSAGE_RETENTION_MS = 24L * 60 * 60 * 1000

enum class AiProvider(
    val shortName: String,
    val modelId: String,
    val engineLabel: String,
    val isGroq: Boolean
) {
    GROQ_LLAMA_70B("Llama 3.3 70B", "llama-3.3-70b-versatile", "Groq", true),
    GROQ_LLAMA_8B("Llama 3.1 8B", "llama-3.1-8b-instant", "Groq Cepat", true),
    GROQ_GPT_OSS("GPT-OSS 120B", "openai/gpt-oss-120b", "Groq Pro", true),
    GEMINI("Gemini 3.8", "gemini-3.8-flash", "Firebase AI", false)
}

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val isFromUser: Boolean,
    val providerLabel: String? = null,
    val appliedActions: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

sealed interface AiState {
    data object Idle : AiState
    data object Loading : AiState
    data class Streaming(val currentText: String) : AiState
    data object Success : AiState
    data class Error(
        val message: String,
        val isMissingKeyError: Boolean = false
    ) : AiState
}

class AiAssistantViewModel(
    application: Application,
    private val repository: AppRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = RoomAppRepository(AppDatabase.getDatabase(application).appDao())
    )

    private val appContext = application.applicationContext
    private val multiClient = MultiProviderAiClient()
    private val dbContextBuilder = DatabaseAiContextBuilder(repository)

    // Lazy initialization of Firebase AI Logic model with latest supported gemini-3.8-flash
    private val generativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash"
        )
    }

    private val _providerConfigs = MutableStateFlow(AiProviderConfigStore.loadAllConfigs(appContext))
    val providerConfigs: StateFlow<Map<AiVendor, ProviderConfig>> = _providerConfigs.asStateFlow()

    private val _availableModels = MutableStateFlow(
        AiProviderConfigStore.buildAvailableModels(_providerConfigs.value)
    )
    val availableModels: StateFlow<List<DetectedAiModel>> = _availableModels.asStateFlow()

    private val _selectedModel = MutableStateFlow(resolveInitialSelectedModel())
    val selectedModel: StateFlow<DetectedAiModel> = _selectedModel.asStateFlow()

    private val _isDetectingModels = MutableStateFlow(false)
    val isDetectingModels: StateFlow<Boolean> = _isDetectingModels.asStateFlow()

    private val _detectingVendor = MutableStateFlow<AiVendor?>(null)
    val detectingVendor: StateFlow<AiVendor?> = _detectingVendor.asStateFlow()

    private val _detectionFeedback = MutableStateFlow<String?>(null)
    val detectionFeedback: StateFlow<String?> = _detectionFeedback.asStateFlow()

    private val _dbSummary = MutableStateFlow<DatabaseSnapshotSummary?>(null)
    val dbSummary: StateFlow<DatabaseSnapshotSummary?> = _dbSummary.asStateFlow()

    val configuredVendorsCount: Int
        get() = AiVendor.configurableVendors.count { vendor ->
            val cfg = _providerConfigs.value[vendor]
            cfg != null && AiProviderConfigStore.isVendorReady(cfg)
        }

    private val _messages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                text = "Halo! Saya Asisten AI FixPlus yang terhubung langsung dengan database aplikasi (Tiket Servis, Stok Sparepart, Omset & Piutang Kasir, Pelanggan, Teknisi, Pre-Order, Ajuan Barang, serta Catatan & Pengingat).\n\nAnda dapat bertanya data toko secara real-time, diagnosa HP, atau menambahkan API Key AI custom (Groq, Gemini, OpenAI, Claude, OpenRouter, DeepSeek, Custom URL) lewat ikon Pengaturan di kanan atas.",
                isFromUser = false,
                providerLabel = "Asisten FixPlus • Multi-Provider AI"
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _aiState = MutableStateFlow<AiState>(AiState.Idle)
    val aiState: StateFlow<AiState> = _aiState.asStateFlow()

    private var lastPromptText: String? = null

    init {
        refreshDatabaseSummary()
        autoDetectMissingModelsInBackground()
    }

    private fun resolveInitialSelectedModel(): DetectedAiModel {
        val (savedVendor, savedModelId) = AiProviderConfigStore.loadActiveSelection(appContext)
        val available = AiProviderConfigStore.buildAvailableModels(_providerConfigs.value)
        return available.find { it.vendor == savedVendor && it.modelId == savedModelId }
            ?: DetectedAiModel(
                vendor = savedVendor,
                modelId = savedModelId,
                displayName = savedModelId
            ).takeIf { savedVendor != AiVendor.FIREBASE_GEMINI }
            ?: AiProviderConfigStore.defaultBuiltInFirebaseModel
    }

    private fun autoDetectMissingModelsInBackground() {
        viewModelScope.launch {
            val currentConfigs = _providerConfigs.value
            val needsScan = AiVendor.configurableVendors.filter { vendor ->
                val cfg = currentConfigs[vendor] ?: return@filter false
                AiProviderConfigStore.isVendorReady(cfg) && cfg.detectedModels.isEmpty() && cfg.lastDetectedAt == 0L
            }
            if (needsScan.isNotEmpty()) {
                detectModelsForVendors(needsScan, silent = true)
            }
        }
    }

    fun refreshDatabaseSummary() {
        pruneOldInMemoryMessages()
        viewModelScope.launch {
            try {
                _dbSummary.value = dbContextBuilder.getQuickSummary()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to refresh DB summary", e)
            }
        }
    }

    fun pruneOldInMemoryMessages(): Int {
        val current = _messages.value
        if (current.size <= 1) return 0
        val welcome = current.first()
        val cutoff = System.currentTimeMillis() - MESSAGE_RETENTION_MS
        val retained = current
            .drop(1)
            .filter { it.timestamp >= cutoff }
            .takeLast(MAX_CHAT_MESSAGES)
        val removed = (current.size - 1) - retained.size
        if (removed > 0) {
            _messages.value = listOf(welcome) + retained
        }
        return removed
    }

    fun selectModel(model: DetectedAiModel) {
        _selectedModel.value = model
        AiProviderConfigStore.saveActiveSelection(appContext, model.vendor, model.modelId)
        if (_aiState.value is AiState.Error) {
            _aiState.value = AiState.Idle
        }
    }

    fun selectBuiltinGemini() {
        selectModel(AiProviderConfigStore.defaultBuiltInFirebaseModel)
    }

    fun clearDetectionFeedback() {
        _detectionFeedback.value = null
    }

    fun saveProviderAndDetectModels(
        preferredVendor: AiVendor?,
        rawApiKey: String,
        rawBaseUrl: String,
        manualModelId: String = ""
    ) {
        viewModelScope.launch {
            _isDetectingModels.value = true
            _detectingVendor.value = preferredVendor
            _detectionFeedback.value = null

            val cleanKey = rawApiKey.trim()
            val cleanBaseUrl = rawBaseUrl.trim()
            val cleanManualId = manualModelId.trim()

            try {
                if (preferredVendor == null) {
                    // Smart auto-detection based on API key
                    val detected = multiClient.detectProviderAndModelsByKey(
                        rawKey = cleanKey,
                        preferredVendor = null,
                        customBaseUrl = cleanBaseUrl
                    )
                    val targetVendor = detected.vendor
                    val finalModels = mergeManualModel(targetVendor, detected.models, cleanManualId)
                    val newCfg = ProviderConfig(
                        vendor = targetVendor,
                        customApiKey = cleanKey,
                        baseUrl = cleanBaseUrl.ifBlank { targetVendor.defaultBaseUrl },
                        detectedModels = finalModels,
                        lastDetectedAt = System.currentTimeMillis(),
                        lastError = null
                    )
                    persistAndRefreshConfig(newCfg, autoSelectFirst = true)
                    _detectionFeedback.value =
                        "Terdeteksi provider ${targetVendor.displayName} (${finalModels.size} model tersedia)."
                } else {
                    val existing = _providerConfigs.value[preferredVendor] ?: ProviderConfig(preferredVendor)
                    val effectiveBase = cleanBaseUrl.ifBlank { preferredVendor.defaultBaseUrl }
                    val effectiveKey = cleanKey.ifBlank {
                        if (preferredVendor == AiVendor.GROQ && existing.customApiKey.isBlank()) {
                            AiProviderConfigStore.getBuiltInGroqKey()
                        } else {
                            ""
                        }
                    }

                    // Persist entered key & baseUrl right away
                    val baseCfg = existing.copy(
                        customApiKey = cleanKey,
                        baseUrl = effectiveBase
                    )
                    persistAndRefreshConfig(baseCfg, autoSelectFirst = false)

                    if (preferredVendor.requiresApiKey && effectiveKey.isEmpty()) {
                        if (cleanManualId.isNotEmpty()) {
                            val manualList = listOf(
                                DetectedAiModel(preferredVendor, cleanManualId, cleanManualId)
                            )
                            persistAndRefreshConfig(
                                baseCfg.copy(detectedModels = manualList, lastError = "API Key belum diisi"),
                                autoSelectFirst = false
                            )
                        }
                        _detectionFeedback.value = "API Key ${preferredVendor.displayName} dikosongkan."
                        return@launch
                    }

                    try {
                        val fetched = multiClient.fetchAvailableModels(
                            vendor = preferredVendor,
                            apiKey = effectiveKey,
                            baseUrl = effectiveBase
                        )
                        val finalModels = mergeManualModel(preferredVendor, fetched, cleanManualId)
                        val updatedCfg = baseCfg.copy(
                            detectedModels = finalModels,
                            lastDetectedAt = System.currentTimeMillis(),
                            lastError = null
                        )
                        persistAndRefreshConfig(updatedCfg, autoSelectFirst = true, preferModelId = cleanManualId.ifBlank { null })
                        _detectionFeedback.value =
                            "Berhasil mendeteksi ${finalModels.size} model dari ${preferredVendor.displayName}."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = e.localizedMessage ?: "Gagal mendeteksi model ${preferredVendor.displayName}."
                        if (cleanManualId.isNotEmpty()) {
                            val fallbackList = mergeManualModel(preferredVendor, existing.detectedModels, cleanManualId)
                            val updatedCfg = baseCfg.copy(
                                detectedModels = fallbackList,
                                lastError = msg
                            )
                            persistAndRefreshConfig(updatedCfg, autoSelectFirst = true, preferModelId = cleanManualId)
                            _detectionFeedback.value =
                                "Model manual '$cleanManualId' disimpan, namun deteksi otomatis gagal: $msg"
                        } else {
                            val updatedCfg = baseCfg.copy(lastError = msg)
                            persistAndRefreshConfig(updatedCfg, autoSelectFirst = false)
                            _detectionFeedback.value = msg
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detectionFeedback.value = e.localizedMessage ?: "Gagal mendeteksi provider & model."
            } finally {
                _isDetectingModels.value = false
                _detectingVendor.value = null
            }
        }
    }

    fun detectModelsForAllConfiguredProviders() {
        viewModelScope.launch {
            val currentConfigs = _providerConfigs.value
            val readyVendors = AiVendor.configurableVendors.filter { vendor ->
                val cfg = currentConfigs[vendor] ?: return@filter false
                AiProviderConfigStore.isVendorReady(cfg)
            }
            if (readyVendors.isEmpty()) {
                _detectionFeedback.value =
                    "Belum ada provider dengan API Key atau Custom URL yang siap dideteksi."
                return@launch
            }
            detectModelsForVendors(readyVendors, silent = false)
        }
    }

    fun clearProviderConfig(vendor: AiVendor) {
        if (vendor == AiVendor.FIREBASE_GEMINI) return
        val cleared = ProviderConfig(
            vendor = vendor,
            customApiKey = "",
            baseUrl = vendor.defaultBaseUrl,
            detectedModels = emptyList(),
            lastDetectedAt = 0L,
            lastError = null
        )
        persistAndRefreshConfig(cleared, autoSelectFirst = false)

        if (_selectedModel.value.vendor == vendor) {
            val stillAvailable = _availableModels.value.find {
                it.vendor == vendor && it.modelId == _selectedModel.value.modelId
            }
            if (stillAvailable == null) {
                selectBuiltinGemini()
            }
        }
        _detectionFeedback.value = "Konfigurasi custom ${vendor.displayName} dihapus."
    }

    private suspend fun detectModelsForVendors(vendors: List<AiVendor>, silent: Boolean) {
        if (!silent) {
            _isDetectingModels.value = true
            _detectionFeedback.value = null
        }
        try {
            val snapshotConfigs = _providerConfigs.value
            val results = coroutineScope {
                vendors.map { vendor ->
                    async {
                        val cfg = snapshotConfigs[vendor] ?: ProviderConfig(vendor)
                        val key = AiProviderConfigStore.getEffectiveApiKey(cfg)
                        val base = cfg.baseUrl.ifBlank { vendor.defaultBaseUrl }
                        try {
                            val detected = multiClient.fetchAvailableModels(vendor, key, base)
                            cfg.copy(
                                detectedModels = detected,
                                lastDetectedAt = System.currentTimeMillis(),
                                lastError = null
                            ) to true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            cfg.copy(
                                lastError = e.localizedMessage ?: "Gagal deteksi model"
                            ) to false
                        }
                    }
                }.awaitAll()
            }

            val updatedMap = _providerConfigs.value.toMutableMap()
            var successProviders = 0
            var totalModels = 0
            results.forEach { (cfg, ok) ->
                updatedMap[cfg.vendor] = cfg
                if (ok) {
                    successProviders++
                    totalModels += cfg.detectedModels.size
                }
            }
            AiProviderConfigStore.saveAllConfigs(appContext, updatedMap)
            _providerConfigs.value = updatedMap
            _availableModels.value = AiProviderConfigStore.buildAvailableModels(updatedMap)
            ensureValidSelectedModel()

            if (!silent) {
                _detectionFeedback.value = if (successProviders > 0) {
                    "Deteksi selesai: $totalModels model ditemukan dari $successProviders/${vendors.size} provider aktif."
                } else {
                    "Tidak ada model baru yang terdeteksi. Periksa koneksi internet atau API Key Anda."
                }
            }
        } finally {
            if (!silent) {
                _isDetectingModels.value = false
                _detectingVendor.value = null
            }
        }
    }

    private fun persistAndRefreshConfig(
        config: ProviderConfig,
        autoSelectFirst: Boolean,
        preferModelId: String? = null
    ) {
        val updated = _providerConfigs.value.toMutableMap()
        updated[config.vendor] = config
        AiProviderConfigStore.saveAllConfigs(appContext, updated)
        _providerConfigs.value = updated
        val rebuilt = AiProviderConfigStore.buildAvailableModels(updated)
        _availableModels.value = rebuilt

        if (autoSelectFirst) {
            val target = preferModelId?.let { id ->
                rebuilt.find { it.vendor == config.vendor && it.modelId == id }
            } ?: rebuilt.firstOrNull { it.vendor == config.vendor }
            if (target != null) {
                selectModel(target)
                return
            }
        }
        ensureValidSelectedModel()
    }

    private fun ensureValidSelectedModel() {
        val current = _selectedModel.value
        val available = _availableModels.value
        val matched = available.find { it.selectionKey == current.selectionKey }
        if (matched != null) {
            _selectedModel.value = matched
        } else {
            val sameVendor = available.firstOrNull { it.vendor == current.vendor }
            if (sameVendor != null) {
                selectModel(sameVendor)
            } else {
                selectBuiltinGemini()
            }
        }
    }

    private fun mergeManualModel(
        vendor: AiVendor,
        models: List<DetectedAiModel>,
        manualModelId: String
    ): List<DetectedAiModel> {
        if (manualModelId.isBlank()) return models
        if (models.any { it.modelId.equals(manualModelId, ignoreCase = true) }) return models
        return listOf(
            DetectedAiModel(
                vendor = vendor,
                modelId = manualModelId,
                displayName = manualModelId
            )
        ) + models
    }

    fun retryLastMessage() {
        val prompt = lastPromptText ?: return
        executePrompt(prompt, addUserBubble = false)
    }

    fun sendMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        lastPromptText = trimmed
        executePrompt(trimmed, addUserBubble = true)
    }

    private fun executePrompt(trimmed: String, addUserBubble: Boolean) {
        pruneOldInMemoryMessages()
        if (addUserBubble) {
            val userMsg = ChatMessage(text = trimmed, isFromUser = true)
            _messages.value = _messages.value + userMsg
        }

        val activeModel = _selectedModel.value
        val vendor = activeModel.vendor
        val vendorConfig = _providerConfigs.value[vendor] ?: ProviderConfig(vendor)

        viewModelScope.launch {
            _aiState.value = AiState.Loading

            try {
                val dbSnapshot = dbContextBuilder.buildContextSnapshot(trimmed)
                refreshDatabaseSummary()
                val systemPrompt = buildSystemContextPrompt(dbSnapshot)

                val replyText = if (vendor == AiVendor.FIREBASE_GEMINI) {
                    val fullPrompt = "$systemPrompt\n\nPertanyaan teknisi/pengguna: $trimmed"
                    val modelInstance = if (activeModel.modelId == "gemini-3.8-flash") {
                        generativeModel
                    } else {
                        Firebase.ai.generativeModel(modelName = activeModel.modelId)
                    }
                    val response = withTimeout(35_000L) {
                        modelInstance.generateContent(fullPrompt)
                    }
                    response.text.orEmpty().trim()
                } else {
                    val historyTurns = _messages.value
                        .drop(1) // Skip initial static welcome message
                        .takeLast(8)
                        .map { msg ->
                            AiChatTurn(
                                role = if (msg.isFromUser) "user" else "assistant",
                                content = msg.text
                            )
                        }
                    val turns = buildList {
                        add(AiChatTurn(role = "system", content = systemPrompt))
                        if (historyTurns.isEmpty() || historyTurns.last().content != trimmed) {
                            addAll(historyTurns)
                            add(AiChatTurn(role = "user", content = trimmed))
                        } else {
                            addAll(historyTurns)
                        }
                    }

                    val effectiveKey = AiProviderConfigStore.getEffectiveApiKey(vendorConfig)
                    withTimeout(45_000L) {
                        multiClient.generateChatCompletion(
                            vendor = vendor,
                            apiKey = effectiveKey,
                            baseUrl = vendorConfig.baseUrl,
                            modelId = activeModel.modelId,
                            turns = turns
                        )
                    }
                }

                if (replyText.isNotBlank()) {
                    val outcome = AiNoteActionParser.processAndExecute(
                        rawReply = replyText,
                        repository = repository,
                        context = getApplication(),
                        createdBy = "AI (${activeModel.displayName})"
                    )
                    if (outcome.appliedSummaries.isNotEmpty()) {
                        refreshDatabaseSummary()
                    }
                    val displayText = outcome.cleanReplyText.ifBlank {
                        outcome.appliedSummaries.joinToString(separator = "\n")
                    }
                    _messages.value = _messages.value + ChatMessage(
                        text = displayText,
                        isFromUser = false,
                        providerLabel = "${vendor.shortLabel} • ${activeModel.displayName} • DB",
                        appliedActions = outcome.appliedSummaries
                    )
                    _aiState.value = AiState.Success
                } else {
                    _aiState.value = AiState.Error("Model AI tidak menghasilkan respon teks. Silakan coba lagi.")
                }
            } catch (e: MissingAiApiKeyException) {
                Log.w(TAG, "Missing API Key for ${e.vendor.name}: ${e.message}")
                _aiState.value = AiState.Error(
                    message = e.message ?: "API Key ${e.vendor.displayName} belum diatur.",
                    isMissingKeyError = true
                )
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "AI generation request timed out: ${e.message}")
                _aiState.value = AiState.Error("Waktu respon AI habis (koneksi lambat atau server sibuk). Silakan periksa koneksi dan ketuk 'Coba Lagi'.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI generation failed", e)
                val msg = e.localizedMessage ?: "Terjadi kesalahan saat menghubungi layanan AI."
                _aiState.value = AiState.Error(msg)
            }
        }
    }

    fun diagnoseRepair(deviceModel: String, damageDescription: String) {
        val prompt = "Diagnosa Servis HP:\nTipe/Model Unit: $deviceModel\nGejala/Kerusakan: $damageDescription\n\nMohon berikan analisa kemungkinan komponen yang rusak (jalur/IC/fleksibel/baterai/layar), langkah-langkah pengecekan avometer/power supply, estimasi harga jasa wajar, serta cek apakah ada stok sparepart terkait di database toko."
        sendMessage(prompt)
    }

    fun generateWhatsAppNotice(customerName: String, deviceModel: String, status: String, cost: Double, notes: String) {
        val prompt = "Buat teks pesan WhatsApp resmi & sopan untuk pelanggan servis HP dengan rincian berikut:\nNama Pelanggan: $customerName\nUnit: $deviceModel\nStatus: $status\nBiaya: Rp ${String.format(java.util.Locale.US, "%,.0f", cost)}\nCatatan tambahan: $notes\n\nBuat dalam bahasa Indonesia yang ramah, jelas, rapi dengan emoji yang relevan."
        sendMessage(prompt)
    }

    fun analyzeStorePerformance() {
        sendMessage(
            "Tolong analisa performa toko FixPlus berdasarkan data database saat ini: ringkas omset (hari ini, minggu ini, bulan ini), piutang/invoice yang belum lunas, antrian servis aktif & beban kerja teknisi, daftar sparepart stok kritis beserta estimasi modal restock, serta rekomendasi prioritas tindakan."
        )
    }

    fun clearMessages() {
        val active = _selectedModel.value
        _messages.value = listOf(
            ChatMessage(
                text = "Riwayat percakapan telah dibersihkan. Database toko tetap terhubung—silakan tanyakan stok sparepart, status servis pelanggan, omset/piutang kasir, atau diagnosa HP.",
                isFromUser = false,
                providerLabel = "${active.vendor.shortLabel} • ${active.displayName} • DB Terhubung"
            )
        )
        _aiState.value = AiState.Idle
        refreshDatabaseSummary()
    }

    private fun buildSystemContextPrompt(databaseSnapshot: String): String {
        val noteActionProtocol = AiNoteActionParser.buildProtocolInstructions()
        return """
            Anda adalah 'FixPlus AI Assistant', asisten cerdas khusus untuk teknisi servis HP dan pemilik toko servis HP/POS FixPlus di Indonesia.
            Anda memiliki akses baca & kelola catatan/pengingat secara langsung (real-time) ke database aplikasi FixPlus di bawah ini.

            ATURAN PENTING PENGGUNAAN DATABASE:
            1. Gunakan data dalam bagian SNAPSHOT DATABASE REAL-TIME FIXPLUS sebagai sumber kebenaran mutlak untuk menjawab pertanyaan tentang toko, stok sparepart, tiket servis, pelanggan, teknisi, transaksi/omset, piutang/DP, pre-order, ajuan barang, katalog jasa, serta catatan & pengingat.
            2. JANGAN pernah mengarang atau menebak angka, nama pelanggan, nomor servis, SKU, stok, catatan, atau nominal uang yang tidak ada di snapshot.
            3. Jika data yang ditanyakan belum tercatat atau jumlahnya 0, sampaikan dengan jujur bahwa data tersebut belum ditemukan / masih kosong di database saat ini.
            4. Jika teknisi menanyakan diagnosa kerusakan HP, berikan:
               - Analisa kemungkinan penyebab (misal: short vbat, IC Power, LCD fleksibel, software bootloop).
               - Langkah troubleshooting terstruktur (cek arus ampere power supply, ukur hambatan, cek jalur).
               - Jika ada sparepart relevan di database stok, sebutkan ketersediaan stok, rak, dan harganya.
            5. Jawab dalam bahasa Indonesia yang ramah, ringkas, rapi (gunakan poin/bullet bila perlu), dan mudah dibaca di layar HP.

            $noteActionProtocol

            $databaseSnapshot
        """.trimIndent()
    }
}

package com.example.ui.feature.ai

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppRepository
import com.example.data.RoomAppRepository
import com.example.data.ai.AiNoteActionParser
import com.example.data.ai.DatabaseAiContextBuilder
import com.example.data.ai.DatabaseSnapshotSummary
import com.example.data.ai.GroqApiClient
import com.example.data.ai.GroqChatTurn
import com.example.data.ai.MissingGroqApiKeyException
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "AiAssistantViewModel"
private const val PREFS_NAME = "ai_assistant_prefs"
private const val KEY_SELECTED_PROVIDER = "selected_ai_provider"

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

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val groqClient = GroqApiClient()
    private val dbContextBuilder = DatabaseAiContextBuilder(repository)

    // Lazy initialization of Firebase AI Logic model with latest supported gemini-3.8-flash
    private val generativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash"
        )
    }

    private val _selectedProvider = MutableStateFlow(loadSavedProvider())
    val selectedProvider: StateFlow<AiProvider> = _selectedProvider.asStateFlow()

    private val _dbSummary = MutableStateFlow<DatabaseSnapshotSummary?>(null)
    val dbSummary: StateFlow<DatabaseSnapshotSummary?> = _dbSummary.asStateFlow()

    val isGroqConfigured: Boolean
        get() = groqClient.isApiKeyConfigured()

    private val _messages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                text = "Halo! Saya Asisten AI FixPlus yang terhubung langsung dengan database aplikasi (Tiket Servis, Stok Sparepart, Omset & Piutang Kasir, Pelanggan, Teknisi, Pre-Order, Ajuan Barang, serta Catatan & Pengingat).\n\nAnda dapat bertanya data toko secara real-time, diagnosa HP, atau memerintah langsung seperti: \"Ingatkan saya besok jam 09:00 cek stok LCD Samsung\".",
                isFromUser = false,
                providerLabel = "Asisten FixPlus • DB & Pengingat Aktif"
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _aiState = MutableStateFlow<AiState>(AiState.Idle)
    val aiState: StateFlow<AiState> = _aiState.asStateFlow()

    private var lastPromptText: String? = null

    init {
        refreshDatabaseSummary()
    }

    fun refreshDatabaseSummary() {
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

    private fun loadSavedProvider(): AiProvider {
        val savedName = prefs.getString(KEY_SELECTED_PROVIDER, null)
        return AiProvider.entries.find { it.name == savedName } ?: AiProvider.GROQ_LLAMA_70B
    }

    fun selectProvider(provider: AiProvider) {
        _selectedProvider.value = provider
        prefs.edit().putString(KEY_SELECTED_PROVIDER, provider.name).apply()
        if (_aiState.value is AiState.Error) {
            _aiState.value = AiState.Idle
        }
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
        if (addUserBubble) {
            val userMsg = ChatMessage(text = trimmed, isFromUser = true)
            _messages.value = _messages.value + userMsg
        }

        val provider = _selectedProvider.value

        viewModelScope.launch {
            _aiState.value = AiState.Loading

            try {
                val dbSnapshot = dbContextBuilder.buildContextSnapshot(trimmed)
                refreshDatabaseSummary()
                val systemPrompt = buildSystemContextPrompt(dbSnapshot)

                val replyText = if (provider.isGroq) {
                    val historyTurns = _messages.value
                        .drop(1) // Skip initial static welcome message
                        .takeLast(8)
                        .map { msg ->
                            GroqChatTurn(
                                role = if (msg.isFromUser) "user" else "assistant",
                                content = msg.text
                            )
                        }
                    val turns = buildList {
                        add(GroqChatTurn(role = "system", content = systemPrompt))
                        if (historyTurns.isEmpty() || historyTurns.last().content != trimmed) {
                            addAll(historyTurns)
                            add(GroqChatTurn(role = "user", content = trimmed))
                        } else {
                            addAll(historyTurns)
                        }
                    }

                    withTimeout(40_000L) {
                        groqClient.generateChatCompletion(
                            modelId = provider.modelId,
                            turns = turns
                        )
                    }
                } else {
                    val fullPrompt = "$systemPrompt\n\nPertanyaan teknisi/pengguna: $trimmed"
                    val response = withTimeout(35_000L) {
                        generativeModel.generateContent(fullPrompt)
                    }
                    response.text.orEmpty().trim()
                }

                if (replyText.isNotBlank()) {
                    val outcome = AiNoteActionParser.processAndExecute(
                        rawReply = replyText,
                        repository = repository,
                        context = getApplication(),
                        createdBy = "AI (${provider.shortName})"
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
                        providerLabel = if (provider.isGroq) "${provider.shortName} (${provider.engineLabel} • DB)" else "${provider.shortName} • DB",
                        appliedActions = outcome.appliedSummaries
                    )
                    _aiState.value = AiState.Success
                } else {
                    _aiState.value = AiState.Error("Model AI tidak menghasilkan respon teks. Silakan coba lagi.")
                }
            } catch (e: MissingGroqApiKeyException) {
                Log.w(TAG, "Missing GROQ_API_KEY for Groq: ${e.message}")
                _aiState.value = AiState.Error(
                    message = e.message ?: "GROQ_API_KEY belum diatur di panel Secrets AI Studio.",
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
        _messages.value = listOf(
            ChatMessage(
                text = "Riwayat percakapan telah dibersihkan. Database toko tetap terhubung—silakan tanyakan stok sparepart, status servis pelanggan, omset/piutang kasir, atau diagnosa HP.",
                isFromUser = false,
                providerLabel = "${_selectedProvider.value.shortName} • DB Terhubung"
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

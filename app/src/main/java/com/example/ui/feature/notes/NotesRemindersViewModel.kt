package com.example.ui.feature.notes

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppRepository
import com.example.data.AuditLog
import com.example.data.NoteReminder
import com.example.data.RoomAppRepository
import com.example.data.ai.AiChatTurn
import com.example.data.ai.AiNoteActionParser
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiVendor
import com.example.data.ai.DatabaseAiContextBuilder
import com.example.data.ai.MissingAiApiKeyException
import com.example.data.ai.MultiProviderAiClient
import com.example.data.ai.ProviderConfig
import com.example.service.ReminderAlarmService
import com.example.util.ReminderAlarmEngine
import com.example.util.ReminderScheduler
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

sealed interface NotesAiState {
    data object Idle : NotesAiState
    data class Working(val message: String) : NotesAiState
    data class Success(val message: String, val summaries: List<String>) : NotesAiState
    data class Error(val message: String) : NotesAiState
}

class NotesRemindersViewModel(
    application: Application,
    private val repository: AppRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = RoomAppRepository(AppDatabase.getDatabase(application).appDao())
    )

    companion object {
        private const val TAG = "NotesRemindersVM"
    }

    private val multiClient = MultiProviderAiClient()
    private val dbContextBuilder = DatabaseAiContextBuilder(repository)
    private val firestoreSyncManager by lazy {
        com.example.data.sync.FirestoreSyncManager.getInstance(application)
    }
    private val geminiModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
    }

    val notes: StateFlow<List<NoteReminder>> = repository.allNoteReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _aiState = MutableStateFlow<NotesAiState>(NotesAiState.Idle)
    val aiState: StateFlow<NotesAiState> = _aiState.asStateFlow()

    fun saveNote(
        id: Int,
        title: String,
        content: String,
        category: String,
        priority: String,
        isPinned: Boolean,
        isReminder: Boolean,
        reminderAt: Long?,
        linkedEntityRef: String,
        createdBy: String
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val existing = if (id > 0) repository.getNoteReminderById(id) else null
            val effectiveReminderAt = if (isReminder) reminderAt else null

            val entity = NoteReminder(
                id = if (id > 0) id else 0,
                title = cleanTitle,
                content = content.trim(),
                category = category.ifBlank { "Umum" },
                priority = priority.ifBlank { "Normal" },
                isPinned = isPinned,
                isReminder = isReminder && effectiveReminderAt != null,
                reminderAt = effectiveReminderAt,
                isCompleted = existing?.isCompleted ?: false,
                completedAt = existing?.completedAt,
                linkedEntityRef = linkedEntityRef.trim(),
                createdBy = existing?.createdBy ?: createdBy,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )

            val savedId = repository.insertNoteReminder(entity).toInt()
            val resolvedId = if (entity.id > 0) entity.id else savedId
            val savedEntity = entity.copy(id = resolvedId)
            firestoreSyncManager.pushNoteReminder(savedEntity)

            val ctx = getApplication<Application>()
            if (savedEntity.isReminder && !savedEntity.isCompleted && savedEntity.reminderAt != null) {
                ReminderScheduler.schedule(ctx, savedEntity)
            } else {
                ReminderScheduler.cancel(ctx, resolvedId)
                if (ReminderAlarmEngine.activeAlarm.value?.noteId == resolvedId) {
                    ReminderAlarmService.stopAlarm(ctx)
                }
            }

            repository.insertAuditLog(
                AuditLog(
                    action = if (id == 0) "NOTE_CREATE" else "NOTE_UPDATE",
                    details = "${if (savedEntity.isReminder) "Pengingat" else "Catatan"}: $cleanTitle [$category/$priority]",
                    performedBy = createdBy
                )
            )
        }
    }

    fun toggleCompleted(note: NoteReminder, performedBy: String = "Admin") {
        viewModelScope.launch(Dispatchers.IO) {
            val newCompleted = !note.isCompleted
            val now = System.currentTimeMillis()
            repository.markNoteReminderCompleted(
                id = note.id,
                completed = newCompleted,
                completedAt = if (newCompleted) now else null,
                updatedAt = now
            )
            val ctx = getApplication<Application>()
            val updated = note.copy(isCompleted = newCompleted, completedAt = if (newCompleted) now else null)
            firestoreSyncManager.pushNoteReminder(updated)
            if (newCompleted) {
                ReminderScheduler.cancel(ctx, note.id)
                if (ReminderAlarmEngine.activeAlarm.value?.noteId == note.id) {
                    ReminderAlarmService.stopAlarm(ctx)
                }
            } else {
                ReminderScheduler.schedule(ctx, updated)
            }
            repository.insertAuditLog(
                AuditLog(
                    action = if (newCompleted) "NOTE_COMPLETE" else "NOTE_REOPEN",
                    details = "${if (newCompleted) "Selesai" else "Dibuka lagi"}: ${note.title}",
                    performedBy = performedBy
                )
            )
        }
    }

    fun togglePinned(note: NoteReminder) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = note.copy(
                isPinned = !note.isPinned,
                updatedAt = System.currentTimeMillis()
            )
            repository.insertNoteReminder(updated)
            firestoreSyncManager.pushNoteReminder(updated)
        }
    }

    fun deleteNote(note: NoteReminder, performedBy: String = "Admin") {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            repository.deleteNoteReminder(note)
            firestoreSyncManager.deleteNoteFromCloud(note)
            ReminderScheduler.cancel(ctx, note.id)
            if (ReminderAlarmEngine.activeAlarm.value?.noteId == note.id) {
                ReminderAlarmService.stopAlarm(ctx)
            }
            repository.insertAuditLog(
                AuditLog(
                    action = "NOTE_DELETE",
                    details = "Hapus catatan/pengingat: ${note.title}",
                    performedBy = performedBy
                )
            )
        }
    }

    fun createNotesWithAi(naturalText: String, createdBy: String) {
        val clean = naturalText.trim()
        if (clean.isEmpty()) return

        runAiNoteWorkflow(
            workingLabel = "AI sedang menyusun catatan & jadwal pengingat...",
            userInstruction = """
                Perintah pengguna: "$clean"
                
                Buat catatan atau pengingat yang terstruktur dan rapi ke database menggunakan blok [NOTE_ACTION] sesuai format. Jika perintah memuat lebih dari satu tugas, buat beberapa blok [NOTE_ACTION] terpisah. Ringkas hasilnya dengan singkat dalam bahasa Indonesia.
            """.trimIndent(),
            queryForDb = clean,
            createdBy = createdBy
        )
    }

    fun generateSmartRemindersFromDatabase(createdBy: String) {
        runAiNoteWorkflow(
            workingLabel = "AI sedang memindai database toko untuk saran pengingat...",
            userInstruction = """
                Analisa database FixPlus saat ini secara menyeluruh:
                1. Sparepart stok kritis/habis (stock <= minStock)
                2. Servis yang statusnya SELESAI tetapi belum DIAMBIL pelanggan
                3. Invoice/transaksi DP_SEBAGIAN atau BON_PIUTANG yang belum lunas
                4. Pre-Order yang berstatus "Tiba" atau "Pending" lama
                
                PENTING: Periksa bagian [CATATAN & PENGINGAT] agar TIDAK membuat pengingat yang sudah ada/duplikat!
                Buatkan maksimal 3 pengingat paling mendesak yang belum tercatat di daftar catatan, dengan jadwal pengingat yang masuk akal (misal 1-3 jam lagi atau besok pagi jam 09:00), menggunakan blok [NOTE_ACTION]. Jika semua sudah tercatat atau tidak ada hal mendesak, jelaskan dengan jujur tanpa membuat duplikat.
            """.trimIndent(),
            queryForDb = "stok kritis selesai piutang pre order catatan pengingat",
            createdBy = createdBy
        )
    }

    fun clearAiState() {
        _aiState.value = NotesAiState.Idle
    }

    private fun runAiNoteWorkflow(
        workingLabel: String,
        userInstruction: String,
        queryForDb: String,
        createdBy: String
    ) {
        val ctx = getApplication<Application>()
        val (vendor, modelId) = AiProviderConfigStore.loadActiveSelection(ctx)
        val configs = AiProviderConfigStore.loadAllConfigs(ctx)
        val vendorConfig = configs[vendor] ?: ProviderConfig(vendor)

        viewModelScope.launch {
            _aiState.value = NotesAiState.Working(workingLabel)
            try {
                val snapshot = dbContextBuilder.buildContextSnapshot(queryForDb)
                val systemPrompt = buildAiNotesSystemPrompt(snapshot)

                val rawReply = if (vendor == AiVendor.FIREBASE_GEMINI) {
                    val model = if (modelId == "gemini-3.8-flash") geminiModel
                    else Firebase.ai.generativeModel(modelName = modelId)
                    withTimeout(35_000L) {
                        model.generateContent("$systemPrompt\n\n$userInstruction")
                    }.text.orEmpty().trim()
                } else {
                    val effectiveKey = AiProviderConfigStore.getEffectiveApiKey(vendorConfig)
                    withTimeout(40_000L) {
                        multiClient.generateChatCompletion(
                            vendor = vendor,
                            apiKey = effectiveKey,
                            baseUrl = vendorConfig.baseUrl,
                            modelId = modelId,
                            turns = listOf(
                                AiChatTurn(role = "system", content = systemPrompt),
                                AiChatTurn(role = "user", content = userInstruction)
                            )
                        )
                    }
                }

                if (rawReply.isBlank()) {
                    _aiState.value = NotesAiState.Error("AI tidak memberikan respons. Silakan coba lagi.")
                    return@launch
                }

                val outcome = AiNoteActionParser.processAndExecute(
                    rawReply = rawReply,
                    repository = repository,
                    context = getApplication(),
                    createdBy = "$createdBy (AI)"
                )

                _aiState.value = NotesAiState.Success(
                    message = outcome.cleanReplyText.ifBlank {
                        if (outcome.appliedSummaries.isNotEmpty()) "Catatan & pengingat berhasil disimpan."
                        else "Tidak ada catatan baru yang perlu dibuat."
                    },
                    summaries = outcome.appliedSummaries
                )
            } catch (e: MissingAiApiKeyException) {
                _aiState.value = NotesAiState.Error(
                    e.message ?: "API Key AI belum diatur di Pengaturan AI."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI note workflow failed", e)
                _aiState.value = NotesAiState.Error(
                    e.localizedMessage ?: "Gagal memproses catatan dengan AI."
                )
            }
        }
    }

    private fun buildAiNotesSystemPrompt(databaseSnapshot: String): String {
        val protocol = AiNoteActionParser.buildProtocolInstructions()
        return """
            Anda adalah asisten manajer toko servis HP FixPlus yang bertugas mengelola Catatan & Pengingat dari database real-time.
            Gunakan data snapshot di bawah secara akurat tanpa mengarang data.

            $protocol

            $databaseSnapshot
        """.trimIndent()
    }
}

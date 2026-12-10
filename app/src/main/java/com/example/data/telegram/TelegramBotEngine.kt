package com.example.data.telegram

import android.content.Context
import android.util.Log
import com.example.data.AppDatabase
import com.example.data.RepairRecord
import com.example.data.RoomAppRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class TelegramBotStatus(val label: String) {
    DISABLED("Nonaktif"),
    TOKEN_MISSING("Token Belum Diatur"),
    CONNECTING("Menghubungkan..."),
    POLLING("Aktif Mendengarkan"),
    ERROR("Koneksi Bermasalah")
}

data class TelegramMessageLog(
    val id: Long = System.currentTimeMillis(),
    val timestamp: Long = System.currentTimeMillis(),
    val sender: String,
    val chatId: Long,
    val incomingText: String,
    val intentLabel: String,
    val replyPreview: String,
    val isSimulated: Boolean = false
)

object TelegramBotEngine {
    private const val TAG = "TelegramBotEngine"
    private const val MAX_LOGS = 40

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val apiClient = TelegramBotApiClient()
    private val lock = Any()

    private var pollingJob: Job? = null
    private var commandsSynced = false

    private val _status = MutableStateFlow(TelegramBotStatus.DISABLED)
    val status: StateFlow<TelegramBotStatus> = _status.asStateFlow()

    private val _botUsername = MutableStateFlow<String?>(null)
    val botUsername: StateFlow<String?> = _botUsername.asStateFlow()

    private val _botDisplayName = MutableStateFlow<String?>(null)
    val botDisplayName: StateFlow<String?> = _botDisplayName.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _logs = MutableStateFlow<List<TelegramMessageLog>>(emptyList())
    val logs: StateFlow<List<TelegramMessageLog>> = _logs.asStateFlow()

    fun isTokenConfigured(): Boolean = apiClient.isTokenConfigured()

    fun isPollingActive(): Boolean = pollingJob?.isActive == true && _status.value == TelegramBotStatus.POLLING

    fun startPollingIfReady(context: Context) {
        val appCtx = context.applicationContext
        if (_botUsername.value.isNullOrBlank()) {
            _botUsername.value = TelegramBotPreferences.getCachedBotUsername(appCtx)
        }
        if (_botDisplayName.value.isNullOrBlank()) {
            _botDisplayName.value = TelegramBotPreferences.getCachedBotDisplayName(appCtx)
        }
        if (!TelegramBotPreferences.isBotEnabled(appCtx)) {
            stopPolling()
            _status.value = TelegramBotStatus.DISABLED
            return
        }
        if (!apiClient.isTokenConfigured()) {
            stopPolling()
            _status.value = TelegramBotStatus.TOKEN_MISSING
            _lastError.value = "TELEGRAM_BOT_TOKEN belum diatur di panel Secrets AI Studio."
            return
        }
        TelegramBotPreferences.ensureOffsetMatchesToken(appCtx, com.example.BuildConfig.TELEGRAM_BOT_TOKEN)

        synchronized(lock) {
            if (pollingJob?.isActive == true) return
            _status.value = TelegramBotStatus.CONNECTING
            _lastError.value = null

            pollingJob = engineScope.launch {
                runPollingLoop(appCtx)
            }
        }
    }

    fun stopPolling() {
        synchronized(lock) {
            pollingJob?.cancel()
            pollingJob = null
        }
        _status.value = if (!apiClient.isTokenConfigured()) {
            TelegramBotStatus.TOKEN_MISSING
        } else {
            TelegramBotStatus.DISABLED
        }
    }

    suspend fun testConnectionAndSyncCommands(context: Context): Result<TelegramBotInfo> {
        val appCtx = context.applicationContext
        if (!apiClient.isTokenConfigured()) {
            val msg = "TELEGRAM_BOT_TOKEN belum dikonfigurasi di panel Secrets AI Studio."
            _status.value = TelegramBotStatus.TOKEN_MISSING
            _lastError.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        TelegramBotPreferences.ensureOffsetMatchesToken(appCtx, com.example.BuildConfig.TELEGRAM_BOT_TOKEN)

        val infoResult = apiClient.getMe()
        return infoResult.onSuccess { info ->
            _botUsername.value = info.username
            _botDisplayName.value = info.firstName
            TelegramBotPreferences.setCachedBotProfile(appCtx, info.username, info.firstName)
            _lastError.value = null
            apiClient.deleteWebhook(dropPendingUpdates = false)
            apiClient.setMyCommands()
            commandsSynced = true
            if (TelegramBotPreferences.isBotEnabled(appCtx)) {
                startPollingIfReady(appCtx)
            }
        }.onFailure { err ->
            _lastError.value = err.message ?: "Gagal menghubungi Telegram API."
            _status.value = TelegramBotStatus.ERROR
        }
    }

    suspend fun simulateCustomerQuery(context: Context, rawText: String): TelegramReplyPayload {
        val appCtx = context.applicationContext
        val repository = RoomAppRepository(AppDatabase.getDatabase(appCtx).appDao())
        val responder = TelegramCustomerResponder(appCtx, repository)
        val payload = responder.handleIncomingMessage(
            chatId = 0L,
            senderName = "Simulasi Pelanggan",
            rawInput = rawText
        )
        appendLog(
            TelegramMessageLog(
                sender = "Simulasi Uji",
                chatId = 0L,
                incomingText = rawText,
                intentLabel = payload.matchedIntent,
                replyPreview = stripHtmlTags(payload.textHtml),
                isSimulated = true
            )
        )
        return payload
    }

    fun notifyRepairStatusUpdateIfSubscribed(context: Context, repair: RepairRecord) {
        val appCtx = context.applicationContext
        val botPrefs = TelegramBotPreferences.load(appCtx)
        if (!botPrefs.botEnabled || !botPrefs.notifyOnStatusChange || !apiClient.isTokenConfigured()) {
            return
        }

        val subscribers = TelegramBotPreferences.findSubscribedChatIds(
            context = appCtx,
            repairId = repair.id,
            customerPhone = repair.customerPhone
        )
        if (subscribers.isEmpty()) return

        engineScope.launch {
            val repository = RoomAppRepository(AppDatabase.getDatabase(appCtx).appDao())
            val responder = TelegramCustomerResponder(appCtx, repository)
            val pushText = responder.formatRepairStatusPushMessage(repair)

            subscribers.forEach { chatId ->
                val result = apiClient.sendMessage(
                    chatId = chatId,
                    text = pushText,
                    parseMode = "HTML"
                )
                if (result.isSuccess) {
                    appendLog(
                        TelegramMessageLog(
                            sender = "Bot → Pelanggan",
                            chatId = chatId,
                            incomingText = "[Auto Update] ${repair.serviceId} → ${repair.status.label}",
                            intentLabel = "Notifikasi Status Servis",
                            replyPreview = stripHtmlTags(pushText)
                        )
                    )
                }
            }
        }
    }

    private suspend fun runPollingLoop(appCtx: Context) {
        val repository = RoomAppRepository(AppDatabase.getDatabase(appCtx).appDao())
        val responder = TelegramCustomerResponder(appCtx, repository)
        var backoffMs = 2_000L

        if (!commandsSynced) {
            apiClient.getMe().onSuccess { info ->
                _botUsername.value = info.username
                _botDisplayName.value = info.firstName
                TelegramBotPreferences.setCachedBotProfile(appCtx, info.username, info.firstName)
            }
            apiClient.deleteWebhook(dropPendingUpdates = false)
            apiClient.setMyCommands().onSuccess {
                commandsSynced = true
            }
        }

        while (engineScope.isActive && TelegramBotPreferences.isBotEnabled(appCtx)) {
            if (!apiClient.isTokenConfigured()) {
                _status.value = TelegramBotStatus.TOKEN_MISSING
                break
            }

            val offset = TelegramBotPreferences.getLastOffset(appCtx)
            val updatesRes = apiClient.getUpdates(offset = offset, timeoutSeconds = 20)

            updatesRes.onSuccess { updates ->
                _status.value = TelegramBotStatus.POLLING
                _lastError.value = null
                backoffMs = 2_000L

                var maxUpdateId = offset - 1L
                for (update in updates) {
                    if (update.updateId > maxUpdateId) {
                        maxUpdateId = update.updateId
                    }
                    try {
                        if (!update.callbackQueryId.isNullOrBlank()) {
                            apiClient.answerCallbackQuery(update.callbackQueryId)
                        }
                        val reply = responder.handleIncomingMessage(
                            chatId = update.chatId,
                            senderName = update.senderDisplayName,
                            rawInput = update.text
                        )
                        apiClient.sendMessage(
                            chatId = update.chatId,
                            text = reply.textHtml,
                            parseMode = "HTML",
                            replyMarkup = reply.replyMarkup
                        )
                        appendLog(
                            TelegramMessageLog(
                                sender = update.senderDisplayName,
                                chatId = update.chatId,
                                incomingText = update.text,
                                intentLabel = reply.matchedIntent,
                                replyPreview = stripHtmlTags(reply.textHtml)
                            )
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed handling Telegram update ${update.updateId}", e)
                    }
                }
                if (maxUpdateId >= offset) {
                    TelegramBotPreferences.setLastOffset(appCtx, maxUpdateId + 1L)
                }
            }.onFailure { err ->
                val msg = err.message ?: "Gagal polling Telegram API"
                Log.w(TAG, "Polling error: $msg")
                _lastError.value = msg
                _status.value = TelegramBotStatus.ERROR
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun appendLog(entry: TelegramMessageLog) {
        _logs.value = (listOf(entry) + _logs.value).take(MAX_LOGS)
    }

    fun stripHtmlTags(html: String): String {
        return html
            .replace(Regex("</?(b|i|code|u|s|pre)>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}

package com.example.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.data.AppDatabase
import com.example.data.telegram.TelegramBotEngine
import com.example.domain.model.RepairStatus
import com.example.util.AppNotificationHelper
import com.example.util.BackgroundServicePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FixPlusBackgroundService : Service() {

    companion object {
        private const val TAG = "FixPlusBgService"
        const val ACTION_START_OR_REFRESH = "com.example.action.START_BG_SERVICE"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_BG_SERVICE"
        private const val MONITOR_INTERVAL_MS = 30_000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            val appCtx = context.applicationContext
            AppNotificationHelper.ensureAllChannels(appCtx)
            val intent = Intent(appCtx, FixPlusBackgroundService::class.java).apply {
                action = ACTION_START_OR_REFRESH
            }
            return try {
                ContextCompat.startForegroundService(appCtx, intent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start foreground service right now", e)
                false
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, FixPlusBackgroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            try {
                appCtx.stopService(Intent(appCtx, FixPlusBackgroundService::class.java))
            } catch (_: Exception) {
                try {
                    appCtx.startService(intent)
                } catch (_: Exception) {
                }
            }
            _isRunning.value = false
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var lastSummarySignature: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppNotificationHelper.ensureAllChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            BackgroundServicePreferences.setBackgroundEnabled(this, false)
            _isRunning.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        promoteToForeground(
            activeRepairs = 0,
            dueReminders = 0,
            lowStockCount = 0,
            telegramBotActive = TelegramBotEngine.isPollingActive()
        )
        _isRunning.value = true
        TelegramBotEngine.startPollingIfReady(applicationContext)
        ensureMonitorLoop()
        return START_STICKY
    }

    private fun promoteToForeground(
        activeRepairs: Int,
        dueReminders: Int,
        lowStockCount: Int,
        telegramBotActive: Boolean = false
    ) {
        val notification = AppNotificationHelper.buildServiceForegroundNotification(
            context = this,
            activeRepairs = activeRepairs,
            dueReminders = dueReminders,
            lowStockCount = lowStockCount,
            telegramBotActive = telegramBotActive
        )
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                AppNotificationHelper.NOTIFICATION_ID_FOREGROUND_SERVICE,
                notification,
                type
            )
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
        }
    }

    private fun ensureMonitorLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = serviceScope.launch {
            while (isActive) {
                try {
                    runBackgroundCheck()
                } catch (e: Exception) {
                    Log.w(TAG, "Background check error", e)
                }
                delay(MONITOR_INTERVAL_MS)
            }
        }
    }

    private suspend fun runBackgroundCheck() {
        val dao = AppDatabase.getDatabase(applicationContext).appDao()
        val prefs = BackgroundServicePreferences.load(applicationContext)
        val now = System.currentTimeMillis()

        val allRepairs = dao.getAllRepairs().first()
        val activeRepairs = allRepairs.count {
            it.status != RepairStatus.DIAMBIL &&
                it.status != RepairStatus.DIBATALKAN &&
                it.status != RepairStatus.TIDAK_BISA
        }

        val lowStockParts = dao.getLowStockSpareParts().first()
        val allNotes = dao.getAllNoteReminders().first()
        val dueReminders = allNotes.filter {
            it.isReminder && !it.isCompleted && (it.reminderAt ?: Long.MAX_VALUE) <= now
        }

        TelegramBotEngine.startPollingIfReady(applicationContext)
        val botActive = TelegramBotEngine.isPollingActive()

        // 1. Update foreground status notification only when counts change
        val sig = "$activeRepairs:${dueReminders.size}:${lowStockParts.size}:$botActive"
        if (sig != lastSummarySignature) {
            lastSummarySignature = sig
            val notification = AppNotificationHelper.buildServiceForegroundNotification(
                context = applicationContext,
                activeRepairs = activeRepairs,
                dueReminders = dueReminders.size,
                lowStockCount = lowStockParts.size,
                telegramBotActive = botActive
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            try {
                manager.notify(AppNotificationHelper.NOTIFICATION_ID_FOREGROUND_SERVICE, notification)
            } catch (_: Exception) {
            }
        }

        // 2. Fire due reminder notifications (deduplicated per noteId + reminderAt)
        if (prefs.dueRemindersEnabled) {
            dueReminders.forEach { note ->
                AppNotificationHelper.showReminderNotification(applicationContext, note)
            }
        }

        // 3. Fire low-stock digest once per day when count changes
        if (prefs.lowStockAlertsEnabled && lowStockParts.isNotEmpty()) {
            val dayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
            val digestKey = "$dayStr:${lowStockParts.size}"
            if (BackgroundServicePreferences.getLastLowStockDigestKey(applicationContext) != digestKey) {
                val preview = lowStockParts.take(3).joinToString(", ") { "${it.name} (${it.stock})" }
                val extra = if (lowStockParts.size > 3) " dan ${lowStockParts.size - 3} lainnya" else ""
                val sent = AppNotificationHelper.showShopAlertNotification(
                    context = applicationContext,
                    notificationId = AppNotificationHelper.NOTIFICATION_ID_LOW_STOCK_DIGEST,
                    title = "📦 ${lowStockParts.size} Sparepart Stok Kritis",
                    message = "Perlu restock: $preview$extra.",
                    targetTab = AppNotificationHelper.TAB_INVENTARIS
                )
                if (sent) {
                    BackgroundServicePreferences.setLastLowStockDigestKey(applicationContext, digestKey)
                }
            }
        }

        // 4. Jalankan backup harian GitHub jika sudah melewati jam jadwal hari ini
        com.example.util.DailyGitHubBackupScheduler.runIfDue(applicationContext)
    }

    override fun onDestroy() {
        _isRunning.value = false
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}

package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.backup.GitHubBackupManager
import com.example.data.backup.GitHubBackupResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DailyGitHubBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                DailyGitHubBackupScheduler.runIfDue(appCtx)
            } catch (e: Exception) {
                Log.w("DailyGitHubBackup", "Error running scheduled GitHub backup", e)
            } finally {
                DailyGitHubBackupScheduler.scheduleOrCancel(appCtx)
                pendingResult.finish()
            }
        }
    }
}

object DailyGitHubBackupScheduler {
    private const val TAG = "DailyGitHubBackup"
    private const val REQUEST_CODE_DAILY_BACKUP = 91042
    private const val RETRY_COOLDOWN_MS = 15 * 60 * 1000L

    @Volatile
    private var lastFailedAttemptAt: Long = 0L

    fun scheduleOrCancel(context: Context): Long {
        val appCtx = context.applicationContext
        val config = GitHubBackupManager(appCtx).loadConfig()
        if (!config.enabled || !config.isValid()) {
            cancel(appCtx)
            return 0L
        }

        val nextTriggerAt = config.nextScheduledRunMillis()
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPendingIntent(appCtx, PendingIntent.FLAG_UPDATE_CURRENT)
        if (pendingIntent != null) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerAt,
                    pendingIntent
                )
            } catch (e: Exception) {
                Log.w(TAG, "Gagal menjadwalkan alarm backup harian GitHub", e)
            }
        }
        return nextTriggerAt
    }

    fun cancel(context: Context) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPendingIntent(appCtx, PendingIntent.FLAG_NO_CREATE)
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    /**
     * Menjalankan backup GitHub terjadwal sekali sehari jika sudah melewati jam jadwal hari ini.
     * Mengembalikan null apabila belum waktunya atau fitur nonaktif/belum dikonfigurasi.
     */
    suspend fun runIfDue(
        context: Context,
        notifyUser: Boolean = true,
        respectRetryCooldown: Boolean = true
    ): Result<GitHubBackupResult>? {
        val appCtx = context.applicationContext
        val manager = GitHubBackupManager(appCtx)
        val config = manager.loadConfig()
        val now = System.currentTimeMillis()
        if (!config.isDailyBackupDueNow(now)) return null
        if (respectRetryCooldown && (now - lastFailedAttemptAt) < RETRY_COOLDOWN_MS) return null

        val reason = "Backup Harian Terjadwal (${config.formattedScheduleTime()})"
        val result = manager.performDatabaseSnapshotBackup(
            reason = reason,
            configOverride = config,
            markScheduledDay = true
        )
        if (result.isSuccess) {
            lastFailedAttemptAt = 0L
        } else {
            lastFailedAttemptAt = System.currentTimeMillis()
        }
        if (notifyUser) {
            AppNotificationHelper.ensureAllChannels(appCtx)
            if (result.isSuccess) {
                val info = result.getOrNull()!!
                AppNotificationHelper.showBackupNotification(
                    context = appCtx,
                    success = true,
                    detail = "Backup harian (${config.formattedScheduleTime()}) berhasil (${info.commitSha})."
                )
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "Gagal mengunggah ke GitHub"
                AppNotificationHelper.showBackupNotification(
                    context = appCtx,
                    success = false,
                    detail = "Backup harian gagal: $err"
                )
            }
        }
        scheduleOrCancel(appCtx)
        return result
    }

    private fun buildPendingIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context, DailyGitHubBackupReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_DAILY_BACKUP,
            intent,
            flags or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.AppDatabase
import com.example.service.FixPlusBackgroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appCtx = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppNotificationHelper.ensureAllChannels(appCtx)
                val prefs = BackgroundServicePreferences.load(appCtx)
                val notes = AppDatabase.getDatabase(appCtx).appDao().getAllNoteReminders().first()
                val now = System.currentTimeMillis()

                notes.filter { it.isReminder && !it.isCompleted && it.reminderAt != null }.forEach { note ->
                    val at = note.reminderAt ?: return@forEach
                    if (at > now) {
                        ReminderScheduler.schedule(appCtx, note)
                    } else if (prefs.dueRemindersEnabled) {
                        AppNotificationHelper.showReminderNotification(appCtx, note)
                    }
                }

                DailyGitHubBackupScheduler.scheduleOrCancel(appCtx)
                AutoAttendanceScheduler.rescheduleForActiveTechnician(appCtx)

                if (prefs.backgroundServiceEnabled) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        FixPlusBackgroundService.start(appCtx)
                    } else {
                        // Android 15+ disallows starting dataSync FGS directly from BOOT_COMPLETED
                        AppNotificationHelper.showShopAlertNotification(
                            context = appCtx,
                            notificationId = 2005,
                            title = "Layanan Latar Belakang FixPlus",
                            message = "Perangkat baru dinyalakan ulang. Ketuk untuk mengaktifkan kembali pemantau latar belakang.",
                            targetTab = AppNotificationHelper.TAB_SETTING
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w("BootCompletedReceiver", "Error restoring reminders on boot", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

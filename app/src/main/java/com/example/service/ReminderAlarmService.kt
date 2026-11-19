package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.util.AppNotificationHelper
import com.example.util.ReminderAlarmEngine
import com.example.util.ReminderNotificationContract

class ReminderAlarmService : Service() {

    companion object {
        private const val TAG = "ReminderAlarmService"
        const val ACTION_START_ALARM = "com.example.action.START_REMINDER_ALARM"
        const val ACTION_STOP_ALARM = "com.example.action.STOP_REMINDER_ALARM"

        fun triggerAlarm(
            context: Context,
            noteId: Int,
            title: String,
            content: String,
            category: String,
            priority: String
        ) {
            val appCtx = context.applicationContext
            AppNotificationHelper.ensureAllChannels(appCtx)

            val intent = Intent(appCtx, ReminderAlarmService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(ReminderNotificationContract.EXTRA_NOTE_ID, noteId)
                putExtra(ReminderNotificationContract.EXTRA_TITLE, title)
                putExtra(ReminderNotificationContract.EXTRA_CONTENT, content)
                putExtra(ReminderNotificationContract.EXTRA_CATEGORY, category)
                putExtra(ReminderNotificationContract.EXTRA_PRIORITY, priority)
            }

            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (e: Exception) {
                Log.w(TAG, "ForegroundService launch blocked from background; falling back to direct engine + notification", e)
                AppNotificationHelper.showActiveAlarmNotification(
                    context = appCtx,
                    noteId = noteId,
                    title = title,
                    content = content,
                    category = category,
                    priority = priority
                )
                ReminderAlarmEngine.startAlarm(
                    context = appCtx,
                    noteId = noteId,
                    title = title,
                    content = content,
                    category = category,
                    priority = priority
                )
            }
        }

        fun stopAlarm(context: Context) {
            val appCtx = context.applicationContext
            ReminderAlarmEngine.stopAlarm(appCtx)
            try {
                appCtx.stopService(Intent(appCtx, ReminderAlarmService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALARM) {
            ReminderAlarmEngine.stopAlarm(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val noteId = intent?.getIntExtra(ReminderNotificationContract.EXTRA_NOTE_ID, 0) ?: 0
        val title = intent?.getStringExtra(ReminderNotificationContract.EXTRA_TITLE) ?: "Pengingat FixPlus"
        val content = intent?.getStringExtra(ReminderNotificationContract.EXTRA_CONTENT).orEmpty()
        val category = intent?.getStringExtra(ReminderNotificationContract.EXTRA_CATEGORY).orEmpty()
        val priority = intent?.getStringExtra(ReminderNotificationContract.EXTRA_PRIORITY).orEmpty()

        val notification = AppNotificationHelper.buildActiveAlarmNotification(
            context = this,
            noteId = noteId,
            title = title,
            content = content,
            category = category,
            priority = priority
        )

        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(
                this,
                AppNotificationHelper.alarmNotificationId(noteId),
                notification,
                fgType
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to startForeground for ReminderAlarmService", e)
            AppNotificationHelper.postActiveAlarmNotificationDirect(this, noteId, notification)
        }

        ReminderAlarmEngine.startAlarm(
            context = this,
            noteId = noteId,
            title = title,
            content = content,
            category = category,
            priority = priority,
            onTimeoutOrStop = {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        )

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ReminderAlarmEngine.stopAlarm(this)
        super.onDestroy()
    }
}

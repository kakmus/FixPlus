package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.NoteReminder

object ReminderNotificationContract {
    const val CHANNEL_ID = "fixplus_note_reminders"
    const val CHANNEL_NAME = "Catatan & Pengingat FixPlus"
    const val EXTRA_NOTE_ID = "extra_note_id"
    const val EXTRA_TITLE = "extra_note_title"
    const val EXTRA_CONTENT = "extra_note_content"
    const val EXTRA_CATEGORY = "extra_note_category"
    const val EXTRA_PRIORITY = "extra_note_priority"
    const val EXTRA_REMINDER_AT = "extra_note_reminder_at"
    const val EXTRA_OPEN_TAB = "extra_open_tab"
    const val EXTRA_DISMISS_ALARM = "extra_dismiss_alarm"
    const val TAB_CATATAN = "CATATAN"
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = BackgroundServicePreferences.load(context)
        if (!prefs.dueRemindersEnabled) return

        val noteId = intent.getIntExtra(ReminderNotificationContract.EXTRA_NOTE_ID, 0)
        val title = intent.getStringExtra(ReminderNotificationContract.EXTRA_TITLE)
            ?: "Pengingat FixPlus"
        val content = intent.getStringExtra(ReminderNotificationContract.EXTRA_CONTENT).orEmpty()
        val category = intent.getStringExtra(ReminderNotificationContract.EXTRA_CATEGORY).orEmpty()
        val priority = intent.getStringExtra(ReminderNotificationContract.EXTRA_PRIORITY).orEmpty()
        val reminderAt = intent.getLongExtra(ReminderNotificationContract.EXTRA_REMINDER_AT, 0L)

        AppNotificationHelper.showReminderNotificationFields(
            context = context,
            noteId = noteId,
            title = title,
            content = content,
            category = category,
            priority = priority,
            reminderAt = reminderAt
        )
    }
}

object ReminderScheduler {
    private const val TAG = "ReminderScheduler"

    fun ensureNotificationChannel(context: Context) {
        AppNotificationHelper.ensureAllChannels(context)
    }

    fun schedule(context: Context, note: NoteReminder) {
        if (note.id <= 0) return
        val triggerAt = note.reminderAt
        if (!note.isReminder || note.isCompleted || triggerAt == null || triggerAt <= System.currentTimeMillis()) {
            cancel(context, note.id)
            return
        }

        // Clear any prior notified flag if user rescheduled to a new time
        BackgroundServicePreferences.clearReminderNotified(context, note.id)
        AppNotificationHelper.ensureAllChannels(context)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildReceiverPendingIntent(context, note)

        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule reminder alarm for id=${note.id}", e)
        }
    }

    fun cancel(context: Context, noteId: Int) {
        if (noteId <= 0) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            noteId,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun buildReceiverPendingIntent(context: Context, note: NoteReminder): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderNotificationContract.EXTRA_NOTE_ID, note.id)
            putExtra(ReminderNotificationContract.EXTRA_TITLE, note.title)
            putExtra(ReminderNotificationContract.EXTRA_CONTENT, note.content)
            putExtra(ReminderNotificationContract.EXTRA_CATEGORY, note.category)
            putExtra(ReminderNotificationContract.EXTRA_PRIORITY, note.priority)
            putExtra(ReminderNotificationContract.EXTRA_REMINDER_AT, note.reminderAt ?: 0L)
        }
        return PendingIntent.getBroadcast(
            context,
            note.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

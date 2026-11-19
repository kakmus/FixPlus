package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.service.ReminderAlarmService

class ReminderDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getIntExtra(ReminderNotificationContract.EXTRA_NOTE_ID, 0)
        ReminderAlarmService.stopAlarm(context)
        if (noteId > 0) {
            AppNotificationHelper.cancelReminderAlarmNotification(context, noteId)
        }
    }
}

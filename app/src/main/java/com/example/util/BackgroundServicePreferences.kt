package com.example.util

import android.content.Context

data class NotificationPreferencesState(
    val backgroundServiceEnabled: Boolean = true,
    val dueRemindersEnabled: Boolean = true,
    val lowStockAlertsEnabled: Boolean = true,
    val repairAlertsEnabled: Boolean = true,
    val backupAlertsEnabled: Boolean = true
)

object BackgroundServicePreferences {
    private const val PREFS_NAME = "fixplus_bg_notif_prefs"
    private const val KEY_BG_ENABLED = "bg_service_enabled"
    private const val KEY_DUE_REMINDERS = "notify_due_reminders"
    private const val KEY_LOW_STOCK = "notify_low_stock"
    private const val KEY_REPAIR_ALERTS = "notify_repair_updates"
    private const val KEY_BACKUP_ALERTS = "notify_backup_status"
    private const val KEY_ASKED_PERM = "asked_notification_permission"
    private const val KEY_NOTIFIED_REMINDERS = "notified_reminder_keys"
    private const val KEY_NOTIFIED_LOW_STOCK_DAY = "notified_low_stock_day"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): NotificationPreferencesState {
        val p = prefs(context)
        return NotificationPreferencesState(
            backgroundServiceEnabled = p.getBoolean(KEY_BG_ENABLED, true),
            dueRemindersEnabled = p.getBoolean(KEY_DUE_REMINDERS, true),
            lowStockAlertsEnabled = p.getBoolean(KEY_LOW_STOCK, true),
            repairAlertsEnabled = p.getBoolean(KEY_REPAIR_ALERTS, true),
            backupAlertsEnabled = p.getBoolean(KEY_BACKUP_ALERTS, true)
        )
    }

    fun isBackgroundEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BG_ENABLED, true)

    fun setBackgroundEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BG_ENABLED, enabled).apply()
    }

    fun setDueRemindersEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DUE_REMINDERS, enabled).apply()
    }

    fun setLowStockAlertsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOW_STOCK, enabled).apply()
    }

    fun setRepairAlertsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_REPAIR_ALERTS, enabled).apply()
    }

    fun setBackupAlertsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BACKUP_ALERTS, enabled).apply()
    }

    fun hasAskedNotificationPermission(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ASKED_PERM, false)

    fun markAskedNotificationPermission(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASKED_PERM, true).apply()
    }

    fun wasReminderNotified(context: Context, noteId: Int, reminderAt: Long): Boolean {
        val set = prefs(context).getStringSet(KEY_NOTIFIED_REMINDERS, emptySet()) ?: emptySet()
        return "$noteId:$reminderAt" in set
    }

    fun markReminderNotified(context: Context, noteId: Int, reminderAt: Long) {
        val p = prefs(context)
        val current = (p.getStringSet(KEY_NOTIFIED_REMINDERS, emptySet()) ?: emptySet())
            .filter { !it.startsWith("$noteId:") }
            .toMutableSet()
        current.add("$noteId:$reminderAt")
        if (current.size > 200) {
            val trimmed = current.toList().takeLast(150).toSet()
            p.edit().putStringSet(KEY_NOTIFIED_REMINDERS, trimmed).apply()
        } else {
            p.edit().putStringSet(KEY_NOTIFIED_REMINDERS, current).apply()
        }
    }

    fun clearReminderNotified(context: Context, noteId: Int) {
        val p = prefs(context)
        val current = p.getStringSet(KEY_NOTIFIED_REMINDERS, emptySet()) ?: return
        val updated = current.filterNot { it.startsWith("$noteId:") }.toSet()
        p.edit().putStringSet(KEY_NOTIFIED_REMINDERS, updated).apply()
    }

    fun getLastLowStockDigestKey(context: Context): String =
        prefs(context).getString(KEY_NOTIFIED_LOW_STOCK_DAY, "") ?: ""

    fun setLastLowStockDigestKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_NOTIFIED_LOW_STOCK_DAY, key).apply()
    }
}

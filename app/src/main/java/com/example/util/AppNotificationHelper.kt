package com.example.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.NoteReminder
import com.example.service.FixPlusBackgroundService
import com.example.service.ReminderAlarmService

object AppNotificationHelper {
    private const val TAG = "AppNotificationHelper"

    const val CHANNEL_BG_SERVICE = "fixplus_background_monitor"
    const val CHANNEL_REMINDERS = ReminderNotificationContract.CHANNEL_ID
    const val CHANNEL_SHOP_ALERTS = "fixplus_shop_alerts"

    const val NOTIFICATION_ID_FOREGROUND_SERVICE = 1001
    const val NOTIFICATION_ID_LOW_STOCK_DIGEST = 2001
    const val NOTIFICATION_ID_BACKUP_STATUS = 2002
    const val NOTIFICATION_ID_TEST = 2099

    const val TAB_SERVIS = "SERVIS"
    const val TAB_INVENTARIS = "INVENTARIS"
    const val TAB_SETTING = "SETTING"
    const val TAB_CATATAN = ReminderNotificationContract.TAB_CATATAN
    const val TAB_KARYAWAN = "KARYAWAN"

    fun ensureAllChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (manager.getNotificationChannel(CHANNEL_BG_SERVICE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_BG_SERVICE,
                    "Layanan Latar Belakang FixPlus",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Menjaga pemantau pengingat, stok kritis, dan backup tetap aktif di latar belakang"
                    setShowBadge(false)
                }
            )
        }

        if (manager.getNotificationChannel(CHANNEL_REMINDERS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    ReminderNotificationContract.CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifikasi pengingat jadwal servis, belanja sparepart, dan catatan toko"
                    enableVibration(true)
                }
            )
        }

        if (manager.getNotificationChannel(CHANNEL_SHOP_ALERTS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_SHOP_ALERTS,
                    "Notifikasi Operasional & Backup",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Peringatan stok menipis, servis selesai, dan status backup database"
                    enableVibration(true)
                }
            )
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val permOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return permOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun buildServiceForegroundNotification(
        context: Context,
        activeRepairs: Int,
        dueReminders: Int,
        lowStockCount: Int,
        telegramBotActive: Boolean = false
    ): Notification {
        ensureAllChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (dueReminders > 0) {
                putExtra(ReminderNotificationContract.EXTRA_OPEN_TAB, TAB_CATATAN)
            }
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_FOREGROUND_SERVICE,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, FixPlusBackgroundService::class.java).apply {
            action = FixPlusBackgroundService.ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            NOTIFICATION_ID_FOREGROUND_SERVICE + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = buildString {
            append("$activeRepairs servis aktif")
            append(" • $lowStockCount part menipis")
            if (dueReminders > 0) {
                append(" • $dueReminders pengingat")
            }
            if (telegramBotActive) {
                append(" • Bot Telegram Aktif")
            }
        }

        return NotificationCompat.Builder(context, CHANNEL_BG_SERVICE)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("FixPlus Aktif di Latar Belakang")
            .setContentText(summary)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Hentikan",
                stopPendingIntent
            )
            .build()
    }

    fun alarmNotificationId(noteId: Int): Int {
        return if (noteId > 0) 3000 + noteId else 3999
    }

    fun showReminderNotification(context: Context, note: NoteReminder) {
        showReminderNotificationFields(
            context = context,
            noteId = note.id,
            title = note.title,
            content = note.content,
            category = note.category,
            priority = note.priority,
            reminderAt = note.reminderAt ?: 0L
        )
    }

    fun showReminderNotificationFields(
        context: Context,
        noteId: Int,
        title: String,
        content: String,
        category: String,
        priority: String,
        reminderAt: Long
    ) {
        ensureAllChannels(context)
        if (reminderAt > 0L && BackgroundServicePreferences.wasReminderNotified(context, noteId, reminderAt)) {
            return
        }
        if (reminderAt > 0L && noteId > 0) {
            BackgroundServicePreferences.markReminderNotified(context, noteId, reminderAt)
        }

        // Jalankan alarm suara + getar terus menerus (maks 3 menit sampai ditekan)
        ReminderAlarmService.triggerAlarm(
            context = context,
            noteId = noteId,
            title = title,
            content = content,
            category = category,
            priority = priority
        )
    }

    fun buildActiveAlarmNotification(
        context: Context,
        noteId: Int,
        title: String,
        content: String,
        category: String,
        priority: String
    ): Notification {
        ensureAllChannels(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ReminderNotificationContract.EXTRA_OPEN_TAB, TAB_CATATAN)
            putExtra(ReminderNotificationContract.EXTRA_NOTE_ID, noteId)
            putExtra(ReminderNotificationContract.EXTRA_DISMISS_ALARM, true)
        }
        val tapPendingIntent = PendingIntent.getActivity(
            context,
            alarmNotificationId(noteId),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, ReminderDismissReceiver::class.java).apply {
            putExtra(ReminderNotificationContract.EXTRA_NOTE_ID, noteId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            5000 + noteId,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = buildString {
            if (category.isNotBlank()) append("[$category] ")
            if (priority.equals("Mendesak", ignoreCase = true) || priority.equals("Tinggi", ignoreCase = true)) {
                append("($priority) ")
            }
            if (content.isNotBlank()) {
                append(content).append(" — ")
            }
            append("Ketuk untuk membuka & mematikan alarm (maks. 3 menit).")
        }

        return NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("⏰ $title")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(true)
            .setSilent(true) // Suara & getar ditangani langsung secara kontinu oleh ReminderAlarmEngine
            .setContentIntent(tapPendingIntent)
            .setDeleteIntent(dismissPendingIntent)
            .addAction(
                android.R.drawable.ic_lock_silent_mode,
                "Matikan Alarm",
                dismissPendingIntent
            )
            .build()
    }

    fun showActiveAlarmNotification(
        context: Context,
        noteId: Int,
        title: String,
        content: String,
        category: String,
        priority: String
    ) {
        if (!hasNotificationPermission(context)) return
        val notification = buildActiveAlarmNotification(
            context = context,
            noteId = noteId,
            title = title,
            content = content,
            category = category,
            priority = priority
        )
        postSafe(context, alarmNotificationId(noteId), notification)
    }

    fun postActiveAlarmNotificationDirect(context: Context, noteId: Int, notification: Notification) {
        if (!hasNotificationPermission(context)) return
        postSafe(context, alarmNotificationId(noteId), notification)
    }

    fun cancelReminderAlarmNotification(context: Context, noteId: Int) {
        try {
            NotificationManagerCompat.from(context).cancel(alarmNotificationId(noteId))
        } catch (_: Exception) {
        }
    }

    fun showTimedOutReminderSummary(
        context: Context,
        noteId: Int,
        title: String,
        content: String,
        category: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureAllChannels(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ReminderNotificationContract.EXTRA_OPEN_TAB, TAB_CATATAN)
            putExtra(ReminderNotificationContract.EXTRA_NOTE_ID, noteId)
        }
        val tapPendingIntent = PendingIntent.getActivity(
            context,
            alarmNotificationId(noteId),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val detail = buildString {
            if (category.isNotBlank()) append("[$category] ")
            if (content.isNotBlank()) append(content).append(" • ")
            append("Alarm berhenti otomatis setelah 3 menit.")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("⏰ Pengingat Terlewat: $title")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(tapPendingIntent)
            .build()

        postSafe(context, alarmNotificationId(noteId), notification)
    }

    fun showShopAlertNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        targetTab: String
    ): Boolean {
        ensureAllChannels(context)
        if (!hasNotificationPermission(context)) return false

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ReminderNotificationContract.EXTRA_OPEN_TAB, targetTab)
        }
        val tapPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SHOP_ALERTS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(tapPendingIntent)
            .build()

        return postSafe(context, notificationId, notification)
    }

    fun showBackupNotification(context: Context, success: Boolean, detail: String) {
        val prefs = BackgroundServicePreferences.load(context)
        if (!prefs.backupAlertsEnabled) return

        val title = if (success) "✅ Auto-Backup GitHub Berhasil" else "⚠️ Auto-Backup GitHub Gagal"
        showShopAlertNotification(
            context = context,
            notificationId = NOTIFICATION_ID_BACKUP_STATUS,
            title = title,
            message = detail,
            targetTab = TAB_SETTING
        )
    }

    fun showTestNotification(context: Context): Boolean {
        return showShopAlertNotification(
            context = context,
            notificationId = NOTIFICATION_ID_TEST,
            title = "🔔 Notifikasi Sistem FixPlus Aktif",
            message = "Tes berhasil! Pengingat catatan, stok kritis, update servis, dan backup dapat dikirim ke notifikasi Android.",
            targetTab = TAB_CATATAN
        )
    }

    fun buildLocationCheckForegroundNotification(context: Context): Notification {
        ensureAllChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_BG_SERVICE)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Memeriksa Lokasi Absensi")
            .setContentText("Cek lokasi satu kali untuk absensi otomatis.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    fun showAutoAttendanceAlert(
        context: Context,
        notificationId: Int,
        title: String,
        message: String
    ): Boolean {
        return showShopAlertNotification(
            context = context,
            notificationId = notificationId,
            title = title,
            message = message,
            targetTab = TAB_KARYAWAN
        )
    }

    private fun postSafe(context: Context, notificationId: Int, notification: Notification): Boolean {
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException posting notification", se)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Failed to post notification", e)
            false
        }
    }
}

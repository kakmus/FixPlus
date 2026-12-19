package com.example.util

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.AppDatabase
import com.example.data.JenisLokasiCek
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.service.AutoAttendanceLocationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AutoAttendanceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val techId = intent.getIntExtra(AutoAttendanceScheduler.EXTRA_TECHNICIAN_ID, -1)
        val jenisName = intent.getStringExtra(AutoAttendanceScheduler.EXTRA_JENIS) ?: return
        val jenis = try {
            JenisLokasiCek.valueOf(jenisName)
        } catch (_: Exception) {
            return
        }
        if (techId <= 0) return

        val appCtx = context.applicationContext
        if (!AutoAttendanceScheduler.hasLocationPermission(appCtx)) {
            AppNotificationHelper.showAutoAttendanceAlert(
                context = appCtx,
                notificationId = 2201,
                title = "Izin Lokasi Latar Belakang Diperlukan",
                message = "Izinkan lokasi sepanjang waktu agar absensi otomatis berjalan. Gunakan absen manual untuk sementara."
            )
            return
        }

        val serviceIntent = Intent(appCtx, AutoAttendanceLocationService::class.java).apply {
            action = AutoAttendanceLocationService.ACTION_CHECK_LOCATION
            putExtra(AutoAttendanceScheduler.EXTRA_TECHNICIAN_ID, techId)
            putExtra(AutoAttendanceScheduler.EXTRA_JENIS, jenis.name)
        }
        try {
            ContextCompat.startForegroundService(appCtx, serviceIntent)
        } catch (e: Exception) {
            Log.w("AutoAttendanceReceiver", "Cannot start foreground location service", e)
            AppNotificationHelper.showAutoAttendanceAlert(
                context = appCtx,
                notificationId = 2202,
                title = "Absensi Otomatis Tertunda",
                message = "Cek lokasi otomatis tidak bisa dijalankan di latar belakang. Silakan buka aplikasi atau absen manual."
            )
        }
    }
}

object AutoAttendanceScheduler {
    private const val TAG = "AutoAttendanceScheduler"
    private const val REQUEST_CODE = 88401

    const val EXTRA_TECHNICIAN_ID = "extra_auto_att_tech_id"
    const val EXTRA_JENIS = "extra_auto_att_jenis"

    fun hasForegroundLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasBackgroundLocationPermission(context: Context): Boolean {
        if (!hasForegroundLocationPermission(context)) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Digunakan oleh alarm latar belakang & layanan cek lokasi otomatis:
     * wajib memiliki izin lokasi saat digunakan DAN izin lokasi latar belakang (Android 10+).
     */
    fun hasLocationPermission(context: Context): Boolean =
        hasForegroundLocationPermission(context) && hasBackgroundLocationPermission(context)

    fun hasFineLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        } else {
            true
        }
    }

    fun openAppPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open app details settings", e)
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                // Ignore if system settings cannot be launched
            }
        }
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AutoAttendanceReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun rescheduleForActiveTechnicianAsync(context: Context) {
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            rescheduleForActiveTechnician(appCtx)
        }
    }

    suspend fun rescheduleForActiveTechnician(context: Context) {
        val appCtx = context.applicationContext
        val techId = AutoAttendancePreferences.getActiveTechnicianId(appCtx)
        if (techId == null || techId <= 0) {
            cancelAll(appCtx)
            return
        }
        if (!AutoAttendancePreferences.hasConsent(appCtx, techId) ||
            !AutoAttendancePreferences.isEnabledForTechnician(appCtx, techId)
        ) {
            cancelAll(appCtx)
            return
        }

        val dao = AppDatabase.getDatabase(appCtx).appDao()
        val config = dao.getPayrollConfigOnce()
        if (config == null || !config.absensiOtomatisAktif ||
            config.shopLatitude == null || config.shopLongitude == null
        ) {
            cancelAll(appCtx)
            return
        }

        val tech = dao.getTechnicianById(techId)
        if (tech == null) {
            cancelAll(appCtx)
            return
        }

        val now = System.currentTimeMillis()
        val todayKey = EmployeePayrollCalculator.dateKeyForMillis(now)
        val schedule = AutoAttendanceRules.resolveSchedule(tech, config)
        val todayAttendance = dao.getAttendanceForTechnicianAndDate(tech.id, todayKey)
        val todayChecks = dao.getLokasiCekForTechInRange(
            tech.id,
            AutoAttendanceRules.startOfDayMillis(now),
            AutoAttendanceRules.endOfDayMillis(now)
        )

        val checkedInToday = todayAttendance != null && todayAttendance.checkInAt > 0L
        val checkedOutToday = todayAttendance?.checkOutAt != null
        val breakStartDoneToday = todayChecks.any { it.jenis == JenisLokasiCek.ISTIRAHAT_MULAI }
        val breakEndDoneToday = AutoAttendanceRules.isBreakEndWindowDone(now, schedule, todayChecks)
        val pulangStoppedToday = AutoAttendancePreferences.isPulangStoppedToday(appCtx, tech.id, todayKey)

        if (checkedInToday) {
            AutoAttendancePreferences.setLateRunningDate(appCtx, tech.id, null)
        }

        val next = AutoAttendanceRules.computeNextAlarm(
            nowMillis = now,
            schedule = schedule,
            checkedInToday = checkedInToday,
            checkedOutToday = checkedOutToday,
            breakStartDoneToday = breakStartDoneToday,
            breakEndDoneToday = breakEndDoneToday,
            pulangStoppedToday = pulangStoppedToday
        )

        if (next == null) {
            cancelAll(appCtx)
            return
        }

        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(appCtx, AutoAttendanceReceiver::class.java).apply {
            putExtra(EXTRA_TECHNICIAN_ID, tech.id)
            putExtra(EXTRA_JENIS, next.jenis.name)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(appCtx, REQUEST_CODE, intent, flags)

        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                next.triggerAtMillis,
                pendingIntent
            )
            Log.d(TAG, "Scheduled ${next.jenis} for tech=${tech.id} at ${next.triggerAtMillis}")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule auto-attendance alarm", e)
        }
    }
}

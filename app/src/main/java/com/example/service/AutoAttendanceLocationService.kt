package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.data.AppDatabase
import com.example.data.JenisLokasiCek
import com.example.data.LokasiCek
import com.example.data.sync.FirestoreSyncManager
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.util.AppNotificationHelper
import com.example.util.AutoAttendancePreferences
import com.example.util.AutoAttendanceScheduler
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class AutoAttendanceLocationService : Service() {
    companion object {
        private const val TAG = "AutoAttLocationSvc"
        const val ACTION_CHECK_LOCATION = "com.example.action.CHECK_AUTO_ATTENDANCE_LOCATION"
        private const val NOTIFICATION_ID = 1009
        private const val LOCATION_TIMEOUT_MS = 20_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundSafe()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val techId = intent?.getIntExtra(AutoAttendanceScheduler.EXTRA_TECHNICIAN_ID, -1) ?: -1
        val jenisName = intent?.getStringExtra(AutoAttendanceScheduler.EXTRA_JENIS)
        val jenis = try {
            if (jenisName.isNullOrBlank()) null else JenisLokasiCek.valueOf(jenisName)
        } catch (_: Exception) {
            null
        }

        if (techId <= 0 || jenis == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        scope.launch {
            try {
                performOneShotCheck(techId, jenis)
            } catch (e: Exception) {
                Log.w(TAG, "Auto-attendance location check failed", e)
            } finally {
                try {
                    AutoAttendanceScheduler.rescheduleForActiveTechnician(applicationContext)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to reschedule after check", e)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    private fun startForegroundSafe(): Boolean {
        return try {
            val notification = AppNotificationHelper.buildLocationCheckForegroundNotification(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enter location foreground service", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun performOneShotCheck(techId: Int, jenis: JenisLokasiCek) {
        val ctx = applicationContext
        if (!AutoAttendanceScheduler.hasLocationPermission(ctx)) {
            AppNotificationHelper.showAutoAttendanceAlert(
                context = ctx,
                notificationId = 2201,
                title = "Izin Lokasi Latar Belakang Diperlukan",
                message = "Izinkan lokasi sepanjang waktu agar absensi otomatis berjalan. Gunakan absen manual untuk hari ini."
            )
            return
        }

        val dao = AppDatabase.getDatabase(ctx).appDao()
        val config = dao.getPayrollConfigOnce() ?: return
        if (!config.absensiOtomatisAktif) return
        val shopLat = config.shopLatitude ?: return
        val shopLng = config.shopLongitude ?: return
        val tech = dao.getTechnicianById(techId) ?: return

        val cts = CancellationTokenSource()
        val fusedClient = LocationServices.getFusedLocationProviderClient(ctx)
        val location: Location? = withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
            try {
                val priority = if (AutoAttendanceScheduler.hasFineLocationPermission(ctx)) {
                    Priority.PRIORITY_HIGH_ACCURACY
                } else {
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY
                }
                fusedClient.getCurrentLocation(priority, cts.token).await()
            } catch (e: Exception) {
                Log.w(TAG, "getCurrentLocation error", e)
                null
            }
        }
        cts.cancel()

        if (location == null) {
            Log.w(TAG, "Location unavailable for tech=$techId jenis=$jenis")
            return
        }

        val now = System.currentTimeMillis()
        val todayKey = EmployeePayrollCalculator.dateKeyForMillis(now)
        val schedule = AutoAttendanceRules.resolveSchedule(tech, config)
        val distanceMeters = AutoAttendanceRules.computeDistanceMeters(
            location.latitude,
            location.longitude,
            shopLat,
            shopLng
        )
        val inRadius = distanceMeters <= schedule.radiusMeters
        val isMock = isMockLocation(location)

        val check = LokasiCek(
            teknisiId = tech.id,
            waktu = now,
            jenis = jenis,
            dalamRadius = inRadius,
            jarak = distanceMeters,
            mockLocation = isMock,
            updatedAt = now
        )
        val insertedId = dao.insertLokasiCek(check).toInt()
        val savedCheck = check.copy(id = insertedId)

        val syncManager = FirestoreSyncManager.getInstance(ctx)
        syncManager.pushLokasiCek(savedCheck, tech)

        val existingAttendance = dao.getAttendanceForTechnicianAndDate(tech.id, todayKey)
        val checksToday = dao.getLokasiCekForTechInRange(
            tech.id,
            AutoAttendanceRules.startOfDayMillis(now),
            AutoAttendanceRules.endOfDayMillis(now)
        ).filter { it.id != savedCheck.id }

        val evaluation = AutoAttendanceRules.evaluateCheck(
            check = savedCheck,
            tech = tech,
            schedule = schedule,
            existingAttendance = existingAttendance,
            previousChecksToday = checksToday
        )

        if (evaluation.shouldSaveAttendance && evaluation.updatedAttendance != null) {
            dao.upsertAttendance(evaluation.updatedAttendance)
            syncManager.pushEmployeeAttendance(evaluation.updatedAttendance)
            if (jenis == JenisLokasiCek.MASUK) {
                AutoAttendancePreferences.setLateRunningDate(ctx, tech.id, null)
            }
            if (jenis == JenisLokasiCek.PULANG) {
                AutoAttendancePreferences.markPulangStoppedToday(ctx, tech.id, todayKey)
            }
        }

        if (evaluation.isLateRunning) {
            AutoAttendancePreferences.setLateRunningDate(ctx, tech.id, todayKey)
            if (evaluation.shouldNotifyLateRunning &&
                !AutoAttendancePreferences.wasLateNotifiedToday(ctx, tech.id, todayKey)
            ) {
                AutoAttendancePreferences.markLateNotifiedToday(ctx, tech.id, todayKey)
                AppNotificationHelper.showAutoAttendanceAlert(
                    context = ctx,
                    notificationId = 2203,
                    title = AutoAttendanceRules.STATUS_LATE_RUNNING,
                    message = evaluation.notificationMessage
                        ?: "Anda belum terdeteksi di radius toko setelah jam masuk."
                )
            }
        }

        if (evaluation.shouldNotifyNeedsVerification && !evaluation.notificationMessage.isNullOrBlank()) {
            AppNotificationHelper.showAutoAttendanceAlert(
                context = ctx,
                notificationId = 2204,
                title = "Absensi Perlu Verifikasi",
                message = evaluation.notificationMessage
            )
        }

        if (evaluation.shouldNotifyBreakReturnTimeout &&
            !evaluation.notificationMessage.isNullOrBlank() &&
            !AutoAttendancePreferences.wasBreakTimeoutNotifiedToday(ctx, tech.id, todayKey)
        ) {
            AutoAttendancePreferences.markBreakTimeoutNotifiedToday(ctx, tech.id, todayKey)
            AppNotificationHelper.showAutoAttendanceAlert(
                context = ctx,
                notificationId = 2205,
                title = "Belum Kembali dari Istirahat",
                message = evaluation.notificationMessage
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun isMockLocation(location: Location): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            location.isFromMockProvider
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

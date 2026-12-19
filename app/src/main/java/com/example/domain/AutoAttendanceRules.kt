package com.example.domain

import com.example.data.EmployeeAttendance
import com.example.data.JenisLokasiCek
import com.example.data.LokasiCek
import com.example.data.PayrollConfig
import com.example.data.Technician
import java.util.Calendar
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class EffectiveWorkSchedule(
    val jamMasuk: String,
    val jamIstirahatMulai: String,
    val jamIstirahatSelesai: String,
    val jamPulang: String,
    val lateToleranceMinutes: Int,
    val checkInIntervalMinutes: Int,
    val checkOutIntervalMinutes: Int,
    val postCheckoutVerifyMinutes: Int,
    val radiusMeters: Int
)

data class ScheduledLocationAlarm(
    val triggerAtMillis: Long,
    val jenis: JenisLokasiCek,
    val dateKey: String
)

data class AttendanceEvaluationResult(
    val updatedAttendance: EmployeeAttendance? = null,
    val shouldSaveAttendance: Boolean = false,
    val isLateRunning: Boolean = false,
    val shouldNotifyLateRunning: Boolean = false,
    val shouldNotifyNeedsVerification: Boolean = false,
    val shouldNotifyBreakReturnTimeout: Boolean = false,
    val breakEndWindowCompleted: Boolean = false,
    val notificationMessage: String? = null
)

object AutoAttendanceRules {
    const val SOURCE_AUTO = "AUTO"
    const val SOURCE_MANUAL = "MANUAL"

    const val STATUS_EARLY_CHECKOUT = "PULANG_AWAL"
    const val STATUS_NEEDS_VERIFICATION = "PERLU_VERIFIKASI"
    const val STATUS_LATE_RUNNING = "Terlambat (berjalan)"

    const val NOTE_OUTSIDE_AT_CHECKOUT_WINDOW = "di luar toko saat jendela pulang dibuka"
    const val NOTE_STILL_INSIDE_PAST_VERIFY = "masih di radius toko melewati batas verifikasi pulang"
    const val NOTE_LATE_BREAK_RETURN = "Terlambat kembali istirahat"
    const val NOTE_MOCK_LOCATION = "Lokasi palsu (mock location) terdeteksi"

    const val DEFAULT_BREAK_START = "12:00"
    const val DEFAULT_BREAK_END = "13:00"
    const val DEFAULT_WORK_END = "17:00"
    const val DEFAULT_RADIUS_METERS = 100
    const val DEFAULT_CHECK_IN_INTERVAL_MIN = 5
    const val DEFAULT_CHECK_OUT_INTERVAL_MIN = 10
    const val DEFAULT_POST_CHECKOUT_VERIFY_MIN = 60
    const val BREAK_RETURN_WINDOW_MINUTES = 30

    private const val EARTH_RADIUS_METERS = 6371000.0

    fun formatHourMinute(hour: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun parseHourMinute(raw: String?, fallbackHour: Int, fallbackMinute: Int): Pair<Int, Int> {
        if (raw.isNullOrBlank()) return fallbackHour to fallbackMinute
        val parts = raw.trim().split(":")
        if (parts.size != 2) return fallbackHour to fallbackMinute
        val h = parts[0].toIntOrNull() ?: return fallbackHour to fallbackMinute
        val m = parts[1].toIntOrNull() ?: return fallbackHour to fallbackMinute
        if (h !in 0..23 || m !in 0..59) return fallbackHour to fallbackMinute
        return h to m
    }

    fun isValidHourMinute(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        val parts = trimmed.split(":")
        if (parts.size != 2) return false
        val h = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        return h in 0..23 && m in 0..59
    }

    fun resolveSchedule(tech: Technician?, config: PayrollConfig): EffectiveWorkSchedule {
        val defaultStart = formatHourMinute(config.workStartHour, config.workStartMinute)
        val jamMasuk = tech?.jamMasuk?.trim()?.takeIf { it.isNotBlank() && isValidHourMinute(it) } ?: defaultStart
        val jamIstirahatMulai = tech?.jamIstirahatMulai?.trim()?.takeIf { it.isNotBlank() && isValidHourMinute(it) }
            ?: config.defaultBreakStart.takeIf { it.isNotBlank() && isValidHourMinute(it) }
            ?: DEFAULT_BREAK_START
        val jamIstirahatSelesai = tech?.jamIstirahatSelesai?.trim()?.takeIf { it.isNotBlank() && isValidHourMinute(it) }
            ?: config.defaultBreakEnd.takeIf { it.isNotBlank() && isValidHourMinute(it) }
            ?: DEFAULT_BREAK_END
        val jamPulang = tech?.jamPulang?.trim()?.takeIf { it.isNotBlank() && isValidHourMinute(it) }
            ?: config.defaultWorkEnd.takeIf { it.isNotBlank() && isValidHourMinute(it) }
            ?: DEFAULT_WORK_END

        return EffectiveWorkSchedule(
            jamMasuk = jamMasuk,
            jamIstirahatMulai = jamIstirahatMulai,
            jamIstirahatSelesai = jamIstirahatSelesai,
            jamPulang = jamPulang,
            lateToleranceMinutes = config.lateToleranceMinutes.coerceAtLeast(0),
            checkInIntervalMinutes = config.checkInIntervalMinutes.coerceAtLeast(1),
            checkOutIntervalMinutes = config.checkOutIntervalMinutes.coerceAtLeast(1),
            postCheckoutVerifyMinutes = config.postCheckoutVerifyMinutes.coerceAtLeast(1),
            radiusMeters = config.attendanceRadiusMeters.coerceAtLeast(10)
        )
    }

    fun computeDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2.0).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2.0).pow(2)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun isWorkday(millis: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY
    }

    fun timeAtDate(baseDayMillis: Long, hourMinute: String, fallbackHour: Int, fallbackMinute: Int): Long {
        val (hour, minute) = parseHourMinute(hourMinute, fallbackHour, fallbackMinute)
        return Calendar.getInstance().apply {
            timeInMillis = baseDayMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun startOfDayMillis(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun endOfDayMillis(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis

    fun calculateLateMinutes(
        checkInMillis: Long,
        jamMasuk: String,
        toleranceMinutes: Int
    ): Int {
        val scheduledStart = timeAtDate(checkInMillis, jamMasuk, 9, 0)
        val deadline = scheduledStart + toleranceMinutes.coerceAtLeast(0) * 60_000L
        return if (checkInMillis > deadline) {
            ((checkInMillis - deadline) / 60_000L).toInt().coerceAtLeast(1)
        } else {
            0
        }
    }

    fun formatTimeHourMinute(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return formatHourMinute(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    fun isBreakEndWindowDone(
        nowMillis: Long,
        schedule: EffectiveWorkSchedule,
        checksToday: List<LokasiCek>
    ): Boolean {
        val breakEnd = timeAtDate(nowMillis, schedule.jamIstirahatSelesai, 13, 0)
        val breakEndLimit = breakEnd + BREAK_RETURN_WINDOW_MINUTES * 60_000L
        if (nowMillis > breakEndLimit) return true
        return checksToday.any { check ->
            check.jenis == JenisLokasiCek.ISTIRAHAT_SELESAI &&
                (check.dalamRadius || check.waktu >= breakEndLimit)
        }
    }

    private fun appendNote(existing: String, addition: String): String {
        val trimmedExisting = existing.trim()
        val trimmedAddition = addition.trim()
        if (trimmedAddition.isEmpty()) return trimmedExisting
        if (trimmedExisting.isEmpty()) return trimmedAddition
        if (trimmedExisting.contains(trimmedAddition, ignoreCase = true)) return trimmedExisting
        return "$trimmedExisting; $trimmedAddition"
    }

    /**
     * Evaluasi satu hasil cek lokasi berdasarkan seluruh aturan deteksi otomatis.
     * Absen manual yang sudah ada tidak akan ditimpa pada kolom check-in / check-out manualnya.
     */
    fun evaluateCheck(
        check: LokasiCek,
        tech: Technician,
        schedule: EffectiveWorkSchedule,
        existingAttendance: EmployeeAttendance?,
        previousChecksToday: List<LokasiCek>
    ): AttendanceEvaluationResult {
        val dateKey = EmployeePayrollCalculator.dateKeyForMillis(check.waktu)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(check.waktu).weekCode
        val idKey = EmployeePayrollCalculator.identityKey(tech.userEmail, tech.name)
        val scheduledStart = timeAtDate(check.waktu, schedule.jamMasuk, 9, 0)
        val lateDeadline = scheduledStart + schedule.lateToleranceMinutes * 60_000L
        val breakStart = timeAtDate(check.waktu, schedule.jamIstirahatMulai, 12, 0)
        val workEnd = timeAtDate(check.waktu, schedule.jamPulang, 17, 0)
        val verifyLimit = workEnd + schedule.postCheckoutVerifyMinutes * 60_000L

        // Mock location -> selalu tandai PERLU_VERIFIKASI
        if (check.mockLocation) {
            val base = existingAttendance ?: EmployeeAttendance(
                attendanceCode = EmployeePayrollCalculator.buildAttendanceCode(idKey, dateKey),
                technicianId = tech.id,
                technicianName = tech.name,
                userEmail = tech.userEmail,
                dateKey = dateKey,
                weekCode = weekCode,
                checkInAt = check.waktu,
                status = STATUS_NEEDS_VERIFICATION,
                sumber = SOURCE_AUTO,
                notes = NOTE_MOCK_LOCATION,
                updatedAt = check.waktu
            )
            val updated = base.copy(
                status = STATUS_NEEDS_VERIFICATION,
                notes = appendNote(base.notes, NOTE_MOCK_LOCATION),
                updatedAt = check.waktu
            )
            return AttendanceEvaluationResult(
                updatedAttendance = updated,
                shouldSaveAttendance = true,
                shouldNotifyNeedsVerification = true,
                notificationMessage = "Absensi perlu verifikasi: lokasi palsu terdeteksi."
            )
        }

        return when (check.jenis) {
            JenisLokasiCek.MASUK -> {
                // Jika sudah absen masuk (manual atau auto), tidak perlu ubah check-in
                if (existingAttendance != null && existingAttendance.checkInAt > 0L) {
                    return AttendanceEvaluationResult()
                }
                if (check.dalamRadius && check.waktu <= breakStart) {
                    val lateMinutes = calculateLateMinutes(check.waktu, schedule.jamMasuk, schedule.lateToleranceMinutes)
                    val isLate = lateMinutes > 0
                    val status = if (isLate) {
                        EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE
                    } else {
                        EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT
                    }
                    val attendance = EmployeeAttendance(
                        attendanceCode = EmployeePayrollCalculator.buildAttendanceCode(idKey, dateKey),
                        technicianId = tech.id,
                        technicianName = tech.name,
                        userEmail = tech.userEmail,
                        dateKey = dateKey,
                        weekCode = weekCode,
                        checkInAt = check.waktu,
                        checkOutAt = null,
                        isLate = isLate,
                        lateMinutes = lateMinutes,
                        status = status,
                        sumber = SOURCE_AUTO,
                        checkOutSource = null,
                        notes = if (isLate) "Absen otomatis (telat $lateMinutes mnt)" else "Absen otomatis",
                        updatedAt = check.waktu
                    )
                    AttendanceEvaluationResult(
                        updatedAttendance = attendance,
                        shouldSaveAttendance = true,
                        isLateRunning = false
                    )
                } else {
                    val lateRunning = check.waktu > lateDeadline
                    AttendanceEvaluationResult(
                        isLateRunning = lateRunning,
                        shouldNotifyLateRunning = lateRunning,
                        notificationMessage = if (lateRunning) {
                            "$STATUS_LATE_RUNNING — belum terdeteksi di radius toko. Segera masuk atau gunakan absen manual."
                        } else null
                    )
                }
            }

            JenisLokasiCek.ISTIRAHAT_MULAI -> {
                // Titik pencatatan saja; tidak mengubah gaji atau status hadir
                AttendanceEvaluationResult()
            }

            JenisLokasiCek.ISTIRAHAT_SELESAI -> {
                val breakEnd = timeAtDate(check.waktu, schedule.jamIstirahatSelesai, 13, 0)
                val breakEndLimit = breakEnd + BREAK_RETURN_WINDOW_MINUTES * 60_000L
                val jamCek = formatTimeHourMinute(check.waktu)

                when {
                    check.dalamRadius -> {
                        val lateMin = if (check.waktu > breakEnd) {
                            ((check.waktu - breakEnd) / 60_000L).toInt().coerceAtLeast(0)
                        } else {
                            0
                        }
                        if (lateMin > 0 && existingAttendance != null) {
                            val noteText = "Kembali istirahat jam $jamCek (telat $lateMin mnt)"
                            val updated = existingAttendance.copy(
                                notes = appendNote(existingAttendance.notes, noteText),
                                updatedAt = check.waktu
                            )
                            AttendanceEvaluationResult(
                                updatedAttendance = updated,
                                shouldSaveAttendance = true,
                                breakEndWindowCompleted = true
                            )
                        } else {
                            // Tepat waktu atau sebelum jam selesai: tidak ada catatan, jendela selesai
                            AttendanceEvaluationResult(
                                breakEndWindowCompleted = true
                            )
                        }
                    }

                    check.waktu >= breakEndLimit -> {
                        val noteText = "Belum kembali dari istirahat sampai $jamCek"
                        val updated = existingAttendance?.copy(
                            notes = appendNote(existingAttendance.notes, noteText),
                            updatedAt = check.waktu
                        )
                        AttendanceEvaluationResult(
                            updatedAttendance = updated,
                            shouldSaveAttendance = updated != null,
                            shouldNotifyBreakReturnTimeout = true,
                            breakEndWindowCompleted = true,
                            notificationMessage = "Anda belum kembali dari istirahat sampai $jamCek."
                        )
                    }

                    else -> AttendanceEvaluationResult(breakEndWindowCompleted = false)
                }
            }

            JenisLokasiCek.PULANG -> {
                val base = existingAttendance ?: return AttendanceEvaluationResult()
                // Jangan timpa check-out yang sudah tercatat (manual atau auto)
                if (base.checkOutAt != null) return AttendanceEvaluationResult()

                val priorPulangChecks = previousChecksToday.filter { it.jenis == JenisLokasiCek.PULANG }
                val isFirstPulangCheck = priorPulangChecks.isEmpty()

                when {
                    // Cek PULANG pertama sudah di luar radius -> checkOutAt = null, PERLU_VERIFIKASI
                    isFirstPulangCheck && !check.dalamRadius -> {
                        val updated = base.copy(
                            checkOutAt = null,
                            status = STATUS_NEEDS_VERIFICATION,
                            checkOutSource = SOURCE_AUTO,
                            notes = appendNote(base.notes, NOTE_OUTSIDE_AT_CHECKOUT_WINDOW),
                            updatedAt = check.waktu
                        )
                        AttendanceEvaluationResult(
                            updatedAttendance = updated,
                            shouldSaveAttendance = true,
                            shouldNotifyNeedsVerification = true,
                            notificationMessage = "Absen pulang perlu verifikasi: $NOTE_OUTSIDE_AT_CHECKOUT_WINDOW."
                        )
                    }
                    // Cek PULANG berikutnya pertama yang di luar radius -> check-out otomatis sah
                    !isFirstPulangCheck && !check.dalamRadius -> {
                        val updated = base.copy(
                            checkOutAt = check.waktu,
                            checkOutSource = SOURCE_AUTO,
                            notes = appendNote(base.notes, "Pulang otomatis"),
                            updatedAt = check.waktu
                        )
                        AttendanceEvaluationResult(
                            updatedAttendance = updated,
                            shouldSaveAttendance = true
                        )
                    }
                    // Masih di radius sampai melewati batas verifikasi -> checkOutAt = null, PERLU_VERIFIKASI
                    check.dalamRadius && check.waktu >= verifyLimit -> {
                        val updated = base.copy(
                            checkOutAt = null,
                            status = STATUS_NEEDS_VERIFICATION,
                            checkOutSource = SOURCE_AUTO,
                            notes = appendNote(base.notes, NOTE_STILL_INSIDE_PAST_VERIFY),
                            updatedAt = check.waktu
                        )
                        AttendanceEvaluationResult(
                            updatedAttendance = updated,
                            shouldSaveAttendance = true,
                            shouldNotifyNeedsVerification = true,
                            notificationMessage = "Absen pulang perlu verifikasi: masih berada di toko melewati batas verifikasi."
                        )
                    }
                    else -> AttendanceEvaluationResult()
                }
            }
        }
    }

    /**
     * Menghitung jadwal alarm berikutnya untuk teknisi berdasarkan jadwalnya.
     * Hanya hari kerja (Senin–Sabtu). Mengabaikan jam tutup toko.
     */
    fun computeNextAlarm(
        nowMillis: Long,
        schedule: EffectiveWorkSchedule,
        checkedInToday: Boolean,
        checkedOutToday: Boolean,
        breakStartDoneToday: Boolean,
        breakEndDoneToday: Boolean,
        pulangStoppedToday: Boolean
    ): ScheduledLocationAlarm? {
        val candidates = mutableListOf<ScheduledLocationAlarm>()

        if (isWorkday(nowMillis)) {
            val todayKey = EmployeePayrollCalculator.dateKeyForMillis(nowMillis)
            val startMasuk = timeAtDate(nowMillis, schedule.jamMasuk, 9, 0)
            val breakStart = timeAtDate(nowMillis, schedule.jamIstirahatMulai, 12, 0)
            val breakEnd = timeAtDate(nowMillis, schedule.jamIstirahatSelesai, 13, 0)
            val breakEndLimit = breakEnd + BREAK_RETURN_WINDOW_MINUTES * 60_000L
            val workEnd = timeAtDate(nowMillis, schedule.jamPulang, 17, 0)
            val verifyLimit = workEnd + schedule.postCheckoutVerifyMinutes * 60_000L

            if (!checkedInToday) {
                val intervalMs = schedule.checkInIntervalMinutes * 60_000L
                val nextMasuk = nextIntervalTrigger(nowMillis, startMasuk, breakStart, intervalMs)
                if (nextMasuk != null) {
                    candidates.add(ScheduledLocationAlarm(nextMasuk, JenisLokasiCek.MASUK, todayKey))
                }
            }
            if (!breakStartDoneToday && breakStart > nowMillis - 60_000L) {
                if (breakStart >= nowMillis) {
                    candidates.add(ScheduledLocationAlarm(breakStart, JenisLokasiCek.ISTIRAHAT_MULAI, todayKey))
                }
            }
            if (!breakEndDoneToday) {
                val intervalMs = schedule.checkInIntervalMinutes * 60_000L
                val nextBreakEnd = nextIntervalTrigger(nowMillis, breakEnd, breakEndLimit, intervalMs)
                if (nextBreakEnd != null) {
                    candidates.add(ScheduledLocationAlarm(nextBreakEnd, JenisLokasiCek.ISTIRAHAT_SELESAI, todayKey))
                }
            }
            if (!checkedOutToday && !pulangStoppedToday) {
                val intervalMs = schedule.checkOutIntervalMinutes * 60_000L
                val nextPulang = nextIntervalTrigger(nowMillis, workEnd, verifyLimit, intervalMs)
                if (nextPulang != null) {
                    candidates.add(ScheduledLocationAlarm(nextPulang, JenisLokasiCek.PULANG, todayKey))
                }
            }
        }

        val earliestToday = candidates.minByOrNull { it.triggerAtMillis }
        if (earliestToday != null) return earliestToday

        // Jika tidak ada lagi jendela hari ini, jadwalkan MASUK di hari kerja berikutnya (skip Minggu)
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfDayMillis(nowMillis)
            add(Calendar.DAY_OF_YEAR, 1)
        }
        while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val nextDayMasuk = timeAtDate(cal.timeInMillis, schedule.jamMasuk, 9, 0)
        val nextDayKey = EmployeePayrollCalculator.dateKeyForMillis(nextDayMasuk)
        return ScheduledLocationAlarm(nextDayMasuk, JenisLokasiCek.MASUK, nextDayKey)
    }

    private fun nextIntervalTrigger(
        nowMillis: Long,
        windowStart: Long,
        windowEnd: Long,
        intervalMs: Long
    ): Long? {
        if (nowMillis > windowEnd) return null
        if (nowMillis < windowStart) return windowStart
        val elapsed = nowMillis - windowStart
        val steps = (elapsed / intervalMs) + 1
        val next = windowStart + steps * intervalMs
        return if (next <= windowEnd) next else null
    }
}

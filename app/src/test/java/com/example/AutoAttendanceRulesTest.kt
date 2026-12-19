package com.example

import com.example.data.EmployeeAttendance
import com.example.data.JenisLokasiCek
import com.example.data.LokasiCek
import com.example.data.PayrollConfig
import com.example.data.Technician
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AutoAttendanceRulesTest {

    private fun millisOn(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private val defaultConfig = PayrollConfig(
        workStartHour = 9,
        workStartMinute = 0,
        lateToleranceMinutes = 15,
        absensiOtomatisAktif = true,
        shopLatitude = -6.200000,
        shopLongitude = 106.816666,
        attendanceRadiusMeters = 100,
        defaultBreakStart = "12:00",
        defaultBreakEnd = "13:00",
        defaultWorkEnd = "17:00",
        checkInIntervalMinutes = 5,
        checkOutIntervalMinutes = 10,
        postCheckoutVerifyMinutes = 60
    )

    private val defaultTech = Technician(
        id = 1,
        name = "Budi",
        userEmail = "budi@example.com",
        dailyRate = 100000.0
    )

    @Test
    fun resolveSchedule_usesTechnicianOverrideAndFallback() {
        val customTech = defaultTech.copy(jamMasuk = "08:30", jamPulang = "16:30")
        val resolved = AutoAttendanceRules.resolveSchedule(customTech, defaultConfig)
        assertEquals("08:30", resolved.jamMasuk)
        assertEquals("12:00", resolved.jamIstirahatMulai)
        assertEquals("13:00", resolved.jamIstirahatSelesai)
        assertEquals("16:30", resolved.jamPulang)
        assertEquals(100, resolved.radiusMeters)
    }

    @Test
    fun computeDistanceMeters_samePointIsZero_andKnownDistanceAccurate() {
        assertEquals(0.0, AutoAttendanceRules.computeDistanceMeters(-6.2, 106.8, -6.2, 106.8), 0.01)
        val dist = AutoAttendanceRules.computeDistanceMeters(-6.2000, 106.8166, -6.2009, 106.8166)
        assertTrue("Expected ~100m, got $dist", dist in 95.0..105.0)
    }

    @Test
    fun evaluateCheck_masukInRadiusOnTime_setsAutoPresent() {
        val t = millisOn(2026, Calendar.MAY, 11, 9, 10) // Monday 09:10 (within 09:15 tolerance)
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(1, defaultTech.id, t, JenisLokasiCek.MASUK, dalamRadius = true, jarak = 20.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, null, emptyList())

        assertTrue(result.shouldSaveAttendance)
        assertNotNull(result.updatedAttendance)
        assertEquals(EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT, result.updatedAttendance?.status)
        assertEquals(AutoAttendanceRules.SOURCE_AUTO, result.updatedAttendance?.sumber)
        assertFalse(result.updatedAttendance?.isLate ?: true)
        assertEquals(0, result.updatedAttendance?.lateMinutes)
    }

    @Test
    fun evaluateCheck_masukInRadiusLate_calculatesLateMinutesFromTolerance() {
        val t = millisOn(2026, Calendar.MAY, 11, 9, 27) // 12 min past 09:15
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(1, defaultTech.id, t, JenisLokasiCek.MASUK, dalamRadius = true, jarak = 25.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, null, emptyList())

        assertTrue(result.shouldSaveAttendance)
        assertEquals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, result.updatedAttendance?.status)
        assertTrue(result.updatedAttendance?.isLate == true)
        assertEquals(12, result.updatedAttendance?.lateMinutes)
    }

    @Test
    fun evaluateCheck_masukOutsideRadiusPastTolerance_setsLateRunningAndNotifies() {
        val t = millisOn(2026, Calendar.MAY, 11, 9, 20)
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(1, defaultTech.id, t, JenisLokasiCek.MASUK, dalamRadius = false, jarak = 400.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, null, emptyList())

        assertFalse(result.shouldSaveAttendance)
        assertTrue(result.isLateRunning)
        assertTrue(result.shouldNotifyLateRunning)
        assertTrue(result.notificationMessage?.contains(AutoAttendanceRules.STATUS_LATE_RUNNING) == true)
    }

    @Test
    fun evaluateCheck_firstPulangOutsideRadius_marksNeedsVerification() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val outCheckTime = millisOn(2026, Calendar.MAY, 11, 17, 0)
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(2, defaultTech.id, outCheckTime, JenisLokasiCek.PULANG, dalamRadius = false, jarak = 500.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, emptyList())

        assertTrue(result.shouldSaveAttendance)
        assertNull(result.updatedAttendance?.checkOutAt)
        assertEquals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, result.updatedAttendance?.status)
        assertTrue(result.updatedAttendance?.notes?.contains(AutoAttendanceRules.NOTE_OUTSIDE_AT_CHECKOUT_WINDOW) == true)
        assertTrue(result.shouldNotifyNeedsVerification)
    }

    @Test
    fun evaluateCheck_secondPulangOutsideRadius_setsValidCheckOut() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val firstPulang = millisOn(2026, Calendar.MAY, 11, 17, 0)
        val secondPulang = millisOn(2026, Calendar.MAY, 11, 17, 10)
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val prior = listOf(
            LokasiCek(2, defaultTech.id, firstPulang, JenisLokasiCek.PULANG, dalamRadius = true, jarak = 15.0)
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(3, defaultTech.id, secondPulang, JenisLokasiCek.PULANG, dalamRadius = false, jarak = 250.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, prior)

        assertTrue(result.shouldSaveAttendance)
        assertEquals(secondPulang, result.updatedAttendance?.checkOutAt)
        assertEquals(AutoAttendanceRules.SOURCE_AUTO, result.updatedAttendance?.checkOutSource)
    }

    @Test
    fun evaluateCheck_pulangStillInsidePastVerifyLimit_marksNeedsVerification() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val pastLimit = millisOn(2026, Calendar.MAY, 11, 18, 0) // 60 min after 17:00
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val prior = listOf(
            LokasiCek(2, defaultTech.id, millisOn(2026, Calendar.MAY, 11, 17, 0), JenisLokasiCek.PULANG, dalamRadius = true, jarak = 10.0)
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(3, defaultTech.id, pastLimit, JenisLokasiCek.PULANG, dalamRadius = true, jarak = 10.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, prior)

        assertTrue(result.shouldSaveAttendance)
        assertNull(result.updatedAttendance?.checkOutAt)
        assertEquals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, result.updatedAttendance?.status)
    }

    @Test
    fun evaluateCheck_breakEndInRadiusOnTime_noNoteAndCompletesWindow() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val breakEnd = millisOn(2026, Calendar.MAY, 11, 13, 0)
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(4, defaultTech.id, breakEnd, JenisLokasiCek.ISTIRAHAT_SELESAI, dalamRadius = true, jarak = 15.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, emptyList())

        assertFalse(result.shouldSaveAttendance)
        assertTrue(result.breakEndWindowCompleted)
        assertFalse(result.shouldNotifyBreakReturnTimeout)
        assertTrue(AutoAttendanceRules.isBreakEndWindowDone(breakEnd, schedule, listOf(check)))
    }

    @Test
    fun evaluateCheck_breakEndOutsideBeforeLimit_keepsPollingWithoutNote() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val breakEnd = millisOn(2026, Calendar.MAY, 11, 13, 0)
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(4, defaultTech.id, breakEnd, JenisLokasiCek.ISTIRAHAT_SELESAI, dalamRadius = false, jarak = 300.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, emptyList())

        assertFalse(result.shouldSaveAttendance)
        assertFalse(result.breakEndWindowCompleted)
        assertFalse(result.shouldNotifyBreakReturnTimeout)
        assertFalse(AutoAttendanceRules.isBreakEndWindowDone(breakEnd + 10_000L, schedule, listOf(check)))

        val next = AutoAttendanceRules.computeNextAlarm(
            nowMillis = breakEnd + 10_000L,
            schedule = schedule,
            checkedInToday = true,
            checkedOutToday = false,
            breakStartDoneToday = true,
            breakEndDoneToday = false,
            pulangStoppedToday = false
        )
        assertNotNull(next)
        assertEquals(JenisLokasiCek.ISTIRAHAT_SELESAI, next?.jenis)
        assertEquals(millisOn(2026, Calendar.MAY, 11, 13, 5), next?.triggerAtMillis)
    }

    @Test
    fun evaluateCheck_breakEndInsideAfterEnd_recordsLateReturnNoteWithoutChangingStatus() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val returnTime = millisOn(2026, Calendar.MAY, 11, 13, 15)
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(5, defaultTech.id, returnTime, JenisLokasiCek.ISTIRAHAT_SELESAI, dalamRadius = true, jarak = 20.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, emptyList())

        assertTrue(result.shouldSaveAttendance)
        assertTrue(result.breakEndWindowCompleted)
        assertFalse(result.shouldNotifyBreakReturnTimeout)
        assertEquals(EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT, result.updatedAttendance?.status)
        assertTrue(result.updatedAttendance?.notes?.contains("Kembali istirahat jam 13:15 (telat 15 mnt)") == true)
        assertTrue(AutoAttendanceRules.isBreakEndWindowDone(returnTime, schedule, listOf(check)))

        val next = AutoAttendanceRules.computeNextAlarm(
            nowMillis = returnTime + 5_000L,
            schedule = schedule,
            checkedInToday = true,
            checkedOutToday = false,
            breakStartDoneToday = true,
            breakEndDoneToday = true,
            pulangStoppedToday = false
        )
        assertEquals(JenisLokasiCek.PULANG, next?.jenis)
    }

    @Test
    fun evaluateCheck_breakEndOutsideAt30MinLimit_recordsTimeoutAndNotifiesWithoutChangingStatus() {
        val inTime = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val limitTime = millisOn(2026, Calendar.MAY, 11, 13, 30)
        val existing = EmployeeAttendance(
            attendanceCode = "ATT-1",
            technicianId = defaultTech.id,
            technicianName = defaultTech.name,
            userEmail = defaultTech.userEmail,
            dateKey = EmployeePayrollCalculator.dateKeyForMillis(inTime),
            weekCode = EmployeePayrollCalculator.getWorkWeekBounds(inTime).weekCode,
            checkInAt = inTime,
            status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            sumber = AutoAttendanceRules.SOURCE_AUTO
        )
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(6, defaultTech.id, limitTime, JenisLokasiCek.ISTIRAHAT_SELESAI, dalamRadius = false, jarak = 450.0)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, existing, emptyList())

        assertTrue(result.shouldSaveAttendance)
        assertTrue(result.breakEndWindowCompleted)
        assertTrue(result.shouldNotifyBreakReturnTimeout)
        assertEquals(EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT, result.updatedAttendance?.status)
        assertTrue(result.updatedAttendance?.notes?.contains("Belum kembali dari istirahat sampai 13:30") == true)
        assertTrue(AutoAttendanceRules.isBreakEndWindowDone(limitTime, schedule, listOf(check)))
    }

    @Test
    fun evaluateCheck_mockLocation_alwaysNeedsVerification() {
        val t = millisOn(2026, Calendar.MAY, 11, 8, 55)
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val check = LokasiCek(5, defaultTech.id, t, JenisLokasiCek.MASUK, dalamRadius = true, jarak = 5.0, mockLocation = true)
        val result = AutoAttendanceRules.evaluateCheck(check, defaultTech, schedule, null, emptyList())

        assertTrue(result.shouldSaveAttendance)
        assertEquals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, result.updatedAttendance?.status)
        assertTrue(result.shouldNotifyNeedsVerification)
    }

    @Test
    fun computeNextAlarm_skipsSundayToMonday() {
        val sundayMorning = millisOn(2026, Calendar.MAY, 10, 8, 0) // Sunday
        val schedule = AutoAttendanceRules.resolveSchedule(defaultTech, defaultConfig)
        val next = AutoAttendanceRules.computeNextAlarm(
            nowMillis = sundayMorning,
            schedule = schedule,
            checkedInToday = false,
            checkedOutToday = false,
            breakStartDoneToday = false,
            breakEndDoneToday = false,
            pulangStoppedToday = false
        )
        assertNotNull(next)
        assertEquals(JenisLokasiCek.MASUK, next?.jenis)
        val cal = Calendar.getInstance().apply { timeInMillis = next!!.triggerAtMillis }
        assertEquals(Calendar.MONDAY, cal.get(Calendar.DAY_OF_WEEK))
        assertEquals(9, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
    }
}

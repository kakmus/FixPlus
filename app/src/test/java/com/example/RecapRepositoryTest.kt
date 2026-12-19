package com.example

import com.example.data.Bon
import com.example.data.BonPotongan
import com.example.data.EmployeeAttendance
import com.example.data.EmployeeRequest
import com.example.data.Ijin
import com.example.data.IjinStatus
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.RecapAggregator
import com.example.data.RepairRecord
import com.example.data.SnapshotPeriode
import com.example.data.SnapshotStatus
import com.example.data.Technician
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.model.RepairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RecapRepositoryTest {

    private val tz: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0): Long {
        return Calendar.getInstance(tz).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `net salary formula applies snapshot rates unpaid approved ijin warranty zero points and bon deduction`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(mon, tz).weekCode

        // Latest dailyRate in technician table is 999_000 -> MUST be ignored in favor of snapshot (100_000)
        val tech = Technician(id = 1, name = "Budi", dailyRate = 999_000.0)
        val snapshot = SnapshotPeriode(
            id = 1,
            periode = weekCode,
            teknisiId = 1,
            tarifHarian = 100_000.0,
            nilaiPoin = 2_000.0,
            targetPoin = 50,
            nominalBonus = 50_000.0
        )

        // Present 4 days (Mon, Tue, Wed, Thu)
        val attendances = listOf(14, 15, 16, 17).mapIndexed { idx, day ->
            val ts = millis(2026, 12, day, 8, 55)
            val dk = EmployeePayrollCalculator.dateKeyForMillis(ts, tz)
            EmployeeAttendance(
                id = idx + 1,
                attendanceCode = "ATT_1_$dk",
                technicianId = 1,
                technicianName = "Budi",
                dateKey = dk,
                weekCode = weekCode,
                checkInAt = ts,
                status = "HADIR"
            )
        }

        // Approved Ijin on Friday (18) -> MUST NOT be paid
        val ijinList = listOf(
            Ijin(
                id = 1,
                teknisiId = 1,
                tanggal = millis(2026, 12, 18, 9, 0),
                alasan = "Urusan keluarga",
                status = IjinStatus.DISETUJUI
            )
        )

        // Repairs: 1 normal (awardedPoints=40), 1 warranty claim (must be 0 even if pointsReward=30)
        val repairs = listOf(
            RepairRecord(
                id = 10,
                customerId = null,
                customerName = "Andi",
                customerPhone = "",
                deviceModel = "Samsung A54",
                damageDescription = "LCD",
                status = RepairStatus.DIAMBIL,
                technicianId = 1,
                technicianName = "Budi",
                awardedPoints = 40,
                completedAt = millis(2026, 12, 15, 14, 0),
                pointsAwardedAt = millis(2026, 12, 15, 14, 0),
                isWarrantyClaim = false
            ),
            RepairRecord(
                id = 11,
                customerId = null,
                customerName = "Sari",
                customerPhone = "",
                deviceModel = "Redmi Note",
                damageDescription = "Garansi LCD",
                status = RepairStatus.SELESAI,
                technicianId = 1,
                technicianName = "Budi",
                pointsReward = 30,
                awardedPoints = 30,
                completedAt = millis(2026, 12, 16, 15, 0),
                pointsAwardedAt = millis(2026, 12, 16, 15, 0),
                isWarrantyClaim = true
            )
        )

        // PointAdjustment +15 in same week -> totalPoints = 40 + 15 = 55 (>= target 50 -> bonus unlocked)
        val adjustments = listOf(
            PointAdjustment(
                id = 1,
                repairId = 10,
                technicianId = 1,
                deltaPoints = 15,
                reason = "Bonus kerumitan",
                createdBy = "Admin",
                createdAt = millis(2026, 12, 17, 16, 0)
            )
        )

        // Bon 200_000, potongan 75_000 this week -> sisa = 125_000
        val bon = Bon(id = 1, teknisiId = 1, tanggal = millis(2026, 12, 14, 10, 0), nominal = 200_000.0, keterangan = "Uang makan")
        val potongan = BonPotongan(id = 1, bonId = 1, tanggal = millis(2026, 12, 19, 17, 0), nominal = 75_000.0)

        val state = RecapAggregator.buildRecap(
            teknisiId = "1",
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = attendances,
            repairs = repairs,
            pointAdjustments = adjustments,
            ijinList = ijinList,
            employeeRequests = emptyList(),
            bonList = listOf(bon),
            bonPotonganList = listOf(potongan),
            snapshots = listOf(snapshot),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        assertEquals(1, state.ringkasan.size)
        assertEquals(4, state.kehadiran.size)
        assertEquals(1, state.ijin.size)
        assertEquals(1, state.bon.size)
        assertEquals(125_000.0, state.bon.first().sisaBon, 0.01)

        val payroll = state.gaji.single()
        assertTrue(payroll.hasSnapshot)
        assertEquals(SnapshotStatus.ADA, payroll.snapshotStatus)
        assertEquals("SNAPSHOT_PERIODE", payroll.snapshotSource)
        assertEquals(4, payroll.hariHadir)
        assertEquals(1, payroll.hariIjinDisetujui)
        assertEquals(2, payroll.hariTidakMasuk) // 6 work days - 4 present
        assertEquals(55, payroll.totalPoin)
        // (4 * 100_000) + (55 * 2_000) + 50_000 - 75_000 = 400_000 + 110_000 + 50_000 - 75_000 = 485_000
        assertEquals(400_000.0, payroll.gajiPokok!!, 0.01)
        assertEquals(110_000.0, payroll.pendapatanPoin!!, 0.01)
        assertEquals(50_000.0, payroll.bonusTarget!!, 0.01)
        assertEquals(75_000.0, payroll.potonganBon, 0.01)
        assertEquals(485_000.0, payroll.gajiBersih!!, 0.01)

        // Verify warranty repair has 0 points in both kerjaan and poin tabs
        val warrantyWork = state.kerjaan.first { it.repairId == 11 }
        assertEquals(0, warrantyWork.effectivePoints)
        val warrantyPoint = state.poin.first { it.sourceType == "SERVIS" && it.repairId == 11 }
        assertEquals(0, warrantyPoint.points)
    }

    @Test
    fun `missing snapshot never falls back to latest technician daily rate`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(mon, tz).weekCode

        val tech = Technician(id = 2, name = "Rizal", dailyRate = 150_000.0)
        val att = EmployeeAttendance(
            id = 1,
            attendanceCode = "ATT_2_2026-12-14",
            technicianId = 2,
            technicianName = "Rizal",
            dateKey = "2026-12-14",
            weekCode = weekCode,
            checkInAt = millis(2026, 12, 14, 8, 50),
            status = "HADIR"
        )

        val state = RecapAggregator.buildRecap(
            teknisiId = null,
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = listOf(att),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            ijinList = emptyList(),
            employeeRequests = emptyList(),
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = emptyList(),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        val payroll = state.gaji.single()
        assertFalse(payroll.hasSnapshot)
        assertEquals(SnapshotStatus.KOSONG, payroll.snapshotStatus)
        assertEquals("KOSONG", payroll.snapshotSource)
        assertNull(payroll.tarifHarian)
        assertNull(payroll.nilaiPoin)
        assertNull(payroll.targetPoin)
        assertNull(payroll.nominalBonus)
        assertNull(payroll.gajiPokok)
        assertNull(payroll.pendapatanPoin)
        assertNull(payroll.bonusTarget)
        assertNull(payroll.gajiBersih)
        val summary = state.ringkasan.single()
        assertFalse(summary.allWeeksHaveSnapshot)
        assertTrue(summary.isCompletelyEmpty)
        assertNull(summary.totalGajiBersih)
    }

    @Test
    fun `missing SnapshotPeriode does not fall back to WeeklyPayrollRecord and keeps saved repair points`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(mon, tz).weekCode

        val tech = Technician(id = 3, name = "Dina", dailyRate = 500_000.0)
        val att = EmployeeAttendance(
            id = 1,
            attendanceCode = "ATT_3_2026-12-14",
            technicianId = 3,
            technicianName = "Dina",
            dateKey = "2026-12-14",
            weekCode = weekCode,
            checkInAt = millis(2026, 12, 14, 9, 0),
            status = "HADIR"
        )
        val repair = RepairRecord(
            id = 20,
            customerId = null,
            customerName = "Wati",
            customerPhone = "",
            deviceModel = "iPhone 13",
            damageDescription = "Baterai",
            status = RepairStatus.SELESAI,
            technicianId = 3,
            technicianName = "Dina",
            awardedPoints = 25,
            completedAt = millis(2026, 12, 15, 13, 0),
            pointsAwardedAt = millis(2026, 12, 15, 13, 0),
            isWarrantyClaim = false
        )
        val legacySnapshot = WeeklyPayrollRecord(
            id = 1,
            payrollCode = "PAY_${weekCode}_3",
            weekCode = weekCode,
            weekStartMillis = mon,
            weekEndMillis = sat,
            technicianId = 3,
            technicianName = "Dina",
            snapshotDailyRate = 80_000.0,
            snapshotPointValue = 1_500.0,
            snapshotTargetPoints = 30,
            snapshotTargetBonus = 25_000.0,
            presentDays = 1,
            lateDays = 0,
            paidLeaveDays = 0,
            unpaidLeaveDays = 0,
            absentDays = 5,
            totalPoints = 25,
            completedServicesCount = 1,
            baseSalary = 80_000.0,
            pointBonus = 37_500.0,
            targetBonus = 0.0,
            kasbonDeduction = 0.0,
            totalPay = 117_500.0
        )

        val state = RecapAggregator.buildRecap(
            teknisiId = "Dina",
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = listOf(att),
            repairs = listOf(repair),
            pointAdjustments = emptyList(),
            ijinList = emptyList(),
            employeeRequests = emptyList(),
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = emptyList(),
            weeklyPayrolls = listOf(legacySnapshot),
            timeZone = tz
        )

        val payroll = state.gaji.single()
        assertFalse(payroll.hasSnapshot)
        assertEquals(SnapshotStatus.KOSONG, payroll.snapshotStatus)
        assertEquals("KOSONG", payroll.snapshotSource)
        assertNull(payroll.gajiPokok)
        assertNull(payroll.bonusTarget)
        assertNull(payroll.gajiBersih)
        // Saved points from repair remain intact
        assertEquals(25, payroll.totalPoin)
        assertEquals(25, state.poin.single().points)
    }

    @Test
    fun `recalculatePayrollAndSummary updates only target technician and period`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(mon, tz).weekCode

        val techA = Technician(id = 1, name = "A")
        val techB = Technician(id = 2, name = "B")
        val attA = EmployeeAttendance(
            id = 1,
            attendanceCode = "ATT_1_2026-12-14",
            technicianId = 1,
            technicianName = "A",
            dateKey = "2026-12-14",
            weekCode = weekCode,
            checkInAt = millis(2026, 12, 14, 9, 0),
            status = "HADIR"
        )
        val attB = EmployeeAttendance(
            id = 2,
            attendanceCode = "ATT_2_2026-12-14",
            technicianId = 2,
            technicianName = "B",
            dateKey = "2026-12-14",
            weekCode = weekCode,
            checkInAt = millis(2026, 12, 14, 9, 0),
            status = "HADIR"
        )

        val initial = RecapAggregator.buildRecap(
            teknisiId = null,
            from = mon,
            to = sat,
            technicians = listOf(techA, techB),
            attendances = listOf(attA, attB),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            ijinList = emptyList(),
            employeeRequests = emptyList(),
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = emptyList(),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        val updated = RecapAggregator.recalculatePayrollAndSummary(
            currentState = initial,
            teknisiId = 1,
            periode = weekCode,
            updatedSnapshot = SnapshotPeriode(
                id = 9,
                periode = weekCode,
                teknisiId = 1,
                tarifHarian = 100_000.0,
                nilaiPoin = 2_000.0,
                targetPoin = 20,
                nominalBonus = 30_000.0
            )
        )

        val payrollA = updated.gaji.first { it.teknisiId == 1 }
        val payrollB = updated.gaji.first { it.teknisiId == 2 }
        assertEquals(SnapshotStatus.ADA, payrollA.snapshotStatus)
        assertEquals(100_000.0, payrollA.gajiBersih!!, 0.01)
        assertEquals(SnapshotStatus.KOSONG, payrollB.snapshotStatus)
        assertNull(payrollB.gajiBersih)

        val summaryA = updated.ringkasan.first { it.teknisiId == 1 }
        val summaryB = updated.ringkasan.first { it.teknisiId == 2 }
        assertEquals(100_000.0, summaryA.totalGajiBersih!!, 0.01)
        assertTrue(summaryA.allWeeksHaveSnapshot)
        assertNull(summaryB.totalGajiBersih)
        assertFalse(summaryB.allWeeksHaveSnapshot)
    }

    @Test
    fun `legacy EmployeeRequest IZIN merges without duplicate when Ijin row exists for same day`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val tech = Technician(id = 4, name = "Eko")

        val ijinTable = listOf(
            Ijin(
                id = 1,
                teknisiId = 4,
                tanggal = millis(2026, 12, 15, 9, 0),
                alasan = "Sakit gigi",
                status = IjinStatus.DISETUJUI
            )
        )
        val legacyRequests = listOf(
            EmployeeRequest(
                id = 10,
                requestCode = "REQ-1",
                technicianId = 4,
                technicianName = "Eko",
                type = EmployeePayrollCalculator.REQUEST_TYPE_LEAVE,
                status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
                startDateKey = "2026-12-15",
                endDateKey = "2026-12-16",
                isPaidLeave = true,
                reason = "Sakit"
            )
        )

        val state = RecapAggregator.buildRecap(
            teknisiId = "4",
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = emptyList(),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            ijinList = ijinTable,
            employeeRequests = legacyRequests,
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = emptyList(),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        assertEquals(2, state.ijin.size) // Dec 15 from IJIN (not duplicated), Dec 16 from EMPLOYEE_REQUEST
        assertEquals("IJIN", state.ijin.first { it.dateKey == "2026-12-15" }.source)
        assertEquals("EMPLOYEE_REQUEST", state.ijin.first { it.dateKey == "2026-12-16" }.source)
        assertEquals(2, state.gaji.single().hariIjinDisetujui)
        assertEquals(0, state.gaji.single().hariHadir) // isPaidLeave ignored in Recap
    }

    @Test
    fun `summary tracks totalPendapatanServis totalHariTerlambat pendingIjinCount and points summary`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(mon, tz).weekCode
        val tech = Technician(id = 5, name = "Gilang")

        val attendances = listOf(
            EmployeeAttendance(
                id = 1,
                attendanceCode = "ATT_5_2026-12-14",
                technicianId = 5,
                technicianName = "Gilang",
                dateKey = "2026-12-14",
                weekCode = weekCode,
                checkInAt = millis(2026, 12, 14, 9, 20),
                status = EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE,
                isLate = true
            ),
            EmployeeAttendance(
                id = 2,
                attendanceCode = "ATT_5_2026-12-15",
                technicianId = 5,
                technicianName = "Gilang",
                dateKey = "2026-12-15",
                weekCode = weekCode,
                checkInAt = millis(2026, 12, 15, 8, 50),
                status = "HADIR",
                isLate = false
            )
        )
        val repairs = listOf(
            RepairRecord(
                id = 30,
                customerId = null,
                customerName = "Bima",
                customerPhone = "",
                deviceModel = "Oppo A78",
                damageDescription = "LCD",
                status = RepairStatus.DIAMBIL,
                technicianId = 5,
                technicianName = "Gilang",
                totalPrice = 350_000.0,
                awardedPoints = 25,
                completedAt = millis(2026, 12, 15, 16, 0),
                pointsAwardedAt = millis(2026, 12, 15, 16, 0)
            ),
            RepairRecord(
                id = 31,
                customerId = null,
                customerName = "Rina",
                customerPhone = "",
                deviceModel = "Vivo Y21",
                damageDescription = "Konektor",
                status = RepairStatus.SELESAI,
                technicianId = 5,
                technicianName = "Gilang",
                totalPrice = 150_000.0,
                awardedPoints = 10,
                completedAt = millis(2026, 12, 16, 11, 0),
                pointsAwardedAt = millis(2026, 12, 16, 11, 0)
            ),
            RepairRecord(
                id = 32,
                customerId = null,
                customerName = "Dodi",
                customerPhone = "",
                deviceModel = "Realme C55",
                damageDescription = "IC Power",
                status = RepairStatus.DIKERJAKAN,
                technicianId = 5,
                technicianName = "Gilang",
                totalPrice = 500_000.0
            )
        )
        val adjustments = listOf(
            PointAdjustment(
                id = 1,
                repairId = 30,
                technicianId = 5,
                deltaPoints = 5,
                reason = "Kerumitan ekstra",
                createdBy = "Admin",
                createdAt = millis(2026, 12, 16, 14, 0)
            )
        )
        val ijinList = listOf(
            Ijin(id = 1, teknisiId = 5, tanggal = millis(2026, 12, 17, 8, 0), alasan = "Sakit", status = IjinStatus.DIAJUKAN),
            Ijin(id = 2, teknisiId = 5, tanggal = millis(2026, 12, 18, 8, 0), alasan = "Acara", status = IjinStatus.DISETUJUI)
        )

        val state = RecapAggregator.buildRecap(
            teknisiId = "5",
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = attendances,
            repairs = repairs,
            pointAdjustments = adjustments,
            ijinList = ijinList,
            employeeRequests = emptyList(),
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = emptyList(),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        val summary = state.ringkasan.single()
        assertEquals(1, summary.totalHariTerlambat)
        assertEquals(500_000.0, summary.totalPendapatanServis, 0.01) // only DIAMBIL + SELESAI
        assertEquals(1, state.pendingIjinCount)

        val cfg = PayrollConfig(pointValue = 2_000.0)
        val fullPts = RecapAggregator.computeTechnicianPointsSummary(
            repairs = repairs,
            pointAdjustments = adjustments,
            matchingTech = tech,
            payrollConfig = cfg,
            isFullMode = true
        )
        assertEquals(2, fullPts.completedCount)
        assertEquals(40, fullPts.totalPoints) // 25 + 10 + 5
        assertEquals(80_000.0, fullPts.commissionValue, 0.01)

        val nonFullPts = RecapAggregator.computeTechnicianPointsSummary(
            repairs = repairs,
            pointAdjustments = adjustments,
            matchingTech = tech,
            payrollConfig = cfg,
            isFullMode = false
        )
        assertEquals(0, nonFullPts.totalPoints)
        assertEquals(0.0, nonFullPts.commissionValue, 0.01)
    }

    @Test
    fun `completed repair without pointsReward defaults to 0 and reflects PointAdjustment`() {
        val mon = millis(2026, 12, 14, 0, 0)
        val sat = millis(2026, 12, 19, 23, 59)
        val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(mon, tz).weekCode
        val tech = Technician(id = 7, name = "Dian", dailyRate = 100_000.0)
        val snapshot = SnapshotPeriode(
            id = 2,
            periode = weekCode,
            teknisiId = 7,
            tarifHarian = 100_000.0,
            nilaiPoin = 2_000.0,
            targetPoin = 50,
            nominalBonus = 50_000.0
        )

        val unpointedRepair = RepairRecord(
            id = 40,
            customerId = null,
            customerName = "Tono",
            customerPhone = "",
            deviceModel = "POCO X5",
            damageDescription = "Reball CPU",
            status = RepairStatus.SELESAI,
            technicianId = 7,
            technicianName = "Dian",
            difficulty = "Tinggi",
            pointsReward = null,
            awardedPoints = 0,
            completedAt = millis(2026, 12, 15, 15, 0),
            pointsAwardedAt = millis(2026, 12, 15, 15, 0)
        )
        val legacyNullAwarded = RepairRecord(
            id = 41,
            customerId = null,
            customerName = "Rudi",
            customerPhone = "",
            deviceModel = "Samsung A15",
            damageDescription = "Ganti baterai",
            status = RepairStatus.DIAMBIL,
            technicianId = 7,
            technicianName = "Dian",
            difficulty = "Sedang",
            pointsReward = null,
            awardedPoints = null,
            completedAt = millis(2026, 12, 16, 12, 0)
        )

        val beforeState = RecapAggregator.buildRecap(
            teknisiId = "7",
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = emptyList(),
            repairs = listOf(unpointedRepair, legacyNullAwarded),
            pointAdjustments = emptyList(),
            ijinList = emptyList(),
            employeeRequests = emptyList(),
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = listOf(snapshot),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        assertEquals(0, beforeState.ringkasan.single().totalPoin)
        assertEquals(0, beforeState.gaji.single().totalPoin)
        assertEquals(2, beforeState.kerjaan.count { it.effectivePoints == 0 })

        val adjustment = PointAdjustment(
            id = 99,
            repairId = 40,
            technicianId = 7,
            deltaPoints = 35,
            reason = "Penetapan poin servis oleh Admin",
            createdBy = "Admin",
            createdAt = millis(2026, 12, 16, 16, 0)
        )

        val afterState = RecapAggregator.buildRecap(
            teknisiId = "7",
            from = mon,
            to = sat,
            technicians = listOf(tech),
            attendances = emptyList(),
            repairs = listOf(unpointedRepair, legacyNullAwarded),
            pointAdjustments = listOf(adjustment),
            ijinList = emptyList(),
            employeeRequests = emptyList(),
            bonList = emptyList(),
            bonPotonganList = emptyList(),
            snapshots = listOf(snapshot),
            weeklyPayrolls = emptyList(),
            timeZone = tz
        )

        assertEquals(35, afterState.kerjaan.first { it.repairId == 40 }.effectivePoints)
        assertEquals(0, afterState.kerjaan.first { it.repairId == 41 }.effectivePoints)
        assertEquals(35, afterState.gaji.single().totalPoin)
        assertEquals(70_000.0, afterState.gaji.single().pendapatanPoin!!, 0.01)
    }
}

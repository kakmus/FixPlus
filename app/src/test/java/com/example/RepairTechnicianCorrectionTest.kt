package com.example

import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.PointCatalog
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.RepairListHelper
import com.example.domain.RepairTechnicianCorrectionHelper
import com.example.domain.model.RepairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RepairTechnicianCorrectionTest {

    private val tz = TimeZone.getTimeZone("Asia/Jakarta")

    private fun millisAt(year: Int, month: Int, day: Int, hour: Int = 10): Long {
        return Calendar.getInstance(tz).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun tech(id: Int, name: String) = Technician(
        id = id,
        name = name,
        dailyRate = 100_000.0
    )

    private fun payrollSlip(
        id: Int,
        weekBounds: com.example.domain.WorkWeekBounds,
        tech: Technician,
        totalPoints: Int,
        status: String,
        paidAt: Long? = null
    ) = WeeklyPayrollRecord(
        id = id,
        payrollCode = "${weekBounds.weekCode}_${tech.name.uppercase()}",
        weekCode = weekBounds.weekCode,
        weekStartMillis = weekBounds.weekStartMillis,
        weekEndMillis = weekBounds.weekEndMillis,
        technicianId = tech.id,
        technicianName = tech.name,
        snapshotDailyRate = tech.dailyRate,
        snapshotPointValue = 2_000.0,
        snapshotTargetPoints = 50,
        snapshotTargetBonus = 100_000.0,
        presentDays = 6,
        lateDays = 0,
        paidLeaveDays = 0,
        unpaidLeaveDays = 0,
        absentDays = 0,
        totalPoints = totalPoints,
        completedServicesCount = 1,
        baseSalary = 600_000.0,
        pointBonus = totalPoints * 2_000.0,
        targetBonus = 0.0,
        kasbonDeduction = 0.0,
        totalPay = 600_000.0 + (totalPoints * 2_000.0),
        status = status,
        paidAt = paidAt
    )

    private fun lockedRepair(
        id: Int = 10,
        status: RepairStatus = RepairStatus.DIAMBIL,
        techId: Int? = 1,
        techName: String? = "Andi",
        awardedPoints: Int? = 25,
        completedAt: Long,
        pickedUpAt: Long? = completedAt + 3_600_000L,
        isWarrantyClaim: Boolean = false,
        jenisServis: String? = "Ganti LCD"
    ) = RepairRecord(
        id = id,
        customerId = 1,
        customerName = "Pelanggan Uji",
        customerPhone = "08123456789",
        deviceModel = "Redmi Note 11",
        serialOrImei = "123456789012345",
        damageDescription = "LCD pecah",
        status = status,
        technicianId = techId,
        technicianName = techName,
        serviceFee = 150_000.0,
        usedPartsJson = """[{"partId":3,"name":"LCD Note 11","qty":1,"sellPrice":300000,"costPrice":200000}]""",
        totalPrice = 450_000.0,
        difficulty = "Sedang",
        notes = "Catatan awal",
        estimatedCost = 450_000.0,
        downPayment = 50_000.0,
        createdAt = completedAt - 86_400_000L,
        updatedAt = pickedUpAt ?: completedAt,
        completedAt = completedAt,
        warrantyDays = 30,
        isWarrantyClaim = isWarrantyClaim,
        awardedPoints = awardedPoints,
        pointsAwardedAt = completedAt,
        pickedUpAt = pickedUpAt,
        jenisServis = jenisServis,
        finalPrice = 425_000.0,
        statusHistoryJson = """[{"status":"ANTRI","at":${completedAt - 86_400_000L},"by":"Kasir"},{"status":"SELESAI","at":$completedAt,"by":"Andi"},{"status":"DIAMBIL","at":${pickedUpAt ?: completedAt},"by":"Kasir"}]""",
        waitingPartName = ""
    )

    @Test
    fun requiresTechnicianForStatus_enforcedOnAllSelesaiTransitions() {
        assertTrue(RepairListHelper.requiresTechnicianForStatus(RepairStatus.SELESAI, null, null))
        assertTrue(RepairListHelper.requiresTechnicianForStatus(RepairStatus.SELESAI, 0, "   "))
        assertFalse(RepairListHelper.requiresTechnicianForStatus(RepairStatus.SELESAI, 1, null))
        assertFalse(RepairListHelper.requiresTechnicianForStatus(RepairStatus.SELESAI, null, "Budi"))
        assertFalse(RepairListHelper.requiresTechnicianForStatus(RepairStatus.DIKERJAKAN, null, null))
        assertFalse(RepairListHelper.requiresTechnicianForStatus(RepairStatus.ANTRI, null, ""))
    }

    @Test
    fun planCorrection_validatesAdminLockedReasonAndDistinctTech() {
        val t1 = tech(1, "Andi")
        val t2 = tech(2, "Budi")
        val origin = millisAt(2026, 4, 15)
        val now = millisAt(2026, 4, 22)
        val locked = lockedRepair(completedAt = origin)
        val unlocked = locked.copy(status = RepairStatus.SELESAI, pickedUpAt = null)

        val nonAdmin = RepairTechnicianCorrectionHelper.planCorrection(
            repair = locked,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Salah input",
            actorName = "Kasir",
            isAdmin = false,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        )
        assertTrue(nonAdmin.isFailure)

        val onUnlocked = RepairTechnicianCorrectionHelper.planCorrection(
            repair = unlocked,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Salah input",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        )
        assertTrue(onUnlocked.isFailure)

        val blankReason = RepairTechnicianCorrectionHelper.planCorrection(
            repair = locked,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "   ",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        )
        assertTrue(blankReason.isFailure)

        val sameTech = RepairTechnicianCorrectionHelper.planCorrection(
            repair = locked,
            newTechnicianIdInput = 1,
            newTechnicianNameInput = "Andi",
            reason = "Alasan valid",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        )
        assertTrue(sameTech.isFailure)
    }

    @Test
    fun planCorrection_preservesStatusFeesAndPartsUnchanged() {
        val t1 = tech(1, "Andi")
        val t2 = tech(2, "Budi")
        val origin = millisAt(2026, 4, 15)
        val now = millisAt(2026, 4, 16)
        val original = lockedRepair(completedAt = origin)

        val plan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = original,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Salah pilih teknisi",
            actorName = "Bos",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        ).getOrThrow()

        val updated = plan.updatedRepair
        assertEquals(2, updated.technicianId)
        assertEquals("Budi", updated.technicianName)
        assertEquals(original.status, updated.status)
        assertEquals(original.serviceFee, updated.serviceFee, 0.001)
        assertEquals(original.usedPartsJson, updated.usedPartsJson)
        assertEquals(original.totalPrice, updated.totalPrice, 0.001)
        assertEquals(original.finalPrice, updated.finalPrice)
        assertEquals(original.estimatedCost, updated.estimatedCost)
        assertEquals(original.downPayment, updated.downPayment)
        assertEquals(original.waitingPartName, updated.waitingPartName)
        assertEquals(original.warrantyDays, updated.warrantyDays)
        assertEquals(original.isWarrantyClaim, updated.isWarrantyClaim)
        assertEquals(original.completedAt, updated.completedAt)
        assertEquals(original.pickedUpAt, updated.pickedUpAt)
        assertEquals(original.notes, updated.notes)
    }

    @Test
    fun planCorrection_unpaidOriginWeekMovesPointsWithoutDoubleCounting() {
        val t1 = tech(1, "Andi")
        val t2 = tech(2, "Budi")
        val origin = millisAt(2026, 4, 15)
        val now = millisAt(2026, 4, 17)
        val originWeek = EmployeePayrollCalculator.getWorkWeekBounds(origin, tz)
        val original = lockedRepair(completedAt = origin, awardedPoints = 25)
        val closedUnpaidSlip = payrollSlip(
            id = 1,
            weekBounds = originWeek,
            tech = t1,
            totalPoints = 25,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED
        )

        val plan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = original,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Unit dikerjakan Budi",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = listOf(closedUnpaidSlip),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        ).getOrThrow()

        assertFalse(plan.originWeekPaid)
        assertTrue(plan.insertedAdjustments.isEmpty())
        assertEquals(25, plan.updatedRepair.awardedPoints)

        val repairs = listOf(plan.updatedRepair)
        val andiPts = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = t1,
            repairs = repairs,
            adjustments = emptyList(),
            weekStartMillis = originWeek.weekStartMillis,
            weekEndMillis = originWeek.weekEndMillis
        )
        val budiPts = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = t2,
            repairs = repairs,
            adjustments = emptyList(),
            weekStartMillis = originWeek.weekStartMillis,
            weekEndMillis = originWeek.weekEndMillis
        )
        assertEquals(0, andiPts.totalPoints)
        assertEquals(25, budiPts.totalPoints)
        assertEquals(25, EmployeePayrollCalculator.calculateEffectiveServicePoints(plan.updatedRepair, emptyList()))
    }

    @Test
    fun planCorrection_paidOriginWeekRecordsMinusAndPlusAdjustmentsInCurrentWeekWithoutDoubleCounting() {
        val t1 = tech(1, "Andi")
        val t2 = tech(2, "Budi")
        val origin = millisAt(2026, 4, 15) // Week 1
        val now = millisAt(2026, 4, 22)    // Week 2 (minggu berjalan)
        val week1 = EmployeePayrollCalculator.getWorkWeekBounds(origin, tz)
        val week2 = EmployeePayrollCalculator.getWorkWeekBounds(now, tz)
        assertNotEquals(week1.weekCode, week2.weekCode)

        val original = lockedRepair(id = 20, completedAt = origin, awardedPoints = 25)
        val paidSlipAndiW1 = payrollSlip(
            id = 5,
            weekBounds = week1,
            tech = t1,
            totalPoints = 25,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
            paidAt = origin + 86_400_000L
        )

        val plan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = original,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Gaji minggu lalu sudah dibayar, koreksi ke Budi",
            actorName = "Owner",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = emptyList(),
            weeklyPayrolls = listOf(paidSlipAndiW1),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        ).getOrThrow()

        assertTrue(plan.originWeekPaid)
        assertEquals(0, plan.updatedRepair.awardedPoints)
        assertEquals(2, plan.insertedAdjustments.size)

        val minusAdj = plan.insertedAdjustments.first { it.technicianId == 1 }
        val plusAdj = plan.insertedAdjustments.first { it.technicianId == 2 }
        assertEquals(-25, minusAdj.deltaPoints)
        assertEquals(25, plusAdj.deltaPoints)
        assertNotEquals(minusAdj.createdAt, plusAdj.createdAt)
        assertTrue(minusAdj.createdAt in week2.weekStartMillis..week2.weekEndMillis)
        assertTrue(plusAdj.createdAt in week2.weekStartMillis..week2.weekEndMillis)

        // Pastikan Budi tidak double-counted (0 di W1, 25 di W2)
        val budiW1 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = t2,
            repairs = listOf(plan.updatedRepair),
            adjustments = plan.insertedAdjustments,
            weekStartMillis = week1.weekStartMillis,
            weekEndMillis = week1.weekEndMillis
        )
        val budiW2 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = t2,
            repairs = listOf(plan.updatedRepair),
            adjustments = plan.insertedAdjustments,
            weekStartMillis = week2.weekStartMillis,
            weekEndMillis = week2.weekEndMillis
        )
        assertEquals(0, budiW1.totalPoints)
        assertEquals(25, budiW2.totalPoints)
        assertEquals(
            25,
            EmployeePayrollCalculator.calculateEffectiveServicePoints(plan.updatedRepair, plan.insertedAdjustments)
        )

        // Verifikasi koreksi lanjutan di minggu ke-3 saat W2 juga sudah dibayar tetap tidak double count
        val paidSlipBudiW2 = payrollSlip(
            id = 6,
            weekBounds = week2,
            tech = t2,
            totalPoints = 25,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
            paidAt = now + 86_400_000L
        )
        val t3 = tech(3, "Candra")
        val week3Now = millisAt(2026, 4, 29)
        val week3 = EmployeePayrollCalculator.getWorkWeekBounds(week3Now, tz)
        val secondPlan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = plan.updatedRepair,
            newTechnicianIdInput = 3,
            newTechnicianNameInput = "Candra",
            reason = "Koreksi tahap 2 ke Candra",
            actorName = "Owner",
            isAdmin = true,
            allTechnicians = listOf(t1, t2, t3),
            pointCatalogs = emptyList(),
            weeklyPayrolls = listOf(paidSlipAndiW1, paidSlipBudiW2),
            existingAdjustments = plan.insertedAdjustments,
            nowMillis = week3Now,
            timeZone = tz
        ).getOrThrow()

        val allAdjAfterSecond = plan.insertedAdjustments + secondPlan.insertedAdjustments
        val candraW1 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            t3, listOf(secondPlan.updatedRepair), allAdjAfterSecond, week1.weekStartMillis, week1.weekEndMillis
        )
        val candraW2 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            t3, listOf(secondPlan.updatedRepair), allAdjAfterSecond, week2.weekStartMillis, week2.weekEndMillis
        )
        val candraW3 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            t3, listOf(secondPlan.updatedRepair), allAdjAfterSecond, week3.weekStartMillis, week3.weekEndMillis
        )
        assertEquals(0, candraW1.totalPoints)
        assertEquals(0, candraW2.totalPoints)
        assertEquals(25, candraW3.totalPoints)
    }

    @Test
    fun planCorrection_unassignedTicketAwardsCatalogPointsInCurrentWeek() {
        val t2 = tech(2, "Budi")
        val origin = millisAt(2026, 4, 15) // Week 1
        val now = millisAt(2026, 4, 22)    // Week 2
        val week1 = EmployeePayrollCalculator.getWorkWeekBounds(origin, tz)
        val week2 = EmployeePayrollCalculator.getWorkWeekBounds(now, tz)

        val unassigned = lockedRepair(
            id = 30,
            techId = null,
            techName = null,
            awardedPoints = 0,
            completedAt = origin,
            jenisServis = "Ganti LCD"
        )
        val catalogs = listOf(
            PointCatalog(id = 1, jenisServis = "Ganti LCD", poin = 35, aktif = true)
        )

        val plan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = unassigned,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Tiket lama belum tercatat nama teknisi",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t2),
            pointCatalogs = catalogs,
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        ).getOrThrow()

        assertEquals(0, plan.updatedRepair.awardedPoints)
        assertEquals(1, plan.insertedAdjustments.size)
        assertEquals(35, plan.insertedAdjustments.single().deltaPoints)
        assertTrue(plan.insertedAdjustments.single().createdAt in week2.weekStartMillis..week2.weekEndMillis)

        val budiW1 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            t2, listOf(plan.updatedRepair), plan.insertedAdjustments, week1.weekStartMillis, week1.weekEndMillis
        )
        val budiW2 = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            t2, listOf(plan.updatedRepair), plan.insertedAdjustments, week2.weekStartMillis, week2.weekEndMillis
        )
        assertEquals(0, budiW1.totalPoints)
        assertEquals(35, budiW2.totalPoints)
        assertEquals(
            35,
            EmployeePayrollCalculator.calculateEffectiveServicePoints(plan.updatedRepair, plan.insertedAdjustments)
        )
    }

    @Test
    fun planCorrection_warrantyTicketAlwaysRemainsZeroPoints() {
        val t1 = tech(1, "Andi")
        val t2 = tech(2, "Budi")
        val origin = millisAt(2026, 4, 15)
        val now = millisAt(2026, 4, 22)
        val warrantyWithTech = lockedRepair(
            id = 40,
            techId = 1,
            techName = "Andi",
            awardedPoints = 0,
            completedAt = origin,
            isWarrantyClaim = true,
            jenisServis = "Ganti LCD"
        )
        val warrantyWithoutTech = warrantyWithTech.copy(id = 41, technicianId = null, technicianName = null)
        val catalogs = listOf(PointCatalog(id = 1, jenisServis = "Ganti LCD", poin = 35, aktif = true))

        val plan1 = RepairTechnicianCorrectionHelper.planCorrection(
            repair = warrantyWithTech,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Koreksi teknisi garansi",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = catalogs,
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        ).getOrThrow()

        val plan2 = RepairTechnicianCorrectionHelper.planCorrection(
            repair = warrantyWithoutTech,
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Assign teknisi garansi",
            actorName = "Admin",
            isAdmin = true,
            allTechnicians = listOf(t1, t2),
            pointCatalogs = catalogs,
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = now,
            timeZone = tz
        ).getOrThrow()

        assertEquals(0, plan1.pointsAffected)
        assertTrue(plan1.insertedAdjustments.isEmpty())
        assertEquals(0, plan1.updatedRepair.awardedPoints)

        assertEquals(0, plan2.pointsAffected)
        assertTrue(plan2.insertedAdjustments.isEmpty())
        assertEquals(0, plan2.updatedRepair.awardedPoints)
    }

    @Test
    fun planCorrection_logsWhoWhenReasonInTicketHistoryAndSurvivesMergeSync() {
        val t1 = tech(1, "Andi")
        val t2 = tech(2, "Budi")
        val t3 = tech(3, "Candra")
        val origin = millisAt(2026, 4, 15)
        val tFirst = millisAt(2026, 4, 16, 11)
        val tSecond = millisAt(2026, 4, 17, 14)

        val firstPlan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = lockedRepair(completedAt = origin),
            newTechnicianIdInput = 2,
            newTechnicianNameInput = "Budi",
            reason = "Tertukar nota meja servis",
            actorName = "Admin Satu",
            isAdmin = true,
            allTechnicians = listOf(t1, t2, t3),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = tFirst,
            timeZone = tz
        ).getOrThrow()

        val secondPlan = RepairTechnicianCorrectionHelper.planCorrection(
            repair = firstPlan.updatedRepair,
            newTechnicianIdInput = 3,
            newTechnicianNameInput = "Candra",
            reason = "Verifikasi ulang oleh kepala teknisi",
            actorName = "Admin Dua",
            isAdmin = true,
            allTechnicians = listOf(t1, t2, t3),
            pointCatalogs = emptyList(),
            weeklyPayrolls = emptyList(),
            existingAdjustments = emptyList(),
            nowMillis = tSecond,
            timeZone = tz
        ).getOrThrow()

        val mergedJson = RepairListHelper.mergeStatusHistory(
            localJson = firstPlan.updatedRepair.statusHistoryJson,
            remoteJson = secondPlan.updatedRepair.statusHistoryJson
        )
        val corrections = RepairListHelper.parseTechnicianCorrectionHistory(mergedJson)
        assertEquals(2, corrections.size)

        // Sorted descending by at
        assertEquals("Admin Dua", corrections[0].by)
        assertEquals(tSecond, corrections[0].at)
        assertEquals("Verifikasi ulang oleh kepala teknisi", corrections[0].reason)
        assertEquals("Budi", corrections[0].fromTech)
        assertEquals("Candra", corrections[0].toTech)

        assertEquals("Admin Satu", corrections[1].by)
        assertEquals(tFirst, corrections[1].at)
        assertEquals("Tertukar nota meja servis", corrections[1].reason)
        assertEquals("Andi", corrections[1].fromTech)
        assertEquals("Budi", corrections[1].toTech)

        // parseStatusTransitionsOnly excludes KOREKSI_TEKNISI so report stage timings stay clean
        val transitionsOnly = RepairListHelper.parseStatusTransitionsOnly(mergedJson)
        assertEquals(listOf("ANTRI", "SELESAI", "DIAMBIL"), transitionsOnly.map { it.status })
    }
}

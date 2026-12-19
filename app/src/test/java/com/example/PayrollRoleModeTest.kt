package com.example

import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.data.tracking.ReportPublisher
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.PayrollMode
import com.example.domain.model.RepairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayrollRoleModeTest {

    @Test
    fun `kasir BASE_ONLY calculates base minus kasbon without points or target bonus`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 5,
                paidLeaveDays = 0,
                totalPoints = 55,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0,
                mode = PayrollMode.BASE_ONLY
            )
        )
        assertEquals(500_000.0, result.baseSalary, 0.01)
        assertEquals(0.0, result.pointBonus, 0.01)
        assertEquals(0.0, result.targetBonus, 0.01)
        assertEquals(30_000.0, result.kasbonDeduction, 0.01)
        assertEquals(470_000.0, result.totalPay, 0.01)
    }

    @Test
    fun `teknisi FULL calculates base plus points plus target bonus minus kasbon`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 5,
                paidLeaveDays = 0,
                totalPoints = 55,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0,
                mode = PayrollMode.FULL
            )
        )
        assertEquals(500_000.0, result.baseSalary, 0.01)
        assertEquals(110_000.0, result.pointBonus, 0.01)
        assertEquals(50_000.0, result.targetBonus, 0.01)
        assertEquals(30_000.0, result.kasbonDeduction, 0.01)
        assertEquals(630_000.0, result.totalPay, 0.01)
    }

    @Test
    fun `admin OWNER calculates fixed dailyRate x 6 ignoring attendance points and kasbon`() {
        val resultWithZeroAtt = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 0,
                paidLeaveDays = 0,
                totalPoints = 55,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0,
                mode = PayrollMode.OWNER
            )
        )
        assertEquals(600_000.0, resultWithZeroAtt.baseSalary, 0.01)
        assertEquals(0.0, resultWithZeroAtt.pointBonus, 0.01)
        assertEquals(0.0, resultWithZeroAtt.targetBonus, 0.01)
        assertEquals(0.0, resultWithZeroAtt.kasbonDeduction, 0.01)
        assertEquals(600_000.0, resultWithZeroAtt.totalPay, 0.01)

        val resultWithAtt = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 5,
                paidLeaveDays = 1,
                totalPoints = 99,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0,
                mode = PayrollMode.OWNER
            )
        )
        assertEquals(600_000.0, resultWithAtt.totalPay, 0.01)
    }

    @Test
    fun `payrollModeFor maps user roles case-insensitively`() {
        val users = listOf(
            User(id = 1, name = "Pemilik", username = "Owner@Shop.id", role = "Admin", pin = "1111"),
            User(id = 2, name = "Kasir 1", username = "kasir1@shop.id", role = "Kasir", pin = "2222"),
            User(id = 3, name = "Teknisi 1", username = "tech1@shop.id", role = "Teknisi", pin = "3333")
        )
        assertEquals(PayrollMode.OWNER, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Pemilik", userEmail = "owner@shop.id"), users))
        assertEquals(PayrollMode.BASE_ONLY, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Kasir 1", userEmail = "KASIR1@SHOP.ID"), users))
        assertEquals(PayrollMode.FULL, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Teknisi 1", userEmail = "tech1@shop.id"), users))
        assertEquals(PayrollMode.FULL, EmployeePayrollCalculator.payrollModeFor(Technician(name = "No Acc", userEmail = ""), users))
        assertEquals(PayrollMode.FULL, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Unknown", userEmail = "ghost@shop.id"), users))
    }

    @Test
    fun `web report html includes informational employee salary owner salary and profit after owner`() {
        val html = ReportPublisher.buildReportHtml()
        assertTrue(html.contains("Gaji karyawan periode ini"))
        assertTrue(html.contains("Gaji owner periode ini"))
        assertTrue(html.contains("Laba setelah gaji owner (Laba Bersih - Gaji Owner)"))
        assertTrue(html.contains("sum.profitAfterOwner = sum.netProfit - sum.ownerPayroll;"))
    }

    @Test
    fun `eligibleRepairWorkers includes FULL technicians and active Admin but excludes Kasir and inactive users`() {
        val users = listOf(
            User(id = 1, name = "Pak Boss", username = "owner@shop.id", role = "Admin", pin = "1111", isActive = true),
            User(id = 2, name = "Siti Kasir", username = "kasir@shop.id", role = "Kasir", pin = "2222", isActive = true),
            User(id = 3, name = "Andi Tech", username = "andi@shop.id", role = "Teknisi", pin = "3333", isActive = true),
            User(id = 4, name = "Nonaktif Tech", username = "nonaktif@shop.id", role = "Teknisi", pin = "4444", isActive = false)
        )
        val technicians = listOf(
            Technician(id = 10, name = "Pak Boss", userEmail = "owner@shop.id"),
            Technician(id = 11, name = "Siti Kasir", userEmail = "kasir@shop.id"),
            Technician(id = 12, name = "Andi Tech", userEmail = "andi@shop.id"),
            Technician(id = 13, name = "Budi Lepas", userEmail = ""),
            Technician(id = 14, name = "Nonaktif Tech", userEmail = "nonaktif@shop.id")
        )

        val workers = EmployeePayrollCalculator.eligibleRepairWorkers(technicians, users)
        val names = workers.map { it.second }

        assertTrue(names.contains("Pak Boss"))
        assertTrue(names.contains("Andi Tech"))
        assertTrue(names.contains("Budi Lepas"))
        assertFalse(names.contains("Siti Kasir"))
        assertFalse(names.contains("Nonaktif Tech"))
    }

    @Test
    fun `eligibleRepairWorkers includes active Admin even without Technician record`() {
        val users = listOf(
            User(id = 1, name = "Owner Toko", username = "owner@shop.id", role = "Admin", pin = "1111", isActive = true),
            User(id = 2, name = "Kasir Toko", username = "kasir@shop.id", role = "Kasir", pin = "2222", isActive = true)
        )
        val technicians = listOf(
            Technician(id = 11, name = "Kasir Toko", userEmail = ""),
            Technician(id = 12, name = "Teknisi Luar", userEmail = "")
        )

        val workers = EmployeePayrollCalculator.eligibleRepairWorkers(technicians, users)
        val names = workers.map { it.second }

        assertTrue(names.contains("Owner Toko"))
        assertTrue(names.contains("Teknisi Luar"))
        assertFalse(names.contains("Kasir Toko"))
    }

    @Test
    fun `findBestFullModeTechnicianName and resolveFullModeWorkerForRepair exclude Admin and Kasir`() {
        val users = listOf(
            User(id = 1, name = "Pak Boss", username = "owner@shop.id", role = "Admin", pin = "1111"),
            User(id = 2, name = "Siti Kasir", username = "kasir@shop.id", role = "Kasir", pin = "2222"),
            User(id = 3, name = "Andi Tech", username = "andi@shop.id", role = "Teknisi", pin = "3333")
        )
        val technicians = listOf(
            Technician(id = 10, name = "Pak Boss", userEmail = "owner@shop.id"),
            Technician(id = 11, name = "Siti Kasir", userEmail = "kasir@shop.id"),
            Technician(id = 12, name = "Andi Tech", userEmail = "andi@shop.id"),
            Technician(id = 13, name = "Budi Lepas", userEmail = "")
        )

        fun repair(id: Int, techId: Int?, techName: String?, status: RepairStatus = RepairStatus.SELESAI) =
            RepairRecord(
                id = id,
                customerId = 1,
                customerName = "Cust",
                customerPhone = "0812",
                deviceModel = "Phone",
                damageDescription = "LCD",
                status = status,
                technicianId = techId,
                technicianName = techName,
                serviceFee = 100_000.0,
                totalPrice = 100_000.0
            )

        val repairs = listOf(
            repair(1, 10, "Pak Boss"),
            repair(2, 10, "Pak Boss"),
            repair(3, 10, "Pak Boss"),
            repair(4, 11, "Siti Kasir"),
            repair(5, 11, "Siti Kasir"),
            repair(6, 11, "Siti Kasir"),
            repair(7, null, "Pak Boss"),
            repair(8, null, null),
            repair(9, 12, "Andi Tech"),
            repair(10, 12, "Andi Tech"),
            repair(11, 13, "Budi Lepas")
        )

        assertNull(EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repairs[0], technicians, users))
        assertNull(EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repairs[3], technicians, users))
        assertNull(EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repairs[6], technicians, users))
        assertNull(EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repairs[7], technicians, users))
        assertEquals("Andi Tech", EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repairs[8], technicians, users)?.displayName)
        assertEquals("Budi Lepas", EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repairs[10], technicians, users)?.displayName)

        assertEquals("Andi Tech", EmployeePayrollCalculator.findBestFullModeTechnicianName(repairs, technicians, users))

        val onlyOwnerAndKasir = repairs.take(8)
        assertNull(EmployeePayrollCalculator.findBestFullModeTechnicianName(onlyOwnerAndKasir, technicians, users))
    }

    @Test
    fun `point adjustment in week 2 leaves paid week 1 unchanged and adds points to week 2`() {
        val tech = Technician(id = 12, name = "Andi Tech", userEmail = "andi@shop.id", dailyRate = 100_000.0)
        val config = PayrollConfig(pointValue = 2_000.0, targetPoints = 50, targetBonusAmount = 50_000.0)

        val week1BaseMillis = 1_767_600_000_000L // fixed timestamp in week 1
        val week1Bounds = EmployeePayrollCalculator.getWorkWeekBounds(week1BaseMillis)
        val week2Bounds = EmployeePayrollCalculator.shiftWorkWeek(week1Bounds.weekStartMillis, 1)

        val repairWeek1 = RepairRecord(
            id = 101,
            customerId = 1,
            customerName = "Cust",
            customerPhone = "0812",
            deviceModel = "Phone X",
            damageDescription = "LCD",
            difficulty = "Sedang",
            status = RepairStatus.DIAMBIL,
            technicianId = tech.id,
            technicianName = tech.name,
            serviceFee = 100_000.0,
            totalPrice = 100_000.0,
            completedAt = week1Bounds.weekStartMillis + 3_600_000L,
            awardedPoints = 25,
            pointsAwardedAt = week1Bounds.weekStartMillis + 3_600_000L
        )

        val paidWeek1Slip = WeeklyPayrollRecord(
            id = 1,
            payrollCode = EmployeePayrollCalculator.buildPayrollCode(week1Bounds.weekCode, tech.userEmail),
            weekCode = week1Bounds.weekCode,
            weekStartMillis = week1Bounds.weekStartMillis,
            weekEndMillis = week1Bounds.weekEndMillis,
            technicianId = tech.id,
            technicianName = tech.name,
            userEmail = tech.userEmail,
            snapshotDailyRate = tech.dailyRate,
            snapshotPointValue = config.pointValue,
            snapshotTargetPoints = config.targetPoints,
            snapshotTargetBonus = config.targetBonusAmount,
            presentDays = 5,
            lateDays = 0,
            paidLeaveDays = 0,
            unpaidLeaveDays = 0,
            absentDays = 1,
            totalPoints = 25,
            completedServicesCount = 1,
            baseSalary = 500_000.0,
            pointBonus = 50_000.0,
            targetBonus = 0.0,
            kasbonDeduction = 0.0,
            totalPay = 550_000.0,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
            updatedAt = week1Bounds.weekEndMillis
        )

        val week2Adjustment = PointAdjustment(
            id = 1,
            repairId = repairWeek1.id,
            technicianId = tech.id,
            deltaPoints = 10,
            reason = "Tambahan tingkat sulit terlewat",
            createdBy = "Admin",
            createdAt = week2Bounds.weekStartMillis + 7_200_000L,
            updatedAt = week2Bounds.weekStartMillis + 7_200_000L
        )

        val week1Breakdown = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = tech,
            repairs = listOf(repairWeek1),
            adjustments = listOf(week2Adjustment),
            weekStartMillis = week1Bounds.weekStartMillis,
            weekEndMillis = week1Bounds.weekEndMillis,
            config = config
        )
        assertEquals(25, week1Breakdown.repairPoints)
        assertEquals(0, week1Breakdown.adjustmentDelta)
        assertEquals(25, week1Breakdown.totalPoints)

        // Paid week 1 slip must never be overwritten even with newer remote/recalc updates
        assertFalse(
            EmployeePayrollCalculator.shouldAcceptRemotePayroll(
                local = paidWeek1Slip,
                remoteStatus = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED,
                remoteUpdatedAt = week2Adjustment.createdAt
            )
        )
        assertEquals(25, paidWeek1Slip.totalPoints)

        val week2Breakdown = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = tech,
            repairs = listOf(repairWeek1),
            adjustments = listOf(week2Adjustment),
            weekStartMillis = week2Bounds.weekStartMillis,
            weekEndMillis = week2Bounds.weekEndMillis,
            config = config
        )
        assertEquals(0, week2Breakdown.repairPoints)
        assertEquals(10, week2Breakdown.adjustmentDelta)
        assertEquals(10, week2Breakdown.totalPoints)

        // Effective service points on repair = 25 + 10 = 35
        assertEquals(
            35,
            EmployeePayrollCalculator.calculateEffectiveServicePoints(
                repair = repairWeek1,
                adjustments = listOf(week2Adjustment),
                config = config
            )
        )
    }

    @Test
    fun `negative point adjustment never makes repair effective points or weekly points below zero`() {
        val tech = Technician(id = 12, name = "Andi Tech", userEmail = "andi@shop.id", dailyRate = 100_000.0)
        val config = PayrollConfig(pointValue = 2_000.0, targetPoints = 50, targetBonusAmount = 50_000.0)

        val week1BaseMillis = 1_767_600_000_000L
        val week1Bounds = EmployeePayrollCalculator.getWorkWeekBounds(week1BaseMillis)
        val week2Bounds = EmployeePayrollCalculator.shiftWorkWeek(week1Bounds.weekStartMillis, 1)

        val repairWeek1 = RepairRecord(
            id = 102,
            customerId = 1,
            customerName = "Cust",
            customerPhone = "0812",
            deviceModel = "Phone Y",
            damageDescription = "Baterai",
            difficulty = "Rendah",
            status = RepairStatus.DIAMBIL,
            technicianId = tech.id,
            technicianName = tech.name,
            serviceFee = 50_000.0,
            totalPrice = 50_000.0,
            completedAt = week1Bounds.weekStartMillis + 3_600_000L,
            awardedPoints = 10,
            pointsAwardedAt = week1Bounds.weekStartMillis + 3_600_000L
        )

        val largeNegativeAdjustment = PointAdjustment(
            id = 2,
            repairId = repairWeek1.id,
            technicianId = tech.id,
            deltaPoints = -40,
            reason = "Kesalahan input garansi",
            createdBy = "Admin",
            createdAt = week2Bounds.weekStartMillis + 3_600_000L,
            updatedAt = week2Bounds.weekStartMillis + 3_600_000L
        )

        // Repair effective points = max(0, 10 - 40) = 0
        assertEquals(
            0,
            EmployeePayrollCalculator.calculateEffectiveServicePoints(
                repair = repairWeek1,
                adjustments = listOf(largeNegativeAdjustment),
                config = config
            )
        )

        // Week 2 has 0 repair points and -40 adjustment -> clamped to 0
        val week2Breakdown = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = tech,
            repairs = listOf(repairWeek1),
            adjustments = listOf(largeNegativeAdjustment),
            weekStartMillis = week2Bounds.weekStartMillis,
            weekEndMillis = week2Bounds.weekEndMillis,
            config = config
        )
        assertEquals(-40, week2Breakdown.adjustmentDelta)
        assertEquals(0, week2Breakdown.totalPoints)

        // Even if repair and -40 adjustment are in the same week, 10 - 40 clamps to 0
        val sameWeekNegAdj = largeNegativeAdjustment.copy(createdAt = week1Bounds.weekStartMillis + 7_200_000L)
        val sameWeekBreakdown = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = tech,
            repairs = listOf(repairWeek1),
            adjustments = listOf(sameWeekNegAdj),
            weekStartMillis = week1Bounds.weekStartMillis,
            weekEndMillis = week1Bounds.weekEndMillis,
            config = config
        )
        assertEquals(10, sameWeekBreakdown.repairPoints)
        assertEquals(-40, sameWeekBreakdown.adjustmentDelta)
        assertEquals(0, sameWeekBreakdown.totalPoints)
    }
}

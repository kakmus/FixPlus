package com.example

import com.example.data.EmployeeAttendance
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.PayrollMode
import com.example.domain.model.RepairStatus
import com.example.ui.feature.employee.PayrollDetailTarget
import com.example.ui.feature.employee.buildPayrollDetailUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayrollDetailSheetModelTest {

    private val weekBounds = EmployeePayrollCalculator.getWorkWeekBounds(1_714_968_000_000L) // Senin Mei 2024
    private val config = PayrollConfig(
        pointValue = 2_000.0,
        targetPoints = 50,
        targetBonusAmount = 50_000.0
    )

    @Test
    fun `draft Teknisi total matches calculator and includes services adjustments and bonus`() {
        val tech = Technician(id = 1, name = "Andi", userEmail = "andi@toko.com", dailyRate = 100_000.0)
        val atts = weekBounds.dateKeys.take(5).mapIndexed { i, dk ->
            EmployeeAttendance(
                attendanceCode = "ATT_1_$dk",
                technicianId = 1,
                technicianName = "Andi",
                userEmail = "andi@toko.com",
                dateKey = dk,
                weekCode = weekBounds.weekCode,
                checkInAt = weekBounds.weekStartMillis + i * 86_400_000L + 32_400_000L,
                status = if (i == 1) EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE else EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
                isLate = i == 1,
                lateMinutes = if (i == 1) 12 else 0
            )
        }
        val repair = RepairRecord(
            id = 10,
            customerId = null,
            customerName = "Budi",
            customerPhone = "08123",
            deviceModel = "Samsung A54",
            damageDescription = "Ganti LCD",
            status = RepairStatus.SELESAI,
            technicianId = 1,
            technicianName = "Andi",
            awardedPoints = 45,
            completedAt = weekBounds.weekStartMillis + 3_600_000L,
            pointsAwardedAt = weekBounds.weekStartMillis + 3_600_000L
        )
        val adj = PointAdjustment(
            id = 99,
            repairId = 10,
            technicianId = 1,
            deltaPoints = 10,
            reason = "Bonus revisi cepat",
            createdBy = "Admin",
            createdAt = weekBounds.weekStartMillis + 7_200_000L
        )
        val totalPts = 55
        val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = tech.dailyRate,
                presentDays = 5,
                paidLeaveDays = 0,
                totalPoints = totalPts,
                pointValue = config.pointValue,
                targetPoints = config.targetPoints,
                targetBonusAmount = config.targetBonusAmount,
                kasbonRemainingBalance = 0.0,
                configuredWeeklyKasbonDeduction = 0.0,
                mode = PayrollMode.FULL
            )
        )

        val model = buildPayrollDetailUiModel(
            target = PayrollDetailTarget.Draft(
                tech = tech,
                mode = PayrollMode.FULL,
                calc = calc,
                presentDays = 5,
                paidLeaveDays = 0,
                unpaidLeaveDays = 0,
                totalPoints = totalPts,
                weekBounds = weekBounds,
                payrollConfig = config
            ),
            attendances = atts,
            requests = emptyList(),
            repairs = listOf(repair),
            pointAdjustments = listOf(adj),
            technicians = listOf(tech),
            payrollConfig = config
        )

        assertEquals(calc.totalPay, model.totalPay, 0.001)
        assertEquals(500_000.0, model.baseSalary, 0.001)
        assertEquals(110_000.0, model.pointBonus, 0.001)
        assertEquals(50_000.0, model.targetBonus, 0.001)
        assertEquals(0.0, model.roundingAmount, 0.001)
        assertEquals(660_000.0, model.totalPay, 0.001)
        assertEquals(1, model.serviceItems.size)
        assertEquals(45, model.serviceItems.first().points)
        assertEquals(90_000.0, model.serviceItems.first().amount, 0.001)
        assertEquals(1, model.pointAdjustmentItems.size)
        assertTrue(model.hasAnyAttendanceOrLeaveData)
        assertFalse(model.hasMissingSnapshot)
    }

    @Test
    fun `draft Kasir BASE_ONLY total matches calculator and hides service points and bonus`() {
        val tech = Technician(id = 2, name = "Siti", userEmail = "siti@toko.com", dailyRate = 80_000.0)
        val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = tech.dailyRate,
                presentDays = 5,
                paidLeaveDays = 1,
                totalPoints = 99,
                pointValue = config.pointValue,
                targetPoints = config.targetPoints,
                targetBonusAmount = config.targetBonusAmount,
                mode = PayrollMode.BASE_ONLY
            )
        )
        val model = buildPayrollDetailUiModel(
            target = PayrollDetailTarget.Draft(
                tech = tech,
                mode = PayrollMode.BASE_ONLY,
                calc = calc,
                presentDays = 5,
                paidLeaveDays = 1,
                unpaidLeaveDays = 0,
                totalPoints = 0,
                weekBounds = weekBounds,
                payrollConfig = config
            ),
            attendances = emptyList(),
            requests = emptyList(),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            technicians = listOf(tech),
            payrollConfig = config
        )

        assertEquals(calc.totalPay, model.totalPay, 0.001)
        assertEquals(480_000.0, model.baseSalary, 0.001)
        assertEquals(0.0, model.pointBonus, 0.001)
        assertEquals(0.0, model.targetBonus, 0.001)
        assertTrue(model.serviceItems.isEmpty())
        assertTrue(model.pointAdjustmentItems.isEmpty())
        assertFalse(model.hasAnyAttendanceOrLeaveData)
    }

    @Test
    fun `draft Owner total matches fixed 6-day salary`() {
        val tech = Technician(id = 3, name = "Owner", userEmail = "admin@toko.com", dailyRate = 150_000.0)
        val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = tech.dailyRate,
                presentDays = 0,
                paidLeaveDays = 0,
                totalPoints = 0,
                pointValue = config.pointValue,
                targetPoints = config.targetPoints,
                targetBonusAmount = config.targetBonusAmount,
                mode = PayrollMode.OWNER
            )
        )
        val model = buildPayrollDetailUiModel(
            target = PayrollDetailTarget.Draft(
                tech = tech,
                mode = PayrollMode.OWNER,
                calc = calc,
                presentDays = 0,
                paidLeaveDays = 0,
                unpaidLeaveDays = 0,
                totalPoints = 0,
                weekBounds = weekBounds,
                payrollConfig = config
            ),
            attendances = emptyList(),
            requests = emptyList(),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            technicians = listOf(tech),
            payrollConfig = config
        )

        assertEquals(calc.totalPay, model.totalPay, 0.001)
        assertEquals(900_000.0, model.baseSalary, 0.001)
        assertEquals(0.0, model.kasbonDeduction, 0.001)
        assertEquals(PayrollMode.OWNER, model.mode)
    }

    @Test
    fun `final period uses locked snapshot values and matches slip totalPay`() {
        val slip = WeeklyPayrollRecord(
            payrollCode = "PAY_${weekBounds.weekCode}_andi",
            weekCode = weekBounds.weekCode,
            weekStartMillis = weekBounds.weekStartMillis,
            weekEndMillis = weekBounds.weekEndMillis,
            technicianId = 1,
            technicianName = "Andi",
            userEmail = "andi@toko.com",
            snapshotDailyRate = 90_000.0,
            snapshotPointValue = 1_500.0,
            snapshotTargetPoints = 40,
            snapshotTargetBonus = 40_000.0,
            presentDays = 6,
            lateDays = 0,
            paidLeaveDays = 0,
            unpaidLeaveDays = 0,
            absentDays = 0,
            totalPoints = 40,
            completedServicesCount = 2,
            baseSalary = 540_000.0,
            pointBonus = 60_000.0,
            targetBonus = 40_000.0,
            kasbonDeduction = 20_000.0,
            totalPay = 620_000.0,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
            closedBy = "Admin",
            closedAt = weekBounds.weekEndMillis,
            paidBy = "Admin",
            paidAt = weekBounds.weekEndMillis + 1000L
        )
        // Gunakan config yang berbeda dari snapshot untuk memastikan UI memakai snapshot, bukan config live
        val changedConfig = PayrollConfig(pointValue = 5_000.0, targetPoints = 10, targetBonusAmount = 200_000.0)
        val model = buildPayrollDetailUiModel(
            target = PayrollDetailTarget.Final(
                slip = slip,
                fallbackTech = null,
                mode = PayrollMode.FULL,
                weekBounds = weekBounds
            ),
            attendances = emptyList(),
            requests = emptyList(),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            technicians = emptyList(),
            payrollConfig = changedConfig
        )

        assertTrue(model.isFinal)
        assertFalse(model.hasMissingSnapshot)
        assertNull(model.snapshotWarningMessage)
        assertEquals(slip.totalPay, model.totalPay, 0.001)
        assertEquals(90_000.0, model.dailyRate, 0.001)
        assertEquals(1_500.0, model.pointValue, 0.001)
        assertEquals(40, model.targetPoints)
        assertEquals(40_000.0, model.targetBonusConfigAmount, 0.001)
        assertEquals(60_000.0, model.pointBonus, 0.001)
        assertEquals(40_000.0, model.targetBonus, 0.001)
        assertEquals(20_000.0, model.kasbonDeduction, 0.001)
    }

    @Test
    fun `final period with missing snapshot shows warning instead of silent zero`() {
        val tech = Technician(id = 4, name = "Deni", userEmail = "deni@toko.com", dailyRate = 100_000.0)
        val missingSlipModel = buildPayrollDetailUiModel(
            target = PayrollDetailTarget.Final(
                slip = null,
                fallbackTech = tech,
                mode = PayrollMode.FULL,
                weekBounds = weekBounds
            ),
            attendances = emptyList(),
            requests = emptyList(),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            technicians = listOf(tech),
            payrollConfig = config
        )
        assertTrue(missingSlipModel.hasMissingSnapshot)
        assertTrue(missingSlipModel.snapshotMissingTotal)
        assertNotNull(missingSlipModel.snapshotWarningMessage)
        assertEquals("SNAPSHOT KOSONG", missingSlipModel.statusLabel)

        val zeroRateSlip = WeeklyPayrollRecord(
            payrollCode = "PAY_${weekBounds.weekCode}_deni",
            weekCode = weekBounds.weekCode,
            weekStartMillis = weekBounds.weekStartMillis,
            weekEndMillis = weekBounds.weekEndMillis,
            technicianId = 4,
            technicianName = "Deni",
            snapshotDailyRate = 0.0,
            snapshotPointValue = 0.0,
            snapshotTargetPoints = 0,
            snapshotTargetBonus = 0.0,
            presentDays = 5,
            lateDays = 0,
            paidLeaveDays = 0,
            unpaidLeaveDays = 0,
            absentDays = 1,
            totalPoints = 0,
            completedServicesCount = 0,
            baseSalary = 0.0,
            pointBonus = 0.0,
            targetBonus = 0.0,
            kasbonDeduction = 0.0,
            totalPay = 0.0,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED
        )
        val zeroRateModel = buildPayrollDetailUiModel(
            target = PayrollDetailTarget.Final(
                slip = zeroRateSlip,
                fallbackTech = tech,
                mode = PayrollMode.BASE_ONLY,
                weekBounds = weekBounds
            ),
            attendances = emptyList(),
            requests = emptyList(),
            repairs = emptyList(),
            pointAdjustments = emptyList(),
            technicians = listOf(tech),
            payrollConfig = config
        )
        assertTrue(zeroRateModel.hasMissingSnapshot)
        assertTrue(zeroRateModel.snapshotMissingTotal)
        assertNotNull(zeroRateModel.snapshotWarningMessage)
    }
}

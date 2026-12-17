package com.example

import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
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
}

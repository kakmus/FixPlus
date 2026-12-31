package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.EmployeeAttendance
import com.example.data.EmployeeRequest
import com.example.data.PayrollConfig
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.PayrollMode
import com.example.domain.model.RepairStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmployeePayrollTest {

    // ====================================================================
    // 1. WAJIB: CONTOH UJI RUMUS A SAMPAI E
    // Nilai per poin = 2.000, Target = 50 poin, Bonus target = 50.000
    // ====================================================================

    @Test
    fun `case A - hadir 5, tarif 100k, poin 55, potongan 30k equals 630k`() {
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
                configuredWeeklyKasbonDeduction = 30_000.0
            )
        )
        assertEquals(500_000.0, result.baseSalary, 0.01)
        assertEquals(110_000.0, result.pointBonus, 0.01)
        assertEquals(50_000.0, result.targetBonus, 0.01)
        assertEquals(30_000.0, result.kasbonDeduction, 0.01)
        assertEquals(630_000.0, result.totalPay, 0.01)
    }

    @Test
    fun `case B - poin 49 gets no target bonus and totals 568k`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 5,
                paidLeaveDays = 0,
                totalPoints = 49,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0
            )
        )
        assertEquals(500_000.0, result.baseSalary, 0.01)
        assertEquals(98_000.0, result.pointBonus, 0.01)
        assertEquals(0.0, result.targetBonus, 0.01)
        assertEquals(30_000.0, result.kasbonDeduction, 0.01)
        assertEquals(568_000.0, result.totalPay, 0.01)
    }

    @Test
    fun `case C - hadir 4 forfeits absent day and totals 530k`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 4,
                paidLeaveDays = 0,
                totalPoints = 55,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0
            )
        )
        assertEquals(400_000.0, result.baseSalary, 0.01)
        assertEquals(110_000.0, result.pointBonus, 0.01)
        assertEquals(50_000.0, result.targetBonus, 0.01)
        assertEquals(30_000.0, result.kasbonDeduction, 0.01)
        assertEquals(530_000.0, result.totalPay, 0.01)
    }

    @Test
    fun `case D - hadir 4 plus paid leave 1, tarif 120k, poin 50, no deduction equals 750k`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 120_000.0,
                presentDays = 4,
                paidLeaveDays = 1,
                totalPoints = 50,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 0.0,
                configuredWeeklyKasbonDeduction = 0.0
            )
        )
        assertEquals(600_000.0, result.baseSalary, 0.01)
        assertEquals(100_000.0, result.pointBonus, 0.01)
        assertEquals(50_000.0, result.targetBonus, 0.01)
        assertEquals(0.0, result.kasbonDeduction, 0.01)
        assertEquals(750_000.0, result.totalPay, 0.01)
    }

    @Test
    fun `case E - tidak hadir and poin 0 results in all zeroes`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 0,
                paidLeaveDays = 0,
                totalPoints = 0,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 30_000.0,
                configuredWeeklyKasbonDeduction = 30_000.0
            )
        )
        assertEquals(0.0, result.baseSalary, 0.01)
        assertEquals(0.0, result.pointBonus, 0.01)
        assertEquals(0.0, result.targetBonus, 0.01)
        assertEquals(0.0, result.kasbonDeduction, 0.01)
        assertEquals(0.0, result.totalPay, 0.01)
        assertEquals(30_000.0, result.remainingKasbonAfter, 0.01)
    }

    // ====================================================================
    // 2. ATURAN BISNIS TAMBAHAN (TERLAMBAT, POIN SERVIS, KASBON, KONFLIK)
    // ====================================================================

    @Test
    fun `late tolerance exact boundary is not late while one minute past is late`() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val exactCutoff = Calendar.getInstance(tz).apply {
            set(2026, Calendar.MAY, 4, 9, 15, 30)
        }.timeInMillis
        val oneMinuteAfter = Calendar.getInstance(tz).apply {
            set(2026, Calendar.MAY, 4, 9, 16, 0)
        }.timeInMillis

        val (isLateExact, minsExact) = EmployeePayrollCalculator.calculateLateStatus(
            checkInMillis = exactCutoff,
            workStartHour = 9,
            workStartMinute = 0,
            toleranceMinutes = 15,
            timeZone = tz
        )
        assertFalse(isLateExact)
        assertEquals(0, minsExact)

        val (isLateAfter, minsAfter) = EmployeePayrollCalculator.calculateLateStatus(
            checkInMillis = oneMinuteAfter,
            workStartHour = 9,
            workStartMinute = 0,
            toleranceMinutes = 15,
            timeZone = tz
        )
        assertTrue(isLateAfter)
        assertEquals(16, minsAfter)
    }

    @Test
    fun `service points default to 0 without pointsReward and lock across completed transitions`() {
        val config = PayrollConfig(pointsLow = 10, pointsMedium = 25, pointsHigh = 50)
        val t0 = 1_710_000_000_000L

        val repairWithoutManualPoints = RepairRecord(
            id = 10,
            customerId = 1,
            customerName = "Budi",
            customerPhone = "0812",
            deviceModel = "iPhone 13",
            damageDescription = "Ganti LCD",
            status = RepairStatus.DIKERJAKAN,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Tinggi",
            pointsReward = null
        )

        // 0) Default tanpa pointsReward -> difficultyPoints & calculateServicePoints bernilai 0
        assertEquals(0, repairWithoutManualPoints.difficultyPoints)
        assertEquals(
            0,
            EmployeePayrollCalculator.calculateServicePoints(
                difficulty = "Tinggi",
                pointsReward = null,
                isWarrantyClaim = false,
                hasTechnician = true,
                lowPoints = config.pointsLow,
                mediumPoints = config.pointsMedium,
                highPoints = config.pointsHigh
            )
        )
        val defaultDoneTransition = EmployeePayrollCalculator.applyServicePointTransition(
            previous = repairWithoutManualPoints,
            nextStatus = RepairStatus.SELESAI,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Tinggi",
            pointsReward = null,
            isWarrantyClaim = false,
            config = config,
            nowMillis = t0
        )
        assertEquals(0, defaultDoneTransition.awardedPoints)

        // 0b) Prioritas Katalog Poin: garansi = 0 > pointsReward manual > katalog aktif > 0
        val catalog = listOf(
            com.example.data.PointCatalog(id = 1, jenisServis = "Ganti LCD", poin = 30, aktif = true),
            com.example.data.PointCatalog(id = 2, jenisServis = "Ganti Baterai", poin = 15, aktif = false)
        )
        val fromActiveCatalog = EmployeePayrollCalculator.applyServicePointTransition(
            previous = repairWithoutManualPoints.copy(jenisServis = "ganti lcd"),
            nextStatus = RepairStatus.SELESAI,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Rendah",
            pointsReward = null,
            isWarrantyClaim = false,
            config = config,
            nowMillis = t0,
            jenisServis = "ganti lcd",
            pointCatalog = catalog
        )
        assertEquals(30, fromActiveCatalog.awardedPoints)

        val fromInactiveCatalog = EmployeePayrollCalculator.applyServicePointTransition(
            previous = repairWithoutManualPoints.copy(jenisServis = "Ganti Baterai"),
            nextStatus = RepairStatus.SELESAI,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Rendah",
            pointsReward = null,
            isWarrantyClaim = false,
            config = config,
            nowMillis = t0,
            jenisServis = "Ganti Baterai",
            pointCatalog = catalog
        )
        assertEquals(0, fromInactiveCatalog.awardedPoints)

        val manualOverridesCatalog = EmployeePayrollCalculator.applyServicePointTransition(
            previous = repairWithoutManualPoints.copy(jenisServis = "Ganti LCD", pointsReward = 45),
            nextStatus = RepairStatus.SELESAI,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Rendah",
            pointsReward = 45,
            isWarrantyClaim = false,
            config = config,
            nowMillis = t0,
            jenisServis = "Ganti LCD",
            pointCatalog = catalog
        )
        assertEquals(45, manualOverridesCatalog.awardedPoints)

        val warrantyOverridesCatalog = EmployeePayrollCalculator.applyServicePointTransition(
            previous = repairWithoutManualPoints.copy(jenisServis = "Ganti LCD", pointsReward = 45, isWarrantyClaim = true),
            nextStatus = RepairStatus.SELESAI,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Tinggi",
            pointsReward = 45,
            isWarrantyClaim = true,
            config = config,
            nowMillis = t0,
            jenisServis = "Ganti LCD",
            pointCatalog = catalog
        )
        assertEquals(0, warrantyOverridesCatalog.awardedPoints)

        // Perubahan poin katalog tidak mengubah awardedPoints yang sudah tercatat
        val updatedCatalog = listOf(
            com.example.data.PointCatalog(id = 1, jenisServis = "Ganti LCD", poin = 99, aktif = true)
        )
        val completedFromCatalog = repairWithoutManualPoints.copy(
            status = RepairStatus.SELESAI,
            jenisServis = "Ganti LCD",
            awardedPoints = 30,
            completedAt = t0,
            pointsAwardedAt = t0
        )
        val lockedAfterCatalogChange = EmployeePayrollCalculator.applyServicePointTransition(
            previous = completedFromCatalog,
            nextStatus = RepairStatus.DIAMBIL,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Rendah",
            pointsReward = null,
            isWarrantyClaim = false,
            config = config,
            nowMillis = t0 + 5000L,
            jenisServis = "Ganti LCD",
            pointCatalog = updatedCatalog
        )
        assertEquals(30, lockedAfterCatalogChange.awardedPoints)

        // Matching batch penerapan katalog: hanya SELESAI/DIAMBIL, non-garansi, punya teknisi, efektif = 0, jenis cocok
        val batchRepairs = listOf(
            completedFromCatalog.copy(id = 1, awardedPoints = 0, jenisServis = "Ganti LCD"),
            completedFromCatalog.copy(id = 2, status = RepairStatus.DIAMBIL, awardedPoints = 0, jenisServis = "ganti lcd "),
            completedFromCatalog.copy(id = 3, awardedPoints = 0, isWarrantyClaim = true, jenisServis = "Ganti LCD"),
            completedFromCatalog.copy(id = 4, awardedPoints = 0, technicianId = null, technicianName = null, jenisServis = "Ganti LCD"),
            completedFromCatalog.copy(id = 5, status = RepairStatus.DIKERJAKAN, awardedPoints = null, jenisServis = "Ganti LCD"),
            completedFromCatalog.copy(id = 6, awardedPoints = 20, jenisServis = "Ganti LCD"),
            completedFromCatalog.copy(id = 7, awardedPoints = 0, jenisServis = "Ganti Baterai"),
            completedFromCatalog.copy(id = 8, awardedPoints = 0, jenisServis = "Ganti LCD")
        )
        val batchAdjustments = listOf(
            com.example.data.PointAdjustment(id = 1, repairId = 8, technicianId = 5, deltaPoints = 10, reason = "Manual", createdBy = "Admin")
        )
        val matchedIds = EmployeePayrollCalculator.findMatchingUnassignedCompletedRepairs(
            jenisServis = "Ganti LCD",
            repairs = batchRepairs,
            adjustments = batchAdjustments,
            config = config
        ).map { it.id }
        assertEquals(listOf(1, 2), matchedIds)

        // 1) Admin menetapkan pointsReward = 50 -> naik ke SELESAI dapat 50 poin
        val adminSetRepair = repairWithoutManualPoints.copy(pointsReward = 50)
        assertEquals(50, adminSetRepair.difficultyPoints)
        val doneTransition = EmployeePayrollCalculator.applyServicePointTransition(
            previous = adminSetRepair,
            nextStatus = RepairStatus.SELESAI,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Tinggi",
            pointsReward = 50,
            isWarrantyClaim = false,
            config = config,
            nowMillis = t0
        )
        assertEquals(50, doneTransition.awardedPoints)
        assertEquals(t0, doneTransition.completedAt)

        val doneRepair = adminSetRepair.copy(
            status = RepairStatus.SELESAI,
            completedAt = doneTransition.completedAt,
            awardedPoints = doneTransition.awardedPoints,
            pointsAwardedAt = doneTransition.pointsAwardedAt
        )

        // 2) Status bolak-balik SELESAI <-> DIAMBIL -> awardedPoints TETAP 50 meski pointsReward/config berubah
        val updatedConfig = config.copy(pointsHigh = 999)
        val pickedUpTransition = EmployeePayrollCalculator.applyServicePointTransition(
            previous = doneRepair,
            nextStatus = RepairStatus.DIAMBIL,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Tinggi",
            pointsReward = 80,
            isWarrantyClaim = false,
            config = updatedConfig,
            nowMillis = t0 + 10_000L
        )
        assertEquals(50, pickedUpTransition.awardedPoints)
        assertEquals(t0, pickedUpTransition.completedAt)

        // 3) Status mundur di bawah SELESAI -> poin & waktu selesai dikosongkan
        val revertedTransition = EmployeePayrollCalculator.applyServicePointTransition(
            previous = doneRepair.copy(status = RepairStatus.DIAMBIL),
            nextStatus = RepairStatus.DIKERJAKAN,
            technicianId = 5,
            technicianName = "Andi",
            difficulty = "Tinggi",
            pointsReward = null,
            isWarrantyClaim = false,
            config = updatedConfig,
            nowMillis = t0 + 20_000L
        )
        assertNull(revertedTransition.awardedPoints)
        assertNull(revertedTransition.completedAt)
        assertNull(revertedTransition.pointsAwardedAt)

        // 4) Klaim garansi -> selalu 0 poin; pointsReward berlaku jika bukan garansi
        assertEquals(
            0,
            EmployeePayrollCalculator.calculateServicePoints(
                difficulty = "Tinggi",
                pointsReward = 100,
                isWarrantyClaim = true,
                hasTechnician = true
            )
        )
        assertEquals(
            77,
            EmployeePayrollCalculator.calculateServicePoints(
                difficulty = "Rendah",
                pointsReward = 77,
                isWarrantyClaim = false,
                hasTechnician = true
            )
        )
    }

    @Test
    fun `kasbon partial deduction caps at gross pay and leaves remaining balance open`() {
        val openKasbon = EmployeeRequest(
            id = 1,
            requestCode = "REQ_K_1",
            technicianId = 2,
            technicianName = "Eko",
            type = EmployeePayrollCalculator.REQUEST_TYPE_KASBON,
            status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
            requestedAmount = 300_000.0,
            approvedWeeklyDeduction = 150_000.0,
            remainingAmount = 300_000.0
        )

        val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 1,
                paidLeaveDays = 0,
                totalPoints = 0,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0,
                kasbonRemainingBalance = 300_000.0,
                configuredWeeklyKasbonDeduction = 150_000.0
            )
        )
        assertEquals(100_000.0, calc.kasbonDeduction, 0.01)
        assertEquals(0.0, calc.totalPay, 0.01)
        assertEquals(200_000.0, calc.remainingKasbonAfter, 0.01)

        val allocations = EmployeePayrollCalculator.allocateKasbonDeductions(listOf(openKasbon), calc.kasbonDeduction)
        assertEquals(1, allocations.size)
        assertEquals(200_000.0, allocations.first().first.remainingAmount, 0.01)
        assertEquals(EmployeePayrollCalculator.REQUEST_STATUS_APPROVED, allocations.first().first.status)
    }

    @Test
    fun `paid payroll cannot be overwritten by unpaid cloud snapshot`() {
        val localPaid = WeeklyPayrollRecord(
            payrollCode = "PAY_W-2026-05-04_andi",
            weekCode = "W-2026-05-04",
            weekStartMillis = 1L,
            weekEndMillis = 2L,
            technicianId = 1,
            technicianName = "Andi",
            snapshotDailyRate = 100_000.0,
            snapshotPointValue = 2_000.0,
            snapshotTargetPoints = 50,
            snapshotTargetBonus = 50_000.0,
            presentDays = 5,
            lateDays = 0,
            paidLeaveDays = 0,
            unpaidLeaveDays = 0,
            absentDays = 1,
            totalPoints = 50,
            completedServicesCount = 2,
            baseSalary = 500_000.0,
            pointBonus = 100_000.0,
            targetBonus = 50_000.0,
            kasbonDeduction = 0.0,
            totalPay = 650_000.0,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
            updatedAt = 1_000L
        )

        assertFalse(
            EmployeePayrollCalculator.shouldAcceptRemotePayroll(
                local = localPaid,
                remoteStatus = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED,
                remoteUpdatedAt = 9_999_999L
            )
        )
        assertTrue(
            EmployeePayrollCalculator.shouldAcceptRemotePayroll(
                local = localPaid.copy(status = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED),
                remoteStatus = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
                remoteUpdatedAt = 500L
            )
        )
    }

    // ====================================================================
    // 3. ROOM DAO DUPLICATE GUARD & EXPLICIT MIGRATION 18 -> 19 TEST
    // ====================================================================

    @Test
    fun `duplicate same-day attendance per technician is rejected by Room constraint`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.appDao()
            val att1 = EmployeeAttendance(
                attendanceCode = "ATT_t1_2026-05-04",
                technicianId = 7,
                technicianName = "Rizky",
                userEmail = "rizky@gmail.com",
                dateKey = "2026-05-04",
                weekCode = "W-2026-05-04",
                checkInAt = 1_710_000_000_000L,
                status = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT
            )
            val attDup = att1.copy(
                attendanceCode = "ATT_t1_2026-05-04_dup",
                checkInAt = 1_710_000_060_000L
            )
            val firstId = dao.insertAttendanceIfAbsent(att1)
            val secondId = dao.insertAttendanceIfAbsent(attDup)
            assertTrue(firstId > 0L)
            assertEquals(-1L, secondId)
            assertEquals(1, dao.getAllEmployeeAttendances().first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `explicit migration 18 to 19 preserves legacy technicians IDs and backfills repair points`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "migration_18_19_test_${System.currentTimeMillis()}.db")
        if (dbFile.exists()) dbFile.delete()

        // Bangun database persis versi 18 secara manual dengan SQLiteDatabase
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL("CREATE TABLE `customers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `email` TEXT NOT NULL, `address` TEXT NOT NULL, `loyaltyPoints` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE `technicians` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `isAvailable` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE `spare_parts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `sku` TEXT NOT NULL, `stock` INTEGER NOT NULL, `minStock` INTEGER NOT NULL, `costPrice` REAL NOT NULL, `sellPrice` REAL NOT NULL, `location` TEXT NOT NULL, `isShoppingSelected` INTEGER NOT NULL, `shoppingIgnoredUntil` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE INDEX `index_spare_parts_sku` ON `spare_parts` (`sku`)")
        sqlite.execSQL(
            "CREATE TABLE `repair_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `customerName` TEXT NOT NULL, `customerPhone` TEXT NOT NULL, `deviceModel` TEXT NOT NULL, `serialOrImei` TEXT NOT NULL, `damageDescription` TEXT NOT NULL, `status` TEXT NOT NULL, `technicianId` INTEGER, `technicianName` TEXT, `serviceFee` REAL NOT NULL, `usedPartsJson` TEXT NOT NULL, `totalPrice` REAL NOT NULL, `difficulty` TEXT NOT NULL, `notes` TEXT NOT NULL, `estimatedCost` REAL, `downPayment` REAL, `estimatedCompletionTime` TEXT NOT NULL, `createdByUser` TEXT NOT NULL, `pointsReward` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `completedAt` INTEGER, `warrantyDays` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(`technicianId`) REFERENCES `technicians`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)"
        )
        sqlite.execSQL("CREATE INDEX `index_repair_records_customerId` ON `repair_records` (`customerId`)")
        sqlite.execSQL("CREATE INDEX `index_repair_records_technicianId` ON `repair_records` (`technicianId`)")
        sqlite.execSQL("CREATE TABLE `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceNumber` TEXT NOT NULL, `repairRecordId` INTEGER, `customerId` INTEGER, `customerName` TEXT NOT NULL, `subtotal` REAL NOT NULL, `discount` REAL NOT NULL, `grandTotal` REAL NOT NULL, `paymentMethod` TEXT NOT NULL, `paidAmount` REAL NOT NULL, `changeAmount` REAL NOT NULL, `itemsJson` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `paymentStatus` TEXT NOT NULL, `isVoided` INTEGER NOT NULL, `voidedBy` TEXT, `voidedAt` INTEGER, `voidReason` TEXT, `createdBy` TEXT NOT NULL, FOREIGN KEY(`repairRecordId`) REFERENCES `repair_records`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        sqlite.execSQL("CREATE INDEX `index_transactions_repairRecordId` ON `transactions` (`repairRecordId`)")
        sqlite.execSQL("CREATE INDEX `index_transactions_customerId` ON `transactions` (`customerId`)")
        sqlite.execSQL("CREATE TABLE `users` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `username` TEXT NOT NULL, `role` TEXT NOT NULL, `pin` TEXT NOT NULL, `salt` TEXT NOT NULL, `mustChangePin` INTEGER NOT NULL, `permissionDashboard` INTEGER NOT NULL, `permissionCashier` INTEGER NOT NULL, `permissionServices` INTEGER NOT NULL, `permissionInventory` INTEGER NOT NULL, `permissionCustomers` INTEGER NOT NULL, `permissionUsers` INTEGER NOT NULL, `permissionSettings` INTEGER NOT NULL, `isActive` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE UNIQUE INDEX `index_users_username` ON `users` (`username`)")
        sqlite.execSQL("CREATE TABLE `service_products` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `basePrice` REAL NOT NULL, `points` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE `pre_orders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `repairRecordId` INTEGER, `customerName` TEXT NOT NULL, `customerPhone` TEXT NOT NULL, `dp` REAL NOT NULL, `itemName` TEXT NOT NULL, `qty` INTEGER NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(`repairRecordId`) REFERENCES `repair_records`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        sqlite.execSQL("CREATE INDEX `index_pre_orders_customerId` ON `pre_orders` (`customerId`)")
        sqlite.execSQL("CREATE INDEX `index_pre_orders_repairRecordId` ON `pre_orders` (`repairRecordId`)")
        sqlite.execSQL("CREATE TABLE `requested_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `repairRecordId` INTEGER, `itemName` TEXT NOT NULL, `brandOrSpec` TEXT NOT NULL, `qty` INTEGER NOT NULL, `customerName` TEXT NOT NULL, `customerPhone` TEXT NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(`repairRecordId`) REFERENCES `repair_records`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        sqlite.execSQL("CREATE INDEX `index_requested_items_customerId` ON `requested_items` (`customerId`)")
        sqlite.execSQL("CREATE INDEX `index_requested_items_repairRecordId` ON `requested_items` (`repairRecordId`)")
        sqlite.execSQL("CREATE TABLE `audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `action` TEXT NOT NULL, `details` TEXT NOT NULL, `performedBy` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE `note_reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `category` TEXT NOT NULL, `priority` TEXT NOT NULL, `isPinned` INTEGER NOT NULL, `isReminder` INTEGER NOT NULL, `reminderAt` INTEGER, `isCompleted` INTEGER NOT NULL, `completedAt` INTEGER, `linkedEntityRef` TEXT NOT NULL, `createdBy` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE INDEX `index_note_reminders_isCompleted` ON `note_reminders` (`isCompleted`)")
        sqlite.execSQL("CREATE INDEX `index_note_reminders_reminderAt` ON `note_reminders` (`reminderAt`)")
        sqlite.execSQL("CREATE TABLE `cash_drawer_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionCode` TEXT NOT NULL, `status` TEXT NOT NULL, `openedBy` TEXT NOT NULL, `openedByEmail` TEXT NOT NULL, `openedAt` INTEGER NOT NULL, `openingCash` REAL NOT NULL, `openingNotes` TEXT NOT NULL, `closedBy` TEXT, `closedAt` INTEGER, `expectedCash` REAL, `actualCash` REAL, `discrepancy` REAL, `closingNotes` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE UNIQUE INDEX `index_cash_drawer_sessions_sessionCode` ON `cash_drawer_sessions` (`sessionCode`)")
        sqlite.execSQL("CREATE INDEX `index_cash_drawer_sessions_status` ON `cash_drawer_sessions` (`status`)")
        sqlite.execSQL("CREATE INDEX `index_cash_drawer_sessions_openedAt` ON `cash_drawer_sessions` (`openedAt`)")
        sqlite.execSQL("CREATE TABLE `cash_drawer_movements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionCode` TEXT NOT NULL, `type` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdBy` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        sqlite.execSQL("CREATE INDEX `index_cash_drawer_movements_sessionCode` ON `cash_drawer_movements` (`sessionCode`)")
        sqlite.execSQL("CREATE INDEX `index_cash_drawer_movements_createdAt` ON `cash_drawer_movements` (`createdAt`)")

        // Seed data lama v18
        sqlite.execSQL("INSERT INTO `technicians` (`id`, `name`, `phone`, `isAvailable`) VALUES (42, 'Teknisi Senior', '08111', 1)")
        sqlite.execSQL(
            "INSERT INTO `repair_records` (`id`, `customerId`, `customerName`, `customerPhone`, `deviceModel`, `serialOrImei`, `damageDescription`, `status`, `technicianId`, `technicianName`, `serviceFee`, `usedPartsJson`, `totalPrice`, `difficulty`, `notes`, `estimatedCost`, `downPayment`, `estimatedCompletionTime`, `createdByUser`, `pointsReward`, `createdAt`, `updatedAt`, `completedAt`, `warrantyDays`) " +
                "VALUES (101, NULL, 'Pelanggan 1', '081', 'Samsung A54', '', 'IC Charging', 'SELESAI', 42, 'Teknisi Senior', 200000, '[]', 200000, 'Tinggi', '', NULL, NULL, '', 'Admin', NULL, 1000, 2000, 2500, 0)"
        )
        sqlite.execSQL(
            "INSERT INTO `repair_records` (`id`, `customerId`, `customerName`, `customerPhone`, `deviceModel`, `serialOrImei`, `damageDescription`, `status`, `technicianId`, `technicianName`, `serviceFee`, `usedPartsJson`, `totalPrice`, `difficulty`, `notes`, `estimatedCost`, `downPayment`, `estimatedCompletionTime`, `createdByUser`, `pointsReward`, `createdAt`, `updatedAt`, `completedAt`, `warrantyDays`) " +
                "VALUES (102, NULL, 'Pelanggan 2', '082', 'Vivo Y12', '', 'Servis Manual', 'DIAMBIL', 42, 'Teknisi Senior', 150000, '[]', 150000, 'Rendah', '', NULL, NULL, '', 'Admin', 65, 1000, 2000, 3000, 0)"
        )
        sqlite.execSQL(
            "INSERT INTO `repair_records` (`id`, `customerId`, `customerName`, `customerPhone`, `deviceModel`, `serialOrImei`, `damageDescription`, `status`, `technicianId`, `technicianName`, `serviceFee`, `usedPartsJson`, `totalPrice`, `difficulty`, `notes`, `estimatedCost`, `downPayment`, `estimatedCompletionTime`, `createdByUser`, `pointsReward`, `createdAt`, `updatedAt`, `completedAt`, `warrantyDays`) " +
                "VALUES (103, NULL, 'Pelanggan 3', '083', 'Oppo A5', '', 'Proses', 'DIKERJAKAN', 42, 'Teknisi Senior', 100000, '[]', 100000, 'Sedang', '', NULL, NULL, '', 'Admin', NULL, 1000, 2000, NULL, 0)"
        )
        sqlite.execSQL(
            "INSERT INTO `repair_records` (`id`, `customerId`, `customerName`, `customerPhone`, `deviceModel`, `serialOrImei`, `damageDescription`, `status`, `technicianId`, `technicianName`, `serviceFee`, `usedPartsJson`, `totalPrice`, `difficulty`, `notes`, `estimatedCost`, `downPayment`, `estimatedCompletionTime`, `createdByUser`, `pointsReward`, `createdAt`, `updatedAt`, `completedAt`, `warrantyDays`) " +
                "VALUES (104, NULL, 'Pelanggan 4', '084', 'Xiaomi 12', '', 'Tanpa Tech', 'SELESAI', NULL, NULL, 100000, '[]', 100000, 'Tinggi', '', NULL, NULL, '', 'Admin', NULL, 1000, 2000, 4000, 0)"
        )
        sqlite.version = 18
        sqlite.close()

        // Buka via Room HANYA dengan MIGRATION_18_19 dan TANPA fallbackToDestructiveMigration
        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_18_19,
                AppDatabase.MIGRATION_19_20,
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25,
                AppDatabase.MIGRATION_25_26,
                AppDatabase.MIGRATION_26_27,
                AppDatabase.MIGRATION_27_28,
                AppDatabase.MIGRATION_28_29
            )
            .allowMainThreadQueries()
            .build()

        try {
            val dao = migratedDb.appDao()
            val tech = dao.getTechnicianById(42)
            assertNotNull("ID teknisi lama harus tetap 42", tech)
            assertEquals("Teknisi Senior", tech?.name)

            val r101 = dao.getRepairById(101)
            assertNotNull(r101)
            assertEquals(50, r101?.awardedPoints)
            assertEquals(2500L, r101?.pointsAwardedAt)
            assertEquals(42, r101?.technicianId)
            assertNull("Servis lama harus tetap memiliki jenisServis null", r101?.jenisServis)
            assertEquals("[]", r101?.statusHistoryJson)
            assertEquals("", r101?.waitingPartName)

            val r102 = dao.getRepairById(102)
            assertEquals(65, r102?.awardedPoints) // pointsReward menimpa tabel
            assertEquals(3000L, r102?.pointsAwardedAt)

            val r103 = dao.getRepairById(103)
            assertNull("Servis belum selesai tidak boleh punya awardedPoints", r103?.awardedPoints)

            val r104 = dao.getRepairById(104)
            assertEquals("Servis selesai tanpa teknisi harus 0 poin", 0, r104?.awardedPoints)

            val cfg = dao.getPayrollConfigOnce()
            assertNotNull("PayrollConfig default harus tersedia setelah migrasi", cfg)
            assertEquals(2000.0, cfg?.pointValue ?: 0.0, 0.01)
            assertEquals(50, cfg?.targetPoints)

            val insertedCatId = dao.insertPointCatalog(
                com.example.data.PointCatalog(
                    jenisServis = "Ganti LCD",
                    poin = 30,
                    kataKunci = "lcd, layar",
                    aktif = true,
                    updatedBy = "Admin"
                )
            )
            assertTrue(insertedCatId > 0L)
            val loadedCat = dao.getPointCatalogByJenis("ganti lcd")
            assertNotNull(loadedCat)
            assertEquals(30, loadedCat?.poin)
            assertEquals(true, loadedCat?.aktif)

            val firstSugId = dao.insertPointSuggestion(
                com.example.data.PointSuggestion(
                    repairId = 101,
                    kandidatJson = """[{"catalogId":1,"jenis":"Ganti LCD","poin":30,"skor":2,"alasan":"lcd (part)"}]""",
                    kepercayaan = com.example.domain.ServiceTypeDetector.CONFIDENCE_HIGH,
                    status = com.example.domain.ServiceTypeDetector.STATUS_PENDING,
                    createdAt = 1_000L,
                    updatedAt = 1_000L
                )
            )
            assertTrue(firstSugId > 0L)
            val duplicateSugId = dao.insertPointSuggestion(
                com.example.data.PointSuggestion(
                    repairId = 101,
                    kandidatJson = "[]",
                    kepercayaan = com.example.domain.ServiceTypeDetector.CONFIDENCE_NONE,
                    status = com.example.domain.ServiceTypeDetector.STATUS_PENDING,
                    createdAt = 2_000L,
                    updatedAt = 2_000L
                )
            )
            assertEquals("repairId unik harus menolak duplikat PointSuggestion", -1L, duplicateSugId)
            val loadedSug = dao.getPointSuggestionByRepairId(101)
            assertNotNull(loadedSug)
            assertEquals(com.example.domain.ServiceTypeDetector.CONFIDENCE_HIGH, loadedSug?.kepercayaan)
            assertEquals(com.example.domain.ServiceTypeDetector.STATUS_PENDING, loadedSug?.status)
            assertEquals(1, dao.getPendingPointSuggestions().first().size)
        } finally {
            migratedDb.close()
            if (dbFile.exists()) dbFile.delete()
        }
    }

    // ====================================================================
    // 4. ATURAN GAJI BERDASARKAN ROLE (OWNER / BASE_ONLY / FULL)
    // ====================================================================

    @Test
    fun `kasir BASE_ONLY ignores points and bonus while keeping base salary and kasbon`() {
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
    fun `teknisi FULL keeps points and target bonus totaling 630k`() {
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
    fun `admin OWNER pays dailyRate times 6 regardless of attendance points or kasbon`() {
        val result = EmployeePayrollCalculator.calculateWeeklyPayroll(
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
        assertEquals(600_000.0, result.baseSalary, 0.01)
        assertEquals(0.0, result.pointBonus, 0.01)
        assertEquals(0.0, result.targetBonus, 0.01)
        assertEquals(0.0, result.kasbonDeduction, 0.01)
        assertEquals(600_000.0, result.totalPay, 0.01)
        assertEquals(30_000.0, result.remainingKasbonAfter, 0.01)
    }

    @Test
    fun `payrollModeFor maps technician userEmail case-insensitively to User role`() {
        val users = listOf(
            User(id = 1, name = "Owner", username = "Owner@Toko.com", role = "Admin", pin = "1234"),
            User(id = 2, name = "Kasir", username = "kasir@toko.com", role = "Kasir", pin = "1234"),
            User(id = 3, name = "Teknisi", username = "tech@toko.com", role = "Teknisi", pin = "1234")
        )
        assertEquals(PayrollMode.OWNER, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Owner", userEmail = "owner@toko.com"), users))
        assertEquals(PayrollMode.BASE_ONLY, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Kasir", userEmail = "KASIR@TOKO.COM"), users))
        assertEquals(PayrollMode.FULL, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Teknisi", userEmail = "tech@toko.com"), users))
        assertEquals(PayrollMode.FULL, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Tanpa Akun", userEmail = ""), users))
        assertEquals(PayrollMode.FULL, EmployeePayrollCalculator.payrollModeFor(Technician(name = "Tidak Cocok", userEmail = "other@toko.com"), users))
    }
}

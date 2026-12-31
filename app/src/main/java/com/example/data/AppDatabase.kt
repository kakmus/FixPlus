package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.BuildConfig

@Database(
    entities = [
        Customer::class,
        Technician::class,
        SparePart::class,
        RepairRecord::class,
        Transaction::class,
        User::class,
        ServiceProduct::class,
        PreOrder::class,
        RequestedItem::class,
        AuditLog::class,
        NoteReminder::class,
        CashDrawerSession::class,
        CashDrawerMovement::class,
        PayrollConfig::class,
        EmployeeAttendance::class,
        EmployeeRequest::class,
        EmployeeAnnouncement::class,
        WeeklyPayrollRecord::class,
        PointAdjustment::class,
        Ijin::class,
        Bon::class,
        BonPotongan::class,
        SnapshotPeriode::class,
        SnapshotPeriodeRevision::class,
        LokasiCek::class,
        PointCatalog::class,
        PointSuggestion::class
    ],
    version = 29,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN isVoided INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN voidedBy TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE transactions ADD COLUMN voidedAt INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE transactions ADD COLUMN voidReason TEXT DEFAULT NULL")
                
                db.execSQL("ALTER TABLE users ADD COLUMN salt TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE users ADD COLUMN mustChangePin INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Clean up duplicate usernames if any before creating the UNIQUE index
                db.execSQL("DELETE FROM users WHERE id NOT IN (SELECT MIN(id) FROM users GROUP BY username)")
                
                // 2. Create indices on existing tables
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_spare_parts_sku` ON `spare_parts` (`sku`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repair_records_customerId` ON `repair_records` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repair_records_technicianId` ON `repair_records` (`technicianId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_repairRecordId` ON `transactions` (`repairRecordId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_customerId` ON `transactions` (`customerId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_users_username` ON `users` (`username`)")

                // 3. Migrate pre_orders table safely preserving old data and adding foreign keys
                db.execSQL("ALTER TABLE pre_orders RENAME TO pre_orders_old")
                db.execSQL("CREATE TABLE `pre_orders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `repairRecordId` INTEGER, `customerName` TEXT NOT NULL, `customerPhone` TEXT NOT NULL, `dp` REAL NOT NULL, `itemName` TEXT NOT NULL, `qty` INTEGER NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`repairRecordId`) REFERENCES `repair_records`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )")
                db.execSQL("INSERT INTO pre_orders (id, customerName, customerPhone, dp, itemName, qty, status, notes, createdAt) SELECT id, customerName, customerPhone, dp, itemName, qty, status, notes, createdAt FROM pre_orders_old")
                db.execSQL("DROP TABLE pre_orders_old")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pre_orders_customerId` ON `pre_orders` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pre_orders_repairRecordId` ON `pre_orders` (`repairRecordId`)")

                // 4. Migrate requested_items table safely preserving old data and adding foreign keys
                db.execSQL("ALTER TABLE requested_items RENAME TO requested_items_old")
                db.execSQL("CREATE TABLE `requested_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `repairRecordId` INTEGER, `itemName` TEXT NOT NULL, `brandOrSpec` TEXT NOT NULL, `qty` INTEGER NOT NULL, `customerName` TEXT NOT NULL, `customerPhone` TEXT NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`repairRecordId`) REFERENCES `repair_records`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )")
                db.execSQL("INSERT INTO requested_items (id, itemName, brandOrSpec, qty, customerName, customerPhone, status, notes, createdAt) SELECT id, itemName, brandOrSpec, qty, customerName, customerPhone, status, notes, createdAt FROM requested_items_old")
                db.execSQL("DROP TABLE requested_items_old")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_requested_items_customerId` ON `requested_items` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_requested_items_repairRecordId` ON `requested_items` (`repairRecordId`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN permissionSettings INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `action` TEXT NOT NULL, `details` TEXT NOT NULL, `performedBy` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN createdBy TEXT NOT NULL DEFAULT 'Admin'")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_reminders` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`priority` TEXT NOT NULL, " +
                        "`isPinned` INTEGER NOT NULL, " +
                        "`isReminder` INTEGER NOT NULL, " +
                        "`reminderAt` INTEGER, " +
                        "`isCompleted` INTEGER NOT NULL, " +
                        "`completedAt` INTEGER, " +
                        "`linkedEntityRef` TEXT NOT NULL, " +
                        "`createdBy` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_reminders_isCompleted` ON `note_reminders` (`isCompleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_reminders_reminderAt` ON `note_reminders` (`reminderAt`)")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cash_drawer_sessions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionCode` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`openedBy` TEXT NOT NULL, " +
                        "`openedByEmail` TEXT NOT NULL, " +
                        "`openedAt` INTEGER NOT NULL, " +
                        "`openingCash` REAL NOT NULL, " +
                        "`openingNotes` TEXT NOT NULL, " +
                        "`closedBy` TEXT, " +
                        "`closedAt` INTEGER, " +
                        "`expectedCash` REAL, " +
                        "`actualCash` REAL, " +
                        "`discrepancy` REAL, " +
                        "`closingNotes` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cash_drawer_sessions_sessionCode` ON `cash_drawer_sessions` (`sessionCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_drawer_sessions_status` ON `cash_drawer_sessions` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_drawer_sessions_openedAt` ON `cash_drawer_sessions` (`openedAt`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cash_drawer_movements` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionCode` TEXT NOT NULL, " +
                        "`type` TEXT NOT NULL, " +
                        "`amount` REAL NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`notes` TEXT NOT NULL, " +
                        "`createdBy` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_drawer_movements_sessionCode` ON `cash_drawer_movements` (`sessionCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_drawer_movements_createdAt` ON `cash_drawer_movements` (`createdAt`)")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Perluas tabel technicians tanpa mengubah ID teknisi lama
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `userEmail` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `dailyRate` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")

                // 2. Perluas tabel repair_records untuk status klaim garansi & snapshot poin
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `isWarrantyClaim` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `awardedPoints` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `pointsAwardedAt` INTEGER DEFAULT NULL")

                // Backfill poin servis lama yang sudah selesai & memiliki teknisi (bukan klaim garansi = 0)
                db.execSQL(
                    """
                    UPDATE `repair_records`
                    SET `awardedPoints` = CASE
                        WHEN `isWarrantyClaim` != 0 THEN 0
                        WHEN (`technicianId` IS NULL OR `technicianId` <= 0) AND (`technicianName` IS NULL OR TRIM(`technicianName`) = '') THEN 0
                        WHEN `pointsReward` IS NOT NULL AND `pointsReward` > 0 THEN `pointsReward`
                        WHEN LOWER(TRIM(`difficulty`)) = 'rendah' THEN 10
                        WHEN LOWER(TRIM(`difficulty`)) = 'tinggi' THEN 50
                        ELSE 25
                    END,
                    `pointsAwardedAt` = COALESCE(`completedAt`, `updatedAt`, `createdAt`)
                    WHERE `status` IN ('SELESAI', 'DIAMBIL', 'Selesai', 'Diambil')
                    """.trimIndent()
                )

                // 3. Buat tabel payroll_configs dan isi pengaturan awal
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `payroll_configs` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`workStartHour` INTEGER NOT NULL, " +
                        "`workStartMinute` INTEGER NOT NULL, " +
                        "`lateToleranceMinutes` INTEGER NOT NULL, " +
                        "`pointValue` REAL NOT NULL, " +
                        "`targetPoints` INTEGER NOT NULL, " +
                        "`targetBonusAmount` REAL NOT NULL, " +
                        "`pointsLow` INTEGER NOT NULL, " +
                        "`pointsMedium` INTEGER NOT NULL, " +
                        "`pointsHigh` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `payroll_configs` (" +
                        "`id`, `workStartHour`, `workStartMinute`, `lateToleranceMinutes`, " +
                        "`pointValue`, `targetPoints`, `targetBonusAmount`, `pointsLow`, `pointsMedium`, `pointsHigh`, `updatedAt`" +
                        ") VALUES (1, 9, 0, 15, 2000.0, 50, 50000.0, 10, 25, 50, 0)"
                )

                // 4. Buat tabel employee_attendances (unik per orang per hari)
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `employee_attendances` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`attendanceCode` TEXT NOT NULL, " +
                        "`technicianId` INTEGER NOT NULL, " +
                        "`technicianName` TEXT NOT NULL, " +
                        "`userEmail` TEXT NOT NULL, " +
                        "`dateKey` TEXT NOT NULL, " +
                        "`weekCode` TEXT NOT NULL, " +
                        "`checkInAt` INTEGER NOT NULL, " +
                        "`checkOutAt` INTEGER, " +
                        "`isLate` INTEGER NOT NULL, " +
                        "`lateMinutes` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`notes` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_attendances_attendanceCode` ON `employee_attendances` (`attendanceCode`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_attendances_technicianId_dateKey` ON `employee_attendances` (`technicianId`, `dateKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_attendances_dateKey` ON `employee_attendances` (`dateKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_attendances_weekCode` ON `employee_attendances` (`weekCode`)")

                // 5. Buat tabel employee_requests (izin & kasbon)
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `employee_requests` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`requestCode` TEXT NOT NULL, " +
                        "`technicianId` INTEGER NOT NULL, " +
                        "`technicianName` TEXT NOT NULL, " +
                        "`userEmail` TEXT NOT NULL, " +
                        "`type` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`startDateKey` TEXT NOT NULL, " +
                        "`endDateKey` TEXT NOT NULL, " +
                        "`isPaidLeave` INTEGER NOT NULL, " +
                        "`requestedAmount` REAL NOT NULL, " +
                        "`approvedWeeklyDeduction` REAL NOT NULL, " +
                        "`remainingAmount` REAL NOT NULL, " +
                        "`reason` TEXT NOT NULL, " +
                        "`adminNote` TEXT NOT NULL, " +
                        "`reviewedBy` TEXT, " +
                        "`reviewedAt` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_requests_requestCode` ON `employee_requests` (`requestCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_requests_technicianId` ON `employee_requests` (`technicianId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_requests_status` ON `employee_requests` (`status`)")

                // 6. Buat tabel weekly_payrolls (snapshot gaji mingguan)
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weekly_payrolls` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`payrollCode` TEXT NOT NULL, " +
                        "`weekCode` TEXT NOT NULL, " +
                        "`weekStartMillis` INTEGER NOT NULL, " +
                        "`weekEndMillis` INTEGER NOT NULL, " +
                        "`technicianId` INTEGER NOT NULL, " +
                        "`technicianName` TEXT NOT NULL, " +
                        "`userEmail` TEXT NOT NULL, " +
                        "`snapshotDailyRate` REAL NOT NULL, " +
                        "`snapshotPointValue` REAL NOT NULL, " +
                        "`snapshotTargetPoints` INTEGER NOT NULL, " +
                        "`snapshotTargetBonus` REAL NOT NULL, " +
                        "`presentDays` INTEGER NOT NULL, " +
                        "`lateDays` INTEGER NOT NULL, " +
                        "`paidLeaveDays` INTEGER NOT NULL, " +
                        "`unpaidLeaveDays` INTEGER NOT NULL, " +
                        "`absentDays` INTEGER NOT NULL, " +
                        "`totalPoints` INTEGER NOT NULL, " +
                        "`completedServicesCount` INTEGER NOT NULL, " +
                        "`baseSalary` REAL NOT NULL, " +
                        "`pointBonus` REAL NOT NULL, " +
                        "`targetBonus` REAL NOT NULL, " +
                        "`kasbonDeduction` REAL NOT NULL, " +
                        "`totalPay` REAL NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`kasbonDeductionsJson` TEXT NOT NULL, " +
                        "`notes` TEXT NOT NULL, " +
                        "`closedBy` TEXT NOT NULL, " +
                        "`closedAt` INTEGER NOT NULL, " +
                        "`paidBy` TEXT, " +
                        "`paidAt` INTEGER, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_weekly_payrolls_payrollCode` ON `weekly_payrolls` (`payrollCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weekly_payrolls_weekCode` ON `weekly_payrolls` (`weekCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weekly_payrolls_technicianId` ON `weekly_payrolls` (`technicianId`)")
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `subType` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `targetDateKey` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `proposedCheckInAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `proposedCheckOutAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `proposedAttendanceStatus` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `targetRepairId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `proposedPoints` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `employee_requests` ADD COLUMN `proposedWeekCode` TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `employee_announcements` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`announcementCode` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`message` TEXT NOT NULL, " +
                        "`isPinned` INTEGER NOT NULL, " +
                        "`createdBy` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_announcements_announcementCode` ON `employee_announcements` (`announcementCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_announcements_createdAt` ON `employee_announcements` (`createdAt`)")
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `point_adjustments` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`repairId` INTEGER NOT NULL, " +
                        "`technicianId` INTEGER NOT NULL, " +
                        "`deltaPoints` INTEGER NOT NULL, " +
                        "`reason` TEXT NOT NULL, " +
                        "`createdBy` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_point_adjustments_repairId` ON `point_adjustments` (`repairId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_point_adjustments_technicianId` ON `point_adjustments` (`technicianId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_point_adjustments_createdAt` ON `point_adjustments` (`createdAt`)")
            }
        }

        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `pickedUpAt` INTEGER DEFAULT NULL")
                db.execSQL("UPDATE `repair_records` SET `pickedUpAt` = `updatedAt` WHERE `status` = 'DIAMBIL'")
            }
        }

        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ijin` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`teknisiId` INTEGER NOT NULL, " +
                        "`tanggal` INTEGER NOT NULL, " +
                        "`alasan` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ijin_teknisiId` ON `ijin` (`teknisiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ijin_tanggal` ON `ijin` (`tanggal`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ijin_status` ON `ijin` (`status`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `bon` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`teknisiId` INTEGER NOT NULL, " +
                        "`tanggal` INTEGER NOT NULL, " +
                        "`nominal` REAL NOT NULL, " +
                        "`keterangan` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bon_teknisiId` ON `bon` (`teknisiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bon_tanggal` ON `bon` (`tanggal`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `bon_potongan` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`bonId` INTEGER NOT NULL, " +
                        "`tanggal` INTEGER NOT NULL, " +
                        "`nominal` REAL NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`bonId`) REFERENCES `bon`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bon_potongan_bonId` ON `bon_potongan` (`bonId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bon_potongan_tanggal` ON `bon_potongan` (`tanggal`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `snapshot_periode` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`periode` TEXT NOT NULL, " +
                        "`teknisiId` INTEGER NOT NULL, " +
                        "`tarifHarian` REAL NOT NULL, " +
                        "`nilaiPoin` REAL NOT NULL, " +
                        "`targetPoin` INTEGER NOT NULL, " +
                        "`nominalBonus` REAL NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_snapshot_periode_periode_teknisiId` ON `snapshot_periode` (`periode`, `teknisiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_snapshot_periode_periode` ON `snapshot_periode` (`periode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_snapshot_periode_teknisiId` ON `snapshot_periode` (`teknisiId`)")
            }
        }

        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `snapshot_periode_revisions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`snapshotId` INTEGER NOT NULL, " +
                        "`periode` TEXT NOT NULL, " +
                        "`teknisiId` INTEGER NOT NULL, " +
                        "`oldTarifHarian` REAL, " +
                        "`oldNilaiPoin` REAL, " +
                        "`oldTargetPoin` INTEGER, " +
                        "`oldNominalBonus` REAL, " +
                        "`newTarifHarian` REAL NOT NULL, " +
                        "`newNilaiPoin` REAL NOT NULL, " +
                        "`newTargetPoin` INTEGER NOT NULL, " +
                        "`newNominalBonus` REAL NOT NULL, " +
                        "`waktu` INTEGER NOT NULL, " +
                        "`diubahOleh` TEXT NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_snapshot_periode_revisions_snapshotId` ON `snapshot_periode_revisions` (`snapshotId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_snapshot_periode_revisions_periode_teknisiId` ON `snapshot_periode_revisions` (`periode`, `teknisiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_snapshot_periode_revisions_waktu` ON `snapshot_periode_revisions` (`waktu`)")
            }
        }

        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Tambah jadwal kerja per teknisi (null = ikut pengaturan umum)
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `jamMasuk` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `jamIstirahatMulai` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `jamIstirahatSelesai` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `technicians` ADD COLUMN `jamPulang` TEXT DEFAULT NULL")

                // 2. Tambah konfigurasi absensi otomatis pada payroll_configs
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `absensiOtomatisAktif` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `shopLatitude` REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `shopLongitude` REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `attendanceRadiusMeters` INTEGER NOT NULL DEFAULT 100")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `defaultBreakStart` TEXT NOT NULL DEFAULT '12:00'")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `defaultBreakEnd` TEXT NOT NULL DEFAULT '13:00'")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `defaultWorkEnd` TEXT NOT NULL DEFAULT '17:00'")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `checkInIntervalMinutes` INTEGER NOT NULL DEFAULT 5")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `checkOutIntervalMinutes` INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE `payroll_configs` ADD COLUMN `postCheckoutVerifyMinutes` INTEGER NOT NULL DEFAULT 60")

                // 3. Perluas employee_attendances (data lama diberi sumber = MANUAL)
                db.execSQL("ALTER TABLE `employee_attendances` ADD COLUMN `sumber` TEXT NOT NULL DEFAULT 'MANUAL'")
                db.execSQL("ALTER TABLE `employee_attendances` ADD COLUMN `checkOutSource` TEXT DEFAULT NULL")

                // 4. Buat tabel lokasi_cek (hanya hasil cek, bukan jejak lokasi mentah)
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lokasi_cek` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`teknisiId` INTEGER NOT NULL, " +
                        "`waktu` INTEGER NOT NULL, " +
                        "`jenis` TEXT NOT NULL, " +
                        "`dalamRadius` INTEGER NOT NULL, " +
                        "`jarak` REAL NOT NULL, " +
                        "`mockLocation` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_lokasi_cek_teknisiId` ON `lokasi_cek` (`teknisiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_lokasi_cek_waktu` ON `lokasi_cek` (`waktu`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_lokasi_cek_jenis` ON `lokasi_cek` (`jenis`)")
            }
        }

        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `jenisServis` TEXT DEFAULT NULL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `point_catalog` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`jenisServis` TEXT NOT NULL, " +
                        "`poin` INTEGER NOT NULL, " +
                        "`kataKunci` TEXT NOT NULL, " +
                        "`aktif` INTEGER NOT NULL, " +
                        "`updatedBy` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_point_catalog_jenisServis` ON `point_catalog` (`jenisServis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_point_catalog_aktif` ON `point_catalog` (`aktif`)")
            }
        }

        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `point_suggestions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`repairId` INTEGER NOT NULL, " +
                        "`kandidatJson` TEXT NOT NULL, " +
                        "`kepercayaan` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`diputuskanOleh` TEXT, " +
                        "`diputuskanAt` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_point_suggestions_repairId` ON `point_suggestions` (`repairId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_point_suggestions_status` ON `point_suggestions` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_point_suggestions_kepercayaan` ON `point_suggestions` (`kepercayaan`)")
            }
        }

        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `finalPrice` REAL DEFAULT NULL")
            }
        }

        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `statusHistoryJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `repair_records` ADD COLUMN `waitingPartName` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val builder = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "servis_hp_pos_database"
                ).addMigrations(
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21,
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                    MIGRATION_25_26,
                    MIGRATION_26_27,
                    MIGRATION_27_28,
                    MIGRATION_28_29
                )
                 .fallbackToDestructiveMigration()

                val instance = builder.build()
                INSTANCE = instance
                instance
            }
        }

        fun closeDatabase() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }
    }
}

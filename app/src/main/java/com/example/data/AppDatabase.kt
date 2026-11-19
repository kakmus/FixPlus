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
        NoteReminder::class
    ],
    version = 17,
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
                    MIGRATION_16_17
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

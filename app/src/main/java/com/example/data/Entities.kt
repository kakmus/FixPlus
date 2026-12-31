package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index
import com.example.domain.model.RepairStatus
import java.util.UUID

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val phone: String, // WhatsApp number
    val email: String = "",
    val address: String = "",
    val loyaltyPoints: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "technicians")
data class Technician(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val phone: String = "",
    val isAvailable: Boolean = true,
    val userEmail: String = "",
    val dailyRate: Double = 0.0,
    val jamMasuk: String? = null,
    val jamIstirahatMulai: String? = null,
    val jamIstirahatSelesai: String? = null,
    val jamPulang: String? = null,
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "spare_parts",
    indices = [Index(value = ["sku"])]
)
data class SparePart(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val sku: String = "",
    val stock: Int = 0,
    val minStock: Int = 5,
    val costPrice: Double = 0.0, // Purchase price (Harga Beli)
    val sellPrice: Double = 0.0, // Retail price (Harga Jual)
    val location: String = "", // Drawer/Shelf location
    val isShoppingSelected: Boolean = false,
    val shoppingIgnoredUntil: Long = 0L
)

@Entity(
    tableName = "repair_records",
    foreignKeys = [
        ForeignKey(
            entity = Customer::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Technician::class,
            parentColumns = ["id"],
            childColumns = ["technicianId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["technicianId"])
    ]
)
data class RepairRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val customerId: Int?,
    val customerName: String,
    val customerPhone: String,
    val deviceModel: String,
    val serialOrImei: String = "",
    val damageDescription: String,
    val status: RepairStatus = RepairStatus.ANTRI,
    val technicianId: Int? = null,
    val technicianName: String? = null,
    val serviceFee: Double = 0.0,
    val usedPartsJson: String = "[]", // [{"partId": 1, "name": "LCD", "qty": 1, "sellPrice": 150000}]
    val totalPrice: Double = 0.0, // serviceFee + parts total
    val difficulty: String = "Sedang", // Rendah, Sedang, Tinggi
    val notes: String = "",
    val estimatedCost: Double? = null,
    val downPayment: Double? = null,
    val estimatedCompletionTime: String = "",
    val createdByUser: String = "",
    val pointsReward: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val warrantyDays: Int = 0,
    val isWarrantyClaim: Boolean = false,
    val awardedPoints: Int? = null,
    val pointsAwardedAt: Long? = null,
    val pickedUpAt: Long? = null,
    val jenisServis: String? = null,
    val finalPrice: Double? = null,
    val statusHistoryJson: String = "[]",
    val waitingPartName: String = ""
) {
    val serviceId: String
        get() = "SRV-${createdAt / 1000}"

    val difficultyPoints: Int
        get() = when {
            isWarrantyClaim -> 0
            awardedPoints != null -> awardedPoints
            pointsReward != null && pointsReward!! > 0 -> pointsReward!!
            else -> 0
        }
}

enum class PaymentStatus { LUNAS, DP_SEBAGIAN, BON_PIUTANG }

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = RepairRecord::class,
            parentColumns = ["id"],
            childColumns = ["repairRecordId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = Customer::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["repairRecordId"]),
        Index(value = ["customerId"])
    ]
)
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val invoiceNumber: String = "INV-${System.currentTimeMillis() / 1000}",
    val repairRecordId: Int? = null, // Linked repair if any
    val customerId: Int? = null,
    val customerName: String,
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val grandTotal: Double = 0.0,
    val paymentMethod: String = "Tunai", // Tunai, Transfer, E-Wallet, Kartu
    val paidAmount: Double = 0.0,
    val changeAmount: Double = 0.0,
    val itemsJson: String = "[]", // List of items/services sold: [{"name": "...", "qty": 1, "price": 100.0}]
    val timestamp: Long = System.currentTimeMillis(),
    val paymentStatus: PaymentStatus = PaymentStatus.LUNAS,
    val isVoided: Boolean = false,
    val voidedBy: String? = null,
    val voidedAt: Long? = null,
    val voidReason: String? = null,
    val createdBy: String = "Admin"
)

@Entity(
    tableName = "users",
    indices = [Index(value = ["username"], unique = true)]
)
data class User(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val username: String,
    val role: String, // Admin, Kasir, Teknisi (we keep role as a helper, but authorize via permissions)
    val pin: String,  // Hashed PIN
    val salt: String = "", // Salt for PIN hashing
    val mustChangePin: Boolean = false, // Must change PIN on first login
    val permissionDashboard: Boolean = true,
    val permissionCashier: Boolean = true,
    val permissionServices: Boolean = true,
    val permissionInventory: Boolean = true,
    val permissionCustomers: Boolean = true,
    val permissionUsers: Boolean = true,
    val permissionSettings: Boolean = true,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "service_products")
data class ServiceProduct(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val basePrice: Double = 0.0,
    val points: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pre_orders",
    foreignKeys = [
        ForeignKey(
            entity = Customer::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = RepairRecord::class,
            parentColumns = ["id"],
            childColumns = ["repairRecordId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["repairRecordId"])
    ]
)
data class PreOrder(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val customerId: Int? = null,
    val repairRecordId: Int? = null,
    val customerName: String,
    val customerPhone: String,
    val dp: Double = 0.0,
    val itemName: String,
    val qty: Int = 1,
    val status: String = "Pending", // Pending, Dipesan, Tiba, Diambil, Batal
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "requested_items",
    foreignKeys = [
        ForeignKey(
            entity = Customer::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = RepairRecord::class,
            parentColumns = ["id"],
            childColumns = ["repairRecordId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["repairRecordId"])
    ]
)
data class RequestedItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val customerId: Int? = null,
    val repairRecordId: Int? = null,
    val itemName: String,
    val brandOrSpec: String = "",
    val qty: Int = 1,
    val customerName: String = "",
    val customerPhone: String = "",
    val status: String = "Baru", // Baru, Dipesan, Tersedia, Ditolak
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val action: String,
    val details: String,
    val performedBy: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "note_reminders",
    indices = [
        Index(value = ["isCompleted"]),
        Index(value = ["reminderAt"])
    ]
)
data class NoteReminder(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val content: String = "",
    val category: String = "Umum", // Umum, Servis, Belanja/Stok, Keuangan, Pelanggan
    val priority: String = "Normal", // Rendah, Normal, Tinggi, Mendesak
    val isPinned: Boolean = false,
    val isReminder: Boolean = false,
    val reminderAt: Long? = null,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null,
    val linkedEntityRef: String = "",
    val createdBy: String = "Admin",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cash_drawer_sessions",
    indices = [
        Index(value = ["sessionCode"], unique = true),
        Index(value = ["status"]),
        Index(value = ["openedAt"])
    ]
)
data class CashDrawerSession(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val sessionCode: String,
    val status: String = "OPEN", // OPEN, CLOSED
    val openedBy: String,
    val openedByEmail: String = "",
    val openedAt: Long = System.currentTimeMillis(),
    val openingCash: Double = 0.0,
    val openingNotes: String = "",
    val closedBy: String? = null,
    val closedAt: Long? = null,
    val expectedCash: Double? = null,
    val actualCash: Double? = null,
    val discrepancy: Double? = null,
    val closingNotes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cash_drawer_movements",
    indices = [
        Index(value = ["sessionCode"]),
        Index(value = ["createdAt"])
    ]
)
data class CashDrawerMovement(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val sessionCode: String,
    val type: String, // IN, OUT
    val amount: Double,
    val category: String = "Lainnya",
    val notes: String = "",
    val createdBy: String = "Admin",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "payroll_configs")
data class PayrollConfig(
    @PrimaryKey val id: Int = 1,
    val workStartHour: Int = 9,
    val workStartMinute: Int = 0,
    val lateToleranceMinutes: Int = 15,
    val pointValue: Double = 2000.0,
    val targetPoints: Int = 50,
    val targetBonusAmount: Double = 50000.0,
    val pointsLow: Int = 10,
    val pointsMedium: Int = 25,
    val pointsHigh: Int = 50,
    val absensiOtomatisAktif: Boolean = false,
    val shopLatitude: Double? = null,
    val shopLongitude: Double? = null,
    val attendanceRadiusMeters: Int = 100,
    val defaultBreakStart: String = "12:00",
    val defaultBreakEnd: String = "13:00",
    val defaultWorkEnd: String = "17:00",
    val checkInIntervalMinutes: Int = 5,
    val checkOutIntervalMinutes: Int = 10,
    val postCheckoutVerifyMinutes: Int = 60,
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "employee_attendances",
    indices = [
        Index(value = ["attendanceCode"], unique = true),
        Index(value = ["technicianId", "dateKey"], unique = true),
        Index(value = ["dateKey"]),
        Index(value = ["weekCode"])
    ]
)
data class EmployeeAttendance(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val attendanceCode: String,
    val technicianId: Int,
    val technicianName: String,
    val userEmail: String = "",
    val dateKey: String, // yyyy-MM-dd
    val weekCode: String, // W-yyyy-MM-dd
    val checkInAt: Long,
    val checkOutAt: Long? = null,
    val isLate: Boolean = false,
    val lateMinutes: Int = 0,
    val status: String = "HADIR", // HADIR, TERLAMBAT, IZIN, ALPHA, PULANG_AWAL, PERLU_VERIFIKASI
    val sumber: String = "MANUAL", // AUTO, MANUAL
    val checkOutSource: String? = null, // AUTO, MANUAL
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "employee_requests",
    indices = [
        Index(value = ["requestCode"], unique = true),
        Index(value = ["technicianId"]),
        Index(value = ["status"])
    ]
)
data class EmployeeRequest(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val requestCode: String,
    val technicianId: Int,
    val technicianName: String,
    val userEmail: String = "",
    val type: String, // IZIN, KASBON, KOREKSI_ABSEN, KOREKSI_POIN
    val status: String = "PENDING", // PENDING, APPROVED, REJECTED, PAID_OFF
    val startDateKey: String = "",
    val endDateKey: String = "",
    val isPaidLeave: Boolean = false,
    val requestedAmount: Double = 0.0,
    val approvedWeeklyDeduction: Double = 0.0,
    val remainingAmount: Double = 0.0,
    val reason: String = "",
    val adminNote: String = "",
    val reviewedBy: String? = null,
    val reviewedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val subType: String = "", // "Izin", "Sakit"
    val targetDateKey: String = "",
    val proposedCheckInAt: Long? = null,
    val proposedCheckOutAt: Long? = null,
    val proposedAttendanceStatus: String = "",
    val targetRepairId: Int? = null,
    val proposedPoints: Int? = null,
    val proposedWeekCode: String = ""
)

@Entity(
    tableName = "employee_announcements",
    indices = [
        Index(value = ["announcementCode"], unique = true),
        Index(value = ["createdAt"])
    ]
)
data class EmployeeAnnouncement(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val announcementCode: String,
    val title: String,
    val message: String,
    val isPinned: Boolean = false,
    val createdBy: String = "Admin",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "weekly_payrolls",
    indices = [
        Index(value = ["payrollCode"], unique = true),
        Index(value = ["weekCode"]),
        Index(value = ["technicianId"])
    ]
)
data class WeeklyPayrollRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val payrollCode: String,
    val weekCode: String,
    val weekStartMillis: Long,
    val weekEndMillis: Long,
    val technicianId: Int,
    val technicianName: String,
    val userEmail: String = "",
    val snapshotDailyRate: Double,
    val snapshotPointValue: Double,
    val snapshotTargetPoints: Int,
    val snapshotTargetBonus: Double,
    val presentDays: Int,
    val lateDays: Int,
    val paidLeaveDays: Int,
    val unpaidLeaveDays: Int,
    val absentDays: Int,
    val totalPoints: Int,
    val completedServicesCount: Int,
    val baseSalary: Double,
    val pointBonus: Double,
    val targetBonus: Double,
    val kasbonDeduction: Double,
    val totalPay: Double,
    val status: String = "TERTUTUP", // TERTUTUP, DIBAYAR
    val kasbonDeductionsJson: String = "[]",
    val notes: String = "",
    val closedBy: String = "",
    val closedAt: Long = 0L,
    val paidBy: String? = null,
    val paidAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "point_adjustments",
    indices = [
        Index(value = ["repairId"]),
        Index(value = ["technicianId"]),
        Index(value = ["createdAt"])
    ]
)
data class PointAdjustment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val repairId: Int,
    val technicianId: Int,
    val deltaPoints: Int,
    val reason: String,
    val createdBy: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class IjinStatus { DIAJUKAN, DISETUJUI, DITOLAK }

@Entity(
    tableName = "ijin",
    indices = [
        Index(value = ["teknisiId"]),
        Index(value = ["tanggal"]),
        Index(value = ["status"])
    ]
)
data class Ijin(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val teknisiId: Int,
    val tanggal: Long,
    val alasan: String = "",
    val status: IjinStatus = IjinStatus.DIAJUKAN,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bon",
    indices = [
        Index(value = ["teknisiId"]),
        Index(value = ["tanggal"])
    ]
)
data class Bon(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val teknisiId: Int,
    val tanggal: Long,
    val nominal: Double,
    val keterangan: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bon_potongan",
    foreignKeys = [
        ForeignKey(
            entity = Bon::class,
            parentColumns = ["id"],
            childColumns = ["bonId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bonId"]),
        Index(value = ["tanggal"])
    ]
)
data class BonPotongan(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val bonId: Int,
    val tanggal: Long,
    val nominal: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "snapshot_periode",
    indices = [
        Index(value = ["periode", "teknisiId"], unique = true),
        Index(value = ["periode"]),
        Index(value = ["teknisiId"])
    ]
)
data class SnapshotPeriode(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val periode: String,
    val teknisiId: Int,
    val tarifHarian: Double,
    val nilaiPoin: Double,
    val targetPoin: Int,
    val nominalBonus: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "snapshot_periode_revisions",
    indices = [
        Index(value = ["snapshotId"]),
        Index(value = ["periode", "teknisiId"]),
        Index(value = ["waktu"])
    ]
)
data class SnapshotPeriodeRevision(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val snapshotId: Int,
    val periode: String,
    val teknisiId: Int,
    val oldTarifHarian: Double? = null,
    val oldNilaiPoin: Double? = null,
    val oldTargetPoin: Int? = null,
    val oldNominalBonus: Double? = null,
    val newTarifHarian: Double,
    val newNilaiPoin: Double,
    val newTargetPoin: Int,
    val newNominalBonus: Double,
    val waktu: Long = System.currentTimeMillis(),
    val diubahOleh: String = "Admin"
)

enum class JenisLokasiCek {
    MASUK,
    ISTIRAHAT_MULAI,
    ISTIRAHAT_SELESAI,
    PULANG
}

@Entity(
    tableName = "lokasi_cek",
    indices = [
        Index(value = ["teknisiId"]),
        Index(value = ["waktu"]),
        Index(value = ["jenis"])
    ]
)
data class LokasiCek(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val teknisiId: Int,
    val waktu: Long,
    val jenis: JenisLokasiCek,
    val dalamRadius: Boolean,
    val jarak: Double,
    val mockLocation: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "point_catalog",
    indices = [
        Index(value = ["jenisServis"], unique = true),
        Index(value = ["aktif"])
    ]
)
data class PointCatalog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val jenisServis: String,
    val poin: Int = 0,
    val kataKunci: String = "",
    val aktif: Boolean = true,
    val updatedBy: String = "Admin",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "point_suggestions",
    indices = [
        Index(value = ["repairId"], unique = true),
        Index(value = ["status"]),
        Index(value = ["kepercayaan"])
    ]
)
data class PointSuggestion(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val repairId: Int,
    val kandidatJson: String = "[]",
    val kepercayaan: String = "TIDAK_ADA", // TINGGI, SEDANG, TIDAK_ADA
    val status: String = "MENUNGGU",       // MENUNGGU, DISETUJUI, DITOLAK
    val diputuskanOleh: String? = null,
    val diputuskanAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)



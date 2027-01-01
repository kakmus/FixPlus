package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.data.telegram.TelegramBotEngine
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.PayrollMode
import com.example.domain.WorkWeekBounds
import com.example.domain.model.RepairStatus
import com.example.domain.CheckoutUseCase
import com.example.data.backup.GitHubBackupConfig
import com.example.data.backup.GitHubBackupManager
import com.example.data.backup.GitHubBackupResult
import com.example.data.backup.GitHubRepoInfo
import com.example.data.tracking.OnlineTrackingConfig
import com.example.data.tracking.OnlineTrackingManager
import com.example.data.tracking.ReportPublisher
import com.example.data.tracking.ResolvedTrackingLink
import com.example.data.tracking.TrackingMode
import com.example.util.AppNotificationHelper
import com.example.util.BackgroundServicePreferences
import com.example.util.BarcodeGenerator
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.room.InvalidationTracker
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

enum class AutoBackupPhase {
    DISABLED,
    NOT_CONFIGURED,
    IDLE,
    WAITING,
    BACKING_UP,
    SUCCESS,
    ERROR
}

data class AutoBackupUiState(
    val phase: AutoBackupPhase = AutoBackupPhase.DISABLED,
    val remainingSeconds: Int = 0,
    val changedTables: Set<String> = emptySet(),
    val lastBackupAt: Long = 0L,
    val lastBackupSummary: String? = null,
    val nextBackupAt: Long = 0L,
    val lastError: String? = null
)

fun cleanPartName(name: String) = name.removeSuffix(" (Toko Lain)").trim()

class AppViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AppRepository = RoomAppRepository(AppDatabase.getDatabase(application).appDao()),
    private val checkoutUseCase: CheckoutUseCase = CheckoutUseCase(AppDatabase.getDatabase(application).appDao())
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("shop_settings", Context.MODE_PRIVATE)

    // === Dark Theme & Shop Profile state ===
    val isDarkMode = MutableStateFlow(prefs.getBoolean("is_dark_mode", false))
    val isEditTransactionDateEnabled = MutableStateFlow(prefs.getBoolean("is_edit_transaction_date_enabled", false))
    val shopName = MutableStateFlow(prefs.getString("shop_name", "FixPlus POS & Service") ?: "FixPlus POS & Service")
    val shopAddress = MutableStateFlow(prefs.getString("shop_address", "Jl. Teknobi No. 99, Jakarta") ?: "Jl. Teknobi No. 99, Jakarta")
    val shopPhone = MutableStateFlow(prefs.getString("shop_phone", "081234567890") ?: "081234567890")
    val shopFooter = MutableStateFlow(prefs.getString("shop_footer", "Terima kasih atas kunjungan Anda!") ?: "Terima kasih atas kunjungan Anda!")

    // === Online Customer Tracking Manager & State ===
    val onlineTrackingManager = OnlineTrackingManager(application)
    private val _onlineTrackingConfig = MutableStateFlow(onlineTrackingManager.loadConfig())
    val onlineTrackingConfig: StateFlow<OnlineTrackingConfig> = _onlineTrackingConfig.asStateFlow()

    data class TrackingSyncUiState(
        val isSyncing: Boolean = false,
        val lastError: String? = null
    )
    private val _trackingSyncUiState = MutableStateFlow(TrackingSyncUiState())
    val trackingSyncUiState: StateFlow<TrackingSyncUiState> = _trackingSyncUiState.asStateFlow()
    private var trackingAutoSyncJob: Job? = null

    // === Encrypted Web Report Publisher (Manual Admin-Only) ===
    val reportPublisher = ReportPublisher(application, onlineTrackingManager)
    data class ReportPublishUiState(
        val isPublishing: Boolean = false,
        val lastPublishedAt: Long = 0L,
        val lastSummary: String? = null,
        val lastError: String? = null,
        val reportUrl: String? = null
    )
    private val _reportPublishUiState = MutableStateFlow(
        reportPublisher.loadLastStatus().let { status ->
            ReportPublishUiState(
                isPublishing = false,
                lastPublishedAt = status.lastPublishedAt,
                lastSummary = status.lastSummary,
                lastError = null,
                reportUrl = status.lastReportUrl ?: reportPublisher.buildReportUrl()
            )
        }
    )
    val reportPublishUiState: StateFlow<ReportPublishUiState> = _reportPublishUiState.asStateFlow()

    // === Firebase Multi-Device Cloud Realtime Sync ===
    val firestoreSyncManager = com.example.data.sync.FirestoreSyncManager.getInstance(application)
    val cloudSyncUiState: StateFlow<com.example.data.sync.CloudSyncUiState> = firestoreSyncManager.syncUiState

    fun triggerManualCloudSync() {
        viewModelScope.launch {
            firestoreSyncManager.syncAllNow()
        }
    }

    // === GitHub Auto Backup Manager & State (2-Minute Debounce) ===
    val gitHubBackupManager = GitHubBackupManager(application)
    private val _gitHubBackupConfig = MutableStateFlow(gitHubBackupManager.loadConfig())
    val gitHubBackupConfig: StateFlow<GitHubBackupConfig> = _gitHubBackupConfig.asStateFlow()

    private val _autoBackupUiState = MutableStateFlow(
        initialAutoBackupState(_gitHubBackupConfig.value)
    )
    val autoBackupUiState: StateFlow<AutoBackupUiState> = _autoBackupUiState.asStateFlow()

    private var autoBackupDebounceJob: Job? = null
    private var activeBackupJob: Job? = null
    private var dbInvalidationObserver: InvalidationTracker.Observer? = null
    private val pendingChangedTables = linkedSetOf<String>()

    companion object {
        const val OWNER_EMAIL = com.example.data.sync.FirestoreSyncManager.OWNER_EMAIL
        const val IDLE_LOCK_TIMEOUT_MS = 5L * 60L * 1000L // 5 menit idle
        private const val KEY_LAST_INTERACTION_AT = "last_interaction_at"
        fun isOwnerEmail(email: String?): Boolean =
            com.example.data.sync.FirestoreSyncManager.isOwnerEmail(email)
        const val AUTO_BACKUP_WAIT_SECONDS = 120 // Waktu tunggu 2 menit
        private val TRACKED_TABLES = arrayOf(
            "customers",
            "technicians",
            "spare_parts",
            "repair_records",
            "transactions",
            "users",
            "service_products",
            "pre_orders",
            "requested_items",
            "audit_logs",
            "note_reminders",
            "cash_drawer_sessions",
            "cash_drawer_movements",
            "payroll_configs",
            "employee_attendances",
            "employee_requests",
            "employee_announcements",
            "weekly_payrolls",
            "point_adjustments",
            "point_catalog",
            "point_suggestions"
        )
    }

    init {
        viewModelScope.launch {
            // Instalasi baru selalu dimulai dengan data kosong (hanya akun login default)
            // agar tidak ada data contoh yang ikut terunggah ke database cloud.
            prefs.edit().putBoolean("has_seeded_sample_data", true).apply()
            
            // Pastikan akun Owner utama selalu terdaftar & memiliki akses Admin penuh
            repository.allUsers.first().let { list ->
                val existingOwner = list.firstOrNull { isOwnerEmail(it.username) }
                if (existingOwner == null) {
                    repository.insertUser(
                        User(
                            name = "Owner",
                            username = OWNER_EMAIL,
                            role = "Admin",
                            pin = "",
                            salt = "",
                            mustChangePin = false,
                            permissionDashboard = true,
                            permissionCashier = true,
                            permissionServices = true,
                            permissionInventory = true,
                            permissionCustomers = true,
                            permissionUsers = true,
                            permissionSettings = true,
                            isActive = true
                        )
                    )
                } else if (
                    existingOwner.username != OWNER_EMAIL ||
                    existingOwner.role != "Admin" ||
                    !existingOwner.isActive ||
                    !existingOwner.permissionDashboard ||
                    !existingOwner.permissionCashier ||
                    !existingOwner.permissionServices ||
                    !existingOwner.permissionInventory ||
                    !existingOwner.permissionCustomers ||
                    !existingOwner.permissionUsers ||
                    !existingOwner.permissionSettings
                ) {
                    repository.insertUser(
                        existingOwner.copy(
                            username = OWNER_EMAIL,
                            role = "Admin",
                            permissionDashboard = true,
                            permissionCashier = true,
                            permissionServices = true,
                            permissionInventory = true,
                            permissionCustomers = true,
                            permissionUsers = true,
                            permissionSettings = true,
                            isActive = true
                        )
                    )
                }
            }

            // Pastikan semua user aktif (Admin/Kasir/Teknisi) punya baris teknisi/karyawan tanpa duplikat
            val startupUsers = repository.allUsers.first()
            val startupTechs = repository.allTechnicians.first()
            if (startupUsers.any { u ->
                    u.isActive && isPayrollEligibleRole(u.role) && findTechnicianForUser(u, startupTechs) == null
                }
            ) {
                ensureTechniciansForAllUsers()
            }

            // Pulihkan sesi login Google (Gmail) yang sudah aktif agar tidak minta login ulang saat membuka aplikasi dari ikon menu HP
            val savedFirebaseUser = try {
                Firebase.auth.currentUser
            } catch (_: Exception) {
                null
            }
            if (savedFirebaseUser != null) {
                val savedEmail = savedFirebaseUser.email?.trim()?.lowercase(Locale.ROOT)
                val cachedLocalUser = if (!savedEmail.isNullOrBlank()) {
                    repository.allUsers.first().firstOrNull {
                        it.username.trim().equals(savedEmail, ignoreCase = true)
                    }
                } else null
                if (cachedLocalUser != null && (cachedLocalUser.isActive || isOwnerEmail(savedEmail))) {
                    currentUser.value = cachedLocalUser
                    val hasV6Pin = com.example.util.PinHasher.hasSixDigitPin(cachedLocalUser.pin, cachedLocalUser.salt)
                    val savedLastActive = prefs.getLong(KEY_LAST_INTERACTION_AT, 0L)
                    val isIdleExpired = savedLastActive > 0L && (System.currentTimeMillis() - savedLastActive) >= IDLE_LOCK_TIMEOUT_MS
                    when {
                        !hasV6Pin -> {
                            pinLockReason.value = PinLockReason.SETUP_REQUIRED
                            isSessionLocked.value = true
                        }
                        isIdleExpired -> {
                            pinLockReason.value = PinLockReason.IDLE_TIMEOUT
                            isSessionLocked.value = true
                        }
                        else -> {
                            isSessionLocked.value = false
                            userInteracted(forcePersist = true)
                        }
                    }
                    isRestoringSession.value = false
                    viewModelScope.launch {
                        signInWithGoogleUser(savedFirebaseUser, recordAuditLog = false)
                    }
                } else {
                    try {
                        signInWithGoogleUser(savedFirebaseUser, recordAuditLog = false)
                    } finally {
                        isRestoringSession.value = false
                    }
                }
            } else {
                currentUser.value = null
                isSessionLocked.value = false
                isRestoringSession.value = false
                prefs.edit().putInt("last_logged_in_user_id", -1).apply()
            }

            // Pantau perubahan status aktif/nonaktif pengguna secara real-time
            viewModelScope.launch {
                repository.allUsers.collect { latestUsers ->
                    val active = currentUser.value ?: return@collect
                    val updated = latestUsers.find {
                        it.id == active.id ||
                            (active.username.isNotBlank() && it.username.trim().equals(active.username.trim(), ignoreCase = true))
                    }
                    if (updated == null || (!updated.isActive && !isOwnerEmail(updated.username))) {
                        val reason = if (updated == null) {
                            "Akun Anda telah dihapus dari sistem."
                        } else {
                            "Akun \"${updated.name}\" telah dinonaktifkan oleh Admin dan tidak dapat mengakses aplikasi."
                        }
                        logout(reason)
                    } else if (updated != active) {
                        currentUser.value = updated
                    }
                }
            }

            // Pasang observer perubahan Room setelah inisialisasi awal selesai (untuk auto-sync tracking online)
            attachDatabaseAutoBackupObserver()

            // Jadwalkan backup harian GitHub dan jalankan catch-up jika jadwal hari ini sudah terlewat
            com.example.util.DailyGitHubBackupScheduler.scheduleOrCancel(getApplication())
            viewModelScope.launch {
                val config = gitHubBackupManager.loadConfig()
                if (config.isDailyBackupDueNow()) {
                    executeGitHubBackup(
                        reason = "Backup Harian Terjadwal (${config.formattedScheduleTime()})",
                        isAuto = true,
                        markScheduledDay = true
                    )
                } else {
                    refreshGitHubBackupStatus()
                }
            }
        }
    }

    // === Observables ===
    val users: StateFlow<List<User>> = repository.allUsers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentUser = MutableStateFlow<User?>(null)
    val isRestoringSession = MutableStateFlow(
        try {
            Firebase.auth.currentUser != null
        } catch (_: Exception) {
            false
        }
    )
    val isSessionLocked = MutableStateFlow(false)
    val pinLockReason = MutableStateFlow(PinLockReason.POST_LOGIN)
    val authBlockedMessage = MutableStateFlow<String?>(null)
    val showAddRepairFormTrigger = MutableStateFlow(false)

    fun clearAuthBlockedMessage() {
        authBlockedMessage.value = null
    }

    val customers: StateFlow<List<Customer>> = repository.allCustomers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val technicians: StateFlow<List<Technician>> = repository.allTechnicians
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val spareParts: StateFlow<List<SparePart>> = repository.allSpareParts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowStockParts: StateFlow<List<SparePart>> = repository.lowStockSpareParts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val repairs: StateFlow<List<RepairRecord>> = repository.allRepairs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<Transaction>> = repository.allTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = repository.allAuditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalRevenue: StateFlow<Double> = repository.totalRevenueFlow
        .map { it ?: 0.0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val preOrders: StateFlow<List<PreOrder>> = repository.allPreOrders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val requestedItems: StateFlow<List<RequestedItem>> = repository.allRequestedItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val noteReminders: StateFlow<List<NoteReminder>> = repository.allNoteReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashDrawerSessions: StateFlow<List<CashDrawerSession>> = repository.allCashDrawerSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashDrawerMovements: StateFlow<List<CashDrawerMovement>> = repository.allCashDrawerMovements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeCashDrawerSession: StateFlow<CashDrawerSession?> = cashDrawerSessions
        .map { list -> list.firstOrNull { it.status == "OPEN" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val payrollConfig: StateFlow<PayrollConfig> = repository.payrollConfig
        .map { it ?: PayrollConfig() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PayrollConfig())

    init {
        // Otomatis selaraskan alarm absensi lokasi dengan akun teknisi yang sedang login
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                currentUser,
                technicians,
                payrollConfig
            ) { user, techs, _ ->
                if (user == null || user.role.equals("Admin", ignoreCase = true)) {
                    null
                } else {
                    findTechnicianForUser(user, techs)?.id
                }
            }.collect { techId ->
                com.example.util.AutoAttendancePreferences.setActiveTechnicianId(getApplication<Application>(), techId)
                com.example.util.AutoAttendanceScheduler.rescheduleForActiveTechnician(getApplication<Application>())
            }
        }
    }

    val employeeAttendances: StateFlow<List<EmployeeAttendance>> = repository.allEmployeeAttendances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val employeeRequests: StateFlow<List<EmployeeRequest>> = repository.allEmployeeRequests
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val employeeAnnouncements: StateFlow<List<EmployeeAnnouncement>> = repository.allEmployeeAnnouncements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weeklyPayrolls: StateFlow<List<WeeklyPayrollRecord>> = repository.allWeeklyPayrolls
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pointAdjustments: StateFlow<List<PointAdjustment>> = repository.allPointAdjustments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pointCatalogs: StateFlow<List<PointCatalog>> = repository.allPointCatalogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pointSuggestions: StateFlow<List<PointSuggestion>> = repository.allPointSuggestions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // === CRUD Operations ===

    fun savePreOrder(
        id: Int, 
        customerName: String, 
        customerPhone: String, 
        dp: Double, 
        itemName: String, 
        qty: Int, 
        status: String, 
        notes: String,
        customerId: Int? = null,
        repairRecordId: Int? = null
    ) {
        viewModelScope.launch {
            val existing = if (id != 0) repository.allPreOrders.first().find { it.id == id } else null
            val order = PreOrder(
                id = if (id == 0) 0 else id,
                customerId = customerId,
                repairRecordId = repairRecordId,
                customerName = customerName,
                customerPhone = customerPhone,
                dp = dp,
                itemName = itemName,
                qty = qty,
                status = status,
                notes = notes,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val newId = repository.insertPreOrder(order)
            val savedOrder = order.copy(id = if (order.id > 0) order.id else newId.toInt())
            firestoreSyncManager.pushPreOrder(savedOrder)
        }
    }

    fun deletePreOrder(order: PreOrder) {
        viewModelScope.launch {
            repository.deletePreOrder(order)
            firestoreSyncManager.deletePreOrderFromCloud(order)
        }
    }

    fun saveRequestedItem(
        id: Int, 
        itemName: String, 
        brandOrSpec: String, 
        qty: Int, 
        customerName: String, 
        customerPhone: String, 
        status: String, 
        notes: String,
        customerId: Int? = null,
        repairRecordId: Int? = null
    ) {
        viewModelScope.launch {
            val existing = if (id != 0) repository.allRequestedItems.first().find { it.id == id } else null
            val item = RequestedItem(
                id = if (id == 0) 0 else id,
                customerId = customerId,
                repairRecordId = repairRecordId,
                itemName = itemName,
                brandOrSpec = brandOrSpec,
                qty = qty,
                customerName = customerName,
                customerPhone = customerPhone,
                status = status,
                notes = notes,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val newId = repository.insertRequestedItem(item)
            val savedItem = item.copy(id = if (item.id > 0) item.id else newId.toInt())
            firestoreSyncManager.pushRequestedItem(savedItem)
        }
    }

    fun deleteRequestedItem(item: RequestedItem) {
        viewModelScope.launch {
            repository.deleteRequestedItem(item)
            firestoreSyncManager.deleteRequestedItemFromCloud(item)
        }
    }

    fun saveCustomer(id: Int, name: String, phone: String, email: String, address: String, loyaltyPoints: Int) {
        viewModelScope.launch {
            val existing = if (id != 0) repository.getCustomerById(id) else null
            val customer = Customer(
                id = if (id == 0) 0 else id,
                name = name,
                phone = phone,
                email = email,
                address = address,
                loyaltyPoints = loyaltyPoints,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val newId = repository.insertCustomer(customer)
            val savedCustomer = customer.copy(id = if (customer.id > 0) customer.id else newId.toInt())
            if (existing != null) {
                val oldDocId = firestoreSyncManager.custDocId(existing)
                val newDocId = firestoreSyncManager.custDocId(savedCustomer)
                if (oldDocId != newDocId) {
                    firestoreSyncManager.deleteFromCloud("customers", oldDocId)
                }
            }
            firestoreSyncManager.pushCustomer(savedCustomer)
        }
    }

    suspend fun insertCustomerAndGetId(name: String, phone: String): Int {
        val customer = Customer(
            name = name,
            phone = phone
        )
        val newId = repository.insertCustomer(customer).toInt()
        val savedCustomer = customer.copy(id = newId)
        firestoreSyncManager.pushCustomer(savedCustomer)
        return newId
    }

    fun deleteCustomer(customer: Customer) {
        viewModelScope.launch {
            repository.deleteCustomer(customer)
            firestoreSyncManager.deleteCustomerFromCloud(customer)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_PELANGGAN",
                    details = "Menghapus pelanggan: ${customer.name} (Phone: ${customer.phone})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
        }
    }

    fun saveTechnician(
        id: Int,
        name: String,
        phone: String,
        isAvailable: Boolean,
        userEmail: String? = null,
        dailyRate: Double? = null,
        jamMasuk: String? = null,
        jamIstirahatMulai: String? = null,
        jamIstirahatSelesai: String? = null,
        jamPulang: String? = null,
        updateScheduleFields: Boolean = false
    ) {
        viewModelScope.launch {
            val existing = if (id != 0) repository.getTechnicianById(id) else null
            val resolvedEmail = (userEmail ?: existing?.userEmail ?: "").trim().lowercase(Locale.ROOT)
            val resolvedRate = (dailyRate ?: existing?.dailyRate ?: 0.0).coerceAtLeast(0.0)
            val tech = Technician(
                id = if (id == 0) 0 else id,
                name = name.trim(),
                phone = phone.trim(),
                isAvailable = isAvailable,
                userEmail = resolvedEmail,
                dailyRate = resolvedRate,
                jamMasuk = if (updateScheduleFields) jamMasuk?.trim()?.takeIf { it.isNotBlank() } else existing?.jamMasuk,
                jamIstirahatMulai = if (updateScheduleFields) jamIstirahatMulai?.trim()?.takeIf { it.isNotBlank() } else existing?.jamIstirahatMulai,
                jamIstirahatSelesai = if (updateScheduleFields) jamIstirahatSelesai?.trim()?.takeIf { it.isNotBlank() } else existing?.jamIstirahatSelesai,
                jamPulang = if (updateScheduleFields) jamPulang?.trim()?.takeIf { it.isNotBlank() } else existing?.jamPulang,
                updatedAt = System.currentTimeMillis()
            )
            val newId = repository.insertTechnician(tech)
            val savedTech = tech.copy(id = if (tech.id > 0) tech.id else newId.toInt())
            if (existing != null) {
                val oldDocId = firestoreSyncManager.techDocId(existing)
                val newDocId = firestoreSyncManager.techDocId(savedTech)
                if (oldDocId != newDocId) {
                    firestoreSyncManager.deleteFromCloud("technicians", oldDocId)
                }
            }
            firestoreSyncManager.pushTechnician(savedTech)
            com.example.util.AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(getApplication<Application>())
        }
    }

    fun deleteTechnician(tech: Technician) {
        viewModelScope.launch {
            repository.deleteTechnician(tech)
            firestoreSyncManager.deleteTechnicianFromCloud(tech)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_TEKNISI",
                    details = "Menghapus teknisi: ${tech.name} (Phone: ${tech.phone})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
        }
    }

    fun saveSparePart(id: Int, name: String, sku: String, stock: Int, minStock: Int, costPrice: Double, sellPrice: Double, location: String, isShoppingSelected: Boolean = false, shoppingIgnoredUntil: Long = 0L) {
        viewModelScope.launch {
            val existing = if (id != 0) {
                repository.getSparePartById(id)
            } else if (sku.isNotBlank()) {
                repository.allSpareParts.first().firstOrNull { it.sku.equals(sku, ignoreCase = true) }
            } else {
                null
            }
            val part = SparePart(
                id = existing?.id ?: 0,
                name = name,
                sku = sku,
                stock = stock,
                minStock = minStock,
                costPrice = costPrice,
                sellPrice = sellPrice,
                location = location,
                isShoppingSelected = existing?.isShoppingSelected ?: isShoppingSelected,
                shoppingIgnoredUntil = existing?.shoppingIgnoredUntil ?: shoppingIgnoredUntil
            )
            val newId = repository.insertSparePart(part)
            val savedPart = part.copy(id = if (part.id > 0) part.id else newId.toInt())
            if (existing != null) {
                val oldDocId = firestoreSyncManager.partDocId(existing)
                val newDocId = firestoreSyncManager.partDocId(savedPart)
                if (oldDocId != newDocId) {
                    firestoreSyncManager.deleteFromCloud("spare_parts", oldDocId)
                }
            }
            firestoreSyncManager.pushSparePart(savedPart)
        }
    }

    fun toggleShoppingSelection(part: SparePart) {
        viewModelScope.launch {
            val updated = part.copy(isShoppingSelected = !part.isShoppingSelected)
            repository.insertSparePart(updated)
            firestoreSyncManager.pushSparePart(updated)
        }
    }

    fun ignoreSparePartForDays(part: SparePart, days: Int) {
        viewModelScope.launch {
            val ignoredUntil = if (days > 0) {
                System.currentTimeMillis() + days * 24L * 60L * 60L * 1000L
            } else {
                0L
            }
            val updated = part.copy(
                shoppingIgnoredUntil = ignoredUntil,
                isShoppingSelected = if (ignoredUntil > 0) false else part.isShoppingSelected
            )
            repository.insertSparePart(updated)
            firestoreSyncManager.pushSparePart(updated)
        }
    }

    fun clearAllShoppingSelections() {
        viewModelScope.launch {
            val parts = repository.allSpareParts.first()
            parts.forEach { part ->
                if (part.isShoppingSelected) {
                    val updated = part.copy(isShoppingSelected = false)
                    repository.insertSparePart(updated)
                    firestoreSyncManager.pushSparePart(updated)
                }
            }
        }
    }

    fun deleteSparePart(part: SparePart) {
        viewModelScope.launch {
            repository.deleteSparePart(part)
            firestoreSyncManager.deleteSparePartFromCloud(part)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_SPAREPART",
                    details = "Menghapus sparepart: ${part.name} (SKU: ${part.sku}, Stok: ${part.stock})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
        }
    }

    private fun isCurrentUserAdmin(): Boolean {
        val activeUser = currentUser.value ?: return false
        return activeUser.role.equals("Admin", ignoreCase = true) || activeUser.permissionUsers
    }

    private suspend fun recordCompletedRepairPointDeltaIfNeeded(
        isAdmin: Boolean,
        previousRepair: RepairRecord?,
        savedRepair: RepairRecord
    ) {
        if (!isAdmin || previousRepair == null) return
        if (!EmployeePayrollCalculator.isCompletedStatus(previousRepair.status)) return
        if (!EmployeePayrollCalculator.isCompletedStatus(savedRepair.status)) return
        if (savedRepair.isWarrantyClaim) return
        if (savedRepair.pointsReward == previousRepair.pointsReward) return

        val allAdjustments = repository.allPointAdjustments.first()
        val baseAfterTransition = (savedRepair.awardedPoints ?: 0).coerceAtLeast(0)
        val existingAdjSum = allAdjustments.filter { it.repairId == savedRepair.id }.sumOf { it.deltaPoints }
        val effectiveAfterTransition = (baseAfterTransition + existingAdjSum).coerceAtLeast(0)
        val targetPoints = (savedRepair.pointsReward ?: 0).coerceAtLeast(0)
        val delta = targetPoints - effectiveAfterTransition
        if (delta == 0) return

        val allTechs = repository.allTechnicians.first()
        val tech = savedRepair.technicianId?.takeIf { it > 0 }?.let { tId ->
            allTechs.firstOrNull { it.id == tId }
        } ?: savedRepair.technicianName?.trim()?.takeIf { it.isNotBlank() }?.let { name ->
            allTechs.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        }
        val resolvedTechId = tech?.id ?: savedRepair.technicianId?.takeIf { it > 0 } ?: 0
        if (resolvedTechId <= 0) return

        var ts = System.currentTimeMillis()
        while (repository.getPointAdjustmentByCreatedAtAndRepair(ts, savedRepair.id) != null) {
            ts += 1L
        }
        val activeUser = currentUser.value
        val actor = activeUser?.name?.ifBlank { "Admin" } ?: "Admin"
        val adjReason = if ((previousRepair.pointsReward ?: 0) <= 0) {
            "Penetapan poin servis oleh Admin"
        } else {
            "Perubahan poin servis oleh Admin"
        }
        val adj = PointAdjustment(
            id = 0,
            repairId = savedRepair.id,
            technicianId = resolvedTechId,
            deltaPoints = delta,
            reason = adjReason,
            createdBy = actor,
            createdAt = ts,
            updatedAt = ts
        )
        val adjId = repository.insertPointAdjustment(adj).toInt()
        val savedAdj = adj.copy(id = if (adjId > 0) adjId else adj.id)
        firestoreSyncManager.pushPointAdjustment(savedAdj, savedRepair, tech)
        val deltaText = if (delta > 0) "+$delta" else "$delta"
        repository.insertAuditLog(
            AuditLog(
                action = "PENYESUAIAN_POIN",
                details = "Servis #${savedRepair.id} (${savedRepair.serviceId} • ${savedRepair.deviceModel}): $deltaText poin ($adjReason)",
                performedBy = actor
            )
        )
    }

    suspend fun savePointCatalogItem(
        id: Int = 0,
        jenisServis: String,
        poin: Int,
        kataKunci: String,
        aktif: Boolean = true
    ): Result<PointCatalog> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat mengelola Katalog Poin."))
        }
        val cleanJenis = jenisServis.trim()
        if (cleanJenis.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nama jenis servis wajib diisi."))
        }
        if (poin < 0) {
            return Result.failure(IllegalArgumentException("Poin tidak boleh bernilai negatif."))
        }
        val existingByName = repository.getPointCatalogByJenis(cleanJenis)
        if (existingByName != null && existingByName.id != id) {
            return Result.failure(IllegalArgumentException("Jenis servis \"$cleanJenis\" sudah ada di katalog."))
        }
        val existingById = if (id > 0) repository.getPointCatalogById(id) else null
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val now = System.currentTimeMillis()
        val item = PointCatalog(
            id = existingById?.id ?: 0,
            jenisServis = cleanJenis,
            poin = poin.coerceAtLeast(0),
            kataKunci = kataKunci.split(",").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", "),
            aktif = aktif,
            updatedBy = actor,
            updatedAt = now
        )
        val rowId = repository.insertPointCatalog(item).toInt()
        val saved = item.copy(id = if (item.id > 0) item.id else rowId)
        firestoreSyncManager.pushPointCatalog(saved)
        val action = if (existingById == null) "TAMBAH_KATALOG_POIN" else "UBAH_KATALOG_POIN"
        val statusText = if (saved.aktif) "Aktif" else "Nonaktif"
        repository.insertAuditLog(
            AuditLog(
                action = action,
                details = "Katalog poin \"${saved.jenisServis}\": ${saved.poin} pt ($statusText)",
                performedBy = actor
            )
        )
        return Result.success(saved)
    }

    suspend fun togglePointCatalogActive(item: PointCatalog, aktif: Boolean): Result<PointCatalog> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat mengubah status katalog."))
        }
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val updated = item.copy(
            aktif = aktif,
            updatedBy = actor,
            updatedAt = System.currentTimeMillis()
        )
        repository.updatePointCatalog(updated)
        firestoreSyncManager.pushPointCatalog(updated)
        repository.insertAuditLog(
            AuditLog(
                action = if (aktif) "AKTIFKAN_KATALOG_POIN" else "NONAKTIFKAN_KATALOG_POIN",
                details = "${if (aktif) "Mengaktifkan" else "Menonaktifkan"} katalog poin \"${updated.jenisServis}\"",
                performedBy = actor
            )
        )
        return Result.success(updated)
    }

    suspend fun loadInitialPointCatalog(): Result<com.example.domain.PointCatalogSeedResult> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat memuat daftar awal Katalog Poin."))
        }
        val existingList = repository.getAllPointCatalogsList()
        val preview = com.example.domain.PointCatalogSeed.preview(existingList)
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val now = System.currentTimeMillis()
        var addedCount = 0

        for (seedItem in preview.toAdd) {
            // Cek ulang langsung ke DB supaya tidak pernah menimpa entri yang baru dibuat
            if (repository.getPointCatalogByJenis(seedItem.jenisServis) != null) continue
            val entity = PointCatalog(
                id = 0,
                jenisServis = seedItem.jenisServis.trim(),
                poin = seedItem.poin.coerceAtLeast(0),
                kataKunci = seedItem.kataKunci
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(", "),
                aktif = true,
                updatedBy = actor,
                updatedAt = now
            )
            val rowId = repository.insertPointCatalog(entity).toInt()
            if (rowId > 0) {
                val saved = entity.copy(id = rowId)
                firestoreSyncManager.pushPointCatalog(saved)
                addedCount++
            }
        }

        val skippedCount = com.example.domain.PointCatalogSeed.items.size - addedCount
        if (addedCount > 0) {
            repository.insertAuditLog(
                AuditLog(
                    action = "MUAT_DAFTAR_AWAL_KATALOG_POIN",
                    details = "Memuat daftar awal Katalog Poin: $addedCount ditambah, $skippedCount dilewati",
                    performedBy = actor
                )
            )
        }
        return Result.success(
            com.example.domain.PointCatalogSeedResult(
                addedCount = addedCount,
                skippedCount = skippedCount
            )
        )
    }

    suspend fun addCatalogItemAndOptionallyApply(
        jenisServis: String,
        poin: Int,
        kataKunci: String,
        applyToExisting: Boolean
    ): Result<Pair<PointCatalog, Int>> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat menambahkan Katalog Poin."))
        }
        val cleanJenis = jenisServis.trim()
        val existingCatalog = repository.getPointCatalogByJenis(cleanJenis)
        val saveResult = savePointCatalogItem(
            id = existingCatalog?.id ?: 0,
            jenisServis = cleanJenis,
            poin = poin,
            kataKunci = kataKunci,
            aktif = true
        )
        val savedCatalog = saveResult.getOrElse { return Result.failure(it) }

        if (!applyToExisting || savedCatalog.poin <= 0) {
            return Result.success(savedCatalog to 0)
        }

        val allRepairs = repository.allRepairs.first()
        val allAdjustments = repository.allPointAdjustments.first()
        val allTechs = repository.allTechnicians.first()
        val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
        val matchingRepairs = EmployeePayrollCalculator.findMatchingUnassignedCompletedRepairs(
            jenisServis = savedCatalog.jenisServis,
            repairs = allRepairs,
            adjustments = allAdjustments,
            config = cfg
        )
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val reason = "Katalog poin: ${savedCatalog.jenisServis}"
        var appliedCount = 0

        for (repair in matchingRepairs) {
            val tech = repair.technicianId?.takeIf { it > 0 }?.let { tId ->
                allTechs.firstOrNull { it.id == tId }
            } ?: repair.technicianName?.trim()?.takeIf { it.isNotBlank() }?.let { name ->
                allTechs.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
            }
            val resolvedTechId = tech?.id ?: repair.technicianId?.takeIf { it > 0 } ?: 0
            if (resolvedTechId <= 0) continue

            var ts = System.currentTimeMillis()
            while (repository.getPointAdjustmentByCreatedAtAndRepair(ts, repair.id) != null) {
                ts += 1L
            }
            val adj = PointAdjustment(
                id = 0,
                repairId = repair.id,
                technicianId = resolvedTechId,
                deltaPoints = savedCatalog.poin,
                reason = reason,
                createdBy = actor,
                createdAt = ts,
                updatedAt = ts
            )
            val adjId = repository.insertPointAdjustment(adj).toInt()
            val savedAdj = adj.copy(id = if (adjId > 0) adjId else adj.id)
            firestoreSyncManager.pushPointAdjustment(savedAdj, repair, tech)
            appliedCount++
        }

        if (appliedCount > 0) {
            repository.insertAuditLog(
                AuditLog(
                    action = "PENYESUAIAN_POIN",
                    details = "Terapkan katalog \"${savedCatalog.jenisServis}\" (+${savedCatalog.poin} pt) ke $appliedCount servis selesai yang belum bernilai",
                    performedBy = actor
                )
            )
        }
        return Result.success(savedCatalog to appliedCount)
    }

    private suspend fun maybeCreatePointSuggestionForCompletedRepair(savedRepair: RepairRecord) {
        if (!EmployeePayrollCalculator.isCompletedStatus(savedRepair.status)) return
        if (savedRepair.isWarrantyClaim) return
        if ((savedRepair.pointsReward ?: 0) > 0) return
        if ((savedRepair.awardedPoints ?: 0) > 0) return
        if (savedRepair.id <= 0) return

        // Jangan buat ulang bila saran sudah pernah dibuat untuk servis ini
        if (repository.getPointSuggestionByRepairId(savedRepair.id) != null) return

        val allAdjustments = repository.allPointAdjustments.first()
        val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
        val effectivePts = EmployeePayrollCalculator.calculateEffectiveServicePoints(savedRepair, allAdjustments, cfg)
        if (effectivePts > 0) return

        val activeCatalogs = repository.getAllPointCatalogsList().filter { it.aktif }
        val detection = com.example.domain.ServiceTypeDetector.detect(savedRepair, activeCatalogs)
        val now = System.currentTimeMillis()
        val suggestion = PointSuggestion(
            id = 0,
            repairId = savedRepair.id,
            kandidatJson = com.example.domain.ServiceTypeDetector.encodeCandidates(detection.candidates),
            kepercayaan = detection.confidence,
            status = com.example.domain.ServiceTypeDetector.STATUS_PENDING,
            createdAt = now,
            updatedAt = now
        )
        val newId = repository.insertPointSuggestion(suggestion).toInt()
        if (newId <= 0) return
        val savedSuggestion = suggestion.copy(id = newId)
        firestoreSyncManager.pushPointSuggestion(savedSuggestion, savedRepair)
    }

    private suspend fun recordPointAdjustmentForSuggestion(
        repair: RepairRecord,
        deltaPoints: Int,
        reason: String,
        actor: String
    ): Boolean {
        if (deltaPoints <= 0) return false
        val allTechs = repository.allTechnicians.first()
        val tech = repair.technicianId?.takeIf { it > 0 }?.let { tId ->
            allTechs.firstOrNull { it.id == tId }
        } ?: repair.technicianName?.trim()?.takeIf { it.isNotBlank() }?.let { name ->
            allTechs.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        }
        val resolvedTechId = tech?.id ?: repair.technicianId?.takeIf { it > 0 } ?: 0
        if (resolvedTechId <= 0) return false

        var ts = System.currentTimeMillis()
        while (repository.getPointAdjustmentByCreatedAtAndRepair(ts, repair.id) != null) {
            ts += 1L
        }
        val adj = PointAdjustment(
            id = 0,
            repairId = repair.id,
            technicianId = resolvedTechId,
            deltaPoints = deltaPoints,
            reason = reason,
            createdBy = actor,
            createdAt = ts,
            updatedAt = ts
        )
        val adjId = repository.insertPointAdjustment(adj).toInt()
        val savedAdj = adj.copy(id = if (adjId > 0) adjId else adj.id)
        firestoreSyncManager.pushPointAdjustment(savedAdj, repair, tech)
        return true
    }

    suspend fun approvePointSuggestion(
        suggestionId: Int,
        selectedJenisLabels: List<String>,
        finalPoints: Int
    ): Result<PointSuggestion> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat menyetujui saran poin."))
        }
        if (finalPoints < 0) {
            return Result.failure(IllegalArgumentException("Poin tidak boleh negatif."))
        }
        val suggestion = repository.getPointSuggestionById(suggestionId)
            ?: return Result.failure(IllegalArgumentException("Saran poin tidak ditemukan."))
        if (suggestion.status != com.example.domain.ServiceTypeDetector.STATUS_PENDING) {
            return Result.failure(IllegalStateException("Saran poin ini sudah diputuskan."))
        }
        val repair = repository.getRepairById(suggestion.repairId)
            ?: return Result.failure(IllegalArgumentException("Data servis tidak ditemukan."))
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val now = System.currentTimeMillis()
        val jenisSummary = selectedJenisLabels.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
            .ifBlank { "Manual" }
        val reason = "Saran katalog: $jenisSummary"

        if (finalPoints > 0 && !repair.isWarrantyClaim) {
            recordPointAdjustmentForSuggestion(repair, finalPoints, reason, actor)
        }

        val updated = suggestion.copy(
            status = com.example.domain.ServiceTypeDetector.STATUS_APPROVED,
            diputuskanOleh = actor,
            diputuskanAt = now,
            updatedAt = now
        )
        repository.updatePointSuggestion(updated)
        firestoreSyncManager.pushPointSuggestion(updated, repair)
        repository.insertAuditLog(
            AuditLog(
                action = "SETUJUI_SARAN_POIN",
                details = "Servis ${repair.serviceId} (${repair.deviceModel}): +$finalPoints pt ($reason)",
                performedBy = actor
            )
        )
        return Result.success(updated)
    }

    suspend fun approveAllHighConfidenceSuggestions(): Result<Int> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat menyetujui saran poin."))
        }
        val allSuggestions = repository.getAllPointSuggestionsList()
        val highPending = allSuggestions.filter {
            it.status == com.example.domain.ServiceTypeDetector.STATUS_PENDING &&
                it.kepercayaan == com.example.domain.ServiceTypeDetector.CONFIDENCE_HIGH
        }
        var approvedCount = 0
        for (sug in highPending) {
            val top = com.example.domain.ServiceTypeDetector.decodeCandidates(sug.kandidatJson).firstOrNull() ?: continue
            val res = approvePointSuggestion(
                suggestionId = sug.id,
                selectedJenisLabels = listOf(top.jenis),
                finalPoints = top.poin
            )
            if (res.isSuccess) approvedCount++
        }
        return Result.success(approvedCount)
    }

    suspend fun rejectPointSuggestion(
        suggestionId: Int,
        manualPoints: Int?,
        chosenCatalog: PointCatalog?,
        extraKeywordsToSave: String?
    ): Result<PointSuggestion> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat menolak saran poin."))
        }
        val suggestion = repository.getPointSuggestionById(suggestionId)
            ?: return Result.failure(IllegalArgumentException("Saran poin tidak ditemukan."))
        if (suggestion.status != com.example.domain.ServiceTypeDetector.STATUS_PENDING) {
            return Result.failure(IllegalStateException("Saran poin ini sudah diputuskan."))
        }
        val repair = repository.getRepairById(suggestion.repairId)
            ?: return Result.failure(IllegalArgumentException("Data servis tidak ditemukan."))
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val now = System.currentTimeMillis()

        if (chosenCatalog != null) {
            val mergedKeywords = if (!extraKeywordsToSave.isNullOrBlank()) {
                com.example.domain.ServiceTypeDetector.mergeKeywords(chosenCatalog.kataKunci, extraKeywordsToSave)
            } else {
                chosenCatalog.kataKunci
            }
            if (mergedKeywords != chosenCatalog.kataKunci) {
                savePointCatalogItem(
                    id = chosenCatalog.id,
                    jenisServis = chosenCatalog.jenisServis,
                    poin = chosenCatalog.poin,
                    kataKunci = mergedKeywords,
                    aktif = chosenCatalog.aktif
                )
            }
            val pts = (manualPoints ?: chosenCatalog.poin).coerceAtLeast(0)
            if (pts > 0 && !repair.isWarrantyClaim) {
                recordPointAdjustmentForSuggestion(
                    repair = repair,
                    deltaPoints = pts,
                    reason = "Saran katalog: ${chosenCatalog.jenisServis}",
                    actor = actor
                )
            }
        } else if (manualPoints != null && manualPoints > 0 && !repair.isWarrantyClaim) {
            recordPointAdjustmentForSuggestion(
                repair = repair,
                deltaPoints = manualPoints,
                reason = "Penetapan poin manual Admin",
                actor = actor
            )
        }

        val updated = suggestion.copy(
            status = com.example.domain.ServiceTypeDetector.STATUS_REJECTED,
            diputuskanOleh = actor,
            diputuskanAt = now,
            updatedAt = now
        )
        repository.updatePointSuggestion(updated)
        firestoreSyncManager.pushPointSuggestion(updated, repair)
        val noteDetail = when {
            chosenCatalog != null -> "diganti ke \"${chosenCatalog.jenisServis}\" (${manualPoints ?: chosenCatalog.poin} pt)"
            manualPoints != null && manualPoints > 0 -> "poin manual $manualPoints pt"
            else -> "tanpa poin"
        }
        repository.insertAuditLog(
            AuditLog(
                action = "TOLAK_SARAN_POIN",
                details = "Servis ${repair.serviceId} (${repair.deviceModel}): ditolak ($noteDetail)",
                performedBy = actor
            )
        )
        return Result.success(updated)
    }

    suspend fun resolvePointSuggestionWithNewCatalog(
        suggestionId: Int,
        jenisServis: String,
        poin: Int,
        kataKunci: String,
        applyToExisting: Boolean
    ): Result<Pair<PointCatalog, Int>> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat menambahkan Katalog Poin."))
        }
        val suggestion = repository.getPointSuggestionById(suggestionId)
            ?: return Result.failure(IllegalArgumentException("Saran poin tidak ditemukan."))
        val repair = repository.getRepairById(suggestion.repairId)
            ?: return Result.failure(IllegalArgumentException("Data servis tidak ditemukan."))
        val batchRes = addCatalogItemAndOptionallyApply(
            jenisServis = jenisServis,
            poin = poin,
            kataKunci = kataKunci,
            applyToExisting = applyToExisting
        )
        val (savedCatalog, batchAppliedCount) = batchRes.getOrElse { return Result.failure(it) }
        val actor = currentUser.value?.name?.ifBlank { "Admin" } ?: "Admin"
        val repairMatchesJenis = repair.jenisServis?.trim()?.equals(savedCatalog.jenisServis, ignoreCase = true) == true
        val appliedCount = if (applyToExisting && savedCatalog.poin > 0 && !repair.isWarrantyClaim && !repairMatchesJenis) {
            val recorded = recordPointAdjustmentForSuggestion(
                repair = repair,
                deltaPoints = savedCatalog.poin,
                reason = "Saran katalog: ${savedCatalog.jenisServis}",
                actor = actor
            )
            if (recorded) batchAppliedCount + 1 else batchAppliedCount
        } else {
            batchAppliedCount
        }
        val now = System.currentTimeMillis()
        val updated = suggestion.copy(
            status = com.example.domain.ServiceTypeDetector.STATUS_APPROVED,
            diputuskanOleh = actor,
            diputuskanAt = now,
            updatedAt = now
        )
        repository.updatePointSuggestion(updated)
        firestoreSyncManager.pushPointSuggestion(updated, repair)
        repository.insertAuditLog(
            AuditLog(
                action = "SETUJUI_SARAN_POIN",
                details = "Servis ${repair.serviceId} (${repair.deviceModel}): ditambah ke katalog \"${savedCatalog.jenisServis}\" (${savedCatalog.poin} pt)",
                performedBy = actor
            )
        )
        return Result.success(savedCatalog to appliedCount)
    }

    fun saveRepairRecord(
        id: Int,
        customerId: Int?,
        customerName: String,
        customerPhone: String,
        deviceModel: String,
        serialOrImei: String,
        damageDescription: String,
        status: RepairStatus,
        technicianId: Int?,
        technicianName: String?,
        serviceFee: Double,
        usedPartsJson: String,
        totalPrice: Double,
        difficulty: String = "Sedang",
        notes: String = "",
        estimatedCost: Double? = null,
        downPayment: Double? = null,
        estimatedCompletionTime: String = "",
        createdByUser: String = "",
        pointsReward: Int? = null,
        isWarrantyClaim: Boolean? = null,
        clearPointsReward: Boolean = false,
        jenisServis: String? = null,
        clearJenisServis: Boolean = false,
        finalPrice: Double? = null,
        waitingPartName: String? = null,
        statusActor: String? = null
    ) {
        viewModelScope.launch {
            val currentRepair = if (id != 0) repository.getRepairById(id) else null
            if (currentRepair != null && com.example.domain.RepairListHelper.isTicketLocked(currentRepair)) {
                return@launch
            }
            if (com.example.domain.RepairListHelper.requiresTechnicianForStatus(status, technicianId, technicianName)) {
                android.widget.Toast.makeText(
                    getApplication<Application>(),
                    "Teknisi wajib dipilih sebelum status diubah ke Selesai.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val isAdmin = isCurrentUserAdmin()
            val resolvedCustomerId = customerId?.takeIf { it > 0 }
            val resolvedCustomerName = customerName.trim().ifBlank { "Umum" }
            val resolvedCustomerPhone = customerPhone.trim()
            val resolvedDifficulty = difficulty.ifBlank { currentRepair?.difficulty ?: "Sedang" }
            val resolvedJenisServis = if (clearJenisServis) {
                jenisServis?.trim()?.takeIf { it.isNotBlank() }
            } else {
                jenisServis?.trim()?.takeIf { it.isNotBlank() } ?: currentRepair?.jenisServis
            }
            val resolvedPointsReward = if (!isAdmin) {
                currentRepair?.pointsReward
            } else if (clearPointsReward) {
                pointsReward
            } else if (id != 0 && pointsReward == null) {
                currentRepair?.pointsReward
            } else {
                pointsReward
            }
            val resolvedWarrantyClaim = isWarrantyClaim ?: currentRepair?.isWarrantyClaim ?: false
            val now = System.currentTimeMillis()
            val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
            val catalogList = repository.getAllPointCatalogsList()
            val pointTransition = EmployeePayrollCalculator.applyServicePointTransition(
                previous = currentRepair,
                nextStatus = status,
                technicianId = technicianId,
                technicianName = technicianName,
                difficulty = resolvedDifficulty,
                pointsReward = resolvedPointsReward,
                isWarrantyClaim = resolvedWarrantyClaim,
                config = cfg,
                nowMillis = now,
                jenisServis = resolvedJenisServis,
                pointCatalog = catalogList
            )

            val resolvedWaitingPartName = try {
                com.example.domain.RepairListHelper.resolveWaitingPartName(
                    previousStatus = currentRepair?.status,
                    nextStatus = status,
                    explicitWaitingPartName = waitingPartName,
                    previousWaitingPartName = currentRepair?.waitingPartName
                )
            } catch (e: IllegalArgumentException) {
                android.widget.Toast.makeText(
                    getApplication<Application>(),
                    e.message ?: "Nama sparepart wajib diisi.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val resolvedStatusActor = statusActor?.trim()?.takeIf { it.isNotBlank() }
                ?: currentUser.value?.name?.trim()?.takeIf { it.isNotBlank() }
                ?: createdByUser.trim().takeIf { it.isNotBlank() }
                ?: "Sistem"
            val resolvedStatusHistoryJson = com.example.domain.RepairListHelper.recordStatusTransition(
                previousHistoryJson = currentRepair?.statusHistoryJson,
                previousStatus = currentRepair?.status,
                nextStatus = status,
                atMillis = now,
                by = resolvedStatusActor
            )
            val resolvedPickedUpAt = currentRepair?.pickedUpAt ?: if (status == RepairStatus.DIAMBIL) now else null
            val resolvedFinalPrice = com.example.domain.RepairListHelper.resolveFinalPrice(
                previousFinalPrice = currentRepair?.finalPrice,
                explicitFinalPrice = finalPrice,
                totalPrice = totalPrice
            )
            val repair = RepairRecord(
                id = if (id == 0) 0 else id,
                customerId = resolvedCustomerId,
                customerName = resolvedCustomerName,
                customerPhone = resolvedCustomerPhone,
                deviceModel = deviceModel,
                serialOrImei = serialOrImei,
                damageDescription = damageDescription,
                status = status,
                technicianId = technicianId,
                technicianName = technicianName,
                serviceFee = serviceFee,
                usedPartsJson = usedPartsJson,
                totalPrice = totalPrice,
                difficulty = resolvedDifficulty,
                notes = notes,
                estimatedCost = if (id != 0 && estimatedCost == null) (currentRepair?.estimatedCost) else estimatedCost,
                downPayment = if (id != 0 && downPayment == null) (currentRepair?.downPayment) else downPayment,
                estimatedCompletionTime = if (id != 0 && estimatedCompletionTime.isEmpty()) (currentRepair?.estimatedCompletionTime ?: "") else estimatedCompletionTime,
                createdByUser = if (id != 0 && createdByUser.isEmpty()) (currentRepair?.createdByUser ?: "") else if (createdByUser.isEmpty() && currentRepair != null) currentRepair.createdByUser else createdByUser,
                pointsReward = resolvedPointsReward,
                createdAt = currentRepair?.createdAt ?: now,
                updatedAt = now,
                completedAt = pointTransition.completedAt,
                warrantyDays = currentRepair?.warrantyDays ?: 0,
                isWarrantyClaim = resolvedWarrantyClaim,
                awardedPoints = pointTransition.awardedPoints,
                pointsAwardedAt = pointTransition.pointsAwardedAt,
                pickedUpAt = resolvedPickedUpAt,
                jenisServis = resolvedJenisServis,
                finalPrice = resolvedFinalPrice,
                statusHistoryJson = resolvedStatusHistoryJson,
                waitingPartName = resolvedWaitingPartName
            )

            val newId = repository.insertRepairRecord(repair)
            val resolvedId = if (repair.id > 0) repair.id else newId.toInt()
            val savedRepair = repair.copy(id = resolvedId)
            firestoreSyncManager.pushRepair(savedRepair)
            recordCompletedRepairPointDeltaIfNeeded(
                isAdmin = isAdmin,
                previousRepair = currentRepair,
                savedRepair = savedRepair
            )
            maybeCreatePointSuggestionForCompletedRepair(savedRepair)
            val appCtx = getApplication<Application>()

            if (status == RepairStatus.SELESAI && currentRepair?.status != RepairStatus.SELESAI) {
                if (BackgroundServicePreferences.load(appCtx).repairAlertsEnabled) {
                    AppNotificationHelper.showShopAlertNotification(
                        context = appCtx,
                        notificationId = 4000 + resolvedId,
                        title = "✅ Servis Selesai: $deviceModel",
                        message = "Unit milik $customerName siap diambil (Biaya: ${formatCurrency(totalPrice)}).",
                        targetTab = AppNotificationHelper.TAB_SERVIS
                    )
                }
            }

            if (currentRepair != null && currentRepair.status != status) {
                TelegramBotEngine.notifyRepairStatusUpdateIfSubscribed(appCtx, savedRepair)
            }
        }
    }

    suspend fun saveRepairRecordAndGet(
        id: Int,
        customerId: Int?,
        customerName: String,
        customerPhone: String,
        deviceModel: String,
        serialOrImei: String,
        damageDescription: String,
        status: RepairStatus,
        technicianId: Int?,
        technicianName: String?,
        serviceFee: Double,
        usedPartsJson: String,
        totalPrice: Double,
        difficulty: String = "Sedang",
        notes: String = "",
        estimatedCost: Double? = null,
        downPayment: Double? = null,
        estimatedCompletionTime: String = "",
        createdByUser: String = "",
        pointsReward: Int? = null,
        isWarrantyClaim: Boolean? = null,
        clearPointsReward: Boolean = false,
        jenisServis: String? = null,
        clearJenisServis: Boolean = false,
        finalPrice: Double? = null,
        waitingPartName: String? = null,
        statusActor: String? = null
    ): RepairRecord {
        val currentRepair = if (id != 0) repository.getRepairById(id) else null
        if (currentRepair != null && com.example.domain.RepairListHelper.isTicketLocked(currentRepair)) {
            throw IllegalStateException("Tiket sudah dikunci karena unit sudah diambil.")
        }
        if (com.example.domain.RepairListHelper.requiresTechnicianForStatus(status, technicianId, technicianName)) {
            throw IllegalArgumentException("Teknisi wajib dipilih sebelum status diubah ke Selesai.")
        }
        val isAdmin = isCurrentUserAdmin()
        val resolvedCustomerId = customerId?.takeIf { it > 0 }
        val resolvedCustomerName = customerName.trim().ifBlank { "Umum" }
        val resolvedCustomerPhone = customerPhone.trim()
        val resolvedDifficulty = difficulty.ifBlank { currentRepair?.difficulty ?: "Sedang" }
        val resolvedJenisServis = if (clearJenisServis) {
            jenisServis?.trim()?.takeIf { it.isNotBlank() }
        } else {
            jenisServis?.trim()?.takeIf { it.isNotBlank() } ?: currentRepair?.jenisServis
        }
        val resolvedPointsReward = if (!isAdmin) {
            currentRepair?.pointsReward
        } else if (clearPointsReward) {
            pointsReward
        } else if (id != 0 && pointsReward == null) {
            currentRepair?.pointsReward
        } else {
            pointsReward
        }
        val resolvedWarrantyClaim = isWarrantyClaim ?: currentRepair?.isWarrantyClaim ?: false
        val now = System.currentTimeMillis()
        val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
        val catalogList = repository.getAllPointCatalogsList()
        val pointTransition = EmployeePayrollCalculator.applyServicePointTransition(
            previous = currentRepair,
            nextStatus = status,
            technicianId = technicianId,
            technicianName = technicianName,
            difficulty = resolvedDifficulty,
            pointsReward = resolvedPointsReward,
            isWarrantyClaim = resolvedWarrantyClaim,
            config = cfg,
            nowMillis = now,
            jenisServis = resolvedJenisServis,
            pointCatalog = catalogList
        )

        val resolvedWaitingPartName = com.example.domain.RepairListHelper.resolveWaitingPartName(
            previousStatus = currentRepair?.status,
            nextStatus = status,
            explicitWaitingPartName = waitingPartName,
            previousWaitingPartName = currentRepair?.waitingPartName
        )
        val resolvedStatusActor = statusActor?.trim()?.takeIf { it.isNotBlank() }
            ?: currentUser.value?.name?.trim()?.takeIf { it.isNotBlank() }
            ?: createdByUser.trim().takeIf { it.isNotBlank() }
            ?: "Sistem"
        val resolvedStatusHistoryJson = com.example.domain.RepairListHelper.recordStatusTransition(
            previousHistoryJson = currentRepair?.statusHistoryJson,
            previousStatus = currentRepair?.status,
            nextStatus = status,
            atMillis = now,
            by = resolvedStatusActor
        )
        val resolvedPickedUpAt = currentRepair?.pickedUpAt ?: if (status == RepairStatus.DIAMBIL) now else null
        val resolvedFinalPrice = com.example.domain.RepairListHelper.resolveFinalPrice(
            previousFinalPrice = currentRepair?.finalPrice,
            explicitFinalPrice = finalPrice,
            totalPrice = totalPrice
        )
        val repair = RepairRecord(
            id = if (id == 0) 0 else id,
            customerId = resolvedCustomerId,
            customerName = resolvedCustomerName,
            customerPhone = resolvedCustomerPhone,
            deviceModel = deviceModel,
            serialOrImei = serialOrImei,
            damageDescription = damageDescription,
            status = status,
            technicianId = technicianId,
            technicianName = technicianName,
            serviceFee = serviceFee,
            usedPartsJson = usedPartsJson,
            totalPrice = totalPrice,
            difficulty = resolvedDifficulty,
            notes = notes,
            estimatedCost = if (id != 0 && estimatedCost == null) (currentRepair?.estimatedCost) else estimatedCost,
            downPayment = if (id != 0 && downPayment == null) (currentRepair?.downPayment) else downPayment,
            estimatedCompletionTime = if (id != 0 && estimatedCompletionTime.isEmpty()) (currentRepair?.estimatedCompletionTime ?: "") else estimatedCompletionTime,
            createdByUser = if (id != 0 && createdByUser.isEmpty()) (currentRepair?.createdByUser ?: "") else if (createdByUser.isEmpty() && currentRepair != null) currentRepair.createdByUser else createdByUser,
            pointsReward = resolvedPointsReward,
            createdAt = currentRepair?.createdAt ?: now,
            updatedAt = now,
            completedAt = pointTransition.completedAt,
            warrantyDays = currentRepair?.warrantyDays ?: 0,
            isWarrantyClaim = resolvedWarrantyClaim,
            awardedPoints = pointTransition.awardedPoints,
            pointsAwardedAt = pointTransition.pointsAwardedAt,
            pickedUpAt = resolvedPickedUpAt,
            jenisServis = resolvedJenisServis,
            finalPrice = resolvedFinalPrice,
            statusHistoryJson = resolvedStatusHistoryJson,
            waitingPartName = resolvedWaitingPartName
        )

        val newId = repository.insertRepairRecord(repair)
        val savedRepair = repair.copy(id = if (repair.id > 0) repair.id else newId.toInt())
        firestoreSyncManager.pushRepair(savedRepair)
        recordCompletedRepairPointDeltaIfNeeded(
            isAdmin = isAdmin,
            previousRepair = currentRepair,
            savedRepair = savedRepair
        )
        maybeCreatePointSuggestionForCompletedRepair(savedRepair)
        if (currentRepair != null && currentRepair.status != status) {
            TelegramBotEngine.notifyRepairStatusUpdateIfSubscribed(getApplication(), savedRepair)
        }
        return savedRepair
    }

    fun deleteRepair(repair: RepairRecord) {
        viewModelScope.launch {
            val currentRepair = repository.getRepairById(repair.id) ?: repair
            if (com.example.domain.RepairListHelper.isTicketLocked(currentRepair)) {
                return@launch
            }
            repository.deleteRepairRecord(currentRepair)
            firestoreSyncManager.deleteRepairFromCloud(currentRepair)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_REPAIR",
                    details = "Menghapus riwayat servis: ID ${currentRepair.id} (${currentRepair.deviceModel} - Pelanggan: ${currentRepair.customerName})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
        }
    }

    fun deleteTransaction(transaction: Transaction, reason: String) {
        viewModelScope.launch {
            val updated = transaction.copy(
                isVoided = true,
                voidedBy = currentUser.value?.name ?: "Admin",
                voidedAt = System.currentTimeMillis(),
                voidReason = reason
            )
            
            val restoreStockList = mutableListOf<Pair<Int, Int>>()
            // Restore sold items stock
            try {
                val array = org.json.JSONArray(transaction.itemsJson)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val partId = obj.optInt("partId", 0)
                    val qty = obj.optInt("qty", 0)
                    if (partId > 0 && qty > 0) {
                        restoreStockList.add(Pair(partId, qty))
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Deduct loyalty points
            var updatedCustomer: Customer? = null
            if (transaction.customerId != null && transaction.customerId != 0) {
                try {
                    val pointsToDeduct = (transaction.grandTotal / 10000).toInt()
                    if (pointsToDeduct > 0) {
                        val customer = repository.getCustomerById(transaction.customerId)
                        if (customer != null) {
                            val newPoints = (customer.loyaltyPoints - pointsToDeduct).coerceAtLeast(0)
                            updatedCustomer = customer.copy(loyaltyPoints = newPoints)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            // Revert RepairRecord status back to SELESAI
            var updatedRepair: RepairRecord? = null
            if (transaction.repairRecordId != null && transaction.repairRecordId != 0) {
                try {
                    val repair = repository.getRepairById(transaction.repairRecordId)
                    if (repair != null && repair.status == RepairStatus.DIAMBIL) {
                        val revertNow = System.currentTimeMillis()
                        val revertActor = currentUser.value?.name?.takeIf { it.isNotBlank() } ?: "Admin"
                        val revertedHistory = com.example.domain.RepairListHelper.recordStatusTransition(
                            previousHistoryJson = repair.statusHistoryJson,
                            previousStatus = repair.status,
                            nextStatus = RepairStatus.SELESAI,
                            atMillis = revertNow,
                            by = revertActor
                        )
                        updatedRepair = repair.copy(
                            status = RepairStatus.SELESAI,
                            updatedAt = revertNow,
                            statusHistoryJson = revertedHistory
                        )
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            // Call the atomic transaction method to perform all writes together
            try {
                repository.voidTransactionAtomic(
                    updatedTx = updated,
                    restoreStock = restoreStockList,
                    updatedCustomer = updatedCustomer,
                    updatedRepair = updatedRepair
                )
                firestoreSyncManager.pushTransaction(updated)
                updatedCustomer?.let { firestoreSyncManager.pushCustomer(it) }
                updatedRepair?.let { firestoreSyncManager.pushRepair(it) }
                restoreStockList.forEach { (partId, _) ->
                    repository.getSparePartById(partId)?.let { firestoreSyncManager.pushSparePart(it) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.insertTransaction(transaction)
            firestoreSyncManager.pushTransaction(transaction)
            try {
                repository.insertAuditLog(
                    AuditLog(
                        action = "EDIT_TRANSACTION",
                        details = "Mengubah transaksi: Invoice ${transaction.invoiceNumber} (${transaction.customerName})",
                        performedBy = currentUser.value?.name ?: "Admin"
                    )
                )
            } catch (e: java.lang.Exception) {
                e.printStackTrace()
            }
        }
    }

    // === Checkout & Transaction POS ===
    suspend fun checkoutTransaction(
        repairRecordId: Int?,
        customerId: Int?,
        customerName: String,
        discount: Double,
        paymentMethod: String,
        paidAmount: Double,
        changeAmount: Double,
        itemsJson: String,
        usedPartsJson: String? = null,
        usedPartsPrice: Double? = null,
        adjustedServiceFee: Double? = null,
        adjustedTotalPrice: Double? = null,
        adjustedFinalPrice: Double? = null,
        warrantyDays: Int = 0,
        customTimestamp: Long? = null,
        paymentStatus: PaymentStatus = PaymentStatus.LUNAS,
        cartItems: List<Pair<Int, Int>> = emptyList(),
        createdBy: String? = null
    ): Transaction {
        val resolvedCreator = createdBy ?: if (currentUser.value?.role == "Admin") "Admin" else "Karyawan"
        val actorName = currentUser.value?.name?.trim()?.takeIf { it.isNotBlank() } ?: resolvedCreator
        val tx = checkoutUseCase.execute(
            repairRecordId = repairRecordId,
            customerId = customerId,
            customerName = customerName,
            discount = discount,
            paymentMethod = paymentMethod,
            paidAmount = paidAmount,
            changeAmount = changeAmount,
            itemsJson = itemsJson,
            usedPartsJson = usedPartsJson,
            usedPartsPrice = usedPartsPrice,
            adjustedServiceFee = adjustedServiceFee,
            adjustedTotalPrice = adjustedTotalPrice,
            adjustedFinalPrice = adjustedFinalPrice,
            warrantyDays = warrantyDays,
            customTimestamp = customTimestamp,
            paymentStatus = paymentStatus,
            cartItems = cartItems,
            createdBy = resolvedCreator,
            actorName = actorName
        )
        firestoreSyncManager.pushTransaction(tx)
        if (repairRecordId != null && repairRecordId > 0) {
            repository.getRepairById(repairRecordId)?.let { updatedRepair ->
                firestoreSyncManager.pushRepair(updatedRepair)
                if (updatedRepair.status != RepairStatus.DIBATALKAN &&
                    updatedRepair.status != RepairStatus.TIDAK_BISA
                ) {
                    maybeCreatePointSuggestionForCompletedRepair(updatedRepair)
                }
            }
        }
        if (customerId != null && customerId > 0) {
            repository.getCustomerById(customerId)?.let { firestoreSyncManager.pushCustomer(it) }
        }
        cartItems.forEach { (partId, _) ->
            repository.getSparePartById(partId)?.let { firestoreSyncManager.pushSparePart(it) }
        }
        return tx
    }

    suspend fun markUnitHandedOver(repairId: Int): Result<RepairRecord> {
        return try {
            val repair = repository.getRepairById(repairId)
                ?: return Result.failure(IllegalArgumentException("Data servis tidak ditemukan."))
            if (repair.status != RepairStatus.DIBATALKAN && repair.status != RepairStatus.TIDAK_BISA) {
                return Result.failure(IllegalStateException("Hanya tiket Dibatalkan atau Tidak Bisa yang dapat diserahkan tanpa transaksi."))
            }
            val now = System.currentTimeMillis()
            val updated = repair.copy(
                pickedUpAt = repair.pickedUpAt ?: now,
                updatedAt = now
            )
            repository.insertRepairRecord(updated)
            firestoreSyncManager.pushRepair(updated)
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelUnitHandover(repairId: Int, reason: String): Result<RepairRecord> {
        return try {
            if (!isCurrentUserAdmin()) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat membatalkan penyerahan."))
            }
            val cleanReason = reason.trim()
            if (cleanReason.isEmpty()) {
                return Result.failure(IllegalArgumentException("Alasan pembatalan wajib diisi."))
            }
            val repair = repository.getRepairById(repairId)
                ?: return Result.failure(IllegalArgumentException("Data servis tidak ditemukan."))
            if (repair.status != RepairStatus.DIBATALKAN && repair.status != RepairStatus.TIDAK_BISA) {
                return Result.failure(IllegalStateException("Pembatalan penyerahan hanya berlaku untuk tiket Dibatalkan atau Tidak Bisa."))
            }
            if (repair.pickedUpAt == null) {
                return Result.failure(IllegalStateException("Unit ini belum ditandai sudah diambil."))
            }
            val activeTxCount = repository.countActiveTransactionsForRepair(repairId)
            if (activeTxCount > 0) {
                return Result.failure(IllegalStateException("Tiket memiliki transaksi aktif. Batalkan transaksi terlebih dahulu."))
            }
            val now = System.currentTimeMillis()
            val actor = currentUser.value?.name?.takeIf { it.isNotBlank() } ?: "Admin"
            val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("id", "ID")).format(java.util.Date(now))
            val entry = "[$dateStr] Penyerahan dibatalkan oleh $actor: $cleanReason"
            val updatedNotes = if (repair.notes.isBlank()) entry else "${repair.notes.trim()}\n$entry"
            val updated = repair.copy(
                pickedUpAt = null,
                notes = updatedNotes,
                updatedAt = now
            )
            repository.insertRepairRecord(updated)
            firestoreSyncManager.pushRepair(updated)
            repository.insertAuditLog(
                AuditLog(
                    action = "BATALKAN_PENYERAHAN",
                    details = "Membatalkan penyerahan tiket ID ${repair.id} (${repair.deviceModel}). Alasan: $cleanReason",
                    performedBy = actor
                )
            )
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // === Cash Drawer (Buka / Tutup Kas Laci) ===
    suspend fun openCashDrawer(openingCash: Double, openingNotes: String): Result<CashDrawerSession> {
        return try {
            val existingOpen = repository.getOpenCashDrawerSession()
            if (existingOpen != null) {
                return Result.failure(IllegalStateException("Kas laci masih terbuka (${existingOpen.sessionCode}). Tutup terlebih dahulu sebelum membuka shift baru."))
            }
            val now = System.currentTimeMillis()
            val user = currentUser.value
            val operatorName = user?.name?.takeIf { it.isNotBlank() } ?: "Kasir"
            val operatorEmail = user?.username.orEmpty()
            val session = CashDrawerSession(
                sessionCode = "KAS-$now",
                status = "OPEN",
                openedBy = operatorName,
                openedByEmail = operatorEmail,
                openedAt = now,
                openingCash = openingCash.coerceAtLeast(0.0),
                openingNotes = openingNotes.trim(),
                updatedAt = now
            )
            val insertedId = repository.insertCashDrawerSession(session)
            val saved = session.copy(id = if (insertedId > 0L) insertedId.toInt() else session.id)
            firestoreSyncManager.pushCashDrawerSession(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = "BUKA_KAS_LACI",
                    details = "Membuka kas laci ${saved.sessionCode} dengan modal awal ${formatCurrency(saved.openingCash)}",
                    performedBy = operatorName
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addCashDrawerMovement(
        sessionCode: String,
        type: String,
        amount: Double,
        category: String,
        notes: String
    ): Result<CashDrawerMovement> {
        return try {
            if (amount <= 0.0) {
                return Result.failure(IllegalArgumentException("Nominal mutasi kas harus lebih dari Rp 0."))
            }
            val session = repository.getCashDrawerSessionByCode(sessionCode)
                ?: return Result.failure(IllegalStateException("Sesi kas laci tidak ditemukan."))
            if (session.status != "OPEN") {
                return Result.failure(IllegalStateException("Sesi kas laci sudah ditutup."))
            }
            val now = System.currentTimeMillis()
            val operatorName = currentUser.value?.name?.takeIf { it.isNotBlank() } ?: "Kasir"
            val normalizedType = if (type.equals("OUT", ignoreCase = true)) "OUT" else "IN"
            val movement = CashDrawerMovement(
                sessionCode = sessionCode,
                type = normalizedType,
                amount = amount,
                category = category.trim().ifBlank { if (normalizedType == "IN") "Tambah Modal" else "Operasional" },
                notes = notes.trim(),
                createdBy = operatorName,
                createdAt = now
            )
            val insertedId = repository.insertCashDrawerMovement(movement)
            val saved = movement.copy(id = if (insertedId > 0L) insertedId.toInt() else movement.id)
            firestoreSyncManager.pushCashDrawerMovement(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = if (normalizedType == "IN") "KAS_LACI_MASUK" else "KAS_LACI_KELUAR",
                    details = "${if (normalizedType == "IN") "Kas masuk" else "Kas keluar"} ${formatCurrency(amount)} (${saved.category}) pada $sessionCode" +
                        if (saved.notes.isNotBlank()) " — ${saved.notes}" else "",
                    performedBy = operatorName
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun closeCashDrawer(
        session: CashDrawerSession,
        actualCash: Double,
        closingNotes: String
    ): Result<CashDrawerSession> {
        return try {
            val freshSession = repository.getCashDrawerSessionByCode(session.sessionCode) ?: session
            if (freshSession.status == "CLOSED") {
                return Result.failure(IllegalStateException("Kas laci ini sudah ditutup sebelumnya."))
            }
            val now = System.currentTimeMillis()
            val operatorName = currentUser.value?.name?.takeIf { it.isNotBlank() } ?: "Kasir"
            val allTxs = repository.allTransactions.first()
            val sessionMovements = repository.getCashDrawerMovementsForSession(freshSession.sessionCode)
            val computed = calculateCashDrawerShiftSummary(
                session = freshSession.copy(closedAt = now),
                transactions = allTxs,
                movements = sessionMovements,
                nowMillis = now
            )
            val cleanActual = actualCash.coerceAtLeast(0.0)
            val discrepancy = cleanActual - computed.expectedCash
            val closed = freshSession.copy(
                status = "CLOSED",
                closedBy = operatorName,
                closedAt = now,
                expectedCash = computed.expectedCash,
                actualCash = cleanActual,
                discrepancy = discrepancy,
                closingNotes = closingNotes.trim(),
                updatedAt = now
            )
            repository.insertCashDrawerSession(closed)
            firestoreSyncManager.pushCashDrawerSession(closed)
            repository.insertAuditLog(
                AuditLog(
                    action = "TUTUP_KAS_LACI",
                    details = "Menutup kas laci ${closed.sessionCode} • Seharusnya: ${formatCurrency(computed.expectedCash)} • Fisik: ${formatCurrency(cleanActual)} • Selisih: ${formatCurrency(discrepancy)}",
                    performedBy = operatorName
                )
            )
            Result.success(closed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteCashDrawerSession(session: CashDrawerSession) {
        viewModelScope.launch {
            val movements = repository.getCashDrawerMovementsForSession(session.sessionCode)
            movements.forEach { mov ->
                repository.deleteCashDrawerMovement(mov)
                firestoreSyncManager.deleteCashDrawerMovementFromCloud(mov)
            }
            repository.deleteCashDrawerSession(session)
            firestoreSyncManager.deleteCashDrawerSessionFromCloud(session)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_KAS_LACI",
                    details = "Menghapus riwayat kas laci ${session.sessionCode}",
                    performedBy = currentUser.value?.name ?: "Admin"
                )
            )
        }
    }

    // === Employee Attendance, Requests & Weekly Payroll ===

    fun findTechnicianForUser(user: User?, techList: List<Technician>): Technician? {
        if (user == null) return null
        val cleanEmail = user.username.trim().lowercase(Locale.ROOT)
        if (cleanEmail.isNotBlank() && cleanEmail.contains("@")) {
            techList.firstOrNull {
                it.userEmail.trim().equals(cleanEmail, ignoreCase = true)
            }?.let { return it }
        }
        val cleanName = user.name.trim()
        if (cleanName.isNotBlank()) {
            techList.firstOrNull {
                it.name.trim().equals(cleanName, ignoreCase = true)
            }?.let { return it }
        }
        return null
    }

    fun payrollModeFor(tech: Technician, users: List<User>): PayrollMode {
        return EmployeePayrollCalculator.payrollModeFor(tech, users)
    }

    fun payrollModeForUser(user: User?): PayrollMode {
        return EmployeePayrollCalculator.payrollModeForRole(user?.role)
    }

    private val ensureTechniciansMutex = Mutex()

    private fun isPayrollEligibleRole(role: String?): Boolean {
        return when (role?.trim()?.lowercase(Locale.ROOT)) {
            "admin", "kasir", "teknisi" -> true
            else -> false
        }
    }

    suspend fun ensureTechniciansForAllUsers() {
        ensureTechniciansMutex.withLock {
            val allUsers = repository.allUsers.first()
            val mutableTechs = repository.allTechnicians.first().toMutableList()
            for (user in allUsers) {
                if (!user.isActive || !isPayrollEligibleRole(user.role)) continue
                if (findTechnicianForUser(user, mutableTechs) == null) {
                    val created = resolveOrCreateTechnicianForUser(user)
                    mutableTechs.add(created)
                }
            }
        }
    }

    suspend fun resolveOrCreateTechnicianForUser(user: User): Technician {
        val cleanEmail = user.username.trim().lowercase(Locale.ROOT)
        val allTechs = repository.allTechnicians.first()
        findTechnicianForUser(user, allTechs)?.let { found ->
            if (cleanEmail.isNotBlank() && found.userEmail.isBlank()) {
                val updated = found.copy(
                    userEmail = cleanEmail,
                    updatedAt = System.currentTimeMillis()
                )
                repository.insertTechnician(updated)
                firestoreSyncManager.pushTechnician(updated)
                return updated
            }
            return found
        }
        val now = System.currentTimeMillis()
        val newTech = Technician(
            id = 0,
            name = user.name.trim().ifBlank { cleanEmail.substringBefore("@").ifBlank { "Teknisi" } },
            phone = "",
            isAvailable = true,
            userEmail = cleanEmail,
            dailyRate = 0.0,
            updatedAt = now
        )
        val insertedId = repository.insertTechnician(newTech).toInt()
        val saved = newTech.copy(id = insertedId)
        firestoreSyncManager.pushTechnician(saved)
        return saved
    }

    suspend fun checkInToday(
        notes: String = "",
        targetTechnicianId: Int? = null
    ): Result<EmployeeAttendance> {
        return try {
            val activeUser = currentUser.value
                ?: return Result.failure(IllegalStateException("Silakan login terlebih dahulu."))
            val tech = if (targetTechnicianId != null && targetTechnicianId > 0 && activeUser.role == "Admin") {
                repository.getTechnicianById(targetTechnicianId)
                    ?: return Result.failure(IllegalStateException("Data teknisi/karyawan tidak ditemukan."))
            } else {
                resolveOrCreateTechnicianForUser(activeUser)
            }
            val now = System.currentTimeMillis()
            val dateKey = EmployeePayrollCalculator.dateKeyForMillis(now)
            val weekBounds = EmployeePayrollCalculator.getWorkWeekBounds(now)
            val existing = repository.getAttendanceForTechnicianAndDate(tech.id, dateKey)
            if (existing != null) {
                return Result.failure(IllegalStateException("Absen masuk hari ini ($dateKey) untuk ${tech.name} sudah tercatat."))
            }
            val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
            val (isLate, lateMinutes) = EmployeePayrollCalculator.calculateLateStatus(
                checkInMillis = now,
                workStartHour = cfg.workStartHour,
                workStartMinute = cfg.workStartMinute,
                toleranceMinutes = cfg.lateToleranceMinutes
            )
            val idKey = EmployeePayrollCalculator.identityKey(tech.userEmail, tech.name)
            val code = EmployeePayrollCalculator.buildAttendanceCode(idKey, dateKey)
            val record = EmployeeAttendance(
                attendanceCode = code,
                technicianId = tech.id,
                technicianName = tech.name,
                userEmail = tech.userEmail,
                dateKey = dateKey,
                weekCode = weekBounds.weekCode,
                checkInAt = now,
                checkOutAt = null,
                isLate = isLate,
                lateMinutes = lateMinutes,
                status = if (isLate) EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE else EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
                sumber = com.example.domain.AutoAttendanceRules.SOURCE_MANUAL,
                checkOutSource = null,
                notes = notes.trim(),
                updatedAt = now
            )
            val insertedId = repository.insertAttendanceIfAbsent(record)
            if (insertedId <= 0L) {
                return Result.failure(IllegalStateException("Absensi satu orang per hari tidak boleh ganda ($dateKey)."))
            }
            val saved = record.copy(id = insertedId.toInt())
            com.example.util.AutoAttendancePreferences.setLateRunningDate(getApplication<Application>(), tech.id, null)
            firestoreSyncManager.pushEmployeeAttendance(saved)
            com.example.util.AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(getApplication<Application>())
            repository.insertAuditLog(
                AuditLog(
                    action = "ABSEN_MASUK",
                    details = "${saved.technicianName} absen masuk ($dateKey) • Status: ${saved.status}" +
                        if (saved.isLate) " (Terlambat ${saved.lateMinutes} menit)" else "",
                    performedBy = activeUser.name
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun checkOutToday(
        notes: String = "",
        targetTechnicianId: Int? = null
    ): Result<EmployeeAttendance> {
        return try {
            val activeUser = currentUser.value
                ?: return Result.failure(IllegalStateException("Silakan login terlebih dahulu."))
            val tech = if (targetTechnicianId != null && targetTechnicianId > 0 && activeUser.role == "Admin") {
                repository.getTechnicianById(targetTechnicianId)
                    ?: return Result.failure(IllegalStateException("Data teknisi/karyawan tidak ditemukan."))
            } else {
                resolveOrCreateTechnicianForUser(activeUser)
            }
            val now = System.currentTimeMillis()
            val dateKey = EmployeePayrollCalculator.dateKeyForMillis(now)
            val existing = repository.getAttendanceForTechnicianAndDate(tech.id, dateKey)
                ?: return Result.failure(IllegalStateException("Belum ada absensi masuk hari ini ($dateKey)."))
            if (existing.checkOutAt != null) {
                return Result.failure(IllegalStateException("Absen pulang hari ini sudah tercatat."))
            }
            val cleanNote = notes.trim()
            val mergedNotes = when {
                cleanNote.isBlank() -> existing.notes
                existing.notes.isBlank() -> cleanNote
                else -> "${existing.notes} | Pulang: $cleanNote"
            }
            val updated = existing.copy(
                checkOutAt = now,
                checkOutSource = com.example.domain.AutoAttendanceRules.SOURCE_MANUAL,
                notes = mergedNotes,
                updatedAt = now
            )
            repository.upsertAttendance(updated)
            firestoreSyncManager.pushEmployeeAttendance(updated)
            com.example.util.AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(getApplication<Application>())
            repository.insertAuditLog(
                AuditLog(
                    action = "ABSEN_PULANG",
                    details = "${updated.technicianName} absen pulang ($dateKey)",
                    performedBy = activeUser.name
                )
            )
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitLeaveRequest(
        startDateKey: String,
        endDateKey: String,
        reason: String,
        subType: String = EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
                ?: return Result.failure(IllegalStateException("Silakan login terlebih dahulu."))
            val cleanStart = startDateKey.trim()
            val cleanEnd = endDateKey.trim().ifBlank { cleanStart }
            val dateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
            if (!dateRegex.matches(cleanStart) || !dateRegex.matches(cleanEnd)) {
                return Result.failure(IllegalArgumentException("Format tanggal izin harus YYYY-MM-DD."))
            }
            if (cleanEnd < cleanStart) {
                return Result.failure(IllegalArgumentException("Tanggal selesai tidak boleh sebelum tanggal mulai."))
            }
            if (reason.isBlank()) {
                return Result.failure(IllegalArgumentException("Alasan izin wajib diisi."))
            }
            val tech = resolveOrCreateTechnicianForUser(activeUser)
            val now = System.currentTimeMillis()
            val req = EmployeeRequest(
                requestCode = "REQ_IZIN_${now}_${tech.id}",
                technicianId = tech.id,
                technicianName = tech.name,
                userEmail = tech.userEmail.ifBlank { activeUser.username },
                type = EmployeePayrollCalculator.REQUEST_TYPE_LEAVE,
                subType = subType.trim().ifBlank { EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN },
                status = EmployeePayrollCalculator.REQUEST_STATUS_PENDING,
                startDateKey = cleanStart,
                endDateKey = cleanEnd,
                isPaidLeave = false,
                requestedAmount = 0.0,
                approvedWeeklyDeduction = 0.0,
                remainingAmount = 0.0,
                reason = reason.trim(),
                createdAt = now,
                updatedAt = now
            )
            val newId = repository.insertEmployeeRequest(req).toInt()
            val saved = req.copy(id = if (newId > 0) newId else req.id)
            firestoreSyncManager.pushEmployeeRequest(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = "PENGAJUAN_IZIN",
                    details = "${saved.technicianName} mengajukan ${saved.subType} ($cleanStart s/d $cleanEnd): ${saved.reason}",
                    performedBy = activeUser.name
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitAttendanceCorrectionRequest(
        targetDateKey: String,
        checkInAt: Long,
        checkOutAt: Long?,
        reason: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
                ?: return Result.failure(IllegalStateException("Silakan login terlebih dahulu."))
            val dateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
            if (!dateRegex.matches(targetDateKey.trim())) {
                return Result.failure(IllegalArgumentException("Format tanggal harus YYYY-MM-DD."))
            }
            if (reason.isBlank()) {
                return Result.failure(IllegalArgumentException("Alasan koreksi absensi wajib diisi."))
            }
            val tech = resolveOrCreateTechnicianForUser(activeUser)
            val now = System.currentTimeMillis()
            val bounds = EmployeePayrollCalculator.getWorkWeekBounds(checkInAt)
            val req = EmployeeRequest(
                requestCode = "REQ_KOR_ABS_${now}_${tech.id}",
                technicianId = tech.id,
                technicianName = tech.name,
                userEmail = tech.userEmail.ifBlank { activeUser.username },
                type = EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION,
                status = EmployeePayrollCalculator.REQUEST_STATUS_PENDING,
                targetDateKey = targetDateKey.trim(),
                proposedCheckInAt = checkInAt,
                proposedCheckOutAt = checkOutAt,
                proposedAttendanceStatus = EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
                proposedWeekCode = bounds.weekCode,
                reason = reason.trim(),
                createdAt = now,
                updatedAt = now
            )
            val newId = repository.insertEmployeeRequest(req).toInt()
            val saved = req.copy(id = if (newId > 0) newId else req.id)
            firestoreSyncManager.pushEmployeeRequest(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = "PENGAJUAN_KOREKSI_ABSEN",
                    details = "${saved.technicianName} mengajukan koreksi absen tgl ${saved.targetDateKey}: ${saved.reason}",
                    performedBy = activeUser.name
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitPointCorrectionRequest(
        targetRepairId: Int,
        proposedPoints: Int,
        reason: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
                ?: return Result.failure(IllegalStateException("Silakan login terlebih dahulu."))
            if (proposedPoints < 0) {
                return Result.failure(IllegalArgumentException("Jumlah poin koreksi tidak boleh negatif."))
            }
            if (reason.isBlank()) {
                return Result.failure(IllegalArgumentException("Alasan koreksi poin servis wajib diisi."))
            }
            val tech = resolveOrCreateTechnicianForUser(activeUser)
            val now = System.currentTimeMillis()
            val req = EmployeeRequest(
                requestCode = "REQ_KOR_PTS_${now}_${tech.id}",
                technicianId = tech.id,
                technicianName = tech.name,
                userEmail = tech.userEmail.ifBlank { activeUser.username },
                type = EmployeePayrollCalculator.REQUEST_TYPE_POINT_CORRECTION,
                status = EmployeePayrollCalculator.REQUEST_STATUS_PENDING,
                targetRepairId = targetRepairId,
                proposedPoints = proposedPoints,
                reason = reason.trim(),
                createdAt = now,
                updatedAt = now
            )
            val newId = repository.insertEmployeeRequest(req).toInt()
            val saved = req.copy(id = if (newId > 0) newId else req.id)
            firestoreSyncManager.pushEmployeeRequest(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = "PENGAJUAN_KOREKSI_POIN",
                    details = "${saved.technicianName} mengajukan koreksi poin servis #$targetRepairId ($proposedPoints poin): ${saved.reason}",
                    performedBy = activeUser.name
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitKasbonRequest(
        amount: Double,
        reason: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
                ?: return Result.failure(IllegalStateException("Silakan login terlebih dahulu."))
            if (amount <= 0.0) {
                return Result.failure(IllegalArgumentException("Nominal kasbon harus lebih dari Rp 0."))
            }
            if (reason.isBlank()) {
                return Result.failure(IllegalArgumentException("Keperluan kasbon wajib diisi."))
            }
            val tech = resolveOrCreateTechnicianForUser(activeUser)
            val now = System.currentTimeMillis()
            val req = EmployeeRequest(
                requestCode = "REQ_KASBON_${now}_${tech.id}",
                technicianId = tech.id,
                technicianName = tech.name,
                userEmail = tech.userEmail.ifBlank { activeUser.username },
                type = EmployeePayrollCalculator.REQUEST_TYPE_KASBON,
                status = EmployeePayrollCalculator.REQUEST_STATUS_PENDING,
                requestedAmount = amount,
                approvedWeeklyDeduction = 0.0,
                remainingAmount = 0.0,
                reason = reason.trim(),
                createdAt = now,
                updatedAt = now
            )
            val newId = repository.insertEmployeeRequest(req).toInt()
            val saved = req.copy(id = if (newId > 0) newId else req.id)
            firestoreSyncManager.pushEmployeeRequest(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = "PENGAJUAN_KASBON",
                    details = "${saved.technicianName} mengajukan kasbon ${formatCurrency(amount)}: ${saved.reason}",
                    performedBy = activeUser.name
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewLeaveRequest(
        request: EmployeeRequest,
        approved: Boolean,
        isPaidLeave: Boolean,
        adminNote: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat memproses pengajuan izin."))
            }
            val now = System.currentTimeMillis()
            val updated = request.copy(
                status = if (approved) EmployeePayrollCalculator.REQUEST_STATUS_APPROVED else EmployeePayrollCalculator.REQUEST_STATUS_REJECTED,
                isPaidLeave = if (approved) isPaidLeave else false,
                adminNote = adminNote.trim(),
                reviewedBy = activeUser?.name ?: "Admin",
                reviewedAt = now,
                updatedAt = now
            )
            repository.insertEmployeeRequest(updated)
            firestoreSyncManager.pushEmployeeRequest(updated)
            repository.insertAuditLog(
                AuditLog(
                    action = if (approved) "IZIN_DISETUJUI" else "IZIN_DITOLAK",
                    details = "Izin ${updated.technicianName} (${updated.startDateKey}..${updated.endDateKey}) -> ${updated.status}" +
                        if (approved) if (updated.isPaidLeave) " [Tetap Dibayar]" else " [Tidak Dibayar]" else "",
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewKasbonRequest(
        request: EmployeeRequest,
        approved: Boolean,
        weeklyDeduction: Double,
        adminNote: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat memproses pengajuan kasbon."))
            }
            val now = System.currentTimeMillis()
            val resolvedRemaining = if (approved) request.requestedAmount.coerceAtLeast(0.0) else 0.0
            val resolvedWeekly = if (approved) {
                (if (weeklyDeduction > 0.0) weeklyDeduction else resolvedRemaining).coerceAtMost(resolvedRemaining)
            } else {
                0.0
            }
            val updated = request.copy(
                status = if (approved) EmployeePayrollCalculator.REQUEST_STATUS_APPROVED else EmployeePayrollCalculator.REQUEST_STATUS_REJECTED,
                approvedWeeklyDeduction = resolvedWeekly,
                remainingAmount = resolvedRemaining,
                adminNote = adminNote.trim(),
                reviewedBy = activeUser?.name ?: "Admin",
                reviewedAt = now,
                updatedAt = now
            )
            repository.insertEmployeeRequest(updated)
            firestoreSyncManager.pushEmployeeRequest(updated)
            repository.insertAuditLog(
                AuditLog(
                    action = if (approved) "KASBON_DISETUJUI" else "KASBON_DITOLAK",
                    details = "Kasbon ${updated.technicianName} ${formatCurrency(updated.requestedAmount)} -> ${updated.status}" +
                        if (approved) " (Potongan/minggu: ${formatCurrency(resolvedWeekly)})" else "",
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewAttendanceCorrectionRequest(
        request: EmployeeRequest,
        approved: Boolean,
        adminNote: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat memproses pengajuan koreksi absen."))
            }
            val now = System.currentTimeMillis()
            if (approved && request.targetDateKey.isNotBlank() && request.proposedCheckInAt != null) {
                val cfg = payrollConfig.value
                val existingAtt = repository.getAttendanceForTechnicianAndDate(request.technicianId, request.targetDateKey)
                val latePair = EmployeePayrollCalculator.calculateLateStatus(
                    checkInMillis = request.proposedCheckInAt,
                    workStartHour = cfg.workStartHour,
                    workStartMinute = cfg.workStartMinute,
                    toleranceMinutes = cfg.lateToleranceMinutes
                )
                val isLate = latePair.first
                val lateMins = latePair.second
                val bounds = EmployeePayrollCalculator.getWorkWeekBounds(request.proposedCheckInAt)
                val updatedAtt = EmployeeAttendance(
                    id = existingAtt?.id ?: 0,
                    attendanceCode = existingAtt?.attendanceCode ?: "ATT_${request.targetDateKey}_${request.technicianId}",
                    technicianId = request.technicianId,
                    technicianName = request.technicianName,
                    userEmail = request.userEmail,
                    dateKey = request.targetDateKey,
                    weekCode = bounds.weekCode,
                    checkInAt = request.proposedCheckInAt,
                    checkOutAt = request.proposedCheckOutAt ?: existingAtt?.checkOutAt,
                    isLate = isLate,
                    lateMinutes = lateMins,
                    status = request.proposedAttendanceStatus.ifBlank { EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT },
                    notes = "Dikoreksi Admin (${activeUser?.name ?: "Admin"}): ${request.reason}",
                    updatedAt = now
                )
                repository.upsertAttendance(updatedAtt)
                firestoreSyncManager.pushEmployeeAttendance(updatedAtt)
            }

            val updatedReq = request.copy(
                status = if (approved) EmployeePayrollCalculator.REQUEST_STATUS_APPROVED else EmployeePayrollCalculator.REQUEST_STATUS_REJECTED,
                adminNote = adminNote.trim(),
                reviewedBy = activeUser?.name ?: "Admin",
                reviewedAt = now,
                updatedAt = now
            )
            repository.insertEmployeeRequest(updatedReq)
            firestoreSyncManager.pushEmployeeRequest(updatedReq)
            repository.insertAuditLog(
                AuditLog(
                    action = if (approved) "KOREKSI_ABSEN_DISETUJUI" else "KOREKSI_ABSEN_DITOLAK",
                    details = "Koreksi absen ${updatedReq.technicianName} tgl ${updatedReq.targetDateKey} -> ${updatedReq.status}",
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(updatedReq)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adjustServicePoints(
        repairId: Int,
        deltaPoints: Int,
        reason: String
    ): Result<PointAdjustment> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat menyesuaikan poin servis."))
            }
            val cleanReason = reason.trim()
            if (cleanReason.isBlank()) {
                return Result.failure(IllegalArgumentException("Alasan penyesuaian poin wajib diisi."))
            }
            if (deltaPoints == 0) {
                return Result.failure(IllegalArgumentException("Perubahan poin tidak boleh 0."))
            }
            val repair = repository.getRepairById(repairId)
                ?: repository.allRepairs.first().firstOrNull { it.id == repairId }
                ?: return Result.failure(IllegalArgumentException("Data servis #$repairId tidak ditemukan."))
            if (repair.status != RepairStatus.DIAMBIL) {
                return Result.failure(IllegalStateException("Penyesuaian poin hanya dapat dilakukan pada servis berstatus DIAMBIL."))
            }
            val allTechs = repository.allTechnicians.first()
            val tech = repair.technicianId?.takeIf { it > 0 }?.let { id ->
                allTechs.firstOrNull { it.id == id }
            } ?: repair.technicianName?.trim()?.takeIf { it.isNotBlank() }?.let { name ->
                allTechs.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
            } ?: return Result.failure(IllegalStateException("Servis ini belum memiliki teknisi yang ditugaskan."))

            val allUsers = repository.allUsers.first()
            val mode = payrollModeFor(tech, allUsers)
            if (mode != PayrollMode.FULL) {
                return Result.failure(IllegalStateException("Penyesuaian poin hanya berlaku untuk teknisi mode FULL."))
            }

            var now = System.currentTimeMillis()
            while (repository.getPointAdjustmentByCreatedAtAndRepair(now, repair.id) != null) {
                now += 1L
            }
            val adj = PointAdjustment(
                id = 0,
                repairId = repair.id,
                technicianId = tech.id,
                deltaPoints = deltaPoints,
                reason = cleanReason,
                createdBy = activeUser.name.ifBlank { "Admin" },
                createdAt = now,
                updatedAt = now
            )
            val newId = repository.insertPointAdjustment(adj).toInt()
            val saved = adj.copy(id = if (newId > 0) newId else adj.id)
            firestoreSyncManager.pushPointAdjustment(saved, repair, tech)

            val deltaText = if (deltaPoints > 0) "+$deltaPoints" else "$deltaPoints"
            repository.insertAuditLog(
                AuditLog(
                    action = "PENYESUAIAN_POIN",
                    details = "Servis #${repair.id} (${repair.serviceId} • ${repair.deviceModel}) untuk ${tech.name}: $deltaText poin. Alasan: $cleanReason",
                    performedBy = activeUser.name.ifBlank { "Admin" }
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun correctRepairTechnician(
        repairId: Int,
        newTechnicianId: Int?,
        newTechnicianName: String,
        reason: String
    ): Result<RepairRecord> {
        return try {
            val activeUser = currentUser.value
            val isAdmin = isCurrentUserAdmin()
            val repair = repository.getRepairById(repairId)
                ?: repository.allRepairs.first().firstOrNull { it.id == repairId }
                ?: return Result.failure(IllegalArgumentException("Data servis #$repairId tidak ditemukan."))
            val allTechs = repository.allTechnicians.first()
            val allCatalogs = repository.getAllPointCatalogsList()
            val allPayrolls = repository.allWeeklyPayrolls.first()
            val allAdjustments = repository.allPointAdjustments.first()
            val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
            val now = System.currentTimeMillis()
            val actor = activeUser?.name?.takeIf { it.isNotBlank() } ?: "Admin"

            val plan = com.example.domain.RepairTechnicianCorrectionHelper.planCorrection(
                repair = repair,
                newTechnicianIdInput = newTechnicianId,
                newTechnicianNameInput = newTechnicianName,
                reason = reason,
                actorName = actor,
                isAdmin = isAdmin,
                allTechnicians = allTechs,
                pointCatalogs = allCatalogs,
                weeklyPayrolls = allPayrolls,
                existingAdjustments = allAdjustments,
                payrollConfig = cfg,
                nowMillis = now
            ).getOrElse { return Result.failure(it) }

            repository.insertRepairRecord(plan.updatedRepair)
            firestoreSyncManager.pushRepair(plan.updatedRepair)

            plan.updatedAdjustments.forEach { updAdj ->
                repository.insertPointAdjustment(updAdj)
                val targetTech = allTechs.firstOrNull { it.id == updAdj.technicianId }
                firestoreSyncManager.pushPointAdjustment(updAdj, plan.updatedRepair, targetTech)
            }
            plan.insertedAdjustments.forEach { insAdj ->
                val newId = repository.insertPointAdjustment(insAdj).toInt()
                val savedAdj = insAdj.copy(id = if (newId > 0) newId else insAdj.id)
                val targetTech = allTechs.firstOrNull { it.id == savedAdj.technicianId }
                firestoreSyncManager.pushPointAdjustment(savedAdj, plan.updatedRepair, targetTech)
            }

            val oldTechDisplay = plan.oldTechnicianName ?: "Tanpa Teknisi"
            val pointInfo = if (plan.pointsAffected > 0) " • Poin: ${plan.pointsAffected}" else ""
            repository.insertAuditLog(
                AuditLog(
                    action = "KOREKSI_TEKNISI",
                    details = "Servis #${plan.updatedRepair.id} (${plan.updatedRepair.serviceId} • ${plan.updatedRepair.deviceModel}): $oldTechDisplay → ${plan.newTechnicianName}$pointInfo. Alasan: ${reason.trim()}",
                    performedBy = actor
                )
            )
            Result.success(plan.updatedRepair)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewPointCorrectionRequest(
        request: EmployeeRequest,
        approved: Boolean,
        adminNote: String
    ): Result<EmployeeRequest> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat memproses pengajuan koreksi poin."))
            }
            var now = System.currentTimeMillis()
            if (approved && request.targetRepairId != null && request.proposedPoints != null) {
                val repair = repository.getRepairById(request.targetRepairId)
                    ?: repository.allRepairs.first().firstOrNull { it.id == request.targetRepairId }
                if (repair != null) {
                    val cfg = payrollConfig.value
                    val allAdjustments = repository.allPointAdjustments.first()
                    val currentEffective = EmployeePayrollCalculator.calculateEffectiveServicePoints(
                        repair = repair,
                        adjustments = allAdjustments,
                        config = cfg
                    )
                    val targetPoints = request.proposedPoints.coerceAtLeast(0)
                    val delta = targetPoints - currentEffective
                    if (delta != 0) {
                        val allTechs = repository.allTechnicians.first()
                        val tech = repair.technicianId?.takeIf { it > 0 }?.let { id ->
                            allTechs.firstOrNull { it.id == id }
                        } ?: allTechs.firstOrNull { it.id == request.technicianId }
                        val resolvedTechId = tech?.id ?: repair.technicianId?.takeIf { it > 0 } ?: request.technicianId
                        while (repository.getPointAdjustmentByCreatedAtAndRepair(now, repair.id) != null) {
                            now += 1L
                        }
                        val adj = PointAdjustment(
                            id = 0,
                            repairId = repair.id,
                            technicianId = resolvedTechId,
                            deltaPoints = delta,
                            reason = "Koreksi poin disetujui: ${request.reason}".trim(),
                            createdBy = activeUser?.name ?: "Admin",
                            createdAt = now,
                            updatedAt = now
                        )
                        val newId = repository.insertPointAdjustment(adj).toInt()
                        val savedAdj = adj.copy(id = if (newId > 0) newId else adj.id)
                        firestoreSyncManager.pushPointAdjustment(savedAdj, repair, tech)
                    }
                }
            }

            val updatedReq = request.copy(
                status = if (approved) EmployeePayrollCalculator.REQUEST_STATUS_APPROVED else EmployeePayrollCalculator.REQUEST_STATUS_REJECTED,
                adminNote = adminNote.trim(),
                reviewedBy = activeUser?.name ?: "Admin",
                reviewedAt = now,
                updatedAt = now
            )
            repository.insertEmployeeRequest(updatedReq)
            firestoreSyncManager.pushEmployeeRequest(updatedReq)
            repository.insertAuditLog(
                AuditLog(
                    action = if (approved) "KOREKSI_POIN_DISETUJUI" else "KOREKSI_POIN_DITOLAK",
                    details = "Koreksi poin servis #${request.targetRepairId} (${request.proposedPoints} poin) untuk ${updatedReq.technicianName} -> ${updatedReq.status}",
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(updatedReq)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveEmployeeAnnouncement(
        id: Int,
        title: String,
        message: String,
        isPinned: Boolean
    ): Result<EmployeeAnnouncement> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionSettings != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat membuat pengumuman."))
            }
            if (title.isBlank()) return Result.failure(IllegalArgumentException("Judul pengumuman wajib diisi."))
            if (message.isBlank()) return Result.failure(IllegalArgumentException("Pesan pengumuman wajib diisi."))
            val now = System.currentTimeMillis()
            val existing = if (id > 0) repository.allEmployeeAnnouncements.first().firstOrNull { it.id == id } else null
            val ann = EmployeeAnnouncement(
                id = id,
                announcementCode = existing?.announcementCode ?: "ANN_${now}_${activeUser.id}",
                title = title.trim(),
                message = message.trim(),
                isPinned = isPinned,
                createdBy = activeUser.name,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )
            val newId = repository.insertEmployeeAnnouncement(ann).toInt()
            val saved = ann.copy(id = if (id == 0 && newId > 0) newId else ann.id)
            firestoreSyncManager.pushEmployeeAnnouncement(saved)
            repository.insertAuditLog(
                AuditLog(
                    action = "PENGUMUMAN_KARYAWAN",
                    details = "Pengumuman: ${saved.title} (pin: ${saved.isPinned})",
                    performedBy = activeUser.name
                )
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteEmployeeAnnouncement(ann: EmployeeAnnouncement): Result<Unit> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionSettings != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat menghapus pengumuman."))
            }
            repository.deleteEmployeeAnnouncement(ann)
            firestoreSyncManager.deleteEmployeeAnnouncementFromCloud(ann)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_PENGUMUMAN",
                    details = "Hapus pengumuman: ${ann.title}",
                    performedBy = activeUser.name
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun savePayrollConfig(
        workStartHour: Int,
        workStartMinute: Int,
        lateToleranceMinutes: Int,
        pointValue: Double,
        targetPoints: Int,
        targetBonusAmount: Double,
        pointsLow: Int,
        pointsMedium: Int,
        pointsHigh: Int,
        absensiOtomatisAktif: Boolean? = null,
        shopLatitude: Double? = null,
        shopLongitude: Double? = null,
        attendanceRadiusMeters: Int? = null,
        defaultBreakStart: String? = null,
        defaultBreakEnd: String? = null,
        defaultWorkEnd: String? = null,
        checkInIntervalMinutes: Int? = null,
        checkOutIntervalMinutes: Int? = null,
        postCheckoutVerifyMinutes: Int? = null,
        updateAutoAttendanceFields: Boolean = false
    ): Result<PayrollConfig> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionSettings != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat mengubah aturan gaji."))
            }
            val existing = repository.getPayrollConfigOnce() ?: PayrollConfig()
            val now = System.currentTimeMillis()
            val updated = PayrollConfig(
                id = 1,
                workStartHour = workStartHour.coerceIn(0, 23),
                workStartMinute = workStartMinute.coerceIn(0, 59),
                lateToleranceMinutes = lateToleranceMinutes.coerceAtLeast(0),
                pointValue = pointValue.coerceAtLeast(0.0),
                targetPoints = targetPoints.coerceAtLeast(0),
                targetBonusAmount = targetBonusAmount.coerceAtLeast(0.0),
                pointsLow = pointsLow.coerceAtLeast(0),
                pointsMedium = pointsMedium.coerceAtLeast(0),
                pointsHigh = pointsHigh.coerceAtLeast(0),
                absensiOtomatisAktif = if (updateAutoAttendanceFields) absensiOtomatisAktif ?: existing.absensiOtomatisAktif else existing.absensiOtomatisAktif,
                shopLatitude = if (updateAutoAttendanceFields) shopLatitude else existing.shopLatitude,
                shopLongitude = if (updateAutoAttendanceFields) shopLongitude else existing.shopLongitude,
                attendanceRadiusMeters = if (updateAutoAttendanceFields) (attendanceRadiusMeters ?: existing.attendanceRadiusMeters).coerceAtLeast(10) else existing.attendanceRadiusMeters,
                defaultBreakStart = if (updateAutoAttendanceFields) defaultBreakStart?.trim()?.takeIf { it.isNotBlank() } ?: "12:00" else existing.defaultBreakStart,
                defaultBreakEnd = if (updateAutoAttendanceFields) defaultBreakEnd?.trim()?.takeIf { it.isNotBlank() } ?: "13:00" else existing.defaultBreakEnd,
                defaultWorkEnd = if (updateAutoAttendanceFields) defaultWorkEnd?.trim()?.takeIf { it.isNotBlank() } ?: "17:00" else existing.defaultWorkEnd,
                checkInIntervalMinutes = if (updateAutoAttendanceFields) (checkInIntervalMinutes ?: existing.checkInIntervalMinutes).coerceAtLeast(1) else existing.checkInIntervalMinutes,
                checkOutIntervalMinutes = if (updateAutoAttendanceFields) (checkOutIntervalMinutes ?: existing.checkOutIntervalMinutes).coerceAtLeast(1) else existing.checkOutIntervalMinutes,
                postCheckoutVerifyMinutes = if (updateAutoAttendanceFields) (postCheckoutVerifyMinutes ?: existing.postCheckoutVerifyMinutes).coerceAtLeast(1) else existing.postCheckoutVerifyMinutes,
                updatedAt = now
            )
            repository.insertPayrollConfig(updated)
            firestoreSyncManager.pushPayrollConfig(updated)
            com.example.util.AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(getApplication<Application>())
            repository.insertAuditLog(
                AuditLog(
                    action = "ATURAN_GAJI_DIPERBARUI",
                    details = "Jam masuk %02d:%02d (+%d mnt) • Poin %s • Target %d poin (%s) • AutoAbsen: %s".format(
                        updated.workStartHour,
                        updated.workStartMinute,
                        updated.lateToleranceMinutes,
                        formatCurrency(updated.pointValue),
                        updated.targetPoints,
                        formatCurrency(updated.targetBonusAmount),
                        if (updated.absensiOtomatisAktif) "Aktif (${updated.attendanceRadiusMeters}m)" else "Nonaktif"
                    ),
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun closeWorkWeek(
        weekBounds: WorkWeekBounds,
        selectedTechnicianIds: Set<Int>? = null,
        notes: String = ""
    ): Result<List<WeeklyPayrollRecord>> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat menutup minggu gaji."))
            }
            val now = System.currentTimeMillis()
            val cfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
            val allTechs = repository.allTechnicians.first()
            val targetTechs = if (selectedTechnicianIds == null) allTechs else allTechs.filter { it.id in selectedTechnicianIds }
            if (targetTechs.isEmpty()) {
                return Result.failure(IllegalStateException("Belum ada data teknisi/karyawan untuk dihitung."))
            }

            val allUsers = repository.allUsers.first()
            val allAttendances = repository.allEmployeeAttendances.first()
            val allRequests = repository.allEmployeeRequests.first()
            val allRepairs = repository.allRepairs.first()
            val allPointAdjustments = repository.allPointAdjustments.first()
            val existingPayrolls = repository.allWeeklyPayrolls.first()

            val kasbonMutableMap = allRequests.associateBy { it.requestCode }.toMutableMap()
            val modifiedKasbonCodes = linkedSetOf<String>()
            val savedRecords = mutableListOf<WeeklyPayrollRecord>()

            for (tech in targetTechs) {
                val mode = payrollModeFor(tech, allUsers)
                val idKey = EmployeePayrollCalculator.identityKey(tech.userEmail, tech.name)
                val payrollCode = EmployeePayrollCalculator.buildPayrollCode(weekBounds.weekCode, idKey)
                val existing = existingPayrolls.firstOrNull {
                    it.payrollCode == payrollCode || (it.technicianId == tech.id && it.weekCode == weekBounds.weekCode)
                }

                // Aturan wajib: Minggu sudah DIBAYAR tidak pernah ditimpa/ubah ulang
                if (existing != null && existing.status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)) {
                    continue
                }

                // Jika minggu sebelumnya masih TERTUTUP lalu dihitung ulang, pulihkan dulu potongan kasbon sebelumnya
                if (existing != null && existing.kasbonDeductionsJson.isNotBlank() && existing.kasbonDeductionsJson != "[]") {
                    try {
                        val prevArr = JSONArray(existing.kasbonDeductionsJson)
                        for (i in 0 until prevArr.length()) {
                            val obj = prevArr.getJSONObject(i)
                            val reqCode = obj.optString("requestCode", "")
                            val amt = obj.optDouble("amount", 0.0)
                            val prevReq = kasbonMutableMap[reqCode]
                            if (prevReq != null && amt > 0.0) {
                                val restoredRemaining = (prevReq.remainingAmount + amt).coerceAtMost(prevReq.requestedAmount)
                                kasbonMutableMap[reqCode] = prevReq.copy(
                                    remainingAmount = restoredRemaining,
                                    status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
                                    updatedAt = now
                                )
                                modifiedKasbonCodes.add(reqCode)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }

                val weekAtts = allAttendances.filter { att ->
                    att.dateKey in weekBounds.dateKeys && (
                        att.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && att.userEmail.equals(tech.userEmail, ignoreCase = true))
                        )
                }.distinctBy { it.dateKey }

                val presentDateKeys = weekAtts.map { it.dateKey }.toSet()
                val presentDays = presentDateKeys.size
                val lateDays = weekAtts.count { it.isLate || it.status == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE }

                val techRequests = kasbonMutableMap.values.filter { req ->
                    req.technicianId == tech.id ||
                        (tech.userEmail.isNotBlank() && req.userEmail.equals(tech.userEmail, ignoreCase = true))
                }
                val (paidLeaveDays, unpaidLeaveDays) = EmployeePayrollCalculator.countLeaveDaysInWeek(
                    requests = techRequests,
                    weekDateKeys = weekBounds.dateKeys,
                    presentDateKeys = presentDateKeys
                )
                val absentDays = (weekBounds.dateKeys.size - presentDays - paidLeaveDays - unpaidLeaveDays).coerceAtLeast(0)

                val pointsBreakdown = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
                    technician = tech,
                    repairs = allRepairs,
                    adjustments = allPointAdjustments,
                    weekStartMillis = weekBounds.weekStartMillis,
                    weekEndMillis = weekBounds.weekEndMillis,
                    config = cfg
                )
                val totalPoints = pointsBreakdown.totalPoints
                val completedServicesCount = pointsBreakdown.completedServicesCount

                val openKasbons = techRequests.filter {
                    it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
                        it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                        it.remainingAmount > 0.0
                }
                val remainingKasbon = EmployeePayrollCalculator.totalRemainingKasbon(openKasbons)
                val weeklyDeductionLimit = EmployeePayrollCalculator.totalConfiguredWeeklyDeduction(openKasbons)

                val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
                    PayrollCalculationInput(
                        dailyRate = tech.dailyRate,
                        presentDays = presentDays,
                        paidLeaveDays = paidLeaveDays,
                        totalPoints = totalPoints,
                        pointValue = cfg.pointValue,
                        targetPoints = cfg.targetPoints,
                        targetBonusAmount = cfg.targetBonusAmount,
                        kasbonRemainingBalance = remainingKasbon,
                        configuredWeeklyKasbonDeduction = weeklyDeductionLimit,
                        mode = mode
                    )
                )

                val allocations = EmployeePayrollCalculator.allocateKasbonDeductions(
                    openKasbons = openKasbons,
                    totalDeductionApplied = calc.kasbonDeduction,
                    nowMillis = now
                )
                val allocArray = JSONArray()
                allocations.forEach { (updatedKasbon, cut) ->
                    kasbonMutableMap[updatedKasbon.requestCode] = updatedKasbon
                    modifiedKasbonCodes.add(updatedKasbon.requestCode)
                    allocArray.put(
                        JSONObject().apply {
                            put("requestCode", updatedKasbon.requestCode)
                            put("amount", cut)
                        }
                    )
                }

                val record = WeeklyPayrollRecord(
                    id = existing?.id ?: 0,
                    payrollCode = existing?.payrollCode ?: payrollCode,
                    weekCode = weekBounds.weekCode,
                    weekStartMillis = weekBounds.weekStartMillis,
                    weekEndMillis = weekBounds.weekEndMillis,
                    technicianId = tech.id,
                    technicianName = tech.name,
                    userEmail = tech.userEmail,
                    snapshotDailyRate = tech.dailyRate,
                    snapshotPointValue = if (mode == PayrollMode.FULL) cfg.pointValue else 0.0,
                    snapshotTargetPoints = if (mode == PayrollMode.FULL) cfg.targetPoints else 0,
                    snapshotTargetBonus = if (mode == PayrollMode.FULL) cfg.targetBonusAmount else 0.0,
                    presentDays = if (mode == PayrollMode.OWNER) 0 else presentDays,
                    lateDays = if (mode == PayrollMode.OWNER) 0 else lateDays,
                    paidLeaveDays = if (mode == PayrollMode.OWNER) 0 else paidLeaveDays,
                    unpaidLeaveDays = if (mode == PayrollMode.OWNER) 0 else unpaidLeaveDays,
                    absentDays = if (mode == PayrollMode.OWNER) 0 else absentDays,
                    totalPoints = if (mode == PayrollMode.FULL) totalPoints else 0,
                    completedServicesCount = if (mode == PayrollMode.FULL) completedServicesCount else 0,
                    baseSalary = calc.baseSalary,
                    pointBonus = calc.pointBonus,
                    targetBonus = calc.targetBonus,
                    kasbonDeduction = calc.kasbonDeduction,
                    totalPay = calc.totalPay,
                    status = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED,
                    kasbonDeductionsJson = allocArray.toString(),
                    notes = notes.trim(),
                    closedBy = activeUser?.name ?: "Admin",
                    closedAt = now,
                    paidBy = null,
                    paidAt = null,
                    updatedAt = now
                )
                savedRecords.add(record)
            }

            if (savedRecords.isEmpty()) {
                return Result.failure(IllegalStateException("Semua slip minggu ${weekBounds.weekCode} sudah berstatus DIBAYAR."))
            }

            val updatedKasbons = modifiedKasbonCodes.mapNotNull { kasbonMutableMap[it] }
            repository.closeWeeklyPayrollsAtomic(savedRecords, updatedKasbons)
            savedRecords.forEach { firestoreSyncManager.pushWeeklyPayroll(it) }
            updatedKasbons.forEach { firestoreSyncManager.pushEmployeeRequest(it) }

            repository.insertAuditLog(
                AuditLog(
                    action = "TUTUP_MINGGU_GAJI",
                    details = "Menutup minggu ${weekBounds.weekCode} (${savedRecords.size} karyawan) • Total dibayar: ${formatCurrency(savedRecords.sumOf { it.totalPay })}",
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(savedRecords)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markWeeklyPayrollPaid(record: WeeklyPayrollRecord): Result<WeeklyPayrollRecord> {
        return try {
            val activeUser = currentUser.value
            if (activeUser?.role != "Admin" && activeUser?.permissionUsers != true) {
                return Result.failure(IllegalStateException("Hanya Admin yang dapat menandai gaji dibayar."))
            }
            if (record.status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)) {
                return Result.success(record)
            }
            val now = System.currentTimeMillis()
            val paid = record.copy(
                status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
                paidBy = activeUser?.name ?: "Admin",
                paidAt = now,
                updatedAt = now
            )
            repository.insertWeeklyPayroll(paid)
            firestoreSyncManager.pushWeeklyPayroll(paid)
            repository.insertAuditLog(
                AuditLog(
                    action = "GAJI_MINGGUAN_DIBAYAR",
                    details = "${paid.technicianName} (${paid.weekCode}) ditandai DIBAYAR: ${formatCurrency(paid.totalPay)}",
                    performedBy = activeUser?.name ?: "Admin"
                )
            )
            Result.success(paid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteEmployeeAttendance(att: EmployeeAttendance): Result<Unit> {
        return try {
            repository.deleteEmployeeAttendance(att)
            firestoreSyncManager.deleteEmployeeAttendanceFromCloud(att)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_ABSENSI",
                    details = "Menghapus absensi ${att.technicianName} (${att.dateKey})",
                    performedBy = currentUser.value?.name ?: "Admin"
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteEmployeeRequest(req: EmployeeRequest): Result<Unit> {
        return try {
            repository.deleteEmployeeRequest(req)
            firestoreSyncManager.deleteEmployeeRequestFromCloud(req)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_PENGAJUAN_KARYAWAN",
                    details = "Menghapus pengajuan ${req.type} ${req.technicianName} (${req.requestCode})",
                    performedBy = currentUser.value?.name ?: "Admin"
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteWeeklyPayroll(pay: WeeklyPayrollRecord): Result<Unit> {
        return try {
            if (pay.status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)) {
                return Result.failure(IllegalStateException("Slip gaji berstatus DIBAYAR terkunci dan tidak dapat dihapus."))
            }
            if (pay.kasbonDeductionsJson.isNotBlank() && pay.kasbonDeductionsJson != "[]") {
                try {
                    val now = System.currentTimeMillis()
                    val arr = JSONArray(pay.kasbonDeductionsJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val reqCode = obj.optString("requestCode", "")
                        val amt = obj.optDouble("amount", 0.0)
                        val prevReq = repository.getEmployeeRequestByCode(reqCode)
                        if (prevReq != null && amt > 0.0) {
                            val restoredRemaining = (prevReq.remainingAmount + amt).coerceAtMost(prevReq.requestedAmount)
                            val restoredReq = prevReq.copy(
                                remainingAmount = restoredRemaining,
                                status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
                                updatedAt = now
                            )
                            repository.insertEmployeeRequest(restoredReq)
                            firestoreSyncManager.pushEmployeeRequest(restoredReq)
                        }
                    }
                } catch (_: Exception) {
                }
            }
            repository.deleteWeeklyPayroll(pay)
            firestoreSyncManager.deleteWeeklyPayrollFromCloud(pay)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_SLIP_GAJI",
                    details = "Menghapus slip minggu ${pay.weekCode} untuk ${pay.technicianName}",
                    performedBy = currentUser.value?.name ?: "Admin"
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // === Helper: Format Currency ===
    fun formatCurrency(amount: Double): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(amount).replace("Rp", "Rp ").replace(",00", "")
    }

    // === WhatsApp Web Status Notification Launch ===
    fun getWhatsAppTemplate(status: RepairStatus): String {
        val key = "wa_template_${status.name}"
        val defaultTemplate = when (status) {
            RepairStatus.ANTRI -> "Halo *{nama}*, HP *{hp}* Anda sudah masuk dalam antrean kami (Status: *Antri*) dengan keluhan: _{kerusakan}_. Kami akan segera melakukan pemeriksaan dan mengabari Anda kembali. Terima kasih!"
            RepairStatus.DIAGNOSA -> "Halo *{nama}*, HP *{hp}* Anda saat ini sedang diperiksa dan didiagnosa oleh teknisi kami (Status: *Diagnosa*). Terima kasih atas kesabaran Anda."
            RepairStatus.KONFIRMASI -> "Halo *{nama}*, pemeriksaan HP *{hp}* telah selesai.\n\nHasil Diagnosa: _{diagnosa}_\nBiaya Jasa Servis: *{biaya_jasa}*{suku_cadang}\n*Estimasi Total Biaya: {total}*\n\nMohon konfirmasinya apakah Anda menyetujui perbaikan tersebut untuk kami kerjakan? Terima kasih!"
            RepairStatus.DIBATALKAN -> "Halo *{nama}*, perbaikan HP *{hp}* Anda dibatalkan sesuai kesepakatan (Status: *Dibatalkan*). Silakan mengambil unit Anda kembali di toko kami. Terima kasih."
            RepairStatus.DISETUJUI -> "Halo *{nama}*, terima kasih atas konfirmasinya. Perbaikan HP *{hp}* Anda telah disetujui (Status: *Disetujui*) dan akan segera dikerjakan oleh teknisi kami."
            RepairStatus.DIKERJAKAN -> "Halo *{nama}*, HP *{hp}* Anda saat ini sedang dalam proses perbaikan oleh teknisi kami (Status: *Dikerjakan*)."
            RepairStatus.MENUNGGU_SPAREPART -> "Halo *{nama}*, proses perbaikan HP *{hp}* Anda sedang menunggu ketersediaan suku cadang/sparepart (Status: *Menunggu Sparepart*). Kami akan segera mengabari saat proses perbaikan dilanjutkan. Terima kasih!"
            RepairStatus.SELESAI -> "Halo *{nama}*, kabar baik! HP *{hp}* Anda telah *Selesai Diperbaiki* dan siap diambil. \n\nTotal Biaya: *{total}*\n\nSilakan kunjungi toko kami untuk pengambilan barang. Terima kasih!"
            RepairStatus.DIAMBIL -> "Halo *{nama}*, terima kasih telah melakukan perbaikan HP *{hp}* di toko kami. Unit telah diserahkan dan pembayaran lunas. Semoga awet! Terima kasih atas kepercayaannya."
            RepairStatus.TIDAK_BISA -> "Halo *{nama}*, mohon maaf, HP *{hp}* Anda tidak dapat diperbaiki (Status: *Tidak Bisa*). Silakan mengambil unit Anda kembali di toko kami. Terima kasih."
        }
        return prefs.getString(key, defaultTemplate) ?: defaultTemplate
    }

    fun saveWhatsAppTemplate(status: RepairStatus, template: String) {
        prefs.edit().putString("wa_template_${status.name}", template).apply()
    }

    fun getFormattedWhatsAppMessage(status: RepairStatus, repair: RepairRecord): String {
        val template = getWhatsAppTemplate(status)
        var partsListStr = ""
        try {
            val arr = JSONArray(repair.usedPartsJson)
            if (arr.length() > 0) {
                partsListStr = "\nSparepart yang perlu diganti:"
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    partsListStr += "\n- ${cleanPartName(obj.getString("name"))} (${obj.getInt("qty")}x)"
                }
            }
        } catch (e: Exception) {}

        val trackingLink = resolveTrackingLink(repair)
        val linkDisplay = trackingLink.formattedLinksText().ifBlank { repair.serviceId }
        val webLinkOnly = trackingLink.webPortalUrl ?: trackingLink.customUrl ?: "-"
        val telegramLinkOnly = trackingLink.telegramUrl ?: "-"

        return template
            .replace("{nama}", repair.customerName)
            .replace("{customer}", repair.customerName)
            .replace("{customer_name}", repair.customerName)
            .replace("{hp}", repair.deviceModel)
            .replace("{device}", repair.deviceModel)
            .replace("{device_model}", repair.deviceModel)
            .replace("{kerusakan}", repair.damageDescription)
            .replace("{damage}", repair.damageDescription)
            .replace("{damage_description}", repair.damageDescription)
            .replace("{status}", repair.status.label)
            .replace("{diagnosa}", repair.notes ?: "")
            .replace("{notes}", repair.notes ?: "")
            .replace("{biaya_jasa}", formatCurrency(repair.serviceFee))
            .replace("{service_fee}", formatCurrency(repair.serviceFee))
            .replace("{total}", formatCurrency(repair.totalPrice))
            .replace("{total_price}", formatCurrency(repair.totalPrice))
            .replace("{suku_cadang}", partsListStr)
            .replace("{parts}", partsListStr)
            .replace("{kode_servis}", repair.serviceId)
            .replace("{service_id}", repair.serviceId)
            .replace("{link_tracking}", linkDisplay)
            .replace("{tracking_url}", linkDisplay)
            .replace("{link_web}", webLinkOnly)
            .replace("{link_telegram}", telegramLinkOnly)
    }

    fun resolveTrackingLink(repair: RepairRecord): ResolvedTrackingLink {
        return onlineTrackingManager.resolveTrackingLink(repair)
    }

    fun generateTrackingQrBitmap(repair: RepairRecord, sizePx: Int = 340): android.graphics.Bitmap {
        val payload = onlineTrackingManager.resolveTrackingLink(repair).qrPayload
        return BarcodeGenerator.generateQrBitmap(payload, sizePx)
    }

    fun generateTrackingBarcodeBitmap(
        repair: RepairRecord,
        widthPx: Int = 520,
        heightPx: Int = 105
    ): android.graphics.Bitmap {
        return BarcodeGenerator.generateCode128Bitmap(repair.serviceId, widthPx, heightPx, showLabel = true)
    }

    fun generateTrackingCardBitmap(repair: RepairRecord): android.graphics.Bitmap {
        return onlineTrackingManager.generateTrackingCardBitmap(repair)
    }

    fun updateOnlineTrackingConfig(
        webPortalEnabled: Boolean = _onlineTrackingConfig.value.webPortalEnabled,
        autoSyncOnChange: Boolean = _onlineTrackingConfig.value.autoSyncOnChange,
        preferredMode: TrackingMode = _onlineTrackingConfig.value.preferredMode,
        useBackupGitHubCreds: Boolean = _onlineTrackingConfig.value.useBackupGitHubCreds,
        githubToken: String = _onlineTrackingConfig.value.githubToken,
        githubRepo: String = _onlineTrackingConfig.value.githubRepo,
        githubBranch: String = _onlineTrackingConfig.value.githubBranch,
        docsFolder: String = _onlineTrackingConfig.value.docsFolder,
        customUrlTemplate: String = _onlineTrackingConfig.value.customUrlTemplate
    ) {
        val prev = _onlineTrackingConfig.value
        val targetChanged = useBackupGitHubCreds != prev.useBackupGitHubCreds ||
            githubRepo.trim() != prev.githubRepo.trim() ||
            githubBranch.trim() != prev.githubBranch.trim() ||
            docsFolder.trim() != prev.docsFolder.trim()
        val updated = prev.copy(
            webPortalEnabled = webPortalEnabled,
            autoSyncOnChange = autoSyncOnChange,
            preferredMode = preferredMode,
            useBackupGitHubCreds = useBackupGitHubCreds,
            githubToken = githubToken,
            githubRepo = githubRepo,
            githubBranch = githubBranch,
            docsFolder = docsFolder,
            customUrlTemplate = customUrlTemplate,
            pagesHtmlUrl = if (targetChanged) "" else prev.pagesHtmlUrl,
            portalPublishedAt = if (targetChanged) 0L else prev.portalPublishedAt
        )
        _onlineTrackingConfig.value = updated
        onlineTrackingManager.saveConfig(updated)
        if (targetChanged) {
            _reportPublishUiState.value = _reportPublishUiState.value.copy(
                reportUrl = reportPublisher.buildReportUrl()
            )
        }
    }

    suspend fun diagnoseWebTrackingPortal(): OnlineTrackingManager.PortalDiagnosticResult {
        val res = onlineTrackingManager.diagnoseWebPortal()
        _onlineTrackingConfig.value = onlineTrackingManager.loadConfig()
        return res
    }

    fun syncOnlineTrackingNow(
        includePortalHtml: Boolean = true,
        onComplete: ((Result<String>) -> Unit)? = null
    ) {
        if (_trackingSyncUiState.value.isSyncing) {
            onComplete?.invoke(Result.failure(Exception("Sinkronisasi tracking sedang berjalan.")))
            return
        }
        viewModelScope.launch {
            val res = executeTrackingSync(includePortalHtml = includePortalHtml)
            onComplete?.invoke(res)
        }
    }

    private fun scheduleTrackingAutoSync() {
        val cfg = _onlineTrackingConfig.value
        val ctx = getApplication<Application>()
        if (!cfg.webPortalEnabled || !cfg.autoSyncOnChange || !cfg.isWebPortalConfigured(ctx)) return
        trackingAutoSyncJob?.cancel()
        trackingAutoSyncJob = viewModelScope.launch {
            delay(4_000L)
            val includeHtml = _onlineTrackingConfig.value.portalPublishedAt == 0L
            executeTrackingSync(includePortalHtml = includeHtml)
        }
    }

    private suspend fun executeTrackingSync(includePortalHtml: Boolean): Result<String> {
        _trackingSyncUiState.value = TrackingSyncUiState(isSyncing = true, lastError = null)
        val snapshotRepairs = repository.allRepairs.first()
        val result = onlineTrackingManager.publishPortalAndData(
            repairs = snapshotRepairs,
            includePortalHtml = includePortalHtml
        )
        if (result.isSuccess) {
            _onlineTrackingConfig.value = onlineTrackingManager.loadConfig()
            _trackingSyncUiState.value = TrackingSyncUiState(isSyncing = false, lastError = null)
        } else {
            _trackingSyncUiState.value = TrackingSyncUiState(
                isSyncing = false,
                lastError = result.exceptionOrNull()?.localizedMessage ?: "Gagal sinkronisasi tracking."
            )
        }
        return result
    }

    fun loadSavedWebReportPassword(): String = reportPublisher.loadPassword()

    fun saveWebReportPassword(password: String) {
        reportPublisher.savePassword(password)
    }

    fun getWebReportUrl(): String? {
        return _reportPublishUiState.value.reportUrl ?: reportPublisher.buildReportUrl()
    }

    fun publishWebReport(
        password: String,
        onComplete: ((Result<String>) -> Unit)? = null
    ) {
        if (currentUser.value?.role?.equals("Admin", ignoreCase = true) != true) {
            val err = Result.failure<String>(SecurityException("Hanya Admin yang dapat menerbitkan Laporan Web."))
            onComplete?.invoke(err)
            return
        }
        if (_reportPublishUiState.value.isPublishing) {
            onComplete?.invoke(Result.failure(Exception("Penerbitan Laporan Web sedang berlangsung.")))
            return
        }
        viewModelScope.launch {
            _reportPublishUiState.value = _reportPublishUiState.value.copy(
                isPublishing = true,
                lastError = null
            )
            val snapshotTransactions = repository.allTransactions.first()
            val snapshotRepairs = repository.allRepairs.first()
            val snapshotParts = repository.allSpareParts.first()
            val snapshotPayrolls = repository.allWeeklyPayrolls.first()
            val snapshotTechnicians = repository.allTechnicians.first()
            val snapshotUsers = repository.allUsers.first()
            val snapshotMovements = repository.allCashDrawerMovements.first()
            val snapshotSessions = repository.allCashDrawerSessions.first()
            val snapshotAttendances = repository.allEmployeeAttendances.first()
            val snapshotRequests = repository.allEmployeeRequests.first()
            val snapshotPayrollConfig = repository.payrollConfig.first() ?: PayrollConfig()
            val snapshotPointAdjustments = repository.allPointAdjustments.first()

            val result = reportPublisher.publishReport(
                password = password,
                transactions = snapshotTransactions,
                repairs = snapshotRepairs,
                spareParts = snapshotParts,
                weeklyPayrolls = snapshotPayrolls,
                technicians = snapshotTechnicians,
                users = snapshotUsers,
                cashDrawerMovements = snapshotMovements,
                cashDrawerSessions = snapshotSessions,
                employeeAttendances = snapshotAttendances,
                employeeRequests = snapshotRequests,
                payrollConfig = snapshotPayrollConfig,
                pointAdjustments = snapshotPointAdjustments
            )
            if (result.isSuccess) {
                val status = result.getOrNull()!!
                _reportPublishUiState.value = ReportPublishUiState(
                    isPublishing = false,
                    lastPublishedAt = status.lastPublishedAt,
                    lastSummary = status.lastSummary,
                    lastError = null,
                    reportUrl = status.lastReportUrl ?: reportPublisher.buildReportUrl()
                )
                onComplete?.invoke(Result.success(status.lastSummary ?: "Laporan Web berhasil diterbitkan."))
            } else {
                val errMsg = result.exceptionOrNull()?.localizedMessage ?: "Gagal menerbitkan Laporan Web."
                _reportPublishUiState.value = _reportPublishUiState.value.copy(
                    isPublishing = false,
                    lastError = errMsg
                )
                onComplete?.invoke(Result.failure(result.exceptionOrNull() ?: Exception(errMsg)))
            }
        }
    }

    fun sendWhatsAppMessage(context: Context, phone: String, message: String) {
        try {
            var formattedPhone = phone.trim()
            if (formattedPhone.isEmpty()) {
                Toast.makeText(context, "Nomor WhatsApp pelanggan belum tersedia.", Toast.LENGTH_SHORT).show()
                return
            }
            if (formattedPhone.startsWith("0")) {
                formattedPhone = "62" + formattedPhone.substring(1)
            }
            if (!formattedPhone.startsWith("62") && !formattedPhone.startsWith("+")) {
                formattedPhone = "62$formattedPhone"
            }

            val encodedMsg = URLEncoder.encode(message, "UTF-8")
            val url = "https://api.whatsapp.com/send?phone=$formattedPhone&text=$encodedMsg"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuka WhatsApp: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun sendWhatsAppNotification(context: Context, repair: RepairRecord) {
        val message = getFormattedWhatsAppMessage(repair.status, repair)
        sendWhatsAppMessage(context, repair.customerPhone, message)
    }

    // === Theme, Shop Profile, User Management, and Database Utility Helpers ===

    fun toggleDarkMode(enabled: Boolean) {
        prefs.edit().putBoolean("is_dark_mode", enabled).apply()
        isDarkMode.value = enabled
    }

    fun toggleEditTransactionDate(enabled: Boolean) {
        prefs.edit().putBoolean("is_edit_transaction_date_enabled", enabled).apply()
        isEditTransactionDateEnabled.value = enabled
    }

    fun saveShopProfile(name: String, address: String, phone: String, footer: String) {
        prefs.edit().apply {
            putString("shop_name", name)
            putString("shop_address", address)
            putString("shop_phone", phone)
            putString("shop_footer", footer)
        }.apply()
        shopName.value = name
        shopAddress.value = address
        shopPhone.value = phone
        shopFooter.value = footer
    }

    fun saveUser(
        id: Int,
        name: String,
        username: String,
        role: String,
        pin: String,
        permissionDashboard: Boolean = true,
        permissionCashier: Boolean = true,
        permissionServices: Boolean = true,
        permissionInventory: Boolean = true,
        permissionCustomers: Boolean = true,
        permissionUsers: Boolean = true,
        permissionSettings: Boolean = true,
        isActive: Boolean = true
    ) {
        viewModelScope.launch {
            val allUsersNow = repository.allUsers.first()
            val existing = if (id != 0) allUsersNow.find { it.id == id } else null

            // Cegah menonaktifkan diri sendiri atau satu-satunya Admin aktif
            val isSelf = existing != null && currentUser.value?.id == existing.id
            val activeAdminsOtherThanThis = allUsersNow.count {
                it.role == "Admin" && it.isActive && it.id != existing?.id
            }
            val isLastActiveAdmin = existing?.role == "Admin" && role == "Admin" && activeAdminsOtherThanThis == 0
            val effectiveActive = if (!isActive && (isSelf || isLastActiveAdmin)) true else isActive

            val normalizedInput = if (username.contains("@")) {
                username.trim().lowercase(Locale.ROOT)
            } else {
                username.trim()
            }
            val isOwnerRecord = isOwnerEmail(existing?.username) || isOwnerEmail(normalizedInput)
            val normalizedUsername = if (isOwnerRecord) OWNER_EMAIL else normalizedInput
            val effectiveRole = if (isOwnerRecord) "Admin" else role
            val effectiveIsActive = if (isOwnerRecord) true else effectiveActive

            val (finalPin, finalSalt, finalMustChange) = if (existing != null) {
                if (pin != existing.pin && pin.isNotEmpty()) {
                    val newSalt = com.example.util.PinHasher.generateSixDigitSalt()
                    Triple(com.example.util.PinHasher.hash(pin, newSalt), newSalt, false)
                } else {
                    Triple(existing.pin, existing.salt, existing.mustChangePin)
                }
            } else if (pin.isNotEmpty()) {
                val newSalt = com.example.util.PinHasher.generateSixDigitSalt()
                Triple(com.example.util.PinHasher.hash(pin, newSalt), newSalt, false)
            } else {
                Triple("", "", false)
            }

            val user = User(
                id = existing?.id ?: id,
                name = name,
                username = normalizedUsername,
                role = effectiveRole,
                pin = finalPin,
                salt = finalSalt,
                mustChangePin = finalMustChange,
                permissionDashboard = if (isOwnerRecord) true else permissionDashboard,
                permissionCashier = if (isOwnerRecord) true else permissionCashier,
                permissionServices = if (isOwnerRecord) true else permissionServices,
                permissionInventory = if (isOwnerRecord) true else permissionInventory,
                permissionCustomers = if (isOwnerRecord) true else permissionCustomers,
                permissionUsers = if (isOwnerRecord) true else permissionUsers,
                permissionSettings = if (isOwnerRecord) true else permissionSettings,
                isActive = effectiveIsActive,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val insertedId = repository.insertUser(user).toInt()
            val savedUser = user.copy(id = if (user.id > 0) user.id else insertedId)
            if (existing != null && !isOwnerEmail(existing.username) && !existing.username.equals(savedUser.username, ignoreCase = true)) {
                firestoreSyncManager.deleteUserFromCloud(existing)
            }
            firestoreSyncManager.pushUserNow(savedUser)
            if (existing != null && existing.isActive != effectiveIsActive) {
                repository.insertAuditLog(
                    AuditLog(
                        action = if (effectiveIsActive) "AKTIFKAN_USER" else "NONAKTIFKAN_USER",
                        details = "${if (effectiveIsActive) "Mengaktifkan" else "Menonaktifkan"} akun ${savedUser.name} (${savedUser.username})",
                        performedBy = currentUser.value?.name ?: "Admin"
                    )
                )
            }
            val isNewAccount = existing == null
            val roleChanged = existing != null && !existing.role.equals(savedUser.role, ignoreCase = true)
            if ((isNewAccount || roleChanged) && savedUser.isActive && isPayrollEligibleRole(savedUser.role)) {
                ensureTechniciansForAllUsers()
            }
        }
    }

    fun setUserActive(user: User, active: Boolean): String? {
        if (!active) {
            if (isOwnerEmail(user.username)) {
                return "Akun Owner ($OWNER_EMAIL) tidak dapat dinonaktifkan!"
            }
            if (currentUser.value?.id == user.id) {
                return "Anda tidak dapat menonaktifkan akun Anda sendiri yang sedang aktif!"
            }
            val activeAdminCount = users.value.count { it.role == "Admin" && it.isActive }
            if (user.role == "Admin" && user.isActive && activeAdminCount <= 1) {
                return "Minimal harus ada 1 Admin aktif agar sistem tetap bisa dikelola!"
            }
        }
        viewModelScope.launch {
            val updated = user.copy(isActive = active)
            repository.insertUser(updated)
            firestoreSyncManager.pushUserNow(updated)
            repository.insertAuditLog(
                AuditLog(
                    action = if (active) "AKTIFKAN_USER" else "NONAKTIFKAN_USER",
                    details = "${if (active) "Mengaktifkan" else "Menonaktifkan"} pengguna: ${user.name} (${user.username}, Role: ${user.role})",
                    performedBy = currentUser.value?.name ?: "Admin"
                )
            )
        }
        return null
    }

    fun deleteUser(user: User) {
        if (isOwnerEmail(user.username)) return
        viewModelScope.launch {
            repository.deleteUser(user)
            firestoreSyncManager.deleteUserFromCloud(user)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_USER",
                    details = "Menghapus pengguna sistem: ${user.name} (Email: ${user.username}, Role: ${user.role})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
            // If logged out the deleted user, clear current session
            if (currentUser.value?.id == user.id) {
                logout("Akun Anda telah dihapus dari sistem.")
            }
        }
    }

    enum class UserSwitchStatus { SUCCESS, INACTIVE, WRONG_PIN }

    fun switchUser(user: User, pin: String): UserSwitchStatus {
        if (!user.isActive) {
            return UserSwitchStatus.INACTIVE
        }
        val isMatch = if (user.salt.isEmpty()) {
            user.pin == pin
        } else {
            com.example.util.PinHasher.hash(pin, user.salt) == user.pin
        }
        if (isMatch) {
            var activeUser = user
            if (user.salt.isEmpty()) {
                val s = com.example.util.PinHasher.generateSalt()
                activeUser = user.copy(pin = com.example.util.PinHasher.hash(pin, s), salt = s)
                viewModelScope.launch {
                    repository.insertUser(activeUser)
                }
            }
            currentUser.value = activeUser
            authBlockedMessage.value = null
            prefs.edit().putInt("last_logged_in_user_id", activeUser.id).apply()
            return UserSwitchStatus.SUCCESS
        }
        return UserSwitchStatus.WRONG_PIN
    }

    fun selectUserAndAuthorize(user: User, pin: String): Boolean {
        return switchUser(user, pin) == UserSwitchStatus.SUCCESS
    }

    enum class LoginStatus { SUCCESS, LOCKED, MUST_CHANGE_PIN, WRONG_PIN, NOT_FOUND, INACTIVE }
    data class LoginResponse(val status: LoginStatus, val user: User? = null, val lockSeconds: Int = 0, val attemptsLeft: Int = 5)

    suspend fun attemptLogin(username: String, pin: String): LoginResponse {
        val normalized = username.lowercase().trim()
        if (com.example.util.LoginAttemptGuard.isLocked(normalized)) {
            val seconds = com.example.util.LoginAttemptGuard.getRemainingLockSeconds(normalized)
            return LoginResponse(LoginStatus.LOCKED, lockSeconds = seconds)
        }
        
        val matchedUser = repository.getUserByUsername(normalized)
            ?: return LoginResponse(LoginStatus.NOT_FOUND)

        if (!matchedUser.isActive) {
            return LoginResponse(LoginStatus.INACTIVE, matchedUser)
        }
            
        val isMatch = if (matchedUser.salt.isEmpty()) {
            matchedUser.pin == pin
        } else {
            com.example.util.PinHasher.hash(pin, matchedUser.salt) == matchedUser.pin
        }
        
        if (isMatch) {
            com.example.util.LoginAttemptGuard.resetAttempts(normalized)
            if (matchedUser.mustChangePin) {
                return LoginResponse(LoginStatus.MUST_CHANGE_PIN, matchedUser)
            } else {
                currentUser.value = matchedUser
                authBlockedMessage.value = null
                prefs.edit().putInt("last_logged_in_user_id", matchedUser.id).apply()
                return LoginResponse(LoginStatus.SUCCESS, matchedUser)
            }
        } else {
            com.example.util.LoginAttemptGuard.recordFailedAttempt(normalized)
            val attempts = com.example.util.LoginAttemptGuard.getAttempts(normalized)
            val left = (5 - attempts).coerceAtLeast(0)
            if (left == 0) {
                val seconds = com.example.util.LoginAttemptGuard.getRemainingLockSeconds(normalized)
                return LoginResponse(LoginStatus.LOCKED, lockSeconds = seconds)
            }
            return LoginResponse(LoginStatus.WRONG_PIN, attemptsLeft = left)
        }
    }

    fun changePinAndLogin(user: User, newPin: String) {
        if (!user.isActive) {
            authBlockedMessage.value = "Akun \"${user.name}\" sedang dinonaktifkan oleh Admin."
            return
        }
        viewModelScope.launch {
            val newSalt = com.example.util.PinHasher.generateSalt()
            val hashedPin = com.example.util.PinHasher.hash(newPin, newSalt)
            val updatedUser = user.copy(
                pin = hashedPin,
                salt = newSalt,
                mustChangePin = false
            )
            repository.insertUser(updatedUser)
            currentUser.value = updatedUser
            authBlockedMessage.value = null
            prefs.edit().putInt("last_logged_in_user_id", updatedUser.id).apply()
        }
    }

    enum class PinLockReason { POST_LOGIN, SETUP_REQUIRED, IDLE_TIMEOUT }
    sealed class PinVerifyResult {
        data object Success : PinVerifyResult()
        data class WrongPin(val attemptsLeft: Int) : PinVerifyResult()
        data class LockedOut(val remainingSeconds: Int) : PinVerifyResult()
    }

    var lastInteractionTime: Long = prefs.getLong(KEY_LAST_INTERACTION_AT, System.currentTimeMillis())
        private set
    private var lastPersistedInteractionTime: Long = lastInteractionTime

    fun userInteracted(forcePersist: Boolean = false) {
        val now = System.currentTimeMillis()
        lastInteractionTime = now
        if (forcePersist || (now - lastPersistedInteractionTime) >= 10_000L) {
            lastPersistedInteractionTime = now
            prefs.edit().putLong(KEY_LAST_INTERACTION_AT, now).apply()
        }
    }

    fun checkIdleTimeout() {
        val active = currentUser.value ?: return
        if (isSessionLocked.value) return
        if (!com.example.util.PinHasher.hasSixDigitPin(active.pin, active.salt)) {
            lockSession(PinLockReason.SETUP_REQUIRED)
            return
        }
        val elapsed = System.currentTimeMillis() - lastInteractionTime
        if (elapsed >= IDLE_LOCK_TIMEOUT_MS) {
            lockSession(PinLockReason.IDLE_TIMEOUT)
        }
    }

    fun verifyCurrentUserPin(inputPin: String): PinVerifyResult {
        val active = currentUser.value ?: return PinVerifyResult.WrongPin(0)
        val key = active.username.trim().lowercase(Locale.ROOT)
        if (com.example.util.LoginAttemptGuard.isLocked(key)) {
            return PinVerifyResult.LockedOut(com.example.util.LoginAttemptGuard.getRemainingLockSeconds(key))
        }
        return if (com.example.util.PinHasher.verifySixDigitPin(inputPin, active.pin, active.salt)) {
            com.example.util.LoginAttemptGuard.resetAttempts(key)
            unlockSession()
            PinVerifyResult.Success
        } else {
            com.example.util.LoginAttemptGuard.recordFailedAttempt(key)
            val left = (5 - com.example.util.LoginAttemptGuard.getAttempts(key)).coerceAtLeast(0)
            if (left == 0) {
                PinVerifyResult.LockedOut(com.example.util.LoginAttemptGuard.getRemainingLockSeconds(key))
            } else {
                PinVerifyResult.WrongPin(left)
            }
        }
    }

    suspend fun setupCurrentUserSixDigitPin(newPin: String): Boolean {
        val active = currentUser.value ?: return false
        if (newPin.length != com.example.util.PinHasher.PIN_LENGTH || !newPin.all { it.isDigit() }) {
            return false
        }
        val newSalt = com.example.util.PinHasher.generateSixDigitSalt()
        val hashed = com.example.util.PinHasher.hash(newPin, newSalt)
        val updated = active.copy(pin = hashed, salt = newSalt, mustChangePin = false)
        repository.insertUser(updated)
        currentUser.value = updated
        com.example.util.LoginAttemptGuard.resetAttempts(updated.username.trim().lowercase(Locale.ROOT))
        unlockSession()
        firestoreSyncManager.pushUserNow(updated)
        return true
    }

    suspend fun signInWithGoogleUser(
        firebaseUser: FirebaseUser,
        recordAuditLog: Boolean = true
    ): Result<User> {
        return try {
            val email = firebaseUser.email?.trim()?.lowercase(Locale.ROOT)
            if (email.isNullOrBlank()) {
                currentUser.value = null
                signOutFirebaseAndCredentials()
                val msg = "Akun Google ini tidak memiliki alamat email Gmail yang valid."
                authBlockedMessage.value = msg
                return Result.failure(IllegalArgumentException(msg))
            }

            val displayName = firebaseUser.displayName?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: email.substringBefore("@")

            val allUsersNow = repository.allUsers.first()
            val localExisting = allUsersNow.firstOrNull {
                it.username.trim().equals(email, ignoreCase = true)
            } ?: repository.getUserByUsername(email)

            val resolvedUser: User = if (isOwnerEmail(email)) {
                val ownerUser = if (localExisting != null) {
                    val resolvedName = if (localExisting.name.isBlank() || localExisting.name == "Owner") {
                        displayName
                    } else {
                        localExisting.name
                    }
                    val updated = localExisting.copy(
                        name = resolvedName,
                        username = OWNER_EMAIL,
                        role = "Admin",
                        permissionDashboard = true,
                        permissionCashier = true,
                        permissionServices = true,
                        permissionInventory = true,
                        permissionCustomers = true,
                        permissionUsers = true,
                        permissionSettings = true,
                        isActive = true
                    )
                    repository.insertUser(updated)
                    updated
                } else {
                    val created = User(
                        name = displayName,
                        username = OWNER_EMAIL,
                        role = "Admin",
                        pin = "",
                        salt = "",
                        mustChangePin = false,
                        permissionDashboard = true,
                        permissionCashier = true,
                        permissionServices = true,
                        permissionInventory = true,
                        permissionCustomers = true,
                        permissionUsers = true,
                        permissionSettings = true,
                        isActive = true
                    )
                    val insertedId = repository.insertUser(created).toInt()
                    created.copy(id = insertedId)
                }
                firestoreSyncManager.pushUserNow(ownerUser)
                ownerUser
            } else {
                val authorizedCandidate: User? = when (val cloudLookup = firestoreSyncManager.fetchAuthorizedUserFromCloud(email)) {
                    is com.example.data.sync.CloudUserLookupResult.Found -> {
                        val cloudUser = cloudLookup.user
                        val normalized = cloudUser.copy(
                            id = localExisting?.id ?: cloudUser.id,
                            name = cloudUser.name.ifBlank { displayName }
                        )
                        val savedId = repository.insertUser(normalized).toInt()
                        normalized.copy(id = if (normalized.id > 0) normalized.id else savedId)
                    }
                    com.example.data.sync.CloudUserLookupResult.NotFound -> {
                        if (localExisting != null && !isOwnerEmail(localExisting.username)) {
                            repository.deleteUser(localExisting)
                        }
                        null
                    }
                    com.example.data.sync.CloudUserLookupResult.Unavailable -> {
                        localExisting
                    }
                }

                if (authorizedCandidate == null) {
                    currentUser.value = null
                    isSessionLocked.value = false
                    prefs.edit().putInt("last_logged_in_user_id", -1).apply()
                    signOutFirebaseAndCredentials()
                    val msg = "Akses ditolak. Email \"$email\" belum terdaftar. Hubungi Owner ($OWNER_EMAIL) untuk menambahkan akun Anda."
                    authBlockedMessage.value = msg
                    return Result.failure(IllegalStateException(msg))
                }

                if (!authorizedCandidate.isActive) {
                    currentUser.value = null
                    isSessionLocked.value = false
                    prefs.edit().putInt("last_logged_in_user_id", -1).apply()
                    signOutFirebaseAndCredentials()
                    val msg = "Akun Gmail \"$email\" sedang dinonaktifkan oleh Owner/Admin dan tidak dapat mengakses aplikasi."
                    authBlockedMessage.value = msg
                    return Result.failure(IllegalStateException(msg))
                }

                if (authorizedCandidate.username != email || authorizedCandidate.name.isBlank()) {
                    val updated = authorizedCandidate.copy(
                        username = email,
                        name = authorizedCandidate.name.ifBlank { displayName }
                    )
                    repository.insertUser(updated)
                    updated
                } else {
                    authorizedCandidate
                }
            }

            val hasV6Pin = com.example.util.PinHasher.hasSixDigitPin(resolvedUser.pin, resolvedUser.salt)
            val savedLastActive = prefs.getLong(KEY_LAST_INTERACTION_AT, 0L)
            val isIdleExpired = savedLastActive > 0L && (System.currentTimeMillis() - savedLastActive) >= IDLE_LOCK_TIMEOUT_MS
            currentUser.value = resolvedUser
            authBlockedMessage.value = null
            when {
                !hasV6Pin -> {
                    pinLockReason.value = PinLockReason.SETUP_REQUIRED
                    isSessionLocked.value = true
                }
                recordAuditLog -> {
                    // Login baru lewat Gmail selalu wajib verifikasi PIN 6-digit
                    pinLockReason.value = PinLockReason.POST_LOGIN
                    isSessionLocked.value = true
                }
                isIdleExpired -> {
                    pinLockReason.value = PinLockReason.IDLE_TIMEOUT
                    isSessionLocked.value = true
                }
                isSessionLocked.value && pinLockReason.value == PinLockReason.SETUP_REQUIRED -> {
                    // PIN 6-digit baru saja tersinkron dari cloud saat restore sesi
                    if (isIdleExpired) {
                        pinLockReason.value = PinLockReason.IDLE_TIMEOUT
                        isSessionLocked.value = true
                    } else {
                        isSessionLocked.value = false
                        userInteracted(forcePersist = true)
                    }
                }
                !isSessionLocked.value -> {
                    userInteracted(forcePersist = true)
                }
            }
            prefs.edit().putInt("last_logged_in_user_id", resolvedUser.id).apply()

            if (recordAuditLog) {
                repository.insertAuditLog(
                    AuditLog(
                        action = "LOGIN_GMAIL",
                        details = "Masuk menggunakan Gmail: $email (Role: ${resolvedUser.role})",
                        performedBy = resolvedUser.name
                    )
                )
            }

            firestoreSyncManager.startRealtimeSync()
            Result.success(resolvedUser)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Failed to map Google user to local profile", e)
            currentUser.value = null
            signOutFirebaseAndCredentials()
            Result.failure(e)
        }
    }

    private suspend fun signOutFirebaseAndCredentials() {
        withContext(NonCancellable) {
            try {
                firestoreSyncManager.stopRealtimeSync()
            } catch (e: Exception) {
                Log.w("Auth", "Failed to stop realtime sync on sign-out: ${e.message}")
            }
            try {
                val credentialManager = CredentialManager.create(getApplication())
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                try {
                    Firebase.auth.signOut()
                } catch (e: Exception) {
                    Log.w("Auth", "Failed to sign out from Firebase: ${e.message}")
                }
            }
        }
    }

    fun logout(blockedReason: String? = null) {
        com.example.util.AutoAttendancePreferences.setActiveTechnicianId(getApplication<Application>(), null)
        com.example.util.AutoAttendanceScheduler.cancelAll(getApplication<Application>())
        currentUser.value = null
        isRestoringSession.value = false
        isSessionLocked.value = false
        pinLockReason.value = PinLockReason.POST_LOGIN
        prefs.edit()
            .putInt("last_logged_in_user_id", -1)
            .remove(KEY_LAST_INTERACTION_AT)
            .apply()
        authBlockedMessage.value = blockedReason
        viewModelScope.launch {
            signOutFirebaseAndCredentials()
        }
    }

    fun lockSession(reason: PinLockReason = PinLockReason.IDLE_TIMEOUT) {
        val active = currentUser.value ?: return
        if (!active.isActive && !isOwnerEmail(active.username)) {
            logout("Akun \"${active.name}\" telah dinonaktifkan oleh Admin.")
            return
        }
        pinLockReason.value = if (!com.example.util.PinHasher.hasSixDigitPin(active.pin, active.salt)) {
            PinLockReason.SETUP_REQUIRED
        } else {
            reason
        }
        isSessionLocked.value = true
    }

    fun unlockSession() {
        isSessionLocked.value = false
        userInteracted(forcePersist = true)
    }

    fun checkpointDatabase() {
        try {
            val db = AppDatabase.getDatabase(getApplication())
            db.openHelper.writableDatabase.execSQL("PRAGMA wal_checkpoint(FULL)")
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun getDatabaseFile(): java.io.File {
        return getApplication<Application>().getDatabasePath("servis_hp_pos_database")
    }

    fun restoreDatabaseFile(srcInputStream: java.io.InputStream): Boolean {
        return try {
            checkpointDatabase()
            AppDatabase.closeDatabase()
            
            val context = getApplication<Application>()
            val dbFile = context.getDatabasePath("servis_hp_pos_database")
            val walFile = context.getDatabasePath("servis_hp_pos_database-wal")
            val shmFile = context.getDatabasePath("servis_hp_pos_database-shm")
            
            if (walFile.exists()) walFile.delete()
            if (shmFile.exists()) shmFile.delete()
            
            dbFile.parentFile?.mkdirs()
            srcInputStream.use { input ->
                dbFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun exportBackupJson(): String {
        val root = JSONObject()
        
        // Customers
        val customersList = repository.allCustomers.first()
        val customersArray = JSONArray()
        customersList.forEach { c ->
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("name", c.name)
            obj.put("phone", c.phone)
            obj.put("email", c.email)
            obj.put("address", c.address)
            obj.put("loyaltyPoints", c.loyaltyPoints)
            obj.put("createdAt", c.createdAt)
            customersArray.put(obj)
        }
        root.put("customers", customersArray)

        // Technicians
        val techList = repository.allTechnicians.first()
        val techArray = JSONArray()
        techList.forEach { t ->
            val obj = JSONObject()
            obj.put("id", t.id)
            obj.put("name", t.name)
            obj.put("phone", t.phone)
            obj.put("isAvailable", t.isAvailable)
            obj.put("userEmail", t.userEmail)
            obj.put("dailyRate", t.dailyRate)
            obj.put("updatedAt", t.updatedAt)
            techArray.put(obj)
        }
        root.put("technicians", techArray)

        // Spare Parts
        val partsList = repository.allSpareParts.first()
        val partsArray = JSONArray()
        partsList.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("sku", p.sku)
            obj.put("stock", p.stock)
            obj.put("minStock", p.minStock)
            obj.put("costPrice", p.costPrice)
            obj.put("sellPrice", p.sellPrice)
            obj.put("location", p.location)
            partsArray.put(obj)
        }
        root.put("spare_parts", partsArray)

        // Repair Records
        val repairsList = repository.allRepairs.first()
        val repairsArray = JSONArray()
        repairsList.forEach { r ->
            val obj = JSONObject()
            obj.put("id", r.id)
            obj.put("customerId", r.customerId ?: -1)
            obj.put("customerName", r.customerName)
            obj.put("customerPhone", r.customerPhone)
            obj.put("deviceModel", r.deviceModel)
            obj.put("serialOrImei", r.serialOrImei)
            obj.put("damageDescription", r.damageDescription)
            obj.put("status", r.status)
            obj.put("technicianId", r.technicianId ?: -1)
            obj.put("technicianName", r.technicianName ?: "")
            obj.put("serviceFee", r.serviceFee)
            obj.put("usedPartsJson", r.usedPartsJson)
            obj.put("totalPrice", r.totalPrice)
            obj.put("difficulty", r.difficulty)
            obj.put("notes", r.notes)
            obj.put("pointsReward", r.pointsReward ?: -1)
            obj.put("isWarrantyClaim", r.isWarrantyClaim)
            obj.put("awardedPoints", r.awardedPoints ?: -1)
            obj.put("pointsAwardedAt", r.pointsAwardedAt ?: -1L)
            obj.put("createdAt", r.createdAt)
            obj.put("updatedAt", r.updatedAt)
            obj.put("completedAt", r.completedAt ?: -1L)
            obj.put("pickedUpAt", r.pickedUpAt ?: -1L)
            obj.put("jenisServis", r.jenisServis ?: "")
            if (r.finalPrice != null) {
                obj.put("finalPrice", r.finalPrice)
            } else {
                obj.put("finalPrice", JSONObject.NULL)
            }
            obj.put("statusHistoryJson", r.statusHistoryJson)
            obj.put("waitingPartName", r.waitingPartName)
            repairsArray.put(obj)
        }
        root.put("repair_records", repairsArray)

        // Point Catalog
        val catalogList = repository.getAllPointCatalogsList()
        val catalogArray = JSONArray()
        catalogList.forEach { c ->
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("jenisServis", c.jenisServis)
            obj.put("poin", c.poin)
            obj.put("kataKunci", c.kataKunci)
            obj.put("aktif", c.aktif)
            obj.put("updatedBy", c.updatedBy)
            obj.put("updatedAt", c.updatedAt)
            catalogArray.put(obj)
        }
        root.put("point_catalog", catalogArray)

        // Transactions
        val transList = repository.allTransactions.first()
        val transArray = JSONArray()
        transList.forEach { t ->
            val obj = JSONObject()
            obj.put("id", t.id)
            obj.put("invoiceNumber", t.invoiceNumber)
            obj.put("repairRecordId", t.repairRecordId ?: -1)
            obj.put("customerId", t.customerId ?: -1)
            obj.put("customerName", t.customerName)
            obj.put("subtotal", t.subtotal)
            obj.put("discount", t.discount)
            obj.put("grandTotal", t.grandTotal)
            obj.put("paymentMethod", t.paymentMethod)
            obj.put("paidAmount", t.paidAmount)
            obj.put("changeAmount", t.changeAmount)
            obj.put("itemsJson", t.itemsJson)
            obj.put("timestamp", t.timestamp)
            transArray.put(obj)
        }
        root.put("transactions", transArray)

        // Users
        val usersList = repository.allUsers.first()
        val usersArray = JSONArray()
        usersList.forEach { u ->
            val obj = JSONObject()
            obj.put("id", u.id)
            obj.put("name", u.name)
            obj.put("username", u.username)
            obj.put("role", u.role)
            obj.put("pin", u.pin)
            obj.put("salt", u.salt)
            obj.put("mustChangePin", u.mustChangePin)
            obj.put("permissionDashboard", u.permissionDashboard)
            obj.put("permissionCashier", u.permissionCashier)
            obj.put("permissionServices", u.permissionServices)
            obj.put("permissionInventory", u.permissionInventory)
            obj.put("permissionCustomers", u.permissionCustomers)
            obj.put("permissionUsers", u.permissionUsers)
            obj.put("permissionSettings", u.permissionSettings)
            obj.put("isActive", u.isActive)
            obj.put("createdAt", u.createdAt)
            usersArray.put(obj)
        }
        root.put("users", usersArray)

        // Payroll Config
        val pCfg = repository.getPayrollConfigOnce() ?: PayrollConfig()
        val pCfgObj = JSONObject().apply {
            put("workStartHour", pCfg.workStartHour)
            put("workStartMinute", pCfg.workStartMinute)
            put("lateToleranceMinutes", pCfg.lateToleranceMinutes)
            put("pointValue", pCfg.pointValue)
            put("targetPoints", pCfg.targetPoints)
            put("targetBonusAmount", pCfg.targetBonusAmount)
            put("pointsLow", pCfg.pointsLow)
            put("pointsMedium", pCfg.pointsMedium)
            put("pointsHigh", pCfg.pointsHigh)
            put("updatedAt", pCfg.updatedAt)
        }
        root.put("payroll_config", pCfgObj)

        // Employee Attendances
        val attList = repository.allEmployeeAttendances.first()
        val attArray = JSONArray()
        attList.forEach { a ->
            attArray.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("attendanceCode", a.attendanceCode)
                    put("technicianId", a.technicianId)
                    put("technicianName", a.technicianName)
                    put("userEmail", a.userEmail)
                    put("dateKey", a.dateKey)
                    put("weekCode", a.weekCode)
                    put("checkInAt", a.checkInAt)
                    put("checkOutAt", a.checkOutAt ?: -1L)
                    put("isLate", a.isLate)
                    put("lateMinutes", a.lateMinutes)
                    put("status", a.status)
                    put("notes", a.notes)
                    put("updatedAt", a.updatedAt)
                }
            )
        }
        root.put("employee_attendances", attArray)

        // Employee Requests
        val reqList = repository.allEmployeeRequests.first()
        val reqArray = JSONArray()
        reqList.forEach { r ->
            reqArray.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("requestCode", r.requestCode)
                    put("technicianId", r.technicianId)
                    put("technicianName", r.technicianName)
                    put("userEmail", r.userEmail)
                    put("type", r.type)
                    put("status", r.status)
                    put("startDateKey", r.startDateKey)
                    put("endDateKey", r.endDateKey)
                    put("isPaidLeave", r.isPaidLeave)
                    put("requestedAmount", r.requestedAmount)
                    put("approvedWeeklyDeduction", r.approvedWeeklyDeduction)
                    put("remainingAmount", r.remainingAmount)
                    put("reason", r.reason)
                    put("adminNote", r.adminNote)
                    put("reviewedBy", r.reviewedBy ?: "")
                    put("reviewedAt", r.reviewedAt ?: -1L)
                    put("createdAt", r.createdAt)
                    put("updatedAt", r.updatedAt)
                    put("subType", r.subType)
                    put("targetDateKey", r.targetDateKey)
                    put("proposedCheckInAt", r.proposedCheckInAt ?: -1L)
                    put("proposedCheckOutAt", r.proposedCheckOutAt ?: -1L)
                    put("proposedAttendanceStatus", r.proposedAttendanceStatus)
                    put("targetRepairId", r.targetRepairId ?: -1)
                    put("proposedPoints", r.proposedPoints ?: -1)
                    put("proposedWeekCode", r.proposedWeekCode)
                }
            )
        }
        root.put("employee_requests", reqArray)

        // Employee Announcements
        val annList = repository.allEmployeeAnnouncements.first()
        val annArray = JSONArray()
        annList.forEach { a ->
            annArray.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("announcementCode", a.announcementCode)
                    put("title", a.title)
                    put("message", a.message)
                    put("isPinned", a.isPinned)
                    put("createdBy", a.createdBy)
                    put("createdAt", a.createdAt)
                    put("updatedAt", a.updatedAt)
                }
            )
        }
        root.put("employee_announcements", annArray)

        // Weekly Payrolls
        val payList = repository.allWeeklyPayrolls.first()
        val payArray = JSONArray()
        payList.forEach { p ->
            payArray.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("payrollCode", p.payrollCode)
                    put("weekCode", p.weekCode)
                    put("weekStartMillis", p.weekStartMillis)
                    put("weekEndMillis", p.weekEndMillis)
                    put("technicianId", p.technicianId)
                    put("technicianName", p.technicianName)
                    put("userEmail", p.userEmail)
                    put("snapshotDailyRate", p.snapshotDailyRate)
                    put("snapshotPointValue", p.snapshotPointValue)
                    put("snapshotTargetPoints", p.snapshotTargetPoints)
                    put("snapshotTargetBonus", p.snapshotTargetBonus)
                    put("presentDays", p.presentDays)
                    put("lateDays", p.lateDays)
                    put("paidLeaveDays", p.paidLeaveDays)
                    put("unpaidLeaveDays", p.unpaidLeaveDays)
                    put("absentDays", p.absentDays)
                    put("totalPoints", p.totalPoints)
                    put("completedServicesCount", p.completedServicesCount)
                    put("baseSalary", p.baseSalary)
                    put("pointBonus", p.pointBonus)
                    put("targetBonus", p.targetBonus)
                    put("kasbonDeduction", p.kasbonDeduction)
                    put("totalPay", p.totalPay)
                    put("status", p.status)
                    put("kasbonDeductionsJson", p.kasbonDeductionsJson)
                    put("notes", p.notes)
                    put("closedBy", p.closedBy)
                    put("closedAt", p.closedAt)
                    put("paidBy", p.paidBy ?: "")
                    put("paidAt", p.paidAt ?: -1L)
                    put("updatedAt", p.updatedAt)
                }
            )
        }
        root.put("weekly_payrolls", payArray)

        // Point Adjustments
        val paList = repository.allPointAdjustments.first()
        val paArray = JSONArray()
        paList.forEach { pa ->
            paArray.put(
                JSONObject().apply {
                    put("id", pa.id)
                    put("repairId", pa.repairId)
                    put("technicianId", pa.technicianId)
                    put("deltaPoints", pa.deltaPoints)
                    put("reason", pa.reason)
                    put("createdBy", pa.createdBy)
                    put("createdAt", pa.createdAt)
                    put("updatedAt", pa.updatedAt)
                }
            )
        }
        root.put("point_adjustments", paArray)

        return root.toString(4)
    }

    suspend fun importBackupJson(
        jsonStr: String,
        restoreCustomers: Boolean,
        restoreTechnicians: Boolean,
        restoreParts: Boolean,
        restoreRepairs: Boolean,
        restoreTransactions: Boolean,
        restoreUsers: Boolean,
        restoreEmployeeData: Boolean = true
    ): Boolean {
        return try {
            val root = JSONObject(jsonStr)
            
            val customerMap = mutableMapOf<Int, Int>()
            val techMap = mutableMapOf<Int, Int>()
            val partMap = mutableMapOf<Int, Int>()
            val repairMap = mutableMapOf<Int, Int>()

            // Load existing data to check for duplicates
            val existingCustomers = repository.allCustomers.first()
            val existingTechs = repository.allTechnicians.first()
            val existingParts = repository.allSpareParts.first()
            val existingRepairs = repository.allRepairs.first()
            val existingTransactions = repository.allTransactions.first()
            val existingUsers = repository.allUsers.first()

            // 1. Customers
            if (restoreCustomers && root.has("customers")) {
                val array = root.getJSONArray("customers")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val oldId = obj.getInt("id")
                    val phone = obj.optString("phone", "")
                    val name = obj.getString("name")
                    
                    val match = existingCustomers.find { it.phone == phone && phone.isNotBlank() }
                    if (match != null) {
                        customerMap[oldId] = match.id
                    } else {
                        val newId = repository.insertCustomer(
                            Customer(
                                id = 0, // Auto-generate
                                name = name,
                                phone = phone,
                                email = obj.optString("email", ""),
                                address = obj.optString("address", ""),
                                loyaltyPoints = obj.optInt("loyaltyPoints", 0),
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                        customerMap[oldId] = newId.toInt()
                    }
                }
            }

            // 2. Technicians
            if (restoreTechnicians && root.has("technicians")) {
                val array = root.getJSONArray("technicians")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val oldId = obj.getInt("id")
                    val name = obj.getString("name")
                    val phone = obj.optString("phone", "")
                    val userEmail = obj.optString("userEmail", "").trim().lowercase(Locale.ROOT)
                    val dailyRate = obj.optDouble("dailyRate", 0.0).coerceAtLeast(0.0)
                    val updatedAt = obj.optLong("updatedAt", 0L)

                    val match = existingTechs.find {
                        (userEmail.isNotBlank() && it.userEmail.equals(userEmail, ignoreCase = true)) ||
                            it.name.equals(name, ignoreCase = true)
                    }
                    if (match != null) {
                        techMap[oldId] = match.id
                        if ((userEmail.isNotBlank() && match.userEmail.isBlank()) ||
                            (dailyRate > 0.0 && match.dailyRate == 0.0)
                        ) {
                            repository.insertTechnician(
                                match.copy(
                                    userEmail = match.userEmail.ifBlank { userEmail },
                                    dailyRate = if (match.dailyRate > 0.0) match.dailyRate else dailyRate,
                                    updatedAt = maxOf(match.updatedAt, updatedAt)
                                )
                            )
                        }
                    } else {
                        val newId = repository.insertTechnician(
                            Technician(
                                id = 0, // Auto-generate
                                name = name,
                                phone = phone,
                                isAvailable = obj.optBoolean("isAvailable", true),
                                userEmail = userEmail,
                                dailyRate = dailyRate,
                                updatedAt = updatedAt
                            )
                        )
                        techMap[oldId] = newId.toInt()
                    }
                }
            }

            // 3. Spare Parts
            if (restoreParts && root.has("spare_parts")) {
                val array = root.getJSONArray("spare_parts")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val oldId = obj.getInt("id")
                    val name = obj.getString("name")
                    val sku = obj.optString("sku", "")

                    val match = existingParts.find { (sku.isNotBlank() && it.sku == sku) || (sku.isBlank() && it.name.equals(name, ignoreCase = true)) }
                    if (match != null) {
                        partMap[oldId] = match.id
                    } else {
                        val newId = repository.insertSparePart(
                            SparePart(
                                id = 0, // Auto-generate
                                name = name,
                                sku = sku,
                                stock = obj.optInt("stock", 0),
                                minStock = obj.optInt("minStock", 5),
                                costPrice = obj.optDouble("costPrice", 0.0),
                                sellPrice = obj.optDouble("sellPrice", 0.0),
                                location = obj.optString("location", "")
                            )
                        )
                        partMap[oldId] = newId.toInt()
                    }
                }
            }

            // 4. Repairs
            if (restoreRepairs && root.has("repair_records")) {
                val array = root.getJSONArray("repair_records")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val oldId = obj.getInt("id")
                    val oldCustId = obj.optInt("customerId", -1)
                    val newCustId = if (oldCustId <= 0) null else (customerMap[oldCustId] ?: oldCustId)

                    val oldTechId = obj.optInt("technicianId", -1)
                    val newTechId = if (oldTechId == -1) null else (techMap[oldTechId] ?: oldTechId)

                    // Map used parts in repair record
                    val origUsedPartsJson = obj.optString("usedPartsJson", "[]")
                    var mappedUsedPartsJson = origUsedPartsJson
                    try {
                        val partsArr = org.json.JSONArray(origUsedPartsJson)
                        for (pIdx in 0 until partsArr.length()) {
                            val partObj = partsArr.getJSONObject(pIdx)
                            val oldPartId = partObj.optInt("partId", 0)
                            if (oldPartId > 0 && partMap.containsKey(oldPartId)) {
                                partObj.put("partId", partMap[oldPartId])
                            }
                        }
                        mappedUsedPartsJson = partsArr.toString()
                    } catch (e: Exception) {}

                    val deviceModel = obj.getString("deviceModel")
                    val createdAtVal = obj.optLong("createdAt", System.currentTimeMillis())

                    val statusHistoryJsonVal = com.example.domain.RepairListHelper.normalizeStatusHistoryJson(
                        obj.optString("statusHistoryJson", "[]")
                    )
                    val waitingPartNameVal = obj.optString("waitingPartName", "").trim()
                    val match = existingRepairs.find { it.customerId == newCustId && it.deviceModel == deviceModel && it.createdAt == createdAtVal }
                    if (match != null) {
                        val mergedHistory = com.example.domain.RepairListHelper.mergeStatusHistory(
                            localJson = match.statusHistoryJson,
                            remoteJson = statusHistoryJsonVal
                        )
                        val normalizedLocalHistory = com.example.domain.RepairListHelper.normalizeStatusHistoryJson(match.statusHistoryJson)
                        val mergedWaitingPart = if (match.status == RepairStatus.MENUNGGU_SPAREPART && match.waitingPartName.isBlank() && waitingPartNameVal.isNotBlank()) {
                            waitingPartNameVal
                        } else {
                            match.waitingPartName
                        }
                        if (mergedHistory != normalizedLocalHistory || mergedWaitingPart != match.waitingPartName) {
                            repository.insertRepairRecord(
                                match.copy(
                                    statusHistoryJson = mergedHistory,
                                    waitingPartName = mergedWaitingPart
                                )
                            )
                        }
                        repairMap[oldId] = match.id
                    } else {
                        val status = Converters().toRepairStatus(obj.optString("status", "Baru"))
                        val difficulty = obj.optString("difficulty", "Sedang").ifBlank { "Sedang" }
                        val pointsReward = obj.optInt("pointsReward", -1).takeIf { it > 0 }
                        val isWarrantyClaim = obj.optBoolean("isWarrantyClaim", false)
                        val completedAtVal = obj.optLong("completedAt", -1L).let { if (it <= 0L) null else it }
                        val pickedUpAtVal = obj.optLong("pickedUpAt", -1L).let { if (it <= 0L) null else it }
                        val rawAwarded = obj.optInt("awardedPoints", -1).let { if (it < 0) null else it }
                        val rawAwardedAt = obj.optLong("pointsAwardedAt", -1L).let { if (it <= 0L) null else it }
                        val techNameVal = obj.optString("technicianName").let { if (it.isEmpty()) null else it }
                        val jenisServisVal = obj.optString("jenisServis").trim().takeIf { it.isNotEmpty() }
                        val finalPriceVal = if (obj.has("finalPrice") && !obj.isNull("finalPrice")) {
                            obj.optDouble("finalPrice").takeIf { !it.isNaN() && it > 0.0 }
                        } else null
                        val resolvedAwarded = if (rawAwarded != null) {
                            if (isWarrantyClaim) 0 else rawAwarded
                        } else if (EmployeePayrollCalculator.isCompletedStatus(status)) {
                            EmployeePayrollCalculator.calculateServicePoints(
                                difficulty = difficulty,
                                pointsReward = pointsReward,
                                isWarrantyClaim = isWarrantyClaim,
                                hasTechnician = (newTechId != null && newTechId > 0) || !techNameVal.isNullOrBlank()
                            )
                        } else null

                        val newId = repository.insertRepairRecord(
                            RepairRecord(
                                id = 0, // Auto-generate
                                customerId = newCustId,
                                customerName = obj.optString("customerName", "Umum").ifBlank { "Umum" },
                                customerPhone = obj.optString("customerPhone", ""),
                                deviceModel = deviceModel,
                                serialOrImei = obj.optString("serialOrImei", ""),
                                damageDescription = obj.getString("damageDescription"),
                                status = status,
                                technicianId = newTechId,
                                technicianName = techNameVal,
                                serviceFee = obj.optDouble("serviceFee", 0.0),
                                usedPartsJson = mappedUsedPartsJson,
                                totalPrice = obj.optDouble("totalPrice", 0.0),
                                difficulty = difficulty,
                                notes = obj.optString("notes", ""),
                                pointsReward = pointsReward,
                                createdAt = createdAtVal,
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                                completedAt = completedAtVal,
                                isWarrantyClaim = isWarrantyClaim,
                                awardedPoints = resolvedAwarded,
                                pointsAwardedAt = rawAwardedAt ?: if (resolvedAwarded != null) completedAtVal else null,
                                pickedUpAt = pickedUpAtVal,
                                jenisServis = jenisServisVal,
                                finalPrice = finalPriceVal,
                                statusHistoryJson = statusHistoryJsonVal,
                                waitingPartName = waitingPartNameVal
                            )
                        )
                        repairMap[oldId] = newId.toInt()
                    }
                }
            }

            if (root.has("point_catalog")) {
                val arr = root.getJSONArray("point_catalog")
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val jenis = obj.optString("jenisServis").trim()
                    if (jenis.isBlank()) continue
                    val existing = repository.getPointCatalogByJenis(jenis)
                    val remoteUpdatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    if (existing == null || existing.updatedAt < remoteUpdatedAt) {
                        repository.insertPointCatalog(
                            PointCatalog(
                                id = existing?.id ?: 0,
                                jenisServis = jenis,
                                poin = obj.optInt("poin", 0).coerceAtLeast(0),
                                kataKunci = obj.optString("kataKunci", ""),
                                aktif = obj.optBoolean("aktif", true),
                                updatedBy = obj.optString("updatedBy", "Admin").ifBlank { "Admin" },
                                updatedAt = remoteUpdatedAt
                            )
                        )
                    }
                }
            }

            // 5. Transactions
            if (restoreTransactions && root.has("transactions")) {
                val array = root.getJSONArray("transactions")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val invoiceNumber = obj.getString("invoiceNumber")

                    val match = existingTransactions.find { it.invoiceNumber == invoiceNumber }
                    if (match == null) {
                        val oldCustId = obj.optInt("customerId", -1)
                        val newCustId = if (oldCustId == -1) null else (customerMap[oldCustId] ?: oldCustId)

                        val oldRepairId = obj.optInt("repairRecordId", -1)
                        val newRepairId = if (oldRepairId == -1) null else (repairMap[oldRepairId] ?: oldRepairId)

                        // Map spare parts in itemsJson
                        val origItemsJson = obj.optString("itemsJson", "[]")
                        var mappedItemsJson = origItemsJson
                        try {
                            val itemsArr = org.json.JSONArray(origItemsJson)
                            for (itIdx in 0 until itemsArr.length()) {
                                val itemObj = itemsArr.getJSONObject(itIdx)
                                val oldPartId = itemObj.optInt("partId", 0)
                                if (oldPartId > 0 && partMap.containsKey(oldPartId)) {
                                    itemObj.put("partId", partMap[oldPartId])
                                }
                            }
                            mappedItemsJson = itemsArr.toString()
                        } catch (e: Exception) {}

                        repository.insertTransaction(
                            Transaction(
                                id = 0, // Auto-generate
                                invoiceNumber = invoiceNumber,
                                repairRecordId = newRepairId,
                                customerId = newCustId,
                                customerName = obj.getString("customerName"),
                                subtotal = obj.optDouble("subtotal", 0.0),
                                discount = obj.optDouble("discount", 0.0),
                                grandTotal = obj.optDouble("grandTotal", 0.0),
                                paymentMethod = obj.optString("paymentMethod", "Tunai"),
                                paidAmount = obj.optDouble("paidAmount", 0.0),
                                changeAmount = obj.optDouble("changeAmount", 0.0),
                                itemsJson = mappedItemsJson,
                                timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }

            // 6. Users
            if (restoreUsers && root.has("users")) {
                val array = root.getJSONArray("users")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val username = obj.getString("username")

                    val match = existingUsers.find { it.username.equals(username, ignoreCase = true) }
                    if (match == null) {
                        val rawPin = obj.getString("pin")
                        val salt = if (obj.has("salt") && obj.getString("salt").isNotEmpty()) {
                            obj.getString("salt")
                        } else {
                            com.example.util.PinHasher.generateSalt()
                        }
                        val pin = if (obj.has("salt") && obj.getString("salt").isNotEmpty()) {
                            rawPin
                        } else {
                            com.example.util.PinHasher.hash(rawPin, salt)
                        }
                        
                        repository.insertUser(
                            User(
                                id = 0, // Auto-generate
                                name = obj.getString("name"),
                                username = username,
                                role = obj.getString("role"),
                                pin = pin,
                                salt = salt,
                                mustChangePin = obj.optBoolean("mustChangePin", false),
                                permissionDashboard = obj.optBoolean("permissionDashboard", true),
                                permissionCashier = obj.optBoolean("permissionCashier", true),
                                permissionServices = obj.optBoolean("permissionServices", true),
                                permissionInventory = obj.optBoolean("permissionInventory", true),
                                permissionCustomers = obj.optBoolean("permissionCustomers", true),
                                permissionUsers = obj.optBoolean("permissionUsers", true),
                                permissionSettings = obj.optBoolean("permissionSettings", obj.optString("role") == "Admin"),
                                isActive = obj.optBoolean("isActive", true),
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }

            // 7. Employee, Attendance, Requests & Payroll Data
            if (restoreEmployeeData) {
                val refreshedTechs = repository.allTechnicians.first()
                suspend fun resolveImportedTechId(oldTechId: Int, techName: String, userEmail: String): Int? {
                    techMap[oldTechId]?.let { return it }
                    val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
                    if (cleanEmail.isNotBlank()) {
                        refreshedTechs.firstOrNull { it.userEmail.equals(cleanEmail, ignoreCase = true) }?.let { return it.id }
                    }
                    if (techName.isNotBlank()) {
                        refreshedTechs.firstOrNull { it.name.equals(techName, ignoreCase = true) }?.let { return it.id }
                    }
                    return refreshedTechs.firstOrNull { it.id == oldTechId }?.id
                }

                if (root.has("payroll_config")) {
                    val cObj = root.getJSONObject("payroll_config")
                    val remoteUpdatedAt = cObj.optLong("updatedAt", 0L)
                    val existingCfg = repository.getPayrollConfigOnce()
                    if (existingCfg == null || remoteUpdatedAt > existingCfg.updatedAt) {
                        repository.insertPayrollConfig(
                            PayrollConfig(
                                id = 1,
                                workStartHour = cObj.optInt("workStartHour", EmployeePayrollCalculator.DEFAULT_WORK_START_HOUR),
                                workStartMinute = cObj.optInt("workStartMinute", EmployeePayrollCalculator.DEFAULT_WORK_START_MINUTE),
                                lateToleranceMinutes = cObj.optInt("lateToleranceMinutes", EmployeePayrollCalculator.DEFAULT_TOLERANCE_MINUTES),
                                pointValue = cObj.optDouble("pointValue", EmployeePayrollCalculator.DEFAULT_POINT_VALUE),
                                targetPoints = cObj.optInt("targetPoints", EmployeePayrollCalculator.DEFAULT_TARGET_POINTS),
                                targetBonusAmount = cObj.optDouble("targetBonusAmount", EmployeePayrollCalculator.DEFAULT_TARGET_BONUS),
                                pointsLow = cObj.optInt("pointsLow", EmployeePayrollCalculator.DEFAULT_POINTS_LOW),
                                pointsMedium = cObj.optInt("pointsMedium", EmployeePayrollCalculator.DEFAULT_POINTS_MEDIUM),
                                pointsHigh = cObj.optInt("pointsHigh", EmployeePayrollCalculator.DEFAULT_POINTS_HIGH),
                                updatedAt = remoteUpdatedAt
                            )
                        )
                    }
                }

                if (root.has("employee_attendances")) {
                    val arr = root.getJSONArray("employee_attendances")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val oldTechId = obj.optInt("technicianId", 0)
                        val techName = obj.optString("technicianName", "Karyawan")
                        val email = obj.optString("userEmail", "")
                        val resolvedTechId = resolveImportedTechId(oldTechId, techName, email) ?: continue
                        val dateKey = obj.optString("dateKey", "")
                        if (dateKey.isBlank()) continue
                        val code = obj.optString("attendanceCode", "").ifBlank {
                            EmployeePayrollCalculator.buildAttendanceCode(
                                EmployeePayrollCalculator.identityKey(email, techName),
                                dateKey
                            )
                        }
                        val existingByDay = repository.getAttendanceForTechnicianAndDate(resolvedTechId, dateKey)
                        val existingByCode = repository.getAttendanceByCode(code)
                        if (existingByDay == null && existingByCode == null) {
                            val checkInAt = obj.optLong("checkInAt", System.currentTimeMillis())
                            repository.insertAttendanceIfAbsent(
                                EmployeeAttendance(
                                    id = 0,
                                    attendanceCode = code,
                                    technicianId = resolvedTechId,
                                    technicianName = techName,
                                    userEmail = email,
                                    dateKey = dateKey,
                                    weekCode = obj.optString("weekCode", EmployeePayrollCalculator.getWorkWeekBounds(checkInAt).weekCode),
                                    checkInAt = checkInAt,
                                    checkOutAt = obj.optLong("checkOutAt", -1L).let { if (it <= 0L) null else it },
                                    isLate = obj.optBoolean("isLate", false),
                                    lateMinutes = obj.optInt("lateMinutes", 0),
                                    status = obj.optString("status", EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT),
                                    notes = obj.optString("notes", ""),
                                    updatedAt = obj.optLong("updatedAt", checkInAt)
                                )
                            )
                        }
                    }
                }

                if (root.has("employee_requests")) {
                    val arr = root.getJSONArray("employee_requests")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val oldTechId = obj.optInt("technicianId", 0)
                        val techName = obj.optString("technicianName", "Karyawan")
                        val email = obj.optString("userEmail", "")
                        val resolvedTechId = resolveImportedTechId(oldTechId, techName, email) ?: continue
                        val reqCode = obj.optString("requestCode", "")
                        if (reqCode.isBlank()) continue
                        val existingReq = repository.getEmployeeRequestByCode(reqCode)
                        val reqUpdatedAt = obj.optLong("updatedAt", 0L)
                        if (existingReq == null || reqUpdatedAt > existingReq.updatedAt) {
                            repository.insertEmployeeRequest(
                                EmployeeRequest(
                                    id = existingReq?.id ?: 0,
                                    requestCode = reqCode,
                                    technicianId = resolvedTechId,
                                    technicianName = techName,
                                    userEmail = email,
                                    type = obj.optString("type", EmployeePayrollCalculator.REQUEST_TYPE_LEAVE),
                                    status = obj.optString("status", EmployeePayrollCalculator.REQUEST_STATUS_PENDING),
                                    startDateKey = obj.optString("startDateKey", ""),
                                    endDateKey = obj.optString("endDateKey", ""),
                                    isPaidLeave = obj.optBoolean("isPaidLeave", false),
                                    requestedAmount = obj.optDouble("requestedAmount", 0.0),
                                    approvedWeeklyDeduction = obj.optDouble("approvedWeeklyDeduction", 0.0),
                                    remainingAmount = obj.optDouble("remainingAmount", 0.0),
                                    reason = obj.optString("reason", ""),
                                    adminNote = obj.optString("adminNote", ""),
                                    reviewedBy = obj.optString("reviewedBy", "").ifBlank { null },
                                    reviewedAt = obj.optLong("reviewedAt", -1L).let { if (it <= 0L) null else it },
                                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                    updatedAt = reqUpdatedAt,
                                    subType = obj.optString("subType", ""),
                                    targetDateKey = obj.optString("targetDateKey", ""),
                                    proposedCheckInAt = obj.optLong("proposedCheckInAt", -1L).let { if (it <= 0L) null else it },
                                    proposedCheckOutAt = obj.optLong("proposedCheckOutAt", -1L).let { if (it <= 0L) null else it },
                                    proposedAttendanceStatus = obj.optString("proposedAttendanceStatus", ""),
                                    targetRepairId = obj.optInt("targetRepairId", -1).let { if (it <= 0) null else it },
                                    proposedPoints = obj.optInt("proposedPoints", -1).let { if (it < 0) null else it },
                                    proposedWeekCode = obj.optString("proposedWeekCode", "")
                                )
                            )
                        }
                    }
                }

                if (root.has("employee_announcements")) {
                    val arr = root.getJSONArray("employee_announcements")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val code = obj.optString("announcementCode", "")
                        if (code.isBlank()) continue
                        val existing = repository.getEmployeeAnnouncementByCode(code)
                        val updatedAt = obj.optLong("updatedAt", 0L)
                        if (existing == null || updatedAt > existing.updatedAt) {
                            repository.insertEmployeeAnnouncement(
                                EmployeeAnnouncement(
                                    id = existing?.id ?: 0,
                                    announcementCode = code,
                                    title = obj.optString("title", ""),
                                    message = obj.optString("message", ""),
                                    isPinned = obj.optBoolean("isPinned", false),
                                    createdBy = obj.optString("createdBy", "Admin"),
                                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                    updatedAt = updatedAt
                                )
                            )
                        }
                    }
                }

                if (root.has("weekly_payrolls")) {
                    val arr = root.getJSONArray("weekly_payrolls")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val oldTechId = obj.optInt("technicianId", 0)
                        val techName = obj.optString("technicianName", "Karyawan")
                        val email = obj.optString("userEmail", "")
                        val resolvedTechId = resolveImportedTechId(oldTechId, techName, email) ?: continue
                        val payCode = obj.optString("payrollCode", "")
                        val weekCode = obj.optString("weekCode", "")
                        if (payCode.isBlank() || weekCode.isBlank()) continue
                        val existingPay = repository.getWeeklyPayrollByCode(payCode)
                        val remoteStatus = obj.optString("status", EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED)
                        val remoteUpdatedAt = obj.optLong("updatedAt", 0L)
                        if (EmployeePayrollCalculator.shouldAcceptRemotePayroll(existingPay, remoteStatus, remoteUpdatedAt)) {
                            repository.insertWeeklyPayroll(
                                WeeklyPayrollRecord(
                                    id = existingPay?.id ?: 0,
                                    payrollCode = payCode,
                                    weekCode = weekCode,
                                    weekStartMillis = obj.optLong("weekStartMillis", 0L),
                                    weekEndMillis = obj.optLong("weekEndMillis", 0L),
                                    technicianId = resolvedTechId,
                                    technicianName = techName,
                                    userEmail = email,
                                    snapshotDailyRate = obj.optDouble("snapshotDailyRate", 0.0),
                                    snapshotPointValue = obj.optDouble("snapshotPointValue", EmployeePayrollCalculator.DEFAULT_POINT_VALUE),
                                    snapshotTargetPoints = obj.optInt("snapshotTargetPoints", EmployeePayrollCalculator.DEFAULT_TARGET_POINTS),
                                    snapshotTargetBonus = obj.optDouble("snapshotTargetBonus", EmployeePayrollCalculator.DEFAULT_TARGET_BONUS),
                                    presentDays = obj.optInt("presentDays", 0),
                                    lateDays = obj.optInt("lateDays", 0),
                                    paidLeaveDays = obj.optInt("paidLeaveDays", 0),
                                    unpaidLeaveDays = obj.optInt("unpaidLeaveDays", 0),
                                    absentDays = obj.optInt("absentDays", 0),
                                    totalPoints = obj.optInt("totalPoints", 0),
                                    completedServicesCount = obj.optInt("completedServicesCount", 0),
                                    baseSalary = obj.optDouble("baseSalary", 0.0),
                                    pointBonus = obj.optDouble("pointBonus", 0.0),
                                    targetBonus = obj.optDouble("targetBonus", 0.0),
                                    kasbonDeduction = obj.optDouble("kasbonDeduction", 0.0),
                                    totalPay = obj.optDouble("totalPay", 0.0),
                                    status = remoteStatus,
                                    kasbonDeductionsJson = obj.optString("kasbonDeductionsJson", "[]"),
                                    notes = obj.optString("notes", ""),
                                    closedBy = obj.optString("closedBy", "Admin"),
                                    closedAt = obj.optLong("closedAt", 0L),
                                    paidBy = obj.optString("paidBy", "").ifBlank { null },
                                    paidAt = obj.optLong("paidAt", -1L).let { if (it <= 0L) null else it },
                                    updatedAt = remoteUpdatedAt
                                )
                            )
                        }
                    }
                }

                if (root.has("point_adjustments")) {
                    val arr = root.getJSONArray("point_adjustments")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val oldRepairId = obj.optInt("repairId", 0)
                        val resolvedRepairId = repairMap[oldRepairId] ?: oldRepairId
                        val oldTechId = obj.optInt("technicianId", 0)
                        val resolvedTechId = resolveImportedTechId(oldTechId, "", "") ?: oldTechId
                        val deltaPoints = obj.optInt("deltaPoints", 0)
                        val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        val updatedAt = obj.optLong("updatedAt", createdAt)
                        if (resolvedRepairId <= 0 || resolvedTechId <= 0 || deltaPoints == 0) continue
                        val existingPa = repository.getPointAdjustmentByCreatedAtAndRepair(createdAt, resolvedRepairId)
                        if (existingPa == null || updatedAt > existingPa.updatedAt) {
                            repository.insertPointAdjustment(
                                PointAdjustment(
                                    id = existingPa?.id ?: 0,
                                    repairId = resolvedRepairId,
                                    technicianId = resolvedTechId,
                                    deltaPoints = deltaPoints,
                                    reason = obj.optString("reason", ""),
                                    createdBy = obj.optString("createdBy", "Admin"),
                                    createdAt = createdAt,
                                    updatedAt = updatedAt
                                )
                            )
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun resetDatabase(
        resetRepairs: Boolean,
        resetCustomers: Boolean,
        resetParts: Boolean,
        resetTransactions: Boolean,
        resetTechnicians: Boolean,
        resetUsers: Boolean
    ): Result<Int> {
        var totalCloudDeleted = 0
        val errors = mutableListOf<String>()

        if (resetRepairs) {
            val local = repository.allRepairs.first()
            local.forEach { repository.deleteRepairRecord(it) }
            firestoreSyncManager.clearCollectionOnCloud("repairs", local.map { firestoreSyncManager.repairDocId(it) })
                .onSuccess { totalCloudDeleted += it }
                .onFailure { errors.add(it.localizedMessage ?: "repairs") }
        }
        if (resetCustomers) {
            val local = repository.allCustomers.first()
            local.forEach { repository.deleteCustomer(it) }
            firestoreSyncManager.clearCollectionOnCloud("customers", local.map { firestoreSyncManager.custDocId(it) })
                .onSuccess { totalCloudDeleted += it }
                .onFailure { errors.add(it.localizedMessage ?: "customers") }
        }
        if (resetParts) {
            val local = repository.allSpareParts.first()
            local.forEach { repository.deleteSparePart(it) }
            firestoreSyncManager.clearCollectionOnCloud("spare_parts", local.map { firestoreSyncManager.partDocId(it) })
                .onSuccess { totalCloudDeleted += it }
                .onFailure { errors.add(it.localizedMessage ?: "spare_parts") }
        }
        if (resetTransactions) {
            val local = repository.allTransactions.first()
            local.forEach { repository.deleteTransaction(it) }
            firestoreSyncManager.clearCollectionOnCloud("transactions", local.map { firestoreSyncManager.txDocId(it) })
                .onSuccess { totalCloudDeleted += it }
                .onFailure { errors.add(it.localizedMessage ?: "transactions") }
        }
        if (resetTechnicians) {
            val local = repository.allTechnicians.first()
            local.forEach { repository.deleteTechnician(it) }
            firestoreSyncManager.clearCollectionOnCloud("technicians", local.map { firestoreSyncManager.techDocId(it) })
                .onSuccess { totalCloudDeleted += it }
                .onFailure { errors.add(it.localizedMessage ?: "technicians") }
        }
        if (resetUsers) {
            val currentU = currentUser.value
            repository.allUsers.first().forEach { u ->
                if (currentU == null || u.id != currentU.id) {
                    repository.deleteUser(u)
                }
            }
        }

        return if (errors.isEmpty()) {
            Result.success(totalCloudDeleted)
        } else {
            Result.failure(Exception(errors.first()))
        }
    }

    // CSV Export methods
    fun exportCustomersCsv(): String {
        return CsvHelper.exportCustomers(customers.value)
    }

    fun exportSparePartsCsv(): String {
        return CsvHelper.exportSpareParts(spareParts.value)
    }

    fun exportRepairRecordsCsv(): String {
        return CsvHelper.exportRepairRecords(repairs.value)
    }

    fun exportTransactionsCsv(): String {
        return CsvHelper.exportTransactions(transactions.value)
    }

    // CSV Import methods
    suspend fun importCustomersCsv(csvContent: String): Boolean {
        return try {
            val list = CsvHelper.importCustomers(csvContent)
            list.forEach {
                repository.insertCustomer(it)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun importSparePartsCsv(csvContent: String): Boolean {
        return try {
            val list = CsvHelper.importSpareParts(csvContent)
            list.forEach {
                repository.insertSparePart(it)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun importRepairRecordsCsv(csvContent: String): Boolean {
        return try {
            val list = CsvHelper.importRepairRecords(csvContent)
            list.forEach {
                repository.insertRepairRecord(it)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun importTransactionsCsv(csvContent: String): Boolean {
        return try {
            val list = CsvHelper.importTransactions(csvContent)
            list.forEach {
                repository.insertTransaction(it)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // === GitHub Auto Backup (Harian Terjadwal) ===

    private fun initialAutoBackupState(config: GitHubBackupConfig): AutoBackupUiState {
        val phase = when {
            !config.enabled -> AutoBackupPhase.DISABLED
            !config.isValid() -> AutoBackupPhase.NOT_CONFIGURED
            else -> AutoBackupPhase.IDLE
        }
        val nextAt = if (config.enabled && config.isValid()) config.nextScheduledRunMillis() else 0L
        return AutoBackupUiState(
            phase = phase,
            lastBackupAt = config.lastBackupAt,
            lastBackupSummary = config.lastBackupSummary,
            nextBackupAt = nextAt
        )
    }

    fun refreshGitHubBackupStatus() {
        val reloaded = gitHubBackupManager.loadConfig()
        _gitHubBackupConfig.value = reloaded
        if (activeBackupJob?.isActive == true) return
        val nextAt = com.example.util.DailyGitHubBackupScheduler.scheduleOrCancel(getApplication())
        val phase = when {
            !reloaded.enabled -> AutoBackupPhase.DISABLED
            !reloaded.isValid() -> AutoBackupPhase.NOT_CONFIGURED
            _autoBackupUiState.value.phase == AutoBackupPhase.SUCCESS -> AutoBackupPhase.SUCCESS
            _autoBackupUiState.value.phase == AutoBackupPhase.ERROR -> AutoBackupPhase.ERROR
            else -> AutoBackupPhase.IDLE
        }
        _autoBackupUiState.value = _autoBackupUiState.value.copy(
            phase = phase,
            lastBackupAt = reloaded.lastBackupAt,
            lastBackupSummary = reloaded.lastBackupSummary,
            nextBackupAt = nextAt
        )
    }

    private suspend fun attachDatabaseAutoBackupObserver() {
        if (dbInvalidationObserver != null) return
        val observer = object : InvalidationTracker.Observer(TRACKED_TABLES) {
            override fun onInvalidated(tables: Set<String>) {
                onDatabaseTablesChanged(tables)
            }
        }
        dbInvalidationObserver = observer
        withContext(Dispatchers.IO) {
            AppDatabase.getDatabase(getApplication()).invalidationTracker.addObserver(observer)
        }
    }

    private fun onDatabaseTablesChanged(tables: Set<String>) {
        if (tables.contains("repair_records")) {
            scheduleTrackingAutoSync()
        }
    }

    fun updateGitHubBackupConfig(
        enabled: Boolean = _gitHubBackupConfig.value.enabled,
        token: String = _gitHubBackupConfig.value.token,
        repository: String = _gitHubBackupConfig.value.repository,
        branch: String = _gitHubBackupConfig.value.branch,
        filePath: String = _gitHubBackupConfig.value.filePath,
        scheduleHour: Int = _gitHubBackupConfig.value.scheduleHour,
        scheduleMinute: Int = _gitHubBackupConfig.value.scheduleMinute
    ) {
        val prev = _gitHubBackupConfig.value
        val clampedHour = scheduleHour.coerceIn(0, 23)
        val clampedMinute = scheduleMinute.coerceIn(0, 59)
        val timeChanged = clampedHour != prev.scheduleHour || clampedMinute != prev.scheduleMinute
        val candidate = prev.copy(
            enabled = enabled,
            token = token,
            repository = repository,
            branch = branch,
            filePath = filePath,
            scheduleHour = clampedHour,
            scheduleMinute = clampedMinute
        )
        // Jika pengguna mengubah jam jadwal ke waktu yang masih akan datang hari ini, izinkan berjalan hari ini
        val now = System.currentTimeMillis()
        val updated = if (timeChanged && candidate.todayScheduleMillis(now) > now) {
            candidate.copy(lastScheduledDate = "")
        } else {
            candidate
        }
        _gitHubBackupConfig.value = updated
        gitHubBackupManager.saveConfig(updated)
        autoBackupDebounceJob?.cancel()
        synchronized(pendingChangedTables) { pendingChangedTables.clear() }

        val nextAt = com.example.util.DailyGitHubBackupScheduler.scheduleOrCancel(getApplication())

        if (!updated.enabled) {
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                phase = AutoBackupPhase.DISABLED,
                remainingSeconds = 0,
                changedTables = emptySet(),
                nextBackupAt = 0L
            )
        } else if (!updated.isValid()) {
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                phase = AutoBackupPhase.NOT_CONFIGURED,
                remainingSeconds = 0,
                nextBackupAt = 0L
            )
        } else if (activeBackupJob?.isActive != true) {
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                phase = AutoBackupPhase.IDLE,
                remainingSeconds = 0,
                nextBackupAt = nextAt,
                lastError = null
            )
        }
    }

    fun cancelPendingGitHubBackup() {
        autoBackupDebounceJob?.cancel()
        synchronized(pendingChangedTables) { pendingChangedTables.clear() }
        refreshGitHubBackupStatus()
    }

    fun triggerGitHubBackupNow(
        reason: String = "Backup Manual",
        onComplete: ((Result<GitHubBackupResult>) -> Unit)? = null
    ) {
        autoBackupDebounceJob?.cancel()
        synchronized(pendingChangedTables) { pendingChangedTables.clear() }
        if (activeBackupJob?.isActive == true) {
            onComplete?.invoke(Result.failure(Exception("Proses backup sedang berjalan.")))
            return
        }
        viewModelScope.launch {
            val res = executeGitHubBackup(reason = reason, isAuto = false, markScheduledDay = false)
            onComplete?.invoke(res)
        }
    }

    private suspend fun executeGitHubBackup(
        reason: String,
        isAuto: Boolean,
        markScheduledDay: Boolean = false
    ): Result<GitHubBackupResult> {
        val config = _gitHubBackupConfig.value
        if (!config.isValid()) {
            val err = Exception("Token GitHub dan Repository (owner/repo) belum lengkap.")
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                phase = AutoBackupPhase.NOT_CONFIGURED,
                remainingSeconds = 0,
                nextBackupAt = 0L,
                lastError = err.message
            )
            return Result.failure(err)
        }

        val job = viewModelScope.launch {
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                phase = AutoBackupPhase.BACKING_UP,
                remainingSeconds = 0,
                lastError = null
            )
        }
        job.join()

        var finalResult: Result<GitHubBackupResult> = Result.failure(Exception("Unknown error"))
        val uploadJob = viewModelScope.launch(Dispatchers.IO) {
            val res = gitHubBackupManager.performDatabaseSnapshotBackup(
                reason = reason,
                configOverride = config,
                markScheduledDay = markScheduledDay
            )
            finalResult = res
            val nextAt = com.example.util.DailyGitHubBackupScheduler.scheduleOrCancel(getApplication())

            withContext(Dispatchers.Main) {
                if (res.isSuccess) {
                    val info = res.getOrNull()!!
                    val reloaded = gitHubBackupManager.loadConfig()
                    _gitHubBackupConfig.value = reloaded
                    _autoBackupUiState.value = _autoBackupUiState.value.copy(
                        phase = AutoBackupPhase.SUCCESS,
                        remainingSeconds = 0,
                        changedTables = emptySet(),
                        lastBackupAt = info.timestamp,
                        lastBackupSummary = reloaded.lastBackupSummary,
                        nextBackupAt = nextAt,
                        lastError = null
                    )
                    if (isAuto) {
                        Toast.makeText(
                            getApplication(),
                            "Backup harian GitHub berhasil (${info.commitSha})",
                            Toast.LENGTH_SHORT
                        ).show()
                        AppNotificationHelper.showBackupNotification(
                            context = getApplication(),
                            success = true,
                            detail = "Database berhasil dicadangkan ke GitHub (${info.commitSha})."
                        )
                    }
                } else {
                    val errMsg = res.exceptionOrNull()?.localizedMessage ?: "Gagal upload ke GitHub"
                    _autoBackupUiState.value = _autoBackupUiState.value.copy(
                        phase = AutoBackupPhase.ERROR,
                        remainingSeconds = 0,
                        nextBackupAt = nextAt,
                        lastError = errMsg
                    )
                    if (isAuto) {
                        Toast.makeText(
                            getApplication(),
                            "Backup harian GitHub gagal: $errMsg",
                            Toast.LENGTH_LONG
                        ).show()
                        AppNotificationHelper.showBackupNotification(
                            context = getApplication(),
                            success = false,
                            detail = "Gagal backup harian: $errMsg"
                        )
                    }
                }
            }
        }
        activeBackupJob = uploadJob
        uploadJob.join()
        return finalResult
    }

    suspend fun testGitHubBackupConnection(): Result<GitHubRepoInfo> {
        return gitHubBackupManager.testConnection(_gitHubBackupConfig.value)
    }

    suspend fun restoreDatabaseFromGitHub(): Result<Boolean> {
        val downloadResult = gitHubBackupManager.downloadDatabaseBackup(_gitHubBackupConfig.value)
        return if (downloadResult.isSuccess) {
            val bytes = downloadResult.getOrNull()!!
            val restored = withContext(Dispatchers.IO) {
                restoreDatabaseFile(ByteArrayInputStream(bytes))
            }
            if (restored) {
                Result.success(true)
            } else {
                Result.failure(Exception("Gagal menulis file database hasil unduhan GitHub."))
            }
        } else {
            Result.failure(downloadResult.exceptionOrNull() ?: Exception("Gagal mengunduh dari GitHub."))
        }
    }

    override fun onCleared() {
        super.onCleared()
        firestoreSyncManager.stopRealtimeSync()
        trackingAutoSyncJob?.cancel()
        autoBackupDebounceJob?.cancel()
        dbInvalidationObserver?.let { obs ->
            try {
                AppDatabase.getDatabase(getApplication()).invalidationTracker.removeObserver(obs)
            } catch (_: Exception) {
            }
        }
        dbInvalidationObserver = null
    }
}

package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.domain.model.RepairStatus
import com.example.domain.CheckoutUseCase
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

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

    init {
        viewModelScope.launch {
            // Seed Technicians, Customers, etc., if completely empty and not yet seeded
            val hasSeeded = prefs.getBoolean("has_seeded_sample_data", false)
            if (!hasSeeded) {
                repository.allTechnicians.first().let { list ->
                    if (list.isEmpty()) {
                        seedSampleData()
                    }
                }
                prefs.edit().putBoolean("has_seeded_sample_data", true).apply()
            }
            
            // Always ensure we have default Admin and Cashier users if none exist
            repository.allUsers.first().let { list ->
                if (list.isEmpty()) {
                    val adminSalt = com.example.util.PinHasher.generateSalt()
                    val adminHashed = com.example.util.PinHasher.hash("1234", adminSalt)
                    repository.insertUser(
                        User(
                            name = "Administrator",
                            username = "admin",
                            role = "Admin",
                            pin = adminHashed,
                            salt = adminSalt,
                            mustChangePin = true,
                            permissionDashboard = true,
                            permissionCashier = true,
                            permissionServices = true,
                            permissionInventory = true,
                            permissionCustomers = true,
                            permissionUsers = true,
                            permissionSettings = true
                        )
                    )
                    val cashierSalt = com.example.util.PinHasher.generateSalt()
                    val cashierHashed = com.example.util.PinHasher.hash("1111", cashierSalt)
                    repository.insertUser(
                        User(
                            name = "Kasir Utama",
                            username = "kasir",
                            role = "Kasir",
                            pin = cashierHashed,
                            salt = cashierSalt,
                            mustChangePin = true,
                            permissionDashboard = false,
                            permissionCashier = true,
                            permissionServices = true,
                            permissionInventory = false,
                            permissionCustomers = true,
                            permissionUsers = false,
                            permissionSettings = false
                        )
                    )
                }
            }

            // Auto-login default user on startup has been removed to fulfill the requirement that
            // the login screen should be the default first page shown.
            currentUser.value = null
        }
    }

    // === Observables ===
    val users: StateFlow<List<User>> = repository.allUsers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentUser = MutableStateFlow<User?>(null)
    val isSessionLocked = MutableStateFlow(false)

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
                notes = notes
            )
            repository.insertPreOrder(order)
        }
    }

    fun deletePreOrder(order: PreOrder) {
        viewModelScope.launch {
            repository.deletePreOrder(order)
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
                notes = notes
            )
            repository.insertRequestedItem(item)
        }
    }

    fun deleteRequestedItem(item: RequestedItem) {
        viewModelScope.launch {
            repository.deleteRequestedItem(item)
        }
    }

    fun saveCustomer(id: Int, name: String, phone: String, email: String, address: String, loyaltyPoints: Int) {
        viewModelScope.launch {
            val customer = Customer(
                id = if (id == 0) 0 else id,
                name = name,
                phone = phone,
                email = email,
                address = address,
                loyaltyPoints = loyaltyPoints
            )
            repository.insertCustomer(customer)
        }
    }

    suspend fun insertCustomerAndGetId(name: String, phone: String): Int {
        val customer = Customer(
            name = name,
            phone = phone
        )
        return repository.insertCustomer(customer).toInt()
    }

    fun deleteCustomer(customer: Customer) {
        viewModelScope.launch {
            repository.deleteCustomer(customer)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_PELANGGAN",
                    details = "Menghapus pelanggan: ${customer.name} (Phone: ${customer.phone})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
        }
    }

    fun saveTechnician(id: Int, name: String, phone: String, isAvailable: Boolean) {
        viewModelScope.launch {
            val tech = Technician(
                id = if (id == 0) 0 else id,
                name = name,
                phone = phone,
                isAvailable = isAvailable
            )
            repository.insertTechnician(tech)
        }
    }

    fun deleteTechnician(tech: Technician) {
        viewModelScope.launch {
            repository.deleteTechnician(tech)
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
            val existing = if (id != 0) repository.getSparePartById(id) else null
            val part = SparePart(
                id = if (id == 0) 0 else id,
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
            repository.insertSparePart(part)
        }
    }

    fun toggleShoppingSelection(part: SparePart) {
        viewModelScope.launch {
            val updated = part.copy(isShoppingSelected = !part.isShoppingSelected)
            repository.insertSparePart(updated)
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
        }
    }

    fun clearAllShoppingSelections() {
        viewModelScope.launch {
            val parts = repository.allSpareParts.first()
            parts.forEach { part ->
                if (part.isShoppingSelected) {
                    repository.insertSparePart(part.copy(isShoppingSelected = false))
                }
            }
        }
    }

    fun deleteSparePart(part: SparePart) {
        viewModelScope.launch {
            repository.deleteSparePart(part)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_SPAREPART",
                    details = "Menghapus sparepart: ${part.name} (SKU: ${part.sku}, Stok: ${part.stock})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
        }
    }

    fun saveRepairRecord(
        id: Int,
        customerId: Int,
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
        pointsReward: Int? = null
    ) {
        viewModelScope.launch {
            val currentRepair = if (id != 0) repository.getRepairById(id) else null
            
            val repair = RepairRecord(
                id = if (id == 0) 0 else id,
                customerId = customerId,
                customerName = customerName,
                customerPhone = customerPhone,
                deviceModel = deviceModel,
                serialOrImei = serialOrImei,
                damageDescription = damageDescription,
                status = status,
                technicianId = technicianId,
                technicianName = technicianName,
                serviceFee = serviceFee,
                usedPartsJson = usedPartsJson,
                totalPrice = totalPrice,
                difficulty = difficulty,
                notes = notes,
                estimatedCost = if (id != 0 && estimatedCost == null) (currentRepair?.estimatedCost) else estimatedCost,
                downPayment = if (id != 0 && downPayment == null) (currentRepair?.downPayment) else downPayment,
                estimatedCompletionTime = if (id != 0 && estimatedCompletionTime.isEmpty()) (currentRepair?.estimatedCompletionTime ?: "") else estimatedCompletionTime,
                createdByUser = if (id != 0 && createdByUser.isEmpty()) (currentRepair?.createdByUser ?: "") else if (createdByUser.isEmpty() && currentRepair != null) currentRepair.createdByUser else createdByUser,
                pointsReward = if (id != 0 && pointsReward == null) (currentRepair?.pointsReward) else pointsReward,
                createdAt = currentRepair?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                completedAt = if (status == RepairStatus.SELESAI || status == RepairStatus.DIAMBIL) System.currentTimeMillis() else currentRepair?.completedAt,
                warrantyDays = currentRepair?.warrantyDays ?: 0
            )
            
            val newId = repository.insertRepairRecord(repair)
        }
    }

    suspend fun saveRepairRecordAndGet(
        id: Int,
        customerId: Int,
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
        pointsReward: Int? = null
    ): RepairRecord {
        val currentRepair = if (id != 0) repository.getRepairById(id) else null
        
        val repair = RepairRecord(
            id = if (id == 0) 0 else id,
            customerId = customerId,
            customerName = customerName,
            customerPhone = customerPhone,
            deviceModel = deviceModel,
            serialOrImei = serialOrImei,
            damageDescription = damageDescription,
            status = status,
            technicianId = technicianId,
            technicianName = technicianName,
            serviceFee = serviceFee,
            usedPartsJson = usedPartsJson,
            totalPrice = totalPrice,
            difficulty = difficulty,
            notes = notes,
            estimatedCost = if (id != 0 && estimatedCost == null) (currentRepair?.estimatedCost) else estimatedCost,
            downPayment = if (id != 0 && downPayment == null) (currentRepair?.downPayment) else downPayment,
            estimatedCompletionTime = if (id != 0 && estimatedCompletionTime.isEmpty()) (currentRepair?.estimatedCompletionTime ?: "") else estimatedCompletionTime,
            createdByUser = if (id != 0 && createdByUser.isEmpty()) (currentRepair?.createdByUser ?: "") else if (createdByUser.isEmpty() && currentRepair != null) currentRepair.createdByUser else createdByUser,
            pointsReward = if (id != 0 && pointsReward == null) (currentRepair?.pointsReward) else pointsReward,
            createdAt = currentRepair?.createdAt ?: System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            completedAt = if (status == RepairStatus.SELESAI || status == RepairStatus.DIAMBIL) System.currentTimeMillis() else currentRepair?.completedAt,
            warrantyDays = currentRepair?.warrantyDays ?: 0
        )
        
        val newId = repository.insertRepairRecord(repair)
        
        return repair.copy(id = newId.toInt())
    }

    fun deleteRepair(repair: RepairRecord) {
        viewModelScope.launch {
            repository.deleteRepairRecord(repair)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_REPAIR",
                    details = "Menghapus riwayat servis: ID ${repair.id} (${repair.deviceModel} - Pelanggan: ${repair.customerName})",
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
            repository.insertTransaction(updated)
            
            // Restore sold items stock
            try {
                val array = org.json.JSONArray(transaction.itemsJson)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val partId = obj.optInt("partId", 0)
                    val qty = obj.optInt("qty", 0)
                    if (partId > 0 && qty > 0) {
                        repository.addStock(partId, qty)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Deduct loyalty points
            if (transaction.customerId != null && transaction.customerId != 0) {
                try {
                    val pointsToDeduct = (transaction.grandTotal / 10000).toInt()
                    if (pointsToDeduct > 0) {
                        val customer = repository.getCustomerById(transaction.customerId)
                        if (customer != null) {
                            val newPoints = (customer.loyaltyPoints - pointsToDeduct).coerceAtLeast(0)
                            repository.insertCustomer(customer.copy(loyaltyPoints = newPoints))
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            // Revert RepairRecord status back to SELESAI
            if (transaction.repairRecordId != null && transaction.repairRecordId != 0) {
                try {
                    val repair = repository.getRepairById(transaction.repairRecordId)
                    if (repair != null && repair.status == RepairStatus.DIAMBIL) {
                        val restoredRepair = repair.copy(
                            status = RepairStatus.SELESAI,
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.insertRepairRecord(restoredRepair)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.insertTransaction(transaction)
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
        warrantyDays: Int = 0,
        customTimestamp: Long? = null,
        paymentStatus: PaymentStatus = PaymentStatus.LUNAS,
        cartItems: List<Pair<Int, Int>> = emptyList(),
        createdBy: String? = null
    ): Transaction {
        val resolvedCreator = createdBy ?: if (currentUser.value?.role == "Admin") "Admin" else "Karyawan"
        return checkoutUseCase.execute(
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
            warrantyDays = warrantyDays,
            customTimestamp = customTimestamp,
            paymentStatus = paymentStatus,
            cartItems = cartItems,
            createdBy = resolvedCreator
        )
    }

    // === Seed Sample Data ===
    private suspend fun seedSampleData() {
        // Sample Customers
        repository.insertCustomer(Customer(name = "Andi Wijaya", phone = "628123456789", address = "Jl. Merdeka No. 10", loyaltyPoints = 15))
        repository.insertCustomer(Customer(name = "Siti Rahma", phone = "628987654321", address = "Jl. Sudirman No. 25", loyaltyPoints = 25))
        repository.insertCustomer(Customer(name = "Budi Santoso", phone = "628111222333", address = "Jl. Diponegoro No. 5", loyaltyPoints = 5))

        // Sample Technicians
        repository.insertTechnician(Technician(name = "Rian Hidayat", phone = "0812334455", isAvailable = true))
        repository.insertTechnician(Technician(name = "Dian Pratama", phone = "0856778899", isAvailable = true))

        // Sample Spare Parts
        repository.insertSparePart(SparePart(name = "LCD Screen iPhone 11", sku = "LCD-IP11", stock = 12, minStock = 3, costPrice = 250000.0, sellPrice = 450000.0, location = "Rak A-2"))
        repository.insertSparePart(SparePart(name = "Battery Samsung S20", sku = "BAT-S20", stock = 2, minStock = 5, costPrice = 120000.0, sellPrice = 220000.0, location = "Rak B-1"))
        repository.insertSparePart(SparePart(name = "Kabel Flex Charger Redmi Note 10", sku = "FLEX-RN10", stock = 15, minStock = 5, costPrice = 15000.0, sellPrice = 45000.0, location = "Rak C-3"))
        repository.insertSparePart(SparePart(name = "Tempered Glass Universal", sku = "TG-UNIV", stock = 50, minStock = 10, costPrice = 5000.0, sellPrice = 20000.0, location = "Rak D-1"))

        // Sample Repair Records
        val partsJson = "[{\"partId\":1,\"name\":\"LCD Screen iPhone 11\",\"qty\":1,\"sellPrice\":450000.0}]"
        repository.insertRepairRecord(
            RepairRecord(
                customerId = 1,
                customerName = "Andi Wijaya",
                customerPhone = "628123456789",
                deviceModel = "iPhone 11",
                serialOrImei = "IMEI-998877",
                damageDescription = "Layar pecah dan bergaris",
                status = RepairStatus.DIKERJAKAN,
                technicianId = 1,
                technicianName = "Rian Hidayat",
                serviceFee = 100000.0,
                usedPartsJson = partsJson,
                totalPrice = 550000.0,
                notes = "LCD pecah parah, frame agak bengkok sedikit"
            )
        )

        repository.insertRepairRecord(
            RepairRecord(
                customerId = 2,
                customerName = "Siti Rahma",
                customerPhone = "628987654321",
                deviceModel = "Samsung S20",
                serialOrImei = "IMEI-112233",
                damageDescription = "Baterai kembung & cepat habis",
                status = RepairStatus.SELESAI,
                technicianId = 2,
                technicianName = "Dian Pratama",
                serviceFee = 75000.0,
                usedPartsJson = "[{\"partId\":2,\"name\":\"Battery Samsung S20\",\"qty\":1,\"sellPrice\":220000.0}]",
                totalPrice = 295000.0,
                notes = "Selesai diuji, baterai awet kembali"
            )
        )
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
                partsListStr = "\nSuku Cadang yang perlu diganti:"
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    partsListStr += "\n- ${obj.getString("name")} (${obj.getInt("qty")}x)"
                }
            }
        } catch (e: Exception) {}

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
    }

    fun sendWhatsAppMessage(context: Context, phone: String, message: String) {
        try {
            var formattedPhone = phone.trim()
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
        permissionSettings: Boolean = true
    ) {
        viewModelScope.launch {
            val existing = if (id != 0) repository.allUsers.first().find { it.id == id } else null
            
            val (finalPin, finalSalt, finalMustChange) = if (existing != null) {
                if (pin != existing.pin && pin.isNotEmpty()) {
                    val newSalt = com.example.util.PinHasher.generateSalt()
                    Triple(com.example.util.PinHasher.hash(pin, newSalt), newSalt, false)
                } else {
                    Triple(existing.pin, existing.salt, existing.mustChangePin)
                }
            } else {
                val newSalt = com.example.util.PinHasher.generateSalt()
                Triple(com.example.util.PinHasher.hash(pin, newSalt), newSalt, true)
            }

            val user = User(
                id = id,
                name = name,
                username = username,
                role = role,
                pin = finalPin,
                salt = finalSalt,
                mustChangePin = finalMustChange,
                permissionDashboard = permissionDashboard,
                permissionCashier = permissionCashier,
                permissionServices = permissionServices,
                permissionInventory = permissionInventory,
                permissionCustomers = permissionCustomers,
                permissionUsers = permissionUsers,
                permissionSettings = permissionSettings
            )
            repository.insertUser(user)
        }
    }

    fun deleteUser(user: User) {
        viewModelScope.launch {
            repository.deleteUser(user)
            repository.insertAuditLog(
                AuditLog(
                    action = "HAPUS_USER",
                    details = "Menghapus pengguna sistem: ${user.name} (Username: ${user.username}, Role: ${user.role})",
                    performedBy = currentUser.value?.name ?: "System"
                )
            )
            // If logged out the deleted user, clear current session
            if (currentUser.value?.id == user.id) {
                currentUser.value = null
            }
        }
    }

    fun selectUserAndAuthorize(user: User, pin: String): Boolean {
        val isMatch = if (user.salt.isEmpty()) {
            user.pin == pin
        } else {
            com.example.util.PinHasher.hash(pin, user.salt) == user.pin
        }
        if (isMatch) {
            currentUser.value = user
            return true
        }
        return false
    }

    enum class LoginStatus { SUCCESS, LOCKED, MUST_CHANGE_PIN, WRONG_PIN, NOT_FOUND }
    data class LoginResponse(val status: LoginStatus, val user: User? = null, val lockSeconds: Int = 0, val attemptsLeft: Int = 5)

    suspend fun attemptLogin(username: String, pin: String): LoginResponse {
        val normalized = username.lowercase().trim()
        if (com.example.util.LoginAttemptGuard.isLocked(normalized)) {
            val seconds = com.example.util.LoginAttemptGuard.getRemainingLockSeconds(normalized)
            return LoginResponse(LoginStatus.LOCKED, lockSeconds = seconds)
        }
        
        val matchedUser = repository.getUserByUsername(normalized)
            ?: return LoginResponse(LoginStatus.NOT_FOUND)
            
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
        }
    }

    var lastInteractionTime: Long = System.currentTimeMillis()
        private set

    fun userInteracted() {
        lastInteractionTime = System.currentTimeMillis()
    }

    fun logout() {
        currentUser.value = null
        isSessionLocked.value = false
    }

    fun lockSession() {
        if (currentUser.value != null) {
            isSessionLocked.value = true
        }
    }

    fun unlockSession() {
        isSessionLocked.value = false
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
            obj.put("customerId", r.customerId)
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
            obj.put("notes", r.notes)
            obj.put("createdAt", r.createdAt)
            obj.put("updatedAt", r.updatedAt)
            obj.put("completedAt", r.completedAt ?: -1L)
            repairsArray.put(obj)
        }
        root.put("repair_records", repairsArray)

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
            obj.put("createdAt", u.createdAt)
            usersArray.put(obj)
        }
        root.put("users", usersArray)

        return root.toString(4)
    }

    suspend fun importBackupJson(
        jsonStr: String,
        restoreCustomers: Boolean,
        restoreTechnicians: Boolean,
        restoreParts: Boolean,
        restoreRepairs: Boolean,
        restoreTransactions: Boolean,
        restoreUsers: Boolean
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

                    val match = existingTechs.find { it.name.equals(name, ignoreCase = true) }
                    if (match != null) {
                        techMap[oldId] = match.id
                    } else {
                        val newId = repository.insertTechnician(
                            Technician(
                                id = 0, // Auto-generate
                                name = name,
                                phone = phone,
                                isAvailable = obj.optBoolean("isAvailable", true)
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
                    val oldCustId = obj.getInt("customerId")
                    val newCustId = customerMap[oldCustId] ?: oldCustId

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

                    val match = existingRepairs.find { it.customerId == newCustId && it.deviceModel == deviceModel && it.createdAt == createdAtVal }
                    if (match != null) {
                        repairMap[oldId] = match.id
                    } else {
                        val newId = repository.insertRepairRecord(
                            RepairRecord(
                                id = 0, // Auto-generate
                                customerId = newCustId,
                                customerName = obj.getString("customerName"),
                                customerPhone = obj.getString("customerPhone"),
                                deviceModel = deviceModel,
                                serialOrImei = obj.optString("serialOrImei", ""),
                                damageDescription = obj.getString("damageDescription"),
                                status = Converters().toRepairStatus(obj.optString("status", "Baru")),
                                technicianId = newTechId,
                                technicianName = obj.optString("technicianName").let { if (it.isEmpty()) null else it },
                                serviceFee = obj.optDouble("serviceFee", 0.0),
                                usedPartsJson = mappedUsedPartsJson,
                                totalPrice = obj.optDouble("totalPrice", 0.0),
                                notes = obj.optString("notes", ""),
                                createdAt = createdAtVal,
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                                completedAt = obj.optLong("completedAt", -1L).let { if (it == -1L) null else it }
                            )
                        )
                        repairMap[oldId] = newId.toInt()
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
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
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
    ) {
        if (resetRepairs) {
            repository.allRepairs.first().forEach { repository.deleteRepairRecord(it) }
        }
        if (resetCustomers) {
            repository.allCustomers.first().forEach { repository.deleteCustomer(it) }
        }
        if (resetParts) {
            repository.allSpareParts.first().forEach { repository.deleteSparePart(it) }
        }
        if (resetTransactions) {
            repository.allTransactions.first().forEach { repository.deleteTransaction(it) }
        }
        if (resetTechnicians) {
            repository.allTechnicians.first().forEach { repository.deleteTechnician(it) }
        }
        if (resetUsers) {
            val currentU = currentUser.value
            repository.allUsers.first().forEach { u ->
                if (currentU == null || u.id != currentU.id) {
                    repository.deleteUser(u)
                }
            }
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
}

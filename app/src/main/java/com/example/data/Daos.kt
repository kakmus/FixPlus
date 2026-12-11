package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import com.example.domain.model.RepairStatus

@Dao
interface AppDao {
    // === CUSTOMERS ===
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<Customer>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomersList(): List<Customer>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getCustomerById(id: Int): Customer?

    @Query("SELECT * FROM customers WHERE phone = :phone AND phone != '' LIMIT 1")
    suspend fun getCustomerByPhone(phone: String): Customer?

    @Query("SELECT * FROM customers WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getCustomerByName(name: String): Customer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: Customer): Long

    @Delete
    suspend fun deleteCustomer(customer: Customer)

    @Query("UPDATE customers SET loyaltyPoints = loyaltyPoints + :points WHERE id = :customerId")
    suspend fun addLoyaltyPoints(customerId: Int, points: Int)

    // === TECHNICIANS ===
    @Query("SELECT * FROM technicians ORDER BY name ASC")
    fun getAllTechnicians(): Flow<List<Technician>>

    @Query("SELECT * FROM technicians ORDER BY name ASC")
    suspend fun getAllTechniciansList(): List<Technician>

    @Query("SELECT * FROM technicians WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getTechnicianByName(name: String): Technician?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTechnician(technician: Technician): Long

    @Delete
    suspend fun deleteTechnician(technician: Technician)

    // === SPARE PARTS ===
    @Query("SELECT * FROM spare_parts ORDER BY name ASC")
    fun getAllSpareParts(): Flow<List<SparePart>>

    @Query("SELECT * FROM spare_parts ORDER BY name ASC")
    suspend fun getAllSparePartsList(): List<SparePart>

    @Query("SELECT * FROM spare_parts WHERE stock <= minStock")
    fun getLowStockSpareParts(): Flow<List<SparePart>>

    @Query("SELECT * FROM spare_parts WHERE id = :id")
    suspend fun getSparePartById(id: Int): SparePart?

    @Query("SELECT * FROM spare_parts WHERE sku = :sku AND sku != '' LIMIT 1")
    suspend fun getSparePartBySku(sku: String): SparePart?

    @Query("SELECT * FROM spare_parts WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getSparePartByName(name: String): SparePart?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSparePart(part: SparePart): Long

    @Delete
    suspend fun deleteSparePart(part: SparePart)

    @Query("UPDATE spare_parts SET stock = stock - :quantity WHERE id = :partId AND stock >= :quantity")
    suspend fun reduceStock(partId: Int, quantity: Int): Int

    @Query("UPDATE spare_parts SET stock = stock + :quantity WHERE id = :partId")
    suspend fun addStock(partId: Int, quantity: Int): Int

    // === REPAIR RECORDS ===
    @Query("SELECT * FROM repair_records ORDER BY updatedAt DESC")
    fun getAllRepairs(): Flow<List<RepairRecord>>

    @Query("SELECT * FROM repair_records ORDER BY updatedAt DESC")
    suspend fun getAllRepairsList(): List<RepairRecord>

    @Query("SELECT * FROM repair_records WHERE id = :id")
    suspend fun getRepairById(id: Int): RepairRecord?

    @Query("SELECT * FROM repair_records WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getRepairByCreatedAt(createdAt: Long): RepairRecord?

    @Query("SELECT * FROM repair_records WHERE status = :status ORDER BY updatedAt DESC")
    fun getRepairsByStatus(status: RepairStatus): Flow<List<RepairRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRepairRecord(repair: RepairRecord): Long

    @Delete
    suspend fun deleteRepairRecord(repair: RepairRecord)

    // === TRANSACTIONS ===
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun getAllTransactions(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    suspend fun getAllTransactionsList(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE invoiceNumber = :invoiceNumber LIMIT 1")
    suspend fun getTransactionByInvoice(invoiceNumber: String): Transaction?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: Transaction): Long

    @Delete
    suspend fun deleteTransaction(transaction: Transaction)

    @Query("SELECT SUM(grandTotal) FROM transactions WHERE isVoided = 0")
    fun getTotalRevenueFlow(): Flow<Double?>

    // === USERS ===
    @Query("SELECT * FROM users ORDER BY name ASC")
    fun getAllUsers(): Flow<List<User>>

    @Query("SELECT * FROM users WHERE username = :username")
    suspend fun getUserByUsername(username: String): User?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: User): Long

    @Delete
    suspend fun deleteUser(user: User)

    // === SERVICE PRODUCTS ===
    @Query("SELECT * FROM service_products ORDER BY name ASC")
    fun getAllServiceProducts(): Flow<List<ServiceProduct>>

    @Query("SELECT * FROM service_products ORDER BY name ASC")
    suspend fun getAllServiceProductsList(): List<ServiceProduct>

    @Query("SELECT * FROM service_products WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getServiceProductByName(name: String): ServiceProduct?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServiceProduct(product: ServiceProduct): Long

    @Delete
    suspend fun deleteServiceProduct(product: ServiceProduct)

    // === PRE ORDERS ===
    @Query("SELECT * FROM pre_orders ORDER BY createdAt DESC")
    fun getAllPreOrders(): Flow<List<PreOrder>>

    @Query("SELECT * FROM pre_orders ORDER BY createdAt DESC")
    suspend fun getAllPreOrdersList(): List<PreOrder>

    @Query("SELECT * FROM pre_orders WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getPreOrderByCreatedAt(createdAt: Long): PreOrder?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPreOrder(order: PreOrder): Long

    @Delete
    suspend fun deletePreOrder(order: PreOrder)

    // === REQUESTED ITEMS ===
    @Query("SELECT * FROM requested_items ORDER BY createdAt DESC")
    fun getAllRequestedItems(): Flow<List<RequestedItem>>

    @Query("SELECT * FROM requested_items ORDER BY createdAt DESC")
    suspend fun getAllRequestedItemsList(): List<RequestedItem>

    @Query("SELECT * FROM requested_items WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getRequestedItemByCreatedAt(createdAt: Long): RequestedItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequestedItem(item: RequestedItem): Long

    @Delete
    suspend fun deleteRequestedItem(item: RequestedItem)

    // === AUDIT LOGS ===
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLog): Long

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC")
    fun getAllAuditLogs(): Flow<List<AuditLog>>

    // === NOTE REMINDERS ===
    @Query("SELECT * FROM note_reminders ORDER BY isCompleted ASC, isPinned DESC, CASE WHEN reminderAt IS NULL THEN 1 ELSE 0 END ASC, reminderAt ASC, updatedAt DESC")
    fun getAllNoteReminders(): Flow<List<NoteReminder>>

    @Query("SELECT * FROM note_reminders ORDER BY updatedAt DESC")
    suspend fun getAllNoteRemindersList(): List<NoteReminder>

    @Query("SELECT * FROM note_reminders WHERE id = :id")
    suspend fun getNoteReminderById(id: Int): NoteReminder?

    @Query("SELECT * FROM note_reminders WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getNoteReminderByCreatedAt(createdAt: Long): NoteReminder?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNoteReminder(item: NoteReminder): Long

    @Delete
    suspend fun deleteNoteReminder(item: NoteReminder)

    @Query("UPDATE note_reminders SET isCompleted = :completed, completedAt = :completedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markNoteReminderCompleted(id: Int, completed: Boolean, completedAt: Long?, updatedAt: Long)


    @androidx.room.Transaction
    suspend fun executeCheckoutTransaction(
        repairRecordId: Int?,
        customerId: Int?,
        adjustedServiceFee: Double?,
        usedPartsJson: String?,
        usedPartsPrice: Double?,
        adjustedTotalPrice: Double?,
        warrantyDays: Int,
        transaction: Transaction,
        repairPartsToDeduct: List<Pair<Int, Int>>,
        retailPartsToDeduct: List<Pair<Int, Int>>,
        grandTotal: Double
    ) {
        val allDeductions = mutableMapOf<Int, Int>()
        repairPartsToDeduct.forEach { (partId, qty) ->
            allDeductions[partId] = (allDeductions[partId] ?: 0) + qty
        }
        retailPartsToDeduct.forEach { (partId, qty) ->
            allDeductions[partId] = (allDeductions[partId] ?: 0) + qty
        }

        allDeductions.forEach { (partId, qty) ->
            val rowsAffected = reduceStock(partId, qty)
            if (rowsAffected == 0) {
                val dbPart = getSparePartById(partId)
                val name = dbPart?.name ?: "Sparepart ID $partId"
                val stock = dbPart?.stock ?: 0
                throw IllegalArgumentException("Stok tidak cukup untuk $name! Tersedia: $stock, diminta: $qty")
            }
        }

        insertTransaction(transaction)

        if (repairRecordId != null) {
            val repair = getRepairById(repairRecordId)
            if (repair != null) {
                val updatedRepair = repair.copy(
                    status = RepairStatus.DIAMBIL,
                    serviceFee = adjustedServiceFee ?: repair.serviceFee,
                    usedPartsJson = usedPartsJson ?: repair.usedPartsJson,
                    totalPrice = adjustedTotalPrice ?: ((adjustedServiceFee ?: repair.serviceFee) + (usedPartsPrice ?: 0.0)),
                    warrantyDays = warrantyDays,
                    updatedAt = System.currentTimeMillis(),
                    completedAt = System.currentTimeMillis()
                )
                insertRepairRecord(updatedRepair)
            }
        }

        if (customerId != null && customerId != 0) {
            val points = (grandTotal / 10000).toInt()
            if (points > 0) {
                addLoyaltyPoints(customerId, points)
            }
        }
    }

    @androidx.room.Transaction
    suspend fun voidTransactionAtomic(
        updatedTx: Transaction,
        restoreStock: List<Pair<Int, Int>>,
        updatedCustomer: Customer?,
        updatedRepair: RepairRecord?
    ) {
        insertTransaction(updatedTx)
        restoreStock.forEach { (partId, qty) -> addStock(partId, qty) }
        updatedCustomer?.let { insertCustomer(it) }
        updatedRepair?.let { insertRepairRecord(it) }
    }
}

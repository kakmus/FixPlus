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

    @Query("SELECT * FROM technicians WHERE LOWER(userEmail) = LOWER(:email) AND userEmail != '' LIMIT 1")
    suspend fun getTechnicianByEmail(email: String): Technician?

    @Query("SELECT * FROM technicians WHERE id = :id LIMIT 1")
    suspend fun getTechnicianById(id: Int): Technician?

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

    @Query("SELECT * FROM repair_records WHERE technicianId = :technicianId OR (technicianId IS NULL AND LOWER(TRIM(COALESCE(technicianName, ''))) = LOWER(TRIM(:technicianName))) ORDER BY updatedAt DESC")
    fun getRepairsForTechnician(technicianId: Int, technicianName: String): Flow<List<RepairRecord>>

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

    @Query("SELECT COUNT(*) FROM transactions WHERE repairRecordId = :repairId AND isVoided = 0")
    suspend fun countActiveTransactionsForRepair(repairId: Int): Int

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

    // === CASH DRAWER SESSIONS & MOVEMENTS ===
    @Query("SELECT * FROM cash_drawer_sessions ORDER BY openedAt DESC")
    fun getAllCashDrawerSessions(): Flow<List<CashDrawerSession>>

    @Query("SELECT * FROM cash_drawer_sessions ORDER BY openedAt DESC")
    suspend fun getAllCashDrawerSessionsList(): List<CashDrawerSession>

    @Query("SELECT * FROM cash_drawer_sessions WHERE sessionCode = :sessionCode LIMIT 1")
    suspend fun getCashDrawerSessionByCode(sessionCode: String): CashDrawerSession?

    @Query("SELECT * FROM cash_drawer_sessions WHERE status = 'OPEN' ORDER BY openedAt DESC LIMIT 1")
    suspend fun getOpenCashDrawerSession(): CashDrawerSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCashDrawerSession(session: CashDrawerSession): Long

    @Delete
    suspend fun deleteCashDrawerSession(session: CashDrawerSession)

    @Query("SELECT * FROM cash_drawer_movements ORDER BY createdAt DESC")
    fun getAllCashDrawerMovements(): Flow<List<CashDrawerMovement>>

    @Query("SELECT * FROM cash_drawer_movements ORDER BY createdAt DESC")
    suspend fun getAllCashDrawerMovementsList(): List<CashDrawerMovement>

    @Query("SELECT * FROM cash_drawer_movements WHERE sessionCode = :sessionCode ORDER BY createdAt DESC")
    suspend fun getCashDrawerMovementsForSession(sessionCode: String): List<CashDrawerMovement>

    @Query("SELECT * FROM cash_drawer_movements WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getCashDrawerMovementByCreatedAt(createdAt: Long): CashDrawerMovement?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCashDrawerMovement(movement: CashDrawerMovement): Long

    @Delete
    suspend fun deleteCashDrawerMovement(movement: CashDrawerMovement)


    // === PAYROLL CONFIG ===
    @Query("SELECT * FROM payroll_configs WHERE id = 1 LIMIT 1")
    fun getPayrollConfig(): Flow<PayrollConfig?>

    @Query("SELECT * FROM payroll_configs WHERE id = 1 LIMIT 1")
    suspend fun getPayrollConfigOnce(): PayrollConfig?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayrollConfig(config: PayrollConfig): Long

    // === EMPLOYEE ATTENDANCES ===
    @Query("SELECT * FROM employee_attendances ORDER BY checkInAt DESC")
    fun getAllEmployeeAttendances(): Flow<List<EmployeeAttendance>>

    @Query("SELECT * FROM employee_attendances WHERE technicianId = :technicianId OR (userEmail != '' AND LOWER(TRIM(userEmail)) = LOWER(TRIM(:userEmail))) ORDER BY checkInAt DESC")
    fun getAttendancesForTechnician(technicianId: Int, userEmail: String): Flow<List<EmployeeAttendance>>

    @Query("SELECT * FROM employee_attendances ORDER BY checkInAt DESC")
    suspend fun getAllEmployeeAttendancesList(): List<EmployeeAttendance>

    @Query("SELECT * FROM employee_attendances WHERE attendanceCode = :code LIMIT 1")
    suspend fun getAttendanceByCode(code: String): EmployeeAttendance?

    @Query("SELECT * FROM employee_attendances WHERE technicianId = :technicianId AND dateKey = :dateKey LIMIT 1")
    suspend fun getAttendanceForTechnicianAndDate(technicianId: Int, dateKey: String): EmployeeAttendance?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAttendanceIfAbsent(attendance: EmployeeAttendance): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttendance(attendance: EmployeeAttendance): Long

    @Delete
    suspend fun deleteEmployeeAttendance(attendance: EmployeeAttendance)

    // === EMPLOYEE REQUESTS (IZIN, KASBON & KOREKSI) ===
    @Query("SELECT * FROM employee_requests ORDER BY createdAt DESC")
    fun getAllEmployeeRequests(): Flow<List<EmployeeRequest>>

    @Query("SELECT * FROM employee_requests WHERE technicianId = :technicianId OR (userEmail != '' AND LOWER(TRIM(userEmail)) = LOWER(TRIM(:userEmail))) ORDER BY createdAt DESC")
    fun getRequestsForTechnician(technicianId: Int, userEmail: String): Flow<List<EmployeeRequest>>

    @Query("SELECT * FROM employee_requests ORDER BY createdAt DESC")
    suspend fun getAllEmployeeRequestsList(): List<EmployeeRequest>

    @Query("SELECT * FROM employee_requests WHERE requestCode = :code LIMIT 1")
    suspend fun getEmployeeRequestByCode(code: String): EmployeeRequest?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployeeRequest(request: EmployeeRequest): Long

    @Delete
    suspend fun deleteEmployeeRequest(request: EmployeeRequest)

    // === EMPLOYEE ANNOUNCEMENTS ===
    @Query("SELECT * FROM employee_announcements ORDER BY isPinned DESC, createdAt DESC")
    fun getAllEmployeeAnnouncements(): Flow<List<EmployeeAnnouncement>>

    @Query("SELECT * FROM employee_announcements ORDER BY isPinned DESC, createdAt DESC")
    suspend fun getAllEmployeeAnnouncementsList(): List<EmployeeAnnouncement>

    @Query("SELECT * FROM employee_announcements WHERE announcementCode = :code LIMIT 1")
    suspend fun getEmployeeAnnouncementByCode(code: String): EmployeeAnnouncement?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployeeAnnouncement(announcement: EmployeeAnnouncement): Long

    @Delete
    suspend fun deleteEmployeeAnnouncement(announcement: EmployeeAnnouncement)

    // === WEEKLY PAYROLLS ===
    @Query("SELECT * FROM weekly_payrolls ORDER BY weekStartMillis DESC, technicianName ASC")
    fun getAllWeeklyPayrolls(): Flow<List<WeeklyPayrollRecord>>

    @Query("SELECT * FROM weekly_payrolls WHERE technicianId = :technicianId OR (userEmail != '' AND LOWER(TRIM(userEmail)) = LOWER(TRIM(:userEmail))) ORDER BY weekStartMillis DESC")
    fun getWeeklyPayrollsForTechnician(technicianId: Int, userEmail: String): Flow<List<WeeklyPayrollRecord>>

    @Query("SELECT * FROM weekly_payrolls ORDER BY weekStartMillis DESC, technicianName ASC")
    suspend fun getAllWeeklyPayrollsList(): List<WeeklyPayrollRecord>

    @Query("SELECT * FROM weekly_payrolls WHERE payrollCode = :code LIMIT 1")
    suspend fun getWeeklyPayrollByCode(code: String): WeeklyPayrollRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeeklyPayroll(record: WeeklyPayrollRecord): Long

    @Delete
    suspend fun deleteWeeklyPayroll(record: WeeklyPayrollRecord)

    @androidx.room.Transaction
    suspend fun closeWeeklyPayrollsAtomic(
        records: List<WeeklyPayrollRecord>,
        updatedKasbons: List<EmployeeRequest>
    ) {
        records.forEach { insertWeeklyPayroll(it) }
        updatedKasbons.forEach { insertEmployeeRequest(it) }
    }

    // === POINT ADJUSTMENTS ===
    @Query("SELECT * FROM point_adjustments ORDER BY createdAt DESC")
    fun getAllPointAdjustments(): Flow<List<PointAdjustment>>

    @Query("SELECT * FROM point_adjustments ORDER BY createdAt DESC")
    suspend fun getAllPointAdjustmentsList(): List<PointAdjustment>

    @Query("SELECT * FROM point_adjustments WHERE repairId = :repairId ORDER BY createdAt DESC")
    fun getPointAdjustmentsForRepair(repairId: Int): Flow<List<PointAdjustment>>

    @Query("SELECT * FROM point_adjustments WHERE createdAt = :createdAt AND repairId = :repairId LIMIT 1")
    suspend fun getPointAdjustmentByCreatedAtAndRepair(createdAt: Long, repairId: Int): PointAdjustment?

    @Query("SELECT * FROM point_adjustments WHERE createdAt = :createdAt LIMIT 1")
    suspend fun getPointAdjustmentByCreatedAt(createdAt: Long): PointAdjustment?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPointAdjustment(adjustment: PointAdjustment): Long

    @Delete
    suspend fun deletePointAdjustment(adjustment: PointAdjustment)

    // === IJIN ===
    @Query("SELECT * FROM ijin ORDER BY tanggal DESC")
    fun getAllIjin(): Flow<List<Ijin>>

    @Query("SELECT * FROM ijin ORDER BY tanggal DESC")
    suspend fun getAllIjinList(): List<Ijin>

    @Query("SELECT * FROM ijin WHERE teknisiId = :teknisiId AND tanggal = :tanggal LIMIT 1")
    suspend fun getIjinByTechAndTanggal(teknisiId: Int, tanggal: Long): Ijin?

    @Query("SELECT * FROM ijin WHERE tanggal BETWEEN :from AND :to ORDER BY tanggal DESC")
    suspend fun getIjinInRange(from: Long, to: Long): List<Ijin>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIjin(ijin: Ijin): Long

    @Delete
    suspend fun deleteIjin(ijin: Ijin)

    // === BON ===
    @Query("SELECT * FROM bon ORDER BY tanggal DESC")
    fun getAllBon(): Flow<List<Bon>>

    @Query("SELECT * FROM bon ORDER BY tanggal DESC")
    suspend fun getAllBonList(): List<Bon>

    @Query("SELECT * FROM bon WHERE id = :id LIMIT 1")
    suspend fun getBonById(id: Int): Bon?

    @Query("SELECT * FROM bon WHERE teknisiId = :teknisiId AND tanggal = :tanggal LIMIT 1")
    suspend fun getBonByTechAndTanggal(teknisiId: Int, tanggal: Long): Bon?

    @Query("SELECT * FROM bon WHERE tanggal BETWEEN :from AND :to ORDER BY tanggal DESC")
    suspend fun getBonInRange(from: Long, to: Long): List<Bon>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBon(bon: Bon): Long

    @Delete
    suspend fun deleteBon(bon: Bon)

    // === BON POTONGAN ===
    @Query("SELECT * FROM bon_potongan ORDER BY tanggal DESC")
    fun getAllBonPotongan(): Flow<List<BonPotongan>>

    @Query("SELECT * FROM bon_potongan ORDER BY tanggal DESC")
    suspend fun getAllBonPotonganList(): List<BonPotongan>

    @Query("SELECT * FROM bon_potongan WHERE bonId = :bonId AND tanggal = :tanggal LIMIT 1")
    suspend fun getBonPotonganByBonAndTanggal(bonId: Int, tanggal: Long): BonPotongan?

    @Query("SELECT * FROM bon_potongan WHERE tanggal BETWEEN :from AND :to ORDER BY tanggal DESC")
    suspend fun getBonPotonganInRange(from: Long, to: Long): List<BonPotongan>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBonPotongan(potongan: BonPotongan): Long

    @Delete
    suspend fun deleteBonPotongan(potongan: BonPotongan)

    // === SNAPSHOT PERIODE ===
    @Query("SELECT * FROM snapshot_periode ORDER BY periode DESC, teknisiId ASC")
    fun getAllSnapshotPeriode(): Flow<List<SnapshotPeriode>>

    @Query("SELECT * FROM snapshot_periode ORDER BY periode DESC, teknisiId ASC")
    suspend fun getAllSnapshotPeriodeList(): List<SnapshotPeriode>

    @Query("SELECT * FROM snapshot_periode WHERE periode = :periode AND teknisiId = :teknisiId LIMIT 1")
    suspend fun getSnapshotPeriode(periode: String, teknisiId: Int): SnapshotPeriode?

    @Query("SELECT * FROM snapshot_periode WHERE teknisiId = :teknisiId ORDER BY periode DESC, updatedAt DESC LIMIT 1")
    suspend fun getLatestSnapshotForTechnician(teknisiId: Int): SnapshotPeriode?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshotPeriode(snapshot: SnapshotPeriode): Long

    @Delete
    suspend fun deleteSnapshotPeriode(snapshot: SnapshotPeriode)

    // === SNAPSHOT PERIODE REVISIONS ===
    @Query("SELECT * FROM snapshot_periode_revisions ORDER BY waktu DESC")
    fun getAllSnapshotPeriodeRevisions(): Flow<List<SnapshotPeriodeRevision>>

    @Query("SELECT * FROM snapshot_periode_revisions ORDER BY waktu DESC")
    suspend fun getAllSnapshotPeriodeRevisionsList(): List<SnapshotPeriodeRevision>

    @Query("SELECT * FROM snapshot_periode_revisions WHERE periode = :periode AND teknisiId = :teknisiId ORDER BY waktu DESC")
    suspend fun getSnapshotPeriodeRevisionsFor(periode: String, teknisiId: Int): List<SnapshotPeriodeRevision>

    @Query("SELECT * FROM snapshot_periode_revisions WHERE periode = :periode AND teknisiId = :teknisiId AND waktu = :waktu LIMIT 1")
    suspend fun getSnapshotPeriodeRevisionByKey(periode: String, teknisiId: Int, waktu: Long): SnapshotPeriodeRevision?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision): Long

    @Delete
    suspend fun deleteSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision)

    // === LOKASI CEK (ABSENSI OTOMATIS) ===
    @Query("SELECT * FROM lokasi_cek ORDER BY waktu DESC")
    fun getAllLokasiCek(): Flow<List<LokasiCek>>

    @Query("SELECT * FROM lokasi_cek ORDER BY waktu DESC")
    suspend fun getAllLokasiCekList(): List<LokasiCek>

    @Query("SELECT * FROM lokasi_cek WHERE teknisiId = :teknisiId AND waktu BETWEEN :from AND :to ORDER BY waktu ASC")
    suspend fun getLokasiCekForTechInRange(teknisiId: Int, from: Long, to: Long): List<LokasiCek>

    @Query("SELECT * FROM lokasi_cek WHERE teknisiId = :teknisiId AND waktu = :waktu AND jenis = :jenis LIMIT 1")
    suspend fun getLokasiCekByKey(teknisiId: Int, waktu: Long, jenis: JenisLokasiCek): LokasiCek?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLokasiCek(item: LokasiCek): Long

    @Delete
    suspend fun deleteLokasiCek(item: LokasiCek)

    // === POINT CATALOG (KATALOG POIN SERVIS) ===
    @Query("SELECT * FROM point_catalog ORDER BY aktif DESC, jenisServis COLLATE NOCASE ASC")
    fun getAllPointCatalogs(): Flow<List<PointCatalog>>

    @Query("SELECT * FROM point_catalog ORDER BY aktif DESC, jenisServis COLLATE NOCASE ASC")
    suspend fun getAllPointCatalogsList(): List<PointCatalog>

    @Query("SELECT * FROM point_catalog WHERE aktif = 1 ORDER BY jenisServis COLLATE NOCASE ASC")
    fun getActivePointCatalogs(): Flow<List<PointCatalog>>

    @Query("SELECT * FROM point_catalog WHERE LOWER(TRIM(jenisServis)) = LOWER(TRIM(:jenis)) LIMIT 1")
    suspend fun getPointCatalogByJenis(jenis: String): PointCatalog?

    @Query("SELECT * FROM point_catalog WHERE id = :id LIMIT 1")
    suspend fun getPointCatalogById(id: Int): PointCatalog?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPointCatalog(item: PointCatalog): Long

    @Update
    suspend fun updatePointCatalog(item: PointCatalog)

    @Delete
    suspend fun deletePointCatalog(item: PointCatalog)

    // === POINT SUGGESTIONS (DETEKSI OTOMATIS & ANTREAN PERSETUJUAN) ===
    @Query("SELECT * FROM point_suggestions ORDER BY CASE WHEN status = 'MENUNGGU' THEN 0 ELSE 1 END, createdAt DESC")
    fun getAllPointSuggestions(): Flow<List<PointSuggestion>>

    @Query("SELECT * FROM point_suggestions ORDER BY createdAt DESC")
    suspend fun getAllPointSuggestionsList(): List<PointSuggestion>

    @Query("SELECT * FROM point_suggestions WHERE status = 'MENUNGGU' ORDER BY createdAt DESC")
    fun getPendingPointSuggestions(): Flow<List<PointSuggestion>>

    @Query("SELECT * FROM point_suggestions WHERE repairId = :repairId LIMIT 1")
    suspend fun getPointSuggestionByRepairId(repairId: Int): PointSuggestion?

    @Query("SELECT * FROM point_suggestions WHERE id = :id LIMIT 1")
    suspend fun getPointSuggestionById(id: Int): PointSuggestion?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPointSuggestion(item: PointSuggestion): Long

    @Update
    suspend fun updatePointSuggestion(item: PointSuggestion)

    @Delete
    suspend fun deletePointSuggestion(item: PointSuggestion)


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
        grandTotal: Double,
        adjustedFinalPrice: Double? = null,
        actorName: String = ""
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
                val now = System.currentTimeMillis()
                val isHandoverOnly = repair.status == RepairStatus.DIBATALKAN ||
                    repair.status == RepairStatus.TIDAK_BISA
                if (isHandoverOnly) {
                    val updatedRepair = repair.copy(
                        updatedAt = now,
                        pickedUpAt = repair.pickedUpAt ?: now
                    )
                    insertRepairRecord(updatedRepair)
                } else {
                    val config = getPayrollConfigOnce() ?: PayrollConfig()
                    val catalogList = getAllPointCatalogsList()
                    val pointResult = com.example.domain.EmployeePayrollCalculator.applyServicePointTransition(
                        previous = repair,
                        nextStatus = RepairStatus.DIAMBIL,
                        technicianId = repair.technicianId,
                        technicianName = repair.technicianName,
                        difficulty = repair.difficulty,
                        pointsReward = repair.pointsReward,
                        isWarrantyClaim = repair.isWarrantyClaim,
                        config = config,
                        nowMillis = now,
                        jenisServis = repair.jenisServis,
                        pointCatalog = catalogList
                    )
                    val resolvedTotalPrice = adjustedTotalPrice ?: ((adjustedServiceFee ?: repair.serviceFee) + (usedPartsPrice ?: 0.0))
                    val resolvedFinalPrice = com.example.domain.RepairListHelper.resolveFinalPrice(
                        previousFinalPrice = repair.finalPrice,
                        explicitFinalPrice = adjustedFinalPrice,
                        totalPrice = resolvedTotalPrice
                    )
                    val resolvedHistory = com.example.domain.RepairListHelper.recordStatusTransition(
                        previousHistoryJson = repair.statusHistoryJson,
                        previousStatus = repair.status,
                        nextStatus = RepairStatus.DIAMBIL,
                        atMillis = now,
                        by = actorName
                    )
                    val updatedRepair = repair.copy(
                        status = RepairStatus.DIAMBIL,
                        serviceFee = adjustedServiceFee ?: repair.serviceFee,
                        usedPartsJson = usedPartsJson ?: repair.usedPartsJson,
                        totalPrice = resolvedTotalPrice,
                        warrantyDays = warrantyDays,
                        updatedAt = now,
                        completedAt = pointResult.completedAt ?: now,
                        awardedPoints = pointResult.awardedPoints,
                        pointsAwardedAt = pointResult.pointsAwardedAt,
                        pickedUpAt = repair.pickedUpAt ?: now,
                        finalPrice = resolvedFinalPrice,
                        statusHistoryJson = resolvedHistory,
                        waitingPartName = ""
                    )
                    insertRepairRecord(updatedRepair)
                }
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

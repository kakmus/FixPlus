package com.example.data

import kotlinx.coroutines.flow.Flow
import com.example.domain.model.RepairStatus

interface AppRepository {
    // === Customers ===
    val allCustomers: Flow<List<Customer>>
    suspend fun getCustomerById(id: Int): Customer?
    suspend fun insertCustomer(customer: Customer): Long
    suspend fun deleteCustomer(customer: Customer)
    suspend fun addLoyaltyPoints(customerId: Int, points: Int)

    // === Technicians ===
    val allTechnicians: Flow<List<Technician>>
    suspend fun getTechnicianById(id: Int): Technician?
    suspend fun getTechnicianByName(name: String): Technician?
    suspend fun getTechnicianByEmail(email: String): Technician?
    suspend fun insertTechnician(technician: Technician): Long
    suspend fun deleteTechnician(technician: Technician)

    // === Spare Parts ===
    val allSpareParts: Flow<List<SparePart>>
    val lowStockSpareParts: Flow<List<SparePart>>
    suspend fun getSparePartById(id: Int): SparePart?
    suspend fun insertSparePart(part: SparePart): Long
    suspend fun deleteSparePart(part: SparePart)
    suspend fun reduceStock(partId: Int, quantity: Int): Int
    suspend fun addStock(partId: Int, quantity: Int): Int

    // === Repair Records ===
    val allRepairs: Flow<List<RepairRecord>>
    suspend fun getRepairById(id: Int): RepairRecord?
    fun getRepairsByStatus(status: RepairStatus): Flow<List<RepairRecord>>
    fun getRepairsForTechnician(technicianId: Int, technicianName: String): Flow<List<RepairRecord>>
    suspend fun insertRepairRecord(repair: RepairRecord): Long
    suspend fun deleteRepairRecord(repair: RepairRecord)

    // === Transactions ===
    val allTransactions: Flow<List<Transaction>>
    suspend fun insertTransaction(transaction: Transaction): Long
    suspend fun deleteTransaction(transaction: Transaction)
    suspend fun voidTransactionAtomic(
        updatedTx: Transaction,
        restoreStock: List<Pair<Int, Int>>,
        updatedCustomer: Customer?,
        updatedRepair: RepairRecord?
    )
    val totalRevenueFlow: Flow<Double?>
    suspend fun countActiveTransactionsForRepair(repairId: Int): Int

    // === Users ===
    val allUsers: Flow<List<User>>
    suspend fun getUserByUsername(username: String): User?
    suspend fun insertUser(user: User): Long
    suspend fun deleteUser(user: User)

    // === Service Products ===
    val allServiceProducts: Flow<List<ServiceProduct>>
    suspend fun insertServiceProduct(product: ServiceProduct): Long
    suspend fun deleteServiceProduct(product: ServiceProduct)

    // === Pre Orders ===
    val allPreOrders: Flow<List<PreOrder>>
    suspend fun insertPreOrder(order: PreOrder): Long
    suspend fun deletePreOrder(order: PreOrder)

    // === Requested Items ===
    val allRequestedItems: Flow<List<RequestedItem>>
    suspend fun insertRequestedItem(item: RequestedItem): Long
    suspend fun deleteRequestedItem(item: RequestedItem)

    // === Audit Logs ===
    val allAuditLogs: Flow<List<AuditLog>>
    suspend fun insertAuditLog(log: AuditLog): Long

    // === Note Reminders ===
    val allNoteReminders: Flow<List<NoteReminder>>
    suspend fun getNoteReminderById(id: Int): NoteReminder?
    suspend fun insertNoteReminder(item: NoteReminder): Long
    suspend fun deleteNoteReminder(item: NoteReminder)
    suspend fun markNoteReminderCompleted(id: Int, completed: Boolean, completedAt: Long?, updatedAt: Long)

    // === Cash Drawer Sessions & Movements ===
    val allCashDrawerSessions: Flow<List<CashDrawerSession>>
    val allCashDrawerMovements: Flow<List<CashDrawerMovement>>
    suspend fun getOpenCashDrawerSession(): CashDrawerSession?
    suspend fun getCashDrawerSessionByCode(sessionCode: String): CashDrawerSession?
    suspend fun insertCashDrawerSession(session: CashDrawerSession): Long
    suspend fun deleteCashDrawerSession(session: CashDrawerSession)
    suspend fun getCashDrawerMovementsForSession(sessionCode: String): List<CashDrawerMovement>
    suspend fun insertCashDrawerMovement(movement: CashDrawerMovement): Long
    suspend fun deleteCashDrawerMovement(movement: CashDrawerMovement)

    // === Employee Attendance, Requests, Payroll & Config ===
    val payrollConfig: Flow<PayrollConfig?>
    suspend fun getPayrollConfigOnce(): PayrollConfig?
    suspend fun insertPayrollConfig(config: PayrollConfig): Long

    val allEmployeeAttendances: Flow<List<EmployeeAttendance>>
    fun getAttendancesForTechnician(technicianId: Int, userEmail: String): Flow<List<EmployeeAttendance>>
    suspend fun getAttendanceByCode(code: String): EmployeeAttendance?
    suspend fun getAttendanceForTechnicianAndDate(technicianId: Int, dateKey: String): EmployeeAttendance?
    suspend fun insertAttendanceIfAbsent(attendance: EmployeeAttendance): Long
    suspend fun upsertAttendance(attendance: EmployeeAttendance): Long
    suspend fun deleteEmployeeAttendance(attendance: EmployeeAttendance)

    val allEmployeeRequests: Flow<List<EmployeeRequest>>
    fun getRequestsForTechnician(technicianId: Int, userEmail: String): Flow<List<EmployeeRequest>>
    suspend fun getEmployeeRequestByCode(code: String): EmployeeRequest?
    suspend fun insertEmployeeRequest(request: EmployeeRequest): Long
    suspend fun deleteEmployeeRequest(request: EmployeeRequest)

    val allEmployeeAnnouncements: Flow<List<EmployeeAnnouncement>>
    suspend fun getEmployeeAnnouncementByCode(code: String): EmployeeAnnouncement?
    suspend fun insertEmployeeAnnouncement(announcement: EmployeeAnnouncement): Long
    suspend fun deleteEmployeeAnnouncement(announcement: EmployeeAnnouncement)

    val allWeeklyPayrolls: Flow<List<WeeklyPayrollRecord>>
    fun getWeeklyPayrollsForTechnician(technicianId: Int, userEmail: String): Flow<List<WeeklyPayrollRecord>>
    suspend fun getWeeklyPayrollByCode(code: String): WeeklyPayrollRecord?
    suspend fun insertWeeklyPayroll(record: WeeklyPayrollRecord): Long
    suspend fun deleteWeeklyPayroll(record: WeeklyPayrollRecord)
    suspend fun closeWeeklyPayrollsAtomic(records: List<WeeklyPayrollRecord>, updatedKasbons: List<EmployeeRequest>)

    // === Point Adjustments ===
    val allPointAdjustments: Flow<List<PointAdjustment>>
    fun getPointAdjustmentsForRepair(repairId: Int): Flow<List<PointAdjustment>>
    suspend fun getPointAdjustmentByCreatedAtAndRepair(createdAt: Long, repairId: Int): PointAdjustment?
    suspend fun insertPointAdjustment(adjustment: PointAdjustment): Long
    suspend fun deletePointAdjustment(adjustment: PointAdjustment)

    // === Ijin ===
    val allIjin: Flow<List<Ijin>>
    suspend fun getAllIjinList(): List<Ijin>
    suspend fun getIjinInRange(from: Long, to: Long): List<Ijin>
    suspend fun insertIjin(ijin: Ijin): Long
    suspend fun deleteIjin(ijin: Ijin)

    // === Bon & Bon Potongan ===
    val allBon: Flow<List<Bon>>
    suspend fun getAllBonList(): List<Bon>
    suspend fun getBonById(id: Int): Bon?
    suspend fun getBonInRange(from: Long, to: Long): List<Bon>
    suspend fun insertBon(bon: Bon): Long
    suspend fun deleteBon(bon: Bon)

    val allBonPotongan: Flow<List<BonPotongan>>
    suspend fun getAllBonPotonganList(): List<BonPotongan>
    suspend fun getBonPotonganInRange(from: Long, to: Long): List<BonPotongan>
    suspend fun insertBonPotongan(potongan: BonPotongan): Long
    suspend fun deleteBonPotongan(potongan: BonPotongan)

    // === Snapshot Periode ===
    val allSnapshotPeriode: Flow<List<SnapshotPeriode>>
    suspend fun getAllSnapshotPeriodeList(): List<SnapshotPeriode>
    suspend fun getSnapshotPeriode(periode: String, teknisiId: Int): SnapshotPeriode?
    suspend fun getLatestSnapshotForTechnician(teknisiId: Int): SnapshotPeriode?
    suspend fun insertSnapshotPeriode(snapshot: SnapshotPeriode): Long
    suspend fun deleteSnapshotPeriode(snapshot: SnapshotPeriode)

    // === Snapshot Periode Revisions ===
    val allSnapshotPeriodeRevisions: Flow<List<SnapshotPeriodeRevision>>
    suspend fun getAllSnapshotPeriodeRevisionsList(): List<SnapshotPeriodeRevision>
    suspend fun getSnapshotPeriodeRevisionsFor(periode: String, teknisiId: Int): List<SnapshotPeriodeRevision>
    suspend fun insertSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision): Long
    suspend fun deleteSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision)

    // === Lokasi Cek ===
    val allLokasiCek: Flow<List<LokasiCek>>
    suspend fun getAllLokasiCekList(): List<LokasiCek>
    suspend fun getLokasiCekForTechInRange(teknisiId: Int, from: Long, to: Long): List<LokasiCek>
    suspend fun insertLokasiCek(item: LokasiCek): Long
    suspend fun deleteLokasiCek(item: LokasiCek)

    // === Point Catalog ===
    val allPointCatalogs: Flow<List<PointCatalog>>
    suspend fun getAllPointCatalogsList(): List<PointCatalog>
    suspend fun getPointCatalogByJenis(jenis: String): PointCatalog?
    suspend fun getPointCatalogById(id: Int): PointCatalog?
    suspend fun insertPointCatalog(item: PointCatalog): Long
    suspend fun updatePointCatalog(item: PointCatalog)
    suspend fun deletePointCatalog(item: PointCatalog)

    // === Point Suggestions ===
    val allPointSuggestions: Flow<List<PointSuggestion>>
    suspend fun getAllPointSuggestionsList(): List<PointSuggestion>
    suspend fun getPointSuggestionByRepairId(repairId: Int): PointSuggestion?
    suspend fun getPointSuggestionById(id: Int): PointSuggestion?
    suspend fun insertPointSuggestion(item: PointSuggestion): Long
    suspend fun updatePointSuggestion(item: PointSuggestion)
    suspend fun deletePointSuggestion(item: PointSuggestion)
}

class RoomAppRepository(private val appDao: AppDao) : AppRepository {

    // === Customers ===
    override val allCustomers: Flow<List<Customer>> = appDao.getAllCustomers()
    override suspend fun getCustomerById(id: Int) = appDao.getCustomerById(id)
    override suspend fun insertCustomer(customer: Customer) = appDao.insertCustomer(customer)
    override suspend fun deleteCustomer(customer: Customer) = appDao.deleteCustomer(customer)
    override suspend fun addLoyaltyPoints(customerId: Int, points: Int) = appDao.addLoyaltyPoints(customerId, points)

    // === Technicians ===
    override val allTechnicians: Flow<List<Technician>> = appDao.getAllTechnicians()
    override suspend fun getTechnicianById(id: Int) = appDao.getTechnicianById(id)
    override suspend fun getTechnicianByName(name: String) = appDao.getTechnicianByName(name)
    override suspend fun getTechnicianByEmail(email: String) = appDao.getTechnicianByEmail(email)
    override suspend fun insertTechnician(technician: Technician) = appDao.insertTechnician(technician)
    override suspend fun deleteTechnician(technician: Technician) = appDao.deleteTechnician(technician)

    // === Spare Parts ===
    override val allSpareParts: Flow<List<SparePart>> = appDao.getAllSpareParts()
    override val lowStockSpareParts: Flow<List<SparePart>> = appDao.getLowStockSpareParts()
    override suspend fun getSparePartById(id: Int) = appDao.getSparePartById(id)
    override suspend fun insertSparePart(part: SparePart) = appDao.insertSparePart(part)
    override suspend fun deleteSparePart(part: SparePart) = appDao.deleteSparePart(part)
    override suspend fun reduceStock(partId: Int, quantity: Int) = appDao.reduceStock(partId, quantity)
    override suspend fun addStock(partId: Int, quantity: Int) = appDao.addStock(partId, quantity)

    // === Repair Records ===
    override val allRepairs: Flow<List<RepairRecord>> = appDao.getAllRepairs()
    override suspend fun getRepairById(id: Int) = appDao.getRepairById(id)
    override fun getRepairsByStatus(status: RepairStatus) = appDao.getRepairsByStatus(status)
    override fun getRepairsForTechnician(technicianId: Int, technicianName: String) =
        appDao.getRepairsForTechnician(technicianId, technicianName)
    override suspend fun insertRepairRecord(repair: RepairRecord) = appDao.insertRepairRecord(repair)
    override suspend fun deleteRepairRecord(repair: RepairRecord) = appDao.deleteRepairRecord(repair)

    // === Transactions ===
    override val allTransactions: Flow<List<Transaction>> = appDao.getAllTransactions()
    override suspend fun insertTransaction(transaction: Transaction) = appDao.insertTransaction(transaction)
    override suspend fun deleteTransaction(transaction: Transaction) = appDao.deleteTransaction(transaction)
    override suspend fun voidTransactionAtomic(
        updatedTx: Transaction,
        restoreStock: List<Pair<Int, Int>>,
        updatedCustomer: Customer?,
        updatedRepair: RepairRecord?
    ) = appDao.voidTransactionAtomic(updatedTx, restoreStock, updatedCustomer, updatedRepair)
    override val totalRevenueFlow: Flow<Double?> = appDao.getTotalRevenueFlow()
    override suspend fun countActiveTransactionsForRepair(repairId: Int): Int =
        appDao.countActiveTransactionsForRepair(repairId)

    // === Users ===
    override val allUsers: Flow<List<User>> = appDao.getAllUsers()
    override suspend fun getUserByUsername(username: String) = appDao.getUserByUsername(username)
    override suspend fun insertUser(user: User) = appDao.insertUser(user)
    override suspend fun deleteUser(user: User) = appDao.deleteUser(user)

    // === Service Products ===
    override val allServiceProducts: Flow<List<ServiceProduct>> = appDao.getAllServiceProducts()
    override suspend fun insertServiceProduct(product: ServiceProduct) = appDao.insertServiceProduct(product)
    override suspend fun deleteServiceProduct(product: ServiceProduct) = appDao.deleteServiceProduct(product)

    // === Pre Orders ===
    override val allPreOrders: Flow<List<PreOrder>> = appDao.getAllPreOrders()
    override suspend fun insertPreOrder(order: PreOrder) = appDao.insertPreOrder(order)
    override suspend fun deletePreOrder(order: PreOrder) = appDao.deletePreOrder(order)

    // === Requested Items ===
    override val allRequestedItems: Flow<List<RequestedItem>> = appDao.getAllRequestedItems()
    override suspend fun insertRequestedItem(item: RequestedItem) = appDao.insertRequestedItem(item)
    override suspend fun deleteRequestedItem(item: RequestedItem) = appDao.deleteRequestedItem(item)

    // === Audit Logs ===
    override val allAuditLogs: Flow<List<AuditLog>> = appDao.getAllAuditLogs()
    override suspend fun insertAuditLog(log: AuditLog) = appDao.insertAuditLog(log)

    // === Note Reminders ===
    override val allNoteReminders: Flow<List<NoteReminder>> = appDao.getAllNoteReminders()
    override suspend fun getNoteReminderById(id: Int) = appDao.getNoteReminderById(id)
    override suspend fun insertNoteReminder(item: NoteReminder) = appDao.insertNoteReminder(item)
    override suspend fun deleteNoteReminder(item: NoteReminder) = appDao.deleteNoteReminder(item)
    override suspend fun markNoteReminderCompleted(id: Int, completed: Boolean, completedAt: Long?, updatedAt: Long) =
        appDao.markNoteReminderCompleted(id, completed, completedAt, updatedAt)

    // === Cash Drawer Sessions & Movements ===
    override val allCashDrawerSessions: Flow<List<CashDrawerSession>> = appDao.getAllCashDrawerSessions()
    override val allCashDrawerMovements: Flow<List<CashDrawerMovement>> = appDao.getAllCashDrawerMovements()
    override suspend fun getOpenCashDrawerSession() = appDao.getOpenCashDrawerSession()
    override suspend fun getCashDrawerSessionByCode(sessionCode: String) = appDao.getCashDrawerSessionByCode(sessionCode)
    override suspend fun insertCashDrawerSession(session: CashDrawerSession) = appDao.insertCashDrawerSession(session)
    override suspend fun deleteCashDrawerSession(session: CashDrawerSession) = appDao.deleteCashDrawerSession(session)
    override suspend fun getCashDrawerMovementsForSession(sessionCode: String) = appDao.getCashDrawerMovementsForSession(sessionCode)
    override suspend fun insertCashDrawerMovement(movement: CashDrawerMovement) = appDao.insertCashDrawerMovement(movement)
    override suspend fun deleteCashDrawerMovement(movement: CashDrawerMovement) = appDao.deleteCashDrawerMovement(movement)

    // === Employee Attendance, Requests, Payroll & Config ===
    override val payrollConfig: Flow<PayrollConfig?> = appDao.getPayrollConfig()
    override suspend fun getPayrollConfigOnce() = appDao.getPayrollConfigOnce()
    override suspend fun insertPayrollConfig(config: PayrollConfig) = appDao.insertPayrollConfig(config)

    override val allEmployeeAttendances: Flow<List<EmployeeAttendance>> = appDao.getAllEmployeeAttendances()
    override fun getAttendancesForTechnician(technicianId: Int, userEmail: String) =
        appDao.getAttendancesForTechnician(technicianId, userEmail)
    override suspend fun getAttendanceByCode(code: String) = appDao.getAttendanceByCode(code)
    override suspend fun getAttendanceForTechnicianAndDate(technicianId: Int, dateKey: String) =
        appDao.getAttendanceForTechnicianAndDate(technicianId, dateKey)
    override suspend fun insertAttendanceIfAbsent(attendance: EmployeeAttendance) = appDao.insertAttendanceIfAbsent(attendance)
    override suspend fun upsertAttendance(attendance: EmployeeAttendance) = appDao.upsertAttendance(attendance)
    override suspend fun deleteEmployeeAttendance(attendance: EmployeeAttendance) = appDao.deleteEmployeeAttendance(attendance)

    override val allEmployeeRequests: Flow<List<EmployeeRequest>> = appDao.getAllEmployeeRequests()
    override fun getRequestsForTechnician(technicianId: Int, userEmail: String) =
        appDao.getRequestsForTechnician(technicianId, userEmail)
    override suspend fun getEmployeeRequestByCode(code: String) = appDao.getEmployeeRequestByCode(code)
    override suspend fun insertEmployeeRequest(request: EmployeeRequest) = appDao.insertEmployeeRequest(request)
    override suspend fun deleteEmployeeRequest(request: EmployeeRequest) = appDao.deleteEmployeeRequest(request)

    override val allEmployeeAnnouncements: Flow<List<EmployeeAnnouncement>> = appDao.getAllEmployeeAnnouncements()
    override suspend fun getEmployeeAnnouncementByCode(code: String) = appDao.getEmployeeAnnouncementByCode(code)
    override suspend fun insertEmployeeAnnouncement(announcement: EmployeeAnnouncement) = appDao.insertEmployeeAnnouncement(announcement)
    override suspend fun deleteEmployeeAnnouncement(announcement: EmployeeAnnouncement) = appDao.deleteEmployeeAnnouncement(announcement)

    override val allWeeklyPayrolls: Flow<List<WeeklyPayrollRecord>> = appDao.getAllWeeklyPayrolls()
    override fun getWeeklyPayrollsForTechnician(technicianId: Int, userEmail: String) =
        appDao.getWeeklyPayrollsForTechnician(technicianId, userEmail)
    override suspend fun getWeeklyPayrollByCode(code: String) = appDao.getWeeklyPayrollByCode(code)
    override suspend fun insertWeeklyPayroll(record: WeeklyPayrollRecord) = appDao.insertWeeklyPayroll(record)
    override suspend fun deleteWeeklyPayroll(record: WeeklyPayrollRecord) = appDao.deleteWeeklyPayroll(record)
    override suspend fun closeWeeklyPayrollsAtomic(records: List<WeeklyPayrollRecord>, updatedKasbons: List<EmployeeRequest>) =
        appDao.closeWeeklyPayrollsAtomic(records, updatedKasbons)

    // === Point Adjustments ===
    override val allPointAdjustments: Flow<List<PointAdjustment>> = appDao.getAllPointAdjustments()
    override fun getPointAdjustmentsForRepair(repairId: Int) = appDao.getPointAdjustmentsForRepair(repairId)
    override suspend fun getPointAdjustmentByCreatedAtAndRepair(createdAt: Long, repairId: Int) =
        appDao.getPointAdjustmentByCreatedAtAndRepair(createdAt, repairId)
    override suspend fun insertPointAdjustment(adjustment: PointAdjustment) = appDao.insertPointAdjustment(adjustment)
    override suspend fun deletePointAdjustment(adjustment: PointAdjustment) = appDao.deletePointAdjustment(adjustment)

    // === Ijin ===
    override val allIjin: Flow<List<Ijin>> = appDao.getAllIjin()
    override suspend fun getAllIjinList() = appDao.getAllIjinList()
    override suspend fun getIjinInRange(from: Long, to: Long) = appDao.getIjinInRange(from, to)
    override suspend fun insertIjin(ijin: Ijin) = appDao.insertIjin(ijin)
    override suspend fun deleteIjin(ijin: Ijin) = appDao.deleteIjin(ijin)

    // === Bon & Bon Potongan ===
    override val allBon: Flow<List<Bon>> = appDao.getAllBon()
    override suspend fun getAllBonList() = appDao.getAllBonList()
    override suspend fun getBonById(id: Int) = appDao.getBonById(id)
    override suspend fun getBonInRange(from: Long, to: Long) = appDao.getBonInRange(from, to)
    override suspend fun insertBon(bon: Bon) = appDao.insertBon(bon)
    override suspend fun deleteBon(bon: Bon) = appDao.deleteBon(bon)

    override val allBonPotongan: Flow<List<BonPotongan>> = appDao.getAllBonPotongan()
    override suspend fun getAllBonPotonganList() = appDao.getAllBonPotonganList()
    override suspend fun getBonPotonganInRange(from: Long, to: Long) = appDao.getBonPotonganInRange(from, to)
    override suspend fun insertBonPotongan(potongan: BonPotongan) = appDao.insertBonPotongan(potongan)
    override suspend fun deleteBonPotongan(potongan: BonPotongan) = appDao.deleteBonPotongan(potongan)

    // === Snapshot Periode ===
    override val allSnapshotPeriode: Flow<List<SnapshotPeriode>> = appDao.getAllSnapshotPeriode()
    override suspend fun getAllSnapshotPeriodeList() = appDao.getAllSnapshotPeriodeList()
    override suspend fun getSnapshotPeriode(periode: String, teknisiId: Int) = appDao.getSnapshotPeriode(periode, teknisiId)
    override suspend fun getLatestSnapshotForTechnician(teknisiId: Int) = appDao.getLatestSnapshotForTechnician(teknisiId)
    override suspend fun insertSnapshotPeriode(snapshot: SnapshotPeriode) = appDao.insertSnapshotPeriode(snapshot)
    override suspend fun deleteSnapshotPeriode(snapshot: SnapshotPeriode) = appDao.deleteSnapshotPeriode(snapshot)

    // === Snapshot Periode Revisions ===
    override val allSnapshotPeriodeRevisions: Flow<List<SnapshotPeriodeRevision>> = appDao.getAllSnapshotPeriodeRevisions()
    override suspend fun getAllSnapshotPeriodeRevisionsList() = appDao.getAllSnapshotPeriodeRevisionsList()
    override suspend fun getSnapshotPeriodeRevisionsFor(periode: String, teknisiId: Int) = appDao.getSnapshotPeriodeRevisionsFor(periode, teknisiId)
    override suspend fun insertSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision) = appDao.insertSnapshotPeriodeRevision(revision)
    override suspend fun deleteSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision) = appDao.deleteSnapshotPeriodeRevision(revision)

    // === Lokasi Cek ===
    override val allLokasiCek: Flow<List<LokasiCek>> = appDao.getAllLokasiCek()
    override suspend fun getAllLokasiCekList() = appDao.getAllLokasiCekList()
    override suspend fun getLokasiCekForTechInRange(teknisiId: Int, from: Long, to: Long) =
        appDao.getLokasiCekForTechInRange(teknisiId, from, to)
    override suspend fun insertLokasiCek(item: LokasiCek) = appDao.insertLokasiCek(item)
    override suspend fun deleteLokasiCek(item: LokasiCek) = appDao.deleteLokasiCek(item)

    // === Point Catalog ===
    override val allPointCatalogs: Flow<List<PointCatalog>> = appDao.getAllPointCatalogs()
    override suspend fun getAllPointCatalogsList() = appDao.getAllPointCatalogsList()
    override suspend fun getPointCatalogByJenis(jenis: String) = appDao.getPointCatalogByJenis(jenis)
    override suspend fun getPointCatalogById(id: Int) = appDao.getPointCatalogById(id)
    override suspend fun insertPointCatalog(item: PointCatalog) = appDao.insertPointCatalog(item)
    override suspend fun updatePointCatalog(item: PointCatalog) = appDao.updatePointCatalog(item)
    override suspend fun deletePointCatalog(item: PointCatalog) = appDao.deletePointCatalog(item)

    // === Point Suggestions ===
    override val allPointSuggestions: Flow<List<PointSuggestion>> = appDao.getAllPointSuggestions()
    override suspend fun getAllPointSuggestionsList() = appDao.getAllPointSuggestionsList()
    override suspend fun getPointSuggestionByRepairId(repairId: Int) = appDao.getPointSuggestionByRepairId(repairId)
    override suspend fun getPointSuggestionById(id: Int) = appDao.getPointSuggestionById(id)
    override suspend fun insertPointSuggestion(item: PointSuggestion) = appDao.insertPointSuggestion(item)
    override suspend fun updatePointSuggestion(item: PointSuggestion) = appDao.updatePointSuggestion(item)
    override suspend fun deletePointSuggestion(item: PointSuggestion) = appDao.deletePointSuggestion(item)
}

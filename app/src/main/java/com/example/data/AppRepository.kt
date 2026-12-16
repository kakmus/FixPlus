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
}

package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.example.data.*
import com.example.domain.model.RepairStatus
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result) {}
    }
    addOnFailureListener { exception ->
        if (cont.isActive) cont.resumeWithException(exception)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}

enum class CloudSyncStatus {
    RUNNING,
    SUCCESS,
    ERROR,
    OFFLINE
}

sealed class CloudUserLookupResult {
    data class Found(val user: User) : CloudUserLookupResult()
    data object NotFound : CloudUserLookupResult()
    data object Unavailable : CloudUserLookupResult()
}

data class CloudSyncUiState(
    val isSyncing: Boolean = false,
    val isConnected: Boolean = true,
    val isOnline: Boolean = true,
    val lastSyncAt: Long = 0L,
    val connectedDevicesCount: Int = 1,
    val lastMessage: String? = null,
    val lastError: String? = null,
    val totalSyncedItems: Int = 0
) {
    val status: CloudSyncStatus
        get() = when {
            !isOnline || !isConnected -> CloudSyncStatus.OFFLINE
            isSyncing -> CloudSyncStatus.RUNNING
            lastError != null -> CloudSyncStatus.ERROR
            else -> CloudSyncStatus.SUCCESS
        }
}

class FirestoreSyncManager(
    context: Context,
    private val appDao: AppDao
) {
    private val appContext = context.applicationContext

    companion object {
        private const val TAG = "FirestoreSyncManager"
        private const val PREFS_NAME = "firestore_sync_prefs"
        private const val KEY_DEVICE_ID = "sync_device_id"
        private const val KEY_LAST_SYNC_AT = "last_sync_timestamp"
        private const val KEY_PENDING_DELETES = "pending_deletes"
        private const val KEY_TOMBSTONES = "persisted_tombstones"
        private const val TOMBSTONE_COLLECTION = "deleted_items"
        private const val LOCAL_TOMBSTONE_GRACE_MS = 120_000L
        const val OWNER_EMAIL = "itiga.gt@gmail.com"

        fun isOwnerEmail(email: String?): Boolean =
            email?.trim()?.equals(OWNER_EMAIL, ignoreCase = true) == true

        @Volatile
        private var INSTANCE: FirestoreSyncManager? = null

        fun getInstance(context: Context): FirestoreSyncManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: FirestoreSyncManager(
                    context = context.applicationContext,
                    appDao = AppDatabase.getDatabase(context.applicationContext).appDao()
                ).also { INSTANCE = it }
            }
        }
    }

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val prefsLock = Any()

    val deviceId: String = synchronized(prefsLock) {
        prefs.getString(KEY_DEVICE_ID, null) ?: run {
            val newId = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, newId).apply()
            newId
        }
    }

    private val firestoreDbId: String by lazy {
        val resId = appContext.resources.getIdentifier("firestore_database_id", "string", appContext.packageName)
        if (resId != 0) appContext.getString(resId) else "ai-studio-android-servishp-25c455cb-8158-4fd1-8c81-222ab104180e"
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            val app = FirebaseApp.getInstance()
            FirebaseFirestore.getInstance(app, firestoreDbId)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal menginisialisasi Firestore dengan database ID: $firestoreDbId", e)
            null
        }
    }

    private val syncScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private val remoteApplyDepth = AtomicInteger(0)
    private val activeSyncOps = AtomicInteger(0)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun checkNetworkAvailable(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    private fun updateOnlineState(online: Boolean, triggerSyncOnReconnect: Boolean = false) {
        val wasOnline = _syncUiState.value.isOnline
        _syncUiState.value = _syncUiState.value.copy(
            isOnline = online,
            isSyncing = if (!online) false else activeSyncOps.get() > 0
        )
        if (triggerSyncOnReconnect && !wasOnline && online && firestore != null) {
            syncScope.launch { syncAllNow() }
        }
    }

    private fun registerNetworkMonitor() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        unregisterNetworkMonitor()
        updateOnlineState(checkNetworkAvailable())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                updateOnlineState(true, triggerSyncOnReconnect = true)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                updateOnlineState(validated, triggerSyncOnReconnect = validated)
            }

            override fun onLost(network: Network) {
                updateOnlineState(checkNetworkAvailable())
            }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (e: Exception) {
            Log.w(TAG, "Gagal memantau status jaringan", e)
        }
    }

    private fun unregisterNetworkMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    private suspend inline fun <T> withSyncOperation(block: () -> T): T {
        activeSyncOps.incrementAndGet()
        if (_syncUiState.value.isOnline) {
            _syncUiState.value = _syncUiState.value.copy(isSyncing = true)
        }
        return try {
            block()
        } finally {
            val remaining = activeSyncOps.decrementAndGet().coerceAtLeast(0)
            _syncUiState.value = _syncUiState.value.copy(
                isSyncing = remaining > 0 && _syncUiState.value.isOnline
            )
        }
    }

    private val _syncUiState = MutableStateFlow(
        CloudSyncUiState(
            lastSyncAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L),
            isConnected = firestore != null,
            isOnline = checkNetworkAvailable()
        )
    )
    val syncUiState: StateFlow<CloudSyncUiState> = _syncUiState.asStateFlow()

    private val activeListeners = mutableListOf<ListenerRegistration>()
    private var startSyncJob: Job? = null
    private var heartbeatJob: Job? = null

    private val tombstones = ConcurrentHashMap<String, Long>()
    private val inFlightDeleteJobs: MutableSet<Job> = ConcurrentHashMap.newKeySet()

    private fun trackDeleteJob(block: suspend CoroutineScope.() -> Unit) {
        val job = syncScope.launch {
            withSyncOperation { block() }
        }
        inFlightDeleteJobs.add(job)
        job.invokeOnCompletion { inFlightDeleteJobs.remove(job) }
    }

    init {
        hydrateLocalTombstones()
    }

    private val isApplyingRemoteUpdate: Boolean
        get() = remoteApplyDepth.get() > 0

    private suspend inline fun <T> withRemoteApply(block: () -> T): T {
        remoteApplyDepth.incrementAndGet()
        return try {
            block()
        } finally {
            remoteApplyDepth.decrementAndGet()
        }
    }

    // =========================================================================
    // STABLE & SANITIZED DOCUMENT IDS
    // =========================================================================
    fun sanitizeDocId(raw: String): String =
        raw.trim().replace("/", "_").ifBlank { "item_${System.currentTimeMillis()}" }

    fun repairDocId(r: RepairRecord): String =
        sanitizeDocId(r.serviceId.ifBlank { "SRV-${r.createdAt / 1000}" })

    fun partDocId(p: SparePart): String =
        sanitizeDocId("part_" + p.sku.ifBlank { p.name.lowercase().trim().replace("\\s+".toRegex(), "_") })

    fun custDocId(c: Customer): String =
        sanitizeDocId("cust_" + c.phone.filter { it.isDigit() }.ifBlank { c.name.lowercase().trim().replace("\\s+".toRegex(), "_") })

    fun txDocId(t: Transaction): String =
        sanitizeDocId(t.invoiceNumber.ifBlank { "INV-${t.timestamp / 1000}" })

    fun techDocId(t: Technician): String =
        sanitizeDocId("tech_" + t.name.lowercase().trim().replace("\\s+".toRegex(), "_"))

    fun preOrderDocId(o: PreOrder): String = "po_${o.createdAt}"
    fun requestedItemDocId(i: RequestedItem): String = "req_${i.createdAt}"
    fun noteDocId(n: NoteReminder): String = "note_${n.createdAt}"
    fun cashDrawerSessionDocId(s: CashDrawerSession): String = sanitizeDocId(s.sessionCode)
    fun cashDrawerMovementDocId(m: CashDrawerMovement): String = "cdm_${m.createdAt}"
    fun payrollConfigDocId(): String = "default"
    fun employeeAttendanceDocId(a: EmployeeAttendance): String = sanitizeDocId(a.attendanceCode)
    fun employeeRequestDocId(r: EmployeeRequest): String = sanitizeDocId(r.requestCode)
    fun employeeAnnouncementDocId(ann: EmployeeAnnouncement): String = sanitizeDocId(ann.announcementCode.ifBlank { "ann_${ann.createdAt}" })
    fun weeklyPayrollDocId(p: WeeklyPayrollRecord): String = sanitizeDocId(p.payrollCode)
    fun pointAdjustmentDocId(pa: PointAdjustment): String = "pa_${pa.createdAt}_${pa.repairId}"
    fun ijinDocId(item: Ijin): String = "ijin_${item.teknisiId}_${item.tanggal}"
    fun bonDocId(item: Bon): String = "bon_${item.teknisiId}_${item.tanggal}"
    fun bonPotonganDocId(item: BonPotongan): String = "bonpot_${item.bonId}_${item.tanggal}"
    fun snapshotPeriodeDocId(item: SnapshotPeriode): String =
        sanitizeDocId("snap_${item.periode}_${item.teknisiId}")
    fun snapshotPeriodeRevisionDocId(item: SnapshotPeriodeRevision): String =
        sanitizeDocId("snaprev_${item.waktu}_${item.periode}_${item.teknisiId}")
    fun lokasiCekDocId(item: LokasiCek): String =
        sanitizeDocId("lokcek_${item.teknisiId}_${item.waktu}_${item.jenis.name}")
    fun pointCatalogDocId(item: PointCatalog): String =
        sanitizeDocId("pcat_" + item.jenisServis.trim().lowercase(Locale.ROOT).replace("\\s+".toRegex(), "_"))
    fun pointSuggestionDocId(item: PointSuggestion, repair: RepairRecord? = null): String =
        sanitizeDocId("psug_" + (repair?.let { repairDocId(it) } ?: "r_${item.repairId}"))

    fun serviceProductDocId(s: ServiceProduct): String =
        sanitizeDocId("sp_" + s.name.lowercase().trim().replace("\\s+".toRegex(), "_"))

    fun userDocId(emailOrUsername: String): String =
        sanitizeDocId("user_" + emailOrUsername.trim().lowercase(Locale.ROOT))

    fun userDocId(u: User): String = userDocId(u.username)

    // =========================================================================
    // TOMBSTONE (PENANDA HAPUS) — mencegah data terhapus muncul lagi saat sync
    // =========================================================================
    private fun tKey(collection: String, docId: String) = "$collection|$docId"
    private fun tDocId(collection: String, docId: String) = sanitizeDocId("${collection}__$docId")

    private fun parseTombKey(key: String): Pair<String, String>? {
        val firstSep = key.indexOf('|')
        if (firstSep <= 0 || firstSep >= key.lastIndex) return null
        return key.substring(0, firstSep) to key.substring(firstSep + 1)
    }

    private fun parseTimedEntry(entry: String): Triple<String, String, Long>? {
        val firstSep = entry.indexOf('|')
        val lastSep = entry.lastIndexOf('|')
        if (firstSep <= 0 || lastSep <= firstSep + 1 || lastSep >= entry.lastIndex) return null
        val collection = entry.substring(0, firstSep)
        val docId = entry.substring(firstSep + 1, lastSep)
        val ts = entry.substring(lastSep + 1).toLongOrNull() ?: 0L
        return Triple(collection, docId, ts)
    }

    private fun normalizeText(value: Any?): String =
        (value as? String)?.trim()?.lowercase(Locale.ROOT)?.replace("\\s+".toRegex(), " ") ?: ""

    private fun normalizeDigits(value: Any?): String =
        (value as? String)?.filter { it.isDigit() } ?: ""

    private fun isTombstoned(collection: String, docId: String): Boolean {
        val safe = sanitizeDocId(docId)
        val exactKey = tKey(collection, safe)
        if (tombstones.containsKey(exactKey)) return true
        val prefix = "$collection|"
        return tombstones.keys.any { key ->
            key.startsWith(prefix) && key.substring(prefix.length).equals(safe, ignoreCase = true)
        }
    }

    private fun hydrateLocalTombstones() {
        synchronized(prefsLock) {
            val savedTombs = prefs.getStringSet(KEY_TOMBSTONES, emptySet()) ?: emptySet()
            for (entry in savedTombs) {
                val (col, docId, ts) = parseTimedEntry(entry) ?: continue
                tombstones[tKey(col, docId)] = ts
            }
            val pending = prefs.getStringSet(KEY_PENDING_DELETES, emptySet()) ?: emptySet()
            for (entry in pending) {
                val (col, docId, ts) = parseTimedEntry(entry) ?: continue
                tombstones[tKey(col, docId)] = ts
            }
        }
    }

    private fun persistTombstonesLocked() {
        val serialized = tombstones.entries.map { (k, ts) -> "$k|$ts" }.toSet()
        prefs.edit().putStringSet(KEY_TOMBSTONES, serialized).apply()
    }

    private fun recordTombstone(collection: String, rawDocId: String, ts: Long) {
        val docId = sanitizeDocId(rawDocId)
        synchronized(prefsLock) {
            val key = tKey(collection, docId)
            val prev = tombstones[key]
            if (prev == null || ts >= prev) {
                tombstones[key] = ts
                persistTombstonesLocked()
            }
        }
    }

    private fun removeTombstoneLocal(collection: String, rawDocId: String): List<String> {
        val docId = sanitizeDocId(rawDocId)
        val prefix = "$collection|"
        synchronized(prefsLock) {
            val matchingKeys = tombstones.keys.filter { key ->
                key.startsWith(prefix) && key.substring(prefix.length).equals(docId, ignoreCase = true)
            }
            val removedIds = linkedSetOf<String>()
            for (key in matchingKeys) {
                tombstones.remove(key)
                removedIds.add(key.substring(prefix.length))
            }
            val pending = (prefs.getStringSet(KEY_PENDING_DELETES, emptySet()) ?: emptySet()).toMutableSet()
            val pendingRemoved = pending.removeAll { entry ->
                val parsed = parseTimedEntry(entry)
                val match = parsed != null && parsed.first == collection && parsed.second.equals(docId, ignoreCase = true)
                if (match) removedIds.add(parsed!!.second)
                match
            }
            if (matchingKeys.isNotEmpty()) persistTombstonesLocked()
            if (pendingRemoved) prefs.edit().putStringSet(KEY_PENDING_DELETES, pending).apply()
            return removedIds.toList()
        }
    }

    private fun loadPendingDeletes(): List<String> = synchronized(prefsLock) {
        (prefs.getStringSet(KEY_PENDING_DELETES, emptySet()) ?: emptySet()).toList()
    }

    private fun addPendingDelete(entry: String) = synchronized(prefsLock) {
        val pending = (prefs.getStringSet(KEY_PENDING_DELETES, emptySet()) ?: emptySet()).toMutableSet()
        pending.add(entry)
        prefs.edit().putStringSet(KEY_PENDING_DELETES, pending).apply()
    }

    private fun removePendingDelete(collection: String, docId: String) = synchronized(prefsLock) {
        val pending = (prefs.getStringSet(KEY_PENDING_DELETES, emptySet()) ?: emptySet()).toMutableSet()
        if (pending.removeAll { it.startsWith("$collection|$docId|") }) {
            prefs.edit().putStringSet(KEY_PENDING_DELETES, pending).apply()
        }
    }

    private suspend fun clearTombstoneSuspend(db: FirebaseFirestore, collection: String, rawDocId: String) {
        val docId = sanitizeDocId(rawDocId)
        val removedIds = removeTombstoneLocal(collection, docId)
        if (removedIds.isEmpty()) return
        for (removedId in removedIds) {
            try {
                db.collection(TOMBSTONE_COLLECTION).document(tDocId(collection, removedId)).delete().await()
            } catch (e: Exception) {
                Log.w(TAG, "Gagal menghapus tombstone $collection/$removedId", e)
            }
        }
    }

    private suspend fun flushPendingDeletes(db: FirebaseFirestore) {
        for (entry in loadPendingDeletes()) {
            val (col, docId, ts) = parseTimedEntry(entry) ?: continue
            runCloudDelete(db, col, docId, if (ts > 0L) ts else System.currentTimeMillis())
        }
    }

    private suspend fun runCloudDelete(db: FirebaseFirestore, collection: String, rawDocId: String, ts: Long): Boolean {
        val docId = sanitizeDocId(rawDocId)
        return try {
            val batch = db.batch()
            batch.set(
                db.collection(TOMBSTONE_COLLECTION).document(tDocId(collection, docId)),
                mapOf(
                    "collection" to collection,
                    "docId" to docId,
                    "deletedAt" to ts,
                    "sourceDeviceId" to deviceId
                )
            )
            batch.delete(db.collection(collection).document(docId))
            batch.commit().await()
            removePendingDelete(collection, docId)
            updateSyncTimestamp()
            true
        } catch (e: Exception) {
            val msg = "Gagal menghapus data di cloud ($collection/$docId): ${e.localizedMessage ?: "Cek koneksi internet"}"
            Log.e(TAG, msg, e)
            _syncUiState.value = _syncUiState.value.copy(lastError = msg)
            false
        }
    }

    private suspend fun applyLocalDeletion(collection: String, rawDocId: String) {
        val docId = sanitizeDocId(rawDocId)
        withRemoteApply {
            when (collection) {
                "repairs" -> appDao.getAllRepairsList()
                    .filter { repairDocId(it) == docId }
                    .forEach { appDao.deleteRepairRecord(it) }
                "spare_parts" -> appDao.getAllSparePartsList()
                    .filter { partDocId(it) == docId }
                    .forEach { appDao.deleteSparePart(it) }
                "customers" -> appDao.getAllCustomersList()
                    .filter { custDocId(it) == docId }
                    .forEach { appDao.deleteCustomer(it) }
                "transactions" -> appDao.getAllTransactionsList()
                    .filter { txDocId(it) == docId }
                    .forEach { appDao.deleteTransaction(it) }
                "technicians" -> appDao.getAllTechniciansList()
                    .filter { techDocId(it) == docId }
                    .forEach { appDao.deleteTechnician(it) }
                "pre_orders" -> appDao.getAllPreOrdersList()
                    .filter { preOrderDocId(it) == docId }
                    .forEach { appDao.deletePreOrder(it) }
                "requested_items" -> appDao.getAllRequestedItemsList()
                    .filter { requestedItemDocId(it) == docId }
                    .forEach { appDao.deleteRequestedItem(it) }
                "note_reminders" -> appDao.getAllNoteRemindersList()
                    .filter { noteDocId(it) == docId }
                    .forEach { appDao.deleteNoteReminder(it) }
                "service_products" -> appDao.getAllServiceProductsList()
                    .filter { serviceProductDocId(it) == docId }
                    .forEach { appDao.deleteServiceProduct(it) }
                "cash_drawer_sessions" -> appDao.getAllCashDrawerSessionsList()
                    .filter { cashDrawerSessionDocId(it) == docId }
                    .forEach { appDao.deleteCashDrawerSession(it) }
                "cash_drawer_movements" -> appDao.getAllCashDrawerMovementsList()
                    .filter { cashDrawerMovementDocId(it) == docId }
                    .forEach { appDao.deleteCashDrawerMovement(it) }
                "employee_attendances" -> appDao.getAllEmployeeAttendancesList()
                    .filter { employeeAttendanceDocId(it) == docId }
                    .forEach { appDao.deleteEmployeeAttendance(it) }
                "employee_requests" -> appDao.getAllEmployeeRequestsList()
                    .filter { employeeRequestDocId(it) == docId }
                    .forEach { appDao.deleteEmployeeRequest(it) }
                "employee_announcements" -> appDao.getAllEmployeeAnnouncementsList()
                    .filter { employeeAnnouncementDocId(it) == docId }
                    .forEach { appDao.deleteEmployeeAnnouncement(it) }
                "weekly_payrolls" -> appDao.getAllWeeklyPayrollsList()
                    .filter {
                        weeklyPayrollDocId(it) == docId &&
                            !it.status.equals(com.example.domain.EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)
                    }
                    .forEach { appDao.deleteWeeklyPayroll(it) }
                "point_adjustments" -> appDao.getAllPointAdjustmentsList()
                    .filter { pointAdjustmentDocId(it) == docId }
                    .forEach { appDao.deletePointAdjustment(it) }
                "ijin" -> appDao.getAllIjinList()
                    .filter { ijinDocId(it) == docId }
                    .forEach { appDao.deleteIjin(it) }
                "bon" -> appDao.getAllBonList()
                    .filter { bonDocId(it) == docId }
                    .forEach { appDao.deleteBon(it) }
                "bon_potongan" -> appDao.getAllBonPotonganList()
                    .filter { bonPotonganDocId(it) == docId }
                    .forEach { appDao.deleteBonPotongan(it) }
                "snapshot_periode" -> appDao.getAllSnapshotPeriodeList()
                    .filter { snapshotPeriodeDocId(it) == docId }
                    .forEach { appDao.deleteSnapshotPeriode(it) }
                "snapshot_periode_revisions" -> appDao.getAllSnapshotPeriodeRevisionsList()
                    .filter { snapshotPeriodeRevisionDocId(it) == docId }
                    .forEach { appDao.deleteSnapshotPeriodeRevision(it) }
                "lokasi_cek" -> appDao.getAllLokasiCekList()
                    .filter { lokasiCekDocId(it) == docId }
                    .forEach { appDao.deleteLokasiCek(it) }
                "point_catalog" -> appDao.getAllPointCatalogsList()
                    .filter { pointCatalogDocId(it) == docId }
                    .forEach { appDao.deletePointCatalog(it) }
                "point_suggestions" -> {
                    val repairsById = appDao.getAllRepairsList().associateBy { it.id }
                    appDao.getAllPointSuggestionsList()
                        .filter { pointSuggestionDocId(it, repairsById[it.repairId]) == docId }
                        .forEach { appDao.deletePointSuggestion(it) }
                }
                "users" -> appDao.getAllUsers().first()
                    .filter { !isOwnerEmail(it.username) && userDocId(it).equals(docId, ignoreCase = true) }
                    .forEach { appDao.deleteUser(it) }
            }
        }
    }

    private suspend fun handleTombstoneDoc(doc: DocumentSnapshot): String? {
        val data = doc.data ?: return null
        val collection = data["collection"] as? String ?: return null
        val docId = sanitizeDocId(data["docId"] as? String ?: return null)
        val deletedAt = (data["deletedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        recordTombstone(collection, docId, deletedAt)
        applyLocalDeletion(collection, docId)
        return tKey(collection, docId)
    }

    private suspend fun getFreshCollection(db: FirebaseFirestore, collection: String): Pair<QuerySnapshot, Boolean> {
        return try {
            db.collection(collection).get(Source.SERVER).await() to true
        } catch (_: Exception) {
            db.collection(collection).get(Source.DEFAULT).await() to false
        }
    }

    private fun registerTombstoneListener(db: FirebaseFirestore) {
        val listener = db.collection(TOMBSTONE_COLLECTION).addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            val changes = snapshot.documentChanges
            if (changes.isEmpty()) return@addSnapshotListener
            syncScope.launch {
                for (change in changes) {
                    if (change.type == DocumentChange.Type.REMOVED) {
                        val d = change.document.data
                        val c = d["collection"] as? String
                        val i = d["docId"] as? String
                        if (c != null && i != null) removeTombstoneLocal(c, i)
                    } else {
                        handleTombstoneDoc(change.document)
                    }
                }
            }
        }
        synchronized(activeListeners) { activeListeners.add(listener) }
    }

    private fun registerCollectionListener(
        db: FirebaseFirestore,
        collection: String,
        applyDoc: suspend (DocumentSnapshot) -> Unit
    ) {
        val listener = db.collection(collection).addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Error realtime listener koleksi $collection", error)
                return@addSnapshotListener
            }
            val changes = snapshot?.documentChanges ?: return@addSnapshotListener
            if (changes.isEmpty()) return@addSnapshotListener
            syncScope.launch {
                try {
                    withRemoteApply {
                        var appliedAny = false
                        for (change in changes) {
                            val doc = change.document
                            when (change.type) {
                                DocumentChange.Type.REMOVED -> {
                                    applyLocalDeletion(collection, doc.id)
                                    appliedAny = true
                                }
                                DocumentChange.Type.ADDED,
                                DocumentChange.Type.MODIFIED -> {
                                    if (doc.metadata.hasPendingWrites()) continue
                                    if (isTombstoned(collection, doc.id)) {
                                        applyLocalDeletion(collection, doc.id)
                                        continue
                                    }
                                    applyDoc(doc)
                                    appliedAny = true
                                }
                            }
                        }
                        if (appliedAny) updateSyncTimestamp()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error menerapkan perubahan remote untuk $collection", e)
                }
            }
        }
        synchronized(activeListeners) { activeListeners.add(listener) }
    }

    fun startRealtimeSync() {
        val db = firestore
        if (db == null) {
            _syncUiState.value = _syncUiState.value.copy(
                isConnected = false,
                lastError = "Firebase Firestore belum terhubung"
            )
            return
        }

        stopRealtimeSync()
        registerNetworkMonitor()

        // Pastikan pending delete & tombstone selesai diproses SEBELUM listener koleksi aktif
        // agar cache lama Firestore tidak menghidupkan kembali data yang sudah dihapus.
        startSyncJob = syncScope.launch {
            try {
                syncAllNow(isInitial = true)
            } catch (e: Exception) {
                Log.e(TAG, "Gagal sinkronisasi awal", e)
            }
            if (!isActive) return@launch
            registerTombstoneListener(db)
            registerCollectionListener(db, "repairs", ::applyRemoteRepair)
            registerCollectionListener(db, "spare_parts", ::applyRemoteSparePart)
            registerCollectionListener(db, "customers", ::applyRemoteCustomer)
            registerCollectionListener(db, "transactions", ::applyRemoteTransaction)
            registerCollectionListener(db, "technicians", ::applyRemoteTechnician)
            registerCollectionListener(db, "pre_orders", ::applyRemotePreOrder)
            registerCollectionListener(db, "requested_items", ::applyRemoteRequestedItem)
            registerCollectionListener(db, "note_reminders", ::applyRemoteNoteReminder)
            registerCollectionListener(db, "service_products", ::applyRemoteServiceProduct)
            registerCollectionListener(db, "cash_drawer_sessions", ::applyRemoteCashDrawerSession)
            registerCollectionListener(db, "cash_drawer_movements", ::applyRemoteCashDrawerMovement)
            registerCollectionListener(db, "payroll_configs", ::applyRemotePayrollConfig)
            registerCollectionListener(db, "employee_attendances", ::applyRemoteEmployeeAttendance)
            registerCollectionListener(db, "employee_requests", ::applyRemoteEmployeeRequest)
            registerCollectionListener(db, "employee_announcements", ::applyRemoteEmployeeAnnouncement)
            registerCollectionListener(db, "weekly_payrolls", ::applyRemoteWeeklyPayroll)
            registerCollectionListener(db, "point_adjustments", ::applyRemotePointAdjustment)
            registerCollectionListener(db, "ijin", ::applyRemoteIjin)
            registerCollectionListener(db, "bon", ::applyRemoteBon)
            registerCollectionListener(db, "bon_potongan", ::applyRemoteBonPotongan)
            registerCollectionListener(db, "snapshot_periode", ::applyRemoteSnapshotPeriode)
            registerCollectionListener(db, "snapshot_periode_revisions", ::applyRemoteSnapshotPeriodeRevision)
            registerCollectionListener(db, "lokasi_cek", ::applyRemoteLokasiCek)
            registerCollectionListener(db, "point_catalog", ::applyRemotePointCatalog)
            registerCollectionListener(db, "point_suggestions", ::applyRemotePointSuggestion)
            registerCollectionListener(db, "users", ::applyRemoteUser)
            registerHeartbeat(db)
        }
    }

    fun stopRealtimeSync() {
        startSyncJob?.cancel()
        startSyncJob = null
        synchronized(activeListeners) {
            activeListeners.forEach { it.remove() }
            activeListeners.clear()
        }
        heartbeatJob?.cancel()
        heartbeatJob = null
        unregisterNetworkMonitor()
    }

    // === HEARTBEAT & MULTI-DEVICE TRACKING ===
    private fun registerHeartbeat(db: FirebaseFirestore) {
        val deviceName = "${Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }} ${Build.MODEL}"
        val deviceDoc = db.collection("device_sessions").document("device_$deviceId")

        heartbeatJob = syncScope.launch {
            while (isActive) {
                try {
                    val data = mapOf(
                        "deviceId" to deviceId,
                        "deviceName" to deviceName,
                        "lastActive" to System.currentTimeMillis()
                    )
                    deviceDoc.set(data, SetOptions.merge())
                } catch (e: Exception) {
                    Log.w(TAG, "Gagal mengirim heartbeat perangkat", e)
                }
                delay(60_000L)
            }
        }

        val listener = db.collection("device_sessions").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            val threshold = System.currentTimeMillis() - (10 * 60 * 1000L)
            var activeCount = 0
            for (doc in snapshot.documents) {
                val lastActive = doc.getLong("lastActive") ?: 0L
                if (lastActive >= threshold) activeCount++
            }
            _syncUiState.value = _syncUiState.value.copy(
                connectedDevicesCount = activeCount.coerceAtLeast(1)
            )
        }
        synchronized(activeListeners) { activeListeners.add(listener) }
    }

    // =========================================================================
    // REMOTE -> LOCAL APPLIERS
    // =========================================================================
    private suspend fun applyRemoteRepair(doc: DocumentSnapshot) {
        if (isTombstoned("repairs", doc.id)) return
        val data = doc.data ?: return
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt

        val existing = appDao.getRepairByCreatedAt(createdAt)
        val remoteHistoryJson = data["statusHistoryJson"] as? String ?: "[]"
        val mergedHistoryJson = com.example.domain.RepairListHelper.mergeStatusHistory(
            localJson = existing?.statusHistoryJson,
            remoteJson = remoteHistoryJson
        )
        val normalizedRemoteHistory = com.example.domain.RepairListHelper.normalizeStatusHistoryJson(remoteHistoryJson)
        if (existing != null && existing.updatedAt >= updatedAt) {
            val normalizedLocalHistory = com.example.domain.RepairListHelper.normalizeStatusHistoryJson(existing.statusHistoryJson)
            if (mergedHistoryJson != normalizedLocalHistory) {
                val patched = existing.copy(statusHistoryJson = mergedHistoryJson)
                appDao.insertRepairRecord(patched)
                if (mergedHistoryJson != normalizedRemoteHistory) {
                    pushRepair(patched)
                }
            }
            return
        }

        val customerName = data["customerName"] as? String ?: "Umum"
        val customerPhone = data["customerPhone"] as? String ?: ""
        val localCustomer = if (customerPhone.isNotBlank()) {
            appDao.getCustomerByPhone(customerPhone)
        } else {
            appDao.getCustomerByName(customerName)
        }

        val technicianName = data["technicianName"] as? String
        val localTech = technicianName?.let { appDao.getTechnicianByName(it) }

        val repairStatus = try {
            RepairStatus.valueOf(data["status"] as? String ?: "ANTRI")
        } catch (_: Exception) {
            RepairStatus.ANTRI
        }

        val savedRecord = RepairRecord(
            id = existing?.id ?: 0,
            customerId = localCustomer?.id,
            customerName = customerName,
            customerPhone = customerPhone,
            deviceModel = data["deviceModel"] as? String ?: "",
            serialOrImei = data["serialOrImei"] as? String ?: "",
            damageDescription = data["damageDescription"] as? String ?: "",
            status = repairStatus,
            technicianId = localTech?.id,
            technicianName = technicianName,
            serviceFee = (data["serviceFee"] as? Number)?.toDouble() ?: 0.0,
            usedPartsJson = data["usedPartsJson"] as? String ?: "[]",
            totalPrice = (data["totalPrice"] as? Number)?.toDouble() ?: 0.0,
            difficulty = data["difficulty"] as? String ?: "Sedang",
            notes = data["notes"] as? String ?: "",
            estimatedCost = (data["estimatedCost"] as? Number)?.toDouble(),
            downPayment = (data["downPayment"] as? Number)?.toDouble(),
            estimatedCompletionTime = data["estimatedCompletionTime"] as? String ?: "",
            createdByUser = data["createdByUser"] as? String ?: "",
            pointsReward = (data["pointsReward"] as? Number)?.toInt(),
            createdAt = createdAt,
            updatedAt = updatedAt,
            completedAt = (data["completedAt"] as? Number)?.toLong(),
            warrantyDays = (data["warrantyDays"] as? Number)?.toInt() ?: 0,
            isWarrantyClaim = data["isWarrantyClaim"] as? Boolean ?: false,
            awardedPoints = (data["awardedPoints"] as? Number)?.toInt(),
            pointsAwardedAt = (data["pointsAwardedAt"] as? Number)?.toLong(),
            pickedUpAt = if (data.containsKey("pickedUpAt")) {
                (data["pickedUpAt"] as? Number)?.toLong()
            } else {
                existing?.pickedUpAt
            },
            jenisServis = (data["jenisServis"] as? String)?.trim()?.takeIf { it.isNotBlank() },
            finalPrice = if (data.containsKey("finalPrice")) {
                (data["finalPrice"] as? Number)?.toDouble()
            } else {
                existing?.finalPrice
            },
            statusHistoryJson = mergedHistoryJson,
            waitingPartName = if (data.containsKey("waitingPartName")) {
                (data["waitingPartName"] as? String)?.trim() ?: ""
            } else {
                existing?.waitingPartName ?: ""
            }
        )
        val insertedId = appDao.insertRepairRecord(savedRecord)
        if (existing != null && mergedHistoryJson != normalizedRemoteHistory) {
            pushRepair(savedRecord.copy(id = if (savedRecord.id > 0) savedRecord.id else insertedId.toInt()))
        }
    }

    private suspend fun applyRemoteSparePart(doc: DocumentSnapshot) {
        if (isTombstoned("spare_parts", doc.id)) return
        val data = doc.data ?: return
        val name = data["name"] as? String ?: return
        val sku = data["sku"] as? String ?: ""

        val existing = if (sku.isNotBlank()) {
            appDao.getSparePartBySku(sku) ?: appDao.getSparePartByName(name)
        } else {
            appDao.getSparePartByName(name)
        }

        appDao.insertSparePart(
            SparePart(
                id = existing?.id ?: 0,
                name = name,
                sku = sku,
                stock = (data["stock"] as? Number)?.toInt() ?: 0,
                minStock = (data["minStock"] as? Number)?.toInt() ?: 5,
                costPrice = (data["costPrice"] as? Number)?.toDouble() ?: 0.0,
                sellPrice = (data["sellPrice"] as? Number)?.toDouble() ?: 0.0,
                location = data["location"] as? String ?: "",
                isShoppingSelected = data["isShoppingSelected"] as? Boolean ?: false,
                shoppingIgnoredUntil = (data["shoppingIgnoredUntil"] as? Number)?.toLong() ?: 0L
            )
        )
    }

    private suspend fun applyRemoteCustomer(doc: DocumentSnapshot) {
        if (isTombstoned("customers", doc.id)) return
        val data = doc.data ?: return
        val name = data["name"] as? String ?: return
        val phone = data["phone"] as? String ?: ""

        val existing = if (phone.isNotBlank()) {
            appDao.getCustomerByPhone(phone) ?: appDao.getCustomerByName(name)
        } else {
            appDao.getCustomerByName(name)
        }

        appDao.insertCustomer(
            Customer(
                id = existing?.id ?: 0,
                name = name,
                phone = phone,
                email = data["email"] as? String ?: "",
                address = data["address"] as? String ?: "",
                loyaltyPoints = (data["loyaltyPoints"] as? Number)?.toInt() ?: 0,
                createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        )
    }

    private suspend fun applyRemoteTransaction(doc: DocumentSnapshot) {
        if (isTombstoned("transactions", doc.id)) return
        val data = doc.data ?: return
        val invoiceNumber = data["invoiceNumber"] as? String ?: return

        val existing = appDao.getTransactionByInvoice(invoiceNumber)
        val status = try {
            PaymentStatus.valueOf(data["paymentStatus"] as? String ?: "LUNAS")
        } catch (_: Exception) {
            PaymentStatus.LUNAS
        }

        if (existing != null) {
            val updated = existing.copy(
                customerName = data["customerName"] as? String ?: existing.customerName,
                subtotal = (data["subtotal"] as? Number)?.toDouble() ?: existing.subtotal,
                discount = (data["discount"] as? Number)?.toDouble() ?: existing.discount,
                grandTotal = (data["grandTotal"] as? Number)?.toDouble() ?: existing.grandTotal,
                paymentMethod = data["paymentMethod"] as? String ?: existing.paymentMethod,
                paidAmount = (data["paidAmount"] as? Number)?.toDouble() ?: existing.paidAmount,
                changeAmount = (data["changeAmount"] as? Number)?.toDouble() ?: existing.changeAmount,
                itemsJson = data["itemsJson"] as? String ?: existing.itemsJson,
                paymentStatus = status,
                isVoided = data["isVoided"] as? Boolean ?: existing.isVoided,
                voidedBy = data["voidedBy"] as? String ?: existing.voidedBy,
                voidedAt = (data["voidedAt"] as? Number)?.toLong() ?: existing.voidedAt,
                voidReason = data["voidReason"] as? String ?: existing.voidReason
            )
            if (updated != existing) {
                appDao.insertTransaction(updated)
            }
            return
        }

        val customerName = data["customerName"] as? String ?: "Umum"
        val localCustomer = appDao.getCustomerByName(customerName)

        appDao.insertTransaction(
            Transaction(
                id = 0,
                invoiceNumber = invoiceNumber,
                repairRecordId = null,
                customerId = localCustomer?.id,
                customerName = customerName,
                subtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0,
                discount = (data["discount"] as? Number)?.toDouble() ?: 0.0,
                grandTotal = (data["grandTotal"] as? Number)?.toDouble() ?: 0.0,
                paymentMethod = data["paymentMethod"] as? String ?: "Tunai",
                paidAmount = (data["paidAmount"] as? Number)?.toDouble() ?: 0.0,
                changeAmount = (data["changeAmount"] as? Number)?.toDouble() ?: 0.0,
                itemsJson = data["itemsJson"] as? String ?: "[]",
                timestamp = (data["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                paymentStatus = status,
                isVoided = data["isVoided"] as? Boolean ?: false,
                voidedBy = data["voidedBy"] as? String,
                voidedAt = (data["voidedAt"] as? Number)?.toLong(),
                voidReason = data["voidReason"] as? String,
                createdBy = data["createdBy"] as? String ?: "Admin"
            )
        )
    }

    private suspend fun applyRemoteTechnician(doc: DocumentSnapshot) {
        if (isTombstoned("technicians", doc.id)) return
        val data = doc.data ?: return
        val name = data["name"] as? String ?: return
        val email = (data["userEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteUpdatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val existing = (if (email.isNotBlank()) appDao.getTechnicianByEmail(email) else null)
            ?: appDao.getTechnicianByName(name)
        if (existing != null && existing.updatedAt > remoteUpdatedAt && remoteUpdatedAt > 0L) return
        appDao.insertTechnician(
            Technician(
                id = existing?.id ?: 0,
                name = name,
                phone = data["phone"] as? String ?: existing?.phone ?: "",
                isAvailable = data["isAvailable"] as? Boolean ?: existing?.isAvailable ?: true,
                userEmail = email.ifBlank { existing?.userEmail ?: "" },
                dailyRate = (data["dailyRate"] as? Number)?.toDouble() ?: existing?.dailyRate ?: 0.0,
                jamMasuk = if (data.containsKey("jamMasuk")) (data["jamMasuk"] as? String)?.takeIf { it.isNotBlank() } else existing?.jamMasuk,
                jamIstirahatMulai = if (data.containsKey("jamIstirahatMulai")) (data["jamIstirahatMulai"] as? String)?.takeIf { it.isNotBlank() } else existing?.jamIstirahatMulai,
                jamIstirahatSelesai = if (data.containsKey("jamIstirahatSelesai")) (data["jamIstirahatSelesai"] as? String)?.takeIf { it.isNotBlank() } else existing?.jamIstirahatSelesai,
                jamPulang = if (data.containsKey("jamPulang")) (data["jamPulang"] as? String)?.takeIf { it.isNotBlank() } else existing?.jamPulang,
                updatedAt = remoteUpdatedAt
            )
        )
    }

    private suspend fun applyRemotePreOrder(doc: DocumentSnapshot) {
        if (isTombstoned("pre_orders", doc.id)) return
        val data = doc.data ?: return
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val existing = appDao.getPreOrderByCreatedAt(createdAt)
        appDao.insertPreOrder(
            PreOrder(
                id = existing?.id ?: 0,
                customerId = null,
                repairRecordId = null,
                customerName = data["customerName"] as? String ?: "",
                customerPhone = data["customerPhone"] as? String ?: "",
                dp = (data["dp"] as? Number)?.toDouble() ?: 0.0,
                itemName = data["itemName"] as? String ?: "",
                qty = (data["qty"] as? Number)?.toInt() ?: 1,
                status = data["status"] as? String ?: "Pending",
                notes = data["notes"] as? String ?: "",
                createdAt = createdAt
            )
        )
    }

    private suspend fun applyRemoteRequestedItem(doc: DocumentSnapshot) {
        if (isTombstoned("requested_items", doc.id)) return
        val data = doc.data ?: return
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val existing = appDao.getRequestedItemByCreatedAt(createdAt)
        appDao.insertRequestedItem(
            RequestedItem(
                id = existing?.id ?: 0,
                customerId = null,
                repairRecordId = null,
                itemName = data["itemName"] as? String ?: "",
                brandOrSpec = data["brandOrSpec"] as? String ?: "",
                qty = (data["qty"] as? Number)?.toInt() ?: 1,
                customerName = data["customerName"] as? String ?: "",
                customerPhone = data["customerPhone"] as? String ?: "",
                status = data["status"] as? String ?: "Baru",
                notes = data["notes"] as? String ?: "",
                createdAt = createdAt
            )
        )
    }

    private suspend fun applyRemoteNoteReminder(doc: DocumentSnapshot) {
        if (isTombstoned("note_reminders", doc.id)) return
        val data = doc.data ?: return
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt
        val existing = appDao.getNoteReminderByCreatedAt(createdAt)
        if (existing != null && existing.updatedAt >= updatedAt) return
        appDao.insertNoteReminder(
            NoteReminder(
                id = existing?.id ?: 0,
                title = data["title"] as? String ?: "",
                content = data["content"] as? String ?: "",
                category = data["category"] as? String ?: "Umum",
                priority = data["priority"] as? String ?: "Normal",
                isPinned = data["isPinned"] as? Boolean ?: false,
                isReminder = data["isReminder"] as? Boolean ?: false,
                reminderAt = (data["reminderAt"] as? Number)?.toLong(),
                isCompleted = data["isCompleted"] as? Boolean ?: false,
                completedAt = (data["completedAt"] as? Number)?.toLong(),
                linkedEntityRef = data["linkedEntityRef"] as? String ?: "",
                createdBy = data["createdBy"] as? String ?: "Admin",
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteCashDrawerSession(doc: DocumentSnapshot) {
        if (isTombstoned("cash_drawer_sessions", doc.id)) return
        val data = doc.data ?: return
        val sessionCode = (data["sessionCode"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id
        val openedAt = (data["openedAt"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: openedAt
        val existing = appDao.getCashDrawerSessionByCode(sessionCode)
        if (existing != null && existing.updatedAt >= updatedAt) return
        appDao.insertCashDrawerSession(
            CashDrawerSession(
                id = existing?.id ?: 0,
                sessionCode = sessionCode,
                status = data["status"] as? String ?: "OPEN",
                openedBy = data["openedBy"] as? String ?: "Kasir",
                openedByEmail = data["openedByEmail"] as? String ?: "",
                openedAt = openedAt,
                openingCash = (data["openingCash"] as? Number)?.toDouble() ?: 0.0,
                openingNotes = data["openingNotes"] as? String ?: "",
                closedBy = data["closedBy"] as? String,
                closedAt = (data["closedAt"] as? Number)?.toLong(),
                expectedCash = (data["expectedCash"] as? Number)?.toDouble(),
                actualCash = (data["actualCash"] as? Number)?.toDouble(),
                discrepancy = (data["discrepancy"] as? Number)?.toDouble(),
                closingNotes = data["closingNotes"] as? String ?: "",
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteCashDrawerMovement(doc: DocumentSnapshot) {
        if (isTombstoned("cash_drawer_movements", doc.id)) return
        val data = doc.data ?: return
        val sessionCode = (data["sessionCode"] as? String)?.takeIf { it.isNotBlank() } ?: return
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val existing = appDao.getCashDrawerMovementByCreatedAt(createdAt)
        if (existing != null) return
        appDao.insertCashDrawerMovement(
            CashDrawerMovement(
                id = 0,
                sessionCode = sessionCode,
                type = data["type"] as? String ?: "IN",
                amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
                category = data["category"] as? String ?: "Lainnya",
                notes = data["notes"] as? String ?: "",
                createdBy = data["createdBy"] as? String ?: "Admin",
                createdAt = createdAt
            )
        )
    }

    private suspend fun resolveLocalTechnicianIdForRemote(
        userEmail: String,
        technicianName: String
    ): Int {
        val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
        val cleanName = technicianName.trim().ifBlank { cleanEmail.substringBefore("@").ifBlank { "Teknisi" } }
        val existing = (if (cleanEmail.isNotBlank()) appDao.getTechnicianByEmail(cleanEmail) else null)
            ?: appDao.getTechnicianByName(cleanName)
        if (existing != null) {
            if (cleanEmail.isNotBlank() && existing.userEmail.isBlank()) {
                appDao.insertTechnician(existing.copy(userEmail = cleanEmail))
            }
            return existing.id
        }
        val insertedId = appDao.insertTechnician(
            Technician(
                id = 0,
                name = cleanName,
                phone = "",
                isAvailable = true,
                userEmail = cleanEmail,
                dailyRate = 0.0,
                updatedAt = System.currentTimeMillis()
            )
        )
        return insertedId.toInt()
    }

    private suspend fun applyRemotePayrollConfig(doc: DocumentSnapshot) {
        val data = doc.data ?: return
        val remoteUpdatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val existing = appDao.getPayrollConfigOnce()
        if (existing != null && existing.updatedAt >= remoteUpdatedAt) return
        appDao.insertPayrollConfig(
            PayrollConfig(
                id = 1,
                workStartHour = (data["workStartHour"] as? Number)?.toInt() ?: 9,
                workStartMinute = (data["workStartMinute"] as? Number)?.toInt() ?: 0,
                lateToleranceMinutes = (data["lateToleranceMinutes"] as? Number)?.toInt() ?: 15,
                pointValue = (data["pointValue"] as? Number)?.toDouble() ?: 2000.0,
                targetPoints = (data["targetPoints"] as? Number)?.toInt() ?: 50,
                targetBonusAmount = (data["targetBonusAmount"] as? Number)?.toDouble() ?: 50000.0,
                pointsLow = (data["pointsLow"] as? Number)?.toInt() ?: 10,
                pointsMedium = (data["pointsMedium"] as? Number)?.toInt() ?: 25,
                pointsHigh = (data["pointsHigh"] as? Number)?.toInt() ?: 50,
                absensiOtomatisAktif = data["absensiOtomatisAktif"] as? Boolean ?: existing?.absensiOtomatisAktif ?: false,
                shopLatitude = if (data.containsKey("shopLatitude")) (data["shopLatitude"] as? Number)?.toDouble() else existing?.shopLatitude,
                shopLongitude = if (data.containsKey("shopLongitude")) (data["shopLongitude"] as? Number)?.toDouble() else existing?.shopLongitude,
                attendanceRadiusMeters = (data["attendanceRadiusMeters"] as? Number)?.toInt() ?: existing?.attendanceRadiusMeters ?: 100,
                defaultBreakStart = (data["defaultBreakStart"] as? String)?.takeIf { it.isNotBlank() } ?: existing?.defaultBreakStart ?: "12:00",
                defaultBreakEnd = (data["defaultBreakEnd"] as? String)?.takeIf { it.isNotBlank() } ?: existing?.defaultBreakEnd ?: "13:00",
                defaultWorkEnd = (data["defaultWorkEnd"] as? String)?.takeIf { it.isNotBlank() } ?: existing?.defaultWorkEnd ?: "17:00",
                checkInIntervalMinutes = (data["checkInIntervalMinutes"] as? Number)?.toInt() ?: existing?.checkInIntervalMinutes ?: 5,
                checkOutIntervalMinutes = (data["checkOutIntervalMinutes"] as? Number)?.toInt() ?: existing?.checkOutIntervalMinutes ?: 10,
                postCheckoutVerifyMinutes = (data["postCheckoutVerifyMinutes"] as? Number)?.toInt() ?: existing?.postCheckoutVerifyMinutes ?: 60,
                updatedAt = remoteUpdatedAt
            )
        )
    }

    private suspend fun applyRemoteEmployeeAttendance(doc: DocumentSnapshot) {
        if (isTombstoned("employee_attendances", doc.id)) return
        val data = doc.data ?: return
        val attendanceCode = (data["attendanceCode"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id
        val dateKey = (data["dateKey"] as? String)?.takeIf { it.isNotBlank() } ?: return
        val techName = data["technicianName"] as? String ?: "Karyawan"
        val email = (data["userEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val checkInAt = (data["checkInAt"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: checkInAt

        val localTechId = resolveLocalTechnicianIdForRemote(email, techName)
        val existingByCode = appDao.getAttendanceByCode(attendanceCode)
        val existingByPersonDay = appDao.getAttendanceForTechnicianAndDate(localTechId, dateKey)
        val existing = existingByCode ?: existingByPersonDay
        if (existing != null && existing.updatedAt >= updatedAt) return

        val record = EmployeeAttendance(
            id = existing?.id ?: 0,
            attendanceCode = existing?.attendanceCode ?: attendanceCode,
            technicianId = localTechId,
            technicianName = techName,
            userEmail = email.ifBlank { existing?.userEmail ?: "" },
            dateKey = dateKey,
            weekCode = (data["weekCode"] as? String)?.takeIf { it.isNotBlank() }
                ?: com.example.domain.EmployeePayrollCalculator.getWorkWeekBounds(checkInAt).weekCode,
            checkInAt = minOf(checkInAt, existing?.checkInAt ?: checkInAt),
            checkOutAt = (data["checkOutAt"] as? Number)?.toLong() ?: existing?.checkOutAt,
            isLate = data["isLate"] as? Boolean ?: false,
            lateMinutes = (data["lateMinutes"] as? Number)?.toInt() ?: 0,
            status = data["status"] as? String ?: "HADIR",
            sumber = (data["sumber"] as? String)?.takeIf { it.isNotBlank() } ?: existing?.sumber ?: "MANUAL",
            checkOutSource = if (data.containsKey("checkOutSource")) (data["checkOutSource"] as? String)?.takeIf { it.isNotBlank() } else existing?.checkOutSource,
            notes = data["notes"] as? String ?: "",
            updatedAt = updatedAt
        )
        appDao.upsertAttendance(record)
    }

    private suspend fun applyRemoteEmployeeRequest(doc: DocumentSnapshot) {
        if (isTombstoned("employee_requests", doc.id)) return
        val data = doc.data ?: return
        val requestCode = (data["requestCode"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt
        val existing = appDao.getEmployeeRequestByCode(requestCode)
        if (existing != null && existing.updatedAt >= updatedAt) return

        val techName = data["technicianName"] as? String ?: "Karyawan"
        val email = (data["userEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val localTechId = resolveLocalTechnicianIdForRemote(email, techName)

        appDao.insertEmployeeRequest(
            EmployeeRequest(
                id = existing?.id ?: 0,
                requestCode = requestCode,
                technicianId = localTechId,
                technicianName = techName,
                userEmail = email.ifBlank { existing?.userEmail ?: "" },
                type = data["type"] as? String ?: "IZIN",
                status = data["status"] as? String ?: "PENDING",
                startDateKey = data["startDateKey"] as? String ?: "",
                endDateKey = data["endDateKey"] as? String ?: "",
                isPaidLeave = data["isPaidLeave"] as? Boolean ?: false,
                requestedAmount = (data["requestedAmount"] as? Number)?.toDouble() ?: 0.0,
                approvedWeeklyDeduction = (data["approvedWeeklyDeduction"] as? Number)?.toDouble() ?: 0.0,
                remainingAmount = (data["remainingAmount"] as? Number)?.toDouble() ?: 0.0,
                reason = data["reason"] as? String ?: "",
                adminNote = data["adminNote"] as? String ?: "",
                reviewedBy = data["reviewedBy"] as? String,
                reviewedAt = (data["reviewedAt"] as? Number)?.toLong(),
                createdAt = createdAt,
                updatedAt = updatedAt,
                subType = data["subType"] as? String ?: "",
                targetDateKey = data["targetDateKey"] as? String ?: "",
                proposedCheckInAt = (data["proposedCheckInAt"] as? Number)?.toLong(),
                proposedCheckOutAt = (data["proposedCheckOutAt"] as? Number)?.toLong(),
                proposedAttendanceStatus = data["proposedAttendanceStatus"] as? String ?: "",
                targetRepairId = (data["targetRepairId"] as? Number)?.toInt(),
                proposedPoints = (data["proposedPoints"] as? Number)?.toInt(),
                proposedWeekCode = data["proposedWeekCode"] as? String ?: ""
            )
        )
    }

    private suspend fun applyRemoteEmployeeAnnouncement(doc: DocumentSnapshot) {
        if (isTombstoned("employee_announcements", doc.id)) return
        val data = doc.data ?: return
        val announcementCode = (data["announcementCode"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt
        val existing = appDao.getEmployeeAnnouncementByCode(announcementCode)
        if (existing != null && existing.updatedAt >= updatedAt) return

        appDao.insertEmployeeAnnouncement(
            EmployeeAnnouncement(
                id = existing?.id ?: 0,
                announcementCode = announcementCode,
                title = data["title"] as? String ?: "",
                message = data["message"] as? String ?: "",
                isPinned = data["isPinned"] as? Boolean ?: false,
                createdBy = data["createdBy"] as? String ?: "Admin",
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteWeeklyPayroll(doc: DocumentSnapshot) {
        if (isTombstoned("weekly_payrolls", doc.id)) return
        val data = doc.data ?: return
        val payrollCode = (data["payrollCode"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id
        val weekCode = (data["weekCode"] as? String)?.takeIf { it.isNotBlank() } ?: return
        val remoteStatus = data["status"] as? String ?: "TERTUTUP"
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()

        val existing = appDao.getWeeklyPayrollByCode(payrollCode)
        // ATURAN KONFLIK WAJIB: Minggu berstatus DIBAYAR tidak boleh ditimpa data cloud yang belum DIBAYAR
        if (!com.example.domain.EmployeePayrollCalculator.shouldAcceptRemotePayroll(existing, remoteStatus, updatedAt)) {
            return
        }

        val techName = data["technicianName"] as? String ?: "Karyawan"
        val email = (data["userEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val localTechId = resolveLocalTechnicianIdForRemote(email, techName)

        appDao.insertWeeklyPayroll(
            WeeklyPayrollRecord(
                id = existing?.id ?: 0,
                payrollCode = payrollCode,
                weekCode = weekCode,
                weekStartMillis = (data["weekStartMillis"] as? Number)?.toLong() ?: 0L,
                weekEndMillis = (data["weekEndMillis"] as? Number)?.toLong() ?: 0L,
                technicianId = localTechId,
                technicianName = techName,
                userEmail = email.ifBlank { existing?.userEmail ?: "" },
                snapshotDailyRate = (data["snapshotDailyRate"] as? Number)?.toDouble() ?: 0.0,
                snapshotPointValue = (data["snapshotPointValue"] as? Number)?.toDouble() ?: 2000.0,
                snapshotTargetPoints = (data["snapshotTargetPoints"] as? Number)?.toInt() ?: 50,
                snapshotTargetBonus = (data["snapshotTargetBonus"] as? Number)?.toDouble() ?: 50000.0,
                presentDays = (data["presentDays"] as? Number)?.toInt() ?: 0,
                lateDays = (data["lateDays"] as? Number)?.toInt() ?: 0,
                paidLeaveDays = (data["paidLeaveDays"] as? Number)?.toInt() ?: 0,
                unpaidLeaveDays = (data["unpaidLeaveDays"] as? Number)?.toInt() ?: 0,
                absentDays = (data["absentDays"] as? Number)?.toInt() ?: 0,
                totalPoints = (data["totalPoints"] as? Number)?.toInt() ?: 0,
                completedServicesCount = (data["completedServicesCount"] as? Number)?.toInt() ?: 0,
                baseSalary = (data["baseSalary"] as? Number)?.toDouble() ?: 0.0,
                pointBonus = (data["pointBonus"] as? Number)?.toDouble() ?: 0.0,
                targetBonus = (data["targetBonus"] as? Number)?.toDouble() ?: 0.0,
                kasbonDeduction = (data["kasbonDeduction"] as? Number)?.toDouble() ?: 0.0,
                totalPay = (data["totalPay"] as? Number)?.toDouble() ?: 0.0,
                status = remoteStatus,
                kasbonDeductionsJson = data["kasbonDeductionsJson"] as? String ?: "[]",
                notes = data["notes"] as? String ?: "",
                closedBy = data["closedBy"] as? String ?: "Admin",
                closedAt = (data["closedAt"] as? Number)?.toLong() ?: 0L,
                paidBy = data["paidBy"] as? String,
                paidAt = (data["paidAt"] as? Number)?.toLong(),
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemotePointAdjustment(doc: DocumentSnapshot) {
        if (isTombstoned("point_adjustments", doc.id)) return
        val data = doc.data ?: return
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt
        val deltaPoints = (data["deltaPoints"] as? Number)?.toInt() ?: return
        if (deltaPoints == 0) return

        val repairCreatedAt = (data["repairCreatedAt"] as? Number)?.toLong()
        val remoteRepairId = (data["repairId"] as? Number)?.toInt() ?: 0
        val resolvedRepair = repairCreatedAt?.let { appDao.getRepairByCreatedAt(it) }
        val localRepairId = resolvedRepair?.id ?: remoteRepairId
        if (localRepairId <= 0) return

        val techName = data["technicianName"] as? String ?: ""
        val techEmail = (data["technicianEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteTechId = (data["technicianId"] as? Number)?.toInt() ?: 0
        val localTechId = if (techEmail.isNotBlank() || techName.isNotBlank()) {
            resolveLocalTechnicianIdForRemote(techEmail, techName)
        } else {
            resolvedRepair?.technicianId ?: remoteTechId
        }
        if (localTechId <= 0) return

        val existing = appDao.getPointAdjustmentByCreatedAtAndRepair(createdAt, localRepairId)
            ?: appDao.getPointAdjustmentByCreatedAt(createdAt)
        if (existing != null && existing.updatedAt >= updatedAt) return

        appDao.insertPointAdjustment(
            PointAdjustment(
                id = existing?.id ?: 0,
                repairId = localRepairId,
                technicianId = localTechId,
                deltaPoints = deltaPoints,
                reason = data["reason"] as? String ?: "",
                createdBy = data["createdBy"] as? String ?: "Admin",
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteIjin(doc: DocumentSnapshot) {
        if (isTombstoned("ijin", doc.id)) return
        val data = doc.data ?: return
        val tanggal = (data["tanggal"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: tanggal
        val techName = data["teknisiName"] as? String ?: ""
        val techEmail = (data["teknisiEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteTechId = (data["teknisiId"] as? Number)?.toInt() ?: 0
        val localTechId = if (techEmail.isNotBlank() || techName.isNotBlank()) {
            resolveLocalTechnicianIdForRemote(techEmail, techName)
        } else {
            remoteTechId
        }
        if (localTechId <= 0) return

        val existing = appDao.getIjinByTechAndTanggal(localTechId, tanggal)
        if (existing != null && existing.updatedAt >= updatedAt) return

        val statusStr = (data["status"] as? String)?.trim()?.uppercase(Locale.ROOT) ?: IjinStatus.DIAJUKAN.name
        val status = runCatching { IjinStatus.valueOf(statusStr) }.getOrDefault(IjinStatus.DIAJUKAN)

        appDao.insertIjin(
            Ijin(
                id = existing?.id ?: 0,
                teknisiId = localTechId,
                tanggal = tanggal,
                alasan = data["alasan"] as? String ?: "",
                status = status,
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteBon(doc: DocumentSnapshot) {
        if (isTombstoned("bon", doc.id)) return
        val data = doc.data ?: return
        val tanggal = (data["tanggal"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: tanggal
        val nominal = (data["nominal"] as? Number)?.toDouble() ?: return
        val techName = data["teknisiName"] as? String ?: ""
        val techEmail = (data["teknisiEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteTechId = (data["teknisiId"] as? Number)?.toInt() ?: 0
        val localTechId = if (techEmail.isNotBlank() || techName.isNotBlank()) {
            resolveLocalTechnicianIdForRemote(techEmail, techName)
        } else {
            remoteTechId
        }
        if (localTechId <= 0) return

        val existing = appDao.getBonByTechAndTanggal(localTechId, tanggal)
        if (existing != null && existing.updatedAt >= updatedAt) return

        appDao.insertBon(
            Bon(
                id = existing?.id ?: 0,
                teknisiId = localTechId,
                tanggal = tanggal,
                nominal = nominal,
                keterangan = data["keterangan"] as? String ?: "",
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteBonPotongan(doc: DocumentSnapshot) {
        if (isTombstoned("bon_potongan", doc.id)) return
        val data = doc.data ?: return
        val tanggal = (data["tanggal"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: tanggal
        val nominal = (data["nominal"] as? Number)?.toDouble() ?: return

        val remoteBonId = (data["bonId"] as? Number)?.toInt() ?: 0
        val bonTanggal = (data["bonTanggal"] as? Number)?.toLong()
        val techName = data["bonTeknisiName"] as? String ?: ""
        val techEmail = (data["bonTeknisiEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val resolvedBon = if (bonTanggal != null && (techEmail.isNotBlank() || techName.isNotBlank())) {
            val localTechId = resolveLocalTechnicianIdForRemote(techEmail, techName)
            appDao.getBonByTechAndTanggal(localTechId, bonTanggal)
        } else {
            null
        } ?: appDao.getBonById(remoteBonId)
        val localBonId = resolvedBon?.id ?: return

        val existing = appDao.getBonPotonganByBonAndTanggal(localBonId, tanggal)
        if (existing != null && existing.updatedAt >= updatedAt) return

        appDao.insertBonPotongan(
            BonPotongan(
                id = existing?.id ?: 0,
                bonId = localBonId,
                tanggal = tanggal,
                nominal = nominal,
                updatedAt = updatedAt
            )
        )
    }

    private suspend fun applyRemoteSnapshotPeriode(doc: DocumentSnapshot) {
        if (isTombstoned("snapshot_periode", doc.id)) return
        val data = doc.data ?: return
        val periode = (data["periode"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val techName = data["teknisiName"] as? String ?: ""
        val techEmail = (data["teknisiEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteTechId = (data["teknisiId"] as? Number)?.toInt() ?: 0
        val localTechId = if (techEmail.isNotBlank() || techName.isNotBlank()) {
            resolveLocalTechnicianIdForRemote(techEmail, techName)
        } else {
            remoteTechId
        }
        if (localTechId <= 0) return

        val existing = appDao.getSnapshotPeriode(periode, localTechId)
        if (existing != null && existing.updatedAt >= updatedAt && updatedAt > 0L) return

        appDao.insertSnapshotPeriode(
            SnapshotPeriode(
                id = existing?.id ?: 0,
                periode = periode,
                teknisiId = localTechId,
                tarifHarian = (data["tarifHarian"] as? Number)?.toDouble() ?: 0.0,
                nilaiPoin = (data["nilaiPoin"] as? Number)?.toDouble() ?: 0.0,
                targetPoin = (data["targetPoin"] as? Number)?.toInt() ?: 0,
                nominalBonus = (data["nominalBonus"] as? Number)?.toDouble() ?: 0.0,
                updatedAt = if (updatedAt > 0L) updatedAt else System.currentTimeMillis()
            )
        )
    }

    private suspend fun applyRemoteSnapshotPeriodeRevision(doc: DocumentSnapshot) {
        if (isTombstoned("snapshot_periode_revisions", doc.id)) return
        val data = doc.data ?: return
        val periode = (data["periode"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return
        val waktu = (data["waktu"] as? Number)?.toLong() ?: return
        val techName = data["teknisiName"] as? String ?: ""
        val techEmail = (data["teknisiEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteTechId = (data["teknisiId"] as? Number)?.toInt() ?: 0
        val localTechId = if (techEmail.isNotBlank() || techName.isNotBlank()) {
            resolveLocalTechnicianIdForRemote(techEmail, techName)
        } else {
            remoteTechId
        }
        if (localTechId <= 0) return

        val existing = appDao.getSnapshotPeriodeRevisionByKey(periode, localTechId, waktu)
        if (existing != null) return

        val localSnapshotId = appDao.getSnapshotPeriode(periode, localTechId)?.id
            ?: (data["snapshotId"] as? Number)?.toInt()
            ?: 0

        appDao.insertSnapshotPeriodeRevision(
            SnapshotPeriodeRevision(
                id = 0,
                snapshotId = localSnapshotId,
                periode = periode,
                teknisiId = localTechId,
                oldTarifHarian = (data["oldTarifHarian"] as? Number)?.toDouble(),
                oldNilaiPoin = (data["oldNilaiPoin"] as? Number)?.toDouble(),
                oldTargetPoin = (data["oldTargetPoin"] as? Number)?.toInt(),
                oldNominalBonus = (data["oldNominalBonus"] as? Number)?.toDouble(),
                newTarifHarian = (data["newTarifHarian"] as? Number)?.toDouble() ?: 0.0,
                newNilaiPoin = (data["newNilaiPoin"] as? Number)?.toDouble() ?: 0.0,
                newTargetPoin = (data["newTargetPoin"] as? Number)?.toInt() ?: 0,
                newNominalBonus = (data["newNominalBonus"] as? Number)?.toDouble() ?: 0.0,
                waktu = waktu,
                diubahOleh = (data["diubahOleh"] as? String)?.trim().orEmpty().ifBlank { "Admin" }
            )
        )
    }

    private suspend fun applyRemoteLokasiCek(doc: DocumentSnapshot) {
        if (isTombstoned("lokasi_cek", doc.id)) return
        val data = doc.data ?: return
        val waktu = (data["waktu"] as? Number)?.toLong() ?: return
        val jenisStr = (data["jenis"] as? String)?.trim()?.uppercase(Locale.ROOT) ?: return
        val jenis = try {
            JenisLokasiCek.valueOf(jenisStr)
        } catch (_: Exception) {
            return
        }
        val techName = data["teknisiName"] as? String ?: ""
        val techEmail = (data["teknisiEmail"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val remoteTechId = (data["teknisiId"] as? Number)?.toInt() ?: 0
        val localTechId = if (techEmail.isNotBlank() || techName.isNotBlank()) {
            resolveLocalTechnicianIdForRemote(techEmail, techName)
        } else {
            remoteTechId
        }
        if (localTechId <= 0) return

        val remoteUpdatedAt = (data["updatedAt"] as? Number)?.toLong() ?: waktu
        val existing = appDao.getLokasiCekByKey(localTechId, waktu, jenis)
        if (existing != null && existing.updatedAt >= remoteUpdatedAt) return

        appDao.insertLokasiCek(
            LokasiCek(
                id = existing?.id ?: 0,
                teknisiId = localTechId,
                waktu = waktu,
                jenis = jenis,
                dalamRadius = data["dalamRadius"] as? Boolean ?: false,
                jarak = (data["jarak"] as? Number)?.toDouble() ?: 0.0,
                mockLocation = data["mockLocation"] as? Boolean ?: false,
                updatedAt = remoteUpdatedAt
            )
        )
    }

    private suspend fun applyRemotePointCatalog(doc: DocumentSnapshot) {
        if (isTombstoned("point_catalog", doc.id)) return
        val data = doc.data ?: return
        val jenisServis = (data["jenisServis"] as? String)?.trim().orEmpty()
        if (jenisServis.isBlank()) return
        val remoteUpdatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val existing = appDao.getPointCatalogByJenis(jenisServis)
        if (existing != null && existing.updatedAt >= remoteUpdatedAt) return

        appDao.insertPointCatalog(
            PointCatalog(
                id = existing?.id ?: 0,
                jenisServis = jenisServis,
                poin = ((data["poin"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
                kataKunci = (data["kataKunci"] as? String)?.trim().orEmpty(),
                aktif = data["aktif"] as? Boolean ?: true,
                updatedBy = (data["updatedBy"] as? String)?.trim().orEmpty().ifBlank { "Admin" },
                updatedAt = if (remoteUpdatedAt > 0L) remoteUpdatedAt else System.currentTimeMillis()
            )
        )
    }

    private suspend fun applyRemotePointSuggestion(doc: DocumentSnapshot) {
        if (isTombstoned("point_suggestions", doc.id)) return
        val data = doc.data ?: return
        val repairServiceId = (data["repairServiceId"] as? String)?.trim().orEmpty()
        val remoteRepairId = (data["repairId"] as? Number)?.toInt() ?: 0
        val localRepairId = if (repairServiceId.isNotBlank()) {
            appDao.getAllRepairsList().firstOrNull { repairDocId(it) == repairServiceId }?.id ?: remoteRepairId
        } else {
            remoteRepairId
        }
        if (localRepairId <= 0) return

        val remoteUpdatedAt = (data["updatedAt"] as? Number)?.toLong()
            ?: (data["diputuskanAt"] as? Number)?.toLong()
            ?: (data["createdAt"] as? Number)?.toLong()
            ?: 0L
        val existing = appDao.getPointSuggestionByRepairId(localRepairId)
        if (existing != null && existing.updatedAt >= remoteUpdatedAt) return

        val model = PointSuggestion(
            id = existing?.id ?: 0,
            repairId = localRepairId,
            kandidatJson = data["kandidatJson"] as? String ?: "[]",
            kepercayaan = (data["kepercayaan"] as? String)?.trim().orEmpty().ifBlank { "TIDAK_ADA" },
            status = (data["status"] as? String)?.trim().orEmpty().ifBlank { "MENUNGGU" },
            diputuskanOleh = (data["diputuskanOleh"] as? String)?.trim()?.takeIf { it.isNotBlank() },
            diputuskanAt = (data["diputuskanAt"] as? Number)?.toLong(),
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: existing?.createdAt ?: System.currentTimeMillis(),
            updatedAt = if (remoteUpdatedAt > 0L) remoteUpdatedAt else System.currentTimeMillis()
        )
        if (existing != null) {
            appDao.updatePointSuggestion(model)
        } else {
            appDao.insertPointSuggestion(model)
        }
    }

    private fun parseRemoteUser(doc: DocumentSnapshot, existing: User?): User? {
        val data = doc.data ?: return null
        val email = (data["username"] as? String)?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (email.isBlank() || !email.contains("@")) return null
        val owner = isOwnerEmail(email)
        val remotePin = (data["pinHash"] as? String)?.trim().orEmpty()
        val remoteSalt = (data["pinSalt"] as? String)?.trim().orEmpty()
        val hasRemoteV6Pin = com.example.util.PinHasher.hasSixDigitPin(remotePin, remoteSalt)
        val hasLocalV6Pin = existing != null && com.example.util.PinHasher.hasSixDigitPin(existing.pin, existing.salt)
        val (resolvedPin, resolvedSalt) = when {
            hasRemoteV6Pin -> remotePin to remoteSalt
            hasLocalV6Pin -> existing!!.pin to existing.salt
            else -> "" to ""
        }
        return User(
            id = existing?.id ?: 0,
            name = (data["name"] as? String)?.trim()?.takeIf { it.isNotBlank() }
                ?: existing?.name?.takeIf { it.isNotBlank() }
                ?: if (owner) "Owner" else email.substringBefore("@"),
            username = email,
            role = if (owner) "Admin" else (data["role"] as? String)?.takeIf { it.isNotBlank() } ?: "Kasir",
            pin = resolvedPin,
            salt = resolvedSalt,
            mustChangePin = false,
            permissionDashboard = if (owner) true else (data["permissionDashboard"] as? Boolean ?: false),
            permissionCashier = if (owner) true else (data["permissionCashier"] as? Boolean ?: true),
            permissionServices = if (owner) true else (data["permissionServices"] as? Boolean ?: true),
            permissionInventory = if (owner) true else (data["permissionInventory"] as? Boolean ?: false),
            permissionCustomers = if (owner) true else (data["permissionCustomers"] as? Boolean ?: true),
            permissionUsers = if (owner) true else (data["permissionUsers"] as? Boolean ?: false),
            permissionSettings = if (owner) true else (data["permissionSettings"] as? Boolean ?: false),
            isActive = if (owner) true else (data["isActive"] as? Boolean ?: true),
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: existing?.createdAt ?: System.currentTimeMillis()
        )
    }

    private suspend fun applyRemoteUser(doc: DocumentSnapshot) {
        if (isTombstoned("users", doc.id)) return
        val email = (doc.getString("username"))?.trim()?.lowercase(Locale.ROOT) ?: return
        if (email.isBlank() || !email.contains("@")) return
        val existing = appDao.getAllUsers().first().firstOrNull {
            it.username.trim().equals(email, ignoreCase = true)
        } ?: appDao.getUserByUsername(email)
        val parsed = parseRemoteUser(doc, existing) ?: return
        appDao.insertUser(parsed)
    }

    suspend fun fetchAuthorizedUserFromCloud(rawEmail: String): CloudUserLookupResult {
        val email = rawEmail.trim().lowercase(Locale.ROOT)
        if (email.isBlank() || !email.contains("@")) return CloudUserLookupResult.NotFound
        val db = firestore ?: return CloudUserLookupResult.Unavailable
        if (!checkNetworkAvailable()) return CloudUserLookupResult.Unavailable
        return try {
            val expectedDocId = userDocId(email)
            val directDoc = db.collection("users").document(expectedDocId).get(Source.SERVER).await()
            val matchedDoc = if (directDoc.exists()) {
                directDoc
            } else {
                val allSnap = db.collection("users").get(Source.SERVER).await()
                allSnap.documents.firstOrNull { doc ->
                    doc.getString("username")?.trim()?.equals(email, ignoreCase = true) == true
                }
            }
            if (matchedDoc == null || !matchedDoc.exists()) {
                CloudUserLookupResult.NotFound
            } else if (!isOwnerEmail(email) && isTombstoned("users", matchedDoc.id)) {
                CloudUserLookupResult.NotFound
            } else {
                val existing = appDao.getAllUsers().first().firstOrNull {
                    it.username.trim().equals(email, ignoreCase = true)
                } ?: appDao.getUserByUsername(email)
                val parsed = parseRemoteUser(matchedDoc, existing)
                    ?: return CloudUserLookupResult.NotFound
                CloudUserLookupResult.Found(parsed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gagal memeriksa izin email $email dari cloud: ${e.message}")
            CloudUserLookupResult.Unavailable
        }
    }

    private suspend fun applyRemoteServiceProduct(doc: DocumentSnapshot) {
        if (isTombstoned("service_products", doc.id)) return
        val data = doc.data ?: return
        val name = data["name"] as? String ?: return
        val existing = appDao.getServiceProductByName(name)
        appDao.insertServiceProduct(
            ServiceProduct(
                id = existing?.id ?: 0,
                name = name,
                basePrice = (data["basePrice"] as? Number)?.toDouble() ?: 0.0,
                points = (data["points"] as? Number)?.toInt() ?: 0,
                createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        )
    }

    private fun updateSyncTimestamp() {
        val now = System.currentTimeMillis()
        synchronized(prefsLock) {
            prefs.edit().putLong(KEY_LAST_SYNC_AT, now).apply()
        }
        _syncUiState.value = _syncUiState.value.copy(
            lastSyncAt = now,
            isConnected = true,
            lastError = null
        )
    }

    private suspend fun pullCollection(
        db: FirebaseFirestore,
        collection: String,
        applyDoc: suspend (DocumentSnapshot) -> Unit
    ) {
        val (snap, fromServer) = getFreshCollection(db, collection)
        for (doc in snap.documents) {
            if (isTombstoned(collection, doc.id)) {
                applyLocalDeletion(collection, doc.id)
                if (fromServer) {
                    try {
                        db.collection(collection).document(doc.id).delete().await()
                    } catch (_: Exception) {
                    }
                }
            } else {
                applyDoc(doc)
            }
        }
    }

    // =========================================================================
    // BIDIRECTIONAL FULL SYNC (DELETE/TOMBSTONE FIRST -> PUSH LOCAL -> PULL REMOTE)
    // =========================================================================
    suspend fun syncAllNow(isInitial: Boolean = false) = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext
        if (!checkNetworkAvailable()) {
            updateOnlineState(false)
            return@withContext
        }
        syncMutex.withLock {
            withSyncOperation {
                _syncUiState.value = _syncUiState.value.copy(isOnline = true, lastError = null)
                try {
                // 0. Tunggu seluruh proses hapus yang sedang berjalan agar tidak tersalib sync manual
                inFlightDeleteJobs.toList().forEach { job ->
                    try {
                        job.join()
                    } catch (_: Exception) {
                    }
                }

                hydrateLocalTombstones()
                flushPendingDeletes(db)

                val (tombSnap, tombFromServer) = getFreshCollection(db, TOMBSTONE_COLLECTION)
                val serverTombKeys = hashSetOf<String>()
                for (doc in tombSnap.documents) {
                    handleTombstoneDoc(doc)?.let { serverTombKeys.add(it) }
                }

                // Bersihkan tombstone lama yang sudah resmi dihapus dari server (jika item dibuat ulang di device lain),
                // namun tetap pertahankan tombstone baru dalam masa tenggang agar tidak hilang karena jeda replikasi.
                if (tombFromServer) {
                    val nowMs = System.currentTimeMillis()
                    val pendingKeys = loadPendingDeletes().mapNotNull { entry ->
                        parseTimedEntry(entry)?.let { (col, docId, _) -> tKey(col, docId) }
                    }.toSet()
                    synchronized(prefsLock) {
                        val stale = tombstones.entries.filter { (key, deletedAt) ->
                            key !in serverTombKeys &&
                                key !in pendingKeys &&
                                (nowMs - deletedAt) > LOCAL_TOMBSTONE_GRACE_MS
                        }.map { it.key }
                        if (stale.isNotEmpty()) {
                            stale.forEach { tombstones.remove(it) }
                            persistTombstonesLocked()
                        }
                    }
                }

                // Pastikan seluruh data lokal yang masuk tombstone benar-benar terhapus sebelum push
                for (key in tombstones.keys.toList()) {
                    val (col, docId) = parseTombKey(key) ?: continue
                    applyLocalDeletion(col, docId)
                }

                var syncedCount = 0

                // 1. PUSH DATA LOKAL YANG TIDAK DIHAPUS (await agar tidak race dengan fase pull)
                for (repair in appDao.getAllRepairsList()) {
                    if (pushDocInternal(db, "repairs", repairDocId(repair), repairToMap(repair), isUserMutation = false)) syncedCount++
                }
                for (part in appDao.getAllSparePartsList()) {
                    if (pushDocInternal(db, "spare_parts", partDocId(part), partToMap(part), isUserMutation = false)) syncedCount++
                }
                for (cust in appDao.getAllCustomersList()) {
                    if (pushDocInternal(db, "customers", custDocId(cust), customerToMap(cust), isUserMutation = false)) syncedCount++
                }
                for (tx in appDao.getAllTransactionsList()) {
                    if (pushDocInternal(db, "transactions", txDocId(tx), transactionToMap(tx), isUserMutation = false)) syncedCount++
                }
                for (tech in appDao.getAllTechniciansList()) {
                    if (pushDocInternal(db, "technicians", techDocId(tech), technicianToMap(tech), isUserMutation = false)) syncedCount++
                }
                for (order in appDao.getAllPreOrdersList()) {
                    if (pushDocInternal(db, "pre_orders", preOrderDocId(order), preOrderToMap(order), isUserMutation = false)) syncedCount++
                }
                for (item in appDao.getAllRequestedItemsList()) {
                    if (pushDocInternal(db, "requested_items", requestedItemDocId(item), requestedItemToMap(item), isUserMutation = false)) syncedCount++
                }
                for (note in appDao.getAllNoteRemindersList()) {
                    if (pushDocInternal(db, "note_reminders", noteDocId(note), noteToMap(note), isUserMutation = false)) syncedCount++
                }
                for (sp in appDao.getAllServiceProductsList()) {
                    if (pushDocInternal(db, "service_products", serviceProductDocId(sp), serviceProductToMap(sp), isUserMutation = false)) syncedCount++
                }
                for (session in appDao.getAllCashDrawerSessionsList()) {
                    if (pushDocInternal(db, "cash_drawer_sessions", cashDrawerSessionDocId(session), cashDrawerSessionToMap(session), isUserMutation = false)) syncedCount++
                }
                for (movement in appDao.getAllCashDrawerMovementsList()) {
                    if (pushDocInternal(db, "cash_drawer_movements", cashDrawerMovementDocId(movement), cashDrawerMovementToMap(movement), isUserMutation = false)) syncedCount++
                }
                appDao.getPayrollConfigOnce()?.let { cfg ->
                    if (pushDocInternal(db, "payroll_configs", payrollConfigDocId(), payrollConfigToMap(cfg), isUserMutation = false)) syncedCount++
                }
                for (att in appDao.getAllEmployeeAttendancesList()) {
                    if (pushDocInternal(db, "employee_attendances", employeeAttendanceDocId(att), employeeAttendanceToMap(att), isUserMutation = false)) syncedCount++
                }
                for (req in appDao.getAllEmployeeRequestsList()) {
                    if (pushDocInternal(db, "employee_requests", employeeRequestDocId(req), employeeRequestToMap(req), isUserMutation = false)) syncedCount++
                }
                for (ann in appDao.getAllEmployeeAnnouncementsList()) {
                    if (pushDocInternal(db, "employee_announcements", employeeAnnouncementDocId(ann), employeeAnnouncementToMap(ann), isUserMutation = false)) syncedCount++
                }
                for (pay in appDao.getAllWeeklyPayrollsList()) {
                    if (pushDocInternal(db, "weekly_payrolls", weeklyPayrollDocId(pay), weeklyPayrollToMap(pay), isUserMutation = false)) syncedCount++
                }
                val repairsById = appDao.getAllRepairsList().associateBy { it.id }
                val techsById = appDao.getAllTechniciansList().associateBy { it.id }
                for (pa in appDao.getAllPointAdjustmentsList()) {
                    if (pushDocInternal(db, "point_adjustments", pointAdjustmentDocId(pa), pointAdjustmentToMap(pa, repairsById[pa.repairId], techsById[pa.technicianId]), isUserMutation = false)) syncedCount++
                }
                for (ijin in appDao.getAllIjinList()) {
                    if (pushDocInternal(db, "ijin", ijinDocId(ijin), ijinToMap(ijin, techsById[ijin.teknisiId]), isUserMutation = false)) syncedCount++
                }
                val bonsById = appDao.getAllBonList().associateBy { it.id }
                for (bon in bonsById.values) {
                    if (pushDocInternal(db, "bon", bonDocId(bon), bonToMap(bon, techsById[bon.teknisiId]), isUserMutation = false)) syncedCount++
                }
                for (pot in appDao.getAllBonPotonganList()) {
                    val bon = bonsById[pot.bonId]
                    val tech = bon?.let { techsById[it.teknisiId] }
                    if (pushDocInternal(db, "bon_potongan", bonPotonganDocId(pot), bonPotonganToMap(pot, bon, tech), isUserMutation = false)) syncedCount++
                }
                for (snap in appDao.getAllSnapshotPeriodeList()) {
                    if (pushDocInternal(db, "snapshot_periode", snapshotPeriodeDocId(snap), snapshotPeriodeToMap(snap, techsById[snap.teknisiId]), isUserMutation = false)) syncedCount++
                }
                for (rev in appDao.getAllSnapshotPeriodeRevisionsList()) {
                    if (pushDocInternal(db, "snapshot_periode_revisions", snapshotPeriodeRevisionDocId(rev), snapshotPeriodeRevisionToMap(rev, techsById[rev.teknisiId]), isUserMutation = false)) syncedCount++
                }
                for (lok in appDao.getAllLokasiCekList()) {
                    if (pushDocInternal(db, "lokasi_cek", lokasiCekDocId(lok), lokasiCekToMap(lok, techsById[lok.teknisiId]), isUserMutation = false)) syncedCount++
                }
                for (cat in appDao.getAllPointCatalogsList()) {
                    if (pushDocInternal(db, "point_catalog", pointCatalogDocId(cat), pointCatalogToMap(cat), isUserMutation = false)) syncedCount++
                }
                for (sug in appDao.getAllPointSuggestionsList()) {
                    val repair = repairsById[sug.repairId]
                    if (pushDocInternal(db, "point_suggestions", pointSuggestionDocId(sug, repair), pointSuggestionToMap(sug, repair), isUserMutation = false)) syncedCount++
                }
                for (user in appDao.getAllUsers().first().filter { it.username.contains("@") }) {
                    if (pushDocInternal(db, "users", userDocId(user), userToMap(user), isUserMutation = false)) syncedCount++
                }

                // 2. PULL DATA REMOTE YANG BELUM ADA / LEBIH BARU (lewat server jika online)
                withRemoteApply {
                    pullCollection(db, "customers", ::applyRemoteCustomer)
                    pullCollection(db, "technicians", ::applyRemoteTechnician)
                    pullCollection(db, "spare_parts", ::applyRemoteSparePart)
                    pullCollection(db, "repairs", ::applyRemoteRepair)
                    pullCollection(db, "transactions", ::applyRemoteTransaction)
                    pullCollection(db, "pre_orders", ::applyRemotePreOrder)
                    pullCollection(db, "requested_items", ::applyRemoteRequestedItem)
                    pullCollection(db, "note_reminders", ::applyRemoteNoteReminder)
                    pullCollection(db, "service_products", ::applyRemoteServiceProduct)
                    pullCollection(db, "cash_drawer_sessions", ::applyRemoteCashDrawerSession)
                    pullCollection(db, "cash_drawer_movements", ::applyRemoteCashDrawerMovement)
                    pullCollection(db, "payroll_configs", ::applyRemotePayrollConfig)
                    pullCollection(db, "employee_attendances", ::applyRemoteEmployeeAttendance)
                    pullCollection(db, "employee_requests", ::applyRemoteEmployeeRequest)
                    pullCollection(db, "employee_announcements", ::applyRemoteEmployeeAnnouncement)
                    pullCollection(db, "weekly_payrolls", ::applyRemoteWeeklyPayroll)
                    pullCollection(db, "point_adjustments", ::applyRemotePointAdjustment)
                    pullCollection(db, "ijin", ::applyRemoteIjin)
                    pullCollection(db, "bon", ::applyRemoteBon)
                    pullCollection(db, "bon_potongan", ::applyRemoteBonPotongan)
                    pullCollection(db, "snapshot_periode", ::applyRemoteSnapshotPeriode)
                    pullCollection(db, "snapshot_periode_revisions", ::applyRemoteSnapshotPeriodeRevision)
                    pullCollection(db, "lokasi_cek", ::applyRemoteLokasiCek)
                    pullCollection(db, "point_catalog", ::applyRemotePointCatalog)
                    pullCollection(db, "point_suggestions", ::applyRemotePointSuggestion)
                    pullCollection(db, "users", ::applyRemoteUser)
                }

                if (!tombFromServer && !checkNetworkAvailable()) {
                    updateOnlineState(false)
                    return@withSyncOperation
                }

                val now = System.currentTimeMillis()
                synchronized(prefsLock) {
                    prefs.edit().putLong(KEY_LAST_SYNC_AT, now).apply()
                }
                _syncUiState.value = _syncUiState.value.copy(
                    isConnected = true,
                    isOnline = true,
                    lastSyncAt = now,
                    totalSyncedItems = syncedCount,
                    lastMessage = "Sinkronisasi cloud berhasil ($syncedCount data diproses)",
                    lastError = null
                )
            } catch (e: Exception) {
                Log.e(TAG, "Gagal menjalankan sinkronisasi cloud", e)
                val stillOnline = checkNetworkAvailable()
                _syncUiState.value = _syncUiState.value.copy(
                    isOnline = stillOnline,
                    lastError = if (stillOnline) {
                        "Gagal sinkronisasi: ${e.localizedMessage ?: "Terjadi kesalahan server"}"
                    } else null
                )
            }
            }
        }
    }

    // =========================================================================
    // SERIALIZATION & PUSH HELPERS
    // =========================================================================
    private suspend fun pushDocInternal(
        db: FirebaseFirestore,
        collection: String,
        rawDocId: String,
        data: Map<String, Any?>,
        isUserMutation: Boolean
    ): Boolean {
        val docId = sanitizeDocId(rawDocId)
        return try {
            if (isUserMutation) {
                clearTombstoneSuspend(db, collection, docId)
            } else if (isTombstoned(collection, docId)) {
                return false
            }
            db.collection(collection).document(docId).set(data, SetOptions.merge()).await()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Gagal push $docId ke koleksi $collection", e)
            false
        }
    }

    private fun launchUserPush(collection: String, docId: String, data: Map<String, Any?>) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        if (!checkNetworkAvailable()) {
            updateOnlineState(false)
            return
        }
        syncScope.launch {
            withSyncOperation {
                if (pushDocInternal(db, collection, docId, data, isUserMutation = true)) {
                    updateSyncTimestamp()
                } else {
                    val stillOnline = checkNetworkAvailable()
                    _syncUiState.value = _syncUiState.value.copy(
                        isOnline = stillOnline,
                        lastError = if (stillOnline) "Gagal mengirim perubahan ke cloud ($collection)" else null
                    )
                }
            }
        }
    }

    private fun repairToMap(repair: RepairRecord) = mapOf(
        "serviceId" to repairDocId(repair),
        "customerName" to repair.customerName,
        "customerPhone" to repair.customerPhone,
        "deviceModel" to repair.deviceModel,
        "serialOrImei" to repair.serialOrImei,
        "damageDescription" to repair.damageDescription,
        "status" to repair.status.name,
        "technicianName" to repair.technicianName,
        "serviceFee" to repair.serviceFee,
        "usedPartsJson" to repair.usedPartsJson,
        "totalPrice" to repair.totalPrice,
        "difficulty" to repair.difficulty,
        "notes" to repair.notes,
        "estimatedCost" to repair.estimatedCost,
        "downPayment" to repair.downPayment,
        "estimatedCompletionTime" to repair.estimatedCompletionTime,
        "createdByUser" to repair.createdByUser,
        "pointsReward" to repair.pointsReward,
        "createdAt" to repair.createdAt,
        "updatedAt" to repair.updatedAt,
        "completedAt" to repair.completedAt,
        "warrantyDays" to repair.warrantyDays,
        "isWarrantyClaim" to repair.isWarrantyClaim,
        "awardedPoints" to repair.awardedPoints,
        "pointsAwardedAt" to repair.pointsAwardedAt,
        "pickedUpAt" to repair.pickedUpAt,
        "jenisServis" to repair.jenisServis,
        "finalPrice" to repair.finalPrice,
        "statusHistoryJson" to repair.statusHistoryJson,
        "waitingPartName" to repair.waitingPartName,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun partToMap(part: SparePart) = mapOf(
        "name" to part.name,
        "sku" to part.sku,
        "stock" to part.stock,
        "minStock" to part.minStock,
        "costPrice" to part.costPrice,
        "sellPrice" to part.sellPrice,
        "location" to part.location,
        "isShoppingSelected" to part.isShoppingSelected,
        "shoppingIgnoredUntil" to part.shoppingIgnoredUntil,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun customerToMap(customer: Customer) = mapOf(
        "name" to customer.name,
        "phone" to customer.phone,
        "email" to customer.email,
        "address" to customer.address,
        "loyaltyPoints" to customer.loyaltyPoints,
        "createdAt" to customer.createdAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun transactionToMap(tx: Transaction) = mapOf(
        "invoiceNumber" to tx.invoiceNumber,
        "customerName" to tx.customerName,
        "subtotal" to tx.subtotal,
        "discount" to tx.discount,
        "grandTotal" to tx.grandTotal,
        "paymentMethod" to tx.paymentMethod,
        "paidAmount" to tx.paidAmount,
        "changeAmount" to tx.changeAmount,
        "itemsJson" to tx.itemsJson,
        "timestamp" to tx.timestamp,
        "paymentStatus" to tx.paymentStatus.name,
        "isVoided" to tx.isVoided,
        "voidedBy" to tx.voidedBy,
        "voidedAt" to tx.voidedAt,
        "voidReason" to tx.voidReason,
        "createdBy" to tx.createdBy,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun technicianToMap(tech: Technician) = mapOf(
        "name" to tech.name,
        "phone" to tech.phone,
        "isAvailable" to tech.isAvailable,
        "userEmail" to tech.userEmail,
        "dailyRate" to tech.dailyRate,
        "jamMasuk" to tech.jamMasuk,
        "jamIstirahatMulai" to tech.jamIstirahatMulai,
        "jamIstirahatSelesai" to tech.jamIstirahatSelesai,
        "jamPulang" to tech.jamPulang,
        "updatedAt" to tech.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun preOrderToMap(order: PreOrder) = mapOf(
        "customerName" to order.customerName,
        "customerPhone" to order.customerPhone,
        "dp" to order.dp,
        "itemName" to order.itemName,
        "qty" to order.qty,
        "status" to order.status,
        "notes" to order.notes,
        "createdAt" to order.createdAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun requestedItemToMap(item: RequestedItem) = mapOf(
        "itemName" to item.itemName,
        "brandOrSpec" to item.brandOrSpec,
        "qty" to item.qty,
        "customerName" to item.customerName,
        "customerPhone" to item.customerPhone,
        "status" to item.status,
        "notes" to item.notes,
        "createdAt" to item.createdAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun noteToMap(note: NoteReminder) = mapOf(
        "title" to note.title,
        "content" to note.content,
        "category" to note.category,
        "priority" to note.priority,
        "isPinned" to note.isPinned,
        "isReminder" to note.isReminder,
        "reminderAt" to note.reminderAt,
        "isCompleted" to note.isCompleted,
        "completedAt" to note.completedAt,
        "linkedEntityRef" to note.linkedEntityRef,
        "createdBy" to note.createdBy,
        "createdAt" to note.createdAt,
        "updatedAt" to note.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun serviceProductToMap(sp: ServiceProduct) = mapOf(
        "name" to sp.name,
        "basePrice" to sp.basePrice,
        "points" to sp.points,
        "createdAt" to sp.createdAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun cashDrawerSessionToMap(s: CashDrawerSession) = mapOf(
        "sessionCode" to s.sessionCode,
        "status" to s.status,
        "openedBy" to s.openedBy,
        "openedByEmail" to s.openedByEmail,
        "openedAt" to s.openedAt,
        "openingCash" to s.openingCash,
        "openingNotes" to s.openingNotes,
        "closedBy" to s.closedBy,
        "closedAt" to s.closedAt,
        "expectedCash" to s.expectedCash,
        "actualCash" to s.actualCash,
        "discrepancy" to s.discrepancy,
        "closingNotes" to s.closingNotes,
        "updatedAt" to s.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun cashDrawerMovementToMap(m: CashDrawerMovement) = mapOf(
        "sessionCode" to m.sessionCode,
        "type" to m.type,
        "amount" to m.amount,
        "category" to m.category,
        "notes" to m.notes,
        "createdBy" to m.createdBy,
        "createdAt" to m.createdAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun payrollConfigToMap(c: PayrollConfig) = mapOf(
        "workStartHour" to c.workStartHour,
        "workStartMinute" to c.workStartMinute,
        "lateToleranceMinutes" to c.lateToleranceMinutes,
        "pointValue" to c.pointValue,
        "targetPoints" to c.targetPoints,
        "targetBonusAmount" to c.targetBonusAmount,
        "pointsLow" to c.pointsLow,
        "pointsMedium" to c.pointsMedium,
        "pointsHigh" to c.pointsHigh,
        "absensiOtomatisAktif" to c.absensiOtomatisAktif,
        "shopLatitude" to c.shopLatitude,
        "shopLongitude" to c.shopLongitude,
        "attendanceRadiusMeters" to c.attendanceRadiusMeters,
        "defaultBreakStart" to c.defaultBreakStart,
        "defaultBreakEnd" to c.defaultBreakEnd,
        "defaultWorkEnd" to c.defaultWorkEnd,
        "checkInIntervalMinutes" to c.checkInIntervalMinutes,
        "checkOutIntervalMinutes" to c.checkOutIntervalMinutes,
        "postCheckoutVerifyMinutes" to c.postCheckoutVerifyMinutes,
        "updatedAt" to c.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun employeeAttendanceToMap(a: EmployeeAttendance) = mapOf(
        "attendanceCode" to a.attendanceCode,
        "technicianName" to a.technicianName,
        "userEmail" to a.userEmail,
        "dateKey" to a.dateKey,
        "weekCode" to a.weekCode,
        "checkInAt" to a.checkInAt,
        "checkOutAt" to a.checkOutAt,
        "isLate" to a.isLate,
        "lateMinutes" to a.lateMinutes,
        "status" to a.status,
        "sumber" to a.sumber,
        "checkOutSource" to a.checkOutSource,
        "notes" to a.notes,
        "updatedAt" to a.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun employeeRequestToMap(r: EmployeeRequest) = mapOf(
        "requestCode" to r.requestCode,
        "technicianName" to r.technicianName,
        "userEmail" to r.userEmail,
        "type" to r.type,
        "status" to r.status,
        "startDateKey" to r.startDateKey,
        "endDateKey" to r.endDateKey,
        "isPaidLeave" to r.isPaidLeave,
        "requestedAmount" to r.requestedAmount,
        "approvedWeeklyDeduction" to r.approvedWeeklyDeduction,
        "remainingAmount" to r.remainingAmount,
        "reason" to r.reason,
        "adminNote" to r.adminNote,
        "reviewedBy" to r.reviewedBy,
        "reviewedAt" to r.reviewedAt,
        "createdAt" to r.createdAt,
        "updatedAt" to r.updatedAt,
        "subType" to r.subType,
        "targetDateKey" to r.targetDateKey,
        "proposedCheckInAt" to r.proposedCheckInAt,
        "proposedCheckOutAt" to r.proposedCheckOutAt,
        "proposedAttendanceStatus" to r.proposedAttendanceStatus,
        "targetRepairId" to r.targetRepairId,
        "proposedPoints" to r.proposedPoints,
        "proposedWeekCode" to r.proposedWeekCode,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun employeeAnnouncementToMap(a: EmployeeAnnouncement) = mapOf(
        "announcementCode" to a.announcementCode,
        "title" to a.title,
        "message" to a.message,
        "isPinned" to a.isPinned,
        "createdBy" to a.createdBy,
        "createdAt" to a.createdAt,
        "updatedAt" to a.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun weeklyPayrollToMap(p: WeeklyPayrollRecord) = mapOf(
        "payrollCode" to p.payrollCode,
        "weekCode" to p.weekCode,
        "weekStartMillis" to p.weekStartMillis,
        "weekEndMillis" to p.weekEndMillis,
        "technicianName" to p.technicianName,
        "userEmail" to p.userEmail,
        "snapshotDailyRate" to p.snapshotDailyRate,
        "snapshotPointValue" to p.snapshotPointValue,
        "snapshotTargetPoints" to p.snapshotTargetPoints,
        "snapshotTargetBonus" to p.snapshotTargetBonus,
        "presentDays" to p.presentDays,
        "lateDays" to p.lateDays,
        "paidLeaveDays" to p.paidLeaveDays,
        "unpaidLeaveDays" to p.unpaidLeaveDays,
        "absentDays" to p.absentDays,
        "totalPoints" to p.totalPoints,
        "completedServicesCount" to p.completedServicesCount,
        "baseSalary" to p.baseSalary,
        "pointBonus" to p.pointBonus,
        "targetBonus" to p.targetBonus,
        "kasbonDeduction" to p.kasbonDeduction,
        "totalPay" to p.totalPay,
        "status" to p.status,
        "kasbonDeductionsJson" to p.kasbonDeductionsJson,
        "notes" to p.notes,
        "closedBy" to p.closedBy,
        "closedAt" to p.closedAt,
        "paidBy" to p.paidBy,
        "paidAt" to p.paidAt,
        "updatedAt" to p.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun pointAdjustmentToMap(
        pa: PointAdjustment,
        repair: RepairRecord? = null,
        tech: Technician? = null
    ) = mapOf(
        "repairId" to pa.repairId,
        "technicianId" to pa.technicianId,
        "repairCreatedAt" to repair?.createdAt,
        "serviceId" to repair?.let { repairDocId(it) },
        "technicianName" to tech?.name,
        "technicianEmail" to tech?.userEmail,
        "deltaPoints" to pa.deltaPoints,
        "reason" to pa.reason,
        "createdBy" to pa.createdBy,
        "createdAt" to pa.createdAt,
        "updatedAt" to pa.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun ijinToMap(item: Ijin, tech: Technician? = null) = mapOf(
        "teknisiId" to item.teknisiId,
        "teknisiName" to tech?.name,
        "teknisiEmail" to tech?.userEmail,
        "tanggal" to item.tanggal,
        "alasan" to item.alasan,
        "status" to item.status.name,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun bonToMap(item: Bon, tech: Technician? = null) = mapOf(
        "teknisiId" to item.teknisiId,
        "teknisiName" to tech?.name,
        "teknisiEmail" to tech?.userEmail,
        "tanggal" to item.tanggal,
        "nominal" to item.nominal,
        "keterangan" to item.keterangan,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun bonPotonganToMap(
        item: BonPotongan,
        bon: Bon? = null,
        tech: Technician? = null
    ) = mapOf(
        "bonId" to item.bonId,
        "bonTanggal" to bon?.tanggal,
        "bonTeknisiName" to tech?.name,
        "bonTeknisiEmail" to tech?.userEmail,
        "tanggal" to item.tanggal,
        "nominal" to item.nominal,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun snapshotPeriodeToMap(item: SnapshotPeriode, tech: Technician? = null) = mapOf(
        "periode" to item.periode,
        "teknisiId" to item.teknisiId,
        "teknisiName" to tech?.name,
        "teknisiEmail" to tech?.userEmail,
        "tarifHarian" to item.tarifHarian,
        "nilaiPoin" to item.nilaiPoin,
        "targetPoin" to item.targetPoin,
        "nominalBonus" to item.nominalBonus,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun snapshotPeriodeRevisionToMap(item: SnapshotPeriodeRevision, tech: Technician? = null) = mapOf(
        "snapshotId" to item.snapshotId,
        "periode" to item.periode,
        "teknisiId" to item.teknisiId,
        "teknisiName" to tech?.name,
        "teknisiEmail" to tech?.userEmail,
        "oldTarifHarian" to item.oldTarifHarian,
        "oldNilaiPoin" to item.oldNilaiPoin,
        "oldTargetPoin" to item.oldTargetPoin,
        "oldNominalBonus" to item.oldNominalBonus,
        "newTarifHarian" to item.newTarifHarian,
        "newNilaiPoin" to item.newNilaiPoin,
        "newTargetPoin" to item.newTargetPoin,
        "newNominalBonus" to item.newNominalBonus,
        "waktu" to item.waktu,
        "diubahOleh" to item.diubahOleh,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun lokasiCekToMap(item: LokasiCek, tech: Technician? = null) = mapOf(
        "teknisiId" to item.teknisiId,
        "teknisiName" to tech?.name,
        "teknisiEmail" to tech?.userEmail,
        "waktu" to item.waktu,
        "jenis" to item.jenis.name,
        "dalamRadius" to item.dalamRadius,
        "jarak" to item.jarak,
        "mockLocation" to item.mockLocation,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun pointCatalogToMap(item: PointCatalog) = mapOf(
        "jenisServis" to item.jenisServis.trim(),
        "poin" to item.poin.coerceAtLeast(0),
        "kataKunci" to item.kataKunci.trim(),
        "aktif" to item.aktif,
        "updatedBy" to item.updatedBy,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun pointSuggestionToMap(item: PointSuggestion, repair: RepairRecord? = null) = mapOf(
        "repairId" to item.repairId,
        "repairServiceId" to repair?.let { repairDocId(it) },
        "kandidatJson" to item.kandidatJson,
        "kepercayaan" to item.kepercayaan,
        "status" to item.status,
        "diputuskanOleh" to item.diputuskanOleh,
        "diputuskanAt" to item.diputuskanAt,
        "createdAt" to item.createdAt,
        "updatedAt" to item.updatedAt,
        "sourceDeviceId" to deviceId,
        "syncUpdatedAt" to System.currentTimeMillis()
    )

    private fun userToMap(user: User): Map<String, Any?> {
        val email = user.username.trim().lowercase(Locale.ROOT)
        val owner = isOwnerEmail(email)
        val hasV6Pin = com.example.util.PinHasher.hasSixDigitPin(user.pin, user.salt)
        val map = mutableMapOf<String, Any?>(
            "name" to user.name.trim(),
            "username" to email,
            "role" to if (owner) "Admin" else user.role,
            "permissionDashboard" to if (owner) true else user.permissionDashboard,
            "permissionCashier" to if (owner) true else user.permissionCashier,
            "permissionServices" to if (owner) true else user.permissionServices,
            "permissionInventory" to if (owner) true else user.permissionInventory,
            "permissionCustomers" to if (owner) true else user.permissionCustomers,
            "permissionUsers" to if (owner) true else user.permissionUsers,
            "permissionSettings" to if (owner) true else user.permissionSettings,
            "isActive" to if (owner) true else user.isActive,
            "createdAt" to user.createdAt,
            "sourceDeviceId" to deviceId,
            "syncUpdatedAt" to System.currentTimeMillis()
        )
        if (hasV6Pin) {
            map["pinHash"] = user.pin
            map["pinSalt"] = user.salt
        }
        return map
    }

    fun pushRepair(repair: RepairRecord) = launchUserPush("repairs", repairDocId(repair), repairToMap(repair))
    fun pushSparePart(part: SparePart) = launchUserPush("spare_parts", partDocId(part), partToMap(part))
    fun pushCustomer(customer: Customer) = launchUserPush("customers", custDocId(customer), customerToMap(customer))
    fun pushTransaction(tx: Transaction) = launchUserPush("transactions", txDocId(tx), transactionToMap(tx))
    fun pushTechnician(tech: Technician) = launchUserPush("technicians", techDocId(tech), technicianToMap(tech))
    fun pushPreOrder(order: PreOrder) = launchUserPush("pre_orders", preOrderDocId(order), preOrderToMap(order))
    fun pushRequestedItem(item: RequestedItem) = launchUserPush("requested_items", requestedItemDocId(item), requestedItemToMap(item))
    fun pushNoteReminder(note: NoteReminder) = launchUserPush("note_reminders", noteDocId(note), noteToMap(note))
    fun pushServiceProduct(sp: ServiceProduct) = launchUserPush("service_products", serviceProductDocId(sp), serviceProductToMap(sp))
    fun pushCashDrawerSession(session: CashDrawerSession) = launchUserPush("cash_drawer_sessions", cashDrawerSessionDocId(session), cashDrawerSessionToMap(session))
    fun pushCashDrawerMovement(movement: CashDrawerMovement) = launchUserPush("cash_drawer_movements", cashDrawerMovementDocId(movement), cashDrawerMovementToMap(movement))
    fun pushPayrollConfig(config: PayrollConfig) = launchUserPush("payroll_configs", payrollConfigDocId(), payrollConfigToMap(config))
    fun pushEmployeeAttendance(att: EmployeeAttendance) = launchUserPush("employee_attendances", employeeAttendanceDocId(att), employeeAttendanceToMap(att))
    fun pushEmployeeRequest(req: EmployeeRequest) = launchUserPush("employee_requests", employeeRequestDocId(req), employeeRequestToMap(req))
    fun pushEmployeeAnnouncement(ann: EmployeeAnnouncement) = launchUserPush("employee_announcements", employeeAnnouncementDocId(ann), employeeAnnouncementToMap(ann))
    fun pushWeeklyPayroll(pay: WeeklyPayrollRecord) = launchUserPush("weekly_payrolls", weeklyPayrollDocId(pay), weeklyPayrollToMap(pay))
    fun pushPointAdjustment(pa: PointAdjustment, repair: RepairRecord? = null, tech: Technician? = null) =
        launchUserPush("point_adjustments", pointAdjustmentDocId(pa), pointAdjustmentToMap(pa, repair, tech))
    fun pushIjin(item: Ijin, tech: Technician? = null) =
        launchUserPush("ijin", ijinDocId(item), ijinToMap(item, tech))
    fun pushBon(item: Bon, tech: Technician? = null) =
        launchUserPush("bon", bonDocId(item), bonToMap(item, tech))
    fun pushBonPotongan(item: BonPotongan, bon: Bon? = null, tech: Technician? = null) =
        launchUserPush("bon_potongan", bonPotonganDocId(item), bonPotonganToMap(item, bon, tech))
    fun pushSnapshotPeriode(item: SnapshotPeriode, tech: Technician? = null) =
        launchUserPush("snapshot_periode", snapshotPeriodeDocId(item), snapshotPeriodeToMap(item, tech))
    fun pushSnapshotPeriodeRevision(item: SnapshotPeriodeRevision, tech: Technician? = null) =
        launchUserPush("snapshot_periode_revisions", snapshotPeriodeRevisionDocId(item), snapshotPeriodeRevisionToMap(item, tech))
    fun pushLokasiCek(item: LokasiCek, tech: Technician? = null) =
        launchUserPush("lokasi_cek", lokasiCekDocId(item), lokasiCekToMap(item, tech))
    fun pushPointCatalog(item: PointCatalog) =
        launchUserPush("point_catalog", pointCatalogDocId(item), pointCatalogToMap(item))
    fun pushPointSuggestion(item: PointSuggestion, repair: RepairRecord? = null) =
        launchUserPush("point_suggestions", pointSuggestionDocId(item, repair), pointSuggestionToMap(item, repair))

    fun pushUser(user: User) {
        if (!user.username.contains("@")) return
        launchUserPush("users", userDocId(user), userToMap(user))
    }

    suspend fun pushUserNow(user: User) {
        if (!user.username.contains("@")) return
        val db = firestore ?: return
        if (!checkNetworkAvailable()) return
        pushDocInternal(db, "users", userDocId(user), userToMap(user), isUserMutation = true)
    }

    fun deleteUserFromCloud(user: User) {
        if (!user.username.contains("@") || isOwnerEmail(user.username)) return
        val targetEmail = normalizeText(user.username)
        deleteMatchingFromCloud("users", userDocId(user)) { doc ->
            normalizeText(doc.get("username")) == targetEmail
        }
    }

    fun deleteFromCloud(collectionName: String, documentId: String) {
        val docId = sanitizeDocId(documentId)
        val ts = System.currentTimeMillis()
        recordTombstone(collectionName, docId, ts)
        addPendingDelete("$collectionName|$docId|$ts")
        val db = firestore ?: return
        trackDeleteJob { runCloudDelete(db, collectionName, docId, ts) }
    }

    /**
     * Menghapus dokumen utama beserta seluruh dokumen lain di koleksi Firestore yang
     * cocok secara case-insensitive / ternormalisasi (mis. saat ID dokumen lama berbeda
     * karena perubahan huruf besar/kecil, spasi, format nomor HP, SKU, atau nama).
     */
    private fun deleteMatchingFromCloud(
        collectionName: String,
        primaryDocId: String,
        matchesDoc: (DocumentSnapshot) -> Boolean
    ) {
        val safePrimary = sanitizeDocId(primaryDocId)
        val ts = System.currentTimeMillis()
        recordTombstone(collectionName, safePrimary, ts)
        addPendingDelete("$collectionName|$safePrimary|$ts")
        val db = firestore ?: return
        trackDeleteJob {
            val idsToDelete = linkedSetOf(safePrimary)
            try {
                val (snap, _) = getFreshCollection(db, collectionName)
                for (doc in snap.documents) {
                    val isSameId = doc.id.equals(safePrimary, ignoreCase = true)
                    if (isSameId || matchesDoc(doc)) {
                        if (idsToDelete.add(doc.id)) {
                            recordTombstone(collectionName, doc.id, ts)
                            addPendingDelete("$collectionName|${doc.id}|$ts")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gagal memindai dokumen cocok di $collectionName untuk $safePrimary", e)
            }
            for (id in idsToDelete) {
                runCloudDelete(db, collectionName, id, ts)
            }
        }
    }

    fun deleteRepairFromCloud(repair: RepairRecord) {
        val targetServiceId = repairDocId(repair)
        deleteMatchingFromCloud("repairs", targetServiceId) { doc ->
            val createdAt = (doc.get("createdAt") as? Number)?.toLong()
            val serviceId = doc.getString("serviceId") ?: ""
            createdAt == repair.createdAt || serviceId.equals(targetServiceId, ignoreCase = true)
        }
    }

    fun deleteSparePartFromCloud(part: SparePart) {
        val targetSku = normalizeText(part.sku)
        val targetName = normalizeText(part.name)
        deleteMatchingFromCloud("spare_parts", partDocId(part)) { doc ->
            val docSku = normalizeText(doc.get("sku"))
            val docName = normalizeText(doc.get("name"))
            (targetSku.isNotBlank() && docSku == targetSku) ||
                (targetName.isNotBlank() && docName == targetName)
        }
    }

    fun deleteCustomerFromCloud(customer: Customer) {
        val targetPhoneDigits = normalizeDigits(customer.phone)
        val targetName = normalizeText(customer.name)
        deleteMatchingFromCloud("customers", custDocId(customer)) { doc ->
            val docPhoneDigits = normalizeDigits(doc.get("phone"))
            val docName = normalizeText(doc.get("name"))
            (targetPhoneDigits.isNotBlank() && docPhoneDigits == targetPhoneDigits) ||
                (targetName.isNotBlank() && docName == targetName)
        }
    }

    fun deleteTechnicianFromCloud(tech: Technician) {
        val targetName = normalizeText(tech.name)
        deleteMatchingFromCloud("technicians", techDocId(tech)) { doc ->
            targetName.isNotBlank() && normalizeText(doc.get("name")) == targetName
        }
    }

    fun deleteTransactionFromCloud(tx: Transaction) {
        val targetInv = normalizeText(tx.invoiceNumber)
        deleteMatchingFromCloud("transactions", txDocId(tx)) { doc ->
            targetInv.isNotBlank() && normalizeText(doc.get("invoiceNumber")) == targetInv
        }
    }

    fun deletePreOrderFromCloud(order: PreOrder) = deleteMatchingFromCloud(
        collectionName = "pre_orders",
        primaryDocId = preOrderDocId(order)
    ) { doc ->
        (doc.get("createdAt") as? Number)?.toLong() == order.createdAt
    }

    fun deleteRequestedItemFromCloud(item: RequestedItem) = deleteMatchingFromCloud(
        collectionName = "requested_items",
        primaryDocId = requestedItemDocId(item)
    ) { doc ->
        (doc.get("createdAt") as? Number)?.toLong() == item.createdAt
    }

    fun deleteNoteFromCloud(note: NoteReminder) = deleteMatchingFromCloud(
        collectionName = "note_reminders",
        primaryDocId = noteDocId(note)
    ) { doc ->
        (doc.get("createdAt") as? Number)?.toLong() == note.createdAt
    }

    fun deleteCashDrawerSessionFromCloud(session: CashDrawerSession) = deleteMatchingFromCloud(
        collectionName = "cash_drawer_sessions",
        primaryDocId = cashDrawerSessionDocId(session)
    ) { doc ->
        (doc.getString("sessionCode") == session.sessionCode) ||
            ((doc.get("openedAt") as? Number)?.toLong() == session.openedAt)
    }

    fun deleteCashDrawerMovementFromCloud(movement: CashDrawerMovement) = deleteMatchingFromCloud(
        collectionName = "cash_drawer_movements",
        primaryDocId = cashDrawerMovementDocId(movement)
    ) { doc ->
        (doc.get("createdAt") as? Number)?.toLong() == movement.createdAt
    }

    fun deleteEmployeeAttendanceFromCloud(att: EmployeeAttendance) = deleteMatchingFromCloud(
        collectionName = "employee_attendances",
        primaryDocId = employeeAttendanceDocId(att)
    ) { doc ->
        doc.getString("attendanceCode") == att.attendanceCode
    }

    fun deleteEmployeeRequestFromCloud(req: EmployeeRequest) = deleteMatchingFromCloud(
        collectionName = "employee_requests",
        primaryDocId = employeeRequestDocId(req)
    ) { doc ->
        doc.getString("requestCode") == req.requestCode
    }

    fun deleteEmployeeAnnouncementFromCloud(ann: EmployeeAnnouncement) = deleteMatchingFromCloud(
        collectionName = "employee_announcements",
        primaryDocId = employeeAnnouncementDocId(ann)
    ) { doc ->
        doc.getString("announcementCode") == ann.announcementCode
    }

    fun deleteWeeklyPayrollFromCloud(pay: WeeklyPayrollRecord) = deleteMatchingFromCloud(
        collectionName = "weekly_payrolls",
        primaryDocId = weeklyPayrollDocId(pay)
    ) { doc ->
        doc.getString("payrollCode") == pay.payrollCode
    }

    fun deletePointAdjustmentFromCloud(pa: PointAdjustment) = deleteMatchingFromCloud(
        collectionName = "point_adjustments",
        primaryDocId = pointAdjustmentDocId(pa)
    ) { doc ->
        ((doc.get("createdAt") as? Number)?.toLong() == pa.createdAt) &&
            ((doc.get("repairId") as? Number)?.toInt() == pa.repairId)
    }

    fun deleteIjinFromCloud(item: Ijin) = deleteMatchingFromCloud(
        collectionName = "ijin",
        primaryDocId = ijinDocId(item)
    ) { doc ->
        ((doc.get("tanggal") as? Number)?.toLong() == item.tanggal) &&
            ((doc.get("teknisiId") as? Number)?.toInt() == item.teknisiId)
    }

    fun deleteBonFromCloud(item: Bon) = deleteMatchingFromCloud(
        collectionName = "bon",
        primaryDocId = bonDocId(item)
    ) { doc ->
        ((doc.get("tanggal") as? Number)?.toLong() == item.tanggal) &&
            ((doc.get("teknisiId") as? Number)?.toInt() == item.teknisiId)
    }

    fun deleteBonPotonganFromCloud(item: BonPotongan) = deleteMatchingFromCloud(
        collectionName = "bon_potongan",
        primaryDocId = bonPotonganDocId(item)
    ) { doc ->
        ((doc.get("tanggal") as? Number)?.toLong() == item.tanggal) &&
            ((doc.get("bonId") as? Number)?.toInt() == item.bonId)
    }

    fun deleteSnapshotPeriodeFromCloud(item: SnapshotPeriode) = deleteMatchingFromCloud(
        collectionName = "snapshot_periode",
        primaryDocId = snapshotPeriodeDocId(item)
    ) { doc ->
        (doc.getString("periode") == item.periode) &&
            ((doc.get("teknisiId") as? Number)?.toInt() == item.teknisiId)
    }

    fun deleteSnapshotPeriodeRevisionFromCloud(item: SnapshotPeriodeRevision) = deleteMatchingFromCloud(
        collectionName = "snapshot_periode_revisions",
        primaryDocId = snapshotPeriodeRevisionDocId(item)
    ) { doc ->
        (doc.getString("periode") == item.periode) &&
            ((doc.get("teknisiId") as? Number)?.toInt() == item.teknisiId) &&
            ((doc.get("waktu") as? Number)?.toLong() == item.waktu)
    }

    fun deleteLokasiCekFromCloud(item: LokasiCek) = deleteMatchingFromCloud(
        collectionName = "lokasi_cek",
        primaryDocId = lokasiCekDocId(item)
    ) { doc ->
        ((doc.get("teknisiId") as? Number)?.toInt() == item.teknisiId) &&
            ((doc.get("waktu") as? Number)?.toLong() == item.waktu) &&
            (doc.getString("jenis") == item.jenis.name)
    }

    fun deletePointCatalogFromCloud(item: PointCatalog) = deleteMatchingFromCloud(
        collectionName = "point_catalog",
        primaryDocId = pointCatalogDocId(item)
    ) { doc ->
        doc.getString("jenisServis")?.trim().equals(item.jenisServis.trim(), ignoreCase = true)
    }

    fun deletePointSuggestionFromCloud(item: PointSuggestion, repair: RepairRecord? = null) = deleteMatchingFromCloud(
        collectionName = "point_suggestions",
        primaryDocId = pointSuggestionDocId(item, repair)
    ) { doc ->
        val sid = repair?.let { repairDocId(it) }
        (sid != null && doc.getString("repairServiceId") == sid) ||
            ((doc.get("repairId") as? Number)?.toInt() == item.repairId)
    }

    /**
     * Menghapus SELURUH dokumen di sebuah koleksi Firestore (termasuk dokumen yang sudah
     * tidak ada di database lokal) beserta penulisan tombstone agar perangkat lain ikut bersih.
     */
    suspend fun clearCollectionOnCloud(
        collectionName: String,
        knownLocalDocIds: List<String> = emptyList()
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext Result.failure(
            IllegalStateException("Firebase Firestore belum terhubung")
        )
        syncMutex.withLock {
            val ts = System.currentTimeMillis()
            val allIds = linkedSetOf<String>()
            knownLocalDocIds.forEach { allIds.add(sanitizeDocId(it)) }
            return@withLock try {
                val (snap, _) = getFreshCollection(db, collectionName)
                snap.documents.forEach { allIds.add(it.id) }

                for (docId in allIds) {
                    recordTombstone(collectionName, docId, ts)
                    addPendingDelete("$collectionName|$docId|$ts")
                }

                // Maksimal 200 dokumen per WriteBatch (400 operasi < batas 500 Firestore)
                for (chunk in allIds.chunked(200)) {
                    val batch = db.batch()
                    for (docId in chunk) {
                        batch.set(
                            db.collection(TOMBSTONE_COLLECTION).document(tDocId(collectionName, docId)),
                            mapOf(
                                "collection" to collectionName,
                                "docId" to docId,
                                "deletedAt" to ts,
                                "sourceDeviceId" to deviceId
                            )
                        )
                        batch.delete(db.collection(collectionName).document(docId))
                    }
                    batch.commit().await()
                    for (docId in chunk) {
                        removePendingDelete(collectionName, docId)
                    }
                }

                updateSyncTimestamp()
                Result.success(allIds.size)
            } catch (e: Exception) {
                val msg = "Gagal mengosongkan $collectionName di cloud: ${e.localizedMessage ?: "Cek koneksi internet"}"
                Log.e(TAG, msg, e)
                _syncUiState.value = _syncUiState.value.copy(lastError = msg)
                Result.failure(Exception(msg, e))
            }
        }
    }
}

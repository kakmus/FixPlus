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
        if (existing != null && existing.updatedAt >= updatedAt) return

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

        appDao.insertRepairRecord(
            RepairRecord(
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
                warrantyDays = (data["warrantyDays"] as? Number)?.toInt() ?: 0
            )
        )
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
        val existing = appDao.getTechnicianByName(name)
        appDao.insertTechnician(
            Technician(
                id = existing?.id ?: 0,
                name = name,
                phone = data["phone"] as? String ?: "",
                isAvailable = data["isAvailable"] as? Boolean ?: true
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

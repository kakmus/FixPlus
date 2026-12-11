package com.example.data.sync

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.data.*
import com.example.domain.model.RepairStatus
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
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

data class CloudSyncUiState(
    val isSyncing: Boolean = false,
    val isConnected: Boolean = true,
    val lastSyncAt: Long = 0L,
    val connectedDevicesCount: Int = 1,
    val lastMessage: String? = null,
    val lastError: String? = null,
    val totalSyncedItems: Int = 0
)

class FirestoreSyncManager(
    private val context: Context,
    private val appDao: AppDao
) {
    companion object {
        private const val TAG = "FirestoreSyncManager"
        private const val PREFS_NAME = "firestore_sync_prefs"
        private const val KEY_DEVICE_ID = "sync_device_id"
        private const val KEY_LAST_SYNC_AT = "last_sync_timestamp"
        private const val KEY_PENDING_TOMBSTONES = "pending_tombstones"
        private const val TOMBSTONE_TTL_MS = 7L * 24 * 60 * 60 * 1000 // 7 hari
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val deviceId: String = prefs.getString(KEY_DEVICE_ID, null) ?: run {
        val newId = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, newId).apply()
        newId
    }

    // === TOMBSTONE (SOFT DELETE) TRACKING ===
    // Mencegah data yang sudah dihapus muncul kembali saat sinkronisasi dari cloud.
    // Saat user menghapus data lokal, kita catat docId sebagai "pending tombstone"
    // dan tulis field deletedAt ke cloud. Device lain melihat deletedAt lalu
    // menghapus copy lokal mereka. Pending tombstone lokal mencegah re-insert
    // sebelum tombstone benar-benar terkirim ke cloud (race condition).
    private fun tombstoneKey(collection: String, docId: String) = "$collection/$docId"

    private fun addPendingTombstone(collection: String, docId: String) {
        val key = "${tombstoneKey(collection, docId)}:${System.currentTimeMillis()}"
        val current = prefs.getStringSet(KEY_PENDING_TOMBSTONES, emptySet())!!.toMutableSet()
        current.add(key)
        prefs.edit().putStringSet(KEY_PENDING_TOMBSTONES, current).apply()
    }

    private fun isPendingTombstone(collection: String, docId: String): Boolean {
        val prefix = "${tombstoneKey(collection, docId)}:"
        val set = prefs.getStringSet(KEY_PENDING_TOMBSTONES, emptySet())!!
        return set.any { it.startsWith(prefix) }
    }

    private fun removePendingTombstone(collection: String, docId: String) {
        val prefix = "${tombstoneKey(collection, docId)}:"
        val current = prefs.getStringSet(KEY_PENDING_TOMBSTONES, emptySet())!!.toMutableSet()
        current.removeAll { it.startsWith(prefix) }
        prefs.edit().putStringSet(KEY_PENDING_TOMBSTONES, current).apply()
    }

    private fun cleanupOldTombstones() {
        val cutoff = System.currentTimeMillis() - TOMBSTONE_TTL_MS
        val current = prefs.getStringSet(KEY_PENDING_TOMBSTONES, emptySet())!!
        val filtered = current.filter { entry ->
            val ts = entry.substringAfterLast(":").toLongOrNull() ?: 0L
            ts >= cutoff
        }.toSet()
        if (filtered.size != current.size) {
            prefs.edit().putStringSet(KEY_PENDING_TOMBSTONES, filtered).apply()
        }
    }

    /**
     * Cek apakah dokumen cloud adalah tombstone (sudah dihapus di device lain)
     * atau sedang dalam proses penghapusan lokal (pending tombstone).
     * Return true -> caller harus hapus data lokal & skip re-insert.
     */
    private fun checkTombstone(collection: String, docId: String, data: Map<String, Any?>): Boolean {
        val deletedAt = (data["deletedAt"] as? Number)?.toLong()
        if (deletedAt != null) {
            removePendingTombstone(collection, docId)
            return true
        }
        return isPendingTombstone(collection, docId)
    }

    private val firestoreDbId: String by lazy {
        val resId = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
        if (resId != 0) context.getString(resId) else "ai-studio-android-servishp-25c455cb-8158-4fd1-8c81-222ab104180e"
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            val app = FirebaseApp.getInstance()
            FirebaseFirestore.getInstance(app, firestoreDbId)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal menginisialisasi Firestore dengan database ID: $firestoreDbId", e)
            null
        }
    }

    private val syncScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _syncUiState = MutableStateFlow(
        CloudSyncUiState(
            lastSyncAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L),
            isConnected = firestore != null
        )
    )
    val syncUiState: StateFlow<CloudSyncUiState> = _syncUiState.asStateFlow()

    private val activeListeners = mutableListOf<ListenerRegistration>()
    private var heartbeatJob: Job? = null
    private var isApplyingRemoteUpdate = false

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

        // 1. Jalankan initial push & pull
        syncScope.launch {
            try {
                syncAllNow(isInitial = true)
            } catch (e: Exception) {
                Log.e(TAG, "Gagal sinkronisasi awal", e)
            }
        }

        // 2. Daftarkan realtime listener untuk masing-masing koleksi
        registerRepairsListener(db)
        registerSparePartsListener(db)
        registerCustomersListener(db)
        registerTransactionsListener(db)
        registerTechniciansListener(db)
        registerPreOrdersListener(db)
        registerRequestedItemsListener(db)
        registerNoteRemindersListener(db)
        registerServiceProductsListener(db)
        registerHeartbeat(db)
    }

    fun stopRealtimeSync() {
        activeListeners.forEach { it.remove() }
        activeListeners.clear()
        heartbeatJob?.cancel()
        heartbeatJob = null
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
                delay(60_000L) // Tiap 1 menit
            }
        }

        val listener = db.collection("device_sessions").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            val threshold = System.currentTimeMillis() - (10 * 60 * 1000L) // 10 menit terakhir
            var activeCount = 0
            for (doc in snapshot.documents) {
                val lastActive = doc.getLong("lastActive") ?: 0L
                if (lastActive >= threshold) {
                    activeCount++
                }
            }
            _syncUiState.value = _syncUiState.value.copy(
                connectedDevicesCount = activeCount.coerceAtLeast(1)
            )
        }
        activeListeners.add(listener)
    }

    // === REPAIRS LISTENER ===
    private fun registerRepairsListener(db: FirebaseFirestore) {
        val listener = db.collection("repairs").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Error realtime repairs listener", error)
                return@addSnapshotListener
            }
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue // abaikan echo lokal
                        applyRemoteRepair(doc)
                    }
                    updateSyncTimestamp()
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying remote repairs", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    private suspend fun applyRemoteRepair(doc: DocumentSnapshot) {
        val data = doc.data ?: return
        // Cek tombstone: jika dokumen sudah dihapus di device lain, hapus lokal & skip
        if (checkTombstone("repairs", doc.id, data)) {
            val createdAt = (data["createdAt"] as? Number)?.toLong()
            if (createdAt != null) {
                appDao.getRepairByCreatedAt(createdAt)?.let { appDao.deleteRepairRecord(it) }
            }
            return
        }
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: return
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt

        val existing = appDao.getRepairByCreatedAt(createdAt)
        if (existing != null && existing.updatedAt >= updatedAt) {
            return // Data lokal sudah sama atau lebih baru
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

        val statusStr = data["status"] as? String ?: "ANTRI"
        val repairStatus = try {
            RepairStatus.valueOf(statusStr)
        } catch (_: Exception) {
            RepairStatus.ANTRI
        }

        val repair = RepairRecord(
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
        appDao.insertRepairRecord(repair)
    }

    // === SPARE PARTS LISTENER ===
    private fun registerSparePartsListener(db: FirebaseFirestore) {
        val listener = db.collection("spare_parts").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Error realtime spare parts listener", error)
                return@addSnapshotListener
            }
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        applyRemoteSparePart(doc)
                    }
                    updateSyncTimestamp()
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying remote spare parts", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    private suspend fun applyRemoteSparePart(doc: DocumentSnapshot) {
        val data = doc.data ?: return
        if (checkTombstone("spare_parts", doc.id, data)) {
            val name = data["name"] as? String ?: return
            val sku = data["sku"] as? String ?: ""
            val existing = if (sku.isNotBlank()) {
                appDao.getSparePartBySku(sku) ?: appDao.getSparePartByName(name)
            } else {
                appDao.getSparePartByName(name)
            }
            existing?.let { appDao.deleteSparePart(it) }
            return
        }
        val name = data["name"] as? String ?: return
        val sku = data["sku"] as? String ?: ""

        val existing = if (sku.isNotBlank()) {
            appDao.getSparePartBySku(sku) ?: appDao.getSparePartByName(name)
        } else {
            appDao.getSparePartByName(name)
        }

        val part = SparePart(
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
        appDao.insertSparePart(part)
    }

    // === CUSTOMERS LISTENER ===
    private fun registerCustomersListener(db: FirebaseFirestore) {
        val listener = db.collection("customers").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Error realtime customers listener", error)
                return@addSnapshotListener
            }
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        applyRemoteCustomer(doc)
                    }
                    updateSyncTimestamp()
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying remote customers", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    private suspend fun applyRemoteCustomer(doc: DocumentSnapshot) {
        val data = doc.data ?: return
        if (checkTombstone("customers", doc.id, data)) {
            val name = data["name"] as? String ?: return
            val phone = data["phone"] as? String ?: ""
            val existing = if (phone.isNotBlank()) {
                appDao.getCustomerByPhone(phone) ?: appDao.getCustomerByName(name)
            } else {
                appDao.getCustomerByName(name)
            }
            existing?.let { appDao.deleteCustomer(it) }
            return
        }
        val name = data["name"] as? String ?: return
        val phone = data["phone"] as? String ?: ""

        val existing = if (phone.isNotBlank()) {
            appDao.getCustomerByPhone(phone) ?: appDao.getCustomerByName(name)
        } else {
            appDao.getCustomerByName(name)
        }

        val customer = Customer(
            id = existing?.id ?: 0,
            name = name,
            phone = phone,
            email = data["email"] as? String ?: "",
            address = data["address"] as? String ?: "",
            loyaltyPoints = (data["loyaltyPoints"] as? Number)?.toInt() ?: 0,
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        )
        appDao.insertCustomer(customer)
    }

    // === TRANSACTIONS LISTENER ===
    private fun registerTransactionsListener(db: FirebaseFirestore) {
        val listener = db.collection("transactions").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Error realtime transactions listener", error)
                return@addSnapshotListener
            }
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        applyRemoteTransaction(doc)
                    }
                    updateSyncTimestamp()
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying remote transactions", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    private suspend fun applyRemoteTransaction(doc: DocumentSnapshot) {
        val data = doc.data ?: return
        if (checkTombstone("transactions", doc.id, data)) {
            val invoiceNumber = data["invoiceNumber"] as? String ?: return
            appDao.getTransactionByInvoice(invoiceNumber)?.let { appDao.deleteTransaction(it) }
            return
        }
        val invoiceNumber = data["invoiceNumber"] as? String ?: return

        val existing = appDao.getTransactionByInvoice(invoiceNumber)
        if (existing != null) {
            // Jika sudah ada, sinkronkan status void jika ada perubahan
            val isVoided = data["isVoided"] as? Boolean ?: false
            if (existing.isVoided != isVoided) {
                val updated = existing.copy(
                    isVoided = isVoided,
                    voidedBy = data["voidedBy"] as? String,
                    voidedAt = (data["voidedAt"] as? Number)?.toLong(),
                    voidReason = data["voidReason"] as? String
                )
                appDao.insertTransaction(updated)
            }
            return
        }

        val customerName = data["customerName"] as? String ?: "Umum"
        val localCustomer = appDao.getCustomerByName(customerName)

        val paymentStatusStr = data["paymentStatus"] as? String ?: "LUNAS"
        val status = try {
            PaymentStatus.valueOf(paymentStatusStr)
        } catch (_: Exception) {
            PaymentStatus.LUNAS
        }

        val tx = Transaction(
            id = 0,
            invoiceNumber = invoiceNumber,
            repairRecordId = null, // Set null secara aman untuk mencegah foreign key error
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
        appDao.insertTransaction(tx)
    }

    // === TECHNICIANS LISTENER ===
    private fun registerTechniciansListener(db: FirebaseFirestore) {
        val listener = db.collection("technicians").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        val data = doc.data ?: continue
                        if (checkTombstone("technicians", doc.id, data)) {
                            val name = data["name"] as? String ?: continue
                            appDao.getTechnicianByName(name)?.let { appDao.deleteTechnician(it) }
                            continue
                        }
                        val name = data["name"] as? String ?: continue
                        val existing = appDao.getTechnicianByName(name)
                        val tech = Technician(
                            id = existing?.id ?: 0,
                            name = name,
                            phone = data["phone"] as? String ?: "",
                            isAvailable = data["isAvailable"] as? Boolean ?: true
                        )
                        appDao.insertTechnician(tech)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying technicians", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    // === PRE ORDERS LISTENER ===
    private fun registerPreOrdersListener(db: FirebaseFirestore) {
        val listener = db.collection("pre_orders").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        val data = doc.data ?: continue
                        if (checkTombstone("pre_orders", doc.id, data)) {
                            val createdAt = (data["createdAt"] as? Number)?.toLong()
                            if (createdAt != null) {
                                appDao.getPreOrderByCreatedAt(createdAt)?.let { appDao.deletePreOrder(it) }
                            }
                            continue
                        }
                        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: continue
                        val existing = appDao.getPreOrderByCreatedAt(createdAt)
                        val po = PreOrder(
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
                        appDao.insertPreOrder(po)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying preorders", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    // === REQUESTED ITEMS LISTENER ===
    private fun registerRequestedItemsListener(db: FirebaseFirestore) {
        val listener = db.collection("requested_items").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        val data = doc.data ?: continue
                        if (checkTombstone("requested_items", doc.id, data)) {
                            val createdAt = (data["createdAt"] as? Number)?.toLong()
                            if (createdAt != null) {
                                appDao.getRequestedItemByCreatedAt(createdAt)?.let { appDao.deleteRequestedItem(it) }
                            }
                            continue
                        }
                        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: continue
                        val existing = appDao.getRequestedItemByCreatedAt(createdAt)
                        val req = RequestedItem(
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
                        appDao.insertRequestedItem(req)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying requested items", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    // === NOTE REMINDERS LISTENER ===
    private fun registerNoteRemindersListener(db: FirebaseFirestore) {
        val listener = db.collection("note_reminders").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        val data = doc.data ?: continue
                        if (checkTombstone("note_reminders", doc.id, data)) {
                            val createdAt = (data["createdAt"] as? Number)?.toLong()
                            if (createdAt != null) {
                                appDao.getNoteReminderByCreatedAt(createdAt)?.let { appDao.deleteNoteReminder(it) }
                            }
                            continue
                        }
                        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: continue
                        val existing = appDao.getNoteReminderByCreatedAt(createdAt)
                        val note = NoteReminder(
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
                            updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: createdAt
                        )
                        appDao.insertNoteReminder(note)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying note reminders", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    // === SERVICE PRODUCTS LISTENER ===
    private fun registerServiceProductsListener(db: FirebaseFirestore) {
        val listener = db.collection("service_products").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val docs = snapshot?.documents ?: return@addSnapshotListener
            syncScope.launch {
                try {
                    isApplyingRemoteUpdate = true
                    for (doc in docs) {
                        if (doc.metadata.hasPendingWrites()) continue
                        val data = doc.data ?: continue
                        if (checkTombstone("service_products", doc.id, data)) {
                            val name = data["name"] as? String ?: continue
                            appDao.getServiceProductByName(name)?.let { appDao.deleteServiceProduct(it) }
                            continue
                        }
                        val name = data["name"] as? String ?: continue
                        val existing = appDao.getServiceProductByName(name)
                        val sp = ServiceProduct(
                            id = existing?.id ?: 0,
                            name = name,
                            basePrice = (data["basePrice"] as? Number)?.toDouble() ?: 0.0,
                            points = (data["points"] as? Number)?.toInt() ?: 0,
                            createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
                        )
                        appDao.insertServiceProduct(sp)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying service products", e)
                } finally {
                    isApplyingRemoteUpdate = false
                }
            }
        }
        activeListeners.add(listener)
    }

    private fun updateSyncTimestamp() {
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY_LAST_SYNC_AT, now).apply()
        _syncUiState.value = _syncUiState.value.copy(
            lastSyncAt = now,
            isConnected = true,
            lastError = null
        )
    }

    // =========================================================================
    // BIDIRECTIONAL FULL SYNC (PUSH LOCAL & PULL REMOTE)
    // =========================================================================
    suspend fun syncAllNow(isInitial: Boolean = false) = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext
        cleanupOldTombstones()
        _syncUiState.value = _syncUiState.value.copy(isSyncing = true, lastError = null)

        try {
            var syncedCount = 0

            // 1. PUSH LOCAL REPAIRS
            val localRepairs = appDao.getAllRepairsList()
            for (repair in localRepairs) {
                pushRepair(repair)
                syncedCount++
            }

            // 2. PUSH LOCAL SPARE PARTS
            val localParts = appDao.getAllSparePartsList()
            for (part in localParts) {
                pushSparePart(part)
                syncedCount++
            }

            // 3. PUSH LOCAL CUSTOMERS
            val localCustomers = appDao.getAllCustomersList()
            for (cust in localCustomers) {
                pushCustomer(cust)
                syncedCount++
            }

            // 4. PUSH LOCAL TRANSACTIONS
            val localTx = appDao.getAllTransactionsList()
            for (tx in localTx) {
                pushTransaction(tx)
                syncedCount++
            }

            // 5. PUSH LOCAL TECHNICIANS
            val localTechs = appDao.getAllTechniciansList()
            for (tech in localTechs) {
                pushTechnician(tech)
                syncedCount++
            }

            // 6. PULL REMOTE DOCUMENTS THAT MAY NOT EXIST LOCALLY
            isApplyingRemoteUpdate = true
            try {
                val repairsSnap = db.collection("repairs").get().await()
                for (doc in repairsSnap.documents) {
                    applyRemoteRepair(doc)
                }

                val partsSnap = db.collection("spare_parts").get().await()
                for (doc in partsSnap.documents) {
                    applyRemoteSparePart(doc)
                }

                val custSnap = db.collection("customers").get().await()
                for (doc in custSnap.documents) {
                    applyRemoteCustomer(doc)
                }

                val txSnap = db.collection("transactions").get().await()
                for (doc in txSnap.documents) {
                    applyRemoteTransaction(doc)
                }

                val techSnap = db.collection("technicians").get().await()
                for (doc in techSnap.documents) {
                    val data = doc.data ?: continue
                    val name = data["name"] as? String ?: continue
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
            } finally {
                isApplyingRemoteUpdate = false
            }

            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_SYNC_AT, now).apply()
            _syncUiState.value = _syncUiState.value.copy(
                isSyncing = false,
                isConnected = true,
                lastSyncAt = now,
                totalSyncedItems = syncedCount,
                lastMessage = "Sinkronisasi cloud berhasil ($syncedCount data diproses)",
                lastError = null
            )
        } catch (e: Exception) {
            Log.e(TAG, "Gagal menjalankan sinkronisasi cloud", e)
            _syncUiState.value = _syncUiState.value.copy(
                isSyncing = false,
                lastError = "Gagal sinkronisasi: ${e.localizedMessage ?: "Koneksi terputus"}"
            )
        }
    }

    // =========================================================================
    // PUSH METHODS (CALLED FROM VIEWMODEL ON MUTATIONS)
    // =========================================================================
    fun pushRepair(repair: RepairRecord) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val docId = repair.serviceId.ifBlank { "SRV-${repair.createdAt / 1000}" }
                val map = mapOf(
                    "serviceId" to docId,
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
                db.collection("repairs").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push repair ke Firestore", e)
            }
        }
    }

    fun pushSparePart(part: SparePart) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val cleanKey = part.sku.ifBlank { part.name.lowercase().trim().replace("\\s+".toRegex(), "_") }
                val docId = "part_$cleanKey"
                val map = mapOf(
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
                db.collection("spare_parts").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push spare part ke Firestore", e)
            }
        }
    }

    fun pushCustomer(customer: Customer) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val cleanKey = customer.phone.filter { it.isDigit() }.ifBlank {
                    customer.name.lowercase().trim().replace("\\s+".toRegex(), "_")
                }
                val docId = "cust_$cleanKey"
                val map = mapOf(
                    "name" to customer.name,
                    "phone" to customer.phone,
                    "email" to customer.email,
                    "address" to customer.address,
                    "loyaltyPoints" to customer.loyaltyPoints,
                    "createdAt" to customer.createdAt,
                    "sourceDeviceId" to deviceId,
                    "syncUpdatedAt" to System.currentTimeMillis()
                )
                db.collection("customers").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push customer ke Firestore", e)
            }
        }
    }

    fun pushTransaction(tx: Transaction) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val docId = tx.invoiceNumber
                val map = mapOf(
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
                db.collection("transactions").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push transaction ke Firestore", e)
            }
        }
    }

    fun pushTechnician(tech: Technician) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val cleanName = tech.name.lowercase().trim().replace("\\s+".toRegex(), "_")
                val docId = "tech_$cleanName"
                val map = mapOf(
                    "name" to tech.name,
                    "phone" to tech.phone,
                    "isAvailable" to tech.isAvailable,
                    "sourceDeviceId" to deviceId,
                    "syncUpdatedAt" to System.currentTimeMillis()
                )
                db.collection("technicians").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push technician ke Firestore", e)
            }
        }
    }

    fun pushPreOrder(order: PreOrder) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val docId = "po_${order.createdAt}"
                val map = mapOf(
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
                db.collection("pre_orders").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push preorder ke Firestore", e)
            }
        }
    }

    fun pushRequestedItem(item: RequestedItem) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val docId = "req_${item.createdAt}"
                val map = mapOf(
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
                db.collection("requested_items").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push requested item ke Firestore", e)
            }
        }
    }

    fun pushNoteReminder(note: NoteReminder) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val docId = "note_${note.createdAt}"
                val map = mapOf(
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
                db.collection("note_reminders").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push note reminder ke Firestore", e)
            }
        }
    }

    fun pushServiceProduct(sp: ServiceProduct) {
        if (isApplyingRemoteUpdate) return
        val db = firestore ?: return
        syncScope.launch {
            try {
                val cleanName = sp.name.lowercase().trim().replace("\\s+".toRegex(), "_")
                val docId = "sp_$cleanName"
                val map = mapOf(
                    "name" to sp.name,
                    "basePrice" to sp.basePrice,
                    "points" to sp.points,
                    "createdAt" to sp.createdAt,
                    "sourceDeviceId" to deviceId,
                    "syncUpdatedAt" to System.currentTimeMillis()
                )
                db.collection("service_products").document(docId).set(map, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push service product ke Firestore", e)
            }
        }
    }

    fun deleteFromCloud(collectionName: String, documentId: String) {
        val db = firestore ?: return
        // Catat sebagai pending tombstone untuk mencegah re-insert sebelum cloud ter-update
        addPendingTombstone(collectionName, documentId)
        syncScope.launch {
            try {
                // Soft-delete: tulis field deletedAt alih-alih hard delete.
                // Field lain tetap dipertahankan (merge) agar device lain bisa
                // mencocokkan & menghapus copy lokal mereka.
                val tombstone = mapOf(
                    "deletedAt" to System.currentTimeMillis(),
                    "deletedBy" to deviceId
                )
                db.collection(collectionName).document(documentId)
                    .set(tombstone, SetOptions.merge()).await()
                updateSyncTimestamp()
            } catch (e: Exception) {
                Log.e(TAG, "Gagal push tombstone untuk $documentId di $collectionName", e)
            }
        }
    }
}
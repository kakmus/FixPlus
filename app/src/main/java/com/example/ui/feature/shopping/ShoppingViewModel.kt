package com.example.ui.feature.shopping

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.data.sync.FirestoreSyncManager
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class ShoppingViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AppRepository = RoomAppRepository(AppDatabase.getDatabase(application).appDao())
) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("shop_settings", Context.MODE_PRIVATE)
    private val firestoreSyncManager by lazy {
        FirestoreSyncManager.getInstance(getApplication())
    }

    // === Shop Profile state from SharedPreferences ===
    val shopName = MutableStateFlow(prefs.getString("shop_name", "FixPlus POS & Service") ?: "FixPlus POS & Service")
    val shopAddress = MutableStateFlow(prefs.getString("shop_address", "Jl. Teknobi No. 99, Jakarta") ?: "Jl. Teknobi No. 99, Jakarta")
    val shopPhone = MutableStateFlow(prefs.getString("shop_phone", "081234567890") ?: "081234567890")
    val shopFooter = MutableStateFlow(prefs.getString("shop_footer", "Terima kasih atas kunjungan Anda!") ?: "Terima kasih atas kunjungan Anda!")

    val spareParts: StateFlow<List<SparePart>> = repository.allSpareParts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<Transaction>> = repository.allTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val repairs: StateFlow<List<RepairRecord>> = repository.allRepairs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preOrders: StateFlow<List<PreOrder>> = repository.allPreOrders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val requestedItems: StateFlow<List<RequestedItem>> = repository.allRequestedItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
            val existing = if (id != 0) {
                preOrders.value.firstOrNull { it.id == id }
                    ?: repository.allPreOrders.first().firstOrNull { it.id == id }
            } else null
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
            repository.insertPreOrder(order)
            firestoreSyncManager.pushPreOrder(order)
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
            val existing = if (id != 0) {
                requestedItems.value.firstOrNull { it.id == id }
                    ?: repository.allRequestedItems.first().firstOrNull { it.id == id }
            } else null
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
            repository.insertRequestedItem(item)
            firestoreSyncManager.pushRequestedItem(item)
        }
    }

    fun deleteRequestedItem(item: RequestedItem) {
        viewModelScope.launch {
            repository.deleteRequestedItem(item)
            firestoreSyncManager.deleteRequestedItemFromCloud(item)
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

    fun formatCurrency(amount: Double): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(amount).replace("Rp", "Rp ").replace(",00", "")
    }
}

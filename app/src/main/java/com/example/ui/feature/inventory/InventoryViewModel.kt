package com.example.ui.feature.inventory

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppRepository
import com.example.data.RoomAppRepository
import com.example.data.SparePart
import com.example.data.sync.FirestoreSyncManager
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

data class InventoryUiState(
    val spareParts: List<SparePart> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = false
)

class InventoryViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AppRepository = RoomAppRepository(AppDatabase.getDatabase(application).appDao())
) : AndroidViewModel(application) {

    private val firestoreSyncManager by lazy {
        FirestoreSyncManager.getInstance(getApplication())
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val spareParts: StateFlow<List<SparePart>> = repository.allSpareParts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<InventoryUiState> = combine(
        repository.allSpareParts,
        _searchQuery
    ) { partsList, query ->
        InventoryUiState(
            spareParts = partsList.filter {
                it.name.contains(query, ignoreCase = true) ||
                it.sku.contains(query, ignoreCase = true)
            },
            searchQuery = query,
            isLoading = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = InventoryUiState(isLoading = true)
    )

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun saveSparePart(id: Int, name: String, sku: String, stock: Int, minStock: Int, costPrice: Double, sellPrice: Double, location: String) {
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
                isShoppingSelected = existing?.isShoppingSelected ?: false,
                shoppingIgnoredUntil = existing?.shoppingIgnoredUntil ?: 0L
            )
            repository.insertSparePart(part)
            if (existing != null) {
                val oldDocId = firestoreSyncManager.partDocId(existing)
                val newDocId = firestoreSyncManager.partDocId(part)
                if (oldDocId != newDocId) {
                    firestoreSyncManager.deleteFromCloud("spare_parts", oldDocId)
                }
            }
            firestoreSyncManager.pushSparePart(part)
        }
    }

    fun deleteSparePart(part: SparePart) {
        viewModelScope.launch {
            repository.deleteSparePart(part)
            firestoreSyncManager.deleteSparePartFromCloud(part)
        }
    }

    fun formatCurrency(amount: Double): String {
        val format = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        return format.format(amount).replace("Rp", "Rp ").replace(",00", "")
    }
}

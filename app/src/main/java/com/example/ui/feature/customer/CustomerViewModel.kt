package com.example.ui.feature.customer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppRepository
import com.example.data.RoomAppRepository
import com.example.data.Customer
import com.example.data.sync.FirestoreSyncManager
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class CustomerUiState(
    val customers: List<Customer> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = false
)

class CustomerViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AppRepository = RoomAppRepository(AppDatabase.getDatabase(application).appDao())
) : AndroidViewModel(application) {

    private val firestoreSyncManager by lazy {
        FirestoreSyncManager.getInstance(getApplication())
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val customers: StateFlow<List<Customer>> = repository.allCustomers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<CustomerUiState> = combine(
        repository.allCustomers,
        _searchQuery
    ) { customersList, query ->
        CustomerUiState(
            customers = customersList.filter {
                it.name.contains(query, ignoreCase = true) ||
                it.phone.contains(query)
            },
            searchQuery = query,
            isLoading = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CustomerUiState(isLoading = true)
    )

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun saveCustomer(id: Int, name: String, phone: String, email: String, address: String, loyaltyPoints: Int) {
        viewModelScope.launch {
            val existing = if (id != 0) repository.getCustomerById(id) else null
            val customer = Customer(
                id = if (id == 0) 0 else id,
                name = name,
                phone = phone,
                email = email,
                address = address,
                loyaltyPoints = loyaltyPoints,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            repository.insertCustomer(customer)
            if (existing != null) {
                val oldDocId = firestoreSyncManager.custDocId(existing)
                val newDocId = firestoreSyncManager.custDocId(customer)
                if (oldDocId != newDocId) {
                    firestoreSyncManager.deleteFromCloud("customers", oldDocId)
                }
            }
            firestoreSyncManager.pushCustomer(customer)
        }
    }

    fun deleteCustomer(customer: Customer) {
        viewModelScope.launch {
            repository.deleteCustomer(customer)
            firestoreSyncManager.deleteCustomerFromCloud(customer)
        }
    }
}

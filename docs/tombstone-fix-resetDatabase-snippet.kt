// ============================================================================
// TOMBSTONE FIX: resetDatabase() method replacement for AppViewModel.kt
// ============================================================================
// INSTRUKSI: Ganti method resetDatabase() yang ada di file:
//   app/src/main/java/com/example/ui/AppViewModel.kt
// dengan method di bawah ini.
//
// Perubahan: Setiap record yang di-reset sekarang juga memanggil
// firestoreSyncManager.deleteFromCloud() untuk propagasi tombstone ke cloud,
// mencegah data yang di-reset muncul kembali dari cloud saat sync.
// ============================================================================

    suspend fun resetDatabase(
        resetRepairs: Boolean,
        resetCustomers: Boolean,
        resetParts: Boolean,
        resetTransactions: Boolean,
        resetTechnicians: Boolean,
        resetUsers: Boolean
    ) {
        if (resetRepairs) {
            repository.allRepairs.first().forEach { repair ->
                repository.deleteRepairRecord(repair)
                val docId = repair.serviceId.ifBlank { "SRV-${repair.createdAt / 1000}" }
                firestoreSyncManager.deleteFromCloud("repairs", docId)
            }
        }
        if (resetCustomers) {
            repository.allCustomers.first().forEach { customer ->
                repository.deleteCustomer(customer)
                val cleanKey = customer.phone.filter { it.isDigit() }.ifBlank {
                    customer.name.lowercase().trim().replace("\\s+".toRegex(), "_")
                }
                firestoreSyncManager.deleteFromCloud("customers", "cust_$cleanKey")
            }
        }
        if (resetParts) {
            repository.allSpareParts.first().forEach { part ->
                repository.deleteSparePart(part)
                val cleanKey = part.sku.ifBlank { part.name.lowercase().trim().replace("\\s+".toRegex(), "_") }
                firestoreSyncManager.deleteFromCloud("spare_parts", "part_$cleanKey")
            }
        }
        if (resetTransactions) {
            repository.allTransactions.first().forEach { tx ->
                repository.deleteTransaction(tx)
                firestoreSyncManager.deleteFromCloud("transactions", tx.invoiceNumber)
            }
        }
        if (resetTechnicians) {
            repository.allTechnicians.first().forEach { tech ->
                repository.deleteTechnician(tech)
                val cleanName = tech.name.lowercase().trim().replace("\\s+".toRegex(), "_")
                firestoreSyncManager.deleteFromCloud("technicians", "tech_$cleanName")
            }
        }
        if (resetUsers) {
            val currentU = currentUser.value
            repository.allUsers.first().forEach { u ->
                if (currentU == null || u.id != currentU.id) {
                    repository.deleteUser(u)
                }
            }
        }
    }
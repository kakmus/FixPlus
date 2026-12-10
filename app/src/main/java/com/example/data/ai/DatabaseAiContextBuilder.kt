package com.example.data.ai

import com.example.data.AppRepository
import com.example.data.Customer
import com.example.data.NoteReminder
import com.example.data.PaymentStatus
import com.example.data.PreOrder
import com.example.data.RepairRecord
import com.example.data.RequestedItem
import com.example.data.ServiceProduct
import com.example.data.SparePart
import com.example.data.Technician
import com.example.data.Transaction
import com.example.domain.model.RepairStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DatabaseSnapshotSummary(
    val customersCount: Int,
    val sparePartsCount: Int,
    val activeRepairsCount: Int,
    val transactionsCount: Int,
    val notesCount: Int = 0,
    val activeRemindersCount: Int = 0,
    val dueRemindersCount: Int = 0
)

class DatabaseAiContextBuilder(
    private val repository: AppRepository
) {
    companion object {
        private const val MAX_CONTEXT_CHARS = 13_500
        private val STOP_WORDS = setOf(
            "yang", "dan", "atau", "dari", "ke", "di", "untuk", "pada", "dengan",
            "apa", "siapa", "berapa", "mana", "kapan", "bagaimana", "tolong",
            "cek", "lihat", "tampilkan", "cari", "buat", "buatkan", "ada", "tidak",
            "bisa", "mau", "saya", "aku", "toko", "data", "database", "ini", "itu",
            "semua", "daftar", "list", "info", "status", "harga", "stok"
        )
    }

    private val idLocale = Locale("id", "ID")
    private val currencyFormat: NumberFormat
        get() = NumberFormat.getNumberInstance(idLocale).apply { maximumFractionDigits = 0 }

    suspend fun getQuickSummary(): DatabaseSnapshotSummary = withContext(Dispatchers.IO) {
        coroutineScope {
            val customersDeferred = async { repository.allCustomers.first().size }
            val partsDeferred = async { repository.allSpareParts.first().size }
            val activeRepairsDeferred = async {
                repository.allRepairs.first().count {
                    it.status != RepairStatus.DIAMBIL &&
                        it.status != RepairStatus.DIBATALKAN &&
                        it.status != RepairStatus.TIDAK_BISA
                }
            }
            val txDeferred = async { repository.allTransactions.first().count { !it.isVoided } }
            val notesDeferred = async { repository.allNoteReminders.first() }

            val allNotes = notesDeferred.await()
            val now = System.currentTimeMillis()
            val activeReminders = allNotes.count { it.isReminder && !it.isCompleted }
            val dueReminders = allNotes.count {
                it.isReminder && !it.isCompleted && (it.reminderAt ?: Long.MAX_VALUE) <= now
            }

            DatabaseSnapshotSummary(
                customersCount = customersDeferred.await(),
                sparePartsCount = partsDeferred.await(),
                activeRepairsCount = activeRepairsDeferred.await(),
                transactionsCount = txDeferred.await(),
                notesCount = allNotes.size,
                activeRemindersCount = activeReminders,
                dueRemindersCount = dueReminders
            )
        }
    }

    suspend fun buildContextSnapshot(userQuery: String): String = withContext(Dispatchers.IO) {
        coroutineScope {
            val customersDeferred = async { repository.allCustomers.first() }
            val techDeferred = async { repository.allTechnicians.first() }
            val partsDeferred = async { repository.allSpareParts.first() }
            val repairsDeferred = async { repository.allRepairs.first() }
            val txDeferred = async { repository.allTransactions.first() }
            val servicesDeferred = async { repository.allServiceProducts.first() }
            val poDeferred = async { repository.allPreOrders.first() }
            val reqDeferred = async { repository.allRequestedItems.first() }
            val notesDeferred = async { repository.allNoteReminders.first() }

            val customers = customersDeferred.await()
            val technicians = techDeferred.await()
            val spareParts = partsDeferred.await()
            val repairs = repairsDeferred.await()
            val transactions = txDeferred.await()
            val services = servicesDeferred.await()
            val preOrders = poDeferred.await()
            val requestedItems = reqDeferred.await()
            val noteReminders = notesDeferred.await()

            formatSnapshot(
                userQuery = userQuery,
                customers = customers,
                technicians = technicians,
                spareParts = spareParts,
                repairs = repairs,
                transactions = transactions,
                services = services,
                preOrders = preOrders,
                requestedItems = requestedItems,
                noteReminders = noteReminders
            )
        }
    }

    private fun formatSnapshot(
        userQuery: String,
        customers: List<Customer>,
        technicians: List<Technician>,
        spareParts: List<SparePart>,
        repairs: List<RepairRecord>,
        transactions: List<Transaction>,
        services: List<ServiceProduct>,
        preOrders: List<PreOrder>,
        requestedItems: List<RequestedItem>,
        noteReminders: List<NoteReminder>
    ): String {
        val dateTimeFmt = SimpleDateFormat("dd/MM/yy HH:mm", idLocale)
        val now = System.currentTimeMillis()

        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val startOfMonth = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val sevenDaysAgo = now - 7L * 24 * 60 * 60 * 1000

        val keywords = extractKeywords(userQuery)

        val validTx = transactions.filter { !it.isVoided }
        val voidedTxCount = transactions.size - validTx.size
        val todayTx = validTx.filter { it.timestamp >= startOfDay }
        val weekTx = validTx.filter { it.timestamp >= sevenDaysAgo }
        val monthTx = validTx.filter { it.timestamp >= startOfMonth }

        val totalRevenue = validTx.sumOf { it.grandTotal }
        val todayRevenue = todayTx.sumOf { it.grandTotal }
        val weekRevenue = weekTx.sumOf { it.grandTotal }
        val monthRevenue = monthTx.sumOf { it.grandTotal }
        val unpaidTx = validTx.filter { it.paymentStatus != PaymentStatus.LUNAS }
        val totalReceivables = unpaidTx.sumOf { (it.grandTotal - it.paidAmount).coerceAtLeast(0.0) }

        val finalStatuses = setOf(RepairStatus.DIAMBIL, RepairStatus.DIBATALKAN, RepairStatus.TIDAK_BISA)
        val activeRepairs = repairs.filter { it.status !in finalStatuses }
        val statusBreakdown = RepairStatus.entries.mapNotNull { status ->
            val count = repairs.count { it.status == status }
            if (count > 0) "${status.label}=$count" else null
        }.joinToString(", ")

        val lowStockParts = spareParts.filter { it.stock <= it.minStock }
        val totalPartUnits = spareParts.sumOf { it.stock.coerceAtLeast(0) }
        val totalStockCostAsset = spareParts.sumOf { it.stock.coerceAtLeast(0) * it.costPrice }
        val totalStockSellValue = spareParts.sumOf { it.stock.coerceAtLeast(0) * it.sellPrice }

        val sb = StringBuilder()
        sb.appendLine("=== SNAPSHOT DATABASE REAL-TIME FIXPLUS (${dateTimeFmt.format(Date(now))}) ===")
        sb.appendLine("[RINGKASAN KEUANGAN & KASIR]")
        sb.appendLine("- Transaksi Valid: ${validTx.size} (Dibatalkan/Void: $voidedTxCount)")
        sb.appendLine("- Omset Hari Ini (${todayTx.size} trx): Rp ${fmt(todayRevenue)}")
        sb.appendLine("- Omset 7 Hari Terakhir (${weekTx.size} trx): Rp ${fmt(weekRevenue)}")
        sb.appendLine("- Omset Bulan Ini (${monthTx.size} trx): Rp ${fmt(monthRevenue)}")
        sb.appendLine("- Total Omset Keseluruhan: Rp ${fmt(totalRevenue)}")
        sb.appendLine("- Piutang/Belum Lunas (${unpaidTx.size} invoice): Sisa Rp ${fmt(totalReceivables)}")

        val methodBreakdown = validTx.groupBy { it.paymentMethod }
            .entries.joinToString(", ") { "${it.key}:${it.value.size}(Rp ${fmt(it.value.sumOf { t -> t.grandTotal })})" }
        if (methodBreakdown.isNotBlank()) {
            sb.appendLine("- Metode Bayar: $methodBreakdown")
        }

        sb.appendLine()
        sb.appendLine("[RINGKASAN SERVIS & TEKNISI]")
        sb.appendLine("- Total Tiket Servis: ${repairs.size} (Aktif/Belum Diambil: ${activeRepairs.size})")
        if (statusBreakdown.isNotBlank()) {
            sb.appendLine("- Rincian Status: $statusBreakdown")
        }
        if (technicians.isNotEmpty()) {
            val techLines = technicians.joinToString("; ") { tech ->
                val activeCount = activeRepairs.count { it.technicianId == tech.id || it.technicianName.equals(tech.name, ignoreCase = true) }
                val doneCount = repairs.count {
                    (it.technicianId == tech.id || it.technicianName.equals(tech.name, ignoreCase = true)) &&
                        (it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL)
                }
                "${tech.name}(aktif:$activeCount, selesai:$doneCount, status:${if (tech.isAvailable) "Tersedia" else "Sibuk"})"
            }
            sb.appendLine("- Teknisi (${technicians.size}): $techLines")
        }

        sb.appendLine()
        sb.appendLine("[RINGKASAN INVENTARIS SPAREPART]")
        sb.appendLine("- Jenis Sparepart: ${spareParts.size} SKU | Total Fisik: $totalPartUnits pcs")
        sb.appendLine("- Total Aset Modal Stok: Rp ${fmt(totalStockCostAsset)} | Estimasi Nilai Jual: Rp ${fmt(totalStockSellValue)}")
        sb.appendLine("- Stok Kritis/Habis (stock <= minStock): ${lowStockParts.size} item")
        if (lowStockParts.isNotEmpty()) {
            lowStockParts.take(25).forEach { p ->
                val need = (p.minStock - p.stock).coerceAtLeast(1)
                sb.appendLine("  * KRITIS: ${p.name} [SKU:${p.sku.ifBlank { "-" }}] sisa=${p.stock}, min=${p.minStock}, saran_beli=$need, modal=Rp ${fmt(p.costPrice)}, rak=${p.location.ifBlank { "-" }}")
            }
        }

        // Prioritized repair tickets (keyword matches + active + latest)
        val matchedRepairs = if (keywords.isNotEmpty()) {
            repairs.filter { r ->
                matchesAny(
                    keywords,
                    r.customerName, r.customerPhone, r.deviceModel, r.serialOrImei,
                    r.damageDescription, r.serviceId, r.technicianName.orEmpty(), r.status.label, r.notes
                )
            }
        } else emptyList()

        val selectedRepairs = (matchedRepairs + activeRepairs + repairs.take(15))
            .distinctBy { it.id }
            .take(30)
        if (selectedRepairs.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[DATA TIKET SERVIS (${selectedRepairs.size} dari ${repairs.size})]")
            selectedRepairs.forEach { r ->
                val dp = r.downPayment ?: 0.0
                val est = r.estimatedCost ?: r.totalPrice
                val rem = (r.totalPrice - dp).coerceAtLeast(0.0)
                sb.appendLine(
                    "- ${r.serviceId} | ${r.deviceModel} | Pelanggan:${r.customerName}(${r.customerPhone.ifBlank { "-" }}) | " +
                        "Status:${r.status.label} | Kerusakan:${r.damageDescription.take(60)} | " +
                        "Teknisi:${r.technicianName ?: "-"} | Biaya:Rp ${fmt(r.totalPrice)}(est:${fmt(est)}, DP:${fmt(dp)}, sisa:${fmt(rem)}) | " +
                        "Masuk:${dateTimeFmt.format(Date(r.createdAt))}" +
                        if (r.notes.isNotBlank()) " | Catatan:${r.notes.take(50)}" else ""
                )
            }
        }

        // Spare parts detail (all if <= 50, else matched + rest)
        val matchedParts = if (keywords.isNotEmpty()) {
            spareParts.filter { p -> matchesAny(keywords, p.name, p.sku, p.location) }
        } else emptyList()
        val selectedParts = (matchedParts + lowStockParts + spareParts)
            .distinctBy { it.id }
            .take(50)
        if (selectedParts.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[DATA SPAREPART (${selectedParts.size} dari ${spareParts.size})]")
            selectedParts.forEach { p ->
                sb.appendLine(
                    "- ${p.name} | SKU:${p.sku.ifBlank { "-" }} | Stok:${p.stock}(min:${p.minStock}) | " +
                        "Modal:Rp ${fmt(p.costPrice)} | Jual:Rp ${fmt(p.sellPrice)} | Rak:${p.location.ifBlank { "-" }}"
                )
            }
        }

        // Transactions detail (unpaid + matched + latest)
        val matchedTx = if (keywords.isNotEmpty()) {
            transactions.filter { t ->
                matchesAny(keywords, t.invoiceNumber, t.customerName, t.paymentMethod, t.itemsJson, t.paymentStatus.name)
            }
        } else emptyList()
        val selectedTx = (matchedTx + unpaidTx + transactions.take(20))
            .distinctBy { it.id }
            .take(25)
        if (selectedTx.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[DATA TRANSAKSI KASIR (${selectedTx.size} dari ${transactions.size})]")
            selectedTx.forEach { t ->
                val itemsSummary = summarizeJsonItems(t.itemsJson)
                val voidTag = if (t.isVoided) " [VOID:${t.voidReason ?: "-"}]" else ""
                sb.appendLine(
                    "- ${t.invoiceNumber}$voidTag | ${dateTimeFmt.format(Date(t.timestamp))} | ${t.customerName} | " +
                        "Total:Rp ${fmt(t.grandTotal)} | Dibayar:Rp ${fmt(t.paidAmount)} | ${t.paymentMethod} (${t.paymentStatus.name}) | Item:$itemsSummary"
                )
            }
        }

        // Customers
        val matchedCustomers = if (keywords.isNotEmpty()) {
            customers.filter { c -> matchesAny(keywords, c.name, c.phone, c.email, c.address) }
        } else emptyList()
        val selectedCustomers = (matchedCustomers + customers.sortedByDescending { it.loyaltyPoints })
            .distinctBy { it.id }
            .take(30)
        if (selectedCustomers.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[DATA PELANGGAN (${selectedCustomers.size} dari ${customers.size})]")
            selectedCustomers.forEach { c ->
                sb.appendLine("- ${c.name} | WA:${c.phone} | Poin:${c.loyaltyPoints} | Alamat:${c.address.ifBlank { "-" }}")
            }
        }

        // PreOrders & Requested Items
        if (preOrders.isNotEmpty()) {
            val activePo = preOrders.filter { it.status != "Diambil" && it.status != "Batal" }
            val shownPo = (activePo + preOrders).distinctBy { it.id }.take(20)
            sb.appendLine()
            sb.appendLine("[DATA PRE-ORDER (${preOrders.size})]")
            shownPo.forEach { po ->
                sb.appendLine("- ${po.itemName} (qty:${po.qty}) | ${po.customerName}(${po.customerPhone}) | DP:Rp ${fmt(po.dp)} | Status:${po.status}")
            }
        }

        if (requestedItems.isNotEmpty()) {
            val shownReq = requestedItems.take(20)
            sb.appendLine()
            sb.appendLine("[DATA AJUAN BARANG (${requestedItems.size})]")
            shownReq.forEach { req ->
                sb.appendLine("- ${req.itemName} [${req.brandOrSpec.ifBlank { "-" }}] (qty:${req.qty}) | Peminta:${req.customerName.ifBlank { "-" }} | Status:${req.status}")
            }
        }

        if (services.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[KATALOG LAYANAN/JASA (${services.size})]")
            services.take(25).forEach { s ->
                sb.appendLine("- ${s.name}: Rp ${fmt(s.basePrice)} (${s.points} poin)")
            }
        }

        val activeReminders = noteReminders.filter { it.isReminder && !it.isCompleted }
        val dueReminders = activeReminders.filter { (it.reminderAt ?: Long.MAX_VALUE) <= now }
        val openNotes = noteReminders.filter { !it.isCompleted }
        val matchedNotes = if (keywords.isNotEmpty()) {
            noteReminders.filter { n ->
                matchesAny(keywords, n.title, n.content, n.category, n.priority, n.linkedEntityRef)
            }
        } else emptyList()
        val selectedNotes = (dueReminders + matchedNotes + openNotes + noteReminders)
            .distinctBy { it.id }
            .take(30)

        sb.appendLine()
        sb.appendLine("[CATATAN & PENGINGAT (Total:${noteReminders.size}, Pengingat Aktif:${activeReminders.size}, Jatuh Tempo:${dueReminders.size})]")
        if (selectedNotes.isEmpty()) {
            sb.appendLine("- Belum ada catatan atau pengingat tersimpan.")
        } else {
            selectedNotes.forEach { n ->
                val statusTag = when {
                    n.isCompleted -> "SELESAI"
                    n.isReminder && n.reminderAt != null && n.reminderAt <= now -> "JATUH TEMPO"
                    n.isReminder -> "PENGINGAT AKTIF"
                    else -> "CATATAN"
                }
                val dueStr = n.reminderAt?.let { " | Jadwal:${dateTimeFmt.format(Date(it))}" } ?: ""
                val pinStr = if (n.isPinned) " [PIN]" else ""
                val refStr = if (n.linkedEntityRef.isNotBlank()) " | Ref:${n.linkedEntityRef}" else ""
                val contentStr = if (n.content.isNotBlank()) " | Isi:${n.content.take(90)}" else ""
                sb.appendLine(
                    "- [ID:${n.id}]$pinStr $statusTag | ${n.title} | Kategori:${n.category} | Prioritas:${n.priority}$dueStr$refStr$contentStr"
                )
            }
        }

        val fullText = sb.toString()
        return if (fullText.length > MAX_CONTEXT_CHARS) {
            fullText.take(MAX_CONTEXT_CHARS) + "\n...(data dipotong agar sesuai batas konteks)..."
        } else {
            fullText
        }
    }

    private fun extractKeywords(query: String): List<String> {
        return query.lowercase(idLocale)
            .split(Regex("[^a-z0-9]+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
    }

    private fun matchesAny(keywords: List<String>, vararg fields: String): Boolean {
        val combined = fields.joinToString(" ").lowercase(idLocale)
        return keywords.any { kw -> combined.contains(kw) }
    }

    private fun summarizeJsonItems(itemsJson: String): String {
        return try {
            val arr = JSONArray(itemsJson)
            if (arr.length() == 0) return "-"
            val list = mutableListOf<String>()
            for (i in 0 until minOf(arr.length(), 4)) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "Item")
                val qty = obj.optInt("qty", 1)
                list.add("${name}x$qty")
            }
            if (arr.length() > 4) "${list.joinToString(", ")} (+${arr.length() - 4} lainnya)"
            else list.joinToString(", ")
        } catch (_: Exception) {
            "-"
        }
    }

    private fun fmt(value: Double): String = currencyFormat.format(value)
}

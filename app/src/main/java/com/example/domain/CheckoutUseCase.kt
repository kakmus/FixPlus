package com.example.domain

import com.example.data.*
import com.example.domain.model.RepairStatus
import org.json.JSONArray
import org.json.JSONObject

class CheckoutUseCase(private val appDao: AppDao) {

    private fun parseUsedParts(usedPartsJson: String): List<JSONObject> {
        if (usedPartsJson.isBlank() || usedPartsJson == "[]") return emptyList()
        return try {
            val array = JSONArray(usedPartsJson)
            val list = mutableListOf<JSONObject>()
            for (i in 0 until array.length()) {
                list.add(array.getJSONObject(i))
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun execute(
        repairRecordId: Int?,
        customerId: Int?,
        customerName: String,
        discount: Double,
        paymentMethod: String,
        paidAmount: Double,
        changeAmount: Double,
        itemsJson: String,
        usedPartsJson: String? = null,
        usedPartsPrice: Double? = null,
        adjustedServiceFee: Double? = null,
        adjustedTotalPrice: Double? = null,
        adjustedFinalPrice: Double? = null,
        warrantyDays: Int = 0,
        customTimestamp: Long? = null,
        paymentStatus: PaymentStatus,
        cartItems: List<Pair<Int, Int>>,
        createdBy: String = "Admin",
        actorName: String = ""
    ): Transaction {
        // 1. Ambil data repair (jika ada) & item retail dari cart — SELALU dari DB terkini, bukan snapshot lama.
        val repair = repairRecordId?.takeIf { it > 0 }?.let { appDao.getRepairById(it) }
        val isHandover = repair != null && (
            repair.status == RepairStatus.DIBATALKAN ||
                repair.status == RepairStatus.TIDAK_BISA
            )
        val safeRepairId = repair?.id
        val validCustomerId = customerId?.takeIf { it > 0 }?.takeIf { appDao.getCustomerById(it) != null }
        val safeCustomerName = customerName.trim().ifBlank { "Umum" }
        
        var repairPartsTotalFromDb = 0.0
        val repairPartsToDeduct = mutableListOf<Pair<Int, Int>>()
        if (repair != null && !isHandover) {
            val parsedParts = parseUsedParts(repair.usedPartsJson)
            parsedParts.forEach { partObj ->
                val partId = partObj.optInt("partId", 0)
                val qty = partObj.optInt("qty", 0)
                val sellPrice = partObj.optDouble("sellPrice", 0.0)
                val isExternal = partObj.optBoolean("isExternal", false)
                if (partId > 0 && qty > 0 && !isExternal) {
                    repairPartsToDeduct.add(partId to qty)
                }
                repairPartsTotalFromDb += sellPrice * qty
            }
        }

        var retailTotalFromDb = 0.0
        val retailPartsToDeduct = mutableListOf<Pair<Int, Int>>()
        cartItems.forEach { (partId, qty) ->
            val dbPart = appDao.getSparePartById(partId) ?: throw IllegalArgumentException("Sparepart retail tidak ditemukan!")
            retailPartsToDeduct.add(partId to qty)
            retailTotalFromDb += dbPart.sellPrice * qty
        }

        // 2. Hitung subtotal = biaya jasa + part servis + part eksternal + item retail + biaya lain.
        // We find other fees/external parts total from itemsJson.
        var otherItemsTotal = 0.0
        try {
            val itemsArr = JSONArray(itemsJson)
            for (i in 0 until itemsArr.length()) {
                val item = itemsArr.getJSONObject(i)
                val name = item.optString("name", "")
                val itemType = item.optString("itemType", "")
                if (isHandover) {
                    if (itemType == "other" || (itemType.isEmpty() && name == "Biaya Lainnya")) {
                        otherItemsTotal += item.optDouble("price", 0.0) * item.optInt("qty", 1)
                    }
                } else if (itemType.isNotEmpty()) {
                    if ((itemType == "other" || itemType == "external_sparepart") && !item.optBoolean("fromRepair", false)) {
                        otherItemsTotal += item.optDouble("price", 0.0) * item.optInt("qty", 1)
                    }
                } else {
                    // Fallback to older string-based categorization for backward compatibility
                    if (!name.startsWith("Sparepart:") && !name.startsWith("Sparepart Toko Lain:") && !name.startsWith("Jasa Servis") && name != "Biaya Lainnya") {
                        otherItemsTotal += item.optDouble("price", 0.0) * item.optInt("qty", 1)
                    } else if (name == "Biaya Lainnya") {
                        otherItemsTotal += item.optDouble("price", 0.0)
                    }
                }
            }
        } catch (e: Exception) {}

        val serviceFee = if (isHandover) 0.0 else (adjustedServiceFee ?: repair?.serviceFee ?: 0.0)
        val calculatedSubtotal = serviceFee + repairPartsTotalFromDb + retailTotalFromDb + otherItemsTotal

        // 3. grandTotal = subtotal - diskon - downPayment_yang_sudah_dibayar
        val downPayment = if (isHandover) 0.0 else (repair?.downPayment ?: 0.0)
        val calculatedGrandTotal = (calculatedSubtotal - discount - downPayment).coerceAtLeast(0.0)

        // 4. Validasi: jika amountPaid < grandTotal → TOLAK proses, tampilkan "Kurang bayar Rp X",
        // kecuali kasir eksplisit memilih mode "Piutang/Bon" (dicatat sebagai utang, bukan lunas).
        if (paymentStatus != PaymentStatus.BON_PIUTANG && paidAmount + 0.01 < calculatedGrandTotal) {
            val shortage = (calculatedGrandTotal - paidAmount).coerceAtLeast(1.0)
            throw IllegalArgumentException("Kurang bayar Rp ${shortage.toInt()}")
        }

        val calculatedChangeAmount = if (paidAmount >= calculatedGrandTotal) {
            paidAmount - calculatedGrandTotal
        } else {
            0.0
        }

        val useTimestamp = customTimestamp ?: System.currentTimeMillis()
        val invoiceNumber = "INV-${useTimestamp / 1000}"

        val finalTransaction = Transaction(
            invoiceNumber = invoiceNumber,
            repairRecordId = safeRepairId,
            customerId = validCustomerId,
            customerName = safeCustomerName,
            subtotal = calculatedSubtotal,
            discount = discount,
            grandTotal = calculatedGrandTotal,
            paymentMethod = paymentMethod,
            paidAmount = paidAmount,
            changeAmount = calculatedChangeAmount,
            itemsJson = itemsJson,
            timestamp = useTimestamp,
            paymentStatus = paymentStatus,
            createdBy = createdBy
        )

        // 5. Jalankan dalam SATU @Transaction Room:
        // (This performs checking stock, atomical reduction, insert transaction, update repair status, award loyalty points)
        appDao.executeCheckoutTransaction(
            repairRecordId = safeRepairId,
            customerId = validCustomerId,
            adjustedServiceFee = if (isHandover) null else serviceFee,
            usedPartsJson = if (isHandover) null else usedPartsJson,
            usedPartsPrice = if (isHandover) null else usedPartsPrice,
            adjustedTotalPrice = if (isHandover) null else adjustedTotalPrice,
            adjustedFinalPrice = if (isHandover) null else adjustedFinalPrice,
            warrantyDays = if (isHandover) 0 else warrantyDays,
            transaction = finalTransaction,
            repairPartsToDeduct = repairPartsToDeduct,
            retailPartsToDeduct = retailPartsToDeduct,
            grandTotal = calculatedGrandTotal,
            actorName = actorName.ifBlank { createdBy }
        )

        return finalTransaction
    }
}

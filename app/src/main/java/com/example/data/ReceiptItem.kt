package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class ReceiptItem(val name: String, val qty: Int, val price: Double, val costPrice: Double = 0.0, val itemType: String = "")

fun parseReceiptItems(jsonStr: String): List<ReceiptItem> {
    val list = mutableListOf<ReceiptItem>()
    try {
        val arr = JSONArray(jsonStr)
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val sellPrice = item.getDouble("price")
            val rawName = item.getString("name")
            val name = if (rawName.startsWith("Sparepart Toko Lain:")) {
                "Sparepart: ${rawName.removePrefix("Sparepart Toko Lain:").removeSuffix(" (Toko Lain)").trim()}"
            } else {
                rawName.removeSuffix(" (Toko Lain)").trim()
            }
            val itemType = item.optString("itemType", "")
            val fallbackCost = 0.0
            list.add(
                ReceiptItem(
                    name = name,
                    qty = item.getInt("qty"),
                    price = sellPrice,
                    costPrice = item.optDouble("costPrice", fallbackCost),
                    itemType = itemType
                )
            )
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return list
}

data class TransactionAccountingBreakdown(
    val serviceRevenue: Double,
    val partsRevenue: Double,
    val otherRevenue: Double,
    val cogs: Double
)

fun isServiceReceiptItem(item: ReceiptItem): Boolean {
    return if (item.itemType.isNotEmpty()) {
        item.itemType == "service"
    } else {
        item.name.contains("Jasa Servis")
    }
}

fun isPartsReceiptItem(item: ReceiptItem): Boolean {
    return if (item.itemType.isNotEmpty()) {
        item.itemType == "sparepart" || item.itemType == "external_sparepart" || item.itemType == "retail"
    } else {
        item.name.contains("Sparepart")
    }
}

fun isOtherReceiptItem(item: ReceiptItem): Boolean {
    return if (item.itemType.isNotEmpty()) {
        item.itemType == "other"
    } else {
        item.name.contains("Biaya Lainnya")
    }
}

fun calculateReceiptBreakdown(items: List<ReceiptItem>): TransactionAccountingBreakdown {
    var serviceRev = 0.0
    var partsRev = 0.0
    var otherRev = 0.0
    var cogs = 0.0
    for (item in items) {
        val lineTotal = item.price * item.qty
        when {
            isServiceReceiptItem(item) -> serviceRev += lineTotal
            isPartsReceiptItem(item) -> {
                partsRev += lineTotal
                cogs += item.costPrice * item.qty
            }
            isOtherReceiptItem(item) -> otherRev += lineTotal
        }
    }
    return TransactionAccountingBreakdown(
        serviceRevenue = serviceRev,
        partsRevenue = partsRev,
        otherRevenue = otherRev,
        cogs = cogs
    )
}

fun parseUsedParts(jsonStr: String?): List<JSONObject> {
    val list = mutableListOf<JSONObject>()
    if (jsonStr.isNullOrEmpty()) return list
    try {
        val arr = JSONArray(jsonStr)
        for (i in 0 until arr.length()) {
            list.add(arr.getJSONObject(i))
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return list
}

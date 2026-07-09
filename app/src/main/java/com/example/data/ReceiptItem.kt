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
            val name = item.getString("name")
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

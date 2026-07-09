package com.example.domain

import com.example.data.AppDao

class StockAdjustmentUseCase(private val appDao: AppDao) {
    suspend fun adjustStock(partId: Int, qty: Int, isReduction: Boolean) {
        if (isReduction) {
            val rowsAffected = appDao.reduceStock(partId, qty)
            if (rowsAffected == 0) {
                val dbPart = appDao.getSparePartById(partId)
                val partName = dbPart?.name ?: "Sparepart ID $partId"
                val available = dbPart?.stock ?: 0
                throw IllegalArgumentException("Stok tidak cukup untuk $partName! Tersedia: $available, diminta: $qty")
            }
        } else {
            appDao.addStock(partId, qty)
        }
    }
}

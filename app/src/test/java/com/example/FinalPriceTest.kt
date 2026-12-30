package com.example

import com.example.data.CsvHelper
import com.example.data.RepairRecord
import com.example.domain.RepairListHelper
import com.example.domain.model.RepairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FinalPriceTest {

    @Test
    fun resolveFinalPrice_explicitValueOverridesPrevious() {
        val result = RepairListHelper.resolveFinalPrice(
            previousFinalPrice = 150000.0,
            explicitFinalPrice = 200000.0,
            totalPrice = 200000.0
        )
        assertEquals(200000.0, result)
    }

    @Test
    fun resolveFinalPrice_blankKeepsPreviousWhenTotalUnchanged() {
        val result = RepairListHelper.resolveFinalPrice(
            previousFinalPrice = 150000.0,
            explicitFinalPrice = null,
            totalPrice = 150000.0
        )
        assertEquals(150000.0, result)
    }

    @Test
    fun resolveFinalPrice_blankClearsPreviousWhenTotalChanged() {
        val result = RepairListHelper.resolveFinalPrice(
            previousFinalPrice = 150000.0,
            explicitFinalPrice = null,
            totalPrice = 175000.0
        )
        assertNull(result)
    }

    @Test
    fun resolveFinalPrice_blankWithNoPreviousReturnsNull() {
        val result = RepairListHelper.resolveFinalPrice(
            previousFinalPrice = null,
            explicitFinalPrice = null,
            totalPrice = 150000.0
        )
        assertNull(result)
    }

    @Test
    fun csvExportImportRoundTripsFinalPrice() {
        val withFinal = RepairRecord(
            id = 1,
            customerId = null,
            customerName = "Budi",
            customerPhone = "08123",
            deviceModel = "iPhone 11",
            damageDescription = "Ganti LCD",
            status = RepairStatus.SELESAI,
            serviceFee = 100000.0,
            totalPrice = 350000.0,
            finalPrice = 350000.0
        )
        val withoutFinal = withFinal.copy(id = 2, deviceModel = "Samsung A52", finalPrice = null)

        val csv = CsvHelper.exportRepairRecords(listOf(withFinal, withoutFinal))
        val imported = CsvHelper.importRepairRecords(csv)

        assertEquals(2, imported.size)
        assertEquals(350000.0, imported[0].finalPrice)
        assertNull(imported[1].finalPrice)
    }

    @Test
    fun csvImportWithoutFinalPriceColumnDefaultsToNull() {
        val legacyCsv = """
            id,customerId,customerName,customerPhone,deviceModel,serialOrImei,damageDescription,status,technicianId,technicianName,serviceFee,usedPartsJson,totalPrice,difficulty,notes,estimatedCost,downPayment,estimatedCompletionTime,createdByUser,pointsReward,createdAt,updatedAt,completedAt,pickedUpAt
            1,,Ani,0899,Oppo A15,,Baterai,ANTRI,,,50000,[],150000,Sedang,,200000,0,,Admin,0,1000,2000,,
        """.trimIndent()
        val imported = CsvHelper.importRepairRecords(legacyCsv)
        assertEquals(1, imported.size)
        assertNull(imported[0].finalPrice)
    }
}

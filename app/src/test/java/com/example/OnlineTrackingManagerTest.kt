package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.RepairRecord
import com.example.data.tracking.OnlineTrackingManager
import com.example.domain.model.RepairStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnlineTrackingManagerTest {

    private fun makeRepair(
        id: Int,
        status: RepairStatus,
        updatedAt: Long
    ) = RepairRecord(
        id = id,
        customerId = null,
        customerName = "Budi Santoso",
        customerPhone = "081234567890",
        deviceModel = "Samsung A54",
        damageDescription = "Ganti LCD",
        status = status,
        createdAt = updatedAt - 10_000L,
        updatedAt = updatedAt
    )

    @Test
    fun `buildTicketsJson excludes DIAMBIL and DIBATALKAN older than 7 days while keeping format`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = OnlineTrackingManager(context)
        val now = 1_700_000_000_000L
        val sevenDaysMs = OnlineTrackingManager.CLOSED_TICKET_RETENTION_MS

        val repairs = listOf(
            makeRepair(id = 1, status = RepairStatus.ANTRI, updatedAt = now - sevenDaysMs - 30_000_000L),
            makeRepair(id = 2, status = RepairStatus.SELESAI, updatedAt = now - sevenDaysMs - 86_400_000L),
            makeRepair(id = 3, status = RepairStatus.TIDAK_BISA, updatedAt = now - sevenDaysMs - 86_400_000L),
            makeRepair(id = 4, status = RepairStatus.DIAMBIL, updatedAt = now - sevenDaysMs), // tepat 7 hari -> ikut
            makeRepair(id = 5, status = RepairStatus.DIAMBIL, updatedAt = now - sevenDaysMs - 1L), // > 7 hari -> tidak ikut
            makeRepair(id = 6, status = RepairStatus.DIBATALKAN, updatedAt = now - sevenDaysMs + 60_000L), // < 7 hari -> ikut
            makeRepair(id = 7, status = RepairStatus.DIBATALKAN, updatedAt = now - sevenDaysMs - 60_000L) // > 7 hari -> tidak ikut
        )

        val jsonText = manager.buildTicketsJson(repairs, nowMs = now)
        val root = JSONObject(jsonText)

        // Format root tetap sama
        assertEquals(1, root.getInt("version"))
        assertTrue(root.has("shop"))
        assertEquals(now, root.getJSONObject("shop").getLong("generatedAt"))
        assertTrue(root.has("tickets"))

        val tickets = root.getJSONArray("tickets")
        val ids = (0 until tickets.length()).map { tickets.getJSONObject(it).getInt("id") }.toSet()

        assertEquals(setOf(1, 2, 3, 4, 6), ids)
        assertFalse(ids.contains(5))
        assertFalse(ids.contains(7))

        // Verifikasi format field tiket tetap sama
        val sampleTicket = tickets.getJSONObject(0)
        listOf(
            "serviceId", "id", "status", "statusLabel", "statusStep",
            "isTerminal", "isFailure", "deviceModel", "damageDescription",
            "customerMasked", "phoneLast4", "technicianName", "serviceFee",
            "partsTotal", "totalPrice", "estimatedCost", "downPayment",
            "estimatedCompletionTime", "warrantyDays", "parts",
            "createdAt", "updatedAt", "completedAt"
        ).forEach { field ->
            assertTrue("Field '$field' harus tetap ada", sampleTicket.has(field))
        }
    }
}

package com.example

import com.example.domain.RepairListHelper
import com.example.domain.model.RepairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StatusHistoryTest {

    @Test
    fun recordStatusTransition_initialAndNoDuplicateOnSameStatus() {
        val initial = RepairListHelper.recordStatusTransition(
            previousHistoryJson = "[]",
            previousStatus = null,
            nextStatus = RepairStatus.ANTRI,
            atMillis = 1000L,
            by = "Admin"
        )
        val initialEntries = RepairListHelper.parseStatusHistory(initial)
        assertEquals(1, initialEntries.size)
        assertEquals("ANTRI", initialEntries[0].status)
        assertEquals(1000L, initialEntries[0].at)
        assertEquals("Admin", initialEntries[0].by)

        val sameStatus = RepairListHelper.recordStatusTransition(
            previousHistoryJson = initial,
            previousStatus = RepairStatus.ANTRI,
            nextStatus = RepairStatus.ANTRI,
            atMillis = 2000L,
            by = "Budi"
        )
        assertEquals(initial, sameStatus)

        val next = RepairListHelper.recordStatusTransition(
            previousHistoryJson = sameStatus,
            previousStatus = RepairStatus.ANTRI,
            nextStatus = RepairStatus.DIAGNOSA,
            atMillis = 3000L,
            by = "Budi"
        )
        val nextEntries = RepairListHelper.parseStatusHistory(next)
        assertEquals(2, nextEntries.size)
        assertEquals("DIAGNOSA", nextEntries[1].status)
        assertEquals(3000L, nextEntries[1].at)
        assertEquals("Budi", nextEntries[1].by)
    }

    @Test
    fun recordStatusTransition_blankActorDefaultsToSistem() {
        val json = RepairListHelper.recordStatusTransition(
            previousHistoryJson = null,
            previousStatus = null,
            nextStatus = RepairStatus.ANTRI,
            atMillis = 100L,
            by = "   "
        )
        val entries = RepairListHelper.parseStatusHistory(json)
        assertEquals("Sistem", entries.single().by)
    }

    @Test
    fun mergeStatusHistory_preservesAllDistinctTransitionsWithoutDuplicates() {
        val local = """
            [
              {"status":"ANTRI","at":1000,"by":"Admin"},
              {"status":"DIKERJAKAN","at":2000,"by":"Sistem"}
            ]
        """.trimIndent()
        val remote = """
            [
              {"status":"ANTRI","at":1000,"by":"Admin"},
              {"status":"DIKERJAKAN","at":2000,"by":"Andi"},
              {"status":"MENUNGGU_SPAREPART","at":2500,"by":"Andi"},
              {"status":"SELESAI","at":3000,"by":"Budi"}
            ]
        """.trimIndent()

        val merged = RepairListHelper.parseStatusHistory(
            RepairListHelper.mergeStatusHistory(local, remote)
        )
        assertEquals(4, merged.size)
        assertEquals(listOf("ANTRI", "DIKERJAKAN", "MENUNGGU_SPAREPART", "SELESAI"), merged.map { it.status })
        assertEquals("Andi", merged[1].by)
    }

    @Test
    fun mergeStatusHistory_doesNotLoseOlderLocalEntryWhenRemoteSkipsStatus() {
        val local = """
            [
              {"status":"ANTRI","at":1000,"by":"Admin"},
              {"status":"DIAGNOSA","at":1500,"by":"Andi"}
            ]
        """.trimIndent()
        val remote = """
            [
              {"status":"ANTRI","at":1000,"by":"Admin"},
              {"status":"SELESAI","at":3000,"by":"Budi"}
            ]
        """.trimIndent()

        val merged = RepairListHelper.parseStatusHistory(
            RepairListHelper.mergeStatusHistory(local, remote)
        )
        assertEquals(listOf("ANTRI", "DIAGNOSA", "SELESAI"), merged.map { it.status })
    }

    @Test
    fun resolveWaitingPartName_requiresNameWhenTransitioningToWaitingSparepart() {
        assertThrows(IllegalArgumentException::class.java) {
            RepairListHelper.resolveWaitingPartName(
                previousStatus = RepairStatus.DIKERJAKAN,
                nextStatus = RepairStatus.MENUNGGU_SPAREPART,
                explicitWaitingPartName = "   ",
                previousWaitingPartName = ""
            )
        }

        val resolved = RepairListHelper.resolveWaitingPartName(
            previousStatus = RepairStatus.DIKERJAKAN,
            nextStatus = RepairStatus.MENUNGGU_SPAREPART,
            explicitWaitingPartName = "  LCD Redmi Note 11  ",
            previousWaitingPartName = ""
        )
        assertEquals("LCD Redmi Note 11", resolved)

        val preserved = RepairListHelper.resolveWaitingPartName(
            previousStatus = RepairStatus.MENUNGGU_SPAREPART,
            nextStatus = RepairStatus.MENUNGGU_SPAREPART,
            explicitWaitingPartName = null,
            previousWaitingPartName = "Baterai iPhone 11"
        )
        assertEquals("Baterai iPhone 11", preserved)

        val cleared = RepairListHelper.resolveWaitingPartName(
            previousStatus = RepairStatus.MENUNGGU_SPAREPART,
            nextStatus = RepairStatus.SELESAI,
            explicitWaitingPartName = "Baterai iPhone 11",
            previousWaitingPartName = "Baterai iPhone 11"
        )
        assertEquals("", cleared)
    }
}

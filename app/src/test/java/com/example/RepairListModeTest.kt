package com.example

import com.example.data.RepairRecord
import com.example.domain.RepairListHelper
import com.example.domain.RepairListMode
import com.example.domain.model.RepairStatus
import com.example.ui.components.DatePeriodFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class RepairListModeTest {

    private fun repair(
        id: Int,
        status: RepairStatus,
        createdAt: Long,
        updatedAt: Long = createdAt,
        pickedUpAt: Long? = null
    ) = RepairRecord(
        id = id,
        customerId = 1,
        customerName = "Pelanggan $id",
        customerPhone = "08120000$id",
        deviceModel = "HP $id",
        damageDescription = "LCD",
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
        pickedUpAt = pickedUpAt
    )

    @Test
    fun `mode Diambil sorts repairs picked up today before repairs picked up yesterday`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val todayMorning = (nowCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 10) }.timeInMillis
        val todayAfternoon = (nowCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 14) }.timeInMillis
        val yesterdayMillis = (nowCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 16)
        }.timeInMillis

        val pickedUpYesterday = repair(
            id = 1,
            status = RepairStatus.DIAMBIL,
            createdAt = yesterdayMillis - 3_600_000L,
            updatedAt = yesterdayMillis,
            pickedUpAt = yesterdayMillis
        )
        val pickedUpTodayMorning = repair(
            id = 2,
            status = RepairStatus.DIAMBIL,
            createdAt = yesterdayMillis - 7_200_000L,
            updatedAt = todayMorning,
            pickedUpAt = todayMorning
        )
        val pickedUpTodayAfternoonFallbackUpdated = repair(
            id = 3,
            status = RepairStatus.DIAMBIL,
            createdAt = yesterdayMillis - 10_000_000L,
            updatedAt = todayAfternoon,
            pickedUpAt = null
        )
        val stillInProgress = repair(
            id = 4,
            status = RepairStatus.DIKERJAKAN,
            createdAt = todayAfternoon,
            updatedAt = todayAfternoon
        )

        val monthStart = DatePeriodFilter.BULAN_INI.startTimestampMillis(nowMillis)
        val result = RepairListHelper.filterAndSortRepairs(
            repairs = listOf(pickedUpYesterday, pickedUpTodayMorning, pickedUpTodayAfternoonFallbackUpdated, stillInProgress),
            mode = RepairListMode.DIAMBIL,
            periodStartMillis = monthStart,
            showPickedUpInCreatedMode = false
        )

        assertEquals(listOf(3, 2, 1), result.map { it.id })

        val grouped = RepairListHelper.groupRepairsByDate(result, RepairListMode.DIAMBIL, Locale("id", "ID"))
        assertEquals(2, grouped.size)
        val keys = grouped.keys.toList()
        assertEquals(listOf(3, 2), grouped[keys[0]]?.map { it.id })
        assertEquals(listOf(1), grouped[keys[1]]?.map { it.id })
    }

    @Test
    fun `repair created 5 days ago and picked up today appears in Diambil Today but not Dibuat Today`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val fiveDaysAgoMillis = (nowCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -5)
            set(Calendar.HOUR_OF_DAY, 11)
        }.timeInMillis
        val pickedUpTodayMillis = (nowCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 13)
        }.timeInMillis

        val oldCreatedPickedUpToday = repair(
            id = 10,
            status = RepairStatus.DIAMBIL,
            createdAt = fiveDaysAgoMillis,
            updatedAt = pickedUpTodayMillis,
            pickedUpAt = pickedUpTodayMillis
        )
        val createdTodayPending = repair(
            id = 11,
            status = RepairStatus.ANTRI,
            createdAt = pickedUpTodayMillis - 1_800_000L
        )

        val todayStart = DatePeriodFilter.HARI_INI.startTimestampMillis(nowMillis)
        val allRepairs = listOf(oldCreatedPickedUpToday, createdTodayPending)

        val diambilToday = RepairListHelper.filterAndSortRepairs(
            repairs = allRepairs,
            mode = RepairListMode.DIAMBIL,
            periodStartMillis = todayStart,
            showPickedUpInCreatedMode = false
        )
        assertTrue(diambilToday.any { it.id == 10 })
        assertFalse(diambilToday.any { it.id == 11 })

        val dibuatTodayWithPickedUpHidden = RepairListHelper.filterAndSortRepairs(
            repairs = allRepairs,
            mode = RepairListMode.DIBUAT,
            periodStartMillis = todayStart,
            showPickedUpInCreatedMode = false
        )
        assertFalse(dibuatTodayWithPickedUpHidden.any { it.id == 10 })
        assertTrue(dibuatTodayWithPickedUpHidden.any { it.id == 11 })

        val dibuatTodayWithPickedUpShown = RepairListHelper.filterAndSortRepairs(
            repairs = allRepairs,
            mode = RepairListMode.DIBUAT,
            periodStartMillis = todayStart,
            showPickedUpInCreatedMode = true
        )
        assertFalse(dibuatTodayWithPickedUpShown.any { it.id == 10 })
        assertTrue(dibuatTodayWithPickedUpShown.any { it.id == 11 })
    }

    @Test
    fun `mode Dibuat orders by createdAt descending with id descending tiebreaker`() {
        val t1 = 1_765_900_000_000L
        val t2 = 1_765_910_000_000L
        val r1 = repair(id = 1, status = RepairStatus.ANTRI, createdAt = t1, updatedAt = t2 + 5_000L)
        val r2 = repair(id = 2, status = RepairStatus.SELESAI, createdAt = t2, updatedAt = t2)
        val r3 = repair(id = 5, status = RepairStatus.DIKERJAKAN, createdAt = t2, updatedAt = t2)

        val result = RepairListHelper.filterAndSortRepairs(
            repairs = listOf(r1, r2, r3),
            mode = RepairListMode.DIBUAT,
            periodStartMillis = Long.MIN_VALUE,
            showPickedUpInCreatedMode = false
        )

        assertEquals(listOf(5, 2, 1), result.map { it.id })
    }
}

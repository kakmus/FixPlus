package com.example.domain

import com.example.data.RepairRecord
import com.example.domain.model.RepairStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RepairListMode(val label: String) {
    DIBUAT("Dibuat"),
    DIAMBIL("Diambil")
}

object RepairListHelper {
    fun effectivePickedUpAt(repair: RepairRecord): Long = repair.pickedUpAt ?: repair.updatedAt

    fun isTicketLocked(repair: RepairRecord): Boolean =
        repair.status == RepairStatus.DIAMBIL ||
            ((repair.status == RepairStatus.DIBATALKAN || repair.status == RepairStatus.TIDAK_BISA) && repair.pickedUpAt != null)

    fun isPickedUp(repair: RepairRecord): Boolean = isTicketLocked(repair)

    fun resolveFinalPrice(
        previousFinalPrice: Double?,
        explicitFinalPrice: Double?,
        totalPrice: Double
    ): Double? {
        if (explicitFinalPrice != null && explicitFinalPrice > 0.0) {
            return explicitFinalPrice
        }
        val prev = previousFinalPrice?.takeIf { it > 0.0 } ?: return null
        return if (kotlin.math.abs(totalPrice - prev) < 0.01) prev else null
    }

    fun filterAndSortRepairs(
        repairs: List<RepairRecord>,
        mode: RepairListMode,
        periodStartMillis: Long,
        showPickedUpInCreatedMode: Boolean
    ): List<RepairRecord> {
        return when (mode) {
            RepairListMode.DIBUAT -> {
                val inPeriod = repairs.filter { it.createdAt >= periodStartMillis }
                val filtered = if (showPickedUpInCreatedMode) {
                    inPeriod
                } else {
                    inPeriod.filter { !isPickedUp(it) }
                }
                filtered.sortedWith(
                    compareByDescending<RepairRecord> { it.createdAt }
                        .thenByDescending { it.id }
                )
            }
            RepairListMode.DIAMBIL -> {
                repairs
                    .filter { isPickedUp(it) && effectivePickedUpAt(it) >= periodStartMillis }
                    .sortedWith(
                        compareByDescending<RepairRecord> { effectivePickedUpAt(it) }
                            .thenByDescending { it.id }
                    )
            }
        }
    }

    fun countPickedUpInCreatedPeriod(
        repairs: List<RepairRecord>,
        periodStartMillis: Long
    ): Int = repairs.count { it.createdAt >= periodStartMillis && isPickedUp(it) }

    fun displayTimestampMillis(repair: RepairRecord, mode: RepairListMode): Long {
        return when (mode) {
            RepairListMode.DIBUAT -> repair.createdAt
            RepairListMode.DIAMBIL -> effectivePickedUpAt(repair)
        }
    }

    fun groupRepairsByDate(
        repairs: List<RepairRecord>,
        mode: RepairListMode,
        locale: Locale = Locale("id", "ID")
    ): Map<String, List<RepairRecord>> {
        val sdf = SimpleDateFormat("EEEE, dd MMMM yyyy", locale)
        return repairs.groupBy { repair ->
            sdf.format(Date(displayTimestampMillis(repair, mode)))
        }
    }

    fun formatPickedUpDateTime(
        repair: RepairRecord,
        locale: Locale = Locale("id", "ID")
    ): String {
        val sdf = SimpleDateFormat("dd MMM yyyy HH:mm", locale)
        return sdf.format(Date(effectivePickedUpAt(repair)))
    }
}

package com.example.domain

import com.example.data.RepairRecord
import com.example.domain.model.RepairStatus
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StatusHistoryEntry(
    val status: String,
    val at: Long,
    val by: String
)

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

    fun parseStatusHistory(json: String?): List<StatusHistoryEntry> {
        if (json.isNullOrBlank() || json.trim() == "[]") return emptyList()
        return try {
            val array = JSONArray(json)
            val result = mutableListOf<StatusHistoryEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val status = obj.optString("status", "").trim()
                if (status.isEmpty()) continue
                val at = obj.optLong("at", 0L).coerceAtLeast(0L)
                val by = obj.optString("by", "").trim()
                result.add(StatusHistoryEntry(status = status, at = at, by = by))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeStatusHistory(entries: List<StatusHistoryEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val obj = JSONObject()
            obj.put("status", entry.status)
            obj.put("at", entry.at)
            obj.put("by", entry.by)
            array.put(obj)
        }
        return array.toString()
    }

    private fun isGenericActor(actor: String): Boolean =
        actor.isBlank() || actor.equals("Sistem", ignoreCase = true) || actor.equals("System", ignoreCase = true)

    private fun deduplicateAndSortHistory(entries: List<StatusHistoryEntry>): List<StatusHistoryEntry> {
        if (entries.isEmpty()) return emptyList()
        val byKey = LinkedHashMap<Pair<String, Long>, StatusHistoryEntry>()
        entries.forEach { entry ->
            val key = entry.status to entry.at
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = entry
            } else if (isGenericActor(existing.by) && !isGenericActor(entry.by)) {
                byKey[key] = entry
            }
        }
        val sorted = byKey.values.sortedWith(
            compareBy<StatusHistoryEntry> { it.at }
                .thenBy { it.status }
        )
        val collapsed = mutableListOf<StatusHistoryEntry>()
        sorted.forEach { entry ->
            val prev = collapsed.lastOrNull()
            if (prev != null && prev.status == entry.status) {
                if (isGenericActor(prev.by) && !isGenericActor(entry.by)) {
                    collapsed[collapsed.lastIndex] = prev.copy(by = entry.by)
                }
            } else {
                collapsed.add(entry)
            }
        }
        return collapsed
    }

    fun normalizeStatusHistoryJson(json: String?): String =
        encodeStatusHistory(deduplicateAndSortHistory(parseStatusHistory(json)))

    fun recordStatusTransition(
        previousHistoryJson: String?,
        previousStatus: RepairStatus?,
        nextStatus: RepairStatus,
        atMillis: Long,
        by: String
    ): String {
        val existing = parseStatusHistory(previousHistoryJson).toMutableList()
        val actor = by.trim().ifBlank { "Sistem" }
        val nextName = nextStatus.name

        if (previousStatus == null) {
            if (existing.isEmpty()) {
                existing.add(StatusHistoryEntry(status = nextName, at = atMillis, by = actor))
            } else if (existing.last().status != nextName) {
                existing.add(StatusHistoryEntry(status = nextName, at = atMillis, by = actor))
            }
            return encodeStatusHistory(existing)
        }

        if (previousStatus == nextStatus) {
            return encodeStatusHistory(existing)
        }

        if (existing.lastOrNull()?.status != nextName) {
            existing.add(StatusHistoryEntry(status = nextName, at = atMillis, by = actor))
        }
        return encodeStatusHistory(existing)
    }

    fun mergeStatusHistory(localJson: String?, remoteJson: String?): String {
        val combined = parseStatusHistory(localJson) + parseStatusHistory(remoteJson)
        return encodeStatusHistory(deduplicateAndSortHistory(combined))
    }

    fun resolveWaitingPartName(
        previousStatus: RepairStatus?,
        nextStatus: RepairStatus,
        explicitWaitingPartName: String?,
        previousWaitingPartName: String?
    ): String {
        if (nextStatus != RepairStatus.MENUNGGU_SPAREPART) {
            return ""
        }
        val candidate = explicitWaitingPartName?.trim()
            ?: previousWaitingPartName?.trim()
            ?: ""
        val isTransitionIntoWaiting = previousStatus != RepairStatus.MENUNGGU_SPAREPART
        if (candidate.isBlank() && (isTransitionIntoWaiting || explicitWaitingPartName != null)) {
            throw IllegalArgumentException("Nama sparepart wajib diisi saat status Menunggu Sparepart.")
        }
        return candidate
    }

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

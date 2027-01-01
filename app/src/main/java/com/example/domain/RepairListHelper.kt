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
    val by: String,
    val reason: String = "",
    val fromTech: String = "",
    val toTech: String = ""
)

enum class RepairListMode(val label: String) {
    DIBUAT("Dibuat"),
    DIAMBIL("Diambil")
}

object RepairListHelper {
    const val HISTORY_ACTION_TECHNICIAN_CORRECTION = "KOREKSI_TEKNISI"

    fun hasAssignedTechnician(technicianId: Int?, technicianName: String?): Boolean =
        (technicianId != null && technicianId > 0) || !technicianName.isNullOrBlank()

    fun hasAssignedTechnician(repair: RepairRecord): Boolean =
        hasAssignedTechnician(repair.technicianId, repair.technicianName)

    fun requiresTechnicianForStatus(
        status: RepairStatus,
        technicianId: Int?,
        technicianName: String?
    ): Boolean = status == RepairStatus.SELESAI && !hasAssignedTechnician(technicianId, technicianName)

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
                val reason = obj.optString("reason", "").trim()
                val fromTech = obj.optString("fromTech", "").trim()
                val toTech = obj.optString("toTech", "").trim()
                result.add(
                    StatusHistoryEntry(
                        status = status,
                        at = at,
                        by = by,
                        reason = reason,
                        fromTech = fromTech,
                        toTech = toTech
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseStatusTransitionsOnly(json: String?): List<StatusHistoryEntry> =
        parseStatusHistory(json).filter { it.status != HISTORY_ACTION_TECHNICIAN_CORRECTION }

    fun parseTechnicianCorrectionHistory(json: String?): List<StatusHistoryEntry> =
        parseStatusHistory(json)
            .filter { it.status == HISTORY_ACTION_TECHNICIAN_CORRECTION }
            .sortedByDescending { it.at }

    fun encodeStatusHistory(entries: List<StatusHistoryEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val obj = JSONObject()
            obj.put("status", entry.status)
            obj.put("at", entry.at)
            obj.put("by", entry.by)
            if (entry.reason.isNotBlank()) obj.put("reason", entry.reason)
            if (entry.fromTech.isNotBlank()) obj.put("fromTech", entry.fromTech)
            if (entry.toTech.isNotBlank()) obj.put("toTech", entry.toTech)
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
            } else {
                val preferActor = isGenericActor(existing.by) && !isGenericActor(entry.by)
                val preferDetail = existing.reason.isBlank() && entry.reason.isNotBlank()
                if (preferActor || preferDetail) {
                    byKey[key] = entry.copy(
                        by = if (!isGenericActor(entry.by)) entry.by else existing.by,
                        reason = entry.reason.ifBlank { existing.reason },
                        fromTech = entry.fromTech.ifBlank { existing.fromTech },
                        toTech = entry.toTech.ifBlank { existing.toTech }
                    )
                }
            }
        }
        val sorted = byKey.values.sortedWith(
            compareBy<StatusHistoryEntry> { it.at }
                .thenBy { it.status }
        )
        val collapsed = mutableListOf<StatusHistoryEntry>()
        sorted.forEach { entry ->
            val prev = collapsed.lastOrNull()
            if (entry.status != HISTORY_ACTION_TECHNICIAN_CORRECTION &&
                prev != null &&
                prev.status == entry.status
            ) {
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
            } else if (existing.lastOrNull { it.status != HISTORY_ACTION_TECHNICIAN_CORRECTION }?.status != nextName) {
                existing.add(StatusHistoryEntry(status = nextName, at = atMillis, by = actor))
            }
            return encodeStatusHistory(existing)
        }

        if (previousStatus == nextStatus) {
            return encodeStatusHistory(existing)
        }

        if (existing.lastOrNull { it.status != HISTORY_ACTION_TECHNICIAN_CORRECTION }?.status != nextName) {
            existing.add(StatusHistoryEntry(status = nextName, at = atMillis, by = actor))
        }
        return encodeStatusHistory(existing)
    }

    fun recordTechnicianCorrectionHistory(
        previousHistoryJson: String?,
        fromTechnicianName: String?,
        toTechnicianName: String,
        reason: String,
        atMillis: Long,
        by: String
    ): String {
        val existing = parseStatusHistory(previousHistoryJson).toMutableList()
        val actor = by.trim().ifBlank { "Admin" }
        val fromClean = fromTechnicianName?.trim().orEmpty().ifBlank { "Tanpa Teknisi" }
        val toClean = toTechnicianName.trim()
        val reasonClean = reason.trim()
        existing.add(
            StatusHistoryEntry(
                status = HISTORY_ACTION_TECHNICIAN_CORRECTION,
                at = atMillis,
                by = actor,
                reason = reasonClean,
                fromTech = fromClean,
                toTech = toClean
            )
        )
        return encodeStatusHistory(deduplicateAndSortHistory(existing))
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

package com.example.domain

import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.PointCatalog
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.WeeklyPayrollRecord
import java.util.TimeZone

data class TechnicianCorrectionPlan(
    val updatedRepair: RepairRecord,
    val updatedAdjustments: List<PointAdjustment>,
    val insertedAdjustments: List<PointAdjustment>,
    val oldTechnicianId: Int?,
    val oldTechnicianName: String?,
    val newTechnicianId: Int?,
    val newTechnicianName: String,
    val originWeekCode: String,
    val originWeekPaid: Boolean,
    val pointsAffected: Int
)

object RepairTechnicianCorrectionHelper {

    fun planCorrection(
        repair: RepairRecord,
        newTechnicianIdInput: Int?,
        newTechnicianNameInput: String,
        reason: String,
        actorName: String,
        isAdmin: Boolean,
        allTechnicians: List<Technician>,
        pointCatalogs: List<PointCatalog>,
        weeklyPayrolls: List<WeeklyPayrollRecord>,
        existingAdjustments: List<PointAdjustment>,
        payrollConfig: PayrollConfig = PayrollConfig(),
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Result<TechnicianCorrectionPlan> {
        if (!isAdmin) {
            return Result.failure(IllegalStateException("Hanya Admin yang dapat melakukan koreksi teknisi."))
        }
        if (!RepairListHelper.isTicketLocked(repair)) {
            return Result.failure(IllegalStateException("Koreksi teknisi hanya tersedia untuk tiket yang sudah terkunci."))
        }
        val cleanReason = reason.trim()
        if (cleanReason.isEmpty()) {
            return Result.failure(IllegalArgumentException("Alasan koreksi teknisi wajib diisi."))
        }

        val cleanNewNameInput = newTechnicianNameInput.trim()
        val matchedNewTech = newTechnicianIdInput?.takeIf { it > 0 }?.let { id ->
            allTechnicians.firstOrNull { it.id == id }
        } ?: cleanNewNameInput.takeIf { it.isNotEmpty() }?.let { name ->
            allTechnicians.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        }

        val resolvedNewTechId = matchedNewTech?.id ?: newTechnicianIdInput?.takeIf { it > 0 }
        val resolvedNewTechName = matchedNewTech?.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: cleanNewNameInput
        if (resolvedNewTechName.isBlank()) {
            return Result.failure(IllegalArgumentException("Teknisi baru wajib dipilih."))
        }

        val matchedOldTech = repair.technicianId?.takeIf { it > 0 }?.let { id ->
            allTechnicians.firstOrNull { it.id == id }
        } ?: repair.technicianName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
            allTechnicians.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        }

        val resolvedOldTechId = matchedOldTech?.id ?: repair.technicianId?.takeIf { it > 0 }
        val resolvedOldTechName = matchedOldTech?.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: repair.technicianName?.trim()?.takeIf { it.isNotEmpty() }
        val hadPreviousTech = (resolvedOldTechId != null && resolvedOldTechId > 0) ||
            !resolvedOldTechName.isNullOrBlank()

        val isSameTechnician = hadPreviousTech && (
            (resolvedOldTechId != null && resolvedNewTechId != null && resolvedOldTechId == resolvedNewTechId) ||
                (resolvedOldTechName != null && resolvedOldTechName.equals(resolvedNewTechName, ignoreCase = true) &&
                    (resolvedOldTechId == null || resolvedNewTechId == null || resolvedOldTechId == resolvedNewTechId))
            )
        if (isSameTechnician) {
            return Result.failure(IllegalArgumentException("Teknisi baru harus berbeda dari teknisi sebelumnya."))
        }

        val actor = actorName.trim().ifBlank { "Admin" }
        val updatedHistory = RepairListHelper.recordTechnicianCorrectionHistory(
            previousHistoryJson = repair.statusHistoryJson,
            fromTechnicianName = resolvedOldTechName,
            toTechnicianName = resolvedNewTechName,
            reason = cleanReason,
            atMillis = nowMillis,
            by = actor
        )

        val baseOriginTs = repair.pointsAwardedAt
            ?: repair.completedAt
            ?: repair.pickedUpAt
            ?: repair.updatedAt.takeIf { it > 0L }
            ?: nowMillis
        val baseOriginWeek = EmployeePayrollCalculator.getWorkWeekBounds(baseOriginTs, timeZone)

        val isCompletedNonWarranty = EmployeePayrollCalculator.isCompletedStatus(repair.status) &&
            !repair.isWarrantyClaim

        if (!isCompletedNonWarranty) {
            val updatedRepair = repair.copy(
                technicianId = resolvedNewTechId,
                technicianName = resolvedNewTechName,
                awardedPoints = if (repair.isWarrantyClaim && EmployeePayrollCalculator.isCompletedStatus(repair.status)) 0 else repair.awardedPoints,
                statusHistoryJson = updatedHistory,
                updatedAt = nowMillis
            )
            return Result.success(
                TechnicianCorrectionPlan(
                    updatedRepair = updatedRepair,
                    updatedAdjustments = emptyList(),
                    insertedAdjustments = emptyList(),
                    oldTechnicianId = resolvedOldTechId,
                    oldTechnicianName = resolvedOldTechName,
                    newTechnicianId = resolvedNewTechId,
                    newTechnicianName = resolvedNewTechName,
                    originWeekCode = baseOriginWeek.weekCode,
                    originWeekPaid = false,
                    pointsAffected = 0
                )
            )
        }

        val updatedAdjustments = mutableListOf<PointAdjustment>()
        val insertedAdjustments = mutableListOf<PointAdjustment>()

        if (!hadPreviousTech) {
            val catalogPts = EmployeePayrollCalculator.catalogPointsForJenis(repair.jenisServis, pointCatalogs)
                .coerceAtLeast(0)
            if (catalogPts > 0 && resolvedNewTechId != null && resolvedNewTechId > 0) {
                val ts = nextUniqueAdjustmentTimestamp(nowMillis, repair.id, existingAdjustments, insertedAdjustments)
                insertedAdjustments.add(
                    PointAdjustment(
                        id = 0,
                        repairId = repair.id,
                        technicianId = resolvedNewTechId,
                        deltaPoints = catalogPts,
                        reason = "Koreksi teknisi (tiket tanpa teknisi): $cleanReason",
                        createdBy = actor,
                        createdAt = ts,
                        updatedAt = ts
                    )
                )
            }
            val updatedRepair = repair.copy(
                technicianId = resolvedNewTechId,
                technicianName = resolvedNewTechName,
                awardedPoints = 0,
                statusHistoryJson = updatedHistory,
                updatedAt = nowMillis
            )
            return Result.success(
                TechnicianCorrectionPlan(
                    updatedRepair = updatedRepair,
                    updatedAdjustments = emptyList(),
                    insertedAdjustments = insertedAdjustments,
                    oldTechnicianId = null,
                    oldTechnicianName = null,
                    newTechnicianId = resolvedNewTechId,
                    newTechnicianName = resolvedNewTechName,
                    originWeekCode = baseOriginWeek.weekCode,
                    originWeekPaid = false,
                    pointsAffected = catalogPts
                )
            )
        }

        val basePts = EmployeePayrollCalculator.baseServicePoints(repair, payrollConfig, pointCatalogs)
            .coerceAtLeast(0)
        val oldTechAdjustments = if (resolvedOldTechId != null && resolvedOldTechId > 0) {
            existingAdjustments
                .filter { it.repairId == repair.id && it.technicianId == resolvedOldTechId }
                .sortedBy { it.createdAt }
        } else {
            emptyList()
        }
        val oldAdjSum = oldTechAdjustments.sumOf { it.deltaPoints }
        val totalOldPts = (basePts + oldAdjSum).coerceAtLeast(0)

        val effectiveOriginTs = if (basePts == 0 && oldTechAdjustments.isNotEmpty()) {
            oldTechAdjustments.last().createdAt
        } else {
            baseOriginTs
        }
        val effectiveOriginWeek = EmployeePayrollCalculator.getWorkWeekBounds(effectiveOriginTs, timeZone)

        val oldOriginPaid = isTechPaidInWeek(
            weeklyPayrolls = weeklyPayrolls,
            weekCode = effectiveOriginWeek.weekCode,
            techId = resolvedOldTechId,
            techName = resolvedOldTechName,
            techObj = matchedOldTech
        )
        val newOriginPaid = isTechPaidInWeek(
            weeklyPayrolls = weeklyPayrolls,
            weekCode = effectiveOriginWeek.weekCode,
            techId = resolvedNewTechId,
            techName = resolvedNewTechName,
            techObj = matchedNewTech
        )

        val resolvedAwardedPoints: Int?
        if (!oldOriginPaid && !newOriginPaid) {
            resolvedAwardedPoints = repair.awardedPoints
            if (resolvedNewTechId != null && resolvedNewTechId > 0) {
                oldTechAdjustments.forEach { adj ->
                    val adjWeek = EmployeePayrollCalculator.getWorkWeekBounds(adj.createdAt, timeZone).weekCode
                    val adjWeekPaidForOld = isTechPaidInWeek(
                        weeklyPayrolls = weeklyPayrolls,
                        weekCode = adjWeek,
                        techId = resolvedOldTechId,
                        techName = resolvedOldTechName,
                        techObj = matchedOldTech
                    )
                    val adjWeekPaidForNew = isTechPaidInWeek(
                        weeklyPayrolls = weeklyPayrolls,
                        weekCode = adjWeek,
                        techId = resolvedNewTechId,
                        techName = resolvedNewTechName,
                        techObj = matchedNewTech
                    )
                    if (!adjWeekPaidForOld && !adjWeekPaidForNew) {
                        updatedAdjustments.add(
                            adj.copy(
                                technicianId = resolvedNewTechId,
                                updatedAt = nowMillis
                            )
                        )
                    } else if (adj.deltaPoints != 0) {
                        val tsMinus = nextUniqueAdjustmentTimestamp(nowMillis, repair.id, existingAdjustments, insertedAdjustments)
                        if (resolvedOldTechId != null && resolvedOldTechId > 0) {
                            insertedAdjustments.add(
                                PointAdjustment(
                                    id = 0,
                                    repairId = repair.id,
                                    technicianId = resolvedOldTechId,
                                    deltaPoints = -adj.deltaPoints,
                                    reason = "Koreksi teknisi (${resolvedOldTechName ?: "Lama"} -> $resolvedNewTechName): $cleanReason",
                                    createdBy = actor,
                                    createdAt = tsMinus,
                                    updatedAt = tsMinus
                                )
                            )
                        }
                        val tsPlus = nextUniqueAdjustmentTimestamp(tsMinus + 1L, repair.id, existingAdjustments, insertedAdjustments)
                        insertedAdjustments.add(
                            PointAdjustment(
                                id = 0,
                                repairId = repair.id,
                                technicianId = resolvedNewTechId,
                                deltaPoints = adj.deltaPoints,
                                reason = "Koreksi teknisi (${resolvedOldTechName ?: "Lama"} -> $resolvedNewTechName): $cleanReason",
                                createdBy = actor,
                                createdAt = tsPlus,
                                updatedAt = tsPlus
                            )
                        )
                    }
                }
            }
        } else {
            // Minggu asal sudah dibayar (atau teknisi baru sudah dibayar di minggu asal):
            // nolkan base poin pada tiket agar poin tidak terhitung dua kali di minggu asal,
            // lalu catat penyesuaian di minggu berjalan.
            resolvedAwardedPoints = 0
            if (totalOldPts > 0) {
                var nextTs = nowMillis
                if (oldOriginPaid && resolvedOldTechId != null && resolvedOldTechId > 0) {
                    val tsMinus = nextUniqueAdjustmentTimestamp(nextTs, repair.id, existingAdjustments, insertedAdjustments)
                    insertedAdjustments.add(
                        PointAdjustment(
                            id = 0,
                            repairId = repair.id,
                            technicianId = resolvedOldTechId,
                            deltaPoints = -totalOldPts,
                            reason = "Koreksi teknisi (${resolvedOldTechName ?: "Lama"} -> $resolvedNewTechName): $cleanReason",
                            createdBy = actor,
                            createdAt = tsMinus,
                            updatedAt = tsMinus
                        )
                    )
                    nextTs = tsMinus + 1L
                }
                if (resolvedNewTechId != null && resolvedNewTechId > 0) {
                    val tsPlus = nextUniqueAdjustmentTimestamp(nextTs, repair.id, existingAdjustments, insertedAdjustments)
                    insertedAdjustments.add(
                        PointAdjustment(
                            id = 0,
                            repairId = repair.id,
                            technicianId = resolvedNewTechId,
                            deltaPoints = totalOldPts,
                            reason = "Koreksi teknisi (${resolvedOldTechName ?: "Lama"} -> $resolvedNewTechName): $cleanReason",
                            createdBy = actor,
                            createdAt = tsPlus,
                            updatedAt = tsPlus
                        )
                    )
                }
            }
        }

        val updatedRepair = repair.copy(
            technicianId = resolvedNewTechId,
            technicianName = resolvedNewTechName,
            awardedPoints = resolvedAwardedPoints,
            statusHistoryJson = updatedHistory,
            updatedAt = nowMillis
        )
        return Result.success(
            TechnicianCorrectionPlan(
                updatedRepair = updatedRepair,
                updatedAdjustments = updatedAdjustments,
                insertedAdjustments = insertedAdjustments,
                oldTechnicianId = resolvedOldTechId,
                oldTechnicianName = resolvedOldTechName,
                newTechnicianId = resolvedNewTechId,
                newTechnicianName = resolvedNewTechName,
                originWeekCode = effectiveOriginWeek.weekCode,
                originWeekPaid = oldOriginPaid,
                pointsAffected = totalOldPts
            )
        )
    }

    private fun isTechPaidInWeek(
        weeklyPayrolls: List<WeeklyPayrollRecord>,
        weekCode: String,
        techId: Int?,
        techName: String?,
        techObj: Technician?
    ): Boolean {
        val email = techObj?.userEmail?.trim().orEmpty()
        val cleanName = techName?.trim().orEmpty()
        return weeklyPayrolls.any { slip ->
            if (slip.weekCode != weekCode) return@any false
            if (!slip.status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)) {
                return@any false
            }
            val matchesId = techId != null && techId > 0 && slip.technicianId == techId
            val matchesEmail = email.isNotEmpty() && slip.userEmail.trim().equals(email, ignoreCase = true)
            val matchesName = cleanName.isNotEmpty() && slip.technicianName.trim().equals(cleanName, ignoreCase = true)
            matchesId || matchesEmail || matchesName
        }
    }

    private fun nextUniqueAdjustmentTimestamp(
        candidate: Long,
        repairId: Int,
        existingAdjustments: List<PointAdjustment>,
        pendingInserts: List<PointAdjustment>
    ): Long {
        var ts = candidate
        while (
            existingAdjustments.any { it.repairId == repairId && it.createdAt == ts } ||
            pendingInserts.any { it.repairId == repairId && it.createdAt == ts }
        ) {
            ts += 1L
        }
        return ts
    }
}

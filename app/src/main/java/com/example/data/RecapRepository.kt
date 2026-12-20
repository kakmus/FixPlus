package com.example.data

import com.example.domain.EmployeePayrollCalculator
import com.example.domain.WorkWeekBounds
import com.example.domain.model.RepairStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class SnapshotStatus {
    ADA,
    KOSONG
}

data class RecapSummaryItem(
    val teknisiId: Int,
    val namaTeknisi: String,
    val totalHariHadir: Int,
    val totalHariIjinDisetujui: Int,
    val totalHariTidakMasuk: Int,
    val totalKerjaanSelesai: Int,
    val totalKerjaanGaransi: Int,
    val totalPoin: Int,
    val totalBonDiambil: Double,
    val totalPotonganBon: Double,
    val sisaBonAktif: Double,
    val totalGajiPokok: Double?,
    val totalPendapatanPoin: Double?,
    val totalBonus: Double?,
    val totalGajiBersih: Double?,
    val allWeeksHaveSnapshot: Boolean,
    val validWeeksCount: Int = 0,
    val missingWeeksCount: Int = 0,
    val totalHariTerlambat: Int = 0,
    val totalPendapatanServis: Double = 0.0,
    val totalHariPulangAwal: Int = 0,
    val totalHariPerluVerifikasi: Int = 0
) {
    val snapshotStatus: SnapshotStatus
        get() = if (allWeeksHaveSnapshot) SnapshotStatus.ADA else SnapshotStatus.KOSONG
    val isCompletelyEmpty: Boolean
        get() = validWeeksCount == 0
}

data class RecapAttendanceItem(
    val attendanceId: Int,
    val teknisiId: Int,
    val namaTeknisi: String,
    val dateKey: String,
    val weekCode: String,
    val checkInAt: Long,
    val checkOutAt: Long?,
    val status: String,
    val isLate: Boolean,
    val lateMinutes: Int,
    val isHadir: Boolean,
    val notes: String,
    val sumber: String = "MANUAL",
    val checkOutSource: String? = null,
    val lokasiCekList: List<LokasiCek> = emptyList()
)

data class RecapPointItem(
    val sourceId: Int,
    val sourceType: String, // "SERVIS" atau "PENYESUAIAN"
    val teknisiId: Int,
    val namaTeknisi: String,
    val repairId: Int,
    val serviceId: String,
    val deviceModel: String,
    val timestamp: Long,
    val weekCode: String,
    val points: Int,
    val isWarrantyClaim: Boolean,
    val reason: String,
    val jenisServis: String? = null
)

data class RecapWorkItem(
    val repairId: Int,
    val serviceId: String,
    val teknisiId: Int,
    val namaTeknisi: String,
    val customerName: String,
    val deviceModel: String,
    val status: RepairStatus,
    val isWarrantyClaim: Boolean,
    val completedAt: Long?,
    val basePoints: Int,
    val adjustmentDelta: Int,
    val effectivePoints: Int,
    val totalPrice: Double = 0.0
)

data class RecapPayrollItem(
    val periode: String,
    val weekStartMillis: Long,
    val weekEndMillis: Long,
    val teknisiId: Int,
    val namaTeknisi: String,
    val snapshotId: Int?,
    val snapshotStatus: SnapshotStatus,
    val hasSnapshot: Boolean,
    val snapshotSource: String, // "SNAPSHOT_PERIODE" atau "KOSONG"
    val tarifHarian: Double?,
    val nilaiPoin: Double?,
    val targetPoin: Int?,
    val nominalBonus: Double?,
    val hariHadir: Int,
    val hariIjinDisetujui: Int,
    val hariTidakMasuk: Int,
    val totalPoin: Int,
    val gajiPokok: Double?,
    val pendapatanPoin: Double?,
    val bonusTarget: Double?,
    val potonganBon: Double,
    val gajiBersih: Double?,
    val perluVerifikasiCount: Int = 0
)

data class RecapIjinItem(
    val id: Int,
    val teknisiId: Int,
    val namaTeknisi: String,
    val tanggal: Long,
    val dateKey: String,
    val alasan: String,
    val status: IjinStatus,
    val source: String // "IJIN" atau "EMPLOYEE_REQUEST"
)

data class RecapBonPotonganItem(
    val id: Int,
    val bonId: Int,
    val tanggal: Long,
    val nominal: Double
)

data class RecapBonItem(
    val bonId: Int,
    val teknisiId: Int,
    val namaTeknisi: String,
    val tanggal: Long,
    val nominal: Double,
    val keterangan: String,
    val totalPotonganPeriode: Double,
    val totalPotonganKeseluruhan: Double,
    val sisaBon: Double,
    val potonganList: List<RecapBonPotonganItem>,
    val source: String // "BON" atau "EMPLOYEE_REQUEST"
)

data class RecapUiState(
    val selectedTechnicianId: String? = null,
    val fromMillis: Long = 0L,
    val toMillis: Long = 0L,
    val ringkasan: List<RecapSummaryItem> = emptyList(),
    val kehadiran: List<RecapAttendanceItem> = emptyList(),
    val poin: List<RecapPointItem> = emptyList(),
    val kerjaan: List<RecapWorkItem> = emptyList(),
    val gaji: List<RecapPayrollItem> = emptyList(),
    val ijin: List<RecapIjinItem> = emptyList(),
    val bon: List<RecapBonItem> = emptyList()
) {
    val pendingIjinCount: Int
        get() = ijin.count { it.status == IjinStatus.DIAJUKAN }
}

data class TechnicianPointsSummary(
    val totalPoints: Int,
    val completedCount: Int,
    val commissionValue: Double
)

class RecapRepository(
    private val appDao: AppDao,
    private val timeZone: TimeZone = TimeZone.getDefault()
) {
    suspend fun getRecap(teknisiId: String?, from: Long, to: Long): RecapUiState {
        return RecapAggregator.buildRecap(
            teknisiId = teknisiId,
            from = from,
            to = to,
            technicians = appDao.getAllTechniciansList(),
            attendances = appDao.getAllEmployeeAttendancesList(),
            repairs = appDao.getAllRepairsList(),
            pointAdjustments = appDao.getAllPointAdjustmentsList(),
            ijinList = appDao.getAllIjinList(),
            employeeRequests = appDao.getAllEmployeeRequestsList(),
            bonList = appDao.getAllBonList(),
            bonPotonganList = appDao.getAllBonPotonganList(),
            snapshots = appDao.getAllSnapshotPeriodeList(),
            weeklyPayrolls = appDao.getAllWeeklyPayrollsList(),
            lokasiCekList = appDao.getAllLokasiCekList(),
            timeZone = timeZone
        )
    }

    suspend fun saveIjin(ijin: Ijin): Long = appDao.insertIjin(ijin)
    suspend fun deleteIjin(ijin: Ijin) = appDao.deleteIjin(ijin)

    suspend fun getBonById(id: Int): Bon? = appDao.getBonById(id)
    suspend fun saveBon(bon: Bon): Long = appDao.insertBon(bon)
    suspend fun deleteBon(bon: Bon) = appDao.deleteBon(bon)

    suspend fun saveBonPotongan(potongan: BonPotongan): Long = appDao.insertBonPotongan(potongan)
    suspend fun deleteBonPotongan(potongan: BonPotongan) = appDao.deleteBonPotongan(potongan)

    suspend fun getSnapshotPeriode(periode: String, teknisiId: Int): SnapshotPeriode? =
        appDao.getSnapshotPeriode(periode, teknisiId)
    suspend fun getLatestSnapshotForTechnician(teknisiId: Int): SnapshotPeriode? =
        appDao.getLatestSnapshotForTechnician(teknisiId)
    suspend fun saveSnapshotPeriode(snapshot: SnapshotPeriode): Long = appDao.insertSnapshotPeriode(snapshot)
    suspend fun deleteSnapshotPeriode(snapshot: SnapshotPeriode) = appDao.deleteSnapshotPeriode(snapshot)

    suspend fun saveSnapshotPeriodeRevision(revision: SnapshotPeriodeRevision): Long =
        appDao.insertSnapshotPeriodeRevision(revision)
    suspend fun getSnapshotPeriodeRevisionsFor(periode: String, teknisiId: Int): List<SnapshotPeriodeRevision> =
        appDao.getSnapshotPeriodeRevisionsFor(periode, teknisiId)

    suspend fun recalculateForTechnicianPeriod(
        currentState: RecapUiState,
        teknisiId: Int,
        periode: String
    ): RecapUiState {
        val snapshot = appDao.getSnapshotPeriode(periode, teknisiId)
        return RecapAggregator.recalculatePayrollAndSummary(
            currentState = currentState,
            teknisiId = teknisiId,
            periode = periode,
            updatedSnapshot = snapshot
        )
    }

    suspend fun recalculateAfterAttendanceVerification(
        currentState: RecapUiState,
        teknisiId: Int,
        periode: String,
        updatedAttendance: EmployeeAttendance
    ): RecapUiState {
        val allChecksForTech = appDao.getAllLokasiCekList()
            .filter {
                it.teknisiId == teknisiId &&
                    EmployeePayrollCalculator.dateKeyForMillis(it.waktu, timeZone) == updatedAttendance.dateKey
            }
            .sortedBy { it.waktu }
        val snapshot = appDao.getSnapshotPeriode(periode, teknisiId)
        return RecapAggregator.recalculateAttendanceForTechnicianPeriod(
            currentState = currentState,
            teknisiId = teknisiId,
            periode = periode,
            updatedAttendance = updatedAttendance,
            lokasiCekForDay = allChecksForTech,
            currentSnapshot = snapshot,
            timeZone = timeZone
        )
    }
}

object RecapAggregator {

    private data class ResolvedSnapshot(
        val snapshotId: Int?,
        val status: SnapshotStatus,
        val source: String,
        val tarifHarian: Double?,
        val nilaiPoin: Double?,
        val targetPoin: Int?,
        val nominalBonus: Double?
    )

    fun buildRecap(
        teknisiId: String?,
        from: Long,
        to: Long,
        technicians: List<Technician>,
        attendances: List<EmployeeAttendance>,
        repairs: List<RepairRecord>,
        pointAdjustments: List<PointAdjustment>,
        ijinList: List<Ijin>,
        employeeRequests: List<EmployeeRequest>,
        bonList: List<Bon>,
        bonPotonganList: List<BonPotongan>,
        snapshots: List<SnapshotPeriode>,
        weeklyPayrolls: List<WeeklyPayrollRecord>,
        lokasiCekList: List<LokasiCek> = emptyList(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): RecapUiState {
        val startMs = minOf(from, to)
        val endMs = maxOf(from, to)
        val startDateKey = EmployeePayrollCalculator.dateKeyForMillis(startMs, timeZone)
        val endDateKey = EmployeePayrollCalculator.dateKeyForMillis(endMs, timeZone)

        val selectedTechs = filterTechnicians(technicians, teknisiId)
        val selectedTechIds = selectedTechs.map { it.id }.toSet()
        val techById = selectedTechs.associateBy { it.id }

        val workWeeks = collectWorkWeeks(startMs, endMs, timeZone)

        val checksByTechAndDate: Map<Pair<Int, String>, List<LokasiCek>> = lokasiCekList
            .filter { it.teknisiId in selectedTechIds }
            .groupBy { check ->
                check.teknisiId to EmployeePayrollCalculator.dateKeyForMillis(check.waktu, timeZone)
            }
            .mapValues { (_, list) -> list.sortedBy { it.waktu } }

        // 1. KEHADIRAN (from existing EmployeeAttendance)
        val kehadiranItems = attendances
            .filter { att ->
                val resolvedTechId = resolveTechnicianId(att.technicianId, att.technicianName, selectedTechs)
                resolvedTechId != null && att.dateKey in startDateKey..endDateKey
            }
            .distinctBy { att ->
                val resolvedTechId = resolveTechnicianId(att.technicianId, att.technicianName, selectedTechs)
                resolvedTechId to att.dateKey
            }
            .mapNotNull { att ->
                val resolvedTechId = resolveTechnicianId(att.technicianId, att.technicianName, selectedTechs)
                    ?: return@mapNotNull null
                val tech = techById[resolvedTechId] ?: return@mapNotNull null
                RecapAttendanceItem(
                    attendanceId = att.id,
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    dateKey = att.dateKey,
                    weekCode = att.weekCode.ifBlank {
                        EmployeePayrollCalculator.getWorkWeekBounds(att.checkInAt, timeZone).weekCode
                    },
                    checkInAt = att.checkInAt,
                    checkOutAt = att.checkOutAt,
                    status = att.status,
                    isLate = att.isLate,
                    lateMinutes = att.lateMinutes,
                    isHadir = EmployeePayrollCalculator.isPresentStatus(att.status),
                    notes = att.notes,
                    sumber = att.sumber.ifBlank { "MANUAL" },
                    checkOutSource = att.checkOutSource,
                    lokasiCekList = checksByTechAndDate[tech.id to att.dateKey].orEmpty()
                )
            }
            .sortedWith(compareByDescending<RecapAttendanceItem> { it.dateKey }.thenBy { it.namaTeknisi })

        // 2. KERJAAN (from existing RepairRecord)
        val adjustmentsByRepairId = pointAdjustments.groupBy { it.repairId }
        val kerjaanItems = mutableListOf<RecapWorkItem>()
        val completedRepairsInRange = mutableListOf<Triple<Technician, RepairRecord, Long>>()

        for (repair in repairs) {
            val resolvedTechId = resolveTechnicianId(
                repair.technicianId ?: -1,
                repair.technicianName.orEmpty(),
                selectedTechs
            ) ?: continue
            val tech = techById[resolvedTechId] ?: continue
            val relevantTs = repair.pointsAwardedAt ?: repair.completedAt ?: repair.updatedAt
            if (relevantTs !in startMs..endMs) continue

            val basePts = snapshotBasePoints(repair)
            val adjDelta = if (repair.isWarrantyClaim) {
                0
            } else {
                adjustmentsByRepairId[repair.id]?.sumOf { it.deltaPoints } ?: 0
            }
            val effectivePts = if (repair.isWarrantyClaim) 0 else (basePts + adjDelta).coerceAtLeast(0)

            kerjaanItems.add(
                RecapWorkItem(
                    repairId = repair.id,
                    serviceId = repair.serviceId,
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    customerName = repair.customerName,
                    deviceModel = repair.deviceModel,
                    status = repair.status,
                    isWarrantyClaim = repair.isWarrantyClaim,
                    completedAt = repair.completedAt,
                    basePoints = basePts,
                    adjustmentDelta = adjDelta,
                    effectivePoints = effectivePts,
                    totalPrice = repair.totalPrice
                )
            )
            if (EmployeePayrollCalculator.isCompletedStatus(repair.status)) {
                completedRepairsInRange.add(Triple(tech, repair, relevantTs))
            }
        }
        kerjaanItems.sortByDescending { it.completedAt ?: 0L }

        // 3. POIN (completed repairs using snapshot awardedPoints, warranty = 0 + PointAdjustment in period)
        val repairById = repairs.associateBy { it.id }
        val poinItems = mutableListOf<RecapPointItem>()
        for ((tech, repair, ts) in completedRepairsInRange) {
            val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(ts, timeZone).weekCode
            val pts = snapshotBasePoints(repair)
            poinItems.add(
                RecapPointItem(
                    sourceId = repair.id,
                    sourceType = "SERVIS",
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    repairId = repair.id,
                    serviceId = repair.serviceId,
                    deviceModel = repair.deviceModel,
                    timestamp = ts,
                    weekCode = weekCode,
                    points = pts,
                    isWarrantyClaim = repair.isWarrantyClaim,
                    reason = if (repair.isWarrantyClaim) "Klaim garansi (0 poin)" else repair.difficulty,
                    jenisServis = repair.jenisServis
                )
            )
        }
        for (adj in pointAdjustments) {
            if (adj.technicianId !in selectedTechIds) continue
            if (adj.createdAt !in startMs..endMs) continue
            val tech = techById[adj.technicianId] ?: continue
            val linkedRepair = repairById[adj.repairId]
            val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(adj.createdAt, timeZone).weekCode
            poinItems.add(
                RecapPointItem(
                    sourceId = adj.id,
                    sourceType = "PENYESUAIAN",
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    repairId = adj.repairId,
                    serviceId = linkedRepair?.serviceId ?: "SRV-${adj.repairId}",
                    deviceModel = linkedRepair?.deviceModel.orEmpty(),
                    timestamp = adj.createdAt,
                    weekCode = weekCode,
                    points = adj.deltaPoints,
                    isWarrantyClaim = linkedRepair?.isWarrantyClaim == true,
                    reason = adj.reason,
                    jenisServis = linkedRepair?.jenisServis
                )
            )
        }
        poinItems.sortByDescending { it.timestamp }

        // 4. IJIN (Ijin table + non-duplicate legacy EmployeeRequest type IZIN)
        val ijinItems = mutableListOf<RecapIjinItem>()
        val seenIjinKeys = mutableSetOf<Pair<Int, String>>()

        for (item in ijinList) {
            if (item.teknisiId !in selectedTechIds) continue
            if (item.tanggal !in startMs..endMs) continue
            val tech = techById[item.teknisiId] ?: continue
            val dateKey = EmployeePayrollCalculator.dateKeyForMillis(item.tanggal, timeZone)
            seenIjinKeys.add(tech.id to dateKey)
            ijinItems.add(
                RecapIjinItem(
                    id = item.id,
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    tanggal = item.tanggal,
                    dateKey = dateKey,
                    alasan = item.alasan,
                    status = item.status,
                    source = "IJIN"
                )
            )
        }

        val allDateKeysInRange = expandDateKeys(startDateKey, endDateKey, timeZone)
        for (req in employeeRequests) {
            if (req.type != EmployeePayrollCalculator.REQUEST_TYPE_LEAVE) continue
            val resolvedTechId = resolveTechnicianId(req.technicianId, req.technicianName, selectedTechs)
                ?: continue
            val tech = techById[resolvedTechId] ?: continue
            val reqStart = req.startDateKey.trim().ifBlank { continue }
            val reqEnd = req.endDateKey.trim().ifBlank { reqStart }
            val mappedStatus = when (req.status.trim().uppercase(Locale.ROOT)) {
                EmployeePayrollCalculator.REQUEST_STATUS_APPROVED -> IjinStatus.DISETUJUI
                EmployeePayrollCalculator.REQUEST_STATUS_REJECTED -> IjinStatus.DITOLAK
                else -> IjinStatus.DIAJUKAN
            }
            for (dk in allDateKeysInRange) {
                if (dk in reqStart..reqEnd && seenIjinKeys.add(tech.id to dk)) {
                    val millis = millisForDateKey(dk, timeZone)
                    ijinItems.add(
                        RecapIjinItem(
                            id = req.id,
                            teknisiId = tech.id,
                            namaTeknisi = tech.name,
                            tanggal = millis,
                            dateKey = dk,
                            alasan = req.reason,
                            status = mappedStatus,
                            source = "EMPLOYEE_REQUEST"
                        )
                    )
                }
            }
        }
        ijinItems.sortWith(compareByDescending<RecapIjinItem> { it.dateKey }.thenBy { it.namaTeknisi })

        // 5. BON & BON POTONGAN
        val potonganByBonId = bonPotonganList.groupBy { it.bonId }
        val bonItems = mutableListOf<RecapBonItem>()
        val selectedBons = bonList.filter { it.teknisiId in selectedTechIds }

        for (bon in selectedBons) {
            val tech = techById[bon.teknisiId] ?: continue
            val allPotonganForBon = (potonganByBonId[bon.id] ?: emptyList()).sortedByDescending { it.tanggal }
            val totalPotonganAll = allPotonganForBon.sumOf { it.nominal.coerceAtLeast(0.0) }
            val sisa = (bon.nominal.coerceAtLeast(0.0) - totalPotonganAll).coerceAtLeast(0.0)
            val potonganInPeriod = allPotonganForBon.filter { it.tanggal in startMs..endMs }
            val totalPotonganPeriod = potonganInPeriod.sumOf { it.nominal.coerceAtLeast(0.0) }

            val relevantToPeriod = (bon.tanggal in startMs..endMs) ||
                potonganInPeriod.isNotEmpty() ||
                sisa > 0.0
            if (!relevantToPeriod) continue

            bonItems.add(
                RecapBonItem(
                    bonId = bon.id,
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    tanggal = bon.tanggal,
                    nominal = bon.nominal,
                    keterangan = bon.keterangan,
                    totalPotonganPeriode = totalPotonganPeriod,
                    totalPotonganKeseluruhan = totalPotonganAll,
                    sisaBon = sisa,
                    potonganList = potonganInPeriod.map {
                        RecapBonPotonganItem(
                            id = it.id,
                            bonId = it.bonId,
                            tanggal = it.tanggal,
                            nominal = it.nominal
                        )
                    },
                    source = "BON"
                )
            )
        }

        // Surface legacy EmployeeRequest(KASBON) if approved/paid_off and relevant
        for (req in employeeRequests) {
            if (req.type != EmployeePayrollCalculator.REQUEST_TYPE_KASBON) continue
            if (req.status != EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                req.status != EmployeePayrollCalculator.REQUEST_STATUS_PAID_OFF
            ) continue
            val resolvedTechId = resolveTechnicianId(req.technicianId, req.technicianName, selectedTechs)
                ?: continue
            val tech = techById[resolvedTechId] ?: continue
            val relevant = (req.createdAt in startMs..endMs) || req.remainingAmount > 0.0
            if (!relevant) continue
            val paidSoFar = (req.requestedAmount - req.remainingAmount).coerceAtLeast(0.0)
            bonItems.add(
                RecapBonItem(
                    bonId = -req.id, // negative ID distinguishes legacy EmployeeRequest from Bon table
                    teknisiId = tech.id,
                    namaTeknisi = tech.name,
                    tanggal = req.createdAt,
                    nominal = req.requestedAmount,
                    keterangan = req.reason,
                    totalPotonganPeriode = 0.0,
                    totalPotonganKeseluruhan = paidSoFar,
                    sisaBon = req.remainingAmount.coerceAtLeast(0.0),
                    potonganList = emptyList(),
                    source = "EMPLOYEE_REQUEST"
                )
            )
        }
        bonItems.sortByDescending { it.tanggal }

        // Index bonId -> teknisiId for weekly potongan calculations
        val bonOwnerById = selectedBons.associate { it.id to it.teknisiId }

        // 6. GAJI PER MINGGU (strictly using snapshot, approved ijin = unpaid, warranty = 0 points)
        val gajiItems = mutableListOf<RecapPayrollItem>()
        for (week in workWeeks) {
            val intersectStart = maxOf(startMs, week.weekStartMillis)
            val intersectEnd = minOf(endMs, week.weekEndMillis)
            if (intersectStart > intersectEnd) continue

            val weekDateKeysInRange = week.dateKeys.filter { it in startDateKey..endDateKey }

            for (tech in selectedTechs) {
                val snapshot = resolveSnapshot(
                    periode = week.weekCode,
                    teknisiId = tech.id,
                    snapshots = snapshots,
                    weeklyPayrolls = weeklyPayrolls
                )

                val hadirKeys = kehadiranItems
                    .filter {
                        it.teknisiId == tech.id &&
                            it.isHadir &&
                            it.dateKey in weekDateKeysInRange
                    }
                    .map { it.dateKey }
                    .toSet()

                val hariHadir = hadirKeys.size
                val hariIjinDisetujui = ijinItems
                    .filter {
                        it.teknisiId == tech.id &&
                            it.status == IjinStatus.DISETUJUI &&
                            it.dateKey in weekDateKeysInRange &&
                            it.dateKey !in hadirKeys
                    }
                    .map { it.dateKey }
                    .toSet()
                    .size
                val hariTidakMasuk = (weekDateKeysInRange.size - hariHadir).coerceAtLeast(0)

                val weekRepairPoints = poinItems
                    .filter {
                        it.teknisiId == tech.id &&
                            it.sourceType == "SERVIS" &&
                            it.timestamp in intersectStart..intersectEnd
                    }
                    .sumOf { it.points }
                val weekAdjDelta = poinItems
                    .filter {
                        it.teknisiId == tech.id &&
                            it.sourceType == "PENYESUAIAN" &&
                            it.timestamp in intersectStart..intersectEnd
                    }
                    .sumOf { it.points }
                val totalPoinMinggu = (weekRepairPoints + weekAdjDelta).coerceAtLeast(0)

                val potonganBonMinggu = bonPotonganList
                    .filter { pot ->
                        bonOwnerById[pot.bonId] == tech.id &&
                            pot.tanggal in intersectStart..intersectEnd
                    }
                    .sumOf { it.nominal.coerceAtLeast(0.0) }

                val hasSnap = snapshot.status == SnapshotStatus.ADA
                val gajiPokok = if (hasSnap && snapshot.tarifHarian != null) {
                    hariHadir * snapshot.tarifHarian
                } else null
                val pendapatanPoin = if (hasSnap && snapshot.nilaiPoin != null) {
                    totalPoinMinggu * snapshot.nilaiPoin
                } else null
                val bonusTarget = if (hasSnap && snapshot.targetPoin != null && snapshot.nominalBonus != null) {
                    if (snapshot.targetPoin > 0 && totalPoinMinggu >= snapshot.targetPoin) {
                        snapshot.nominalBonus
                    } else {
                        0.0
                    }
                } else null
                val gajiBersih = if (gajiPokok != null && pendapatanPoin != null && bonusTarget != null) {
                    gajiPokok + pendapatanPoin + bonusTarget - potonganBonMinggu
                } else null

                val perluVerifikasiMinggu = kehadiranItems
                    .filter {
                        it.teknisiId == tech.id &&
                            it.dateKey in weekDateKeysInRange &&
                            it.status.equals(com.example.domain.AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true)
                    }
                    .map { it.dateKey }
                    .toSet()
                    .size

                gajiItems.add(
                    RecapPayrollItem(
                        periode = week.weekCode,
                        weekStartMillis = week.weekStartMillis,
                        weekEndMillis = week.weekEndMillis,
                        teknisiId = tech.id,
                        namaTeknisi = tech.name,
                        snapshotId = snapshot.snapshotId,
                        snapshotStatus = snapshot.status,
                        hasSnapshot = hasSnap,
                        snapshotSource = snapshot.source,
                        tarifHarian = snapshot.tarifHarian,
                        nilaiPoin = snapshot.nilaiPoin,
                        targetPoin = snapshot.targetPoin,
                        nominalBonus = snapshot.nominalBonus,
                        hariHadir = hariHadir,
                        hariIjinDisetujui = hariIjinDisetujui,
                        hariTidakMasuk = hariTidakMasuk,
                        totalPoin = totalPoinMinggu,
                        gajiPokok = gajiPokok,
                        pendapatanPoin = pendapatanPoin,
                        bonusTarget = bonusTarget,
                        potonganBon = potonganBonMinggu,
                        gajiBersih = gajiBersih,
                        perluVerifikasiCount = perluVerifikasiMinggu
                    )
                )
            }
        }

        // 7. RINGKASAN (aggregated per technician across full period, ignoring KOSONG weeks)
        val ringkasanItems = selectedTechs.map { tech ->
            val techGaji = gajiItems.filter { it.teknisiId == tech.id }
            val techKehadiran = kehadiranItems.filter { it.teknisiId == tech.id }
            val techKerjaan = kerjaanItems.filter { it.teknisiId == tech.id }
            val techBon = bonItems.filter { it.teknisiId == tech.id }
            val techBonDiambil = techBon.filter { it.tanggal in startMs..endMs }.sumOf { it.nominal }
            val techPotonganPeriode = techBon.sumOf { it.totalPotonganPeriode }
            val techSisaBon = techBon.sumOf { it.sisaBon }
            val techHariTerlambat = techKehadiran
                .filter { it.isLate || it.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true) }
                .map { it.dateKey }
                .toSet()
                .size
            val techHariPulangAwal = techKehadiran
                .filter { it.status.equals(com.example.domain.AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true) }
                .map { it.dateKey }
                .toSet()
                .size
            val techHariPerluVerifikasi = techKehadiran
                .filter { it.status.equals(com.example.domain.AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) }
                .map { it.dateKey }
                .toSet()
                .size
            val techPendapatanServis = techKerjaan
                .filter { EmployeePayrollCalculator.isCompletedStatus(it.status) }
                .sumOf { it.totalPrice }

            buildSummaryItem(
                teknisiId = tech.id,
                namaTeknisi = tech.name,
                techGaji = techGaji,
                totalKerjaanSelesai = techKerjaan.count { EmployeePayrollCalculator.isCompletedStatus(it.status) },
                totalKerjaanGaransi = techKerjaan.count { it.isWarrantyClaim },
                totalBonDiambil = techBonDiambil,
                totalPotonganBon = techPotonganPeriode,
                sisaBonAktif = techSisaBon,
                totalHariTerlambat = techHariTerlambat,
                totalPendapatanServis = techPendapatanServis,
                totalHariPulangAwal = techHariPulangAwal,
                totalHariPerluVerifikasi = techHariPerluVerifikasi
            )
        }

        return RecapUiState(
            selectedTechnicianId = teknisiId,
            fromMillis = startMs,
            toMillis = endMs,
            ringkasan = ringkasanItems,
            kehadiran = kehadiranItems,
            poin = poinItems,
            kerjaan = kerjaanItems,
            gaji = gajiItems,
            ijin = ijinItems,
            bon = bonItems
        )
    }

    /**
     * Pindahan rumus ringkasan poin teknisi dari kartu Bento poin teknisi lama.
     * Tidak memengaruhi perhitungan gaji/SnapshotPeriode.
     */
    fun computeTechnicianPointsSummary(
        repairs: List<RepairRecord>,
        pointAdjustments: List<PointAdjustment>,
        matchingTech: Technician?,
        payrollConfig: PayrollConfig,
        isFullMode: Boolean
    ): TechnicianPointsSummary {
        val completedRepairs = repairs.filter {
            it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL
        }
        val totalPoints = if (isFullMode) {
            val basePts = completedRepairs.sumOf { r ->
                EmployeePayrollCalculator.baseServicePoints(r, payrollConfig)
            }
            val adjPts = if (matchingTech != null) {
                pointAdjustments.filter { it.technicianId == matchingTech.id }.sumOf { it.deltaPoints }
            } else {
                val repairIds = repairs.map { it.id }.toSet()
                pointAdjustments.filter { it.repairId in repairIds }.sumOf { it.deltaPoints }
            }
            (basePts + adjPts).coerceAtLeast(0)
        } else {
            0
        }
        return TechnicianPointsSummary(
            totalPoints = totalPoints,
            completedCount = completedRepairs.size,
            commissionValue = totalPoints * payrollConfig.pointValue
        )
    }

    /**
     * Menggunakan snapshot poin pada servis (`awardedPoints`), tanpa membaca konfigurasi terbaru.
     * Servis klaim garansi selalu bernilai 0 poin.
     */
    private fun snapshotBasePoints(repair: RepairRecord): Int {
        if (repair.isWarrantyClaim) return 0
        val hasTech = (repair.technicianId != null && repair.technicianId > 0) || !repair.technicianName.isNullOrBlank()
        if (!hasTech) return 0
        if (repair.awardedPoints != null) return repair.awardedPoints.coerceAtLeast(0)
        if (repair.pointsReward != null && repair.pointsReward > 0) return repair.pointsReward
        return 0
    }

    /**
     * Hitung ulang HANYA satu pasangan (teknisiId, periode) di tab Gaji dan Ringkasan.
     */
    fun recalculatePayrollAndSummary(
        currentState: RecapUiState,
        teknisiId: Int,
        periode: String,
        updatedSnapshot: SnapshotPeriode?
    ): RecapUiState {
        val updatedGaji = currentState.gaji.map { item ->
            if (item.teknisiId == teknisiId && item.periode == periode) {
                if (updatedSnapshot != null) {
                    val tarif = updatedSnapshot.tarifHarian.coerceAtLeast(0.0)
                    val nilai = updatedSnapshot.nilaiPoin.coerceAtLeast(0.0)
                    val target = updatedSnapshot.targetPoin.coerceAtLeast(0)
                    val nominalBonus = updatedSnapshot.nominalBonus.coerceAtLeast(0.0)
                    val gajiPokok = item.hariHadir * tarif
                    val pendapatanPoin = item.totalPoin * nilai
                    val bonusTarget = if (target > 0 && item.totalPoin >= target) nominalBonus else 0.0
                    val gajiBersih = gajiPokok + pendapatanPoin + bonusTarget - item.potonganBon
                    item.copy(
                        snapshotId = updatedSnapshot.id,
                        snapshotStatus = SnapshotStatus.ADA,
                        hasSnapshot = true,
                        snapshotSource = "SNAPSHOT_PERIODE",
                        tarifHarian = tarif,
                        nilaiPoin = nilai,
                        targetPoin = target,
                        nominalBonus = nominalBonus,
                        gajiPokok = gajiPokok,
                        pendapatanPoin = pendapatanPoin,
                        bonusTarget = bonusTarget,
                        gajiBersih = gajiBersih
                    )
                } else {
                    item.copy(
                        snapshotId = null,
                        snapshotStatus = SnapshotStatus.KOSONG,
                        hasSnapshot = false,
                        snapshotSource = "KOSONG",
                        tarifHarian = null,
                        nilaiPoin = null,
                        targetPoin = null,
                        nominalBonus = null,
                        gajiPokok = null,
                        pendapatanPoin = null,
                        bonusTarget = null,
                        gajiBersih = null
                    )
                }
            } else {
                item
            }
        }

        val updatedTechGaji = updatedGaji.filter { it.teknisiId == teknisiId }
        val updatedRingkasan = currentState.ringkasan.map { summary ->
            if (summary.teknisiId == teknisiId) {
                buildSummaryItem(
                    teknisiId = summary.teknisiId,
                    namaTeknisi = summary.namaTeknisi,
                    techGaji = updatedTechGaji,
                    totalKerjaanSelesai = summary.totalKerjaanSelesai,
                    totalKerjaanGaransi = summary.totalKerjaanGaransi,
                    totalBonDiambil = summary.totalBonDiambil,
                    totalPotonganBon = summary.totalPotonganBon,
                    sisaBonAktif = summary.sisaBonAktif,
                    totalHariTerlambat = summary.totalHariTerlambat,
                    totalPendapatanServis = summary.totalPendapatanServis,
                    totalHariPulangAwal = summary.totalHariPulangAwal,
                    totalHariPerluVerifikasi = summary.totalHariPerluVerifikasi
                )
            } else {
                summary
            }
        }

        return currentState.copy(
            gaji = updatedGaji,
            ringkasan = updatedRingkasan
        )
    }

    /**
     * Hitung ulang HANYA satu teknisi dan satu periode setelah Admin memverifikasi absensi.
     */
    fun recalculateAttendanceForTechnicianPeriod(
        currentState: RecapUiState,
        teknisiId: Int,
        periode: String,
        updatedAttendance: EmployeeAttendance,
        lokasiCekForDay: List<LokasiCek>,
        currentSnapshot: SnapshotPeriode?,
        timeZone: TimeZone = TimeZone.getDefault()
    ): RecapUiState {
        val updatedKehadiran = currentState.kehadiran.map { item ->
            if (item.teknisiId == teknisiId && item.dateKey == updatedAttendance.dateKey) {
                item.copy(
                    attendanceId = updatedAttendance.id,
                    checkInAt = updatedAttendance.checkInAt,
                    checkOutAt = updatedAttendance.checkOutAt,
                    status = updatedAttendance.status,
                    isLate = updatedAttendance.isLate,
                    lateMinutes = updatedAttendance.lateMinutes,
                    isHadir = EmployeePayrollCalculator.isPresentStatus(updatedAttendance.status),
                    notes = updatedAttendance.notes,
                    sumber = updatedAttendance.sumber.ifBlank { "MANUAL" },
                    checkOutSource = updatedAttendance.checkOutSource,
                    lokasiCekList = lokasiCekForDay
                )
            } else {
                item
            }
        }

        val startDateKey = EmployeePayrollCalculator.dateKeyForMillis(currentState.fromMillis, timeZone)
        val endDateKey = EmployeePayrollCalculator.dateKeyForMillis(currentState.toMillis, timeZone)

        val updatedGaji = currentState.gaji.map { item ->
            if (item.teknisiId == teknisiId && item.periode == periode) {
                val weekBounds = EmployeePayrollCalculator.getWorkWeekBounds(item.weekStartMillis, timeZone)
                val weekDateKeysInRange = weekBounds.dateKeys.filter { it in startDateKey..endDateKey }
                val hadirKeys = updatedKehadiran
                    .filter { it.teknisiId == teknisiId && it.isHadir && it.dateKey in weekDateKeysInRange }
                    .map { it.dateKey }
                    .toSet()
                val hariHadir = hadirKeys.size
                val hariIjinDisetujui = currentState.ijin
                    .filter {
                        it.teknisiId == teknisiId &&
                            it.status == IjinStatus.DISETUJUI &&
                            it.dateKey in weekDateKeysInRange &&
                            it.dateKey !in hadirKeys
                    }
                    .map { it.dateKey }
                    .toSet()
                    .size
                val hariTidakMasuk = (weekDateKeysInRange.size - hariHadir).coerceAtLeast(0)
                val perluVerif = updatedKehadiran
                    .filter {
                        it.teknisiId == teknisiId &&
                            it.dateKey in weekDateKeysInRange &&
                            it.status.equals(com.example.domain.AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true)
                    }
                    .map { it.dateKey }
                    .toSet()
                    .size

                val hasSnap = currentSnapshot != null || item.snapshotStatus == SnapshotStatus.ADA
                val tarif = currentSnapshot?.tarifHarian?.coerceAtLeast(0.0) ?: item.tarifHarian
                val nilai = currentSnapshot?.nilaiPoin?.coerceAtLeast(0.0) ?: item.nilaiPoin
                val target = currentSnapshot?.targetPoin?.coerceAtLeast(0) ?: item.targetPoin
                val nominalBonus = currentSnapshot?.nominalBonus?.coerceAtLeast(0.0) ?: item.nominalBonus

                val gajiPokok = if (hasSnap && tarif != null) hariHadir * tarif else null
                val pendapatanPoin = if (hasSnap && nilai != null) item.totalPoin * nilai else null
                val bonusTarget = if (hasSnap && target != null && nominalBonus != null) {
                    if (target > 0 && item.totalPoin >= target) nominalBonus else 0.0
                } else null
                val gajiBersih = if (gajiPokok != null && pendapatanPoin != null && bonusTarget != null) {
                    gajiPokok + pendapatanPoin + bonusTarget - item.potonganBon
                } else null

                item.copy(
                    hariHadir = hariHadir,
                    hariIjinDisetujui = hariIjinDisetujui,
                    hariTidakMasuk = hariTidakMasuk,
                    gajiPokok = gajiPokok,
                    pendapatanPoin = pendapatanPoin,
                    bonusTarget = bonusTarget,
                    gajiBersih = gajiBersih,
                    perluVerifikasiCount = perluVerif
                )
            } else {
                item
            }
        }

        val techKehadiran = updatedKehadiran.filter { it.teknisiId == teknisiId }
        val techGaji = updatedGaji.filter { it.teknisiId == teknisiId }
        val techTerlambat = techKehadiran
            .filter { it.isLate || it.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true) }
            .map { it.dateKey }.toSet().size
        val techPulangAwal = techKehadiran
            .filter { it.status.equals(com.example.domain.AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true) }
            .map { it.dateKey }.toSet().size
        val techPerluVerif = techKehadiran
            .filter { it.status.equals(com.example.domain.AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) }
            .map { it.dateKey }.toSet().size

        val updatedRingkasan = currentState.ringkasan.map { summary ->
            if (summary.teknisiId == teknisiId) {
                buildSummaryItem(
                    teknisiId = summary.teknisiId,
                    namaTeknisi = summary.namaTeknisi,
                    techGaji = techGaji,
                    totalKerjaanSelesai = summary.totalKerjaanSelesai,
                    totalKerjaanGaransi = summary.totalKerjaanGaransi,
                    totalBonDiambil = summary.totalBonDiambil,
                    totalPotonganBon = summary.totalPotonganBon,
                    sisaBonAktif = summary.sisaBonAktif,
                    totalHariTerlambat = techTerlambat,
                    totalPendapatanServis = summary.totalPendapatanServis,
                    totalHariPulangAwal = techPulangAwal,
                    totalHariPerluVerifikasi = techPerluVerif
                )
            } else {
                summary
            }
        }

        return currentState.copy(
            kehadiran = updatedKehadiran,
            gaji = updatedGaji,
            ringkasan = updatedRingkasan
        )
    }

    private fun buildSummaryItem(
        teknisiId: Int,
        namaTeknisi: String,
        techGaji: List<RecapPayrollItem>,
        totalKerjaanSelesai: Int,
        totalKerjaanGaransi: Int,
        totalBonDiambil: Double,
        totalPotonganBon: Double,
        sisaBonAktif: Double,
        totalHariTerlambat: Int = 0,
        totalPendapatanServis: Double = 0.0,
        totalHariPulangAwal: Int = 0,
        totalHariPerluVerifikasi: Int = 0
    ): RecapSummaryItem {
        val validWeeks = techGaji.filter { it.snapshotStatus == SnapshotStatus.ADA }
        val missingCount = techGaji.size - validWeeks.size
        val hasValid = validWeeks.isNotEmpty()
        return RecapSummaryItem(
            teknisiId = teknisiId,
            namaTeknisi = namaTeknisi,
            totalHariHadir = techGaji.sumOf { it.hariHadir },
            totalHariIjinDisetujui = techGaji.sumOf { it.hariIjinDisetujui },
            totalHariTidakMasuk = techGaji.sumOf { it.hariTidakMasuk },
            totalKerjaanSelesai = totalKerjaanSelesai,
            totalKerjaanGaransi = totalKerjaanGaransi,
            totalPoin = techGaji.sumOf { it.totalPoin },
            totalBonDiambil = totalBonDiambil,
            totalPotonganBon = totalPotonganBon,
            sisaBonAktif = sisaBonAktif,
            totalGajiPokok = if (hasValid) validWeeks.sumOf { it.gajiPokok ?: 0.0 } else null,
            totalPendapatanPoin = if (hasValid) validWeeks.sumOf { it.pendapatanPoin ?: 0.0 } else null,
            totalBonus = if (hasValid) validWeeks.sumOf { it.bonusTarget ?: 0.0 } else null,
            totalGajiBersih = if (hasValid) validWeeks.sumOf { it.gajiBersih ?: 0.0 } else null,
            allWeeksHaveSnapshot = techGaji.isNotEmpty() && missingCount == 0,
            validWeeksCount = validWeeks.size,
            missingWeeksCount = missingCount,
            totalHariTerlambat = totalHariTerlambat,
            totalPendapatanServis = totalPendapatanServis,
            totalHariPulangAwal = totalHariPulangAwal,
            totalHariPerluVerifikasi = totalHariPerluVerifikasi
        )
    }

    /**
     * Snapshot dicari ketat berdasarkan (teknisiId, periode) di tabel snapshot_periode.
     * Tidak ada fallback otomatis ke WeeklyPayrollRecord maupun Technician.dailyRate.
     */
    private fun resolveSnapshot(
        periode: String,
        teknisiId: Int,
        snapshots: List<SnapshotPeriode>,
        @Suppress("UNUSED_PARAMETER") weeklyPayrolls: List<WeeklyPayrollRecord>
    ): ResolvedSnapshot {
        val exact = snapshots.firstOrNull { it.periode == periode && it.teknisiId == teknisiId }
        if (exact != null) {
            return ResolvedSnapshot(
                snapshotId = exact.id,
                status = SnapshotStatus.ADA,
                source = "SNAPSHOT_PERIODE",
                tarifHarian = exact.tarifHarian.coerceAtLeast(0.0),
                nilaiPoin = exact.nilaiPoin.coerceAtLeast(0.0),
                targetPoin = exact.targetPoin.coerceAtLeast(0),
                nominalBonus = exact.nominalBonus.coerceAtLeast(0.0)
            )
        }
        return ResolvedSnapshot(
            snapshotId = null,
            status = SnapshotStatus.KOSONG,
            source = "KOSONG",
            tarifHarian = null,
            nilaiPoin = null,
            targetPoin = null,
            nominalBonus = null
        )
    }

    private fun filterTechnicians(technicians: List<Technician>, teknisiId: String?): List<Technician> {
        val clean = teknisiId?.trim().orEmpty()
        if (clean.isEmpty()) return technicians
        val parsedId = clean.toIntOrNull()
        if (parsedId != null) {
            return technicians.filter { it.id == parsedId }
        }
        return technicians.filter {
            it.userEmail.trim().equals(clean, ignoreCase = true) ||
                it.name.trim().equals(clean, ignoreCase = true)
        }
    }

    private fun resolveTechnicianId(
        rawId: Int,
        rawName: String,
        technicians: List<Technician>
    ): Int? {
        if (rawId > 0 && technicians.any { it.id == rawId }) return rawId
        val cleanName = rawName.trim()
        if (cleanName.isNotEmpty()) {
            technicians.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }?.let { return it.id }
        }
        return null
    }

    private fun collectWorkWeeks(
        startMs: Long,
        endMs: Long,
        timeZone: TimeZone
    ): List<WorkWeekBounds> {
        val result = mutableListOf<WorkWeekBounds>()
        val seen = mutableSetOf<String>()
        var current = EmployeePayrollCalculator.getWorkWeekBounds(startMs, timeZone)
        val lastWeek = EmployeePayrollCalculator.getWorkWeekBounds(endMs, timeZone)
        var guard = 0
        while (guard++ < 520) {
            if (seen.add(current.weekCode)) {
                result.add(current)
            }
            if (current.weekCode == lastWeek.weekCode || current.weekStartMillis > endMs) break
            current = EmployeePayrollCalculator.shiftWorkWeek(current.weekStartMillis, 1, timeZone)
        }
        return result
    }

    private fun expandDateKeys(startDateKey: String, endDateKey: String, timeZone: TimeZone): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
        val startDate = runCatching { sdf.parse(startDateKey) }.getOrNull() ?: return emptyList()
        val endDate = runCatching { sdf.parse(endDateKey) }.getOrNull() ?: return emptyList()
        val cal = Calendar.getInstance(timeZone, Locale.US).apply { time = startDate }
        val result = mutableListOf<String>()
        var guard = 0
        while (!cal.time.after(endDate) && guard++ < 3660) {
            result.add(sdf.format(cal.time))
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return result
    }

    private fun millisForDateKey(dateKey: String, timeZone: TimeZone): Long {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
        return runCatching { sdf.parse(dateKey)?.time ?: 0L }.getOrDefault(0L)
    }
}

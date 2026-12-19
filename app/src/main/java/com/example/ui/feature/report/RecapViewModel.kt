package com.example.ui.feature.report

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AuditLog
import com.example.data.Bon
import com.example.data.BonPotongan
import com.example.data.Ijin
import com.example.data.IjinStatus
import com.example.data.RecapAttendanceItem
import com.example.data.RecapIjinItem
import com.example.data.RecapRepository
import com.example.data.RecapUiState
import com.example.data.SnapshotPeriode
import com.example.data.SnapshotPeriodeRevision
import com.example.data.Technician
import com.example.data.sync.FirestoreSyncManager
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class RecapViewModel @JvmOverloads constructor(
    application: Application,
    private val timeZone: TimeZone = TimeZone.getDefault()
) : AndroidViewModel(application) {

    private val appDao = AppDatabase.getDatabase(application).appDao()
    private val recapRepository = RecapRepository(appDao, timeZone)
    private val syncManager = FirestoreSyncManager.getInstance(application)

    private val initialBounds = EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis(), timeZone)

    private val _selectedTechnicianId = MutableStateFlow<String?>(null)
    val selectedTechnicianId: StateFlow<String?> = _selectedTechnicianId.asStateFlow()

    private val _selectedPeriod = MutableStateFlow(RecapPeriodPreset.THIS_WEEK)
    val selectedPeriod: StateFlow<RecapPeriodPreset> = _selectedPeriod.asStateFlow()

    private val _fromMillis = MutableStateFlow(initialBounds.weekStartMillis)
    val fromMillis: StateFlow<Long> = _fromMillis.asStateFlow()

    private val _toMillis = MutableStateFlow(initialBounds.weekEndMillis)
    val toMillis: StateFlow<Long> = _toMillis.asStateFlow()

    private val _technicians = MutableStateFlow<List<Technician>>(emptyList())
    val technicians: StateFlow<List<Technician>> = _technicians.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _recapState = MutableStateFlow(
        RecapUiState(
            selectedTechnicianId = null,
            fromMillis = initialBounds.weekStartMillis,
            toMillis = initialBounds.weekEndMillis
        )
    )
    val recapState: StateFlow<RecapUiState> = _recapState.asStateFlow()

    private val _defaultTargetPoints = MutableStateFlow(EmployeePayrollCalculator.DEFAULT_TARGET_POINTS)
    val defaultTargetPoints: StateFlow<Int> = _defaultTargetPoints.asStateFlow()

    init {
        viewModelScope.launch {
            appDao.getAllTechnicians().collect { list ->
                _technicians.value = list
            }
        }
        viewModelScope.launch {
            appDao.getPayrollConfig().collect { cfg ->
                if (cfg != null) {
                    _defaultTargetPoints.value = cfg.targetPoints.coerceAtLeast(0)
                }
            }
        }
        refresh()
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    fun selectTechnician(teknisiId: String?) {
        _selectedTechnicianId.value = teknisiId?.takeIf { it.isNotBlank() }
        refresh()
    }

    fun selectPeriodPreset(preset: RecapPeriodPreset) {
        val (start, end) = computePresetRange(preset, timeZone)
        _selectedPeriod.value = preset
        _fromMillis.value = start
        _toMillis.value = end
        refresh()
    }

    fun setCustomDateRange(from: Long, to: Long) {
        _selectedPeriod.value = RecapPeriodPreset.CUSTOM
        _fromMillis.value = minOf(from, to)
        _toMillis.value = maxOf(from, to)
        refresh()
    }

    fun refresh() {
        val techId = _selectedTechnicianId.value
        val from = _fromMillis.value
        val to = _toMillis.value
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val result = withContext(Dispatchers.IO) {
                    recapRepository.getRecap(techId, from, to)
                }
                _recapState.value = result
            } catch (e: Exception) {
                _errorMessage.value = "Gagal memuat rekap: ${e.localizedMessage ?: "Terjadi kesalahan"}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun updateIjinStatus(
        item: RecapIjinItem,
        newStatus: IjinStatus,
        isAdmin: Boolean,
        reviewedBy: String = "Admin"
    ) {
        if (!isAdmin) {
            _errorMessage.value = "Hanya Admin yang dapat menyetujui atau menolak ijin."
            return
        }
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val now = System.currentTimeMillis()
                withContext(Dispatchers.IO) {
                    if (item.source == "IJIN") {
                        val existing = appDao.getAllIjinList().firstOrNull { it.id == item.id }
                        val updated = (existing ?: Ijin(
                            id = item.id,
                            teknisiId = item.teknisiId,
                            tanggal = item.tanggal,
                            alasan = item.alasan,
                            status = newStatus,
                            updatedAt = now
                        )).copy(status = newStatus, updatedAt = now)
                        recapRepository.saveIjin(updated)
                        val tech = appDao.getTechnicianById(updated.teknisiId)
                        syncManager.pushIjin(updated, tech)
                    } else {
                        val existingReq = appDao.getAllEmployeeRequestsList().firstOrNull { it.id == item.id }
                            ?: throw IllegalStateException("Pengajuan ijin tidak ditemukan.")
                        val mappedStatus = when (newStatus) {
                            IjinStatus.DISETUJUI -> EmployeePayrollCalculator.REQUEST_STATUS_APPROVED
                            IjinStatus.DITOLAK -> EmployeePayrollCalculator.REQUEST_STATUS_REJECTED
                            IjinStatus.DIAJUKAN -> EmployeePayrollCalculator.REQUEST_STATUS_PENDING
                        }
                        val updatedReq = existingReq.copy(
                            status = mappedStatus,
                            isPaidLeave = false,
                            reviewedBy = reviewedBy,
                            reviewedAt = now,
                            updatedAt = now
                        )
                        appDao.insertEmployeeRequest(updatedReq)
                        syncManager.pushEmployeeRequest(updatedReq)
                    }
                }
                _actionMessage.value = when (newStatus) {
                    IjinStatus.DISETUJUI -> "Ijin ${item.namaTeknisi} disetujui. Kehadiran diperbarui."
                    IjinStatus.DITOLAK -> "Ijin ${item.namaTeknisi} ditolak. Kehadiran diperbarui."
                    IjinStatus.DIAJUKAN -> "Status ijin diperbarui."
                }
                refresh()
            } catch (e: Exception) {
                _errorMessage.value = "Gagal memperbarui status ijin: ${e.localizedMessage ?: "Terjadi kesalahan"}"
            }
        }
    }

    fun addBon(
        teknisiId: Int,
        nominal: Double,
        keterangan: String,
        isAdmin: Boolean
    ) {
        if (!isAdmin) {
            _errorMessage.value = "Hanya Admin yang dapat menambahkan bon."
            return
        }
        if (nominal <= 0.0) {
            _errorMessage.value = "Nominal bon harus lebih dari 0."
            return
        }
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val now = System.currentTimeMillis()
                withContext(Dispatchers.IO) {
                    val newBon = Bon(
                        id = 0,
                        teknisiId = teknisiId,
                        tanggal = now,
                        nominal = nominal,
                        keterangan = keterangan.trim(),
                        updatedAt = now
                    )
                    val insertedId = recapRepository.saveBon(newBon).toInt()
                    val savedBon = newBon.copy(id = insertedId)
                    val tech = appDao.getTechnicianById(teknisiId)
                    syncManager.pushBon(savedBon, tech)
                }
                _actionMessage.value = "Bon berhasil ditambahkan dan disinkronkan."
                refresh()
            } catch (e: Exception) {
                _errorMessage.value = "Gagal menyimpan bon: ${e.localizedMessage ?: "Terjadi kesalahan"}"
            }
        }
    }

    fun addBonPotongan(
        bonId: Int,
        nominal: Double,
        isAdmin: Boolean
    ) {
        if (!isAdmin) {
            _errorMessage.value = "Hanya Admin yang dapat mencatat potongan bon."
            return
        }
        if (bonId <= 0 || nominal <= 0.0) {
            _errorMessage.value = "Pilih bon aktif dan masukkan nominal lebih dari 0."
            return
        }
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val now = System.currentTimeMillis()
                withContext(Dispatchers.IO) {
                    val bon = recapRepository.getBonById(bonId)
                        ?: throw IllegalStateException("Data bon tidak ditemukan.")
                    val existingTotal = appDao.getAllBonPotonganList()
                        .filter { it.bonId == bonId }
                        .sumOf { it.nominal.coerceAtLeast(0.0) }
                    val sisa = (bon.nominal - existingTotal).coerceAtLeast(0.0)
                    if (nominal > sisa + 0.01) {
                        throw IllegalArgumentException("Nominal potongan melebihi sisa bon.")
                    }
                    val potongan = BonPotongan(
                        id = 0,
                        bonId = bonId,
                        tanggal = now,
                        nominal = nominal,
                        updatedAt = now
                    )
                    val insertedId = recapRepository.saveBonPotongan(potongan).toInt()
                    val saved = potongan.copy(id = insertedId)
                    val tech = appDao.getTechnicianById(bon.teknisiId)
                    syncManager.pushBonPotongan(saved, bon, tech)
                }
                _actionMessage.value = "Potongan bon berhasil dicatat dan disinkronkan."
                refresh()
            } catch (e: Exception) {
                _errorMessage.value = "Gagal mencatat potongan: ${e.localizedMessage ?: "Terjadi kesalahan"}"
            }
        }
    }

    fun isPastWeek(weekEndMillis: Long): Boolean {
        val currentBounds = EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis(), timeZone)
        return weekEndMillis < currentBounds.weekStartMillis
    }

    suspend fun getSuggestedSnapshotForTechnician(teknisiId: Int): SnapshotPeriode? {
        return withContext(Dispatchers.IO) {
            recapRepository.getLatestSnapshotForTechnician(teknisiId)
        }
    }

    suspend fun getSnapshotRevisions(periode: String, teknisiId: Int): List<SnapshotPeriodeRevision> {
        return withContext(Dispatchers.IO) {
            recapRepository.getSnapshotPeriodeRevisionsFor(periode, teknisiId)
        }
    }

    fun saveSnapshotTarif(
        teknisiId: Int,
        namaTeknisi: String,
        periode: String,
        tarifHarian: Double,
        nilaiPoin: Double,
        targetPoin: Int,
        nominalBonus: Double,
        isAdmin: Boolean,
        changedBy: String
    ) {
        if (!isAdmin) {
            _errorMessage.value = "Hanya Admin yang dapat menetapkan atau merevisi tarif."
            return
        }
        if (tarifHarian < 0.0 || nilaiPoin < 0.0 || targetPoin < 0 || nominalBonus < 0.0) {
            _errorMessage.value = "Nilai tarif, poin, target, dan bonus tidak boleh negatif."
            return
        }
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val now = System.currentTimeMillis()
                val actor = changedBy.trim().ifBlank { "Admin" }
                val isRevision = withContext(Dispatchers.IO) {
                    val existing = recapRepository.getSnapshotPeriode(periode, teknisiId)
                    val toSave = SnapshotPeriode(
                        id = existing?.id ?: 0,
                        periode = periode,
                        teknisiId = teknisiId,
                        tarifHarian = tarifHarian,
                        nilaiPoin = nilaiPoin,
                        targetPoin = targetPoin,
                        nominalBonus = nominalBonus,
                        updatedAt = now
                    )
                    val savedRowId = recapRepository.saveSnapshotPeriode(toSave).toInt()
                    val persisted = recapRepository.getSnapshotPeriode(periode, teknisiId)
                        ?: toSave.copy(id = savedRowId)

                    val revision = SnapshotPeriodeRevision(
                        id = 0,
                        snapshotId = persisted.id,
                        periode = periode,
                        teknisiId = teknisiId,
                        oldTarifHarian = existing?.tarifHarian,
                        oldNilaiPoin = existing?.nilaiPoin,
                        oldTargetPoin = existing?.targetPoin,
                        oldNominalBonus = existing?.nominalBonus,
                        newTarifHarian = persisted.tarifHarian,
                        newNilaiPoin = persisted.nilaiPoin,
                        newTargetPoin = persisted.targetPoin,
                        newNominalBonus = persisted.nominalBonus,
                        waktu = now,
                        diubahOleh = actor
                    )
                    val revRowId = recapRepository.saveSnapshotPeriodeRevision(revision).toInt()
                    val savedRevision = revision.copy(id = revRowId)

                    val tech = appDao.getTechnicianById(teknisiId)
                    syncManager.pushSnapshotPeriode(persisted, tech)
                    syncManager.pushSnapshotPeriodeRevision(savedRevision, tech)

                    existing != null
                }

                // Hitung ulang HANYA periode dan teknisi ini agar Ringkasan & Gaji langsung berubah
                val recalculated = withContext(Dispatchers.IO) {
                    recapRepository.recalculateForTechnicianPeriod(
                        currentState = _recapState.value,
                        teknisiId = teknisiId,
                        periode = periode
                    )
                }
                _recapState.value = recalculated
                _actionMessage.value = if (isRevision) {
                    "Tarif $namaTeknisi periode $periode direvisi dan disinkronkan."
                } else {
                    "Tarif $namaTeknisi periode $periode ditetapkan dan disinkronkan."
                }
            } catch (e: Exception) {
                _errorMessage.value = "Gagal menyimpan tarif: ${e.localizedMessage ?: "Terjadi kesalahan"}"
            }
        }
    }

    fun verifyAttendance(
        item: RecapAttendanceItem,
        newStatus: String,
        checkOutHour: Int?,
        checkOutMinute: Int?,
        note: String,
        isAdmin: Boolean,
        verifiedBy: String
    ) {
        if (!isAdmin) {
            _errorMessage.value = "Hanya Admin yang dapat memverifikasi absensi."
            return
        }
        val cleanNote = note.trim()
        if (cleanNote.isEmpty()) {
            _errorMessage.value = "Catatan verifikasi wajib diisi."
            return
        }
        val allowedStatuses = setOf(
            EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT,
            AutoAttendanceRules.STATUS_EARLY_CHECKOUT,
            EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA
        )
        val normalizedStatus = newStatus.trim().uppercase(Locale.ROOT)
        if (normalizedStatus !in allowedStatuses) {
            _errorMessage.value = "Status verifikasi tidak valid."
            return
        }
        if ((checkOutHour != null) != (checkOutMinute != null)) {
            _errorMessage.value = "Isi jam dan menit pulang secara lengkap."
            return
        }
        if (checkOutHour != null && checkOutMinute != null && (checkOutHour !in 0..23 || checkOutMinute !in 0..59)) {
            _errorMessage.value = "Jam pulang tidak valid (00:00 – 23:59)."
            return
        }

        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val now = System.currentTimeMillis()
                val actor = verifiedBy.trim().ifBlank { "Admin" }
                val updatedRecord = withContext(Dispatchers.IO) {
                    val existing = appDao.getAllEmployeeAttendancesList()
                        .firstOrNull {
                            it.id == item.attendanceId ||
                                (it.technicianId == item.teknisiId && it.dateKey == item.dateKey)
                        } ?: throw IllegalStateException("Data absensi tidak ditemukan.")

                    val newCheckOutAt: Long? = if (checkOutHour != null && checkOutMinute != null) {
                        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
                        val baseDate = runCatching { sdf.parse(existing.dateKey) }.getOrNull()
                            ?: Date(existing.checkInAt)
                        Calendar.getInstance(timeZone).apply {
                            time = baseDate
                            set(Calendar.HOUR_OF_DAY, checkOutHour)
                            set(Calendar.MINUTE, checkOutMinute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                    } else if (normalizedStatus == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA) {
                        null
                    } else {
                        existing.checkOutAt
                    }

                    val timeFmt = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).apply {
                        this.timeZone = timeZone
                    }
                    val verifNote = "Diverifikasi oleh $actor (${timeFmt.format(Date(now))}): $cleanNote"
                    val mergedNotes = if (existing.notes.isBlank()) {
                        verifNote
                    } else {
                        "${existing.notes.trim()}; $verifNote"
                    }

                    val effectiveStatus = if (
                        normalizedStatus == EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT && existing.isLate
                    ) {
                        EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE
                    } else {
                        normalizedStatus
                    }

                    val updated = existing.copy(
                        checkOutAt = newCheckOutAt,
                        status = effectiveStatus,
                        isLate = if (normalizedStatus == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA) false else existing.isLate,
                        lateMinutes = if (normalizedStatus == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA) 0 else existing.lateMinutes,
                        checkOutSource = AutoAttendanceRules.SOURCE_MANUAL,
                        notes = mergedNotes,
                        updatedAt = now
                    )
                    appDao.upsertAttendance(updated)
                    syncManager.pushEmployeeAttendance(updated)

                    val jamPulangLog = newCheckOutAt?.let {
                        SimpleDateFormat("HH:mm", Locale("id", "ID")).apply { this.timeZone = timeZone }.format(Date(it))
                    } ?: "—"
                    appDao.insertAuditLog(
                        AuditLog(
                            action = "VERIFIKASI_ABSENSI",
                            details = "Verifikasi absensi ${existing.technicianName} (${existing.dateKey}): status $effectiveStatus, pulang $jamPulangLog, catatan: $cleanNote",
                            performedBy = actor,
                            timestamp = now
                        )
                    )
                    updated
                }

                val recalculated = withContext(Dispatchers.IO) {
                    recapRepository.recalculateAfterAttendanceVerification(
                        currentState = _recapState.value,
                        teknisiId = item.teknisiId,
                        periode = item.weekCode,
                        updatedAttendance = updatedRecord
                    )
                }
                _recapState.value = recalculated
                _actionMessage.value = "Absensi ${item.namaTeknisi} (${item.dateKey}) berhasil diverifikasi dan dihitung ulang."
            } catch (e: Exception) {
                _errorMessage.value = "Gagal memverifikasi absensi: ${e.localizedMessage ?: "Terjadi kesalahan"}"
            }
        }
    }

    private fun computePresetRange(preset: RecapPeriodPreset, tz: TimeZone): Pair<Long, Long> {
        val now = System.currentTimeMillis()
        return when (preset) {
            RecapPeriodPreset.THIS_WEEK -> {
                val b = EmployeePayrollCalculator.getWorkWeekBounds(now, tz)
                b.weekStartMillis to b.weekEndMillis
            }
            RecapPeriodPreset.LAST_WEEK -> {
                val thisWeek = EmployeePayrollCalculator.getWorkWeekBounds(now, tz)
                val lastWeek = EmployeePayrollCalculator.shiftWorkWeek(thisWeek.weekStartMillis, -1, tz)
                lastWeek.weekStartMillis to lastWeek.weekEndMillis
            }
            RecapPeriodPreset.THIS_MONTH -> {
                val start = Calendar.getInstance(tz).apply {
                    timeInMillis = now
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val end = Calendar.getInstance(tz).apply {
                    timeInMillis = start
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }.timeInMillis
                start to end
            }
            RecapPeriodPreset.CUSTOM -> _fromMillis.value to _toMillis.value
        }
    }
}

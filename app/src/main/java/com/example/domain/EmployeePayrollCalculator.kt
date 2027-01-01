package com.example.domain

import com.example.data.EmployeeRequest
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.WeeklyPayrollRecord
import com.example.domain.model.RepairStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class WorkWeekBounds(
    val weekCode: String,
    val mondayDateKey: String,
    val saturdayDateKey: String,
    val weekStartMillis: Long,
    val weekEndMillis: Long,
    val dateKeys: List<String>
)

enum class PayrollMode { OWNER, BASE_ONLY, FULL }

data class PayrollCalculationInput(
    val dailyRate: Double,
    val presentDays: Int,
    val paidLeaveDays: Int,
    val totalPoints: Int,
    val pointValue: Double,
    val targetPoints: Int,
    val targetBonusAmount: Double,
    val kasbonRemainingBalance: Double = 0.0,
    val configuredWeeklyKasbonDeduction: Double = 0.0,
    val mode: PayrollMode = PayrollMode.FULL
)

data class PayrollCalculationResult(
    val baseSalary: Double,
    val pointBonus: Double,
    val targetBonus: Double,
    val grossPay: Double,
    val kasbonDeduction: Double,
    val totalPay: Double,
    val remainingKasbonAfter: Double
)

data class PointTransitionResult(
    val completedAt: Long?,
    val awardedPoints: Int?,
    val pointsAwardedAt: Long?
)

data class WeeklyPointsBreakdown(
    val repairPoints: Int,
    val adjustmentDelta: Int,
    val totalPoints: Int,
    val completedServicesCount: Int
)

object EmployeePayrollCalculator {
    const val DEFAULT_WORK_START_HOUR = 9
    const val DEFAULT_WORK_START_MINUTE = 0
    const val DEFAULT_TOLERANCE_MINUTES = 15
    const val DEFAULT_POINT_VALUE = 2000.0
    const val DEFAULT_TARGET_POINTS = 50
    const val DEFAULT_TARGET_BONUS = 50000.0
    const val DEFAULT_POINTS_LOW = 10
    const val DEFAULT_POINTS_MEDIUM = 25
    const val DEFAULT_POINTS_HIGH = 50

    const val STATUS_ATTENDANCE_PRESENT = "HADIR"
    const val STATUS_ATTENDANCE_LATE = "TERLAMBAT"
    const val STATUS_ATTENDANCE_IZIN = "IZIN"
    const val STATUS_ATTENDANCE_ALPHA = "ALPHA"

    const val REQUEST_TYPE_LEAVE = "IZIN"
    const val REQUEST_TYPE_KASBON = "KASBON"
    const val REQUEST_TYPE_ATTENDANCE_CORRECTION = "KOREKSI_ABSEN"
    const val REQUEST_TYPE_POINT_CORRECTION = "KOREKSI_POIN"

    const val LEAVE_SUBTYPE_IZIN = "Izin"
    const val LEAVE_SUBTYPE_SAKIT = "Sakit"

    const val REQUEST_STATUS_PENDING = "PENDING"
    const val REQUEST_STATUS_APPROVED = "APPROVED"
    const val REQUEST_STATUS_REJECTED = "REJECTED"
    const val REQUEST_STATUS_PAID_OFF = "PAID_OFF"

    const val PAYROLL_STATUS_CLOSED = "TERTUTUP"
    const val PAYROLL_STATUS_PAID = "DIBAYAR"

    fun isPresentStatus(status: String): Boolean =
        status.equals(STATUS_ATTENDANCE_PRESENT, ignoreCase = true) ||
            status.equals(STATUS_ATTENDANCE_LATE, ignoreCase = true)

    fun payrollModeForRole(role: String?): PayrollMode {
        return when (role?.trim()?.lowercase(Locale.ROOT)) {
            "admin" -> PayrollMode.OWNER
            "kasir" -> PayrollMode.BASE_ONLY
            "teknisi" -> PayrollMode.FULL
            else -> PayrollMode.FULL
        }
    }

    fun payrollModeFor(tech: com.example.data.Technician, users: List<com.example.data.User>): PayrollMode {
        val email = tech.userEmail.trim()
        if (email.isBlank()) return PayrollMode.FULL
        val matched = users.firstOrNull { it.username.trim().equals(email, ignoreCase = true) }
            ?: return PayrollMode.FULL
        return payrollModeForRole(matched.role)
    }

    fun matchedUserForTechnician(
        tech: com.example.data.Technician,
        users: List<com.example.data.User>
    ): com.example.data.User? {
        val email = tech.userEmail.trim()
        if (email.isNotBlank()) {
            users.firstOrNull { it.username.trim().equals(email, ignoreCase = true) }?.let { return it }
        }
        val cleanName = tech.name.trim()
        if (cleanName.isNotBlank() && email.isBlank()) {
            users.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun isFullModeTechnician(
        tech: com.example.data.Technician,
        users: List<com.example.data.User>
    ): Boolean {
        val matched = matchedUserForTechnician(tech, users) ?: return true
        return payrollModeForRole(matched.role) == PayrollMode.FULL
    }

    /**
     * Daftar pekerja yang boleh dipilih di "Dikerjakan oleh":
     * - Teknisi dengan mode FULL (role Teknisi atau tanpa akun)
     * - Akun Admin (pemilik) yang aktif
     * Tidak menampilkan Kasir (BASE_ONLY) maupun akun nonaktif.
     */
    fun eligibleRepairWorkers(
        technicians: List<com.example.data.Technician>,
        users: List<com.example.data.User>
    ): List<Pair<Int?, String>> {
        val seen = linkedMapOf<String, Pair<Int?, String>>()
        technicians.forEach { tech ->
            val cleanName = tech.name.trim()
            if (cleanName.isNotEmpty()) {
                val matchedUser = matchedUserForTechnician(tech, users)
                val mode = if (matchedUser != null) payrollModeForRole(matchedUser.role) else PayrollMode.FULL
                val userIsActive = matchedUser?.isActive ?: true
                if (userIsActive && (mode == PayrollMode.FULL || mode == PayrollMode.OWNER)) {
                    seen.putIfAbsent(cleanName.lowercase(Locale.ROOT), tech.id to cleanName)
                }
            }
        }
        users.filter { it.isActive }.forEach { user ->
            val mode = payrollModeForRole(user.role)
            if (mode == PayrollMode.FULL || mode == PayrollMode.OWNER) {
                val cleanName = user.name.trim()
                if (cleanName.isNotEmpty()) {
                    val linkedTech = technicians.firstOrNull { t ->
                        (t.userEmail.isNotBlank() && t.userEmail.trim().equals(user.username.trim(), ignoreCase = true)) ||
                            t.name.trim().equals(cleanName, ignoreCase = true)
                    }
                    seen.putIfAbsent(cleanName.lowercase(Locale.ROOT), linkedTech?.id to cleanName)
                }
            }
        }
        return seen.values.toList()
    }

    data class FullModeWorkerMatch(
        val key: String,
        val displayName: String,
        val technicianId: Int?
    )

    /**
     * Memetakan servis ke pekerja mode FULL untuk keperluan statistik poin & peringkat.
     * Pemilik (Admin/OWNER), Kasir (BASE_ONLY), serta servis tanpa teknisi mengembalikan null.
     */
    fun resolveFullModeWorkerForRepair(
        repair: RepairRecord,
        technicians: List<com.example.data.Technician>,
        users: List<com.example.data.User>
    ): FullModeWorkerMatch? {
        val techById = repair.technicianId?.takeIf { it > 0 }?.let { id ->
            technicians.firstOrNull { it.id == id }
        }
        if (techById != null) {
            if (!isFullModeTechnician(techById, users)) return null
            val display = techById.name.trim().ifBlank { repair.technicianName?.trim().orEmpty() }
            if (display.isBlank()) return null
            return FullModeWorkerMatch(
                key = "id_${techById.id}",
                displayName = display,
                technicianId = techById.id
            )
        }

        val cleanName = repair.technicianName?.trim().orEmpty()
        if (cleanName.isBlank()) return null

        val techByName = technicians.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }
        if (techByName != null) {
            if (!isFullModeTechnician(techByName, users)) return null
            return FullModeWorkerMatch(
                key = "id_${techByName.id}",
                displayName = techByName.name.trim(),
                technicianId = techByName.id
            )
        }

        val userByName = users.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }
        if (userByName != null && payrollModeForRole(userByName.role) != PayrollMode.FULL) {
            return null
        }

        return FullModeWorkerMatch(
            key = "name_${cleanName.lowercase(Locale.ROOT)}",
            displayName = cleanName,
            technicianId = null
        )
    }

    fun findBestFullModeTechnicianName(
        repairs: List<RepairRecord>,
        technicians: List<com.example.data.Technician>,
        users: List<com.example.data.User>
    ): String? {
        data class Tally(val displayName: String, val count: Int)
        val counts = linkedMapOf<String, Tally>()
        repairs
            .filter { isCompletedStatus(it.status) }
            .forEach { repair ->
                val match = resolveFullModeWorkerForRepair(repair, technicians, users) ?: return@forEach
                val prev = counts[match.key]
                counts[match.key] = Tally(
                    displayName = prev?.displayName ?: match.displayName,
                    count = (prev?.count ?: 0) + 1
                )
            }
        return counts.values.maxByOrNull { it.count }?.displayName
    }

    fun sanitizeRepairForTechnician(repair: RepairRecord): RepairRecord {
        val scrubbedParts = try {
            val rawArr = org.json.JSONArray(repair.usedPartsJson)
            val safeArr = org.json.JSONArray()
            for (i in 0 until rawArr.length()) {
                val obj = rawArr.getJSONObject(i)
                safeArr.put(
                    org.json.JSONObject().apply {
                        if (obj.has("partId")) put("partId", obj.optInt("partId", 0))
                        put("name", obj.optString("name", ""))
                        put("qty", obj.optInt("qty", 1))
                    }
                )
            }
            safeArr.toString()
        } catch (_: Exception) {
            "[]"
        }
        return repair.copy(
            serviceFee = 0.0,
            totalPrice = 0.0,
            estimatedCost = null,
            downPayment = null,
            usedPartsJson = scrubbedParts
        )
    }

    fun sanitizeSparePartForNonFinancial(part: com.example.data.SparePart, hideSellPrice: Boolean = false): com.example.data.SparePart =
        part.copy(
            costPrice = 0.0,
            sellPrice = if (hideSellPrice) 0.0 else part.sellPrice
        )

    fun dateKeyForMillis(
        timeMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        return sdf.format(Date(timeMillis))
    }

    fun getWorkWeekBounds(
        timeMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): WorkWeekBounds {
        val cal = Calendar.getInstance(timeZone, Locale.US).apply {
            this.timeInMillis = timeMillis
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val daysBackToMonday = when (dayOfWeek) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            Calendar.SUNDAY -> 6
            else -> 0
        }
        cal.add(Calendar.DAY_OF_MONTH, -daysBackToMonday)
        val mondayMillis = cal.timeInMillis

        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        val dateKeys = mutableListOf<String>()
        val iterCal = (cal.clone() as Calendar)
        for (i in 0 until 6) {
            dateKeys.add(sdf.format(Date(iterCal.timeInMillis)))
            if (i < 5) iterCal.add(Calendar.DAY_OF_MONTH, 1)
        }
        iterCal.set(Calendar.HOUR_OF_DAY, 23)
        iterCal.set(Calendar.MINUTE, 59)
        iterCal.set(Calendar.SECOND, 59)
        iterCal.set(Calendar.MILLISECOND, 999)
        val saturdayEndMillis = iterCal.timeInMillis

        val mondayKey = dateKeys.first()
        val saturdayKey = dateKeys.last()
        return WorkWeekBounds(
            weekCode = "W-$mondayKey",
            mondayDateKey = mondayKey,
            saturdayDateKey = saturdayKey,
            weekStartMillis = mondayMillis,
            weekEndMillis = saturdayEndMillis,
            dateKeys = dateKeys
        )
    }

    fun shiftWorkWeek(
        currentWeekStartMillis: Long,
        deltaWeeks: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): WorkWeekBounds {
        val cal = Calendar.getInstance(timeZone, Locale.US).apply {
            timeInMillis = currentWeekStartMillis
            add(Calendar.DAY_OF_MONTH, deltaWeeks * 7)
        }
        return getWorkWeekBounds(cal.timeInMillis, timeZone)
    }

    fun identityKey(email: String?, fallbackName: String): String {
        val cleanEmail = email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val raw = if (cleanEmail.isNotBlank() && cleanEmail.contains("@")) {
            cleanEmail
        } else {
            "name_${fallbackName.trim().lowercase(Locale.ROOT).replace("\\s+".toRegex(), "_")}"
        }
        return raw.replace(Regex("[^a-zA-Z0-9._@-]"), "_").ifBlank { "emp_unknown" }
    }

    fun buildAttendanceCode(identityKey: String, dateKey: String): String =
        "ATT_${identityKey}_$dateKey"

    fun buildPayrollCode(weekCode: String, identityKey: String): String =
        "PAY_${weekCode}_$identityKey"

    /**
     * Terlambat = absen SETELAH jam masuk + toleransi menit.
     * Tepat di batas toleransi tidak dianggap terlambat.
     */
    fun calculateLateStatus(
        checkInMillis: Long,
        workStartHour: Int,
        workStartMinute: Int,
        toleranceMinutes: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Boolean, Int> {
        val cal = Calendar.getInstance(timeZone, Locale.US).apply {
            timeInMillis = checkInMillis
        }
        val checkInMinuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val startMinuteOfDay = workStartHour.coerceIn(0, 23) * 60 + workStartMinute.coerceIn(0, 59)
        val cutoffMinuteOfDay = startMinuteOfDay + toleranceMinutes.coerceAtLeast(0)
        val isLate = checkInMinuteOfDay > cutoffMinuteOfDay
        val lateMinutes = if (isLate) (checkInMinuteOfDay - startMinuteOfDay).coerceAtLeast(1) else 0
        return isLate to lateMinutes
    }

    fun catalogPointsForJenis(
        jenisServis: String?,
        pointCatalog: List<com.example.data.PointCatalog>
    ): Int {
        val clean = jenisServis?.trim().orEmpty()
        if (clean.isEmpty()) return 0
        val matched = pointCatalog.firstOrNull {
            it.aktif && it.jenisServis.trim().equals(clean, ignoreCase = true)
        } ?: return 0
        return matched.poin.coerceAtLeast(0)
    }

    /**
     * Mencari servis selesai (SELESAI/DIAMBIL), non-garansi, punya teknisi, poin efektif = 0,
     * dan jenisServis cocok (case-insensitive) dengan nama jenis katalog yang dimasukkan.
     */
    fun findMatchingUnassignedCompletedRepairs(
        jenisServis: String,
        repairs: List<RepairRecord>,
        adjustments: List<PointAdjustment>,
        config: PayrollConfig = PayrollConfig()
    ): List<RepairRecord> {
        val clean = jenisServis.trim()
        if (clean.isEmpty()) return emptyList()
        return repairs.filter { repair ->
            if (!isCompletedStatus(repair.status)) return@filter false
            if (repair.isWarrantyClaim) return@filter false
            val hasTech = (repair.technicianId != null && repair.technicianId > 0) || !repair.technicianName.isNullOrBlank()
            if (!hasTech) return@filter false
            val repairJenis = repair.jenisServis?.trim().orEmpty()
            if (!repairJenis.equals(clean, ignoreCase = true)) return@filter false
            calculateEffectiveServicePoints(repair, adjustments, config) == 0
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun calculateServicePoints(
        difficulty: String,
        pointsReward: Int?,
        isWarrantyClaim: Boolean,
        hasTechnician: Boolean,
        lowPoints: Int = DEFAULT_POINTS_LOW,
        mediumPoints: Int = DEFAULT_POINTS_MEDIUM,
        highPoints: Int = DEFAULT_POINTS_HIGH,
        catalogPoints: Int = 0
    ): Int {
        if (!hasTechnician || isWarrantyClaim) return 0
        if (pointsReward != null && pointsReward > 0) return pointsReward
        return catalogPoints.coerceAtLeast(0)
    }

    fun isCompletedStatus(status: RepairStatus): Boolean =
        status == RepairStatus.SELESAI || status == RepairStatus.DIAMBIL

    fun baseServicePoints(
        repair: RepairRecord,
        config: PayrollConfig = PayrollConfig(),
        pointCatalog: List<com.example.data.PointCatalog> = emptyList()
    ): Int {
        if (repair.isWarrantyClaim) return 0
        val hasTech = (repair.technicianId != null && repair.technicianId > 0) || !repair.technicianName.isNullOrBlank()
        return repair.awardedPoints ?: calculateServicePoints(
            difficulty = repair.difficulty,
            pointsReward = repair.pointsReward,
            isWarrantyClaim = false,
            hasTechnician = hasTech,
            lowPoints = config.pointsLow,
            mediumPoints = config.pointsMedium,
            highPoints = config.pointsHigh,
            catalogPoints = catalogPointsForJenis(repair.jenisServis, pointCatalog)
        )
    }

    fun calculateEffectiveServicePoints(
        repair: RepairRecord,
        adjustments: List<PointAdjustment>,
        config: PayrollConfig = PayrollConfig()
    ): Int {
        val base = baseServicePoints(repair, config)
        val delta = adjustments.filter { adj ->
            adj.repairId == repair.id &&
                (repair.technicianId == null || repair.technicianId <= 0 || adj.technicianId == repair.technicianId)
        }.sumOf { it.deltaPoints }
        return (base + delta).coerceAtLeast(0)
    }

    fun calculateWeeklyServicePointsForTechnician(
        technician: Technician,
        repairs: List<RepairRecord>,
        adjustments: List<PointAdjustment>,
        weekStartMillis: Long,
        weekEndMillis: Long,
        config: PayrollConfig = PayrollConfig()
    ): WeeklyPointsBreakdown {
        val completedInWeek = repairs.filter { repair ->
            val techMatches = (repair.technicianId == technician.id) ||
                (repair.technicianId == null && repair.technicianName?.trim().equals(technician.name.trim(), ignoreCase = true))
            val ts = repair.pointsAwardedAt ?: repair.completedAt ?: repair.updatedAt
            techMatches && isCompletedStatus(repair.status) && ts in weekStartMillis..weekEndMillis
        }
        val repairPoints = completedInWeek.sumOf { baseServicePoints(it, config) }
        val adjustmentDelta = adjustments
            .filter { it.technicianId == technician.id && it.createdAt in weekStartMillis..weekEndMillis }
            .sumOf { it.deltaPoints }
        val totalPoints = (repairPoints + adjustmentDelta).coerceAtLeast(0)
        return WeeklyPointsBreakdown(
            repairPoints = repairPoints,
            adjustmentDelta = adjustmentDelta,
            totalPoints = totalPoints,
            completedServicesCount = completedInWeek.size
        )
    }

    /**
     * Pilihan bisnis: poin diberikan SEKALI saat status mencapai SELESAI (atau DIAMBIL langsung).
     * - Servis klaim garansi atau tanpa teknisi = 0 poin.
     * - Poin tetap bila status bolak-balik di >= SELESAI (SELESAI <-> DIAMBIL).
     * - Jika status mundur di bawah SELESAI, poin & waktu selesai dikosongkan dan dihitung ulang saat selesai berikutnya.
     */
    fun applyServicePointTransition(
        previous: RepairRecord?,
        nextStatus: RepairStatus,
        technicianId: Int?,
        technicianName: String?,
        difficulty: String,
        pointsReward: Int?,
        isWarrantyClaim: Boolean,
        config: PayrollConfig = PayrollConfig(),
        nowMillis: Long = System.currentTimeMillis(),
        jenisServis: String? = previous?.jenisServis,
        pointCatalog: List<com.example.data.PointCatalog> = emptyList()
    ): PointTransitionResult {
        if (!isCompletedStatus(nextStatus)) {
            return PointTransitionResult(
                completedAt = null,
                awardedPoints = null,
                pointsAwardedAt = null
            )
        }

        val hasTech = (technicianId != null && technicianId > 0) || !technicianName.isNullOrBlank()
        val previouslyCompleted = previous != null && isCompletedStatus(previous.status) && previous.awardedPoints != null
        val resolvedCatalogPoints = catalogPointsForJenis(jenisServis, pointCatalog)

        if (previouslyCompleted && previous != null) {
            if (isWarrantyClaim) {
                return PointTransitionResult(
                    completedAt = previous.completedAt ?: nowMillis,
                    awardedPoints = 0,
                    pointsAwardedAt = previous.pointsAwardedAt ?: previous.completedAt ?: nowMillis
                )
            }
            val hadPrevTech = (previous.technicianId != null && previous.technicianId > 0) || !previous.technicianName.isNullOrBlank()
            if (!hadPrevTech && hasTech && (previous.awardedPoints ?: 0) == 0) {
                val newlyComputed = calculateServicePoints(
                    difficulty = difficulty,
                    pointsReward = pointsReward,
                    isWarrantyClaim = false,
                    hasTechnician = true,
                    lowPoints = config.pointsLow,
                    mediumPoints = config.pointsMedium,
                    highPoints = config.pointsHigh,
                    catalogPoints = resolvedCatalogPoints
                )
                return PointTransitionResult(
                    completedAt = previous.completedAt ?: nowMillis,
                    awardedPoints = newlyComputed,
                    pointsAwardedAt = previous.pointsAwardedAt ?: previous.completedAt ?: nowMillis
                )
            }
            return PointTransitionResult(
                completedAt = previous.completedAt ?: nowMillis,
                awardedPoints = previous.awardedPoints,
                pointsAwardedAt = previous.pointsAwardedAt ?: previous.completedAt ?: nowMillis
            )
        }

        val computed = calculateServicePoints(
            difficulty = difficulty,
            pointsReward = pointsReward,
            isWarrantyClaim = isWarrantyClaim,
            hasTechnician = hasTech,
            lowPoints = config.pointsLow,
            mediumPoints = config.pointsMedium,
            highPoints = config.pointsHigh,
            catalogPoints = resolvedCatalogPoints
        )
        val resolvedCompletedAt = previous?.completedAt?.takeIf { isCompletedStatus(previous.status) } ?: nowMillis
        return PointTransitionResult(
            completedAt = resolvedCompletedAt,
            awardedPoints = computed,
            pointsAwardedAt = resolvedCompletedAt
        )
    }

    /**
     * Menghitung hari izin disetujui dalam minggu kerja (Senin-Sabtu) tanpa menghitung ganda
     * hari yang sudah tercatat hadir di absensi.
     */
    fun countLeaveDaysInWeek(
        requests: List<EmployeeRequest>,
        weekDateKeys: List<String>,
        presentDateKeys: Set<String> = emptySet()
    ): Pair<Int, Int> {
        val paidKeys = linkedSetOf<String>()
        val unpaidKeys = linkedSetOf<String>()
        val weekKeySet = weekDateKeys.toSet()

        for (req in requests) {
            if (req.type != REQUEST_TYPE_LEAVE || req.status != REQUEST_STATUS_APPROVED) continue
            val start = req.startDateKey.trim()
            val end = req.endDateKey.trim().ifBlank { start }
            if (start.isBlank()) continue
            val covered = weekDateKeys.filter { key ->
                key in weekKeySet && key >= start && key <= end && key !in presentDateKeys
            }
            if (req.isPaidLeave) {
                paidKeys.addAll(covered)
                unpaidKeys.removeAll(covered.toSet())
            } else {
                for (k in covered) {
                    if (k !in paidKeys) unpaidKeys.add(k)
                }
            }
        }
        return paidKeys.size to unpaidKeys.size
    }

    /**
     * Rumus perhitungan gaji murni:
     * - gaji_pokok = (hari_hadir + hari_izin_dibayar) * tarif_harian
     * - bonus_poin = total_poin * nilai_per_poin
     * - bonus_target = nominal_bonus bila total_poin >= target (dan target > 0 && total_poin > 0), satu tingkat
     * - potongan_kasbon dibatasi sisa kasbon, batas potongan mingguan yang diatur Admin, dan tidak membuat total negatif
     * - total = gaji_pokok + bonus_poin + bonus_target - potongan_kasbon
     */
    fun calculateWeeklyPayroll(input: PayrollCalculationInput): PayrollCalculationResult {
        val safeRate = input.dailyRate.coerceAtLeast(0.0)
        val safeKasbonRemaining = input.kasbonRemainingBalance.coerceAtLeast(0.0)

        if (input.mode == PayrollMode.OWNER) {
            val baseSalary = safeRate * 6.0
            return PayrollCalculationResult(
                baseSalary = baseSalary,
                pointBonus = 0.0,
                targetBonus = 0.0,
                grossPay = baseSalary,
                kasbonDeduction = 0.0,
                totalPay = baseSalary,
                remainingKasbonAfter = safeKasbonRemaining
            )
        }

        val safePresent = input.presentDays.coerceAtLeast(0)
        val safePaidLeave = input.paidLeaveDays.coerceAtLeast(0)
        val safePoints = if (input.mode == PayrollMode.BASE_ONLY) 0 else input.totalPoints.coerceAtLeast(0)
        val safePointValue = input.pointValue.coerceAtLeast(0.0)
        val safeTargetBonus = input.targetBonusAmount.coerceAtLeast(0.0)
        val safeWeeklyLimit = input.configuredWeeklyKasbonDeduction.coerceAtLeast(0.0)

        val baseSalary = (safePresent + safePaidLeave) * safeRate
        val pointBonus = safePoints * safePointValue
        val targetBonus = if (input.targetPoints > 0 && safePoints >= input.targetPoints) {
            safeTargetBonus
        } else {
            0.0
        }
        val grossPay = baseSalary + pointBonus + targetBonus
        val desiredDeduction = minOf(safeKasbonRemaining, safeWeeklyLimit)
        val actualDeduction = desiredDeduction.coerceAtMost(grossPay)
        val netTotal = (grossPay - actualDeduction).coerceAtLeast(0.0)
        val remainingAfter = (safeKasbonRemaining - actualDeduction).coerceAtLeast(0.0)

        return PayrollCalculationResult(
            baseSalary = baseSalary,
            pointBonus = pointBonus,
            targetBonus = targetBonus,
            grossPay = grossPay,
            kasbonDeduction = actualDeduction,
            totalPay = netTotal,
            remainingKasbonAfter = remainingAfter
        )
    }

    fun totalConfiguredWeeklyDeduction(openKasbons: List<EmployeeRequest>): Double {
        return openKasbons
            .filter {
                it.type == REQUEST_TYPE_KASBON &&
                    it.status == REQUEST_STATUS_APPROVED &&
                    it.remainingAmount > 0.0
            }
            .sumOf { req ->
                val limit = if (req.approvedWeeklyDeduction > 0.0) req.approvedWeeklyDeduction else req.remainingAmount
                minOf(req.remainingAmount, limit)
            }
    }

    fun totalRemainingKasbon(openKasbons: List<EmployeeRequest>): Double {
        return openKasbons
            .filter {
                it.type == REQUEST_TYPE_KASBON &&
                    it.status == REQUEST_STATUS_APPROVED &&
                    it.remainingAmount > 0.0
            }
            .sumOf { it.remainingAmount }
    }

    fun allocateKasbonDeductions(
        openKasbons: List<EmployeeRequest>,
        totalDeductionApplied: Double,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<EmployeeRequest, Double>> {
        var remainingToApply = totalDeductionApplied.coerceAtLeast(0.0)
        if (remainingToApply <= 0.0) return emptyList()

        val sorted = openKasbons
            .filter {
                it.type == REQUEST_TYPE_KASBON &&
                    it.status == REQUEST_STATUS_APPROVED &&
                    it.remainingAmount > 0.0
            }
            .sortedBy { it.createdAt }

        val updates = mutableListOf<Pair<EmployeeRequest, Double>>()
        for (req in sorted) {
            if (remainingToApply <= 0.0001) break
            val weeklyLimit = if (req.approvedWeeklyDeduction > 0.0) req.approvedWeeklyDeduction else req.remainingAmount
            val maxFromThis = minOf(req.remainingAmount, weeklyLimit)
            val cut = minOf(maxFromThis, remainingToApply)
            if (cut > 0.0) {
                val nextRemaining = (req.remainingAmount - cut).let { if (it < 0.01) 0.0 else it }
                val nextStatus = if (nextRemaining <= 0.0) REQUEST_STATUS_PAID_OFF else REQUEST_STATUS_APPROVED
                updates.add(
                    req.copy(
                        remainingAmount = nextRemaining,
                        status = nextStatus,
                        updatedAt = nowMillis
                    ) to cut
                )
                remainingToApply -= cut
            }
        }
        return updates
    }

    /**
     * Aturan konflik sinkronisasi:
     * Minggu berstatus DIBAYAR TIDAK BOLEH ditimpa oleh data cloud yang belum DIBAYAR.
     */
    fun shouldAcceptRemotePayroll(
        local: WeeklyPayrollRecord?,
        remoteStatus: String,
        remoteUpdatedAt: Long
    ): Boolean {
        if (local != null && local.status.equals(PAYROLL_STATUS_PAID, ignoreCase = true) &&
            !remoteStatus.equals(PAYROLL_STATUS_PAID, ignoreCase = true)
        ) {
            return false
        }
        if (local != null && local.updatedAt >= remoteUpdatedAt) {
            if (!local.status.equals(PAYROLL_STATUS_PAID, ignoreCase = true) &&
                remoteStatus.equals(PAYROLL_STATUS_PAID, ignoreCase = true)
            ) {
                return true
            }
            return false
        }
        return true
    }
}

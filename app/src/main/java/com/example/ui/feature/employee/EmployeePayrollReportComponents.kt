package com.example.ui.feature.employee

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EmployeeAttendance
import com.example.data.EmployeeRequest
import com.example.data.PayrollConfig
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.PayrollMode
import com.example.domain.model.RepairStatus
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatDateTimeShort(millis: Long): String {
    val sdf = SimpleDateFormat("dd MMM HH:mm", Locale("id", "ID"))
    return sdf.format(Date(millis))
}

internal fun formatTimeOnly(millis: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale("id", "ID"))
    return sdf.format(Date(millis))
}

internal fun formatDateKeyDisplay(dateKey: String): String {
    return try {
        val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val outFmt = SimpleDateFormat("EEE, dd MMM", Locale("id", "ID"))
        val d = inFmt.parse(dateKey)
        if (d != null) outFmt.format(d) else dateKey
    } catch (_: Exception) {
        dateKey
    }
}

private fun resolveModeForSlip(
    slip: WeeklyPayrollRecord,
    technicians: List<Technician>,
    users: List<User>
): PayrollMode {
    val matchedTech = technicians.firstOrNull {
        it.id == slip.technicianId ||
            (slip.userEmail.isNotBlank() && it.userEmail.equals(slip.userEmail, ignoreCase = true))
    }
    if (matchedTech != null) {
        return EmployeePayrollCalculator.payrollModeFor(matchedTech, users)
    }
    if (slip.userEmail.isNotBlank()) {
        val matchedUser = users.firstOrNull { it.username.trim().equals(slip.userEmail.trim(), ignoreCase = true) }
        if (matchedUser != null) return EmployeePayrollCalculator.payrollModeForRole(matchedUser.role)
    }
    return PayrollMode.FULL
}

@Composable
fun EmployeePayrollDashboardSummaryCard(
    technicians: List<Technician>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    repairs: List<RepairRecord>,
    payrollConfig: PayrollConfig,
    formatCurrency: (Double) -> String,
    onOpenKaryawanTab: () -> Unit,
    onOpenRecapSubTab: () -> Unit,
    users: List<User> = emptyList()
) {
    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }
    val currentWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }

    val employeeTechs = remember(technicians, users) {
        technicians.filter { EmployeePayrollCalculator.payrollModeFor(it, users) != PayrollMode.OWNER }
    }
    val ownerTechs = remember(technicians, users) {
        technicians.filter { EmployeePayrollCalculator.payrollModeFor(it, users) == PayrollMode.OWNER }
    }

    val todayAtts = remember(attendances, todayKey) {
        attendances.filter { it.dateKey == todayKey }
    }
    val todayPresentCount = todayAtts.size
    val todayLateCount = todayAtts.count { it.isLate || it.status == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE }
    val pendingReqCount = remember(requests) {
        requests.count { it.status == EmployeePayrollCalculator.REQUEST_STATUS_PENDING }
    }
    val openKasbonTotal = remember(requests) {
        requests.filter {
            it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
                it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                it.remainingAmount > 0.0
        }.sumOf { it.remainingAmount }
    }

    val weekPayrolls = remember(weeklyPayrolls, currentWeek.weekCode) {
        weeklyPayrolls.filter { it.weekCode == currentWeek.weekCode }
    }
    val employeeWeekPayrolls = remember(weekPayrolls, technicians, users) {
        weekPayrolls.filter { resolveModeForSlip(it, technicians, users) != PayrollMode.OWNER }
    }
    val ownerWeekPayrolls = remember(weekPayrolls, technicians, users) {
        weekPayrolls.filter { resolveModeForSlip(it, technicians, users) == PayrollMode.OWNER }
    }
    val paidEmployeeWeekTotal = employeeWeekPayrolls
        .filter { it.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID }
        .sumOf { it.totalPay }
    val closedEmployeeWeekTotal = employeeWeekPayrolls.sumOf { it.totalPay }
    val closedOwnerWeekTotal = ownerWeekPayrolls.sumOf { it.totalPay }

    val estimatedEmployeeWeekTotal = remember(employeeTechs, attendances, requests, repairs, payrollConfig, currentWeek, weekPayrolls, users) {
        if (weekPayrolls.isNotEmpty()) {
            closedEmployeeWeekTotal
        } else {
            employeeTechs.sumOf { tech ->
                val mode = EmployeePayrollCalculator.payrollModeFor(tech, users)
                val techAtts = attendances.filter { att ->
                    att.dateKey in currentWeek.dateKeys && (
                        att.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && att.userEmail.equals(tech.userEmail, ignoreCase = true))
                        )
                }.distinctBy { it.dateKey }
                val techReqs = requests.filter {
                    it.technicianId == tech.id ||
                        (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                }
                val (paidLeave, _) = EmployeePayrollCalculator.countLeaveDaysInWeek(
                    requests = techReqs,
                    weekDateKeys = currentWeek.dateKeys,
                    presentDateKeys = techAtts.map { it.dateKey }.toSet()
                )
                val pts = if (mode == PayrollMode.FULL) {
                    repairs.filter { r ->
                        val techMatch = r.technicianId == tech.id ||
                            (r.technicianId == null && r.technicianName?.trim().equals(tech.name.trim(), ignoreCase = true))
                        val ts = r.pointsAwardedAt ?: r.completedAt ?: r.updatedAt
                        techMatch && EmployeePayrollCalculator.isCompletedStatus(r.status) && ts in currentWeek.weekStartMillis..currentWeek.weekEndMillis
                    }.sumOf { r ->
                        if (r.isWarrantyClaim) 0 else (r.awardedPoints ?: EmployeePayrollCalculator.calculateServicePoints(
                            difficulty = r.difficulty,
                            pointsReward = r.pointsReward,
                            isWarrantyClaim = false,
                            hasTechnician = true,
                            lowPoints = payrollConfig.pointsLow,
                            mediumPoints = payrollConfig.pointsMedium,
                            highPoints = payrollConfig.pointsHigh
                        ))
                    }
                } else {
                    0
                }
                val openK = techReqs.filter {
                    it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
                        it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                        it.remainingAmount > 0.0
                }
                EmployeePayrollCalculator.calculateWeeklyPayroll(
                    PayrollCalculationInput(
                        dailyRate = tech.dailyRate,
                        presentDays = techAtts.size,
                        paidLeaveDays = paidLeave,
                        totalPoints = pts,
                        pointValue = payrollConfig.pointValue,
                        targetPoints = payrollConfig.targetPoints,
                        targetBonusAmount = payrollConfig.targetBonusAmount,
                        kasbonRemainingBalance = EmployeePayrollCalculator.totalRemainingKasbon(openK),
                        configuredWeeklyKasbonDeduction = EmployeePayrollCalculator.totalConfiguredWeeklyDeduction(openK),
                        mode = mode
                    )
                ).totalPay
            }
        }
    }

    val estimatedOwnerWeekTotal = remember(ownerTechs, ownerWeekPayrolls, payrollConfig, weekPayrolls) {
        if (weekPayrolls.isNotEmpty()) {
            closedOwnerWeekTotal
        } else {
            ownerTechs.sumOf { tech ->
                EmployeePayrollCalculator.calculateWeeklyPayroll(
                    PayrollCalculationInput(
                        dailyRate = tech.dailyRate,
                        presentDays = 0,
                        paidLeaveDays = 0,
                        totalPoints = 0,
                        pointValue = payrollConfig.pointValue,
                        targetPoints = payrollConfig.targetPoints,
                        targetBonusAmount = payrollConfig.targetBonusAmount,
                        mode = PayrollMode.OWNER
                    )
                ).totalPay
            }
        }
    }

    Card(
        shape = RadiusLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_employee_dashboard_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Badge,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Rekap Karyawan & Gaji Mingguan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RadiusSmall,
                    color = if (pendingReqCount > 0) MaterialTheme.extendedColors.warningContainer else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = if (pendingReqCount > 0) "$pendingReqCount Pengajuan" else "${technicians.size} Tim",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (pendingReqCount > 0) MaterialTheme.extendedColors.onWarningContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val attendanceDenominator = if (employeeTechs.isNotEmpty()) employeeTechs.size else technicians.size
                RecapMetricBox(
                    label = "Hadir Hari Ini",
                    value = "$todayPresentCount/$attendanceDenominator",
                    sub = if (todayLateCount > 0) "$todayLateCount terlambat" else "Tepat waktu",
                    modifier = Modifier.weight(1f)
                )
                RecapMetricBox(
                    label = if (weekPayrolls.isNotEmpty()) "Gaji Karyawan" else "Est. Gaji Karyawan",
                    value = formatCurrency(estimatedEmployeeWeekTotal),
                    sub = if (paidEmployeeWeekTotal > 0.0) "Dibayar ${formatCurrency(paidEmployeeWeekTotal)}" else currentWeek.weekCode,
                    modifier = Modifier.weight(1f)
                )
            }

            if (ownerTechs.isNotEmpty() || ownerWeekPayrolls.isNotEmpty()) {
                Surface(
                    shape = RadiusSmall,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Gaji Owner (Terpisah)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = formatCurrency(estimatedOwnerWeekTotal),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (openKasbonTotal > 0.0) {
                Text(
                    text = "Kasbon aktif belum lunas: ${formatCurrency(openKasbonTotal)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.extendedColors.warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenRecapSubTab,
                    shape = RadiusMedium,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_open_employee_recap_subtab")
                ) {
                    Text("Lihat Rekap", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onOpenKaryawanTab,
                    shape = RadiusMedium,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_open_karyawan_from_dashboard")
                ) {
                    Text("Kelola Tim", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun AdminEmployeeRecapSection(
    technicians: List<Technician>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    repairs: List<RepairRecord>,
    payrollConfig: PayrollConfig,
    formatCurrency: (Double) -> String,
    periodStartMillis: Long? = null,
    periodEndMillis: Long? = null,
    periodTitle: String = "Minggu Ini (Senin–Sabtu)",
    onOpenKaryawanTab: (() -> Unit)? = null,
    users: List<User> = emptyList()
) {
    val activeWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }
    val startMs = periodStartMillis ?: activeWeek.weekStartMillis
    val endMs = periodEndMillis ?: activeWeek.weekEndMillis

    val filteredPayrolls = remember(weeklyPayrolls, startMs, endMs, periodStartMillis, activeWeek.weekCode) {
        if (periodStartMillis == null) {
            weeklyPayrolls.filter { it.weekCode == activeWeek.weekCode }
        } else {
            weeklyPayrolls.filter {
                (it.weekStartMillis in startMs..endMs) ||
                    (it.weekEndMillis in startMs..endMs) ||
                    (it.closedAt in startMs..endMs)
            }
        }
    }
    val employeePayrolls = remember(filteredPayrolls, technicians, users) {
        filteredPayrolls.filter { resolveModeForSlip(it, technicians, users) != PayrollMode.OWNER }
    }
    val ownerPayrolls = remember(filteredPayrolls, technicians, users) {
        filteredPayrolls.filter { resolveModeForSlip(it, technicians, users) == PayrollMode.OWNER }
    }
    val employeeTechs = remember(technicians, users) {
        technicians.filter { EmployeePayrollCalculator.payrollModeFor(it, users) != PayrollMode.OWNER }
    }
    val ownerTechs = remember(technicians, users) {
        technicians.filter { EmployeePayrollCalculator.payrollModeFor(it, users) == PayrollMode.OWNER }
    }

    val filteredAttendances = remember(attendances, startMs, endMs) {
        attendances.filter { it.checkInAt in startMs..endMs }
    }
    val filteredRepairs = remember(repairs, startMs, endMs) {
        repairs.filter {
            EmployeePayrollCalculator.isCompletedStatus(it.status) &&
                (it.pointsAwardedAt ?: it.completedAt ?: it.updatedAt) in startMs..endMs
        }
    }
    val fullModeCompletedRepairs = remember(filteredRepairs, technicians, users) {
        filteredRepairs.filter {
            EmployeePayrollCalculator.resolveFullModeWorkerForRepair(it, technicians, users) != null
        }
    }
    val pendingRequests = remember(requests) {
        requests.filter { it.status == EmployeePayrollCalculator.REQUEST_STATUS_PENDING }
    }
    val openKasbonTotal = remember(requests) {
        requests.filter {
            it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
                it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                it.remainingAmount > 0.0
        }.sumOf { it.remainingAmount }
    }

    val totalPointsPeriod = remember(fullModeCompletedRepairs, payrollConfig) {
        fullModeCompletedRepairs.sumOf { r ->
            if (r.isWarrantyClaim) 0 else (r.awardedPoints ?: EmployeePayrollCalculator.calculateServicePoints(
                difficulty = r.difficulty,
                pointsReward = r.pointsReward,
                isWarrantyClaim = false,
                hasTechnician = !r.technicianName.isNullOrBlank() || (r.technicianId != null && r.technicianId > 0),
                lowPoints = payrollConfig.pointsLow,
                mediumPoints = payrollConfig.pointsMedium,
                highPoints = payrollConfig.pointsHigh
            ))
        }
    }

    val liveEmployeeEstimates = remember(
        employeeTechs, attendances, requests, repairs, payrollConfig, activeWeek, periodStartMillis, users
    ) {
        if (periodStartMillis != null) emptyMap() else employeeTechs.associate { tech ->
            val mode = EmployeePayrollCalculator.payrollModeFor(tech, users)
            val techAtts = attendances.filter { att ->
                att.dateKey in activeWeek.dateKeys && (
                    att.technicianId == tech.id ||
                        (tech.userEmail.isNotBlank() && att.userEmail.equals(tech.userEmail, ignoreCase = true))
                    )
            }.distinctBy { it.dateKey }
            val techReqs = requests.filter {
                it.technicianId == tech.id ||
                    (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
            }
            val (paidLeave, _) = EmployeePayrollCalculator.countLeaveDaysInWeek(
                requests = techReqs,
                weekDateKeys = activeWeek.dateKeys,
                presentDateKeys = techAtts.map { it.dateKey }.toSet()
            )
            val pts = if (mode == PayrollMode.FULL) {
                repairs.filter { r ->
                    val techMatch = r.technicianId == tech.id ||
                        (r.technicianId == null && r.technicianName?.trim().equals(tech.name.trim(), ignoreCase = true))
                    val ts = r.pointsAwardedAt ?: r.completedAt ?: r.updatedAt
                    techMatch && EmployeePayrollCalculator.isCompletedStatus(r.status) && ts in activeWeek.weekStartMillis..activeWeek.weekEndMillis
                }.sumOf { r ->
                    if (r.isWarrantyClaim) 0 else (r.awardedPoints ?: EmployeePayrollCalculator.calculateServicePoints(
                        difficulty = r.difficulty,
                        pointsReward = r.pointsReward,
                        isWarrantyClaim = false,
                        hasTechnician = true,
                        lowPoints = payrollConfig.pointsLow,
                        mediumPoints = payrollConfig.pointsMedium,
                        highPoints = payrollConfig.pointsHigh
                    ))
                }
            } else {
                0
            }
            val openK = techReqs.filter {
                it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
                    it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                    it.remainingAmount > 0.0
            }
            val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
                PayrollCalculationInput(
                    dailyRate = tech.dailyRate,
                    presentDays = techAtts.size,
                    paidLeaveDays = paidLeave,
                    totalPoints = pts,
                    pointValue = payrollConfig.pointValue,
                    targetPoints = payrollConfig.targetPoints,
                    targetBonusAmount = payrollConfig.targetBonusAmount,
                    kasbonRemainingBalance = EmployeePayrollCalculator.totalRemainingKasbon(openK),
                    configuredWeeklyKasbonDeduction = EmployeePayrollCalculator.totalConfiguredWeeklyDeduction(openK),
                    mode = mode
                )
            )
            tech.id to calc.totalPay
        }
    }

    val totalEmployeePayrollSnapshot = remember(employeePayrolls) { employeePayrolls.sumOf { it.totalPay } }
    val totalEmployeePaidSnapshot = remember(employeePayrolls) {
        employeePayrolls.filter { it.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID }.sumOf { it.totalPay }
    }
    val totalEmployeeLiveEst = remember(liveEmployeeEstimates) { liveEmployeeEstimates.values.sum() }
    val displayEmployeeSubtotal = if (employeePayrolls.isNotEmpty()) totalEmployeePayrollSnapshot else totalEmployeeLiveEst
    val totalOwnerSnapshot = remember(ownerPayrolls, ownerTechs) {
        if (ownerPayrolls.isNotEmpty()) ownerPayrolls.sumOf { it.totalPay }
        else ownerTechs.sumOf { it.dailyRate.coerceAtLeast(0.0) * 6.0 }
    }
    val totalKasbonCut = remember(employeePayrolls) { employeePayrolls.sumOf { it.kasbonDeduction } }

    Card(
        shape = RadiusLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_employee_recap_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Rekap Karyawan & Penggajian",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = periodTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onOpenKaryawanTab != null) {
                    OutlinedButton(
                        onClick = onOpenKaryawanTab,
                        shape = RadiusSmall,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Buka Karyawan", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecapMetricBox(
                    label = "Total Absensi",
                    value = "${filteredAttendances.size}x",
                    sub = "${filteredAttendances.count { it.isLate }} terlambat",
                    modifier = Modifier.weight(1f)
                )
                RecapMetricBox(
                    label = "Poin Servis",
                    value = "$totalPointsPeriod pt",
                    sub = "${fullModeCompletedRepairs.size} servis selesai",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecapMetricBox(
                    label = if (employeePayrolls.isNotEmpty()) "Gaji Karyawan" else "Est. Gaji Karyawan",
                    value = formatCurrency(displayEmployeeSubtotal),
                    sub = "Dibayar: ${formatCurrency(totalEmployeePaidSnapshot)}",
                    modifier = Modifier.weight(1f)
                )
                RecapMetricBox(
                    label = "Kasbon Berjalan",
                    value = formatCurrency(openKasbonTotal),
                    sub = "Terpotong: ${formatCurrency(totalKasbonCut)}",
                    modifier = Modifier.weight(1f)
                )
            }

            if (pendingRequests.isNotEmpty()) {
                Surface(
                    shape = RadiusSmall,
                    color = MaterialTheme.extendedColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${pendingRequests.size} pengajuan izin/kasbon menunggu persetujuan Admin.",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.extendedColors.onWarningContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (employeeTechs.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gaji Karyawan",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Subtotal: ${formatCurrency(displayEmployeeSubtotal)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                employeeTechs.forEach { tech ->
                    val mode = EmployeePayrollCalculator.payrollModeFor(tech, users)
                    val attCount = filteredAttendances.count {
                        it.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                    }
                    val techPts = if (mode == PayrollMode.FULL) {
                        filteredRepairs.filter {
                            it.technicianId == tech.id ||
                                (it.technicianId == null && it.technicianName?.trim().equals(tech.name.trim(), ignoreCase = true))
                        }.sumOf { r ->
                            if (r.isWarrantyClaim) 0 else (r.awardedPoints ?: EmployeePayrollCalculator.calculateServicePoints(
                                difficulty = r.difficulty,
                                pointsReward = r.pointsReward,
                                isWarrantyClaim = false,
                                hasTechnician = true,
                                lowPoints = payrollConfig.pointsLow,
                                mediumPoints = payrollConfig.pointsMedium,
                                highPoints = payrollConfig.pointsHigh
                            ))
                        }
                    } else {
                        0
                    }
                    val techSlips = employeePayrolls.filter {
                        it.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                    }
                    val techSlipTotal = techSlips.sumOf { it.totalPay }
                    val liveEst = liveEmployeeEstimates[tech.id]

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = tech.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (mode == PayrollMode.BASE_ONLY) {
                                    "$attCount hari hadir • Pokok saja • Tarif ${formatCurrency(tech.dailyRate)}/hr"
                                } else {
                                    "$attCount hari hadir • $techPts poin • Tarif ${formatCurrency(tech.dailyRate)}/hr"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = when {
                                techSlips.isNotEmpty() -> formatCurrency(techSlipTotal)
                                liveEst != null -> "Est. ${formatCurrency(liveEst)}"
                                else -> "-"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (ownerTechs.isNotEmpty() || ownerPayrolls.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gaji Owner",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        text = formatCurrency(totalOwnerSnapshot),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                ownerTechs.forEach { tech ->
                    val ownerSlips = ownerPayrolls.filter {
                        it.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                    }
                    val ownerAmount = if (ownerSlips.isNotEmpty()) {
                        ownerSlips.sumOf { it.totalPay }
                    } else {
                        tech.dailyRate.coerceAtLeast(0.0) * 6.0
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = tech.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Pemilik (gaji tetap) • ${formatCurrency(tech.dailyRate)}/hr × 6 hari",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = formatCurrency(ownerAmount),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapMetricBox(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RadiusMedium)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

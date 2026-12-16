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
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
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
    onOpenRecapSubTab: () -> Unit
) {
    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }
    val currentWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }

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
    val paidWeekTotal = weekPayrolls.filter { it.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID }.sumOf { it.totalPay }
    val closedWeekTotal = weekPayrolls.sumOf { it.totalPay }
    val estimatedWeekTotal = remember(technicians, attendances, requests, repairs, payrollConfig, currentWeek, weekPayrolls) {
        if (weekPayrolls.isNotEmpty()) {
            closedWeekTotal
        } else {
            technicians.sumOf { tech ->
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
                val pts = repairs.filter { r ->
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
                        configuredWeeklyKasbonDeduction = EmployeePayrollCalculator.totalConfiguredWeeklyDeduction(openK)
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
                RecapMetricBox(
                    label = "Hadir Hari Ini",
                    value = "$todayPresentCount/${technicians.size}",
                    sub = if (todayLateCount > 0) "$todayLateCount terlambat" else "Tepat waktu",
                    modifier = Modifier.weight(1f)
                )
                RecapMetricBox(
                    label = if (weekPayrolls.isNotEmpty()) "Gaji Minggu Ini" else "Estimasi Gaji",
                    value = formatCurrency(estimatedWeekTotal),
                    sub = if (paidWeekTotal > 0.0) "Dibayar ${formatCurrency(paidWeekTotal)}" else currentWeek.weekCode,
                    modifier = Modifier.weight(1f)
                )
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
    onOpenKaryawanTab: (() -> Unit)? = null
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
    val filteredAttendances = remember(attendances, startMs, endMs) {
        attendances.filter { it.checkInAt in startMs..endMs }
    }
    val filteredRepairs = remember(repairs, startMs, endMs) {
        repairs.filter {
            EmployeePayrollCalculator.isCompletedStatus(it.status) &&
                (it.pointsAwardedAt ?: it.completedAt ?: it.updatedAt) in startMs..endMs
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

    val totalPointsPeriod = remember(filteredRepairs, payrollConfig) {
        filteredRepairs.sumOf { r ->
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
    val totalPayrollSnapshot = remember(filteredPayrolls) { filteredPayrolls.sumOf { it.totalPay } }
    val totalPaidSnapshot = remember(filteredPayrolls) {
        filteredPayrolls.filter { it.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID }.sumOf { it.totalPay }
    }
    val totalKasbonCut = remember(filteredPayrolls) { filteredPayrolls.sumOf { it.kasbonDeduction } }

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
                    sub = "${filteredRepairs.size} servis selesai",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecapMetricBox(
                    label = "Slip Gaji Ditutup",
                    value = formatCurrency(totalPayrollSnapshot),
                    sub = "Dibayar: ${formatCurrency(totalPaidSnapshot)}",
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

            if (technicians.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Ringkasan Per Karyawan",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                technicians.forEach { tech ->
                    val attCount = filteredAttendances.count {
                        it.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                    }
                    val techPts = filteredRepairs.filter {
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
                    val techSlipTotal = filteredPayrolls.filter {
                        it.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                    }.sumOf { it.totalPay }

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
                                text = "$attCount hari hadir • $techPts poin • Tarif ${formatCurrency(tech.dailyRate)}/hr",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (techSlipTotal > 0.0) formatCurrency(techSlipTotal) else "-",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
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

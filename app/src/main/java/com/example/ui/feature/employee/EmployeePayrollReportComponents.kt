package com.example.ui.feature.employee

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.example.data.PointAdjustment
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.PayrollMode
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
    users: List<User> = emptyList(),
    pointAdjustments: List<PointAdjustment> = emptyList()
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

    val estimatedEmployeeWeekTotal = remember(employeeTechs, attendances, requests, repairs, pointAdjustments, payrollConfig, currentWeek, weekPayrolls, users) {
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
                    EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
                        technician = tech,
                        repairs = repairs,
                        adjustments = pointAdjustments,
                        weekStartMillis = currentWeek.weekStartMillis,
                        weekEndMillis = currentWeek.weekEndMillis,
                        config = payrollConfig
                    ).totalPoints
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

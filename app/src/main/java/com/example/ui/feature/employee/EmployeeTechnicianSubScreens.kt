package com.example.ui.feature.employee

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollMode
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.feature.report.RecapColumn
import com.example.ui.feature.report.RecapTable
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class AttendanceHistoryRow(
    val id: String,
    val dateKey: String,
    val checkInText: String,
    val checkOutText: String,
    val status: String,
    val isLate: Boolean,
    val lateMinutes: Int,
    val sourceText: String
)

@Composable
internal fun TechnicianSubScreenScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("btn_subscreen_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
internal fun AttendanceHistorySubScreen(
    currentUser: User,
    myTech: Technician?,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    onBack: () -> Unit
) {
    val thisWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }
    val currentCal = remember { Calendar.getInstance() }
    val thisYear = currentCal.get(Calendar.YEAR)
    val thisMonth = currentCal.get(Calendar.MONTH)

    var periodMode by rememberSaveable { mutableStateOf("Minggu") }
    var weekRefMillis by rememberSaveable { mutableStateOf(thisWeek.weekStartMillis) }
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }

    val selectedWeek = remember(weekRefMillis) {
        EmployeePayrollCalculator.getWorkWeekBounds(weekRefMillis)
    }
    val selectedMonthCal = remember(monthOffset) {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
    }
    val monthPrefix = remember(selectedMonthCal) {
        String.format(
            Locale.US,
            "%04d-%02d-",
            selectedMonthCal.get(Calendar.YEAR),
            selectedMonthCal.get(Calendar.MONTH) + 1
        )
    }
    val monthLabel = remember(selectedMonthCal) {
        SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(selectedMonthCal.time)
    }

    val myAttendances = remember(attendances, myTech, currentUser) {
        attendances.filter { att ->
            (myTech != null && att.technicianId == myTech.id) ||
                att.userEmail.equals(currentUser.username, ignoreCase = true)
        }
    }
    val myApprovedLeaves = remember(requests, myTech, currentUser) {
        requests.filter { req ->
            req.type == EmployeePayrollCalculator.REQUEST_TYPE_LEAVE &&
                req.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                ((myTech != null && req.technicianId == myTech.id) ||
                    req.userEmail.equals(currentUser.username, ignoreCase = true))
        }
    }

    val rows = remember(myAttendances, myApprovedLeaves, periodMode, selectedWeek, monthPrefix, monthOffset) {
        val inPeriod: (String) -> Boolean = { key ->
            if (periodMode == "Minggu") {
                key in selectedWeek.dateKeys
            } else {
                key.startsWith(monthPrefix)
            }
        }
        val attRows = myAttendances
            .filter { inPeriod(it.dateKey) }
            .distinctBy { it.dateKey }
            .map { att ->
                val isAuto = att.sumber.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true)
                AttendanceHistoryRow(
                    id = "att_${att.dateKey}",
                    dateKey = att.dateKey,
                    checkInText = formatTimeOnly(att.checkInAt),
                    checkOutText = att.checkOutAt?.let { formatTimeOnly(it) } ?: "—",
                    status = att.status,
                    isLate = att.isLate,
                    lateMinutes = att.lateMinutes,
                    sourceText = if (isAuto) "Auto" else "Manual"
                )
            }
        val attDates = attRows.map { it.dateKey }.toSet()
        val leaveRows = expandApprovedLeaveDateKeys(myApprovedLeaves)
            .filter { it !in attDates && inPeriod(it) }
            .map { key ->
                AttendanceHistoryRow(
                    id = "izin_$key",
                    dateKey = key,
                    checkInText = "—",
                    checkOutText = "—",
                    status = EmployeePayrollCalculator.STATUS_ATTENDANCE_IZIN,
                    isLate = false,
                    lateMinutes = 0,
                    sourceText = "Manual"
                )
            }
        (attRows + leaveRows).sortedByDescending { it.dateKey }
    }

    val columns = remember {
        listOf(
            RecapColumn<AttendanceHistoryRow>(
                id = "tanggal",
                title = "Tanggal",
                widthPercent = 0.24f,
                minWidth = 104.dp,
                sortSelector = { it.dateKey }
            ) { row ->
                Text(
                    text = formatDateKeyDisplay(row.dateKey),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn<AttendanceHistoryRow>(
                id = "masuk",
                title = "Masuk",
                widthPercent = 0.16f,
                minWidth = 68.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.checkInText }
            ) { row ->
                Text(
                    text = row.checkInText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            },
            RecapColumn<AttendanceHistoryRow>(
                id = "pulang",
                title = "Pulang",
                widthPercent = 0.16f,
                minWidth = 68.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.checkOutText }
            ) { row ->
                Text(
                    text = row.checkOutText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            },
            RecapColumn<AttendanceHistoryRow>(
                id = "status",
                title = "Status",
                widthPercent = 0.28f,
                minWidth = 116.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.status }
            ) { row ->
                val badge = historyAttendanceBadge(row.status, row.isLate, row.lateMinutes)
                Surface(shape = RadiusSmall, color = badge.containerColor) {
                    Text(
                        text = badge.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badge.contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            },
            RecapColumn<AttendanceHistoryRow>(
                id = "sumber",
                title = "Sumber",
                widthPercent = 0.16f,
                minWidth = 72.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.sourceText }
            ) { row ->
                Text(
                    text = row.sourceText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        )
    }

    val isCurrentMonth = selectedMonthCal.get(Calendar.YEAR) == thisYear &&
        selectedMonthCal.get(Calendar.MONTH) == thisMonth

    TechnicianSubScreenScaffold(
        title = "Riwayat Absensi",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = periodMode == "Minggu",
                        onClick = { periodMode = "Minggu" },
                        label = { Text("Minggu", maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chip_history_week")
                    )
                    FilterChip(
                        selected = periodMode == "Bulan",
                        onClick = { periodMode = "Bulan" },
                        label = { Text("Bulan", maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chip_history_month")
                    )
                }

                if (periodMode == "Minggu") {
                    WeekNavigatorCard(
                        weekCode = selectedWeek.weekCode,
                        mondayKey = selectedWeek.mondayDateKey,
                        saturdayKey = selectedWeek.saturdayDateKey,
                        onPrev = {
                            weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(selectedWeek.weekStartMillis, -1).weekStartMillis
                        },
                        onNext = {
                            weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(selectedWeek.weekStartMillis, 1).weekStartMillis
                        },
                        nextEnabled = selectedWeek.weekStartMillis < thisWeek.weekStartMillis
                    )
                } else {
                    Card(
                        shape = RadiusMedium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = { monthOffset -= 1 },
                                modifier = Modifier.testTag("btn_history_prev_month")
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Bulan Sebelumnya")
                            }
                            Text(
                                text = monthLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(
                                onClick = { monthOffset += 1 },
                                enabled = !isCurrentMonth && monthOffset < 0,
                                modifier = Modifier.testTag("btn_history_next_month")
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Bulan Berikutnya")
                            }
                        }
                    }
                }
            }

            RecapTable(
                columns = columns,
                rows = rows,
                rowKey = { _, item -> item.id },
                showTotalRow = false,
                emptyTitle = "Belum ada catatan absensi",
                emptySubtitle = "Tidak ada data absensi atau izin pada periode yang dipilih.",
                tableTestTag = "table_attendance_history",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
private fun historyAttendanceBadge(
    status: String,
    isLate: Boolean,
    lateMinutes: Int
): AttendanceBadgeStyle {
    return when {
        status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_IZIN, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = "Izin",
                containerColor = MaterialTheme.extendedColors.infoContainer,
                contentColor = MaterialTheme.extendedColors.onInfoContainer
            )
        status.equals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = "Perlu verifikasi",
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = "Pulang awal",
                containerColor = MaterialTheme.extendedColors.warningContainer,
                contentColor = MaterialTheme.extendedColors.onWarningContainer
            )
        isLate || status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = if (lateMinutes > 0) "Telat ($lateMinutes mnt)" else "Telat",
                containerColor = MaterialTheme.extendedColors.warningContainer,
                contentColor = MaterialTheme.extendedColors.onWarningContainer
            )
        else ->
            AttendanceBadgeStyle(
                label = "Hadir",
                containerColor = MaterialTheme.extendedColors.successContainer,
                contentColor = MaterialTheme.extendedColors.onSuccessContainer
            )
    }
}

private fun expandApprovedLeaveDateKeys(requests: List<EmployeeRequest>): List<String> {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val result = LinkedHashSet<String>()
    requests.forEach { req ->
        val start = runCatching { sdf.parse(req.startDateKey) }.getOrNull() ?: return@forEach
        val end = runCatching { sdf.parse(req.endDateKey.ifBlank { req.startDateKey }) }.getOrNull() ?: start
        val cal = Calendar.getInstance().apply { time = start }
        val endTime = end.time
        var guard = 0
        while (cal.timeInMillis <= endTime && guard < 62) {
            result.add(sdf.format(Date(cal.timeInMillis)))
            cal.add(Calendar.DAY_OF_MONTH, 1)
            guard++
        }
    }
    return result.toList()
}

@Composable
internal fun WeeklyPayrollDetailSubScreen(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    users: List<User>,
    technicians: List<Technician>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    repairs: List<RepairRecord>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    pointAdjustments: List<PointAdjustment>,
    payrollConfig: PayrollConfig,
    onBack: () -> Unit
) {
    val thisWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }
    var weekRefMillis by rememberSaveable { mutableStateOf(thisWeek.weekStartMillis) }
    val selectedWeek = remember(weekRefMillis) {
        EmployeePayrollCalculator.getWorkWeekBounds(weekRefMillis)
    }
    var selectedSlipDetail by remember { mutableStateOf<WeeklyPayrollRecord?>(null) }

    val data = remember(
        currentUser, myTech, users, attendances, requests, repairs,
        weeklyPayrolls, pointAdjustments, payrollConfig, selectedWeek
    ) {
        computeEmployeeWeeklyPayrollData(
            viewModel = viewModel,
            currentUser = currentUser,
            myTech = myTech,
            users = users,
            attendances = attendances,
            requests = requests,
            repairs = repairs,
            weeklyPayrolls = weeklyPayrolls,
            pointAdjustments = pointAdjustments,
            payrollConfig = payrollConfig,
            weekBounds = selectedWeek
        )
    }

    val prevWeekBounds = remember(selectedWeek) {
        EmployeePayrollCalculator.shiftWorkWeek(selectedWeek.weekStartMillis, -1)
    }
    val prevWeekSlip = remember(data.allSlips, prevWeekBounds.weekCode) {
        data.allSlips.firstOrNull { it.weekCode == prevWeekBounds.weekCode }
    }

    val isPaid = data.closedSlip?.status?.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true) == true
    val paymentStatusLabel = if (isPaid) "Dibayar" else "Belum dibayar"

    TechnicianSubScreenScaffold(
        title = "Pendapatan Minggu Ini",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                WeekNavigatorCard(
                    weekCode = selectedWeek.weekCode,
                    mondayKey = selectedWeek.mondayDateKey,
                    saturdayKey = selectedWeek.saturdayDateKey,
                    onPrev = {
                        weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(selectedWeek.weekStartMillis, -1).weekStartMillis
                    },
                    onNext = {
                        weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(selectedWeek.weekStartMillis, 1).weekStartMillis
                    },
                    nextEnabled = selectedWeek.weekStartMillis < thisWeek.weekStartMillis
                )
            }

            item {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_weekly_payroll_detail")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Total Diterima",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RadiusSmall,
                                color = if (isPaid) {
                                    MaterialTheme.extendedColors.successContainer
                                } else {
                                    MaterialTheme.extendedColors.infoContainer
                                }
                            ) {
                                Text(
                                    text = paymentStatusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isPaid) {
                                        MaterialTheme.extendedColors.onSuccessContainer
                                    } else {
                                        MaterialTheme.extendedColors.onInfoContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                        }

                        Text(
                            text = viewModel.formatCurrency(data.displayTotal),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        PayrollBreakdownRow(
                            label = "Gaji pokok (${data.displayPresent} hari × ${viewModel.formatCurrency(data.dailyRateUsed)})",
                            value = viewModel.formatCurrency(data.displayBase)
                        )
                        if (data.displayPaidLeave > 0) {
                            PayrollBreakdownRow(
                                label = "Izin dibayar",
                                value = "${data.displayPaidLeave} hari"
                            )
                        }
                        if (!data.isBaseOnly) {
                            PayrollBreakdownRow(
                                label = "Poin (${data.displayPoints} × ${viewModel.formatCurrency(data.pointValueUsed)})",
                                value = viewModel.formatCurrency(data.displayPointBonus)
                            )
                            if (data.closedSlip == null && data.adjustmentDelta != 0) {
                                val adjText = if (data.adjustmentDelta > 0) "+${data.adjustmentDelta} pt" else "${data.adjustmentDelta} pt"
                                PayrollBreakdownRow(
                                    label = "Penyesuaian poin",
                                    value = adjText,
                                    valueColor = if (data.adjustmentDelta > 0) {
                                        MaterialTheme.extendedColors.success
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                            PayrollBreakdownRow(
                                label = "Bonus target (>= ${data.displayTargetPoints} pt)",
                                value = viewModel.formatCurrency(data.displayTargetBonus)
                            )
                        }
                        PayrollBreakdownRow(
                            label = "Potongan bon",
                            value = if (data.displayKasbonDeduction > 0.0) {
                                "- ${viewModel.formatCurrency(data.displayKasbonDeduction)}"
                            } else {
                                viewModel.formatCurrency(0.0)
                            },
                            valueColor = if (data.displayKasbonDeduction > 0.0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PayrollBreakdownRow(
                            label = "Total",
                            value = viewModel.formatCurrency(data.displayTotal),
                            valueColor = MaterialTheme.colorScheme.primary
                        )

                        if (data.unpaidLeaveDays > 0 && data.closedSlip == null) {
                            Text(
                                text = "Catatan: ${data.unpaidLeaveDays} hari izin tanpa bayar tidak dihitung ke gaji pokok.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (data.openKasbonTotal > 0.0) {
                item {
                    Card(
                        shape = RadiusMedium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.warningContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Sisa Bon Aktif: ${viewModel.formatCurrency(data.openKasbonTotal)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.extendedColors.onWarningContainer
                            )
                            Text(
                                text = "Dipotong otomatis tiap tutup minggu sesuai nominal cicilan Admin.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.onWarningContainer
                            )
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        if (prevWeekSlip != null) {
                            selectedSlipDetail = prevWeekSlip
                        } else {
                            weekRefMillis = prevWeekBounds.weekStartMillis
                        }
                    },
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_view_previous_week_slip")
                ) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (prevWeekSlip != null) "Lihat slip (${prevWeekBounds.weekCode})" else "Lihat slip minggu sebelumnya",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    selectedSlipDetail?.let { slip ->
        val slipMode = remember(slip, users, technicians) {
            resolveSlipMode(viewModel, slip, users, technicians)
        }
        PayrollSlipDetailDialog(
            slip = slip,
            slipMode = slipMode,
            technicians = technicians,
            pointAdjustments = pointAdjustments,
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { selectedSlipDetail = null }
        )
    }
}

@Composable
internal fun PayrollSlipsHistorySubScreen(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    users: List<User>,
    technicians: List<Technician>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    pointAdjustments: List<PointAdjustment>,
    onBack: () -> Unit
) {
    val myAllSlips = remember(weeklyPayrolls, myTech, currentUser) {
        weeklyPayrolls.filter {
            (myTech != null && it.technicianId == myTech.id) ||
                it.userEmail.equals(currentUser.username, ignoreCase = true)
        }.sortedByDescending { it.weekStartMillis }
    }
    var selectedSlipDetail by remember { mutableStateOf<WeeklyPayrollRecord?>(null) }

    TechnicianSubScreenScaffold(
        title = "Riwayat Slip Gaji",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (myAllSlips.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.Payments,
                        message = "Belum ada slip gaji yang ditutup oleh Admin."
                    )
                }
            } else {
                items(myAllSlips, key = { it.payrollCode }) { slip ->
                    PayrollSlipCard(
                        slip = slip,
                        slipMode = resolveSlipMode(viewModel, slip, users, technicians),
                        isAdmin = false,
                        formatCurrency = viewModel::formatCurrency,
                        onOpenDetail = { selectedSlipDetail = slip },
                        onMarkPaid = {},
                        onDelete = {}
                    )
                }
            }
        }
    }

    selectedSlipDetail?.let { slip ->
        val slipMode = remember(slip, users, technicians) {
            resolveSlipMode(viewModel, slip, users, technicians)
        }
        PayrollSlipDetailDialog(
            slip = slip,
            slipMode = slipMode,
            technicians = technicians,
            pointAdjustments = pointAdjustments,
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { selectedSlipDetail = null }
        )
    }
}

private fun resolveSlipMode(
    viewModel: AppViewModel,
    slip: WeeklyPayrollRecord,
    users: List<User>,
    technicians: List<Technician>
): PayrollMode {
    val userByEmail = slip.userEmail.trim().takeIf { it.isNotBlank() }?.let { email ->
        users.firstOrNull { it.username.trim().equals(email, ignoreCase = true) }
    }
    return if (userByEmail != null) {
        viewModel.payrollModeForUser(userByEmail)
    } else {
        val tech = technicians.firstOrNull { it.id == slip.technicianId }
        if (tech != null) viewModel.payrollModeFor(tech, users) else PayrollMode.FULL
    }
}

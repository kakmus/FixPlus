package com.example.ui.feature.employee

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.example.domain.PayrollCalculationResult
import com.example.domain.PayrollMode
import com.example.domain.WorkWeekBounds
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import kotlinx.coroutines.launch

private data class PayrollPreviewEntry(
    val tech: Technician,
    val mode: PayrollMode,
    val existingSlip: WeeklyPayrollRecord?,
    val calc: PayrollCalculationResult,
    val presentDays: Int,
    val paidLeaveDays: Int,
    val unpaidLeaveDays: Int = 0,
    val totalPoints: Int
)

internal data class EmployeeWeeklyPayrollData(
    val weekBounds: WorkWeekBounds,
    val closedSlip: WeeklyPayrollRecord?,
    val allSlips: List<WeeklyPayrollRecord>,
    val presentDays: Int,
    val paidLeaveDays: Int,
    val unpaidLeaveDays: Int,
    val totalPoints: Int,
    val adjustmentDelta: Int,
    val openKasbonTotal: Double,
    val mode: PayrollMode,
    val isBaseOnly: Boolean,
    val liveCalc: PayrollCalculationResult,
    val dailyRateUsed: Double,
    val pointValueUsed: Double,
    val targetPointsUsed: Int,
    val targetBonusAmountUsed: Double,
    val displayBase: Double,
    val displayPointBonus: Double,
    val displayTargetBonus: Double,
    val displayKasbonDeduction: Double,
    val displayTotal: Double,
    val displayPresent: Int,
    val displayPaidLeave: Int,
    val displayPoints: Int,
    val displayTargetPoints: Int
)

internal fun computeEmployeeWeeklyPayrollData(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    users: List<User>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    repairs: List<RepairRecord>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    pointAdjustments: List<PointAdjustment>,
    payrollConfig: PayrollConfig,
    weekBounds: WorkWeekBounds
): EmployeeWeeklyPayrollData {
    val weekPayrolls = weeklyPayrolls.filter { it.weekCode == weekBounds.weekCode }
    val myClosedForWeek = weekPayrolls.firstOrNull {
        (myTech != null && it.technicianId == myTech.id) ||
            it.userEmail.equals(currentUser.username, ignoreCase = true)
    }
    val myAllSlips = weeklyPayrolls.filter {
        (myTech != null && it.technicianId == myTech.id) ||
            it.userEmail.equals(currentUser.username, ignoreCase = true)
    }.sortedByDescending { it.weekStartMillis }
    val myWeekAtts = attendances.filter { att ->
        att.dateKey in weekBounds.dateKeys && (
            (myTech != null && att.technicianId == myTech.id) ||
                att.userEmail.equals(currentUser.username, ignoreCase = true)
            )
    }.distinctBy { it.dateKey }
    val myRequests = requests.filter {
        (myTech != null && it.technicianId == myTech.id) ||
            it.userEmail.equals(currentUser.username, ignoreCase = true)
    }
    val myPresentKeys = myWeekAtts.map { it.dateKey }.toSet()
    val (paidLeaveDays, unpaidLeaveDays) = EmployeePayrollCalculator.countLeaveDaysInWeek(
        requests = myRequests,
        weekDateKeys = weekBounds.dateKeys,
        presentDateKeys = myPresentKeys
    )
    val myWeekRepairs = repairs.filter { r ->
        val techMatch = (myTech != null && r.technicianId == myTech.id) ||
            (r.technicianId == null && (
                r.technicianName?.trim().equals(currentUser.name.trim(), ignoreCase = true) ||
                    (myTech != null && r.technicianName?.trim().equals(myTech.name.trim(), ignoreCase = true))
                ))
        val ts = r.pointsAwardedAt ?: r.completedAt ?: r.updatedAt
        techMatch && EmployeePayrollCalculator.isCompletedStatus(r.status) && ts in weekBounds.weekStartMillis..weekBounds.weekEndMillis
    }
    val myWeekPointsBreakdown = if (myTech != null) {
        EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
            technician = myTech,
            repairs = repairs,
            adjustments = pointAdjustments,
            weekStartMillis = weekBounds.weekStartMillis,
            weekEndMillis = weekBounds.weekEndMillis,
            config = payrollConfig
        )
    } else {
        val repairPts = myWeekRepairs.sumOf { r ->
            EmployeePayrollCalculator.baseServicePoints(r, payrollConfig)
        }
        com.example.domain.WeeklyPointsBreakdown(
            repairPoints = repairPts,
            adjustmentDelta = 0,
            totalPoints = repairPts,
            completedServicesCount = myWeekRepairs.size
        )
    }
    val myWeekPoints = myWeekPointsBreakdown.totalPoints
    val myWeekAdjustmentDelta = myWeekPointsBreakdown.adjustmentDelta
    val openKasbons = myRequests.filter {
        it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
            it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
            it.remainingAmount > 0.0
    }
    val openKasbonTotal = EmployeePayrollCalculator.totalRemainingKasbon(openKasbons)
    val myMode = if (myTech != null && myTech.userEmail.isNotBlank() &&
        users.any { it.username.trim().equals(myTech.userEmail.trim(), ignoreCase = true) }
    ) {
        viewModel.payrollModeFor(myTech, users)
    } else {
        viewModel.payrollModeForUser(currentUser)
    }
    val isBaseOnly = myMode == PayrollMode.BASE_ONLY
    val liveCalc = EmployeePayrollCalculator.calculateWeeklyPayroll(
        PayrollCalculationInput(
            dailyRate = myTech?.dailyRate ?: 0.0,
            presentDays = myPresentKeys.size,
            paidLeaveDays = paidLeaveDays,
            totalPoints = myWeekPoints,
            pointValue = payrollConfig.pointValue,
            targetPoints = payrollConfig.targetPoints,
            targetBonusAmount = payrollConfig.targetBonusAmount,
            kasbonRemainingBalance = openKasbonTotal,
            configuredWeeklyKasbonDeduction = EmployeePayrollCalculator.totalConfiguredWeeklyDeduction(openKasbons),
            mode = myMode
        )
    )
    return EmployeeWeeklyPayrollData(
        weekBounds = weekBounds,
        closedSlip = myClosedForWeek,
        allSlips = myAllSlips,
        presentDays = myPresentKeys.size,
        paidLeaveDays = paidLeaveDays,
        unpaidLeaveDays = unpaidLeaveDays,
        totalPoints = myWeekPoints,
        adjustmentDelta = myWeekAdjustmentDelta,
        openKasbonTotal = openKasbonTotal,
        mode = myMode,
        isBaseOnly = isBaseOnly,
        liveCalc = liveCalc,
        dailyRateUsed = myClosedForWeek?.snapshotDailyRate ?: (myTech?.dailyRate ?: 0.0),
        pointValueUsed = myClosedForWeek?.snapshotPointValue ?: payrollConfig.pointValue,
        targetPointsUsed = myClosedForWeek?.snapshotTargetPoints ?: payrollConfig.targetPoints,
        targetBonusAmountUsed = myClosedForWeek?.snapshotTargetBonus ?: payrollConfig.targetBonusAmount,
        displayBase = myClosedForWeek?.baseSalary ?: liveCalc.baseSalary,
        displayPointBonus = myClosedForWeek?.pointBonus ?: liveCalc.pointBonus,
        displayTargetBonus = myClosedForWeek?.targetBonus ?: liveCalc.targetBonus,
        displayKasbonDeduction = myClosedForWeek?.kasbonDeduction ?: liveCalc.kasbonDeduction,
        displayTotal = myClosedForWeek?.totalPay ?: liveCalc.totalPay,
        displayPresent = myClosedForWeek?.presentDays ?: myPresentKeys.size,
        displayPaidLeave = myClosedForWeek?.paidLeaveDays ?: paidLeaveDays,
        displayPoints = myClosedForWeek?.totalPoints ?: myWeekPoints,
        displayTargetPoints = myClosedForWeek?.snapshotTargetPoints ?: payrollConfig.targetPoints
    )
}

@Composable
fun EmployeePayrollTab(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    technicians: List<Technician>,
    users: List<User> = emptyList(),
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    repairs: List<RepairRecord>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    payrollConfig: PayrollConfig,
    isAdmin: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var weekRefMillis by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    val weekBounds = remember(weekRefMillis) {
        EmployeePayrollCalculator.getWorkWeekBounds(weekRefMillis)
    }

    var showCloseWeekDialog by remember { mutableStateOf(false) }
    var closeWeekNotes by rememberSaveable { mutableStateOf("") }
    var selectedSlipDetail by remember { mutableStateOf<WeeklyPayrollRecord?>(null) }
    var selectedPayrollDetail by remember { mutableStateOf<PayrollDetailTarget?>(null) }
    var confirmDeleteSlip by remember { mutableStateOf<WeeklyPayrollRecord?>(null) }
    var ownerPaidCashPromptSlip by remember { mutableStateOf<WeeklyPayrollRecord?>(null) }
    val activeCashDrawerSession by viewModel.activeCashDrawerSession.collectAsState()
    val pointAdjustments by viewModel.pointAdjustments.collectAsState()

    val weekPayrolls = remember(weeklyPayrolls, weekBounds.weekCode) {
        weeklyPayrolls.filter { it.weekCode == weekBounds.weekCode }
    }

    val modeForSlip: (WeeklyPayrollRecord) -> PayrollMode = remember(users, technicians) {
        { slip ->
            val userByEmail = slip.userEmail.trim().takeIf { it.isNotBlank() }?.let { email ->
                users.firstOrNull { it.username.trim().equals(email, ignoreCase = true) }
            }
            if (userByEmail != null) {
                viewModel.payrollModeForUser(userByEmail)
            } else {
                val tech = technicians.firstOrNull { it.id == slip.technicianId }
                if (tech != null) viewModel.payrollModeFor(tech, users) else PayrollMode.FULL
            }
        }
    }

    if (!isAdmin) {
        // Non-Admin: strictly sees ONLY own live estimator, closed slips, and own kasbon balance
        val myData = remember(
            currentUser, myTech, users, attendances, requests, repairs,
            weeklyPayrolls, pointAdjustments, payrollConfig, weekBounds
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
                weekBounds = weekBounds
            )
        }
        val myClosedForWeek = myData.closedSlip
        val myAllSlips = myData.allSlips
        val myWeekAdjustmentDelta = myData.adjustmentDelta
        val openKasbonTotal = myData.openKasbonTotal
        val unpaidLeaveDays = myData.unpaidLeaveDays
        val isBaseOnly = myData.isBaseOnly
        val liveCalc = myData.liveCalc
        val myPresentKeysSize = myData.presentDays
        val paidLeaveDays = myData.paidLeaveDays
        val myWeekPoints = myData.totalPoints

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                WeekNavigatorCard(
                    weekCode = weekBounds.weekCode,
                    mondayKey = weekBounds.mondayDateKey,
                    saturdayKey = weekBounds.saturdayDateKey,
                    onPrev = {
                        weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(weekBounds.weekStartMillis, -1).weekStartMillis
                    },
                    onNext = {
                        weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(weekBounds.weekStartMillis, 1).weekStartMillis
                    }
                )
            }

            item {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_my_weekly_payroll")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val isClosed = myClosedForWeek != null
                        val statusText = when {
                            myClosedForWeek == null -> "ESTIMASI BERJALAN"
                            myClosedForWeek.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID -> "DIBAYAR"
                            else -> "TERTUTUP"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = if (isClosed) "Slip Gaji Minggu Ini" else "Estimasi Pendapatan Saya",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Dibayar setiap Sabtu • Tarif ${viewModel.formatCurrency(myClosedForWeek?.snapshotDailyRate ?: (myTech?.dailyRate ?: 0.0))}/hari",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            PayrollStatusBadge(statusText)
                        }

                        val displayBase = myClosedForWeek?.baseSalary ?: liveCalc.baseSalary
                        val displayPointBonus = myClosedForWeek?.pointBonus ?: liveCalc.pointBonus
                        val displayTargetBonus = myClosedForWeek?.targetBonus ?: liveCalc.targetBonus
                        val displayKasbonCut = myClosedForWeek?.kasbonDeduction ?: liveCalc.kasbonDeduction
                        val displayTotal = myClosedForWeek?.totalPay ?: liveCalc.totalPay
                        val displayPresent = myClosedForWeek?.presentDays ?: myPresentKeysSize
                        val displayPaidLeave = myClosedForWeek?.paidLeaveDays ?: paidLeaveDays
                        val displayPoints = myClosedForWeek?.totalPoints ?: myWeekPoints
                        val displayTargetPts = myClosedForWeek?.snapshotTargetPoints ?: payrollConfig.targetPoints

                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (isClosed) "Total Diterima" else "Estimasi Total Diterima",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = viewModel.formatCurrency(displayTotal),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        PayrollBreakdownRow("Hadir + Izin Dibayar", "$displayPresent + $displayPaidLeave hari")
                        PayrollBreakdownRow("Gaji Pokok", viewModel.formatCurrency(displayBase))
                        if (isBaseOnly) {
                            Text(
                                text = "Gaji pokok = hari hadir x tarif harian",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            PayrollBreakdownRow("Poin Servis ($displayPoints pt)", viewModel.formatCurrency(displayPointBonus))
                            if (myClosedForWeek == null && myWeekAdjustmentDelta != 0) {
                                val adjText = if (myWeekAdjustmentDelta > 0) "+$myWeekAdjustmentDelta pt" else "$myWeekAdjustmentDelta pt"
                                PayrollBreakdownRow(
                                    "Penyesuaian poin",
                                    adjText,
                                    valueColor = if (myWeekAdjustmentDelta > 0) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error
                                )
                            }
                            PayrollBreakdownRow(
                                "Bonus Target (>= $displayTargetPts pt)",
                                viewModel.formatCurrency(displayTargetBonus)
                            )
                        }
                        if (displayKasbonCut > 0.0) {
                            PayrollBreakdownRow(
                                "Potongan Kasbon",
                                "- ${viewModel.formatCurrency(displayKasbonCut)}",
                                valueColor = MaterialTheme.colorScheme.error
                            )
                        }
                        if (unpaidLeaveDays > 0 && myClosedForWeek == null) {
                            Text(
                                text = "Catatan: $unpaidLeaveDays hari izin tanpa bayar tidak dihitung ke gaji pokok.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (myClosedForWeek != null) {
                            OutlinedButton(
                                onClick = { selectedSlipDetail = myClosedForWeek },
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Lihat Detail Slip")
                            }
                        }
                    }
                }
            }

            if (openKasbonTotal > 0.0) {
                item {
                    Card(
                        shape = RadiusMedium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.warningContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Sisa Kasbon Aktif: ${viewModel.formatCurrency(openKasbonTotal)}",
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
                Text(
                    text = "Riwayat Slip Gaji Saya",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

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
                        slipMode = modeForSlip(slip),
                        isAdmin = false,
                        formatCurrency = viewModel::formatCurrency,
                        onOpenDetail = { selectedSlipDetail = slip },
                        onMarkPaid = {},
                        onDelete = {}
                    )
                }
            }
        }
    } else {
        // Admin View: Week Navigator + Check/Close Week Action + Separated Gaji Karyawan & Gaji Owner
        val livePreviews = remember(technicians, users, attendances, requests, repairs, pointAdjustments, payrollConfig, weekBounds, weekPayrolls) {
            technicians.map { tech ->
                val mode = viewModel.payrollModeFor(tech, users)
                val existingSlip = weekPayrolls.firstOrNull {
                    it.technicianId == tech.id ||
                        (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                }
                val techAtts = attendances.filter { att ->
                    att.dateKey in weekBounds.dateKeys && (
                        att.technicianId == tech.id ||
                            (tech.userEmail.isNotBlank() && att.userEmail.equals(tech.userEmail, ignoreCase = true))
                        )
                }.distinctBy { it.dateKey }
                val presentKeys = techAtts.map { it.dateKey }.toSet()
                val techReqs = requests.filter {
                    it.technicianId == tech.id ||
                        (tech.userEmail.isNotBlank() && it.userEmail.equals(tech.userEmail, ignoreCase = true))
                }
                val (paidLeave, unpaidLeave) = EmployeePayrollCalculator.countLeaveDaysInWeek(techReqs, weekBounds.dateKeys, presentKeys)
                val pts = if (mode == PayrollMode.FULL) {
                    EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
                        technician = tech,
                        repairs = repairs,
                        adjustments = pointAdjustments,
                        weekStartMillis = weekBounds.weekStartMillis,
                        weekEndMillis = weekBounds.weekEndMillis,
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
                val res = EmployeePayrollCalculator.calculateWeeklyPayroll(
                    PayrollCalculationInput(
                        dailyRate = tech.dailyRate,
                        presentDays = presentKeys.size,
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
                PayrollPreviewEntry(
                    tech = tech,
                    mode = mode,
                    existingSlip = existingSlip,
                    calc = res,
                    presentDays = presentKeys.size,
                    paidLeaveDays = paidLeave,
                    unpaidLeaveDays = unpaidLeave,
                    totalPoints = pts
                )
            }
        }

        val employeePreviews = remember(livePreviews) { livePreviews.filter { it.mode != PayrollMode.OWNER } }
        val ownerPreviews = remember(livePreviews) { livePreviews.filter { it.mode == PayrollMode.OWNER } }
        val employeePreviewSubtotal = remember(employeePreviews) {
            employeePreviews.sumOf { entry ->
                if (entry.existingSlip?.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID) {
                    entry.existingSlip.totalPay
                } else {
                    entry.calc.totalPay
                }
            }
        }
        val ownerPreviewTotal = remember(ownerPreviews) {
            ownerPreviews.sumOf { entry ->
                if (entry.existingSlip?.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID) {
                    entry.existingSlip.totalPay
                } else {
                    entry.calc.totalPay
                }
            }
        }

        val employeeClosedSlips = remember(weekPayrolls, modeForSlip) {
            weekPayrolls.filter { modeForSlip(it) != PayrollMode.OWNER }.sortedBy { it.technicianName }
        }
        val ownerClosedSlips = remember(weekPayrolls, modeForSlip) {
            weekPayrolls.filter { modeForSlip(it) == PayrollMode.OWNER }.sortedBy { it.technicianName }
        }
        val employeeClosedTotal = remember(employeeClosedSlips) { employeeClosedSlips.sumOf { it.totalPay } }
        val employeePaidTotal = remember(employeeClosedSlips) {
            employeeClosedSlips.filter { it.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID }.sumOf { it.totalPay }
        }
        val ownerClosedTotal = remember(ownerClosedSlips) { ownerClosedSlips.sumOf { it.totalPay } }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                WeekNavigatorCard(
                    weekCode = weekBounds.weekCode,
                    mondayKey = weekBounds.mondayDateKey,
                    saturdayKey = weekBounds.saturdayDateKey,
                    onPrev = {
                        weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(weekBounds.weekStartMillis, -1).weekStartMillis
                    },
                    onNext = {
                        weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(weekBounds.weekStartMillis, 1).weekStartMillis
                    }
                )
            }

            item {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_admin_payroll_summary")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Rekap Gaji Mingguan (${weekBounds.weekCode})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RadiusMedium)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = if (weekPayrolls.isNotEmpty()) "Total Gaji Karyawan" else "Est. Gaji Karyawan",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = viewModel.formatCurrency(if (weekPayrolls.isNotEmpty()) employeeClosedTotal else employeePreviewSubtotal),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (weekPayrolls.isNotEmpty()) "${employeeClosedSlips.size} karyawan" else "${employeePreviews.size} karyawan (cek)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RadiusMedium)
                                    .padding(10.dp)
                            ) {
                                Text("Sudah Dibayar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(viewModel.formatCurrency(employeePaidTotal), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${employeeClosedSlips.count { it.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID }}/${employeeClosedSlips.size} lunas",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (ownerClosedSlips.isNotEmpty() || ownerPreviews.isNotEmpty()) {
                            Surface(
                                shape = RadiusMedium,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Gaji Owner (Terpisah)",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = viewModel.formatCurrency(if (ownerClosedSlips.isNotEmpty()) ownerClosedTotal else ownerPreviewTotal),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { showCloseWeekDialog = true },
                            enabled = technicians.isNotEmpty(),
                            shape = RadiusMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_close_week_dialog")
                        ) {
                            Icon(Icons.Default.Paid, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (weekPayrolls.isEmpty()) "Cek & Tutup Minggu" else "Cek / Hitung Ulang Minggu",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (weekPayrolls.isEmpty()) {
                if (livePreviews.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Default.Payments,
                            message = "Minggu ${weekBounds.weekCode} belum ditutup. Tekan 'Cek & Tutup Minggu' pada hari Sabtu untuk mengunci snapshot gaji."
                        )
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Gaji Karyawan (Cek Sebelum Tutup)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Subtotal: ${viewModel.formatCurrency(employeePreviewSubtotal)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    items(employeePreviews.sortedBy { it.tech.name }, key = { "prev_emp_${it.tech.id}" }) { entry ->
                        PayrollPreviewRowCard(
                            entry = entry,
                            formatCurrency = viewModel::formatCurrency,
                            onClick = {
                                selectedPayrollDetail = if (entry.existingSlip?.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID) {
                                    PayrollDetailTarget.Final(
                                        slip = entry.existingSlip,
                                        fallbackTech = entry.tech,
                                        mode = entry.mode,
                                        weekBounds = weekBounds
                                    )
                                } else {
                                    PayrollDetailTarget.Draft(
                                        tech = entry.tech,
                                        mode = entry.mode,
                                        calc = entry.calc,
                                        presentDays = entry.presentDays,
                                        paidLeaveDays = entry.paidLeaveDays,
                                        unpaidLeaveDays = entry.unpaidLeaveDays,
                                        totalPoints = entry.totalPoints,
                                        weekBounds = weekBounds,
                                        payrollConfig = payrollConfig
                                    )
                                }
                            }
                        )
                    }
                    if (ownerPreviews.isNotEmpty()) {
                        item {
                            Text(
                                text = "Gaji Owner",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(ownerPreviews.sortedBy { it.tech.name }, key = { "prev_own_${it.tech.id}" }) { entry ->
                            PayrollPreviewRowCard(
                                entry = entry,
                                formatCurrency = viewModel::formatCurrency,
                                onClick = {
                                    selectedPayrollDetail = if (entry.existingSlip?.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID) {
                                        PayrollDetailTarget.Final(
                                            slip = entry.existingSlip,
                                            fallbackTech = entry.tech,
                                            mode = entry.mode,
                                            weekBounds = weekBounds
                                        )
                                    } else {
                                        PayrollDetailTarget.Draft(
                                            tech = entry.tech,
                                            mode = entry.mode,
                                            calc = entry.calc,
                                            presentDays = entry.presentDays,
                                            paidLeaveDays = entry.paidLeaveDays,
                                            unpaidLeaveDays = entry.unpaidLeaveDays,
                                            totalPoints = entry.totalPoints,
                                            weekBounds = weekBounds,
                                            payrollConfig = payrollConfig
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            } else {
                if (employeeClosedSlips.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Gaji Karyawan",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Subtotal: ${viewModel.formatCurrency(employeeClosedTotal)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    items(employeeClosedSlips, key = { it.payrollCode }) { slip ->
                        PayrollSlipCard(
                            slip = slip,
                            slipMode = modeForSlip(slip),
                            isAdmin = true,
                            formatCurrency = viewModel::formatCurrency,
                            onOpenDetail = {
                                selectedPayrollDetail = PayrollDetailTarget.Final(
                                    slip = slip,
                                    fallbackTech = technicians.firstOrNull { it.id == slip.technicianId },
                                    mode = modeForSlip(slip),
                                    weekBounds = weekBounds
                                )
                            },
                            onMarkPaid = {
                                scope.launch {
                                    val res = viewModel.markWeeklyPayrollPaid(slip)
                                    res.onSuccess {
                                        Toast.makeText(context, "Gaji ${slip.technicianName} ditandai DIBAYAR.", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.localizedMessage ?: "Gagal memproses", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onDelete = { confirmDeleteSlip = slip }
                        )
                    }
                }
                if (ownerClosedSlips.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Gaji Owner",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = viewModel.formatCurrency(ownerClosedTotal),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    items(ownerClosedSlips, key = { it.payrollCode }) { slip ->
                        PayrollSlipCard(
                            slip = slip,
                            slipMode = PayrollMode.OWNER,
                            isAdmin = true,
                            formatCurrency = viewModel::formatCurrency,
                            onOpenDetail = {
                                selectedPayrollDetail = PayrollDetailTarget.Final(
                                    slip = slip,
                                    fallbackTech = technicians.firstOrNull { it.id == slip.technicianId },
                                    mode = PayrollMode.OWNER,
                                    weekBounds = weekBounds
                                )
                            },
                            onMarkPaid = {
                                scope.launch {
                                    val res = viewModel.markWeeklyPayrollPaid(slip)
                                    res.onSuccess { paid ->
                                        Toast.makeText(context, "Gaji ${slip.technicianName} ditandai DIBAYAR.", Toast.LENGTH_SHORT).show()
                                        ownerPaidCashPromptSlip = paid
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.localizedMessage ?: "Gagal memproses", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onDelete = { confirmDeleteSlip = slip }
                        )
                    }
                }
            }
        }

        if (showCloseWeekDialog) {
            AlertDialog(
                onDismissRequest = { showCloseWeekDialog = false },
                title = { Text("Tutup Minggu ${weekBounds.weekCode}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Cek rincian sebelum tutup. Snapshot tarif & aturan saat ini akan dikunci ke slip. Slip yang sudah berstatus DIBAYAR otomatis dilewati.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (employeePreviews.isNotEmpty()) {
                            Text(
                                text = "Gaji Karyawan",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            employeePreviews.forEach { entry ->
                                PayrollPreviewRowCard(entry = entry, formatCurrency = viewModel::formatCurrency)
                            }
                            Surface(
                                shape = RadiusSmall,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Subtotal Gaji Karyawan",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = viewModel.formatCurrency(employeePreviewSubtotal),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        if (ownerPreviews.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Gaji Owner",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            ownerPreviews.forEach { entry ->
                                PayrollPreviewRowCard(entry = entry, formatCurrency = viewModel::formatCurrency)
                            }
                        }

                        OutlinedTextField(
                            value = closeWeekNotes,
                            onValueChange = { closeWeekNotes = it },
                            label = { Text("Catatan Tutup Minggu (Opsional)") },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                val res = viewModel.closeWorkWeek(weekBounds = weekBounds, notes = closeWeekNotes)
                                res.onSuccess { list ->
                                    closeWeekNotes = ""
                                    showCloseWeekDialog = false
                                    Toast.makeText(context, "Berhasil menutup ${list.size} slip gaji ${weekBounds.weekCode}.", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Gagal menutup minggu", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_confirm_close_week")
                    ) {
                        Text("Tutup & Simpan")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCloseWeekDialog = false }) {
                        Text("Batal")
                    }
                }
            )
        }
    }

    selectedSlipDetail?.let { slip ->
        PayrollSlipDetailDialog(
            slip = slip,
            slipMode = modeForSlip(slip),
            technicians = technicians,
            pointAdjustments = pointAdjustments,
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { selectedSlipDetail = null }
        )
    }

    selectedPayrollDetail?.let { detailTarget ->
        PayrollDetailSheet(
            target = detailTarget,
            attendances = attendances,
            requests = requests,
            repairs = repairs,
            pointAdjustments = pointAdjustments,
            technicians = technicians,
            payrollConfig = payrollConfig,
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { selectedPayrollDetail = null }
        )
    }

    confirmDeleteSlip?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteSlip = null },
            title = { Text("Hapus Slip Gaji?") },
            text = {
                Text("Slip gaji ${target.technicianName} (${target.weekCode}) akan dihapus dan potongan kasbon terkait dikembalikan. Lanjutkan?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val res = viewModel.deleteWeeklyPayroll(target)
                            confirmDeleteSlip = null
                            res.onSuccess {
                                Toast.makeText(context, "Slip dihapus & saldo kasbon dipulihkan.", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.localizedMessage ?: "Gagal menghapus slip", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteSlip = null }) {
                    Text("Batal")
                }
            }
        )
    }

    ownerPaidCashPromptSlip?.let { paidSlip ->
        val activeSessionSnapshot = activeCashDrawerSession
        AlertDialog(
            onDismissRequest = { ownerPaidCashPromptSlip = null },
            title = { Text("Catat ke Kas Laci?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Catat sebagai kas keluar dari shift aktif?")
                    Text(
                        text = "Kategori: Gaji Owner • Nominal: ${viewModel.formatCurrency(paidSlip.totalPay)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (activeSessionSnapshot != null) {
                            "Shift aktif: ${activeSessionSnapshot.sessionCode}"
                        } else {
                            "Belum ada shift kas laci yang aktif saat ini."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val currentSession = viewModel.activeCashDrawerSession.value ?: activeCashDrawerSession
                        if (currentSession == null) {
                            ownerPaidCashPromptSlip = null
                            Toast.makeText(
                                context,
                                "Tidak ada shift kas laci aktif, pencatatan kas keluar dilewati.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else if (paidSlip.totalPay <= 0.0) {
                            ownerPaidCashPromptSlip = null
                            Toast.makeText(
                                context,
                                "Nominal gaji owner Rp 0, pencatatan kas keluar dilewati.",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            scope.launch {
                                val moveRes = viewModel.addCashDrawerMovement(
                                    sessionCode = currentSession.sessionCode,
                                    type = "OUT",
                                    amount = paidSlip.totalPay,
                                    category = "Gaji Owner",
                                    notes = "Gaji Owner ${paidSlip.technicianName} (${paidSlip.weekCode})"
                                )
                                ownerPaidCashPromptSlip = null
                                moveRes.onSuccess {
                                    Toast.makeText(
                                        context,
                                        "Kas keluar Gaji Owner ${viewModel.formatCurrency(paidSlip.totalPay)} dicatat.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "Gagal mencatat kas keluar.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("btn_confirm_owner_cash_out")
                ) {
                    Text("Ya")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { ownerPaidCashPromptSlip = null },
                    modifier = Modifier.testTag("btn_skip_owner_cash_out")
                ) {
                    Text("Tidak")
                }
            }
        )
    }
}

@Composable
internal fun PayrollSlipDetailDialog(
    slip: WeeklyPayrollRecord,
    slipMode: PayrollMode,
    technicians: List<Technician>,
    pointAdjustments: List<PointAdjustment>,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val slipTechIds = remember(slip, technicians) {
        buildSet {
            add(slip.technicianId)
            technicians.filter { t ->
                (slip.userEmail.isNotBlank() && t.userEmail.equals(slip.userEmail, ignoreCase = true)) ||
                    t.name.trim().equals(slip.technicianName.trim(), ignoreCase = true)
            }.forEach { add(it.id) }
        }
    }
    val slipAdjDelta = remember(pointAdjustments, slipTechIds, slip.weekStartMillis, slip.weekEndMillis) {
        pointAdjustments
            .filter { it.technicianId in slipTechIds && it.createdAt in slip.weekStartMillis..slip.weekEndMillis }
            .sumOf { it.deltaPoints }
    }
    val slipAdjFormatted = when {
        slipAdjDelta > 0 -> "+$slipAdjDelta pt"
        slipAdjDelta < 0 -> "$slipAdjDelta pt"
        else -> "0 pt"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Detail Slip Gaji • ${slip.technicianName}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PayrollBreakdownRow("Minggu", slip.weekCode)
                PayrollBreakdownRow("Status", slip.status)
                when (slipMode) {
                    PayrollMode.OWNER -> {
                        PayrollBreakdownRow("Peran", "Pemilik (gaji tetap)")
                        PayrollBreakdownRow("Tarif Snapshot", "${formatCurrency(slip.snapshotDailyRate)}/hari (dibayar 6 hari per minggu)")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PayrollBreakdownRow("Gaji Pokok (6 hari)", formatCurrency(slip.baseSalary))
                        PayrollBreakdownRow("TOTAL DITERIMA", formatCurrency(slip.totalPay), valueColor = MaterialTheme.colorScheme.primary)
                    }
                    PayrollMode.BASE_ONLY -> {
                        PayrollBreakdownRow("Peran", "Kasir")
                        PayrollBreakdownRow("Tarif Snapshot", "${formatCurrency(slip.snapshotDailyRate)}/hari")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PayrollBreakdownRow("Hadir / Telat", "${slip.presentDays} hari (${slip.lateDays} telat)")
                        PayrollBreakdownRow("Izin Dibayar / Tidak", "${slip.paidLeaveDays} / ${slip.unpaidLeaveDays} hari")
                        PayrollBreakdownRow("Tidak Masuk", "${slip.absentDays} hari")
                        Text(
                            text = "Gaji pokok = hari hadir x tarif harian",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PayrollBreakdownRow("Gaji Pokok", formatCurrency(slip.baseSalary))
                        PayrollBreakdownRow("Potongan Kasbon", "- ${formatCurrency(slip.kasbonDeduction)}", valueColor = MaterialTheme.colorScheme.error)
                        PayrollBreakdownRow("TOTAL DITERIMA", formatCurrency(slip.totalPay), valueColor = MaterialTheme.colorScheme.primary)
                    }
                    PayrollMode.FULL -> {
                        PayrollBreakdownRow("Tarif Snapshot", "${formatCurrency(slip.snapshotDailyRate)}/hari")
                        PayrollBreakdownRow("Nilai Poin Snapshot", "${formatCurrency(slip.snapshotPointValue)}/pt")
                        PayrollBreakdownRow("Target Snapshot", "${slip.snapshotTargetPoints} pt (${formatCurrency(slip.snapshotTargetBonus)})")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PayrollBreakdownRow("Hadir / Telat", "${slip.presentDays} hari (${slip.lateDays} telat)")
                        PayrollBreakdownRow("Izin Dibayar / Tidak", "${slip.paidLeaveDays} / ${slip.unpaidLeaveDays} hari")
                        PayrollBreakdownRow("Tidak Masuk", "${slip.absentDays} hari")
                        PayrollBreakdownRow("Servis Selesai & Poin", "${slip.completedServicesCount} servis (${slip.totalPoints} pt)")
                        PayrollBreakdownRow(
                            "Penyesuaian poin",
                            slipAdjFormatted,
                            valueColor = when {
                                slipAdjDelta > 0 -> MaterialTheme.extendedColors.success
                                slipAdjDelta < 0 -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PayrollBreakdownRow("Gaji Pokok", formatCurrency(slip.baseSalary))
                        PayrollBreakdownRow("Bonus Poin", formatCurrency(slip.pointBonus))
                        PayrollBreakdownRow("Bonus Target", formatCurrency(slip.targetBonus))
                        PayrollBreakdownRow("Potongan Kasbon", "- ${formatCurrency(slip.kasbonDeduction)}", valueColor = MaterialTheme.colorScheme.error)
                        PayrollBreakdownRow("TOTAL DITERIMA", formatCurrency(slip.totalPay), valueColor = MaterialTheme.colorScheme.primary)
                    }
                }
                if (slip.notes.isNotBlank()) {
                    Text("Catatan: ${slip.notes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (slip.closedBy.isNotBlank()) {
                    Text("Ditutup oleh: ${slip.closedBy} (${formatDateTimeShort(slip.closedAt)})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!slip.paidBy.isNullOrBlank() && slip.paidAt != null) {
                    Text("Dibayar oleh: ${slip.paidBy} (${formatDateTimeShort(slip.paidAt)})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val slipText = buildString {
                        appendLine("SLIP GAJI MINGGUAN (${slip.weekCode})")
                        appendLine("Nama: ${slip.technicianName}")
                        appendLine("Status: ${slip.status}")
                        when (slipMode) {
                            PayrollMode.OWNER -> {
                                appendLine("Peran: Pemilik (gaji tetap, dibayar 6 hari per minggu)")
                                appendLine("Gaji Pokok: ${formatCurrency(slip.baseSalary)}")
                            }
                            PayrollMode.BASE_ONLY -> {
                                appendLine("Hadir: ${slip.presentDays} hr | Izin Dibayar: ${slip.paidLeaveDays} hr")
                                appendLine("Gaji Pokok: ${formatCurrency(slip.baseSalary)}")
                                appendLine("Potongan Kasbon: -${formatCurrency(slip.kasbonDeduction)}")
                            }
                            PayrollMode.FULL -> {
                                appendLine("Hadir: ${slip.presentDays} hr | Izin Dibayar: ${slip.paidLeaveDays} hr | Poin: ${slip.totalPoints} pt")
                                appendLine("Penyesuaian poin: $slipAdjFormatted")
                                appendLine("Gaji Pokok: ${formatCurrency(slip.baseSalary)}")
                                appendLine("Bonus Poin: ${formatCurrency(slip.pointBonus)}")
                                appendLine("Bonus Target: ${formatCurrency(slip.targetBonus)}")
                                appendLine("Potongan Kasbon: -${formatCurrency(slip.kasbonDeduction)}")
                            }
                        }
                        appendLine("TOTAL DITERIMA: ${formatCurrency(slip.totalPay)}")
                    }
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Slip Gaji ${slip.technicianName}", slipText))
                    Toast.makeText(context, "Slip gaji disalin ke clipboard.", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Salin Slip")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Tutup")
            }
        }
    )
}

@Composable
internal fun WeekNavigatorCard(
    weekCode: String,
    mondayKey: String,
    saturdayKey: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    nextEnabled: Boolean = true
) {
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
            IconButton(onClick = onPrev, modifier = Modifier.testTag("btn_payroll_prev_week")) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Minggu Sebelumnya")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    text = "Minggu Kerja $weekCode (Senin–Sabtu)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$mondayKey s/d $saturdayKey",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onNext,
                enabled = nextEnabled,
                modifier = Modifier.testTag("btn_payroll_next_week")
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Minggu Berikutnya")
            }
        }
    }
}

@Composable
private fun PayrollPreviewRowCard(
    entry: PayrollPreviewEntry,
    formatCurrency: (Double) -> String,
    onClick: (() -> Unit)? = null
) {
    val isLockedPaid = entry.existingSlip?.status == EmployeePayrollCalculator.PAYROLL_STATUS_PAID
    val displayPay = if (isLockedPaid) entry.existingSlip!!.totalPay else entry.calc.totalPay
    Surface(
        shape = RadiusSmall,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (onClick != null) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clickable(onClick = onClick)
                        .testTag("payroll_preview_${entry.tech.id}")
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.tech.name,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (entry.tech.dailyRate <= 0.0) {
                            Surface(
                                shape = RadiusSmall,
                                color = MaterialTheme.extendedColors.warningContainer
                            ) {
                                Text(
                                    text = "Tarif belum diisi",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.extendedColors.onWarningContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = if (isLockedPaid) "DIBAYAR (Terkunci) • ${formatCurrency(displayPay)}" else formatCurrency(displayPay),
                        fontWeight = FontWeight.Bold,
                        color = if (isLockedPaid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                val subText = when (entry.mode) {
                    PayrollMode.OWNER -> "Pemilik (gaji tetap) • dibayar 6 hari per minggu (${formatCurrency(entry.tech.dailyRate)}/hari)"
                    PayrollMode.BASE_ONLY -> "Kasir • Hadir ${entry.presentDays} + Izin ${entry.paidLeaveDays} hr • Potong kasbon ${formatCurrency(entry.calc.kasbonDeduction)}"
                    PayrollMode.FULL -> "Teknisi • Hadir ${entry.presentDays} + Izin ${entry.paidLeaveDays} hr • ${entry.totalPoints} pt • Potong kasbon ${formatCurrency(entry.calc.kasbonDeduction)}"
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onClick != null) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Lihat rincian gaji ${entry.tech.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun PayrollSlipCard(
    slip: WeeklyPayrollRecord,
    slipMode: PayrollMode = PayrollMode.FULL,
    isAdmin: Boolean,
    formatCurrency: (Double) -> String,
    onOpenDetail: () -> Unit,
    onMarkPaid: () -> Unit,
    onDelete: () -> Unit
) {
    val isPaid = slip.status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (isPaid) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail)
            .testTag("payroll_slip_${slip.payrollCode}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = slip.technicianName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (slip.snapshotDailyRate <= 0.0) {
                            Surface(
                                shape = RadiusSmall,
                                color = MaterialTheme.extendedColors.warningContainer
                            ) {
                                Text(
                                    text = "Tarif belum diisi",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.extendedColors.onWarningContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = when (slipMode) {
                            PayrollMode.OWNER -> "${slip.weekCode} • Pemilik (gaji tetap 6 hari)"
                            PayrollMode.BASE_ONLY -> "${slip.weekCode} • Hadir ${slip.presentDays} hr, Izin ${slip.paidLeaveDays} hr"
                            PayrollMode.FULL -> "${slip.weekCode} • Hadir ${slip.presentDays} hr, Izin ${slip.paidLeaveDays} hr, ${slip.totalPoints} pt"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                PayrollStatusBadge(slip.status)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Total Diterima", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = formatCurrency(slip.totalPay),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (slipMode == PayrollMode.OWNER) "Tetap 6 hari ${formatCurrency(slip.baseSalary)}" else "Pokok ${formatCurrency(slip.baseSalary)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    when (slipMode) {
                        PayrollMode.OWNER -> {
                            Text(
                                text = "dibayar 6 hari per minggu",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        PayrollMode.BASE_ONLY -> {
                            if (slip.kasbonDeduction > 0.0) {
                                Text(
                                    text = "Kasbon -${formatCurrency(slip.kasbonDeduction)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        PayrollMode.FULL -> {
                            Text(
                                text = "Bonus ${formatCurrency(slip.pointBonus + slip.targetBonus)}" +
                                    if (slip.kasbonDeduction > 0.0) " • Kasbon -${formatCurrency(slip.kasbonDeduction)}" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (isAdmin) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isPaid) {
                        Button(
                            onClick = onMarkPaid,
                            shape = RadiusMedium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_mark_paid_${slip.payrollCode}")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tandai Dibayar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Hapus slip ${slip.technicianName}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Dibayar & Terkunci (${slip.paidBy ?: "Admin"})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PayrollStatusBadge(status: String) {
    val isPaid = status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_PAID, ignoreCase = true)
    val isClosed = status.equals(EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED, ignoreCase = true)
    Surface(
        shape = RadiusSmall,
        color = when {
            isPaid -> MaterialTheme.extendedColors.successContainer
            isClosed -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.extendedColors.infoContainer
        }
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = when {
                isPaid -> MaterialTheme.extendedColors.onSuccessContainer
                isClosed -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.extendedColors.onInfoContainer
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

@Composable
internal fun PayrollBreakdownRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

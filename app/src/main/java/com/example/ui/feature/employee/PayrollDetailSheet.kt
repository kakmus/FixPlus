package com.example.ui.feature.employee

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.data.WeeklyPayrollRecord
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationResult
import com.example.domain.PayrollMode
import com.example.domain.WorkWeekBounds
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import org.json.JSONArray
import java.util.Locale

internal sealed interface PayrollDetailTarget {
    data class Draft(
        val tech: Technician,
        val mode: PayrollMode,
        val calc: PayrollCalculationResult,
        val presentDays: Int,
        val paidLeaveDays: Int,
        val unpaidLeaveDays: Int,
        val totalPoints: Int,
        val weekBounds: WorkWeekBounds,
        val payrollConfig: PayrollConfig
    ) : PayrollDetailTarget

    data class Final(
        val slip: WeeklyPayrollRecord?,
        val fallbackTech: Technician?,
        val mode: PayrollMode,
        val weekBounds: WorkWeekBounds
    ) : PayrollDetailTarget
}

internal data class DailyAttendanceDetailItem(
    val dateKey: String,
    val attendance: EmployeeAttendance?,
    val leaveRequest: EmployeeRequest?
)

internal data class PayrollServiceLineItem(
    val repairId: Int,
    val serviceId: String,
    val title: String,
    val customerName: String,
    val points: Int,
    val amount: Double
)

internal data class PayrollKasbonLineItem(
    val label: String,
    val amount: Double
)

internal data class PayrollDetailUiModel(
    val employeeName: String,
    val roleLabel: String,
    val mode: PayrollMode,
    val weekCode: String,
    val mondayDateKey: String,
    val saturdayDateKey: String,
    val statusLabel: String,
    val isFinal: Boolean,
    val hasMissingSnapshot: Boolean,
    val snapshotMissingTotal: Boolean,
    val snapshotWarningMessage: String?,
    val dailyRate: Double,
    val presentDays: Int,
    val lateDays: Int,
    val paidLeaveDays: Int,
    val unpaidLeaveDays: Int,
    val absentDays: Int,
    val dailyAttendanceItems: List<DailyAttendanceDetailItem>,
    val hasAnyAttendanceOrLeaveData: Boolean,
    val baseSalaryDaysLabel: String,
    val baseSalary: Double,
    val serviceItems: List<PayrollServiceLineItem>,
    val totalPoints: Int,
    val pointValue: Double,
    val pointBonus: Double,
    val targetPoints: Int,
    val targetBonusConfigAmount: Double,
    val targetBonus: Double,
    val pointAdjustmentItems: List<PointAdjustment>,
    val kasbonDeduction: Double,
    val kasbonItems: List<PayrollKasbonLineItem>,
    val roundingAmount: Double,
    val totalPay: Double,
    val slipNotes: String,
    val closedBy: String,
    val closedAt: Long,
    val paidBy: String?,
    val paidAt: Long?
)

internal fun roleLabelForMode(mode: PayrollMode): String = when (mode) {
    PayrollMode.FULL -> "Teknisi"
    PayrollMode.BASE_ONLY -> "Kasir"
    PayrollMode.OWNER -> "Owner (Admin)"
}

/**
 * Menyusun data tampilan PayrollDetailSheet dari hasil kalkulator / snapshot yang sudah ada.
 * Tidak menghitung ulang rumus gaji maupun total akhir.
 */
internal fun buildPayrollDetailUiModel(
    target: PayrollDetailTarget,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    repairs: List<RepairRecord>,
    pointAdjustments: List<PointAdjustment>,
    technicians: List<Technician>,
    payrollConfig: PayrollConfig
): PayrollDetailUiModel {
    val weekBounds = when (target) {
        is PayrollDetailTarget.Draft -> target.weekBounds
        is PayrollDetailTarget.Final -> target.slip?.let {
            if (it.weekStartMillis > 0L) EmployeePayrollCalculator.getWorkWeekBounds(it.weekStartMillis) else target.weekBounds
        } ?: target.weekBounds
    }
    val mode = when (target) {
        is PayrollDetailTarget.Draft -> target.mode
        is PayrollDetailTarget.Final -> target.mode
    }
    val employeeName = when (target) {
        is PayrollDetailTarget.Draft -> target.tech.name
        is PayrollDetailTarget.Final -> target.slip?.technicianName ?: target.fallbackTech?.name ?: "Karyawan"
    }
    val userEmail = when (target) {
        is PayrollDetailTarget.Draft -> target.tech.userEmail
        is PayrollDetailTarget.Final -> target.slip?.userEmail ?: target.fallbackTech?.userEmail.orEmpty()
    }
    val primaryTechId = when (target) {
        is PayrollDetailTarget.Draft -> target.tech.id
        is PayrollDetailTarget.Final -> target.slip?.technicianId ?: target.fallbackTech?.id ?: 0
    }
    val matchedTechIds = buildSet {
        if (primaryTechId > 0) add(primaryTechId)
        if (target is PayrollDetailTarget.Final) {
            technicians.filter { t ->
                (userEmail.isNotBlank() && t.userEmail.equals(userEmail, ignoreCase = true)) ||
                    t.name.trim().equals(employeeName.trim(), ignoreCase = true)
            }.forEach { add(it.id) }
        }
    }

    val matchingAtts = attendances.filter { att ->
        att.dateKey in weekBounds.dateKeys && (
            att.technicianId in matchedTechIds ||
                (userEmail.isNotBlank() && att.userEmail.equals(userEmail, ignoreCase = true))
            )
    }.distinctBy { it.dateKey }.associateBy { it.dateKey }

    val matchingLeaves = requests.filter { req ->
        req.type == EmployeePayrollCalculator.REQUEST_TYPE_LEAVE &&
            req.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
            (req.technicianId in matchedTechIds ||
                (userEmail.isNotBlank() && req.userEmail.equals(userEmail, ignoreCase = true)))
    }

    val dailyItems = weekBounds.dateKeys.map { dateKey ->
        val att = matchingAtts[dateKey]
        val leave = if (att == null) {
            matchingLeaves.firstOrNull { req ->
                val start = req.startDateKey.trim()
                val end = req.endDateKey.trim().ifBlank { start }
                start.isNotBlank() && dateKey >= start && dateKey <= end
            }
        } else {
            null
        }
        DailyAttendanceDetailItem(dateKey = dateKey, attendance = att, leaveRequest = leave)
    }
    val hasAnyAttendanceOrLeaveData = dailyItems.any { it.attendance != null || it.leaveRequest != null }

    when (target) {
        is PayrollDetailTarget.Draft -> {
            val presentDays = target.presentDays
            val lateDays = matchingAtts.values.count {
                it.isLate || it.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true)
            }
            val paidLeaveDays = target.paidLeaveDays
            val unpaidLeaveDays = target.unpaidLeaveDays
            val absentDays = (weekBounds.dateKeys.size - presentDays - paidLeaveDays - unpaidLeaveDays).coerceAtLeast(0)
            val pointValue = if (mode == PayrollMode.FULL) target.payrollConfig.pointValue else 0.0
            val targetPoints = if (mode == PayrollMode.FULL) target.payrollConfig.targetPoints else 0
            val targetBonusCfg = if (mode == PayrollMode.FULL) target.payrollConfig.targetBonusAmount else 0.0

            val serviceItems = if (mode == PayrollMode.FULL) {
                buildServiceLineItems(
                    repairs = repairs,
                    primaryTechId = primaryTechId,
                    employeeName = employeeName,
                    weekBounds = weekBounds,
                    payrollConfig = target.payrollConfig,
                    pointValue = pointValue
                )
            } else {
                emptyList()
            }
            val adjItems = if (mode == PayrollMode.FULL) {
                pointAdjustments
                    .filter { it.technicianId == target.tech.id && it.createdAt in weekBounds.weekStartMillis..weekBounds.weekEndMillis }
                    .sortedByDescending { it.createdAt }
            } else {
                emptyList()
            }
            val kasbonItems = if (mode == PayrollMode.OWNER) {
                emptyList()
            } else {
                buildDraftKasbonLineItems(
                    requests = requests,
                    matchedTechIds = matchedTechIds,
                    userEmail = userEmail,
                    deductionApplied = target.calc.kasbonDeduction
                )
            }

            val baseDaysLabel = when (mode) {
                PayrollMode.OWNER -> "6 hari tetap"
                else -> {
                    val totalDays = presentDays + paidLeaveDays
                    if (paidLeaveDays > 0) "$totalDays hari ($presentDays hadir + $paidLeaveDays izin dibayar)" else "$presentDays hari hadir"
                }
            }

            return PayrollDetailUiModel(
                employeeName = employeeName,
                roleLabel = roleLabelForMode(mode),
                mode = mode,
                weekCode = weekBounds.weekCode,
                mondayDateKey = weekBounds.mondayDateKey,
                saturdayDateKey = weekBounds.saturdayDateKey,
                statusLabel = "DRAF",
                isFinal = false,
                hasMissingSnapshot = false,
                snapshotMissingTotal = false,
                snapshotWarningMessage = null,
                dailyRate = target.tech.dailyRate,
                presentDays = if (mode == PayrollMode.OWNER) 0 else presentDays,
                lateDays = if (mode == PayrollMode.OWNER) 0 else lateDays,
                paidLeaveDays = if (mode == PayrollMode.OWNER) 0 else paidLeaveDays,
                unpaidLeaveDays = if (mode == PayrollMode.OWNER) 0 else unpaidLeaveDays,
                absentDays = if (mode == PayrollMode.OWNER) 0 else absentDays,
                dailyAttendanceItems = dailyItems,
                hasAnyAttendanceOrLeaveData = hasAnyAttendanceOrLeaveData,
                baseSalaryDaysLabel = baseDaysLabel,
                baseSalary = target.calc.baseSalary,
                serviceItems = serviceItems,
                totalPoints = if (mode == PayrollMode.FULL) target.totalPoints else 0,
                pointValue = pointValue,
                pointBonus = target.calc.pointBonus,
                targetPoints = targetPoints,
                targetBonusConfigAmount = targetBonusCfg,
                targetBonus = target.calc.targetBonus,
                pointAdjustmentItems = adjItems,
                kasbonDeduction = target.calc.kasbonDeduction,
                kasbonItems = kasbonItems,
                roundingAmount = 0.0,
                totalPay = target.calc.totalPay,
                slipNotes = "",
                closedBy = "",
                closedAt = 0L,
                paidBy = null,
                paidAt = null
            )
        }

        is PayrollDetailTarget.Final -> {
            val slip = target.slip
            if (slip == null) {
                return PayrollDetailUiModel(
                    employeeName = employeeName,
                    roleLabel = roleLabelForMode(mode),
                    mode = mode,
                    weekCode = weekBounds.weekCode,
                    mondayDateKey = weekBounds.mondayDateKey,
                    saturdayDateKey = weekBounds.saturdayDateKey,
                    statusLabel = "SNAPSHOT KOSONG",
                    isFinal = true,
                    hasMissingSnapshot = true,
                    snapshotMissingTotal = true,
                    snapshotWarningMessage = "Snapshot gaji tidak ditemukan untuk periode final ini. Periksa kembali data penutupan minggu sebelum membayar.",
                    dailyRate = 0.0,
                    presentDays = 0,
                    lateDays = 0,
                    paidLeaveDays = 0,
                    unpaidLeaveDays = 0,
                    absentDays = 0,
                    dailyAttendanceItems = dailyItems,
                    hasAnyAttendanceOrLeaveData = hasAnyAttendanceOrLeaveData,
                    baseSalaryDaysLabel = "Snapshot kosong",
                    baseSalary = 0.0,
                    serviceItems = emptyList(),
                    totalPoints = 0,
                    pointValue = 0.0,
                    pointBonus = 0.0,
                    targetPoints = 0,
                    targetBonusConfigAmount = 0.0,
                    targetBonus = 0.0,
                    pointAdjustmentItems = emptyList(),
                    kasbonDeduction = 0.0,
                    kasbonItems = emptyList(),
                    roundingAmount = 0.0,
                    totalPay = 0.0,
                    slipNotes = "",
                    closedBy = "",
                    closedAt = 0L,
                    paidBy = null,
                    paidAt = null
                )
            }

            val missingRate = slip.snapshotDailyRate <= 0.0
            val missingPointVal = mode == PayrollMode.FULL && slip.totalPoints > 0 && slip.snapshotPointValue <= 0.0
            val hasMissingSnapshot = missingRate || missingPointVal
            val warningMsg = when {
                missingRate && slip.totalPay <= 0.0 ->
                    "Snapshot tarif periode ini kosong atau Rp 0 sehingga total belum dapat dipastikan. Lengkapi tarif dan hitung ulang minggu (bila belum dibayar)."
                missingRate ->
                    "Snapshot tarif harian periode ini kosong atau Rp 0. Periksa kembali data tarif snapshot sebelum membayar."
                missingPointVal ->
                    "Snapshot nilai poin periode ini kosong atau Rp 0 padahal terdapat ${slip.totalPoints} poin."
                else -> null
            }

            val serviceItems = if (mode == PayrollMode.FULL) {
                buildServiceLineItems(
                    repairs = repairs,
                    primaryTechId = slip.technicianId,
                    employeeName = slip.technicianName,
                    weekBounds = weekBounds,
                    payrollConfig = payrollConfig,
                    pointValue = slip.snapshotPointValue
                )
            } else {
                emptyList()
            }
            val adjItems = if (mode == PayrollMode.FULL) {
                pointAdjustments
                    .filter { it.technicianId in matchedTechIds && it.createdAt in slip.weekStartMillis..slip.weekEndMillis }
                    .sortedByDescending { it.createdAt }
            } else {
                emptyList()
            }
            val kasbonItems = if (mode == PayrollMode.OWNER) {
                emptyList()
            } else {
                parseKasbonAllocations(slip.kasbonDeductionsJson)
            }
            val baseDaysLabel = when (mode) {
                PayrollMode.OWNER -> "6 hari tetap"
                else -> {
                    val totalDays = slip.presentDays + slip.paidLeaveDays
                    if (slip.paidLeaveDays > 0) "$totalDays hari (${slip.presentDays} hadir + ${slip.paidLeaveDays} izin dibayar)" else "${slip.presentDays} hari hadir"
                }
            }

            return PayrollDetailUiModel(
                employeeName = slip.technicianName,
                roleLabel = roleLabelForMode(mode),
                mode = mode,
                weekCode = slip.weekCode,
                mondayDateKey = weekBounds.mondayDateKey,
                saturdayDateKey = weekBounds.saturdayDateKey,
                statusLabel = slip.status,
                isFinal = true,
                hasMissingSnapshot = hasMissingSnapshot,
                snapshotMissingTotal = missingRate && slip.totalPay <= 0.0,
                snapshotWarningMessage = warningMsg,
                dailyRate = slip.snapshotDailyRate,
                presentDays = slip.presentDays,
                lateDays = slip.lateDays,
                paidLeaveDays = slip.paidLeaveDays,
                unpaidLeaveDays = slip.unpaidLeaveDays,
                absentDays = slip.absentDays,
                dailyAttendanceItems = dailyItems,
                hasAnyAttendanceOrLeaveData = hasAnyAttendanceOrLeaveData,
                baseSalaryDaysLabel = baseDaysLabel,
                baseSalary = slip.baseSalary,
                serviceItems = serviceItems,
                totalPoints = slip.totalPoints,
                pointValue = slip.snapshotPointValue,
                pointBonus = slip.pointBonus,
                targetPoints = slip.snapshotTargetPoints,
                targetBonusConfigAmount = slip.snapshotTargetBonus,
                targetBonus = slip.targetBonus,
                pointAdjustmentItems = adjItems,
                kasbonDeduction = slip.kasbonDeduction,
                kasbonItems = kasbonItems,
                roundingAmount = 0.0,
                totalPay = slip.totalPay,
                slipNotes = slip.notes,
                closedBy = slip.closedBy,
                closedAt = slip.closedAt,
                paidBy = slip.paidBy,
                paidAt = slip.paidAt
            )
        }
    }
}

private fun buildServiceLineItems(
    repairs: List<RepairRecord>,
    primaryTechId: Int,
    employeeName: String,
    weekBounds: WorkWeekBounds,
    payrollConfig: PayrollConfig,
    pointValue: Double
): List<PayrollServiceLineItem> {
    return repairs
        .filter { repair ->
            val techMatches = (primaryTechId > 0 && repair.technicianId == primaryTechId) ||
                (repair.technicianId == null && repair.technicianName?.trim().equals(employeeName.trim(), ignoreCase = true))
            val ts = repair.pointsAwardedAt ?: repair.completedAt ?: repair.updatedAt
            techMatches &&
                EmployeePayrollCalculator.isCompletedStatus(repair.status) &&
                ts in weekBounds.weekStartMillis..weekBounds.weekEndMillis
        }
        .sortedByDescending { it.pointsAwardedAt ?: it.completedAt ?: it.updatedAt }
        .map { repair ->
            val pts = EmployeePayrollCalculator.baseServicePoints(repair, payrollConfig)
            PayrollServiceLineItem(
                repairId = repair.id,
                serviceId = repair.serviceId,
                title = repair.deviceModel.ifBlank { "Servis #${repair.id}" },
                customerName = repair.customerName,
                points = pts,
                amount = pts * pointValue.coerceAtLeast(0.0)
            )
        }
}

private fun buildDraftKasbonLineItems(
    requests: List<EmployeeRequest>,
    matchedTechIds: Set<Int>,
    userEmail: String,
    deductionApplied: Double
): List<PayrollKasbonLineItem> {
    if (deductionApplied <= 0.0) return emptyList()
    val openKasbons = requests.filter {
        it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
            it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
            it.remainingAmount > 0.0 &&
            (it.technicianId in matchedTechIds ||
                (userEmail.isNotBlank() && it.userEmail.equals(userEmail, ignoreCase = true)))
    }
    return EmployeePayrollCalculator.allocateKasbonDeductions(openKasbons, deductionApplied)
        .map { (req, cut) ->
            val label = req.reason.trim().ifBlank { req.requestCode }
            PayrollKasbonLineItem(label = label, amount = cut)
        }
}

private fun parseKasbonAllocations(json: String): List<PayrollKasbonLineItem> {
    if (json.isBlank() || json.trim() == "[]") return emptyList()
    return try {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val code = obj.optString("requestCode", "Kasbon")
                val amount = obj.optDouble("amount", 0.0)
                if (amount > 0.0) add(PayrollKasbonLineItem(label = code, amount = amount))
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PayrollDetailSheet(
    target: PayrollDetailTarget,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    repairs: List<RepairRecord>,
    pointAdjustments: List<PointAdjustment>,
    technicians: List<Technician>,
    payrollConfig: PayrollConfig,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val model = remember(target, attendances, requests, repairs, pointAdjustments, technicians, payrollConfig) {
        buildPayrollDetailUiModel(
            target = target,
            attendances = attendances,
            requests = requests,
            repairs = repairs,
            pointAdjustments = pointAdjustments,
            technicians = technicians,
            payrollConfig = payrollConfig
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("payroll_detail_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // === HEADER ===
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = model.employeeName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RadiusSmall,
                            color = when (model.mode) {
                                PayrollMode.OWNER -> MaterialTheme.colorScheme.tertiaryContainer
                                PayrollMode.BASE_ONLY -> MaterialTheme.colorScheme.secondaryContainer
                                PayrollMode.FULL -> MaterialTheme.colorScheme.primaryContainer
                            }
                        ) {
                            Text(
                                text = model.roleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = when (model.mode) {
                                    PayrollMode.OWNER -> MaterialTheme.colorScheme.onTertiaryContainer
                                    PayrollMode.BASE_ONLY -> MaterialTheme.colorScheme.onSecondaryContainer
                                    PayrollMode.FULL -> MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = "Periode Senin–Sabtu • ${model.mondayDateKey} s/d ${model.saturdayDateKey} (${model.weekCode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("btn_close_payroll_detail_sheet")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup rincian gaji")
                }
            }

            // Status & Total Header Card
            Surface(
                shape = RadiusLarge,
                color = if (model.hasMissingSnapshot) {
                    MaterialTheme.extendedColors.warningContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (model.isFinal) "Total Slip Gaji" else "Estimasi Total Diterima",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (model.hasMissingSnapshot) {
                                MaterialTheme.extendedColors.onWarningContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                        Text(
                            text = if (model.snapshotMissingTotal) "— (Snapshot kosong)" else formatCurrency(model.totalPay),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (model.hasMissingSnapshot) {
                                MaterialTheme.extendedColors.onWarningContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.testTag("payroll_detail_header_total")
                        )
                    }
                    PayrollStatusBadge(model.statusLabel)
                }
            }

            if (model.snapshotWarningMessage != null) {
                Surface(
                    shape = RadiusMedium,
                    color = MaterialTheme.extendedColors.warningContainer,
                    border = BorderStroke(1.dp, MaterialTheme.extendedColors.warning.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("payroll_detail_snapshot_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.extendedColors.onWarningContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = model.snapshotWarningMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.extendedColors.onWarningContainer
                        )
                    }
                }
            }

            // === ABSENSI PER HARI ===
            SheetSectionCard(title = "Absensi per Hari", icon = Icons.Default.CalendarToday) {
                if (model.mode == PayrollMode.OWNER) {
                    Text(
                        text = "Owner (akun Admin) menerima gaji tetap 6 hari per minggu dan tidak bergantung absensi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (!model.hasAnyAttendanceOrLeaveData) {
                    Text(
                        text = "Belum ada data",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        model.dailyAttendanceItems.forEach { dayItem ->
                            DailyAttendanceRow(dayItem = dayItem)
                        }
                    }
                }
            }

            // === GAJI POKOK ===
            SheetSectionCard(title = "Gaji Pokok", icon = Icons.Default.Payments) {
                if (model.snapshotMissingTotal && model.dailyRate <= 0.0) {
                    PayrollBreakdownRow(
                        label = "Tarif harian",
                        value = "Snapshot kosong",
                        valueColor = MaterialTheme.extendedColors.warning
                    )
                } else {
                    val rateText = if (model.dailyRate > 0.0) formatCurrency(model.dailyRate) else "Belum diisi"
                    PayrollBreakdownRow(
                        label = "${model.baseSalaryDaysLabel} × $rateText",
                        value = formatCurrency(model.baseSalary)
                    )
                    if (model.mode == PayrollMode.BASE_ONLY) {
                        Text(
                            text = "Mode Kasir: hanya gaji pokok harian (tanpa poin & bonus target).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (model.mode == PayrollMode.OWNER) {
                        Text(
                            text = "Mode Owner (Admin): gaji tetap mingguan saja.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // === KHUSUS TEKNISI: SERVIS, POIN, BONUS TARGET ===
            if (model.mode == PayrollMode.FULL) {
                SheetSectionCard(title = "Daftar Servis & Poin", icon = Icons.Default.Build) {
                    if (model.serviceItems.isEmpty()) {
                        Text(
                            text = "Belum ada data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            model.serviceItems.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.serviceId} • ${item.customerName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "${item.points} pt",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = formatCurrency(item.amount),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PayrollBreakdownRow(
                        label = "Total poin (${model.totalPoints} pt × ${formatCurrency(model.pointValue)})",
                        value = formatCurrency(model.pointBonus),
                        valueColor = MaterialTheme.colorScheme.primary
                    )
                    val targetStatus = if (model.targetPoints > 0 && model.totalPoints >= model.targetPoints) {
                        "Tercapai"
                    } else if (model.targetPoints > 0) {
                        "Belum tercapai"
                    } else {
                        "Tidak ada target"
                    }
                    PayrollBreakdownRow(
                        label = "Bonus target (≥ ${model.targetPoints} pt • $targetStatus)",
                        value = formatCurrency(model.targetBonus),
                        valueColor = if (model.targetBonus > 0.0) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // === PENYESUAIAN & PEMBULATAN ===
            SheetSectionCard(title = "Penyesuaian & Pembulatan", icon = Icons.Default.Tune) {
                if (model.mode == PayrollMode.FULL) {
                    Text(
                        text = "Penyesuaian Poin",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (model.pointAdjustmentItems.isEmpty()) {
                        Text(
                            text = "Belum ada data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            model.pointAdjustmentItems.forEach { adj ->
                                val deltaText = if (adj.deltaPoints > 0) "+${adj.deltaPoints} pt" else "${adj.deltaPoints} pt"
                                val deltaColor = if (adj.deltaPoints > 0) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = adj.reason.ifBlank { "Koreksi poin" },
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatDateTimeShort(adj.createdAt)} • ${adj.createdBy}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = deltaText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = deltaColor
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                if (model.mode != PayrollMode.OWNER) {
                    PayrollBreakdownRow(
                        label = "Potongan Kasbon",
                        value = if (model.kasbonDeduction > 0.0) "- ${formatCurrency(model.kasbonDeduction)}" else formatCurrency(0.0),
                        valueColor = if (model.kasbonDeduction > 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (model.kasbonItems.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            model.kasbonItems.forEach { k ->
                                Text(
                                    text = "• ${k.label}: - ${formatCurrency(k.amount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                PayrollBreakdownRow(
                    label = "Pembulatan",
                    value = formatCurrency(model.roundingAmount),
                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Tidak ada pembulatan otomatis.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // === RINGKASAN TOTAL ===
            Surface(
                shape = RadiusMedium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PayrollBreakdownRow("Gaji Pokok", formatCurrency(model.baseSalary))
                    if (model.mode == PayrollMode.FULL) {
                        PayrollBreakdownRow("Bonus Poin", formatCurrency(model.pointBonus))
                        PayrollBreakdownRow("Bonus Target", formatCurrency(model.targetBonus))
                    }
                    if (model.mode != PayrollMode.OWNER) {
                        PayrollBreakdownRow(
                            "Potongan Kasbon",
                            if (model.kasbonDeduction > 0.0) "- ${formatCurrency(model.kasbonDeduction)}" else formatCurrency(0.0),
                            valueColor = if (model.kasbonDeduction > 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PayrollBreakdownRow("Pembulatan", formatCurrency(model.roundingAmount))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TOTAL DITERIMA",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (model.snapshotMissingTotal) "— (Snapshot kosong)" else formatCurrency(model.totalPay),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (model.snapshotMissingTotal) MaterialTheme.extendedColors.warning else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("payroll_detail_footer_total")
                        )
                    }
                }
            }

            if (model.isFinal && (model.slipNotes.isNotBlank() || model.closedBy.isNotBlank() || (!model.paidBy.isNullOrBlank() && model.paidAt != null))) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (model.slipNotes.isNotBlank()) {
                        Text("Catatan: ${model.slipNotes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (model.closedBy.isNotBlank() && model.closedAt > 0L) {
                        Text("Ditutup oleh: ${model.closedBy} (${formatDateTimeShort(model.closedAt)})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!model.paidBy.isNullOrBlank() && model.paidAt != null) {
                        Text("Dibayar oleh: ${model.paidBy} (${formatDateTimeShort(model.paidAt)})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (model.isFinal && !model.snapshotMissingTotal) {
                    OutlinedButton(
                        onClick = {
                            val text = buildSlipClipboardText(model, formatCurrency)
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Slip Gaji ${model.employeeName}", text))
                            Toast.makeText(context, "Slip gaji disalin ke clipboard.", Toast.LENGTH_SHORT).show()
                        },
                        shape = RadiusMedium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_copy_payroll_detail_sheet")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salin Slip", maxLines = 1)
                    }
                }
                Button(
                    onClick = onDismiss,
                    shape = RadiusMedium,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Tutup", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SheetSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RadiusMedium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun DailyAttendanceRow(dayItem: DailyAttendanceDetailItem) {
    val att = dayItem.attendance
    val leave = dayItem.leaveRequest
    val (statusText, bgColor, fgColor) = when {
        att != null -> {
            val upper = att.status.trim().uppercase(Locale.ROOT)
            when {
                upper == "PERLU_VERIFIKASI" -> Triple("Perlu verifikasi", MaterialTheme.extendedColors.warningContainer, MaterialTheme.extendedColors.onWarningContainer)
                upper == "PULANG_AWAL" -> Triple("Pulang awal", MaterialTheme.extendedColors.warningContainer, MaterialTheme.extendedColors.onWarningContainer)
                upper == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA -> Triple("Alpha", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                att.isLate || upper == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE -> {
                    val label = if (att.lateMinutes > 0) "Telat (${att.lateMinutes} mnt)" else "Telat"
                    Triple(label, MaterialTheme.extendedColors.warningContainer, MaterialTheme.extendedColors.onWarningContainer)
                }
                else -> Triple("Hadir", MaterialTheme.extendedColors.successContainer, MaterialTheme.extendedColors.onSuccessContainer)
            }
        }
        leave != null && leave.isPaidLeave -> Triple("Izin dibayar", MaterialTheme.extendedColors.infoContainer, MaterialTheme.extendedColors.onInfoContainer)
        leave != null -> Triple("Izin tanpa bayar", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Triple("Tidak ada", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RadiusSmall)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = formatDateKeyDisplay(dayItem.dateKey),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = when {
                att != null -> {
                    val inStr = formatTimeOnly(att.checkInAt)
                    val outStr = att.checkOutAt?.let { formatTimeOnly(it) } ?: "—"
                    val src = if (att.sumber.equals("AUTO", ignoreCase = true)) "Auto" else "Manual"
                    "$inStr – $outStr • $src"
                }
                leave != null -> leave.subType.ifBlank { "Izin" } + if (leave.reason.isNotBlank()) " • ${leave.reason}" else ""
                else -> "—"
            }
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(shape = RadiusSmall, color = bgColor) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                maxLines = 1
            )
        }
    }
}

private fun buildSlipClipboardText(
    model: PayrollDetailUiModel,
    formatCurrency: (Double) -> String
): String = buildString {
    appendLine("SLIP GAJI MINGGUAN (${model.weekCode})")
    appendLine("Periode: ${model.mondayDateKey} s/d ${model.saturdayDateKey}")
    appendLine("Nama: ${model.employeeName} (${model.roleLabel})")
    appendLine("Status: ${model.statusLabel}")
    when (model.mode) {
        PayrollMode.OWNER -> {
            appendLine("Gaji Tetap (6 hari): ${formatCurrency(model.baseSalary)}")
        }
        PayrollMode.BASE_ONLY -> {
            appendLine("Hadir: ${model.presentDays} hr | Izin Dibayar: ${model.paidLeaveDays} hr")
            appendLine("Gaji Pokok: ${formatCurrency(model.baseSalary)}")
            appendLine("Potongan Kasbon: -${formatCurrency(model.kasbonDeduction)}")
        }
        PayrollMode.FULL -> {
            appendLine("Hadir: ${model.presentDays} hr | Izin Dibayar: ${model.paidLeaveDays} hr | Poin: ${model.totalPoints} pt")
            appendLine("Gaji Pokok: ${formatCurrency(model.baseSalary)}")
            appendLine("Bonus Poin: ${formatCurrency(model.pointBonus)}")
            appendLine("Bonus Target: ${formatCurrency(model.targetBonus)}")
            appendLine("Potongan Kasbon: -${formatCurrency(model.kasbonDeduction)}")
        }
    }
    appendLine("Pembulatan: ${formatCurrency(model.roundingAmount)}")
    appendLine("TOTAL DITERIMA: ${formatCurrency(model.totalPay)}")
}

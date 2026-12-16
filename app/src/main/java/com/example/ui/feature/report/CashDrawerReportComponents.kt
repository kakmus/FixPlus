package com.example.ui.feature.report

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CashDrawerMovement
import com.example.data.CashDrawerPeriodRecap
import com.example.data.CashDrawerSession
import com.example.data.CashDrawerShiftSummary
import com.example.data.Transaction
import com.example.data.buildCashDrawerPeriodReportText
import com.example.data.buildCashDrawerShiftReportText
import com.example.data.calculateCashDrawerPeriodRecap
import com.example.ui.components.DatePeriodFilter
import com.example.ui.components.DatePeriodFilterBar
import com.example.ui.components.EmptyState
import com.example.ui.feature.cashier.CashMovementItemCard
import com.example.ui.feature.cashier.ShiftSummaryDetailCard
import com.example.ui.feature.cashier.SummaryAmountRow
import com.example.ui.feature.cashier.shareCashDrawerText
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun CashDrawerDashboardSummaryCard(
    monthRecap: CashDrawerPeriodRecap,
    activeSession: CashDrawerSession?,
    isUserAdmin: Boolean,
    formatCurrency: (Double) -> String,
    onActionClick: () -> Unit
) {
    val ext = MaterialTheme.extendedColors
    val isDrawerOpen = activeSession != null

    Card(
        shape = RadiusLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_cash_drawer_dashboard_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                        imageVector = Icons.Default.PointOfSale,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Rekap Kas Laci (Bulan Ini)",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isDrawerOpen) ext.successContainer else MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (isDrawerOpen) "LACI TERBUKA" else "LACI TUTUP",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isDrawerOpen) ext.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                    Text("Total Shift", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${monthRecap.totalShifts} shift", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false)
                }
                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                    Text("Shift Pas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${monthRecap.matchedShiftsCount} shift", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = ext.success, maxLines = 1, softWrap = false)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ada Selisih", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val issueCount = monthRecap.overShiftsCount + monthRecap.shortShiftsCount
                    Text(
                        text = "$issueCount shift",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (issueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Penjualan Tunai Shift:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                if (isUserAdmin) {
                    Text(formatCurrency(monthRecap.totalCashSales), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                } else {
                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic, maxLines = 1, softWrap = false)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total Selisih Shift Tutup:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                if (isUserAdmin) {
                    val diff = monthRecap.totalDiscrepancy
                    val (diffText, diffColor) = formatDiscrepancyTextAndColor(diff, formatCurrency)
                    Text(
                        text = if (monthRecap.closedShiftsCount == 0) "-" else diffText,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (monthRecap.closedShiftsCount == 0) MaterialTheme.colorScheme.onSurfaceVariant else diffColor,
                        maxLines = 1,
                        softWrap = false
                    )
                } else {
                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic, maxLines = 1, softWrap = false)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onActionClick,
                shape = RadiusMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_report_open_cash_drawer_recap")
            ) {
                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isUserAdmin) "Lihat Rekap Kas Laci Lengkap" else "Kelola Kas Laci di Kasir",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CashDrawerReportTabContent(
    sessions: List<CashDrawerSession>,
    movements: List<CashDrawerMovement>,
    transactions: List<Transaction>,
    shopName: String,
    formatCurrency: (Double) -> String
) {
    val context = LocalContext.current
    var selectedPeriod by remember { mutableStateOf(DatePeriodFilter.BULAN_INI) }
    var selectedShiftDetail by remember { mutableStateOf<CashDrawerShiftSummary?>(null) }

    val periodStart = remember(selectedPeriod) {
        if (selectedPeriod == DatePeriodFilter.SEMUA) null else selectedPeriod.startTimestampMillis()
    }
    val recap = remember(sessions, transactions, movements, periodStart, selectedPeriod) {
        calculateCashDrawerPeriodRecap(
            sessions = sessions,
            transactions = transactions,
            movements = movements,
            startTimestamp = periodStart,
            endTimestamp = null,
            periodLabel = selectedPeriod.label
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DatePeriodFilterBar(
            selectedPeriod = selectedPeriod,
            onSelectPeriod = { selectedPeriod = it },
            testTagPrefix = "report_cash_drawer_period",
            modifier = Modifier.fillMaxWidth()
        )

        CashDrawerPeriodAggregateCard(
            recap = recap,
            shopName = shopName,
            formatCurrency = formatCurrency,
            context = context
        )

        Text(
            text = "Rincian Per Shift (${recap.shiftSummaries.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        if (recap.shiftSummaries.isEmpty()) {
            EmptyState(
                icon = Icons.Default.PointOfSale,
                message = "Belum ada sesi buka/tutup kas laci pada periode ${selectedPeriod.label.lowercase()}."
            )
        } else {
            recap.shiftSummaries.forEach { summary ->
                CashDrawerRecapShiftCard(
                    summary = summary,
                    formatCurrency = formatCurrency,
                    onClick = { selectedShiftDetail = summary }
                )
            }
        }
    }

    selectedShiftDetail?.let { detail ->
        CashDrawerReportShiftDetailDialog(
            summary = detail,
            shopName = shopName,
            formatCurrency = formatCurrency,
            onDismiss = { selectedShiftDetail = null }
        )
    }
}

@Composable
fun PeriodicCashDrawerRecapCard(
    sessions: List<CashDrawerSession>,
    movements: List<CashDrawerMovement>,
    transactions: List<Transaction>,
    startTimestamp: Long,
    endTimestamp: Long,
    periodLabel: String,
    shopName: String,
    formatCurrency: (Double) -> String
) {
    val context = LocalContext.current
    var selectedShiftDetail by remember { mutableStateOf<CashDrawerShiftSummary?>(null) }

    val recap = remember(sessions, transactions, movements, startTimestamp, endTimestamp, periodLabel) {
        calculateCashDrawerPeriodRecap(
            sessions = sessions,
            transactions = transactions,
            movements = movements,
            startTimestamp = startTimestamp,
            endTimestamp = endTimestamp,
            periodLabel = periodLabel
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CashDrawerPeriodAggregateCard(
            recap = recap,
            shopName = shopName,
            formatCurrency = formatCurrency,
            context = context
        )

        if (recap.shiftSummaries.isNotEmpty()) {
            Text(
                text = "Shift pada Periode Ini (${recap.shiftSummaries.size})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            recap.shiftSummaries.forEach { summary ->
                CashDrawerRecapShiftCard(
                    summary = summary,
                    formatCurrency = formatCurrency,
                    onClick = { selectedShiftDetail = summary }
                )
            }
        }
    }

    selectedShiftDetail?.let { detail ->
        CashDrawerReportShiftDetailDialog(
            summary = detail,
            shopName = shopName,
            formatCurrency = formatCurrency,
            onDismiss = { selectedShiftDetail = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CashDrawerPeriodAggregateCard(
    recap: CashDrawerPeriodRecap,
    shopName: String,
    formatCurrency: (Double) -> String,
    context: Context
) {
    val ext = MaterialTheme.extendedColors

    Card(
        shape = RadiusLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cash_drawer_period_aggregate_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.PointOfSale,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Rekap Kas Laci",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Periode: ${recap.periodLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusStatBadge(
                    label = "${recap.totalShifts} Shift",
                    bg = MaterialTheme.colorScheme.primaryContainer,
                    fg = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (recap.openShiftsCount > 0) {
                    StatusStatBadge(
                        label = "${recap.openShiftsCount} Aktif",
                        bg = ext.infoContainer,
                        fg = ext.onInfoContainer
                    )
                }
                if (recap.matchedShiftsCount > 0) {
                    StatusStatBadge(
                        label = "${recap.matchedShiftsCount} Pas",
                        bg = ext.successContainer,
                        fg = ext.onSuccessContainer
                    )
                }
                if (recap.overShiftsCount > 0) {
                    StatusStatBadge(
                        label = "${recap.overShiftsCount} Lebih",
                        bg = ext.infoContainer,
                        fg = ext.onInfoContainer
                    )
                }
                if (recap.shortShiftsCount > 0) {
                    StatusStatBadge(
                        label = "${recap.shortShiftsCount} Kurang",
                        bg = MaterialTheme.colorScheme.errorContainer,
                        fg = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            Surface(
                shape = RadiusMedium,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SummaryAmountRow("Total Modal Awal", formatCurrency(recap.totalOpeningCash))
                    SummaryAmountRow("(+) Penjualan Tunai Shift", formatCurrency(recap.totalCashSales), MaterialTheme.colorScheme.primary)
                    SummaryAmountRow("(+) Kas Masuk Manual", formatCurrency(recap.totalManualCashIn), ext.success)
                    SummaryAmountRow("(-) Kas Keluar Manual", "- ${formatCurrency(recap.totalManualCashOut)}", MaterialTheme.colorScheme.error)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Total Saldo Laci", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(formatCurrency(recap.totalExpectedCash), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    }
                    if (recap.totalNonCashSales > 0.0) {
                        SummaryAmountRow("Info Non-Tunai Shift", formatCurrency(recap.totalNonCashSales), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (recap.closedShiftsCount > 0) {
                val (diffText, diffColor) = formatDiscrepancyTextAndColor(recap.totalDiscrepancy, formatCurrency)
                Surface(
                    shape = RadiusMedium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Rekonsiliasi ${recap.closedShiftsCount} Shift Ditutup",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SummaryAmountRow("Saldo Seharusnya (Tutup)", formatCurrency(recap.totalExpectedClosedCash))
                        SummaryAmountRow("Uang Fisik Disetor", formatCurrency(recap.totalActualCash), MaterialTheme.colorScheme.onSurface)
                        SummaryAmountRow("Total Selisih", diffText, diffColor)
                    }
                }
            }

            if (recap.totalShifts > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val text = buildCashDrawerPeriodReportText(shopName, recap, formatCurrency)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Rekap Kas Laci", text))
                            Toast.makeText(context, "Rekap kas laci disalin", Toast.LENGTH_SHORT).show()
                        },
                        shape = RadiusMedium,
                        modifier = Modifier.weight(1f).testTag("btn_copy_period_cash_drawer")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salin Rekap", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            val text = buildCashDrawerPeriodReportText(shopName, recap, formatCurrency)
                            shareCashDrawerText(context, text)
                        },
                        shape = RadiusMedium,
                        modifier = Modifier.weight(1f).testTag("btn_share_period_cash_drawer")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bagikan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun CashDrawerRecapShiftCard(
    summary: CashDrawerShiftSummary,
    formatCurrency: (Double) -> String,
    onClick: () -> Unit
) {
    val ext = MaterialTheme.extendedColors
    val s = summary.session
    val isOpen = s.status == "OPEN"
    val expected = s.expectedCash ?: summary.expectedCash
    val diff = s.discrepancy ?: ((s.actualCash ?: expected) - expected)
    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")) }
    val timeOnlyFmt = remember { SimpleDateFormat("HH:mm", Locale("id", "ID")) }

    val (chipBg, chipFg, chipText) = when {
        isOpen -> Triple(ext.infoContainer, ext.onInfoContainer, "TERBUKA")
        abs(diff) < 0.5 -> Triple(ext.successContainer, ext.onSuccessContainer, "PAS / COCOK")
        diff > 0 -> Triple(ext.infoContainer, ext.onInfoContainer, "LEBIH +${formatCurrency(diff)}")
        else -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "KURANG -${formatCurrency(abs(diff))}")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("report_cash_drawer_shift_${s.sessionCode}"),
        shape = RadiusMedium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (isOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateTimeFmt.format(Date(s.openedAt)),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                StatusStatBadge(label = chipText, bg = chipBg, fg = chipFg)
            }

            Text(
                text = if (isOpen) {
                    "Buka: ${s.openedBy} · ${s.sessionCode}"
                } else {
                    "Buka: ${s.openedBy} · Tutup: ${s.closedBy ?: "-"} (${s.closedAt?.let { timeOnlyFmt.format(Date(it)) } ?: "-"})"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Modal: ${formatCurrency(s.openingCash)} · Tunai: ${formatCurrency(summary.cashSalesTotal)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                )
                Text(
                    text = if (isOpen) {
                        "Est: ${formatCurrency(expected)}"
                    } else {
                        "Fisik: ${formatCurrency(s.actualCash ?: expected)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun CashDrawerReportShiftDetailDialog(
    summary: CashDrawerShiftSummary,
    shopName: String,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")) }
    val timeOnlyFmt = remember { SimpleDateFormat("HH:mm", Locale("id", "ID")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Detail Shift ${summary.session.sessionCode}",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShiftSummaryDetailCard(
                    summary = summary,
                    formatCurrency = formatCurrency,
                    dateTimeFmt = dateTimeFmt
                )
                if (summary.movements.isNotEmpty()) {
                    Text(
                        text = "Mutasi Kas (${summary.movements.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    summary.movements.forEach { mov ->
                        CashMovementItemCard(
                            movement = mov,
                            formatCurrency = formatCurrency,
                            timeLabel = timeOnlyFmt.format(Date(mov.createdAt))
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val text = buildCashDrawerShiftReportText(shopName, summary, formatCurrency)
                    shareCashDrawerText(context, text)
                },
                shape = RadiusMedium
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Bagikan")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        val text = buildCashDrawerShiftReportText(shopName, summary, formatCurrency)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Rekap Shift Kas Laci", text))
                        Toast.makeText(context, "Rekap shift disalin", Toast.LENGTH_SHORT).show()
                    },
                    shape = RadiusMedium,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Salin")
                }
                TextButton(onClick = onDismiss) {
                    Text("Tutup")
                }
            }
        }
    )
}

@Composable
private fun StatusStatBadge(label: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun formatDiscrepancyTextAndColor(
    diff: Double,
    formatCurrency: (Double) -> String
): Pair<String, Color> {
    val ext = MaterialTheme.extendedColors
    return when {
        abs(diff) < 0.5 -> "Cocok / Pas (Rp 0)" to ext.success
        diff > 0 -> "Lebih +${formatCurrency(diff)}" to ext.info
        else -> "Kurang -${formatCurrency(abs(diff))}" to MaterialTheme.colorScheme.error
    }
}

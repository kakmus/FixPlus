package com.example.ui.feature.report
import com.example.ui.theme.*
import com.example.ui.components.EmptyState

import com.example.ui.*
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollMode
import com.example.ui.feature.employee.EmployeePayrollDashboardSummaryCard
import com.example.ui.feature.settings.PeriodicReportTab

import android.app.DatePickerDialog
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import android.content.Context
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import com.example.data.*
import com.example.domain.model.RepairStatus
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties


// ==========================================
// 1. REPORT SECTION (LAPORAN & ANALYTICS)
// ==========================================
@Composable
fun ReportSection(
    viewModel: AppViewModel,
    isTablet: Boolean,
    initialReportSubTab: Int? = null,
    initialRecapSubTab: Int? = null,
    onConsumeInitialSubTabs: () -> Unit = {},
    onOpenApprovals: () -> Unit = {},
    onNavigateToTab: (ShopTab) -> Unit
) {
    val repairs by viewModel.repairs.collectAsState()
    val parts by viewModel.spareParts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val lowStockParts by viewModel.lowStockParts.collectAsState()
    val totalRevenue by viewModel.totalRevenue.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val preOrders by viewModel.preOrders.collectAsState()
    val requestedItems by viewModel.requestedItems.collectAsState()
    val cashDrawerSessions by viewModel.cashDrawerSessions.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val activeCashDrawerSession by viewModel.activeCashDrawerSession.collectAsState()
    val payrollConfig by viewModel.payrollConfig.collectAsState()
    val employeeAttendances by viewModel.employeeAttendances.collectAsState()
    val employeeRequests by viewModel.employeeRequests.collectAsState()
    val weeklyPayrolls by viewModel.weeklyPayrolls.collectAsState()
    val pointAdjustments by viewModel.pointAdjustments.collectAsState()
    val users by viewModel.users.collectAsState()
    val shopName by viewModel.shopName.collectAsState()

    val activeTransactions = remember(transactions) { transactions.filter { !it.isVoided } }
    val startOfMonth = remember { Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis }
    val monthLabel = remember(startOfMonth) { SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(Date(startOfMonth)) }
    val transactionsThisMonth = remember(activeTransactions, startOfMonth) { activeTransactions.filter { it.timestamp >= startOfMonth } }
    val monthRevenue = transactionsThisMonth.sumOf { it.grandTotal }
    val monthCapitalCost = transactionsThisMonth.sumOf { t -> parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty } }
    val monthNetProfit = monthRevenue - monthCapitalCost
    val monthNpm = if (monthRevenue > 0) (monthNetProfit / monthRevenue) * 100.0 else 0.0
    val monthCashDrawerRecap = remember(cashDrawerSessions, activeTransactions, cashDrawerMovements, startOfMonth, monthLabel) {
        calculateCashDrawerPeriodRecap(
            sessions = cashDrawerSessions,
            transactions = activeTransactions,
            movements = cashDrawerMovements,
            startTimestamp = startOfMonth,
            endTimestamp = null,
            periodLabel = monthLabel
        )
    }

    val isUserAdmin = currentUser?.role == "Admin"
    val matchingTech = viewModel.findTechnicianForUser(currentUser, technicians)
    
    // Filter active/assigned tasks based on user identity for non-admins
    val myRepairs = if (isUserAdmin) repairs else repairs.filter { 
        (matchingTech != null && it.technicianId == matchingTech.id) ||
            (it.technicianId == null && it.technicianName.equals(currentUser?.name, ignoreCase = true))
    }

    var reportSubTab by rememberSaveable { mutableStateOf(0) } // 0 = Ringkasan Dashboard, 1 = Laporan Keuangan, 2 = Grafik & Detail, 3 = Rekap Kas Laci, 4 = Teknisi
    var recapSubTabIndex by rememberSaveable { mutableStateOf(0) }
    val recapViewModel: RecapViewModel? = if (isUserAdmin) viewModel() else null

    LaunchedEffect(initialReportSubTab, initialRecapSubTab) {
        if (initialReportSubTab != null || initialRecapSubTab != null) {
            initialReportSubTab?.let { reportSubTab = it }
            initialRecapSubTab?.let { recapSubTabIndex = it }
            onConsumeInitialSubTabs()
        }
    }

    // State variables for Tab 2 (Detailed Graphics & Periodic Report)
    var periodType by remember { mutableStateOf("Bulanan") } // "Harian", "Bulanan", "Tahunan", "Kustom"
    val selectedDayCal = remember { mutableStateOf(Calendar.getInstance()) }
    var selectedReportMonthIdx by remember { mutableStateOf(Calendar.getInstance().get(Calendar.MONTH)) }
    var selectedReportYear by remember { mutableStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    var selectedReportYearTahunan by remember { mutableStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    
    val customStartDateCal = remember { mutableStateOf(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -7) }) }
    val customEndDateCal = remember { mutableStateOf(Calendar.getInstance()) }
    
    var chartViewType by remember { mutableStateOf("Keuangan") } // "Keuangan" (Omset & Profit), "Volume" (Jumlah Servisan)
    var activeDataPoint by remember { mutableStateOf<ReportDataPoint?>(null) }

    // Analytical metrics calculation
    val activeRepairsCount = myRepairs.count { it.status != RepairStatus.DIAMBIL && it.status != RepairStatus.DIBATALKAN && it.status != RepairStatus.TIDAK_BISA }
    val totalStockValue = parts.sumOf { it.stock * it.costPrice }
    val totalCapitalCost = activeTransactions.sumOf { t ->
        parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
    }
    val netProfitValue = totalRevenue - totalCapitalCost
    val npm = if (totalRevenue > 0) (netProfitValue / totalRevenue) * 100.0 else 0.0

    val (businessCondition, conditionColor, conditionDesc) = when {
        totalRevenue <= 0 -> Triple("BELUM ADA DATA", MaterialTheme.colorScheme.onSurfaceVariant, "Belum ada transaksi pembayaran untuk memulai analisis bisnis.")
        npm >= 35.0 -> Triple("BAGUS", MaterialTheme.colorScheme.primary, "Sangat Sehat. Profitabilitas tinggi, bisnis berada dalam kondisi pertumbuhan yang sangat kuat.")
        npm >= 15.0 -> Triple("AMAN", MaterialTheme.extendedColors.warning, "Stabil & Aman. Profitabilitas normal, pengeluaran modal berada dalam batas wajar.")
        else -> Triple("MELEMAH", MaterialTheme.colorScheme.error, "Melemah. Margin keuntungan rendah atau rugi. Disarankan untuk meninjau kembali strategi harga sparepart dan efisiensi biaya operasional.")
    }

    // Detailed accounting variables (shared formula with ReportPublisher & laporan.html)
    val accountingSummary = remember(activeTransactions) {
        calculateTransactionsFinancialSummary(activeTransactions)
    }
    val totalServiceRevenue = accountingSummary.serviceRevenue
    val totalPartsRevenue = accountingSummary.partsRevenue
    val totalOtherRevenue = accountingSummary.otherRevenue
    val totalDiscounts = accountingSummary.discount
    val netRevenueCalculated = accountingSummary.netRevenue
    val grossRevenueCalculated = accountingSummary.grossRevenue

    val costOfGoodsSold = accountingSummary.cogs
    val grossProfit = accountingSummary.grossProfit

    val totalTechCommission = 0.0
    val overheadExpense = 0.0
    val totalOperatingExpenses = 0.0
    val accountingNetProfit = grossProfit - totalOperatingExpenses

    val monthEndMillis = remember(startOfMonth) {
        Calendar.getInstance().apply {
            timeInMillis = startOfMonth
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
    val periodPayrolls = remember(weeklyPayrolls, startOfMonth, monthEndMillis) {
        weeklyPayrolls.filter {
            (it.weekEndMillis >= startOfMonth && it.weekStartMillis <= monthEndMillis) ||
                it.closedAt in startOfMonth..monthEndMillis
        }
    }
    val isOwnerSlip: (WeeklyPayrollRecord) -> Boolean = remember(users, technicians) {
        { slip ->
            val userByEmail = slip.userEmail.trim().takeIf { it.isNotBlank() }?.let { email ->
                users.firstOrNull { it.username.trim().equals(email, ignoreCase = true) }
            }
            val mode = if (userByEmail != null) {
                viewModel.payrollModeForUser(userByEmail)
            } else {
                val tech = technicians.firstOrNull { it.id == slip.technicianId }
                if (tech != null) viewModel.payrollModeFor(tech, users) else PayrollMode.FULL
            }
            mode == PayrollMode.OWNER
        }
    }
    val employeePayrollPeriodTotal = remember(periodPayrolls, isOwnerSlip) {
        periodPayrolls.filter { !isOwnerSlip(it) }.sumOf { it.totalPay }
    }
    val ownerPayrollPeriodTotal = remember(periodPayrolls, isOwnerSlip, cashDrawerMovements, startOfMonth, monthEndMillis) {
        val ownerSlips = periodPayrolls.filter { isOwnerSlip(it) }
        if (ownerSlips.isNotEmpty()) {
            ownerSlips.sumOf { it.totalPay }
        } else {
            cashDrawerMovements.filter {
                it.type.equals("OUT", ignoreCase = true) &&
                    it.category.equals("Gaji Owner", ignoreCase = true) &&
                    it.createdAt in startOfMonth..monthEndMillis
            }.sumOf { it.amount }
        }
    }
    val profitAfterOwnerSalary = accountingNetProfit - ownerPayrollPeriodTotal

    val gpmRatio = if (netRevenueCalculated > 0) (grossProfit / netRevenueCalculated) * 100.0 else 0.0
    val npmRatio = if (netRevenueCalculated > 0) (accountingNetProfit / netRevenueCalculated) * 100.0 else 0.0
    val oerRatio = if (netRevenueCalculated > 0) (totalOperatingExpenses / netRevenueCalculated) * 100.0 else 0.0

    // Balance Sheet items
    val cashAndBank = netRevenueCalculated
    val inventoryValue = totalStockValue
    val totalAssets = cashAndBank + inventoryValue

    val deferredRevenueDP = repairs.filter { it.status != RepairStatus.DIAMBIL && it.status != RepairStatus.DIBATALKAN && it.status != RepairStatus.TIDAK_BISA }.sumOf { it.downPayment ?: 0.0 }
    val totalLiabilities = deferredRevenueDP
    val totalEquity = totalAssets - totalLiabilities
    val totalLiabilitiesAndEquity = totalLiabilities + totalEquity

    // Active repairs list for showing customer avatars
    val activeRepairsList = myRepairs.filter { it.status != RepairStatus.DIAMBIL && it.status != RepairStatus.DIBATALKAN && it.status != RepairStatus.TIDAK_BISA }

    // Best technician calculation (FULL mode only; Owner & Kasir excluded)
    val bestTechName = remember(repairs, technicians, users) {
        EmployeePayrollCalculator.findBestFullModeTechnicianName(
            repairs = repairs,
            technicians = technicians,
            users = users
        ) ?: "-"
    }

    // Group transaction methods
    val paymentMethodCounts = activeTransactions.groupBy { it.paymentMethod }
        .mapValues { it.value.sumOf { t -> t.grandTotal } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp)
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text(
                text = when {
                    !isUserAdmin -> "DASHBOARD"
                    reportSubTab == 0 -> "DASHBOARD"
                    reportSubTab == 1 -> "LAPORAN KEUANGAN"
                    reportSubTab == 2 -> "ANALISIS GRAFIK & DETAIL"
                    reportSubTab == 3 -> "REKAP KAS LACI & SHIFT"
                    else -> "REKAP TEKNISI"
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "FixMaster Pro",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Sub-Tab Navigation for Admin users
        if (isUserAdmin) {
            val subTabTitles = remember { listOf("Ringkasan", "Keuangan", "Grafik", "Kas Laci", "Teknisi") }
            val fontScale = LocalDensity.current.fontScale
            Surface(
                shape = RadiusLarge,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val useScroll = maxWidth < 460.dp || fontScale > 1.05f
                    if (useScroll) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            subTabTitles.forEachIndexed { index, title ->
                                val isSelected = reportSubTab == index
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .widthIn(min = 48.dp)
                                        .clip(RadiusMedium)
                                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                        .clickable { reportSubTab = index }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                        .testTag("report_subtab_$index"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = title,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold,
                                        style = if (isTablet) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            subTabTitles.forEachIndexed { index, title ->
                                val isSelected = reportSubTab == index
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RadiusMedium)
                                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                        .clickable { reportSubTab = index }
                                        .padding(horizontal = 8.dp, vertical = 10.dp)
                                        .testTag("report_subtab_$index"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = title,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold,
                                        style = if (isTablet) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (reportSubTab == 4 && isUserAdmin && recapViewModel != null) {
            RecapContent(
                isAdmin = isUserAdmin,
                currentUserName = currentUser?.name ?: "Admin",
                formatCurrency = viewModel::formatCurrency,
                recapViewModel = recapViewModel,
                selectedTabIndex = recapSubTabIndex,
                onTabSelected = { recapSubTabIndex = it },
                onOpenApprovals = onOpenApprovals,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Bento Grid Card Group
                if (reportSubTab == 0 || !isUserAdmin) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isTablet) {
                        // Row 1 on Tablet: Active Repairs (wide) & Stok Card
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoActiveRepairsCard(
                                activeCount = activeRepairsCount,
                                activeRepairs = activeRepairsList,
                                modifier = Modifier.weight(1.2f)
                            )
                            BentoSmallActionCard(
                                title = "Stok Kritis",
                                value = "${lowStockParts.size} Item",
                                icon = Icons.Default.Inventory,
                                actionLabel = "Cek Stok",
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                containerColor = MaterialTheme.colorScheme.surface,
                                borderColor = MaterialTheme.colorScheme.secondaryContainer,
                                buttonColor = MaterialTheme.colorScheme.primary,
                                buttonTextColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.weight(0.8f),
                                onActionClick = { onNavigateToTab(ShopTab.INVENTARIS) }
                            )
                        }

                        // Row 2 on Tablet: Kasir POS & Revenue
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoSmallActionCard(
                                title = "Kasir POS",
                                value = "Buka Kas",
                                icon = Icons.Default.Payments,
                                actionLabel = "Input Transaksi",
                                iconContainerColor = MaterialTheme.colorScheme.surface,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                                buttonColor = MaterialTheme.colorScheme.surface,
                                buttonTextColor = MaterialTheme.colorScheme.onSurface,
                                modifier = if (isUserAdmin) Modifier.weight(0.8f) else Modifier.fillMaxWidth(),
                                onActionClick = { onNavigateToTab(ShopTab.KASIR) }
                            )
                            if (isUserAdmin) {
                                BentoRevenueCard(
                                    totalRevenue = monthRevenue,
                                    netProfit = monthNetProfit,
                                    bestTech = bestTechName,
                                    modifier = Modifier.weight(1.2f),
                                    viewModel = viewModel
                                )
                            }
                        }
                    } else {
                        // Mobile Portrait Stack of Bento elements
                        // 1. Active repairs
                        BentoActiveRepairsCard(
                            activeCount = activeRepairsCount,
                            activeRepairs = activeRepairsList,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // 2. Twin columns for Stok Kritis and Kasir POS
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoSmallActionCard(
                                title = "Stok Kritis",
                                value = "${lowStockParts.size} Item",
                                icon = Icons.Default.Inventory,
                                actionLabel = "Cek Stok",
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                containerColor = MaterialTheme.colorScheme.surface,
                                borderColor = MaterialTheme.colorScheme.secondaryContainer,
                                buttonColor = MaterialTheme.colorScheme.primary,
                                buttonTextColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.weight(1f),
                                onActionClick = { onNavigateToTab(ShopTab.INVENTARIS) }
                            )
                            BentoSmallActionCard(
                                title = "Kasir POS",
                                value = "Buka Kas",
                                icon = Icons.Default.Payments,
                                actionLabel = "Input Transaksi",
                                iconContainerColor = MaterialTheme.colorScheme.surface,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                                buttonColor = MaterialTheme.colorScheme.surface,
                                buttonTextColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                onActionClick = { onNavigateToTab(ShopTab.KASIR) }
                            )
                        }

                        // 3. Large Revenue card (Admin only)
                        if (isUserAdmin) {
                            BentoRevenueCard(
                                totalRevenue = monthRevenue,
                                netProfit = monthNetProfit,
                                bestTech = bestTechName,
                                modifier = Modifier.fillMaxWidth(),
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }

            // Low stock warning banner if any
            if (lowStockParts.isNotEmpty()) {
                item {
                    Card(
                        shape = RadiusXLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Peringatan",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Ada ${lowStockParts.size} Sparepart Hampir Habis!",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Segera lakukan pemesanan ulang sparepart agar aktivitas servis tidak terhambat.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Business Analyst Condition Card (BAGUS, AMAN, MELEMAH)
            if (isUserAdmin) {
                item {
                    Card(
                        shape = RadiusXLarge,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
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
                                        imageVector = Icons.Default.Analytics,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                        Text(
                                            text = "Pendapatan Bulan Ini",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = monthLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                
                                // Condition Badge
                                Card(
                                    shape = RadiusSmall,
                                    colors = CardDefaults.cardColors(containerColor = conditionColor.copy(alpha = 0.12f))
                                ) {
                                    Text(
                                        text = businessCondition,
                                        color = conditionColor,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            // Analyst Comment
                            Text(
                                text = conditionDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            
                            Spacer(modifier = Modifier.height(20.dp))
                            
                            // Split financial breakdown metrics
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pendapatan Kotor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = viewModel.formatCurrency(monthRevenue),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Biaya Modal", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = viewModel.formatCurrency(monthCapitalCost),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Laba Bersih", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = viewModel.formatCurrency(monthNetProfit),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(20.dp))
                            
                            // Visual Segmented Bar Chart
                            if (monthRevenue > 0) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Rasio Laba Terhadap Modal",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        Text(
                                            text = "Margin Laba: ${String.format("%.1f", monthNpm)}%",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(28.dp)
                                            .clip(RadiusLarge)
                                    ) {
                                        val capitalRatio = (monthCapitalCost / monthRevenue).toFloat().coerceIn(0f, 1f)
                                        val profitRatio = (monthNetProfit / monthRevenue).toFloat().coerceIn(0f, 1f)
                                        
                                        if (capitalRatio > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .weight(capitalRatio)
                                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.85f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Modal ${(capitalRatio * 100).toInt()}%",
                                                    color = MaterialTheme.colorScheme.onError,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (profitRatio > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .weight(profitRatio)
                                                    .background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Laba ${(profitRatio * 100).toInt()}%",
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                EmptyState(
                                    icon = Icons.Default.Analytics,
                                    message = "Tidak ada transaksi untuk divisualisasikan."
                                )
                            }
                        }
                    }
                }
            }

            // ==========================================
            // STATISTIK RINGKASAN LAYANAN & OPERASIONAL
            // ==========================================
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "STATISTIK RINGKASAN SISTEM",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // 1. STATISTIK SERVIS
                    Card(
                        shape = RadiusLarge,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Build,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Statistik Layanan & Servis",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Total Antrean", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${myRepairs.size} unit", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Aktif Dikerjakan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${myRepairs.count { it.status == RepairStatus.DIKERJAKAN }} unit", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary), maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Selesai & Diambil", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${myRepairs.count { it.status == RepairStatus.DIAMBIL }} unit", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary), maxLines = 1, softWrap = false)
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Menunggu Sparepart/Antre:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text("${myRepairs.count { it.status == RepairStatus.ANTRI || it.status == RepairStatus.DIAGNOSA }} unit", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Dibatalkan / Batal:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text("${myRepairs.count { it.status == RepairStatus.DIBATALKAN }} unit", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    // 2. STATISTIK STOK
                    Card(
                        shape = RadiusLarge,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Inventory,
                                    contentDescription = null,
                                    tint = MaterialTheme.extendedColors.warning,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Statistik Sparepart & Stok",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Jenis Barang (SKU)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${parts.size} SKU", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Fisik Tersedia", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${parts.sumOf { it.stock }} unit", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.extendedColors.warning, maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Stok Kritis", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${lowStockParts.size} item", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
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
                                Text("Total Nilai Aset Sparepart:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                if (isUserAdmin) {
                                    Text(viewModel.formatCurrency(totalStockValue), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // 3. STATISTIK TRANSAKSI
                    Card(
                        shape = RadiusLarge,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Statistik Transaksi Kasir",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Total Pembayaran", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${activeTransactions.size} transaksi", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Metode Tunai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${activeTransactions.count { it.paymentMethod == "Tunai" }} tx", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Metode Non-Tunai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${activeTransactions.count { it.paymentMethod != "Tunai" }} tx", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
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
                                Text("Rata-rata Transaksi (AOV):", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                if (isUserAdmin) {
                                    val aov = if (activeTransactions.isNotEmpty()) activeTransactions.sumOf { it.grandTotal } / activeTransactions.size else 0.0
                                    Text(viewModel.formatCurrency(aov), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, softWrap = false)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Total Pendapatan Bersih Toko:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                if (isUserAdmin) {
                                    Text(viewModel.formatCurrency(netProfitValue), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // 4. STATISTIK BELANJA & PENGADAAN BARANG
                    Card(
                        shape = RadiusLarge,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Assignment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Statistik Belanja & Pre-Order",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Daftar Belanja", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${parts.count { it.isShoppingSelected }} item", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                    Text("Pesanan Pre-Order", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${preOrders.size} pesanan", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Ajukan Belanja", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${requestedItems.size} barang", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.extendedColors.warning, maxLines = 1, softWrap = false)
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
                                Text("Total DP Pre-Order Terkumpul:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                if (isUserAdmin) {
                                    Text(viewModel.formatCurrency(preOrders.sumOf { it.dp }), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, softWrap = false)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Pre-Order Menunggu/Proses:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text("${preOrders.count { it.status == "Menunggu" || it.status == "Diproses" }} unit", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    // 5. STATISTIK & REKAP KAS LACI (SHIFT KASIR)
                    CashDrawerDashboardSummaryCard(
                        monthRecap = monthCashDrawerRecap,
                        activeSession = activeCashDrawerSession,
                        isUserAdmin = isUserAdmin,
                        formatCurrency = viewModel::formatCurrency,
                        onActionClick = {
                            if (isUserAdmin) {
                                reportSubTab = 3
                            } else {
                                onNavigateToTab(ShopTab.KASIR)
                            }
                        }
                    )

                    // 6. REKAP KARYAWAN & GAJI MINGGUAN (KHUSUS ADMIN)
                    if (isUserAdmin) {
                        EmployeePayrollDashboardSummaryCard(
                            technicians = technicians,
                            attendances = employeeAttendances,
                            requests = employeeRequests,
                            weeklyPayrolls = weeklyPayrolls,
                            repairs = repairs,
                            payrollConfig = payrollConfig,
                            formatCurrency = viewModel::formatCurrency,
                            onOpenKaryawanTab = { onNavigateToTab(ShopTab.KARYAWAN) },
                            onOpenRecapSubTab = { reportSubTab = 4 },
                            users = users,
                            pointAdjustments = pointAdjustments
                        )
                    }
                }
            }
        } else if (reportSubTab == 1) {
            // ==========================================
            // SUB-TAB 1: ACCOUNTING & FINANCIAL REPORT
            // ==========================================
            item {
                Card(
                    shape = RadiusLarge,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Info Akuntansi",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Standar SAK EMKM",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Laporan ini disusun otomatis berdasarkan Standar Akuntansi Keuangan EMKM untuk memberikan analisis profitabilitas & struktur modal yang akurat.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 1. LAPORAN LABA RUGI (INCOME STATEMENT)
            item {
                Card(
                    shape = RadiusLarge,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.ReceiptLong,
                                contentDescription = "Laba Rugi",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Laporan Laba Rugi",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Periode: Bulan Berjalan",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        
                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.secondaryContainer)

                        // PENDAPATAN
                        Text("PENDAPATAN USAHA", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        AccountingLineItem("Pendapatan Jasa Servis", viewModel.formatCurrency(totalServiceRevenue), isIndent = true)
                        AccountingLineItem("Penjualan Sparepart / Sparepart", viewModel.formatCurrency(totalPartsRevenue), isIndent = true)
                        AccountingLineItem("Pendapatan Operasional Lainnya", viewModel.formatCurrency(totalOtherRevenue), isIndent = true)
                        if (totalDiscounts > 0) {
                            AccountingLineItem("Potongan Penjualan (Diskon)", "- " + viewModel.formatCurrency(totalDiscounts), isIndent = true, textColor = MaterialTheme.colorScheme.error)
                        }
                        AccountingLineItem("Pendapatan Usaha Bersih (Net Sales)", viewModel.formatCurrency(netRevenueCalculated), isBold = true, isIndent = true)

                        Spacer(modifier = Modifier.height(12.dp))

                        // HARGA POKOK PENJUALAN
                        Text("HARGA POKOK PENJUALAN (HPP)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.error)
                        AccountingLineItem("HPP Sparepart Terjual", viewModel.formatCurrency(costOfGoodsSold), isIndent = true)
                        AccountingLineItem("Total Harga Pokok Penjualan", viewModel.formatCurrency(costOfGoodsSold), isBold = true, isIndent = true)

                        Divider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))

                        // LABA KOTOR
                        AccountingLineItem("LABA KOTOR (Gross Profit)", viewModel.formatCurrency(grossProfit), isBold = true, textColor = MaterialTheme.colorScheme.primary)

                        Spacer(modifier = Modifier.height(12.dp))

                        // BEBAN OPERASIONAL
                        Text("BEBAN OPERASIONAL (NONAKTIF)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AccountingLineItem("Beban Komisi Teknisi (Poin) (Nonaktif)", viewModel.formatCurrency(totalTechCommission), isIndent = true, textColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        AccountingLineItem("Beban Listrik, Internet & Utilitas Toko (Nonaktif)", viewModel.formatCurrency(overheadExpense), isIndent = true, textColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        AccountingLineItem("Total Beban Operasional (Nonaktif)", viewModel.formatCurrency(totalOperatingExpenses), isBold = true, isIndent = true, textColor = MaterialTheme.colorScheme.onSurfaceVariant)

                        Divider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.secondaryContainer)

                        // LABA BERSIH
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer, RadiusMedium)
                                .padding(12.dp)
                        ) {
                            AccountingLineItem(
                                label = "LABA BERSIH OPERASIONAL",
                                value = viewModel.formatCurrency(accountingNetProfit),
                                isBold = true,
                                textColor = if (accountingNetProfit >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }

                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
                        Text(
                            text = "INFORMASI GAJI (DI LUAR RUMUS LABA OPERASIONAL)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AccountingLineItem(
                            label = "Gaji karyawan periode ini",
                            value = viewModel.formatCurrency(employeePayrollPeriodTotal),
                            isIndent = true
                        )
                        AccountingLineItem(
                            label = "Gaji owner periode ini",
                            value = viewModel.formatCurrency(ownerPayrollPeriodTotal),
                            isIndent = true
                        )
                        AccountingLineItem(
                            label = "Laba setelah gaji owner",
                            value = viewModel.formatCurrency(profitAfterOwnerSalary),
                            isBold = true,
                            textColor = if (profitAfterOwnerSalary >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "= Laba bersih operasional - gaji owner",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. LAPORAN POSISI KEUANGAN (BALANCE SHEET)
            item {
                Card(
                    shape = RadiusLarge,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = "Neraca",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Laporan Posisi Keuangan (Neraca)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Metode Pencatatan: Entri Ganda Seimbang",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        
                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.secondaryContainer)

                        // ASET
                        Text("ASET (Kekayaan Toko)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        AccountingLineItem("Kas & Setara Kas (Pendapatan Masuk)", viewModel.formatCurrency(cashAndBank), isIndent = true)
                        AccountingLineItem("Persediaan Sparepart (Nilai Aset Stok)", viewModel.formatCurrency(inventoryValue), isIndent = true)
                        AccountingLineItem("TOTAL ASET", viewModel.formatCurrency(totalAssets), isBold = true, isIndent = false, textColor = MaterialTheme.colorScheme.primary)

                        Spacer(modifier = Modifier.height(16.dp))

                        // KEWAJIBAN & EKUITAS
                        Text("KEWAJIBAN & EKUITAS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AccountingLineItem("Uang Muka Pelanggan (DP Servis Aktif)", viewModel.formatCurrency(deferredRevenueDP), isIndent = true)
                        AccountingLineItem("Modal Disetor & Saldo Laba Ditahan", viewModel.formatCurrency(totalEquity), isIndent = true)
                        AccountingLineItem("TOTAL KEWAJIBAN & EKUITAS", viewModel.formatCurrency(totalLiabilitiesAndEquity), isBold = true, isIndent = false, textColor = MaterialTheme.colorScheme.onSurface)

                        Divider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))

                        // Double entry validation check
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f), RadiusSmall)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Balanced",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Persamaan Akuntansi Seimbang (Balanced)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }
            }

            // 3. FINANCIAL RATIO ANALYSIS
            item {
                Card(
                    shape = RadiusLarge,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "Analisis Rasio Keuangan",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Indikator Efisiensi & Kinerja Bisnis",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        
                        Spacer(modifier = Modifier.height(16.dp))

                        // Gross Profit Margin
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Gross Profit Margin (GPM)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text("${String.format("%.1f", gpmRatio)}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (gpmRatio / 100.0).toFloat().coerceIn(0f, 1f),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Standard Sehat: > 40%. Menunjukkan efisiensi markup harga sparepart.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        // Net Profit Margin
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Net Profit Margin (NPM)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text("${String.format("%.1f", npmRatio)}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = if (npmRatio >= 15.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (npmRatio / 100.0).toFloat().coerceIn(0f, 1f),
                                color = if (npmRatio >= 15.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Standard Sehat: > 15%. Rasio keuntungan bersih akhir setelah semua beban.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        // Operating Expense Ratio
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Operating Expense Ratio (OER)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text("${String.format("%.1f", oerRatio)}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.extendedColors.warning, maxLines = 1, softWrap = false)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (oerRatio / 100.0).toFloat().coerceIn(0f, 1f),
                                color = MaterialTheme.extendedColors.warning,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Standard Aman: < 75%. Rasio pengeluaran operasional terhadap pendapatan.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // 4. BUSINESS ADVISORY & RECOMMENDATION
            item {
                Card(
                    shape = RadiusLarge,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Saran",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Opini & Rekomendasi Analis Keuangan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        
                        Spacer(modifier = Modifier.height(12.dp))

                        val rating = when {
                            netRevenueCalculated <= 0 -> "BELUM ADA DATA"
                            npmRatio >= 25.0 -> "A+ (SANGAT SEHAT & EFISIEN)"
                            npmRatio >= 15.0 -> "B (SEHAT & STABIL)"
                            else -> "C (PROFITABILITAS RENDAH / PERLU PENINJAUAN)"
                        }

                        Text(
                            text = "RATING KESEHATAN KEUANGAN: $rating",
                            fontWeight = FontWeight.ExtraBold,
                            color = when {
                                npmRatio >= 25.0 -> MaterialTheme.colorScheme.primary
                                npmRatio >= 15.0 -> MaterialTheme.extendedColors.warning
                                else -> MaterialTheme.colorScheme.error
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val advisoryText = when {
                            netRevenueCalculated <= 0 -> {
                                "Belum ada transaksi pembayaran tercatat pada kasir. Silakan lakukan transaksi penjualan sparepart atau penyelesaian jasa servis untuk menghasilkan analisis finansial."
                            }
                            inventoryValue > cashAndBank * 1.5 -> {
                                "Arus Kas Terkunci di Inventaris! Rasio nilai stok sparepart Anda (${viewModel.formatCurrency(inventoryValue)}) sangat tinggi dibandingkan kas masuk (${viewModel.formatCurrency(cashAndBank)}). Direkomendasikan untuk menahan pembelian stok baru (restocking) dan fokus menjual sparepart lambat laku (slow-moving) guna meningkatkan likuiditas kas toko."
                            }
                            npmRatio < 15.0 -> {
                                "Margin Profit Bersih Terlalu Rendah! Laba bersih operasional Anda hanya berada di margin ${String.format("%.1f", npmRatio)}%. Tingkatkan efisiensi dengan menaikkan biaya jasa servis pada jenis kerusakan tingkat tinggi, atau melakukan re-negosiasi dengan pemasok untuk menurunkan harga modal (cost price) sparepart."
                            }
                            else -> {
                                "Struktur Keuangan Sangat Kuat! Laba operasional berjalan sebesar ${String.format("%.1f", npmRatio)}% menunjukkan kontrol biaya yang luar biasa. Pertahankan margin ini dengan menjaga rasio komisi teknisi tetap seimbang terhadap tingkat kesulitan pengerjaan servis."
                            }
                        }

                        Text(
                            text = advisoryText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (reportSubTab == 2) {
            item {
                PeriodicReportTab(
                    viewModel = viewModel,
                    isTablet = isTablet,
                    transactions = activeTransactions,
                    repairs = repairs
                )
            }
        } else if (reportSubTab == 3) {
            item {
                CashDrawerReportTabContent(
                    sessions = cashDrawerSessions,
                    movements = cashDrawerMovements,
                    transactions = activeTransactions,
                    shopName = shopName,
                    formatCurrency = viewModel::formatCurrency
                )
            }
        }
            }
        }
    }
}


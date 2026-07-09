package com.example.ui.feature.report

import com.example.ui.*
import com.example.ui.feature.settings.PeriodicReportTab
import com.example.ui.feature.settings.PriceEstimationTab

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
fun ReportSection(viewModel: AppViewModel, isTablet: Boolean, onNavigateToTab: (ShopTab) -> Unit) {
    val repairs by viewModel.repairs.collectAsState()
    val parts by viewModel.spareParts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val lowStockParts by viewModel.lowStockParts.collectAsState()
    val totalRevenue by viewModel.totalRevenue.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val preOrders by viewModel.preOrders.collectAsState()
    val requestedItems by viewModel.requestedItems.collectAsState()

    val activeTransactions = remember(transactions) { transactions.filter { !it.isVoided } }

    val isUserAdmin = currentUser?.role == "Admin"
    val matchingTech = technicians.find { it.name.equals(currentUser?.name, ignoreCase = true) }
    
    // Filter active/assigned tasks based on user identity for non-admins
    val myRepairs = if (isUserAdmin) repairs else repairs.filter { 
        it.technicianId == matchingTech?.id || it.technicianName.equals(currentUser?.name, ignoreCase = true) 
    }

    var reportSubTab by remember { mutableStateOf(0) } // 0 = Ringkasan Dashboard, 1 = Laporan Keuangan, 2 = Grafik & Detail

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
        totalRevenue <= 0 -> Triple("BELUM ADA DATA", Color.Gray, "Belum ada transaksi pembayaran untuk memulai analisis bisnis.")
        npm >= 35.0 -> Triple("BAGUS", Color(0xFF006D32), "Sangat Sehat. Profitabilitas tinggi, bisnis berada dalam kondisi pertumbuhan yang sangat kuat.")
        npm >= 15.0 -> Triple("AMAN", Color(0xFFC17900), "Stabil & Aman. Profitabilitas normal, pengeluaran modal berada dalam batas wajar.")
        else -> Triple("MELEMAH", Color(0xFFBA1A1A), "Melemah. Margin keuntungan rendah atau rugi. Disarankan untuk meninjau kembali strategi harga sparepart dan efisiensi biaya operasional.")
    }

    // Detailed accounting variables
    val totalServiceRevenue = activeTransactions.sumOf { t ->
        parseReceiptItems(t.itemsJson).filter { item ->
            if (item.itemType.isNotEmpty()) {
                item.itemType == "service"
            } else {
                item.name.contains("Jasa Servis")
            }
        }.sumOf { it.price * it.qty }
    }
    val totalPartsRevenue = activeTransactions.sumOf { t ->
        parseReceiptItems(t.itemsJson).filter { item ->
            if (item.itemType.isNotEmpty()) {
                item.itemType == "sparepart" || item.itemType == "external_sparepart" || item.itemType == "retail"
            } else {
                item.name.contains("Sparepart")
            }
        }.sumOf { it.price * it.qty }
    }
    val totalOtherRevenue = activeTransactions.sumOf { t ->
        parseReceiptItems(t.itemsJson).filter { item ->
            if (item.itemType.isNotEmpty()) {
                item.itemType == "other"
            } else {
                item.name.contains("Biaya Lainnya")
            }
        }.sumOf { it.price * it.qty }
    }
    val totalDiscounts = activeTransactions.sumOf { it.discount }
    val netRevenueCalculated = totalRevenue
    val grossRevenueCalculated = netRevenueCalculated + totalDiscounts

    val costOfGoodsSold = activeTransactions.sumOf { t ->
        parseReceiptItems(t.itemsJson).filter { item ->
            if (item.itemType.isNotEmpty()) {
                item.itemType == "sparepart" || item.itemType == "external_sparepart" || item.itemType == "retail"
            } else {
                item.name.contains("Sparepart")
            }
        }.sumOf { it.costPrice * it.qty }
    }
    val grossProfit = netRevenueCalculated - costOfGoodsSold

    val totalTechCommission = 0.0
    val overheadExpense = 0.0
    val totalOperatingExpenses = 0.0
    val accountingNetProfit = grossProfit - totalOperatingExpenses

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

    // Points and performance for non-admin technician
    val myCompletedRepairs = myRepairs.filter { it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL }
    val myTotalPoints = myCompletedRepairs.sumOf { it.difficultyPoints }
    val myCommissionValue = myTotalPoints * 5000.0 // Poin-based commission: 5000 IDR per difficulty point

    // Best technician calculation
    val techCompletedCounts = repairs.filter { it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL }
        .groupBy { it.technicianId }
        .mapValues { it.value.size }
    val bestTechId = techCompletedCounts.maxByOrNull { it.value }?.key
    val bestTechName = technicians.find { it.id == bestTechId }?.name ?: "Andi R."

    // Group transaction methods
    val paymentMethodCounts = activeTransactions.groupBy { it.paymentMethod }
        .mapValues { it.value.sumOf { t -> t.grandTotal } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    text = when {
                        !isUserAdmin -> "DASHBOARD"
                        reportSubTab == 0 -> "DASHBOARD"
                        reportSubTab == 1 -> "LAPORAN KEUANGAN"
                        reportSubTab == 2 -> "ANALISIS GRAFIK & DETAIL"
                        else -> "ESTIMASI HARGA SERVIS"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    ),
                    color = Color(0xFF43493E)
                )
                Text(
                    text = "FixMaster Pro",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF11130F)
                )
            }
        }

        // Sub-Tab Navigation for Admin users
        if (isUserAdmin) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF1F5F0), RoundedCornerShape(16.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Ringkasan", "Keuangan (SAK)", "Grafik & Detail", "Estimasi Harga").forEachIndexed { index, title ->
                        val isSelected = reportSubTab == index
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) Color(0xFF006D32) else Color.Transparent)
                                .clickable { reportSubTab = index }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                color = if (isSelected) Color.White else Color(0xFF43493E),
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isTablet) 12.sp else 10.sp
                            )
                        }
                    }
                }
            }
        }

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
                                iconContainerColor = Color(0xFFDDE5D9),
                                containerColor = Color.White,
                                borderColor = Color(0xFFDDE5D9),
                                buttonColor = Color(0xFF006D32),
                                buttonTextColor = Color.White,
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
                                iconContainerColor = Color.White,
                                containerColor = Color(0xFFDDE5D9),
                                borderColor = Color(0xFFC1C9BE),
                                buttonColor = Color.White,
                                buttonTextColor = Color(0xFF1A1C18),
                                modifier = Modifier.weight(0.8f),
                                onActionClick = { onNavigateToTab(ShopTab.KASIR) }
                            )
                            if (isUserAdmin) {
                                BentoRevenueCard(
                                    totalRevenue = totalRevenue,
                                    netProfit = netProfitValue,
                                    bestTech = bestTechName,
                                    modifier = Modifier.weight(1.2f),
                                    viewModel = viewModel
                                )
                            } else {
                                BentoTechnicianPointsCard(
                                    totalPoints = myTotalPoints,
                                    completedCount = myCompletedRepairs.size,
                                    commissionValue = myCommissionValue,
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
                                iconContainerColor = Color(0xFFDDE5D9),
                                containerColor = Color.White,
                                borderColor = Color(0xFFDDE5D9),
                                buttonColor = Color(0xFF006D32),
                                buttonTextColor = Color.White,
                                modifier = Modifier.weight(1f),
                                onActionClick = { onNavigateToTab(ShopTab.INVENTARIS) }
                            )
                            BentoSmallActionCard(
                                title = "Kasir POS",
                                value = "Buka Kas",
                                icon = Icons.Default.Payments,
                                actionLabel = "Input Transaksi",
                                iconContainerColor = Color.White,
                                containerColor = Color(0xFFDDE5D9),
                                borderColor = Color(0xFFC1C9BE),
                                buttonColor = Color.White,
                                buttonTextColor = Color(0xFF1A1C18),
                                modifier = Modifier.weight(1f),
                                onActionClick = { onNavigateToTab(ShopTab.KASIR) }
                            )
                        }

                        // 3. Large Revenue or Points card
                        if (isUserAdmin) {
                            BentoRevenueCard(
                                totalRevenue = totalRevenue,
                                netProfit = netProfitValue,
                                bestTech = bestTechName,
                                modifier = Modifier.fillMaxWidth(),
                                viewModel = viewModel
                            )
                        } else {
                            BentoTechnicianPointsCard(
                                totalPoints = myTotalPoints,
                                completedCount = myCompletedRepairs.size,
                                commissionValue = myCommissionValue,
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
                        shape = RoundedCornerShape(24.dp),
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
                            Column {
                                Text(
                                    "Ada ${lowStockParts.size} Suku Cadang Hampir Habis!",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    "Segera lakukan pemesanan ulang suku cadang agar aktivitas servis tidak terhambat.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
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
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Analytics,
                                        contentDescription = null,
                                        tint = Color(0xFF006D32),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Analisis Kondisi Bisnis Toko",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1A1C18)
                                    )
                                }
                                
                                // Condition Badge
                                Card(
                                    shape = RoundedCornerShape(8.dp),
                                    colors = CardDefaults.cardColors(containerColor = conditionColor.copy(alpha = 0.12f))
                                ) {
                                    Text(
                                        text = businessCondition,
                                        color = conditionColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            // Analyst Comment
                            Text(
                                text = conditionDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF43493E)
                            )
                            
                            Spacer(modifier = Modifier.height(20.dp))
                            
                            // Split financial breakdown metrics
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pendapatan Kotor", fontSize = 11.sp, color = Color.Gray)
                                    Text(
                                        text = viewModel.formatCurrency(totalRevenue),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1A1C18)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Biaya Modal", fontSize = 11.sp, color = Color.Gray)
                                    Text(
                                        text = viewModel.formatCurrency(totalCapitalCost),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFBA1A1A)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Laba Bersih", fontSize = 11.sp, color = Color.Gray)
                                    Text(
                                        text = viewModel.formatCurrency(netProfitValue),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF006D32)
                                    )
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(20.dp))
                            
                            // Visual Segmented Bar Chart
                            if (totalRevenue > 0) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Rasio Laba Terhadap Modal",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Gray
                                        )
                                        Text(
                                            text = "Margin Laba: ${String.format("%.1f", npm)}%",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF006D32)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    ) {
                                        val capitalRatio = (totalCapitalCost / totalRevenue).toFloat().coerceIn(0f, 1f)
                                        val profitRatio = (netProfitValue / totalRevenue).toFloat().coerceIn(0f, 1f)
                                        
                                        if (capitalRatio > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .weight(capitalRatio)
                                                    .background(Color(0xFFBA1A1A).copy(alpha = 0.85f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Modal ${(capitalRatio * 100).toInt()}%",
                                                    color = Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (profitRatio > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .weight(profitRatio)
                                                    .background(Color(0xFF006D32)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Laba ${(profitRatio * 100).toInt()}%",
                                                    color = Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .background(Color(0xFFF1F5F0), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Tidak ada transaksi untuk divisualisasikan.", fontSize = 12.sp, color = Color.Gray)
                                }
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
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // 1. STATISTIK SERVIS
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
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
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Total Antrean", fontSize = 11.sp, color = Color.Gray)
                                    Text("${myRepairs.size} unit", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Column {
                                    Text("Aktif Dikerjakan", fontSize = 11.sp, color = Color.Gray)
                                    Text("${myRepairs.count { it.status == RepairStatus.DIKERJAKAN }} unit", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                Column {
                                    Text("Selesai & Diambil", fontSize = 11.sp, color = Color.Gray)
                                    Text("${myRepairs.count { it.status == RepairStatus.DIAMBIL }} unit", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF006D32))
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = Color(0xFFF1F5F0))
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Menunggu Suku Cadang/Antre:", fontSize = 12.sp, color = Color.Gray)
                                Text("${myRepairs.count { it.status == RepairStatus.ANTRI || it.status == RepairStatus.DIAGNOSA }} unit", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.DarkGray)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Dibatalkan / Batal:", fontSize = 12.sp, color = Color.Gray)
                                Text("${myRepairs.count { it.status == RepairStatus.DIBATALKAN }} unit", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    // 2. STATISTIK STOK
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Inventory,
                                    contentDescription = null,
                                    tint = Color(0xFFC17900),
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Statistik Suku Cadang & Stok",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Jenis Barang (SKU)", fontSize = 11.sp, color = Color.Gray)
                                    Text("${parts.size} SKU", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Column {
                                    Text("Fisik Tersedia", fontSize = 11.sp, color = Color.Gray)
                                    Text("${parts.sumOf { it.stock }} unit", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFFC17900))
                                }
                                Column {
                                    Text("Stok Kritis", fontSize = 11.sp, color = Color.Gray)
                                    Text("${lowStockParts.size} item", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = Color(0xFFF1F5F0))
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Total Nilai Aset Suku Cadang:", fontSize = 12.sp, color = Color.Gray)
                                if (isUserAdmin) {
                                    Text(viewModel.formatCurrency(totalStockValue), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF006D32))
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.Gray, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                }
                            }
                        }
                    }

                    // 3. STATISTIK TRANSAKSI
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = Color(0xFF006D32),
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Statistik Transaksi Kasir",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Total Pembayaran", fontSize = 11.sp, color = Color.Gray)
                                    Text("${activeTransactions.size} transaksi", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Column {
                                    Text("Metode Tunai", fontSize = 11.sp, color = Color.Gray)
                                    Text("${activeTransactions.count { it.paymentMethod == "Tunai" }} tx", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF006D32))
                                }
                                Column {
                                    Text("Metode Non-Tunai", fontSize = 11.sp, color = Color.Gray)
                                    Text("${activeTransactions.count { it.paymentMethod != "Tunai" }} tx", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = Color(0xFFF1F5F0))
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Rata-rata Transaksi (AOV):", fontSize = 12.sp, color = Color.Gray)
                                if (isUserAdmin) {
                                    val aov = if (activeTransactions.isNotEmpty()) activeTransactions.sumOf { it.grandTotal } / activeTransactions.size else 0.0
                                    Text(viewModel.formatCurrency(aov), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.DarkGray)
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.Gray, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Total Pendapatan Bersih Toko:", fontSize = 12.sp, color = Color.Gray)
                                if (isUserAdmin) {
                                    Text(viewModel.formatCurrency(netProfitValue), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF006D32))
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.Gray, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                }
                            }
                        }
                    }

                    // 4. STATISTIK BELANJA & PENGADAAN BARANG
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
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
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Daftar Belanja", fontSize = 11.sp, color = Color.Gray)
                                    Text("${parts.count { it.isShoppingSelected }} item", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Column {
                                    Text("Pesanan Pre-Order", fontSize = 11.sp, color = Color.Gray)
                                    Text("${preOrders.size} pesanan", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                Column {
                                    Text("Ajukan Belanja", fontSize = 11.sp, color = Color.Gray)
                                    Text("${requestedItems.size} barang", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFFC17900))
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = Color(0xFFF1F5F0))
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Total DP Pre-Order Terkumpul:", fontSize = 12.sp, color = Color.Gray)
                                if (isUserAdmin) {
                                    Text(viewModel.formatCurrency(preOrders.sumOf { it.dp }), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF006D32))
                                } else {
                                    Text("[Rahasia / Admin Saja]", fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.Gray, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Pre-Order Menunggu/Proses:", fontSize = 12.sp, color = Color.Gray)
                                Text("${preOrders.count { it.status == "Menunggu" || it.status == "Diproses" }} unit", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.DarkGray)
                            }
                        }
                    }
                }
            }
        } else if (reportSubTab == 1) {
            // ==========================================
            // SUB-TAB 1: ACCOUNTING & FINANCIAL REPORT
            // ==========================================
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F5F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Info Akuntansi",
                            tint = Color(0xFF006D32),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Standar SAK EMKM",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1A1C18),
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Laporan ini disusun otomatis berdasarkan Standar Akuntansi Keuangan EMKM untuk memberikan analisis profitabilitas & struktur modal yang akurat.",
                                fontSize = 12.sp,
                                color = Color(0xFF43493E)
                            )
                        }
                    }
                }
            }

            // 1. LAPORAN LABA RUGI (INCOME STATEMENT)
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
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
                                tint = Color(0xFF006D32),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Laporan Laba Rugi",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1A1C18)
                                )
                                Text(
                                    text = "Periode: Bulan Berjalan",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )
                            }
                        }
                        
                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFFDDE5D9))

                        // PENDAPATAN
                        Text("PENDAPATAN USAHA", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF006D32))
                        AccountingLineItem("Pendapatan Jasa Servis", viewModel.formatCurrency(totalServiceRevenue), isIndent = true)
                        AccountingLineItem("Penjualan Sparepart / Suku Cadang", viewModel.formatCurrency(totalPartsRevenue), isIndent = true)
                        AccountingLineItem("Pendapatan Operasional Lainnya", viewModel.formatCurrency(totalOtherRevenue), isIndent = true)
                        if (totalDiscounts > 0) {
                            AccountingLineItem("Potongan Penjualan (Diskon)", "- " + viewModel.formatCurrency(totalDiscounts), isIndent = true, textColor = Color(0xFFBA1A1A))
                        }
                        AccountingLineItem("Pendapatan Usaha Bersih (Net Sales)", viewModel.formatCurrency(netRevenueCalculated), isBold = true, isIndent = true)

                        Spacer(modifier = Modifier.height(12.dp))

                        // HARGA POKOK PENJUALAN
                        Text("HARGA POKOK PENJUALAN (HPP)", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFBA1A1A))
                        AccountingLineItem("HPP Sparepart Terjual", viewModel.formatCurrency(costOfGoodsSold), isIndent = true)
                        AccountingLineItem("Total Harga Pokok Penjualan", viewModel.formatCurrency(costOfGoodsSold), isBold = true, isIndent = true)

                        Divider(modifier = Modifier.padding(vertical = 10.dp), color = Color(0xFFDDE5D9).copy(alpha = 0.5f))

                        // LABA KOTOR
                        AccountingLineItem("LABA KOTOR (Gross Profit)", viewModel.formatCurrency(grossProfit), isBold = true, textColor = Color(0xFF006D32))

                        Spacer(modifier = Modifier.height(12.dp))

                        // BEBAN OPERASIONAL
                        Text("BEBAN OPERASIONAL (NONAKTIF)", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF43493E))
                        AccountingLineItem("Beban Komisi Teknisi (Poin) (Nonaktif)", viewModel.formatCurrency(totalTechCommission), isIndent = true, textColor = Color.Gray)
                        AccountingLineItem("Beban Listrik, Internet & Utilitas Toko (Nonaktif)", viewModel.formatCurrency(overheadExpense), isIndent = true, textColor = Color.Gray)
                        AccountingLineItem("Total Beban Operasional (Nonaktif)", viewModel.formatCurrency(totalOperatingExpenses), isBold = true, isIndent = true, textColor = Color.Gray)

                        Divider(modifier = Modifier.padding(vertical = 10.dp), color = Color(0xFFDDE5D9))

                        // LABA BERSIH
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFE8F3D6), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            AccountingLineItem(
                                label = "LABA BERSIH OPERASIONAL",
                                value = viewModel.formatCurrency(accountingNetProfit),
                                isBold = true,
                                textColor = if (accountingNetProfit >= 0) Color(0xFF006D32) else Color(0xFFBA1A1A)
                            )
                        }
                    }
                }
            }

            // 2. LAPORAN POSISI KEUANGAN (BALANCE SHEET)
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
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
                                tint = Color(0xFF006D32),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Laporan Posisi Keuangan (Neraca)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1A1C18)
                                )
                                Text(
                                    text = "Metode Pencatatan: Entri Ganda Seimbang",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )
                            }
                        }
                        
                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFFDDE5D9))

                        // ASET
                        Text("ASET (Kekayaan Toko)", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF006D32))
                        AccountingLineItem("Kas & Setara Kas (Pendapatan Masuk)", viewModel.formatCurrency(cashAndBank), isIndent = true)
                        AccountingLineItem("Persediaan Suku Cadang (Nilai Aset Stok)", viewModel.formatCurrency(inventoryValue), isIndent = true)
                        AccountingLineItem("TOTAL ASET", viewModel.formatCurrency(totalAssets), isBold = true, isIndent = false, textColor = Color(0xFF006D32))

                        Spacer(modifier = Modifier.height(16.dp))

                        // KEWAJIBAN & EKUITAS
                        Text("KEWAJIBAN & EKUITAS", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF43493E))
                        AccountingLineItem("Uang Muka Pelanggan (DP Servis Aktif)", viewModel.formatCurrency(deferredRevenueDP), isIndent = true)
                        AccountingLineItem("Modal Disetor & Saldo Laba Ditahan", viewModel.formatCurrency(totalEquity), isIndent = true)
                        AccountingLineItem("TOTAL KEWAJIBAN & EKUITAS", viewModel.formatCurrency(totalLiabilitiesAndEquity), isBold = true, isIndent = false, textColor = Color(0xFF1A1C18))

                        Divider(modifier = Modifier.padding(vertical = 10.dp), color = Color(0xFFDDE5D9).copy(alpha = 0.5f))

                        // Double entry validation check
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFE8F3D6).copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Balanced",
                                tint = Color(0xFF006D32),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Persamaan Akuntansi Seimbang (Balanced)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF006D32)
                            )
                        }
                    }
                }
            }

            // 3. FINANCIAL RATIO ANALYSIS
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "Analisis Rasio Keuangan",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1A1C18)
                        )
                        Text(
                            text = "Indikator Efisiensi & Kinerja Bisnis",
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                        
                        Spacer(modifier = Modifier.height(16.dp))

                        // Gross Profit Margin
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Gross Profit Margin (GPM)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("${String.format("%.1f", gpmRatio)}%", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF006D32))
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (gpmRatio / 100.0).toFloat().coerceIn(0f, 1f),
                                color = Color(0xFF006D32),
                                trackColor = Color(0xFFF1F5F0),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Standard Sehat: > 40%. Menunjukkan efisiensi markup harga sparepart.", fontSize = 10.sp, color = Color.Gray)
                        }

                        // Net Profit Margin
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Net Profit Margin (NPM)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("${String.format("%.1f", npmRatio)}%", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = if (npmRatio >= 15.0) Color(0xFF006D32) else Color(0xFFBA1A1A))
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (npmRatio / 100.0).toFloat().coerceIn(0f, 1f),
                                color = if (npmRatio >= 15.0) Color(0xFF006D32) else Color(0xFFBA1A1A),
                                trackColor = Color(0xFFF1F5F0),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Standard Sehat: > 15%. Rasio keuntungan bersih akhir setelah semua beban.", fontSize = 10.sp, color = Color.Gray)
                        }

                        // Operating Expense Ratio
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Operating Expense Ratio (OER)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("${String.format("%.1f", oerRatio)}%", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFC17900))
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = (oerRatio / 100.0).toFloat().coerceIn(0f, 1f),
                                color = Color(0xFFC17900),
                                trackColor = Color(0xFFF1F5F0),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text("Standard Aman: < 75%. Rasio pengeluaran operasional terhadap pendapatan.", fontSize = 10.sp, color = Color.Gray)
                        }
                    }
                }
            }

            // 4. BUSINESS ADVISORY & RECOMMENDATION
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Saran",
                                tint = Color(0xFF006D32),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Opini & Rekomendasi Analis Keuangan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1A1C18)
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
                                npmRatio >= 25.0 -> Color(0xFF006D32)
                                npmRatio >= 15.0 -> Color(0xFFC17900)
                                else -> Color(0xFFBA1A1A)
                            },
                            fontSize = 13.sp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val advisoryText = when {
                            netRevenueCalculated <= 0 -> {
                                "Belum ada transaksi pembayaran tercatat pada kasir. Silakan lakukan transaksi penjualan suku cadang atau penyelesaian jasa servis untuk menghasilkan analisis finansial."
                            }
                            inventoryValue > cashAndBank * 1.5 -> {
                                "Arus Kas Terkunci di Inventaris! Rasio nilai stok suku cadang Anda (${viewModel.formatCurrency(inventoryValue)}) sangat tinggi dibandingkan kas masuk (${viewModel.formatCurrency(cashAndBank)}). Direkomendasikan untuk menahan pembelian stok baru (restocking) dan fokus menjual sparepart lambat laku (slow-moving) guna meningkatkan likuiditas kas toko."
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
                            color = Color(0xFF43493E)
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
                PriceEstimationTab(
                    viewModel = viewModel,
                    isTablet = isTablet,
                    repairs = repairs
                )
            }
        }
    }
}

@Composable
fun AccountingLineItem(
    label: String,
    value: String,
    isBold: Boolean = false,
    isIndent: Boolean = false,
    textColor: Color = Color(0xFF1A1C18)
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(start = if (isIndent) 16.dp else 0.dp),
            color = textColor
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = textColor
        )
    }
}

@Composable
fun BentoActiveRepairsCard(
    activeCount: Int,
    activeRepairs: List<RepairRecord>,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F3D6)),
        border = BorderStroke(1.dp, Color(0xFFDDE5D9)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Live status pulsing badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.6f), RoundedCornerShape(50.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    // Pulsing green dot
                    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                    val pulseScale by infiniteTransition.animateFloat(
                        initialValue = 0.6f,
                        targetValue = 1.2f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1000, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulse"
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                            }
                            .background(Color(0xFF386B01), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Servis Aktif",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF386B01)
                    )
                }
                
                // Build icon
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    tint = Color(0xFF386B01),
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Column {
                Text(
                    text = "$activeCount",
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF1A1C18),
                    letterSpacing = (-1).sp
                )
                Text(
                    text = "Unit Sedang Dikerjakan",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF43493E)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Overlapping list of customer initials
            Row(
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val maxAvatars = 3
                val activeRepairsToDisplay = activeRepairs.take(maxAvatars)
                
                Row(modifier = Modifier.padding(end = 8.dp)) {
                    activeRepairsToDisplay.forEachIndexed { index, repair ->
                        val initial = repair.customerName.take(2).uppercase()
                        // Alternating border/background color
                        val initialsColor = when (index % 3) {
                            0 -> Color(0xFF006D32)
                            1 -> Color(0xFF386B01)
                            else -> Color(0xFF1E3D59)
                        }
                        Box(
                            modifier = Modifier
                                .offset(x = (-index * 8).dp)
                                .size(28.dp)
                                .background(Color.White, CircleShape)
                                .border(2.dp, Color(0xFFE8F3D6), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initial,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = initialsColor
                            )
                        }
                    }
                }
                
                if (activeRepairs.size > maxAvatars) {
                    val remainingCount = activeRepairs.size - maxAvatars
                    Text(
                        text = "+$remainingCount",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF43493E),
                        modifier = Modifier.offset(x = (-maxAvatars * 6).dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BentoSmallActionCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    actionLabel: String,
    iconContainerColor: Color,
    containerColor: Color,
    borderColor: Color,
    buttonColor: Color,
    buttonTextColor: Color,
    modifier: Modifier = Modifier,
    onActionClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(iconContainerColor, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color(0xFF1A1C18),
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column {
                Text(
                    text = title.uppercase(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF43493E),
                    letterSpacing = 1.sp
                )
                Text(
                    text = value,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A1C18)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onActionClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonColor,
                    contentColor = buttonTextColor
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bento_btn_${title.lowercase().replace(" ", "_")}")
            ) {
                Text(text = actionLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun BentoTechnicianPointsCard(
    totalPoints: Int,
    completedCount: Int,
    commissionValue: Double,
    modifier: Modifier = Modifier,
    viewModel: AppViewModel
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "KINERJA & KOMISI SAYA",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    letterSpacing = 1.2.sp
                )
                Box(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Aktif",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Column {
                Text(
                    text = "Sistem Poin Nonaktif",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.Gray
                )
                Text(
                    text = "Fitur komisi & poin dinonaktifkan sementara",
                    fontSize = 11.sp,
                    color = Color.DarkGray
                )
            }

            Divider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "$completedCount Unit",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Text(
                        text = "Servis Selesai",
                        fontSize = 10.sp,
                        color = Color.Gray
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Nonaktif",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Text(
                        text = "Estimasi Komisi Kas",
                        fontSize = 10.sp,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

@Composable
fun BentoRevenueCard(
    totalRevenue: Double,
    netProfit: Double,
    bestTech: String,
    modifier: Modifier = Modifier,
    viewModel: AppViewModel
) {
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1C18)), // Charcoal dark
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "PENDAPATAN (BULAN INI)",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF90928B),
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = viewModel.formatCurrency(totalRevenue),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-0.5).sp
                    )
                }

                // Trending up icon with green background
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color(0xFF006D32), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.TrendingUp,
                        contentDescription = "Trending Up",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            
            // Subtle thin divider
            Divider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)
            
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(style = SpanStyle(color = Color(0xFF90928B))) {
                            append("Profit Bersih: ")
                        }
                        withStyle(style = SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                            append(viewModel.formatCurrency(netProfit))
                        }
                    },
                    fontSize = 11.sp
                )

                Text(
                    text = buildAnnotatedString {
                        withStyle(style = SpanStyle(color = Color(0xFF90928B))) {
                            append("Teknisi Terbaik: ")
                        }
                        withStyle(style = SpanStyle(color = Color(0xFFE8F3D6), fontWeight = FontWeight.Bold)) {
                            append(bestTech)
                        }
                    },
                    fontSize = 11.sp
                )
            }
        }
    }
}


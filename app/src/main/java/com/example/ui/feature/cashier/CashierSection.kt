package com.example.ui.feature.cashier

import com.example.ui.theme.extendedColors

import com.example.ui.theme.*
import com.example.ui.*
import com.example.ui.components.DatePeriodFilter
import com.example.ui.components.DatePeriodFilterBar
import com.example.ui.components.EmptyState
import com.example.ui.components.ThousandsVisualTransformation
import com.example.ui.components.filterMoneyDigits
import com.example.ui.feature.settings.saveReceiptToGallery
import com.example.ui.feature.settings.shareReceiptAsPng
import com.example.ui.feature.settings.shareReceiptText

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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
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



// ==========================================
// 4. CASHIER & INTEGRATED POS SECTION
// ==========================================
enum class POSSortKey { NAMA, HARGA, STOK }

@Composable
fun CashierSection(
    viewModel: AppViewModel,
    isTablet: Boolean,
    pendingRepair: RepairRecord?,
    onClearPendingRepair: () -> Unit,
    onNavigateToTab: (ShopTab) -> Unit = {}
) {
    val customers by viewModel.customers.collectAsState()
    val parts by viewModel.spareParts.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var checkoutCustomerId by remember { mutableStateOf<Int?>(null) }
    var checkoutCustomerName by remember { mutableStateOf("Umum") }
    var transactionDate by remember { mutableStateOf(Calendar.getInstance()) }
    
    // Cart holds parts sold directly
    val cartItems = remember { mutableStateListOf<Pair<SparePart, Int>>() }
    var discountInput by remember { mutableStateOf("0") }
    var selectedPaymentMethod by remember { mutableStateOf("Tunai") }
    var selectedPaymentStatus by remember { mutableStateOf(com.example.data.PaymentStatus.LUNAS) }
    var amountPaidInput by remember { mutableStateOf("") }
    
    // POS Spareparts management states
    var pSearchQuery by remember { mutableStateOf("") }
    var pSortKey by remember { mutableStateOf(POSSortKey.NAMA) }
    var pSortAscending by remember { mutableStateOf(true) }
    var pSortExpanded by remember { mutableStateOf(false) }

    val filteredPOSParts = remember(pSearchQuery, pSortKey, pSortAscending, parts) {
        parts.filter {
            it.name.contains(pSearchQuery, ignoreCase = true) ||
            it.sku.contains(pSearchQuery, ignoreCase = true)
        }.let { list ->
            val sorted = when (pSortKey) {
                POSSortKey.NAMA -> list.sortedBy { it.name.lowercase() }
                POSSortKey.HARGA -> list.sortedBy { it.sellPrice }
                POSSortKey.STOK -> list.sortedBy { it.stock }
            }
            if (pSortAscending) sorted else sorted.reversed()
        }
    }
    
    // Receipt Printing Simulator dialog
    var showReceiptReceipt by remember { mutableStateOf<Transaction?>(null) }
    var deleteConfirmType by remember { mutableStateOf<String?>(null) } // "transaction"
    var itemToDelete by remember { mutableStateOf<Transaction?>(null) }
    var selectedTransactionDetail by remember { mutableStateOf<Transaction?>(null) }
    var searchHistoryQuery by remember { mutableStateOf("") }

    val currentUser by viewModel.currentUser.collectAsState()
    val isUserAdmin = currentUser?.role == "Admin"
    val cashDrawerSessions by viewModel.cashDrawerSessions.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val activeCashDrawerSession by viewModel.activeCashDrawerSession.collectAsState()
    val shopName by viewModel.shopName.collectAsState()

    var showOpenCashDrawerDialog by remember { mutableStateOf(false) }
    var showCloseCashDrawerDialog by remember { mutableStateOf(false) }
    var showCashMovementDialog by remember { mutableStateOf(false) }
    var cashMovementInitialType by remember { mutableStateOf("OUT") }
    var showCashDrawerManagerDialog by remember { mutableStateOf(false) }
    var dismissPosDrawerBanner by remember { mutableStateOf(false) }

    var showNewTransactionForm by remember { mutableStateOf(false) }
    var showCartDialog by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }

    var dealTotalInput by remember { mutableStateOf("") }
    var serviceFeeInput by remember { mutableStateOf("0") }
    var otherFeeInput by remember { mutableStateOf("0") }
    val externalParts = remember { mutableStateListOf<ExternalPart>() }
    var isEditingBill by remember { mutableStateOf(false) }
    var showCheckoutConfirmDialog by remember { mutableStateOf(false) }
    var showDetailPembayaranSheet by remember { mutableStateOf(false) }
    var isProcessingCheckout by remember { mutableStateOf(false) }

    var selectedWarrantyDays by remember { mutableStateOf(0) }
    var showHandoverConfirmDialog by remember { mutableStateOf(false) }

    val isHandoverMode = pendingRepair != null && (
        pendingRepair.status == com.example.domain.model.RepairStatus.DIBATALKAN ||
            pendingRepair.status == com.example.domain.model.RepairStatus.TIDAK_BISA
        )

    // If a repair checkout was triggered, pre-fill details and reset stale payment state!
    LaunchedEffect(pendingRepair) {
        dealTotalInput = ""
        if (pendingRepair != null) {
            val isHandover = pendingRepair.status == com.example.domain.model.RepairStatus.DIBATALKAN ||
                pendingRepair.status == com.example.domain.model.RepairStatus.TIDAK_BISA
            checkoutCustomerId = pendingRepair.customerId?.takeIf { it > 0 }
            checkoutCustomerName = pendingRepair.customerName.trim().ifBlank { "Umum" }
            serviceFeeInput = if (isHandover) "0" else pendingRepair.serviceFee.toLong().coerceAtLeast(0L).toString().take(12)
            otherFeeInput = "0"
            externalParts.clear()
            discountInput = "0"
            amountPaidInput = ""
            selectedPaymentMethod = "Tunai"
            selectedPaymentStatus = com.example.data.PaymentStatus.LUNAS
            isEditingBill = false
            showDetailPembayaranSheet = false
            showCheckoutConfirmDialog = false
            showHandoverConfirmDialog = false
            selectedWarrantyDays = if (isHandover) 0 else pendingRepair.warrantyDays
            showNewTransactionForm = true // Auto-switch to Transaksi Baru when checkout from repair page
        }
    }

    // Intercept back button to replace Batal Bayar button
    BackHandler(enabled = showNewTransactionForm) {
        if (pendingRepair != null) {
            onClearPendingRepair()
        }
        showNewTransactionForm = false
    }

    // For transaction history filters:
    val context = LocalContext.current
    val calendar = remember { Calendar.getInstance() }
    var selectedDate by remember { mutableStateOf(calendar.time) }
    val dateSetListener = DatePickerDialog.OnDateSetListener { _, year, month, dayOfMonth ->
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month)
        calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)
        selectedDate = calendar.time
    }
    val datePickerDialog = remember {
        DatePickerDialog(
            context,
            dateSetListener,
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    val monthsList = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )
    val currentCal = remember { Calendar.getInstance() }
    var selectedMonthIdx by remember { mutableStateOf(currentCal.get(Calendar.MONTH)) }
    var selectedYear by remember { mutableStateOf(currentCal.get(Calendar.YEAR)) }

    val allTransactions by viewModel.transactions.collectAsState(initial = emptyList())
    val activeCashDrawerSummary = remember(activeCashDrawerSession, allTransactions, cashDrawerMovements) {
        activeCashDrawerSession?.let { session ->
            calculateCashDrawerShiftSummary(session, allTransactions, cashDrawerMovements)
        }
    }
    
    // New Filter & Search Panel States
    var showFilterDialog by remember { mutableStateOf(false) }
    
    // Staging / Temporary States (inside the dialog)
    var tempSelectedCheckboxes by remember { mutableStateOf(emptySet<String>()) }
    var tempCreatedByFilter by remember { mutableStateOf("Semua") } // "Semua", "Admin", "Karyawan"
    var tempSearchQuery by remember { mutableStateOf("") }
    
    // Applied States (actually used for filtering)
    var selectedDatePeriod by remember { mutableStateOf(DatePeriodFilter.HARI_INI) }
    var appliedCheckboxes by remember { mutableStateOf(emptySet<String>()) }
    var appliedCreatedByFilter by remember { mutableStateOf("Semua") } // "Semua", "Admin", "Karyawan"
    var appliedSearchQuery by remember { mutableStateOf("") }

    val repairsList by viewModel.repairs.collectAsState(initial = emptyList())
    val repairMap = remember(repairsList) { repairsList.associateBy { it.id } }
    val customerMap = remember(customers) { customers.associateBy { it.id } }

    val filteredTransactions = remember(allTransactions, selectedDatePeriod, appliedCheckboxes, appliedCreatedByFilter, appliedSearchQuery, repairMap, customerMap) {
        val periodStart = selectedDatePeriod.startTimestampMillis()
        allTransactions.filter { trans ->
            if (trans.timestamp < periodStart) return@filter false
            // Checkbox Category: Status Pembayaran (Lunas vs Belum Lunas)
            val matchesStatus = run {
                val lunasChecked = appliedCheckboxes.contains("Lunas")
                val belumLunasChecked = appliedCheckboxes.contains("Belum Lunas")
                if (lunasChecked || belumLunasChecked) {
                    (lunasChecked && trans.paymentStatus == com.example.data.PaymentStatus.LUNAS) ||
                    (belumLunasChecked && trans.paymentStatus != com.example.data.PaymentStatus.LUNAS)
                } else {
                    true
                }
            }

            // Checkbox Category: Metode Pembayaran (Tunai vs Non Tunai)
            val matchesMethod = run {
                val tunaiChecked = appliedCheckboxes.contains("Tunai")
                val nonTunaiChecked = appliedCheckboxes.contains("Non Tunai")
                if (tunaiChecked || nonTunaiChecked) {
                    (tunaiChecked && trans.paymentMethod == "Tunai") ||
                    (nonTunaiChecked && trans.paymentMethod != "Tunai")
                } else {
                    true
                }
            }

            // Checkbox Category: Diskon (Ada Diskon)
            val matchesDiscount = run {
                if (appliedCheckboxes.contains("Ada Diskon")) {
                    trans.discount > 0.0
                } else {
                    true
                }
            }

            // Checkbox Category: Dibatalkan (Dibatalkan)
            val matchesVoided = run {
                if (appliedCheckboxes.contains("Dibatalkan")) {
                    trans.isVoided
                } else {
                    true
                }
            }

            // Combine all checkbox categories with AND logic
            val matchesCheckboxes = matchesStatus && matchesMethod && matchesDiscount && matchesVoided

            // Dropdown Category: Dibuat Oleh (Admin vs Karyawan)
            val matchesCreatedBy = when (appliedCreatedByFilter) {
                "Admin" -> trans.createdBy == "Admin"
                "Karyawan" -> trans.createdBy == "Karyawan"
                else -> true
            }

            // Search Query Category
            val query = appliedSearchQuery.trim().lowercase()
            val matchesSearch = if (query.isEmpty()) {
                true
            } else {
                val repair = trans.repairRecordId?.let { repairMap[it] }
                val customer = trans.customerId?.let { customerMap[it] }
                
                val customerNameMatch = trans.customerName.lowercase().contains(query) || 
                                       repair?.customerName?.lowercase()?.contains(query) == true
                val deviceModelMatch = repair?.deviceModel?.lowercase()?.contains(query) == true
                val serviceIdMatch = trans.repairRecordId?.toString() == query || 
                                     repair?.id?.toString() == query
                val phoneMatch = repair?.customerPhone?.contains(query) == true || 
                                 customer?.phone?.contains(query) == true
                
                val items = try {
                    parseReceiptItems(trans.itemsJson)
                } catch (e: Exception) {
                    emptyList()
                }
                val itemNamesMatch = items.any { it.name.lowercase().contains(query) }

                customerNameMatch || deviceModelMatch || serviceIdMatch || phoneMatch || itemNamesMatch
            }

            matchesCheckboxes && matchesCreatedBy && matchesSearch
        }.sortedByDescending { it.timestamp }
    }

    val groupedTransactions = remember(filteredTransactions) {
        filteredTransactions.groupBy { trans ->
            SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("id", "ID")).format(Date(trans.timestamp))
        }
    }

    // Calculations
    val repairPartsTotal = if (pendingRepair != null && !isHandoverMode) {
        parseUsedParts(pendingRepair.usedPartsJson).sumOf { it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1) }
    } else {
        0.0
    }
    val externalPartsTotalForDeal = if (isHandoverMode) 0.0 else externalParts.sumOf { it.sellPrice * it.qty }
    val otherFeeTotalForDeal = if (pendingRepair != null) otherFeeInput.toDoubleOrNull() ?: 0.0 else 0.0
    val partsSubtotal = cartItems.sumOf { it.first.sellPrice * it.second }
    val nonServiceTotal = if (pendingRepair != null && !isHandoverMode) {
        repairPartsTotal + externalPartsTotalForDeal + otherFeeTotalForDeal + partsSubtotal
    } else {
        0.0
    }
    val dealTotalValue = if (pendingRepair != null && !isHandoverMode && dealTotalInput.isNotBlank()) {
        dealTotalInput.toDoubleOrNull() ?: 0.0
    } else {
        null
    }
    val isDealBelowNonService = pendingRepair != null && !isHandoverMode && dealTotalValue != null && dealTotalValue < nonServiceTotal
    val dealErrorMessage = if (isDealBelowNonService) {
        "Total di bawah harga part (minimal ${viewModel.formatCurrency(nonServiceTotal)})"
    } else {
        null
    }

    LaunchedEffect(pendingRepair?.id, nonServiceTotal, isHandoverMode) {
        if (pendingRepair != null && !isHandoverMode && dealTotalInput.isNotBlank()) {
            val dealVal = dealTotalInput.toDoubleOrNull() ?: 0.0
            val nextFeeStr = (dealVal - nonServiceTotal).toLong().coerceAtLeast(0L).toString()
            if (serviceFeeInput != nextFeeStr) {
                serviceFeeInput = nextFeeStr
            }
        }
    }

    val repairCost = if (pendingRepair != null) {
        if (isHandoverMode) {
            otherFeeTotalForDeal
        } else {
            val fee = serviceFeeInput.toDoubleOrNull() ?: 0.0
            fee + repairPartsTotal + externalPartsTotalForDeal + otherFeeTotalForDeal
        }
    } else {
        0.0
    }
    val totalSubtotal = repairCost + partsSubtotal
    val discount = discountInput.toDoubleOrNull() ?: 0.0
    val downPayment = if (pendingRepair != null && !isHandoverMode) (pendingRepair.downPayment ?: 0.0) else 0.0
    val handoverDownPayment = if (isHandoverMode) (pendingRepair?.downPayment ?: 0.0) else 0.0
    val grandTotal = (totalSubtotal - discount - downPayment).coerceAtLeast(0.0)
    val amountPaid = amountPaidInput.toDoubleOrNull() ?: grandTotal
    val changeAmount = (amountPaid - grandTotal).coerceAtLeast(0.0)

    Column(modifier = Modifier.fillMaxSize()) {
        if (showNewTransactionForm) {
            var pSearchExpanded by remember { mutableStateOf(false) }

            // REDESIGNED TOP BAR (Extremely compact and clean)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (pendingRepair != null) {
                                onClearPendingRepair()
                            }
                            showNewTransactionForm = false
                        },
                        modifier = Modifier.size(40.dp).testTag("pos_back_button")
                    ) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Kembali")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Kasir POS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    // 1. Customer Selector Button (Simplified with small icon & text)
                    var expandedCust by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        OutlinedButton(
                            onClick = { expandedCust = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("customer_select_chip"),
                            shape = RadiusSmall,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = checkoutCustomerName,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        DropdownMenu(
                            expanded = expandedCust,
                            onDismissRequest = { expandedCust = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Umum / Guest", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    checkoutCustomerId = null
                                    checkoutCustomerName = "Umum"
                                    expandedCust = false
                                }
                            )
                            customers.forEach { cust ->
                                DropdownMenuItem(
                                    text = { Text(cust.name, style = MaterialTheme.typography.bodyMedium) },
                                    onClick = {
                                        checkoutCustomerId = cust.id
                                        checkoutCustomerName = cust.name
                                        expandedCust = false
                                    }
                                )
                            }
                        }
                    }

                    // 2. Shopping Cart Button with Badge (hidden during normal repair payment unless cart already has items)
                    val totalCartItems = cartItems.sumOf { it.second }
                    if (pendingRepair == null || isHandoverMode || totalCartItems > 0) {
                        IconButton(
                            onClick = { showCartDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("cart_icon_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (totalCartItems > 0) {
                                        Badge(containerColor = MaterialTheme.colorScheme.error) {
                                            Text(
                                                text = totalCartItems.toString(),
                                                color = MaterialTheme.colorScheme.onError,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = "Keranjang Belanja",
                                    tint = if (totalCartItems > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (activeCashDrawerSession == null && !dismissPosDrawerBanner) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp)
                        .testTag("pos_open_cash_drawer_banner"),
                    shape = RadiusMedium,
                    color = MaterialTheme.extendedColors.warningContainer,
                    border = BorderStroke(1.dp, MaterialTheme.extendedColors.warning.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Kas laci belum dibuka",
                            tint = MaterialTheme.extendedColors.onWarningContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Kas laci belum dibuka. Buka shift agar transaksi tunai tercatat.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.extendedColors.onWarningContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showOpenCashDrawerDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("btn_pos_banner_open_drawer")
                        ) {
                            Text(
                                text = "Buka Kas",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { dismissPosDrawerBanner = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Tutup pengingat kas laci",
                                tint = MaterialTheme.extendedColors.onWarningContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // MAIN CONTENT (Catalog, Search & Sorting, and Pending Repair)
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (isTablet) 4 else 2),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

        // If paying for a repair, display interactive repair bill card
        if (pendingRepair != null) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                var showRepairBillDetail by remember(pendingRepair.id) { mutableStateOf(true) }
                val parsedParts = remember(pendingRepair, isHandoverMode) {
                    if (isHandoverMode) emptyList() else parseUsedParts(pendingRepair.usedPartsJson)
                }
                val fee = if (isHandoverMode) 0.0 else (serviceFeeInput.toDoubleOrNull() ?: 0.0)
                val existingPartsTotal = parsedParts.sumOf { it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1) }
                val externalPartsTotal = if (isHandoverMode) 0.0 else externalParts.sumOf { it.sellPrice * it.qty }
                val otherFee = otherFeeInput.toDoubleOrNull() ?: 0.0
                val calculatedTotalRepair = fee + existingPartsTotal + externalPartsTotal + otherFee

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RadiusLarge
                ) {
                    if (!showRepairBillDetail) {
                        // Collapsed View (B.2)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "ID Servis: ${pendingRepair.serviceId}  ·  ${pendingRepair.deviceModel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable { showRepairBillDetail = true }
                                ) {
                                    Text(
                                        text = viewModel.formatCurrency(calculatedTotalRepair),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "[Lihat Rincian ▾]",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    checkoutCustomerId = null
                                    checkoutCustomerName = "Umum"
                                    dealTotalInput = ""
                                    serviceFeeInput = "0"
                                    otherFeeInput = "0"
                                    externalParts.clear()
                                    selectedWarrantyDays = 0
                                    onClearPendingRepair()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    text = "Batal",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        // Expanded View
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                ) {
                                    Text(
                                        text = if (isHandoverMode) {
                                            "Penyerahan Unit"
                                        } else if (isEditingBill) {
                                            "Sesuaikan Biaya Servis"
                                        } else {
                                            "Rincian Biaya Servis HP"
                                        },
                                        fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "[Sembunyikan ▴]",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.clickable { showRepairBillDetail = false }
                                    )
                                }
                                Button(
                                    onClick = {
                                        checkoutCustomerId = null
                                        checkoutCustomerName = "Umum"
                                        dealTotalInput = ""
                                        serviceFeeInput = "0"
                                        otherFeeInput = "0"
                                        externalParts.clear()
                                        selectedWarrantyDays = 0
                                        onClearPendingRepair()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) {
                                    Text(
                                        text = if (isHandoverMode) "Batal Penyerahan" else "Batal Bayar Servis",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            
                            Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            
                            // Device & complaint details
                            Column {
                                Text("ID Servis: ${pendingRepair.serviceId}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("HP: ${pendingRepair.deviceModel}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Kerusakan: ${pendingRepair.damageDescription}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            
                            Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            
                            if (isHandoverMode) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val statusLabel = if (pendingRepair.status == com.example.domain.model.RepairStatus.DIBATALKAN) {
                                        "Dibatalkan"
                                    } else {
                                        "Tidak Bisa"
                                    }
                                    Text(
                                        text = "Mode penyerahan unit ($statusLabel). Jasa servis & sparepart servis tidak ditagih.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (handoverDownPayment > 0.0) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            shape = RadiusSmall,
                                            modifier = Modifier.fillMaxWidth().testTag("handover_dp_warning_card")
                                        ) {
                                            Text(
                                                text = "DP ${viewModel.formatCurrency(handoverDownPayment)}, selesaikan manual",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = otherFeeInput,
                                        onValueChange = { otherFeeInput = filterMoneyDigits(it) },
                                        label = { Text("Biaya Lainnya (IDR)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        visualTransformation = ThousandsVisualTransformation.Default,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("handover_other_fee_input"),
                                        shape = RadiusMedium
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Biaya Lainnya",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        Text(
                                            viewModel.formatCurrency(otherFee),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            } else if (!isEditingBill) {
                                // CONCISE / RINGKAS VIEW
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // 1. Service Fee
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Biaya Jasa Servis", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text(viewModel.formatCurrency(fee), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                
                                // 2. Spareparts
                                if (parsedParts.isNotEmpty()) {
                                    Text("Sparepart Terpasang:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    parsedParts.forEach { partObj ->
                                        val isExt = partObj.optBoolean("isExternal", false) || partObj.optInt("partId", 0) <= 0
                                        val pQty = partObj.optInt("qty", 1)
                                        val pSell = partObj.optDouble("sellPrice", 0.0)
                                        val pCost = partObj.optDouble("costPrice", 0.0)
                                        Column(modifier = Modifier.fillMaxWidth().padding(start = 8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("• ${partObj.optString("name")} x$pQty", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                                Text(viewModel.formatCurrency(pSell * pQty), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                                            }
                                            if (isExt) {
                                                Text(
                                                    text = "  Beli: ${viewModel.formatCurrency(pCost)} | Jual: ${viewModel.formatCurrency(pSell)}",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                
                                // 3. External Parts
                                if (externalParts.isNotEmpty()) {
                                    Text("Sparepart Dari Toko Lain:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    externalParts.forEach { extPart ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("• ${extPart.name} x${extPart.qty} (Part Luar)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                            Text(viewModel.formatCurrency(extPart.sellPrice * extPart.qty), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }

                                // 4. Other Fees
                                if (otherFee > 0) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Biaya Lainnya / Penyesuaian", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text(viewModel.formatCurrency(otherFee), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }

                                Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 4.dp))

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Total Biaya Servis", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text(viewModel.formatCurrency(calculatedTotalRepair), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                }

                                if (downPayment > 0) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Uang Muka (DP) terbayar", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text("- ${viewModel.formatCurrency(downPayment)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Sisa Pembayaran", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text(viewModel.formatCurrency(grandTotal), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }

                                if (dealErrorMessage != null) {
                                    Text(
                                        text = dealErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.testTag("deal_total_summary_error")
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedButton(
                                    onClick = { isEditingBill = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RadiusMedium,
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Edit / Penyesuaian Harga", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else {
                            // EDITABLE FULL FORM VIEW
                            // 1. Service Fee (Biaya Jasa Servis) adjustment
                            Text("1. Biaya Jasa Servis (Bisa Diedit)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(
                                value = dealTotalInput,
                                onValueChange = { raw ->
                                    val digits = filterMoneyDigits(raw)
                                    dealTotalInput = digits
                                    if (digits.isNotBlank()) {
                                        val dealVal = digits.toDoubleOrNull() ?: 0.0
                                        serviceFeeInput = (dealVal - nonServiceTotal).toLong().coerceAtLeast(0L).toString()
                                    }
                                },
                                label = { Text("Harga Total (Deal)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                visualTransformation = ThousandsVisualTransformation.Default,
                                singleLine = true,
                                isError = isDealBelowNonService,
                                supportingText = if (dealErrorMessage != null) {
                                    {
                                        Text(
                                            text = dealErrorMessage,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.testTag("deal_total_error_text")
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxWidth().testTag("input_deal_total"),
                                shape = RadiusMedium
                            )
                            OutlinedTextField(
                                value = serviceFeeInput,
                                onValueChange = { raw ->
                                    serviceFeeInput = filterMoneyDigits(raw)
                                    if (dealTotalInput.isNotEmpty()) dealTotalInput = ""
                                },
                                label = { Text("Jasa Servis (IDR)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                visualTransformation = ThousandsVisualTransformation.Default,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("input_service_fee"),
                                shape = RadiusMedium
                            )
                            
                            // 2. Spareparts used in the repair
                            Text("2. Sparepart Terpasang", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val parsedParts = remember(pendingRepair) { parseUsedParts(pendingRepair.usedPartsJson) }
                            if (parsedParts.isEmpty()) {
                                Text("• Tidak ada sparepart inventaris terpasang", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                            } else {
                                parsedParts.forEach { partObj ->
                                    val isExt = partObj.optBoolean("isExternal", false) || partObj.optInt("partId", 0) <= 0
                                    val pQty = partObj.optInt("qty", 1)
                                    val pSell = partObj.optDouble("sellPrice", 0.0)
                                    val pCost = partObj.optDouble("costPrice", 0.0)
                                    Column(modifier = Modifier.fillMaxWidth().padding(start = 8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("• ${partObj.optString("name")} x$pQty", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                            Text(viewModel.formatCurrency(pSell * pQty), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                        }
                                        if (isExt) {
                                            Text(
                                                text = "  Beli: ${viewModel.formatCurrency(pCost)} | Jual: ${viewModel.formatCurrency(pSell)}",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            
                            // 3. External Spareparts (Sparepart Toko Lain)
                            Text("3. Sparepart Dari Toko Lain (Part Luar)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            
                            if (externalParts.isEmpty()) {
                                Text("• Belum ada part dari toko lain", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                            } else {
                                externalParts.forEachIndexed { index, extPart ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text("• ${extPart.name} x${extPart.qty}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Beli: ${viewModel.formatCurrency(extPart.costPrice)} | Jual: ${viewModel.formatCurrency(extPart.sellPrice)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(
                                            onClick = { externalParts.removeAt(index) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            
                            // Input fields to add an external part
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusMedium
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Tambah Sparepart Dari Toko Lain", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    
                                    var newPartName by remember { mutableStateOf("") }
                                    var newPartCost by remember { mutableStateOf("") }
                                    var newPartSell by remember { mutableStateOf("") }
                                    var newPartQty by remember { mutableStateOf("1") }
                                    
                                    OutlinedTextField(
                                        value = newPartName,
                                        onValueChange = { newPartName = it },
                                        label = { Text("Nama Sparepart", style = MaterialTheme.typography.labelSmall) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RadiusSmall
                                    )
                                    
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = newPartCost,
                                            onValueChange = { newPartCost = it },
                                            label = { Text("Harga Beli", style = MaterialTheme.typography.labelSmall) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            shape = RadiusSmall
                                        )
                                        OutlinedTextField(
                                            value = newPartSell,
                                            onValueChange = { newPartSell = it },
                                            label = { Text("Harga Jual", style = MaterialTheme.typography.labelSmall) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            shape = RadiusSmall
                                        )
                                    }
                                    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = newPartQty,
                                            onValueChange = { newPartQty = it },
                                            label = { Text("Qty", style = MaterialTheme.typography.labelSmall) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.width(80.dp),
                                            shape = RadiusSmall
                                        )
                                        
                                        Button(
                                            onClick = {
                                                val cost = newPartCost.toDoubleOrNull() ?: 0.0
                                                val sell = newPartSell.toDoubleOrNull() ?: 0.0
                                                val qty = newPartQty.toIntOrNull() ?: 1
                                                if (newPartName.isNotEmpty() && sell > 0) {
                                                    externalParts.add(ExternalPart(newPartName, cost, sell, qty))
                                                    newPartName = ""
                                                    newPartCost = ""
                                                    newPartSell = ""
                                                    newPartQty = "1"
                                                } else {
                                                    Toast.makeText(context, "Lengkapi nama dan harga jual part!", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RadiusSmall
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Tambah", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            
                            Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            
                            // 4. Other Fees / Biaya Lain-lain adjustment
                            Text("4. Biaya Lainnya / Penyesuaian Harga", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(
                                value = otherFeeInput,
                                onValueChange = { otherFeeInput = filterMoneyDigits(it) },
                                label = { Text("Biaya Lainnya / Biaya Jasa Tambahan (IDR)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                visualTransformation = ThousandsVisualTransformation.Default,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusMedium
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = { isEditingBill = false },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusMedium
                            ) {
                                Icon(Icons.Default.Check, contentDescription = "Simpan", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Selesai & Tampilkan Ringkasan", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

        if (pendingRepair == null || isHandoverMode) {
        // Expandable Search & Sort Bar Row (Mimicking Inventory page style)
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!pSearchExpanded) {
                    Text(
                        text = "Katalog Sparepart",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = { pSearchExpanded = true },
                        modifier = Modifier.testTag("pos_part_search_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Cari Sparepart",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = pSearchQuery,
                        onValueChange = { pSearchQuery = it },
                        placeholder = { Text("Cari sparepart atau SKU...", style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (pSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { pSearchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Bersihkan",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    pSearchExpanded = false
                                    pSearchQuery = ""
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Tutup",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RadiusMedium,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("pos_part_search_input")
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // Sorting Dropdown
                Box {
                    IconButton(
                        onClick = { pSortExpanded = true },
                        modifier = Modifier.testTag("pos_part_sort_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Urutkan",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (pSortAscending) "▲" else "▼",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 1.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = pSortExpanded,
                        onDismissRequest = { pSortExpanded = false }
                    ) {
                        listOf(
                            POSSortKey.NAMA to "Nama",
                            POSSortKey.HARGA to "Harga",
                            POSSortKey.STOK to "Stok"
                        ).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    pSortKey = key
                                    pSortExpanded = false
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { pSortAscending = !pSortAscending },
                    modifier = Modifier.testTag("pos_part_order_button")
                ) {
                    Icon(
                        imageVector = if (pSortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                        contentDescription = if (pSortAscending) "Menaik" else "Menurun",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Grid Catalog list items
        if (filteredPOSParts.isEmpty()) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            RadiusMedium
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Default.Inventory,
                        message = "Tidak ada sparepart cocok."
                    )
                }
            }
        } else {
            items(
                items = filteredPOSParts,
                span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
            ) { part ->
                val isOutOfStock = part.stock <= 0
                val cartQty = cartItems.firstOrNull { it.first.id == part.id }?.second ?: 0
                val remainingStock = part.stock - cartQty

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable(enabled = !isOutOfStock && remainingStock > 0) {
                            val existing = cartItems.indexOfFirst { it.first.id == part.id }
                            if (existing != -1) {
                                val curQty = cartItems[existing].second
                                if (curQty < part.stock) {
                                    cartItems[existing] = part to (curQty + 1)
                                }
                            } else {
                                cartItems.add(part to 1)
                            }
                        }
                        .testTag("pos_part_card_${part.sku}"),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isOutOfStock) {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        } else if (cartQty > 0) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (cartQty > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    ),
                    shape = RadiusMedium,
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = part.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isOutOfStock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (isOutOfStock) {
                                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f)
                                            } else if (remainingStock <= 2) {
                                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f)
                                            } else {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                            },
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (isOutOfStock) "Habis" else "Stok: $remainingStock",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isOutOfStock) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else if (remainingStock <= 2) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = viewModel.formatCurrency(part.sellPrice),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                color = if (isOutOfStock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                            
                            if (cartQty > 0) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Terpilih: $cartQty",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // Cart list is hidden from the main grid view and displayed elegantly via the top cart icon dialog
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    // Full Screen Shopping Cart Dialog with Price, Total, Clear Cart, Delete Item, and Sticky Checkout Button
    if (showCartDialog) {
        Dialog(
            onDismissRequest = { showCartDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Scaffold(
                    topBar = {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            tonalElevation = 3.dp,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    IconButton(
                                        onClick = { showCartDialog = false },
                                        modifier = Modifier.testTag("cart_close_btn")
                                    ) {
                                        Icon(Icons.Default.ArrowBack, contentDescription = "Tutup")
                                    }
                                    Column {
                                        Text("Keranjang Belanja", fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val totalCount = cartItems.sumOf { it.second }
                                        Text("$totalCount jenis item ($totalCount pcs)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                if (cartItems.isNotEmpty()) {
                                    TextButton(
                                        onClick = { cartItems.clear() },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.testTag("cart_clear_all_btn")
                                    ) {
                                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Kosongkan", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    },
                    bottomBar = {
                        // Sticky checkout button at the bottom
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            tonalElevation = 8.dp,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val currentSubtotal = cartItems.sumOf { it.first.sellPrice * it.second }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Total Belanja:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text(
                                        text = viewModel.formatCurrency(currentSubtotal),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                Button(
                                    onClick = { showCartDialog = false },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("cart_sticky_checkout_btn"),
                                    shape = RadiusMedium,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(Icons.Default.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Lanjut Check Out (${viewModel.formatCurrency(currentSubtotal)})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    if (cartItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Keranjang belanja kosong",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                OutlinedButton(
                                    onClick = { showCartDialog = false },
                                    modifier = Modifier.testTag("cart_empty_back_btn")
                                ) {
                                    Text("Kembali Pilih Barang", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(cartItems.size) { idx ->
                                val (part, qty) = cartItems[idx]
                                val itemTotal = part.sellPrice * qty
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cart_item_card_$idx"),
                                    shape = RadiusMedium
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = part.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "SKU: ${part.sku} • Stok: ${part.stock}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            // Hapus item button
                                            IconButton(
                                                onClick = { cartItems.removeAt(idx) },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("delete_cart_item_$idx")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Hapus Item",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    text = "Harga: ${viewModel.formatCurrency(part.sellPrice)}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                                Text(
                                                    text = "Total: ${viewModel.formatCurrency(itemTotal)}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        if (qty > 1) {
                                                            cartItems[idx] = part to (qty - 1)
                                                        } else {
                                                            cartItems.removeAt(idx)
                                                        }
                                                    },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Remove,
                                                        contentDescription = "Kurang",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }

                                                Text(
                                                    text = qty.toString(),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp)
                                                )

                                                IconButton(
                                                    onClick = {
                                                        if (qty < part.stock) {
                                                            cartItems[idx] = part to (qty + 1)
                                                        } else {
                                                            Toast.makeText(context, "Stok maksimum tercapai (${part.stock})", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Add,
                                                        contentDescription = "Tambah",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RadiusLarge,
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val hasRepairDp = pendingRepair != null && !isHandoverMode && downPayment > 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = if (hasRepairDp) "SISA BAYAR:" else "GRAND TOTAL:",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (hasRepairDp) {
                                Text(
                                    text = "DP ${viewModel.formatCurrency(downPayment)} sudah dipotong",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (isHandoverMode && handoverDownPayment > 0.0) {
                                Text(
                                    text = "DP ${viewModel.formatCurrency(handoverDownPayment)}, selesaikan manual",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("handover_dp_warning")
                                )
                            }
                            Text(
                                text = "[Detail Pembayaran ▾]",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clickable { showDetailPembayaranSheet = true }
                                    .padding(vertical = 4.dp)
                                    .testTag("detail_pembayaran_toggle")
                            )
                            if (amountPaid > grandTotal) {
                                Text(
                                    text = "Kembali: ${viewModel.formatCurrency(changeAmount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = if (hasRepairDp && grandTotal == 0.0) "LUNAS (DP)" else viewModel.formatCurrency(grandTotal),
                            style = if (hasRepairDp && grandTotal == 0.0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (hasRepairDp && grandTotal == 0.0) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (dealErrorMessage != null) {
                        Text(
                            text = dealErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth().testTag("checkout_deal_error")
                        )
                    }

                    val checkoutButtonLabel = when {
                        isHandoverMode && grandTotal <= 0.0 -> "Serahkan Unit"
                        isHandoverMode && grandTotal > 0.0 -> "Bayar & Serahkan"
                        else -> "BAYAR"
                    }

                    Button(
                        onClick = {
                            if (isHandoverMode && grandTotal <= 0.0) {
                                showHandoverConfirmDialog = true
                                return@Button
                            }
                            if (isDealBelowNonService) return@Button
                            if (grandTotal <= 0 && cartItems.isEmpty() && pendingRepair == null) return@Button
                            if (selectedPaymentStatus != com.example.data.PaymentStatus.BON_PIUTANG && amountPaid < grandTotal) {
                                Toast.makeText(context, "Kurang bayar Rp ${(grandTotal - amountPaid).toInt()}", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            transactionDate = Calendar.getInstance()
                            showCheckoutConfirmDialog = true
                        },
                        enabled = if (isHandoverMode) !isProcessingCheckout else !isDealBelowNonService,
                        modifier = Modifier.fillMaxWidth().testTag("checkout_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RadiusMedium
                    ) {
                        Text(checkoutButtonLabel, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
        // History View (Default for all roles)
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // 0. Cash Drawer (Buka / Tutup Kas Laci) Card
            item(key = "cash_drawer_status_card") {
                Spacer(modifier = Modifier.height(4.dp))
                CashDrawerStatusCard(
                    activeSession = activeCashDrawerSession,
                    activeSummary = activeCashDrawerSummary,
                    totalSessionsCount = cashDrawerSessions.size,
                    formatCurrency = viewModel::formatCurrency,
                    onOpenDrawerClick = { showOpenCashDrawerDialog = true },
                    onCloseDrawerClick = { showCloseCashDrawerDialog = true },
                    onAddMovementClick = {
                        cashMovementInitialType = "OUT"
                        showCashMovementDialog = true
                    },
                    onManageHistoryClick = { showCashDrawerManagerDialog = true }
                )
            }

            // 1. Filters selector card
            item {
                val activeFilterCount = appliedCheckboxes.size + 
                        (if (appliedCreatedByFilter != "Semua") 1 else 0) + 
                        (if (appliedSearchQuery.isNotEmpty()) 1 else 0)
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Riwayat Transaksi",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.padding(end = 4.dp)) {
                            IconButton(
                                onClick = {
                                    // Sync temp state with applied state before opening
                                    tempSelectedCheckboxes = appliedCheckboxes
                                    tempCreatedByFilter = appliedCreatedByFilter
                                    tempSearchQuery = appliedSearchQuery
                                    showFilterDialog = true
                                },
                                modifier = Modifier.testTag("filter_funnel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FilterList,
                                    contentDescription = "Filter",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (activeFilterCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 4.dp)
                                        .size(16.dp)
                                        .background(MaterialTheme.colorScheme.error, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = activeFilterCount.toString(),
                                        color = MaterialTheme.colorScheme.onError,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                DatePeriodFilterBar(
                    selectedPeriod = selectedDatePeriod,
                    onSelectPeriod = { selectedDatePeriod = it },
                    testTagPrefix = "cashier_period",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                )

                // Filter dialog rendering
                if (showFilterDialog) {
                    AlertDialog(
                        onDismissRequest = { showFilterDialog = false },
                        title = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Filter & Cari Riwayat", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                IconButton(onClick = { showFilterDialog = false }) {
                                    Icon(Icons.Default.Close, contentDescription = "Tutup")
                                }
                            }
                        },
                        text = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text("Kategori Filter", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                
                                val checkboxOptions = listOf("Lunas", "Belum Lunas", "Tunai", "Non Tunai", "Ada Diskon", "Dibatalkan")
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    checkboxOptions.forEach { option ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    tempSelectedCheckboxes = if (tempSelectedCheckboxes.contains(option)) {
                                                        tempSelectedCheckboxes - option
                                                    } else {
                                                        tempSelectedCheckboxes + option
                                                    }
                                                }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Checkbox(
                                                checked = tempSelectedCheckboxes.contains(option),
                                                onCheckedChange = { checked ->
                                                    tempSelectedCheckboxes = if (checked) {
                                                        tempSelectedCheckboxes + option
                                                    } else {
                                                        tempSelectedCheckboxes - option
                                                    }
                                                },
                                                modifier = Modifier.testTag("filter_cb_${option.replace(" ", "_").lowercase()}")
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(text = option, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }

                                Divider()

                                Text("Dibuat Oleh", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                var dropdownExpanded by remember { mutableStateOf(false) }
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { dropdownExpanded = true },
                                        modifier = Modifier.fillMaxWidth().testTag("filter_created_by_dropdown"),
                                        shape = RadiusSmall
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(tempCreatedByFilter, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = dropdownExpanded,
                                        onDismissRequest = { dropdownExpanded = false }
                                    ) {
                                        listOf("Semua", "Admin", "Karyawan").forEach { option ->
                                            DropdownMenuItem(
                                                text = { Text(option) },
                                                onClick = {
                                                    tempCreatedByFilter = option
                                                    dropdownExpanded = false
                                                },
                                                modifier = Modifier.testTag("filter_created_by_item_${option.lowercase()}")
                                            )
                                        }
                                    }
                                }

                                Divider()

                                Text("Kata Kunci Pencarian", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                OutlinedTextField(
                                    value = tempSearchQuery,
                                    onValueChange = { tempSearchQuery = it },
                                    placeholder = { Text("Cari nama, unit, ID servis, no HP...", style = MaterialTheme.typography.bodyMedium) },
                                    singleLine = true,
                                    shape = RadiusSmall,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            appliedCheckboxes = tempSelectedCheckboxes
                                            appliedCreatedByFilter = tempCreatedByFilter
                                            appliedSearchQuery = tempSearchQuery
                                            showFilterDialog = false
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth().testTag("filter_search_field")
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    appliedCheckboxes = tempSelectedCheckboxes
                                    appliedCreatedByFilter = tempCreatedByFilter
                                    appliedSearchQuery = tempSearchQuery
                                    showFilterDialog = false
                                },
                                shape = RadiusSmall,
                                modifier = Modifier.testTag("filter_apply_button")
                            ) {
                                Text("Terapkan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        dismissButton = {
                            OutlinedButton(
                                onClick = {
                                    tempSelectedCheckboxes = emptySet()
                                    tempCreatedByFilter = "Semua"
                                    tempSearchQuery = ""
                                    selectedDatePeriod = DatePeriodFilter.HARI_INI
                                    appliedCheckboxes = emptySet()
                                    appliedCreatedByFilter = "Semua"
                                    appliedSearchQuery = ""
                                    showFilterDialog = false
                                },
                                shape = RadiusSmall,
                                modifier = Modifier.testTag("filter_reset_button")
                            ) {
                                Text("Reset", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    )
                }
            }
            
            // 2. Stats summary card
            val activeFilteredTransactions = filteredTransactions.filter { !it.isVoided }
            val totalFilteredSales = activeFilteredTransactions.sumOf { it.grandTotal }
            val countFilteredSales = activeFilteredTransactions.size
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Ringkasan Filter",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = run {
                                    val parts = mutableListOf(selectedDatePeriod.label)
                                    if (appliedCheckboxes.isNotEmpty()) {
                                        parts.add(appliedCheckboxes.joinToString(", "))
                                    }
                                    if (appliedCreatedByFilter != "Semua") {
                                        parts.add("Oleh $appliedCreatedByFilter")
                                    }
                                    if (appliedSearchQuery.isNotEmpty()) {
                                        parts.add("\"$appliedSearchQuery\"")
                                    }
                                    parts.joinToString(" · ")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "$countFilteredSales Transaksi",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (isUserAdmin) {
                                Text(
                                    text = viewModel.formatCurrency(totalFilteredSales),
                                    fontWeight = FontWeight.Black,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
            
            // 3. Transactions List
            if (filteredTransactions.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.ReceiptLong,
                        message = "Tidak ada riwayat transaksi pada periode ini.",
                        modifier = Modifier.fillMaxWidth().padding(32.dp)
                    )
                }
            } else {
                groupedTransactions.forEach { (dateStr, transList) ->
                    // Date Separator Header
                    item(key = "header_$dateStr") {
                        val activeTrans = transList.filter { !it.isVoided }
                        val transactionCount = activeTrans.size
                        val totalSalesAmount = activeTrans.sumOf { it.grandTotal }
                        val formattedTotal = viewModel.formatCurrency(totalSalesAmount)
                        
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isUserAdmin) {
                                    "$dateStr  ·  $transactionCount transaksi  ·  $formattedTotal"
                                } else {
                                    "$dateStr  ·  $transactionCount transaksi"
                                },
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                thickness = 1.dp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Simple Card Items
                    items(transList, key = { it.id }) { trans ->
                        val isVoided = trans.isVoided
                        val items = remember(trans.itemsJson) { parseReceiptItems(trans.itemsJson) }
                        
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedTransactionDetail = trans }
                                .testTag("transaction_item_${trans.id}"),
                            shape = RadiusMedium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Icon indicating service vs product
                                val hasService = items.any { it.itemType.equals("Service", ignoreCase = true) || it.name.lowercase().contains("service") || it.name.lowercase().contains("jasa") }
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(
                                            color = if (isVoided) MaterialTheme.colorScheme.surfaceContainerHighest
                                                    else if (hasService) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                    else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isVoided) Icons.Default.Block
                                                      else if (hasService) Icons.Default.Build
                                                      else Icons.Default.ShoppingBag,
                                        contentDescription = null,
                                        tint = if (isVoided) MaterialTheme.colorScheme.onSurfaceVariant
                                               else if (hasService) MaterialTheme.colorScheme.onPrimaryContainer
                                               else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = trans.invoiceNumber,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium.copy(textDecoration = if (isVoided) androidx.compose.ui.text.style.TextDecoration.LineThrough else null),
                                            color = if (isVoided) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        if (isUserAdmin) {
                                            Text(
                                                text = viewModel.formatCurrency(trans.grandTotal),
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyMedium.copy(textDecoration = if (isVoided) androidx.compose.ui.text.style.TextDecoration.LineThrough else null),
                                                color = if (isVoided) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = buildAnnotatedString {
                                                append("Pelanggan: ")
                                                withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)) {
                                                    append(trans.customerName)
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )

                                        if (isVoided) {
                                            Box(
                                                modifier = Modifier
                                                    .background(
                                                        color = MaterialTheme.colorScheme.errorContainer,
                                                        shape = RoundedCornerShape(4.dp)
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Dibatalkan",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = trans.paymentMethod,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))

                                    // HP model serviced / goods sold
                                    val itemsSummary = items.joinToString { it.name }
                                    Text(
                                        text = itemsSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(24.dp)
                ) {
                    FloatingActionButton(
                        onClick = { showFabMenu = true },
                        modifier = Modifier.testTag("new_transaction_fab"),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Pilihan Transaksi / Servis")
                    }

                    DropdownMenu(
                        expanded = showFabMenu,
                        onDismissRequest = { showFabMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Transaksi Kasir", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) },
                            leadingIcon = { Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = {
                                showFabMenu = false
                                showNewTransactionForm = true
                            },
                            modifier = Modifier.testTag("fab_option_cashier")
                        )
                        DropdownMenuItem(
                            text = { Text("Terima Servis", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) },
                            leadingIcon = { Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                            onClick = {
                                showFabMenu = false
                                viewModel.showAddRepairFormTrigger.value = true
                                onNavigateToTab(ShopTab.SERVIS)
                            },
                            modifier = Modifier.testTag("fab_option_service")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (activeCashDrawerSession == null) "Buka Kas Laci" else "Kas Laci (Aktif)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (activeCashDrawerSession == null) Icons.Default.LockOpen else Icons.Default.PointOfSale,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                            },
                            onClick = {
                                showFabMenu = false
                                if (activeCashDrawerSession == null) {
                                    showOpenCashDrawerDialog = true
                                } else {
                                    showCashDrawerManagerDialog = true
                                }
                            },
                            modifier = Modifier.testTag("fab_option_cash_drawer")
                        )
                    }
                }
            }
        }
    }

    // B.4 Dialog for "Detail Pembayaran"
    if (showDetailPembayaranSheet) {
        Dialog(
            onDismissRequest = { showDetailPembayaranSheet = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .padding(16.dp),
                shape = RadiusLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Detail Pembayaran",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showDetailPembayaranSheet = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup")
                        }
                    }
                    
                    Divider()
                    
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal Pembayaran:", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(viewModel.formatCurrency(totalSubtotal), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }

                    if (isHandoverMode && handoverDownPayment > 0.0) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RadiusSmall,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "DP ${viewModel.formatCurrency(handoverDownPayment)}, selesaikan manual",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (pendingRepair != null && (pendingRepair.downPayment ?: 0.0) > 0.0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Uang Muka / DP Terbayar:", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            Text("- " + viewModel.formatCurrency(pendingRepair.downPayment ?: 0.0), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                        }
                    }

                    OutlinedTextField(
                        value = discountInput,
                        onValueChange = { discountInput = filterMoneyDigits(it) },
                        label = { Text("Potongan Harga / Diskon (Rp)") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        visualTransformation = ThousandsVisualTransformation.Default,
                        singleLine = true,
                        shape = RadiusMedium
                    )

                    Divider()

                    Text("Metode Pembayaran", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Tunai", "Transfer", "E-Wallet", "Kartu").forEach { method ->
                            FilterChip(
                                selected = selectedPaymentMethod == method,
                                onClick = { selectedPaymentMethod = method },
                                label = { Text(method, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }

                    Text("Status Pembayaran", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(com.example.data.PaymentStatus.LUNAS, com.example.data.PaymentStatus.BON_PIUTANG).forEach { status ->
                            val label = if (status == com.example.data.PaymentStatus.LUNAS) "Lunas" else "Piutang / Bon"
                            FilterChip(
                                selected = selectedPaymentStatus == status,
                                onClick = { selectedPaymentStatus = status },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountPaidInput,
                        onValueChange = { amountPaidInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Jumlah Bayar Tunai (Rp) - Kosongkan jika pas") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RadiusMedium
                    )

                    if (amountPaid > grandTotal) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Uang Kembali:", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            Text(viewModel.formatCurrency(changeAmount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                        }
                    }

                    if (pendingRepair != null && !isHandoverMode) {
                        Divider()
                        Text(
                            text = "Set Garansi Manual (Hari):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(0, 3, 7, 14, 30).forEach { days ->
                                val selected = selectedWarrantyDays == days
                                Button(
                                    onClick = { selectedWarrantyDays = days },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RadiusSmall,
                                    modifier = Modifier.weight(1f).testTag("cashier_warranty_button_$days"),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(if (days == 0) "Tanpa" else "$days Hari", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Button(
                        onClick = { showDetailPembayaranSheet = false },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    ) {
                        Text("Terapkan & Tutup", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    // Confirmation Dialog for Cashier Payment
    if (showCheckoutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCheckoutConfirmDialog = false },
            title = {
                Text(
                    text = if (isHandoverMode) "Konfirmasi Bayar & Serahkan" else "Konfirmasi Pembayaran",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isHandoverMode) {
                            "Apakah Anda yakin ingin memproses pembayaran dan menyerahkan unit ini? Garansi: 0 hari."
                        } else {
                            "Apakah Anda yakin ingin memproses transaksi ini?"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isHandoverMode && handoverDownPayment > 0.0) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RadiusSmall,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "DP ${viewModel.formatCurrency(handoverDownPayment)}, selesaikan manual",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RadiusMedium
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "TOTAL BELANJA",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = viewModel.formatCurrency(grandTotal),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Metode Pembayaran:", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(selectedPaymentMethod, maxLines = 1, softWrap = false)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Jumlah Bayar:", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(viewModel.formatCurrency(amountPaid), maxLines = 1, softWrap = false)
                    }
                    if (amountPaid > grandTotal) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kembalian:", color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            Text(viewModel.formatCurrency(changeAmount), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }

                    val isEditDateEnabled by viewModel.isEditTransactionDateEnabled.collectAsState()
                    if (isEditDateEnabled) {
                        Spacer(modifier = Modifier.height(4.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Tanggal & Waktu Transaksi:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        
                        val context = LocalContext.current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val currentYear = transactionDate.get(Calendar.YEAR)
                                    val currentMonth = transactionDate.get(Calendar.MONTH)
                                    val currentDay = transactionDate.get(Calendar.DAY_OF_MONTH)
                                    
                                    DatePickerDialog(
                                        context,
                                        { _, year, month, dayOfMonth ->
                                            transactionDate.set(Calendar.YEAR, year)
                                            transactionDate.set(Calendar.MONTH, month)
                                            transactionDate.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                            
                                            val currentHour = transactionDate.get(Calendar.HOUR_OF_DAY)
                                            val currentMinute = transactionDate.get(Calendar.MINUTE)
                                            
                                            android.app.TimePickerDialog(
                                                context,
                                                { _, hourOfDay, minute ->
                                                    transactionDate.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                                    transactionDate.set(Calendar.MINUTE, minute)
                                                    // Force recomposition
                                                    transactionDate = Calendar.getInstance().apply { timeInMillis = transactionDate.timeInMillis }
                                                },
                                                currentHour,
                                                currentMinute,
                                                true
                                            ).show()
                                        },
                                        currentYear,
                                        currentMonth,
                                        currentDay
                                    ).show()
                                }
                                .background(MaterialTheme.colorScheme.surfaceVariant, RadiusSmall)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = SimpleDateFormat("dd MMMM yyyy, HH:mm", Locale("id", "ID")).format(transactionDate.time),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Icon(
                                imageVector = Icons.Default.CalendarToday,
                                contentDescription = "Ubah Tanggal",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isProcessingCheckout,
                    onClick = {
                        if (isProcessingCheckout) return@Button
                        isProcessingCheckout = true
                        showCheckoutConfirmDialog = false

                        // Serialize items in transaction
                        val itemsArray = JSONArray()
                        if (pendingRepair != null && isHandoverMode) {
                            val otherFee = otherFeeInput.toDoubleOrNull() ?: 0.0
                            if (otherFee > 0) {
                                val otherObj = JSONObject()
                                otherObj.put("name", "Biaya Lainnya")
                                otherObj.put("qty", 1)
                                otherObj.put("price", otherFee)
                                otherObj.put("costPrice", 0.0)
                                otherObj.put("itemType", "other")
                                itemsArray.put(otherObj)
                            }
                        } else if (pendingRepair != null) {
                            // 1. Service Fee (Biaya Jasa Servis)
                            val finalServiceFee = serviceFeeInput.toDoubleOrNull() ?: 0.0
                            val feeObj = JSONObject()
                            feeObj.put("name", "Jasa Servis (${pendingRepair.deviceModel})")
                            feeObj.put("qty", 1)
                            feeObj.put("price", finalServiceFee)
                            feeObj.put("costPrice", 0.0)
                            feeObj.put("itemType", "service")
                            itemsArray.put(feeObj)
                            
                            // 2. Existing Spareparts (from inventory or pre-added external parts in service)
                            // Marked as itemType = "sparepart" so CheckoutUseCase does not double-count them in otherItemsTotal.
                            val parsedParts = parseUsedParts(pendingRepair.usedPartsJson)
                            parsedParts.forEach { partObj ->
                                val rawPartName = partObj.optString("name")
                                val cleanPartName = rawPartName
                                    .removePrefix("Sparepart Toko Lain:")
                                    .removeSuffix(" (Toko Lain)")
                                    .trim()
                                val pObj = JSONObject()
                                pObj.put("name", "Sparepart: $cleanPartName")
                                pObj.put("qty", partObj.optInt("qty", 1))
                                pObj.put("price", partObj.optDouble("sellPrice", 0.0))
                                val pCost = partObj.optDouble("costPrice", 0.0)
                                pObj.put("costPrice", pCost)
                                pObj.put("itemType", "sparepart")
                                itemsArray.put(pObj)
                            }
                            
                            // 3. External Spareparts newly added in Kasir
                            externalParts.forEach { extPart ->
                                val cleanExtName = extPart.name.removeSuffix(" (Toko Lain)").trim()
                                val pObj = JSONObject()
                                pObj.put("name", "Sparepart: $cleanExtName")
                                pObj.put("qty", extPart.qty)
                                pObj.put("price", extPart.sellPrice)
                                pObj.put("costPrice", extPart.costPrice)
                                pObj.put("itemType", "external_sparepart")
                                itemsArray.put(pObj)
                            }
                            
                            // 4. Other Fees
                            val otherFee = otherFeeInput.toDoubleOrNull() ?: 0.0
                            if (otherFee > 0) {
                                val otherObj = JSONObject()
                                otherObj.put("name", "Biaya Lainnya")
                                otherObj.put("qty", 1)
                                otherObj.put("price", otherFee)
                                otherObj.put("costPrice", 0.0)
                                otherObj.put("itemType", "other")
                                itemsArray.put(otherObj)
                            }
                        }
                        cartItems.forEach { (part, qty) ->
                            val obj = JSONObject()
                            obj.put("name", part.name)
                            obj.put("qty", qty)
                            obj.put("price", part.sellPrice)
                            obj.put("costPrice", part.costPrice)
                            obj.put("itemType", "retail")
                            itemsArray.put(obj)
                        }

                        val isEditDateEnabled = viewModel.isEditTransactionDateEnabled.value
                        val customTimestamp = if (isEditDateEnabled) transactionDate.timeInMillis else null

                        val finalUsedPartsArray = JSONArray()
                        if (pendingRepair != null && !isHandoverMode) {
                            val parsedParts = parseUsedParts(pendingRepair.usedPartsJson)
                            parsedParts.forEach { finalUsedPartsArray.put(it) }
                            externalParts.forEach { extPart ->
                                val obj = JSONObject()
                                obj.put("partId", 0)
                                obj.put("name", "${extPart.name} (Toko Lain)")
                                obj.put("qty", extPart.qty)
                                obj.put("sellPrice", extPart.sellPrice)
                                obj.put("costPrice", extPart.costPrice)
                                obj.put("isExternal", true)
                                finalUsedPartsArray.put(obj)
                            }
                        }

                        val finalServiceFee = if (isHandoverMode) 0.0 else (serviceFeeInput.toDoubleOrNull() ?: 0.0)
                        val parsedParts = if (pendingRepair != null && !isHandoverMode) parseUsedParts(pendingRepair.usedPartsJson) else emptyList()
                        val existingPartsTotal = parsedParts.sumOf { it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1) }
                        val externalPartsTotal = if (isHandoverMode) 0.0 else externalParts.sumOf { extPart -> extPart.sellPrice * extPart.qty }
                        val otherFee = otherFeeInput.toDoubleOrNull() ?: 0.0
                        val totalPartsAndOther = existingPartsTotal + externalPartsTotal + otherFee
                        val finalRepairTotal = finalServiceFee + totalPartsAndOther

                        val cartItemsToPass = cartItems.map { it.first.id to it.second }

                        val explicitFinalPriceForCheckout = if (pendingRepair != null && !isHandoverMode && dealTotalInput.isNotBlank()) {
                            dealTotalInput.toDoubleOrNull()?.takeIf { it > 0.0 }
                        } else {
                            null
                        }

                        coroutineScope.launch {
                            try {
                                val savedTransaction = viewModel.checkoutTransaction(
                                    repairRecordId = pendingRepair?.id,
                                    customerId = checkoutCustomerId,
                                    customerName = checkoutCustomerName,
                                    discount = discount,
                                    paymentMethod = selectedPaymentMethod,
                                    paidAmount = amountPaid,
                                    changeAmount = changeAmount,
                                    itemsJson = itemsArray.toString(),
                                    usedPartsJson = if (pendingRepair != null && !isHandoverMode) finalUsedPartsArray.toString() else null,
                                    usedPartsPrice = if (pendingRepair != null && !isHandoverMode) totalPartsAndOther else null,
                                    adjustedServiceFee = if (pendingRepair != null && !isHandoverMode) finalServiceFee else null,
                                    adjustedTotalPrice = if (pendingRepair != null && !isHandoverMode) finalRepairTotal else null,
                                    adjustedFinalPrice = explicitFinalPriceForCheckout,
                                    warrantyDays = if (isHandoverMode) 0 else selectedWarrantyDays,
                                    customTimestamp = customTimestamp,
                                    paymentStatus = selectedPaymentStatus,
                                    cartItems = cartItemsToPass
                                )

                                // Clean cart and state
                                cartItems.clear()
                                checkoutCustomerId = null
                                checkoutCustomerName = "Umum"
                                discountInput = "0"
                                amountPaidInput = ""
                                dealTotalInput = ""
                                serviceFeeInput = "0"
                                otherFeeInput = "0"
                                externalParts.clear()
                                selectedWarrantyDays = 0
                                selectedPaymentStatus = com.example.data.PaymentStatus.LUNAS
                                onClearPendingRepair()
                                showNewTransactionForm = false
                                showCartDialog = false

                                // Set to show receipt simulator and show success Toast!
                                val successMsg = if (isHandoverMode) {
                                    "Pembayaran berhasil & unit diserahkan"
                                } else {
                                    "Pembayaran berhasil diproses"
                                }
                                Toast.makeText(context, successMsg, Toast.LENGTH_LONG).show()
                                showReceiptReceipt = savedTransaction
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Terjadi kesalahan pembayaran", Toast.LENGTH_LONG).show()
                            } finally {
                                isProcessingCheckout = false
                            }
                        }
                    },
                    shape = RadiusMedium
                ) {
                    Text(if (isHandoverMode) "Ya, Bayar & Serahkan" else "Ya, Proses", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showCheckoutConfirmDialog = false },
                    shape = RadiusMedium
                ) {
                    Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    // Confirmation Dialog for Zero-Total Handover (No Transaction)
    if (showHandoverConfirmDialog && pendingRepair != null) {
        val handoverTarget = pendingRepair
        AlertDialog(
            onDismissRequest = { if (!isProcessingCheckout) showHandoverConfirmDialog = false },
            title = {
                Text(
                    text = "Konfirmasi Serahkan Unit",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Unit ${handoverTarget.deviceModel} (${handoverTarget.serviceId}) akan ditandai sudah diambil tanpa membuat transaksi (Rp 0). Data akan dikunci setelah dikonfirmasi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (handoverDownPayment > 0.0) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RadiusSmall,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "DP ${viewModel.formatCurrency(handoverDownPayment)}, selesaikan manual",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isProcessingCheckout,
                    onClick = {
                        if (isProcessingCheckout) return@Button
                        isProcessingCheckout = true
                        showHandoverConfirmDialog = false
                        coroutineScope.launch {
                            try {
                                val result = viewModel.markUnitHandedOver(handoverTarget.id)
                                result.onSuccess {
                                    cartItems.clear()
                                    checkoutCustomerId = null
                                    checkoutCustomerName = "Umum"
                                    discountInput = "0"
                                    amountPaidInput = ""
                                    dealTotalInput = ""
                                    serviceFeeInput = "0"
                                    otherFeeInput = "0"
                                    externalParts.clear()
                                    selectedWarrantyDays = 0
                                    selectedPaymentStatus = com.example.data.PaymentStatus.LUNAS
                                    onClearPendingRepair()
                                    showNewTransactionForm = false
                                    showCartDialog = false
                                    Toast.makeText(context, "Unit berhasil diserahkan", Toast.LENGTH_LONG).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Gagal menyerahkan unit", Toast.LENGTH_LONG).show()
                                }
                            } finally {
                                isProcessingCheckout = false
                            }
                        }
                    },
                    shape = RadiusMedium,
                    modifier = Modifier.testTag("confirm_handover_btn")
                ) {
                    Text("Ya, Serahkan Unit", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = !isProcessingCheckout,
                    onClick = { showHandoverConfirmDialog = false },
                    shape = RadiusMedium
                ) {
                    Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    // Receipt Dialog
    if (showReceiptReceipt != null) {
        val receipt = showReceiptReceipt!!
        val formatCurrencyWithRole = { value: Double ->
            if (isUserAdmin) viewModel.formatCurrency(value) else "Rp **.***"
        }
        val shopNameVal by viewModel.shopName.collectAsState()
        val shopAddressVal by viewModel.shopAddress.collectAsState()
        val shopPhoneVal by viewModel.shopPhone.collectAsState()
        val shopFooterVal by viewModel.shopFooter.collectAsState()
        Dialog(
            onDismissRequest = { showReceiptReceipt = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(shopNameVal.uppercase(), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                    Text(shopAddressVal, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    Text("Telp/WA: $shopPhoneVal", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    DashedDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Text("Struk Pembayaran / Nota", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("No Nota:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 8.dp))
                        Text(receipt.invoiceNumber, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pelanggan:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 8.dp))
                        Text(receipt.customerName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Metode:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 8.dp))
                        Text(receipt.paymentMethod, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Dibuat Oleh:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 8.dp))
                        Text(viewModel.currentUser.value?.name ?: "System", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    DashedDivider()
                    Spacer(modifier = Modifier.height(8.dp))

                    // Parse & List Items
                    val parsedItems = remember(receipt.itemsJson) { parseReceiptItems(receipt.itemsJson) }
                    parsedItems.forEach { item ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(item.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${item.qty} x ${formatCurrencyWithRole(item.price)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text(formatCurrencyWithRole(item.price * item.qty), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    DashedDivider()
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(formatCurrencyWithRole(receipt.subtotal), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    if (receipt.discount > 0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Diskon:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            Text("- ${formatCurrencyWithRole(receipt.discount)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Bayar:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(formatCurrencyWithRole(receipt.grandTotal), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tunai/Dibayar:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(formatCurrencyWithRole(receipt.paidAmount), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Kembalian:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(formatCurrencyWithRole(receipt.changeAmount), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(shopFooterVal, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text("Barang yang sudah diservis digaransi 1 bulan.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { saveReceiptToGallery(context, receipt, viewModel) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            shape = RadiusMedium,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1.4f)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Simpan Galeri", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Simpan Galeri", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        
                        Button(
                            onClick = { shareReceiptAsPng(context, receipt, viewModel) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.extendedColors.success,
                                contentColor = MaterialTheme.extendedColors.onSuccess
                            ),
                            shape = RadiusMedium,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Bagikan", tint = MaterialTheme.extendedColors.onSuccess, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Bagikan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onSuccess, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = { shareReceiptText(context, receipt, viewModel) },
                            shape = RadiusMedium,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("share_receipt_text_button")
                        ) {
                            Text("Teks", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    
                    OutlinedButton(
                        onClick = { showReceiptReceipt = null }, 
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    ) {
                        Text("Selesai & Tutup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (selectedTransactionDetail != null) {
        val trans = selectedTransactionDetail!!
        val formatCurrencyWithRole = { value: Double ->
            if (isUserAdmin) viewModel.formatCurrency(value) else "Rp **.***"
        }
        var isEditing by remember(trans) { mutableStateOf(false) }
        var editCustomerName by remember(trans) { mutableStateOf(trans.customerName) }
        var editPaymentMethod by remember(trans) { mutableStateOf(trans.paymentMethod) }
        var editPaymentStatus by remember(trans) { mutableStateOf(trans.paymentStatus) }
        var editDiscount by remember(trans) { mutableStateOf(trans.discount.toLong().coerceAtLeast(0L).toString().take(12)) }
        var editPaidAmount by remember(trans) { mutableStateOf(trans.paidAmount.toString()) }

        var expandedMethod by remember { mutableStateOf(false) }
        var expandedStatus by remember { mutableStateOf(false) }

        val paymentMethods = listOf("Tunai", "Transfer", "E-Wallet", "Kartu")

        AlertDialog(
            onDismissRequest = { selectedTransactionDetail = null },
            title = {
                Text(
                    text = "Detail Transaksi",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Invoice info
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)) {
                            Text(text = "Invoice", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = trans.invoiceNumber,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (trans.isVoided) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.errorContainer)
                            ) {
                                Text(
                                    text = "BATAL / VOID",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.extendedColors.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Date & Time
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(text = "Waktu Transaksi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = SimpleDateFormat("dd MMMM yyyy, HH:mm", Locale("id", "ID")).format(Date(trans.timestamp)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Editable Fields (if Admin + isEditing)
                    if (isEditing) {
                        // Customer Name Input
                        OutlinedTextField(
                            value = editCustomerName,
                            onValueChange = { editCustomerName = it },
                            label = { Text("Nama Pelanggan") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusSmall,
                            singleLine = true
                        )

                        // Payment Method Dropdown
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = editPaymentMethod,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Metode Pembayaran") },
                                trailingIcon = {
                                    IconButton(onClick = { expandedMethod = true }) {
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusSmall
                            )
                            DropdownMenu(
                                expanded = expandedMethod,
                                onDismissRequest = { expandedMethod = false },
                                modifier = Modifier.fillMaxWidth(0.7f)
                            ) {
                                paymentMethods.forEach { method ->
                                    DropdownMenuItem(
                                        text = { Text(method) },
                                        onClick = {
                                            editPaymentMethod = method
                                            expandedMethod = false
                                        }
                                    )
                                }
                            }
                        }

                        // Payment Status Dropdown
                        Box(modifier = Modifier.fillMaxWidth()) {
                            val statusLabel = when (editPaymentStatus) {
                                com.example.data.PaymentStatus.LUNAS -> "Lunas"
                                com.example.data.PaymentStatus.BON_PIUTANG -> "Piutang / Bon"
                                com.example.data.PaymentStatus.DP_SEBAGIAN -> "DP Sebagian"
                            }
                            OutlinedTextField(
                                value = statusLabel,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Status Pembayaran") },
                                trailingIcon = {
                                    IconButton(onClick = { expandedStatus = true }) {
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusSmall
                            )
                            DropdownMenu(
                                expanded = expandedStatus,
                                onDismissRequest = { expandedStatus = false },
                                modifier = Modifier.fillMaxWidth(0.7f)
                            ) {
                                listOf(
                                    com.example.data.PaymentStatus.LUNAS,
                                    com.example.data.PaymentStatus.BON_PIUTANG,
                                    com.example.data.PaymentStatus.DP_SEBAGIAN
                                ).forEach { status ->
                                    val lbl = when (status) {
                                        com.example.data.PaymentStatus.LUNAS -> "Lunas"
                                        com.example.data.PaymentStatus.BON_PIUTANG -> "Piutang / Bon"
                                        com.example.data.PaymentStatus.DP_SEBAGIAN -> "DP Sebagian"
                                    }
                                    DropdownMenuItem(
                                        text = { Text(lbl) },
                                        onClick = {
                                            editPaymentStatus = status
                                            expandedStatus = false
                                        }
                                    )
                                }
                            }
                        }

                        // Discount Input
                        OutlinedTextField(
                            value = editDiscount,
                            onValueChange = { editDiscount = filterMoneyDigits(it) },
                            label = { Text("Diskon (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            visualTransformation = ThousandsVisualTransformation.Default,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusSmall,
                            singleLine = true
                        )

                        // Paid Amount Input
                        OutlinedTextField(
                            value = editPaidAmount,
                            onValueChange = { editPaidAmount = it },
                            label = { Text("Jumlah Bayar (Rp)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusSmall,
                            singleLine = true
                        )

                    } else {
                        // Display Read-only properties
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(text = "Nama Pelanggan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(text = trans.customerName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(text = "Metode / Status", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = trans.paymentMethod,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val statusText = when (trans.paymentStatus) {
                                        com.example.data.PaymentStatus.LUNAS -> "Lunas"
                                        com.example.data.PaymentStatus.BON_PIUTANG -> "Piutang"
                                        com.example.data.PaymentStatus.DP_SEBAGIAN -> "DP"
                                    }
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (trans.paymentStatus == com.example.data.PaymentStatus.LUNAS) MaterialTheme.extendedColors.successContainer else MaterialTheme.extendedColors.warningContainer
                                        )
                                    ) {
                                        Text(
                                            text = statusText.uppercase(),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (trans.paymentStatus == com.example.data.PaymentStatus.LUNAS) MaterialTheme.extendedColors.onSuccessContainer else MaterialTheme.extendedColors.onWarningContainer
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Items list summary
                        Text(text = "Daftar Item / Jasa:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        val items = remember(trans.itemsJson) { parseReceiptItems(trans.itemsJson) }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            shape = RadiusSmall,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items.forEach { item ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${item.qty}x ${item.name}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text(formatCurrencyWithRole(item.price * item.qty), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }

                        // Financial Summary
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Subtotal:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text(formatCurrencyWithRole(trans.subtotal), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                            }
                            if (trans.discount > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Diskon:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text("-${formatCurrencyWithRole(trans.discount)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total:", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text(
                                    text = formatCurrencyWithRole(trans.grandTotal),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Dibayar:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Text(formatCurrencyWithRole(trans.paidAmount), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                            }
                            if (trans.changeAmount > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Kembalian:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text(formatCurrencyWithRole(trans.changeAmount), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    if (trans.isVoided && !trans.voidReason.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.errorContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Alasan Void/Batal:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onErrorContainer)
                                Text(text = trans.voidReason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onErrorContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(text = "Oleh: ${trans.voidedBy ?: "Admin"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isEditing) {
                        // Save Edit
                        Button(
                            onClick = {
                                val parsedDiscount = editDiscount.toDoubleOrNull() ?: 0.0
                                val parsedPaid = editPaidAmount.toDoubleOrNull() ?: 0.0
                                val newTotal = (trans.subtotal - parsedDiscount).coerceAtLeast(0.0)
                                val newChange = (parsedPaid - newTotal).coerceAtLeast(0.0)
                                val updated = trans.copy(
                                    customerName = editCustomerName,
                                    paymentMethod = editPaymentMethod,
                                    paymentStatus = editPaymentStatus,
                                    discount = parsedDiscount,
                                    grandTotal = newTotal,
                                    paidAmount = parsedPaid,
                                    changeAmount = newChange
                                )
                                viewModel.updateTransaction(updated)
                                isEditing = false
                                selectedTransactionDetail = null
                                Toast.makeText(context, "Transaksi berhasil diperbarui!", Toast.LENGTH_SHORT).show()
                            },
                            shape = RadiusSmall,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Simpan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = { isEditing = false },
                            shape = RadiusSmall,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        // Show Receipt Button (Struk)
                        Button(
                            onClick = {
                                showReceiptReceipt = trans
                                selectedTransactionDetail = null
                            },
                            shape = RadiusSmall,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Struk", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        // Edit Button (Admin Only)
                        if (isUserAdmin) {
                            Button(
                                onClick = { isEditing = true },
                                shape = RadiusSmall,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            // Void/Delete Button (Admin Only, if not voided)
                            if (!trans.isVoided) {
                                Button(
                                    onClick = {
                                        itemToDelete = trans
                                        deleteConfirmType = "transaction"
                                        selectedTransactionDetail = null
                                    },
                                    shape = RadiusSmall,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Batal", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                if (!isEditing) {
                    TextButton(onClick = { selectedTransactionDetail = null }) {
                        Text("Tutup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        )
    }

    if (deleteConfirmType == "transaction" && itemToDelete != null) {
        val trans = itemToDelete!!
        var voidReasonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                deleteConfirmType = null
                itemToDelete = null
                voidReasonInput = ""
            },
            title = { Text("Batalkan/Hapus Transaksi") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Apakah Anda yakin ingin membatalkan/menghapus transaksi dengan Invoice ${trans.invoiceNumber} sebesar ${viewModel.formatCurrency(trans.grandTotal)}? Tindakan ini akan mengembalikan stok barang yang terjual.")
                    OutlinedTextField(
                        value = voidReasonInput,
                        onValueChange = { voidReasonInput = it },
                        label = { Text("Alasan Pembatalan (Wajib)") },
                        placeholder = { Text("Contoh: Salah input barang / pelanggan batal") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RadiusSmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (voidReasonInput.trim().isEmpty()) {
                            Toast.makeText(context, "Alasan pembatalan wajib diisi!", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        viewModel.deleteTransaction(trans, voidReasonInput.trim())
                        deleteConfirmType = null
                        itemToDelete = null
                        voidReasonInput = ""
                        Toast.makeText(context, "Transaksi berhasil dihapus/dibatalkan!", Toast.LENGTH_SHORT).show()
                    },
                    enabled = voidReasonInput.trim().isNotEmpty()
                ) {
                    Text("Ya, Hapus", color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deleteConfirmType = null
                        itemToDelete = null
                        voidReasonInput = ""
                    }
                ) {
                    Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showOpenCashDrawerDialog) {
        OpenCashDrawerDialog(
            operatorName = currentUser?.name?.takeIf { it.isNotBlank() } ?: "Kasir",
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { showOpenCashDrawerDialog = false },
            onConfirmOpen = { openingCash, notes ->
                viewModel.openCashDrawer(openingCash, notes)
            }
        )
    }

    val currentActiveDrawer = activeCashDrawerSession
    if (showCashMovementDialog && currentActiveDrawer != null) {
        CashMovementDialog(
            session = currentActiveDrawer,
            initialType = cashMovementInitialType,
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { showCashMovementDialog = false },
            onConfirmMovement = { type, amount, category, notes ->
                viewModel.addCashDrawerMovement(
                    sessionCode = currentActiveDrawer.sessionCode,
                    type = type,
                    amount = amount,
                    category = category,
                    notes = notes
                )
            }
        )
    }

    val currentActiveSummary = activeCashDrawerSummary
    if (showCloseCashDrawerDialog && currentActiveSummary != null) {
        CloseCashDrawerDialog(
            summary = currentActiveSummary,
            operatorName = currentUser?.name?.takeIf { it.isNotBlank() } ?: "Kasir",
            formatCurrency = viewModel::formatCurrency,
            onDismiss = { showCloseCashDrawerDialog = false },
            onConfirmClose = { actualCash, closingNotes ->
                viewModel.closeCashDrawer(currentActiveSummary.session, actualCash, closingNotes)
            }
        )
    }

    if (showCashDrawerManagerDialog) {
        CashDrawerManagerDialog(
            viewModel = viewModel,
            sessions = cashDrawerSessions,
            movements = cashDrawerMovements,
            transactions = allTransactions,
            activeSession = activeCashDrawerSession,
            shopName = shopName,
            isUserAdmin = isUserAdmin,
            onDismiss = { showCashDrawerManagerDialog = false },
            onOpenDrawerRequest = { showOpenCashDrawerDialog = true },
            onAddMovementRequest = { type ->
                cashMovementInitialType = type
                showCashMovementDialog = true
            },
            onCloseDrawerRequest = {
                showCashDrawerManagerDialog = false
                showCloseCashDrawerDialog = true
            }
        )
    }
}

@Composable
fun DashedDivider() {
    val dividerColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
    ) {
        drawLine(
            color = dividerColor,
            start = androidx.compose.ui.geometry.Offset(0f, 0f),
            end = androidx.compose.ui.geometry.Offset(size.width, 0f),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
        )
    }
}


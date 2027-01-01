package com.example.ui.feature.repair

import com.example.ui.theme.*

import com.example.ui.*
import com.example.ui.components.BentoButton
import com.example.ui.components.DatePeriodFilter
import com.example.ui.components.DatePeriodFilterBar
import com.example.ui.components.EmptyState
import com.example.ui.components.ReceiptChip
import com.example.ui.components.ReceiptLine
import com.example.ui.components.ReceiptModel
import com.example.ui.components.ReceiptRow
import com.example.ui.components.ReceiptTracking
import com.example.ui.components.ThousandsVisualTransformation
import com.example.ui.components.filterMoneyDigits
import com.example.ui.components.renderReceiptBitmap
import com.example.ui.feature.settings.PriceEstimationDialog
import com.example.ui.feature.settings.RollbackAdminAuthDialog
import com.example.ui.feature.settings.CustomerSelectionDialog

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import android.content.Context
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import com.example.data.*
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollMode
import com.example.domain.RepairListHelper
import com.example.domain.RepairListMode
import com.example.domain.model.RepairStatus
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties


// ==========================================
// 2. REPAIR SECTION (SERVIS HP & NOTIFICATION)
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepairSection(
    viewModel: AppViewModel,
    isTablet: Boolean,
    onCheckoutRepair: (RepairRecord) -> Unit,
    onOpenPointSuggestions: () -> Unit = {}
) {
    val context = LocalContext.current
    val repairs by viewModel.repairs.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isUserAdmin = currentUser?.let { it.role.equals("Admin", ignoreCase = true) || it.permissionUsers } == true
    var selectedDatePeriod by remember { mutableStateOf(DatePeriodFilter.HARI_INI) }
    var showPickedUpRepairs by remember { mutableStateOf(false) }
    var selectedViewModeName by rememberSaveable { mutableStateOf(RepairListMode.DIBUAT.name) }
    val repairViewMode = remember(selectedViewModeName) {
        RepairListMode.values().firstOrNull { it.name == selectedViewModeName } ?: RepairListMode.DIBUAT
    }

    val periodStartMillis = remember(selectedDatePeriod, repairViewMode, repairs) {
        selectedDatePeriod.startTimestampMillis()
    }
    val pickedUpCountInPeriod = remember(repairs, periodStartMillis) {
        RepairListHelper.countPickedUpInCreatedPeriod(repairs, periodStartMillis)
    }
    val repairsToShow = remember(repairs, repairViewMode, periodStartMillis, showPickedUpRepairs) {
        RepairListHelper.filterAndSortRepairs(
            repairs = repairs,
            mode = repairViewMode,
            periodStartMillis = periodStartMillis,
            showPickedUpInCreatedMode = showPickedUpRepairs
        )
    }
    val customers by viewModel.customers.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val appUsers by viewModel.users.collectAsState()
    val spareParts by viewModel.spareParts.collectAsState()
    val payrollConfig by viewModel.payrollConfig.collectAsState()
    val pointAdjustments by viewModel.pointAdjustments.collectAsState()
    val pointCatalogs by viewModel.pointCatalogs.collectAsState()
    val pointSuggestions by viewModel.pointSuggestions.collectAsState()
    val pendingPointSuggestionsCount = remember(pointSuggestions) {
        pointSuggestions.count { it.status == com.example.domain.ServiceTypeDetector.STATUS_PENDING }
    }
    val activePointCatalogs = remember(pointCatalogs) { pointCatalogs.filter { it.aktif } }

    var showAddDialog by remember { mutableStateOf(false) }
    var searchRepairQuery by remember { mutableStateOf("") }
    var appliedSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selectedRepairDetail by remember { mutableStateOf<RepairRecord?>(null) }
    var deleteConfirmRepair by remember { mutableStateOf<RepairRecord?>(null) }
    var addCatalogTargetRepair by remember { mutableStateOf<RepairRecord?>(null) }
    var showPointsRecapDialog by remember { mutableStateOf(false) }

    val statuses = remember { RepairStatus.values().toList() }
    val visibleStatuses = remember(repairsToShow, repairViewMode) {
        if (repairViewMode == RepairListMode.DIAMBIL) {
            listOf(RepairStatus.DIAMBIL, RepairStatus.DIBATALKAN, RepairStatus.TIDAK_BISA)
                .filter { status -> repairsToShow.any { it.status == status } }
        } else {
            statuses.filter { status -> repairsToShow.any { it.status == status } }
        }
    }
    val tabsList = remember(visibleStatuses, repairViewMode) {
        buildList {
            add("Semua")
            if (repairViewMode != RepairListMode.DIAMBIL) {
                add(FILTER_CANCELLED_NOT_PICKED_UP)
            }
            addAll(visibleStatuses.map { it.label })
        }
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabsList.size })
    LaunchedEffect(repairViewMode) {
        pagerState.scrollToPage(0)
    }
    LaunchedEffect(tabsList.size) {
        if (pagerState.currentPage >= tabsList.size) {
            pagerState.scrollToPage(0)
        }
    }
    val safeCurrentPage = pagerState.currentPage.coerceIn(0, (tabsList.size - 1).coerceAtLeast(0))
    val selectedFilterStatus = tabsList.getOrNull(safeCurrentPage) ?: "Semua"

    // Dialog Input states
    val coroutineScope = rememberCoroutineScope()
    var editRepairId by remember { mutableStateOf(0) }
    var inputCustomerId by remember { mutableStateOf(0) }
    var inputDeviceModel by remember { mutableStateOf("") }
    var inputSerialImei by remember { mutableStateOf("") }
    var inputDamage by remember { mutableStateOf("") }
    var inputStatus by remember { mutableStateOf(RepairStatus.ANTRI) }
    var originalStatus by remember { mutableStateOf(RepairStatus.ANTRI) }
    var inputWaitingPartName by remember { mutableStateOf("") }
    var showRollbackAuthDialog by remember { mutableStateOf(false) }
    var pendingRollbackStatus by remember { mutableStateOf(RepairStatus.ANTRI) }
    var inputTechnicianId by remember { mutableStateOf<Int?>(null) }
    var inputTechnicianName by remember { mutableStateOf("") }
    var inputServiceFee by remember { mutableStateOf("") }
    var inputNotes by remember { mutableStateOf("") }
    val selectedPartsList = remember { mutableStateListOf<Pair<SparePart, Int>>() } // Part to Quantity
    val selectedExternalPartsList = remember { mutableStateListOf<ExternalPart>() }
    var showSparePartSelectorDialog by remember { mutableStateOf(false) }
    var showExternalPartDialog by remember { mutableStateOf(false) }
    var editingExternalPartIndex by remember { mutableStateOf<Int?>(null) }

    // Autocomplete states for selecting customer
    var customerSearchQuery by remember { mutableStateOf("") }
    var newCustomerPhone by remember { mutableStateOf("") }
    var isNewCustomer by remember { mutableStateOf(false) }
    var showCustomerSelectDialog by remember { mutableStateOf(false) }
    var isQuickService by remember { mutableStateOf(false) }
    var inputDifficulty by remember { mutableStateOf("Sedang") }
    var inputJenisServis by remember { mutableStateOf("") }
    var inputJenisServisIsOther by remember { mutableStateOf(false) }
    var inputPointsReward by remember { mutableStateOf("") }
    var inputIsWarrantyClaim by remember { mutableStateOf(false) }
    var inputEstimatedCost by remember { mutableStateOf("") }
    var inputDealTotal by remember { mutableStateOf("") }
    var isQuickServiceFeeManual by remember { mutableStateOf(false) }
    var inputDownPayment by remember { mutableStateOf("") }
    var inputEstimatedCompletionTime by remember { mutableStateOf("") }
    var isDeviceDetailsExpanded by remember { mutableStateOf(false) }
    var isTechPointsExpanded by remember { mutableStateOf(false) }

    val isNewQuickService = editRepairId == 0 && isQuickService
    val showDealTotalField = editRepairId != 0 || isQuickService
    val editNonServiceTotal = if (showDealTotalField) {
        selectedPartsList.sumOf { (part, qty) -> part.sellPrice * qty } +
            selectedExternalPartsList.sumOf { ext -> ext.sellPrice * ext.qty }
    } else {
        0.0
    }
    val editDealTotalValue = if (showDealTotalField && inputDealTotal.isNotBlank()) {
        inputDealTotal.toDoubleOrNull() ?: 0.0
    } else {
        null
    }
    val isEditDealBelowNonService = showDealTotalField && editDealTotalValue != null && editDealTotalValue < editNonServiceTotal
    val isQuickDealMissing = isNewQuickService && inputDealTotal.isBlank() && !isQuickServiceFeeManual
    val isDealTotalInvalid = isEditDealBelowNonService || isQuickDealMissing
    val editDealErrorMessage = when {
        isEditDealBelowNonService -> "Total di bawah harga part (minimal ${viewModel.formatCurrency(editNonServiceTotal)})"
        isQuickDealMissing -> "Biaya Final wajib diisi"
        else -> null
    }

    LaunchedEffect(editRepairId) {
        inputDealTotal = ""
        isQuickServiceFeeManual = false
    }
    LaunchedEffect(showAddDialog) {
        if (!showAddDialog) {
            inputDealTotal = ""
            isQuickServiceFeeManual = false
        }
    }
    LaunchedEffect(showAddDialog, editRepairId) {
        isDeviceDetailsExpanded = false
        isTechPointsExpanded = showAddDialog && editRepairId != 0
    }
    LaunchedEffect(showDealTotalField, editNonServiceTotal, showAddDialog) {
        if (showAddDialog && showDealTotalField && inputDealTotal.isNotBlank()) {
            val dealVal = inputDealTotal.toDoubleOrNull() ?: 0.0
            val nextFeeStr = (dealVal - editNonServiceTotal).toLong().coerceAtLeast(0L).toString()
            if (inputServiceFee != nextFeeStr) {
                inputServiceFee = nextFeeStr
            }
        }
    }

    val showAddFormTrigger by viewModel.showAddRepairFormTrigger.collectAsState()
    LaunchedEffect(showAddFormTrigger) {
        if (showAddFormTrigger) {
            editRepairId = 0
            inputCustomerId = 0
            inputDeviceModel = ""
            inputSerialImei = ""
            inputDamage = ""
            inputStatus = RepairStatus.ANTRI
            originalStatus = RepairStatus.ANTRI
            inputWaitingPartName = ""
            inputTechnicianId = null
            inputTechnicianName = ""
            inputServiceFee = ""
            inputNotes = ""
            inputEstimatedCost = ""
            inputDealTotal = ""
            isQuickServiceFeeManual = false
            inputDownPayment = ""
            inputEstimatedCompletionTime = ""
            selectedPartsList.clear()
            selectedExternalPartsList.clear()
            customerSearchQuery = ""
            isNewCustomer = false
            newCustomerPhone = ""
            isQuickService = false
            inputDifficulty = "Sedang"
            inputJenisServis = ""
            inputJenisServisIsOther = false
            inputPointsReward = ""
            inputIsWarrantyClaim = false
            showAddDialog = true
            viewModel.showAddRepairFormTrigger.value = false
        }
    }

    // Quick status update dialog states
    var activeStatusUpdateRepair by remember { mutableStateOf<RepairRecord?>(null) }
    var showDiagnosisDialog by remember { mutableStateOf(false) }
    var showStandardConfirmDialog by remember { mutableStateOf(false) }
    var showConfirmationStatusDialog by remember { mutableStateOf(false) }
    var waPromptRepair by remember { mutableStateOf<RepairRecord?>(null) }
    var pendingSelesaiTechPicker by remember { mutableStateOf<PendingSelesaiTechPicker?>(null) }

    var diagNotes by remember { mutableStateOf("") }
    var diagServiceFee by remember { mutableStateOf("") }
    val diagSelectedParts = remember { mutableStateListOf<Pair<SparePart, Int>>() }
    val diagExternalParts = remember { mutableStateListOf<ExternalPart>() }
    var showDiagExternalPartDialog by remember { mutableStateOf(false) }
    var editingDiagExternalPartIndex by remember { mutableStateOf<Int?>(null) }

    val onStatusClick: (RepairRecord) -> Unit = { repair ->
        if (RepairListHelper.isTicketLocked(repair)) {
            val lockMsg = if (repair.status == RepairStatus.DIAMBIL) {
                "Transaksi ini sudah diambil & lunas pembayaran. Status terkunci!"
            } else {
                "Unit sudah diambil. Status tiket terkunci!"
            }
            Toast.makeText(context, lockMsg, Toast.LENGTH_SHORT).show()
        } else {
            activeStatusUpdateRepair = repair
            when (repair.status) {
                RepairStatus.ANTRI -> {
                    showStandardConfirmDialog = true
                }
                RepairStatus.DIAGNOSA -> {
                    diagNotes = repair.notes
                    diagServiceFee = if (repair.serviceFee > 0) repair.serviceFee.toLong().toString().take(12) else ""
                    diagSelectedParts.clear()
                    diagExternalParts.clear()
                    try {
                        val arr = JSONArray(repair.usedPartsJson)
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val pId = obj.optInt("partId", 0)
                            val pQty = obj.optInt("qty", 1)
                            val isExternal = obj.optBoolean("isExternal", false) || pId <= 0
                            if (isExternal) {
                                val cleanName = obj.optString("name", "").removeSuffix(" (Toko Lain)").trim()
                                if (cleanName.isNotEmpty() && pQty > 0) {
                                    diagExternalParts.add(
                                        ExternalPart(
                                            name = cleanName,
                                            costPrice = obj.optDouble("costPrice", 0.0),
                                            sellPrice = obj.optDouble("sellPrice", 0.0),
                                            qty = pQty
                                        )
                                    )
                                }
                            } else {
                                val exactPart = spareParts.find { it.id == pId }
                                if (exactPart != null) {
                                    diagSelectedParts.add(exactPart to pQty)
                                }
                            }
                        }
                    } catch (e: Exception) {}
                    showDiagnosisDialog = true
                }
                RepairStatus.KONFIRMASI -> {
                    showConfirmationStatusDialog = true
                }
                RepairStatus.DISETUJUI -> {
                    showStandardConfirmDialog = true
                }
                RepairStatus.DIKERJAKAN -> {
                    showStandardConfirmDialog = true
                }
                RepairStatus.SELESAI -> {
                    onCheckoutRepair(repair)
                }
                else -> {
                    showStandardConfirmDialog = true
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isSearchExpanded) {
                    Text(
                        text = "Pencatatan Servis HP",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("search_icon_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Cari Servis",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = searchRepairQuery,
                        onValueChange = {
                            searchRepairQuery = it
                            appliedSearchQuery = it.trim()
                        },
                        placeholder = { Text("Cari Nama, HP, atau Kode SRV...", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Cari", modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (searchRepairQuery.isNotEmpty()) {
                                    IconButton(onClick = { 
                                        searchRepairQuery = "" 
                                        appliedSearchQuery = ""
                                    }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { 
                                    isSearchExpanded = false 
                                    appliedSearchQuery = ""
                                    searchRepairQuery = ""
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                appliedSearchQuery = searchRepairQuery
                            }
                        ),
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_repair_input")
                    )
                }
                
                Spacer(modifier = Modifier.width(8.dp))
                
                var showEstimationDialog by remember { mutableStateOf(false) }

                if (isUserAdmin && !isSearchExpanded) {
                    OutlinedButton(
                        onClick = { showPointsRecapDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RadiusSmall,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_repair_points_recap")
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Poin", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Button(
                    onClick = { showEstimationDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RadiusSmall,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cek Estimasi", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (showEstimationDialog) {
                    PriceEstimationDialog(
                        viewModel = viewModel,
                        repairs = repairs,
                        onDismiss = { showEstimationDialog = false }
                    )
                }

                if (showPointsRecapDialog && isUserAdmin) {
                    val recapRepairs = remember(repairs, periodStartMillis) {
                        repairs.filter { it.createdAt >= periodStartMillis }
                    }
                    RepairPointsRecapDialog(
                        repairs = recapRepairs,
                        technicians = technicians,
                        users = appUsers,
                        payrollConfig = payrollConfig,
                        pointAdjustments = pointAdjustments,
                        periodLabel = selectedDatePeriod.label,
                        onDismiss = { showPointsRecapDialog = false }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (isUserAdmin && pendingPointSuggestionsCount > 0) {
                Card(
                    shape = RadiusMedium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.infoContainer),
                    border = BorderStroke(1.dp, MaterialTheme.extendedColors.onInfoContainer.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenPointSuggestions)
                        .testTag("card_repair_pending_point_suggestions")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = MaterialTheme.extendedColors.onInfoContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Menunggu persetujuan poin ($pendingPointSuggestionsCount)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.extendedColors.onInfoContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Tinjau ›",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.extendedColors.onInfoContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Filter Periode & Toggle Tampilkan Servis Diambil
            val togglePickedUpChip: @Composable () -> Unit = {
                FilterChip(
                    selected = showPickedUpRepairs,
                    onClick = { showPickedUpRepairs = !showPickedUpRepairs },
                    label = {
                        Text(
                            text = if (pickedUpCountInPeriod > 0) {
                                "Tampilkan Servis Diambil ($pickedUpCountInPeriod)"
                            } else {
                                "Tampilkan Servis Diambil"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (showPickedUpRepairs) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (showPickedUpRepairs) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (showPickedUpRepairs) "Sembunyikan servis diambil" else "Tampilkan servis diambil",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.secondary
                    ),
                    modifier = Modifier.testTag("toggle_show_picked_up_repairs")
                )
            }

            val viewModeToggle: @Composable (Modifier) -> Unit = { toggleModifier ->
                SingleChoiceSegmentedButtonRow(
                    modifier = toggleModifier.testTag("repair_view_mode_toggle")
                ) {
                    RepairListMode.values().forEachIndexed { index, mode ->
                        val isSelected = repairViewMode == mode
                        SegmentedButton(
                            selected = isSelected,
                            onClick = { selectedViewModeName = mode.name },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = RepairListMode.values().size
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("repair_mode_${mode.name.lowercase(Locale.ROOT)}")
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (isTablet) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        viewModeToggle(Modifier.widthIn(min = 200.dp, max = 280.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        DatePeriodFilterBar(
                            selectedPeriod = selectedDatePeriod,
                            onSelectPeriod = { selectedDatePeriod = it },
                            testTagPrefix = "repair_period",
                            modifier = Modifier.weight(1f)
                        )
                        if (repairViewMode == RepairListMode.DIBUAT) {
                            Spacer(modifier = Modifier.width(8.dp))
                            togglePickedUpChip()
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    viewModeToggle(Modifier.fillMaxWidth())
                    DatePeriodFilterBar(
                        selectedPeriod = selectedDatePeriod,
                        onSelectPeriod = { selectedDatePeriod = it },
                        testTagPrefix = "repair_period",
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (repairViewMode == RepairListMode.DIBUAT) {
                        togglePickedUpChip()
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Horizontal Status Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScrollableTabRow(
                    selectedTabIndex = safeCurrentPage,
                    edgePadding = 0.dp,
                    divider = {}
                ) {
                    tabsList.forEachIndexed { index, tabTitle ->
                        val count = when (tabTitle) {
                            "Semua" -> repairsToShow.size
                            FILTER_CANCELLED_NOT_PICKED_UP -> repairsToShow.count {
                                isCancelledOrUnrepairable(it.status) && it.pickedUpAt == null
                            }
                            else -> repairsToShow.count { it.status.label == tabTitle }
                        }
                        Tab(
                            selected = safeCurrentPage == index,
                            onClick = {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            text = { Text("$tabTitle ($count)", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                val pageStatus = tabsList.getOrNull(page) ?: "Semua"
                val pageRepairs = remember(repairsToShow, pageStatus, appliedSearchQuery) {
                    repairsToShow.filter {
                        val matchesTab = when (pageStatus) {
                            "Semua" -> true
                            FILTER_CANCELLED_NOT_PICKED_UP -> isCancelledOrUnrepairable(it.status) && it.pickedUpAt == null
                            else -> it.status.label == pageStatus
                        }
                        matchesTab &&
                        (appliedSearchQuery.isEmpty() ||
                         it.customerName.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.deviceModel.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.serviceId.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.serialOrImei.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.customerPhone.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.id.toString() == appliedSearchQuery)
                    }
                }

                if (pageRepairs.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.Build,
                        message = if (repairViewMode == RepairListMode.DIAMBIL) {
                            "Belum ada servis yang diambil pada periode ini."
                        } else {
                            "Belum ada riwayat servis untuk kriteria ini."
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val groupedRepairs = remember(pageRepairs, repairViewMode) {
                        RepairListHelper.groupRepairsByDate(pageRepairs, repairViewMode)
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        groupedRepairs.forEach { (dateStr, repairList) ->
                            // Date Separator Header
                            item(key = "header_$dateStr") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CalendarToday,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = dateStr,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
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

                            items(repairList, key = { it.id }) { repair ->
                                RepairItemCard(
                                    repair = repair,
                                    viewModel = viewModel,
                                    showPickedUpTime = (repairViewMode == RepairListMode.DIAMBIL),
                                    onEdit = {
                                        editRepairId = repair.id
                                        inputCustomerId = repair.customerId ?: 0
                                        inputDeviceModel = repair.deviceModel
                                        inputSerialImei = repair.serialOrImei
                                        inputDamage = repair.damageDescription
                                        inputStatus = repair.status
                                        originalStatus = repair.status
                                        inputWaitingPartName = repair.waitingPartName
                                        inputTechnicianId = repair.technicianId
                                        inputTechnicianName = repair.technicianName ?: ""
                                        inputServiceFee = repair.serviceFee.toLong().coerceAtLeast(0L).toString().take(12)
                                        inputNotes = repair.notes
                                        inputDifficulty = repair.difficulty.ifBlank { "Sedang" }
                                        val existingJenis = repair.jenisServis?.trim().orEmpty()
                                        val matchesActiveCatalog = existingJenis.isNotEmpty() && activePointCatalogs.any {
                                            it.jenisServis.trim().equals(existingJenis, ignoreCase = true)
                                        }
                                        inputJenisServis = existingJenis
                                        inputJenisServisIsOther = existingJenis.isNotEmpty() && !matchesActiveCatalog
                                        inputPointsReward = repair.pointsReward?.takeIf { it > 0 }?.toString() ?: ""
                                        inputIsWarrantyClaim = repair.isWarrantyClaim
                                        inputEstimatedCost = if (repair.estimatedCost != null && repair.estimatedCost!! > 0.0) repair.estimatedCost!!.toLong().toString().take(12) else ""
                                        inputDealTotal = ""
                                        inputDownPayment = if (repair.downPayment != null && repair.downPayment!! > 0.0) repair.downPayment!!.toLong().toString().take(12) else ""
                                        inputEstimatedCompletionTime = repair.estimatedCompletionTime
                                        selectedPartsList.clear()
                                        selectedExternalPartsList.clear()
                                        customerSearchQuery = if ((repair.customerId ?: 0) > 0 || (repair.customerName.isNotBlank() && repair.customerName != "Umum")) repair.customerName else ""
                                        isNewCustomer = false
                                        newCustomerPhone = ""
                                        isQuickService = false
                                        isQuickServiceFeeManual = false
                                        try {
                                            val arr = JSONArray(repair.usedPartsJson)
                                            for (i in 0 until arr.length()) {
                                                val obj = arr.getJSONObject(i)
                                                val pId = obj.optInt("partId", 0)
                                                val pQty = obj.optInt("qty", 1)
                                                val isExternal = obj.optBoolean("isExternal", false) || pId <= 0
                                                if (isExternal) {
                                                    val cleanName = obj.optString("name", "").removeSuffix(" (Toko Lain)").trim()
                                                    if (cleanName.isNotEmpty() && pQty > 0) {
                                                        selectedExternalPartsList.add(
                                                            ExternalPart(
                                                                name = cleanName,
                                                                costPrice = obj.optDouble("costPrice", 0.0),
                                                                sellPrice = obj.optDouble("sellPrice", 0.0),
                                                                qty = pQty
                                                            )
                                                        )
                                                    }
                                                } else {
                                                    val exactPart = spareParts.find { it.id == pId }
                                                    if (exactPart != null) {
                                                        selectedPartsList.add(exactPart to pQty)
                                                    }
                                                }
                                            }
                                        } catch (e: Exception) {}
                                        showAddDialog = true
                                    },
                                    onCheckout = onCheckoutRepair,
                                    onStatusClick = onStatusClick,
                                    onDelete = {
                                        deleteConfirmRepair = repair
                                    },
                                    onDetailClick = {
                                        selectedRepairDetail = it
                                    },
                                    onAddToCatalog = {
                                        addCatalogTargetRepair = it
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // FAB to add new Service Record
        FloatingActionButton(
            onClick = {
                editRepairId = 0
                inputCustomerId = 0
                inputDeviceModel = ""
                inputSerialImei = ""
                inputDamage = ""
                inputStatus = RepairStatus.ANTRI
                originalStatus = RepairStatus.ANTRI
                inputWaitingPartName = ""
                inputTechnicianId = null
                inputTechnicianName = ""
                inputServiceFee = ""
                inputNotes = ""
                inputEstimatedCost = ""
                inputDealTotal = ""
                isQuickServiceFeeManual = false
                inputDownPayment = ""
                inputEstimatedCompletionTime = ""
                selectedPartsList.clear()
                selectedExternalPartsList.clear()
                customerSearchQuery = ""
                isNewCustomer = false
                newCustomerPhone = ""
                isQuickService = false
                inputDifficulty = "Sedang"
                inputJenisServis = ""
                inputJenisServisIsOther = false
                inputPointsReward = ""
                inputIsWarrantyClaim = false
                showAddDialog = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .testTag("add_repair_fab"),
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(Icons.Default.Add, contentDescription = "Tambah Servis Baru")
        }

        if (showRollbackAuthDialog) {
            RollbackAdminAuthDialog(
                viewModel = viewModel,
                onSuccess = {
                    inputStatus = pendingRollbackStatus
                    showRollbackAuthDialog = false
                },
                onDismiss = {
                    showRollbackAuthDialog = false
                }
            )
        }

        // Dialog for Add/Edit Repair (Full Screen Page)
        if (showAddDialog) {
            BackHandler {
                inputDealTotal = ""
                isQuickServiceFeeManual = false
                showAddDialog = false
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                        Text(
                            text = if (editRepairId == 0) "Terima Servis" else "Edit Detail Servis",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        // Prominent Type Selector right at the top (Only when adding a new repair record)
                        if (editRepairId == 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RadiusMedium)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (isQuickService) {
                                            isQuickService = false
                                            inputDealTotal = ""
                                            isQuickServiceFeeManual = false
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reguler_service_btn"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (!isQuickService) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        contentColor = if (!isQuickService) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RadiusMedium,
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CalendarToday,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text("Servis Reguler", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                
                                Button(
                                    onClick = {
                                        if (!isQuickService) {
                                            isQuickService = true
                                            inputDealTotal = ""
                                            isQuickServiceFeeManual = false
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("quick_service_toggle_btn"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isQuickService) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        contentColor = if (isQuickService) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RadiusMedium,
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text("Servis Kilat (Quick)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Section 1: Data Pelanggan
                            FormSectionCard(
                                title = "Data Pelanggan",
                                icon = Icons.Default.Person,
                                collapsible = false
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Pilih / Cari Pelanggan (Opsional)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = if (inputCustomerId <= 0 && customerSearchQuery.isBlank()) "Umum (Tanpa Data Pelanggan)" else customerSearchQuery,
                                            onValueChange = { },
                                            readOnly = true,
                                            placeholder = { Text("Umum (Tanpa Data Pelanggan)") },
                                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                                            trailingIcon = {
                                                if (inputCustomerId > 0 || customerSearchQuery.isNotBlank()) {
                                                    IconButton(
                                                        onClick = {
                                                            inputCustomerId = 0
                                                            customerSearchQuery = ""
                                                            isNewCustomer = false
                                                            newCustomerPhone = ""
                                                        },
                                                        modifier = Modifier.testTag("clear_customer_btn")
                                                    ) {
                                                        Icon(Icons.Default.Clear, contentDescription = "Jadikan Pelanggan Umum")
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RadiusMedium,
                                            textStyle = LocalTextStyle.current.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = if (inputCustomerId <= 0 && customerSearchQuery.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                            )
                                        )
                                        
                                        BentoButton(
                                            onClick = { showCustomerSelectDialog = true },
                                            text = "Pilih/Cari",
                                            modifier = Modifier.testTag("choose_customer_btn")
                                        )
                                    }
                                    
                                    if (inputCustomerId > 0) {
                                        val matched = customers.find { it.id == inputCustomerId }
                                        if (matched != null) {
                                            Text(
                                                text = if (matched.phone.isNotBlank()) {
                                                    "Pelanggan Terdaftar: ${matched.phone}"
                                                } else {
                                                    "Pelanggan Terdaftar (Tanpa No. HP)"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Transaksi ini akan dicatat sebagai pelanggan Umum.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Section 2: Perangkat & Servis
                            FormSectionCard(
                                title = "Perangkat & Servis",
                                icon = Icons.Default.Build,
                                collapsible = false
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Device Model
                                    OutlinedTextField(
                                        value = inputDeviceModel,
                                        onValueChange = { inputDeviceModel = it },
                                        label = { Text("Model HP (Contoh: iPhone 11 Pro)") },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RadiusMedium
                                    )

                                    val filteredDevices = remember(inputDeviceModel, repairs) {
                                        val suggestions = repairs.map { it.deviceModel }.distinct().filter { it.isNotBlank() }
                                        val finalSuggestions = if (suggestions.isEmpty()) {
                                            listOf(
                                                "iPhone 11", "iPhone 12", "iPhone 13", "iPhone 14 Pro", "iPhone 15 Pro",
                                                "Samsung Galaxy S22", "Samsung Galaxy S23", "Samsung Galaxy A54",
                                                "Oppo Reno 8", "Oppo Reno 10", "Oppo A57", "Oppo A17",
                                                "Xiaomi Redmi Note 12", "Xiaomi Redmi Note 11", "Xiaomi Poco X5",
                                                "Vivo Y22", "Vivo Y35", "Vivo V27", "Infinix Hot 30"
                                            )
                                        } else suggestions
                                        if (inputDeviceModel.isNotEmpty()) {
                                            finalSuggestions.filter {
                                                it.contains(inputDeviceModel, ignoreCase = true) &&
                                                    !it.equals(inputDeviceModel, ignoreCase = true)
                                            }.take(5)
                                        } else {
                                            finalSuggestions.take(4)
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(vertical = 4.dp)
                                    ) {
                                        filteredDevices.forEach { dev ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RadiusSmall)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RadiusSmall)
                                                    .clickable { inputDeviceModel = dev }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(dev, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    // Damage Description
                                    OutlinedTextField(
                                        value = inputDamage,
                                        onValueChange = { inputDamage = it },
                                        label = { Text("Deskripsi Kerusakan") },
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 3,
                                        shape = RadiusMedium
                                    )

                                    val filteredDamages = remember(inputDamage, repairs) {
                                        val suggestions = repairs.map { it.damageDescription }.distinct().filter { it.isNotBlank() }
                                        val finalSuggestions = if (suggestions.isEmpty()) {
                                            listOf(
                                                "Layar Pecah / LCD Blank",
                                                "Baterai Drop / Kembung",
                                                "Konektor Charger Rusak",
                                                "Mati Total (Matot)",
                                                "Kena Air / Korosi",
                                                "Kamera Blur / Mati",
                                                "Speaker Sember / Mati",
                                                "Mic Tidak Berfungsi",
                                                "Tombol Power Keras",
                                                "Stuck Logo / Bootloop"
                                            )
                                        } else suggestions
                                        if (inputDamage.isNotEmpty()) {
                                            finalSuggestions.filter {
                                                it.contains(inputDamage, ignoreCase = true) &&
                                                    !it.equals(inputDamage, ignoreCase = true)
                                            }.take(5)
                                        } else {
                                            finalSuggestions.take(4)
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(vertical = 4.dp)
                                    ) {
                                        filteredDamages.forEach { dmg ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RadiusSmall)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RadiusSmall)
                                                    .clickable { inputDamage = dmg }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(dmg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                                    // Collapsible "+ Detail tambahan" (default collapsed)
                                    val deviceDetailSummary = remember(
                                        inputSerialImei,
                                        inputJenisServis,
                                        inputJenisServisIsOther,
                                        inputNotes
                                    ) {
                                        val parts = mutableListOf<String>()
                                        if (inputSerialImei.isNotBlank()) parts.add("IMEI: ${inputSerialImei.trim()}")
                                        val jenis = inputJenisServis.trim()
                                        if (jenis.isNotBlank()) {
                                            parts.add(jenis)
                                        } else if (inputJenisServisIsOther) {
                                            parts.add("Lainnya")
                                        }
                                        if (inputNotes.isNotBlank()) parts.add(inputNotes.trim())
                                        parts.joinToString(" • ")
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RadiusMedium)
                                            .clickable { isDeviceDetailsExpanded = !isDeviceDetailsExpanded }
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                            .testTag("toggle_device_details"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = if (isDeviceDetailsExpanded) "Detail tambahan" else "+ Detail tambahan",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (!isDeviceDetailsExpanded && deviceDetailSummary.isNotBlank()) {
                                                Text(
                                                    text = deviceDetailSummary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.testTag("device_details_summary")
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = if (isDeviceDetailsExpanded) "Tutup detail tambahan" else "Buka detail tambahan",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.rotate(if (isDeviceDetailsExpanded) 180f else 0f)
                                        )
                                    }

                                    if (isDeviceDetailsExpanded) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            // IMEI / Serial Number
                                            OutlinedTextField(
                                                value = inputSerialImei,
                                                onValueChange = { inputSerialImei = it },
                                                label = { Text("IMEI / Nomor Seri (Opsional)") },
                                                singleLine = true,
                                                shape = RadiusMedium,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("input_repair_serial_imei")
                                            )

                                            // Dropdown Jenis Servis (semua peran dapat memilih; poin hanya terlihat oleh Admin)
                                            var showJenisDropdown by remember { mutableStateOf(false) }
                                            val selectedJenisLabel = when {
                                                inputJenisServisIsOther -> "Lainnya"
                                                inputJenisServis.isNotBlank() -> {
                                                    val matched = activePointCatalogs.firstOrNull {
                                                        it.jenisServis.trim().equals(inputJenisServis.trim(), ignoreCase = true)
                                                    }
                                                    if (matched != null && isUserAdmin) {
                                                        "${matched.jenisServis} (${matched.poin} pt)"
                                                    } else {
                                                        inputJenisServis
                                                    }
                                                }
                                                else -> "Lainnya / Belum ditentukan"
                                            }
                                            ExposedDropdownMenuBox(
                                                expanded = showJenisDropdown,
                                                onExpandedChange = { showJenisDropdown = !showJenisDropdown }
                                            ) {
                                                OutlinedTextField(
                                                    value = selectedJenisLabel,
                                                    onValueChange = {},
                                                    readOnly = true,
                                                    label = { Text("Jenis servis") },
                                                    trailingIcon = {
                                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = showJenisDropdown)
                                                    },
                                                    singleLine = true,
                                                    shape = RadiusMedium,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .menuAnchor()
                                                        .testTag("dropdown_repair_jenis_servis")
                                                )
                                                ExposedDropdownMenu(
                                                    expanded = showJenisDropdown,
                                                    onDismissRequest = { showJenisDropdown = false }
                                                ) {
                                                    activePointCatalogs.forEach { cat ->
                                                        val itemText = if (isUserAdmin) {
                                                            "${cat.jenisServis} (${cat.poin} pt)"
                                                        } else {
                                                            cat.jenisServis
                                                        }
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    text = itemText,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            },
                                                            onClick = {
                                                                inputJenisServis = cat.jenisServis
                                                                inputJenisServisIsOther = false
                                                                showJenisDropdown = false
                                                            }
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text("Lainnya") },
                                                        onClick = {
                                                            if (!inputJenisServisIsOther) {
                                                                inputJenisServis = ""
                                                            }
                                                            inputJenisServisIsOther = true
                                                            showJenisDropdown = false
                                                        }
                                                    )
                                                }
                                            }
                                            if (inputJenisServisIsOther) {
                                                OutlinedTextField(
                                                    value = inputJenisServis,
                                                    onValueChange = { inputJenisServis = it },
                                                    label = { Text("Nama jenis servis (opsional)") },
                                                    placeholder = { Text("Contoh: Ganti Konektor Charger") },
                                                    singleLine = true,
                                                    shape = RadiusMedium,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("input_repair_jenis_servis_custom")
                                                )
                                            }

                                            // Additional Notes
                                            OutlinedTextField(
                                                value = inputNotes,
                                                onValueChange = { inputNotes = it },
                                                label = { Text("Catatan Tambahan (Kondisi Fisik, dsb)") },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RadiusMedium
                                            )
                                        }
                                    }
                                }
                            }

                            // Section 3: Sparepart & Biaya
                            FormSectionCard(
                                title = "Sparepart & Biaya",
                                icon = Icons.Default.Calculate,
                                collapsible = false
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    // Spare parts checklist
                                    Text("Sparepart Terpakai", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)

                                    if (selectedPartsList.isEmpty() && selectedExternalPartsList.isEmpty()) {
                                        Text("Belum ada sparepart yang ditambahkan.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 4.dp))
                                    } else {
                                        selectedPartsList.forEach { (part, qty) ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RadiusSmall)
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                    Text(part.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("Stok: ${part.stock} | ${viewModel.formatCurrency(part.sellPrice)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(onClick = {
                                                        val idx = selectedPartsList.indexOfFirst { it.first.id == part.id }
                                                        if (idx != -1) {
                                                            val curQty = selectedPartsList[idx].second
                                                            if (curQty > 1) {
                                                                selectedPartsList[idx] = part to (curQty - 1)
                                                            } else {
                                                                selectedPartsList.removeAt(idx)
                                                            }
                                                        }
                                                    }) {
                                                        Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    }
                                                    Text("$qty", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                                                    IconButton(onClick = {
                                                        val idx = selectedPartsList.indexOfFirst { it.first.id == part.id }
                                                        if (idx != -1) {
                                                            val curQty = selectedPartsList[idx].second
                                                            if (curQty < part.stock) {
                                                                selectedPartsList[idx] = part to (curQty + 1)
                                                            }
                                                        }
                                                    }) {
                                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    }
                                                    IconButton(onClick = {
                                                        selectedPartsList.removeAll { it.first.id == part.id }
                                                    }) {
                                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }

                                        selectedExternalPartsList.forEachIndexed { idx, extPart ->
                                            ExternalPartRowCard(
                                                extPart = extPart,
                                                viewModel = viewModel,
                                                onEdit = {
                                                    editingExternalPartIndex = idx
                                                    showExternalPartDialog = true
                                                },
                                                onDecrement = {
                                                    if (extPart.qty > 1) {
                                                        selectedExternalPartsList[idx] = extPart.copy(qty = extPart.qty - 1)
                                                    } else {
                                                        selectedExternalPartsList.removeAt(idx)
                                                    }
                                                },
                                                onIncrement = {
                                                    selectedExternalPartsList[idx] = extPart.copy(qty = extPart.qty + 1)
                                                },
                                                onDelete = {
                                                    selectedExternalPartsList.removeAt(idx)
                                                }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Button(
                                        onClick = { showSparePartSelectorDialog = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("add_part_from_list_btn"),
                                        shape = RadiusMedium,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.List,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text("Pilih Sparepart dari List (Kasir)", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            editingExternalPartIndex = null
                                            showExternalPartDialog = true
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("add_external_part_btn"),
                                        shape = RadiusMedium
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AddShoppingCart,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text("Tambah Sparepart dari Toko Lain", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                                    // Estimasi Biaya Total (only shown when adding new ticket and NOT Quick Service)
                                    if (editRepairId == 0 && !isQuickService) {
                                        OutlinedTextField(
                                            value = inputEstimatedCost,
                                            onValueChange = { inputEstimatedCost = filterMoneyDigits(it) },
                                            label = { Text("Estimasi Biaya Total (Rp)") },
                                            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            visualTransformation = ThousandsVisualTransformation.Default,
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RadiusMedium
                                        )
                                    }

                                    // Harga Total (Deal) for Edit mode, or Biaya Final (Rp) for new Quick Service
                                    if (showDealTotalField) {
                                        val dealLabel = if (editRepairId != 0) "Harga Total (Deal)" else "Biaya Final (Rp)"
                                        val autoQuickFinalText = if (isNewQuickService && isQuickServiceFeeManual && inputDealTotal.isBlank()) {
                                            val autoFinal = (inputServiceFee.toDoubleOrNull() ?: 0.0) + editNonServiceTotal
                                            "Biaya Final otomatis: ${viewModel.formatCurrency(autoFinal)}"
                                        } else {
                                            null
                                        }
                                        OutlinedTextField(
                                            value = inputDealTotal,
                                            onValueChange = { raw ->
                                                val digits = filterMoneyDigits(raw)
                                                inputDealTotal = digits
                                                isQuickServiceFeeManual = false
                                                if (digits.isNotBlank()) {
                                                    val dealVal = digits.toDoubleOrNull() ?: 0.0
                                                    inputServiceFee = (dealVal - editNonServiceTotal).toLong().coerceAtLeast(0L).toString()
                                                }
                                            },
                                            label = { Text(dealLabel) },
                                            leadingIcon = { Icon(Icons.Default.Calculate, contentDescription = null) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            visualTransformation = ThousandsVisualTransformation.Default,
                                            singleLine = true,
                                            isError = isDealTotalInvalid,
                                            supportingText = when {
                                                editDealErrorMessage != null -> {
                                                    {
                                                        Text(
                                                            text = editDealErrorMessage,
                                                            color = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.testTag("repair_deal_total_error_text")
                                                        )
                                                    }
                                                }
                                                autoQuickFinalText != null -> {
                                                    {
                                                        Text(
                                                            text = autoQuickFinalText,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.testTag("quick_service_auto_final_text")
                                                        )
                                                    }
                                                }
                                                else -> null
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("input_repair_deal_total"),
                                            shape = RadiusMedium
                                        )
                                    }

                                    // Biaya Jasa Servis
                                    OutlinedTextField(
                                        value = inputServiceFee,
                                        onValueChange = { raw ->
                                            inputServiceFee = filterMoneyDigits(raw)
                                            if (inputDealTotal.isNotEmpty()) inputDealTotal = ""
                                            if (isNewQuickService) isQuickServiceFeeManual = true
                                        },
                                        label = { Text("Biaya Jasa Servis (Rp)") },
                                        leadingIcon = { Icon(Icons.Default.Build, contentDescription = null) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        visualTransformation = ThousandsVisualTransformation.Default,
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("input_repair_service_fee"),
                                        shape = RadiusMedium
                                    )

                                    // DP (only shown when NOT Quick Service)
                                    if (!isQuickService) {
                                        OutlinedTextField(
                                            value = inputDownPayment,
                                            onValueChange = { raw ->
                                                inputDownPayment = filterMoneyDigits(raw)
                                            },
                                            label = { Text("DP / Down Payment jika ada (Rp)") },
                                            leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            visualTransformation = ThousandsVisualTransformation.Default,
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("input_repair_down_payment"),
                                            shape = RadiusMedium
                                        )
                                    }

                                    // Rincian Biaya summary box (hidden if Total == 0)
                                    val summaryPartsTotal = selectedPartsList.sumOf { (part, qty) -> part.sellPrice * qty } +
                                        selectedExternalPartsList.sumOf { ext -> ext.sellPrice * ext.qty }
                                    val summaryServiceFee = inputServiceFee.toDoubleOrNull() ?: 0.0
                                    val summaryGrandTotal = summaryPartsTotal + summaryServiceFee
                                    val summaryDp = if (!isQuickService) (inputDownPayment.toDoubleOrNull() ?: 0.0) else 0.0
                                    if (summaryGrandTotal > 0.0) {
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("repair_cost_breakdown_box"),
                                            shape = RadiusMedium,
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "Rincian Biaya",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "Sparepart",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = viewModel.formatCurrency(summaryPartsTotal),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "Jasa",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = viewModel.formatCurrency(summaryServiceFee),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "Total",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = viewModel.formatCurrency(summaryGrandTotal),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.testTag("repair_cost_breakdown_total")
                                                    )
                                                }
                                                if (!isQuickService && summaryDp > 0.0) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = "DP",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        Text(
                                                            text = "- ${viewModel.formatCurrency(summaryDp)}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                    if (summaryDp > summaryGrandTotal) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Text(
                                                                text = "Kelebihan DP",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.error
                                                            )
                                                            Text(
                                                                text = viewModel.formatCurrency(summaryDp - summaryGrandTotal),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.error,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                modifier = Modifier.testTag("repair_cost_breakdown_overpaid_dp")
                                                            )
                                                        }
                                                    } else {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Text(
                                                                text = "Sisa bayar",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = viewModel.formatCurrency(summaryGrandTotal - summaryDp),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                modifier = Modifier.testTag("repair_cost_breakdown_remaining")
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Section 4: Status & Jadwal (hidden when empty, i.e., new Quick Service)
                            val showStatusScheduleCard = editRepairId != 0 || !isQuickService
                            if (showStatusScheduleCard) {
                                FormSectionCard(
                                    title = "Status & Jadwal",
                                    icon = Icons.Default.DateRange,
                                    collapsible = false
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        // Status Selector (only if editing existing)
                                        if (editRepairId != 0) {
                                            Text("Status Perbaikan", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                            var expandedStatus by remember { mutableStateOf(false) }
                                            Box {
                                                BentoButton(
                                                    onClick = { expandedStatus = true },
                                                    text = inputStatus.label,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                DropdownMenu(expanded = expandedStatus, onDismissRequest = { expandedStatus = false }) {
                                                    statuses.filter { it != RepairStatus.DIAMBIL }.forEach { s ->
                                                        DropdownMenuItem(
                                                            text = { Text(s.label) },
                                                            onClick = {
                                                                val originalIdx = statuses.indexOf(originalStatus)
                                                                val newIdx = statuses.indexOf(s)
                                                                val isRollback = newIdx < originalIdx && originalIdx >= 0
                                                                val adminLogged = viewModel.currentUser.value?.role == "Admin"

                                                                if (isRollback && !adminLogged) {
                                                                    pendingRollbackStatus = s
                                                                    showRollbackAuthDialog = true
                                                                } else {
                                                                    inputStatus = s
                                                                }
                                                                expandedStatus = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                            if (inputStatus == RepairStatus.MENUNGGU_SPAREPART) {
                                                OutlinedTextField(
                                                    value = inputWaitingPartName,
                                                    onValueChange = { inputWaitingPartName = it },
                                                    label = { Text("Nama Sparepart (Wajib)") },
                                                    placeholder = { Text("Contoh: LCD Redmi Note 11") },
                                                    isError = inputWaitingPartName.isBlank(),
                                                    supportingText = {
                                                        if (inputWaitingPartName.isBlank()) {
                                                            Text("Wajib diisi saat status Menunggu Sparepart")
                                                        }
                                                    },
                                                    singleLine = true,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("input_waiting_part_name"),
                                                    shape = RadiusMedium
                                                )
                                            }
                                        }

                                        // Estimasi Tanggal & Jam Selesai (only shown when NOT Quick Service)
                                        if (!isQuickService) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedTextField(
                                                    value = inputEstimatedCompletionTime,
                                                    onValueChange = { inputEstimatedCompletionTime = it },
                                                    label = { Text("Estimasi Tanggal & Jam Selesai") },
                                                    leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                                                    placeholder = { Text("Contoh: Besok Jam 17:00 atau dd/MM/yyyy HH:mm") },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RadiusMedium,
                                                    trailingIcon = {
                                                        if (inputEstimatedCompletionTime.isNotEmpty()) {
                                                            IconButton(onClick = { inputEstimatedCompletionTime = "" }) {
                                                                Icon(Icons.Default.Clear, contentDescription = "Bersihkan")
                                                            }
                                                        }
                                                    }
                                                )

                                                // Preset chips for quick setup
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    val sdf = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")) }

                                                    // "+3 Jam" chip
                                                    val threeHoursVal = remember {
                                                        val c = Calendar.getInstance()
                                                        c.add(Calendar.HOUR_OF_DAY, 3)
                                                        sdf.format(c.time)
                                                    }
                                                    AssistChip(
                                                        onClick = { inputEstimatedCompletionTime = "+3 Jam ($threeHoursVal)" },
                                                        label = { Text("+3 Jam", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    )

                                                    // "Besok Sore" chip
                                                    val tomorrowVal = remember {
                                                        val c = Calendar.getInstance()
                                                        c.add(Calendar.DAY_OF_YEAR, 1)
                                                        c.set(Calendar.HOUR_OF_DAY, 17)
                                                        c.set(Calendar.MINUTE, 0)
                                                        sdf.format(c.time)
                                                    }
                                                    AssistChip(
                                                        onClick = { inputEstimatedCompletionTime = "Besok Sore ($tomorrowVal)" },
                                                        label = { Text("Besok", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    )

                                                    // "3 Hari" chip
                                                    val threeDaysVal = remember {
                                                        val c = Calendar.getInstance()
                                                        c.add(Calendar.DAY_OF_YEAR, 3)
                                                        c.set(Calendar.HOUR_OF_DAY, 17)
                                                        c.set(Calendar.MINUTE, 0)
                                                        sdf.format(c.time)
                                                    }
                                                    AssistChip(
                                                        onClick = { inputEstimatedCompletionTime = "3 Hari ($threeDaysVal)" },
                                                        label = { Text("3 Hari", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Section 5: Teknisi & Poin (collapsible: collapsed for new ticket, expanded on Edit)
                            val techPointsSubtitle = remember(
                                inputTechnicianName,
                                inputDifficulty,
                                inputPointsReward,
                                inputIsWarrantyClaim,
                                isUserAdmin
                            ) {
                                val techText = inputTechnicianName.trim().ifBlank { "Belum dipilih" }
                                val diffText = inputDifficulty.ifBlank { "Sedang" }
                                if (isUserAdmin) {
                                    val pts = if (inputIsWarrantyClaim) 0 else (inputPointsReward.toIntOrNull() ?: 0)
                                    "$techText • $diffText • $pts pt"
                                } else {
                                    "$techText • $diffText"
                                }
                            }
                            FormSectionCard(
                                title = "Teknisi & Poin",
                                icon = Icons.Default.Engineering,
                                collapsible = true,
                                expanded = isTechPointsExpanded,
                                onExpandedChange = { isTechPointsExpanded = it },
                                subtitle = techPointsSubtitle,
                                headerTestTag = "toggle_tech_points_section"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    // Pilihan Teknisi / Dikerjakan oleh
                                    var showWorkerDropdown by remember { mutableStateOf(false) }
                                    val workerSuggestions = remember(technicians, appUsers) {
                                        EmployeePayrollCalculator.eligibleRepairWorkers(technicians, appUsers)
                                    }
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(
                                            value = inputTechnicianName,
                                            onValueChange = { typed ->
                                                inputTechnicianName = typed
                                                inputTechnicianId = workerSuggestions.firstOrNull { (_, name) ->
                                                    name.equals(typed.trim(), ignoreCase = true)
                                                }?.first ?: technicians.firstOrNull {
                                                    EmployeePayrollCalculator.isFullModeTechnician(it, appUsers) &&
                                                        it.name.equals(typed.trim(), ignoreCase = true)
                                                }?.id
                                            },
                                            label = { Text("Dikerjakan oleh (Opsional)") },
                                            placeholder = { Text("Pilih atau ketik nama teknisi") },
                                            leadingIcon = { Icon(Icons.Default.Engineering, contentDescription = null) },
                                            trailingIcon = {
                                                if (workerSuggestions.isNotEmpty() || inputTechnicianName.isNotEmpty()) {
                                                    IconButton(
                                                        onClick = { showWorkerDropdown = !showWorkerDropdown },
                                                        modifier = Modifier.testTag("btn_form_pick_worker")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.ArrowDropDown,
                                                            contentDescription = "Pilih pengerja servis"
                                                        )
                                                    }
                                                }
                                            },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("input_repair_worker"),
                                            shape = RadiusMedium
                                        )
                                        DropdownMenu(
                                            expanded = showWorkerDropdown,
                                            onDismissRequest = { showWorkerDropdown = false }
                                        ) {
                                            if (inputTechnicianName.isNotEmpty()) {
                                                DropdownMenuItem(
                                                    text = { Text("Kosongkan (Belum ditentukan)", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                                    onClick = {
                                                        inputTechnicianId = null
                                                        inputTechnicianName = ""
                                                        showWorkerDropdown = false
                                                    }
                                                )
                                            }
                                            workerSuggestions.forEach { (techId, workerName) ->
                                                DropdownMenuItem(
                                                    text = { Text(workerName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    onClick = {
                                                        inputTechnicianId = techId
                                                        inputTechnicianName = workerName
                                                        showWorkerDropdown = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    // Tingkat Kesulitan
                                    Text(
                                        text = if (isUserAdmin) "Tingkat Kesulitan & Poin Teknisi" else "Tingkat Kesulitan Servis",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    val difficultyOptions = listOf("Rendah", "Sedang", "Tinggi")
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        difficultyOptions.forEach { level ->
                                            val isSelected = inputDifficulty.equals(level, ignoreCase = true)
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { inputDifficulty = level },
                                                label = {
                                                    Text(
                                                        text = level,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("chip_difficulty_${level.lowercase()}")
                                            )
                                        }
                                    }

                                    if (isUserAdmin) {
                                        OutlinedTextField(
                                            value = inputPointsReward,
                                            onValueChange = { raw ->
                                                inputPointsReward = raw.filter { it.isDigit() }
                                            },
                                            label = { Text("Poin Servis (Khusus Admin)") },
                                            placeholder = { Text("Default 0 • isi untuk menetapkan poin") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            enabled = !inputIsWarrantyClaim,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("input_repair_manual_points"),
                                            shape = RadiusMedium
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RadiusMedium)
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                            .clickable { inputIsWarrantyClaim = !inputIsWarrantyClaim }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = "Klaim Garansi (0 Poin)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Servis klaim garansi tidak memberikan poin teknisi",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Switch(
                                            checked = inputIsWarrantyClaim,
                                            onCheckedChange = { inputIsWarrantyClaim = it },
                                            modifier = Modifier.testTag("switch_repair_warranty_claim")
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Dialog controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = {
                                inputDealTotal = ""
                                isQuickServiceFeeManual = false
                                showAddDialog = false
                            }) {
                                Text("Batal")
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BentoButton(
                                    modifier = Modifier.testTag("save_repair_btn"),
                                    text = if (isQuickService) "Bayar" else "Simpan",
                                    enabled = !isDealTotalInvalid,
                                    onClick = {
                                        if (isDealTotalInvalid) return@BentoButton
                                        if (inputDeviceModel.isBlank() || inputDamage.isBlank()) {
                                            Toast.makeText(context, "Model HP dan keluhan kerusakan wajib diisi!", Toast.LENGTH_SHORT).show()
                                            return@BentoButton
                                        }
                                        val nextRepairStatus = if (editRepairId == 0) {
                                            if (isQuickService) RepairStatus.SELESAI else RepairStatus.ANTRI
                                        } else {
                                            inputStatus
                                        }
                                        if (nextRepairStatus == RepairStatus.MENUNGGU_SPAREPART && inputWaitingPartName.trim().isEmpty()) {
                                            Toast.makeText(context, "Nama sparepart wajib diisi saat status Menunggu Sparepart!", Toast.LENGTH_SHORT).show()
                                            return@BentoButton
                                        }

                                        fun executeAddOrEditSave(
                                            overrideTechId: Int? = null,
                                            overrideTechName: String? = null
                                        ) {
                                            coroutineScope.launch {
                                                val trimmedQueryName = customerSearchQuery.trim()
                                                val finalCustomerId: Int? = if (isNewCustomer && trimmedQueryName.isNotEmpty()) {
                                                    viewModel.insertCustomerAndGetId(
                                                        name = trimmedQueryName,
                                                        phone = newCustomerPhone.trim()
                                                    )
                                                } else {
                                                    inputCustomerId.takeIf { it > 0 }
                                                }

                                                val finalServiceFee = inputServiceFee.toDoubleOrNull() ?: 0.0

                                                val partsArray = JSONArray()
                                                var partsSum = 0.0
                                                selectedPartsList.forEach { (part, qty) ->
                                                    val obj = JSONObject()
                                                    obj.put("partId", part.id)
                                                    obj.put("name", part.name)
                                                    obj.put("qty", qty)
                                                    obj.put("sellPrice", part.sellPrice)
                                                    obj.put("costPrice", part.costPrice)
                                                    partsArray.put(obj)
                                                    partsSum += (part.sellPrice * qty)
                                                }
                                                selectedExternalPartsList.forEach { extPart ->
                                                    val obj = JSONObject()
                                                    obj.put("partId", 0)
                                                    obj.put("name", "${extPart.name} (Toko Lain)")
                                                    obj.put("qty", extPart.qty)
                                                    obj.put("sellPrice", extPart.sellPrice)
                                                    obj.put("costPrice", extPart.costPrice)
                                                    obj.put("isExternal", true)
                                                    partsArray.put(obj)
                                                    partsSum += (extPart.sellPrice * extPart.qty)
                                                }

                                                val totalCost = finalServiceFee + partsSum
                                                val selectedCustomerObj = finalCustomerId?.let { id -> customers.find { it.id == id } }
                                                val finalCustomerName = selectedCustomerObj?.name
                                                    ?: trimmedQueryName.ifBlank { "Umum" }
                                                val finalCustomerPhone = selectedCustomerObj?.phone
                                                    ?: newCustomerPhone.trim()

                                                val currentLoggedUser = viewModel.currentUser.value?.name ?: "System"
                                                val trimmedWorker = (overrideTechName ?: inputTechnicianName).trim()
                                                val resolvedTechName = trimmedWorker.ifBlank { null }
                                                val resolvedTechId = overrideTechId ?: resolvedTechName?.let { name ->
                                                    inputTechnicianId ?: technicians.firstOrNull {
                                                        it.name.equals(name, ignoreCase = true)
                                                    }?.id
                                                }
                                                val existingRepairForSave = if (editRepairId != 0) repairs.firstOrNull { it.id == editRepairId } else null
                                                val resolvedFormPointsReward = if (isUserAdmin) {
                                                    inputPointsReward.toIntOrNull()?.takeIf { it > 0 }
                                                } else {
                                                    existingRepairForSave?.pointsReward
                                                }
                                                val resolvedEstimatedCost = if (editRepairId != 0) {
                                                    if (!isQuickService && inputDealTotal.isNotBlank()) {
                                                        inputDealTotal.toDoubleOrNull()
                                                    } else {
                                                        existingRepairForSave?.estimatedCost
                                                    }
                                                } else {
                                                    inputEstimatedCost.toDoubleOrNull()
                                                }
                                                val resolvedExplicitFinalPrice = if (showDealTotalField && inputDealTotal.isNotBlank()) {
                                                    inputDealTotal.toDoubleOrNull()?.takeIf { it > 0.0 }
                                                } else {
                                                    null
                                                }
                                                try {
                                                    val newRepair = viewModel.saveRepairRecordAndGet(
                                                        id = editRepairId,
                                                        customerId = finalCustomerId,
                                                        customerName = finalCustomerName,
                                                        customerPhone = finalCustomerPhone,
                                                        deviceModel = inputDeviceModel,
                                                        serialOrImei = inputSerialImei,
                                                        damageDescription = inputDamage,
                                                        status = nextRepairStatus,
                                                        technicianId = resolvedTechId,
                                                        technicianName = resolvedTechName,
                                                        serviceFee = finalServiceFee,
                                                        usedPartsJson = partsArray.toString(),
                                                        totalPrice = totalCost,
                                                        difficulty = inputDifficulty,
                                                        notes = inputNotes,
                                                        estimatedCost = resolvedEstimatedCost,
                                                        downPayment = inputDownPayment.toDoubleOrNull(),
                                                        estimatedCompletionTime = inputEstimatedCompletionTime,
                                                        createdByUser = currentLoggedUser,
                                                        pointsReward = resolvedFormPointsReward,
                                                        isWarrantyClaim = inputIsWarrantyClaim,
                                                        clearPointsReward = isUserAdmin && (editRepairId != 0),
                                                        jenisServis = inputJenisServis.trim().takeIf { it.isNotBlank() },
                                                        clearJenisServis = true,
                                                        finalPrice = resolvedExplicitFinalPrice,
                                                        waitingPartName = if (nextRepairStatus == RepairStatus.MENUNGGU_SPAREPART) inputWaitingPartName.trim() else "",
                                                        statusActor = currentLoggedUser
                                                    )
                                                    if (editRepairId == 0 && isQuickService) {
                                                        onCheckoutRepair(newRepair)
                                                    }
                                                    inputDealTotal = ""
                                                    inputWaitingPartName = ""
                                                    isQuickServiceFeeManual = false
                                                    showAddDialog = false
                                                } catch (e: IllegalArgumentException) {
                                                    Toast.makeText(
                                                        context,
                                                        e.message ?: "Data tidak lengkap.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                } catch (e: IllegalStateException) {
                                                    Toast.makeText(
                                                        context,
                                                        e.message ?: "Tiket sudah dikunci.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }

                                        if (RepairListHelper.requiresTechnicianForStatus(
                                                status = nextRepairStatus,
                                                technicianId = inputTechnicianId,
                                                technicianName = inputTechnicianName.trim()
                                            )
                                        ) {
                                            pendingSelesaiTechPicker = PendingSelesaiTechPicker(
                                                subtitle = if (isQuickService) {
                                                    "Servis Kilat berstatus Selesai wajib memilih teknisi yang mengerjakan:"
                                                } else {
                                                    "Status Selesai wajib memiliki teknisi. Pilih teknisi untuk ${inputDeviceModel.trim()}:"
                                                },
                                                onConfirm = { pickedId, pickedName ->
                                                    inputTechnicianId = pickedId
                                                    inputTechnicianName = pickedName
                                                    executeAddOrEditSave(
                                                        overrideTechId = pickedId,
                                                        overrideTechName = pickedName
                                                    )
                                                }
                                            )
                                            return@BentoButton
                                        }

                                        executeAddOrEditSave()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        
        if (showCustomerSelectDialog) {
            CustomerSelectionDialog(
                viewModel = viewModel,
                onSelect = { cust ->
                    inputCustomerId = cust.id
                    customerSearchQuery = cust.name
                    isNewCustomer = false
                    showCustomerSelectDialog = false
                },
                onAddNewCustomer = { name, phone ->
                    coroutineScope.launch {
                        val id = viewModel.insertCustomerAndGetId(name, phone)
                        inputCustomerId = id
                        customerSearchQuery = name
                        isNewCustomer = false
                        showCustomerSelectDialog = false
                    }
                },
                onSelectGeneral = {
                    inputCustomerId = 0
                    customerSearchQuery = ""
                    isNewCustomer = false
                    newCustomerPhone = ""
                    showCustomerSelectDialog = false
                },
                onDismiss = { showCustomerSelectDialog = false }
            )
        }

        if (showSparePartSelectorDialog) {
            SparePartSelectionDialog(
                viewModel = viewModel,
                onSelect = { part ->
                    val existingIdx = selectedPartsList.indexOfFirst { it.first.id == part.id }
                    if (existingIdx != -1) {
                        val curQty = selectedPartsList[existingIdx].second
                        if (curQty < part.stock) {
                            selectedPartsList[existingIdx] = part to (curQty + 1)
                        }
                    } else {
                        selectedPartsList.add(part to 1)
                    }
                    showSparePartSelectorDialog = false
                },
                onDismiss = { showSparePartSelectorDialog = false }
            )
        }

        if (showExternalPartDialog) {
            val initialExtPart = editingExternalPartIndex?.let { selectedExternalPartsList.getOrNull(it) }
            ExternalPartInputDialog(
                initialPart = initialExtPart,
                viewModel = viewModel,
                onSave = { extPart ->
                    val editIdx = editingExternalPartIndex
                    if (editIdx != null && editIdx in selectedExternalPartsList.indices) {
                        selectedExternalPartsList[editIdx] = extPart
                    } else {
                        selectedExternalPartsList.add(extPart)
                    }
                    editingExternalPartIndex = null
                    showExternalPartDialog = false
                },
                onDismiss = {
                    editingExternalPartIndex = null
                    showExternalPartDialog = false
                }
            )
        }

        if (showStandardConfirmDialog && activeStatusUpdateRepair != null) {
            val repair = activeStatusUpdateRepair!!
            val nextStatus = repair.status.next ?: RepairStatus.ANTRI
            
            AlertDialog(
                onDismissRequest = { showStandardConfirmDialog = false },
                title = { Text("Konfirmasi Perubahan Status", fontWeight = FontWeight.Bold) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text("Apakah Anda yakin ingin mengubah status HP ${repair.serviceId} (${repair.deviceModel}) dari \"${repair.status.label}\" menjadi \"${nextStatus.label}\"?")
                    }
                },
                confirmButton = {
                    BentoButton(
                        text = "Ya, Ubah",
                        onClick = {
                            if (RepairListHelper.requiresTechnicianForStatus(
                                    status = nextStatus,
                                    technicianId = repair.technicianId,
                                    technicianName = repair.technicianName
                                )
                            ) {
                                showStandardConfirmDialog = false
                                pendingSelesaiTechPicker = PendingSelesaiTechPicker(
                                    subtitle = "Tiket ${repair.serviceId} (${repair.deviceModel}) belum memiliki teknisi. Pilih teknisi yang menyelesaikan unit ini (wajib):",
                                    onConfirm = { pickedId, pickedName ->
                                        viewModel.saveRepairRecord(
                                            id = repair.id,
                                            customerId = repair.customerId,
                                            customerName = repair.customerName,
                                            customerPhone = repair.customerPhone,
                                            deviceModel = repair.deviceModel,
                                            serialOrImei = repair.serialOrImei,
                                            damageDescription = repair.damageDescription,
                                            status = nextStatus,
                                            technicianId = pickedId,
                                            technicianName = pickedName,
                                            serviceFee = repair.serviceFee,
                                            usedPartsJson = repair.usedPartsJson,
                                            totalPrice = repair.totalPrice,
                                            difficulty = repair.difficulty,
                                            notes = repair.notes,
                                            pointsReward = repair.pointsReward,
                                            isWarrantyClaim = repair.isWarrantyClaim
                                        )
                                    }
                                )
                                return@BentoButton
                            }
                            val autoWorkerName = repair.technicianName?.takeIf { it.isNotBlank() }
                                ?: if (nextStatus == RepairStatus.DIKERJAKAN) {
                                    viewModel.currentUser.value?.name?.takeIf { it.isNotBlank() }
                                } else {
                                    null
                                }
                            val resolvedWorkerId = repair.technicianId?.takeIf { it > 0 }
                                ?: autoWorkerName?.let { name ->
                                    technicians.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }?.id
                                }
                            val updatedRepair = repair.copy(
                                status = nextStatus,
                                technicianId = resolvedWorkerId,
                                technicianName = autoWorkerName,
                                updatedAt = System.currentTimeMillis(),
                                completedAt = if (nextStatus == RepairStatus.SELESAI || nextStatus == RepairStatus.DIAMBIL) System.currentTimeMillis() else repair.completedAt
                            )
                            viewModel.saveRepairRecord(
                                id = updatedRepair.id,
                                customerId = updatedRepair.customerId,
                                customerName = updatedRepair.customerName,
                                customerPhone = updatedRepair.customerPhone,
                                deviceModel = updatedRepair.deviceModel,
                                serialOrImei = updatedRepair.serialOrImei,
                                damageDescription = updatedRepair.damageDescription,
                                status = updatedRepair.status,
                                technicianId = updatedRepair.technicianId,
                                technicianName = updatedRepair.technicianName,
                                serviceFee = updatedRepair.serviceFee,
                                usedPartsJson = updatedRepair.usedPartsJson,
                                totalPrice = updatedRepair.totalPrice,
                                difficulty = updatedRepair.difficulty,
                                notes = updatedRepair.notes,
                                pointsReward = updatedRepair.pointsReward,
                                isWarrantyClaim = updatedRepair.isWarrantyClaim
                            )
                            showStandardConfirmDialog = false
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showStandardConfirmDialog = false }) {
                        Text("Batal")
                    }
                }
            )
        }

        pendingSelesaiTechPicker?.let { request ->
            MandatorySelesaiTechnicianDialog(
                subtitle = request.subtitle,
                technicians = technicians,
                users = appUsers,
                onConfirm = { pickedId, pickedName ->
                    pendingSelesaiTechPicker = null
                    request.onConfirm(pickedId, pickedName)
                },
                onDismiss = { pendingSelesaiTechPicker = null }
            )
        }

        if (showDiagnosisDialog && activeStatusUpdateRepair != null) {
            val repair = activeStatusUpdateRepair!!
            val context = LocalContext.current
            
            Dialog(
                onDismissRequest = { showDiagnosisDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Header block
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)) {
                                Text(
                                    text = "Lengkapi Diagnosa & Estimasi",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "HP: ${repair.deviceModel} (ID: ${repair.serviceId})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { showDiagnosisDialog = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Tutup")
                            }
                        }

                        Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))

                        // Form contents in scrollable weight
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = "Lengkapi hasil pemeriksaan sebelum mengirim estimasi biaya ke pelanggan.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            
                            OutlinedTextField(
                                value = diagNotes,
                                onValueChange = { diagNotes = it },
                                label = { Text("Hasil Diagnosa / Keluhan Detail") },
                                placeholder = { Text("Contoh: IC Power rusak, perlu ganti PMIC") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusMedium
                            )
                            
                            OutlinedTextField(
                                value = diagServiceFee,
                                onValueChange = { diagServiceFee = filterMoneyDigits(it) },
                                label = { Text("Biaya Jasa Servis (Rp)") },
                                placeholder = { Text("Contoh: 100.000") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                visualTransformation = ThousandsVisualTransformation.Default,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusMedium
                            )
                            
                            Text(
                                text = "Pilih Sparepart Terpakai (Jika ada)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            
                            if (diagSelectedParts.isEmpty() && diagExternalParts.isEmpty()) {
                                Text("Belum ada sparepart ditambahkan.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            } else {
                                diagSelectedParts.forEach { (part, qty) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RadiusMedium)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(part.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Stok: ${part.stock} | Rp ${part.sellPrice.toInt()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = {
                                                val idx = diagSelectedParts.indexOfFirst { it.first.id == part.id }
                                                if (idx != -1) {
                                                    val curQty = diagSelectedParts[idx].second
                                                    if (curQty > 1) {
                                                        diagSelectedParts[idx] = part to (curQty - 1)
                                                    } else {
                                                        diagSelectedParts.removeAt(idx)
                                                    }
                                                }
                                            }, modifier = Modifier.size(48.dp)) {
                                                Icon(Icons.Default.Remove, contentDescription = "Kurang", modifier = Modifier.size(18.dp))
                                            }
                                            Text("$qty", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                                            IconButton(onClick = {
                                                val idx = diagSelectedParts.indexOfFirst { it.first.id == part.id }
                                                if (idx != -1) {
                                                    val curQty = diagSelectedParts[idx].second
                                                    if (curQty < part.stock) {
                                                        diagSelectedParts[idx] = part to (curQty + 1)
                                                    }
                                                }
                                            }, modifier = Modifier.size(48.dp)) {
                                                Icon(Icons.Default.Add, contentDescription = "Tambah", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = {
                                                diagSelectedParts.removeAll { it.first.id == part.id }
                                            }, modifier = Modifier.size(48.dp)) {
                                                Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }

                                diagExternalParts.forEachIndexed { idx, extPart ->
                                    ExternalPartRowCard(
                                        extPart = extPart,
                                        viewModel = viewModel,
                                        onEdit = {
                                            editingDiagExternalPartIndex = idx
                                            showDiagExternalPartDialog = true
                                        },
                                        onDecrement = {
                                            if (extPart.qty > 1) {
                                                diagExternalParts[idx] = extPart.copy(qty = extPart.qty - 1)
                                            } else {
                                                diagExternalParts.removeAt(idx)
                                            }
                                        },
                                        onIncrement = {
                                            diagExternalParts[idx] = extPart.copy(qty = extPart.qty + 1)
                                        },
                                        onDelete = {
                                            diagExternalParts.removeAt(idx)
                                        }
                                    )
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(4.dp))

                            OutlinedButton(
                                onClick = {
                                    editingDiagExternalPartIndex = null
                                    showDiagExternalPartDialog = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("diag_add_external_part_btn"),
                                shape = RadiusMedium
                            ) {
                                Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Tambah Sparepart dari Toko Lain", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            
                            var partSearchQueryInDialog by remember { mutableStateOf("") }
                            OutlinedTextField(
                                value = partSearchQueryInDialog,
                                onValueChange = { partSearchQueryInDialog = it },
                                placeholder = { Text("Cari sparepart...", style = MaterialTheme.typography.bodyMedium) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RadiusMedium
                            )
                            
                            if (partSearchQueryInDialog.isNotEmpty()) {
                                val matchedParts = remember(partSearchQueryInDialog, spareParts) {
                                    spareParts.filter { 
                                        it.name.contains(partSearchQueryInDialog, ignoreCase = true) ||
                                        it.sku.contains(partSearchQueryInDialog, ignoreCase = true)
                                    }.take(4)
                                }
                                
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainer, RadiusMedium)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RadiusMedium)
                                        .padding(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (matchedParts.isEmpty()) {
                                        Text("Tidak ada sparepart cocok.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(8.dp))
                                    } else {
                                        matchedParts.forEach { part ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        val selection = diagSelectedParts.find { it.first.id == part.id }
                                                        if (selection == null) {
                                                            diagSelectedParts.add(part to 1)
                                                        }
                                                        partSearchQueryInDialog = ""
                                                    }
                                                    .padding(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                    Text(part.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("Stok: ${part.stock} | Rp ${part.sellPrice.toInt()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Icon(Icons.Default.AddCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (showDiagExternalPartDialog) {
                            val initialExtPart = editingDiagExternalPartIndex?.let { diagExternalParts.getOrNull(it) }
                            ExternalPartInputDialog(
                                initialPart = initialExtPart,
                                viewModel = viewModel,
                                onSave = { extPart ->
                                    val editIdx = editingDiagExternalPartIndex
                                    if (editIdx != null && editIdx in diagExternalParts.indices) {
                                        diagExternalParts[editIdx] = extPart
                                    } else {
                                        diagExternalParts.add(extPart)
                                    }
                                    editingDiagExternalPartIndex = null
                                    showDiagExternalPartDialog = false
                                },
                                onDismiss = {
                                    editingDiagExternalPartIndex = null
                                    showDiagExternalPartDialog = false
                                }
                            )
                        }

                        Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))

                        // Bottom actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showDiagnosisDialog = false },
                                modifier = Modifier.weight(1f),
                                shape = RadiusMedium
                            ) {
                                Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            BentoButton(
                                text = "Simpan & Lanjut ke Konfirmasi",
                                modifier = Modifier.weight(1.5f),
                                onClick = {
                                    val serviceFeeVal = diagServiceFee.toDoubleOrNull() ?: 0.0
                                    if (diagNotes.trim().isEmpty()) {
                                        Toast.makeText(context, "Hasil diagnosa wajib diisi!", Toast.LENGTH_SHORT).show()
                                        return@BentoButton
                                    }
                                    if (serviceFeeVal <= 0) {
                                        Toast.makeText(context, "Biaya jasa servis wajib diisi & harus lebih besar dari 0!", Toast.LENGTH_SHORT).show()
                                        return@BentoButton
                                    }
                                    
                                    val partsArray = JSONArray()
                                    var partsSum = 0.0
                                    diagSelectedParts.forEach { (part, qty) ->
                                        val obj = JSONObject()
                                        obj.put("partId", part.id)
                                        obj.put("name", part.name)
                                        obj.put("qty", qty)
                                        obj.put("sellPrice", part.sellPrice)
                                        obj.put("costPrice", part.costPrice)
                                        partsArray.put(obj)
                                        partsSum += (part.sellPrice * qty)
                                    }
                                    diagExternalParts.forEach { extPart ->
                                        val obj = JSONObject()
                                        obj.put("partId", 0)
                                        obj.put("name", "${extPart.name} (Toko Lain)")
                                        obj.put("qty", extPart.qty)
                                        obj.put("sellPrice", extPart.sellPrice)
                                        obj.put("costPrice", extPart.costPrice)
                                        obj.put("isExternal", true)
                                        partsArray.put(obj)
                                        partsSum += (extPart.sellPrice * extPart.qty)
                                    }
                                    val totalCost = serviceFeeVal + partsSum
                                    
                                    viewModel.saveRepairRecord(
                                        id = repair.id,
                                        customerId = repair.customerId,
                                        customerName = repair.customerName,
                                        customerPhone = repair.customerPhone,
                                        deviceModel = repair.deviceModel,
                                        serialOrImei = repair.serialOrImei,
                                        damageDescription = repair.damageDescription,
                                        status = RepairStatus.KONFIRMASI,
                                        technicianId = repair.technicianId,
                                        technicianName = repair.technicianName,
                                        serviceFee = serviceFeeVal,
                                        usedPartsJson = partsArray.toString(),
                                        totalPrice = totalCost,
                                        difficulty = repair.difficulty,
                                        notes = diagNotes.trim(),
                                        pointsReward = repair.pointsReward,
                                        isWarrantyClaim = repair.isWarrantyClaim
                                    )
                                    
                                    if (repair.customerPhone.isBlank()) {
                                        Toast.makeText(context, "Pelanggan belum memiliki nomor HP/WhatsApp.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        waPromptRepair = repair.copy(
                                            status = RepairStatus.KONFIRMASI,
                                            serviceFee = serviceFeeVal,
                                            usedPartsJson = partsArray.toString(),
                                            totalPrice = totalCost,
                                            notes = diagNotes.trim()
                                        )
                                    }
                                    showDiagnosisDialog = false
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showConfirmationStatusDialog && activeStatusUpdateRepair != null) {
            val repair = activeStatusUpdateRepair!!
            
            AlertDialog(
                onDismissRequest = { showConfirmationStatusDialog = false },
                title = { Text("Konfirmasi Persetujuan Pelanggan", fontWeight = FontWeight.Bold) },
                text = {
                    val parsedParts = remember(repair.usedPartsJson) { parseUsedParts(repair.usedPartsJson) }
                    val partsSum = parsedParts.sumOf { it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1) }
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Pilih respon pelanggan terhadap estimasi biaya perbaikan:")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Hasil Diagnosa: ${repair.notes}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Estimasi Total Biaya: ${viewModel.formatCurrency(repair.serviceFee + partsSum)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    }
                },
                confirmButton = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                val updatedRepair = repair.copy(
                                    status = RepairStatus.DISETUJUI,
                                    updatedAt = System.currentTimeMillis()
                                )
                                viewModel.saveRepairRecord(
                                    id = updatedRepair.id,
                                    customerId = updatedRepair.customerId,
                                    customerName = updatedRepair.customerName,
                                    customerPhone = updatedRepair.customerPhone,
                                    deviceModel = updatedRepair.deviceModel,
                                    serialOrImei = updatedRepair.serialOrImei,
                                    damageDescription = updatedRepair.damageDescription,
                                    status = updatedRepair.status,
                                    technicianId = updatedRepair.technicianId,
                                    technicianName = updatedRepair.technicianName,
                                    serviceFee = updatedRepair.serviceFee,
                                    usedPartsJson = updatedRepair.usedPartsJson,
                                    totalPrice = updatedRepair.totalPrice,
                                    difficulty = updatedRepair.difficulty,
                                    notes = updatedRepair.notes,
                                    pointsReward = updatedRepair.pointsReward,
                                    isWarrantyClaim = updatedRepair.isWarrantyClaim
                                )
                                showConfirmationStatusDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.extendedColors.success,
                                contentColor = MaterialTheme.extendedColors.onSuccess
                            ),
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Disetujui", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        
                        Button(
                            onClick = {
                                val updatedRepair = repair.copy(
                                    status = RepairStatus.DIBATALKAN,
                                    updatedAt = System.currentTimeMillis()
                                )
                                viewModel.saveRepairRecord(
                                    id = updatedRepair.id,
                                    customerId = updatedRepair.customerId,
                                    customerName = updatedRepair.customerName,
                                    customerPhone = updatedRepair.customerPhone,
                                    deviceModel = updatedRepair.deviceModel,
                                    serialOrImei = updatedRepair.serialOrImei,
                                    damageDescription = updatedRepair.damageDescription,
                                    status = updatedRepair.status,
                                    technicianId = updatedRepair.technicianId,
                                    technicianName = updatedRepair.technicianName,
                                    serviceFee = updatedRepair.serviceFee,
                                    usedPartsJson = updatedRepair.usedPartsJson,
                                    totalPrice = updatedRepair.totalPrice,
                                    difficulty = updatedRepair.difficulty,
                                    notes = updatedRepair.notes,
                                    pointsReward = updatedRepair.pointsReward,
                                    isWarrantyClaim = updatedRepair.isWarrantyClaim
                                )
                                showConfirmationStatusDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Dibatalkan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirmationStatusDialog = false }) {
                        Text("Tutup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            )
        }

        if (selectedRepairDetail != null) {
            val liveDetailRepair = repairs.find { it.id == selectedRepairDetail!!.id } ?: selectedRepairDetail!!
            RepairDetailDialog(
                repair = liveDetailRepair,
                viewModel = viewModel,
                onEdit = {
                    val repair = liveDetailRepair
                    editRepairId = repair.id
                    inputCustomerId = repair.customerId ?: 0
                    inputDeviceModel = repair.deviceModel
                    inputSerialImei = repair.serialOrImei
                    inputDamage = repair.damageDescription
                    inputStatus = repair.status
                    originalStatus = repair.status
                    inputWaitingPartName = repair.waitingPartName
                    inputTechnicianId = repair.technicianId
                    inputTechnicianName = repair.technicianName ?: ""
                    inputServiceFee = repair.serviceFee.toLong().coerceAtLeast(0L).toString().take(12)
                    inputNotes = repair.notes
                    inputDifficulty = repair.difficulty.ifBlank { "Sedang" }
                    val existingJenis = repair.jenisServis?.trim().orEmpty()
                    val matchesActiveCatalog = existingJenis.isNotEmpty() && activePointCatalogs.any {
                        it.jenisServis.trim().equals(existingJenis, ignoreCase = true)
                    }
                    inputJenisServis = existingJenis
                    inputJenisServisIsOther = existingJenis.isNotEmpty() && !matchesActiveCatalog
                    inputPointsReward = repair.pointsReward?.takeIf { it > 0 }?.toString() ?: ""
                    inputIsWarrantyClaim = repair.isWarrantyClaim
                    inputEstimatedCost = if (repair.estimatedCost != null && repair.estimatedCost!! > 0.0) repair.estimatedCost!!.toLong().toString().take(12) else ""
                    inputDealTotal = ""
                    inputDownPayment = if (repair.downPayment != null && repair.downPayment!! > 0.0) repair.downPayment!!.toLong().toString().take(12) else ""
                    inputEstimatedCompletionTime = repair.estimatedCompletionTime
                    selectedPartsList.clear()
                    selectedExternalPartsList.clear()
                    customerSearchQuery = if ((repair.customerId ?: 0) > 0 || (repair.customerName.isNotBlank() && repair.customerName != "Umum")) repair.customerName else ""
                    isNewCustomer = false
                    newCustomerPhone = ""
                    isQuickService = false
                    isQuickServiceFeeManual = false
                    try {
                        val arr = JSONArray(repair.usedPartsJson)
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val pId = obj.optInt("partId", 0)
                            val pQty = obj.optInt("qty", 1)
                            val isExternal = obj.optBoolean("isExternal", false) || pId <= 0
                            if (isExternal) {
                                val cleanName = obj.optString("name", "").removeSuffix(" (Toko Lain)").trim()
                                if (cleanName.isNotEmpty() && pQty > 0) {
                                    selectedExternalPartsList.add(
                                        ExternalPart(
                                            name = cleanName,
                                            costPrice = obj.optDouble("costPrice", 0.0),
                                            sellPrice = obj.optDouble("sellPrice", 0.0),
                                            qty = pQty
                                        )
                                    )
                                }
                            } else {
                                val exactPart = spareParts.find { it.id == pId }
                                if (exactPart != null) {
                                    selectedPartsList.add(exactPart to pQty)
                                }
                            }
                        }
                    } catch (e: Exception) {}
                    showAddDialog = true
                },
                onCheckout = onCheckoutRepair,
                onDelete = {
                    deleteConfirmRepair = selectedRepairDetail
                },
                onDismiss = { selectedRepairDetail = null }
            )
        }

        if (deleteConfirmRepair != null) {
            val repairToDelete = deleteConfirmRepair!!
            AlertDialog(
                onDismissRequest = { deleteConfirmRepair = null },
                title = { Text("Hapus Rekam Servis", fontWeight = FontWeight.Bold) },
                text = { Text("Apakah Anda yakin ingin menghapus rekam servis untuk \"${repairToDelete.deviceModel}\" (${repairToDelete.customerName})? Tindakan ini tidak dapat dibatalkan.") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteRepair(repairToDelete)
                            deleteConfirmRepair = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Hapus", color = MaterialTheme.colorScheme.onError)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteConfirmRepair = null }) {
                        Text("Batal")
                    }
                }
            )
        }

        waPromptRepair?.let {
            WhatsAppEditorDialog(
                repair = it,
                viewModel = viewModel,
                onDismiss = { waPromptRepair = null }
            )
        }

        addCatalogTargetRepair?.let { targetRepair ->
            AddToPointCatalogDialog(
                repair = targetRepair,
                allRepairs = repairs,
                allAdjustments = pointAdjustments,
                allTechnicians = technicians,
                payrollConfig = payrollConfig,
                existingCatalogs = pointCatalogs,
                onConfirm = { jenis, poin, kataKunci, applyToExisting ->
                    viewModel.addCatalogItemAndOptionallyApply(
                        jenisServis = jenis,
                        poin = poin,
                        kataKunci = kataKunci,
                        applyToExisting = applyToExisting
                    )
                },
                onDismiss = { addCatalogTargetRepair = null }
            )
        }
    }
}

@Composable
fun RepairItemCard(
    repair: RepairRecord,
    viewModel: AppViewModel,
    showPickedUpTime: Boolean = false,
    onEdit: () -> Unit,
    onCheckout: (RepairRecord) -> Unit,
    onStatusClick: (RepairRecord) -> Unit,
    onDelete: () -> Unit,
    onDetailClick: (RepairRecord) -> Unit,
    onAddToCatalog: (RepairRecord) -> Unit = {}
) {
    val (statusColor, statusContentColor) = repairStatusColors(repair.status)
    val allPointAdjustments by viewModel.pointAdjustments.collectAsState()
    val payrollConfig by viewModel.payrollConfig.collectAsState()
    val cardCurrentUser by viewModel.currentUser.collectAsState()
    val isCardAdmin = cardCurrentUser?.let { it.role.equals("Admin", ignoreCase = true) || it.permissionUsers } == true
    val repairAdjustments = remember(allPointAdjustments, repair.id) {
        allPointAdjustments.filter { it.repairId == repair.id }
    }
    val hasAdjustments = repairAdjustments.isNotEmpty()
    val effectivePoints = remember(repair, repairAdjustments, payrollConfig) {
        EmployeePayrollCalculator.calculateEffectiveServicePoints(repair, repairAdjustments, payrollConfig)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onDetailClick(repair) }
            .testTag("repair_item_card_${repair.id}"),
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ID Servis: ${repair.serviceId}",
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = repair.deviceModel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = repair.damageDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = statusColor),
                    modifier = Modifier.clickable { onStatusClick(repair) }
                ) {
                    Text(
                        repair.status.label,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildAnnotatedString {
                        append("Pelanggan: ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                            append(repair.customerName)
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                val isCompleted = EmployeePayrollCalculator.isCompletedStatus(repair.status)
                val isUnassignedCompletedForAdmin = isCardAdmin && isCompleted && !repair.isWarrantyClaim && effectivePoints == 0
                val badgeText = when {
                    repair.isWarrantyClaim && !hasAdjustments -> "Garansi • 0 poin"
                    hasAdjustments -> "+$effectivePoints poin (Disesuaikan)"
                    isUnassignedCompletedForAdmin -> "Poin belum ditetapkan"
                    repair.awardedPoints != null -> "+$effectivePoints poin"
                    else -> "${repair.difficulty} • ${repair.difficultyPoints} poin"
                }
                val badgeBg = when {
                    (repair.isWarrantyClaim && !hasAdjustments) || isUnassignedCompletedForAdmin ->
                        MaterialTheme.extendedColors.warningContainer
                    hasAdjustments || (repair.awardedPoints != null && effectivePoints > 0) ->
                        MaterialTheme.extendedColors.successContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                }
                val badgeFg = when {
                    (repair.isWarrantyClaim && !hasAdjustments) || isUnassignedCompletedForAdmin ->
                        MaterialTheme.extendedColors.onWarningContainer
                    hasAdjustments || (repair.awardedPoints != null && effectivePoints > 0) ->
                        MaterialTheme.extendedColors.onSuccessContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                }
                Surface(shape = RadiusSmall, color = badgeBg) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (isCancelledOrUnrepairable(repair.status)) {
                Spacer(modifier = Modifier.height(6.dp))
                CancelledPickupBadge(
                    pickedUpAt = repair.pickedUpAt,
                    modifier = Modifier.testTag("repair_card_pickup_badge_${repair.id}")
                )
            } else {
                val cardFinalPrice = repair.finalPrice ?: 0.0
                val cardEstimatedCost = repair.estimatedCost ?: 0.0
                val cardDownPayment = repair.downPayment ?: 0.0
                val hasPriceLine = cardFinalPrice > 0.0 || cardEstimatedCost > 0.0
                if (hasPriceLine || cardDownPayment > 0.0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (cardFinalPrice > 0.0) {
                            Text(
                                text = "Biaya Final: ${viewModel.formatCurrency(cardFinalPrice)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .testTag("repair_card_final_price_${repair.id}")
                            )
                        } else if (cardEstimatedCost > 0.0) {
                            Text(
                                text = "Estimasi: ${viewModel.formatCurrency(cardEstimatedCost)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .testTag("repair_card_estimated_cost_${repair.id}")
                            )
                        }
                        if (cardDownPayment > 0.0) {
                            Text(
                                text = "DP ${viewModel.formatCurrency(cardDownPayment)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("repair_card_dp_${repair.id}")
                            )
                        }
                    }
                }
            }
            if (isCardAdmin && EmployeePayrollCalculator.isCompletedStatus(repair.status) && !repair.isWarrantyClaim && effectivePoints == 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onAddToCatalog(repair) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_card_add_to_catalog_${repair.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Tambah ke katalog",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
            if (showPickedUpTime) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Diambil: ${RepairListHelper.formatPickedUpDateTime(repair)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("repair_card_picked_up_time_${repair.id}")
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepairDetailDialog(
    repair: RepairRecord,
    viewModel: AppViewModel,
    onEdit: () -> Unit,
    onCheckout: (RepairRecord) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val detailTechnicians by viewModel.technicians.collectAsState()
    val detailUsers by viewModel.users.collectAsState()
    val allPointAdjustments by viewModel.pointAdjustments.collectAsState()
    val detailPayrollConfig by viewModel.payrollConfig.collectAsState()
    val detailCurrentUser by viewModel.currentUser.collectAsState()
    val detailScope = rememberCoroutineScope()
    val repairAdjustments = remember(allPointAdjustments, repair.id) {
        allPointAdjustments.filter { it.repairId == repair.id }.sortedByDescending { it.createdAt }
    }
    val basePoints = remember(repair, detailPayrollConfig) {
        EmployeePayrollCalculator.baseServicePoints(repair, detailPayrollConfig)
    }
    val adjSum = remember(repairAdjustments) {
        repairAdjustments.sumOf { it.deltaPoints }
    }
    val effectivePoints = remember(repair, repairAdjustments, detailPayrollConfig) {
        EmployeePayrollCalculator.calculateEffectiveServicePoints(repair, repairAdjustments, detailPayrollConfig)
    }
    var showWhatsAppEditorDialog by remember { mutableStateOf(false) }
    var showReceiptDialog by remember { mutableStateOf(false) }
    var showAssignWorkerDialog by remember { mutableStateOf(false) }
    var showPointAdjustmentDialog by remember { mutableStateOf(false) }
    var showAddToCatalogDialog by remember { mutableStateOf(false) }
    var showMarkPickedUpConfirmDialog by remember { mutableStateOf(false) }
    var isMarkingPickedUp by remember { mutableStateOf(false) }
    var showCancelHandoverDialog by remember { mutableStateOf(false) }
    var cancelHandoverReason by remember { mutableStateOf("") }
    var isCancellingHandover by remember { mutableStateOf(false) }
    var showCorrectTechnicianDialog by remember { mutableStateOf(false) }
    val allDetailRepairs by viewModel.repairs.collectAsState()
    val detailCatalogs by viewModel.pointCatalogs.collectAsState()
    val allDetailTransactions by viewModel.transactions.collectAsState(initial = emptyList())
    val hasActiveTransaction = remember(allDetailTransactions, repair.id) {
        allDetailTransactions.any { it.repairRecordId == repair.id && !it.isVoided }
    }
    val isLocked = remember(repair) { RepairListHelper.isTicketLocked(repair) }

    if (showCorrectTechnicianDialog && isLocked) {
        CorrectTechnicianDialog(
            repair = repair,
            technicians = detailTechnicians,
            users = detailUsers,
            onConfirm = { newTechId, newTechName, reason ->
                viewModel.correctRepairTechnician(
                    repairId = repair.id,
                    newTechnicianId = newTechId,
                    newTechnicianName = newTechName,
                    reason = reason
                )
            },
            onDismiss = { showCorrectTechnicianDialog = false }
        )
    }

    if (showMarkPickedUpConfirmDialog) {
        AlertDialog(
            onDismissRequest = { if (!isMarkingPickedUp) showMarkPickedUpConfirmDialog = false },
            title = {
                Text(
                    text = "Konfirmasi Tandai Sudah Diambil",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Tandai unit ${repair.deviceModel} (${repair.serviceId}) sudah diambil? Status tiket (${repair.status.label}) tidak akan berubah. Data akan dikunci setelah dikonfirmasi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    enabled = !isMarkingPickedUp,
                    onClick = {
                        if (isMarkingPickedUp) return@Button
                        isMarkingPickedUp = true
                        detailScope.launch {
                            try {
                                val result = viewModel.markUnitHandedOver(repair.id)
                                result.onSuccess {
                                    showMarkPickedUpConfirmDialog = false
                                    Toast.makeText(context, "Ditandai sudah diambil", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Gagal memperbarui status ambil", Toast.LENGTH_LONG).show()
                                }
                            } finally {
                                isMarkingPickedUp = false
                            }
                        }
                    },
                    shape = RadiusSmall,
                    modifier = Modifier.testTag("confirm_mark_picked_up_btn")
                ) {
                    Text("Ya, Tandai Diambil", maxLines = 1)
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = !isMarkingPickedUp,
                    onClick = { showMarkPickedUpConfirmDialog = false },
                    shape = RadiusSmall
                ) {
                    Text("Batal", maxLines = 1)
                }
            }
        )
    }

    if (showCancelHandoverDialog) {
        val reasonTrimmed = cancelHandoverReason.trim()
        AlertDialog(
            onDismissRequest = { if (!isCancellingHandover) showCancelHandoverDialog = false },
            title = {
                Text(
                    text = "Batalkan Penyerahan",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Penyerahan unit ${repair.deviceModel} (${repair.serviceId}) akan dibatalkan dan tiket kembali terbuka (Belum Diambil). Alasan akan dicatat di catatan tiket.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = cancelHandoverReason,
                        onValueChange = { cancelHandoverReason = it },
                        label = { Text("Alasan pembatalan (wajib)") },
                        isError = cancelHandoverReason.isNotEmpty() && reasonTrimmed.isEmpty(),
                        supportingText = if (reasonTrimmed.isEmpty()) {
                            { Text("Alasan wajib diisi.") }
                        } else {
                            null
                        },
                        minLines = 2,
                        maxLines = 4,
                        shape = RadiusSmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_handover_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = reasonTrimmed.isNotEmpty() && !isCancellingHandover,
                    onClick = {
                        if (isCancellingHandover || reasonTrimmed.isEmpty()) return@Button
                        isCancellingHandover = true
                        detailScope.launch {
                            try {
                                val result = viewModel.cancelUnitHandover(repair.id, reasonTrimmed)
                                result.onSuccess {
                                    showCancelHandoverDialog = false
                                    cancelHandoverReason = ""
                                    Toast.makeText(context, "Penyerahan dibatalkan", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Gagal membatalkan penyerahan",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } finally {
                                isCancellingHandover = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RadiusSmall,
                    modifier = Modifier.testTag("confirm_cancel_handover_btn")
                ) {
                    Text("Ya, Batalkan", color = MaterialTheme.colorScheme.onError, maxLines = 1)
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = !isCancellingHandover,
                    onClick = {
                        showCancelHandoverDialog = false
                        cancelHandoverReason = ""
                    },
                    shape = RadiusSmall
                ) {
                    Text("Tutup", maxLines = 1)
                }
            }
        )
    }

    if (showAddToCatalogDialog) {
        AddToPointCatalogDialog(
            repair = repair,
            allRepairs = allDetailRepairs,
            allAdjustments = allPointAdjustments,
            allTechnicians = detailTechnicians,
            payrollConfig = detailPayrollConfig,
            existingCatalogs = detailCatalogs,
            onConfirm = { jenis, poin, kataKunci, applyToExisting ->
                viewModel.addCatalogItemAndOptionallyApply(
                    jenisServis = jenis,
                    poin = poin,
                    kataKunci = kataKunci,
                    applyToExisting = applyToExisting
                )
            },
            onDismiss = { showAddToCatalogDialog = false }
        )
    }

    if (showPointAdjustmentDialog) {
        PointAdjustmentDialog(
            repair = repair,
            basePoints = basePoints,
            adjSum = adjSum,
            effectivePoints = effectivePoints,
            adjustments = repairAdjustments,
            onSaveAdjustment = { delta, reason ->
                viewModel.adjustServicePoints(repair.id, delta, reason)
            },
            onDismiss = { showPointAdjustmentDialog = false }
        )
    }

    if (showWhatsAppEditorDialog) {
        WhatsAppEditorDialog(
            repair = repair,
            viewModel = viewModel,
            onDismiss = { showWhatsAppEditorDialog = false }
        )
    }

    if (showReceiptDialog) {
        RepairReceiptDialog(
            repair = repair,
            viewModel = viewModel,
            onDismiss = { showReceiptDialog = false }
        )
    }

    if (showAssignWorkerDialog) {
        var workerInput by remember(repair.id, showAssignWorkerDialog) {
            mutableStateOf(repair.technicianName ?: "")
        }
        val workerOptions = remember(detailTechnicians, detailUsers) {
            EmployeePayrollCalculator.eligibleRepairWorkers(detailTechnicians, detailUsers)
        }
        AlertDialog(
            onDismissRequest = { showAssignWorkerDialog = false },
            title = { Text("Dikerjakan oleh", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = workerInput,
                        onValueChange = { workerInput = it },
                        label = { Text("Nama Teknisi / Pengerja") },
                        placeholder = { Text("Ketik atau pilih di bawah") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_detail_assign_worker"),
                        shape = RadiusMedium
                    )
                    if (workerOptions.isNotEmpty()) {
                        Text("Pilihan cepat:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            workerOptions.forEach { (_, name) ->
                                val isSelected = workerInput.trim().equals(name, ignoreCase = true)
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    shape = RadiusMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { workerInput = name }
                                ) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                BentoButton(
                    text = "Simpan",
                    onClick = {
                        val cleaned = workerInput.trim().ifBlank { null }
                        if (repair.status == RepairStatus.SELESAI && cleaned == null) {
                            Toast.makeText(
                                context,
                                "Teknisi tidak boleh dikosongkan pada status Selesai.",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@BentoButton
                        }
                        val matchedTechId = cleaned?.let { name ->
                            detailTechnicians.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                        }
                        viewModel.saveRepairRecord(
                            id = repair.id,
                            customerId = repair.customerId,
                            customerName = repair.customerName,
                            customerPhone = repair.customerPhone,
                            deviceModel = repair.deviceModel,
                            serialOrImei = repair.serialOrImei,
                            damageDescription = repair.damageDescription,
                            status = repair.status,
                            technicianId = matchedTechId,
                            technicianName = cleaned,
                            serviceFee = repair.serviceFee,
                            usedPartsJson = repair.usedPartsJson,
                            totalPrice = repair.totalPrice,
                            difficulty = repair.difficulty,
                            notes = repair.notes,
                            estimatedCost = repair.estimatedCost,
                            downPayment = repair.downPayment,
                            estimatedCompletionTime = repair.estimatedCompletionTime,
                            createdByUser = repair.createdByUser,
                            pointsReward = repair.pointsReward,
                            isWarrantyClaim = repair.isWarrantyClaim
                        )
                        showAssignWorkerDialog = false
                    },
                    modifier = Modifier.testTag("btn_save_detail_worker")
                )
            },
            dismissButton = {
                TextButton(onClick = { showAssignWorkerDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    val (statusColor, statusContentColor) = repairStatusColors(repair.status)

    val parsedParts = remember(repair.usedPartsJson) { parseUsedParts(repair.usedPartsJson) }
    val partsSum = parsedParts.sumOf { it.optDouble("sellPrice") * it.optInt("qty") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Detail Servis",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Service ID & Status
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)) {
                        Text(text = "ID Servis", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = repair.serviceId,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = statusColor)
                        ) {
                            Text(
                                text = repair.status.label,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isCancelledOrUnrepairable(repair.status)) {
                            CancelledPickupBadge(
                                pickedUpAt = repair.pickedUpAt,
                                modifier = Modifier.testTag("detail_pickup_badge")
                            )
                        }
                        if (repair.status == RepairStatus.MENUNGGU_SPAREPART && repair.waitingPartName.isNotBlank()) {
                            Text(
                                text = "Tunggu: ${repair.waitingPartName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Customer info
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Informasi Pelanggan", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Nama Pelanggan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Text(repair.customerName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Nomor HP / WA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Text(repair.customerPhone.ifBlank { "-" }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
                            }
                        }
                    }
                }

                // Device & Damage description
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Unit & Kerusakan", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Model HP", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Text(repair.deviceModel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
                            }
                            if (repair.serialOrImei.isNotEmpty()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Serial / IMEI", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                    Text(repair.serialOrImei, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
                                }
                            }
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                Text("Deskripsi Kerusakan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(repair.damageDescription, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Dikerjakan oleh", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    val workerDisplay = repair.technicianName?.takeIf { it.isNotBlank() } ?: "Belum ditentukan"
                                    Text(
                                        text = workerDisplay,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (repair.technicianName.isNullOrBlank()) FontWeight.Normal else FontWeight.SemiBold,
                                        color = if (repair.technicianName.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false).testTag("text_detail_worker_name")
                                    )
                                    if (!isLocked) {
                                        Text(
                                            text = if (repair.technicianName.isNullOrBlank()) "Pilih" else "Ubah",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { showAssignWorkerDialog = true }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                .testTag("btn_detail_assign_worker")
                                        )
                                    }
                                }
                            }
                            if (repair.createdByUser.isNotBlank()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Diterima oleh", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                    Text(repair.createdByUser, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
                                }
                            }
                            if (!repair.jenisServis.isNullOrBlank()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Jenis servis", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                    Text(
                                        text = repair.jenisServis,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Kesulitan & Poin", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                val ptsDesc = when {
                                    repairAdjustments.isNotEmpty() -> {
                                        val adjStr = if (adjSum >= 0) "+$adjSum" else "$adjSum"
                                        "${repair.difficulty} • $effectivePoints poin (awal $basePoints, $adjStr)"
                                    }
                                    repair.isWarrantyClaim -> "Klaim Garansi (0 poin)"
                                    repair.awardedPoints != null -> "${repair.difficulty} • $effectivePoints poin (Tercatat)"
                                    repair.pointsReward != null && repair.pointsReward!! > 0 -> "${repair.difficulty} • ${repair.pointsReward} poin (Manual)"
                                    repair.difficultyPoints == 0 -> "${repair.difficulty} • Poin belum ditetapkan"
                                    else -> "${repair.difficulty} • ${repair.difficultyPoints} poin"
                                }
                                Text(
                                    text = ptsDesc,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        repair.isWarrantyClaim && repairAdjustments.isEmpty() -> MaterialTheme.extendedColors.warning
                                        repair.awardedPoints == null && repair.difficultyPoints == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            val isDetailAdminChip = detailCurrentUser?.let { it.role.equals("Admin", ignoreCase = true) || it.permissionUsers } == true
                            if (isDetailAdminChip && EmployeePayrollCalculator.isCompletedStatus(repair.status) && !repair.isWarrantyClaim && effectivePoints == 0) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RadiusSmall,
                                        color = MaterialTheme.extendedColors.warningContainer
                                    ) {
                                        Text(
                                            text = "Poin belum ditetapkan",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.extendedColors.onWarningContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { showAddToCatalogDialog = true },
                                        shape = RadiusSmall,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_detail_add_to_catalog")
                                    ) {
                                        Text(
                                            text = "Tambah ke katalog",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val correctionHistory = remember(repair.statusHistoryJson) {
                    RepairListHelper.parseTechnicianCorrectionHistory(repair.statusHistoryJson)
                }
                if (correctionHistory.isNotEmpty()) {
                    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")) }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("detail_tech_correction_history")
                    ) {
                        Text(
                            text = "Riwayat Koreksi Teknisi",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                correctionHistory.forEachIndexed { idx, entry ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "${entry.fromTech.ifBlank { "Tanpa Teknisi" }} → ${entry.toTech.ifBlank { "-" }}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${dateTimeFmt.format(Date(entry.at))} • Oleh: ${entry.by.ifBlank { "Admin" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (entry.reason.isNotBlank()) {
                                            Text(
                                                text = "Alasan: ${entry.reason}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Used Spareparts Breakdown
                if (parsedParts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "Sparepart Terpakai", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                parsedParts.forEach { part ->
                                    val name = part.optString("name")
                                    val qty = part.optInt("qty")
                                    val price = part.optDouble("sellPrice")
                                    val costPrice = part.optDouble("costPrice", 0.0)
                                    val isExternal = part.optBoolean("isExternal", false) || part.optInt("partId", 0) <= 0
                                    val isTechnicianRole = viewModel.currentUser.value?.let { it.role == "Teknisi" && !it.permissionCashier && !it.permissionSettings } ?: false
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("$qty x $name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                            if (!isTechnicianRole) {
                                                Text(viewModel.formatCurrency(price * qty), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                                            }
                                        }
                                        if (isExternal && !isTechnicianRole) {
                                            Text(
                                                text = "Beli: ${viewModel.formatCurrency(costPrice)}/pcs | Jual: ${viewModel.formatCurrency(price)}/pcs",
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

                // Financial Breakdown (Admin & Kasir only)
                val isTechnicianOnly = viewModel.currentUser.value?.let { it.role == "Teknisi" && !it.permissionCashier && !it.permissionSettings } ?: false
                if (!isTechnicianOnly) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "Rincian Biaya", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Jasa Servis", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text(viewModel.formatCurrency(repair.serviceFee), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                                }
                                if (partsSum > 0) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Total Sparepart", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text(viewModel.formatCurrency(partsSum), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Total Biaya", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text(
                                        text = viewModel.formatCurrency(repair.serviceFee + partsSum),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                // Online Customer Tracking QR & 1D Barcode Section
                val trackingConfig by viewModel.onlineTrackingConfig.collectAsState()
                val trackingSyncUi by viewModel.trackingSyncUiState.collectAsState()
                val trackingLink = remember(repair.id, repair.serviceId, repair.updatedAt, trackingConfig) {
                    viewModel.resolveTrackingLink(repair)
                }
                val qrBitmap = remember(trackingLink.qrPayload) {
                    viewModel.generateTrackingQrBitmap(repair, sizePx = 300)
                }
                val barcodeBitmap = remember(repair.serviceId) {
                    viewModel.generateTrackingBarcodeBitmap(repair, widthPx = 480, heightPx = 96)
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tracking Online & Barcode",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                        )
                        Surface(
                            shape = RadiusSmall,
                            color = if (trackingLink.isOnlineUrl) MaterialTheme.extendedColors.successContainer else MaterialTheme.extendedColors.warningContainer
                        ) {
                            Text(
                                text = trackingLink.channelLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (trackingLink.isOnlineUrl) MaterialTheme.extendedColors.onSuccessContainer else MaterialTheme.extendedColors.onWarningContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "QR Tracking Servis ${repair.serviceId}",
                                modifier = Modifier
                                    .size(150.dp)
                                    .clip(RadiusSmall)
                                    .background(Color.White) // Quiet zone wajib putih agar QR dapat dipindai
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RadiusSmall)
                                    .padding(4.dp)
                                    .testTag("detail_tracking_qr"),
                                contentScale = ContentScale.Fit
                            )

                            Text(
                                text = if (trackingLink.isOnlineUrl) {
                                    "Pelanggan dapat scan QR ini untuk pantau status online"
                                } else {
                                    "Atur Portal Web / Bot Telegram di Pengaturan untuk link online"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            Image(
                                bitmap = barcodeBitmap.asImageBitmap(),
                                contentDescription = "Barcode ${repair.serviceId}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White) // Quiet zone wajib putih agar barcode dapat dipindai
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("detail_tracking_barcode"),
                                contentScale = ContentScale.Fit
                            )

                            val activeLinks = trackingLink.displayLinkItems()
                            if (activeLinks.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RadiusSmall)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RadiusSmall)
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    activeLinks.forEach { (label, url) ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
                                                    Toast.makeText(context, "$label disalin!", Toast.LENGTH_SHORT).show()
                                                }
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = url,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val copyVal = trackingLink.formattedLinksText().ifBlank { repair.serviceId }
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Tracking Servis", copyVal))
                                        Toast.makeText(context, "Semua link tracking disalin!", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("detail_copy_tracking_btn")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Salin", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = {
                                        val cardBmp = viewModel.generateTrackingCardBitmap(repair)
                                        val sharedText = trackingLink.formattedLinksText().ifBlank { null }
                                        shareTrackingCardAsImage(context, repair, cardBmp, sharedText)
                                    },
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("detail_share_qr_btn")
                                ) {
                                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Bagikan QR", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }

                                if (trackingConfig.isWebPortalConfigured(context)) {
                                    Button(
                                        onClick = {
                                            viewModel.syncOnlineTrackingNow(
                                                includePortalHtml = trackingConfig.portalPublishedAt == 0L
                                            ) { res ->
                                                val msg = if (res.isSuccess) {
                                                    "Status tiket berhasil disinkronkan online!"
                                                } else {
                                                    res.exceptionOrNull()?.localizedMessage ?: "Gagal sinkronisasi"
                                                }
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        enabled = !trackingSyncUi.isSyncing,
                                        shape = RadiusSmall,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("detail_sync_tracking_btn")
                                    ) {
                                        if (trackingSyncUi.isSyncing) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                                        } else {
                                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(14.dp))
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Sync", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            // Action Buttons
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Struk Action
                    Button(
                        onClick = { showReceiptDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        shape = RadiusSmall,
                        modifier = Modifier.weight(1f).testTag("detail_receipt_btn")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Struk", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }

                    // Kirim WA Action
                    Button(
                        onClick = {
                            if (repair.customerPhone.isBlank()) {
                                Toast.makeText(context, "Pelanggan ${repair.customerName} belum memiliki nomor HP/WhatsApp.", Toast.LENGTH_SHORT).show()
                            } else {
                                showWhatsAppEditorDialog = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.extendedColors.success,
                            contentColor = MaterialTheme.extendedColors.onSuccess
                        ),
                        shape = RadiusSmall,
                        modifier = Modifier.weight(1f).testTag("detail_wa_btn")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.extendedColors.onSuccess)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Kirim WA", style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.extendedColors.onSuccess)
                    }

                    // Edit Action
                    Button(
                        onClick = {
                            if (viewModel.currentUser.value?.role != "Admin") {
                                Toast.makeText(context, "Edit hanya bisa dilakukan oleh Admin!", Toast.LENGTH_SHORT).show()
                            } else if (isLocked) {
                                val lockMsg = if (repair.status == RepairStatus.DIAMBIL) {
                                    "Transaksi ini sudah diambil & lunas pembayaran. Terkunci!"
                                } else {
                                    "Unit sudah diambil. Data tiket terkunci!"
                                }
                                Toast.makeText(context, lockMsg, Toast.LENGTH_SHORT).show()
                            } else {
                                onEdit()
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RadiusSmall,
                        modifier = Modifier.weight(1f).testTag("detail_edit_btn")
                    ) {
                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isLocked) "Kunci" else "Edit", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Delete Action
                    OutlinedButton(
                        onClick = {
                            if (isLocked) {
                                Toast.makeText(context, "Tiket terkunci dan tidak dapat dihapus!", Toast.LENGTH_SHORT).show()
                            } else {
                                onDelete()
                                onDismiss()
                            }
                        },
                        enabled = !isLocked,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(
                            1.dp,
                            if (isLocked) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.error
                        ),
                        shape = RadiusSmall,
                        modifier = Modifier.weight(1f).testTag("detail_delete_btn")
                    ) {
                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Hapus", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }

                    // POS Checkout trigger when repair is Selesai but not yet Paid/Diambil
                    if (repair.status == RepairStatus.SELESAI) {
                        Button(
                            onClick = {
                                onCheckout(repair)
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                            shape = RadiusSmall,
                            modifier = Modifier.weight(1f).testTag("detail_pay_btn")
                        ) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Bayar (POS)", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }

                    // Handover trigger when repair is Dibatalkan/Tidak Bisa and not yet picked up
                    if ((repair.status == RepairStatus.DIBATALKAN || repair.status == RepairStatus.TIDAK_BISA) && repair.pickedUpAt == null) {
                        Button(
                            onClick = {
                                onCheckout(repair)
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            shape = RadiusSmall,
                            modifier = Modifier.weight(1f).testTag("detail_handover_btn")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Serahkan Unit", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }

                // Penyesuaian Poin khusus Admin untuk servis berstatus DIAMBIL (tanpa membuka kunci edit servis)
                val isDetailAdmin = detailCurrentUser?.role == "Admin" || detailCurrentUser?.permissionUsers == true
                if (isCancelledOrUnrepairable(repair.status) && repair.pickedUpAt == null && isDetailAdmin) {
                    OutlinedButton(
                        onClick = { showMarkPickedUpConfirmDialog = true },
                        enabled = !isMarkingPickedUp,
                        shape = RadiusSmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("detail_mark_picked_up_btn")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Tandai sudah diambil",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isCancelledOrUnrepairable(repair.status) && repair.pickedUpAt != null && isDetailAdmin && !hasActiveTransaction) {
                    OutlinedButton(
                        onClick = {
                            cancelHandoverReason = ""
                            showCancelHandoverDialog = true
                        },
                        enabled = !isCancellingHandover,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        shape = RadiusSmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("detail_cancel_handover_btn")
                    ) {
                        Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Batalkan Penyerahan",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isLocked && isDetailAdmin) {
                    OutlinedButton(
                        onClick = { showCorrectTechnicianDialog = true },
                        shape = RadiusSmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("detail_correct_technician_btn")
                    ) {
                        Icon(Icons.Default.Engineering, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Koreksi Teknisi",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (repair.status == RepairStatus.DIAMBIL && isDetailAdmin) {
                    val assignedTech = remember(repair.technicianId, repair.technicianName, detailTechnicians) {
                        repair.technicianId?.takeIf { it > 0 }?.let { id ->
                            detailTechnicians.firstOrNull { it.id == id }
                        } ?: repair.technicianName?.trim()?.takeIf { it.isNotBlank() }?.let { name ->
                            detailTechnicians.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
                        }
                    }
                    val workerMode = remember(assignedTech, detailUsers) {
                        assignedTech?.let { EmployeePayrollCalculator.payrollModeFor(it, detailUsers) }
                    }
                    val canAdjustPoints = assignedTech != null && workerMode == PayrollMode.FULL

                    OutlinedButton(
                        onClick = { showPointAdjustmentDialog = true },
                        enabled = canAdjustPoints,
                        shape = RadiusSmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("detail_adjust_points_btn")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (repairAdjustments.isNotEmpty()) {
                                "Sesuaikan Poin (Efektif: $effectivePoints pt)"
                            } else {
                                "Sesuaikan Poin"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!canAdjustPoints) {
                        val disabledMsg = if (assignedTech == null) {
                            "Penyesuaian poin dinonaktifkan: servis belum memiliki teknisi."
                        } else {
                            val roleLabel = if (workerMode == PayrollMode.OWNER) "Owner" else "Kasir"
                            "Penyesuaian poin hanya tersedia untuk teknisi mode FULL (bukan $roleLabel)."
                        }
                        Text(
                            text = disabledMsg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun PointAdjustmentDialog(
    repair: RepairRecord,
    basePoints: Int,
    adjSum: Int,
    effectivePoints: Int,
    adjustments: List<PointAdjustment>,
    onSaveAdjustment: suspend (deltaPoints: Int, reason: String) -> Result<PointAdjustment>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var inputMode by remember { mutableStateOf("DELTA") } // "DELTA" atau "FINAL"
    var valueInput by remember { mutableStateOf("") }
    var reasonInput by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    val parsedDelta: Int? = remember(inputMode, valueInput, effectivePoints) {
        val trimmed = valueInput.trim()
        if (trimmed.isEmpty() || trimmed == "-" || trimmed == "+") {
            null
        } else if (inputMode == "DELTA") {
            trimmed.toIntOrNull()
        } else {
            val targetFinal = trimmed.toIntOrNull()
            if (targetFinal != null && targetFinal >= 0) {
                targetFinal - effectivePoints
            } else {
                null
            }
        }
    }
    val previewFinalPoints = remember(parsedDelta, effectivePoints) {
        if (parsedDelta == null) effectivePoints else (effectivePoints + parsedDelta).coerceAtLeast(0)
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = "Sesuaikan Poin • ${repair.serviceId}",
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Poin Efektif Saat Ini: $effectivePoints pt",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val adjLabel = if (adjSum >= 0) "+$adjSum" else "$adjSum"
                        Text(
                            text = "Poin awal: $basePoints pt • Total penyesuaian: $adjLabel pt",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Penyesuaian dihitung pada minggu tanggal dibuat (bukan minggu servis).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = inputMode == "DELTA",
                        onClick = {
                            inputMode = "DELTA"
                            valueInput = ""
                        },
                        label = { Text("Tambah / Kurangi", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = inputMode == "FINAL",
                        onClick = {
                            inputMode = "FINAL"
                            valueInput = effectivePoints.toString()
                        },
                        label = { Text("Poin Akhir", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = valueInput,
                    onValueChange = { raw ->
                        valueInput = if (inputMode == "DELTA") {
                            raw.filterIndexed { idx, ch ->
                                ch.isDigit() || (idx == 0 && (ch == '-' || ch == '+'))
                            }
                        } else {
                            raw.filter { it.isDigit() }
                        }
                    },
                    label = {
                        Text(
                            if (inputMode == "DELTA") "Perubahan Poin (contoh: 10 atau -5)"
                            else "Target Poin Akhir (minimal 0)"
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_point_adjustment_value")
                )

                val deltaText = when {
                    parsedDelta == null -> "-"
                    parsedDelta > 0 -> "+$parsedDelta pt"
                    else -> "$parsedDelta pt"
                }
                Text(
                    text = "Perubahan: $deltaText -> Poin efektif baru: $previewFinalPoints pt",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (parsedDelta != null && parsedDelta < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it },
                    label = { Text("Alasan Penyesuaian (Wajib)") },
                    minLines = 2,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_point_adjustment_reason")
                )

                if (adjustments.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Riwayat Penyesuaian (${adjustments.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")) }
                    adjustments.forEach { adj ->
                        val signStr = if (adj.deltaPoints >= 0) "+${adj.deltaPoints}" else "${adj.deltaPoints}"
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$signStr pt",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (adj.deltaPoints >= 0) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = dateFmt.format(Date(adj.createdAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = adj.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Oleh: ${adj.createdBy}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val delta = parsedDelta
                    if (delta == null || delta == 0 || reasonInput.isBlank()) return@Button
                    isSaving = true
                    scope.launch {
                        val res = onSaveAdjustment(delta, reasonInput)
                        isSaving = false
                        res.onSuccess {
                            Toast.makeText(context, "Penyesuaian poin disimpan.", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.onFailure { err ->
                            Toast.makeText(context, err.localizedMessage ?: "Gagal menyimpan penyesuaian poin", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = !isSaving && parsedDelta != null && parsedDelta != 0 && reasonInput.isNotBlank(),
                shape = RadiusSmall,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_save_point_adjustment")
            ) {
                Text(if (isSaving) "Menyimpan..." else "Simpan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsAppEditorDialog(
    repair: RepairRecord,
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(0) } // 0: Pesan Kirim, 1: Edit Templat

    // Load initial template and compiled message
    val initialTemplate = remember(repair.status) { viewModel.getWhatsAppTemplate(repair.status) }
    var templateText by remember(repair.status) { mutableStateOf(initialTemplate) }
    
    // We want the compiled message to update if templateText changes
    var finalMessageText by remember(repair.status) {
        mutableStateOf(viewModel.getFormattedWhatsAppMessage(repair.status, repair))
    }

    // Re-calculate compiled message if template is modified/saved or if tab changes
    LaunchedEffect(templateText) {
        val tempRepair = repair
        var partsListStr = ""
        try {
            val arr = JSONArray(tempRepair.usedPartsJson)
            if (arr.length() > 0) {
                partsListStr = "\nSparepart yang perlu diganti:"
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    partsListStr += "\n- ${cleanPartName(obj.getString("name"))} (${obj.getInt("qty")}x)"
                }
            }
        } catch (e: Exception) {}

        val trackingLink = viewModel.resolveTrackingLink(tempRepair)
        val linkDisplay = trackingLink.formattedLinksText().ifBlank { tempRepair.serviceId }
        val webLinkOnly = trackingLink.webPortalUrl ?: trackingLink.customUrl ?: "-"
        val telegramLinkOnly = trackingLink.telegramUrl ?: "-"

        finalMessageText = templateText
            .replace("{nama}", tempRepair.customerName)
            .replace("{customer}", tempRepair.customerName)
            .replace("{customer_name}", tempRepair.customerName)
            .replace("{hp}", tempRepair.deviceModel)
            .replace("{device}", tempRepair.deviceModel)
            .replace("{device_model}", tempRepair.deviceModel)
            .replace("{kerusakan}", tempRepair.damageDescription)
            .replace("{damage}", tempRepair.damageDescription)
            .replace("{damage_description}", tempRepair.damageDescription)
            .replace("{status}", tempRepair.status.label)
            .replace("{diagnosa}", tempRepair.notes ?: "")
            .replace("{notes}", tempRepair.notes ?: "")
            .replace("{biaya_jasa}", viewModel.formatCurrency(tempRepair.serviceFee))
            .replace("{service_fee}", viewModel.formatCurrency(tempRepair.serviceFee))
            .replace("{total}", viewModel.formatCurrency(tempRepair.totalPrice))
            .replace("{total_price}", viewModel.formatCurrency(tempRepair.totalPrice))
            .replace("{suku_cadang}", partsListStr)
            .replace("{parts}", partsListStr)
            .replace("{kode_servis}", tempRepair.serviceId)
            .replace("{service_id}", tempRepair.serviceId)
            .replace("{link_tracking}", linkDisplay)
            .replace("{tracking_url}", linkDisplay)
            .replace("{link_web}", webLinkOnly)
            .replace("{link_telegram}", telegramLinkOnly)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = null,
                    tint = MaterialTheme.extendedColors.success,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "WhatsApp Editor & Preview",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Customer details banner
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        val phoneSuffix = if (repair.customerPhone.isNotBlank()) " (${repair.customerPhone})" else " (Tanpa No. HP)"
                        Text(
                            text = "Pelanggan: ${repair.customerName}$phoneSuffix",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Status Servis: ${repair.status.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Custom Tab/Segment Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RadiusMedium)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = { activeTab = 0 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == 0) MaterialTheme.colorScheme.surface else Color.Transparent,
                            contentColor = if (activeTab == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = if (activeTab == 0) 2.dp else 0.dp
                        ),
                        shape = RadiusSmall,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pesan Siap Kirim", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { activeTab = 1 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == 1) MaterialTheme.colorScheme.surface else Color.Transparent,
                            contentColor = if (activeTab == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = if (activeTab == 1) 2.dp else 0.dp
                        ),
                        shape = RadiusSmall,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit Templat Utama", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (activeTab == 0) {
                    // TAB 0: Send Message Preview & Edit
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Preview & Sunting Pesan Kirim:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = finalMessageText,
                            onValueChange = { finalMessageText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp),
                            shape = RadiusMedium,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = { Text("Ketik pesan di sini...") }
                        )
                        Text(
                            text = "💡 Pesan di atas dapat diedit secara langsung sebelum dikirim untuk pelanggan ini saja.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    // TAB 1: Template Editor
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Edit Templat Status '${repair.status.label}':",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = templateText,
                            onValueChange = { templateText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp),
                            shape = RadiusMedium,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = { Text("Ketik templat dengan placeholder...") }
                        )
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Button(
                                onClick = {
                                    viewModel.saveWhatsAppTemplate(repair.status, templateText)
                                    Toast.makeText(context, "Templat untuk status '${repair.status.label}' berhasil disimpan!", Toast.LENGTH_SHORT).show()
                                },
                                shape = RadiusSmall,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Simpan Templat", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        // Placeholder helper box
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "Placeholder yang tersedia (tulis persis seperti ini):",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("{nama} : Nama Pelanggan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{hp} : Model Handphone", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{kerusakan} : Deskripsi Kerusakan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{status} : Status Servis", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{kode_servis} : Kode Tiket SRV", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{link_web} : Portal Web GitHub", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("{diagnosa} : Hasil Diagnosa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{biaya_jasa} : Biaya Jasa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{total} : Estimasi Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{suku_cadang} : List Sparepart", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{link_tracking} : Semua Link", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("{link_telegram} : Bot Telegram", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.sendWhatsAppMessage(context, repair.customerPhone, finalMessageText)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.extendedColors.success,
                    contentColor = MaterialTheme.extendedColors.onSuccess
                ),
                shape = RadiusMedium
            ) {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.extendedColors.onSuccess)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Kirim WA", fontWeight = FontWeight.Bold, color = MaterialTheme.extendedColors.onSuccess, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text("Batal", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    )
}

// === Receipt helpers and RepairReceiptDialog ===

fun generateRepairReceiptBitmap(
    context: android.content.Context,
    repair: RepairRecord,
    mode: String, // "tanda_terima" or "nota_pengambilan"
    viewModel: AppViewModel,
    warrantyDays: Int
): android.graphics.Bitmap {
    val sName = viewModel.shopName.value.uppercase()
    val sAddress = viewModel.shopAddress.value
    val sPhone = viewModel.shopPhone.value
    val sFooter = viewModel.shopFooter.value
    val kasirName = viewModel.currentUser.value?.name ?: "System"
    
    // Parse parts
    val parsedParts = parseUsedParts(repair.usedPartsJson)
    
    val width = 600
    val margin = 40f
    val contentWidthPx = (width - margin * 2f).toInt()

    val paint = android.graphics.Paint().apply {
        color = android.graphics.Color.BLACK
        isAntiAlias = true
        textSize = 20f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.NORMAL)
    }

    val boldPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.BLACK
        isAntiAlias = true
        textSize = 22f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }

    val titlePaint = android.graphics.Paint().apply {
        color = android.graphics.Color.BLACK
        isAntiAlias = true
        textSize = 28f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }

    val italicPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.DKGRAY
        isAntiAlias = true
        textSize = 17f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.ITALIC)
    }

    val smallUrlPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.DKGRAY
        isAntiAlias = true
        textSize = 14f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.NORMAL)
    }

    fun buildCenteredLayout(text: String, sourcePaint: android.graphics.Paint): android.text.StaticLayout {
        val tp = android.text.TextPaint(sourcePaint).apply {
            textAlign = android.graphics.Paint.Align.LEFT
        }
        return android.text.StaticLayout.Builder.obtain(text, 0, text.length, tp, contentWidthPx)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
            .build()
    }

    val trackingLink = viewModel.resolveTrackingLink(repair)
    val warrantyText = if (warrantyDays == 0) "Tanpa Garansi." else "Garansi servis berlaku selama $warrantyDays hari."
    val scanHint = if (trackingLink.isOnlineUrl) {
        "Scan QR untuk pantau progres online"
    } else {
        "Kode Tiket: ${repair.serviceId}"
    }
    val footerLayout = if (mode != "tanda_terima" && sFooter.isNotBlank()) buildCenteredLayout(sFooter, paint) else null
    val warrantyLayout = if (mode != "tanda_terima") buildCenteredLayout(warrantyText, paint) else null
    val scanHintLayout = buildCenteredLayout(scanHint, italicPaint)
    val extraWrappedHeight = (footerLayout?.height ?: 0) + (warrantyLayout?.height ?: 0) + scanHintLayout.height

    // Generous canvas height; cropped cleanly to final y + bottom padding
    val maxHeight = (if (mode == "tanda_terima") 1600 else 1800) + (parsedParts.size * 70) + extraWrappedHeight + 200

    val bitmap = android.graphics.Bitmap.createBitmap(width, maxHeight, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)

    fun drawCenteredLayout(layout: android.text.StaticLayout, startY: Float): Float {
        canvas.save()
        canvas.translate(margin, startY)
        layout.draw(canvas)
        canvas.restore()
        return startY + layout.height
    }

    var y = 60f
    val dash = "----------------------------------------"
    
    // Header
    canvas.drawText(sName, (width - titlePaint.measureText(sName)) / 2, y, titlePaint)
    y += 35f
    canvas.drawText(sAddress, (width - paint.measureText(sAddress)) / 2, y, paint)
    y += 30f
    canvas.drawText("Telp/WA: $sPhone", (width - paint.measureText("Telp/WA: $sPhone")) / 2, y, paint)
    y += 40f
    
    canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
    y += 35f
    
    if (mode == "tanda_terima") {
        val titleText = "TANDA TERIMA SERVIS"
        canvas.drawText(titleText, (width - boldPaint.measureText(titleText)) / 2, y, boldPaint)
        y += 22f

        // Hero KODE TIKET box
        val boxLeft = margin
        val boxRight = width - margin
        val boxH = 104f
        val boxRect = android.graphics.RectF(boxLeft, y, boxRight, y + boxH)
        val boxBorderPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 3f
            isAntiAlias = true
        }
        val boxLabelPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.DKGRAY
            isAntiAlias = true
            textSize = 16f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val heroCodePaint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            isAntiAlias = true
            textSize = 40f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val maxHeroW = (boxRight - boxLeft) - 48f
        while (heroCodePaint.textSize > 20f && heroCodePaint.measureText(repair.serviceId) > maxHeroW) {
            heroCodePaint.textSize -= 1f
        }
        canvas.drawRoundRect(boxRect, 12f, 12f, boxBorderPaint)
        canvas.drawText("KODE TIKET", width / 2f, y + 28f, boxLabelPaint)
        val fm = heroCodePaint.fontMetrics
        val codeY = y + 36f + ((boxH - 44f) - (fm.ascent + fm.descent)) / 2f
        canvas.drawText(repair.serviceId, width / 2f, codeY, heroCodePaint)
        y += boxH + 34f

        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        canvas.drawText("Tgl Masuk:   $dateStr", margin, y, paint)
        y += 35f

        canvas.drawText("PELANGGAN:", margin, y, boldPaint)
        y += 30f
        canvas.drawText("Nama:        ${repair.customerName}", margin, y, paint)
        y += 30f
        canvas.drawText("Telp/WA:     ${repair.customerPhone.ifBlank { "-" }}", margin, y, paint)
        y += 35f

        canvas.drawText("PERANGKAT & KELUHAN:", margin, y, boldPaint)
        y += 30f
        canvas.drawText("Model HP:    ${repair.deviceModel}", margin, y, paint)
        y += 30f
        if (repair.serialOrImei.isNotBlank()) {
            canvas.drawText("S/N / IMEI:  ${repair.serialOrImei}", margin, y, paint)
            y += 30f
        }
        canvas.drawText("Kerusakan:   ${repair.damageDescription}", margin, y, paint)
        y += 40f

        val dp = repair.downPayment ?: 0.0
        if (dp > 0.0) {
            canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
            y += 35f
            canvas.drawText("DP diterima: ${viewModel.formatCurrency(dp)}", margin, y, boldPaint)
            y += 40f
        }

        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 40f

        // Signatures
        val sigY = y
        canvas.drawText("Pelanggan", margin + 30f, sigY, paint)
        canvas.drawText("Teknisi", width - margin - 120f, sigY, paint)
        y += 90f

        canvas.drawText("(           )", margin + 10f, y, paint)
        canvas.drawText("(  $kasirName  )", width - margin - 140f, y, paint)
        y += 50f

        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 35f

        val footerTip = "Harap bawa tanda terima ini saat mengambil HP."
        canvas.drawText(footerTip, (width - italicPaint.measureText(footerTip)) / 2, y, italicPaint)
        y += 35f
    } else {
        val titleText = "NOTA PELUNASAN SERVIS"
        canvas.drawText(titleText, (width - boldPaint.measureText(titleText)) / 2, y, boldPaint)
        y += 45f
        
        // Receipt Details
        canvas.drawText("No Servis:   #${repair.id}", margin, y, paint)
        y += 30f
        canvas.drawText("Kode Tiket:  ${repair.serviceId}", margin, y, boldPaint)
        y += 30f
        
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        canvas.drawText("Tgl Masuk:   $dateStr", margin, y, paint)
        y += 30f
        val updateDateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.updatedAt))
        canvas.drawText("Tgl Keluar:  $updateDateStr", margin, y, paint)
        y += 35f
        
        canvas.drawText("PELANGGAN:", margin, y, boldPaint)
        y += 30f
        canvas.drawText("Nama:        ${repair.customerName}", margin, y, paint)
        y += 30f
        canvas.drawText("Telp/WA:     ${repair.customerPhone.ifBlank { "-" }}", margin, y, paint)
        y += 35f
        
        canvas.drawText("PERANGKAT:", margin, y, boldPaint)
        y += 30f
        canvas.drawText("Model HP:    ${repair.deviceModel}", margin, y, paint)
        y += 30f
        canvas.drawText("S/N / IMEI:  ${repair.serialOrImei.ifEmpty { "-" }}", margin, y, paint)
        y += 40f
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 35f
        
        canvas.drawText("RINCIAN BIAYA:", margin, y, boldPaint)
        y += 35f
        
        // Service Fee
        val sFeeStr = viewModel.formatCurrency(repair.serviceFee)
        canvas.drawText("Jasa Servis", margin, y, paint)
        canvas.drawText(sFeeStr, width - margin - paint.measureText(sFeeStr), y, boldPaint)
        y += 35f
        
        // Spare parts if any
        parsedParts.forEach { part ->
            val pName = cleanPartName(part.optString("name", "Sparepart"))
            val pQty = part.optInt("qty", 1)
            val pPrice = part.optDouble("sellPrice", 0.0)
            val pTotal = pPrice * pQty
            
            canvas.drawText("- $pName", margin, y, paint)
            y += 28f
            val detailsStr = "  $pQty x ${viewModel.formatCurrency(pPrice)}"
            val totalStr = viewModel.formatCurrency(pTotal)
            canvas.drawText(detailsStr, margin, y, paint)
            canvas.drawText(totalStr, width - margin - paint.measureText(totalStr), y, paint)
            y += 35f
        }
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 35f
        
        // Calculations
        val calculatedTotalPrice = repair.serviceFee + parsedParts.sumOf { it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1) }
        val subtotalStr = viewModel.formatCurrency(calculatedTotalPrice)
        canvas.drawText("Subtotal:", margin, y, paint)
        canvas.drawText(subtotalStr, width - margin - paint.measureText(subtotalStr), y, paint)
        y += 30f
        
        val dpStr = "- " + viewModel.formatCurrency(repair.downPayment ?: 0.0)
        canvas.drawText("DP / Uang Muka:", margin, y, paint)
        canvas.drawText(dpStr, width - margin - paint.measureText(dpStr), y, paint)
        y += 30f
        
        val totalPayment = (calculatedTotalPrice - (repair.downPayment ?: 0.0)).coerceAtLeast(0.0)
        val totalPaymentStr = viewModel.formatCurrency(totalPayment)
        canvas.drawText("TOTAL PELUNASAN:", margin, y, boldPaint)
        canvas.drawText(totalPaymentStr, width - margin - boldPaint.measureText(totalPaymentStr), y, boldPaint)
        y += 45f
        
        // Status LUNAS Banner
        val statusText = "=== L U N A S ==="
        canvas.drawText(statusText, (width - boldPaint.measureText(statusText)) / 2, y, boldPaint)
        y += 45f
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 40f
        
        // Signatures
        val sigY = y
        canvas.drawText("Pelanggan", margin + 30f, sigY, paint)
        canvas.drawText("Kasir/Teknisi", width - margin - 150f, sigY, paint)
        y += 90f
        
        canvas.drawText("(           )", margin + 10f, y, paint)
        canvas.drawText("(  $kasirName  )", width - margin - 160f, y, paint)
        y += 50f
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 18f

        if (footerLayout != null) {
            y = drawCenteredLayout(footerLayout, y) + 10f
        }
        if (warrantyLayout != null) {
            y = drawCenteredLayout(warrantyLayout, y) + 22f
        }
    }

    // Tracking Online QR & 1D Code-128 Barcode section on receipt
    val qrSize = 180
    val qrBitmap = viewModel.generateTrackingQrBitmap(repair, sizePx = qrSize)
    val barcodeWidth = 440
    val barcodeHeight = 82
    val barcodeBitmap = viewModel.generateTrackingBarcodeBitmap(repair, widthPx = barcodeWidth, heightPx = barcodeHeight)

    canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
    y += 32f
    val trackingTitle = "TRACKING STATUS SERVIS ONLINE"
    canvas.drawText(trackingTitle, (width - boldPaint.measureText(trackingTitle)) / 2, y, boldPaint)
    y += 16f

    canvas.drawBitmap(qrBitmap, (width - qrSize) / 2f, y, null)
    y += qrSize + 10f

    y = drawCenteredLayout(scanHintLayout, y) + 14f

    trackingLink.displayLinkItems().forEach { (label, url) ->
        val prefix = when {
            label.contains("GitHub", ignoreCase = true) -> "Web: "
            label.contains("Telegram", ignoreCase = true) -> "TG: "
            else -> ""
        }
        val combined = "$prefix$url"
        val trimmedUrl = if (combined.length > 58) combined.take(55) + "..." else combined
        canvas.drawText(trimmedUrl, (width - smallUrlPaint.measureText(trimmedUrl)) / 2, y, smallUrlPaint)
        y += 20f
    }

    canvas.drawBitmap(barcodeBitmap, (width - barcodeWidth) / 2f, y, null)
    y += barcodeHeight + 24f

    val croppedHeight = y.toInt().coerceIn(400, maxHeight)
    return if (croppedHeight < maxHeight) {
        android.graphics.Bitmap.createBitmap(bitmap, 0, 0, width, croppedHeight)
    } else {
        bitmap
    }
}

fun generateRepairDigitalReceiptBitmap(
    context: android.content.Context,
    repair: RepairRecord,
    mode: String, // "tanda_terima" or "nota_pengambilan"
    viewModel: AppViewModel,
    warrantyDays: Int
): android.graphics.Bitmap {
    val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    val kasirName = viewModel.currentUser.value?.name ?: "System"
    val parsedParts = parseUsedParts(repair.usedPartsJson)
    val dp = repair.downPayment ?: 0.0

    val link = viewModel.resolveTrackingLink(repair)
    val tracking = ReceiptTracking(
        qr = if (link.isOnlineUrl) viewModel.generateTrackingQrBitmap(repair, 440) else null,
        hint = if (link.isOnlineUrl) "Scan QR untuk pantau progres online" else "Tunjukkan kode ini saat mengambil HP",
        links = link.displayLinkItems().map { it.second }.take(2),
        ticketCode = repair.serviceId
    )

    val model = if (mode == "tanda_terima") {
        val summaryRows = mutableListOf(
            ReceiptRow("Telp/WA", repair.customerPhone.ifBlank { "-" })
        )
        if (repair.serialOrImei.isNotBlank()) {
            summaryRows.add(ReceiptRow("S/N / IMEI", repair.serialOrImei))
        }
        if (dp > 0.0) {
            summaryRows.add(ReceiptRow("DP diterima", viewModel.formatCurrency(dp), bold = true))
        }

        ReceiptModel(
            shopName = viewModel.shopName.value,
            shopAddress = viewModel.shopAddress.value,
            shopPhone = viewModel.shopPhone.value,
            title = "TANDA TERIMA SERVIS",
            chipText = "DITERIMA",
            chip = ReceiptChip.INFO,
            number = "",
            dateText = "Tgl Masuk: ${dateFormat.format(Date(repair.createdAt))}",
            partyLabel = "Pelanggan",
            partyName = repair.customerName.ifBlank { "-" },
            lines = listOf(
                ReceiptLine(
                    name = repair.deviceModel.ifBlank { "-" },
                    sub = "Keluhan: ${repair.damageDescription}",
                    amount = ""
                )
            ),
            summary = summaryRows,
            totalLabel = "",
            totalValue = "",
            footerRows = listOf(
                ReceiptRow("Penerima", kasirName)
            ),
            footer = "Harap bawa tanda terima ini saat mengambil HP.",
            tracking = tracking,
            heroTicketCode = repair.serviceId,
            hideNumberMeta = true,
            hideTotalBox = true
        )
    } else {
        val receiptLines = mutableListOf(
            ReceiptLine(
                name = "Jasa Servis",
                amount = viewModel.formatCurrency(repair.serviceFee)
            )
        )
        parsedParts.forEach { part ->
            val pName = cleanPartName(part.optString("name", "Sparepart"))
            val pQty = part.optInt("qty", 1)
            val pPrice = part.optDouble("sellPrice", 0.0)
            receiptLines.add(
                ReceiptLine(
                    name = pName,
                    sub = "$pQty x ${viewModel.formatCurrency(pPrice)}",
                    amount = viewModel.formatCurrency(pPrice * pQty)
                )
            )
        }

        val calculatedTotalPrice = repair.serviceFee + parsedParts.sumOf {
            it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1)
        }
        val totalPayment = (calculatedTotalPrice - dp).coerceAtLeast(0.0)

        val summaryRows = mutableListOf(
            ReceiptRow("Subtotal", viewModel.formatCurrency(calculatedTotalPrice))
        )
        if (dp > 0.0) {
            summaryRows.add(ReceiptRow("Uang Muka (DP)", "- " + viewModel.formatCurrency(dp)))
        }

        val footerRows = mutableListOf(
            ReceiptRow("Model HP", repair.deviceModel.ifBlank { "-" })
        )
        if (repair.serialOrImei.isNotBlank()) {
            footerRows.add(ReceiptRow("S/N / IMEI", repair.serialOrImei))
        }
        footerRows.add(ReceiptRow("Tgl Masuk", dateFormat.format(Date(repair.createdAt))))
        footerRows.add(ReceiptRow("Garansi", if (warrantyDays == 0) "Tanpa Garansi" else "$warrantyDays hari"))
        footerRows.add(ReceiptRow("Kasir", kasirName))

        ReceiptModel(
            shopName = viewModel.shopName.value,
            shopAddress = viewModel.shopAddress.value,
            shopPhone = viewModel.shopPhone.value,
            title = "NOTA PELUNASAN SERVIS",
            chipText = "LUNAS",
            chip = ReceiptChip.LUNAS,
            number = repair.serviceId,
            dateText = dateFormat.format(Date(repair.updatedAt)),
            partyLabel = "Pelanggan",
            partyName = repair.customerName.ifBlank { "-" },
            lines = receiptLines,
            summary = summaryRows,
            totalLabel = "Total Bayar",
            totalValue = viewModel.formatCurrency(totalPayment),
            footerRows = footerRows,
            footer = viewModel.shopFooter.value,
            tracking = tracking
        )
    }

    return renderReceiptBitmap(model)
}

fun shareReceiptAsImage(
    context: android.content.Context,
    repair: RepairRecord,
    bitmap: android.graphics.Bitmap,
    mode: String,
    trackingUrl: String? = null
) {
    try {
        val fileName = "FixPlus_Servis_#${repair.id}_${if (mode == "tanda_terima") "TandaTerima" else "Nota"}.png"
        val receiptsDir = java.io.File(context.cacheDir, "receipts")
        if (!receiptsDir.exists()) receiptsDir.mkdirs()
        val cacheFile = java.io.File(receiptsDir, fileName)
        val outStream = java.io.FileOutputStream(cacheFile)
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, outStream)
        outStream.flush()
        outStream.close()
        
        val authority = "${context.packageName}.fileprovider"
        val imageUri = androidx.core.content.FileProvider.getUriForFile(context, authority, cacheFile)
        
        val messageText = if (mode == "tanda_terima") {
            val cleanTrackingUrl = trackingUrl?.takeIf { it.isNotBlank() }
            if (cleanTrackingUrl != null) {
                "Tanda terima servis ${repair.deviceModel}\nKode Tiket: ${repair.serviceId}\nCek status servis:\n$cleanTrackingUrl"
            } else {
                android.widget.Toast.makeText(
                    context,
                    "Tautan lacak belum tersedia",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                "Tanda terima servis ${repair.deviceModel}\nKode Tiket: ${repair.serviceId}"
            }
        } else {
            "Halo ${repair.customerName}, berikut adalah nota pelunasan digital HP ${repair.deviceModel} Anda."
        }
        
        val shareIntent = android.content.Intent().apply {
            action = android.content.Intent.ACTION_SEND
            type = "image/png"
            putExtra(android.content.Intent.EXTRA_STREAM, imageUri)
            putExtra(android.content.Intent.EXTRA_TEXT, messageText)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        
        val chooser = android.content.Intent.createChooser(shareIntent, "Bagikan Nota via")
        chooser.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
        context.startActivity(chooser)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Gagal membagikan gambar: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

fun shareTrackingCardAsImage(
    context: android.content.Context,
    repair: RepairRecord,
    bitmap: android.graphics.Bitmap,
    trackingUrl: String?
) {
    try {
        val fileName = "FixPlus_Tracking_${repair.serviceId}.png"
        val cacheFile = java.io.File(context.cacheDir, fileName)
        java.io.FileOutputStream(cacheFile).use { outStream ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, outStream)
            outStream.flush()
        }

        val authority = "${context.packageName}.fileprovider"
        val imageUri = androidx.core.content.FileProvider.getUriForFile(context, authority, cacheFile)

        val messageText = if (!trackingUrl.isNullOrBlank()) {
            "Halo ${repair.customerName}, pantau progres servis HP ${repair.deviceModel} (Kode: ${repair.serviceId}) secara online lewat link berikut atau scan QR Code pada kartu:\n$trackingUrl"
        } else {
            "Halo ${repair.customerName}, berikut kartu barcode tiket servis HP ${repair.deviceModel} (Kode: ${repair.serviceId})."
        }

        val shareIntent = android.content.Intent().apply {
            action = android.content.Intent.ACTION_SEND
            type = "image/png"
            putExtra(android.content.Intent.EXTRA_STREAM, imageUri)
            putExtra(android.content.Intent.EXTRA_TEXT, messageText)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = android.content.Intent.createChooser(shareIntent, "Bagikan Kartu Tracking via")
        chooser.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
        context.startActivity(chooser)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Gagal membagikan kartu QR: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

fun getFormattedRepairReceiptText(repair: RepairRecord, mode: String, viewModel: AppViewModel, warrantyDays: Int): String {
    val sName = viewModel.shopName.value.uppercase()
    val sAddress = viewModel.shopAddress.value
    val sPhone = viewModel.shopPhone.value
    val sFooter = viewModel.shopFooter.value
    val kasirName = viewModel.currentUser.value?.name ?: "System"
    val parsedParts = parseUsedParts(repair.usedPartsJson)
    val trackingLink = viewModel.resolveTrackingLink(repair)
    
    val sb = java.lang.StringBuilder()
    sb.append("========= ${sName} ========\n")
    sb.append("$sAddress\n")
    sb.append("Telp/WA: $sPhone\n")
    sb.append("----------------------------------------\n")
    
    if (mode == "tanda_terima") {
        val codeLine = "KODE TIKET: *${repair.serviceId}*"
        val boxBorder = "========================"
        sb.append("*TANDA TERIMA SERVIS*\n\n")
        sb.append("$boxBorder\n")
        sb.append("$codeLine\n")
        sb.append("$boxBorder\n\n")
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        sb.append("Tgl Masuk: $dateStr\n\n")
        sb.append("*PELANGGAN:*\n")
        sb.append("Nama: ${repair.customerName}\n")
        sb.append("Telp: ${repair.customerPhone.ifBlank { "-" }}\n\n")
        sb.append("*PERANGKAT & KELUHAN:*\n")
        sb.append("Model HP: ${repair.deviceModel}\n")
        if (repair.serialOrImei.isNotBlank()) {
            sb.append("S/N / IMEI: ${repair.serialOrImei}\n")
        }
        sb.append("Kerusakan: ${repair.damageDescription}\n\n")
        val dp = repair.downPayment ?: 0.0
        if (dp > 0.0) {
            sb.append("----------------------------------------\n")
            sb.append("*DP diterima: ${viewModel.formatCurrency(dp)}*\n")
        }
        sb.append("----------------------------------------\n")
        sb.append("Harap simpan tanda terima ini untuk pengambilan barang. Terima kasih!")
    } else {
        sb.append("*NOTA PELUNASAN SERVIS*\n\n")
        sb.append("No Servis: #${repair.id}\n")
        sb.append("Kode Tracking: *${repair.serviceId}*\n")
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        val updateDateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.updatedAt))
        sb.append("Tgl Masuk: $dateStr\n")
        sb.append("Tgl Keluar: $updateDateStr\n\n")
        sb.append("*PELANGGAN:*\n")
        sb.append("Nama: ${repair.customerName}\n")
        sb.append("Telp: ${repair.customerPhone.ifBlank { "-" }}\n\n")
        sb.append("*PERANGKAT:*\n")
        sb.append("HP: ${repair.deviceModel}\n")
        sb.append("S/N: ${repair.serialOrImei.ifEmpty { "-" }}\n\n")
        sb.append("----------------------------------------\n")
        sb.append("*RINCIAN BIAYA:*\n")
        sb.append("- Jasa Servis: ${viewModel.formatCurrency(repair.serviceFee)}\n")
        parsedParts.forEach { part ->
            val pName = cleanPartName(part.optString("name", "Sparepart"))
            val pQty = part.optInt("qty", 1)
            val pPrice = part.optDouble("sellPrice", 0.0)
            sb.append("- $pName (${pQty}x): ${viewModel.formatCurrency(pPrice * pQty)}\n")
        }
        sb.append("----------------------------------------\n")
        val calculatedTotalPrice = repair.serviceFee + parsedParts.sumOf { it.optDouble("sellPrice", 0.0) * it.optInt("qty", 1) }
        sb.append("Subtotal: ${viewModel.formatCurrency(calculatedTotalPrice)}\n")
        sb.append("DP / Uang Muka: -${viewModel.formatCurrency(repair.downPayment ?: 0.0)}\n")
        val finalPay = (calculatedTotalPrice - (repair.downPayment ?: 0.0)).coerceAtLeast(0.0)
        sb.append("*TOTAL PELUNASAN: ${viewModel.formatCurrency(finalPay)}*\n")
        sb.append("----------------------------------------\n")
        sb.append("Status: *LUNAS*\n")
        sb.append("$sFooter\n")
        if (warrantyDays == 0) {
            sb.append("Tanpa Garansi.")
        } else {
            sb.append("Garansi servis $warrantyDays hari.")
        }
    }
    val linksText = trackingLink.formattedLinksText()
    if (linksText.isNotBlank()) {
        sb.append("\n\nCek Status Servis Online:\n$linksText")
    }
    sb.append("\n========================================\n")
    return sb.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepairReceiptDialog(
    repair: RepairRecord,
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val selectedMode = "tanda_terima"
    val selectedWarrantyDays = repair.warrantyDays
    
    // Shop profile flow states
    val shopName by viewModel.shopName.collectAsState()
    val shopAddress by viewModel.shopAddress.collectAsState()
    val shopPhone by viewModel.shopPhone.collectAsState()
    val shopFooter by viewModel.shopFooter.collectAsState()
    val trackingConfig by viewModel.onlineTrackingConfig.collectAsState()

    var receiptBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    // Generate digital bitmap preview dynamically when inputs or mode changes
    LaunchedEffect(repair, shopName, shopAddress, shopPhone, shopFooter, trackingConfig) {
        receiptBitmap = generateRepairDigitalReceiptBitmap(context, repair, selectedMode, viewModel, selectedWarrantyDays)
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                val previewBmp = receiptBitmap
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp.asImageBitmap(),
                        contentDescription = "Pratinjau Struk ${repair.serviceId}",
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .aspectRatio(previewBmp.width.toFloat() / previewBmp.height.toFloat())
                            .clip(RadiusMedium)
                            .testTag("receipt_digital_preview"),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.padding(32.dp))
                }

                Spacer(modifier = Modifier.height(16.dp))
                
                // Action Buttons in two rows
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: Bagikan (PNG image) and Teks WA
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                receiptBitmap?.let { bmp ->
                                    val trackingLink = viewModel.resolveTrackingLink(repair)
                                    val trackingUrl = if (trackingLink.isOnlineUrl) trackingLink.displayUrl else null
                                    shareReceiptAsImage(context, repair, bmp, selectedMode, trackingUrl)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.extendedColors.success,
                                contentColor = MaterialTheme.extendedColors.onSuccess
                            ),
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Bagikan", modifier = Modifier.size(14.dp), tint = MaterialTheme.extendedColors.onSuccess)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Bagikan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onSuccess, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val textMsg = getFormattedRepairReceiptText(repair, selectedMode, viewModel, selectedWarrantyDays)
                                viewModel.sendWhatsAppMessage(context, repair.customerPhone, textMsg)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.extendedColors.success,
                                contentColor = MaterialTheme.extendedColors.onSuccess
                            ),
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Teks WA", modifier = Modifier.size(14.dp), tint = MaterialTheme.extendedColors.onSuccess)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Teks WA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onSuccess, maxLines = 1)
                        }
                    }

                    // Row 2: Simpan Galeri and Cetak
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                receiptBitmap?.let { bmp ->
                                    saveBitmapToGallery(context, bmp, "FixPlus_Servis_#${repair.id}")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Simpan Galeri", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Simpan Galeri", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        
                        Button(
                            onClick = {
                                try {
                                    val thermalBmp = generateRepairReceiptBitmap(context, repair, selectedMode, viewModel, selectedWarrantyDays)
                                    val printHelper = androidx.print.PrintHelper(context)
                                    printHelper.scaleMode = androidx.print.PrintHelper.SCALE_MODE_FIT
                                    printHelper.printBitmap("FixPlus_Servis_#${repair.id}", thermalBmp)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Gagal mencetak: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = "Cetak", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cetak", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RadiusMedium
                ) {
                    Text("Selesai & Tutup")
                }
            }
        }
    }
}

@Composable
fun RepairDashedDivider() {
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

fun saveBitmapToGallery(context: android.content.Context, bitmap: android.graphics.Bitmap, filenamePrefix: String) {
    try {
        val filename = "${filenamePrefix}_${System.currentTimeMillis()}.png"
        val contentValues = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/png")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/FixPlus")
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            android.widget.Toast.makeText(context, "Struk berhasil disimpan ke Galeri Foto!", android.widget.Toast.LENGTH_LONG).show()
        } else {
            android.widget.Toast.makeText(context, "Gagal menyimpan ke Galeri.", android.widget.Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

@Composable
fun FormSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = true,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    subtitle: String? = null,
    headerTestTag: String? = null,
    content: @Composable () -> Unit
) {
    var internalExpanded by remember { mutableStateOf(initiallyExpanded) }
    val isExpanded = expanded ?: internalExpanded
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RadiusMedium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (collapsible) {
                            Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    if (onExpandedChange != null) {
                                        onExpandedChange(!isExpanded)
                                    } else {
                                        internalExpanded = !internalExpanded
                                    }
                                }
                        } else Modifier
                    )
                    .then(if (headerTestTag != null) Modifier.testTag(headerTestTag) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = if (collapsible) 8.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (collapsible) {
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(if (isExpanded) 180f else 0f)
                    )
                }
            }
            if (!collapsible || isExpanded) {
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

enum class SparePartSortKey { NAMA, HARGA, STOK }

@Composable
fun SparePartSelectionDialog(
    viewModel: AppViewModel,
    onSelect: (SparePart) -> Unit,
    onDismiss: () -> Unit
) {
    val parts by viewModel.spareParts.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var sortKey by remember { mutableStateOf(SparePartSortKey.NAMA) }
    var sortAscending by remember { mutableStateOf(true) }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isSortExpanded by remember { mutableStateOf(false) }
    
    val filtered = remember(searchQuery, sortKey, sortAscending, parts) {
        parts.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.sku.contains(searchQuery, ignoreCase = true)
        }.let { list ->
            val sorted = when (sortKey) {
                SparePartSortKey.NAMA -> list.sortedBy { it.name.lowercase() }
                SparePartSortKey.HARGA -> list.sortedBy { it.sellPrice }
                SparePartSortKey.STOK -> list.sortedBy { it.stock }
            }
            if (sortAscending) sorted else sorted.reversed()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isSearchExpanded) {
                        Text(
                            text = "Pilih Sparepart",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        
                        IconButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("dialog_search_icon_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Cari Sparepart",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari Sparepart atau SKU...", style = MaterialTheme.typography.bodyMedium) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Cari", modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { 
                                            searchQuery = "" 
                                        }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(onClick = { 
                                        isSearchExpanded = false 
                                        searchQuery = ""
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dialog_search_parts_input")
                        )
                    }
                    
                    Spacer(modifier = Modifier.width(4.dp))
                    
                    Box {
                        IconButton(
                            onClick = { isSortExpanded = true },
                            modifier = Modifier.testTag("dialog_sort_icon_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = "Sortir",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (sortAscending) "▲" else "▼",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                            }
                        }
                        
                        DropdownMenu(
                            expanded = isSortExpanded,
                            onDismissRequest = { isSortExpanded = false },
                            modifier = Modifier.widthIn(min = 160.dp, max = 240.dp)
                        ) {
                            listOf(
                                SparePartSortKey.NAMA to "Nama",
                                SparePartSortKey.HARGA to "Harga",
                                SparePartSortKey.STOK to "Stok"
                            ).forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (sortKey == key) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Terpilih",
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.width(16.dp))
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(text = label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            
                                            IconButton(
                                                onClick = {
                                                    sortKey = key
                                                    sortAscending = true
                                                    isSortExpanded = false
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ArrowUpward,
                                                    contentDescription = "Naik",
                                                    tint = if (sortKey == key && sortAscending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            
                                            IconButton(
                                                onClick = {
                                                    sortKey = key
                                                    sortAscending = false
                                                    isSortExpanded = false
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDownward,
                                                    contentDescription = "Turun",
                                                    tint = if (sortKey == key && !sortAscending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        sortKey = key
                                        isSortExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.width(4.dp))
                    
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // List of spare parts
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Tidak ada sparepart cocok.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered) { part ->
                            val isOutOfStock = part.stock <= 0
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isOutOfStock) {
                                        onSelect(part)
                                    }
                                    .testTag("repair_part_card_${part.sku}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isOutOfStock) {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                                shape = RadiusMedium
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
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
                                                        } else if (part.stock <= 2) {
                                                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f)
                                                        } else {
                                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                        },
                                                        RoundedCornerShape(4.dp)
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Stok: ${part.stock}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    color = if (isOutOfStock) {
                                                        MaterialTheme.colorScheme.onErrorContainer
                                                    } else if (part.stock <= 2) {
                                                        MaterialTheme.colorScheme.onTertiaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    }
                                                )
                                            }
                                            Text(
                                                text = "SKU: ${part.sku}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                        }
                                    }
                                    
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = viewModel.formatCurrency(part.sellPrice),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isOutOfStock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        
                                        if (!isOutOfStock) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .background(MaterialTheme.colorScheme.primaryContainer, RadiusMedium)
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = "Pilih",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                }
            }
        }
    }
}

@Composable
fun ExternalPartRowCard(
    extPart: ExternalPart,
    viewModel: AppViewModel,
    onEdit: () -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f), RadiusSmall)
            .clickable { onEdit() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    extPart.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "Toko Lain",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "Beli: ${viewModel.formatCurrency(extPart.costPrice)} | Jual: ${viewModel.formatCurrency(extPart.sellPrice)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Subtotal: ${viewModel.formatCurrency(extPart.sellPrice * extPart.qty)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDecrement, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Remove, contentDescription = "Kurangi jumlah", modifier = Modifier.size(16.dp))
            }
            Text("${extPart.qty}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 2.dp))
            IconButton(onClick = onIncrement, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Tambah jumlah", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Edit, contentDescription = "Edit sparepart", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Hapus sparepart", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun ExternalPartInputDialog(
    initialPart: ExternalPart?,
    viewModel: AppViewModel,
    onSave: (ExternalPart) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var partName by remember(initialPart) { mutableStateOf(initialPart?.name ?: "") }
    var costPriceInput by remember(initialPart) {
        mutableStateOf(if (initialPart != null) initialPart.costPrice.toLong().coerceAtLeast(0L).toString().take(12) else "")
    }
    var sellPriceInput by remember(initialPart) {
        mutableStateOf(if (initialPart != null) initialPart.sellPrice.toLong().coerceAtLeast(0L).toString().take(12) else "")
    }
    var qtyInput by remember(initialPart) {
        mutableStateOf((initialPart?.qty ?: 1).toString())
    }

    val previewCost = costPriceInput.toDoubleOrNull() ?: 0.0
    val previewSell = sellPriceInput.toDoubleOrNull() ?: 0.0
    val previewQty = (qtyInput.toIntOrNull() ?: 0).coerceAtLeast(0)
    val totalBuy = previewCost * previewQty
    val totalSell = previewSell * previewQty
    val estimatedProfit = totalSell - totalBuy

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialPart == null) "Sparepart dari Toko Lain" else "Edit Sparepart Toko Lain",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = partName,
                    onValueChange = { partName = it },
                    label = { Text("Nama Sparepart") },
                    placeholder = { Text("Contoh: LCD iPhone 11 Original") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ext_part_name_input"),
                    shape = RadiusMedium
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = costPriceInput,
                        onValueChange = { value -> costPriceInput = filterMoneyDigits(value) },
                        label = { Text("Harga Beli (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        visualTransformation = ThousandsVisualTransformation.Default,
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("ext_part_cost_input"),
                        shape = RadiusMedium
                    )
                    OutlinedTextField(
                        value = sellPriceInput,
                        onValueChange = { value -> sellPriceInput = filterMoneyDigits(value) },
                        label = { Text("Harga Jual (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        visualTransformation = ThousandsVisualTransformation.Default,
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("ext_part_sell_input"),
                        shape = RadiusMedium
                    )
                }

                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = { value -> qtyInput = value.filter { it.isDigit() } },
                    label = { Text("Jumlah (Qty)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ext_part_qty_input"),
                    shape = RadiusMedium
                )

                if (previewQty > 0 && (previewCost > 0 || previewSell > 0)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Harga Beli:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(viewModel.formatCurrency(totalBuy), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Harga Jual:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(viewModel.formatCurrency(totalSell), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Estimasi Margin:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = viewModel.formatCurrency(estimatedProfit),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (estimatedProfit >= 0) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            BentoButton(
                text = "Simpan",
                onClick = {
                    val trimmedName = partName.trim()
                    val cost = costPriceInput.toDoubleOrNull()
                    val sell = sellPriceInput.toDoubleOrNull()
                    val qty = qtyInput.toIntOrNull()
                    when {
                        trimmedName.isEmpty() -> {
                            Toast.makeText(context, "Nama sparepart wajib diisi!", Toast.LENGTH_SHORT).show()
                        }
                        cost == null -> {
                            Toast.makeText(context, "Harga beli wajib diisi!", Toast.LENGTH_SHORT).show()
                        }
                        sell == null || sell <= 0.0 -> {
                            Toast.makeText(context, "Harga jual wajib diisi dan lebih dari 0!", Toast.LENGTH_SHORT).show()
                        }
                        qty == null || qty <= 0 -> {
                            Toast.makeText(context, "Jumlah sparepart minimal 1!", Toast.LENGTH_SHORT).show()
                        }
                        else -> {
                            onSave(
                                ExternalPart(
                                    name = trimmedName,
                                    costPrice = cost,
                                    sellPrice = sell,
                                    qty = qty
                                )
                            )
                        }
                    }
                },
                modifier = Modifier.testTag("save_ext_part_btn")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

private const val FILTER_CANCELLED_NOT_PICKED_UP = "Batal, belum diambil"

private fun isCancelledOrUnrepairable(status: RepairStatus): Boolean =
    status == RepairStatus.DIBATALKAN || status == RepairStatus.TIDAK_BISA

private fun formatCancelledPickupDate(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale("id", "ID")).format(Date(millis))

@Composable
private fun CancelledPickupBadge(
    pickedUpAt: Long?,
    modifier: Modifier = Modifier
) {
    val ext = MaterialTheme.extendedColors
    val isPickedUp = pickedUpAt != null
    val bgColor = if (isPickedUp) ext.successContainer else ext.warningContainer
    val fgColor = if (isPickedUp) ext.onSuccessContainer else ext.onWarningContainer
    val label = if (pickedUpAt != null) {
        "Sudah Diambil ${formatCancelledPickupDate(pickedUpAt)}"
    } else {
        "Belum Diambil"
    }
    Surface(
        shape = RadiusSmall,
        color = bgColor,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun repairStatusColors(status: RepairStatus): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    return when (status) {
        RepairStatus.ANTRI -> cs.primaryContainer to cs.onPrimaryContainer
        RepairStatus.DIAGNOSA -> cs.secondaryContainer to cs.onSecondaryContainer
        RepairStatus.KONFIRMASI -> ext.warningContainer to ext.onWarningContainer
        RepairStatus.DIBATALKAN, RepairStatus.TIDAK_BISA -> ext.errorContainer to ext.onErrorContainer
        RepairStatus.DISETUJUI -> ext.infoContainer to ext.onInfoContainer
        RepairStatus.DIKERJAKAN -> cs.tertiaryContainer to cs.onTertiaryContainer
        RepairStatus.MENUNGGU_SPAREPART -> ext.warningContainer to ext.onWarningContainer
        RepairStatus.SELESAI -> ext.successContainer to ext.onSuccessContainer
        RepairStatus.DIAMBIL -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
}

@Composable
private fun RepairPointsRecapDialog(
    repairs: List<RepairRecord>,
    technicians: List<Technician>,
    users: List<User>,
    payrollConfig: PayrollConfig,
    pointAdjustments: List<PointAdjustment> = emptyList(),
    periodLabel: String,
    onDismiss: () -> Unit
) {
    val fullTechnicians = remember(technicians, users) {
        technicians.filter { EmployeePayrollCalculator.isFullModeTechnician(it, users) }
    }
    val completedRepairs = remember(repairs, technicians, users) {
        repairs.filter {
            EmployeePayrollCalculator.isCompletedStatus(it.status) &&
                EmployeePayrollCalculator.resolveFullModeWorkerForRepair(it, technicians, users) != null
        }
    }
    data class TechPointRow(
        val name: String,
        val completedCount: Int,
        val warrantyCount: Int,
        val totalPoints: Int
    )
    val summaryRows = remember(completedRepairs, fullTechnicians, technicians, users, payrollConfig, pointAdjustments) {
        val grouped = linkedMapOf<String, TechPointRow>()
        fullTechnicians.forEach { t ->
            grouped["id_${t.id}"] = TechPointRow(
                name = t.name,
                completedCount = 0,
                warrantyCount = 0,
                totalPoints = 0
            )
        }
        completedRepairs.forEach { r ->
            val match = EmployeePayrollCalculator.resolveFullModeWorkerForRepair(r, technicians, users)
                ?: return@forEach
            val prev = grouped[match.key] ?: TechPointRow(match.displayName, 0, 0, 0)
            val pts = EmployeePayrollCalculator.calculateEffectiveServicePoints(r, pointAdjustments, payrollConfig)
            grouped[match.key] = prev.copy(
                completedCount = prev.completedCount + 1,
                warrantyCount = prev.warrantyCount + if (r.isWarrantyClaim) 1 else 0,
                totalPoints = prev.totalPoints + pts
            )
        }
        grouped.values
            .filter { it.completedCount > 0 || fullTechnicians.any { t -> t.name.equals(it.name, ignoreCase = true) } }
            .sortedByDescending { it.totalPoints }
    }
    val grandTotalPoints = remember(summaryRows) { summaryRows.sumOf { it.totalPoints } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Rekap Poin Servis",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Periode: $periodLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RadiusMedium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Total Poin Tercatat",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${completedRepairs.size} servis selesai",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Text(
                            text = "$grandTotalPoints poin",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (summaryRows.isEmpty()) {
                    Text(
                        text = "Belum ada servis selesai atau data teknisi di periode ini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    summaryRows.forEach { row ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = row.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append("${row.completedCount} unit selesai")
                                            if (row.warrantyCount > 0) {
                                                append(" • ${row.warrantyCount} garansi (0 poin)")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = RadiusSmall,
                                    color = MaterialTheme.extendedColors.successContainer
                                ) {
                                    Text(
                                        text = "${row.totalPoints} pt",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.extendedColors.onSuccessContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_close_points_recap")
            ) {
                Text("Tutup")
            }
        }
    )
}

private data class PendingSelesaiTechPicker(
    val subtitle: String,
    val onConfirm: (techId: Int?, techName: String) -> Unit
)

@Composable
private fun MandatorySelesaiTechnicianDialog(
    subtitle: String,
    technicians: List<Technician>,
    users: List<User>,
    onConfirm: (techId: Int?, techName: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTechId by remember { mutableStateOf<Int?>(null) }
    var workerInput by remember { mutableStateOf("") }
    val workerOptions = remember(technicians, users) {
        EmployeePayrollCalculator.eligibleRepairWorkers(technicians, users)
    }
    val cleanedInput = workerInput.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("dialog_mandatory_selesai_technician"),
        title = {
            Text(
                text = "Pilih Teknisi (Wajib)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = workerInput,
                    onValueChange = { typed ->
                        workerInput = typed
                        selectedTechId = workerOptions.firstOrNull { (_, name) ->
                            name.equals(typed.trim(), ignoreCase = true)
                        }?.first ?: technicians.firstOrNull {
                            it.name.trim().equals(typed.trim(), ignoreCase = true)
                        }?.id
                    },
                    label = { Text("Teknisi Pengerja (Wajib)") },
                    placeholder = { Text("Pilih teknisi dari daftar di bawah") },
                    isError = workerInput.isNotEmpty() && cleanedInput.isEmpty(),
                    singleLine = true,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_selesai_mandatory_worker")
                )
                if (workerOptions.isNotEmpty()) {
                    Text(
                        text = "Daftar Teknisi:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        workerOptions.forEachIndexed { idx, (techId, name) ->
                            val isSelected = cleanedInput.equals(name, ignoreCase = true)
                            Surface(
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                shape = RadiusMedium,
                                border = if (isSelected) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        selectedTechId = techId
                                        workerInput = name
                                    }
                                    .testTag("selesai_worker_option_$idx")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Dipilih",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = cleanedInput.isNotEmpty(),
                onClick = {
                    val resolvedId = selectedTechId ?: technicians.firstOrNull {
                        it.name.trim().equals(cleanedInput, ignoreCase = true)
                    }?.id
                    onConfirm(resolvedId, cleanedInput)
                },
                shape = RadiusSmall,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_confirm_selesai_mandatory_worker")
            ) {
                Text("Simpan & Selesai", maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal", maxLines = 1)
            }
        }
    )
}

@Composable
private fun CorrectTechnicianDialog(
    repair: RepairRecord,
    technicians: List<Technician>,
    users: List<User>,
    onConfirm: suspend (newTechId: Int?, newTechName: String, reason: String) -> Result<RepairRecord>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workerOptions = remember(technicians, users) {
        EmployeePayrollCalculator.eligibleRepairWorkers(technicians, users)
    }
    val currentTechName = repair.technicianName?.trim().orEmpty()
    val currentTechId = repair.technicianId?.takeIf { it > 0 }
    var selectedTechId by remember(repair.id) { mutableStateOf<Int?>(null) }
    var selectedTechName by remember(repair.id) { mutableStateOf("") }
    var reasonInput by remember(repair.id) { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    val reasonTrimmed = reasonInput.trim()
    val hasValidSelection = selectedTechName.trim().isNotEmpty()
    val hadNoTechnician = !RepairListHelper.hasAssignedTechnician(repair)

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        modifier = Modifier.testTag("dialog_correct_technician"),
        title = {
            Text(
                text = "Koreksi Teknisi",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${repair.serviceId} • ${repair.deviceModel}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Teknisi saat ini: ${currentTechName.ifBlank { "Tanpa Teknisi" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RadiusSmall,
                    color = MaterialTheme.extendedColors.infoContainer
                ) {
                    val infoMsg = when {
                        repair.isWarrantyClaim -> "Tiket klaim garansi tetap bernilai 0 poin."
                        hadNoTechnician -> "Tiket tanpa teknisi akan mendapat poin katalog pada minggu berjalan."
                        else -> "Status, biaya, dan sparepart tetap. Poin mengikuti status pembayaran minggu asal."
                    }
                    Text(
                        text = infoMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.extendedColors.onInfoContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                Text(
                    text = "Pilih Teknisi Baru (Wajib):",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (workerOptions.isEmpty()) {
                    Text(
                        text = "Belum ada daftar teknisi aktif.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 190.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        workerOptions.forEachIndexed { idx, (techId, name) ->
                            val isCurrent = (currentTechId != null && techId != null && currentTechId == techId) ||
                                (currentTechName.isNotBlank() && currentTechName.equals(name, ignoreCase = true))
                            val isSelected = !isCurrent && selectedTechName.trim().equals(name, ignoreCase = true)
                            Surface(
                                color = when {
                                    isCurrent -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                shape = RadiusMedium,
                                border = if (isSelected) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .then(
                                        if (!isCurrent) {
                                            Modifier.clickable {
                                                selectedTechId = techId
                                                selectedTechName = name
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .testTag("correct_tech_option_$idx")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isCurrent) "$name (Saat ini)" else name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isCurrent -> MaterialTheme.colorScheme.onSurfaceVariant
                                            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Dipilih",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it },
                    label = { Text("Alasan koreksi (wajib)") },
                    placeholder = { Text("Contoh: Salah input nama teknisi saat penyerahan") },
                    isError = reasonInput.isNotEmpty() && reasonTrimmed.isEmpty(),
                    supportingText = if (reasonTrimmed.isEmpty()) {
                        { Text("Alasan wajib diisi.") }
                    } else {
                        null
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = RadiusSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("correct_tech_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                enabled = hasValidSelection && reasonTrimmed.isNotEmpty() && !isSubmitting,
                onClick = {
                    if (isSubmitting || !hasValidSelection || reasonTrimmed.isEmpty()) return@Button
                    isSubmitting = true
                    scope.launch {
                        try {
                            val res = onConfirm(selectedTechId, selectedTechName.trim(), reasonTrimmed)
                            res.onSuccess {
                                Toast.makeText(context, "Teknisi berhasil dikoreksi", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: "Gagal mengoreksi teknisi",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } finally {
                            isSubmitting = false
                        }
                    }
                },
                shape = RadiusSmall,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_correct_technician_btn")
            ) {
                Text(if (isSubmitting) "Menyimpan..." else "Simpan Koreksi", maxLines = 1)
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = !isSubmitting,
                onClick = onDismiss,
                shape = RadiusSmall,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal", maxLines = 1)
            }
        }
    )
}






package com.example.ui.feature.repair

import com.example.ui.*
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
import androidx.compose.foundation.text.KeyboardActions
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
// 2. REPAIR SECTION (SERVIS HP & NOTIFICATION)
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepairSection(
    viewModel: AppViewModel,
    isTablet: Boolean,
    onCheckoutRepair: (RepairRecord) -> Unit
) {
    val context = LocalContext.current
    val repairs by viewModel.repairs.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isUserAdmin = currentUser?.role == "Admin"
    val repairsToShow = remember(repairs, isUserAdmin) {
        if (isUserAdmin) repairs else repairs.filter { it.status != RepairStatus.DIAMBIL }
    }
    val customers by viewModel.customers.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val spareParts by viewModel.spareParts.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var searchRepairQuery by remember { mutableStateOf("") }
    var appliedSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selectedRepairDetail by remember { mutableStateOf<RepairRecord?>(null) }
    var deleteConfirmRepair by remember { mutableStateOf<RepairRecord?>(null) }

    val statuses = remember { RepairStatus.values().toList() }
    val visibleStatuses = remember(repairsToShow) {
        statuses.filter { status -> repairsToShow.any { it.status == status } }
    }
    val tabsList = remember(visibleStatuses) {
        listOf("Semua") + visibleStatuses.map { it.label }
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabsList.size })
    val selectedFilterStatus = tabsList.getOrNull(pagerState.currentPage) ?: "Semua"

    // Dialog Input states
    val coroutineScope = rememberCoroutineScope()
    var editRepairId by remember { mutableStateOf(0) }
    var inputCustomerId by remember { mutableStateOf(0) }
    var inputDeviceModel by remember { mutableStateOf("") }
    var inputSerialImei by remember { mutableStateOf("") }
    var inputDamage by remember { mutableStateOf("") }
    var inputStatus by remember { mutableStateOf(RepairStatus.ANTRI) }
    var originalStatus by remember { mutableStateOf(RepairStatus.ANTRI) }
    var showRollbackAuthDialog by remember { mutableStateOf(false) }
    var pendingRollbackStatus by remember { mutableStateOf(RepairStatus.ANTRI) }
    var inputTechnicianId by remember { mutableStateOf<Int?>(null) }
    var inputServiceFee by remember { mutableStateOf("") }
    var inputNotes by remember { mutableStateOf("") }
    val selectedPartsList = remember { mutableStateListOf<Pair<SparePart, Int>>() } // Part to Quantity

    // Autocomplete states for selecting customer
    var customerSearchQuery by remember { mutableStateOf("") }
    var newCustomerPhone by remember { mutableStateOf("") }
    var isNewCustomer by remember { mutableStateOf(false) }
    var showCustomerSelectDialog by remember { mutableStateOf(false) }
    var isQuickService by remember { mutableStateOf(false) }
    var inputDifficulty by remember { mutableStateOf("Sedang") }
    var inputEstimatedCost by remember { mutableStateOf("") }
    var inputDownPayment by remember { mutableStateOf("") }
    var inputEstimatedCompletionTime by remember { mutableStateOf("") }

    // Quick status update dialog states
    var activeStatusUpdateRepair by remember { mutableStateOf<RepairRecord?>(null) }
    var showDiagnosisDialog by remember { mutableStateOf(false) }
    var showStandardConfirmDialog by remember { mutableStateOf(false) }
    var showConfirmationStatusDialog by remember { mutableStateOf(false) }

    var diagNotes by remember { mutableStateOf("") }
    var diagServiceFee by remember { mutableStateOf("") }
    val diagSelectedParts = remember { mutableStateListOf<Pair<SparePart, Int>>() }

    val onStatusClick: (RepairRecord) -> Unit = { repair ->
        if (repair.status == RepairStatus.DIAMBIL) {
            Toast.makeText(context, "Transaksi ini sudah diambil & lunas pembayaran. Status terkunci!", Toast.LENGTH_SHORT).show()
        } else {
            activeStatusUpdateRepair = repair
            when (repair.status) {
                RepairStatus.ANTRI -> {
                    showStandardConfirmDialog = true
                }
                RepairStatus.DIAGNOSA -> {
                    diagNotes = repair.notes
                    diagServiceFee = if (repair.serviceFee > 0) repair.serviceFee.toInt().toString() else ""
                    diagSelectedParts.clear()
                    try {
                        val arr = JSONArray(repair.usedPartsJson)
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val pId = obj.getInt("partId")
                            val pQty = obj.getInt("qty")
                            val exactPart = spareParts.find { it.id == pId }
                            if (exactPart != null) {
                                diagSelectedParts.add(exactPart to pQty)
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
                        onValueChange = { searchRepairQuery = it },
                        placeholder = { Text("Cari Pelanggan, HP, atau ID...", fontSize = 13.sp) },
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_repair_input")
                    )
                }
                
                Spacer(modifier = Modifier.width(8.dp))
                
                var showEstimationDialog by remember { mutableStateOf(false) }
                
                Button(
                    onClick = { showEstimationDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cek Estimasi", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                
                if (showEstimationDialog) {
                    PriceEstimationDialog(
                        viewModel = viewModel,
                        repairs = repairs,
                        onDismiss = { showEstimationDialog = false }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Horizontal Status Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    edgePadding = 0.dp,
                    divider = {}
                ) {
                    tabsList.forEachIndexed { index, tabTitle ->
                        val count = if (tabTitle == "Semua") repairsToShow.size else repairsToShow.count { it.status.label == tabTitle }
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            text = { Text("$tabTitle ($count)") }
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
                        (pageStatus == "Semua" || it.status.label == pageStatus) &&
                        (appliedSearchQuery.isEmpty() ||
                         it.customerName.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.deviceModel.contains(appliedSearchQuery, ignoreCase = true) ||
                         it.id.toString() == appliedSearchQuery)
                    }
                }

                if (pageRepairs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(64.dp), tint = Color.Gray)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Belum ada riwayat servis untuk kriteria ini.", color = Color.Gray)
                        }
                    }
                } else {
                    val groupedRepairs = remember(pageRepairs) {
                        pageRepairs.groupBy { repair ->
                            SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("id", "ID")).format(Date(repair.createdAt))
                        }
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
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 12.sp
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
                                    onEdit = {
                                        editRepairId = repair.id
                                        inputCustomerId = repair.customerId ?: 0
                                        inputDeviceModel = repair.deviceModel
                                        inputSerialImei = repair.serialOrImei
                                        inputDamage = repair.damageDescription
                                        inputStatus = repair.status
                                        originalStatus = repair.status
                                        inputTechnicianId = repair.technicianId
                                        inputServiceFee = repair.serviceFee.toInt().toString()
                                        inputNotes = repair.notes
                                        inputDifficulty = repair.difficulty
                                        inputEstimatedCost = if (repair.estimatedCost != null && repair.estimatedCost!! > 0.0) repair.estimatedCost!!.toInt().toString() else ""
                                        inputDownPayment = if (repair.downPayment != null && repair.downPayment!! > 0.0) repair.downPayment!!.toInt().toString() else ""
                                        inputEstimatedCompletionTime = repair.estimatedCompletionTime
                                        selectedPartsList.clear()
                                        customerSearchQuery = repair.customerName
                                        isNewCustomer = false
                                        newCustomerPhone = ""
                                        try {
                                            val arr = JSONArray(repair.usedPartsJson)
                                            for (i in 0 until arr.length()) {
                                                val obj = arr.getJSONObject(i)
                                                val pId = obj.getInt("partId")
                                                val pQty = obj.getInt("qty")
                                                val exactPart = spareParts.find { it.id == pId }
                                                if (exactPart != null) {
                                                    selectedPartsList.add(exactPart to pQty)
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
                inputCustomerId = if (customers.isNotEmpty()) customers.first().id else 0
                inputDeviceModel = ""
                inputSerialImei = ""
                inputDamage = ""
                inputStatus = RepairStatus.ANTRI
                originalStatus = RepairStatus.ANTRI
                inputTechnicianId = if (technicians.isNotEmpty()) technicians.first().id else null
                inputServiceFee = "50000"
                inputNotes = ""
                inputEstimatedCost = ""
                inputDownPayment = ""
                inputEstimatedCompletionTime = ""
                selectedPartsList.clear()
                customerSearchQuery = ""
                isNewCustomer = false
                newCustomerPhone = ""
                isQuickService = false
                inputDifficulty = "Sedang"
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
                            text = if (editRepairId == 0) "Catat Servis HP Baru" else "Edit Detail Servis",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Customer Selector Row
                            item {
                                Text("Pilih / Cari Pelanggan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = if (customerSearchQuery.isEmpty()) "Belum Memilih Pelanggan" else customerSearchQuery,
                                        onValueChange = { },
                                        readOnly = true,
                                        placeholder = { Text("Klik Cari Pelanggan...") },
                                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        textStyle = LocalTextStyle.current.copy(fontWeight = FontWeight.Bold, color = if (customerSearchQuery.isEmpty()) Color.Gray else Color.Black)
                                    )
                                    
                                    Button(
                                        onClick = { showCustomerSelectDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("choose_customer_btn")
                                    ) {
                                        Text("Pilih/Cari")
                                    }
                                }
                                
                                if (inputCustomerId > 0) {
                                    val matched = customers.find { it.id == inputCustomerId }
                                    if (matched != null) {
                                        Text(
                                            text = "Pelanggan Terdaftar: ${matched.phone}",
                                            fontSize = 12.sp,
                                            color = Color(0xFF006D32),
                                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Device model
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedTextField(
                                        value = inputDeviceModel,
                                        onValueChange = { inputDeviceModel = it },
                                        label = { Text("Model HP (Contoh: iPhone 11 Pro)") },
                                        modifier = Modifier.fillMaxWidth()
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
                                            finalSuggestions.take(4) // Show popular quick models when empty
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
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                                    .clickable { inputDeviceModel = dev }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(dev, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }

                            // Damage description
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedTextField(
                                        value = inputDamage,
                                        onValueChange = { inputDamage = it },
                                        label = { Text("Deskripsi Kerusakan") },
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 3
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
                                            finalSuggestions.take(4) // Show common damage categories when empty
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
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                                    .clickable { inputDamage = dmg }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(dmg, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }

                            // Estimasi Biaya Total / Biaya Jasa Servis
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = inputEstimatedCost,
                                        onValueChange = { inputEstimatedCost = it },
                                        label = { Text("Estimasi Biaya Total (Rp)") },
                                        leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    
                                    if (editRepairId != 0 || isQuickService) {
                                        OutlinedTextField(
                                            value = inputServiceFee,
                                            onValueChange = { inputServiceFee = it },
                                            label = { Text("Biaya Jasa Servis (Rp)") },
                                            leadingIcon = { Icon(Icons.Default.Build, contentDescription = null) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }

                            // DP / Down Payment
                            item {
                                OutlinedTextField(
                                    value = inputDownPayment,
                                    onValueChange = { inputDownPayment = it },
                                    label = { Text("DP / Down Payment jika ada (Rp)") },
                                    leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            // Estimasi Tanggal & Jam Selesai
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = inputEstimatedCompletionTime,
                                        onValueChange = { inputEstimatedCompletionTime = it },
                                        label = { Text("Estimasi Tanggal & Jam Selesai") },
                                        leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                                        placeholder = { Text("Contoh: Besok Jam 17:00 atau dd/MM/yyyy HH:mm") },
                                        modifier = Modifier.fillMaxWidth(),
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
                                            label = { Text("+3 Jam", fontSize = 11.sp) }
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
                                            label = { Text("Besok", fontSize = 11.sp) }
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
                                            label = { Text("3 Hari", fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            // Simplified Quick Service Section
                            if (editRepairId == 0) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { isQuickService = !isQuickService }
                                            .background(
                                                color = if (isQuickService) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f) else Color.Transparent,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (isQuickService) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Checkbox(
                                            checked = isQuickService,
                                            onCheckedChange = { isQuickService = it },
                                            modifier = Modifier.testTag("quick_service_checkbox")
                                        )
                                        Text(
                                            text = "Servis Kilat / Quick Service (Langsung Selesai & Bayar)",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isQuickService) MaterialTheme.colorScheme.primary else Color.Black
                                        )
                                    }
                                }
                            }

                            // Spare parts checklist integration with search
                            if (editRepairId != 0) {
                                item {
                                    Text("Suku Cadang Terpakai", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    
                                    // 1. Display currently selected parts
                                    if (selectedPartsList.isEmpty()) {
                                        Text("Belum ada suku cadang yang ditambahkan.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
                                    } else {
                                        selectedPartsList.forEach { (part, qty) ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp)
                                                    .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(part.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                                    Text("Stok: ${part.stock} | Rp ${part.sellPrice.toInt()}", fontSize = 11.sp, color = Color.Gray)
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
                                                    Text("$qty", fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = Color.Red, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(8.dp))
                                    
                                    // 2. Search box for adding parts
                                    var partSearchQuery by remember { mutableStateOf("") }
                                    OutlinedTextField(
                                        value = partSearchQuery,
                                        onValueChange = { partSearchQuery = it },
                                        placeholder = { Text("Cari suku cadang di inventaris...", fontSize = 12.sp) },
                                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        trailingIcon = {
                                            if (partSearchQuery.isNotEmpty()) {
                                                IconButton(onClick = { partSearchQuery = "" }) {
                                                    Icon(Icons.Default.Clear, contentDescription = "Hapus", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    )
                                    
                                    if (partSearchQuery.isNotEmpty()) {
                                        val matchedParts = remember(partSearchQuery, spareParts) {
                                            spareParts.filter { 
                                                it.name.contains(partSearchQuery, ignoreCase = true) ||
                                                it.sku.contains(partSearchQuery, ignoreCase = true)
                                            }.take(5)
                                        }
                                        
                                        Spacer(modifier = Modifier.height(4.dp))
                                        
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Color.White, RoundedCornerShape(8.dp))
                                                .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
                                                .padding(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (matchedParts.isEmpty()) {
                                                Text("Tidak ada suku cadang cocok.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                                            } else {
                                                matchedParts.forEach { part ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                val selection = selectedPartsList.find { it.first.id == part.id }
                                                                if (selection == null) {
                                                                    selectedPartsList.add(part to 1)
                                                                }
                                                                partSearchQuery = ""
                                                            }
                                                            .padding(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Column {
                                                            Text(part.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                                            Text("Stok: ${part.stock} | Rp ${part.sellPrice.toInt()}", fontSize = 11.sp, color = Color.Gray)
                                                        }
                                                        Icon(Icons.Default.AddCircle, contentDescription = "Tambah", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Status Selector
                            if (editRepairId != 0) {
                                item {
                                    Text("Status Perbaikan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    var expandedStatus by remember { mutableStateOf(false) }
                                    Box {
                                        Button(onClick = { expandedStatus = true }, modifier = Modifier.fillMaxWidth()) {
                                            Text(inputStatus.label)
                                        }
                                        DropdownMenu(expanded = expandedStatus, onDismissRequest = { expandedStatus = false }) {
                                            statuses.forEach { s ->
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
                                }
                            }

                            // Additional Notes
                            item {
                                OutlinedTextField(
                                    value = inputNotes,
                                    onValueChange = { inputNotes = it },
                                    label = { Text("Catatan Tambahan (Kondisi Fisik, dsb)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Dialog controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { showAddDialog = false }) {
                                Text("Batal")
                            }
                            Button(
                                onClick = {
                                    if (inputDeviceModel.isEmpty() || inputDamage.isEmpty()) {
                                        return@Button
                                    }
                                    if (!isNewCustomer && inputCustomerId == 0) {
                                        return@Button
                                    }
                                    if (isNewCustomer && customerSearchQuery.trim().isEmpty()) {
                                        return@Button
                                    }

                                    coroutineScope.launch {
                                        val finalCustomerId = if (isNewCustomer) {
                                            viewModel.insertCustomerAndGetId(
                                                name = customerSearchQuery.trim(),
                                                phone = if (newCustomerPhone.trim().isEmpty()) "081" else newCustomerPhone.trim()
                                            )
                                        } else {
                                            inputCustomerId
                                        }

                                        val finalServiceFee = if (editRepairId != 0) {
                                            (inputServiceFee.toDoubleOrNull() ?: 0.0)
                                         } else if (isQuickService) {
                                             (inputEstimatedCost.toDoubleOrNull() ?: 0.0)
                                         } else {
                                             0.0
                                         }
                                        
                                        // Serialize used parts into JSON string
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
                                        
                                        val totalCost = finalServiceFee + partsSum
                                        val selectedCustomerObj = customers.find { it.id == finalCustomerId }
                                        val selectedTechObj = technicians.find { it.id == inputTechnicianId }

                                        val currentLoggedUser = viewModel.currentUser.value?.name ?: "System"
                                        val newRepair = viewModel.saveRepairRecordAndGet(
                                            id = editRepairId,
                                            customerId = finalCustomerId,
                                            customerName = selectedCustomerObj?.name ?: customerSearchQuery.trim(),
                                            customerPhone = selectedCustomerObj?.phone ?: (if (newCustomerPhone.trim().isEmpty()) "081" else newCustomerPhone.trim()),
                                            deviceModel = inputDeviceModel,
                                            serialOrImei = "",
                                            damageDescription = inputDamage,
                                            status = if (editRepairId == 0) (if (isQuickService) RepairStatus.SELESAI else RepairStatus.ANTRI) else inputStatus,
                                            technicianId = null,
                                            technicianName = null,
                                            serviceFee = finalServiceFee,
                                            usedPartsJson = partsArray.toString(),
                                            totalPrice = totalCost,
                                            difficulty = "Sedang",
                                            notes = inputNotes,
                                            estimatedCost = inputEstimatedCost.toDoubleOrNull(),
                                            downPayment = inputDownPayment.toDoubleOrNull(),
                                            estimatedCompletionTime = inputEstimatedCompletionTime,
                                            createdByUser = currentLoggedUser
                                        )
                                        if (editRepairId == 0 && isQuickService) {
                                            onCheckoutRepair(newRepair)
                                        }
                                        showAddDialog = false
                                    }
                                }
                            ) {
                                Text("Simpan")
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
                onDismiss = { showCustomerSelectDialog = false }
            )
        }

        if (showStandardConfirmDialog && activeStatusUpdateRepair != null) {
            val repair = activeStatusUpdateRepair!!
            val nextStatus = repair.status.next ?: RepairStatus.ANTRI
            
            AlertDialog(
                onDismissRequest = { showStandardConfirmDialog = false },
                title = { Text("Konfirmasi Perubahan Status", fontWeight = FontWeight.Bold) },
                text = { Text("Apakah Anda yakin ingin mengubah status HP ${repair.serviceId} (${repair.deviceModel}) dari \"${repair.status.label}\" menjadi \"${nextStatus.label}\"?") },
                confirmButton = {
                    Button(
                        onClick = {
                            val updatedRepair = repair.copy(
                                status = nextStatus,
                                updatedAt = System.currentTimeMillis(),
                                completedAt = if (nextStatus == RepairStatus.SELESAI || nextStatus == RepairStatus.DIAMBIL) System.currentTimeMillis() else repair.completedAt
                            )
                            viewModel.saveRepairRecord(
                                id = updatedRepair.id,
                                customerId = updatedRepair.customerId ?: 0,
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
                                notes = updatedRepair.notes
                            )
                            showStandardConfirmDialog = false
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Ya, Ubah")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStandardConfirmDialog = false }) {
                        Text("Batal")
                    }
                }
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
                            Column {
                                Text(
                                    text = "Lengkapi Diagnosa & Estimasi",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "HP: ${repair.deviceModel} (ID: ${repair.serviceId})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray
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
                                color = Color.Gray
                            )
                            
                            OutlinedTextField(
                                value = diagNotes,
                                onValueChange = { diagNotes = it },
                                label = { Text("Hasil Diagnosa / Keluhan Detail") },
                                placeholder = { Text("Contoh: IC Power rusak, perlu ganti PMIC") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            
                            OutlinedTextField(
                                value = diagServiceFee,
                                onValueChange = { diagServiceFee = it },
                                label = { Text("Biaya Jasa Servis (Rp)") },
                                placeholder = { Text("Contoh: 100000") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            
                            Text(
                                text = "Pilih Suku Cadang Terpakai (Jika ada)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            
                            if (diagSelectedParts.isEmpty()) {
                                Text("Belum ada suku cadang ditambahkan.", color = Color.Gray, fontSize = 13.sp)
                            } else {
                                diagSelectedParts.forEach { (part, qty) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFF1F5F9), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(part.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                            Text("Stok: ${part.stock} | Rp ${part.sellPrice.toInt()}", fontSize = 11.sp, color = Color.Gray)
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
                                            }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Remove, contentDescription = "Kurang", modifier = Modifier.size(18.dp))
                                            }
                                            Text("$qty", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            IconButton(onClick = {
                                                val idx = diagSelectedParts.indexOfFirst { it.first.id == part.id }
                                                if (idx != -1) {
                                                    val curQty = diagSelectedParts[idx].second
                                                    if (curQty < part.stock) {
                                                        diagSelectedParts[idx] = part to (curQty + 1)
                                                    }
                                                }
                                            }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Add, contentDescription = "Tambah", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = {
                                                diagSelectedParts.removeAll { it.first.id == part.id }
                                            }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = Color.Red, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(4.dp))
                            
                            var partSearchQueryInDialog by remember { mutableStateOf("") }
                            OutlinedTextField(
                                value = partSearchQueryInDialog,
                                onValueChange = { partSearchQueryInDialog = it },
                                placeholder = { Text("Cari suku cadang...", fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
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
                                        .background(Color.White, RoundedCornerShape(12.dp))
                                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(12.dp))
                                        .padding(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (matchedParts.isEmpty()) {
                                        Text("Tidak ada suku cadang cocok.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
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
                                                Column {
                                                    Text(part.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                                    Text("Stok: ${part.stock} | Rp ${part.sellPrice.toInt()}", fontSize = 11.sp, color = Color.Gray)
                                                }
                                                Icon(Icons.Default.AddCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                            }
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
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Batal")
                            }

                            Button(
                                onClick = {
                                    val serviceFeeVal = diagServiceFee.toDoubleOrNull() ?: 0.0
                                    if (diagNotes.trim().isEmpty()) {
                                        Toast.makeText(context, "Hasil diagnosa wajib diisi!", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    if (serviceFeeVal <= 0) {
                                        Toast.makeText(context, "Biaya jasa servis wajib diisi & harus lebih besar dari 0!", Toast.LENGTH_SHORT).show()
                                        return@Button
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
                                    val totalCost = serviceFeeVal + partsSum
                                    
                                    viewModel.saveRepairRecord(
                                        id = repair.id,
                                        customerId = repair.customerId ?: 0,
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
                                        notes = diagNotes.trim()
                                    )
                                    
                                    showDiagnosisDialog = false
                                },
                                modifier = Modifier.weight(1.5f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Simpan & Lanjut ke Konfirmasi")
                            }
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pilih respon pelanggan terhadap estimasi biaya perbaikan:")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Hasil Diagnosa: ${repair.notes}", fontSize = 13.sp, color = Color.DarkGray)
                        Text("Estimasi Total Biaya: ${viewModel.formatCurrency(repair.serviceFee + partsSum)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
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
                                    customerId = updatedRepair.customerId ?: 0,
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
                                    notes = updatedRepair.notes
                                )
                                showConfirmationStatusDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Disetujui", color = Color.White)
                        }
                        
                        Button(
                            onClick = {
                                val updatedRepair = repair.copy(
                                    status = RepairStatus.DIBATALKAN,
                                    updatedAt = System.currentTimeMillis()
                                )
                                viewModel.saveRepairRecord(
                                    id = updatedRepair.id,
                                    customerId = updatedRepair.customerId ?: 0,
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
                                    notes = updatedRepair.notes
                                )
                                showConfirmationStatusDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Dibatalkan", color = Color.White)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirmationStatusDialog = false }) {
                        Text("Tutup")
                    }
                }
            )
        }

        if (selectedRepairDetail != null) {
            RepairDetailDialog(
                repair = selectedRepairDetail!!,
                viewModel = viewModel,
                onEdit = {
                    val repair = selectedRepairDetail!!
                    editRepairId = repair.id
                    inputCustomerId = repair.customerId ?: 0
                    inputDeviceModel = repair.deviceModel
                    inputSerialImei = repair.serialOrImei
                    inputDamage = repair.damageDescription
                    inputStatus = repair.status
                    originalStatus = repair.status
                    inputTechnicianId = repair.technicianId
                    inputServiceFee = repair.serviceFee.toInt().toString()
                    inputNotes = repair.notes
                    inputDifficulty = repair.difficulty
                    inputEstimatedCost = if (repair.estimatedCost != null && repair.estimatedCost!! > 0.0) repair.estimatedCost!!.toInt().toString() else ""
                    inputDownPayment = if (repair.downPayment != null && repair.downPayment!! > 0.0) repair.downPayment!!.toInt().toString() else ""
                    inputEstimatedCompletionTime = repair.estimatedCompletionTime
                    selectedPartsList.clear()
                    customerSearchQuery = repair.customerName
                    isNewCustomer = false
                    newCustomerPhone = ""
                    try {
                        val arr = JSONArray(repair.usedPartsJson)
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val pId = obj.getInt("partId")
                            val pQty = obj.getInt("qty")
                            val exactPart = spareParts.find { it.id == pId }
                            if (exactPart != null) {
                                selectedPartsList.add(exactPart to pQty)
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
                        Text("Hapus", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteConfirmRepair = null }) {
                        Text("Batal")
                    }
                }
            )
        }
    }
}

@Composable
fun RepairItemCard(
    repair: RepairRecord,
    viewModel: AppViewModel,
    onEdit: () -> Unit,
    onCheckout: (RepairRecord) -> Unit,
    onStatusClick: (RepairRecord) -> Unit,
    onDelete: () -> Unit,
    onDetailClick: (RepairRecord) -> Unit
) {
    val statusColor = when (repair.status) {
        RepairStatus.ANTRI -> MaterialTheme.colorScheme.primaryContainer
        RepairStatus.DIAGNOSA -> MaterialTheme.colorScheme.secondaryContainer
        RepairStatus.KONFIRMASI -> Color(0xFFFFE082) // Amber
        RepairStatus.DIBATALKAN -> MaterialTheme.colorScheme.errorContainer
        RepairStatus.TIDAK_BISA -> Color(0xFFFFCDD2) // Red light
        RepairStatus.DISETUJUI -> Color(0xFFB2DFDB) // Teal
        RepairStatus.DIKERJAKAN -> MaterialTheme.colorScheme.tertiaryContainer
        RepairStatus.SELESAI -> Color(0xFFC8E6C9) // Emerald light
        RepairStatus.DIAMBIL -> MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onDetailClick(repair) }
            .testTag("repair_item_card_${repair.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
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
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = repair.deviceModel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        Text(
                            text = "· ${repair.damageDescription}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.Gray,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = statusColor),
                    modifier = Modifier.clickable { onStatusClick(repair) }
                ) {
                    Text(
                        repair.status.label,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = buildAnnotatedString {
                    append("Pelanggan: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.Black)) {
                        append(repair.customerName)
                    }
                },
                fontSize = 13.sp,
                color = Color.DarkGray
            )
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
    var showWhatsAppEditorDialog by remember { mutableStateOf(false) }
    var showReceiptDialog by remember { mutableStateOf(false) }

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

    val statusColor = when (repair.status) {
        RepairStatus.ANTRI -> MaterialTheme.colorScheme.primaryContainer
        RepairStatus.DIAGNOSA -> MaterialTheme.colorScheme.secondaryContainer
        RepairStatus.KONFIRMASI -> Color(0xFFFFE082) // Amber
        RepairStatus.DIBATALKAN -> MaterialTheme.colorScheme.errorContainer
        RepairStatus.TIDAK_BISA -> Color(0xFFFFCDD2) // Red light
        RepairStatus.DISETUJUI -> Color(0xFFB2DFDB) // Teal
        RepairStatus.DIKERJAKAN -> MaterialTheme.colorScheme.tertiaryContainer
        RepairStatus.SELESAI -> Color(0xFFC8E6C9) // Emerald light
        RepairStatus.DIAMBIL -> MaterialTheme.colorScheme.surfaceVariant
    }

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
                    Column {
                        Text(text = "ID Servis", fontSize = 11.sp, color = Color.Gray)
                        Text(
                            text = repair.serviceId,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = statusColor)
                    ) {
                        Text(
                            text = repair.status.label,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                    }
                }

                HorizontalDivider(color = Color(0xFFF1F5F9))

                // Customer info
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Informasi Pelanggan", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Nama Pelanggan", fontSize = 12.sp, color = Color.Gray)
                                Text(repair.customerName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Nomor HP / WA", fontSize = 12.sp, color = Color.Gray)
                                Text(repair.customerPhone, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                        }
                    }
                }

                // Device & Damage description
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Unit & Kerusakan", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Model HP", fontSize = 12.sp, color = Color.Gray)
                                Text(repair.deviceModel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                            if (repair.serialOrImei.isNotEmpty()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Serial / IMEI", fontSize = 12.sp, color = Color.Gray)
                                    Text(repair.serialOrImei, fontSize = 12.sp, color = Color.DarkGray)
                                }
                            }
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                Text("Deskripsi Kerusakan", fontSize = 12.sp, color = Color.Gray)
                                Text(repair.damageDescription, fontSize = 12.sp, color = Color.Black)
                            }
                            if (repair.technicianName != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Teknisi", fontSize = 12.sp, color = Color.Gray)
                                    Text(repair.technicianName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                                }
                            }
                        }
                    }
                }

                // Used Spareparts Breakdown
                if (parsedParts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "Suku Cadang Terpakai", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                parsedParts.forEach { part ->
                                    val name = part.optString("name")
                                    val qty = part.optInt("qty")
                                    val price = part.optDouble("sellPrice")
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("$qty x $name", fontSize = 12.sp, color = Color.DarkGray, modifier = Modifier.weight(1f))
                                        Text(viewModel.formatCurrency(price * qty), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                    }
                                }
                            }
                        }
                    }
                }

                // Financial Breakdown
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Rincian Biaya", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Jasa Servis", fontSize = 12.sp, color = Color.Gray)
                                Text(viewModel.formatCurrency(repair.serviceFee), fontSize = 12.sp, color = Color.Black)
                            }
                            if (partsSum > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Total Suku Cadang", fontSize = 12.sp, color = Color.Gray)
                                    Text(viewModel.formatCurrency(partsSum), fontSize = 12.sp, color = Color.Black)
                                }
                            }
                            HorizontalDivider(color = Color(0xFFE2E8F0))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Biaya", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                Text(
                                    text = viewModel.formatCurrency(repair.serviceFee + partsSum),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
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
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("detail_receipt_btn")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Struk", fontSize = 11.sp, maxLines = 1)
                    }

                    // Kirim WA Action
                    Button(
                        onClick = { showWhatsAppEditorDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("detail_wa_btn")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Kirim WA", fontSize = 11.sp, maxLines = 1, color = Color.White)
                    }

                    // Edit Action
                    Button(
                        onClick = {
                            if (viewModel.currentUser.value?.role != "Admin") {
                                Toast.makeText(context, "Edit hanya bisa dilakukan oleh Admin!", Toast.LENGTH_SHORT).show()
                            } else if (repair.status == RepairStatus.DIAMBIL) {
                                Toast.makeText(context, "Transaksi ini sudah diambil & lunas pembayaran. Terkunci!", Toast.LENGTH_SHORT).show()
                            } else {
                                onEdit()
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("detail_edit_btn")
                    ) {
                        Icon(
                            imageVector = if (repair.status == RepairStatus.DIAMBIL) Icons.Default.Lock else Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (repair.status == RepairStatus.DIAMBIL) "Kunci" else "Edit", fontSize = 11.sp, maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Delete Action
                    OutlinedButton(
                        onClick = {
                            onDelete()
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("detail_delete_btn")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Hapus", fontSize = 11.sp, maxLines = 1)
                    }

                    // POS Checkout trigger when repair is Selesai but not yet Paid/Diambil
                    if (repair.status == RepairStatus.SELESAI) {
                        Button(
                            onClick = {
                                onCheckout(repair)
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("detail_pay_btn")
                        ) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Bayar (POS)", fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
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
                partsListStr = "\nSuku Cadang yang perlu diganti:"
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    partsListStr += "\n- ${obj.getString("name")} (${obj.getInt("qty")}x)"
                }
            }
        } catch (e: Exception) {}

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
                    tint = Color(0xFF25D366),
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "WhatsApp Editor & Preview",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Customer details banner
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Pelanggan: ${repair.customerName} (${repair.customerPhone})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color.Black
                        )
                        Text(
                            text = "Status Servis: ${repair.status.label}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Custom Tab/Segment Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF1F5F0), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = { activeTab = 0 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == 0) Color.White else Color.Transparent,
                            contentColor = if (activeTab == 0) MaterialTheme.colorScheme.primary else Color.Gray
                        ),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = if (activeTab == 0) 2.dp else 0.dp
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pesan Siap Kirim", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { activeTab = 1 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == 1) Color.White else Color.Transparent,
                            contentColor = if (activeTab == 1) MaterialTheme.colorScheme.primary else Color.Gray
                        ),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = if (activeTab == 1) 2.dp else 0.dp
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit Templat Utama", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (activeTab == 0) {
                    // TAB 0: Send Message Preview & Edit
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Preview & Sunting Pesan Kirim:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.DarkGray
                        )
                        OutlinedTextField(
                            value = finalMessageText,
                            onValueChange = { finalMessageText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = TextStyle(fontSize = 13.sp),
                            placeholder = { Text("Ketik pesan di sini...") }
                        )
                        Text(
                            text = "💡 Pesan di atas dapat diedit secara langsung sebelum dikirim untuk pelanggan ini saja.",
                            fontSize = 10.sp,
                            color = Color.Gray
                        )
                    }
                } else {
                    // TAB 1: Template Editor
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Edit Templat Status '${repair.status.label}':",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.DarkGray
                        )
                        OutlinedTextField(
                            value = templateText,
                            onValueChange = { templateText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = TextStyle(fontSize = 13.sp),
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
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Simpan Templat", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Placeholder helper box
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FBF7)),
                            border = BorderStroke(1.dp, Color(0xFFE4EDE0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "Placeholder yang tersedia (tulis persis seperti ini):",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF3B5E2B)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("{nama} : Nama Pelanggan", fontSize = 9.sp, color = Color.DarkGray)
                                        Text("{hp} : Model Handphone", fontSize = 9.sp, color = Color.DarkGray)
                                        Text("{kerusakan} : Deskripsi Kerusakan", fontSize = 9.sp, color = Color.DarkGray)
                                        Text("{status} : Status Servis", fontSize = 9.sp, color = Color.DarkGray)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("{diagnosa} : Hasil Diagnosa", fontSize = 9.sp, color = Color.DarkGray)
                                        Text("{biaya_jasa} : Biaya Jasa", fontSize = 9.sp, color = Color.DarkGray)
                                        Text("{total} : Estimasi Total", fontSize = 9.sp, color = Color.DarkGray)
                                        Text("{suku_cadang} : List Suku Cadang", fontSize = 9.sp, color = Color.DarkGray)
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
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Kirim WA", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text("Batal", color = Color.Gray)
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
    // Dynamic height calculation
    val baseHeight = if (mode == "tanda_terima") 920 else 980
    val partsHeight = if (mode == "nota_pengambilan") parsedParts.size * 65 else 0
    val height = baseHeight + partsHeight
    
    val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    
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

    var y = 60f
    val margin = 40f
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
        y += 45f
        
        // Receipt Details
        canvas.drawText("No Servis:   #${repair.id}", margin, y, paint)
        y += 30f
        
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        canvas.drawText("Tgl Masuk:   $dateStr", margin, y, paint)
        y += 35f
        
        canvas.drawText("PELANGGAN:", margin, y, boldPaint)
        y += 30f
        canvas.drawText("Nama:        ${repair.customerName}", margin, y, paint)
        y += 30f
        canvas.drawText("Telp/WA:     ${repair.customerPhone}", margin, y, paint)
        y += 35f
        
        canvas.drawText("PERANGKAT & KELUHAN:", margin, y, boldPaint)
        y += 30f
        canvas.drawText("Model HP:    ${repair.deviceModel}", margin, y, paint)
        y += 30f
        canvas.drawText("S/N / IMEI:  ${repair.serialOrImei.ifEmpty { "-" }}", margin, y, paint)
        y += 30f
        canvas.drawText("Kerusakan:   ${repair.damageDescription}", margin, y, paint)
        y += 40f
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 35f
        
        canvas.drawText("ESTIMASI BIAYA & DP:", margin, y, boldPaint)
        y += 30f
        val estCostStr = viewModel.formatCurrency(repair.estimatedCost ?: 0.0)
        canvas.drawText("Est. Biaya:  $estCostStr", margin, y, paint)
        y += 30f
        val dpStr = viewModel.formatCurrency(repair.downPayment ?: 0.0)
        canvas.drawText("Uang Muka:   $dpStr", margin, y, paint)
        y += 30f
        val balance = ((repair.estimatedCost ?: 0.0) - (repair.downPayment ?: 0.0)).coerceAtLeast(0.0)
        val balanceStr = viewModel.formatCurrency(balance)
        canvas.drawText("Sisa Bayar:  $balanceStr", margin, y, boldPaint)
        y += 45f
        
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
        y += 30f
    } else {
        val titleText = "NOTA PELUNASAN SERVIS"
        canvas.drawText(titleText, (width - boldPaint.measureText(titleText)) / 2, y, boldPaint)
        y += 45f
        
        // Receipt Details
        canvas.drawText("No Servis:   #${repair.id}", margin, y, paint)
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
        canvas.drawText("Telp/WA:     ${repair.customerPhone}", margin, y, paint)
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
            val pName = part.optString("name", "Suku Cadang")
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
        y += 35f
        
        canvas.drawText(sFooter, (width - paint.measureText(sFooter)) / 2, y, paint)
        y += 30f
        val warrantyText = if (warrantyDays == 0) "Tanpa Garansi." else "Garansi servis berlaku selama $warrantyDays hari."
        canvas.drawText(warrantyText, (width - paint.measureText(warrantyText)) / 2, y, paint)
        y += 30f
    }
    
    return bitmap
}

fun shareReceiptAsImage(
    context: android.content.Context,
    repair: RepairRecord,
    bitmap: android.graphics.Bitmap,
    mode: String
) {
    try {
        val fileName = "FixPlus_Servis_#${repair.id}_${if (mode == "tanda_terima") "TandaTerima" else "Nota"}.png"
        val cacheFile = java.io.File(context.cacheDir, fileName)
        val outStream = java.io.FileOutputStream(cacheFile)
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, outStream)
        outStream.flush()
        outStream.close()
        
        val authority = "${context.packageName}.fileprovider"
        val imageUri = androidx.core.content.FileProvider.getUriForFile(context, authority, cacheFile)
        
        val messageText = if (mode == "tanda_terima") {
            "Halo ${repair.customerName}, berikut adalah tanda terima servis digital HP ${repair.deviceModel} Anda dari kami."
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

fun getFormattedRepairReceiptText(repair: RepairRecord, mode: String, viewModel: AppViewModel, warrantyDays: Int): String {
    val sName = viewModel.shopName.value.uppercase()
    val sAddress = viewModel.shopAddress.value
    val sPhone = viewModel.shopPhone.value
    val sFooter = viewModel.shopFooter.value
    val kasirName = viewModel.currentUser.value?.name ?: "System"
    val parsedParts = parseUsedParts(repair.usedPartsJson)
    
    val sb = java.lang.StringBuilder()
    sb.append("========= ${sName} ========\n")
    sb.append("$sAddress\n")
    sb.append("Telp/WA: $sPhone\n")
    sb.append("----------------------------------------\n")
    
    if (mode == "tanda_terima") {
        sb.append("*TANDA TERIMA SERVIS*\n\n")
        sb.append("No Servis: #${repair.id}\n")
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        sb.append("Tgl Masuk: $dateStr\n\n")
        sb.append("*PELANGGAN:*\n")
        sb.append("Nama: ${repair.customerName}\n")
        sb.append("Telp: ${repair.customerPhone}\n\n")
        sb.append("*PERANGKAT & KELUHAN:*\n")
        sb.append("Model HP: ${repair.deviceModel}\n")
        sb.append("S/N: ${repair.serialOrImei.ifEmpty { "-" }}\n")
        sb.append("Kerusakan: ${repair.damageDescription}\n\n")
        sb.append("----------------------------------------\n")
        sb.append("*ESTIMASI BIAYA:*\n")
        sb.append("Est. Biaya: ${viewModel.formatCurrency(repair.estimatedCost ?: 0.0)}\n")
        sb.append("Uang Muka (DP): ${viewModel.formatCurrency(repair.downPayment ?: 0.0)}\n")
        val balance = ((repair.estimatedCost ?: 0.0) - (repair.downPayment ?: 0.0)).coerceAtLeast(0.0)
        sb.append("Sisa Bayar: ${viewModel.formatCurrency(balance)}\n")
        sb.append("----------------------------------------\n")
        sb.append("Harap simpan tanda terima ini untuk pengambilan barang. Terima kasih!")
    } else {
        sb.append("*NOTA PELUNASAN SERVIS*\n\n")
        sb.append("No Servis: #${repair.id}\n")
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.createdAt))
        val updateDateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(repair.updatedAt))
        sb.append("Tgl Masuk: $dateStr\n")
        sb.append("Tgl Keluar: $updateDateStr\n\n")
        sb.append("*PELANGGAN:*\n")
        sb.append("Nama: ${repair.customerName}\n")
        sb.append("Telp: ${repair.customerPhone}\n\n")
        sb.append("*PERANGKAT:*\n")
        sb.append("HP: ${repair.deviceModel}\n")
        sb.append("S/N: ${repair.serialOrImei.ifEmpty { "-" }}\n\n")
        sb.append("----------------------------------------\n")
        sb.append("*RINCIAN BIAYA:*\n")
        sb.append("- Jasa Servis: ${viewModel.formatCurrency(repair.serviceFee)}\n")
        parsedParts.forEach { part ->
            val pName = part.optString("name", "Suku Cadang")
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
    
    // Determine the default mode based on status
    val defaultMode = if (repair.status == RepairStatus.SELESAI || repair.status == RepairStatus.DIAMBIL) {
        "nota_pengambilan"
    } else {
        "tanda_terima"
    }
    
    var selectedMode by remember { mutableStateOf(defaultMode) }
    var selectedWarrantyDays by remember(repair) { mutableStateOf(repair.warrantyDays) }
    
    // Shop profile flow states
    val shopName by viewModel.shopName.collectAsState()
    val shopAddress by viewModel.shopAddress.collectAsState()
    val shopPhone by viewModel.shopPhone.collectAsState()
    val shopFooter by viewModel.shopFooter.collectAsState()
    
    var receiptBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    
    // Generate bitmap preview dynamically when inputs or mode changes
    LaunchedEffect(repair, selectedMode, shopName, shopAddress, shopPhone, shopFooter, selectedWarrantyDays) {
        receiptBitmap = generateRepairReceiptBitmap(context, repair, selectedMode, viewModel, selectedWarrantyDays)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "Cetak & Bagikan Struk",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Mode Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF1F5F0), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = { selectedMode = "tanda_terima" },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedMode == "tanda_terima") MaterialTheme.colorScheme.primary else Color.Transparent,
                            contentColor = if (selectedMode == "tanda_terima") Color.White else Color.Gray
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Text("Tanda Terima", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { selectedMode = "nota_pengambilan" },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedMode == "nota_pengambilan") MaterialTheme.colorScheme.primary else Color.Transparent,
                            contentColor = if (selectedMode == "nota_pengambilan") Color.White else Color.Gray
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Text("Nota Pengambilan", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Manual Warranty Selector
                if (selectedMode == "nota_pengambilan") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Set Garansi Manual (Hari):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.DarkGray
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(0, 3, 7, 14, 30).forEach { days ->
                                Button(
                                    onClick = { selectedWarrantyDays = days },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selectedWarrantyDays == days) MaterialTheme.colorScheme.primary else Color(0xFFF1F5F0),
                                        contentColor = if (selectedWarrantyDays == days) Color.White else Color.DarkGray
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f).testTag("warranty_button_$days"),
                                    contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp)
                                ) {
                                    Text(
                                        text = if (days == 0) "Tanpa" else "${days} Hari",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Virtual Thermal Print Preview
                Text(
                    text = "Live Preview Struk:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.DarkGray
                )
                
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .background(Color(0xFFFCFAF2), RoundedCornerShape(12.dp))
                        .border(BorderStroke(1.dp, Color(0xFFEFE8D0)), RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (receiptBitmap != null) {
                        Image(
                            bitmap = receiptBitmap!!.asImageBitmap(),
                            contentDescription = "Virtual Receipt Print Preview",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                }

                Text(
                    text = "💡 Pilih aksi di bawah untuk mencetak struk fisik atau membagikan struk digital gambar/teks ke WhatsApp pelanggan.",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Share Text via WA
                Button(
                    onClick = {
                        val textMsg = getFormattedRepairReceiptText(repair, selectedMode, viewModel, selectedWarrantyDays)
                        viewModel.sendWhatsAppMessage(context, repair.customerPhone, textMsg)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Kirim Teks WA", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Share Image (via FileProvider)
                Button(
                    onClick = {
                        receiptBitmap?.let {
                            shareReceiptAsImage(context, repair, it, selectedMode)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Kirim Gambar", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }

                // Print Receipt
                Button(
                    onClick = {
                        receiptBitmap?.let { bmp ->
                            try {
                                val printHelper = androidx.print.PrintHelper(context)
                                printHelper.scaleMode = androidx.print.PrintHelper.SCALE_MODE_FIT
                                printHelper.printBitmap("FixPlus_Servis_#${repair.id}", bmp)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Gagal mencetak: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cetak Struk", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text("Batal", color = Color.Gray)
            }
        }
    )
}



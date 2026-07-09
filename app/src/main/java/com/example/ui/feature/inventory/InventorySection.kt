package com.example.ui.feature.inventory

import com.example.ui.*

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


import androidx.lifecycle.viewmodel.compose.viewModel


// ==========================================
// 3. SPARE PARTS INVENTORY SECTION
// ==========================================
enum class SortKey { NAMA, HARGA, STOK }

@Composable
fun InventorySection(viewModel: InventoryViewModel = viewModel(), isTablet: Boolean) {
    val parts by viewModel.spareParts.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var appliedSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isSortExpanded by remember { mutableStateOf(false) }
    var sortKey by remember { mutableStateOf(SortKey.NAMA) }
    var sortAscending by remember { mutableStateOf(true) }
    var selectedPartDetail by remember { mutableStateOf<SparePart?>(null) }

    // Dialog form states
    var editPartId by remember { mutableStateOf(0) }
    var inputName by remember { mutableStateOf("") }
    var inputSku by remember { mutableStateOf("") }
    var inputStock by remember { mutableStateOf("") }
    var inputMinStock by remember { mutableStateOf("") }
    var inputCostPrice by remember { mutableStateOf("") }
    var inputSellPrice by remember { mutableStateOf("") }
    var partPriceMode by remember { mutableStateOf("Otomatis") } // "Otomatis" or "Manual"
    var partMarkupPercent by remember { mutableStateOf("80") }
    var inputLocation by remember { mutableStateOf("") }
    var deleteConfirmPart by remember { mutableStateOf<SparePart?>(null) }

    LaunchedEffect(inputCostPrice, partMarkupPercent, partPriceMode) {
        if (partPriceMode == "Otomatis") {
            val cost = inputCostPrice.toDoubleOrNull() ?: 0.0
            val markup = partMarkupPercent.toDoubleOrNull() ?: 80.0
            val calculated = cost * (1 + (markup / 100.0))
            inputSellPrice = calculated.toInt().toString()
        }
    }

    val filteredParts = parts.filter {
        it.name.contains(appliedSearchQuery, ignoreCase = true) ||
        it.sku.contains(appliedSearchQuery, ignoreCase = true)
    }.let { list ->
        val sorted = when (sortKey) {
            SortKey.NAMA -> list.sortedBy { it.name.lowercase() }
            SortKey.HARGA -> list.sortedBy { it.sellPrice }
            SortKey.STOK -> list.sortedBy { it.stock }
        }
        if (sortAscending) sorted else sorted.reversed()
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
                        text = "Manajemen Suku Cadang",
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
                            contentDescription = "Cari Suku Cadang",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari Suku Cadang atau SKU...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Cari", modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { 
                                        searchQuery = "" 
                                        appliedSearchQuery = ""
                                    }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { 
                                    isSearchExpanded = false 
                                    appliedSearchQuery = ""
                                    searchQuery = ""
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                appliedSearchQuery = searchQuery
                            }
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_parts_input")
                    )
                    
                    Spacer(modifier = Modifier.width(4.dp))
                    
                    IconButton(
                        onClick = { appliedSearchQuery = searchQuery },
                        modifier = Modifier.testTag("submit_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = "Cari Suku Cadang",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                
                Spacer(modifier = Modifier.width(4.dp))
                
                Box {
                    IconButton(
                        onClick = { isSortExpanded = true },
                        modifier = Modifier.testTag("sort_icon_button")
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
                        modifier = Modifier.width(200.dp)
                    ) {
                        listOf(
                            SortKey.NAMA to "Nama",
                            SortKey.HARGA to "Harga",
                            SortKey.STOK to "Stok"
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
                                        Text(text = label, modifier = Modifier.weight(1f), fontSize = 14.sp)
                                        
                                        IconButton(
                                            onClick = {
                                                sortKey = key
                                                sortAscending = true
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowUpward,
                                                contentDescription = "Naik",
                                                tint = if (sortKey == key && sortAscending) MaterialTheme.colorScheme.primary else Color.Gray,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        
                                        IconButton(
                                            onClick = {
                                                sortKey = key
                                                sortAscending = false
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDownward,
                                                contentDescription = "Turun",
                                                tint = if (sortKey == key && !sortAscending) MaterialTheme.colorScheme.primary else Color.Gray,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    if (sortKey != key) {
                                        sortKey = key
                                        sortAscending = true
                                    } else {
                                        sortAscending = !sortAscending
                                    }
                                }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (filteredParts.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(64.dp), tint = Color.Gray)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Stok suku cadang kosong atau tidak ditemukan.", color = Color.Gray)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredParts, key = { it.id }) { part ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPartDetail = part }
                                .testTag("part_item_card_${part.id}"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                                Text(
                                    text = part.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = Color.Black
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Stok: ${part.stock}", fontSize = 13.sp, color = Color.DarkGray)
                                    Text(viewModel.formatCurrency(part.sellPrice), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Icon(
                                        imageVector = if (part.stock <= part.minStock) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                                        contentDescription = if (part.stock <= part.minStock) "Stok Menipis" else "Stok Aman",
                                        tint = if (part.stock <= part.minStock) MaterialTheme.colorScheme.error else Color(0xFF4CAF50),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editPartId = 0
                inputName = ""
                inputSku = ""
                inputStock = "10"
                inputMinStock = "3"
                inputCostPrice = "100000"
                inputSellPrice = "180000"
                partPriceMode = "Otomatis"
                partMarkupPercent = "80"
                inputLocation = "Rak A-1"
                showAddDialog = true
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).testTag("add_part_fab"),
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(Icons.Default.Add, contentDescription = "Tambah Suku Cadang")
        }

        // Dialog for Add/Edit Parts
        if (showAddDialog) {
            Dialog(
                onDismissRequest = { showAddDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Text(
                            text = if (editPartId == 0) "Tambah Suku Cadang Baru" else "Edit Suku Cadang",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedTextField(value = inputName, onValueChange = { inputName = it }, label = { Text("Nama Suku Cadang") }, modifier = Modifier.fillMaxWidth())
                                    
                                    val filteredPartNames = remember(inputName, parts) {
                                        val suggestions = parts.map { it.name }.distinct().filter { it.isNotBlank() }
                                        val finalSuggestions = if (suggestions.isEmpty()) {
                                            listOf(
                                                "LCD Fullset", "Baterai Original", "Konektor Charger", "Kamera Belakang",
                                                "Kamera Depan", "Flexible On Off", "Speaker Earphone", "Buzzer Speaker",
                                                "Tempered Glass", "Backdoor Casing", "Flexible Charger", "IC Power"
                                            )
                                        } else suggestions
                                        if (inputName.isNotEmpty()) {
                                            finalSuggestions.filter { 
                                                it.contains(inputName, ignoreCase = true) && 
                                                !it.equals(inputName, ignoreCase = true)
                                            }.take(5)
                                        } else {
                                            finalSuggestions.take(4) // Show common categories when empty
                                        }
                                    }
                                    
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(vertical = 4.dp)
                                    ) {
                                        filteredPartNames.forEach { partName ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                                    .clickable { inputName = partName }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(partName, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                OutlinedTextField(value = inputSku, onValueChange = { inputSku = it }, label = { Text("SKU / Kode Barang") }, modifier = Modifier.fillMaxWidth())
                            }
                            item {
                                OutlinedTextField(value = inputStock, onValueChange = { inputStock = it }, label = { Text("Jumlah Stok") }, modifier = Modifier.fillMaxWidth())
                            }
                            item {
                                OutlinedTextField(value = inputMinStock, onValueChange = { inputMinStock = it }, label = { Text("Minimum Stok Peringatan") }, modifier = Modifier.fillMaxWidth())
                            }
                            item {
                                OutlinedTextField(
                                    value = inputCostPrice,
                                    onValueChange = { inputCostPrice = it.filter { c -> c.isDigit() } },
                                    label = { Text("Harga Beli Toko (HPP) (Rp)") },
                                    prefix = { Text("Rp ") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Metode Penentuan Harga Jual Retail", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf("Otomatis", "Manual").forEach { mode ->
                                            val isSelected = partPriceMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                                                    .clickable { partPriceMode = mode }
                                                    .padding(vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (mode == "Otomatis") "Otomatis (Markup %)" else "Ketik Manual",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    if (partPriceMode == "Otomatis") {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedTextField(
                                                value = partMarkupPercent,
                                                onValueChange = { partMarkupPercent = it.filter { c -> c.isDigit() } },
                                                label = { Text("Persentase Markup (%)") },
                                                placeholder = { Text("Default: 80") },
                                                suffix = { Text("%") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true
                                            )

                                            // Quick markup presets
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                listOf(50, 80, 100, 120, 150).forEach { pct ->
                                                    val isPresetActive = partMarkupPercent == pct.toString()
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(if (isPresetActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color(0xFFF1F5F0))
                                                            .border(
                                                                width = 1.dp,
                                                                color = if (isPresetActive) MaterialTheme.colorScheme.primary else Color(0xFFCCD7CA),
                                                                shape = RoundedCornerShape(6.dp)
                                                            )
                                                            .clickable { partMarkupPercent = pct.toString() }
                                                            .padding(vertical = 6.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "$pct%",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isPresetActive) MaterialTheme.colorScheme.primary else Color(0xFF43493E)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = inputSellPrice,
                                        onValueChange = { 
                                            if (partPriceMode == "Manual") {
                                                inputSellPrice = it.filter { c -> c.isDigit() } 
                                            }
                                        },
                                        enabled = partPriceMode == "Manual",
                                        label = { Text(if (partPriceMode == "Otomatis") "Harga Jual Terhitung (Rp)" else "Harga Jual Retail (Rp)") },
                                        prefix = { Text("Rp ") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            item {
                                OutlinedTextField(value = inputLocation, onValueChange = { inputLocation = it }, label = { Text("Lokasi Penyimpanan (Rak/Laci)") }, modifier = Modifier.fillMaxWidth())
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { showAddDialog = false }) { Text("Batal") }
                            Button(onClick = {
                                if (inputName.isEmpty()) return@Button
                                viewModel.saveSparePart(
                                    id = editPartId,
                                    name = inputName,
                                    sku = inputSku,
                                    stock = inputStock.toIntOrNull() ?: 0,
                                    minStock = inputMinStock.toIntOrNull() ?: 5,
                                    costPrice = inputCostPrice.toDoubleOrNull() ?: 0.0,
                                    sellPrice = inputSellPrice.toDoubleOrNull() ?: 0.0,
                                    location = inputLocation
                                )
                                showAddDialog = false
                            }) { Text("Simpan") }
                        }
                    }
                }
            }
        }

        // Delete Confirmation Dialog for SparePart
        if (deleteConfirmPart != null) {
            val part = deleteConfirmPart!!
            AlertDialog(
                onDismissRequest = { deleteConfirmPart = null },
                title = { Text("Hapus Sparepart", fontWeight = FontWeight.Bold) },
                text = { Text("Apakah Anda yakin ingin menghapus sparepart \"${part.name}\"? Tindakan ini tidak dapat dibatalkan.") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteSparePart(part)
                            deleteConfirmPart = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Hapus", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteConfirmPart = null }) {
                        Text("Batal")
                    }
                }
            )
        }

        if (selectedPartDetail != null) {
            SparePartDetailDialog(
                part = selectedPartDetail!!,
                viewModel = viewModel,
                onEdit = {
                    val part = selectedPartDetail!!
                    editPartId = part.id
                    inputName = part.name
                    inputSku = part.sku
                    inputStock = part.stock.toString()
                    inputMinStock = part.minStock.toString()
                    inputCostPrice = part.costPrice.toInt().toString()
                    inputSellPrice = part.sellPrice.toInt().toString()
                    partPriceMode = "Manual"
                    inputLocation = part.location
                    showAddDialog = true
                },
                onDelete = {
                    deleteConfirmPart = selectedPartDetail
                },
                onDismiss = { selectedPartDetail = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparePartDetailDialog(
    part: SparePart,
    viewModel: InventoryViewModel,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Detail Suku Cadang",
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
                // Name
                Column {
                    Text("Nama Suku Cadang", fontSize = 11.sp, color = Color.Gray)
                    Text(part.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
                
                HorizontalDivider(color = Color(0xFFF1F5F9))
                
                // SKU & Location
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("SKU / Kode", fontSize = 11.sp, color = Color.Gray)
                        Text(part.sku.ifEmpty { "-" }, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.Black)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lokasi Penyimpanan", fontSize = 11.sp, color = Color.Gray)
                        Text(part.location.ifEmpty { "-" }, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.Black)
                    }
                }
                
                HorizontalDivider(color = Color(0xFFF1F5F9))
                
                // Prices
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Harga Beli (HPP)", fontSize = 11.sp, color = Color.Gray)
                        Text(viewModel.formatCurrency(part.costPrice), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Harga Jual Retail", fontSize = 11.sp, color = Color.Gray)
                        Text(viewModel.formatCurrency(part.sellPrice), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                
                HorizontalDivider(color = Color(0xFFF1F5F9))
                
                // Stocks
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stok Saat Ini", fontSize = 11.sp, color = Color.Gray)
                        val isLow = part.stock <= part.minStock
                        Text(
                            text = "${part.stock} unit",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isLow) MaterialTheme.colorScheme.error else Color(0xFF2E7D32)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Minimum Stok", fontSize = 11.sp, color = Color.Gray)
                        Text("${part.minStock} unit", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.Black)
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Delete button
                OutlinedButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).testTag("detail_delete_part_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Hapus", fontSize = 12.sp)
                }
                
                // Edit button
                Button(
                    onClick = {
                        onEdit()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).testTag("detail_edit_part_btn")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit", fontSize = 12.sp)
                }
            }
        }
    )
}


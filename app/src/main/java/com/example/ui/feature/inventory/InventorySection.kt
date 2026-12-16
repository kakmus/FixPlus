package com.example.ui.feature.inventory

import com.example.ui.theme.extendedColors

import com.example.ui.theme.*
import com.example.ui.components.EmptyState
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
import androidx.compose.foundation.lazy.rememberLazyListState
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isSearchExpanded) {
                    Text(
                        text = "Manajemen Sparepart",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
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
                            contentDescription = "Cari Sparepart",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            appliedSearchQuery = it
                        },
                        placeholder = { Text("Cari Sparepart atau SKU...", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = {
                                        searchQuery = ""
                                        appliedSearchQuery = ""
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    isSearchExpanded = false
                                    searchQuery = ""
                                    appliedSearchQuery = ""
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
                            .testTag("search_parts_input")
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // Sorting Dropdown
                Box {
                    IconButton(
                        onClick = { isSortExpanded = true },
                        modifier = Modifier.testTag("sort_icon_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Urutkan",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (sortAscending) "▲" else "▼",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 1.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = isSortExpanded,
                        onDismissRequest = { isSortExpanded = false }
                    ) {
                        listOf(
                            SortKey.NAMA to "Nama",
                            SortKey.HARGA to "Harga",
                            SortKey.STOK to "Stok"
                        ).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    sortKey = key
                                    isSortExpanded = false
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { sortAscending = !sortAscending },
                    modifier = Modifier.testTag("sort_order_button")
                ) {
                    Icon(
                        imageVector = if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                        contentDescription = if (sortAscending) "Menaik" else "Menurun",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (filteredParts.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Inventory2,
                    message = "Stok sparepart kosong atau tidak ditemukan.",
                    modifier = Modifier.weight(1f)
                )
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(sortKey, sortAscending, appliedSearchQuery) {
                    listState.scrollToItem(0)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredParts, key = { it.id }) { part ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPartDetail = part }
                                .testTag("part_item_card_${part.id}"),
                            shape = RadiusLarge,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                                Text(
                                    text = part.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Stok: ${part.stock}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        text = viewModel.formatCurrency(part.sellPrice),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Icon(
                                        imageVector = if (part.stock <= part.minStock) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                                        contentDescription = if (part.stock <= part.minStock) "Stok Menipis" else "Stok Aman",
                                        tint = if (part.stock <= part.minStock) MaterialTheme.colorScheme.error else MaterialTheme.extendedColors.success,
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
            Icon(Icons.Default.Add, contentDescription = "Tambah Sparepart")
        }

        // Dialog for Add/Edit Parts
        if (showAddDialog) {
            var isSaving by remember { mutableStateOf(false) }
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
                            text = if (editPartId == 0) "Tambah Sparepart Baru" else "Edit Sparepart",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedTextField(value = inputName, onValueChange = { inputName = it }, label = { Text("Nama Sparepart") }, modifier = Modifier.fillMaxWidth())
                                    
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
                                                    .clip(RadiusSmall)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RadiusSmall)
                                                    .clickable { inputName = partName }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(partName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                    Text("Metode Penentuan Harga Jual Retail", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf("Otomatis", "Manual").forEach { mode ->
                                            val isSelected = partPriceMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RadiusSmall)
                                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                                                    .clickable { partPriceMode = mode }
                                                    .padding(vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (mode == "Otomatis") "Otomatis (Markup %)" else "Ketik Manual",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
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
                                                            .background(if (isPresetActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                                                            .border(
                                                                width = 1.dp,
                                                                color = if (isPresetActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                                shape = RoundedCornerShape(6.dp)
                                                            )
                                                            .clickable { partMarkupPercent = pct.toString() }
                                                            .padding(vertical = 6.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "$pct%",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isPresetActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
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
                            Button(
                                enabled = !isSaving,
                                onClick = {
                                    if (inputName.isEmpty()) return@Button
                                    isSaving = true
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
                                }
                            ) { Text("Simpan") }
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Hapus")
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
                    text = "Detail Sparepart",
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
                    Text("Nama Sparepart", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(part.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                
                // SKU & Location
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("SKU / Kode", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(part.sku.ifEmpty { "-" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lokasi Penyimpanan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(part.location.ifEmpty { "-" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                
                // Prices
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Harga Beli (HPP)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(viewModel.formatCurrency(part.costPrice), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Harga Jual Retail", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(viewModel.formatCurrency(part.sellPrice), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                
                // Stocks
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stok Saat Ini", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val isLow = part.stock <= part.minStock
                        Text(
                            text = "${part.stock} unit",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.extendedColors.success
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Minimum Stok", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${part.minStock} unit", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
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
                    shape = RadiusSmall,
                    modifier = Modifier.weight(1f).testTag("detail_delete_part_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Hapus", style = MaterialTheme.typography.labelMedium)
                }
                
                // Edit button
                Button(
                    onClick = {
                        onEdit()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RadiusSmall,
                    modifier = Modifier.weight(1f).testTag("detail_edit_part_btn")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    )
}


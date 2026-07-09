package com.example.ui.feature.shopping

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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingSection(viewModel: ShoppingViewModel = viewModel(), isTablet: Boolean) {
    val context = LocalContext.current
    val parts by viewModel.spareParts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val repairs by viewModel.repairs.collectAsState()

    val preOrders by viewModel.preOrders.collectAsState()
    val requestedItems by viewModel.requestedItems.collectAsState()

    var activeSubTab by remember { mutableStateOf(0) } // 0: Rekomendasi Belanja, 1: Daftar Belanja (Ceklist), 2: Pre-Order, 3: Ajukan Belanja
    
    var preOrderSearchQuery by remember { mutableStateOf("") }
    var showPreOrderDialog by remember { mutableStateOf(false) }
    var editingPreOrder by remember { mutableStateOf<PreOrder?>(null) }

    var requestedSearchQuery by remember { mutableStateOf("") }
    var showRequestedDialog by remember { mutableStateOf(false) }
    var editingRequestedItem by remember { mutableStateOf<RequestedItem?>(null) }
    
    // Search & Filter state
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterPill by remember { mutableStateOf("Warning") } // "All", "Warning", "Ignored"
    var selectedSortBy by remember { mutableStateOf("Warning") } // "Name", "Stock", "Sold", "Warning"
    
    // Checked status for local shopping checklist session
    val checkedItems = remember { mutableStateMapOf<Int, Boolean>() }

    // Precompute total sold for each part name
    val totalSoldMap = remember(transactions, repairs) {
        val soldMap = mutableMapOf<String, Int>()
        // Process repairs
        repairs.forEach { repair ->
            if (repair.status == RepairStatus.SELESAI || repair.status == RepairStatus.DIAMBIL) {
                try {
                    val usedArray = org.json.JSONArray(repair.usedPartsJson)
                    for (i in 0 until usedArray.length()) {
                        val item = usedArray.getJSONObject(i)
                        val name = item.optString("name")
                        val qty = item.optInt("qty", 0)
                        if (name.isNotEmpty() && qty > 0) {
                            soldMap[name] = (soldMap[name] ?: 0) + qty
                        }
                    }
                } catch (e: Exception) {
                    // ignore
                }
            }
        }
        // Process transactions
        transactions.forEach { trans ->
            try {
                val itemsArray = org.json.JSONArray(trans.itemsJson)
                for (i in 0 until itemsArray.length()) {
                    val item = itemsArray.getJSONObject(i)
                    val rawName = item.optString("name")
                    val qty = item.optInt("qty", 0)
                    if (rawName.isNotEmpty() && qty > 0) {
                        val cleanName = if (rawName.startsWith("Sparepart: ")) {
                            rawName.substringAfter("Sparepart: ")
                        } else {
                            rawName
                        }
                        soldMap[cleanName] = (soldMap[cleanName] ?: 0) + qty
                    }
                }
            } catch (e: Exception) {
                // ignore
            }
        }
        soldMap
    }

    // Filter and Sort SpareParts for Tab 1 (Recommendations)
    val now = System.currentTimeMillis()
    val filteredAndSortedParts = remember(parts, searchQuery, selectedFilterPill, selectedSortBy, totalSoldMap) {
        parts.filter { part ->
            // Search match
            val matchesSearch = part.name.contains(searchQuery, ignoreCase = true) || 
                                part.sku.contains(searchQuery, ignoreCase = true)
            
            if (!matchesSearch) return@filter false

            // Pill filters
            val isIgnored = now < part.shoppingIgnoredUntil
            when (selectedFilterPill) {
                "Warning" -> part.stock <= part.minStock && !isIgnored
                "All" -> !isIgnored
                "Ignored" -> isIgnored
                else -> true
            }
        }.sortedWith { a, b ->
            when (selectedSortBy) {
                "Name" -> a.name.compareTo(b.name, ignoreCase = true)
                "Stock" -> a.stock.compareTo(b.stock)
                "Sold" -> {
                    val soldA = totalSoldMap[a.name] ?: 0
                    val soldB = totalSoldMap[b.name] ?: 0
                    soldB.compareTo(soldA) // Descending
                }
                "Warning" -> {
                    // Deficit ratio descending: (minStock - stock) / minStock
                    val defA = if (a.minStock > 0) (a.minStock - a.stock).toFloat() / a.minStock else 0f
                    val defB = if (b.minStock > 0) (b.minStock - b.stock).toFloat() / b.minStock else 0f
                    defB.compareTo(defA)
                }
                else -> 0
            }
        }
    }

    val shoppingChecklist = remember(parts) {
        parts.filter { it.isShoppingSelected }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Section Title & Header
            Text(
                text = "Rekomendasi & Daftar Belanja",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Kelola pengadaan stok sparepart dengan analisis cerdas",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Navigation Sub-Tabs
            TabRow(
                selectedTabIndex = activeSubTab,
                modifier = Modifier.fillMaxWidth()
            ) {
                Tab(
                    selected = activeSubTab == 0,
                    onClick = { activeSubTab = 0 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Recommend, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Saran Restok", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    },
                    modifier = Modifier.testTag("shopping_tab_recommendation")
                )
                Tab(
                    selected = activeSubTab == 1,
                    onClick = { activeSubTab = 1 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Daftar (${shoppingChecklist.size})", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    },
                    modifier = Modifier.testTag("shopping_tab_checklist")
                )
                Tab(
                    selected = activeSubTab == 2,
                    onClick = { activeSubTab = 2 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Assignment, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pre-Order (${preOrders.size})", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                )
                Tab(
                    selected = activeSubTab == 3,
                    onClick = { activeSubTab = 3 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ajukan Belanja (${requestedItems.size})", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (activeSubTab == 0) {
                // =====================================
                // SUB-TAB 0: RECOMMENDATIONS (SARAN STOK)
                // =====================================
                
                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Cari berdasarkan nama atau SKU...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Cari") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shopping_search_input"),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Filtering Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple("Warning", "Peringatan Stok", Icons.Default.Warning),
                        Triple("All", "Semua Barang", Icons.Default.Inventory),
                        Triple("Ignored", "Diabaikan", Icons.Default.HourglassEmpty)
                    ).forEach { (id, label, icon) ->
                        val isSelected = selectedFilterPill == id
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFilterPill = id },
                            label = { Text(label, fontSize = 12.sp) },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            modifier = Modifier.testTag("shopping_filter_chip_$id")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Sorting Dropdown and Info
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Urutkan:",
                        fontSize = 12.sp,
                        color = Color.Gray,
                        fontWeight = FontWeight.Medium
                    )
                    
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            "Warning" to "Peringatan",
                            "Sold" to "Terjual",
                            "Stock" to "Stok",
                            "Name" to "Nama"
                        ).forEach { (key, display) ->
                            val isSelected = selectedSortBy == key
                            AssistChip(
                                onClick = { selectedSortBy = key },
                                label = { Text(display, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    labelColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else Color.DarkGray
                                ),
                                modifier = Modifier.testTag("shopping_sort_chip_$key")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (filteredAndSortedParts.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = Color.LightGray,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Tidak ada saran stok yang cocok.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.Gray
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredAndSortedParts, key = { it.id }) { part ->
                            val totalSold = totalSoldMap[part.name] ?: 0
                            val isLowStock = part.stock <= part.minStock
                            val isIgnored = now < part.shoppingIgnoredUntil
                            
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("shopping_item_card_${part.id}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isLowStock && !isIgnored) {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = part.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "SKU: ${part.sku.ifBlank { "-" }} | Lokasi: ${part.location.ifBlank { "-" }}",
                                                fontSize = 11.sp,
                                                color = Color.Gray
                                            )
                                        }
                                        
                                        // Stock Level Status
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "Stok: ${part.stock} / Min: ${part.minStock}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                            )
                                            Text(
                                                text = "Terjual: $totalSold unit",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Ignore Status Info
                                        if (isIgnored) {
                                            val remaining = getRemainingIgnoreDays(part.shoppingIgnoredUntil)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.HourglassEmpty,
                                                    contentDescription = null,
                                                    tint = Color.Gray,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = "Diabaikan ($remaining)",
                                                    fontSize = 11.sp,
                                                    color = Color.Gray,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }

                                        // Action Buttons Row
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Ignore Options Trigger / Button
                                            if (isIgnored) {
                                                Button(
                                                    onClick = { viewModel.ignoreSparePartForDays(part, 0) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = Color.LightGray,
                                                        contentColor = Color.DarkGray
                                                    ),
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    modifier = Modifier
                                                        .height(32.dp)
                                                        .testTag("shopping_unignore_btn_${part.id}")
                                                ) {
                                                    Text("Batal Abaikan", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            } else {
                                                var showIgnoreMenu by remember { mutableStateOf(false) }
                                                Box {
                                                    Button(
                                                        onClick = { showIgnoreMenu = true },
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = Color(0xFFF1F5F9),
                                                            contentColor = Color.DarkGray
                                                        ),
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        modifier = Modifier
                                                            .height(32.dp)
                                                            .testTag("shopping_ignore_trigger_${part.id}")
                                                    ) {
                                                        Text("Abaikan", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                    
                                                    DropdownMenu(
                                                        expanded = showIgnoreMenu,
                                                        onDismissRequest = { showIgnoreMenu = false }
                                                    ) {
                                                        listOf(
                                                            1 to "Abaikan 1 Hari",
                                                            3 to "Abaikan 3 Hari",
                                                            7 to "Abaikan 7 Hari",
                                                            30 to "Abaikan 30 Hari"
                                                        ).forEach { (days, label) ->
                                                            DropdownMenuItem(
                                                                text = { Text(label, fontSize = 13.sp) },
                                                                onClick = {
                                                                    viewModel.ignoreSparePartForDays(part, days)
                                                                    showIgnoreMenu = false
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            // Select Button
                                            val selected = part.isShoppingSelected
                                            Button(
                                                onClick = { viewModel.toggleShoppingSelection(part) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (selected) Color(0xFFD1FAE5) else MaterialTheme.colorScheme.primary,
                                                    contentColor = if (selected) Color(0xFF065F46) else MaterialTheme.colorScheme.onPrimary
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .height(32.dp)
                                                    .testTag("shopping_select_btn_${part.id}")
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Terpilih", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                } else {
                                                    Text("Pilih", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        } else if (activeSubTab == 1) {
            // =====================================
            // SUB-TAB 1: SHOPPING CHECKLIST (CEKLIST)
            // =====================================
            
            // Header Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${shoppingChecklist.size} Barang terpilih",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Reset Button
                    if (shoppingChecklist.isNotEmpty()) {
                        Button(
                            onClick = {
                                viewModel.clearAllShoppingSelections()
                                checkedItems.clear()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("shopping_reset_checklist_btn")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        // Share Button
                        Button(
                            onClick = {
                                val shopNameVal = viewModel.shopName.value
                                val sb = StringBuilder()
                                sb.append("*DAFTAR BELANJA RESTOK SPAREPART*\n")
                                sb.append("Toko: $shopNameVal\n")
                                val sdf = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault())
                                sb.append("Tanggal: ${sdf.format(java.util.Date())}\n")
                                sb.append("==================================\n\n")
                                
                                shoppingChecklist.forEachIndexed { idx, part ->
                                    val checkedMark = if (checkedItems[part.id] == true) "✅ " else "⬜ "
                                    val suggestBuy = (part.minStock - part.stock).coerceAtLeast(1)
                                    sb.append("${idx + 1}. $checkedMark*${part.name}*\n")
                                    sb.append("   - Sisa Stok: ${part.stock} unit (Min: ${part.minStock})\n")
                                    sb.append("   - Estimasi Belanja: $suggestBuy pcs\n")
                                    if (part.location.isNotBlank()) {
                                        sb.append("   - Rak/Lokasi: ${part.location}\n")
                                    }
                                    sb.append("\n")
                                }
                                sb.append("==================================\n")
                                sb.append("Dibuat otomatis oleh Sistem POS & Servis.")

                                try {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        putExtra(Intent.EXTRA_TEXT, sb.toString())
                                        type = "text/plain"
                                    }
                                    val shareIntent = Intent.createChooser(sendIntent, "Bagikan Daftar Belanja")
                                    context.startActivity(shareIntent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Gagal membagikan daftar belanja", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF10B981),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("shopping_share_checklist_btn")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Bagikan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (shoppingChecklist.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlaylistAddCheck,
                            contentDescription = null,
                            tint = Color.LightGray,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Daftar belanja masih kosong.",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.DarkGray
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Silakan pilih item di tab 'Saran Restok' untuk ditambahkan ke daftar pengadaan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(shoppingChecklist, key = { it.id }) { part ->
                        val isChecked = checkedItems[part.id] ?: false
                        val suggestBuy = (part.minStock - part.stock).coerceAtLeast(1)

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shopping_checklist_card_${part.id}"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isChecked) {
                                    Color(0xFFF1F5F9).copy(alpha = 0.8f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (isChecked) 0.dp else 2.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Checklist Checkbox/Indicator
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checkedItems[part.id] = it },
                                    modifier = Modifier.testTag("shopping_checkbox_${part.id}")
                                )
                                
                                Spacer(modifier = Modifier.width(8.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = part.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = if (isChecked) Color.Gray else MaterialTheme.colorScheme.onSurface,
                                        style = if (isChecked) {
                                            androidx.compose.ui.text.TextStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                                        } else {
                                            androidx.compose.ui.text.TextStyle.Default
                                        }
                                    )
                                    
                                    Text(
                                        text = "Stok Sisa: ${part.stock} (Batas: ${part.minStock}) | SKU: ${part.sku.ifBlank { "-" }}",
                                        fontSize = 11.sp,
                                        color = Color.Gray
                                    )

                                    if (part.location.isNotBlank()) {
                                        Text(
                                            text = "Lokasi: ${part.location}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                // Recommendation purchase quantity
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Estimasi Beli",
                                        fontSize = 10.sp,
                                        color = Color.Gray
                                    )
                                    Text(
                                        text = "$suggestBuy pcs",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isChecked) Color.Gray else MaterialTheme.colorScheme.primary
                                    )
                                    
                                    Spacer(modifier = Modifier.height(4.dp))
                                    
                                    IconButton(
                                        onClick = { viewModel.toggleShoppingSelection(part) },
                                        modifier = Modifier
                                            .size(24.dp)
                                            .testTag("shopping_remove_from_list_${part.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Cancel,
                                            contentDescription = "Hapus",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (activeSubTab == 2) {
                // =====================================
                // SUB-TAB 2: CUSTOMER PRE-ORDERS
                // =====================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = preOrderSearchQuery,
                        onValueChange = { preOrderSearchQuery = it },
                        placeholder = { Text("Cari pre-order...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            editingPreOrder = null
                            showPreOrderDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(56.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pre-Order")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val filteredPreOrders = preOrders.filter {
                    it.customerName.contains(preOrderSearchQuery, ignoreCase = true) ||
                    it.itemName.contains(preOrderSearchQuery, ignoreCase = true) ||
                    it.customerPhone.contains(preOrderSearchQuery, ignoreCase = true)
                }

                if (filteredPreOrders.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("Belum ada data Pre-Order.", color = Color.Gray)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredPreOrders, key = { it.id }) { order ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(order.itemName, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                                            Text("Pelanggan: ${order.customerName} (${order.customerPhone})", fontSize = 13.sp, color = Color.DarkGray)
                                        }
                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = when (order.status) {
                                                    "Pending" -> Color(0xFFFEF3C7)
                                                    "Dipesan" -> Color(0xFFDBEAFE)
                                                    "Tiba" -> Color(0xFFD1FAE5)
                                                    "Diambil" -> Color(0xFFE2E8F0)
                                                    else -> Color(0xFFFEE2E2)
                                                }
                                            )
                                        ) {
                                            Text(
                                                text = order.status,
                                                color = when (order.status) {
                                                    "Pending" -> Color(0xFFB45309)
                                                    "Dipesan" -> Color(0xFF1D4ED8)
                                                    "Tiba" -> Color(0xFF047857)
                                                    "Diambil" -> Color(0xFF475569)
                                                    else -> Color(0xFFB91C1C)
                                                },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    HorizontalDivider(color = Color(0xFFF1F5F9))
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text("Uang Muka (DP)", fontSize = 11.sp, color = Color.Gray)
                                            Text(viewModel.formatCurrency(order.dp), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF006D32))
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Jumlah Pesanan", fontSize = 11.sp, color = Color.Gray)
                                            Text("${order.qty} pcs", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        }
                                    }

                                    if (order.notes.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text("Catatan: ${order.notes}", fontSize = 12.sp, color = Color.Gray, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = {
                                            viewModel.deletePreOrder(order)
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = Color.Red)
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(
                                            onClick = {
                                                editingPreOrder = order
                                                showPreOrderDialog = true
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Edit Status")
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = {
                                                sharePreOrderReceiptText(context, order, viewModel)
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Struk WA")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeSubTab == 3) {
                // =====================================
                // SUB-TAB 3: REQUESTED ITEMS (AJUKAN BELANJA)
                // =====================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = requestedSearchQuery,
                        onValueChange = { requestedSearchQuery = it },
                        placeholder = { Text("Cari pengajuan belanja...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            editingRequestedItem = null
                            showRequestedDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(56.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ajukan")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val filteredRequests = requestedItems.filter {
                    it.itemName.contains(requestedSearchQuery, ignoreCase = true) ||
                    it.brandOrSpec.contains(requestedSearchQuery, ignoreCase = true) ||
                    it.customerName.contains(requestedSearchQuery, ignoreCase = true)
                }

                if (filteredRequests.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("Belum ada data Ajukan Belanja.", color = Color.Gray)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredRequests, key = { it.id }) { item ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(item.itemName, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                                            if (item.brandOrSpec.isNotBlank()) {
                                                Text("Spesifikasi/Merk: ${item.brandOrSpec}", fontSize = 13.sp, color = Color.Gray)
                                            }
                                        }
                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = when (item.status) {
                                                    "Baru" -> Color(0xFFDBEAFE)
                                                    "Dipesan" -> Color(0xFFFEF3C7)
                                                    "Tersedia" -> Color(0xFFD1FAE5)
                                                    else -> Color(0xFFFEE2E2)
                                                }
                                            )
                                        ) {
                                            Text(
                                                text = item.status,
                                                color = when (item.status) {
                                                    "Baru" -> Color(0xFF1D4ED8)
                                                    "Dipesan" -> Color(0xFFB45309)
                                                    "Tersedia" -> Color(0xFF047857)
                                                    else -> Color(0xFFB91C1C)
                                                },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    HorizontalDivider(color = Color(0xFFF1F5F9))
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text("Peminta (Pelanggan)", fontSize = 11.sp, color = Color.Gray)
                                            Text(if (item.customerName.isBlank()) "-" else "${item.customerName} (${item.customerPhone})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Jumlah Kebutuhan", fontSize = 11.sp, color = Color.Gray)
                                            Text("${item.qty} pcs", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        }
                                    }

                                    if (item.notes.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text("Catatan: ${item.notes}", fontSize = 12.sp, color = Color.Gray, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = {
                                            viewModel.deleteRequestedItem(item)
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = Color.Red)
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(
                                            onClick = {
                                                editingRequestedItem = item
                                                showRequestedDialog = true
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Edit Status / Detail")
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = {
                                                val intentText = "*Kebutuhan Barang Pelanggan*\nBarang: ${item.itemName}\nSpesifikasi: ${item.brandOrSpec}\nJumlah: ${item.qty} pcs\nPelanggan: ${item.customerName} (${item.customerPhone})\nCatatan: ${item.notes}"
                                                try {
                                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                        putExtra(Intent.EXTRA_TEXT, intentText)
                                                        type = "text/plain"
                                                    }
                                                    context.startActivity(Intent.createChooser(sendIntent, "Bagikan ke Supplier"))
                                                } catch (e: Exception) {
                                                    // ignore
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                                        ) {
                                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Hubungi Supplier")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Pre-Order Add/Edit Dialog
            if (showPreOrderDialog) {
                var nameInput by remember { mutableStateOf(editingPreOrder?.customerName ?: "") }
                var phoneInput by remember { mutableStateOf(editingPreOrder?.customerPhone ?: "") }
                var itemInput by remember { mutableStateOf(editingPreOrder?.itemName ?: "") }
                var qtyInput by remember { mutableStateOf(editingPreOrder?.qty?.toString() ?: "1") }
                var dpInput by remember { mutableStateOf(editingPreOrder?.dp?.toString() ?: "0") }
                var statusInput by remember { mutableStateOf(editingPreOrder?.status ?: "Pending") }
                var notesInput by remember { mutableStateOf(editingPreOrder?.notes ?: "") }

                AlertDialog(
                    onDismissRequest = { showPreOrderDialog = false },
                    title = { Text(if (editingPreOrder == null) "Tambah Pre-Order Baru" else "Edit Pre-Order") },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        ) {
                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = { nameInput = it },
                                label = { Text("Nama Pelanggan") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { phoneInput = it },
                                label = { Text("No WhatsApp Pelanggan") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
                            )
                            OutlinedTextField(
                                value = itemInput,
                                onValueChange = { itemInput = it },
                                label = { Text("Nama Barang / Pesanan") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(
                                    value = qtyInput,
                                    onValueChange = { qtyInput = it },
                                    label = { Text("Jumlah (Qty)") },
                                    modifier = Modifier.weight(1f),
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                                )
                                OutlinedTextField(
                                    value = dpInput,
                                    onValueChange = { dpInput = it },
                                    label = { Text("Uang Muka (DP)") },
                                    modifier = Modifier.weight(1.5f),
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                                )
                            }
                            
                            // Status selector
                            Text("Status Pesanan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("Pending", "Dipesan", "Tiba", "Diambil", "Batal").forEach { st ->
                                    FilterChip(
                                        selected = statusInput == st,
                                        onClick = { statusInput = st },
                                        label = { Text(st) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = notesInput,
                                onValueChange = { notesInput = it },
                                label = { Text("Catatan / Keterangan") },
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 3
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (nameInput.isNotBlank() && itemInput.isNotBlank()) {
                                    viewModel.savePreOrder(
                                        id = editingPreOrder?.id ?: 0,
                                        customerName = nameInput,
                                        customerPhone = phoneInput,
                                        dp = dpInput.toDoubleOrNull() ?: 0.0,
                                        itemName = itemInput,
                                        qty = qtyInput.toIntOrNull() ?: 1,
                                        status = statusInput,
                                        notes = notesInput
                                    )
                                    showPreOrderDialog = false
                                } else {
                                    Toast.makeText(context, "Nama pelanggan & Nama barang wajib diisi!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Simpan")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showPreOrderDialog = false }) {
                            Text("Batal")
                        }
                    }
                )
            }

            // Requested Item Add/Edit Dialog
            if (showRequestedDialog) {
                var itemNameInput by remember { mutableStateOf(editingRequestedItem?.itemName ?: "") }
                var brandInput by remember { mutableStateOf(editingRequestedItem?.brandOrSpec ?: "") }
                var qtyInput by remember { mutableStateOf(editingRequestedItem?.qty?.toString() ?: "1") }
                var custNameInput by remember { mutableStateOf(editingRequestedItem?.customerName ?: "") }
                var custPhoneInput by remember { mutableStateOf(editingRequestedItem?.customerPhone ?: "") }
                var statusInput by remember { mutableStateOf(editingRequestedItem?.status ?: "Baru") }
                var notesInput by remember { mutableStateOf(editingRequestedItem?.notes ?: "") }

                AlertDialog(
                    onDismissRequest = { showRequestedDialog = false },
                    title = { Text(if (editingRequestedItem == null) "Ajukan Belanja Baru" else "Edit Pengajuan Belanja") },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        ) {
                            OutlinedTextField(
                                value = itemNameInput,
                                onValueChange = { itemNameInput = it },
                                label = { Text("Nama Barang Yang Dicari") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = brandInput,
                                onValueChange = { brandInput = it },
                                label = { Text("Merk / Spesifikasi") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = qtyInput,
                                onValueChange = { qtyInput = it },
                                label = { Text("Jumlah (Qty)") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                            )
                            OutlinedTextField(
                                value = custNameInput,
                                onValueChange = { custNameInput = it },
                                label = { Text("Nama Pelanggan (Peminta)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = custPhoneInput,
                                onValueChange = { custPhoneInput = it },
                                label = { Text("No WhatsApp Pelanggan") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
                            )
                            
                            // Status Selector
                            Text("Status Pengajuan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("Baru", "Dipesan", "Tersedia", "Ditolak").forEach { st ->
                                    FilterChip(
                                        selected = statusInput == st,
                                        onClick = { statusInput = st },
                                        label = { Text(st) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = notesInput,
                                onValueChange = { notesInput = it },
                                label = { Text("Catatan Tambahan") },
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 3
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (itemNameInput.isNotBlank()) {
                                    viewModel.saveRequestedItem(
                                        id = editingRequestedItem?.id ?: 0,
                                        itemName = itemNameInput,
                                        brandOrSpec = brandInput,
                                        qty = qtyInput.toIntOrNull() ?: 1,
                                        customerName = custNameInput,
                                        customerPhone = custPhoneInput,
                                        status = statusInput,
                                        notes = notesInput
                                    )
                                    showRequestedDialog = false
                                } else {
                                    Toast.makeText(context, "Nama barang wajib diisi!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Simpan")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRequestedDialog = false }) {
                            Text("Batal")
                        }
                    }
                )
            }
        }
    }
}

fun sharePreOrderReceiptText(context: android.content.Context, order: PreOrder, viewModel: ShoppingViewModel) {
    try {
        val sName = viewModel.shopName.value
        val sAddress = viewModel.shopAddress.value
        val sPhone = viewModel.shopPhone.value
        val sFooter = viewModel.shopFooter.value

        val sb = java.lang.StringBuilder()
        sb.append("========= ${sName.uppercase()} =========\n")
        sb.append("$sAddress\n")
        sb.append("Telp/WA: $sPhone\n")
        sb.append("----------------------------------------\n")
        sb.append("TANDA TERIMA PRE-ORDER\n")
        sb.append("----------------------------------------\n")
        sb.append("Nama Pelanggan:  ${order.customerName}\n")
        sb.append("No WhatsApp:     ${order.customerPhone}\n")
        sb.append("Nama Pesanan:    ${order.itemName}\n")
        sb.append("Jumlah (Qty):    ${order.qty} pcs\n")
        sb.append("Uang Muka (DP):  ${viewModel.formatCurrency(order.dp)}\n")
        sb.append("Status Pesanan:  ${order.status}\n")
        sb.append("Tanggal:         ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(order.createdAt))}\n")
        sb.append("----------------------------------------\n")
        sb.append("Catatan: ${order.notes.ifBlank { "-" }}\n")
        sb.append("----------------------------------------\n")
        sb.append("$sFooter\n")
        sb.append("========================================\n")

        val sendIntent = android.content.Intent().apply {
            action = android.content.Intent.ACTION_SEND
            putExtra(android.content.Intent.EXTRA_TEXT, sb.toString())
            type = "text/plain"
        }
        val shareIntent = android.content.Intent.createChooser(sendIntent, "Cetak/Bagikan Struk Pre-Order")
        context.startActivity(shareIntent)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Gagal membagikan struk pre-order: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
    }
}

fun getRemainingIgnoreDays(ignoredUntil: Long): String {
    val diffMs = ignoredUntil - System.currentTimeMillis()
    if (diffMs <= 0) return "0 hari"
    val hours = (diffMs / (1000L * 60L * 60L)).toInt()
    if (hours < 24) {
        return "$hours jam"
    }
    val days = hours / 24
    return "$days hari"
}

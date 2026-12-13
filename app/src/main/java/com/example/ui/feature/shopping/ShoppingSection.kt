package com.example.ui.feature.shopping

import com.example.ui.theme.*

import com.example.ui.*
import com.example.ui.components.EmptyState
import com.example.ui.components.SearchBar
import com.example.ui.components.SectionCard
import com.example.ui.components.BentoButton

import android.app.DatePickerDialog
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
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
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Kelola pengadaan stok sparepart dengan analisis cerdas",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
                            Text("Saran", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            Text("Ceklis (${shoppingChecklist.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            Text("PO (${preOrders.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            Text("Ajuan (${requestedItems.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (activeSubTab == 0) {
                ShoppingRecommendationTab(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    selectedFilterPill = selectedFilterPill,
                    onSelectedFilterPillChange = { selectedFilterPill = it },
                    selectedSortBy = selectedSortBy,
                    onSelectedSortByChange = { selectedSortBy = it },
                    filteredAndSortedParts = filteredAndSortedParts,
                    totalSoldMap = totalSoldMap,
                    now = now,
                    viewModel = viewModel
                )
        } else if (activeSubTab == 1) {
            ShoppingChecklistTab(
                shoppingChecklist = shoppingChecklist,
                checkedItems = checkedItems,
                viewModel = viewModel
            )
        } else if (activeSubTab == 2) {
            PreOrderTab(
                preOrders = preOrders,
                viewModel = viewModel,
                onAddPreOrder = {
                    editingPreOrder = null
                    showPreOrderDialog = true
                },
                onEditPreOrder = { order ->
                    editingPreOrder = order
                    showPreOrderDialog = true
                }
            )
        } else if (activeSubTab == 3) {
            RequestedItemsTab(
                requestedItems = requestedItems,
                viewModel = viewModel,
                onAddRequest = {
                    editingRequestedItem = null
                    showRequestedDialog = true
                },
                onEditRequest = { item ->
                    editingRequestedItem = item
                    showRequestedDialog = true
                }
            )
        }

        // Pre-Order Add/Edit Dialog
        if (showPreOrderDialog) {
            PreOrderDialog(
                editingPreOrder = editingPreOrder,
                viewModel = viewModel,
                onDismiss = { showPreOrderDialog = false }
            )
        }

        // Requested Item Add/Edit Dialog
        if (showRequestedDialog) {
            RequestedItemDialog(
                editingRequestedItem = editingRequestedItem,
                viewModel = viewModel,
                onDismiss = { showRequestedDialog = false }
            )
        }
    }
}
}

private fun wrapReceiptLines(
    text: String,
    paint: android.graphics.Paint,
    maxWidth: Float
): List<String> {
    if (text.isBlank()) return listOf("-")
    val lines = mutableListOf<String>()
    text.split('\n').forEach { paragraph ->
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) {
            lines.add("")
        } else {
            var currentLine = StringBuilder()
            trimmed.split(Regex("\\s+")).forEach { word ->
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    currentLine = StringBuilder(candidate)
                } else {
                    if (currentLine.isNotEmpty()) {
                        lines.add(currentLine.toString())
                        currentLine = StringBuilder()
                    }
                    if (paint.measureText(word) <= maxWidth) {
                        currentLine.append(word)
                    } else {
                        var chunk = StringBuilder()
                        for (ch in word) {
                            val next = chunk.toString() + ch
                            if (paint.measureText(next) <= maxWidth) {
                                chunk.append(ch)
                            } else {
                                if (chunk.isNotEmpty()) lines.add(chunk.toString())
                                chunk = StringBuilder(ch.toString())
                            }
                        }
                        currentLine = chunk
                    }
                }
            }
            if (currentLine.isNotEmpty()) {
                lines.add(currentLine.toString())
            }
        }
    }
    return if (lines.isEmpty()) listOf("-") else lines
}

fun generatePreOrderReceiptBitmap(order: PreOrder, viewModel: ShoppingViewModel): Bitmap {
    val width = 600
    val margin = 40f
    val contentWidth = width - (margin * 2)

    val paint = android.graphics.Paint().apply {
        color = android.graphics.Color.BLACK
        isAntiAlias = true
        textSize = 22f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.NORMAL)
    }

    val boldPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.BLACK
        isAntiAlias = true
        textSize = 24f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }

    val titlePaint = android.graphics.Paint().apply {
        color = android.graphics.Color.BLACK
        isAntiAlias = true
        textSize = 30f
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }

    val sName = viewModel.shopName.value.uppercase()
    val sAddress = viewModel.shopAddress.value
    val sPhone = viewModel.shopPhone.value
    val sFooter = viewModel.shopFooter.value
    val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(order.createdAt))
    val dash = "--------------------------------------"

    val labelColumnWidth = 225f
    val valueStartX = margin + labelColumnWidth
    val valueMaxWidth = contentWidth - labelColumnWidth

    val shopNameLines = wrapReceiptLines(sName, titlePaint, contentWidth)
    val shopAddressLines = wrapReceiptLines(sAddress, paint, contentWidth)
    val shopPhoneLines = wrapReceiptLines("Telp/WA: $sPhone", paint, contentWidth)
    val customerLines = wrapReceiptLines(order.customerName.ifBlank { "-" }, paint, valueMaxWidth)
    val phoneLines = wrapReceiptLines(order.customerPhone.ifBlank { "-" }, paint, valueMaxWidth)
    val itemLines = wrapReceiptLines(order.itemName.ifBlank { "-" }, boldPaint, contentWidth)
    val statusLines = wrapReceiptLines(order.status.ifBlank { "-" }, paint, valueMaxWidth)
    val noteLines = wrapReceiptLines(order.notes.ifBlank { "-" }, paint, contentWidth)
    val footerLines = wrapReceiptLines(sFooter, paint, contentWidth)

    val detailRowCount = 1 + customerLines.size + phoneLines.size + 1 + 1 + statusLines.size + 1
    val headerLinesHeight = (shopNameLines.size * 40f) + (shopAddressLines.size * 35f) + (shopPhoneLines.size * 35f)
    val calculatedHeight = (
        60f +
        headerLinesHeight +
        10f + 40f + // dash
        45f +       // title
        40f +       // dash
        (detailRowCount * 35f) +
        10f +
        35f +       // "Nama Pesanan:"
        (itemLines.size * 35f) +
        15f +
        40f +       // dash
        35f +       // "Catatan:"
        (noteLines.size * 35f) +
        15f +
        40f +       // dash
        (footerLines.size * 35f) +
        50f         // bottom padding
    ).toInt().coerceAtLeast(650)

    val bitmap = Bitmap.createBitmap(width, calculatedHeight, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)

    var y = 60f

    fun drawCenteredLines(lines: List<String>, linePaint: android.graphics.Paint, step: Float) {
        lines.forEach { line ->
            canvas.drawText(line, (width - linePaint.measureText(line)) / 2f, y, linePaint)
            y += step
        }
    }

    fun drawLabeledLines(label: String, valueLines: List<String>) {
        canvas.drawText(label, margin, y, paint)
        valueLines.forEachIndexed { idx, line ->
            canvas.drawText(line, valueStartX, y, paint)
            y += 35f
            if (idx < valueLines.lastIndex && y > calculatedHeight - 20f) return@forEachIndexed
        }
    }

    drawCenteredLines(shopNameLines, titlePaint, 40f)
    drawCenteredLines(shopAddressLines, paint, 35f)
    drawCenteredLines(shopPhoneLines, paint, 35f)
    y += 10f

    canvas.drawText(dash, (width - paint.measureText(dash)) / 2f, y, paint)
    y += 40f

    val receiptTitle = "TANDA TERIMA PRE-ORDER"
    canvas.drawText(receiptTitle, (width - boldPaint.measureText(receiptTitle)) / 2f, y, boldPaint)
    y += 45f

    canvas.drawText(dash, (width - paint.measureText(dash)) / 2f, y, paint)
    y += 40f

    drawLabeledLines("No:", listOf("PO-${order.id}"))
    drawLabeledLines("Nama Pelanggan:", customerLines)
    drawLabeledLines("No WhatsApp:", phoneLines)

    canvas.drawText("Nama Pesanan:", margin, y, paint)
    y += 35f
    itemLines.forEach { line ->
        canvas.drawText(line, margin, y, boldPaint)
        y += 35f
    }
    y += 5f

    drawLabeledLines("Jumlah:", listOf("${order.qty} pcs"))
    drawLabeledLines("Uang Muka (DP):", listOf(viewModel.formatCurrency(order.dp)))
    drawLabeledLines("Status:", statusLines)
    drawLabeledLines("Tanggal:", listOf(dateStr))
    y += 10f

    canvas.drawText(dash, (width - paint.measureText(dash)) / 2f, y, paint)
    y += 40f

    canvas.drawText("Catatan:", margin, y, paint)
    y += 35f
    noteLines.forEach { line ->
        canvas.drawText(line, margin, y, paint)
        y += 35f
    }
    y += 15f

    canvas.drawText(dash, (width - paint.measureText(dash)) / 2f, y, paint)
    y += 40f

    drawCenteredLines(footerLines, paint, 35f)

    return bitmap
}

fun sharePreOrderReceiptAsPng(context: Context, order: PreOrder, viewModel: ShoppingViewModel) {
    try {
        val bitmap = generatePreOrderReceiptBitmap(order, viewModel)
        val file = File(context.cacheDir, "receipts/FixPlus_PO_${order.id}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shopName = viewModel.shopName.value
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "Tanda terima pre-order dari $shopName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val shareIntent = Intent.createChooser(sendIntent, "Bagikan Struk Pre-Order").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(shareIntent)
    } catch (e: Exception) {
        Toast.makeText(context, "Gagal membagikan struk pre-order: ${e.message}", Toast.LENGTH_SHORT).show()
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

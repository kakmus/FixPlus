package com.example.ui.feature.shopping

import com.example.ui.theme.*

import com.example.ui.theme.extendedColors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PreOrder
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreOrderTab(
    preOrders: List<PreOrder>,
    viewModel: ShoppingViewModel,
    onAddPreOrder: () -> Unit,
    onEditPreOrder: (PreOrder) -> Unit
) {
    val context = LocalContext.current
    var preOrderSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isSortExpanded by remember { mutableStateOf(false) }
    var selectedSortBy by remember { mutableStateOf("Tanggal") } // "Tanggal", "Nama Barang", "Nama Pelanggan", "DP"
    var sortAscending by remember { mutableStateOf(false) } // Default descending for Date (newest first)
    var selectedPreOrderDetail by remember { mutableStateOf<PreOrder?>(null) }

    val filteredPreOrders = preOrders.filter {
        it.customerName.contains(preOrderSearchQuery, ignoreCase = true) ||
        it.itemName.contains(preOrderSearchQuery, ignoreCase = true) ||
        it.customerPhone.contains(preOrderSearchQuery, ignoreCase = true)
    }

    val sortedPreOrders = remember(filteredPreOrders, selectedSortBy, sortAscending) {
        val sorted = when (selectedSortBy) {
            "Nama Barang" -> filteredPreOrders.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.itemName })
            "Nama Pelanggan" -> filteredPreOrders.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.customerName })
            "DP" -> filteredPreOrders.sortedBy { it.dp }
            else -> filteredPreOrders.sortedBy { it.createdAt }
        }
        if (sortAscending) sorted else sorted.reversed()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Expandable Search Bar & Sort Dropdown Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isSearchExpanded) {
                    Text(
                        text = "Daftar Pre-Order",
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
                            contentDescription = "Cari",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = preOrderSearchQuery,
                        onValueChange = { preOrderSearchQuery = it },
                        placeholder = { Text("Cari pre-order...", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (preOrderSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { preOrderSearchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    isSearchExpanded = false
                                    preOrderSearchQuery = ""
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
                            .testTag("preorder_search_input")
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
                            "Tanggal" to "Tanggal",
                            "Nama Barang" to "Nama Barang",
                            "Nama Pelanggan" to "Nama Pelanggan",
                            "DP" to "Uang Muka"
                        ).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    selectedSortBy = key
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

            if (sortedPreOrders.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.PlaylistAddCheck,
                    message = "Belum ada data Pre-Order.",
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(sortedPreOrders, key = { it.id }) { order ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPreOrderDetail = order }
                                .testTag("preorder_item_card_${order.id}"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RadiusLarge
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = order.itemName,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Tanggal: " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date(order.createdAt)),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowRight,
                                    contentDescription = "Detail",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAddPreOrder,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .testTag("add_preorder_fab"),
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(Icons.Default.Add, contentDescription = "Tambah Pre-Order")
        }

        if (selectedPreOrderDetail != null) {
            val order = selectedPreOrderDetail!!
            AlertDialog(
                onDismissRequest = { selectedPreOrderDetail = null },
                title = {
                    Text(
                        text = "Detail Pre-Order",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        DetailRow(label = "Nama Barang", value = order.itemName)
                        DetailRow(label = "Nama Pelanggan", value = order.customerName)
                        DetailRow(label = "No WhatsApp", value = order.customerPhone)
                        DetailRow(label = "Jumlah Pesanan", value = "${order.qty} pcs")
                        DetailRow(label = "Uang Muka (DP)", value = viewModel.formatCurrency(order.dp))
                        DetailRow(label = "Tanggal Dibuat", value = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(order.createdAt)))
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Status",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val ext = MaterialTheme.extendedColors
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = when (order.status) {
                                        "Pending" -> ext.warningContainer
                                        "Dipesan" -> ext.infoContainer
                                        "Tiba" -> ext.successContainer
                                        "Diambil" -> MaterialTheme.colorScheme.surfaceContainerHighest
                                        else -> ext.errorContainer
                                    }
                                )
                            ) {
                                Text(
                                    text = order.status,
                                    color = when (order.status) {
                                        "Pending" -> ext.onWarningContainer
                                        "Dipesan" -> ext.onInfoContainer
                                        "Tiba" -> ext.onSuccessContainer
                                        "Diambil" -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> ext.onErrorContainer
                                    },
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (order.notes.isNotBlank()) {
                            DetailRow(label = "Catatan", value = order.notes, isItalic = true)
                        }
                    }
                },
                confirmButton = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Delete Button
                            Button(
                                onClick = {
                                    viewModel.deletePreOrder(order)
                                    selectedPreOrderDetail = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                shape = RadiusSmall,
                                modifier = Modifier.weight(1f).testTag("detail_delete_preorder_btn")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Hapus", style = MaterialTheme.typography.labelMedium)
                            }
                            
                            Spacer(modifier = Modifier.width(8.dp))
                            
                            // Edit Button
                            OutlinedButton(
                                onClick = {
                                    onEditPreOrder(order)
                                    selectedPreOrderDetail = null
                                },
                                shape = RadiusSmall,
                                modifier = Modifier.weight(1.2f).testTag("detail_edit_preorder_btn")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit Status", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        
                        // Share Pre-Order Receipt Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    sharePreOrderReceiptAsPng(context, order, viewModel)
                                    selectedPreOrderDetail = null
                                },
                                shape = RadiusSmall,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("detail_share_preorder_btn")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Bagikan Struk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = {
                                    sharePreOrderReceiptText(context, order, viewModel)
                                    selectedPreOrderDetail = null
                                },
                                shape = RadiusSmall,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("detail_share_preorder_text_btn")
                            ) {
                                Text("Teks", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        
                        // Close / Dismiss Button
                        TextButton(
                            onClick = { selectedPreOrderDetail = null },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text("Tutup")
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, isItalic: Boolean = false) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal
        )
    }
}

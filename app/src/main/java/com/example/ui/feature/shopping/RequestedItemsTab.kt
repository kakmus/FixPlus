package com.example.ui.feature.shopping

import com.example.ui.theme.*

import com.example.ui.theme.extendedColors

import android.content.Intent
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
import com.example.data.RequestedItem
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestedItemsTab(
    requestedItems: List<RequestedItem>,
    viewModel: ShoppingViewModel,
    onAddRequest: () -> Unit,
    onEditRequest: (RequestedItem) -> Unit
) {
    val context = LocalContext.current
    var requestedSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isSortExpanded by remember { mutableStateOf(false) }
    var selectedSortBy by remember { mutableStateOf("Tanggal") } // "Tanggal", "Nama Barang", "Jumlah", "Status"
    var sortAscending by remember { mutableStateOf(false) } // Default descending for Date (newest first)
    var selectedRequestDetail by remember { mutableStateOf<RequestedItem?>(null) }

    val filteredRequests = requestedItems.filter {
        it.itemName.contains(requestedSearchQuery, ignoreCase = true) ||
        it.brandOrSpec.contains(requestedSearchQuery, ignoreCase = true) ||
        it.customerName.contains(requestedSearchQuery, ignoreCase = true)
    }

    val sortedRequests = remember(filteredRequests, selectedSortBy, sortAscending) {
        val sorted = when (selectedSortBy) {
            "Nama Barang" -> filteredRequests.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.itemName })
            "Jumlah" -> filteredRequests.sortedBy { it.qty }
            "Status" -> filteredRequests.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.status })
            else -> filteredRequests.sortedBy { it.createdAt }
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
                        text = "Pengajuan Belanja",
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
                        value = requestedSearchQuery,
                        onValueChange = { requestedSearchQuery = it },
                        placeholder = { Text("Cari pengajuan...", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (requestedSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { requestedSearchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    isSearchExpanded = false
                                    requestedSearchQuery = ""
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
                            .testTag("requested_search_input")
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
                            "Jumlah" to "Jumlah",
                            "Status" to "Status"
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

            if (sortedRequests.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Assignment,
                    message = "Belum ada data Ajukan Belanja.",
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(sortedRequests, key = { it.id }) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedRequestDetail = item }
                                .testTag("requested_item_card_${item.id}"),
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
                                        text = item.itemName,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Tanggal: " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date(item.createdAt)),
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
            onClick = onAddRequest,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .testTag("add_request_fab"),
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(Icons.Default.Add, contentDescription = "Tambah Pengajuan")
        }

        if (selectedRequestDetail != null) {
            val item = selectedRequestDetail!!
            AlertDialog(
                onDismissRequest = { selectedRequestDetail = null },
                title = {
                    Text(
                        text = "Detail Pengajuan Belanja",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        DetailRow(label = "Nama Barang", value = item.itemName)
                        DetailRow(label = "Spesifikasi / Merk", value = item.brandOrSpec.ifBlank { "-" })
                        DetailRow(label = "Peminta (Pelanggan)", value = if (item.customerName.isBlank()) "-" else "${item.customerName} (${item.customerPhone})")
                        DetailRow(label = "Jumlah Kebutuhan", value = "${item.qty} pcs")
                        DetailRow(label = "Tanggal Pengajuan", value = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(item.createdAt)))
                        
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
                                    containerColor = when (item.status) {
                                        "Baru" -> ext.infoContainer
                                        "Dipesan" -> ext.warningContainer
                                        "Tersedia" -> ext.successContainer
                                        else -> ext.errorContainer
                                    }
                                )
                            ) {
                                Text(
                                    text = item.status,
                                    color = when (item.status) {
                                        "Baru" -> ext.onInfoContainer
                                        "Dipesan" -> ext.onWarningContainer
                                        "Tersedia" -> ext.onSuccessContainer
                                        else -> ext.onErrorContainer
                                    },
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (item.notes.isNotBlank()) {
                            DetailRow(label = "Catatan", value = item.notes, isItalic = true)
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
                                    viewModel.deleteRequestedItem(item)
                                    selectedRequestDetail = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                shape = RadiusSmall,
                                modifier = Modifier.weight(1f).testTag("detail_delete_requested_btn")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Hapus", style = MaterialTheme.typography.labelMedium)
                            }
                            
                            Spacer(modifier = Modifier.width(8.dp))
                            
                            // Edit Button
                            OutlinedButton(
                                onClick = {
                                    onEditRequest(item)
                                    selectedRequestDetail = null
                                },
                                shape = RadiusSmall,
                                modifier = Modifier.weight(1.5f).testTag("detail_edit_requested_btn")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit Status / Detail", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        
                        // Contact Supplier Button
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
                                selectedRequestDetail = null
                            },
                            shape = RadiusSmall,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.extendedColors.success,
                                contentColor = MaterialTheme.extendedColors.onSuccess
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("detail_contact_supplier_btn")
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Hubungi Supplier")
                        }
                        
                        // Close / Dismiss Button
                        TextButton(
                            onClick = { selectedRequestDetail = null },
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

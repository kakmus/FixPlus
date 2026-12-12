package com.example.ui.feature.shopping

import com.example.ui.theme.*

import com.example.ui.theme.extendedColors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SparePart
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusFull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingRecommendationTab(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedFilterPill: String,
    onSelectedFilterPillChange: (String) -> Unit,
    selectedSortBy: String,
    onSelectedSortByChange: (String) -> Unit,
    filteredAndSortedParts: List<SparePart>,
    totalSoldMap: Map<String, Int>,
    now: Long,
    viewModel: ShoppingViewModel
) {
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isSortExpanded by remember { mutableStateOf(false) }
    var sortAscending by remember { mutableStateOf(true) }

    val finalParts = remember(filteredAndSortedParts, sortAscending) {
        if (sortAscending) filteredAndSortedParts else filteredAndSortedParts.reversed()
    }

    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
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
                    text = "Saran Restok",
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
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Cari berdasarkan nama atau SKU...", fontSize = 12.sp) },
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
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            IconButton(onClick = {
                                isSearchExpanded = false
                                onSearchQueryChange("")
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
                        .testTag("shopping_search_input")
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
                        "Warning" to "Peringatan",
                        "Sold" to "Terjual",
                        "Stock" to "Stok",
                        "Name" to "Nama"
                    ).forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                            onClick = {
                                onSelectedSortByChange(key)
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
                    onClick = { onSelectedFilterPillChange(id) },
                    label = { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    modifier = Modifier.testTag("shopping_filter_chip_$id")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (finalParts.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Info,
                message = "Tidak ada saran stok yang cocok.",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(finalParts, key = { it.id }) { part ->
                    val totalSold = totalSoldMap[part.name] ?: 0
                    val isLowStock = part.stock <= part.minStock
                    val isIgnored = now < part.shoppingIgnoredUntil
                    
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("shopping_item_card_${part.id}"),
                        shape = RadiusLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isLowStock && !isIgnored) {
                                MaterialTheme.extendedColors.errorContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isLowStock && !isIgnored) MaterialTheme.extendedColors.error.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                            Text(
                                text = part.name,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLowStock && !isIgnored) MaterialTheme.extendedColors.onErrorContainer else MaterialTheme.colorScheme.onSurface
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "SKU: ${part.sku.ifBlank { "-" }} | Lokasi: ${part.location.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Terjual: $totalSold unit",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (isIgnored) {
                                        val remaining = getRemainingIgnoreDays(part.shoppingIgnoredUntil)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(top = 4.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.HourglassEmpty,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "Diabaikan ($remaining)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Stok: ${part.stock} / Min: ${part.minStock}",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Ignore Options Trigger / Button
                                if (isIgnored) {
                                    Button(
                                        onClick = { viewModel.ignoreSparePartForDays(part, 0) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        shape = RadiusSmall,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .height(32.dp)
                                            .testTag("shopping_unignore_btn_${part.id}")
                                    ) {
                                        Text("Batal Abaikan", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                } else {
                                    var showIgnoreMenu by remember { mutableStateOf(false) }
                                    Box {
                                        Button(
                                            onClick = { showIgnoreMenu = true },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            shape = RadiusSmall,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .height(32.dp)
                                                .testTag("shopping_ignore_trigger_${part.id}")
                                        ) {
                                            Text("Abaikan", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                                    text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                                                    onClick = {
                                                        viewModel.ignoreSparePartForDays(part, days)
                                                        showIgnoreMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Select Button
                                val selected = part.isShoppingSelected
                                Button(
                                    onClick = { viewModel.toggleShoppingSelection(part) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) MaterialTheme.extendedColors.successContainer else MaterialTheme.colorScheme.primary,
                                        contentColor = if (selected) MaterialTheme.extendedColors.onSuccessContainer else MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RadiusSmall,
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
                                        Text("Terpilih", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    } else {
                                        Text("Pilih", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

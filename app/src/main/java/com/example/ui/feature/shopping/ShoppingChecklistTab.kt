package com.example.ui.feature.shopping

import com.example.ui.theme.*

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SparePart
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.extendedColors

@Composable
fun ShoppingChecklistTab(
    shoppingChecklist: List<SparePart>,
    checkedItems: SnapshotStateMap<Int, Boolean>,
    viewModel: ShoppingViewModel
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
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
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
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
                        shape = RadiusSmall,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("shopping_reset_checklist_btn")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    // Share Button
                    Button(
                        onClick = {
                            val shopNameVal = viewModel.shopName.value
                            val sb = java.lang.StringBuilder()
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
                            containerColor = MaterialTheme.extendedColors.success,
                            contentColor = MaterialTheme.extendedColors.onSuccess
                        ),
                        shape = RadiusSmall,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("shopping_share_checklist_btn")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Bagikan", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (shoppingChecklist.isEmpty()) {
            EmptyState(
                icon = Icons.Default.PlaylistAddCheck,
                message = "Daftar belanja masih kosong.",
                modifier = Modifier.weight(1f)
            )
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
                            .padding(vertical = 4.dp)
                            .testTag("shopping_checklist_card_${part.id}"),
                        shape = RadiusLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isChecked) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Checklist Checkbox/Indicator
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checkedItems[part.id] = it },
                                modifier = Modifier.testTag("shopping_checkbox_${part.id}")
                            )
                            
                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = part.name,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (isChecked) TextDecoration.LineThrough else null),
                                    color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Stok Sisa: ${part.stock} (Batas: ${part.minStock}) | SKU: ${part.sku.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (part.location.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Lokasi: ${part.location}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // Recommendation purchase quantity
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Estimasi Beli",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = "$suggestBuy pcs",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                
                                Spacer(modifier = Modifier.height(8.dp))
                                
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
                                        modifier = Modifier.size(20.dp)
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

package com.example.ui.feature.cashier

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CashDrawerMovement
import com.example.data.CashDrawerSession
import com.example.data.CashDrawerShiftSummary
import com.example.data.Transaction
import com.example.data.buildCashDrawerShiftReportText
import com.example.data.calculateCashDrawerShiftSummary
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashDrawerStatusCard(
    activeSession: CashDrawerSession?,
    activeSummary: CashDrawerShiftSummary?,
    totalSessionsCount: Int,
    formatCurrency: (Double) -> String,
    onOpenDrawerClick: () -> Unit,
    onCloseDrawerClick: () -> Unit,
    onAddMovementClick: () -> Unit,
    onManageHistoryClick: () -> Unit
) {
    val ext = MaterialTheme.extendedColors
    val timeFormat = remember { SimpleDateFormat("dd MMM, HH:mm", Locale("id", "ID")) }

    if (activeSession == null) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cash_drawer_status_card"),
            shape = RadiusLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, ext.warning.copy(alpha = 0.45f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(ext.warningContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Kas laci tertutup",
                            tint = ext.onWarningContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Kas Laci Belum Dibuka",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ext.warningContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "TERTUTUP",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.onWarningContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = "Catat modal awal sebelum memulai shift kasir hari ini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenDrawerClick,
                        shape = RadiusMedium,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("btn_open_cash_drawer")
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Buka Kas Laci",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (totalSessionsCount > 0) {
                        OutlinedButton(
                            onClick = onManageHistoryClick,
                            shape = RadiusMedium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("btn_cash_drawer_history")
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Riwayat Shift ($totalSessionsCount)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    } else {
        val summary = activeSummary
        val expectedCash = summary?.expectedCash ?: activeSession.openingCash
        val cashSales = summary?.cashSalesTotal ?: 0.0
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cash_drawer_status_card"),
            shape = RadiusLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(ext.successContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PointOfSale,
                            contentDescription = "Kas laci terbuka",
                            tint = ext.onSuccessContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Kas Laci Aktif",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ext.successContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "TERBUKA",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.onSuccessContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = "Dibuka oleh ${activeSession.openedBy} · ${timeFormat.format(Date(activeSession.openedAt))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Mini Bento Metrics Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RadiusMedium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            text = "Modal Awal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatCurrency(activeSession.openingCash),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = "Tunai Masuk",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatCurrency(cashSales),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1.1f).padding(start = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "Saldo Laci",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatCurrency(expectedCash),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAddMovementClick,
                        shape = RadiusMedium,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("btn_add_cash_movement")
                    ) {
                        Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Kas +/-", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onManageHistoryClick,
                        shape = RadiusMedium,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("btn_manage_cash_drawer")
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Detail & Shift", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    Button(
                        onClick = onCloseDrawerClick,
                        shape = RadiusMedium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("btn_close_cash_drawer")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Tutup Kas", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenCashDrawerDialog(
    operatorName: String,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit,
    onConfirmOpen: suspend (Double, String) -> Result<CashDrawerSession>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var openingCashInput by remember { mutableStateOf("") }
    var openingNotesInput by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedCash = openingCashInput.toDoubleOrNull() ?: 0.0
    val presets = listOf(0.0 to "Rp 0", 100_000.0 to "100 rb", 200_000.0 to "200 rb", 300_000.0 to "300 rb", 500_000.0 to "500 rb")

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Buka Kas Laci", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RadiusSmall,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Petugas Shift", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(operatorName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }

                OutlinedTextField(
                    value = openingCashInput,
                    onValueChange = { raw ->
                        openingCashInput = raw.filter { it.isDigit() }
                        errorMsg = null
                    },
                    label = { Text("Modal Awal Laci (Rp)") },
                    placeholder = { Text("0") },
                    prefix = { Text("Rp ") },
                    supportingText = {
                        Text(
                            text = "Terbaca: ${formatCurrency(parsedCash)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RadiusMedium,
                    modifier = Modifier.fillMaxWidth().testTag("input_opening_cash")
                )

                Text(
                    text = "Pilih Cepat Modal Awal",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (amount, label) ->
                        val selected = parsedCash.toLong() == amount.toLong() && (openingCashInput.isNotBlank() || amount == 0.0)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                openingCashInput = if (amount == 0.0) "0" else amount.toLong().toString()
                            },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                OutlinedTextField(
                    value = openingNotesInput,
                    onValueChange = { openingNotesInput = it },
                    label = { Text("Catatan Pembukaan (Opsional)") },
                    placeholder = { Text("Contoh: Pecahan uang kecil siap") },
                    maxLines = 3,
                    shape = RadiusMedium,
                    modifier = Modifier.fillMaxWidth().testTag("input_opening_notes")
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    isSubmitting = true
                    errorMsg = null
                    scope.launch {
                        val res = onConfirmOpen(parsedCash, openingNotesInput)
                        isSubmitting = false
                        res.onSuccess {
                            Toast.makeText(context, "Kas laci dibuka (${formatCurrency(it.openingCash)})", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.onFailure { err ->
                            errorMsg = err.localizedMessage ?: "Gagal membuka kas laci."
                        }
                    }
                },
                shape = RadiusMedium,
                modifier = Modifier.testTag("btn_confirm_open_cash_drawer")
            ) {
                Text(if (isSubmitting) "Membuka..." else "Buka Kas Laci", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = !isSubmitting,
                onClick = onDismiss,
                shape = RadiusMedium
            ) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashMovementDialog(
    session: CashDrawerSession,
    initialType: String = "OUT",
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit,
    onConfirmMovement: suspend (String, Double, String, String) -> Result<CashDrawerMovement>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = MaterialTheme.extendedColors

    var movementType by remember { mutableStateOf(initialType) } // "IN" or "OUT"
    val inCategories = listOf("Tambah Modal", "Uang Kembalian", "Setoran Lain")
    val outCategories = listOf("Belanja Operasional", "Konsumsi / Makan", "Ongkir / Kurir", "Gaji Owner", "Setor ke Pemilik", "Lainnya")
    val activeCategories = if (movementType == "IN") inCategories else outCategories
    var selectedCategory by remember(movementType) { mutableStateOf(activeCategories.first()) }
    var amountInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedAmount = amountInput.toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.SwapVert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Catat Mutasi Kas Laci", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = movementType == "IN",
                        onClick = { movementType = "IN"; errorMsg = null },
                        label = { Text("Kas Masuk (+)", fontWeight = FontWeight.Bold) },
                        leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ext.successContainer,
                            selectedLabelColor = ext.onSuccessContainer,
                            selectedLeadingIconColor = ext.onSuccessContainer
                        ),
                        modifier = Modifier.weight(1f).testTag("chip_movement_in")
                    )
                    FilterChip(
                        selected = movementType == "OUT",
                        onClick = { movementType = "OUT"; errorMsg = null },
                        label = { Text("Kas Keluar (-)", fontWeight = FontWeight.Bold) },
                        leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.weight(1f).testTag("chip_movement_out")
                    )
                }

                Text(
                    text = "Kategori",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeCategories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                        )
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { raw ->
                        amountInput = raw.filter { it.isDigit() }
                        errorMsg = null
                    },
                    label = { Text("Nominal (Rp)") },
                    prefix = { Text("Rp ") },
                    supportingText = {
                        if (parsedAmount > 0.0) {
                            Text(
                                text = formatCurrency(parsedAmount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RadiusMedium,
                    modifier = Modifier.fillMaxWidth().testTag("input_movement_amount")
                )

                OutlinedTextField(
                    value = notesInput,
                    onValueChange = { notesInput = it },
                    label = { Text("Keterangan / Keperluan") },
                    placeholder = {
                        Text(if (movementType == "IN") "Contoh: Tambahan uang receh kembalian" else "Contoh: Beli lakban & plastik packing")
                    },
                    maxLines = 3,
                    shape = RadiusMedium,
                    modifier = Modifier.fillMaxWidth().testTag("input_movement_notes")
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    if (parsedAmount <= 0.0) {
                        errorMsg = "Masukkan nominal lebih dari Rp 0."
                        return@Button
                    }
                    isSubmitting = true
                    errorMsg = null
                    scope.launch {
                        val res = onConfirmMovement(movementType, parsedAmount, selectedCategory, notesInput)
                        isSubmitting = false
                        res.onSuccess {
                            val label = if (it.type == "IN") "Kas masuk" else "Kas keluar"
                            Toast.makeText(context, "$label ${formatCurrency(it.amount)} tersimpan (${session.sessionCode})", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.onFailure { err ->
                            errorMsg = err.localizedMessage ?: "Gagal mencatat mutasi kas."
                        }
                    }
                },
                shape = RadiusMedium,
                modifier = Modifier.testTag("btn_confirm_cash_movement")
            ) {
                Text(
                    text = if (isSubmitting) "Menyimpan..." else if (movementType == "IN") "Simpan Kas Masuk" else "Simpan Kas Keluar",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = !isSubmitting,
                onClick = onDismiss,
                shape = RadiusMedium
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun CloseCashDrawerDialog(
    summary: CashDrawerShiftSummary,
    operatorName: String,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit,
    onConfirmClose: suspend (Double, String) -> Result<CashDrawerSession>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = MaterialTheme.extendedColors
    val session = summary.session

    var actualCashInput by remember { mutableStateOf("") }
    var closingNotesInput by remember { mutableStateOf("") }
    var showDenominationHelper by remember { mutableStateOf(false) }
    val denominations = remember { listOf(100_000L, 50_000L, 20_000L, 10_000L, 5_000L, 2_000L, 1_000L) }
    val denomCounts = remember { mutableStateMapOf<Long, Int>() }
    var coinTotalInput by remember { mutableStateOf("") }

    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val actualCashValue = actualCashInput.toDoubleOrNull() ?: 0.0
    val hasEnteredActual = actualCashInput.isNotBlank()
    val diff = actualCashValue - summary.expectedCash

    fun recalculateFromDenoms() {
        val billsSum = denominations.sumOf { denom -> denom * (denomCounts[denom] ?: 0) }
        val coinsSum = coinTotalInput.toLongOrNull() ?: 0L
        actualCashInput = (billsSum + coinsSum).toString()
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text("Tutup Kas Laci", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RadiusMedium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SummaryAmountRow("Modal Awal Laci", formatCurrency(session.openingCash))
                        SummaryAmountRow(
                            "(+) Penjualan Tunai (${summary.cashTransactionsCount} tx)",
                            formatCurrency(summary.cashSalesTotal),
                            valueColor = MaterialTheme.colorScheme.primary
                        )
                        SummaryAmountRow(
                            "(+) Kas Masuk Manual",
                            formatCurrency(summary.manualCashInTotal),
                            valueColor = ext.success
                        )
                        SummaryAmountRow(
                            "(-) Kas Keluar Manual",
                            "- ${formatCurrency(summary.manualCashOutTotal)}",
                            valueColor = MaterialTheme.colorScheme.error
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saldo Seharusnya",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = formatCurrency(summary.expectedCash),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (summary.nonCashTotal > 0.0) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            SummaryAmountRow(
                                "Info Non-Tunai (${summary.nonCashTransactionsCount} tx)",
                                formatCurrency(summary.nonCashTotal),
                                valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Hitung Uang Fisik di Laci",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { showDenominationHelper = !showDenominationHelper },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (showDenominationHelper) "Tutup Pecahan" else "Pecahan", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(
                                onClick = {
                                    actualCashInput = summary.expectedCash.toLong().coerceAtLeast(0L).toString()
                                    errorMsg = null
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Sama dgn Estimasi", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AnimatedVisibility(visible = showDenominationHelper) {
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Kalkulator Pecahan Rupiah",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                denominations.forEach { denom ->
                                    val count = denomCounts[denom] ?: 0
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = formatCurrency(denom.toDouble()),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedButton(
                                                onClick = {
                                                    denomCounts[denom] = (count - 1).coerceAtLeast(0)
                                                    recalculateFromDenoms()
                                                },
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Text("-")
                                            }
                                            Text(
                                                text = count.toString(),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp)
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    denomCounts[denom] = count + 1
                                                    recalculateFromDenoms()
                                                },
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Text("+")
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = coinTotalInput,
                                    onValueChange = { raw ->
                                        coinTotalInput = raw.filter { it.isDigit() }
                                        recalculateFromDenoms()
                                    },
                                    label = { Text("Total Uang Koin (Rp)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RadiusSmall,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = actualCashInput,
                        onValueChange = { raw ->
                            actualCashInput = raw.filter { it.isDigit() }
                            errorMsg = null
                        },
                        label = { Text("Total Uang Fisik di Laci (Rp)") },
                        placeholder = { Text("Masukkan hasil hitung uang tunai") },
                        prefix = { Text("Rp ") },
                        supportingText = {
                            if (hasEnteredActual) {
                                Text("Terbaca: ${formatCurrency(actualCashValue)}", style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth().testTag("input_actual_closing_cash")
                    )
                }

                if (hasEnteredActual) {
                    val (badgeBg, badgeFg, badgeText, badgeIcon) = when {
                        abs(diff) < 0.5 -> Quadruple(
                            ext.successContainer,
                            ext.onSuccessContainer,
                            "Selisih: Cocok / Pas (Rp 0)",
                            Icons.Default.CheckCircle
                        )
                        diff > 0 -> Quadruple(
                            ext.infoContainer,
                            ext.onInfoContainer,
                            "Selisih: Lebih +${formatCurrency(diff)}",
                            Icons.Default.AccountBalanceWallet
                        )
                        else -> Quadruple(
                            ext.errorContainer,
                            ext.onErrorContainer,
                            "Selisih: Kurang -${formatCurrency(abs(diff))}",
                            Icons.Default.Warning
                        )
                    }
                    Surface(
                        shape = RadiusSmall,
                        color = badgeBg
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(badgeIcon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(18.dp))
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = closingNotesInput,
                    onValueChange = { closingNotesInput = it },
                    label = { Text("Catatan Penutupan / Keterangan Selisih") },
                    placeholder = { Text("Opsional, misal: disetor ke brankas/owner") },
                    maxLines = 3,
                    shape = RadiusMedium,
                    modifier = Modifier.fillMaxWidth().testTag("input_closing_notes")
                )

                Text(
                    text = "Ditutup oleh: $operatorName",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                onClick = {
                    if (!hasEnteredActual) {
                        errorMsg = "Masukkan nominal uang fisik di laci terlebih dahulu."
                        return@Button
                    }
                    isSubmitting = true
                    errorMsg = null
                    scope.launch {
                        val res = onConfirmClose(actualCashValue, closingNotesInput)
                        isSubmitting = false
                        res.onSuccess {
                            Toast.makeText(context, "Kas laci ${it.sessionCode} berhasil ditutup.", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.onFailure { err ->
                            errorMsg = err.localizedMessage ?: "Gagal menutup kas laci."
                        }
                    }
                },
                shape = RadiusMedium,
                modifier = Modifier.testTag("btn_confirm_close_cash_drawer")
            ) {
                Text(if (isSubmitting) "Menutup..." else "Konfirmasi Tutup Kas", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = !isSubmitting,
                onClick = onDismiss,
                shape = RadiusMedium
            ) {
                Text("Batal")
            }
        }
    )
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
internal fun SummaryAmountRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun CashDrawerManagerDialog(
    viewModel: AppViewModel,
    sessions: List<CashDrawerSession>,
    movements: List<CashDrawerMovement>,
    transactions: List<Transaction>,
    activeSession: CashDrawerSession?,
    shopName: String,
    isUserAdmin: Boolean,
    onDismiss: () -> Unit,
    onOpenDrawerRequest: () -> Unit,
    onAddMovementRequest: (String) -> Unit,
    onCloseDrawerRequest: (CashDrawerSession) -> Unit
) {
    val context = LocalContext.current
    var selectedSubTab by remember(activeSession) { mutableStateOf(if (activeSession != null) 0 else 1) }
    var selectedDetailSession by remember { mutableStateOf<CashDrawerSession?>(null) }
    var sessionToDelete by remember { mutableStateOf<CashDrawerSession?>(null) }

    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")) }
    val timeOnlyFmt = remember { SimpleDateFormat("HH:mm", Locale("id", "ID")) }
    val ext = MaterialTheme.extendedColors

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f),
                shape = RadiusLarge,
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.PointOfSale,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Kas Laci & Shift Kasir",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (activeSession != null) "Status: Terbuka (${activeSession.sessionCode})" else "Status: Tertutup",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (activeSession != null) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("btn_close_cash_drawer_modal")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup Modal Kas Laci")
                        }
                    }

                    // Segmented Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RadiusMedium)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("Shift Aktif", "Riwayat Shift (${sessions.size})").forEachIndexed { idx, label ->
                            val active = selectedSubTab == idx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RadiusSmall)
                                    .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { selectedSubTab = idx }
                                    .padding(vertical = 8.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (selectedSubTab == 0) {
                        if (activeSession == null) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    EmptyState(
                                        icon = Icons.Default.Lock,
                                        message = "Belum ada kas laci yang terbuka saat ini."
                                    )
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onOpenDrawerRequest()
                                        },
                                        shape = RadiusMedium
                                    ) {
                                        Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Buka Kas Laci", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            val summary = remember(activeSession, transactions, movements) {
                                calculateCashDrawerShiftSummary(activeSession, transactions, movements)
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                item {
                                    ShiftSummaryDetailCard(
                                        summary = summary,
                                        formatCurrency = viewModel::formatCurrency,
                                        dateTimeFmt = dateTimeFmt
                                    )
                                }

                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onAddMovementRequest("IN") },
                                            shape = RadiusMedium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Kas Masuk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        OutlinedButton(
                                            onClick = { onAddMovementRequest("OUT") },
                                            shape = RadiusMedium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Kas Keluar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val reportText = buildCashDrawerShiftReportText(shopName, summary, viewModel::formatCurrency)
                                                shareCashDrawerText(context, reportText)
                                            },
                                            shape = RadiusMedium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Bagikan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Button(
                                            onClick = { onCloseDrawerRequest(activeSession) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ),
                                            shape = RadiusMedium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Tutup Kas", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }

                                item {
                                    Text(
                                        text = "Mutasi Kas Manual Shift Ini (${summary.movements.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                if (summary.movements.isEmpty()) {
                                    item {
                                        Card(
                                            shape = RadiusMedium,
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = "Belum ada catatan kas masuk atau kas keluar manual pada shift ini.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    }
                                } else {
                                    items(summary.movements, key = { it.createdAt }) { mov ->
                                        CashMovementItemCard(
                                            movement = mov,
                                            formatCurrency = viewModel::formatCurrency,
                                            timeLabel = timeOnlyFmt.format(Date(mov.createdAt))
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (sessions.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyState(
                                    icon = Icons.Default.History,
                                    message = "Belum ada riwayat buka tutup kas laci."
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(sessions, key = { it.sessionCode }) { s ->
                                    val isOpen = s.status == "OPEN"
                                    val diff = s.discrepancy ?: 0.0
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedDetailSession = s },
                                        shape = RadiusMedium,
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = dateTimeFmt.format(Date(s.openedAt)),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                )
                                                val (chipBg, chipFg, chipText) = when {
                                                    isOpen -> Triple(ext.successContainer, ext.onSuccessContainer, "TERBUKA")
                                                    abs(diff) < 0.5 -> Triple(ext.successContainer, ext.onSuccessContainer, "PAS / COCOK")
                                                    diff > 0 -> Triple(ext.infoContainer, ext.onInfoContainer, "LEBIH +${viewModel.formatCurrency(diff)}")
                                                    else -> Triple(ext.errorContainer, ext.onErrorContainer, "KURANG -${viewModel.formatCurrency(abs(diff))}")
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(chipBg)
                                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = chipText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = chipFg,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                            Text(
                                                text = if (isOpen) {
                                                    "Dibuka oleh: ${s.openedBy} · ${s.sessionCode}"
                                                } else {
                                                    "Buka: ${s.openedBy} · Tutup: ${s.closedBy ?: "-"} (${s.closedAt?.let { timeOnlyFmt.format(Date(it)) } ?: "-"})"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Modal: ${viewModel.formatCurrency(s.openingCash)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (!isOpen && s.actualCash != null) {
                                                    Text(
                                                        text = "Fisik: ${viewModel.formatCurrency(s.actualCash)} / Est: ${viewModel.formatCurrency(s.expectedCash ?: 0.0)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface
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

    selectedDetailSession?.let { detailSession ->
        val detailSummary = remember(detailSession, transactions, movements) {
            calculateCashDrawerShiftSummary(detailSession, transactions, movements)
        }
        AlertDialog(
            onDismissRequest = { selectedDetailSession = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Detail Shift ${detailSession.sessionCode}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (isUserAdmin && detailSession.status == "CLOSED") {
                        IconButton(onClick = { sessionToDelete = detailSession }) {
                            Icon(Icons.Default.Delete, contentDescription = "Hapus Riwayat Shift", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ShiftSummaryDetailCard(
                        summary = detailSummary,
                        formatCurrency = viewModel::formatCurrency,
                        dateTimeFmt = dateTimeFmt
                    )
                    if (detailSummary.movements.isNotEmpty()) {
                        Text(
                            text = "Mutasi Kas (${detailSummary.movements.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        detailSummary.movements.forEach { mov ->
                            CashMovementItemCard(
                                movement = mov,
                                formatCurrency = viewModel::formatCurrency,
                                timeLabel = timeOnlyFmt.format(Date(mov.createdAt))
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val text = buildCashDrawerShiftReportText(shopName, detailSummary, viewModel::formatCurrency)
                        shareCashDrawerText(context, text)
                    },
                    shape = RadiusMedium
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bagikan Rekap")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            val text = buildCashDrawerShiftReportText(shopName, detailSummary, viewModel::formatCurrency)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Rekap Kas Laci", text))
                            Toast.makeText(context, "Rekap disalin", Toast.LENGTH_SHORT).show()
                        },
                        shape = RadiusMedium
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Salin")
                    }
                    TextButton(onClick = { selectedDetailSession = null }) {
                        Text("Tutup")
                    }
                }
            }
        )
    }

    sessionToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = { Text("Hapus Riwayat Shift?", fontWeight = FontWeight.Bold) },
            text = { Text("Hapus catatan kas laci ${target.sessionCode}? Tindakan ini juga menghapus mutasi kas manual pada shift tersebut.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCashDrawerSession(target)
                        sessionToDelete = null
                        selectedDetailSession = null
                        Toast.makeText(context, "Riwayat shift dihapus", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToDelete = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
internal fun ShiftSummaryDetailCard(
    summary: CashDrawerShiftSummary,
    formatCurrency: (Double) -> String,
    dateTimeFmt: SimpleDateFormat
) {
    val s = summary.session
    val ext = MaterialTheme.extendedColors
    val expected = s.expectedCash ?: summary.expectedCash

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryAmountRow("Buka Shift", "${dateTimeFmt.format(Date(s.openedAt))} (${s.openedBy})")
            if (s.closedAt != null) {
                SummaryAmountRow("Tutup Shift", "${dateTimeFmt.format(Date(s.closedAt))} (${s.closedBy ?: "-"})")
            }
            HorizontalDivider()
            SummaryAmountRow("Modal Awal Laci", formatCurrency(s.openingCash))
            SummaryAmountRow("(+) Penjualan Tunai (${summary.cashTransactionsCount} tx)", formatCurrency(summary.cashSalesTotal), MaterialTheme.colorScheme.primary)
            SummaryAmountRow("(+) Kas Masuk Manual", formatCurrency(summary.manualCashInTotal), ext.success)
            SummaryAmountRow("(-) Kas Keluar Manual", "- ${formatCurrency(summary.manualCashOutTotal)}", MaterialTheme.colorScheme.error)
            HorizontalDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Saldo Kas Seharusnya", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(formatCurrency(expected), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
            }
            if (s.actualCash != null) {
                val diff = s.discrepancy ?: (s.actualCash - expected)
                SummaryAmountRow("Uang Fisik Laci", formatCurrency(s.actualCash), MaterialTheme.colorScheme.onSurface)
                SummaryAmountRow(
                    "Selisih",
                    when {
                        abs(diff) < 0.5 -> "Cocok / Pas (Rp 0)"
                        diff > 0 -> "Lebih +${formatCurrency(diff)}"
                        else -> "Kurang -${formatCurrency(abs(diff))}"
                    },
                    when {
                        abs(diff) < 0.5 -> ext.success
                        diff > 0 -> ext.info
                        else -> MaterialTheme.colorScheme.error
                    }
                )
            }
            if (summary.nonCashTotal > 0.0) {
                HorizontalDivider()
                SummaryAmountRow("Non-Tunai (${summary.nonCashTransactionsCount} tx)", formatCurrency(summary.nonCashTotal))
                if (summary.transferTotal > 0.0) SummaryAmountRow("  • Transfer", formatCurrency(summary.transferTotal), MaterialTheme.colorScheme.onSurfaceVariant)
                if (summary.eWalletTotal > 0.0) SummaryAmountRow("  • E-Wallet", formatCurrency(summary.eWalletTotal), MaterialTheme.colorScheme.onSurfaceVariant)
                if (summary.cardTotal > 0.0) SummaryAmountRow("  • Kartu", formatCurrency(summary.cardTotal), MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (s.openingNotes.isNotBlank()) {
                Text("Catatan Buka: ${s.openingNotes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (s.closingNotes.isNotBlank()) {
                Text("Catatan Tutup: ${s.closingNotes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun CashMovementItemCard(
    movement: CashDrawerMovement,
    formatCurrency: (Double) -> String,
    timeLabel: String
) {
    val ext = MaterialTheme.extendedColors
    val isIn = movement.type.equals("IN", ignoreCase = true)
    Card(
        shape = RadiusMedium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isIn) ext.successContainer else MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isIn) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                    contentDescription = if (isIn) "Kas masuk" else "Kas keluar",
                    tint = if (isIn) ext.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = movement.category,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (movement.notes.isNotBlank()) {
                    Text(
                        text = movement.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "$timeLabel · ${movement.createdBy}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = (if (isIn) "+ " else "- ") + formatCurrency(movement.amount),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (isIn) ext.success else MaterialTheme.colorScheme.error,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

internal fun shareCashDrawerText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Bagikan Rekap Kas Laci"))
}

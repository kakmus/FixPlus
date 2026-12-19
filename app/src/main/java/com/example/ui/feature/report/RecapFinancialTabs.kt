package com.example.ui.feature.report

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.IjinStatus
import com.example.data.RecapBonItem
import com.example.data.RecapIjinItem
import com.example.data.RecapPayrollItem
import com.example.data.RecapSummaryItem
import com.example.data.RecapUiState
import com.example.data.SnapshotStatus
import com.example.data.Technician
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PayrollComponentRow(
    val id: String,
    val komponen: String,
    val hitungan: String,
    val jumlah: Double?,
    val isDeduction: Boolean = false
)

// =============================================================================
// TAB 5: GAJI
// =============================================================================
@Composable
fun RecapPayrollTab(
    state: RecapUiState,
    singleTechnicianSelected: Boolean,
    isAdmin: Boolean,
    formatCurrency: (Double) -> String,
    onOpenRateDialog: (RecapPayrollItem) -> Unit
) {
    val hasMissingSnapshot = remember(state.gaji) {
        state.gaji.any { it.snapshotStatus == SnapshotStatus.KOSONG }
    }
    var weekPickerTechId by remember { mutableStateOf<Int?>(null) }

    val warningBanner: (@Composable () -> Unit)? = if (hasMissingSnapshot) {
        {
            Card(
                shape = RadiusMedium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.warningContainer),
                border = BorderStroke(1.dp, MaterialTheme.extendedColors.warning.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.extendedColors.onWarningContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Sebagian minggu belum memiliki tarif. Baris kosong ditampilkan \"—\" dan diabaikan dari total.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.extendedColors.onWarningContainer,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else null

    val dateRangeFmt = remember { SimpleDateFormat("dd MMM", Locale("id", "ID")) }
    val yearFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }

    if (singleTechnicianSelected && state.ringkasan.size == 1) {
        val summary = state.ringkasan.first()
        val techGajiRows = remember(state.gaji, summary.teknisiId) {
            state.gaji.filter { it.teknisiId == summary.teknisiId }
        }
        val techHasMissing = remember(techGajiRows) {
            techGajiRows.any { it.snapshotStatus == SnapshotStatus.KOSONG }
        }
        val validWeeks = remember(techGajiRows) {
            techGajiRows.filter { it.snapshotStatus == SnapshotStatus.ADA }
        }

        val componentRows = remember(summary, techGajiRows, validWeeks, isAdmin, formatCurrency) {
            val totalHadirValid = validWeeks.sumOf { it.hariHadir }
            val totalPoinValid = validWeeks.sumOf { it.totalPoin }
            val totalPotongan = techGajiRows.sumOf { it.potonganBon }
            val allEmpty = validWeeks.isEmpty()

            val tarifLabel = when {
                allEmpty -> "Tarif belum diatur"
                !isAdmin -> "$totalHadirValid hari (${validWeeks.size} minggu)"
                techGajiRows.size == 1 && techGajiRows.first().tarifHarian != null ->
                    "$totalHadirValid hari × ${formatCurrency(techGajiRows.first().tarifHarian!!)}"
                else -> "$totalHadirValid hari (${validWeeks.size}/${techGajiRows.size} minggu)"
            }
            val poinLabel = when {
                allEmpty -> "Tarif belum diatur"
                !isAdmin -> "$totalPoinValid poin (${validWeeks.size} minggu)"
                techGajiRows.size == 1 && techGajiRows.first().nilaiPoin != null ->
                    "$totalPoinValid poin × ${formatCurrency(techGajiRows.first().nilaiPoin!!)}"
                else -> "$totalPoinValid poin (${validWeeks.size}/${techGajiRows.size} minggu)"
            }
            val bonusLabel = when {
                allEmpty -> "Tarif belum diatur"
                !isAdmin -> "${validWeeks.count { (it.bonusTarget ?: 0.0) > 0.0 }}/${validWeeks.size} minggu tercapai"
                techGajiRows.size == 1 -> {
                    val g = techGajiRows.first()
                    val target = g.targetPoin ?: 0
                    val bonusVal = g.bonusTarget ?: 0.0
                    if (target <= 0) "Tanpa target"
                    else if (bonusVal > 0.0) "Tercapai (≥ $target poin)"
                    else "Belum (target $target poin)"
                }
                else -> "${validWeeks.count { (it.bonusTarget ?: 0.0) > 0.0 }}/${validWeeks.size} minggu tercapai"
            }

            listOf(
                PayrollComponentRow("harian", "Gaji harian", tarifLabel, summary.totalGajiPokok),
                PayrollComponentRow("poin", "Poin servis", poinLabel, summary.totalPendapatanPoin),
                PayrollComponentRow("bonus", "Bonus target", bonusLabel, summary.totalBonus),
                PayrollComponentRow("potongan", "Potongan bon", "Potongan periode ini", totalPotongan, isDeduction = true)
            )
        }

        val netSalary = summary.totalGajiBersih
        val columns = remember(netSalary, formatCurrency) {
            listOf<RecapColumn<PayrollComponentRow>>(
                RecapColumn(
                    id = "komponen",
                    title = "Komponen",
                    widthPercent = 32f,
                    minWidth = 112.dp,
                    sortSelector = { it.komponen },
                    totalText = "Gaji bersih"
                ) { row ->
                    Text(
                        text = row.komponen,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                RecapColumn(
                    id = "hitungan",
                    title = "Hitungan",
                    widthPercent = 38f,
                    minWidth = 136.dp,
                    sortSelector = { it.hitungan },
                    totalText = ""
                ) { row ->
                    Text(
                        text = row.hitungan,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.jumlah == null) MaterialTheme.extendedColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                RecapColumn(
                    id = "jumlah",
                    title = "Jumlah",
                    widthPercent = 30f,
                    minWidth = 112.dp,
                    textAlign = TextAlign.End,
                    sortSelector = {
                        val v = it.jumlah ?: Double.NEGATIVE_INFINITY
                        if (it.isDeduction && it.jumlah != null) -v else v
                    },
                    totalText = netSalary?.let { formatCurrency(it) } ?: "—"
                ) { row ->
                    val amount = row.jumlah
                    val display = when {
                        amount == null -> "—"
                        row.isDeduction && amount > 0.0 -> "-${formatCurrency(amount)}"
                        else -> formatCurrency(amount)
                    }
                    Text(
                        text = display,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            amount == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            row.isDeduction && amount > 0.0 -> MaterialTheme.colorScheme.error
                            amount > 0.0 -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }

        RecapTable(
            columns = columns,
            rows = componentRows,
            rowKey = { _, item -> item.id },
            totalLabel = "Gaji bersih",
            totalBadgeText = if (techHasMissing) "Belum lengkap" else null,
            emptyTitle = "Belum ada data gaji",
            emptySubtitle = "Pilih periode lain untuk melihat rincian gaji.",
            tableTestTag = "recap_table_gaji_detail",
            topContent = warningBanner,
            bottomContent = if (isAdmin && techGajiRows.isNotEmpty()) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Tarif per Minggu",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        techGajiRows.forEach { weekItem ->
                            val isEmpty = weekItem.snapshotStatus == SnapshotStatus.KOSONG
                            val periodLabel = "${dateRangeFmt.format(Date(weekItem.weekStartMillis))} – ${yearFmt.format(Date(weekItem.weekEndMillis))}"
                            Card(
                                shape = RadiusLarge,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(
                                    1.dp,
                                    if (isEmpty) MaterialTheme.extendedColors.warning.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "$periodLabel (${weekItem.periode})",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isEmpty) {
                                            Text(
                                                text = "Tarif belum diatur • Gaji: —",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.extendedColors.warning,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        } else {
                                            Text(
                                                text = "${formatCurrency(weekItem.tarifHarian ?: 0.0)}/hari • ${formatCurrency(weekItem.nilaiPoin ?: 0.0)}/poin • Gaji ${formatCurrency(weekItem.gajiBersih ?: 0.0)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (isEmpty) {
                                        Button(
                                            onClick = { onOpenRateDialog(weekItem) },
                                            shape = RadiusMedium,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("recap_set_rate_${weekItem.teknisiId}_${weekItem.periode}")
                                        ) {
                                            Text("Tetapkan tarif", maxLines = 1)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { onOpenRateDialog(weekItem) },
                                            shape = RadiusMedium,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("recap_revise_rate_${weekItem.teknisiId}_${weekItem.periode}")
                                        ) {
                                            Text("Revisi tarif", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else null
        )
    } else {
        // Mode Semua teknisi: satu baris per teknisi
        val rows = state.ringkasan
        val validRows = remember(rows) { rows.filter { !it.isCompletelyEmpty } }
        val hasAnyIncomplete = remember(rows) { rows.any { !it.allWeeksHaveSnapshot } }

        val totalGajiHarian = remember(validRows) {
            if (validRows.isEmpty()) null else validRows.sumOf { it.totalGajiPokok ?: 0.0 }
        }
        val totalPoinRp = remember(validRows) {
            if (validRows.isEmpty()) null else validRows.sumOf { it.totalPendapatanPoin ?: 0.0 }
        }
        val totalBonus = remember(validRows) {
            if (validRows.isEmpty()) null else validRows.sumOf { it.totalBonus ?: 0.0 }
        }
        val totalPotongan = remember(state.gaji) { state.gaji.sumOf { it.potonganBon } }
        val totalBersih = remember(validRows) {
            if (validRows.isEmpty()) null else validRows.sumOf { it.totalGajiBersih ?: 0.0 }
        }

        val potonganByTech = remember(state.gaji) {
            state.gaji.groupBy { it.teknisiId }.mapValues { (_, list) -> list.sumOf { it.potonganBon } }
        }
        val gajiByTech = remember(state.gaji) { state.gaji.groupBy { it.teknisiId } }

        val columns = remember(
            totalGajiHarian,
            totalPoinRp,
            totalBonus,
            totalPotongan,
            totalBersih,
            potonganByTech,
            gajiByTech,
            isAdmin,
            formatCurrency
        ) {
            buildList<RecapColumn<RecapSummaryItem>> {
                add(
                    RecapColumn(
                        id = "teknisi",
                        title = "Teknisi",
                        widthPercent = if (isAdmin) 20f else 22f,
                        minWidth = 114.dp,
                        sortSelector = { it.namaTeknisi.lowercase(Locale.ROOT) },
                        totalText = "Total"
                    ) { item ->
                        Column {
                            Text(
                                text = item.namaTeknisi,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.isCompletelyEmpty) {
                                Text(
                                    text = "Tarif belum diatur",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.extendedColors.warning,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (item.missingWeeksCount > 0) {
                                Text(
                                    text = "Belum lengkap",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.extendedColors.warning,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                )
                add(
                    RecapColumn(
                        id = "harian",
                        title = "Gaji harian",
                        widthPercent = if (isAdmin) 15f else 18f,
                        minWidth = 100.dp,
                        textAlign = TextAlign.End,
                        sortSelector = { it.totalGajiPokok ?: Double.NEGATIVE_INFINITY },
                        totalText = totalGajiHarian?.let { formatCurrency(it) } ?: "—"
                    ) { item ->
                        val v = item.totalGajiPokok
                        Text(
                            text = v?.let { formatCurrency(it) } ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (v == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                add(
                    RecapColumn(
                        id = "poin_rp",
                        title = "Poin",
                        widthPercent = if (isAdmin) 14f else 16f,
                        minWidth = 92.dp,
                        textAlign = TextAlign.End,
                        sortSelector = { it.totalPendapatanPoin ?: Double.NEGATIVE_INFINITY },
                        totalText = totalPoinRp?.let { formatCurrency(it) } ?: "—"
                    ) { item ->
                        val v = item.totalPendapatanPoin
                        Text(
                            text = v?.let { formatCurrency(it) } ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (v == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                add(
                    RecapColumn(
                        id = "bonus",
                        title = "Bonus",
                        widthPercent = if (isAdmin) 13f else 14f,
                        minWidth = 88.dp,
                        textAlign = TextAlign.End,
                        sortSelector = { it.totalBonus ?: Double.NEGATIVE_INFINITY },
                        totalText = totalBonus?.let { formatCurrency(it) } ?: "—"
                    ) { item ->
                        val v = item.totalBonus
                        Text(
                            text = v?.let { formatCurrency(it) } ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (v != null && v > 0.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                add(
                    RecapColumn(
                        id = "potongan",
                        title = "Pot. bon",
                        widthPercent = if (isAdmin) 12f else 14f,
                        minWidth = 92.dp,
                        textAlign = TextAlign.End,
                        sortSelector = { potonganByTech[it.teknisiId] ?: 0.0 },
                        totalText = if (totalPotongan > 0.0) "-${formatCurrency(totalPotongan)}" else formatCurrency(0.0)
                    ) { item ->
                        val pot = potonganByTech[item.teknisiId] ?: 0.0
                        Text(
                            text = if (pot > 0.0) "-${formatCurrency(pot)}" else formatCurrency(0.0),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pot > 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                add(
                    RecapColumn(
                        id = "bersih",
                        title = "Gaji bersih",
                        widthPercent = if (isAdmin) 14f else 16f,
                        minWidth = 108.dp,
                        textAlign = TextAlign.End,
                        sortSelector = { it.totalGajiBersih ?: Double.NEGATIVE_INFINITY },
                        totalText = totalBersih?.let { formatCurrency(it) } ?: "—"
                    ) { item ->
                        val v = item.totalGajiBersih
                        Text(
                            text = v?.let { formatCurrency(it) } ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (v == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                if (isAdmin) {
                    add(
                        RecapColumn(
                            id = "aksi_tarif",
                            title = "Tarif",
                            widthPercent = 12f,
                            minWidth = 128.dp,
                            textAlign = TextAlign.Center,
                            totalText = ""
                        ) { item ->
                            val techWeeks = gajiByTech[item.teknisiId].orEmpty()
                            val hasEmptyWeek = techWeeks.any { it.snapshotStatus == SnapshotStatus.KOSONG }
                            val onClickAction = {
                                if (techWeeks.size == 1) {
                                    onOpenRateDialog(techWeeks.first())
                                } else if (techWeeks.size > 1) {
                                    weekPickerTechId = item.teknisiId
                                }
                            }
                            if (techWeeks.isEmpty()) {
                                Text("—", style = MaterialTheme.typography.bodySmall)
                            } else if (hasEmptyWeek) {
                                Button(
                                    onClick = onClickAction,
                                    shape = RadiusMedium,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("recap_set_rate_tech_${item.teknisiId}")
                                ) {
                                    Text(
                                        text = "Tetapkan tarif",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onClickAction,
                                    shape = RadiusMedium,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("recap_revise_rate_tech_${item.teknisiId}")
                                ) {
                                    Text(
                                        text = "Revisi tarif",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }

        RecapTable(
            columns = columns,
            rows = rows,
            rowKey = { _, item -> item.teknisiId },
            initialSortColumnId = "bersih",
            initialSortAscending = false,
            totalLabel = "Total",
            totalBadgeText = if (hasAnyIncomplete) "Belum lengkap" else null,
            emptyTitle = "Belum ada data gaji teknisi",
            emptySubtitle = "Ubah filter periode untuk melihat rekap gaji.",
            tableTestTag = "recap_table_gaji_semua",
            topContent = warningBanner
        )
    }

    val pickTechId = weekPickerTechId
    if (pickTechId != null && isAdmin) {
        val techWeeks = state.gaji.filter { it.teknisiId == pickTechId }
        val techName = techWeeks.firstOrNull()?.namaTeknisi ?: "Teknisi"
        AlertDialog(
            onDismissRequest = { weekPickerTechId = null },
            title = {
                Text(
                    text = "Pilih Minggu • $techName",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    techWeeks.forEach { weekItem ->
                        val isEmpty = weekItem.snapshotStatus == SnapshotStatus.KOSONG
                        val rangeLabel = "${dateRangeFmt.format(Date(weekItem.weekStartMillis))} – ${yearFmt.format(Date(weekItem.weekEndMillis))}"
                        Surface(
                            shape = RadiusMedium,
                            color = if (isEmpty) MaterialTheme.extendedColors.warningContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = rangeLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isEmpty) "Tarif belum diatur" else formatCurrency(weekItem.gajiBersih ?: 0.0),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isEmpty) MaterialTheme.extendedColors.onWarningContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        weekPickerTechId = null
                                        onOpenRateDialog(weekItem)
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (isEmpty) "Tetapkan" else "Revisi")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { weekPickerTechId = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup")
                }
            }
        )
    }
}

// =============================================================================
// TAB 6: IJIN
// =============================================================================
@Composable
fun RecapIjinTab(
    state: RecapUiState,
    isAdmin: Boolean,
    onUpdateStatus: (RecapIjinItem, IjinStatus) -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }
    val rows = state.ijin
    var pendingDecision by remember { mutableStateOf<Pair<RecapIjinItem, IjinStatus>?>(null) }

    val countPending = remember(rows) { rows.count { it.status == IjinStatus.DIAJUKAN } }
    val countApproved = remember(rows) { rows.count { it.status == IjinStatus.DISETUJUI } }

    val columns = remember(rows.size, countPending, countApproved, isAdmin, dateFmt) {
        listOf<RecapColumn<RecapIjinItem>>(
            RecapColumn(
                id = "tanggal",
                title = "Tanggal",
                widthPercent = 24f,
                minWidth = 104.dp,
                sortSelector = { it.dateKey },
                totalText = "Total"
            ) { item ->
                Text(
                    text = if (item.tanggal > 0L) dateFmt.format(Date(item.tanggal)) else item.dateKey,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn(
                id = "teknisi",
                title = "Teknisi",
                widthPercent = 22f,
                minWidth = 98.dp,
                sortSelector = { it.namaTeknisi.lowercase(Locale.ROOT) },
                totalText = "${rows.size} ijin"
            ) { item ->
                Text(
                    text = item.namaTeknisi,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn(
                id = "alasan",
                title = "Alasan",
                widthPercent = 26f,
                minWidth = 114.dp,
                sortSelector = { it.alasan.lowercase(Locale.ROOT) },
                totalText = "$countPending diajukan"
            ) { item ->
                Text(
                    text = item.alasan.ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn(
                id = "status",
                title = "Status",
                widthPercent = 28f,
                minWidth = 148.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.status.ordinal },
                totalText = "$countApproved disetujui"
            ) { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val (bg, fg, label) = when (item.status) {
                        IjinStatus.DISETUJUI -> Triple(
                            MaterialTheme.extendedColors.successContainer,
                            MaterialTheme.extendedColors.onSuccessContainer,
                            "Disetujui"
                        )
                        IjinStatus.DITOLAK -> Triple(
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer,
                            "Ditolak"
                        )
                        IjinStatus.DIAJUKAN -> Triple(
                            MaterialTheme.extendedColors.warningContainer,
                            MaterialTheme.extendedColors.onWarningContainer,
                            "Diajukan"
                        )
                    }
                    RecapBadgePill(text = label, containerColor = bg, contentColor = fg)

                    if (isAdmin) {
                        if (item.status != IjinStatus.DISETUJUI) {
                            IconButton(
                                onClick = { pendingDecision = item to IjinStatus.DISETUJUI },
                                modifier = Modifier.testTag("recap_ijin_approve_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Setujui ijin",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (item.status != IjinStatus.DITOLAK) {
                            IconButton(
                                onClick = { pendingDecision = item to IjinStatus.DITOLAK },
                                modifier = Modifier.testTag("recap_ijin_reject_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Tolak ijin",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        )
    }

    RecapTable(
        columns = columns,
        rows = rows,
        rowKey = { _, item -> "${item.source}_${item.id}_${item.dateKey}" },
        initialSortColumnId = "tanggal",
        initialSortAscending = false,
        emptyTitle = "Belum ada data ijin",
        emptySubtitle = "Pengajuan ijin pada periode ini akan tampil di sini.",
        tableTestTag = "recap_table_ijin"
    )

    val decision = pendingDecision
    if (decision != null && isAdmin) {
        val (item, nextStatus) = decision
        val isApprove = nextStatus == IjinStatus.DISETUJUI
        AlertDialog(
            onDismissRequest = { pendingDecision = null },
            title = {
                Text(
                    text = if (isApprove) "Setujui Ijin?" else "Tolak Ijin?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isApprove) {
                        "Setujui ijin ${item.namaTeknisi} tanggal ${dateFmt.format(Date(item.tanggal))}? " +
                            "Kehadiran akan tercatat sebagai Ijin (tanpa gaji hari tersebut)."
                    } else {
                        "Tolak ijin ${item.namaTeknisi} tanggal ${dateFmt.format(Date(item.tanggal))}? " +
                            "Kehadiran akan dikoreksi kembali."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateStatus(item, nextStatus)
                        pendingDecision = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isApprove) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("recap_ijin_confirm_button")
                ) {
                    Text(if (isApprove) "Ya, Setujui" else "Ya, Tolak")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDecision = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

// =============================================================================
// TAB 7: BON
// =============================================================================
@Composable
fun RecapBonTab(
    state: RecapUiState,
    technicians: List<Technician>,
    selectedTechnicianId: String?,
    isAdmin: Boolean,
    formatCurrency: (Double) -> String,
    onAddBon: (teknisiId: Int, nominal: Double, keterangan: String) -> Unit,
    onAddPotongan: (bonId: Int, nominal: Double) -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }
    val rows = state.bon
    val activeBons = remember(rows) { rows.filter { it.source == "BON" && it.sisaBon > 0.0 } }

    var showAddBonDialog by remember { mutableStateOf(false) }
    var showPotonganDialog by remember { mutableStateOf(false) }

    val totalNominal = remember(rows) { rows.sumOf { it.nominal } }
    val totalPotongan = remember(rows) { rows.sumOf { it.totalPotonganPeriode } }
    val totalSisa = remember(rows) { rows.sumOf { it.sisaBon } }

    val columns = remember(totalNominal, totalPotongan, totalSisa, formatCurrency, dateFmt) {
        listOf<RecapColumn<RecapBonItem>>(
            RecapColumn(
                id = "tanggal",
                title = "Tanggal",
                widthPercent = 20f,
                minWidth = 104.dp,
                sortSelector = { it.tanggal },
                totalText = "Total"
            ) { item ->
                Column {
                    Text(
                        text = dateFmt.format(Date(item.tanggal)),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.namaTeknisi,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            RecapColumn(
                id = "nominal",
                title = "Nominal",
                widthPercent = 20f,
                minWidth = 104.dp,
                textAlign = TextAlign.End,
                sortSelector = { it.nominal },
                totalText = formatCurrency(totalNominal)
            ) { item ->
                Text(
                    text = formatCurrency(item.nominal),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn(
                id = "keterangan",
                title = "Keterangan",
                widthPercent = 22f,
                minWidth = 112.dp,
                sortSelector = { it.keterangan.lowercase(Locale.ROOT) },
                totalText = ""
            ) { item ->
                Text(
                    text = item.keterangan.ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn(
                id = "potongan",
                title = "Potongan",
                widthPercent = 19f,
                minWidth = 100.dp,
                textAlign = TextAlign.End,
                sortSelector = { it.totalPotonganPeriode },
                totalText = formatCurrency(totalPotongan)
            ) { item ->
                Text(
                    text = formatCurrency(item.totalPotonganPeriode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            RecapColumn(
                id = "sisa",
                title = "Sisa",
                widthPercent = 19f,
                minWidth = 104.dp,
                textAlign = TextAlign.End,
                sortSelector = { it.sisaBon },
                totalText = formatCurrency(totalSisa)
            ) { item ->
                Text(
                    text = formatCurrency(item.sisaBon),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = if (item.sisaBon > 0.0) MaterialTheme.colorScheme.error else MaterialTheme.extendedColors.onSuccessContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
    }

    RecapTable(
        columns = columns,
        rows = rows,
        rowKey = { _, item -> "${item.source}_${item.bonId}" },
        initialSortColumnId = "tanggal",
        initialSortAscending = false,
        emptyTitle = "Belum ada catatan bon",
        emptySubtitle = if (isAdmin) "Ketuk \"Tambah Bon\" untuk mencatat bon baru." else "Tidak ada data bon pada periode ini.",
        tableTestTag = "recap_table_bon",
        topContent = if (isAdmin) {
            {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showAddBonDialog = true },
                        enabled = technicians.isNotEmpty(),
                        shape = RadiusMedium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("recap_add_bon_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Tambah Bon",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { showPotonganDialog = true },
                        enabled = activeBons.isNotEmpty(),
                        shape = RadiusMedium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("recap_add_bon_potongan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Payments,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Catat Potongan",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else null
    )

    if (showAddBonDialog && isAdmin) {
        AddBonDialog(
            technicians = technicians,
            initialTechnicianId = selectedTechnicianId?.toIntOrNull(),
            onDismiss = { showAddBonDialog = false },
            onSave = { techId, nominal, keterangan ->
                onAddBon(techId, nominal, keterangan)
                showAddBonDialog = false
            }
        )
    }

    if (showPotonganDialog && isAdmin && activeBons.isNotEmpty()) {
        AddBonPotonganDialog(
            activeBons = activeBons,
            formatCurrency = formatCurrency,
            onDismiss = { showPotonganDialog = false },
            onSave = { bonId, nominal ->
                onAddPotongan(bonId, nominal)
                showPotonganDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddBonDialog(
    technicians: List<Technician>,
    initialTechnicianId: Int?,
    onDismiss: () -> Unit,
    onSave: (Int, Double, String) -> Unit
) {
    var selectedTech by remember(technicians, initialTechnicianId) {
        mutableStateOf(
            technicians.firstOrNull { it.id == initialTechnicianId } ?: technicians.firstOrNull()
        )
    }
    var techExpanded by remember { mutableStateOf(false) }
    var nominalText by remember { mutableStateOf("") }
    var keteranganText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Bon", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(
                    expanded = techExpanded,
                    onExpandedChange = { techExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedTech?.name ?: "Pilih teknisi",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Teknisi") },
                        trailingIcon = {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Pilih teknisi")
                        },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .testTag("dialog_bon_technician")
                    )
                    ExposedDropdownMenu(
                        expanded = techExpanded,
                        onDismissRequest = { techExpanded = false }
                    ) {
                        technicians.forEach { tech ->
                            DropdownMenuItem(
                                text = { Text(tech.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    selectedTech = tech
                                    techExpanded = false
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = nominalText,
                    onValueChange = {
                        nominalText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("Nominal (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_bon_nominal")
                )

                OutlinedTextField(
                    value = keteranganText,
                    onValueChange = { keteranganText = it },
                    label = { Text("Keterangan") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_bon_keterangan")
                )

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tech = selectedTech
                    val amount = nominalText.toDoubleOrNull() ?: 0.0
                    when {
                        tech == null -> errorText = "Pilih teknisi terlebih dahulu."
                        amount <= 0.0 -> errorText = "Nominal harus lebih dari Rp0."
                        else -> onSave(tech.id, amount, keteranganText.trim())
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dialog_bon_save_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddBonPotonganDialog(
    activeBons: List<RecapBonItem>,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit,
    onSave: (Int, Double) -> Unit
) {
    var selectedBon by remember(activeBons) { mutableStateOf(activeBons.firstOrNull()) }
    var bonExpanded by remember { mutableStateOf(false) }
    var nominalText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catat Potongan Bon", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(
                    expanded = bonExpanded,
                    onExpandedChange = { bonExpanded = it }
                ) {
                    val displayText = selectedBon?.let {
                        "${it.namaTeknisi} • Sisa ${formatCurrency(it.sisaBon)}"
                    } ?: "Pilih bon"
                    OutlinedTextField(
                        value = displayText,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Bon Aktif") },
                        trailingIcon = {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Pilih bon aktif")
                        },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .testTag("dialog_potongan_bon")
                    )
                    ExposedDropdownMenu(
                        expanded = bonExpanded,
                        onDismissRequest = { bonExpanded = false }
                    ) {
                        activeBons.forEach { bon ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${bon.namaTeknisi} • Sisa ${formatCurrency(bon.sisaBon)}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                onClick = {
                                    selectedBon = bon
                                    bonExpanded = false
                                    errorText = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                selectedBon?.let { bon ->
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Sisa bon: ${formatCurrency(bon.sisaBon)}" +
                                if (bon.keterangan.isNotBlank()) " • ${bon.keterangan}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = nominalText,
                    onValueChange = {
                        nominalText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("Nominal Potongan (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_potongan_nominal")
                )

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bon = selectedBon
                    val amount = nominalText.toDoubleOrNull() ?: 0.0
                    when {
                        bon == null -> errorText = "Pilih bon aktif terlebih dahulu."
                        amount <= 0.0 -> errorText = "Nominal harus lebih dari Rp0."
                        amount > bon.sisaBon + 0.01 -> errorText = "Maksimal potongan ${formatCurrency(bon.sisaBon)}."
                        else -> onSave(bon.bonId, amount)
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dialog_potongan_save_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun RecapBadgePill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

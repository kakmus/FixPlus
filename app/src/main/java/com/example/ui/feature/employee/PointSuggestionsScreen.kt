package com.example.ui.feature.employee

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PointCatalog
import com.example.data.PointSuggestion
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.domain.PointSuggestionCandidate
import com.example.domain.ServiceTypeDetector
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.feature.repair.AddToPointCatalogDialog
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PointSuggestionsScreen(
    viewModel: AppViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUser by viewModel.currentUser.collectAsState()
    val isAdmin = currentUser?.let { it.role.equals("Admin", ignoreCase = true) || it.permissionUsers } == true

    if (!isAdmin) {
        EmptyState(
            icon = Icons.Default.Info,
            message = "Hanya Admin yang dapat mengakses antrean Persetujuan Poin."
        )
        return
    }

    val suggestions by viewModel.pointSuggestions.collectAsState()
    val repairs by viewModel.repairs.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val catalogs by viewModel.pointCatalogs.collectAsState()
    val pointAdjustments by viewModel.pointAdjustments.collectAsState()
    val payrollConfig by viewModel.payrollConfig.collectAsState()

    val repairsById = remember(repairs) { repairs.associateBy { it.id } }
    val activeCatalogs = remember(catalogs) { catalogs.filter { it.aktif } }

    var filterStatus by rememberSaveable { mutableStateOf(ServiceTypeDetector.STATUS_PENDING) }
    var showBulkConfirmDialog by remember { mutableStateOf(false) }
    var isBulkApproving by remember { mutableStateOf(false) }
    var rejectTarget by remember { mutableStateOf<Pair<PointSuggestion, RepairRecord>?>(null) }
    var addCatalogTarget by remember { mutableStateOf<Pair<PointSuggestion, RepairRecord>?>(null) }

    val pendingCount = remember(suggestions) {
        suggestions.count { it.status == ServiceTypeDetector.STATUS_PENDING }
    }
    val highPendingItems = remember(suggestions, repairsById) {
        suggestions.filter {
            it.status == ServiceTypeDetector.STATUS_PENDING &&
                it.kepercayaan == ServiceTypeDetector.CONFIDENCE_HIGH
        }.mapNotNull { sug ->
            val repair = repairsById[sug.repairId] ?: return@mapNotNull null
            val top = ServiceTypeDetector.decodeCandidates(sug.kandidatJson).firstOrNull() ?: return@mapNotNull null
            Triple(sug, repair, top)
        }
    }

    val displayedSuggestions = remember(suggestions, filterStatus) {
        when (filterStatus) {
            "SEMUA" -> suggestions
            else -> suggestions.filter { it.status == filterStatus }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("point_suggestions_list"),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "header_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val filters = listOf(
                        ServiceTypeDetector.STATUS_PENDING to "Menunggu ($pendingCount)",
                        "SEMUA" to "Semua (${suggestions.size})",
                        ServiceTypeDetector.STATUS_APPROVED to "Disetujui",
                        ServiceTypeDetector.STATUS_REJECTED to "Ditolak"
                    )
                    filters.forEach { (key, label) ->
                        FilterChip(
                            selected = filterStatus == key,
                            onClick = { filterStatus = key },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("chip_suggestion_filter_$key")
                        )
                    }
                }

                if (highPendingItems.isNotEmpty() && (filterStatus == ServiceTypeDetector.STATUS_PENDING || filterStatus == "SEMUA")) {
                    Button(
                        onClick = { showBulkConfirmDialog = true },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_approve_all_high_suggestions")
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Setujui semua yang kepercayaan Tinggi (${highPendingItems.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (displayedSuggestions.isEmpty()) {
            item(key = "empty_suggestions") {
                EmptyState(
                    icon = if (filterStatus == ServiceTypeDetector.STATUS_PENDING) {
                        Icons.Default.CheckCircle
                    } else {
                        Icons.Default.PendingActions
                    },
                    message = if (filterStatus == ServiceTypeDetector.STATUS_PENDING) {
                        "Tidak ada saran poin yang menunggu persetujuan."
                    } else {
                        "Belum ada riwayat saran poin untuk filter ini."
                    }
                )
            }
        } else {
            items(displayedSuggestions, key = { it.id }) { suggestion ->
                val repair = repairsById[suggestion.repairId]
                if (repair != null) {
                    PointSuggestionCard(
                        suggestion = suggestion,
                        repair = repair,
                        onApprove = { selectedLabels, finalPoints ->
                            scope.launch {
                                viewModel.approvePointSuggestion(
                                    suggestionId = suggestion.id,
                                    selectedJenisLabels = selectedLabels,
                                    finalPoints = finalPoints
                                ).onSuccess {
                                    Toast.makeText(
                                        context,
                                        "Disetujui: +$finalPoints pt untuk ${repair.serviceId}.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "Gagal menyetujui saran poin",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        onReject = { rejectTarget = suggestion to repair },
                        onAddToCatalog = { addCatalogTarget = suggestion to repair }
                    )
                }
            }
        }
    }

    if (showBulkConfirmDialog) {
        val totalBatchPoints = remember(highPendingItems) {
            highPendingItems.sumOf { it.third.poin }
        }
        val affectedTechs = remember(highPendingItems, technicians) {
            highPendingItems.mapNotNull { (_, repair, _) ->
                repair.technicianId?.takeIf { it > 0 }?.let { tId ->
                    technicians.firstOrNull { it.id == tId }?.name
                } ?: repair.technicianName?.trim()?.takeIf { it.isNotBlank() }
            }.distinct().sorted()
        }

        AlertDialog(
            onDismissRequest = { if (!isBulkApproving) showBulkConfirmDialog = false },
            title = { Text("Setujui Kepercayaan Tinggi", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ringkasan persetujuan massal:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text("Jumlah servis: ${highPendingItems.size} servis", style = MaterialTheme.typography.bodyMedium)
                    Text("Total poin: +$totalBatchPoints pt", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Teknisi terdampak: ${if (affectedTechs.isEmpty()) "—" else affectedTechs.joinToString(", ")}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Saran dengan kepercayaan SEDANG dan TIDAK_ADA tidak ikut disetujui massal.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isBulkApproving = true
                        scope.launch {
                            viewModel.approveAllHighConfidenceSuggestions()
                                .onSuccess { count ->
                                    Toast.makeText(
                                        context,
                                        "$count saran kepercayaan Tinggi disetujui.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    showBulkConfirmDialog = false
                                }
                                .onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "Gagal menyetujui massal",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            isBulkApproving = false
                        }
                    },
                    enabled = !isBulkApproving,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_bulk_approve_high")
                ) {
                    Text(if (isBulkApproving) "Memproses..." else "Setujui Semua")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBulkConfirmDialog = false },
                    enabled = !isBulkApproving,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal")
                }
            }
        )
    }

    rejectTarget?.let { (suggestion, repair) ->
        RejectSuggestionDialog(
            repair = repair,
            activeCatalogs = activeCatalogs,
            onDismiss = { rejectTarget = null },
            onConfirm = { manualPoints, chosenCatalog, extraKeywords ->
                scope.launch {
                    viewModel.rejectPointSuggestion(
                        suggestionId = suggestion.id,
                        manualPoints = manualPoints,
                        chosenCatalog = chosenCatalog,
                        extraKeywordsToSave = extraKeywords
                    ).onSuccess {
                        Toast.makeText(context, "Keputusan disimpan untuk ${repair.serviceId}.", Toast.LENGTH_SHORT).show()
                        rejectTarget = null
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "Gagal menolak saran",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    addCatalogTarget?.let { (suggestion, repair) ->
        AddToPointCatalogDialog(
            repair = repair,
            allRepairs = repairs,
            allAdjustments = pointAdjustments,
            allTechnicians = technicians,
            payrollConfig = payrollConfig,
            existingCatalogs = catalogs,
            onConfirm = { jenis, poin, kataKunci, applyToExisting ->
                viewModel.resolvePointSuggestionWithNewCatalog(
                    suggestionId = suggestion.id,
                    jenisServis = jenis,
                    poin = poin,
                    kataKunci = kataKunci,
                    applyToExisting = applyToExisting
                )
            },
            onDismiss = { addCatalogTarget = null }
        )
    }
}

@Composable
private fun PointSuggestionCard(
    suggestion: PointSuggestion,
    repair: RepairRecord,
    onApprove: (selectedJenisLabels: List<String>, finalPoints: Int) -> Unit,
    onReject: () -> Unit,
    onAddToCatalog: () -> Unit
) {
    val candidates = remember(suggestion.kandidatJson) {
        ServiceTypeDetector.decodeCandidates(suggestion.kandidatJson)
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale("id", "ID")) }
    val partNames = remember(repair.usedPartsJson) {
        ServiceTypeDetector.extractPartNames(repair.usedPartsJson)
    }

    val checkedCatalogKeys = remember(suggestion.id, suggestion.kandidatJson) {
        mutableStateListOf<Int>().apply {
            if (suggestion.kepercayaan == ServiceTypeDetector.CONFIDENCE_HIGH && candidates.isNotEmpty()) {
                add(0)
            }
        }
    }
    var pointsInput by remember(suggestion.id, suggestion.kandidatJson) {
        val initialPts = checkedCatalogKeys.sumOf { candidates.getOrNull(it)?.poin ?: 0 }
        mutableStateOf(if (candidates.isNotEmpty()) initialPts.toString() else "0")
    }

    LaunchedEffect(checkedCatalogKeys.toList()) {
        val sum = checkedCatalogKeys.sumOf { candidates.getOrNull(it)?.poin ?: 0 }
        pointsInput = sum.toString()
    }

    val (confBg, confFg, confLabel) = when (suggestion.kepercayaan) {
        ServiceTypeDetector.CONFIDENCE_HIGH -> Triple(
            MaterialTheme.extendedColors.successContainer,
            MaterialTheme.extendedColors.onSuccessContainer,
            "Tinggi"
        )
        ServiceTypeDetector.CONFIDENCE_MEDIUM -> Triple(
            MaterialTheme.extendedColors.warningContainer,
            MaterialTheme.extendedColors.onWarningContainer,
            "Sedang"
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Tidak ada"
        )
    }

    val isPending = suggestion.status == ServiceTypeDetector.STATUS_PENDING

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("point_suggestion_card_${suggestion.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "${repair.serviceId} • ${repair.technicianName?.takeIf { it.isNotBlank() } ?: "Tanpa teknisi"}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = repair.deviceModel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(shape = RadiusSmall, color = confBg) {
                    Text(
                        text = confLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = confFg,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = repair.damageDescription,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (partNames.isNotEmpty()) {
                Text(
                    text = "Part: ${partNames.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (candidates.isEmpty()) {
                Text(
                    text = "Tidak ada kecocokan kata kunci di Katalog Poin aktif.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Saran & alasan kecocokan:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                candidates.forEachIndexed { idx, candidate ->
                    val isChecked = idx in checkedCatalogKeys
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isPending) {
                                if (isChecked) checkedCatalogKeys.remove(idx) else checkedCatalogKeys.add(idx)
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isPending) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        if (idx !in checkedCatalogKeys) checkedCatalogKeys.add(idx)
                                    } else {
                                        checkedCatalogKeys.remove(idx)
                                    }
                                },
                                modifier = Modifier.testTag("checkbox_suggestion_${suggestion.id}_cand_$idx")
                            )
                        }
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "${candidate.jenis} (${candidate.poin} pt)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Skor ${candidate.skor} • Cocok: ${candidate.alasan}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (isPending) {
                if (candidates.isNotEmpty()) {
                    OutlinedTextField(
                        value = pointsInput,
                        onValueChange = { raw -> pointsInput = raw.filter { it.isDigit() } },
                        label = { Text("Poin yang disetujui") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_suggestion_points_${suggestion.id}")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (suggestion.kepercayaan == ServiceTypeDetector.CONFIDENCE_NONE) {
                        Button(
                            onClick = onAddToCatalog,
                            shape = RadiusSmall,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_suggestion_add_catalog_${suggestion.id}")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tambah ke katalog", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    } else {
                        Button(
                            onClick = {
                                val parsedPts = pointsInput.trim().toIntOrNull() ?: 0
                                val selectedLabels = checkedCatalogKeys.mapNotNull { candidates.getOrNull(it)?.jenis }
                                onApprove(selectedLabels, parsedPts)
                            },
                            shape = RadiusSmall,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_suggestion_approve_${suggestion.id}")
                        ) {
                            Text("Setujui", maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onReject,
                        shape = RadiusSmall,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_suggestion_reject_${suggestion.id}")
                    ) {
                        Text("Tolak", maxLines = 1)
                    }
                }
            } else {
                val statusLabel = if (suggestion.status == ServiceTypeDetector.STATUS_APPROVED) "Disetujui" else "Ditolak"
                val statusBg = if (suggestion.status == ServiceTypeDetector.STATUS_APPROVED) {
                    MaterialTheme.extendedColors.successContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                }
                val statusFg = if (suggestion.status == ServiceTypeDetector.STATUS_APPROVED) {
                    MaterialTheme.extendedColors.onSuccessContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RadiusSmall, color = statusBg) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    val tsStr = suggestion.diputuskanAt?.let { dateFmt.format(Date(it)) }.orEmpty()
                    Text(
                        text = "${suggestion.diputuskanOleh ?: "Admin"}${if (tsStr.isNotEmpty()) " • $tsStr" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RejectSuggestionDialog(
    repair: RepairRecord,
    activeCatalogs: List<PointCatalog>,
    onDismiss: () -> Unit,
    onConfirm: (manualPoints: Int?, chosenCatalog: PointCatalog?, extraKeywords: String?) -> Unit
) {
    var mode by remember { mutableStateOf("CATALOG") } // "ZERO", "MANUAL", "CATALOG"
    var manualPointsStr by remember { mutableStateOf("") }
    var selectedCatalog by remember { mutableStateOf<PointCatalog?>(activeCatalogs.firstOrNull()) }
    var catalogPointsStr by remember { mutableStateOf(activeCatalogs.firstOrNull()?.poin?.toString().orEmpty()) }
    var showCatalogDropdown by remember { mutableStateOf(false) }
    var saveKeywordsChecked by remember { mutableStateOf(true) }
    var keywordsInput by remember(selectedCatalog) {
        mutableStateOf(
            selectedCatalog?.let { ServiceTypeDetector.extractSuggestedKeywords(repair, it.kataKunci) }.orEmpty()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tolak Saran • ${repair.serviceId}", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Pilih tindakan pengganti untuk servis ${repair.deviceModel}:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { mode = "ZERO" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = mode == "ZERO", onClick = { mode = "ZERO" })
                    Text("Tolak tanpa poin (0 pt)", style = MaterialTheme.typography.bodySmall)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { mode = "MANUAL" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = mode == "MANUAL", onClick = { mode = "MANUAL" })
                    Text("Isi poin manual", style = MaterialTheme.typography.bodySmall)
                }

                if (mode == "MANUAL") {
                    OutlinedTextField(
                        value = manualPointsStr,
                        onValueChange = { raw -> manualPointsStr = raw.filter { it.isDigit() } },
                        label = { Text("Poin manual") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_reject_manual_points")
                    )
                }

                if (activeCatalogs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { mode = "CATALOG" },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = mode == "CATALOG", onClick = { mode = "CATALOG" })
                        Text("Pilih entri katalog lain", style = MaterialTheme.typography.bodySmall)
                    }

                    if (mode == "CATALOG") {
                        ExposedDropdownMenuBox(
                            expanded = showCatalogDropdown,
                            onExpandedChange = { showCatalogDropdown = !showCatalogDropdown }
                        ) {
                            OutlinedTextField(
                                value = selectedCatalog?.let { "${it.jenisServis} (${it.poin} pt)" } ?: "Pilih katalog",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Entri Katalog") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showCatalogDropdown) },
                                singleLine = true,
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor()
                                    .testTag("dropdown_reject_catalog")
                            )
                            ExposedDropdownMenu(
                                expanded = showCatalogDropdown,
                                onDismissRequest = { showCatalogDropdown = false }
                            ) {
                                activeCatalogs.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text("${cat.jenisServis} (${cat.poin} pt)") },
                                        onClick = {
                                            selectedCatalog = cat
                                            catalogPointsStr = cat.poin.toString()
                                            showCatalogDropdown = false
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = catalogPointsStr,
                            onValueChange = { raw -> catalogPointsStr = raw.filter { it.isDigit() } },
                            label = { Text("Poin (dapat disesuaikan)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { saveKeywordsChecked = !saveKeywordsChecked },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = saveKeywordsChecked,
                                onCheckedChange = { saveKeywordsChecked = it },
                                modifier = Modifier.testTag("checkbox_save_learned_keywords")
                            )
                            Text(
                                text = "Simpan kata kunci ke entri ini",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (saveKeywordsChecked) {
                            OutlinedTextField(
                                value = keywordsInput,
                                onValueChange = { keywordsInput = it },
                                label = { Text("Kata kunci baru (pisahkan koma)") },
                                minLines = 2,
                                maxLines = 3,
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_learned_keywords")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (mode) {
                        "ZERO" -> onConfirm(0, null, null)
                        "MANUAL" -> onConfirm(manualPointsStr.trim().toIntOrNull() ?: 0, null, null)
                        "CATALOG" -> onConfirm(
                            catalogPointsStr.trim().toIntOrNull() ?: selectedCatalog?.poin ?: 0,
                            selectedCatalog,
                            if (saveKeywordsChecked) keywordsInput.trim().takeIf { it.isNotEmpty() } else null
                        )
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_confirm_reject_suggestion")
            ) {
                Text("Simpan Keputusan")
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

package com.example.ui.feature.report

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableView
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.IjinStatus
import com.example.data.RecapAttendanceItem
import com.example.data.RecapPayrollItem
import com.example.data.RecapPointItem
import com.example.data.RecapSummaryItem
import com.example.data.RecapUiState
import com.example.data.RecapWorkItem
import com.example.data.SnapshotPeriode
import com.example.data.SnapshotPeriodeRevision
import com.example.data.SnapshotStatus
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.model.RepairStatus
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.extendedColors
import com.example.util.AutoAttendancePreferences
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class AttendanceRowStatus(val label: String) {
    HADIR("Hadir"),
    TELAT("Telat"),
    PULANG_AWAL("Pulang awal"),
    PERLU_VERIFIKASI("Perlu verifikasi"),
    TERLAMBAT_BERJALAN("Terlambat (berjalan)"),
    IJIN("Ijin"),
    ALPA("Alpa")
}

private data class AttendanceDisplayRow(
    val id: String,
    val dateKey: String,
    val dateMillis: Long,
    val teknisiName: String,
    val checkInText: String,
    val checkOutText: String,
    val status: AttendanceRowStatus,
    val statusDisplayLabel: String,
    val sourceText: String,
    val attendanceItem: RecapAttendanceItem? = null
)

@Composable
fun RecapContent(
    isAdmin: Boolean = true,
    currentUserName: String = "Admin",
    formatCurrency: (Double) -> String = ::defaultFormatRupiah,
    recapViewModel: RecapViewModel = viewModel(),
    selectedTabIndex: Int = 0,
    onTabSelected: ((Int) -> Unit)? = null,
    onOpenApprovals: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by recapViewModel.recapState.collectAsState()
    val technicians by recapViewModel.technicians.collectAsState()
    val selectedTechId by recapViewModel.selectedTechnicianId.collectAsState()
    val selectedPeriod by recapViewModel.selectedPeriod.collectAsState()
    val fromMillis by recapViewModel.fromMillis.collectAsState()
    val toMillis by recapViewModel.toMillis.collectAsState()
    val isLoading by recapViewModel.isLoading.collectAsState()
    val errorMessage by recapViewModel.errorMessage.collectAsState()
    val actionMessage by recapViewModel.actionMessage.collectAsState()
    val defaultTargetPoints by recapViewModel.defaultTargetPoints.collectAsState()

    val tabs = listOf("Ringkasan", "Kehadiran", "Poin", "Kerjaan", "Gaji", "Ijin", "Bon")
    var internalTabIndex by rememberSaveable { mutableStateOf(selectedTabIndex) }
    val activeTabIndex = if (onTabSelected != null) selectedTabIndex else internalTabIndex
    val selectTab: (Int) -> Unit = { idx ->
        if (onTabSelected != null) onTabSelected(idx) else internalTabIndex = idx
    }
    var exportMenuExpanded by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportNotice by remember { mutableStateOf<String?>(null) }
    var activeRateTarget by remember { mutableStateOf<RecapPayrollItem?>(null) }
    var suggestedSnapshot by remember { mutableStateOf<SnapshotPeriode?>(null) }
    var snapshotRevisions by remember { mutableStateOf<List<SnapshotPeriodeRevision>>(emptyList()) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(activeRateTarget, isAdmin) {
        val target = activeRateTarget
        if (target != null && isAdmin) {
            suggestedSnapshot = if (target.snapshotStatus == SnapshotStatus.KOSONG) {
                recapViewModel.getSuggestedSnapshotForTechnician(target.teknisiId)
            } else {
                null
            }
            snapshotRevisions = recapViewModel.getSnapshotRevisions(target.periode, target.teknisiId)
        } else {
            suggestedSnapshot = null
            snapshotRevisions = emptyList()
        }
    }

    val techFilterLabel = remember(technicians, selectedTechId) {
        if (selectedTechId.isNullOrBlank()) "Semua Teknisi"
        else technicians.firstOrNull { it.id.toString() == selectedTechId }?.name ?: "Semua Teknisi"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 8.dp)
    ) {
        RecapFilterBar(
            technicians = technicians,
            selectedTechnicianId = selectedTechId,
            selectedPeriod = selectedPeriod,
            fromMillis = fromMillis,
            toMillis = toMillis,
            onTechnicianSelected = recapViewModel::selectTechnician,
            onPeriodSelected = recapViewModel::selectPeriodPreset,
            onCustomDateRangeSelected = recapViewModel::setCustomDateRange,
            trailingActions = {
                Box {
                    IconButton(
                        onClick = { exportMenuExpanded = true },
                        enabled = !isExporting && !isLoading,
                        modifier = Modifier.testTag("recap_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Ekspor CSV / PDF",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    DropdownMenu(
                        expanded = exportMenuExpanded,
                        onDismissRequest = { exportMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Ekspor CSV (${tabs[activeTabIndex]})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.TableView,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                exportMenuExpanded = false
                                exportError = null
                                exportNotice = null
                                isExporting = true
                                val snapshotState = uiState
                                val activeTab = activeTabIndex
                                val singleTech = !selectedTechId.isNullOrBlank()
                                coroutineScope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        RecapExporter.exportCsvAndShare(context, snapshotState, activeTab, singleTech)
                                    }
                                    isExporting = false
                                    result.onSuccess { name ->
                                        exportNotice = "Siap dibagikan: $name"
                                    }.onFailure { err ->
                                        exportError = "Gagal ekspor CSV: ${err.localizedMessage ?: "Terjadi kesalahan"}"
                                    }
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("recap_export_csv")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Ekspor PDF (Ringkasan + Gaji)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                exportMenuExpanded = false
                                exportError = null
                                exportNotice = null
                                isExporting = true
                                val snapshotState = uiState
                                val singleTech = !selectedTechId.isNullOrBlank()
                                coroutineScope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        RecapExporter.exportPdfAndShare(
                                            context = context,
                                            state = snapshotState,
                                            technicianFilterLabel = techFilterLabel,
                                            singleTechnicianSelected = singleTech,
                                            formatCurrency = formatCurrency
                                        )
                                    }
                                    isExporting = false
                                    result.onSuccess { name ->
                                        exportNotice = "Siap dibagikan: $name"
                                    }.onFailure { err ->
                                        exportError = "Gagal ekspor PDF: ${err.localizedMessage ?: "Terjadi kesalahan"}"
                                    }
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("recap_export_pdf")
                        )
                    }
                }
                IconButton(
                    onClick = { recapViewModel.refresh() },
                    modifier = Modifier.testTag("recap_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Muat ulang rekap",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        ScrollableTabRow(
            selectedTabIndex = activeTabIndex,
            edgePadding = 0.dp,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = { tabPositions ->
                if (activeTabIndex < tabPositions.size) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[activeTabIndex]),
                        color = MaterialTheme.colorScheme.primary,
                        height = 3.dp
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recap_tab_row")
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = activeTabIndex == index,
                    onClick = { selectTab(index) },
                    text = {
                        Text(
                            text = title,
                            fontWeight = if (activeTabIndex == index) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("recap_tab_$index")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val displayError = exportError ?: errorMessage
        if (displayError != null) {
            Surface(
                shape = RadiusMedium,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(
                    text = displayError,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        val displayNotice = exportNotice ?: actionMessage
        if (displayNotice != null) {
            Surface(
                shape = RadiusMedium,
                color = MaterialTheme.extendedColors.successContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = displayNotice,
                        color = MaterialTheme.extendedColors.onSuccessContainer,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(
                        onClick = {
                            exportNotice = null
                            recapViewModel.clearActionMessage()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("OK")
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                when (activeTabIndex) {
                    0 -> RecapSummaryTab(
                        state = uiState,
                        singleTechnicianSelected = !selectedTechId.isNullOrBlank(),
                        formatCurrency = formatCurrency
                    )
                    1 -> RecapAttendanceTab(
                        state = uiState,
                        singleTechnicianSelected = !selectedTechId.isNullOrBlank(),
                        isAdmin = isAdmin,
                        onVerifyAttendance = { item, newStatus, hour, minute, note ->
                            recapViewModel.verifyAttendance(
                                item = item,
                                newStatus = newStatus,
                                checkOutHour = hour,
                                checkOutMinute = minute,
                                note = note,
                                isAdmin = isAdmin,
                                verifiedBy = currentUserName
                            )
                        }
                    )
                    2 -> RecapPointsTab(
                        state = uiState,
                        defaultTargetPoints = defaultTargetPoints
                    )
                    3 -> RecapWorkTab(state = uiState)
                    4 -> RecapPayrollTab(
                        state = uiState,
                        singleTechnicianSelected = !selectedTechId.isNullOrBlank(),
                        isAdmin = isAdmin,
                        formatCurrency = formatCurrency,
                        onOpenRateDialog = { item ->
                            if (isAdmin) activeRateTarget = item
                        }
                    )
                    5 -> RecapIjinTab(
                        state = uiState,
                        isAdmin = isAdmin,
                        onOpenApprovals = onOpenApprovals
                    )
                    6 -> RecapBonTab(
                        state = uiState,
                        technicians = technicians,
                        selectedTechnicianId = selectedTechId,
                        isAdmin = isAdmin,
                        formatCurrency = formatCurrency,
                        onOpenApprovals = onOpenApprovals
                    )
                }
            }
        }
    }

    val rateTarget = activeRateTarget
    if (rateTarget != null && isAdmin) {
        SnapshotRateDialog(
            target = rateTarget,
            suggestedSnapshot = suggestedSnapshot,
            revisions = snapshotRevisions,
            isPastWeek = recapViewModel.isPastWeek(rateTarget.weekEndMillis),
            formatCurrency = formatCurrency,
            onDismiss = { activeRateTarget = null },
            onSave = { tarifHarian, nilaiPoin, targetPoin, nominalBonus ->
                recapViewModel.saveSnapshotTarif(
                    teknisiId = rateTarget.teknisiId,
                    namaTeknisi = rateTarget.namaTeknisi,
                    periode = rateTarget.periode,
                    tarifHarian = tarifHarian,
                    nilaiPoin = nilaiPoin,
                    targetPoin = targetPoin,
                    nominalBonus = nominalBonus,
                    isAdmin = isAdmin,
                    changedBy = currentUserName
                )
                activeRateTarget = null
            }
        )
    }
}

// =============================================================================
// TAB 1: RINGKASAN
// =============================================================================
@Composable
private fun RecapSummaryTab(
    state: RecapUiState,
    singleTechnicianSelected: Boolean,
    formatCurrency: (Double) -> String
) {
    val rows = state.ringkasan
    val validRows = remember(rows) { rows.filter { !it.isCompletelyEmpty } }
    val hasAnyIncomplete = remember(rows) { rows.any { !it.allWeeksHaveSnapshot } }
    val totalHadir = remember(rows) { rows.sumOf { it.totalHariHadir } }
    val totalTelat = remember(rows) { rows.sumOf { it.totalHariTerlambat } }
    val totalPerluVerif = remember(rows) { rows.sumOf { it.totalHariPerluVerifikasi } }
    val totalPoin = remember(rows) { rows.sumOf { it.totalPoin } }
    val totalSelesai = remember(rows) { rows.sumOf { it.totalKerjaanSelesai } }
    val totalGajiBersih = remember(validRows) {
        if (validRows.isEmpty()) null else validRows.sumOf { it.totalGajiBersih ?: 0.0 }
    }
    val totalSisaBon = remember(rows) { rows.sumOf { it.sisaBonAktif } }

    val columns = remember(
        totalHadir,
        totalTelat,
        totalPerluVerif,
        totalPoin,
        totalSelesai,
        totalGajiBersih,
        totalSisaBon,
        singleTechnicianSelected,
        formatCurrency
    ) {
        buildList<RecapColumn<RecapSummaryItem>> {
            add(
                RecapColumn(
                    id = "teknisi",
                    title = "Teknisi",
                    widthPercent = if (singleTechnicianSelected) 24f else 20f,
                    minWidth = 116.dp,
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
                    id = "hadir",
                    title = "Hadir",
                    widthPercent = if (singleTechnicianSelected) 12f else 9f,
                    minWidth = 64.dp,
                    textAlign = TextAlign.Center,
                    sortSelector = { it.totalHariHadir },
                    totalText = "${totalHadir}h"
                ) { item ->
                    Text(
                        text = "${item.totalHariHadir}h",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            )
            if (!singleTechnicianSelected) {
                add(
                    RecapColumn(
                        id = "telat",
                        title = "Telat",
                        widthPercent = 9f,
                        minWidth = 64.dp,
                        textAlign = TextAlign.Center,
                        sortSelector = { it.totalHariTerlambat },
                        totalText = "${totalTelat}h"
                    ) { item ->
                        Text(
                            text = "${item.totalHariTerlambat}h",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (item.totalHariTerlambat > 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (item.totalHariTerlambat > 0) MaterialTheme.extendedColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                )
                add(
                    RecapColumn(
                        id = "perlu_verif",
                        title = "Perlu verif",
                        widthPercent = 10f,
                        minWidth = 78.dp,
                        textAlign = TextAlign.Center,
                        sortSelector = { it.totalHariPerluVerifikasi },
                        totalText = "${totalPerluVerif}h"
                    ) { item ->
                        Text(
                            text = "${item.totalHariPerluVerifikasi}h",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (item.totalHariPerluVerifikasi > 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (item.totalHariPerluVerifikasi > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                )
            }
            add(
                RecapColumn(
                    id = "poin",
                    title = "Poin",
                    widthPercent = if (singleTechnicianSelected) 12f else 9f,
                    minWidth = 64.dp,
                    textAlign = TextAlign.Center,
                    sortSelector = { it.totalPoin },
                    totalText = "$totalPoin"
                ) { item ->
                    Text(
                        text = "${item.totalPoin}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            )
            add(
                RecapColumn(
                    id = "selesai",
                    title = "Selesai",
                    widthPercent = if (singleTechnicianSelected) 12f else 9f,
                    minWidth = 70.dp,
                    textAlign = TextAlign.Center,
                    sortSelector = { it.totalKerjaanSelesai },
                    totalText = "$totalSelesai"
                ) { item ->
                    Text(
                        text = "${item.totalKerjaanSelesai}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            )
            add(
                RecapColumn(
                    id = "gaji",
                    title = "Gaji bersih",
                    widthPercent = if (singleTechnicianSelected) 22f else 18f,
                    minWidth = 114.dp,
                    textAlign = TextAlign.End,
                    sortSelector = { it.totalGajiBersih ?: Double.NEGATIVE_INFINITY },
                    totalText = totalGajiBersih?.let { formatCurrency(it) } ?: "—"
                ) { item ->
                    val v = item.totalGajiBersih
                    Text(
                        text = v?.let { formatCurrency(it) } ?: "—",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (v == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
            add(
                RecapColumn(
                    id = "bon",
                    title = "Sisa bon",
                    widthPercent = if (singleTechnicianSelected) 18f else 16f,
                    minWidth = 104.dp,
                    textAlign = TextAlign.End,
                    sortSelector = { it.sisaBonAktif },
                    totalText = formatCurrency(totalSisaBon)
                ) { item ->
                    Text(
                        text = formatCurrency(item.sisaBonAktif),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.sisaBonAktif > 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }

    RecapTable(
        columns = columns,
        rows = rows,
        rowKey = { _, item -> item.teknisiId },
        totalBadgeText = if (hasAnyIncomplete) "Belum lengkap" else null,
        initialSortColumnId = "poin",
        initialSortAscending = false,
        emptyTitle = "Belum ada data teknisi",
        emptySubtitle = "Pastikan data teknisi tersedia pada periode yang dipilih.",
        tableTestTag = "recap_table_ringkasan",
        bottomContent = if (rows.isNotEmpty()) {
            { PointsRankingCard(rows = rows) }
        } else null
    )
}

@Composable
private fun PointsRankingCard(rows: List<RecapSummaryItem>) {
    val ranked = remember(rows) { rows.sortedByDescending { it.totalPoin } }
    val maxPoints = remember(ranked) { (ranked.maxOfOrNull { it.totalPoin } ?: 0).coerceAtLeast(1) }

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recap_points_ranking_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Peringkat Poin",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            ranked.forEachIndexed { index, item ->
                val progress = (item.totalPoin.toFloat() / maxPoints.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (index == 0 && item.totalPoin > 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (index == 0 && item.totalPoin > 0) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = item.namaTeknisi,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${item.totalPoin} poin",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (index == 0 && item.totalPoin > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }
        }
    }
}

// =============================================================================
// TAB 2: KEHADIRAN
// =============================================================================
@Composable
private fun RecapAttendanceTab(
    state: RecapUiState,
    singleTechnicianSelected: Boolean,
    isAdmin: Boolean,
    onVerifyAttendance: (
        item: RecapAttendanceItem,
        newStatus: String,
        checkOutHour: Int?,
        checkOutMinute: Int?,
        note: String
    ) -> Unit
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale("id", "ID")) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }
    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }
    var selectedDetailRow by remember { mutableStateOf<AttendanceDisplayRow?>(null) }

    val totalHadir = remember(state.ringkasan) { state.ringkasan.sumOf { it.totalHariHadir } }
    val totalTelat = remember(state.ringkasan) { state.ringkasan.sumOf { it.totalHariTerlambat } }
    val totalPulangAwal = remember(state.ringkasan) { state.ringkasan.sumOf { it.totalHariPulangAwal } }
    val totalPerluVerifikasi = remember(state.ringkasan) { state.ringkasan.sumOf { it.totalHariPerluVerifikasi } }

    val rows = remember(state, singleTechnicianSelected, todayKey) {
        val list = mutableListOf<AttendanceDisplayRow>()
        val seenKeys = mutableSetOf<Pair<Int, String>>()

        state.kehadiran.forEach { att ->
            seenKeys.add(att.teknisiId to att.dateKey)
            val (rowStatus, label) = when {
                att.status.equals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) ->
                    AttendanceRowStatus.PERLU_VERIFIKASI to "Perlu verifikasi"
                att.status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true) ->
                    AttendanceRowStatus.PULANG_AWAL to "Pulang awal"
                att.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA, ignoreCase = true) ->
                    AttendanceRowStatus.ALPA to "Alpa"
                att.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_IZIN, ignoreCase = true) ->
                    AttendanceRowStatus.IJIN to "Ijin"
                att.isLate || att.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true) -> {
                    val m = att.lateMinutes.coerceAtLeast(0)
                    AttendanceRowStatus.TELAT to if (m > 0) "Telat ($m mnt)" else "Telat"
                }
                else -> AttendanceRowStatus.HADIR to "Hadir"
            }
            list.add(
                AttendanceDisplayRow(
                    id = "att_${att.attendanceId}_${att.dateKey}",
                    dateKey = att.dateKey,
                    dateMillis = att.checkInAt,
                    teknisiName = att.namaTeknisi,
                    checkInText = timeFmt.format(Date(att.checkInAt)),
                    checkOutText = att.checkOutAt?.let { timeFmt.format(Date(it)) } ?: "—",
                    status = rowStatus,
                    statusDisplayLabel = label,
                    sourceText = formatAttendanceSourceLabel(att.sumber, att.checkOutSource),
                    attendanceItem = att
                )
            )
        }

        // Tambah status sementara "Terlambat (berjalan)" hari ini bila belum ada record masuk
        val startDateKey = if (state.fromMillis > 0L) EmployeePayrollCalculator.dateKeyForMillis(state.fromMillis) else ""
        val endDateKey = if (state.toMillis > 0L) EmployeePayrollCalculator.dateKeyForMillis(state.toMillis) else ""
        if (todayKey in startDateKey..endDateKey) {
            state.ringkasan.forEach { tech ->
                if ((tech.teknisiId to todayKey) !in seenKeys &&
                    AutoAttendancePreferences.isLateRunningToday(context, tech.teknisiId, todayKey)
                ) {
                    seenKeys.add(tech.teknisiId to todayKey)
                    list.add(
                        AttendanceDisplayRow(
                            id = "late_running_${tech.teknisiId}_$todayKey",
                            dateKey = todayKey,
                            dateMillis = parseDateKeyMillis(todayKey),
                            teknisiName = tech.namaTeknisi,
                            checkInText = "—",
                            checkOutText = "—",
                            status = AttendanceRowStatus.TERLAMBAT_BERJALAN,
                            statusDisplayLabel = AutoAttendanceRules.STATUS_LATE_RUNNING,
                            sourceText = "Auto",
                            attendanceItem = null
                        )
                    )
                }
            }
        }

        state.ijin.filter { it.status == IjinStatus.DISETUJUI }.forEach { ij ->
            if (seenKeys.add(ij.teknisiId to ij.dateKey)) {
                list.add(
                    AttendanceDisplayRow(
                        id = "ijin_${ij.source}_${ij.id}_${ij.dateKey}",
                        dateKey = ij.dateKey,
                        dateMillis = ij.tanggal,
                        teknisiName = ij.namaTeknisi,
                        checkInText = "—",
                        checkOutText = "—",
                        status = AttendanceRowStatus.IJIN,
                        statusDisplayLabel = "Ijin",
                        sourceText = "Manual",
                        attendanceItem = null
                    )
                )
            }
        }

        if (singleTechnicianSelected && state.ringkasan.size == 1 && state.fromMillis > 0L && state.toMillis > 0L) {
            val tech = state.ringkasan.first()
            val workDateKeys = collectWorkDateKeys(state.fromMillis, state.toMillis)
            workDateKeys.forEach { dk ->
                if (seenKeys.add(tech.teknisiId to dk)) {
                    val ms = parseDateKeyMillis(dk)
                    list.add(
                        AttendanceDisplayRow(
                            id = "alpa_${tech.teknisiId}_$dk",
                            dateKey = dk,
                            dateMillis = ms,
                            teknisiName = tech.namaTeknisi,
                            checkInText = "—",
                            checkOutText = "—",
                            status = AttendanceRowStatus.ALPA,
                            statusDisplayLabel = "Alpa",
                            sourceText = "—",
                            attendanceItem = null
                        )
                    )
                }
            }
        }

        list.sortedWith(compareByDescending<AttendanceDisplayRow> { it.dateKey }.thenBy { it.teknisiName })
    }

    val columns = remember(totalHadir, totalTelat, totalPulangAwal, totalPerluVerifikasi, singleTechnicianSelected) {
        listOf<RecapColumn<AttendanceDisplayRow>>(
            RecapColumn(
                id = "tanggal",
                title = "Tanggal",
                widthPercent = 24f,
                minWidth = 116.dp,
                sortSelector = { it.dateKey },
                totalText = "Ringkas"
            ) { row ->
                Column {
                    Text(
                        text = if (row.dateMillis > 0L) dateFmt.format(Date(row.dateMillis)) else row.dateKey,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!singleTechnicianSelected) {
                        Text(
                            text = row.teknisiName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            RecapColumn(
                id = "masuk",
                title = "Masuk",
                widthPercent = 14f,
                minWidth = 68.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.checkInText },
                totalText = "${totalHadir}h"
            ) { row ->
                Text(
                    text = row.checkInText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            },
            RecapColumn(
                id = "pulang",
                title = "Pulang",
                widthPercent = 14f,
                minWidth = 68.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.checkOutText },
                totalText = "${totalTelat}t"
            ) { row ->
                Text(
                    text = row.checkOutText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            },
            RecapColumn(
                id = "status",
                title = "Status",
                widthPercent = 30f,
                minWidth = 132.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.status.ordinal },
                totalText = if (totalPerluVerifikasi > 0) "${totalPerluVerifikasi} verif" else "${totalPulangAwal} p.awal"
            ) { row ->
                AttendanceStatusChip(status = row.status, label = row.statusDisplayLabel)
            },
            RecapColumn(
                id = "sumber",
                title = "Sumber",
                widthPercent = 18f,
                minWidth = 82.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.sourceText },
                totalText = ""
            ) { row ->
                val isAuto = row.sourceText.startsWith("Auto")
                Text(
                    text = row.sourceText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
    }

    RecapTable(
        columns = columns,
        rows = rows,
        rowKey = { _, item -> item.id },
        initialSortColumnId = "tanggal",
        initialSortAscending = false,
        emptyTitle = "Belum ada catatan kehadiran",
        emptySubtitle = "Data absensi dan ijin disetujui akan muncul di sini.",
        onRowClick = { row -> selectedDetailRow = row },
        tableTestTag = "recap_table_kehadiran",
        topContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricMiniCard(
                    label = "Hadir",
                    value = "$totalHadir",
                    containerColor = MaterialTheme.extendedColors.successContainer,
                    contentColor = MaterialTheme.extendedColors.onSuccessContainer,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = "Telat",
                    value = "$totalTelat",
                    containerColor = MaterialTheme.extendedColors.warningContainer,
                    contentColor = MaterialTheme.extendedColors.onWarningContainer,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = "Pulang awal",
                    value = "$totalPulangAwal",
                    containerColor = MaterialTheme.extendedColors.infoContainer,
                    contentColor = MaterialTheme.extendedColors.onInfoContainer,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = "Perlu verif",
                    value = "$totalPerluVerifikasi",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    )

    val detail = selectedDetailRow
    if (detail != null) {
        AttendanceDetailDialog(
            teknisiName = detail.teknisiName,
            dateKey = detail.dateKey,
            dateMillis = detail.dateMillis,
            checkInText = detail.checkInText,
            checkOutText = detail.checkOutText,
            statusLabel = detail.statusDisplayLabel,
            sourceText = detail.sourceText,
            attendanceItem = detail.attendanceItem,
            isAdmin = isAdmin,
            onDismiss = { selectedDetailRow = null },
            onVerify = { item, newStatus, hour, minute, note ->
                onVerifyAttendance(item, newStatus, hour, minute, note)
                selectedDetailRow = null
            }
        )
    }
}

@Composable
private fun AttendanceStatusChip(status: AttendanceRowStatus, label: String) {
    val (bg, fg) = when (status) {
        AttendanceRowStatus.HADIR -> MaterialTheme.extendedColors.successContainer to MaterialTheme.extendedColors.onSuccessContainer
        AttendanceRowStatus.TELAT -> MaterialTheme.extendedColors.warningContainer to MaterialTheme.extendedColors.onWarningContainer
        AttendanceRowStatus.PULANG_AWAL -> MaterialTheme.extendedColors.infoContainer to MaterialTheme.extendedColors.onInfoContainer
        AttendanceRowStatus.PERLU_VERIFIKASI -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        AttendanceRowStatus.TERLAMBAT_BERJALAN -> MaterialTheme.extendedColors.warningContainer to MaterialTheme.extendedColors.onWarningContainer
        AttendanceRowStatus.IJIN -> MaterialTheme.extendedColors.infoContainer to MaterialTheme.extendedColors.onInfoContainer
        AttendanceRowStatus.ALPA -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    StatusPill(text = label, containerColor = bg, contentColor = fg)
}

// =============================================================================
// TAB 3: POIN
// =============================================================================
@Composable
private fun RecapPointsTab(
    state: RecapUiState,
    defaultTargetPoints: Int
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale("id", "ID")) }
    val rows = state.poin
    val totalPoints = remember(rows) { rows.sumOf { it.points }.coerceAtLeast(0) }
    val unassignedServicesCount = remember(state.kerjaan) {
        state.kerjaan.count {
            EmployeePayrollCalculator.isCompletedStatus(it.status) &&
                !it.isWarrantyClaim &&
                it.effectivePoints <= 0
        }
    }
    val targetPoints = remember(state.gaji, defaultTargetPoints) {
        val snapTarget = state.gaji.mapNotNull { it.targetPoin }.filter { it > 0 }.sum()
        if (snapTarget > 0) snapTarget else defaultTargetPoints
    }
    val hasSnapshotTarget = remember(state.gaji) { state.gaji.any { it.hasSnapshot && (it.targetPoin ?: 0) > 0 } }
    val targetReached = targetPoints > 0 && totalPoints >= targetPoints

    val columns = remember(totalPoints, dateFmt) {
        listOf<RecapColumn<RecapPointItem>>(
            RecapColumn(
                id = "servis",
                title = "Servis",
                widthPercent = 32f,
                minWidth = 118.dp,
                sortSelector = { it.serviceId },
                totalText = "Total"
            ) { item ->
                Column {
                    Text(
                        text = item.serviceId,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.deviceModel.isNotBlank()) {
                        Text(
                            text = item.deviceModel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            RecapColumn(
                id = "jenis",
                title = "Jenis",
                widthPercent = 28f,
                minWidth = 104.dp,
                sortSelector = { it.sourceType },
                totalText = "${rows.size} item"
            ) { item ->
                val label = when {
                    item.sourceType == "PENYESUAIAN" -> "Penyesuaian"
                    item.isWarrantyClaim -> "Garansi"
                    !item.jenisServis.isNullOrBlank() -> item.jenisServis
                    else -> item.reason.ifBlank { "Reguler" }
                }
                val (bg, fg) = when {
                    item.sourceType == "PENYESUAIAN" -> MaterialTheme.extendedColors.infoContainer to MaterialTheme.extendedColors.onInfoContainer
                    item.isWarrantyClaim -> MaterialTheme.extendedColors.warningContainer to MaterialTheme.extendedColors.onWarningContainer
                    else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                }
                StatusPill(text = label, containerColor = bg, contentColor = fg)
            },
            RecapColumn(
                id = "poin",
                title = "Poin",
                widthPercent = 18f,
                minWidth = 72.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.points },
                totalText = "$totalPoints"
            ) { item ->
                val text = if (item.points > 0 && item.sourceType == "PENYESUAIAN") "+${item.points}" else "${item.points}"
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        item.points < 0 -> MaterialTheme.colorScheme.error
                        item.points == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.primary
                    },
                    maxLines = 1
                )
            },
            RecapColumn(
                id = "tanggal",
                title = "Tanggal",
                widthPercent = 22f,
                minWidth = 86.dp,
                textAlign = TextAlign.End,
                sortSelector = { it.timestamp },
                totalText = ""
            ) { item ->
                Text(
                    text = dateFmt.format(Date(item.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        )
    }

    RecapTable(
        columns = columns,
        rows = rows,
        rowKey = { _, item -> "${item.sourceType}_${item.sourceId}_${item.timestamp}" },
        initialSortColumnId = "tanggal",
        initialSortAscending = false,
        emptyTitle = "Belum ada poin pada periode ini",
        emptySubtitle = "Poin dari servis selesai dan penyesuaian akan muncul di sini.",
        tableTestTag = "recap_table_poin",
        topContent = {
            val progress = if (targetPoints > 0) (totalPoints.toFloat() / targetPoints.toFloat()).coerceIn(0f, 1f) else 0f
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(
                    containerColor = if (targetReached) MaterialTheme.extendedColors.successContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow
                ),
                border = BorderStroke(
                    1.dp,
                    if (targetReached) MaterialTheme.extendedColors.success.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recap_weekly_target_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TrackChanges,
                                contentDescription = null,
                                tint = if (targetReached) MaterialTheme.extendedColors.onSuccessContainer
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (hasSnapshotTarget) "Target Mingguan (Snapshot)" else "Status Target Mingguan",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (targetReached) MaterialTheme.extendedColors.onSuccessContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill(
                            text = if (targetReached) "Tercapai" else "Belum Tercapai",
                            containerColor = if (targetReached) MaterialTheme.extendedColors.success
                            else MaterialTheme.extendedColors.warningContainer,
                            contentColor = if (targetReached) MaterialTheme.extendedColors.onSuccess
                            else MaterialTheme.extendedColors.onWarningContainer
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$totalPoints / $targetPoints poin",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (targetReached) MaterialTheme.extendedColors.onSuccessContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (targetPoints > 0) "${(progress * 100).toInt()}%" else "-",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (targetReached) MaterialTheme.extendedColors.onSuccessContainer
                            else MaterialTheme.colorScheme.primary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (targetReached) MaterialTheme.extendedColors.success
                        else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Belum ditetapkan: $unassignedServicesCount servis",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (unassignedServicesCount > 0) FontWeight.Bold else FontWeight.Medium,
                            color = if (unassignedServicesCount > 0) {
                                MaterialTheme.extendedColors.onWarningContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("recap_unassigned_points_count")
                        )
                    }
                }
            }
        }
    )
}

// =============================================================================
// TAB 4: KERJAAN
// =============================================================================
@Composable
private fun RecapWorkTab(state: RecapUiState) {
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale("id", "ID")) }
    val rows = state.kerjaan

    val countSelesai = remember(rows) { rows.count { EmployeePayrollCalculator.isCompletedStatus(it.status) } }
    val countBatal = remember(rows) {
        rows.count { it.status == RepairStatus.DIBATALKAN || it.status == RepairStatus.TIDAK_BISA }
    }
    val countProses = remember(rows, countSelesai, countBatal) {
        (rows.size - countSelesai - countBatal).coerceAtLeast(0)
    }
    val totalEffectivePoints = remember(rows) { rows.sumOf { it.effectivePoints } }

    val columns = remember(totalEffectivePoints, rows.size, dateFmt) {
        listOf<RecapColumn<RecapWorkItem>>(
            RecapColumn(
                id = "no_servis",
                title = "No servis",
                widthPercent = 24f,
                minWidth = 112.dp,
                sortSelector = { it.serviceId },
                totalText = "Total"
            ) { item ->
                Column {
                    Text(
                        text = item.serviceId,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.deviceModel.ifBlank { item.customerName },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            RecapColumn(
                id = "jenis",
                title = "Jenis",
                widthPercent = 18f,
                minWidth = 84.dp,
                textAlign = TextAlign.Center,
                sortSelector = { if (it.isWarrantyClaim) "Garansi" else "Reguler" },
                totalText = "${rows.size} unit"
            ) { item ->
                if (item.isWarrantyClaim) {
                    StatusPill(
                        text = "Garansi",
                        containerColor = MaterialTheme.extendedColors.warningContainer,
                        contentColor = MaterialTheme.extendedColors.onWarningContainer
                    )
                } else {
                    Text(
                        text = "Reguler",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            },
            RecapColumn(
                id = "status",
                title = "Status",
                widthPercent = 24f,
                minWidth = 104.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.status.ordinal },
                totalText = "$countSelesai selesai"
            ) { item ->
                val (bg, fg) = when (item.status) {
                    RepairStatus.SELESAI, RepairStatus.DIAMBIL ->
                        MaterialTheme.extendedColors.successContainer to MaterialTheme.extendedColors.onSuccessContainer
                    RepairStatus.DIBATALKAN, RepairStatus.TIDAK_BISA ->
                        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                    else ->
                        MaterialTheme.extendedColors.infoContainer to MaterialTheme.extendedColors.onInfoContainer
                }
                StatusPill(
                    text = repairStatusLabel(item.status),
                    containerColor = bg,
                    contentColor = fg
                )
            },
            RecapColumn(
                id = "selesai",
                title = "Selesai",
                widthPercent = 18f,
                minWidth = 84.dp,
                textAlign = TextAlign.Center,
                sortSelector = { it.completedAt ?: 0L },
                totalText = ""
            ) { item ->
                Text(
                    text = item.completedAt?.let { dateFmt.format(Date(it)) } ?: "-",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            },
            RecapColumn(
                id = "poin",
                title = "Poin",
                widthPercent = 16f,
                minWidth = 68.dp,
                textAlign = TextAlign.End,
                sortSelector = { it.effectivePoints },
                totalText = "$totalEffectivePoints"
            ) { item ->
                Text(
                    text = "${item.effectivePoints}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = if (item.effectivePoints > 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        )
    }

    RecapTable(
        columns = columns,
        rows = rows,
        rowKey = { _, item -> item.repairId },
        initialSortColumnId = "selesai",
        initialSortAscending = false,
        emptyTitle = "Belum ada pekerjaan pada periode ini",
        emptySubtitle = "Daftar servis yang ditugaskan akan muncul di sini.",
        tableTestTag = "recap_table_kerjaan",
        topContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricMiniCard(
                    label = "Selesai",
                    value = "$countSelesai",
                    containerColor = MaterialTheme.extendedColors.successContainer,
                    contentColor = MaterialTheme.extendedColors.onSuccessContainer,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = "Proses",
                    value = "$countProses",
                    containerColor = MaterialTheme.extendedColors.infoContainer,
                    contentColor = MaterialTheme.extendedColors.onInfoContainer,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniCard(
                    label = "Batal",
                    value = "$countBatal",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    )
}

// =============================================================================
// SHARED UI HELPERS
// =============================================================================
@Composable
private fun MetricMiniCard(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RadiusMedium,
        color = containerColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = contentColor,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatusPill(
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

private fun repairStatusLabel(status: RepairStatus): String = when (status) {
    RepairStatus.ANTRI -> "Antri"
    RepairStatus.DIAGNOSA -> "Diagnosa"
    RepairStatus.KONFIRMASI -> "Konfirmasi"
    RepairStatus.DISETUJUI -> "Disetujui"
    RepairStatus.DIKERJAKAN -> "Dikerjakan"
    RepairStatus.MENUNGGU_SPAREPART -> "Tunggu Part"
    RepairStatus.SELESAI -> "Selesai"
    RepairStatus.DIAMBIL -> "Diambil"
    RepairStatus.DIBATALKAN -> "Batal"
    RepairStatus.TIDAK_BISA -> "Tidak Bisa"
}

private fun defaultFormatRupiah(amount: Double): String {
    val formatter = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
    formatter.maximumFractionDigits = 0
    return formatter.format(amount)
}

private fun collectWorkDateKeys(fromMillis: Long, toMillis: Long): List<String> {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val startCal = Calendar.getInstance().apply {
        timeInMillis = minOf(fromMillis, toMillis)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val endMillis = maxOf(fromMillis, toMillis)
    val nowCap = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis
    val effectiveEnd = minOf(endMillis, nowCap)

    val result = mutableListOf<String>()
    var guard = 0
    while (startCal.timeInMillis <= effectiveEnd && guard++ < 366) {
        if (startCal.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) {
            result.add(sdf.format(Date(startCal.timeInMillis)))
        }
        startCal.add(Calendar.DAY_OF_MONTH, 1)
    }
    return result
}

private fun parseDateKeyMillis(dateKey: String): Long {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return runCatching { sdf.parse(dateKey)?.time ?: 0L }.getOrDefault(0L)
}

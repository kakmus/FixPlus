package com.example.ui.feature.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Technician
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class RecapPeriodPreset(val label: String) {
    THIS_WEEK("Minggu Ini"),
    LAST_WEEK("Minggu Lalu"),
    THIS_MONTH("Bulan Ini"),
    CUSTOM("Custom")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecapFilterBar(
    technicians: List<Technician>,
    selectedTechnicianId: String?,
    selectedPeriod: RecapPeriodPreset,
    fromMillis: Long,
    toMillis: Long,
    onTechnicianSelected: (String?) -> Unit,
    onPeriodSelected: (RecapPeriodPreset) -> Unit,
    onCustomDateRangeSelected: (Long, Long) -> Unit,
    modifier: Modifier = Modifier,
    trailingActions: (@Composable () -> Unit)? = null
) {
    var techMenuExpanded by remember { mutableStateOf(false) }
    var periodMenuExpanded by remember { mutableStateOf(false) }
    var showDateRangeDialog by remember { mutableStateOf(false) }

    val selectedTechLabel = remember(technicians, selectedTechnicianId) {
        if (selectedTechnicianId.isNullOrBlank()) {
            "Semua Teknisi"
        } else {
            technicians.firstOrNull { it.id.toString() == selectedTechnicianId }?.name ?: "Semua Teknisi"
        }
    }

    val rangeText = remember(fromMillis, toMillis) {
        val sdf = SimpleDateFormat("dd MMM", Locale("id", "ID"))
        val sdfFull = SimpleDateFormat("dd MMM yyyy", Locale("id", "ID"))
        if (fromMillis <= 0L || toMillis <= 0L) ""
        else "${sdf.format(Date(fromMillis))} – ${sdfFull.format(Date(toMillis))}"
    }

    Surface(
        shape = RadiusLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Dropdown Teknisi
                ExposedDropdownMenuBox(
                    expanded = techMenuExpanded,
                    onExpandedChange = { techMenuExpanded = it },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedButton(
                        onClick = { techMenuExpanded = true },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("recap_filter_technician")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = selectedTechLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Pilih teknisi",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    ExposedDropdownMenu(
                        expanded = techMenuExpanded,
                        onDismissRequest = { techMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Semua Teknisi",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (selectedTechnicianId.isNullOrBlank()) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onTechnicianSelected(null)
                                techMenuExpanded = false
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        technicians.forEach { tech ->
                            val idStr = tech.id.toString()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = tech.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selectedTechnicianId == idStr) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    onTechnicianSelected(idStr)
                                    techMenuExpanded = false
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                // Dropdown Periode
                ExposedDropdownMenuBox(
                    expanded = periodMenuExpanded,
                    onExpandedChange = { periodMenuExpanded = it },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedButton(
                        onClick = { periodMenuExpanded = true },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("recap_filter_period")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = selectedPeriod.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Pilih periode",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    ExposedDropdownMenu(
                        expanded = periodMenuExpanded,
                        onDismissRequest = { periodMenuExpanded = false }
                    ) {
                        RecapPeriodPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = preset.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selectedPeriod == preset) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    periodMenuExpanded = false
                                    if (preset == RecapPeriodPreset.CUSTOM) {
                                        showDateRangeDialog = true
                                    } else {
                                        onPeriodSelected(preset)
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            if (rangeText.isNotBlank() || trailingActions != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (rangeText.isNotBlank()) "Rentang: $rangeText" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    )
                    if (trailingActions != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            trailingActions()
                        }
                    }
                }
            }
        }
    }

    if (showDateRangeDialog) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = fromMillis.takeIf { it > 0L },
            initialSelectedEndDateMillis = toMillis.takeIf { it > 0L }
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val rawStart = state.selectedStartDateMillis
                        val rawEnd = state.selectedEndDateMillis ?: rawStart
                        if (rawStart != null && rawEnd != null) {
                            val (localStart, localEnd) = normalizeUtcPickerRangeToLocal(rawStart, rawEnd)
                            onCustomDateRangeSelected(localStart, localEnd)
                        }
                        showDateRangeDialog = false
                    },
                    enabled = state.selectedStartDateMillis != null,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Terapkan")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDateRangeDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal")
                }
            }
        ) {
            DateRangePicker(
                state = state,
                title = {
                    Text(
                        text = "Pilih Rentang Tanggal",
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                showModeToggle = false,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun normalizeUtcPickerRangeToLocal(utcStart: Long, utcEnd: Long): Pair<Long, Long> {
    val utc = TimeZone.getTimeZone("UTC")
    val local = TimeZone.getDefault()

    val startUtc = Calendar.getInstance(utc).apply { timeInMillis = utcStart }
    val endUtc = Calendar.getInstance(utc).apply { timeInMillis = utcEnd }

    val startLocal = Calendar.getInstance(local).apply {
        set(
            startUtc.get(Calendar.YEAR),
            startUtc.get(Calendar.MONTH),
            startUtc.get(Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val endLocal = Calendar.getInstance(local).apply {
        set(
            endUtc.get(Calendar.YEAR),
            endUtc.get(Calendar.MONTH),
            endUtc.get(Calendar.DAY_OF_MONTH),
            23, 59, 59
        )
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis

    return minOf(startLocal, endLocal) to maxOf(startLocal, endLocal)
}

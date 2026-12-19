package com.example.ui.feature.report

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.RecapPayrollItem
import com.example.data.SnapshotPeriode
import com.example.data.SnapshotPeriodeRevision
import com.example.data.SnapshotStatus
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SnapshotRateDialog(
    target: RecapPayrollItem,
    suggestedSnapshot: SnapshotPeriode?,
    revisions: List<SnapshotPeriodeRevision>,
    isPastWeek: Boolean,
    formatCurrency: (Double) -> String,
    onDismiss: () -> Unit,
    onSave: (tarifHarian: Double, nilaiPoin: Double, targetPoin: Int, nominalBonus: Double) -> Unit
) {
    val isRevision = target.snapshotStatus == SnapshotStatus.ADA
    val dateRangeFmt = remember { SimpleDateFormat("dd MMM", Locale("id", "ID")) }
    val yearFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")) }
    val periodDateLabel = remember(target.weekStartMillis, target.weekEndMillis) {
        if (target.weekStartMillis > 0L && target.weekEndMillis > 0L) {
            "${dateRangeFmt.format(Date(target.weekStartMillis))} – ${yearFmt.format(Date(target.weekEndMillis))}"
        } else {
            target.periode
        }
    }

    var tarifHarianText by remember(target.teknisiId, target.periode) {
        mutableStateOf(
            when {
                isRevision && target.tarifHarian != null -> formatWholeNumber(target.tarifHarian)
                else -> ""
            }
        )
    }
    var nilaiPoinText by remember(target.teknisiId, target.periode) {
        mutableStateOf(
            when {
                isRevision && target.nilaiPoin != null -> formatWholeNumber(target.nilaiPoin)
                else -> ""
            }
        )
    }
    var targetPoinText by remember(target.teknisiId, target.periode) {
        mutableStateOf(
            when {
                isRevision && target.targetPoin != null -> target.targetPoin.toString()
                else -> ""
            }
        )
    }
    var nominalBonusText by remember(target.teknisiId, target.periode) {
        mutableStateOf(
            when {
                isRevision && target.nominalBonus != null -> formatWholeNumber(target.nominalBonus)
                else -> ""
            }
        )
    }
    var prefillApplied by remember(target.teknisiId, target.periode) { mutableStateOf(false) }

    // Bila belum ada snapshot, isi awal dari snapshot terakhir teknisi sebagai saran (prefill saja, belum tersimpan)
    LaunchedEffect(target.teknisiId, target.periode, suggestedSnapshot, isRevision) {
        if (!isRevision && !prefillApplied && suggestedSnapshot != null) {
            if (tarifHarianText.isBlank() && nilaiPoinText.isBlank() && targetPoinText.isBlank() && nominalBonusText.isBlank()) {
                tarifHarianText = formatWholeNumber(suggestedSnapshot.tarifHarian)
                nilaiPoinText = formatWholeNumber(suggestedSnapshot.nilaiPoin)
                targetPoinText = suggestedSnapshot.targetPoin.toString()
                nominalBonusText = formatWholeNumber(suggestedSnapshot.nominalBonus)
                prefillApplied = true
            }
        }
    }

    var errorText by remember { mutableStateOf<String?>(null) }
    var pendingConfirmValues by remember { mutableStateOf<RateValues?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isRevision) "Revisi Tarif • ${target.namaTeknisi}" else "Tetapkan Tarif • ${target.namaTeknisi}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Periode $periodDateLabel (${target.periode})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isRevision && suggestedSnapshot != null) {
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.extendedColors.infoContainer,
                        border = BorderStroke(1.dp, MaterialTheme.extendedColors.info.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.extendedColors.onInfoContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Saran dari snapshot terakhir (${suggestedSnapshot.periode}). Belum tersimpan sampai Anda menekan Simpan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.onInfoContainer
                            )
                        }
                    }
                } else if (!isRevision) {
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.extendedColors.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Belum ada snapshot sebelumnya untuk teknisi ini. Isi tarif lalu tekan Simpan.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.extendedColors.onWarningContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = tarifHarianText,
                    onValueChange = {
                        tarifHarianText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("Tarif harian (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_tarif_harian")
                )

                OutlinedTextField(
                    value = nilaiPoinText,
                    onValueChange = {
                        nilaiPoinText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("Nilai poin (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_tarif_nilai_poin")
                )

                OutlinedTextField(
                    value = targetPoinText,
                    onValueChange = {
                        targetPoinText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("Target poin mingguan") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_tarif_target_poin")
                )

                OutlinedTextField(
                    value = nominalBonusText,
                    onValueChange = {
                        nominalBonusText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("Nominal bonus (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_tarif_nominal_bonus")
                )

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (revisions.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Riwayat revisi (${revisions.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    revisions.take(3).forEach { rev ->
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${timeFmt.format(Date(rev.waktu))} • ${rev.diubahOleh}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val actionPrefix = if (rev.oldTarifHarian == null) "Ditetapkan" else "Direvisi"
                                Text(
                                    text = "$actionPrefix: ${formatCurrency(rev.newTarifHarian)}/hari, ${formatCurrency(rev.newNilaiPoin)}/poin, target ${rev.newTargetPoin}, bonus ${formatCurrency(rev.newNominalBonus)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tarif = tarifHarianText.toDoubleOrNull()
                    val nilaiPoin = nilaiPoinText.toDoubleOrNull()
                    val targetPoin = targetPoinText.toIntOrNull()
                    val bonus = nominalBonusText.toDoubleOrNull()
                    when {
                        tarif == null || tarif < 0.0 -> errorText = "Isi tarif harian dengan angka valid."
                        nilaiPoin == null || nilaiPoin < 0.0 -> errorText = "Isi nilai poin dengan angka valid."
                        targetPoin == null || targetPoin < 0 -> errorText = "Isi target poin dengan angka valid."
                        bonus == null || bonus < 0.0 -> errorText = "Isi nominal bonus dengan angka valid."
                        isRevision && isPastWeek -> {
                            pendingConfirmValues = RateValues(tarif, nilaiPoin, targetPoin, bonus)
                        }
                        else -> onSave(tarif, nilaiPoin, targetPoin, bonus)
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dialog_tarif_save_button")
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

    val confirmValues = pendingConfirmValues
    if (confirmValues != null) {
        AlertDialog(
            onDismissRequest = { pendingConfirmValues = null },
            title = {
                Text(
                    text = "Konfirmasi Revisi Periode Lalu",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text("Ini mengubah gaji periode $periodDateLabel. Lanjutkan?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmValues = null
                        onSave(
                            confirmValues.tarifHarian,
                            confirmValues.nilaiPoin,
                            confirmValues.targetPoin,
                            confirmValues.nominalBonus
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dialog_tarif_confirm_past_week")
                ) {
                    Text("Lanjutkan")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingConfirmValues = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

private data class RateValues(
    val tarifHarian: Double,
    val nilaiPoin: Double,
    val targetPoin: Int,
    val nominalBonus: Double
)

private fun formatWholeNumber(value: Double): String {
    return if (value % 1.0 == 0.0) value.toLong().toString()
    else value.toLong().toString()
}

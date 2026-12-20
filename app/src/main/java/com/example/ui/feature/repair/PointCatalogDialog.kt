package com.example.ui.feature.repair

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.PointCatalog
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.domain.EmployeePayrollCalculator
import com.example.ui.theme.RadiusMedium
import kotlinx.coroutines.launch

@Composable
fun AddToPointCatalogDialog(
    repair: RepairRecord,
    allRepairs: List<RepairRecord>,
    allAdjustments: List<PointAdjustment>,
    allTechnicians: List<Technician>,
    payrollConfig: PayrollConfig,
    existingCatalogs: List<PointCatalog>,
    onConfirm: suspend (jenisServis: String, poin: Int, kataKunci: String, applyToExisting: Boolean) -> Result<Pair<PointCatalog, Int>>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var jenisInput by remember(repair.id) { mutableStateOf(repair.jenisServis.orEmpty()) }
    var poinInput by remember(repair.id) {
        val existingMatch = existingCatalogs.firstOrNull {
            !repair.jenisServis.isNullOrBlank() &&
                it.jenisServis.trim().equals(repair.jenisServis.trim(), ignoreCase = true)
        }
        mutableStateOf(existingMatch?.poin?.toString().orEmpty())
    }
    var kataKunciInput by remember(repair.id) {
        val existingMatch = existingCatalogs.firstOrNull {
            !repair.jenisServis.isNullOrBlank() &&
                it.jenisServis.trim().equals(repair.jenisServis.trim(), ignoreCase = true)
        }
        mutableStateOf(existingMatch?.kataKunci.orEmpty())
    }
    var applyToExisting by remember(repair.id) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    val matchingRepairs = remember(jenisInput, allRepairs, allAdjustments, payrollConfig) {
        EmployeePayrollCalculator.findMatchingUnassignedCompletedRepairs(
            jenisServis = jenisInput,
            repairs = allRepairs,
            adjustments = allAdjustments,
            config = payrollConfig
        )
    }

    val affectedTechNames = remember(matchingRepairs, allTechnicians) {
        matchingRepairs.mapNotNull { r ->
            r.technicianId?.takeIf { it > 0 }?.let { tId ->
                allTechnicians.firstOrNull { it.id == tId }?.name
            } ?: r.technicianName?.trim()?.takeIf { it.isNotBlank() }
        }.distinct().sorted()
    }

    val parsedPoin = poinInput.trim().toIntOrNull()?.takeIf { it >= 0 } ?: 0
    val matchingCount = matchingRepairs.size
    val totalBatchPoints = matchingCount * parsedPoin

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = "Tambah ke Katalog Poin",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = jenisInput,
                    onValueChange = { jenisInput = it },
                    label = { Text("Nama Jenis Servis") },
                    placeholder = { Text("Contoh: Ganti LCD") },
                    singleLine = true,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_add_catalog_jenis")
                )

                OutlinedTextField(
                    value = poinInput,
                    onValueChange = { raw -> poinInput = raw.filter { it.isDigit() } },
                    label = { Text("Poin") },
                    placeholder = { Text("0 atau lebih") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_add_catalog_poin")
                )

                OutlinedTextField(
                    value = kataKunciInput,
                    onValueChange = { kataKunciInput = it },
                    label = { Text("Kata Kunci (Opsional)") },
                    placeholder = { Text("Pisahkan dengan koma") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_add_catalog_keywords")
                )

                if (matchingCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { applyToExisting = !applyToExisting }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = applyToExisting,
                            onCheckedChange = { applyToExisting = it },
                            modifier = Modifier.testTag("checkbox_apply_catalog_batch")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Terapkan ke $matchingCount servis selesai yang jenisnya sama dan belum bernilai",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (applyToExisting) {
                        Card(
                            shape = RadiusMedium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_add_catalog_batch_summary")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Ringkasan Penerapan",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Jumlah servis: $matchingCount servis",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Total poin: +$totalBatchPoints pt",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Teknisi terdampak: ${if (affectedTechNames.isEmpty()) "—" else affectedTechNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Diterapkan lewat koreksi poin (awardedPoints lama tidak diubah).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (jenisInput.isBlank()) {
                            "Isi nama jenis servis untuk mengecek servis selesai yang cocok."
                        } else {
                            "Tidak ada servis selesai dengan jenis \"${jenisInput.trim()}\" yang belum bernilai 0 poin."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanJenis = jenisInput.trim()
                    if (cleanJenis.isEmpty()) {
                        Toast.makeText(context, "Nama jenis servis wajib diisi.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val poinVal = poinInput.trim().toIntOrNull()
                    if (poinVal == null || poinVal < 0) {
                        Toast.makeText(context, "Masukkan poin yang valid (>= 0).", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        onConfirm(cleanJenis, poinVal, kataKunciInput, applyToExisting && matchingCount > 0)
                            .onSuccess { (_, appliedCount) ->
                                val msg = if (appliedCount > 0) {
                                    "Katalog \"$cleanJenis\" disimpan & diterapkan ke $appliedCount servis."
                                } else {
                                    "Katalog \"$cleanJenis\" disimpan."
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                            .onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.localizedMessage ?: "Gagal menyimpan katalog poin",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        isSaving = false
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_confirm_add_catalog_dialog")
            ) {
                Text(if (isSaving) "Menyimpan..." else "Simpan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

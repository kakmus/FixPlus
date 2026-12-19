package com.example.ui.feature.employee

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors

/**
 * Dialog penjelasan singkat (langkah 2 pada Android 10+) sebelum mengarahkan pengguna
 * ke pengaturan izin aplikasi untuk memilih "Izinkan sepanjang waktu".
 */
@Composable
fun BackgroundLocationDisclosureDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Izinkan Lokasi Sepanjang Waktu",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "Lokasi hanya dicek tiga kali sehari (masuk, istirahat, dan pulang) agar absensi otomatis tetap berjalan saat aplikasi tertutup.\n\nDi pengaturan izin aplikasi, pilih Izin → Lokasi → Izinkan sepanjang waktu."
            )
        },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_open_bg_location_settings")
            ) {
                Text("Buka Pengaturan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Nanti")
            }
        }
    )
}

/**
 * Kartu diagnosa status izin absensi otomatis di layar absen:
 * lokasi, latar belakang, dan penghemat baterai.
 */
@Composable
fun AutoAttendancePermissionDiagnosticsCard(
    hasForegroundLocation: Boolean,
    hasBackgroundLocation: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_permission_diagnostics")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Status Izin Absensi Otomatis",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            DiagnosticStatusRow(
                label = "Lokasi (saat aplikasi digunakan)",
                statusText = if (hasForegroundLocation) "Diizinkan" else "Belum",
                isOk = hasForegroundLocation
            )
            DiagnosticStatusRow(
                label = "Lokasi latar belakang",
                statusText = if (hasBackgroundLocation) "Sepanjang waktu" else "Belum",
                isOk = hasBackgroundLocation
            )
            DiagnosticStatusRow(
                label = "Penghemat baterai",
                statusText = if (isIgnoringBatteryOptimizations) "Tidak dibatasi" else "Dibatasi",
                isOk = isIgnoringBatteryOptimizations
            )

            if (!hasForegroundLocation || !hasBackgroundLocation) {
                OutlinedButton(
                    onClick = onRequestLocationPermission,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_fix_location_permissions")
                ) {
                    Text(
                        text = if (!hasForegroundLocation) {
                            "Izinkan Lokasi (Langkah 1/2)"
                        } else {
                            "Izinkan Sepanjang Waktu (Langkah 2/2)"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStatusRow(
    label: String,
    statusText: String,
    isOk: Boolean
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
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Surface(
            shape = RadiusSmall,
            color = if (isOk) {
                MaterialTheme.extendedColors.successContainer
            } else {
                MaterialTheme.extendedColors.warningContainer
            }
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isOk) {
                    MaterialTheme.extendedColors.onSuccessContainer
                } else {
                    MaterialTheme.extendedColors.onWarningContainer
                },
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                maxLines = 1
            )
        }
    }
}

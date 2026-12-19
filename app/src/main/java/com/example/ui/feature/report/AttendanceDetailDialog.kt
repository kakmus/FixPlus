package com.example.ui.feature.report

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.JenisLokasiCek
import com.example.data.LokasiCek
import com.example.data.RecapAttendanceItem
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AttendanceNoteBuckets(
    val istirahatNotes: List<String>,
    val systemNotes: List<String>
)

internal fun splitAttendanceNotes(rawNotes: String): AttendanceNoteBuckets {
    val parts = rawNotes.split(";")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val istirahat = parts.filter { it.contains("istirahat", ignoreCase = true) }
    val system = parts.filterNot { it.contains("istirahat", ignoreCase = true) }
    return AttendanceNoteBuckets(istirahatNotes = istirahat, systemNotes = system)
}

internal fun lokasiCekLabel(jenis: JenisLokasiCek): String = when (jenis) {
    JenisLokasiCek.MASUK -> "Cek Masuk"
    JenisLokasiCek.ISTIRAHAT_MULAI -> "Istirahat Mulai"
    JenisLokasiCek.ISTIRAHAT_SELESAI -> "Istirahat Selesai"
    JenisLokasiCek.PULANG -> "Cek Pulang"
}

internal fun formatAttendanceSourceLabel(sumber: String?, checkOutSource: String?): String {
    val inSrc = if (sumber.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true)) "Auto" else "Manual"
    val outSrc = when {
        checkOutSource.isNullOrBlank() -> null
        checkOutSource.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true) -> "Auto"
        else -> "Manual"
    }
    return when {
        outSrc == null -> inSrc
        outSrc == inSrc -> inSrc
        else -> "$inSrc/$outSrc"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceDetailDialog(
    teknisiName: String,
    dateKey: String,
    dateMillis: Long,
    checkInText: String,
    checkOutText: String,
    statusLabel: String,
    sourceText: String,
    attendanceItem: RecapAttendanceItem?,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onVerify: (
        item: RecapAttendanceItem,
        newStatus: String,
        checkOutHour: Int?,
        checkOutMinute: Int?,
        note: String
    ) -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("EEEE, dd MMM yyyy", Locale("id", "ID")) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale("id", "ID")) }

    val canVerify = isAdmin && attendanceItem != null && (
        attendanceItem.status.equals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) ||
            attendanceItem.status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true)
        )

    var showVerifyForm by remember(attendanceItem?.attendanceId) { mutableStateOf(false) }

    val initialHour = remember(attendanceItem?.checkOutAt) {
        attendanceItem?.checkOutAt?.let {
            Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
        } ?: ""
    }
    val initialMinute = remember(attendanceItem?.checkOutAt) {
        attendanceItem?.checkOutAt?.let {
            Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.MINUTE).toString().padStart(2, '0')
        } ?: ""
    }

    var selectedStatus by remember(attendanceItem?.attendanceId) {
        mutableStateOf(
            if (attendanceItem?.status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true)) {
                AutoAttendanceRules.STATUS_EARLY_CHECKOUT
            } else {
                EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT
            }
        )
    }
    var hourText by remember(attendanceItem?.attendanceId) { mutableStateOf(initialHour) }
    var minuteText by remember(attendanceItem?.attendanceId) { mutableStateOf(initialMinute) }
    var noteText by remember(attendanceItem?.attendanceId) { mutableStateOf("") }
    var formError by remember(attendanceItem?.attendanceId) { mutableStateOf<String?>(null) }

    val noteBuckets = remember(attendanceItem?.notes) {
        splitAttendanceNotes(attendanceItem?.notes.orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = teknisiName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (dateMillis > 0L) dateFmt.format(Date(dateMillis)) else dateKey,
                    style = MaterialTheme.typography.labelMedium,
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Ringkasan hari itu
                Surface(
                    shape = RadiusMedium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "Masuk",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = checkInText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Pulang",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = checkOutText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Sumber",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = sourceText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Status",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Daftar hasil cek LokasiCek
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Riwayat Cek Lokasi",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val checks = attendanceItem?.lokasiCekList.orEmpty()
                    if (checks.isEmpty()) {
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Belum ada catatan cek lokasi pada hari ini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else {
                        checks.forEach { check ->
                            LokasiCekRow(check = check, timeFmt = timeFmt)
                        }
                    }
                }

                // Catatan istirahat
                if (noteBuckets.istirahatNotes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Catatan Istirahat",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.extendedColors.warningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                noteBuckets.istirahatNotes.forEach { n ->
                                    Text(
                                        text = "• $n",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.extendedColors.onWarningContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // Catatan sistem & verifikasi
                if (noteBuckets.systemNotes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Catatan Sistem",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                noteBuckets.systemNotes.forEach { n ->
                                    Text(
                                        text = "• $n",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // Aksi Admin Verifikasi
                if (canVerify && attendanceItem != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (!showVerifyForm) {
                        Button(
                            onClick = { showVerifyForm = true },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("attendance_open_verify_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verifikasi Absensi", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Form Verifikasi Admin",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Text(
                                text = "Status Keputusan",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT to "Hadir",
                                    AutoAttendanceRules.STATUS_EARLY_CHECKOUT to "Pulang awal",
                                    EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA to "Alpha"
                                ).forEach { (code, label) ->
                                    FilterChip(
                                        selected = selectedStatus == code,
                                        onClick = {
                                            selectedStatus = code
                                            formError = null
                                        },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("verify_status_chip_$code")
                                    )
                                }
                            }

                            if (selectedStatus != EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA) {
                                Text(
                                    text = "Jam Pulang yang Benar (opsional, 24 jam)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = hourText,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(2)
                                            hourText = digits
                                            formError = null
                                        },
                                        label = { Text("Jam (0-23)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("verify_checkout_hour_input")
                                    )
                                    OutlinedTextField(
                                        value = minuteText,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(2)
                                            minuteText = digits
                                            formError = null
                                        },
                                        label = { Text("Menit (0-59)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("verify_checkout_minute_input")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = noteText,
                                onValueChange = {
                                    noteText = it
                                    formError = null
                                },
                                label = { Text("Catatan verifikasi (wajib)") },
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("verify_note_input")
                            )

                            if (formError != null) {
                                Text(
                                    text = formError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        showVerifyForm = false
                                        formError = null
                                    },
                                    shape = RadiusMedium,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Batal", maxLines = 1)
                                }
                                Button(
                                    onClick = {
                                        val cleanNote = noteText.trim()
                                        if (cleanNote.isEmpty()) {
                                            formError = "Catatan verifikasi wajib diisi."
                                            return@Button
                                        }
                                        val hStr = hourText.trim()
                                        val mStr = minuteText.trim()
                                        val (parsedH, parsedM) = if (
                                            selectedStatus == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA ||
                                            (hStr.isEmpty() && mStr.isEmpty())
                                        ) {
                                            null to null
                                        } else {
                                            val h = hStr.toIntOrNull()
                                            val m = mStr.toIntOrNull()
                                            if (h == null || m == null || h !in 0..23 || m !in 0..59) {
                                                formError = "Isi jam (0–23) dan menit (0–59) dengan benar."
                                                return@Button
                                            }
                                            h to m
                                        }
                                        onVerify(attendanceItem, selectedStatus, parsedH, parsedM, cleanNote)
                                    },
                                    shape = RadiusMedium,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("verify_submit_button")
                                ) {
                                    Text("Simpan", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("attendance_detail_close_button")
            ) {
                Text("Tutup")
            }
        }
    )
}

@Composable
private fun LokasiCekRow(
    check: LokasiCek,
    timeFmt: SimpleDateFormat
) {
    val bg = if (check.dalamRadius) {
        MaterialTheme.extendedColors.successContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
    }
    val fg = if (check.dalamRadius) {
        MaterialTheme.extendedColors.onSuccessContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = RadiusMedium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (check.dalamRadius) Icons.Default.LocationOn else Icons.Default.LocationOff,
                contentDescription = if (check.dalamRadius) "Dalam radius toko" else "Di luar radius toko",
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = lokasiCekLabel(check.jenis),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "• ${timeFmt.format(Date(check.waktu))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Jarak ${String.format(Locale.US, "%.0f", check.jarak)} m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (check.mockLocation) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Lokasi palsu terdeteksi",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Mock",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(bg)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (check.dalamRadius) "Dalam" else "Luar",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }
}

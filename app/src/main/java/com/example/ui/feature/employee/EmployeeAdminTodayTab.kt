package com.example.ui.feature.employee

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AssignmentLate
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EmployeeAttendance
import com.example.data.PayrollConfig
import com.example.data.Technician
import com.example.data.User
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import kotlinx.coroutines.launch

@Composable
internal fun EmployeeAdminTodayTab(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    technicians: List<Technician>,
    attendances: List<EmployeeAttendance>,
    payrollConfig: PayrollConfig,
    pendingRequestsCount: Int,
    pendingPointSuggestionsCount: Int = 0,
    needsVerificationCount: Int,
    onOpenApprovals: () -> Unit,
    onOpenPointSuggestions: () -> Unit = {},
    onOpenAttendanceVerification: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }

    var attendanceNote by rememberSaveable { mutableStateOf("") }
    var selectedAdminTechId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showTechPicker by remember { mutableStateOf(false) }
    var confirmDeleteAtt by remember { mutableStateOf<EmployeeAttendance?>(null) }

    val activeTargetTech = remember(selectedAdminTechId, technicians, myTech) {
        if (selectedAdminTechId != null) {
            technicians.firstOrNull { it.id == selectedAdminTechId } ?: myTech
        } else {
            myTech
        }
    }

    val targetTodayAttendance = remember(attendances, todayKey, activeTargetTech, currentUser) {
        attendances.firstOrNull { att ->
            att.dateKey == todayKey && (
                (activeTargetTech != null && att.technicianId == activeTargetTech.id) ||
                    (activeTargetTech == null && att.userEmail.equals(currentUser.username, ignoreCase = true))
                )
        }
    }

    val todayAttendanceByTechId = remember(attendances, todayKey) {
        attendances
            .filter { it.dateKey == todayKey }
            .sortedByDescending { it.updatedAt }
            .associateBy { it.technicianId }
    }

    val orderedTechnicians = remember(technicians, todayAttendanceByTechId) {
        technicians.sortedBy { it.name.lowercase() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("admin_today_list"),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Kartu "Menunggu persetujuan (N)" bila ada pengajuan PENDING
        if (pendingRequestsCount > 0) {
            item(key = "card_pending_approvals") {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.extendedColors.warningContainer
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.extendedColors.onWarningContainer.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClick = onOpenApprovals)
                        .testTag("card_admin_pending_approvals")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PendingActions,
                            contentDescription = "Menunggu persetujuan",
                            tint = MaterialTheme.extendedColors.onWarningContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Menunggu persetujuan ($pendingRequestsCount)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.extendedColors.onWarningContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ketuk untuk meninjau izin, kasbon, dan koreksi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.onWarningContainer.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.extendedColors.onWarningContainer
                        )
                    }
                }
            }
        }

        // 1b. Kartu "Menunggu persetujuan poin (N)" bila ada saran poin MENUNGGU
        if (pendingPointSuggestionsCount > 0) {
            item(key = "card_pending_point_suggestions") {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.extendedColors.infoContainer
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.extendedColors.onInfoContainer.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClick = onOpenPointSuggestions)
                        .testTag("card_admin_pending_point_suggestions")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PendingActions,
                            contentDescription = "Menunggu persetujuan poin",
                            tint = MaterialTheme.extendedColors.onInfoContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Menunggu persetujuan poin ($pendingPointSuggestionsCount)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.extendedColors.onInfoContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ketuk untuk meninjau & menyetujui saran poin servis",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.onInfoContainer.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.extendedColors.onInfoContainer
                        )
                    }
                }
            }
        }

        // 2. Kartu "Perlu verifikasi (N)" bila ada absensi PERLU_VERIFIKASI atau PULANG_AWAL
        if (needsVerificationCount > 0) {
            item(key = "card_needs_verification") {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClick = onOpenAttendanceVerification)
                        .testTag("card_admin_needs_verification")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AssignmentLate,
                            contentDescription = "Perlu verifikasi absensi",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Perlu verifikasi ($needsVerificationCount)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ketuk untuk membuka Laporan > Teknisi > Kehadiran",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        // 3. Daftar status tiap teknisi hari ini
        item(key = "header_today_status") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Status Teknisi Hari Ini",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatDateKeyDisplay(todayKey),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        if (orderedTechnicians.isEmpty()) {
            item(key = "empty_techs") {
                EmptyState(
                    icon = Icons.Default.Groups,
                    message = "Belum ada data teknisi terdaftar."
                )
            }
        } else {
            items(orderedTechnicians, key = { "today_tech_${it.id}" }) { tech ->
                val att = todayAttendanceByTechId[tech.id]
                val schedule = AutoAttendanceRules.resolveSchedule(tech, payrollConfig)
                AdminTechnicianTodayCard(
                    techName = tech.name,
                    attendance = att,
                    scheduleHint = "Jadwal ${schedule.jamMasuk}–${schedule.jamPulang}",
                    onDelete = att?.let { target -> { confirmDeleteAtt = target } }
                )
            }
        }

        // 4. Fungsi absen manual Admin yang sudah ada (tanpa Rekap Absensi Tim & Minggu Kerja)
        item(key = "card_admin_manual_attendance") {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_admin_manual_attendance")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Absen Manual",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (technicians.isNotEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { showTechPicker = true },
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_admin_pick_attendance_tech")
                            ) {
                                Text(
                                    text = "Target Absen: ${activeTargetTech?.name ?: currentUser.name}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(
                                expanded = showTechPicker,
                                onDismissRequest = { showTechPicker = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Diri Sendiri (${currentUser.name})") },
                                    onClick = {
                                        selectedAdminTechId = null
                                        showTechPicker = false
                                    }
                                )
                                orderedTechnicians.forEach { t ->
                                    DropdownMenuItem(
                                        text = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            selectedAdminTechId = t.id
                                            showTechPicker = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (targetTodayAttendance == null || targetTodayAttendance.checkOutAt == null) {
                        OutlinedTextField(
                            value = attendanceNote,
                            onValueChange = { attendanceNote = it },
                            label = { Text("Catatan Absen (Opsional)") },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_attendance_notes")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = viewModel.checkInToday(
                                        notes = attendanceNote,
                                        targetTechnicianId = selectedAdminTechId
                                    )
                                    res.onSuccess { att ->
                                        attendanceNote = ""
                                        Toast.makeText(
                                            context,
                                            if (att.isLate) "Absen masuk tercatat (Terlambat ${att.lateMinutes} menit)" else "Absen masuk berhasil!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.localizedMessage ?: "Gagal absen masuk", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = targetTodayAttendance == null,
                            shape = RadiusMedium,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_check_in")
                        ) {
                            Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Absen Masuk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val res = viewModel.checkOutToday(
                                        notes = attendanceNote,
                                        targetTechnicianId = selectedAdminTechId
                                    )
                                    res.onSuccess {
                                        attendanceNote = ""
                                        Toast.makeText(context, "Absen pulang berhasil dicatat!", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.localizedMessage ?: "Gagal absen pulang", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = targetTodayAttendance != null && targetTodayAttendance.checkOutAt == null,
                            shape = RadiusMedium,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_check_out")
                        ) {
                            Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Absen Pulang", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    confirmDeleteAtt?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteAtt = null },
            title = { Text("Hapus Absensi?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Hapus absensi ${target.technicianName} pada tanggal ${target.dateKey}?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.deleteEmployeeAttendance(target)
                            confirmDeleteAtt = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDeleteAtt = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun AdminTechnicianTodayCard(
    techName: String,
    attendance: EmployeeAttendance?,
    scheduleHint: String,
    onDelete: (() -> Unit)?
) {
    val (statusLabel, statusBg, statusFg) = when {
        attendance == null -> Triple(
            "Belum masuk",
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        attendance.status.equals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) -> Triple(
            "Perlu verifikasi",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        attendance.status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true) -> Triple(
            "Pulang awal",
            MaterialTheme.extendedColors.warningContainer,
            MaterialTheme.extendedColors.onWarningContainer
        )
        attendance.checkOutAt != null -> Triple(
            "Pulang",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        attendance.isLate || attendance.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true) -> Triple(
            if (attendance.lateMinutes > 0) "Telat ${attendance.lateMinutes}m" else "Telat",
            MaterialTheme.extendedColors.warningContainer,
            MaterialTheme.extendedColors.onWarningContainer
        )
        else -> Triple(
            "Hadir",
            MaterialTheme.extendedColors.successContainer,
            MaterialTheme.extendedColors.onSuccessContainer
        )
    }

    val isAuto = attendance?.sumber?.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true) == true
    val sourceText = when {
        attendance == null -> "—"
        isAuto -> "Auto"
        else -> "Manual"
    }

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_today_tech_${techName.lowercase().replace(" ", "_")}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = techName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = scheduleHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(shape = RadiusSmall, color = statusBg) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("btn_delete_today_att_${techName.lowercase().replace(" ", "_")}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Hapus absensi $techName",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Masuk",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = attendance?.let { formatTimeOnly(it.checkInAt) } ?: "—",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Pulang",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = attendance?.checkOutAt?.let { formatTimeOnly(it) } ?: "—",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Sumber",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = sourceText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

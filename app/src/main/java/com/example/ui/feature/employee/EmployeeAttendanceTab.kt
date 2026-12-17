package com.example.ui.feature.employee

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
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
import com.example.data.EmployeeRequest
import com.example.data.PayrollConfig
import com.example.data.Technician
import com.example.data.User
import com.example.domain.EmployeePayrollCalculator
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun EmployeeAttendanceTab(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    technicians: List<Technician>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    payrollConfig: PayrollConfig,
    isAdmin: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var weekRefMillis by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    val weekBounds = remember(weekRefMillis) {
        EmployeePayrollCalculator.getWorkWeekBounds(weekRefMillis)
    }
    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }

    var attendanceNote by rememberSaveable { mutableStateOf("") }
    var selectedAdminTechId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showTechPicker by remember { mutableStateOf(false) }
    var confirmDeleteAtt by remember { mutableStateOf<EmployeeAttendance?>(null) }

    val activeTargetTech = remember(isAdmin, selectedAdminTechId, technicians, myTech) {
        if (isAdmin && selectedAdminTechId != null) {
            technicians.firstOrNull { it.id == selectedAdminTechId } ?: myTech
        } else {
            myTech
        }
    }

    val myTodayAttendance = remember(attendances, todayKey, activeTargetTech, currentUser) {
        attendances.firstOrNull { att ->
            att.dateKey == todayKey && (
                (activeTargetTech != null && att.technicianId == activeTargetTech.id) ||
                    (activeTargetTech == null && att.userEmail.equals(currentUser.username, ignoreCase = true))
                )
        }
    }

    val visibleWeekAttendances = remember(attendances, weekBounds, isAdmin, myTech, currentUser) {
        attendances.filter { att ->
            val inWeek = att.dateKey in weekBounds.dateKeys
            if (!inWeek) {
                false
            } else if (isAdmin) {
                true
            } else {
                (myTech != null && att.technicianId == myTech.id) ||
                    att.userEmail.equals(currentUser.username, ignoreCase = true)
            }
        }.sortedByDescending { it.checkInAt }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card Absensi Hari Ini (Disembunyikan untuk akun Admin)
        if (!isAdmin && !currentUser.role.equals("Admin", ignoreCase = true)) {
            item {
                Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_today_attendance")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Absensi Hari Ini",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatDateKeyDisplay(todayKey)} • Masuk %02d:%02d (+%d mnt)".format(
                                    payrollConfig.workStartHour,
                                    payrollConfig.workStartMinute,
                                    payrollConfig.lateToleranceMinutes
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (myTodayAttendance != null) {
                            val isLate = myTodayAttendance.isLate || myTodayAttendance.status == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE
                            Surface(
                                shape = RadiusSmall,
                                color = if (isLate) MaterialTheme.extendedColors.warningContainer else MaterialTheme.extendedColors.successContainer
                            ) {
                                Text(
                                    text = if (isLate) "TERLAMBAT ${myTodayAttendance.lateMinutes}m" else "HADIR",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLate) MaterialTheme.extendedColors.onWarningContainer else MaterialTheme.extendedColors.onSuccessContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (isAdmin && technicians.isNotEmpty()) {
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
                                technicians.forEach { t ->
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

                    if (myTodayAttendance != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow, RadiusMedium)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Jam Masuk", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(formatTimeOnly(myTodayAttendance.checkInAt), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Jam Pulang", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = myTodayAttendance.checkOutAt?.let { formatTimeOnly(it) } ?: "Belum Pulang",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (myTodayAttendance.checkOutAt != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (myTodayAttendance == null || myTodayAttendance.checkOutAt == null) {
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
                                        targetTechnicianId = if (isAdmin) selectedAdminTechId else null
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
                            enabled = myTodayAttendance == null,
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
                                        targetTechnicianId = if (isAdmin) selectedAdminTechId else null
                                    )
                                    res.onSuccess {
                                        attendanceNote = ""
                                        Toast.makeText(context, "Absen pulang berhasil dicatat!", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.localizedMessage ?: "Gagal absen pulang", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = myTodayAttendance != null && myTodayAttendance.checkOutAt == null,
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

        // Navigator Minggu Kerja Senin-Sabtu
        item {
            Card(
                shape = RadiusMedium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(weekBounds.weekStartMillis, -1).weekStartMillis
                        },
                        modifier = Modifier.testTag("btn_att_prev_week")
                    ) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Minggu Sebelumnya")
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = "Minggu Kerja (Senin–Sabtu)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = "${weekBounds.mondayDateKey} s/d ${weekBounds.saturdayDateKey}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            weekRefMillis = EmployeePayrollCalculator.shiftWorkWeek(weekBounds.weekStartMillis, 1).weekStartMillis
                        },
                        modifier = Modifier.testTag("btn_att_next_week")
                    ) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Minggu Berikutnya")
                    }
                }
            }
        }

        // Rekap Kehadiran Senin-Sabtu (Own for Employee, Team summary for Admin)
        item {
            if (isAdmin) {
                val presentTodayCount = attendances.count { it.dateKey == todayKey }
                val lateWeekCount = visibleWeekAttendances.count { it.isLate }
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Rekap Absensi Tim",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Hari ini hadir: $presentTodayCount/${technicians.size} • Minggu ini: ${visibleWeekAttendances.size} catatan ($lateWeekCount terlambat)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val myAttMap = visibleWeekAttendances.associateBy { it.dateKey }
                val myReqs = requests.filter {
                    (myTech != null && it.technicianId == myTech.id) ||
                        it.userEmail.equals(currentUser.username, ignoreCase = true)
                }
                val (paidLeaveCount, unpaidLeaveCount) = EmployeePayrollCalculator.countLeaveDaysInWeek(
                    requests = myReqs,
                    weekDateKeys = weekBounds.dateKeys,
                    presentDateKeys = myAttMap.keys
                )
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Kehadiran Saya: ${myAttMap.size}/6 hari • Izin dibayar: $paidLeaveCount • Izin potong: $unpaidLeaveCount",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        weekBounds.dateKeys.forEach { dKey ->
                            val att = myAttMap[dKey]
                            val label = when {
                                att != null && att.isLate -> "Terlambat (${att.lateMinutes}m) • ${formatTimeOnly(att.checkInAt)}"
                                att != null -> "Hadir • ${formatTimeOnly(att.checkInAt)}"
                                dKey > todayKey -> "Mendatang"
                                else -> "Tidak Hadir / Izin"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatDateKeyDisplay(dKey),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        att != null && att.isLate -> MaterialTheme.extendedColors.warning
                                        att != null -> MaterialTheme.extendedColors.success
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Daftar Catatan Absensi Minggu Dipilih
        if (visibleWeekAttendances.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.EventAvailable,
                    message = "Belum ada catatan absensi pada minggu ${weekBounds.weekCode}."
                )
            }
        } else {
            items(visibleWeekAttendances, key = { it.attendanceCode }) { att ->
                val isLate = att.isLate || att.status == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE
                Card(
                    shape = RadiusMedium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attendance_item_${att.attendanceCode}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "${att.technicianName} • ${formatDateKeyDisplay(att.dateKey)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append("Masuk ${formatTimeOnly(att.checkInAt)}")
                                    att.checkOutAt?.let { append(" • Pulang ${formatTimeOnly(it)}") }
                                    if (att.notes.isNotBlank()) append(" • ${att.notes}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = RadiusSmall,
                                color = if (isLate) MaterialTheme.extendedColors.warningContainer else MaterialTheme.extendedColors.successContainer
                            ) {
                                Text(
                                    text = if (isLate) "TERLAMBAT ${att.lateMinutes}m" else "HADIR",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLate) MaterialTheme.extendedColors.onWarningContainer else MaterialTheme.extendedColors.onSuccessContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                            if (isAdmin) {
                                IconButton(
                                    onClick = { confirmDeleteAtt = att },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Hapus absensi ${att.technicianName}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDeleteAtt?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteAtt = null },
            title = { Text("Hapus Absensi?") },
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
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAtt = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

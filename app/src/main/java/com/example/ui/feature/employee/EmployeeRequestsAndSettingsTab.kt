package com.example.ui.feature.employee

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EmployeeAnnouncement
import com.example.data.EmployeeRequest
import com.example.data.PayrollConfig
import com.example.data.Technician
import com.example.data.User
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollMode
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import com.example.util.AutoAttendanceScheduler
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import java.util.Locale

@Composable
fun EmployeeRequestsTab(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    requests: List<EmployeeRequest>,
    isAdmin: Boolean,
    isBaseOnly: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filterMode by rememberSaveable { mutableStateOf("Semua") }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showKasbonDialog by remember { mutableStateOf(false) }
    var showCorrectionDialog by remember { mutableStateOf(false) }
    var reviewTarget by remember { mutableStateOf<EmployeeRequest?>(null) }
    var deleteTarget by remember { mutableStateOf<EmployeeRequest?>(null) }

    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }
    var leaveSubType by rememberSaveable { mutableStateOf(EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN) }
    var leaveStartKey by rememberSaveable { mutableStateOf(todayKey) }
    var leaveEndKey by rememberSaveable { mutableStateOf(todayKey) }
    var leaveReason by rememberSaveable { mutableStateOf("") }

    var kasbonAmountStr by rememberSaveable { mutableStateOf("") }
    var kasbonReason by rememberSaveable { mutableStateOf("") }

    var correctionType by rememberSaveable { mutableStateOf("Absen") }
    var corrDateKey by rememberSaveable { mutableStateOf(todayKey) }
    var corrCheckInHour by rememberSaveable { mutableStateOf("08") }
    var corrCheckInMin by rememberSaveable { mutableStateOf("00") }
    var corrCheckOutHour by rememberSaveable { mutableStateOf("17") }
    var corrCheckOutMin by rememberSaveable { mutableStateOf("00") }
    var corrHasCheckOut by rememberSaveable { mutableStateOf(false) }
    var corrRepairIdStr by rememberSaveable { mutableStateOf("") }
    var corrPointsStr by rememberSaveable { mutableStateOf("") }
    var corrReason by rememberSaveable { mutableStateOf("") }

    val baseList = remember(requests, isAdmin, myTech, currentUser) {
        val ownOrAll = if (isAdmin) {
            requests
        } else {
            requests.filter {
                (myTech != null && it.technicianId == myTech.id) ||
                    it.userEmail.equals(currentUser.username, ignoreCase = true)
            }
        }
        ownOrAll.sortedByDescending { it.createdAt }
    }

    val filteredList = remember(baseList, filterMode) {
        when (filterMode) {
            "Pending" -> baseList.filter { it.status == EmployeePayrollCalculator.REQUEST_STATUS_PENDING }
            "Izin" -> baseList.filter { it.type == EmployeePayrollCalculator.REQUEST_TYPE_LEAVE }
            "Kasbon" -> baseList.filter { it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON }
            "Koreksi" -> baseList.filter {
                it.type == EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION ||
                    it.type == EmployeePayrollCalculator.REQUEST_TYPE_POINT_CORRECTION
            }
            else -> baseList
        }
    }

    val openKasbonTotal = remember(baseList) {
        EmployeePayrollCalculator.totalRemainingKasbon(baseList)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isAdmin) "Kelola Pengajuan Tim (Izin, Kasbon, Koreksi)" else "Pengajuan Saya",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (openKasbonTotal > 0.0) {
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.extendedColors.warningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Sisa kasbon berjalan: ${viewModel.formatCurrency(openKasbonTotal)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.extendedColors.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                leaveSubType = EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN
                                leaveStartKey = todayKey
                                leaveEndKey = todayKey
                                leaveReason = ""
                                showLeaveDialog = true
                            },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_leave_request_dialog")
                        ) {
                            Icon(Icons.Default.EventBusy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Izin / Sakit", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                kasbonAmountStr = ""
                                kasbonReason = ""
                                showKasbonDialog = true
                            },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_kasbon_request_dialog")
                        ) {
                            Icon(Icons.Default.RequestQuote, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Kasbon", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                correctionType = "Absen"
                                corrDateKey = todayKey
                                corrCheckInHour = "08"
                                corrCheckInMin = "00"
                                corrCheckOutHour = "17"
                                corrCheckOutMin = "00"
                                corrHasCheckOut = false
                                corrRepairIdStr = ""
                                corrPointsStr = ""
                                corrReason = ""
                                showCorrectionDialog = true
                            },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_correction_request_dialog")
                        ) {
                            Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Koreksi", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Semua", "Pending", "Izin", "Kasbon", "Koreksi").forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { filterMode = mode },
                        label = { Text(mode, maxLines = 1) }
                    )
                }
            }
        }

        if (filteredList.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.RequestQuote,
                    message = "Belum ada pengajuan pada filter ini."
                )
            }
        } else {
            items(filteredList, key = { it.requestCode }) { req ->
                val reqTitle = when (req.type) {
                    EmployeePayrollCalculator.REQUEST_TYPE_LEAVE -> req.subType.ifBlank { "IZIN" }.uppercase(Locale.ROOT)
                    EmployeePayrollCalculator.REQUEST_TYPE_KASBON -> "KASBON"
                    EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION -> "KOREKSI ABSEN"
                    EmployeePayrollCalculator.REQUEST_TYPE_POINT_CORRECTION -> "KOREKSI POIN"
                    else -> req.type
                }
                val reqDesc = when (req.type) {
                    EmployeePayrollCalculator.REQUEST_TYPE_LEAVE -> {
                        "${req.startDateKey} s/d ${req.endDateKey}" +
                            if (req.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED) {
                                if (req.isPaidLeave) " • Tetap Dibayar" else " • Tidak Dibayar"
                            } else ""
                    }
                    EmployeePayrollCalculator.REQUEST_TYPE_KASBON -> {
                        "Nominal ${viewModel.formatCurrency(req.requestedAmount)}" +
                            if (req.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED) {
                                " • Sisa ${viewModel.formatCurrency(req.remainingAmount)} (Potongan ${viewModel.formatCurrency(req.approvedWeeklyDeduction)}/mg)"
                            } else ""
                    }
                    EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION -> {
                        "Tgl: ${req.targetDateKey} • Masuk: ${formatTimeOnly(req.proposedCheckInAt ?: 0L)}" +
                            (if (req.proposedCheckOutAt != null) " - Keluar: ${formatTimeOnly(req.proposedCheckOutAt)}" else "")
                    }
                    EmployeePayrollCalculator.REQUEST_TYPE_POINT_CORRECTION -> {
                        "Servis #${req.targetRepairId ?: "-"} • Usulan: ${req.proposedPoints ?: 0} Poin"
                    }
                    else -> req.reason
                }
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("request_card_${req.requestCode}")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "${req.technicianName} • $reqTitle",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = reqDesc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            RequestStatusChip(req.status)
                        }

                        if (req.reason.isNotBlank()) {
                            Text(
                                text = "Alasan: ${req.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (req.adminNote.isNotBlank()) {
                            Text(
                                text = "Catatan Admin (${req.reviewedBy ?: "Admin"}): ${req.adminNote}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (isAdmin) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (req.status == EmployeePayrollCalculator.REQUEST_STATUS_PENDING) {
                                    Button(
                                        onClick = { reviewTarget = req },
                                        shape = RadiusMedium,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_review_request_${req.requestCode}")
                                    ) {
                                        Text("Proses Pengajuan")
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                                IconButton(
                                    onClick = { deleteTarget = req },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Hapus pengajuan ${req.technicianName}",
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

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("Ajukan Izin / Sakit", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = leaveSubType == EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN,
                            onClick = { leaveSubType = EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN },
                            label = { Text("Izin") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = leaveSubType == EmployeePayrollCalculator.LEAVE_SUBTYPE_SAKIT,
                            onClick = { leaveSubType = EmployeePayrollCalculator.LEAVE_SUBTYPE_SAKIT },
                            label = { Text("Sakit") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    DatePickField(
                        label = "Tanggal Mulai (YYYY-MM-DD)",
                        value = leaveStartKey,
                        onPick = { leaveStartKey = it },
                        onTextChange = { leaveStartKey = it }
                    )
                    DatePickField(
                        label = "Tanggal Selesai (YYYY-MM-DD)",
                        value = leaveEndKey,
                        onPick = { leaveEndKey = it },
                        onTextChange = { leaveEndKey = it }
                    )
                    OutlinedTextField(
                        value = leaveReason,
                        onValueChange = { leaveReason = it },
                        label = { Text("Alasan / Keterangan") },
                        minLines = 2,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_leave_reason")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val res = viewModel.submitLeaveRequest(leaveStartKey, leaveEndKey, leaveReason, leaveSubType)
                            res.onSuccess {
                                showLeaveDialog = false
                                Toast.makeText(context, "Pengajuan $leaveSubType dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.localizedMessage ?: "Gagal mengajukan izin", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.testTag("btn_submit_leave_request")
                ) {
                    Text("Kirim")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showKasbonDialog) {
        AlertDialog(
            onDismissRequest = { showKasbonDialog = false },
            title = { Text("Ajukan Kasbon", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = kasbonAmountStr,
                        onValueChange = { kasbonAmountStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nominal Kasbon (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_kasbon_amount")
                    )
                    OutlinedTextField(
                        value = kasbonReason,
                        onValueChange = { kasbonReason = it },
                        label = { Text("Keperluan Kasbon") },
                        minLines = 2,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_kasbon_reason")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val amt = kasbonAmountStr.toDoubleOrNull() ?: 0.0
                            val res = viewModel.submitKasbonRequest(amt, kasbonReason)
                            res.onSuccess {
                                showKasbonDialog = false
                                Toast.makeText(context, "Pengajuan kasbon dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.localizedMessage ?: "Gagal mengajukan kasbon", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.testTag("btn_submit_kasbon_request")
                ) {
                    Text("Kirim")
                }
            },
            dismissButton = {
                TextButton(onClick = { showKasbonDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showCorrectionDialog) {
        AlertDialog(
            onDismissRequest = { showCorrectionDialog = false },
            title = { Text("Ajukan Koreksi", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isBaseOnly) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = correctionType == "Absen",
                                onClick = { correctionType = "Absen" },
                                label = { Text("Koreksi Absen") },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = correctionType == "Poin",
                                onClick = { correctionType = "Poin" },
                                label = { Text("Koreksi Poin") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        correctionType = "Absen"
                    }

                    if (correctionType == "Absen") {
                        DatePickField(
                            label = "Tanggal Absensi (YYYY-MM-DD)",
                            value = corrDateKey,
                            onPick = { corrDateKey = it },
                            onTextChange = { corrDateKey = it }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = corrCheckInHour,
                                onValueChange = { corrCheckInHour = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Jam Masuk") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RadiusMedium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = corrCheckInMin,
                                onValueChange = { corrCheckInMin = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Menit") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RadiusMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sertakan Jam Keluar", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = corrHasCheckOut, onCheckedChange = { corrHasCheckOut = it })
                        }
                        if (corrHasCheckOut) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = corrCheckOutHour,
                                    onValueChange = { corrCheckOutHour = it.filter { c -> c.isDigit() }.take(2) },
                                    label = { Text("Jam Keluar") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RadiusMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = corrCheckOutMin,
                                    onValueChange = { corrCheckOutMin = it.filter { c -> c.isDigit() }.take(2) },
                                    label = { Text("Menit") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RadiusMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = corrRepairIdStr,
                            onValueChange = { corrRepairIdStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Nomor ID Servis") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = corrPointsStr,
                            onValueChange = { corrPointsStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Usulan Poin (minimal 0, misal: 25)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = corrReason,
                        onValueChange = { corrReason = it },
                        label = { Text("Alasan Pengajuan Koreksi") },
                        minLines = 2,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            if (corrReason.isBlank()) {
                                Toast.makeText(context, "Alasan koreksi wajib diisi", Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            if (correctionType == "Absen") {
                                val cal = Calendar.getInstance()
                                val parts = corrDateKey.split("-")
                                if (parts.size != 3) {
                                    Toast.makeText(context, "Format tanggal YYYY-MM-DD salah", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                val y = parts[0].toIntOrNull() ?: 2026
                                val m = (parts[1].toIntOrNull() ?: 1) - 1
                                val d = parts[2].toIntOrNull() ?: 1
                                cal.set(y, m, d, corrCheckInHour.toIntOrNull() ?: 8, corrCheckInMin.toIntOrNull() ?: 0, 0)
                                cal.set(Calendar.MILLISECOND, 0)
                                val checkInAt = cal.timeInMillis
                                val checkOutAt = if (corrHasCheckOut) {
                                    val calOut = Calendar.getInstance()
                                    calOut.set(y, m, d, corrCheckOutHour.toIntOrNull() ?: 17, corrCheckOutMin.toIntOrNull() ?: 0, 0)
                                    calOut.set(Calendar.MILLISECOND, 0)
                                    calOut.timeInMillis
                                } else null

                                val res = viewModel.submitAttendanceCorrectionRequest(
                                    targetDateKey = corrDateKey,
                                    checkInAt = checkInAt,
                                    checkOutAt = checkOutAt,
                                    reason = corrReason
                                )
                                res.onSuccess {
                                    showCorrectionDialog = false
                                    Toast.makeText(context, "Pengajuan koreksi absen dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, it.localizedMessage ?: "Gagal", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                val repairId = corrRepairIdStr.toIntOrNull() ?: 0
                                val pts = corrPointsStr.toIntOrNull()
                                if (repairId <= 0 || pts == null || pts < 0) {
                                    Toast.makeText(context, "ID Servis dan usulan poin minimal 0 harus valid", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                val res = viewModel.submitPointCorrectionRequest(
                                    targetRepairId = repairId,
                                    proposedPoints = pts,
                                    reason = corrReason
                                )
                                res.onSuccess {
                                    showCorrectionDialog = false
                                    Toast.makeText(context, "Pengajuan koreksi poin dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, it.localizedMessage ?: "Gagal", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                ) {
                    Text("Kirim")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCorrectionDialog = false }) { Text("Batal") }
            }
        )
    }

    reviewTarget?.let { target ->
        val isLeave = target.type == EmployeePayrollCalculator.REQUEST_TYPE_LEAVE
        val isKasbon = target.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON
        val isAttCorr = target.type == EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION
        val isPointCorr = target.type == EmployeePayrollCalculator.REQUEST_TYPE_POINT_CORRECTION

        var paidLeaveToggle by remember(target.requestCode) { mutableStateOf(false) }
        var weeklyDeductionStr by remember(target.requestCode) {
            mutableStateOf(target.requestedAmount.toLong().toString())
        }
        var adminNote by remember(target.requestCode) { mutableStateOf("") }

        val reviewTitle = when {
            isLeave -> "Proses ${target.subType.ifBlank { "Izin" }} • ${target.technicianName}"
            isKasbon -> "Proses Kasbon • ${target.technicianName}"
            isAttCorr -> "Proses Koreksi Absen • ${target.technicianName}"
            isPointCorr -> "Proses Koreksi Poin • ${target.technicianName}"
            else -> "Proses Pengajuan • ${target.technicianName}"
        }

        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = {
                Text(
                    text = reviewTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = when {
                            isLeave -> "Periode: ${target.startDateKey} s/d ${target.endDateKey}\nAlasan: ${target.reason}"
                            isKasbon -> "Nominal Diminta: ${viewModel.formatCurrency(target.requestedAmount)}\nKeperluan: ${target.reason}"
                            isAttCorr -> "Tanggal: ${target.targetDateKey}\nJam Masuk: ${formatTimeOnly(target.proposedCheckInAt ?: 0L)}${if (target.proposedCheckOutAt != null) " - Keluar: " + formatTimeOnly(target.proposedCheckOutAt) else ""}\nAlasan: ${target.reason}"
                            isPointCorr -> "Servis ID: #${target.targetRepairId ?: "-"}\nUsulan: ${target.proposedPoints ?: 0} Poin\nAlasan: ${target.reason}"
                            else -> target.reason
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (isLeave) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Izin Tetap Dibayar", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Jika aktif, hari izin tetap dihitung ke gaji pokok.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = paidLeaveToggle,
                                onCheckedChange = { paidLeaveToggle = it },
                                modifier = Modifier.testTag("switch_review_paid_leave")
                            )
                        }
                    } else if (isKasbon) {
                        OutlinedTextField(
                            value = weeklyDeductionStr,
                            onValueChange = { weeklyDeductionStr = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Potongan per Minggu (Rp)") },
                            supportingText = { Text("Default: seluruh nominal (${viewModel.formatCurrency(target.requestedAmount)})") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RadiusMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_review_weekly_deduction")
                        )
                    }
                    OutlinedTextField(
                        value = adminNote,
                        onValueChange = { adminNote = it },
                        label = { Text("Catatan Admin (Opsional)") },
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val res = when {
                                    isLeave -> viewModel.reviewLeaveRequest(target, approved = false, isPaidLeave = false, adminNote = adminNote)
                                    isKasbon -> viewModel.reviewKasbonRequest(target, approved = false, weeklyDeduction = 0.0, adminNote = adminNote)
                                    isAttCorr -> viewModel.reviewAttendanceCorrectionRequest(target, approved = false, adminNote = adminNote)
                                    isPointCorr -> viewModel.reviewPointCorrectionRequest(target, approved = false, adminNote = adminNote)
                                    else -> Result.failure(IllegalArgumentException("Tipe tidak dikenal"))
                                }
                                reviewTarget = null
                                res.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Gagal menolak", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Tolak")
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val res = when {
                                    isLeave -> viewModel.reviewLeaveRequest(target, approved = true, isPaidLeave = paidLeaveToggle, adminNote = adminNote)
                                    isKasbon -> {
                                        val wDed = weeklyDeductionStr.toDoubleOrNull() ?: target.requestedAmount
                                        viewModel.reviewKasbonRequest(target, approved = true, weeklyDeduction = wDed, adminNote = adminNote)
                                    }
                                    isAttCorr -> viewModel.reviewAttendanceCorrectionRequest(target, approved = true, adminNote = adminNote)
                                    isPointCorr -> viewModel.reviewPointCorrectionRequest(target, approved = true, adminNote = adminNote)
                                    else -> Result.failure(IllegalArgumentException("Tipe tidak dikenal"))
                                }
                                reviewTarget = null
                                res.onSuccess {
                                    Toast.makeText(context, "Pengajuan disetujui.", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Gagal menyetujui", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_approve_request")
                    ) {
                        Text("Setujui")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewTarget = null }) { Text("Batal") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Hapus Pengajuan?") },
            text = { Text("Hapus pengajuan ${target.type} dari ${target.technicianName}?") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.deleteEmployeeRequest(target)
                            deleteTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
fun EmployeeTeamAndConfigTab(
    viewModel: AppViewModel,
    technicians: List<Technician>,
    users: List<User>,
    payrollConfig: PayrollConfig,
    onOpenPointCatalog: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pointCatalogs by viewModel.pointCatalogs.collectAsState()
    val activeCatalogCount = remember(pointCatalogs) { pointCatalogs.count { it.aktif } }

    var startHourStr by rememberSaveable { mutableStateOf(payrollConfig.workStartHour.toString()) }
    var startMinStr by rememberSaveable { mutableStateOf(payrollConfig.workStartMinute.toString()) }
    var toleranceStr by rememberSaveable { mutableStateOf(payrollConfig.lateToleranceMinutes.toString()) }
    var pointValueStr by rememberSaveable { mutableStateOf(payrollConfig.pointValue.toLong().toString()) }
    var targetPtsStr by rememberSaveable { mutableStateOf(payrollConfig.targetPoints.toString()) }
    var targetBonusStr by rememberSaveable { mutableStateOf(payrollConfig.targetBonusAmount.toLong().toString()) }
    var autoAttEnabled by rememberSaveable { mutableStateOf(payrollConfig.absensiOtomatisAktif) }
    var shopLat by rememberSaveable { mutableStateOf(payrollConfig.shopLatitude) }
    var shopLng by rememberSaveable { mutableStateOf(payrollConfig.shopLongitude) }
    var radiusStr by rememberSaveable { mutableStateOf(payrollConfig.attendanceRadiusMeters.toString()) }
    var defaultBreakStart by rememberSaveable { mutableStateOf(payrollConfig.defaultBreakStart) }
    var defaultBreakEnd by rememberSaveable { mutableStateOf(payrollConfig.defaultBreakEnd) }
    var defaultWorkEnd by rememberSaveable { mutableStateOf(payrollConfig.defaultWorkEnd) }
    var checkInIntervalStr by rememberSaveable { mutableStateOf(payrollConfig.checkInIntervalMinutes.toString()) }
    var checkOutIntervalStr by rememberSaveable { mutableStateOf(payrollConfig.checkOutIntervalMinutes.toString()) }
    var postVerifyStr by rememberSaveable { mutableStateOf(payrollConfig.postCheckoutVerifyMinutes.toString()) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var hasForegroundLocation by remember {
        mutableStateOf(AutoAttendanceScheduler.hasForegroundLocationPermission(context))
    }
    var hasBackgroundLocation by remember {
        mutableStateOf(AutoAttendanceScheduler.hasBackgroundLocationPermission(context))
    }
    var showBackgroundDisclosureDialog by remember { mutableStateOf(false) }
    var pendingCaptureShopAfterFg by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasForegroundLocation = AutoAttendanceScheduler.hasForegroundLocationPermission(context)
                hasBackgroundLocation = AutoAttendanceScheduler.hasBackgroundLocationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val captureShopLocation: () -> Unit = {
        scope.launch {
            isFetchingLocation = true
            try {
                val fused = LocationServices.getFusedLocationProviderClient(context)
                val cts = CancellationTokenSource()
                val priority = if (AutoAttendanceScheduler.hasFineLocationPermission(context)) {
                    Priority.PRIORITY_HIGH_ACCURACY
                } else {
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY
                }
                @SuppressLint("MissingPermission")
                val loc = fused.getCurrentLocation(priority, cts.token).await()
                cts.cancel()
                if (loc != null) {
                    shopLat = loc.latitude
                    shopLng = loc.longitude
                    Toast.makeText(context, "Lokasi toko berhasil diambil.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Gagal mendapatkan lokasi GPS. Pastikan GPS aktif.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, e.localizedMessage ?: "Gagal mengambil lokasi.", Toast.LENGTH_LONG).show()
            } finally {
                isFetchingLocation = false
            }
        }
    }

    val shopLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val fgGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val bgGranted = AutoAttendanceScheduler.hasBackgroundLocationPermission(context)
        hasForegroundLocation = fgGranted
        hasBackgroundLocation = bgGranted
        val shouldCapture = pendingCaptureShopAfterFg
        pendingCaptureShopAfterFg = false
        if (fgGranted) {
            if (shouldCapture) {
                captureShopLocation()
            } else if (!bgGranted) {
                showBackgroundDisclosureDialog = true
            }
        } else {
            Toast.makeText(context, "Izin lokasi diperlukan untuk mengambil koordinat toko.", Toast.LENGTH_LONG).show()
        }
    }

    val startTwoStepLocationFlow: () -> Unit = {
        if (!hasForegroundLocation) {
            pendingCaptureShopAfterFg = false
            shopLocationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else if (!hasBackgroundLocation) {
            showBackgroundDisclosureDialog = true
        }
    }

    LaunchedEffect(payrollConfig.updatedAt) {
        startHourStr = payrollConfig.workStartHour.toString()
        startMinStr = payrollConfig.workStartMinute.toString()
        toleranceStr = payrollConfig.lateToleranceMinutes.toString()
        pointValueStr = payrollConfig.pointValue.toLong().toString()
        targetPtsStr = payrollConfig.targetPoints.toString()
        targetBonusStr = payrollConfig.targetBonusAmount.toLong().toString()
        autoAttEnabled = payrollConfig.absensiOtomatisAktif
        shopLat = payrollConfig.shopLatitude
        shopLng = payrollConfig.shopLongitude
        radiusStr = payrollConfig.attendanceRadiusMeters.toString()
        defaultBreakStart = payrollConfig.defaultBreakStart
        defaultBreakEnd = payrollConfig.defaultBreakEnd
        defaultWorkEnd = payrollConfig.defaultWorkEnd
        checkInIntervalStr = payrollConfig.checkInIntervalMinutes.toString()
        checkOutIntervalStr = payrollConfig.checkOutIntervalMinutes.toString()
        postVerifyStr = payrollConfig.postCheckoutVerifyMinutes.toString()
    }

    var showTechDialog by remember { mutableStateOf(false) }
    var editTechId by remember { mutableStateOf(0) }
    var techName by remember { mutableStateOf("") }
    var techPhone by remember { mutableStateOf("") }
    var techEmail by remember { mutableStateOf("") }
    var techDailyRate by remember { mutableStateOf("") }
    var techJamMasuk by remember { mutableStateOf("") }
    var techIstirahatMulai by remember { mutableStateOf("") }
    var techIstirahatSelesai by remember { mutableStateOf("") }
    var techJamPulang by remember { mutableStateOf("") }
    var techAvailable by remember { mutableStateOf(true) }
    var showEmailPicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClick = onOpenPointCatalog)
                    .testTag("card_open_point_catalog")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Katalog Poin",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$activeCatalogCount jenis servis aktif • Atur poin standar",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "Kelola ›",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_payroll_config_editor")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Aturan Absensi, Poin & Gaji", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Perubahan aturan berlaku untuk minggu berjalan/berikutnya; slip minggu yang sudah ditutup tidak berubah.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startHourStr,
                            onValueChange = { startHourStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Jam Masuk") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = startMinStr,
                            onValueChange = { startMinStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Menit") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = toleranceStr,
                            onValueChange = { toleranceStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Toleransi (m)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1.2f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pointValueStr,
                            onValueChange = { pointValueStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Nilai/Poin (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = targetPtsStr,
                            onValueChange = { targetPtsStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Target Poin") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(0.9f)
                        )
                        OutlinedTextField(
                            value = targetBonusStr,
                            onValueChange = { targetBonusStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Bonus Target") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1.1f)
                        )
                    }

                    // === Pengaturan Absensi Otomatis Berbasis Lokasi ===
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Absensi Otomatis (Lokasi)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (shopLat != null && shopLng != null) {
                                    "Toko: %.5f, %.5f".format(Locale.US, shopLat, shopLng)
                                } else {
                                    "Lokasi toko belum diatur"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = autoAttEnabled,
                            onCheckedChange = { autoAttEnabled = it },
                            modifier = Modifier.testTag("switch_auto_attendance_enabled")
                        )
                    }

                    if (!hasForegroundLocation || !hasBackgroundLocation) {
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.extendedColors.warningContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("banner_team_bg_location_permission")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Izinkan lokasi sepanjang waktu agar absensi otomatis berjalan.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.extendedColors.onWarningContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = startTwoStepLocationFlow,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_team_setup_bg_location")
                                ) {
                                    Text(if (!hasForegroundLocation) "Langkah 1/2" else "Langkah 2/2")
                                }
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                if (AutoAttendanceScheduler.hasForegroundLocationPermission(context)) {
                                    captureShopLocation()
                                } else {
                                    pendingCaptureShopAfterFg = true
                                    shopLocationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            },
                            enabled = !isFetchingLocation,
                            shape = RadiusMedium,
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_capture_shop_location")
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isFetchingLocation) "Mengambil..." else "Ambil Lokasi Saat Ini",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedTextField(
                            value = radiusStr,
                            onValueChange = { radiusStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Radius (m)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(0.9f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = defaultBreakStart,
                            onValueChange = { defaultBreakStart = it },
                            label = { Text("Istirahat Mulai") },
                            placeholder = { Text("12:00") },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = defaultBreakEnd,
                            onValueChange = { defaultBreakEnd = it },
                            label = { Text("Istirahat Selesai") },
                            placeholder = { Text("13:00") },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = defaultWorkEnd,
                            onValueChange = { defaultWorkEnd = it },
                            label = { Text("Jam Pulang") },
                            placeholder = { Text("17:00") },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = checkInIntervalStr,
                            onValueChange = { checkInIntervalStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Cek Masuk (m)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = checkOutIntervalStr,
                            onValueChange = { checkOutIntervalStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Cek Pulang (m)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = postVerifyStr,
                            onValueChange = { postVerifyStr = it.filter { c -> c.isDigit() } },
                            label = { Text("Batas Verif (m)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Button(
                        onClick = {
                            if (!AutoAttendanceRules.isValidHourMinute(defaultBreakStart) ||
                                !AutoAttendanceRules.isValidHourMinute(defaultBreakEnd) ||
                                !AutoAttendanceRules.isValidHourMinute(defaultWorkEnd)
                            ) {
                                Toast.makeText(context, "Format jam default harus HH:mm (contoh 12:00).", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            scope.launch {
                                val res = viewModel.savePayrollConfig(
                                    workStartHour = startHourStr.toIntOrNull() ?: 9,
                                    workStartMinute = startMinStr.toIntOrNull() ?: 0,
                                    lateToleranceMinutes = toleranceStr.toIntOrNull() ?: 15,
                                    pointValue = pointValueStr.toDoubleOrNull() ?: 2000.0,
                                    targetPoints = targetPtsStr.toIntOrNull() ?: 50,
                                    targetBonusAmount = targetBonusStr.toDoubleOrNull() ?: 50000.0,
                                    pointsLow = payrollConfig.pointsLow,
                                    pointsMedium = payrollConfig.pointsMedium,
                                    pointsHigh = payrollConfig.pointsHigh,
                                    absensiOtomatisAktif = autoAttEnabled,
                                    shopLatitude = shopLat,
                                    shopLongitude = shopLng,
                                    attendanceRadiusMeters = radiusStr.toIntOrNull() ?: 100,
                                    defaultBreakStart = defaultBreakStart.trim().ifBlank { "12:00" },
                                    defaultBreakEnd = defaultBreakEnd.trim().ifBlank { "13:00" },
                                    defaultWorkEnd = defaultWorkEnd.trim().ifBlank { "17:00" },
                                    checkInIntervalMinutes = checkInIntervalStr.toIntOrNull() ?: 5,
                                    checkOutIntervalMinutes = checkOutIntervalStr.toIntOrNull() ?: 10,
                                    postCheckoutVerifyMinutes = postVerifyStr.toIntOrNull() ?: 60,
                                    updateAutoAttendanceFields = true
                                )
                                res.onSuccess {
                                    Toast.makeText(context, "Aturan gaji & absensi disimpan.", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Gagal menyimpan aturan", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_save_payroll_config")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Simpan Aturan Gaji & Poin")
                    }
                }
            }
        }

        item {
            val announcements by viewModel.employeeAnnouncements.collectAsState()
            var showAnnDialog by remember { mutableStateOf(false) }
            var editAnnId by remember { mutableStateOf(0) }
            var annTitle by remember { mutableStateOf("") }
            var annMsg by remember { mutableStateOf("") }
            var annPinned by remember { mutableStateOf(false) }

            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_admin_announcements")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pengumuman Karyawan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                editAnnId = 0
                                annTitle = ""
                                annMsg = ""
                                annPinned = false
                                showAnnDialog = true
                            },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("btn_create_announcement")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Buat")
                        }
                    }

                    if (announcements.isEmpty()) {
                        Text(
                            text = "Belum ada pengumuman untuk karyawan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        announcements.forEach { ann ->
                            Card(
                                shape = RadiusMedium,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (ann.isPinned) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = ann.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (ann.isPinned) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(shape = RadiusSmall, color = MaterialTheme.colorScheme.tertiary) {
                                                    Text(
                                                        text = "PIN",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onTertiary,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(text = ann.message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "Oleh ${ann.createdBy} • ${formatDateTimeShort(ann.createdAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                viewModel.deleteEmployeeAnnouncement(ann)
                                            }
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Hapus pengumuman", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showAnnDialog) {
                AlertDialog(
                    onDismissRequest = { showAnnDialog = false },
                    title = { Text(if (editAnnId == 0) "Buat Pengumuman Baru" else "Edit Pengumuman", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = annTitle,
                                onValueChange = { annTitle = it },
                                label = { Text("Judul Pengumuman") },
                                singleLine = true,
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_announcement_title")
                            )
                            OutlinedTextField(
                                value = annMsg,
                                onValueChange = { annMsg = it },
                                label = { Text("Isi Pesan Pengumuman") },
                                minLines = 3,
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_announcement_message")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Sematkan di Atas (Pin)", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = annPinned,
                                    onCheckedChange = { annPinned = it },
                                    modifier = Modifier.testTag("switch_announcement_pin")
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = viewModel.saveEmployeeAnnouncement(editAnnId, annTitle, annMsg, annPinned)
                                    res.onSuccess {
                                        showAnnDialog = false
                                        Toast.makeText(context, "Pengumuman disimpan.", Toast.LENGTH_SHORT).show()
                                    }.onFailure {
                                        Toast.makeText(context, it.localizedMessage ?: "Gagal", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.testTag("btn_save_announcement")
                        ) {
                            Text("Simpan")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAnnDialog = false }) { Text("Batal") }
                    }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Daftar Teknisi & Tarif Harian",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Button(
                    onClick = {
                        editTechId = 0
                        techName = ""
                        techPhone = ""
                        techEmail = ""
                        techDailyRate = "100000"
                        techJamMasuk = ""
                        techIstirahatMulai = ""
                        techIstirahatSelesai = ""
                        techJamPulang = ""
                        techAvailable = true
                        showTechDialog = true
                    },
                    shape = RadiusMedium,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_add_technician_payroll")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tambah")
                }
            }
        }

        items(technicians, key = { it.id }) { tech ->
            val matchedUser = users.firstOrNull {
                tech.userEmail.isNotBlank() && it.username.trim().equals(tech.userEmail.trim(), ignoreCase = true)
            }
            val techMode = viewModel.payrollModeFor(tech, users)
            val roleLabel = when (techMode) {
                PayrollMode.OWNER -> "Pemilik (gaji tetap)"
                PayrollMode.BASE_ONLY -> "Kasir"
                PayrollMode.FULL -> matchedUser?.role?.takeIf { it.isNotBlank() } ?: "Teknisi"
            }
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tech_payroll_card_${tech.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${tech.name} (ID #${tech.id})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = RadiusSmall,
                                color = when (techMode) {
                                    PayrollMode.OWNER -> MaterialTheme.colorScheme.tertiaryContainer
                                    PayrollMode.BASE_ONLY -> MaterialTheme.colorScheme.secondaryContainer
                                    PayrollMode.FULL -> MaterialTheme.colorScheme.primaryContainer
                                }
                            ) {
                                Text(
                                    text = roleLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = when (techMode) {
                                        PayrollMode.OWNER -> MaterialTheme.colorScheme.onTertiaryContainer
                                        PayrollMode.BASE_ONLY -> MaterialTheme.colorScheme.onSecondaryContainer
                                        PayrollMode.FULL -> MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = when {
                                tech.dailyRate <= 0.0 && techMode == PayrollMode.OWNER ->
                                    "Tarif belum diisi • dibayar 6 hari per minggu"
                                tech.dailyRate <= 0.0 ->
                                    "Tarif belum diisi"
                                techMode == PayrollMode.OWNER ->
                                    "Tarif: ${viewModel.formatCurrency(tech.dailyRate)}/hari • dibayar 6 hari per minggu"
                                else ->
                                    "Tarif: ${viewModel.formatCurrency(tech.dailyRate)}/hari"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (tech.dailyRate <= 0.0) MaterialTheme.extendedColors.warning else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = (if (tech.userEmail.isNotBlank()) "Email: ${tech.userEmail}" else "Email belum ditautkan") +
                                if (tech.phone.isNotBlank()) " • ${tech.phone}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val effSched = AutoAttendanceRules.resolveSchedule(tech, payrollConfig)
                        Text(
                            text = "Jadwal: ${effSched.jamMasuk} • ${effSched.jamIstirahatMulai}-${effSched.jamIstirahatSelesai} • ${effSched.jamPulang}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            editTechId = tech.id
                            techName = tech.name
                            techPhone = tech.phone
                            techEmail = tech.userEmail
                            techDailyRate = if (tech.dailyRate > 0.0) tech.dailyRate.toLong().toString() else ""
                            techJamMasuk = tech.jamMasuk.orEmpty()
                            techIstirahatMulai = tech.jamIstirahatMulai.orEmpty()
                            techIstirahatSelesai = tech.jamIstirahatSelesai.orEmpty()
                            techJamPulang = tech.jamPulang.orEmpty()
                            techAvailable = tech.isAvailable
                            showTechDialog = true
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Ubah ${tech.name}", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    if (showTechDialog) {
        AlertDialog(
            onDismissRequest = { showTechDialog = false },
            title = { Text(if (editTechId == 0) "Tambah Teknisi / Karyawan" else "Edit Teknisi (ID #$editTechId)", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = techName,
                        onValueChange = { techName = it },
                        label = { Text("Nama Teknisi / Karyawan") },
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val dialogMatchedUser = users.firstOrNull {
                        techEmail.isNotBlank() && it.username.trim().equals(techEmail.trim(), ignoreCase = true)
                    }
                    val isDialogOwner = dialogMatchedUser?.role?.trim().equals("Admin", ignoreCase = true)
                    OutlinedTextField(
                        value = techDailyRate,
                        onValueChange = { techDailyRate = it.filter { c -> c.isDigit() } },
                        label = { Text("Tarif Gaji Harian (Rp)") },
                        supportingText = if (isDialogOwner) {
                            { Text("Pemilik (gaji tetap): dibayar 6 hari per minggu") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_tech_daily_rate")
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = techEmail,
                            onValueChange = { techEmail = it.trim().lowercase(Locale.ROOT) },
                            label = { Text("Email Login Akun (Untuk Absen & Slip)") },
                            trailingIcon = {
                                if (users.isNotEmpty()) {
                                    TextButton(onClick = { showEmailPicker = true }) {
                                        Text("Pilih")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        DropdownMenu(expanded = showEmailPicker, onDismissRequest = { showEmailPicker = false }) {
                            users.forEach { u ->
                                val uRoleDisplay = if (u.role.equals("Admin", ignoreCase = true)) "Pemilik (gaji tetap)" else u.role
                                DropdownMenuItem(
                                    text = { Text("${u.name} (${u.username}) • $uRoleDisplay", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        techEmail = u.username.trim().lowercase(Locale.ROOT)
                                        if (techName.isBlank()) techName = u.name
                                        showEmailPicker = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = techPhone,
                        onValueChange = { techPhone = it },
                        label = { Text("No. HP / WhatsApp") },
                        singleLine = true,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Jadwal Kerja (opsional, kosong = ikut pengaturan umum)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = techJamMasuk,
                            onValueChange = { techJamMasuk = it },
                            label = { Text("Masuk") },
                            placeholder = { Text(AutoAttendanceRules.formatHourMinute(payrollConfig.workStartHour, payrollConfig.workStartMinute)) },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = techJamPulang,
                            onValueChange = { techJamPulang = it },
                            label = { Text("Pulang") },
                            placeholder = { Text(payrollConfig.defaultWorkEnd) },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = techIstirahatMulai,
                            onValueChange = { techIstirahatMulai = it },
                            label = { Text("Istirahat Mulai") },
                            placeholder = { Text(payrollConfig.defaultBreakStart) },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = techIstirahatSelesai,
                            onValueChange = { techIstirahatSelesai = it },
                            label = { Text("Istirahat Selesai") },
                            placeholder = { Text(payrollConfig.defaultBreakEnd) },
                            singleLine = true,
                            shape = RadiusMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Status Tersedia untuk Servis", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = techAvailable, onCheckedChange = { techAvailable = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (techName.isBlank()) {
                            Toast.makeText(context, "Nama teknisi wajib diisi", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (!AutoAttendanceRules.isValidHourMinute(techJamMasuk) ||
                            !AutoAttendanceRules.isValidHourMinute(techIstirahatMulai) ||
                            !AutoAttendanceRules.isValidHourMinute(techIstirahatSelesai) ||
                            !AutoAttendanceRules.isValidHourMinute(techJamPulang)
                        ) {
                            Toast.makeText(context, "Format jadwal harus HH:mm atau dikosongkan.", Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        viewModel.saveTechnician(
                            id = editTechId,
                            name = techName.trim(),
                            phone = techPhone.trim(),
                            isAvailable = techAvailable,
                            userEmail = techEmail.trim().lowercase(Locale.ROOT),
                            dailyRate = techDailyRate.toDoubleOrNull() ?: 0.0,
                            jamMasuk = techJamMasuk.trim().takeIf { it.isNotBlank() },
                            jamIstirahatMulai = techIstirahatMulai.trim().takeIf { it.isNotBlank() },
                            jamIstirahatSelesai = techIstirahatSelesai.trim().takeIf { it.isNotBlank() },
                            jamPulang = techJamPulang.trim().takeIf { it.isNotBlank() },
                            updateScheduleFields = true
                        )
                        showTechDialog = false
                        Toast.makeText(context, "Data teknisi disimpan.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("btn_save_technician_payroll")
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTechDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showBackgroundDisclosureDialog) {
        BackgroundLocationDisclosureDialog(
            onOpenSettings = {
                showBackgroundDisclosureDialog = false
                AutoAttendanceScheduler.openAppPermissionSettings(context)
            },
            onDismiss = { showBackgroundDisclosureDialog = false }
        )
    }
}

@Composable
internal fun DatePickField(
    label: String,
    value: String,
    onPick: (String) -> Unit,
    onTextChange: (String) -> Unit
) {
    val context = LocalContext.current
    val cal = remember { Calendar.getInstance() }
    val picker = DatePickerDialog(
        context,
        { _, y, m, d ->
            val formatted = "%04d-%02d-%02d".format(Locale.US, y, m + 1, d)
            onPick(formatted)
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    )
    OutlinedTextField(
        value = value,
        onValueChange = onTextChange,
        label = { Text(label) },
        trailingIcon = {
            IconButton(onClick = { picker.show() }) {
                Icon(Icons.Default.CalendarToday, contentDescription = "Pilih tanggal")
            }
        },
        singleLine = true,
        shape = RadiusMedium,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun RequestStatusChip(status: String) {
    val (bg, fg) = when (status) {
        EmployeePayrollCalculator.REQUEST_STATUS_APPROVED ->
            MaterialTheme.extendedColors.successContainer to MaterialTheme.extendedColors.onSuccessContainer
        EmployeePayrollCalculator.REQUEST_STATUS_PAID_OFF ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        EmployeePayrollCalculator.REQUEST_STATUS_REJECTED ->
            MaterialTheme.extendedColors.errorContainer to MaterialTheme.extendedColors.onErrorContainer
        else ->
            MaterialTheme.extendedColors.warningContainer to MaterialTheme.extendedColors.onWarningContainer
    }
    Surface(shape = RadiusSmall, color = bg) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

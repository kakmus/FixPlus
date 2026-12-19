package com.example.ui.feature.employee

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EmployeeAttendance
import com.example.data.EmployeeRequest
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
import com.example.util.AutoAttendancePreferences
import com.example.util.AutoAttendanceScheduler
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

    val effectiveSchedule = remember(activeTargetTech, payrollConfig) {
        AutoAttendanceRules.resolveSchedule(activeTargetTech, payrollConfig)
    }

    val techIdForAuto = myTech?.id ?: -1
    var hasForegroundLocation by remember {
        mutableStateOf(AutoAttendanceScheduler.hasForegroundLocationPermission(context))
    }
    var hasBackgroundLocation by remember {
        mutableStateOf(AutoAttendanceScheduler.hasBackgroundLocationPermission(context))
    }
    var isIgnoringBatteryOpt by remember {
        mutableStateOf(AutoAttendanceScheduler.isIgnoringBatteryOptimizations(context))
    }
    var autoEnabledForMe by remember(techIdForAuto) {
        mutableStateOf(
            techIdForAuto > 0 &&
                AutoAttendancePreferences.hasConsent(context, techIdForAuto) &&
                AutoAttendancePreferences.isEnabledForTechnician(context, techIdForAuto)
        )
    }
    var showAutoConsentDialog by remember { mutableStateOf(false) }
    var showBackgroundDisclosureDialog by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasForegroundLocation = AutoAttendanceScheduler.hasForegroundLocationPermission(context)
                hasBackgroundLocation = AutoAttendanceScheduler.hasBackgroundLocationPermission(context)
                isIgnoringBatteryOpt = AutoAttendanceScheduler.isIgnoringBatteryOptimizations(context)
                if (hasForegroundLocation && hasBackgroundLocation && techIdForAuto > 0 && autoEnabledForMe) {
                    AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val fgGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val bgGranted = AutoAttendanceScheduler.hasBackgroundLocationPermission(context)
        hasForegroundLocation = fgGranted
        hasBackgroundLocation = bgGranted
        isIgnoringBatteryOpt = AutoAttendanceScheduler.isIgnoringBatteryOptimizations(context)
        when {
            fgGranted && !bgGranted -> {
                showBackgroundDisclosureDialog = true
            }
            fgGranted && bgGranted && techIdForAuto > 0 && autoEnabledForMe -> {
                AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(context)
                Toast.makeText(context, "Absensi otomatis berbasis lokasi aktif.", Toast.LENGTH_SHORT).show()
            }
            !fgGranted -> {
                Toast.makeText(context, "Izin lokasi ditolak. Gunakan absen manual.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val startTwoStepLocationFlow: () -> Unit = {
        if (!hasForegroundLocation) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else if (!hasBackgroundLocation) {
            showBackgroundDisclosureDialog = true
        }
    }

    val isLateRunningToday = remember(techIdForAuto, todayKey, attendances) {
        techIdForAuto > 0 && AutoAttendancePreferences.isLateRunningToday(context, techIdForAuto, todayKey)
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
                                text = "${formatDateKeyDisplay(todayKey)} • ${effectiveSchedule.jamMasuk}–${effectiveSchedule.jamPulang} (+${effectiveSchedule.lateToleranceMinutes}m)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (myTodayAttendance != null) {
                            val badge = attendanceStatusBadge(myTodayAttendance.status, myTodayAttendance.isLate, myTodayAttendance.lateMinutes)
                            Surface(
                                shape = RadiusSmall,
                                color = badge.containerColor
                            ) {
                                Text(
                                    text = badge.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badge.contentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                        } else if (isLateRunningToday) {
                            Surface(
                                shape = RadiusSmall,
                                color = MaterialTheme.extendedColors.warningContainer
                            ) {
                                Text(
                                    text = AutoAttendanceRules.STATUS_LATE_RUNNING,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.extendedColors.onWarningContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Banner izin lokasi latar belakang belum diberikan (fallback ke absen manual)
                    if (payrollConfig.absensiOtomatisAktif && (!hasForegroundLocation || !hasBackgroundLocation)) {
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.extendedColors.warningContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("banner_location_permission_denied")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = "Izin lokasi sepanjang waktu diperlukan",
                                    tint = MaterialTheme.extendedColors.onWarningContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Izinkan lokasi sepanjang waktu agar absensi otomatis berjalan. Untuk sementara gunakan absen manual.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.extendedColors.onWarningContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = startTwoStepLocationFlow,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Atur")
                                }
                            }
                        }
                    }

                    // Saklar Absensi Otomatis untuk teknisi login
                    if (payrollConfig.absensiOtomatisAktif && techIdForAuto > 0) {
                        val shopReady = payrollConfig.shopLatitude != null && payrollConfig.shopLongitude != null
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Absensi Otomatis (Lokasi)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (!shopReady) {
                                            "Menunggu Admin mengatur koordinat toko"
                                        } else {
                                            "Radius ${payrollConfig.attendanceRadiusMeters} m • Istirahat ${effectiveSchedule.jamIstirahatMulai}–${effectiveSchedule.jamIstirahatSelesai}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = autoEnabledForMe && shopReady,
                                    enabled = shopReady,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            if (!AutoAttendancePreferences.hasConsent(context, techIdForAuto)) {
                                                showAutoConsentDialog = true
                                            } else {
                                                AutoAttendancePreferences.setConsentAndEnabled(context, techIdForAuto, true, true)
                                                autoEnabledForMe = true
                                                if (!hasForegroundLocation || !hasBackgroundLocation) {
                                                    startTwoStepLocationFlow()
                                                } else {
                                                    AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(context)
                                                }
                                            }
                                        } else {
                                            AutoAttendancePreferences.setConsentAndEnabled(
                                                context,
                                                techIdForAuto,
                                                AutoAttendancePreferences.hasConsent(context, techIdForAuto),
                                                false
                                            )
                                            autoEnabledForMe = false
                                            AutoAttendanceScheduler.cancelAll(context)
                                        }
                                    },
                                    modifier = Modifier.testTag("switch_tech_auto_attendance")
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

                    // Status Auto Hari Ini (jam masuk terdeteksi, jadwal pulang teknisi, status izin lokasi)
                    val permissionStatusText = when {
                        hasForegroundLocation && hasBackgroundLocation -> "Sepanjang waktu"
                        hasForegroundLocation -> "Saat aplikasi dipakai"
                        else -> "Belum diizinkan"
                    }
                    val permissionStatusColor = when {
                        hasForegroundLocation && hasBackgroundLocation -> MaterialTheme.colorScheme.primary
                        hasForegroundLocation -> MaterialTheme.extendedColors.warning
                        else -> MaterialTheme.colorScheme.error
                    }
                    val autoCheckInStatusText = when {
                        myTodayAttendance != null && myTodayAttendance.sumber.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true) ->
                            "Terdeteksi pukul ${formatTimeOnly(myTodayAttendance.checkInAt)}"
                        myTodayAttendance != null ->
                            "Absen manual pukul ${formatTimeOnly(myTodayAttendance.checkInAt)}"
                        isLateRunningToday ->
                            AutoAttendanceRules.STATUS_LATE_RUNNING
                        else ->
                            "Belum terdeteksi"
                    }
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_auto_status_today")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Status Auto Hari Ini",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Masuk otomatis",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = autoCheckInStatusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        isLateRunningToday && myTodayAttendance == null -> MaterialTheme.extendedColors.warning
                                        myTodayAttendance != null -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Jadwal pulang",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = effectiveSchedule.jamPulang,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Izin lokasi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = permissionStatusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = permissionStatusColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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

        // Kartu diagnosa izin absensi otomatis (lokasi, latar belakang, penghemat baterai)
        item {
            AutoAttendancePermissionDiagnosticsCard(
                hasForegroundLocation = hasForegroundLocation,
                hasBackgroundLocation = hasBackgroundLocation,
                isIgnoringBatteryOptimizations = isIgnoringBatteryOpt,
                onRequestLocationPermission = startTwoStepLocationFlow
            )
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
                val badge = attendanceStatusBadge(att.status, att.isLate, att.lateMinutes)
                val sourceText = if (att.sumber.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true)) "AUTO" else "MANUAL"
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${att.technicianName} • ${formatDateKeyDisplay(att.dateKey)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RadiusSmall,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = sourceText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        maxLines = 1
                                    )
                                }
                            }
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
                                color = badge.containerColor
                            ) {
                                Text(
                                    text = badge.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badge.contentColor,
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

    if (showAutoConsentDialog && techIdForAuto > 0) {
        AlertDialog(
            onDismissRequest = { showAutoConsentDialog = false },
            title = { Text("Aktifkan Absensi Otomatis?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Lokasi hanya dicek tiga kali sehari pada jam masuk, istirahat, dan pulang.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAutoConsentDialog = false
                        AutoAttendancePreferences.setConsentAndEnabled(context, techIdForAuto, true, true)
                        autoEnabledForMe = true
                        if (!hasForegroundLocation || !hasBackgroundLocation) {
                            startTwoStepLocationFlow()
                        } else {
                            AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(context)
                            Toast.makeText(context, "Absensi otomatis berbasis lokasi aktif.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.testTag("btn_confirm_auto_attendance_consent")
                ) {
                    Text("Setuju & Aktifkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutoConsentDialog = false }) {
                    Text("Batal")
                }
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

internal data class AttendanceBadgeStyle(
    val label: String,
    val containerColor: androidx.compose.ui.graphics.Color,
    val contentColor: androidx.compose.ui.graphics.Color
)

@Composable
internal fun attendanceStatusBadge(
    status: String,
    isLate: Boolean,
    lateMinutes: Int
): AttendanceBadgeStyle {
    return when {
        status.equals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = "PERLU VERIFIKASI",
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = "PULANG AWAL",
                containerColor = MaterialTheme.extendedColors.warningContainer,
                contentColor = MaterialTheme.extendedColors.onWarningContainer
            )
        isLate || status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true) ->
            AttendanceBadgeStyle(
                label = "TERLAMBAT ${lateMinutes}m",
                containerColor = MaterialTheme.extendedColors.warningContainer,
                contentColor = MaterialTheme.extendedColors.onWarningContainer
            )
        else ->
            AttendanceBadgeStyle(
                label = status.ifBlank { "HADIR" },
                containerColor = MaterialTheme.extendedColors.successContainer,
                contentColor = MaterialTheme.extendedColors.onSuccessContainer
            )
    }
}

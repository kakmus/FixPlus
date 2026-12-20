package com.example.ui.feature.employee

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.EmployeeAnnouncement
import com.example.data.EmployeeAttendance
import com.example.data.EmployeeRequest
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.ui.AppViewModel
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import com.example.util.AutoAttendanceScheduler
import kotlinx.coroutines.launch
import java.util.Calendar

internal enum class TechnicianDestination {
    DASHBOARD,
    ATTENDANCE_HISTORY,
    WEEKLY_PAYROLL,
    ALL_JOBS,
    ALL_REQUESTS,
    PAYROLL_SLIPS
}

@Composable
internal fun EmployeeTechnicianDashboard(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    users: List<User>,
    technicians: List<Technician>,
    repairs: List<RepairRecord>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    announcements: List<EmployeeAnnouncement>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    payrollConfig: PayrollConfig,
    pointAdjustments: List<PointAdjustment>,
    isBaseOnly: Boolean,
    activeDestination: TechnicianDestination,
    onNavigate: (TechnicianDestination) -> Unit,
    dashboardListState: LazyListState
) {
    val backToDashboard = { onNavigate(TechnicianDestination.DASHBOARD) }

    when (activeDestination) {
        TechnicianDestination.DASHBOARD -> {
            TechnicianDashboardHome(
                viewModel = viewModel,
                currentUser = currentUser,
                myTech = myTech,
                users = users,
                repairs = repairs,
                attendances = attendances,
                requests = requests,
                announcements = announcements,
                weeklyPayrolls = weeklyPayrolls,
                payrollConfig = payrollConfig,
                pointAdjustments = pointAdjustments,
                isBaseOnly = isBaseOnly,
                listState = dashboardListState,
                onNavigate = onNavigate
            )
        }

        TechnicianDestination.ATTENDANCE_HISTORY -> {
            AttendanceHistorySubScreen(
                currentUser = currentUser,
                myTech = myTech,
                attendances = attendances,
                requests = requests,
                onBack = backToDashboard
            )
        }

        TechnicianDestination.WEEKLY_PAYROLL -> {
            WeeklyPayrollDetailSubScreen(
                viewModel = viewModel,
                currentUser = currentUser,
                myTech = myTech,
                users = users,
                technicians = technicians,
                attendances = attendances,
                requests = requests,
                repairs = repairs,
                weeklyPayrolls = weeklyPayrolls,
                pointAdjustments = pointAdjustments,
                payrollConfig = payrollConfig,
                onBack = backToDashboard
            )
        }

        TechnicianDestination.ALL_JOBS -> {
            TechnicianSubScreenScaffold(
                title = "Pekerjaan & Poin",
                onBack = backToDashboard
            ) {
                EmployeeJobsTab(
                    currentUser = currentUser,
                    myTech = myTech,
                    repairs = repairs,
                    payrollConfig = payrollConfig,
                    pointAdjustments = pointAdjustments
                )
            }
        }

        TechnicianDestination.ALL_REQUESTS -> {
            TechnicianSubScreenScaffold(
                title = "Pengajuan Saya",
                onBack = backToDashboard
            ) {
                EmployeeRequestsTab(
                    viewModel = viewModel,
                    currentUser = currentUser,
                    myTech = myTech,
                    requests = requests,
                    isAdmin = false,
                    isBaseOnly = isBaseOnly
                )
            }
        }

        TechnicianDestination.PAYROLL_SLIPS -> {
            PayrollSlipsHistorySubScreen(
                viewModel = viewModel,
                currentUser = currentUser,
                myTech = myTech,
                users = users,
                technicians = technicians,
                weeklyPayrolls = weeklyPayrolls,
                pointAdjustments = pointAdjustments,
                onBack = backToDashboard
            )
        }
    }
}

@Composable
internal fun DashboardHeaderLink(
    text: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TechnicianDashboardHome(
    viewModel: AppViewModel,
    currentUser: User,
    myTech: Technician?,
    users: List<User>,
    repairs: List<RepairRecord>,
    attendances: List<EmployeeAttendance>,
    requests: List<EmployeeRequest>,
    announcements: List<EmployeeAnnouncement>,
    weeklyPayrolls: List<WeeklyPayrollRecord>,
    payrollConfig: PayrollConfig,
    pointAdjustments: List<PointAdjustment>,
    isBaseOnly: Boolean,
    listState: LazyListState,
    onNavigate: (TechnicianDestination) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasFgLocation by remember {
        mutableStateOf(AutoAttendanceScheduler.hasForegroundLocationPermission(context))
    }
    var hasBgLocation by remember {
        mutableStateOf(AutoAttendanceScheduler.hasBackgroundLocationPermission(context))
    }
    var showBgDisclosure by remember { mutableStateOf(false) }
    var showManualSheet by remember { mutableStateOf(false) }
    var showRequestSheet by remember { mutableStateOf(false) }

    val refreshPermissions: () -> Unit = {
        hasFgLocation = AutoAttendanceScheduler.hasForegroundLocationPermission(context)
        hasBgLocation = AutoAttendanceScheduler.hasBackgroundLocationPermission(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
                if (AutoAttendanceScheduler.hasLocationPermission(context)) {
                    AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissions()
        if (hasFgLocation && !hasBgLocation) {
            showBgDisclosure = true
        } else if (hasFgLocation && hasBgLocation) {
            AutoAttendanceScheduler.rescheduleForActiveTechnicianAsync(context)
            Toast.makeText(context, "Izin lokasi aktif untuk absensi otomatis.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Izin lokasi ditolak. Gunakan absen manual.", Toast.LENGTH_LONG).show()
        }
    }

    val requestLocationFlow: () -> Unit = {
        refreshPermissions()
        if (!hasFgLocation) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else if (!hasBgLocation) {
            showBgDisclosure = true
        }
    }

    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }
    val currentWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }
    val schedule = remember(myTech, payrollConfig) {
        AutoAttendanceRules.resolveSchedule(myTech, payrollConfig)
    }

    val todayAttendance = remember(attendances, todayKey, myTech, currentUser) {
        attendances.firstOrNull { att ->
            att.dateKey == todayKey && (
                (myTech != null && att.technicianId == myTech.id) ||
                    att.userEmail.equals(currentUser.username, ignoreCase = true)
                )
        }
    }

    val weeklyPayrollData = remember(
        currentUser, myTech, users, attendances, requests, repairs,
        weeklyPayrolls, pointAdjustments, payrollConfig, currentWeek
    ) {
        computeEmployeeWeeklyPayrollData(
            viewModel = viewModel,
            currentUser = currentUser,
            myTech = myTech,
            users = users,
            attendances = attendances,
            requests = requests,
            repairs = repairs,
            weeklyPayrolls = weeklyPayrolls,
            pointAdjustments = pointAdjustments,
            payrollConfig = payrollConfig,
            weekBounds = currentWeek
        )
    }

    val recentJobs = remember(repairs, myTech, currentUser) {
        repairs.filter { r ->
            (myTech != null && r.technicianId == myTech.id) ||
                (r.technicianId == null && (
                    r.technicianName?.trim().equals(currentUser.name.trim(), ignoreCase = true) ||
                        (myTech != null && r.technicianName?.trim().equals(myTech.name.trim(), ignoreCase = true))
                    ))
        }.sortedByDescending { it.pointsAwardedAt ?: it.completedAt ?: it.updatedAt }
            .take(3)
    }

    val recentRequests = remember(requests, myTech, currentUser) {
        requests.filter {
            (myTech != null && it.technicianId == myTech.id) ||
                it.userEmail.equals(currentUser.username, ignoreCase = true)
        }.sortedByDescending { it.createdAt }
            .take(3)
    }

    val latestSlip = weeklyPayrollData.allSlips.firstOrNull()

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("technician_dashboard_list"),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // a. EmployeeAnnouncementBanner (tetap)
        if (announcements.isNotEmpty()) {
            item(key = "card_announcements") {
                EmployeeAnnouncementBanner(announcements = announcements)
            }
        } else {
            item(key = "top_spacer") {
                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        // b. Kartu "Absensi hari ini"
        item(key = "card_today_attendance") {
            TodayAttendanceDashboardCard(
                todayAttendance = todayAttendance,
                scheduleJamMasuk = schedule.jamMasuk,
                scheduleIstirahat = "${schedule.jamIstirahatMulai}–${schedule.jamIstirahatSelesai}",
                schedulePulang = schedule.jamPulang,
                showLocationBanner = payrollConfig.absensiOtomatisAktif && (!hasFgLocation || !hasBgLocation),
                onRequestLocation = requestLocationFlow,
                onOpenHistory = { onNavigate(TechnicianDestination.ATTENDANCE_HISTORY) },
                onOpenManualSheet = { showManualSheet = true },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // c. Kartu "Pendapatan minggu ini"
        item(key = "card_weekly_earnings") {
            WeeklyEarningsDashboardCard(
                totalAmountText = viewModel.formatCurrency(weeklyPayrollData.displayTotal),
                presentDays = weeklyPayrollData.displayPresent,
                totalPoints = weeklyPayrollData.displayPoints,
                isBaseOnly = isBaseOnly,
                onOpenDetail = { onNavigate(TechnicianDestination.WEEKLY_PAYROLL) },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // d. Kartu "Pekerjaan dan poin" (disembunyikan untuk BASE_ONLY)
        if (!isBaseOnly) {
            item(key = "card_jobs_and_points") {
                JobsAndPointsDashboardCard(
                    recentJobs = recentJobs,
                    pointAdjustments = pointAdjustments,
                    payrollConfig = payrollConfig,
                    onSeeAll = { onNavigate(TechnicianDestination.ALL_JOBS) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // e. Kartu "Pengajuan saya"
        item(key = "card_my_requests") {
            MyRequestsDashboardCard(
                recentRequests = recentRequests,
                formatCurrency = viewModel::formatCurrency,
                onOpenSubmitSheet = { showRequestSheet = true },
                onSeeAll = { onNavigate(TechnicianDestination.ALL_REQUESTS) },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // f. Kartu "Slip gaji"
        item(key = "card_payroll_slips") {
            PayrollSlipDashboardCard(
                latestSlip = latestSlip,
                formatCurrency = viewModel::formatCurrency,
                onSeeAll = { onNavigate(TechnicianDestination.PAYROLL_SLIPS) },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }

    if (showManualSheet) {
        ManualAttendanceBottomSheet(
            viewModel = viewModel,
            todayAttendance = todayAttendance,
            onDismiss = { showManualSheet = false }
        )
    }

    if (showRequestSheet) {
        SubmitRequestBottomSheet(
            viewModel = viewModel,
            isBaseOnly = isBaseOnly,
            onDismiss = { showRequestSheet = false }
        )
    }

    if (showBgDisclosure) {
        BackgroundLocationDisclosureDialog(
            onOpenSettings = {
                showBgDisclosure = false
                AutoAttendanceScheduler.openAppPermissionSettings(context)
            },
            onDismiss = { showBgDisclosure = false }
        )
    }
}

@Composable
private fun TodayAttendanceDashboardCard(
    todayAttendance: EmployeeAttendance?,
    scheduleJamMasuk: String,
    scheduleIstirahat: String,
    schedulePulang: String,
    showLocationBanner: Boolean,
    onRequestLocation: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenManualSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_dashboard_attendance")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Absensi hari ini",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DashboardHeaderLink(
                    text = "Riwayat ›",
                    onClick = onOpenHistory,
                    testTag = "btn_dashboard_attendance_history"
                )
            }

            if (todayAttendance != null) {
                val badge = attendanceStatusBadge(
                    status = todayAttendance.status,
                    isLate = todayAttendance.isLate,
                    lateMinutes = todayAttendance.lateMinutes
                )
                val isAuto = todayAttendance.sumber.equals(AutoAttendanceRules.SOURCE_AUTO, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RadiusSmall, color = badge.containerColor) {
                        Text(
                            text = badge.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badge.contentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                    Surface(
                        shape = RadiusSmall,
                        color = if (isAuto) {
                            MaterialTheme.extendedColors.infoContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        Text(
                            text = if (isAuto) "Auto" else "Manual",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isAuto) {
                                MaterialTheme.extendedColors.onInfoContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Masuk",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatTimeOnly(todayAttendance.checkInAt),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pulang",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = todayAttendance.checkOutAt?.let { formatTimeOnly(it) } ?: "—",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Text(
                    text = "Belum ada absen hari ini",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RadiusMedium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Masuk $scheduleJamMasuk • Istirahat $scheduleIstirahat • Pulang $schedulePulang",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (showLocationBanner) {
                Surface(
                    shape = RadiusMedium,
                    color = MaterialTheme.extendedColors.warningContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onRequestLocation)
                        .testTag("banner_dashboard_location_permission")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOff,
                            contentDescription = null,
                            tint = MaterialTheme.extendedColors.onWarningContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Izinkan lokasi sepanjang waktu agar absensi otomatis berjalan.",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.extendedColors.onWarningContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Atur",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.extendedColors.onWarningContainer,
                            maxLines = 1
                        )
                    }
                }
            }

            Button(
                onClick = onOpenManualSheet,
                shape = RadiusMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_dashboard_manual_attendance")
            ) {
                Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Absen manual",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WeeklyEarningsDashboardCard(
    totalAmountText: String,
    presentDays: Int,
    totalPoints: Int,
    isBaseOnly: Boolean,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_dashboard_earnings")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pendapatan minggu ini",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DashboardHeaderLink(
                    text = "Detail ›",
                    onClick = onOpenDetail,
                    testTag = "btn_dashboard_earnings_detail"
                )
            }

            Text(
                text = totalAmountText,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (isBaseOnly) {
                    "$presentDays hari hadir"
                } else {
                    "$presentDays hari hadir • $totalPoints pt"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun JobsAndPointsDashboardCard(
    recentJobs: List<RepairRecord>,
    pointAdjustments: List<PointAdjustment>,
    payrollConfig: PayrollConfig,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_dashboard_jobs")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pekerjaan dan poin",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DashboardHeaderLink(
                    text = "Lihat semua",
                    onClick = onSeeAll,
                    testTag = "btn_dashboard_jobs_all"
                )
            }

            if (recentJobs.isEmpty()) {
                Text(
                    text = "Belum ada pekerjaan tercatat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                recentJobs.forEachIndexed { idx, repair ->
                    val isCompleted = EmployeePayrollCalculator.isCompletedStatus(repair.status)
                    val hasAdj = pointAdjustments.any { it.repairId == repair.id }
                    val pts = EmployeePayrollCalculator.calculateEffectiveServicePoints(repair, pointAdjustments, payrollConfig)
                    val isWaitingAdminPoints = !repair.isWarrantyClaim && pts == 0
                    val typeLabel = if (repair.isWarrantyClaim) "Garansi" else repair.difficulty
                    val ptsText = when {
                        repair.isWarrantyClaim && !hasAdj -> "0 pt"
                        isWaitingAdminPoints -> "0"
                        isCompleted -> "+$pts pt"
                        else -> "Est. +$pts pt"
                    }
                    val subtitleText = if (isWaitingAdminPoints) {
                        "${repair.customerName} • $typeLabel • 0 · Menunggu poin dari Admin"
                    } else {
                        "${repair.customerName} • $typeLabel"
                    }
                    val neutralBadge = (repair.isWarrantyClaim && !hasAdj) || isWaitingAdminPoints
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = repair.deviceModel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RadiusSmall,
                            color = if (neutralBadge) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.extendedColors.successContainer
                            }
                        ) {
                            Text(
                                text = ptsText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (neutralBadge) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.extendedColors.onSuccessContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                maxLines = 1
                            )
                        }
                    }
                    if (idx < recentJobs.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun MyRequestsDashboardCard(
    recentRequests: List<EmployeeRequest>,
    formatCurrency: (Double) -> String,
    onOpenSubmitSheet: () -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_dashboard_requests")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pengajuan saya",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DashboardHeaderLink(
                    text = "Lihat semua",
                    onClick = onSeeAll,
                    testTag = "btn_dashboard_requests_all"
                )
            }

            OutlinedButton(
                onClick = onOpenSubmitSheet,
                shape = RadiusMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_dashboard_submit_request")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Ajukan", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            if (recentRequests.isEmpty()) {
                Text(
                    text = "Belum ada pengajuan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                recentRequests.forEachIndexed { idx, req ->
                    val title = when (req.type) {
                        EmployeePayrollCalculator.REQUEST_TYPE_LEAVE ->
                            req.subType.ifBlank { "Izin" }
                        EmployeePayrollCalculator.REQUEST_TYPE_KASBON ->
                            "Kasbon ${formatCurrency(req.requestedAmount)}"
                        EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION ->
                            "Koreksi Absen"
                        EmployeePayrollCalculator.REQUEST_TYPE_POINT_CORRECTION ->
                            "Koreksi Poin"
                        else -> req.type
                    }
                    val subtitle = when (req.type) {
                        EmployeePayrollCalculator.REQUEST_TYPE_LEAVE ->
                            if (req.startDateKey == req.endDateKey) req.startDateKey else "${req.startDateKey} s/d ${req.endDateKey}"
                        EmployeePayrollCalculator.REQUEST_TYPE_ATTENDANCE_CORRECTION ->
                            req.targetDateKey.ifBlank { formatDateTimeShort(req.createdAt) }
                        else -> req.reason.ifBlank { formatDateTimeShort(req.createdAt) }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        RequestStatusChip(req.status)
                    }
                    if (idx < recentRequests.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun PayrollSlipDashboardCard(
    latestSlip: WeeklyPayrollRecord?,
    formatCurrency: (Double) -> String,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_dashboard_slips")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Slip gaji",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DashboardHeaderLink(
                    text = "Lihat semua",
                    onClick = onSeeAll,
                    testTag = "btn_dashboard_slips_all"
                )
            }

            if (latestSlip == null) {
                Text(
                    text = "Belum ada slip gaji yang ditutup oleh Admin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Minggu ${latestSlip.weekCode}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatCurrency(latestSlip.totalPay),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    PayrollStatusBadge(latestSlip.status)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualAttendanceBottomSheet(
    viewModel: AppViewModel,
    todayAttendance: EmployeeAttendance?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by rememberSaveable { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Absen Manual",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = when {
                    todayAttendance == null -> "Belum tercatat masuk hari ini."
                    todayAttendance.checkOutAt == null -> "Sudah masuk pukul ${formatTimeOnly(todayAttendance.checkInAt)}."
                    else -> "Sudah absen masuk ${formatTimeOnly(todayAttendance.checkInAt)} & pulang ${formatTimeOnly(todayAttendance.checkOutAt)}."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Catatan (opsional)") },
                singleLine = true,
                shape = RadiusMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_dashboard_manual_note")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (isSubmitting) return@Button
                        isSubmitting = true
                        scope.launch {
                            val res = viewModel.checkInToday(notes, targetTechnicianId = null)
                            isSubmitting = false
                            res.onSuccess {
                                Toast.makeText(context, "Absen masuk tersimpan.", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }.onFailure { err ->
                                Toast.makeText(context, err.localizedMessage ?: "Gagal absen masuk", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = !isSubmitting && todayAttendance == null,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_sheet_check_in")
                ) {
                    Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Masuk", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        if (isSubmitting) return@OutlinedButton
                        isSubmitting = true
                        scope.launch {
                            val res = viewModel.checkOutToday(notes, targetTechnicianId = null)
                            isSubmitting = false
                            res.onSuccess {
                                Toast.makeText(context, "Absen pulang tersimpan.", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }.onFailure { err ->
                                Toast.makeText(context, err.localizedMessage ?: "Gagal absen pulang", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = !isSubmitting && todayAttendance != null && todayAttendance.checkOutAt == null,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_sheet_check_out")
                ) {
                    Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pulang", maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubmitRequestBottomSheet(
    viewModel: AppViewModel,
    isBaseOnly: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val todayKey = remember { EmployeePayrollCalculator.dateKeyForMillis(System.currentTimeMillis()) }

    var selectedTab by rememberSaveable { mutableStateOf("Izin") }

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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Ajukan Permohonan",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Izin" to "Izin / Sakit", "Kasbon" to "Kasbon", "Koreksi" to "Koreksi").forEach { (key, label) ->
                    FilterChip(
                        selected = selectedTab == key,
                        onClick = { selectedTab = key },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chip_req_sheet_$key")
                    )
                }
            }

            when (selectedTab) {
                "Izin" -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = leaveSubType == EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN,
                            onClick = { leaveSubType = EmployeePayrollCalculator.LEAVE_SUBTYPE_IZIN },
                            label = { Text("Izin") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = leaveSubType == EmployeePayrollCalculator.LEAVE_SUBTYPE_SAKIT,
                            onClick = { leaveSubType = EmployeePayrollCalculator.LEAVE_SUBTYPE_SAKIT },
                            label = { Text("Sakit") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val res = viewModel.submitLeaveRequest(leaveStartKey, leaveEndKey, leaveReason, leaveSubType)
                                res.onSuccess {
                                    Toast.makeText(context, "Pengajuan $leaveSubType dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Gagal mengajukan izin", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_sheet_submit_leave")
                    ) {
                        Text("Kirim")
                    }
                }

                "Kasbon" -> {
                    OutlinedTextField(
                        value = kasbonAmountStr,
                        onValueChange = { kasbonAmountStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nominal Kasbon (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = kasbonReason,
                        onValueChange = { kasbonReason = it },
                        label = { Text("Keperluan Kasbon") },
                        minLines = 2,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val amt = kasbonAmountStr.toDoubleOrNull() ?: 0.0
                                val res = viewModel.submitKasbonRequest(amt, kasbonReason)
                                res.onSuccess {
                                    Toast.makeText(context, "Pengajuan kasbon dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Gagal mengajukan kasbon", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_sheet_submit_kasbon")
                    ) {
                        Text("Kirim")
                    }
                }

                else -> {
                    if (!isBaseOnly) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = correctionType == "Absen",
                                onClick = { correctionType = "Absen" },
                                label = { Text("Koreksi Absen", maxLines = 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = correctionType == "Poin",
                                onClick = { correctionType = "Poin" },
                                label = { Text("Koreksi Poin", maxLines = 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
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
                            label = { Text("Usulan Poin (minimal 0)") },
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
                    Button(
                        onClick = {
                            scope.launch {
                                if (corrReason.isBlank()) {
                                    Toast.makeText(context, "Alasan koreksi wajib diisi", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                if (correctionType == "Absen") {
                                    val parts = corrDateKey.split("-")
                                    if (parts.size != 3) {
                                        Toast.makeText(context, "Format tanggal YYYY-MM-DD salah", Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    val y = parts[0].toIntOrNull() ?: 2026
                                    val m = (parts[1].toIntOrNull() ?: 1) - 1
                                    val d = parts[2].toIntOrNull() ?: 1
                                    val cal = Calendar.getInstance()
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
                                        Toast.makeText(context, "Pengajuan koreksi absen dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                                        onDismiss()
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
                                        Toast.makeText(context, "Pengajuan koreksi poin dikirim ke Admin.", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    }.onFailure {
                                        Toast.makeText(context, it.localizedMessage ?: "Gagal", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_sheet_submit_correction")
                    ) {
                        Text("Kirim")
                    }
                }
            }
        }
    }
}

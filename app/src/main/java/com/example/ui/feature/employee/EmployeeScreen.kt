package com.example.ui.feature.employee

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EmployeeAnnouncement
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
import com.example.data.RepairRecord
import com.example.data.Technician
import com.example.data.User
import com.example.domain.AutoAttendanceRules
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollMode
import com.example.domain.model.RepairStatus
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors

private enum class AdminEmployeeDestination {
    MAIN,
    APPROVALS,
    TEAM_SETTINGS,
    POINT_CATALOG,
    POINT_SUGGESTIONS
}

/**
 * Halaman Karyawan menggunakan top-tabs di dalam satu bottom-bar tab "Karyawan"
 * (strictly no second bottom navigation bar).
 */
@Composable
fun EmployeeScreen(
    viewModel: AppViewModel,
    isTablet: Boolean,
    onOpenAttendanceVerification: () -> Unit = {},
    openApprovalsTrigger: Boolean = false,
    onConsumeOpenApprovals: () -> Unit = {},
    openPointSuggestionsTrigger: Boolean = false,
    onConsumeOpenPointSuggestions: () -> Unit = {}
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val users by viewModel.users.collectAsState()
    val repairs by viewModel.repairs.collectAsState()
    val attendances by viewModel.employeeAttendances.collectAsState()
    val requests by viewModel.employeeRequests.collectAsState()
    val announcements by viewModel.employeeAnnouncements.collectAsState()
    val weeklyPayrolls by viewModel.weeklyPayrolls.collectAsState()
    val payrollConfig by viewModel.payrollConfig.collectAsState()
    val pointAdjustments by viewModel.pointAdjustments.collectAsState()
    val pointSuggestions by viewModel.pointSuggestions.collectAsState()

    val user = currentUser ?: return
    val isAdmin = user.role.equals("Admin", ignoreCase = true) || user.permissionUsers
    LaunchedEffect(isAdmin, user.id) {
        if (isAdmin) {
            viewModel.ensureTechniciansForAllUsers()
        }
    }
    val myTech = remember(user, technicians) {
        viewModel.findTechnicianForUser(user, technicians)
    }
    val myMode = remember(myTech, users, user) {
        if (myTech != null && myTech.userEmail.isNotBlank() &&
            users.any { it.username.trim().equals(myTech.userEmail.trim(), ignoreCase = true) }
        ) {
            viewModel.payrollModeFor(myTech, users)
        } else {
            viewModel.payrollModeForUser(user)
        }
    }
    val isBaseOnly = !isAdmin && myMode == PayrollMode.BASE_ONLY

    if (!isAdmin) {
        val dashboardListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
        var activeDestinationName by rememberSaveable { mutableStateOf(TechnicianDestination.DASHBOARD.name) }
        val activeDestination = runCatching {
            TechnicianDestination.valueOf(activeDestinationName)
        }.getOrDefault(TechnicianDestination.DASHBOARD)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = if (isTablet) 960.dp else 640.dp)
            ) {
                EmployeeTechnicianDashboard(
                    viewModel = viewModel,
                    currentUser = user,
                    myTech = myTech,
                    users = users,
                    technicians = technicians,
                    repairs = repairs,
                    attendances = attendances,
                    requests = requests,
                    announcements = announcements,
                    weeklyPayrolls = weeklyPayrolls,
                    payrollConfig = payrollConfig,
                    pointAdjustments = pointAdjustments,
                    isBaseOnly = isBaseOnly,
                    activeDestination = activeDestination,
                    onNavigate = { activeDestinationName = it.name },
                    dashboardListState = dashboardListState
                )
            }
        }
        return
    }

    var adminDestinationName by rememberSaveable { mutableStateOf(AdminEmployeeDestination.MAIN.name) }
    val adminDestination = runCatching {
        AdminEmployeeDestination.valueOf(adminDestinationName)
    }.getOrDefault(AdminEmployeeDestination.MAIN)

    LaunchedEffect(openApprovalsTrigger) {
        if (openApprovalsTrigger) {
            adminDestinationName = AdminEmployeeDestination.APPROVALS.name
            onConsumeOpenApprovals()
        }
    }
    LaunchedEffect(openPointSuggestionsTrigger) {
        if (openPointSuggestionsTrigger) {
            adminDestinationName = AdminEmployeeDestination.POINT_SUGGESTIONS.name
            onConsumeOpenPointSuggestions()
        }
    }

    val pendingRequestsCount = remember(requests) {
        requests.count { it.status == EmployeePayrollCalculator.REQUEST_STATUS_PENDING }
    }
    val pendingPointSuggestionsCount = remember(pointSuggestions) {
        pointSuggestions.count { it.status == com.example.domain.ServiceTypeDetector.STATUS_PENDING }
    }
    val needsVerificationCount = remember(attendances) {
        attendances.count {
            it.status.equals(AutoAttendanceRules.STATUS_NEEDS_VERIFICATION, ignoreCase = true) ||
                it.status.equals(AutoAttendanceRules.STATUS_EARLY_CHECKOUT, ignoreCase = true)
        }
    }

    val topTabs = remember { listOf("Hari Ini", "Gaji") }
    var selectedTopTab by rememberSaveable { mutableStateOf(0) }
    if (selectedTopTab !in topTabs.indices) {
        selectedTopTab = 0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = if (isTablet) 960.dp else 640.dp)
        ) {
            when (adminDestination) {
                AdminEmployeeDestination.APPROVALS -> {
                    TechnicianSubScreenScaffold(
                        title = "Persetujuan",
                        onBack = { adminDestinationName = AdminEmployeeDestination.MAIN.name }
                    ) {
                        EmployeeRequestsTab(
                            viewModel = viewModel,
                            currentUser = user,
                            myTech = myTech,
                            requests = requests,
                            isAdmin = true
                        )
                    }
                }

                AdminEmployeeDestination.TEAM_SETTINGS -> {
                    TechnicianSubScreenScaffold(
                        title = "Tim & Aturan",
                        onBack = { adminDestinationName = AdminEmployeeDestination.MAIN.name }
                    ) {
                        EmployeeTeamAndConfigTab(
                            viewModel = viewModel,
                            technicians = technicians,
                            users = users,
                            payrollConfig = payrollConfig,
                            onOpenPointCatalog = { adminDestinationName = AdminEmployeeDestination.POINT_CATALOG.name }
                        )
                    }
                }

                AdminEmployeeDestination.POINT_CATALOG -> {
                    TechnicianSubScreenScaffold(
                        title = "Katalog Poin",
                        onBack = { adminDestinationName = AdminEmployeeDestination.TEAM_SETTINGS.name }
                    ) {
                        PointCatalogScreen(viewModel = viewModel)
                    }
                }

                AdminEmployeeDestination.POINT_SUGGESTIONS -> {
                    TechnicianSubScreenScaffold(
                        title = "Persetujuan Poin",
                        onBack = { adminDestinationName = AdminEmployeeDestination.MAIN.name }
                    ) {
                        PointSuggestionsScreen(viewModel = viewModel)
                    }
                }

                AdminEmployeeDestination.MAIN -> {
                    // Header Admin Karyawan dengan ikon pengaturan (hanya Admin)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Tim & Gaji",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { adminDestinationName = AdminEmployeeDestination.TEAM_SETTINGS.name },
                            modifier = Modifier.testTag("btn_admin_employee_settings")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Pengaturan Tim & Aturan",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 2-Tab Strip Admin: "Hari Ini" (dengan badge pending) dan "Gaji"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        topTabs.forEachIndexed { idx, title ->
                            val isSelected = selectedTopTab == idx
                            val badgeCount = if (idx == 0) pendingRequestsCount else 0
                            Surface(
                                shape = RadiusMedium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RadiusMedium)
                                    .clickable { selectedTopTab = idx }
                                    .testTag("employee_top_tab_$idx")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (badgeCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.error
                                        ) {
                                            Text(
                                                text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onError,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    .testTag("badge_pending_approvals_count")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (announcements.isNotEmpty()) {
                        EmployeeAnnouncementBanner(announcements = announcements)
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTopTab) {
                            0 -> EmployeeAdminTodayTab(
                                viewModel = viewModel,
                                currentUser = user,
                                myTech = myTech,
                                technicians = technicians,
                                attendances = attendances,
                                payrollConfig = payrollConfig,
                                pendingRequestsCount = pendingRequestsCount,
                                pendingPointSuggestionsCount = pendingPointSuggestionsCount,
                                needsVerificationCount = needsVerificationCount,
                                onOpenApprovals = { adminDestinationName = AdminEmployeeDestination.APPROVALS.name },
                                onOpenPointSuggestions = { adminDestinationName = AdminEmployeeDestination.POINT_SUGGESTIONS.name },
                                onOpenAttendanceVerification = onOpenAttendanceVerification
                            )
                            else -> EmployeePayrollTab(
                                viewModel = viewModel,
                                currentUser = user,
                                myTech = myTech,
                                technicians = technicians,
                                users = users,
                                attendances = attendances,
                                requests = requests,
                                repairs = repairs,
                                weeklyPayrolls = weeklyPayrolls,
                                payrollConfig = payrollConfig,
                                isAdmin = true
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EmployeeJobsTab(
    currentUser: User,
    myTech: Technician?,
    repairs: List<RepairRecord>,
    payrollConfig: PayrollConfig,
    pointAdjustments: List<PointAdjustment> = emptyList()
) {
    var filterMode by rememberSaveable { mutableStateOf("Minggu Ini") }
    val currentWeek = remember { EmployeePayrollCalculator.getWorkWeekBounds(System.currentTimeMillis()) }

    val myRepairs = remember(repairs, myTech, currentUser) {
        repairs.filter { r ->
            (myTech != null && r.technicianId == myTech.id) ||
                (r.technicianId == null && (
                    r.technicianName?.trim().equals(currentUser.name.trim(), ignoreCase = true) ||
                        (myTech != null && r.technicianName?.trim().equals(myTech.name.trim(), ignoreCase = true))
                    ))
        }.sortedByDescending { it.updatedAt }
    }

    val weekCompleted = remember(myRepairs, currentWeek) {
        myRepairs.filter { r ->
            val ts = r.pointsAwardedAt ?: r.completedAt ?: r.updatedAt
            EmployeePayrollCalculator.isCompletedStatus(r.status) && ts in currentWeek.weekStartMillis..currentWeek.weekEndMillis
        }
    }
    val weekPoints = remember(myTech, repairs, weekCompleted, pointAdjustments, currentWeek, payrollConfig) {
        if (myTech != null) {
            EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
                technician = myTech,
                repairs = repairs,
                adjustments = pointAdjustments,
                weekStartMillis = currentWeek.weekStartMillis,
                weekEndMillis = currentWeek.weekEndMillis,
                config = payrollConfig
            ).totalPoints
        } else {
            weekCompleted.sumOf { r ->
                EmployeePayrollCalculator.calculateEffectiveServicePoints(r, pointAdjustments, payrollConfig)
            }
        }
    }

    val displayed = remember(myRepairs, weekCompleted, filterMode) {
        when (filterMode) {
            "Aktif" -> myRepairs.filter {
                !EmployeePayrollCalculator.isCompletedStatus(it.status) &&
                    it.status != RepairStatus.DIBATALKAN &&
                    it.status != RepairStatus.TIDAK_BISA
            }
            "Minggu Ini" -> weekCompleted
            else -> myRepairs
        }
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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Poin Servis Minggu ${currentWeek.weekCode}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${weekCompleted.size} servis selesai • Target ${payrollConfig.targetPoints} pt",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(shape = RadiusSmall, color = MaterialTheme.colorScheme.primaryContainer) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "$weekPoints pt",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    val target = payrollConfig.targetPoints.coerceAtLeast(1)
                    val progress = (weekPoints.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = progress,
                        color = if (weekPoints >= target) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                    )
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
                listOf("Minggu Ini", "Aktif", "Semua").forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { filterMode = mode },
                        label = { Text(mode, maxLines = 1) }
                    )
                }
            }
        }

        if (displayed.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.Build,
                    message = "Belum ada pekerjaan servis pada filter '$filterMode'."
                )
            }
        } else {
            items(displayed, key = { it.id }) { repair ->
                val isCompleted = EmployeePayrollCalculator.isCompletedStatus(repair.status)
                val hasAdj = pointAdjustments.any { it.repairId == repair.id }
                val pts = EmployeePayrollCalculator.calculateEffectiveServicePoints(repair, pointAdjustments, payrollConfig)
                val isWaitingAdminPoints = !repair.isWarrantyClaim && pts == 0
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = repair.deviceModel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isWaitingAdminPoints) {
                                        "${repair.customerName} • 0 · Menunggu poin dari Admin"
                                    } else {
                                        "${repair.customerName} • Tingkat: ${repair.difficulty}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RadiusSmall,
                                color = when {
                                    (repair.isWarrantyClaim && !hasAdj) || isWaitingAdminPoints -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    isCompleted -> MaterialTheme.extendedColors.successContainer
                                    else -> MaterialTheme.extendedColors.infoContainer
                                }
                            ) {
                                Text(
                                    text = when {
                                        repair.isWarrantyClaim && !hasAdj -> "Garansi (0 pt)"
                                        isWaitingAdminPoints -> "0 · Menunggu"
                                        isCompleted && hasAdj -> "+$pts pt (Disesuaikan)"
                                        isCompleted -> "+$pts pt"
                                        else -> "Est. +$pts pt"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        (repair.isWarrantyClaim && !hasAdj) || isWaitingAdminPoints -> MaterialTheme.colorScheme.onSurfaceVariant
                                        isCompleted -> MaterialTheme.extendedColors.onSuccessContainer
                                        else -> MaterialTheme.extendedColors.onInfoContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Status: ${repair.status.label}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = formatDateTimeShort(repair.pointsAwardedAt ?: repair.completedAt ?: repair.updatedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (repair.damageDescription.isNotBlank()) {
                            Text(
                                text = repair.damageDescription,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmployeeAnnouncementBanner(
    announcements: List<EmployeeAnnouncement>
) {
    val activeAnnouncements = remember(announcements) {
        announcements.sortedWith(compareByDescending<EmployeeAnnouncement> { it.isPinned }.thenByDescending { it.createdAt })
    }
    if (activeAnnouncements.isEmpty()) return
    val topAnn = activeAnnouncements.first()
    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (topAnn.isPinned) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant
        ),
        border = BorderStroke(1.dp, if (topAnn.isPinned) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("employee_announcement_banner")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Notifications,
                contentDescription = "Pengumuman",
                tint = if (topAnn.isPinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp).padding(top = 2.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = topAnn.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (topAnn.isPinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )
                    if (topAnn.isPinned) {
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        ) {
                            Text(
                                text = "PIN",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = topAnn.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (topAnn.isPinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Oleh ${topAnn.createdBy} • ${formatDateTimeShort(topAnn.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = (if (topAnn.isPinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.7f)
                )
            }
        }
    }
}

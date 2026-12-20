package com.example.ui

import com.example.ui.theme.*

import android.app.Activity
import android.app.DatePickerDialog
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import com.example.ui.components.CloudSyncTopBarButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import android.content.Context
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import com.example.data.*
import com.example.data.telegram.TelegramBotEngine
import com.example.domain.model.RepairStatus
import com.example.ui.feature.auth.LoginScreen
import com.example.ui.feature.report.ReportSection
import com.example.ui.feature.repair.RepairSection
import com.example.ui.feature.cashier.CashierSection
import com.example.ui.feature.inventory.InventorySection
import com.example.ui.feature.shopping.ShoppingSection
import com.example.ui.feature.customer.CustomerSection
import com.example.ui.feature.settings.SettingsSection
import com.example.ui.feature.settings.UserSwitchDialog
import com.example.ui.feature.ai.AiAssistantSection
import com.example.ui.feature.employee.EmployeeScreen
import com.example.ui.feature.notes.NotesRemindersSection
import com.example.service.FixPlusBackgroundService
import com.example.service.ReminderAlarmService
import com.example.util.AppNotificationHelper
import com.example.util.BackgroundServicePreferences
import com.example.util.ReminderAlarmEngine
import com.example.util.ReminderNotificationContract
import android.Manifest
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties

data class ExternalPart(
    val name: String,
    val costPrice: Double,
    val sellPrice: Double,
    val qty: Int
)

data class ReportDataPoint(
    val label: String,
    val omset: Double,
    val profit: Double,
    val servisanCount: Int,
    val fullDateLabel: String = label
)

enum class ShopTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    LAPORAN("Laporan", Icons.Default.Analytics),
    SERVIS("Servis", Icons.Default.Build),
    KASIR("Kasir", Icons.Default.ShoppingCart),
    INVENTARIS("Inventaris", Icons.Default.Inventory),
    KARYAWAN("Tim & Gaji", Icons.Default.Badge),
    BELANJA("Belanja", Icons.Default.Assignment),
    PELANGGAN("Pelanggan", Icons.Default.People),
    SETTING("Setting", Icons.Default.Settings),
    AI_ASISTEN("AI Asisten", Icons.Default.AutoAwesome),
    CATATAN("Catatan", Icons.Default.EventNote)
}

fun isTabAllowed(tab: ShopTab, user: User?): Boolean {
    if (user == null) return false
    return when (tab) {
        ShopTab.LAPORAN -> user.permissionDashboard
        ShopTab.SERVIS -> user.permissionServices
        ShopTab.KASIR -> user.permissionCashier
        ShopTab.INVENTARIS -> user.permissionInventory
        ShopTab.KARYAWAN -> true
        ShopTab.BELANJA -> user.permissionInventory
        ShopTab.PELANGGAN -> user.permissionCustomers
        ShopTab.SETTING -> user.permissionSettings
        ShopTab.AI_ASISTEN -> true
        ShopTab.CATATAN -> true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainLayout(
    viewModel: AppViewModel,
    requestedTabKey: String? = null,
    onConsumeRequestedTab: () -> Unit = {}
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val isRestoringSession by viewModel.isRestoringSession.collectAsState()
    val isSessionLocked by viewModel.isSessionLocked.collectAsState()
    val allNoteReminders by viewModel.noteReminders.collectAsState()
    val activeReminderCount = remember(allNoteReminders) {
        allNoteReminders.count { it.isReminder && !it.isCompleted }
    }

    if (isRestoringSession && currentUser == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    if (currentUser == null) {
        com.example.ui.feature.auth.LoginScreen(viewModel)
        return
    }

    if (isSessionLocked) {
        com.example.ui.feature.auth.PinUnlockScreen(viewModel)
        return
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, currentUser?.id) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.checkIdleTimeout()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(currentUser?.id, isSessionLocked) {
        while (true) {
            kotlinx.coroutines.delay(5000L)
            viewModel.checkIdleTimeout()
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isAdminUser = currentUser?.let {
        it.role.equals("Admin", ignoreCase = true) || it.permissionUsers
    } == true
    val homeTab = if (currentUser != null && !isAdminUser) ShopTab.KARYAWAN else ShopTab.KASIR

    var selectedTab by rememberSaveable { mutableStateOf(ShopTab.KASIR) }
    var initializedUserKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingReportSubTab by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingRecapSubTab by rememberSaveable { mutableStateOf<Int?>(null) }
    var openEmployeeApprovalsRequested by rememberSaveable { mutableStateOf(false) }
    var openPointSuggestionsRequested by rememberSaveable { mutableStateOf(false) }
    var pendingAiPrompt by remember { mutableStateOf<String?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (BackgroundServicePreferences.isBackgroundEnabled(context)) {
            FixPlusBackgroundService.start(context)
        }
    }

    LaunchedEffect(Unit) {
        AppNotificationHelper.ensureAllChannels(context)
        TelegramBotEngine.startPollingIfReady(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AppNotificationHelper.hasNotificationPermission(context) &&
            !BackgroundServicePreferences.hasAskedNotificationPermission(context)
        ) {
            BackgroundServicePreferences.markAskedNotificationPermission(context)
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (BackgroundServicePreferences.isBackgroundEnabled(context)) {
            FixPlusBackgroundService.start(context)
        }
    }

    LaunchedEffect(requestedTabKey) {
        when (requestedTabKey) {
            AppNotificationHelper.TAB_CATATAN -> {
                selectedTab = ShopTab.CATATAN
                onConsumeRequestedTab()
            }
            AppNotificationHelper.TAB_SERVIS -> {
                selectedTab = ShopTab.SERVIS
                onConsumeRequestedTab()
            }
            AppNotificationHelper.TAB_INVENTARIS -> {
                selectedTab = ShopTab.INVENTARIS
                onConsumeRequestedTab()
            }
            AppNotificationHelper.TAB_SETTING -> {
                selectedTab = ShopTab.SETTING
                onConsumeRequestedTab()
            }
            AppNotificationHelper.TAB_KARYAWAN -> {
                selectedTab = ShopTab.KARYAWAN
                onConsumeRequestedTab()
            }
        }
    }

    BackHandler(enabled = selectedTab == homeTab) {
        showExitDialog = true
    }

    BackHandler(enabled = selectedTab != homeTab) {
        selectedTab = homeTab
    }

    // Set initial tab once per login/launch (non-Admin -> KARYAWAN, Admin -> KASIR),
    // and fallback to first allowed tab only when current tab is disallowed.
    LaunchedEffect(currentUser) {
        val u = currentUser
        if (u == null) {
            initializedUserKey = null
            return@LaunchedEffect
        }
        val userKey = "${u.id}_${u.username}"
        val userIsAdmin = u.role.equals("Admin", ignoreCase = true) || u.permissionUsers
        if (initializedUserKey != userKey) {
            initializedUserKey = userKey
            if (requestedTabKey == null && !userIsAdmin && isTabAllowed(ShopTab.KARYAWAN, u)) {
                selectedTab = ShopTab.KARYAWAN
            } else if (requestedTabKey == null && userIsAdmin && isTabAllowed(ShopTab.KASIR, u)) {
                selectedTab = ShopTab.KASIR
            }
        }
        if (!isTabAllowed(selectedTab, u)) {
            val allowedTabs = ShopTab.values().filter { isTabAllowed(it, u) }
            selectedTab = allowedTabs.firstOrNull() ?: homeTab
        }
    }
    
    // Deletion confirmation states
    var deleteConfirmType by remember { mutableStateOf<String?>(null) } // "customer", "spare_part", "user"
    var itemToDelete by remember { mutableStateOf<Any?>(null) }
    
    // POS Cart/Billing state passed from Repair tab
    var selectedRepairForCheckout by remember { mutableStateOf<RepairRecord?>(null) }
    
    // Listen to tab transition from external screens
    LaunchedEffect(selectedRepairForCheckout) {
        if (selectedRepairForCheckout != null) {
            selectedTab = ShopTab.KASIR
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerShape = RadiusLarge.copy(topStart = RadiusNone.topStart, bottomStart = RadiusNone.bottomStart),
                    modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(0.85f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(16.dp)
                    ) {
                        // Drawer Header
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 16.dp, horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HomeRepairService,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                val shopNameVal by viewModel.shopName.collectAsState()
                                Text(
                                    text = shopNameVal,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Sistem POS & Servis",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "MENU UTAMA",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )

                        // List of sidebar tabs: AI_ASISTEN, CATATAN, LAPORAN, BELANJA, PELANGGAN, SETTING
                        val sidebarTabs = listOf(ShopTab.AI_ASISTEN, ShopTab.CATATAN, ShopTab.LAPORAN, ShopTab.BELANJA, ShopTab.PELANGGAN, ShopTab.SETTING)
                        sidebarTabs.filter { isTabAllowed(it, currentUser) }.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationDrawerItem(
                                label = {
                                    Text(
                                        text = tab.label,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                selected = isSelected,
                                onClick = {
                                    selectedTab = tab
                                    scope.launch { drawerState.close() }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                badge = if (tab == ShopTab.CATATAN && activeReminderCount > 0) {
                                    { Badge { Text(activeReminderCount.toString(), maxLines = 1, softWrap = false) } }
                                } else null,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        val isBgRunning by FixPlusBackgroundService.isRunning.collectAsState()
                        val extColors = MaterialTheme.extendedColors
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RadiusMedium)
                                .background(
                                    if (isBgRunning) extColors.successContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                .clickable {
                                    if (isTabAllowed(ShopTab.SETTING, currentUser)) {
                                        selectedTab = ShopTab.SETTING
                                        scope.launch { drawerState.close() }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isBgRunning) extColors.success else MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBgRunning) "Latar Belakang & Notif: Aktif" else "Latar Belakang: Tidak Aktif",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isBgRunning) extColors.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = if (isBgRunning) extColors.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        // Footer showing active user info with quick Logout action
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RadiusMedium)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser?.name ?: "Guest",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val emailSubtitle = currentUser?.username?.takeIf { it.contains("@") }
                                if (emailSubtitle != null) {
                                    Text(
                                        text = emailSubtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = currentUser?.role ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    viewModel.logout()
                                },
                                modifier = Modifier.testTag("btn_drawer_logout")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Logout,
                                    contentDescription = "Keluar Akun",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        ) {
            Scaffold(
                topBar = {
                    val shopNameVal by viewModel.shopName.collectAsState()
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Menu Samping",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.HomeRepairService,
                            contentDescription = "Logo",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = shopNameVal,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                },
                actions = {
                    val currentUser by viewModel.currentUser.collectAsState()
                    val cloudSyncState by viewModel.cloudSyncUiState.collectAsState()
                    var showUserSwitchDialog by remember { mutableStateOf(false) }

                    CloudSyncTopBarButton(
                        state = cloudSyncState,
                        onSyncNow = { viewModel.triggerManualCloudSync() }
                    )
                    
                    BadgedBox(
                        badge = {
                            if (activeReminderCount > 0) {
                                Badge { Text(activeReminderCount.toString(), maxLines = 1, softWrap = false) }
                            }
                        },
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = { selectedTab = ShopTab.CATATAN },
                            modifier = Modifier.testTag("btn_top_notes_reminders"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (selectedTab == ShopTab.CATATAN) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.EventNote,
                                contentDescription = "Catatan dan Pengingat",
                                tint = if (selectedTab == ShopTab.CATATAN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FilledTonalIconButton(
                        onClick = { selectedTab = ShopTab.AI_ASISTEN },
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .testTag("btn_top_ai_assistant"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (selectedTab == ShopTab.AI_ASISTEN) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Asisten",
                            tint = if (selectedTab == ShopTab.AI_ASISTEN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clip(RadiusLarge)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable { showUserSwitchDialog = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "User Icon",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currentUser?.name ?: "Pilih Pengguna",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "(${currentUser?.role ?: "Guest"})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    
                    if (showUserSwitchDialog) {
                        UserSwitchDialog(
                            viewModel = viewModel,
                            onDismiss = { showUserSwitchDialog = false }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
                )
            )
        },
        bottomBar = {
            NavigationBar(
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                val bottomTabs = listOf(ShopTab.SERVIS, ShopTab.KASIR, ShopTab.INVENTARIS, ShopTab.KARYAWAN)
                bottomTabs.filter { isTabAllowed(it, currentUser) }.forEach { tab ->
                    val tabLabel = if (tab == ShopTab.KARYAWAN && !isAdminUser) {
                        "Dashboard"
                    } else {
                        tab.label
                    }
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tabLabel) },
                        label = {
                            Text(
                                text = tabLabel,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val width = maxWidth
            val isTablet = width > 600.dp
            val activeAlarm by ReminderAlarmEngine.activeAlarm.collectAsState()

            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = activeAlarm != null) {
                    activeAlarm?.let { alarm ->
                        var remainingSec by remember(alarm.startedAt) {
                            mutableStateOf(((alarm.maxDurationMs - (System.currentTimeMillis() - alarm.startedAt)).coerceAtLeast(0L) / 1000L).toInt())
                        }
                        LaunchedEffect(alarm.startedAt) {
                            while (true) {
                                val rem = ((alarm.maxDurationMs - (System.currentTimeMillis() - alarm.startedAt)).coerceAtLeast(0L) / 1000L).toInt()
                                remainingSec = rem
                                if (rem <= 0) break
                                kotlinx.coroutines.delay(1000L)
                            }
                        }

                        Card(
                            shape = RadiusLarge,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .clickable {
                                    ReminderAlarmService.stopAlarm(context)
                                    selectedTab = ShopTab.CATATAN
                                }
                                .testTag("active_reminder_alarm_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AlarmOn,
                                    contentDescription = "Alarm Pengingat Aktif",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "⏰ ${alarm.title}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val mins = remainingSec / 60
                                    val secs = remainingSec % 60
                                    Text(
                                        text = "Berdering & bergetar (sisa %d:%02d) • Ketuk untuk hentikan".format(mins, secs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { ReminderAlarmService.stopAlarm(context) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("btn_stop_active_alarm")
                                ) {
                                    Text(
                                        text = "Matikan",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            fadeIn(animationSpec = spring()) togetherWith fadeOut(animationSpec = spring())
                        },
                        label = "TabTransition"
                    ) { tab ->
                when (tab) {
                    ShopTab.LAPORAN -> ReportSection(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        initialReportSubTab = pendingReportSubTab,
                        initialRecapSubTab = pendingRecapSubTab,
                        onConsumeInitialSubTabs = {
                            pendingReportSubTab = null
                            pendingRecapSubTab = null
                        },
                        onOpenApprovals = {
                            openEmployeeApprovalsRequested = true
                            selectedTab = ShopTab.KARYAWAN
                        }
                    ) { selectedTab = it }
                    ShopTab.SERVIS -> RepairSection(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        onCheckoutRepair = { selectedRepairForCheckout = it },
                        onOpenPointSuggestions = {
                            openPointSuggestionsRequested = true
                            selectedTab = ShopTab.KARYAWAN
                        }
                    )
                    ShopTab.KASIR -> CashierSection(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        pendingRepair = selectedRepairForCheckout,
                        onClearPendingRepair = { selectedRepairForCheckout = null },
                        onNavigateToTab = { selectedTab = it }
                    )
                    ShopTab.INVENTARIS -> InventorySection(isTablet = isTablet)
                    ShopTab.KARYAWAN -> EmployeeScreen(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        onOpenAttendanceVerification = {
                            pendingReportSubTab = 4
                            pendingRecapSubTab = 1
                            selectedTab = ShopTab.LAPORAN
                        },
                        openApprovalsTrigger = openEmployeeApprovalsRequested,
                        onConsumeOpenApprovals = { openEmployeeApprovalsRequested = false },
                        openPointSuggestionsTrigger = openPointSuggestionsRequested,
                        onConsumeOpenPointSuggestions = { openPointSuggestionsRequested = false }
                    )
                    ShopTab.BELANJA -> ShoppingSection(isTablet = isTablet)
                    ShopTab.PELANGGAN -> CustomerSection(isTablet = isTablet)
                    ShopTab.SETTING -> SettingsSection(viewModel, isTablet, onBackToHome = { selectedTab = homeTab })
                    ShopTab.AI_ASISTEN -> AiAssistantSection(
                        isTablet = isTablet,
                        pendingInitialPrompt = pendingAiPrompt,
                        onConsumeInitialPrompt = { pendingAiPrompt = null },
                        onOpenNotesTab = { selectedTab = ShopTab.CATATAN },
                        onBackToHome = { selectedTab = homeTab }
                    )
                    ShopTab.CATATAN -> NotesRemindersSection(
                        currentUserName = currentUser?.name ?: "Admin",
                        isTablet = isTablet,
                        onOpenAiAssistantWithPrompt = { prompt ->
                            pendingAiPrompt = prompt
                            selectedTab = ShopTab.AI_ASISTEN
                        },
                        onOpenAiAssistant = { selectedTab = ShopTab.AI_ASISTEN },
                        onBackToHome = { selectedTab = homeTab }
                    )
                }
            }
                }
            }

            // Deletion confirmation dialog
            if (deleteConfirmType != null && itemToDelete != null) {
                val title = when (deleteConfirmType) {
                    "customer" -> "Hapus Pelanggan"
                    "spare_part" -> "Hapus Sparepart"
                    "user" -> "Hapus Pengguna"
                    else -> "Konfirmasi Hapus"
                }
                val message = when (deleteConfirmType) {
                    "customer" -> "Apakah Anda yakin ingin menghapus pelanggan \"${(itemToDelete as Customer).name}\"? Tindakan ini tidak dapat dibatalkan."
                    "spare_part" -> "Apakah Anda yakin ingin menghapus sparepart \"${(itemToDelete as SparePart).name}\"? Tindakan ini tidak dapat dibatalkan."
                    "user" -> "Apakah Anda yakin ingin menghapus pengguna \"${(itemToDelete as User).name}\"? Tindakan ini tidak dapat dibatalkan."
                    else -> "Apakah Anda yakin ingin menghapus item ini?"
                }
                AlertDialog(
                    onDismissRequest = {
                        deleteConfirmType = null
                        itemToDelete = null
                    },
                    title = { Text(title, fontWeight = FontWeight.Bold) },
                    text = { Text(message) },
                    confirmButton = {
                        Button(
                            onClick = {
                                when (deleteConfirmType) {
                                    "customer" -> viewModel.deleteCustomer(itemToDelete as Customer)
                                    "spare_part" -> viewModel.deleteSparePart(itemToDelete as SparePart)
                                    "user" -> viewModel.deleteUser(itemToDelete as User)
                                }
                                deleteConfirmType = null
                                itemToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Text("Hapus", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                deleteConfirmType = null
                                itemToDelete = null
                            }
                        ) {
                            Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                )
            }

            // Exit confirmation dialog
            if (showExitDialog) {
                AlertDialog(
                    onDismissRequest = { showExitDialog = false },
                    title = { Text("Keluar Aplikasi", fontWeight = FontWeight.Bold) },
                    text = { Text("Yakin ingin keluar dari aplikasi?") },
                    confirmButton = {
                        Button(
                            onClick = {
                                showExitDialog = false
                                (context as? Activity)?.finish()
                            }
                        ) {
                            Text("Keluar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { showExitDialog = false }
                        ) {
                            Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                )
            }
        }
    }
    }
    }
}


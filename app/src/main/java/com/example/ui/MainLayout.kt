package com.example.ui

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
import androidx.compose.runtime.*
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
    BELANJA("Belanja", Icons.Default.Assignment),
    PELANGGAN("Pelanggan", Icons.Default.People),
    SETTING("Setting", Icons.Default.Settings)
}

fun isTabAllowed(tab: ShopTab, user: User?): Boolean {
    if (user == null) return false
    return when (tab) {
        ShopTab.LAPORAN -> user.permissionDashboard
        ShopTab.SERVIS -> user.permissionServices
        ShopTab.KASIR -> user.permissionCashier
        ShopTab.INVENTARIS -> user.permissionInventory
        ShopTab.BELANJA -> user.permissionInventory
        ShopTab.PELANGGAN -> user.permissionCustomers
        ShopTab.SETTING -> user.permissionSettings
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(viewModel: AppViewModel) {
    com.example.ui.feature.auth.LoginScreen(viewModel)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainLayout(viewModel: AppViewModel) {
    val currentUser by viewModel.currentUser.collectAsState()
    val isSessionLocked by viewModel.isSessionLocked.collectAsState()

    if (currentUser == null) {
        LoginScreen(viewModel)
        return
    }

    if (isSessionLocked) {
        com.example.ui.feature.auth.PinUnlockScreen(viewModel)
        return
    }

    LaunchedEffect(currentUser) {
        if (currentUser != null) {
            viewModel.userInteracted()
            while (true) {
                kotlinx.coroutines.delay(5000)
                val elapsed = System.currentTimeMillis() - viewModel.lastInteractionTime
                if (elapsed >= 5 * 60 * 1000) { // 5 minutes of idle time
                    viewModel.lockSession()
                    break
                }
            }
        }
    }
    BackHandler {
        // Do nothing to prevent back button from closing/minimizing the app
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(ShopTab.LAPORAN) }

    // Auto-redirect to first available tab on login / permission update
    LaunchedEffect(currentUser) {
        val u = currentUser
        if (u != null && !isTabAllowed(selectedTab, u)) {
            val allowedTabs = ShopTab.values().filter { isTabAllowed(it, u) }
            selectedTab = allowedTabs.firstOrNull() ?: ShopTab.LAPORAN
        }
    }
    
    // Deletion confirmation states
    var deleteConfirmType by remember { mutableStateOf<String?>(null) } // "customer", "spare_part", "user"
    var itemToDelete by remember { mutableStateOf<Any?>(null) }
    
    // POS Cart/Billing state passed from Repair tab
    var selectedRepairForCheckout by remember { mutableStateOf<RepairRecord?>(null) }
    
    val context = LocalContext.current
    
    // Listen to tab transition from external screens
    LaunchedEffect(selectedRepairForCheckout) {
        if (selectedRepairForCheckout != null) {
            selectedTab = ShopTab.KASIR
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        viewModel.userInteracted()
                    }
                }
            }
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
                    modifier = Modifier.width(300.dp)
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
                            Column {
                                val shopNameVal by viewModel.shopName.collectAsState()
                                Text(
                                    text = shopNameVal,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Sistem POS & Servis",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE2E8F0))
                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "MENU UTAMA",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.Gray,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )

                        // List of sidebar tabs: LAPORAN, BELANJA, PELANGGAN, SETTING
                        val sidebarTabs = listOf(ShopTab.LAPORAN, ShopTab.BELANJA, ShopTab.PELANGGAN, ShopTab.SETTING)
                        sidebarTabs.filter { isTabAllowed(it, currentUser) }.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationDrawerItem(
                                label = { Text(tab.label, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                selected = isSelected,
                                onClick = {
                                    selectedTab = tab
                                    scope.launch { drawerState.close() }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // Footer showing active user switch information or version
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = currentUser?.name ?: "Guest",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = currentUser?.role ?: "",
                                    fontSize = 11.sp,
                                    color = Color.Gray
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    val currentUser by viewModel.currentUser.collectAsState()
                    var showUserSwitchDialog by remember { mutableStateOf(false) }
                    
                    Row(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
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
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "(${currentUser?.role ?: "Guest"})",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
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
                val bottomTabs = listOf(ShopTab.SERVIS, ShopTab.KASIR, ShopTab.INVENTARIS)
                bottomTabs.filter { isTabAllowed(it, currentUser) }.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 11.sp) },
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
                .background(MaterialTheme.colorScheme.background)
        ) {
            val width = maxWidth
            val isTablet = width > 600.dp

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = spring()) togetherWith fadeOut(animationSpec = spring())
                },
                label = "TabTransition"
            ) { tab ->
                when (tab) {
                    ShopTab.LAPORAN -> ReportSection(viewModel, isTablet) { selectedTab = it }
                    ShopTab.SERVIS -> RepairSection(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        onCheckoutRepair = { selectedRepairForCheckout = it }
                    )
                    ShopTab.KASIR -> CashierSection(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        pendingRepair = selectedRepairForCheckout,
                        onClearPendingRepair = { selectedRepairForCheckout = null }
                    )
                    ShopTab.INVENTARIS -> InventorySection(isTablet = isTablet)
                    ShopTab.BELANJA -> ShoppingSection(isTablet = isTablet)
                    ShopTab.PELANGGAN -> CustomerSection(isTablet = isTablet)
                    ShopTab.SETTING -> SettingsSection(viewModel, isTablet, onBackToHome = { selectedTab = ShopTab.LAPORAN })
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
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Hapus", color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                deleteConfirmType = null
                                itemToDelete = null
                            }
                        ) {
                            Text("Batal")
                        }
                    }
                )
            }
        }
    }
    }
    }
}


package com.example.ui.feature.settings
import com.example.ui.theme.*

import com.example.ui.*
import com.example.ui.feature.report.PeriodicCashDrawerRecapCard
import com.example.ui.components.EmptyState
import com.example.ui.components.SearchBar
import com.example.ui.components.SectionCard
import com.example.ui.components.BentoButton
import com.example.ui.components.CloudSyncStatusBadge
import com.example.ui.components.ReceiptTracking
import com.example.ui.components.ReceiptLine
import com.example.ui.components.ReceiptRow
import com.example.ui.components.ReceiptChip
import com.example.ui.components.ReceiptModel
import com.example.ui.components.renderReceiptBitmap
import com.example.data.AppDatabase
import kotlinx.coroutines.runBlocking

import android.app.DatePickerDialog
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties


// ==========================================
// 6. SETTINGS SECTION (PENGATURAN)
// ==========================================
@Composable
fun SettingsSection(viewModel: AppViewModel, isTablet: Boolean, onBackToHome: () -> Unit) {
    val currentUser by viewModel.currentUser.collectAsState()
    val users by viewModel.users.collectAsState()

    BackHandler {
        onBackToHome()
    }

    if (currentUser?.permissionUsers != true) {
        Box(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.widthIn(max = 450.dp).fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Akses Terbatas",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        "Akses Terbatas (Butuh Hak Akses)",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Halaman pengaturan ini hanya dapat diakses oleh pengguna yang memiliki Hak Akses Pengaturan. Silakan masuk atau pilih akun yang berwenang untuk membuka kunci.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    val context = LocalContext.current
                    var switchError by remember { mutableStateOf<String?>(null) }

                    if (!switchError.isNullOrBlank()) {
                        Text(
                            text = switchError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    }

                    com.example.ui.feature.auth.GoogleSignInActionButton(
                        viewModel = viewModel,
                        buttonText = "Masuk dengan Gmail Admin",
                        clearExistingSelection = true,
                        testTagName = "btn_settings_admin_google_sign_in",
                        onSuccess = { signedInUser ->
                            switchError = null
                            if (signedInUser.permissionUsers) {
                                Toast.makeText(context, "Akses Admin diberikan (${signedInUser.name})", Toast.LENGTH_SHORT).show()
                            } else {
                                switchError = "Akun ${signedInUser.username} tidak memiliki hak akses Pengaturan."
                            }
                        },
                        onError = { msg -> switchError = msg }
                    )
                }
            }
        }
    } else {
        AdminSettingsPanel(viewModel = viewModel, isTablet = isTablet)
    }
}

@Composable
fun AdminSettingsPanel(viewModel: AppViewModel, isTablet: Boolean) {
    val currentUser by viewModel.currentUser.collectAsState()
    var activeSubTab by remember { mutableStateOf("Profil") } // "Profil", "Tema", "Database", "User"
    
    val menuItems = buildList {
        add(Triple("Profil", "Profil Toko", Icons.Default.Storefront))
        add(Triple("Tracking", "Tracking Online", Icons.Default.QrCode2))
        add(Triple("Telegram", "Bot Telegram", Icons.Default.SupportAgent))
        add(Triple("Tema", "Tema & Tampilan", Icons.Default.Palette))
        add(Triple("Notifikasi", "Notif & Latar", Icons.Default.NotificationsActive))
        if (currentUser?.permissionUsers == true) {
            add(Triple("Database", "Database & Backup", Icons.Default.Storage))
            add(Triple("User", "Kelola Pengguna", Icons.Default.ManageAccounts))
            add(Triple("Audit", "Log Audit", Icons.Default.Receipt))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Pengaturan Toko & Aplikasi",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Subtabs Navigation
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            menuItems.forEach { (subId, label, icon) ->
                val isSelected = activeSubTab == subId
                val containerCol = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                val contentCol = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                val borderCol = if (isSelected) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer

                Card(
                    modifier = Modifier
                        .widthIn(min = 84.dp)
                        .clickable { activeSubTab = subId },
                    shape = RadiusMedium,
                    colors = CardDefaults.cardColors(containerColor = containerCol),
                    border = BorderStroke(1.dp, borderCol)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(icon, contentDescription = label, tint = contentCol, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = contentCol,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

        Box(modifier = Modifier.weight(1f)) {
            when (activeSubTab) {
                "Profil" -> ShopProfileSettings(viewModel)
                "Tracking" -> OnlineTrackingSettings(viewModel)
                "Telegram" -> TelegramBotSettings(viewModel)
                "Tema" -> ThemeSettings(viewModel)
                "Notifikasi" -> BackgroundNotificationSettings()
                "Database" -> DatabaseSettings(viewModel)
                "User" -> UserManagementSettings(viewModel)
                "Audit" -> AuditLogSettings(viewModel)
            }
        }
    }
}

@Composable
fun AuditLogSettings(viewModel: AppViewModel) {
    val auditLogs by viewModel.auditLogs.collectAsState()
    val listState = rememberLazyListState()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Log Audit Penghapusan & Keamanan",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
            )
            Text(
                text = "${auditLogs.size} Log",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }

        if (auditLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Receipt,
                        contentDescription = "No logs",
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Belum ada log audit.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(auditLogs, key = { it.id }) { log ->
                    val icon = when (log.action) {
                        "HAPUS_PELANGGAN" -> Icons.Default.Person
                        "HAPUS_TEKNISI" -> Icons.Default.Build
                        "HAPUS_SPAREPART" -> Icons.Default.ShoppingCart
                        "HAPUS_REPAIR" -> Icons.Default.Build
                        "HAPUS_USER" -> Icons.Default.AccountBox
                        else -> Icons.Default.Info
                    }
                    val iconColor = when (log.action) {
                        "HAPUS_PELANGGAN" -> MaterialTheme.extendedColors.info
                        "HAPUS_TEKNISI" -> MaterialTheme.colorScheme.tertiary
                        "HAPUS_SPAREPART" -> MaterialTheme.extendedColors.warning
                        "HAPUS_REPAIR" -> MaterialTheme.colorScheme.error
                        "HAPUS_USER" -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(iconColor.copy(alpha = 0.1f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = log.action,
                                    tint = iconColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = log.action,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = iconColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(log.timestamp)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Text(
                                    text = log.details,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Oleh: ${log.performedBy}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThemeSettings(viewModel: AppViewModel) {
    val isDarkMode by viewModel.isDarkMode.collectAsState()
    val isEditDateEnabled by viewModel.isEditTransactionDateEnabled.collectAsState()

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            shape = RadiusLarge
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Pengaturan Tema Aplikasi", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface))
                Text("Pilih mode tampilan layar aplikasi yang paling nyaman untuk mata Anda.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "Tema Gelap (Dark Mode)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isDarkMode) "Aktif (Menghemat baterai & nyaman di malam hari)" else "Nonaktif (Menggunakan mode terang)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = isDarkMode,
                        onCheckedChange = { viewModel.toggleDarkMode(it) }
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            shape = RadiusLarge
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Pengaturan Operasional", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface))
                Text("Konfigurasi fungsionalitas operasional kasir dan pencatatan transaksi.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "Edit Tanggal Transaksi",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isEditDateEnabled) "Aktif (Bisa mengubah tanggal & waktu saat bayar kasir)" else "Nonaktif (Menggunakan tanggal & waktu saat ini otomatis)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = isEditDateEnabled,
                        onCheckedChange = { viewModel.toggleEditTransactionDate(it) }
                    )
                }
            }
        }
    }
}

@Composable
fun DatabaseSettings(viewModel: AppViewModel) {
    val repairs by viewModel.repairs.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val spareParts by viewModel.spareParts.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val users by viewModel.users.collectAsState()
    val cloudSyncState by viewModel.cloudSyncUiState.collectAsState()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var backupJsonStr by remember { mutableStateOf("") }
    var restoreJsonStr by remember { mutableStateOf("") }

    var restoreRepairs by remember { mutableStateOf(true) }
    var restoreCustomers by remember { mutableStateOf(true) }
    var restoreParts by remember { mutableStateOf(true) }
    var restoreTechnicians by remember { mutableStateOf(true) }
    var restoreTransactions by remember { mutableStateOf(true) }
    var restoreUsers by remember { mutableStateOf(false) } // False by default to prevent overriding credentials accidentally
    var restoreEmployeeData by remember { mutableStateOf(true) }

    var resetRepairs by remember { mutableStateOf(false) }
    var resetCustomers by remember { mutableStateOf(false) }
    var resetParts by remember { mutableStateOf(false) }
    var resetTechnicians by remember { mutableStateOf(false) }
    var resetTransactions by remember { mutableStateOf(false) }
    var resetUsers by remember { mutableStateOf(false) }

    var showResetConfirm by remember { mutableStateOf(false) }

    val firestoreDbResId = remember {
        context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
    }
    val firestoreDbId = remember(firestoreDbResId) {
        if (firestoreDbResId != 0) context.getString(firestoreDbResId) else ""
    }
    val firebaseProjectId = remember {
        try {
            if (com.google.firebase.FirebaseApp.getApps(context).isNotEmpty()) {
                com.google.firebase.FirebaseApp.getInstance().options.projectId ?: "gen-lang-client-0022464890"
            } else {
                "gen-lang-client-0022464890"
            }
        } catch (_: Exception) {
            "gen-lang-client-0022464890"
        }
    }

    val createDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    viewModel.checkpointDatabase()
                    val dbFile = viewModel.getDatabaseFile()
                    if (dbFile.exists()) {
                        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                            dbFile.inputStream().use { inputStream ->
                                inputStream.copyTo(outputStream)
                            }
                        }
                        Toast.makeText(context, "Backup Database (.db) berhasil disimpan ke file!", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "File database tidak ditemukan!", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal menyimpan file DB: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val openDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        val success = viewModel.restoreDatabaseFile(inputStream)
                        if (success) {
                            Toast.makeText(context, "Restore database sukses! Aplikasi akan memulai ulang...", Toast.LENGTH_LONG).show()
                            kotlinx.coroutines.delay(2000)
                            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                            intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            context.startActivity(intent)
                            Runtime.getRuntime().exit(0)
                        } else {
                            Toast.makeText(context, "Gagal memulihkan file database!", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal membaca file DB: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = viewModel.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                        outputStream.write(json.toByteArray())
                    }
                    Toast.makeText(context, "Backup berhasil disimpan ke file!", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal menyimpan file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        val text = inputStream.bufferedReader().use { it.readText() }
                        restoreJsonStr = text
                        Toast.makeText(context, "File backup berhasil dimuat! Silakan tentukan tabel data dan klik Impor.", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal membaca file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    var csvExportType by remember { mutableStateOf<String?>(null) }
    var csvImportType by remember { mutableStateOf<String?>(null) }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null && csvExportType != null) {
            scope.launch {
                try {
                    val csvContent = when (csvExportType) {
                        "customers" -> viewModel.exportCustomersCsv()
                        "spare_parts" -> viewModel.exportSparePartsCsv()
                        "repairs" -> viewModel.exportRepairRecordsCsv()
                        "transactions" -> viewModel.exportTransactionsCsv()
                        else -> ""
                    }
                    context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                        outputStream.write(csvContent.toByteArray())
                    }
                    Toast.makeText(context, "Berhasil mengekspor data ke file CSV!", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal mengekspor file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val openCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && csvImportType != null) {
            scope.launch {
                try {
                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        val text = inputStream.bufferedReader().use { it.readText() }
                        val success = when (csvImportType) {
                            "customers" -> viewModel.importCustomersCsv(text)
                            "spare_parts" -> viewModel.importSparePartsCsv(text)
                            "repairs" -> viewModel.importRepairRecordsCsv(text)
                            "transactions" -> viewModel.importTransactionsCsv(text)
                            else -> false
                        }
                        if (success) {
                            Toast.makeText(context, "Berhasil mengimpor data CSV!", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "Gagal mengimpor file: format tidak sesuai atau data tidak valid.", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal membaca file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Statistics Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RadiusLarge
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Statistik Data Database", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tiket Servis: ${repairs.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text("Pelanggan: ${customers.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Sparepart: ${spareParts.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text("Teknisi: ${technicians.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Transaksi Kasir: ${transactions.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text("Pengguna Sistem: ${users.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 0. FIREBASE CLOUD DATABASE STATUS (MULTI-DEVICE)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("firebase_cloud_status_card"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.extendedColors.successContainer),
                border = BorderStroke(1.5.dp, MaterialTheme.extendedColors.success.copy(alpha = 0.6f)),
                shape = RadiusLarge
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(MaterialTheme.extendedColors.success.copy(alpha = 0.16f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = "Firebase Cloud Terhubung",
                                    tint = MaterialTheme.extendedColors.onSuccessContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Cloud Database (Firebase)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.extendedColors.onSuccessContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Sinkronisasi Real-Time Multi-Device",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.extendedColors.onSuccessContainer.copy(alpha = 0.85f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        CloudSyncStatusBadge(state = cloudSyncState)
                    }

                    Text(
                        text = "Aplikasi Anda aktif tersinkronisasi dua arah secara real-time via Firebase Firestore. Setiap penambahan atau perubahan servis, kasir, stok sparepart, dan pelanggan langsung muncul serentak di semua perangkat yang terhubung.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.extendedColors.onSuccessContainer.copy(alpha = 0.9f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Perangkat Terhubung:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(MaterialTheme.extendedColors.success, CircleShape)
                                    )
                                    Text(
                                        text = "${cloudSyncState.connectedDevicesCount} Perangkat Aktif",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.extendedColors.success,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Terakhir Sinkron:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Text(
                                    text = if (cloudSyncState.lastSyncAt > 0L) {
                                        java.text.SimpleDateFormat("dd MMM yyyy, HH:mm:ss", java.util.Locale("id", "ID")).format(java.util.Date(cloudSyncState.lastSyncAt))
                                    } else {
                                        "Menunggu sinkronisasi..."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Project ID:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Text(
                                    text = firebaseProjectId,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            if (firestoreDbId.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Database ID:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                    Text(
                                        text = firestoreDbId.take(24) + if (firestoreDbId.length > 24) "..." else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Mode Sinkronisasi:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                                Text(
                                    text = "Otomatis Real-Time (Dua Arah)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.extendedColors.info,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }

                    if (cloudSyncState.lastError != null) {
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.extendedColors.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = cloudSyncState.lastError ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (cloudSyncState.lastMessage != null) {
                        Surface(
                            shape = RadiusSmall,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.extendedColors.success.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = cloudSyncState.lastMessage ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.success,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Button(
                        onClick = { viewModel.triggerManualCloudSync() },
                        enabled = !cloudSyncState.isSyncing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_sync_firebase_now"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.extendedColors.success,
                            contentColor = MaterialTheme.extendedColors.onSuccess
                        ),
                        shape = RadiusMedium
                    ) {
                        if (cloudSyncState.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.extendedColors.onSuccess,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sedang Menyelaraskan Data...",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = "Sinkronkan Sekarang",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sinkronkan Sekarang (Multi-Device)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 1. DATABASE FILE (.DB) BACKUP & RESTORE — RECOMMENDATION
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f)),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                shape = RadiusLarge
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Storage,
                            contentDescription = "Database File (.db)",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Cadangkan & Pulihkan Database (.db)",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Sangat Direkomendasikan! Metode ini mencadangkan seluruh data sistem secara instan ke dalam file biner SQLite (.db) tunggal. Aman, cepat, dan anti-gagal.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BentoButton(
                            onClick = {
                                createDbLauncher.launch("fixplus_backup.db")
                            },
                            text = "Ekspor File .db",
                            icon = Icons.Default.Save,
                            modifier = Modifier.weight(1f)
                        )

                        Button(
                            onClick = {
                                openDbLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RadiusMedium,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = "Impor DB File", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Impor File .db", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Text(
                        text = "*Penting: Mengimpor file .db akan menimpa seluruh data saat ini dan memulai ulang aplikasi secara otomatis.",
                        style = MaterialTheme.typography.labelSmall,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. GRANULAR JSON BACKUP & RESTORE — LEGACY
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                shape = RadiusLarge
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Cadangkan / Impor Granular (Format JSON)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Ekspor data ke file teks JSON, salin teks cadangan ke clipboard, atau impor tabel data tertentu secara selektif.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                createDocumentLauncher.launch("fixplus_backup.json")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RadiusMedium,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.outline)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Simpan ke File", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Simpan JSON", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    backupJsonStr = viewModel.exportBackupJson()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("FixPlus Backup", backupJsonStr)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Data Backup disalin ke Clipboard!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RadiusMedium
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Salin Clipboard", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Salin Kode", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (backupJsonStr.isNotEmpty()) {
                        OutlinedTextField(
                            value = backupJsonStr,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Kode JSON Backup Anda (Telah Disalin)") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                            shape = RadiusMedium,
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)

                    Button(
                        onClick = {
                            openDocumentLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Pilih File", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pilih File Cadangan (.json)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Text("Atau tempel kode secara manual:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    OutlinedTextField(
                        value = restoreJsonStr,
                        onValueChange = { restoreJsonStr = it },
                        label = { Text("Paste JSON Backup di sini") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        shape = RadiusMedium,
                        placeholder = { Text("{\"customers\": [...], \"repair_records\": [...]}") }
                    )

                    // Granular Selection Checkboxes
                    Text("Pilih Data Yang Akan Dipulihkan (Restore):", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreRepairs, onCheckedChange = { restoreRepairs = it })
                            Text("Data Tiket Servis", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreCustomers, onCheckedChange = { restoreCustomers = it })
                            Text("Data Pelanggan", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreParts, onCheckedChange = { restoreParts = it })
                            Text("Data Sparepart", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreTechnicians, onCheckedChange = { restoreTechnicians = it })
                            Text("Data Teknisi", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreTransactions, onCheckedChange = { restoreTransactions = it })
                            Text("Data Transaksi Kasir", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreUsers, onCheckedChange = { restoreUsers = it })
                            Text("Data Pengguna Sistem (Akun & PIN)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreEmployeeData, onCheckedChange = { restoreEmployeeData = it })
                            Text("Data Karyawan (Absensi, Izin/Kasbon & Gaji)", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    BentoButton(
                        onClick = {
                            if (restoreJsonStr.trim().isEmpty()) {
                                Toast.makeText(context, "Kolom JSON Restore kosong!", Toast.LENGTH_SHORT).show()
                                return@BentoButton
                            }
                            scope.launch {
                                val success = viewModel.importBackupJson(
                                    jsonStr = restoreJsonStr,
                                    restoreCustomers = restoreCustomers,
                                    restoreTechnicians = restoreTechnicians,
                                    restoreParts = restoreParts,
                                    restoreRepairs = restoreRepairs,
                                    restoreTransactions = restoreTransactions,
                                    restoreUsers = restoreUsers,
                                    restoreEmployeeData = restoreEmployeeData
                                )
                                if (success) {
                                    Toast.makeText(context, "Data berhasil dipulihkan!", Toast.LENGTH_LONG).show()
                                    restoreJsonStr = ""
                                } else {
                                    Toast.makeText(context, "Format JSON tidak valid atau data gagal dipulihkan!", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        text = "Impor Data Terpilih",
                        icon = Icons.Default.Upload,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 3. RESET SECTION
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                shape = RadiusLarge
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("3. Reset Database", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("PERINGATAN: Tindakan ini akan menghapus data terpilih secara permanen. Lakukan backup terlebih dahulu!", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetRepairs, onCheckedChange = { resetRepairs = it })
                            Text("Reset Semua Tiket Servis", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetCustomers, onCheckedChange = { resetCustomers = it })
                            Text("Reset Semua Pelanggan", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetParts, onCheckedChange = { resetParts = it })
                            Text("Reset Semua Sparepart", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetTechnicians, onCheckedChange = { resetTechnicians = it })
                            Text("Reset Semua Teknisi", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetTransactions, onCheckedChange = { resetTransactions = it })
                            Text("Reset Semua Transaksi Kasir", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetUsers, onCheckedChange = { resetUsers = it })
                            Text("Reset Semua Pengguna (Kecuali Admin saat ini)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }

                    Button(
                        onClick = {
                            if (!resetRepairs && !resetCustomers && !resetParts && !resetTechnicians && !resetTransactions && !resetUsers) {
                                Toast.makeText(context, "Pilih setidaknya satu tabel data yang ingin direset!", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            showResetConfirm = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reset Tabel Terpilih", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 4. CSV IMPORT/EXPORT SECTION
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                shape = RadiusLarge
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Storage,
                            contentDescription = "CSV",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("4. Ekspor & Impor CSV", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        text = "Kelola data pelanggan, sparepart, tiket servis, dan transaksi kasir secara modular menggunakan format standard CSV (Excel-compatible).",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Divider(color = MaterialTheme.colorScheme.surfaceVariant)

                    // Table items mapping
                    val csvTables = listOf(
                        Triple("customers", "Pelanggan", Icons.Default.People),
                        Triple("spare_parts", "Sparepart / Inventaris", Icons.Default.Inventory),
                        Triple("repairs", "Tiket Servis", Icons.Default.Build),
                        Triple("transactions", "Transaksi Kasir", Icons.Default.ShoppingCart)
                    )

                    csvTables.forEach { (type, label, icon) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow, shape = RadiusMedium)
                                .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, shape = RadiusMedium)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // EXPORT BUTTON
                                OutlinedButton(
                                    onClick = {
                                        csvExportType = type
                                        createCsvLauncher.launch("fixplus_${type}.csv")
                                    },
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = "Ekspor", modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Ekspor", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                // IMPORT BUTTON
                                Button(
                                    onClick = {
                                        csvImportType = type
                                        openCsvLauncher.launch(arrayOf("text/comma-separated-values", "text/csv", "text/plain", "*/*"))
                                    },
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(Icons.Default.Upload, contentDescription = "Impor", modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Impor", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. GITHUB AUTO BACKUP DB SECTION
        item {
            GitHubBackupCard(viewModel = viewModel)
        }
    }

    if (showResetConfirm) {
        var isResetting by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!isResetting) showResetConfirm = false },
            title = { Text("Konfirmasi Reset Database", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        if (isResetting) {
                            "Sedang menghapus data dari perangkat dan cloud Firebase. Mohon tunggu..."
                        } else {
                            "Apakah Anda benar-benar yakin ingin menghapus seluruh data pada tabel yang Anda pilih (lokal dan cloud Firebase)? Tindakan ini permanen dan tidak dapat dibatalkan."
                        }
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isResetting,
                    onClick = {
                        scope.launch {
                            isResetting = true
                            val result = viewModel.resetDatabase(
                                resetRepairs = resetRepairs,
                                resetCustomers = resetCustomers,
                                resetParts = resetParts,
                                resetTransactions = resetTransactions,
                                resetTechnicians = resetTechnicians,
                                resetUsers = resetUsers
                            )
                            isResetting = false
                            showResetConfirm = false
                            result.onSuccess { cloudCount ->
                                Toast.makeText(
                                    context,
                                    "Database lokal & cloud ($cloudCount data) berhasil dihapus!",
                                    Toast.LENGTH_LONG
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    "Data lokal dihapus, namun cloud gagal: ${err.localizedMessage ?: "Cek koneksi"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    if (isResetting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onError,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Menghapus...", color = MaterialTheme.colorScheme.onError)
                    } else {
                        Text("Ya, Reset Sekarang", color = MaterialTheme.colorScheme.onError)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isResetting,
                    onClick = { showResetConfirm = false }
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserManagementSettings(viewModel: AppViewModel) {
    val users by viewModel.users.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()

    var showAddUserDialog by remember { mutableStateOf(false) }
    var editUserId by remember { mutableStateOf(0) }
    var inputName by remember { mutableStateOf("") }
    var inputUsername by remember { mutableStateOf("") }
    var inputRole by remember { mutableStateOf("Kasir") }
    var inputPin by remember { mutableStateOf("") }

    var inputPermDashboard by remember { mutableStateOf(false) }
    var inputPermCashier by remember { mutableStateOf(true) }
    var inputPermServices by remember { mutableStateOf(true) }
    var inputPermInventory by remember { mutableStateOf(false) }
    var inputPermCustomers by remember { mutableStateOf(true) }
    var inputPermUsers by remember { mutableStateOf(false) }
    var inputPermSettings by remember { mutableStateOf(false) }
    var inputIsActive by remember { mutableStateOf(true) }

    val context = LocalContext.current
    var deleteConfirmTypeUser by remember { mutableStateOf<User?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Daftar Pengguna & Hak Akses",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
            )
            BentoButton(
                onClick = {
                    editUserId = 0
                    inputName = ""
                    inputUsername = ""
                    inputRole = "Kasir"
                    inputPin = ""
                    inputPermDashboard = false
                    inputPermCashier = true
                    inputPermServices = true
                    inputPermInventory = false
                    inputPermCustomers = true
                    inputPermUsers = false
                    inputPermSettings = false
                    inputIsActive = true
                    showAddUserDialog = true
                },
                text = "Tambah User",
                icon = Icons.Default.Add,
                modifier = Modifier.testTag("btn_add_user")
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(users, key = { it.id }) { u ->
                val isCurrentSessionUser = currentUser?.id == u.id
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("user_card_${u.id}"),
                    colors = CardDefaults.cardColors(
                        containerColor = if (u.isActive) MaterialTheme.colorScheme.surface else MaterialTheme.extendedColors.errorContainer
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (u.isActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    ),
                    shape = RadiusLarge
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = u.name,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (u.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.extendedColors.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (AppViewModel.isOwnerEmail(u.username)) {
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "OWNER",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (u.isActive) MaterialTheme.extendedColors.successContainer else MaterialTheme.colorScheme.error,
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (u.isActive) "Aktif" else "Nonaktif",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (u.isActive) MaterialTheme.extendedColors.onSuccessContainer else MaterialTheme.colorScheme.onError,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            val idLabel = if (u.username.contains("@")) "Gmail" else "Username"
                            val roleLabel = when {
                                AppViewModel.isOwnerEmail(u.username) -> "Owner (Admin)"
                                u.role.equals("Teknisi", ignoreCase = true) -> "Teknisi"
                                else -> u.role
                            }
                            Text(
                                "$idLabel: ${u.username} | Role: $roleLabel",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!u.isActive) {
                                Text(
                                    text = "Akses diblokir • Tidak dapat membuka aplikasi",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = when {
                                        isCurrentSessionUser -> "Sedang digunakan saat ini"
                                        com.example.util.PinHasher.hasSixDigitPin(u.pin, u.salt) -> "Gmail • PIN 6-digit aktif"
                                        else -> "Gmail • Belum atur PIN 6-digit"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCurrentSessionUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val linkedTech = technicians.firstOrNull {
                                (it.userEmail.isNotBlank() && it.userEmail.equals(u.username, ignoreCase = true)) ||
                                    it.name.equals(u.name, ignoreCase = true)
                            }
                            if (linkedTech != null) {
                                Text(
                                    text = "Teknisi #${linkedTech.id} • Tarif ${viewModel.formatCurrency(linkedTech.dailyRate)}/hari",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            
                            // Visual permissions chips list
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (u.permissionDashboard) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Laporan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (u.permissionCashier) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.extendedColors.infoContainer, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Kasir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onInfoContainer, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (u.permissionServices) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.extendedColors.warningContainer, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Servis", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onWarningContainer, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (u.permissionInventory) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Stok", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (u.permissionCustomers) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Pelanggan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (u.permissionUsers) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.extendedColors.errorContainer, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("User", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onErrorContainer, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (u.permissionSettings) {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Setting", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Switch(
                                checked = u.isActive,
                                onCheckedChange = { targetActive ->
                                    val errorMsg = viewModel.setUserActive(u, targetActive)
                                    if (errorMsg != null) {
                                        Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
                                    } else {
                                        val info = if (targetActive) {
                                            "Akun ${u.name} diaktifkan kembali."
                                        } else {
                                            "Akun ${u.name} dinonaktifkan & tidak bisa membuka aplikasi."
                                        }
                                        Toast.makeText(context, info, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.testTag("switch_user_active_${u.id}")
                            )

                            Row {
                                IconButton(
                                    onClick = {
                                        editUserId = u.id
                                        inputName = u.name
                                        inputUsername = u.username
                                        inputRole = u.role
                                        inputPin = ""
                                        inputPermDashboard = u.permissionDashboard
                                        inputPermCashier = u.permissionCashier
                                        inputPermServices = u.permissionServices
                                        inputPermInventory = u.permissionInventory
                                        inputPermCustomers = u.permissionCustomers
                                        inputPermUsers = u.permissionUsers
                                        inputPermSettings = u.permissionSettings
                                        inputIsActive = u.isActive
                                        showAddUserDialog = true
                                    },
                                    modifier = Modifier.testTag("btn_edit_user_${u.id}")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit")
                                }

                                IconButton(
                                    onClick = {
                                        val activeUser = currentUser
                                        if (AppViewModel.isOwnerEmail(u.username)) {
                                            Toast.makeText(context, "Akun Owner (${AppViewModel.OWNER_EMAIL}) tidak dapat dihapus!", Toast.LENGTH_SHORT).show()
                                        } else if (activeUser != null && u.id == activeUser.id) {
                                            Toast.makeText(context, "Anda tidak dapat menghapus akun Anda sendiri yang sedang aktif!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            deleteConfirmTypeUser = u
                                        }
                                    },
                                    enabled = !AppViewModel.isOwnerEmail(u.username),
                                    modifier = Modifier.testTag("btn_delete_user_${u.id}")
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Hapus",
                                        tint = if (AppViewModel.isOwnerEmail(u.username)) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f) else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddUserDialog) {
        AlertDialog(
            onDismissRequest = { showAddUserDialog = false },
            title = { Text(if (editUserId == 0) "Tambah Pengguna Baru" else "Edit Pengguna", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = inputName,
                        onValueChange = { inputName = it },
                        label = { Text("Nama Lengkap") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    )

                    val isEditingOwner = editUserId != 0 && AppViewModel.isOwnerEmail(inputUsername)
                    OutlinedTextField(
                        value = inputUsername,
                        onValueChange = { if (!isEditingOwner) inputUsername = it },
                        enabled = !isEditingOwner,
                        label = { Text("Email Gmail") },
                        placeholder = { Text("contoh@gmail.com") },
                        supportingText = {
                            Text(
                                text = if (isEditingOwner) {
                                    "Email Owner utama terkunci dan selalu memiliki akses Admin penuh."
                                } else {
                                    "Hanya alamat Gmail yang ditambahkan di sini yang dapat masuk ke aplikasi."
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_dialog_user_email"),
                        shape = RadiusMedium
                    )

                    // Role Selector
                    Text("Pilih Peran Utama (Role):", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = inputRole == "Kasir",
                                onClick = {
                                    inputRole = "Kasir"
                                    if (editUserId == 0) {
                                        inputPermDashboard = false
                                        inputPermCashier = true
                                        inputPermServices = true
                                        inputPermInventory = false
                                        inputPermCustomers = true
                                        inputPermUsers = false
                                        inputPermSettings = false
                                    }
                                }
                            )
                            Text("Kasir")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = inputRole.equals("Teknisi", ignoreCase = true),
                                onClick = {
                                    inputRole = "Teknisi"
                                    if (editUserId == 0) {
                                        inputPermDashboard = false
                                        inputPermCashier = false
                                        inputPermServices = true
                                        inputPermInventory = true
                                        inputPermCustomers = false
                                        inputPermUsers = false
                                        inputPermSettings = false
                                    }
                                }
                            )
                            Text("Teknisi")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = inputRole == "Admin", onClick = { inputRole = "Admin" })
                            Text("Admin")
                        }
                    }

                    var showUserPin by remember(editUserId, showAddUserDialog) { mutableStateOf(false) }
                    OutlinedTextField(
                        value = inputPin,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }
                            if (digits.length <= com.example.util.PinHasher.PIN_LENGTH) inputPin = digits
                        },
                        label = {
                            Text(
                                if (editUserId == 0) "PIN Keamanan 6-Digit (Opsional)"
                                else "PIN Baru 6-Digit (Opsional)"
                            )
                        },
                        placeholder = {
                            Text(
                                if (editUserId == 0) "Kosongkan agar user buat PIN sendiri"
                                else "Kosongkan jika tetap pakai PIN lama"
                            )
                        },
                        supportingText = {
                            Text(
                                text = if (editUserId == 0) {
                                    "Opsional. Jika kosong, pengguna akan diminta membuat PIN 6 angka saat pertama login Gmail."
                                } else {
                                    "PIN lama terenkripsi. Isi 6 angka baru hanya jika ingin mengganti PIN."
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        visualTransformation = if (showUserPin) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showUserPin = !showUserPin }) {
                                Icon(
                                    imageVector = if (showUserPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showUserPin) "Sembunyikan PIN" else "Tampilkan PIN"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_dialog_user_pin"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RadiusMedium
                    )

                    Divider()

                    // Individual Permissions Checklist
                    Text("Pengaturan Hak Akses:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermDashboard = !inputPermDashboard }) {
                            Checkbox(checked = inputPermDashboard, onCheckedChange = { inputPermDashboard = it })
                            Text("Akses Dashboard & Laporan", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermCashier = !inputPermCashier }) {
                            Checkbox(checked = inputPermCashier, onCheckedChange = { inputPermCashier = it })
                            Text("Akses Kasir & POS", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermServices = !inputPermServices }) {
                            Checkbox(checked = inputPermServices, onCheckedChange = { inputPermServices = it })
                            Text("Akses Tiket Servis", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermInventory = !inputPermInventory }) {
                            Checkbox(checked = inputPermInventory, onCheckedChange = { inputPermInventory = it })
                            Text("Akses Inventaris & Sparepart", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermCustomers = !inputPermCustomers }) {
                            Checkbox(checked = inputPermCustomers, onCheckedChange = { inputPermCustomers = it })
                            Text("Akses Data Pelanggan", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermUsers = !inputPermUsers }) {
                            Checkbox(checked = inputPermUsers, onCheckedChange = { inputPermUsers = it })
                            Text("Akses Pengaturan & User", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermSettings = !inputPermSettings }) {
                            Checkbox(checked = inputPermSettings, onCheckedChange = { inputPermSettings = it })
                            Text("Akses Menu Setting", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    HorizontalDivider()

                    Surface(
                        color = if (inputIsActive) MaterialTheme.extendedColors.successContainer else MaterialTheme.extendedColors.errorContainer,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (inputIsActive) "Status Akun: Aktif" else "Status Akun: Nonaktif",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (inputIsActive) MaterialTheme.extendedColors.onSuccessContainer else MaterialTheme.extendedColors.onErrorContainer
                                )
                                Text(
                                    text = if (inputIsActive) "Pengguna dapat masuk dan memakai aplikasi" else "Pengguna diblokir dan tidak dapat membuka aplikasi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (inputIsActive) MaterialTheme.extendedColors.onSuccessContainer.copy(alpha = 0.8f) else MaterialTheme.extendedColors.onErrorContainer.copy(alpha = 0.8f)
                                )
                            }
                            Switch(
                                checked = inputIsActive,
                                onCheckedChange = { wantActive ->
                                    if (!wantActive && editUserId != 0 && currentUser?.id == editUserId) {
                                        Toast.makeText(context, "Anda tidak dapat menonaktifkan akun Anda sendiri yang sedang aktif!", Toast.LENGTH_SHORT).show()
                                    } else if (!wantActive && editUserId != 0 && inputRole == "Admin" && users.count { it.role == "Admin" && it.isActive && it.id != editUserId } == 0) {
                                        Toast.makeText(context, "Minimal harus ada 1 Admin aktif!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        inputIsActive = wantActive
                                    }
                                },
                                modifier = Modifier.testTag("switch_dialog_user_active")
                            )
                        }
                    }
                }
            },
            confirmButton = {
                BentoButton(
                    onClick = {
                        val trimmedName = inputName.trim()
                        val trimmedUsername = inputUsername.trim().let {
                            if (it.contains("@")) it.lowercase(java.util.Locale.ROOT) else it
                        }
                        val trimmedPin = inputPin.trim()
                        if (trimmedName.isEmpty() || trimmedUsername.isEmpty()) {
                            Toast.makeText(context, "Nama lengkap dan email Gmail wajib diisi!", Toast.LENGTH_SHORT).show()
                            return@BentoButton
                        }
                        val pinValid = trimmedPin.isEmpty() || (trimmedPin.length == com.example.util.PinHasher.PIN_LENGTH && trimmedPin.all { it.isDigit() })
                        if (!pinValid) {
                            Toast.makeText(context, "PIN wajib berupa 6 angka!", Toast.LENGTH_SHORT).show()
                            return@BentoButton
                        }
                        viewModel.saveUser(
                            id = editUserId,
                            name = trimmedName,
                            username = trimmedUsername,
                            role = inputRole,
                            pin = trimmedPin,
                            permissionDashboard = inputPermDashboard,
                            permissionCashier = inputPermCashier,
                            permissionServices = inputPermServices,
                            permissionInventory = inputPermInventory,
                            permissionCustomers = inputPermCustomers,
                            permissionUsers = inputPermUsers,
                            permissionSettings = inputPermSettings,
                            isActive = inputIsActive
                        )
                        val feedback = when {
                            editUserId == 0 -> "Pengguna baru berhasil ditambahkan."
                            trimmedPin.isNotEmpty() -> "Data dan PIN pengguna berhasil diperbarui."
                            else -> "Data pengguna berhasil diperbarui."
                        }
                        Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show()
                        showAddUserDialog = false
                    },
                    text = "Simpan"
                )
            },
            dismissButton = {
                TextButton(onClick = { showAddUserDialog = false }) {
                    Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (deleteConfirmTypeUser != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmTypeUser = null },
            title = { Text("Hapus Pengguna", fontWeight = FontWeight.Bold) },
            text = { Text("Apakah Anda yakin ingin menghapus pengguna \"${deleteConfirmTypeUser?.name}\"? Tindakan ini permanen.") },
            confirmButton = {
                Button(
                    onClick = {
                        val user = deleteConfirmTypeUser
                        if (user != null) {
                            viewModel.deleteUser(user)
                        }
                        deleteConfirmTypeUser = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus", color = MaterialTheme.colorScheme.onError, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTypeUser = null }) {
                    Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

@Composable
fun UserSwitchDialog(viewModel: AppViewModel, onDismiss: () -> Unit) {
    val activeUser by viewModel.currentUser.collectAsState()
    var switchError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp),
            shape = RadiusXLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "Akun aktif",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )

                    Text(
                        text = "Ganti Akun Google",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (activeUser != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RadiusLarge,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = activeUser!!.name,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeUser!!.username,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Peran: ${activeUser!!.role}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }

                    if (!switchError.isNullOrBlank()) {
                        Text(
                            text = switchError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }

                    com.example.ui.feature.auth.GoogleSignInActionButton(
                        viewModel = viewModel,
                        buttonText = "Ganti Akun dengan Google",
                        clearExistingSelection = true,
                        testTagName = "btn_switch_google_account",
                        onSuccess = { user ->
                            switchError = null
                            Toast.makeText(context, "Masuk sebagai ${user.name}", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        onError = { msg -> switchError = msg }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RadiusMedium
                    ) {
                        Text("Tutup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            viewModel.logout()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_dialog_logout"),
                        shape = RadiusMedium,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Keluar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun RollbackAdminAuthDialog(viewModel: AppViewModel, onSuccess: () -> Unit, onDismiss: () -> Unit) {
    val users by viewModel.users.collectAsState()
    val adminUsers = users.filter { it.role == "Admin" && it.isActive }
    
    var selectedUser by remember { mutableStateOf<User?>(null) }
    if (selectedUser == null && adminUsers.isNotEmpty()) {
        selectedUser = adminUsers.first()
    }
    
    var pinInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Otorisasi Admin Diperlukan",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    Text(
                        text = "Menurunkan (rollback) status tiket servis memerlukan persetujuan Administrator. Silakan pilih akun dan masukkan PIN Admin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    var expanded by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { expanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusMedium
                        ) {
                            Text("Admin: ${selectedUser?.name ?: "Pilih"}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            adminUsers.forEach { u ->
                                DropdownMenuItem(
                                    text = { Text(u.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        selectedUser = u
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                    
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4) pinInput = it },
                        label = { Text("PIN 4-Digit") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RadiusMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RadiusMedium
                    ) {
                        Text("Batal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    BentoButton(
                        onClick = {
                            val u = selectedUser
                            val isPinValid = if (u == null) {
                                false
                            } else if (u.salt.isEmpty()) {
                                u.pin == pinInput
                            } else {
                                com.example.util.PinHasher.hash(pinInput, u.salt) == u.pin
                            }
                            if (u != null && u.isActive && isPinValid) {
                                onSuccess()
                            } else {
                                Toast.makeText(context, "PIN Admin Salah atau Akun Nonaktif!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        text = "Setujui",
                        enabled = pinInput.length >= 4,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun CustomerSelectionDialog(
    viewModel: AppViewModel,
    onSelect: (Customer) -> Unit,
    onAddNewCustomer: (String, String) -> Unit, // name, phone
    onSelectGeneral: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val customers by viewModel.customers.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }
    
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    
    val filtered = remember(searchQuery, customers) {
        if (searchQuery.isEmpty()) customers else {
            customers.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                it.phone.contains(searchQuery)
            }
        }
    }
    
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (showAddForm) "Tambah Pelanggan Baru" else "Pilih Pelanggan",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                if (!showAddForm) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari nama atau nomor HP...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RadiusMedium
                    )
                    
                    Button(
                        onClick = { 
                            newName = searchQuery
                            showAddForm = true 
                        },
                        modifier = Modifier.fillMaxWidth().testTag("dialog_add_customer_btn"),
                        shape = RadiusMedium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer, 
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buat Pelanggan Baru", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (onSelectGeneral != null) {
                        OutlinedButton(
                            onClick = onSelectGeneral,
                            modifier = Modifier.fillMaxWidth().testTag("select_general_customer_btn"),
                            shape = RadiusMedium
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Tanpa Data Pelanggan (Umum)", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    
                    Divider(color = MaterialTheme.colorScheme.surfaceVariant)
                    
                    if (filtered.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("Tidak ada pelanggan ditemukan", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filtered, key = { it.id }) { cust ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelect(cust) },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                    shape = RadiusMedium
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(cust.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(cust.phone.ifBlank { "Tanpa No. HP" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = { Text("Nama Pelanggan") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RadiusMedium
                        )
                        
                        OutlinedTextField(
                            value = newPhone,
                            onValueChange = { newPhone = it },
                            label = { Text("No WhatsApp / HP (Opsional)") },
                            modifier = Modifier.fillMaxWidth().testTag("dialog_customer_phone_input"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RadiusMedium
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showAddForm) {
                        OutlinedButton(
                            onClick = { showAddForm = false },
                            modifier = Modifier.weight(1f),
                            shape = RadiusMedium
                        ) {
                            Text("Kembali", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        BentoButton(
                            onClick = {
                                if (newName.trim().isEmpty()) {
                                    Toast.makeText(context, "Nama pelanggan wajib diisi!", Toast.LENGTH_SHORT).show()
                                    return@BentoButton
                                }
                                onAddNewCustomer(newName.trim(), newPhone.trim())
                            },
                            text = "Simpan & Pilih",
                            modifier = Modifier.weight(1f).testTag("dialog_save_customer_btn")
                        )
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusMedium,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Text("Tutup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

fun generateTransactionReceiptBitmap(receipt: Transaction, viewModel: AppViewModel): Bitmap {
    val repair = receipt.repairRecordId?.let { repairId ->
        runBlocking {
            AppDatabase.getDatabase(viewModel.getApplication()).appDao().getRepairById(repairId)
        }
    }
    val tracking = if (repair != null) {
        val trackingLink = viewModel.resolveTrackingLink(repair)
        val qr = if (trackingLink.isOnlineUrl) viewModel.generateTrackingQrBitmap(repair, 440) else null
        val hint = if (trackingLink.isOnlineUrl) "Scan QR untuk pantau progres online" else "Tunjukkan kode ini saat mengambil HP"
        val links = trackingLink.displayLinkItems().map { it.second }.take(2)
        val ticketCode = repair.serviceId
        ReceiptTracking(qr = qr, hint = hint, links = links, ticketCode = ticketCode)
    } else {
        null
    }

    val parsedItems = parseReceiptItems(receipt.itemsJson)
    val receiptLines = parsedItems.map { item ->
        ReceiptLine(
            name = item.name,
            sub = "${item.qty} x ${viewModel.formatCurrency(item.price)}",
            amount = viewModel.formatCurrency(item.price * item.qty)
        )
    }

    val (chip, chipText) = when (receipt.paymentStatus) {
        PaymentStatus.LUNAS -> Pair(ReceiptChip.LUNAS, "LUNAS")
        PaymentStatus.DP_SEBAGIAN -> Pair(ReceiptChip.DP, "DP SEBAGIAN")
        PaymentStatus.BON_PIUTANG -> Pair(ReceiptChip.BON, "BON / PIUTANG")
    }

    val summaryRows = mutableListOf<ReceiptRow>()
    summaryRows.add(ReceiptRow("Subtotal", viewModel.formatCurrency(receipt.subtotal)))
    if (receipt.discount > 0) {
        summaryRows.add(ReceiptRow("Diskon", "- " + viewModel.formatCurrency(receipt.discount)))
    }

    val downPayment = if (receipt.paymentStatus == PaymentStatus.DP_SEBAGIAN || (receipt.paidAmount < receipt.grandTotal && receipt.paidAmount > 0)) receipt.paidAmount else 0.0
    if (downPayment > 0.0) {
        summaryRows.add(ReceiptRow("Uang Muka (DP)", viewModel.formatCurrency(downPayment)))
        val sisaBayar = (receipt.grandTotal - downPayment).coerceAtLeast(0.0)
        summaryRows.add(ReceiptRow("Sisa Bayar", viewModel.formatCurrency(sisaBayar)))
    } else {
        summaryRows.add(ReceiptRow("Dibayar", viewModel.formatCurrency(receipt.paidAmount)))
        if (receipt.changeAmount > 0) {
            summaryRows.add(ReceiptRow("Kembalian", viewModel.formatCurrency(receipt.changeAmount)))
        }
    }

    val footerRows = listOf(
        ReceiptRow("Metode Pembayaran", receipt.paymentMethod),
        ReceiptRow("Kasir", receipt.createdBy)
    )

    val receiptModel = ReceiptModel(
        shopName = viewModel.shopName.value,
        shopAddress = viewModel.shopAddress.value,
        shopPhone = viewModel.shopPhone.value,
        title = null,
        chipText = chipText,
        chip = chip,
        number = receipt.invoiceNumber,
        dateText = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(receipt.timestamp)),
        partyLabel = "Pelanggan",
        partyName = receipt.customerName,
        lines = receiptLines,
        summary = summaryRows,
        totalLabel = "Total Bayar",
        totalValue = viewModel.formatCurrency(receipt.grandTotal),
        footerRows = footerRows,
        footer = viewModel.shopFooter.value,
        tracking = tracking
    )

    return renderReceiptBitmap(receiptModel)
}

fun saveReceiptToGallery(context: android.content.Context, receipt: Transaction, viewModel: AppViewModel) {
    try {
        val bitmap = generateTransactionReceiptBitmap(receipt, viewModel)

        val filename = "FixPlus_Receipt_${receipt.invoiceNumber}.png"
        val contentValues = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/png")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/FixPlus")
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            Toast.makeText(context, "Struk berhasil disimpan ke Galeri Foto!", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, "Gagal menyimpan ke Galeri.", Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

fun shareReceiptAsPng(context: Context, receipt: Transaction, viewModel: AppViewModel) {
    try {
        val bitmap = generateTransactionReceiptBitmap(receipt, viewModel)
        val file = File(context.cacheDir, "receipts/FixPlus_${receipt.invoiceNumber}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shopName = viewModel.shopName.value
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "Struk ${receipt.invoiceNumber} dari $shopName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val shareIntent = Intent.createChooser(sendIntent, "Bagikan Struk Melalui").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(shareIntent)
    } catch (e: Exception) {
        Toast.makeText(context, "Gagal membagikan struk: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

fun shareReceiptText(context: android.content.Context, receipt: Transaction, viewModel: AppViewModel) {
    try {
        val parsedItems = parseReceiptItems(receipt.itemsJson)
        val sName = viewModel.shopName.value
        val sAddress = viewModel.shopAddress.value
        val sPhone = viewModel.shopPhone.value
        val sFooter = viewModel.shopFooter.value

        val sb = java.lang.StringBuilder()
        sb.append("========= ${sName.uppercase()} =========\n")
        sb.append("$sAddress\n")
        sb.append("Telp/WA: $sPhone\n")
        sb.append("----------------------------------------\n")
        sb.append("Struk Pembayaran / Nota\n")
        sb.append("No Nota:    ${receipt.invoiceNumber}\n")
        sb.append("Pelanggan:  ${receipt.customerName}\n")
        sb.append("Metode:     ${receipt.paymentMethod}\n")
        val kasirName = viewModel.currentUser.value?.name ?: "System"
        sb.append("Dibuat Oleh: $kasirName\n")
        sb.append("Tanggal:    ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(receipt.timestamp))}\n")
        sb.append("----------------------------------------\n")
        parsedItems.forEach { item ->
            sb.append("${item.name}\n")
            sb.append("  ${item.qty} x ${viewModel.formatCurrency(item.price)} = ${viewModel.formatCurrency(item.price * item.qty)}\n")
        }
        sb.append("----------------------------------------\n")
        sb.append("Subtotal:       ${viewModel.formatCurrency(receipt.subtotal)}\n")
        if (receipt.discount > 0) {
            sb.append("Diskon:         -${viewModel.formatCurrency(receipt.discount)}\n")
        }
        sb.append("Total Bayar:    ${viewModel.formatCurrency(receipt.grandTotal)}\n")
        sb.append("Dibayar:        ${viewModel.formatCurrency(receipt.paidAmount)}\n")
        sb.append("Kembalian:      ${viewModel.formatCurrency(receipt.changeAmount)}\n")
        sb.append("----------------------------------------\n")
        sb.append("$sFooter\n")
        sb.append("Barang servis digaransi 1 bulan.\n")
        sb.append("========================================\n")

        val sendIntent = android.content.Intent().apply {
            action = android.content.Intent.ACTION_SEND
            putExtra(android.content.Intent.EXTRA_TEXT, sb.toString())
            type = "text/plain"
        }
        val shareIntent = android.content.Intent.createChooser(sendIntent, "Bagikan Struk Melalui")
        context.startActivity(shareIntent)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Gagal membagikan: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun PeriodicReportTab(
    viewModel: AppViewModel,
    isTablet: Boolean,
    transactions: List<com.example.data.Transaction>,
    repairs: List<com.example.data.RepairRecord>
) {
    var periodType by remember { mutableStateOf("Bulanan") }
    val selectedDayCal = remember { mutableStateOf(Calendar.getInstance()) }
    var selectedReportMonthIdx by remember { mutableStateOf(Calendar.getInstance().get(Calendar.MONTH)) }
    var selectedReportYear by remember { mutableStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    var selectedReportYearTahunan by remember { mutableStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    
    val customStartDateCal = remember { mutableStateOf(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -7) }) }
    val customEndDateCal = remember { mutableStateOf(Calendar.getInstance()) }
    
    var chartViewType by remember { mutableStateOf("Keuangan") }
    var activeDataPoint by remember { mutableStateOf<ReportDataPoint?>(null) }

    val cashDrawerSessions by viewModel.cashDrawerSessions.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val shopName by viewModel.shopName.collectAsState()

    val (startTimestamp, endTimestamp) = remember(periodType, selectedDayCal.value, selectedReportMonthIdx, selectedReportYear, selectedReportYearTahunan, customStartDateCal.value, customEndDateCal.value) {
        val start: Long
        val end: Long
        val cal = Calendar.getInstance()
        when (periodType) {
            "Harian" -> {
                val c = selectedDayCal.value.clone() as Calendar
                c.set(Calendar.HOUR_OF_DAY, 0)
                c.set(Calendar.MINUTE, 0)
                c.set(Calendar.SECOND, 0)
                c.set(Calendar.MILLISECOND, 0)
                start = c.timeInMillis
                
                c.set(Calendar.HOUR_OF_DAY, 23)
                c.set(Calendar.MINUTE, 59)
                c.set(Calendar.SECOND, 59)
                c.set(Calendar.MILLISECOND, 999)
                end = c.timeInMillis
            }
            "Bulanan" -> {
                cal.set(Calendar.YEAR, selectedReportYear)
                cal.set(Calendar.MONTH, selectedReportMonthIdx)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                start = cal.timeInMillis
                
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                end = cal.timeInMillis
            }
            "Tahunan" -> {
                cal.set(Calendar.YEAR, selectedReportYearTahunan)
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                start = cal.timeInMillis
                
                cal.set(Calendar.MONTH, Calendar.DECEMBER)
                cal.set(Calendar.DAY_OF_MONTH, 31)
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                end = cal.timeInMillis
            }
            else -> {
                val cS = customStartDateCal.value.clone() as Calendar
                cS.set(Calendar.HOUR_OF_DAY, 0)
                cS.set(Calendar.MINUTE, 0)
                cS.set(Calendar.SECOND, 0)
                cS.set(Calendar.MILLISECOND, 0)
                start = cS.timeInMillis
                
                val cE = customEndDateCal.value.clone() as Calendar
                cE.set(Calendar.HOUR_OF_DAY, 23)
                cE.set(Calendar.MINUTE, 59)
                cE.set(Calendar.SECOND, 59)
                cE.set(Calendar.MILLISECOND, 999)
                end = cE.timeInMillis
            }
        }
        Pair(start, end)
    }

    val rangeTransactions = remember(transactions, startTimestamp, endTimestamp) {
        transactions.filter { !it.isVoided && it.timestamp in startTimestamp..endTimestamp }
    }
    val rangeRepairs = remember(repairs, startTimestamp, endTimestamp) {
        repairs.filter { 
            (it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL) && 
            (it.completedAt ?: it.updatedAt) in startTimestamp..endTimestamp 
        }
    }

    // Full finalized repairs in range for percentage calculation
    val rangeAllFinalizedRepairs = remember(repairs, startTimestamp, endTimestamp) {
        repairs.filter {
            val isFinal = it.status == RepairStatus.SELESAI || it.status.isFinal
            val time = it.completedAt ?: it.updatedAt
            isFinal && time in startTimestamp..endTimestamp
        }
    }

    val dataPoints = remember(periodType, startTimestamp, endTimestamp, transactions, repairs, selectedReportMonthIdx, selectedReportYear, selectedReportYearTahunan, customStartDateCal.value, customEndDateCal.value) {
        val list = mutableListOf<ReportDataPoint>()
        val cal = Calendar.getInstance()
        
        when (periodType) {
            "Harian" -> {
                for (hour in 0..23 step 2) {
                    val slotStart = hour
                    val slotEnd = hour + 2
                    val label = String.format("%02d:00", hour)
                    
                    val slotTxs = rangeTransactions.filter {
                        cal.timeInMillis = it.timestamp
                        cal.get(Calendar.HOUR_OF_DAY) in slotStart until slotEnd
                    }
                    val slotReps = rangeRepairs.filter {
                        cal.timeInMillis = it.completedAt ?: it.updatedAt
                        cal.get(Calendar.HOUR_OF_DAY) in slotStart until slotEnd
                    }
                    
                    val omset = slotTxs.sumOf { it.grandTotal }
                    val cost = slotTxs.sumOf { t ->
                        parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
                    }
                    val profit = omset - cost
                    
                    list.add(
                        ReportDataPoint(
                            label = label,
                            omset = omset,
                            profit = profit,
                            servisanCount = slotReps.size,
                            fullDateLabel = String.format("Jam %02d:00 - %02d:00", slotStart, slotEnd)
                        )
                    )
                }
            }
            "Bulanan" -> {
                cal.timeInMillis = startTimestamp
                val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                for (day in 1..maxDays) {
                    val label = String.format("%02d", day)
                    val slotTxs = rangeTransactions.filter {
                        cal.timeInMillis = it.timestamp
                        cal.get(Calendar.DAY_OF_MONTH) == day
                    }
                    val slotReps = rangeRepairs.filter {
                        cal.timeInMillis = it.completedAt ?: it.updatedAt
                        cal.get(Calendar.DAY_OF_MONTH) == day
                    }
                    
                    val omset = slotTxs.sumOf { it.grandTotal }
                    val cost = slotTxs.sumOf { t ->
                        parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
                    }
                    val profit = omset - cost
                    
                    list.add(
                        ReportDataPoint(
                            label = label,
                            omset = omset,
                            profit = profit,
                            servisanCount = slotReps.size,
                            fullDateLabel = "Tanggal $day"
                        )
                    )
                }
            }
            "Tahunan" -> {
                val monthsAbbr = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Ags", "Sep", "Okt", "Nov", "Des")
                val monthNames = listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
                for (mIdx in 0..11) {
                    val slotTxs = rangeTransactions.filter {
                        cal.timeInMillis = it.timestamp
                        cal.get(Calendar.MONTH) == mIdx
                    }
                    val slotReps = rangeRepairs.filter {
                        cal.timeInMillis = it.completedAt ?: it.updatedAt
                        cal.get(Calendar.MONTH) == mIdx
                    }
                    
                    val omset = slotTxs.sumOf { it.grandTotal }
                    val cost = slotTxs.sumOf { t ->
                        parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
                    }
                    val profit = omset - cost
                    
                    list.add(
                        ReportDataPoint(
                            label = monthsAbbr[mIdx],
                            omset = omset,
                            profit = profit,
                            servisanCount = slotReps.size,
                            fullDateLabel = monthNames[mIdx] + " " + selectedReportYearTahunan
                        )
                    )
                }
            }
            else -> {
                val diffMillis = endTimestamp - startTimestamp
                val diffDays = (diffMillis / (1000 * 60 * 60 * 24)).toInt() + 1
                
                val dayFormat = SimpleDateFormat("dd MMM", Locale("id", "ID"))
                val fullDateFormat = SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID"))
                val monthFormat = SimpleDateFormat("MMM yyyy", Locale("id", "ID"))
                
                val cRunner = Calendar.getInstance().apply { timeInMillis = startTimestamp }
                
                if (diffDays <= 31) {
                    for (i in 0 until diffDays) {
                        val dStart = cRunner.timeInMillis
                        val dEnd = dStart + 24 * 60 * 60 * 1000 - 1
                        
                        val label = dayFormat.format(cRunner.time)
                        val fullLabel = fullDateFormat.format(cRunner.time)
                        
                        val slotTxs = rangeTransactions.filter { it.timestamp in dStart..dEnd }
                        val slotReps = rangeRepairs.filter { (it.completedAt ?: it.updatedAt) in dStart..dEnd }
                        
                        val omset = slotTxs.sumOf { it.grandTotal }
                        val cost = slotTxs.sumOf { t ->
                            parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
                        }
                        val profit = omset - cost
                        
                        list.add(
                            ReportDataPoint(
                                label = label,
                                omset = omset,
                                profit = profit,
                                servisanCount = slotReps.size,
                                fullDateLabel = fullLabel
                            )
                        )
                        cRunner.add(Calendar.DAY_OF_YEAR, 1)
                    }
                } else {
                    while (cRunner.timeInMillis < endTimestamp) {
                        val mStart = cRunner.timeInMillis
                        val cTemp = cRunner.clone() as Calendar
                        cTemp.set(Calendar.DAY_OF_MONTH, cTemp.getActualMaximum(Calendar.DAY_OF_MONTH))
                        cTemp.set(Calendar.HOUR_OF_DAY, 23)
                        cTemp.set(Calendar.MINUTE, 59)
                        cTemp.set(Calendar.SECOND, 59)
                        val mEnd = cTemp.timeInMillis
                        
                        val label = monthFormat.format(cRunner.time)
                        
                        val slotTxs = rangeTransactions.filter { it.timestamp in mStart..mEnd }
                        val slotReps = rangeRepairs.filter { (it.completedAt ?: it.updatedAt) in mStart..mEnd }
                        
                        val omset = slotTxs.sumOf { it.grandTotal }
                        val cost = slotTxs.sumOf { t ->
                            parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
                        }
                        val profit = omset - cost
                        
                        list.add(
                            ReportDataPoint(
                                label = label,
                                omset = omset,
                                profit = profit,
                                servisanCount = slotReps.size,
                                fullDateLabel = label
                            )
                        )
                        cRunner.add(Calendar.MONTH, 1)
                        cRunner.set(Calendar.DAY_OF_MONTH, 1)
                    }
                }
            }
        }
        list
    }

    val totalOmsetSum = rangeTransactions.sumOf { it.grandTotal }
    val totalCostSum = rangeTransactions.sumOf { t ->
        parseReceiptItems(t.itemsJson).sumOf { it.costPrice * it.qty }
    }
    val totalProfitSum = totalOmsetSum - totalCostSum
    val totalRepairsCompletedCount = rangeRepairs.size

    // Average statistics calculations
    val totalDaysInRange = remember(periodType, startTimestamp, endTimestamp, dataPoints) {
        when (periodType) {
            "Harian" -> 1.0
            "Bulanan" -> dataPoints.size.toDouble().coerceAtLeast(1.0)
            "Tahunan" -> 12.0
            else -> {
                val diff = endTimestamp - startTimestamp
                ((diff / (1000 * 60 * 60 * 24)) + 1).toDouble().coerceAtLeast(1.0)
            }
        }
    }

    val averageOmset = totalOmsetSum / totalDaysInRange
    val averageProfit = totalProfitSum / totalDaysInRange
    val averageTxSize = if (rangeTransactions.isNotEmpty()) totalOmsetSum / rangeTransactions.size else 0.0

    // Top Damage Analysis (with range filter, falls back to all repairs)
    val topDamages = remember(repairs, startTimestamp, endTimestamp, periodType) {
        val listToAnalyze = if (rangeAllFinalizedRepairs.isNotEmpty()) rangeAllFinalizedRepairs else repairs
        listToAnalyze.filter { it.damageDescription.isNotBlank() }
            .groupBy { it.damageDescription.trim().lowercase(Locale.ROOT).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() } }
            .mapValues { it.value.size }
            .toList()
            .sortedByDescending { it.second }
            .take(5)
    }

    // Top Device Brand/Model Analysis
    val topDevices = remember(repairs, startTimestamp, endTimestamp, periodType) {
        val listToAnalyze = if (rangeAllFinalizedRepairs.isNotEmpty()) rangeAllFinalizedRepairs else repairs
        listToAnalyze.filter { it.deviceModel.isNotBlank() }
            .groupBy { it.deviceModel.trim() }
            .mapValues { it.value.size }
            .toList()
            .sortedByDescending { it.second }
            .take(5)
    }

    // Success & Failure percentage analysis
    val statsRepairsSource = if (rangeAllFinalizedRepairs.isNotEmpty()) rangeAllFinalizedRepairs else repairs
    val totalFinalizedCount = statsRepairsSource.size
    val successCount = statsRepairsSource.count { it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL }
    val tidakBisaCount = statsRepairsSource.count { it.status == RepairStatus.TIDAK_BISA }
    val customerBatalCount = statsRepairsSource.count { it.status == RepairStatus.DIBATALKAN }

    val successPercent = if (totalFinalizedCount > 0) (successCount.toDouble() / totalFinalizedCount) * 100.0 else 0.0
    val tidakBisaPercent = if (totalFinalizedCount > 0) (tidakBisaCount.toDouble() / totalFinalizedCount) * 100.0 else 0.0
    val cancelledPercent = if (totalFinalizedCount > 0) (customerBatalCount.toDouble() / totalFinalizedCount) * 100.0 else 0.0

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            shape = RadiusXLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Filter Rentang Laporan Berkala",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Harian", "Bulanan", "Tahunan", "Kustom").forEach { type ->
                        val isSelected = periodType == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RadiusSmall)
                                .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { 
                                    periodType = type 
                                    activeDataPoint = null
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = type,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Card(
            shape = RadiusXLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val context = androidx.compose.ui.platform.LocalContext.current
                
                when (periodType) {
                    "Harian" -> {
                        Text("Pilih Hari", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clone = selectedDayCal.value.clone() as Calendar
                                    clone.add(Calendar.DAY_OF_YEAR, -1)
                                    selectedDayCal.value = clone
                                    activeDataPoint = null
                                },
                                shape = RadiusSmall,
                                modifier = Modifier.size(40.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Sebelumnya")
                            }
                            
                            val dateSetListener = DatePickerDialog.OnDateSetListener { _, y, m, d ->
                                val clone = Calendar.getInstance()
                                clone.set(y, m, d)
                                selectedDayCal.value = clone
                                activeDataPoint = null
                            }
                            
                            val datePickerDialog = DatePickerDialog(
                                context,
                                dateSetListener,
                                selectedDayCal.value.get(Calendar.YEAR),
                                selectedDayCal.value.get(Calendar.MONTH),
                                selectedDayCal.value.get(Calendar.DAY_OF_MONTH)
                            )
                            
                            Button(
                                onClick = { datePickerDialog.show() },
                                modifier = Modifier.weight(1f),
                                shape = RadiusSmall,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID")).format(selectedDayCal.value.time),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            
                            OutlinedButton(
                                onClick = {
                                    val clone = selectedDayCal.value.clone() as Calendar
                                    clone.add(Calendar.DAY_OF_YEAR, 1)
                                    selectedDayCal.value = clone
                                    activeDataPoint = null
                                },
                                shape = RadiusSmall,
                                modifier = Modifier.size(40.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Berikutnya")
                            }
                        }
                    }
                    "Bulanan" -> {
                        Text("Pilih Bulan & Tahun", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            var expM by remember { mutableStateOf(false) }
                            val indonesianMonths = listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
                            Box(modifier = Modifier.weight(1.5f)) {
                                OutlinedButton(
                                    onClick = { expM = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RadiusSmall
                                ) {
                                    Text(indonesianMonths[selectedReportMonthIdx], style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                                DropdownMenu(expanded = expM, onDismissRequest = { expM = false }) {
                                    indonesianMonths.forEachIndexed { idx, name ->
                                        DropdownMenuItem(
                                            text = { Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                selectedReportMonthIdx = idx
                                                expM = false
                                                activeDataPoint = null
                                            }
                                        )
                                    }
                                }
                            }
                            
                            var expY by remember { mutableStateOf(false) }
                            val currentYr = Calendar.getInstance().get(Calendar.YEAR)
                            val yrs = listOf(currentYr, currentYr - 1, currentYr - 2)
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(
                                    onClick = { expY = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RadiusSmall
                                ) {
                                    Text(selectedReportYear.toString(), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                                DropdownMenu(expanded = expY, onDismissRequest = { expY = false }) {
                                    yrs.forEach { y ->
                                        DropdownMenuItem(
                                            text = { Text(y.toString(), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) },
                                            onClick = {
                                                selectedReportYear = y
                                                expY = false
                                                activeDataPoint = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    "Tahunan" -> {
                        Text("Pilih Tahun Laporan", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        var expY by remember { mutableStateOf(false) }
                        val currentYr = Calendar.getInstance().get(Calendar.YEAR)
                        val yrs = listOf(currentYr, currentYr - 1, currentYr - 2)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { expY = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusSmall
                            ) {
                                Text("Tahun " + selectedReportYearTahunan.toString(), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(expanded = expY, onDismissRequest = { expY = false }) {
                                yrs.forEach { y ->
                                    DropdownMenuItem(
                                        text = { Text("Tahun $y", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) },
                                        onClick = {
                                            selectedReportYearTahunan = y
                                            expY = false
                                            activeDataPoint = null
                                        }
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Text("Pilih Rentang Waktu", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val sDatePicker = DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val clone = Calendar.getInstance()
                                    clone.set(y, m, d)
                                    customStartDateCal.value = clone
                                    activeDataPoint = null
                                },
                                customStartDateCal.value.get(Calendar.YEAR),
                                customStartDateCal.value.get(Calendar.MONTH),
                                customStartDateCal.value.get(Calendar.DAY_OF_MONTH)
                            )
                            
                            val eDatePicker = DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val clone = Calendar.getInstance()
                                    clone.set(y, m, d)
                                    customEndDateCal.value = clone
                                    activeDataPoint = null
                                },
                                customEndDateCal.value.get(Calendar.YEAR),
                                customEndDateCal.value.get(Calendar.MONTH),
                                customEndDateCal.value.get(Calendar.DAY_OF_MONTH)
                            )
                            
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mulai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(
                                    onClick = { sDatePicker.show() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(SimpleDateFormat("dd/MM/yyyy", Locale("id", "ID")).format(customStartDateCal.value.time), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                            
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Selesai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(
                                    onClick = { eDatePicker.show() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(SimpleDateFormat("dd/MM/yyyy", Locale("id", "ID")).format(customEndDateCal.value.time), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 1: Ringkasan Pendapatan Utama
        Card(
            shape = RadiusXLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ringkasan Pendapatan & Volume", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Omset (Pendapatan)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(viewModel.formatCurrency(totalOmsetSum), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Profit Bersih", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(viewModel.formatCurrency(totalProfitSum), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                    }
                }
                
                Divider(color = MaterialTheme.colorScheme.secondaryContainer)
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Jumlah Servis Selesai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$totalRepairsCompletedCount Unit", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Margin Profit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val marginPercent = if (totalOmsetSum > 0) (totalProfitSum / totalOmsetSum) * 100.0 else 0.0
                        Text("${String.format("%.1f", marginPercent)}%", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = if (marginPercent >= 15) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Card 2: INFO RATA-RATA (Averages)
        Card(
            shape = RadiusXLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Info Analisis Rata-Rata", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                
                val avgLabel = when (periodType) {
                    "Harian" -> "Per Jam"
                    "Bulanan" -> "Per Hari"
                    "Tahunan" -> "Per Bulan"
                    else -> "Per Hari"
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata Omset $avgLabel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(viewModel.formatCurrency(averageOmset), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata Profit $avgLabel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(viewModel.formatCurrency(averageProfit), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                    }
                }
                
                Divider(color = MaterialTheme.colorScheme.surfaceVariant)
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata per Transaksi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(viewModel.formatCurrency(averageTxSize), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata Volume Servis", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val avgReps = totalRepairsCompletedCount.toDouble() / totalDaysInRange
                        Text(String.format("%.1f Unit / Hari", avgReps), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Card 3: PERSENTASE SERVIS BERHASIL & GAGAL
        Card(
            shape = RadiusXLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DoneAll, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rasio Keberhasilan Servis HP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                
                Text(
                    text = "Berdasarkan $totalFinalizedCount data servisan yang sudah diselesaikan/terminal pada periode terpilih.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                if (totalFinalizedCount == 0) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Belum ada data final (Selesai/Diambil/Batal) pada periode ini.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RadiusSmall)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (successPercent > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(successPercent.toFloat().coerceAtLeast(0.01f))
                                        .background(MaterialTheme.colorScheme.tertiary)
                                )
                            }
                            if (tidakBisaPercent > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(tidakBisaPercent.toFloat().coerceAtLeast(0.01f))
                                        .background(MaterialTheme.colorScheme.error)
                                )
                            }
                            if (cancelledPercent > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(cancelledPercent.toFloat().coerceAtLeast(0.01f))
                                        .background(MaterialTheme.extendedColors.warning)
                                )
                            }
                        }
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(8.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Berhasil: $successCount Unit (${String.format("%.1f", successPercent)}%)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gagal (Tidak Bisa): $tidakBisaCount Unit (${String.format("%.1f", tidakBisaPercent)}%)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(8.dp).background(MaterialTheme.extendedColors.warning, CircleShape))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gagal (Dibatalkan Customer): $customerBatalCount Unit (${String.format("%.1f", cancelledPercent)}%)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Card 4: TOP KERUSAKAN & TOP TIPE HP
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RadiusXLarge,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Top Kasus Kerusakan",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    if (topDamages.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Tidak ada data.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        val maxCount = topDamages.maxOf { it.second }.toDouble().coerceAtLeast(1.0)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            topDamages.forEach { (damage, count) ->
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(damage, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 6.dp))
                                        Text("$count unit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    LinearProgressIndicator(
                                        progress = (count / maxCount).toFloat(),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Card(
                shape = RadiusXLarge,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Top Model / Tipe HP",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    if (topDevices.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Tidak ada data.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        val maxCount = topDevices.maxOf { it.second }.toDouble().coerceAtLeast(1.0)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            topDevices.forEach { (model, count) ->
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(model, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 6.dp))
                                        Text("$count unit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    LinearProgressIndicator(
                                        progress = (count / maxCount).toFloat(),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 5: Visualisasi Grafik
        Card(
            shape = RadiusXLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Visualisasi Grafik",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant, RadiusSmall)
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf("Keuangan", "Volume").forEach { view ->
                            val act = chartViewType == view
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (act) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .clickable { 
                                        chartViewType = view 
                                        activeDataPoint = null
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (view == "Keuangan") "Keuangan" else "Servisan",
                                    color = if (act) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                val hasData = dataPoints.any { it.omset > 0 || it.profit > 0 || it.servisanCount > 0 }
                
                if (!hasData) {
                    EmptyState(
                        icon = Icons.Default.Analytics,
                        message = "Tidak ada data transaksi atau servisan pada periode ini.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                    )
                } else {
                    val maxRevenue = dataPoints.maxOf { maxOf(it.omset, it.profit, 1.0) }
                    val maxCount = dataPoints.maxOf { it.servisanCount.coerceAtLeast(1) }.toDouble()
                    
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            dataPoints.forEach { pt ->
                                val isSelected = activeDataPoint == pt
                                
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .width(42.dp)
                                        .clip(RadiusSmall)
                                        .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                        .clickable { activeDataPoint = if (isSelected) null else pt }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        if (chartViewType == "Keuangan") {
                                            Row(
                                                modifier = Modifier.fillMaxSize(),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                                                verticalAlignment = Alignment.Bottom
                                            ) {
                                                val omsetHtRatio = (pt.omset / maxRevenue).toFloat().coerceIn(0f, 1f)
                                                if (omsetHtRatio > 0.02f) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(10.dp)
                                                            .fillMaxHeight(omsetHtRatio)
                                                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                                            .background(
                                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                                    colors = listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary)
                                                                )
                                                            )
                                                    )
                                                }
                                                val profitHtRatio = (pt.profit / maxRevenue).toFloat().coerceIn(0f, 1f)
                                                if (profitHtRatio > 0.02f) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(10.dp)
                                                            .fillMaxHeight(profitHtRatio)
                                                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                                            .background(
                                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                                    colors = listOf(MaterialTheme.extendedColors.info, MaterialTheme.colorScheme.secondary)
                                                                )
                                                            )
                                                    )
                                                }
                                            }
                                        } else {
                                            val repsHtRatio = (pt.servisanCount.toDouble() / maxCount).toFloat().coerceIn(0f, 1f)
                                            if (repsHtRatio > 0.02f) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(14.dp)
                                                        .fillMaxHeight(repsHtRatio)
                                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                                        .background(
                                                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                                                colors = listOf(MaterialTheme.extendedColors.warning, MaterialTheme.extendedColors.warning.copy(alpha = 0.7f))
                                                            )
                                                        )
                                                )
                                            }
                                        }
                                    }
                                    
                                    Text(
                                        text = pt.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                        ) {
                            if (chartViewType == "Keuangan") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Omset", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(MaterialTheme.extendedColors.info, CircleShape))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Profit Bersih", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(MaterialTheme.extendedColors.warning, CircleShape))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Servisan Selesai (Unit)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        
                        if (activeDataPoint != null) {
                            val pt = activeDataPoint!!
                            Card(
                                shape = RadiusMedium,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = pt.fullDateLabel,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Omset:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(viewModel.formatCurrency(pt.omset), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Profit Bersih:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(viewModel.formatCurrency(pt.profit), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Jumlah Servis Selesai:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("${pt.servisanCount} Unit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "💡 Tips: Ketuk salah satu batang grafik untuk melihat angka detail.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                }
            }
        }

        // Card 6: TABEL RINCIAN BERKALA
        Card(
            shape = RadiusXLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (periodType == "Harian") "Rincian Transaksi Hari Ini" else "Tabel Rincian Berkala",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RadiusMedium)
                        .border(1.dp, MaterialTheme.colorScheme.secondaryContainer, RadiusMedium)
                ) {
                    if (periodType == "Harian") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("No. Faktur", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Pelanggan", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Omset", modifier = Modifier.weight(1.1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("Profit", modifier = Modifier.weight(1.1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        }
                        
                        if (rangeTransactions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Tidak ada transaksi untuk hari ini.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            rangeTransactions.forEachIndexed { index, tx ->
                                val rowBg = if (index % 2 == 1) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
                                val cost = parseReceiptItems(tx.itemsJson).sumOf { it.costPrice * it.qty }
                                val profit = tx.grandTotal - cost
                                
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(tx.invoiceNumber, modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(tx.customerName, modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(viewModel.formatCurrency(tx.grandTotal), modifier = Modifier.weight(1.1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                                    Text(viewModel.formatCurrency(profit), modifier = Modifier.weight(1.1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Periode", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Omset", modifier = Modifier.weight(1.3f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("Profit", modifier = Modifier.weight(1.3f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("Servis", modifier = Modifier.weight(0.7f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        }
                        
                        val filteredPoints = dataPoints.filter { it.omset > 0 || it.profit > 0 || it.servisanCount > 0 }
                        
                        if (filteredPoints.isEmpty()) {
                            EmptyState(
                                icon = Icons.Default.InsertChartOutlined,
                                message = "Tidak ada data pada periode ini.",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            )
                        } else {
                            filteredPoints.forEachIndexed { index, pt ->
                                val rowBg = if (index % 2 == 1) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
                                
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(pt.fullDateLabel.replace("Tanggal ", ""), modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(viewModel.formatCurrency(pt.omset), modifier = Modifier.weight(1.3f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                                    Text(viewModel.formatCurrency(pt.profit), modifier = Modifier.weight(1.3f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                                    Text("${pt.servisanCount} Unit", modifier = Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                    
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(vertical = 12.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("TOTAL", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        if (periodType == "Harian") {
                            Text(viewModel.formatCurrency(totalOmsetSum), modifier = Modifier.weight(1.2f), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                            Text(viewModel.formatCurrency(totalProfitSum), modifier = Modifier.weight(1.2f), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                        } else {
                            Text(viewModel.formatCurrency(totalOmsetSum), modifier = Modifier.weight(1.3f), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                            Text(viewModel.formatCurrency(totalProfitSum), modifier = Modifier.weight(1.3f), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                            Text("$totalRepairsCompletedCount Unit", modifier = Modifier.weight(0.7f), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        val cashDrawerPeriodLabel = remember(periodType, selectedDayCal.value, selectedReportMonthIdx, selectedReportYear, selectedReportYearTahunan, customStartDateCal.value, customEndDateCal.value) {
            when (periodType) {
                "Harian" -> SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(selectedDayCal.value.time)
                "Bulanan" -> {
                    val cal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, selectedReportYear)
                        set(Calendar.MONTH, selectedReportMonthIdx)
                    }
                    SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(cal.time)
                }
                "Tahunan" -> "Tahun $selectedReportYearTahunan"
                else -> {
                    val fmt = SimpleDateFormat("dd/MM/yyyy", Locale("id", "ID"))
                    "${fmt.format(customStartDateCal.value.time)} - ${fmt.format(customEndDateCal.value.time)}"
                }
            }
        }

        PeriodicCashDrawerRecapCard(
            sessions = cashDrawerSessions,
            movements = cashDrawerMovements,
            transactions = transactions,
            startTimestamp = startTimestamp,
            endTimestamp = endTimestamp,
            periodLabel = cashDrawerPeriodLabel,
            shopName = shopName,
            formatCurrency = viewModel::formatCurrency
        )

        val currentUserVal by viewModel.currentUser.collectAsState()
        val techListVal by viewModel.technicians.collectAsState()
        val empAttVal by viewModel.employeeAttendances.collectAsState()
        val empReqVal by viewModel.employeeRequests.collectAsState()
        val weekPayVal by viewModel.weeklyPayrolls.collectAsState()
        val payCfgVal by viewModel.payrollConfig.collectAsState()
        val usersVal by viewModel.users.collectAsState()
        if (currentUserVal?.role == "Admin") {
            com.example.ui.feature.employee.AdminEmployeeRecapSection(
                technicians = techListVal,
                attendances = empAttVal,
                requests = empReqVal,
                weeklyPayrolls = weekPayVal,
                repairs = repairs,
                payrollConfig = payCfgVal,
                formatCurrency = viewModel::formatCurrency,
                periodStartMillis = startTimestamp,
                periodEndMillis = endTimestamp,
                periodTitle = "Periode: $cashDrawerPeriodLabel",
                users = usersVal
            )
        }
    }
}

@Composable
fun PriceEstimationTab(
    viewModel: AppViewModel,
    isTablet: Boolean,
    repairs: List<RepairRecord>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Cek Estimasi Harga Servis",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Hitung estimasi ganti LCD dengan rumus khusus, atau cari history kasus kerusakan yang pernah ditangani di database berdasarkan merek HP.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        
        PriceEstimationContent(
            viewModel = viewModel,
            repairs = repairs,
            isInsideDialog = false
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceEstimationDialog(
    viewModel: AppViewModel,
    repairs: List<RepairRecord>,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f)
                .clip(RadiusXLarge),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Estimator Harga FixMaster",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }
                
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PriceEstimationContent(
                        viewModel = viewModel,
                        repairs = repairs,
                        isInsideDialog = true
                    )
                }
            }
        }
    }
}

@Composable
fun PriceEstimationContent(
    viewModel: AppViewModel,
    repairs: List<RepairRecord>,
    isInsideDialog: Boolean
) {
    val spareParts by viewModel.spareParts.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isUserAdmin = currentUser?.role == "Admin"
    
    val standardBrands = listOf("Samsung", "iPhone", "Xiaomi", "Oppo", "Vivo", "Realme", "Infinix", "Asus", "Lenovo", "Google Pixel")
    val standardCases = listOf("Ganti LCD", "Ganti Baterai", "Ganti Konektor Charger", "Mati Total", "Software Flash", "Kamera Rusak")

    // Collect all device models from the repairs database
    val existingDeviceModels = remember(repairs) {
        val modelsFromRepairs = repairs.map { it.deviceModel }.filter { it.isNotBlank() }.distinct()
        (modelsFromRepairs + standardBrands).distinct()
    }
    
    // Collect all unique damages from the repairs database
    val existingDamages = remember(repairs) {
        val damagesFromRepairs = repairs.map { it.damageDescription }.filter { it.isNotBlank() }.distinct()
        (damagesFromRepairs + standardCases).distinct()
    }

    var brandSelection by remember { mutableStateOf("") }
    val finalBrand = brandSelection
    
    var caseSelection by remember { mutableStateOf("Ganti LCD") }
    val finalCase = caseSelection
    
    var manualLcdHpp by remember { mutableStateOf("") }
    
    val isGantiLcd = remember(caseSelection) {
        caseSelection.contains("LCD", ignoreCase = true)
    }

    val matchingLcdParts = remember(spareParts, brandSelection) {
        if (brandSelection.isBlank()) emptyList() else {
            val words = brandSelection.trim().lowercase()
                .split(" ")
                .filter { it.length > 1 && it != "hp" && it != "ganti" && it != "service" && it != "servis" }
            if (words.isEmpty()) emptyList() else {
                spareParts.filter { part ->
                    val partNameLower = part.name.lowercase()
                    partNameLower.contains("lcd") && words.all { partNameLower.contains(it) }
                }
            }
        }
    }

    val sellPriceOptions = remember(matchingLcdParts) {
        matchingLcdParts.map { it.sellPrice }.distinct().sorted()
    }

    var selectedSellPriceOption by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(sellPriceOptions) {
        if (sellPriceOptions.isNotEmpty()) {
            selectedSellPriceOption = sellPriceOptions.first()
        } else {
            selectedSellPriceOption = null
        }
    }

    Card(
        shape = RadiusLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Pilih Tipe HP & Kasus", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                var brandExpanded by remember { mutableStateOf(false) }
                val filteredBrands = remember(brandSelection, existingDeviceModels) {
                    if (brandSelection.isBlank()) {
                        existingDeviceModels
                    } else {
                        existingDeviceModels.filter { it.contains(brandSelection, ignoreCase = true) }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tipe HP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                    Box {
                        OutlinedTextField(
                            value = brandSelection,
                            onValueChange = { 
                                brandSelection = it
                                brandExpanded = true
                            },
                            placeholder = { Text("Ketik tipe HP...", style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusSmall,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall,
                            trailingIcon = {
                                IconButton(onClick = { brandExpanded = !brandExpanded }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                            }
                        )
                        
                        DropdownMenu(
                            expanded = brandExpanded && filteredBrands.isNotEmpty(),
                            onDismissRequest = { brandExpanded = false },
                            properties = PopupProperties(focusable = false),
                            modifier = Modifier.widthIn(min = 160.dp, max = 240.dp).heightIn(max = 240.dp)
                        ) {
                            filteredBrands.take(15).forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model, style = MaterialTheme.typography.labelMedium) },
                                    onClick = {
                                        brandSelection = model
                                        brandExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                var caseExpanded by remember { mutableStateOf(false) }
                val filteredCases = remember(caseSelection, existingDamages) {
                    if (caseSelection.isBlank()) {
                        existingDamages
                    } else {
                        existingDamages.filter { it.contains(caseSelection, ignoreCase = true) }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Kasus / Kerusakan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                    Box {
                        OutlinedTextField(
                            value = caseSelection,
                            onValueChange = { 
                                caseSelection = it
                                caseExpanded = true
                            },
                            placeholder = { Text("Ketik kerusakan...", style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusSmall,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall,
                            trailingIcon = {
                                IconButton(onClick = { caseExpanded = !caseExpanded }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                            }
                        )
                        
                        DropdownMenu(
                            expanded = caseExpanded && filteredCases.isNotEmpty(),
                            onDismissRequest = { caseExpanded = false },
                            properties = PopupProperties(focusable = false),
                            modifier = Modifier.widthIn(min = 160.dp, max = 240.dp).heightIn(max = 240.dp)
                        ) {
                            filteredCases.take(15).forEach { damage ->
                                DropdownMenuItem(
                                    text = { Text(damage, style = MaterialTheme.typography.labelMedium) },
                                    onClick = {
                                        caseSelection = damage
                                        caseExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isGantiLcd) {
        Card(
            shape = RadiusLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Estimator Khusus Ganti LCD", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }

                if (matchingLcdParts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ditemukan ${matchingLcdParts.size} sparepart LCD di stok untuk \"${brandSelection}\":", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        
                        if (sellPriceOptions.size >= 2) {
                            Text("Pilih salah satu harga jual di bawah:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                sellPriceOptions.take(2).forEachIndexed { idx, price ->
                                    val isSelected = selectedSellPriceOption == price
                                    Card(
                                        shape = RadiusMedium,
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                        ),
                                        border = BorderStroke(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                selectedSellPriceOption = price
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("Pilihan ${idx + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(viewModel.formatCurrency(price), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                            
                                            val matchingNames = matchingLcdParts.filter { it.sellPrice == price }.map { it.name }
                                            if (matchingNames.isNotEmpty()) {
                                                Text(matchingNames.first(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                                
                                val isCustomSelected = selectedSellPriceOption == null
                                Card(
                                    shape = RadiusMedium,
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isCustomSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                    ),
                                    border = BorderStroke(
                                        width = if (isCustomSelected) 2.dp else 1.dp,
                                        color = if (isCustomSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            selectedSellPriceOption = null
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("Kustom HPP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text("Manual", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                        Text("Ketik HPP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else {
                            val price = sellPriceOptions.firstOrNull() ?: 0.0
                            Card(
                                shape = RadiusMedium,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text("Menggunakan Harga Jual dari Stok:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(matchingLcdParts.first().name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(viewModel.formatCurrency(price), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text("⚠️ Sparepart LCD untuk \"${brandSelection}\" tidak ditemukan di stok. Silakan ketik HPP secara manual:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }

                if (selectedSellPriceOption == null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = manualLcdHpp,
                        onValueChange = { manualLcdHpp = it.filter { char -> char.isDigit() } },
                        label = { Text(if (isUserAdmin) "Harga Pokok (HPP) LCD..." else "Masukkan Kode Harga Pokok LCD...") },
                        placeholder = { Text("Misal: 150000") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                val hpp = manualLcdHpp.toDoubleOrNull() ?: 0.0
                val customSellingPriceCalculated = if (selectedSellPriceOption != null) {
                    selectedSellPriceOption!!
                } else {
                    hpp * 1.8 // default system markup 80% if manual HPP is entered
                }

                val jasaPasang = 75000.0
                val finalEstimatedPrice = customSellingPriceCalculated + jasaPasang

                val canCalculate = (selectedSellPriceOption != null) || (hpp > 0)

                if (canCalculate) {
                    Divider(color = MaterialTheme.colorScheme.secondaryContainer)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Rincian Estimasi Biaya (Harga Jual LCD + Jasa Pasang):", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        
                        if (selectedSellPriceOption != null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Harga Jual LCD (dari Stok):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(viewModel.formatCurrency(customSellingPriceCalculated), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Harga Pokok LCD (HPP):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(viewModel.formatCurrency(hpp), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Markup Toko (80%):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(viewModel.formatCurrency(hpp * 0.8), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Harga Jual LCD Terhitung:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(viewModel.formatCurrency(customSellingPriceCalculated), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                            }
                        }
                        
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Jasa Pasang LCD Standard:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(viewModel.formatCurrency(jasaPasang), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primary, RadiusMedium)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)) {
                                    Text("Total Estimasi Biaya Servis", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Untuk HP ${finalBrand}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    text = viewModel.formatCurrency(finalEstimatedPrice),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface, RadiusSmall)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Masukkan harga pokok atau pilih LCD dari stok terlebih dahulu untuk menghitung estimasi.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    val pastMatches = remember(repairs, finalBrand, finalCase) {
        if (finalBrand.isBlank() || finalCase.isBlank()) emptyList() else {
            repairs.filter {
                (it.status == RepairStatus.SELESAI || it.status == RepairStatus.DIAMBIL) &&
                it.deviceModel.contains(finalBrand, ignoreCase = true) &&
                it.damageDescription.contains(finalCase, ignoreCase = true)
            }
        }
    }

    Card(
        shape = RadiusLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Referensi History Kasus Serupa", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            
            Text(
                text = "Mencari data kasus [${finalCase}] pada HP merek [${finalBrand}] di database.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (pastMatches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.extendedColors.warningContainer, RadiusMedium)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.extendedColors.onWarningContainer, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Belum ada rekam kasus serupa di database.", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.extendedColors.onWarningContainer)
                        }
                        Text("Berikut adalah perkiraan biaya standar berdasarkan tingkat kesulitan reparasi:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onWarningContainer)
                        
                        Divider(color = MaterialTheme.extendedColors.onWarningContainer.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 4.dp))
                        
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kesulitan Rendah (Baterai/Charger):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onWarningContainer, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Rp 50.000 - Rp 150.000", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.extendedColors.onWarningContainer, maxLines = 1, softWrap = false)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kesulitan Sedang (LCD/Backglass):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onWarningContainer, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Rp 150.000 - Rp 350.000", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.extendedColors.onWarningContainer, maxLines = 1, softWrap = false)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kesulitan Tinggi (Mati Total/IC):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onWarningContainer, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Rp 350.000 - Rp 750.000+", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.extendedColors.onWarningContainer, maxLines = 1, softWrap = false)
                        }
                        
                        Text("* Belum termasuk biaya sparepart khusus jika dibutuhkan.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.onWarningContainer.copy(alpha = 0.8f))
                    }
                }
            } else {
                val minPrice = pastMatches.minOf { it.totalPrice }
                val maxPrice = pastMatches.maxOf { it.totalPrice }
                val avgPrice = pastMatches.averageOf { it.totalPrice }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer, RadiusMedium)
                            .padding(12.dp)
                    ) {
                        Column {
                            Text("Statistik Biaya Kasus Lampau:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Kasus Ditangani:", style = MaterialTheme.typography.labelSmall)
                                Text("${pastMatches.size} Kali", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Biaya Terendah:", style = MaterialTheme.typography.labelSmall)
                                Text(viewModel.formatCurrency(minPrice), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Biaya Tertinggi:", style = MaterialTheme.typography.labelSmall)
                                Text(viewModel.formatCurrency(maxPrice), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Rata-rata Biaya:", style = MaterialTheme.typography.labelSmall)
                                Text(viewModel.formatCurrency(avgPrice), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Text("Daftar Detail Kasus Lampau:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    
                    pastMatches.take(3).forEach { match ->
                        Card(
                            shape = RadiusSmall,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(match.deviceModel, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp))
                                    Text(viewModel.formatCurrency(match.totalPrice), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                }
                                Text("Kerusakan: ${match.damageDescription}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (match.notes.isNotBlank()) {
                                    Text("Catatan Teknisi: ${match.notes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

inline fun <T> Iterable<T>.averageOf(selector: (T) -> Double): Double {
    var sum = 0.0
    var count = 0
    for (element in this) {
        sum += selector(element)
        count++
    }
    return if (count == 0) 0.0 else sum / count
}


package com.example.ui.feature.settings
import com.example.ui.theme.*

import com.example.ui.*
import com.example.ui.components.EmptyState
import com.example.ui.components.SearchBar
import com.example.ui.components.SectionCard
import com.example.ui.components.BentoButton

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
                colors = CardDefaults.cardColors(containerColor = Color.White),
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
                        color = Color.Black
                    )
                    Text(
                        "Halaman pengaturan ini hanya dapat diakses oleh pengguna yang memiliki Hak Akses Pengaturan. Silakan masuk atau pilih akun yang berwenang untuk membuka kunci.",
                        fontSize = 13.sp,
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center
                    )

                    val adminUsers = users.filter { it.permissionUsers }
                    var selectedUserForAuth by remember { mutableStateOf<User?>(null) }
                    
                    if (selectedUserForAuth == null && adminUsers.isNotEmpty()) {
                        selectedUserForAuth = adminUsers.first()
                    }

                    if (adminUsers.isEmpty()) {
                        Text("Tidak ada user Admin terdaftar. Mohon hubungi developer.", color = Color.Red, style = MaterialTheme.typography.labelMedium)
                    } else {
                        var expandedUserDropdown by remember { mutableStateOf(false) }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { expandedUserDropdown = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RadiusMedium
                            ) {
                                Text("Pilih Admin: ${selectedUserForAuth?.name ?: "Pilih"}", fontWeight = FontWeight.SemiBold)
                            }
                            DropdownMenu(
                                expanded = expandedUserDropdown,
                                onDismissRequest = { expandedUserDropdown = false }
                            ) {
                                adminUsers.forEach { user ->
                                    DropdownMenuItem(
                                        text = { Text("${user.name} (${user.username})") },
                                        onClick = {
                                            selectedUserForAuth = user
                                            expandedUserDropdown = false
                                        }
                                    )
                                }
                            }
                        }

                        var pinInput by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 4) pinInput = it },
                            label = { Text("Masukkan PIN 4-Digit") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            visualTransformation = PasswordVisualTransformation(),
                            shape = RadiusMedium
                        )

                        val context = LocalContext.current
                        Button(
                            onClick = {
                                val selected = selectedUserForAuth
                                if (selected != null) {
                                    val success = viewModel.selectUserAndAuthorize(selected, pinInput)
                                    if (success) {
                                        Toast.makeText(context, "Akses Admin Diberikan!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "PIN Admin Salah!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RadiusMedium,
                            enabled = pinInput.length >= 4
                        ) {
                            Text("Buka Pengaturan")
                        }
                    }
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
            color = MaterialTheme.colorScheme.onBackground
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
                val containerCol = if (isSelected) MaterialTheme.colorScheme.primary else Color.White
                val contentCol = if (isSelected) Color.White else Color.DarkGray
                val borderCol = if (isSelected) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer

                Card(
                    modifier = Modifier
                        .widthIn(min = 84.dp)
                        .clickable { activeSubTab = subId },
                    shape = RoundedCornerShape(12.dp),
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
                        Text(label, fontSize = 10.sp, color = contentCol, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

        Box(modifier = Modifier.weight(1f)) {
            when (activeSubTab) {
                "Profil" -> ShopProfileSettings(viewModel)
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
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "${auditLogs.size} Log",
                fontSize = 12.sp,
                color = Color.Gray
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
                        tint = Color.LightGray
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Belum ada log audit.",
                        fontSize = 14.sp,
                        color = Color.Gray,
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
                        "HAPUS_PELANGGAN" -> Color(0xFF3B82F6)
                        "HAPUS_TEKNISI" -> MaterialTheme.colorScheme.tertiary
                        "HAPUS_SPAREPART" -> MaterialTheme.extendedColors.warning
                        "HAPUS_REPAIR" -> MaterialTheme.colorScheme.error
                        "HAPUS_USER" -> Color(0xFF8B5CF6)
                        else -> Color.Gray
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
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
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = iconColor
                                    )
                                    Text(
                                        text = java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(log.timestamp)),
                                        fontSize = 10.sp,
                                        color = Color.Gray
                                    )
                                }
                                Text(
                                    text = log.details,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Oleh: ${log.performedBy}",
                                    fontSize = 11.sp,
                                    color = Color.DarkGray,
                                    fontWeight = FontWeight.SemiBold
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
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            shape = RadiusLarge
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Pengaturan Tema Aplikasi", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = Color.Black))
                Text("Pilih mode tampilan layar aplikasi yang paling nyaman untuk mata Anda.", style = MaterialTheme.typography.labelMedium, color = Color.Gray)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Tema Gelap (Dark Mode)", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = Color.Black))
                        Text(
                            text = if (isDarkMode) "Aktif (Menghemat baterai & nyaman di malam hari)" else "Nonaktif (Menggunakan mode terang)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.Gray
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
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            shape = RadiusLarge
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Pengaturan Operasional", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, color = Color.Black))
                Text("Konfigurasi fungsionalitas operasional kasir dan pencatatan transaksi.", style = MaterialTheme.typography.labelMedium, color = Color.Gray)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Edit Tanggal Transaksi", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.Black)
                        Text(
                            text = if (isEditDateEnabled) "Aktif (Bisa mengubah tanggal & waktu saat bayar kasir)" else "Nonaktif (Menggunakan tanggal & waktu saat ini otomatis)",
                            fontSize = 11.sp,
                            color = Color.Gray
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

    var resetRepairs by remember { mutableStateOf(false) }
    var resetCustomers by remember { mutableStateOf(false) }
    var resetParts by remember { mutableStateOf(false) }
    var resetTechnicians by remember { mutableStateOf(false) }
    var resetTransactions by remember { mutableStateOf(false) }
    var resetUsers by remember { mutableStateOf(false) }

    val savedSheetId by viewModel.googleSheetId.collectAsState()
    var sheetIdInput by remember(savedSheetId) { mutableStateOf(savedSheetId) }
    var apiKeyInput by remember { mutableStateOf(viewModel.sheetManager.getSavedApiKey()) }
    var tokenInput by remember { mutableStateOf(viewModel.sheetManager.getSavedAccessToken()) }
    var showAdvancedSheetAuth by remember { mutableStateOf(false) }
    val isGoogleSheetSyncing by viewModel.isGoogleSheetSyncing.collectAsState()
    val syncSummaryResult by viewModel.googleSheetSyncResult.collectAsState()
    var connectionStatusMsg by remember { mutableStateOf<String?>(null) }
    var isCheckingConnection by remember { mutableStateOf(false) }
    var showSheetSetupGuideDialog by remember { mutableStateOf(false) }

    var showResetConfirm by remember { mutableStateOf(false) }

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
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Statistik Data Database", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tiket Servis: ${repairs.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text("Pelanggan: ${customers.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Sparepart: ${spareParts.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text("Teknisi: ${technicians.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Transaksi Kasir: ${transactions.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text("Pengguna Sistem: ${users.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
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
                shape = RoundedCornerShape(16.dp)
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
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = "Sangat Direkomendasikan! Metode ini mencadangkan seluruh data sistem secara instan ke dalam file biner SQLite (.db) tunggal. Aman, cepat, dan anti-gagal.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                createDbLauncher.launch("fixplus_backup.db")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Ekspor DB File", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ekspor File .db", maxLines = 1)
                        }

                        Button(
                            onClick = {
                                openDbLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = "Impor DB File", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Impor File .db", maxLines = 1)
                        }
                    }

                    Text(
                        text = "*Penting: Mengimpor file .db akan menimpa seluruh data saat ini dan memulai ulang aplikasi secara otomatis.",
                        fontSize = 11.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        color = Color.Gray
                    )
                }
            }
        }

        // 2. GRANULAR JSON BACKUP & RESTORE — LEGACY
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Cadangkan / Impor Granular (Format JSON)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.Black)
                    Text("Ekspor data ke file teks JSON, salin teks cadangan ke clipboard, atau impor tabel data tertentu secara selektif.", fontSize = 12.sp, color = Color.Gray)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                createDocumentLauncher.launch("fixplus_backup.json")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.outline)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Simpan ke File", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Simpan JSON", maxLines = 1)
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
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Salin Clipboard", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Salin Kode", maxLines = 1)
                        }
                    }

                    if (backupJsonStr.isNotEmpty()) {
                        OutlinedTextField(
                            value = backupJsonStr,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Kode JSON Backup Anda (Telah Disalin)") },
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color.LightGray.copy(alpha = 0.5f))

                    Button(
                        onClick = {
                            openDocumentLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Pilih File", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pilih File Cadangan (.json)")
                    }

                    Text("Atau tempel kode secara manual:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.Gray)

                    OutlinedTextField(
                        value = restoreJsonStr,
                        onValueChange = { restoreJsonStr = it },
                        label = { Text("Paste JSON Backup di sini") },
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("{\"customers\": [...], \"repair_records\": [...]}") }
                    )

                    // Granular Selection Checkboxes
                    Text("Pilih Data Yang Akan Dipulihkan (Restore):", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color.Black)
                    
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreRepairs, onCheckedChange = { restoreRepairs = it })
                            Text("Data Tiket Servis", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreCustomers, onCheckedChange = { restoreCustomers = it })
                            Text("Data Pelanggan", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreParts, onCheckedChange = { restoreParts = it })
                            Text("Data Sparepart", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreTechnicians, onCheckedChange = { restoreTechnicians = it })
                            Text("Data Teknisi", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreTransactions, onCheckedChange = { restoreTransactions = it })
                            Text("Data Transaksi Kasir", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreUsers, onCheckedChange = { restoreUsers = it })
                            Text("Data Pengguna Sistem (Akun & PIN)", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }

                    Button(
                        onClick = {
                            if (restoreJsonStr.trim().isEmpty()) {
                                Toast.makeText(context, "Kolom JSON Restore kosong!", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            scope.launch {
                                val success = viewModel.importBackupJson(
                                    jsonStr = restoreJsonStr,
                                    restoreCustomers = restoreCustomers,
                                    restoreTechnicians = restoreTechnicians,
                                    restoreParts = restoreParts,
                                    restoreRepairs = restoreRepairs,
                                    restoreTransactions = restoreTransactions,
                                    restoreUsers = restoreUsers
                                )
                                if (success) {
                                    Toast.makeText(context, "Data berhasil dipulihkan!", Toast.LENGTH_LONG).show()
                                    restoreJsonStr = ""
                                } else {
                                    Toast.makeText(context, "Format JSON tidak valid atau data gagal dipulihkan!", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = "Restore", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Impor Data Terpilih")
                    }
                }
            }
        }

        // 3. RESET SECTION
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("3. Reset Database", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Red)
                    Text("PERINGATAN: Tindakan ini akan menghapus data terpilih secara permanen. Lakukan backup terlebih dahulu!", fontSize = 12.sp, color = Color.Gray)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetRepairs, onCheckedChange = { resetRepairs = it })
                            Text("Reset Semua Tiket Servis", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetCustomers, onCheckedChange = { resetCustomers = it })
                            Text("Reset Semua Pelanggan", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetParts, onCheckedChange = { resetParts = it })
                            Text("Reset Semua Sparepart", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetTechnicians, onCheckedChange = { resetTechnicians = it })
                            Text("Reset Semua Teknisi", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetTransactions, onCheckedChange = { resetTransactions = it })
                            Text("Reset Semua Transaksi Kasir", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetUsers, onCheckedChange = { resetUsers = it })
                            Text("Reset Semua Pengguna (Kecuali Admin saat ini)", fontSize = 13.sp, color = Color.Red)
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
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reset Tabel Terpilih")
                    }
                }
            }
        }

        // 4. CSV IMPORT/EXPORT SECTION
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(16.dp)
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
                        Text("4. Ekspor & Impor CSV", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Black)
                    }
                    Text(
                        text = "Kelola data pelanggan, sparepart, tiket servis, dan transaksi kasir secara modular menggunakan format standard CSV (Excel-compatible).",
                        fontSize = 12.sp,
                        color = Color.Gray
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
                                .background(Color(0xFFF8FAFC), shape = RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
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
                                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.Black)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // EXPORT BUTTON
                                OutlinedButton(
                                    onClick = {
                                        csvExportType = type
                                        createCsvLauncher.launch("fixplus_${type}.csv")
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = "Ekspor", modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Ekspor", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }

                                // IMPORT BUTTON
                                Button(
                                    onClick = {
                                        csvImportType = type
                                        openCsvLauncher.launch(arrayOf("text/comma-separated-values", "text/csv", "text/plain", "*/*"))
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(Icons.Default.Upload, contentDescription = "Impor", modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Impor", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. GOOGLE SHEETS INTEGRATION & SYNC
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.5.dp, Color(0xFF0F9D58)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(Color(0xFF0F9D58).copy(alpha = 0.12f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudSync,
                                    contentDescription = "Google Sheets",
                                    tint = Color(0xFF0F9D58),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("5. Sinkronisasi Google Sheets", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Black)
                                Text("Cadangkan data & kirim laporan ke spreadsheet cloud", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFE6F4EA)
                        ) {
                            Text(
                                "Google Sheets API",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F9D58)
                            )
                        }
                    }

                    Text(
                        text = "Sinkronkan data Pelanggan, Inventaris Sparepart, Tiket Servis, Transaksi Kasir, dan Laporan Ringkasan Keuangan langsung ke Google Spreadsheet Anda.",
                        fontSize = 12.sp,
                        color = Color.DarkGray
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showSheetSetupGuideDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF0F9D58)),
                            border = BorderStroke(1.dp, Color(0xFF0F9D58).copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Panduan Setup (Bebas Error)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Apps Script", com.example.data.sheets.SheetManager.APPS_SCRIPT_TEMPLATE)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "Kode Skrip Webhook berhasil disalin! Silakan paste di Apps Script.", Toast.LENGTH_LONG).show()
                            },
                            modifier = Modifier.weight(1.2f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5))
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Salin Kode Skrip", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    // Webhook URL / Sheet ID Input
                    OutlinedTextField(
                        value = sheetIdInput,
                        onValueChange = {
                            sheetIdInput = it
                            viewModel.updateGoogleSheetId(it)
                        },
                        label = { Text("URL Webhook Apps Script ATAU Google Sheet ID") },
                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Link, contentDescription = null, tint = Color(0xFF0F9D58))
                        },
                        trailingIcon = {
                            if (sheetIdInput.isNotBlank()) {
                                IconButton(onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("Target", sheetIdInput)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Teks disalin!", Toast.LENGTH_SHORT).show()
                                }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Salin", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    )

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFFEF3C7),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "💡 Solusi Akses Ditolak: Google tetap memblokir koneksi Sheets API langsung tanpa API Key meskipun sheet sudah diset Publik/Editor. Gunakan URL Webhook Google Apps Script (100% gratis & tanpa API Key). Klik 'Salin Kode Skrip' di atas!",
                            fontSize = 11.sp,
                            modifier = Modifier.padding(10.dp),
                            color = Color(0xFF92400E)
                        )
                    }

                    // Advanced Auth Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvancedSheetAuth = !showAdvancedSheetAuth }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (showAdvancedSheetAuth) "Sembunyikan Pengaturan Kredensial (API Key / Token)" else "Tampilkan Pengaturan Kredensial (API Key / Token)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showAdvancedSheetAuth) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (showAdvancedSheetAuth) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = {
                                    apiKeyInput = it
                                    viewModel.updateGoogleSheetApiKey(it)
                                },
                                label = { Text("Google Cloud API Key (Opsional)") },
                                placeholder = { Text("AIzaSy...") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = {
                                    tokenInput = it
                                    viewModel.updateGoogleSheetAccessToken(it)
                                },
                                label = { Text("Bearer Access Token OAuth (Opsional)") },
                                placeholder = { Text("ya29.a0...") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true
                            )
                        }
                    }

                    // Connection test status
                    if (connectionStatusMsg != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = connectionStatusMsg ?: "",
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Buttons Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (sheetIdInput.isBlank()) {
                                    Toast.makeText(context, "Masukkan Google Sheet ID terlebih dahulu!", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                scope.launch {
                                    isCheckingConnection = true
                                    connectionStatusMsg = "Memeriksa koneksi ke spreadsheet..."
                                    val res = viewModel.testGoogleSheetConnection(sheetIdInput.trim())
                                    isCheckingConnection = false
                                    if (res.isSuccess) {
                                        val info = res.getOrNull()
                                        connectionStatusMsg = "Koneksi Berhasil! Judul: \"${info?.title}\", Tab: ${info?.sheetNames?.joinToString(", ")}"
                                        Toast.makeText(context, "Koneksi ke Sheet Berhasil!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        connectionStatusMsg = "Gagal terhubung: ${res.exceptionOrNull()?.localizedMessage}"
                                        Toast.makeText(context, "Gagal terhubung ke Google Sheet", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !isCheckingConnection && !isGoogleSheetSyncing
                        ) {
                            if (isCheckingConnection) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = "Uji", modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Uji Koneksi", maxLines = 1, fontSize = 12.sp)
                        }

                        Button(
                            onClick = {
                                if (sheetIdInput.isBlank()) {
                                    Toast.makeText(context, "Masukkan Google Sheet ID terlebih dahulu!", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                viewModel.syncAllToGoogleSheet(sheetIdInput.trim()) { summary ->
                                    if (summary.isSuccess) {
                                        Toast.makeText(context, "Sinkronisasi ke Google Sheets Berhasil!", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "Sinkronisasi selesai dengan catatan: ${summary.errorMessage}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1.5f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F9D58)),
                            enabled = !isGoogleSheetSyncing
                        ) {
                            if (isGoogleSheetSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.CloudSync, contentDescription = "Sinkronkan", modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sinkronkan Semua", maxLines = 1, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Pull data buttons (from sheet to app)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (sheetIdInput.isBlank()) {
                                    Toast.makeText(context, "Masukkan Google Sheet ID terlebih dahulu!", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                scope.launch {
                                    val res = viewModel.importCustomersFromGoogleSheet(sheetIdInput.trim())
                                    if (res.isSuccess) {
                                        Toast.makeText(context, "Berhasil memuat ${res.getOrDefault(0)} pelanggan dari Google Sheet!", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "Gagal memuat: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tarik Pelanggan", fontSize = 11.sp, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = {
                                if (sheetIdInput.isBlank()) {
                                    Toast.makeText(context, "Masukkan Google Sheet ID terlebih dahulu!", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                scope.launch {
                                    val res = viewModel.importSparePartsFromGoogleSheet(sheetIdInput.trim())
                                    if (res.isSuccess) {
                                        Toast.makeText(context, "Berhasil memuat ${res.getOrDefault(0)} sparepart dari Google Sheet!", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "Gagal memuat: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Inventory, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tarik Sparepart", fontSize = 11.sp, maxLines = 1)
                        }
                    }

                    // Result Summary Card
                    if (syncSummaryResult != null) {
                        val s = syncSummaryResult!!
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (s.isSuccess) Color(0xFFF0FDF4) else Color(0xFFFEF2F2)
                            ),
                            border = BorderStroke(1.dp, if (s.isSuccess) Color(0xFF86EFAC) else Color(0xFFFCA5A5)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (s.isSuccess) "Status: Sinkronisasi Berhasil!" else "Status: Selesai dengan catatan",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (s.isSuccess) Color(0xFF166534) else Color(0xFF991B1B)
                                )
                                Text("• ${s.customersSynced} Pelanggan disinkronkan ke tab 'Pelanggan'", fontSize = 11.sp)
                                Text("• ${s.sparePartsSynced} Sparepart disinkronkan ke tab 'Sparepart'", fontSize = 11.sp)
                                Text("• ${s.repairsSynced} Tiket Servis disinkronkan ke tab 'Tiket_Servis'", fontSize = 11.sp)
                                Text("• ${s.transactionsSynced} Transaksi Kasir disinkronkan ke tab 'Transaksi_Kasir'", fontSize = 11.sp)
                                Text("• Laporan Ringkasan Keuangan: ${if (s.isFinancialReportSynced) "Terupdate di 'Laporan_Keuangan'" else "Belum"}", fontSize = 11.sp)
                                if (s.errorMessage != null) {
                                    Text("Catatan: ${s.errorMessage}", fontSize = 10.sp, color = Color(0xFFDC2626))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. GITHUB AUTO BACKUP DB SECTION
        item {
            GitHubBackupCard(viewModel = viewModel)
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Konfirmasi Reset Database", fontWeight = FontWeight.Bold, color = Color.Red) },
            text = { Text("Apakah Anda benar-benar yakin ingin menghapus seluruh data pada tabel yang Anda pilih? Tindakan ini permanen dan tidak dapat dibatalkan.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.resetDatabase(
                                resetRepairs = resetRepairs,
                                resetCustomers = resetCustomers,
                                resetParts = resetParts,
                                resetTransactions = resetTransactions,
                                resetTechnicians = resetTechnicians,
                                resetUsers = resetUsers
                            )
                            Toast.makeText(context, "Database berhasil direset sesuai kriteria terpilih!", Toast.LENGTH_SHORT).show()
                            showResetConfirm = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Ya, Reset Sekarang", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showSheetSetupGuideDialog) {
        AlertDialog(
            onDismissRequest = { showSheetSetupGuideDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = null,
                        tint = Color(0xFF0F9D58),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Panduan Setup Google Sheets", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Penjelasan: Mengapa terjadi 'Akses Ditolak' padahal sudah diset Publik & Editor?",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFDC2626)
                    )
                    Text(
                        "Google Sheets API dari server Google mewajibkan kredensial resmi (API Key atau OAuth Token) untuk setiap pemanggilan API langsung, meskipun dokumen Anda sudah diset 'Siapa saja yang memiliki link: Editor'.\n\nUntuk mengatasinya secara 100% GRATIS dan TANPA perlu mendaftar Google Cloud API Key, gunakan fitur Webhook Google Apps Script:",
                        fontSize = 12.sp,
                        color = Color.DarkGray
                    )

                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("Apps Script", com.example.data.sheets.SheetManager.APPS_SCRIPT_TEMPLATE)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, "Kode Skrip Webhook berhasil disalin! Silakan paste di Apps Script.", Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5))
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Salin Kode Skrip Apps Script", fontWeight = FontWeight.Bold)
                    }

                    // Langkah 1
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Langkah 1: Buka Apps Script di Google Sheet", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                            Text("Buka dokumen Google Sheet Anda di browser laptop/HP, lalu klik menu atas: Ekstensi > Apps Script.", fontSize = 12.sp)
                        }
                    }

                    // Langkah 2
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Langkah 2: Tempelkan Kode Skrip", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                            Text("Hapus tulisan default yang ada, lalu tekan 'Salin Kode Skrip Apps Script' di atas dan Tempel (Paste) ke editor Apps Script tersebut, kemudian tekan ikon Simpan (Ctrl+S).", fontSize = 12.sp)
                        }
                    }

                    // Langkah 3
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Langkah 3: Terapkan Sebagai Aplikasi Web (Deploy)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFFB45309))
                            Text("• Klik tombol biru: Terapkan (Deploy) > Deployment baru (New deployment).\n• Klik ikon gerigi jenis > pilih 'Aplikasi Web' (Web app).\n• Pada 'Jalankan sebagai' (Execute as): pilih Akun Anda (Me).\n• Pada 'Siapa yang memiliki akses' (Who has access): pilih 'Siapa saja' (Anyone).\n• Klik Terapkan (Deploy) dan izinkan akses.", fontSize = 12.sp)
                        }
                    }

                    // Langkah 4
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Langkah 4: Salin URL Web App ke Aplikasi", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0F9D58))
                            Text("Salin URL Aplikasi Web yang berakhiran '/exec', lalu tempelkan ke kolom input di aplikasi ini.\n\nKlik 'Uji Koneksi' dan 'Sinkronkan Semua'. Data Pelanggan, Sparepart, Servis, Transaksi, dan Laporan Keuangan akan terisi otomatis tanpa error!", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSheetSetupGuideDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F9D58))
                ) {
                    Text("Saya Mengerti", color = Color.White)
                }
            }
        )
    }
}

@Composable
fun UserManagementSettings(viewModel: AppViewModel) {
    val users by viewModel.users.collectAsState()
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
            Text("Daftar Pengguna & Hak Akses", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Black)
            Button(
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("btn_add_user")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Tambah")
                Spacer(modifier = Modifier.width(4.dp))
                Text("Tambah User", fontSize = 12.sp)
            }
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
                        containerColor = if (u.isActive) Color.White else Color(0xFFFEF2F2)
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (u.isActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    ),
                    shape = RoundedCornerShape(16.dp)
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
                                    fontSize = 15.sp,
                                    color = if (u.isActive) Color.Black else Color(0xFF7F1D1D)
                                )
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (u.isActive) Color(0xFFD1FAE5) else Color(0xFFFEE2E2),
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (u.isActive) "Aktif" else "Nonaktif",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (u.isActive) Color(0xFF065F46) else Color(0xFF991B1B)
                                    )
                                }
                            }
                            Text("Username: ${u.username} | Role: ${u.role}", fontSize = 12.sp, color = Color.Gray)
                            if (!u.isActive) {
                                Text(
                                    text = "Akses diblokir • Tidak dapat membuka aplikasi",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text(
                                    text = if (isCurrentSessionUser) "Sedang digunakan saat ini" else "PIN: Tersimpan aman",
                                    fontSize = 11.sp,
                                    color = if (isCurrentSessionUser) MaterialTheme.colorScheme.primary else Color.Gray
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
                                            .background(Color(0xFFE2F1E8), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Laporan", fontSize = 9.sp, color = Color(0xFF1E5631), fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (u.permissionCashier) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFE0F2FE), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Kasir", fontSize = 9.sp, color = Color(0xFF0369A1), fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (u.permissionServices) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFFEF3C7), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Servis", fontSize = 9.sp, color = Color(0xFFB45309), fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (u.permissionInventory) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFF3E8FF), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Stok", fontSize = 9.sp, color = Color(0xFF6B21A8), fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (u.permissionCustomers) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFECEFEE), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Pelanggan", fontSize = 9.sp, color = Color(0xFF4B5563), fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (u.permissionUsers) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFFEE2E2), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("User", fontSize = 9.sp, color = Color(0xFF991B1B), fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (u.permissionSettings) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFFEF3C7), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Setting", fontSize = 9.sp, color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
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
                                        inputPin = u.pin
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
                                        if (activeUser != null && u.id == activeUser.id) {
                                            Toast.makeText(context, "Anda tidak dapat menghapus akun Anda sendiri yang sedang aktif!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            deleteConfirmTypeUser = u
                                        }
                                    },
                                    modifier = Modifier.testTag("btn_delete_user_${u.id}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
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
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = inputUsername,
                        onValueChange = { inputUsername = it },
                        label = { Text("Username") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Role Selector
                    Text("Pilih Peran Utama (Role):", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = inputRole == "Kasir", onClick = { inputRole = "Kasir" })
                            Text("Kasir")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = inputRole == "Admin", onClick = { inputRole = "Admin" })
                            Text("Admin")
                        }
                    }

                    OutlinedTextField(
                        value = inputPin,
                        onValueChange = { if (it.length <= 4) inputPin = it },
                        label = { Text("PIN 4-Digit (Untuk Login)") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Divider()

                    // Individual Permissions Checklist
                    Text("Pengaturan Hak Akses:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermDashboard = !inputPermDashboard }) {
                            Checkbox(checked = inputPermDashboard, onCheckedChange = { inputPermDashboard = it })
                            Text("Akses Dashboard & Laporan", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermCashier = !inputPermCashier }) {
                            Checkbox(checked = inputPermCashier, onCheckedChange = { inputPermCashier = it })
                            Text("Akses Kasir & POS", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermServices = !inputPermServices }) {
                            Checkbox(checked = inputPermServices, onCheckedChange = { inputPermServices = it })
                            Text("Akses Tiket Servis", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermInventory = !inputPermInventory }) {
                            Checkbox(checked = inputPermInventory, onCheckedChange = { inputPermInventory = it })
                            Text("Akses Inventaris & Sparepart", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermCustomers = !inputPermCustomers }) {
                            Checkbox(checked = inputPermCustomers, onCheckedChange = { inputPermCustomers = it })
                            Text("Akses Data Pelanggan", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermUsers = !inputPermUsers }) {
                            Checkbox(checked = inputPermUsers, onCheckedChange = { inputPermUsers = it })
                            Text("Akses Pengaturan & User", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { inputPermSettings = !inputPermSettings }) {
                            Checkbox(checked = inputPermSettings, onCheckedChange = { inputPermSettings = it })
                            Text("Akses Menu Setting", fontSize = 13.sp)
                        }
                    }

                    HorizontalDivider()

                    Surface(
                        color = if (inputIsActive) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                        shape = RoundedCornerShape(10.dp),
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
                                    fontSize = 13.sp,
                                    color = if (inputIsActive) Color(0xFF065F46) else Color(0xFF991B1B)
                                )
                                Text(
                                    text = if (inputIsActive) "Pengguna dapat masuk dan memakai aplikasi" else "Pengguna diblokir dan tidak dapat membuka aplikasi",
                                    fontSize = 11.sp,
                                    color = Color.Gray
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
                Button(
                    onClick = {
                        if (inputName.trim().isEmpty() || inputUsername.trim().isEmpty() || inputPin.length < 4) {
                            Toast.makeText(context, "Semua kolom harus diisi & PIN wajib 4 digit!", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        viewModel.saveUser(
                            id = editUserId,
                            name = inputName,
                            username = inputUsername,
                            role = inputRole,
                            pin = inputPin,
                            permissionDashboard = inputPermDashboard,
                            permissionCashier = inputPermCashier,
                            permissionServices = inputPermServices,
                            permissionInventory = inputPermInventory,
                            permissionCustomers = inputPermCustomers,
                            permissionUsers = inputPermUsers,
                            permissionSettings = inputPermSettings,
                            isActive = inputIsActive
                        )
                        showAddUserDialog = false
                    }
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddUserDialog = false }) {
                    Text("Batal")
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
                    Text("Hapus", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTypeUser = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
fun UserSwitchDialog(viewModel: AppViewModel, onDismiss: () -> Unit) {
    val users by viewModel.users.collectAsState()
    var selectedUser by remember { mutableStateOf<User?>(null) }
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
                Text(
                    text = "Masuk / Ganti Pengguna",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Text(
                    text = "Pilih akun pengguna untuk masuk ke dalam sistem:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray
                )
                
                var expanded by remember { mutableStateOf(false) }
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = selectedUser?.let {
                                "${it.name}${if (!it.isActive) " (Nonaktif)" else ""}"
                            } ?: "Pilih Akun...",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        users.forEach { u ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("${u.name} (${u.role})")
                                        if (!u.isActive) {
                                            Text(
                                                text = "Nonaktif",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    selectedUser = u
                                    pinInput = ""
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                val chosenUser = selectedUser
                if (chosenUser != null && !chosenUser.isActive) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("switch_user_inactive_warning")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Block,
                                contentDescription = "Nonaktif",
                                tint = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "Akun \"${chosenUser.name}\" sedang dinonaktifkan oleh Admin dan tidak dapat membuka aplikasi.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                } else if (chosenUser != null) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4) pinInput = it },
                        label = { Text("PIN 4-Digit") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Batal")
                    }

                    Button(
                        onClick = {
                            val user = selectedUser
                            if (user != null) {
                                when (viewModel.switchUser(user, pinInput)) {
                                    AppViewModel.UserSwitchStatus.SUCCESS -> {
                                        Toast.makeText(context, "Selamat datang, ${user.name}!", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    }
                                    AppViewModel.UserSwitchStatus.INACTIVE -> {
                                        Toast.makeText(context, "Akun ${user.name} sedang dinonaktifkan oleh Admin!", Toast.LENGTH_LONG).show()
                                    }
                                    AppViewModel.UserSwitchStatus.WRONG_PIN -> {
                                        Toast.makeText(context, "PIN yang Anda masukkan salah!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        enabled = selectedUser != null && selectedUser?.isActive == true && pinInput.length >= 4,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Masuk")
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
                    color = Color.Gray
                )
                
                var expanded by remember { mutableStateOf(false) }
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Admin: ${selectedUser?.name ?: "Pilih"}", fontWeight = FontWeight.SemiBold)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        adminUsers.forEach { u ->
                            DropdownMenuItem(
                                text = { Text(u.name) },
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
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Batal")
                    }

                    Button(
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
                        enabled = pinInput.length >= 4,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Setujui")
                    }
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
                        shape = RoundedCornerShape(12.dp)
                    )
                    
                    Button(
                        onClick = { 
                            newName = searchQuery
                            showAddForm = true 
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer, 
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buat Pelanggan Baru", fontWeight = FontWeight.SemiBold)
                    }
                    
                    Divider(color = MaterialTheme.colorScheme.surfaceVariant)
                    
                    if (filtered.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("Tidak ada pelanggan ditemukan", color = Color.Gray, fontSize = 13.sp)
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
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(cust.name, fontWeight = FontWeight.Bold, color = Color.Black, fontSize = 14.sp)
                                            Text(cust.phone, fontSize = 12.sp, color = Color.DarkGray)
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
                            shape = RoundedCornerShape(12.dp)
                        )
                        
                        OutlinedTextField(
                            value = newPhone,
                            onValueChange = { newPhone = it },
                            label = { Text("No WhatsApp (Contoh: 08123456789)") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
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
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Kembali")
                        }

                        Button(
                            onClick = {
                                if (newName.trim().isEmpty() || newPhone.trim().isEmpty()) {
                                    Toast.makeText(context, "Nama dan No WhatsApp wajib diisi!", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                onAddNewCustomer(newName.trim(), newPhone.trim())
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Simpan & Pilih")
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Text("Tutup")
                        }
                    }
                }
            }
        }
    }
}

fun saveReceiptToGallery(context: android.content.Context, receipt: Transaction, viewModel: AppViewModel) {
    try {
        val parsedItems = parseReceiptItems(receipt.itemsJson)
        val width = 600
        val itemHeight = parsedItems.size * 50
        val height = 780 + itemHeight
        
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            isAntiAlias = true
            textSize = 22f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.NORMAL)
        }
        
        val boldPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            isAntiAlias = true
            textSize = 24f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
        
        val titlePaint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK
            isAntiAlias = true
            textSize = 30f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
        
        var y = 60f
        
        val sName = viewModel.shopName.value.uppercase()
        val sAddress = viewModel.shopAddress.value
        val sPhone = viewModel.shopPhone.value
        val sFooter = viewModel.shopFooter.value

        // Header
        canvas.drawText(sName, (width - titlePaint.measureText(sName)) / 2, y, titlePaint)
        y += 40f
        canvas.drawText(sAddress, (width - paint.measureText(sAddress)) / 2, y, paint)
        y += 35f
        canvas.drawText("Telp/WA: $sPhone", (width - paint.measureText("Telp/WA: $sPhone")) / 2, y, paint)
        y += 45f
        
        val dash = "--------------------------------------"
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 40f
        
        canvas.drawText("Struk Pembayaran / Nota", (width - boldPaint.measureText("Struk Pembayaran / Nota")) / 2, y, boldPaint)
        y += 45f
        
        val margin = 40f
        canvas.drawText("No Nota:    ${receipt.invoiceNumber}", margin, y, paint)
        y += 35f
        canvas.drawText("Pelanggan:  ${receipt.customerName}", margin, y, paint)
        y += 35f
        canvas.drawText("Metode:     ${receipt.paymentMethod}", margin, y, paint)
        y += 35f
        val kasirName = viewModel.currentUser.value?.name ?: "System"
        canvas.drawText("Dibuat Oleh: $kasirName", margin, y, paint)
        y += 45f
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 40f
        
        parsedItems.forEach { item ->
            canvas.drawText(item.name, margin, y, boldPaint)
            y += 35f
            val qtyStr = "${item.qty} x ${viewModel.formatCurrency(item.price)}"
            val totalStr = viewModel.formatCurrency(item.price * item.qty)
            canvas.drawText(qtyStr, margin, y, paint)
            canvas.drawText(totalStr, width - margin - paint.measureText(totalStr), y, boldPaint)
            y += 45f
        }
        
        canvas.drawText(dash, (width - paint.measureText(dash)) / 2, y, paint)
        y += 40f
        
        val subtotalStr = viewModel.formatCurrency(receipt.subtotal)
        canvas.drawText("Subtotal:", margin, y, paint)
        canvas.drawText(subtotalStr, width - margin - paint.measureText(subtotalStr), y, paint)
        y += 35f
        
        if (receipt.discount > 0) {
            val discStr = "- ${viewModel.formatCurrency(receipt.discount)}"
            canvas.drawText("Diskon:", margin, y, paint)
            canvas.drawText(discStr, width - margin - paint.measureText(discStr), y, paint)
            y += 35f
        }
        
        val grandTotalStr = viewModel.formatCurrency(receipt.grandTotal)
        canvas.drawText("Total Bayar:", margin, y, boldPaint)
        canvas.drawText(grandTotalStr, width - margin - boldPaint.measureText(grandTotalStr), y, boldPaint)
        y += 40f
        
        val paidStr = viewModel.formatCurrency(receipt.paidAmount)
        canvas.drawText("Dibayar:", margin, y, paint)
        canvas.drawText(paidStr, width - margin - paint.measureText(paidStr), y, paint)
        y += 35f
        
        val changeStr = viewModel.formatCurrency(receipt.changeAmount)
        canvas.drawText("Kembalian:", margin, y, paint)
        canvas.drawText(changeStr, width - margin - paint.measureText(changeStr), y, paint)
        y += 50f
        
        canvas.drawText(sFooter, (width - paint.measureText(sFooter)) / 2, y, paint)
        y += 35f
        canvas.drawText("Barang servis digaransi 1 bulan.", (width - paint.measureText("Barang servis digaransi 1 bulan.")) / 2, y, paint)
        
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
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            android.widget.Toast.makeText(context, "Struk berhasil disimpan ke Galeri Foto!", android.widget.Toast.LENGTH_LONG).show()
        } else {
            android.widget.Toast.makeText(context, "Gagal menyimpan ke Galeri.", android.widget.Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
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
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Filter Rentang Laporan Berkala",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A1C18)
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
                                .clip(RoundedCornerShape(8.dp))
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
                                color = if (isSelected) Color.White else Color(0xFF43493E),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val context = androidx.compose.ui.platform.LocalContext.current
                
                when (periodType) {
                    "Harian" -> {
                        Text("Pilih Hari", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = Color.Gray)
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
                                shape = RoundedCornerShape(8.dp),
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
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID")).format(selectedDayCal.value.time),
                                    fontSize = 12.sp,
                                    color = Color.White
                                )
                            }
                            
                            OutlinedButton(
                                onClick = {
                                    val clone = selectedDayCal.value.clone() as Calendar
                                    clone.add(Calendar.DAY_OF_YEAR, 1)
                                    selectedDayCal.value = clone
                                    activeDataPoint = null
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.size(40.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Berikutnya")
                            }
                        }
                    }
                    "Bulanan" -> {
                        Text("Pilih Bulan & Tahun", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = Color.Gray)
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
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(indonesianMonths[selectedReportMonthIdx], fontSize = 12.sp, maxLines = 1)
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                                DropdownMenu(expanded = expM, onDismissRequest = { expM = false }) {
                                    indonesianMonths.forEachIndexed { idx, name ->
                                        DropdownMenuItem(
                                            text = { Text(name, fontSize = 12.sp) },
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
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(selectedReportYear.toString(), fontSize = 12.sp)
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                                DropdownMenu(expanded = expY, onDismissRequest = { expY = false }) {
                                    yrs.forEach { y ->
                                        DropdownMenuItem(
                                            text = { Text(y.toString(), fontSize = 12.sp) },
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
                        Text("Pilih Tahun Laporan", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = Color.Gray)
                        var expY by remember { mutableStateOf(false) }
                        val currentYr = Calendar.getInstance().get(Calendar.YEAR)
                        val yrs = listOf(currentYr, currentYr - 1, currentYr - 2)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { expY = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Tahun " + selectedReportYearTahunan.toString(), fontSize = 12.sp)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(expanded = expY, onDismissRequest = { expY = false }) {
                                yrs.forEach { y ->
                                    DropdownMenuItem(
                                        text = { Text("Tahun $y", fontSize = 12.sp) },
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
                        Text("Pilih Rentang Waktu", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = Color.Gray)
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
                                Text("Mulai", fontSize = 11.sp, color = Color.Gray)
                                OutlinedButton(
                                    onClick = { sDatePicker.show() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(SimpleDateFormat("dd/MM/yyyy", Locale("id", "ID")).format(customStartDateCal.value.time), fontSize = 11.sp, maxLines = 1)
                                }
                            }
                            
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Selesai", fontSize = 11.sp, color = Color.Gray)
                                OutlinedButton(
                                    onClick = { eDatePicker.show() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(SimpleDateFormat("dd/MM/yyyy", Locale("id", "ID")).format(customEndDateCal.value.time), fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 1: Ringkasan Pendapatan Utama
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ringkasan Pendapatan & Volume", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF1A1C18))
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Omset (Pendapatan)", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                        Text(viewModel.formatCurrency(totalOmsetSum), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF1A1C18))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Profit Bersih", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                        Text(viewModel.formatCurrency(totalProfitSum), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                
                Divider(color = MaterialTheme.colorScheme.secondaryContainer)
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Jumlah Servis Selesai", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                        Text("$totalRepairsCompletedCount Unit", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF1A1C18))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Margin Profit", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                        val marginPercent = if (totalOmsetSum > 0) (totalProfitSum / totalOmsetSum) * 100.0 else 0.0
                        Text("${String.format("%.1f", marginPercent)}%", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = if (marginPercent >= 15) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Card 2: INFO RATA-RATA (Averages)
        Card(
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Info Analisis Rata-Rata", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF1A1C18))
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
                        Text("Rerata Omset $avgLabel", fontSize = 10.sp, color = Color.Gray)
                        Text(viewModel.formatCurrency(averageOmset), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata Profit $avgLabel", fontSize = 10.sp, color = Color.Gray)
                        Text(viewModel.formatCurrency(averageProfit), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                
                Divider(color = MaterialTheme.colorScheme.surfaceVariant)
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata per Transaksi", fontSize = 10.sp, color = Color.Gray)
                        Text(viewModel.formatCurrency(averageTxSize), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rerata Volume Servis", fontSize = 10.sp, color = Color.Gray)
                        val avgReps = totalRepairsCompletedCount.toDouble() / totalDaysInRange
                        Text(String.format("%.1f Unit / Hari", avgReps), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }
        }

        // Card 3: PERSENTASE SERVIS BERHASIL & GAGAL
        Card(
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DoneAll, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rasio Keberhasilan Servis HP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF1A1C18))
                }
                
                Text(
                    text = "Berdasarkan $totalFinalizedCount data servisan yang sudah diselesaikan/terminal pada periode terpilih.",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
                
                if (totalFinalizedCount == 0) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Belum ada data final (Selesai/Diambil/Batal) pada periode ini.", fontSize = 11.sp, color = Color.Gray)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(8.dp))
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
                                Text("Berhasil: $successCount Unit (${String.format("%.1f", successPercent)}%)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                                Text("Gagal (Tidak Bisa): $tidakBisaCount Unit (${String.format("%.1f", tidakBisaPercent)}%)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                                Text("Gagal (Dibatalkan Customer): $customerBatalCount Unit (${String.format("%.1f", cancelledPercent)}%)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Top Kasus Kerusakan",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF11130F)
                    )
                    
                    if (topDamages.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Tidak ada data.", fontSize = 11.sp, color = Color.Gray)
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
                                        Text(damage, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                        Text("$count unit", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Top Model / Tipe HP",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF11130F)
                    )
                    
                    if (topDevices.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Tidak ada data.", fontSize = 11.sp, color = Color.Gray)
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
                                        Text(model, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                        Text("$count unit", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = Color.White),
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
                        color = Color(0xFF1A1C18)
                    )
                    
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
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
                                    color = if (act) Color.White else Color(0xFF43493E),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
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
                                        .clip(RoundedCornerShape(8.dp))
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
                                                                    colors = listOf(MaterialTheme.colorScheme.tertiary, Color(0xFF15803D))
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
                                                                    colors = listOf(Color(0xFF06B6D4), Color(0xFF0E7490))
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
                                                                colors = listOf(MaterialTheme.extendedColors.warning, Color(0xFFB45309))
                                                            )
                                                        )
                                                )
                                            }
                                        }
                                    }
                                    
                                    Text(
                                        text = pt.label,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.Black,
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
                                    Text("Omset", fontSize = 10.sp, color = Color.Gray)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(Color(0xFF06B6D4), CircleShape))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Profit Bersih", fontSize = 10.sp, color = Color.Gray)
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(MaterialTheme.extendedColors.warning, CircleShape))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Servisan Selesai (Unit)", fontSize = 10.sp, color = Color.Gray)
                                }
                            }
                        }
                        
                        if (activeDataPoint != null) {
                            val pt = activeDataPoint!!
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = pt.fullDateLabel,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Omset:", fontSize = 11.sp, color = Color.Gray)
                                        Text(viewModel.formatCurrency(pt.omset), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Profit Bersih:", fontSize = 11.sp, color = Color.Gray)
                                        Text(viewModel.formatCurrency(pt.profit), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Jumlah Servis Selesai:", fontSize = 11.sp, color = Color.Gray)
                                        Text("${pt.servisanCount} Unit", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "💡 Tips: Ketuk salah satu batang grafik untuk melihat angka detail.",
                                fontSize = 10.sp,
                                color = Color.Gray,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                }
            }
        }

        // Card 6: TABEL RINCIAN BERKALA
        Card(
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (periodType == "Harian") "Rincian Transaksi Hari Ini" else "Tabel Rincian Berkala",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A1C18)
                )
                
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp))
                ) {
                    if (periodType == "Harian") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("No. Faktur", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F))
                            Text("Pelanggan", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F))
                            Text("Omset", modifier = Modifier.weight(1.1f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("Profit", modifier = Modifier.weight(1.1f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        }
                        
                        if (rangeTransactions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Tidak ada transaksi untuk hari ini.", fontSize = 11.sp, color = Color.Gray)
                            }
                        } else {
                            rangeTransactions.forEachIndexed { index, tx ->
                                val rowBg = if (index % 2 == 1) Color(0xFFF8FAF7) else Color.White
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
                                    Text(tx.invoiceNumber, modifier = Modifier.weight(1.2f), fontSize = 10.sp, color = Color(0xFF43493E), fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(tx.customerName, modifier = Modifier.weight(1.2f), fontSize = 11.sp, color = Color.Black, maxLines = 1)
                                    Text(viewModel.formatCurrency(tx.grandTotal), modifier = Modifier.weight(1.1f), fontSize = 11.sp, color = Color.Black, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                                    Text(viewModel.formatCurrency(profit), modifier = Modifier.weight(1.1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End)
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
                            Text("Periode", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F))
                            Text("Omset", modifier = Modifier.weight(1.3f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("Profit", modifier = Modifier.weight(1.3f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("Servis", modifier = Modifier.weight(0.7f), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF11130F), textAlign = androidx.compose.ui.text.style.TextAlign.End)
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
                                val rowBg = if (index % 2 == 1) Color(0xFFF8FAF7) else Color.White
                                
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(pt.fullDateLabel.replace("Tanggal ", ""), modifier = Modifier.weight(1.2f), fontSize = 11.sp, color = Color(0xFF43493E), fontWeight = FontWeight.Bold)
                                    Text(viewModel.formatCurrency(pt.omset), modifier = Modifier.weight(1.3f), fontSize = 11.sp, color = Color.Black, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                                    Text(viewModel.formatCurrency(pt.profit), modifier = Modifier.weight(1.3f), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                                    Text("${pt.servisanCount} Unit", modifier = Modifier.weight(0.7f), fontSize = 11.sp, color = Color.Black, textAlign = androidx.compose.ui.text.style.TextAlign.End)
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
                        Text("TOTAL", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = Color(0xFF11130F))
                        if (periodType == "Harian") {
                            Text(viewModel.formatCurrency(totalOmsetSum), modifier = Modifier.weight(1.2f), fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = Color.Black, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text(viewModel.formatCurrency(totalProfitSum), modifier = Modifier.weight(1.2f), fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        } else {
                            Text(viewModel.formatCurrency(totalOmsetSum), modifier = Modifier.weight(1.3f), fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = Color.Black, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text(viewModel.formatCurrency(totalProfitSum), modifier = Modifier.weight(1.3f), fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            Text("$totalRepairsCompletedCount Unit", modifier = Modifier.weight(0.7f), fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = Color.Black, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        }
                    }
                }
            }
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
            color = Color(0xFF11130F)
        )
        Text(
            text = "Hitung estimasi ganti LCD dengan rumus khusus, atau cari history kasus kerusakan yang pernah ditangani di database berdasarkan merek HP.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray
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
                .clip(RoundedCornerShape(24.dp)),
            colors = CardDefaults.cardColors(containerColor = Color.White)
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
                            color = Color(0xFF11130F)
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
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Pilih Tipe HP & Kasus", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.Black)
            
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
                    Text("Tipe HP", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                    Box {
                        OutlinedTextField(
                            value = brandSelection,
                            onValueChange = { 
                                brandSelection = it
                                brandExpanded = true
                            },
                            placeholder = { Text("Ketik tipe HP...", fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            trailingIcon = {
                                IconButton(onClick = { brandExpanded = !brandExpanded }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                            }
                        )
                        
                        DropdownMenu(
                            expanded = brandExpanded && filteredBrands.isNotEmpty(),
                            onDismissRequest = { brandExpanded = false },
                            properties = PopupProperties(focusable = false),
                            modifier = Modifier.width(200.dp).heightIn(max = 240.dp)
                        ) {
                            filteredBrands.take(15).forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model, fontSize = 12.sp) },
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
                    Text("Kasus / Kerusakan", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                    Box {
                        OutlinedTextField(
                            value = caseSelection,
                            onValueChange = { 
                                caseSelection = it
                                caseExpanded = true
                            },
                            placeholder = { Text("Ketik kerusakan...", fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            trailingIcon = {
                                IconButton(onClick = { caseExpanded = !caseExpanded }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                            }
                        )
                        
                        DropdownMenu(
                            expanded = caseExpanded && filteredCases.isNotEmpty(),
                            onDismissRequest = { caseExpanded = false },
                            properties = PopupProperties(focusable = false),
                            modifier = Modifier.width(200.dp).heightIn(max = 240.dp)
                        ) {
                            filteredCases.take(15).forEach { damage ->
                                DropdownMenuItem(
                                    text = { Text(damage, fontSize = 12.sp) },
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
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Estimator Khusus Ganti LCD", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                }

                if (matchingLcdParts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ditemukan ${matchingLcdParts.size} sparepart LCD di stok untuk \"${brandSelection}\":", fontSize = 11.sp, color = Color.Gray)
                        
                        if (sellPriceOptions.size >= 2) {
                            Text("Pilih salah satu harga jual di bawah:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                sellPriceOptions.take(2).forEachIndexed { idx, price ->
                                    val isSelected = selectedSellPriceOption == price
                                    Card(
                                        shape = RoundedCornerShape(10.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) Color(0xFFE2EBE1) else Color.White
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
                                            Text("Pilihan ${idx + 1}", fontSize = 10.sp, color = Color.Gray)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(viewModel.formatCurrency(price), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            
                                            val matchingNames = matchingLcdParts.filter { it.sellPrice == price }.map { it.name }
                                            if (matchingNames.isNotEmpty()) {
                                                Text(matchingNames.first(), fontSize = 8.sp, color = Color.DarkGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                                
                                val isCustomSelected = selectedSellPriceOption == null
                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isCustomSelected) Color(0xFFE2EBE1) else Color.White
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
                                        Text("Kustom HPP", fontSize = 10.sp, color = Color.Gray)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text("Manual", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                        Text("Ketik HPP", fontSize = 8.sp, color = Color.DarkGray)
                                    }
                                }
                            }
                        } else {
                            val price = sellPriceOptions.firstOrNull() ?: 0.0
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFE2EBE1)),
                                border = BorderStroke(1.dp, Color(0xFFCCD7CA)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Menggunakan Harga Jual dari Stok:", fontSize = 10.sp, color = Color.Gray)
                                        Text(matchingLcdParts.first().name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                    }
                                    Text(viewModel.formatCurrency(price), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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
                        Text("⚠️ Sparepart LCD untuk \"${brandSelection}\" tidak ditemukan di stok. Silakan ketik HPP secara manual:", fontSize = 11.sp, color = Color(0xFFC0392B))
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
                        Text("Rincian Estimasi Biaya (Harga Jual LCD + Jasa Pasang):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                        
                        if (selectedSellPriceOption != null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Harga Jual LCD (dari Stok):", fontSize = 11.sp, color = Color.Black)
                                Text(viewModel.formatCurrency(customSellingPriceCalculated), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Harga Pokok LCD (HPP):", fontSize = 11.sp, color = Color.Black)
                                Text(viewModel.formatCurrency(hpp), fontSize = 11.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Markup Toko (80%):", fontSize = 11.sp, color = Color.Black)
                                Text(viewModel.formatCurrency(hpp * 0.8), fontSize = 11.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Harga Jual LCD Terhitung:", fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                                Text(viewModel.formatCurrency(customSellingPriceCalculated), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Jasa Pasang LCD Standard:", fontSize = 11.sp, color = Color.Black)
                            Text(viewModel.formatCurrency(jasaPasang), fontSize = 11.sp)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Total Estimasi Biaya Servis", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
                                    Text("Untuk HP ${finalBrand}", fontSize = 10.sp, color = Color.White.copy(alpha = 0.6f))
                                }
                                Text(
                                    text = viewModel.formatCurrency(finalEstimatedPrice),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Masukkan harga pokok atau pilih LCD dari stok terlebih dahulu untuk menghitung estimasi.", fontSize = 11.sp, color = Color.Gray, textAlign = TextAlign.Center)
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
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Referensi History Kasus Serupa", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.Black)
            
            Text(
                text = "Mencari data kasus [${finalCase}] pada HP merek [${finalBrand}] di database.",
                fontSize = 11.sp,
                color = Color.Gray
            )

            if (pastMatches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFFF3CD), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFF856404), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Belum ada rekam kasus serupa di database.", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF856404))
                        }
                        Text("Berikut adalah perkiraan biaya standar berdasarkan tingkat kesulitan reparasi:", fontSize = 11.sp, color = Color(0xFF856404))
                        
                        Divider(color = Color(0xFFF8EDC1), modifier = Modifier.padding(vertical = 4.dp))
                        
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kesulitan Rendah (Baterai/Charger):", fontSize = 11.sp, color = Color.Black)
                            Text("Rp 50.000 - Rp 150.000", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kesulitan Sedang (LCD/Backglass):", fontSize = 11.sp, color = Color.Black)
                            Text("Rp 150.000 - Rp 350.000", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kesulitan Tinggi (Mati Total/IC):", fontSize = 11.sp, color = Color.Black)
                            Text("Rp 350.000 - Rp 750.000+", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        
                        Text("* Belum termasuk biaya sparepart khusus jika dibutuhkan.", fontSize = 10.sp, color = Color.Gray)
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
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Text("Statistik Biaya Kasus Lampau:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Kasus Ditangani:", fontSize = 11.sp)
                                Text("${pastMatches.size} Kali", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Biaya Terendah:", fontSize = 11.sp)
                                Text(viewModel.formatCurrency(minPrice), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Biaya Tertinggi:", fontSize = 11.sp)
                                Text(viewModel.formatCurrency(maxPrice), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Rata-rata Biaya:", fontSize = 11.sp)
                                Text(viewModel.formatCurrency(avgPrice), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    Text("Daftar Detail Kasus Lampau:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    
                    pastMatches.take(3).forEach { match ->
                        Card(
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAF7)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(match.deviceModel, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                    Text(viewModel.formatCurrency(match.totalPrice), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                Text("Kerusakan: ${match.damageDescription}", fontSize = 10.sp, color = Color.Gray)
                                if (match.notes.isNotBlank()) {
                                    Text("Catatan Teknisi: ${match.notes}", fontSize = 10.sp, color = Color.Gray)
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


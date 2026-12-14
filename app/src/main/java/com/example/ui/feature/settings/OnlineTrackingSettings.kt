package com.example.ui.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RepairRecord
import com.example.data.telegram.TelegramBotEngine
import com.example.data.telegram.TelegramBotPreferences
import com.example.data.tracking.OnlineTrackingManager
import com.example.data.tracking.TrackingMode
import com.example.ui.AppViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OnlineTrackingSettings(viewModel: AppViewModel) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val config by viewModel.onlineTrackingConfig.collectAsState()
    val backupConfig by viewModel.gitHubBackupConfig.collectAsState()
    val syncUiState by viewModel.trackingSyncUiState.collectAsState()
    val repairs by viewModel.repairs.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isUserAdmin = currentUser?.role?.equals("Admin", ignoreCase = true) == true
    val botUsernameState by TelegramBotEngine.botUsername.collectAsState()
    val cachedBotUsername = botUsernameState?.takeIf { it.isNotBlank() }
        ?: TelegramBotPreferences.getCachedBotUsername(context)

    var repoInput by remember { mutableStateOf(config.githubRepo) }
    var tokenInput by remember { mutableStateOf(config.githubToken) }
    var branchInput by remember { mutableStateOf(config.githubBranch) }
    var folderInput by remember { mutableStateOf(config.docsFolder) }
    var customUrlInput by remember { mutableStateOf(config.customUrlTemplate) }

    LaunchedEffect(config.githubRepo) {
        if (config.githubRepo.isNotBlank() && config.githubRepo.trim() != repoInput.trim()) {
            repoInput = config.githubRepo
        }
    }
    LaunchedEffect(config.githubToken) {
        if (config.githubToken.isNotBlank() && config.githubToken.trim() != tokenInput.trim()) {
            tokenInput = config.githubToken
        }
    }
    LaunchedEffect(config.githubBranch) {
        if (config.githubBranch.isNotBlank() && config.githubBranch.trim() != branchInput.trim()) {
            branchInput = config.githubBranch
        }
    }
    LaunchedEffect(config.docsFolder) {
        if (config.docsFolder.trim() != folderInput.trim() && folderInput.isNotBlank()) {
            folderInput = config.docsFolder
        }
    }
    LaunchedEffect(config.customUrlTemplate) {
        if (config.customUrlTemplate.isNotBlank() && config.customUrlTemplate.trim() != customUrlInput.trim()) {
            customUrlInput = config.customUrlTemplate
        }
    }

    var showToken by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var isDiagnosing by remember { mutableStateOf(false) }
    var diagResult by remember { mutableStateOf<OnlineTrackingManager.PortalDiagnosticResult?>(null) }

    val sampleRepair = remember(repairs) {
        repairs.firstOrNull() ?: RepairRecord(
            customerId = null,
            customerName = "Pelanggan Contoh",
            customerPhone = "",
            deviceModel = "iPhone 13 Pro",
            damageDescription = "Ganti LCD",
            createdAt = 1_734_567_890_000L
        )
    }

    val previewLink = remember(
        sampleRepair.serviceId,
        config,
        cachedBotUsername
    ) {
        viewModel.resolveTrackingLink(sampleRepair)
    }

    val previewQrBitmap = remember(previewLink.qrPayload) {
        viewModel.generateTrackingQrBitmap(sampleRepair, sizePx = 280)
    }

    val previewBarcodeBitmap = remember(sampleRepair.serviceId) {
        viewModel.generateTrackingBarcodeBitmap(sampleRepair, widthPx = 460, heightPx = 90)
    }

    val portalBaseUrl = remember(config, repoInput, folderInput) {
        config.buildGitHubPagesBaseUrl(context)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                text = "Tracking Servis Online & Barcode Pelanggan",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Pelanggan dapat scan QR Code di tanda terima / nota untuk memantau status perbaikan secara online, dan kasir/teknisi dapat mencari tiket lewat kode Barcode 1D.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Card 1: Pratinjau QR Code & Barcode Aktif
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Pratinjau Barcode & QR Pelanggan",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                        )
                        Surface(
                            shape = RadiusSmall,
                            color = if (previewLink.isOnlineUrl) MaterialTheme.extendedColors.successContainer else MaterialTheme.extendedColors.warningContainer
                        ) {
                            Text(
                                text = previewLink.channelLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (previewLink.isOnlineUrl) MaterialTheme.extendedColors.onSuccessContainer else MaterialTheme.extendedColors.onWarningContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            bitmap = previewQrBitmap.asImageBitmap(),
                            contentDescription = "Pratinjau QR Tracking",
                            modifier = Modifier
                                .size(116.dp)
                                .clip(RadiusMedium)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RadiusMedium)
                                .background(Color.White) // Quiet zone wajib putih agar QR dapat dipindai
                                .padding(4.dp)
                                .testTag("tracking_settings_preview_qr"),
                            contentScale = ContentScale.Fit
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Contoh Tiket: ${sampleRepair.serviceId}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tracking_settings_preview_url"),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Portal Web (GitHub): " + (previewLink.webPortalUrl ?: "Belum aktif (isi Repo & Terbitkan di bagian 2)"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (previewLink.webPortalUrl != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Bot Telegram: " + (previewLink.telegramUrl ?: "Belum terdeteksi"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (previewLink.telegramUrl != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                previewLink.customUrl?.let { custom ->
                                    Text(
                                        text = "Web Kustom: $custom",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Image(
                                bitmap = previewBarcodeBitmap.asImageBitmap(),
                                contentDescription = "Pratinjau Barcode 1D",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("tracking_settings_preview_barcode"),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }

                    val linkItems = previewLink.displayLinkItems()
                    if (linkItems.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            linkItems.forEach { (label, url) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
                                            Toast.makeText(context, "$label disalin!", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RadiusMedium,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Salin ${if (label.contains("GitHub")) "Web" else if (label.contains("Telegram")) "TG" else "Link"}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }

                                    Button(
                                        onClick = {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Tidak dapat membuka link: ${e.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        shape = RadiusMedium,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Buka ${if (label.contains("GitHub")) "Portal Web" else if (label.contains("Telegram")) "Telegram" else "Link"}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Mode Prioritas QR Code
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "1. Tujuan Link Saat Pelanggan Scan QR",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TrackingMode.entries.forEach { mode ->
                        val selected = config.preferredMode == mode
                        Surface(
                            shape = RadiusMedium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RadiusMedium)
                                .clickable {
                                    viewModel.updateOnlineTrackingConfig(preferredMode = mode)
                                }
                                .testTag("tracking_mode_${mode.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null
                                )
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Portal Web Online (GitHub Pages)
        item {
            val ext = MaterialTheme.extendedColors
            val cs = MaterialTheme.colorScheme
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = cs.surface),
                border = BorderStroke(1.dp, ext.info.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(ext.infoContainer, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = "Portal Web Tracking",
                                    tint = ext.onInfoContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "2. Portal Web Tracking Online",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Hosting gratis di GitHub Pages (otomatis terbit dari aplikasi)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Switch(
                            checked = config.webPortalEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.updateOnlineTrackingConfig(webPortalEnabled = enabled)
                            },
                            modifier = Modifier.testTag("tracking_web_portal_switch")
                        )
                    }

                    // Sync status banner
                    val syncBg = when {
                        syncUiState.isSyncing -> ext.infoContainer
                        !syncUiState.lastError.isNullOrBlank() -> ext.errorContainer
                        config.lastSyncAt > 0L -> ext.successContainer
                        else -> cs.surfaceContainer
                    }
                    val syncFg = when {
                        syncUiState.isSyncing -> ext.onInfoContainer
                        !syncUiState.lastError.isNullOrBlank() -> ext.onErrorContainer
                        config.lastSyncAt > 0L -> ext.onSuccessContainer
                        else -> cs.onSurfaceVariant
                    }

                    Surface(
                        shape = RadiusMedium,
                        color = syncBg,
                        border = BorderStroke(1.dp, syncFg.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (syncUiState.isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = syncFg
                                    )
                                } else {
                                    Icon(
                                        imageVector = when {
                                            !syncUiState.lastError.isNullOrBlank() -> Icons.Default.ErrorOutline
                                            config.lastSyncAt > 0L -> Icons.Default.CheckCircle
                                            else -> Icons.Default.Info
                                        },
                                        contentDescription = null,
                                        tint = syncFg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                val msg = when {
                                    syncUiState.isSyncing -> "Sedang mengunggah halaman portal & status tiket..."
                                    !syncUiState.lastError.isNullOrBlank() -> syncUiState.lastError ?: ""
                                    config.lastSyncAt > 0L -> {
                                        val dt = SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale("id", "ID"))
                                            .format(Date(config.lastSyncAt))
                                        "${config.lastSyncSummary ?: "Tersinkron"} • $dt"
                                    }
                                    else -> "Isi repository GitHub Public & Token lalu klik 'Terbitkan Portal & Sync'."
                                }
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = syncFg,
                                    maxLines = if (!syncUiState.lastError.isNullOrBlank()) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (!portalBaseUrl.isNullOrBlank()) {
                                Text(
                                    text = "URL Portal: $portalBaseUrl",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = ext.info,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Auto-Sync Saat Status Servis Berubah",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Otomatis perbarui tiket publik 4 detik setelah ada perubahan data servis",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = config.autoSyncOnChange,
                            onCheckedChange = { checked ->
                                viewModel.updateOnlineTrackingConfig(autoSyncOnChange = checked)
                            },
                            modifier = Modifier.testTag("tracking_autosync_switch")
                        )
                    }

                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = {
                            repoInput = it
                            diagResult = null
                            viewModel.updateOnlineTrackingConfig(githubRepo = it)
                        },
                        label = { Text("Repository Publik Portal (owner/nama-repo)") },
                        placeholder = {
                            Text(
                                if (config.useBackupGitHubCreds && backupConfig.repository.isNotBlank()) {
                                    "Kosong = ikut Repo Backup (${backupConfig.repository})"
                                } else {
                                    "contoh: tokoservis/tracking-servis"
                                }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tracking_github_repo_input"),
                        shape = RadiusMedium,
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.FolderShared, contentDescription = null, tint = ext.info)
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Gunakan Token PAT dari Backup GitHub",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Praktis jika Token Backup juga memiliki akses ke repository Portal di atas (Portal tetap butuh repo Public).",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.warning,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = config.useBackupGitHubCreds,
                            onCheckedChange = { useBackup ->
                                diagResult = null
                                viewModel.updateOnlineTrackingConfig(useBackupGitHubCreds = useBackup)
                            },
                            modifier = Modifier.testTag("tracking_use_backup_creds_switch")
                        )
                    }

                    if (!config.useBackupGitHubCreds) {
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = {
                                tokenInput = it
                                diagResult = null
                                viewModel.updateOnlineTrackingConfig(githubToken = it)
                            },
                            label = { Text("GitHub Personal Access Token (PAT)") },
                            placeholder = { Text("github_pat_... atau ghp_...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tracking_github_token_input"),
                            shape = RadiusMedium,
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            leadingIcon = {
                                Icon(Icons.Default.Key, contentDescription = null, tint = ext.info)
                            },
                            trailingIcon = {
                                IconButton(onClick = { showToken = !showToken }) {
                                    Icon(
                                        imageVector = if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showToken) "Sembunyikan Token" else "Tampilkan Token"
                                    )
                                }
                            }
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (showAdvanced) "Sembunyikan Pengaturan Branch & Folder" else "Pengaturan Lanjutan (Branch & Folder Pages)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.extendedColors.info,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                        )
                        Icon(
                            imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.extendedColors.info
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = branchInput,
                                onValueChange = {
                                    branchInput = it
                                    viewModel.updateOnlineTrackingConfig(githubBranch = it)
                                },
                                label = { Text("Branch GitHub Pages") },
                                placeholder = { Text("main atau gh-pages") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tracking_github_branch_input"),
                                shape = RadiusMedium,
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = folderInput,
                                onValueChange = {
                                    folderInput = it
                                    viewModel.updateOnlineTrackingConfig(docsFolder = it)
                                },
                                label = { Text("Folder Publikasi (isi 'docs' atau kosongkan untuk root)") },
                                placeholder = { Text("docs") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tracking_github_folder_input"),
                                shape = RadiusMedium,
                                singleLine = true
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showGuideDialog = true },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("tracking_guide_btn")
                        ) {
                            Icon(Icons.Default.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Panduan Setup", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        if (!portalBaseUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(portalBaseUrl)))
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Gagal membuka browser: ${e.message}", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("tracking_open_portal_btn")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Buka Portal", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            diagResult = null
                            viewModel.syncOnlineTrackingNow(includePortalHtml = true) { res ->
                                val msg = if (res.isSuccess) {
                                    "Portal Web & data tracking berhasil diterbitkan ke GitHub!"
                                } else {
                                    res.exceptionOrNull()?.localizedMessage ?: "Gagal menerbitkan portal."
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !syncUiState.isSyncing && !isDiagnosing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ext.info,
                            contentColor = ext.onInfo
                        ),
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("tracking_publish_now_btn")
                    ) {
                        if (syncUiState.isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = ext.onInfo, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Terbitkan Portal & Sync Sekarang", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = {
                            isDiagnosing = true
                            coroutineScope.launch {
                                val res = viewModel.diagnoseWebTrackingPortal()
                                diagResult = res
                                isDiagnosing = false
                            }
                        },
                        enabled = !syncUiState.isSyncing && !isDiagnosing,
                        shape = RadiusMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("tracking_diagnose_btn")
                    ) {
                        if (isDiagnosing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.HealthAndSafety, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isDiagnosing) "Memeriksa Portal & GitHub Pages..." else "Cek Status Web & Perbaiki Error 404",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    diagResult?.let { diag ->
                        val diagBg = if (diag.isLiveOk) ext.successContainer else ext.errorContainer
                        val diagFg = if (diag.isLiveOk) ext.onSuccessContainer else ext.onErrorContainer
                        Surface(
                            shape = RadiusMedium,
                            color = diagBg,
                            border = BorderStroke(1.dp, diagFg.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tracking_diagnose_result_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (diag.isLiveOk) Icons.Default.Verified else Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = diagFg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = diag.summary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = diagFg
                                    )
                                }
                                Text(
                                    text = diag.details,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 4: Bot Telegram Deep-Link & URL Website Kustom
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "3. Jalur Telegram Deep-Link & Website Kustom",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    val ext4 = MaterialTheme.extendedColors
                    val cs4 = MaterialTheme.colorScheme
                    Surface(
                        shape = RadiusMedium,
                        color = if (!cachedBotUsername.isNullOrBlank()) ext4.successContainer else cs4.surfaceContainer,
                        border = BorderStroke(
                            1.dp,
                            if (!cachedBotUsername.isNullOrBlank()) ext4.success.copy(alpha = 0.45f) else cs4.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SupportAgent,
                                contentDescription = null,
                                tint = if (!cachedBotUsername.isNullOrBlank()) ext4.onSuccessContainer else cs4.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = if (!cachedBotUsername.isNullOrBlank()) {
                                        "Bot Telegram Siap: @$cachedBotUsername"
                                    } else {
                                        "Username Bot Telegram Belum Terdeteksi"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!cachedBotUsername.isNullOrBlank()) ext4.onSuccessContainer else cs4.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (!cachedBotUsername.isNullOrBlank()) {
                                        "Format link: https://t.me/$cachedBotUsername?start=SRV-xxx (pelanggan langsung melihat status & otomatis berlangganan notifikasi)."
                                    } else {
                                        "Buka tab 'Bot Telegram' dan uji koneksi bot agar QR Deep-Link Telegram aktif otomatis."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = customUrlInput,
                        onValueChange = {
                            customUrlInput = it
                            viewModel.updateOnlineTrackingConfig(customUrlTemplate = it)
                        },
                        label = { Text("Template URL Website Kustom (Opsional)") },
                        placeholder = { Text("https://tracking.tokoanda.com/?kode={kode}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tracking_custom_url_input"),
                        shape = RadiusMedium,
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    )
                    Text(
                        text = "Gunakan placeholder {kode} agar otomatis diganti kode tiket servis (mis. SRV-173...).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (isUserAdmin) {
            item {
                WebReportPublishCard(viewModel = viewModel)
            }
        }
    }

    if (showGuideDialog) {
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = {
                Text("Panduan Setup Portal Web Tracking", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Portal ini 100% gratis, responsif di HP pelanggan, dan hanya mempublikasikan status tiket yang aman (nama disamarkan, tanpa harga modal/HPP maupun catatan PIN internal).",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("1. Buat Repository PUBLIC di GitHub (Penting Anti-404)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extendedColors.info)
                    Text(
                        "Masuk ke github.com > New Repository > beri nama (misal: tracking-servis) > WAJIB pilih Public (repo Private menyebabkan Error 404 pada GitHub Pages gratis, jadi pisahkan dari repo Backup DB Private) > centang 'Add a README file'.",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text("2. Buat PAT Token dengan Izin Contents & Pages", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extendedColors.info)
                    Text(
                        "Buat Fine-grained Token pada repo tersebut dengan izin 'Contents: Read and write' DAN 'Pages: Read and write' (atau Classic Token scope 'repo'). Dengan izin ini, aplikasi otomatis mengaktifkan GitHub Pages saat Anda menekan 'Terbitkan Portal & Sync Sekarang'.",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text("3. Verifikasi Jika Masih Error 404", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extendedColors.info)
                    Text(
                        "Jika token belum memiliki izin Pages, aktifkan 1x di GitHub Settings > Pages > Source: 'Deploy from a branch' (main / /docs) > Save. GitHub perlu 30-90 detik untuk build pertama kali; gunakan tombol 'Cek Status Web & Perbaiki Error 404' untuk memastikan link sudah HTTP 200 OK.",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showGuideDialog = false }) {
                    Text("Mengerti")
                }
            }
        )
    }
}

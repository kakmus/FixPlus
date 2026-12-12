package com.example.ui.feature.settings

import android.app.TimePickerDialog
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.AppViewModel
import com.example.ui.AutoBackupPhase
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GitHubBackupCard(viewModel: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val config by viewModel.gitHubBackupConfig.collectAsState()
    val uiState by viewModel.autoBackupUiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refreshGitHubBackupStatus()
    }

    var repoInput by remember { mutableStateOf(config.repository) }
    var tokenInput by remember { mutableStateOf(config.token) }
    var branchInput by remember { mutableStateOf(config.branch) }
    var pathInput by remember { mutableStateOf(config.filePath) }

    LaunchedEffect(config.repository) {
        if (config.repository.isNotBlank() && config.repository.trim() != repoInput.trim()) {
            repoInput = config.repository
        }
    }
    LaunchedEffect(config.token) {
        if (config.token.isNotBlank() && config.token.trim() != tokenInput.trim()) {
            tokenInput = config.token
        }
    }
    LaunchedEffect(config.branch) {
        if (config.branch.isNotBlank() && config.branch.trim() != branchInput.trim()) {
            branchInput = config.branch
        }
    }
    LaunchedEffect(config.filePath) {
        if (config.filePath.isNotBlank() && config.filePath.trim() != pathInput.trim()) {
            pathInput = config.filePath
        }
    }

    var showToken by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResultMsg by remember { mutableStateOf<String?>(null) }
    var isTestSuccess by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }

    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val accentColor = cs.primary

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.45f)),
        shape = RadiusLarge
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Toggle Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(cs.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Backup,
                            contentDescription = "Auto Backup GitHub",
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "5. Backup Harian DB ke GitHub",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Otomatis unggah file .db setiap hari pukul ${config.formattedScheduleTime()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { checked ->
                        viewModel.updateGitHubBackupConfig(
                            enabled = checked,
                            token = tokenInput,
                            repository = repoInput,
                            branch = branchInput,
                            filePath = pathInput
                        )
                        val msg = if (checked) {
                            "Backup harian GitHub aktif (setiap hari pukul ${config.formattedScheduleTime()})."
                        } else {
                            "Backup harian GitHub dinonaktifkan."
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("github_auto_backup_switch")
                )
            }

            // Live Auto Backup Status Banner
            val bannerColors = when (uiState.phase) {
                AutoBackupPhase.WAITING -> Triple(ext.infoContainer, ext.onInfoContainer, ext.info.copy(alpha = 0.4f))
                AutoBackupPhase.BACKING_UP -> Triple(ext.infoContainer, ext.onInfoContainer, ext.info.copy(alpha = 0.5f))
                AutoBackupPhase.SUCCESS, AutoBackupPhase.IDLE -> Triple(ext.successContainer, ext.onSuccessContainer, ext.success.copy(alpha = 0.4f))
                AutoBackupPhase.ERROR -> Triple(ext.errorContainer, ext.onErrorContainer, ext.error.copy(alpha = 0.4f))
                AutoBackupPhase.NOT_CONFIGURED -> Triple(ext.warningContainer, ext.onWarningContainer, ext.warning.copy(alpha = 0.4f))
                AutoBackupPhase.DISABLED -> Triple(cs.surfaceContainer, cs.onSurfaceVariant, cs.outlineVariant)
            }

            Surface(
                shape = RadiusMedium,
                color = bannerColors.first,
                border = BorderStroke(1.dp, bannerColors.third),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (uiState.phase) {
                            AutoBackupPhase.WAITING -> Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = bannerColors.second,
                                modifier = Modifier.size(18.dp)
                            )
                            AutoBackupPhase.BACKING_UP -> CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = bannerColors.second
                            )
                            AutoBackupPhase.SUCCESS, AutoBackupPhase.IDLE -> Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = bannerColors.second,
                                modifier = Modifier.size(18.dp)
                            )
                            AutoBackupPhase.ERROR -> Icon(
                                Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = bannerColors.second,
                                modifier = Modifier.size(18.dp)
                            )
                            AutoBackupPhase.NOT_CONFIGURED -> Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = bannerColors.second,
                                modifier = Modifier.size(18.dp)
                            )
                            AutoBackupPhase.DISABLED -> Icon(
                                Icons.Default.PauseCircleOutline,
                                contentDescription = null,
                                tint = bannerColors.second,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        val statusText = when (uiState.phase) {
                            AutoBackupPhase.WAITING -> "Menunggu jadwal backup harian pukul ${config.formattedScheduleTime()}"
                            AutoBackupPhase.BACKING_UP -> "Sedang mengunggah file database (.db) ke GitHub..."
                            AutoBackupPhase.SUCCESS -> "Backup ke GitHub berhasil! Terjadwal tiap hari pukul ${config.formattedScheduleTime()}"
                            AutoBackupPhase.IDLE -> "Aktif — Backup otomatis setiap hari pukul ${config.formattedScheduleTime()}"
                            AutoBackupPhase.ERROR -> "Backup gagal: ${uiState.lastError ?: "Terjadi kesalahan"}"
                            AutoBackupPhase.NOT_CONFIGURED -> "Lengkapi Repository & Token GitHub agar backup harian berjalan."
                            AutoBackupPhase.DISABLED -> "Backup harian nonaktif. Aktifkan sakelar di atas untuk memulai."
                        }

                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = bannerColors.second,
                            maxLines = if (uiState.phase == AutoBackupPhase.ERROR) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (uiState.phase == AutoBackupPhase.WAITING) {
                        if (uiState.changedTables.isNotEmpty()) {
                            Text(
                                text = "Tabel berubah: ${uiState.changedTables.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = bannerColors.second.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.cancelPendingGitHubBackup() },
                                shape = RadiusSmall,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("github_cancel_pending_button")
                            ) {
                                Text(
                                    "Batalkan Antrean",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = {
                                    viewModel.triggerGitHubBackupNow("Backup Manual Segera") { res ->
                                        if (res.isSuccess) {
                                            Toast.makeText(context, "Database berhasil dibackup ke GitHub!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, res.exceptionOrNull()?.localizedMessage ?: "Gagal backup", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                shape = RadiusSmall,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accentColor,
                                    contentColor = cs.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("github_flush_now_button")
                            ) {
                                Text(
                                    "Unggah Sekarang",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (config.enabled && config.isValid() && uiState.nextBackupAt > 0L) {
                        val nextFormatted = SimpleDateFormat("EEEE, dd MMM yyyy • HH:mm", Locale("id", "ID"))
                            .format(Date(uiState.nextBackupAt))
                        Text(
                            text = "Jadwal berikutnya: $nextFormatted",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = bannerColors.second.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (uiState.lastBackupAt > 0L) {
                        val formattedTime = SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale("id", "ID"))
                            .format(Date(uiState.lastBackupAt))
                        Text(
                            text = "Terakhir dibackup: $formattedTime • ${uiState.lastBackupSummary ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Pengaturan Jam Backup Harian
            Surface(
                shape = RadiusMedium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        TimePickerDialog(
                            context,
                            { _, hourOfDay, minute ->
                                viewModel.updateGitHubBackupConfig(
                                    token = tokenInput,
                                    repository = repoInput,
                                    branch = branchInput,
                                    filePath = pathInput,
                                    scheduleHour = hourOfDay,
                                    scheduleMinute = minute
                                )
                                val label = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                                Toast.makeText(
                                    context,
                                    "Jadwal backup harian diatur ke pukul $label.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            config.scheduleHour,
                            config.scheduleMinute,
                            true
                        ).show()
                    }
                    .testTag("github_schedule_time_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Jam Backup Harian",
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Jam Backup Harian",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Berjalan 1x sehari secara otomatis",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RadiusSmall,
                        color = accentColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = config.formattedScheduleTime(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = accentColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Ubah Jam",
                                tint = accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            // Repository Input
            OutlinedTextField(
                value = repoInput,
                onValueChange = {
                    repoInput = it
                    viewModel.updateGitHubBackupConfig(repository = it)
                },
                label = { Text("Repository GitHub (owner/nama-repo)") },
                placeholder = { Text("contoh: budiservis/fixplus-db-backup") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_repo_input"),
                shape = RadiusMedium,
                singleLine = true,
                leadingIcon = {
                    Icon(Icons.Default.FolderShared, contentDescription = null, tint = accentColor)
                }
            )

            // Personal Access Token Input
            OutlinedTextField(
                value = tokenInput,
                onValueChange = {
                    tokenInput = it
                    viewModel.updateGitHubBackupConfig(token = it)
                },
                label = { Text("GitHub Personal Access Token (PAT)") },
                placeholder = { Text("github_pat_... atau ghp_...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_token_input"),
                shape = RadiusMedium,
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, tint = accentColor)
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

            // Advanced Settings Toggle (Branch & File Path)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (showAdvanced) "Sembunyikan Pengaturan Lanjutan (Branch & Path)" else "Pengaturan Lanjutan (Branch & Lokasi File)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                )
                Icon(
                    imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = accentColor
                )
            }

            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = branchInput,
                        onValueChange = {
                            branchInput = it
                            viewModel.updateGitHubBackupConfig(branch = it)
                        },
                        label = { Text("Nama Branch") },
                        placeholder = { Text("main") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_branch_input"),
                        shape = RadiusMedium,
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = pathInput,
                        onValueChange = {
                            pathInput = it
                            viewModel.updateGitHubBackupConfig(filePath = it)
                        },
                        label = { Text("Path File Backup di Repo") },
                        placeholder = { Text("backup/fixplus_backup.db") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_filepath_input"),
                        shape = RadiusMedium,
                        singleLine = true
                    )
                }
            }

            // Connection Test Result
            if (testResultMsg != null) {
                Surface(
                    shape = RadiusSmall,
                    color = if (isTestSuccess) ext.successContainer else ext.errorContainer,
                    border = BorderStroke(1.dp, if (isTestSuccess) ext.success.copy(alpha = 0.45f) else ext.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = testResultMsg ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp),
                        color = if (isTestSuccess) ext.onSuccessContainer else ext.onErrorContainer
                    )
                }
            }

            // Action Buttons Row 1: Guide & Test Connection
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showGuideDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("github_guide_button"),
                    shape = RadiusMedium
                ) {
                    Icon(Icons.Default.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Panduan Setup", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            isTestingConnection = true
                            testResultMsg = "Memeriksa akses repository GitHub..."
                            val res = viewModel.testGitHubBackupConnection()
                            isTestingConnection = false
                            if (res.isSuccess) {
                                val info = res.getOrNull()!!
                                isTestSuccess = true
                                val visibility = if (info.isPrivate) "Private" else "Public"
                                testResultMsg = "Terhubung ke ${info.fullName} ($visibility) • Default branch: ${info.defaultBranch} • Izin Tulis: OK"
                                Toast.makeText(context, "Koneksi GitHub Berhasil!", Toast.LENGTH_SHORT).show()
                            } else {
                                isTestSuccess = false
                                testResultMsg = res.exceptionOrNull()?.localizedMessage ?: "Gagal terhubung ke GitHub"
                                Toast.makeText(context, "Koneksi GitHub Gagal", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("github_test_button"),
                    shape = RadiusMedium,
                    enabled = !isTestingConnection && uiState.phase != AutoBackupPhase.BACKING_UP
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Uji Koneksi", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Action Buttons Row 2: Backup Now & Restore from GitHub
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.triggerGitHubBackupNow("Backup Manual") { res ->
                            if (res.isSuccess) {
                                val info = res.getOrNull()!!
                                Toast.makeText(
                                    context,
                                    "Backup ke GitHub sukses! (Commit ${info.commitSha})",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    res.exceptionOrNull()?.localizedMessage ?: "Backup gagal",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("github_backup_now_button"),
                    shape = RadiusMedium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = cs.onPrimary
                    ),
                    enabled = uiState.phase != AutoBackupPhase.BACKING_UP && !isRestoring
                ) {
                    if (uiState.phase == AutoBackupPhase.BACKING_UP) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = cs.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup Sekarang", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = { showRestoreConfirm = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("github_restore_button"),
                    shape = RadiusMedium,
                    enabled = uiState.phase != AutoBackupPhase.BACKING_UP && !isRestoring
                ) {
                    if (isRestoring) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pulihkan DB", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showGuideDialog) {
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = {
                Text("Panduan Auto Backup GitHub", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Cara kerja Auto Backup: Setiap kali ada data berubah (servis, kasir, pelanggan, stok, dll), sistem menunggu 2 menit (jika ada perubahan beruntun, timer direset ke 2 menit) sebelum otomatis mengunggah file .db terbaru ke GitHub.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("1. Buat Repository Private", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = accentColor)
                    Text(
                        "Masuk ke github.com > New Repository > beri nama (misal: fixplus-backup) > pilih Private agar data toko Anda aman, lalu centang 'Add a README file'.",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text("2. Buat Personal Access Token (PAT)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = accentColor)
                    Text(
                        "Buka GitHub Settings > Developer settings > Personal access tokens > Fine-grained tokens > Generate new token:\n• Repository access: Only select repositories (pilih repo backup Anda)\n• Repository permissions > Contents: Read and write",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text("3. Hubungkan di Aplikasi", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = accentColor)
                    Text(
                        "Isi kolom Repository dengan format username/nama-repo, tempel Token, klik 'Uji Koneksi', lalu aktifkan sakelar Auto Backup.",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RadiusSmall
                    ) {
                        Text(
                            text = "File disimpan di: ${config.normalizedFilePath()} (branch ${config.normalizedBranch()})",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showGuideDialog = false }) {
                    Text("Mengerti")
                }
            }
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = {
                Text("Pulihkan DB dari GitHub?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Database lokal saat ini akan ditimpa dengan file backup dari repository GitHub (${config.repository}) dan aplikasi akan dimulai ulang secara otomatis. Lanjutkan?"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirm = false
                        scope.launch {
                            isRestoring = true
                            val res = viewModel.restoreDatabaseFromGitHub()
                            isRestoring = false
                            if (res.isSuccess) {
                                Toast.makeText(
                                    context,
                                    "Restore dari GitHub berhasil! Memulai ulang aplikasi...",
                                    Toast.LENGTH_LONG
                                ).show()
                                delay(1800)
                                val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                                intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                context.startActivity(intent)
                                Runtime.getRuntime().exit(0)
                            } else {
                                Toast.makeText(
                                    context,
                                    "Gagal memulihkan: ${res.exceptionOrNull()?.localizedMessage}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError
                    )
                ) {
                    Text("Ya, Pulihkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

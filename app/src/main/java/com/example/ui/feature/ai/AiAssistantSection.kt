package com.example.ui.feature.ai

import com.example.ui.theme.*

import com.example.ui.theme.extendedColors

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantSection(
    customViewModel: AiAssistantViewModel? = null,
    isTablet: Boolean = false,
    pendingInitialPrompt: String? = null,
    onConsumeInitialPrompt: () -> Unit = {},
    onOpenNotesTab: () -> Unit = {},
    onBackToHome: () -> Unit
) {
    val context = LocalContext.current
    val aiViewModel: AiAssistantViewModel = customViewModel ?: viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                val app = context.applicationContext as android.app.Application
                @Suppress("UNCHECKED_CAST")
                return AiAssistantViewModel(app) as T
            }
        }
    )
    val messages by aiViewModel.messages.collectAsState()
    val aiState by aiViewModel.aiState.collectAsState()
    val selectedModel by aiViewModel.selectedModel.collectAsState()
    val availableModels by aiViewModel.availableModels.collectAsState()
    val providerConfigs by aiViewModel.providerConfigs.collectAsState()
    val isDetectingModels by aiViewModel.isDetectingModels.collectAsState()
    val detectionFeedback by aiViewModel.detectionFeedback.collectAsState()
    val dbSummary by aiViewModel.dbSummary.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var showDiagnoseDialog by remember { mutableStateOf(false) }
    var showWaDialog by remember { mutableStateOf(false) }
    var showConfigDialog by remember { mutableStateOf(false) }

    BackHandler {
        onBackToHome()
    }

    LaunchedEffect(Unit) {
        aiViewModel.refreshDatabaseSummary()
    }

    LaunchedEffect(pendingInitialPrompt) {
        val prompt = pendingInitialPrompt?.trim()
        if (!prompt.isNullOrEmpty()) {
            aiViewModel.sendMessage(prompt)
            onConsumeInitialPrompt()
        }
    }

    // Auto-scroll to bottom when messages change or streaming
    LaunchedEffect(messages.size, (aiState as? AiState.Streaming)?.currentText?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "AI Assistant",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Asisten AI FixPlus",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val isFirebaseDefault = selectedModel.vendor == com.example.data.ai.AiVendor.FIREBASE_GEMINI
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isFirebaseDefault) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.extendedColors.warningContainer,
                            modifier = Modifier.clickable { showConfigDialog = true }
                        ) {
                            Text(
                                text = "${selectedModel.vendor.shortLabel} • ${selectedModel.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isFirebaseDefault) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.extendedColors.onWarningContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("ai_active_model_badge")
                            )
                        }
                    }
                    Text(
                        text = "Terhubung ke database toko, diagnosa HP & analisa",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        aiViewModel.clearDetectionFeedback()
                        showConfigDialog = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_settings_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = "Pengaturan API Key & Model AI",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = { aiViewModel.clearMessages() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_clear_history_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Bersihkan Percakapan",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Live Database Connectivity Strip
        Surface(
            shape = RadiusMedium,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RadiusMedium)
                .clickable { aiViewModel.refreshDatabaseSummary() }
                .testTag("ai_db_status_bar")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Storage,
                    contentDescription = "Status Database Terhubung",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = dbSummary?.let { s ->
                        val dueTxt = if (s.dueRemindersCount > 0) " (${s.dueRemindersCount} jatuh tempo)" else ""
                        "DB Live • ${s.activeRepairsCount} Servis • ${s.sparePartsCount} Part • ${s.notesCount} Catatan$dueTxt"
                    } ?: "Menghubungkan ke database lokal toko...",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Muat Ulang Ringkasan Database",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Dynamic Multi-Provider / Detected Model Switcher
        val quickModels = remember(availableModels, selectedModel) {
            val base = availableModels.take(12)
            if (base.any { it.selectionKey == selectedModel.selectionKey }) base
            else listOf(selectedModel) + base
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                AssistChip(
                    onClick = {
                        aiViewModel.clearDetectionFeedback()
                        showConfigDialog = true
                    },
                    label = {
                        Text(
                            text = if (availableModels.size > 12) "Semua (${availableModels.size}) / API Key" else "API Key & Deteksi",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("ai_add_key_chip")
                )
            }
            items(quickModels, key = { it.selectionKey }) { model ->
                val isSelected = selectedModel.selectionKey == model.selectionKey
                val isFirebase = model.vendor == com.example.data.ai.AiVendor.FIREBASE_GEMINI
                FilterChip(
                    selected = isSelected,
                    onClick = { aiViewModel.selectModel(model) },
                    label = {
                        Text(
                            text = "${model.vendor.shortLabel} • ${model.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isFirebase) Icons.Default.AutoAwesome else Icons.Default.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("ai_model_${model.vendor.name.lowercase()}_${model.modelId}")
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Quick Suggestion Chips (Database queries + technical prompts)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                SuggestionChip(
                    onClick = {
                        aiViewModel.sendMessage("Tampilkan semua catatan dan pengingat aktif di database, sorot mana yang sudah jatuh tempo atau prioritas mendesak/tinggi.")
                    },
                    label = { Text("📝 Cek Catatan & Pengingat", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.testTag("ai_chip_notes_reminders")
                )
            }
            item {
                SuggestionChip(
                    onClick = {
                        aiViewModel.sendMessage("Daftar sparepart apa saja yang stoknya kritis atau habis di database beserta saran belanja dan estimasi modalnya?")
                    },
                    label = { Text("📦 Cek Stok Menipis", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.testTag("ai_chip_low_stock")
                )
            }
            item {
                SuggestionChip(
                    onClick = {
                        aiViewModel.sendMessage("Tampilkan daftar semua tiket servis yang masih aktif di database beserta nama pelanggan, unit, status, teknisi, dan sisa pembayarannya.")
                    },
                    label = { Text("🔧 Antrian Servis Aktif", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.testTag("ai_chip_active_repairs")
                )
            }
            item {
                SuggestionChip(
                    onClick = {
                        aiViewModel.sendMessage("Berapa omset kasir hari ini, 7 hari terakhir, dan bulan ini? Sebutkan juga jika ada transaksi atau servis yang masih DP/bon belum lunas di database.")
                    },
                    label = { Text("💰 Omset & Piutang", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.testTag("ai_chip_revenue_receivables")
                )
            }
            item {
                SuggestionChip(
                    onClick = { aiViewModel.analyzeStorePerformance() },
                    label = { Text("📊 Analisa Bisnis Toko", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
            item {
                SuggestionChip(
                    onClick = { showDiagnoseDialog = true },
                    label = { Text("🛠️ Diagnosa Kerusakan HP", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
            item {
                SuggestionChip(
                    onClick = { showWaDialog = true },
                    label = { Text("💬 Buat Chat WA Pelanggan", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
            item {
                SuggestionChip(
                    onClick = {
                        aiViewModel.sendMessage("Berapa suhu aman blower uap dan solder untuk angkat IC CPU/eMMC tanpa merusak jalur PCB?")
                    },
                    label = { Text("⚡ Panduan Suhu Blower & Solder", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        )

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                MessageBubble(
                    message = msg,
                    onOpenNotesTab = onOpenNotesTab
                )
            }

            // Real-time streaming bubble
            if (aiState is AiState.Streaming) {
                item {
                    val streamText = (aiState as AiState.Streaming).currentText
                    MessageBubble(
                        message = ChatMessage(text = streamText, isFromUser = false),
                        isStreaming = true,
                        onOpenNotesTab = onOpenNotesTab
                    )
                }
            }

            // Loading indicator
            if (aiState is AiState.Loading) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "${selectedModel.displayName} (${selectedModel.vendor.shortLabel}) sedang berpikir...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                        )
                    }
                }
            }

            // Error display card
            if (aiState is AiState.Error) {
                item {
                    val errState = aiState as AiState.Error
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RadiusMedium
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = errState.message,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                            ) {
                                if (errState.isMissingKeyError) {
                                    OutlinedButton(
                                        onClick = {
                                            aiViewModel.clearDetectionFeedback()
                                            showConfigDialog = true
                                        },
                                        shape = RadiusSmall,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("ai_open_settings_from_error_btn")
                                    ) {
                                        Text(
                                            text = "Isi API Key",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            aiViewModel.selectBuiltinGemini()
                                            aiViewModel.retryLastMessage()
                                        },
                                        shape = RadiusSmall,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("ai_switch_gemini_button")
                                    ) {
                                        Text(
                                            text = "Pakai Gemini 3.8",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Button(
                                    onClick = { aiViewModel.retryLastMessage() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    ),
                                    shape = RadiusSmall,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("ai_retry_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onError
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Coba Lagi",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onError,
                                        fontWeight = FontWeight.Bold,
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

        Spacer(modifier = Modifier.height(8.dp))

        // Input Field and Send Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_input_field"),
                placeholder = { Text("Tanya stok, status servis, omset, atau diagnosa HP...", style = MaterialTheme.typography.bodyMedium) },
                shape = RadiusLarge,
                maxLines = 4,
                enabled = aiState !is AiState.Loading && aiState !is AiState.Streaming
            )

            IconButton(
                onClick = {
                    val toSend = inputText.trim()
                    if (toSend.isNotEmpty()) {
                        inputText = ""
                        aiViewModel.sendMessage(toSend)
                    }
                },
                enabled = inputText.isNotBlank() && aiState !is AiState.Loading && aiState !is AiState.Streaming,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (inputText.isNotBlank() && aiState !is AiState.Loading && aiState !is AiState.Streaming)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    .testTag("ai_send_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Kirim",
                    tint = if (inputText.isNotBlank() && aiState !is AiState.Loading && aiState !is AiState.Streaming)
                        MaterialTheme.colorScheme.onPrimary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Quick Dialog: Diagnosa Kerusakan HP
    if (showDiagnoseDialog) {
        var devModel by remember { mutableStateOf("") }
        var damageDesc by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showDiagnoseDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Diagnosa Kerusakan HP", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Masukkan tipe HP dan keluhan pelanggan untuk dianalisa komponen dan langkah pengecekannya oleh AI.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = devModel,
                        onValueChange = { devModel = it },
                        label = { Text("Tipe / Model HP") },
                        placeholder = { Text("Contoh: Samsung A51 / iPhone 11") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = damageDesc,
                        onValueChange = { damageDesc = it },
                        label = { Text("Gejala / Kerusakan") },
                        placeholder = { Text("Contoh: Matot, arus gantung di 0.08A saat ditekan power") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (devModel.isNotBlank() && damageDesc.isNotBlank()) {
                            showDiagnoseDialog = false
                            aiViewModel.diagnoseRepair(devModel, damageDesc)
                        } else {
                            Toast.makeText(context, "Lengkapi tipe dan gejala kerusakan!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Mulai Diagnosa")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiagnoseDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    // Quick Dialog: Buat Chat WhatsApp
    if (showWaDialog) {
        var custName by remember { mutableStateOf("") }
        var unitModel by remember { mutableStateOf("") }
        var statusStr by remember { mutableStateOf("Selesai (Siap Diambil)") }
        var feeStr by remember { mutableStateOf("") }
        var notesStr by remember { mutableStateOf("Garansi toko 7 hari") }

        AlertDialog(
            onDismissRequest = { showWaDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Chat, contentDescription = null, tint = MaterialTheme.extendedColors.success)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Buat Pesan WhatsApp Pelanggan", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = custName,
                        onValueChange = { custName = it },
                        label = { Text("Nama Pelanggan") },
                        placeholder = { Text("Bpk. Budi") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = unitModel,
                        onValueChange = { unitModel = it },
                        label = { Text("Tipe Unit HP") },
                        placeholder = { Text("Redmi Note 10") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = feeStr,
                        onValueChange = { feeStr = it },
                        label = { Text("Total Biaya (Rp)") },
                        placeholder = { Text("150000") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = notesStr,
                        onValueChange = { notesStr = it },
                        label = { Text("Keterangan Tambahan") },
                        placeholder = { Text("Garansi 7 hari, bawa nota saat ambil") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (custName.isNotBlank() && unitModel.isNotBlank()) {
                            showWaDialog = false
                            val fee = feeStr.toDoubleOrNull() ?: 0.0
                            aiViewModel.generateWhatsAppNotice(custName, unitModel, statusStr, fee, notesStr)
                        } else {
                            Toast.makeText(context, "Lengkapi nama pelanggan dan tipe unit!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Buat Teks")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWaDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showConfigDialog) {
        AiProviderConfigDialog(
            providerConfigs = providerConfigs,
            availableModels = availableModels,
            selectedModel = selectedModel,
            isDetecting = isDetectingModels,
            detectionFeedback = detectionFeedback,
            onSaveAndDetect = { vendor, key, baseUrl, manualModelId ->
                aiViewModel.saveProviderAndDetectModels(vendor, key, baseUrl, manualModelId)
            },
            onDetectAll = {
                aiViewModel.detectModelsForAllConfiguredProviders()
            },
            onClearVendor = { vendor ->
                aiViewModel.clearProviderConfig(vendor)
            },
            onSelectModel = { model ->
                aiViewModel.selectModel(model)
            },
            onDismiss = { showConfigDialog = false }
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
    onOpenNotesTab: () -> Unit = {}
) {
    val context = LocalContext.current
    val isUser = message.isFromUser

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(0.92f),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            if (!isUser) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isUser)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.surfaceVariant
                ),
                shape = if (isUser)
                    RadiusLarge.copy(bottomEnd = androidx.compose.foundation.shape.CornerSize(4.dp))
                else
                    RadiusLarge.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(4.dp)),
                border = if (!isUser) BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant) else null
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (!isUser && !message.providerLabel.isNullOrBlank()) {
                        Text(
                            text = message.providerLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        lineHeight = 20.sp
                    )

                    if (!isUser && message.appliedActions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RadiusMedium,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.EventAvailable,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Tersinkron ke Catatan & Pengingat",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                message.appliedActions.forEach { summary ->
                                    Text(
                                        text = "• $summary",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(
                                    onClick = onOpenNotesTab,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text(
                                        text = "Buka Catatan & Pengingat →",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (!isUser && !isStreaming) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "Salin",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clip = ClipData.newPlainText("AI Answer", message.text)
                                        clipboard.setPrimaryClip(clip)
                                        Toast.makeText(context, "Teks jawaban disalin!", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

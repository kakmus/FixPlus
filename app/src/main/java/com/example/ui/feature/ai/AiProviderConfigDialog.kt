package com.example.ui.feature.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiVendor
import com.example.data.ai.DetectedAiModel
import com.example.data.ai.ProviderConfig
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors

@Composable
fun AiProviderConfigDialog(
    providerConfigs: Map<AiVendor, ProviderConfig>,
    availableModels: List<DetectedAiModel>,
    selectedModel: DetectedAiModel,
    isDetecting: Boolean,
    detectionFeedback: String?,
    onSaveAndDetect: (preferredVendor: AiVendor?, apiKey: String, baseUrl: String, manualModelId: String) -> Unit,
    onDetectAll: () -> Unit,
    onClearVendor: (AiVendor) -> Unit,
    onSelectModel: (DetectedAiModel) -> Unit,
    onDismiss: () -> Unit
) {
    // null = Smart Auto-Detect provider from API Key prefix
    var editingVendor by remember { mutableStateOf<AiVendor?>(null) }
    var apiKeyInput by remember { mutableStateOf("") }
    var baseUrlInput by remember { mutableStateOf("") }
    var manualModelInput by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var modelSearchQuery by remember { mutableStateOf("") }

    fun loadVendorFields(vendor: AiVendor?) {
        editingVendor = vendor
        if (vendor == null) {
            apiKeyInput = ""
            baseUrlInput = ""
            manualModelInput = ""
        } else {
            val cfg = providerConfigs[vendor] ?: ProviderConfig(vendor)
            apiKeyInput = cfg.customApiKey
            baseUrlInput = cfg.baseUrl.ifBlank { vendor.defaultBaseUrl }
            manualModelInput = ""
        }
    }

    val inferredVendor = remember(apiKeyInput, editingVendor) {
        if (editingVendor == null) AiVendor.inferFromApiKey(apiKeyInput) else editingVendor
    }

    val filteredModels = remember(availableModels, modelSearchQuery) {
        val q = modelSearchQuery.trim().lowercase()
        if (q.isEmpty()) availableModels
        else availableModels.filter {
            it.displayName.lowercase().contains(q) ||
                it.modelId.lowercase().contains(q) ||
                it.vendor.displayName.lowercase().contains(q) ||
                it.vendor.shortLabel.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RadiusLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 600.dp)
                .fillMaxHeight(0.90f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Dialog Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = "Pengaturan API Key AI",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "API Key & Deteksi Model AI",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${availableModels.size} model tersedia dari multi-provider",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(
                            onClick = onDetectAll,
                            enabled = !isDetecting,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ai_detect_all_models_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = "Deteksi Semua Model",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Detek Semua",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ai_config_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Tutup"
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Status / Detection Feedback
                    if (isDetecting || !detectionFeedback.isNullOrBlank()) {
                        item {
                            Surface(
                                shape = RadiusMedium,
                                color = if (isDetecting) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isDetecting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (isDetecting) {
                                            "Menghubungi endpoint provider & mendeteksi model yang tersedia..."
                                        } else {
                                            detectionFeedback.orEmpty()
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Provider Selection Chips
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Pilih Provider atau Deteksi Otomatis",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item {
                                    FilterChip(
                                        selected = editingVendor == null,
                                        onClick = { loadVendorFields(null) },
                                        label = {
                                            Text(
                                                text = "Auto-Detect Key",
                                                maxLines = 1
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.AutoFixHigh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_vendor_chip_auto")
                                    )
                                }
                                items(AiVendor.configurableVendors) { vendor ->
                                    val cfg = providerConfigs[vendor] ?: ProviderConfig(vendor)
                                    val isReady = AiProviderConfigStore.isVendorReady(cfg)
                                    val modelCount = cfg.detectedModels.size
                                    val labelText = if (modelCount > 0) {
                                        "${vendor.shortLabel} ($modelCount)"
                                    } else {
                                        vendor.shortLabel
                                    }
                                    FilterChip(
                                        selected = editingVendor == vendor,
                                        onClick = { loadVendorFields(vendor) },
                                        label = {
                                            Text(
                                                text = labelText,
                                                maxLines = 1
                                            )
                                        },
                                        leadingIcon = if (isReady) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = "Aktif",
                                                    tint = MaterialTheme.extendedColors.success,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_vendor_chip_${vendor.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Key & Endpoint Configuration Card
                    item {
                        val activeVendorForCard = editingVendor
                        val currentVendorCfg = activeVendorForCard?.let { providerConfigs[it] }
                        val hasCustomSaved = currentVendorCfg?.customApiKey?.isNotBlank() == true ||
                            (activeVendorForCard == AiVendor.CUSTOM_OPENAI && currentVendorCfg?.baseUrl?.isNotBlank() == true)

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ),
                            shape = RadiusMedium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = activeVendorForCard?.displayName ?: "Deteksi Otomatis dari API Key",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    text = when {
                                        activeVendorForCard == null -> {
                                            val inferredNote = inferredVendor?.let {
                                                " Format key terdeteksi: ${it.displayName}."
                                            } ?: ""
                                            "Tempel API Key (gsk_..., AIza..., sk-ant-..., sk-or-..., sk-...) lalu ketuk Simpan & Detek Model.$inferredNote"
                                        }
                                        activeVendorForCard == AiVendor.GROQ &&
                                            AiProviderConfigStore.hasBuiltInGroqKey() &&
                                            currentVendorCfg?.customApiKey.isNullOrBlank() -> {
                                            "API Key bawaan Groq aktif. Anda bisa langsung deteksi model atau masukkan API Key Groq custom Anda di bawah."
                                        }
                                        activeVendorForCard == AiVendor.CUSTOM_OPENAI -> {
                                            "Hubungkan ke endpoint OpenAI-compatible (Ollama, LM Studio, Together, vLLM, atau proxy custom)."
                                        }
                                        else -> {
                                            "Masukkan API Key ${activeVendorForCard.displayName}. Model yang tersedia akan dideteksi otomatis."
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (activeVendorForCard == AiVendor.CUSTOM_OPENAI || activeVendorForCard != null) {
                                    if (activeVendorForCard == AiVendor.CUSTOM_OPENAI) {
                                        OutlinedTextField(
                                            value = baseUrlInput,
                                            onValueChange = { baseUrlInput = it },
                                            label = { Text("Base URL Endpoint") },
                                            placeholder = { Text("https://api.together.xyz/v1") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("ai_custom_base_url_input")
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = apiKeyInput,
                                    onValueChange = { apiKeyInput = it },
                                    label = {
                                        Text(
                                            if (activeVendorForCard == AiVendor.CUSTOM_OPENAI) {
                                                "API Key (Opsional)"
                                            } else {
                                                "API Key Custom"
                                            }
                                        )
                                    },
                                    placeholder = {
                                        Text(activeVendorForCard?.apiKeyHint ?: "Tempel API Key dari provider mana saja...")
                                    },
                                    singleLine = true,
                                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { showApiKey = !showApiKey },
                                            modifier = Modifier.testTag("ai_toggle_key_visibility_btn")
                                        ) {
                                            Icon(
                                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (showApiKey) "Sembunyikan API Key" else "Tampilkan API Key"
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_custom_api_key_input")
                                )

                                if (activeVendorForCard != null) {
                                    OutlinedTextField(
                                        value = manualModelInput,
                                        onValueChange = { manualModelInput = it },
                                        label = { Text("Model ID Manual (Opsional)") },
                                        placeholder = { Text("Isi jika ingin menambah model spesifik") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_manual_model_input")
                                    )
                                }

                                if (!currentVendorCfg?.lastError.isNullOrBlank()) {
                                    Text(
                                        text = "Catatan terakhir: ${currentVendorCfg?.lastError}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (activeVendorForCard != null && hasCustomSaved) {
                                        OutlinedButton(
                                            onClick = {
                                                onClearVendor(activeVendorForCard)
                                                apiKeyInput = ""
                                                baseUrlInput = activeVendorForCard.defaultBaseUrl
                                                manualModelInput = ""
                                            },
                                            enabled = !isDetecting,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("ai_clear_vendor_btn")
                                        ) {
                                            Text("Hapus")
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            onSaveAndDetect(
                                                activeVendorForCard,
                                                apiKeyInput,
                                                baseUrlInput,
                                                manualModelInput
                                            )
                                        },
                                        enabled = !isDetecting,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_save_detect_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Radar,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Simpan & Deteksi Model",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Model Search + Available Models List
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Daftar Model Tersedia (${filteredModels.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (availableModels.size > 5) {
                                OutlinedTextField(
                                    value = modelSearchQuery,
                                    onValueChange = { modelSearchQuery = it },
                                    placeholder = { Text("Cari nama model atau provider...") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Search, contentDescription = null)
                                    },
                                    trailingIcon = if (modelSearchQuery.isNotEmpty()) {
                                        {
                                            IconButton(onClick = { modelSearchQuery = "" }) {
                                                Icon(Icons.Default.Clear, contentDescription = "Bersihkan pencarian")
                                            }
                                        }
                                    } else null,
                                    singleLine = true,
                                    shape = RadiusMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_model_search_input")
                                )
                            }
                        }
                    }

                    items(filteredModels, key = { it.selectionKey }) { model ->
                        val isSelected = model.selectionKey == selectedModel.selectionKey
                        Surface(
                            shape = RadiusMedium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectModel(model) }
                                .testTag("ai_detected_model_${model.vendor.name.lowercase()}_${model.modelId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelectModel(model) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = model.vendor.shortLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (model.contextWindow != null && model.contextWindow >= 1000) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer
                                            ) {
                                                Text(
                                                    text = "${model.contextWindow / 1000}K ctx",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = model.modelId,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Model Aktif",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.example.ui.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.telegram.TelegramBotEngine
import com.example.data.telegram.TelegramBotPreferences
import com.example.data.telegram.TelegramBotSettingsState
import com.example.data.telegram.TelegramBotStatus
import com.example.service.FixPlusBackgroundService
import com.example.ui.AppViewModel
import com.example.ui.theme.*
import com.example.util.BackgroundServicePreferences
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelegramBotSettings(viewModel: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val botStatus by TelegramBotEngine.status.collectAsState()
    val botUsername by TelegramBotEngine.botUsername.collectAsState()
    val botDisplayName by TelegramBotEngine.botDisplayName.collectAsState()
    val lastError by TelegramBotEngine.lastError.collectAsState()
    val logs by TelegramBotEngine.logs.collectAsState()

    val isTokenConfigured = remember { TelegramBotEngine.isTokenConfigured() }
    var prefsState by remember { mutableStateOf(TelegramBotPreferences.load(context)) }

    var welcomeInput by remember { mutableStateOf(prefsState.welcomeMessage) }
    var hoursInput by remember { mutableStateOf(prefsState.operatingHours) }
    var turnaroundInput by remember { mutableStateOf(prefsState.estimatedTurnaroundInfo) }
    var warrantyInput by remember { mutableStateOf(prefsState.warrantyPolicy) }
    var mapsInput by remember { mutableStateOf(prefsState.mapsLink) }

    var isTestingConnection by remember { mutableStateOf(false) }
    var simQueryInput by remember { mutableStateOf("/estimasi LCD") }
    var simReplyPreview by remember { mutableStateOf<String?>(null) }
    var isSimulating by remember { mutableStateOf(false) }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale("id", "ID")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                text = "Bot Telegram Layanan Pelanggan",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Card 1: Status Bot, Kontrol & Sinkronisasi Menu
        item {
            val ext = MaterialTheme.extendedColors
            val statusColor = when (botStatus) {
                TelegramBotStatus.POLLING -> ext.success
                TelegramBotStatus.CONNECTING -> ext.warning
                TelegramBotStatus.TOKEN_MISSING -> ext.error
                TelegramBotStatus.ERROR -> ext.error
                TelegramBotStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Status Bot: ${botStatus.label}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = when {
                                    !botUsername.isNullOrBlank() -> "Terhubung ke @${botUsername} (${botDisplayName ?: "Bot"})"
                                    !isTokenConfigured -> "Token Bot Telegram belum diatur di panel Secrets AI Studio"
                                    else -> "Siap menerima chat pelanggan (/cek, /estimasi, /jambuka, /lokasi, /garansi)"
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Switch(
                            checked = prefsState.botEnabled,
                            onCheckedChange = { enabled ->
                                TelegramBotPreferences.setBotEnabled(context, enabled)
                                prefsState = prefsState.copy(botEnabled = enabled)
                                if (enabled) {
                                    TelegramBotEngine.startPollingIfReady(context)
                                    if (BackgroundServicePreferences.isBackgroundEnabled(context)) {
                                        FixPlusBackgroundService.start(context)
                                    }
                                    Toast.makeText(context, "Bot Telegram diaktifkan.", Toast.LENGTH_SHORT).show()
                                } else {
                                    TelegramBotEngine.stopPolling()
                                    Toast.makeText(context, "Bot Telegram dinonaktifkan.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("switch_telegram_bot_enabled")
                        )
                    }

                    // Status Token Secret (Read-only, via Secrets AI Studio)
                    Surface(
                        color = if (isTokenConfigured)
                            ext.successContainer
                        else
                            ext.errorContainer,
                        shape = RadiusMedium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isTokenConfigured) Icons.Default.VerifiedUser else Icons.Default.Key,
                                contentDescription = null,
                                tint = if (isTokenConfigured) ext.onSuccessContainer else ext.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isTokenConfigured) {
                                    "TELEGRAM_BOT_TOKEN terpasang aman melalui Secrets AI Studio."
                                } else {
                                    "Tambahkan secret TELEGRAM_BOT_TOKEN (dari @BotFather) pada panel Secrets di AI Studio agar bot bisa online di Telegram."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isTokenConfigured) ext.onSuccessContainer else ext.onErrorContainer,
                                lineHeight = 15.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!lastError.isNullOrBlank()) {
                        Text(
                            text = "Info: $lastError",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Notifikasi Update Status Servis ke Telegram",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Kirim kabar otomatis ke pelanggan yang pernah mengecek tiketnya saat status servis berubah",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = prefsState.notifyOnStatusChange,
                            onCheckedChange = { enabled ->
                                TelegramBotPreferences.setNotifyOnStatusChange(context, enabled)
                                prefsState = prefsState.copy(notifyOnStatusChange = enabled)
                            },
                            modifier = Modifier.testTag("switch_telegram_notify_status")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Jawaban AI Cerdas untuk Pertanyaan Bebas",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Gunakan AI dengan katalog jasa & sparepart toko jika pertanyaan di luar perintah baku",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = prefsState.aiFallbackEnabled,
                            onCheckedChange = { enabled ->
                                TelegramBotPreferences.setAiFallbackEnabled(context, enabled)
                                prefsState = prefsState.copy(aiFallbackEnabled = enabled)
                            },
                            modifier = Modifier.testTag("switch_telegram_ai_fallback")
                        )
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                isTestingConnection = true
                                val res = TelegramBotEngine.testConnectionAndSyncCommands(context)
                                isTestingConnection = false
                                res.onSuccess { info ->
                                    Toast.makeText(
                                        context,
                                        "Terhubung ke @${info.username}! Menu perintah Telegram berhasil disinkronkan.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Gagal terhubung ke Telegram API.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        enabled = !isTestingConnection,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_test_telegram_bot")
                    ) {
                        if (isTestingConnection) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Menghubungkan...", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Uji Koneksi & Sinkronkan Menu Bot", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (!botUsername.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                val link = "https://t.me/$botUsername"
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Link Bot Telegram", link))
                                Toast.makeText(context, "Link $link disalin!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Salin Link Bot (t.me/$botUsername)", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Card 2: Konfigurasi Info Layanan Pelanggan (Jam Buka, Estimasi, Garansi, Maps)
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Informasi Layanan Pelanggan",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Nama toko, alamat, & WhatsApp diambil otomatis dari tab Profil Toko. Harga jasa, sparepart, dan status tiket diambil langsung dari Database.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    OutlinedTextField(
                        value = welcomeInput,
                        onValueChange = { welcomeInput = it },
                        label = { Text("Pesan Sambutan (/start)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = hoursInput,
                        onValueChange = { hoursInput = it },
                        label = { Text("Jam Operasional / Jam Buka (/jambuka)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = turnaroundInput,
                        onValueChange = { turnaroundInput = it },
                        label = { Text("Info Estimasi Waktu Pengerjaan (/estimasi)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 5,
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = warrantyInput,
                        onValueChange = { warrantyInput = it },
                        label = { Text("Ketentuan Garansi Servis (/garansi)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = mapsInput,
                        onValueChange = { mapsInput = it },
                        label = { Text("Link Google Maps Toko (Opsional)") },
                        placeholder = { Text("https://maps.google.com/...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                welcomeInput = TelegramBotSettingsState.DEFAULT_WELCOME_MESSAGE
                                hoursInput = TelegramBotSettingsState.DEFAULT_OPERATING_HOURS
                                turnaroundInput = TelegramBotSettingsState.DEFAULT_TURNAROUND_INFO
                                warrantyInput = TelegramBotSettingsState.DEFAULT_WARRANTY_POLICY
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset Default", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Button(
                            onClick = {
                                val updated = prefsState.copy(
                                    welcomeMessage = welcomeInput.ifBlank { TelegramBotSettingsState.DEFAULT_WELCOME_MESSAGE },
                                    operatingHours = hoursInput.ifBlank { TelegramBotSettingsState.DEFAULT_OPERATING_HOURS },
                                    estimatedTurnaroundInfo = turnaroundInput.ifBlank { TelegramBotSettingsState.DEFAULT_TURNAROUND_INFO },
                                    warrantyPolicy = warrantyInput.ifBlank { TelegramBotSettingsState.DEFAULT_WARRANTY_POLICY },
                                    mapsLink = mapsInput.trim()
                                )
                                TelegramBotPreferences.save(context, updated)
                                prefsState = updated
                                Toast.makeText(context, "Konfigurasi bot pelanggan disimpan!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("btn_save_telegram_config")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Simpan Pengaturan", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Card 3: Simulasi Uji Balasan Bot (Tanpa Perlu Keluar Aplikasi)
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Simulasi & Uji Balasan Bot",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Uji bagaimana bot menjawab pertanyaan pelanggan berdasarkan data servisan, harga sparepart, & jam buka saat ini.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    val quickQueries = listOf(
                        "/start",
                        "/cek #1",
                        "/estimasi LCD",
                        "/jambuka",
                        "/lokasi",
                        "/garansi"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickQueries.forEach { sample ->
                            SuggestionChip(
                                onClick = { simQueryInput = sample },
                                label = { Text(sample, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = simQueryInput,
                            onValueChange = { simQueryInput = it },
                            label = { Text("Ketik pesan uji pelanggan") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_telegram_sim_query"),
                            shape = RadiusMedium
                        )
                        Button(
                            onClick = {
                                if (simQueryInput.isBlank()) return@Button
                                scope.launch {
                                    isSimulating = true
                                    val reply = TelegramBotEngine.simulateCustomerQuery(context, simQueryInput)
                                    simReplyPreview = TelegramBotEngine.stripHtmlTags(reply.textHtml)
                                    isSimulating = false
                                }
                            },
                            enabled = !isSimulating,
                            modifier = Modifier.testTag("btn_simulate_telegram_reply")
                        ) {
                            Text(if (isSimulating) "..." else "Uji", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (!simReplyPreview.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RadiusMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("telegram_sim_reply_preview")
                        ) {
                            Text(
                                text = simReplyPreview.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Card 4: Log Aktivitas Bot Real-time
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Log Aktivitas Chat Bot (${logs.size})",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                val removed = TelegramBotEngine.pruneOldChatHistory(context)
                                val msg = if (removed > 0) {
                                    "$removed riwayat/langganan chat lama dibersihkan."
                                } else {
                                    "Tidak ada riwayat chat lama yang perlu dibersihkan."
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_prune_old_telegram_chats")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoDelete,
                            contentDescription = "Bersihkan riwayat chat lama",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Bersihkan Lama",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    if (logs.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                TelegramBotEngine.clearLogs()
                                Toast.makeText(context, "Log aktivitas chat dibersihkan.", Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_clear_telegram_logs")
                        ) {
                            Text(
                                text = "Hapus",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                Card(
                    shape = RadiusMedium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Belum ada pesan masuk dari Telegram maupun simulasi uji.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(logs, key = { it.id }) { entry ->
                Card(
                    shape = RadiusMedium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${entry.sender} • ${entry.intentLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                            )
                            Text(
                                text = timeFormat.format(Date(entry.timestamp)),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = "Pesan: ${entry.incomingText}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.replyPreview.take(220) + if (entry.replyPreview.length > 220) "..." else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

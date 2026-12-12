package com.example.ui.feature.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.service.FixPlusBackgroundService
import com.example.service.ReminderAlarmService
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.extendedColors
import com.example.util.AppNotificationHelper
import com.example.util.BackgroundServicePreferences

@Composable
fun BackgroundNotificationSettings() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val isServiceRunning by FixPlusBackgroundService.isRunning.collectAsState()
    var prefsState by remember { mutableStateOf(BackgroundServicePreferences.load(context)) }
    var hasNotifPerm by remember { mutableStateOf(AppNotificationHelper.hasNotificationPermission(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPerm = AppNotificationHelper.hasNotificationPermission(context)
                prefsState = BackgroundServicePreferences.load(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = AppNotificationHelper.hasNotificationPermission(context)
        if (granted) {
            Toast.makeText(context, "Izin notifikasi diaktifkan!", Toast.LENGTH_SHORT).show()
            if (prefsState.backgroundServiceEnabled) {
                FixPlusBackgroundService.start(context)
            }
        } else {
            Toast.makeText(
                context,
                "Izin notifikasi ditolak. Aktifkan melalui Pengaturan Sistem Android.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val requestOrOpenSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                text = "Notifikasi Sistem & Latar Belakang",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Card 1: Background Service Control
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (isServiceRunning) MaterialTheme.extendedColors.success.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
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
                                    .background(if (isServiceRunning) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Berjalan di Latar Belakang",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isServiceRunning)
                                        "Aktif • Memantau pengingat, stok kritis & status servis"
                                    else
                                        "Berhenti • Aktifkan agar pemantau tetap berjalan",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = prefsState.backgroundServiceEnabled,
                            onCheckedChange = { enabled ->
                                BackgroundServicePreferences.setBackgroundEnabled(context, enabled)
                                prefsState = prefsState.copy(backgroundServiceEnabled = enabled)
                                if (enabled) {
                                    if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    val started = FixPlusBackgroundService.start(context)
                                    if (started) {
                                        Toast.makeText(context, "Layanan latar belakang diaktifkan.", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    FixPlusBackgroundService.stop(context)
                                    Toast.makeText(context, "Layanan latar belakang dihentikan.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("switch_background_service")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Text(
                        text = "Dengan mode ini aktif, FixPlus tetap memantau jadwal pengingat catatan dan stok sparepart kritis di latar belakang menggunakan Foreground Service resmi Android.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        // Card 2: Android Notification Permission & Battery Optimization
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(
                    containerColor = if (hasNotifPerm)
                        MaterialTheme.colorScheme.surface
                    else
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (hasNotifPerm) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = if (hasNotifPerm) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasNotifPerm) "Izin Notifikasi Android: Diizinkan" else "Izin Notifikasi Android: Belum Aktif",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (hasNotifPerm)
                                    "Aplikasi siap mengirim notifikasi langsung ke bilah status Android."
                                else
                                    "Izinkan notifikasi agar pengingat dan peringatan stok muncul di layar.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (!hasNotifPerm) {
                            Button(
                                onClick = requestOrOpenSettings,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text("Izinkan Notifikasi", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Channel Notif", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Optimasi Baterai", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Button(
                        onClick = {
                            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val sent = AppNotificationHelper.showTestNotification(context)
                                Toast.makeText(
                                    context,
                                    if (sent) "Notifikasi tes terkirim ke sistem Android!" else "Izin notifikasi belum aktif.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_test_system_notification")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Kirim Tes Notifikasi Sekarang", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                ReminderAlarmService.triggerAlarm(
                                    context = context,
                                    noteId = 9999,
                                    title = "Tes Alarm Pengingat FixPlus",
                                    content = "Suara & getar menyala terus maks. 3 menit hingga Anda menekannya.",
                                    category = "Umum",
                                    priority = "Mendesak"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_test_continuous_alarm")
                    ) {
                        Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tes Alarm Pengingat (Suara & Getar)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Card 3: Granular Notification Categories
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Jenis Notifikasi Sistem",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )

                    NotificationCategorySwitch(
                        title = "Pengingat & Catatan Jatuh Tempo",
                        subtitle = "Bunyikan suara & getar terus-menerus maks. 3 menit hingga ditekan",
                        checked = prefsState.dueRemindersEnabled,
                        onCheckedChange = {
                            BackgroundServicePreferences.setDueRemindersEnabled(context, it)
                            prefsState = prefsState.copy(dueRemindersEnabled = it)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    NotificationCategorySwitch(
                        title = "Peringatan Stok Sparepart Kritis",
                        subtitle = "Beri tahu saat ada sparepart menipis / habis",
                        checked = prefsState.lowStockAlertsEnabled,
                        onCheckedChange = {
                            BackgroundServicePreferences.setLowStockAlertsEnabled(context, it)
                            prefsState = prefsState.copy(lowStockAlertsEnabled = it)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    NotificationCategorySwitch(
                        title = "Update Servis Selesai",
                        subtitle = "Notifikasi ketika tiket servis berubah status menjadi Selesai",
                        checked = prefsState.repairAlertsEnabled,
                        onCheckedChange = {
                            BackgroundServicePreferences.setRepairAlertsEnabled(context, it)
                            prefsState = prefsState.copy(repairAlertsEnabled = it)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    NotificationCategorySwitch(
                        title = "Status Auto-Backup GitHub DB",
                        subtitle = "Notifikasi saat backup otomatis database ke GitHub selesai/gagal",
                        checked = prefsState.backupAlertsEnabled,
                        onCheckedChange = {
                            BackgroundServicePreferences.setBackupAlertsEnabled(context, it)
                            prefsState = prefsState.copy(backupAlertsEnabled = it)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationCategorySwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

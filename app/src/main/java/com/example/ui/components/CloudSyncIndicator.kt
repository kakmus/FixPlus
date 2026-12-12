package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.sync.CloudSyncStatus
import com.example.data.sync.CloudSyncUiState
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CloudSyncVisual(
    val iconTint: Color,
    val badgeBg: Color,
    val badgeBorder: Color,
    val badgeText: Color,
    val shortLabel: String,
    val detailLabel: String
)

@Composable
fun cloudSyncVisualFor(status: CloudSyncStatus): CloudSyncVisual {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    return when (status) {
        CloudSyncStatus.RUNNING -> CloudSyncVisual(
            iconTint = ext.warning,
            badgeBg = ext.warningContainer,
            badgeBorder = ext.warning.copy(alpha = 0.45f),
            badgeText = ext.onWarningContainer,
            shortLabel = "Proses",
            detailLabel = "Sedang menyinkronkan..."
        )
        CloudSyncStatus.SUCCESS -> CloudSyncVisual(
            iconTint = ext.success,
            badgeBg = ext.successContainer,
            badgeBorder = ext.success.copy(alpha = 0.45f),
            badgeText = ext.onSuccessContainer,
            shortLabel = "Berhasil",
            detailLabel = "Aktif & tersinkron"
        )
        CloudSyncStatus.ERROR -> CloudSyncVisual(
            iconTint = ext.error,
            badgeBg = ext.errorContainer,
            badgeBorder = ext.error.copy(alpha = 0.45f),
            badgeText = ext.onErrorContainer,
            shortLabel = "Gagal",
            detailLabel = "Sinkronisasi gagal"
        )
        CloudSyncStatus.OFFLINE -> CloudSyncVisual(
            iconTint = cs.onSurface,
            badgeBg = cs.surfaceContainerHighest,
            badgeBorder = cs.outline,
            badgeText = cs.onSurface,
            shortLabel = "Offline",
            detailLabel = "Offline (tidak ada internet)"
        )
    }
}

/**
 * Menjaga warna kuning tetap terlihat singkat (~550ms) saat sinkronisasi berjalan sangat cepat
 * agar pengguna tetap mendapatkan umpan balik visual setiap kali data dikirim/ditarik.
 */
@Composable
fun rememberDisplayedSyncStatus(actualStatus: CloudSyncStatus): CloudSyncStatus {
    var displayed by remember { mutableStateOf(actualStatus) }
    LaunchedEffect(actualStatus) {
        if (actualStatus == CloudSyncStatus.RUNNING || actualStatus == CloudSyncStatus.OFFLINE) {
            displayed = actualStatus
        } else if (displayed == CloudSyncStatus.RUNNING) {
            delay(550L)
            displayed = actualStatus
        } else {
            displayed = actualStatus
        }
    }
    return displayed
}

/**
 * Satu simbol tunggal (ikon awan) dengan warna penanda status:
 * Kuning = berjalan, Hijau = berhasil, Merah = gagal, Hitam = offline.
 */
@Composable
fun CloudSyncSymbol(
    status: CloudSyncStatus,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val visual = cloudSyncVisualFor(status)
    val animatedTint by animateColorAsState(
        targetValue = visual.iconTint,
        animationSpec = spring(stiffness = 500f),
        label = "cloud_sync_tint"
    )
    val scale = if (status == CloudSyncStatus.RUNNING) {
        val pulse = rememberInfiniteTransition(label = "cloud_sync_pulse")
        pulse.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 550),
                repeatMode = RepeatMode.Reverse
            ),
            label = "cloud_sync_scale"
        ).value
    } else {
        1f
    }

    Icon(
        imageVector = Icons.Rounded.Cloud,
        contentDescription = "Status sinkronisasi cloud: ${visual.detailLabel}",
        tint = animatedTint,
        modifier = modifier
            .size(size)
            .scale(scale)
    )
}

@Composable
fun CloudSyncStatusBadge(
    state: CloudSyncUiState,
    modifier: Modifier = Modifier
) {
    val displayedStatus = rememberDisplayedSyncStatus(state.status)
    val visual = cloudSyncVisualFor(displayedStatus)
    Surface(
        shape = RadiusSmall,
        color = visual.badgeBg,
        border = BorderStroke(1.dp, visual.badgeBorder),
        modifier = modifier.testTag("badge_cloud_sync_status")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            CloudSyncSymbol(status = displayedStatus, size = 14.dp)
            Text(
                text = visual.detailLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = visual.badgeText
            )
        }
    }
}

@Composable
fun CloudSyncTopBarButton(
    state: CloudSyncUiState,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayedStatus = rememberDisplayedSyncStatus(state.status)
    val visual = cloudSyncVisualFor(displayedStatus)
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("btn_top_cloud_sync_status")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(visual.badgeBg)
            ) {
                CloudSyncSymbol(status = displayedStatus, size = 20.dp)
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth(0.9f)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(visual.badgeBg)
                    ) {
                        CloudSyncSymbol(status = displayedStatus, size = 18.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sinkronisasi Cloud",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = visual.detailLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                val lastSyncText = remember(state.lastSyncAt) {
                    if (state.lastSyncAt > 0L) {
                        SimpleDateFormat("dd MMM, HH:mm:ss", Locale("id", "ID"))
                            .format(Date(state.lastSyncAt))
                    } else {
                        "Belum pernah"
                    }
                }
                Text(
                    text = "Terakhir: $lastSyncText • ${state.connectedDevicesCount} perangkat",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val infoText = state.lastError ?: state.lastMessage
                if (!infoText.isNullOrBlank() && displayedStatus != CloudSyncStatus.OFFLINE) {
                    Text(
                        text = infoText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.lastError != null) MaterialTheme.extendedColors.onErrorContainer else MaterialTheme.extendedColors.onSuccessContainer
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf(
                        CloudSyncStatus.RUNNING,
                        CloudSyncStatus.SUCCESS,
                        CloudSyncStatus.ERROR,
                        CloudSyncStatus.OFFLINE
                    ).forEach { item ->
                        val v = cloudSyncVisualFor(item)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Cloud,
                                contentDescription = v.shortLabel,
                                tint = v.iconTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = v.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        expanded = false
                        onSyncNow()
                    },
                    enabled = displayedStatus != CloudSyncStatus.RUNNING && state.isOnline && state.isConnected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_popup_sync_now"),
                    shape = RadiusSmall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(
                        text = "Sinkronkan Sekarang",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

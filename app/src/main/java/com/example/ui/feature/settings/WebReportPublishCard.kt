package com.example.ui.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.tracking.ReportPublisher
import com.example.ui.AppViewModel
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebReportPublishCard(viewModel: AppViewModel) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val publishState by viewModel.reportPublishUiState.collectAsState()
    val trackingConfig by viewModel.onlineTrackingConfig.collectAsState()

    var passwordInput by remember { mutableStateOf(viewModel.loadSavedWebReportPassword()) }
    var showPassword by remember { mutableStateOf(false) }

    val reportUrl = remember(publishState.reportUrl, trackingConfig) {
        viewModel.getWebReportUrl()
    }
    val passwordLengthOk = passwordInput.length >= ReportPublisher.MIN_PASSWORD_LENGTH

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("web_report_card")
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
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(cs.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Laporan Web Terenkripsi",
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = "Laporan Web",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Publikasi manual terenkripsi (PBKDF2 + AES-GCM)",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RadiusSmall,
                    color = cs.primaryContainer
                ) {
                    Text(
                        text = "Admin",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "Repository GitHub bersifat publik, tetapi isi laporan dienkripsi dengan password sebelum diunggah. Password disimpan hanya di perangkat ini dan tidak disinkronkan.",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )

            val statusBg = when {
                publishState.isPublishing -> ext.infoContainer
                !publishState.lastError.isNullOrBlank() -> ext.errorContainer
                publishState.lastPublishedAt > 0L -> ext.successContainer
                else -> cs.surfaceContainer
            }
            val statusFg = when {
                publishState.isPublishing -> ext.onInfoContainer
                !publishState.lastError.isNullOrBlank() -> ext.onErrorContainer
                publishState.lastPublishedAt > 0L -> ext.onSuccessContainer
                else -> cs.onSurfaceVariant
            }

            Surface(
                shape = RadiusMedium,
                color = statusBg,
                border = BorderStroke(1.dp, statusFg.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("web_report_status_banner")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (publishState.isPublishing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = statusFg
                            )
                        } else {
                            Icon(
                                imageVector = when {
                                    !publishState.lastError.isNullOrBlank() -> Icons.Default.ErrorOutline
                                    publishState.lastPublishedAt > 0L -> Icons.Default.CheckCircle
                                    else -> Icons.Default.Info
                                },
                                contentDescription = null,
                                tint = statusFg,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        val statusMsg = when {
                            publishState.isPublishing -> "Mengenkripsi & mengunggah laporan ke GitHub..."
                            !publishState.lastError.isNullOrBlank() -> publishState.lastError ?: ""
                            publishState.lastPublishedAt > 0L -> {
                                val dt = SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale("id", "ID"))
                                    .format(Date(publishState.lastPublishedAt))
                                "${publishState.lastSummary ?: "Terbit"} • $dt"
                            }
                            else -> "Belum pernah diterbitkan. Atur password lalu tekan 'Terbitkan Laporan'."
                        }
                        Text(
                            text = statusMsg,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = statusFg,
                            maxLines = if (!publishState.lastError.isNullOrBlank()) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!reportUrl.isNullOrBlank()) {
                        Text(
                            text = "Link: $reportUrl",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = ext.info,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            OutlinedTextField(
                value = passwordInput,
                onValueChange = { next ->
                    passwordInput = next
                    viewModel.saveWebReportPassword(next)
                },
                label = { Text("Password Laporan Web (min. 10 karakter)") },
                placeholder = { Text("Masukkan minimal 10 karakter") },
                supportingText = {
                    val helper = when {
                        passwordInput.isEmpty() -> "Wajib diisi minimal 10 karakter untuk membuka laporan di web."
                        !passwordLengthOk -> "Kurang ${ReportPublisher.MIN_PASSWORD_LENGTH - passwordInput.length} karakter lagi (minimal 10 karakter)."
                        else -> "Password siap (${passwordInput.length} karakter) • Tersimpan lokal di perangkat."
                    }
                    Text(
                        text = helper,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (passwordInput.isNotEmpty() && !passwordLengthOk) cs.error else cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                isError = passwordInput.isNotEmpty() && !passwordLengthOk,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                leadingIcon = {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = cs.primary)
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showPassword = !showPassword },
                        modifier = Modifier.testTag("web_report_toggle_password_btn")
                    ) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Sembunyikan Password" else "Tampilkan Password"
                        )
                    }
                },
                shape = RadiusMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("web_report_password_input")
            )

            Button(
                onClick = {
                    when {
                        passwordInput.isBlank() -> {
                            Toast.makeText(context, "Password laporan web tidak boleh kosong.", Toast.LENGTH_SHORT).show()
                        }
                        !passwordLengthOk -> {
                            Toast.makeText(
                                context,
                                "Password minimal ${ReportPublisher.MIN_PASSWORD_LENGTH} karakter.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        else -> {
                            viewModel.publishWebReport(passwordInput) { res ->
                                val msg = if (res.isSuccess) {
                                    res.getOrNull() ?: "Laporan Web terenkripsi berhasil diterbitkan!"
                                } else {
                                    res.exceptionOrNull()?.localizedMessage ?: "Gagal menerbitkan Laporan Web."
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                },
                enabled = !publishState.isPublishing,
                shape = RadiusMedium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("web_report_publish_btn")
            ) {
                if (publishState.isPublishing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = cs.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (publishState.isPublishing) "Menerbitkan Laporan..." else "Terbitkan Laporan",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = {
                    val url = reportUrl?.takeIf { it.isNotBlank() }
                    if (url == null) {
                        Toast.makeText(
                            context,
                            "Atur Repository GitHub terlebih dahulu untuk mendapatkan link laporan.html.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Link Laporan Web", url))
                        Toast.makeText(context, "Link laporan.html disalin!", Toast.LENGTH_SHORT).show()
                    }
                },
                enabled = !publishState.isPublishing,
                shape = RadiusMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("web_report_copy_link_btn")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Salin Link laporan.html",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

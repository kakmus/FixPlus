package com.example.ui.feature.notes

import com.example.ui.theme.*

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.NoteReminder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val NOTE_CATEGORIES = listOf("Umum", "Servis", "Belanja/Stok", "Keuangan", "Pelanggan")
val NOTE_PRIORITIES = listOf("Rendah", "Normal", "Tinggi", "Mendesak")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteReminderEditorDialog(
    initialNote: NoteReminder?,
    onDismiss: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSave: (
        id: Int,
        title: String,
        content: String,
        category: String,
        priority: String,
        isPinned: Boolean,
        isReminder: Boolean,
        reminderAt: Long?,
        linkedEntityRef: String
    ) -> Unit
) {
    val context = LocalContext.current
    val idLocale = remember { Locale("id", "ID") }
    val dateTimeFmt = remember { SimpleDateFormat("EEE, dd MMM yyyy • HH:mm", idLocale) }

    var title by remember { mutableStateOf(initialNote?.title ?: "") }
    var content by remember { mutableStateOf(initialNote?.content ?: "") }
    var category by remember { mutableStateOf(initialNote?.category ?: "Umum") }
    var priority by remember { mutableStateOf(initialNote?.priority ?: "Normal") }
    var isPinned by remember { mutableStateOf(initialNote?.isPinned ?: false) }
    var isReminder by remember { mutableStateOf(initialNote?.isReminder ?: false) }
    var reminderAt by remember {
        mutableStateOf(
            initialNote?.reminderAt ?: (System.currentTimeMillis() + 60 * 60 * 1000L)
        )
    }
    var linkedRef by remember { mutableStateOf(initialNote?.linkedEntityRef ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isReminder) Icons.Default.Alarm else Icons.Default.EditNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (initialNote == null) "Buat Catatan / Pengingat" else "Edit Catatan / Pengingat",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Judul Catatan / Pengingat *") },
                    placeholder = { Text("Contoh: Hubungi Pak Budi / Order LCD A51") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_dialog_title_input")
                )

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Isi Detail / Keterangan") },
                    placeholder = { Text("Catatan tambahan atau instruksi teknisi...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_dialog_content_input")
                )

                Text(
                    text = "Kategori",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NOTE_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text(
                    text = "Prioritas",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NOTE_PRIORITIES.forEach { prio ->
                        FilterChip(
                            selected = priority == prio,
                            onClick = { priority = prio },
                            label = { Text(prio, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = linkedRef,
                    onValueChange = { linkedRef = it },
                    label = { Text("Referensi Terkait (Opsional)") },
                    placeholder = { Text("No. Servis, Nama Pelanggan, atau SKU Part") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sematkan di Atas", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(
                        checked = isPinned,
                        onCheckedChange = { isPinned = it }
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Aktifkan Pengingat Notifikasi",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Notifikasi akan muncul pada jadwal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isReminder,
                        onCheckedChange = { enabled ->
                            isReminder = enabled
                            if (enabled) {
                                onRequestNotificationPermission()
                            }
                        },
                        modifier = Modifier.testTag("note_dialog_reminder_switch")
                    )
                }

                if (isReminder) {
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Jadwal: ${dateTimeFmt.format(Date(reminderAt))}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AssistChip(
                                    onClick = {
                                        reminderAt = System.currentTimeMillis() + 60 * 60 * 1000L
                                    },
                                    label = { Text("+1 Jam", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = {
                                        val cal = Calendar.getInstance().apply {
                                            set(Calendar.HOUR_OF_DAY, 16)
                                            set(Calendar.MINUTE, 0)
                                            set(Calendar.SECOND, 0)
                                            if (timeInMillis <= System.currentTimeMillis()) {
                                                add(Calendar.DAY_OF_YEAR, 1)
                                            }
                                        }
                                        reminderAt = cal.timeInMillis
                                    },
                                    label = { Text("16:00", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = {
                                        val cal = Calendar.getInstance().apply {
                                            add(Calendar.DAY_OF_YEAR, 1)
                                            set(Calendar.HOUR_OF_DAY, 9)
                                            set(Calendar.MINUTE, 0)
                                            set(Calendar.SECOND, 0)
                                        }
                                        reminderAt = cal.timeInMillis
                                    },
                                    label = { Text("Besok 09:00", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = {
                                        val cal = Calendar.getInstance().apply {
                                            add(Calendar.DAY_OF_YEAR, 3)
                                            set(Calendar.HOUR_OF_DAY, 9)
                                            set(Calendar.MINUTE, 0)
                                            set(Calendar.SECOND, 0)
                                        }
                                        reminderAt = cal.timeInMillis
                                    },
                                    label = { Text("+3 Hari", style = MaterialTheme.typography.labelSmall) }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val cal = Calendar.getInstance().apply { timeInMillis = reminderAt }
                                        DatePickerDialog(
                                            context,
                                            { _, year, month, day ->
                                                val updated = Calendar.getInstance().apply {
                                                    timeInMillis = reminderAt
                                                    set(Calendar.YEAR, year)
                                                    set(Calendar.MONTH, month)
                                                    set(Calendar.DAY_OF_MONTH, day)
                                                }
                                                reminderAt = updated.timeInMillis
                                            },
                                            cal.get(Calendar.YEAR),
                                            cal.get(Calendar.MONTH),
                                            cal.get(Calendar.DAY_OF_MONTH)
                                        ).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pilih Tanggal", style = MaterialTheme.typography.labelSmall)
                                }

                                OutlinedButton(
                                    onClick = {
                                        val cal = Calendar.getInstance().apply { timeInMillis = reminderAt }
                                        TimePickerDialog(
                                            context,
                                            { _, hour, minute ->
                                                val updated = Calendar.getInstance().apply {
                                                    timeInMillis = reminderAt
                                                    set(Calendar.HOUR_OF_DAY, hour)
                                                    set(Calendar.MINUTE, minute)
                                                    set(Calendar.SECOND, 0)
                                                }
                                                reminderAt = updated.timeInMillis
                                            },
                                            cal.get(Calendar.HOUR_OF_DAY),
                                            cal.get(Calendar.MINUTE),
                                            true
                                        ).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pilih Jam", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank()) {
                        Toast.makeText(context, "Judul catatan tidak boleh kosong!", Toast.LENGTH_SHORT).show()
                    } else {
                        onSave(
                            initialNote?.id ?: 0,
                            title,
                            content,
                            category,
                            priority,
                            isPinned,
                            isReminder,
                            if (isReminder) reminderAt else null,
                            linkedRef
                        )
                    }
                },
                modifier = Modifier.testTag("note_dialog_save_btn")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

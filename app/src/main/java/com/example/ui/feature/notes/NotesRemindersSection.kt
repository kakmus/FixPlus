package com.example.ui.feature.notes

import com.example.ui.theme.*

import com.example.ui.theme.extendedColors

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.NoteReminder
import com.example.ui.components.EmptyState
import com.example.ui.components.SearchBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class NotesFilter(val label: String) {
    ACTIVE("Aktif"),
    REMINDERS("Pengingat"),
    DUE("Jatuh Tempo"),
    PINNED("Disematkan"),
    COMPLETED("Selesai"),
    ALL("Semua")
}

@Composable
fun NotesRemindersSection(
    currentUserName: String = "Admin",
    isTablet: Boolean = false,
    onOpenAiAssistantWithPrompt: (String) -> Unit = {},
    onOpenAiAssistant: () -> Unit = {},
    onBackToHome: () -> Unit = {}
) {
    val context = LocalContext.current
    val notesViewModel: NotesRemindersViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                val app = context.applicationContext as android.app.Application
                @Suppress("UNCHECKED_CAST")
                return NotesRemindersViewModel(app) as T
            }
        }
    )

    val allNotes by notesViewModel.notes.collectAsState()
    val aiState by notesViewModel.aiState.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(NotesFilter.ACTIVE) }
    var selectedCategory by remember { mutableStateOf("Semua") }
    var aiPromptText by remember { mutableStateOf("") }

    var showEditorDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteReminder?>(null) }
    var noteToDelete by remember { mutableStateOf<NoteReminder?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                context,
                "Izin notifikasi ditolak; pengingat tetap tersimpan dan tampil di daftar Jatuh Tempo.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val ensureNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val status = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            if (status != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    BackHandler {
        onBackToHome()
    }

    val now = System.currentTimeMillis()
    val activeNotesCount = allNotes.count { !it.isCompleted }
    val activeRemindersCount = allNotes.count { it.isReminder && !it.isCompleted }
    val dueRemindersCount = allNotes.count {
        it.isReminder && !it.isCompleted && (it.reminderAt ?: Long.MAX_VALUE) <= now
    }
    val completedCount = allNotes.count { it.isCompleted }

    val filteredNotes = remember(allNotes, searchQuery, selectedFilter, selectedCategory) {
        val currentNow = System.currentTimeMillis()
        allNotes.filter { note ->
            val matchesFilter = when (selectedFilter) {
                NotesFilter.ACTIVE -> !note.isCompleted
                NotesFilter.REMINDERS -> note.isReminder && !note.isCompleted
                NotesFilter.DUE -> note.isReminder && !note.isCompleted && (note.reminderAt ?: Long.MAX_VALUE) <= currentNow
                NotesFilter.PINNED -> note.isPinned && !note.isCompleted
                NotesFilter.COMPLETED -> note.isCompleted
                NotesFilter.ALL -> true
            }
            val matchesCat = selectedCategory == "Semua" || note.category.equals(selectedCategory, ignoreCase = true)
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                note.title.contains(q, ignoreCase = true) ||
                note.content.contains(q, ignoreCase = true) ||
                note.category.contains(q, ignoreCase = true) ||
                note.linkedEntityRef.contains(q, ignoreCase = true)
            matchesFilter && matchesCat && matchesQuery
        }
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingNote = null
                    showEditorDialog = true
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Catatan / Pengingat", fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("notes_add_fab")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp)
        ) {
            // Header
            item {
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.EventNote,
                                contentDescription = "Catatan dan Pengingat",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Catatan & Pengingat",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Terhubung dua arah dengan Asisten AI & Notifikasi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onOpenAiAssistant,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("notes_open_ai_btn")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Chat AI", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Summary Bento Metrics Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NoteStatPill(
                        label = "Aktif",
                        value = activeNotesCount.toString(),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedFilter = NotesFilter.ACTIVE }
                    )
                    NoteStatPill(
                        label = "Pengingat",
                        value = activeRemindersCount.toString(),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedFilter = NotesFilter.REMINDERS }
                    )
                    NoteStatPill(
                        label = "Jatuh Tempo",
                        value = dueRemindersCount.toString(),
                        containerColor = if (dueRemindersCount > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (dueRemindersCount > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedFilter = NotesFilter.DUE }
                    )
                    NoteStatPill(
                        label = "Selesai",
                        value = completedCount.toString(),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedFilter = NotesFilter.COMPLETED }
                    )
                }
            }

            // AI Command & Smart Scan Card
            item {
                Card(
                    shape = RadiusLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Asisten AI Catatan & Pengingat",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = aiPromptText,
                                onValueChange = { aiPromptText = it },
                                placeholder = {
                                    Text(
                                        "Contoh: Besok 09:00 ingatkan tagih bon Pak Budi",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                enabled = aiState !is NotesAiState.Working,
                                shape = RadiusMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("notes_ai_quick_input")
                            )
                            IconButton(
                                onClick = {
                                    val txt = aiPromptText.trim()
                                    if (txt.isNotEmpty()) {
                                        ensureNotificationPermission()
                                        aiPromptText = ""
                                        notesViewModel.createNotesWithAi(txt, currentUserName)
                                    }
                                },
                                enabled = aiPromptText.isNotBlank() && aiState !is NotesAiState.Working,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (aiPromptText.isNotBlank() && aiState !is NotesAiState.Working)
                                            MaterialTheme.colorScheme.primary
                                        else
                                            MaterialTheme.colorScheme.outlineVariant
                                    )
                                    .testTag("notes_ai_quick_send")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Send,
                                    contentDescription = "Buat via AI",
                                    tint = if (aiPromptText.isNotBlank() && aiState !is NotesAiState.Working)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    ensureNotificationPermission()
                                    notesViewModel.generateSmartRemindersFromDatabase(currentUserName)
                                },
                                enabled = aiState !is NotesAiState.Working,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("notes_ai_smart_scan_btn")
                            ) {
                                Icon(Icons.Default.Insights, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Saran Pengingat dari DB", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        AnimatedVisibility(visible = aiState !is NotesAiState.Idle) {
                            when (val st = aiState) {
                                is NotesAiState.Working -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 2.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(st.message, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                }

                                is NotesAiState.Success -> {
                                    Surface(
                                        shape = RadiusMedium,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Hasil Asisten AI",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                IconButton(
                                                    onClick = { notesViewModel.clearAiState() },
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(14.dp))
                                                }
                                            }
                                            if (st.summaries.isNotEmpty()) {
                                                st.summaries.forEach { line ->
                                                    Text(
                                                        text = "✓ $line",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                            }
                                            Text(
                                                text = st.message,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }

                                is NotesAiState.Error -> {
                                    Surface(
                                        shape = RadiusMedium,
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.Warning,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = st.message,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { notesViewModel.clearAiState() },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }

                                NotesAiState.Idle -> Unit
                            }
                        }
                    }
                }
            }

            // Search Bar
            item {
                SearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Cari judul, isi catatan, kategori, atau referensi..."
                )
            }

            // Filter Pills
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NotesFilter.entries) { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }

            // Category Pills
            item {
                val categories = remember { listOf("Semua") + NOTE_CATEGORIES }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }

            // List or Empty State
            if (filteredNotes.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.EventNote,
                        message = if (allNotes.isEmpty())
                            "Belum ada catatan atau pengingat. Ketuk '+' atau gunakan AI di atas untuk membuatnya!"
                        else
                            "Tidak ada catatan yang sesuai filter saat ini."
                    )
                }
            } else {
                items(filteredNotes, key = { it.id }) { note ->
                    NoteReminderCard(
                        note = note,
                        nowMillis = now,
                        onToggleCompleted = { notesViewModel.toggleCompleted(note, currentUserName) },
                        onTogglePinned = { notesViewModel.togglePinned(note) },
                        onEdit = {
                            editingNote = note
                            showEditorDialog = true
                        },
                        onDelete = { noteToDelete = note },
                        onAskAi = {
                            val reminderInfo = note.reminderAt?.let { ts ->
                                val f = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).format(Date(ts))
                                " | Jadwal pengingat: $f"
                            }.orEmpty()
                            val refInfo = if (note.linkedEntityRef.isNotBlank()) " | Ref: ${note.linkedEntityRef}" else ""
                            onOpenAiAssistantWithPrompt(
                                "Bantu saya menindaklanjuti catatan toko berikut [ID:${note.id}]:\n" +
                                    "Judul: ${note.title}\n" +
                                    "Kategori: ${note.category} | Prioritas: ${note.priority}$reminderInfo$refInfo\n" +
                                    "Detail: ${note.content.ifBlank { "-" }}\n\n" +
                                    "Cocokkan dengan data database saat ini (stok/servis/pelanggan/piutang) dan berikan langkah tindakan praktisnya."
                            )
                        }
                    )
                }
            }
        }
    }

    if (showEditorDialog) {
        NoteReminderEditorDialog(
            initialNote = editingNote,
            onDismiss = { showEditorDialog = false },
            onRequestNotificationPermission = ensureNotificationPermission,
            onSave = { id, title, content, category, priority, isPinned, isReminder, reminderAt, linkedRef ->
                if (isReminder) ensureNotificationPermission()
                notesViewModel.saveNote(
                    id = id,
                    title = title,
                    content = content,
                    category = category,
                    priority = priority,
                    isPinned = isPinned,
                    isReminder = isReminder,
                    reminderAt = reminderAt,
                    linkedEntityRef = linkedRef,
                    createdBy = currentUserName
                )
                showEditorDialog = false
            }
        )
    }

    noteToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = { Text("Hapus Catatan", fontWeight = FontWeight.Bold) },
            text = { Text("Yakin ingin menghapus \"${target.title}\"?") },
            confirmButton = {
                Button(
                    onClick = {
                        notesViewModel.deleteNote(target, currentUserName)
                        noteToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun NoteStatPill(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RadiusMedium,
        color = containerColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = contentColor.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteReminderCard(
    note: NoteReminder,
    nowMillis: Long,
    onToggleCompleted: () -> Unit,
    onTogglePinned: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAskAi: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale("id", "ID")) }
    val isOverdue = note.isReminder && !note.isCompleted && (note.reminderAt ?: Long.MAX_VALUE) <= nowMillis
    val priorityColor = when (note.priority) {
        "Mendesak" -> MaterialTheme.colorScheme.error
        "Tinggi" -> MaterialTheme.extendedColors.warning
        "Rendah" -> MaterialTheme.extendedColors.success
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (note.isCompleted)
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            else
                MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isOverdue || note.isPinned) 1.5.dp else 1.dp,
            color = when {
                isOverdue -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                note.isPinned -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("note_card_${note.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = note.isCompleted,
                    onCheckedChange = { onToggleCompleted() },
                    modifier = Modifier.testTag("note_complete_checkbox_${note.id}")
                )

                Column(modifier = Modifier.weight(1f).padding(top = 6.dp)) {
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (note.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (note.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (note.content.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = note.content,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onTogglePinned,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = if (note.isPinned) "Lepas Sematan" else "Sematkan",
                        tint = if (note.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = priorityColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = note.priority,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = priorityColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = note.category,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                if (note.isReminder && note.reminderAt != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isOverdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Alarm,
                                contentDescription = null,
                                tint = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = (if (isOverdue) "TERLAMBAT • " else "") + dateFmt.format(Date(note.reminderAt)),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isOverdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (note.linkedEntityRef.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "Ref: ${note.linkedEntityRef}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (note.createdBy.contains("AI", ignoreCase = true)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.extendedColors.infoContainer
                    ) {
                        Text(
                            text = "Dibuat AI",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.extendedColors.onInfoContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onAskAi,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("note_ask_ai_btn_${note.id}")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Tanya AI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Catatan",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Hapus Catatan",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

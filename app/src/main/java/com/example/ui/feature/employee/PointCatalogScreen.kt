package com.example.ui.feature.employee

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PointCatalog
import com.example.domain.PointCatalogSeed
import com.example.domain.PointCatalogSeedPreview
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyState
import com.example.ui.theme.RadiusLarge
import com.example.ui.theme.RadiusMedium
import com.example.ui.theme.RadiusSmall
import com.example.ui.theme.extendedColors
import kotlinx.coroutines.launch

@Composable
fun PointCatalogScreen(
    viewModel: AppViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalogs by viewModel.pointCatalogs.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isAdmin = currentUser?.let { it.role.equals("Admin", ignoreCase = true) || it.permissionUsers } == true

    if (!isAdmin) {
        EmptyState(
            icon = Icons.Default.Info,
            message = "Hanya Admin yang dapat melihat atau mengelola Katalog Poin."
        )
        return
    }

    var showEditorDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PointCatalog?>(null) }
    var seedPreview by remember { mutableStateOf<PointCatalogSeedPreview?>(null) }

    val activeCount = remember(catalogs) { catalogs.count { it.aktif } }
    val inactiveCount = remember(catalogs) { catalogs.count { !it.aktif } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                shape = RadiusLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Aturan Katalog Poin",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$activeCount aktif • $inactiveCount nonaktif",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Urutan poin: garansi = 0, poin manual Admin, lalu poin katalog aktif. Perubahan poin hanya berlaku untuk servis yang selesai sesudahnya dan item tidak dihapus agar riwayat tetap utuh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                seedPreview = PointCatalogSeed.preview(catalogs)
                            },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_load_initial_point_catalog")
                        ) {
                            Icon(
                                imageVector = Icons.Default.LibraryAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Muat daftar awal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = {
                                editingItem = null
                                showEditorDialog = true
                            },
                            shape = RadiusMedium,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_add_point_catalog")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tambah", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (catalogs.isEmpty()) {
            item {
                Spacer(modifier = Modifier.height(24.dp))
                EmptyState(
                    icon = Icons.Default.LocalOffer,
                    message = "Belum ada Katalog Poin.\nTambahkan jenis servis secara manual atau tekan \"Muat daftar awal\" untuk mengisi daftar standar."
                )
            }
        } else {
            items(catalogs, key = { it.id }) { item ->
                PointCatalogRowCard(
                    item = item,
                    onEdit = {
                        editingItem = item
                        showEditorDialog = true
                    },
                    onToggleActive = { newActive ->
                        scope.launch {
                            viewModel.togglePointCatalogActive(item, newActive)
                                .onSuccess {
                                    val msg = if (newActive) {
                                        "\"${item.jenisServis}\" diaktifkan."
                                    } else {
                                        "\"${item.jenisServis}\" dinonaktifkan."
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "Gagal memperbarui status katalog",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    }
                )
            }
        }
    }

    if (showEditorDialog) {
        PointCatalogEditorDialog(
            initialItem = editingItem,
            onDismiss = { showEditorDialog = false },
            onSave = { id, jenis, poin, kataKunci, aktif ->
                viewModel.savePointCatalogItem(
                    id = id,
                    jenisServis = jenis,
                    poin = poin,
                    kataKunci = kataKunci,
                    aktif = aktif
                )
            }
        )
    }

    seedPreview?.let { preview ->
        LoadInitialPointCatalogDialog(
            preview = preview,
            onDismiss = { seedPreview = null },
            onConfirm = { viewModel.loadInitialPointCatalog() }
        )
    }
}

@Composable
private fun PointCatalogRowCard(
    item: PointCatalog,
    onEdit: () -> Unit,
    onToggleActive: (Boolean) -> Unit
) {
    val statusBg = if (item.aktif) {
        MaterialTheme.extendedColors.successContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val statusFg = if (item.aktif) {
        MaterialTheme.extendedColors.onSuccessContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        shape = RadiusLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (item.aktif) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("point_catalog_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.jenisServis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (item.aktif) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(shape = RadiusSmall, color = statusBg) {
                        Text(
                            text = if (item.aktif) "Aktif" else "Nonaktif",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${item.poin} poin",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (item.kataKunci.isNotBlank()) {
                    Text(
                        text = "Kata kunci: ${item.kataKunci}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("btn_edit_point_catalog_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Ubah ${item.jenisServis}",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Switch(
                checked = item.aktif,
                onCheckedChange = onToggleActive,
                modifier = Modifier.testTag("switch_point_catalog_active_${item.id}")
            )
        }
    }
}

@Composable
private fun PointCatalogEditorDialog(
    initialItem: PointCatalog?,
    onDismiss: () -> Unit,
    onSave: suspend (id: Int, jenisServis: String, poin: Int, kataKunci: String, aktif: Boolean) -> Result<PointCatalog>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var jenisInput by remember(initialItem) { mutableStateOf(initialItem?.jenisServis.orEmpty()) }
    var poinInput by remember(initialItem) { mutableStateOf(initialItem?.poin?.toString() ?: "0") }
    var kataKunciInput by remember(initialItem) { mutableStateOf(initialItem?.kataKunci.orEmpty()) }
    var aktifInput by remember(initialItem) { mutableStateOf(initialItem?.aktif ?: true) }
    var isSaving by remember { mutableStateOf(false) }

    val parsedPoin = poinInput.trim().toIntOrNull()

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = if (initialItem == null) "Tambah Jenis Servis" else "Ubah Katalog Poin",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = jenisInput,
                    onValueChange = { jenisInput = it },
                    label = { Text("Nama Jenis Servis") },
                    placeholder = { Text("Contoh: Ganti LCD") },
                    singleLine = true,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_catalog_jenis_servis")
                )
                OutlinedTextField(
                    value = poinInput,
                    onValueChange = { raw -> poinInput = raw.filter { it.isDigit() } },
                    label = { Text("Poin") },
                    placeholder = { Text("0 atau lebih") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_catalog_poin")
                )
                OutlinedTextField(
                    value = kataKunciInput,
                    onValueChange = { kataKunciInput = it },
                    label = { Text("Kata Kunci (Opsional)") },
                    placeholder = { Text("Pisahkan dengan koma, misal: lcd, layar, touch") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RadiusMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_catalog_keywords")
                )
                if (initialItem != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Status Aktif", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Jenis nonaktif tidak muncul di dropdown form servis baru.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = aktifInput,
                            onCheckedChange = { aktifInput = it },
                            modifier = Modifier.testTag("switch_dialog_catalog_active")
                        )
                    }
                    Text(
                        text = "Perubahan poin hanya berlaku untuk servis yang selesai sesudahnya.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanJenis = jenisInput.trim()
                    if (cleanJenis.isEmpty()) {
                        Toast.makeText(context, "Nama jenis servis wajib diisi.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val poinVal = parsedPoin
                    if (poinVal == null || poinVal < 0) {
                        Toast.makeText(context, "Masukkan poin yang valid (>= 0).", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        onSave(initialItem?.id ?: 0, cleanJenis, poinVal, kataKunciInput, aktifInput)
                            .onSuccess {
                                Toast.makeText(context, "Katalog poin disimpan.", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                            .onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.localizedMessage ?: "Gagal menyimpan katalog poin",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        isSaving = false
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_save_point_catalog_dialog")
            ) {
                Text(if (isSaving) "Menyimpan..." else "Simpan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun LoadInitialPointCatalogDialog(
    preview: PointCatalogSeedPreview,
    onDismiss: () -> Unit,
    onConfirm: suspend () -> Result<com.example.domain.PointCatalogSeedResult>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }

    val groupedToAdd = remember(preview.toAdd) {
        preview.toAdd.groupBy { it.category }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = "Muat Daftar Awal Katalog Poin",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.extendedColors.successContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${preview.toAdd.size}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.extendedColors.onSuccessContainer
                            )
                            Text(
                                text = "Akan ditambah",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extendedColors.onSuccessContainer
                            )
                        }
                    }
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${preview.skipped.size}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Dilewati",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = "Jenis yang sudah ada di katalog (termasuk yang nonaktif) dilewati agar poin dan kata kunci yang sudah diubah Admin tidak tertimpa. Setelah dimuat, semua entri dapat diubah atau dinonaktifkan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (preview.toAdd.isEmpty()) {
                    Surface(
                        shape = RadiusMedium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Semua 18 jenis dari daftar awal sudah ada di katalog. Tidak ada perubahan yang perlu disimpan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    listOf("Ringan", "Sedang", "Berat").forEach { category ->
                        val itemsInCategory = groupedToAdd[category].orEmpty()
                        if (itemsInCategory.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "$category (${itemsInCategory.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                itemsInCategory.forEach { item ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.jenisServis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                        Text(
                                            text = "${item.poin} pt",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (preview.skipped.isNotEmpty()) {
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Dilewati — sudah ada (${preview.skipped.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        preview.skipped.forEach { item ->
                            Text(
                                text = "• ${item.jenisServis}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (preview.toAdd.isNotEmpty()) {
                Button(
                    onClick = {
                        isSaving = true
                        scope.launch {
                            onConfirm()
                                .onSuccess { result ->
                                    Toast.makeText(
                                        context,
                                        "Daftar awal dimuat: ${result.addedCount} ditambah, ${result.skippedCount} dilewati.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    onDismiss()
                                }
                                .onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "Gagal memuat daftar awal Katalog Poin",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            isSaving = false
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_load_initial_point_catalog")
                ) {
                    Text(if (isSaving) "Menyimpan..." else "Simpan (${preview.toAdd.size})")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_cancel_load_initial_point_catalog")
            ) {
                Text(if (preview.toAdd.isEmpty()) "Tutup" else "Batal")
            }
        }
    )
}


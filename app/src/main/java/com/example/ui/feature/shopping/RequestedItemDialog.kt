package com.example.ui.feature.shopping

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RequestedItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestedItemDialog(
    editingRequestedItem: RequestedItem?,
    viewModel: ShoppingViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var itemNameInput by remember { mutableStateOf(editingRequestedItem?.itemName ?: "") }
    var brandInput by remember { mutableStateOf(editingRequestedItem?.brandOrSpec ?: "") }
    var qtyInput by remember { mutableStateOf(editingRequestedItem?.qty?.toString() ?: "1") }
    var custNameInput by remember { mutableStateOf(editingRequestedItem?.customerName ?: "") }
    var custPhoneInput by remember { mutableStateOf(editingRequestedItem?.customerPhone ?: "") }
    var statusInput by remember { mutableStateOf(editingRequestedItem?.status ?: "Baru") }
    var notesInput by remember { mutableStateOf(editingRequestedItem?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingRequestedItem == null) "Ajukan Belanja Baru" else "Edit Pengajuan Belanja") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = itemNameInput,
                    onValueChange = { itemNameInput = it },
                    label = { Text("Nama Barang Yang Dicari") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = brandInput,
                    onValueChange = { brandInput = it },
                    label = { Text("Merk / Spesifikasi") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = { qtyInput = it },
                    label = { Text("Jumlah (Qty)") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = custNameInput,
                    onValueChange = { custNameInput = it },
                    label = { Text("Nama Pelanggan (Peminta)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = custPhoneInput,
                    onValueChange = { custPhoneInput = it },
                    label = { Text("No WhatsApp Pelanggan") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                
                // Status Selector
                Text("Status Pengajuan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Baru", "Dipesan", "Tersedia", "Ditolak").forEach { st ->
                        FilterChip(
                            selected = statusInput == st,
                            onClick = { statusInput = st },
                            label = { Text(st, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notesInput,
                    onValueChange = { notesInput = it },
                    label = { Text("Catatan Tambahan") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (itemNameInput.isNotBlank()) {
                        viewModel.saveRequestedItem(
                            id = editingRequestedItem?.id ?: 0,
                            itemName = itemNameInput,
                            brandOrSpec = brandInput,
                            qty = qtyInput.toIntOrNull() ?: 1,
                            customerName = custNameInput,
                            customerPhone = custPhoneInput,
                            status = statusInput,
                            notes = notesInput
                        )
                        onDismiss()
                    } else {
                        Toast.makeText(context, "Nama barang wajib diisi!", Toast.LENGTH_SHORT).show()
                    }
                }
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

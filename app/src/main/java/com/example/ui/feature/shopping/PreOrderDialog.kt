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
import com.example.data.PreOrder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreOrderDialog(
    editingPreOrder: PreOrder?,
    viewModel: ShoppingViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var nameInput by remember { mutableStateOf(editingPreOrder?.customerName ?: "") }
    var phoneInput by remember { mutableStateOf(editingPreOrder?.customerPhone ?: "") }
    var itemInput by remember { mutableStateOf(editingPreOrder?.itemName ?: "") }
    var qtyInput by remember { mutableStateOf(editingPreOrder?.qty?.toString() ?: "1") }
    var dpInput by remember { mutableStateOf(editingPreOrder?.dp?.toString() ?: "0") }
    var statusInput by remember { mutableStateOf(editingPreOrder?.status ?: "Pending") }
    var notesInput by remember { mutableStateOf(editingPreOrder?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingPreOrder == null) "Tambah Pre-Order Baru" else "Edit Pre-Order") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Nama Pelanggan") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text("No WhatsApp Pelanggan") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                OutlinedTextField(
                    value = itemInput,
                    onValueChange = { itemInput = it },
                    label = { Text("Nama Barang / Pesanan") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = qtyInput,
                        onValueChange = { qtyInput = it },
                        label = { Text("Jumlah (Qty)") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = dpInput,
                        onValueChange = { dpInput = it },
                        label = { Text("Uang Muka (DP)") },
                        modifier = Modifier.weight(1.5f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                
                // Status selector
                Text("Status Pesanan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Pending", "Dipesan", "Tiba", "Diambil", "Batal").forEach { st ->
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
                    label = { Text("Catatan / Keterangan") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (nameInput.isNotBlank() && itemInput.isNotBlank()) {
                        viewModel.savePreOrder(
                            id = editingPreOrder?.id ?: 0,
                            customerName = nameInput,
                            customerPhone = phoneInput,
                            dp = dpInput.toDoubleOrNull() ?: 0.0,
                            itemName = itemInput,
                            qty = qtyInput.toIntOrNull() ?: 1,
                            status = statusInput,
                            notes = notesInput
                        )
                        onDismiss()
                    } else {
                        Toast.makeText(context, "Nama pelanggan & Nama barang wajib diisi!", Toast.LENGTH_SHORT).show()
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

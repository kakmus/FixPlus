package com.example.ui.feature.customer

import com.example.ui.*

import android.app.DatePickerDialog
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import android.content.Context
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import com.example.data.*
import com.example.domain.model.RepairStatus
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties


import androidx.lifecycle.viewmodel.compose.viewModel


// ==========================================
// 5. CUSTOMER & LOYALTY MARKETING SECTION
// ==========================================
@Composable
fun CustomerSection(viewModel: CustomerViewModel = viewModel(), isTablet: Boolean) {
    val customers by viewModel.customers.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    // Dialog input states
    var editCustomerId by remember { mutableStateOf(0) }
    var deleteConfirmCust by remember { mutableStateOf<Customer?>(null) }
    var inputName by remember { mutableStateOf("") }
    var inputPhone by remember { mutableStateOf("") }
    var inputEmail by remember { mutableStateOf("") }
    var inputAddress by remember { mutableStateOf("") }
    var inputPoints by remember { mutableStateOf("0") }

    val filteredCustomers = customers.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
        it.phone.contains(searchQuery)
    }

    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text(
                text = "Manajemen Pelanggan & Loyalitas",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari pelanggan berdasarkan nama/telepon...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth().testTag("search_customers_input"),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (filteredCustomers.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.PeopleOutline, contentDescription = null, modifier = Modifier.size(64.dp), tint = Color.Gray)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Belum ada pelanggan terdaftar.", color = Color.Gray)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredCustomers, key = { it.id }) { cust ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, Color(0xFFDDE5D9))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cust.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Black)
                                    Text("Telp/WA: ${cust.phone}", fontSize = 13.sp, color = Color.DarkGray)
                                    if (cust.address.isNotEmpty()) {
                                        Text("Alamat: ${cust.address}", fontSize = 12.sp, color = Color.Gray)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                        modifier = Modifier.width(IntrinsicSize.Min)
                                    ) {
                                        Text(
                                            "Poin Loyalitas: ${cust.loyaltyPoints} Poin",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }

                                Row {
                                    // Marketing campaign Blast via WhatsApp
                                    IconButton(onClick = {
                                        val templateMsg = "Halo *${cust.name}*, terima kasih telah menjadi pelanggan setia FixPlus! Anda memiliki *${cust.loyaltyPoints} poin loyalitas* aktif. Tukarkan poin Anda dengan potongan diskon servis HP menarik hari ini! Hubungi kami untuk info lebih lanjut."
                                        try {
                                            var formattedPhone = cust.phone.trim()
                                            if (formattedPhone.startsWith("0")) formattedPhone = "62" + formattedPhone.substring(1)
                                            if (!formattedPhone.startsWith("62") && !formattedPhone.startsWith("+")) formattedPhone = "62$formattedPhone"
                                            val url = "https://api.whatsapp.com/send?phone=$formattedPhone&text=${java.net.URLEncoder.encode(templateMsg, "UTF-8")}"
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                            }
                                            context.startActivity(intent)
                                        } catch (e: Exception) {}
                                    }) {
                                        Icon(Icons.Default.Campaign, contentDescription = "Blast WA Marketing", tint = Color(0xFF00796B))
                                    }

                                    IconButton(onClick = {
                                        editCustomerId = cust.id
                                        inputName = cust.name
                                        inputPhone = cust.phone
                                        inputEmail = cust.email
                                        inputAddress = cust.address
                                        inputPoints = cust.loyaltyPoints.toString()
                                        showAddDialog = true
                                    }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit")
                                    }

                                    IconButton(onClick = {
                                        deleteConfirmCust = cust
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editCustomerId = 0
                inputName = ""
                inputPhone = ""
                inputEmail = ""
                inputAddress = ""
                inputPoints = "0"
                showAddDialog = true
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).testTag("add_customer_fab"),
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(Icons.Default.Add, contentDescription = "Tambah Pelanggan Baru")
        }

        // Delete Confirmation Dialog for Customer
        if (deleteConfirmCust != null) {
            val cust = deleteConfirmCust!!
            AlertDialog(
                onDismissRequest = { deleteConfirmCust = null },
                title = { Text("Hapus Pelanggan", fontWeight = FontWeight.Bold) },
                text = { Text("Apakah Anda yakin ingin menghapus pelanggan \"${cust.name}\"? Tindakan ini tidak dapat dibatalkan.") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteCustomer(cust)
                            deleteConfirmCust = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Hapus", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteConfirmCust = null }) {
                        Text("Batal")
                    }
                }
            )
        }

        // Dialog for Add/Edit Customer
        if (showAddDialog) {
            Dialog(
                onDismissRequest = { showAddDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(modifier = Modifier.padding(16.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (editCustomerId == 0) "Tambah Pelanggan Baru" else "Edit Detail Pelanggan",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )

                        OutlinedTextField(value = inputName, onValueChange = { inputName = it }, label = { Text("Nama Pelanggan") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = inputPhone, onValueChange = { inputPhone = it }, label = { Text("No WhatsApp (Contoh: 08123456789)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = inputEmail, onValueChange = { inputEmail = it }, label = { Text("Email (Opsional)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = inputAddress, onValueChange = { inputAddress = it }, label = { Text("Alamat") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = inputPoints, onValueChange = { inputPoints = it }, label = { Text("Poin Loyalitas") }, modifier = Modifier.fillMaxWidth())

                        Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { showAddDialog = false }) { Text("Batal") }
                            Button(onClick = {
                                if (inputName.isEmpty() || inputPhone.isEmpty()) return@Button
                                viewModel.saveCustomer(
                                    id = editCustomerId,
                                    name = inputName,
                                    phone = inputPhone,
                                    email = inputEmail,
                                    address = inputAddress,
                                    loyaltyPoints = inputPoints.toIntOrNull() ?: 0
                                )
                                showAddDialog = false
                            }) { Text("Simpan") }
                        }
                    }
                }
            }
        }
    }
}


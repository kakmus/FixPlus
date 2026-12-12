package com.example.ui.feature.settings

import com.example.ui.*
import com.example.ui.components.SectionCard
import com.example.ui.components.BentoButton
import com.example.ui.theme.*

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.AppViewModel

@Composable
fun ShopProfileSettings(viewModel: AppViewModel) {
    val shopName by viewModel.shopName.collectAsState()
    val shopAddress by viewModel.shopAddress.collectAsState()
    val shopPhone by viewModel.shopPhone.collectAsState()
    val shopFooter by viewModel.shopFooter.collectAsState()

    var nameInput by remember { mutableStateOf(shopName) }
    var addressInput by remember { mutableStateOf(shopAddress) }
    var phoneInput by remember { mutableStateOf(shopPhone) }
    var footerInput by remember { mutableStateOf(shopFooter) }

    LaunchedEffect(shopName, shopAddress, shopPhone, shopFooter) {
        nameInput = shopName
        addressInput = shopAddress
        phoneInput = shopPhone
        footerInput = shopFooter
    }

    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Identitas Profil Toko", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text("Detail profil ini akan ditampilkan pada cetak struk/nota pembayaran dan kuitansi servis.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Nama Toko") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = { addressInput = it },
                        label = { Text("Alamat Toko") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        label = { Text("No Telepon/WhatsApp Toko") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    )

                    OutlinedTextField(
                        value = footerInput,
                        onValueChange = { footerInput = it },
                        label = { Text("Catatan Kaki Struk (Footer)") },
                        placeholder = { Text("Terima kasih atas kunjungan Anda!") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RadiusMedium
                    )

                    BentoButton(
                        onClick = {
                            viewModel.saveShopProfile(nameInput, addressInput, phoneInput, footerInput)
                            Toast.makeText(context, "Profil toko berhasil disimpan!", Toast.LENGTH_SHORT).show()
                        },
                        text = "Simpan Profil",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

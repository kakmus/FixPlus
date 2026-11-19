package com.example.ui.feature.auth

import com.example.ui.*

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.HomeRepairService
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.example.data.User
import com.example.ui.AppViewModel

@Composable
fun LoginScreen(viewModel: AppViewModel) {
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    val shopName by viewModel.shopName.collectAsState()
    val authBlockedMessage by viewModel.authBlockedMessage.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var inlineErrorMessage by remember { mutableStateOf<String?>(null) }
    var showChangePinForm by remember { mutableStateOf(false) }
    var userToChangePin by remember { mutableStateOf<User?>(null) }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }

    // Prevent back button from minimizing the app when on Login screen
    BackHandler {
        // Do nothing, preventing back button from minimizing the app!
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 450.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            if (showChangePinForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Ganti PIN",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Ganti PIN Default",
                            fontWeight = FontWeight.Black,
                            fontSize = 22.sp,
                            color = Color.Black
                        )
                        Text(
                            text = "Demi keamanan, Anda wajib mengganti PIN default pada login pertama.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    HorizontalDivider()

                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) newPinInput = it },
                        label = { Text("PIN Baru (4 Angka)") },
                        placeholder = { Text("Masukkan 4 angka PIN baru") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) confirmPinInput = it },
                        label = { Text("Konfirmasi PIN Baru") },
                        placeholder = { Text("Masukkan ulang PIN baru") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showChangePinForm = false
                                userToChangePin = null
                                newPinInput = ""
                                confirmPinInput = ""
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Batal")
                        }

                        Button(
                            onClick = {
                                if (newPinInput.length != 4) {
                                    Toast.makeText(context, "PIN baru wajib berupa 4 angka!", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                if (newPinInput != confirmPinInput) {
                                    Toast.makeText(context, "Konfirmasi PIN tidak cocok!", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                if (newPinInput == "1234" || newPinInput == "1111") {
                                    Toast.makeText(context, "Jangan gunakan PIN default! Gunakan kombinasi lain.", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                
                                val user = userToChangePin
                                if (user != null) {
                                    viewModel.changePinAndLogin(user, newPinInput)
                                    Toast.makeText(context, "PIN berhasil diperbarui. Selamat datang!", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Simpan")
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.HomeRepairService,
                            contentDescription = "Logo",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = shopName,
                            fontWeight = FontWeight.Black,
                            fontSize = 24.sp,
                            color = Color.Black
                        )
                        Text(
                            text = "Masuk ke Sistem Servis",
                            fontSize = 14.sp,
                            color = Color.Gray,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    HorizontalDivider()

                    val displayedError = inlineErrorMessage ?: authBlockedMessage
                    if (!displayedError.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_blocked_banner"),
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Block,
                                    contentDescription = "Akses Ditolak",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = displayedError,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = {
                            usernameInput = it
                            inlineErrorMessage = null
                        },
                        label = { Text("Username") },
                        placeholder = { Text("Masukkan username") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("login_username_input"),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            inlineErrorMessage = null
                        },
                        label = { Text("Password (PIN)") },
                        placeholder = { Text("Masukkan password/PIN") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("login_pin_input"),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Button(
                        onClick = {
                            if (usernameInput.isEmpty() || passwordInput.isEmpty()) {
                                Toast.makeText(context, "Username dan password wajib diisi!", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            
                            coroutineScope.launch {
                                val response = viewModel.attemptLogin(usernameInput, passwordInput)
                                when (response.status) {
                                    AppViewModel.LoginStatus.SUCCESS -> {
                                        inlineErrorMessage = null
                                        Toast.makeText(context, "Selamat datang kembali, ${response.user?.name}!", Toast.LENGTH_SHORT).show()
                                    }
                                    AppViewModel.LoginStatus.INACTIVE -> {
                                        viewModel.clearAuthBlockedMessage()
                                        val msg = "Akun \"${response.user?.name ?: usernameInput}\" sedang dinonaktifkan oleh Admin dan tidak dapat membuka aplikasi."
                                        inlineErrorMessage = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                    AppViewModel.LoginStatus.LOCKED -> {
                                        Toast.makeText(context, "Akun terkunci sementara! Sisa waktu: ${response.lockSeconds} detik", Toast.LENGTH_LONG).show()
                                    }
                                    AppViewModel.LoginStatus.MUST_CHANGE_PIN -> {
                                        userToChangePin = response.user
                                        showChangePinForm = true
                                    }
                                    AppViewModel.LoginStatus.WRONG_PIN -> {
                                        Toast.makeText(context, "PIN salah! Sisa percobaan: ${response.attemptsLeft}", Toast.LENGTH_SHORT).show()
                                    }
                                    AppViewModel.LoginStatus.NOT_FOUND -> {
                                        Toast.makeText(context, "Username tidak terdaftar!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("login_submit_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("MASUK", fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    }
                }
            }
        }
    }
}

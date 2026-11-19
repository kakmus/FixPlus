package com.example.ui.feature.auth

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.AppViewModel
import com.example.util.PinHasher

@Composable
fun PinUnlockScreen(viewModel: AppViewModel) {
    val currentUser by viewModel.currentUser.collectAsState()
    val context = LocalContext.current
    var pinValue by remember { mutableStateOf("") }

    // Prevent back button from bypassing lock screen
    BackHandler {
        // Do nothing to prevent escaping the lock screen
    }

    val user = currentUser ?: return

    LaunchedEffect(user.id, user.isActive) {
        if (!user.isActive) {
            viewModel.logout("Akun \"${user.name}\" telah dinonaktifkan oleh Admin dan tidak dapat membuka aplikasi.")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Icon lock
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Sesi Terkunci",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Text info
            Text(
                text = "Sesi Terkunci",
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Silakan masukkan PIN untuk ${user.name}",
                fontSize = 14.sp,
                color = Color.Gray,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Pin Dots
            PinDotsIndicator(pinLength = pinValue.length)

            Spacer(modifier = Modifier.height(48.dp))

            // Keypad
            PinKeypad(
                onDigit = { digit ->
                    if (pinValue.length < 4) {
                        pinValue += digit
                        if (pinValue.length == 4) {
                            if (!user.isActive) {
                                viewModel.logout("Akun \"${user.name}\" telah dinonaktifkan oleh Admin.")
                            } else {
                                val isMatch = if (user.salt.isEmpty()) {
                                    user.pin == pinValue
                                } else {
                                    PinHasher.hash(pinValue, user.salt) == user.pin
                                }
                                if (isMatch) {
                                    viewModel.unlockSession()
                                } else {
                                    Toast.makeText(context, "PIN salah!", Toast.LENGTH_SHORT).show()
                                    pinValue = ""
                                }
                            }
                        }
                    }
                },
                onBackspace = {
                    if (pinValue.isNotEmpty()) {
                        pinValue = pinValue.dropLast(1)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Logout button in case they want to switch accounts
            TextButton(
                onClick = { viewModel.logout() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(
                    text = "Keluar & Ganti Akun",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

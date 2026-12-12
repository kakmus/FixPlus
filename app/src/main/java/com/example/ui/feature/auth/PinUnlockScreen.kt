package com.example.ui.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.example.ui.theme.RadiusXLarge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppViewModel
import com.example.util.LoginAttemptGuard
import com.example.util.PinHasher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun PinUnlockScreen(viewModel: AppViewModel) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val lockReason by viewModel.pinLockReason.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Mencegah tombol back melewati verifikasi/kunci PIN
    BackHandler { }

    val user = currentUser ?: return
    val isSetupMode = !PinHasher.hasSixDigitPin(user.pin, user.salt)

    var pinValue by remember(user.id, isSetupMode) { mutableStateOf("") }
    var firstSetupPin by remember(user.id, isSetupMode) { mutableStateOf<String?>(null) }
    var errorMessage by remember(user.id, isSetupMode) { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var lockedSeconds by remember(user.id) {
        val key = user.username.trim().lowercase(Locale.ROOT)
        mutableIntStateOf(if (LoginAttemptGuard.isLocked(key)) LoginAttemptGuard.getRemainingLockSeconds(key) else 0)
    }

    LaunchedEffect(user.id, user.isActive) {
        if (!user.isActive && !AppViewModel.isOwnerEmail(user.username)) {
            viewModel.logout("Akun \"${user.name}\" telah dinonaktifkan oleh Admin dan tidak dapat membuka aplikasi.")
        }
    }

    LaunchedEffect(lockedSeconds) {
        if (lockedSeconds > 0) {
            delay(1000L)
            val key = user.username.trim().lowercase(Locale.ROOT)
            lockedSeconds = if (LoginAttemptGuard.isLocked(key)) {
                LoginAttemptGuard.getRemainingLockSeconds(key)
            } else {
                errorMessage = null
                0
            }
        }
    }

    val isConfirmStep = isSetupMode && firstSetupPin != null
    val iconVector = when {
        isSetupMode -> Icons.Rounded.Shield
        lockReason == AppViewModel.PinLockReason.POST_LOGIN -> Icons.Rounded.VerifiedUser
        else -> Icons.Rounded.Lock
    }
    val titleText = when {
        isConfirmStep -> "Konfirmasi PIN 6-Digit"
        isSetupMode -> "Buat PIN Keamanan 6-Digit"
        lockReason == AppViewModel.PinLockReason.POST_LOGIN -> "Verifikasi PIN 6-Digit"
        else -> "Layar Terkunci"
    }
    val subtitleText = when {
        isConfirmStep -> "Masukkan ulang 6 angka PIN yang baru saja Anda buat."
        isSetupMode -> "PIN 6 angka digunakan untuk verifikasi setelah masuk Gmail dan kunci otomatis 5 menit."
        lockReason == AppViewModel.PinLockReason.POST_LOGIN -> "Masukkan PIN 6 angka untuk melanjutkan masuk ke aplikasi."
        else -> "Tidak ada aktivitas selama 5 menit. Masukkan PIN 6 angka untuk membuka."
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(68.dp),
                shape = RadiusXLarge,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = titleText,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = titleText,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Surface(
                shape = RadiusXLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
            ) {
                Text(
                    text = user.username,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(26.dp))

            if (isSaving) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.6.dp)
            } else {
                PinDotsIndicator(
                    pinLength = pinValue.length,
                    maxLength = PinHasher.PIN_LENGTH,
                    isError = !errorMessage.isNullOrBlank()
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val statusText = when {
                lockedSeconds > 0 -> "Terlalu banyak percobaan salah. Coba lagi dalam ${lockedSeconds} detik."
                !errorMessage.isNullOrBlank() -> errorMessage!!
                else -> ""
            }
            Box(
                modifier = Modifier.height(36.dp),
                contentAlignment = Alignment.Center
            ) {
                if (statusText.isNotEmpty()) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("pin_error_text")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            PinKeypad(
                enabled = !isSaving && lockedSeconds == 0,
                onDigit = { digit ->
                    if (isSaving || lockedSeconds > 0 || pinValue.length >= PinHasher.PIN_LENGTH) return@PinKeypad
                    errorMessage = null
                    val nextPin = pinValue + digit
                    pinValue = nextPin
                    if (nextPin.length == PinHasher.PIN_LENGTH) {
                        if (isSetupMode) {
                            val initial = firstSetupPin
                            if (initial == null) {
                                firstSetupPin = nextPin
                                pinValue = ""
                            } else if (initial == nextPin) {
                                isSaving = true
                                scope.launch {
                                    val saved = viewModel.setupCurrentUserSixDigitPin(nextPin)
                                    isSaving = false
                                    if (!saved) {
                                        errorMessage = "Gagal menyimpan PIN. Silakan coba lagi."
                                        pinValue = ""
                                    }
                                }
                            } else {
                                errorMessage = "PIN konfirmasi tidak cocok. Coba lagi."
                                pinValue = ""
                            }
                        } else {
                            when (val result = viewModel.verifyCurrentUserPin(nextPin)) {
                                AppViewModel.PinVerifyResult.Success -> {
                                    pinValue = ""
                                    errorMessage = null
                                }
                                is AppViewModel.PinVerifyResult.WrongPin -> {
                                    errorMessage = "PIN salah. Sisa percobaan: ${result.attemptsLeft} kali."
                                    pinValue = ""
                                }
                                is AppViewModel.PinVerifyResult.LockedOut -> {
                                    lockedSeconds = result.remainingSeconds
                                    errorMessage = null
                                    pinValue = ""
                                }
                            }
                        }
                    }
                },
                onBackspace = {
                    if (pinValue.isNotEmpty()) {
                        pinValue = pinValue.dropLast(1)
                        errorMessage = null
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (isConfirmStep) {
                TextButton(
                    onClick = {
                        firstSetupPin = null
                        pinValue = ""
                        errorMessage = null
                    },
                    modifier = Modifier.testTag("btn_pin_restart_setup")
                ) {
                    Text("Ulangi Buat PIN", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }

            TextButton(
                onClick = { viewModel.logout() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("btn_pin_logout")
            ) {
                Text(
                    text = "Keluar & Ganti Akun",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.example.ui.MainLayout
import com.example.ui.AppViewModel
import com.example.ui.theme.MyApplicationTheme
import com.example.service.ReminderAlarmService
import com.example.util.ReminderNotificationContract

class MainActivity : ComponentActivity() {
  private val viewModel: AppViewModel by viewModels()
  private val pendingTabExtra = mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    com.example.util.configureAppCheck(this, intent)
    handleNotificationIntent(intent)
    enableEdgeToEdge()
    setContent {
      val isDark by viewModel.isDarkMode.collectAsState()
      val tabExtra by pendingTabExtra
      MyApplicationTheme(darkTheme = isDark) {
        MainLayout(
          viewModel = viewModel,
          requestedTabKey = tabExtra,
          onConsumeRequestedTab = { pendingTabExtra.value = null }
        )
      }
    }
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    com.example.util.configureAppCheck(this, intent)
    handleNotificationIntent(intent)
  }

  private fun handleNotificationIntent(intent: android.content.Intent?) {
    if (intent == null) return
    if (intent.getBooleanExtra(ReminderNotificationContract.EXTRA_DISMISS_ALARM, false)) {
      ReminderAlarmService.stopAlarm(this)
    }
    intent.getStringExtra(ReminderNotificationContract.EXTRA_OPEN_TAB)?.let {
      pendingTabExtra.value = it
    }
  }

  override fun onUserInteraction() {
    super.onUserInteraction()
    viewModel.userInteracted()
  }
}

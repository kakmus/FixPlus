package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActiveReminderAlarm(
    val noteId: Int,
    val title: String,
    val content: String,
    val category: String,
    val priority: String,
    val startedAt: Long,
    val maxDurationMs: Long = ReminderAlarmEngine.MAX_ALARM_DURATION_MS
)

object ReminderAlarmEngine {
    private const val TAG = "ReminderAlarmEngine"
    const val MAX_ALARM_DURATION_MS = 3 * 60 * 1000L // Maksimal 3 menit

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var timeoutJob: Job? = null
    private var onAutoTimeoutCallback: ((ActiveReminderAlarm) -> Unit)? = null

    private val _activeAlarm = MutableStateFlow<ActiveReminderAlarm?>(null)
    val activeAlarm: StateFlow<ActiveReminderAlarm?> = _activeAlarm.asStateFlow()

    fun startAlarm(
        context: Context,
        noteId: Int,
        title: String,
        content: String,
        category: String,
        priority: String,
        onTimeoutOrStop: (() -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        val alarm = ActiveReminderAlarm(
            noteId = noteId,
            title = title,
            content = content,
            category = category,
            priority = priority,
            startedAt = System.currentTimeMillis()
        )

        synchronized(lock) {
            stopHardwareLocked()
            _activeAlarm.value = alarm

            onAutoTimeoutCallback = { expired ->
                onTimeoutOrStop?.invoke()
                AppNotificationHelper.showTimedOutReminderSummary(
                    context = appCtx,
                    noteId = expired.noteId,
                    title = expired.title,
                    content = expired.content,
                    category = expired.category
                )
            }

            startLoopingSoundLocked(appCtx)
            startContinuousVibrationLocked(appCtx)

            timeoutJob?.cancel()
            timeoutJob = engineScope.launch {
                delay(MAX_ALARM_DURATION_MS)
                val expired = synchronized(lock) {
                    val current = _activeAlarm.value
                    stopHardwareLocked()
                    _activeAlarm.value = null
                    current
                }
                if (expired != null) {
                    Log.i(TAG, "Reminder alarm timed out after 3 minutes for noteId=${expired.noteId}")
                    onAutoTimeoutCallback?.invoke(expired)
                }
            }
        }
    }

    fun stopAlarm(context: Context? = null) {
        val previous = synchronized(lock) {
            val current = _activeAlarm.value
            timeoutJob?.cancel()
            timeoutJob = null
            stopHardwareLocked()
            _activeAlarm.value = null
            onAutoTimeoutCallback = null
            current
        }
        if (context != null && previous != null) {
            AppNotificationHelper.cancelReminderAlarmNotification(context.applicationContext, previous.noteId)
        }
    }

    private fun startLoopingSoundLocked(context: Context) {
        val candidateUris = listOfNotNull(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).distinct()

        for (uri in candidateUris) {
            if (tryStartMediaPlayer(context, uri)) {
                return
            }
        }
        Log.w(TAG, "No playable ringtone/alarm URI found on device; vibration-only active.")
    }

    private fun tryStartMediaPlayer(context: Context, uri: Uri): Boolean {
        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to play URI $uri", e)
            false
        }
    }

    private fun startContinuousVibrationLocked(context: Context) {
        val vib = resolveVibrator(context) ?: return
        if (!vib.hasVibrator()) return
        vibrator = vib

        val pattern = longArrayOf(0L, 700L, 350L, 700L, 550L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val effect = VibrationEffect.createWaveform(pattern, 0)
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, attrs)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(pattern, 0)
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, audioAttrs)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start continuous vibration", e)
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun stopHardwareLocked() {
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping MediaPlayer", e)
        } finally {
            mediaPlayer = null
        }

        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping Vibrator", e)
        } finally {
            vibrator = null
        }
    }
}

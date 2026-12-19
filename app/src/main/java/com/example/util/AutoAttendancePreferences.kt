package com.example.util

import android.content.Context
import android.content.SharedPreferences

object AutoAttendancePreferences {
    private const val PREFS_NAME = "auto_attendance_prefs"

    private const val KEY_ACTIVE_TECH_ID = "active_tech_id"
    private const val KEY_CONSENT_PREFIX = "consent_tech_"
    private const val KEY_ENABLED_PREFIX = "enabled_tech_"
    private const val KEY_LATE_RUNNING_DATE = "late_running_date_"
    private const val KEY_LATE_NOTIFIED_DATE = "late_notified_date_"
    private const val KEY_PULANG_STOPPED_DATE = "pulang_stopped_date_"
    private const val KEY_BREAK_TIMEOUT_NOTIFIED_DATE = "break_timeout_notified_date_"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setActiveTechnicianId(context: Context, technicianId: Int?) {
        prefs(context).edit().apply {
            if (technicianId == null || technicianId <= 0) {
                remove(KEY_ACTIVE_TECH_ID)
            } else {
                putInt(KEY_ACTIVE_TECH_ID, technicianId)
            }
        }.apply()
    }

    fun getActiveTechnicianId(context: Context): Int? {
        val id = prefs(context).getInt(KEY_ACTIVE_TECH_ID, -1)
        return id.takeIf { it > 0 }
    }

    fun hasConsent(context: Context, technicianId: Int): Boolean =
        technicianId > 0 && prefs(context).getBoolean("$KEY_CONSENT_PREFIX$technicianId", false)

    fun setConsentAndEnabled(context: Context, technicianId: Int, consented: Boolean, enabled: Boolean) {
        if (technicianId <= 0) return
        prefs(context).edit()
            .putBoolean("$KEY_CONSENT_PREFIX$technicianId", consented)
            .putBoolean("$KEY_ENABLED_PREFIX$technicianId", enabled)
            .apply()
    }

    fun isEnabledForTechnician(context: Context, technicianId: Int): Boolean =
        technicianId > 0 && prefs(context).getBoolean("$KEY_ENABLED_PREFIX$technicianId", false)

    fun setLateRunningDate(context: Context, technicianId: Int, dateKey: String?) {
        if (technicianId <= 0) return
        prefs(context).edit().apply {
            if (dateKey.isNullOrBlank()) remove("$KEY_LATE_RUNNING_DATE$technicianId")
            else putString("$KEY_LATE_RUNNING_DATE$technicianId", dateKey)
        }.apply()
    }

    fun isLateRunningToday(context: Context, technicianId: Int, todayKey: String): Boolean =
        technicianId > 0 && prefs(context).getString("$KEY_LATE_RUNNING_DATE$technicianId", null) == todayKey

    fun wasLateNotifiedToday(context: Context, technicianId: Int, todayKey: String): Boolean =
        technicianId > 0 && prefs(context).getString("$KEY_LATE_NOTIFIED_DATE$technicianId", null) == todayKey

    fun markLateNotifiedToday(context: Context, technicianId: Int, todayKey: String) {
        if (technicianId <= 0) return
        prefs(context).edit().putString("$KEY_LATE_NOTIFIED_DATE$technicianId", todayKey).apply()
    }

    fun isPulangStoppedToday(context: Context, technicianId: Int, todayKey: String): Boolean =
        technicianId > 0 && prefs(context).getString("$KEY_PULANG_STOPPED_DATE$technicianId", null) == todayKey

    fun markPulangStoppedToday(context: Context, technicianId: Int, todayKey: String) {
        if (technicianId <= 0) return
        prefs(context).edit().putString("$KEY_PULANG_STOPPED_DATE$technicianId", todayKey).apply()
    }

    fun wasBreakTimeoutNotifiedToday(context: Context, technicianId: Int, todayKey: String): Boolean =
        technicianId > 0 && prefs(context).getString("$KEY_BREAK_TIMEOUT_NOTIFIED_DATE$technicianId", null) == todayKey

    fun markBreakTimeoutNotifiedToday(context: Context, technicianId: Int, todayKey: String) {
        if (technicianId <= 0) return
        prefs(context).edit().putString("$KEY_BREAK_TIMEOUT_NOTIFIED_DATE$technicianId", todayKey).apply()
    }
}

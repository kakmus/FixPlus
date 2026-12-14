package com.example.data.telegram

import android.content.Context
import org.json.JSONObject

data class TelegramBotSettingsState(
    val botEnabled: Boolean = true,
    val notifyOnStatusChange: Boolean = true,
    val aiFallbackEnabled: Boolean = true,
    val operatingHours: String = DEFAULT_OPERATING_HOURS,
    val estimatedTurnaroundInfo: String = DEFAULT_TURNAROUND_INFO,
    val warrantyPolicy: String = DEFAULT_WARRANTY_POLICY,
    val mapsLink: String = "",
    val welcomeMessage: String = DEFAULT_WELCOME_MESSAGE
) {
    companion object {
        const val DEFAULT_OPERATING_HOURS =
            "Senin - Sabtu: 09.00 - 21.00 WIB\nMinggu & Tanggal Merah: 10.00 - 17.00 WIB"

        const val DEFAULT_TURNAROUND_INFO =
            "• Ganti LCD / Baterai / Konektor Cas: ± 1 - 3 jam (bisa ditunggu)\n" +
                "• Servis Software / Flashing / Unlock: ± 1 - 2 jam\n" +
                "• Servis IC / Mesin / Mati Total / Kena Air: 1 - 4 hari kerja (diagnosa dulu)"

        const val DEFAULT_WARRANTY_POLICY =
            "Garansi servis & sparepart berlaku 7 - 30 hari sesuai nota (tidak berlaku untuk kerusakan akibat jatuh, tertindih, atau terkena cairan)."

        const val DEFAULT_WELCOME_MESSAGE =
            "Selamat datang di Layanan Pelanggan otomatis kami! Saya siap membantu cek status servisan, estimasi biaya & waktu pengerjaan, jam buka, dan info garansi."
    }
}

object TelegramBotPreferences {
    private const val PREFS_NAME = "telegram_bot_prefs"
    private const val KEY_BOT_ENABLED = "bot_enabled"
    private const val KEY_NOTIFY_STATUS = "notify_on_status_change"
    private const val KEY_AI_FALLBACK = "ai_fallback_enabled"
    private const val KEY_LAST_OFFSET = "last_update_offset"
    private const val KEY_OPERATING_HOURS = "operating_hours"
    private const val KEY_TURNAROUND_INFO = "estimated_turnaround_info"
    private const val KEY_WARRANTY_POLICY = "warranty_policy"
    private const val KEY_MAPS_LINK = "maps_link"
    private const val KEY_WELCOME_MESSAGE = "welcome_message"
    private const val KEY_SUBSCRIPTIONS_JSON = "customer_chat_subscriptions_json"
    private const val KEY_TOKEN_FINGERPRINT = "token_fingerprint"
    private const val KEY_BOT_USERNAME = "cached_bot_username"
    private const val KEY_BOT_DISPLAY_NAME = "cached_bot_display_name"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureOffsetMatchesToken(context: Context, rawToken: String) {
        val fingerprint = rawToken.trim().trim('"', '\'').hashCode().toString()
        val p = prefs(context)
        val previous = p.getString(KEY_TOKEN_FINGERPRINT, null)
        if (previous != fingerprint) {
            p.edit()
                .putString(KEY_TOKEN_FINGERPRINT, fingerprint)
                .putLong(KEY_LAST_OFFSET, 0L)
                .remove(KEY_BOT_USERNAME)
                .remove(KEY_BOT_DISPLAY_NAME)
                .apply()
        }
    }

    fun getCachedBotUsername(context: Context): String? =
        prefs(context).getString(KEY_BOT_USERNAME, null)?.takeIf { it.isNotBlank() }

    fun getCachedBotDisplayName(context: Context): String? =
        prefs(context).getString(KEY_BOT_DISPLAY_NAME, null)?.takeIf { it.isNotBlank() }

    fun setCachedBotProfile(context: Context, username: String, displayName: String) {
        prefs(context).edit()
            .putString(KEY_BOT_USERNAME, username.trim())
            .putString(KEY_BOT_DISPLAY_NAME, displayName.trim())
            .apply()
    }

    fun load(context: Context): TelegramBotSettingsState {
        val p = prefs(context)
        return TelegramBotSettingsState(
            botEnabled = p.getBoolean(KEY_BOT_ENABLED, true),
            notifyOnStatusChange = p.getBoolean(KEY_NOTIFY_STATUS, true),
            aiFallbackEnabled = p.getBoolean(KEY_AI_FALLBACK, true),
            operatingHours = p.getString(
                KEY_OPERATING_HOURS,
                TelegramBotSettingsState.DEFAULT_OPERATING_HOURS
            ) ?: TelegramBotSettingsState.DEFAULT_OPERATING_HOURS,
            estimatedTurnaroundInfo = p.getString(
                KEY_TURNAROUND_INFO,
                TelegramBotSettingsState.DEFAULT_TURNAROUND_INFO
            ) ?: TelegramBotSettingsState.DEFAULT_TURNAROUND_INFO,
            warrantyPolicy = p.getString(
                KEY_WARRANTY_POLICY,
                TelegramBotSettingsState.DEFAULT_WARRANTY_POLICY
            ) ?: TelegramBotSettingsState.DEFAULT_WARRANTY_POLICY,
            mapsLink = p.getString(KEY_MAPS_LINK, "") ?: "",
            welcomeMessage = p.getString(
                KEY_WELCOME_MESSAGE,
                TelegramBotSettingsState.DEFAULT_WELCOME_MESSAGE
            ) ?: TelegramBotSettingsState.DEFAULT_WELCOME_MESSAGE
        )
    }

    fun save(context: Context, state: TelegramBotSettingsState) {
        prefs(context).edit()
            .putBoolean(KEY_BOT_ENABLED, state.botEnabled)
            .putBoolean(KEY_NOTIFY_STATUS, state.notifyOnStatusChange)
            .putBoolean(KEY_AI_FALLBACK, state.aiFallbackEnabled)
            .putString(KEY_OPERATING_HOURS, state.operatingHours.trim())
            .putString(KEY_TURNAROUND_INFO, state.estimatedTurnaroundInfo.trim())
            .putString(KEY_WARRANTY_POLICY, state.warrantyPolicy.trim())
            .putString(KEY_MAPS_LINK, state.mapsLink.trim())
            .putString(KEY_WELCOME_MESSAGE, state.welcomeMessage.trim())
            .apply()
    }

    fun isBotEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_BOT_ENABLED, true)

    fun setBotEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BOT_ENABLED, enabled).apply()
    }

    fun setNotifyOnStatusChange(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_NOTIFY_STATUS, enabled).apply()
    }

    fun setAiFallbackEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AI_FALLBACK, enabled).apply()
    }

    fun getLastOffset(context: Context): Long = prefs(context).getLong(KEY_LAST_OFFSET, 0L)

    fun setLastOffset(context: Context, offset: Long) {
        prefs(context).edit().putLong(KEY_LAST_OFFSET, offset).apply()
    }

    fun normalizePhoneDigits(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("62") && digits.length >= 9 -> "0" + digits.drop(2)
            digits.startsWith("8") && digits.length >= 9 -> "0$digits"
            else -> digits
        }
    }

    @Synchronized
    fun subscribeChatToRepair(
        context: Context,
        chatId: Long,
        repairId: Int,
        customerPhone: String
    ) {
        if (chatId == 0L) return
        val p = prefs(context)
        val raw = p.getString(KEY_SUBSCRIPTIONS_JSON, "{}") ?: "{}"
        val root = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        val now = System.currentTimeMillis()
        if (repairId > 0) {
            root.put(
                "repair:$repairId",
                JSONObject().apply {
                    put("chatId", chatId)
                    put("updatedAt", now)
                }
            )
        }
        val normPhone = normalizePhoneDigits(customerPhone)
        if (normPhone.length >= 8) {
            root.put(
                "phone:$normPhone",
                JSONObject().apply {
                    put("chatId", chatId)
                    put("updatedAt", now)
                }
            )
        }
        p.edit().putString(KEY_SUBSCRIPTIONS_JSON, root.toString()).apply()
    }

    @Synchronized
    fun findSubscribedChatIds(
        context: Context,
        repairId: Int,
        customerPhone: String
    ): List<Long> {
        val raw = prefs(context).getString(KEY_SUBSCRIPTIONS_JSON, "{}") ?: "{}"
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val ids = linkedSetOf<Long>()
        if (repairId > 0 && root.has("repair:$repairId")) {
            val id = extractChatId(root.opt("repair:$repairId"))
            if (id != 0L) ids.add(id)
        }
        val normPhone = normalizePhoneDigits(customerPhone)
        if (normPhone.length >= 8 && root.has("phone:$normPhone")) {
            val id = extractChatId(root.opt("phone:$normPhone"))
            if (id != 0L) ids.add(id)
        }
        return ids.toList()
    }

    @Synchronized
    fun getSubscriptionCount(context: Context): Int {
        val raw = prefs(context).getString(KEY_SUBSCRIPTIONS_JSON, "{}") ?: "{}"
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        return root.length()
    }

    @Synchronized
    fun pruneStaleSubscriptions(
        context: Context,
        activeRepairIds: Set<Int>,
        activeCustomerPhones: Set<String>,
        closedRepairRetentionMs: Long = 7L * 24 * 60 * 60 * 1000,
        stalePhoneRetentionMs: Long = 30L * 24 * 60 * 60 * 1000,
        removeAllClosedImmediately: Boolean = false
    ): Int {
        val p = prefs(context)
        val raw = p.getString(KEY_SUBSCRIPTIONS_JSON, "{}") ?: "{}"
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        if (root.length() == 0) return 0

        val now = System.currentTimeMillis()
        val keys = root.keys().asSequence().toList()
        var removedCount = 0
        var mutated = false

        for (key in keys) {
            val value = root.opt(key)
            val chatId = extractChatId(value)
            if (chatId == 0L) {
                root.remove(key)
                removedCount++
                mutated = true
                continue
            }

            val updatedAt = extractUpdatedAt(value)
            when {
                key.startsWith("repair:") -> {
                    val repairId = key.removePrefix("repair:").toIntOrNull()
                    val isStillActive = repairId != null && repairId in activeRepairIds
                    if (!isStillActive) {
                        val isExpired = removeAllClosedImmediately ||
                            (updatedAt > 0L && now - updatedAt >= closedRepairRetentionMs)
                        if (isExpired) {
                            root.remove(key)
                            removedCount++
                            mutated = true
                        } else if (updatedAt == 0L) {
                            // Stamp legacy entry so it ages out cleanly after retention period
                            root.put(
                                key,
                                JSONObject().apply {
                                    put("chatId", chatId)
                                    put("updatedAt", now)
                                }
                            )
                            mutated = true
                        }
                    }
                }
                key.startsWith("phone:") -> {
                    val phone = key.removePrefix("phone:")
                    val isStillActive = phone in activeCustomerPhones
                    if (!isStillActive) {
                        val isExpired = (removeAllClosedImmediately && updatedAt == 0L) ||
                            (updatedAt > 0L && now - updatedAt >= stalePhoneRetentionMs)
                        if (isExpired) {
                            root.remove(key)
                            removedCount++
                            mutated = true
                        } else if (updatedAt == 0L) {
                            root.put(
                                key,
                                JSONObject().apply {
                                    put("chatId", chatId)
                                    put("updatedAt", now)
                                }
                            )
                            mutated = true
                        }
                    }
                }
            }
        }

        if (mutated) {
            p.edit().putString(KEY_SUBSCRIPTIONS_JSON, root.toString()).apply()
        }
        return removedCount
    }

    private fun extractChatId(rawValue: Any?): Long {
        return when (rawValue) {
            is Number -> rawValue.toLong()
            is JSONObject -> rawValue.optLong("chatId", 0L)
            is String -> rawValue.toLongOrNull() ?: 0L
            else -> 0L
        }
    }

    private fun extractUpdatedAt(rawValue: Any?): Long {
        return when (rawValue) {
            is JSONObject -> rawValue.optLong("updatedAt", 0L)
            else -> 0L
        }
    }
}

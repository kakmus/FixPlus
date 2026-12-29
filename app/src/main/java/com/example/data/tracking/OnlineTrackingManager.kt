package com.example.data.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import android.util.Log
import com.example.data.RepairRecord
import com.example.data.backup.GitHubBackupManager
import com.example.data.telegram.TelegramBotPreferences
import com.example.domain.model.RepairStatus
import com.example.util.BarcodeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TrackingMode(val id: String, val label: String) {
    AUTO("AUTO", "Otomatis (Portal Web -> Telegram -> Kode)"),
    WEB_PORTAL("WEB_PORTAL", "Portal Web Online (GitHub Pages)"),
    TELEGRAM("TELEGRAM", "Bot Telegram Deep-Link"),
    CUSTOM_URL("CUSTOM_URL", "URL Website Kustom")
}

data class OnlineTrackingConfig(
    val webPortalEnabled: Boolean = false,
    val autoSyncOnChange: Boolean = true,
    val preferredMode: TrackingMode = TrackingMode.AUTO,
    val useBackupGitHubCreds: Boolean = false,
    val githubToken: String = "",
    val githubRepo: String = "",
    val githubBranch: String = "main",
    val docsFolder: String = "docs", // "docs" for main/docs GitHub Pages, or "" for root (gh-pages)
    val customUrlTemplate: String = "", // e.g. https://tracking.toko.id/?kode={kode}
    val lastSyncAt: Long = 0L,
    val lastSyncSummary: String? = null,
    val portalPublishedAt: Long = 0L,
    val pagesHtmlUrl: String = ""
) {
    fun normalizedBranch(): String = githubBranch.trim().ifBlank { "main" }

    fun normalizedFolder(): String = docsFolder.trim().trim('/')

    fun pagesApiPath(): String {
        val folder = normalizedFolder()
        return if (folder.equals("docs", ignoreCase = true)) "/docs" else "/"
    }

    fun resolvedCredentials(context: Context): Pair<String, String> {
        return if (useBackupGitHubCreds) {
            val backupCfg = GitHubBackupManager(context).loadConfig()
            val resolvedRepo = githubRepo.trim().ifBlank { backupCfg.repository.trim() }
            backupCfg.token.trim() to resolvedRepo
        } else {
            githubToken.trim() to githubRepo.trim()
        }
    }

    fun parsedOwnerAndRepo(context: Context): Pair<String, String>? {
        val (_, repoRaw) = resolvedCredentials(context)
        val cleaned = repoRaw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = cleaned.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) parts[0] to parts[1] else null
    }

    fun isWebPortalConfigured(context: Context): Boolean {
        val (token, _) = resolvedCredentials(context)
        return token.isNotBlank() && parsedOwnerAndRepo(context) != null
    }

    fun buildGitHubPagesBaseUrl(context: Context): String? {
        val (owner, repo) = parsedOwnerAndRepo(context) ?: return null
        val saved = pagesHtmlUrl.trim()
        if (saved.startsWith("https://") || saved.startsWith("http://")) {
            return if (saved.endsWith("/")) saved else "$saved/"
        }
        val ownerLower = owner.lowercase(Locale.ROOT)
        val repoLower = repo.lowercase(Locale.ROOT)
        val rootUrl = if (repoLower == "$ownerLower.github.io") {
            "https://$ownerLower.github.io/"
        } else {
            "https://$ownerLower.github.io/$repo/"
        }
        val folder = normalizedFolder()
        return if (folder.isNotEmpty() && !folder.equals("docs", ignoreCase = true)) {
            "$rootUrl$folder/"
        } else {
            rootUrl
        }
    }
}

data class ResolvedTrackingLink(
    val qrPayload: String,
    val displayUrl: String?,
    val serviceCode: String,
    val channelLabel: String,
    val isOnlineUrl: Boolean,
    val webPortalUrl: String? = null,
    val telegramUrl: String? = null,
    val customUrl: String? = null
) {
    fun displayLinkItems(): List<Pair<String, String>> {
        val items = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        fun addIfUnique(label: String, url: String?) {
            val clean = url?.trim()?.takeIf { it.isNotBlank() } ?: return
            if (seen.add(clean)) {
                items.add(label to clean)
            }
        }
        addIfUnique("Portal Web (GitHub)", webPortalUrl)
        addIfUnique("Website Tracking", customUrl)
        addIfUnique("Bot Telegram", telegramUrl)
        if (items.isEmpty() && !displayUrl.isNullOrBlank()) {
            addIfUnique(channelLabel, displayUrl)
        }
        return items
    }

    fun formattedLinksText(): String {
        val items = displayLinkItems()
        if (items.isEmpty()) return ""
        return if (items.size == 1) {
            items.first().second
        } else {
            items.joinToString("\n") { (label, url) -> "$label: $url" }
        }
    }
}

class OnlineTrackingManager(private val context: Context) {

    companion object {
        private const val TAG = "OnlineTrackingManager"
        private const val PREFS_NAME = "online_tracking_config"
        private const val KEY_WEB_ENABLED = "web_portal_enabled"
        private const val KEY_AUTO_SYNC = "auto_sync_on_change"
        private const val KEY_MODE = "preferred_tracking_mode"
        private const val KEY_USE_BACKUP_CREDS = "use_backup_github_creds"
        private const val KEY_TOKEN = "tracking_github_token"
        private const val KEY_REPO = "tracking_github_repo"
        private const val KEY_BRANCH = "tracking_github_branch"
        private const val KEY_FOLDER = "tracking_docs_folder"
        private const val KEY_CUSTOM_URL = "custom_url_template"
        private const val KEY_LAST_SYNC_AT = "tracking_last_sync_at"
        private const val KEY_LAST_SYNC_SUMMARY = "tracking_last_sync_summary"
        private const val KEY_PORTAL_PUBLISHED_AT = "tracking_portal_published_at"
        private const val KEY_PAGES_HTML_URL = "tracking_pages_html_url"
        private const val USER_AGENT = "FixPlus-OnlineTracking/1.0"
        private const val API_VERSION = "2022-11-28"
        const val CLOSED_TICKET_RETENTION_DAYS = 7L
        const val CLOSED_TICKET_RETENTION_MS = CLOSED_TICKET_RETENTION_DAYS * 24L * 60L * 60L * 1000L

        fun filterTicketsForTracking(
            repairs: List<RepairRecord>,
            nowMs: Long = System.currentTimeMillis()
        ): List<RepairRecord> {
            val cutoffMs = nowMs - CLOSED_TICKET_RETENTION_MS
            return repairs.filter { r ->
                val isClosed = r.status == RepairStatus.DIAMBIL || r.status == RepairStatus.DIBATALKAN
                !isClosed || r.updatedAt >= cutoffMs
            }
        }
    }

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadConfig(): OnlineTrackingConfig {
        val modeId = prefs.getString(KEY_MODE, TrackingMode.AUTO.id) ?: TrackingMode.AUTO.id
        val mode = TrackingMode.entries.firstOrNull { it.id == modeId } ?: TrackingMode.AUTO
        return OnlineTrackingConfig(
            webPortalEnabled = prefs.getBoolean(KEY_WEB_ENABLED, false),
            autoSyncOnChange = prefs.getBoolean(KEY_AUTO_SYNC, true),
            preferredMode = mode,
            useBackupGitHubCreds = prefs.getBoolean(KEY_USE_BACKUP_CREDS, false),
            githubToken = prefs.getString(KEY_TOKEN, "") ?: "",
            githubRepo = prefs.getString(KEY_REPO, "") ?: "",
            githubBranch = prefs.getString(KEY_BRANCH, "main") ?: "main",
            docsFolder = prefs.getString(KEY_FOLDER, "docs") ?: "docs",
            customUrlTemplate = prefs.getString(KEY_CUSTOM_URL, "") ?: "",
            lastSyncAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L),
            lastSyncSummary = prefs.getString(KEY_LAST_SYNC_SUMMARY, null),
            portalPublishedAt = prefs.getLong(KEY_PORTAL_PUBLISHED_AT, 0L),
            pagesHtmlUrl = prefs.getString(KEY_PAGES_HTML_URL, "") ?: ""
        )
    }

    fun saveConfig(config: OnlineTrackingConfig) {
        prefs.edit()
            .putBoolean(KEY_WEB_ENABLED, config.webPortalEnabled)
            .putBoolean(KEY_AUTO_SYNC, config.autoSyncOnChange)
            .putString(KEY_MODE, config.preferredMode.id)
            .putBoolean(KEY_USE_BACKUP_CREDS, config.useBackupGitHubCreds)
            .putString(KEY_TOKEN, config.githubToken.trim())
            .putString(KEY_REPO, config.githubRepo.trim())
            .putString(KEY_BRANCH, config.normalizedBranch())
            .putString(KEY_FOLDER, config.normalizedFolder())
            .putString(KEY_CUSTOM_URL, config.customUrlTemplate.trim())
            .putLong(KEY_LAST_SYNC_AT, config.lastSyncAt)
            .putString(KEY_LAST_SYNC_SUMMARY, config.lastSyncSummary)
            .putLong(KEY_PORTAL_PUBLISHED_AT, config.portalPublishedAt)
            .putString(KEY_PAGES_HTML_URL, config.pagesHtmlUrl.trim())
            .apply()
    }

    fun resolveTrackingLink(repair: RepairRecord): ResolvedTrackingLink {
        val cfg = loadConfig()
        val code = repair.serviceId
        val botUsername = TelegramBotPreferences.getCachedBotUsername(context)
        val hasDirectWebConfig = cfg.webPortalEnabled ||
            cfg.preferredMode == TrackingMode.WEB_PORTAL ||
            cfg.portalPublishedAt > 0L ||
            cfg.githubRepo.isNotBlank()
        val webBase = if (hasDirectWebConfig) {
            cfg.buildGitHubPagesBaseUrl(context)
        } else {
            null
        }
        val customUrl = buildCustomTrackingUrl(cfg.customUrlTemplate, code)
        val webUrl = webBase?.let { "${it}?kode=${URLEncoder.encode(code, "UTF-8")}" }
        val telegramUrl = botUsername?.let { "https://t.me/$it?start=${URLEncoder.encode(code, "UTF-8")}" }

        return when (cfg.preferredMode) {
            TrackingMode.CUSTOM_URL -> {
                if (customUrl != null) {
                    ResolvedTrackingLink(
                        qrPayload = customUrl,
                        displayUrl = customUrl,
                        serviceCode = code,
                        channelLabel = "Website Kustom",
                        isOnlineUrl = true,
                        webPortalUrl = webUrl,
                        telegramUrl = telegramUrl,
                        customUrl = customUrl
                    )
                } else {
                    fallbackAuto(code, webUrl, telegramUrl, customUrl)
                }
            }
            TrackingMode.WEB_PORTAL -> {
                if (webUrl != null) {
                    ResolvedTrackingLink(
                        qrPayload = webUrl,
                        displayUrl = webUrl,
                        serviceCode = code,
                        channelLabel = "Portal Web Online",
                        isOnlineUrl = true,
                        webPortalUrl = webUrl,
                        telegramUrl = telegramUrl,
                        customUrl = customUrl
                    )
                } else {
                    fallbackAuto(code, null, telegramUrl, customUrl)
                }
            }
            TrackingMode.TELEGRAM -> {
                if (telegramUrl != null) {
                    ResolvedTrackingLink(
                        qrPayload = telegramUrl,
                        displayUrl = telegramUrl,
                        serviceCode = code,
                        channelLabel = "Bot Telegram",
                        isOnlineUrl = true,
                        webPortalUrl = webUrl,
                        telegramUrl = telegramUrl,
                        customUrl = customUrl
                    )
                } else {
                    fallbackAuto(code, webUrl, null, customUrl)
                }
            }
            TrackingMode.AUTO -> fallbackAuto(code, webUrl, telegramUrl, customUrl)
        }
    }

    private fun fallbackAuto(
        code: String,
        webUrl: String?,
        telegramUrl: String?,
        customUrl: String?
    ): ResolvedTrackingLink {
        return when {
            customUrl != null -> ResolvedTrackingLink(
                qrPayload = customUrl,
                displayUrl = customUrl,
                serviceCode = code,
                channelLabel = "Website Kustom",
                isOnlineUrl = true,
                webPortalUrl = webUrl,
                telegramUrl = telegramUrl,
                customUrl = customUrl
            )
            webUrl != null -> ResolvedTrackingLink(
                qrPayload = webUrl,
                displayUrl = webUrl,
                serviceCode = code,
                channelLabel = "Portal Web Online",
                isOnlineUrl = true,
                webPortalUrl = webUrl,
                telegramUrl = telegramUrl,
                customUrl = null
            )
            telegramUrl != null -> ResolvedTrackingLink(
                qrPayload = telegramUrl,
                displayUrl = telegramUrl,
                serviceCode = code,
                channelLabel = "Bot Telegram",
                isOnlineUrl = true,
                webPortalUrl = webUrl,
                telegramUrl = telegramUrl,
                customUrl = customUrl
            )
            else -> ResolvedTrackingLink(
                qrPayload = code,
                displayUrl = null,
                serviceCode = code,
                channelLabel = "Kode Tiket Lokal",
                isOnlineUrl = false,
                webPortalUrl = null,
                telegramUrl = null,
                customUrl = null
            )
        }
    }

    private fun buildCustomTrackingUrl(template: String, serviceCode: String): String? {
        val trimmed = template.trim()
        if (trimmed.isBlank()) return null
        val encoded = URLEncoder.encode(serviceCode, "UTF-8")
        return when {
            trimmed.contains("{kode}", ignoreCase = true) -> trimmed.replace("{kode}", encoded, ignoreCase = true)
            trimmed.contains("{code}", ignoreCase = true) -> trimmed.replace("{code}", encoded, ignoreCase = true)
            trimmed.contains("?") -> "${trimmed.trimEnd('&')}&kode=$encoded"
            else -> "${trimmed.trimEnd('/')}/?kode=$encoded"
        }
    }

    fun buildTicketsJson(
        repairs: List<RepairRecord>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val shopPrefs = context.getSharedPreferences("shop_settings", Context.MODE_PRIVATE)
        val botState = TelegramBotPreferences.load(context)
        val botUsername = TelegramBotPreferences.getCachedBotUsername(context) ?: ""

        val shopObj = JSONObject().apply {
            put("name", shopPrefs.getString("shop_name", "FixPlus POS & Service") ?: "FixPlus POS & Service")
            put("address", shopPrefs.getString("shop_address", "Jl. Teknobi No. 99, Jakarta") ?: "Jl. Teknobi No. 99, Jakarta")
            put("phone", normalizeWaPhone(shopPrefs.getString("shop_phone", "081234567890") ?: "081234567890"))
            put("phoneDisplay", shopPrefs.getString("shop_phone", "081234567890") ?: "081234567890")
            put("operatingHours", botState.operatingHours)
            put("warrantyPolicy", botState.warrantyPolicy)
            put("telegramBot", botUsername)
            put("generatedAt", nowMs)
        }

        val ticketsArr = JSONArray()
        filterTicketsForTracking(repairs, nowMs).sortedByDescending { it.updatedAt }.forEach { r ->
            val partsArr = JSONArray()
            var partsTotal = 0.0
            try {
                val rawArr = JSONArray(r.usedPartsJson)
                for (i in 0 until rawArr.length()) {
                    val obj = rawArr.getJSONObject(i)
                    val sellPrice = obj.optDouble("sellPrice", 0.0)
                    val qty = obj.optInt("qty", 1)
                    partsTotal += (sellPrice * qty)
                    partsArr.put(
                        JSONObject().apply {
                            put("name", obj.optString("name", "Sparepart").removeSuffix(" (Toko Lain)").trim())
                            put("qty", qty)
                            put("sellPrice", sellPrice)
                        }
                    )
                }
            } catch (_: Exception) {
            }

            val finalTotal = if (r.totalPrice > 0.0) r.totalPrice else (r.serviceFee + partsTotal)
            val phoneDigits = r.customerPhone.filter { it.isDigit() }
            val phoneLast4 = if (phoneDigits.length >= 4) phoneDigits.takeLast(4) else ""

            ticketsArr.put(
                JSONObject().apply {
                    put("serviceId", r.serviceId)
                    put("id", r.id)
                    put("status", r.status.name)
                    put("statusLabel", r.status.label)
                    put("statusStep", stepIndexForStatus(r.status))
                    put("isTerminal", r.status.isFinal)
                    put("isFailure", r.status == RepairStatus.DIBATALKAN || r.status == RepairStatus.TIDAK_BISA)
                    put("deviceModel", r.deviceModel)
                    put("damageDescription", r.damageDescription)
                    put("customerMasked", maskName(r.customerName))
                    put("phoneLast4", phoneLast4)
                    put("technicianName", r.technicianName ?: "Tim Teknisi")
                    put("serviceFee", r.serviceFee)
                    put("partsTotal", partsTotal)
                    put("totalPrice", finalTotal)
                    put("estimatedCost", r.estimatedCost ?: 0.0)
                    put("downPayment", r.downPayment ?: 0.0)
                    put("estimatedCompletionTime", r.estimatedCompletionTime)
                    put("warrantyDays", r.warrantyDays)
                    put("parts", partsArr)
                    put("createdAt", r.createdAt)
                    put("updatedAt", r.updatedAt)
                    put("completedAt", r.completedAt ?: 0L)
                }
            )
        }

        val root = JSONObject().apply {
            put("version", 1)
            put("shop", shopObj)
            put("tickets", ticketsArr)
        }
        return root.toString(2)
    }

    data class PortalDiagnosticResult(
        val isLiveOk: Boolean,
        val portalUrl: String?,
        val summary: String,
        val details: String
    )

    suspend fun publishPortalAndData(
        repairs: List<RepairRecord>,
        includePortalHtml: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cfg = loadConfig()
            val (token, _) = cfg.resolvedCredentials(context)
            if (token.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Token GitHub (PAT) untuk Portal Tracking belum diisi."))
            }
            val (rawOwner, rawRepo) = cfg.parsedOwnerAndRepo(context)
                ?: return@withContext Result.failure(IllegalArgumentException("Format repository GitHub harus 'owner/nama-repo'."))

            // 1. Verifikasi repo & visibilitas (Public vs Private) + nama kanonis
            val repoMeta = fetchRepoMetadata(rawOwner, rawRepo, token)
            if (repoMeta.isFailure) {
                return@withContext Result.failure(repoMeta.exceptionOrNull()!!)
            }
            val meta = repoMeta.getOrNull()!!
            val owner = meta.owner
            val repo = meta.repo
            if (meta.isPrivate) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Repository '$owner/$repo' bersifat PRIVATE sehingga link web akan Error 404. " +
                            "Ubah repository menjadi PUBLIC di GitHub Settings atau buat repository baru yang Public khusus Portal Tracking."
                    )
                )
            }

            // 2. Cek apakah GitHub Pages sudah aktif dan samakan folder/branch jika perlu
            var branch = cfg.normalizedBranch()
            var folder = cfg.normalizedFolder()
            val existingPages = getGitHubPagesInfo(owner, repo, token)
            if (existingPages != null && cfg.portalPublishedAt == 0L && !existingPages.branch.isNullOrBlank()) {
                // Jika repo sudah punya Pages aktif sebelum terbit pertama, ikuti konfigurasinya bila belum diubah
                branch = existingPages.branch
                folder = if (existingPages.path == "/docs") "docs" else ""
            } else if (existingPages == null && cfg.portalPublishedAt == 0L && branch == "main" && meta.defaultBranch.isNotBlank() && meta.defaultBranch != "main") {
                // Repo baru dengan default branch selain 'main' (mis. 'master')
                branch = meta.defaultBranch
            }
            val pagesPath = if (folder.equals("docs", ignoreCase = true)) "/docs" else "/"
            val jsonPath = if (folder.isEmpty()) "tickets.json" else "$folder/tickets.json"
            val htmlPath = if (folder.isEmpty()) "index.html" else "$folder/index.html"

            val encodedHtmlPath = htmlPath.split("/").filter { it.isNotBlank() }.joinToString("/") { encodeSegment(it) }
            val shouldUploadHtml = if (includePortalHtml) {
                true
            } else {
                fetchExistingFileSha(
                    "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents/$encodedHtmlPath",
                    branch,
                    token
                ).getOrNull() == null
            }

            if (shouldUploadHtml) {
                val htmlContent = buildPortalHtml().toByteArray(Charsets.UTF_8)
                val htmlRes = uploadRepoFile(
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    filePath = htmlPath,
                    token = token,
                    contentBytes = htmlContent,
                    commitMessage = "Update portal web tracking servis FixPlus"
                )
                if (htmlRes.isFailure) {
                    return@withContext Result.failure(htmlRes.exceptionOrNull()!!)
                }
                val noJekyllPath = if (folder.isEmpty()) ".nojekyll" else "$folder/.nojekyll"
                uploadRepoFile(
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    filePath = noJekyllPath,
                    token = token,
                    contentBytes = "\n".toByteArray(Charsets.UTF_8),
                    commitMessage = "Ensure GitHub Pages static serving"
                )
            }

            val now = System.currentTimeMillis()
            val trackedRepairs = filterTicketsForTracking(repairs, now)
            val jsonBytes = buildTicketsJson(trackedRepairs, nowMs = now).toByteArray(Charsets.UTF_8)
            val jsonRes = uploadRepoFile(
                owner = owner,
                repo = repo,
                branch = branch,
                filePath = jsonPath,
                token = token,
                contentBytes = jsonBytes,
                commitMessage = "Sync status tracking servis (${trackedRepairs.size} tiket)"
            )
            if (jsonRes.isFailure) {
                return@withContext Result.failure(jsonRes.exceptionOrNull()!!)
            }

            // 3. Aktifkan / perbarui konfigurasi GitHub Pages via API bila diizinkan token
            val pagesEnsure = if (shouldUploadHtml || existingPages == null) {
                ensureGitHubPagesEnabled(owner, repo, branch, pagesPath, token)
            } else {
                PagesEnsureOutcome(
                    htmlUrl = existingPages.htmlUrl,
                    pagesActive = true,
                    warningMessage = null
                )
            }

            val baseUrl = pagesEnsure.htmlUrl
                ?.trimEnd('/')
                ?.plus("/")
                ?: cfg.copy(githubRepo = "$owner/$repo", docsFolder = folder, pagesHtmlUrl = "").buildGitHubPagesBaseUrl(context)

            val httpStatus = if (baseUrl != null) checkPublicUrlHttpCode("${baseUrl}index.html") else -1
            val summary = when {
                !pagesEnsure.pagesActive && pagesEnsure.warningMessage != null ->
                    "File terunggah (${trackedRepairs.size} tiket) • Perlu aktifkan GitHub Pages"
                httpStatus in 200..299 ->
                    "Portal Web Aktif & Online (${trackedRepairs.size} tiket)"
                else ->
                    "File terunggah (${trackedRepairs.size} tiket) • Menunggu build GitHub Pages (30-60 dtk)"
            }

            prefs.edit()
                .putString(KEY_BRANCH, branch)
                .putString(KEY_FOLDER, folder)
                .putLong(KEY_LAST_SYNC_AT, now)
                .putString(KEY_LAST_SYNC_SUMMARY, summary)
                .apply {
                    if (cfg.githubRepo.isNotBlank()) {
                        putString(KEY_REPO, "$owner/$repo")
                    }
                    if (!pagesEnsure.htmlUrl.isNullOrBlank()) {
                        putString(KEY_PAGES_HTML_URL, pagesEnsure.htmlUrl)
                    }
                    if (shouldUploadHtml) {
                        putLong(KEY_PORTAL_PUBLISHED_AT, now)
                        putBoolean(KEY_WEB_ENABLED, true)
                    }
                }
                .apply()

            if (!pagesEnsure.pagesActive && pagesEnsure.warningMessage != null) {
                Result.failure(IllegalStateException(pagesEnsure.warningMessage))
            } else {
                Result.success(summary)
            }
        } catch (e: UnknownHostException) {
            Result.failure(Exception("Offline: Tidak dapat menghubungi GitHub untuk sinkronisasi tracking."))
        } catch (e: Exception) {
            Log.e(TAG, "publishPortalAndData failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Gagal mempublikasikan tracking online."))
        }
    }

    suspend fun diagnoseWebPortal(): PortalDiagnosticResult = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        val (token, _) = cfg.resolvedCredentials(context)
        val parsed = cfg.parsedOwnerAndRepo(context)
        if (token.isBlank() || parsed == null) {
            return@withContext PortalDiagnosticResult(
                isLiveOk = false,
                portalUrl = null,
                summary = "Konfigurasi Belum Lengkap",
                details = "Isi Repository Publik (owner/nama-repo) dan GitHub Token (PAT), lalu klik 'Terbitkan Portal & Sync Sekarang'."
            )
        }
        val (rawOwner, rawRepo) = parsed
        val metaRes = fetchRepoMetadata(rawOwner, rawRepo, token)
        if (metaRes.isFailure) {
            return@withContext PortalDiagnosticResult(
                isLiveOk = false,
                portalUrl = null,
                summary = "Gagal Mengakses Repository",
                details = metaRes.exceptionOrNull()?.localizedMessage ?: "Periksa nama repository dan token."
            )
        }
        val meta = metaRes.getOrNull()!!
        if (meta.isPrivate) {
            return@withContext PortalDiagnosticResult(
                isLiveOk = false,
                portalUrl = null,
                summary = "Penyebab 404: Repository Masih Private",
                details = "Repository '${meta.owner}/${meta.repo}' berstatus PRIVATE. Akun GitHub gratis mengembalikan 404 untuk GitHub Pages di repo Private. Ubah ke PUBLIC di GitHub Settings > Danger Zone > Change visibility."
            )
        }

        val branch = cfg.normalizedBranch()
        val folder = cfg.normalizedFolder()
        val pagesPath = cfg.pagesApiPath()
        val htmlPath = if (folder.isEmpty()) "index.html" else "$folder/index.html"
        val htmlExists = fetchExistingFileSha(
            "https://api.github.com/repos/${encodeSegment(meta.owner)}/${encodeSegment(meta.repo)}/contents/${htmlPath.split("/").filter { it.isNotBlank() }.joinToString("/") { encodeSegment(it) }}",
            branch,
            token
        ).getOrNull() != null

        if (!htmlExists) {
            return@withContext PortalDiagnosticResult(
                isLiveOk = false,
                portalUrl = cfg.buildGitHubPagesBaseUrl(context),
                summary = "Penyebab 404: File index.html Belum Diunggah",
                details = "File '$htmlPath' belum ditemukan di branch '$branch'. Klik tombol 'Terbitkan Portal & Sync Sekarang' terlebih dahulu."
            )
        }

        val ensure = ensureGitHubPagesEnabled(meta.owner, meta.repo, branch, pagesPath, token)
        val liveBase = ensure.htmlUrl?.trimEnd('/')?.plus("/")
            ?: cfg.copy(githubRepo = "${meta.owner}/${meta.repo}", pagesHtmlUrl = "").buildGitHubPagesBaseUrl(context)

        if (!ensure.htmlUrl.isNullOrBlank()) {
            prefs.edit().putString(KEY_PAGES_HTML_URL, ensure.htmlUrl).apply()
        }

        if (!ensure.pagesActive) {
            return@withContext PortalDiagnosticResult(
                isLiveOk = false,
                portalUrl = liveBase,
                summary = "Penyebab 404: GitHub Pages Belum Aktif",
                details = ensure.warningMessage ?: "Buka GitHub.com > ${meta.owner}/${meta.repo} > Settings > Pages > Source: Deploy from a branch ($branch / $pagesPath) > Save."
            )
        }

        val indexCode = if (liveBase != null) checkPublicUrlHttpCode("${liveBase}index.html") else -1
        val jsonCode = if (liveBase != null) checkPublicUrlHttpCode("${liveBase}tickets.json") else -1

        return@withContext if (indexCode in 200..299 && jsonCode in 200..299) {
            PortalDiagnosticResult(
                isLiveOk = true,
                portalUrl = liveBase,
                summary = "Portal Web Online & Aktif (HTTP 200 OK)",
                details = "Halaman web & data tiket (tickets.json) dapat diakses publik tanpa 404 di: $liveBase"
            )
        } else {
            PortalDiagnosticResult(
                isLiveOk = false,
                portalUrl = liveBase,
                summary = "GitHub Pages Aktif — Masih Proses Build (HTTP $indexCode)",
                details = "GitHub Pages sudah dikonfigurasi pada branch '$branch' folder '$pagesPath'. Jika baru diterbitkan/diaktifkan, GitHub membutuhkan 30-90 detik untuk membuild halaman. Coba cek lagi sebentar lagi."
            )
        }
    }

    internal data class RepoMeta(val owner: String, val repo: String, val isPrivate: Boolean, val defaultBranch: String)
    internal data class GitHubPagesInfo(val htmlUrl: String?, val status: String?, val branch: String?, val path: String?)
    internal data class PagesEnsureOutcome(val htmlUrl: String?, val pagesActive: Boolean, val warningMessage: String?)

    internal fun fetchRepoMetadata(owner: String, repo: String, token: String): Result<RepoMeta> {
        val url = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}"
        val (code, body) = executeRequest("GET", url, token)
        if (code !in 200..299) {
            return Result.failure(Exception(mapHttpError(code, body, owner, repo)))
        }
        val json = JSONObject(body)
        val canonOwner = json.optJSONObject("owner")?.optString("login")?.ifBlank { owner } ?: owner
        val canonRepo = json.optString("name", repo).ifBlank { repo }
        val isPrivate = json.optBoolean("private", false)
        val defBranch = json.optString("default_branch", "main").ifBlank { "main" }
        return Result.success(RepoMeta(canonOwner, canonRepo, isPrivate, defBranch))
    }

    internal fun getGitHubPagesInfo(owner: String, repo: String, token: String): GitHubPagesInfo? {
        val url = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/pages"
        val (code, body) = executeRequest("GET", url, token)
        if (code !in 200..299) return null
        return runCatching {
            val json = JSONObject(body)
            val src = json.optJSONObject("source")
            GitHubPagesInfo(
                htmlUrl = json.optString("html_url").takeIf { it.isNotBlank() },
                status = json.optString("status").takeIf { it.isNotBlank() },
                branch = src?.optString("branch")?.takeIf { it.isNotBlank() },
                path = src?.optString("path")?.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    internal fun ensureGitHubPagesEnabled(
        owner: String,
        repo: String,
        branch: String,
        pagesPath: String,
        token: String
    ): PagesEnsureOutcome {
        val pagesUrl = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/pages"
        val existing = getGitHubPagesInfo(owner, repo, token)
        val sourcePayload = JSONObject().apply {
            put(
                "source",
                JSONObject().apply {
                    put("branch", branch)
                    put("path", pagesPath)
                }
            )
        }.toString()

        if (existing != null) {
            if (existing.branch == branch && existing.path == pagesPath) {
                return PagesEnsureOutcome(existing.htmlUrl, true, null)
            }
            val (putCode, _) = executeRequest("PUT", pagesUrl, token, sourcePayload)
            val updated = if (putCode in 200..299) getGitHubPagesInfo(owner, repo, token) else existing
            return PagesEnsureOutcome(updated?.htmlUrl ?: existing.htmlUrl, true, null)
        }

        val (postCode, postBody) = executeRequest("POST", pagesUrl, token, sourcePayload)
        if (postCode in 200..299 || postCode == 409) {
            val htmlUrl = runCatching { JSONObject(postBody).optString("html_url").takeIf { it.isNotBlank() } }.getOrNull()
                ?: getGitHubPagesInfo(owner, repo, token)?.htmlUrl
            return PagesEnsureOutcome(htmlUrl, true, null)
        }

        val apiMsg = runCatching { JSONObject(postBody).optString("message", "") }.getOrDefault("")
        val guideFolder = if (pagesPath == "/docs") "/docs" else "/ (root)"
        val warnMsg = when {
            postCode == 403 || postCode == 404 ->
                "File sudah diunggah ke branch '$branch' ($guideFolder), namun GitHub Pages belum aktif dan Token tidak memiliki izin Pages/Administration (HTTP $postCode). " +
                    "Aktifkan manual 1x di GitHub.com > $owner/$repo > Settings > Pages > Source: 'Deploy from a branch' ($branch / $guideFolder) > Save."
            postCode == 422 ->
                "Gagal mengaktifkan GitHub Pages (HTTP 422: $apiMsg). Pastikan repository Public & folder '$guideFolder' ada di branch '$branch'."
            else ->
                "File terunggah, namun aktivasi GitHub Pages otomatis gagal (HTTP $postCode: $apiMsg). Aktifkan manual di GitHub Settings > Pages."
        }
        return PagesEnsureOutcome(null, false, warnMsg)
    }

    internal fun checkPublicUrlHttpCode(urlString: String): Int {
        return try {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            conn.disconnect()
            code
        } catch (_: Exception) {
            -1
        }
    }

    internal fun uploadRepoFile(
        owner: String,
        repo: String,
        branch: String,
        filePath: String,
        token: String,
        contentBytes: ByteArray,
        commitMessage: String
    ): Result<String> {
        val encodedPath = filePath.split("/").filter { it.isNotBlank() }
            .joinToString("/") { encodeSegment(it) }
        val baseUrl = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents/$encodedPath"
        val base64 = Base64.encodeToString(contentBytes, Base64.NO_WRAP)

        val shaResult = fetchExistingFileSha(baseUrl, branch, token)
        if (shaResult.isFailure) {
            return Result.failure(shaResult.exceptionOrNull()!!)
        }
        var existingSha = shaResult.getOrNull()

        var (code, respBody) = putContent(baseUrl, token, branch, true, commitMessage, base64, existingSha)
        if (code == 409) {
            val refreshedSha = fetchExistingFileSha(baseUrl, branch, token).getOrNull()
            if (refreshedSha != existingSha) {
                existingSha = refreshedSha
                val retry = putContent(baseUrl, token, branch, true, commitMessage, base64, existingSha)
                code = retry.first
                respBody = retry.second
            }
        }
        if ((code == 404 || code == 422) && (
                respBody.contains("Branch", ignoreCase = true) ||
                    respBody.contains("Reference", ignoreCase = true) ||
                    respBody.contains("empty", ignoreCase = true)
                )
        ) {
            val retry = putContent(baseUrl, token, branch, false, commitMessage, base64, null)
            code = retry.first
            respBody = retry.second
        }

        if (code !in 200..299) {
            return Result.failure(Exception(mapHttpError(code, respBody, owner, repo)))
        }
        val sha = runCatching { JSONObject(respBody).optJSONObject("commit")?.optString("sha")?.take(7) }.getOrNull() ?: "ok"
        return Result.success(sha)
    }

    internal fun fetchExistingFileSha(baseUrl: String, branch: String, token: String): Result<String?> {
        val (code, body) = executeRequest("GET", "$baseUrl?ref=${encodeSegment(branch)}", token)
        return when (code) {
            200 -> Result.success(JSONObject(body).optString("sha").takeIf { it.isNotBlank() })
            404 -> Result.success(null)
            else -> Result.failure(Exception(mapHttpError(code, body, "", "")))
        }
    }

    internal fun putContent(
        url: String,
        token: String,
        branch: String,
        includeBranch: Boolean,
        message: String,
        base64Content: String,
        sha: String?
    ): Pair<Int, String> {
        val payload = JSONObject().apply {
            put("message", message)
            put("content", base64Content)
            if (includeBranch) put("branch", branch)
            if (!sha.isNullOrBlank()) put("sha", sha)
        }
        return executeRequest("PUT", url, token, payload.toString())
    }

    private fun executeRequest(
        method: String,
        urlString: String,
        token: String,
        jsonBody: String? = null
    ): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", API_VERSION)
            setRequestProperty("User-Agent", USER_AGENT)
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        if (jsonBody != null) {
            conn.outputStream.use { os ->
                os.write(jsonBody.toByteArray(Charsets.UTF_8))
                os.flush()
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = readStream(stream)
        conn.disconnect()
        return code to body
    }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    internal fun encodeSegment(segment: String): String {
        return URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }

    private fun mapHttpError(code: Int, body: String, owner: String, repo: String): String {
        val apiMessage = runCatching { JSONObject(body).optString("message", "") }.getOrDefault("")
        return when (code) {
            401 -> "Token GitHub tidak valid / kedaluwarsa (HTTP 401)."
            403 -> "Akses ditolak GitHub (HTTP 403). Pastikan izin token 'Contents: Read & Write'. Detail: $apiMessage"
            404 -> "Repository '$owner/$repo' atau branch tidak ditemukan (HTTP 404)."
            409 -> "Konflik versi file di GitHub (HTTP 409). Silakan ulangi sinkronisasi."
            else -> "GitHub HTTP $code: ${apiMessage.ifBlank { body.take(120) }}"
        }
    }

    private fun maskName(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty() || name.equals("Umum", ignoreCase = true)) return "Pelanggan Umum"
        return parts.joinToString(" ") { part ->
            if (part.length <= 2) part else part.take(2) + "*".repeat((part.length - 2).coerceAtMost(4))
        }
    }

    private fun normalizeWaPhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("0") -> "62" + digits.drop(1)
            digits.startsWith("8") -> "62$digits"
            else -> digits
        }
    }

    private fun stepIndexForStatus(status: RepairStatus): Int = when (status) {
        RepairStatus.ANTRI -> 0
        RepairStatus.DIAGNOSA -> 1
        RepairStatus.KONFIRMASI -> 2
        RepairStatus.DISETUJUI, RepairStatus.DIKERJAKAN, RepairStatus.MENUNGGU_SPAREPART -> 3
        RepairStatus.SELESAI -> 4
        RepairStatus.DIAMBIL -> 5
        RepairStatus.DIBATALKAN, RepairStatus.TIDAK_BISA -> -1
    }

    /**
     * Generates a clean, shareable PNG digital tracking card with QR Code and 1D Barcode.
     */
    fun generateTrackingCardBitmap(repair: RepairRecord): Bitmap {
        val shopPrefs = context.getSharedPreferences("shop_settings", Context.MODE_PRIVATE)
        val shopName = shopPrefs.getString("shop_name", "FixPlus POS & Service") ?: "FixPlus POS & Service"
        val shopPhone = shopPrefs.getString("shop_phone", "081234567890") ?: "081234567890"
        val linkInfo = resolveTrackingLink(repair)
        val qrBitmap = BarcodeGenerator.generateQrBitmap(linkInfo.qrPayload, sizePx = 320)
        val barcodeBitmap = BarcodeGenerator.generateCode128Bitmap(repair.serviceId, widthPx = 480, heightPx = 100, showLabel = true)

        val linkItems = linkInfo.displayLinkItems()
        val extraHeight = (linkItems.size - 1).coerceAtLeast(0) * 30
        val width = 640
        val height = 900 + extraHeight
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#F4F7F5"))

        val cardPaint = Paint().apply {
            color = Color.WHITE
            isAntiAlias = true
        }
        val cardRect = RectF(28f, 28f, width - 28f, height - 28f)
        canvas.drawRoundRect(cardRect, 28f, 28f, cardPaint)

        val headerPaint = Paint().apply {
            color = Color.parseColor("#1B5E20")
            isAntiAlias = true
        }
        canvas.drawRoundRect(RectF(28f, 28f, width - 28f, 152f), 28f, 28f, headerPaint)
        canvas.drawRect(28f, 118f, width - 28f, 152f, headerPaint)

        val titlePaint = Paint().apply {
            color = Color.WHITE
            isAntiAlias = true
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subHeaderPaint = Paint().apply {
            color = Color.parseColor("#DCFCE7")
            isAntiAlias = true
            textSize = 17f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(shopName.uppercase(Locale.ROOT), width / 2f, 82f, titlePaint)
        canvas.drawText("KARTU TRACKING SERVIS ONLINE • WA: $shopPhone", width / 2f, 120f, subHeaderPaint)

        val labelPaint = Paint().apply {
            color = Color.parseColor("#64748B")
            isAntiAlias = true
            textSize = 16f
        }
        val valuePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            isAntiAlias = true
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val accentPaint = Paint().apply {
            color = Color.parseColor("#1B5E20")
            isAntiAlias = true
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        var y = 195f
        val leftX = 60f
        canvas.drawText("Kode Servis", leftX, y, labelPaint)
        canvas.drawText(repair.serviceId, leftX, y + 26f, valuePaint)

        val statusRightPaint = Paint().apply {
            color = Color.parseColor("#1B5E20")
            isAntiAlias = true
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("Status: ${repair.status.label}", width - 60f, y + 26f, statusRightPaint)

        y += 68f
        canvas.drawText("Perangkat & Keluhan", leftX, y, labelPaint)
        canvas.drawText(repair.deviceModel.take(34), leftX, y + 26f, valuePaint)
        val dmgPaint = Paint().apply {
            color = Color.parseColor("#334155")
            isAntiAlias = true
            textSize = 17f
        }
        canvas.drawText(repair.damageDescription.take(44), leftX, y + 52f, dmgPaint)

        y += 82f
        val qrLeft = (width - qrBitmap.width) / 2f
        canvas.drawBitmap(qrBitmap, qrLeft, y, null)
        y += qrBitmap.height + 24f

        val scanTitlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            isAntiAlias = true
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val scanDesc = if (linkInfo.isOnlineUrl) {
            "Scan QR di atas dengan kamera HP untuk cek status online"
        } else {
            "Scan QR atau tunjukkan kode tiket saat pengecekan / pengambilan"
        }
        canvas.drawText(scanDesc, width / 2f, y, scanTitlePaint)
        y += 24f

        val bcLeft = (width - barcodeBitmap.width) / 2f
        canvas.drawBitmap(barcodeBitmap, bcLeft, y, null)
        y += barcodeBitmap.height + 24f

        val urlPaint = Paint().apply {
            color = Color.parseColor("#2563EB")
            isAntiAlias = true
            textSize = 13f
            textAlign = Paint.Align.CENTER
        }
        linkItems.forEach { (label, url) ->
            val shortLabel = when {
                label.contains("GitHub", ignoreCase = true) -> "Web"
                label.contains("Telegram", ignoreCase = true) -> "Telegram"
                else -> "Link"
            }
            val fullLine = "$shortLabel: $url"
            val displayShort = if (fullLine.length > 62) fullLine.take(59) + "..." else fullLine
            canvas.drawText(displayShort, width / 2f, y, urlPaint)
            y += 22f
        }

        val nf = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        val priceText = if (repair.totalPrice > 0) {
            "Total Biaya: ${nf.format(repair.totalPrice).replace("Rp", "Rp ").replace(",00", "")}"
        } else if (repair.estimatedCost != null && repair.estimatedCost > 0) {
            "Estimasi: ${nf.format(repair.estimatedCost).replace("Rp", "Rp ").replace(",00", "")}"
        } else {
            "Simpan kartu ini sebagai bukti tanda terima servis"
        }
        canvas.drawText(priceText, width / 2f, y + 10f, accentPaint)

        return bitmap
    }

    private fun buildPortalHtml(): String = """
<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Tracking Servis Online</title>
  <style>
    :root {
      --bg: #f3f7f4;
      --card: #ffffff;
      --text: #0f172a;
      --muted: #64748b;
      --primary: #1b5e20;
      --primary-soft: #dcfce7;
      --border: #e2e8f0;
      --warn-bg: #fef3c7;
      --warn-fg: #92400e;
      --err-bg: #fee2e2;
      --err-fg: #991b1b;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: var(--bg);
      color: var(--text);
      padding: 16px;
    }
    .container { max-width: 560px; margin: 0 auto; }
    .hero {
      background: linear-gradient(135deg, #1b5e20, #2e7d32);
      color: #fff;
      border-radius: 20px;
      padding: 20px;
      margin-bottom: 14px;
      box-shadow: 0 10px 24px rgba(27, 94, 32, 0.18);
    }
    .hero h1 { margin: 0 0 4px 0; font-size: 20px; }
    .hero p { margin: 0; font-size: 13px; opacity: .92; }
    .card {
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 18px;
      padding: 16px;
      margin-bottom: 14px;
      box-shadow: 0 4px 12px rgba(15, 23, 42, .04);
    }
    .search-row { display: flex; gap: 8px; }
    .search-row input {
      flex: 1; padding: 12px 14px; border-radius: 12px;
      border: 1px solid #cbd5e1; font-size: 14px; outline: none;
    }
    .search-row input:focus { border-color: var(--primary); }
    .btn {
      background: var(--primary); color: #fff; border: none;
      border-radius: 12px; padding: 12px 16px; font-weight: 700;
      font-size: 14px; cursor: pointer; text-decoration: none;
      display: inline-flex; align-items: center; justify-content: center; gap: 6px;
    }
    .btn-outline {
      background: #fff; color: var(--primary); border: 1.5px solid var(--primary);
    }
    .btn-wa { background: #16a34a; }
    .badge {
      display: inline-block; padding: 6px 12px; border-radius: 999px;
      font-weight: 700; font-size: 12px; background: var(--primary-soft); color: var(--primary);
    }
    .badge-err { background: var(--err-bg); color: var(--err-fg); }
    .badge-warn { background: var(--warn-bg); color: var(--warn-fg); }
    .row {
      display: flex; justify-content: space-between; gap: 12px;
      padding: 7px 0; border-bottom: 1px dashed #e2e8f0; font-size: 13px;
    }
    .row:last-child { border-bottom: none; }
    .label { color: var(--muted); }
    .val { font-weight: 700; text-align: right; }
    .steps { display: flex; flex-direction: column; gap: 10px; margin-top: 10px; }
    .step { display: flex; align-items: center; gap: 10px; font-size: 13px; color: var(--muted); }
    .dot {
      width: 22px; height: 22px; border-radius: 999px; display: flex;
      align-items: center; justify-content: center; font-size: 12px; font-weight: 700;
      background: #e2e8f0; color: #64748b; flex-shrink: 0;
    }
    .step.done { color: var(--text); font-weight: 600; }
    .step.done .dot { background: var(--primary); color: #fff; }
    .step.active { color: var(--primary); font-weight: 700; }
    .step.active .dot { background: #16a34a; color: #fff; box-shadow: 0 0 0 4px #dcfce7; }
    .actions { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 12px; }
    .actions .btn { flex: 1; min-width: 140px; font-size: 13px; padding: 10px 12px; }
    .muted-note { font-size: 12px; color: var(--muted); margin-top: 8px; line-height: 1.5; }
  </style>
</head>
<body>
  <div class="container">
    <div class="hero">
      <h1 id="shopName">Tracking Servis Online</h1>
      <p id="shopMeta">Memuat informasi bengkel...</p>
    </div>

    <div class="card">
      <div class="search-row">
        <input id="codeInput" type="text" placeholder="Masukkan Kode Tiket (misal: SRV-173...)" />
        <button class="btn" onclick="lookupTicket()">Cek</button>
      </div>
      <div class="muted-note">Scan QR / Barcode pada nota servis atau masukkan kode tiket Anda untuk melihat progres perbaikan terbaru.</div>
    </div>

    <div id="resultArea"></div>
  </div>

  <script>
    const STEPS = ["Unit Diterima (Antri)", "Diagnosa Teknisi", "Konfirmasi Biaya", "Sedang Dikerjakan", "Selesai Diperbaiki", "Sudah Diambil"];
    let db = null;

    function fmtRp(n) {
      if (!n || n <= 0) return "Menunggu diagnosa";
      return "Rp " + Math.round(n).toLocaleString("id-ID");
    }

    function fmtDate(ms) {
      if (!ms) return "-";
      return new Date(ms).toLocaleString("id-ID", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" });
    }

    async function loadData() {
      const resArea = document.getElementById("resultArea");
      try {
        const res = await fetch("./tickets.json?t=" + Date.now(), { cache: "no-store" });
        if (!res.ok) throw new Error("Data tracking belum dipublikasikan.");
        db = await res.json();
        const shop = db.shop || {};
        document.getElementById("shopName").textContent = shop.name || "Tracking Servis Online";
        document.getElementById("shopMeta").textContent = [shop.address, shop.phoneDisplay ? "WA: " + shop.phoneDisplay : ""].filter(Boolean).join(" • ");

        const params = new URLSearchParams(window.location.search);
        const q = (params.get("kode") || params.get("code") || "").trim();
        if (q) {
          document.getElementById("codeInput").value = q;
          renderTicketLookup(q);
        } else {
          resArea.innerHTML = '<div class="card"><p style="margin:0;font-size:13px;color:#475569;">Silakan masukkan kode servis (contoh: <b>SRV-173...</b>) atau scan QR Code di struk tanda terima Anda.</p></div>';
        }
      } catch (err) {
        resArea.innerHTML = '<div class="card"><span class="badge badge-err">Gagal Memuat</span><p class="muted-note">' + (err.message || "Periksa koneksi internet Anda.") + '</p></div>';
      }
    }

    function lookupTicket() {
      const q = document.getElementById("codeInput").value.trim();
      const url = new URL(window.location.href);
      if (q) url.searchParams.set("kode", q);
      else url.searchParams.delete("kode");
      window.history.replaceState({}, "", url);
      renderTicketLookup(q);
    }

    function renderTicketLookup(query) {
      const resArea = document.getElementById("resultArea");
      if (!db || !query) return;
      const clean = query.toLowerCase().replace(/^#/, "");
      const t = (db.tickets || []).find(item =>
        (item.serviceId && item.serviceId.toLowerCase() === clean) ||
        String(item.id) === clean
      );
      if (!t) {
        resArea.innerHTML = '<div class="card"><span class="badge badge-warn">Tiket Tidak Ditemukan</span><p class="muted-note">Kode tiket <b>' + escapeHtml(query) + '</b> belum ditemukan atau belum disinkronkan oleh toko. Hubungi admin toko jika baru saja mendaftar.</p></div>';
        return;
      }

      const shop = db.shop || {};
      const badgeClass = t.isFailure ? "badge-err" : (t.status === "KONFIRMASI" ? "badge-warn" : "");
      const activeStep = t.statusStep;
      const stepsHtml = t.isFailure
        ? '<p class="muted-note" style="color:#991b1b;font-weight:700;">Status Akhir: ' + escapeHtml(t.statusLabel) + '</p>'
        : '<div class="steps">' + STEPS.map((label, idx) => {
            const cls = idx < activeStep ? "done" : (idx === activeStep ? "active" : "");
            const mark = idx <= activeStep ? "✓" : (idx + 1);
            return '<div class="step ' + cls + '"><div class="dot">' + mark + '</div><div>' + label + '</div></div>';
          }).join("") + '</div>';

      const displayTotal = t.totalPrice > 0 ? t.totalPrice : t.estimatedCost;
      const remaining = Math.max(0, (displayTotal || 0) - (t.downPayment || 0));
      const waText = encodeURIComponent("Halo " + (shop.name || "") + ", saya ingin menanyakan update servis kode " + t.serviceId + " (" + t.deviceModel + ").");
      const waBtn = shop.phone ? '<a class="btn btn-wa" target="_blank" href="https://wa.me/' + shop.phone + '?text=' + waText + '">Chat WhatsApp Toko</a>' : '';
      const tgBtn = shop.telegramBot ? '<a class="btn btn-outline" target="_blank" href="https://t.me/' + shop.telegramBot + '?start=' + encodeURIComponent(t.serviceId) + '">Pantau via Telegram Bot</a>' : '';

      resArea.innerHTML =
        '<div class="card">' +
          '<div style="display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:10px;">' +
            '<div>' +
              '<div style="font-size:11px;color:#64748b;">KODE TIKET SERVIS</div>' +
              '<div style="font-size:18px;font-weight:800;color:#1b5e20;">' + escapeHtml(t.serviceId) + '</div>' +
            '</div>' +
            '<span class="badge ' + badgeClass + '">' + escapeHtml(t.statusLabel) + '</span>' +
          '</div>' +
          '<div class="row"><span class="label">Perangkat</span><span class="val">' + escapeHtml(t.deviceModel) + '</span></div>' +
          '<div class="row"><span class="label">Pelanggan</span><span class="val">' + escapeHtml(t.customerMasked) + '</span></div>' +
          '<div class="row"><span class="label">Keluhan</span><span class="val">' + escapeHtml(t.damageDescription) + '</span></div>' +
          '<div class="row"><span class="label">Teknisi</span><span class="val">' + escapeHtml(t.technicianName || "Tim Teknisi") + '</span></div>' +
          '<div class="row"><span class="label">Estimasi / Total Biaya</span><span class="val">' + fmtRp(displayTotal) + '</span></div>' +
          (t.downPayment > 0 ? '<div class="row"><span class="label">Uang Muka (DP)</span><span class="val">' + fmtRp(t.downPayment) + '</span></div>' : '') +
          (displayTotal > 0 ? '<div class="row"><span class="label">Sisa Pembayaran</span><span class="val">' + fmtRp(remaining) + '</span></div>' : '') +
          (t.estimatedCompletionTime ? '<div class="row"><span class="label">Estimasi Selesai</span><span class="val">' + escapeHtml(t.estimatedCompletionTime) + '</span></div>' : '') +
          (t.warrantyDays > 0 ? '<div class="row"><span class="label">Garansi</span><span class="val">' + t.warrantyDays + ' Hari</span></div>' : '') +
          '<div class="row"><span class="label">Update Terakhir</span><span class="val">' + fmtDate(t.updatedAt) + '</span></div>' +
        '</div>' +
        '<div class="card">' +
          '<div style="font-weight:700;font-size:14px;">Progres Pengerjaan</div>' +
          stepsHtml +
          '<div class="actions">' +
            '<button class="btn btn-outline" onclick="loadData()">Refresh Status</button>' +
            waBtn +
            tgBtn +
          '</div>' +
        '</div>';
    }

    function escapeHtml(s) {
      return String(s || "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
    }

    document.getElementById("codeInput").addEventListener("keydown", e => {
      if (e.key === "Enter") lookupTicket();
    });
    loadData();
  </script>
</body>
</html>
    """.trimIndent()
}

package com.example.data.tracking

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.CashDrawerMovement
import com.example.data.CashDrawerSession
import com.example.data.PaymentStatus
import com.example.data.RepairRecord
import com.example.data.SparePart
import com.example.data.Technician
import com.example.data.Transaction
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.data.calculateEffectiveCashReceived
import com.example.data.calculateReceiptBreakdown
import com.example.data.parseReceiptItems
import com.example.data.parseUsedParts
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollMode
import com.example.domain.model.RepairStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.TreeMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class ReportPublishStatus(
    val lastPublishedAt: Long = 0L,
    val lastSummary: String? = null,
    val lastReportUrl: String? = null
)

class ReportPublisher(
    private val context: Context,
    private val onlineTrackingManager: OnlineTrackingManager = OnlineTrackingManager(context)
) {
    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadPassword(): String = prefs.getString(KEY_REPORT_PASSWORD, "") ?: ""

    fun savePassword(password: String) {
        prefs.edit()
            .putString(KEY_REPORT_PASSWORD, password)
            .apply()
    }

    fun loadLastStatus(): ReportPublishStatus {
        return ReportPublishStatus(
            lastPublishedAt = prefs.getLong(KEY_LAST_PUBLISHED_AT, 0L),
            lastSummary = prefs.getString(KEY_LAST_PUBLISHED_SUMMARY, null),
            lastReportUrl = prefs.getString(KEY_LAST_PUBLISHED_URL, null)
        )
    }

    fun buildReportUrl(): String? {
        val base = onlineTrackingManager.loadConfig().buildGitHubPagesBaseUrl(context) ?: return null
        return "${base}laporan.html"
    }

    suspend fun publishReport(
        password: String,
        transactions: List<Transaction>,
        repairs: List<RepairRecord>,
        spareParts: List<SparePart>,
        weeklyPayrolls: List<WeeklyPayrollRecord> = emptyList(),
        technicians: List<Technician> = emptyList(),
        users: List<User> = emptyList(),
        cashDrawerMovements: List<CashDrawerMovement> = emptyList(),
        cashDrawerSessions: List<CashDrawerSession> = emptyList()
    ): Result<ReportPublishStatus> = withContext(Dispatchers.IO) {
        try {
            if (password.isBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Password laporan web tidak boleh kosong.")
                )
            }
            if (password.length < MIN_PASSWORD_LENGTH) {
                return@withContext Result.failure(
                    IllegalArgumentException("Password laporan minimal $MIN_PASSWORD_LENGTH karakter.")
                )
            }

            val cfg = onlineTrackingManager.loadConfig()
            val (token, _) = cfg.resolvedCredentials(context)
            if (token.isBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Token GitHub (PAT) belum diatur pada Pengaturan Tracking Online / Backup.")
                )
            }
            val (rawOwner, rawRepo) = cfg.parsedOwnerAndRepo(context)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Repository GitHub belum diatur atau formatnya bukan 'owner/nama-repo'.")
                )

            val repoMeta = onlineTrackingManager.fetchRepoMetadata(rawOwner, rawRepo, token)
            if (repoMeta.isFailure) {
                return@withContext Result.failure(repoMeta.exceptionOrNull()!!)
            }
            val meta = repoMeta.getOrNull()!!
            if (meta.isPrivate) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Repository '${meta.owner}/${meta.repo}' bersifat PRIVATE sehingga GitHub Pages tidak dapat diakses. Ubah ke PUBLIC atau gunakan repo khusus Portal/Laporan."
                    )
                )
            }

            var branch = cfg.normalizedBranch()
            var folder = cfg.normalizedFolder()
            val existingPages = onlineTrackingManager.getGitHubPagesInfo(meta.owner, meta.repo, token)
            if (existingPages != null && cfg.portalPublishedAt == 0L && !existingPages.branch.isNullOrBlank()) {
                branch = existingPages.branch
                folder = if (existingPages.path == "/docs") "docs" else ""
            } else if (
                existingPages == null &&
                cfg.portalPublishedAt == 0L &&
                branch == "main" &&
                meta.defaultBranch.isNotBlank() &&
                meta.defaultBranch != "main"
            ) {
                branch = meta.defaultBranch
            }

            val shopPrefs = context.applicationContext.getSharedPreferences("shop_settings", Context.MODE_PRIVATE)
            val storeName = shopPrefs.getString("shop_name", "FixPlus POS & Service")
                ?.takeIf { it.isNotBlank() } ?: "FixPlus POS & Service"

            val payloadJson = buildAggregatedPayloadJson(
                storeName = storeName,
                transactions = transactions,
                repairs = repairs,
                spareParts = spareParts,
                weeklyPayrolls = weeklyPayrolls,
                technicians = technicians,
                users = users,
                cashDrawerMovements = cashDrawerMovements,
                cashDrawerSessions = cashDrawerSessions,
                timeZone = TimeZone.getTimeZone("Asia/Jakarta")
            )
            val encryptedJson = encryptPayload(
                plaintextJson = payloadJson,
                password = password,
                iterations = KDF_ITERATIONS
            )

            val jsonPath = if (folder.isEmpty()) REPORT_JSON_FILE else "$folder/$REPORT_JSON_FILE"
            val htmlPath = if (folder.isEmpty()) REPORT_HTML_FILE else "$folder/$REPORT_HTML_FILE"

            val htmlBytes = buildReportHtml().toByteArray(Charsets.UTF_8)
            val htmlRes = onlineTrackingManager.uploadRepoFile(
                owner = meta.owner,
                repo = meta.repo,
                branch = branch,
                filePath = htmlPath,
                token = token,
                contentBytes = htmlBytes,
                commitMessage = "Update halaman laporan web"
            )
            if (htmlRes.isFailure) {
                return@withContext Result.failure(htmlRes.exceptionOrNull()!!)
            }

            val daysCount = runCatching { JSONObject(payloadJson).optJSONArray("days")?.length() ?: 0 }.getOrDefault(0)
            val jsonRes = onlineTrackingManager.uploadRepoFile(
                owner = meta.owner,
                repo = meta.repo,
                branch = branch,
                filePath = jsonPath,
                token = token,
                contentBytes = encryptedJson.toByteArray(Charsets.UTF_8),
                commitMessage = "Update laporan web terenkripsi ($daysCount hari)"
            )
            if (jsonRes.isFailure) {
                return@withContext Result.failure(jsonRes.exceptionOrNull()!!)
            }

            val pagesPath = if (folder.equals("docs", ignoreCase = true)) "/docs" else "/"
            val pagesOutcome = if (existingPages == null) {
                onlineTrackingManager.ensureGitHubPagesEnabled(meta.owner, meta.repo, branch, pagesPath, token)
            } else {
                OnlineTrackingManager.PagesEnsureOutcome(
                    htmlUrl = existingPages.htmlUrl,
                    pagesActive = true,
                    warningMessage = null
                )
            }

            val baseUrl = pagesOutcome.htmlUrl
                ?.trimEnd('/')
                ?.plus("/")
                ?: cfg.copy(githubRepo = "${meta.owner}/${meta.repo}", docsFolder = folder, pagesHtmlUrl = "")
                    .buildGitHubPagesBaseUrl(context)
            val reportUrl = baseUrl?.let { "${it}$REPORT_HTML_FILE" }
            val htmlHttpCode = if (reportUrl != null) {
                onlineTrackingManager.checkPublicUrlHttpCode(reportUrl)
            } else {
                -1
            }

            val now = System.currentTimeMillis()
            val summary = when {
                !pagesOutcome.pagesActive && pagesOutcome.warningMessage != null ->
                    "Laporan terenkripsi terunggah ($daysCount hari) • Perlu aktifkan GitHub Pages"
                htmlHttpCode in 200..299 ->
                    "Laporan Web Terenkripsi Online ($daysCount hari)"
                else ->
                    "Laporan terenkripsi terunggah ($daysCount hari)"
            }

            savePassword(password)
            prefs.edit()
                .putLong(KEY_LAST_PUBLISHED_AT, now)
                .putString(KEY_LAST_PUBLISHED_SUMMARY, summary)
                .putString(KEY_LAST_PUBLISHED_URL, reportUrl)
                .apply()

            val status = ReportPublishStatus(
                lastPublishedAt = now,
                lastSummary = summary,
                lastReportUrl = reportUrl
            )
            if (!pagesOutcome.pagesActive && pagesOutcome.warningMessage != null) {
                Result.failure(IllegalStateException(pagesOutcome.warningMessage))
            } else {
                Result.success(status)
            }
        } catch (e: UnknownHostException) {
            Result.failure(Exception("Offline: Tidak dapat terhubung ke internet / GitHub."))
        } catch (e: SocketTimeoutException) {
            Result.failure(Exception("Koneksi ke GitHub timeout. Silakan coba lagi."))
        } catch (e: IOException) {
            Result.failure(Exception("Gangguan jaringan saat mengunggah laporan: ${e.localizedMessage ?: "I/O error"}"))
        } catch (e: Exception) {
            Log.e(TAG, "publishReport failed: ${e.javaClass.simpleName}")
            Result.failure(Exception(e.localizedMessage ?: "Gagal menerbitkan laporan web terenkripsi."))
        }
    }

    companion object {
        private const val TAG = "ReportPublisher"
        private const val PREFS_NAME = "report_publisher_config"
        private const val KEY_REPORT_PASSWORD = "report_web_password"
        private const val KEY_LAST_PUBLISHED_AT = "report_last_published_at"
        private const val KEY_LAST_PUBLISHED_SUMMARY = "report_last_published_summary"
        private const val KEY_LAST_PUBLISHED_URL = "report_last_published_url"

        const val PAYLOAD_VERSION = 1
        const val MIN_PASSWORD_LENGTH = 10
        const val MAX_DAYS = 400
        const val DEAD_STOCK_WINDOW_DAYS = 90L
        const val KDF_ALGORITHM = "PBKDF2"
        const val MIN_KDF_ITERATIONS = 200_000
        const val KDF_ITERATIONS = 210_000
        const val SALT_BYTES = 16
        const val IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val KEY_BITS = 256
        const val REPORT_JSON_FILE = "laporan.json"
        const val REPORT_HTML_FILE = "laporan.html"
        const val REPORT_ACCENT_COLOR = "#006D32"
        const val REPORT_LOCK_ERROR_MESSAGE = "Password salah atau data rusak"

        fun buildReportHtml(): String = buildString {
            append(REPORT_HTML_HEAD_BODY)
            append(REPORT_HTML_SCRIPT_CORE)
            append(REPORT_HTML_SCRIPT_RENDER)
            append(REPORT_HTML_SCRIPT_SERVIS)
        }

        val REPORT_HTML_TEMPLATE: String
            get() = buildReportHtml()

        private const val REPORT_HTML_HEAD_BODY: String = """<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <meta name="robots" content="noindex, nofollow, noarchive, nosnippet" />
  <meta name="googlebot" content="noindex, nofollow" />
  <meta name="color-scheme" content="light dark" />
  <title>Laporan Web Terenkripsi</title>
  <style>
    :root {
      --accent: $REPORT_ACCENT_COLOR;
      --accent-hover: #005426;
      --accent-text: $REPORT_ACCENT_COLOR;
      --accent-soft: #dcfce7;
      --bg: #f3f7f4;
      --surface: #ffffff;
      --surface-alt: #f8fafc;
      --text: #0f172a;
      --muted: #64748b;
      --border: #e2e8f0;
      --pos: #006D32;
      --pos-bg: #dcfce7;
      --neg: #b91c1c;
      --neg-bg: #fee2e2;
      --warn: #b45309;
      --warn-bg: #fef3c7;
      --profit: #2563eb;
      --profit-soft: #eff6ff;
      --shadow: 0 4px 16px rgba(15, 23, 42, 0.06);
      --radius-lg: 16px;
      --radius-md: 12px;
      --radius-sm: 8px;
    }
    @media (prefers-color-scheme: dark) {
      :root {
        --accent: $REPORT_ACCENT_COLOR;
        --accent-hover: #00873e;
        --accent-text: #6ee79c;
        --accent-soft: rgba(0, 109, 50, 0.28);
        --bg: #0b110d;
        --surface: #131c16;
        --surface-alt: #1a261e;
        --text: #edf5ef;
        --muted: #9eb0a3;
        --border: #26362c;
        --pos: #6ee79c;
        --pos-bg: rgba(0, 109, 50, 0.28);
        --neg: #fca5a5;
        --neg-bg: rgba(185, 28, 28, 0.28);
        --warn: #fcd34d;
        --warn-bg: rgba(180, 83, 9, 0.28);
        --profit: #60a5fa;
        --profit-soft: rgba(37, 99, 235, 0.22);
        --shadow: 0 6px 20px rgba(0, 0, 0, 0.35);
      }
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
      background: var(--bg);
      color: var(--text);
      line-height: 1.45;
      -webkit-font-smoothing: antialiased;
    }
    .hidden { display: none !important; }
    .container {
      max-width: 1080px;
      margin: 0 auto;
      padding: 16px;
    }
    .lock-wrap {
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 20px 16px;
    }
    .lock-card {
      width: 100%;
      max-width: 420px;
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-lg);
      padding: 24px;
      box-shadow: var(--shadow);
    }
    .lock-badge {
      width: 48px;
      height: 48px;
      border-radius: 14px;
      background: var(--accent-soft);
      color: var(--accent-text);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      margin-bottom: 14px;
    }
    .lock-title {
      margin: 0 0 6px 0;
      font-size: 20px;
      font-weight: 800;
    }
    .lock-desc {
      margin: 0 0 18px 0;
      font-size: 13px;
      color: var(--muted);
    }
    .field-group {
      margin-bottom: 14px;
    }
    .field-label {
      display: block;
      font-size: 12px;
      font-weight: 700;
      color: var(--muted);
      margin-bottom: 6px;
    }
    .pwd-row {
      display: flex;
      gap: 8px;
      align-items: stretch;
    }
    input[type="password"],
    input[type="text"],
    input[type="date"] {
      width: 100%;
      min-height: 44px;
      padding: 10px 12px;
      border-radius: var(--radius-md);
      border: 1px solid var(--border);
      background: var(--surface-alt);
      color: var(--text);
      font-size: 14px;
      outline: none;
    }
    input:focus {
      border-color: var(--accent-text);
      box-shadow: 0 0 0 3px var(--accent-soft);
    }
    .btn {
      min-height: 44px;
      padding: 10px 16px;
      border-radius: var(--radius-md);
      border: 1px solid transparent;
      font-size: 14px;
      font-weight: 700;
      cursor: pointer;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 8px;
      transition: background 0.15s ease, opacity 0.15s ease;
    }
    .btn:disabled {
      opacity: 0.6;
      cursor: not-allowed;
    }
    .btn-primary {
      background: var(--accent);
      color: #ffffff;
      width: 100%;
    }
    .btn-primary:hover:not(:disabled) {
      background: var(--accent-hover);
    }
    .btn-outline {
      background: var(--surface);
      color: var(--text);
      border-color: var(--border);
    }
    .btn-outline:hover:not(:disabled) {
      border-color: var(--accent-text);
      color: var(--accent-text);
    }
    .btn-toggle {
      min-width: 44px;
      padding: 0 12px;
      flex-shrink: 0;
    }
    .error-box {
      margin-top: 12px;
      padding: 10px 12px;
      border-radius: var(--radius-md);
      background: var(--neg-bg);
      color: var(--neg);
      font-size: 13px;
      font-weight: 600;
      border: 1px solid currentColor;
    }
    .topbar {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-lg);
      padding: 16px;
      margin-bottom: 14px;
      box-shadow: var(--shadow);
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
    }
    .store-name {
      margin: 0;
      font-size: 20px;
      font-weight: 800;
    }
    .meta-row {
      margin-top: 4px;
      font-size: 12px;
      color: var(--muted);
      display: flex;
      flex-wrap: wrap;
      gap: 8px 14px;
    }
    .topbar-actions {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
    }
    .card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-lg);
      padding: 16px;
      margin-bottom: 14px;
      box-shadow: var(--shadow);
    }
    .card-title {
      margin: 0 0 12px 0;
      font-size: 15px;
      font-weight: 800;
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
    }
    .muted-note {
      font-size: 12px;
      color: var(--muted);
      font-weight: 500;
    }
    .filter-bar {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .chip-btn {
      min-height: 38px;
      padding: 7px 14px;
      border-radius: 999px;
      border: 1px solid var(--border);
      background: var(--surface-alt);
      color: var(--text);
      font-size: 13px;
      font-weight: 600;
      cursor: pointer;
    }
    .chip-btn.active {
      background: var(--accent);
      color: #ffffff;
      border-color: var(--accent);
    }
    .custom-dates {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      margin-top: 12px;
      padding-top: 12px;
      border-top: 1px dashed var(--border);
      align-items: flex-end;
    }
    .custom-dates .date-field {
      flex: 1 1 160px;
    }
    .tabs {
      display: flex;
      gap: 8px;
      overflow-x: auto;
      padding-bottom: 4px;
      margin-bottom: 14px;
      -webkit-overflow-scrolling: touch;
    }
    .tab-btn {
      min-height: 42px;
      padding: 8px 16px;
      border-radius: var(--radius-md);
      border: 1px solid var(--border);
      background: var(--surface);
      color: var(--muted);
      font-size: 13px;
      font-weight: 700;
      cursor: pointer;
      white-space: nowrap;
      flex-shrink: 0;
    }
    .tab-btn.active {
      background: var(--accent);
      color: #ffffff;
      border-color: var(--accent);
    }
    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 12px;
      margin-bottom: 14px;
    }
    .kpi-card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-lg);
      padding: 14px 16px;
      box-shadow: var(--shadow);
      min-width: 0;
    }
    .kpi-label {
      font-size: 12px;
      font-weight: 700;
      color: var(--muted);
      margin-bottom: 6px;
    }
    .kpi-value {
      font-size: 20px;
      font-weight: 800;
      letter-spacing: -0.02em;
      word-break: break-word;
    }
    .kpi-sub {
      margin-top: 8px;
      display: flex;
      align-items: center;
      gap: 6px;
      flex-wrap: wrap;
      font-size: 12px;
      color: var(--muted);
    }
    .kpi-meta {
      margin-top: 10px;
      padding-top: 8px;
      border-top: 1px dashed var(--border);
      display: flex;
      flex-direction: column;
      gap: 4px;
      font-size: 11.5px;
      line-height: 1.35;
      color: var(--muted);
    }
    .kpi-meta-row {
      display: flex;
      justify-content: space-between;
      align-items: baseline;
      gap: 8px;
      min-width: 0;
    }
    .kpi-meta-label {
      color: var(--muted);
      flex: 0 0 auto;
    }
    .kpi-meta-val {
      color: var(--text);
      font-weight: 600;
      text-align: right;
      overflow-wrap: anywhere;
      min-width: 0;
    }
    .kpi-meta-note {
      font-size: 11px;
      color: var(--muted);
      margin-top: 2px;
    }
    .delta {
      display: inline-block;
      padding: 2px 8px;
      border-radius: 999px;
      font-size: 11px;
      font-weight: 700;
    }
    .delta-pos { background: var(--pos-bg); color: var(--pos); }
    .delta-neg { background: var(--neg-bg); color: var(--neg); }
    .delta-neu { background: var(--surface-alt); color: var(--muted); border: 1px solid var(--border); }
    .delta-warn { background: var(--warn-bg); color: var(--warn); }
    .chart-scroll {
      overflow-x: auto;
      -webkit-overflow-scrolling: touch;
      padding-bottom: 6px;
    }
    .chart-tooltip {
      display: flex;
      flex-wrap: wrap;
      gap: 10px 18px;
      padding: 10px 12px;
      border-radius: var(--radius-md);
      background: var(--surface-alt);
      border: 1px solid var(--border);
      font-size: 12px;
      margin-bottom: 12px;
    }
    .table-wrap {
      width: 100%;
      overflow-x: auto;
      -webkit-overflow-scrolling: touch;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      font-size: 13px;
      min-width: 520px;
    }
    th, td {
      padding: 10px 12px;
      border-bottom: 1px solid var(--border);
      text-align: left;
      white-space: nowrap;
    }
    th {
      font-size: 12px;
      font-weight: 700;
      color: var(--muted);
      background: var(--surface-alt);
    }
    td.num, th.num {
      text-align: right;
      font-variant-numeric: tabular-nums;
    }
    tr:last-child td { border-bottom: none; }
    .stmt-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      padding: 9px 0;
      border-bottom: 1px dashed var(--border);
      font-size: 14px;
    }
    .stmt-row:last-child { border-bottom: none; }
    .stmt-row.indent { padding-left: 14px; font-size: 13px; }
    .stmt-row.total {
      border-top: 2px solid var(--border);
      border-bottom: none;
      margin-top: 4px;
      padding-top: 12px;
      font-weight: 800;
      font-size: 15px;
    }
    .stmt-row.highlight {
      background: var(--accent-soft);
      padding: 12px;
      border-radius: var(--radius-md);
      border-bottom: none;
      margin-top: 8px;
      font-weight: 800;
      color: var(--accent-text);
    }
    .method-list {
      display: grid;
      gap: 12px;
    }
    .method-item {
      padding: 12px 14px;
      border: 1px solid var(--border);
      border-radius: var(--radius-md);
      background: var(--surface-alt);
    }
    .method-head {
      display: flex;
      justify-content: space-between;
      align-items: baseline;
      gap: 8px;
      margin-bottom: 8px;
      font-size: 14px;
      font-weight: 700;
    }
    .bar-track {
      height: 8px;
      border-radius: 999px;
      background: var(--border);
      overflow: hidden;
    }
    .bar-fill {
      height: 100%;
      border-radius: 999px;
      background: var(--accent);
    }
    .split-grid {
      display: grid;
      grid-template-columns: repeat(1, minmax(0, 1fr));
      gap: 14px;
      margin-bottom: 14px;
    }
    .split-grid .card { margin-bottom: 0; }
    @media (min-width: 860px) {
      .split-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
    }
    .ratio-bar {
      display: flex;
      height: 10px;
      width: 100%;
      border-radius: 999px;
      overflow: hidden;
      background: var(--border);
      margin-bottom: 12px;
    }
    .ratio-seg-svc { background: var(--accent); height: 100%; }
    .ratio-seg-ret { background: var(--profit); height: 100%; }
    .legend-row {
      display: flex;
      flex-wrap: wrap;
      gap: 14px;
      font-size: 12px;
      color: var(--muted);
      margin-bottom: 10px;
    }
    .dot {
      display: inline-block;
      width: 10px;
      height: 10px;
      border-radius: 3px;
      margin-right: 6px;
      vertical-align: middle;
    }
    .warn-banner {
      padding: 10px 14px;
      border-radius: var(--radius-md);
      background: var(--warn-bg);
      color: var(--warn);
      font-size: 13px;
      font-weight: 600;
      margin-bottom: 14px;
    }
    tr.total-row td {
      font-weight: 800;
      background: var(--surface-alt);
      border-top: 2px solid var(--border);
      border-bottom: none;
    }
    tr.discount-row td { color: var(--neg); }
    tr.clickable-row { cursor: pointer; }
    tr.clickable-row:hover td { background: var(--accent-soft); }
    tr.selected-row td { background: var(--accent-soft); font-weight: 700; }
    tr.empty-row td { color: var(--muted); }
    .text-pos { color: var(--pos); font-weight: 700; }
    .text-neg { color: var(--neg); font-weight: 700; }
    .text-warn { color: var(--warn); font-weight: 700; }
    .daily-box {
      margin-top: 14px;
      padding: 12px;
      border-radius: var(--radius-md);
      background: var(--surface-alt);
      border: 1px solid var(--border);
    }
    .daily-box-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      margin-bottom: 10px;
    }
    .daily-box-table {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-sm);
      overflow-x: auto;
    }
    .cond-banner {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      flex-wrap: wrap;
      border-radius: var(--radius-lg);
      padding: 16px 18px;
      margin-bottom: 14px;
      border: 1px solid var(--border);
      border-left-width: 6px;
      box-shadow: var(--shadow);
    }
    .cond-main {
      display: flex;
      flex-direction: column;
      gap: 4px;
      min-width: 0;
    }
    .cond-kicker {
      font-size: 11px;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: var(--muted);
    }
    .cond-label {
      font-size: 28px;
      font-weight: 900;
      letter-spacing: 0.02em;
      line-height: 1.1;
    }
    .cond-stats {
      font-size: 13px;
      color: var(--text);
      font-weight: 600;
    }
    .cond-overload { background: var(--neg-bg); border-color: var(--neg); }
    .cond-overload .cond-label { color: var(--neg); }
    .cond-padat { background: var(--warn-bg); border-color: var(--warn); }
    .cond-padat .cond-label { color: var(--warn); }
    .cond-normal { background: var(--pos-bg); border-color: var(--pos); }
    .cond-normal .cond-label { color: var(--pos); }
    .cond-sepi { background: var(--surface-alt); border-color: #2563eb; }
    .cond-sepi .cond-label { color: #2563eb; }
    @media (prefers-color-scheme: dark) {
      .cond-sepi { border-color: #60a5fa; }
      .cond-sepi .cond-label { color: #93c5fd; }
    }
    .section-heading {
      display: flex;
      align-items: baseline;
      justify-content: space-between;
      gap: 8px;
      flex-wrap: wrap;
      margin: 6px 2px 8px;
    }
    .section-heading-title {
      font-size: 13px;
      font-weight: 800;
      color: var(--text);
      text-transform: uppercase;
      letter-spacing: 0.03em;
    }
    .donut-layout {
      display: flex;
      align-items: center;
      gap: 18px;
      flex-wrap: wrap;
      justify-content: center;
    }
    .donut-svg {
      flex: 0 0 auto;
      width: 170px;
      height: 170px;
    }
    .donut-legend {
      flex: 1 1 170px;
      display: flex;
      flex-direction: column;
      gap: 7px;
      min-width: 0;
    }
    .donut-legend-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      font-size: 12.5px;
    }
    .donut-legend-name {
      display: flex;
      align-items: center;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .donut-legend-val {
      font-weight: 700;
      white-space: nowrap;
      color: var(--text);
    }
    .oldest-detail-row td {
      background: var(--surface-alt);
      padding: 12px 14px;
      border-bottom: 1px solid var(--border);
    }
    .detail-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
      gap: 8px 14px;
      font-size: 12.5px;
    }
    .detail-item-label {
      font-size: 11px;
      color: var(--muted);
      font-weight: 700;
    }
    .detail-item-val {
      color: var(--text);
      overflow-wrap: anywhere;
      margin-top: 1px;
    }
    .oldest-sub {
      font-size: 11px;
      color: var(--muted);
      margin-top: 2px;
    }
    .print-only-meta {
      display: none;
    }
    @media (max-width: 640px) {
      .container { padding: 12px; }
      .topbar { padding: 14px; }
      .store-name { font-size: 18px; }
      .kpi-grid { grid-template-columns: 1fr; }
      .kpi-value { font-size: 18px; }
      .cond-label { font-size: 24px; }
      .cond-banner { padding: 14px; }
    }
    @media print {
      @page { margin: 12mm; }
      body {
        background: #ffffff !important;
        color: #111827 !important;
      }
      .no-print { display: none !important; }
      .print-only-meta {
        display: block !important;
        margin-bottom: 12px;
        padding-bottom: 8px;
        border-bottom: 2px solid #006D32;
        font-size: 12px;
        color: #374151;
      }
      .container { max-width: 100%; padding: 0; }
      .topbar, .card, .kpi-card, .method-item {
        background: #ffffff !important;
        color: #111827 !important;
        box-shadow: none !important;
        border-color: #d1d5db !important;
        break-inside: avoid;
      }
      .table-wrap, .chart-scroll {
        overflow: visible !important;
      }
      table { min-width: 0; font-size: 11px; }
      th, td { padding: 6px 8px; white-space: normal; }
      .delta-pos, .stmt-row.highlight {
        background: #ecfdf5 !important;
        color: #006D32 !important;
      }
      .delta-neg { background: #fef2f2 !important; color: #991b1b !important; }
      .bar-fill { background: #006D32 !important; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
    }
  </style>
</head>
<body>
  <div id="lockScreen" class="lock-wrap no-print">
    <div class="lock-card">
      <div class="lock-badge" aria-hidden="true">
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <rect x="3" y="11" width="18" height="11" rx="2" ry="2"></rect>
          <path d="M7 11V7a5 5 0 0 1 10 0v4"></path>
        </svg>
      </div>
      <h1 class="lock-title">Laporan Web Terenkripsi</h1>
      <p class="lock-desc">Masukkan password untuk mendekripsi laporan di browser. Password hanya dipakai di memori halaman ini dan tidak disimpan.</p>
      <form id="unlockForm">
        <div class="field-group">
          <label class="field-label" for="pwdInput">Password Laporan</label>
          <div class="pwd-row">
            <input id="pwdInput" type="password" autocomplete="off" placeholder="Masukkan password laporan" required />
            <button id="togglePwdBtn" type="button" class="btn btn-outline btn-toggle" aria-label="Tampilkan atau sembunyikan password">Lihat</button>
          </div>
        </div>
        <button id="unlockBtn" type="submit" class="btn btn-primary">Buka</button>
        <div id="lockError" class="error-box hidden" role="alert"></div>
      </form>
    </div>
  </div>

  <div id="appScreen" class="container hidden">
    <div class="print-only-meta" id="printMeta"></div>

    <header class="topbar">
      <div>
        <h1 class="store-name" id="storeNameEl">Laporan Toko</h1>
        <div class="meta-row">
          <span id="generatedAtEl">Terakhir diterbitkan: -</span>
          <span id="periodSummaryEl">Periode: -</span>
        </div>
      </div>
      <div class="topbar-actions no-print">
        <button id="printBtn" type="button" class="btn btn-outline">Cetak</button>
        <button id="lockBtn" type="button" class="btn btn-outline">Kunci</button>
      </div>
    </header>

    <section class="card no-print" aria-label="Filter Periode">
      <div class="filter-bar" id="periodFilterBar">
        <button type="button" class="chip-btn active" data-period="today">Hari ini</button>
        <button type="button" class="chip-btn" data-period="7d">7 hari</button>
        <button type="button" class="chip-btn" data-period="month">Bulan ini</button>
        <button type="button" class="chip-btn" data-period="prev_month">Bulan lalu</button>
        <button type="button" class="chip-btn" data-period="custom">Kustom</button>
      </div>
      <div id="customDatePanel" class="custom-dates hidden">
        <div class="date-field">
          <label class="field-label" for="customStart">Dari Tanggal</label>
          <input id="customStart" type="date" />
        </div>
        <div class="date-field">
          <label class="field-label" for="customEnd">Sampai Tanggal</label>
          <input id="customEnd" type="date" />
        </div>
      </div>
    </section>

    <nav class="tabs no-print" id="tabBar" aria-label="Kategori Laporan">
      <button type="button" class="tab-btn active" data-tab="ringkasan">Ringkasan</button>
      <button type="button" class="tab-btn" data-tab="labarugi">Laba Rugi</button>
      <button type="button" class="tab-btn" data-tab="kas">Kas</button>
      <button type="button" class="tab-btn" data-tab="servis">Servis</button>
      <button type="button" class="tab-btn" data-tab="stok">Stok &amp; Piutang</button>
    </nav>

    <main id="reportBody"></main>
  </div>

"""

        private const val REPORT_HTML_SCRIPT_CORE: String = """  <script>
    (function () {
      "use strict";

      var REPORT_JSON = "$REPORT_JSON_FILE";
      var EXPECTED_VERSION = $PAYLOAD_VERSION;
      var EXPECTED_KDF = "$KDF_ALGORITHM";
      var MIN_ITER = $MIN_KDF_ITERATIONS;
      var EXPECTED_SALT_LEN = $SALT_BYTES;
      var EXPECTED_IV_LEN = $IV_BYTES;
      var TAG_BITS = $GCM_TAG_BITS;
      var KEY_LEN = $KEY_BITS;
      var DEAD_STOCK_DAYS = $DEAD_STOCK_WINDOW_DAYS;
      var LOCK_ERROR_MSG = "$REPORT_LOCK_ERROR_MESSAGE";

      var rpFmt = new Intl.NumberFormat("id-ID", {
        style: "currency",
        currency: "IDR",
        maximumFractionDigits: 0
      });
      var numFmt = new Intl.NumberFormat("id-ID", { maximumFractionDigits: 0 });
      var pctFmt = new Intl.NumberFormat("id-ID", { minimumFractionDigits: 1, maximumFractionDigits: 1 });

      var lockScreen = document.getElementById("lockScreen");
      var appScreen = document.getElementById("appScreen");
      var unlockForm = document.getElementById("unlockForm");
      var pwdInput = document.getElementById("pwdInput");
      var togglePwdBtn = document.getElementById("togglePwdBtn");
      var unlockBtn = document.getElementById("unlockBtn");
      var lockError = document.getElementById("lockError");
      var lockBtn = document.getElementById("lockBtn");
      var printBtn = document.getElementById("printBtn");
      var storeNameEl = document.getElementById("storeNameEl");
      var generatedAtEl = document.getElementById("generatedAtEl");
      var periodSummaryEl = document.getElementById("periodSummaryEl");
      var printMetaEl = document.getElementById("printMeta");
      var periodFilterBar = document.getElementById("periodFilterBar");
      var customDatePanel = document.getElementById("customDatePanel");
      var customStartInput = document.getElementById("customStart");
      var customEndInput = document.getElementById("customEnd");
      var tabBar = document.getElementById("tabBar");
      var reportBody = document.getElementById("reportBody");

      var state = {
        data: null,
        dayMap: Object.create(null),
        period: "today",
        customStart: "",
        customEnd: "",
        tab: "ringkasan",
        selectedChartDate: null,
        selectedMonthKey: null,
        expandedOldestIdx: null
      };

      function fmtRp(val) {
        var n = Number(val) || 0;
        return rpFmt.format(Math.round(n)).replace(/\u00a0/g, " ");
      }

      function fmtCompactRp(val) {
        var n = Number(val) || 0;
        var abs = Math.abs(n);
        var sign = n < 0 ? "-" : "";
        if (abs >= 1000000000) return sign + "Rp " + (abs / 1000000000).toFixed(1).replace(".", ",") + "M";
        if (abs >= 1000000) return sign + "Rp " + (abs / 1000000).toFixed(1).replace(".", ",") + "jt";
        if (abs >= 1000) return sign + "Rp " + Math.round(abs / 1000) + "rb";
        return sign + "Rp " + Math.round(abs);
      }

      function fmtDateKey(dt) {
        var y = dt.getFullYear();
        var m = String(dt.getMonth() + 1).padStart(2, "0");
        var d = String(dt.getDate()).padStart(2, "0");
        return y + "-" + m + "-" + d;
      }

      function parseDateKey(str) {
        var parts = String(str || "").split("-");
        if (parts.length !== 3) return null;
        var y = Number(parts[0]);
        var m = Number(parts[1]);
        var d = Number(parts[2]);
        if (!y || !m || !d) return null;
        return new Date(y, m - 1, d);
      }

      function addDaysToKey(str, delta) {
        var dt = parseDateKey(str);
        if (!dt) return str;
        dt.setDate(dt.getDate() + delta);
        return fmtDateKey(dt);
      }

      function fmtHumanDate(key) {
        var dt = parseDateKey(key);
        if (!dt) return key;
        return dt.toLocaleDateString("id-ID", { day: "2-digit", month: "short", year: "numeric" });
      }

      function fmtShortDate(key) {
        var dt = parseDateKey(key);
        if (!dt) return key;
        return dt.toLocaleDateString("id-ID", { day: "2-digit", month: "short" });
      }

      function fmtDateTime(ms) {
        if (!ms) return "-";
        return new Date(ms).toLocaleString("id-ID", {
          day: "2-digit",
          month: "short",
          year: "numeric",
          hour: "2-digit",
          minute: "2-digit"
        });
      }

      function el(tag, className, text) {
        var node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined && text !== null) node.textContent = String(text);
        return node;
      }

      function svgEl(tag, attrs) {
        var node = document.createElementNS("http://www.w3.org/2000/svg", tag);
        if (attrs) {
          Object.keys(attrs).forEach(function (k) {
            node.setAttribute(k, String(attrs[k]));
          });
        }
        return node;
      }

      function b64ToBytes(b64) {
        var norm = String(b64 || "").replace(/-/g, "+").replace(/_/g, "/").replace(/\s+/g, "");
        var bin = atob(norm);
        var out = new Uint8Array(bin.length);
        for (var i = 0; i < bin.length; i++) {
          out[i] = bin.charCodeAt(i);
        }
        return out;
      }

      function showLockError(msg) {
        lockError.textContent = msg;
        lockError.classList.remove("hidden");
      }

      function clearLockError() {
        lockError.textContent = "";
        lockError.classList.add("hidden");
      }

      async function decryptReport(password) {
        if (!window.crypto || !window.crypto.subtle) {
          throw new Error(LOCK_ERROR_MSG);
        }
        var res = await fetch("./" + REPORT_JSON + "?t=" + Date.now(), { cache: "no-store" });
        if (!res.ok) {
          throw new Error(LOCK_ERROR_MSG);
        }
        var env = await res.json();
        if (!env || env.v !== EXPECTED_VERSION || env.kdf !== EXPECTED_KDF) {
          throw new Error(LOCK_ERROR_MSG);
        }
        var iter = Number(env.iter);
        if (!Number.isFinite(iter) || iter < MIN_ITER) {
          throw new Error(LOCK_ERROR_MSG);
        }
        var saltBytes = b64ToBytes(env.salt);
        var ivBytes = b64ToBytes(env.iv);
        var ctBytes = b64ToBytes(env.ct);
        if (saltBytes.length !== EXPECTED_SALT_LEN || ivBytes.length !== EXPECTED_IV_LEN || ctBytes.length < 16) {
          throw new Error(LOCK_ERROR_MSG);
        }

        var keyMaterial = await window.crypto.subtle.importKey(
          "raw",
          new TextEncoder().encode(password),
          { name: "PBKDF2" },
          false,
          ["deriveKey"]
        );
        var aesKey = await window.crypto.subtle.deriveKey(
          {
            name: "PBKDF2",
            salt: saltBytes,
            iterations: iter,
            hash: "SHA-256"
          },
          keyMaterial,
          { name: "AES-GCM", length: KEY_LEN },
          false,
          ["decrypt"]
        );
        var plainBuf = await window.crypto.subtle.decrypt(
          { name: "AES-GCM", iv: ivBytes, tagLength: TAG_BITS },
          aesKey,
          ctBytes
        );
        var payload = JSON.parse(new TextDecoder().decode(plainBuf));
        if (!payload || payload.v !== EXPECTED_VERSION || !Array.isArray(payload.days) || !payload.snapshot) {
          throw new Error(LOCK_ERROR_MSG);
        }
        return payload;
      }

      function initAfterUnlock(payload) {
        state.data = payload;
        state.dayMap = Object.create(null);
        for (var i = 0; i < payload.days.length; i++) {
          var d = payload.days[i];
          if (d && d.date) {
            state.dayMap[d.date] = d;
          }
        }
        var todayKey = fmtDateKey(new Date());
        state.customEnd = todayKey;
        state.customStart = addDaysToKey(todayKey, -6);
        customStartInput.value = state.customStart;
        customEndInput.value = state.customEnd;
        state.selectedChartDate = null;
        state.selectedMonthKey = null;
        state.expandedOldestIdx = null;

        storeNameEl.textContent = payload.storeName || "Laporan Toko";
        generatedAtEl.textContent = "Terakhir diterbitkan: " + fmtDateTime(payload.generatedAt);

        lockScreen.classList.add("hidden");
        appScreen.classList.remove("hidden");
        render();
      }

      function lockApp() {
        state.data = null;
        state.dayMap = Object.create(null);
        state.selectedChartDate = null;
        state.selectedMonthKey = null;
        state.expandedOldestIdx = null;
        reportBody.textContent = "";
        printMetaEl.textContent = "";
        pwdInput.value = "";
        pwdInput.type = "password";
        togglePwdBtn.textContent = "Lihat";
        clearLockError();
        appScreen.classList.add("hidden");
        lockScreen.classList.remove("hidden");
        pwdInput.focus();
      }

      function computePeriodBounds() {
        var now = new Date();
        var todayKey = fmtDateKey(now);
        var start = todayKey;
        var end = todayKey;
        var prevStart = todayKey;
        var prevEnd = todayKey;
        var label = "Hari ini";
        var prevLabel = "Kemarin";

        if (state.period === "today") {
          start = todayKey;
          end = todayKey;
          prevStart = addDaysToKey(todayKey, -1);
          prevEnd = prevStart;
          label = "Hari ini";
          prevLabel = "Kemarin";
        } else if (state.period === "7d") {
          end = todayKey;
          start = addDaysToKey(todayKey, -6);
          prevEnd = addDaysToKey(start, -1);
          prevStart = addDaysToKey(prevEnd, -6);
          label = "7 hari terakhir";
          prevLabel = "7 hari sebelumnya";
        } else if (state.period === "month") {
          start = fmtDateKey(new Date(now.getFullYear(), now.getMonth(), 1));
          end = todayKey;
          var prevMonthLast = new Date(now.getFullYear(), now.getMonth(), 0);
          var prevMonthDay = Math.min(now.getDate(), prevMonthLast.getDate());
          prevStart = fmtDateKey(new Date(prevMonthLast.getFullYear(), prevMonthLast.getMonth(), 1));
          prevEnd = fmtDateKey(new Date(prevMonthLast.getFullYear(), prevMonthLast.getMonth(), prevMonthDay));
          label = "Bulan ini";
          prevLabel = fmtShortDate(prevStart) + " - " + fmtHumanDate(prevEnd);
        } else if (state.period === "prev_month") {
          var pmStartDt = new Date(now.getFullYear(), now.getMonth() - 1, 1);
          var pmEndDt = new Date(now.getFullYear(), now.getMonth(), 0);
          var twoMoStartDt = new Date(now.getFullYear(), now.getMonth() - 2, 1);
          var twoMoEndDt = new Date(now.getFullYear(), now.getMonth() - 1, 0);
          start = fmtDateKey(pmStartDt);
          end = fmtDateKey(pmEndDt);
          prevStart = fmtDateKey(twoMoStartDt);
          prevEnd = fmtDateKey(twoMoEndDt);
          label = "Bulan lalu";
          prevLabel = twoMoStartDt.toLocaleDateString("id-ID", { month: "short", year: "numeric" });
        } else {
          var cs = state.customStart || todayKey;
          var ce = state.customEnd || todayKey;
          if (cs > ce) {
            var tmp = cs;
            cs = ce;
            ce = tmp;
          }
          start = cs;
          end = ce;
          var startDt = parseDateKey(start);
          var endDt = parseDateKey(end);
          var spanDays = Math.max(1, Math.round((endDt - startDt) / 86400000) + 1);
          prevEnd = addDaysToKey(start, -1);
          prevStart = addDaysToKey(prevEnd, -(spanDays - 1));
          label = "Kustom";
          prevLabel = spanDays + " hari sebelumnya";
        }

        return {
          start: start,
          end: end,
          prevStart: prevStart,
          prevEnd: prevEnd,
          label: label,
          prevLabel: prevLabel
        };
      }

      function computeDayFinancials(d) {
        var revService = Number(d.revService) || 0;
        var revParts = Number(d.revParts) || 0;
        var revOther = Number(d.revOther) || 0;
        var discount = Number(d.discount) || 0;
        var grossRev = revService + revParts + revOther;
        var omzet = Number(d.netRevenue !== undefined ? d.netRevenue : (grossRev - discount));
        var cogs = Number(d.cogs) || 0;
        var totalCost = Number(d.totalCost !== undefined ? d.totalCost : cogs) || 0;
        var grossProfit = omzet - totalCost;
        var expense = Number(d.expense) || 0;
        var netProfit = (omzet - cogs) - expense;
        var employeePayroll = Number(d.employeePayroll) || 0;
        var ownerPayroll = Number(d.ownerPayroll) || 0;
        return {
          grossRev: grossRev,
          discount: discount,
          omzet: omzet,
          cogs: cogs,
          totalCost: totalCost,
          grossProfit: grossProfit,
          expense: expense,
          netProfit: netProfit,
          employeePayroll: employeePayroll,
          ownerPayroll: ownerPayroll
        };
      }

      function aggregateRange(startKey, endKey) {
        var sum = {
          trxCount: 0,
          revService: 0,
          costService: 0,
          revParts: 0,
          revPartsService: 0,
          costPartsService: 0,
          revRetail: 0,
          costRetail: 0,
          revOther: 0,
          costOther: 0,
          grossRev: 0,
          discount: 0,
          omzet: 0,
          cogs: 0,
          totalCost: 0,
          grossProfit: 0,
          expense: 0,
          netProfit: 0,
          employeePayroll: 0,
          ownerPayroll: 0,
          profitAfterOwner: 0,
          cashReceived: 0,
          grossMarginPct: 0,
          marginPct: 0,
          serviceTxCount: 0,
          serviceTxRev: 0,
          serviceTxCost: 0,
          retailTxCount: 0,
          retailTxRev: 0,
          retailTxCost: 0,
          emptyTxCount: 0,
          zeroCostPartCount: 0,
          zeroCostPartQty: 0,
          hasBreakdownV2: false,
          byMethod: {
            Tunai: 0,
            Transfer: 0,
            "E-Wallet": 0,
            Kartu: 0
          },
          repairsIn: 0,
          repairsDone: 0,
          repairsCanceled: 0,
          repairsWarranty: 0,
          repairDurationSumMs: 0,
          repairDurationCount: 0,
          byServiceType: Object.create(null),
          byBrand: Object.create(null),
          activeDays: []
        };

        var days = (state.data && state.data.days) || [];
        for (var i = 0; i < days.length; i++) {
          var d = days[i];
          if (!d || !d.date || d.date < startKey || d.date > endKey) continue;
          var bm = d.byMethod || {};
          var mTunai = Number(bm.Tunai) || 0;
          var mTransfer = Number(bm.Transfer) || 0;
          var mEwallet = Number(bm["E-Wallet"]) || 0;
          var mKartu = Number(bm.Kartu) || 0;
          var dayCash = mTunai + mTransfer + mEwallet + mKartu;

          var fin = computeDayFinancials(d);
          if (d.revPartsService !== undefined || d.revRetail !== undefined) {
            sum.hasBreakdownV2 = true;
          }

          sum.trxCount += Number(d.trxCount) || 0;
          sum.revService += Number(d.revService) || 0;
          sum.costService += Number(d.costService) || 0;
          sum.revParts += Number(d.revParts) || 0;
          sum.revPartsService += Number(d.revPartsService !== undefined ? d.revPartsService : d.revParts) || 0;
          sum.costPartsService += Number(d.costPartsService !== undefined ? d.costPartsService : d.cogs) || 0;
          sum.revRetail += Number(d.revRetail) || 0;
          sum.costRetail += Number(d.costRetail) || 0;
          sum.revOther += Number(d.revOther) || 0;
          sum.costOther += Number(d.costOther) || 0;
          sum.discount += Number(d.discount) || 0;
          sum.omzet += fin.omzet;
          sum.cogs += fin.cogs;
          sum.totalCost += fin.totalCost;
          sum.expense += fin.expense;
          sum.grossProfit += fin.grossProfit;
          sum.netProfit += fin.netProfit;
          sum.employeePayroll += fin.employeePayroll;
          sum.ownerPayroll += fin.ownerPayroll;
          sum.serviceTxCount += Number(d.serviceTxCount) || 0;
          sum.serviceTxRev += Number(d.serviceTxRev) || 0;
          sum.serviceTxCost += Number(d.serviceTxCost) || 0;
          sum.retailTxCount += Number(d.retailTxCount) || 0;
          sum.retailTxRev += Number(d.retailTxRev) || 0;
          sum.retailTxCost += Number(d.retailTxCost) || 0;
          sum.emptyTxCount += Number(d.emptyTxCount) || 0;
          sum.zeroCostPartCount += Number(d.zeroCostPartCount) || 0;
          sum.zeroCostPartQty += Number(d.zeroCostPartQty) || 0;
          sum.cashReceived += dayCash;
          sum.byMethod.Tunai += mTunai;
          sum.byMethod.Transfer += mTransfer;
          sum.byMethod["E-Wallet"] += mEwallet;
          sum.byMethod.Kartu += mKartu;
          sum.repairsIn += Number(d.repairsIn) || 0;
          sum.repairsDone += Number(d.repairsDone) || 0;
          sum.repairsCanceled += Number(d.repairsCanceled) || 0;
          sum.repairsWarranty += Number(d.repairsWarranty) || 0;
          sum.repairDurationSumMs += Number(d.repairDurationSumMs) || 0;
          sum.repairDurationCount += Number(d.repairDurationCount) || 0;
          if (d.byServiceType && typeof d.byServiceType === "object") {
            Object.keys(d.byServiceType).forEach(function (k) {
              sum.byServiceType[k] = (sum.byServiceType[k] || 0) + (Number(d.byServiceType[k]) || 0);
            });
          }
          if (d.byBrand && typeof d.byBrand === "object") {
            Object.keys(d.byBrand).forEach(function (k) {
              sum.byBrand[k] = (sum.byBrand[k] || 0) + (Number(d.byBrand[k]) || 0);
            });
          }

          sum.activeDays.push({
            date: d.date,
            trxCount: Number(d.trxCount) || 0,
            revService: Number(d.revService) || 0,
            revParts: Number(d.revParts) || 0,
            revOther: Number(d.revOther) || 0,
            discount: Number(d.discount) || 0,
            omzet: fin.omzet,
            cogs: fin.cogs,
            totalCost: fin.totalCost,
            expense: fin.expense,
            grossProfit: fin.grossProfit,
            netProfit: fin.netProfit,
            cashReceived: dayCash,
            byMethod: {
              Tunai: mTunai,
              Transfer: mTransfer,
              "E-Wallet": mEwallet,
              Kartu: mKartu
            },
            repairsIn: Number(d.repairsIn) || 0,
            repairsDone: Number(d.repairsDone) || 0,
            repairsCanceled: Number(d.repairsCanceled) || 0
          });
        }

        sum.grossRev = sum.revService + sum.revParts + sum.revOther;
        sum.grossProfit = sum.omzet - sum.totalCost;
        sum.netProfit = (sum.omzet - sum.cogs) - sum.expense;
        sum.profitAfterOwner = sum.netProfit - sum.ownerPayroll;
        sum.grossMarginPct = sum.omzet > 0 ? (sum.grossProfit / sum.omzet) * 100 : 0;
        sum.marginPct = sum.omzet > 0 ? (sum.netProfit / sum.omzet) * 100 : 0;
        return sum;
      }

      function filterCashSessions(startKey, endKey) {
        var all = (state.data && Array.isArray(state.data.cashSessions)) ? state.data.cashSessions : [];
        return all.filter(function (s) {
          return s && s.date && s.date >= startKey && s.date <= endKey;
        });
      }

      function buildMonthList12() {
        var now = new Date();
        var months = [];
        var shortNames = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"];
        var fullNames = ["Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember"];
        for (var i = 11; i >= 0; i--) {
          var dt = new Date(now.getFullYear(), now.getMonth() - i, 1);
          var lastDt = new Date(dt.getFullYear(), dt.getMonth() + 1, 0);
          var key = dt.getFullYear() + "-" + String(dt.getMonth() + 1).padStart(2, "0");
          var agg = aggregateRange(fmtDateKey(dt), fmtDateKey(lastDt));
          months.push({
            key: key,
            start: fmtDateKey(dt),
            end: fmtDateKey(lastDt),
            label: shortNames[dt.getMonth()] + " " + String(dt.getFullYear()).slice(-2),
            fullLabel: fullNames[dt.getMonth()] + " " + dt.getFullYear(),
            trxCount: agg.trxCount,
            omzet: agg.omzet,
            modal: agg.totalCost,
            labaKotor: agg.grossProfit,
            activeDays: agg.activeDays
          });
        }
        return months;
      }

      function buildCashDrawerCard(sessions, bounds) {
        var card = el("div", "card");
        var title = el("div", "card-title");
        title.appendChild(el("span", null, "Kas Laci per Shift"));
        title.appendChild(el("span", "muted-note", numFmt.format(sessions.length) + " shift (" + fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end) + ")"));
        card.appendChild(title);

        if (sessions.length === 0) {
          card.appendChild(el("p", "muted-note", "Belum ada shift kas laci pada periode ini."));
          return card;
        }

        var wrap = el("div", "table-wrap");
        var table = el("table");
        var thead = el("thead");
        var hr = el("tr");
        ["Shift", "Status", "Waktu", "Petugas", "Seharusnya", "Dihitung", "Selisih"].forEach(function (h, idx) {
          hr.appendChild(el("th", idx >= 4 ? "num" : null, h));
        });
        thead.appendChild(hr);
        table.appendChild(thead);

        var tbody = el("tbody");
        sessions.forEach(function (s) {
          var isOpen = String(s.status || "").toUpperCase() === "OPEN";
          var disc = Number(s.discrepancy) || 0;
          var tr = el("tr");

          var shiftTd = el("td");
          shiftTd.appendChild(el("div", null, s.sessionCode || "-"));
          shiftTd.appendChild(el("div", "muted-note", "Modal awal: " + fmtRp(s.openingCash || 0)));
          tr.appendChild(shiftTd);

          var statusTd = el("td");
          var pillCls = isOpen ? "delta delta-warn" : (Math.abs(disc) < 1 ? "delta delta-pos" : "delta delta-neg");
          statusTd.appendChild(el("span", pillCls, isOpen ? "OPEN" : "CLOSED"));
          tr.appendChild(statusTd);

          var timeTd = el("td");
          timeTd.appendChild(el("div", null, "Buka: " + fmtDateTime(s.openedAt)));
          timeTd.appendChild(el("div", "muted-note", "Tutup: " + (s.closedAt ? fmtDateTime(s.closedAt) : "Belum ditutup")));
          tr.appendChild(timeTd);

          var staffTd = el("td");
          staffTd.appendChild(el("div", null, "Buka: " + (s.openedBy || "-")));
          staffTd.appendChild(el("div", "muted-note", "Tutup: " + (s.closedBy || "-")));
          tr.appendChild(staffTd);

          tr.appendChild(el("td", "num", s.expectedCash !== null && s.expectedCash !== undefined ? fmtRp(s.expectedCash) : "-"));
          tr.appendChild(el("td", "num", (isOpen || s.actualCash === null || s.actualCash === undefined) ? "-" : fmtRp(s.actualCash)));

          var discTd = el("td", "num");
          if (isOpen) {
            discTd.appendChild(el("span", "text-warn", "Belum ditutup"));
          } else if (Math.abs(disc) < 1) {
            discTd.appendChild(el("span", "text-pos", "Cocok"));
          } else {
            discTd.appendChild(el("span", "text-neg", (disc > 0 ? "+" : "") + fmtRp(disc)));
          }
          tr.appendChild(discTd);
          tbody.appendChild(tr);
        });
        table.appendChild(tbody);
        wrap.appendChild(table);
        card.appendChild(wrap);
        return card;
      }

      function computeDelta(curr, prev) {
        if (prev === 0) {
          if (curr === 0) return { text: "0,0%", cls: "delta delta-neu", diff: 0 };
          return { text: curr > 0 ? "+100% (baru)" : "-100%", cls: curr > 0 ? "delta delta-pos" : "delta delta-neg", diff: curr };
        }
        var pct = ((curr - prev) / Math.abs(prev)) * 100;
        var sign = pct > 0 ? "+" : "";
        var cls = pct > 0.05 ? "delta delta-pos" : (pct < -0.05 ? "delta delta-neg" : "delta delta-neu");
        return { text: sign + pctFmt.format(pct) + "%", cls: cls, diff: curr - prev };
      }

      function buildKpiCard(label, valueText, deltaObj, subNote, metaItems) {
        var card = el("div", "kpi-card");
        card.appendChild(el("div", "kpi-label", label));
        card.appendChild(el("div", "kpi-value", valueText));
        if (deltaObj || subNote) {
          var sub = el("div", "kpi-sub");
          if (deltaObj) {
            sub.appendChild(el("span", deltaObj.cls, deltaObj.text));
          }
          if (subNote) {
            sub.appendChild(el("span", null, subNote));
          }
          card.appendChild(sub);
        }
        if (metaItems && metaItems.length > 0) {
          var meta = el("div", "kpi-meta");
          for (var i = 0; i < metaItems.length; i++) {
            var item = metaItems[i];
            if (!item) continue;
            if (item.note) {
              meta.appendChild(el("div", "kpi-meta-note", item.note));
            } else {
              var row = el("div", "kpi-meta-row");
              row.appendChild(el("span", "kpi-meta-label", item.label));
              row.appendChild(el("span", "kpi-meta-val" + (item.valCls ? " " + item.valCls : ""), item.value));
              meta.appendChild(row);
            }
          }
          card.appendChild(meta);
        }
        return card;
      }

      function computeDailyMetricStats(txDays, getter) {
        if (!txDays || txDays.length === 0) return null;
        var maxVal = -Infinity;
        var maxDate = "";
        var minVal = Infinity;
        var minDate = "";
        var total = 0;
        for (var i = 0; i < txDays.length; i++) {
          var d = txDays[i];
          var v = Number(getter(d)) || 0;
          total += v;
          if (v > maxVal) {
            maxVal = v;
            maxDate = d.date;
          }
          if (v < minVal) {
            minVal = v;
            minDate = d.date;
          }
        }
        return {
          maxVal: maxVal,
          maxDate: maxDate,
          minVal: minVal,
          minDate: minDate,
          avg: total / txDays.length,
          count: txDays.length
        };
      }

      function listCalendarDays(startKey, endKey) {
        var out = [];
        var cur = parseDateKey(startKey);
        var end = parseDateKey(endKey);
        if (!cur || !end) return out;
        var guard = 0;
        while (cur <= end && guard < 420) {
          var key = fmtDateKey(cur);
          var raw = state.dayMap[key];
          var fin = raw ? computeDayFinancials(raw) : { omzet: 0, netProfit: 0 };
          out.push({
            date: key,
            omzet: fin.omzet,
            netProfit: fin.netProfit,
            trxCount: raw ? (Number(raw.trxCount) || 0) : 0,
            repairsIn: raw ? (Number(raw.repairsIn) || 0) : 0,
            repairsDone: raw ? (Number(raw.repairsDone) || 0) : 0
          });
          cur.setDate(cur.getDate() + 1);
          guard++;
        }
        return out;
      }

"""

        private const val REPORT_HTML_SCRIPT_RENDER: String = """      function renderRingkasan(curr, prev, bounds) {
        var frag = document.createDocumentFragment();
        var sessions = filterCashSessions(bounds.start, bounds.end);

        // Peringatan modal part/barang Rp 0
        if (curr.zeroCostPartCount > 0) {
          frag.appendChild(el(
            "div",
            "warn-banner",
            "Peringatan: " + numFmt.format(curr.zeroCostPartCount) + " baris item part/barang (" +
              numFmt.format(curr.zeroCostPartQty) + " pcs) memiliki harga modal Rp 0 pada periode ini."
          ));
        }

        // 1. Kartu utama: Omzet, Laba kotor, Jumlah transaksi, Selisih kas laci
        var isSingleDay = bounds.start === bounds.end;
        var txDays = curr.activeDays.filter(function (d) { return (Number(d.trxCount) || 0) > 0; });

        var nowCal = new Date();
        var prevCalStartDt = new Date(nowCal.getFullYear(), nowCal.getMonth() - 1, 1);
        var prevCalEndDt = new Date(nowCal.getFullYear(), nowCal.getMonth(), 0);
        var prevCalStart = fmtDateKey(prevCalStartDt);
        var prevCalEnd = fmtDateKey(prevCalEndDt);
        var prevCalMonthName = prevCalStartDt.toLocaleDateString("id-ID", { month: "long" });
        var prevCalLabel = "Bulan lalu (" + prevCalMonthName + ")";
        var prevCalAgg = aggregateRange(prevCalStart, prevCalEnd);
        var prevCalSessions = filterCashSessions(prevCalStart, prevCalEnd);

        function buildTxMeta(stats, isMoney, prevTotal) {
          var items = [];
          if (!isSingleDay) {
            if (stats) {
              var maxStr = isMoney ? fmtRp(stats.maxVal) : (numFmt.format(stats.maxVal) + " trx");
              var minStr = isMoney ? fmtRp(stats.minVal) : (numFmt.format(stats.minVal) + " trx");
              var avgStr = isMoney ? fmtRp(stats.avg) : (pctFmt.format(stats.avg) + " trx");
              items.push({ label: "Tertinggi", value: maxStr + " (" + fmtShortDate(stats.maxDate) + ")", valCls: isMoney && stats.maxVal < 0 ? "text-neg" : "" });
              items.push({ label: "Terendah", value: minStr + " (" + fmtShortDate(stats.minDate) + ")", valCls: isMoney && stats.minVal < 0 ? "text-neg" : "" });
              items.push({ label: "Rata-rata/hari", value: avgStr, valCls: isMoney && stats.avg < 0 ? "text-neg" : "" });
              items.push({ note: "Hanya hari ada transaksi · dari " + numFmt.format(stats.count) + " hari" });
            } else {
              items.push({ note: "Belum ada hari transaksi · dari 0 hari" });
            }
          }
          items.push({
            label: prevCalLabel,
            value: isMoney ? fmtRp(prevTotal) : (numFmt.format(prevTotal) + " trx"),
            valCls: isMoney && prevTotal < 0 ? "text-neg" : ""
          });
          return items;
        }

        var grid = el("div", "kpi-grid");
        var dOmzet = computeDelta(curr.omzet, prev.omzet);
        var dGross = computeDelta(curr.grossProfit, prev.grossProfit);
        var dTrx = computeDelta(curr.trxCount, prev.trxCount);

        var omzetStats = computeDailyMetricStats(txDays, function (d) { return d.omzet; });
        var grossStats = computeDailyMetricStats(txDays, function (d) { return d.grossProfit; });
        var trxStats = computeDailyMetricStats(txDays, function (d) { return d.trxCount; });

        grid.appendChild(buildKpiCard(
          "Omzet",
          fmtRp(curr.omzet),
          dOmzet,
          bounds.prevLabel,
          buildTxMeta(omzetStats, true, prevCalAgg.omzet)
        ));
        grid.appendChild(buildKpiCard(
          "Laba Kotor",
          fmtRp(curr.grossProfit),
          dGross,
          "Modal " + fmtRp(curr.totalCost) + " · Margin " + pctFmt.format(curr.grossMarginPct) + "%",
          buildTxMeta(grossStats, true, prevCalAgg.grossProfit)
        ));
        grid.appendChild(buildKpiCard(
          "Jumlah Transaksi",
          numFmt.format(curr.trxCount) + " trx",
          dTrx,
          bounds.prevLabel,
          buildTxMeta(trxStats, false, prevCalAgg.trxCount)
        ));

        // Status & selisih kas laci
        var openCount = 0;
        var closedCount = 0;
        var totalDisc = 0;
        var totalAbsDisc = 0;
        var anyNonZeroDisc = false;
        var maxOverVal = null;
        var maxShortVal = null;
        for (var si = 0; si < sessions.length; si++) {
          var s = sessions[si];
          if (String(s.status || "").toUpperCase() === "OPEN") {
            openCount++;
          } else {
            closedCount++;
            var dv = Number(s.discrepancy) || 0;
            totalDisc += dv;
            totalAbsDisc += Math.abs(dv);
            if (Math.abs(dv) >= 1) anyNonZeroDisc = true;
            if (dv >= 1 && (maxOverVal === null || dv > maxOverVal)) maxOverVal = dv;
            if (dv <= -1 && (maxShortVal === null || dv < maxShortVal)) maxShortVal = dv;
          }
        }
        var cashCardValue = "Belum ada shift";
        var cashDelta = { text: "0 shift", cls: "delta delta-neu" };
        var cashSub = "Tidak ada sesi kas pada periode ini";
        if (openCount > 0) {
          cashCardValue = "Belum ditutup";
          cashDelta = { text: openCount + " OPEN", cls: "delta delta-warn" };
          cashSub = closedCount > 0 ? (closedCount + " shift sudah ditutup") : "Shift masih berjalan";
        } else if (closedCount > 0) {
          if (!anyNonZeroDisc && Math.abs(totalDisc) < 1) {
            cashCardValue = "Cocok";
            cashDelta = { text: "Rp 0", cls: "delta delta-pos" };
            cashSub = closedCount + " shift sesuai hitungan";
          } else if (Math.abs(totalDisc) < 1) {
            cashCardValue = "Selisih " + fmtRp(totalAbsDisc);
            cashDelta = { text: "Saling menutupi", cls: "delta delta-neg" };
            cashSub = closedCount + " shift ditutup";
          } else {
            cashCardValue = "Selisih " + fmtRp(Math.abs(totalDisc));
            cashDelta = { text: totalDisc < 0 ? "Kurang" : "Lebih", cls: "delta delta-neg" };
            cashSub = closedCount + " shift ditutup";
          }
        }

        // Selisih kas laci bulan kalender sebelumnya
        var prevClosedCount = 0;
        var prevTotalDisc = 0;
        var prevTotalAbsDisc = 0;
        var prevAnyNonZeroDisc = false;
        for (var psi = 0; psi < prevCalSessions.length; psi++) {
          var ps = prevCalSessions[psi];
          if (String(ps.status || "").toUpperCase() === "OPEN") continue;
          prevClosedCount++;
          var pdv = Number(ps.discrepancy) || 0;
          prevTotalDisc += pdv;
          prevTotalAbsDisc += Math.abs(pdv);
          if (Math.abs(pdv) >= 1) prevAnyNonZeroDisc = true;
        }
        var prevCashText = "Belum ada shift";
        var prevCashCls = "";
        if (prevClosedCount > 0) {
          if (!prevAnyNonZeroDisc && Math.abs(prevTotalDisc) < 1) {
            prevCashText = "Cocok (Rp 0)";
            prevCashCls = "text-pos";
          } else if (Math.abs(prevTotalDisc) < 1) {
            prevCashText = "Selisih " + fmtRp(prevTotalAbsDisc);
            prevCashCls = "text-neg";
          } else {
            prevCashText = (prevTotalDisc > 0 ? "+" : "") + fmtRp(prevTotalDisc);
            prevCashCls = "text-neg";
          }
        }

        var cashMeta = [];
        if (!isSingleDay) {
          if (closedCount > 0) {
            cashMeta.push({
              label: "Lebih terbesar",
              value: maxOverVal !== null ? ("+" + fmtRp(maxOverVal)) : "Rp 0",
              valCls: maxOverVal !== null ? "text-warn" : ""
            });
            cashMeta.push({
              label: "Kurang terbesar",
              value: maxShortVal !== null ? fmtRp(maxShortVal) : "Rp 0",
              valCls: maxShortVal !== null ? "text-neg" : ""
            });
            cashMeta.push({
              label: "Rata-rata/shift",
              value: fmtRp(totalAbsDisc / closedCount),
              valCls: totalAbsDisc >= 1 ? "text-neg" : ""
            });
            cashMeta.push({ note: "Nilai mutlak · dari " + numFmt.format(closedCount) + " shift ditutup" });
          } else {
            cashMeta.push({ note: "Belum ada shift ditutup · dari 0 shift" });
          }
        }
        cashMeta.push({ label: prevCalLabel, value: prevCashText, valCls: prevCashCls });

        var cashCard = buildKpiCard("Selisih Kas Laci", cashCardValue, cashDelta, cashSub, cashMeta);
        if (openCount > 0) cashCard.querySelector(".kpi-value").classList.add("text-warn");
        else if (closedCount > 0 && !anyNonZeroDisc) cashCard.querySelector(".kpi-value").classList.add("text-pos");
        else if (closedCount > 0 && anyNonZeroDisc) cashCard.querySelector(".kpi-value").classList.add("text-neg");
        grid.appendChild(cashCard);
        frag.appendChild(grid);

        // 2. Tabel Jasa, Part servis, Barang + 3. Transaksi Servis vs Sparepart
        var split = el("div", "split-grid");

        var srcCard = el("div", "card");
        var srcTitle = el("div", "card-title");
        srcTitle.appendChild(el("span", null, "Jasa, Part Servis & Barang"));
        srcTitle.appendChild(el("span", "muted-note", "Omzet, Modal, Laba"));
        srcCard.appendChild(srcTitle);

        var srcWrap = el("div", "table-wrap");
        var srcTbl = el("table");
        srcTbl.style.minWidth = "340px";
        var srcHead = el("thead");
        var srcHr = el("tr");
        ["Sumber", "Omzet", "Modal", "Laba"].forEach(function (h, idx) {
          srcHr.appendChild(el("th", idx > 0 ? "num" : null, h));
        });
        srcHead.appendChild(srcHr);
        srcTbl.appendChild(srcHead);

        var srcBody = el("tbody");
        var srcRows = [
          { name: "Jasa", rev: curr.revService, cost: curr.costService },
          { name: "Part servis", rev: curr.revPartsService, cost: curr.costPartsService },
          { name: "Barang", rev: curr.revRetail, cost: curr.costRetail }
        ];
        if (curr.revOther !== 0 || curr.costOther !== 0) {
          srcRows.push({ name: "Lainnya", rev: curr.revOther, cost: curr.costOther });
        }
        srcRows.forEach(function (r) {
          var profit = r.rev - r.cost;
          var tr = el("tr");
          tr.appendChild(el("td", null, r.name));
          tr.appendChild(el("td", "num", fmtRp(r.rev)));
          tr.appendChild(el("td", "num", fmtRp(r.cost)));
          tr.appendChild(el("td", "num" + (profit < 0 ? " text-neg" : ""), fmtRp(profit)));
          srcBody.appendChild(tr);
        });
        if (curr.discount > 0) {
          var dTr = el("tr", "discount-row");
          dTr.appendChild(el("td", null, "Diskon"));
          dTr.appendChild(el("td", "num", fmtRp(-curr.discount)));
          dTr.appendChild(el("td", "num", fmtRp(0)));
          dTr.appendChild(el("td", "num", fmtRp(-curr.discount)));
          srcBody.appendChild(dTr);
        }
        var srcTot = el("tr", "total-row");
        srcTot.appendChild(el("td", null, "Total"));
        srcTot.appendChild(el("td", "num", fmtRp(curr.omzet)));
        srcTot.appendChild(el("td", "num", fmtRp(curr.totalCost)));
        srcTot.appendChild(el("td", "num" + (curr.grossProfit < 0 ? " text-neg" : ""), fmtRp(curr.grossProfit)));
        srcBody.appendChild(srcTot);
        srcTbl.appendChild(srcBody);
        srcWrap.appendChild(srcTbl);
        srcCard.appendChild(srcWrap);
        if (!curr.hasBreakdownV2 && curr.trxCount > 0) {
          srcCard.appendChild(el("p", "muted-note", "Terbitkan ulang laporan dari aplikasi agar pemisahan Part servis & Barang tampil terpisah."));
        }
        split.appendChild(srcCard);

        // 3. Servis vs Sparepart
        var segCard = el("div", "card");
        var segTitle = el("div", "card-title");
        segTitle.appendChild(el("span", null, "Transaksi Servis vs Sparepart"));
        segTitle.appendChild(el("span", "muted-note", "Punya item selain retail vs hanya retail"));
        segCard.appendChild(segTitle);

        var svcProfit = curr.serviceTxRev - curr.serviceTxCost;
        var retProfit = curr.retailTxRev - curr.retailTxCost;
        var segTotalRev = curr.serviceTxRev + curr.retailTxRev;
        var svcPct = segTotalRev > 0 ? (curr.serviceTxRev / segTotalRev) * 100 : 0;
        var retPct = segTotalRev > 0 ? (curr.retailTxRev / segTotalRev) * 100 : 0;

        var ratioBar = el("div", "ratio-bar");
        var svcSeg = el("div", "ratio-seg-svc");
        svcSeg.style.width = svcPct.toFixed(1) + "%";
        var retSeg = el("div", "ratio-seg-ret");
        retSeg.style.width = retPct.toFixed(1) + "%";
        ratioBar.appendChild(svcSeg);
        ratioBar.appendChild(retSeg);
        segCard.appendChild(ratioBar);

        var segWrap = el("div", "table-wrap");
        var segTbl = el("table");
        segTbl.style.minWidth = "340px";
        var segHead = el("thead");
        var segHr = el("tr");
        ["Kategori", "Jml", "Omzet", "Laba", "%"].forEach(function (h, idx) {
          segHr.appendChild(el("th", idx > 0 ? "num" : null, h));
        });
        segHead.appendChild(segHr);
        segTbl.appendChild(segHead);

        var segBody = el("tbody");
        [
          { name: "Servis", color: "var(--accent)", cnt: curr.serviceTxCount, rev: curr.serviceTxRev, prof: svcProfit, pct: svcPct },
          { name: "Sparepart", color: "var(--profit)", cnt: curr.retailTxCount, rev: curr.retailTxRev, prof: retProfit, pct: retPct }
        ].forEach(function (row) {
          var tr = el("tr");
          var tdName = el("td");
          var dot = el("span", "dot");
          dot.style.background = row.color;
          tdName.appendChild(dot);
          tdName.appendChild(document.createTextNode(row.name));
          tr.appendChild(tdName);
          tr.appendChild(el("td", "num", numFmt.format(row.cnt)));
          tr.appendChild(el("td", "num", fmtRp(row.rev)));
          tr.appendChild(el("td", "num" + (row.prof < 0 ? " text-neg" : ""), fmtRp(row.prof)));
          tr.appendChild(el("td", "num", pctFmt.format(row.pct) + "%"));
          segBody.appendChild(tr);
        });
        var segTot = el("tr", "total-row");
        segTot.appendChild(el("td", null, "Total"));
        segTot.appendChild(el("td", "num", numFmt.format(curr.serviceTxCount + curr.retailTxCount)));
        segTot.appendChild(el("td", "num", fmtRp(segTotalRev)));
        segTot.appendChild(el("td", "num", fmtRp(svcProfit + retProfit)));
        segTot.appendChild(el("td", "num", segTotalRev > 0 ? "100,0%" : "0,0%"));
        segBody.appendChild(segTot);
        segTbl.appendChild(segBody);
        segWrap.appendChild(segTbl);
        segCard.appendChild(segWrap);
        if (curr.emptyTxCount > 0) {
          segCard.appendChild(el("p", "muted-note", numFmt.format(curr.emptyTxCount) + " transaksi tanpa rincian item."));
        }
        split.appendChild(segCard);
        frag.appendChild(split);

        // 4. Kas laci per shift
        frag.appendChild(buildCashDrawerCard(sessions, bounds));

        // 5. Banding tanggal yang sama bulan lalu (MTD)
        var now = new Date();
        var mtdCurStart = fmtDateKey(new Date(now.getFullYear(), now.getMonth(), 1));
        var mtdCurEnd = fmtDateKey(now);
        var prevMoLast = new Date(now.getFullYear(), now.getMonth(), 0);
        var prevMoDay = Math.min(now.getDate(), prevMoLast.getDate());
        var mtdPrevStart = fmtDateKey(new Date(prevMoLast.getFullYear(), prevMoLast.getMonth(), 1));
        var mtdPrevEnd = fmtDateKey(new Date(prevMoLast.getFullYear(), prevMoLast.getMonth(), prevMoDay));
        var mtdCur = aggregateRange(mtdCurStart, mtdCurEnd);
        var mtdPrev = aggregateRange(mtdPrevStart, mtdPrevEnd);

        var cmpCard = el("div", "card");
        var cmpTitle = el("div", "card-title");
        cmpTitle.appendChild(el("span", null, "Banding Tanggal Sama Bulan Lalu"));
        cmpTitle.appendChild(el("span", "muted-note", fmtShortDate(mtdCurStart) + " - " + fmtHumanDate(mtdCurEnd) + " vs " + fmtShortDate(mtdPrevStart) + " - " + fmtHumanDate(mtdPrevEnd)));
        cmpCard.appendChild(cmpTitle);

        var wrap = el("div", "table-wrap");
        var table = el("table");
        var thead = el("thead");
        var hr = el("tr");
        ["Metrik", "Bulan Ini", "Bulan Lalu", "Selisih", "Perubahan"].forEach(function (h, idx) {
          hr.appendChild(el("th", idx > 0 ? "num" : null, h));
        });
        thead.appendChild(hr);
        table.appendChild(thead);

        var tbody = el("tbody");
        [
          { name: "Omzet", c: mtdCur.omzet, p: mtdPrev.omzet, isMoney: true },
          { name: "Laba Kotor", c: mtdCur.grossProfit, p: mtdPrev.grossProfit, isMoney: true },
          { name: "Jumlah Transaksi", c: mtdCur.trxCount, p: mtdPrev.trxCount, isMoney: false }
        ].forEach(function (row) {
          var dObj = computeDelta(row.c, row.p);
          var tr = el("tr");
          tr.appendChild(el("td", null, row.name));
          tr.appendChild(el("td", "num", row.isMoney ? fmtRp(row.c) : numFmt.format(row.c)));
          tr.appendChild(el("td", "num", row.isMoney ? fmtRp(row.p) : numFmt.format(row.p)));
          var diffSign = dObj.diff > 0 ? "+" : "";
          tr.appendChild(el("td", "num", diffSign + (row.isMoney ? fmtRp(dObj.diff) : numFmt.format(dObj.diff))));
          var pctCell = el("td", "num");
          pctCell.appendChild(el("span", dObj.cls, dObj.text));
          tr.appendChild(pctCell);
          tbody.appendChild(tr);
        });
        table.appendChild(tbody);
        wrap.appendChild(table);
        cmpCard.appendChild(wrap);
        frag.appendChild(cmpCard);

        // 6. Grafik dan tabel 12 bulan terakhir (ketuk untuk rincian harian)
        var months12 = buildMonthList12();
        var mCard = el("div", "card");
        var mTitle = el("div", "card-title");
        mTitle.appendChild(el("span", null, "Grafik & Tabel 12 Bulan Terakhir"));
        mTitle.appendChild(el("span", "muted-note", "Ketuk bulan untuk rincian harian"));
        mCard.appendChild(mTitle);

        var legend = el("div", "legend-row");
        var lg1 = el("span");
        var d1 = el("span", "dot");
        d1.style.background = "var(--accent)";
        lg1.appendChild(d1);
        lg1.appendChild(document.createTextNode("Omzet"));
        var lg2 = el("span");
        var d2 = el("span", "dot");
        d2.style.background = "var(--profit)";
        lg2.appendChild(d2);
        lg2.appendChild(document.createTextNode("Laba kotor"));
        legend.appendChild(lg1);
        legend.appendChild(lg2);
        mCard.appendChild(legend);

        var maxVal = 100000;
        for (var mi = 0; mi < months12.length; mi++) {
          if (months12[mi].omzet > maxVal) maxVal = months12[mi].omzet;
          if (months12[mi].labaKotor > maxVal) maxVal = months12[mi].labaKotor;
        }
        var svgW = 840;
        var svgH = 230;
        var padL = 68;
        var padR = 16;
        var padT = 16;
        var padB = 34;
        var plotW = svgW - padL - padR;
        var plotH = svgH - padT - padB;
        var scrollWrap = el("div", "chart-scroll");
        var svg = svgEl("svg", {
          viewBox: "0 0 " + svgW + " " + svgH,
          width: "100%",
          preserveAspectRatio: "xMidYMid meet",
          role: "img",
          "aria-label": "Grafik Batang 12 Bulan Omzet dan Laba Kotor"
        });
        svg.style.display = "block";
        svg.style.minWidth = "600px";

        for (var g = 0; g <= 4; g++) {
          var frac = g / 4;
          var yPos = padT + plotH - frac * plotH;
          svg.appendChild(svgEl("line", {
            x1: padL, y1: yPos, x2: svgW - padR, y2: yPos,
            stroke: "var(--border)",
            "stroke-dasharray": g === 0 ? "none" : "3 3",
            "stroke-width": 1
          }));
          var yLbl = svgEl("text", {
            x: padL - 8, y: yPos + 4, "text-anchor": "end",
            fill: "var(--muted)", "font-size": 11
          });
          yLbl.textContent = frac === 0 ? "0" : fmtCompactRp(maxVal * frac);
          svg.appendChild(yLbl);
        }

        var slotW = plotW / months12.length;
        var barW = Math.min(20, Math.max(8, slotW * 0.34));
        months12.forEach(function (m, idx) {
          var cx = padL + idx * slotW + slotW / 2;
          var baseY = padT + plotH;
          var isSel = state.selectedMonthKey === m.key;

          var hit = svgEl("rect", {
            x: padL + idx * slotW, y: padT, width: slotW, height: plotH + padB,
            fill: isSel ? "var(--accent-soft)" : "transparent"
          });
          hit.style.cursor = "pointer";
          var titleNode = svgEl("title");
          titleNode.textContent = m.fullLabel + (m.trxCount > 0 ? (": Omzet " + fmtRp(m.omzet) + ", Laba " + fmtRp(m.labaKotor)) : ": Belum ada data");
          hit.appendChild(titleNode);
          hit.addEventListener("click", function () {
            state.selectedMonthKey = (state.selectedMonthKey === m.key) ? null : m.key;
            render();
          });
          svg.appendChild(hit);

          if (m.omzet > 0) {
            var h1 = Math.max(3, (m.omzet / maxVal) * plotH);
            var b1 = svgEl("rect", {
              x: cx - barW - 2, y: baseY - h1, width: barW, height: h1, rx: 3, fill: "var(--accent)"
            });
            b1.style.cursor = "pointer";
            b1.addEventListener("click", function () {
              state.selectedMonthKey = (state.selectedMonthKey === m.key) ? null : m.key;
              render();
            });
            svg.appendChild(b1);
          }
          if (m.labaKotor > 0) {
            var h2 = Math.max(3, (m.labaKotor / maxVal) * plotH);
            var b2 = svgEl("rect", {
              x: cx + 2, y: baseY - h2, width: barW, height: h2, rx: 3, fill: "var(--profit)"
            });
            b2.style.cursor = "pointer";
            b2.addEventListener("click", function () {
              state.selectedMonthKey = (state.selectedMonthKey === m.key) ? null : m.key;
              render();
            });
            svg.appendChild(b2);
          }

          var lbl = svgEl("text", {
            x: cx, y: baseY + 19, "text-anchor": "middle",
            fill: isSel ? "var(--accent-text)" : "var(--muted)",
            "font-size": 10, "font-weight": isSel ? "700" : "500"
          });
          lbl.textContent = m.label;
          svg.appendChild(lbl);
        });
        scrollWrap.appendChild(svg);
        mCard.appendChild(scrollWrap);

        var mWrap = el("div", "table-wrap");
        mWrap.style.marginTop = "12px";
        var mTbl = el("table");
        var mHead = el("thead");
        var mHr = el("tr");
        ["Bulan", "Trx", "Omzet", "Modal", "Laba Kotor"].forEach(function (h, idx) {
          mHr.appendChild(el("th", idx > 0 ? "num" : null, h));
        });
        mHead.appendChild(mHr);
        mTbl.appendChild(mHead);

        var mBody = el("tbody");
        var selectedMonth = null;
        for (var mj = months12.length - 1; mj >= 0; mj--) {
          (function (m) {
            var isEmpty = m.trxCount === 0;
            var isSel = state.selectedMonthKey === m.key;
            if (isSel) selectedMonth = m;
            var tr = el("tr", "clickable-row" + (isEmpty ? " empty-row" : "") + (isSel ? " selected-row" : ""));
            tr.addEventListener("click", function () {
              state.selectedMonthKey = (state.selectedMonthKey === m.key) ? null : m.key;
              render();
            });
            tr.appendChild(el("td", null, m.fullLabel));
            tr.appendChild(el("td", "num", isEmpty ? "-" : numFmt.format(m.trxCount)));
            tr.appendChild(el("td", "num", isEmpty ? "-" : fmtRp(m.omzet)));
            tr.appendChild(el("td", "num", isEmpty ? "-" : fmtRp(m.modal)));
            tr.appendChild(el("td", "num" + (!isEmpty && m.labaKotor < 0 ? " text-neg" : ""), isEmpty ? "-" : fmtRp(m.labaKotor)));
            mBody.appendChild(tr);
          })(months12[mj]);
        }
        mTbl.appendChild(mBody);
        mWrap.appendChild(mTbl);
        mCard.appendChild(mWrap);

        if (selectedMonth) {
          var dailyBox = el("div", "daily-box");
          var dHead = el("div", "daily-box-head");
          dHead.appendChild(el("strong", null, "Rincian Harian — " + selectedMonth.fullLabel));
          var closeBtn = el("button", "btn btn-outline", "Tutup");
          closeBtn.type = "button";
          closeBtn.style.minHeight = "34px";
          closeBtn.style.padding = "4px 12px";
          closeBtn.style.fontSize = "12px";
          closeBtn.addEventListener("click", function () {
            state.selectedMonthKey = null;
            render();
          });
          dHead.appendChild(closeBtn);
          dailyBox.appendChild(dHead);

          if (selectedMonth.activeDays.length === 0) {
            dailyBox.appendChild(el("p", "muted-note", "Tidak ada transaksi pada bulan ini."));
          } else {
            var dWrap = el("div", "daily-box-table");
            var dTbl = el("table");
            var dThead = el("thead");
            var dHr = el("tr");
            ["Tanggal", "Trx", "Omzet", "Modal", "Laba Kotor"].forEach(function (h, idx) {
              dHr.appendChild(el("th", idx > 0 ? "num" : null, h));
            });
            dThead.appendChild(dHr);
            dTbl.appendChild(dThead);

            var dBody = el("tbody");
            var sTrx = 0, sOmz = 0, sMod = 0, sLab = 0;
            for (var di = selectedMonth.activeDays.length - 1; di >= 0; di--) {
              var day = selectedMonth.activeDays[di];
              sTrx += day.trxCount;
              sOmz += day.omzet;
              sMod += day.totalCost;
              sLab += day.grossProfit;
              var tr = el("tr");
              tr.appendChild(el("td", null, fmtHumanDate(day.date)));
              tr.appendChild(el("td", "num", numFmt.format(day.trxCount)));
              tr.appendChild(el("td", "num", fmtRp(day.omzet)));
              tr.appendChild(el("td", "num", fmtRp(day.totalCost)));
              tr.appendChild(el("td", "num" + (day.grossProfit < 0 ? " text-neg" : ""), fmtRp(day.grossProfit)));
              dBody.appendChild(tr);
            }
            var dtot = el("tr", "total-row");
            dtot.appendChild(el("td", null, "Total"));
            dtot.appendChild(el("td", "num", numFmt.format(sTrx)));
            dtot.appendChild(el("td", "num", fmtRp(sOmz)));
            dtot.appendChild(el("td", "num", fmtRp(sMod)));
            dtot.appendChild(el("td", "num", fmtRp(sLab)));
            dBody.appendChild(dtot);
            dTbl.appendChild(dBody);
            dWrap.appendChild(dTbl);
            dailyBox.appendChild(dWrap);
          }
          mCard.appendChild(dailyBox);
        }
        frag.appendChild(mCard);

        return frag;
      }

      function buildStmtRow(label, valueText, extraClass) {
        var r = el("div", "stmt-row" + (extraClass ? " " + extraClass : ""));
        r.appendChild(el("span", null, label));
        r.appendChild(el("strong", null, valueText));
        return r;
      }

      function renderLabaRugi(curr, bounds) {
        var frag = document.createDocumentFragment();
        var card = el("div", "card");
        var title = el("div", "card-title");
        title.appendChild(el("span", null, "Laporan Laba Rugi"));
        title.appendChild(el("span", "muted-note", fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end)));
        card.appendChild(title);

        card.appendChild(buildStmtRow("Pendapatan Jasa Servis", fmtRp(curr.revService), "indent"));
        card.appendChild(buildStmtRow("Penjualan Sparepart & Retail", fmtRp(curr.revParts), "indent"));
        card.appendChild(buildStmtRow("Pendapatan Lainnya", fmtRp(curr.revOther), "indent"));
        card.appendChild(buildStmtRow("Total Pendapatan Kotor", fmtRp(curr.grossRev), ""));
        card.appendChild(buildStmtRow("Diskon / Potongan", curr.discount > 0 ? "- " + fmtRp(curr.discount) : fmtRp(0), "indent"));
        card.appendChild(buildStmtRow("Pendapatan Bersih (Omzet)", fmtRp(curr.omzet), "total"));
        card.appendChild(buildStmtRow("Harga Pokok Penjualan (HPP)", curr.cogs > 0 ? "- " + fmtRp(curr.cogs) : fmtRp(0), "indent"));
        card.appendChild(buildStmtRow("Laba Kotor (" + pctFmt.format(curr.grossMarginPct) + "%)", fmtRp(curr.grossProfit), "total"));

        var expText = curr.expense > 0 ? "- " + fmtRp(curr.expense) : "Belum dicatat";
        var expRow = buildStmtRow("Beban Operasional", expText, "indent");
        if (curr.expense <= 0) {
          expRow.lastChild.className = "muted-note";
        }
        card.appendChild(expRow);

        card.appendChild(buildStmtRow("Laba Bersih (" + pctFmt.format(curr.marginPct) + "%)", fmtRp(curr.netProfit), "highlight"));
        card.appendChild(buildStmtRow("Gaji karyawan periode ini", fmtRp(curr.employeePayroll), "indent"));
        card.appendChild(buildStmtRow("Gaji owner periode ini", fmtRp(curr.ownerPayroll), "indent"));
        card.appendChild(buildStmtRow("Laba setelah gaji owner (Laba Bersih - Gaji Owner)", fmtRp(curr.profitAfterOwner), "total"));
        frag.appendChild(card);

        // Daily horizontal scrollable P&L table
        var tblCard = el("div", "card");
        var tblTitle = el("div", "card-title");
        tblTitle.appendChild(el("span", null, "Rincian Harian Laba Rugi"));
        tblTitle.appendChild(el("span", "muted-note", curr.activeDays.length + " hari aktif"));
        tblCard.appendChild(tblTitle);

        if (curr.activeDays.length === 0) {
          tblCard.appendChild(el("p", "muted-note", "Belum ada transaksi pada periode ini."));
        } else {
          var wrap = el("div", "table-wrap");
          var table = el("table");
          var thead = el("thead");
          var hr = el("tr");
          ["Tanggal", "Trx", "Jasa Servis", "Sparepart", "Lainnya", "Diskon", "Omzet", "HPP", "Beban", "Laba Bersih"].forEach(function (h, idx) {
            hr.appendChild(el("th", idx > 0 ? "num" : null, h));
          });
          thead.appendChild(hr);
          table.appendChild(thead);

          var tbody = el("tbody");
          for (var i = curr.activeDays.length - 1; i >= 0; i--) {
            var d = curr.activeDays[i];
            var tr = el("tr");
            tr.appendChild(el("td", null, fmtHumanDate(d.date)));
            tr.appendChild(el("td", "num", numFmt.format(d.trxCount)));
            tr.appendChild(el("td", "num", fmtRp(d.revService)));
            tr.appendChild(el("td", "num", fmtRp(d.revParts)));
            tr.appendChild(el("td", "num", fmtRp(d.revOther)));
            tr.appendChild(el("td", "num", fmtRp(d.discount)));
            tr.appendChild(el("td", "num", fmtRp(d.omzet)));
            tr.appendChild(el("td", "num", fmtRp(d.cogs)));
            tr.appendChild(el("td", "num", d.expense > 0 ? fmtRp(d.expense) : "Belum dicatat"));
            tr.appendChild(el("td", "num", fmtRp(d.netProfit)));
            tbody.appendChild(tr);
          }
          table.appendChild(tbody);
          wrap.appendChild(table);
          tblCard.appendChild(wrap);
        }
        frag.appendChild(tblCard);
        return frag;
      }

      function renderKas(curr, bounds) {
        var frag = document.createDocumentFragment();
        var totalCash = curr.byMethod.Tunai + curr.byMethod.Transfer + curr.byMethod["E-Wallet"] + curr.byMethod.Kartu;

        var topCard = el("div", "card");
        var title = el("div", "card-title");
        title.appendChild(el("span", null, "Pemasukan Kas per Metode Bayar"));
        title.appendChild(el("span", "muted-note", "Total Kas Masuk: " + fmtRp(totalCash)));
        topCard.appendChild(title);

        var methods = ["Tunai", "Transfer", "E-Wallet", "Kartu"];
        var list = el("div", "method-list");
        methods.forEach(function (m) {
          var amt = curr.byMethod[m] || 0;
          var pct = totalCash > 0 ? (amt / totalCash) * 100 : 0;
          var item = el("div", "method-item");
          var head = el("div", "method-head");
          head.appendChild(el("span", null, m));
          head.appendChild(el("span", null, fmtRp(amt) + " (" + pctFmt.format(pct) + "%)"));
          item.appendChild(head);

          var track = el("div", "bar-track");
          var fill = el("div", "bar-fill");
          fill.style.width = Math.max(0, Math.min(100, pct)).toFixed(1) + "%";
          track.appendChild(fill);
          item.appendChild(track);
          list.appendChild(item);
        });
        topCard.appendChild(list);
        frag.appendChild(topCard);

        var tblCard = el("div", "card");
        var tblTitle = el("div", "card-title");
        tblTitle.appendChild(el("span", null, "Arus Kas Harian per Metode"));
        tblTitle.appendChild(el("span", "muted-note", fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end)));
        tblCard.appendChild(tblTitle);

        if (curr.activeDays.length === 0) {
          tblCard.appendChild(el("p", "muted-note", "Belum ada pemasukan pada periode ini."));
        } else {
          var wrap = el("div", "table-wrap");
          var table = el("table");
          var thead = el("thead");
          var hr = el("tr");
          ["Tanggal", "Tunai", "Transfer", "E-Wallet", "Kartu", "Total Kas Masuk"].forEach(function (h, idx) {
            hr.appendChild(el("th", idx > 0 ? "num" : null, h));
          });
          thead.appendChild(hr);
          table.appendChild(thead);

          var tbody = el("tbody");
          for (var i = curr.activeDays.length - 1; i >= 0; i--) {
            var d = curr.activeDays[i];
            var bm = d.byMethod;
            var tr = el("tr");
            tr.appendChild(el("td", null, fmtHumanDate(d.date)));
            tr.appendChild(el("td", "num", fmtRp(bm.Tunai)));
            tr.appendChild(el("td", "num", fmtRp(bm.Transfer)));
            tr.appendChild(el("td", "num", fmtRp(bm["E-Wallet"])));
            tr.appendChild(el("td", "num", fmtRp(bm.Kartu)));
            tr.appendChild(el("td", "num", fmtRp(d.cashReceived !== undefined ? d.cashReceived : (bm.Tunai + bm.Transfer + bm["E-Wallet"] + bm.Kartu))));
            tbody.appendChild(tr);
          }
          table.appendChild(tbody);
          wrap.appendChild(table);
          tblCard.appendChild(wrap);
        }
        frag.appendChild(tblCard);
        frag.appendChild(buildCashDrawerCard(filterCashSessions(bounds.start, bounds.end), bounds));
        return frag;
      }

"""

        private const val REPORT_HTML_SCRIPT_SERVIS: String = """      function computeTrendDelta(currVal, prevVal, invertColor) {
        if (prevVal === 0) {
          if (currVal === 0) return { text: "0,0%", cls: "delta delta-neu" };
          var arrowNew = currVal > 0 ? "▲ +100% (baru)" : "▼ -100%";
          var isGoodNew = invertColor ? (currVal < 0) : (currVal > 0);
          return { text: arrowNew, cls: isGoodNew ? "delta delta-pos" : "delta delta-neg" };
        }
        var pct = ((currVal - prevVal) / Math.abs(prevVal)) * 100;
        var absPct = pctFmt.format(Math.abs(pct));
        if (Math.abs(pct) <= 0.05) return { text: "0,0%", cls: "delta delta-neu" };
        var up = pct > 0;
        var arrow = up ? "▲ +" : "▼ -";
        var isGood = invertColor ? !up : up;
        return { text: arrow + absPct + "%", cls: isGood ? "delta delta-pos" : "delta delta-neg" };
      }

      function fmtDurationMs(ms, count) {
        if (!count || count <= 0 || !Number.isFinite(ms)) return "-";
        var avgMs = ms / count;
        var mins = avgMs / 60000;
        if (mins < 60) return numFmt.format(Math.max(1, Math.round(mins))) + " menit";
        var hours = mins / 60;
        if (hours < 24) return pctFmt.format(hours) + " jam";
        return pctFmt.format(hours / 24) + " hari";
      }

      function buildRankList(mapObj, limit) {
        var entries = [];
        if (mapObj && typeof mapObj === "object") {
          Object.keys(mapObj).forEach(function (k) {
            var v = Number(mapObj[k]) || 0;
            if (v > 0) entries.push({ name: k, count: v });
          });
        }
        entries.sort(function (a, b) {
          if (b.count !== a.count) return b.count - a.count;
          return a.name.localeCompare(b.name, "id");
        });
        return limit ? entries.slice(0, limit) : entries;
      }

      function buildHorizontalBarCard(titleText, noteText, entries, emptyText, barColor) {
        var card = el("div", "card");
        var head = el("div", "card-title");
        head.appendChild(el("span", null, titleText));
        if (noteText) head.appendChild(el("span", "muted-note", noteText));
        card.appendChild(head);

        if (entries.length === 0) {
          card.appendChild(el("p", "muted-note", emptyText));
          return card;
        }
        var maxCount = 1;
        var total = 0;
        for (var i = 0; i < entries.length; i++) {
          if (entries[i].count > maxCount) maxCount = entries[i].count;
          total += entries[i].count;
        }
        var list = el("div", "method-list");
        entries.forEach(function (item) {
          var wrap = el("div", "method-item");
          var top = el("div", "method-head");
          top.appendChild(el("span", null, item.name));
          var pct = total > 0 ? (item.count / total) * 100 : 0;
          top.appendChild(el("span", null, numFmt.format(item.count) + " (" + pctFmt.format(pct) + "%)"));
          wrap.appendChild(top);
          var track = el("div", "bar-track");
          var fill = el("div", "bar-fill");
          fill.style.width = Math.max(2, (item.count / maxCount) * 100).toFixed(1) + "%";
          if (barColor) fill.style.background = barColor;
          track.appendChild(fill);
          wrap.appendChild(track);
          list.appendChild(wrap);
        });
        card.appendChild(list);
        return card;
      }

      function renderServis(curr, prev, bounds) {
        var frag = document.createDocumentFragment();
        var sSnap = (state.data && state.data.serviceSnapshot) || {};
        var hasSnap = !!(state.data && state.data.serviceSnapshot);

        var activeCount = Number(sSnap.activeCount) || 0;
        var overdueCount = Number(sSnap.overdueCount) || 0;
        var waitingParts = Number(sSnap.waitingPartsCount) || 0;
        var waitingConfirm = Number(sSnap.waitingConfirmCount) || 0;
        var unpickedCount = Number(sSnap.unpickedCount) || 0;
        var queueAntri = Number(sSnap.queueAntriCount) || 0;
        var statusCounts = sSnap.statusCounts || {};
        var oldestActive = Array.isArray(sSnap.oldestActive) ? sSnap.oldestActive : [];

        // 1. Label kondisi toko (besar, paling atas, tidak mengikuti filter)
        var condLabel = "SEPI";
        var condCls = "cond-banner cond-sepi";
        var condHint = "Antrian ringan, kapasitas longgar.";
        if (activeCount > 20 || overdueCount >= 8) {
          condLabel = "OVERLOAD";
          condCls = "cond-banner cond-overload";
          condHint = "Beban sangat tinggi, prioritaskan unit overdue.";
        } else if (activeCount > 10 || overdueCount >= 3) {
          condLabel = "PADAT";
          condCls = "cond-banner cond-padat";
          condHint = "Antrian mulai padat, pantau tenggat pengerjaan.";
        } else if (activeCount >= 5) {
          condLabel = "NORMAL";
          condCls = "cond-banner cond-normal";
          condHint = "Beban kerja terkendali.";
        }

        var banner = el("div", condCls);
        var bannerMain = el("div", "cond-main");
        bannerMain.appendChild(el("div", "cond-kicker", "Kondisi Toko Saat Ini · Tidak Mengikuti Filter"));
        bannerMain.appendChild(el("div", "cond-label", condLabel));
        bannerMain.appendChild(el("div", "muted-note", hasSnap ? condHint : "Terbitkan ulang laporan untuk memuat data antrian aktif."));
        banner.appendChild(bannerMain);

        var bannerStats = el("div", "cond-stats");
        bannerStats.textContent = "Antrian aktif: " + numFmt.format(activeCount) + " unit · Overdue (>3 hari): " + numFmt.format(overdueCount) + " unit";
        banner.appendChild(bannerStats);
        frag.appendChild(banner);

        // 2. Kartu unit
        var unitHead = el("div", "section-heading");
        unitHead.appendChild(el("span", "section-heading-title", "Ringkasan Unit"));
        unitHead.appendChild(el("span", "muted-note", "Masih Proses menunjukkan kondisi saat ini"));
        frag.appendChild(unitHead);

        var unitGrid = el("div", "kpi-grid");
        var dIn = computeTrendDelta(curr.repairsIn, prev.repairsIn, false);
        var dDone = computeTrendDelta(curr.repairsDone, prev.repairsDone, false);
        var doneRate = curr.repairsIn > 0 ? (curr.repairsDone / curr.repairsIn) * 100 : 0;
        var avgText = fmtDurationMs(curr.repairDurationSumMs, curr.repairDurationCount);

        unitGrid.appendChild(buildKpiCard("Masuk", numFmt.format(curr.repairsIn) + " unit", dIn, bounds.prevLabel));
        unitGrid.appendChild(buildKpiCard("Selesai", numFmt.format(curr.repairsDone) + " unit", dDone, "Rasio selesai " + pctFmt.format(doneRate) + "% · " + bounds.prevLabel));
        unitGrid.appendChild(buildKpiCard("Masih Proses", numFmt.format(activeCount) + " unit", { text: "Saat ini", cls: "delta delta-neu" }, "Total antrian aktif"));
        unitGrid.appendChild(buildKpiCard("Batal / Tidak Bisa", numFmt.format(curr.repairsCanceled) + " unit", null, bounds.label));
        unitGrid.appendChild(buildKpiCard(
          "Rata-rata Pengerjaan",
          avgText,
          null,
          curr.repairDurationCount > 0 ? ("dari " + numFmt.format(curr.repairDurationCount) + " unit selesai") : "Belum ada data durasi"
        ));
        frag.appendChild(unitGrid);

        // 3. Kartu masalah (▲▼ hanya untuk Garansi)
        var probHead = el("div", "section-heading");
        probHead.appendChild(el("span", "section-heading-title", "Pantauan Masalah"));
        probHead.appendChild(el("span", "muted-note", "Garansi mengikuti filter · lainnya kondisi saat ini"));
        frag.appendChild(probHead);

        var probGrid = el("div", "kpi-grid");
        var nowTag = { text: "Saat ini", cls: "delta delta-neu" };
        var overCard = buildKpiCard("Overdue (>3 hari)", numFmt.format(overdueCount) + " unit", nowTag, "Aktif lebih dari 3 hari");
        if (overdueCount > 0) overCard.querySelector(".kpi-value").classList.add("text-neg");
        probGrid.appendChild(overCard);

        var partCard = buildKpiCard("Menunggu Sparepart", numFmt.format(waitingParts) + " unit", nowTag, "Status Menunggu Sparepart");
        if (waitingParts > 0) partCard.querySelector(".kpi-value").classList.add("text-warn");
        probGrid.appendChild(partCard);

        var confCard = buildKpiCard("Menunggu Konfirmasi", numFmt.format(waitingConfirm) + " unit", nowTag, "Status Konfirmasi");
        if (waitingConfirm > 0) confCard.querySelector(".kpi-value").classList.add("text-warn");
        probGrid.appendChild(confCard);

        probGrid.appendChild(buildKpiCard("Selesai Belum Diambil", numFmt.format(unpickedCount) + " unit", nowTag, "Status Selesai"));
        probGrid.appendChild(buildKpiCard("Antri", numFmt.format(queueAntri) + " unit", nowTag, "Status Antri"));

        var warrantyRate = curr.repairsDone > 0 ? (curr.repairsWarranty / curr.repairsDone) * 100 : 0;
        var dWarranty = computeTrendDelta(curr.repairsWarranty, prev.repairsWarranty, true);
        probGrid.appendChild(buildKpiCard(
          "Garansi",
          numFmt.format(curr.repairsWarranty) + " unit",
          dWarranty,
          pctFmt.format(warrantyRate) + "% dari selesai · " + bounds.prevLabel
        ));
        frag.appendChild(probGrid);

        // 4. Grafik: tren masuk vs selesai, donat status aktif, bar jenisServis, bar merk HP
        var chartsGrid1 = el("div", "split-grid");

        // 4a. Tren unit masuk vs selesai per hari
        var trendCard = el("div", "card");
        var trendTitle = el("div", "card-title");
        trendTitle.appendChild(el("span", null, "Tren Masuk vs Selesai per Hari"));
        trendTitle.appendChild(el("span", "muted-note", fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end)));
        trendCard.appendChild(trendTitle);

        var tLegend = el("div", "legend-row");
        var tL1 = el("span");
        var td1 = el("span", "dot");
        td1.style.background = "var(--accent)";
        tL1.appendChild(td1);
        tL1.appendChild(document.createTextNode("Masuk"));
        var tL2 = el("span");
        var td2 = el("span", "dot");
        td2.style.background = "var(--profit)";
        tL2.appendChild(td2);
        tL2.appendChild(document.createTextNode("Selesai"));
        tLegend.appendChild(tL1);
        tLegend.appendChild(tL2);
        trendCard.appendChild(tLegend);

        var calDays = listCalendarDays(bounds.start, bounds.end);
        var hasTrendData = false;
        var maxTrend = 1;
        for (var ci = 0; ci < calDays.length; ci++) {
          if (calDays[ci].repairsIn > 0 || calDays[ci].repairsDone > 0) hasTrendData = true;
          if (calDays[ci].repairsIn > maxTrend) maxTrend = calDays[ci].repairsIn;
          if (calDays[ci].repairsDone > maxTrend) maxTrend = calDays[ci].repairsDone;
        }
        if (!hasTrendData || calDays.length === 0) {
          trendCard.appendChild(el("p", "muted-note", "Belum ada unit masuk atau selesai pada periode ini."));
        } else {
          var tW = Math.max(420, calDays.length * 38 + 64);
          var tH = 210;
          var pL = 36, pR = 12, pT = 14, pB = 34;
          var plW = tW - pL - pR;
          var plH = tH - pT - pB;
          var tScroll = el("div", "chart-scroll");
          var tSvg = svgEl("svg", {
            viewBox: "0 0 " + tW + " " + tH,
            width: "100%",
            preserveAspectRatio: "xMidYMid meet",
            role: "img",
            "aria-label": "Grafik Tren Unit Masuk vs Selesai per Hari"
          });
          tSvg.style.display = "block";
          if (calDays.length > 12) tSvg.style.minWidth = Math.min(1200, calDays.length * 38) + "px";

          for (var tg = 0; tg <= 4; tg++) {
            var tf = tg / 4;
            var ty = pT + plH - tf * plH;
            tSvg.appendChild(svgEl("line", {
              x1: pL, y1: ty, x2: tW - pR, y2: ty,
              stroke: "var(--border)",
              "stroke-dasharray": tg === 0 ? "none" : "3 3",
              "stroke-width": 1
            }));
            var tyLbl = svgEl("text", { x: pL - 6, y: ty + 4, "text-anchor": "end", fill: "var(--muted)", "font-size": 10 });
            tyLbl.textContent = String(Math.round(maxTrend * tf));
            tSvg.appendChild(tyLbl);
          }

          var tSlot = plW / calDays.length;
          var tBarW = Math.min(16, Math.max(5, tSlot * 0.34));
          var lblStep = Math.max(1, Math.ceil(calDays.length / 10));
          calDays.forEach(function (day, idx) {
            var cx = pL + idx * tSlot + tSlot / 2;
            var baseY = pT + plH;
            if (day.repairsIn > 0) {
              var hi = Math.max(3, (day.repairsIn / maxTrend) * plH);
              var ri = svgEl("rect", { x: cx - tBarW - 1, y: baseY - hi, width: tBarW, height: hi, rx: 2, fill: "var(--accent)" });
              var tip1 = svgEl("title");
              tip1.textContent = fmtShortDate(day.date) + ": " + day.repairsIn + " masuk";
              ri.appendChild(tip1);
              tSvg.appendChild(ri);
            }
            if (day.repairsDone > 0) {
              var hd = Math.max(3, (day.repairsDone / maxTrend) * plH);
              var rd = svgEl("rect", { x: cx + 1, y: baseY - hd, width: tBarW, height: hd, rx: 2, fill: "var(--profit)" });
              var tip2 = svgEl("title");
              tip2.textContent = fmtShortDate(day.date) + ": " + day.repairsDone + " selesai";
              rd.appendChild(tip2);
              tSvg.appendChild(rd);
            }
            if (idx % lblStep === 0 || idx === calDays.length - 1) {
              var xl = svgEl("text", { x: cx, y: baseY + 18, "text-anchor": "middle", fill: "var(--muted)", "font-size": 9.5 });
              xl.textContent = fmtShortDate(day.date);
              tSvg.appendChild(xl);
            }
          });
          tScroll.appendChild(tSvg);
          trendCard.appendChild(tScroll);
        }
        chartsGrid1.appendChild(trendCard);

        // 4b. Donat status aktif (kondisi saat ini)
        var donutCard = el("div", "card");
        var donutTitle = el("div", "card-title");
        donutTitle.appendChild(el("span", null, "Status Aktif Saat Ini"));
        donutTitle.appendChild(el("span", "muted-note", numFmt.format(activeCount) + " unit"));
        donutCard.appendChild(donutTitle);

        var statusDefs = [
          { key: "ANTRI", label: "Antri", color: "#64748b" },
          { key: "DIAGNOSA", label: "Diagnosa", color: "#0284c7" },
          { key: "KONFIRMASI", label: "Konfirmasi", color: "#d97706" },
          { key: "DISETUJUI", label: "Disetujui", color: "#7c3aed" },
          { key: "DIKERJAKAN", label: "Dikerjakan", color: "#006D32" },
          { key: "MENUNGGU_SPAREPART", label: "Menunggu Sparepart", color: "#dc2626" }
        ];
        var donutItems = [];
        var donutTotal = 0;
        statusDefs.forEach(function (sd) {
          var cnt = Number(statusCounts[sd.key]) || 0;
          if (cnt > 0) {
            donutItems.push({ label: sd.label, color: sd.color, count: cnt });
            donutTotal += cnt;
          }
        });

        if (donutTotal === 0) {
          donutCard.appendChild(el("p", "muted-note", "Tidak ada unit aktif saat ini."));
        } else {
          var dLayout = el("div", "donut-layout");
          var dSvg = svgEl("svg", { viewBox: "0 0 180 180", class: "donut-svg", role: "img", "aria-label": "Donat Status Servis Aktif" });
          var radius = 64;
          var circ = 2 * Math.PI * radius;
          dSvg.appendChild(svgEl("circle", { cx: 90, cy: 90, r: radius, fill: "none", stroke: "var(--border)", "stroke-width": 24 }));
          var offsetAcc = 0;
          donutItems.forEach(function (di) {
            var segLen = (di.count / donutTotal) * circ;
            var seg = svgEl("circle", {
              cx: 90, cy: 90, r: radius, fill: "none",
              stroke: di.color, "stroke-width": 24,
              "stroke-dasharray": segLen.toFixed(2) + " " + circ.toFixed(2),
              "stroke-dashoffset": (-offsetAcc).toFixed(2),
              transform: "rotate(-90 90 90)"
            });
            var dTip = svgEl("title");
            dTip.textContent = di.label + ": " + di.count + " unit";
            seg.appendChild(dTip);
            dSvg.appendChild(seg);
            offsetAcc += segLen;
          });
          var centerNum = svgEl("text", { x: 90, y: 88, "text-anchor": "middle", fill: "var(--text)", "font-size": 24, "font-weight": "800" });
          centerNum.textContent = numFmt.format(donutTotal);
          var centerLbl = svgEl("text", { x: 90, y: 106, "text-anchor": "middle", fill: "var(--muted)", "font-size": 11, "font-weight": "600" });
          centerLbl.textContent = "unit aktif";
          dSvg.appendChild(centerNum);
          dSvg.appendChild(centerLbl);
          dLayout.appendChild(dSvg);

          var dLeg = el("div", "donut-legend");
          donutItems.forEach(function (di) {
            var row = el("div", "donut-legend-row");
            var nameWrap = el("span", "donut-legend-name");
            var dot = el("span", "dot");
            dot.style.background = di.color;
            nameWrap.appendChild(dot);
            nameWrap.appendChild(document.createTextNode(di.label));
            row.appendChild(nameWrap);
            var pct = (di.count / donutTotal) * 100;
            row.appendChild(el("span", "donut-legend-val", numFmt.format(di.count) + " (" + pctFmt.format(pct) + "%)"));
            dLeg.appendChild(row);
          });
          dLayout.appendChild(dLeg);
          donutCard.appendChild(dLayout);
        }
        chartsGrid1.appendChild(donutCard);
        frag.appendChild(chartsGrid1);

        // 4c & 4d. Bar jenisServis terbanyak & Bar merk HP
        var chartsGrid2 = el("div", "split-grid");
        chartsGrid2.appendChild(buildHorizontalBarCard(
          "Jenis Servis Terbanyak",
          fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end),
          buildRankList(curr.byServiceType, 8),
          "Belum ada data jenis servis pada periode ini.",
          "var(--accent)"
        ));
        chartsGrid2.appendChild(buildHorizontalBarCard(
          "Merk HP Terbanyak",
          "Redmi & Poco masuk Xiaomi",
          buildRankList(curr.byBrand, 8),
          "Belum ada data merk HP pada periode ini.",
          "var(--profit)"
        ));
        frag.appendChild(chartsGrid2);

        // 5. Lima unit aktif tertua (tidak mengikuti filter periode)
        var oldCard = el("div", "card");
        var oldTitle = el("div", "card-title");
        oldTitle.appendChild(el("span", null, "5 Unit Aktif Tertua"));
        oldTitle.appendChild(el("span", "muted-note", "Ketuk baris untuk detail · saat ini"));
        oldCard.appendChild(oldTitle);

        if (oldestActive.length === 0) {
          oldCard.appendChild(el("p", "muted-note", "Tidak ada unit servis aktif saat ini."));
        } else {
          var oWrap = el("div", "table-wrap");
          var oTbl = el("table");
          var oHead = el("thead");
          var oHr = el("tr");
          ["Pelanggan", "HP", "Keluhan", "Umur", "Status"].forEach(function (h, idx) {
            oHr.appendChild(el("th", idx === 3 ? "num" : null, h));
          });
          oHead.appendChild(oHr);
          oTbl.appendChild(oHead);

          var oBody = el("tbody");
          oldestActive.forEach(function (u, idx) {
            var isExp = state.expandedOldestIdx === idx;
            var age = Number(u.ageDays) || 0;
            var isOver = age > 3;
            var tr = el("tr", "clickable-row" + (isExp ? " selected-row" : ""));
            tr.addEventListener("click", function () {
              state.expandedOldestIdx = (state.expandedOldestIdx === idx) ? null : idx;
              render();
            });
            var custTd = el("td");
            custTd.appendChild(el("div", null, u.customerName || "-"));
            if (u.isWarrantyClaim) {
              custTd.appendChild(el("div", "oldest-sub", "Klaim Garansi"));
            }
            tr.appendChild(custTd);
            tr.appendChild(el("td", null, u.deviceModel || "-"));
            var dmg = String(u.damageDescription || "-");
            tr.appendChild(el("td", null, dmg.length > 48 ? (dmg.slice(0, 48) + "...") : dmg));
            var ageTd = el("td", "num");
            ageTd.appendChild(el("span", isOver ? "delta delta-neg" : "delta delta-neu", numFmt.format(age) + " hari"));
            tr.appendChild(ageTd);
            tr.appendChild(el("td", null, u.statusLabel || u.status || "-"));
            oBody.appendChild(tr);

            if (isExp) {
              var dTr = el("tr", "oldest-detail-row");
              var dTd = el("td");
              dTd.colSpan = 5;
              var dGrid = el("div", "detail-grid");
              [
                { k: "Kode Tiket", v: u.serviceId || "-" },
                { k: "Tanggal Masuk", v: fmtDateTime(u.createdAt) },
                { k: "Status", v: u.statusLabel || u.status || "-" },
                { k: "Jenis Servis", v: u.jenisServis || "Belum diisi" },
                { k: "Teknisi", v: u.technicianName || "Belum ditugaskan" },
                { k: "Garansi", v: u.isWarrantyClaim ? "Ya (Klaim Garansi)" : "Bukan" },
                { k: "Keluhan Lengkap", v: u.damageDescription || "-" },
                { k: "Catatan", v: u.notes || "-" }
              ].forEach(function (info) {
                var box = el("div");
                box.appendChild(el("div", "detail-item-label", info.k));
                box.appendChild(el("div", "detail-item-val", info.v));
                dGrid.appendChild(box);
              });
              dTd.appendChild(dGrid);
              dTr.appendChild(dTd);
              oBody.appendChild(dTr);
            }
          });
          oTbl.appendChild(oBody);
          oWrap.appendChild(oTbl);
          oldCard.appendChild(oWrap);
        }
        frag.appendChild(oldCard);

        // 6. Pertahankan tabel "Aktivitas Servis Harian" di paling bawah
        var tblCard = el("div", "card");
        var tblTitle = el("div", "card-title");
        tblTitle.appendChild(el("span", null, "Aktivitas Servis Harian"));
        tblTitle.appendChild(el("span", "muted-note", fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end)));
        tblCard.appendChild(tblTitle);

        var serviceDays = curr.activeDays.filter(function (d) {
          return d.repairsIn > 0 || d.repairsDone > 0 || d.repairsCanceled > 0;
        });

        if (serviceDays.length === 0) {
          tblCard.appendChild(el("p", "muted-note", "Belum ada aktivitas servis pada periode ini."));
        } else {
          var wrap = el("div", "table-wrap");
          var table = el("table");
          var thead = el("thead");
          var hr = el("tr");
          ["Tanggal", "Masuk", "Selesai", "Batal"].forEach(function (h, idx) {
            hr.appendChild(el("th", idx > 0 ? "num" : null, h));
          });
          thead.appendChild(hr);
          table.appendChild(thead);

          var tbody = el("tbody");
          for (var i = serviceDays.length - 1; i >= 0; i--) {
            var d = serviceDays[i];
            var tr = el("tr");
            tr.appendChild(el("td", null, fmtHumanDate(d.date)));
            tr.appendChild(el("td", "num", numFmt.format(d.repairsIn)));
            tr.appendChild(el("td", "num", numFmt.format(d.repairsDone)));
            tr.appendChild(el("td", "num", numFmt.format(d.repairsCanceled)));
            tbody.appendChild(tr);
          }
          table.appendChild(tbody);
          wrap.appendChild(table);
          tblCard.appendChild(wrap);
        }
        frag.appendChild(tblCard);
        return frag;
      }

      function renderStokPiutang() {
        var frag = document.createDocumentFragment();
        var snap = (state.data && state.data.snapshot) || {};

        var noteCard = el("div", "card");
        noteCard.appendChild(el("div", "card-title", "Posisi Stok & Kewajiban Saat Laporan Diterbitkan"));
        noteCard.appendChild(el("p", "muted-note", "Angka pada tab ini berasal dari snapshot terakhir saat publikasi (" + fmtDateTime(state.data && state.data.generatedAt) + ") dan tidak berubah oleh filter periode."));
        frag.appendChild(noteCard);

        var grid = el("div", "kpi-grid");
        grid.appendChild(buildKpiCard(
          "Total Nilai Stok",
          fmtRp(snap.stockValue || 0),
          null,
          "Modal seluruh stok tersedia"
        ));
        grid.appendChild(buildKpiCard(
          "Stok Menipis",
          numFmt.format(snap.lowStockCount || 0) + " item",
          {
            text: (snap.lowStockCount || 0) > 0 ? "Perlu restock" : "Aman",
            cls: (snap.lowStockCount || 0) > 0 ? "delta delta-warn" : "delta delta-pos"
          },
          "Stok <= batas minimum"
        ));
        grid.appendChild(buildKpiCard(
          "Barang Mati",
          numFmt.format(snap.deadStockCount || 0) + " item",
          {
            text: (snap.deadStockCount || 0) > 0 ? "Tidak bergerak" : "Aktif",
            cls: (snap.deadStockCount || 0) > 0 ? "delta delta-warn" : "delta delta-pos"
          },
          "Stok > 0 tanpa pergerakan " + DEAD_STOCK_DAYS + " hari"
        ));
        grid.appendChild(buildKpiCard(
          "Total Bon / Piutang",
          fmtRp(snap.receivablesTotal || 0),
          {
            text: numFmt.format(snap.receivablesCount || 0) + " bon",
            cls: (snap.receivablesCount || 0) > 0 ? "delta delta-warn" : "delta delta-neu"
          },
          "Sisa tagihan belum lunas"
        ));
        grid.appendChild(buildKpiCard(
          "DP Belum Jadi Pendapatan",
          fmtRp(snap.deferredDP || 0),
          null,
          "Uang muka servis aktif"
        ));
        frag.appendChild(grid);
        return frag;
      }

      function render() {
        if (!state.data) return;
        var bounds = computePeriodBounds();
        var curr = aggregateRange(bounds.start, bounds.end);
        var prev = aggregateRange(bounds.prevStart, bounds.prevEnd);

        periodSummaryEl.textContent = "Periode: " + bounds.label + " (" + fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end) + ")";
        var tabLabelMap = {
          ringkasan: "Ringkasan",
          labarugi: "Laba Rugi",
          kas: "Kas",
          servis: "Servis",
          stok: "Stok & Piutang"
        };
        printMetaEl.textContent = (state.data.storeName || "Laporan Toko") +
          " | Tab: " + (tabLabelMap[state.tab] || state.tab) +
          " | Periode: " + bounds.label + " (" + fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end) + ")" +
          " | Terbit: " + fmtDateTime(state.data.generatedAt);

        reportBody.textContent = "";
        if (state.tab === "ringkasan") {
          reportBody.appendChild(renderRingkasan(curr, prev, bounds));
        } else if (state.tab === "labarugi") {
          reportBody.appendChild(renderLabaRugi(curr, bounds));
        } else if (state.tab === "kas") {
          reportBody.appendChild(renderKas(curr, bounds));
        } else if (state.tab === "servis") {
          reportBody.appendChild(renderServis(curr, prev, bounds));
        } else {
          reportBody.appendChild(renderStokPiutang());
        }
      }

      togglePwdBtn.addEventListener("click", function () {
        var show = pwdInput.type === "password";
        pwdInput.type = show ? "text" : "password";
        togglePwdBtn.textContent = show ? "Tutup" : "Lihat";
      });

      unlockForm.addEventListener("submit", async function (e) {
        e.preventDefault();
        clearLockError();
        var pwd = pwdInput.value;
        if (!pwd) {
          showLockError(LOCK_ERROR_MSG);
          return;
        }
        unlockBtn.disabled = true;
        unlockBtn.textContent = "Membuka...";
        try {
          var payload = await decryptReport(pwd);
          pwdInput.value = "";
          initAfterUnlock(payload);
        } catch (_err) {
          showLockError(LOCK_ERROR_MSG);
        } finally {
          unlockBtn.disabled = false;
          unlockBtn.textContent = "Buka";
        }
      });

      lockBtn.addEventListener("click", lockApp);
      printBtn.addEventListener("click", function () { window.print(); });

      periodFilterBar.addEventListener("click", function (e) {
        var btn = e.target.closest("button[data-period]");
        if (!btn) return;
        state.period = btn.getAttribute("data-period");
        state.selectedChartDate = null;
        var all = periodFilterBar.querySelectorAll("button[data-period]");
        for (var i = 0; i < all.length; i++) {
          all[i].classList.toggle("active", all[i] === btn);
        }
        if (state.period === "custom") {
          customDatePanel.classList.remove("hidden");
        } else {
          customDatePanel.classList.add("hidden");
        }
        render();
      });

      customStartInput.addEventListener("change", function () {
        state.customStart = customStartInput.value;
        state.selectedChartDate = null;
        render();
      });

      customEndInput.addEventListener("change", function () {
        state.customEnd = customEndInput.value;
        state.selectedChartDate = null;
        render();
      });

      tabBar.addEventListener("click", function (e) {
        var btn = e.target.closest("button[data-tab]");
        if (!btn) return;
        state.tab = btn.getAttribute("data-tab");
        var all = tabBar.querySelectorAll("button[data-tab]");
        for (var i = 0; i < all.length; i++) {
          all[i].classList.toggle("active", all[i] === btn);
        }
        render();
      });
    })();
  </script>
</body>
</html>"""

        private data class DayAccumulator(
            var trxCount: Int = 0,
            var revService: Double = 0.0,
            var costService: Double = 0.0,
            var revParts: Double = 0.0,
            var revPartsService: Double = 0.0,
            var costPartsService: Double = 0.0,
            var revRetail: Double = 0.0,
            var costRetail: Double = 0.0,
            var revOther: Double = 0.0,
            var costOther: Double = 0.0,
            var discount: Double = 0.0,
            var netRevenue: Double = 0.0,
            var cogs: Double = 0.0,
            var totalCost: Double = 0.0,
            var serviceTxCount: Int = 0,
            var serviceTxRev: Double = 0.0,
            var serviceTxCost: Double = 0.0,
            var retailTxCount: Int = 0,
            var retailTxRev: Double = 0.0,
            var retailTxCost: Double = 0.0,
            var emptyTxCount: Int = 0,
            var zeroCostPartCount: Int = 0,
            var zeroCostPartQty: Int = 0,
            var employeePayroll: Double = 0.0,
            var ownerPayroll: Double = 0.0,
            var methodTunai: Double = 0.0,
            var methodTransfer: Double = 0.0,
            var methodEWallet: Double = 0.0,
            var methodKartu: Double = 0.0,
            var repairsIn: Int = 0,
            var repairsDone: Int = 0,
            var repairsCanceled: Int = 0,
            var repairsWarranty: Int = 0,
            var repairDurationSumMs: Long = 0L,
            var repairDurationCount: Int = 0,
            val byServiceType: MutableMap<String, Int> = HashMap(),
            val byBrand: MutableMap<String, Int> = HashMap()
        )

        fun buildAggregatedPayloadJson(
            storeName: String,
            transactions: List<Transaction>,
            repairs: List<RepairRecord>,
            spareParts: List<SparePart>,
            nowMillis: Long = System.currentTimeMillis(),
            timeZone: TimeZone = TimeZone.getDefault(),
            weeklyPayrolls: List<WeeklyPayrollRecord> = emptyList(),
            technicians: List<Technician> = emptyList(),
            users: List<User> = emptyList(),
            cashDrawerMovements: List<CashDrawerMovement> = emptyList(),
            cashDrawerSessions: List<CashDrawerSession> = emptyList()
        ): String {
            val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                this.timeZone = timeZone
            }
            val cutoffStartMillis = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, -(MAX_DAYS - 1))
            }.timeInMillis

            val dayMap = TreeMap<String, DayAccumulator>()
            fun bucketFor(ts: Long): DayAccumulator? {
                if (ts < cutoffStartMillis || ts <= 0L) return null
                val key = dateFmt.format(Date(ts))
                return dayMap.getOrPut(key) { DayAccumulator() }
            }

            val activeTransactions = transactions.filter { !it.isVoided }
            for (t in activeTransactions) {
                val bucket = bucketFor(t.timestamp) ?: continue
                bucket.trxCount += 1
                val items = parseReceiptItems(t.itemsJson)
                val breakdown = calculateReceiptBreakdown(items)
                bucket.revService += breakdown.serviceRevenue
                bucket.revParts += breakdown.partsRevenue
                bucket.revOther += breakdown.otherRevenue
                bucket.discount += t.discount
                bucket.netRevenue += t.grandTotal
                bucket.cogs += breakdown.cogs

                var txTotalCost = 0.0
                var hasNonRetail = false
                var hasRetail = false
                for (item in items) {
                    val lineRev = item.price * item.qty
                    val lineCost = item.costPrice * item.qty
                    txTotalCost += lineCost
                    val tKey = item.itemType.trim().lowercase(Locale.ROOT)
                    when {
                        tKey == "service" || (tKey.isEmpty() && item.name.contains("Jasa Servis", ignoreCase = true)) -> {
                            bucket.costService += lineCost
                            hasNonRetail = true
                        }
                        tKey == "sparepart" || tKey == "external_sparepart" || (tKey.isEmpty() && item.name.contains("Sparepart", ignoreCase = true)) -> {
                            bucket.revPartsService += lineRev
                            bucket.costPartsService += lineCost
                            if (item.costPrice <= 0.0 && item.qty > 0) {
                                bucket.zeroCostPartCount += 1
                                bucket.zeroCostPartQty += item.qty
                            }
                            hasNonRetail = true
                        }
                        tKey == "retail" -> {
                            bucket.revRetail += lineRev
                            bucket.costRetail += lineCost
                            if (item.costPrice <= 0.0 && item.qty > 0) {
                                bucket.zeroCostPartCount += 1
                                bucket.zeroCostPartQty += item.qty
                            }
                            hasRetail = true
                        }
                        else -> {
                            bucket.costOther += lineCost
                            hasNonRetail = true
                        }
                    }
                }
                bucket.totalCost += txTotalCost
                when {
                    hasNonRetail -> {
                        bucket.serviceTxCount += 1
                        bucket.serviceTxRev += t.grandTotal
                        bucket.serviceTxCost += txTotalCost
                    }
                    hasRetail -> {
                        bucket.retailTxCount += 1
                        bucket.retailTxRev += t.grandTotal
                        bucket.retailTxCost += txTotalCost
                    }
                    else -> bucket.emptyTxCount += 1
                }

                val cashReceived = calculateEffectiveCashReceived(t)
                val method = normalizePaymentMethod(t.paymentMethod)
                when (method) {
                    "Transfer" -> bucket.methodTransfer += cashReceived
                    "E-Wallet" -> bucket.methodEWallet += cashReceived
                    "Kartu" -> bucket.methodKartu += cashReceived
                    else -> bucket.methodTunai += cashReceived
                }
            }

            for (r in repairs) {
                bucketFor(r.createdAt)?.let { b ->
                    b.repairsIn += 1
                    if (r.isWarrantyClaim) b.repairsWarranty += 1
                    val jenisKey = r.jenisServis?.trim()?.takeIf { it.isNotEmpty() } ?: "Belum diisi"
                    b.byServiceType[jenisKey] = (b.byServiceType[jenisKey] ?: 0) + 1
                    val brandKey = normalizePhoneBrand(r.deviceModel)
                    b.byBrand[brandKey] = (b.byBrand[brandKey] ?: 0) + 1
                }
                if (r.status == RepairStatus.SELESAI || r.status == RepairStatus.DIAMBIL) {
                    val doneTs = r.completedAt?.takeIf { it > 0L } ?: r.updatedAt
                    bucketFor(doneTs)?.let { b ->
                        b.repairsDone += 1
                        val comp = r.completedAt
                        if (comp != null && comp > 0L && r.createdAt > 0L && comp >= r.createdAt) {
                            b.repairDurationSumMs += (comp - r.createdAt)
                            b.repairDurationCount += 1
                        }
                    }
                } else if (r.status == RepairStatus.DIBATALKAN || r.status == RepairStatus.TIDAK_BISA) {
                    bucketFor(r.updatedAt)?.let { it.repairsCanceled += 1 }
                }
            }

            val ownerSlipWeekCodes = HashSet<String>()
            for (slip in weeklyPayrolls) {
                val userByEmail = slip.userEmail.trim().takeIf { it.isNotBlank() }?.let { email ->
                    users.firstOrNull { it.username.trim().equals(email, ignoreCase = true) }
                }
                val mode = if (userByEmail != null) {
                    EmployeePayrollCalculator.payrollModeForRole(userByEmail.role)
                } else {
                    val tech = technicians.firstOrNull { it.id == slip.technicianId }
                    if (tech != null) EmployeePayrollCalculator.payrollModeFor(tech, users) else PayrollMode.FULL
                }
                val payrollTs = slip.paidAt?.takeIf { it > 0L }
                    ?: slip.closedAt.takeIf { it > 0L }
                    ?: slip.weekEndMillis
                val bucket = bucketFor(payrollTs) ?: continue
                if (mode == PayrollMode.OWNER) {
                    bucket.ownerPayroll += slip.totalPay
                    if (slip.weekCode.isNotBlank()) ownerSlipWeekCodes.add(slip.weekCode)
                } else {
                    bucket.employeePayroll += slip.totalPay
                }
            }

            for (move in cashDrawerMovements) {
                if (!move.type.equals("OUT", ignoreCase = true)) continue
                if (!move.category.equals("Gaji Owner", ignoreCase = true)) continue
                val weekCode = EmployeePayrollCalculator.getWorkWeekBounds(move.createdAt, timeZone).weekCode
                if (weekCode in ownerSlipWeekCodes) continue
                bucketFor(move.createdAt)?.let { it.ownerPayroll += move.amount }
            }

            val sortedDays = dayMap.entries.toList().takeLast(MAX_DAYS)
            val daysArray = JSONArray()
            for ((dateStr, acc) in sortedDays) {
                val byMethodObj = JSONObject().apply {
                    put("Tunai", acc.methodTunai)
                    put("Transfer", acc.methodTransfer)
                    put("E-Wallet", acc.methodEWallet)
                    put("Kartu", acc.methodKartu)
                }
                daysArray.put(
                    JSONObject().apply {
                        put("date", dateStr)
                        put("trxCount", acc.trxCount)
                        put("revService", acc.revService)
                        put("costService", acc.costService)
                        put("revParts", acc.revParts)
                        put("revPartsService", acc.revPartsService)
                        put("costPartsService", acc.costPartsService)
                        put("revRetail", acc.revRetail)
                        put("costRetail", acc.costRetail)
                        put("revOther", acc.revOther)
                        put("costOther", acc.costOther)
                        put("discount", acc.discount)
                        put("netRevenue", acc.netRevenue)
                        put("cogs", acc.cogs)
                        put("totalCost", acc.totalCost)
                        put("serviceTxCount", acc.serviceTxCount)
                        put("serviceTxRev", acc.serviceTxRev)
                        put("serviceTxCost", acc.serviceTxCost)
                        put("retailTxCount", acc.retailTxCount)
                        put("retailTxRev", acc.retailTxRev)
                        put("retailTxCost", acc.retailTxCost)
                        put("emptyTxCount", acc.emptyTxCount)
                        put("zeroCostPartCount", acc.zeroCostPartCount)
                        put("zeroCostPartQty", acc.zeroCostPartQty)
                        put("byMethod", byMethodObj)
                        put("repairsIn", acc.repairsIn)
                        put("repairsDone", acc.repairsDone)
                        put("repairsCanceled", acc.repairsCanceled)
                        put("repairsWarranty", acc.repairsWarranty)
                        put("repairDurationSumMs", acc.repairDurationSumMs)
                        put("repairDurationCount", acc.repairDurationCount)
                        put("byServiceType", JSONObject().apply {
                            acc.byServiceType.forEach { (k, v) -> put(k, v) }
                        })
                        put("byBrand", JSONObject().apply {
                            acc.byBrand.forEach { (k, v) -> put(k, v) }
                        })
                        put("expense", 0.0)
                        put("employeePayroll", acc.employeePayroll)
                        put("ownerPayroll", acc.ownerPayroll)
                    }
                )
            }

            val cashSessionsArray = JSONArray()
            cashDrawerSessions
                .filter { it.openedAt >= cutoffStartMillis && it.openedAt > 0L }
                .sortedByDescending { it.openedAt }
                .forEach { s ->
                    cashSessionsArray.put(
                        JSONObject().apply {
                            put("date", dateFmt.format(Date(s.openedAt)))
                            put("sessionCode", s.sessionCode)
                            put("status", s.status)
                            put("openedAt", s.openedAt)
                            put("closedAt", s.closedAt ?: JSONObject.NULL)
                            put("openedBy", s.openedBy)
                            put("closedBy", s.closedBy ?: JSONObject.NULL)
                            put("openingCash", s.openingCash)
                            put("expectedCash", s.expectedCash ?: JSONObject.NULL)
                            put("actualCash", s.actualCash ?: JSONObject.NULL)
                            put("discrepancy", s.discrepancy ?: JSONObject.NULL)
                        }
                    )
                }

            val stockValue = spareParts.sumOf { it.stock * it.costPrice }
            val lowStockCount = spareParts.count { it.stock <= it.minStock }
            val deadStockCount = countDeadStockParts(
                spareParts = spareParts,
                activeTransactions = activeTransactions,
                repairs = repairs,
                nowMillis = nowMillis
            )

            val receivables = activeTransactions.filter { it.paymentStatus == PaymentStatus.BON_PIUTANG }
            val receivablesTotal = receivables.sumOf { (it.grandTotal - it.paidAmount).coerceAtLeast(0.0) }
            val receivablesCount = receivables.size
            val deferredDP = repairs
                .filter {
                    it.status != RepairStatus.DIAMBIL &&
                        it.status != RepairStatus.DIBATALKAN &&
                        it.status != RepairStatus.TIDAK_BISA
                }
                .sumOf { it.downPayment ?: 0.0 }

            val snapshotObj = JSONObject().apply {
                put("stockValue", stockValue)
                put("lowStockCount", lowStockCount)
                put("deadStockCount", deadStockCount)
                put("receivablesTotal", receivablesTotal)
                put("receivablesCount", receivablesCount)
                put("deferredDP", deferredDP)
            }

            val nonActiveStatuses = setOf(
                RepairStatus.SELESAI,
                RepairStatus.DIAMBIL,
                RepairStatus.DIBATALKAN,
                RepairStatus.TIDAK_BISA
            )
            val activeRepairs = repairs.filter { it.status !in nonActiveStatuses }
            val overdueThresholdMs = 3L * 86_400_000L
            val overdueCount = activeRepairs.count { it.createdAt > 0L && (nowMillis - it.createdAt) > overdueThresholdMs }
            val activeStatusCounts = JSONObject().apply {
                for (st in RepairStatus.entries) {
                    if (st in nonActiveStatuses) continue
                    put(st.name, activeRepairs.count { it.status == st })
                }
            }
            val oldestActiveArray = JSONArray()
            activeRepairs
                .sortedBy { it.createdAt }
                .take(5)
                .forEach { r ->
                    val ageDays = if (r.createdAt > 0L) {
                        ((nowMillis - r.createdAt) / 86_400_000L).coerceAtLeast(0L).toInt()
                    } else 0
                    oldestActiveArray.put(
                        JSONObject().apply {
                            put("customerName", r.customerName)
                            put("deviceModel", r.deviceModel)
                            put("damageDescription", r.damageDescription)
                            put("ageDays", ageDays)
                            put("status", r.status.name)
                            put("statusLabel", r.status.label)
                            put("serviceId", r.serviceId)
                            put("createdAt", r.createdAt)
                            put("jenisServis", r.jenisServis?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("technicianName", r.technicianName?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("notes", r.notes.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("isWarrantyClaim", r.isWarrantyClaim)
                        }
                    )
                }
            val serviceSnapshotObj = JSONObject().apply {
                put("activeCount", activeRepairs.size)
                put("overdueCount", overdueCount)
                put("statusCounts", activeStatusCounts)
                put("waitingPartsCount", activeRepairs.count { it.status == RepairStatus.MENUNGGU_SPAREPART })
                put("waitingConfirmCount", activeRepairs.count { it.status == RepairStatus.KONFIRMASI })
                put("unpickedCount", repairs.count { it.status == RepairStatus.SELESAI })
                put("queueAntriCount", activeRepairs.count { it.status == RepairStatus.ANTRI })
                put("oldestActive", oldestActiveArray)
            }

            val root = JSONObject().apply {
                put("v", PAYLOAD_VERSION)
                put("generatedAt", nowMillis)
                put("storeName", storeName)
                put("days", daysArray)
                put("cashSessions", cashSessionsArray)
                put("snapshot", snapshotObj)
                put("serviceSnapshot", serviceSnapshotObj)
            }
            return root.toString()
        }

        internal fun normalizePhoneBrand(deviceModel: String): String {
            val clean = deviceModel.trim().lowercase(Locale.ROOT)
            if (clean.isEmpty()) return "Lainnya"
            return when {
                clean.contains("redmi") ||
                    clean.contains("poco") ||
                    clean.contains("xiaomi") ||
                    clean.contains("black shark") ||
                    Regex("(^|\\s)mi\\s*\\d+").containsMatchIn(clean) ||
                    clean.startsWith("mi ") -> "Xiaomi"
                clean.contains("samsung") || clean.contains("galaxy") -> "Samsung"
                clean.contains("iphone") || clean.contains("ipad") || clean.contains("apple") -> "iPhone"
                clean.contains("oppo") -> "Oppo"
                clean.contains("vivo") || clean.contains("iqoo") -> "Vivo"
                clean.contains("realme") -> "Realme"
                clean.contains("infinix") -> "Infinix"
                clean.contains("tecno") -> "Tecno"
                clean.contains("itel") -> "Itel"
                clean.contains("asus") || clean.contains("zenfone") || clean.contains("rog") -> "Asus"
                clean.contains("huawei") -> "Huawei"
                clean.contains("honor") -> "Honor"
                clean.contains("pixel") || clean.contains("google") -> "Google"
                clean.contains("oneplus") -> "OnePlus"
                clean.contains("nokia") -> "Nokia"
                clean.contains("motorola") || clean.contains("moto ") -> "Motorola"
                clean.contains("sony") || clean.contains("xperia") -> "Sony"
                clean.contains("lenovo") -> "Lenovo"
                clean.contains("advan") -> "Advan"
                clean.contains("zte") || clean.contains("nubia") -> "ZTE"
                clean.contains("sharp") || clean.contains("aquos") -> "Sharp"
                clean.contains("nothing") -> "Nothing"
                else -> {
                    val first = clean.split(Regex("\\s+")).firstOrNull().orEmpty()
                    if (first.length >= 2 && first.all { it.isLetter() }) {
                        first.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
                    } else {
                        "Lainnya"
                    }
                }
            }
        }

        private fun normalizePaymentMethod(raw: String): String {
            val clean = raw.trim().lowercase(Locale.ROOT)
            return when {
                clean == "transfer" || clean.contains("bank") -> "Transfer"
                clean == "e-wallet" || clean == "ewallet" || clean.contains("qris") || clean.contains("dana") || clean.contains("ovo") || clean.contains("gopay") -> "E-Wallet"
                clean == "kartu" || clean.contains("debit") || clean.contains("kredit") || clean.contains("edc") -> "Kartu"
                else -> "Tunai"
            }
        }

        private fun countDeadStockParts(
            spareParts: List<SparePart>,
            activeTransactions: List<Transaction>,
            repairs: List<RepairRecord>,
            nowMillis: Long
        ): Int {
            val activeCutoff = nowMillis - DEAD_STOCK_WINDOW_DAYS * 86_400_000L
            val activePartNames = HashSet<String>()
            val activePartIds = HashSet<Int>()

            for (t in activeTransactions) {
                if (t.timestamp < activeCutoff) continue
                for (item in parseReceiptItems(t.itemsJson)) {
                    val clean = item.name.trim().lowercase(Locale.ROOT)
                    if (clean.isNotEmpty()) activePartNames.add(clean)
                }
            }
            for (r in repairs) {
                if (r.updatedAt < activeCutoff) continue
                for (obj in parseUsedParts(r.usedPartsJson)) {
                    val partId = obj.optInt("partId", 0)
                    if (partId > 0) activePartIds.add(partId)
                    val cleanName = obj.optString("name", "")
                        .removeSuffix(" (Toko Lain)")
                        .trim()
                        .lowercase(Locale.ROOT)
                    if (cleanName.isNotEmpty()) activePartNames.add(cleanName)
                }
            }

            return spareParts.count { part ->
                part.stock > 0 &&
                    part.id !in activePartIds &&
                    part.name.trim().lowercase(Locale.ROOT) !in activePartNames
            }
        }

        fun encryptPayload(
            plaintextJson: String,
            password: String,
            iterations: Int = KDF_ITERATIONS,
            base64Encoder: (ByteArray) -> String = { bytes ->
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
        ): String {
            require(password.isNotBlank()) { "Password tidak boleh kosong." }
            require(password.length >= MIN_PASSWORD_LENGTH) { "Password minimal $MIN_PASSWORD_LENGTH karakter." }
            require(iterations >= 200_000) { "Iterasi KDF minimal 200.000." }

            val rng = SecureRandom()
            val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }

            val keyBytes = deriveAes256Key(password.toCharArray(), salt, iterations)
            val cipherText = try {
                val keySpec = SecretKeySpec(keyBytes, "AES")
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
            } finally {
                keyBytes.fill(0)
            }

            return JSONObject().apply {
                put("v", PAYLOAD_VERSION)
                put("kdf", KDF_ALGORITHM)
                put("iter", iterations)
                put("salt", base64Encoder(salt))
                put("iv", base64Encoder(iv))
                put("ct", base64Encoder(cipherText))
            }.toString()
        }

        internal fun deriveAes256Key(passwordChars: CharArray, salt: ByteArray, iterations: Int): ByteArray {
            return try {
                val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                val spec = PBEKeySpec(passwordChars, salt, iterations, KEY_BITS)
                try {
                    factory.generateSecret(spec).encoded
                } finally {
                    spec.clearPassword()
                }
            } catch (_: NoSuchAlgorithmException) {
                pbkdf2HmacSha256Fallback(passwordChars, salt, iterations, KEY_BITS / 8)
            } finally {
                passwordChars.fill('\u0000')
            }
        }

        private fun pbkdf2HmacSha256Fallback(
            passwordChars: CharArray,
            salt: ByteArray,
            iterations: Int,
            keyLenBytes: Int
        ): ByteArray {
            val passBytes = String(passwordChars).toByteArray(Charsets.UTF_8)
            return try {
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(passBytes, "HmacSHA256"))
                val dk = ByteArray(keyLenBytes)
                val hLen = mac.macLength
                val blocks = (keyLenBytes + hLen - 1) / hLen
                val blockIndex = ByteArray(4)
                var offset = 0
                for (block in 1..blocks) {
                    blockIndex[0] = (block ushr 24).toByte()
                    blockIndex[1] = (block ushr 16).toByte()
                    blockIndex[2] = (block ushr 8).toByte()
                    blockIndex[3] = block.toByte()
                    mac.update(salt)
                    var u = mac.doFinal(blockIndex)
                    val t = u.copyOf()
                    for (i in 2..iterations) {
                        u = mac.doFinal(u)
                        for (j in t.indices) {
                            t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                        }
                    }
                    val toCopy = minOf(hLen, keyLenBytes - offset)
                    System.arraycopy(t, 0, dk, offset, toCopy)
                    offset += toCopy
                }
                dk
            } finally {
                passBytes.fill(0)
            }
        }
    }
}

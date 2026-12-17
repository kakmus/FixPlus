package com.example.data.tracking

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.CashDrawerMovement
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
        cashDrawerMovements: List<CashDrawerMovement> = emptyList()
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
                cashDrawerMovements = cashDrawerMovements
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

        fun buildReportHtml(): String = REPORT_HTML_TEMPLATE

        const val REPORT_HTML_TEMPLATE: String = """<!DOCTYPE html>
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
      grid-template-columns: repeat(auto-fit, minmax(175px, 1fr));
      gap: 12px;
      margin-bottom: 14px;
    }
    .kpi-card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-lg);
      padding: 14px 16px;
      box-shadow: var(--shadow);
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
    .print-only-meta {
      display: none;
    }
    @media (max-width: 640px) {
      .container { padding: 12px; }
      .topbar { padding: 14px; }
      .store-name { font-size: 18px; }
      .kpi-value { font-size: 18px; }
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
        <button type="button" class="chip-btn" data-period="today">Hari ini</button>
        <button type="button" class="chip-btn active" data-period="7d">7 hari</button>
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

  <script>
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
        period: "7d",
        customStart: "",
        customEnd: "",
        tab: "ringkasan",
        selectedChartDate: null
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
        var grossProfit = omzet - cogs;
        var expense = Number(d.expense) || 0;
        var netProfit = grossProfit - expense;
        var employeePayroll = Number(d.employeePayroll) || 0;
        var ownerPayroll = Number(d.ownerPayroll) || 0;
        return {
          grossRev: grossRev,
          discount: discount,
          omzet: omzet,
          cogs: cogs,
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
          revParts: 0,
          revOther: 0,
          grossRev: 0,
          discount: 0,
          omzet: 0,
          cogs: 0,
          grossProfit: 0,
          expense: 0,
          netProfit: 0,
          employeePayroll: 0,
          ownerPayroll: 0,
          profitAfterOwner: 0,
          cashReceived: 0,
          grossMarginPct: 0,
          marginPct: 0,
          byMethod: {
            Tunai: 0,
            Transfer: 0,
            "E-Wallet": 0,
            Kartu: 0
          },
          repairsIn: 0,
          repairsDone: 0,
          repairsCanceled: 0,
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

          sum.trxCount += Number(d.trxCount) || 0;
          sum.revService += Number(d.revService) || 0;
          sum.revParts += Number(d.revParts) || 0;
          sum.revOther += Number(d.revOther) || 0;
          sum.discount += Number(d.discount) || 0;
          sum.omzet += fin.omzet;
          sum.cogs += fin.cogs;
          sum.expense += fin.expense;
          sum.grossProfit += fin.grossProfit;
          sum.netProfit += fin.netProfit;
          sum.employeePayroll += fin.employeePayroll;
          sum.ownerPayroll += fin.ownerPayroll;
          sum.cashReceived += dayCash;
          sum.byMethod.Tunai += mTunai;
          sum.byMethod.Transfer += mTransfer;
          sum.byMethod["E-Wallet"] += mEwallet;
          sum.byMethod.Kartu += mKartu;
          sum.repairsIn += Number(d.repairsIn) || 0;
          sum.repairsDone += Number(d.repairsDone) || 0;
          sum.repairsCanceled += Number(d.repairsCanceled) || 0;

          sum.activeDays.push({
            date: d.date,
            trxCount: Number(d.trxCount) || 0,
            revService: Number(d.revService) || 0,
            revParts: Number(d.revParts) || 0,
            revOther: Number(d.revOther) || 0,
            discount: Number(d.discount) || 0,
            omzet: fin.omzet,
            cogs: fin.cogs,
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
        sum.grossProfit = sum.omzet - sum.cogs;
        sum.netProfit = sum.grossProfit - sum.expense;
        sum.profitAfterOwner = sum.netProfit - sum.ownerPayroll;
        sum.grossMarginPct = sum.omzet > 0 ? (sum.grossProfit / sum.omzet) * 100 : 0;
        sum.marginPct = sum.omzet > 0 ? (sum.netProfit / sum.omzet) * 100 : 0;
        return sum;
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

      function buildKpiCard(label, valueText, deltaObj, subNote) {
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
        return card;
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
            trxCount: raw ? (Number(raw.trxCount) || 0) : 0
          });
          cur.setDate(cur.getDate() + 1);
          guard++;
        }
        return out;
      }

      function renderRingkasan(curr, prev, bounds) {
        var frag = document.createDocumentFragment();
        var grid = el("div", "kpi-grid");

        var dOmzet = computeDelta(curr.omzet, prev.omzet);
        var dGross = computeDelta(curr.grossProfit, prev.grossProfit);
        var dNet = computeDelta(curr.netProfit, prev.netProfit);
        var dTrx = computeDelta(curr.trxCount, prev.trxCount);
        var marginDiff = curr.marginPct - prev.marginPct;
        var marginDelta = {
          text: (marginDiff > 0 ? "+" : "") + pctFmt.format(marginDiff) + " poin",
          cls: marginDiff > 0.05 ? "delta delta-pos" : (marginDiff < -0.05 ? "delta delta-neg" : "delta delta-neu")
        };

        grid.appendChild(buildKpiCard("Omzet (Pendapatan Bersih)", fmtRp(curr.omzet), dOmzet, bounds.prevLabel));
        grid.appendChild(buildKpiCard("Laba Kotor", fmtRp(curr.grossProfit), dGross, "Setelah HPP"));
        grid.appendChild(buildKpiCard("Margin Laba", pctFmt.format(curr.marginPct) + "%", marginDelta, "Kotor: " + pctFmt.format(curr.grossMarginPct) + "%"));
        grid.appendChild(buildKpiCard("Laba Bersih", fmtRp(curr.netProfit), dNet, bounds.prevLabel));
        grid.appendChild(buildKpiCard("Jumlah Transaksi", numFmt.format(curr.trxCount) + " trx", dTrx, bounds.prevLabel));
        frag.appendChild(grid);

        // Daily bar chart (SVG)
        var chartCard = el("div", "card");
        var chartTitle = el("div", "card-title");
        chartTitle.appendChild(el("span", null, "Grafik Batang Omzet Harian"));
        chartTitle.appendChild(el("span", "muted-note", fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end)));
        chartCard.appendChild(chartTitle);

        var series = listCalendarDays(bounds.start, bounds.end);
        if (series.length === 0) {
          chartCard.appendChild(el("p", "muted-note", "Tidak ada rentang tanggal valid."));
        } else {
          var tooltipBox = el("div", "chart-tooltip");
          var defaultPoint = series[series.length - 1];
          for (var si = series.length - 1; si >= 0; si--) {
            if (series[si].omzet > 0 || series[si].trxCount > 0) {
              defaultPoint = series[si];
              break;
            }
          }
          var activePoint = null;
          if (state.selectedChartDate) {
            for (var sj = 0; sj < series.length; sj++) {
              if (series[sj].date === state.selectedChartDate) {
                activePoint = series[sj];
                break;
              }
            }
          }
          if (!activePoint) activePoint = defaultPoint;

          function updateTooltip(pt) {
            tooltipBox.textContent = "";
            var b1 = el("span");
            b1.appendChild(el("strong", null, fmtHumanDate(pt.date) + ": "));
            b1.appendChild(document.createTextNode("Omzet " + fmtRp(pt.omzet)));
            var b2 = el("span", null, "Laba Bersih: " + fmtRp(pt.netProfit));
            var b3 = el("span", null, "Transaksi: " + numFmt.format(pt.trxCount));
            tooltipBox.appendChild(b1);
            tooltipBox.appendChild(b2);
            tooltipBox.appendChild(b3);
          }
          updateTooltip(activePoint);
          chartCard.appendChild(tooltipBox);

          var maxVal = 0;
          for (var k = 0; k < series.length; k++) {
            if (series[k].omzet > maxVal) maxVal = series[k].omzet;
          }
          if (maxVal <= 0) maxVal = 100000;

          var padLeft = 64;
          var padRight = 18;
          var padTop = 18;
          var padBottom = 34;
          var plotH = 180;
          var slotW = series.length <= 7 ? 68 : (series.length <= 15 ? 42 : (series.length <= 31 ? 28 : 20));
          var svgW = Math.max(320, padLeft + padRight + series.length * slotW);
          var svgH = padTop + plotH + padBottom;

          var scrollWrap = el("div", "chart-scroll");
          var svg = svgEl("svg", {
            viewBox: "0 0 " + svgW + " " + svgH,
            width: svgW,
            height: svgH,
            role: "img",
            "aria-label": "Grafik Batang Omzet Harian"
          });
          svg.style.display = "block";
          svg.style.minWidth = svgW + "px";

          // Horizontal gridlines & Y ticks
          for (var g = 0; g <= 4; g++) {
            var frac = g / 4;
            var yPos = padTop + plotH - frac * plotH;
            svg.appendChild(svgEl("line", {
              x1: padLeft,
              y1: yPos,
              x2: svgW - padRight,
              y2: yPos,
              stroke: "var(--border)",
              "stroke-dasharray": g === 0 ? "none" : "3 3",
              "stroke-width": 1
            }));
            var yLbl = svgEl("text", {
              x: padLeft - 8,
              y: yPos + 4,
              "text-anchor": "end",
              fill: "var(--muted)",
              "font-size": 11
            });
            yLbl.textContent = fmtCompactRp(maxVal * frac);
            svg.appendChild(yLbl);
          }

          var labelStep = series.length <= 10 ? 1 : (series.length <= 24 ? 2 : Math.ceil(series.length / 10));
          for (var b = 0; b < series.length; b++) {
            var pt = series[b];
            var barW = Math.max(10, Math.min(34, slotW - 8));
            var xCenter = padLeft + b * slotW + slotW / 2;
            var xLeft = xCenter - barW / 2;
            var barH = pt.omzet > 0 ? Math.max(4, (pt.omzet / maxVal) * plotH) : 2;
            var yTop = padTop + plotH - barH;
            var isSelected = activePoint && activePoint.date === pt.date;

            var rect = svgEl("rect", {
              x: xLeft,
              y: yTop,
              width: barW,
              height: barH,
              rx: 4,
              fill: pt.omzet > 0 ? (isSelected ? "var(--accent-text)" : "var(--accent)") : "var(--border)",
              opacity: pt.omzet > 0 ? (isSelected ? "1" : "0.86") : "0.55"
            });
            rect.style.cursor = "pointer";
            (function (point) {
              rect.addEventListener("click", function () {
                state.selectedChartDate = point.date;
                render();
              });
            })(pt);
            var titleNode = svgEl("title");
            titleNode.textContent = fmtHumanDate(pt.date) + ": " + fmtRp(pt.omzet) + " (" + pt.trxCount + " trx)";
            rect.appendChild(titleNode);
            svg.appendChild(rect);

            if (b % labelStep === 0 || b === series.length - 1) {
              var xLbl = svgEl("text", {
                x: xCenter,
                y: padTop + plotH + 18,
                "text-anchor": "middle",
                fill: isSelected ? "var(--text)" : "var(--muted)",
                "font-size": 10,
                "font-weight": isSelected ? "700" : "500"
              });
              xLbl.textContent = fmtShortDate(pt.date);
              svg.appendChild(xLbl);
            }
          }

          scrollWrap.appendChild(svg);
          chartCard.appendChild(scrollWrap);
        }
        frag.appendChild(chartCard);

        // Comparison table
        var cmpCard = el("div", "card");
        var cmpTitle = el("div", "card-title");
        cmpTitle.appendChild(el("span", null, "Perbandingan dengan Periode Sebelumnya"));
        cmpTitle.appendChild(el("span", "muted-note", fmtHumanDate(bounds.prevStart) + " - " + fmtHumanDate(bounds.prevEnd)));
        cmpCard.appendChild(cmpTitle);

        var wrap = el("div", "table-wrap");
        var table = el("table");
        var thead = el("thead");
        var hr = el("tr");
        ["Metrik", "Periode Ini", "Periode Sebelumnya", "Selisih Nominal", "Selisih (%)"].forEach(function (h, idx) {
          hr.appendChild(el("th", idx > 0 ? "num" : null, h));
        });
        thead.appendChild(hr);
        table.appendChild(thead);

        var tbody = el("tbody");
        var cmpRows = [
          { name: "Omzet", c: curr.omzet, p: prev.omzet, isMoney: true },
          { name: "Laba Kotor", c: curr.grossProfit, p: prev.grossProfit, isMoney: true },
          { name: "Laba Bersih", c: curr.netProfit, p: prev.netProfit, isMoney: true },
          { name: "Jumlah Transaksi", c: curr.trxCount, p: prev.trxCount, isMoney: false }
        ];
        cmpRows.forEach(function (row) {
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
        return frag;
      }

      function renderServis(curr, prev, bounds) {
        var frag = document.createDocumentFragment();
        var grid = el("div", "kpi-grid");

        var dIn = computeDelta(curr.repairsIn, prev.repairsIn);
        var dDone = computeDelta(curr.repairsDone, prev.repairsDone);
        var dCancel = computeDelta(curr.repairsCanceled, prev.repairsCanceled);
        var doneRate = curr.repairsIn > 0 ? (curr.repairsDone / curr.repairsIn) * 100 : 0;

        grid.appendChild(buildKpiCard("Servis Masuk", numFmt.format(curr.repairsIn) + " unit", dIn, bounds.prevLabel));
        grid.appendChild(buildKpiCard("Servis Selesai", numFmt.format(curr.repairsDone) + " unit", dDone, "Rasio selesai " + pctFmt.format(doneRate) + "%"));
        grid.appendChild(buildKpiCard("Servis Batal / Tidak Bisa", numFmt.format(curr.repairsCanceled) + " unit", dCancel, bounds.prevLabel));
        frag.appendChild(grid);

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
            var revParts: Double = 0.0,
            var revOther: Double = 0.0,
            var discount: Double = 0.0,
            var netRevenue: Double = 0.0,
            var cogs: Double = 0.0,
            var employeePayroll: Double = 0.0,
            var ownerPayroll: Double = 0.0,
            var methodTunai: Double = 0.0,
            var methodTransfer: Double = 0.0,
            var methodEWallet: Double = 0.0,
            var methodKartu: Double = 0.0,
            var repairsIn: Int = 0,
            var repairsDone: Int = 0,
            var repairsCanceled: Int = 0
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
            cashDrawerMovements: List<CashDrawerMovement> = emptyList()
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
                val breakdown = calculateReceiptBreakdown(parseReceiptItems(t.itemsJson))
                bucket.revService += breakdown.serviceRevenue
                bucket.revParts += breakdown.partsRevenue
                bucket.revOther += breakdown.otherRevenue
                bucket.discount += t.discount
                bucket.netRevenue += t.grandTotal
                bucket.cogs += breakdown.cogs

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
                bucketFor(r.createdAt)?.let { it.repairsIn += 1 }
                if (r.status == RepairStatus.SELESAI || r.status == RepairStatus.DIAMBIL) {
                    val doneTs = r.completedAt?.takeIf { it > 0L } ?: r.updatedAt
                    bucketFor(doneTs)?.let { it.repairsDone += 1 }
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
                        put("revParts", acc.revParts)
                        put("revOther", acc.revOther)
                        put("discount", acc.discount)
                        put("netRevenue", acc.netRevenue)
                        put("cogs", acc.cogs)
                        put("byMethod", byMethodObj)
                        put("repairsIn", acc.repairsIn)
                        put("repairsDone", acc.repairsDone)
                        put("repairsCanceled", acc.repairsCanceled)
                        put("expense", 0.0)
                        put("employeePayroll", acc.employeePayroll)
                        put("ownerPayroll", acc.ownerPayroll)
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

            val root = JSONObject().apply {
                put("v", PAYLOAD_VERSION)
                put("generatedAt", nowMillis)
                put("storeName", storeName)
                put("days", daysArray)
                put("snapshot", snapshotObj)
            }
            return root.toString()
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

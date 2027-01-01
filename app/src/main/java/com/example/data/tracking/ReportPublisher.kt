package com.example.data.tracking

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.CashDrawerMovement
import com.example.data.CashDrawerSession
import com.example.data.EmployeeAttendance
import com.example.data.EmployeeRequest
import com.example.data.PaymentStatus
import com.example.data.PayrollConfig
import com.example.data.PointAdjustment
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
import com.example.domain.PayrollCalculationInput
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
        cashDrawerSessions: List<CashDrawerSession> = emptyList(),
        employeeAttendances: List<EmployeeAttendance> = emptyList(),
        employeeRequests: List<EmployeeRequest> = emptyList(),
        payrollConfig: PayrollConfig = PayrollConfig(),
        pointAdjustments: List<PointAdjustment> = emptyList()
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
                employeeAttendances = employeeAttendances,
                employeeRequests = employeeRequests,
                payrollConfig = payrollConfig,
                pointAdjustments = pointAdjustments,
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
            append(REPORT_HTML_SCRIPT_TEKNISI_SLIP)
            append(REPORT_HTML_SCRIPT_TEKNISI)
            append(REPORT_HTML_SCRIPT_INVENTORY)
            append(REPORT_HTML_SCRIPT_TAIL)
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
    .is-clickable {
      cursor: pointer;
      transition: border-color 0.15s ease, box-shadow 0.15s ease, background-color 0.15s ease;
    }
    .is-clickable:hover,
    .is-clickable:focus-visible {
      border-color: var(--accent);
      box-shadow: 0 0 0 2px var(--accent-soft), var(--shadow);
      outline: none;
    }
    .kpi-card.is-selected {
      border-color: var(--accent);
      box-shadow: 0 0 0 2px var(--accent-soft), var(--shadow);
    }
    .bar-btn {
      display: block;
      width: 100%;
      border: 1px solid transparent;
      border-radius: var(--radius-sm);
      background: transparent;
      color: inherit;
      text-align: left;
      padding: 6px 8px;
      margin: 0;
      font: inherit;
      cursor: pointer;
      transition: border-color 0.15s ease, background-color 0.15s ease;
    }
    .bar-btn:hover,
    .bar-btn:focus-visible {
      border-color: var(--accent);
      background: var(--accent-soft);
      outline: none;
    }
    .bar-btn.is-selected {
      border-color: var(--accent);
      background: var(--accent-soft);
    }
    .svc-detail-panel {
      border: 2px solid var(--accent);
      scroll-margin-top: 16px;
    }
    .svc-detail-controls {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      margin-bottom: 10px;
    }
    .svc-detail-search {
      flex: 1 1 220px;
      min-height: 40px;
      border-radius: var(--radius-sm);
      border: 1px solid var(--border);
      background: var(--surface-alt);
      color: var(--text);
      padding: 8px 12px;
      font-size: 13px;
      font-family: inherit;
    }
    .svc-detail-search:focus {
      outline: 2px solid var(--accent-soft);
      border-color: var(--accent);
    }
    .brand-models-box {
      margin-bottom: 12px;
      padding: 10px 12px;
      border-radius: var(--radius-sm);
      background: var(--surface-alt);
      border: 1px solid var(--border);
    }
    .brand-models-title {
      font-size: 11.5px;
      font-weight: 700;
      color: var(--muted);
      margin-bottom: 6px;
      text-transform: uppercase;
      letter-spacing: 0.03em;
    }
    .brand-models-list {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }
    .brand-model-chip {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 4px 10px;
      border-radius: 999px;
      border: 1px solid var(--border);
      background: var(--surface);
      font-size: 12px;
      color: var(--text);
    }
    .brand-model-chip strong {
      color: var(--accent-text);
    }
    .svc-ticket-table {
      min-width: 760px;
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
      .svc-ticket-table {
        min-width: 0;
        width: 100%;
      }
      .svc-ticket-table thead { display: none; }
      .svc-ticket-table tbody,
      .svc-ticket-table tr,
      .svc-ticket-table td { display: block; width: 100%; }
      .svc-ticket-table tr {
        border: 1px solid var(--border);
        border-radius: var(--radius-sm);
        padding: 8px 12px;
        margin-bottom: 10px;
        background: var(--surface-alt);
      }
      .svc-ticket-table td {
        display: flex;
        justify-content: space-between;
        align-items: baseline;
        gap: 10px;
        padding: 3px 0;
        border-bottom: none;
        text-align: right;
        overflow-wrap: anywhere;
      }
      .svc-ticket-table td::before {
        content: attr(data-label);
        font-size: 11px;
        font-weight: 700;
        color: var(--muted);
        text-align: left;
        flex: 0 0 auto;
      }
      .svc-ticket-table tr.clickable-row:hover,
      .svc-ticket-table tr.clickable-row:focus-visible {
        border-color: var(--accent);
        background: var(--accent-soft);
      }
      .svc-ticket-table tr.selected-row {
        border-color: var(--accent);
        background: var(--accent-soft);
      }
      .ticket-detail-grid {
        grid-template-columns: 1fr;
      }
    }
    .svc-ticket-table tbody tr.clickable-row {
      cursor: pointer;
      transition: background 0.14s ease;
    }
    .svc-ticket-table tbody tr.clickable-row:hover td,
    .svc-ticket-table tbody tr.clickable-row:focus-visible td {
      background: var(--accent-soft);
    }
    .svc-ticket-table tbody tr.clickable-row:focus-visible {
      outline: 2px solid var(--accent);
      outline-offset: -2px;
    }
    .svc-ticket-table tbody tr.selected-row td {
      background: var(--accent-soft);
    }
    .ticket-detail-box {
      margin-bottom: 14px;
      padding: 14px;
      border-radius: var(--radius-md);
      border: 1.5px solid var(--accent);
      background: var(--surface-alt);
      scroll-margin-top: 16px;
    }
    .ticket-detail-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      flex-wrap: wrap;
      margin-bottom: 12px;
      padding-bottom: 10px;
      border-bottom: 1px solid var(--border);
    }
    .ticket-detail-head-left {
      display: flex;
      align-items: center;
      gap: 10px;
      flex-wrap: wrap;
      min-width: 0;
    }
    .ticket-detail-code {
      font-size: 15px;
      font-weight: 800;
      color: var(--accent-text);
    }
    .ticket-detail-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
      gap: 10px 14px;
    }
    .ticket-detail-full {
      grid-column: 1 / -1;
    }
    .ticket-parts-list {
      display: flex;
      flex-direction: column;
      gap: 4px;
      margin-top: 4px;
    }
    .ticket-part-row {
      display: flex;
      justify-content: space-between;
      align-items: baseline;
      gap: 10px;
      padding: 6px 10px;
      border-radius: var(--radius-sm);
      background: var(--surface);
      border: 1px solid var(--border);
      font-size: 12.5px;
      flex-wrap: wrap;
    }
    .ticket-part-price {
      font-weight: 700;
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
    }
    .today-grid {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 12px;
      margin-bottom: 14px;
    }
    .today-card {
      background: var(--surface-alt);
      border: 1px solid var(--border);
      border-radius: var(--radius-md);
      padding: 12px 14px;
      min-width: 0;
    }
    .today-card-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      margin-bottom: 8px;
    }
    .today-card-title {
      font-size: 12px;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.03em;
      color: var(--muted);
    }
    .today-card-count {
      font-size: 20px;
      font-weight: 800;
      line-height: 1;
      font-variant-numeric: tabular-nums;
    }
    .today-card.is-masuk { border-top: 3px solid var(--pos); }
    .today-card.is-masuk .today-card-count { color: var(--pos); }
    .today-card.is-belum { border-top: 3px solid var(--warn); }
    .today-card.is-belum .today-card-count { color: var(--warn); }
    .today-card.is-izin { border-top: 3px solid var(--neg); }
    .today-card.is-izin .today-card-count { color: var(--neg); }
    .today-list {
      display: flex;
      flex-direction: column;
      gap: 6px;
      font-size: 12.5px;
    }
    .today-item {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      padding: 5px 8px;
      border-radius: var(--radius-sm);
      background: var(--surface);
      border: 1px solid var(--border);
    }
    .today-item-name {
      font-weight: 600;
      color: var(--text);
      overflow-wrap: anywhere;
      min-width: 0;
    }
    .today-item-meta {
      font-size: 11px;
      color: var(--muted);
      white-space: nowrap;
      flex: 0 0 auto;
    }
    .tech-legend {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      font-size: 12px;
      color: var(--muted);
      margin-bottom: 12px;
    }
    .tech-legend-item {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      font-weight: 600;
    }
    .tech-swatch {
      width: 11px;
      height: 11px;
      border-radius: 3px;
      display: inline-block;
    }
    .swatch-hadir { background: var(--pos); }
    .swatch-telat { background: var(--warn); }
    .swatch-alpha { background: var(--neg); }
    .tech-chart-list {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .tech-chart-row {
      padding: 10px 12px;
      border-radius: var(--radius-sm);
      background: var(--surface-alt);
      border: 1px solid var(--border);
    }
    .tech-chart-name {
      font-size: 13px;
      font-weight: 700;
      color: var(--text);
      margin-bottom: 7px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      flex-wrap: wrap;
    }
    .tech-bar-group {
      display: flex;
      flex-direction: column;
      gap: 5px;
    }
    .tech-bar-line {
      display: grid;
      grid-template-columns: 48px minmax(0, 1fr) 30px;
      align-items: center;
      gap: 8px;
      font-size: 11.5px;
    }
    .tech-bar-lbl {
      color: var(--muted);
      font-weight: 600;
    }
    .tech-bar-track {
      height: 10px;
      border-radius: 999px;
      background: var(--surface);
      border: 1px solid var(--border);
      overflow: hidden;
    }
    .tech-bar-fill {
      height: 100%;
      border-radius: 999px;
      transition: width 0.25s ease;
    }
    .fill-hadir { background: var(--pos); }
    .fill-telat { background: var(--warn); }
    .fill-alpha { background: var(--neg); }
    .tech-bar-num {
      text-align: right;
      font-weight: 700;
      font-variant-numeric: tabular-nums;
      color: var(--text);
    }
    .tech-table {
      min-width: 960px;
    }
    .tech-table tbody tr.tech-row-warn td {
      background: var(--warn-bg);
    }
    .tech-table tbody tr.tech-row-warn td:first-child {
      box-shadow: inset 4px 0 0 var(--warn);
    }
    .tech-table tbody tr.tech-row-danger td {
      background: var(--neg-bg);
    }
    .tech-table tbody tr.tech-row-danger td:first-child {
      box-shadow: inset 4px 0 0 var(--neg);
    }
    .tech-name-cell {
      font-weight: 700;
      color: var(--text);
    }
    .tech-sub {
      font-size: 11px;
      color: var(--muted);
      font-weight: 400;
      margin-top: 2px;
    }
    .tech-prog-wrap {
      min-width: 115px;
    }
    .tech-prog-track {
      height: 7px;
      border-radius: 999px;
      background: var(--surface-alt);
      border: 1px solid var(--border);
      overflow: hidden;
      margin-top: 4px;
    }
    .tech-prog-fill {
      height: 100%;
      border-radius: 999px;
      background: var(--accent);
    }
    .tech-prog-fill.is-done {
      background: var(--pos);
    }
    .tech-pill {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 8px;
      border-radius: 999px;
      font-size: 11px;
      font-weight: 700;
      white-space: nowrap;
      line-height: 1.4;
    }
    .pill-paid { background: var(--pos-bg); color: var(--pos); }
    .pill-closed { background: var(--accent-soft); color: var(--accent-text); }
    .pill-est { background: var(--surface-alt); color: var(--muted); border: 1px solid var(--border); }
    .pill-warn { background: var(--warn-bg); color: var(--warn); border: 1px solid var(--warn); }
    .pill-danger { background: var(--neg-bg); color: var(--neg); border: 1px solid var(--neg); }
    .tech-att-chips {
      display: inline-flex;
      flex-wrap: wrap;
      gap: 4px;
      justify-content: flex-end;
      font-size: 11px;
      font-weight: 700;
      font-variant-numeric: tabular-nums;
    }
    .tech-att-chip {
      padding: 1px 6px;
      border-radius: 6px;
      background: var(--surface-alt);
      border: 1px solid var(--border);
      color: var(--text);
      white-space: nowrap;
    }
    .tech-att-chip.c-h { color: var(--pos); }
    .tech-att-chip.c-t { color: var(--warn); }
    .tech-att-chip.c-a { color: var(--neg); }
    .tech-flag-row {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
      margin-top: 4px;
    }
    @media (max-width: 720px) {
      .today-grid {
        grid-template-columns: 1fr;
      }
    }
    @media (max-width: 640px) {
      .tech-table {
        min-width: 0;
        width: 100%;
      }
      .tech-table thead { display: none; }
      .tech-table tbody,
      .tech-table tr,
      .tech-table td { display: block; width: 100%; }
      .tech-table tr {
        border: 1px solid var(--border);
        border-radius: var(--radius-sm);
        padding: 10px 12px;
        margin-bottom: 10px;
        background: var(--surface-alt);
      }
      .tech-table tbody tr.tech-row-warn {
        border-color: var(--warn);
        border-left: 4px solid var(--warn);
        background: var(--warn-bg);
      }
      .tech-table tbody tr.tech-row-warn td,
      .tech-table tbody tr.tech-row-danger td {
        background: transparent;
        box-shadow: none;
      }
      .tech-table tbody tr.tech-row-danger {
        border-color: var(--neg);
        border-left: 4px solid var(--neg);
        background: var(--neg-bg);
      }
      .tech-table td {
        display: flex;
        justify-content: space-between;
        align-items: flex-start;
        gap: 10px;
        padding: 3px 0;
        border-bottom: none;
        text-align: right;
        overflow-wrap: anywhere;
      }
      .tech-table td::before {
        content: attr(data-label);
        font-size: 11px;
        font-weight: 700;
        color: var(--muted);
        text-align: left;
        flex: 0 0 auto;
      }
      .tech-prog-wrap {
        width: 100%;
        max-width: 190px;
      }
      .tech-flag-row {
        justify-content: flex-end;
      }
    }
    .tech-name-btn {
      background: transparent;
      border: none;
      padding: 0;
      margin: 0;
      font: inherit;
      font-weight: 700;
      color: var(--accent-text);
      text-align: left;
      cursor: pointer;
      text-decoration: none;
    }
    .tech-name-btn:hover,
    .tech-name-btn:focus-visible {
      text-decoration: underline;
      outline: none;
    }
    .tech-table tbody tr.tech-clickable-row {
      cursor: pointer;
    }
    .tech-table tbody tr.tech-clickable-row:hover td {
      filter: brightness(0.97);
    }
    .tech-table tbody tr.tech-clickable-row:focus-visible {
      outline: 2px solid var(--accent);
      outline-offset: -2px;
    }
    .tech-detail-header {
      border: 2px solid var(--accent);
      scroll-margin-top: 16px;
    }
    .tech-detail-title-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      flex-wrap: wrap;
      margin-bottom: 10px;
    }
    .tech-detail-name-wrap {
      display: flex;
      align-items: center;
      gap: 10px;
      flex-wrap: wrap;
      min-width: 0;
    }
    .tech-detail-name {
      font-size: 20px;
      font-weight: 800;
      color: var(--text);
      margin: 0;
    }
    .tech-detail-meta {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 16px;
      font-size: 12.5px;
      color: var(--muted);
      margin-bottom: 12px;
    }
    .tech-detail-table {
      min-width: 560px;
    }
    .tech-detail-table.is-wide {
      min-width: 720px;
    }
    .tech-section-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      flex-wrap: wrap;
      margin-bottom: 8px;
    }
    .tech-total-foot {
      margin-top: 10px;
      padding-top: 8px;
      border-top: 1px dashed var(--border);
      font-size: 12.5px;
      color: var(--muted);
      font-weight: 600;
    }
    .delta-text-pos { color: var(--pos); font-weight: 700; }
    .delta-text-neg { color: var(--neg); font-weight: 700; }
    .tech-detail-table tbody tr.tech-clickable-row {
      cursor: pointer;
      transition: background 0.15s ease, transform 0.1s ease;
    }
    .tech-detail-table tbody tr.tech-clickable-row:hover td {
      background: var(--accent-soft);
    }
    .tech-detail-table tbody tr.tech-clickable-row:focus-visible {
      outline: 2px solid var(--accent);
      outline-offset: -2px;
    }
    .tech-slip-hint {
      font-size: 11px;
      font-weight: 700;
      color: var(--accent-text);
      margin-top: 3px;
    }
    .slip-modal-backdrop {
      position: fixed;
      inset: 0;
      z-index: 1200;
      background: rgba(15, 23, 42, 0.62);
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 14px;
      overflow-y: auto;
    }
    .slip-modal-card {
      width: 100%;
      max-width: 460px;
      max-height: calc(100vh - 28px);
      overflow-y: auto;
      background: var(--surface);
      color: var(--text);
      border: 1px solid var(--border);
      border-top: 5px solid var(--accent);
      border-radius: var(--radius-lg);
      box-shadow: 0 20px 44px rgba(0, 0, 0, 0.28);
      padding: 18px;
    }
    .slip-header {
      padding-bottom: 12px;
      border-bottom: 1px solid var(--border);
      margin-bottom: 12px;
    }
    .slip-store {
      font-size: 12px;
      font-weight: 700;
      color: var(--muted);
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }
    .slip-title {
      font-size: 20px;
      font-weight: 800;
      letter-spacing: 0.03em;
      color: var(--accent-text);
      margin: 2px 0 6px;
    }
    .slip-tech {
      font-size: 16px;
      font-weight: 700;
      color: var(--text);
    }
    .slip-week {
      font-size: 12.5px;
      color: var(--muted);
      margin-top: 2px;
    }
    .slip-list {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .slip-row {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
    }
    .slip-row-left {
      min-width: 0;
      flex: 1 1 auto;
    }
    .slip-row-label {
      font-size: 13.5px;
      font-weight: 600;
      color: var(--text);
    }
    .slip-row-sub {
      font-size: 12px;
      color: var(--muted);
      margin-top: 1px;
      overflow-wrap: anywhere;
    }
    .slip-row-val {
      font-size: 13.5px;
      font-weight: 700;
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
      text-align: right;
    }
    .slip-section-kasbon {
      margin-top: 12px;
      padding-top: 10px;
      border-top: 1px dashed var(--border);
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .slip-kasbon-title {
      font-size: 12px;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.03em;
      color: var(--neg);
    }
    .slip-total-box {
      margin-top: 14px;
      padding: 12px 14px;
      border-radius: var(--radius-md);
      background: var(--accent-soft);
      border: 1px solid var(--border);
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
    }
    .slip-total-label {
      font-size: 15px;
      font-weight: 800;
      letter-spacing: 0.03em;
      color: var(--accent-text);
    }
    .slip-total-val {
      font-size: 20px;
      font-weight: 800;
      font-variant-numeric: tabular-nums;
      color: var(--accent-text);
      white-space: nowrap;
    }
    .slip-status-row {
      margin-top: 12px;
      padding-top: 10px;
      border-top: 1px solid var(--border);
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 10px;
      flex-wrap: wrap;
      font-size: 12.5px;
    }
    .slip-status-right {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      justify-content: flex-end;
    }
    .slip-actions {
      margin-top: 16px;
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
    }
    .slip-actions .btn {
      width: auto;
      flex: 1 1 140px;
      min-height: 48px;
    }
    @media (max-width: 640px) {
      .tech-detail-name { font-size: 18px; }
      .tech-detail-table,
      .tech-detail-table.is-wide {
        min-width: 0;
        width: 100%;
      }
      .tech-detail-table thead { display: none; }
      .tech-detail-table tbody,
      .tech-detail-table tr,
      .tech-detail-table td { display: block; width: 100%; }
      .tech-detail-table tr {
        border: 1px solid var(--border);
        border-radius: var(--radius-sm);
        padding: 8px 12px;
        margin-bottom: 8px;
        background: var(--surface-alt);
      }
      .tech-detail-table tbody tr.tech-clickable-row:hover {
        border-color: var(--accent);
        background: var(--accent-soft);
      }
      .tech-detail-table tbody tr.tech-clickable-row:hover td {
        background: transparent;
      }
      .tech-detail-table td {
        display: flex;
        justify-content: space-between;
        align-items: flex-start;
        gap: 10px;
        padding: 3px 0;
        border-bottom: none;
        text-align: right;
        overflow-wrap: anywhere;
      }
      .tech-detail-table td::before {
        content: attr(data-label);
        font-size: 11px;
        font-weight: 700;
        color: var(--muted);
        text-align: left;
        flex: 0 0 auto;
      }
      .slip-modal-card { padding: 15px; }
      .slip-total-val { font-size: 18px; }
      .inv-table {
        min-width: 0;
        width: 100%;
      }
      .inv-table thead { display: none; }
      .inv-table tbody,
      .inv-table tr,
      .inv-table td { display: block; width: 100%; }
      .inv-table tr {
        border: 1px solid var(--border);
        border-radius: var(--radius-sm);
        padding: 10px 12px;
        margin-bottom: 10px;
        background: var(--surface-alt);
      }
      .inv-table tbody tr.inv-row-warn {
        background: var(--warn-bg);
        border-color: var(--warn);
        border-left: 4px solid var(--warn);
      }
      .inv-table tbody tr.inv-row-danger {
        background: var(--neg-bg);
        border-color: var(--neg);
        border-left: 4px solid var(--neg);
      }
      .inv-table tbody tr.inv-row-warn td,
      .inv-table tbody tr.inv-row-danger td {
        background: transparent;
        box-shadow: none;
      }
      .inv-table td {
        display: flex;
        justify-content: space-between;
        align-items: baseline;
        gap: 10px;
        padding: 4px 0;
        border-bottom: none;
        text-align: right;
        white-space: normal;
        overflow-wrap: anywhere;
      }
      .inv-table td::before {
        content: attr(data-label);
        font-size: 11px;
        font-weight: 700;
        color: var(--muted);
        text-align: left;
        flex: 0 0 auto;
      }
      .inv-rank-table,
      .inv-dead-table,
      .inv-hist-table {
        min-width: 0;
        width: 100%;
      }
      .inv-rank-table thead,
      .inv-dead-table thead,
      .inv-hist-table thead { display: none; }
      .inv-rank-table tbody,
      .inv-rank-table tr,
      .inv-rank-table td,
      .inv-dead-table tbody,
      .inv-dead-table tr,
      .inv-dead-table td,
      .inv-hist-table tbody,
      .inv-hist-table tr,
      .inv-hist-table td { display: block; width: 100%; }
      .inv-rank-table tr,
      .inv-dead-table tr,
      .inv-hist-table tr {
        border: 1px solid var(--border);
        border-radius: var(--radius-sm);
        padding: 10px 12px;
        margin-bottom: 10px;
        background: var(--surface-alt);
      }
      .inv-rank-table td,
      .inv-dead-table td,
      .inv-hist-table td {
        display: flex;
        justify-content: space-between;
        align-items: baseline;
        gap: 10px;
        padding: 3px 0;
        border-bottom: none;
        text-align: right;
        white-space: normal;
        overflow-wrap: anywhere;
      }
      .inv-rank-table td::before,
      .inv-dead-table td::before,
      .inv-hist-table td::before {
        content: attr(data-label);
        font-size: 11px;
        font-weight: 700;
        color: var(--muted);
        text-align: left;
        flex: 0 0 auto;
      }
      .inv-detail-meta-grid {
        grid-template-columns: 1fr;
      }
    }
    .inv-badge-inactive {
      display: inline-block;
      padding: 2px 8px;
      border-radius: 999px;
      font-size: 11px;
      font-weight: 700;
      background: var(--surface-alt);
      color: var(--muted);
      border: 1px dashed var(--border);
      white-space: nowrap;
    }
    .inv-inactive-box {
      padding: 16px;
      border-radius: var(--radius-md);
      border: 1px dashed var(--border);
      background: var(--surface-alt);
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .inv-inactive-title {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      font-size: 13.5px;
      font-weight: 700;
      color: var(--text);
    }
    .inv-toolbar {
      display: flex;
      flex-direction: column;
      gap: 10px;
      margin-bottom: 12px;
    }
    .inv-search-row {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      align-items: center;
    }
    .inv-filter-groups {
      display: flex;
      flex-wrap: wrap;
      gap: 10px 18px;
      align-items: center;
    }
    .inv-filter-group {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      align-items: center;
    }
    .inv-filter-lbl {
      font-size: 12px;
      font-weight: 700;
      color: var(--muted);
      margin-right: 2px;
    }
    .chip-btn.is-warn-active {
      background: var(--warn);
      border-color: var(--warn);
      color: #ffffff;
    }
    .chip-btn.is-danger-active {
      background: var(--neg);
      border-color: var(--neg);
      color: #ffffff;
    }
    .chip-btn.is-inactive {
      opacity: 0.72;
      cursor: not-allowed;
      border-style: dashed;
      color: var(--muted);
    }
    .inv-table {
      min-width: 1040px;
    }
    .inv-table tbody tr.inv-row-warn td {
      background: var(--warn-bg);
    }
    .inv-table tbody tr.inv-row-warn td:first-child {
      box-shadow: inset 4px 0 0 var(--warn);
    }
    .inv-table tbody tr.inv-row-danger td {
      background: var(--neg-bg);
    }
    .inv-table tbody tr.inv-row-danger td:first-child {
      box-shadow: inset 4px 0 0 var(--neg);
    }
    .inv-name-main {
      font-weight: 700;
      color: var(--text);
      white-space: normal;
      min-width: 150px;
    }
    .inv-sub {
      font-size: 11px;
      color: var(--muted);
      font-weight: 500;
      margin-top: 2px;
      white-space: normal;
    }
    .inv-cap-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
      gap: 10px;
    }
    .inv-cap-item {
      padding: 10px 12px;
      border-radius: var(--radius-sm);
      border: 1px solid var(--border);
      background: var(--surface-alt);
      font-size: 12.5px;
    }
    .inv-cap-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      margin-bottom: 4px;
      font-weight: 700;
    }
    .inv-rank-table {
      min-width: 660px;
    }
    .inv-dead-table {
      min-width: 560px;
    }
    .inv-hist-table {
      min-width: 480px;
    }
    .inv-table tbody tr.inv-clickable-row,
    .inv-rank-table tbody tr.inv-clickable-row,
    .inv-dead-table tbody tr.inv-clickable-row {
      cursor: pointer;
      transition: background 0.14s ease;
    }
    .inv-table tbody tr.inv-clickable-row:hover td,
    .inv-table tbody tr.inv-clickable-row:focus-visible td,
    .inv-rank-table tbody tr.inv-clickable-row:hover td,
    .inv-rank-table tbody tr.inv-clickable-row:focus-visible td,
    .inv-dead-table tbody tr.inv-clickable-row:hover td,
    .inv-dead-table tbody tr.inv-clickable-row:focus-visible td {
      background: var(--accent-soft);
    }
    .inv-table tbody tr.inv-clickable-row:focus-visible,
    .inv-rank-table tbody tr.inv-clickable-row:focus-visible,
    .inv-dead-table tbody tr.inv-clickable-row:focus-visible {
      outline: 2px solid var(--accent);
      outline-offset: -2px;
    }
    .inv-badge-est {
      display: inline-block;
      margin-left: 6px;
      padding: 1px 6px;
      border-radius: 999px;
      font-size: 10.5px;
      font-weight: 700;
      background: var(--warn-bg);
      color: var(--warn);
      border: 1px solid var(--warn);
      vertical-align: middle;
      white-space: nowrap;
    }
    .inv-rank-card-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      margin-bottom: 8px;
    }
    .inv-showall-wrap {
      margin-top: 10px;
      display: flex;
      justify-content: flex-end;
    }
    .inv-detail-header {
      border: 2px solid var(--accent);
      scroll-margin-top: 16px;
    }
    .inv-detail-meta-grid {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 10px;
      margin: 12px 0;
    }
    .inv-meta-box {
      padding: 10px 12px;
      border-radius: var(--radius-sm);
      border: 1px solid var(--border);
      background: var(--surface-alt);
    }
    .inv-meta-lbl {
      font-size: 11px;
      font-weight: 700;
      color: var(--muted);
      text-transform: uppercase;
      letter-spacing: 0.03em;
      margin-bottom: 4px;
    }
    .inv-meta-val {
      font-size: 13.5px;
      font-weight: 700;
      color: var(--text);
      overflow-wrap: anywhere;
    }
    .inv-rank-stack {
      display: flex;
      flex-direction: column;
      gap: 14px;
      margin-bottom: 14px;
    }
    .inv-rank-stack .card {
      margin-bottom: 0;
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
        <button type="button" class="chip-btn" data-period="week">Minggu ini</button>
        <button type="button" class="chip-btn" data-period="prev_week">Minggu lalu</button>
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
      <button type="button" class="tab-btn" data-tab="teknisi">Teknisi</button>
      <button type="button" class="tab-btn" data-tab="stok">Stok &amp; Piutang</button>
      <button type="button" class="tab-btn" data-tab="inventory">Inventory</button>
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
        expandedOldestIdx: null,
        oldestSavedScrollY: 0,
        oldestScrollPending: false,
        oldestRestoreScrollY: null,
        serviceDetail: null,
        serviceDetailSearch: "",
        serviceDetailScrollPending: false,
        serviceDetailSavedScrollY: 0,
        selectedTicket: null,
        selectedTicketScrollPending: false,
        serviceDetailRestoreScrollY: null,
        selectedTechKey: null,
        techSavedScrollY: 0,
        techDetailScrollPending: false,
        techRestoreScrollY: null,
        invSearch: "",
        invCondFilter: "all",
        selectedInvPartId: null,
        invSavedScrollY: 0,
        invDetailScrollPending: false,
        invRestoreScrollY: null,
        invRetailShowAll: false,
        invServiceShowAll: false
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

      function getWorkWeekBoundsForKey(key) {
        var dt = parseDateKey(key) || new Date();
        var dow = dt.getDay();
        var backToMon = (dow === 0) ? 6 : (dow - 1);
        var monDt = new Date(dt.getFullYear(), dt.getMonth(), dt.getDate() - backToMon);
        var mondayKey = fmtDateKey(monDt);
        var saturdayKey = addDaysToKey(mondayKey, 5);
        var sundayKey = addDaysToKey(mondayKey, 6);
        return {
          weekCode: "W-" + mondayKey,
          mondayKey: mondayKey,
          saturdayKey: saturdayKey,
          sundayKey: sundayKey,
          dow: dow
        };
      }

      function isSundayDateKey(key) {
        var dt = parseDateKey(key);
        return dt ? dt.getDay() === 0 : false;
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
        state.oldestScrollPending = false;
        state.oldestRestoreScrollY = null;
        state.serviceDetail = null;
        state.serviceDetailSearch = "";
        state.serviceDetailScrollPending = false;
        state.selectedTicket = null;
        state.selectedTicketScrollPending = false;
        state.serviceDetailRestoreScrollY = null;
        state.selectedTechKey = null;
        state.techSavedScrollY = 0;
        state.techDetailScrollPending = false;
        state.techRestoreScrollY = null;
        state.invSearch = "";
        state.invCondFilter = "all";
        state.selectedInvPartId = null;
        state.invSavedScrollY = 0;
        state.invDetailScrollPending = false;
        state.invRestoreScrollY = null;
        state.invRetailShowAll = false;
        state.invServiceShowAll = false;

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
        state.oldestScrollPending = false;
        state.oldestRestoreScrollY = null;
        state.serviceDetail = null;
        state.serviceDetailSearch = "";
        state.serviceDetailScrollPending = false;
        state.selectedTicket = null;
        state.selectedTicketScrollPending = false;
        state.serviceDetailRestoreScrollY = null;
        state.selectedTechKey = null;
        state.techSavedScrollY = 0;
        state.techDetailScrollPending = false;
        state.techRestoreScrollY = null;
        state.invSearch = "";
        state.invCondFilter = "all";
        state.selectedInvPartId = null;
        state.invSavedScrollY = 0;
        state.invDetailScrollPending = false;
        state.invRestoreScrollY = null;
        state.invRetailShowAll = false;
        state.invServiceShowAll = false;
        if (typeof closeSlipGajiModal === "function") closeSlipGajiModal();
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
        } else if (state.period === "week") {
          var currWk = getWorkWeekBoundsForKey(todayKey);
          start = currWk.mondayKey;
          end = todayKey;
          prevStart = addDaysToKey(start, -7);
          prevEnd = addDaysToKey(todayKey, -7);
          label = "Minggu ini";
          prevLabel = prevStart === prevEnd
            ? fmtHumanDate(prevStart)
            : (fmtShortDate(prevStart) + " - " + fmtHumanDate(prevEnd));
        } else if (state.period === "prev_week") {
          var thisWk = getWorkWeekBoundsForKey(todayKey);
          start = addDaysToKey(thisWk.mondayKey, -7);
          end = addDaysToKey(start, 6);
          prevStart = addDaysToKey(start, -7);
          prevEnd = addDaysToKey(end, -7);
          label = "Minggu lalu";
          prevLabel = fmtShortDate(prevStart) + " - " + fmtHumanDate(prevEnd);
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
        if (!count || count <= 0 || !Number.isFinite(ms)) return "Belum ada data";
        var avgMs = ms / count;
        var mins = avgMs / 60000;
        if (mins < 60) return numFmt.format(Math.max(1, Math.round(mins))) + " menit";
        var hours = mins / 60;
        if (hours < 24) return pctFmt.format(hours) + " jam";
        return pctFmt.format(hours / 24) + " hari";
      }

      function endOfDayMillis(dateKey) {
        var dt = parseDateKey(dateKey);
        if (!dt) return 0;
        dt.setHours(23, 59, 59, 999);
        return dt.getTime();
      }

      function computePreviousEndIssueCounts(prevEndDateKey) {
        var all = Array.isArray(state.data && state.data.serviceTickets) ? state.data.serviceTickets : [];
        if (!prevEndDateKey || all.length === 0) return { hasData: false };
        var cutoffTs = endOfDayMillis(prevEndDateKey);
        if (!cutoffTs) return { hasData: false };

        var minHistoryTs = 0;
        var existedAtCutoff = 0;
        var withHistoryAtCutoff = 0;
        var overdue = 0, waitingParts = 0, waitingConfirm = 0, unpicked = 0, antri = 0;
        var overdueMs = 3 * 86400000;
        var nonActive = { SELESAI: true, DIAMBIL: true, DIBATALKAN: true, TIDAK_BISA: true };

        for (var i = 0; i < all.length; i++) {
          var t = all[i];
          var hist = Array.isArray(t.history) ? t.history : [];
          var statusAtCutoff = null;
          for (var j = 0; j < hist.length; j++) {
            var ht = Number(hist[j].t) || 0;
            if (ht > 0 && (minHistoryTs === 0 || ht < minHistoryTs)) minHistoryTs = ht;
            if (ht > 0 && ht <= cutoffTs) {
              statusAtCutoff = String(hist[j].s || "");
            }
          }
          var createdAt = Number(t.createdAt) || 0;
          if (createdAt > 0 && createdAt <= cutoffTs) {
            existedAtCutoff += 1;
            if (statusAtCutoff) {
              withHistoryAtCutoff += 1;
              var isAct = !nonActive[statusAtCutoff];
              if (isAct && (cutoffTs - createdAt) > overdueMs) overdue += 1;
              if (isAct && statusAtCutoff === "MENUNGGU_SPAREPART") waitingParts += 1;
              if (isAct && statusAtCutoff === "KONFIRMASI") waitingConfirm += 1;
              if (statusAtCutoff === "SELESAI") unpicked += 1;
              if (isAct && statusAtCutoff === "ANTRI") antri += 1;
            }
          }
        }

        if (minHistoryTs === 0 || cutoffTs < minHistoryTs) return { hasData: false };
        if (existedAtCutoff > 0 && withHistoryAtCutoff === 0) return { hasData: false };
        if (existedAtCutoff > 0 && (withHistoryAtCutoff / existedAtCutoff) < 0.5) return { hasData: false };
        return {
          hasData: true,
          overdue: overdue,
          waitingParts: waitingParts,
          waitingConfirm: waitingConfirm,
          unpicked: unpicked,
          antri: antri
        };
      }

      function buildWaitingPartList() {
        var all = Array.isArray(state.data && state.data.serviceTickets) ? state.data.serviceTickets : [];
        var map = Object.create(null);
        var order = [];
        all.forEach(function (t) {
          if (!(t.isActive === true && t.status === "MENUNGGU_SPAREPART")) return;
          var raw = String(t.waitingPartName || "").trim();
          var key = raw.toLowerCase();
          var disp = raw || "(Nama belum diisi)";
          if (!map[key]) {
            map[key] = { key: key, name: disp, count: 0 };
            order.push(key);
          }
          map[key].count += 1;
        });
        var list = order.map(function (k) { return map[k]; });
        list.sort(function (a, b) {
          if (b.count !== a.count) return b.count - a.count;
          return a.name.localeCompare(b.name, "id");
        });
        return list;
      }

      function buildStageBottleneckCard(stageStats) {
        var card = el("div", "card");
        var defs = [
          { key: "antri_check", label: "Antri Pengecekan", sub: "ANTRI, DIAGNOSA" },
          { key: "process", label: "Proses Servis", sub: "DISETUJUI, DIKERJAKAN" },
          { key: "waiting_parts", label: "Menunggu Sparepart", sub: "MENUNGGU_SPAREPART" },
          { key: "waiting_confirm", label: "Menunggu Konfirmasi", sub: "KONFIRMASI" },
          { key: "ready_pickup", label: "Siap Diambil", sub: "SELESAI → Diambil" }
        ];
        var stats = stageStats && typeof stageStats === "object" ? stageStats : {};
        var maxAvgMs = 0;
        var slowestLabel = "";
        var anyData = false;
        var rows = defs.map(function (d) {
          var s = stats[d.key] || {};
          var sumMs = Number(s.sumMs) || 0;
          var cnt = Number(s.count) || 0;
          var avgMs = (cnt > 0 && sumMs > 0) ? (sumMs / cnt) : 0;
          if (cnt > 0) {
            anyData = true;
            if (avgMs > maxAvgMs) {
              maxAvgMs = avgMs;
              slowestLabel = d.label;
            }
          }
          return { key: d.key, label: d.label, sub: d.sub, sumMs: sumMs, count: cnt, avgMs: avgMs };
        });

        var head = el("div", "card-title");
        head.appendChild(el("span", null, "Macetnya di Tahap Mana"));
        head.appendChild(el("span", "muted-note", anyData && slowestLabel ? ("Terlama: " + slowestLabel) : "Belum ada data"));
        card.appendChild(head);

        if (!anyData) {
          card.appendChild(el("p", "muted-note", "Belum ada data riwayat status yang cukup."));
          return card;
        }

        var list = el("div", "method-list");
        rows.forEach(function (r) {
          var wrap = el("div", "method-item");
          var top = el("div", "method-head");
          var nameWrap = el("span");
          nameWrap.appendChild(el("span", null, r.label));
          nameWrap.appendChild(el("span", "muted-note", " · " + r.sub));
          top.appendChild(nameWrap);
          if (r.count > 0) {
            top.appendChild(el("span", null, fmtDurationMs(r.sumMs, r.count) + " (" + numFmt.format(r.count) + " unit)"));
          } else {
            top.appendChild(el("span", "muted-note", "Belum ada data"));
          }
          wrap.appendChild(top);
          var track = el("div", "bar-track");
          var fill = el("div", "bar-fill");
          if (r.count > 0 && maxAvgMs > 0) {
            fill.style.width = Math.max(3, (r.avgMs / maxAvgMs) * 100).toFixed(1) + "%";
            fill.style.background = (r.avgMs === maxAvgMs) ? "var(--neg)" : "var(--accent)";
          } else {
            fill.style.width = "0%";
          }
          track.appendChild(fill);
          wrap.appendChild(track);
          list.appendChild(wrap);
        });
        card.appendChild(list);
        return card;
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

      function buildHorizontalBarCard(titleText, noteText, entries, emptyText, barColor, onItemClick, selectedName) {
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
          var itemKey = (item.key !== undefined && item.key !== null) ? item.key : item.name;
          var isSel = onItemClick && selectedName !== null && selectedName !== undefined && selectedName === itemKey;
          var wrap = onItemClick
            ? el("button", "bar-btn" + (isSel ? " is-selected" : ""))
            : el("div", "method-item");
          if (onItemClick) {
            wrap.type = "button";
            wrap.setAttribute("aria-pressed", isSel ? "true" : "false");
            wrap.addEventListener("click", function () { onItemClick(itemKey); });
          }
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

      function makeCardClickable(card, isSelected, onToggle) {
        card.classList.add("is-clickable");
        if (isSelected) card.classList.add("is-selected");
        card.setAttribute("role", "button");
        card.setAttribute("tabindex", "0");
        card.setAttribute("aria-pressed", isSelected ? "true" : "false");
        card.addEventListener("click", onToggle);
        card.addEventListener("keydown", function (e) {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            onToggle();
          }
        });
        return card;
      }

      function isServiceDetailSelected(type, key) {
        return !!(state.serviceDetail && state.serviceDetail.type === type && state.serviceDetail.key === key);
      }

      function toggleServiceDetail(type, key) {
        if (isServiceDetailSelected(type, key)) {
          state.serviceDetail = null;
          state.serviceDetailSearch = "";
          state.serviceDetailScrollPending = false;
          state.selectedTicket = null;
          state.selectedTicketScrollPending = false;
          state.serviceDetailRestoreScrollY = null;
        } else {
          state.serviceDetail = { type: type, key: key };
          state.serviceDetailSearch = "";
          state.serviceDetailScrollPending = true;
          state.selectedTicket = null;
          state.selectedTicketScrollPending = false;
          state.serviceDetailRestoreScrollY = null;
        }
        render();
      }

      function hasNonEmptyText(v) {
        return v !== null && v !== undefined && String(v).trim().length > 0;
      }

      function buildTicketDetailView(ticket, onBack, shouldScroll) {
        var box = el("div", "ticket-detail-box");
        var head = el("div", "ticket-detail-head");
        var left = el("div", "ticket-detail-head-left");

        var backBtn = el("button", "btn btn-outline", "← Kembali");
        backBtn.type = "button";
        backBtn.style.minHeight = "36px";
        backBtn.style.padding = "6px 12px";
        backBtn.style.fontSize = "12.5px";
        backBtn.addEventListener("click", onBack);
        left.appendChild(backBtn);

        if (hasNonEmptyText(ticket.serviceId)) {
          left.appendChild(el("span", "ticket-detail-code", String(ticket.serviceId).trim()));
        } else {
          left.appendChild(el("span", "ticket-detail-code", "Detail Tiket"));
        }
        if (ticket.isWarrantyClaim === true) {
          left.appendChild(el("span", "delta delta-neu", "Klaim Garansi"));
        }
        head.appendChild(left);

        var stLabel = hasNonEmptyText(ticket.statusLabel) ? ticket.statusLabel : (ticket.status || "");
        if (hasNonEmptyText(stLabel)) {
          head.appendChild(el("span", "delta delta-neu", String(stLabel).trim()));
        }
        box.appendChild(head);

        var grid = el("div", "ticket-detail-grid");
        function addField(label, value, fullWidth) {
          if (!hasNonEmptyText(value)) return;
          var item = el("div", fullWidth ? "ticket-detail-full" : null);
          item.appendChild(el("div", "detail-item-label", label));
          item.appendChild(el("div", "detail-item-val", String(value).trim()));
          grid.appendChild(item);
        }

        var statusDisplay = stLabel;
        if (ticket.status === "MENUNGGU_SPAREPART" && hasNonEmptyText(ticket.waitingPartName)) {
          statusDisplay = statusDisplay + " (Part: " + String(ticket.waitingPartName).trim() + ")";
        }
        var createdMs = Number(ticket.createdAt) || 0;
        var completedMs = Number(ticket.completedAt) || 0;
        var pickedUpMs = Number(ticket.pickedUpAt) || 0;
        var serviceFeeVal = Number(ticket.serviceFee) || 0;
        var totalPriceVal = Number(ticket.totalPrice) || 0;
        var dpVal = Number(ticket.downPayment) || 0;
        var ageDaysVal = ticket.ageDays;

        addField("Kode Tiket", ticket.serviceId, false);
        addField("Nama", ticket.customerName, false);
        addField("HP", ticket.deviceModel, false);
        addField("IMEI", ticket.imei, false);
        addField("Keluhan", ticket.damageDescription, true);
        addField("Jenis Servis", ticket.jenisServis, false);
        addField("Teknisi", ticket.technicianName, false);
        addField("Status", statusDisplay, false);
        addField("Tanggal Masuk", createdMs > 0 ? fmtDateTime(createdMs) : "", false);
        addField("Selesai", completedMs > 0 ? fmtDateTime(completedMs) : "", false);
        addField("Diambil", pickedUpMs > 0 ? fmtDateTime(pickedUpMs) : "", false);
        if (createdMs > 0 && ageDaysVal !== null && ageDaysVal !== undefined && Number.isFinite(Number(ageDaysVal))) {
          addField("Umur", numFmt.format(Number(ageDaysVal)) + " hari", false);
        }

        var parts = Array.isArray(ticket.parts) ? ticket.parts : [];
        if (parts.length > 0) {
          var partWrap = el("div", "ticket-detail-full");
          partWrap.appendChild(el("div", "detail-item-label", "Sparepart"));
          var pList = el("div", "ticket-parts-list");
          parts.forEach(function (p) {
            var pName = hasNonEmptyText(p && p.name) ? String(p.name).trim() : "";
            var pQty = Number(p && p.qty) || 1;
            var pSell = Number(p && p.sellPrice) || 0;
            if (!pName) return;
            var row = el("div", "ticket-part-row");
            row.appendChild(el("span", null, pName + " × " + numFmt.format(pQty)));
            if (pSell > 0) {
              row.appendChild(el("span", "ticket-part-price", fmtRp(pSell * pQty)));
            }
            pList.appendChild(row);
          });
          if (pList.children.length > 0) {
            partWrap.appendChild(pList);
            grid.appendChild(partWrap);
          }
        }

        if (serviceFeeVal > 0) addField("Jasa", fmtRp(serviceFeeVal), false);
        if (totalPriceVal > 0) addField("Total", fmtRp(totalPriceVal), false);
        if (dpVal > 0) addField("DP", fmtRp(dpVal), false);
        addField("Catatan", ticket.notes, true);

        box.appendChild(grid);

        if (shouldScroll) {
          setTimeout(function () {
            if (box.scrollIntoView) box.scrollIntoView({ behavior: "smooth", block: "start" });
          }, 0);
        }
        return box;
      }

      function getServiceDetailSpec(detail, bounds) {
        var all = Array.isArray(state.data && state.data.serviceTickets) ? state.data.serviceTickets : [];
        var title = "Detail Unit";
        var note = "";
        var predicate = function () { return false; };
        var isBrand = detail.type === "brand";
        var isWaitingPart = detail.type === "waiting_part";

        if (isBrand) {
          title = "Merk HP: " + detail.key;
          note = fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end);
          predicate = function (t) {
            return t.createdDate && t.createdDate >= bounds.start && t.createdDate <= bounds.end && t.brand === detail.key;
          };
        } else if (isWaitingPart) {
          var partKey = String(detail.key || "").trim().toLowerCase();
          var partLabel = partKey ? detail.key : "(Nama belum diisi)";
          all.forEach(function (t) {
            if (t.isActive === true && t.status === "MENUNGGU_SPAREPART") {
              var raw = String(t.waitingPartName || "").trim();
              if (raw.toLowerCase() === partKey && raw) partLabel = raw;
            }
          });
          title = "Menunggu Part: " + partLabel;
          note = "Saat ini · tidak mengikuti filter";
          predicate = function (t) {
            return t.isActive === true && t.status === "MENUNGGU_SPAREPART" &&
              String(t.waitingPartName || "").trim().toLowerCase() === partKey;
          };
        } else {
          switch (detail.key) {
            case "in":
              title = "Unit Masuk";
              note = fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end);
              predicate = function (t) { return t.createdDate && t.createdDate >= bounds.start && t.createdDate <= bounds.end; };
              break;
            case "done":
              title = "Unit Selesai";
              note = fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end);
              predicate = function (t) { return t.doneDate && t.doneDate >= bounds.start && t.doneDate <= bounds.end; };
              break;
            case "active":
              title = "Masih Proses (Antrian Aktif)";
              note = "Saat ini · tidak mengikuti filter";
              predicate = function (t) { return t.isActive === true; };
              break;
            case "canceled":
              title = "Batal / Tidak Bisa";
              note = fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end);
              predicate = function (t) { return t.cancelDate && t.cancelDate >= bounds.start && t.cancelDate <= bounds.end; };
              break;
            case "avg_duration":
              title = "Unit Selesai (Rata-rata Pengerjaan)";
              note = fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end);
              predicate = function (t) {
                return t.doneDate && t.doneDate >= bounds.start && t.doneDate <= bounds.end && t.hasDuration === true;
              };
              break;
            case "overdue":
              title = "Overdue (>3 hari)";
              note = "Saat ini · tidak mengikuti filter";
              predicate = function (t) { return t.isOverdue === true; };
              break;
            case "waiting_parts":
              title = "Menunggu Sparepart";
              note = "Saat ini · tidak mengikuti filter";
              predicate = function (t) { return t.isActive === true && t.status === "MENUNGGU_SPAREPART"; };
              break;
            case "waiting_confirm":
              title = "Menunggu Konfirmasi";
              note = "Saat ini · tidak mengikuti filter";
              predicate = function (t) { return t.isActive === true && t.status === "KONFIRMASI"; };
              break;
            case "unpicked":
              title = "Selesai Belum Diambil";
              note = "Saat ini · tidak mengikuti filter";
              predicate = function (t) { return t.status === "SELESAI"; };
              break;
            case "antri":
              title = "Antri";
              note = "Saat ini · tidak mengikuti filter";
              predicate = function (t) { return t.isActive === true && t.status === "ANTRI"; };
              break;
            case "warranty":
              title = "Klaim Garansi";
              note = fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end);
              predicate = function (t) {
                return t.createdDate && t.createdDate >= bounds.start && t.createdDate <= bounds.end && t.isWarrantyClaim === true;
              };
              break;
          }
        }

        var items = all.filter(predicate);
        items.sort(function (a, b) {
          var da = Number(a.createdAt) || 0;
          var db = Number(b.createdAt) || 0;
          if (da !== db) return da - db;
          return String(a.serviceId || "").localeCompare(String(b.serviceId || ""), "id");
        });
        return { title: title, note: note, items: items, isBrand: isBrand };
      }

      function buildServiceDetailPanel(detail, bounds) {
        var hasTickets = Array.isArray(state.data && state.data.serviceTickets);
        var spec = getServiceDetailSpec(detail, bounds);

        var panel = el("div", "card svc-detail-panel");
        var head = el("div", "card-title");
        var titleWrap = el("div");
        titleWrap.appendChild(el("span", null, spec.title + " "));
        var countBadge = el("span", "muted-note", numFmt.format(spec.items.length) + " unit");
        titleWrap.appendChild(countBadge);
        if (spec.note) {
          var subLine = el("div", "muted-note", spec.note);
          subLine.style.fontWeight = "500";
          subLine.style.marginTop = "2px";
          titleWrap.appendChild(subLine);
        }
        head.appendChild(titleWrap);

        var closeBtn = el("button", "btn btn-outline", "Tutup");
        closeBtn.type = "button";
        closeBtn.style.minHeight = "36px";
        closeBtn.style.padding = "6px 14px";
        closeBtn.style.fontSize = "12.5px";
        closeBtn.addEventListener("click", function () {
          state.serviceDetail = null;
          state.serviceDetailSearch = "";
          state.serviceDetailScrollPending = false;
          state.selectedTicket = null;
          state.selectedTicketScrollPending = false;
          state.serviceDetailRestoreScrollY = null;
          render();
        });
        head.appendChild(closeBtn);
        panel.appendChild(head);

        if (!hasTickets) {
          panel.appendChild(el("p", "muted-note", "Terbitkan ulang laporan dari aplikasi agar daftar unit detail tersedia."));
          return panel;
        }

        if (state.selectedTicket) {
          var scrollDet = state.selectedTicketScrollPending;
          state.selectedTicketScrollPending = false;
          panel.appendChild(buildTicketDetailView(
            state.selectedTicket,
            function () {
              state.selectedTicket = null;
              state.selectedTicketScrollPending = false;
              state.serviceDetailRestoreScrollY = state.serviceDetailSavedScrollY;
              render();
            },
            scrollDet
          ));
        }

        // 5. Detail merk HP juga menampilkan jumlah per tipe
        if (spec.isBrand && spec.items.length > 0) {
          var modelMap = Object.create(null);
          var modelOrder = [];
          spec.items.forEach(function (t) {
            var disp = String(t.deviceModel || "").trim() || "Tidak diketahui";
            var key = disp.toLowerCase();
            if (!modelMap[key]) {
              modelMap[key] = { name: disp, count: 0 };
              modelOrder.push(key);
            }
            modelMap[key].count += 1;
          });
          var modelList = modelOrder.map(function (k) { return modelMap[k]; });
          modelList.sort(function (a, b) {
            if (b.count !== a.count) return b.count - a.count;
            return a.name.localeCompare(b.name, "id");
          });

          var mbBox = el("div", "brand-models-box");
          mbBox.appendChild(el("div", "brand-models-title", "Jumlah per Tipe (" + numFmt.format(modelList.length) + " tipe)"));
          var mbList = el("div", "brand-models-list");
          modelList.forEach(function (m) {
            var chip = el("span", "brand-model-chip");
            chip.appendChild(el("span", null, m.name));
            chip.appendChild(el("strong", null, numFmt.format(m.count)));
            mbList.appendChild(chip);
          });
          mbBox.appendChild(mbList);
          panel.appendChild(mbBox);
        }

        var ctrl = el("div", "svc-detail-controls");
        var searchInput = el("input", "svc-detail-search");
        searchInput.type = "search";
        searchInput.placeholder = "Cari kode tiket, nama, HP, keluhan, teknisi, status...";
        searchInput.value = state.serviceDetailSearch || "";
        ctrl.appendChild(searchInput);
        panel.appendChild(ctrl);

        var wrap = el("div", "table-wrap");
        var tbl = el("table", "svc-ticket-table");
        var thead = el("thead");
        var hr = el("tr");
        ["Kode Tiket", "Nama", "HP", "Keluhan", "Teknisi", "Status", "Tgl Masuk", "Umur"].forEach(function (h, idx) {
          hr.appendChild(el("th", idx === 7 ? "num" : null, h));
        });
        thead.appendChild(hr);
        tbl.appendChild(thead);
        var tbody = el("tbody");
        tbl.appendChild(tbody);
        wrap.appendChild(tbl);
        panel.appendChild(wrap);

        var emptyNote = el("p", "muted-note", "");
        emptyNote.style.marginTop = "8px";
        panel.appendChild(emptyNote);

        function paintRows() {
          var q = String(state.serviceDetailSearch || "").trim().toLowerCase();
          var filtered = !q ? spec.items : spec.items.filter(function (t) {
            var hay = [
              t.serviceId, t.customerName, t.deviceModel, t.damageDescription,
              t.technicianName, t.statusLabel, t.status, t.createdDate
            ].join(" ").toLowerCase();
            return hay.indexOf(q) !== -1;
          });
          countBadge.textContent = q
            ? (numFmt.format(filtered.length) + " dari " + numFmt.format(spec.items.length) + " unit")
            : (numFmt.format(spec.items.length) + " unit");

          tbody.textContent = "";
          if (filtered.length === 0) {
            wrap.classList.add("hidden");
            emptyNote.classList.remove("hidden");
            emptyNote.textContent = spec.items.length === 0
              ? "Tidak ada unit pada kategori ini."
              : "Tidak ada unit yang cocok dengan pencarian.";
            return;
          }
          wrap.classList.remove("hidden");
          emptyNote.classList.add("hidden");

          filtered.forEach(function (t) {
            var isSelRow = state.selectedTicket &&
              state.selectedTicket.serviceId === t.serviceId &&
              state.selectedTicket.createdAt === t.createdAt;
            var tr = el("tr", "clickable-row" + (isSelRow ? " selected-row" : ""));
            tr.setAttribute("tabindex", "0");
            tr.setAttribute("role", "button");
            function openRow() {
              state.serviceDetailSavedScrollY = window.scrollY || window.pageYOffset || 0;
              state.selectedTicket = t;
              state.selectedTicketScrollPending = true;
              state.serviceDetailRestoreScrollY = null;
              render();
            }
            tr.addEventListener("click", openRow);
            tr.addEventListener("keydown", function (e) {
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                openRow();
              }
            });
            var dmgVal = t.damageDescription || "-";
            if (t.waitingPartName && t.status === "MENUNGGU_SPAREPART") {
              dmgVal = dmgVal + " (Part: " + t.waitingPartName + ")";
            }
            var cells = [
              { label: "Kode Tiket", val: t.serviceId || "-" },
              { label: "Nama", val: t.customerName || "-" },
              { label: "HP", val: t.deviceModel || "-" },
              { label: "Keluhan", val: dmgVal },
              { label: "Teknisi", val: t.technicianName || "-" },
              { label: "Status", val: t.statusLabel || t.status || "-" },
              { label: "Tgl Masuk", val: t.createdAt ? fmtDateTime(t.createdAt) : "-" }
            ];
            cells.forEach(function (c) {
              var td = el("td", null, c.val);
              td.setAttribute("data-label", c.label);
              tr.appendChild(td);
            });
            var age = Number(t.ageDays) || 0;
            var ageTd = el("td", "num");
            ageTd.setAttribute("data-label", "Umur");
            ageTd.appendChild(el("span", (t.isActive && age > 3) ? "delta delta-neg" : "delta delta-neu", numFmt.format(age) + " hari"));
            tr.appendChild(ageTd);
            tbody.appendChild(tr);
          });
        }

        paintRows();
        searchInput.addEventListener("input", function () {
          state.serviceDetailSearch = searchInput.value;
          paintRows();
        });

        if (state.serviceDetailRestoreScrollY !== null && state.serviceDetailRestoreScrollY !== undefined) {
          var restoreY = state.serviceDetailRestoreScrollY;
          state.serviceDetailRestoreScrollY = null;
          setTimeout(function () {
            window.scrollTo(0, restoreY);
          }, 0);
        } else if (state.serviceDetailScrollPending) {
          state.serviceDetailScrollPending = false;
          setTimeout(function () {
            if (panel.scrollIntoView) panel.scrollIntoView({ behavior: "smooth", block: "start" });
          }, 0);
        }
        return panel;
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

        // 2. Kartu unit (semua bisa diketuk)
        var unitHead = el("div", "section-heading");
        unitHead.appendChild(el("span", "section-heading-title", "Ringkasan Unit"));
        unitHead.appendChild(el("span", "muted-note", "Ketuk kartu untuk rincian · Masih Proses = saat ini"));
        frag.appendChild(unitHead);

        var unitGrid = el("div", "kpi-grid");
        var dIn = computeTrendDelta(curr.repairsIn, prev.repairsIn, false);
        var dDone = computeTrendDelta(curr.repairsDone, prev.repairsDone, false);
        var allTicketsForDone = Array.isArray(state.data && state.data.serviceTickets) ? state.data.serviceTickets : null;
        var doneFromCurr = 0;
        var doneFromPrev = 0;
        if (allTicketsForDone) {
          for (var di = 0; di < allTicketsForDone.length; di++) {
            var tk = allTicketsForDone[di];
            if (tk.doneDate && tk.doneDate >= bounds.start && tk.doneDate <= bounds.end) {
              if (tk.createdDate && tk.createdDate >= bounds.start && tk.createdDate <= bounds.end) {
                doneFromCurr += 1;
              } else {
                doneFromPrev += 1;
              }
            }
          }
        }
        var missingDoneCount = Number(sSnap.missingDoneDateCount) || 0;
        var doneRate = curr.repairsIn > 0
          ? Math.min(100, ((allTicketsForDone ? doneFromCurr : 0) / curr.repairsIn) * 100)
          : 0;
        var doneBreakdown = allTicketsForDone
          ? (numFmt.format(doneFromCurr) + " dari unit masuk periode ini, " + numFmt.format(doneFromPrev) + " dari periode sebelumnya")
          : "";
        var doneSub = allTicketsForDone
          ? ("Rasio selesai " + pctFmt.format(doneRate) + "% · " + bounds.prevLabel)
          : ("Rasio selesai — · " + bounds.prevLabel);
        var avgText = fmtDurationMs(curr.repairDurationSumMs, curr.repairDurationCount);

        unitGrid.appendChild(makeCardClickable(
          buildKpiCard("Masuk", numFmt.format(curr.repairsIn) + " unit", dIn, bounds.prevLabel),
          isServiceDetailSelected("card", "in"),
          function () { toggleServiceDetail("card", "in"); }
        ));
        var doneCard = buildKpiCard("Selesai", numFmt.format(curr.repairsDone) + " unit", dDone, doneSub);
        if (doneBreakdown) {
          var doneMeta = el("div", "kpi-meta");
          doneMeta.appendChild(el("div", "kpi-meta-note", doneBreakdown));
          if (missingDoneCount > 0) {
            doneMeta.appendChild(el("div", "kpi-meta-note text-warn", numFmt.format(missingDoneCount) + " unit tanpa tanggal selesai"));
          }
          doneCard.appendChild(doneMeta);
        } else if (missingDoneCount > 0) {
          var doneMetaOnly = el("div", "kpi-meta");
          doneMetaOnly.appendChild(el("div", "kpi-meta-note text-warn", numFmt.format(missingDoneCount) + " unit tanpa tanggal selesai"));
          doneCard.appendChild(doneMetaOnly);
        }
        unitGrid.appendChild(makeCardClickable(
          doneCard,
          isServiceDetailSelected("card", "done"),
          function () { toggleServiceDetail("card", "done"); }
        ));
        unitGrid.appendChild(makeCardClickable(
          buildKpiCard("Masih Proses", numFmt.format(activeCount) + " unit", { text: "Saat ini", cls: "delta delta-neu" }, "Total antrian aktif"),
          isServiceDetailSelected("card", "active"),
          function () { toggleServiceDetail("card", "active"); }
        ));
        unitGrid.appendChild(makeCardClickable(
          buildKpiCard("Batal / Tidak Bisa", numFmt.format(curr.repairsCanceled) + " unit", null, bounds.label),
          isServiceDetailSelected("card", "canceled"),
          function () { toggleServiceDetail("card", "canceled"); }
        ));
        unitGrid.appendChild(makeCardClickable(
          buildKpiCard(
            "Rata-rata Pengerjaan",
            avgText,
            null,
            curr.repairDurationCount > 0 ? ("dari " + numFmt.format(curr.repairDurationCount) + " unit selesai") : "Belum ada data durasi"
          ),
          isServiceDetailSelected("card", "avg_duration"),
          function () { toggleServiceDetail("card", "avg_duration"); }
        ));
        frag.appendChild(unitGrid);

        // 3. Kartu masalah (▲▼ dari riwayat di akhir periode sebelumnya; Garansi ikut filter)
        var probHead = el("div", "section-heading");
        probHead.appendChild(el("span", "section-heading-title", "Pantauan Masalah"));
        probHead.appendChild(el("span", "muted-note", "Ketuk kartu untuk rincian · ▲▼ vs akhir " + fmtShortDate(bounds.prevEnd)));
        frag.appendChild(probHead);

        var prevIssues = computePreviousEndIssueCounts(bounds.prevEnd);
        function issueDelta(currCount, prevCount) {
          if (!prevIssues.hasData) return { text: "Belum ada data", cls: "delta delta-neu" };
          return computeTrendDelta(currCount, prevCount, true);
        }
        var issueCmpNote = prevIssues.hasData
          ? ("vs akhir " + fmtShortDate(bounds.prevEnd))
          : "Riwayat periode sebelumnya belum cukup";

        var probGrid = el("div", "kpi-grid");
        var overCard = buildKpiCard("Overdue (>3 hari)", numFmt.format(overdueCount) + " unit", issueDelta(overdueCount, prevIssues.overdue), "Aktif >3 hari · " + issueCmpNote);
        if (overdueCount > 0) overCard.querySelector(".kpi-value").classList.add("text-neg");
        probGrid.appendChild(makeCardClickable(overCard, isServiceDetailSelected("card", "overdue"), function () { toggleServiceDetail("card", "overdue"); }));

        var partCard = buildKpiCard("Menunggu Sparepart", numFmt.format(waitingParts) + " unit", issueDelta(waitingParts, prevIssues.waitingParts), "Status Menunggu Sparepart · " + issueCmpNote);
        if (waitingParts > 0) partCard.querySelector(".kpi-value").classList.add("text-warn");
        probGrid.appendChild(makeCardClickable(partCard, isServiceDetailSelected("card", "waiting_parts"), function () { toggleServiceDetail("card", "waiting_parts"); }));

        var confCard = buildKpiCard("Menunggu Konfirmasi", numFmt.format(waitingConfirm) + " unit", issueDelta(waitingConfirm, prevIssues.waitingConfirm), "Status Konfirmasi · " + issueCmpNote);
        if (waitingConfirm > 0) confCard.querySelector(".kpi-value").classList.add("text-warn");
        probGrid.appendChild(makeCardClickable(confCard, isServiceDetailSelected("card", "waiting_confirm"), function () { toggleServiceDetail("card", "waiting_confirm"); }));

        probGrid.appendChild(makeCardClickable(
          buildKpiCard("Selesai Belum Diambil", numFmt.format(unpickedCount) + " unit", issueDelta(unpickedCount, prevIssues.unpicked), "Status Selesai · " + issueCmpNote),
          isServiceDetailSelected("card", "unpicked"),
          function () { toggleServiceDetail("card", "unpicked"); }
        ));
        probGrid.appendChild(makeCardClickable(
          buildKpiCard("Antri", numFmt.format(queueAntri) + " unit", issueDelta(queueAntri, prevIssues.antri), "Status Antri · " + issueCmpNote),
          isServiceDetailSelected("card", "antri"),
          function () { toggleServiceDetail("card", "antri"); }
        ));

        var warrantyRate = curr.repairsDone > 0 ? (curr.repairsWarranty / curr.repairsDone) * 100 : 0;
        var dWarranty = computeTrendDelta(curr.repairsWarranty, prev.repairsWarranty, true);
        probGrid.appendChild(makeCardClickable(
          buildKpiCard(
            "Garansi",
            numFmt.format(curr.repairsWarranty) + " unit",
            dWarranty,
            pctFmt.format(warrantyRate) + "% dari selesai · " + bounds.prevLabel
          ),
          isServiceDetailSelected("card", "warranty"),
          function () { toggleServiceDetail("card", "warranty"); }
        ));
        frag.appendChild(probGrid);

        if (state.serviceDetail && state.serviceDetail.type === "card") {
          frag.appendChild(buildServiceDetailPanel(state.serviceDetail, bounds));
        }

        // 3b. Macetnya di Tahap Mana & Sparepart Penyebab Macet
        var bottleneckGrid = el("div", "split-grid");
        bottleneckGrid.appendChild(buildStageBottleneckCard(sSnap.stageStats));
        var waitingPartList = buildWaitingPartList();
        var hasTicketsForParts = Array.isArray(state.data && state.data.serviceTickets);
        bottleneckGrid.appendChild(buildHorizontalBarCard(
          "Sparepart Penyebab Macet",
          "Ketuk sparepart untuk rincian unit menunggu",
          waitingPartList,
          hasTicketsForParts ? "Tidak ada unit menunggu sparepart saat ini." : "Belum ada data.",
          "var(--warn)",
          function (partKey) { toggleServiceDetail("waiting_part", partKey); },
          state.serviceDetail && state.serviceDetail.type === "waiting_part" ? state.serviceDetail.key : null
        ));
        frag.appendChild(bottleneckGrid);

        if (state.serviceDetail && state.serviceDetail.type === "waiting_part") {
          frag.appendChild(buildServiceDetailPanel(state.serviceDetail, bounds));
        }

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
          "Ketuk merk untuk rincian tipe · Redmi & Poco masuk Xiaomi",
          buildRankList(curr.byBrand, 8),
          "Belum ada data merk HP pada periode ini.",
          "var(--profit)",
          function (brandName) { toggleServiceDetail("brand", brandName); },
          state.serviceDetail && state.serviceDetail.type === "brand" ? state.serviceDetail.key : null
        ));
        frag.appendChild(chartsGrid2);

        if (state.serviceDetail && state.serviceDetail.type === "brand") {
          frag.appendChild(buildServiceDetailPanel(state.serviceDetail, bounds));
        }

        // 5. Lima unit aktif tertua (tidak mengikuti filter periode)
        var oldCard = el("div", "card");
        var oldTitle = el("div", "card-title");
        oldTitle.appendChild(el("span", null, "5 Unit Aktif Tertua"));
        oldTitle.appendChild(el("span", "muted-note", "Ketuk baris untuk detail · saat ini"));
        oldCard.appendChild(oldTitle);

        if (oldestActive.length === 0) {
          oldCard.appendChild(el("p", "muted-note", "Tidak ada unit servis aktif saat ini."));
        } else {
          if (state.expandedOldestIdx !== null && oldestActive[state.expandedOldestIdx]) {
            var scrollOld = state.oldestScrollPending;
            state.oldestScrollPending = false;
            oldCard.appendChild(buildTicketDetailView(
              oldestActive[state.expandedOldestIdx],
              function () {
                state.expandedOldestIdx = null;
                state.oldestScrollPending = false;
                state.oldestRestoreScrollY = state.oldestSavedScrollY;
                render();
              },
              scrollOld
            ));
          }
          var oWrap = el("div", "table-wrap");
          var oTbl = el("table", "svc-ticket-table");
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
            tr.setAttribute("tabindex", "0");
            tr.setAttribute("role", "button");
            function openOldest() {
              state.oldestSavedScrollY = window.scrollY || window.pageYOffset || 0;
              state.expandedOldestIdx = idx;
              state.oldestScrollPending = true;
              state.oldestRestoreScrollY = null;
              render();
            }
            tr.addEventListener("click", openOldest);
            tr.addEventListener("keydown", function (e) {
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                openOldest();
              }
            });
            var custTd = el("td");
            custTd.setAttribute("data-label", "Pelanggan");
            custTd.appendChild(el("div", null, u.customerName || "-"));
            if (u.isWarrantyClaim) {
              custTd.appendChild(el("div", "oldest-sub", "Klaim Garansi"));
            }
            tr.appendChild(custTd);
            var hpTd = el("td", null, u.deviceModel || "-");
            hpTd.setAttribute("data-label", "HP");
            tr.appendChild(hpTd);
            var dmg = String(u.damageDescription || "-");
            var dmgTd = el("td", null, dmg.length > 48 ? (dmg.slice(0, 48) + "...") : dmg);
            dmgTd.setAttribute("data-label", "Keluhan");
            tr.appendChild(dmgTd);
            var ageTd = el("td", "num");
            ageTd.setAttribute("data-label", "Umur");
            ageTd.appendChild(el("span", isOver ? "delta delta-neg" : "delta delta-neu", numFmt.format(age) + " hari"));
            tr.appendChild(ageTd);
            var stTd = el("td", null, u.statusLabel || u.status || "-");
            stTd.setAttribute("data-label", "Status");
            tr.appendChild(stTd);
            oBody.appendChild(tr);
          });
          oTbl.appendChild(oBody);
          oWrap.appendChild(oTbl);
          oldCard.appendChild(oWrap);

          if (state.oldestRestoreScrollY !== null && state.oldestRestoreScrollY !== undefined) {
            var oldRestoreY = state.oldestRestoreScrollY;
            state.oldestRestoreScrollY = null;
            setTimeout(function () {
              window.scrollTo(0, oldRestoreY);
            }, 0);
          }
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

"""

        private const val REPORT_HTML_SCRIPT_TEKNISI_SLIP: String = """      function fmtTimeOnly(ms) {
        if (!ms) return "-";
        return new Date(ms).toLocaleTimeString("id-ID", { hour: "2-digit", minute: "2-digit" });
      }

      function fmtShortDateFromMs(ms) {
        if (!ms) return "-";
        return new Date(ms).toLocaleDateString("id-ID", { day: "2-digit", month: "short", year: "numeric" });
      }

      function fmtTenure(joinedAtMs, refMs) {
        if (!joinedAtMs || joinedAtMs <= 0) return "-";
        var endMs = refMs && refMs > joinedAtMs ? refMs : Date.now();
        var diffDays = Math.floor((endMs - joinedAtMs) / 86400000);
        if (diffDays <= 0) return "Baru masuk";
        if (diffDays < 30) return diffDays + " hari";
        var s = new Date(joinedAtMs);
        var e = new Date(endMs);
        var months = (e.getFullYear() - s.getFullYear()) * 12 + (e.getMonth() - s.getMonth());
        if (e.getDate() < s.getDate()) months -= 1;
        if (months < 1) return diffDays + " hari";
        if (months < 12) return months + " bln";
        var years = Math.floor(months / 12);
        var remMonths = months % 12;
        return years + " thn" + (remMonths > 0 ? " " + remMonths + " bln" : "");
      }

      function fmtLateDuration(min, shortUnit) {
        var m = Math.round(Number(min) || 0);
        if (m <= 0) return "";
        if (m >= 60) {
          var h = Math.floor(m / 60);
          var rem = m % 60;
          return h + "j" + (rem > 0 ? " " + rem + "m" : "");
        }
        return m + (shortUnit ? "m" : " mnt");
      }

      var activeSlipModal = null;
      var activeSlipEscHandler = null;

      function closeSlipGajiModal() {
        if (activeSlipEscHandler) {
          document.removeEventListener("keydown", activeSlipEscHandler);
          activeSlipEscHandler = null;
        }
        if (activeSlipModal && activeSlipModal.parentNode) {
          activeSlipModal.parentNode.removeChild(activeSlipModal);
        }
        activeSlipModal = null;
      }

      function buildSlipModel(tech, ep, defaultTargetPoints) {
        var storeName = (state.data && state.data.storeName) ? String(state.data.storeName) : "Laporan Toko";
        var techName = (tech && tech.name) ? String(tech.name) : "-";
        var weekCode = String(ep.weekCode || "-");
        var weekRange = fmtShortDate(ep.weekStart) + " - " + fmtHumanDate(ep.weekEnd);
        var presentDays = Number(ep.presentDays) || 0;
        var paidLeaveDays = Number(ep.paidLeaveDays) || 0;
        var dailyRate = Number(ep.dailyRate) || 0;
        var baseSalary = Number(ep.baseSalary) || 0;
        var paidLeavePay = (paidLeaveDays > 0 && dailyRate > 0) ? Math.min(baseSalary, paidLeaveDays * dailyRate) : 0;
        var presentPay = (paidLeaveDays > 0 && dailyRate > 0) ? Math.max(0, baseSalary - paidLeavePay) : baseSalary;
        var presentFormula = dailyRate > 0
          ? (fmtRp(dailyRate) + " x " + numFmt.format(presentDays) + " hr hadir")
          : (numFmt.format(presentDays) + " hr hadir");
        var paidLeaveFormula = paidLeaveDays > 0
          ? (dailyRate > 0
              ? (numFmt.format(paidLeaveDays) + " hr x " + fmtRp(dailyRate))
              : (numFmt.format(paidLeaveDays) + " hr izin dibayar"))
          : "";

        var totalPoints = Number(ep.totalPoints) || 0;
        var pointValue = Number(ep.pointValue) || 0;
        var pointBonus = Number(ep.pointBonus) || 0;
        var pointFormula = pointValue > 0
          ? (numFmt.format(totalPoints) + " poin x " + fmtRp(pointValue))
          : (numFmt.format(totalPoints) + " poin");

        var targetPoints = Number(ep.targetPoints) > 0 ? Number(ep.targetPoints) : defaultTargetPoints;
        var targetBonus = Number(ep.targetBonus) || 0;
        var targetFormula = "Capaian " + numFmt.format(totalPoints) + " / " + numFmt.format(targetPoints) + " poin";

        var kasbonDeduction = Number(ep.kasbonDeduction) || 0;
        var rawItems = Array.isArray(ep.kasbonItems) ? ep.kasbonItems : [];
        var kasbonItems = [];
        for (var i = 0; i < rawItems.length; i++) {
          var ki = rawItems[i];
          if (!ki || !(Number(ki.amount) > 0)) continue;
          kasbonItems.push({
            label: String(ki.label || "Kasbon"),
            amount: Number(ki.amount) || 0
          });
        }
        if (kasbonDeduction > 0 && kasbonItems.length === 0) {
          kasbonItems.push({ label: "Potongan Kasbon", amount: kasbonDeduction });
        }

        var pstUp = String(ep.status || "").toUpperCase();
        var statusLabel = "Belum dibayar";
        var statusDateText = ep.closedAt ? ("Ditutup " + fmtShortDateFromMs(ep.closedAt)) : "";
        var statusPillCls = "pill-closed";
        var statusKind = "unpaid";
        if (ep.isEstimate || pstUp === "PERKIRAAN") {
          statusLabel = "Perkiraan";
          statusDateText = ep.isCurrentWeek === false ? "Belum ditutup" : "Minggu berjalan";
          statusPillCls = "pill-est";
          statusKind = "estimate";
        } else if (pstUp === "DIBAYAR") {
          statusLabel = "Sudah dibayar";
          statusDateText = ep.paidAt ? fmtShortDateFromMs(ep.paidAt) : (ep.closedAt ? "Ditutup " + fmtShortDateFromMs(ep.closedAt) : "");
          statusPillCls = "pill-paid";
          statusKind = "paid";
        }

        return {
          storeName: storeName,
          techName: techName,
          weekCode: weekCode,
          weekRange: weekRange,
          presentFormula: presentFormula,
          presentPay: presentPay,
          hasPaidLeave: paidLeaveDays > 0 || paidLeavePay > 0,
          paidLeaveFormula: paidLeaveFormula,
          paidLeavePay: paidLeavePay,
          pointFormula: pointFormula,
          pointBonus: pointBonus,
          hasTargetBonus: targetBonus > 0,
          targetFormula: targetFormula,
          targetBonus: targetBonus,
          hasKasbon: kasbonDeduction > 0 || kasbonItems.length > 0,
          kasbonDeduction: kasbonDeduction,
          kasbonItems: kasbonItems,
          totalPay: Number(ep.totalPay) || 0,
          statusLabel: statusLabel,
          statusDateText: statusDateText,
          statusPillCls: statusPillCls,
          statusKind: statusKind
        };
      }

      function wrapCanvasText(ctx, text, maxW) {
        var s = String(text || "");
        if (!s) return [""];
        var words = s.split(/\s+/);
        var lines = [];
        var line = "";
        for (var i = 0; i < words.length; i++) {
          var w = words[i];
          var cand = line ? (line + " " + w) : w;
          if (ctx.measureText(cand).width <= maxW) {
            line = cand;
          } else {
            if (line) lines.push(line);
            if (ctx.measureText(w).width <= maxW) {
              line = w;
            } else {
              var part = "";
              for (var c = 0; c < w.length; c++) {
                var ch = w.charAt(c);
                if (ctx.measureText(part + ch).width > maxW && part) {
                  lines.push(part);
                  part = ch;
                } else {
                  part += ch;
                }
              }
              line = part;
            }
          }
        }
        if (line) lines.push(line);
        return lines.length ? lines : [""];
      }

      function downloadSlipImage(m) {
        var canvas = document.createElement("canvas");
        var W = 720;
        var P = 36;
        var contentW = W - P * 2;
        var maxLeftW = contentW - 190;
        var scale = 2;
        var ctx = canvas.getContext("2d");
        if (!ctx) return;

        var fontBase = "system-ui, -apple-system, Segoe UI, Roboto, sans-serif";
        var earningRows = [
          { label: "Gaji Pokok", sub: m.presentFormula, val: fmtRp(m.presentPay), neg: false }
        ];
        if (m.hasPaidLeave) {
          earningRows.push({ label: "Izin Dibayar", sub: m.paidLeaveFormula, val: fmtRp(m.paidLeavePay), neg: false });
        }
        earningRows.push({ label: "Bonus Poin", sub: m.pointFormula, val: fmtRp(m.pointBonus), neg: false });
        if (m.hasTargetBonus) {
          earningRows.push({ label: "Bonus Target", sub: m.targetFormula, val: fmtRp(m.targetBonus), neg: false });
        }

        ctx.font = "700 14px " + fontBase;
        var storeLines = wrapCanvasText(ctx, m.storeName.toUpperCase(), contentW);
        ctx.font = "700 22px " + fontBase;
        var techLines = wrapCanvasText(ctx, m.techName, contentW);
        ctx.font = "500 14px " + fontBase;
        var weekLines = wrapCanvasText(ctx, m.weekCode + " • " + m.weekRange, contentW);

        ctx.font = "500 14px " + fontBase;
        for (var er = 0; er < earningRows.length; er++) {
          earningRows[er].subLines = wrapCanvasText(ctx, earningRows[er].sub, maxLeftW);
        }
        var kasbonRows = [];
        if (m.hasKasbon) {
          ctx.font = "600 15px " + fontBase;
          for (var kr = 0; kr < m.kasbonItems.length; kr++) {
            var item = m.kasbonItems[kr];
            kasbonRows.push({
              lines: wrapCanvasText(ctx, item.label, maxLeftW),
              val: "-" + fmtRp(item.amount)
            });
          }
        }

        var y = 34;
        y += storeLines.length * 18 + 6;
        y += 34;
        y += techLines.length * 26 + 4;
        y += weekLines.length * 20 + 18;
        y += 18;
        for (var ei = 0; ei < earningRows.length; ei++) {
          y += 22 + earningRows[ei].subLines.length * 18 + 12;
        }
        if (m.hasKasbon) {
          y += 16 + 24;
          for (var ki = 0; ki < kasbonRows.length; ki++) {
            y += Math.max(1, kasbonRows[ki].lines.length) * 20 + 10;
          }
        }
        y += 12 + 62 + 18;
        var statusLineText = m.statusLabel + (m.statusDateText ? " • " + m.statusDateText : "");
        ctx.font = "700 14px " + fontBase;
        var statusLines = wrapCanvasText(ctx, statusLineText, contentW - 90);
        y += Math.max(1, statusLines.length) * 20 + 20;
        y += 26;
        var H = Math.max(420, y);

        canvas.width = W * scale;
        canvas.height = H * scale;
        ctx.scale(scale, scale);

        ctx.fillStyle = "#ffffff";
        ctx.fillRect(0, 0, W, H);
        ctx.fillStyle = "#006D32";
        ctx.fillRect(0, 0, W, 10);

        var curY = 34;
        ctx.textAlign = "left";
        ctx.textBaseline = "top";
        ctx.fillStyle = "#64748b";
        ctx.font = "700 14px " + fontBase;
        storeLines.forEach(function (ln) {
          ctx.fillText(ln, P, curY);
          curY += 18;
        });
        curY += 4;
        ctx.fillStyle = "#006D32";
        ctx.font = "800 26px " + fontBase;
        ctx.fillText("SLIP GAJI", P, curY);
        curY += 34;

        ctx.fillStyle = "#0f172a";
        ctx.font = "700 22px " + fontBase;
        techLines.forEach(function (ln) {
          ctx.fillText(ln, P, curY);
          curY += 26;
        });
        curY += 2;

        ctx.fillStyle = "#475569";
        ctx.font = "500 14px " + fontBase;
        weekLines.forEach(function (ln) {
          ctx.fillText(ln, P, curY);
          curY += 20;
        });
        curY += 12;

        ctx.strokeStyle = "#cbd5e1";
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.moveTo(P, curY);
        ctx.lineTo(W - P, curY);
        ctx.stroke();
        curY += 18;

        earningRows.forEach(function (row) {
          ctx.textAlign = "left";
          ctx.fillStyle = "#0f172a";
          ctx.font = "700 16px " + fontBase;
          ctx.fillText(row.label, P, curY);

          ctx.textAlign = "right";
          ctx.font = "700 16px " + fontBase;
          ctx.fillText(row.val, W - P, curY);
          curY += 22;

          ctx.textAlign = "left";
          ctx.fillStyle = "#64748b";
          ctx.font = "500 14px " + fontBase;
          row.subLines.forEach(function (sl) {
            ctx.fillText(sl, P, curY);
            curY += 18;
          });
          curY += 12;
        });

        if (m.hasKasbon) {
          ctx.save();
          ctx.setLineDash([6, 5]);
          ctx.strokeStyle = "#cbd5e1";
          ctx.beginPath();
          ctx.moveTo(P, curY);
          ctx.lineTo(W - P, curY);
          ctx.stroke();
          ctx.restore();
          curY += 14;

          ctx.textAlign = "left";
          ctx.fillStyle = "#b91c1c";
          ctx.font = "700 13px " + fontBase;
          ctx.fillText("POTONGAN BON / KASBON", P, curY);
          curY += 22;

          kasbonRows.forEach(function (kr) {
            ctx.textAlign = "right";
            ctx.fillStyle = "#b91c1c";
            ctx.font = "700 15px " + fontBase;
            ctx.fillText(kr.val, W - P, curY);

            ctx.textAlign = "left";
            ctx.fillStyle = "#0f172a";
            ctx.font = "600 15px " + fontBase;
            kr.lines.forEach(function (kl) {
              ctx.fillText(kl, P, curY);
              curY += 20;
            });
            curY += 10;
          });
        }

        curY += 8;
        ctx.fillStyle = "#ecfdf5";
        ctx.strokeStyle = "#86efac";
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        if (ctx.roundRect) {
          ctx.roundRect(P, curY, contentW, 58, 10);
        } else {
          ctx.rect(P, curY, contentW, 58);
        }
        ctx.fill();
        ctx.stroke();

        ctx.textAlign = "left";
        ctx.textBaseline = "middle";
        ctx.fillStyle = "#065f46";
        ctx.font = "800 18px " + fontBase;
        ctx.fillText("TOTAL", P + 16, curY + 29);

        ctx.textAlign = "right";
        ctx.font = "800 24px " + fontBase;
        ctx.fillText(fmtRp(m.totalPay), W - P - 16, curY + 29);
        curY += 74;

        ctx.textBaseline = "top";
        ctx.textAlign = "left";
        ctx.fillStyle = "#475569";
        ctx.font = "700 14px " + fontBase;
        ctx.fillText("Status", P, curY);

        ctx.textAlign = "right";
        ctx.fillStyle = m.statusKind === "paid" ? "#006D32" : (m.statusKind === "estimate" ? "#b45309" : "#1e293b");
        ctx.font = "700 14px " + fontBase;
        statusLines.forEach(function (sl) {
          ctx.fillText(sl, W - P, curY);
          curY += 20;
        });

        curY += 12;
        ctx.textAlign = "left";
        ctx.fillStyle = "#94a3b8";
        ctx.font = "500 12px " + fontBase;
        ctx.fillText("Diterbitkan dari Laporan Web", P, curY);

        var slug = (m.techName + "-" + m.weekCode)
          .toLowerCase()
          .replace(/[^a-z0-9]+/g, "-")
          .replace(/^-+|-+$/g, "") || "teknisi";
        var filename = "slip-gaji-" + slug + ".png";

        function triggerHref(href, revokeAfter) {
          var a = document.createElement("a");
          a.href = href;
          a.download = filename;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          if (revokeAfter) {
            setTimeout(function () { URL.revokeObjectURL(href); }, 3000);
          }
        }

        if (canvas.toBlob) {
          canvas.toBlob(function (blob) {
            if (blob) {
              triggerHref(URL.createObjectURL(blob), true);
            } else {
              triggerHref(canvas.toDataURL("image/png"), false);
            }
          }, "image/png");
        } else {
          triggerHref(canvas.toDataURL("image/png"), false);
        }
      }

      function openSlipGajiModal(tech, ep, defaultTargetPoints) {
        closeSlipGajiModal();
        var m = buildSlipModel(tech, ep, defaultTargetPoints);

        var backdrop = el("div", "slip-modal-backdrop no-print");
        backdrop.setAttribute("role", "dialog");
        backdrop.setAttribute("aria-modal", "true");
        backdrop.setAttribute("aria-label", "Slip Gaji " + m.techName + " " + m.weekCode);

        var card = el("div", "slip-modal-card");
        var header = el("div", "slip-header");
        header.appendChild(el("div", "slip-store", m.storeName));
        header.appendChild(el("div", "slip-title", "SLIP GAJI"));
        header.appendChild(el("div", "slip-tech", m.techName));
        header.appendChild(el("div", "slip-week", m.weekCode + " • " + m.weekRange));
        card.appendChild(header);

        function addSlipRow(label, sub, valStr, isNeg) {
          var row = el("div", "slip-row");
          var left = el("div", "slip-row-left");
          left.appendChild(el("div", "slip-row-label", label));
          if (sub) left.appendChild(el("div", "slip-row-sub", sub));
          row.appendChild(left);
          row.appendChild(el("div", "slip-row-val" + (isNeg ? " delta-text-neg" : ""), valStr));
          return row;
        }

        var list = el("div", "slip-list");
        list.appendChild(addSlipRow("Gaji Pokok", m.presentFormula, fmtRp(m.presentPay), false));
        if (m.hasPaidLeave) {
          list.appendChild(addSlipRow("Izin Dibayar", m.paidLeaveFormula, fmtRp(m.paidLeavePay), false));
        }
        list.appendChild(addSlipRow("Bonus Poin", m.pointFormula, fmtRp(m.pointBonus), false));
        if (m.hasTargetBonus) {
          list.appendChild(addSlipRow("Bonus Target", m.targetFormula, fmtRp(m.targetBonus), false));
        }
        card.appendChild(list);

        if (m.hasKasbon) {
          var kSec = el("div", "slip-section-kasbon");
          kSec.appendChild(el("div", "slip-kasbon-title", "Potongan Bon / Kasbon"));
          for (var ki = 0; ki < m.kasbonItems.length; ki++) {
            var item = m.kasbonItems[ki];
            kSec.appendChild(addSlipRow(item.label, "", "-" + fmtRp(item.amount), true));
          }
          card.appendChild(kSec);
        }

        var totalBox = el("div", "slip-total-box");
        totalBox.appendChild(el("div", "slip-total-label", "TOTAL"));
        totalBox.appendChild(el("div", "slip-total-val", fmtRp(m.totalPay)));
        card.appendChild(totalBox);

        var stRow = el("div", "slip-status-row");
        stRow.appendChild(el("span", "strong", "Status"));
        var stRight = el("div", "slip-status-right");
        stRight.appendChild(el("span", "tech-pill " + m.statusPillCls, m.statusLabel));
        if (m.statusDateText) stRight.appendChild(el("span", "tech-sub", m.statusDateText));
        stRow.appendChild(stRight);
        card.appendChild(stRow);

        var actions = el("div", "slip-actions");
        var dlBtn = el("button", "btn btn-primary", "Unduh Gambar");
        dlBtn.type = "button";
        dlBtn.addEventListener("click", function () {
          downloadSlipImage(m);
        });
        var closeBtn = el("button", "btn btn-outline", "Tutup");
        closeBtn.type = "button";
        closeBtn.addEventListener("click", closeSlipGajiModal);
        actions.appendChild(dlBtn);
        actions.appendChild(closeBtn);
        card.appendChild(actions);

        backdrop.appendChild(card);
        backdrop.addEventListener("click", function (ev) {
          if (ev.target === backdrop) closeSlipGajiModal();
        });
        activeSlipEscHandler = function (ev) {
          if (ev.key === "Escape") closeSlipGajiModal();
        };
        document.addEventListener("keydown", activeSlipEscHandler);
        document.body.appendChild(backdrop);
        activeSlipModal = backdrop;
        closeBtn.focus();
      }

"""

        private const val REPORT_HTML_SCRIPT_TEKNISI: String = """      function openTechDetail(techKey) {
        state.techSavedScrollY = window.scrollY || window.pageYOffset || 0;
        state.selectedTechKey = techKey;
        state.techDetailScrollPending = true;
        state.techRestoreScrollY = null;
        render();
      }

      function buildTechnicianDetailView(rowStat, td, bounds, generatedAt, defaultTargetPoints) {
        var frag = document.createDocumentFragment();
        var tech = rowStat.tech;
        var repairs = (td && Array.isArray(td.repairs)) ? td.repairs : [];
        var adjustments = (td && Array.isArray(td.adjustments)) ? td.adjustments : [];
        var attendance = (td && Array.isArray(td.attendance)) ? td.attendance : [];
        var payrolls = (td && Array.isArray(td.payrolls)) ? td.payrolls : [];

        // Header + Kembali
        var headerCard = el("div", "card tech-detail-header");
        var titleRow = el("div", "tech-detail-title-row");
        var nameWrap = el("div", "tech-detail-name-wrap");
        var backBtn = el("button", "btn btn-outline", "← Kembali");
        backBtn.type = "button";
        backBtn.addEventListener("click", function () {
          state.selectedTechKey = null;
          state.techDetailScrollPending = false;
          state.techRestoreScrollY = state.techSavedScrollY;
          render();
        });
        nameWrap.appendChild(backBtn);
        nameWrap.appendChild(el("h2", "tech-detail-name", tech.name || "-"));
        if (rowStat.alpha >= 2) {
          nameWrap.appendChild(el("span", "tech-pill pill-danger", "Alpha " + rowStat.alpha));
        } else if (rowStat.telat >= 3) {
          nameWrap.appendChild(el("span", "tech-pill pill-warn", "Telat " + rowStat.telat));
        }
        titleRow.appendChild(nameWrap);
        titleRow.appendChild(el("span", "tech-pill pill-est", bounds.label + " (" + fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end) + ")"));
        headerCard.appendChild(titleRow);

        var metaRow = el("div", "tech-detail-meta");
        metaRow.appendChild(el("span", "", "Masa kerja: " + fmtTenure(tech.joinedAt, generatedAt)));
        metaRow.appendChild(el("span", "", "Spesialisasi: " + (rowStat.spesialisasi || "-") + (rowStat.spesialisasiIsFallback ? " (riwayat)" : "")));
        metaRow.appendChild(el("span", "", "Dipegang saat ini: " + numFmt.format(Number(tech.heldCount) || 0) + " unit" + ((Number(tech.overdueCount) || 0) > 0 ? " (" + tech.overdueCount + " overdue)" : "")));
        headerCard.appendChild(metaRow);

        var miniGrid = el("div", "kpi-grid");
        miniGrid.appendChild(buildKpiCard(
          "Unit Selesai",
          numFmt.format(rowStat.currUnits) + " unit",
          computeTrendDelta(rowStat.currUnits, rowStat.prevUnits, false),
          "Banding " + bounds.prevLabel + " (" + numFmt.format(rowStat.prevUnits) + ")"
        ));
        miniGrid.appendChild(buildKpiCard(
          "Total Poin",
          numFmt.format(rowStat.currPoints) + " poin",
          computeTrendDelta(rowStat.currPoints, rowStat.prevPoints, false),
          "Unit " + numFmt.format(rowStat.currPointsRaw) + " • Penyesuaian " + (rowStat.currAdj >= 0 ? "+" : "") + numFmt.format(rowStat.currAdj)
        ));
        var tgtPct = rowStat.targetPoints > 0 ? Math.round((rowStat.currPoints / rowStat.targetPoints) * 100) : 0;
        miniGrid.appendChild(buildKpiCard(
          "Target Poin",
          numFmt.format(rowStat.currPoints) + " / " + numFmt.format(rowStat.targetPoints),
          { text: tgtPct + "%", cls: tgtPct >= 100 ? "delta delta-pos" : "delta delta-neu" },
          rowStat.weekCount > 1 ? rowStat.weekCount + " minggu" : "Target mingguan"
        ));
        miniGrid.appendChild(buildKpiCard(
          "Total Gaji",
          fmtRp(rowStat.totalPay),
          rowStat.estPay > 0 ? { text: "Ada Perkiraan", cls: "delta delta-warn" } : null,
          rowStat.estPay > 0 && rowStat.closedPay > 0
            ? "Slip " + fmtCompactRp(rowStat.closedPay) + " • Est " + fmtCompactRp(rowStat.estPay)
            : (rowStat.estPay > 0 ? "Perkiraan minggu berjalan" : (rowStat.closedPay > 0 ? "Dari slip tertutup / dibayar" : "Belum ada slip"))
        ));
        headerCard.appendChild(miniGrid);
        frag.appendChild(headerCard);

        if (state.techDetailScrollPending) {
          state.techDetailScrollPending = false;
          setTimeout(function () {
            if (headerCard && headerCard.scrollIntoView) {
              headerCard.scrollIntoView({ behavior: "smooth", block: "start" });
            }
          }, 0);
        }

        // A & B. Unit selesai periode ini & Poin per unit
        var techUnits = [];
        var sumUnitPts = 0;
        for (var i = 0; i < repairs.length; i++) {
          var r = repairs[i];
          if (!r || r.t !== tech.key) continue;
          var rd = r.d || "";
          if (rd < bounds.start || rd > bounds.end) continue;
          techUnits.push(r);
          sumUnitPts += r.w ? 0 : (Number(r.p) || 0);
        }
        techUnits.sort(function (a, b) {
          var bt = Number(b.dt) || 0;
          var at = Number(a.dt) || 0;
          if (bt !== at) return bt - at;
          return String(b.d || "").localeCompare(String(a.d || ""));
        });

        var abCard = el("div", "card");
        var abHead = el("div", "tech-section-head");
        abHead.appendChild(el("div", "card-title", "A & B. Unit Selesai & Poin per Unit"));
        abHead.appendChild(el("span", "tech-pill pill-paid", numFmt.format(techUnits.length) + " unit • " + numFmt.format(sumUnitPts) + " poin"));
        abCard.appendChild(abHead);
        if (!techUnits.length) {
          abCard.appendChild(el("p", "muted-note", "Belum ada unit selesai pada periode ini."));
        } else {
          var abWrap = el("div", "table-wrap");
          var abTbl = el("table", "tech-detail-table");
          var abThead = el("thead");
          var abHr = el("tr");
          [
            { lbl: "Kode Tiket", cls: "" },
            { lbl: "Tanggal Selesai", cls: "" },
            { lbl: "HP / Pelanggan", cls: "" },
            { lbl: "Jenis Servis", cls: "" },
            { lbl: "Poin", cls: "num" }
          ].forEach(function (c) { abHr.appendChild(el("th", c.cls, c.lbl)); });
          abThead.appendChild(abHr);
          abTbl.appendChild(abThead);
          var abTbody = el("tbody");
          for (var ui = 0; ui < techUnits.length; ui++) {
            var u = techUnits[ui];
            var uTr = el("tr");
            var uCode = el("td", "strong", u.id || "-");
            uCode.setAttribute("data-label", "Kode Tiket");
            uTr.appendChild(uCode);

            var uDate = el("td");
            uDate.setAttribute("data-label", "Tanggal Selesai");
            uDate.appendChild(el("div", "", fmtHumanDate(u.d)));
            if (u.dt) uDate.appendChild(el("div", "tech-sub", fmtTimeOnly(u.dt)));
            uTr.appendChild(uDate);

            var uDev = el("td");
            uDev.setAttribute("data-label", "HP / Pelanggan");
            uDev.appendChild(el("div", "", u.m || "-"));
            if (u.c) uDev.appendChild(el("div", "tech-sub", u.c));
            uTr.appendChild(uDev);

            var uJenis = el("td");
            uJenis.setAttribute("data-label", "Jenis Servis");
            uJenis.appendChild(el("div", "", u.j || "-"));
            if (u.w) uJenis.appendChild(el("span", "tech-pill pill-warn", "Klaim Garansi"));
            uTr.appendChild(uJenis);

            var ptsVal = u.w ? 0 : (Number(u.p) || 0);
            var uPts = el("td", "num");
            uPts.setAttribute("data-label", "Poin");
            if (u.w) {
              uPts.appendChild(el("span", "tech-pill pill-est", "0 poin"));
            } else {
              uPts.appendChild(el("span", ptsVal > 0 ? "delta-text-pos" : "strong", (ptsVal > 0 ? "+" : "") + numFmt.format(ptsVal) + " poin"));
            }
            uTr.appendChild(uPts);
            abTbody.appendChild(uTr);
          }
          abTbl.appendChild(abTbody);
          abWrap.appendChild(abTbl);
          abCard.appendChild(abWrap);
          abCard.appendChild(el("div", "tech-total-foot", "Total: " + numFmt.format(techUnits.length) + " unit selesai • " + numFmt.format(sumUnitPts) + " poin dari unit (garansi = 0 poin)."));
        }
        frag.appendChild(abCard);

        // C. Riwayat point_adjustments
        var techAdjs = [];
        var sumAdj = 0;
        for (var ai = 0; ai < adjustments.length; ai++) {
          var adj = adjustments[ai];
          if (!adj || adj.t !== tech.key) continue;
          var ad = adj.d || "";
          if (ad < bounds.start || ad > bounds.end) continue;
          techAdjs.push(adj);
          sumAdj += Number(adj.p) || 0;
        }
        techAdjs.sort(function (a, b) {
          var bt = Number(b.ts) || 0;
          var at = Number(a.ts) || 0;
          if (bt !== at) return bt - at;
          return String(b.d || "").localeCompare(String(a.d || ""));
        });

        var cCard = el("div", "card");
        var cHead = el("div", "tech-section-head");
        cHead.appendChild(el("div", "card-title", "C. Riwayat Penyesuaian Poin"));
        var adjPillCls = sumAdj > 0 ? "pill-paid" : (sumAdj < 0 ? "pill-danger" : "pill-est");
        cHead.appendChild(el("span", "tech-pill " + adjPillCls, techAdjs.length + " catatan • " + (sumAdj > 0 ? "+" : "") + numFmt.format(sumAdj) + " poin"));
        cCard.appendChild(cHead);
        if (!techAdjs.length) {
          cCard.appendChild(el("p", "muted-note", "Tidak ada penyesuaian poin (point_adjustments) pada periode ini."));
        } else {
          var cWrap = el("div", "table-wrap");
          var cTbl = el("table", "tech-detail-table");
          var cThead = el("thead");
          var cHr = el("tr");
          [
            { lbl: "Tanggal", cls: "" },
            { lbl: "Selisih", cls: "num" },
            { lbl: "Alasan", cls: "" },
            { lbl: "Admin", cls: "" }
          ].forEach(function (c) { cHr.appendChild(el("th", c.cls, c.lbl)); });
          cThead.appendChild(cHr);
          cTbl.appendChild(cThead);
          var cTbody = el("tbody");
          for (var aj = 0; aj < techAdjs.length; aj++) {
            var item = techAdjs[aj];
            var aTr = el("tr");
            var aDt = el("td", "", item.ts ? fmtDateTime(item.ts) : fmtHumanDate(item.d));
            aDt.setAttribute("data-label", "Tanggal");
            aTr.appendChild(aDt);

            var dp = Number(item.p) || 0;
            var aDelta = el("td", "num");
            aDelta.setAttribute("data-label", "Selisih");
            aDelta.appendChild(el("span", dp > 0 ? "delta-text-pos" : (dp < 0 ? "delta-text-neg" : "strong"), (dp > 0 ? "+" : "") + numFmt.format(dp) + " poin"));
            aTr.appendChild(aDelta);

            var aReason = el("td");
            aReason.setAttribute("data-label", "Alasan");
            aReason.appendChild(el("div", "", item.r || "-"));
            if (item.ref) aReason.appendChild(el("div", "tech-sub", "Tiket: " + item.ref));
            aTr.appendChild(aReason);

            var aBy = el("td", "", item.by || "-");
            aBy.setAttribute("data-label", "Admin");
            aTr.appendChild(aBy);
            cTbody.appendChild(aTr);
          }
          cTbl.appendChild(cTbody);
          cWrap.appendChild(cTbl);
          cCard.appendChild(cWrap);
        }
        frag.appendChild(cCard);

        // D. Absensi per tanggal
        var techAttList = [];
        for (var ati = 0; ati < attendance.length; ati++) {
          var atItem = attendance[ati];
          if (!atItem || atItem.t !== tech.key) continue;
          var atd = atItem.d || "";
          if (atd < bounds.start || atd > bounds.end) continue;
          if (String(atItem.s || "").toUpperCase() === "ALPHA" && isSundayDateKey(atd)) continue;
          techAttList.push(atItem);
        }
        techAttList.sort(function (a, b) {
          return String(b.d || "").localeCompare(String(a.d || ""));
        });

        var dCard = el("div", "card");
        var dHead = el("div", "tech-section-head");
        dHead.appendChild(el("div", "card-title", "D. Absensi per Tanggal"));
        var dChips = el("div", "tech-att-chips");
        dChips.appendChild(el("span", "tech-att-chip c-h", "H:" + rowStat.hadir));
        dChips.appendChild(el("span", "tech-att-chip c-t", "T:" + rowStat.telat));
        dChips.appendChild(el("span", "tech-att-chip", "I:" + rowStat.izin));
        dChips.appendChild(el("span", "tech-att-chip c-a", "A:" + rowStat.alpha));
        dHead.appendChild(dChips);
        dCard.appendChild(dHead);
        if (!techAttList.length) {
          dCard.appendChild(el("p", "muted-note", "Belum ada catatan absensi pada periode ini."));
        } else {
          var dWrap = el("div", "table-wrap");
          var dTbl = el("table", "tech-detail-table");
          var dThead = el("thead");
          var dHr = el("tr");
          [
            { lbl: "Tanggal", cls: "" },
            { lbl: "Status", cls: "" },
            { lbl: "Jam Masuk", cls: "num" },
            { lbl: "Jam Pulang", cls: "num" }
          ].forEach(function (c) { dHr.appendChild(el("th", c.cls, c.lbl)); });
          dThead.appendChild(dHr);
          dTbl.appendChild(dThead);
          var dTbody = el("tbody");
          for (var di = 0; di < techAttList.length; di++) {
            var da = techAttList[di];
            var dTr = el("tr");
            var stCode = String(da.s || "").toUpperCase();
            if (stCode === "ALPHA") dTr.className = "tech-row-danger";
            else if (da.late || stCode === "TERLAMBAT") dTr.className = "tech-row-warn";

            var tdD = el("td", "strong", fmtHumanDate(da.d));
            tdD.setAttribute("data-label", "Tanggal");
            dTr.appendChild(tdD);

            var tdS = el("td");
            tdS.setAttribute("data-label", "Status");
            var sText = "Hadir";
            var sCls = "pill-paid";
            if (stCode === "ALPHA") { sText = "Alpha"; sCls = "pill-danger"; }
            else if (stCode === "IZIN") { sText = "Izin"; sCls = "pill-est"; }
            else if (da.late || stCode === "TERLAMBAT") {
              var lateDur = fmtLateDuration(da.lateMin, false);
              sText = "Terlambat" + (lateDur ? " " + lateDur : "");
              sCls = "pill-warn";
            }
            tdS.appendChild(el("span", "tech-pill " + sCls, sText));
            if (da.inf) tdS.appendChild(el("div", "tech-sub", "Otomatis (tanpa absen)"));
            dTr.appendChild(tdS);

            var tdIn = el("td", "num", da.in ? fmtTimeOnly(da.in) : "-");
            tdIn.setAttribute("data-label", "Jam Masuk");
            dTr.appendChild(tdIn);

            var tdOut = el("td", "num", da.out ? fmtTimeOnly(da.out) : "-");
            tdOut.setAttribute("data-label", "Jam Pulang");
            dTr.appendChild(tdOut);
            dTbody.appendChild(dTr);
          }
          dTbl.appendChild(dTbody);
          dWrap.appendChild(dTbl);
          dCard.appendChild(dWrap);
        }
        frag.appendChild(dCard);

        // E. Rincian gaji per minggu
        var techPays = [];
        for (var pi = 0; pi < payrolls.length; pi++) {
          var pr = payrolls[pi];
          if (!pr || pr.t !== tech.key) continue;
          var ws = pr.weekStart || "";
          var we = pr.weekEnd || "";
          if (!ws || !we || we < bounds.start || ws > bounds.end) continue;
          techPays.push(pr);
        }
        techPays.sort(function (a, b) {
          return String(b.weekStart || "").localeCompare(String(a.weekStart || ""));
        });

        var eCard = el("div", "card");
        var eHead = el("div", "tech-section-head");
        eHead.appendChild(el("div", "card-title", "E. Rincian Gaji per Minggu"));
        eHead.appendChild(el("span", "tech-pill pill-paid", fmtRp(rowStat.totalPay)));
        eCard.appendChild(eHead);
        if (!techPays.length) {
          eCard.appendChild(el("p", "muted-note", "Belum ada data gaji yang beririsan dengan periode ini."));
        } else {
          var eWrap = el("div", "table-wrap");
          var eTbl = el("table", "tech-detail-table is-wide");
          var eThead = el("thead");
          var eHr = el("tr");
          [
            { lbl: "Minggu", cls: "" },
            { lbl: "Pokok", cls: "num" },
            { lbl: "Bonus Poin", cls: "num" },
            { lbl: "Bonus Target", cls: "num" },
            { lbl: "Pot. Kasbon", cls: "num" },
            { lbl: "Total", cls: "num" },
            { lbl: "Status Bayar", cls: "" }
          ].forEach(function (c) { eHr.appendChild(el("th", c.cls, c.lbl)); });
          eThead.appendChild(eHr);
          eTbl.appendChild(eThead);
          var eTbody = el("tbody");
          for (var ei = 0; ei < techPays.length; ei++) {
            var ep = techPays[ei];
            var eTr = el("tr", "tech-clickable-row");
            eTr.setAttribute("tabindex", "0");
            eTr.setAttribute("role", "button");
            eTr.setAttribute("aria-label", "Buka slip gaji minggu " + (ep.weekCode || ""));
            (function (slipItem) {
              eTr.addEventListener("click", function () {
                openSlipGajiModal(tech, slipItem, defaultTargetPoints);
              });
              eTr.addEventListener("keydown", function (ev) {
                if (ev.key === "Enter" || ev.key === " ") {
                  ev.preventDefault();
                  openSlipGajiModal(tech, slipItem, defaultTargetPoints);
                }
              });
            })(ep);

            var tdW = el("td");
            tdW.setAttribute("data-label", "Minggu");
            tdW.appendChild(el("div", "strong", ep.weekCode || "-"));
            tdW.appendChild(el("div", "tech-sub", fmtShortDate(ep.weekStart) + " - " + fmtHumanDate(ep.weekEnd)));
            tdW.appendChild(el("div", "tech-slip-hint", "Lihat slip →"));
            eTr.appendChild(tdW);

            var tdBase = el("td", "num");
            tdBase.setAttribute("data-label", "Gaji Pokok");
            tdBase.appendChild(el("div", "", fmtRp(ep.baseSalary || 0)));
            var baseSub = (Number(ep.presentDays) || 0) + " hr hadir" + ((Number(ep.paidLeaveDays) || 0) > 0 ? " + " + ep.paidLeaveDays + " izin" : "");
            tdBase.appendChild(el("div", "tech-sub", baseSub));
            eTr.appendChild(tdBase);

            var tdBP = el("td", "num");
            tdBP.setAttribute("data-label", "Bonus Poin");
            tdBP.appendChild(el("div", "", fmtRp(ep.pointBonus || 0)));
            tdBP.appendChild(el("div", "tech-sub", numFmt.format(ep.totalPoints || 0) + " poin"));
            eTr.appendChild(tdBP);

            var tdBT = el("td", "num");
            tdBT.setAttribute("data-label", "Bonus Target");
            tdBT.appendChild(el("div", "", fmtRp(ep.targetBonus || 0)));
            var tgtVal = Number(ep.targetPoints) > 0 ? Number(ep.targetPoints) : defaultTargetPoints;
            tdBT.appendChild(el("div", "tech-sub", "Target " + numFmt.format(tgtVal)));
            eTr.appendChild(tdBT);

            var kasbonVal = Number(ep.kasbonDeduction) || 0;
            var tdK = el("td", "num", kasbonVal > 0 ? "-" + fmtRp(kasbonVal) : "Rp 0");
            tdK.setAttribute("data-label", "Potongan Kasbon");
            eTr.appendChild(tdK);

            var tdTot = el("td", "num strong", fmtRp(ep.totalPay || 0));
            tdTot.setAttribute("data-label", "Total");
            eTr.appendChild(tdTot);

            var tdPst = el("td");
            tdPst.setAttribute("data-label", "Status Bayar");
            var pstUp = String(ep.status || "").toUpperCase();
            if (ep.isEstimate || pstUp === "PERKIRAAN") {
              tdPst.appendChild(el("span", "tech-pill pill-est", "Perkiraan"));
              tdPst.appendChild(el("div", "tech-sub", ep.isCurrentWeek === false ? "Belum ditutup" : "Minggu berjalan"));
            } else if (pstUp === "DIBAYAR") {
              tdPst.appendChild(el("span", "tech-pill pill-paid", "Dibayar"));
              if (ep.paidAt) tdPst.appendChild(el("div", "tech-sub", fmtShortDateFromMs(ep.paidAt)));
            } else {
              tdPst.appendChild(el("span", "tech-pill pill-closed", "Tertutup"));
              if (ep.closedAt) tdPst.appendChild(el("div", "tech-sub", fmtShortDateFromMs(ep.closedAt)));
            }
            eTr.appendChild(tdPst);
            eTbody.appendChild(eTr);
          }
          eTbl.appendChild(eTbody);
          eWrap.appendChild(eTbl);
          eCard.appendChild(eWrap);
          eCard.appendChild(el("div", "tech-total-foot", "Rincian menggunakan slip mingguan yang sudah ditutup dan EmployeePayrollCalculator untuk perkiraan minggu berjalan."));
        }
        frag.appendChild(eCard);
        return frag;
      }

      function renderTeknisi(bounds) {
        var frag = document.createDocumentFragment();
        var td = (state.data && state.data.techData) || null;
        var techs = (td && Array.isArray(td.technicians)) ? td.technicians : [];
        var repairs = (td && Array.isArray(td.repairs)) ? td.repairs : [];
        var adjustments = (td && Array.isArray(td.adjustments)) ? td.adjustments : [];
        var attendance = (td && Array.isArray(td.attendance)) ? td.attendance : [];
        var payrolls = (td && Array.isArray(td.payrolls)) ? td.payrolls : [];
        var defaultTargetPoints = (td && Number(td.defaultTargetPoints) > 0) ? Number(td.defaultTargetPoints) : 50;
        var generatedAt = (state.data && state.data.generatedAt) || Date.now();

        if (!techs.length) {
          var emptyCard = el("div", "card");
          emptyCard.appendChild(el("div", "card-title", "Performa Teknisi"));
          emptyCard.appendChild(el("p", "muted-note", "Belum ada data teknisi aktif pada laporan ini. Pastikan laporan diterbitkan ulang dari aplikasi."));
          frag.appendChild(emptyCard);
          return frag;
        }

        // 1. Kumpulkan metrik per teknisi untuk periode aktif & periode sebelumnya
        var byKey = Object.create(null);
        for (var i = 0; i < techs.length; i++) {
          var tech = techs[i];
          byKey[tech.key] = {
            tech: tech,
            currUnits: 0,
            prevUnits: 0,
            currPointsRaw: 0,
            currAdj: 0,
            prevPointsRaw: 0,
            prevAdj: 0,
            currJenis: Object.create(null),
            hadir: 0,
            telat: 0,
            izin: 0,
            alpha: 0,
            totalPay: 0,
            closedPay: 0,
            estPay: 0,
            targetPoints: 0,
            weekCount: 0,
            paidWeeks: 0,
            closedWeeks: 0,
            estWeeks: 0,
            hasCurrentEst: false,
            hasPastEst: false,
            latestPaidAt: 0,
            latestClosedAt: 0
          };
        }

        for (var rIdx = 0; rIdx < repairs.length; rIdx++) {
          var r = repairs[rIdx];
          if (!r || !byKey[r.t]) continue;
          var stat = byKey[r.t];
          var d = r.d || "";
          var pts = r.w ? 0 : (Number(r.p) || 0);
          if (d >= bounds.start && d <= bounds.end) {
            stat.currUnits += 1;
            stat.currPointsRaw += pts;
            var jKey = String(r.j || "").trim();
            if (jKey) stat.currJenis[jKey] = (stat.currJenis[jKey] || 0) + 1;
          } else if (d >= bounds.prevStart && d <= bounds.prevEnd) {
            stat.prevUnits += 1;
            stat.prevPointsRaw += pts;
          }
        }

        for (var aIdx = 0; aIdx < adjustments.length; aIdx++) {
          var adj = adjustments[aIdx];
          if (!adj || !byKey[adj.t]) continue;
          var aStat = byKey[adj.t];
          var ad = adj.d || "";
          var delta = Number(adj.p) || 0;
          if (ad >= bounds.start && ad <= bounds.end) {
            aStat.currAdj += delta;
          } else if (ad >= bounds.prevStart && ad <= bounds.prevEnd) {
            aStat.prevAdj += delta;
          }
        }

        for (var atIdx = 0; atIdx < attendance.length; atIdx++) {
          var att = attendance[atIdx];
          if (!att || !byKey[att.t]) continue;
          var adKey = att.d || "";
          if (adKey < bounds.start || adKey > bounds.end) continue;
          var atStat = byKey[att.t];
          var stCode = String(att.s || "").toUpperCase();
          if (stCode === "ALPHA" && isSundayDateKey(adKey)) continue;
          if (stCode === "HADIR" || stCode === "TERLAMBAT" || stCode === "PULANG_AWAL") {
            atStat.hadir += 1;
            if (att.late || stCode === "TERLAMBAT") {
              atStat.telat += 1;
            }
          } else if (stCode === "IZIN") {
            atStat.izin += 1;
          } else if (stCode === "ALPHA") {
            atStat.alpha += 1;
          }
        }

        for (var pIdx = 0; pIdx < payrolls.length; pIdx++) {
          var pr = payrolls[pIdx];
          if (!pr || !byKey[pr.t]) continue;
          var wStart = pr.weekStart || "";
          var wEnd = pr.weekEnd || "";
          if (!wStart || !wEnd) continue;
          if (wEnd < bounds.start || wStart > bounds.end) continue;
          var pStat = byKey[pr.t];
          var pay = Number(pr.totalPay) || 0;
          var tgt = Number(pr.targetPoints) > 0 ? Number(pr.targetPoints) : defaultTargetPoints;
          pStat.totalPay += pay;
          pStat.targetPoints += tgt;
          pStat.weekCount += 1;
          var pStatus = String(pr.status || "").toUpperCase();
          if (pr.isEstimate || pStatus === "PERKIRAAN") {
            pStat.estPay += pay;
            pStat.estWeeks += 1;
            if (pr.isCurrentWeek === false) pStat.hasPastEst = true;
            else pStat.hasCurrentEst = true;
          } else if (pStatus === "DIBAYAR") {
            pStat.closedPay += pay;
            pStat.paidWeeks += 1;
            if (pr.paidAt && pr.paidAt > pStat.latestPaidAt) pStat.latestPaidAt = pr.paidAt;
          } else {
            pStat.closedPay += pay;
            pStat.closedWeeks += 1;
            if (pr.closedAt && pr.closedAt > pStat.latestClosedAt) pStat.latestClosedAt = pr.closedAt;
          }
        }

        var rows = [];
        var totalCurrUnits = 0;
        var totalPrevUnits = 0;
        var totalHeld = 0;
        var totalOverdue = 0;
        var totalPayAll = 0;
        var totalClosedPayAll = 0;
        var totalEstPayAll = 0;

        for (var k = 0; k < techs.length; k++) {
          var st = byKey[techs[k].key];
          st.currPoints = Math.max(0, st.currPointsRaw + st.currAdj);
          st.prevPoints = Math.max(0, st.prevPointsRaw + st.prevAdj);
          if (st.targetPoints <= 0) st.targetPoints = defaultTargetPoints;
          var topJenis = "";
          var topJenisCount = 0;
          var jKeys = Object.keys(st.currJenis);
          for (var j = 0; j < jKeys.length; j++) {
            var jk = jKeys[j];
            if (st.currJenis[jk] > topJenisCount) {
              topJenisCount = st.currJenis[jk];
              topJenis = jk;
            }
          }
          st.spesialisasi = topJenis || (st.tech.topJenis || "");
          st.spesialisasiIsFallback = !topJenis && Boolean(st.tech.topJenis);
          totalCurrUnits += st.currUnits;
          totalPrevUnits += st.prevUnits;
          totalHeld += Number(st.tech.heldCount) || 0;
          totalOverdue += Number(st.tech.overdueCount) || 0;
          totalPayAll += st.totalPay;
          totalClosedPayAll += st.closedPay;
          totalEstPayAll += st.estPay;
          rows.push(st);
        }

        rows.sort(function (a, b) {
          if (b.currUnits !== a.currUnits) return b.currUnits - a.currUnits;
          if (b.currPoints !== a.currPoints) return b.currPoints - a.currPoints;
          return String(a.tech.name || "").localeCompare(String(b.tech.name || ""), "id");
        });

        if (state.selectedTechKey && byKey[state.selectedTechKey]) {
          return buildTechnicianDetailView(byKey[state.selectedTechKey], td, bounds, generatedAt, defaultTargetPoints);
        }
        if (state.selectedTechKey && !byKey[state.selectedTechKey]) {
          state.selectedTechKey = null;
        }
        if (state.techRestoreScrollY !== null && state.techRestoreScrollY !== undefined) {
          var backY = state.techRestoreScrollY;
          state.techRestoreScrollY = null;
          setTimeout(function () {
            window.scrollTo(0, backY);
          }, 0);
        }

        // 1. KARTU RINGKASAN
        var avgPerTech = techs.length > 0 ? (totalCurrUnits / techs.length) : 0;
        var kpiGrid = el("div", "kpi-grid");
        kpiGrid.appendChild(buildKpiCard(
          "Teknisi Aktif",
          numFmt.format(techs.length) + " org",
          null,
          "Mode gaji penuh (aktif)"
        ));
        kpiGrid.appendChild(buildKpiCard(
          "Total Unit Selesai",
          numFmt.format(totalCurrUnits) + " unit",
          computeTrendDelta(totalCurrUnits, totalPrevUnits, false),
          "Banding " + bounds.prevLabel + " (" + numFmt.format(totalPrevUnits) + ")"
        ));
        kpiGrid.appendChild(buildKpiCard(
          "Rata-rata / Teknisi",
          avgPerTech.toFixed(1).replace(".", ",") + " unit",
          null,
          "Periode " + bounds.label.toLowerCase()
        ));
        kpiGrid.appendChild(buildKpiCard(
          "Unit Masih Dipegang",
          numFmt.format(totalHeld) + " unit",
          null,
          "Servis aktif saat diterbitkan"
        ));
        kpiGrid.appendChild(buildKpiCard(
          "Overdue (> 3 Hari)",
          numFmt.format(totalOverdue) + " unit",
          {
            text: totalOverdue > 0 ? "Perlu pantau" : "Aman",
            cls: totalOverdue > 0 ? "delta delta-neg" : "delta delta-pos"
          },
          "Dari unit yang sedang dipegang"
        ));
        var paySub = totalEstPayAll > 0 && totalClosedPayAll > 0
          ? "Slip " + fmtRp(totalClosedPayAll) + " • Perkiraan " + fmtRp(totalEstPayAll)
          : (totalEstPayAll > 0 ? "Perkiraan minggu berjalan" : (totalClosedPayAll > 0 ? "Dari slip tertutup / dibayar" : "Belum ada slip di periode ini"));
        kpiGrid.appendChild(buildKpiCard(
          "Total Perkiraan Gaji",
          fmtRp(totalPayAll),
          totalEstPayAll > 0 ? { text: "Ada Perkiraan", cls: "delta delta-warn" } : null,
          paySub
        ));
        frag.appendChild(kpiGrid);

        // 2. HADIR HARI INI (Snapshot saat diterbitkan)
        var todayCard = el("div", "card");
        var todayHead = el("div", "card-head-row");
        todayHead.appendChild(el("div", "card-title", "Hadir Hari Ini"));
        todayHead.appendChild(el("span", "tech-pill pill-est", "Data diterbitkan: " + fmtTimeOnly(generatedAt) + " • " + fmtShortDateFromMs(generatedAt)));
        todayCard.appendChild(todayHead);
        todayCard.appendChild(el("p", "muted-note", "Snapshot kehadiran hari ini (" + fmtHumanDate((td && td.todayKey) || fmtDateKey(new Date(generatedAt))) + ") saat laporan terakhir diterbitkan. Tidak berubah oleh filter periode."));

        var listMasuk = [];
        var listBelum = [];
        var listIzinAlpha = [];
        for (var tIdx = 0; tIdx < techs.length; tIdx++) {
          var tt = techs[tIdx];
          var ts = String(tt.todayStatus || "BELUM").toUpperCase();
          if (ts === "MASUK") listMasuk.push(tt);
          else if (ts === "IZIN" || ts === "ALPHA") listIzinAlpha.push(tt);
          else listBelum.push(tt);
        }

        function buildTodayBucket(title, cls, items, mode) {
          var box = el("div", "today-card " + cls);
          var head = el("div", "today-card-head");
          head.appendChild(el("span", "today-card-title", title));
          head.appendChild(el("span", "today-card-count", String(items.length)));
          box.appendChild(head);
          if (!items.length) {
            box.appendChild(el("div", "muted-note", "Tidak ada"));
            return box;
          }
          var ul = el("div", "today-list");
          for (var ii = 0; ii < items.length; ii++) {
            var it = items[ii];
            var rowEl = el("div", "today-item");
            rowEl.appendChild(el("span", "today-item-name", it.name || "-"));
            if (mode === "masuk") {
              var mText = it.todayCheckInAt ? fmtTimeOnly(it.todayCheckInAt) : "Masuk";
              if (it.todayIsLate) {
                var todayLateDur = fmtLateDuration(it.todayLateMin, true);
                var lateText = mText + " • Telat" + (todayLateDur ? " " + todayLateDur : "");
                rowEl.appendChild(el("span", "tech-pill pill-warn", lateText));
              } else {
                rowEl.appendChild(el("span", "today-item-meta", mText));
              }
            } else if (mode === "izin") {
              var stLbl = String(it.todayStatus || "").toUpperCase() === "ALPHA" ? "Alpha" : "Izin";
              rowEl.appendChild(el("span", stLbl === "Alpha" ? "tech-pill pill-danger" : "tech-pill pill-warn", stLbl));
            } else {
              rowEl.appendChild(el("span", "today-item-meta", "Belum absen"));
            }
            ul.appendChild(rowEl);
          }
          box.appendChild(ul);
          return box;
        }

        var todayGrid = el("div", "today-grid");
        todayGrid.appendChild(buildTodayBucket("Sudah Masuk", "is-masuk", listMasuk, "masuk"));
        todayGrid.appendChild(buildTodayBucket("Belum Masuk", "is-belum", listBelum, "belum"));
        todayGrid.appendChild(buildTodayBucket("Izin / Alpha", "is-izin", listIzinAlpha, "izin"));
        todayCard.appendChild(todayGrid);
        frag.appendChild(todayCard);

        // 3. GRAFIK BAR HADIR, TELAT, ALPHA PER TEKNISI
        var chartCard = el("div", "card");
        chartCard.appendChild(el("div", "card-title", "Grafik Kehadiran per Teknisi"));
        chartCard.appendChild(el("p", "muted-note", "Hadir = total hari masuk (termasuk terlambat). Periode: " + bounds.label + "."));

        var legend = el("div", "tech-legend");
        function addLegend(label, swCls) {
          var item = el("span", "tech-legend-item");
          item.appendChild(el("span", "tech-swatch " + swCls));
          item.appendChild(el("span", "", label));
          legend.appendChild(item);
        }
        addLegend("Hadir", "swatch-hadir");
        addLegend("Telat", "swatch-telat");
        addLegend("Alpha", "swatch-alpha");
        chartCard.appendChild(legend);

        var maxAttVal = 1;
        for (var m = 0; m < rows.length; m++) {
          if (rows[m].hadir > maxAttVal) maxAttVal = rows[m].hadir;
          if (rows[m].telat > maxAttVal) maxAttVal = rows[m].telat;
          if (rows[m].alpha > maxAttVal) maxAttVal = rows[m].alpha;
        }

        var chartList = el("div", "tech-chart-list");
        for (var c = 0; c < rows.length; c++) {
          var cr = rows[c];
          var cRow = el("div", "tech-chart-row");
          var nameHead = el("div", "tech-chart-name");
          nameHead.appendChild(el("span", "", cr.tech.name || "-"));
          if (cr.alpha >= 2) {
            nameHead.appendChild(el("span", "tech-pill pill-danger", "Alpha " + cr.alpha + " hr"));
          } else if (cr.telat >= 3) {
            nameHead.appendChild(el("span", "tech-pill pill-warn", "Telat " + cr.telat + "x"));
          }
          cRow.appendChild(nameHead);

          var grp = el("div", "tech-bar-group");
          function addBarLine(lbl, val, fillCls) {
            var line = el("div", "tech-bar-line");
            line.appendChild(el("span", "tech-bar-lbl", lbl));
            var track = el("div", "tech-bar-track");
            var fill = el("div", "tech-bar-fill " + fillCls);
            fill.style.width = (val > 0 ? Math.max(4, Math.round((val / maxAttVal) * 100)) : 0) + "%";
            track.appendChild(fill);
            line.appendChild(track);
            line.appendChild(el("span", "tech-bar-num", String(val)));
            grp.appendChild(line);
          }
          addBarLine("Hadir", cr.hadir, "fill-hadir");
          addBarLine("Telat", cr.telat, "fill-telat");
          addBarLine("Alpha", cr.alpha, "fill-alpha");
          cRow.appendChild(grp);
          chartList.appendChild(cRow);
        }
        chartCard.appendChild(chartList);
        frag.appendChild(chartCard);

        // 4. RANKING PERFORMA TEKNISI (urut unit selesai)
        var rankCard = el("div", "card");
        rankCard.appendChild(el("div", "card-title", "Ranking Teknisi"));
        rankCard.appendChild(el("p", "muted-note", "Diurutkan berdasarkan unit selesai terbanyak. Baris kuning: telat >= 3. Baris merah: alpha >= 2. Garansi = 0 poin. Gaji minggu tertutup berasal dari slip, minggu berjalan sebagai perkiraan."));

        var tableWrap = el("div", "table-wrap");
        var tbl = el("table", "tech-table");
        var thead = el("thead");
        var hr = el("tr");
        var cols = [
          { lbl: "#", cls: "" },
          { lbl: "Teknisi", cls: "" },
          { lbl: "Spesialisasi", cls: "" },
          { lbl: "Unit Selesai", cls: "num" },
          { lbl: "Poin", cls: "num" },
          { lbl: "Progress Target", cls: "" },
          { lbl: "Unit / Hari", cls: "num" },
          { lbl: "Absensi (H/T/I/A)", cls: "num" },
          { lbl: "Total Gaji", cls: "num" },
          { lbl: "Status Bayar", cls: "" }
        ];
        for (var ci = 0; ci < cols.length; ci++) {
          hr.appendChild(el("th", cols[ci].cls, cols[ci].lbl));
        }
        thead.appendChild(hr);
        tbl.appendChild(thead);

        var tbody = el("tbody");
        for (var ri = 0; ri < rows.length; ri++) {
          var row = rows[ri];
          var trCls = "";
          if (row.alpha >= 2) trCls = "tech-row-danger";
          else if (row.telat >= 3) trCls = "tech-row-warn";
          var tr = el("tr", (trCls ? trCls + " " : "") + "tech-clickable-row");
          tr.setAttribute("tabindex", "0");
          tr.setAttribute("role", "button");
          tr.setAttribute("aria-label", "Buka detail teknisi " + (row.tech.name || ""));
          (function (tKey) {
            tr.addEventListener("click", function () {
              openTechDetail(tKey);
            });
            tr.addEventListener("keydown", function (ev) {
              if (ev.key === "Enter" || ev.key === " ") {
                ev.preventDefault();
                openTechDetail(tKey);
              }
            });
          })(row.tech.key);

          var tdRank = el("td", "", "#" + (ri + 1));
          tdRank.setAttribute("data-label", "Peringkat");
          tr.appendChild(tdRank);

          var tdName = el("td", "tech-name-cell");
          tdName.setAttribute("data-label", "Teknisi");
          var nameBox = el("div");
          var nameBtn = el("button", "tech-name-btn", row.tech.name || "-");
          nameBtn.type = "button";
          (function (tKey) {
            nameBtn.addEventListener("click", function (ev) {
              ev.stopPropagation();
              openTechDetail(tKey);
            });
          })(row.tech.key);
          nameBox.appendChild(nameBtn);
          nameBox.appendChild(el("div", "tech-sub", "Masa kerja: " + fmtTenure(row.tech.joinedAt, generatedAt)));
          if (row.alpha >= 2 || row.telat >= 3) {
            var flags = el("div", "tech-flag-row");
            if (row.alpha >= 2) flags.appendChild(el("span", "tech-pill pill-danger", "Alpha " + row.alpha));
            if (row.telat >= 3) flags.appendChild(el("span", "tech-pill pill-warn", "Telat " + row.telat));
            nameBox.appendChild(flags);
          }
          tdName.appendChild(nameBox);
          tr.appendChild(tdName);

          var tdSpec = el("td");
          tdSpec.setAttribute("data-label", "Spesialisasi");
          if (row.spesialisasi) {
            var specBox = el("div");
            specBox.appendChild(el("div", "", row.spesialisasi));
            if (row.spesialisasiIsFallback) {
              specBox.appendChild(el("div", "tech-sub", "(Riwayat)"));
            }
            tdSpec.appendChild(specBox);
          } else {
            tdSpec.textContent = "-";
          }
          tr.appendChild(tdSpec);

          var tdUnits = el("td", "num");
          tdUnits.setAttribute("data-label", "Unit Selesai");
          var unitBox = el("div");
          unitBox.appendChild(el("div", "strong", numFmt.format(row.currUnits) + " unit"));
          var uDelta = computeTrendDelta(row.currUnits, row.prevUnits, false);
          unitBox.appendChild(el("span", uDelta.cls, uDelta.text));
          tdUnits.appendChild(unitBox);
          tr.appendChild(tdUnits);

          var tdPts = el("td", "num");
          tdPts.setAttribute("data-label", "Poin");
          var ptsBox = el("div");
          ptsBox.appendChild(el("div", "strong", numFmt.format(row.currPoints) + " poin"));
          var pDelta = computeTrendDelta(row.currPoints, row.prevPoints, false);
          ptsBox.appendChild(el("span", pDelta.cls, pDelta.text));
          tdPts.appendChild(ptsBox);
          tr.appendChild(tdPts);

          var tdProg = el("td");
          tdProg.setAttribute("data-label", "Progress Target");
          var progWrap = el("div", "tech-prog-wrap");
          var pct = row.targetPoints > 0 ? Math.round((row.currPoints / row.targetPoints) * 100) : 0;
          var pctClamped = Math.min(100, Math.max(0, pct));
          progWrap.appendChild(el("div", "tech-sub", numFmt.format(row.currPoints) + " / " + numFmt.format(row.targetPoints) + " (" + pct + "%)"));
          var pTrack = el("div", "tech-prog-track");
          var pFill = el("div", "tech-prog-fill" + (pct >= 100 ? " is-done" : ""));
          pFill.style.width = pctClamped + "%";
          pTrack.appendChild(pFill);
          progWrap.appendChild(pTrack);
          if (row.weekCount > 1) {
            progWrap.appendChild(el("div", "tech-sub", row.weekCount + " minggu"));
          }
          tdProg.appendChild(progWrap);
          tr.appendChild(tdProg);

          var uph = row.hadir > 0 ? (row.currUnits / row.hadir).toFixed(1).replace(".", ",") : "-";
          var tdUph = el("td", "num", uph === "-" ? "-" : uph + " / hr");
          tdUph.setAttribute("data-label", "Unit / Hari Hadir");
          tr.appendChild(tdUph);

          var tdAtt = el("td", "num");
          tdAtt.setAttribute("data-label", "Hadir/Telat/Izin/Alpha");
          var attWrap = el("div", "tech-att-chips");
          attWrap.appendChild(el("span", "tech-att-chip c-h", "H:" + row.hadir));
          attWrap.appendChild(el("span", "tech-att-chip c-t", "T:" + row.telat));
          attWrap.appendChild(el("span", "tech-att-chip", "I:" + row.izin));
          attWrap.appendChild(el("span", "tech-att-chip c-a", "A:" + row.alpha));
          tdAtt.appendChild(attWrap);
          tr.appendChild(tdAtt);

          var tdPay = el("td", "num");
          tdPay.setAttribute("data-label", "Total Gaji");
          var payBox = el("div");
          payBox.appendChild(el("div", "strong", fmtRp(row.totalPay)));
          if (row.estPay > 0 && row.closedPay > 0) {
            payBox.appendChild(el("div", "tech-sub", "Slip " + fmtCompactRp(row.closedPay) + " + Est " + fmtCompactRp(row.estPay)));
          } else if (row.estPay > 0) {
            payBox.appendChild(el("div", "tech-sub", "Perkiraan"));
          }
          tdPay.appendChild(payBox);
          tr.appendChild(tdPay);

          var tdSt = el("td");
          tdSt.setAttribute("data-label", "Status Bayar");
          var stBox = el("div");
          if (row.weekCount === 0) {
            stBox.appendChild(el("span", "tech-pill pill-est", "Belum ada slip"));
          } else if (row.estWeeks > 0 && row.paidWeeks === 0 && row.closedWeeks === 0) {
            stBox.appendChild(el("span", "tech-pill pill-est", "Perkiraan"));
            var estSub = (row.hasPastEst && !row.hasCurrentEst) ? "Belum ditutup" : (row.hasPastEst ? "Ada perkiraan" : "Minggu berjalan");
            stBox.appendChild(el("div", "tech-sub", estSub));
          } else if (row.paidWeeks > 0 && row.closedWeeks === 0 && row.estWeeks === 0) {
            stBox.appendChild(el("span", "tech-pill pill-paid", "Dibayar"));
            if (row.latestPaidAt) stBox.appendChild(el("div", "tech-sub", fmtShortDateFromMs(row.latestPaidAt)));
          } else if (row.closedWeeks > 0 && row.paidWeeks === 0 && row.estWeeks === 0) {
            stBox.appendChild(el("span", "tech-pill pill-closed", "Tertutup"));
            if (row.latestClosedAt) stBox.appendChild(el("div", "tech-sub", fmtShortDateFromMs(row.latestClosedAt)));
          } else {
            var parts = [];
            if (row.paidWeeks > 0) parts.push("Dibayar " + row.paidWeeks);
            if (row.closedWeeks > 0) parts.push("Tertutup " + row.closedWeeks);
            if (row.estWeeks > 0) parts.push("Perkiraan " + row.estWeeks);
            stBox.appendChild(el("span", row.closedWeeks > 0 ? "tech-pill pill-closed" : "tech-pill pill-paid", parts.join(" • ")));
            var latestDt = row.latestPaidAt || row.latestClosedAt;
            if (latestDt) stBox.appendChild(el("div", "tech-sub", fmtShortDateFromMs(latestDt)));
          }
          tdSt.appendChild(stBox);
          tr.appendChild(tdSt);

          tbody.appendChild(tr);
        }
        tbl.appendChild(tbody);
        tableWrap.appendChild(tbl);
        rankCard.appendChild(tableWrap);
        frag.appendChild(rankCard);

        return frag;
      }

"""

        private const val REPORT_HTML_SCRIPT_INVENTORY: String = """      function sumPartDaysInRange(dayMapObj, startKey, endKey) {
        if (!dayMapObj || typeof dayMapObj !== "object") return 0;
        var total = 0;
        var keys = Object.keys(dayMapObj);
        for (var i = 0; i < keys.length; i++) {
          var k = keys[i];
          if (k >= startKey && k <= endKey) {
            total += Number(dayMapObj[k]) || 0;
          }
        }
        return total;
      }

      function sumPartFinInRange(dayQtyMap, dayFinMap, startKey, endKey) {
        var qty = sumPartDaysInRange(dayQtyMap, startKey, endKey);
        var rev = 0;
        var cost = 0;
        var est = false;
        if (dayFinMap && typeof dayFinMap === "object") {
          var fKeys = Object.keys(dayFinMap);
          for (var i = 0; i < fKeys.length; i++) {
            var dk = fKeys[i];
            if (dk >= startKey && dk <= endKey) {
              var dObj = dayFinMap[dk];
              if (dObj && typeof dObj === "object") {
                rev += Number(dObj.r) || 0;
                cost += Number(dObj.c) || 0;
                if (dObj.e) est = true;
              }
            }
          }
        }
        return { qty: qty, rev: rev, cost: cost, profit: rev - cost, est: est };
      }

      function buildInventoryInactiveBadge(reasonText) {
        var b = el("span", "inv-badge-inactive", "Belum aktif");
        if (reasonText) b.title = reasonText;
        return b;
      }

      function openInvDetail(partId) {
        state.invSavedScrollY = window.scrollY || window.pageYOffset || 0;
        state.selectedInvPartId = partId;
        state.invDetailScrollPending = true;
        render();
      }

      function makeInvRowInteractive(tr, partId, nameText) {
        tr.classList.add("inv-clickable-row");
        tr.setAttribute("tabindex", "0");
        tr.setAttribute("role", "button");
        tr.setAttribute("aria-label", "Lihat detail barang " + (nameText || ""));
        tr.addEventListener("click", function () {
          openInvDetail(partId);
        });
        tr.addEventListener("keydown", function (ev) {
          if (ev.key === "Enter" || ev.key === " ") {
            ev.preventDefault();
            openInvDetail(partId);
          }
        });
      }

      function fmtDaysAgoText(tsMs, refMs) {
        if (!tsMs) return "Belum pernah keluar";
        var diffDays = Math.max(0, Math.floor((refMs - tsMs) / 86400000));
        var dStr = fmtShortDateFromMs(tsMs);
        if (diffDays === 0) return "Hari ini (" + dStr + ")";
        return numFmt.format(diffDays) + " hari lalu (" + dStr + ")";
      }

      function buildInvChannelRanking(items, channel, bounds) {
        var qtyProp = channel === "retail" ? "retailDays" : "serviceDays";
        var finProp = channel === "retail" ? "retailFinDays" : "serviceFinDays";

        function sortRows(arr) {
          arr.sort(function (a, b) {
            if (b.qty !== a.qty) return b.qty - a.qty;
            if (b.rev !== a.rev) return b.rev - a.rev;
            return String(a.item.name || "").localeCompare(String(b.item.name || ""), "id", { sensitivity: "base" });
          });
        }

        var prevRows = [];
        var currRows = [];
        for (var i = 0; i < items.length; i++) {
          var it = items[i];
          var prevStat = sumPartFinInRange(it[qtyProp], it[finProp], bounds.prevStart, bounds.prevEnd);
          if (prevStat.qty > 0) {
            prevRows.push({ item: it, qty: prevStat.qty, rev: prevStat.rev });
          }
          var currStat = sumPartFinInRange(it[qtyProp], it[finProp], bounds.start, bounds.end);
          if (currStat.qty > 0) {
            currRows.push({
              item: it,
              qty: currStat.qty,
              rev: currStat.rev,
              cost: currStat.cost,
              profit: currStat.profit,
              est: currStat.est
            });
          }
        }
        sortRows(prevRows);
        sortRows(currRows);

        var prevRankById = Object.create(null);
        for (var p = 0; p < prevRows.length; p++) {
          prevRankById[String(prevRows[p].item.id)] = p + 1;
        }
        var hasPrev = prevRows.length > 0;

        for (var c = 0; c < currRows.length; c++) {
          var rank = c + 1;
          var prevRank = prevRankById[String(currRows[c].item.id)];
          var rDelta;
          if (!hasPrev) {
            rDelta = { text: "-", cls: "delta delta-neu" };
          } else if (!prevRank) {
            rDelta = { text: "Baru", cls: "delta delta-pos" };
          } else if (prevRank > rank) {
            rDelta = { text: "▲ " + numFmt.format(prevRank - rank), cls: "delta delta-pos" };
          } else if (prevRank < rank) {
            rDelta = { text: "▼ " + numFmt.format(rank - prevRank), cls: "delta delta-neg" };
          } else {
            rDelta = { text: "= Tetap", cls: "delta delta-neu" };
          }
          currRows[c].rank = rank;
          currRows[c].rankDelta = rDelta;
        }
        return currRows;
      }

      function buildInvRankingCard(titleText, subNoteText, rows, showAllFlag, onToggleShowAll) {
        var card = el("div", "card");
        var head = el("div", "inv-rank-card-head");
        head.appendChild(el("div", "card-title", titleText));
        head.appendChild(el("span", "tech-pill pill-est", numFmt.format(rows.length) + " item"));
        card.appendChild(head);
        card.appendChild(el("p", "muted-note", subNoteText));

        if (!rows.length) {
          card.appendChild(el("p", "muted-note", "Belum ada item yang tercatat pada periode ini."));
          return card;
        }

        var visibleRows = (!showAllFlag && rows.length > 10) ? rows.slice(0, 10) : rows;
        var wrap = el("div", "table-wrap");
        var tbl = el("table", "inv-rank-table");
        var thead = el("thead");
        var hr = el("tr");
        [
          { lbl: "Peringkat", cls: "" },
          { lbl: "Nama", cls: "" },
          { lbl: "▲▼ Peringkat", cls: "" },
          { lbl: "Jumlah", cls: "num" },
          { lbl: "Omzet", cls: "num" },
          { lbl: "Keuntungan", cls: "num" }
        ].forEach(function (h) {
          hr.appendChild(el("th", h.cls, h.lbl));
        });
        thead.appendChild(hr);
        tbl.appendChild(thead);

        var tbody = el("tbody");
        var totQty = 0;
        var totRev = 0;
        var totProfit = 0;
        var anyEst = false;

        for (var i = 0; i < visibleRows.length; i++) {
          var row = visibleRows[i];
          var it = row.item;
          totQty += row.qty;
          totRev += row.rev;
          totProfit += row.profit;
          if (row.est) anyEst = true;

          var tr = el("tr");
          makeInvRowInteractive(tr, it.id, it.name);

          var tdRank = el("td", "strong", "#" + row.rank);
          tdRank.setAttribute("data-label", "Peringkat");
          tr.appendChild(tdRank);

          var tdName = el("td");
          tdName.setAttribute("data-label", "Nama");
          var nBox = el("div");
          nBox.appendChild(el("div", "inv-name-main", it.name || "-"));
          var metaSub = [];
          if (it.sku) metaSub.push("SKU: " + it.sku);
          if (it.location) metaSub.push("Rak: " + it.location);
          if (metaSub.length) nBox.appendChild(el("div", "inv-sub", metaSub.join(" • ")));
          tdName.appendChild(nBox);
          tr.appendChild(tdName);

          var tdDelta = el("td");
          tdDelta.setAttribute("data-label", "▲▼ Peringkat");
          tdDelta.appendChild(el("span", row.rankDelta.cls, row.rankDelta.text));
          tr.appendChild(tdDelta);

          var tdQty = el("td", "num strong", numFmt.format(row.qty) + " pcs");
          tdQty.setAttribute("data-label", "Jumlah");
          tr.appendChild(tdQty);

          var tdRev = el("td", "num", fmtRp(row.rev));
          tdRev.setAttribute("data-label", "Omzet");
          tr.appendChild(tdRev);

          var tdProfit = el("td", "num");
          tdProfit.setAttribute("data-label", "Keuntungan");
          var pWrap = el("div");
          var pValEl = el("span", row.profit >= 0 ? "text-pos strong" : "text-neg strong", fmtRp(row.profit));
          pWrap.appendChild(pValEl);
          if (row.est) {
            var estBadge = el("span", "inv-badge-est", "estimasi");
            estBadge.title = "Modal saat transaksi tidak tersimpan pada sebagian/seluruh transaksi, dihitung memakai modal sekarang.";
            pWrap.appendChild(estBadge);
          }
          tdProfit.appendChild(pWrap);
          tr.appendChild(tdProfit);

          tbody.appendChild(tr);
        }

        if (rows.length > 0) {
          var totTr = el("tr", "total-row");
          var totLbl = el("td", null, visibleRows.length < rows.length ? ("Top " + visibleRows.length) : "Total");
          totLbl.setAttribute("data-label", "Ringkasan");
          totTr.appendChild(totLbl);
          var totSub = el("td", null, numFmt.format(visibleRows.length) + " item tampil");
          totSub.setAttribute("data-label", "Item");
          totTr.appendChild(totSub);
          var totD = el("td", null, "-");
          totD.setAttribute("data-label", "▲▼ Peringkat");
          totTr.appendChild(totD);
          var totQ = el("td", "num", numFmt.format(totQty) + " pcs");
          totQ.setAttribute("data-label", "Jumlah");
          totTr.appendChild(totQ);
          var totR = el("td", "num", fmtRp(totRev));
          totR.setAttribute("data-label", "Omzet");
          totTr.appendChild(totR);
          var totP = el("td", "num");
          totP.setAttribute("data-label", "Keuntungan");
          totP.appendChild(el("span", null, fmtRp(totProfit)));
          if (anyEst) totP.appendChild(el("span", "inv-badge-est", "estimasi"));
          totTr.appendChild(totP);
          tbody.appendChild(totTr);
        }

        tbl.appendChild(tbody);
        wrap.appendChild(tbl);
        card.appendChild(wrap);

        if (rows.length > 10) {
          var btnWrap = el("div", "inv-showall-wrap");
          var toggleBtn = el("button", "btn btn-outline",
            showAllFlag ? "Tampilkan Top 10" : ("Lihat Semua (" + numFmt.format(rows.length) + ")"));
          toggleBtn.type = "button";
          toggleBtn.addEventListener("click", onToggleShowAll);
          btnWrap.appendChild(toggleBtn);
          card.appendChild(btnWrap);
        }

        return card;
      }

      function buildInventoryDetailView(item, caps, summary, generatedAt) {
        var frag = document.createDocumentFragment();

        var headerCard = el("div", "card inv-detail-header");
        var topRow = el("div", "tech-detail-title-row");
        var leftWrap = el("div", "tech-detail-name-wrap");
        var backBtn = el("button", "btn btn-outline", "← Kembali");
        backBtn.type = "button";
        backBtn.addEventListener("click", function () {
          state.selectedInvPartId = null;
          state.invDetailScrollPending = false;
          state.invRestoreScrollY = state.invSavedScrollY;
          render();
        });
        leftWrap.appendChild(backBtn);
        leftWrap.appendChild(el("h2", "tech-detail-name", item.name || "-"));
        if (item.condition === "empty") {
          leftWrap.appendChild(el("span", "tech-pill pill-danger", "Stok Kosong"));
        } else if (item.condition === "low") {
          leftWrap.appendChild(el("span", "tech-pill pill-warn", "Stok Menipis"));
        } else {
          leftWrap.appendChild(el("span", "tech-pill pill-paid", "Stok Aman"));
        }
        if (item.isDeadStock) {
          leftWrap.appendChild(el("span", "tech-pill pill-warn", "Dead Stock >= 90h"));
        }
        topRow.appendChild(leftWrap);
        headerCard.appendChild(topRow);

        if (state.invDetailScrollPending) {
          state.invDetailScrollPending = false;
          setTimeout(function () {
            if (headerCard && headerCard.scrollIntoView) {
              headerCard.scrollIntoView({ behavior: "smooth", block: "start" });
            }
          }, 0);
        }

        // Info Rak, SKU, Supplier Utama
        var metaGrid = el("div", "inv-detail-meta-grid");
        var rakBox = el("div", "inv-meta-box");
        rakBox.appendChild(el("div", "inv-meta-lbl", "Rak / Lokasi"));
        rakBox.appendChild(el("div", "inv-meta-val", item.location || "-"));
        metaGrid.appendChild(rakBox);

        var skuBox = el("div", "inv-meta-box");
        skuBox.appendChild(el("div", "inv-meta-lbl", "SKU"));
        skuBox.appendChild(el("div", "inv-meta-val", item.sku || "-"));
        metaGrid.appendChild(skuBox);

        var supBox = el("div", "inv-meta-box");
        supBox.appendChild(el("div", "inv-meta-lbl", "Supplier Utama"));
        var supVal = el("div", "inv-meta-val");
        supVal.appendChild(buildInventoryInactiveBadge(caps.supplierReason));
        supBox.appendChild(supVal);
        supBox.appendChild(el("div", "inv-sub", caps.supplierReason || "Data supplier utama belum dicatat di database."));
        metaGrid.appendChild(supBox);
        headerCard.appendChild(metaGrid);

        var stockNum = Number(item.stock) || 0;
        var minNum = Number(item.minStock) || 0;
        var out30d = Number(item.out30d) || 0;
        var predText = "-";
        var predSub = "Keluar 30h: " + numFmt.format(out30d) + " pcs (min. 5 pcs)";
        if (out30d >= 5) {
          var avg30 = out30d / 30;
          predText = stockNum <= 0 ? "Sudah habis" : ((stockNum / avg30) < 1 ? "< 1 hari" : ("~" + numFmt.format(Math.round(stockNum / avg30)) + " hari"));
          predSub = "Rata-rata keluar " + pctFmt.format(avg30) + " pcs/hari";
        } else {
          predText = "Belum cukup data";
        }

        var kpiMini = el("div", "kpi-grid");
        kpiMini.appendChild(buildKpiCard("Stok Tersedia", numFmt.format(stockNum) + " pcs", null, "Stok minimum: " + numFmt.format(minNum) + " pcs"));
        kpiMini.appendChild(buildKpiCard("Modal Sekarang", fmtRp(item.costPrice || 0), null, "Harga beli per pcs"));
        kpiMini.appendChild(buildKpiCard("Harga Jual", fmtRp(item.sellPrice || 0), null, "Harga jual katalog"));
        kpiMini.appendChild(buildKpiCard("Modal Tertahan", fmtRp(item.stockValue || (stockNum * (Number(item.costPrice) || 0))), null, "Stok x modal sekarang"));
        kpiMini.appendChild(buildKpiCard("Terakhir Keluar", item.lastOutAt ? fmtShortDateFromMs(item.lastOutAt) : "Belum pernah", null, fmtDaysAgoText(item.lastOutAt, generatedAt)));
        kpiMini.appendChild(buildKpiCard("Prediksi Habis", predText, null, predSub));
        headerCard.appendChild(kpiMini);

        var limitNote = summary.historyCutoffMillis
          ? ("Riwayat dibatasi 6 bulan terakhir (sejak " + fmtShortDateFromMs(summary.historyCutoffMillis) + "). Transaksi void tidak dihitung.")
          : "Riwayat dibatasi 6 bulan terakhir. Transaksi void tidak dihitung.";
        headerCard.appendChild(el("p", "muted-note", limitNote));
        frag.appendChild(headerCard);

        // 1. Riwayat Masuk (tanggal, jumlah, supplier) -> Belum aktif
        var inCard = el("div", "card");
        var inHead = el("div", "card-title");
        inHead.appendChild(el("span", null, "Riwayat Masuk (6 Bulan Terakhir)"));
        inHead.appendChild(buildInventoryInactiveBadge(caps.stockInReason));
        inCard.appendChild(inHead);
        var inBox = el("div", "inv-inactive-box");
        var inBxTitle = el("div", "inv-inactive-title");
        inBxTitle.appendChild(buildInventoryInactiveBadge());
        inBxTitle.appendChild(el("span", null, "Riwayat Stok Masuk & Supplier Belum Aktif"));
        inBox.appendChild(inBxTitle);
        inBox.appendChild(el("p", "muted-note",
          (caps.stockInReason || "Riwayat stok masuk dan tanggal restock belum dicatat di database.") +
          " Kolom target: Tanggal, Jumlah, Supplier."
        ));
        inCard.appendChild(inBox);
        frag.appendChild(inCard);

        // 2. Riwayat Terpakai Servis (tanggal, jumlah, unit/pelanggan)
        var svcHist = Array.isArray(item.serviceHistory) ? item.serviceHistory : [];
        var svcCard = el("div", "card");
        var svcHead = el("div", "card-title");
        svcHead.appendChild(el("span", null, "Riwayat Terpakai Servis (6 Bulan Terakhir)"));
        svcHead.appendChild(el("span", "tech-pill pill-est", numFmt.format(svcHist.length) + " catatan"));
        svcCard.appendChild(svcHead);
        if (!svcHist.length) {
          svcCard.appendChild(el("p", "muted-note", "Belum ada pemakaian barang ini pada servis non-void dalam 6 bulan terakhir."));
        } else {
          var svcWrap = el("div", "table-wrap");
          var svcTbl = el("table", "inv-hist-table");
          var svcThead = el("thead");
          var svcHr = el("tr");
          [
            { lbl: "Tanggal", cls: "" },
            { lbl: "Jumlah", cls: "num" },
            { lbl: "Unit / Pelanggan", cls: "" }
          ].forEach(function (c) { svcHr.appendChild(el("th", c.cls, c.lbl)); });
          svcThead.appendChild(svcHr);
          svcTbl.appendChild(svcThead);
          var svcTbody = el("tbody");
          var sumSvcQty = 0;
          svcHist.forEach(function (sh) {
            var q = Number(sh.qty) || 0;
            sumSvcQty += q;
            var tr = el("tr");
            var tdDt = el("td", "strong", fmtDateTime(sh.ts));
            tdDt.setAttribute("data-label", "Tanggal");
            tr.appendChild(tdDt);

            var tdQty = el("td", "num strong", numFmt.format(q) + " pcs");
            tdQty.setAttribute("data-label", "Jumlah");
            tr.appendChild(tdQty);

            var tdUnit = el("td");
            tdUnit.setAttribute("data-label", "Unit / Pelanggan");
            var unitLabel = [sh.unit, sh.cust].filter(function (s) { return s && String(s).trim() !== ""; }).join(" • ") || "-";
            tdUnit.appendChild(el("div", "inv-name-main", unitLabel));
            if (sh.code) tdUnit.appendChild(el("div", "inv-sub", "Tiket: " + sh.code));
            tr.appendChild(tdUnit);
            svcTbody.appendChild(tr);
          });
          var svcTot = el("tr", "total-row");
          var stLbl = el("td", null, "Total 6 Bulan");
          stLbl.setAttribute("data-label", "Total");
          svcTot.appendChild(stLbl);
          var stQ = el("td", "num", numFmt.format(sumSvcQty) + " pcs");
          stQ.setAttribute("data-label", "Jumlah");
          svcTot.appendChild(stQ);
          var stC = el("td", null, numFmt.format(svcHist.length) + " servis");
          stC.setAttribute("data-label", "Catatan");
          svcTot.appendChild(stC);
          svcTbody.appendChild(svcTot);

          svcTbl.appendChild(svcTbody);
          svcWrap.appendChild(svcTbl);
          svcCard.appendChild(svcWrap);
        }
        frag.appendChild(svcCard);

        // 3. Riwayat Terjual (tanggal, jumlah, harga)
        var retHist = Array.isArray(item.retailHistory) ? item.retailHistory : [];
        var retCard = el("div", "card");
        var retHead = el("div", "card-title");
        retHead.appendChild(el("span", null, "Riwayat Terjual Kasir (6 Bulan Terakhir)"));
        retHead.appendChild(el("span", "tech-pill pill-est", numFmt.format(retHist.length) + " catatan"));
        retCard.appendChild(retHead);
        if (!retHist.length) {
          retCard.appendChild(el("p", "muted-note", "Belum ada penjualan langsung barang ini pada transaksi non-void dalam 6 bulan terakhir."));
        } else {
          var retWrap = el("div", "table-wrap");
          var retTbl = el("table", "inv-hist-table");
          var retThead = el("thead");
          var retHr = el("tr");
          [
            { lbl: "Tanggal", cls: "" },
            { lbl: "Jumlah", cls: "num" },
            { lbl: "Harga", cls: "num" }
          ].forEach(function (c) { retHr.appendChild(el("th", c.cls, c.lbl)); });
          retThead.appendChild(retHr);
          retTbl.appendChild(retThead);
          var retTbody = el("tbody");
          var sumRetQty = 0;
          var sumRetVal = 0;
          retHist.forEach(function (rh) {
            var q = Number(rh.qty) || 0;
            var price = Number(rh.price) || 0;
            sumRetQty += q;
            sumRetVal += (q * price);
            var tr = el("tr");
            var tdDt = el("td", "strong", fmtDateTime(rh.ts));
            tdDt.setAttribute("data-label", "Tanggal");
            tr.appendChild(tdDt);

            var tdQty = el("td", "num strong", numFmt.format(q) + " pcs");
            tdQty.setAttribute("data-label", "Jumlah");
            tr.appendChild(tdQty);

            var tdPrice = el("td", "num");
            tdPrice.setAttribute("data-label", "Harga");
            tdPrice.appendChild(el("div", "strong", fmtRp(price) + " / pcs"));
            if (q > 1) {
              tdPrice.appendChild(el("div", "inv-sub", "Subtotal: " + fmtRp(q * price)));
            }
            tr.appendChild(tdPrice);
            retTbody.appendChild(tr);
          });
          var retTot = el("tr", "total-row");
          var rtLbl = el("td", null, "Total 6 Bulan");
          rtLbl.setAttribute("data-label", "Total");
          retTot.appendChild(rtLbl);
          var rtQ = el("td", "num", numFmt.format(sumRetQty) + " pcs");
          rtQ.setAttribute("data-label", "Jumlah");
          retTot.appendChild(rtQ);
          var rtP = el("td", "num", fmtRp(sumRetVal));
          rtP.setAttribute("data-label", "Omzet");
          retTot.appendChild(rtP);
          retTbody.appendChild(retTot);

          retTbl.appendChild(retTbody);
          retWrap.appendChild(retTbl);
          retCard.appendChild(retWrap);
        }
        frag.appendChild(retCard);

        return frag;
      }

      function renderInventory(bounds) {
        var frag = document.createDocumentFragment();
        var inv = state.data && state.data.inventoryData;

        if (!inv || !Array.isArray(inv.items)) {
          var missCard = el("div", "card");
          missCard.appendChild(el("div", "card-title", "Inventory"));
          missCard.appendChild(el("p", "muted-note", "Data Inventory belum tersedia pada file laporan ini. Terbitkan ulang laporan dari aplikasi."));
          frag.appendChild(missCard);
          return frag;
        }

        var caps = inv.capabilities || {};
        var summary = inv.summary || {};
        var items = inv.items || [];
        var generatedAt = (state.data && state.data.generatedAt) || Date.now();

        if (state.selectedInvPartId !== null && state.selectedInvPartId !== undefined) {
          var foundItem = null;
          for (var fi = 0; fi < items.length; fi++) {
            if (items[fi] && items[fi].id === state.selectedInvPartId) {
              foundItem = items[fi];
              break;
            }
          }
          if (foundItem) {
            return buildInventoryDetailView(foundItem, caps, summary, generatedAt);
          }
          state.selectedInvPartId = null;
        }
        if (state.invRestoreScrollY !== null && state.invRestoreScrollY !== undefined) {
          var backY = state.invRestoreScrollY;
          state.invRestoreScrollY = null;
          setTimeout(function () {
            window.scrollTo(0, backY);
          }, 0);
        }

        var infoCard = el("div", "card");
        var infoHead = el("div", "card-title");
        infoHead.appendChild(el("span", null, "Ringkasan Inventory (Hanya Baca)"));
        infoHead.appendChild(el("span", "muted-note", "Terbit: " + fmtDateTime(generatedAt)));
        infoCard.appendChild(infoHead);
        infoCard.appendChild(el("p", "muted-note",
          "Posisi stok & nilai stok merupakan snapshot saat laporan diterbitkan. Bar keluar, ranking & kolom Terpakai Servis / Terjual mengikuti filter periode (" +
          bounds.label + ": " + fmtHumanDate(bounds.start) + " - " + fmtHumanDate(bounds.end) +
          ") dan transaksi void tidak dihitung. Klik barang mana saja untuk membuka detail & riwayat 6 bulan. Fitur tanpa data di aplikasi berlabel \"Belum aktif\"."
        ));
        frag.appendChild(infoCard);

        var totalItems = Number(summary.totalItems) || 0;
        var totalPcs = Number(summary.totalPcs) || 0;
        var lowCount = Number(summary.lowCount) || 0;
        var emptyCount = Number(summary.emptyCount) || 0;
        var safeCount = Number(summary.safeCount) || 0;
        var totalStockValue = Number(summary.totalStockValue) || 0;
        var prevReason = caps.prevPeriodSnapshotReason || "Riwayat snapshot stok & stok masuk belum tercatat di database.";

        function buildPrevInactiveMeta(extraNote) {
          var list = [
            { label: "▲▼ vs periode lalu", value: "Belum aktif", valCls: "muted-note" },
            { note: prevReason }
          ];
          if (extraNote) list.unshift({ note: extraNote });
          return list;
        }

        // 1. 5 Kartu KPI
        var grid = el("div", "kpi-grid");
        grid.appendChild(buildKpiCard(
          "Jenis Barang",
          numFmt.format(totalItems) + " item",
          { text: "▲▼ Belum aktif", cls: "delta delta-neu" },
          "Total item terdaftar",
          buildPrevInactiveMeta(null)
        ));
        grid.appendChild(buildKpiCard(
          "Total Pcs",
          numFmt.format(totalPcs) + " pcs",
          { text: "▲▼ Belum aktif", cls: "delta delta-neu" },
          "Akumulasi seluruh unit stok",
          buildPrevInactiveMeta(null)
        ));
        var lowCard = buildKpiCard(
          "Stok Menipis",
          numFmt.format(lowCount) + " item",
          { text: lowCount > 0 ? "Perlu restock" : "Aman", cls: lowCount > 0 ? "delta delta-warn" : "delta delta-pos" },
          "0 < stok <= stok minimum",
          buildPrevInactiveMeta(null)
        );
        grid.appendChild(makeCardClickable(
          lowCard,
          state.invCondFilter === "low",
          function () {
            state.invCondFilter = state.invCondFilter === "low" ? "all" : "low";
            render();
          }
        ));
        var emptyCard = buildKpiCard(
          "Stok Kosong",
          numFmt.format(emptyCount) + " item",
          { text: emptyCount > 0 ? "Stok 0" : "Aman", cls: emptyCount > 0 ? "delta delta-neg" : "delta delta-pos" },
          "Stok <= 0",
          buildPrevInactiveMeta(null)
        );
        grid.appendChild(makeCardClickable(
          emptyCard,
          state.invCondFilter === "empty",
          function () {
            state.invCondFilter = state.invCondFilter === "empty" ? "all" : "empty";
            render();
          }
        ));
        grid.appendChild(buildKpiCard(
          "Nilai Stok (Stok x Modal)",
          fmtRp(totalStockValue),
          { text: "▲▼ Belum aktif", cls: "delta delta-neu" },
          "Modal seluruh stok tersedia",
          buildPrevInactiveMeta(null)
        ));
        frag.appendChild(grid);

        // 2. Grafik: Donat Aman/Menipis/Kosong + Bar Nilai Stok Sparepart vs Aksesoris
        var chartsGrid = el("div", "split-grid");

        // 2a. Donat Aman / Menipis / Kosong
        var donutCard = el("div", "card");
        var donutHead = el("div", "card-title");
        donutHead.appendChild(el("span", null, "Kondisi Stok Barang"));
        donutHead.appendChild(el("span", "muted-note", numFmt.format(totalItems) + " jenis"));
        donutCard.appendChild(donutHead);

        var condSlices = [
          { key: "safe", label: "Aman", color: "#006D32", count: safeCount },
          { key: "low", label: "Menipis", color: "#d97706", count: lowCount },
          { key: "empty", label: "Kosong", color: "#dc2626", count: emptyCount }
        ];
        if (totalItems === 0) {
          donutCard.appendChild(el("p", "muted-note", "Belum ada data barang di Inventory."));
        } else {
          var dLayout = el("div", "donut-layout");
          var dSvg = svgEl("svg", { viewBox: "0 0 180 180", class: "donut-svg", role: "img", "aria-label": "Donat Kondisi Stok Aman Menipis Kosong" });
          var radius = 64;
          var circ = 2 * Math.PI * radius;
          dSvg.appendChild(svgEl("circle", { cx: 90, cy: 90, r: radius, fill: "none", stroke: "var(--border)", "stroke-width": 24 }));
          var offsetAcc = 0;
          condSlices.forEach(function (sl) {
            if (sl.count <= 0) return;
            var segLen = (sl.count / totalItems) * circ;
            var seg = svgEl("circle", {
              cx: 90, cy: 90, r: radius, fill: "none",
              stroke: sl.color, "stroke-width": 24,
              "stroke-dasharray": segLen.toFixed(2) + " " + circ.toFixed(2),
              "stroke-dashoffset": (-offsetAcc).toFixed(2),
              transform: "rotate(-90 90 90)"
            });
            seg.style.cursor = "pointer";
            var tip = svgEl("title");
            tip.textContent = sl.label + ": " + numFmt.format(sl.count) + " barang";
            seg.appendChild(tip);
            seg.addEventListener("click", function () {
              state.invCondFilter = state.invCondFilter === sl.key ? "all" : sl.key;
              render();
            });
            dSvg.appendChild(seg);
            offsetAcc += segLen;
          });
          var centerNum = svgEl("text", { x: 90, y: 88, "text-anchor": "middle", fill: "var(--text)", "font-size": 24, "font-weight": "800" });
          centerNum.textContent = numFmt.format(totalItems);
          var centerLbl = svgEl("text", { x: 90, y: 106, "text-anchor": "middle", fill: "var(--muted)", "font-size": 11, "font-weight": "600" });
          centerLbl.textContent = "jenis barang";
          dSvg.appendChild(centerNum);
          dSvg.appendChild(centerLbl);
          dLayout.appendChild(dSvg);

          var dLeg = el("div", "donut-legend");
          condSlices.forEach(function (sl) {
            var row = el("div", "donut-legend-row is-clickable");
            row.style.padding = "4px 6px";
            row.style.borderRadius = "6px";
            if (state.invCondFilter === sl.key) row.style.background = "var(--accent-soft)";
            row.addEventListener("click", function () {
              state.invCondFilter = state.invCondFilter === sl.key ? "all" : sl.key;
              render();
            });
            var nameWrap = el("span", "donut-legend-name");
            var dot = el("span", "dot");
            dot.style.background = sl.color;
            nameWrap.appendChild(dot);
            nameWrap.appendChild(document.createTextNode(sl.label));
            row.appendChild(nameWrap);
            var pct = totalItems > 0 ? (sl.count / totalItems) * 100 : 0;
            row.appendChild(el("span", "donut-legend-val", numFmt.format(sl.count) + " (" + pctFmt.format(pct) + "%)"));
            dLeg.appendChild(row);
          });
          dLayout.appendChild(dLeg);
          donutCard.appendChild(dLayout);
        }
        chartsGrid.appendChild(donutCard);

        // 2b. Bar Nilai Stok Sparepart vs Aksesoris (Belum aktif)
        var catCard = el("div", "card");
        var catHead = el("div", "card-title");
        catHead.appendChild(el("span", null, "Nilai Stok: Sparepart vs Aksesoris"));
        if (caps.categoryAvailable) {
          catHead.appendChild(el("span", "muted-note", "Modal stok"));
        } else {
          catHead.appendChild(buildInventoryInactiveBadge(caps.categoryReason));
        }
        catCard.appendChild(catHead);

        if (!caps.categoryAvailable) {
          var box = el("div", "inv-inactive-box");
          var bxHead = el("div", "inv-inactive-title");
          bxHead.appendChild(buildInventoryInactiveBadge());
          bxHead.appendChild(el("span", null, "Grafik Bar Sparepart vs Aksesoris Belum Aktif"));
          box.appendChild(bxHead);
          box.appendChild(el("p", "muted-note", caps.categoryReason || "Data barang di aplikasi belum memiliki kolom kategori (Sparepart vs Aksesoris)."));
          box.appendChild(el("p", "muted-note",
            "Nilai stok gabungan seluruh barang saat ini: " + fmtRp(totalStockValue) + " (" + numFmt.format(totalItems) + " jenis barang)."
          ));
          catCard.appendChild(box);
        }
        chartsGrid.appendChild(catCard);
        frag.appendChild(chartsGrid);

        // 3. Bar Barang Paling Banyak Keluar / Terpakai (Periode Terpilih)
        var topOutItems = [];
        for (var oi = 0; oi < items.length; oi++) {
          var oItem = items[oi];
          var oSvc = sumPartDaysInRange(oItem.serviceDays, bounds.start, bounds.end);
          var oRet = sumPartDaysInRange(oItem.retailDays, bounds.start, bounds.end);
          var oTot = oSvc + oRet;
          if (oTot > 0) {
            topOutItems.push({ item: oItem, total: oTot, svc: oSvc, ret: oRet });
          }
        }
        topOutItems.sort(function (a, b) {
          if (b.total !== a.total) return b.total - a.total;
          return String(a.item.name || "").localeCompare(String(b.item.name || ""), "id", { sensitivity: "base" });
        });

        var topBarCard = el("div", "card");
        var topBarHead = el("div", "card-title");
        topBarHead.appendChild(el("span", null, "Barang Paling Banyak Keluar / Terpakai"));
        topBarHead.appendChild(el("span", "muted-note", bounds.label + " • klik batang untuk detail"));
        topBarCard.appendChild(topBarHead);
        if (!topOutItems.length) {
          topBarCard.appendChild(el("p", "muted-note", "Belum ada barang keluar atau terpakai servis pada periode ini."));
        } else {
          var topSlice = topOutItems.slice(0, 10);
          var maxOut = topSlice[0].total || 1;
          var barList = el("div", "bar-list");
          topSlice.forEach(function (entry, idx) {
            var btn = el("button", "bar-btn");
            btn.type = "button";
            btn.addEventListener("click", function () {
              openInvDetail(entry.item.id);
            });
            var rowEl = el("div", "bar-row");
            var labelLine = el("div", "bar-row-head");
            labelLine.appendChild(el("span", null, (idx + 1) + ". " + (entry.item.name || "-")));
            var partsNote = [];
            if (entry.svc > 0) partsNote.push("Servis " + numFmt.format(entry.svc));
            if (entry.ret > 0) partsNote.push("Terjual " + numFmt.format(entry.ret));
            labelLine.appendChild(el("span", "strong", numFmt.format(entry.total) + " pcs (" + partsNote.join(" • ") + ")"));
            rowEl.appendChild(labelLine);
            var track = el("div", "bar-track");
            var fill = el("div", "bar-fill");
            fill.style.width = Math.max(4, Math.round((entry.total / maxOut) * 100)) + "%";
            track.appendChild(fill);
            rowEl.appendChild(track);
            btn.appendChild(rowEl);
            barList.appendChild(btn);
          });
          topBarCard.appendChild(barList);
        }
        frag.appendChild(topBarCard);

        // 4. Ranking Aksesoris Terjual & Sparepart Terpakai Servis (Top 10 + Lihat Semua, urut pcs)
        var retailRankRows = buildInvChannelRanking(items, "retail", bounds);
        var serviceRankRows = buildInvChannelRanking(items, "service", bounds);
        var rankStack = el("div", "inv-rank-stack");
        rankStack.appendChild(buildInvRankingCard(
          "Ranking Aksesoris Terjual",
          "Periode: " + bounds.label + " (" + fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end) +
            ") vs " + bounds.prevLabel + " • Urut pcs terbanyak. Filter kategori khusus Aksesoris belum aktif di database, sehingga menampilkan seluruh penjualan kasir non-void.",
          retailRankRows,
          !!state.invRetailShowAll,
          function () {
            state.invRetailShowAll = !state.invRetailShowAll;
            render();
          }
        ));
        rankStack.appendChild(buildInvRankingCard(
          "Ranking Sparepart Terpakai Servis",
          "Periode: " + bounds.label + " (" + fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end) +
            ") vs " + bounds.prevLabel + " • Urut pcs terbanyak dari pemakaian part servis non-void.",
          serviceRankRows,
          !!state.invServiceShowAll,
          function () {
            state.invServiceShowAll = !state.invServiceShowAll;
            render();
          }
        ));
        frag.appendChild(rankStack);

        // 5. Dead Stock (stok > 0, tidak keluar >= 90 hari)
        var deadItems = [];
        var deadStockTotalValue = 0;
        for (var di = 0; di < items.length; di++) {
          var dIt = items[di];
          if (dIt && dIt.isDeadStock) {
            var trapped = (Number(dIt.stock) || 0) * (Number(dIt.costPrice) || 0);
            deadStockTotalValue += trapped;
            deadItems.push({ item: dIt, trapped: trapped });
          }
        }
        deadItems.sort(function (a, b) {
          if (b.trapped !== a.trapped) return b.trapped - a.trapped;
          return String(a.item.name || "").localeCompare(String(b.item.name || ""), "id", { sensitivity: "base" });
        });

        var deadCard = el("div", "card");
        var deadHead = el("div", "inv-rank-card-head");
        deadHead.appendChild(el("div", "card-title", "Dead Stock (Stok > 0, Tidak Keluar " + DEAD_STOCK_DAYS + " Hari)"));
        deadHead.appendChild(el("span", deadItems.length > 0 ? "tech-pill pill-warn" : "tech-pill pill-paid",
          numFmt.format(deadItems.length) + " item • Modal tertahan " + fmtRp(deadStockTotalValue)));
        deadCard.appendChild(deadHead);
        deadCard.appendChild(el("p", "muted-note", "Barang dengan stok > 0 yang tidak memiliki transaksi keluar non-void dalam " + DEAD_STOCK_DAYS + " hari terakhir. Klik baris untuk detail."));

        if (!deadItems.length) {
          deadCard.appendChild(el("p", "muted-note", "Tidak ada dead stock saat ini. Semua barang berstok bergerak dalam " + DEAD_STOCK_DAYS + " hari terakhir."));
        } else {
          var dWrap = el("div", "table-wrap");
          var dTbl = el("table", "inv-dead-table");
          var dThead = el("thead");
          var dHr = el("tr");
          [
            { lbl: "Nama", cls: "" },
            { lbl: "Stok", cls: "num" },
            { lbl: "Terakhir Keluar", cls: "" },
            { lbl: "Modal Tertahan", cls: "num" }
          ].forEach(function (c) { dHr.appendChild(el("th", c.cls, c.lbl)); });
          dThead.appendChild(dHr);
          dTbl.appendChild(dThead);
          var dTbody = el("tbody");
          deadItems.forEach(function (entry) {
            var it = entry.item;
            var tr = el("tr");
            makeInvRowInteractive(tr, it.id, it.name);

            var tdN = el("td");
            tdN.setAttribute("data-label", "Nama");
            tdN.appendChild(el("div", "inv-name-main", it.name || "-"));
            var subD = [];
            if (it.sku) subD.push("SKU: " + it.sku);
            if (it.location) subD.push("Rak: " + it.location);
            if (subD.length) tdN.appendChild(el("div", "inv-sub", subD.join(" • ")));
            tr.appendChild(tdN);

            var tdS = el("td", "num strong", numFmt.format(it.stock || 0) + " pcs");
            tdS.setAttribute("data-label", "Stok");
            tr.appendChild(tdS);

            var tdLast = el("td", "", fmtDaysAgoText(it.lastOutAt, generatedAt));
            tdLast.setAttribute("data-label", "Terakhir Keluar");
            tr.appendChild(tdLast);

            var tdTrap = el("td", "num strong text-warn", fmtRp(entry.trapped));
            tdTrap.setAttribute("data-label", "Modal Tertahan");
            tr.appendChild(tdTrap);
            dTbody.appendChild(tr);
          });
          var dTot = el("tr", "total-row");
          var dtLbl = el("td", null, "Total Dead Stock (" + numFmt.format(deadItems.length) + " item)");
          dtLbl.setAttribute("data-label", "Total");
          dTot.appendChild(dtLbl);
          var deadPcs = deadItems.reduce(function (acc, e) { return acc + (Number(e.item.stock) || 0); }, 0);
          var dtPcs = el("td", "num", numFmt.format(deadPcs) + " pcs");
          dtPcs.setAttribute("data-label", "Total Stok");
          dTot.appendChild(dtPcs);
          var dtBlank = el("td", null, "-");
          dtBlank.setAttribute("data-label", "Terakhir Keluar");
          dTot.appendChild(dtBlank);
          var dtVal = el("td", "num", fmtRp(deadStockTotalValue));
          dtVal.setAttribute("data-label", "Total Modal Tertahan");
          dTot.appendChild(dtVal);
          dTbody.appendChild(dTot);

          dTbl.appendChild(dTbody);
          dWrap.appendChild(dTbl);
          deadCard.appendChild(dWrap);
        }
        frag.appendChild(deadCard);

        // 6. Daftar Barang Inventory
        var listCard = el("div", "card");
        var listHead = el("div", "card-title");
        listHead.appendChild(el("span", null, "Daftar Barang Inventory"));
        var listCountEl = el("span", "muted-note", numFmt.format(items.length) + " barang");
        listHead.appendChild(listCountEl);
        listCard.appendChild(listHead);

        listCard.appendChild(el("p", "muted-note",
          "Urut abjad A-Z • Kuning = stok menipis, Merah = stok kosong • Klik baris untuk detail & riwayat 6 bulan • Periode keluar: " +
          bounds.label + " (" + fmtShortDate(bounds.start) + " - " + fmtShortDate(bounds.end) + ")"
        ));

        var toolbar = el("div", "inv-toolbar");
        var searchRow = el("div", "inv-search-row");
        var searchInput = el("input", "svc-detail-search");
        searchInput.type = "search";
        searchInput.placeholder = "Cari nama barang, SKU, atau lokasi rak...";
        searchInput.value = state.invSearch || "";
        searchInput.setAttribute("aria-label", "Cari barang inventory");
        searchRow.appendChild(searchInput);
        toolbar.appendChild(searchRow);

        var filterGroups = el("div", "inv-filter-groups");

        // Filter Kondisi
        var condGrp = el("div", "inv-filter-group");
        condGrp.appendChild(el("span", "inv-filter-lbl", "Kondisi:"));
        [
          { key: "all", label: "Semua (" + numFmt.format(totalItems) + ")", activeCls: "active" },
          { key: "safe", label: "Aman (" + numFmt.format(safeCount) + ")", activeCls: "active" },
          { key: "low", label: "Menipis (" + numFmt.format(lowCount) + ")", activeCls: "is-warn-active" },
          { key: "empty", label: "Kosong (" + numFmt.format(emptyCount) + ")", activeCls: "is-danger-active" }
        ].forEach(function (cf) {
          var isAct = state.invCondFilter === cf.key;
          var btn = el("button", "chip-btn" + (isAct ? " " + cf.activeCls : ""), cf.label);
          btn.type = "button";
          btn.addEventListener("click", function () {
            state.invCondFilter = cf.key;
            render();
          });
          condGrp.appendChild(btn);
        });
        filterGroups.appendChild(condGrp);

        // Filter Sparepart / Aksesoris (Belum aktif karena tidak ada kolom kategori di DB)
        var catGrp = el("div", "inv-filter-group");
        catGrp.appendChild(el("span", "inv-filter-lbl", "Kategori:"));
        var catAllBtn = el("button", "chip-btn active", "Semua");
        catAllBtn.type = "button";
        catGrp.appendChild(catAllBtn);
        ["Sparepart", "Aksesoris"].forEach(function (catLbl) {
          var disBtn = el("button", "chip-btn is-inactive", catLbl + " (Belum aktif)");
          disBtn.type = "button";
          disBtn.disabled = true;
          disBtn.setAttribute("aria-disabled", "true");
          disBtn.title = caps.categoryReason || "Kolom kategori belum tersedia di database";
          catGrp.appendChild(disBtn);
        });
        filterGroups.appendChild(catGrp);

        toolbar.appendChild(filterGroups);
        if (!caps.categoryAvailable) {
          toolbar.appendChild(el("div", "muted-note",
            "Filter kategori & kolom Kategori, Masuk, serta Umur Stok berstatus Belum aktif karena data kategori dan riwayat masuk barang belum disimpan di database."
          ));
        }
        listCard.appendChild(toolbar);

        var wrap = el("div", "table-wrap");
        var tbl = el("table", "inv-table");
        var thead = el("thead");
        var hr = el("tr");
        var headers = [
          { lbl: "Nama", num: false },
          { lbl: "Kategori", num: false },
          { lbl: "Stok", num: true },
          { lbl: "Stok Min", num: true },
          { lbl: "Masuk", num: false },
          { lbl: "Terpakai Servis", num: true },
          { lbl: "Terjual", num: true },
          { lbl: "Modal", num: true },
          { lbl: "Harga Jual", num: true },
          { lbl: "Umur Stok", num: false },
          { lbl: "Prediksi Habis", num: false }
        ];
        headers.forEach(function (h) {
          hr.appendChild(el("th", h.num ? "num" : null, h.lbl));
        });
        thead.appendChild(hr);
        tbl.appendChild(thead);
        var tbody = el("tbody");
        tbl.appendChild(tbody);
        wrap.appendChild(tbl);
        listCard.appendChild(wrap);

        var emptyMsg = el("p", "muted-note hidden", "");
        emptyMsg.style.marginTop = "10px";
        listCard.appendChild(emptyMsg);

        function paintInventoryRows() {
          var q = String(state.invSearch || "").trim().toLowerCase();
          var cond = state.invCondFilter || "all";

          var filtered = items.filter(function (it) {
            if (cond !== "all" && it.condition !== cond) return false;
            if (!q) return true;
            var hay = [it.name, it.sku, it.location].join(" ").toLowerCase();
            return hay.indexOf(q) !== -1;
          });

          filtered.sort(function (a, b) {
            return String(a.name || "").localeCompare(String(b.name || ""), "id", { sensitivity: "base" });
          });

          listCountEl.textContent = (filtered.length !== items.length)
            ? (numFmt.format(filtered.length) + " dari " + numFmt.format(items.length) + " barang")
            : (numFmt.format(items.length) + " barang");

          tbody.textContent = "";
          if (filtered.length === 0) {
            wrap.classList.add("hidden");
            emptyMsg.classList.remove("hidden");
            emptyMsg.textContent = items.length === 0
              ? "Belum ada data barang di Inventory."
              : "Tidak ada barang yang cocok dengan filter atau pencarian.";
            return;
          }
          wrap.classList.remove("hidden");
          emptyMsg.classList.add("hidden");

          var sumStock = 0;
          var sumSvcOut = 0;
          var sumRetOut = 0;
          var sumVal = 0;

          filtered.forEach(function (it) {
            var stockNum = Number(it.stock) || 0;
            var minNum = Number(it.minStock) || 0;
            var costNum = Number(it.costPrice) || 0;
            var sellNum = Number(it.sellPrice) || 0;
            var svcOut = sumPartDaysInRange(it.serviceDays, bounds.start, bounds.end);
            var retOut = sumPartDaysInRange(it.retailDays, bounds.start, bounds.end);
            var out30d = Number(it.out30d) || 0;

            sumStock += stockNum;
            sumSvcOut += svcOut;
            sumRetOut += retOut;
            sumVal += (Number(it.stockValue) || (stockNum * costNum));

            var rowCls = it.condition === "empty"
              ? "inv-row-danger"
              : (it.condition === "low" ? "inv-row-warn" : "");
            var tr = el("tr", rowCls);
            makeInvRowInteractive(tr, it.id, it.name);

            // 1. Nama
            var tdName = el("td");
            tdName.setAttribute("data-label", "Nama");
            var nameBox = el("div");
            nameBox.appendChild(el("div", "inv-name-main", it.name || "-"));
            var subParts = [];
            if (it.sku) subParts.push("SKU: " + it.sku);
            if (it.location) subParts.push("Rak: " + it.location);
            if (subParts.length > 0) {
              nameBox.appendChild(el("div", "inv-sub", subParts.join(" • ")));
            }
            tdName.appendChild(nameBox);
            tr.appendChild(tdName);

            // 2. Kategori (Belum aktif)
            var tdCat = el("td");
            tdCat.setAttribute("data-label", "Kategori");
            tdCat.appendChild(buildInventoryInactiveBadge(caps.categoryReason));
            tr.appendChild(tdCat);

            // 3. Stok
            var tdStock = el("td", "num");
            tdStock.setAttribute("data-label", "Stok");
            var stSpan = el("span",
              it.condition === "empty" ? "text-neg" : (it.condition === "low" ? "text-warn" : ""),
              numFmt.format(stockNum) + " pcs"
            );
            tdStock.appendChild(stSpan);
            tr.appendChild(tdStock);

            // 4. Stok minimum
            var tdMin = el("td", "num", numFmt.format(minNum) + " pcs");
            tdMin.setAttribute("data-label", "Stok Minimum");
            tr.appendChild(tdMin);

            // 5. Masuk (Belum aktif)
            var tdIn = el("td");
            tdIn.setAttribute("data-label", "Masuk");
            tdIn.appendChild(buildInventoryInactiveBadge(caps.stockInReason));
            tr.appendChild(tdIn);

            // 6. Terpakai servis
            var tdSvc = el("td", "num", numFmt.format(svcOut) + " pcs");
            tdSvc.setAttribute("data-label", "Terpakai Servis");
            tr.appendChild(tdSvc);

            // 7. Terjual
            var tdRet = el("td", "num", numFmt.format(retOut) + " pcs");
            tdRet.setAttribute("data-label", "Terjual");
            tr.appendChild(tdRet);

            // 8. Modal
            var tdCost = el("td", "num", fmtRp(costNum));
            tdCost.setAttribute("data-label", "Modal");
            tr.appendChild(tdCost);

            // 9. Harga jual
            var tdSell = el("td", "num", fmtRp(sellNum));
            tdSell.setAttribute("data-label", "Harga Jual");
            tr.appendChild(tdSell);

            // 10. Umur stok (Belum aktif)
            var tdAge = el("td");
            tdAge.setAttribute("data-label", "Umur Stok");
            tdAge.appendChild(buildInventoryInactiveBadge(caps.stockAgeReason));
            tr.appendChild(tdAge);

            // 11. Prediksi habis (hanya jika keluar 30 hari >= 5 pcs)
            var tdPred = el("td");
            tdPred.setAttribute("data-label", "Prediksi Habis");
            var predBox = el("div");
            if (out30d >= 5) {
              var avg30 = out30d / 30;
              if (stockNum <= 0) {
                predBox.appendChild(el("span", "delta delta-neg", "Sudah habis"));
              } else {
                var estDays = stockNum / avg30;
                var estText = estDays < 1 ? "< 1 hari" : ("~" + numFmt.format(Math.round(estDays)) + " hari");
                var estCls = estDays <= 7 ? "delta delta-neg" : (estDays <= 14 ? "delta delta-warn" : "delta delta-pos");
                predBox.appendChild(el("span", estCls, estText));
              }
              predBox.appendChild(el("div", "inv-sub", "Keluar 30h: " + numFmt.format(out30d) + " pcs (" + pctFmt.format(avg30) + "/hr)"));
            } else {
              predBox.appendChild(el("span", "muted-note", "Keluar 30h < 5 pcs"));
              predBox.appendChild(el("div", "inv-sub", "Keluar 30h: " + numFmt.format(out30d) + " pcs (min. 5 pcs)"));
            }
            tdPred.appendChild(predBox);
            tr.appendChild(tdPred);

            tbody.appendChild(tr);
          });

          // Total row untuk item tampil
          var totTr = el("tr", "total-row");
          var totLbl = el("td", null, "Total (" + numFmt.format(filtered.length) + " item)");
          totLbl.setAttribute("data-label", "Total");
          totTr.appendChild(totLbl);

          var totCat = el("td", null, "-");
          totCat.setAttribute("data-label", "Kategori");
          totTr.appendChild(totCat);

          var totSt = el("td", "num", numFmt.format(sumStock) + " pcs");
          totSt.setAttribute("data-label", "Total Stok");
          totTr.appendChild(totSt);

          var totMin = el("td", "num", "-");
          totMin.setAttribute("data-label", "Stok Min");
          totTr.appendChild(totMin);

          var totIn = el("td", null, "-");
          totIn.setAttribute("data-label", "Masuk");
          totTr.appendChild(totIn);

          var totSvc = el("td", "num", numFmt.format(sumSvcOut) + " pcs");
          totSvc.setAttribute("data-label", "Terpakai Servis");
          totTr.appendChild(totSvc);

          var totRet = el("td", "num", numFmt.format(sumRetOut) + " pcs");
          totRet.setAttribute("data-label", "Terjual");
          totTr.appendChild(totRet);

          var totVal = el("td", "num", fmtRp(sumVal));
          totVal.setAttribute("data-label", "Nilai Stok");
          totTr.appendChild(totVal);

          var totSell = el("td", "num", "-");
          totSell.setAttribute("data-label", "Harga Jual");
          totTr.appendChild(totSell);

          var totAge = el("td", null, "-");
          totAge.setAttribute("data-label", "Umur Stok");
          totTr.appendChild(totAge);

          var totPred = el("td", null, "-");
          totPred.setAttribute("data-label", "Prediksi Habis");
          totTr.appendChild(totPred);

          tbody.appendChild(totTr);
        }

        paintInventoryRows();
        searchInput.addEventListener("input", function () {
          state.invSearch = searchInput.value;
          paintInventoryRows();
        });

        frag.appendChild(listCard);

        // 7. Ringkasan Ketersediaan Data Fitur Inventory
        var capCard = el("div", "card");
        capCard.appendChild(el("div", "card-title", "Status Ketersediaan Fitur Inventory"));
        var capGrid = el("div", "inv-cap-grid");
        var capRows = [
          {
            title: "Stok, Nilai Stok, Kondisi, Rak & SKU",
            active: true,
            desc: "Aktif dari tabel spare_parts saat laporan diterbitkan."
          },
          {
            title: "Bar Keluar, Ranking (▲▼/Omzet/Laba), Dead Stock 90h & Prediksi Habis",
            active: true,
            desc: "Aktif dari transaksi non-void & pemakaian part servis (riwayat detail 6 bulan)."
          },
          {
            title: "Kategori Sparepart vs Aksesoris & Grafik Bar Kategori",
            active: !!caps.categoryAvailable,
            desc: caps.categoryReason || "Kolom kategori belum tersedia di database."
          },
          {
            title: "Stok Masuk, Supplier Utama, Umur Stok & ▲▼ Snapshot Stok",
            active: !!(caps.stockInAvailable && caps.supplierAvailable && caps.stockAgeAvailable && caps.prevPeriodSnapshotAvailable),
            desc: "Riwayat stok masuk, data supplier, tanggal restock terakhir, dan snapshot stok historis belum dicatat di database."
          }
        ];
        capRows.forEach(function (cr) {
          var item = el("div", "inv-cap-item");
          var head = el("div", "inv-cap-head");
          head.appendChild(el("span", null, cr.title));
          head.appendChild(cr.active
            ? el("span", "delta delta-pos", "Aktif")
            : buildInventoryInactiveBadge(cr.desc));
          item.appendChild(head);
          item.appendChild(el("div", "muted-note", cr.desc));
          capGrid.appendChild(item);
        });
        capCard.appendChild(capGrid);
        frag.appendChild(capCard);

        return frag;
      }

"""

        private const val REPORT_HTML_SCRIPT_TAIL: String = """      function renderStokPiutang() {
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
          teknisi: "Teknisi",
          stok: "Stok & Piutang",
          inventory: "Inventory"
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
        } else if (state.tab === "teknisi") {
          reportBody.appendChild(renderTeknisi(bounds));
        } else if (state.tab === "inventory") {
          reportBody.appendChild(renderInventory(bounds));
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
        if (state.tab !== "servis") {
          state.serviceDetail = null;
          state.serviceDetailSearch = "";
          state.serviceDetailScrollPending = false;
          state.selectedTicket = null;
          state.selectedTicketScrollPending = false;
          state.serviceDetailRestoreScrollY = null;
          state.expandedOldestIdx = null;
          state.oldestScrollPending = false;
          state.oldestRestoreScrollY = null;
        }
        if (state.tab !== "teknisi") {
          state.selectedTechKey = null;
          state.techDetailScrollPending = false;
          state.techRestoreScrollY = null;
        }
        if (state.tab !== "inventory") {
          state.selectedInvPartId = null;
          state.invDetailScrollPending = false;
          state.invRestoreScrollY = null;
        }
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
            cashDrawerSessions: List<CashDrawerSession> = emptyList(),
            employeeAttendances: List<EmployeeAttendance> = emptyList(),
            employeeRequests: List<EmployeeRequest> = emptyList(),
            payrollConfig: PayrollConfig = PayrollConfig(),
            pointAdjustments: List<PointAdjustment> = emptyList()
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

            var missingDoneDateCount = 0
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
                    val doneTs = resolveCompletedTimestamp(r)
                    if (doneTs == null) {
                        missingDoneDateCount += 1
                    } else {
                        bucketFor(doneTs)?.let { b ->
                            b.repairsDone += 1
                            val comp = r.completedAt
                            if (comp != null && comp > 0L && r.createdAt > 0L && comp >= r.createdAt) {
                                b.repairDurationSumMs += (comp - r.createdAt)
                                b.repairDurationCount += 1
                            }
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
                            put("imei", r.serialOrImei.trim())
                            put("damageDescription", r.damageDescription)
                            put("ageDays", ageDays)
                            put("status", r.status.name)
                            put("statusLabel", r.status.label)
                            put("serviceId", r.serviceId)
                            put("createdAt", r.createdAt)
                            put("completedAt", r.completedAt?.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("pickedUpAt", r.pickedUpAt?.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("jenisServis", r.jenisServis?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("technicianName", r.technicianName?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("parts", buildTicketPartsWithoutCost(r.usedPartsJson))
                            put("serviceFee", r.serviceFee)
                            put("totalPrice", r.finalPrice?.takeIf { it > 0.0 } ?: r.totalPrice)
                            put("downPayment", r.downPayment?.takeIf { it > 0.0 } ?: 0.0)
                            put("notes", r.notes.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("waitingPartName", r.waitingPartName.trim())
                            put("isWarrantyClaim", r.isWarrantyClaim)
                        }
                    )
                }
            val stageKeys = listOf("antri_check", "process", "waiting_parts", "waiting_confirm", "ready_pickup")
            val stageSumMs = mutableMapOf<String, Long>()
            val stageCounts = mutableMapOf<String, Int>()
            stageKeys.forEach {
                stageSumMs[it] = 0L
                stageCounts[it] = 0
            }
            for (r in repairs) {
                val history = com.example.domain.RepairListHelper.parseStatusTransitionsOnly(r.statusHistoryJson)
                    .filter { it.at > 0L }
                    .sortedBy { it.at }
                if (history.isEmpty()) continue
                val perTicketStageMs = mutableMapOf<String, Long>()
                for (i in history.indices) {
                    val entry = history[i]
                    val stageKey = mapStatusToBottleneckStage(entry.status) ?: continue
                    val startAt = entry.at
                    val endAt: Long? = when {
                        entry.status == "SELESAI" && i < history.lastIndex -> {
                            val nextEntry = history[i + 1]
                            val picked = r.pickedUpAt?.takeIf { it >= startAt }
                            if (nextEntry.status == "DIAMBIL" && picked != null) {
                                picked
                            } else {
                                nextEntry.at.takeIf { it >= startAt }
                            }
                        }
                        entry.status == "SELESAI" -> {
                            val picked = r.pickedUpAt?.takeIf { it >= startAt }
                            when {
                                picked != null -> picked
                                r.status == RepairStatus.SELESAI && nowMillis >= startAt -> nowMillis
                                else -> null
                            }
                        }
                        i < history.lastIndex -> history[i + 1].at.takeIf { it >= startAt }
                        entry.status == r.status.name && nowMillis >= startAt -> nowMillis
                        else -> null
                    }
                    if (endAt != null && endAt > startAt) {
                        perTicketStageMs[stageKey] = (perTicketStageMs[stageKey] ?: 0L) + (endAt - startAt)
                    }
                }
                perTicketStageMs.forEach { (k, dur) ->
                    stageSumMs[k] = (stageSumMs[k] ?: 0L) + dur
                    stageCounts[k] = (stageCounts[k] ?: 0) + 1
                }
            }
            val stageStatsObj = JSONObject().apply {
                stageKeys.forEach { k ->
                    put(
                        k,
                        JSONObject().apply {
                            put("sumMs", stageSumMs[k] ?: 0L)
                            put("count", stageCounts[k] ?: 0)
                        }
                    )
                }
            }

            val serviceSnapshotObj = JSONObject().apply {
                put("activeCount", activeRepairs.size)
                put("overdueCount", overdueCount)
                put("statusCounts", activeStatusCounts)
                put("waitingPartsCount", activeRepairs.count { it.status == RepairStatus.MENUNGGU_SPAREPART })
                put("waitingConfirmCount", activeRepairs.count { it.status == RepairStatus.KONFIRMASI })
                put("unpickedCount", repairs.count { it.status == RepairStatus.SELESAI })
                put("queueAntriCount", activeRepairs.count { it.status == RepairStatus.ANTRI })
                put("missingDoneDateCount", missingDoneDateCount)
                put("oldestActive", oldestActiveArray)
                put("stageStats", stageStatsObj)
            }

            val serviceTicketsArray = JSONArray()
            repairs
                .sortedBy { it.createdAt }
                .forEach { r ->
                    val isActive = r.status !in nonActiveStatuses
                    val isDone = r.status == RepairStatus.SELESAI || r.status == RepairStatus.DIAMBIL
                    val isCanceled = r.status == RepairStatus.DIBATALKAN || r.status == RepairStatus.TIDAK_BISA
                    val doneTs = if (isDone) (resolveCompletedTimestamp(r) ?: 0L) else 0L
                    val inCreatedWindow = r.createdAt >= cutoffStartMillis && r.createdAt > 0L
                    val inDoneWindow = isDone && doneTs >= cutoffStartMillis && doneTs > 0L
                    val inCancelWindow = isCanceled && r.updatedAt >= cutoffStartMillis && r.updatedAt > 0L
                    if (!isActive && r.status != RepairStatus.SELESAI && !inCreatedWindow && !inDoneWindow && !inCancelWindow) {
                        return@forEach
                    }
                    val comp = r.completedAt
                    val hasDuration = isDone && comp != null && comp > 0L && r.createdAt > 0L && comp >= r.createdAt
                    val isOverdue = isActive && r.createdAt > 0L && (nowMillis - r.createdAt) > overdueThresholdMs
                    val ageDays = if (r.createdAt > 0L) {
                        ((nowMillis - r.createdAt) / 86_400_000L).coerceAtLeast(0L).toInt()
                    } else 0
                    val historyCompact = JSONArray()
                    com.example.domain.RepairListHelper.parseStatusTransitionsOnly(r.statusHistoryJson)
                        .filter { it.at > 0L }
                        .sortedBy { it.at }
                        .forEach { entry ->
                            historyCompact.put(
                                JSONObject().apply {
                                    put("s", entry.status)
                                    put("t", entry.at)
                                }
                            )
                        }
                    serviceTicketsArray.put(
                        JSONObject().apply {
                            put("serviceId", r.serviceId)
                            put("customerName", r.customerName)
                            put("deviceModel", r.deviceModel)
                            put("imei", r.serialOrImei.trim())
                            put("brand", normalizePhoneBrand(r.deviceModel))
                            put("damageDescription", r.damageDescription)
                            put("jenisServis", r.jenisServis?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("technicianName", r.technicianName?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("status", r.status.name)
                            put("statusLabel", r.status.label)
                            put("createdAt", r.createdAt)
                            put("completedAt", r.completedAt?.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("pickedUpAt", r.pickedUpAt?.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("createdDate", if (inCreatedWindow) dateFmt.format(Date(r.createdAt)) else "")
                            put("doneDate", if (inDoneWindow) dateFmt.format(Date(doneTs)) else "")
                            put("cancelDate", if (inCancelWindow) dateFmt.format(Date(r.updatedAt)) else "")
                            put("hasDuration", hasDuration)
                            put("isActive", isActive)
                            put("isOverdue", isOverdue)
                            put("isWarrantyClaim", r.isWarrantyClaim)
                            put("ageDays", ageDays)
                            put("waitingPartName", r.waitingPartName.trim())
                            put("parts", buildTicketPartsWithoutCost(r.usedPartsJson))
                            put("serviceFee", r.serviceFee)
                            put("totalPrice", r.finalPrice?.takeIf { it > 0.0 } ?: r.totalPrice)
                            put("downPayment", r.downPayment?.takeIf { it > 0.0 } ?: 0.0)
                            put("notes", r.notes.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                            put("history", historyCompact)
                        }
                    )
                }

            val techDataObj = buildTechnicianReportData(
                technicians = technicians,
                users = users,
                repairs = repairs,
                weeklyPayrolls = weeklyPayrolls,
                employeeAttendances = employeeAttendances,
                employeeRequests = employeeRequests,
                payrollConfig = payrollConfig,
                pointAdjustments = pointAdjustments,
                cutoffStartMillis = cutoffStartMillis,
                nowMillis = nowMillis,
                timeZone = timeZone,
                dateFmt = dateFmt,
                nonActiveStatuses = nonActiveStatuses,
                overdueThresholdMs = overdueThresholdMs
            )

            val inventoryDataObj = buildInventoryReportData(
                spareParts = spareParts,
                activeTransactions = activeTransactions,
                repairs = repairs,
                cutoffStartMillis = cutoffStartMillis,
                nowMillis = nowMillis,
                timeZone = timeZone,
                dateFmt = dateFmt
            )

            val root = JSONObject().apply {
                put("v", PAYLOAD_VERSION)
                put("generatedAt", nowMillis)
                put("storeName", storeName)
                put("days", daysArray)
                put("cashSessions", cashSessionsArray)
                put("snapshot", snapshotObj)
                put("serviceSnapshot", serviceSnapshotObj)
                put("serviceTickets", serviceTicketsArray)
                put("techData", techDataObj)
                put("inventoryData", inventoryDataObj)
            }
            return root.toString()
        }

        private data class InventoryFinAccumulator(
            var rev: Double = 0.0,
            var cost: Double = 0.0,
            var est: Boolean = false
        )

        private data class ParsedTxInventoryLine(
            val rawName: String,
            val cleanedNormName: String,
            val qty: Int,
            val unitPrice: Double,
            val storedCost: Double?,
            val partId: Int,
            val isServicePart: Boolean,
            val isRetail: Boolean,
            var consumed: Boolean = false
        )

        private fun buildInventoryReportData(
            spareParts: List<SparePart>,
            activeTransactions: List<Transaction>,
            repairs: List<RepairRecord>,
            cutoffStartMillis: Long,
            nowMillis: Long,
            timeZone: TimeZone,
            dateFmt: SimpleDateFormat
        ): JSONObject {
            val sortedParts = spareParts.sortedWith(
                compareBy<SparePart>(
                    { it.name.trim().lowercase(Locale.ROOT) },
                    { it.sku.trim().lowercase(Locale.ROOT) },
                    { it.id }
                )
            )
            val partIdxById = HashMap<Int, Int>(sortedParts.size)
            val partIdxByNormName = HashMap<String, Int>(sortedParts.size)
            for (i in sortedParts.indices) {
                val p = sortedParts[i]
                if (p.id > 0 && !partIdxById.containsKey(p.id)) {
                    partIdxById[p.id] = i
                }
                val norm = p.name.trim().lowercase(Locale.ROOT)
                if (norm.isNotEmpty() && !partIdxByNormName.containsKey(norm)) {
                    partIdxByNormName[norm] = i
                }
            }

            fun cleanNormPartName(rawName: String): String = rawName
                .removePrefix("Sparepart Toko Lain:")
                .removePrefix("Sparepart:")
                .removeSuffix("(Toko Lain)")
                .trim()
                .lowercase(Locale.ROOT)

            fun resolvePartIndex(partId: Int, rawName: String): Int? {
                if (partId > 0) {
                    partIdxById[partId]?.let { return it }
                }
                val cleaned = cleanNormPartName(rawName)
                return if (cleaned.isNotEmpty()) partIdxByNormName[cleaned] else null
            }

            fun readNullableFiniteNonNeg(obj: JSONObject, key: String): Double? {
                if (!obj.has(key) || obj.isNull(key)) return null
                val v = obj.optDouble(key, Double.NaN)
                return if (v.isNaN() || v.isInfinite() || v < 0.0) null else v
            }

            fun resolveUnitCost(
                primaryCost: Double?,
                secondaryCost: Double?,
                currentPartCost: Double
            ): Pair<Double, Boolean> {
                val cleanCurrent = currentPartCost.let { if (it.isNaN() || it.isInfinite() || it < 0.0) 0.0 else it }
                return when {
                    primaryCost != null && primaryCost > 0.0 -> Pair(primaryCost, false)
                    secondaryCost != null && secondaryCost > 0.0 -> Pair(secondaryCost, false)
                    primaryCost != null && primaryCost == 0.0 && cleanCurrent == 0.0 -> Pair(0.0, false)
                    secondaryCost != null && secondaryCost == 0.0 && cleanCurrent == 0.0 -> Pair(0.0, false)
                    else -> Pair(cleanCurrent, true)
                }
            }

            val serviceDaysByPart = Array(sortedParts.size) { TreeMap<String, Int>() }
            val retailDaysByPart = Array(sortedParts.size) { TreeMap<String, Int>() }
            val serviceFinDaysByPart = Array(sortedParts.size) { TreeMap<String, InventoryFinAccumulator>() }
            val retailFinDaysByPart = Array(sortedParts.size) { TreeMap<String, InventoryFinAccumulator>() }
            val serviceOut30d = IntArray(sortedParts.size)
            val retailOut30d = IntArray(sortedParts.size)
            val lastOutAtByPart = LongArray(sortedParts.size) { 0L }
            val serviceHistoryByPart = Array(sortedParts.size) { ArrayList<JSONObject>() }
            val retailHistoryByPart = Array(sortedParts.size) { ArrayList<JSONObject>() }

            val cutoff30dMillis = nowMillis - 30L * 86_400_000L
            val cutoff90dMillis = nowMillis - DEAD_STOCK_WINDOW_DAYS * 86_400_000L
            val historyCutoffMillis = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                add(Calendar.MONTH, -6)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val repairById = repairs.filter { it.id > 0 }.associateBy { it.id }

            fun recordOutflow(
                idx: Int,
                isService: Boolean,
                ts: Long,
                dateKey: String,
                inWindow400: Boolean,
                inWindow30d: Boolean,
                inWindow6m: Boolean,
                qty: Int,
                unitPrice: Double,
                unitCost: Double,
                isCostEst: Boolean,
                unitLabel: String,
                custName: String,
                ticketCode: String
            ) {
                if (ts > lastOutAtByPart[idx]) {
                    lastOutAtByPart[idx] = ts
                }
                val cleanPrice = unitPrice.let { if (it.isNaN() || it.isInfinite() || it < 0.0) 0.0 else it }
                val lineRev = cleanPrice * qty
                val lineCost = unitCost * qty
                if (isService) {
                    if (inWindow400) {
                        serviceDaysByPart[idx][dateKey] = (serviceDaysByPart[idx][dateKey] ?: 0) + qty
                        val fin = serviceFinDaysByPart[idx].getOrPut(dateKey) { InventoryFinAccumulator() }
                        fin.rev += lineRev
                        fin.cost += lineCost
                        if (isCostEst) fin.est = true
                    }
                    if (inWindow30d) {
                        serviceOut30d[idx] += qty
                    }
                    if (inWindow6m) {
                        serviceHistoryByPart[idx].add(
                            JSONObject().apply {
                                put("ts", ts)
                                put("qty", qty)
                                if (unitLabel.isNotBlank()) put("unit", unitLabel)
                                if (custName.isNotBlank()) put("cust", custName)
                                if (ticketCode.isNotBlank()) put("code", ticketCode)
                            }
                        )
                    }
                } else {
                    if (inWindow400) {
                        retailDaysByPart[idx][dateKey] = (retailDaysByPart[idx][dateKey] ?: 0) + qty
                        val fin = retailFinDaysByPart[idx].getOrPut(dateKey) { InventoryFinAccumulator() }
                        fin.rev += lineRev
                        fin.cost += lineCost
                        if (isCostEst) fin.est = true
                    }
                    if (inWindow30d) {
                        retailOut30d[idx] += qty
                    }
                    if (inWindow6m) {
                        retailHistoryByPart[idx].add(
                            JSONObject().apply {
                                put("ts", ts)
                                put("qty", qty)
                                put("price", cleanPrice)
                            }
                        )
                    }
                }
            }

            for (t in activeTransactions) {
                if (t.isVoided || t.timestamp <= 0L) continue
                val inWindow400 = t.timestamp >= cutoffStartMillis
                val inWindow30d = t.timestamp >= cutoff30dMillis && t.timestamp <= nowMillis
                val inWindow6m = t.timestamp >= historyCutoffMillis && t.timestamp <= nowMillis
                val dateKey = dateFmt.format(Date(t.timestamp))

                val parsedLines = ArrayList<ParsedTxInventoryLine>()
                var txServiceDeviceModel = ""
                try {
                    val itemsArr = JSONArray(t.itemsJson)
                    for (i in 0 until itemsArr.length()) {
                        val obj = itemsArr.optJSONObject(i) ?: continue
                        val qty = obj.optInt("qty", 0)
                        if (qty <= 0) continue
                        val rawName = obj.optString("name", "").trim()
                        if (rawName.isEmpty()) continue
                        val tKey = obj.optString("itemType", "").trim().lowercase(Locale.ROOT)
                        val isExternal = obj.optBoolean("isExternal", false) ||
                            tKey == "external_sparepart" ||
                            rawName.startsWith("Sparepart Toko Lain:", ignoreCase = true) ||
                            rawName.endsWith("(Toko Lain)", ignoreCase = true)
                        if (tKey == "service" || (tKey.isEmpty() && rawName.contains("Jasa Servis", ignoreCase = true))) {
                            if (txServiceDeviceModel.isEmpty() && rawName.contains("(") && rawName.endsWith(")")) {
                                val startP = rawName.indexOf('(')
                                if (startP in 0 until rawName.length - 1) {
                                    txServiceDeviceModel = rawName.substring(startP + 1, rawName.length - 1).trim()
                                }
                            }
                            continue
                        }
                        if (isExternal || tKey == "other") continue

                        val isServicePartItem = tKey == "sparepart" ||
                            (tKey.isEmpty() && rawName.startsWith("Sparepart:", ignoreCase = true))
                        val isRetailItem = !isServicePartItem && (tKey == "retail" || (
                            tKey.isEmpty() &&
                                !rawName.contains("Jasa Servis", ignoreCase = true) &&
                                !rawName.contains("Biaya Lainnya", ignoreCase = true) &&
                                !rawName.contains("Sparepart", ignoreCase = true)
                            ))
                        if (!isServicePartItem && !isRetailItem) continue

                        val unitPrice = readNullableFiniteNonNeg(obj, "price") ?: 0.0
                        val storedCost = readNullableFiniteNonNeg(obj, "costPrice")
                        parsedLines.add(
                            ParsedTxInventoryLine(
                                rawName = rawName,
                                cleanedNormName = cleanNormPartName(rawName),
                                qty = qty,
                                unitPrice = unitPrice,
                                storedCost = storedCost,
                                partId = obj.optInt("partId", 0),
                                isServicePart = isServicePartItem,
                                isRetail = isRetailItem
                            )
                        )
                    }
                } catch (_: Exception) {
                }

                var countedServiceFromRepair = false
                val linkedRepair = t.repairRecordId?.takeIf { it > 0 }?.let { repairById[it] }
                if (linkedRepair != null &&
                    linkedRepair.status != RepairStatus.DIBATALKAN &&
                    linkedRepair.status != RepairStatus.TIDAK_BISA
                ) {
                    val usedArr = parseUsedParts(linkedRepair.usedPartsJson)
                    if (usedArr.isNotEmpty()) {
                        countedServiceFromRepair = true
                        for (partObj in usedArr) {
                            val partName = partObj.optString("name", "").trim()
                            val isExternal = partObj.optBoolean("isExternal", false) ||
                                partName.startsWith("Sparepart Toko Lain:", ignoreCase = true) ||
                                partName.endsWith("(Toko Lain)", ignoreCase = true)
                            if (isExternal) continue
                            val qty = partObj.optInt("qty", 0)
                            if (qty <= 0) continue
                            val idx = resolvePartIndex(partObj.optInt("partId", 0), partName) ?: continue
                            val curPart = sortedParts[idx]
                            val cleanUsedNorm = cleanNormPartName(partName)
                            val matchedTxLine = parsedLines.firstOrNull { line ->
                                !line.consumed && line.isServicePart &&
                                    (line.cleanedNormName == cleanUsedNorm ||
                                        (line.partId > 0 && line.partId == partObj.optInt("partId", 0)))
                            }?.also { it.consumed = true }

                            val repairSell = readNullableFiniteNonNeg(partObj, "sellPrice") ?: curPart.sellPrice
                            val unitPrice = matchedTxLine?.unitPrice ?: repairSell
                            val repairStoredCost = readNullableFiniteNonNeg(partObj, "costPrice")
                            val (unitCost, isCostEst) = resolveUnitCost(
                                primaryCost = matchedTxLine?.storedCost,
                                secondaryCost = repairStoredCost,
                                currentPartCost = curPart.costPrice
                            )
                            recordOutflow(
                                idx = idx,
                                isService = true,
                                ts = t.timestamp,
                                dateKey = dateKey,
                                inWindow400 = inWindow400,
                                inWindow30d = inWindow30d,
                                inWindow6m = inWindow6m,
                                qty = qty,
                                unitPrice = unitPrice,
                                unitCost = unitCost,
                                isCostEst = isCostEst,
                                unitLabel = linkedRepair.deviceModel.trim(),
                                custName = linkedRepair.customerName.trim(),
                                ticketCode = linkedRepair.serviceId
                            )
                        }
                    }
                }

                for (line in parsedLines) {
                    if (line.consumed) continue
                    if (line.isServicePart) {
                        if (countedServiceFromRepair) continue
                        val idx = resolvePartIndex(line.partId, line.rawName) ?: continue
                        val curPart = sortedParts[idx]
                        val (unitCost, isCostEst) = resolveUnitCost(
                            primaryCost = line.storedCost,
                            secondaryCost = null,
                            currentPartCost = curPart.costPrice
                        )
                        val unitLabel = linkedRepair?.deviceModel?.trim()?.takeIf { it.isNotEmpty() } ?: txServiceDeviceModel
                        val custName = linkedRepair?.customerName?.trim()?.takeIf { it.isNotEmpty() } ?: ""
                        val ticketCode = linkedRepair?.serviceId.orEmpty()
                        recordOutflow(
                            idx = idx,
                            isService = true,
                            ts = t.timestamp,
                            dateKey = dateKey,
                            inWindow400 = inWindow400,
                            inWindow30d = inWindow30d,
                            inWindow6m = inWindow6m,
                            qty = line.qty,
                            unitPrice = line.unitPrice,
                            unitCost = unitCost,
                            isCostEst = isCostEst,
                            unitLabel = unitLabel,
                            custName = custName,
                            ticketCode = ticketCode
                        )
                    } else if (line.isRetail) {
                        val idx = resolvePartIndex(line.partId, line.rawName) ?: continue
                        val curPart = sortedParts[idx]
                        val (unitCost, isCostEst) = resolveUnitCost(
                            primaryCost = line.storedCost,
                            secondaryCost = null,
                            currentPartCost = curPart.costPrice
                        )
                        recordOutflow(
                            idx = idx,
                            isService = false,
                            ts = t.timestamp,
                            dateKey = dateKey,
                            inWindow400 = inWindow400,
                            inWindow30d = inWindow30d,
                            inWindow6m = inWindow6m,
                            qty = line.qty,
                            unitPrice = line.unitPrice,
                            unitCost = unitCost,
                            isCostEst = isCostEst,
                            unitLabel = "",
                            custName = "",
                            ticketCode = ""
                        )
                    }
                }
            }

            var totalPcs = 0
            var emptyCount = 0
            var lowCount = 0
            var safeCount = 0
            var totalStockValue = 0.0
            var deadStockCount = 0
            var deadStockValue = 0.0
            val itemsArray = JSONArray()

            for (i in sortedParts.indices) {
                val p = sortedParts[i]
                totalPcs += p.stock
                val itemValue = p.stock * p.costPrice
                totalStockValue += itemValue

                val condition = when {
                    p.stock <= 0 -> {
                        emptyCount += 1
                        "empty"
                    }
                    p.stock <= p.minStock -> {
                        lowCount += 1
                        "low"
                    }
                    else -> {
                        safeCount += 1
                        "safe"
                    }
                }

                val lastOut = lastOutAtByPart[i]
                val isDeadStock = p.stock > 0 && (lastOut == 0L || lastOut < cutoff90dMillis)
                if (isDeadStock) {
                    deadStockCount += 1
                    deadStockValue += itemValue
                }

                val out30 = serviceOut30d[i] + retailOut30d[i]
                val avgDailyOut30 = out30 / 30.0
                val predDays: Any = if (out30 >= 5) {
                    if (p.stock <= 0) 0 else kotlin.math.round(p.stock / avgDailyOut30).toInt()
                } else {
                    JSONObject.NULL
                }

                val svcDaysObj = JSONObject().apply {
                    serviceDaysByPart[i].forEach { (k, v) -> put(k, v) }
                }
                val retDaysObj = JSONObject().apply {
                    retailDaysByPart[i].forEach { (k, v) -> put(k, v) }
                }
                val svcFinObj = JSONObject().apply {
                    serviceFinDaysByPart[i].forEach { (k, v) ->
                        put(
                            k,
                            JSONObject().apply {
                                put("r", v.rev)
                                put("c", v.cost)
                                put("e", v.est)
                            }
                        )
                    }
                }
                val retFinObj = JSONObject().apply {
                    retailFinDaysByPart[i].forEach { (k, v) ->
                        put(
                            k,
                            JSONObject().apply {
                                put("r", v.rev)
                                put("c", v.cost)
                                put("e", v.est)
                            }
                        )
                    }
                }
                val svcHistArr = JSONArray().apply {
                    serviceHistoryByPart[i]
                        .sortedByDescending { it.optLong("ts", 0L) }
                        .forEach { put(it) }
                }
                val retHistArr = JSONArray().apply {
                    retailHistoryByPart[i]
                        .sortedByDescending { it.optLong("ts", 0L) }
                        .forEach { put(it) }
                }

                itemsArray.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("sku", p.sku)
                        put("location", p.location)
                        put("stock", p.stock)
                        put("minStock", p.minStock)
                        put("costPrice", p.costPrice)
                        put("sellPrice", p.sellPrice)
                        put("stockValue", itemValue)
                        put("condition", condition)
                        put("out30d", out30)
                        put("serviceOut30d", serviceOut30d[i])
                        put("retailOut30d", retailOut30d[i])
                        put("predDays", predDays)
                        put("lastOutAt", if (lastOut > 0L) lastOut else JSONObject.NULL)
                        put("isDeadStock", isDeadStock)
                        put("serviceDays", svcDaysObj)
                        put("retailDays", retDaysObj)
                        put("serviceFinDays", svcFinObj)
                        put("retailFinDays", retFinObj)
                        put("serviceHistory", svcHistArr)
                        put("retailHistory", retHistArr)
                    }
                )
            }

            val summaryObj = JSONObject().apply {
                put("totalItems", sortedParts.size)
                put("totalPcs", totalPcs)
                put("safeCount", safeCount)
                put("lowCount", lowCount)
                put("emptyCount", emptyCount)
                put("totalStockValue", totalStockValue)
                put("deadStockCount", deadStockCount)
                put("deadStockValue", deadStockValue)
                put("historyCutoffMillis", historyCutoffMillis)
            }

            val capabilitiesObj = JSONObject().apply {
                put("categoryAvailable", false)
                put("categoryReason", "Database barang (spare_parts) belum memiliki kolom kategori (Sparepart vs Aksesoris).")
                put("stockInAvailable", false)
                put("stockInReason", "Riwayat stok masuk dan tanggal restock belum dicatat di database.")
                put("stockAgeAvailable", false)
                put("stockAgeReason", "Umur stok sejak masuk terakhir belum aktif karena tanggal masuk barang belum dicatat.")
                put("supplierAvailable", false)
                put("supplierReason", "Data supplier dan supplier utama barang belum dicatat di database.")
                put("prevPeriodSnapshotAvailable", false)
                put("prevPeriodSnapshotReason", "Riwayat snapshot stok & stok masuk belum tersedia untuk membandingkan periode sebelumnya.")
                put("serviceUsageAvailable", true)
                put("retailSalesAvailable", true)
                put("predictionAvailable", true)
                put("predictionMinOut30d", 5)
                put("historyMonthsLimit", 6)
            }

            return JSONObject().apply {
                put("summary", summaryObj)
                put("capabilities", capabilitiesObj)
                put("items", itemsArray)
            }
        }

        private fun buildTechnicianReportData(
            technicians: List<Technician>,
            users: List<User>,
            repairs: List<RepairRecord>,
            weeklyPayrolls: List<WeeklyPayrollRecord>,
            employeeAttendances: List<EmployeeAttendance>,
            employeeRequests: List<EmployeeRequest>,
            payrollConfig: PayrollConfig,
            pointAdjustments: List<PointAdjustment>,
            cutoffStartMillis: Long,
            nowMillis: Long,
            timeZone: TimeZone,
            dateFmt: SimpleDateFormat,
            nonActiveStatuses: Set<RepairStatus>,
            overdueThresholdMs: Long
        ): JSONObject {
            val todayKey = dateFmt.format(Date(nowMillis))
            val cutoffDateKey = dateFmt.format(Date(cutoffStartMillis))
            val currentWeek = EmployeePayrollCalculator.getWorkWeekBounds(nowMillis, timeZone)

            val activeFullTechs = technicians.filter { tech ->
                val cleanName = tech.name.trim()
                if (cleanName.isEmpty()) return@filter false
                val matchedUser = EmployeePayrollCalculator.matchedUserForTechnician(tech, users)
                val userActive = matchedUser?.isActive ?: true
                userActive && EmployeePayrollCalculator.isFullModeTechnician(tech, users)
            }

            val techKeyById = HashMap<Int, String>()
            val techKeyByName = HashMap<String, String>()
            val techByKey = LinkedHashMap<String, Technician>()
            val userByTechKey = HashMap<String, User?>()

            for (tech in activeFullTechs) {
                val key = if (tech.id > 0) "id_${tech.id}" else "name_${tech.name.trim().lowercase(Locale.ROOT)}"
                techByKey[key] = tech
                if (tech.id > 0) techKeyById[tech.id] = key
                techKeyByName[tech.name.trim().lowercase(Locale.ROOT)] = key
                userByTechKey[key] = EmployeePayrollCalculator.matchedUserForTechnician(tech, users)
            }

            fun matchTechKeyForAttendance(att: EmployeeAttendance, tech: Technician): Boolean =
                (tech.id > 0 && att.technicianId == tech.id) ||
                    (tech.userEmail.isNotBlank() && att.userEmail.trim().equals(tech.userEmail.trim(), ignoreCase = true)) ||
                    (tech.userEmail.isBlank() && att.technicianName.trim().equals(tech.name.trim(), ignoreCase = true))

            fun matchTechKeyForRequest(req: EmployeeRequest, tech: Technician): Boolean =
                (tech.id > 0 && req.technicianId == tech.id) ||
                    (tech.userEmail.isNotBlank() && req.userEmail.trim().equals(tech.userEmail.trim(), ignoreCase = true)) ||
                    (tech.userEmail.isBlank() && req.technicianName.trim().equals(tech.name.trim(), ignoreCase = true))

            fun matchTechKeyForSlip(slip: WeeklyPayrollRecord, tech: Technician): Boolean =
                (tech.id > 0 && slip.technicianId == tech.id) ||
                    (tech.userEmail.isNotBlank() && slip.userEmail.trim().equals(tech.userEmail.trim(), ignoreCase = true)) ||
                    (tech.userEmail.isBlank() && slip.technicianName.trim().equals(tech.name.trim(), ignoreCase = true))

            fun resolveTechKeyForRepair(repair: RepairRecord): String? {
                val match = EmployeePayrollCalculator.resolveFullModeWorkerForRepair(repair, activeFullTechs, users)
                    ?: return null
                val byId = match.technicianId?.let { techKeyById[it] }
                if (byId != null) return byId
                return techKeyByName[match.displayName.trim().lowercase(Locale.ROOT)]
            }

            // Tanggal yang toko tercatat ada absensi (untuk infer alpha hari kerja tanpa menebak hari libur)
            val shopOpenDateKeys = employeeAttendances
                .filter { it.dateKey >= cutoffDateKey && it.dateKey < todayKey }
                .filter {
                    EmployeePayrollCalculator.isPresentStatus(it.status) ||
                        it.status.equals("PULANG_AWAL", ignoreCase = true)
                }
                .map { it.dateKey }
                .toSet()

            val heldCountByKey = HashMap<String, Int>()
            val overdueCountByKey = HashMap<String, Int>()
            val allTimeJenisByKey = HashMap<String, MutableMap<String, Int>>()
            val repairsArray = JSONArray()

            for (r in repairs) {
                val key = resolveTechKeyForRepair(r) ?: continue
                if (r.status !in nonActiveStatuses) {
                    heldCountByKey[key] = (heldCountByKey[key] ?: 0) + 1
                    if (r.createdAt > 0L && (nowMillis - r.createdAt) > overdueThresholdMs) {
                        overdueCountByKey[key] = (overdueCountByKey[key] ?: 0) + 1
                    }
                }
                val cleanJenis = r.jenisServis?.trim().orEmpty()
                if (cleanJenis.isNotEmpty()) {
                    val map = allTimeJenisByKey.getOrPut(key) { HashMap() }
                    map[cleanJenis] = (map[cleanJenis] ?: 0) + 1
                }
                if (EmployeePayrollCalculator.isCompletedStatus(r.status)) {
                    val doneTs = resolveCompletedTimestamp(r) ?: continue
                    if (doneTs < cutoffStartMillis) continue
                    val points = if (r.isWarrantyClaim) {
                        0
                    } else {
                        EmployeePayrollCalculator.baseServicePoints(r, payrollConfig)
                    }
                    repairsArray.put(
                        JSONObject().apply {
                            put("t", key)
                            put("d", dateFmt.format(Date(doneTs)))
                            put("dt", doneTs)
                            put("id", r.serviceId)
                            put("m", r.deviceModel)
                            put("c", r.customerName)
                            put("j", cleanJenis)
                            put("p", points)
                            put("w", r.isWarrantyClaim)
                        }
                    )
                }
            }

            val repairServiceIdById = repairs.associate { it.id to it.serviceId }
            val adjustmentsArray = JSONArray()
            for (adj in pointAdjustments) {
                if (adj.createdAt < cutoffStartMillis || adj.createdAt <= 0L) continue
                val key = techKeyById[adj.technicianId] ?: continue
                val refCode = repairServiceIdById[adj.repairId].orEmpty()
                adjustmentsArray.put(
                    JSONObject().apply {
                        put("t", key)
                        put("d", dateFmt.format(Date(adj.createdAt)))
                        put("ts", adj.createdAt)
                        put("p", adj.deltaPoints)
                        put("r", adj.reason.trim())
                        put("by", adj.createdBy.trim())
                        put("ref", refCode)
                    }
                )
            }

            val attendanceArray = JSONArray()
            val payrollsArray = JSONArray()
            val techsArray = JSONArray()

            val dayIterCal = Calendar.getInstance(timeZone, Locale.US)
            fun isSundayDateKey(dateKey: String): Boolean {
                val dt = runCatching { dateFmt.parse(dateKey) }.getOrNull() ?: return false
                dayIterCal.time = dt
                return dayIterCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            }
            val firstWeek = EmployeePayrollCalculator.getWorkWeekBounds(cutoffStartMillis, timeZone)
            val prevWeek = EmployeePayrollCalculator.shiftWorkWeek(currentWeek.weekStartMillis, -1, timeZone)

            for ((key, tech) in techByKey) {
                val matchedUser = userByTechKey[key]
                val joinedAt = matchedUser?.createdAt?.takeIf { it > 0L } ?: 0L
                val joinedDateKey = if (joinedAt > 0L) dateFmt.format(Date(joinedAt)) else ""

                val techAtts = employeeAttendances
                    .filter { it.dateKey >= cutoffDateKey && matchTechKeyForAttendance(it, tech) }
                    .distinctBy { it.dateKey }
                val attByDate = techAtts.associateBy { it.dateKey }

                val techReqs = employeeRequests.filter { matchTechKeyForRequest(it, tech) }
                val approvedLeaveKeys = HashSet<String>()
                for (req in techReqs) {
                    if (req.type != EmployeePayrollCalculator.REQUEST_TYPE_LEAVE ||
                        req.status != EmployeePayrollCalculator.REQUEST_STATUS_APPROVED
                    ) continue
                    val startKey = req.startDateKey.trim()
                    val endKey = req.endDateKey.trim().ifBlank { startKey }
                    if (startKey.isBlank()) continue
                    val startDate = runCatching { dateFmt.parse(startKey) }.getOrNull() ?: continue
                    val endDate = runCatching { dateFmt.parse(endKey) }.getOrNull() ?: startDate
                    dayIterCal.time = startDate
                    while (!dayIterCal.time.after(endDate)) {
                        val dow = dayIterCal.get(Calendar.DAY_OF_WEEK)
                        val dk = dateFmt.format(dayIterCal.time)
                        if (dow != Calendar.SUNDAY && dk >= cutoffDateKey && dk <= todayKey) {
                            approvedLeaveKeys.add(dk)
                        }
                        dayIterCal.add(Calendar.DAY_OF_MONTH, 1)
                    }
                }

                // Snapshot Hadir Hari Ini (Hari Minggu tetap tidak dihitung Alpha)
                val isTodaySunday = isSundayDateKey(todayKey)
                val todayAtt = attByDate[todayKey]
                val todayStatus: String
                var todayCheckInAt: Long? = null
                var todayIsLate = false
                var todayLateMin = 0
                if (todayAtt != null) {
                    val up = todayAtt.status.trim().uppercase(Locale.ROOT)
                    when {
                        EmployeePayrollCalculator.isPresentStatus(up) || up == "PULANG_AWAL" -> {
                            todayStatus = "MASUK"
                            todayCheckInAt = todayAtt.checkInAt.takeIf { it > 0L }
                            todayIsLate = todayAtt.isLate || up == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE
                            todayLateMin = todayAtt.lateMinutes.coerceAtLeast(0)
                        }
                        up == EmployeePayrollCalculator.STATUS_ATTENDANCE_IZIN -> todayStatus = "IZIN"
                        up == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA && !isTodaySunday -> todayStatus = "ALPHA"
                        else -> todayStatus = "BELUM"
                    }
                } else if (todayKey in approvedLeaveKeys) {
                    todayStatus = "IZIN"
                } else {
                    todayStatus = "BELUM"
                }

                // Emisi absensi harian dalam jendela laporan (eksplisit + izin disetujui + alpha hari toko buka)
                val coveredAttDates = HashSet<String>()
                for (att in techAtts) {
                    val up = att.status.trim().uppercase(Locale.ROOT)
                    val normalized = when {
                        up == EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE -> "TERLAMBAT"
                        up == EmployeePayrollCalculator.STATUS_ATTENDANCE_PRESENT || up == "PULANG_AWAL" -> "HADIR"
                        up == EmployeePayrollCalculator.STATUS_ATTENDANCE_IZIN -> "IZIN"
                        up == EmployeePayrollCalculator.STATUS_ATTENDANCE_ALPHA -> "ALPHA"
                        else -> continue
                    }
                    if (normalized == "ALPHA" && isSundayDateKey(att.dateKey)) continue
                    coveredAttDates.add(att.dateKey)
                    attendanceArray.put(
                        JSONObject().apply {
                            put("t", key)
                            put("d", att.dateKey)
                            put("s", normalized)
                            put("late", att.isLate || normalized == "TERLAMBAT")
                            put("lateMin", att.lateMinutes.coerceAtLeast(0))
                            put("in", att.checkInAt.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("out", att.checkOutAt?.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("inf", false)
                        }
                    )
                }
                for (leaveKey in approvedLeaveKeys) {
                    if (leaveKey in coveredAttDates) continue
                    coveredAttDates.add(leaveKey)
                    attendanceArray.put(
                        JSONObject().apply {
                            put("t", key)
                            put("d", leaveKey)
                            put("s", "IZIN")
                            put("late", false)
                            put("lateMin", 0)
                            put("in", JSONObject.NULL)
                            put("out", JSONObject.NULL)
                            put("inf", false)
                        }
                    )
                }
                for (openDate in shopOpenDateKeys) {
                    if (openDate in coveredAttDates) continue
                    if (joinedDateKey.isNotEmpty() && openDate < joinedDateKey) continue
                    if (isSundayDateKey(openDate)) continue
                    attendanceArray.put(
                        JSONObject().apply {
                            put("t", key)
                            put("d", openDate)
                            put("s", "ALPHA")
                            put("late", false)
                            put("lateMin", 0)
                            put("in", JSONObject.NULL)
                            put("out", JSONObject.NULL)
                            put("inf", true)
                        }
                    )
                }

                // Gaji: slip yang sudah ditutup / dibayar (batas minggu Senin-Sabtu EmployeePayrollCalculator)
                val techSlips = weeklyPayrolls
                    .filter { matchTechKeyForSlip(it, tech) && it.weekEndMillis >= firstWeek.weekStartMillis }
                    .sortedBy { it.weekStartMillis }
                val reqByCode = techReqs.associateBy { it.requestCode }
                val slipWeekCodes = HashSet<String>()
                for (slip in techSlips) {
                    val slipWb = EmployeePayrollCalculator.getWorkWeekBounds(
                        if (slip.weekStartMillis > 0L) slip.weekStartMillis else slip.weekEndMillis,
                        timeZone
                    )
                    slipWeekCodes.add(slip.weekCode)
                    slipWeekCodes.add(slipWb.weekCode)
                    val slipKasbonArr = JSONArray()
                    if (slip.kasbonDeductionsJson.isNotBlank() && slip.kasbonDeductionsJson.trim() != "[]") {
                        try {
                            val rawArr = JSONArray(slip.kasbonDeductionsJson)
                            for (ki in 0 until rawArr.length()) {
                                val obj = rawArr.optJSONObject(ki) ?: continue
                                val code = obj.optString("requestCode", "").trim()
                                val amt = obj.optDouble("amount", 0.0)
                                if (amt > 0.0) {
                                    val reason = if (code.isNotEmpty()) reqByCode[code]?.reason?.trim().orEmpty() else ""
                                    val lbl = when {
                                        reason.isNotEmpty() && code.isNotEmpty() -> "$reason ($code)"
                                        reason.isNotEmpty() -> reason
                                        code.isNotEmpty() -> code
                                        else -> "Kasbon"
                                    }
                                    slipKasbonArr.put(
                                        JSONObject().apply {
                                            put("label", lbl)
                                            put("amount", amt)
                                        }
                                    )
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                    payrollsArray.put(
                        JSONObject().apply {
                            put("t", key)
                            put("weekCode", slip.weekCode)
                            put("weekStart", slipWb.mondayDateKey)
                            put("weekEnd", slipWb.saturdayDateKey)
                            put("dailyRate", slip.snapshotDailyRate)
                            put("pointValue", slip.snapshotPointValue)
                            put("totalPay", slip.totalPay)
                            put("baseSalary", slip.baseSalary)
                            put("pointBonus", slip.pointBonus)
                            put("targetBonus", slip.targetBonus)
                            put("kasbonDeduction", slip.kasbonDeduction)
                            put("kasbonItems", slipKasbonArr)
                            put("totalPoints", slip.totalPoints)
                            put("targetPoints", slip.snapshotTargetPoints)
                            put("presentDays", slip.presentDays)
                            put("lateDays", slip.lateDays)
                            put("paidLeaveDays", slip.paidLeaveDays)
                            put("unpaidLeaveDays", slip.unpaidLeaveDays)
                            put("absentDays", slip.absentDays)
                            put("completedCount", slip.completedServicesCount)
                            put("status", slip.status)
                            put("isEstimate", false)
                            put("isCurrentWeek", slip.weekCode == currentWeek.weekCode || slipWb.weekCode == currentWeek.weekCode)
                            put("closedAt", slip.closedAt.takeIf { it > 0L } ?: JSONObject.NULL)
                            put("paidAt", slip.paidAt?.takeIf { it > 0L } ?: JSONObject.NULL)
                        }
                    )
                }

                // Minggu tanpa slip (minggu berjalan maupun minggu lalu/sebelumnya yang belum ditutup)
                // dihitung memakai batas minggu & rumus EmployeePayrollCalculator (Senin-Sabtu)
                val openKasbons = techReqs.filter {
                    it.type == EmployeePayrollCalculator.REQUEST_TYPE_KASBON &&
                        it.status == EmployeePayrollCalculator.REQUEST_STATUS_APPROVED &&
                        it.remainingAmount > 0.0
                }
                val kasbonRemaining = EmployeePayrollCalculator.totalRemainingKasbon(openKasbons)
                val kasbonWeeklyDed = EmployeePayrollCalculator.totalConfiguredWeeklyDeduction(openKasbons)
                val techMode = EmployeePayrollCalculator.payrollModeFor(tech, users)

                var iterWb = firstWeek
                var weekGuard = 0
                while (iterWb.weekStartMillis <= currentWeek.weekStartMillis && weekGuard++ < 100) {
                    if (iterWb.weekCode !in slipWeekCodes) {
                        val weekAtts = employeeAttendances
                            .filter { it.dateKey in iterWb.dateKeys && matchTechKeyForAttendance(it, tech) }
                            .distinctBy { it.dateKey }
                        val presentAtts = weekAtts.filter {
                            EmployeePayrollCalculator.isPresentStatus(it.status) ||
                                it.status.equals("PULANG_AWAL", ignoreCase = true)
                        }
                        val presentDateKeys = presentAtts.map { it.dateKey }.toSet()
                        val presentDays = presentDateKeys.size
                        val lateDays = presentAtts.count {
                            it.isLate || it.status.equals(EmployeePayrollCalculator.STATUS_ATTENDANCE_LATE, ignoreCase = true)
                        }
                        val (paidLeaveDays, unpaidLeaveDays) = EmployeePayrollCalculator.countLeaveDaysInWeek(
                            requests = techReqs,
                            weekDateKeys = iterWb.dateKeys,
                            presentDateKeys = presentDateKeys
                        )
                        val absentDays = (iterWb.dateKeys.size - presentDays - paidLeaveDays - unpaidLeaveDays).coerceAtLeast(0)
                        val pointsBreakdown = EmployeePayrollCalculator.calculateWeeklyServicePointsForTechnician(
                            technician = tech,
                            repairs = repairs,
                            adjustments = pointAdjustments,
                            weekStartMillis = iterWb.weekStartMillis,
                            weekEndMillis = iterWb.weekEndMillis,
                            config = payrollConfig
                        )
                        val isCurrWb = iterWb.weekCode == currentWeek.weekCode
                        val isPrevWb = iterWb.weekCode == prevWeek.weekCode
                        val joinedByWeek = joinedDateKey.isEmpty() || joinedDateKey <= iterWb.saturdayDateKey
                        val hasActivity = presentDays > 0 || paidLeaveDays > 0 || unpaidLeaveDays > 0 ||
                            pointsBreakdown.completedServicesCount > 0 || pointsBreakdown.adjustmentDelta != 0
                        if (isCurrWb || (isPrevWb && joinedByWeek) || hasActivity) {
                            val calc = EmployeePayrollCalculator.calculateWeeklyPayroll(
                                PayrollCalculationInput(
                                    dailyRate = tech.dailyRate,
                                    presentDays = presentDays,
                                    paidLeaveDays = paidLeaveDays,
                                    totalPoints = pointsBreakdown.totalPoints,
                                    pointValue = payrollConfig.pointValue,
                                    targetPoints = payrollConfig.targetPoints,
                                    targetBonusAmount = payrollConfig.targetBonusAmount,
                                    kasbonRemainingBalance = kasbonRemaining,
                                    configuredWeeklyKasbonDeduction = kasbonWeeklyDed,
                                    mode = techMode
                                )
                            )
                            val draftKasbonArr = JSONArray()
                            if (calc.kasbonDeduction > 0.0) {
                                val allocs = EmployeePayrollCalculator.allocateKasbonDeductions(
                                    openKasbons = openKasbons,
                                    totalDeductionApplied = calc.kasbonDeduction,
                                    nowMillis = nowMillis
                                )
                                for ((req, cut) in allocs) {
                                    if (cut <= 0.0) continue
                                    val reason = req.reason.trim()
                                    val code = req.requestCode.trim()
                                    val lbl = when {
                                        reason.isNotEmpty() && code.isNotEmpty() -> "$reason ($code)"
                                        reason.isNotEmpty() -> reason
                                        code.isNotEmpty() -> code
                                        else -> "Kasbon"
                                    }
                                    draftKasbonArr.put(
                                        JSONObject().apply {
                                            put("label", lbl)
                                            put("amount", cut)
                                        }
                                    )
                                }
                            }
                            payrollsArray.put(
                                JSONObject().apply {
                                    put("t", key)
                                    put("weekCode", iterWb.weekCode)
                                    put("weekStart", iterWb.mondayDateKey)
                                    put("weekEnd", iterWb.saturdayDateKey)
                                    put("dailyRate", tech.dailyRate)
                                    put("pointValue", if (techMode == PayrollMode.FULL) payrollConfig.pointValue else 0.0)
                                    put("totalPay", calc.totalPay)
                                    put("baseSalary", calc.baseSalary)
                                    put("pointBonus", calc.pointBonus)
                                    put("targetBonus", calc.targetBonus)
                                    put("kasbonDeduction", calc.kasbonDeduction)
                                    put("kasbonItems", draftKasbonArr)
                                    put("totalPoints", pointsBreakdown.totalPoints)
                                    put("targetPoints", payrollConfig.targetPoints)
                                    put("presentDays", presentDays)
                                    put("lateDays", lateDays)
                                    put("paidLeaveDays", paidLeaveDays)
                                    put("unpaidLeaveDays", unpaidLeaveDays)
                                    put("absentDays", absentDays)
                                    put("completedCount", pointsBreakdown.completedServicesCount)
                                    put("status", "PERKIRAAN")
                                    put("isEstimate", true)
                                    put("isCurrentWeek", isCurrWb)
                                    put("closedAt", JSONObject.NULL)
                                    put("paidAt", JSONObject.NULL)
                                }
                            )
                        }
                    }
                    iterWb = EmployeePayrollCalculator.shiftWorkWeek(iterWb.weekStartMillis, 1, timeZone)
                }

                val topJenis = allTimeJenisByKey[key]?.maxByOrNull { it.value }?.key.orEmpty()
                techsArray.put(
                    JSONObject().apply {
                        put("key", key)
                        put("name", tech.name.trim())
                        put("joinedAt", if (joinedAt > 0L) joinedAt else JSONObject.NULL)
                        put("heldCount", heldCountByKey[key] ?: 0)
                        put("overdueCount", overdueCountByKey[key] ?: 0)
                        put("topJenis", topJenis)
                        put("todayStatus", todayStatus)
                        put("todayCheckInAt", todayCheckInAt ?: JSONObject.NULL)
                        put("todayIsLate", todayIsLate)
                        put("todayLateMin", todayLateMin)
                    }
                )
            }

            return JSONObject().apply {
                put("todayKey", todayKey)
                put("defaultTargetPoints", payrollConfig.targetPoints)
                put("currentWeekCode", currentWeek.weekCode)
                put("technicians", techsArray)
                put("repairs", repairsArray)
                put("adjustments", adjustmentsArray)
                put("attendance", attendanceArray)
                put("payrolls", payrollsArray)
            }
        }

        internal fun buildTicketPartsWithoutCost(usedPartsJson: String): JSONArray {
            val out = JSONArray()
            if (usedPartsJson.isBlank() || usedPartsJson.trim() == "[]") return out
            try {
                val arr = JSONArray(usedPartsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isEmpty()) continue
                    val qty = obj.optInt("qty", 1).coerceAtLeast(1)
                    val sellPrice = obj.optDouble("sellPrice", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
                    out.put(
                        JSONObject().apply {
                            put("name", name)
                            put("qty", qty)
                            put("sellPrice", sellPrice)
                        }
                    )
                }
            } catch (_: Exception) {
                return JSONArray()
            }
            return out
        }

        internal fun resolveCompletedTimestamp(repair: RepairRecord): Long? =
            repair.completedAt?.takeIf { it > 0L }
                ?: repair.pickedUpAt?.takeIf { it > 0L }

        internal fun mapStatusToBottleneckStage(status: String): String? = when (status) {
            "ANTRI", "DIAGNOSA" -> "antri_check"
            "DISETUJUI", "DIKERJAKAN" -> "process"
            "MENUNGGU_SPAREPART" -> "waiting_parts"
            "KONFIRMASI" -> "waiting_confirm"
            "SELESAI" -> "ready_pickup"
            else -> null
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

package com.example.data.backup

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class GitHubBackupConfig(
    val enabled: Boolean = false,
    val token: String = "",
    val repository: String = "", // format: "owner/repo" or full GitHub URL
    val branch: String = "main",
    val filePath: String = "backup/fixplus_backup.db",
    val lastBackupAt: Long = 0L,
    val lastBackupSummary: String? = null,
    val scheduleHour: Int = 22,
    val scheduleMinute: Int = 0,
    val lastScheduledDate: String = ""
) {
    fun formattedScheduleTime(): String = String.format(
        Locale.US,
        "%02d:%02d",
        scheduleHour.coerceIn(0, 23),
        scheduleMinute.coerceIn(0, 59)
    )

    fun todayDateKey(nowMillis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))

    fun todayScheduleMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, scheduleHour.coerceIn(0, 23))
            set(Calendar.MINUTE, scheduleMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun nextScheduledRunMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = todayScheduleMillis(nowMillis)
        }
        val alreadyRanToday = lastScheduledDate == todayDateKey(nowMillis)
        if (cal.timeInMillis <= nowMillis || alreadyRanToday) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun isDailyBackupDueNow(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!enabled || !isValid()) return false
        if (lastScheduledDate == todayDateKey(nowMillis)) return false
        return nowMillis >= todayScheduleMillis(nowMillis)
    }
    fun parsedOwnerAndRepo(): Pair<String, String>? {
        val cleaned = repository.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = cleaned.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) {
            parts[0] to parts[1]
        } else {
            null
        }
    }

    fun normalizedBranch(): String = branch.trim().ifBlank { "main" }

    fun normalizedFilePath(): String {
        val cleaned = filePath.trim().trimStart('/')
        return cleaned.ifBlank { "backup/fixplus_backup.db" }
    }

    fun isValid(): Boolean {
        return token.trim().isNotBlank() && parsedOwnerAndRepo() != null
    }
}

data class GitHubRepoInfo(
    val fullName: String,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val canPush: Boolean
)

data class GitHubBackupResult(
    val commitSha: String,
    val fileSizeBytes: Long,
    val timestamp: Long,
    val filePath: String,
    val htmlUrl: String?
)

class GitHubBackupManager(private val context: Context) {

    companion object {
        private const val TAG = "GitHubBackupManager"
        private const val PREFS_NAME = "github_backup_config"
        private const val KEY_ENABLED = "auto_backup_enabled"
        private const val KEY_TOKEN = "github_pat_token"
        private const val KEY_REPO = "github_repo"
        private const val KEY_BRANCH = "github_branch"
        private const val KEY_FILE_PATH = "github_file_path"
        private const val KEY_LAST_BACKUP_AT = "github_last_backup_at"
        private const val KEY_LAST_BACKUP_SUMMARY = "github_last_backup_summary"
        private const val KEY_SCHEDULE_HOUR = "github_schedule_hour"
        private const val KEY_SCHEDULE_MINUTE = "github_schedule_minute"
        private const val KEY_LAST_SCHEDULED_DATE = "github_last_scheduled_date"
        private const val DATABASE_NAME = "servis_hp_pos_database"
        private const val USER_AGENT = "FixPlus-Android-POS-Backup/1.0"
        private const val API_VERSION = "2022-11-28"
        private val backupMutex = Mutex()
    }

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadConfig(): GitHubBackupConfig {
        return GitHubBackupConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            token = prefs.getString(KEY_TOKEN, "") ?: "",
            repository = prefs.getString(KEY_REPO, "") ?: "",
            branch = prefs.getString(KEY_BRANCH, "main") ?: "main",
            filePath = prefs.getString(KEY_FILE_PATH, "backup/fixplus_backup.db") ?: "backup/fixplus_backup.db",
            lastBackupAt = prefs.getLong(KEY_LAST_BACKUP_AT, 0L),
            lastBackupSummary = prefs.getString(KEY_LAST_BACKUP_SUMMARY, null),
            scheduleHour = prefs.getInt(KEY_SCHEDULE_HOUR, 22).coerceIn(0, 23),
            scheduleMinute = prefs.getInt(KEY_SCHEDULE_MINUTE, 0).coerceIn(0, 59),
            lastScheduledDate = prefs.getString(KEY_LAST_SCHEDULED_DATE, "") ?: ""
        )
    }

    fun saveConfig(config: GitHubBackupConfig) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putString(KEY_TOKEN, config.token.trim())
            .putString(KEY_REPO, config.repository.trim())
            .putString(KEY_BRANCH, config.normalizedBranch())
            .putString(KEY_FILE_PATH, config.normalizedFilePath())
            .putLong(KEY_LAST_BACKUP_AT, config.lastBackupAt)
            .putString(KEY_LAST_BACKUP_SUMMARY, config.lastBackupSummary)
            .putInt(KEY_SCHEDULE_HOUR, config.scheduleHour.coerceIn(0, 23))
            .putInt(KEY_SCHEDULE_MINUTE, config.scheduleMinute.coerceIn(0, 59))
            .putString(KEY_LAST_SCHEDULED_DATE, config.lastScheduledDate)
            .apply()
    }

    fun recordBackupSuccess(timestamp: Long, summary: String) {
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_AT, timestamp)
            .putString(KEY_LAST_BACKUP_SUMMARY, summary)
            .apply()
    }

    fun markScheduledDateCompleted(dateKey: String) {
        prefs.edit().putString(KEY_LAST_SCHEDULED_DATE, dateKey).apply()
    }

    /**
     * Melakukan WAL checkpoint, menyalin snapshot SQLite, lalu mengunggahnya ke GitHub secara thread-safe.
     */
    suspend fun performDatabaseSnapshotBackup(
        reason: String,
        configOverride: GitHubBackupConfig? = null,
        markScheduledDay: Boolean = false
    ): Result<GitHubBackupResult> = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            val appCtx = context.applicationContext
            val config = configOverride ?: loadConfig()
            if (!config.isValid()) {
                return@withLock Result.failure(
                    IllegalStateException("Token GitHub dan Repository (owner/repo) belum lengkap.")
                )
            }
            val snapshotFile = File(appCtx.cacheDir, "github_backup_snapshot.db")
            try {
                try {
                    val db = com.example.data.AppDatabase.getDatabase(appCtx)
                    db.openHelper.writableDatabase.execSQL("PRAGMA wal_checkpoint(FULL)")
                } catch (e: Exception) {
                    Log.w(TAG, "WAL checkpoint gagal sebelum backup", e)
                }
                val dbFile = appCtx.getDatabasePath(DATABASE_NAME)
                if (!dbFile.exists()) {
                    return@withLock Result.failure(
                        IllegalStateException("File database SQLite belum tersedia.")
                    )
                }
                dbFile.copyTo(snapshotFile, overwrite = true)
                val res = uploadDatabaseBackup(snapshotFile, config, reason)
                if (res.isSuccess && markScheduledDay) {
                    markScheduledDateCompleted(config.todayDateKey())
                }
                res
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                if (snapshotFile.exists()) snapshotFile.delete()
            }
        }
    }

    suspend fun testConnection(config: GitHubBackupConfig): Result<GitHubRepoInfo> = withContext(Dispatchers.IO) {
        try {
            val token = config.token.trim()
            if (token.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Token GitHub (PAT) belum diisi."))
            }
            val (owner, repo) = config.parsedOwnerAndRepo()
                ?: return@withContext Result.failure(IllegalArgumentException("Format repository harus 'username/nama-repo'."))

            val url = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}"
            val (code, body) = executeRequest("GET", url, token)
            if (code !in 200..299) {
                return@withContext Result.failure(Exception(mapHttpError(code, body, owner, repo)))
            }

            val json = JSONObject(body)
            val permissions = json.optJSONObject("permissions")
            val canPush = permissions?.optBoolean("push", true) ?: true
            val info = GitHubRepoInfo(
                fullName = json.optString("full_name", "$owner/$repo"),
                isPrivate = json.optBoolean("private", false),
                defaultBranch = json.optString("default_branch", "main"),
                canPush = canPush
            )
            if (!canPush) {
                return@withContext Result.failure(
                    Exception("Terhubung ke ${info.fullName}, namun Token tidak memiliki izin tulis (Contents: Read & Write).")
                )
            }
            Result.success(info)
        } catch (e: UnknownHostException) {
            Result.failure(Exception("Tidak ada koneksi internet atau gagal menjangkau api.github.com."))
        } catch (e: Exception) {
            Log.e(TAG, "testConnection failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Gagal terhubung ke GitHub."))
        }
    }

    suspend fun uploadDatabaseBackup(
        snapshotFile: File,
        config: GitHubBackupConfig,
        reason: String
    ): Result<GitHubBackupResult> = withContext(Dispatchers.IO) {
        try {
            val token = config.token.trim()
            if (token.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Token GitHub (PAT) kosong."))
            }
            val (owner, repo) = config.parsedOwnerAndRepo()
                ?: return@withContext Result.failure(IllegalArgumentException("Format repository tidak valid (gunakan owner/repo)."))

            if (!snapshotFile.exists() || snapshotFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("File database tidak ditemukan atau kosong."))
            }

            val branch = config.normalizedBranch()
            val path = config.normalizedFilePath()
            val encodedPath = encodeRepoPath(path)
            val baseContentUrl = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents/$encodedPath"

            val fileBytes = snapshotFile.readBytes()
            val base64Content = Base64.encodeToString(fileBytes, Base64.NO_WRAP)

            val existingShaResult = fetchExistingFileSha(baseContentUrl, branch, token)
            if (existingShaResult.isFailure) {
                return@withContext Result.failure(existingShaResult.exceptionOrNull()!!)
            }
            var existingSha = existingShaResult.getOrNull()

            val timeLabel = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale("id", "ID")).format(Date())
            val commitMessage = "Auto backup DB FixPlus ($timeLabel) - $reason"

            var putResult = putContent(
                url = baseContentUrl,
                token = token,
                branch = branch,
                includeBranch = true,
                message = commitMessage,
                base64Content = base64Content,
                sha = existingSha
            )

            // Retry once on 409 Conflict (e.g. concurrent update changed SHA)
            if (putResult.first == 409) {
                val refreshedSha = fetchExistingFileSha(baseContentUrl, branch, token).getOrNull()
                if (refreshedSha != null && refreshedSha != existingSha) {
                    existingSha = refreshedSha
                    putResult = putContent(
                        url = baseContentUrl,
                        token = token,
                        branch = branch,
                        includeBranch = true,
                        message = commitMessage,
                        base64Content = base64Content,
                        sha = existingSha
                    )
                }
            }

            // If repository is completely empty (no branch exists yet), retry without branch field
            if ((putResult.first == 404 || putResult.first == 422) && (
                    putResult.second.contains("Branch", ignoreCase = true) ||
                        putResult.second.contains("Reference", ignoreCase = true) ||
                        putResult.second.contains("empty", ignoreCase = true)
                    )
            ) {
                putResult = putContent(
                    url = baseContentUrl,
                    token = token,
                    branch = branch,
                    includeBranch = false,
                    message = commitMessage,
                    base64Content = base64Content,
                    sha = null
                )
            }

            val (code, responseBody) = putResult
            if (code !in 200..299) {
                return@withContext Result.failure(Exception(mapHttpError(code, responseBody, owner, repo)))
            }

            val json = JSONObject(responseBody)
            val commitObj = json.optJSONObject("commit")
            val contentObj = json.optJSONObject("content")
            val commitSha = commitObj?.optString("sha")?.take(7) ?: "committed"
            val htmlUrl = contentObj?.optString("html_url")
            val now = System.currentTimeMillis()
            val sizeKb = (fileBytes.size / 1024).coerceAtLeast(1)
            val summary = "Sukses (${sizeKb} KB, commit $commitSha)"
            recordBackupSuccess(now, summary)

            Result.success(
                GitHubBackupResult(
                    commitSha = commitSha,
                    fileSizeBytes = fileBytes.size.toLong(),
                    timestamp = now,
                    filePath = path,
                    htmlUrl = htmlUrl
                )
            )
        } catch (e: UnknownHostException) {
            Result.failure(Exception("Offline: Tidak dapat terhubung ke GitHub. Backup akan dicoba lagi pada perubahan berikutnya."))
        } catch (e: Exception) {
            Log.e(TAG, "uploadDatabaseBackup failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Gagal mengunggah backup database ke GitHub."))
        }
    }

    suspend fun downloadDatabaseBackup(config: GitHubBackupConfig): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val token = config.token.trim()
            if (token.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Token GitHub (PAT) belum diisi."))
            }
            val (owner, repo) = config.parsedOwnerAndRepo()
                ?: return@withContext Result.failure(IllegalArgumentException("Format repository harus 'username/nama-repo'."))

            val branch = config.normalizedBranch()
            val encodedPath = encodeRepoPath(config.normalizedFilePath())
            val url = "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents/$encodedPath?ref=${encodeSegment(branch)}"

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/vnd.github.raw+json")
                setRequestProperty("X-GitHub-Api-Version", API_VERSION)
                setRequestProperty("User-Agent", USER_AGENT)
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readStream(conn.errorStream)
                conn.disconnect()
                return@withContext Result.failure(Exception(mapHttpError(code, errBody, owner, repo)))
            }

            val bytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()

            val header = if (bytes.size >= 15) String(bytes, 0, 15, Charsets.US_ASCII) else ""
            if (!header.startsWith("SQLite format 3")) {
                return@withContext Result.failure(Exception("File di GitHub bukan format database SQLite (.db) yang valid."))
            }

            Result.success(bytes)
        } catch (e: UnknownHostException) {
            Result.failure(Exception("Tidak ada koneksi internet untuk mengunduh backup dari GitHub."))
        } catch (e: Exception) {
            Log.e(TAG, "downloadDatabaseBackup failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Gagal mengunduh backup dari GitHub."))
        }
    }

    private fun fetchExistingFileSha(
        baseContentUrl: String,
        branch: String,
        token: String
    ): Result<String?> {
        val urlWithRef = "$baseContentUrl?ref=${encodeSegment(branch)}"
        val (code, body) = executeRequest("GET", urlWithRef, token)
        return when (code) {
            200 -> {
                val json = JSONObject(body)
                Result.success(json.optString("sha").takeIf { it.isNotBlank() })
            }
            404 -> Result.success(null) // File or empty repo doesn't exist yet
            else -> Result.failure(Exception(mapHttpError(code, body, "", "")))
        }
    }

    private fun putContent(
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
            if (includeBranch) {
                put("branch", branch)
            }
            if (!sha.isNullOrBlank()) {
                put("sha", sha)
            }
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

    private fun encodeSegment(segment: String): String {
        return URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }

    private fun encodeRepoPath(path: String): String {
        return path.split("/")
            .filter { it.isNotBlank() }
            .joinToString("/") { encodeSegment(it) }
    }

    private fun mapHttpError(code: Int, body: String, owner: String, repo: String): String {
        val apiMessage = try {
            JSONObject(body).optString("message", "")
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            401 -> "Token GitHub tidak valid atau sudah kedaluwarsa (HTTP 401)."
            403 -> "Akses ditolak oleh GitHub (HTTP 403). Pastikan Token memiliki izin 'Contents: Read and write'. Detail: $apiMessage"
            404 -> {
                val target = if (owner.isNotBlank() && repo.isNotBlank()) " '$owner/$repo'" else ""
                "Repository$target, branch, atau file tidak ditemukan (HTTP 404). Pastikan nama repository benar dan Token memiliki akses ke repo tersebut."
            }
            409 -> "Konflik versi file di GitHub (HTTP 409). Silakan coba ulangi backup."
            422 -> "Permintaan ditolak GitHub (HTTP 422): $apiMessage"
            else -> "Error GitHub HTTP $code: ${apiMessage.ifBlank { body.take(150) }}"
        }
    }
}

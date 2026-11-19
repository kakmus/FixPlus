package com.example.data.sheets

import android.content.Context
import android.util.Log
import com.example.data.Customer
import com.example.data.RepairRecord
import com.example.data.SparePart
import com.example.data.Transaction
import com.example.domain.model.RepairStatus
import com.google.api.client.http.HttpRequestInitializer
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.sheets.v4.Sheets
import com.google.api.services.sheets.v4.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Metadata for a retrieved Google Spreadsheet.
 */
data class SpreadsheetInfo(
    val spreadsheetId: String,
    val title: String,
    val sheetNames: List<String>
)

/**
 * Result summary of full data synchronization.
 */
data class SyncSummary(
    val customersSynced: Int = 0,
    val sparePartsSynced: Int = 0,
    val repairsSynced: Int = 0,
    val transactionsSynced: Int = 0,
    val isFinancialReportSynced: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val isSuccess: Boolean = errorMessage == null
)

/**
 * Manager class to handle bidirectional data synchronization
 * between the application and a user-provided Google Sheet ID or Google Apps Script Webhook URL.
 */
class SheetManager(
    private val context: Context? = null,
    private var accessToken: String? = null,
    private var apiKey: String? = null,
    private var customInitializer: HttpRequestInitializer? = null
) {
    companion object {
        private const val TAG = "SheetManager"
        private const val PREFS_NAME = "google_sheets_config"
        private const val KEY_SHEET_ID = "saved_google_sheet_id"
        private const val KEY_ACCESS_TOKEN = "saved_access_token"
        private const val KEY_API_KEY = "saved_api_key"

        const val TAB_CUSTOMERS = "Pelanggan"
        const val TAB_SPARE_PARTS = "Sparepart"
        const val TAB_REPAIRS = "Tiket_Servis"
        const val TAB_TRANSACTIONS = "Transaksi_Kasir"
        const val TAB_FINANCIAL_REPORT = "Laporan_Keuangan"

        const val APPS_SCRIPT_TEMPLATE = """// ==========================================
// FIXPLUS GOOGLE SHEETS SYNC WEBHOOK SCRIPT
// ==========================================
// Pasang skrip ini di menu Ekstensi > Apps Script pada Google Sheet Anda.
// Lalu klik Terapkan (Deploy) > Deployment baru > Jenis: Aplikasi Web (Web App).
// Setel "Siapa yang memiliki akses": Siapa saja (Anyone).

function doPost(e) {
  try {
    var data = JSON.parse(e.postData.contents);
    var ss = SpreadsheetApp.getActiveSpreadsheet();

    // 1. Sinkronisasi Pelanggan
    if (data.customers && data.customers.length > 0) {
      var sheet = getOrCreateSheet(ss, "Pelanggan");
      sheet.clearContents();
      sheet.appendRow(["ID", "Nama Pelanggan", "No. WhatsApp", "Email", "Alamat", "Poin", "Tanggal Daftar"]);
      var rows = data.customers.map(function(c) {
        return [c.id, c.name, c.phone, c.email || "", c.address || "", c.loyaltyPoints || 0, c.createdAt || ""];
      });
      sheet.getRange(2, 1, rows.length, rows[0].length).setValues(rows);
    }

    // 2. Sinkronisasi Sparepart
    if (data.spareParts && data.spareParts.length > 0) {
      var sheet = getOrCreateSheet(ss, "Sparepart");
      sheet.clearContents();
      sheet.appendRow(["ID", "Nama Sparepart", "SKU", "Stok", "Batas Min", "Harga Modal", "Harga Jual", "Lokasi", "Aset Stok", "Status"]);
      var rows = data.spareParts.map(function(p) {
        var totalVal = (p.stock || 0) * (p.costPrice || 0);
        var status = (p.stock <= p.minStock) ? "KRITIS" : "AMAN";
        return [p.id, p.name, p.sku || "", p.stock || 0, p.minStock || 5, p.costPrice || 0, p.sellPrice || 0, p.location || "", totalVal, status];
      });
      sheet.getRange(2, 1, rows.length, rows[0].length).setValues(rows);
    }

    // 3. Sinkronisasi Tiket Servis
    if (data.repairs && data.repairs.length > 0) {
      var sheet = getOrCreateSheet(ss, "Tiket_Servis");
      sheet.clearContents();
      sheet.appendRow(["ID Tiket", "No. Servis", "Pelanggan", "No. HP", "Model HP", "IMEI/SN", "Kerusakan", "Status", "Teknisi", "Biaya Jasa", "Total Biaya", "DP", "Garansi", "Tanggal Masuk", "Tanggal Selesai"]);
      var rows = data.repairs.map(function(r) {
        return [r.id, r.serviceId || "", r.customerName, r.customerPhone, r.deviceModel, r.serialOrImei || "", r.damageDescription, r.status, r.technicianName || "-", r.serviceFee || 0, r.totalPrice || 0, r.downPayment || 0, r.warrantyDays || 0, r.createdAt || "", r.completedAt || "-"];
      });
      sheet.getRange(2, 1, rows.length, rows[0].length).setValues(rows);
    }

    // 4. Sinkronisasi Transaksi Kasir
    if (data.transactions && data.transactions.length > 0) {
      var sheet = getOrCreateSheet(ss, "Transaksi_Kasir");
      sheet.clearContents();
      sheet.appendRow(["ID", "No. Invoice", "Pelanggan", "Subtotal", "Diskon", "Grand Total", "Metode Bayar", "Dibayar", "Kembalian", "Status", "Kasir", "Tanggal"]);
      var rows = data.transactions.map(function(t) {
        return [t.id, t.invoiceNumber, t.customerName, t.subtotal || 0, t.discount || 0, t.grandTotal || 0, t.paymentMethod, t.paidAmount || 0, t.changeAmount || 0, t.paymentStatus, t.createdBy, t.timestamp || ""];
      });
      sheet.getRange(2, 1, rows.length, rows[0].length).setValues(rows);
    }

    // 5. Sinkronisasi Laporan Keuangan
    if (data.financialReport) {
      var sheet = getOrCreateSheet(ss, "Laporan_Keuangan");
      sheet.clearContents();
      var f = data.financialReport;
      var reportRows = [
        ["RINGKASAN EKSEKUTIF BISNIS & KEUANGAN SERVIS HP & POS"],
        ["Waktu Sinkronisasi Terakhir", new Date().toLocaleString()],
        [""],
        ["Metrik Finansial & Operasional", "Nilai", "Keterangan"],
        ["Total Omset / Pendapatan", f.totalRevenue || 0, "Akumulasi pembayaran valid"],
        ["Total Modal / HPP", f.totalCost || 0, "Modal sparepart terpakai"],
        ["Laba Bersih (Net Profit)", f.netProfit || 0, (f.netProfit >= 0 ? "Surplus / Untung" : "Defisit / Rugi")],
        ["Margin Keuntungan", (f.totalRevenue > 0 ? ((f.netProfit / f.totalRevenue) * 100).toFixed(2) + "%" : "0%"), "Net Profit Margin"],
        ["Total Nilai Aset Sparepart", f.totalStockAssetValue || 0, "Aset inventaris di rak toko"],
        ["Tiket Servis Aktif", f.activeRepairsCount || 0, "Servisan dalam antrian/pengerjaan"],
        ["Total Transaksi Kasir", f.totalTransactionsCount || 0, "Struk kasir tercatat"]
      ];
      sheet.getRange(1, 1, reportRows.length, 3).setValues(reportRows);
    }

    return ContentService.createTextOutput(JSON.stringify({
      status: "success",
      title: ss.getName(),
      sheets: ss.getSheets().map(function(s) { return s.getName(); })
    })).setMimeType(ContentService.MimeType.JSON);
  } catch (err) {
    return ContentService.createTextOutput(JSON.stringify({
      status: "error",
      message: err.toString()
    })).setMimeType(ContentService.MimeType.JSON);
  }
}

function doGet(e) {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  return ContentService.createTextOutput(JSON.stringify({
    status: "online",
    title: ss.getName(),
    sheets: ss.getSheets().map(function(s) { return s.getName(); })
  })).setMimeType(ContentService.MimeType.JSON);
}

function getOrCreateSheet(ss, name) {
  var s = ss.getSheetByName(name);
  if (!s) s = ss.insertSheet(name);
  return s;
}"""
    }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    // -------------------------------------------------------------
    // Configuration & Persistence
    // -------------------------------------------------------------

    fun setAccessToken(token: String?) {
        this.accessToken = token
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_ACCESS_TOKEN, token ?: "")
            ?.apply()
    }

    fun setApiKey(key: String?) {
        this.apiKey = key
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_API_KEY, key ?: "")
            ?.apply()
    }

    fun saveSheetId(target: String) {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_SHEET_ID, target.trim())
            ?.apply()
    }

    fun getSavedSheetId(): String {
        return context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_SHEET_ID, "") ?: ""
    }

    fun getSavedApiKey(): String {
        return apiKey ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_API_KEY, "") ?: ""
    }

    fun getSavedAccessToken(): String {
        return accessToken ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_ACCESS_TOKEN, "") ?: ""
    }

    /**
     * Checks if the device has an active network connection.
     */
    fun isNetworkAvailable(): Boolean {
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
        @Suppress("DEPRECATION")
        val activeNetwork = cm.activeNetworkInfo
        @Suppress("DEPRECATION")
        return activeNetwork?.isConnected == true
    }

    /**
     * Detects if the user provided a Google Apps Script Webhook URL.
     */
    fun isWebhookUrl(target: String): Boolean {
        val t = target.trim()
        return (t.startsWith("http://") || t.startsWith("https://")) && (t.contains("script.google.com") || t.contains("script.googleusercontent.com"))
    }

    /**
     * Converts raw connection exceptions into clear, actionable messages in Indonesian.
     */
    fun formatErrorMessage(e: Throwable): String {
        if (!isNetworkAvailable()) {
            return "Perangkat sedang offline. Pastikan koneksi internet (WiFi atau Data Seluler) aktif."
        }
        val msg = e.localizedMessage ?: e.message ?: "Terjadi kesalahan koneksi"
        val lower = msg.lowercase(Locale.ROOT)
        return when {
            lower.contains("permission denied") || lower.contains("403") || lower.contains("api key") || lower.contains("unauthorized") || lower.contains("401") ->
                "Akses Ditolak (403): Google Sheets API membutuhkan Google Cloud API Key / OAuth Token meskipun sheet disetel publik. Solusi termudah: Gunakan metode Webhook Apps Script yang 100% bebas kunci dan gratis! Klik tombol 'Panduan Setup Google Sheets' untuk menyalin skripnya."
            lower.contains("unknownhost") || lower.contains("unable to resolve host") ->
                "Tidak dapat terhubung ke server Google. Periksa koneksi WiFi / paket data seluler Anda."
            lower.contains("timeout") || lower.contains("timed out") ->
                "Waktu koneksi habis (Timeout). Koneksi internet lambat atau terputus."
            lower.contains("404") || lower.contains("not found") ->
                "Spreadsheet tidak ditemukan (404). Pastikan Google Sheet ID atau URL yang Anda masukkan sudah benar."
            else -> msg
        }
    }

    /**
     * Builds and returns a Sheets service instance configured with authentication credentials.
     */
    fun createSheetsService(): Sheets {
        val effectiveToken = accessToken ?: getSavedAccessToken().takeIf { it.isNotBlank() }
        val effectiveKey = apiKey ?: getSavedApiKey().takeIf { it.isNotBlank() }

        val requestInitializer = customInitializer ?: HttpRequestInitializer { request ->
            if (!effectiveToken.isNullOrBlank()) {
                request.headers.authorization = "Bearer $effectiveToken"
            }
            request.connectTimeout = 20000
            request.readTimeout = 20000
        }

        val builder = Sheets.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            requestInitializer
        ).setApplicationName("FixPlus Servis & POS")

        if (!effectiveKey.isNullOrBlank() && effectiveToken.isNullOrBlank()) {
            builder.setGoogleClientRequestInitializer { req ->
                req.put("key", effectiveKey)
            }
        }

        return builder.build()
    }

    // -------------------------------------------------------------
    // Webhook HTTP Execution Helpers
    // -------------------------------------------------------------

    private fun openConnectionWithRedirects(initialUrl: String, method: String = "GET", body: String? = null): Pair<Int, String> {
        var url = initialUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = if (redirects > 0) "GET" else method
                instanceFollowRedirects = false
                connectTimeout = 30000
                readTimeout = 30000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                if (method == "POST" && redirects == 0 && body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
            }

            if (method == "POST" && redirects == 0 && body != null) {
                conn.outputStream.use { os ->
                    os.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val code = conn.responseCode
            if (code in listOf(HttpURLConnection.HTTP_MOVED_PERM, HttpURLConnection.HTTP_MOVED_TEMP, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (!loc.isNullOrBlank()) {
                    url = loc
                    redirects++
                    continue
                }
            }

            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            return Pair(code, responseText)
        }
        return Pair(408, "Terlalu banyak redirect.")
    }

    private suspend fun testWebhookConnection(webhookUrl: String): Result<SpreadsheetInfo> = withContext(Dispatchers.IO) {
        try {
            val (code, responseText) = openConnectionWithRedirects(webhookUrl.trim(), "GET")
            if (code in 200..299) {
                var title = "Google Spreadsheet (Apps Script Webhook)"
                val sheetsList = mutableListOf<String>()
                try {
                    val json = JSONObject(responseText)
                    title = json.optString("title", title)
                    val sArr = json.optJSONArray("sheets")
                    if (sArr != null) {
                        for (i in 0 until sArr.length()) {
                            sheetsList.add(sArr.getString(i))
                        }
                    }
                } catch (e: Exception) {
                    // Non-JSON response, but HTTP OK
                }
                Result.success(SpreadsheetInfo("Webhook", title, sheetsList))
            } else if (code == 403 || responseText.contains("ppConfig") || responseText.contains("<!DOCTYPE html>")) {
                Result.failure(Exception("Akses Ditolak (HTTP 403): Opsi 'Siapa yang memiliki akses' (Who has access) pada Apps Script masih 'Hanya saya' (Only myself). Harap buka Apps Script > Kelola Deployment > Edit > ubah menjadi 'Siapa saja' (Anyone)."))
            } else {
                val cleanErr = if (responseText.contains("<html", ignoreCase = true)) "HTTP $code" else responseText
                Result.failure(Exception("Server Google Webhook merespon HTTP $code: $cleanErr"))
            }
        } catch (e: Exception) {
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    private suspend fun sendWebhookPost(urlStr: String, jsonBody: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val (code, responseText) = openConnectionWithRedirects(urlStr.trim(), "POST", jsonBody)
            if (code in 200..299) {
                try {
                    Result.success(JSONObject(responseText))
                } catch (e: Exception) {
                    Result.success(JSONObject().put("status", "success"))
                }
            } else if (code == 403 || responseText.contains("ppConfig") || responseText.contains("<!DOCTYPE html>")) {
                Result.failure(Exception("Akses Ditolak (HTTP 403): Opsi 'Siapa yang memiliki akses' (Who has access) pada Apps Script masih 'Hanya saya'. Harap ubah ke 'Siapa saja' (Anyone)."))
            } else {
                val cleanErr = if (responseText.contains("<html", ignoreCase = true)) "HTTP $code" else responseText
                Result.failure(Exception("Server Google Webhook merespon HTTP $code: $cleanErr"))
            }
        } catch (e: Exception) {
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    // -------------------------------------------------------------
    // Connectivity Test
    // -------------------------------------------------------------

    /**
     * Tests connectivity to the given Google Sheet ID or Webhook URL.
     */
    suspend fun testConnection(target: String): Result<SpreadsheetInfo> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(Exception("Perangkat sedang offline. Pastikan koneksi internet (WiFi atau Data Seluler) aktif."))
        }
        val clean = target.trim()
        if (isWebhookUrl(clean)) {
            return@withContext testWebhookConnection(clean)
        }

        try {
            val service = createSheetsService()
            val spreadsheet = service.spreadsheets().get(clean).execute()
            val title = spreadsheet.properties?.title ?: "Untitled Spreadsheet"
            val sheetNames = spreadsheet.sheets?.mapNotNull { it.properties?.title } ?: emptyList()
            Result.success(SpreadsheetInfo(clean, title, sheetNames))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to connect to spreadsheet $clean", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    // -------------------------------------------------------------
    // Full Sync: Supports both Apps Script Webhook and Direct API
    // -------------------------------------------------------------

    private suspend fun syncAllWebhook(
        webhookUrl: String,
        customers: List<Customer>,
        parts: List<SparePart>,
        repairs: List<RepairRecord>,
        transactions: List<Transaction>,
        totalRevenue: Double = 0.0,
        totalCost: Double = 0.0,
        netProfit: Double = 0.0
    ): SyncSummary = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject()

            // 1. Customers array
            val custArr = JSONArray()
            customers.forEach { c ->
                val obj = JSONObject()
                obj.put("id", c.id)
                obj.put("name", c.name)
                obj.put("phone", c.phone)
                obj.put("email", c.email)
                obj.put("address", c.address)
                obj.put("loyaltyPoints", c.loyaltyPoints)
                obj.put("createdAt", dateFormat.format(Date(c.createdAt)))
                custArr.put(obj)
            }
            root.put("customers", custArr)

            // 2. Spare parts array
            val partArr = JSONArray()
            parts.forEach { p ->
                val obj = JSONObject()
                obj.put("id", p.id)
                obj.put("name", p.name)
                obj.put("sku", p.sku)
                obj.put("stock", p.stock)
                obj.put("minStock", p.minStock)
                obj.put("costPrice", p.costPrice)
                obj.put("sellPrice", p.sellPrice)
                obj.put("location", p.location)
                partArr.put(obj)
            }
            root.put("spareParts", partArr)

            // 3. Repairs array
            val repArr = JSONArray()
            repairs.forEach { r ->
                val obj = JSONObject()
                obj.put("id", r.id)
                obj.put("serviceId", r.serviceId)
                obj.put("customerName", r.customerName)
                obj.put("customerPhone", r.customerPhone)
                obj.put("deviceModel", r.deviceModel)
                obj.put("serialOrImei", r.serialOrImei)
                obj.put("damageDescription", r.damageDescription)
                obj.put("status", r.status.name)
                obj.put("technicianName", r.technicianName ?: "-")
                obj.put("serviceFee", r.serviceFee)
                obj.put("totalPrice", r.totalPrice)
                obj.put("downPayment", r.downPayment ?: 0.0)
                obj.put("warrantyDays", r.warrantyDays)
                obj.put("createdAt", dateFormat.format(Date(r.createdAt)))
                obj.put("completedAt", r.completedAt?.let { dateFormat.format(Date(it)) } ?: "-")
                repArr.put(obj)
            }
            root.put("repairs", repArr)

            // 4. Transactions array
            val transArr = JSONArray()
            transactions.forEach { t ->
                val obj = JSONObject()
                obj.put("id", t.id)
                obj.put("invoiceNumber", t.invoiceNumber)
                obj.put("customerName", t.customerName)
                obj.put("subtotal", t.subtotal)
                obj.put("discount", t.discount)
                obj.put("grandTotal", t.grandTotal)
                obj.put("paymentMethod", t.paymentMethod)
                obj.put("paidAmount", t.paidAmount)
                obj.put("changeAmount", t.changeAmount)
                obj.put("paymentStatus", t.paymentStatus.name)
                obj.put("createdBy", t.createdBy)
                obj.put("timestamp", dateFormat.format(Date(t.timestamp)))
                transArr.put(obj)
            }
            root.put("transactions", transArr)

            // 5. Financial report
            val finObj = JSONObject()
            finObj.put("totalRevenue", totalRevenue)
            finObj.put("totalCost", totalCost)
            finObj.put("netProfit", netProfit)
            finObj.put("totalStockAssetValue", parts.sumOf { it.stock * it.costPrice })
            finObj.put("activeRepairsCount", repairs.count { it.status != RepairStatus.DIAMBIL && it.status != RepairStatus.DIBATALKAN })
            finObj.put("totalTransactionsCount", transactions.size)
            root.put("financialReport", finObj)

            val postRes = sendWebhookPost(webhookUrl.trim(), root.toString())
            if (postRes.isSuccess) {
                SyncSummary(
                    customersSynced = customers.size,
                    sparePartsSynced = parts.size,
                    repairsSynced = repairs.size,
                    transactionsSynced = transactions.size,
                    isFinancialReportSynced = true
                )
            } else {
                SyncSummary(
                    errorMessage = postRes.exceptionOrNull()?.localizedMessage ?: "Gagal mengirim data ke Webhook"
                )
            }
        } catch (e: Exception) {
            SyncSummary(
                errorMessage = formatErrorMessage(e)
            )
        }
    }

    /**
     * Synchronizes all entities into the target Google Sheet ID or Webhook URL.
     */
    suspend fun syncAll(
        spreadsheetId: String,
        customers: List<Customer>,
        parts: List<SparePart>,
        repairs: List<RepairRecord>,
        transactions: List<Transaction>,
        totalRevenue: Double = 0.0,
        totalCost: Double = 0.0,
        netProfit: Double = 0.0
    ): SyncSummary = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext SyncSummary(
                errorMessage = "Perangkat sedang offline. Pastikan koneksi internet (WiFi atau Data Seluler) aktif."
            )
        }
        val clean = spreadsheetId.trim()
        if (isWebhookUrl(clean)) {
            return@withContext syncAllWebhook(
                clean, customers, parts, repairs, transactions, totalRevenue, totalCost, netProfit
            )
        }

        var cSynced = 0
        var pSynced = 0
        var rSynced = 0
        var tSynced = 0
        var reportSynced = false
        var lastError: String? = null

        // 1. Sync Customers
        val custRes = syncCustomers(clean, customers)
        if (custRes.isSuccess) {
            cSynced = custRes.getOrDefault(0)
        } else {
            lastError = "Pelanggan: ${custRes.exceptionOrNull()?.localizedMessage}"
        }

        // 2. Sync Parts
        val partRes = syncSpareParts(clean, parts)
        if (partRes.isSuccess) {
            pSynced = partRes.getOrDefault(0)
        } else {
            lastError = (lastError?.let { "$it | " } ?: "") + "Sparepart: ${partRes.exceptionOrNull()?.localizedMessage}"
        }

        // 3. Sync Repairs
        val repRes = syncRepairRecords(clean, repairs)
        if (repRes.isSuccess) {
            rSynced = repRes.getOrDefault(0)
        } else {
            lastError = (lastError?.let { "$it | " } ?: "") + "Servis: ${repRes.exceptionOrNull()?.localizedMessage}"
        }

        // 4. Sync Transactions
        val transRes = syncTransactions(clean, transactions)
        if (transRes.isSuccess) {
            tSynced = transRes.getOrDefault(0)
        } else {
            lastError = (lastError?.let { "$it | " } ?: "") + "Transaksi: ${transRes.exceptionOrNull()?.localizedMessage}"
        }

        // 5. Sync Executive Financial Report
        val totalStockAsset = parts.sumOf { it.stock * it.costPrice }
        val activeRepairs = repairs.count { it.status != RepairStatus.DIAMBIL && it.status != RepairStatus.DIBATALKAN }
        val repResFin = syncFinancialReport(
            spreadsheetId = clean,
            totalRevenue = totalRevenue,
            totalCost = totalCost,
            netProfit = netProfit,
            activeRepairsCount = activeRepairs,
            totalStockAssetValue = totalStockAsset,
            totalTransactionsCount = transactions.size
        )
        reportSynced = repResFin.isSuccess
        if (!reportSynced && lastError == null) {
            lastError = "Laporan Keuangan: ${repResFin.exceptionOrNull()?.localizedMessage}"
        }

        SyncSummary(
            customersSynced = cSynced,
            sparePartsSynced = pSynced,
            repairsSynced = rSynced,
            transactionsSynced = tSynced,
            isFinancialReportSynced = reportSynced,
            errorMessage = lastError
        )
    }

    // -------------------------------------------------------------
    // Direct Google Sheets API Helper Methods
    // -------------------------------------------------------------

    private suspend fun ensureSheetTabExists(service: Sheets, spreadsheetId: String, tabTitle: String) {
        withContext(Dispatchers.IO) {
            try {
                val spreadsheet = service.spreadsheets().get(spreadsheetId).execute()
                val exists = spreadsheet.sheets?.any { it.properties.title.equals(tabTitle, ignoreCase = true) } == true
                if (!exists) {
                    val addSheetRequest = AddSheetRequest().apply {
                        properties = SheetProperties().apply {
                            title = tabTitle
                        }
                    }
                    val batchUpdate = BatchUpdateSpreadsheetRequest().apply {
                        requests = listOf(Request().apply { setAddSheet(addSheetRequest) })
                    }
                    service.spreadsheets().batchUpdate(spreadsheetId, batchUpdate).execute()
                    Log.d(TAG, "Created missing sheet tab '$tabTitle' in spreadsheet $spreadsheetId")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Notice while ensuring sheet tab '$tabTitle' exists: ${e.message}")
            }
        }
    }

    suspend fun syncCustomers(spreadsheetId: String, customers: List<Customer>): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            ensureSheetTabExists(service, spreadsheetId, TAB_CUSTOMERS)

            val headers: List<Any> = listOf(
                "ID", "Nama Pelanggan", "No. WhatsApp", "Email", "Alamat", "Poin Loyalitas", "Tanggal Dibuat", "Terakhir Diperbarui"
            )

            val rows = mutableListOf<List<Any>>()
            rows.add(headers)

            val nowStr = dateFormat.format(Date())
            customers.forEach { c ->
                rows.add(listOf(
                    c.id,
                    c.name,
                    c.phone,
                    c.email,
                    c.address,
                    c.loyaltyPoints,
                    dateFormat.format(Date(c.createdAt)),
                    nowStr
                ))
            }

            try {
                service.spreadsheets().values().clear(spreadsheetId, "$TAB_CUSTOMERS!A:Z", ClearValuesRequest()).execute()
            } catch (e: Exception) {
                Log.w(TAG, "Non-critical: clear values failed: ${e.message}")
            }

            val body = ValueRange().setValues(rows)
            service.spreadsheets().values()
                .update(spreadsheetId, "$TAB_CUSTOMERS!A1", body)
                .setValueInputOption("USER_ENTERED")
                .execute()

            Result.success(customers.size)
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing customers to Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    suspend fun syncSpareParts(spreadsheetId: String, parts: List<SparePart>): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            ensureSheetTabExists(service, spreadsheetId, TAB_SPARE_PARTS)

            val headers: List<Any> = listOf(
                "ID", "Nama Sparepart", "SKU", "Stok", "Batas Minimum", "Harga Modal (Beli)", "Harga Jual", "Lokasi / Rak", "Nilai Aset Stok", "Status Stok"
            )

            val rows = mutableListOf<List<Any>>()
            rows.add(headers)

            parts.forEach { p ->
                val totalValue = p.stock * p.costPrice
                val statusStok = if (p.stock <= p.minStock) "KRITIS / HARUS DIBELI" else "AMAN"
                rows.add(listOf(
                    p.id,
                    p.name,
                    p.sku,
                    p.stock,
                    p.minStock,
                    p.costPrice,
                    p.sellPrice,
                    p.location,
                    totalValue,
                    statusStok
                ))
            }

            try {
                service.spreadsheets().values().clear(spreadsheetId, "$TAB_SPARE_PARTS!A:Z", ClearValuesRequest()).execute()
            } catch (e: Exception) {
                Log.w(TAG, "Non-critical: clear values failed: ${e.message}")
            }

            val body = ValueRange().setValues(rows)
            service.spreadsheets().values()
                .update(spreadsheetId, "$TAB_SPARE_PARTS!A1", body)
                .setValueInputOption("USER_ENTERED")
                .execute()

            Result.success(parts.size)
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing spare parts to Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    suspend fun syncRepairRecords(spreadsheetId: String, repairs: List<RepairRecord>): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            ensureSheetTabExists(service, spreadsheetId, TAB_REPAIRS)

            val headers: List<Any> = listOf(
                "ID Tiket", "No. Servis", "Pelanggan", "No. Telepon", "Tipe / Model HP", "SN / IMEI",
                "Kerusakan", "Status Servis", "Teknisi", "Biaya Jasa", "Total Biaya", "Uang Muka (DP)",
                "Estimasi Biaya", "Tingkat Kesulitan", "Garansi (Hari)", "Dibuat Oleh", "Tanggal Masuk", "Tanggal Selesai", "Catatan"
            )

            val rows = mutableListOf<List<Any>>()
            rows.add(headers)

            repairs.forEach { r ->
                val completedStr = r.completedAt?.let { dateFormat.format(Date(it)) } ?: "-"
                rows.add(listOf(
                    r.id,
                    r.serviceId,
                    r.customerName,
                    r.customerPhone,
                    r.deviceModel,
                    r.serialOrImei,
                    r.damageDescription,
                    r.status.name,
                    r.technicianName ?: "-",
                    r.serviceFee,
                    r.totalPrice,
                    r.downPayment ?: 0.0,
                    r.estimatedCost ?: 0.0,
                    r.difficulty,
                    r.warrantyDays,
                    r.createdByUser,
                    dateFormat.format(Date(r.createdAt)),
                    completedStr,
                    r.notes
                ))
            }

            try {
                service.spreadsheets().values().clear(spreadsheetId, "$TAB_REPAIRS!A:Z", ClearValuesRequest()).execute()
            } catch (e: Exception) {
                Log.w(TAG, "Non-critical: clear values failed: ${e.message}")
            }

            val body = ValueRange().setValues(rows)
            service.spreadsheets().values()
                .update(spreadsheetId, "$TAB_REPAIRS!A1", body)
                .setValueInputOption("USER_ENTERED")
                .execute()

            Result.success(repairs.size)
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing repair records to Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    suspend fun syncTransactions(spreadsheetId: String, transactions: List<Transaction>): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            ensureSheetTabExists(service, spreadsheetId, TAB_TRANSACTIONS)

            val headers: List<Any> = listOf(
                "ID", "No. Invoice", "Nama Pelanggan", "Subtotal", "Diskon", "Grand Total",
                "Metode Bayar", "Jumlah Dibayar", "Kembalian", "Status Pembayaran",
                "Status Void", "Kasir / Dibuat Oleh", "Tanggal Transaksi"
            )

            val rows = mutableListOf<List<Any>>()
            rows.add(headers)

            transactions.forEach { t ->
                rows.add(listOf(
                    t.id,
                    t.invoiceNumber,
                    t.customerName,
                    t.subtotal,
                    t.discount,
                    t.grandTotal,
                    t.paymentMethod,
                    t.paidAmount,
                    t.changeAmount,
                    t.paymentStatus.name,
                    if (t.isVoided) "VOID (${t.voidReason ?: ""})" else "VALID",
                    t.createdBy,
                    dateFormat.format(Date(t.timestamp))
                ))
            }

            try {
                service.spreadsheets().values().clear(spreadsheetId, "$TAB_TRANSACTIONS!A:Z", ClearValuesRequest()).execute()
            } catch (e: Exception) {
                Log.w(TAG, "Non-critical: clear values failed: ${e.message}")
            }

            val body = ValueRange().setValues(rows)
            service.spreadsheets().values()
                .update(spreadsheetId, "$TAB_TRANSACTIONS!A1", body)
                .setValueInputOption("USER_ENTERED")
                .execute()

            Result.success(transactions.size)
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing transactions to Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    suspend fun syncFinancialReport(
        spreadsheetId: String,
        totalRevenue: Double,
        totalCost: Double,
        netProfit: Double,
        activeRepairsCount: Int,
        totalStockAssetValue: Double,
        totalTransactionsCount: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            ensureSheetTabExists(service, spreadsheetId, TAB_FINANCIAL_REPORT)

            val rows = listOf(
                listOf("LAPORAN RINGKASAN BISNIS & KEUANGAN SERVIS HP & POS"),
                listOf("Waktu Sinkronisasi Terakhir", dateFormat.format(Date())),
                listOf(""),
                listOf("Metrik Keuangan & Operasional", "Nilai", "Keterangan"),
                listOf("Total Omset / Pendapatan", totalRevenue, "Akumulasi seluruh transaksi kasir yang valid"),
                listOf("Total Modal / HPP", totalCost, "Total modal sparepart & bahan terpakai"),
                listOf("Laba Bersih (Net Profit)", netProfit, if (netProfit >= 0) "Surplus / Profit" else "Defisit / Rugi"),
                listOf("Margin Keuntungan", if (totalRevenue > 0) "${String.format(Locale.US, "%.2f", (netProfit / totalRevenue) * 100)}%" else "0%", "Net Profit Margin"),
                listOf("Nilai Total Aset Sparepart", totalStockAssetValue, "Nilai modal seluruh inventaris di rak/gudang"),
                listOf("Total Tiket Servis Aktif", activeRepairsCount, "Servis dalam antrian & proses pengerjaan"),
                listOf("Total Transaksi Kasir", totalTransactionsCount, "Jumlah struk/nota transaksi kasir tercatat")
            )

            try {
                service.spreadsheets().values().clear(spreadsheetId, "$TAB_FINANCIAL_REPORT!A:Z", ClearValuesRequest()).execute()
            } catch (e: Exception) {
                Log.w(TAG, "Non-critical: clear values failed: ${e.message}")
            }

            val body = ValueRange().setValues(rows)
            service.spreadsheets().values()
                .update(spreadsheetId, "$TAB_FINANCIAL_REPORT!A1", body)
                .setValueInputOption("USER_ENTERED")
                .execute()

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing financial report to Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    suspend fun fetchCustomers(spreadsheetId: String): Result<List<Customer>> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            val response = service.spreadsheets().values()
                .get(spreadsheetId, "$TAB_CUSTOMERS!A2:G")
                .execute()

            val values = response.getValues() ?: emptyList()
            val list = mutableListOf<Customer>()

            values.forEach { row ->
                if (row.size >= 2) {
                    val id = row.getOrNull(0)?.toString()?.toIntOrNull() ?: 0
                    val name = row.getOrNull(1)?.toString().orEmpty()
                    val phone = row.getOrNull(2)?.toString().orEmpty()
                    val email = row.getOrNull(3)?.toString().orEmpty()
                    val address = row.getOrNull(4)?.toString().orEmpty()
                    val points = row.getOrNull(5)?.toString()?.toIntOrNull() ?: 0
                    val createdAt = try {
                        val dateStr = row.getOrNull(6)?.toString().orEmpty()
                        dateFormat.parse(dateStr)?.time ?: System.currentTimeMillis()
                    } catch (e: Exception) {
                        System.currentTimeMillis()
                    }

                    if (name.isNotBlank()) {
                        list.add(Customer(id, name, phone, email, address, points, createdAt))
                    }
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching customers from Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }

    suspend fun fetchSpareParts(spreadsheetId: String): Result<List<SparePart>> = withContext(Dispatchers.IO) {
        try {
            val service = createSheetsService()
            val response = service.spreadsheets().values()
                .get(spreadsheetId, "$TAB_SPARE_PARTS!A2:H")
                .execute()

            val values = response.getValues() ?: emptyList()
            val list = mutableListOf<SparePart>()

            values.forEach { row ->
                if (row.size >= 2) {
                    val id = row.getOrNull(0)?.toString()?.toIntOrNull() ?: 0
                    val name = row.getOrNull(1)?.toString().orEmpty()
                    val sku = row.getOrNull(2)?.toString().orEmpty()
                    val stock = row.getOrNull(3)?.toString()?.toIntOrNull() ?: 0
                    val minStock = row.getOrNull(4)?.toString()?.toIntOrNull() ?: 5
                    val costPrice = row.getOrNull(5)?.toString()?.toDoubleOrNull() ?: 0.0
                    val sellPrice = row.getOrNull(6)?.toString()?.toDoubleOrNull() ?: 0.0
                    val location = row.getOrNull(7)?.toString().orEmpty()

                    if (name.isNotBlank()) {
                        list.add(SparePart(id, name, sku, stock, minStock, costPrice, sellPrice, location))
                    }
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching spare parts from Google Sheets", e)
            Result.failure(Exception(formatErrorMessage(e), e))
        }
    }
}

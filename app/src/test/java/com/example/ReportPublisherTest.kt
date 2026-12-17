package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CashDrawerMovement
import com.example.data.PaymentStatus
import com.example.data.RepairRecord
import com.example.data.SparePart
import com.example.data.Technician
import com.example.data.Transaction
import com.example.data.User
import com.example.data.WeeklyPayrollRecord
import com.example.data.tracking.ReportPublisher
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.model.RepairStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64
import java.util.Calendar
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReportPublisherTest {

    @Test
    fun buildAggregatedPayloadJson_excludesPiiAndVoidedAndMatchesSnapshot() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 13, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val todayTs = nowMillis - 3_600_000L
        val old450DaysTs = nowMillis - 450L * 86_400_000L

        val txValid = Transaction(
            id = 1,
            invoiceNumber = "INV-SECRET-999",
            repairRecordId = 10,
            customerId = 5,
            customerName = "Budi Santoso Rahasia",
            subtotal = 280_000.0,
            discount = 20_000.0,
            grandTotal = 260_000.0,
            paymentMethod = "E-Wallet",
            paidAmount = 260_000.0,
            itemsJson = """
                [
                  {"name":"Jasa Servis Ganti LCD","qty":1,"price":50000,"costPrice":0,"itemType":"service"},
                  {"name":"LCD OLED iPhone 13 Rahasia","qty":1,"price":200000,"costPrice":120000,"itemType":"sparepart"},
                  {"name":"Lem & Thermal Pad","qty":1,"price":30000,"costPrice":0,"itemType":"other"}
                ]
            """.trimIndent(),
            timestamp = todayTs,
            paymentStatus = PaymentStatus.LUNAS,
            isVoided = false
        )

        val txBon = Transaction(
            id = 2,
            invoiceNumber = "INV-BON-777",
            customerName = "Siti Piutang Rahasia",
            subtotal = 150_000.0,
            discount = 0.0,
            grandTotal = 150_000.0,
            paymentMethod = "Transfer",
            paidAmount = 50_000.0,
            itemsJson = """
                [
                  {"name":"Baterai Original Samsung","qty":1,"price":150000,"costPrice":90000,"itemType":"retail"}
                ]
            """.trimIndent(),
            timestamp = todayTs,
            paymentStatus = PaymentStatus.BON_PIUTANG,
            isVoided = false
        )

        val txVoided = Transaction(
            id = 3,
            invoiceNumber = "INV-VOID-000",
            customerName = "Voided User",
            subtotal = 999_000.0,
            discount = 0.0,
            grandTotal = 999_000.0,
            paymentMethod = "Tunai",
            paidAmount = 999_000.0,
            itemsJson = """[{"name":"Jasa Servis Void","qty":1,"price":999000,"costPrice":0,"itemType":"service"}]""",
            timestamp = todayTs,
            paymentStatus = PaymentStatus.LUNAS,
            isVoided = true
        )

        val txTooOld = Transaction(
            id = 4,
            invoiceNumber = "INV-OLD-450",
            customerName = "Old Customer",
            grandTotal = 100_000.0,
            paymentMethod = "Tunai",
            paidAmount = 100_000.0,
            itemsJson = """[{"name":"Jasa Servis Lama","qty":1,"price":100000,"costPrice":0,"itemType":"service"}]""",
            timestamp = old450DaysTs,
            isVoided = false
        )

        val repairActiveWithDp = RepairRecord(
            id = 10,
            customerId = 5,
            customerName = "Budi Santoso Rahasia",
            customerPhone = "081234567899",
            deviceModel = "iPhone 13",
            damageDescription = "LCD Pecah",
            status = RepairStatus.DIKERJAKAN,
            downPayment = 75_000.0,
            usedPartsJson = """[{"partId":1,"name":"LCD OLED iPhone 13 Rahasia","qty":1,"sellPrice":200000}]""",
            createdAt = todayTs,
            updatedAt = todayTs
        )

        val repairDone = RepairRecord(
            id = 11,
            customerId = 6,
            customerName = "Pelanggan Selesai",
            customerPhone = "089999888777",
            deviceModel = "Samsung A52",
            damageDescription = "Ganti Baterai",
            status = RepairStatus.SELESAI,
            downPayment = 25_000.0,
            createdAt = todayTs,
            updatedAt = todayTs,
            completedAt = todayTs
        )

        val repairCanceled = RepairRecord(
            id = 12,
            customerId = 7,
            customerName = "Pelanggan Batal",
            customerPhone = "085555444333",
            deviceModel = "Xiaomi",
            damageDescription = "Mati Total",
            status = RepairStatus.DIBATALKAN,
            downPayment = 50_000.0,
            createdAt = todayTs,
            updatedAt = todayTs
        )

        val txDp = Transaction(
            id = 5,
            invoiceNumber = "INV-DP-888",
            customerName = "Pelanggan DP Sebagian",
            subtotal = 100_000.0,
            discount = 10_000.0,
            grandTotal = 90_000.0,
            paymentMethod = "Kartu",
            paidAmount = 45_000.0,
            changeAmount = 5_000.0,
            itemsJson = """
                [
                  {"name":"Jasa Servis Port Charger","qty":1,"price":100000,"costPrice":0,"itemType":"service"}
                ]
            """.trimIndent(),
            timestamp = todayTs,
            paymentStatus = PaymentStatus.DP_SEBAGIAN,
            isVoided = false
        )

        val spareParts = listOf(
            SparePart(id = 1, name = "LCD OLED iPhone 13 Rahasia", stock = 5, minStock = 2, costPrice = 120_000.0),
            SparePart(id = 2, name = "Baterai Original Samsung", stock = 1, minStock = 3, costPrice = 90_000.0),
            SparePart(id = 3, name = "IC Power Mati Stok Rahasia", stock = 4, minStock = 1, costPrice = 50_000.0)
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test Store",
            transactions = listOf(txValid, txBon, txDp, txVoided, txTooOld),
            repairs = listOf(repairActiveWithDp, repairDone, repairCanceled),
            spareParts = spareParts,
            nowMillis = nowMillis,
            timeZone = tz
        )

        // Ensure zero PII or raw item names appear anywhere
        assertFalse(jsonText.contains("Budi Santoso Rahasia"))
        assertFalse(jsonText.contains("Siti Piutang Rahasia"))
        assertFalse(jsonText.contains("Pelanggan DP Sebagian"))
        assertFalse(jsonText.contains("081234567899"))
        assertFalse(jsonText.contains("089999888777"))
        assertFalse(jsonText.contains("INV-SECRET-999"))
        assertFalse(jsonText.contains("INV-BON-777"))
        assertFalse(jsonText.contains("INV-DP-888"))
        assertFalse(jsonText.contains("LCD OLED iPhone 13 Rahasia"))
        assertFalse(jsonText.contains("IC Power Mati Stok Rahasia"))

        val root = JSONObject(jsonText)
        assertEquals(1, root.getInt("v"))
        assertEquals(nowMillis, root.getLong("generatedAt"))
        assertEquals("FixPlus Test Store", root.getString("storeName"))

        val days = root.getJSONArray("days")
        assertEquals(1, days.length())
        val day = days.getJSONObject(0)
        assertEquals("2026-12-13", day.getString("date"))
        assertEquals(3, day.getInt("trxCount"))
        assertEquals(150_000.0, day.getDouble("revService"), 0.01)
        assertEquals(350_000.0, day.getDouble("revParts"), 0.01)
        assertEquals(30_000.0, day.getDouble("revOther"), 0.01)
        assertEquals(30_000.0, day.getDouble("discount"), 0.01)
        assertEquals(500_000.0, day.getDouble("netRevenue"), 0.01)
        assertEquals(210_000.0, day.getDouble("cogs"), 0.01)
        assertEquals(0.0, day.getDouble("expense"), 0.01)

        val byMethod = day.getJSONObject("byMethod")
        assertEquals(0.0, byMethod.getDouble("Tunai"), 0.01)
        // BON_PIUTANG: paidAmount (50k) - changeAmount (0) = 50k
        assertEquals(50_000.0, byMethod.getDouble("Transfer"), 0.01)
        // LUNAS: grandTotal (260k)
        assertEquals(260_000.0, byMethod.getDouble("E-Wallet"), 0.01)
        // DP_SEBAGIAN: paidAmount (45k) - changeAmount (5k) = 40k
        assertEquals(40_000.0, byMethod.getDouble("Kartu"), 0.01)

        assertEquals(3, day.getInt("repairsIn"))
        assertEquals(1, day.getInt("repairsDone"))
        assertEquals(1, day.getInt("repairsCanceled"))

        val snap = root.getJSONObject("snapshot")
        assertEquals(5 * 120_000.0 + 1 * 90_000.0 + 4 * 50_000.0, snap.getDouble("stockValue"), 0.01)
        assertEquals(1, snap.getInt("lowStockCount"))
        assertEquals(1, snap.getInt("deadStockCount"))
        assertEquals(100_000.0, snap.getDouble("receivablesTotal"), 0.01)
        assertEquals(1, snap.getInt("receivablesCount"))
        assertEquals(100_000.0, snap.getDouble("deferredDP"), 0.01)
    }

    @Test
    fun effectiveCashReceived_and_financialSummary_matchSharedAccountingFormulas() {
        val txLunas = Transaction(
            customerName = "Pelanggan Lunas",
            grandTotal = 200_000.0,
            paidAmount = 250_000.0,
            changeAmount = 50_000.0,
            paymentStatus = PaymentStatus.LUNAS
        )
        val txBon = Transaction(
            customerName = "Pelanggan Bon",
            grandTotal = 300_000.0,
            paidAmount = 100_000.0,
            changeAmount = 0.0,
            paymentStatus = PaymentStatus.BON_PIUTANG
        )
        val txDp = Transaction(
            customerName = "Pelanggan DP",
            grandTotal = 500_000.0,
            paidAmount = 200_000.0,
            changeAmount = 20_000.0,
            paymentStatus = PaymentStatus.DP_SEBAGIAN
        )
        val txUnderflow = Transaction(
            customerName = "Pelanggan Underflow",
            grandTotal = 100_000.0,
            paidAmount = 10_000.0,
            changeAmount = 20_000.0,
            paymentStatus = PaymentStatus.BON_PIUTANG
        )

        assertEquals(200_000.0, com.example.data.calculateEffectiveCashReceived(txLunas), 0.01)
        assertEquals(100_000.0, com.example.data.calculateEffectiveCashReceived(txBon), 0.01)
        assertEquals(180_000.0, com.example.data.calculateEffectiveCashReceived(txDp), 0.01)
        assertEquals(0.0, com.example.data.calculateEffectiveCashReceived(txUnderflow), 0.01)

        val summary = com.example.data.calculateTransactionsFinancialSummary(listOf(txLunas, txBon, txDp))
        // Net revenue equals sum of grandTotal across transactions
        assertEquals(1_000_000.0, summary.netRevenue, 0.01)
        assertEquals(summary.netRevenue - summary.cogs, summary.grossProfit, 0.01)
    }

    @Test
    fun encryptPayload_usesPbkdf2AndAes256GcmAndRoundTrips() {
        val sampleJson = """{"v":1,"storeName":"FixPlus","days":[],"snapshot":{"stockValue":1000}}"""
        val password = "RahasiaTokoMinimal10"

        val encrypted1 = ReportPublisher.encryptPayload(
            plaintextJson = sampleJson,
            password = password,
            iterations = 200_000
        )
        val encrypted2 = ReportPublisher.encryptPayload(
            plaintextJson = sampleJson,
            password = password,
            iterations = 200_000
        )

        val obj1 = JSONObject(encrypted1)
        val obj2 = JSONObject(encrypted2)

        assertEquals(1, obj1.getInt("v"))
        assertEquals("PBKDF2", obj1.getString("kdf"))
        assertEquals(200_000, obj1.getInt("iter"))
        assertNotEquals(obj1.getString("salt"), obj2.getString("salt"))
        assertNotEquals(obj1.getString("iv"), obj2.getString("iv"))
        assertFalse(encrypted1.contains(password))
        assertFalse(encrypted1.contains("FixPlus"))

        val saltBytes = Base64.getDecoder().decode(obj1.getString("salt"))
        val ivBytes = Base64.getDecoder().decode(obj1.getString("iv"))
        val ctBytes = Base64.getDecoder().decode(obj1.getString("ct"))
        assertEquals(16, saltBytes.size)
        assertEquals(12, ivBytes.size)

        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), saltBytes, obj1.getInt("iter"), 256)
        val keyBytes = factory.generateSecret(spec).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, ivBytes))
        val decrypted = String(cipher.doFinal(ctBytes), Charsets.UTF_8)

        assertEquals(sampleJson, decrypted)
    }

    @Test(expected = IllegalArgumentException::class)
    fun encryptPayload_rejectsShortPassword() {
        ReportPublisher.encryptPayload(
            plaintextJson = "{}",
            password = "short9"
        )
    }

    @Test
    fun localPasswordPreferenceIsIsolatedAndPersisted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val publisher = ReportPublisher(context)
        publisher.savePassword("SandiLaporanRahasia123")
        assertEquals("SandiLaporanRahasia123", publisher.loadPassword())
    }

    @Test
    fun buildReportHtml_containsRequiredOfflineSelfContainedFeatures() {
        val html = ReportPublisher.buildReportHtml()

        val htmlWithoutSvgNs = html.replace("http://www.w3.org/2000/svg", "")
        assertFalse(htmlWithoutSvgNs.contains("http://"))
        assertFalse(html.contains("https://"))
        assertFalse(html.contains("<script src"))
        assertFalse(html.contains("<link "))
        assertFalse(html.contains("localStorage"))
        assertFalse(html.contains("sessionStorage"))

        assert(html.contains("noindex"))
        assert(html.contains(ReportPublisher.REPORT_ACCENT_COLOR))
        assert(html.contains("prefers-color-scheme: dark"))
        assert(html.contains("@media print"))
        assert(html.contains(ReportPublisher.REPORT_JSON_FILE))
        assert(html.contains("cache: \"no-store\""))
        assert(html.contains("PBKDF2"))
        assert(html.contains("AES-GCM"))
        assert(html.contains(ReportPublisher.REPORT_LOCK_ERROR_MESSAGE))
        assert(html.contains("Hari ini"))
        assert(html.contains("7 hari"))
        assert(html.contains("Bulan ini"))
        assert(html.contains("Bulan lalu"))
        assert(html.contains("Kustom"))
        assert(html.contains("Ringkasan"))
        assert(html.contains("Laba Rugi"))
        assert(html.contains("Kas"))
        assert(html.contains("Servis"))
        assert(html.contains("Stok &amp; Piutang"))
        assert(html.contains("Belum dicatat"))
        assert(html.contains("Terakhir diterbitkan"))
        assert(html.contains("Gaji karyawan periode ini"))
        assert(html.contains("Gaji owner periode ini"))
        assert(html.contains("Laba setelah gaji owner (Laba Bersih - Gaji Owner)"))
    }

    @Test
    fun buildAggregatedPayloadJson_separatesEmployeeAndOwnerPayrollWithoutPiiOrDoubleCounting() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 16, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val weekBounds = EmployeePayrollCalculator.getWorkWeekBounds(nowMillis, tz)

        val users = listOf(
            User(id = 1, name = "Pemilik Rahasia", username = "owner@rahasia.id", role = "Admin", pin = "1111"),
            User(id = 2, name = "Kasir Rahasia", username = "kasir@rahasia.id", role = "Kasir", pin = "2222"),
            User(id = 3, name = "Teknisi Rahasia", username = "tech@rahasia.id", role = "Teknisi", pin = "3333")
        )
        val technicians = listOf(
            Technician(id = 10, name = "Pemilik Rahasia", userEmail = "owner@rahasia.id", dailyRate = 100_000.0),
            Technician(id = 11, name = "Kasir Rahasia", userEmail = "kasir@rahasia.id", dailyRate = 100_000.0),
            Technician(id = 12, name = "Teknisi Rahasia", userEmail = "tech@rahasia.id", dailyRate = 100_000.0)
        )
        val slips = listOf(
            WeeklyPayrollRecord(
                payrollCode = "PAY_1",
                weekCode = weekBounds.weekCode,
                weekStartMillis = weekBounds.weekStartMillis,
                weekEndMillis = weekBounds.weekEndMillis,
                technicianId = 10,
                technicianName = "Pemilik Rahasia",
                userEmail = "owner@rahasia.id",
                snapshotDailyRate = 100_000.0,
                snapshotPointValue = 2_000.0,
                snapshotTargetPoints = 50,
                snapshotTargetBonus = 50_000.0,
                presentDays = 0,
                lateDays = 0,
                paidLeaveDays = 0,
                unpaidLeaveDays = 0,
                absentDays = 0,
                totalPoints = 0,
                completedServicesCount = 0,
                baseSalary = 600_000.0,
                pointBonus = 0.0,
                targetBonus = 0.0,
                kasbonDeduction = 0.0,
                totalPay = 600_000.0,
                status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
                closedAt = nowMillis,
                paidAt = nowMillis
            ),
            WeeklyPayrollRecord(
                payrollCode = "PAY_2",
                weekCode = weekBounds.weekCode,
                weekStartMillis = weekBounds.weekStartMillis,
                weekEndMillis = weekBounds.weekEndMillis,
                technicianId = 11,
                technicianName = "Kasir Rahasia",
                userEmail = "kasir@rahasia.id",
                snapshotDailyRate = 100_000.0,
                snapshotPointValue = 2_000.0,
                snapshotTargetPoints = 50,
                snapshotTargetBonus = 50_000.0,
                presentDays = 5,
                lateDays = 0,
                paidLeaveDays = 0,
                unpaidLeaveDays = 0,
                absentDays = 1,
                totalPoints = 0,
                completedServicesCount = 0,
                baseSalary = 500_000.0,
                pointBonus = 0.0,
                targetBonus = 0.0,
                kasbonDeduction = 30_000.0,
                totalPay = 470_000.0,
                status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
                closedAt = nowMillis,
                paidAt = nowMillis
            ),
            WeeklyPayrollRecord(
                payrollCode = "PAY_3",
                weekCode = weekBounds.weekCode,
                weekStartMillis = weekBounds.weekStartMillis,
                weekEndMillis = weekBounds.weekEndMillis,
                technicianId = 12,
                technicianName = "Teknisi Rahasia",
                userEmail = "tech@rahasia.id",
                snapshotDailyRate = 100_000.0,
                snapshotPointValue = 2_000.0,
                snapshotTargetPoints = 50,
                snapshotTargetBonus = 50_000.0,
                presentDays = 5,
                lateDays = 0,
                paidLeaveDays = 0,
                unpaidLeaveDays = 0,
                absentDays = 1,
                totalPoints = 55,
                completedServicesCount = 3,
                baseSalary = 500_000.0,
                pointBonus = 110_000.0,
                targetBonus = 50_000.0,
                kasbonDeduction = 30_000.0,
                totalPay = 630_000.0,
                status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID,
                closedAt = nowMillis,
                paidAt = nowMillis
            )
        )
        // Same-week CashDrawerMovement "Gaji Owner" must NOT double count with the owner slip above
        val drawerMoves = listOf(
            CashDrawerMovement(
                id = 1,
                sessionCode = "SHIFT-1",
                type = "OUT",
                amount = 600_000.0,
                category = "Gaji Owner",
                createdBy = "Admin",
                createdAt = nowMillis
            )
        )

        val json = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = emptyList(),
            spareParts = emptyList(),
            nowMillis = nowMillis,
            timeZone = tz,
            weeklyPayrolls = slips,
            technicians = technicians,
            users = users,
            cashDrawerMovements = drawerMoves
        )

        assertFalse(json.contains("Pemilik Rahasia"))
        assertFalse(json.contains("Kasir Rahasia"))
        assertFalse(json.contains("Teknisi Rahasia"))
        assertFalse(json.contains("owner@rahasia.id"))

        val days = JSONObject(json).getJSONArray("days")
        assertEquals(1, days.length())
        val day = days.getJSONObject(0)
        assertEquals(1_100_000.0, day.getDouble("employeePayroll"), 0.01)
        assertEquals(600_000.0, day.getDouble("ownerPayroll"), 0.01)
        assertEquals(0.0, day.getDouble("expense"), 0.01)
    }
}

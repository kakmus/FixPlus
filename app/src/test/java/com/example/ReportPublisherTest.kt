package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
import com.example.data.tracking.ReportPublisher
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.PayrollCalculationInput
import com.example.domain.model.RepairStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Date
import java.util.Locale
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

        // Ensure zero phone numbers, transaction-only customer names, or invoices appear anywhere
        assertFalse(jsonText.contains("Siti Piutang Rahasia"))
        assertFalse(jsonText.contains("Pelanggan DP Sebagian"))
        assertFalse(jsonText.contains("081234567899"))
        assertFalse(jsonText.contains("089999888777"))
        assertFalse(jsonText.contains("085555444333"))
        assertFalse(jsonText.contains("INV-SECRET-999"))
        assertFalse(jsonText.contains("INV-BON-777"))
        assertFalse(jsonText.contains("INV-DP-888"))

        val root = JSONObject(jsonText)
        assertEquals(1, root.getInt("v"))
        assertEquals(nowMillis, root.getLong("generatedAt"))
        assertEquals("FixPlus Test Store", root.getString("storeName"))

        // Cost price and unused stock items must ONLY reside in encrypted inventoryData (never in days/snapshot/serviceTickets)
        val nonInvJson = JSONObject(jsonText).apply { remove("inventoryData") }.toString()
        assertFalse(nonInvJson.contains("IC Power Mati Stok Rahasia"))
        assertFalse(nonInvJson.contains("\"costPrice\""))
        val encrypted = ReportPublisher.encryptPayload(jsonText, "rahasia12345")
        assertFalse(encrypted.contains("IC Power Mati Stok Rahasia"))
        assertFalse(encrypted.contains("costPrice"))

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
        assertFalse(html.contains("""data-period="7d""""))
        assert(html.contains("""data-period="week""""))
        assert(html.contains("Minggu ini"))
        assert(html.contains("""data-period="prev_week""""))
        assert(html.contains("Minggu lalu"))
        assert(html.contains("getWorkWeekBoundsForKey"))
        assert(html.contains("isSundayDateKey"))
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
        assertFalse(json.contains("owner@rahasia.id"))
        assertFalse(json.contains("tech@rahasia.id"))

        val days = JSONObject(json).getJSONArray("days")
        assertEquals(1, days.length())
        val day = days.getJSONObject(0)
        assertEquals(1_100_000.0, day.getDouble("employeePayroll"), 0.01)
        assertEquals(600_000.0, day.getDouble("ownerPayroll"), 0.01)
        assertEquals(0.0, day.getDouble("expense"), 0.01)
    }

    @Test
    fun buildAggregatedPayloadJson_includesBreakdownV2SegmentsZeroCostAndCashSessions() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 18, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val todayTs = nowMillis - 3_600_000L
        val oldTs = nowMillis - 450L * 86_400_000L

        val txService = Transaction(
            id = 1,
            invoiceNumber = "INV-SVC-1",
            customerName = "Cust 1",
            subtotal = 300_000.0,
            discount = 10_000.0,
            grandTotal = 290_000.0,
            paymentMethod = "Tunai",
            paidAmount = 290_000.0,
            itemsJson = """
                [
                  {"name":"Jasa","qty":1,"price":50000,"costPrice":0,"itemType":"service"},
                  {"name":"Part A","qty":1,"price":200000,"costPrice":120000,"itemType":"sparepart"},
                  {"name":"Part Luar","qty":2,"price":25000,"costPrice":0,"itemType":"external_sparepart"}
                ]
            """.trimIndent(),
            timestamp = todayTs,
            paymentStatus = PaymentStatus.LUNAS,
            isVoided = false
        )
        val txRetail = Transaction(
            id = 2,
            invoiceNumber = "INV-RET-1",
            customerName = "Cust 2",
            subtotal = 100_000.0,
            discount = 0.0,
            grandTotal = 100_000.0,
            paymentMethod = "Transfer",
            paidAmount = 100_000.0,
            itemsJson = """
                [
                  {"name":"Kabel","qty":2,"price":50000,"costPrice":30000,"itemType":"retail"}
                ]
            """.trimIndent(),
            timestamp = todayTs,
            paymentStatus = PaymentStatus.LUNAS,
            isVoided = false
        )
        val txVoid = Transaction(
            id = 3,
            invoiceNumber = "INV-VOID-1",
            customerName = "Cust 3",
            grandTotal = 500_000.0,
            itemsJson = """[{"name":"Void Item","qty":1,"price":500000,"costPrice":0,"itemType":"retail"}]""",
            timestamp = todayTs,
            isVoided = true
        )

        val sessionOpen = CashDrawerSession(
            id = 1,
            sessionCode = "SHF-OPEN",
            status = "OPEN",
            openedBy = "Kasir Pagi",
            openedByEmail = "secret-open@example.com",
            openedAt = todayTs,
            openingCash = 200_000.0,
            openingNotes = "Catatan Rahasia Buka"
        )
        val sessionClosed = CashDrawerSession(
            id = 2,
            sessionCode = "SHF-CLOSED",
            status = "CLOSED",
            openedBy = "Kasir Pagi",
            openedByEmail = "secret-closed@example.com",
            openedAt = todayTs - 7_200_000L,
            openingCash = 100_000.0,
            closedBy = "Kasir Sore",
            closedAt = todayTs - 3_600_000L,
            expectedCash = 300_000.0,
            actualCash = 290_000.0,
            discrepancy = -10_000.0,
            closingNotes = "Catatan Rahasia Tutup"
        )
        val sessionOld = CashDrawerSession(
            id = 3,
            sessionCode = "SHF-OLD",
            status = "CLOSED",
            openedBy = "Kasir Lama",
            openedAt = oldTs,
            openingCash = 50_000.0
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = listOf(txService, txRetail, txVoid),
            repairs = emptyList(),
            spareParts = emptyList(),
            nowMillis = nowMillis,
            timeZone = tz,
            cashDrawerSessions = listOf(sessionOpen, sessionClosed, sessionOld)
        )

        assertFalse(jsonText.contains("secret-open@example.com"))
        assertFalse(jsonText.contains("secret-closed@example.com"))
        assertFalse(jsonText.contains("Catatan Rahasia Buka"))
        assertFalse(jsonText.contains("Catatan Rahasia Tutup"))
        assertFalse(jsonText.contains("SHF-OLD"))

        val root = JSONObject(jsonText)
        val day = root.getJSONArray("days").getJSONObject(0)
        assertEquals(2, day.getInt("trxCount"))
        assertEquals(50_000.0, day.getDouble("revService"), 0.01)
        assertEquals(0.0, day.getDouble("costService"), 0.01)
        assertEquals(250_000.0, day.getDouble("revPartsService"), 0.01)
        assertEquals(120_000.0, day.getDouble("costPartsService"), 0.01)
        assertEquals(100_000.0, day.getDouble("revRetail"), 0.01)
        assertEquals(60_000.0, day.getDouble("costRetail"), 0.01)
        assertEquals(180_000.0, day.getDouble("totalCost"), 0.01)
        assertEquals(390_000.0, day.getDouble("netRevenue"), 0.01)
        assertEquals(1, day.getInt("serviceTxCount"))
        assertEquals(290_000.0, day.getDouble("serviceTxRev"), 0.01)
        assertEquals(120_000.0, day.getDouble("serviceTxCost"), 0.01)
        assertEquals(1, day.getInt("retailTxCount"))
        assertEquals(100_000.0, day.getDouble("retailTxRev"), 0.01)
        assertEquals(60_000.0, day.getDouble("retailTxCost"), 0.01)
        assertEquals(1, day.getInt("zeroCostPartCount"))
        assertEquals(2, day.getInt("zeroCostPartQty"))

        val sessions = root.getJSONArray("cashSessions")
        assertEquals(2, sessions.length())
        assertEquals("SHF-OPEN", sessions.getJSONObject(0).getString("sessionCode"))
        assertEquals("SHF-CLOSED", sessions.getJSONObject(1).getString("sessionCode"))
        assertEquals(-10_000.0, sessions.getJSONObject(1).getDouble("discrepancy"), 0.01)

        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("class=\"chip-btn active\" data-period=\"today\""))
        assert(html.contains("period: \"today\""))
        assert(html.contains("Jasa, Part Servis & Barang"))
        assert(html.contains("Transaksi Servis vs Sparepart"))
        assert(html.contains("Kas Laci per Shift"))
        assert(html.contains("Banding Tanggal Sama Bulan Lalu"))
        assert(html.contains("Grafik & Tabel 12 Bulan Terakhir"))
        assert(html.contains("kpi-meta"))
        assert(html.contains("Tertinggi"))
        assert(html.contains("Terendah"))
        assert(html.contains("Rata-rata/hari"))
        assert(html.contains("Hanya hari ada transaksi"))
        assert(html.contains("Lebih terbesar"))
        assert(html.contains("Kurang terbesar"))
        assert(html.contains("Rata-rata/shift"))
        assert(html.contains("Bulan lalu ("))
        assert(html.contains("bounds.start === bounds.end"))
    }

    @Test
    fun buildAggregatedPayloadJson_includesServiceSnapshotTrendsAndBrandNormalization() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val dayMs = 86_400_000L

        val repairs = listOf(
            RepairRecord(
                id = 1, customerId = 1, customerName = "Andi Tua", customerPhone = "081111111111",
                deviceModel = "Redmi Note 12", damageDescription = "LCD pecah",
                status = RepairStatus.MENUNGGU_SPAREPART, jenisServis = "Ganti LCD",
                isWarrantyClaim = true, createdAt = nowMillis - 6 * dayMs, updatedAt = nowMillis - 5 * dayMs
            ),
            RepairRecord(
                id = 2, customerId = 2, customerName = "Beni Overdue", customerPhone = "082222222222",
                deviceModel = "Poco X5 Pro", damageDescription = "Mati total",
                status = RepairStatus.KONFIRMASI, jenisServis = "Mati total",
                createdAt = nowMillis - 4 * dayMs, updatedAt = nowMillis - 3 * dayMs
            ),
            RepairRecord(
                id = 3, customerId = 3, customerName = "Citra Baru", customerPhone = "083333333333",
                deviceModel = "Xiaomi 13T", damageDescription = "Baterai kembung",
                status = RepairStatus.ANTRI, jenisServis = "Ganti baterai",
                createdAt = nowMillis - 2 * dayMs, updatedAt = nowMillis - 2 * dayMs
            ),
            RepairRecord(
                id = 4, customerId = 4, customerName = "Dedi Diagnosa", customerPhone = "084444444444",
                deviceModel = "Samsung A54", damageDescription = "Cas longgar",
                status = RepairStatus.DIAGNOSA, createdAt = nowMillis - 5 * dayMs, updatedAt = nowMillis - 5 * dayMs
            ),
            RepairRecord(
                id = 5, customerId = 5, customerName = "Eka Disetujui", customerPhone = "085555555555",
                deviceModel = "iPhone 13", damageDescription = "Kamera buram",
                status = RepairStatus.DISETUJUI, createdAt = nowMillis - 1 * dayMs, updatedAt = nowMillis - 1 * dayMs
            ),
            RepairRecord(
                id = 6, customerId = 6, customerName = "Fajar Keenam", customerPhone = "086666666666",
                deviceModel = "Oppo Reno 8", damageDescription = "Speaker mati",
                status = RepairStatus.DIKERJAKAN, createdAt = nowMillis - 3_600_000L, updatedAt = nowMillis - 3_600_000L
            ),
            RepairRecord(
                id = 7, customerId = 7, customerName = "Gita Selesai", customerPhone = "087777777777",
                deviceModel = "Vivo V29", damageDescription = "Ganti baterai",
                status = RepairStatus.SELESAI, jenisServis = "Ganti baterai",
                createdAt = nowMillis - 2 * dayMs, completedAt = nowMillis - dayMs, updatedAt = nowMillis - dayMs
            )
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = repairs,
            spareParts = emptyList(),
            nowMillis = nowMillis,
            timeZone = tz
        )

        // Never include customer phone numbers
        assertFalse(jsonText.contains("081111111111"))
        assertFalse(jsonText.contains("082222222222"))
        assertFalse(jsonText.contains("083333333333"))
        assertFalse(jsonText.contains("084444444444"))
        assertFalse(jsonText.contains("085555555555"))
        assertFalse(jsonText.contains("086666666666"))
        assertFalse(jsonText.contains("087777777777"))
        // Non-active customer must not be in oldestActive
        val root = JSONObject(jsonText)
        val sSnap = root.getJSONObject("serviceSnapshot")
        assertFalse(sSnap.getJSONArray("oldestActive").toString().contains("Gita Selesai"))
        assertEquals(6, sSnap.getInt("activeCount"))
        assertEquals(3, sSnap.getInt("overdueCount")) // 6d, 5d, 4d (> 3 days)
        assertEquals(1, sSnap.getInt("waitingPartsCount"))
        assertEquals(1, sSnap.getInt("waitingConfirmCount"))
        assertEquals(1, sSnap.getInt("unpickedCount"))
        assertEquals(1, sSnap.getInt("queueAntriCount"))

        val oldest = sSnap.getJSONArray("oldestActive")
        assertEquals(5, oldest.length())
        assertEquals("Andi Tua", oldest.getJSONObject(0).getString("customerName"))
        assertEquals(6, oldest.getJSONObject(0).getInt("ageDays"))
        assertFalse(oldest.getJSONObject(0).has("customerPhone"))
        assertEquals("Dedi Diagnosa", oldest.getJSONObject(1).getString("customerName"))
        assertEquals("Beni Overdue", oldest.getJSONObject(2).getString("customerName"))

        // Check Xiaomi brand normalization across Redmi, Poco, Xiaomi
        val brandTotals = mutableMapOf<String, Int>()
        var warrantyTotal = 0
        var durSum = 0L
        var durCnt = 0
        val days = root.getJSONArray("days")
        for (i in 0 until days.length()) {
            val d = days.getJSONObject(i)
            warrantyTotal += d.getInt("repairsWarranty")
            durSum += d.getLong("repairDurationSumMs")
            durCnt += d.getInt("repairDurationCount")
            val byBrand = d.getJSONObject("byBrand")
            byBrand.keys().forEach { k ->
                brandTotals[k] = (brandTotals[k] ?: 0) + byBrand.getInt(k)
            }
        }
        assertEquals(3, brandTotals["Xiaomi"])
        assertEquals(1, brandTotals["Samsung"])
        assertEquals(1, brandTotals["iPhone"])
        assertEquals(1, warrantyTotal)
        assertEquals(1, durCnt)
        assertEquals(dayMs, durSum)

        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("OVERLOAD"))
        assert(html.contains("PADAT"))
        assert(html.contains("NORMAL"))
        assert(html.contains("SEPI"))
        assert(html.contains("Tren Masuk vs Selesai per Hari"))
        assert(html.contains("Status Aktif Saat Ini"))
        assert(html.contains("Jenis Servis Terbanyak"))
        assert(html.contains("Merk HP Terbanyak"))
        assert(html.contains("5 Unit Aktif Tertua"))
        assert(html.contains("Aktivitas Servis Harian"))
        assert(html.contains("svc-detail-panel"))
        assert(html.contains("svc-detail-search"))
        assert(html.contains("Jumlah per Tipe"))
        assert(html.contains("makeCardClickable"))
        assert(html.contains("serviceTickets"))

        val tickets = root.getJSONArray("serviceTickets")
        assertEquals(7, tickets.length())
        // Verify oldest-first sorting and zero phone/IMEI fields
        for (i in 0 until tickets.length()) {
            val t = tickets.getJSONObject(i)
            assertFalse(t.has("customerPhone"))
            assertFalse(t.has("serialOrImei"))
            if (i > 0) {
                assert(t.getLong("createdAt") >= tickets.getJSONObject(i - 1).getLong("createdAt"))
            }
        }
        val tList = (0 until tickets.length()).map { tickets.getJSONObject(it) }
        assertEquals(sSnap.getInt("activeCount"), tList.count { it.getBoolean("isActive") })
        assertEquals(sSnap.getInt("overdueCount"), tList.count { it.getBoolean("isOverdue") })
        assertEquals(sSnap.getInt("waitingPartsCount"), tList.count { it.getBoolean("isActive") && it.getString("status") == "MENUNGGU_SPAREPART" })
        assertEquals(sSnap.getInt("waitingConfirmCount"), tList.count { it.getBoolean("isActive") && it.getString("status") == "KONFIRMASI" })
        assertEquals(sSnap.getInt("unpickedCount"), tList.count { it.getString("status") == "SELESAI" })
        assertEquals(sSnap.getInt("queueAntriCount"), tList.count { it.getBoolean("isActive") && it.getString("status") == "ANTRI" })
        assertEquals(warrantyTotal, tList.count { it.getBoolean("isWarrantyClaim") && it.getString("createdDate").isNotEmpty() })
        assertEquals(durCnt, tList.count { it.getBoolean("hasDuration") && it.getString("doneDate").isNotEmpty() })
        assertEquals(brandTotals["Xiaomi"], tList.count { it.getString("brand") == "Xiaomi" && it.getString("createdDate").isNotEmpty() })
    }

    @Test
    fun buildAggregatedPayloadJson_computesStageStatsAndWaitingPartHistory() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val hourMs = 3_600_000L

        val h1 = """
            [
              {"status":"ANTRI","at":${nowMillis - 20 * hourMs},"by":"Admin"},
              {"status":"DIAGNOSA","at":${nowMillis - 18 * hourMs},"by":"Teknisi"},
              {"status":"KONFIRMASI","at":${nowMillis - 16 * hourMs},"by":"Teknisi"},
              {"status":"DISETUJUI","at":${nowMillis - 12 * hourMs},"by":"Admin"},
              {"status":"DIKERJAKAN","at":${nowMillis - 10 * hourMs},"by":"Teknisi"},
              {"status":"MENUNGGU_SPAREPART","at":${nowMillis - 8 * hourMs},"by":"Teknisi"},
              {"status":"SELESAI","at":${nowMillis - 3 * hourMs},"by":"Teknisi"},
              {"status":"DIAMBIL","at":${nowMillis - 1 * hourMs},"by":"Kasir"}
            ]
        """.trimIndent()
        val h2 = """
            [
              {"status":"ANTRI","at":${nowMillis - 6 * hourMs},"by":"Admin"},
              {"status":"MENUNGGU_SPAREPART","at":${nowMillis - 4 * hourMs},"by":"Teknisi"}
            ]
        """.trimIndent()
        val h3 = """
            [
              {"status":"ANTRI","at":${nowMillis - 5 * hourMs},"by":"Admin"},
              {"status":"MENUNGGU_SPAREPART","at":${nowMillis - 2 * hourMs},"by":"Teknisi"}
            ]
        """.trimIndent()

        val repairs = listOf(
            RepairRecord(
                id = 1, customerId = 1, customerName = "A", customerPhone = "0811",
                deviceModel = "Redmi Note 11", damageDescription = "LCD",
                status = RepairStatus.DIAMBIL,
                createdAt = nowMillis - 20 * hourMs,
                completedAt = nowMillis - 3 * hourMs,
                pickedUpAt = nowMillis - 1 * hourMs,
                updatedAt = nowMillis - 1 * hourMs,
                statusHistoryJson = h1
            ),
            RepairRecord(
                id = 2, customerId = 2, customerName = "B", customerPhone = "0822",
                deviceModel = "Samsung A52", damageDescription = "LCD",
                status = RepairStatus.MENUNGGU_SPAREPART,
                waitingPartName = "LCD Redmi Note 11",
                createdAt = nowMillis - 6 * hourMs,
                updatedAt = nowMillis - 4 * hourMs,
                statusHistoryJson = h2
            ),
            RepairRecord(
                id = 3, customerId = 3, customerName = "C", customerPhone = "0833",
                deviceModel = "Poco X5", damageDescription = "LCD",
                status = RepairStatus.MENUNGGU_SPAREPART,
                waitingPartName = "lcd redmi note 11",
                createdAt = nowMillis - 5 * hourMs,
                updatedAt = nowMillis - 2 * hourMs,
                statusHistoryJson = h3
            )
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = repairs,
            spareParts = emptyList(),
            nowMillis = nowMillis,
            timeZone = tz
        )
        assertFalse(jsonText.contains("0811"))
        assertFalse(jsonText.contains("0822"))
        assertFalse(jsonText.contains("0833"))

        val root = JSONObject(jsonText)
        val stageStats = root.getJSONObject("serviceSnapshot").getJSONObject("stageStats")
        // antri_check: r1=(2+2)=4h, r2=2h, r3=3h => sum 9h, count 3
        assertEquals(9 * hourMs, stageStats.getJSONObject("antri_check").getLong("sumMs"))
        assertEquals(3, stageStats.getJSONObject("antri_check").getInt("count"))
        // waiting_confirm: r1=4h, count 1
        assertEquals(4 * hourMs, stageStats.getJSONObject("waiting_confirm").getLong("sumMs"))
        assertEquals(1, stageStats.getJSONObject("waiting_confirm").getInt("count"))
        // process: r1=(2+2)=4h, count 1
        assertEquals(4 * hourMs, stageStats.getJSONObject("process").getLong("sumMs"))
        assertEquals(1, stageStats.getJSONObject("process").getInt("count"))
        // waiting_parts: r1=5h, r2=4h (ongoing), r3=2h (ongoing) => sum 11h, count 3
        assertEquals(11 * hourMs, stageStats.getJSONObject("waiting_parts").getLong("sumMs"))
        assertEquals(3, stageStats.getJSONObject("waiting_parts").getInt("count"))
        // ready_pickup: r1 = 2h (SELESAI -> pickedUpAt)
        assertEquals(2 * hourMs, stageStats.getJSONObject("ready_pickup").getLong("sumMs"))
        assertEquals(1, stageStats.getJSONObject("ready_pickup").getInt("count"))

        val tickets = root.getJSONArray("serviceTickets")
        assertEquals(3, tickets.length())
        val t1Hist = tickets.getJSONObject(0).getJSONArray("history")
        assertEquals(8, t1Hist.length())
        assertFalse(t1Hist.getJSONObject(0).has("by"))
        assertEquals("LCD Redmi Note 11", tickets.getJSONObject(1).getString("waitingPartName"))
        assertEquals("lcd redmi note 11", tickets.getJSONObject(2).getString("waitingPartName"))

        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("Macetnya di Tahap Mana"))
        assert(html.contains("Sparepart Penyebab Macet"))
        assert(html.contains("Belum ada data"))
        assert(html.contains("computePreviousEndIssueCounts"))
        assert(html.contains("waiting_part"))
    }

    @Test
    fun buildAggregatedPayloadJson_usesCompletedAtOrPickedUpAtNeverUpdatedAt() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val dayMs = 86_400_000L
        val todayTs = nowMillis - 3_600_000L
        val yesterdayTs = nowMillis - dayMs

        val repairs = listOf(
            // completedAt set -> counted on yesterday, NOT updatedAt (today)
            RepairRecord(
                id = 1, customerId = 1, customerName = "Comp", customerPhone = "081",
                deviceModel = "Samsung A14", damageDescription = "LCD",
                status = RepairStatus.DIAMBIL,
                createdAt = yesterdayTs,
                completedAt = yesterdayTs + 1000L,
                pickedUpAt = todayTs,
                updatedAt = todayTs
            ),
            // completedAt null, pickedUpAt set -> fallback to pickedUpAt (today)
            RepairRecord(
                id = 2, customerId = 2, customerName = "Picked", customerPhone = "082",
                deviceModel = "Oppo A58", damageDescription = "Baterai",
                status = RepairStatus.DIAMBIL,
                createdAt = yesterdayTs,
                completedAt = null,
                pickedUpAt = todayTs,
                updatedAt = yesterdayTs
            ),
            // both null, updatedAt set -> MUST NOT be counted, increments missingDoneDateCount
            RepairRecord(
                id = 3, customerId = 3, customerName = "Missing", customerPhone = "083",
                deviceModel = "Vivo Y27", damageDescription = "Charger",
                status = RepairStatus.SELESAI,
                createdAt = yesterdayTs,
                completedAt = null,
                pickedUpAt = null,
                updatedAt = todayTs
            )
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = repairs,
            spareParts = emptyList(),
            nowMillis = nowMillis,
            timeZone = tz
        )
        val root = JSONObject(jsonText)
        assertEquals(1, root.getJSONObject("serviceSnapshot").getInt("missingDoneDateCount"))

        val days = root.getJSONArray("days")
        val doneByDate = mutableMapOf<String, Int>()
        for (i in 0 until days.length()) {
            val d = days.getJSONObject(i)
            doneByDate[d.getString("date")] = d.getInt("repairsDone")
        }
        assertEquals(1, doneByDate["2026-12-19"])
        assertEquals(1, doneByDate["2026-12-20"])

        val tickets = root.getJSONArray("serviceTickets")
        val tMap = (0 until tickets.length()).associateBy { tickets.getJSONObject(it).getString("customerName") }
        assertEquals("2026-12-19", tickets.getJSONObject(tMap["Comp"]!!).getString("doneDate"))
        assertEquals("2026-12-20", tickets.getJSONObject(tMap["Picked"]!!).getString("doneDate"))
        assertEquals("", tickets.getJSONObject(tMap["Missing"]!!).getString("doneDate"))

        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("dari unit masuk periode ini"))
        assert(html.contains("dari periode sebelumnya"))
        assert(html.contains("unit tanpa tanggal selesai"))
        assert(html.contains("Math.min(100"))
    }

    @Test
    fun buildAggregatedPayloadJson_ticketDetailIncludesRequestedFieldsWithoutPhoneOrCost() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val repair = RepairRecord(
            id = 1,
            customerId = 1,
            customerName = "Rina",
            customerPhone = "081299998888",
            deviceModel = "iPhone 13",
            serialOrImei = "356789012345678",
            damageDescription = "Layar retak",
            status = RepairStatus.DIKERJAKAN,
            jenisServis = "Ganti LCD",
            technicianName = "Budi",
            serviceFee = 100_000.0,
            usedPartsJson = """[{"partId":9,"name":"LCD OLED","qty":1,"sellPrice":500000,"costPrice":320000}]""",
            totalPrice = 600_000.0,
            finalPrice = 580_000.0,
            downPayment = 200_000.0,
            notes = "Cek TrueTone",
            createdAt = nowMillis - 86_400_000L,
            completedAt = nowMillis - 3_600_000L,
            pickedUpAt = null,
            updatedAt = nowMillis
        )
        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = listOf(repair),
            spareParts = emptyList(),
            nowMillis = nowMillis,
            timeZone = tz
        )
        assertFalse(jsonText.contains("081299998888"))
        assertFalse(jsonText.contains("costPrice"))
        assertFalse(jsonText.contains("320000"))

        val root = JSONObject(jsonText)
        val t = root.getJSONArray("serviceTickets").getJSONObject(0)
        assertEquals("356789012345678", t.getString("imei"))
        assertEquals("Ganti LCD", t.getString("jenisServis"))
        assertEquals(100_000.0, t.getDouble("serviceFee"), 0.01)
        assertEquals(580_000.0, t.getDouble("totalPrice"), 0.01)
        assertEquals(200_000.0, t.getDouble("downPayment"), 0.01)
        assertEquals("Cek TrueTone", t.getString("notes"))
        val p = t.getJSONArray("parts").getJSONObject(0)
        assertEquals("LCD OLED", p.getString("name"))
        assertEquals(500_000.0, p.getDouble("sellPrice"), 0.01)
        assertFalse(p.has("costPrice"))

        val o = root.getJSONObject("serviceSnapshot").getJSONArray("oldestActive").getJSONObject(0)
        assertEquals("356789012345678", o.getString("imei"))
        assertFalse(o.has("customerPhone"))
        assertFalse(o.getJSONArray("parts").getJSONObject(0).has("costPrice"))

        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("buildTicketDetailView"))
        assert(html.contains("← Kembali"))
        assert(html.contains("serviceDetailSavedScrollY"))
        assert(html.contains("oldestSavedScrollY"))
        assert(html.contains("ticket-detail-box"))
    }

    @Test
    fun buildAggregatedPayloadJson_teknisiTabUsesPayrollCalculatorWithoutPhoneOrPin() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        // Wednesday 2026-12-30 10:30 WIB
        val nowMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 30, 10, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tueMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 29, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 28, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val joinedMillis = Calendar.getInstance(tz).apply {
            set(2025, Calendar.JUNE, 1, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val techBudi = Technician(
            id = 1,
            name = "Budi Teknisi",
            phone = "081122334455",
            userEmail = "budi.rahasia@example.com",
            dailyRate = 100_000.0
        )
        val techAndi = Technician(
            id = 2,
            name = "Andi Teknisi",
            phone = "082233445566",
            userEmail = "andi.rahasia@example.com",
            dailyRate = 80_000.0
        )
        val techAdmin = Technician(
            id = 3,
            name = "Bos Owner",
            phone = "089988776655",
            userEmail = "owner@example.com",
            dailyRate = 200_000.0
        )
        val techNonaktif = Technician(
            id = 4,
            name = "Ex Teknisi",
            phone = "087766554433",
            userEmail = "ex@example.com",
            dailyRate = 90_000.0
        )

        val users = listOf(
            User(id = 10, name = "Budi Teknisi", username = "budi.rahasia@example.com", role = "Teknisi", pin = "HASHED_PIN_BUDI_999", salt = "SALT_BUDI_888", isActive = true, createdAt = joinedMillis),
            User(id = 11, name = "Andi Teknisi", username = "andi.rahasia@example.com", role = "Teknisi", pin = "HASHED_PIN_ANDI_777", salt = "SALT_ANDI_666", isActive = true, createdAt = joinedMillis),
            User(id = 12, name = "Bos Owner", username = "owner@example.com", role = "Admin", pin = "HASHED_PIN_ADMIN", salt = "SALT_ADMIN", isActive = true, createdAt = joinedMillis),
            User(id = 13, name = "Ex Teknisi", username = "ex@example.com", role = "Teknisi", pin = "HASHED_PIN_EX", salt = "SALT_EX", isActive = false, createdAt = joinedMillis)
        )

        val cfg = PayrollConfig(pointValue = 2_000.0, targetPoints = 50, targetBonusAmount = 50_000.0)

        val repairs = listOf(
            // Completed normal repair for Budi (today)
            RepairRecord(
                id = 1, customerId = 1, customerName = "C1", customerPhone = "0800001",
                deviceModel = "iPhone 12", damageDescription = "LCD", status = RepairStatus.SELESAI,
                technicianId = 1, technicianName = "Budi Teknisi", jenisServis = "Ganti LCD",
                awardedPoints = 30, pointsAwardedAt = nowMillis, createdAt = monMillis, completedAt = nowMillis, updatedAt = nowMillis
            ),
            // Warranty repair for Budi (must be 0 points!)
            RepairRecord(
                id = 2, customerId = 2, customerName = "C2", customerPhone = "0800002",
                deviceModel = "Samsung A52", damageDescription = "Garansi", status = RepairStatus.DIAMBIL,
                technicianId = 1, technicianName = "Budi Teknisi", jenisServis = "Ganti LCD",
                isWarrantyClaim = true, awardedPoints = 25, pointsAwardedAt = tueMillis, createdAt = monMillis, completedAt = null, pickedUpAt = tueMillis, updatedAt = nowMillis
            ),
            // Completed repair missing both completedAt & pickedUpAt -> must be excluded from date-based completion
            RepairRecord(
                id = 3, customerId = 3, customerName = "C3", customerPhone = "0800003",
                deviceModel = "Oppo A5", damageDescription = "Baterai", status = RepairStatus.SELESAI,
                technicianId = 2, technicianName = "Andi Teknisi", jenisServis = "Ganti Baterai",
                awardedPoints = 20, createdAt = monMillis, completedAt = null, pickedUpAt = null, updatedAt = nowMillis
            ),
            // Active overdue repair held by Budi (> 3 days)
            RepairRecord(
                id = 4, customerId = 4, customerName = "C4", customerPhone = "0800004",
                deviceModel = "Redmi Note 12", damageDescription = "Mati", status = RepairStatus.DIKERJAKAN,
                technicianId = 1, technicianName = "Budi Teknisi", jenisServis = "IC Power",
                createdAt = nowMillis - (5L * 86_400_000L), updatedAt = nowMillis
            )
        )

        val attendances = listOf(
            // Budi present Mon, Tue, and late Wed (today)
            EmployeeAttendance(id = 1, attendanceCode = "A1", technicianId = 1, technicianName = "Budi Teknisi", userEmail = "budi.rahasia@example.com", dateKey = "2026-12-28", weekCode = "W-2026-12-28", checkInAt = monMillis, status = "HADIR"),
            EmployeeAttendance(id = 2, attendanceCode = "A2", technicianId = 1, technicianName = "Budi Teknisi", userEmail = "budi.rahasia@example.com", dateKey = "2026-12-29", weekCode = "W-2026-12-28", checkInAt = tueMillis, status = "HADIR"),
            EmployeeAttendance(id = 3, attendanceCode = "A3", technicianId = 1, technicianName = "Budi Teknisi", userEmail = "budi.rahasia@example.com", dateKey = "2026-12-30", weekCode = "W-2026-12-28", checkInAt = nowMillis, isLate = true, lateMinutes = 20, status = "TERLAMBAT")
            // Andi has NO attendance on Mon & Tue (shop was open!) -> inferred ALPHA for 2026-12-28 & 2026-12-29; BELUM today
        )

        val requests = listOf(
            EmployeeRequest(
                id = 1, requestCode = "REQ-IZIN-1", technicianId = 2, technicianName = "Andi Teknisi",
                userEmail = "andi.rahasia@example.com", type = EmployeePayrollCalculator.REQUEST_TYPE_LEAVE,
                status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
                startDateKey = "2026-12-30", endDateKey = "2026-12-30", isPaidLeave = false
            )
        )

        val prevWeekStart = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 21, 0, 0, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val prevWeekEnd = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 26, 23, 59, 59); set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        val closedSlip = WeeklyPayrollRecord(
            id = 1, payrollCode = "PAY_W-2026-12-21_budi", weekCode = "W-2026-12-21",
            weekStartMillis = prevWeekStart, weekEndMillis = prevWeekEnd,
            technicianId = 1, technicianName = "Budi Teknisi", userEmail = "budi.rahasia@example.com",
            snapshotDailyRate = 100_000.0, snapshotPointValue = 2_000.0, snapshotTargetPoints = 50, snapshotTargetBonus = 50_000.0,
            presentDays = 6, lateDays = 0, paidLeaveDays = 0, unpaidLeaveDays = 0, absentDays = 0,
            totalPoints = 55, completedServicesCount = 8,
            baseSalary = 600_000.0, pointBonus = 110_000.0, targetBonus = 50_000.0, kasbonDeduction = 0.0, totalPay = 760_000.0,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_PAID, closedAt = prevWeekEnd, paidAt = monMillis
        )

        val adjustments = listOf(
            PointAdjustment(id = 1, repairId = 1, technicianId = 1, deltaPoints = 5, reason = "Bonus", createdBy = "Admin", createdAt = nowMillis)
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = repairs,
            spareParts = emptyList(),
            weeklyPayrolls = listOf(closedSlip),
            technicians = listOf(techBudi, techAndi, techAdmin, techNonaktif),
            users = users,
            employeeAttendances = attendances,
            employeeRequests = requests,
            payrollConfig = cfg,
            pointAdjustments = adjustments,
            nowMillis = nowMillis,
            timeZone = tz
        )

        // Privacy assertions: zero phone, PIN, salt, or email
        assertFalse(jsonText.contains("081122334455"))
        assertFalse(jsonText.contains("082233445566"))
        assertFalse(jsonText.contains("089988776655"))
        assertFalse(jsonText.contains("HASHED_PIN_BUDI_999"))
        assertFalse(jsonText.contains("SALT_BUDI_888"))
        assertFalse(jsonText.contains("budi.rahasia@example.com"))
        assertFalse(jsonText.contains("andi.rahasia@example.com"))
        assertFalse(jsonText.contains("Bos Owner"))
        assertFalse(jsonText.contains("Ex Teknisi"))

        val td = JSONObject(jsonText).getJSONObject("techData")
        assertEquals("2026-12-30", td.getString("todayKey"))
        val techArr = td.getJSONArray("technicians")
        assertEquals(2, techArr.length())

        val budiObj = (0 until techArr.length()).map { techArr.getJSONObject(it) }.first { it.getString("name") == "Budi Teknisi" }
        val andiObj = (0 until techArr.length()).map { techArr.getJSONObject(it) }.first { it.getString("name") == "Andi Teknisi" }
        assertEquals(joinedMillis, budiObj.getLong("joinedAt"))
        assertEquals(1, budiObj.getInt("heldCount"))
        assertEquals(1, budiObj.getInt("overdueCount"))
        assertEquals("MASUK", budiObj.getString("todayStatus"))
        assertEquals(true, budiObj.getBoolean("todayIsLate"))
        assertEquals(20, budiObj.getInt("todayLateMin"))
        assertEquals("IZIN", andiObj.getString("todayStatus"))

        // Repairs: Budi has 2 (1 normal = 30 pts, 1 warranty pickedUpAt = 0 pts); Andi's missing-date repair excluded
        val repArr = td.getJSONArray("repairs")
        assertEquals(2, repArr.length())
        val normalRep = (0 until repArr.length()).map { repArr.getJSONObject(it) }.first { !it.getBoolean("w") }
        assertEquals("iPhone 12", normalRep.getString("m"))
        assertEquals(repairs[0].serviceId, normalRep.getString("id"))
        assertEquals(nowMillis, normalRep.getLong("dt"))
        val warrantyRep = (0 until repArr.length()).map { repArr.getJSONObject(it) }.first { it.getBoolean("w") }
        assertEquals(0, warrantyRep.getInt("p"))
        assertEquals("2026-12-29", warrantyRep.getString("d"))

        // Adjustments: reason, admin, timestamp, ticket ref
        val adjObj = td.getJSONArray("adjustments").getJSONObject(0)
        assertEquals("Bonus", adjObj.getString("r"))
        assertEquals("Admin", adjObj.getString("by"))
        assertEquals(nowMillis, adjObj.getLong("ts"))
        assertEquals(repairs[0].serviceId, adjObj.getString("ref"))
        assertEquals(5, adjObj.getInt("p"))

        // Attendance: Andi has approved IZIN on 2026-12-30 and inferred ALPHA on 2026-12-28 & 2026-12-29
        val attArr = td.getJSONArray("attendance")
        val andiAlphas = (0 until attArr.length()).map { attArr.getJSONObject(it) }
            .count { it.getString("t") == "id_2" && it.getString("s") == "ALPHA" }
        assertEquals(2, andiAlphas)
        val budiTodayAtt = (0 until attArr.length()).map { attArr.getJSONObject(it) }
            .first { it.getString("t") == "id_1" && it.getString("d") == "2026-12-30" }
        assertEquals(nowMillis, budiTodayAtt.getLong("in"))
        assertEquals(20, budiTodayAtt.getInt("lateMin"))

        // Payroll: Budi has 1 closed DIBAYAR slip (760k) + 1 current-week PERKIRAAN matching EmployeePayrollCalculator
        val payArr = td.getJSONArray("payrolls")
        val budiSlip = (0 until payArr.length()).map { payArr.getJSONObject(it) }
            .first { it.getString("t") == "id_1" && it.getString("weekCode") == "W-2026-12-21" }
        assertEquals(false, budiSlip.getBoolean("isEstimate"))
        assertEquals("DIBAYAR", budiSlip.getString("status"))
        assertEquals(760_000.0, budiSlip.getDouble("totalPay"), 0.01)

        val expectedBudiWeek = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 100_000.0,
                presentDays = 3,
                paidLeaveDays = 0,
                totalPoints = 35, // 30 repair + 0 warranty + 5 adjustment
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0
            )
        )
        val budiEst = (0 until payArr.length()).map { payArr.getJSONObject(it) }
            .first { it.getString("t") == "id_1" && it.getString("weekCode") == "W-2026-12-28" }
        assertEquals(true, budiEst.getBoolean("isEstimate"))
        assertEquals("PERKIRAAN", budiEst.getString("status"))
        assertEquals(expectedBudiWeek.totalPay, budiEst.getDouble("totalPay"), 0.01)

        // HTML tab order & required UI markers
        val html = ReportPublisher.buildReportHtml()
        val servisTabPos = html.indexOf("""data-tab="servis"""")
        val teknisiTabPos = html.indexOf("""data-tab="teknisi"""")
        val stokTabPos = html.indexOf("""data-tab="stok"""")
        assert(servisTabPos in 1 until teknisiTabPos && teknisiTabPos < stokTabPos)
        assert(html.contains("renderTeknisi"))
        assert(html.contains("buildTechnicianDetailView"))
        assert(html.contains("tech-name-btn"))
        assert(html.contains("A & B. Unit Selesai & Poin per Unit"))
        assert(html.contains("C. Riwayat Penyesuaian Poin"))
        assert(html.contains("D. Absensi per Tanggal"))
        assert(html.contains("E. Rincian Gaji per Minggu"))
        assert(html.contains("Hadir Hari Ini"))
        assert(html.contains("Data diterbitkan:"))
        assert(html.contains("Grafik Kehadiran per Teknisi"))
        assert(html.contains("Ranking Teknisi"))
        assert(html.contains("tech-row-warn"))
        assert(html.contains("tech-row-danger"))
    }

    @Test
    fun buildAggregatedPayloadJson_sundayNeverAlphaAndUnclosedPrevWeekUsesPayrollCalculator() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        // Wednesday 2026-12-30 11:00 WIB
        val wedCurrMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 30, 11, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sunPrevMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 27, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monPrevMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 21, 8, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tuePrevMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 22, 8, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val wedPrevMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 23, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val joinedMillis = Calendar.getInstance(tz).apply {
            set(2025, Calendar.JANUARY, 10, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val techA = Technician(id = 1, name = "Teknisi Alpha", phone = "0811111", userEmail = "a@ex.com", dailyRate = 100_000.0)
        val techB = Technician(id = 2, name = "Teknisi Beta", phone = "0822222", userEmail = "b@ex.com", dailyRate = 120_000.0)
        val users = listOf(
            User(id = 10, name = "Teknisi Alpha", username = "a@ex.com", role = "Teknisi", pin = "1111", isActive = true, createdAt = joinedMillis),
            User(id = 11, name = "Teknisi Beta", username = "b@ex.com", role = "Teknisi", pin = "2222", isActive = true, createdAt = joinedMillis)
        )
        val cfg = PayrollConfig(pointValue = 2_000.0, targetPoints = 50, targetBonusAmount = 50_000.0)
        val repairs = listOf(
            RepairRecord(
                id = 10, customerId = 1, customerName = "Pelanggan 1", customerPhone = "08999",
                deviceModel = "Vivo V29", damageDescription = "LCD", status = RepairStatus.SELESAI,
                technicianId = 2, technicianName = "Teknisi Beta", jenisServis = "Ganti LCD",
                awardedPoints = 30, pointsAwardedAt = wedPrevMillis, createdAt = monPrevMillis,
                completedAt = wedPrevMillis, updatedAt = wedPrevMillis
            )
        )
        val attendances = listOf(
            // Tech B present Mon & Tue of prevWeek, and even checked in on Sunday 2026-12-27
            EmployeeAttendance(id = 1, attendanceCode = "B_MON", technicianId = 2, technicianName = "Teknisi Beta", userEmail = "b@ex.com", dateKey = "2026-12-21", weekCode = "W-2026-12-21", checkInAt = monPrevMillis, status = "HADIR"),
            EmployeeAttendance(id = 2, attendanceCode = "B_TUE", technicianId = 2, technicianName = "Teknisi Beta", userEmail = "b@ex.com", dateKey = "2026-12-22", weekCode = "W-2026-12-21", checkInAt = tuePrevMillis, status = "HADIR"),
            EmployeeAttendance(id = 3, attendanceCode = "B_SUN", technicianId = 2, technicianName = "Teknisi Beta", userEmail = "b@ex.com", dateKey = "2026-12-27", weekCode = "W-2026-12-21", checkInAt = sunPrevMillis, status = "HADIR"),
            // Tech A has an explicit ALPHA on Sunday 2026-12-27 -> must NEVER be counted as Alpha
            EmployeeAttendance(id = 4, attendanceCode = "A_SUN", technicianId = 1, technicianName = "Teknisi Alpha", userEmail = "a@ex.com", dateKey = "2026-12-27", weekCode = "W-2026-12-21", checkInAt = 0L, status = "ALPHA")
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = repairs,
            spareParts = emptyList(),
            weeklyPayrolls = emptyList(),
            technicians = listOf(techA, techB),
            users = users,
            employeeAttendances = attendances,
            payrollConfig = cfg,
            nowMillis = wedCurrMillis,
            timeZone = tz
        )

        val td = JSONObject(jsonText).getJSONObject("techData")
        val attArr = td.getJSONArray("attendance")
        val sundayAlphas = (0 until attArr.length()).map { attArr.getJSONObject(it) }
            .count { it.getString("d") == "2026-12-27" && it.getString("s") == "ALPHA" }
        assertEquals(0, sundayAlphas)

        // Monday & Tuesday inferred Alpha for Tech A IS allowed (workdays), Sunday is NOT
        val techAAlphas = (0 until attArr.length()).map { attArr.getJSONObject(it) }
            .filter { it.getString("t") == "id_1" && it.getString("s") == "ALPHA" }
            .map { it.getString("d") }
            .toSet()
        assertEquals(setOf("2026-12-21", "2026-12-22"), techAAlphas)

        // Unclosed prevWeek (W-2026-12-21) must use EmployeePayrollCalculator with Mon-Sat bounds (2026-12-21..2026-12-26)
        val payArr = td.getJSONArray("payrolls")
        val betaPrevPay = (0 until payArr.length()).map { payArr.getJSONObject(it) }
            .first { it.getString("t") == "id_2" && it.getString("weekCode") == "W-2026-12-21" }
        assertEquals("2026-12-21", betaPrevPay.getString("weekStart"))
        assertEquals("2026-12-26", betaPrevPay.getString("weekEnd"))
        assertEquals(true, betaPrevPay.getBoolean("isEstimate"))
        assertEquals(false, betaPrevPay.getBoolean("isCurrentWeek"))
        val expectedBetaPrev = EmployeePayrollCalculator.calculateWeeklyPayroll(
            PayrollCalculationInput(
                dailyRate = 120_000.0,
                presentDays = 2,
                paidLeaveDays = 0,
                totalPoints = 30,
                pointValue = 2_000.0,
                targetPoints = 50,
                targetBonusAmount = 50_000.0
            )
        )
        assertEquals(expectedBetaPrev.totalPay, betaPrevPay.getDouble("totalPay"), 0.01)

        // Verify Sunday todayStatus never returns ALPHA
        val sunJsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = emptyList(),
            spareParts = emptyList(),
            weeklyPayrolls = emptyList(),
            technicians = listOf(techA),
            users = users,
            employeeAttendances = attendances,
            payrollConfig = cfg,
            nowMillis = sunPrevMillis,
            timeZone = tz
        )
        val sunTechA = JSONObject(sunJsonText).getJSONObject("techData").getJSONArray("technicians").getJSONObject(0)
        assertEquals("BELUM", sunTechA.getString("todayStatus"))
    }

    @Test
    fun buildAggregatedPayloadJson_slipGajiBreakdownIncludesRatesAndKasbonItems() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val wedCurrMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 30, 11, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monCurrMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 28, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val prevWeekStart = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 21, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val prevWeekEnd = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 26, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val tech = Technician(
            id = 5, name = "Dian Teknisi", phone = "081234567890",
            userEmail = "dian@example.com", dailyRate = 110_000.0
        )
        val users = listOf(
            User(id = 20, name = "Dian Teknisi", username = "dian@example.com", role = "Teknisi", pin = "847291", isActive = true)
        )
        val cfg = PayrollConfig(pointValue = 2_500.0, targetPoints = 40, targetBonusAmount = 60_000.0)
        val attendances = listOf(
            EmployeeAttendance(
                id = 1, attendanceCode = "ATT1", technicianId = 5, technicianName = "Dian Teknisi",
                userEmail = "dian@example.com", dateKey = "2026-12-28", weekCode = "W-2026-12-28",
                checkInAt = monCurrMillis, isLate = true, lateMinutes = 193, status = "TERLAMBAT"
            )
        )
        val requests = listOf(
            EmployeeRequest(
                id = 1, requestCode = "KAS-01", technicianId = 5, technicianName = "Dian Teknisi",
                userEmail = "dian@example.com", type = EmployeePayrollCalculator.REQUEST_TYPE_KASBON,
                status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
                reason = "Cicil alat", remainingAmount = 200_000.0, approvedWeeklyDeduction = 50_000.0,
                createdAt = prevWeekStart
            ),
            EmployeeRequest(
                id = 2, requestCode = "KAS-02", technicianId = 5, technicianName = "Dian Teknisi",
                userEmail = "dian@example.com", type = EmployeePayrollCalculator.REQUEST_TYPE_KASBON,
                status = EmployeePayrollCalculator.REQUEST_STATUS_APPROVED,
                reason = "Bon pulsa", remainingAmount = 100_000.0, approvedWeeklyDeduction = 25_000.0,
                createdAt = prevWeekStart + 1000L
            )
        )
        val closedSlip = WeeklyPayrollRecord(
            id = 1, payrollCode = "PAY_PREV", weekCode = "W-2026-12-21",
            weekStartMillis = prevWeekStart, weekEndMillis = prevWeekEnd,
            technicianId = 5, technicianName = "Dian Teknisi", userEmail = "dian@example.com",
            snapshotDailyRate = 100_000.0, snapshotPointValue = 2_000.0,
            snapshotTargetPoints = 40, snapshotTargetBonus = 50_000.0,
            presentDays = 5, lateDays = 0, paidLeaveDays = 1, unpaidLeaveDays = 0, absentDays = 0,
            totalPoints = 45, completedServicesCount = 4,
            baseSalary = 600_000.0, pointBonus = 90_000.0, targetBonus = 50_000.0,
            kasbonDeduction = 50_000.0, totalPay = 690_000.0,
            status = EmployeePayrollCalculator.PAYROLL_STATUS_CLOSED,
            kasbonDeductionsJson = """[{"requestCode":"KAS-01","amount":50000}]""",
            closedAt = prevWeekEnd
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = emptyList(),
            repairs = emptyList(),
            spareParts = emptyList(),
            weeklyPayrolls = listOf(closedSlip),
            technicians = listOf(tech),
            users = users,
            employeeAttendances = attendances,
            employeeRequests = requests,
            payrollConfig = cfg,
            nowMillis = wedCurrMillis,
            timeZone = tz
        )
        assertFalse(jsonText.contains("081234567890"))
        assertFalse(jsonText.contains("847291"))

        val td = JSONObject(jsonText).getJSONObject("techData")
        val payArr = td.getJSONArray("payrolls")

        // Saved slip keeps snapshotDailyRate, snapshotPointValue, kasbonItems
        val prevPay = (0 until payArr.length()).map { payArr.getJSONObject(it) }
            .first { it.getString("weekCode") == "W-2026-12-21" }
        assertEquals(100_000.0, prevPay.getDouble("dailyRate"), 0.01)
        assertEquals(2_000.0, prevPay.getDouble("pointValue"), 0.01)
        assertEquals(690_000.0, prevPay.getDouble("totalPay"), 0.01)
        val prevKasbon = prevPay.getJSONArray("kasbonItems")
        assertEquals(1, prevKasbon.length())
        assertEquals("Cicil alat (KAS-01)", prevKasbon.getJSONObject(0).getString("label"))
        assertEquals(50_000.0, prevKasbon.getJSONObject(0).getDouble("amount"), 0.01)

        // Current-week PERKIRAAN allocates both kasbons via EmployeePayrollCalculator
        val currPay = (0 until payArr.length()).map { payArr.getJSONObject(it) }
            .first { it.getString("weekCode") == "W-2026-12-28" }
        assertEquals(110_000.0, currPay.getDouble("dailyRate"), 0.01)
        assertEquals(2_500.0, currPay.getDouble("pointValue"), 0.01)
        assertEquals(75_000.0, currPay.getDouble("kasbonDeduction"), 0.01)
        assertEquals(35_000.0, currPay.getDouble("totalPay"), 0.01)
        val currKasbon = currPay.getJSONArray("kasbonItems")
        assertEquals(2, currKasbon.length())
        assertEquals("Cicil alat (KAS-01)", currKasbon.getJSONObject(0).getString("label"))
        assertEquals(50_000.0, currKasbon.getJSONObject(0).getDouble("amount"), 0.01)
        assertEquals("Bon pulsa (KAS-02)", currKasbon.getJSONObject(1).getString("label"))
        assertEquals(25_000.0, currKasbon.getJSONObject(1).getDouble("amount"), 0.01)

        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("fmtLateDuration"))
        assert(html.contains("openSlipGajiModal"))
        assert(html.contains("downloadSlipImage"))
        assert(html.contains("SLIP GAJI"))
        assert(html.contains("Unduh Gambar"))
        assert(html.contains("Belum dibayar"))
        assert(html.contains("Sudah dibayar"))
        assert(html.contains("Potongan Bon / Kasbon"))
    }

    @Test
    fun buildAggregatedPayloadJson_inventoryTabMatchesAppTotalsExcludesVoidAndMarksInactive() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 31, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tenDaysAgo = nowMillis - 10L * 86_400_000L
        val fortyDaysAgo = nowMillis - 40L * 86_400_000L

        val spareParts = listOf(
            SparePart(id = 2, name = "Tempered Glass 9D", sku = "TG-9D", stock = 20, minStock = 5, costPrice = 5_000.0, sellPrice = 25_000.0, location = "Rak B-1"),
            SparePart(id = 1, name = "Baterai iPhone 11", sku = "BAT-IP11", stock = 3, minStock = 3, costPrice = 120_000.0, sellPrice = 250_000.0, location = "Laci A-2"),
            SparePart(id = 3, name = "LCD Samsung A52", sku = "LCD-A52", stock = 0, minStock = 2, costPrice = 450_000.0, sellPrice = 750_000.0, location = "Laci A-1")
        )
        // App totals: totalItems = 3, totalPcs = 23, totalStockValue = (20*5000)+(3*120000)+(0*450000) = 460_000
        val repairs = listOf(
            RepairRecord(
                id = 10, customerId = 1, customerName = "Budi", customerPhone = "081111111",
                deviceModel = "iPhone 11", damageDescription = "Baterai drop",
                status = RepairStatus.DIAMBIL,
                usedPartsJson = """[{"partId":1,"name":"Baterai iPhone 11","qty":2,"sellPrice":250000,"isExternal":false},{"partId":0,"name":"Lem B7000 (Toko Lain)","qty":3,"sellPrice":20000,"isExternal":true}]""",
                createdAt = tenDaysAgo, updatedAt = tenDaysAgo, completedAt = tenDaysAgo, pickedUpAt = tenDaysAgo
            ),
            RepairRecord(
                id = 11, customerId = 2, customerName = "Citra", customerPhone = "082222222",
                deviceModel = "Samsung A52", damageDescription = "LCD pecah",
                status = RepairStatus.SELESAI,
                usedPartsJson = """[{"partId":3,"name":"LCD Samsung A52","qty":4,"sellPrice":750000,"isExternal":false}]""",
                createdAt = tenDaysAgo, updatedAt = tenDaysAgo, completedAt = tenDaysAgo
            )
        )
        val transactions = listOf(
            // Non-voided service checkout -> counts 2 pcs Baterai iPhone 11 in serviceDays & out30d (ignores external Lem)
            Transaction(
                id = 1, invoiceNumber = "INV-1", repairRecordId = 10, customerName = "Budi",
                subtotal = 520_000.0, grandTotal = 520_000.0,
                itemsJson = """[{"name":"Sparepart: Baterai iPhone 11","qty":2,"price":250000,"costPrice":120000,"itemType":"sparepart"},{"name":"Sparepart: Lem B7000","qty":3,"price":20000,"costPrice":10000,"itemType":"external_sparepart"}]""",
                timestamp = tenDaysAgo, isVoided = false
            ),
            // Non-voided retail sale 10 days ago -> 6 pcs Tempered Glass 9D (>= 5 pcs in 30d -> predicts 20 / (6/30) = 100 days)
            Transaction(
                id = 2, invoiceNumber = "INV-2", repairRecordId = null, customerName = "Umum",
                subtotal = 150_000.0, grandTotal = 150_000.0,
                itemsJson = """[{"name":"Tempered Glass 9D","qty":6,"price":25000,"costPrice":5000,"itemType":"retail"}]""",
                timestamp = tenDaysAgo, isVoided = false
            ),
            // Non-voided retail sale 40 days ago -> in 400d window, NOT in 30d window
            Transaction(
                id = 3, invoiceNumber = "INV-3", repairRecordId = null, customerName = "Umum",
                subtotal = 50_000.0, grandTotal = 50_000.0,
                itemsJson = """[{"name":"Tempered Glass 9D","qty":2,"price":25000,"costPrice":5000,"itemType":"retail"}]""",
                timestamp = fortyDaysAgo, isVoided = false
            ),
            // VOIDED service checkout -> MUST NOT BE COUNTED!
            Transaction(
                id = 4, invoiceNumber = "INV-4", repairRecordId = 11, customerName = "Citra",
                subtotal = 3_000_000.0, grandTotal = 3_000_000.0,
                itemsJson = """[{"name":"Sparepart: LCD Samsung A52","qty":4,"price":750000,"costPrice":450000,"itemType":"sparepart"},{"name":"Tempered Glass 9D","qty":10,"price":25000,"costPrice":5000,"itemType":"retail"}]""",
                timestamp = nowMillis - 2L * 86_400_000L, isVoided = true
            )
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = transactions,
            repairs = repairs,
            spareParts = spareParts,
            nowMillis = nowMillis,
            timeZone = tz
        )
        val root = JSONObject(jsonText)
        val snapshot = root.getJSONObject("snapshot")
        val inv = root.getJSONObject("inventoryData")
        val summary = inv.getJSONObject("summary")
        val caps = inv.getJSONObject("capabilities")
        val items = inv.getJSONArray("items")

        // Verify totals equal app formulas
        assertEquals(3, summary.getInt("totalItems"))
        assertEquals(23, summary.getInt("totalPcs"))
        assertEquals(460_000.0, summary.getDouble("totalStockValue"), 0.01)
        assertEquals(snapshot.getDouble("stockValue"), summary.getDouble("totalStockValue"), 0.01)
        assertEquals(1, summary.getInt("safeCount"))
        assertEquals(1, summary.getInt("lowCount"))
        assertEquals(1, summary.getInt("emptyCount"))

        // Verify capability flags honestly mark missing DB fields
        assertFalse(caps.getBoolean("categoryAvailable"))
        assertFalse(caps.getBoolean("stockInAvailable"))
        assertFalse(caps.getBoolean("stockAgeAvailable"))
        assertFalse(caps.getBoolean("prevPeriodSnapshotAvailable"))
        assert(caps.getBoolean("serviceUsageAvailable"))
        assert(caps.getBoolean("retailSalesAvailable"))
        assert(caps.getBoolean("predictionAvailable"))

        // Alphabetical order: Baterai iPhone 11, LCD Samsung A52, Tempered Glass 9D
        assertEquals(3, items.length())
        val pBat = items.getJSONObject(0)
        val pLcd = items.getJSONObject(1)
        val pTg = items.getJSONObject(2)
        assertEquals("Baterai iPhone 11", pBat.getString("name"))
        assertEquals("low", pBat.getString("condition"))
        assertEquals(2, pBat.getInt("serviceOut30d"))
        assertEquals(0, pBat.getInt("retailOut30d"))
        assertEquals(2, pBat.getInt("out30d"))
        assert(pBat.isNull("predDays")) // out30d < 5 -> no prediction

        assertEquals("LCD Samsung A52", pLcd.getString("name"))
        assertEquals("empty", pLcd.getString("condition"))
        assertEquals(0, pLcd.getInt("serviceOut30d")) // voided INV-4 excluded!
        assertEquals(0, pLcd.getInt("out30d"))
        assert(pLcd.isNull("predDays"))

        assertEquals("Tempered Glass 9D", pTg.getString("name"))
        assertEquals("safe", pTg.getString("condition"))
        assertEquals(6, pTg.getInt("retailOut30d")) // 40d ago (2 pcs) + voided (10 pcs) excluded from 30d
        assertEquals(6, pTg.getInt("out30d"))
        assertEquals(100, pTg.getInt("predDays")) // 20 / (6 / 30) = 100 days
        val tgRetailDays = pTg.getJSONObject("retailDays")
        assertEquals(2, tgRetailDays.length()) // 10d ago (6) and 40d ago (2), voided excluded

        // Encryption remains intact
        val encrypted = ReportPublisher.encryptPayload(jsonText, "rahasia12345")
        assert(JSONObject(encrypted).has("ct"))

        // HTML contains Inventory tab, all required columns/features, and preserves existing tabs
        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("""data-tab="inventory""""))
        assert(html.contains("""data-tab="ringkasan""""))
        assert(html.contains("""data-tab="stok""""))
        assert(html.contains("renderInventory"))
        assert(html.contains("Belum aktif"))
        assert(html.contains("Nilai Stok: Sparepart vs Aksesoris"))
        assert(html.contains("inv-row-warn"))
        assert(html.contains("inv-row-danger"))
        assert(html.contains("Terpakai Servis"))
        assert(html.contains("Prediksi Habis"))
        assert(html.contains("Umur Stok"))
    }

    @Test
    fun buildAggregatedPayloadJson_inventoryI2RankingsEstimatedProfitDeadStockAndDetail() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val nowMillis = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 31, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val twoDaysAgo = nowMillis - 2L * 86_400_000L
        val twentyDaysAgo = nowMillis - 20L * 86_400_000L
        val hundredDaysAgo = nowMillis - 100L * 86_400_000L
        val eightMonthsAgo = Calendar.getInstance(tz).apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, -8)
        }.timeInMillis

        val spareParts = listOf(
            SparePart(
                id = 1, name = "Kabel Data Type-C", sku = "KBL-C",
                stock = 15, minStock = 5, costPrice = 15_000.0, sellPrice = 40_000.0, location = "Rak C-1"
            ),
            SparePart(
                id = 2, name = "LCD Vivo Y12", sku = "LCD-Y12",
                stock = 4, minStock = 2, costPrice = 200_000.0, sellPrice = 400_000.0, location = "Laci L-2"
            ),
            SparePart(
                id = 3, name = "Konektor Cas Lama", sku = "KON-OLD",
                stock = 6, minStock = 1, costPrice = 25_000.0, sellPrice = 60_000.0, location = "Laci Z-9"
            ),
            SparePart(
                id = 4, name = "Buzzer Dormant", sku = "BUZ-01",
                stock = 3, minStock = 1, costPrice = 30_000.0, sellPrice = 70_000.0, location = "Laci Z-8"
            )
        )

        val repairs = listOf(
            // Non-voided service using LCD Vivo Y12 WITHOUT stored costPrice -> must fallback to current 200_000 & est = true
            RepairRecord(
                id = 20, customerId = 10, customerName = "Dewi Pelanggan",
                customerPhone = "081233445566", deviceModel = "Vivo Y12", damageDescription = "LCD Retak",
                status = RepairStatus.DIAMBIL,
                usedPartsJson = """[{"partId":2,"name":"LCD Vivo Y12","qty":2,"sellPrice":400000,"isExternal":false}]""",
                createdAt = twoDaysAgo, updatedAt = twoDaysAgo, completedAt = twoDaysAgo, pickedUpAt = twoDaysAgo
            ),
            // Repair from 8 months ago (> 6 months) -> should NOT appear in 6-month serviceHistory, but counts toward lastOutAt (not dead stock if <90d, IS dead stock because 8mo > 90d)
            RepairRecord(
                id = 21, customerId = 11, customerName = "Rudi Lama",
                customerPhone = "081277889900", deviceModel = "Samsung J2", damageDescription = "Cas rusak",
                status = RepairStatus.DIAMBIL,
                usedPartsJson = """[{"partId":3,"name":"Konektor Cas Lama","qty":1,"sellPrice":60000,"costPrice":20000,"isExternal":false}]""",
                createdAt = eightMonthsAgo, updatedAt = eightMonthsAgo, completedAt = eightMonthsAgo, pickedUpAt = eightMonthsAgo
            ),
            // Repair linked to VOIDED transaction -> MUST NOT count for Buzzer Dormant (remains dead stock!)
            RepairRecord(
                id = 22, customerId = 12, customerName = "Void User",
                customerPhone = "081200001111", deviceModel = "Oppo A3s", damageDescription = "Buzzer",
                status = RepairStatus.DIAMBIL,
                usedPartsJson = """[{"partId":4,"name":"Buzzer Dormant","qty":2,"sellPrice":70000,"costPrice":30000,"isExternal":false}]""",
                createdAt = twoDaysAgo, updatedAt = twoDaysAgo, completedAt = twoDaysAgo
            )
        )

        val transactions = listOf(
            // Retail kasir with EXPLICIT costPrice = 12_000 (different from current 15_000) -> est = false!
            Transaction(
                id = 10, invoiceNumber = "INV-RET-1", repairRecordId = null, customerName = "Pembeli Tunai Rahasia",
                subtotal = 120_000.0, grandTotal = 120_000.0,
                itemsJson = """[{"partId":1,"name":"Kabel Data Type-C","qty":3,"price":40000,"costPrice":12000,"itemType":"retail"}]""",
                timestamp = twoDaysAgo, isVoided = false
            ),
            // Retail kasir 20d ago MISSING costPrice -> fallback to current 15_000 -> est = true!
            Transaction(
                id = 11, invoiceNumber = "INV-RET-2", repairRecordId = null, customerName = "Pembeli Kedua Rahasia",
                subtotal = 40_000.0, grandTotal = 40_000.0,
                itemsJson = """[{"partId":1,"name":"Kabel Data Type-C","qty":1,"price":40000,"itemType":"retail"}]""",
                timestamp = twentyDaysAgo, isVoided = false
            ),
            // Service checkout matching repair 20 (legacy costPrice = 0 while current costPrice = 200_000 -> est = true)
            Transaction(
                id = 12, invoiceNumber = "INV-SVC-20", repairRecordId = 20, customerName = "Dewi Pelanggan",
                subtotal = 800_000.0, grandTotal = 800_000.0,
                itemsJson = """[{"name":"Sparepart: LCD Vivo Y12","qty":2,"price":400000,"costPrice":0,"itemType":"sparepart"}]""",
                timestamp = twoDaysAgo, isVoided = false
            ),
            // Old service transaction 8 months ago -> outside 6 months history, updates lastOutAt for Konektor Cas Lama
            Transaction(
                id = 13, invoiceNumber = "INV-SVC-OLD", repairRecordId = 21, customerName = "Rudi Lama",
                subtotal = 60_000.0, grandTotal = 60_000.0,
                itemsJson = """[{"name":"Sparepart: Konektor Cas Lama","qty":1,"price":60000,"costPrice":20000,"itemType":"sparepart"}]""",
                timestamp = eightMonthsAgo, isVoided = false
            ),
            // Old retail 100d ago (>90d) for Buzzer Dormant -> still dead stock, still within 6m retailHistory!
            Transaction(
                id = 14, invoiceNumber = "INV-BUZ-100D", repairRecordId = null, customerName = "Pembeli Buzzer Rahasia",
                subtotal = 70_000.0, grandTotal = 70_000.0,
                itemsJson = """[{"partId":4,"name":"Buzzer Dormant","qty":1,"price":70000,"costPrice":28000,"itemType":"retail"}]""",
                timestamp = hundredDaysAgo, isVoided = false
            ),
            // VOIDED transactions -> must NOT affect rankings, histories, or dead stock
            Transaction(
                id = 15, invoiceNumber = "INV-VOID-RET", repairRecordId = null, customerName = "Void Buyer",
                subtotal = 400_000.0, grandTotal = 400_000.0,
                itemsJson = """[{"partId":4,"name":"Buzzer Dormant","qty":5,"price":70000,"costPrice":30000,"itemType":"retail"}]""",
                timestamp = twoDaysAgo, isVoided = true
            ),
            Transaction(
                id = 16, invoiceNumber = "INV-VOID-SVC", repairRecordId = 22, customerName = "Void User",
                subtotal = 140_000.0, grandTotal = 140_000.0,
                itemsJson = """[{"name":"Sparepart: Buzzer Dormant","qty":2,"price":70000,"costPrice":30000,"itemType":"sparepart"}]""",
                timestamp = twoDaysAgo, isVoided = true
            )
        )

        val jsonText = ReportPublisher.buildAggregatedPayloadJson(
            storeName = "FixPlus Test",
            transactions = transactions,
            repairs = repairs,
            spareParts = spareParts,
            nowMillis = nowMillis,
            timeZone = tz
        )

        // PII & encrypted guarantees: phone numbers and retail-only buyer names must NEVER leak
        assertFalse(jsonText.contains("081233445566"))
        assertFalse(jsonText.contains("081277889900"))
        assertFalse(jsonText.contains("081200001111"))
        assertFalse(jsonText.contains("Pembeli Tunai Rahasia"))
        assertFalse(jsonText.contains("Pembeli Kedua Rahasia"))
        assertFalse(jsonText.contains("Pembeli Buzzer Rahasia"))

        val inv = JSONObject(jsonText).getJSONObject("inventoryData")
        val summary = inv.getJSONObject("summary")
        val caps = inv.getJSONObject("capabilities")
        val items = inv.getJSONArray("items")

        assertFalse(caps.getBoolean("supplierAvailable"))
        assertEquals(6, caps.getInt("historyMonthsLimit"))

        // Dead stock: Konektor Cas Lama (8m ago, val 6*25k = 150k) + Buzzer Dormant (100d ago, val 3*30k = 90k) = 2 items, 240k
        assertEquals(2, summary.getInt("deadStockCount"))
        assertEquals(240_000.0, summary.getDouble("deadStockValue"), 0.01)

        val byName = (0 until items.length()).associate {
            val o = items.getJSONObject(it)
            o.getString("name") to o
        }

        // Kabel Data Type-C: 2d ago exact (rev 120k, cost 36k, est=false); 20d ago fallback (rev 40k, cost 15k, est=true)
        val kabel = byName.getValue("Kabel Data Type-C")
        assertFalse(kabel.getBoolean("isDeadStock"))
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
        val twoDaysKey = df.format(Date(twoDaysAgo))
        val twentyDaysKey = df.format(Date(twentyDaysAgo))
        val kabelFin = kabel.getJSONObject("retailFinDays")
        assertEquals(120_000.0, kabelFin.getJSONObject(twoDaysKey).getDouble("r"), 0.01)
        assertEquals(36_000.0, kabelFin.getJSONObject(twoDaysKey).getDouble("c"), 0.01)
        assertFalse(kabelFin.getJSONObject(twoDaysKey).getBoolean("e"))
        assertEquals(40_000.0, kabelFin.getJSONObject(twentyDaysKey).getDouble("r"), 0.01)
        assertEquals(15_000.0, kabelFin.getJSONObject(twentyDaysKey).getDouble("c"), 0.01)
        assert(kabelFin.getJSONObject(twentyDaysKey).getBoolean("e"))
        val kabelRetHist = kabel.getJSONArray("retailHistory")
        assertEquals(2, kabelRetHist.length())
        assertEquals(3, kabelRetHist.getJSONObject(0).getInt("qty")) // newest first (2d ago)
        assertFalse(kabelRetHist.getJSONObject(0).has("cust"))

        // LCD Vivo Y12: service 2 pcs, fallback cost 2*200k = 400k, est=true, profit 400k
        val lcd = byName.getValue("LCD Vivo Y12")
        assertFalse(lcd.getBoolean("isDeadStock"))
        val lcdSvcFin = lcd.getJSONObject("serviceFinDays").getJSONObject(twoDaysKey)
        assertEquals(800_000.0, lcdSvcFin.getDouble("r"), 0.01)
        assertEquals(400_000.0, lcdSvcFin.getDouble("c"), 0.01)
        assert(lcdSvcFin.getBoolean("e"))
        val lcdSvcHist = lcd.getJSONArray("serviceHistory")
        assertEquals(1, lcdSvcHist.length())
        assertEquals("Vivo Y12", lcdSvcHist.getJSONObject(0).getString("unit"))
        assertEquals("Dewi Pelanggan", lcdSvcHist.getJSONObject(0).getString("cust"))
        assertEquals(repairs[0].serviceId, lcdSvcHist.getJSONObject(0).getString("code"))
        assertFalse(lcdSvcHist.getJSONObject(0).has("phone"))

        // Konektor Cas Lama: dead stock, lastOutAt = 8m ago, outside 6m serviceHistory
        val kon = byName.getValue("Konektor Cas Lama")
        assert(kon.getBoolean("isDeadStock"))
        assertEquals(eightMonthsAgo, kon.getLong("lastOutAt"))
        assertEquals(0, kon.getJSONArray("serviceHistory").length())

        // Buzzer Dormant: dead stock (lastOutAt = 100d ago, voided 2d ago ignored), 100d retail is within 6m retailHistory
        val buz = byName.getValue("Buzzer Dormant")
        assert(buz.getBoolean("isDeadStock"))
        assertEquals(hundredDaysAgo, buz.getLong("lastOutAt"))
        assertEquals(0, buz.getJSONArray("serviceHistory").length())
        assertEquals(1, buz.getJSONArray("retailHistory").length())

        // HTML verification for I2 components
        val html = ReportPublisher.buildReportHtml()
        assert(html.contains("Barang Paling Banyak Keluar / Terpakai"))
        assert(html.contains("Ranking Aksesoris Terjual"))
        assert(html.contains("Ranking Sparepart Terpakai Servis"))
        assert(html.contains("Lihat Semua"))
        assert(html.contains("estimasi"))
        assert(html.contains("Dead Stock"))
        assert(html.contains("buildInventoryDetailView"))
        assert(html.contains("Supplier Utama"))
        assert(html.contains("Riwayat Masuk (6 Bulan Terakhir)"))
        assert(html.contains("Riwayat Terpakai Servis (6 Bulan Terakhir)"))
        assert(html.contains("Riwayat Terjual Kasir (6 Bulan Terakhir)"))
    }
}

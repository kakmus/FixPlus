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

        // Ensure zero phone numbers, transaction-only customer names, invoices, or unused stock item names appear anywhere
        assertFalse(jsonText.contains("Siti Piutang Rahasia"))
        assertFalse(jsonText.contains("Pelanggan DP Sebagian"))
        assertFalse(jsonText.contains("081234567899"))
        assertFalse(jsonText.contains("089999888777"))
        assertFalse(jsonText.contains("085555444333"))
        assertFalse(jsonText.contains("INV-SECRET-999"))
        assertFalse(jsonText.contains("INV-BON-777"))
        assertFalse(jsonText.contains("INV-DP-888"))
        assertFalse(jsonText.contains("IC Power Mati Stok Rahasia"))
        assertFalse(jsonText.contains("\"costPrice\""))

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
}

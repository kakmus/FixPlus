package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.CashDrawerMovement
import com.example.data.CashDrawerSession
import com.example.data.PaymentStatus
import com.example.data.Transaction
import com.example.data.buildCashDrawerPeriodReportText
import com.example.data.buildCashDrawerShiftReportText
import com.example.data.calculateCashDrawerPeriodRecap
import com.example.data.calculateCashDrawerShiftSummary
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CashDrawerTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `calculateCashDrawerShiftSummary computes expected cash and payment breakdown accurately`() {
        val openedAt = 1_700_000_000_000L
        val session = CashDrawerSession(
            id = 1,
            sessionCode = "KAS-$openedAt",
            status = "OPEN",
            openedBy = "Budi",
            openedAt = openedAt,
            openingCash = 200_000.0
        )

        val txs = listOf(
            // Sebelum shift dimulai -> tidak dihitung
            Transaction(
                id = 1,
                invoiceNumber = "INV-OLD",
                customerName = "Lama",
                grandTotal = 50_000.0,
                paymentMethod = "Tunai",
                paidAmount = 50_000.0,
                timestamp = openedAt - 5_000L
            ),
            // Tunai Lunas
            Transaction(
                id = 2,
                invoiceNumber = "INV-1",
                customerName = "Andi",
                grandTotal = 150_000.0,
                paymentMethod = "Tunai",
                paidAmount = 200_000.0,
                changeAmount = 50_000.0,
                paymentStatus = PaymentStatus.LUNAS,
                timestamp = openedAt + 10_000L
            ),
            // Tunai DP Sebagian -> yang masuk laci hanya paidAmount - changeAmount (75.000)
            Transaction(
                id = 3,
                invoiceNumber = "INV-2",
                customerName = "Sari",
                grandTotal = 200_000.0,
                paymentMethod = "Tunai",
                paidAmount = 75_000.0,
                changeAmount = 0.0,
                paymentStatus = PaymentStatus.DP_SEBAGIAN,
                timestamp = openedAt + 20_000L
            ),
            // Tunai Bon Piutang (paid = 0) -> kas fisik = 0
            Transaction(
                id = 4,
                invoiceNumber = "INV-3",
                customerName = "Dodi",
                grandTotal = 100_000.0,
                paymentMethod = "Tunai",
                paidAmount = 0.0,
                changeAmount = 0.0,
                paymentStatus = PaymentStatus.BON_PIUTANG,
                timestamp = openedAt + 30_000L
            ),
            // Transaksi dibatalkan -> tidak dihitung
            Transaction(
                id = 5,
                invoiceNumber = "INV-VOID",
                customerName = "Batal",
                grandTotal = 300_000.0,
                paymentMethod = "Tunai",
                paidAmount = 300_000.0,
                isVoided = true,
                timestamp = openedAt + 40_000L
            ),
            // Non-Tunai: Transfer & QRIS
            Transaction(
                id = 6,
                invoiceNumber = "INV-TRF",
                customerName = "Rina",
                grandTotal = 250_000.0,
                paymentMethod = "Transfer",
                paidAmount = 250_000.0,
                timestamp = openedAt + 50_000L
            ),
            Transaction(
                id = 7,
                invoiceNumber = "INV-QRIS",
                customerName = "Eko",
                grandTotal = 80_000.0,
                paymentMethod = "QRIS",
                paidAmount = 80_000.0,
                timestamp = openedAt + 60_000L
            )
        )

        val movements = listOf(
            CashDrawerMovement(
                sessionCode = session.sessionCode,
                type = "IN",
                amount = 100_000.0,
                category = "Tambah Modal",
                createdBy = "Budi",
                createdAt = openedAt + 15_000L
            ),
            CashDrawerMovement(
                sessionCode = session.sessionCode,
                type = "OUT",
                amount = 35_000.0,
                category = "Belanja Operasional",
                createdBy = "Budi",
                createdAt = openedAt + 25_000L
            ),
            // Mutasi milik shift lain -> tidak dihitung
            CashDrawerMovement(
                sessionCode = "KAS-OTHER",
                type = "OUT",
                amount = 999_000.0,
                category = "Lainnya",
                createdBy = "Admin",
                createdAt = openedAt + 35_000L
            )
        )

        val summary = calculateCashDrawerShiftSummary(
            session = session,
            transactions = txs,
            movements = movements,
            nowMillis = openedAt + 100_000L
        )

        assertEquals(225_000.0, summary.cashSalesTotal, 0.01) // 150k + 75k + 0
        assertEquals(3, summary.cashTransactionsCount)
        assertEquals(250_000.0, summary.transferTotal, 0.01)
        assertEquals(80_000.0, summary.eWalletTotal, 0.01)
        assertEquals(330_000.0, summary.nonCashTotal, 0.01)
        assertEquals(2, summary.nonCashTransactionsCount)
        assertEquals(100_000.0, summary.manualCashInTotal, 0.01)
        assertEquals(35_000.0, summary.manualCashOutTotal, 0.01)
        // expectedCash = 200k + 225k + 100k - 35k = 490k
        assertEquals(490_000.0, summary.expectedCash, 0.01)
        assertEquals(2, summary.movements.size)
    }

    @Test
    fun `buildCashDrawerShiftReportText formats closed shift summary clearly`() {
        val openedAt = 1_700_000_000_000L
        val session = CashDrawerSession(
            sessionCode = "KAS-$openedAt",
            status = "CLOSED",
            openedBy = "Andi",
            openedAt = openedAt,
            openingCash = 200_000.0,
            openingNotes = "Receh lengkap",
            closedBy = "Andi",
            closedAt = openedAt + 3_600_000L,
            expectedCash = 350_000.0,
            actualCash = 345_000.0,
            discrepancy = -5_000.0,
            closingNotes = "Kurang 5rb"
        )
        val summary = calculateCashDrawerShiftSummary(session, emptyList(), emptyList(), openedAt + 3_600_000L)
        val report = buildCashDrawerShiftReportText("FixPlus", summary) { amt -> "Rp ${amt.toLong()}" }

        assertTrue(report.contains("REKAP KAS LACI — FIXPLUS"))
        assertTrue(report.contains("Status: DITUTUP"))
        assertTrue(report.contains("Modal Awal Laci: Rp 200000"))
        assertTrue(report.contains("Saldo Seharusnya: Rp 350000"))
        assertTrue(report.contains("Uang Fisik Laci: Rp 345000"))
        assertTrue(report.contains("Kurang (-Rp 5000)"))
        assertTrue(report.contains("Catatan Buka: Receh lengkap"))
        assertTrue(report.contains("Catatan Tutup: Kurang 5rb"))
    }

    @Test
    fun `room dao persists open close and cash movements for cash drawer session`() = runBlocking {
        val dao = db.appDao()
        val openedAt = 1_700_100_000_000L
        val session = CashDrawerSession(
            sessionCode = "KAS-$openedAt",
            status = "OPEN",
            openedBy = "Kasir Pagi",
            openedAt = openedAt,
            openingCash = 300_000.0
        )
        dao.insertCashDrawerSession(session)

        val openSession = dao.getOpenCashDrawerSession()
        assertNotNull(openSession)
        assertEquals("KAS-$openedAt", openSession?.sessionCode)

        val mov = CashDrawerMovement(
            sessionCode = "KAS-$openedAt",
            type = "OUT",
            amount = 20_000.0,
            category = "Ongkir / Kurir",
            notes = "Kirim paket",
            createdBy = "Kasir Pagi",
            createdAt = openedAt + 1000L
        )
        dao.insertCashDrawerMovement(mov)

        val movs = dao.getCashDrawerMovementsForSession("KAS-$openedAt")
        assertEquals(1, movs.size)
        assertEquals(20_000.0, movs.first().amount, 0.01)

        val closed = openSession!!.copy(
            status = "CLOSED",
            closedBy = "Kasir Pagi",
            closedAt = openedAt + 50_000L,
            expectedCash = 280_000.0,
            actualCash = 280_000.0,
            discrepancy = 0.0
        )
        dao.insertCashDrawerSession(closed)

        assertNull(dao.getOpenCashDrawerSession())
        val loaded = dao.getCashDrawerSessionByCode("KAS-$openedAt")
        assertEquals("CLOSED", loaded?.status)
        assertEquals(280_000.0, loaded?.actualCash ?: 0.0, 0.01)
    }

    @Test
    fun `calculateCashDrawerPeriodRecap aggregates shifts and isolates discrepancy to closed shifts`() {
        val base = 1_700_200_000_000L
        val oldShift = CashDrawerSession(
            sessionCode = "KAS-OLD",
            status = "CLOSED",
            openedBy = "Andi",
            openedAt = base - 10_000_000L,
            openingCash = 100_000.0,
            closedBy = "Andi",
            closedAt = base - 9_000_000L,
            expectedCash = 100_000.0,
            actualCash = 100_000.0,
            discrepancy = 0.0
        )
        val matchedShift = CashDrawerSession(
            sessionCode = "KAS-1",
            status = "CLOSED",
            openedBy = "Budi",
            openedAt = base + 1_000L,
            openingCash = 200_000.0,
            closedBy = "Budi",
            closedAt = base + 100_000L,
            expectedCash = 300_000.0,
            actualCash = 300_000.0,
            discrepancy = 0.0
        )
        val shortShift = CashDrawerSession(
            sessionCode = "KAS-2",
            status = "CLOSED",
            openedBy = "Citra",
            openedAt = base + 200_000L,
            openingCash = 150_000.0,
            closedBy = "Citra",
            closedAt = base + 300_000L,
            expectedCash = 250_000.0,
            actualCash = 240_000.0,
            discrepancy = -10_000.0
        )
        val openShift = CashDrawerSession(
            sessionCode = "KAS-3",
            status = "OPEN",
            openedBy = "Dina",
            openedAt = base + 400_000L,
            openingCash = 100_000.0
        )

        val txs = listOf(
            Transaction(
                invoiceNumber = "INV-S1",
                customerName = "A",
                grandTotal = 100_000.0,
                paymentMethod = "Tunai",
                paidAmount = 100_000.0,
                timestamp = base + 10_000L
            ),
            Transaction(
                invoiceNumber = "INV-S2",
                customerName = "B",
                grandTotal = 100_000.0,
                paymentMethod = "Tunai",
                paidAmount = 100_000.0,
                timestamp = base + 210_000L
            ),
            Transaction(
                invoiceNumber = "INV-S3",
                customerName = "C",
                grandTotal = 50_000.0,
                paymentMethod = "Tunai",
                paidAmount = 50_000.0,
                timestamp = base + 410_000L
            ),
            Transaction(
                invoiceNumber = "INV-S3-QR",
                customerName = "D",
                grandTotal = 75_000.0,
                paymentMethod = "QRIS",
                paidAmount = 75_000.0,
                timestamp = base + 420_000L
            )
        )

        val movements = listOf(
            CashDrawerMovement(
                sessionCode = "KAS-3",
                type = "IN",
                amount = 25_000.0,
                category = "Tambah Modal",
                createdBy = "Dina",
                createdAt = base + 430_000L
            ),
            CashDrawerMovement(
                sessionCode = "KAS-3",
                type = "OUT",
                amount = 15_000.0,
                category = "Ongkir / Kurir",
                createdBy = "Dina",
                createdAt = base + 440_000L
            )
        )

        val recap = calculateCashDrawerPeriodRecap(
            sessions = listOf(oldShift, matchedShift, shortShift, openShift),
            transactions = txs,
            movements = movements,
            startTimestamp = base,
            endTimestamp = base + 500_000L,
            periodLabel = "Bulan Ini",
            nowMillis = base + 450_000L
        )

        assertEquals(3, recap.totalShifts)
        assertEquals(1, recap.openShiftsCount)
        assertEquals(2, recap.closedShiftsCount)
        assertEquals(1, recap.matchedShiftsCount)
        assertEquals(0, recap.overShiftsCount)
        assertEquals(1, recap.shortShiftsCount)
        assertEquals(450_000.0, recap.totalOpeningCash, 0.01) // 200k + 150k + 100k
        assertEquals(250_000.0, recap.totalCashSales, 0.01)   // 100k + 100k + 50k
        assertEquals(75_000.0, recap.totalNonCashSales, 0.01)
        assertEquals(25_000.0, recap.totalManualCashIn, 0.01)
        assertEquals(15_000.0, recap.totalManualCashOut, 0.01)
        assertEquals(550_000.0, recap.totalExpectedClosedCash, 0.01) // 300k + 250k
        assertEquals(540_000.0, recap.totalActualCash, 0.01)         // 300k + 240k
        assertEquals(-10_000.0, recap.totalDiscrepancy, 0.01)        // open shift excluded from discrepancy

        val reportText = buildCashDrawerPeriodReportText("FixPlus", recap) { amt -> "Rp ${amt.toLong()}" }
        assertTrue(reportText.contains("REKAP KAS LACI (BULAN INI) — FIXPLUS"))
        assertTrue(reportText.contains("Total Shift: 3 (Aktif: 1 | Tutup: 2)"))
        assertTrue(reportText.contains("Total Selisih Shift Tutup: Kurang (-Rp 10000)"))
        assertTrue(reportText.contains("Rincian Shift:"))
    }
}

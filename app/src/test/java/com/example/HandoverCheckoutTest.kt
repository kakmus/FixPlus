package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.PaymentStatus
import com.example.data.RepairRecord
import com.example.data.SparePart
import com.example.domain.CheckoutUseCase
import com.example.domain.model.RepairStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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
class HandoverCheckoutTest {

    private lateinit var db: AppDatabase
    private lateinit var checkoutUseCase: CheckoutUseCase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        checkoutUseCase = CheckoutUseCase(db.appDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `dibatalkan handover charges only other fee and cart without deducting usedParts or DP or altering ticket fields`() = runBlocking {
        val dao = db.appDao()
        val repairPartId = dao.insertSparePart(
            SparePart(name = "LCD Original", sku = "LCD-1", stock = 5, costPrice = 100_000.0, sellPrice = 200_000.0)
        ).toInt()
        val retailPartId = dao.insertSparePart(
            SparePart(name = "Tempered Glass", sku = "TG-1", stock = 10, costPrice = 5_000.0, sellPrice = 25_000.0)
        ).toInt()

        val usedPartsJson = JSONArray().put(
            JSONObject()
                .put("partId", repairPartId)
                .put("name", "LCD Original")
                .put("qty", 1)
                .put("sellPrice", 200_000.0)
                .put("costPrice", 100_000.0)
        ).toString()

        val oldUpdatedAt = 1_700_000_000_000L
        val oldCompletedAt = 1_700_000_100_000L
        val oldPointsAwardedAt = 1_700_000_200_000L

        val repairId = dao.insertRepairRecord(
            RepairRecord(
                customerId = null,
                customerName = "Budi",
                customerPhone = "08123456789",
                deviceModel = "Redmi Note 12",
                damageDescription = "LCD pecah",
                status = RepairStatus.DIBATALKAN,
                serviceFee = 100_000.0,
                usedPartsJson = usedPartsJson,
                totalPrice = 300_000.0,
                downPayment = 50_000.0,
                warrantyDays = 30,
                awardedPoints = 15,
                pointsAwardedAt = oldPointsAwardedAt,
                completedAt = oldCompletedAt,
                createdAt = oldUpdatedAt,
                updatedAt = oldUpdatedAt,
                pickedUpAt = null
            )
        ).toInt()

        val itemsJson = JSONArray()
            .put(
                JSONObject()
                    .put("name", "Biaya Lainnya")
                    .put("qty", 1)
                    .put("price", 15_000.0)
                    .put("costPrice", 0.0)
                    .put("itemType", "other")
            )
            .put(
                JSONObject()
                    .put("name", "Tempered Glass")
                    .put("qty", 1)
                    .put("price", 25_000.0)
                    .put("costPrice", 5_000.0)
                    .put("itemType", "retail")
            )
            .toString()

        val tx = checkoutUseCase.execute(
            repairRecordId = repairId,
            customerId = null,
            customerName = "Budi",
            discount = 5_000.0,
            paymentMethod = "Tunai",
            paidAmount = 35_000.0,
            changeAmount = 0.0,
            itemsJson = itemsJson,
            usedPartsJson = "[]",
            usedPartsPrice = 999_000.0,
            adjustedServiceFee = 123_000.0,
            adjustedTotalPrice = 999_000.0,
            warrantyDays = 30,
            paymentStatus = PaymentStatus.LUNAS,
            cartItems = listOf(retailPartId to 1)
        )

        // Subtotal = otherFee (15k) + retail (25k) = 40k; grandTotal = 40k - discount (5k) = 35k (DP NOT deducted, serviceFee = 0, usedParts = 0)
        assertEquals(40_000.0, tx.subtotal, 0.001)
        assertEquals(35_000.0, tx.grandTotal, 0.001)
        assertEquals(0.0, tx.changeAmount, 0.001)

        // Repair part stock MUST stay 5; retail part stock MUST decrease from 10 to 9
        assertEquals(5, dao.getSparePartById(repairPartId)?.stock)
        assertEquals(9, dao.getSparePartById(retailPartId)?.stock)

        // Ticket fields MUST remain untouched except pickedUpAt & updatedAt
        val updatedRepair = dao.getRepairById(repairId)!!
        assertEquals(RepairStatus.DIBATALKAN, updatedRepair.status)
        assertEquals(100_000.0, updatedRepair.serviceFee, 0.001)
        assertEquals(300_000.0, updatedRepair.totalPrice, 0.001)
        assertEquals(usedPartsJson, updatedRepair.usedPartsJson)
        assertEquals(30, updatedRepair.warrantyDays)
        assertEquals(oldCompletedAt, updatedRepair.completedAt)
        assertEquals(15, updatedRepair.awardedPoints)
        assertEquals(oldPointsAwardedAt, updatedRepair.pointsAwardedAt)
        assertNotNull(updatedRepair.pickedUpAt)
        assertTrue(updatedRepair.updatedAt > oldUpdatedAt)
    }

    @Test
    fun `tidak_bisa zero total handover sets pickedUpAt without creating transaction or changing other fields`() = runBlocking {
        val dao = db.appDao()
        val oldUpdatedAt = 1_700_000_000_000L
        val repairId = dao.insertRepairRecord(
            RepairRecord(
                customerId = null,
                customerName = "Sari",
                customerPhone = "08111111111",
                deviceModel = "iPhone 12",
                damageDescription = "IC mati total",
                status = RepairStatus.TIDAK_BISA,
                serviceFee = 50_000.0,
                usedPartsJson = "[]",
                totalPrice = 50_000.0,
                downPayment = 25_000.0,
                warrantyDays = 0,
                awardedPoints = null,
                completedAt = null,
                createdAt = oldUpdatedAt,
                updatedAt = oldUpdatedAt,
                pickedUpAt = null
            )
        ).toInt()

        val repair = dao.getRepairById(repairId)!!
        val now = oldUpdatedAt + 5_000L
        dao.insertRepairRecord(repair.copy(pickedUpAt = repair.pickedUpAt ?: now, updatedAt = now))

        val transactions = dao.getAllTransactions().first()
        assertTrue(transactions.isEmpty())

        val updated = dao.getRepairById(repairId)!!
        assertEquals(RepairStatus.TIDAK_BISA, updated.status)
        assertEquals(50_000.0, updated.serviceFee, 0.001)
        assertEquals(50_000.0, updated.totalPrice, 0.001)
        assertEquals(25_000.0, updated.downPayment ?: 0.0, 0.001)
        assertEquals(0, updated.warrantyDays)
        assertNull(updated.awardedPoints)
        assertNull(updated.completedAt)
        assertEquals(now, updated.pickedUpAt)
        assertEquals(now, updated.updatedAt)
    }

    @Test
    fun `selesai checkout flow remains unchanged`() = runBlocking {
        val dao = db.appDao()
        val repairPartId = dao.insertSparePart(
            SparePart(name = "Baterai", sku = "BAT-1", stock = 5, costPrice = 50_000.0, sellPrice = 100_000.0)
        ).toInt()

        val usedPartsJson = JSONArray().put(
            JSONObject()
                .put("partId", repairPartId)
                .put("name", "Baterai")
                .put("qty", 1)
                .put("sellPrice", 100_000.0)
                .put("costPrice", 50_000.0)
        ).toString()

        val repairId = dao.insertRepairRecord(
            RepairRecord(
                customerId = null,
                customerName = "Andi",
                customerPhone = "08222222222",
                deviceModel = "Samsung A52",
                damageDescription = "Ganti baterai",
                status = RepairStatus.SELESAI,
                serviceFee = 50_000.0,
                usedPartsJson = usedPartsJson,
                totalPrice = 150_000.0,
                downPayment = 40_000.0,
                warrantyDays = 0,
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_000_000L
            )
        ).toInt()

        val tx = checkoutUseCase.execute(
            repairRecordId = repairId,
            customerId = null,
            customerName = "Andi",
            discount = 10_000.0,
            paymentMethod = "Tunai",
            paidAmount = 100_000.0,
            changeAmount = 0.0,
            itemsJson = "[]",
            usedPartsJson = usedPartsJson,
            usedPartsPrice = 100_000.0,
            adjustedServiceFee = 50_000.0,
            adjustedTotalPrice = 150_000.0,
            warrantyDays = 14,
            paymentStatus = PaymentStatus.LUNAS,
            cartItems = emptyList()
        )

        // Subtotal = 50k jasa + 100k baterai = 150k; grandTotal = 150k - 10k diskon - 40k DP = 100k
        assertEquals(150_000.0, tx.subtotal, 0.001)
        assertEquals(100_000.0, tx.grandTotal, 0.001)
        assertEquals(4, dao.getSparePartById(repairPartId)?.stock)

        val updated = dao.getRepairById(repairId)!!
        assertEquals(RepairStatus.DIAMBIL, updated.status)
        assertEquals(14, updated.warrantyDays)
        assertNotNull(updated.pickedUpAt)
    }

    @Test
    fun `isTicketLocked matches exact locking rules`() {
        val base = RepairRecord(
            customerId = null,
            customerName = "Test",
            customerPhone = "0800",
            deviceModel = "HP",
            damageDescription = "Test"
        )
        assertTrue(com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.DIAMBIL, pickedUpAt = null)))
        assertTrue(com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.DIBATALKAN, pickedUpAt = 123L)))
        assertTrue(com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.TIDAK_BISA, pickedUpAt = 123L)))
        assertTrue(!com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.DIBATALKAN, pickedUpAt = null)))
        assertTrue(!com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.TIDAK_BISA, pickedUpAt = null)))
        assertTrue(!com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.SELESAI, pickedUpAt = 123L)))
        assertTrue(!com.example.domain.RepairListHelper.isTicketLocked(base.copy(status = RepairStatus.ANTRI, pickedUpAt = null)))
    }

    @Test
    fun `countActiveTransactionsForRepair excludes voided transactions`() = runBlocking {
        val dao = db.appDao()
        val repairId = dao.insertRepairRecord(
            RepairRecord(
                customerId = null,
                customerName = "Dina",
                customerPhone = "0833",
                deviceModel = "Oppo A5",
                damageDescription = "Batal",
                status = RepairStatus.DIBATALKAN,
                pickedUpAt = 1_700_000_000_000L
            )
        ).toInt()
        assertEquals(0, dao.countActiveTransactionsForRepair(repairId))

        val txId = dao.insertTransaction(
            com.example.data.Transaction(
                invoiceNumber = "INV-1",
                repairRecordId = repairId,
                customerId = null,
                customerName = "Dina",
                subtotal = 10_000.0,
                discount = 0.0,
                grandTotal = 10_000.0,
                paymentMethod = "Tunai",
                paidAmount = 10_000.0,
                changeAmount = 0.0,
                itemsJson = "[]",
                timestamp = 1_700_000_000_000L,
                isVoided = false
            )
        ).toInt()
        assertEquals(1, dao.countActiveTransactionsForRepair(repairId))

        dao.insertTransaction(
            com.example.data.Transaction(
                id = txId,
                invoiceNumber = "INV-1",
                repairRecordId = repairId,
                customerId = null,
                customerName = "Dina",
                subtotal = 10_000.0,
                discount = 0.0,
                grandTotal = 10_000.0,
                paymentMethod = "Tunai",
                paidAmount = 10_000.0,
                changeAmount = 0.0,
                itemsJson = "[]",
                timestamp = 1_700_000_000_000L,
                isVoided = true
            )
        )
        assertEquals(0, dao.countActiveTransactionsForRepair(repairId))
    }
}

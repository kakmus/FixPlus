package com.example

import com.example.data.PointCatalog
import com.example.data.RepairRecord
import com.example.domain.PointSuggestionCandidate
import com.example.domain.ServiceTypeDetector
import com.example.domain.model.RepairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServiceTypeDetectorTest {

    private fun baseRepair(
        damage: String = "",
        usedPartsJson: String = "[]",
        jenisServis: String? = null,
        isWarrantyClaim: Boolean = false
    ) = RepairRecord(
        id = 1,
        customerId = null,
        customerName = "Budi",
        customerPhone = "08123",
        deviceModel = "Samsung A54",
        damageDescription = damage,
        status = RepairStatus.SELESAI,
        usedPartsJson = usedPartsJson,
        jenisServis = jenisServis,
        isWarrantyClaim = isWarrantyClaim
    )

    private val catalog = listOf(
        PointCatalog(id = 1, jenisServis = "Ganti LCD", poin = 30, kataKunci = "lcd, layar, retak", aktif = true),
        PointCatalog(id = 2, jenisServis = "Ganti Baterai", poin = 20, kataKunci = "baterai, batre, kembung, boros", aktif = true),
        PointCatalog(id = 3, jenisServis = "IC Charging", poin = 45, kataKunci = "ic cas, charging, tidak mengisi", aktif = true),
        PointCatalog(id = 4, jenisServis = "Servis Nonaktif", poin = 99, kataKunci = "lcd, baterai", aktif = false),
        PointCatalog(id = 5, jenisServis = "Flashing OS", poin = 25, kataKunci = "", aktif = true)
    )

    @Test
    fun `normalizeText lowercases removes punctuation and collapses spaces`() {
        assertEquals(
            "ganti lcd samsung a54",
            ServiceTypeDetector.normalizeText("Ganti LCD!!  Samsung, A54...")
        )
        assertEquals("", ServiceTypeDetector.normalizeText("   ---   "))
    }

    @Test
    fun `warranty repair is ignored and returns TIDAK_ADA`() {
        val repair = baseRepair(
            damage = "Ganti LCD retak",
            usedPartsJson = """[{"name":"LCD Samsung A54 (Toko Lain)","qty":1}]""",
            isWarrantyClaim = true
        )
        val result = ServiceTypeDetector.detect(repair, catalog)
        assertEquals(ServiceTypeDetector.CONFIDENCE_NONE, result.confidence)
        assertTrue(result.candidates.isEmpty())
    }

    @Test
    fun `part name match weighs 2x compared to damage description match`() {
        val repair = baseRepair(
            damage = "Baterai boros",
            usedPartsJson = """[{"name":"LCD Samsung A54 (Toko Lain)","qty":1}]"""
        )
        val result = ServiceTypeDetector.detect(repair, catalog)
        // Ganti LCD: "lcd" in parts (+2)
        // Ganti Baterai: "baterai" (+1) + "boros" (+1) = 2
        assertEquals(2, result.candidates.size)
        val lcd = result.candidates.first { it.catalogId == 1 }
        val battery = result.candidates.first { it.catalogId == 2 }
        assertEquals(2, lcd.skor)
        assertTrue(lcd.alasan.contains("part"))
        assertEquals(2, battery.skor)
        // Skor seri (2 vs 2) -> SEDANG
        assertEquals(ServiceTypeDetector.CONFIDENCE_MEDIUM, result.confidence)
    }

    @Test
    fun `single candidate produces TINGGI confidence`() {
        val repair = baseRepair(damage = "Layar retak parah")
        val result = ServiceTypeDetector.detect(repair, catalog)
        assertEquals(1, result.candidates.size)
        assertEquals("Ganti LCD", result.candidates.first().jenis)
        assertEquals(2, result.candidates.first().skor)
        assertEquals(ServiceTypeDetector.CONFIDENCE_HIGH, result.confidence)
    }

    @Test
    fun `clear score lead produces TINGGI confidence`() {
        val repair = baseRepair(
            damage = "Layar retak dan baterai kembung",
            usedPartsJson = """[{"name":"LCD Original","qty":1}]"""
        )
        // Ganti LCD: "lcd" in part (+2) + "layar" (+1) + "retak" (+1) = 4
        // Ganti Baterai: "baterai" (+1) + "kembung" (+1) = 2
        val result = ServiceTypeDetector.detect(repair, catalog)
        assertEquals(2, result.candidates.size)
        assertEquals("Ganti LCD", result.candidates[0].jenis)
        assertEquals(4, result.candidates[0].skor)
        assertEquals(2, result.candidates[1].skor)
        assertEquals(ServiceTypeDetector.CONFIDENCE_HIGH, result.confidence)
    }

    @Test
    fun `inactive catalogs are ignored and jenisServis exact match works when kataKunci blank`() {
        val repair = baseRepair(damage = "bootloop", jenisServis = "Flashing OS")
        val result = ServiceTypeDetector.detect(repair, catalog)
        assertEquals(1, result.candidates.size)
        assertEquals("Flashing OS", result.candidates.first().jenis)
        assertEquals(1, result.candidates.first().skor)
        assertEquals(ServiceTypeDetector.CONFIDENCE_HIGH, result.confidence)
    }

    @Test
    fun `no matching keywords produces TIDAK_ADA`() {
        val repair = baseRepair(damage = "bunyi aneh saat ditekan")
        val result = ServiceTypeDetector.detect(repair, catalog)
        assertEquals(ServiceTypeDetector.CONFIDENCE_NONE, result.confidence)
        assertTrue(result.candidates.isEmpty())
    }

    @Test
    fun `encodeCandidates and decodeCandidates round trip accurately`() {
        val input = listOf(
            PointSuggestionCandidate(1, "Ganti LCD", 30, 4, "lcd (part), layar, retak"),
            PointSuggestionCandidate(2, "Ganti Baterai", 20, 2, "baterai, kembung")
        )
        val json = ServiceTypeDetector.encodeCandidates(input)
        val output = ServiceTypeDetector.decodeCandidates(json)
        assertEquals(input, output)
    }

    @Test
    fun `extractSuggestedKeywords removes stopwords numbers and existing keywords`() {
        val repair = baseRepair(
            damage = "hp tidak bisa speaker sember 1234",
            usedPartsJson = """[{"name":"Buzzer Atas (Toko Lain)","qty":1}]"""
        )
        val suggested = ServiceTypeDetector.extractSuggestedKeywords(repair, "speaker, lama")
        val tokens = suggested.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        assertTrue(tokens.contains("sember"))
        assertTrue(tokens.contains("buzzer"))
        assertTrue(tokens.contains("atas"))
        assertTrue(!tokens.contains("speaker"))
        assertTrue(!tokens.contains("tidak"))
        assertTrue(!tokens.contains("1234"))
    }

    @Test
    fun `mergeKeywords deduplicates case-insensitively`() {
        assertEquals(
            "lcd, layar, AMOLED",
            ServiceTypeDetector.mergeKeywords("lcd, layar", "LCD, AMOLED, Layar")
        )
    }
}

package com.example

import com.example.data.PointCatalog
import com.example.domain.PointCatalogSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PointCatalogSeedTest {

    @Test
    fun `seed list contains exact 18 entries across Ringan Sedang Berat with unique names`() {
        val items = PointCatalogSeed.items
        assertEquals(18, items.size)
        assertEquals(5, items.count { it.category == "Ringan" })
        assertEquals(7, items.count { it.category == "Sedang" })
        assertEquals(6, items.count { it.category == "Berat" })

        val normalizedNames = items.map { it.jenisServis.trim().lowercase() }
        assertEquals(items.size, normalizedNames.toSet().size)
        assertTrue(items.all { it.poin > 0 && it.kataKunci.isNotBlank() })
    }

    @Test
    fun `seed list matches requested points for representative entries`() {
        val byName = PointCatalogSeed.items.associateBy { it.jenisServis }
        assertEquals(10, byName["Software / update / reset"]?.poin)
        assertEquals(5, byName["Bersih konektor / port cas"]?.poin)
        assertEquals(15, byName["Ganti baterai"]?.poin)
        assertEquals(25, byName["Ganti LCD / touchscreen"]?.poin)
        assertEquals(20, byName["Ganti kaca belakang / back cover"]?.poin)
        assertEquals(50, byName["Mati total (cek jalur board)"]?.poin)
        assertEquals(40, byName["Perbaikan WiFi / Bluetooth"]?.poin)
        assertEquals(75, byName["Ganti eMMC / UFS / reball"]?.poin)
    }

    @Test
    fun `preview adds all 18 when catalog is empty`() {
        val preview = PointCatalogSeed.preview(emptyList())
        assertEquals(18, preview.toAdd.size)
        assertEquals(0, preview.skipped.size)
    }

    @Test
    fun `preview skips existing entries case-insensitively including inactive ones`() {
        val existing = listOf(
            PointCatalog(id = 1, jenisServis = "  ganti baterai  ", poin = 99, kataKunci = "custom", aktif = true),
            PointCatalog(id = 2, jenisServis = "GANTI KAMERA", poin = 3, kataKunci = "custom", aktif = false),
            PointCatalog(id = 3, jenisServis = "Servis Kustom Admin", poin = 40, kataKunci = "kustom", aktif = true)
        )
        val preview = PointCatalogSeed.preview(existing)
        assertEquals(16, preview.toAdd.size)
        assertEquals(2, preview.skipped.size)
        val skippedNames = preview.skipped.map { it.jenisServis }.toSet()
        assertTrue(skippedNames.contains("Ganti baterai"))
        assertTrue(skippedNames.contains("Ganti kamera"))
    }

    @Test
    fun `preview adds nothing when all seed entries already exist`() {
        val existing = PointCatalogSeed.items.mapIndexed { idx, item ->
            PointCatalog(
                id = idx + 1,
                jenisServis = item.jenisServis.uppercase(),
                poin = 1,
                kataKunci = "diubah admin",
                aktif = true
            )
        }
        val preview = PointCatalogSeed.preview(existing)
        assertEquals(0, preview.toAdd.size)
        assertEquals(18, preview.skipped.size)
    }
}

package com.example.domain

import com.example.data.PointCatalog
import java.util.Locale

data class PointCatalogSeedItem(
    val category: String,
    val jenisServis: String,
    val poin: Int,
    val kataKunci: String
)

data class PointCatalogSeedPreview(
    val toAdd: List<PointCatalogSeedItem>,
    val skipped: List<PointCatalogSeedItem>
)

data class PointCatalogSeedResult(
    val addedCount: Int,
    val skippedCount: Int
)

/**
 * Daftar awal Katalog Poin servis (hanya dimuat saat Admin menekan tombol "Muat daftar awal").
 * Tidak pernah mengisi otomatis dan tidak menimpa entri yang sudah ada di katalog.
 */
object PointCatalogSeed {

    val items: List<PointCatalogSeedItem> = listOf(
        // Ringan
        PointCatalogSeedItem(
            category = "Ringan",
            jenisServis = "Software / update / reset",
            poin = 10,
            kataKunci = "software, update, reset, instal ulang, lemot, hang, aplikasi, format, flash ringan"
        ),
        PointCatalogSeedItem(
            category = "Ringan",
            jenisServis = "Bersih konektor / port cas",
            poin = 5,
            kataKunci = "bersih, port, konektor kotor, cas lambat, kotor"
        ),
        PointCatalogSeedItem(
            category = "Ringan",
            jenisServis = "Ganti tombol power/volume",
            poin = 10,
            kataKunci = "tombol power, tombol volume, power, volume, tombol keras, flexible tombol"
        ),
        PointCatalogSeedItem(
            category = "Ringan",
            jenisServis = "Ganti speaker / earpiece / mic",
            poin = 10,
            kataKunci = "speaker, earpiece, mic, suara kecil, tidak ada suara, suara pecah, lawan bicara tidak dengar"
        ),
        PointCatalogSeedItem(
            category = "Ringan",
            jenisServis = "Ganti kamera",
            poin = 10,
            kataKunci = "kamera, camera, kamera blur, kamera hitam, kamera depan, kamera belakang"
        ),

        // Sedang
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Ganti baterai",
            poin = 15,
            kataKunci = "baterai, batre, boros, drop, kembung, cepat habis, mati sendiri"
        ),
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Ganti LCD / touchscreen",
            poin = 25,
            kataKunci = "lcd, layar, display, touchscreen, ts, pecah, bergaris, bintik, blank, layar hitam, retak"
        ),
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Ganti konektor cas",
            poin = 25,
            kataKunci = "konektor cas, tidak ngecas, tidak bisa cas, port cas rusak, cas putus-putus, sub board, papan cas"
        ),
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Flash firmware / bootloop",
            poin = 25,
            kataKunci = "bootloop, restart sendiri, logo, stuck logo, hang logo, flash, firmware, brick"
        ),
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Ganti kaca belakang / back cover",
            poin = 20,
            kataKunci = "kaca belakang, back cover, backdoor, back glass, tutup belakang"
        ),
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Ganti sensor / fingerprint",
            poin = 20,
            kataKunci = "sidik jari, fingerprint, face unlock, sensor, proximity, sensor jari"
        ),
        PointCatalogSeedItem(
            category = "Sedang",
            jenisServis = "Kena air / pembersihan ultrasonik",
            poin = 25,
            kataKunci = "kena air, basah, water damage, jatuh ke air, korosi, cuci board, ultrasonik"
        ),

        // Berat
        PointCatalogSeedItem(
            category = "Berat",
            jenisServis = "Mati total (cek jalur board)",
            poin = 50,
            kataKunci = "mati total, matot, tidak hidup, tidak menyala, short, tidak ada tanda hidup, konslet"
        ),
        PointCatalogSeedItem(
            category = "Berat",
            jenisServis = "Ganti IC power / IC charging",
            poin = 50,
            kataKunci = "ic power, pmic, ic charging, ic cas, tidak ngecas ic, panas, ic charger"
        ),
        PointCatalogSeedItem(
            category = "Berat",
            jenisServis = "Perbaikan sinyal / IMEI / baseband",
            poin = 50,
            kataKunci = "tidak ada sinyal, no service, imei, baseband, sinyal hilang, simcard tidak terbaca, jaringan"
        ),
        PointCatalogSeedItem(
            category = "Berat",
            jenisServis = "Perbaikan WiFi / Bluetooth",
            poin = 40,
            kataKunci = "wifi, bluetooth, wifi tidak bisa on, tidak konek, wifi mati"
        ),
        PointCatalogSeedItem(
            category = "Berat",
            jenisServis = "Ganti IC backlight / IC display",
            poin = 40,
            kataKunci = "backlight, ic display, ic lampu, layar gelap, layar redup, lcd ok tapi gelap"
        ),
        PointCatalogSeedItem(
            category = "Berat",
            jenisServis = "Ganti eMMC / UFS / reball",
            poin = 75,
            kataKunci = "emmc, ufs, reball, reflow, memori rusak, storage rusak, cpu, dead emmc"
        )
    )

    private fun normalizeKey(name: String): String = name.trim().lowercase(Locale.ROOT)

    /**
     * Menghitung item yang akan ditambahkan dan yang dilewati karena namanya sudah ada di katalog
     * (case-insensitive & trim, termasuk entri yang sedang nonaktif).
     */
    fun preview(existingCatalogs: List<PointCatalog>): PointCatalogSeedPreview {
        val existingKeys = existingCatalogs.map { normalizeKey(it.jenisServis) }.toSet()
        val toAdd = mutableListOf<PointCatalogSeedItem>()
        val skipped = mutableListOf<PointCatalogSeedItem>()
        for (item in items) {
            if (normalizeKey(item.jenisServis) in existingKeys) {
                skipped.add(item)
            } else {
                toAdd.add(item)
            }
        }
        return PointCatalogSeedPreview(toAdd = toAdd, skipped = skipped)
    }
}

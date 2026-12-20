package com.example.domain

import com.example.data.PointCatalog
import com.example.data.RepairRecord
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class PointSuggestionCandidate(
    val catalogId: Int,
    val jenis: String,
    val poin: Int,
    val skor: Int,
    val alasan: String
)

data class ServiceDetectionResult(
    val candidates: List<PointSuggestionCandidate>,
    val confidence: String
)

/**
 * Mesin deteksi jenis servis otomatis berbasis kata kunci dari Katalog Poin aktif.
 * Fungsi murni tanpa efek samping — poin tidak pernah diterapkan otomatis.
 */
object ServiceTypeDetector {
    const val CONFIDENCE_HIGH = "TINGGI"
    const val CONFIDENCE_MEDIUM = "SEDANG"
    const val CONFIDENCE_NONE = "TIDAK_ADA"

    const val STATUS_PENDING = "MENUNGGU"
    const val STATUS_APPROVED = "DISETUJUI"
    const val STATUS_REJECTED = "DITOLAK"

    private val STOP_WORDS = setOf(
        "dan", "atau", "yang", "yg", "di", "ke", "dari", "pada", "untuk",
        "tidak", "bisa", "ga", "gak", "enggak", "tdk", "rusak", "error",
        "hp", "unit", "servis", "service", "tolong", "minta", "cek",
        "ada", "sudah", "belum", "lagi", "aja", "saja", "karena", "habis",
        "kena", "mau", "jadi", "sama", "dengan", "dgn", "nih", "nya"
    )

    fun normalizeText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun extractPartNames(usedPartsJson: String): List<String> {
        if (usedPartsJson.isBlank() || usedPartsJson.trim() == "[]") return emptyList()
        return try {
            val arr = JSONArray(usedPartsJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "")
                        .removeSuffix(" (Toko Lain)")
                        .trim()
                    if (name.isNotEmpty()) add(name)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun containsPhrase(normalizedHaystack: String, normalizedPhrase: String): Boolean {
        if (normalizedHaystack.isEmpty() || normalizedPhrase.isEmpty()) return false
        return " $normalizedHaystack ".contains(" $normalizedPhrase ")
    }

    /**
     * Deteksi kandidat jenis servis dari Katalog Poin aktif.
     * - Klaim garansi selalu diabaikan (TIDAK_ADA).
     * - Sumber teks: damageDescription + nama part dari usedPartsJson + jenisServis bila ada.
     * - Skor = jumlah kata kunci cocok; kecocokan pada nama part berbobot 2x.
     * - Kepercayaan:
     *   - TIDAK_ADA bila tidak ada kandidat
     *   - TINGGI bila tepat 1 kandidat atau skor teratas jelas lebih tinggi (selisih >= 2 atau >= 2x runner-up)
     *   - SEDANG bila ada beberapa kandidat dengan skor berdekatan
     */
    fun detect(
        repair: RepairRecord,
        activeCatalogs: List<PointCatalog>
    ): ServiceDetectionResult {
        if (repair.isWarrantyClaim) {
            return ServiceDetectionResult(emptyList(), CONFIDENCE_NONE)
        }
        val activeOnly = activeCatalogs.filter { it.aktif }
        if (activeOnly.isEmpty()) {
            return ServiceDetectionResult(emptyList(), CONFIDENCE_NONE)
        }

        val damageText = normalizeText(repair.damageDescription)
        val partsText = normalizeText(extractPartNames(repair.usedPartsJson).joinToString(" "))
        val jenisText = normalizeText(repair.jenisServis.orEmpty())

        val candidates = mutableListOf<PointSuggestionCandidate>()

        for (catalog in activeOnly) {
            val rawKeywords = catalog.kataKunci
                .split(",")
                .map { normalizeText(it) }
                .filter { it.isNotEmpty() }
                .distinct()

            var score = 0
            val matchedReasons = mutableListOf<String>()

            for (kw in rawKeywords) {
                val inParts = containsPhrase(partsText, kw)
                val inDamage = containsPhrase(damageText, kw)
                val inJenis = containsPhrase(jenisText, kw)

                when {
                    inParts -> {
                        score += 2
                        matchedReasons.add("$kw (part)")
                    }
                    inDamage || inJenis -> {
                        score += 1
                        matchedReasons.add(kw)
                    }
                }
            }

            // Jika jenisServis pada servis cocok persis dengan nama katalog dan belum menyumbang skor kata kunci
            val normalizedCatalogJenis = normalizeText(catalog.jenisServis)
            if (score == 0 && normalizedCatalogJenis.isNotEmpty() && containsPhrase(jenisText, normalizedCatalogJenis)) {
                score += 1
                matchedReasons.add("jenis: ${catalog.jenisServis.trim()}")
            }

            if (score > 0) {
                candidates.add(
                    PointSuggestionCandidate(
                        catalogId = catalog.id,
                        jenis = catalog.jenisServis.trim(),
                        poin = catalog.poin.coerceAtLeast(0),
                        skor = score,
                        alasan = matchedReasons.distinct().joinToString(", ")
                    )
                )
            }
        }

        val sorted = candidates.sortedWith(
            compareByDescending<PointSuggestionCandidate> { it.skor }
                .thenBy { it.jenis.lowercase(Locale.ROOT) }
        )

        val confidence = when {
            sorted.isEmpty() -> CONFIDENCE_NONE
            sorted.size == 1 -> CONFIDENCE_HIGH
            else -> {
                val top = sorted[0].skor
                val second = sorted[1].skor
                if (top - second >= 2 || top >= second * 2) CONFIDENCE_HIGH else CONFIDENCE_MEDIUM
            }
        }

        return ServiceDetectionResult(sorted, confidence)
    }

    fun encodeCandidates(candidates: List<PointSuggestionCandidate>): String {
        val arr = JSONArray()
        for (c in candidates) {
            val obj = JSONObject()
            obj.put("catalogId", c.catalogId)
            obj.put("jenis", c.jenis)
            obj.put("poin", c.poin)
            obj.put("skor", c.skor)
            obj.put("alasan", c.alasan)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeCandidates(json: String): List<PointSuggestionCandidate> {
        if (json.isBlank() || json.trim() == "[]") return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val jenis = obj.optString("jenis", "").trim()
                    if (jenis.isEmpty()) continue
                    add(
                        PointSuggestionCandidate(
                            catalogId = obj.optInt("catalogId", 0),
                            jenis = jenis,
                            poin = obj.optInt("poin", 0).coerceAtLeast(0),
                            skor = obj.optInt("skor", 0).coerceAtLeast(0),
                            alasan = obj.optString("alasan", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Mengambil usulan kata kunci baru dari deskripsi servis/part/jenis untuk fitur
     * "Simpan kata kunci ke entri ini" saat Admin memilih entri katalog berbeda.
     */
    fun extractSuggestedKeywords(repair: RepairRecord, existingKeywords: String): String {
        val existingSet = existingKeywords
            .split(",")
            .map { normalizeText(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        val sourceTokens = buildList {
            addAll(normalizeText(repair.damageDescription).split(" "))
            addAll(normalizeText(extractPartNames(repair.usedPartsJson).joinToString(" ")).split(" "))
            addAll(normalizeText(repair.jenisServis.orEmpty()).split(" "))
        }

        return sourceTokens
            .map { it.trim() }
            .filter { it.length >= 3 && it !in STOP_WORDS && it !in existingSet && !it.all { ch -> ch.isDigit() } }
            .distinct()
            .take(5)
            .joinToString(", ")
    }

    /**
     * Menggabungkan kata kunci lama dengan kata kunci tambahan tanpa duplikat (case-insensitive).
     */
    fun mergeKeywords(existingKeywords: String, additions: String): String {
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        listOf(existingKeywords, additions).forEach { raw ->
            raw.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { kw ->
                    val norm = normalizeText(kw)
                    if (norm.isNotEmpty() && seen.add(norm)) {
                        result.add(kw)
                    }
                }
        }
        return result.joinToString(", ")
    }
}

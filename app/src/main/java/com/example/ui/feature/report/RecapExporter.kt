package com.example.ui.feature.report

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.IjinStatus
import com.example.data.RecapUiState
import com.example.domain.EmployeePayrollCalculator
import com.example.domain.model.RepairStatus
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RecapExporter {

    private val TAB_SLUGS = listOf(
        "ringkasan",
        "kehadiran",
        "poin",
        "kerjaan",
        "gaji",
        "ijin",
        "bon"
    )

    fun tabSlug(tabIndex: Int): String = TAB_SLUGS.getOrElse(tabIndex) { "ringkasan" }

    fun buildFileName(
        fromMillis: Long,
        toMillis: Long,
        tabSlug: String,
        extension: String
    ): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val start = if (fromMillis > 0L) dateFmt.format(Date(minOf(fromMillis, toMillis))) else "awal"
        val end = if (toMillis > 0L) dateFmt.format(Date(maxOf(fromMillis, toMillis))) else "akhir"
        val safeTab = tabSlug.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9-]"), "-")
        return "rekap-teknisi-$start-$end-$safeTab.$extension"
    }

    fun buildCsvContent(
        state: RecapUiState,
        tabIndex: Int,
        singleTechnicianSelected: Boolean
    ): String {
        val sb = StringBuilder()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dateTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)

        fun row(vararg values: Any?) {
            sb.appendLine(values.joinToString(",") { csvEscape(it?.toString().orEmpty()) })
        }

        when (tabIndex) {
            0 -> { // Ringkasan
                row("Teknisi", "Hadir", "Ijin Disetujui", "Tidak Masuk", "Poin", "Selesai", "Garansi", "Gaji Bersih", "Sisa Bon", "Status Tarif")
                state.ringkasan.forEach { item ->
                    val statusTarif = when {
                        item.isCompletelyEmpty -> "Tarif belum diatur"
                        item.missingWeeksCount > 0 -> "Belum lengkap"
                        else -> "Lengkap"
                    }
                    row(
                        item.namaTeknisi,
                        item.totalHariHadir,
                        item.totalHariIjinDisetujui,
                        item.totalHariTidakMasuk,
                        item.totalPoin,
                        item.totalKerjaanSelesai,
                        item.totalKerjaanGaransi,
                        item.totalGajiBersih?.let { formatNumberPlain(it) } ?: "—",
                        formatNumberPlain(item.sisaBonAktif),
                        statusTarif
                    )
                }
                val validSummary = state.ringkasan.filter { !it.isCompletelyEmpty }
                val hasIncomplete = state.ringkasan.any { !it.allWeeksHaveSnapshot }
                row(
                    "Total",
                    state.ringkasan.sumOf { it.totalHariHadir },
                    state.ringkasan.sumOf { it.totalHariIjinDisetujui },
                    state.ringkasan.sumOf { it.totalHariTidakMasuk },
                    state.ringkasan.sumOf { it.totalPoin },
                    state.ringkasan.sumOf { it.totalKerjaanSelesai },
                    state.ringkasan.sumOf { it.totalKerjaanGaransi },
                    if (validSummary.isEmpty()) "—" else formatNumberPlain(validSummary.sumOf { it.totalGajiBersih ?: 0.0 }),
                    formatNumberPlain(state.ringkasan.sumOf { it.sisaBonAktif }),
                    if (hasIncomplete) "Belum lengkap" else "Lengkap"
                )
            }

            1 -> { // Kehadiran
                row("Tanggal", "Teknisi", "Masuk", "Pulang", "Status", "Terlambat (Menit)", "Catatan")
                val seen = mutableSetOf<Pair<Int, String>>()
                state.kehadiran.forEach { att ->
                    seen.add(att.teknisiId to att.dateKey)
                    val statusLabel = if (att.isLate || att.status.equals("TERLAMBAT", ignoreCase = true)) "Telat" else "Hadir"
                    row(
                        att.dateKey,
                        att.namaTeknisi,
                        timeFmt.format(Date(att.checkInAt)),
                        att.checkOutAt?.let { timeFmt.format(Date(it)) } ?: "-",
                        statusLabel,
                        att.lateMinutes,
                        att.notes
                    )
                }
                state.ijin.filter { it.status == IjinStatus.DISETUJUI }.forEach { ij ->
                    if (seen.add(ij.teknisiId to ij.dateKey)) {
                        row(ij.dateKey, ij.namaTeknisi, "-", "-", "Ijin", 0, ij.alasan)
                    }
                }
                val totalHadir = state.ringkasan.sumOf { it.totalHariHadir }
                val totalIjin = state.ringkasan.sumOf { it.totalHariIjinDisetujui }
                val totalAlpa = (state.ringkasan.sumOf { it.totalHariTidakMasuk } - totalIjin).coerceAtLeast(0)
                row("Total", "", "Hadir: $totalHadir", "Ijin: $totalIjin", "Alpa: $totalAlpa", "", "")
            }

            2 -> { // Poin
                row("Servis", "Perangkat", "Teknisi", "Jenis", "Poin", "Tanggal", "Keterangan")
                state.poin.forEach { item ->
                    val jenis = when {
                        item.sourceType == "PENYESUAIAN" -> "Penyesuaian"
                        item.isWarrantyClaim -> "Garansi"
                        else -> "Servis"
                    }
                    row(
                        item.serviceId,
                        item.deviceModel,
                        item.namaTeknisi,
                        jenis,
                        item.points,
                        dateFmt.format(Date(item.timestamp)),
                        item.reason
                    )
                }
                row("Total", "", "", "${state.poin.size} item", state.poin.sumOf { it.points }.coerceAtLeast(0), "", "")
            }

            3 -> { // Kerjaan
                row("No Servis", "Perangkat", "Pelanggan", "Teknisi", "Jenis", "Status", "Tanggal Selesai", "Poin")
                state.kerjaan.forEach { item ->
                    row(
                        item.serviceId,
                        item.deviceModel,
                        item.customerName,
                        item.namaTeknisi,
                        if (item.isWarrantyClaim) "Garansi" else "Reguler",
                        statusLabel(item.status),
                        item.completedAt?.let { dateFmt.format(Date(it)) } ?: "-",
                        item.effectivePoints
                    )
                }
                val selesai = state.kerjaan.count { EmployeePayrollCalculator.isCompletedStatus(it.status) }
                val batal = state.kerjaan.count { it.status == RepairStatus.DIBATALKAN || it.status == RepairStatus.TIDAK_BISA }
                val proses = (state.kerjaan.size - selesai - batal).coerceAtLeast(0)
                row("Total", "${state.kerjaan.size} unit", "", "", "", "Selesai:$selesai Proses:$proses Batal:$batal", "", state.kerjaan.sumOf { it.effectivePoints })
            }

            4 -> { // Gaji
                if (singleTechnicianSelected && state.ringkasan.size == 1) {
                    val summary = state.ringkasan.first()
                    val techGaji = state.gaji.filter { it.teknisiId == summary.teknisiId }
                    val validWeeks = techGaji.filter { it.hasSnapshot }
                    val totalHadir = validWeeks.sumOf { it.hariHadir }
                    val totalPoin = validWeeks.sumOf { it.totalPoin }
                    val potongan = techGaji.sumOf { it.potonganBon }

                    row("Komponen", "Hitungan", "Jumlah")
                    row(
                        "Gaji harian",
                        when {
                            validWeeks.isEmpty() -> "Tarif belum diatur"
                            techGaji.size == 1 && techGaji.first().tarifHarian != null ->
                                "$totalHadir hari x ${formatNumberPlain(techGaji.first().tarifHarian!!)}"
                            else -> "$totalHadir hari (${validWeeks.size}/${techGaji.size} minggu)"
                        },
                        summary.totalGajiPokok?.let { formatNumberPlain(it) } ?: "—"
                    )
                    row(
                        "Poin servis",
                        when {
                            validWeeks.isEmpty() -> "Tarif belum diatur"
                            techGaji.size == 1 && techGaji.first().nilaiPoin != null ->
                                "$totalPoin poin x ${formatNumberPlain(techGaji.first().nilaiPoin!!)}"
                            else -> "$totalPoin poin (${validWeeks.size}/${techGaji.size} minggu)"
                        },
                        summary.totalPendapatanPoin?.let { formatNumberPlain(it) } ?: "—"
                    )
                    row(
                        "Bonus target",
                        when {
                            validWeeks.isEmpty() -> "Tarif belum diatur"
                            techGaji.size == 1 -> "Target ${techGaji.first().targetPoin ?: 0} poin"
                            else -> "${validWeeks.count { (it.bonusTarget ?: 0.0) > 0.0 }}/${validWeeks.size} minggu"
                        },
                        summary.totalBonus?.let { formatNumberPlain(it) } ?: "—"
                    )
                    row("Potongan bon", "Potongan periode ini", formatNumberPlain(-potongan))
                    row(
                        "Gaji bersih",
                        if (!summary.allWeeksHaveSnapshot) "${summary.namaTeknisi} (Belum lengkap)" else summary.namaTeknisi,
                        summary.totalGajiBersih?.let { formatNumberPlain(it) } ?: "—"
                    )
                } else {
                    val potonganByTech = state.gaji.groupBy { it.teknisiId }.mapValues { (_, list) -> list.sumOf { it.potonganBon } }
                    val validRows = state.ringkasan.filter { !it.isCompletelyEmpty }
                    val hasIncomplete = state.ringkasan.any { !it.allWeeksHaveSnapshot }
                    row("Teknisi", "Hadir", "Poin", "Gaji Harian", "Pendapatan Poin", "Bonus Target", "Potongan Bon", "Gaji Bersih", "Snapshot Lengkap")
                    state.ringkasan.forEach { item ->
                        row(
                            item.namaTeknisi,
                            item.totalHariHadir,
                            item.totalPoin,
                            item.totalGajiPokok?.let { formatNumberPlain(it) } ?: "—",
                            item.totalPendapatanPoin?.let { formatNumberPlain(it) } ?: "—",
                            item.totalBonus?.let { formatNumberPlain(it) } ?: "—",
                            formatNumberPlain(potonganByTech[item.teknisiId] ?: 0.0),
                            item.totalGajiBersih?.let { formatNumberPlain(it) } ?: "—",
                            when {
                                item.isCompletelyEmpty -> "Tarif belum diatur"
                                item.allWeeksHaveSnapshot -> "Ya"
                                else -> "Belum lengkap"
                            }
                        )
                    }
                    row(
                        "Total",
                        state.ringkasan.sumOf { it.totalHariHadir },
                        state.ringkasan.sumOf { it.totalPoin },
                        if (validRows.isEmpty()) "—" else formatNumberPlain(validRows.sumOf { it.totalGajiPokok ?: 0.0 }),
                        if (validRows.isEmpty()) "—" else formatNumberPlain(validRows.sumOf { it.totalPendapatanPoin ?: 0.0 }),
                        if (validRows.isEmpty()) "—" else formatNumberPlain(validRows.sumOf { it.totalBonus ?: 0.0 }),
                        formatNumberPlain(state.gaji.sumOf { it.potonganBon }),
                        if (validRows.isEmpty()) "—" else formatNumberPlain(validRows.sumOf { it.totalGajiBersih ?: 0.0 }),
                        if (hasIncomplete) "Belum lengkap" else "Lengkap"
                    )
                }
            }

            5 -> { // Ijin
                row("Tanggal", "Teknisi", "Alasan", "Status", "Sumber")
                state.ijin.forEach { item ->
                    row(
                        item.dateKey,
                        item.namaTeknisi,
                        item.alasan,
                        when (item.status) {
                            IjinStatus.DISETUJUI -> "Disetujui"
                            IjinStatus.DITOLAK -> "Ditolak"
                            IjinStatus.DIAJUKAN -> "Diajukan"
                        },
                        item.source
                    )
                }
            }

            6 -> { // Bon
                row("Tanggal", "Teknisi", "Nominal", "Keterangan", "Potongan Periode", "Total Potongan", "Sisa")
                state.bon.forEach { item ->
                    row(
                        dateTimeFmt.format(Date(item.tanggal)),
                        item.namaTeknisi,
                        formatNumberPlain(item.nominal),
                        item.keterangan,
                        formatNumberPlain(item.totalPotonganPeriode),
                        formatNumberPlain(item.totalPotonganKeseluruhan),
                        formatNumberPlain(item.sisaBon)
                    )
                }
                row(
                    "Total",
                    "",
                    formatNumberPlain(state.bon.sumOf { it.nominal }),
                    "",
                    formatNumberPlain(state.bon.sumOf { it.totalPotonganPeriode }),
                    formatNumberPlain(state.bon.sumOf { it.totalPotonganKeseluruhan }),
                    formatNumberPlain(state.bon.sumOf { it.sisaBon })
                )
            }
        }
        return sb.toString()
    }

    fun exportCsvAndShare(
        context: Context,
        state: RecapUiState,
        tabIndex: Int,
        singleTechnicianSelected: Boolean
    ): Result<String> {
        return runCatching {
            val slug = tabSlug(tabIndex)
            val fileName = buildFileName(state.fromMillis, state.toMillis, slug, "csv")
            val csv = "\uFEFF" + buildCsvContent(state, tabIndex, singleTechnicianSelected)
            val file = File(context.cacheDir, fileName)
            file.writeText(csv, Charsets.UTF_8)
            shareFile(context, file, "text/csv", "Bagikan Rekap CSV")
            fileName
        }
    }

    fun exportPdfAndShare(
        context: Context,
        state: RecapUiState,
        technicianFilterLabel: String,
        singleTechnicianSelected: Boolean,
        formatCurrency: (Double) -> String = ::defaultRupiah
    ): Result<String> {
        return runCatching {
            val fileName = buildFileName(state.fromMillis, state.toMillis, "ringkasan-gaji", "pdf")
            val file = File(context.cacheDir, fileName)
            writeSummaryAndPayrollPdf(
                file = file,
                state = state,
                technicianFilterLabel = technicianFilterLabel,
                singleTechnicianSelected = singleTechnicianSelected,
                formatCurrency = formatCurrency
            )
            shareFile(context, file, "application/pdf", "Bagikan Arsip Gaji PDF")
            fileName
        }
    }

    private fun shareFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun writeSummaryAndPayrollPdf(
        file: File,
        state: RecapUiState,
        technicianFilterLabel: String,
        singleTechnicianSelected: Boolean,
        formatCurrency: (Double) -> String
    ) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - (margin * 2f)
        val dateDisplay = SimpleDateFormat("dd MMM yyyy", Locale("id", "ID"))
        val printTime = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).format(Date())

        val primaryColor = Color.parseColor("#006D32")
        val headerBgColor = Color.parseColor("#E8F3D6")
        val zebraColor = Color.parseColor("#F5F8F2")
        val dividerColor = Color.parseColor("#CBD5C8")
        val textDark = Color.parseColor("#11130F")
        val textMuted = Color.parseColor("#4A5246")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textDark
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textDark
            textSize = 8.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted
            textSize = 8f
        }
        val totalTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 0.8f
        }

        val doc = PdfDocument()
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas
        var y = 0f

        fun drawBanner() {
            fillPaint.color = primaryColor
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 74f, fillPaint)
            canvas.drawText("Rekap Teknisi — Arsip Gaji Mingguan", margin, 32f, titlePaint)
            val rangeStr = "${dateDisplay.format(Date(state.fromMillis))} - ${dateDisplay.format(Date(state.toMillis))}"
            canvas.drawText("Periode: $rangeStr  |  Filter: $technicianFilterLabel", margin, 50f, subtitlePaint)
            canvas.drawText("Dicetak: $printTime", margin, 64f, subtitlePaint)
            y = 96f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 40f) {
                canvas.drawText("Halaman $pageNum", pageWidth - margin - 52f, pageHeight - 18f, mutedPaint)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 40f
            }
        }

        fun drawTableRow(
            values: List<String>,
            widths: List<Float>,
            alignRight: List<Boolean>,
            paint: Paint,
            bgColor: Int?,
            height: Float = 22f
        ) {
            ensureSpace(height + 2f)
            if (bgColor != null) {
                fillPaint.color = bgColor
                canvas.drawRect(margin, y, margin + contentWidth, y + height, fillPaint)
            }
            var x = margin
            values.forEachIndexed { idx, raw ->
                val w = widths[idx]
                val maxChars = (w / 4.7f).toInt().coerceAtLeast(4)
                val text = if (raw.length > maxChars) raw.take(maxChars - 1) + "…" else raw
                val tx = if (alignRight.getOrElse(idx) { false }) {
                    (x + w - 5f - paint.measureText(text)).coerceAtLeast(x + 4f)
                } else {
                    x + 5f
                }
                canvas.drawText(text, tx, y + height - 7f, paint)
                x += w
            }
            y += height
            canvas.drawLine(margin, y, margin + contentWidth, y, linePaint)
        }

        drawBanner()

        // === SECTION 1: RINGKASAN ===
        ensureSpace(48f)
        canvas.drawText("1. Ringkasan Kinerja & Gaji", margin, y, sectionPaint)
        y += 8f

        val sumWidths = listOf(
            contentWidth * 0.25f,
            contentWidth * 0.10f,
            contentWidth * 0.10f,
            contentWidth * 0.11f,
            contentWidth * 0.23f,
            contentWidth * 0.21f
        )
        val sumAlignRight = listOf(false, true, true, true, true, true)
        drawTableRow(
            values = listOf("Teknisi", "Hadir", "Poin", "Selesai", "Gaji Bersih", "Sisa Bon"),
            widths = sumWidths,
            alignRight = sumAlignRight,
            paint = headerTextPaint,
            bgColor = headerBgColor,
            height = 24f
        )
        if (state.ringkasan.isEmpty()) {
            drawTableRow(
                values = listOf("Tidak ada data pada periode ini", "", "", "", "", ""),
                widths = sumWidths,
                alignRight = sumAlignRight,
                paint = mutedPaint,
                bgColor = null
            )
        } else {
            val validSummary = state.ringkasan.filter { !it.isCompletelyEmpty }
            val hasIncomplete = state.ringkasan.any { !it.allWeeksHaveSnapshot }
            state.ringkasan.forEachIndexed { idx, item ->
                drawTableRow(
                    values = listOf(
                        if (item.isCompletelyEmpty) "${item.namaTeknisi} *" else item.namaTeknisi,
                        "${item.totalHariHadir}h",
                        "${item.totalPoin}",
                        "${item.totalKerjaanSelesai}",
                        item.totalGajiBersih?.let { formatCurrency(it) } ?: "—",
                        formatCurrency(item.sisaBonAktif)
                    ),
                    widths = sumWidths,
                    alignRight = sumAlignRight,
                    paint = cellPaint,
                    bgColor = if (idx % 2 == 1) zebraColor else null
                )
            }
            drawTableRow(
                values = listOf(
                    if (hasIncomplete) "Total (Belum lengkap)" else "Total",
                    "${state.ringkasan.sumOf { it.totalHariHadir }}h",
                    "${state.ringkasan.sumOf { it.totalPoin }}",
                    "${state.ringkasan.sumOf { it.totalKerjaanSelesai }}",
                    if (validSummary.isEmpty()) "—" else formatCurrency(validSummary.sumOf { it.totalGajiBersih ?: 0.0 }),
                    formatCurrency(state.ringkasan.sumOf { it.sisaBonAktif })
                ),
                widths = sumWidths,
                alignRight = sumAlignRight,
                paint = totalTextPaint,
                bgColor = headerBgColor,
                height = 24f
            )
        }

        y += 22f

        // === SECTION 2: GAJI ===
        ensureSpace(48f)
        canvas.drawText("2. Rincian Gaji", margin, y, sectionPaint)
        y += 8f

        if (singleTechnicianSelected && state.ringkasan.size == 1) {
            val summary = state.ringkasan.first()
            val techGaji = state.gaji.filter { it.teknisiId == summary.teknisiId }
            val validWeeks = techGaji.filter { it.hasSnapshot }
            val totalHadir = validWeeks.sumOf { it.hariHadir }
            val totalPoin = validWeeks.sumOf { it.totalPoin }
            val potongan = techGaji.sumOf { it.potonganBon }

            val widths = listOf(contentWidth * 0.30f, contentWidth * 0.42f, contentWidth * 0.28f)
            val aligns = listOf(false, false, true)
            drawTableRow(listOf("Komponen", "Hitungan", "Jumlah"), widths, aligns, headerTextPaint, headerBgColor, 24f)
            drawTableRow(
                listOf(
                    "Gaji harian",
                    when {
                        validWeeks.isEmpty() -> "Tarif belum diatur"
                        techGaji.size == 1 && techGaji.first().tarifHarian != null ->
                            "$totalHadir hari x ${formatCurrency(techGaji.first().tarifHarian!!)}"
                        else -> "$totalHadir hari (${validWeeks.size}/${techGaji.size} minggu)"
                    },
                    summary.totalGajiPokok?.let { formatCurrency(it) } ?: "—"
                ),
                widths, aligns, cellPaint, null
            )
            drawTableRow(
                listOf(
                    "Poin servis",
                    when {
                        validWeeks.isEmpty() -> "Tarif belum diatur"
                        techGaji.size == 1 && techGaji.first().nilaiPoin != null ->
                            "$totalPoin poin x ${formatCurrency(techGaji.first().nilaiPoin!!)}"
                        else -> "$totalPoin poin (${validWeeks.size}/${techGaji.size} minggu)"
                    },
                    summary.totalPendapatanPoin?.let { formatCurrency(it) } ?: "—"
                ),
                widths, aligns, cellPaint, zebraColor
            )
            drawTableRow(
                listOf(
                    "Bonus target",
                    when {
                        validWeeks.isEmpty() -> "Tarif belum diatur"
                        techGaji.size == 1 -> "Target ${techGaji.first().targetPoin ?: 0} poin"
                        else -> "${validWeeks.count { (it.bonusTarget ?: 0.0) > 0.0 }}/${validWeeks.size} minggu tercapai"
                    },
                    summary.totalBonus?.let { formatCurrency(it) } ?: "—"
                ),
                widths, aligns, cellPaint, null
            )
            drawTableRow(
                listOf("Potongan bon", "Potongan periode ini", if (potongan > 0.0) "-${formatCurrency(potongan)}" else formatCurrency(0.0)),
                widths, aligns, cellPaint, zebraColor
            )
            drawTableRow(
                listOf(
                    if (!summary.allWeeksHaveSnapshot) "Gaji bersih (Belum lengkap)" else "Gaji bersih",
                    summary.namaTeknisi,
                    summary.totalGajiBersih?.let { formatCurrency(it) } ?: "—"
                ),
                widths, aligns, totalTextPaint, headerBgColor, 24f
            )
        } else {
            val potonganByTech = state.gaji.groupBy { it.teknisiId }.mapValues { (_, list) -> list.sumOf { it.potonganBon } }
            val validRows = state.ringkasan.filter { !it.isCompletelyEmpty }
            val hasIncomplete = state.ringkasan.any { !it.allWeeksHaveSnapshot }
            val widths = listOf(
                contentWidth * 0.22f,
                contentWidth * 0.16f,
                contentWidth * 0.15f,
                contentWidth * 0.14f,
                contentWidth * 0.15f,
                contentWidth * 0.18f
            )
            val aligns = listOf(false, true, true, true, true, true)
            drawTableRow(listOf("Teknisi", "Gaji Harian", "Poin", "Bonus", "Pot. Bon", "Gaji Bersih"), widths, aligns, headerTextPaint, headerBgColor, 24f)
            if (state.ringkasan.isEmpty()) {
                drawTableRow(listOf("Tidak ada data gaji pada periode ini", "", "", "", "", ""), widths, aligns, mutedPaint, null)
            } else {
                state.ringkasan.forEachIndexed { idx, item ->
                    val pot = potonganByTech[item.teknisiId] ?: 0.0
                    drawTableRow(
                        listOf(
                            if (item.isCompletelyEmpty) "${item.namaTeknisi} *" else item.namaTeknisi,
                            item.totalGajiPokok?.let { formatCurrency(it) } ?: "—",
                            item.totalPendapatanPoin?.let { formatCurrency(it) } ?: "—",
                            item.totalBonus?.let { formatCurrency(it) } ?: "—",
                            if (pot > 0.0) "-${formatCurrency(pot)}" else formatCurrency(0.0),
                            item.totalGajiBersih?.let { formatCurrency(it) } ?: "—"
                        ),
                        widths, aligns, cellPaint, if (idx % 2 == 1) zebraColor else null
                    )
                }
                val totalPot = state.gaji.sumOf { it.potonganBon }
                drawTableRow(
                    listOf(
                        if (hasIncomplete) "Total (Belum lengkap)" else "Total",
                        if (validRows.isEmpty()) "—" else formatCurrency(validRows.sumOf { it.totalGajiPokok ?: 0.0 }),
                        if (validRows.isEmpty()) "—" else formatCurrency(validRows.sumOf { it.totalPendapatanPoin ?: 0.0 }),
                        if (validRows.isEmpty()) "—" else formatCurrency(validRows.sumOf { it.totalBonus ?: 0.0 }),
                        if (totalPot > 0.0) "-${formatCurrency(totalPot)}" else formatCurrency(0.0),
                        if (validRows.isEmpty()) "—" else formatCurrency(validRows.sumOf { it.totalGajiBersih ?: 0.0 })
                    ),
                    widths, aligns, totalTextPaint, headerBgColor, 24f
                )
            }
        }

        if (state.gaji.any { !it.hasSnapshot }) {
            y += 14f
            ensureSpace(20f)
            canvas.drawText(
                "* Catatan: Sebagian minggu belum memiliki tarif (ditampilkan \"—\" dan diabaikan dari total).",
                margin,
                y,
                mutedPaint
            )
        }

        canvas.drawText("Halaman $pageNum", pageWidth - margin - 52f, pageHeight - 18f, mutedPaint)
        doc.finishPage(page)

        FileOutputStream(file).use { out ->
            doc.writeTo(out)
        }
        doc.close()
    }

    private fun csvEscape(raw: String): String {
        val clean = raw.replace("\r\n", " ").replace("\n", " ").replace("\r", " ")
        return if (clean.contains(',') || clean.contains('"') || clean.contains(';')) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    private fun formatNumberPlain(value: Double): String {
        return if (value % 1.0 == 0.0) value.toLong().toString()
        else String.format(Locale.US, "%.2f", value)
    }

    private fun defaultRupiah(amount: Double): String {
        val fmt = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        fmt.maximumFractionDigits = 0
        return fmt.format(amount)
    }

    private fun statusLabel(status: RepairStatus): String = when (status) {
        RepairStatus.ANTRI -> "Antri"
        RepairStatus.DIAGNOSA -> "Diagnosa"
        RepairStatus.KONFIRMASI -> "Konfirmasi"
        RepairStatus.DISETUJUI -> "Disetujui"
        RepairStatus.DIKERJAKAN -> "Dikerjakan"
        RepairStatus.MENUNGGU_SPAREPART -> "Tunggu Part"
        RepairStatus.SELESAI -> "Selesai"
        RepairStatus.DIAMBIL -> "Diambil"
        RepairStatus.DIBATALKAN -> "Batal"
        RepairStatus.TIDAK_BISA -> "Tidak Bisa"
    }
}

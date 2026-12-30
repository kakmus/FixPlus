package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.max

data class ReceiptLine(val name: String, val sub: String = "", val amount: String)
data class ReceiptRow(val label: String, val value: String, val bold: Boolean = false)
enum class ReceiptChip { LUNAS, DP, BON, INFO }

data class ReceiptTracking(
    val qr: Bitmap?,
    val hint: String,
    val links: List<String>,
    val ticketCode: String
)

data class ReceiptModel(
    val shopName: String,
    val shopAddress: String,
    val shopPhone: String,
    val title: String? = null,
    val chipText: String,
    val chip: ReceiptChip,
    val number: String,
    val dateText: String,
    val partyLabel: String,
    val partyName: String,
    val lines: List<ReceiptLine>,
    val summary: List<ReceiptRow>,
    val totalLabel: String,
    val totalValue: String,
    val footerRows: List<ReceiptRow> = emptyList(),
    val footer: String,
    val tracking: ReceiptTracking? = null,
    val heroTicketCode: String? = null,
    val hideNumberMeta: Boolean = false,
    val hideTotalBox: Boolean = false
)

fun renderReceiptBitmap(model: ReceiptModel): Bitmap {
    val width = 720
    val outerMargin = 24f
    val cardLeft = outerMargin
    val cardRight = width - outerMargin
    val cardWidth = cardRight - cardLeft
    val cardPaddingX = 32f
    val contentWidth = cardWidth - (cardPaddingX * 2f)

    val paintSans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    val paintSansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    val shopNamePaint = TextPaint().apply {
        color = Color.WHITE
        isAntiAlias = true
        textSize = 38f
        typeface = paintSansBold
    }

    val headerSubPaint = TextPaint().apply {
        color = Color.parseColor("#D9FFFFFF")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSans
    }

    val chipTextPaint = TextPaint().apply {
        isAntiAlias = true
        textSize = 22f
        typeface = paintSansBold
        textAlign = Paint.Align.CENTER
    }

    val titlePaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 26f
        typeface = paintSansBold
        textAlign = Paint.Align.CENTER
    }

    val metaPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSans
    }

    val partyLabelPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 18f
        typeface = paintSans
    }

    val partyNamePaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 24f
        typeface = paintSansBold
    }

    val itemNamePaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 26f
        typeface = paintSansBold
    }

    val itemSubPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 20f
        typeface = paintSans
    }

    val itemAmountPaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 26f
        typeface = paintSansBold
        textAlign = Paint.Align.RIGHT
    }

    val summaryLabelPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSans
    }

    val summaryValuePaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSans
        textAlign = Paint.Align.RIGHT
    }

    val summaryValueBoldPaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSansBold
        textAlign = Paint.Align.RIGHT
    }

    val totalLabelPaint = TextPaint().apply {
        color = Color.parseColor("#0B4A22")
        isAntiAlias = true
        textSize = 24f
        typeface = paintSansBold
    }

    val totalValuePaint = TextPaint().apply {
        color = Color.parseColor("#0B4A22")
        isAntiAlias = true
        textSize = 40f
        typeface = paintSansBold
        textAlign = Paint.Align.RIGHT
    }

    val footerRowLabelPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSans
    }

    val footerRowValuePaint = TextPaint().apply {
        color = Color.parseColor("#1A211D")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSansBold
        textAlign = Paint.Align.RIGHT
    }

    val footerTextPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 22f
        typeface = paintSans
        textAlign = Paint.Align.LEFT
    }

    val dividerPaint = Paint().apply {
        color = Color.parseColor("#D3D8D0")
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }

    // Measure layout heights
    var estY = 0f
    estY += 32f

    val chipBgColor: Int
    val chipFgColor: Int
    when (model.chip) {
        ReceiptChip.LUNAS -> { chipBgColor = Color.parseColor("#C8F0D4"); chipFgColor = Color.parseColor("#0B4A22") }
        ReceiptChip.DP -> { chipBgColor = Color.parseColor("#FFE9B8"); chipFgColor = Color.parseColor("#6B4A00") }
        ReceiptChip.BON -> { chipBgColor = Color.parseColor("#FAD4D4"); chipFgColor = Color.parseColor("#7A1F1F") }
        ReceiptChip.INFO -> { chipBgColor = Color.parseColor("#DCE6F5"); chipFgColor = Color.parseColor("#1E3A5F") }
    }
    val chipWidth = chipTextPaint.measureText(model.chipText) + 32f
    val shopNameMaxWidth = contentWidth - chipWidth - 16f

    val shopNameLayout = StaticLayout.Builder.obtain(model.shopName, 0, model.shopName.length, shopNamePaint, shopNameMaxWidth.toInt())
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    estY += shopNameLayout.height

    val addrLayout = if (model.shopAddress.isNotBlank()) {
        StaticLayout.Builder.obtain(model.shopAddress, 0, model.shopAddress.length, headerSubPaint, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    } else null
    val phoneText = "Telp/WA: ${model.shopPhone}"
    val phoneLayout = if (model.shopPhone.isNotBlank()) {
        StaticLayout.Builder.obtain(phoneText, 0, phoneText.length, headerSubPaint, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    } else null

    val footerLayout = if (model.footer.isNotBlank()) {
        StaticLayout.Builder.obtain(model.footer, 0, model.footer.length, footerTextPaint, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    } else null

    val trackHintPaint = TextPaint().apply {
        color = Color.parseColor("#5B6458")
        isAntiAlias = true
        textSize = 20f
        typeface = paintSans
        textAlign = Paint.Align.LEFT
    }
    val trackHintLayout = if (model.tracking != null) {
        StaticLayout.Builder.obtain(model.tracking.hint, 0, model.tracking.hint.length, trackHintPaint, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    } else null

    var headerDrawH = 32f + shopNameLayout.height
    if (addrLayout != null) {
        headerDrawH += 8f + addrLayout.height
    }
    if (phoneLayout != null) {
        headerDrawH += 4f + phoneLayout.height
    }
    headerDrawH += 24f

    estY = headerDrawH + 32f

    if (!model.title.isNullOrBlank()) {
        estY += 45f
    }

    if (!model.heroTicketCode.isNullOrBlank()) {
        estY += 104f + 24f
    }

    estY += 48f // meta row
    estY += 22f + 44f // party label + party name
    estY += 10f + 30f // divider 1

    model.lines.forEach { line ->
        val amtColW = if (line.amount.isNotBlank()) 180f else 0f
        val itNameWidth = contentWidth - amtColW - if (line.amount.isNotBlank()) 16f else 0f
        val nameLayout = StaticLayout.Builder.obtain(line.name, 0, line.name.length, itemNamePaint, itNameWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        var itemH = nameLayout.height.toFloat()
        if (line.sub.isNotBlank()) {
            val subLayout = StaticLayout.Builder.obtain(line.sub, 0, line.sub.length, itemSubPaint, itNameWidth.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            itemH += 4f + subLayout.height
        }
        estY += max(itemH, 30f) + 16f
    }

    estY += 10f + 30f // divider 2

    model.summary.forEach { _ ->
        estY += 40f
    }

    if (!model.hideTotalBox) {
        estY += 10f + 75f + 24f
    }

    model.footerRows.forEach { _ ->
        estY += 36f
    }

    estY += 10f + 30f // divider 3

    if (footerLayout != null) {
        estY += footerLayout.height + 16f
    }

    if (model.tracking != null) {
        estY += 10f + 30f // divider 4
        estY += 36f // title
        if (model.tracking.qr != null) {
            estY += 252f + 20f // qr box
        } else {
            estY += 60f + 20f // ticket box
        }
        if (trackHintLayout != null) {
            estY += trackHintLayout.height + 10f
        }
        val linkCount = model.tracking.links.take(2).size
        estY += linkCount * 24f
    }

    estY += 32f // bottom padding

    val totalHeight = kotlin.math.ceil(estY + outerMargin * 2f).toInt()
    val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.parseColor("#EEF1EC"))

    val cardRect = RectF(cardLeft, outerMargin, cardRight, outerMargin + estY)
    val cardPaint = Paint().apply {
        color = Color.WHITE
        isAntiAlias = true
    }
    canvas.drawRoundRect(cardRect, 28f, 28f, cardPaint)

    val headerPaint = Paint().apply {
        color = Color.parseColor("#006D32")
        isAntiAlias = true
    }

    val headerRect = RectF(cardLeft, outerMargin, cardRight, outerMargin + headerDrawH)
    val headerPath = Path().apply {
        addRoundRect(headerRect, floatArrayOf(28f, 28f, 28f, 28f, 0f, 0f, 0f, 0f), Path.Direction.CW)
    }
    canvas.drawPath(headerPath, headerPaint)

    val curX = cardLeft + cardPaddingX
    var curY = outerMargin + 32f

    canvas.save()
    canvas.translate(curX, curY)
    shopNameLayout.draw(canvas)
    canvas.restore()

    curY += shopNameLayout.height
    if (addrLayout != null) {
        curY += 8f
        canvas.save()
        canvas.translate(curX, curY)
        addrLayout.draw(canvas)
        canvas.restore()
        curY += addrLayout.height
    }
    if (phoneLayout != null) {
        curY += 4f
        canvas.save()
        canvas.translate(curX, curY)
        phoneLayout.draw(canvas)
        canvas.restore()
    }

    val chipBgPaint = Paint().apply {
        color = chipBgColor
        isAntiAlias = true
    }
    chipTextPaint.color = chipFgColor
    val chipH = 40f
    val chipW = chipWidth
    val chipLeft = cardRight - cardPaddingX - chipW
    val chipTop = outerMargin + 32f
    canvas.drawRoundRect(RectF(chipLeft, chipTop, chipLeft + chipW, chipTop + chipH), 20f, 20f, chipBgPaint)
    canvas.drawText(model.chipText, chipLeft + (chipW / 2f), chipTop + 27f, chipTextPaint)

    var bodyY = outerMargin + headerDrawH + 32f

    if (!model.title.isNullOrBlank()) {
        canvas.drawText(model.title, cardLeft + (cardWidth / 2f), bodyY + 22f, titlePaint)
        bodyY += 45f
    }

    if (!model.heroTicketCode.isNullOrBlank()) {
        val heroCode = model.heroTicketCode.trim()
        val heroLeft = cardLeft + cardPaddingX
        val heroRight = cardRight - cardPaddingX
        val heroBoxW = heroRight - heroLeft
        val heroBoxH = 104f

        val heroBgPaint = Paint().apply {
            color = Color.parseColor("#F4F7F2")
            isAntiAlias = true
        }
        val heroBorderPaint = Paint().apply {
            color = Color.parseColor("#006D32")
            style = Paint.Style.STROKE
            strokeWidth = 3f
            isAntiAlias = true
        }
        val heroLabelPaint = TextPaint().apply {
            color = Color.parseColor("#5B6458")
            isAntiAlias = true
            textSize = 16f
            typeface = paintSansBold
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        val heroCodePaint = TextPaint().apply {
            color = Color.parseColor("#0B4A22")
            isAntiAlias = true
            textSize = 44f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val maxCodeW = heroBoxW - 48f
        while (heroCodePaint.textSize > 20f && heroCodePaint.measureText(heroCode) > maxCodeW) {
            heroCodePaint.textSize -= 1f
        }

        val heroRect = RectF(heroLeft, bodyY, heroRight, bodyY + heroBoxH)
        canvas.drawRoundRect(heroRect, 16f, 16f, heroBgPaint)
        canvas.drawRoundRect(heroRect, 16f, 16f, heroBorderPaint)
        val centerX = cardLeft + (cardWidth / 2f)
        canvas.drawText("KODE TIKET", centerX, bodyY + 30f, heroLabelPaint)
        val fm = heroCodePaint.fontMetrics
        val codeCenterY = bodyY + 38f + ((heroBoxH - 46f) - (fm.ascent + fm.descent)) / 2f
        canvas.drawText(heroCode, centerX, codeCenterY, heroCodePaint)
        bodyY += heroBoxH + 24f
    }

    if (model.hideNumberMeta) {
        canvas.drawText(model.dateText, cardLeft + cardPaddingX, bodyY + 20f, metaPaint)
    } else {
        canvas.drawText(model.number, cardLeft + cardPaddingX, bodyY + 20f, metaPaint)
        val dateW = metaPaint.measureText(model.dateText)
        canvas.drawText(model.dateText, cardRight - cardPaddingX - dateW, bodyY + 20f, metaPaint)
    }
    bodyY += 48f

    canvas.drawText(model.partyLabel.uppercase(), cardLeft + cardPaddingX, bodyY + 16f, partyLabelPaint)
    bodyY += 22f
    canvas.drawText(model.partyName, cardLeft + cardPaddingX, bodyY + 22f, partyNamePaint)
    bodyY += 44f

    bodyY += 10f
    canvas.drawLine(cardLeft + cardPaddingX, bodyY, cardRight - cardPaddingX, bodyY, dividerPaint)
    bodyY += 30f

    model.lines.forEach { line ->
        val amtColW = if (line.amount.isNotBlank()) 180f else 0f
        val itNameWidth = contentWidth - amtColW - if (line.amount.isNotBlank()) 16f else 0f
        val nameLayout = StaticLayout.Builder.obtain(line.name, 0, line.name.length, itemNamePaint, itNameWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        canvas.save()
        canvas.translate(cardLeft + cardPaddingX, bodyY)
        nameLayout.draw(canvas)
        canvas.restore()

        var consumedH = nameLayout.height.toFloat()
        if (line.sub.isNotBlank()) {
            val subLayout = StaticLayout.Builder.obtain(line.sub, 0, line.sub.length, itemSubPaint, itNameWidth.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            canvas.save()
            canvas.translate(cardLeft + cardPaddingX, bodyY + consumedH + 4f)
            subLayout.draw(canvas)
            canvas.restore()
            consumedH += 4f + subLayout.height
        }

        if (line.amount.isNotBlank()) {
            canvas.drawText(line.amount, cardRight - cardPaddingX, bodyY + 22f, itemAmountPaint)
        }

        bodyY += max(consumedH, 30f) + 16f
    }

    bodyY += 10f
    canvas.drawLine(cardLeft + cardPaddingX, bodyY, cardRight - cardPaddingX, bodyY, dividerPaint)
    bodyY += 30f

    model.summary.forEach { row ->
        canvas.drawText(row.label, cardLeft + cardPaddingX, bodyY + 20f, summaryLabelPaint)
        val p = if (row.bold) summaryValueBoldPaint else summaryValuePaint
        canvas.drawText(row.value, cardRight - cardPaddingX, bodyY + 20f, p)
        bodyY += 40f
    }
    if (!model.hideTotalBox) {
        bodyY += 10f

        val boxLeft = cardLeft + cardPaddingX
        val boxRight = cardRight - cardPaddingX
        val boxH = 75f
        val totalBoxPaint = Paint().apply {
            color = Color.parseColor("#EAF5EC")
            isAntiAlias = true
        }
        canvas.drawRoundRect(RectF(boxLeft, bodyY, boxRight, bodyY + boxH), 20f, 20f, totalBoxPaint)
        canvas.drawText(model.totalLabel, boxLeft + 24f, bodyY + 46f, totalLabelPaint)
        canvas.drawText(model.totalValue, boxRight - 24f, bodyY + 50f, totalValuePaint)
        bodyY += boxH + 24f
    }

    model.footerRows.forEach { row ->
        canvas.drawText(row.label, cardLeft + cardPaddingX, bodyY + 20f, footerRowLabelPaint)
        canvas.drawText(row.value, cardRight - cardPaddingX, bodyY + 20f, footerRowValuePaint)
        bodyY += 36f
    }

    bodyY += 10f
    canvas.drawLine(cardLeft + cardPaddingX, bodyY, cardRight - cardPaddingX, bodyY, dividerPaint)
    bodyY += 30f

    if (footerLayout != null) {
        canvas.save()
        canvas.translate(cardLeft + cardPaddingX, bodyY)
        footerLayout.draw(canvas)
        canvas.restore()
        bodyY += footerLayout.height + 16f
    }

    val tracking = model.tracking
    if (tracking != null) {
        bodyY += 10f
        canvas.drawLine(cardLeft + cardPaddingX, bodyY, cardRight - cardPaddingX, bodyY, dividerPaint)
        bodyY += 30f

        val trackTitlePaint = TextPaint().apply {
            color = Color.parseColor("#1A211D")
            isAntiAlias = true
            textSize = 24f
            typeface = paintSansBold
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Pantau servis online", cardLeft + (cardWidth / 2f), bodyY + 20f, trackTitlePaint)
        bodyY += 36f

        if (tracking.qr != null) {
            val qrSize = 220f
            val quietZone = 16f
            val boxSize = qrSize + (quietZone * 2f)
            val qrBoxLeft = cardLeft + (cardWidth - boxSize) / 2f

            val qrBoxPaint = Paint().apply {
                color = Color.parseColor("#F4F7F2")
                isAntiAlias = true
            }
            canvas.drawRoundRect(RectF(qrBoxLeft, bodyY, qrBoxLeft + boxSize, bodyY + boxSize), 20f, 20f, qrBoxPaint)

            val scaledQr = Bitmap.createScaledBitmap(tracking.qr, qrSize.toInt(), qrSize.toInt(), true)
            canvas.drawBitmap(scaledQr, qrBoxLeft + quietZone, bodyY + quietZone, null)
            bodyY += boxSize + 20f
        } else {
            val ticketText = "Kode Tiket: ${tracking.ticketCode}"
            val ticketPaint = TextPaint().apply {
                color = Color.parseColor("#1A211D")
                isAntiAlias = true
                textSize = 30f
                typeface = paintSansBold
                textAlign = Paint.Align.CENTER
            }
            val tWidth = ticketPaint.measureText(ticketText) + 40f
            val tHeight = 60f
            val tLeft = cardLeft + (cardWidth - tWidth) / 2f
            val ticketBoxPaint = Paint().apply {
                color = Color.parseColor("#F4F7F2")
                isAntiAlias = true
            }
            canvas.drawRoundRect(RectF(tLeft, bodyY, tLeft + tWidth, bodyY + tHeight), 16f, 16f, ticketBoxPaint)

            val fontMetrics = ticketPaint.fontMetrics
            val textY = bodyY + (tHeight - (fontMetrics.ascent + fontMetrics.descent)) / 2f
            canvas.drawText(ticketText, cardLeft + (cardWidth / 2f), textY, ticketPaint)
            bodyY += tHeight + 20f
        }

        if (trackHintLayout != null) {
            canvas.save()
            canvas.translate(cardLeft + cardPaddingX, bodyY)
            trackHintLayout.draw(canvas)
            canvas.restore()
            bodyY += trackHintLayout.height + 10f
        }

        val linkPaint = TextPaint().apply {
            color = Color.parseColor("#5B6458")
            isAntiAlias = true
            textSize = 18f
            typeface = paintSans
            textAlign = Paint.Align.CENTER
        }
        tracking.links.take(2).forEach { link ->
            val displayLink = if (link.length > 48) link.take(45) + "..." else link
            canvas.drawText(displayLink, cardLeft + (cardWidth / 2f), bodyY + 16f, linkPaint)
            bodyY += 24f
        }
    }

    return bitmap
}

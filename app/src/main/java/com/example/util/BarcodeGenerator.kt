package com.example.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/**
 * Pure-Kotlin QR Code (ISO/IEC 18004) and 1D Code-128 Barcode generator.
 * Self-contained with zero external network dependencies so builds remain offline-safe.
 */
object BarcodeGenerator {

    // =========================================================================
    // 1. CODE-128 (ISO/IEC 15417) 1D BARCODE GENERATOR
    // =========================================================================

    private val CODE128_PATTERNS = arrayOf(
        intArrayOf(2, 1, 2, 2, 2, 2), intArrayOf(2, 2, 2, 1, 2, 2), intArrayOf(2, 2, 2, 2, 2, 1),
        intArrayOf(1, 2, 1, 2, 2, 3), intArrayOf(1, 2, 1, 3, 2, 2), intArrayOf(1, 3, 1, 2, 2, 2),
        intArrayOf(1, 2, 2, 2, 1, 3), intArrayOf(1, 2, 2, 3, 1, 2), intArrayOf(1, 3, 2, 2, 1, 2),
        intArrayOf(2, 2, 1, 2, 1, 3), intArrayOf(2, 2, 1, 3, 1, 2), intArrayOf(2, 3, 1, 2, 1, 2),
        intArrayOf(1, 1, 2, 2, 3, 2), intArrayOf(1, 2, 2, 1, 3, 2), intArrayOf(1, 2, 2, 2, 3, 1),
        intArrayOf(1, 1, 3, 2, 2, 2), intArrayOf(1, 2, 3, 1, 2, 2), intArrayOf(1, 2, 3, 2, 2, 1),
        intArrayOf(2, 2, 3, 2, 1, 1), intArrayOf(2, 2, 1, 1, 3, 2), intArrayOf(2, 2, 1, 2, 3, 1),
        intArrayOf(2, 1, 3, 2, 1, 2), intArrayOf(2, 2, 3, 1, 1, 2), intArrayOf(3, 1, 2, 1, 3, 1),
        intArrayOf(3, 1, 1, 2, 2, 2), intArrayOf(3, 2, 1, 1, 2, 2), intArrayOf(3, 2, 1, 2, 2, 1),
        intArrayOf(3, 1, 2, 2, 1, 2), intArrayOf(3, 2, 2, 1, 1, 2), intArrayOf(3, 2, 2, 2, 1, 1),
        intArrayOf(2, 1, 2, 1, 2, 3), intArrayOf(2, 1, 2, 3, 2, 1), intArrayOf(2, 3, 2, 1, 2, 1),
        intArrayOf(1, 1, 1, 3, 2, 3), intArrayOf(1, 3, 1, 1, 2, 3), intArrayOf(1, 3, 1, 3, 2, 1),
        intArrayOf(1, 1, 2, 3, 1, 3), intArrayOf(1, 3, 2, 1, 1, 3), intArrayOf(1, 3, 2, 3, 1, 1),
        intArrayOf(2, 1, 1, 3, 1, 3), intArrayOf(2, 3, 1, 1, 1, 3), intArrayOf(2, 3, 1, 3, 1, 1),
        intArrayOf(1, 1, 2, 1, 3, 3), intArrayOf(1, 1, 2, 3, 3, 1), intArrayOf(1, 3, 2, 1, 3, 1),
        intArrayOf(1, 1, 3, 1, 2, 3), intArrayOf(1, 1, 3, 3, 2, 1), intArrayOf(1, 3, 3, 1, 2, 1),
        intArrayOf(3, 1, 3, 1, 2, 1), intArrayOf(2, 1, 1, 3, 3, 1), intArrayOf(2, 3, 1, 1, 3, 1),
        intArrayOf(2, 1, 3, 1, 1, 3), intArrayOf(2, 1, 3, 3, 1, 1), intArrayOf(2, 1, 3, 1, 3, 1),
        intArrayOf(3, 1, 1, 1, 2, 3), intArrayOf(3, 1, 1, 3, 2, 1), intArrayOf(3, 3, 1, 1, 2, 1),
        intArrayOf(3, 1, 2, 1, 1, 3), intArrayOf(3, 1, 2, 3, 1, 1), intArrayOf(3, 3, 2, 1, 1, 1),
        intArrayOf(3, 1, 4, 1, 1, 1), intArrayOf(2, 2, 1, 4, 1, 1), intArrayOf(4, 3, 1, 1, 1, 1),
        intArrayOf(1, 1, 1, 2, 2, 4), intArrayOf(1, 1, 1, 4, 2, 2), intArrayOf(1, 2, 1, 1, 2, 4),
        intArrayOf(1, 2, 1, 4, 2, 1), intArrayOf(1, 4, 1, 1, 2, 2), intArrayOf(1, 4, 1, 2, 2, 1),
        intArrayOf(1, 1, 2, 2, 1, 4), intArrayOf(1, 1, 2, 4, 1, 2), intArrayOf(1, 2, 2, 1, 1, 4),
        intArrayOf(1, 2, 2, 4, 1, 1), intArrayOf(1, 4, 2, 1, 1, 2), intArrayOf(1, 4, 2, 2, 1, 1),
        intArrayOf(2, 4, 1, 2, 1, 1), intArrayOf(2, 2, 1, 1, 1, 4), intArrayOf(4, 1, 3, 1, 1, 1),
        intArrayOf(2, 4, 1, 1, 1, 2), intArrayOf(1, 3, 4, 1, 1, 1), intArrayOf(1, 1, 1, 2, 4, 2),
        intArrayOf(1, 2, 1, 1, 4, 2), intArrayOf(1, 2, 1, 2, 4, 1), intArrayOf(1, 1, 4, 2, 1, 2),
        intArrayOf(1, 2, 4, 1, 1, 2), intArrayOf(1, 2, 4, 2, 1, 1), intArrayOf(4, 1, 1, 2, 1, 2),
        intArrayOf(4, 2, 1, 1, 1, 2), intArrayOf(4, 2, 1, 2, 1, 1), intArrayOf(2, 1, 2, 1, 4, 1),
        intArrayOf(2, 1, 4, 1, 2, 1), intArrayOf(4, 1, 2, 1, 2, 1), intArrayOf(1, 1, 1, 1, 4, 3),
        intArrayOf(1, 1, 1, 3, 4, 1), intArrayOf(1, 3, 1, 1, 4, 1), intArrayOf(1, 1, 4, 1, 1, 3),
        intArrayOf(1, 1, 4, 3, 1, 1), intArrayOf(4, 1, 1, 1, 1, 3), intArrayOf(4, 1, 1, 3, 1, 1),
        intArrayOf(1, 1, 3, 1, 4, 1), intArrayOf(1, 1, 4, 1, 3, 1), intArrayOf(3, 1, 1, 1, 4, 1),
        intArrayOf(4, 1, 1, 1, 3, 1), intArrayOf(2, 1, 1, 4, 1, 2), intArrayOf(2, 1, 1, 2, 1, 4),
        intArrayOf(2, 1, 1, 2, 3, 2), intArrayOf(2, 3, 3, 1, 1, 1, 2)
    )

    private const val CODE128_CODE_C = 99
    private const val CODE128_CODE_B = 100
    private const val CODE128_START_B = 104
    private const val CODE128_START_C = 105
    private const val CODE128_STOP = 106

    fun encodeCode128Modules(rawText: String): BooleanArray {
        val sanitized = rawText.trim().filter { it.code in 32..126 }.ifEmpty { "SRV-0" }
        val codes = mutableListOf<Int>()

        var idx = 0
        var inCodeC = countConsecutiveDigits(sanitized, 0) >= 4 &&
            (countConsecutiveDigits(sanitized, 0) == sanitized.length || countConsecutiveDigits(sanitized, 0) >= 4)

        codes.add(if (inCodeC) CODE128_START_C else CODE128_START_B)

        while (idx < sanitized.length) {
            val digitRun = countConsecutiveDigits(sanitized, idx)
            if (inCodeC) {
                if (digitRun >= 2) {
                    val pair = sanitized.substring(idx, idx + 2).toInt()
                    codes.add(pair)
                    idx += 2
                } else {
                    codes.add(CODE128_CODE_B)
                    inCodeC = false
                }
            } else {
                if (digitRun >= 4 && (digitRun % 2 == 0 || digitRun >= 6)) {
                    if (digitRun % 2 != 0) {
                        codes.add(sanitized[idx].code - 32)
                        idx++
                    }
                    codes.add(CODE128_CODE_C)
                    inCodeC = true
                } else {
                    codes.add(sanitized[idx].code - 32)
                    idx++
                }
            }
        }

        var checksum = codes[0]
        for (i in 1 until codes.size) {
            checksum += codes[i] * i
        }
        codes.add(checksum % 103)
        codes.add(CODE128_STOP)

        val modules = mutableListOf<Boolean>()
        // 10-module leading quiet zone
        repeat(10) { modules.add(false) }
        for (code in codes) {
            val pattern = CODE128_PATTERNS[code]
            var isBar = true
            for (w in pattern) {
                repeat(w) { modules.add(isBar) }
                isBar = !isBar
            }
        }
        // 10-module trailing quiet zone
        repeat(10) { modules.add(false) }

        return modules.toBooleanArray()
    }

    private fun countConsecutiveDigits(text: String, start: Int): Int {
        var count = 0
        while (start + count < text.length && text[start + count].isDigit()) {
            count++
        }
        return count
    }

    fun generateCode128Bitmap(
        content: String,
        widthPx: Int = 520,
        heightPx: Int = 110,
        showLabel: Boolean = true
    ): Bitmap {
        val cleanText = content.trim().ifEmpty { "SRV-0" }
        val modules = encodeCode128Modules(cleanText)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val barPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        val labelHeight = if (showLabel) 24f else 4f
        val barTop = 6f
        val barBottom = (heightPx - labelHeight).coerceAtLeast(barTop + 20f)
        val moduleWidth = widthPx.toFloat() / modules.size.coerceAtLeast(1)

        var i = 0
        while (i < modules.size) {
            if (modules[i]) {
                val start = i
                while (i < modules.size && modules[i]) i++
                val left = start * moduleWidth
                val right = i * moduleWidth
                canvas.drawRect(left, barTop, right, barBottom, barPaint)
            } else {
                i++
            }
        }

        if (showLabel) {
            val textPaint = Paint().apply {
                color = Color.BLACK
                isAntiAlias = true
                textSize = 18f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(cleanText, widthPx / 2f, heightPx - 5f, textPaint)
        }
        return bitmap
    }

    // =========================================================================
    // 2. QR CODE (ISO/IEC 18004) MATRIX & BITMAP GENERATOR (VERSIONS 1..10)
    // =========================================================================

    private data class QrVersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val group1Blocks: Int,
        val group1DataCodewords: Int,
        val group2Blocks: Int,
        val group2DataCodewords: Int,
        val remainderBits: Int,
        val alignmentCenters: IntArray
    ) {
        val totalDataCodewords: Int
            get() = group1Blocks * group1DataCodewords + group2Blocks * group2DataCodewords
    }

    // Standard ISO/IEC 18004 Error Correction Level M specs for Versions 1..10 (up to 213 bytes)
    private val QR_SPECS_M = listOf(
        QrVersionSpec(1, 26, 10, 1, 16, 0, 0, 0, intArrayOf()),
        QrVersionSpec(2, 44, 16, 1, 28, 0, 0, 7, intArrayOf(6, 18)),
        QrVersionSpec(3, 70, 26, 1, 44, 0, 0, 7, intArrayOf(6, 22)),
        QrVersionSpec(4, 100, 18, 2, 32, 0, 0, 7, intArrayOf(6, 26)),
        QrVersionSpec(5, 134, 24, 2, 43, 0, 0, 7, intArrayOf(6, 30)),
        QrVersionSpec(6, 172, 16, 4, 27, 0, 0, 7, intArrayOf(6, 34)),
        QrVersionSpec(7, 196, 18, 4, 31, 0, 0, 0, intArrayOf(6, 22, 38)),
        QrVersionSpec(8, 242, 22, 2, 38, 2, 39, 0, intArrayOf(6, 24, 42)),
        QrVersionSpec(9, 292, 22, 3, 36, 2, 37, 0, intArrayOf(6, 26, 46)),
        QrVersionSpec(10, 346, 26, 4, 43, 1, 44, 0, intArrayOf(6, 28, 50))
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) {
                x = x xor 0x11D
            }
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun reedSolomonRemainder(data: IntArray, ecLen: Int): IntArray {
        var gen = intArrayOf(1)
        for (i in 0 until ecLen) {
            val next = IntArray(gen.size + 1)
            val root = GF_EXP[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], root)
            }
            gen = next
        }

        val result = IntArray(ecLen)
        for (byteVal in data) {
            val factor = byteVal xor result[0]
            System.arraycopy(result, 1, result, 0, ecLen - 1)
            result[ecLen - 1] = 0
            for (j in 0 until ecLen) {
                result[j] = result[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return result
    }

    fun generateQrBitmap(
        content: String,
        sizePx: Int = 360
    ): Bitmap {
        val rawBytes = content.trim().ifEmpty { "SRV-0" }.toByteArray(Charsets.UTF_8)
        val spec = QR_SPECS_M.firstOrNull { spec ->
            val countBits = if (spec.version <= 9) 8 else 16
            val headerBits = 4 + countBits
            val requiredBits = headerBits + rawBytes.size * 8
            requiredBits <= spec.totalDataCodewords * 8
        } ?: QR_SPECS_M.last()

        val maxPayloadBytes = (spec.totalDataCodewords * 8 - (4 + if (spec.version <= 9) 8 else 16)) / 8
        val payloadBytes = if (rawBytes.size > maxPayloadBytes) {
            rawBytes.copyOf(maxPayloadBytes)
        } else {
            rawBytes
        }

        val matrix = encodeQrMatrix(payloadBytes, spec)
        val moduleCount = matrix.size
        val quietZone = 3
        val totalModules = moduleCount + quietZone * 2
        val scale = (sizePx / totalModules).coerceAtLeast(2)
        val actualSize = totalModules * scale

        val bitmap = Bitmap.createBitmap(actualSize, actualSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val darkPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        for (y in 0 until moduleCount) {
            for (x in 0 until moduleCount) {
                if (matrix[y][x]) {
                    val left = ((x + quietZone) * scale).toFloat()
                    val top = ((y + quietZone) * scale).toFloat()
                    canvas.drawRect(left, top, left + scale, top + scale, darkPaint)
                }
            }
        }
        return bitmap
    }

    private fun encodeQrMatrix(payloadBytes: ByteArray, spec: QrVersionSpec): Array<BooleanArray> {
        val bitList = mutableListOf<Int>()
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bitList.add((value ushr i) and 1)
            }
        }

        // Byte mode = 0100
        appendBits(0b0100, 4)
        val countBitLen = if (spec.version <= 9) 8 else 16
        appendBits(payloadBytes.size, countBitLen)
        for (b in payloadBytes) {
            appendBits(b.toInt() and 0xFF, 8)
        }

        val capacityBits = spec.totalDataCodewords * 8
        val terminatorLen = minOf(4, capacityBits - bitList.size)
        repeat(terminatorLen) { bitList.add(0) }
        while (bitList.size % 8 != 0) {
            bitList.add(0)
        }

        var padIndex = 0
        while (bitList.size < capacityBits) {
            appendBits(if (padIndex % 2 == 0) 0xEC else 0x11, 8)
            padIndex++
        }

        val dataCodewords = IntArray(spec.totalDataCodewords) { idx ->
            var v = 0
            for (bit in 0 until 8) {
                v = (v shl 1) or bitList[idx * 8 + bit]
            }
            v
        }

        // Split into RS blocks & interleave
        val dataBlocks = mutableListOf<IntArray>()
        val ecBlocks = mutableListOf<IntArray>()
        var offset = 0
        repeat(spec.group1Blocks) {
            val blk = dataCodewords.copyOfRange(offset, offset + spec.group1DataCodewords)
            dataBlocks.add(blk)
            ecBlocks.add(reedSolomonRemainder(blk, spec.ecCodewordsPerBlock))
            offset += spec.group1DataCodewords
        }
        repeat(spec.group2Blocks) {
            val blk = dataCodewords.copyOfRange(offset, offset + spec.group2DataCodewords)
            dataBlocks.add(blk)
            ecBlocks.add(reedSolomonRemainder(blk, spec.ecCodewordsPerBlock))
            offset += spec.group2DataCodewords
        }

        val interleaved = mutableListOf<Int>()
        val maxDataBlockLen = maxOf(spec.group1DataCodewords, spec.group2DataCodewords)
        for (i in 0 until maxDataBlockLen) {
            for (blk in dataBlocks) {
                if (i < blk.size) interleaved.add(blk[i])
            }
        }
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for (ec in ecBlocks) {
                interleaved.add(ec[i])
            }
        }

        val streamBits = BooleanArray(interleaved.size * 8 + spec.remainderBits)
        var sIdx = 0
        for (cw in interleaved) {
            for (b in 7 downTo 0) {
                streamBits[sIdx++] = ((cw ushr b) and 1) == 1
            }
        }

        val size = 17 + 4 * spec.version
        val baseModules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFuncModule(x: Int, y: Int, black: Boolean) {
            baseModules[y][x] = black
            isFunction[y][x] = true
        }

        fun drawFinderPattern(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val xx = cx + dx
                    val yy = cy + dy
                    if (xx in 0 until size && yy in 0 until size) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        val black = dist != 2 && dist != 4
                        setFuncModule(xx, yy, black)
                    }
                }
            }
        }

        drawFinderPattern(3, 3)
        drawFinderPattern(size - 4, 3)
        drawFinderPattern(3, size - 4)

        // Alignment patterns
        val centers = spec.alignmentCenters
        for (cy in centers) {
            for (cx in centers) {
                val nearTopLeft = cx <= 8 && cy <= 8
                val nearTopRight = cx >= size - 9 && cy <= 8
                val nearBottomLeft = cx <= 8 && cy >= size - 9
                if (!nearTopLeft && !nearTopRight && !nearBottomLeft) {
                    for (dy in -2..2) {
                        for (dx in -2..2) {
                            val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                            setFuncModule(cx + dx, cy + dy, dist != 1)
                        }
                    }
                }
            }
        }

        // Timing patterns
        for (i in 8 until size - 8) {
            val black = (i % 2 == 0)
            if (!isFunction[6][i]) setFuncModule(i, 6, black)
            if (!isFunction[i][6]) setFuncModule(6, i, black)
        }

        // Dark module
        setFuncModule(8, 4 * spec.version + 9, true)

        // Reserve format info cells
        for (i in 0..8) {
            if (i != 6) {
                isFunction[8][i] = true
                isFunction[i][8] = true
            }
        }
        for (i in size - 8 until size) {
            isFunction[8][i] = true
            isFunction[i][8] = true
        }

        // Version info (versions 7..10)
        if (spec.version >= 7) {
            var rem = spec.version
            repeat(12) {
                rem = (rem shl 1) xor (((rem ushr 11) and 1) * 0x1F25)
            }
            val versionBits = (spec.version shl 12) or rem
            for (i in 0 until 18) {
                val bit = ((versionBits ushr i) and 1) == 1
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFuncModule(a, b, bit)
                setFuncModule(b, a, bit)
            }
        }

        // Place data bits in zigzag
        var bitCursor = 0
        var upward = true
        var rightCol = size - 1
        while (rightCol >= 1) {
            if (rightCol == 6) rightCol--
            for (vert in 0 until size) {
                val y = if (upward) size - 1 - vert else vert
                for (dx in 0..1) {
                    val x = rightCol - dx
                    if (!isFunction[y][x] && bitCursor < streamBits.size) {
                        baseModules[y][x] = streamBits[bitCursor++]
                    }
                }
            }
            upward = !upward
            rightCol -= 2
        }

        // Evaluate masks 0..7 and pick lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestGrid = baseModules

        for (mask in 0..7) {
            val candidate = Array(size) { y -> BooleanArray(size) { x -> baseModules[y][x] } }
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (!isFunction[y][x] && shouldInvertMask(mask, x, y)) {
                        candidate[y][x] = !candidate[y][x]
                    }
                }
            }
            drawFormatBits(candidate, mask, size)
            val penalty = computePenaltyScore(candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestGrid = candidate
            }
        }
        drawFormatBits(bestGrid, bestMask, size)
        return bestGrid
    }

    private fun shouldInvertMask(mask: Int, x: Int, y: Int): Boolean = when (mask) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> ((y / 2) + (x / 3)) % 2 == 0
        5 -> ((x * y) % 2) + ((x * y) % 3) == 0
        6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0
        7 -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0
        else -> false
    }

    private fun drawFormatBits(grid: Array<BooleanArray>, mask: Int, size: Int) {
        // Error correction level M = 00
        val data = (0b00 shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        fun bitAt(pos: Int): Boolean = ((bits ushr pos) and 1) == 1

        // First copy (top-left finder pattern: MSB bit 14 at (0,8) down to LSB bit 0 at (8,0))
        grid[8][0] = bitAt(14)
        grid[8][1] = bitAt(13)
        grid[8][2] = bitAt(12)
        grid[8][3] = bitAt(11)
        grid[8][4] = bitAt(10)
        grid[8][5] = bitAt(9)
        grid[8][7] = bitAt(8)
        grid[8][8] = bitAt(7)
        grid[7][8] = bitAt(6)
        grid[5][8] = bitAt(5)
        grid[4][8] = bitAt(4)
        grid[3][8] = bitAt(3)
        grid[2][8] = bitAt(2)
        grid[1][8] = bitAt(1)
        grid[0][8] = bitAt(0)

        // Second copy (bottom-left vertical bits 14..8, top-right horizontal bits 7..0)
        // Leaves dark module at (8, size - 8) untouched
        for (i in 0..6) {
            grid[size - 1 - i][8] = bitAt(14 - i)
        }
        for (i in 0..7) {
            grid[8][size - 8 + i] = bitAt(7 - i)
        }
    }

    private fun computePenaltyScore(grid: Array<BooleanArray>): Int {
        val size = grid.size
        var penalty = 0

        // N1: 5+ adjacent same-color modules in row/col
        for (y in 0 until size) {
            var runColor = grid[y][0]
            var runLen = 1
            for (x in 1 until size) {
                if (grid[y][x] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = grid[y][x]
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runColor = grid[0][x]
            var runLen = 1
            for (y in 1 until size) {
                if (grid[y][x] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = grid[y][x]
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // N2: 2x2 blocks of same color
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = grid[y][x]
                if (grid[y][x + 1] == c && grid[y + 1][x] == c && grid[y + 1][x + 1] == c) {
                    penalty += 3
                }
            }
        }

        // N4: dark ratio deviation from 50%
        var darkCount = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (grid[y][x]) darkCount++
            }
        }
        val total = size * size
        val percentDiff = kotlin.math.abs((darkCount * 100 / total) - 50) / 5
        penalty += percentDiff * 10

        return penalty
    }
}

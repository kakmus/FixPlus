package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CashDrawerShiftSummary(
    val session: CashDrawerSession,
    val cashSalesTotal: Double,
    val cashTransactionsCount: Int,
    val transferTotal: Double,
    val eWalletTotal: Double,
    val cardTotal: Double,
    val nonCashTotal: Double,
    val nonCashTransactionsCount: Int,
    val manualCashInTotal: Double,
    val manualCashOutTotal: Double,
    val expectedCash: Double,
    val movements: List<CashDrawerMovement>
)

fun calculateCashDrawerShiftSummary(
    session: CashDrawerSession,
    transactions: List<Transaction>,
    movements: List<CashDrawerMovement>,
    nowMillis: Long = System.currentTimeMillis()
): CashDrawerShiftSummary {
    val endMs = session.closedAt ?: nowMillis
    val shiftTxs = transactions.filter { tx ->
        !tx.isVoided && tx.timestamp >= session.openedAt && tx.timestamp <= endMs
    }

    var cashSalesTotal = 0.0
    var cashTransactionsCount = 0
    var transferTotal = 0.0
    var eWalletTotal = 0.0
    var cardTotal = 0.0
    var nonCashTransactionsCount = 0

    for (tx in shiftTxs) {
        val effectiveReceived = calculateEffectiveCashReceived(tx)
        when (tx.paymentMethod.trim().lowercase(Locale.ROOT)) {
            "tunai" -> {
                cashSalesTotal += effectiveReceived
                cashTransactionsCount++
            }
            "transfer" -> {
                transferTotal += effectiveReceived
                nonCashTransactionsCount++
            }
            "e-wallet", "ewallet", "qris" -> {
                eWalletTotal += effectiveReceived
                nonCashTransactionsCount++
            }
            "kartu", "debit", "kredit" -> {
                cardTotal += effectiveReceived
                nonCashTransactionsCount++
            }
            else -> {
                transferTotal += effectiveReceived
                nonCashTransactionsCount++
            }
        }
    }

    val sessionMovements = movements
        .filter { it.sessionCode == session.sessionCode }
        .sortedByDescending { it.createdAt }

    val manualCashInTotal = sessionMovements
        .filter { it.type.equals("IN", ignoreCase = true) }
        .sumOf { it.amount.coerceAtLeast(0.0) }

    val manualCashOutTotal = sessionMovements
        .filter { it.type.equals("OUT", ignoreCase = true) }
        .sumOf { it.amount.coerceAtLeast(0.0) }

    val expectedCash = session.openingCash + cashSalesTotal + manualCashInTotal - manualCashOutTotal
    val nonCashTotal = transferTotal + eWalletTotal + cardTotal

    return CashDrawerShiftSummary(
        session = session,
        cashSalesTotal = cashSalesTotal,
        cashTransactionsCount = cashTransactionsCount,
        transferTotal = transferTotal,
        eWalletTotal = eWalletTotal,
        cardTotal = cardTotal,
        nonCashTotal = nonCashTotal,
        nonCashTransactionsCount = nonCashTransactionsCount,
        manualCashInTotal = manualCashInTotal,
        manualCashOutTotal = manualCashOutTotal,
        expectedCash = expectedCash,
        movements = sessionMovements
    )
}

fun buildCashDrawerShiftReportText(
    shopName: String,
    summary: CashDrawerShiftSummary,
    formatCurrency: (Double) -> String
): String {
    val session = summary.session
    val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))
    val sb = StringBuilder()
    sb.appendLine("*REKAP KAS LACI — ${shopName.uppercase()}*")
    sb.appendLine("Kode Shift: ${session.sessionCode}")
    sb.appendLine("Status: ${if (session.status == "OPEN") "TERBUKA" else "DITUTUP"}")
    sb.appendLine("Buka: ${dateFmt.format(Date(session.openedAt))} (${session.openedBy})")
    if (session.closedAt != null) {
        sb.appendLine("Tutup: ${dateFmt.format(Date(session.closedAt))} (${session.closedBy ?: "-"})")
    }
    sb.appendLine("--------------------------------")
    sb.appendLine("Modal Awal Laci: ${formatCurrency(session.openingCash)}")
    sb.appendLine("(+) Penjualan Tunai (${summary.cashTransactionsCount} tx): ${formatCurrency(summary.cashSalesTotal)}")
    sb.appendLine("(+) Kas Masuk Manual: ${formatCurrency(summary.manualCashInTotal)}")
    sb.appendLine("(-) Kas Keluar Manual: ${formatCurrency(summary.manualCashOutTotal)}")
    val targetExpected = session.expectedCash ?: summary.expectedCash
    sb.appendLine("(=) Saldo Seharusnya: ${formatCurrency(targetExpected)}")
    if (session.actualCash != null) {
        sb.appendLine("Uang Fisik Laci: ${formatCurrency(session.actualCash)}")
        val diff = session.discrepancy ?: (session.actualCash - targetExpected)
        val diffLabel = when {
            kotlin.math.abs(diff) < 0.5 -> "Cocok / Pas (Rp 0)"
            diff > 0 -> "Lebih (+${formatCurrency(diff)})"
            else -> "Kurang (-${formatCurrency(kotlin.math.abs(diff))})"
        }
        sb.appendLine("Selisih: $diffLabel")
    }
    if (summary.nonCashTotal > 0.0) {
        sb.appendLine("--------------------------------")
        sb.appendLine("Info Non-Tunai (${summary.nonCashTransactionsCount} tx): ${formatCurrency(summary.nonCashTotal)}")
        if (summary.transferTotal > 0.0) sb.appendLine("• Transfer: ${formatCurrency(summary.transferTotal)}")
        if (summary.eWalletTotal > 0.0) sb.appendLine("• E-Wallet: ${formatCurrency(summary.eWalletTotal)}")
        if (summary.cardTotal > 0.0) sb.appendLine("• Kartu: ${formatCurrency(summary.cardTotal)}")
    }
    if (session.openingNotes.isNotBlank()) {
        sb.appendLine("Catatan Buka: ${session.openingNotes}")
    }
    if (session.closingNotes.isNotBlank()) {
        sb.appendLine("Catatan Tutup: ${session.closingNotes}")
    }
    return sb.toString().trim()
}

data class CashDrawerPeriodRecap(
    val periodLabel: String,
    val shiftSummaries: List<CashDrawerShiftSummary>,
    val totalShifts: Int,
    val openShiftsCount: Int,
    val closedShiftsCount: Int,
    val matchedShiftsCount: Int,
    val overShiftsCount: Int,
    val shortShiftsCount: Int,
    val totalOpeningCash: Double,
    val totalCashSales: Double,
    val totalNonCashSales: Double,
    val totalManualCashIn: Double,
    val totalManualCashOut: Double,
    val totalExpectedCash: Double,
    val totalExpectedClosedCash: Double,
    val totalActualCash: Double,
    val totalDiscrepancy: Double
)

fun calculateCashDrawerPeriodRecap(
    sessions: List<CashDrawerSession>,
    transactions: List<Transaction>,
    movements: List<CashDrawerMovement>,
    startTimestamp: Long? = null,
    endTimestamp: Long? = null,
    periodLabel: String = "Semua",
    nowMillis: Long = System.currentTimeMillis()
): CashDrawerPeriodRecap {
    val filteredSessions = sessions
        .filter { s ->
            val afterStart = startTimestamp == null || s.openedAt >= startTimestamp
            val beforeEnd = endTimestamp == null || s.openedAt <= endTimestamp
            afterStart && beforeEnd
        }
        .sortedByDescending { it.openedAt }

    val summaries = filteredSessions.map { session ->
        calculateCashDrawerShiftSummary(
            session = session,
            transactions = transactions,
            movements = movements,
            nowMillis = nowMillis
        )
    }

    var openCount = 0
    var closedCount = 0
    var matchedCount = 0
    var overCount = 0
    var shortCount = 0

    var totalOpeningCash = 0.0
    var totalCashSales = 0.0
    var totalNonCashSales = 0.0
    var totalManualCashIn = 0.0
    var totalManualCashOut = 0.0
    var totalExpectedCash = 0.0
    var totalExpectedClosedCash = 0.0
    var totalActualCash = 0.0

    for (summary in summaries) {
        val s = summary.session
        val sessionExpected = s.expectedCash ?: summary.expectedCash
        totalOpeningCash += s.openingCash
        totalCashSales += summary.cashSalesTotal
        totalNonCashSales += summary.nonCashTotal
        totalManualCashIn += summary.manualCashInTotal
        totalManualCashOut += summary.manualCashOutTotal
        totalExpectedCash += sessionExpected

        if (s.status == "OPEN") {
            openCount++
        } else {
            closedCount++
            val actual = s.actualCash ?: sessionExpected
            val diff = s.discrepancy ?: (actual - sessionExpected)
            totalExpectedClosedCash += sessionExpected
            totalActualCash += actual
            when {
                kotlin.math.abs(diff) < 0.5 -> matchedCount++
                diff > 0.0 -> overCount++
                else -> shortCount++
            }
        }
    }

    val totalDiscrepancy = totalActualCash - totalExpectedClosedCash

    return CashDrawerPeriodRecap(
        periodLabel = periodLabel,
        shiftSummaries = summaries,
        totalShifts = summaries.size,
        openShiftsCount = openCount,
        closedShiftsCount = closedCount,
        matchedShiftsCount = matchedCount,
        overShiftsCount = overCount,
        shortShiftsCount = shortCount,
        totalOpeningCash = totalOpeningCash,
        totalCashSales = totalCashSales,
        totalNonCashSales = totalNonCashSales,
        totalManualCashIn = totalManualCashIn,
        totalManualCashOut = totalManualCashOut,
        totalExpectedCash = totalExpectedCash,
        totalExpectedClosedCash = totalExpectedClosedCash,
        totalActualCash = totalActualCash,
        totalDiscrepancy = totalDiscrepancy
    )
}

fun buildCashDrawerPeriodReportText(
    shopName: String,
    recap: CashDrawerPeriodRecap,
    formatCurrency: (Double) -> String
): String {
    val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))
    val sb = StringBuilder()
    sb.appendLine("*REKAP KAS LACI (${recap.periodLabel.uppercase()}) — ${shopName.uppercase()}*")
    sb.appendLine("Total Shift: ${recap.totalShifts} (Aktif: ${recap.openShiftsCount} | Tutup: ${recap.closedShiftsCount})")
    if (recap.closedShiftsCount > 0) {
        sb.appendLine("Rekonsiliasi Shift Tutup: ${recap.matchedShiftsCount} Pas | ${recap.overShiftsCount} Lebih | ${recap.shortShiftsCount} Kurang")
    }
    sb.appendLine("--------------------------------")
    sb.appendLine("Total Modal Awal: ${formatCurrency(recap.totalOpeningCash)}")
    sb.appendLine("(+) Penjualan Tunai Shift: ${formatCurrency(recap.totalCashSales)}")
    sb.appendLine("(+) Kas Masuk Manual: ${formatCurrency(recap.totalManualCashIn)}")
    sb.appendLine("(-) Kas Keluar Manual: ${formatCurrency(recap.totalManualCashOut)}")
    sb.appendLine("(=) Total Saldo Laci: ${formatCurrency(recap.totalExpectedCash)}")
    if (recap.closedShiftsCount > 0) {
        sb.appendLine("--------------------------------")
        sb.appendLine("Shift Tutup — Seharusnya: ${formatCurrency(recap.totalExpectedClosedCash)}")
        sb.appendLine("Shift Tutup — Uang Fisik: ${formatCurrency(recap.totalActualCash)}")
        val diff = recap.totalDiscrepancy
        val diffLabel = when {
            kotlin.math.abs(diff) < 0.5 -> "Cocok / Pas (Rp 0)"
            diff > 0 -> "Lebih (+${formatCurrency(diff)})"
            else -> "Kurang (-${formatCurrency(kotlin.math.abs(diff))})"
        }
        sb.appendLine("Total Selisih Shift Tutup: $diffLabel")
    }
    if (recap.totalNonCashSales > 0.0) {
        sb.appendLine("Info Penjualan Non-Tunai Shift: ${formatCurrency(recap.totalNonCashSales)}")
    }
    if (recap.shiftSummaries.isNotEmpty()) {
        sb.appendLine("--------------------------------")
        sb.appendLine("Rincian Shift:")
        recap.shiftSummaries.forEachIndexed { idx, item ->
            val s = item.session
            val expected = s.expectedCash ?: item.expectedCash
            val statusStr = if (s.status == "OPEN") {
                "TERBUKA (Est ${formatCurrency(expected)})"
            } else {
                val actual = s.actualCash ?: expected
                val diff = s.discrepancy ?: (actual - expected)
                val diffTag = when {
                    kotlin.math.abs(diff) < 0.5 -> "Pas"
                    diff > 0 -> "Lebih +${formatCurrency(diff)}"
                    else -> "Kurang -${formatCurrency(kotlin.math.abs(diff))}"
                }
                "Fisik ${formatCurrency(actual)} [$diffTag]"
            }
            sb.appendLine("${idx + 1}. ${dateFmt.format(Date(s.openedAt))} (${s.openedBy}) • Modal ${formatCurrency(s.openingCash)} • Tunai ${formatCurrency(item.cashSalesTotal)} -> $statusStr")
        }
    }
    return sb.toString().trim()
}


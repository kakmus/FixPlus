package com.example.data

import java.lang.StringBuilder
import com.example.domain.model.RepairStatus

object CsvHelper {

    // Helper to format a string value for CSV
    fun escapeCsv(value: Any?): String {
        val str = value?.toString() ?: ""
        if (str.contains(",") || str.contains("\"") || str.contains("\n") || str.contains("\r")) {
            return "\"" + str.replace("\"", "\"\"") + "\""
        }
        return str
    }

    // Helper to parse a line of CSV into tokens, handling quotes
    fun parseCsvLine(line: String): List<String> {
        val tokens = mutableListOf<String>()
        var inQuotes = false
        val sb = StringBuilder()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '\"') {
                    // Escaped quote
                    sb.append('\"')
                    i++
                } else {
                    // Toggle quote mode
                    inQuotes = !inQuotes
                }
            } else if (c == ',') {
                if (inQuotes) {
                    sb.append(c)
                } else {
                    tokens.add(sb.toString())
                    sb.setLength(0)
                }
            } else {
                sb.append(c)
            }
            i++
        }
        tokens.add(sb.toString())
        return tokens
    }

    // Export Customers to CSV
    fun exportCustomers(customers: List<Customer>): String {
        val sb = StringBuilder()
        sb.append("id,name,phone,email,address,loyaltyPoints,createdAt\n")
        customers.forEach {
            sb.append("${it.id},")
                .append("${escapeCsv(it.name)},")
                .append("${escapeCsv(it.phone)},")
                .append("${escapeCsv(it.email)},")
                .append("${escapeCsv(it.address)},")
                .append("${it.loyaltyPoints},")
                .append("${it.createdAt}\n")
        }
        return sb.toString()
    }

    // Import Customers from CSV
    fun importCustomers(csvContent: String): List<Customer> {
        val list = mutableListOf<Customer>()
        val lines = csvContent.lines()
        if (lines.isEmpty()) return list
        
        // Find header index mappings
        val headers = parseCsvLine(lines[0])
        val idIdx = headers.indexOf("id")
        val nameIdx = headers.indexOf("name")
        val phoneIdx = headers.indexOf("phone")
        val emailIdx = headers.indexOf("email")
        val addressIdx = headers.indexOf("address")
        val pointsIdx = headers.indexOf("loyaltyPoints")
        val createdIdx = headers.indexOf("createdAt")

        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) continue
            val tokens = parseCsvLine(line)
            if (tokens.size < 2) continue // Need at least name and phone
            
            val id = if (idIdx >= 0 && idIdx < tokens.size) tokens[idIdx].toIntOrNull() ?: 0 else 0
            val name = if (nameIdx >= 0 && nameIdx < tokens.size) tokens[nameIdx] else ""
            val phone = if (phoneIdx >= 0 && phoneIdx < tokens.size) tokens[phoneIdx] else ""
            val email = if (emailIdx >= 0 && emailIdx < tokens.size) tokens[emailIdx] else ""
            val address = if (addressIdx >= 0 && addressIdx < tokens.size) tokens[addressIdx] else ""
            val points = if (pointsIdx >= 0 && pointsIdx < tokens.size) tokens[pointsIdx].toIntOrNull() ?: 0 else 0
            val createdAt = if (createdIdx >= 0 && createdIdx < tokens.size) tokens[createdIdx].toLongOrNull() ?: System.currentTimeMillis() else System.currentTimeMillis()

            if (name.isNotEmpty() && phone.isNotEmpty()) {
                list.add(Customer(id, name, phone, email, address, points, createdAt))
            }
        }
        return list
    }

    // Export Spare Parts to CSV
    fun exportSpareParts(parts: List<SparePart>): String {
        val sb = StringBuilder()
        sb.append("id,name,sku,stock,minStock,costPrice,sellPrice,location\n")
        parts.forEach {
            sb.append("${it.id},")
                .append("${escapeCsv(it.name)},")
                .append("${escapeCsv(it.sku)},")
                .append("${it.stock},")
                .append("${it.minStock},")
                .append("${it.costPrice},")
                .append("${it.sellPrice},")
                .append("${escapeCsv(it.location)}\n")
        }
        return sb.toString()
    }

    // Import Spare Parts from CSV
    fun importSpareParts(csvContent: String): List<SparePart> {
        val list = mutableListOf<SparePart>()
        val lines = csvContent.lines()
        if (lines.isEmpty()) return list

        val headers = parseCsvLine(lines[0])
        val idIdx = headers.indexOf("id")
        val nameIdx = headers.indexOf("name")
        val skuIdx = headers.indexOf("sku")
        val stockIdx = headers.indexOf("stock")
        val minStockIdx = headers.indexOf("minStock")
        val costIdx = headers.indexOf("costPrice")
        val sellIdx = headers.indexOf("sellPrice")
        val locIdx = headers.indexOf("location")

        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) continue
            val tokens = parseCsvLine(line)
            if (tokens.size < 2) continue // Need at least name

            val id = if (idIdx >= 0 && idIdx < tokens.size) tokens[idIdx].toIntOrNull() ?: 0 else 0
            val name = if (nameIdx >= 0 && nameIdx < tokens.size) tokens[nameIdx] else ""
            val sku = if (skuIdx >= 0 && skuIdx < tokens.size) tokens[skuIdx] else ""
            val stock = if (stockIdx >= 0 && stockIdx < tokens.size) tokens[stockIdx].toIntOrNull() ?: 0 else 0
            val minStock = if (minStockIdx >= 0 && minStockIdx < tokens.size) tokens[minStockIdx].toIntOrNull() ?: 5 else 5
            val costPrice = if (costIdx >= 0 && costIdx < tokens.size) tokens[costIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val sellPrice = if (sellIdx >= 0 && sellIdx < tokens.size) tokens[sellIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val location = if (locIdx >= 0 && locIdx < tokens.size) tokens[locIdx] else ""

            if (name.isNotEmpty()) {
                list.add(SparePart(id, name, sku, stock, minStock, costPrice, sellPrice, location))
            }
        }
        return list
    }

    // Export Repair Records to CSV
    fun exportRepairRecords(repairs: List<RepairRecord>): String {
        val sb = StringBuilder()
        sb.append("id,customerId,customerName,customerPhone,deviceModel,serialOrImei,damageDescription,status,technicianId,technicianName,serviceFee,usedPartsJson,totalPrice,difficulty,notes,estimatedCost,downPayment,estimatedCompletionTime,createdByUser,pointsReward,createdAt,updatedAt,completedAt,pickedUpAt,finalPrice\n")
        repairs.forEach {
            sb.append("${it.id},")
                .append("${it.customerId},")
                .append("${escapeCsv(it.customerName)},")
                .append("${escapeCsv(it.customerPhone)},")
                .append("${escapeCsv(it.deviceModel)},")
                .append("${escapeCsv(it.serialOrImei)},")
                .append("${escapeCsv(it.damageDescription)},")
                .append("${escapeCsv(it.status)},")
                .append("${it.technicianId ?: ""},")
                .append("${escapeCsv(it.technicianName ?: "")},")
                .append("${it.serviceFee},")
                .append("${escapeCsv(it.usedPartsJson)},")
                .append("${it.totalPrice},")
                .append("${escapeCsv(it.difficulty)},")
                .append("${escapeCsv(it.notes)},")
                .append("${it.estimatedCost},")
                .append("${it.downPayment},")
                .append("${escapeCsv(it.estimatedCompletionTime)},")
                .append("${escapeCsv(it.createdByUser)},")
                .append("${it.pointsReward},")
                .append("${it.createdAt},")
                .append("${it.updatedAt},")
                .append("${it.completedAt ?: ""},")
                .append("${it.pickedUpAt ?: ""},")
                .append("${it.finalPrice ?: ""}\n")
        }
        return sb.toString()
    }

    // Import Repair Records from CSV
    fun importRepairRecords(csvContent: String): List<RepairRecord> {
        val list = mutableListOf<RepairRecord>()
        val lines = csvContent.lines()
        if (lines.isEmpty()) return list

        val headers = parseCsvLine(lines[0])
        val idIdx = headers.indexOf("id")
        val custIdIdx = headers.indexOf("customerId")
        val custNameIdx = headers.indexOf("customerName")
        val custPhoneIdx = headers.indexOf("customerPhone")
        val devModelIdx = headers.indexOf("deviceModel")
        val serialIdx = headers.indexOf("serialOrImei")
        val dmgIdx = headers.indexOf("damageDescription")
        val statusIdx = headers.indexOf("status")
        val techIdIdx = headers.indexOf("technicianId")
        val techNameIdx = headers.indexOf("technicianName")
        val feeIdx = headers.indexOf("serviceFee")
        val partsIdx = headers.indexOf("usedPartsJson")
        val totalIdx = headers.indexOf("totalPrice")
        val diffIdx = headers.indexOf("difficulty")
        val notesIdx = headers.indexOf("notes")
        val estCostIdx = headers.indexOf("estimatedCost")
        val dpIdx = headers.indexOf("downPayment")
        val estTimeIdx = headers.indexOf("estimatedCompletionTime")
        val userIdx = headers.indexOf("createdByUser")
        val pointsIdx = headers.indexOf("pointsReward")
        val createdIdx = headers.indexOf("createdAt")
        val updatedIdx = headers.indexOf("updatedAt")
        val completedIdx = headers.indexOf("completedAt")
        val pickedUpIdx = headers.indexOf("pickedUpAt")
        val finalPriceIdx = headers.indexOf("finalPrice")

        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) continue
            val tokens = parseCsvLine(line)
            if (tokens.size < 4) continue // Need at least basic details

            val id = if (idIdx >= 0 && idIdx < tokens.size) tokens[idIdx].toIntOrNull() ?: 0 else 0
            val customerId = if (custIdIdx >= 0 && custIdIdx < tokens.size) tokens[custIdIdx].toIntOrNull()?.takeIf { it > 0 } else null
            val customerName = (if (custNameIdx >= 0 && custNameIdx < tokens.size) tokens[custNameIdx] else "").ifBlank { "Umum" }
            val customerPhone = if (custPhoneIdx >= 0 && custPhoneIdx < tokens.size) tokens[custPhoneIdx] else ""
            val deviceModel = if (devModelIdx >= 0 && devModelIdx < tokens.size) tokens[devModelIdx] else ""
            val serialOrImei = if (serialIdx >= 0 && serialIdx < tokens.size) tokens[serialIdx] else ""
            val damageDescription = if (dmgIdx >= 0 && dmgIdx < tokens.size) tokens[dmgIdx] else ""
            val statusStr = if (statusIdx >= 0 && statusIdx < tokens.size) tokens[statusIdx] else "Baru"
            val status = Converters().toRepairStatus(statusStr)
            val technicianId = if (techIdIdx >= 0 && techIdIdx < tokens.size) tokens[techIdIdx].toIntOrNull() else null
            val technicianName = if (techNameIdx >= 0 && techNameIdx < tokens.size && tokens[techNameIdx].isNotEmpty()) tokens[techNameIdx] else null
            val serviceFee = if (feeIdx >= 0 && feeIdx < tokens.size) tokens[feeIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val usedPartsJson = if (partsIdx >= 0 && partsIdx < tokens.size) tokens[partsIdx] else "[]"
            val totalPrice = if (totalIdx >= 0 && totalIdx < tokens.size) tokens[totalIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val difficulty = if (diffIdx >= 0 && diffIdx < tokens.size) tokens[diffIdx] else "Sedang"
            val notes = if (notesIdx >= 0 && notesIdx < tokens.size) tokens[notesIdx] else ""
            val estimatedCost = if (estCostIdx >= 0 && estCostIdx < tokens.size) tokens[estCostIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val downPayment = if (dpIdx >= 0 && dpIdx < tokens.size) tokens[dpIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val estimatedCompletionTime = if (estTimeIdx >= 0 && estTimeIdx < tokens.size) tokens[estTimeIdx] else ""
            val createdByUser = if (userIdx >= 0 && userIdx < tokens.size) tokens[userIdx] else ""
            val pointsReward = if (pointsIdx >= 0 && pointsIdx < tokens.size) tokens[pointsIdx].toIntOrNull() ?: 0 else 0
            val createdAt = if (createdIdx >= 0 && createdIdx < tokens.size) tokens[createdIdx].toLongOrNull() ?: System.currentTimeMillis() else System.currentTimeMillis()
            val updatedAt = if (updatedIdx >= 0 && updatedIdx < tokens.size) tokens[updatedIdx].toLongOrNull() ?: System.currentTimeMillis() else System.currentTimeMillis()
            val completedAt = if (completedIdx >= 0 && completedIdx < tokens.size && tokens[completedIdx].isNotEmpty()) tokens[completedIdx].toLongOrNull() else null
            val pickedUpAt = if (pickedUpIdx >= 0 && pickedUpIdx < tokens.size && tokens[pickedUpIdx].isNotEmpty()) tokens[pickedUpIdx].toLongOrNull() else null
            val finalPrice = if (finalPriceIdx >= 0 && finalPriceIdx < tokens.size && tokens[finalPriceIdx].isNotEmpty()) tokens[finalPriceIdx].toDoubleOrNull()?.takeIf { it > 0.0 } else null

            if (deviceModel.isNotEmpty()) {
                list.add(
                    RepairRecord(
                        id = id,
                        customerId = customerId,
                        customerName = customerName,
                        customerPhone = customerPhone,
                        deviceModel = deviceModel,
                        serialOrImei = serialOrImei,
                        damageDescription = damageDescription,
                        status = status,
                        technicianId = technicianId,
                        technicianName = technicianName,
                        serviceFee = serviceFee,
                        usedPartsJson = usedPartsJson,
                        totalPrice = totalPrice,
                        difficulty = difficulty,
                        notes = notes,
                        estimatedCost = estimatedCost,
                        downPayment = downPayment,
                        estimatedCompletionTime = estimatedCompletionTime,
                        createdByUser = createdByUser,
                        pointsReward = pointsReward,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        completedAt = completedAt,
                        pickedUpAt = pickedUpAt,
                        finalPrice = finalPrice
                    )
                )
            }
        }
        return list
    }

    // Export Transactions to CSV
    fun exportTransactions(transactions: List<Transaction>): String {
        val sb = StringBuilder()
        sb.append("id,invoiceNumber,repairRecordId,customerId,customerName,subtotal,discount,grandTotal,paymentMethod,paidAmount,changeAmount,itemsJson,timestamp\n")
        transactions.forEach {
            sb.append("${it.id},")
                .append("${escapeCsv(it.invoiceNumber)},")
                .append("${it.repairRecordId ?: ""},")
                .append("${it.customerId ?: ""},")
                .append("${escapeCsv(it.customerName)},")
                .append("${it.subtotal},")
                .append("${it.discount},")
                .append("${it.grandTotal},")
                .append("${escapeCsv(it.paymentMethod)},")
                .append("${it.paidAmount},")
                .append("${it.changeAmount},")
                .append("${escapeCsv(it.itemsJson)},")
                .append("${it.timestamp}\n")
        }
        return sb.toString()
    }

    // Import Transactions from CSV
    fun importTransactions(csvContent: String): List<Transaction> {
        val list = mutableListOf<Transaction>()
        val lines = csvContent.lines()
        if (lines.isEmpty()) return list

        val headers = parseCsvLine(lines[0])
        val idIdx = headers.indexOf("id")
        val invIdx = headers.indexOf("invoiceNumber")
        val repIdIdx = headers.indexOf("repairRecordId")
        val custIdIdx = headers.indexOf("customerId")
        val custNameIdx = headers.indexOf("customerName")
        val subtotalIdx = headers.indexOf("subtotal")
        val discIdx = headers.indexOf("discount")
        val grandIdx = headers.indexOf("grandTotal")
        val payIdx = headers.indexOf("paymentMethod")
        val paidIdx = headers.indexOf("paidAmount")
        val changeIdx = headers.indexOf("changeAmount")
        val itemsIdx = headers.indexOf("itemsJson")
        val timeIdx = headers.indexOf("timestamp")

        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) continue
            val tokens = parseCsvLine(line)
            if (tokens.size < 2) continue

            val id = if (idIdx >= 0 && idIdx < tokens.size) tokens[idIdx].toIntOrNull() ?: 0 else 0
            val invoiceNumber = if (invIdx >= 0 && invIdx < tokens.size && tokens[invIdx].isNotEmpty()) tokens[invIdx] else "INV-${System.currentTimeMillis() / 1000}"
            val repairRecordId = if (repIdIdx >= 0 && repIdIdx < tokens.size) tokens[repIdIdx].toIntOrNull() else null
            val customerId = if (custIdIdx >= 0 && custIdIdx < tokens.size) tokens[custIdIdx].toIntOrNull() else null
            val customerName = if (custNameIdx >= 0 && custNameIdx < tokens.size) tokens[custNameIdx] else ""
            val subtotal = if (subtotalIdx >= 0 && subtotalIdx < tokens.size) tokens[subtotalIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val discount = if (discIdx >= 0 && discIdx < tokens.size) tokens[discIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val grandTotal = if (grandIdx >= 0 && grandIdx < tokens.size) tokens[grandIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val paymentMethod = if (payIdx >= 0 && payIdx < tokens.size) tokens[payIdx] else "Tunai"
            val paidAmount = if (paidIdx >= 0 && paidIdx < tokens.size) tokens[paidIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val changeAmount = if (changeIdx >= 0 && changeIdx < tokens.size) tokens[changeIdx].toDoubleOrNull() ?: 0.0 else 0.0
            val itemsJson = if (itemsIdx >= 0 && itemsIdx < tokens.size) tokens[itemsIdx] else "[]"
            val timestamp = if (timeIdx >= 0 && timeIdx < tokens.size) tokens[timeIdx].toLongOrNull() ?: System.currentTimeMillis() else System.currentTimeMillis()

            if (customerName.isNotEmpty()) {
                list.add(
                    Transaction(
                        id = id,
                        invoiceNumber = invoiceNumber,
                        repairRecordId = repairRecordId,
                        customerId = customerId,
                        customerName = customerName,
                        subtotal = subtotal,
                        discount = discount,
                        grandTotal = grandTotal,
                        paymentMethod = paymentMethod,
                        paidAmount = paidAmount,
                        changeAmount = changeAmount,
                        itemsJson = itemsJson,
                        timestamp = timestamp
                    )
                )
            }
        }
        return list
    }
}

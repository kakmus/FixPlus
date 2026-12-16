package com.example.data.telegram

import android.content.Context
import com.example.data.AppRepository
import com.example.data.RepairRecord
import com.example.data.ServiceProduct
import com.example.data.SparePart
import com.example.data.ai.AiChatTurn
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiVendor
import com.example.data.ai.GroqApiClient
import com.example.data.ai.MultiProviderAiClient
import com.example.data.ai.ProviderConfig
import com.example.data.tracking.OnlineTrackingManager
import com.example.domain.model.RepairStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TelegramReplyPayload(
    val textHtml: String,
    val replyMarkup: JSONObject? = null,
    val matchedIntent: String
)

class TelegramCustomerResponder(
    private val context: Context,
    private val repository: AppRepository
) {
    private val appCtx = context.applicationContext
    private val shopPrefs = appCtx.getSharedPreferences("shop_settings", Context.MODE_PRIVATE)
    private val groqClient = GroqApiClient(appCtx)
    private val multiClient = MultiProviderAiClient()
    private val idLocale = Locale("id", "ID")

    private data class ShopInfo(
        val name: String,
        val address: String,
        val phone: String,
        val footer: String
    )

    private fun loadShopInfo(): ShopInfo {
        return ShopInfo(
            name = shopPrefs.getString("shop_name", "FixPlus POS & Service") ?: "FixPlus POS & Service",
            address = shopPrefs.getString("shop_address", "Jl. Teknobi No. 99, Jakarta") ?: "Jl. Teknobi No. 99, Jakarta",
            phone = shopPrefs.getString("shop_phone", "081234567890") ?: "081234567890",
            footer = shopPrefs.getString("shop_footer", "Terima kasih atas kunjungan Anda!") ?: "Terima kasih atas kunjungan Anda!"
        )
    }

    suspend fun handleIncomingMessage(
        chatId: Long,
        senderName: String,
        rawInput: String
    ): TelegramReplyPayload {
        val text = rawInput.trim()
        val lower = text.lowercase(idLocale)
        val botSettings = TelegramBotPreferences.load(appCtx)
        val shop = loadShopInfo()

        // 1. Callback tombol inline & tombol ReplyKeyboard utama
        when {
            lower == "cmd:cek_prompt" || lower == "🔍 cek status servis" || lower == "cek status servis" -> {
                return buildCekPromptReply(shop)
            }
            lower == "cmd:estimasi" || lower == "💰 estimasi biaya & waktu" || lower == "estimasi biaya & waktu" -> {
                return buildEstimationReply(keyword = "", botSettings = botSettings, shop = shop)
            }
            lower == "cmd:jambuka" || lower == "🕒 jam buka" || lower == "🕒 jam buka & lokasi" || lower == "jam buka" -> {
                return buildOpeningHoursReply(botSettings, shop)
            }
            lower == "cmd:lokasi" || lower == "📍 alamat & kontak" || lower == "alamat & kontak" -> {
                return buildLocationAndContactReply(botSettings, shop)
            }
            lower == "cmd:garansi" || lower == "🛡️ info garansi" || lower == "info garansi" -> {
                return buildWarrantyReply(botSettings, shop)
            }
            lower == "cmd:bantuan" || lower == "❓ bantuan" || lower == "bantuan" -> {
                return buildHelpReply(shop)
            }
        }

        // 2. Perintah slash Telegram
        val normalizedCmd = lower.substringBefore(" ").substringBefore("@")
        val arg = text.substringAfter(" ", "").trim()

        when (normalizedCmd) {
            "/start" -> {
                return if (arg.isNotBlank()) {
                    buildRepairLookupReply(chatId, arg, shop)
                } else {
                    buildWelcomeReply(senderName, botSettings, shop)
                }
            }
            "/menu", "menu" -> return buildWelcomeReply(senderName, botSettings, shop)
            "/cek", "/status" -> {
                return if (arg.isBlank()) {
                    buildCekPromptReply(shop)
                } else {
                    buildRepairLookupReply(chatId, arg, shop)
                }
            }
            "/estimasi", "/harga", "/biaya" -> {
                return buildEstimationReply(keyword = arg, botSettings = botSettings, shop = shop)
            }
            "/jambuka", "/jam" -> return buildOpeningHoursReply(botSettings, shop)
            "/lokasi", "/alamat", "/kontak", "/admin" -> return buildLocationAndContactReply(botSettings, shop)
            "/garansi", "/faq", "/syarat" -> return buildWarrantyReply(botSettings, shop)
            "/bantuan", "/help" -> return buildHelpReply(shop)
        }

        // 3. Deteksi sapaan umum
        if (lower in setOf("halo", "hai", "hi", "hello", "p", "permisi", "assalamualaikum", "selamat pagi", "selamat siang", "selamat sore", "selamat malam")) {
            return buildWelcomeReply(senderName, botSettings, shop)
        }

        // 4. Deteksi otomatis Cek Servisan (kode SRV-, #id, no HP, atau kata "cek ...")
        val extractedRepairQuery = extractRepairLookupQuery(text)
        if (extractedRepairQuery != null) {
            return buildRepairLookupReply(chatId, extractedRepairQuery, shop)
        }

        // 5. Deteksi otomatis Jam Buka
        if (containsAny(lower, "jam buka", "jam tutup", "buka jam", "tutup jam", "operasional", "hari minggu", "hari libur")) {
            return buildOpeningHoursReply(botSettings, shop)
        }

        // 6. Deteksi otomatis Alamat / Lokasi / Kontak WA
        if (containsAny(lower, "alamat", "lokasi", "dimana", "di mana", "maps", "google map", "nomor wa", "whatsapp", "hubungi admin", "telepon toko")) {
            return buildLocationAndContactReply(botSettings, shop)
        }

        // 7. Deteksi otomatis Garansi
        if (containsAny(lower, "garansi", "klaim", "syarat servis", "ketentuan")) {
            return buildWarrantyReply(botSettings, shop)
        }

        // 8. Deteksi otomatis Estimasi Biaya & Waktu Pengerjaan
        if (containsAny(
                lower,
                "estimasi", "biaya", "harga", "ongkos", "tarif", "berapa", "lama pengerjaan", "waktu pengerjaan",
                "ganti lcd", "lcd", "layar", "baterai", "batre", "battery", "konektor", "charger", "cas",
                "ic ", "mati total", "matot", "kena air", "bootloop", "flashing", "software", "speaker", "mic", "kamera", "backdoor", "tempered"
            )
        ) {
            val cleanedKeyword = cleanEstimateKeyword(text)
            return buildEstimationReply(keyword = cleanedKeyword, botSettings = botSettings, shop = shop)
        }

        // 9. Fallback AI Cerdas (jika diaktifkan) atau menu panduan ramah
        if (botSettings.aiFallbackEnabled) {
            val aiAnswer = tryGenerateCustomerAiReply(text, botSettings, shop)
            if (!aiAnswer.isNullOrBlank()) {
                return TelegramReplyPayload(
                    textHtml = "${TelegramBotApiClient.escapeHtml(aiAnswer)}\n\n<i>Ketik /menu untuk tombol layanan cepat.</i>",
                    replyMarkup = buildMainReplyKeyboard(),
                    matchedIntent = "AI Customer Care"
                )
            }
        }

        return buildFallbackHelpReply(shop)
    }

    private fun buildWelcomeReply(
        senderName: String,
        botSettings: TelegramBotSettingsState,
        shop: ShopInfo
    ): TelegramReplyPayload {
        val escShop = TelegramBotApiClient.escapeHtml(shop.name)
        val escSender = TelegramBotApiClient.escapeHtml(senderName)
        val escWelcome = TelegramBotApiClient.escapeHtml(botSettings.welcomeMessage)

        val msg = """
            👋 Halo <b>$escSender</b>!
            Selamat datang di <b>$escShop</b>.

            $escWelcome

            <b>Layanan Cepat yang Tersedia:</b>
            • 🔍 <b>Cek Servisan</b>: ketik <code>/cek SRV-xxx</code> atau nomor HP Anda
            • 💰 <b>Estimasi Biaya & Waktu</b>: ketik <code>/estimasi LCD iPhone 11</code>
            • 🕒 <b>Jam Buka</b>: ketik <code>/jambuka</code>
            • 📍 <b>Lokasi & Kontak</b>: ketik <code>/lokasi</code>
            • 🛡️ <b>Info Garansi</b>: ketik <code>/garansi</code>

            Silakan pilih menu tombol di bawah atau langsung ketik pertanyaan Anda 👇
        """.trimIndent()

        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainInlineAndReplyHint(),
            matchedIntent = "Menu Sambutan"
        )
    }

    private fun buildCekPromptReply(shop: ShopInfo): TelegramReplyPayload {
        val msg = """
            🔍 <b>Cek Status Servisan — ${TelegramBotApiClient.escapeHtml(shop.name)}</b>

            Untuk mengecek progres servis perangkat Anda, silakan kirim salah satu format berikut:
            • Kode tiket: <code>/cek SRV-173123456</code> atau langsung ketik <code>SRV-...</code>
            • Nomor HP terdaftar: <code>/cek 08123456789</code>
            • Nomor IMEI / Serial: <code>/cek IMEI-998877</code>

            <i>Catatan: Setelah mengecek, Telegram Anda otomatis terdaftar untuk menerima notifikasi saat status servis berubah.</i>
        """.trimIndent()
        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Panduan Cek Servis"
        )
    }

    private suspend fun buildRepairLookupReply(
        chatId: Long,
        query: String,
        shop: ShopInfo
    ): TelegramReplyPayload {
        val cleaned = query.trim()
        val normPhoneQuery = TelegramBotPreferences.normalizePhoneDigits(cleaned)
        val allRepairs = repository.allRepairs.first()

        val matches = allRepairs.filter { r ->
            val idMatch = cleaned.removePrefix("#").toIntOrNull()?.let { it == r.id } == true
            val srvMatch = cleaned.length >= 4 && r.serviceId.contains(cleaned, ignoreCase = true)
            val imeiMatch = cleaned.length >= 5 && r.serialOrImei.isNotBlank() &&
                r.serialOrImei.contains(cleaned, ignoreCase = true)
            val phoneMatch = normPhoneQuery.length >= 6 &&
                TelegramBotPreferences.normalizePhoneDigits(r.customerPhone).let { stored ->
                    stored.isNotEmpty() && (stored == normPhoneQuery || stored.endsWith(normPhoneQuery) || normPhoneQuery.endsWith(stored))
                }
            idMatch || srvMatch || imeiMatch || phoneMatch
        }.sortedByDescending { it.updatedAt }.take(3)

        if (matches.isEmpty()) {
            val msg = """
                🔎 Data servisan untuk <code>${TelegramBotApiClient.escapeHtml(cleaned)}</code> tidak ditemukan.

                Pastikan kode tiket (contoh: <code>SRV-173...</code>) atau nomor HP yang terdaftar saat antri sudah benar.
                Jika butuh bantuan admin, hubungi WhatsApp/Telp: <b>${TelegramBotApiClient.escapeHtml(shop.phone)}</b>.
            """.trimIndent()
            return TelegramReplyPayload(
                textHtml = msg,
                replyMarkup = buildMainReplyKeyboard(),
                matchedIntent = "Cek Servis (Tidak Ditemukan)"
            )
        }

        // Daftarkan chatId ke tiket yang ditemukan untuk notifikasi otomatis
        matches.forEach { r ->
            TelegramBotPreferences.subscribeChatToRepair(
                context = appCtx,
                chatId = chatId,
                repairId = r.id,
                customerPhone = r.customerPhone
            )
        }

        val sb = StringBuilder()
        sb.append("📱 <b>Hasil Pengecekan Status Servis</b>\n")
        if (matches.size > 1) {
            sb.append("<i>Menampilkan ${matches.size} tiket terbaru:</i>\n")
        }

        matches.forEachIndexed { idx, r ->
            if (idx > 0) sb.append("\n━━━━━━━━━━━━━━\n")
            sb.append("\n")
            sb.append(formatSingleRepairCard(r))
        }

        if (chatId != 0L) {
            sb.append("\n\n🔔 <i>Chat ini otomatis terdaftar untuk mendapat kabar jika status servis diperbarui.</i>")
        }

        return TelegramReplyPayload(
            textHtml = sb.toString(),
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Cek Servis (${matches.first().serviceId})"
        )
    }

    private fun formatSingleRepairCard(r: RepairRecord): String {
        val statusIcon = statusEmoji(r.status)
        val statusHint = statusCustomerHint(r.status)
        val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale)
        val updatedStr = dateFmt.format(Date(r.updatedAt))

        val displayCost = when {
            r.totalPrice > 0.0 -> "${formatRupiah(r.totalPrice)} (Total Biaya)"
            r.estimatedCost != null && r.estimatedCost > 0.0 -> "${formatRupiah(r.estimatedCost)} (Estimasi Awal)"
            else -> "Menunggu konfirmasi diagnosa"
        }

        val dpInfo = if (r.downPayment != null && r.downPayment > 0.0) {
            val baseAmount = if (r.totalPrice > 0.0) r.totalPrice else (r.estimatedCost ?: 0.0)
            val sisa = (baseAmount - r.downPayment).coerceAtLeast(0.0)
            "\n• <b>DP Masuk:</b> ${formatRupiah(r.downPayment)}" +
                if (baseAmount > 0.0) " | <b>Sisa:</b> ${formatRupiah(sisa)}" else ""
        } else {
            ""
        }

        val etaText = r.estimatedCompletionTime.ifBlank { defaultEtaByDifficulty(r.difficulty) }
        val warrantyText = if (r.warrantyDays > 0 && (r.status == RepairStatus.SELESAI || r.status == RepairStatus.DIAMBIL)) {
            "\n• <b>Garansi:</b> ${r.warrantyDays} hari"
        } else {
            ""
        }

        val webPortalUrl = OnlineTrackingManager(appCtx).resolveTrackingLink(r).let {
            it.webPortalUrl ?: it.customUrl
        }
        val webLine = if (!webPortalUrl.isNullOrBlank()) {
            val escUrl = TelegramBotApiClient.escapeHtml(webPortalUrl)
            "\n• <b>Portal Web:</b> <a href=\"$escUrl\">$escUrl</a>"
        } else {
            ""
        }

        return """
            <b>Kode Tiket:</b> <code>${TelegramBotApiClient.escapeHtml(r.serviceId)}</code> (#${r.id})
            • <b>Perangkat:</b> ${TelegramBotApiClient.escapeHtml(r.deviceModel)}
            • <b>Pelanggan:</b> ${TelegramBotApiClient.escapeHtml(maskCustomerName(r.customerName))}
            • <b>Keluhan:</b> ${TelegramBotApiClient.escapeHtml(r.damageDescription)}
            • <b>Status:</b> $statusIcon <b>${TelegramBotApiClient.escapeHtml(r.status.label)}</b>
              <i>$statusHint</i>
            • <b>Biaya:</b> $displayCost$dpInfo
            • <b>Estimasi Pengerjaan:</b> ${TelegramBotApiClient.escapeHtml(etaText)}$warrantyText
            • <b>Update Terakhir:</b> $updatedStr$webLine
        """.trimIndent()
    }

    private suspend fun buildEstimationReply(
        keyword: String,
        botSettings: TelegramBotSettingsState,
        shop: ShopInfo
    ): TelegramReplyPayload {
        val services = repository.allServiceProducts.first()
        val parts = repository.allSpareParts.first()
        val cleanKw = keyword.trim().lowercase(idLocale)
        val tokens = cleanKw.split(Regex("\\s+")).filter { it.length >= 2 }

        val sb = StringBuilder()
        sb.append("💰 <b>Estimasi Biaya & Waktu Pengerjaan</b>\n")
        sb.append("<i>${TelegramBotApiClient.escapeHtml(shop.name)}</i>\n\n")

        if (tokens.isNotEmpty()) {
            val matchedServices = services.filter { s ->
                val nameLower = s.name.lowercase(idLocale)
                tokens.any { nameLower.contains(it) }
            }.take(6)

            val matchedParts = parts.filter { p ->
                val nameLower = p.name.lowercase(idLocale)
                tokens.any { nameLower.contains(it) }
            }.take(6)

            if (matchedServices.isNotEmpty() || matchedParts.isNotEmpty()) {
                sb.append("Hasil pencarian untuk <b>\"${TelegramBotApiClient.escapeHtml(keyword)}\"</b>:\n")

                if (matchedServices.isNotEmpty()) {
                    sb.append("\n<b>🛠️ Jasa Servis:</b>\n")
                    matchedServices.forEach { s ->
                        sb.append("• ${TelegramBotApiClient.escapeHtml(s.name)}: <b>${formatRupiah(s.basePrice)}</b>\n")
                    }
                }

                if (matchedParts.isNotEmpty()) {
                    sb.append("\n<b>🧩 Ketersediaan Sparepart (Belum termasuk jasa pasang):</b>\n")
                    matchedParts.forEach { p ->
                        val stockStatus = when {
                            p.stock <= 0 -> "Stok Kosong (Bisa Pre-Order)"
                            p.stock <= p.minStock -> "Stok Terbatas (${p.stock})"
                            else -> "Tersedia (${p.stock})"
                        }
                        sb.append("• ${TelegramBotApiClient.escapeHtml(p.name)}: <b>${formatRupiah(p.sellPrice)}</b> — <i>$stockStatus</i>\n")
                    }
                }

                sb.append("\n⏱️ <b>Perkiraan Waktu Pengerjaan:</b>\n")
                sb.append("${inferTurnaroundByKeyword(cleanKw)}\n")
            } else {
                sb.append("Belum ditemukan item persis untuk <b>\"${TelegramBotApiClient.escapeHtml(keyword)}\"</b> di katalog cepat.\n\n")
                sb.append("⏱️ <b>Panduan Estimasi Umum:</b>\n")
                sb.append("${TelegramBotApiClient.escapeHtml(botSettings.estimatedTurnaroundInfo)}\n")
                sb.append("\n${inferGeneralCostGuidance(cleanKw)}\n")
            }
        } else {
            if (services.isNotEmpty()) {
                sb.append("<b>🛠️ Daftar Jasa Populer:</b>\n")
                services.take(6).forEach { s ->
                    sb.append("• ${TelegramBotApiClient.escapeHtml(s.name)}: <b>${formatRupiah(s.basePrice)}</b>\n")
                }
                sb.append("\n")
            }
            if (parts.isNotEmpty()) {
                sb.append("<b>🧩 Contoh Sparepart Ready:</b>\n")
                parts.filter { it.stock > 0 }.take(5).forEach { p ->
                    sb.append("• ${TelegramBotApiClient.escapeHtml(p.name)}: <b>${formatRupiah(p.sellPrice)}</b>\n")
                }
                sb.append("\n")
            }
            sb.append("⏱️ <b>Estimasi Waktu Pengerjaan:</b>\n")
            sb.append("${TelegramBotApiClient.escapeHtml(botSettings.estimatedTurnaroundInfo)}\n")
        }

        sb.append("\n📌 <i>Ketik tipe HP & keluhan spesifik, misal:</i> <code>/estimasi LCD iPhone 11</code>\n")
        sb.append("<i>*Harga akhir dipastikan setelah pengecekan/diagnosa fisik oleh teknisi (Gratis cek awal).</i>")

        return TelegramReplyPayload(
            textHtml = sb.toString(),
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Estimasi Biaya & Waktu"
        )
    }

    private fun buildOpeningHoursReply(
        botSettings: TelegramBotSettingsState,
        shop: ShopInfo
    ): TelegramReplyPayload {
        val msg = """
            🕒 <b>Jam Buka — ${TelegramBotApiClient.escapeHtml(shop.name)}</b>

            ${TelegramBotApiClient.escapeHtml(botSettings.operatingHours)}

            📍 <b>Alamat:</b> ${TelegramBotApiClient.escapeHtml(shop.address)}
            📞 <b>WhatsApp / Telp:</b> ${TelegramBotApiClient.escapeHtml(shop.phone)}

            <i>Untuk antar unit atau tanya antrean hari ini, silakan hubungi nomor di atas.</i>
        """.trimIndent()
        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Jam Buka Toko"
        )
    }

    private fun buildLocationAndContactReply(
        botSettings: TelegramBotSettingsState,
        shop: ShopInfo
    ): TelegramReplyPayload {
        val mapsSection = if (botSettings.mapsLink.isNotBlank()) {
            "\n🗺️ <b>Google Maps:</b> ${TelegramBotApiClient.escapeHtml(botSettings.mapsLink)}"
        } else {
            ""
        }
        val msg = """
            📍 <b>Lokasi & Kontak Resmi — ${TelegramBotApiClient.escapeHtml(shop.name)}</b>

            • <b>Alamat:</b> ${TelegramBotApiClient.escapeHtml(shop.address)}
            • <b>WhatsApp / Telepon:</b> ${TelegramBotApiClient.escapeHtml(shop.phone)}$mapsSection

            🕒 <b>Jam Operasional:</b>
            ${TelegramBotApiClient.escapeHtml(botSettings.operatingHours)}

            <i>${TelegramBotApiClient.escapeHtml(shop.footer)}</i>
        """.trimIndent()
        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Lokasi & Kontak"
        )
    }

    private fun buildWarrantyReply(
        botSettings: TelegramBotSettingsState,
        shop: ShopInfo
    ): TelegramReplyPayload {
        val msg = """
            🛡️ <b>Info Garansi & Prosedur Servis — ${TelegramBotApiClient.escapeHtml(shop.name)}</b>

            <b>Ketentuan Garansi:</b>
            ${TelegramBotApiClient.escapeHtml(botSettings.warrantyPolicy)}

            <b>Alur Pengerjaan Servis:</b>
            1️⃣ Penerimaan unit & cetak kode tiket (<code>SRV-...</code>)
            2️⃣ Diagnosa kerusakan oleh teknisi
            3️⃣ Konfirmasi estimasi biaya & waktu sebelum dikerjakan
            4️⃣ Pengerjaan & pengujian fungsi menyeluruh
            5️⃣ Notifikasi selesai & unit siap diambil

            Jika ada kendala terkait garansi, bawa unit beserta nota ke toko atau hubungi <b>${TelegramBotApiClient.escapeHtml(shop.phone)}</b>.
        """.trimIndent()
        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Info Garansi"
        )
    }

    private fun buildHelpReply(shop: ShopInfo): TelegramReplyPayload {
        val msg = """
            ❓ <b>Panduan Perintah Layanan Pelanggan</b>
            <i>${TelegramBotApiClient.escapeHtml(shop.name)}</i>

            • <code>/start</code> — Tampilkan menu utama
            • <code>/cek SRV-173123456</code> — Cek progres servis via kode tiket
            • <code>/cek 08123456789</code> — Cek progres servis via nomor HP
            • <code>/estimasi LCD iPhone 11</code> — Cek perkiraan harga & waktu pengerjaan
            • <code>/jambuka</code> — Cek jam operasional toko
            • <code>/lokasi</code> — Cek alamat toko, Maps & WhatsApp
            • <code>/garansi</code> — Baca syarat & garansi servis

            Anda juga bisa mengetik langsung keluhan HP Anda atau mengetuk tombol menu di bawah 👇
        """.trimIndent()
        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Panduan Bantuan"
        )
    }

    private fun buildFallbackHelpReply(shop: ShopInfo): TelegramReplyPayload {
        val msg = """
            🙏 Maaf, saya belum memahami pesan tersebut secara spesifik.

            Anda bisa menggunakan tombol menu di bawah atau mengetik perintah:
            • <code>/cek SRV-...</code> atau kirim <b>nomor HP</b> untuk cek servisan
            • <code>/estimasi [kerusakan/part]</code> untuk cek biaya & durasi
            • <code>/jambuka</code> untuk jadwal buka toko
            • <code>/lokasi</code> untuk alamat & kontak Admin (<b>${TelegramBotApiClient.escapeHtml(shop.phone)}</b>)
        """.trimIndent()
        return TelegramReplyPayload(
            textHtml = msg,
            replyMarkup = buildMainReplyKeyboard(),
            matchedIntent = "Panduan Fallback"
        )
    }

    private suspend fun tryGenerateCustomerAiReply(
        customerQuestion: String,
        botSettings: TelegramBotSettingsState,
        shop: ShopInfo
    ): String? {
        val services = repository.allServiceProducts.first()
        val parts = repository.allSpareParts.first()

        val catalogSummary = buildString {
            if (services.isNotEmpty()) {
                append("Daftar Jasa Servis:\n")
                services.take(15).forEach {
                    append("- ${it.name}: ${formatRupiah(it.basePrice)}\n")
                }
            }
            if (parts.isNotEmpty()) {
                append("Daftar Sparepart Tersedia (Harga Jual, belum termasuk jasa):\n")
                parts.take(20).forEach {
                    val status = if (it.stock > 0) "Stok Ada" else "Pre-Order"
                    append("- ${it.name}: ${formatRupiah(it.sellPrice)} ($status)\n")
                }
            }
        }

        val systemPrompt = """
            Anda adalah Customer Service resmi toko servis HP "${shop.name}" di Telegram.
            Jawab pertanyaan pelanggan dengan sopan, ramah, singkat (maks 120 kata), dan akurat dalam Bahasa Indonesia.
            ATURAN KEAMANAN KETAT:
            - JANGAN PERNAH menyebutkan data pelanggan lain, omset, HPP/harga beli modal, atau PIN/user internal toko.
            - Jika pelanggan menanyakan status HP mereka, arahkan untuk mengetik /cek diikuti kode tiket SRV atau nomor HP mereka.
            - Gunakan data toko berikut:
              Alamat: ${shop.address}
              No WA/Telp: ${shop.phone}
              Jam Buka: ${botSettings.operatingHours}
              Estimasi Pengerjaan: ${botSettings.estimatedTurnaroundInfo}
              Garansi: ${botSettings.warrantyPolicy}
              $catalogSummary
        """.trimIndent()

        val (activeVendor, activeModelId) = AiProviderConfigStore.loadActiveSelection(appCtx)
        val configs = AiProviderConfigStore.loadAllConfigs(appCtx)
        val activeConfig = configs[activeVendor] ?: ProviderConfig(activeVendor)

        return try {
            if (activeVendor != AiVendor.FIREBASE_GEMINI && AiProviderConfigStore.isVendorReady(activeConfig)) {
                val key = AiProviderConfigStore.getEffectiveApiKey(activeConfig)
                withTimeout(15_000L) {
                    multiClient.generateChatCompletion(
                        vendor = activeVendor,
                        apiKey = key,
                        baseUrl = activeConfig.baseUrl,
                        modelId = activeModelId,
                        turns = listOf(
                            AiChatTurn("system", systemPrompt),
                            AiChatTurn("user", customerQuestion)
                        )
                    )
                }
            } else if (groqClient.isApiKeyConfigured()) {
                withTimeout(15_000L) {
                    groqClient.generateChatCompletion(
                        modelId = "llama-3.3-70b-versatile",
                        turns = listOf(
                            com.example.data.ai.GroqChatTurn("system", systemPrompt),
                            com.example.data.ai.GroqChatTurn("user", customerQuestion)
                        )
                    )
                }
            } else {
                withTimeout(15_000L) {
                    Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
                        .generateContent("$systemPrompt\n\nPertanyaan Pelanggan: $customerQuestion")
                        .text
                }
            }?.trim()?.take(1200)
        } catch (_: Exception) {
            null
        }
    }

    fun formatRepairStatusPushMessage(repair: RepairRecord): String {
        val shop = loadShopInfo()
        val emoji = statusEmoji(repair.status)
        val hint = statusCustomerHint(repair.status)
        val totalText = if (repair.totalPrice > 0.0) {
            "\n• <b>Total Biaya:</b> ${formatRupiah(repair.totalPrice)}"
        } else if (repair.estimatedCost != null && repair.estimatedCost > 0.0) {
            "\n• <b>Estimasi Biaya:</b> ${formatRupiah(repair.estimatedCost)}"
        } else {
            ""
        }

        val webPortalUrl = OnlineTrackingManager(appCtx).resolveTrackingLink(repair).let {
            it.webPortalUrl ?: it.customUrl
        }
        val webLine = if (!webPortalUrl.isNullOrBlank()) {
            val escUrl = TelegramBotApiClient.escapeHtml(webPortalUrl)
            "\n• <b>Portal Web:</b> <a href=\"$escUrl\">$escUrl</a>"
        } else {
            ""
        }

        return """
            🔔 <b>Update Status Servis — ${TelegramBotApiClient.escapeHtml(shop.name)}</b>

            • <b>Kode Tiket:</b> <code>${TelegramBotApiClient.escapeHtml(repair.serviceId)}</code>
            • <b>Perangkat:</b> ${TelegramBotApiClient.escapeHtml(repair.deviceModel)}
            • <b>Status Terbaru:</b> $emoji <b>${TelegramBotApiClient.escapeHtml(repair.status.label)}</b>
              <i>$hint</i>$totalText$webLine

            Info lebih lanjut hubungi WA/Telp: <b>${TelegramBotApiClient.escapeHtml(shop.phone)}</b>
        """.trimIndent()
    }

    private fun extractRepairLookupQuery(text: String): String? {
        val trimmed = text.trim()
        val lower = trimmed.lowercase(idLocale)
        if (lower.startsWith("cek ")) {
            return trimmed.substringAfter(" ").trim().takeIf { it.isNotEmpty() }
        }
        val srvMatch = Regex("SRV-[A-Za-z0-9-]+", RegexOption.IGNORE_CASE).find(trimmed)
        if (srvMatch != null) return srvMatch.value

        if (trimmed.startsWith("#") && trimmed.drop(1).toIntOrNull() != null) {
            return trimmed
        }

        val onlyDigits = trimmed.replace("+", "").replace("-", "").replace(" ", "")
        if (onlyDigits.length in 9..15 && onlyDigits.all { it.isDigit() } &&
            (onlyDigits.startsWith("08") || onlyDigits.startsWith("628") || onlyDigits.startsWith("8"))
        ) {
            return trimmed
        }
        return null
    }

    private fun cleanEstimateKeyword(text: String): String {
        val stopWords = listOf(
            "estimasi", "biaya", "harga", "ongkos", "tarif", "berapa", "kira-kira", "kira kira",
            "lama pengerjaan", "waktu pengerjaan", "berapa lama", "servis", "service", "perbaikan", "mau tanya", "tanya"
        )
        var cleaned = text.lowercase(idLocale)
        stopWords.forEach { w -> cleaned = cleaned.replace(w, " ") }
        return cleaned.replace(Regex("\\s+"), " ").trim()
    }

    private fun inferTurnaroundByKeyword(kw: String): String {
        return when {
            containsAny(kw, "lcd", "layar", "touchscreen", "baterai", "batre", "battery", "konektor", "cas", "charger", "backdoor", "tempered") ->
                "• Penggantian komponen (LCD / Baterai / Konektor): umumnya <b>1 - 3 jam</b> (bisa ditunggu jika stok ready)."
            containsAny(kw, "software", "flash", "flashing", "bootloop", "lupa pola", "akun", "frp") ->
                "• Penanganan Software / Flashing: umumnya <b>1 - 2 jam</b> tergantung kondisi."
            containsAny(kw, "air", "mati total", "matot", "ic", "mesin", "cpu", "emmc", "short") ->
                "• Servis berat / Mesin / IC / Terkena Air: estimasi <b>1 - 4 hari kerja</b> setelah diagnosa detail."
            else ->
                "• Kerusakan ringan/sparepart ready: <b>1 - 3 jam</b>\n• Kerusakan mesin/IC/diagnosa lanjutan: <b>1 - 4 hari kerja</b>"
        }
    }

    private fun inferGeneralCostGuidance(kw: String): String {
        return when {
            containsAny(kw, "lcd", "layar") ->
                "💡 <i>Kisaran ganti LCD bervariasi tergantung seri HP & kualitas part (Original/OEM/Incell). Silakan sebutkan tipe HP lengkap Anda.</i>"
            containsAny(kw, "baterai", "batre", "battery") ->
                "💡 <i>Kisaran ganti baterai umumnya mulai Rp 120.000 – Rp 350.000+ tergantung tipe HP.</i>"
            containsAny(kw, "air", "mati total", "matot", "ic") ->
                "💡 <i>Untuk HP mati total/kena air diperlukan diagnosa gratis terlebih dahulu sebelum menentukan biaya pastinya.</i>"
            else ->
                "💡 <i>Anda bisa menyebutkan tipe HP dan kerusakan lebih spesifik atau hubungi Admin di WA/Telp toko.</i>"
        }
    }

    private fun defaultEtaByDifficulty(difficulty: String): String {
        return when (difficulty.lowercase(idLocale)) {
            "rendah" -> "1 - 3 jam"
            "tinggi" -> "1 - 3 hari kerja"
            else -> "± 1 hari kerja"
        }
    }

    private fun statusEmoji(status: RepairStatus): String = when (status) {
        RepairStatus.ANTRI -> "🕒"
        RepairStatus.DIAGNOSA -> "🔬"
        RepairStatus.KONFIRMASI -> "💬"
        RepairStatus.DISETUJUI -> "👍"
        RepairStatus.DIKERJAKAN -> "🔧"
        RepairStatus.MENUNGGU_SPAREPART -> "⏳"
        RepairStatus.SELESAI -> "✅"
        RepairStatus.DIAMBIL -> "🎉"
        RepairStatus.DIBATALKAN -> "❌"
        RepairStatus.TIDAK_BISA -> "⚠️"
    }

    private fun statusCustomerHint(status: RepairStatus): String = when (status) {
        RepairStatus.ANTRI -> "Unit sudah diterima dan sedang menunggu giliran pemeriksaan teknisi."
        RepairStatus.DIAGNOSA -> "Teknisi sedang memeriksa kondisi perangkat Anda."
        RepairStatus.KONFIRMASI -> "Hasil diagnosa sudah ada, menunggu persetujuan biaya dari Anda."
        RepairStatus.DISETUJUI -> "Estimasi biaya disetujui, siap masuk tahap pengerjaan."
        RepairStatus.DIKERJAKAN -> "Unit sedang diperbaiki oleh teknisi kami."
        RepairStatus.MENUNGGU_SPAREPART -> "Pengerjaan menunggu ketersediaan sparepart pengganti."
        RepairStatus.SELESAI -> "Servis selesai & sudah lulus uji! Unit siap diambil di toko."
        RepairStatus.DIAMBIL -> "Unit sudah diserahkan kepada pemilik."
        RepairStatus.DIBATALKAN -> "Tiket servis dibatalkan atas permintaan pelanggan."
        RepairStatus.TIDAK_BISA -> "Unit tidak dapat diperbaiki, silakan diambil di toko."
    }

    private fun maskCustomerName(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "Pelanggan"
        return parts.joinToString(" ") { part ->
            if (part.length <= 2) part else part.take(2) + "*".repeat((part.length - 2).coerceAtMost(4))
        }
    }

    private fun formatRupiah(amount: Double): String {
        val format = NumberFormat.getCurrencyInstance(idLocale)
        return format.format(amount).replace("Rp", "Rp ").replace(",00", "")
    }

    private fun containsAny(text: String, vararg phrases: String): Boolean {
        return phrases.any { text.contains(it) }
    }

    private fun buildMainInlineAndReplyHint(): JSONObject {
        val rows = JSONArray().apply {
            put(
                JSONArray().apply {
                    put(JSONObject().apply { put("text", "🔍 Cek Servisan"); put("callback_data", "cmd:cek_prompt") })
                    put(JSONObject().apply { put("text", "💰 Estimasi Biaya"); put("callback_data", "cmd:estimasi") })
                }
            )
            put(
                JSONArray().apply {
                    put(JSONObject().apply { put("text", "🕒 Jam Buka"); put("callback_data", "cmd:jambuka") })
                    put(JSONObject().apply { put("text", "📍 Lokasi & Kontak"); put("callback_data", "cmd:lokasi") })
                }
            )
            put(
                JSONArray().apply {
                    put(JSONObject().apply { put("text", "🛡️ Info Garansi"); put("callback_data", "cmd:garansi") })
                    put(JSONObject().apply { put("text", "❓ Bantuan"); put("callback_data", "cmd:bantuan") })
                }
            )
        }
        return JSONObject().apply { put("inline_keyboard", rows) }
    }

    private fun buildMainReplyKeyboard(): JSONObject {
        val keyboard = JSONArray().apply {
            put(
                JSONArray().apply {
                    put(JSONObject().apply { put("text", "🔍 Cek Status Servis") })
                    put(JSONObject().apply { put("text", "💰 Estimasi Biaya & Waktu") })
                }
            )
            put(
                JSONArray().apply {
                    put(JSONObject().apply { put("text", "🕒 Jam Buka") })
                    put(JSONObject().apply { put("text", "📍 Alamat & Kontak") })
                }
            )
            put(
                JSONArray().apply {
                    put(JSONObject().apply { put("text", "🛡️ Info Garansi") })
                    put(JSONObject().apply { put("text", "❓ Bantuan") })
                }
            )
        }
        return JSONObject().apply {
            put("keyboard", keyboard)
            put("resize_keyboard", true)
            put("is_persistent", true)
        }
    }
}

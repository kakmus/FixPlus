package com.example.data.ai

import android.content.Context
import android.util.Log
import com.example.data.AppRepository
import com.example.data.AuditLog
import com.example.data.NoteReminder
import com.example.util.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AiNoteActionOutcome(
    val cleanReplyText: String,
    val appliedSummaries: List<String>
)

object AiNoteActionParser {
    private const val TAG = "AiNoteActionParser"
    private val ACTION_REGEX = Regex(
        pattern = "\\[NOTE_ACTION\\](.*?)\\[/NOTE_ACTION\\]",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val idLocale = Locale("id", "ID")

    fun buildProtocolInstructions(): String {
        val nowFmt = SimpleDateFormat("yyyy-MM-dd HH:mm (EEEE)", idLocale).format(Date())
        return """
            FITUR AKSI CATATAN & PENGINGAT (TERHUBUNG KE DATABASE & NOTIFIKASI ANDROID):
            Waktu perangkat saat ini: $nowFmt.
            Jika pengguna meminta Anda untuk:
            - mencatat sesuatu / membuat catatan baru / menyimpan to-do
            - membuat pengingat / alarm / jadwal tindak lanjut ("ingatkan saya...", "jadwalkan...", "buatkan pengingat...")
            - menandai selesai suatu catatan/pengingat
            - menghapus catatan/pengingat
            Maka selain menuliskan jawaban yang ramah untuk pengguna, WAJIB sertakan blok perintah JSON di bagian paling akhir jawaban dengan format persis berikut (boleh lebih dari 1 blok jika ada beberapa item):
            [NOTE_ACTION]{"action":"create","title":"Judul singkat","content":"Detail isi catatan","category":"Umum|Servis|Belanja/Stok|Keuangan|Pelanggan","priority":"Rendah|Normal|Tinggi|Mendesak","isReminder":true,"reminderTime":"yyyy-MM-dd HH:mm","isPinned":false,"linkedRef":""}[/NOTE_ACTION]
            Untuk menyelesaikan catatan/pengingat yang sudah ada:
            [NOTE_ACTION]{"action":"complete","id":12,"title":"Judul jika ID tidak disebut"}[/NOTE_ACTION]
            Untuk menghapus catatan/pengingat yang sudah ada:
            [NOTE_ACTION]{"action":"delete","id":12,"title":"Judul jika ID tidak disebut"}[/NOTE_ACTION]
            Catatan penting format:
            - Hitung tanggal/jam relatif ("besok", "2 jam lagi", "sore ini jam 16:00", "senin depan") berdasarkan waktu perangkat saat ini menjadi format "yyyy-MM-dd HH:mm".
            - Jika hanya catatan biasa tanpa waktu pengingat, set "isReminder":false dan "reminderTime":"".
            - JANGAN menulis blok [NOTE_ACTION] bila pengguna hanya bertanya atau membaca data tanpa meminta membuat/mengubah/menghapus catatan.
        """.trimIndent()
    }

    suspend fun processAndExecute(
        rawReply: String,
        repository: AppRepository,
        context: Context,
        createdBy: String = "Asisten AI"
    ): AiNoteActionOutcome = withContext(Dispatchers.IO) {
        val matches = ACTION_REGEX.findAll(rawReply).toList()
        if (matches.isEmpty()) {
            return@withContext AiNoteActionOutcome(
                cleanReplyText = rawReply.trim(),
                appliedSummaries = emptyList()
            )
        }

        val summaries = mutableListOf<String>()
        val existingNotes = repository.allNoteReminders.first().toMutableList()
        val displayDateFmt = SimpleDateFormat("dd MMM HH:mm", idLocale)

        for (match in matches) {
            val rawJson = match.groupValues[1]
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            try {
                val obj = JSONObject(rawJson)
                val action = obj.optString("action", "create").lowercase(Locale.ROOT).trim()

                when (action) {
                    "create", "add" -> {
                        val title = obj.optString("title", "").trim()
                        if (title.isNotBlank()) {
                            val content = obj.optString("content", "").trim()
                            val category = normalizeCategory(obj.optString("category", "Umum"))
                            val priority = normalizePriority(obj.optString("priority", "Normal"))
                            val isPinned = obj.optBoolean("isPinned", false)
                            val linkedRef = obj.optString("linkedRef", "").trim()
                            val reminderTimeStr = obj.optString("reminderTime", "").trim()
                            val parsedTime = parseReminderTime(reminderTimeStr)
                            val isReminder = obj.optBoolean("isReminder", parsedTime != null) || parsedTime != null
                            val finalReminderAt = if (isReminder) parsedTime else null
                            val now = System.currentTimeMillis()

                            val newNote = NoteReminder(
                                title = title,
                                content = content,
                                category = category,
                                priority = priority,
                                isPinned = isPinned,
                                isReminder = isReminder && finalReminderAt != null,
                                reminderAt = finalReminderAt,
                                isCompleted = false,
                                completedAt = null,
                                linkedEntityRef = linkedRef,
                                createdBy = createdBy,
                                createdAt = now,
                                updatedAt = now
                            )
                            val insertedId = repository.insertNoteReminder(newNote).toInt()
                            val savedNote = newNote.copy(id = insertedId)
                            com.example.data.sync.FirestoreSyncManager.getInstance(context).pushNoteReminder(savedNote)
                            existingNotes.add(savedNote)

                            if (savedNote.isReminder && savedNote.reminderAt != null) {
                                ReminderScheduler.schedule(context, savedNote)
                                summaries.add("Pengingat dibuat: \"$title\" (${displayDateFmt.format(Date(savedNote.reminderAt))})")
                            } else {
                                summaries.add("Catatan disimpan: \"$title\" [$category]")
                            }

                            repository.insertAuditLog(
                                AuditLog(
                                    action = "AI_NOTE_CREATE",
                                    details = "AI membuat ${if (savedNote.isReminder) "pengingat" else "catatan"}: $title",
                                    performedBy = createdBy
                                )
                            )
                        }
                    }

                    "complete", "done" -> {
                        val target = findTargetNote(obj, existingNotes)
                        if (target != null) {
                            val now = System.currentTimeMillis()
                            repository.markNoteReminderCompleted(
                                id = target.id,
                                completed = true,
                                completedAt = now,
                                updatedAt = now
                            )
                            com.example.data.sync.FirestoreSyncManager.getInstance(context).pushNoteReminder(
                                target.copy(isCompleted = true, completedAt = now, updatedAt = now)
                            )
                            ReminderScheduler.cancel(context, target.id)
                            summaries.add("Ditandai selesai: \"${target.title}\"")
                            repository.insertAuditLog(
                                AuditLog(
                                    action = "AI_NOTE_COMPLETE",
                                    details = "AI menandai selesai catatan #${target.id}: ${target.title}",
                                    performedBy = createdBy
                                )
                            )
                        }
                    }

                    "delete", "remove" -> {
                        val target = findTargetNote(obj, existingNotes)
                        if (target != null) {
                            repository.deleteNoteReminder(target)
                            com.example.data.sync.FirestoreSyncManager.getInstance(context).deleteNoteFromCloud(target)
                            ReminderScheduler.cancel(context, target.id)
                            existingNotes.removeAll { it.id == target.id }
                            summaries.add("Catatan dihapus: \"${target.title}\"")
                            repository.insertAuditLog(
                                AuditLog(
                                    action = "AI_NOTE_DELETE",
                                    details = "AI menghapus catatan #${target.id}: ${target.title}",
                                    performedBy = createdBy
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse AI note action block: $rawJson", e)
            }
        }

        val cleanText = rawReply.replace(ACTION_REGEX, "").trim()
        AiNoteActionOutcome(
            cleanReplyText = cleanText,
            appliedSummaries = summaries
        )
    }

    private fun findTargetNote(obj: JSONObject, existingNotes: List<NoteReminder>): NoteReminder? {
        val targetId = obj.optInt("id", -1)
        if (targetId > 0) {
            existingNotes.find { it.id == targetId }?.let { return it }
        }
        val titleQuery = obj.optString("title", "").trim()
        if (titleQuery.isNotBlank()) {
            return existingNotes.find { it.title.equals(titleQuery, ignoreCase = true) }
                ?: existingNotes.find { it.title.contains(titleQuery, ignoreCase = true) }
        }
        return null
    }

    private fun normalizeCategory(raw: String): String {
        return when {
            raw.contains("servis", ignoreCase = true) -> "Servis"
            raw.contains("belanja", ignoreCase = true) || raw.contains("stok", ignoreCase = true) -> "Belanja/Stok"
            raw.contains("uang", ignoreCase = true) || raw.contains("kasir", ignoreCase = true) || raw.contains("piutang", ignoreCase = true) -> "Keuangan"
            raw.contains("pelanggan", ignoreCase = true) || raw.contains("customer", ignoreCase = true) -> "Pelanggan"
            else -> "Umum"
        }
    }

    private fun normalizePriority(raw: String): String {
        return when {
            raw.contains("mendesak", ignoreCase = true) || raw.contains("urgent", ignoreCase = true) -> "Mendesak"
            raw.contains("tinggi", ignoreCase = true) || raw.contains("high", ignoreCase = true) -> "Tinggi"
            raw.contains("rendah", ignoreCase = true) || raw.contains("low", ignoreCase = true) -> "Rendah"
            else -> "Normal"
        }
    }

    private fun parseReminderTime(raw: String): Long? {
        if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return null
        val patterns = listOf(
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "dd/MM/yyyy HH:mm",
            "dd-MM-yyyy HH:mm"
        )
        for (pattern in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, idLocale).apply { isLenient = false }
                val date = fmt.parse(raw.trim())
                if (date != null) return date.time
            } catch (_: Exception) {
            }
        }
        return null
    }
}

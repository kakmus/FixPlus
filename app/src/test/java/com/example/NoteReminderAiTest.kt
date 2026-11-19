package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.RoomAppRepository
import com.example.data.ai.AiNoteActionParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoteReminderAiTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: RoomAppRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomAppRepository(db.appDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `ai parser creates completes and deletes notes cleanly`() = runBlocking {
        val rawCreate = """
            Baik, pengingat sudah saya jadwalkan untuk besok pagi!
            [NOTE_ACTION]{"action":"create","title":"Tagih bon Pak Budi","content":"Servis iPhone 11 sisa 250rb","category":"Keuangan","priority":"Tinggi","isReminder":true,"reminderTime":"2026-11-20 09:00","isPinned":true,"linkedRef":"SRV-101"}[/NOTE_ACTION]
        """.trimIndent()

        val createOutcome = AiNoteActionParser.processAndExecute(
            rawReply = rawCreate,
            repository = repository,
            context = context,
            createdBy = "AI (Groq)"
        )

        assertFalse(createOutcome.cleanReplyText.contains("NOTE_ACTION"))
        assertEquals(1, createOutcome.appliedSummaries.size)

        val savedList = repository.allNoteReminders.first()
        assertEquals(1, savedList.size)
        val saved = savedList.first()
        assertEquals("Tagih bon Pak Budi", saved.title)
        assertEquals("Keuangan", saved.category)
        assertEquals("Tinggi", saved.priority)
        assertTrue(saved.isPinned)
        assertTrue(saved.isReminder)
        assertNotNull(saved.reminderAt)
        assertFalse(saved.isCompleted)

        val rawComplete = """
            Oke, saya tandai selesai.
            [NOTE_ACTION]{"action":"complete","id":${saved.id}}[/NOTE_ACTION]
        """.trimIndent()

        val completeOutcome = AiNoteActionParser.processAndExecute(
            rawReply = rawComplete,
            repository = repository,
            context = context,
            createdBy = "AI (Groq)"
        )
        assertEquals(1, completeOutcome.appliedSummaries.size)
        val afterComplete = repository.getNoteReminderById(saved.id)
        assertNotNull(afterComplete)
        assertTrue(afterComplete!!.isCompleted)

        val rawDelete = """
            Catatan sudah dihapus.
            [NOTE_ACTION]{"action":"delete","id":${saved.id}}[/NOTE_ACTION]
        """.trimIndent()
        AiNoteActionParser.processAndExecute(
            rawReply = rawDelete,
            repository = repository,
            context = context,
            createdBy = "AI (Groq)"
        )
        assertTrue(repository.allNoteReminders.first().isEmpty())
    }
}

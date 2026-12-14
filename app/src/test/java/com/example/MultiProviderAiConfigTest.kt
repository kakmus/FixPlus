package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiVendor
import com.example.data.ai.DetectedAiModel
import com.example.data.ai.ProviderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiProviderAiConfigTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ai_assistant_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `infers vendor accurately from API key prefix`() {
        assertEquals(AiVendor.GROQ, AiVendor.inferFromApiKey("gsk_1234567890abcdef"))
        assertEquals(AiVendor.GEMINI_API, AiVendor.inferFromApiKey("AIzaSyDummyKey12345"))
        assertEquals(AiVendor.ANTHROPIC, AiVendor.inferFromApiKey("sk-ant-api03-abcdef"))
        assertEquals(AiVendor.OPENROUTER, AiVendor.inferFromApiKey("sk-or-v1-abcdef"))
        assertEquals(AiVendor.OPENAI, AiVendor.inferFromApiKey("sk-proj-abcdef"))
        assertNull(AiVendor.inferFromApiKey("custom-token-without-prefix"))
    }

    @Test
    fun `persists multiple provider configs and builds available models list`() {
        val openaiModels = listOf(
            DetectedAiModel(AiVendor.OPENAI, "gpt-4.1-mini", "GPT-4.1 Mini", 1047576),
            DetectedAiModel(AiVendor.OPENAI, "gpt-4o", "GPT-4o", 128000)
        )
        val geminiModels = listOf(
            DetectedAiModel(AiVendor.GEMINI_API, "gemini-2.5-flash", "Gemini 2.5 Flash", 1048576)
        )

        AiProviderConfigStore.saveVendorConfig(
            context,
            ProviderConfig(
                vendor = AiVendor.OPENAI,
                customApiKey = "sk-proj-test123",
                detectedModels = openaiModels,
                lastDetectedAt = 123456789L
            )
        )
        AiProviderConfigStore.saveVendorConfig(
            context,
            ProviderConfig(
                vendor = AiVendor.GEMINI_API,
                customApiKey = "AIzaSyTest123",
                detectedModels = geminiModels,
                lastDetectedAt = 123456790L
            )
        )
        AiProviderConfigStore.saveActiveSelection(context, AiVendor.OPENAI, "gpt-4.1-mini")

        val loaded = AiProviderConfigStore.loadAllConfigs(context)
        assertEquals("sk-proj-test123", loaded[AiVendor.OPENAI]?.customApiKey)
        assertEquals(2, loaded[AiVendor.OPENAI]?.detectedModels?.size)
        assertEquals("AIzaSyTest123", loaded[AiVendor.GEMINI_API]?.customApiKey)

        val available = AiProviderConfigStore.buildAvailableModels(loaded)
        assertTrue(available.any { it.vendor == AiVendor.FIREBASE_GEMINI && it.modelId == "gemini-3.8-flash" })
        assertTrue(available.any { it.vendor == AiVendor.OPENAI && it.modelId == "gpt-4.1-mini" })
        assertTrue(available.any { it.vendor == AiVendor.GEMINI_API && it.modelId == "gemini-2.5-flash" })

        val active = AiProviderConfigStore.loadActiveSelection(context)
        assertEquals(AiVendor.OPENAI, active.first)
        assertEquals("gpt-4.1-mini", active.second)
    }

    @Test
    fun `migrates legacy selected provider preference smoothly`() {
        val prefs = context.getSharedPreferences("ai_assistant_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("selected_ai_provider", "GEMINI")
            .commit()

        val active = AiProviderConfigStore.loadActiveSelection(context)
        assertEquals(AiVendor.FIREBASE_GEMINI, active.first)
        assertEquals("gemini-3.8-flash", active.second)
        assertEquals(false, prefs.contains("selected_ai_provider"))
    }

    @Test
    fun `prunes stale closed repair telegram chat subscriptions while keeping active ones`() {
        val tgPrefs = context.getSharedPreferences("telegram_bot_prefs", Context.MODE_PRIVATE)
        tgPrefs.edit().clear().commit()

        // Active repair subscription
        com.example.data.telegram.TelegramBotPreferences.subscribeChatToRepair(
            context = context,
            chatId = 1001L,
            repairId = 10,
            customerPhone = "081234567890"
        )
        // Closed repair subscription (id = 20)
        com.example.data.telegram.TelegramBotPreferences.subscribeChatToRepair(
            context = context,
            chatId = 2002L,
            repairId = 20,
            customerPhone = "089988776655"
        )

        val removed = com.example.data.telegram.TelegramBotPreferences.pruneStaleSubscriptions(
            context = context,
            activeRepairIds = setOf(10),
            activeCustomerPhones = setOf("081234567890"),
            removeAllClosedImmediately = true
        )

        assertEquals(1, removed)
        assertEquals(
            listOf(1001L),
            com.example.data.telegram.TelegramBotPreferences.findSubscribedChatIds(context, 10, "081234567890")
        )
        assertTrue(
            com.example.data.telegram.TelegramBotPreferences.findSubscribedChatIds(context, 20, "").isEmpty()
        )
    }
}

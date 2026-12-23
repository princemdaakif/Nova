package com.nova.aakif

import com.nova.aakif.data.local.AppAlias
import com.nova.aakif.data.local.NovaLocalToolsProcessor
import com.nova.aakif.data.local.VoiceRoutine
import com.nova.aakif.voice.MixedLanguagePlanner
import com.nova.aakif.voice.NovaIntent
import com.nova.aakif.voice.SensitiveNotificationFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextLevelFeaturesTest {

    @Test
    fun sensitiveNotificationFilterBlocksOtpBankingAndPayments() {
        assertTrue(SensitiveNotificationFilter.isSensitive("com.phonepe.app", "Payment", "Paid Rs 500"))
        assertTrue(SensitiveNotificationFilter.isSensitive("com.google.android.apps.nbu.paisa.user", "GPay", "Received"))
        assertTrue(SensitiveNotificationFilter.isSensitive("com.example.bankapp", "Alert", "Your account balance is 5000"))
        assertTrue(SensitiveNotificationFilter.isSensitive("com.android.mms", "VK-HDFCBK", "Your OTP is 482910"))
        assertTrue(SensitiveNotificationFilter.isSensitive("com.whatsapp", "Bank", "Verification code: 123456"))
        assertTrue(SensitiveNotificationFilter.isSensitive("com.android.mms", "Alert", "UPI PIN reset requested"))
        assertTrue(SensitiveNotificationFilter.isSensitive("com.authy.authy", "Authy", "Code"))

        assertFalse(SensitiveNotificationFilter.isSensitive("com.whatsapp", "Abba", "Ghar kab aaoge?"))
        assertFalse(SensitiveNotificationFilter.isSensitive("com.instagram.android", "Sara", "Sent a reel"))
    }

    @Test
    fun localToolsProcessorHandlesRoutinesAliasesRemindersAndCorrections() {
        val routines = listOf(
            VoiceRoutine("1", "morning mode", "brightness 70%, wifi on, open WhatsApp")
        )
        assertEquals("1", NovaLocalToolsProcessor.matchRoutine("morning mode", routines)?.id)
        assertEquals("1", NovaLocalToolsProcessor.matchRoutine("run morning mode", routines)?.id)
        assertEquals("1", NovaLocalToolsProcessor.matchRoutine("morning mode chalao!", routines)?.id)
        assertNull(NovaLocalToolsProcessor.matchRoutine("night mode", routines))

        val aliases = listOf(
            AppAlias("insta", "Instagram"),
            AppAlias("video app", "YouTube")
        )
        assertEquals("Instagram", NovaLocalToolsProcessor.resolveAppAlias("Insta", aliases)?.appName)
        assertEquals("YouTube", NovaLocalToolsProcessor.resolveAppAlias("video app", aliases)?.appName)
        assertNull(NovaLocalToolsProcessor.resolveAppAlias("maps", aliases))

        val now = 1_700_000_000_000L
        assertEquals(now + 10 * 60_000L, NovaLocalToolsProcessor.parseRelativeReminderMs("remind me in 10 minutes drink water", now))
        assertEquals(now + 2 * 3600_000L, NovaLocalToolsProcessor.parseRelativeReminderMs("2 hours baad call Abba", now))
        assertEquals(now + 30_000L, NovaLocalToolsProcessor.parseRelativeReminderMs("in 30 seconds check tea", now))
        assertNull(NovaLocalToolsProcessor.parseRelativeReminderMs("remind me later", now))

        val pair = NovaLocalToolsProcessor.extractCorrectionPair("wats up kholo", "WhatsApp kholo")
        assertNotNull(pair)
        assertEquals("wats up", pair?.heard)
        assertEquals("WhatsApp", pair?.corrected)

        assertNull(NovaLocalToolsProcessor.extractCorrectionPair("WhatsApp kholo", "whatsapp kholo"))
    }

    @Test
    fun mixedLanguagePlannerParsesNotificationsNotesAndReminders() {
        val readAll = MixedLanguagePlanner.plan("read notifications")
        assertEquals(1, readAll.size)
        assertTrue(readAll.first().intent is NovaIntent.ReadNotifications)
        assertNull((readAll.first().intent as NovaIntent.ReadNotifications).appQuery)

        val readWa = MixedLanguagePlanner.plan("WhatsApp notifications")
        assertEquals(1, readWa.size)
        val waIntent = readWa.first().intent as? NovaIntent.ReadNotifications
        assertNotNull(waIntent)
        assertTrue(waIntent?.appQuery?.contains("whatsapp", ignoreCase = true) == true)

        val saveNote = MixedLanguagePlanner.plan("note likho buy milk")
        assertEquals(1, saveNote.size)
        val saveIntent = saveNote.first().intent as? NovaIntent.SaveNote
        assertNotNull(saveIntent)
        assertEquals("buy milk", saveIntent?.text?.lowercase())

        val readNotes = MixedLanguagePlanner.plan("read my notes")
        assertEquals(1, readNotes.size)
        assertTrue(readNotes.first().intent is NovaIntent.ReadNotes)

        val reminder = MixedLanguagePlanner.plan("remind me in 10 minutes drink water")
        assertEquals(1, reminder.size)
        val remIntent = reminder.first().intent as? NovaIntent.CreateReminder
        assertNotNull(remIntent)
        assertTrue(remIntent?.text?.contains("drink water", ignoreCase = true) == true)
    }
}

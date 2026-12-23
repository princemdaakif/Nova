package com.nova.aakif

import com.nova.aakif.voice.ContinuousSessionHelper
import com.nova.aakif.voice.MixedLanguagePlanner
import com.nova.aakif.voice.NovaIntent
import com.nova.aakif.voice.PlannerContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousSessionTest {

    @Test
    fun singleSentenceWakeAndCommandWithoutBeep() {
        val (matched1, cmd1) = ContinuousSessionHelper.extractWakeAndCommand("Nova, WhatsApp kholo", "Hey Nova")
        assertTrue(matched1)
        assertEquals("WhatsApp kholo", cmd1)

        val (matched2, cmd2) = ContinuousSessionHelper.extractWakeAndCommand("Hey Nova open YouTube", "Hey Nova")
        assertTrue(matched2)
        assertEquals("open YouTube", cmd2)

        val (matched3, cmd3) = ContinuousSessionHelper.extractWakeAndCommand("Hey Nova", "Hey Nova")
        assertTrue(matched3)
        assertEquals("", cmd3)

        val (matched4, cmd4) = ContinuousSessionHelper.extractWakeAndCommand("Abba ka chat kholo", "Hey Nova")
        assertFalse(matched4)
        assertEquals("Abba ka chat kholo", cmd4)
    }

    @Test
    fun continuousConversationFlowWithoutRepeatingNova() {
        val ctx = PlannerContext(wakePhrase = "Hey Nova")

        val step1 = MixedLanguagePlanner.plan("Nova, WhatsApp kholo", context = ctx)
        assertEquals(listOf(NovaIntent.OpenApp("WhatsApp")), step1.map { it.intent })
        assertTrue(ContinuousSessionHelper.shouldKeepSessionOpenAfter(step1.first().intent))

        val step2 = MixedLanguagePlanner.plan("Abba ka chat kholo", context = ctx.copy(lastAppName = "WhatsApp"))
        assertEquals(listOf(NovaIntent.OpenChatByName("Abba")), step2.map { it.intent })
        assertTrue(ContinuousSessionHelper.shouldKeepSessionOpenAfter(step2.first().intent))

        val step3 = MixedLanguagePlanner.plan("neeche scroll karo", context = ctx.copy(lastAppName = "WhatsApp", lastContactName = "Abba"))
        assertEquals(listOf(NovaIntent.ScrollDown), step3.map { it.intent })
        assertTrue(ContinuousSessionHelper.shouldKeepSessionOpenAfter(step3.first().intent))

        val step4 = MixedLanguagePlanner.plan("likho main aa raha hoon", context = ctx.copy(lastAppName = "WhatsApp", lastContactName = "Abba"))
        assertEquals(listOf(NovaIntent.TypeText("main aa raha hoon")), step4.map { it.intent })
        assertTrue(ContinuousSessionHelper.shouldKeepSessionOpenAfter(step4.first().intent))

        assertTrue(ContinuousSessionHelper.isBareSendCommand("bhej do"))
        assertTrue(ContinuousSessionHelper.isBareSendCommand("bhej dal"))
        assertTrue(ContinuousSessionHelper.isBareSendCommand("send it"))
        assertFalse(ContinuousSessionHelper.isBareSendCommand("Abba ko hello bhej do"))
    }

    @Test
    fun sessionEndPhrasesDetected() {
        assertTrue(ContinuousSessionHelper.isSessionEndPhrase("bas"))
        assertTrue(ContinuousSessionHelper.isSessionEndPhrase("stop"))
        assertTrue(ContinuousSessionHelper.isSessionEndPhrase("band karo"))
        assertTrue(ContinuousSessionHelper.isSessionEndPhrase("बस"))
        assertTrue(ContinuousSessionHelper.isSessionEndPhrase("بند کرو"))
        assertFalse(ContinuousSessionHelper.isSessionEndPhrase("WhatsApp kholo"))
        assertFalse(ContinuousSessionHelper.isSessionEndPhrase("likho bas ab aa raha hoon"))
    }

    @Test
    fun callAudioModesPauseListening() {
        assertFalse(ContinuousSessionHelper.isCallAudioMode(0)) // MODE_NORMAL
        assertTrue(ContinuousSessionHelper.isCallAudioMode(1))  // MODE_RINGTONE
        assertTrue(ContinuousSessionHelper.isCallAudioMode(2))  // MODE_IN_CALL
        assertTrue(ContinuousSessionHelper.isCallAudioMode(3))  // MODE_IN_COMMUNICATION
    }

    @Test
    fun findWakeInUtteranceMatchesMidSentenceAndVariants() {
        val regexes = ContinuousSessionHelper.buildWakeRegexes("Hey Nova")

        val (m1, cmd1) = ContinuousSessionHelper.findWakeInUtterance("uh hey nova open whatsapp", "Hey Nova", regexes)
        assertTrue(m1)
        assertEquals("open whatsapp", cmd1)

        val (m2, cmd2) = ContinuousSessionHelper.findWakeInUtterance("nova", "Hey Nova", regexes)
        assertTrue(m2)
        assertEquals("", cmd2)

        val (m3, cmd3) = ContinuousSessionHelper.findWakeInUtterance("hey noah whatsapp kholo", "Hey Nova", regexes)
        assertTrue(m3)
        assertEquals("whatsapp kholo", cmd3)

        val (m4, cmd4) = ContinuousSessionHelper.findWakeInUtterance("okay nova, scroll down", "Hey Nova", regexes)
        assertTrue(m4)
        assertEquals("scroll down", cmd4)

        val (m5, _) = ContinuousSessionHelper.findWakeInUtterance("this innovation is cool", "Hey Nova", regexes)
        assertFalse(m5)

        val (m6, cmd6) = ContinuousSessionHelper.findWakeInUtterance("nover open camera", "Hey Nova", regexes)
        assertTrue(m6)
        assertEquals("open camera", cmd6)

        val (m7, cmd7) = ContinuousSessionHelper.findWakeInUtterance("nora whatsapp kholo", "Hey Nova", regexes)
        assertTrue(m7)
        assertEquals("whatsapp kholo", cmd7)

        val (m8, _) = ContinuousSessionHelper.findWakeInUtterance("hey nora", "Hey Nova", regexes)
        assertTrue(m8)

        val (m9, cmd9) = ContinuousSessionHelper.findWakeInUtterance("ok noah scroll down", "Hey Nova", regexes)
        assertTrue(m9)
        assertEquals("scroll down", cmd9)
    }
}

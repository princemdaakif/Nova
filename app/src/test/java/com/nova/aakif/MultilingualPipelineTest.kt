package com.nova.aakif

import com.nova.aakif.actions.RingerTarget
import com.nova.aakif.actions.SettingToggleTarget
import com.nova.aakif.data.local.NicknameMapping
import com.nova.aakif.data.local.UserDictionaryData
import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.voice.CommandParser
import com.nova.aakif.voice.MixedLanguagePlanner
import com.nova.aakif.voice.MultilingualScriptHelper
import com.nova.aakif.voice.NovaIntent
import com.nova.aakif.voice.PlannerContext
import com.nova.aakif.voice.TransliterationMatcher
import com.nova.aakif.voice.UtteranceCleaner
import com.nova.aakif.voice.VolumeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MultilingualPipelineTest {

    @Test
    fun normalizesUrduDiacriticsDigitsAndPunctuation() {
        val raw = "  واٹس ایپ، کھول دو۔  ۵۰٪  \u200Cكريم\u064E ي\u0650 \u0640  "
        val norm = MultilingualScriptHelper.normalizeText(raw)
        assertTrue(norm.contains("واٹس ایپ, کھول دو."))
        assertTrue(norm.contains("50"))
        assertTrue(norm.contains("کریم"))
        assertFalse(norm.contains("\u200C"))
        assertFalse(norm.contains("\u0640"))

        val devDigits = MultilingualScriptHelper.normalizeText("ब्राइटनेस ७५%")
        assertEquals("ब्राइटनेस 75%", devDigits)
    }

    @Test
    fun detectsMixedScriptsAndPreferredTtsLocale() {
        val mixed = MultilingualScriptHelper.detectScript("WhatsApp کھولو aur Abba ka پیام पढ़ो")
        assertTrue(mixed.isCodeSwitched)
        assertTrue(mixed.latinCount > 0)
        assertTrue(mixed.persoArabicCount > 0)
        assertTrue(mixed.devanagariCount > 0)

        val urduOnly = MultilingualScriptHelper.detectScript("واٹس ایپ کھولو")
        assertEquals("ur-IN", urduOnly.preferredTtsLocaleTag)

        val hindiOnly = MultilingualScriptHelper.detectScript("व्हाट्सएप खोलो")
        assertEquals("hi-IN", hindiOnly.preferredTtsLocaleTag)

        val roman = MultilingualScriptHelper.detectScript("WhatsApp kholko Abba ku call karo")
        assertEquals("en-IN", roman.preferredTtsLocaleTag)
    }

    @Test
    fun detectsWhisperBlankAndHallucinationJunk() {
        assertTrue(MultilingualScriptHelper.isLikelyBlankOrJunk(""))
        assertTrue(MultilingualScriptHelper.isLikelyBlankOrJunk("..."))
        assertTrue(MultilingualScriptHelper.isLikelyBlankOrJunk("[BLANK_AUDIO]"))
        assertTrue(MultilingualScriptHelper.isLikelyBlankOrJunk("(music)"))
        assertTrue(MultilingualScriptHelper.isLikelyBlankOrJunk("aaaaaaa"))
        assertFalse(MultilingualScriptHelper.isLikelyBlankOrJunk("WhatsApp kholo"))
        assertFalse(MultilingualScriptHelper.isLikelyBlankOrJunk("ہاں"))
    }

    @Test
    fun detectsRomanizedIndicAndDakhniForAutoPromotion() {
        assertTrue(MultilingualScriptHelper.looksLikeIndicOrDakhniRoman("WhatsApp kholo"))
        assertTrue(MultilingualScriptHelper.looksLikeIndicOrDakhniRoman("Abba ku call karo"))
        assertTrue(MultilingualScriptHelper.looksLikeIndicOrDakhniRoman("YouTube kholke naat lagao"))
        assertFalse(MultilingualScriptHelper.looksLikeIndicOrDakhniRoman("Open YouTube and search music"))
    }

    @Test
    fun mergesEnglishHindiAndUrduConfigsWithoutDroppingKeywords() {
        val en = CommandConfig(
            "en", "English", "English",
            mapOf("open_app" to listOf("open"), "confirm_yes" to listOf("yes")),
            listOf("um"),
            listOf("no wait")
        )
        val hi = CommandConfig(
            "hi", "Hindi", "हिन्दी",
            mapOf("open_app" to listOf("खोलो", "open"), "confirm_yes" to listOf("हाँ")),
            listOf("अं"),
            listOf("नहीं रुको")
        )
        val ur = CommandConfig(
            "ur", "Urdu", "اردو",
            mapOf("open_app" to listOf("کھولو"), "confirm_yes" to listOf("ہاں")),
            listOf("ام"),
            listOf("نہیں رکو")
        )
        val merged = CommandConfig.merge("mixed", "Mixed", "Mixed", listOf(en, hi, ur))
        assertEquals(listOf("open", "खोलो", "کھولو"), merged.keywordsFor("open_app"))
        assertEquals(listOf("yes", "हाँ", "ہاں"), merged.keywordsFor("confirm_yes"))
        assertTrue(merged.fillers.containsAll(listOf("um", "अं", "ام")))
        assertTrue(merged.correctionTriggers.containsAll(listOf("no wait", "नहीं रुको", "نہیں رکو")))
    }

    @Test
    fun utteranceCleanerPreservesDictatedPayloadFillers() {
        val cleaned = UtteranceCleaner.clean("um acha WhatsApp kholko Abba ko reply mein acha main um aa raha hoon")
        assertFalse("Leading filler should be stripped: $cleaned", cleaned.startsWith("um"))
        assertFalse("Leading discourse filler should be stripped: $cleaned", cleaned.startsWith("acha"))
        assertTrue("Word inside reply payload must be preserved: $cleaned", cleaned.contains("reply mein acha main aa raha hoon"))
    }

    @Test
    fun singlePromptWithFourWayCodeSwitchingAndConnectorsInPayload() {
        val dict = UserDictionaryData(
            nicknames = listOf(NicknameMapping("Abba", "Mohammed Saleem"))
        )
        val utterance =
            "واٹس ایپ کھولو aur Abba ka message padho aur uska reply mein chai aur biscuit bhej dal"
        val steps = MixedLanguagePlanner.plan(utterance, dictionary = dict)

        assertEquals("Expected 4 steps, got: $steps", 4, steps.size)
        assertEquals(NovaIntent.OpenApp("WhatsApp"), steps[0].intent)
        assertEquals(NovaIntent.OpenChatByName("Mohammed Saleem"), steps[1].intent)
        assertEquals(NovaIntent.ReadLatestMessage("Mohammed Saleem"), steps[2].intent)
        assertEquals(NovaIntent.DraftReply("chai aur biscuit", "Mohammed Saleem"), steps[3].intent)
    }

    @Test
    fun dakhniKuPostpositionAndPronounResolution() {
        val callSteps = MixedLanguagePlanner.plan("Abba ku call karo")
        assertEquals(1, callSteps.size)
        assertEquals(NovaIntent.CallContact("Abba"), callSteps[0].intent)

        val ctx = PlannerContext(lastAppName = "WhatsApp", lastContactName = "Ammi")
        val replySteps = MixedLanguagePlanner.plan("usku reply mein ok bhejdo", context = ctx)
        assertEquals(1, replySteps.size)
        assertEquals(NovaIntent.DraftReply("ok", "Ammi"), replySteps[0].intent)

        val urduOpen = MixedLanguagePlanner.plan("یوٹیوب کھول دو")
        assertEquals(1, urduOpen.size)
        assertEquals(NovaIntent.OpenApp("YouTube"), urduOpen[0].intent)

        val hindiOpen = MixedLanguagePlanner.plan("व्हाट्सएप खोल दो")
        assertEquals(1, hindiOpen.size)
        assertEquals(NovaIntent.OpenApp("WhatsApp"), hindiOpen[0].intent)
    }

    @Test
    fun urduAndHindiSystemSettingsAndNumbers() {
        val wifiOff = CommandParser.parse("وائی فائی بند کرو", null, null)
        assertEquals(NovaIntent.ToggleSystemSetting(SettingToggleTarget.WIFI, false), wifiOff)

        val brightUr = CommandParser.parse("روشنی ۵۰", null, null)
        assertEquals(NovaIntent.SetBrightnessPercent(50), brightUr)

        val volDown = CommandParser.parse("آواز کم کرو", null, null)
        assertEquals(NovaIntent.AdjustVolume(VolumeDirection.DOWN), volDown)

        val silentUr = CommandParser.parse("فون خاموش کرو", null, null)
        assertEquals(NovaIntent.SetRingerMode(RingerTarget.SILENT), silentUr)

        assertEquals(7, CommandParser.extractNumber("سات"))
        assertEquals(3, CommandParser.extractNumber("teen"))
        assertEquals(5, CommandParser.extractNumber("५"))
        assertEquals(2, CommandParser.extractNumber("do"))
        assertEquals(null, CommandParser.extractNumber("bhej do"))
    }

    @Test
    fun crossScriptAppAliasAndTransliterationMatching() {
        assertTrue(TransliterationMatcher.scoreMatch("واٹس ایپ", "WhatsApp") >= 0.95)
        assertTrue(TransliterationMatcher.scoreMatch("व्हाट्सएप", "WhatsApp") >= 0.95)
        assertTrue(TransliterationMatcher.scoreMatch("یوٹیوب", "YouTube") >= 0.95)
        assertTrue(TransliterationMatcher.scoreMatch("راہل", "Rahul") >= 0.80)
    }
}

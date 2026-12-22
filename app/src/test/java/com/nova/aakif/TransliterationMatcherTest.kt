package com.nova.aakif

import com.nova.aakif.voice.TransliterationMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransliterationMatcherTest {

    @Test
    fun `transliterates Devanagari app and contact names to match English labels`() {
        val apps = listOf("WhatsApp", "YouTube", "Settings", "Calculator")
        val matches = TransliterationMatcher.findBestMatches("व्हाट्सएप", apps, { it })
        assertTrue(matches.isNotEmpty())
        assertEquals("WhatsApp", matches.first().first)
    }

    @Test
    fun `matches spoken Hindi contact name against English contact`() {
        val contacts = listOf("Rahul Sharma", "Priya Verma", "Amitabh")
        val matches = TransliterationMatcher.findBestMatches("राहुल", contacts, { it })
        assertTrue(matches.isNotEmpty())
        assertEquals("Rahul Sharma", matches.first().first)
    }

    @Test
    fun `matches English query against Devanagari contact name`() {
        val contacts = listOf("राहुल", "प्रिया", "अम्मा")
        val matches = TransliterationMatcher.findBestMatches("Priya", contacts, { it })
        assertTrue(matches.isNotEmpty())
        assertEquals("प्रिया", matches.first().first)
    }
}

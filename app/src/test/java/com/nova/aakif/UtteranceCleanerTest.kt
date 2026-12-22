package com.nova.aakif

import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.voice.UtteranceCleaner
import org.junit.Assert.assertEquals
import org.junit.Test

class UtteranceCleanerTest {

    private val enConfig = CommandConfig(
        languageCode = "en",
        languageName = "English",
        nativeName = "English",
        commands = emptyMap(),
        fillers = listOf("uh", "um", "er", "like", "you know"),
        correctionTriggers = listOf("no wait", "actually", "sorry i meant", "i mean")
    )

    private val hiConfig = CommandConfig(
        languageCode = "hi",
        languageName = "Hindi",
        nativeName = "हिन्दी",
        commands = emptyMap(),
        fillers = listOf("उह", "अम", "मतलब"),
        correctionTriggers = listOf("नहीं रुको", "मेरा मतलब", "सॉरी")
    )

    @Test
    fun `removes English filler sounds and handles self-correction`() {
        val raw = "uh open whatsapp no wait um open telegram"
        val cleaned = UtteranceCleaner.clean(raw, enConfig)
        assertEquals("open telegram", cleaned)
    }

    @Test
    fun `handles partial trailing target correction`() {
        val raw = "call Rahul actually Priya"
        val cleaned = UtteranceCleaner.clean(raw, enConfig)
        assertEquals("call Priya", cleaned)
    }

    @Test
    fun `removes Hindi filler sounds and handles Hindi self-correction`() {
        val raw = "उह व्हाट्सएप खोलो नहीं रुको टेलीग्राम खोलो"
        val cleaned = UtteranceCleaner.clean(raw, hiConfig)
        assertEquals("टेलीग्राम खोलो", cleaned)
    }
}

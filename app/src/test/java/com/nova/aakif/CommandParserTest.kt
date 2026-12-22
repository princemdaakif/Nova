package com.nova.aakif

import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.voice.CommandParser
import com.nova.aakif.voice.NovaIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {

    private val enConfig = CommandConfig(
        languageCode = "en",
        languageName = "English",
        nativeName = "English",
        commands = mapOf(
            "open_app" to listOf("open", "launch"),
            "tap" to listOf("tap", "click"),
            "show_numbers" to listOf("show numbers"),
            "whatsapp" to listOf("whatsapp", "send whatsapp to"),
            "confirm_yes" to listOf("yes", "confirm"),
            "confirm_no" to listOf("no", "cancel")
        ),
        fillers = emptyList(),
        correctionTriggers = emptyList()
    )

    private val hiConfig = CommandConfig(
        languageCode = "hi",
        languageName = "Hindi",
        nativeName = "हिन्दी",
        commands = mapOf(
            "open_app" to listOf("खोलो", "चलाओ"),
            "call" to listOf("कॉल करो", "फ़ोन करो"),
            "show_numbers" to listOf("नंबर दिखाओ")
        ),
        fillers = emptyList(),
        correctionTriggers = emptyList()
    )

    @Test
    fun `parses show numbers and tap number`() {
        assertEquals(NovaIntent.ShowNumbers, CommandParser.parse("show numbers", enConfig, enConfig))
        assertEquals(NovaIntent.TapNumber(5), CommandParser.parse("tap 5", enConfig, enConfig))
    }

    @Test
    fun `parses Hindi SOV open app and call commands`() {
        val openRes = CommandParser.parse("व्हाट्सएप खोलो", hiConfig, enConfig)
        assertTrue(openRes is NovaIntent.OpenApp)
        assertEquals("व्हाट्सएप", (openRes as NovaIntent.OpenApp).query)

        val callRes = CommandParser.parse("राहुल को कॉल करो", hiConfig, enConfig)
        assertTrue(callRes is NovaIntent.CallContact)
        assertEquals("राहुल", (callRes as NovaIntent.CallContact).contactQuery)
    }

    @Test
    fun `parses WhatsApp recipient and message`() {
        val res = CommandParser.parse("whatsapp Amma saying reached home", enConfig, enConfig)
        assertTrue(res is NovaIntent.SendWhatsApp)
        val wa = res as NovaIntent.SendWhatsApp
        assertEquals("Amma", wa.contactQuery)
        assertEquals("reached home", wa.message)
    }

    @Test
    fun `prioritizes confirmation and candidate selection`() {
        assertEquals(
            NovaIntent.ConfirmYes,
            CommandParser.parse("yes", enConfig, enConfig, awaitingConfirmation = true)
        )
        assertEquals(
            NovaIntent.PickCandidate(2),
            CommandParser.parse("two", enConfig, enConfig, awaitingChoiceCount = 3)
        )
    }
}

package com.nova.aakif

import com.nova.aakif.voice.ContinuousSessionHelper
import com.nova.aakif.voice.VoiceEngineState
import com.nova.aakif.voice.VoiceUiRuntimeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JoyrideControlsTest {

    @Test
    fun muteMicPhrasesMatchMultilingualCommands() {
        assertTrue(ContinuousSessionHelper.isMuteMicPhrase("mute mic"))
        assertTrue(ContinuousSessionHelper.isMuteMicPhrase("Mute microphone!"))
        assertTrue(ContinuousSessionHelper.isMuteMicPhrase("mic band karo"))
        assertTrue(ContinuousSessionHelper.isMuteMicPhrase("pause listening"))
        assertTrue(ContinuousSessionHelper.isMuteMicPhrase("माइक बंद करो"))
        assertTrue(ContinuousSessionHelper.isMuteMicPhrase("مائیک میوٹ"))
        assertFalse(ContinuousSessionHelper.isMuteMicPhrase("unmute mic"))
        assertFalse(ContinuousSessionHelper.isMuteMicPhrase("open whatsapp"))
    }

    @Test
    fun unmuteMicPhrasesMatchMultilingualCommands() {
        assertTrue(ContinuousSessionHelper.isUnmuteMicPhrase("unmute mic"))
        assertTrue(ContinuousSessionHelper.isUnmuteMicPhrase("Resume listening."))
        assertTrue(ContinuousSessionHelper.isUnmuteMicPhrase("mic chalu karo"))
        assertTrue(ContinuousSessionHelper.isUnmuteMicPhrase("माइक चालू करो"))
        assertTrue(ContinuousSessionHelper.isUnmuteMicPhrase("مائیک ان میوٹ"))
        assertFalse(ContinuousSessionHelper.isUnmuteMicPhrase("mute mic"))
        assertFalse(ContinuousSessionHelper.isUnmuteMicPhrase("bas stop"))
    }

    @Test
    fun voiceRuntimeStateMuteKeepsServiceRunningFlagIndependent() {
        val listening = VoiceUiRuntimeState(
            engineState = VoiceEngineState.WAKE_LISTENING,
            isServiceRunning = true,
            isSessionActive = true,
            isMicMuted = false
        )
        val muted = listening.copy(isMicMuted = true, partialTranscript = "", statusDetail = "Microphone muted")
        assertTrue(muted.isServiceRunning)
        assertTrue(muted.isSessionActive)
        assertTrue(muted.isMicMuted)
        assertEquals("", muted.partialTranscript)

        val resumed = muted.copy(isMicMuted = false, statusDetail = "Listening...")
        assertTrue(resumed.isServiceRunning)
        assertFalse(resumed.isMicMuted)
    }
}

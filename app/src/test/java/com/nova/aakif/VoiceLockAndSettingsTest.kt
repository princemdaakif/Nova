package com.nova.aakif

import com.nova.aakif.actions.RingerTarget
import com.nova.aakif.actions.SettingToggleTarget
import com.nova.aakif.voice.CommandParser
import com.nova.aakif.voice.NovaIntent
import com.nova.aakif.voice.SileroVadEngine
import com.nova.aakif.voice.SpeakerMath
import com.nova.aakif.voice.VoiceMatchDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VoiceLockAndSettingsTest {

    @Test
    fun speakerMath_l2NormalizeProducesUnitVector() {
        val norm = SpeakerMath.l2Normalize(floatArrayOf(3f, 4f))
        assertEquals(0.6f, norm[0], 0.0001f)
        assertEquals(0.8f, norm[1], 0.0001f)
    }

    @Test
    fun speakerMath_cosineSimilarityHandlesSameOrthogonalAndOpposite() {
        val a = floatArrayOf(1f, 0f, 0f)
        val b = floatArrayOf(1f, 0f, 0f)
        val c = floatArrayOf(0f, 1f, 0f)
        val d = floatArrayOf(-1f, 0f, 0f)
        assertEquals(1f, SpeakerMath.cosineSimilarity(a, b), 0.0001f)
        assertEquals(0f, SpeakerMath.cosineSimilarity(a, c), 0.0001f)
        assertEquals(-1f, SpeakerMath.cosineSimilarity(a, d), 0.0001f)
    }

    @Test
    fun speakerMath_averageEmbeddingNormalizesResult() {
        val avg = SpeakerMath.averageEmbedding(
            listOf(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f))
        )
        assertEquals(avg[0], avg[1], 0.0001f)
        assertTrue(abs(SpeakerMath.cosineSimilarity(avg, avg) - 1f) < 0.0001f)
    }

    @Test
    fun speakerMath_evaluateScoreReturnsMatchUnsureAndOtherVoice() {
        val enrolled = listOf(
            SpeakerMath.l2Normalize(floatArrayOf(1f, 0f, 0f)),
            SpeakerMath.l2Normalize(floatArrayOf(0.98f, 0.2f, 0f))
        )
        val centroid = SpeakerMath.averageEmbedding(enrolled)

        val (matchDecision, matchScore) = SpeakerMath.evaluateScore(
            probe = floatArrayOf(0.99f, 0.1f, 0f),
            centroid = centroid,
            samples = enrolled,
            threshold = 0.65f
        )
        assertEquals(VoiceMatchDecision.MATCH, matchDecision)
        assertTrue(matchScore >= 0.65f)

        // Combined score ~0.61 falls in the unsure band [0.54, 0.65)
        val (unsureDecision, unsureScore) = SpeakerMath.evaluateScore(
            probe = floatArrayOf(0.50f, 0.866f, 0f),
            centroid = centroid,
            samples = enrolled,
            threshold = 0.65f
        )
        assertEquals(VoiceMatchDecision.UNSURE, unsureDecision)
        assertTrue(unsureScore >= 0.54f && unsureScore < 0.65f)

        val (otherDecision, otherScore) = SpeakerMath.evaluateScore(
            probe = floatArrayOf(0f, 1f, 0f),
            centroid = centroid,
            samples = enrolled,
            threshold = 0.65f
        )
        assertEquals(VoiceMatchDecision.OTHER_VOICE, otherDecision)
        assertTrue(otherScore < 0.54f)
    }

    @Test
    fun speakerMath_trimSilenceStripsDeadAirAndPreservesSpeech() {
        val sampleRate = 16000
        val clip = FloatArray(sampleRate * 3) // 3s: 1.1s silence, 0.8s speech, 1.1s silence
        for (i in (sampleRate * 11 / 10) until (sampleRate * 19 / 10)) {
            // Simple audible sine-like alternating speech proxy
            clip[i] = if ((i % 20) < 10) 0.25f else -0.25f
        }
        val trimmed = SpeakerMath.trimSilence(clip, sampleRate, paddingMs = 120)
        // Expected ~0.8s + 0.24s padding = ~1.04s (well under 3.0s)
        assertTrue("Expected trimmed < 1.5s, got ${trimmed.size}", trimmed.size in (sampleRate * 8 / 10)..(sampleRate * 15 / 10))

        // Pure silence returns empty
        val silent = FloatArray(sampleRate * 2) { 0.001f }
        assertEquals(0, SpeakerMath.trimSilence(silent, sampleRate).size)
    }

    @Test
    fun speakerMath_shortWakeClipCalibratesBestSampleAndThreshold() {
        val enrolled = listOf(
            SpeakerMath.l2Normalize(floatArrayOf(1f, 0f, 0f)),
            SpeakerMath.l2Normalize(floatArrayOf(0.58f, 0.814f, 0f))
        )
        val centroid = SpeakerMath.averageEmbedding(enrolled)
        val probe = floatArrayOf(0.58f, 0.814f, 0f)

        // Short wake-word clip (< 1.5s) matches enrolled trigger clip even when centroid is dragged away
        val (shortDecision, shortScore) = SpeakerMath.evaluateScore(
            probe = probe,
            centroid = centroid,
            samples = enrolled,
            threshold = 0.65f,
            speechDurationSec = 0.8f
        )
        assertEquals(VoiceMatchDecision.MATCH, shortDecision)
        assertTrue(shortScore >= 0.57f)

        // Completely different speaker is still rejected on short clips
        val (otherDecision, _) = SpeakerMath.evaluateScore(
            probe = floatArrayOf(0f, 0f, 1f),
            centroid = centroid,
            samples = enrolled,
            threshold = 0.65f,
            speechDurationSec = 0.8f
        )
        assertEquals(VoiceMatchDecision.OTHER_VOICE, otherDecision)
    }

    @Test
    fun sileroVadThresholdsDecreaseAsSensitivityIncreases() {
        val quietHighSens = SileroVadEngine.sensitivityToSileroThreshold(0.90f)
        val defaultSens = SileroVadEngine.sensitivityToSileroThreshold(0.50f)
        val noisyLowSens = SileroVadEngine.sensitivityToSileroThreshold(0.15f)
        assertTrue(quietHighSens < defaultSens)
        assertTrue(defaultSens < noisyLowSens)

        val rmsHighSens = SileroVadEngine.sensitivityToEnergyThreshold(0.90f)
        val rmsLowSens = SileroVadEngine.sensitivityToEnergyThreshold(0.15f)
        assertTrue(rmsHighSens < rmsLowSens)
    }

    @Test
    fun commandParser_parsesDirectSystemSettings() {
        assertEquals(
            NovaIntent.SetBrightnessPercent(70),
            CommandParser.parse("brightness 70%", null, null)
        )
        assertEquals(
            NovaIntent.SetVolumePercent(40),
            CommandParser.parse("volume 40%", null, null)
        )
        assertEquals(
            NovaIntent.SetRingerMode(RingerTarget.SILENT),
            CommandParser.parse("silent mode", null, null)
        )
        assertEquals(
            NovaIntent.SetRingerMode(RingerTarget.DND_ON),
            CommandParser.parse("do not disturb on", null, null)
        )
        assertEquals(
            NovaIntent.SetScreenTimeout(120),
            CommandParser.parse("screen timeout 2 minutes", null, null)
        )
        assertEquals(
            NovaIntent.SetAutoRotate(false),
            CommandParser.parse("auto rotate off", null, null)
        )
    }

    @Test
    fun commandParser_parsesPanelTogglesAndSettingsPages() {
        assertEquals(
            NovaIntent.ToggleSystemSetting(SettingToggleTarget.WIFI, false),
            CommandParser.parse("turn off wifi", null, null)
        )
        assertEquals(
            NovaIntent.ToggleSystemSetting(SettingToggleTarget.BLUETOOTH, true),
            CommandParser.parse("turn on bluetooth", null, null)
        )
        assertEquals(
            NovaIntent.OpenSettingPage("bluetooth"),
            CommandParser.parse("open bluetooth settings", null, null)
        )
        assertEquals(
            NovaIntent.OpenSettingPage("security"),
            CommandParser.parse("open security settings", null, null)
        )
        // Ensure "location" alone does not falsely match "on"
        assertEquals(
            NovaIntent.Unknown("location"),
            CommandParser.parse("location", null, null)
        )
    }
}

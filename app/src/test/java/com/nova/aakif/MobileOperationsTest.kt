package com.nova.aakif

import com.nova.aakif.voice.MixedLanguagePlanner
import com.nova.aakif.voice.NovaIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MobileOperationsTest {

    @Test
    fun rebootRestartAndPowerOffOpenPowerMenu() {
        assertEquals(NovaIntent.OpenPowerMenu, MixedLanguagePlanner.plan("reboot mobile").first().intent)
        assertEquals(NovaIntent.OpenPowerMenu, MixedLanguagePlanner.plan("restart phone").first().intent)
        assertEquals(NovaIntent.OpenPowerMenu, MixedLanguagePlanner.plan("power off").first().intent)
        assertEquals(NovaIntent.OpenPowerMenu, MixedLanguagePlanner.plan("switch off mobile").first().intent)
        assertEquals(NovaIntent.OpenPowerMenu, MixedLanguagePlanner.plan("phone restart").first().intent)
    }

    @Test
    fun lockScreenshotQuickSettingsAndSplitScreen() {
        assertEquals(NovaIntent.LockScreen, MixedLanguagePlanner.plan("lock screen").first().intent)
        assertEquals(NovaIntent.LockScreen, MixedLanguagePlanner.plan("screen lock").first().intent)
        assertEquals(NovaIntent.TakeScreenshot, MixedLanguagePlanner.plan("take screenshot").first().intent)
        assertEquals(NovaIntent.TakeScreenshot, MixedLanguagePlanner.plan("screenshot").first().intent)
        assertEquals(NovaIntent.OpenQuickSettings, MixedLanguagePlanner.plan("open quick settings").first().intent)
        assertEquals(NovaIntent.ToggleSplitScreen, MixedLanguagePlanner.plan("split screen").first().intent)
        assertEquals(NovaIntent.OpenNotificationShade, MixedLanguagePlanner.plan("open notifications").first().intent)
    }

    @Test
    fun batteryTimeDateTimerCameraAndTorch() {
        assertEquals(NovaIntent.ReadBatteryLevel, MixedLanguagePlanner.plan("battery level").first().intent)
        assertEquals(NovaIntent.ReadTimeAndDate(false), MixedLanguagePlanner.plan("what time is it").first().intent)
        assertEquals(NovaIntent.ReadTimeAndDate(true), MixedLanguagePlanner.plan("today's date").first().intent)
        assertTrue(MixedLanguagePlanner.plan("set timer for 5 minutes").first().intent is NovaIntent.SetTimer)
        assertEquals(NovaIntent.OpenCamera(front = true), MixedLanguagePlanner.plan("take selfie").first().intent)
        assertEquals(NovaIntent.OpenCamera(front = false), MixedLanguagePlanner.plan("take a photo").first().intent)
        assertEquals(NovaIntent.ToggleTorch(true), MixedLanguagePlanner.plan("flashlight on").first().intent)
        assertEquals(NovaIntent.ToggleTorch(false), MixedLanguagePlanner.plan("torch off").first().intent)
    }

    @Test
    fun readNotificationsStillDistinctFromOpenShade() {
        val readIntent = MixedLanguagePlanner.plan("read notifications").first().intent
        assertTrue(readIntent is NovaIntent.ReadNotifications)
        val shadeIntent = MixedLanguagePlanner.plan("open notifications").first().intent
        assertEquals(NovaIntent.OpenNotificationShade, shadeIntent)
    }
}

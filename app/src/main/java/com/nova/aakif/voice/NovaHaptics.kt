package com.nova.aakif.voice

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class NovaHapticCue {
    WAKE,
    CONFIRM,
    ERROR,
    MUTE_TOGGLE
}

/**
 * Accessibility-oriented tactile cues so eyes-free or low-vision users get distinct
 * vibration confirmation for wake detection, action completion, mute toggle, and errors.
 */
object NovaHaptics {
    fun play(context: Context, cue: NovaHapticCue, enabled: Boolean) {
        if (!enabled) return
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when (cue) {
                    NovaHapticCue.WAKE ->
                        VibrationEffect.createWaveform(longArrayOf(0, 35, 45, 55), intArrayOf(0, 140, 0, 210), -1)
                    NovaHapticCue.CONFIRM ->
                        VibrationEffect.createOneShot(45L, 180)
                    NovaHapticCue.MUTE_TOGGLE ->
                        VibrationEffect.createOneShot(30L, 130)
                    NovaHapticCue.ERROR ->
                        VibrationEffect.createWaveform(longArrayOf(0, 60, 50, 60, 50, 80), intArrayOf(0, 220, 0, 220, 0, 255), -1)
                }
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val pattern = when (cue) {
                    NovaHapticCue.WAKE -> longArrayOf(0, 35, 45, 55)
                    NovaHapticCue.CONFIRM -> longArrayOf(0, 45)
                    NovaHapticCue.MUTE_TOGGLE -> longArrayOf(0, 30)
                    NovaHapticCue.ERROR -> longArrayOf(0, 60, 50, 60, 50, 80)
                }
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        }
    }
}

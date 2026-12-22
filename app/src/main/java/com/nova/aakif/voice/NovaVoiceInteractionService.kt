package com.nova.aakif.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.UserManager
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * When Nova is set as the device's default digital assistant, Android invokes onReady()
 * early after unlock, allowing Nova to restore listening cleanly when allowed.
 */
class NovaVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        val um = getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) return

        val app = application as? NovaApplication ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val startOnBoot = app.preferences.current().startOnBoot
            if (!startOnBoot) return@launch
            if (app.voiceCoordinator.state.value.isServiceRunning) return@launch
            val started = runCatching {
                NovaVoiceService.start(this@NovaVoiceInteractionService)
                true
            }.getOrDefault(false)
            if (!started) {
                NovaBootReceiver.showHighPriorityTapToStartNotification(this@NovaVoiceInteractionService)
            }
        }
    }
}

class NovaVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return NovaVoiceSession(this)
    }
}

class NovaVoiceSession(private val ctx: Context) : VoiceInteractionSession(ctx) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(ctx, MainActivity::class.java).apply {
            action = MainActivity.ACTION_START_LISTENING
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(intent) }
        hide()
    }
}

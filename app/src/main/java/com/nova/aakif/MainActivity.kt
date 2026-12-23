package com.nova.aakif

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import com.nova.aakif.ui.NovaApp
import com.nova.aakif.ui.NovaViewModel
import com.nova.aakif.voice.NovaVoiceService

class MainActivity : FragmentActivity() {

    private val viewModel: NovaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            NovaApp(viewModel = viewModel)
        }
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        (application as? NovaApplication)?.voiceCoordinator?.setAppInForeground(true)
        viewModel.refreshEnvironment()
        viewModel.ensureWakeServiceStarted(showMissingMicError = false, ignoreManualStop = false)
    }

    override fun onPause() {
        (application as? NovaApplication)?.voiceCoordinator?.setAppInForeground(false)
        super.onPause()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_START_LISTENING -> {
                viewModel.ensureWakeServiceStarted(showMissingMicError = true, ignoreManualStop = true)
            }
            Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND -> {
                viewModel.ensureWakeServiceStarted(showMissingMicError = false, ignoreManualStop = true)
                if (viewModel.voiceState.value.isServiceRunning) {
                    runCatching { NovaVoiceService.listenNow(this) }
                } else {
                    viewModel.onMicTapped()
                }
            }
        }
    }

    companion object {
        const val ACTION_START_LISTENING = "com.nova.aakif.ACTION_START_LISTENING"
    }
}

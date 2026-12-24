package com.nova.aakif.quick

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import com.nova.aakif.voice.NovaVoiceService

/**
 * Android Quick Settings tile so users can start/stop Nova from anywhere
 * by pulling down the shade — inspired by Joyride's quick-control UX,
 * running 100% locally on-device.
 */
class NovaQuickSettingsTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? NovaApplication ?: return
        val state = app.voiceCoordinator.state.value

        if (state.isServiceRunning) {
            if (state.isMicMuted) {
                app.voiceCoordinator.setMicMuted(false)
            } else {
                NovaVoiceService.stop(this)
            }
            refreshTile()
            NovaControlSurfaceUpdater.refreshWidgets(this)
            return
        }

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this,
                        201,
                        openIntent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openIntent)
            }
            return
        }

        val action = {
            runCatching { NovaVoiceService.start(this) }
            refreshTile()
            NovaControlSurfaceUpdater.refreshWidgets(this)
        }
        if (isLocked) {
            unlockAndRun { action() }
        } else {
            action()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val app = application as? NovaApplication ?: return
        val st = app.voiceCoordinator.state.value

        tile.state = when {
            st.isServiceRunning && !st.isMicMuted -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = "Nova"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                st.isServiceRunning && st.isMicMuted -> "Muted • tap"
                st.isServiceRunning && st.isSessionActive -> "Active session"
                st.isServiceRunning -> "Listening"
                else -> "Tap to start"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, NovaQuickSettingsTile::class.java)
                )
            }
        }
    }
}

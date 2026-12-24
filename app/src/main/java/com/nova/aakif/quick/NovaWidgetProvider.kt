package com.nova.aakif.quick

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import com.nova.aakif.R
import com.nova.aakif.voice.NovaVoiceService

/**
 * Home screen widget providing one-tap Talk / Mute / Stop controls and live
 * listening status for Nova, staying 100% offline/on-device.
 */
class NovaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(widgetId, buildRemoteViews(context))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_TALK -> {
                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    runCatching { NovaVoiceService.listenNow(context) }
                } else {
                    context.startActivity(
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                    )
                }
                NovaControlSurfaceUpdater.refreshAll(context)
            }
            ACTION_WIDGET_MUTE -> {
                val app = context.applicationContext as? NovaApplication
                if (app != null && app.voiceCoordinator.state.value.isServiceRunning) {
                    runCatching { NovaVoiceService.toggleMute(context) }
                } else {
                    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        runCatching { NovaVoiceService.start(context) }
                    } else {
                        context.startActivity(
                            Intent(context, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    }
                }
                NovaControlSurfaceUpdater.refreshAll(context)
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_TALK = "com.nova.aakif.widget.ACTION_TALK"
        const val ACTION_WIDGET_MUTE = "com.nova.aakif.widget.ACTION_MUTE"

        fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_nova)
            val app = context.applicationContext as? NovaApplication
            val st = app?.voiceCoordinator?.state?.value

            val isRunning = st?.isServiceRunning == true
            val isMuted = st?.isMicMuted == true
            val isSession = st?.isSessionActive == true

            val statusText = when {
                isRunning && isMuted -> "Microphone muted"
                isRunning && isSession && (st.sessionSecondsRemaining > 0) -> "Active • ${st.sessionSecondsRemaining}s"
                isRunning && isSession -> "Active session"
                isRunning -> "Listening for wake word"
                else -> "Offline • Tap Start"
            }

            views.setTextViewText(R.id.widget_nova_status, statusText)
            views.setTextViewText(
                R.id.widget_nova_mute_btn,
                when {
                    !isRunning -> "Start"
                    isMuted -> "Unmute"
                    else -> "Mute"
                }
            )
            views.setInt(
                R.id.widget_nova_mute_btn,
                "setBackgroundResource",
                if (isRunning && isMuted) R.drawable.bg_nova_widget_pill_muted else R.drawable.bg_nova_widget_pill_secondary
            )

            val openAppPending = PendingIntent.getActivity(
                context,
                300,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val talkPending = PendingIntent.getBroadcast(
                context,
                301,
                Intent(context, NovaWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_TALK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val mutePending = PendingIntent.getBroadcast(
                context,
                302,
                Intent(context, NovaWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_MUTE
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(R.id.widget_nova_header, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_nova_talk_btn, talkPending)
            views.setOnClickPendingIntent(R.id.widget_nova_mute_btn, mutePending)
            return views
        }
    }
}

object NovaControlSurfaceUpdater {
    fun refreshWidgets(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appContext, NovaWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = NovaWidgetProvider.buildRemoteViews(appContext)
            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }
    }

    fun refreshAll(context: Context) {
        NovaQuickSettingsTile.requestRefresh(context)
        refreshWidgets(context)
    }
}

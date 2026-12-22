package com.nova.aakif.voice

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import com.nova.aakif.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NovaBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? NovaApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val startOnBoot = app?.preferences?.current()?.startOnBoot ?: true
                if (!startOnBoot) return@launch

                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                // Android 14+ (API 34+) prohibits launching microphone FGS from BOOT_COMPLETED
                val canAutoStartMicFgs = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasMic

                if (canAutoStartMicFgs) {
                    val started = runCatching {
                        NovaVoiceService.start(context)
                        true
                    }.getOrDefault(false)
                    if (!started) {
                        showTapToStartNotification(context)
                    }
                } else {
                    showTapToStartNotification(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showTapToStartNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_START_LISTENING
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            4202,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, NovaApplication.CHANNEL_BOOT_PROMPT)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText("Tap to start Nova offline voice listening")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.notify(4202, notification)
    }
}

package com.nova.aakif.voice

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nova.aakif.MainActivity
import com.nova.aakif.NovaApplication
import com.nova.aakif.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restarts Nova immediately after the first unlock when Android allows it.
 * Never reads, types, or stores lock screen PINs or passwords.
 * When Android blocks microphone FGS launch in the background (API 34+),
 * immediately posts a high-priority "Tap to start Nova" notification.
 */
class NovaBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_USER_UNLOCKED &&
            action != Intent.ACTION_USER_PRESENT &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val userManager = context.getSystemService(UserManager::class.java)
        val isUnlocked = userManager?.isUserUnlocked ?: true
        if (!isUnlocked) {
            // Wait for ACTION_USER_UNLOCKED — no polling, no delay, no credential storage
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? NovaApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    showUpdatedNotification(context, com.nova.aakif.BuildConfig.VERSION_NAME)
                }
                val startOnBoot = app?.preferences?.current()?.startOnBoot ?: true
                if (!startOnBoot) return@launch
                if (app?.voiceCoordinator?.state?.value?.isServiceRunning == true) return@launch

                tryStartOrNotify(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val BOOT_NOTIF_ID = 4202

        fun tryStartOrNotify(context: Context) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            // Android 14+ (API 34+) prohibits starting microphone FGS from background boot receivers
            val canStartMicDirectly = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasMic
            if (canStartMicDirectly) {
                val started = runCatching {
                    NovaVoiceService.start(context)
                    true
                }.getOrDefault(false)
                if (started) return
            }

            showHighPriorityTapToStartNotification(context)
        }

        fun showHighPriorityTapToStartNotification(context: Context) {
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
                BOOT_NOTIF_ID,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, NovaApplication.CHANNEL_BOOT_PROMPT)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Tap to start Nova")
                .setContentText("Your phone unlocked — tap to resume offline voice listening.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()

            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(BOOT_NOTIF_ID, notification)
        }

        private const val UPDATED_NOTIF_ID = 4203

        fun showUpdatedNotification(context: Context, versionName: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                UPDATED_NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, NovaApplication.CHANNEL_BOOT_PROMPT)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Updated to version $versionName")
                .setContentText("Nova is ready and resuming offline listening.")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(UPDATED_NOTIF_ID, notification)
        }
    }
}

package com.nova.aakif.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nova.aakif.BuildConfig
import com.nova.aakif.NovaApplication
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (BuildConfig.DEBUG) return Result.success()
        val app = applicationContext as? NovaApplication ?: return Result.success()
        val settings = app.preferences.current()
        if (!settings.autoUpdateEnabled) return Result.success()
        app.updateManager.checkAndInstallIfNewer(manualCheck = false)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "nova_daily_update_check"

        fun scheduleDaily(context: Context, enabled: Boolean) {
            runCatching {
                val wm = WorkManager.getInstance(context)
                if (BuildConfig.DEBUG || !enabled) {
                    wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                    return@runCatching
                }
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                wm.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }
        }
    }
}

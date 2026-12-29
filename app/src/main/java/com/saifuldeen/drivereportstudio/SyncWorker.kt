package com.saifuldeen.drivereportstudio

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        StorageManager.cleanupOldReports(applicationContext, prefs.retentionDays)
        if (!prefs.isConnected) {
            return Result.success()
        }
        val res = DriveApi.syncTodayFolder(applicationContext, prefs)
        return if (res.success) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "drive_daily_sync_work"

        fun scheduleDaily(context: Context, prefs: Prefs) {
            val wm = WorkManager.getInstance(context)
            if (!prefs.autoSyncEnabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }

            val now = LocalDateTime.now()
            var nextRun = now.withHour(prefs.syncHour).withMinute(prefs.syncMinute).withSecond(0).withNano(0)
            if (!nextRun.isAfter(now)) {
                nextRun = nextRun.plusDays(1)
            }
            val initialDelayMinutes = Duration.between(now, nextRun).toMinutes().coerceAtLeast(1)

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<SyncWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}

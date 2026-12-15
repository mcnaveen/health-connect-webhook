package com.hcwebhook.app

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val syncManager = SyncManager(appContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val syncType = inputData.getString(KEY_SYNC_TYPE) ?: "auto"
            val hookKeys = inputData.getStringArray(KEY_WEBHOOKS)
            val hooks = hookKeys?.let { SyncTrigger.resolveWebhooks(it.toList(), PreferencesManager(applicationContext).getWebhookConfigs()) }
            // The webhook may be gone since the trigger. An empty list must never mean "all".
            if (hooks != null && hooks.isEmpty()) {
                inputData.getString(KEY_LOG_ID)?.let { AutomationLog.finish(applicationContext, it, "failed", 0, "No enabled webhook matches") }
                return@withContext Result.failure()
            }
            val syncResult = syncManager.performSync(
                syncType = syncType,
                timeRangeDays = inputData.getInt(KEY_DAYS, 0).takeIf { it > 0 },
                start = inputData.getLong(KEY_START_MS, -1L).takeIf { it >= 0 }?.let(Instant::ofEpochMilli),
                end = inputData.getLong(KEY_END_MS, -1L).takeIf { it >= 0 }?.let(Instant::ofEpochMilli),
                targetWebhooks = hooks,
                onlyTypes = inputData.getStringArray(KEY_TYPES)?.let { names -> names.mapNotNull(SyncTrigger::parseType).toSet() },
            )
            inputData.getString(KEY_LOG_ID)?.let { id ->
                AutomationLog.finish(
                    applicationContext, id, SyncEvents.statusOf(syncResult), SyncEvents.itemsOf(syncResult),
                    syncResult.exceptionOrNull()?.let { it::class.java.simpleName },
                )
            }
            if (syncResult.isSuccess) {
                Result.success()
            } else {
                mapFailure(syncResult.exceptionOrNull())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            mapFailure(e)
        } catch (e: Exception) {
            Result.failure()
        }
    }

    /** Expedited work needs a notification on Android 11 and older. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        SyncForegroundService.ensureNotificationChannel(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, SyncForegroundService.CHANNEL_ID)
            .setContentTitle(applicationContext.getString(R.string.sync_service_notification_title))
            .setContentText(applicationContext.getString(R.string.sync_service_notification_text))
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return ForegroundInfo(FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private fun mapFailure(error: Throwable?): Result {
        return when (error) {
            is CancellationException -> throw error
            is IOException -> if (mayRetry(runAttemptCount) && WebhookManager.isRetryableException(error)) Result.retry() else Result.failure()
            else -> Result.failure()
        }
    }

    companion object {
        const val KEY_SYNC_TYPE = "sync_type"
        const val KEY_TYPES = "types"
        const val KEY_LOG_ID = "log_id"
        const val KEY_WEBHOOKS = "webhooks"
        const val KEY_DAYS = "days"
        const val KEY_START_MS = "start_ms"
        const val KEY_END_MS = "end_ms"
        private const val FOREGROUND_ID = 2002

        /** A misconfigured webhook can look transient, so the retries must end. */
        private const val MAX_RUN_ATTEMPTS = 5

        /** [runAttemptCount] is 0 on the first run. */
        internal fun mayRetry(runAttemptCount: Int): Boolean = runAttemptCount + 1 < MAX_RUN_ATTEMPTS
    }
}

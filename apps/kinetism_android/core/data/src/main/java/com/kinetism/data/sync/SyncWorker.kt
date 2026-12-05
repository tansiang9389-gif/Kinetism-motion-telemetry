package com.kinetism.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kinetism.data.repo.KinetismRepository
import java.util.concurrent.TimeUnit

/** Implemented by the Application: the repository of the signed-in (non-demo) user, if any. */
interface RepositoryHost {
    suspend fun syncRepository(): KinetismRepository?
}

/** Uploads queued recordings when a network is available, with exponential backoff. */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = (applicationContext as? RepositoryHost)?.syncRepository() ?: return Result.success()
        val stoppedBy = repository.flushOutbox().stoppedBy ?: return Result.success()
        return if (stoppedBy.retryable) Result.retry() else Result.success()
    }

    companion object {
        private const val ONE_SHOT = "kinetism-sync"
        private const val PERIODIC = "kinetism-sync-periodic"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun enqueue(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(online)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        fun schedulePeriodic(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
                    .setConstraints(online)
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(ONE_SHOT)
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }
    }
}

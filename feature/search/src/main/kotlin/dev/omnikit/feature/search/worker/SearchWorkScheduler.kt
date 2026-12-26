package dev.omnikit.feature.search.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

interface SearchWorkScheduler {
    fun scheduleImmediateSync()

    fun syncPeriodicSchedule(hasWatchedFolders: Boolean)

    fun scheduleDelayedRetry(delayMs: Long)
}

@Singleton
class WorkManagerSearchWorkScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SearchWorkScheduler {
        private val workManager: WorkManager
            get() = WorkManager.getInstance(context)

        override fun scheduleImmediateSync() {
            val request =
                OneTimeWorkRequestBuilder<SearchIndexWorker>()
                    .setInputData(workDataOf(SearchIndexWorker.KEY_MODE to SearchIndexWorker.MODE_IMMEDIATE))
                    .build()
            workManager.enqueueUniqueWork(UNIQUE_IMMEDIATE_WORK, ExistingWorkPolicy.REPLACE, request)
        }

        override fun syncPeriodicSchedule(hasWatchedFolders: Boolean) {
            if (!hasWatchedFolders) {
                workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                return
            }
            val constraints =
                Constraints
                    .Builder()
                    .setRequiresCharging(true)
                    .setRequiresDeviceIdle(true)
                    .build()
            val request =
                PeriodicWorkRequestBuilder<SearchIndexWorker>(PERIODIC_INTERVAL_HOURS, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .setInputData(workDataOf(SearchIndexWorker.KEY_MODE to SearchIndexWorker.MODE_BACKGROUND))
                    .build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        override fun scheduleDelayedRetry(delayMs: Long) {
            val constraints =
                Constraints
                    .Builder()
                    .setRequiresCharging(true)
                    .setRequiresDeviceIdle(true)
                    .build()
            val request =
                OneTimeWorkRequestBuilder<SearchIndexWorker>()
                    .setConstraints(constraints)
                    .setInitialDelay(delayMs.coerceAtLeast(MIN_RETRY_DELAY_MS), TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(SearchIndexWorker.KEY_MODE to SearchIndexWorker.MODE_BACKGROUND))
                    .build()
            workManager.enqueueUniqueWork(UNIQUE_RETRY_WORK, ExistingWorkPolicy.REPLACE, request)
        }

        private companion object {
            const val UNIQUE_IMMEDIATE_WORK = "omni_search_index_immediate"
            const val UNIQUE_PERIODIC_WORK = "omni_search_index_periodic"
            const val UNIQUE_RETRY_WORK = "omni_search_index_quota_retry"
            const val PERIODIC_INTERVAL_HOURS = 24L
            const val MIN_RETRY_DELAY_MS = 60_000L
        }
    }

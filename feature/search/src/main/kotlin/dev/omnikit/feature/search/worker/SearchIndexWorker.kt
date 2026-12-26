package dev.omnikit.feature.search.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.omnikit.core.telemetry.OmniTelemetry
import dev.omnikit.feature.search.engine.EmbeddingGateway
import dev.omnikit.feature.search.engine.SearchIndexOrchestrator
import dev.omnikit.feature.search.engine.SyncOutcome
import kotlinx.coroutines.CancellationException

@HiltWorker
class SearchIndexWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted workerParams: WorkerParameters,
        private val orchestrator: SearchIndexOrchestrator,
        private val embeddingGateway: EmbeddingGateway,
        private val scheduler: SearchWorkScheduler,
        private val telemetry: OmniTelemetry,
    ) : CoroutineWorker(appContext, workerParams) {
        @Suppress("TooGenericExceptionCaught")
        override suspend fun doWork(): Result =
            try {
                when (val outcome = orchestrator.syncAll()) {
                    is SyncOutcome.Completed -> {
                        telemetry.trackEvent("search_index_done", mapOf("count" to outcome.indexedFiles.toString()))
                        Result.success()
                    }
                    is SyncOutcome.QuotaPaused -> {
                        scheduler.scheduleDelayedRetry(outcome.retryDelayMs)
                        Result.success()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                telemetry.recordError(e)
                Result.retry()
            } finally {
                embeddingGateway.close()
            }

        companion object {
            const val KEY_MODE = "search_index_mode"
            const val MODE_IMMEDIATE = "immediate"
            const val MODE_BACKGROUND = "background"
        }
    }

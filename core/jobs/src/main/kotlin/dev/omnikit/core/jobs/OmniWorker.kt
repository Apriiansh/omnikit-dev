package dev.omnikit.core.jobs

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.telemetry.OmniTelemetry
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

@HiltWorker
class OmniWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted workerParams: WorkerParameters,
        private val runners: Map<Tool, @JvmSuppressWildcards JobRunner>,
        private val jobDao: JobDao,
        private val notifications: JobNotificationFactory,
        private val telemetry: OmniTelemetry,
    ) : CoroutineWorker(appContext, workerParams) {
        override suspend fun doWork(): Result {
            val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
            val entity = jobDao.getById(jobId) ?: return Result.failure()
            val runner = runners[entity.tool]
            if (runner == null) {
                jobDao.markFailed(
                    id = jobId,
                    error = "No runner registered for ${entity.tool.name}.",
                    finishedAt = System.currentTimeMillis(),
                )
                return Result.failure()
            }

            val spec =
                JobSpec(
                    id = entity.id,
                    tool = entity.tool,
                    title = entity.title,
                    inputJson = entity.inputJson,
                    optionsJson = entity.optionsJson,
                )

            runCatching {
                setForeground(notifications.createForegroundInfo(spec.id, spec.title, JobProgress(null)))
            }

            @Suppress("TooGenericExceptionCaught")
            return try {
                jobDao.updateProgress(spec.id, JobStatus.RUNNING, 0f)
                var lastUpdateMs = 0L
                val result =
                    runner.run(spec) { progress ->
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= PROGRESS_THROTTLE_MS || progress.fraction == 1f) {
                            lastUpdateMs = now
                            jobDao.updateProgress(spec.id, JobStatus.RUNNING, progress.fraction)
                            runCatching {
                                setForeground(notifications.createForegroundInfo(spec.id, spec.title, progress))
                            }
                        }
                    }
                jobDao.markDone(
                    id = spec.id,
                    outputUrisJson = Json.encodeToString(result.outputUris),
                    outputSummary = result.summary,
                    finishedAt = System.currentTimeMillis(),
                )
                telemetry.trackEvent("job_done", mapOf("tool" to spec.tool.name.lowercase()))
                Result.success()
            } catch (e: CancellationException) {
                jobDao.markCancelled(spec.id, finishedAt = System.currentTimeMillis())
                throw e
            } catch (e: Exception) {
                telemetry.recordError(e)
                jobDao.markFailed(
                    id = spec.id,
                    error = e.message?.take(300) ?: "Job failed.",
                    finishedAt = System.currentTimeMillis(),
                )
                Result.failure()
            }
        }

        companion object {
            const val KEY_JOB_ID = "job_id"
            private const val PROGRESS_THROTTLE_MS = 400L
        }
    }

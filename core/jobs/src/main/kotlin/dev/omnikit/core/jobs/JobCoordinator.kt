package dev.omnikit.core.jobs

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.detect.Tool
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JobCoordinator
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val jobDao: JobDao,
    ) {
        private val workManager: WorkManager
            get() = WorkManager.getInstance(context)

        suspend fun enqueue(
            tool: Tool,
            title: String,
            inputJson: String,
            optionsJson: String,
        ): String {
            val id = UUID.randomUUID().toString()
            val entity =
                JobEntity(
                    id = id,
                    tool = tool,
                    status = JobStatus.QUEUED,
                    title = title,
                    inputJson = inputJson,
                    optionsJson = optionsJson,
                    createdAt = System.currentTimeMillis(),
                )
            jobDao.upsert(entity)
            enqueueWorker(id)
            return id
        }

        suspend fun retry(jobId: String): String? {
            val old = jobDao.getById(jobId) ?: return null
            return enqueue(
                tool = old.tool,
                title = old.title,
                inputJson = old.inputJson,
                optionsJson = old.optionsJson,
            )
        }

        suspend fun cancel(jobId: String) {
            workManager.cancelUniqueWork(uniqueWorkName(jobId))
            jobDao.markCancelled(jobId, finishedAt = System.currentTimeMillis())
        }

        private fun enqueueWorker(jobId: String) {
            val request =
                OneTimeWorkRequestBuilder<OmniWorker>()
                    .setInputData(workDataOf(OmniWorker.KEY_JOB_ID to jobId))
                    .build()
            workManager.enqueueUniqueWork(uniqueWorkName(jobId), ExistingWorkPolicy.KEEP, request)
        }

        private fun uniqueWorkName(jobId: String): String = "omni_job_$jobId"
    }

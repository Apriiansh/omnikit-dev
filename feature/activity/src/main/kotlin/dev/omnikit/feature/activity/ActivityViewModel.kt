package dev.omnikit.feature.activity

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.jobs.JobCoordinator
import dev.omnikit.core.storage.OmniStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

enum class ActivityFilter(
    val label: String,
) {
    ALL("All"),
    ACTIVE("Running"),
    DONE("Done"),
    FAILED("Failed"),
}

data class ActivityUiState(
    val filter: ActivityFilter = ActivityFilter.ALL,
    val jobs: List<JobEntity> = emptyList(),
)

@HiltViewModel
class ActivityViewModel
    @Inject
    constructor(
        private val jobDao: JobDao,
        private val jobCoordinator: JobCoordinator,
        private val storage: OmniStorage,
    ) : ViewModel() {
        private val filterFlow = MutableStateFlow(ActivityFilter.ALL)

        val uiState: StateFlow<ActivityUiState> =
            combine(filterFlow, jobDao.observeAll()) { filter, all ->
                val filtered =
                    when (filter) {
                        ActivityFilter.ALL -> all
                        ActivityFilter.ACTIVE ->
                            all.filter {
                                it.status == JobStatus.QUEUED ||
                                    it.status == JobStatus.RUNNING
                            }
                        ActivityFilter.DONE -> all.filter { it.status == JobStatus.DONE }
                        ActivityFilter.FAILED ->
                            all.filter {
                                it.status == JobStatus.FAILED ||
                                    it.status == JobStatus.CANCELLED
                            }
                    }
                ActivityUiState(filter = filter, jobs = filtered)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityUiState())

        fun setFilter(filter: ActivityFilter) {
            filterFlow.value = filter
        }

        fun openFirstOutput(job: JobEntity) {
            val uri = firstOutputUri(job) ?: return
            storage.openFile(Uri.parse(uri), null)
        }

        fun shareFirstOutput(job: JobEntity) {
            val uri = firstOutputUri(job) ?: return
            storage.shareFile(Uri.parse(uri), null)
        }

        fun retry(jobId: String) {
            viewModelScope.launch { jobCoordinator.retry(jobId) }
        }

        fun cancel(jobId: String) {
            viewModelScope.launch { jobCoordinator.cancel(jobId) }
        }

        fun delete(jobId: String) {
            viewModelScope.launch { jobDao.deleteById(jobId) }
        }

        fun clearCompleted() {
            viewModelScope.launch { jobDao.clearCompleted() }
        }

        private fun firstOutputUri(job: JobEntity): String? {
            val raw = job.outputUrisJson ?: return null
            return runCatching { Json.decodeFromString<List<String>>(raw).firstOrNull() }.getOrNull()
        }
    }

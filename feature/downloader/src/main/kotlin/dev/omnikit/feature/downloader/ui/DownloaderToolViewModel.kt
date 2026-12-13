package dev.omnikit.feature.downloader.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.detect.DetectionResult
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.detect.ToolDetector
import dev.omnikit.core.jobs.JobCoordinator
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.feature.downloader.engine.DownloadJobInput
import dev.omnikit.feature.downloader.engine.DownloadJobOptions
import dev.omnikit.feature.downloader.engine.DownloadPreset
import dev.omnikit.feature.downloader.engine.VideoInfo
import dev.omnikit.feature.downloader.engine.YtDlpEngine
import dev.omnikit.feature.downloader.engine.YtDlpErrorMapper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Named

data class DownloaderUiState(
    val url: String = "",
    val isFetching: Boolean = false,
    val info: VideoInfo? = null,
    val fetchError: String? = null,
    val preset: DownloadPreset = DownloadPreset.P720,
    val trimStartInput: String = "",
    val trimEndInput: String = "",
    val engineVersion: String = "",
    val isUpdatingEngine: Boolean = false,
    val updateNotice: String? = null,
    val activeJob: JobEntity? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DownloaderToolViewModel
    @Inject
    constructor(
        @Named("youtubeEnabled") private val youtubeEnabled: Boolean,
        private val engine: YtDlpEngine,
        private val jobCoordinator: JobCoordinator,
        private val jobDao: JobDao,
        private val storage: OmniStorage,
    ) : ViewModel() {
        private val detector = ToolDetector(youtubeEnabled)
        private val formFlow = MutableStateFlow(DownloaderUiState())
        private val activeJobIdFlow = MutableStateFlow<String?>(null)

        private val activeJobFlow =
            activeJobIdFlow.flatMapLatest { id ->
                if (id == null) flowOf(null) else jobDao.observeById(id)
            }

        val uiState: StateFlow<DownloaderUiState> =
            combine(formFlow, activeJobFlow) { form, job ->
                form.copy(activeJob = job)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloaderUiState())

        init {
            viewModelScope.launch {
                runCatching { engine.getVersion() }.onSuccess { ver ->
                    formFlow.update { it.copy(engineVersion = ver) }
                }
            }
        }

        fun setUrl(raw: String) {
            formFlow.update { it.copy(url = raw, fetchError = null) }
        }

        fun fetchInfo() {
            val url = formFlow.value.url.trim()
            if (url.isEmpty()) return
            if (detector.fromUrl(url) is DetectionResult.BlockedYoutubeUrl) {
                formFlow.update { it.copy(fetchError = "YouTube links are disabled in the Play build.") }
                return
            }
            viewModelScope.launch {
                formFlow.update { it.copy(isFetching = true, fetchError = null, info = null) }
                @Suppress("TooGenericExceptionCaught")
                try {
                    val info = engine.getInfo(url)
                    formFlow.update { it.copy(isFetching = false, info = info) }
                } catch (e: Exception) {
                    formFlow.update {
                        it.copy(isFetching = false, fetchError = YtDlpErrorMapper.toUserMessage(e.message))
                    }
                }
            }
        }

        fun setPreset(preset: DownloadPreset) {
            formFlow.update { it.copy(preset = preset) }
        }

        fun setTrimStart(text: String) {
            formFlow.update { it.copy(trimStartInput = text) }
        }

        fun setTrimEnd(text: String) {
            formFlow.update { it.copy(trimEndInput = text) }
        }

        fun startDownload() {
            val state = formFlow.value
            val url = state.url.trim()
            if (url.isEmpty()) return
            if (detector.fromUrl(url) is DetectionResult.BlockedYoutubeUrl) {
                formFlow.update { it.copy(fetchError = "YouTube links are disabled in the Play build.") }
                return
            }
            viewModelScope.launch {
                val options =
                    DownloadJobOptions(
                        preset = state.preset,
                        trimStartSec = parseSeconds(state.trimStartInput),
                        trimEndSec = parseSeconds(state.trimEndInput),
                    )
                val title = state.info?.title?.take(60) ?: url.take(60)
                val id =
                    jobCoordinator.enqueue(
                        tool = Tool.DOWNLOAD,
                        title = "$title · ${state.preset.label}",
                        inputJson = Json.encodeToString(DownloadJobInput(url)),
                        optionsJson = Json.encodeToString(options),
                    )
                activeJobIdFlow.value = id
            }
        }

        fun cancelActiveJob() {
            val id = activeJobIdFlow.value ?: return
            viewModelScope.launch { jobCoordinator.cancel(id) }
        }

        fun updateEngine() {
            viewModelScope.launch {
                formFlow.update { it.copy(isUpdatingEngine = true, updateNotice = null) }
                @Suppress("TooGenericExceptionCaught")
                try {
                    val ver = engine.updateEngine()
                    formFlow.update {
                        it.copy(isUpdatingEngine = false, engineVersion = ver, updateNotice = "Updated to $ver")
                    }
                } catch (e: Exception) {
                    formFlow.update {
                        it.copy(isUpdatingEngine = false, updateNotice = e.message ?: "Update failed")
                    }
                }
            }
        }

        fun openOutput(uriString: String) {
            storage.openFile(Uri.parse(uriString), null)
        }

        fun shareOutput(uriString: String) {
            storage.shareFile(Uri.parse(uriString), null)
        }

        private fun parseSeconds(raw: String): Double? {
            val text = raw.trim()
            if (text.isEmpty()) return null
            val values = text.split(':').map { it.toDoubleOrNull() }
            if (values.size !in 1..3 || values.any { it == null || it < 0.0 }) return null
            return values.filterNotNull().fold(0.0) { acc, part -> acc * 60.0 + part }
        }
    }

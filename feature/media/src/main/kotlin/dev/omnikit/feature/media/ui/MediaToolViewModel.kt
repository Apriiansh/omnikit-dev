package dev.omnikit.feature.media.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.jobs.JobCoordinator
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.feature.media.engine.AudioCodec
import dev.omnikit.feature.media.engine.FfmpegCommandBuilder
import dev.omnikit.feature.media.engine.FfmpegRunner
import dev.omnikit.feature.media.engine.MediaContainer
import dev.omnikit.feature.media.engine.MediaJobInput
import dev.omnikit.feature.media.engine.MediaJobOptions
import dev.omnikit.feature.media.engine.MediaProbeInfo
import dev.omnikit.feature.media.engine.RateControlMode
import dev.omnikit.feature.media.engine.ResolutionPreset
import dev.omnikit.feature.media.engine.VideoCodec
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

data class SelectedMediaInfo(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val probe: MediaProbeInfo,
)

data class MediaToolUiState(
    val ffmpegReady: Boolean = false,
    val selected: SelectedMediaInfo? = null,
    val options: MediaJobOptions = MediaJobOptions(),
    val bitrateInput: String = "2500",
    val targetMbInput: String = "20",
    val trimStartInput: String = "",
    val trimEndInput: String = "",
    val activeJob: JobEntity? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MediaToolViewModel
    @Inject
    constructor(
        private val storage: OmniStorage,
        private val ffmpegRunner: FfmpegRunner,
        private val jobCoordinator: JobCoordinator,
        private val jobDao: JobDao,
    ) : ViewModel() {
        private val formFlow = MutableStateFlow(MediaToolUiState(ffmpegReady = ffmpegRunner.isBinaryAvailable()))
        private val activeJobIdFlow = MutableStateFlow<String?>(null)

        private val activeJobFlow =
            activeJobIdFlow.flatMapLatest { id ->
                if (id == null) flowOf(null) else jobDao.observeById(id)
            }

        val uiState: StateFlow<MediaToolUiState> =
            combine(formFlow, activeJobFlow) { form, job ->
                form.copy(activeJob = job)
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                MediaToolUiState(ffmpegReady = ffmpegRunner.isBinaryAvailable()),
            )

        fun selectMedia(uri: Uri) {
            viewModelScope.launch {
                val meta = storage.readMetadata(uri)
                val probe = ffmpegRunner.probe(uri)
                formFlow.update {
                    it.copy(
                        selected =
                            SelectedMediaInfo(
                                uri = uri,
                                displayName = meta.displayName,
                                sizeBytes = meta.sizeBytes,
                                probe = probe,
                            ),
                    )
                }
                activeJobIdFlow.value = null
            }
        }

        fun setContainer(container: MediaContainer) {
            formFlow.update { state ->
                state.copy(
                    options =
                        state.options.copy(
                            container = container,
                            audioOnly = container.isAudioOnly || state.options.audioOnly,
                        ),
                )
            }
        }

        fun setAudioOnly(audioOnly: Boolean) {
            formFlow.update { it.copy(options = it.options.copy(audioOnly = audioOnly)) }
        }

        fun setVideoCodec(codec: VideoCodec) {
            formFlow.update { it.copy(options = it.options.copy(videoCodec = codec)) }
        }

        fun setResolution(preset: ResolutionPreset) {
            formFlow.update { it.copy(options = it.options.copy(resolution = preset)) }
        }

        fun setRateControl(mode: RateControlMode) {
            formFlow.update { it.copy(options = it.options.copy(rateControlMode = mode)) }
        }

        fun setBitrateText(text: String) {
            val digits = text.filter { it.isDigit() }.take(6)
            formFlow.update { state ->
                state.copy(
                    bitrateInput = digits,
                    options = digits.toIntOrNull()?.let { state.options.copy(videoBitrateKbps = it) } ?: state.options,
                )
            }
        }

        fun setTargetMbText(text: String) {
            val clean = text.filter { it.isDigit() || it == '.' }.take(6)
            formFlow.update { state ->
                state.copy(
                    targetMbInput = clean,
                    options = clean.toFloatOrNull()?.let { state.options.copy(targetSizeMb = it) } ?: state.options,
                )
            }
        }

        fun setFps(fps: Int?) {
            formFlow.update { it.copy(options = it.options.copy(fps = fps)) }
        }

        fun setAudioCodec(codec: AudioCodec) {
            formFlow.update { it.copy(options = it.options.copy(audioCodec = codec)) }
        }

        fun setAudioBitrate(kbps: Int) {
            formFlow.update { it.copy(options = it.options.copy(audioBitrateKbps = kbps)) }
        }

        fun setTrimStart(text: String) {
            formFlow.update {
                it.copy(
                    trimStartInput = text,
                    options = it.options.copy(trimStartSec = FfmpegCommandBuilder.parseTimeSeconds(text)),
                )
            }
        }

        fun setTrimEnd(text: String) {
            formFlow.update {
                it.copy(
                    trimEndInput = text,
                    options = it.options.copy(trimEndSec = FfmpegCommandBuilder.parseTimeSeconds(text)),
                )
            }
        }

        fun startJob() {
            val state = formFlow.value
            val selected = state.selected ?: return
            viewModelScope.launch {
                val title = "${selected.displayName} → ${state.options.container.label}"
                val id =
                    jobCoordinator.enqueue(
                        tool = Tool.VIDEO,
                        title = title,
                        inputJson = Json.encodeToString(MediaJobInput(selected.uri.toString())),
                        optionsJson = Json.encodeToString(state.options),
                    )
                activeJobIdFlow.value = id
            }
        }

        fun cancelActiveJob() {
            val id = activeJobIdFlow.value ?: return
            viewModelScope.launch { jobCoordinator.cancel(id) }
        }

        fun openOutput(uriString: String) {
            storage.openFile(Uri.parse(uriString), formFlow.value.options.container.mimeType)
        }

        fun shareOutput(uriString: String) {
            storage.shareFile(Uri.parse(uriString), formFlow.value.options.container.mimeType)
        }
    }

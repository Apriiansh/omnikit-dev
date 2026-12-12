package dev.omnikit.feature.image.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.jobs.JobCoordinator
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.feature.image.engine.CompressionMode
import dev.omnikit.feature.image.engine.ImageEncoder
import dev.omnikit.feature.image.engine.ImageFormat
import dev.omnikit.feature.image.engine.ImageJobInput
import dev.omnikit.feature.image.engine.ImageJobOptions
import dev.omnikit.feature.image.engine.ResizeMode
import dev.omnikit.feature.image.engine.TargetDimensions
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

data class SelectedImageInfo(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val dimensions: TargetDimensions?,
)

data class ImageToolUiState(
    val selected: SelectedImageInfo? = null,
    val options: ImageJobOptions = ImageJobOptions(),
    val activeJob: JobEntity? = null,
    val widthInput: String = "",
    val heightInput: String = "",
    val targetKbInput: String = "300",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ImageToolViewModel
    @Inject
    constructor(
        private val storage: OmniStorage,
        private val encoder: ImageEncoder,
        private val jobCoordinator: JobCoordinator,
        private val jobDao: JobDao,
    ) : ViewModel() {
        private val selectedFlow = MutableStateFlow<SelectedImageInfo?>(null)
        private val optionsFlow = MutableStateFlow(ImageJobOptions())
        private val activeJobIdFlow = MutableStateFlow<String?>(null)
        private val inputsFlow = MutableStateFlow(Triple("", "", "300"))

        private val activeJobFlow =
            activeJobIdFlow.flatMapLatest { id ->
                if (id == null) flowOf(null) else jobDao.observeById(id)
            }

        val uiState: StateFlow<ImageToolUiState> =
            combine(selectedFlow, optionsFlow, activeJobFlow, inputsFlow) { selected, options, job, inputs ->
                ImageToolUiState(
                    selected = selected,
                    options = options,
                    activeJob = job,
                    widthInput = inputs.first,
                    heightInput = inputs.second,
                    targetKbInput = inputs.third,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImageToolUiState())

        fun selectImage(uri: Uri) {
            viewModelScope.launch {
                val meta = storage.readMetadata(uri)
                val dims = encoder.readDimensions(uri)
                selectedFlow.value =
                    SelectedImageInfo(
                        uri = uri,
                        displayName = meta.displayName,
                        sizeBytes = meta.sizeBytes,
                        dimensions = dims,
                    )
                if (dims != null) {
                    inputsFlow.update { Triple(dims.width.toString(), dims.height.toString(), it.third) }
                    optionsFlow.update { it.copy(targetWidth = dims.width, targetHeight = dims.height) }
                }
                activeJobIdFlow.value = null
            }
        }

        fun setFormat(format: ImageFormat) {
            optionsFlow.update { it.copy(format = format) }
        }

        fun setCompressionMode(mode: CompressionMode) {
            optionsFlow.update { it.copy(compressionMode = mode) }
        }

        fun setQuality(quality: Int) {
            optionsFlow.update { it.copy(quality = quality.coerceIn(1, 100)) }
        }

        fun setTargetKbText(text: String) {
            val digits = text.filter { it.isDigit() }.take(6)
            inputsFlow.update { it.copy(third = digits) }
            digits.toIntOrNull()?.let { kb ->
                optionsFlow.update { it.copy(targetSizeKb = kb.coerceAtLeast(10)) }
            }
        }

        fun setResizeMode(mode: ResizeMode) {
            optionsFlow.update { it.copy(resizeMode = mode) }
        }

        fun setScalePercent(percent: Int) {
            optionsFlow.update { it.copy(scalePercent = percent.coerceIn(10, 200)) }
        }

        fun setWidthText(text: String) {
            val digits = text.filter { it.isDigit() }.take(5)
            inputsFlow.update { it.copy(first = digits) }
            optionsFlow.update { it.copy(targetWidth = digits.toIntOrNull()) }
        }

        fun setHeightText(text: String) {
            val digits = text.filter { it.isDigit() }.take(5)
            inputsFlow.update { it.copy(second = digits) }
            optionsFlow.update { it.copy(targetHeight = digits.toIntOrNull()) }
        }

        fun setKeepAspectRatio(keep: Boolean) {
            optionsFlow.update { it.copy(keepAspectRatio = keep) }
        }

        fun startJob() {
            val selected = selectedFlow.value ?: return
            val options = optionsFlow.value
            viewModelScope.launch {
                val inputJson = Json.encodeToString(ImageJobInput(uris = listOf(selected.uri.toString())))
                val optionsJson = Json.encodeToString(options)
                val title = "${selected.displayName} → ${options.format.label}"
                val id =
                    jobCoordinator.enqueue(
                        tool = Tool.IMAGE,
                        title = title,
                        inputJson = inputJson,
                        optionsJson = optionsJson,
                    )
                activeJobIdFlow.value = id
            }
        }

        fun openOutput(uriString: String) {
            storage.openFile(Uri.parse(uriString), optionsFlow.value.format.mimeType)
        }

        fun shareOutput(uriString: String) {
            storage.shareFile(Uri.parse(uriString), optionsFlow.value.format.mimeType)
        }
    }

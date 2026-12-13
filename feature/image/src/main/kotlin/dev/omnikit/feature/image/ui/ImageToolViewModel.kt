package dev.omnikit.feature.image.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.jobs.JobCoordinator
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.feature.image.engine.AspectRatioPreset
import dev.omnikit.feature.image.engine.BackgroundFill
import dev.omnikit.feature.image.engine.BoxAnnotation
import dev.omnikit.feature.image.engine.CompressionMode
import dev.omnikit.feature.image.engine.DrawStroke
import dev.omnikit.feature.image.engine.EditToolMode
import dev.omnikit.feature.image.engine.ImageEditSpec
import dev.omnikit.feature.image.engine.ImageEncoder
import dev.omnikit.feature.image.engine.ImageFormat
import dev.omnikit.feature.image.engine.ImageJobInput
import dev.omnikit.feature.image.engine.ImageJobOptions
import dev.omnikit.feature.image.engine.ResizeMode
import dev.omnikit.feature.image.engine.TargetDimensions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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

data class EditorUiState(
    val toolMode: EditToolMode = EditToolMode.NONE,
    val drawColorArgb: Long = 0xFFEF4444L,
    val previewBitmap: Bitmap? = null,
    val isRenderingPreview: Boolean = false,
    val previewError: String? = null,
)

data class ImageToolUiState(
    val selected: SelectedImageInfo? = null,
    val options: ImageJobOptions = ImageJobOptions(),
    val activeJob: JobEntity? = null,
    val widthInput: String = "",
    val heightInput: String = "",
    val targetKbInput: String = "300",
    val editor: EditorUiState = EditorUiState(),
)

sealed interface ImageEditAction {
    data class SetToolMode(
        val mode: EditToolMode,
    ) : ImageEditAction

    data object Rotate90 : ImageEditAction

    data object ToggleFlipHorizontal : ImageEditAction

    data class SetAspectRatio(
        val preset: AspectRatioPreset,
    ) : ImageEditAction

    data class SetBackgroundFill(
        val fill: BackgroundFill,
    ) : ImageEditAction

    data class SetDrawColor(
        val colorArgb: Long,
    ) : ImageEditAction

    data class AddBox(
        val box: BoxAnnotation,
    ) : ImageEditAction

    data class AddStroke(
        val stroke: DrawStroke,
    ) : ImageEditAction

    data object UndoAnnotation : ImageEditAction

    data object ClearAnnotations : ImageEditAction

    data object ResetEdits : ImageEditAction
}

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
        private val editorFlow = MutableStateFlow(EditorUiState())
        private val annotationUndoStack = ArrayDeque<Boolean>()
        private var previewJob: Job? = null

        private val activeJobFlow =
            activeJobIdFlow.flatMapLatest { id ->
                if (id == null) flowOf(null) else jobDao.observeById(id)
            }

        val uiState: StateFlow<ImageToolUiState> =
            combine(
                selectedFlow,
                optionsFlow,
                activeJobFlow,
                inputsFlow,
                editorFlow,
            ) { selected, options, job, inputs, editor ->
                ImageToolUiState(
                    selected = selected,
                    options = options,
                    activeJob = job,
                    widthInput = inputs.first,
                    heightInput = inputs.second,
                    targetKbInput = inputs.third,
                    editor = editor,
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
                annotationUndoStack.clear()
                editorFlow.value = EditorUiState()
                optionsFlow.update {
                    it.copy(
                        targetWidth = dims?.width ?: it.targetWidth,
                        targetHeight = dims?.height ?: it.targetHeight,
                        edit = ImageEditSpec(),
                    )
                }
                if (dims != null) {
                    inputsFlow.update { Triple(dims.width.toString(), dims.height.toString(), it.third) }
                }
                activeJobIdFlow.value = null
                refreshPreview(uri, ImageEditSpec())
            }
        }

        fun onEditAction(action: ImageEditAction) {
            when (action) {
                is ImageEditAction.SetToolMode -> editorFlow.update { it.copy(toolMode = action.mode) }
                is ImageEditAction.SetDrawColor -> editorFlow.update { it.copy(drawColorArgb = action.colorArgb) }
                ImageEditAction.Rotate90 ->
                    updateEdit(refresh = true) { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
                ImageEditAction.ToggleFlipHorizontal ->
                    updateEdit(refresh = true) { it.copy(flipHorizontal = !it.flipHorizontal) }
                is ImageEditAction.SetAspectRatio ->
                    updateEdit(refresh = true) { it.copy(aspectRatio = action.preset) }
                is ImageEditAction.SetBackgroundFill -> applyBackgroundFill(action.fill)
                is ImageEditAction.AddBox -> {
                    annotationUndoStack.addLast(true)
                    updateEdit(refresh = false) { it.copy(boxes = it.boxes + action.box) }
                }
                is ImageEditAction.AddStroke -> {
                    annotationUndoStack.addLast(false)
                    updateEdit(refresh = false) { it.copy(strokes = it.strokes + action.stroke) }
                }
                ImageEditAction.UndoAnnotation -> undoLastAnnotation()
                ImageEditAction.ClearAnnotations -> {
                    annotationUndoStack.clear()
                    updateEdit(refresh = false) { it.copy(boxes = emptyList(), strokes = emptyList()) }
                }
                ImageEditAction.ResetEdits -> {
                    annotationUndoStack.clear()
                    editorFlow.update { it.copy(toolMode = EditToolMode.NONE, previewError = null) }
                    updateEdit(refresh = true) { ImageEditSpec() }
                }
            }
        }

        private fun applyBackgroundFill(fill: BackgroundFill) {
            if (fill == BackgroundFill.TRANSPARENT) {
                optionsFlow.update { it.copy(format = ImageFormat.PNG) }
            }
            updateEdit(refresh = true) { it.copy(backgroundFill = fill) }
        }

        private fun undoLastAnnotation() {
            val isBox = annotationUndoStack.removeLastOrNull() ?: return
            updateEdit(refresh = false) { edit ->
                if (isBox) {
                    edit.copy(boxes = edit.boxes.dropLast(1))
                } else {
                    edit.copy(strokes = edit.strokes.dropLast(1))
                }
            }
        }

        private fun updateEdit(
            refresh: Boolean,
            transform: (ImageEditSpec) -> ImageEditSpec,
        ) {
            var updatedSpec = ImageEditSpec()
            optionsFlow.update { opts ->
                updatedSpec = transform(opts.edit)
                opts.copy(edit = updatedSpec)
            }
            if (refresh) {
                selectedFlow.value?.uri?.let { uri -> refreshPreview(uri, updatedSpec) }
            }
        }

        private fun refreshPreview(
            uri: Uri,
            spec: ImageEditSpec,
        ) {
            previewJob?.cancel()
            previewJob =
                viewModelScope.launch {
                    editorFlow.update { it.copy(isRenderingPreview = true, previewError = null) }
                    runCatching { encoder.renderPreview(uri, spec) }
                        .onSuccess { bitmap ->
                            editorFlow.update {
                                it.copy(
                                    previewBitmap = bitmap,
                                    isRenderingPreview = false,
                                    previewError = null,
                                )
                            }
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            editorFlow.update {
                                it.copy(
                                    isRenderingPreview = false,
                                    previewError = err.message ?: "Preview failed.",
                                )
                            }
                        }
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

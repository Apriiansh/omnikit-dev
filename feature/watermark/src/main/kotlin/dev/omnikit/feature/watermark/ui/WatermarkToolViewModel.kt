package dev.omnikit.feature.watermark.ui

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
import dev.omnikit.feature.watermark.engine.WatermarkAnchor
import dev.omnikit.feature.watermark.engine.WatermarkImageProcessor
import dev.omnikit.feature.watermark.engine.WatermarkJobInput
import dev.omnikit.feature.watermark.engine.WatermarkJobOptions
import dev.omnikit.feature.watermark.engine.WatermarkMode
import dev.omnikit.feature.watermark.engine.WatermarkPreset
import dev.omnikit.feature.watermark.engine.WatermarkSpec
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class SelectedWatermarkImage(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
)

data class WatermarkUiState(
    val selectedImages: List<SelectedWatermarkImage> = emptyList(),
    val previewBitmap: Bitmap? = null,
    val isLoadingPreview: Boolean = false,
    val previewError: String? = null,
    val spec: WatermarkSpec = WatermarkSpec(),
    val activeJob: JobEntity? = null,
)

sealed interface WatermarkAction {
    data class SetText(
        val text: String,
    ) : WatermarkAction

    data class ApplyPreset(
        val preset: WatermarkPreset,
    ) : WatermarkAction

    data class SetMode(
        val mode: WatermarkMode,
    ) : WatermarkAction

    data class SetAngle(
        val degrees: Float,
    ) : WatermarkAction

    data class SetRepeatColumns(
        val columns: Int,
    ) : WatermarkAction

    data class SetRepeatRows(
        val rows: Int,
    ) : WatermarkAction

    data class SetStaggerRows(
        val stagger: Boolean,
    ) : WatermarkAction

    data class SetAnchor(
        val anchor: WatermarkAnchor,
    ) : WatermarkAction

    data class SetFontSizePercent(
        val percent: Float,
    ) : WatermarkAction

    data class SetOpacityPercent(
        val percent: Int,
    ) : WatermarkAction

    data class SetColor(
        val colorArgb: Long,
    ) : WatermarkAction

    data class SetOutlineEnabled(
        val enabled: Boolean,
    ) : WatermarkAction

    data class SetBold(
        val bold: Boolean,
    ) : WatermarkAction
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WatermarkToolViewModel
    @Inject
    constructor(
        private val storage: OmniStorage,
        private val processor: WatermarkImageProcessor,
        private val jobCoordinator: JobCoordinator,
        private val jobDao: JobDao,
    ) : ViewModel() {
        private val selectedFlow = MutableStateFlow<List<SelectedWatermarkImage>>(emptyList())
        private val previewFlow = MutableStateFlow<Triple<Bitmap?, Boolean, String?>>(Triple(null, false, null))
        private val specFlow = MutableStateFlow(defaultVerificationSpec())
        private val activeJobIdFlow = MutableStateFlow<String?>(null)
        private var previewJob: Job? = null

        private val activeJobFlow =
            activeJobIdFlow.flatMapLatest { id ->
                if (id == null) flowOf(null) else jobDao.observeById(id)
            }

        val uiState: StateFlow<WatermarkUiState> =
            combine(
                selectedFlow,
                previewFlow,
                specFlow,
                activeJobFlow,
            ) { selected, preview, spec, job ->
                WatermarkUiState(
                    selectedImages = selected,
                    previewBitmap = preview.first,
                    isLoadingPreview = preview.second,
                    previewError = preview.third,
                    spec = spec,
                    activeJob = job,
                )
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                WatermarkUiState(spec = defaultVerificationSpec()),
            )

        fun selectImages(uris: List<Uri>) {
            if (uris.isEmpty()) return
            viewModelScope.launch {
                val infos =
                    uris.map { uri ->
                        val meta = storage.readMetadata(uri)
                        SelectedWatermarkImage(
                            uri = uri,
                            displayName = meta.displayName,
                            sizeBytes = meta.sizeBytes,
                        )
                    }
                selectedFlow.value = infos
                activeJobIdFlow.value = null
                loadPreview(infos.first().uri)
            }
        }

        fun onAction(action: WatermarkAction) {
            when (action) {
                is WatermarkAction.SetText -> specFlow.update { it.copy(text = action.text) }
                is WatermarkAction.ApplyPreset -> specFlow.value = buildPresetSpec(action.preset)
                is WatermarkAction.SetMode -> specFlow.update { it.copy(mode = action.mode) }
                is WatermarkAction.SetAngle ->
                    specFlow.update { it.copy(angleDegrees = action.degrees.coerceIn(-180f, 180f)) }
                is WatermarkAction.SetRepeatColumns ->
                    specFlow.update { it.copy(repeatColumns = action.columns.coerceIn(1, 8)) }
                is WatermarkAction.SetRepeatRows ->
                    specFlow.update { it.copy(repeatRows = action.rows.coerceIn(1, 8)) }
                is WatermarkAction.SetStaggerRows -> specFlow.update { it.copy(staggerRows = action.stagger) }
                is WatermarkAction.SetAnchor -> specFlow.update { it.copy(anchor = action.anchor) }
                is WatermarkAction.SetFontSizePercent ->
                    specFlow.update { it.copy(fontSizePercent = action.percent.coerceIn(2f, 18f)) }
                is WatermarkAction.SetOpacityPercent ->
                    specFlow.update { it.copy(opacityPercent = action.percent.coerceIn(10, 100)) }
                is WatermarkAction.SetColor -> specFlow.update { it.copy(colorArgb = action.colorArgb) }
                is WatermarkAction.SetOutlineEnabled -> specFlow.update { it.copy(outlineEnabled = action.enabled) }
                is WatermarkAction.SetBold -> specFlow.update { it.copy(bold = action.bold) }
            }
        }

        fun startJob() {
            val selected = selectedFlow.value
            val spec = specFlow.value
            if (selected.isEmpty() || spec.text.isBlank()) return
            viewModelScope.launch {
                val inputJson = Json.encodeToString(WatermarkJobInput(uris = selected.map { it.uri.toString() }))
                val optionsJson = Json.encodeToString(WatermarkJobOptions(spec = spec))
                val title =
                    if (selected.size == 1) {
                        "Watermark · ${selected.first().displayName}"
                    } else {
                        "Watermark · ${selected.size} images"
                    }
                val id =
                    jobCoordinator.enqueue(
                        tool = Tool.WATERMARK,
                        title = title,
                        inputJson = inputJson,
                        optionsJson = optionsJson,
                    )
                activeJobIdFlow.value = id
            }
        }

        fun openOutput(uriString: String) {
            storage.openFile(Uri.parse(uriString), "image/jpeg")
        }

        fun shareOutput(uriString: String) {
            storage.shareFile(Uri.parse(uriString), "image/jpeg")
        }

        private fun loadPreview(uri: Uri) {
            previewJob?.cancel()
            previewJob =
                viewModelScope.launch {
                    previewFlow.update { Triple(it.first, true, null) }
                    runCatching { processor.decodePreview(uri) }
                        .onSuccess { bitmap ->
                            previewFlow.value = Triple(bitmap, false, null)
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            previewFlow.update {
                                Triple(it.first, false, err.message ?: "Cannot load image preview.")
                            }
                        }
                }
        }

        private fun buildPresetSpec(preset: WatermarkPreset): WatermarkSpec =
            when (preset) {
                WatermarkPreset.ID_VERIFICATION -> defaultVerificationSpec()
                WatermarkPreset.CONFIDENTIAL ->
                    WatermarkSpec(
                        text = "CONFIDENTIAL\nDO NOT COPY",
                        mode = WatermarkMode.TILED,
                        angleDegrees = -30f,
                        repeatColumns = 2,
                        repeatRows = 3,
                        staggerRows = true,
                        fontSizePercent = 6.5f,
                        opacityPercent = 40,
                        colorArgb = 0xFFEF4444L,
                        outlineEnabled = true,
                        bold = true,
                    )
                WatermarkPreset.CORNER_MARK ->
                    WatermarkSpec(
                        text = "© Slabkit ${todayDateString()}",
                        mode = WatermarkMode.SINGLE,
                        angleDegrees = 0f,
                        anchor = WatermarkAnchor.BOTTOM_RIGHT,
                        fontSizePercent = 4.5f,
                        opacityPercent = 70,
                        colorArgb = 0xFFFFFFFFL,
                        outlineEnabled = true,
                        bold = true,
                    )
            }

        private fun defaultVerificationSpec(): WatermarkSpec =
            WatermarkSpec(
                text = "VERIFICATION ONLY\n${todayDateString()}",
                mode = WatermarkMode.TILED,
                angleDegrees = -35f,
                repeatColumns = 3,
                repeatRows = 4,
                staggerRows = true,
                fontSizePercent = 5.5f,
                opacityPercent = 45,
                colorArgb = 0xFFFFFFFFL,
                outlineEnabled = true,
                bold = true,
            )

        private fun todayDateString(): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
    }

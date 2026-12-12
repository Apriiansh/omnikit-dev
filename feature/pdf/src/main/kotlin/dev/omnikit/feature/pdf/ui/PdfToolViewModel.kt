package dev.omnikit.feature.pdf.ui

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
import dev.omnikit.feature.pdf.engine.PageEditSpec
import dev.omnikit.feature.pdf.engine.PdfCompressPreset
import dev.omnikit.feature.pdf.engine.PdfEngine
import dev.omnikit.feature.pdf.engine.PdfJobInput
import dev.omnikit.feature.pdf.engine.PdfJobOptions
import dev.omnikit.feature.pdf.engine.PdfOperation
import dev.omnikit.feature.pdf.engine.PdfPageSize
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

data class PdfFileEntry(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val pageCount: Int = 0,
)

data class EditablePageItem(
    val key: String,
    val originalIndex: Int,
    val extraRotation: Int = 0,
)

data class PdfToolUiState(
    val operation: PdfOperation = PdfOperation.MERGE,
    val files: List<PdfFileEntry> = emptyList(),
    val splitRange: String = "",
    val splitEachPage: Boolean = false,
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val compressPreset: PdfCompressPreset = PdfCompressPreset.MEDIUM,
    val pages: List<EditablePageItem> = emptyList(),
    val activeJob: JobEntity? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PdfToolViewModel
    @Inject
    constructor(
        private val storage: OmniStorage,
        private val engine: PdfEngine,
        private val jobCoordinator: JobCoordinator,
        private val jobDao: JobDao,
    ) : ViewModel() {
        private val formFlow = MutableStateFlow(PdfToolUiState())
        private val activeJobIdFlow = MutableStateFlow<String?>(null)

        private val activeJobFlow =
            activeJobIdFlow.flatMapLatest { id ->
                if (id == null) flowOf(null) else jobDao.observeById(id)
            }

        val uiState: StateFlow<PdfToolUiState> =
            combine(formFlow, activeJobFlow) { form, job ->
                form.copy(activeJob = job)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PdfToolUiState())

        fun setOperation(operation: PdfOperation) {
            val prev = formFlow.value.operation
            if (prev == operation) return
            val switchingMedia = (prev == PdfOperation.IMAGES_TO_PDF) != (operation == PdfOperation.IMAGES_TO_PDF)
            formFlow.update {
                it.copy(
                    operation = operation,
                    files = if (switchingMedia) emptyList() else it.files,
                    pages = if (switchingMedia) emptyList() else it.pages,
                )
            }
            activeJobIdFlow.value = null
        }

        fun addFiles(
            uris: List<Uri>,
            replace: Boolean,
        ) {
            if (uris.isEmpty()) return
            viewModelScope.launch {
                val isImages = formFlow.value.operation == PdfOperation.IMAGES_TO_PDF
                val entries =
                    uris.map { uri ->
                        val meta = storage.readMetadata(uri)
                        val pages = if (isImages) 0 else engine.getPageCount(uri)
                        PdfFileEntry(
                            uri = uri,
                            displayName = meta.displayName,
                            sizeBytes = meta.sizeBytes,
                            pageCount = pages,
                        )
                    }
                val updated = if (replace) entries else formFlow.value.files + entries
                val pageItems =
                    if (!isImages && updated.isNotEmpty()) {
                        val count = updated.first().pageCount
                        (0 until count).map { idx -> EditablePageItem(key = "p_$idx", originalIndex = idx) }
                    } else {
                        emptyList()
                    }
                formFlow.update { it.copy(files = updated, pages = pageItems) }
                activeJobIdFlow.value = null
            }
        }

        fun removeFile(index: Int) {
            formFlow.update { state ->
                val list = state.files.toMutableList()
                if (index in list.indices) list.removeAt(index)
                state.copy(files = list)
            }
        }

        fun moveFile(
            fromIndex: Int,
            toIndex: Int,
        ) {
            formFlow.update { state ->
                val list = state.files.toMutableList()
                if (fromIndex in list.indices && toIndex in list.indices) {
                    val item = list.removeAt(fromIndex)
                    list.add(toIndex, item)
                }
                state.copy(files = list)
            }
        }

        fun setSplitRange(range: String) {
            formFlow.update { it.copy(splitRange = range) }
        }

        fun setSplitEachPage(eachPage: Boolean) {
            formFlow.update { it.copy(splitEachPage = eachPage) }
        }

        fun setPageSize(size: PdfPageSize) {
            formFlow.update { it.copy(pageSize = size) }
        }

        fun setCompressPreset(preset: PdfCompressPreset) {
            formFlow.update { it.copy(compressPreset = preset) }
        }

        fun movePage(
            fromIndex: Int,
            toIndex: Int,
        ) {
            formFlow.update { state ->
                val list = state.pages.toMutableList()
                if (fromIndex in list.indices && toIndex in list.indices) {
                    val item = list.removeAt(fromIndex)
                    list.add(toIndex, item)
                }
                state.copy(pages = list)
            }
        }

        fun rotatePage(key: String) {
            formFlow.update { state ->
                state.copy(
                    pages =
                        state.pages.map { p ->
                            if (p.key == key) p.copy(extraRotation = (p.extraRotation + 90) % 360) else p
                        },
                )
            }
        }

        fun deletePage(key: String) {
            formFlow.update { state ->
                if (state.pages.size <= 1) state else state.copy(pages = state.pages.filterNot { it.key == key })
            }
        }

        suspend fun loadThumbnail(
            uri: Uri,
            pageIndex: Int,
        ): Bitmap? = engine.renderThumbnail(uri, pageIndex)

        fun startJob() {
            val state = formFlow.value
            if (state.files.isEmpty()) return
            viewModelScope.launch {
                val uris =
                    when (state.operation) {
                        PdfOperation.MERGE, PdfOperation.IMAGES_TO_PDF -> state.files.map { it.uri.toString() }
                        else ->
                            listOf(
                                state.files
                                    .first()
                                    .uri
                                    .toString(),
                            )
                    }
                val options =
                    PdfJobOptions(
                        operation = state.operation,
                        splitRange = state.splitRange,
                        splitEachPage = state.splitEachPage,
                        pageSize = state.pageSize,
                        compressPreset = state.compressPreset,
                        pageEdits = state.pages.map { PageEditSpec(it.originalIndex, it.extraRotation) },
                    )
                val title =
                    when (state.operation) {
                        PdfOperation.MERGE -> "Merge ${uris.size} PDFs"
                        PdfOperation.SPLIT -> "Split ${state.files.first().displayName}"
                        PdfOperation.IMAGES_TO_PDF -> "${uris.size} image(s) → PDF"
                        PdfOperation.COMPRESS -> "Compress ${state.files.first().displayName}"
                        PdfOperation.ORGANIZE -> "Edit pages · ${state.files.first().displayName}"
                    }
                val id =
                    jobCoordinator.enqueue(
                        tool = Tool.PDF,
                        title = title,
                        inputJson = Json.encodeToString(PdfJobInput(uris)),
                        optionsJson = Json.encodeToString(options),
                    )
                activeJobIdFlow.value = id
            }
        }

        fun openOutput(uriString: String) {
            storage.openFile(Uri.parse(uriString), "application/pdf")
        }

        fun shareOutput(uriString: String) {
            storage.shareFile(Uri.parse(uriString), "application/pdf")
        }
    }

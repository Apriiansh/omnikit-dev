package dev.omnikit.feature.ocr.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.db.JobDao
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.data.prefs.UserPreferencesRepository
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.core.storage.OutputCategory
import dev.omnikit.feature.ocr.engine.OcrEngine
import dev.omnikit.feature.ocr.engine.OcrResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject

enum class OcrMode(
    val label: String,
) {
    IMAGE("Image"),
    CAMERA("Camera"),
    SCREEN("Screen"),
}

data class OcrUiState(
    val mode: OcrMode = OcrMode.IMAGE,
    val isScanning: Boolean = false,
    val result: OcrResult? = null,
    val error: String? = null,
    val savedNotice: String? = null,
)

@HiltViewModel
class OcrToolViewModel
    @Inject
    constructor(
        private val ocrEngine: OcrEngine,
        private val storage: OmniStorage,
        private val prefsRepo: UserPreferencesRepository,
        private val jobDao: JobDao,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(OcrUiState())
        val uiState: StateFlow<OcrUiState> = mutableState.asStateFlow()

        fun setMode(mode: OcrMode) {
            mutableState.update { it.copy(mode = mode, error = null, savedNotice = null) }
        }

        fun scanUri(uri: Uri) {
            viewModelScope.launch {
                mutableState.update { it.copy(isScanning = true, error = null, savedNotice = null) }
                @Suppress("TooGenericExceptionCaught")
                try {
                    val res = ocrEngine.recognizeUri(uri)
                    mutableState.update { it.copy(isScanning = false, result = res) }
                } catch (e: Exception) {
                    mutableState.update {
                        it.copy(isScanning = false, error = e.message ?: "Failed to scan image.")
                    }
                }
            }
        }

        fun scanFile(file: File) {
            viewModelScope.launch {
                mutableState.update { it.copy(isScanning = true, error = null, savedNotice = null) }
                @Suppress("TooGenericExceptionCaught")
                try {
                    val res = ocrEngine.recognizeFile(file)
                    mutableState.update { it.copy(isScanning = false, result = res) }
                } catch (e: Exception) {
                    mutableState.update {
                        it.copy(isScanning = false, error = e.message ?: "Failed to scan photo.")
                    }
                } finally {
                    file.delete()
                }
            }
        }

        fun saveAsTextFile() {
            val res = mutableState.value.result ?: return
            if (res.fullText.isBlank()) return
            viewModelScope.launch {
                @Suppress("TooGenericExceptionCaught")
                try {
                    val subfolder = prefsRepo.preferences.first().outputSubfolder
                    val stamp = System.currentTimeMillis() % 100_000
                    val fileName = "ocr_$stamp.txt"
                    val uri =
                        storage.saveBytes(
                            bytes = res.fullText.toByteArray(Charsets.UTF_8),
                            fileName = fileName,
                            mimeType = "text/plain",
                            category = OutputCategory.DOCUMENT,
                            subfolder = subfolder,
                        )
                    val now = System.currentTimeMillis()
                    jobDao.upsert(
                        JobEntity(
                            id = UUID.randomUUID().toString(),
                            tool = Tool.OCR,
                            status = JobStatus.DONE,
                            title = "OCR → $fileName",
                            inputJson = "{}",
                            optionsJson = "{}",
                            progress = 1f,
                            outputUrisJson = Json.encodeToString(listOf(uri.toString())),
                            outputSummary = "${res.wordCount} words · ${res.charCount} chars",
                            createdAt = now,
                            finishedAt = now,
                        ),
                    )
                    mutableState.update { it.copy(savedNotice = "Saved to Documents/$subfolder/$fileName") }
                } catch (e: Exception) {
                    mutableState.update { it.copy(error = e.message ?: "Could not save text file.") }
                }
            }
        }
    }

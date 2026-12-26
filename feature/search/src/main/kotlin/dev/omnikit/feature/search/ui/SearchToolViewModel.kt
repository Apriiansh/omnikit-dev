package dev.omnikit.feature.search.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.feature.search.data.MANUAL_SOURCE_ID
import dev.omnikit.feature.search.data.ManualFileSource
import dev.omnikit.feature.search.data.SearchChunkStore
import dev.omnikit.feature.search.data.SearchIndexMetadataStore
import dev.omnikit.feature.search.data.SearchResultItem
import dev.omnikit.feature.search.data.WatchedFolder
import dev.omnikit.feature.search.data.folderSourceId
import dev.omnikit.feature.search.engine.EmbeddingAvailability
import dev.omnikit.feature.search.engine.EmbeddingGateway
import dev.omnikit.feature.search.engine.IndexingProgress
import dev.omnikit.feature.search.engine.SearchIndexOrchestrator
import dev.omnikit.feature.search.engine.SearchResultMerger
import dev.omnikit.feature.search.worker.SearchWorkScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchMode {
    SEMANTIC,
    MODEL_DOWNLOADABLE,
    MODEL_DOWNLOADING,
    KEYWORD_ONLY,
}

data class SearchUiState(
    val query: String = "",
    val mode: SearchMode = SearchMode.KEYWORD_ONLY,
    val watchedFolders: List<WatchedFolder> = emptyList(),
    val manualFileCount: Int = 0,
    val indexedFileCount: Int = 0,
    val isIndexing: Boolean = false,
    val indexingProcessed: Int = 0,
    val indexingTotal: Int = 0,
    val isSearching: Boolean = false,
    val quotaPausedUntilMs: Long = 0L,
    val results: List<SearchResultItem> = emptyList(),
    val errorMessage: String? = null,
)

@HiltViewModel
class SearchToolViewModel
    @Inject
    constructor(
        private val metadataStore: SearchIndexMetadataStore,
        private val chunkStore: SearchChunkStore,
        private val embeddingGateway: EmbeddingGateway,
        private val orchestrator: SearchIndexOrchestrator,
        private val workScheduler: SearchWorkScheduler,
        private val permissionController: UriPermissionController,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(SearchUiState())
        val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

        private var activeModelSignature: String? = null
        private var activeOutputDimension: Int? = null
        private var searchJob: Job? = null

        init {
            observeMetadata()
            observeIndexingProgress()
            refreshModelAvailability()
        }

        fun onQueryChange(newQuery: String) {
            _uiState.update { it.copy(query = newQuery, errorMessage = null) }
            searchJob?.cancel()
            val trimmed = newQuery.trim()
            if (trimmed.isEmpty()) {
                _uiState.update { it.copy(results = emptyList(), isSearching = false) }
                return
            }
            searchJob =
                viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    executeSearch(trimmed)
                }
        }

        fun addWatchedFolder(
            treeUri: String,
            displayName: String,
        ) {
            viewModelScope.launch {
                val updated =
                    metadataStore.update { current ->
                        if (current.watchedFolders.any { it.treeUri == treeUri }) {
                            current
                        } else {
                            current.copy(
                                watchedFolders = current.watchedFolders + WatchedFolder(treeUri, displayName),
                            )
                        }
                    }
                workScheduler.syncPeriodicSchedule(hasWatchedFolders = updated.watchedFolders.isNotEmpty())
                workScheduler.scheduleImmediateSync()
            }
        }

        fun removeWatchedFolder(treeUri: String) {
            viewModelScope.launch {
                val updated =
                    orchestrator.withSyncLock {
                        val sourceId = folderSourceId(treeUri)
                        chunkStore.deleteBySourceId(sourceId)
                        metadataStore.update { current ->
                            current.copy(
                                watchedFolders = current.watchedFolders.filterNot { it.treeUri == treeUri },
                                fingerprints = current.fingerprints.filterValues { it.sourceId != sourceId },
                            )
                        }
                    }
                permissionController.releaseReadPermission(treeUri)
                workScheduler.syncPeriodicSchedule(hasWatchedFolders = updated.watchedFolders.isNotEmpty())
                rerunCurrentSearch()
            }
        }

        fun addManualFiles(files: List<ManualFileSource>) {
            if (files.isEmpty()) return
            viewModelScope.launch {
                metadataStore.update { current ->
                    val existingUris = current.manualFiles.map { it.fileUri }.toSet()
                    val additions = files.filterNot { it.fileUri in existingUris }
                    current.copy(manualFiles = current.manualFiles + additions)
                }
                workScheduler.scheduleImmediateSync()
            }
        }

        fun removeManualFiles() {
            viewModelScope.launch {
                val releasedUris =
                    orchestrator.withSyncLock {
                        val existingManualUris = metadataStore.current().manualFiles.map { it.fileUri }
                        chunkStore.deleteBySourceId(MANUAL_SOURCE_ID)
                        metadataStore.update { current ->
                            current.copy(
                                manualFiles = emptyList(),
                                fingerprints = current.fingerprints.filterValues { it.sourceId != MANUAL_SOURCE_ID },
                            )
                        }
                        existingManualUris
                    }
                releasedUris.forEach(permissionController::releaseReadPermission)
                rerunCurrentSearch()
            }
        }

        fun clearIndex() {
            viewModelScope.launch {
                val releasedUris =
                    orchestrator.withSyncLock {
                        val snapshot = metadataStore.current()
                        chunkStore.clearAll()
                        metadataStore.update { current ->
                            current.copy(
                                watchedFolders = emptyList(),
                                manualFiles = emptyList(),
                                fingerprints = emptyMap(),
                                modelSignature = null,
                                outputDimension = null,
                                quotaPausedUntilMs = 0L,
                            )
                        }
                        snapshot.watchedFolders.map { it.treeUri } + snapshot.manualFiles.map { it.fileUri }
                    }
                releasedUris.forEach(permissionController::releaseReadPermission)
                workScheduler.syncPeriodicSchedule(hasWatchedFolders = false)
                _uiState.update { it.copy(results = emptyList(), errorMessage = null) }
            }
        }

        fun triggerIndexNow() {
            workScheduler.scheduleImmediateSync()
        }

        @Suppress("TooGenericExceptionCaught")
        fun downloadModel() {
            viewModelScope.launch {
                _uiState.update { it.copy(mode = SearchMode.MODEL_DOWNLOADING, errorMessage = null) }
                try {
                    val info = embeddingGateway.downloadModel()
                    applyModelInfo(info)
                    if (info.availability == EmbeddingAvailability.AVAILABLE) {
                        workScheduler.scheduleImmediateSync()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            mode = SearchMode.KEYWORD_ONLY,
                            errorMessage = e.message ?: "Model download failed",
                        )
                    }
                }
            }
        }

        internal fun closeForTest() {
            onCleared()
        }

        override fun onCleared() {
            embeddingGateway.close()
            super.onCleared()
        }

        private fun observeMetadata() {
            viewModelScope.launch {
                metadataStore.metadata.collect { meta ->
                    _uiState.update { state ->
                        state.copy(
                            watchedFolders = meta.watchedFolders,
                            manualFileCount = meta.manualFiles.size,
                            indexedFileCount = meta.fingerprints.size,
                            quotaPausedUntilMs = meta.quotaPausedUntilMs,
                        )
                    }
                }
            }
        }

        private fun observeIndexingProgress() {
            viewModelScope.launch {
                orchestrator.progress.collect { progress: IndexingProgress ->
                    _uiState.update { state ->
                        state.copy(
                            isIndexing = progress.isRunning,
                            indexingProcessed = progress.processedFiles,
                            indexingTotal = progress.totalFiles,
                            errorMessage = progress.lastError ?: state.errorMessage,
                        )
                    }
                }
            }
        }

        private fun refreshModelAvailability() {
            viewModelScope.launch {
                val info = embeddingGateway.inspectAvailability()
                applyModelInfo(info)
            }
        }

        private fun applyModelInfo(info: dev.omnikit.feature.search.engine.EmbeddingModelInfo) {
            val mode =
                when (info.availability) {
                    EmbeddingAvailability.AVAILABLE -> SearchMode.SEMANTIC
                    EmbeddingAvailability.DOWNLOADABLE -> SearchMode.MODEL_DOWNLOADABLE
                    EmbeddingAvailability.DOWNLOADING -> SearchMode.MODEL_DOWNLOADING
                    EmbeddingAvailability.UNAVAILABLE -> SearchMode.KEYWORD_ONLY
                }
            activeModelSignature = info.modelSignature
            activeOutputDimension = info.outputDimension
            _uiState.update { it.copy(mode = mode) }
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun executeSearch(query: String) {
            _uiState.update { it.copy(isSearching = true, errorMessage = null) }
            try {
                val meta = metadataStore.current()
                val dimensionMatches =
                    activeOutputDimension == null || meta.outputDimension == activeOutputDimension
                val canRunSemantic =
                    _uiState.value.mode == SearchMode.SEMANTIC &&
                        meta.modelSignature != null &&
                        meta.modelSignature == activeModelSignature &&
                        dimensionMatches

                val semanticHits =
                    if (canRunSemantic) {
                        val embedded = embeddingGateway.embedQuery(query)
                        if (embedded != null) {
                            chunkStore.searchSemantic(embedded.values, embedded.modelSignature)
                        } else {
                            emptyList()
                        }
                    } else {
                        emptyList()
                    }
                val keywordHits = chunkStore.searchKeyword(query)
                val merged = SearchResultMerger.merge(semanticHits = semanticHits, keywordHits = keywordHits)
                _uiState.update { it.copy(results = merged, isSearching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = e.message ?: "Search failed",
                    )
                }
            }
        }

        private suspend fun rerunCurrentSearch() {
            val currentQuery = _uiState.value.query.trim()
            if (currentQuery.isNotEmpty()) {
                executeSearch(currentQuery)
            } else {
                _uiState.update { it.copy(results = emptyList()) }
            }
        }

        private companion object {
            const val SEARCH_DEBOUNCE_MS = 250L
        }
    }

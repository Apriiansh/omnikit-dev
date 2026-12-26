package dev.omnikit.feature.search.ui

import dev.omnikit.feature.search.data.DiscoveredFile
import dev.omnikit.feature.search.data.MANUAL_SOURCE_ID
import dev.omnikit.feature.search.data.ManualFileSource
import dev.omnikit.feature.search.data.SearchChunkRecord
import dev.omnikit.feature.search.data.SearchChunkStore
import dev.omnikit.feature.search.data.SearchHit
import dev.omnikit.feature.search.data.SearchIndexMetadata
import dev.omnikit.feature.search.data.SearchIndexMetadataStore
import dev.omnikit.feature.search.data.WatchedFolder
import dev.omnikit.feature.search.data.folderSourceId
import dev.omnikit.feature.search.engine.ContentExtractor
import dev.omnikit.feature.search.engine.EmbeddedVector
import dev.omnikit.feature.search.engine.EmbeddingAvailability
import dev.omnikit.feature.search.engine.EmbeddingGateway
import dev.omnikit.feature.search.engine.EmbeddingModelInfo
import dev.omnikit.feature.search.engine.ExtractedContent
import dev.omnikit.feature.search.engine.FileSourceScanner
import dev.omnikit.feature.search.engine.SearchIndexOrchestrator
import dev.omnikit.feature.search.worker.SearchWorkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchToolViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun onQueryChangeDebouncesAndMergesSemanticAndKeywordResults() =
        runTest(testDispatcher) {
            val metadataStore =
                VmFakeMetadataStore(
                    SearchIndexMetadata(
                        watchedFolders = listOf(WatchedFolder("tree://1", "Docs")),
                        modelSignature = "embedding_gemma_v2",
                        outputDimension = 256,
                    ),
                )
            val chunkStore =
                VmFakeChunkStore(
                    semanticHits =
                        listOf(
                            SearchHit(
                                "uri://pdf",
                                "folder:tree://1",
                                "parking.pdf",
                                "application/pdf",
                                "Terminal 3",
                                0.91,
                            ),
                        ),
                    keywordHits =
                        listOf(
                            SearchHit(
                                "uri://zip",
                                "folder:tree://1",
                                "parking.zip",
                                "application/zip",
                                "parking.zip",
                                null,
                            ),
                        ),
                )
            val gateway = VmFakeEmbeddingGateway(EmbeddingAvailability.AVAILABLE)
            val scheduler = VmFakeWorkScheduler()
            val vm = createViewModel(metadataStore, chunkStore, gateway, scheduler)
            advanceUntilIdle()

            vm.onQueryChange("airport parking")
            advanceTimeBy(300L)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(SearchMode.SEMANTIC, state.mode)
            assertEquals(2, state.results.size)
            assertEquals(91, state.results[0].matchPercent)
            assertNull(state.results[1].matchPercent)
        }

    @Test
    fun onQueryChangeUsesKeywordOnlyWhenAiCoreUnavailable() =
        runTest(testDispatcher) {
            val metadataStore =
                VmFakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("tree://1", "Docs"))),
                )
            val chunkStore =
                VmFakeChunkStore(
                    semanticHits =
                        listOf(
                            SearchHit("uri://sem", "folder:tree://1", "sem.pdf", "application/pdf", "x", 0.8),
                        ),
                    keywordHits =
                        listOf(
                            SearchHit("uri://kw", "folder:tree://1", "kw.pdf", "application/pdf", "hit", null),
                        ),
                )
            val gateway = VmFakeEmbeddingGateway(EmbeddingAvailability.UNAVAILABLE)
            val scheduler = VmFakeWorkScheduler()
            val vm = createViewModel(metadataStore, chunkStore, gateway, scheduler)
            advanceUntilIdle()

            vm.onQueryChange("kw")
            advanceTimeBy(300L)
            advanceUntilIdle()

            assertEquals(SearchMode.KEYWORD_ONLY, vm.uiState.value.mode)
            assertEquals(
                listOf("uri://kw"),
                vm.uiState.value.results
                    .map { it.fileUri },
            )
        }

    @Test
    fun addAndRemoveFolderUpdatesMetadataDeletesChunksAndTogglesPeriodicSync() =
        runTest(testDispatcher) {
            val metadataStore = VmFakeMetadataStore()
            val chunkStore = VmFakeChunkStore()
            val gateway = VmFakeEmbeddingGateway(EmbeddingAvailability.UNAVAILABLE)
            val scheduler = VmFakeWorkScheduler()
            val vm = createViewModel(metadataStore, chunkStore, gateway, scheduler)
            advanceUntilIdle()

            vm.addWatchedFolder("tree://downloads", "Downloads")
            advanceUntilIdle()

            assertEquals(1, metadataStore.current().watchedFolders.size)
            assertEquals(1, scheduler.immediateCalls)
            assertEquals(listOf(true), scheduler.periodicStates)

            vm.removeWatchedFolder("tree://downloads")
            advanceUntilIdle()

            assertTrue(metadataStore.current().watchedFolders.isEmpty())
            assertTrue(folderSourceId("tree://downloads") in chunkStore.deletedSourceIds)
            assertEquals(listOf(true, false), scheduler.periodicStates)
        }

    @Test
    fun removeManualFilesAndClearIndexCleanStoreAndCancelPeriodicWork() =
        runTest(testDispatcher) {
            val metadataStore =
                VmFakeMetadataStore(
                    SearchIndexMetadata(
                        watchedFolders = listOf(WatchedFolder("tree://1", "Docs")),
                        manualFiles =
                            listOf(
                                ManualFileSource("uri://f1", "a.pdf", "application/pdf", 10L, 100L),
                            ),
                    ),
                )
            val chunkStore = VmFakeChunkStore()
            val gateway = VmFakeEmbeddingGateway(EmbeddingAvailability.UNAVAILABLE)
            val scheduler = VmFakeWorkScheduler()
            val permissions = VmFakePermissionController()
            val vm = createViewModel(metadataStore, chunkStore, gateway, scheduler, permissions)
            advanceUntilIdle()

            vm.removeManualFiles()
            advanceUntilIdle()

            assertTrue(metadataStore.current().manualFiles.isEmpty())
            assertTrue(MANUAL_SOURCE_ID in chunkStore.deletedSourceIds)
            assertTrue("uri://f1" in permissions.releasedUris)

            vm.clearIndex()
            advanceUntilIdle()

            assertTrue(metadataStore.current().watchedFolders.isEmpty())
            assertEquals(1, chunkStore.clearAllCalls)
            assertFalse(scheduler.periodicStates.last())
            assertTrue("tree://1" in permissions.releasedUris)
        }

    @Test
    fun onQueryChangeFallsBackToKeywordWhenOutputDimensionDiffersFromIndex() =
        runTest(testDispatcher) {
            val metadataStore =
                VmFakeMetadataStore(
                    SearchIndexMetadata(
                        watchedFolders = listOf(WatchedFolder("tree://1", "Docs")),
                        modelSignature = "embedding_gemma_v2",
                        outputDimension = 768,
                    ),
                )
            val chunkStore =
                VmFakeChunkStore(
                    semanticHits =
                        listOf(
                            SearchHit("uri://sem", "folder:tree://1", "sem.pdf", "application/pdf", "x", 0.9),
                        ),
                    keywordHits =
                        listOf(
                            SearchHit("uri://kw", "folder:tree://1", "kw.pdf", "application/pdf", "hit", null),
                        ),
                )
            val gateway = VmFakeEmbeddingGateway(EmbeddingAvailability.AVAILABLE, outputDimension = 256)
            val scheduler = VmFakeWorkScheduler()
            val vm = createViewModel(metadataStore, chunkStore, gateway, scheduler)
            advanceUntilIdle()

            vm.onQueryChange("kw")
            advanceTimeBy(300L)
            advanceUntilIdle()

            val uris = vm.uiState.value.results.map { it.fileUri }
            assertEquals(listOf("uri://kw"), uris)
        }

    @Test
    fun downloadModelTriggersImmediateSyncAndOnClearedClosesGateway() =
        runTest(testDispatcher) {
            val metadataStore =
                VmFakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("tree://1", "Docs"))),
                )
            val chunkStore = VmFakeChunkStore()
            val gateway = VmFakeEmbeddingGateway(EmbeddingAvailability.DOWNLOADABLE)
            val scheduler = VmFakeWorkScheduler()
            val vm = createViewModel(metadataStore, chunkStore, gateway, scheduler)
            advanceUntilIdle()
            assertEquals(SearchMode.MODEL_DOWNLOADABLE, vm.uiState.value.mode)

            vm.downloadModel()
            advanceUntilIdle()

            assertEquals(SearchMode.SEMANTIC, vm.uiState.value.mode)
            assertEquals(1, scheduler.immediateCalls)

            vm.closeForTest()
            assertEquals(1, gateway.closeCalls)
        }

    private fun createViewModel(
        metadataStore: SearchIndexMetadataStore,
        chunkStore: SearchChunkStore,
        gateway: EmbeddingGateway,
        scheduler: SearchWorkScheduler,
        permissionController: UriPermissionController = VmFakePermissionController(),
    ): SearchToolViewModel {
        val orchestrator =
            SearchIndexOrchestrator(
                metadataStore = metadataStore,
                chunkStore = chunkStore,
                embeddingGateway = gateway,
                fileScanner =
                    object : FileSourceScanner {
                        override suspend fun scan(
                            watchedFolders: List<WatchedFolder>,
                            manualFiles: List<ManualFileSource>,
                        ): List<DiscoveredFile> = emptyList()
                    },
                contentExtractor =
                    object : ContentExtractor {
                        override suspend fun extract(file: DiscoveredFile): ExtractedContent =
                            ExtractedContent(file.displayName, false)
                    },
            )
        return SearchToolViewModel(
            metadataStore = metadataStore,
            chunkStore = chunkStore,
            embeddingGateway = gateway,
            orchestrator = orchestrator,
            workScheduler = scheduler,
            permissionController = permissionController,
        )
    }
}

private class VmFakeMetadataStore(
    initial: SearchIndexMetadata = SearchIndexMetadata(),
) : SearchIndexMetadataStore {
    private val state = MutableStateFlow(initial)

    override val metadata: Flow<SearchIndexMetadata> = state

    override suspend fun current(): SearchIndexMetadata = state.value

    override suspend fun update(transform: (SearchIndexMetadata) -> SearchIndexMetadata): SearchIndexMetadata {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

private class VmFakeChunkStore(
    private val semanticHits: List<SearchHit> = emptyList(),
    private val keywordHits: List<SearchHit> = emptyList(),
) : SearchChunkStore {
    val deletedSourceIds = mutableListOf<String>()
    var clearAllCalls = 0

    override suspend fun upsertFileChunks(
        fileUri: String,
        chunks: List<SearchChunkRecord>,
    ) = Unit

    override suspend fun deleteByFileUris(fileUris: Collection<String>) = Unit

    override suspend fun deleteBySourceId(sourceId: String) {
        deletedSourceIds.add(sourceId)
    }

    override suspend fun clearAll() {
        clearAllCalls += 1
    }

    override suspend fun searchSemantic(
        queryVector: FloatArray,
        modelSignature: String,
        limit: Int,
    ): List<SearchHit> = semanticHits

    override suspend fun searchKeyword(
        query: String,
        limit: Int,
    ): List<SearchHit> = keywordHits
}

private class VmFakeEmbeddingGateway(
    private var availability: EmbeddingAvailability,
    private val outputDimension: Int = 256,
) : EmbeddingGateway {
    var closeCalls = 0

    override suspend fun inspectAvailability(): EmbeddingModelInfo =
        EmbeddingModelInfo(
            availability = availability,
            modelSignature = if (availability == EmbeddingAvailability.AVAILABLE) "embedding_gemma_v2" else null,
            outputDimension = if (availability == EmbeddingAvailability.AVAILABLE) outputDimension else null,
        )

    override suspend fun downloadModel(onProgress: (Long) -> Unit): EmbeddingModelInfo {
        availability = EmbeddingAvailability.AVAILABLE
        return inspectAvailability()
    }

    override suspend fun embedDocument(
        text: String,
        title: String?,
        imageUri: String?,
    ): EmbeddedVector? = null

    override suspend fun embedQuery(query: String): EmbeddedVector? =
        if (availability == EmbeddingAvailability.AVAILABLE) {
            EmbeddedVector(FloatArray(256) { 0.1f }, "embedding_gemma_v2", 256)
        } else {
            null
        }

    override fun close() {
        closeCalls += 1
    }
}

private class VmFakeWorkScheduler : SearchWorkScheduler {
    var immediateCalls = 0
    val periodicStates = mutableListOf<Boolean>()
    val retryDelays = mutableListOf<Long>()

    override fun scheduleImmediateSync() {
        immediateCalls += 1
    }

    override fun syncPeriodicSchedule(hasWatchedFolders: Boolean) {
        periodicStates.add(hasWatchedFolders)
    }

    override fun scheduleDelayedRetry(delayMs: Long) {
        retryDelays.add(delayMs)
    }
}

private class VmFakePermissionController : UriPermissionController {
    val releasedUris = mutableListOf<String>()

    override fun releaseReadPermission(uriString: String) {
        releasedUris.add(uriString)
    }
}

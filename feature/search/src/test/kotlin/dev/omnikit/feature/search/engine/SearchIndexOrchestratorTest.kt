package dev.omnikit.feature.search.engine

import dev.omnikit.feature.search.data.DiscoveredFile
import dev.omnikit.feature.search.data.SearchChunkRecord
import dev.omnikit.feature.search.data.SearchChunkStore
import dev.omnikit.feature.search.data.SearchHit
import dev.omnikit.feature.search.data.SearchIndexMetadata
import dev.omnikit.feature.search.data.SearchIndexMetadataStore
import dev.omnikit.feature.search.data.WatchedFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexOrchestratorTest {
    private val pdfFile =
        DiscoveredFile(
            fileUri = "uri://pdf1",
            sourceId = "folder:1",
            displayName = "receipt.pdf",
            mimeType = "application/pdf",
            lastModified = 100L,
            size = 500L,
        )
    private val zipFile =
        DiscoveredFile(
            fileUri = "uri://zip1",
            sourceId = "folder:1",
            displayName = "archive.zip",
            mimeType = "application/zip",
            lastModified = 100L,
            size = 900L,
        )
    private val txtFile =
        DiscoveredFile(
            fileUri = "uri://txt1",
            sourceId = "folder:1",
            displayName = "notes.txt",
            mimeType = "text/plain",
            lastModified = 100L,
            size = 200L,
        )

    @Test
    fun syncAllEmbedsSupportedFilesAndSkipsEmbeddingsForFilenameOnlyFiles() =
        runTest {
            val metadataStore =
                FakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("1", "Docs"))),
                )
            val chunkStore = FakeChunkStore()
            val gateway = FakeEmbeddingGateway(available = true)
            val orchestrator =
                SearchIndexOrchestrator(
                    metadataStore = metadataStore,
                    chunkStore = chunkStore,
                    embeddingGateway = gateway,
                    fileScanner = FakeScanner(listOf(pdfFile, zipFile)),
                    contentExtractor =
                        FakeExtractor(
                            mapOf(
                                pdfFile.fileUri to ExtractedContent("Airport parking receipt", isEmbeddable = true),
                                zipFile.fileUri to ExtractedContent("archive.zip", isEmbeddable = false),
                            ),
                        ),
                )

            val outcome = orchestrator.syncAll(nowMs = 1_000L)

            assertTrue(outcome is SyncOutcome.Completed)
            assertEquals(1, gateway.embedDocumentCalls)
            assertTrue(chunkStore.chunksByUri[pdfFile.fileUri]?.first()?.embedding != null)
            assertNull(chunkStore.chunksByUri[zipFile.fileUri]?.first()?.embedding)
            val saved = metadataStore.current()
            assertEquals("embedding_gemma_v2", saved.modelSignature)
            assertEquals(256, saved.outputDimension)
            assertEquals(2, saved.fingerprints.size)
        }

    @Test
    fun syncAllSkipsUnchangedFilesAndDeletesRemovedFiles() =
        runTest {
            val metadataStore =
                FakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("1", "Docs"))),
                )
            val chunkStore = FakeChunkStore()
            val gateway = FakeEmbeddingGateway(available = true)
            val scanner = FakeScanner(listOf(pdfFile, txtFile))
            val extractor =
                FakeExtractor(
                    mapOf(
                        pdfFile.fileUri to ExtractedContent("Receipt body", isEmbeddable = true),
                        txtFile.fileUri to ExtractedContent("Notes body", isEmbeddable = true),
                    ),
                )
            val orchestrator = SearchIndexOrchestrator(metadataStore, chunkStore, gateway, scanner, extractor)

            orchestrator.syncAll(nowMs = 1_000L)
            assertEquals(2, gateway.embedDocumentCalls)

            scanner.files = listOf(pdfFile)
            orchestrator.syncAll(nowMs = 2_000L)

            assertEquals(2, gateway.embedDocumentCalls)
            assertFalse(chunkStore.chunksByUri.containsKey(txtFile.fileUri))
            assertFalse(metadataStore.current().fingerprints.containsKey(txtFile.fileUri))
        }

    @Test
    fun syncAllWipesAndRebuildsStoreWhenModelSignatureChanges() =
        runTest {
            val metadataStore =
                FakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("1", "Docs"))),
                )
            val chunkStore = FakeChunkStore()
            val gateway = FakeEmbeddingGateway(available = true, signature = "embedding_gemma_v1")
            val orchestrator =
                SearchIndexOrchestrator(
                    metadataStore = metadataStore,
                    chunkStore = chunkStore,
                    embeddingGateway = gateway,
                    fileScanner = FakeScanner(listOf(pdfFile)),
                    contentExtractor = FakeExtractor(mapOf(pdfFile.fileUri to ExtractedContent("Body", true))),
                )

            orchestrator.syncAll(nowMs = 1_000L)
            assertEquals(0, chunkStore.clearAllCalls)

            gateway.signature = "embedding_gemma_v2"
            orchestrator.syncAll(nowMs = 2_000L)

            assertEquals(1, chunkStore.clearAllCalls)
            assertEquals("embedding_gemma_v2", metadataStore.current().modelSignature)
        }

    @Test
    fun syncAllStopsImmediatelyOnQuotaExceededAndLeavesSkippedFilesOutOfFingerprints() =
        runTest {
            val metadataStore =
                FakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("1", "Docs"))),
                )
            val chunkStore = FakeChunkStore()
            val gateway = FakeEmbeddingGateway(available = true, failOnCallIndex = 2, quotaDelayMs = 600_000L)
            val orchestrator =
                SearchIndexOrchestrator(
                    metadataStore = metadataStore,
                    chunkStore = chunkStore,
                    embeddingGateway = gateway,
                    fileScanner = FakeScanner(listOf(pdfFile, txtFile)),
                    contentExtractor =
                        FakeExtractor(
                            mapOf(
                                pdfFile.fileUri to ExtractedContent("First file", true),
                                txtFile.fileUri to ExtractedContent("Second file", true),
                            ),
                        ),
                )

            val outcome = orchestrator.syncAll(nowMs = 5_000L)

            assertTrue(outcome is SyncOutcome.QuotaPaused)
            assertEquals(600_000L, (outcome as SyncOutcome.QuotaPaused).retryDelayMs)
            val saved = metadataStore.current()
            assertEquals(605_000L, saved.quotaPausedUntilMs)
            assertTrue(saved.fingerprints.containsKey(pdfFile.fileUri))
            assertFalse(saved.fingerprints.containsKey(txtFile.fileUri))
            assertFalse(chunkStore.chunksByUri.containsKey(txtFile.fileUri))
        }

    @Test
    fun syncAllStoresKeywordOnlyChunksWhenAiCoreUnavailable() =
        runTest {
            val metadataStore =
                FakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("1", "Docs"))),
                )
            val chunkStore = FakeChunkStore()
            val gateway = FakeEmbeddingGateway(available = false)
            val orchestrator =
                SearchIndexOrchestrator(
                    metadataStore = metadataStore,
                    chunkStore = chunkStore,
                    embeddingGateway = gateway,
                    fileScanner = FakeScanner(listOf(pdfFile)),
                    contentExtractor = FakeExtractor(mapOf(pdfFile.fileUri to ExtractedContent("Receipt", true))),
                )

            val outcome = orchestrator.syncAll(nowMs = 1_000L)

            assertTrue(outcome is SyncOutcome.Completed)
            assertEquals(0, gateway.embedDocumentCalls)
            assertNull(chunkStore.chunksByUri[pdfFile.fileUri]?.first()?.embedding)
            assertNull(metadataStore.current().modelSignature)
        }

    @Test
    fun syncAllFallsBackToKeywordOnlyWithoutRebuildLoopWhenModelIsDeprecated() =
        runTest {
            val metadataStore =
                FakeMetadataStore(
                    SearchIndexMetadata(watchedFolders = listOf(WatchedFolder("1", "Docs"))),
                )
            val chunkStore = FakeChunkStore()
            val gateway = FakeEmbeddingGateway(available = true, deprecated = false)
            val orchestrator =
                SearchIndexOrchestrator(
                    metadataStore = metadataStore,
                    chunkStore = chunkStore,
                    embeddingGateway = gateway,
                    fileScanner = FakeScanner(listOf(pdfFile)),
                    contentExtractor = FakeExtractor(mapOf(pdfFile.fileUri to ExtractedContent("Receipt", true))),
                )

            orchestrator.syncAll(nowMs = 1_000L)
            assertEquals(1, gateway.embedDocumentCalls)

            gateway.deprecated = true
            orchestrator.syncAll(nowMs = 2_000L)
            assertEquals(1, chunkStore.clearAllCalls)
            assertEquals(1, gateway.embedDocumentCalls)
            assertNull(metadataStore.current().modelSignature)

            // Second sync while still deprecated must NOT wipe or rebuild again.
            orchestrator.syncAll(nowMs = 3_000L)
            assertEquals(1, chunkStore.clearAllCalls)
            assertEquals(1, gateway.embedDocumentCalls)
        }
}

private class FakeMetadataStore(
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

private class FakeChunkStore : SearchChunkStore {
    val chunksByUri = LinkedHashMap<String, List<SearchChunkRecord>>()
    var clearAllCalls = 0

    override suspend fun upsertFileChunks(
        fileUri: String,
        chunks: List<SearchChunkRecord>,
    ) {
        chunksByUri[fileUri] = chunks
    }

    override suspend fun deleteByFileUris(fileUris: Collection<String>) {
        fileUris.forEach { chunksByUri.remove(it) }
    }

    override suspend fun deleteBySourceId(sourceId: String) {
        val toRemove = chunksByUri.filterValues { list -> list.any { it.sourceId == sourceId } }.keys.toList()
        toRemove.forEach { chunksByUri.remove(it) }
    }

    override suspend fun clearAll() {
        clearAllCalls += 1
        chunksByUri.clear()
    }

    override suspend fun searchSemantic(
        queryVector: FloatArray,
        modelSignature: String,
        limit: Int,
    ): List<SearchHit> = emptyList()

    override suspend fun searchKeyword(
        query: String,
        limit: Int,
    ): List<SearchHit> = emptyList()
}

private class FakeEmbeddingGateway(
    private val available: Boolean,
    var signature: String = "embedding_gemma_v2",
    private val dimension: Int = 256,
    private val failOnCallIndex: Int = -1,
    private val quotaDelayMs: Long = 3_600_000L,
    var deprecated: Boolean = false,
) : EmbeddingGateway {
    var embedDocumentCalls = 0

    override suspend fun inspectAvailability(): EmbeddingModelInfo =
        if (available) {
            EmbeddingModelInfo(
                availability = EmbeddingAvailability.AVAILABLE,
                modelSignature = signature,
                outputDimension = dimension,
                isDeprecated = deprecated,
            )
        } else {
            EmbeddingModelInfo(availability = EmbeddingAvailability.UNAVAILABLE)
        }

    override suspend fun downloadModel(onProgress: (Long) -> Unit): EmbeddingModelInfo = inspectAvailability()

    override suspend fun embedDocument(
        text: String,
        title: String?,
        imageUri: String?,
    ): EmbeddedVector? {
        if (!available) return null
        embedDocumentCalls += 1
        if (embedDocumentCalls == failOnCallIndex) {
            throw EmbeddingQuotaExceededException(quotaDelayMs)
        }
        return EmbeddedVector(FloatArray(dimension) { 0.1f }, signature, dimension)
    }

    override suspend fun embedQuery(query: String): EmbeddedVector? =
        if (available) EmbeddedVector(FloatArray(dimension) { 0.1f }, signature, dimension) else null

    override fun close() = Unit
}

private class FakeScanner(
    var files: List<DiscoveredFile>,
) : FileSourceScanner {
    override suspend fun scan(
        watchedFolders: List<WatchedFolder>,
        manualFiles: List<dev.omnikit.feature.search.data.ManualFileSource>,
    ): List<DiscoveredFile> = files
}

private class FakeExtractor(
    private val map: Map<String, ExtractedContent>,
) : ContentExtractor {
    override suspend fun extract(file: DiscoveredFile): ExtractedContent =
        map[file.fileUri] ?: ExtractedContent(file.displayName, isEmbeddable = false)
}

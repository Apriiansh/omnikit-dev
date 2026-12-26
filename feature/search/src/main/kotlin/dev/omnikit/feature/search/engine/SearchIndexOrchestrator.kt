package dev.omnikit.feature.search.engine

import dev.omnikit.feature.search.data.DiscoveredFile
import dev.omnikit.feature.search.data.IndexedFileFingerprint
import dev.omnikit.feature.search.data.SearchChunkRecord
import dev.omnikit.feature.search.data.SearchChunkStore
import dev.omnikit.feature.search.data.SearchIndexMetadataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class IndexingProgress(
    val isRunning: Boolean = false,
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val lastError: String? = null,
)

sealed interface SyncOutcome {
    data class Completed(
        val indexedFiles: Int,
        val deletedFiles: Int,
    ) : SyncOutcome

    data class QuotaPaused(
        val retryDelayMs: Long,
        val indexedFilesBeforePause: Int,
    ) : SyncOutcome
}

@Singleton
class SearchIndexOrchestrator
    @Inject
    constructor(
        private val metadataStore: SearchIndexMetadataStore,
        private val chunkStore: SearchChunkStore,
        private val embeddingGateway: EmbeddingGateway,
        private val fileScanner: FileSourceScanner,
        private val contentExtractor: ContentExtractor,
    ) {
        private val syncMutex = Mutex()
        private val _progress = MutableStateFlow(IndexingProgress())
        val progress: StateFlow<IndexingProgress> = _progress.asStateFlow()

        suspend fun <T> withSyncLock(block: suspend () -> T): T = syncMutex.withLock { block() }

        suspend fun syncAll(nowMs: Long = System.currentTimeMillis()): SyncOutcome =
            syncMutex.withLock {
                val current = metadataStore.current()
                val discovered = fileScanner.scan(current.watchedFolders, current.manualFiles)
                val modelInfo = embeddingGateway.inspectAvailability()
                val useSemantic =
                    modelInfo.availability == EmbeddingAvailability.AVAILABLE && !modelInfo.isDeprecated
                val activeSignature = if (useSemantic) modelInfo.modelSignature else null
                val activeDimension = if (useSemantic) modelInfo.outputDimension else null

                val plan =
                    SearchIndexDiffPlanner.plan(
                        current = current,
                        discovered = discovered,
                        activeSignature = activeSignature,
                        activeDimension = activeDimension,
                        modelDeprecated = modelInfo.isDeprecated,
                    )

                _progress.value =
                    IndexingProgress(
                        isRunning = true,
                        processedFiles = 0,
                        totalFiles = plan.filesToIndex.size,
                    )

                val updatedFingerprints = prepareStoreForPlan(current, plan, activeSignature, activeDimension)
                executeIndexBatch(
                    plan = plan,
                    useSemantic = useSemantic,
                    updatedFingerprints = updatedFingerprints,
                    initialSignature = activeSignature,
                    initialDimension = activeDimension,
                    nowMs = nowMs,
                )
            }

        private suspend fun executeIndexBatch(
            plan: IndexPlan,
            useSemantic: Boolean,
            updatedFingerprints: MutableMap<String, IndexedFileFingerprint>,
            initialSignature: String?,
            initialDimension: Int?,
            nowMs: Long,
        ): SyncOutcome {
            var indexedCount = 0
            var resolvedSignature = initialSignature
            var resolvedDimension = initialDimension

            return try {
                for (file in plan.filesToIndex) {
                    val outcome = indexSingleFile(file, useSemantic)
                    if (outcome.modelSignature != null) {
                        resolvedSignature = outcome.modelSignature
                        resolvedDimension = outcome.outputDimension
                    }
                    updatedFingerprints[file.fileUri] =
                        IndexedFileFingerprint(
                            fileUri = file.fileUri,
                            sourceId = file.sourceId,
                            lastModified = file.lastModified,
                            size = file.size,
                            hasEmbeddings = outcome.hasEmbeddings,
                        )
                    indexedCount += 1
                    _progress.value =
                        IndexingProgress(
                            isRunning = true,
                            processedFiles = indexedCount,
                            totalFiles = plan.filesToIndex.size,
                        )
                }

                persistProgress(updatedFingerprints, resolvedSignature, resolvedDimension, 0L)
                _progress.value =
                    IndexingProgress(
                        isRunning = false,
                        processedFiles = indexedCount,
                        totalFiles = indexedCount,
                    )
                SyncOutcome.Completed(indexedFiles = indexedCount, deletedFiles = plan.fileUrisToDelete.size)
            } catch (e: CancellationException) {
                _progress.value = IndexingProgress(isRunning = false)
                throw e
            } catch (e: EmbeddingQuotaExceededException) {
                persistProgress(updatedFingerprints, resolvedSignature, resolvedDimension, nowMs + e.retryDelayMs)
                _progress.value =
                    IndexingProgress(
                        isRunning = false,
                        processedFiles = indexedCount,
                        totalFiles = plan.filesToIndex.size,
                        lastError = "Paused by device battery quota",
                    )
                SyncOutcome.QuotaPaused(retryDelayMs = e.retryDelayMs, indexedFilesBeforePause = indexedCount)
            }
        }

        private suspend fun prepareStoreForPlan(
            current: dev.omnikit.feature.search.data.SearchIndexMetadata,
            plan: IndexPlan,
            activeSignature: String?,
            activeDimension: Int?,
        ): MutableMap<String, IndexedFileFingerprint> {
            val fingerprints = current.fingerprints.toMutableMap()
            if (plan.requiresFullRebuild) {
                chunkStore.clearAll()
                fingerprints.clear()
                persistProgress(
                    fingerprints = fingerprints,
                    modelSignature = activeSignature,
                    outputDimension = activeDimension,
                    quotaPausedUntilMs = current.quotaPausedUntilMs,
                )
            } else if (plan.fileUrisToDelete.isNotEmpty()) {
                chunkStore.deleteByFileUris(plan.fileUrisToDelete)
                plan.fileUrisToDelete.forEach { fingerprints.remove(it) }
            }
            return fingerprints
        }

        private suspend fun indexSingleFile(
            file: DiscoveredFile,
            useSemantic: Boolean,
        ): SingleFileOutcome {
            val extracted = contentExtractor.extract(file)
            val rawChunks = SearchTextChunker.chunk(extracted.text).ifEmpty { listOf(file.displayName) }
            val records = mutableListOf<SearchChunkRecord>()
            var lastSignature: String? = null
            var lastDimension: Int? = null
            var hasEmbeddings = false

            for ((index, chunkText) in rawChunks.withIndex()) {
                val vector =
                    if (useSemantic && extracted.isEmbeddable) {
                        val imageForChunk = if (index == 0) extracted.imageUriForMultimodal else null
                        embeddingGateway.embedDocument(
                            text = chunkText,
                            title = file.displayName,
                            imageUri = imageForChunk,
                        )
                    } else {
                        null
                    }
                if (vector != null) {
                    hasEmbeddings = true
                    lastSignature = vector.modelSignature
                    lastDimension = vector.outputDimension
                }
                records.add(
                    SearchChunkRecord(
                        id = buildChunkId(file.fileUri, index),
                        fileUri = file.fileUri,
                        sourceId = file.sourceId,
                        fileName = file.displayName,
                        mimeType = file.mimeType,
                        snippet = chunkText,
                        chunkIndex = index.toLong(),
                        lastModified = file.lastModified,
                        embedding = vector?.values,
                        modelSignature = vector?.modelSignature,
                    ),
                )
            }

            chunkStore.upsertFileChunks(file.fileUri, records)
            return SingleFileOutcome(
                hasEmbeddings = hasEmbeddings,
                modelSignature = lastSignature,
                outputDimension = lastDimension,
            )
        }

        private suspend fun persistProgress(
            fingerprints: Map<String, IndexedFileFingerprint>,
            modelSignature: String?,
            outputDimension: Int?,
            quotaPausedUntilMs: Long,
        ) {
            metadataStore.update { current ->
                current.copy(
                    fingerprints = fingerprints.toMap(),
                    modelSignature = modelSignature,
                    outputDimension = outputDimension,
                    quotaPausedUntilMs = quotaPausedUntilMs,
                )
            }
        }

        private fun buildChunkId(
            fileUri: String,
            chunkIndex: Int,
        ): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(fileUri.toByteArray(Charsets.UTF_8))
            val hash = digest.take(CHUNK_HASH_BYTES).joinToString("") { "%02x".format(it) }
            return "${hash}_$chunkIndex"
        }

        private data class SingleFileOutcome(
            val hasEmbeddings: Boolean,
            val modelSignature: String?,
            val outputDimension: Int?,
        )

        private companion object {
            const val CHUNK_HASH_BYTES = 12
        }
    }

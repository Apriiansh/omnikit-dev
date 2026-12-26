package dev.omnikit.feature.search.data

import android.content.Context
import androidx.appsearch.app.AppSearchSchema
import androidx.appsearch.app.AppSearchSchema.EmbeddingPropertyConfig
import androidx.appsearch.app.AppSearchSchema.LongPropertyConfig
import androidx.appsearch.app.AppSearchSchema.PropertyConfig
import androidx.appsearch.app.AppSearchSchema.StringPropertyConfig
import androidx.appsearch.app.AppSearchSession
import androidx.appsearch.app.EmbeddingVector
import androidx.appsearch.app.Features
import androidx.appsearch.app.GenericDocument
import androidx.appsearch.app.PutDocumentsRequest
import androidx.appsearch.app.SearchSpec
import androidx.appsearch.app.SetSchemaRequest
import androidx.appsearch.localstorage.LocalStorage
import androidx.concurrent.futures.await
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSearchChunkStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SearchChunkStore {
        private val sessionMutex = Mutex()
        private var session: AppSearchSession? = null

        override suspend fun upsertFileChunks(
            fileUri: String,
            chunks: List<SearchChunkRecord>,
        ) = withContext(Dispatchers.IO) {
            deleteByFileUris(listOf(fileUri))
            if (chunks.isEmpty()) return@withContext
            val activeSession = getOrCreateSession()
            val documents = chunks.map(::toGenericDocument)
            val request =
                PutDocumentsRequest
                    .Builder()
                    .addGenericDocuments(documents)
                    .build()
            activeSession.putAsync(request).await()
            activeSession.requestFlushAsync().await()
            Unit
        }

        override suspend fun deleteByFileUris(fileUris: Collection<String>) =
            withContext(Dispatchers.IO) {
                if (fileUris.isEmpty()) return@withContext
                val activeSession = getOrCreateSession()
                val spec = verbatimSearchSpec(activeSession)
                for (uri in fileUris) {
                    val escaped = escapeQueryLiteral(uri)
                    activeSession.removeAsync("$PROP_FILE_URI:\"$escaped\"", spec).await()
                }
                activeSession.requestFlushAsync().await()
                Unit
            }

        override suspend fun deleteBySourceId(sourceId: String) =
            withContext(Dispatchers.IO) {
                val activeSession = getOrCreateSession()
                val escaped = escapeQueryLiteral(sourceId)
                val spec = verbatimSearchSpec(activeSession)
                activeSession.removeAsync("$PROP_SOURCE_ID:\"$escaped\"", spec).await()
                activeSession.requestFlushAsync().await()
                Unit
            }

        override suspend fun clearAll() =
            withContext(Dispatchers.IO) {
                val activeSession = getOrCreateSession()
                val spec = baseSearchSpec().build()
                activeSession.removeAsync("", spec).await()
                activeSession.requestFlushAsync().await()
                Unit
            }

        override suspend fun searchSemantic(
            queryVector: FloatArray,
            modelSignature: String,
            limit: Int,
        ): List<SearchHit> =
            withContext(Dispatchers.IO) {
                val activeSession = getOrCreateSession()
                val spec =
                    baseSearchSpec()
                        .setResultCountPerPage(limit)
                        .setListFilterQueryLanguageEnabled(true)
                        .addEmbeddingParameters(EmbeddingVector(queryVector, modelSignature))
                        .setDefaultEmbeddingSearchMetricType(
                            SearchSpec.EMBEDDING_SEARCH_METRIC_TYPE_COSINE,
                        ).setRankingStrategy(SearchSpec.RANKING_STRATEGY_ADVANCED_RANKING_EXPRESSION)
                        .setRankingStrategy("sum(this.matchedSemanticScores(getEmbeddingParameter(0)))")
                        .build()
                val query = "semanticSearch(getEmbeddingParameter(0), $MIN_SEMANTIC_SCORE)"
                val results = activeSession.search(query, spec)
                try {
                    val page = results.nextPageAsync.await()
                    page.map { result -> toSearchHit(result.genericDocument, result.rankingSignal) }
                } finally {
                    results.close()
                }
            }

        override suspend fun searchKeyword(
            query: String,
            limit: Int,
        ): List<SearchHit> =
            withContext(Dispatchers.IO) {
                val trimmed = query.trim()
                if (trimmed.isEmpty()) return@withContext emptyList()
                val activeSession = getOrCreateSession()
                val supportsListFilter =
                    activeSession.features.isFeatureSupported(Features.LIST_FILTER_QUERY_LANGUAGE)
                val specBuilder =
                    baseSearchSpec()
                        .setResultCountPerPage(limit)
                        .setTermMatch(SearchSpec.TERM_MATCH_PREFIX)
                        .addFilterProperties(SCHEMA_TYPE, listOf(PROP_FILE_NAME, PROP_SNIPPET))
                val effectiveQuery =
                    if (supportsListFilter) {
                        specBuilder
                            .setListFilterQueryLanguageEnabled(true)
                            .addSearchStringParameters(trimmed)
                        "getSearchStringParameter(0)"
                    } else {
                        sanitizeKeywordQuery(trimmed)
                    }
                if (effectiveQuery.isEmpty()) return@withContext emptyList()
                val results = activeSession.search(effectiveQuery, specBuilder.build())
                try {
                    val page = results.nextPageAsync.await()
                    page.map { result -> toSearchHit(result.genericDocument, null) }
                } finally {
                    results.close()
                }
            }

        private suspend fun getOrCreateSession(): AppSearchSession =
            sessionMutex.withLock {
                session?.let { return@withLock it }
                val searchContext =
                    LocalStorage
                        .SearchContext
                        .Builder(context, DB_NAME)
                        .build()
                val created = LocalStorage.createSearchSessionAsync(searchContext).await()
                val schemaRequest =
                    SetSchemaRequest
                        .Builder()
                        .addSchemas(buildSchema())
                        .setForceOverride(true)
                        .build()
                created.setSchemaAsync(schemaRequest).await()
                session = created
                created
            }

        private fun buildSchema(): AppSearchSchema =
            AppSearchSchema
                .Builder(SCHEMA_TYPE)
                .addProperty(
                    StringPropertyConfig
                        .Builder(PROP_FILE_URI)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(StringPropertyConfig.INDEXING_TYPE_EXACT_TERMS)
                        .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_VERBATIM)
                        .build(),
                ).addProperty(
                    StringPropertyConfig
                        .Builder(PROP_SOURCE_ID)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(StringPropertyConfig.INDEXING_TYPE_EXACT_TERMS)
                        .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_VERBATIM)
                        .build(),
                ).addProperty(
                    StringPropertyConfig
                        .Builder(PROP_FILE_NAME)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
                        .build(),
                ).addProperty(
                    StringPropertyConfig
                        .Builder(PROP_MIME_TYPE)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(StringPropertyConfig.INDEXING_TYPE_EXACT_TERMS)
                        .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_VERBATIM)
                        .build(),
                ).addProperty(
                    StringPropertyConfig
                        .Builder(PROP_SNIPPET)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
                        .build(),
                ).addProperty(
                    LongPropertyConfig
                        .Builder(PROP_CHUNK_INDEX)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .build(),
                ).addProperty(
                    LongPropertyConfig
                        .Builder(PROP_LAST_MODIFIED)
                        .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
                        .build(),
                ).addProperty(
                    EmbeddingPropertyConfig
                        .Builder(PROP_EMBEDDING)
                        .setCardinality(PropertyConfig.CARDINALITY_REPEATED)
                        .setIndexingType(EmbeddingPropertyConfig.INDEXING_TYPE_SIMILARITY)
                        .build(),
                ).build()

        private fun toGenericDocument(record: SearchChunkRecord): GenericDocument {
            val builder =
                GenericDocument
                    .Builder<GenericDocument.Builder<*>>(NAMESPACE, record.id, SCHEMA_TYPE)
                    .setPropertyString(PROP_FILE_URI, record.fileUri)
                    .setPropertyString(PROP_SOURCE_ID, record.sourceId)
                    .setPropertyString(PROP_FILE_NAME, record.fileName)
                    .setPropertyString(PROP_MIME_TYPE, record.mimeType)
                    .setPropertyString(PROP_SNIPPET, record.snippet)
                    .setPropertyLong(PROP_CHUNK_INDEX, record.chunkIndex)
                    .setPropertyLong(PROP_LAST_MODIFIED, record.lastModified)
            val vector = record.embedding
            val signature = record.modelSignature
            if (vector != null && signature != null) {
                builder.setPropertyEmbedding(PROP_EMBEDDING, EmbeddingVector(vector, signature))
            }
            return builder.build()
        }

        private fun toSearchHit(
            doc: GenericDocument,
            semanticScore: Double?,
        ): SearchHit =
            SearchHit(
                fileUri = doc.getPropertyString(PROP_FILE_URI).orEmpty(),
                sourceId = doc.getPropertyString(PROP_SOURCE_ID).orEmpty(),
                fileName = doc.getPropertyString(PROP_FILE_NAME).orEmpty(),
                mimeType = doc.getPropertyString(PROP_MIME_TYPE).orEmpty(),
                snippet = doc.getPropertyString(PROP_SNIPPET).orEmpty(),
                semanticScore = semanticScore,
            )

        private fun baseSearchSpec(): SearchSpec.Builder =
            SearchSpec
                .Builder()
                .addFilterNamespaces(NAMESPACE)
                .addFilterSchemas(SCHEMA_TYPE)

        private fun verbatimSearchSpec(activeSession: AppSearchSession): SearchSpec {
            val builder = baseSearchSpec()
            if (activeSession.features.isFeatureSupported(Features.VERBATIM_SEARCH)) {
                builder.setVerbatimSearchEnabled(true)
            }
            return builder.build()
        }

        private fun sanitizeKeywordQuery(value: String): String =
            value.replace(Regex("[^\\p{L}\\p{N}\\s._-]"), " ").trim()

        private fun escapeQueryLiteral(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

        private companion object {
            const val DB_NAME = "omnikit_semantic_search_db"
            const val NAMESPACE = "files"
            const val SCHEMA_TYPE = "SearchChunk"
            const val PROP_FILE_URI = "fileUri"
            const val PROP_SOURCE_ID = "sourceId"
            const val PROP_FILE_NAME = "fileName"
            const val PROP_MIME_TYPE = "mimeType"
            const val PROP_SNIPPET = "snippet"
            const val PROP_CHUNK_INDEX = "chunkIndex"
            const val PROP_LAST_MODIFIED = "lastModified"
            const val PROP_EMBEDDING = "embedding"
            const val MIN_SEMANTIC_SCORE = 0.2
        }
    }

package dev.omnikit.feature.search.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.embedding.Content
import com.google.mlkit.genai.embedding.EmbeddingGeneration
import com.google.mlkit.genai.embedding.EmbeddingModel
import com.google.mlkit.genai.embedding.EmbeddingRequest
import com.google.mlkit.genai.embedding.EmbeddingResult
import com.google.mlkit.genai.embedding.ImagePart
import com.google.mlkit.genai.embedding.Modality
import com.google.mlkit.genai.embedding.TaskConfig
import com.google.mlkit.genai.embedding.TextPart
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MlKitEmbeddingGateway
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : EmbeddingGateway {
        private val mutex = Mutex()
        private val closeRequested = AtomicBoolean(false)
        private var activeModel: EmbeddingModel? = null
        private var activeRequestedDimension: Int? = null
        private var warmedUp: Boolean = false

        override suspend fun inspectAvailability(): EmbeddingModelInfo =
            withHandleLock {
                val model = ensureSelectedModelLocked() ?: return@withHandleLock unavailableInfo()
                val status =
                    runSuspendCatching { model.checkStatus() }.getOrElse {
                        closeLocked()
                        return@withHandleLock unavailableInfo()
                    }
                val info = buildModelInfo(model, status)
                if (info.availability == EmbeddingAvailability.UNAVAILABLE) {
                    closeLocked()
                }
                info
            }

        override suspend fun downloadModel(onProgress: (Long) -> Unit): EmbeddingModelInfo =
            withHandleLock {
                val model = ensureSelectedModelLocked() ?: return@withHandleLock unavailableInfo()
                val status = model.checkStatus()
                if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) {
                    model.download().collect { downloadStatus ->
                        if (downloadStatus is DownloadStatus.DownloadProgress) {
                            onProgress(downloadStatus.totalBytesDownloaded)
                        }
                    }
                }
                val afterStatus = model.checkStatus()
                if (afterStatus == FeatureStatus.AVAILABLE) {
                    warmupLocked(model)
                }
                buildModelInfo(model, afterStatus)
            }

        override suspend fun embedDocument(
            text: String,
            title: String?,
            imageUri: String?,
        ): EmbeddedVector? =
            withHandleLock {
                val (model, info) = ensureReadyModelLocked() ?: return@withHandleLock null
                val taskConfig = TaskConfig.RetrievalDocument(title = title)
                val requestedDimension = activeRequestedDimension
                val result =
                    if (imageUri != null && info.supportsImage) {
                        val bitmap = runSuspendCatching { decodeBoundedBitmap(Uri.parse(imageUri)) }.getOrNull()
                        if (bitmap != null) {
                            ImagePart(bitmap).use { imagePart ->
                                embedWithBudgetAndRetry(
                                    model = model,
                                    rawText = text,
                                    taskConfig = taskConfig,
                                    imagePart = imagePart,
                                    requestedDimension = requestedDimension,
                                )
                            }
                        } else {
                            embedWithBudgetAndRetry(
                                model = model,
                                rawText = text,
                                taskConfig = taskConfig,
                                imagePart = null,
                                requestedDimension = requestedDimension,
                            )
                        }
                    } else {
                        embedWithBudgetAndRetry(
                            model = model,
                            rawText = text,
                            taskConfig = taskConfig,
                            imagePart = null,
                            requestedDimension = requestedDimension,
                        )
                    }
                result.toEmbeddedVector(requestedDimension)
            }

        override suspend fun embedQuery(query: String): EmbeddedVector? =
            withHandleLock {
                val (model, _) = ensureReadyModelLocked() ?: return@withHandleLock null
                val requestedDimension = activeRequestedDimension
                val result =
                    embedWithBudgetAndRetry(
                        model = model,
                        rawText = query,
                        taskConfig = TaskConfig.RetrievalQuery(),
                        imagePart = null,
                        requestedDimension = requestedDimension,
                    )
                result.toEmbeddedVector(requestedDimension)
            }

        override fun close() {
            closeRequested.set(true)
            if (mutex.tryLock()) {
                try {
                    closeLocked()
                    closeRequested.set(false)
                } finally {
                    mutex.unlock()
                }
            }
        }

        private suspend fun <T> withHandleLock(block: suspend () -> T): T =
            mutex.withLock {
                if (closeRequested.getAndSet(false)) {
                    closeLocked()
                }
                try {
                    block()
                } finally {
                    if (closeRequested.getAndSet(false)) {
                        closeLocked()
                    }
                }
            }

        private suspend fun ensureReadyModelLocked(): Pair<EmbeddingModel, EmbeddingModelInfo>? {
            val model = ensureSelectedModelLocked() ?: return null
            val status =
                runSuspendCatching { model.checkStatus() }.getOrElse {
                    closeLocked()
                    return null
                }
            if (status != FeatureStatus.AVAILABLE) return null
            val info = buildModelInfo(model, status)
            if (info.isDeprecated) return null
            warmupLocked(model)
            return model to info
        }

        private suspend fun ensureSelectedModelLocked(): EmbeddingModel? {
            activeModel?.let { return it }
            val models = runSuspendCatching { EmbeddingGeneration.getEmbeddingModels() }.getOrNull() ?: return null
            val nonDeprecated =
                models.filter { model ->
                    !runSuspendCatching { model.isDeprecated() }.getOrDefault(false)
                }
            val pool = nonDeprecated.ifEmpty { models }
            val selected =
                PREFERRED_SIGNATURES.firstNotNullOfOrNull { target ->
                    pool.firstOrNull { target in it.getModelSignature() }
                } ?: pool.firstOrNull()

            // Close all unselected handles immediately to avoid leaked AICore bindings.
            models.filter { it !== selected }.forEach { runCatching { it.close() } }
            activeModel = selected
            activeRequestedDimension = null
            warmedUp = false
            return selected
        }

        private suspend fun warmupLocked(model: EmbeddingModel) {
            if (warmedUp) return
            EmbeddingRetryPolicy.executeWithBusyRetry {
                model.warmup()
            }
            warmedUp = true
        }

        private suspend fun buildModelInfo(
            model: EmbeddingModel,
            status: Int,
        ): EmbeddingModelInfo {
            val availability =
                when (status) {
                    FeatureStatus.AVAILABLE -> EmbeddingAvailability.AVAILABLE
                    FeatureStatus.DOWNLOADABLE -> EmbeddingAvailability.DOWNLOADABLE
                    FeatureStatus.DOWNLOADING -> EmbeddingAvailability.DOWNLOADING
                    else -> EmbeddingAvailability.UNAVAILABLE
                }
            val metadata = runSuspendCatching { model.getMetadata() }.getOrNull()
            val supportedDims = metadata?.supportedOutputDimensions.orEmpty()
            val requestedDim = SearchTextChunker.selectMrlDimension(supportedDims)
            activeRequestedDimension = requestedDim
            val effectiveDim = requestedDim ?: supportedDims.singleOrNull()
            val supportsImage = metadata?.supportedModalities?.contains(Modality.IMAGE) == true
            val deprecated = runSuspendCatching { model.isDeprecated() }.getOrDefault(false)
            return EmbeddingModelInfo(
                availability = availability,
                modelSignature = runSuspendCatching { model.getModelSignature() }.getOrNull(),
                outputDimension = effectiveDim,
                supportsImage = supportsImage,
                isDeprecated = deprecated,
            )
        }

        private suspend fun embedWithBudgetAndRetry(
            model: EmbeddingModel,
            rawText: String,
            taskConfig: TaskConfig,
            imagePart: ImagePart?,
            requestedDimension: Int?,
        ): EmbeddingResult {
            val rawLimit = runSuspendCatching { model.getTokenLimit() }.getOrDefault(DEFAULT_TOKEN_LIMIT)
            val hasNoLimit = rawLimit == Int.MAX_VALUE
            val limit = rawLimit.takeIf { it > 0 && !hasNoLimit } ?: DEFAULT_TOKEN_LIMIT
            val initialText = buildInitialCandidate(rawText, hasNoLimit, limit, imagePart != null)
            val requestBuilder: (String) -> EmbeddingRequest = { text ->
                val parts = listOfNotNull(imagePart, text.takeIf { it.isNotEmpty() }?.let { TextPart(it) })
                EmbeddingRequest
                    .Builder(Content(parts))
                    .setTaskConfig(taskConfig)
                    .setOutputDimension(requestedDimension)
                    .build()
            }

            val (fittedText, budgetConfirmed) =
                if (hasNoLimit) {
                    initialText to true
                } else {
                    fitTextToTokenLimit(model, initialText, limit, requestBuilder)
                }

            return generateWithOverflowBackoff(model, fittedText, budgetConfirmed, requestBuilder)
        }

        private fun buildInitialCandidate(
            rawText: String,
            hasNoLimit: Boolean,
            limit: Int,
            hasImage: Boolean,
        ): String {
            if (hasNoLimit) return rawText.trim()
            val textBudget = if (hasImage) (limit - IMAGE_TOKEN_COST).coerceAtLeast(MIN_TEXT_TOKENS) else limit
            return SearchTextChunker.truncateSurrogateSafe(rawText.trim(), textBudget * CHARS_PER_TOKEN_ESTIMATE)
        }

        private suspend fun fitTextToTokenLimit(
            model: EmbeddingModel,
            initialText: String,
            limit: Int,
            buildRequest: (String) -> EmbeddingRequest,
        ): Pair<String, Boolean> {
            var candidate = initialText
            var confirmed = false
            var keepChecking = true
            while (keepChecking && candidate.length > MIN_CANDIDATE_CHARS) {
                val countOutcome = countTokensSafe(model, buildRequest(candidate))
                if (countOutcome == null) {
                    keepChecking = false
                } else if (countOutcome <= limit) {
                    confirmed = true
                    keepChecking = false
                } else {
                    candidate = SearchTextChunker.truncateSurrogateSafe(candidate, (candidate.length * 3) / 4)
                }
            }
            return candidate to confirmed
        }

        private suspend fun countTokensSafe(
            model: EmbeddingModel,
            request: EmbeddingRequest,
        ): Int? =
            try {
                EmbeddingRetryPolicy.executeWithBusyRetry {
                    model.countTokens(request).totalTokens
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GenAiException) {
                if (e.errorCode == GenAiException.ErrorCode.NOT_SUPPORTED) null else throw e
            }

        private suspend fun generateWithOverflowBackoff(
            model: EmbeddingModel,
            initialText: String,
            budgetConfirmed: Boolean,
            buildRequest: (String) -> EmbeddingRequest,
        ): EmbeddingResult {
            var candidate = initialText
            repeat(MAX_OVERFLOW_RETRIES) {
                val result = tryGenerateOrNullOnOverflow(model, buildRequest(candidate), budgetConfirmed, candidate)
                if (result != null) return result
                candidate = SearchTextChunker.truncateSurrogateSafe(candidate, (candidate.length * 3) / 4)
            }
            return EmbeddingRetryPolicy.executeWithBusyRetry {
                model.generateEmbedding(buildRequest(candidate))
            }
        }

        private suspend fun tryGenerateOrNullOnOverflow(
            model: EmbeddingModel,
            request: EmbeddingRequest,
            budgetConfirmed: Boolean,
            candidate: String,
        ): EmbeddingResult? =
            try {
                EmbeddingRetryPolicy.executeWithBusyRetry {
                    model.generateEmbedding(request)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GenAiException) {
                val canShrink =
                    e.errorCode == GenAiException.ErrorCode.REQUEST_TOO_LARGE &&
                        !budgetConfirmed &&
                        candidate.length > MIN_CANDIDATE_CHARS
                if (canShrink) null else throw e
            }

        private suspend fun decodeBoundedBitmap(
            imageUri: Uri,
            maxDimensionPx: Int = MAX_IMAGE_DIMENSION_PX,
        ): Bitmap =
            withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(imageUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                }
                var sampleSize = 1
                while (
                    bounds.outWidth / sampleSize > maxDimensionPx ||
                    bounds.outHeight / sampleSize > maxDimensionPx
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bitmap =
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        BitmapFactory.decodeStream(input, null, decodeOpts)
                    }
                requireNotNull(bitmap) { "Unable to decode bitmap from $imageUri" }
            }

        private fun EmbeddingResult.toEmbeddedVector(requestedDimension: Int?): EmbeddedVector {
            val vector = embedding.vector
            return EmbeddedVector(
                values = vector,
                modelSignature = modelSignature,
                outputDimension = requestedDimension ?: vector.size,
            )
        }

        private fun closeLocked() {
            activeModel?.let { runCatching { it.close() } }
            activeModel = null
            activeRequestedDimension = null
            warmedUp = false
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun <T> runSuspendCatching(block: suspend () -> T): Result<T> =
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }

        private fun unavailableInfo(): EmbeddingModelInfo =
            EmbeddingModelInfo(availability = EmbeddingAvailability.UNAVAILABLE)

        private companion object {
            val PREFERRED_SIGNATURES = listOf("embedding_gemma_v2", "embedding_gemma_v1")
            const val DEFAULT_TOKEN_LIMIT = 256
            const val IMAGE_TOKEN_COST = 140
            const val MIN_TEXT_TOKENS = 16
            const val CHARS_PER_TOKEN_ESTIMATE = 4
            const val MIN_CANDIDATE_CHARS = 32
            const val MAX_OVERFLOW_RETRIES = 4
            const val MAX_IMAGE_DIMENSION_PX = 1024
        }
    }

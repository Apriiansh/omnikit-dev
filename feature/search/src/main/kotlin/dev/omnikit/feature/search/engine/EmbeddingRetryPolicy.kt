package dev.omnikit.feature.search.engine

import com.google.mlkit.genai.common.GenAiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Handles AICore BUSY retries and battery quota pauses for embedding calls.
 */
object EmbeddingRetryPolicy {
    const val DEFAULT_QUOTA_PAUSE_MS = 3_600_000L
    private const val MAX_BUSY_RETRIES = 3
    private const val INITIAL_BUSY_BACKOFF_MS = 500L

    suspend fun <T> executeWithBusyRetry(
        delayFn: suspend (Long) -> Unit = { delay(it) },
        block: suspend () -> T,
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GenAiException) {
                val waitMs = computeRetryWaitMs(e, attempt) ?: throw mapTerminalError(e)
                attempt += 1
                delayFn(waitMs)
            }
        }
    }

    private fun computeRetryWaitMs(
        error: GenAiException,
        attempt: Int,
    ): Long? {
        if (error.errorCode != GenAiException.ErrorCode.BUSY || attempt >= MAX_BUSY_RETRIES) return null
        return error.retryDelay.toMillis().takeIf { it > 0L } ?: (INITIAL_BUSY_BACKOFF_MS shl attempt)
    }

    private fun mapTerminalError(error: GenAiException): Exception =
        if (error.errorCode == GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED) {
            val pauseMs = error.retryDelay.toMillis().takeIf { it > 0L } ?: DEFAULT_QUOTA_PAUSE_MS
            EmbeddingQuotaExceededException(retryDelayMs = pauseMs, cause = error)
        } else {
            error
        }
}

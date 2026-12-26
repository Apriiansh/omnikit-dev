package dev.omnikit.feature.search.engine

import com.google.mlkit.genai.common.GenAiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class EmbeddingRetryPolicyTest {
    @Test
    fun executeRethrowsCancellationExceptionImmediately() =
        runTest {
            var attempts = 0
            val thrown =
                runCatching {
                    EmbeddingRetryPolicy.executeWithBusyRetry(delayFn = { }) {
                        attempts += 1
                        throw CancellationException("cancelled")
                    }
                }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertEquals(1, attempts)
        }

    @Test
    fun executeRetriesBusyErrorsUpToThreeTimesAndObeysRetryDelay() =
        runTest {
            var attempts = 0
            val delays = mutableListOf<Long>()
            val result =
                EmbeddingRetryPolicy.executeWithBusyRetry(delayFn = { delays.add(it) }) {
                    attempts += 1
                    if (attempts < 3) {
                        throw GenAiException("busy", null, GenAiException.ErrorCode.BUSY, Duration.ofMillis(250))
                    }
                    "ok"
                }

            assertEquals("ok", result)
            assertEquals(3, attempts)
            assertEquals(listOf(250L, 250L), delays)
        }

    @Test
    fun executeUsesExponentialBackoffWhenBusyRetryDelayIsZero() =
        runTest {
            var attempts = 0
            val delays = mutableListOf<Long>()
            val result =
                EmbeddingRetryPolicy.executeWithBusyRetry(delayFn = { delays.add(it) }) {
                    attempts += 1
                    if (attempts <= 2) {
                        throw GenAiException("busy", null, GenAiException.ErrorCode.BUSY, Duration.ZERO)
                    }
                    "done"
                }

            assertEquals("done", result)
            assertEquals(listOf(500L, 1000L), delays)
        }

    @Test
    fun executeThrowsQuotaExceededExceptionWithOneHourFallbackWhenRetryDelayIsZero() =
        runTest {
            val thrown =
                runCatching {
                    EmbeddingRetryPolicy.executeWithBusyRetry(delayFn = { }) {
                        throw GenAiException(
                            "quota",
                            null,
                            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED,
                            Duration.ZERO,
                        )
                    }
                }.exceptionOrNull()

            assertTrue(thrown is EmbeddingQuotaExceededException)
            assertEquals(3_600_000L, (thrown as EmbeddingQuotaExceededException).retryDelayMs)
        }

    @Test
    fun executeThrowsQuotaExceededExceptionWithReportedRetryDelay() =
        runTest {
            val thrown =
                runCatching {
                    EmbeddingRetryPolicy.executeWithBusyRetry(delayFn = { }) {
                        throw GenAiException(
                            "quota",
                            null,
                            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED,
                            Duration.ofMinutes(15),
                        )
                    }
                }.exceptionOrNull()

            assertTrue(thrown is EmbeddingQuotaExceededException)
            assertEquals(900_000L, (thrown as EmbeddingQuotaExceededException).retryDelayMs)
        }
}

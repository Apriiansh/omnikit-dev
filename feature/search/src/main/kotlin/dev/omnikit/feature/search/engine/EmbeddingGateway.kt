package dev.omnikit.feature.search.engine

enum class EmbeddingAvailability {
    AVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    UNAVAILABLE,
}

data class EmbeddingModelInfo(
    val availability: EmbeddingAvailability,
    val modelSignature: String? = null,
    val outputDimension: Int? = null,
    val supportsImage: Boolean = false,
    val isDeprecated: Boolean = false,
)

data class EmbeddedVector(
    val values: FloatArray,
    val modelSignature: String,
    val outputDimension: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EmbeddedVector) return false
        return values.contentEquals(other.values) &&
            modelSignature == other.modelSignature &&
            outputDimension == other.outputDimension
    }

    override fun hashCode(): Int {
        var result = values.contentHashCode()
        result = 31 * result + modelSignature.hashCode()
        result = 31 * result + outputDimension
        return result
    }
}

class EmbeddingQuotaExceededException(
    val retryDelayMs: Long,
    cause: Throwable? = null,
) : Exception("AICore battery quota exceeded; retry after ${retryDelayMs}ms", cause)

interface EmbeddingGateway {
    suspend fun inspectAvailability(): EmbeddingModelInfo

    suspend fun downloadModel(onProgress: (Long) -> Unit = {}): EmbeddingModelInfo

    suspend fun embedDocument(
        text: String,
        title: String?,
        imageUri: String? = null,
    ): EmbeddedVector?

    suspend fun embedQuery(query: String): EmbeddedVector?

    fun close()
}

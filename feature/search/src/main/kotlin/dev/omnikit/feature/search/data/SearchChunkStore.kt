package dev.omnikit.feature.search.data

data class SearchChunkRecord(
    val id: String,
    val fileUri: String,
    val sourceId: String,
    val fileName: String,
    val mimeType: String,
    val snippet: String,
    val chunkIndex: Long,
    val lastModified: Long,
    val embedding: FloatArray? = null,
    val modelSignature: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SearchChunkRecord) return false
        return id == other.id &&
            fileUri == other.fileUri &&
            sourceId == other.sourceId &&
            fileName == other.fileName &&
            mimeType == other.mimeType &&
            snippet == other.snippet &&
            chunkIndex == other.chunkIndex &&
            lastModified == other.lastModified &&
            (embedding?.contentEquals(other.embedding) ?: (other.embedding == null)) &&
            modelSignature == other.modelSignature
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + fileUri.hashCode()
        result = 31 * result + sourceId.hashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + snippet.hashCode()
        result = 31 * result + chunkIndex.hashCode()
        result = 31 * result + lastModified.hashCode()
        result = 31 * result + (embedding?.contentHashCode() ?: 0)
        result = 31 * result + (modelSignature?.hashCode() ?: 0)
        return result
    }
}

interface SearchChunkStore {
    suspend fun upsertFileChunks(
        fileUri: String,
        chunks: List<SearchChunkRecord>,
    )

    suspend fun deleteByFileUris(fileUris: Collection<String>)

    suspend fun deleteBySourceId(sourceId: String)

    suspend fun clearAll()

    suspend fun searchSemantic(
        queryVector: FloatArray,
        modelSignature: String,
        limit: Int = 30,
    ): List<SearchHit>

    suspend fun searchKeyword(
        query: String,
        limit: Int = 30,
    ): List<SearchHit>
}

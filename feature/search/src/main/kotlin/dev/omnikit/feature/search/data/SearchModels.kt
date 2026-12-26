package dev.omnikit.feature.search.data

import kotlinx.serialization.Serializable

const val MANUAL_SOURCE_ID = "manual"

fun folderSourceId(treeUri: String): String = "folder:$treeUri"

@Serializable
data class WatchedFolder(
    val treeUri: String,
    val displayName: String,
)

@Serializable
data class ManualFileSource(
    val fileUri: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val size: Long,
)

@Serializable
data class IndexedFileFingerprint(
    val fileUri: String,
    val sourceId: String,
    val lastModified: Long,
    val size: Long,
    val hasEmbeddings: Boolean,
)

@Serializable
data class SearchIndexMetadata(
    val watchedFolders: List<WatchedFolder> = emptyList(),
    val manualFiles: List<ManualFileSource> = emptyList(),
    val fingerprints: Map<String, IndexedFileFingerprint> = emptyMap(),
    val modelSignature: String? = null,
    val outputDimension: Int? = null,
    val quotaPausedUntilMs: Long = 0L,
)

data class DiscoveredFile(
    val fileUri: String,
    val sourceId: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val size: Long,
)

data class SearchHit(
    val fileUri: String,
    val sourceId: String,
    val fileName: String,
    val mimeType: String,
    val snippet: String,
    val semanticScore: Double?,
)

data class SearchResultItem(
    val fileUri: String,
    val fileName: String,
    val mimeType: String,
    val snippet: String,
    val matchPercent: Int?,
)

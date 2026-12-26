package dev.omnikit.feature.search.engine

import dev.omnikit.feature.search.data.DiscoveredFile
import dev.omnikit.feature.search.data.SearchIndexMetadata

data class IndexPlan(
    val requiresFullRebuild: Boolean,
    val filesToIndex: List<DiscoveredFile>,
    val fileUrisToDelete: List<String>,
)

/**
 * Computes incremental index changes or triggers a full rebuild on vector space drift.
 */
object SearchIndexDiffPlanner {
    fun plan(
        current: SearchIndexMetadata,
        discovered: List<DiscoveredFile>,
        activeSignature: String?,
        activeDimension: Int?,
        modelDeprecated: Boolean,
    ): IndexPlan {
        val hasSemanticTarget = activeSignature != null && !modelDeprecated
        val dimensionChanged =
            hasSemanticTarget && activeDimension != null && current.outputDimension != activeDimension
        val vectorSpaceChanged =
            (modelDeprecated && current.modelSignature != null) ||
                (hasSemanticTarget && current.modelSignature != activeSignature) ||
                dimensionChanged ||
                (!hasSemanticTarget && current.modelSignature != null)

        val requiresFullRebuild = vectorSpaceChanged && current.fingerprints.isNotEmpty()
        if (requiresFullRebuild) {
            return IndexPlan(
                requiresFullRebuild = true,
                filesToIndex = discovered,
                fileUrisToDelete = emptyList(),
            )
        }

        val discoveredByUri = discovered.associateBy { it.fileUri }
        val toDelete = current.fingerprints.keys.filter { it !in discoveredByUri }
        val toIndex =
            discovered.filter { file ->
                val existing = current.fingerprints[file.fileUri]
                existing == null ||
                    existing.lastModified != file.lastModified ||
                    existing.size != file.size ||
                    existing.sourceId != file.sourceId
            }

        return IndexPlan(
            requiresFullRebuild = false,
            filesToIndex = toIndex,
            fileUrisToDelete = toDelete,
        )
    }
}

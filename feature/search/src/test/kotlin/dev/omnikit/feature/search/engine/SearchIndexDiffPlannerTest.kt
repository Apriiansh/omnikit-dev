package dev.omnikit.feature.search.engine

import dev.omnikit.feature.search.data.DiscoveredFile
import dev.omnikit.feature.search.data.IndexedFileFingerprint
import dev.omnikit.feature.search.data.SearchIndexMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexDiffPlannerTest {
    private val fileA =
        DiscoveredFile(
            fileUri = "content://doc/a",
            sourceId = "folder:tree1",
            displayName = "a.pdf",
            mimeType = "application/pdf",
            lastModified = 100L,
            size = 1000L,
        )
    private val fileB =
        DiscoveredFile(
            fileUri = "content://doc/b",
            sourceId = "folder:tree1",
            displayName = "b.png",
            mimeType = "image/png",
            lastModified = 200L,
            size = 2000L,
        )

    @Test
    fun planSkipsUnchangedFilesAndQueuesNewAndModifiedAndDeletesRemoved() {
        val current =
            SearchIndexMetadata(
                fingerprints =
                    mapOf(
                        fileA.fileUri to IndexedFileFingerprint(fileA.fileUri, fileA.sourceId, 100L, 1000L, true),
                        fileB.fileUri to IndexedFileFingerprint(fileB.fileUri, fileB.sourceId, 150L, 2000L, true),
                        "content://doc/old" to
                            IndexedFileFingerprint(
                                "content://doc/old",
                                fileA.sourceId,
                                50L,
                                500L,
                                true,
                            ),
                    ),
                modelSignature = "embedding_gemma_v2",
                outputDimension = 256,
            )
        val fileC = fileA.copy(fileUri = "content://doc/c", displayName = "c.txt")

        val plan =
            SearchIndexDiffPlanner.plan(
                current = current,
                discovered = listOf(fileA, fileB, fileC),
                activeSignature = "embedding_gemma_v2",
                activeDimension = 256,
                modelDeprecated = false,
            )

        assertFalse(plan.requiresFullRebuild)
        assertEquals(listOf(fileB.fileUri, fileC.fileUri), plan.filesToIndex.map { it.fileUri })
        assertEquals(listOf("content://doc/old"), plan.fileUrisToDelete)
    }

    @Test
    fun planTriggersFullRebuildOnModelSignatureOrDimensionOrDeprecationChange() {
        val current =
            SearchIndexMetadata(
                fingerprints =
                    mapOf(fileA.fileUri to IndexedFileFingerprint(fileA.fileUri, fileA.sourceId, 100L, 1000L, true)),
                modelSignature = "embedding_gemma_v1",
                outputDimension = 256,
            )

        val sigDrift =
            SearchIndexDiffPlanner.plan(
                current = current,
                discovered = listOf(fileA),
                activeSignature = "embedding_gemma_v2",
                activeDimension = 256,
                modelDeprecated = false,
            )
        val dimDrift =
            SearchIndexDiffPlanner.plan(
                current = current,
                discovered = listOf(fileA),
                activeSignature = "embedding_gemma_v1",
                activeDimension = 512,
                modelDeprecated = false,
            )
        val deprecatedDrift =
            SearchIndexDiffPlanner.plan(
                current = current,
                discovered = listOf(fileA),
                activeSignature = "embedding_gemma_v1",
                activeDimension = 256,
                modelDeprecated = true,
            )

        assertTrue(sigDrift.requiresFullRebuild)
        assertEquals(listOf(fileA.fileUri), sigDrift.filesToIndex.map { it.fileUri })
        assertTrue(dimDrift.requiresFullRebuild)
        assertTrue(deprecatedDrift.requiresFullRebuild)
    }

    @Test
    fun planTriggersFullRebuildWhenUpgradingFromKeywordOnlyToSemantic() {
        val current =
            SearchIndexMetadata(
                fingerprints =
                    mapOf(fileA.fileUri to IndexedFileFingerprint(fileA.fileUri, fileA.sourceId, 100L, 1000L, false)),
                modelSignature = null,
                outputDimension = null,
            )

        val plan =
            SearchIndexDiffPlanner.plan(
                current = current,
                discovered = listOf(fileA),
                activeSignature = "embedding_gemma_v2",
                activeDimension = 256,
                modelDeprecated = false,
            )

        assertTrue(plan.requiresFullRebuild)
        assertEquals(listOf(fileA.fileUri), plan.filesToIndex.map { it.fileUri })
    }

    @Test
    fun planDoesNotRebuildWhenActiveDimensionIsUnknownAndSignatureMatches() {
        val current =
            SearchIndexMetadata(
                fingerprints =
                    mapOf(fileA.fileUri to IndexedFileFingerprint(fileA.fileUri, fileA.sourceId, 100L, 1000L, true)),
                modelSignature = "embedding_gemma_v1",
                outputDimension = 768,
            )

        val plan =
            SearchIndexDiffPlanner.plan(
                current = current,
                discovered = listOf(fileA),
                activeSignature = "embedding_gemma_v1",
                activeDimension = null,
                modelDeprecated = false,
            )

        assertFalse(plan.requiresFullRebuild)
        assertTrue(plan.filesToIndex.isEmpty())
    }
}

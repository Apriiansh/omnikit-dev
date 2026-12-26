package dev.omnikit.feature.search.engine

import dev.omnikit.feature.search.data.SearchHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchResultMergerTest {
    @Test
    fun mergeDeduplicatesByFileUriAndRanksSemanticHitsBeforeKeywordHits() {
        val semanticHits =
            listOf(
                SearchHit("uri://pdf1", "folder:1", "receipt.pdf", "application/pdf", "chunk 1", 0.62),
                SearchHit("uri://pdf1", "folder:1", "receipt.pdf", "application/pdf", "chunk 2 best", 0.89),
                SearchHit("uri://img1", "folder:1", "scan.png", "image/png", "warranty card", 0.74),
            )
        val keywordHits =
            listOf(
                SearchHit("uri://pdf1", "folder:1", "receipt.pdf", "application/pdf", "keyword dup", null),
                SearchHit(
                    "uri://zip1",
                    "folder:1",
                    "airport_archive.zip",
                    "application/zip",
                    "airport_archive.zip",
                    null,
                ),
            )

        val merged = SearchResultMerger.merge(semanticHits = semanticHits, keywordHits = keywordHits)

        assertEquals(3, merged.size)
        assertEquals("uri://pdf1", merged[0].fileUri)
        assertEquals("chunk 2 best", merged[0].snippet)
        assertEquals(89, merged[0].matchPercent)

        assertEquals("uri://img1", merged[1].fileUri)
        assertEquals(74, merged[1].matchPercent)

        assertEquals("uri://zip1", merged[2].fileUri)
        assertNull(merged[2].matchPercent)
    }

    @Test
    fun mergeClampsSemanticMatchPercentBetweenZeroAndHundred() {
        val semanticHits =
            listOf(
                SearchHit("uri://a", "manual", "a.txt", "text/plain", "high", 1.35),
                SearchHit("uri://b", "manual", "b.txt", "text/plain", "neg", -0.2),
            )

        val merged = SearchResultMerger.merge(semanticHits = semanticHits, keywordHits = emptyList())

        assertEquals(100, merged[0].matchPercent)
        assertEquals(0, merged[1].matchPercent)
    }
}

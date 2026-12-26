package dev.omnikit.feature.search.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextChunkerTest {
    @Test
    fun chunkReturnsEmptyListForBlankInput() {
        assertTrue(SearchTextChunker.chunk("   \n\t  ").isEmpty())
    }

    @Test
    fun chunkSplitsLongTextWithOverlapAndCapsAtMaxChunks() {
        val sentence = "Airport parking receipt terminal three total payment verified. "
        val input = sentence.repeat(120)

        val chunks = SearchTextChunker.chunk(input, targetChars = 200, overlapChars = 40, maxChunks = 5)

        assertEquals(5, chunks.size)
        assertTrue(chunks.all { it.isNotBlank() && it.length <= 200 })
        val firstTail = chunks[0].takeLast(20).trim()
        assertTrue("Expected overlap between chunk 0 and chunk 1", chunks[1].contains(firstTail))
    }

    @Test
    fun chunkSplitsLongSingleWordWithoutSpacesSafely() {
        val input = "a".repeat(2500)

        val chunks = SearchTextChunker.chunk(input, targetChars = 700, overlapChars = 100, maxChunks = 24)

        assertTrue(chunks.size in 4..6)
        assertTrue(chunks.all { it.length <= 700 })
    }

    @Test
    fun truncateSurrogateSafeAvoidsSplittingEmojiSurrogatePair() {
        val input = "Receipt \uD83D\uDE80 ok" // rocket emoji is 2 UTF-16 code units at indices 8..9

        val truncated = SearchTextChunker.truncateSurrogateSafe(input, maxChars = 9)

        assertEquals("Receipt", truncated)
        assertFalse(truncated.isNotEmpty() && Character.isHighSurrogate(truncated.last()))
    }

    @Test
    fun selectMrlDimensionReturnsTargetOnlyWhenMultipleDimensionsSupported() {
        assertEquals(256, SearchTextChunker.selectMrlDimension(listOf(128, 256, 512, 768), targetDimension = 256))
        assertNull(SearchTextChunker.selectMrlDimension(listOf(768), targetDimension = 256))
        assertNull(SearchTextChunker.selectMrlDimension(listOf(256), targetDimension = 256))
        assertNull(SearchTextChunker.selectMrlDimension(emptyList(), targetDimension = 256))
        assertNull(SearchTextChunker.selectMrlDimension(listOf(128, 512, 768), targetDimension = 256))
    }
}

package dev.omnikit.feature.pdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PdfPageRangeParserTest {
    @Test
    fun parsesMixedRangesAndSinglePages() {
        val pages = PdfPageRangeParser.parse("1-3, 5, 8-10", pageCount = 12)
        assertEquals(listOf(0, 1, 2, 4, 7, 8, 9), pages)
    }

    @Test
    fun emptyExpressionReturnsAllPages() {
        assertEquals(listOf(0, 1, 2), PdfPageRangeParser.parse("  ", pageCount = 3))
    }

    @Test
    fun deduplicatesOverlappingRanges() {
        assertEquals(listOf(0, 1, 2, 3), PdfPageRangeParser.parse("1-3, 2-4", pageCount = 5))
    }

    @Test
    fun outOfBoundsRangeThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfPageRangeParser.parse("1-6", pageCount = 5)
        }
    }
}

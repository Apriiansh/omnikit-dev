package dev.omnikit.feature.ocr.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrTextStatsTest {
    @Test
    fun countsWordsAndCharactersAccurately() {
        val result =
            OcrTextStats.summarize(
                fullText = "  Hello world\nOmnikit OCR  ",
                blocks = listOf("Hello world", "   ", "Omnikit OCR"),
            )
        assertEquals("Hello world\nOmnikit OCR", result.fullText)
        assertEquals(listOf("Hello world", "Omnikit OCR"), result.blocks)
        assertEquals(4, result.wordCount)
        assertEquals(23, result.charCount)
    }

    @Test
    fun handlesEmptyText() {
        val result = OcrTextStats.summarize("   ", emptyList())
        assertEquals("", result.fullText)
        assertEquals(0, result.wordCount)
        assertEquals(0, result.charCount)
    }
}

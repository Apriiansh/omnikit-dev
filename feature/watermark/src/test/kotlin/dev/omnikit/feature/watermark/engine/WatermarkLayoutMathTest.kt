package dev.omnikit.feature.watermark.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatermarkLayoutMathTest {
    @Test
    fun `tiled mode generates exact columns times rows inside bounds`() {
        val spec =
            WatermarkSpec(
                mode = WatermarkMode.TILED,
                repeatColumns = 3,
                repeatRows = 4,
                staggerRows = true,
            )
        val placements = WatermarkLayoutMath.computePlacements(width = 1000f, height = 600f, spec = spec)

        assertEquals(12, placements.size)
        assertTrue(placements.all { it.centerX in 0f..1000f && it.centerY in 0f..600f })
    }

    @Test
    fun `stagger shifts odd rows horizontally compared to even rows`() {
        val spec =
            WatermarkSpec(
                mode = WatermarkMode.TILED,
                repeatColumns = 3,
                repeatRows = 2,
                staggerRows = true,
            )
        val placements = WatermarkLayoutMath.computePlacements(width = 900f, height = 600f, spec = spec)
        val row0FirstX = placements[0].centerX
        val row1FirstX = placements[3].centerX

        assertNotEquals(row0FirstX, row1FirstX, 0.01f)
    }

    @Test
    fun `single mode honors selected anchor`() {
        val topLeft =
            WatermarkLayoutMath.computePlacements(
                width = 1000f,
                height = 1000f,
                spec = WatermarkSpec(mode = WatermarkMode.SINGLE, anchor = WatermarkAnchor.TOP_LEFT),
            )
        val bottomRight =
            WatermarkLayoutMath.computePlacements(
                width = 1000f,
                height = 1000f,
                spec = WatermarkSpec(mode = WatermarkMode.SINGLE, anchor = WatermarkAnchor.BOTTOM_RIGHT),
            )

        assertEquals(1, topLeft.size)
        assertTrue(topLeft.first().centerX < 300f)
        assertTrue(topLeft.first().centerY < 300f)
        assertTrue(bottomRight.first().centerX > 700f)
        assertTrue(bottomRight.first().centerY > 700f)
    }

    @Test
    fun `font size scales linearly between preview and full export`() {
        val previewPx = WatermarkLayoutMath.computeFontSizePx(width = 900f, height = 600f, fontSizePercent = 6f)
        val exportPx = WatermarkLayoutMath.computeFontSizePx(width = 3600f, height = 2400f, fontSizePercent = 6f)

        assertEquals(previewPx * 4f, exportPx, 0.01f)
    }

    @Test
    fun `outline color contrasts with light and dark text`() {
        val forWhite = WatermarkLayoutMath.outlineColorFor(0xFFFFFFFFL)
        val forBlack = WatermarkLayoutMath.outlineColorFor(0xFF141519L)

        assertEquals(0xFF141519L, forWhite)
        assertEquals(0xFFF8FAFCL, forBlack)
    }
}

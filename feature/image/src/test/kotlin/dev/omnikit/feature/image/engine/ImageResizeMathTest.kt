package dev.omnikit.feature.image.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageResizeMathTest {
    @Test
    fun scalePercentKeepsRatio() {
        val result =
            ImageResizeMath.computeDimensions(
                srcWidth = 2000,
                srcHeight = 1000,
                options = ImageJobOptions(resizeMode = ResizeMode.PERCENT, scalePercent = 50),
            )
        assertEquals(TargetDimensions(1000, 500), result)
    }

    @Test
    fun pixelsWithAspectRatioFitsInsideBounds() {
        val result =
            ImageResizeMath.computeDimensions(
                srcWidth = 4000,
                srcHeight = 2000,
                options =
                    ImageJobOptions(
                        resizeMode = ResizeMode.PIXELS,
                        targetWidth = 1000,
                        targetHeight = 1000,
                        keepAspectRatio = true,
                    ),
            )
        assertEquals(TargetDimensions(1000, 500), result)
    }

    @Test
    fun pixelsWithoutAspectRatioUsesExactValues() {
        val result =
            ImageResizeMath.computeDimensions(
                srcWidth = 4000,
                srcHeight = 2000,
                options =
                    ImageJobOptions(
                        resizeMode = ResizeMode.PIXELS,
                        targetWidth = 800,
                        targetHeight = 600,
                        keepAspectRatio = false,
                    ),
            )
        assertEquals(TargetDimensions(800, 600), result)
    }

    @Test
    fun savingsPercentCalculatesReduction() {
        assertEquals(75, ImageResizeMath.savingsPercent(originalBytes = 1000, outputBytes = 250))
        assertEquals(0, ImageResizeMath.savingsPercent(originalBytes = 0, outputBytes = 250))
    }
}

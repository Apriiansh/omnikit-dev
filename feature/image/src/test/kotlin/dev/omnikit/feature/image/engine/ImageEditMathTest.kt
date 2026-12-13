package dev.omnikit.feature.image.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageEditMathTest {
    @Test
    fun squareCropCentersLandscapeImage() {
        val crop = ImageEditMath.computeAspectCrop(1600, 900, AspectRatioPreset.SQUARE_1_1)
        assertEquals(CropBounds(left = 350, top = 0, width = 900, height = 900), crop)
    }

    @Test
    fun idPhotoCropCentersPortraitRatio() {
        val crop = ImageEditMath.computeAspectCrop(1000, 1000, AspectRatioPreset.PORTRAIT_3_4)
        assertEquals(CropBounds(left = 125, top = 0, width = 750, height = 1000), crop)
    }

    @Test
    fun originalReturnsFullBounds() {
        val crop = ImageEditMath.computeAspectCrop(1200, 800, AspectRatioPreset.ORIGINAL)
        assertEquals(CropBounds(left = 0, top = 0, width = 1200, height = 800), crop)
    }
}

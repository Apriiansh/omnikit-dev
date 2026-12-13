package dev.omnikit.feature.image.engine

import android.graphics.Color
import kotlinx.serialization.Serializable

@Serializable
enum class AspectRatioPreset(
    val label: String,
    val ratioW: Float?,
    val ratioH: Float?,
) {
    ORIGINAL("Original", null, null),
    SQUARE_1_1("1:1", 1f, 1f),
    PORTRAIT_3_4("3:4 (ID)", 3f, 4f),
    PORTRAIT_4_5("4:5", 4f, 5f),
    LANDSCAPE_16_9("16:9", 16f, 9f),
    STORY_9_16("9:16", 9f, 16f),
}

@Serializable
enum class BackgroundFill(
    val label: String,
    val colorInt: Int?,
) {
    ORIGINAL("Original", null),
    TRANSPARENT("Remove BG", null),
    WHITE("White", Color.WHITE),
    RED("Red (ID)", 0xFFC62828.toInt()),
    BLUE("Blue (ID)", 0xFF1565C0.toInt()),
    DARK("Dark", 0xFF141519.toInt()),
}

enum class EditToolMode(
    val label: String,
) {
    NONE("View"),
    BLUR_BOX("Blur"),
    REDACT_BOX("Blackout"),
    DRAW("Draw"),
}

@Serializable
data class NormalizedPoint(
    val x: Float,
    val y: Float,
)

@Serializable
data class BoxAnnotation(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val isBlur: Boolean,
)

@Serializable
data class DrawStroke(
    val points: List<NormalizedPoint>,
    val colorArgb: Long = 0xFFEF4444L,
    val widthFraction: Float = 0.012f,
)

@Serializable
data class ImageEditSpec(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.ORIGINAL,
    val backgroundFill: BackgroundFill = BackgroundFill.ORIGINAL,
    val boxes: List<BoxAnnotation> = emptyList(),
    val strokes: List<DrawStroke> = emptyList(),
) {
    val hasEdits: Boolean
        get() =
            rotationDegrees % 360 != 0 ||
                flipHorizontal ||
                aspectRatio != AspectRatioPreset.ORIGINAL ||
                backgroundFill != BackgroundFill.ORIGINAL ||
                boxes.isNotEmpty() ||
                strokes.isNotEmpty()
}

data class CropBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

object ImageEditMath {
    fun computeAspectCrop(
        srcWidth: Int,
        srcHeight: Int,
        preset: AspectRatioPreset,
    ): CropBounds {
        val rw = preset.ratioW ?: return CropBounds(0, 0, srcWidth, srcHeight)
        val rh = preset.ratioH ?: return CropBounds(0, 0, srcWidth, srcHeight)
        val targetRatio = rw / rh
        val srcRatio = srcWidth.toFloat() / srcHeight.toFloat()
        return if (srcRatio > targetRatio) {
            val cropW = (srcHeight * targetRatio).toInt().coerceIn(1, srcWidth)
            val left = (srcWidth - cropW) / 2
            CropBounds(left = left, top = 0, width = cropW, height = srcHeight)
        } else {
            val cropH = (srcWidth / targetRatio).toInt().coerceIn(1, srcHeight)
            val top = (srcHeight - cropH) / 2
            CropBounds(left = 0, top = top, width = srcWidth, height = cropH)
        }
    }
}

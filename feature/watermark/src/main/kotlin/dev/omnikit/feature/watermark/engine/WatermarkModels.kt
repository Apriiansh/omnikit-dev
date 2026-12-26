package dev.omnikit.feature.watermark.engine

import kotlinx.serialization.Serializable

@Serializable
enum class WatermarkMode(
    val label: String,
) {
    TILED("Repeat grid"),
    SINGLE("Single"),
}

@Serializable
enum class WatermarkAnchor(
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
) {
    TOP_LEFT("Top left", 0.18f, 0.16f),
    TOP_CENTER("Top", 0.50f, 0.16f),
    TOP_RIGHT("Top right", 0.82f, 0.16f),
    CENTER_LEFT("Left", 0.18f, 0.50f),
    CENTER("Center", 0.50f, 0.50f),
    CENTER_RIGHT("Right", 0.82f, 0.50f),
    BOTTOM_LEFT("Bottom left", 0.18f, 0.84f),
    BOTTOM_CENTER("Bottom", 0.50f, 0.84f),
    BOTTOM_RIGHT("Bottom right", 0.82f, 0.84f),
}

enum class WatermarkPreset(
    val label: String,
) {
    ID_VERIFICATION("ID Verify"),
    CONFIDENTIAL("Confidential"),
    CORNER_MARK("Corner mark"),
}

@Serializable
data class WatermarkSpec(
    val text: String = "VERIFICATION ONLY",
    val mode: WatermarkMode = WatermarkMode.TILED,
    val angleDegrees: Float = -35f,
    val repeatColumns: Int = 3,
    val repeatRows: Int = 4,
    val staggerRows: Boolean = true,
    val anchor: WatermarkAnchor = WatermarkAnchor.CENTER,
    val fontSizePercent: Float = 5.5f,
    val opacityPercent: Int = 45,
    val colorArgb: Long = 0xFFFFFFFFL,
    val outlineEnabled: Boolean = true,
    val bold: Boolean = true,
)

@Serializable
data class WatermarkJobInput(
    val uris: List<String>,
)

@Serializable
data class WatermarkJobOptions(
    val spec: WatermarkSpec = WatermarkSpec(),
    val quality: Int = 92,
)

package dev.omnikit.feature.pdf.engine

import kotlinx.serialization.Serializable

@Serializable
enum class PdfOperation(
    val label: String,
) {
    MERGE("Merge"),
    SPLIT("Split"),
    IMAGES_TO_PDF("Images to PDF"),
    COMPRESS("Compress"),
    ORGANIZE("Pages"),
}

@Serializable
enum class PdfPageSize(
    val label: String,
    val widthPt: Float,
    val heightPt: Float,
) {
    A4("A4", 595f, 842f),
    LETTER("Letter", 612f, 792f),
    FIT_IMAGE("Fit image", 0f, 0f),
}

@Serializable
enum class PdfCompressPreset(
    val label: String,
    val maxDimPx: Int,
    val jpegQuality: Float,
) {
    HIGH("High quality", 2000, 0.85f),
    MEDIUM("Balanced", 1400, 0.70f),
    LOW("Smallest size", 960, 0.50f),
}

@Serializable
data class PageEditSpec(
    val originalIndex: Int,
    val extraRotation: Int = 0,
)

@Serializable
data class PdfJobInput(
    val uris: List<String>,
)

@Serializable
data class PdfJobOptions(
    val operation: PdfOperation,
    val splitRange: String = "",
    val splitEachPage: Boolean = false,
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val marginPt: Float = 24f,
    val compressPreset: PdfCompressPreset = PdfCompressPreset.MEDIUM,
    val pageEdits: List<PageEditSpec> = emptyList(),
)

package dev.omnikit.feature.image.engine

import kotlinx.serialization.Serializable

@Serializable
enum class ImageFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
) {
    JPG("jpg", "image/jpeg", "JPG"),
    PNG("png", "image/png", "PNG"),
    WEBP("webp", "image/webp", "WEBP"),
}

@Serializable
enum class ResizeMode {
    ORIGINAL,
    PERCENT,
    PIXELS,
}

@Serializable
enum class CompressionMode {
    QUALITY,
    TARGET_SIZE,
}

@Serializable
data class ImageJobInput(
    val uris: List<String>,
)

@Serializable
data class ImageJobOptions(
    val format: ImageFormat = ImageFormat.WEBP,
    val compressionMode: CompressionMode = CompressionMode.QUALITY,
    val quality: Int = 82,
    val targetSizeKb: Int = 300,
    val resizeMode: ResizeMode = ResizeMode.ORIGINAL,
    val scalePercent: Int = 100,
    val targetWidth: Int? = null,
    val targetHeight: Int? = null,
    val keepAspectRatio: Boolean = true,
    val edit: ImageEditSpec = ImageEditSpec(),
)

data class TargetDimensions(
    val width: Int,
    val height: Int,
)

object ImageResizeMath {
    fun computeDimensions(
        srcWidth: Int,
        srcHeight: Int,
        options: ImageJobOptions,
    ): TargetDimensions {
        require(srcWidth > 0 && srcHeight > 0) { "Source dimensions must be positive." }
        return when (options.resizeMode) {
            ResizeMode.ORIGINAL -> TargetDimensions(srcWidth, srcHeight)
            ResizeMode.PERCENT -> {
                val factor = options.scalePercent.coerceIn(5, 200) / 100.0
                TargetDimensions(
                    width = (srcWidth * factor).toInt().coerceAtLeast(1),
                    height = (srcHeight * factor).toInt().coerceAtLeast(1),
                )
            }
            ResizeMode.PIXELS -> {
                val reqW = options.targetWidth?.takeIf { it > 0 }
                val reqH = options.targetHeight?.takeIf { it > 0 }
                when {
                    reqW != null && reqH != null && !options.keepAspectRatio ->
                        TargetDimensions(reqW, reqH)
                    reqW != null && reqH != null -> {
                        val ratio = minOf(reqW.toDouble() / srcWidth, reqH.toDouble() / srcHeight)
                        TargetDimensions(
                            width = (srcWidth * ratio).toInt().coerceAtLeast(1),
                            height = (srcHeight * ratio).toInt().coerceAtLeast(1),
                        )
                    }
                    reqW != null -> {
                        val h = (srcHeight.toDouble() * reqW / srcWidth).toInt().coerceAtLeast(1)
                        TargetDimensions(reqW, h)
                    }
                    reqH != null -> {
                        val w = (srcWidth.toDouble() * reqH / srcHeight).toInt().coerceAtLeast(1)
                        TargetDimensions(w, reqH)
                    }
                    else -> TargetDimensions(srcWidth, srcHeight)
                }
            }
        }
    }

    fun savingsPercent(
        originalBytes: Long,
        outputBytes: Long,
    ): Int {
        if (originalBytes <= 0L) return 0
        val diff = originalBytes - outputBytes
        return ((diff.toDouble() / originalBytes.toDouble()) * 100.0).toInt()
    }
}

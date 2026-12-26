package dev.omnikit.feature.watermark.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class WatermarkedImageResult(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
)

object WatermarkCanvasRenderer {
    fun drawWatermark(
        canvas: Canvas,
        width: Float,
        height: Float,
        spec: WatermarkSpec,
    ) {
        val lines =
            spec.text
                .lines()
                .map { it.trimEnd() }
                .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return

        val fontSize = WatermarkLayoutMath.computeFontSizePx(width, height, spec.fontSizePercent)
        val alpha = ((spec.opacityPercent.coerceIn(10, 100) / 100f) * 255f).toInt().coerceIn(25, 255)
        val typeface = if (spec.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val fillPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = spec.colorArgb.toInt()
                this.alpha = alpha
                textSize = fontSize
                textAlign = Paint.Align.CENTER
                this.typeface = typeface
                style = Paint.Style.FILL
            }
        val strokePaint =
            if (spec.outlineEnabled) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = WatermarkLayoutMath.outlineColorFor(spec.colorArgb).toInt()
                    this.alpha = (alpha * 0.72f).toInt().coerceIn(20, 220)
                    textSize = fontSize
                    textAlign = Paint.Align.CENTER
                    this.typeface = typeface
                    style = Paint.Style.STROKE
                    strokeWidth = (fontSize * 0.08f).coerceAtLeast(1.5f)
                    strokeJoin = Paint.Join.ROUND
                }
            } else {
                null
            }

        val lineHeight = fontSize * 1.22f
        val totalHeight = lineHeight * lines.size
        val fontMetrics = fillPaint.fontMetrics
        val baselineAdjust = -(fontMetrics.ascent + fontMetrics.descent) / 2f
        val angle = WatermarkLayoutMath.normalizeAngle(spec.angleDegrees)
        val placements = WatermarkLayoutMath.computePlacements(width, height, spec)

        placements.forEach { placement ->
            canvas.save()
            canvas.translate(placement.centerX, placement.centerY)
            canvas.rotate(angle)
            val startY = -totalHeight / 2f + lineHeight / 2f + baselineAdjust
            lines.forEachIndexed { idx, line ->
                val y = startY + idx * lineHeight
                if (strokePaint != null) {
                    canvas.drawText(line, 0f, y, strokePaint)
                }
                canvas.drawText(line, 0f, y, fillPaint)
            }
            canvas.restore()
        }
    }
}

@Singleton
class WatermarkImageProcessor
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun decodePreview(
            uri: Uri,
            maxDim: Int = 1080,
        ): Bitmap =
            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val longest = maxOf(info.size.width, info.size.height)
                        if (longest > maxDim) {
                            val scale = maxDim.toFloat() / longest.toFloat()
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1),
                            )
                        }
                    }
                } else {
                    decodeSampledLegacy(uri, maxDim)
                }
            }

        suspend fun process(
            uri: Uri,
            options: WatermarkJobOptions,
        ): WatermarkedImageResult =
            withContext(Dispatchers.IO) {
                val source = decodeFull(uri)
                val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
                source.recycle()
                try {
                    val canvas = Canvas(mutable)
                    WatermarkCanvasRenderer.drawWatermark(
                        canvas = canvas,
                        width = mutable.width.toFloat(),
                        height = mutable.height.toFloat(),
                        spec = options.spec,
                    )
                    val stream = ByteArrayOutputStream()
                    mutable.compress(Bitmap.CompressFormat.JPEG, options.quality.coerceIn(60, 100), stream)
                    WatermarkedImageResult(
                        bytes = stream.toByteArray(),
                        width = mutable.width,
                        height = mutable.height,
                    )
                } finally {
                    mutable.recycle()
                }
            }

        private fun decodeFull(uri: Uri): Bitmap =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: error("Cannot read the selected image.")
            }

        private fun decodeSampledLegacy(
            uri: Uri,
            maxDim: Int,
        ): Bitmap {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded =
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: error("Cannot read the selected image.")
            val longest = maxOf(decoded.width, decoded.height)
            if (longest <= maxDim) return decoded
            val scale = maxDim.toFloat() / longest.toFloat()
            val scaled =
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            if (scaled !== decoded) decoded.recycle()
            return scaled
        }
    }

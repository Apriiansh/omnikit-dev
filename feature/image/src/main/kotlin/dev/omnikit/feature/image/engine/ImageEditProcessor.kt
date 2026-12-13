package dev.omnikit.feature.image.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ImageEditProcessor
    @Inject
    constructor(
        private val backgroundRemover: BackgroundRemover,
    ) {
        /**
         * Applies transform (rotate/flip), aspect crop, background removal, blur/blackout boxes,
         * and freehand draw strokes in order. Returns a new bitmap when edits are applied.
         */
        suspend fun applyEdits(
            source: Bitmap,
            spec: ImageEditSpec,
        ): Bitmap =
            withContext(Dispatchers.IO) {
                if (!spec.hasEdits) return@withContext source

                var current = applyTransform(source, spec.rotationDegrees, spec.flipHorizontal)

                if (spec.aspectRatio != AspectRatioPreset.ORIGINAL) {
                    val crop = ImageEditMath.computeAspectCrop(current.width, current.height, spec.aspectRatio)
                    val cropped = Bitmap.createBitmap(current, crop.left, crop.top, crop.width, crop.height)
                    if (current !== source) current.recycle()
                    current = cropped
                }

                if (spec.backgroundFill != BackgroundFill.ORIGINAL) {
                    val bgApplied = backgroundRemover.applyBackground(current, spec.backgroundFill)
                    if (current !== source && bgApplied !== current) current.recycle()
                    current = bgApplied
                }

                if (spec.boxes.isNotEmpty() || spec.strokes.isNotEmpty()) {
                    val mutable = current.copy(Bitmap.Config.ARGB_8888, true)
                    if (current !== source) current.recycle()
                    current = mutable
                    val canvas = Canvas(current)
                    applyBoxes(current, canvas, spec.boxes)
                    applyStrokes(current, canvas, spec.strokes)
                }

                current
            }

        private fun applyTransform(
            source: Bitmap,
            rotationDegrees: Int,
            flipHorizontal: Boolean,
        ): Bitmap {
            val rot = ((rotationDegrees % 360) + 360) % 360
            if (rot == 0 && !flipHorizontal) return source
            val matrix = Matrix()
            if (rot != 0) matrix.postRotate(rot.toFloat())
            if (flipHorizontal) matrix.postScale(-1f, 1f)
            return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }

        private fun applyBoxes(
            bitmap: Bitmap,
            canvas: Canvas,
            boxes: List<BoxAnnotation>,
        ) {
            val solidPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF141519.toInt()
                    style = Paint.Style.FILL
                }
            boxes.forEach { box ->
                val l = (minOf(box.left, box.right) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                val t = (minOf(box.top, box.bottom) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                val r = (maxOf(box.left, box.right) * bitmap.width).toInt().coerceIn(l + 1, bitmap.width)
                val b = (maxOf(box.top, box.bottom) * bitmap.height).toInt().coerceIn(t + 1, bitmap.height)
                if (box.isBlur) {
                    pixelateRegion(bitmap, canvas, Rect(l, t, r, b))
                } else {
                    canvas.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), solidPaint)
                }
            }
        }

        private fun pixelateRegion(
            bitmap: Bitmap,
            canvas: Canvas,
            rect: Rect,
        ) {
            val regionW = rect.width().coerceAtLeast(1)
            val regionH = rect.height().coerceAtLeast(1)
            val block = (minOf(bitmap.width, bitmap.height) / 38).coerceIn(8, 36)
            val tinyW = (regionW / block).coerceAtLeast(2)
            val tinyH = (regionH / block).coerceAtLeast(2)

            val patch = Bitmap.createBitmap(bitmap, rect.left, rect.top, regionW, regionH)
            val shrunk = Bitmap.createScaledBitmap(patch, tinyW, tinyH, true)
            val mosaic = Bitmap.createScaledBitmap(shrunk, regionW, regionH, false)
            try {
                canvas.drawBitmap(mosaic, rect.left.toFloat(), rect.top.toFloat(), null)
            } finally {
                patch.recycle()
                shrunk.recycle()
                mosaic.recycle()
            }
        }

        private fun applyStrokes(
            bitmap: Bitmap,
            canvas: Canvas,
            strokes: List<DrawStroke>,
        ) {
            val minDim = minOf(bitmap.width, bitmap.height).toFloat()
            strokes.forEach { stroke ->
                if (stroke.points.isEmpty()) return@forEach
                val paint =
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = stroke.colorArgb.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = (stroke.widthFraction * minDim).coerceAtLeast(4f)
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.x * bitmap.width, first.y * bitmap.height)
                stroke.points.drop(1).forEach { pt ->
                    path.lineTo(pt.x * bitmap.width, pt.y * bitmap.height)
                }
                if (stroke.points.size == 1) {
                    canvas.drawPoint(first.x * bitmap.width, first.y * bitmap.height, paint)
                } else {
                    canvas.drawPath(path, paint)
                }
            }
        }
    }

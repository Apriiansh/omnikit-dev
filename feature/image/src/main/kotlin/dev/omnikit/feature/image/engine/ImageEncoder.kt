package dev.omnikit.feature.image.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class EncodedImageResult(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
)

@Singleton
class ImageEncoder
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val editProcessor: ImageEditProcessor,
    ) {
        suspend fun readDimensions(uri: Uri): TargetDimensions? =
            withContext(Dispatchers.IO) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        TargetDimensions(opts.outWidth, opts.outHeight)
                    } else {
                        null
                    }
                }.getOrNull()
            }

        suspend fun process(
            uri: Uri,
            options: ImageJobOptions,
        ): EncodedImageResult =
            withContext(Dispatchers.IO) {
                val mime =
                    context.contentResolver
                        .getType(uri)
                        ?.lowercase()
                        .orEmpty()
                if ((mime.contains("heic") || mime.contains("heif")) && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                    error("HEIC input requires Android 9 or newer.")
                }

                val sourceBitmap = decodeBitmap(uri)
                var edited: Bitmap = sourceBitmap
                try {
                    edited = editProcessor.applyEdits(sourceBitmap, options.edit)
                    val target = ImageResizeMath.computeDimensions(edited.width, edited.height, options)
                    val resized =
                        if (target.width != edited.width || target.height != edited.height) {
                            Bitmap.createScaledBitmap(edited, target.width, target.height, true)
                        } else {
                            edited
                        }

                    try {
                        val bytes =
                            when (options.compressionMode) {
                                CompressionMode.QUALITY ->
                                    encode(
                                        resized,
                                        options.format,
                                        options.quality.coerceIn(1, 100),
                                    )
                                CompressionMode.TARGET_SIZE -> {
                                    val targetBytes = options.targetSizeKb.coerceAtLeast(10).toLong() * 1024L
                                    if (options.format == ImageFormat.PNG) {
                                        compressPngToTarget(resized, targetBytes)
                                    } else {
                                        compressLossyToTarget(resized, options.format, targetBytes)
                                    }
                                }
                            }
                        EncodedImageResult(bytes = bytes, width = resized.width, height = resized.height)
                    } finally {
                        if (resized !== edited) resized.recycle()
                    }
                } finally {
                    if (edited !== sourceBitmap) edited.recycle()
                    sourceBitmap.recycle()
                }
            }

        suspend fun renderPreview(
            uri: Uri,
            edit: ImageEditSpec,
            maxDim: Int = 960,
        ): Bitmap =
            withContext(Dispatchers.IO) {
                val base = decodePreviewBitmap(uri, maxDim)
                val baseSpec = edit.copy(boxes = emptyList(), strokes = emptyList())
                if (!baseSpec.hasEdits) return@withContext base
                var result: Bitmap? = null
                try {
                    result = editProcessor.applyEdits(base, baseSpec)
                    result
                } finally {
                    if (result !== base) base.recycle()
                }
            }

        private fun decodePreviewBitmap(
            uri: Uri,
            maxDim: Int,
        ): Bitmap {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > maxDim) {
                        val scale = maxDim.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }
            }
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

        private fun decodeBitmap(uri: Uri): Bitmap =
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

        private fun compressLossyToTarget(
            bitmap: Bitmap,
            format: ImageFormat,
            targetBytes: Long,
        ): ByteArray {
            var lo = 5
            var hi = 95
            var best: ByteArray? = null
            repeat(8) {
                val mid = (lo + hi) / 2
                val candidate = encode(bitmap, format, mid)
                if (candidate.size.toLong() <= targetBytes) {
                    best = candidate
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return best ?: encode(bitmap, format, 5)
        }

        private fun compressPngToTarget(
            bitmap: Bitmap,
            targetBytes: Long,
        ): ByteArray {
            var current = bitmap
            var bytes = encode(current, ImageFormat.PNG, 100)
            var step = 0
            while (canShrinkPng(bytes.size.toLong(), targetBytes, step, current)) {
                val nextW = (current.width * 0.8).toInt().coerceAtLeast(64)
                val nextH = (current.height * 0.8).toInt().coerceAtLeast(64)
                val scaled = Bitmap.createScaledBitmap(current, nextW, nextH, true)
                if (current !== bitmap) current.recycle()
                current = scaled
                bytes = encode(current, ImageFormat.PNG, 100)
                step++
            }
            if (current !== bitmap) current.recycle()
            return bytes
        }

        private fun canShrinkPng(
            currentBytes: Long,
            targetBytes: Long,
            step: Int,
            bitmap: Bitmap,
        ): Boolean = currentBytes > targetBytes && step < 6 && minOf(bitmap.width, bitmap.height) > 64

        private fun encode(
            bitmap: Bitmap,
            format: ImageFormat,
            quality: Int,
        ): ByteArray {
            val stream = ByteArrayOutputStream()
            val compressFormat =
                when (format) {
                    ImageFormat.JPG -> Bitmap.CompressFormat.JPEG
                    ImageFormat.PNG -> Bitmap.CompressFormat.PNG
                    ImageFormat.WEBP ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            @Suppress("DEPRECATION")
                            Bitmap.CompressFormat.WEBP
                        }
                }
            bitmap.compress(compressFormat, quality, stream)
            return stream.toByteArray()
        }
    }

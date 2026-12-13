package dev.omnikit.feature.image.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackgroundRemover
    @Inject
    constructor() {
        private val segmenter by lazy {
            val options =
                SubjectSegmenterOptions
                    .Builder()
                    .enableForegroundBitmap()
                    .build()
            SubjectSegmentation.getClient(options)
        }

        /**
         * Removes the background from [source] using on-device ML Kit Subject Segmentation
         * and composites the subject onto [fill].
         */
        suspend fun applyBackground(
            source: Bitmap,
            fill: BackgroundFill,
        ): Bitmap =
            withContext(Dispatchers.IO) {
                if (fill == BackgroundFill.ORIGINAL) return@withContext source
                val input = InputImage.fromBitmap(source, 0)
                val result = segmenter.process(input).await()
                val fg = result.foregroundBitmap ?: error("Could not detect a foreground subject.")
                try {
                    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    fill.colorInt?.let { bgColor -> canvas.drawColor(bgColor) }
                    canvas.drawBitmap(fg, 0f, 0f, null)
                    out
                } finally {
                    if (fg !== source) fg.recycle()
                }
            }
    }

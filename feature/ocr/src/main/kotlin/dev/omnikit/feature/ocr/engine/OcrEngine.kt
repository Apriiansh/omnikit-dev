package dev.omnikit.feature.ocr.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class OcrResult(
    val fullText: String,
    val blocks: List<String>,
    val wordCount: Int,
    val charCount: Int,
)

object OcrTextStats {
    fun summarize(
        fullText: String,
        blocks: List<String>,
    ): OcrResult {
        val cleaned = fullText.trim()
        val words =
            if (cleaned.isEmpty()) {
                0
            } else {
                cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
            }
        return OcrResult(
            fullText = cleaned,
            blocks = blocks.map { it.trim() }.filter { it.isNotEmpty() },
            wordCount = words,
            charCount = cleaned.length,
        )
    }
}

@Singleton
class OcrEngine
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val recognizer by lazy {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }

        suspend fun recognizeUri(uri: Uri): OcrResult =
            withContext(Dispatchers.IO) {
                val image = InputImage.fromFilePath(context, uri)
                processImage(image)
            }

        suspend fun recognizeFile(file: File): OcrResult = recognizeUri(Uri.fromFile(file))

        suspend fun recognizeBitmap(
            bitmap: Bitmap,
            rotationDegrees: Int = 0,
        ): OcrResult =
            withContext(Dispatchers.IO) {
                val image = InputImage.fromBitmap(bitmap, rotationDegrees)
                processImage(image)
            }

        private suspend fun processImage(image: InputImage): OcrResult {
            val visionText = recognizer.process(image).await()
            val blocks = visionText.textBlocks.map { it.text }
            return OcrTextStats.summarize(visionText.text, blocks)
        }
    }

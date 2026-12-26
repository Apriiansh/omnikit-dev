package dev.omnikit.feature.search.engine

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.omnikit.feature.search.data.DiscoveredFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class ContentKind {
    PDF,
    IMAGE,
    TEXT,
    FILENAME_ONLY,
}

data class ExtractedContent(
    val text: String,
    val isEmbeddable: Boolean,
    val imageUriForMultimodal: String? = null,
)

object FileContentClassifier {
    const val MAX_TEXT_BYTES = 256 * 1024
    private val TEXT_EXTENSIONS = setOf("txt", "md", "markdown", "json", "csv", "log", "xml", "yml", "yaml")

    fun classify(
        mimeType: String,
        displayName: String,
    ): ContentKind {
        val mime = mimeType.trim().lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return when {
            mime == "application/pdf" || ext == "pdf" -> ContentKind.PDF
            mime.startsWith("image/") -> ContentKind.IMAGE
            mime.startsWith("text/") || mime == "application/json" || ext in TEXT_EXTENSIONS -> ContentKind.TEXT
            else -> ContentKind.FILENAME_ONLY
        }
    }

    fun readBoundedUtf8(
        input: InputStream,
        maxBytes: Int = MAX_TEXT_BYTES,
    ): String {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val out = ByteArrayOutputStream()
        var remaining = maxBytes
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read <= 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

interface ContentExtractor {
    suspend fun extract(file: DiscoveredFile): ExtractedContent
}

@Singleton
class AndroidFileContentExtractor
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ContentExtractor {
        @Volatile
        private var pdfBoxReady = false

        private val textRecognizer by lazy {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }

        override suspend fun extract(file: DiscoveredFile): ExtractedContent =
            withContext(Dispatchers.IO) {
                val uri = Uri.parse(file.fileUri)
                when (FileContentClassifier.classify(file.mimeType, file.displayName)) {
                    ContentKind.PDF -> {
                        val text = extractPdfText(uri)
                        ExtractedContent(text = text.ifBlank { file.displayName }, isEmbeddable = true)
                    }
                    ContentKind.IMAGE -> {
                        val text = extractImageOcr(uri)
                        ExtractedContent(
                            text = text.ifBlank { file.displayName },
                            isEmbeddable = true,
                            imageUriForMultimodal = file.fileUri,
                        )
                    }
                    ContentKind.TEXT -> {
                        val text = extractPlainText(uri)
                        ExtractedContent(text = text.ifBlank { file.displayName }, isEmbeddable = true)
                    }
                    ContentKind.FILENAME_ONLY -> {
                        ExtractedContent(text = file.displayName, isEmbeddable = false)
                    }
                }
            }

        private fun extractPdfText(uri: Uri): String {
            if (!pdfBoxReady) {
                PDFBoxResourceLoader.init(context)
                pdfBoxReady = true
            }
            return runCatching {
                val inputStream = context.contentResolver.openInputStream(uri) ?: return@runCatching ""
                inputStream.use { stream ->
                    PDDocument.load(stream).use { doc ->
                        val stripper =
                            PDFTextStripper().apply {
                                startPage = 1
                                endPage = minOf(doc.numberOfPages, MAX_PDF_PAGES)
                            }
                        stripper.getText(doc).trim()
                    }
                }
            }.getOrDefault("")
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun extractImageOcr(uri: Uri): String =
            try {
                val image = InputImage.fromFilePath(context, uri)
                val result = textRecognizer.process(image).await()
                result.text.trim()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }

        private fun extractPlainText(uri: Uri): String =
            runCatching {
                val inputStream = context.contentResolver.openInputStream(uri) ?: return@runCatching ""
                inputStream.use { stream ->
                    FileContentClassifier.readBoundedUtf8(stream).trim()
                }
            }.getOrDefault("")

        private companion object {
            const val MAX_PDF_PAGES = 50
        }
    }

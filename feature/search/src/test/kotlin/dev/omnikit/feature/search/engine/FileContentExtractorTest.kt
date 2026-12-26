package dev.omnikit.feature.search.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class FileContentExtractorTest {
    @Test
    fun classifyMarksPdfImageAndTextFilesAsEmbeddable() {
        assertEquals(ContentKind.PDF, FileContentClassifier.classify("application/pdf", "invoice.pdf"))
        assertEquals(ContentKind.IMAGE, FileContentClassifier.classify("image/png", "screenshot.png"))
        assertEquals(ContentKind.TEXT, FileContentClassifier.classify("text/plain", "notes.txt"))
        assertEquals(ContentKind.TEXT, FileContentClassifier.classify("application/octet-stream", "README.md"))
        assertEquals(ContentKind.TEXT, FileContentClassifier.classify("application/json", "config.json"))
    }

    @Test
    fun classifyMarksUnsupportedBinariesAsFilenameOnly() {
        assertEquals(ContentKind.FILENAME_ONLY, FileContentClassifier.classify("application/zip", "backup.zip"))
        assertEquals(ContentKind.FILENAME_ONLY, FileContentClassifier.classify("video/mp4", "clip.mp4"))
        assertEquals(
            ContentKind.FILENAME_ONLY,
            FileContentClassifier.classify("application/vnd.android.package-archive", "app.apk"),
        )
    }

    @Test
    fun readBoundedUtf8CapsAtMaxBytes() {
        val largeBytes = "x".repeat(300_000).toByteArray(Charsets.UTF_8)

        val text = FileContentClassifier.readBoundedUtf8(ByteArrayInputStream(largeBytes), maxBytes = 256 * 1024)

        assertEquals(256 * 1024, text.length)
        assertTrue(text.all { it == 'x' })
        assertFalse(text.length > 256 * 1024)
    }
}

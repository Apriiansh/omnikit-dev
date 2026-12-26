package dev.omnikit.core.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolDetectorTest {
    @Test
    fun youtubeUrlResolvesToDownloadInFullFlavor() {
        val detector = ToolDetector(youtubeEnabled = true)
        val result = detector.fromUrl("https://youtu.be/dQw4w9WgXcQ")
        assertTrue(result is DetectionResult.DownloadUrl)
    }

    @Test
    fun youtubeUrlIsBlockedInPlayFlavor() {
        val detector = ToolDetector(youtubeEnabled = false)
        val result = detector.fromUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(result is DetectionResult.BlockedYoutubeUrl)
    }

    @Test
    fun socialUrlsResolveToDownloadInBothFlavors() {
        val detector = ToolDetector(youtubeEnabled = false)
        val samples =
            listOf(
                "https://x.com/user/status/123",
                "https://www.instagram.com/reel/abc/",
                "https://www.threads.net/@user/post/123",
                "https://vt.tiktok.com/abc123/",
                "https://fb.watch/xyz/",
            )
        samples.forEach { url ->
            assertTrue("Expected DownloadUrl for $url", detector.fromUrl(url) is DetectionResult.DownloadUrl)
        }
    }

    @Test
    fun mimeTypesMapToExpectedTools() {
        val detector = ToolDetector(youtubeEnabled = true)
        assertEquals(
            DetectionResult.MatchingTools(listOf(Tool.IMAGE, Tool.OCR, Tool.PDF)),
            detector.fromMime("image/jpeg"),
        )
        assertEquals(
            DetectionResult.MatchingTools(listOf(Tool.VIDEO)),
            detector.fromMime("video/mp4"),
        )
        assertEquals(
            DetectionResult.MatchingTools(listOf(Tool.PDF)),
            detector.fromMime("application/pdf"),
        )
        assertEquals(DetectionResult.Unknown, detector.fromMime("text/plain"))
    }

    @Test
    fun toolEnumIncludesSearch() {
        assertTrue(Tool.SEARCH in Tool.entries)
    }
}

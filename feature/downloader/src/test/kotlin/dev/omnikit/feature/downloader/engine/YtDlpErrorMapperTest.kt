package dev.omnikit.feature.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class YtDlpErrorMapperTest {
    @Test
    fun mapsCommonYtDlpErrors() {
        assertEquals(
            "This video is private.",
            YtDlpErrorMapper.toUserMessage("ERROR: [youtube] abc: Private video. Sign in if you have access"),
        )
        assertEquals(
            "Login required or platform bot check triggered.",
            YtDlpErrorMapper.toUserMessage("ERROR: Sign in to confirm you're not a bot"),
        )
        assertEquals(
            "Engine may be outdated. Try Update engine in Settings.",
            YtDlpErrorMapper.toUserMessage("ERROR: Unable to extract uploader id"),
        )
        assertEquals(
            "This link is not supported.",
            YtDlpErrorMapper.toUserMessage("ERROR: Unsupported URL: https://example.com"),
        )
    }
}

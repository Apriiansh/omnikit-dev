package dev.omnikit.core.detect

import java.net.URI

enum class Tool {
    DOWNLOAD,
    VIDEO,
    IMAGE,
    PDF,
    OCR,
    SEARCH,
    WATERMARK,
}

object SupportedHosts {
    val YOUTUBE: Set<String> = setOf("youtube.com", "youtu.be", "youtube-nocookie.com")
    val SOCIAL: Set<String> =
        setOf(
            "facebook.com",
            "fb.watch",
            "x.com",
            "twitter.com",
            "threads.net",
            "threads.com",
            "instagram.com",
            "tiktok.com",
            "vm.tiktok.com",
            "vt.tiktok.com",
        )
    val ALL: Set<String> = YOUTUBE + SOCIAL
}

sealed interface DetectionResult {
    data class DownloadUrl(
        val url: String,
        val host: String,
    ) : DetectionResult

    data class BlockedYoutubeUrl(
        val url: String,
    ) : DetectionResult

    data class MatchingTools(
        val tools: List<Tool>,
    ) : DetectionResult

    data object Unknown : DetectionResult
}

/**
 * Resolves a pasted URL or file MIME type to the matching tool or tools.
 */
class ToolDetector(
    private val youtubeEnabled: Boolean,
) {
    fun fromUrl(raw: String): DetectionResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return DetectionResult.Unknown
        val normalized = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val host =
            runCatching { URI(normalized).host?.lowercase()?.removePrefix("www.") }
                .getOrNull()
                ?.takeIf { it.contains('.') }
                ?: return DetectionResult.Unknown

        val isYoutube = SupportedHosts.YOUTUBE.any { matchesHost(host, it) }
        if (isYoutube) {
            return if (youtubeEnabled) {
                DetectionResult.DownloadUrl(url = normalized, host = host)
            } else {
                DetectionResult.BlockedYoutubeUrl(url = normalized)
            }
        }

        val isSupportedSocial = SupportedHosts.SOCIAL.any { matchesHost(host, it) }
        return if (isSupportedSocial) {
            DetectionResult.DownloadUrl(url = normalized, host = host)
        } else {
            DetectionResult.Unknown
        }
    }

    fun fromMime(mime: String?): DetectionResult {
        val value = mime?.trim()?.lowercase().orEmpty()
        val tools =
            when {
                value.startsWith("video/") || value.startsWith("audio/") -> listOf(Tool.VIDEO)
                value.startsWith("image/") -> listOf(Tool.IMAGE, Tool.OCR, Tool.PDF)
                value == "application/pdf" -> listOf(Tool.PDF)
                else -> emptyList()
            }
        return if (tools.isEmpty()) DetectionResult.Unknown else DetectionResult.MatchingTools(tools)
    }

    private fun matchesHost(
        host: String,
        domain: String,
    ): Boolean = host == domain || host.endsWith(".$domain")
}

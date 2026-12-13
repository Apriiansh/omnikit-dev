package dev.omnikit.feature.downloader.engine

/**
 * Maps raw yt-dlp exceptions to short, clear user-facing messages.
 */
object YtDlpErrorMapper {
    private val rules: List<Pair<List<String>, String>> =
        listOf(
            listOf("private video", "this video is private") to "This video is private.",
            listOf("sign in to confirm", "login required", "cookies") to
                "Login required or platform bot check triggered.",
            listOf("video unavailable", "not available") to "This video is unavailable or deleted.",
            listOf("unsupported url") to "This link is not supported.",
            listOf("http error 429", "too many requests") to "Rate limited by the platform. Try again later.",
            listOf("unable to extract", "signature extraction") to
                "Engine may be outdated. Try Update engine in Settings.",
            listOf("no internet", "failed to resolve", "timed out") to
                "Network error. Check your internet connection.",
        )

    fun toUserMessage(raw: String?): String {
        val text = raw?.lowercase().orEmpty()
        val matched = rules.firstOrNull { (keys, _) -> keys.any { text.contains(it) } }?.second
        return matched ?: raw?.lines()?.lastOrNull { it.isNotBlank() }?.take(220) ?: "Download failed."
    }
}

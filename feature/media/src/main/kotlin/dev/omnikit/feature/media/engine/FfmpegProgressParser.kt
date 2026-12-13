package dev.omnikit.feature.media.engine

/**
 * Parses FFmpeg `-progress pipe:1` key=value lines into a 0..1 progress fraction.
 */
object FfmpegProgressParser {
    fun parseFraction(
        line: String,
        totalDurationUs: Long,
    ): Float? {
        if (totalDurationUs <= 0L) return null
        val trimmed = line.trim()
        val rawUs =
            when {
                trimmed.startsWith("out_time_us=") -> trimmed.substringAfter('=').toLongOrNull()
                trimmed.startsWith("out_time_ms=") -> trimmed.substringAfter('=').toLongOrNull()
                else -> null
            } ?: return null
        if (rawUs < 0L) return null
        return (rawUs.toFloat() / totalDurationUs.toFloat()).coerceIn(0f, 1f)
    }
}

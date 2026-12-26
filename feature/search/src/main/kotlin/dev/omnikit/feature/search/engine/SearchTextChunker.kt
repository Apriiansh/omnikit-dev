package dev.omnikit.feature.search.engine

/**
 * Splits extracted file text into bounded chunks and selects safe MRL vector sizes.
 */
object SearchTextChunker {
    const val DEFAULT_TARGET_CHARS = 700
    const val DEFAULT_OVERLAP_CHARS = 100
    const val DEFAULT_MAX_CHUNKS = 24
    const val DEFAULT_MRL_DIMENSION = 256

    fun chunk(
        text: String,
        targetChars: Int = DEFAULT_TARGET_CHARS,
        overlapChars: Int = DEFAULT_OVERLAP_CHARS,
        maxChunks: Int = DEFAULT_MAX_CHUNKS,
    ): List<String> {
        val normalized = text.trim()
        if (normalized.isEmpty() || targetChars <= 0 || maxChunks <= 0) return emptyList()
        val safeOverlap = overlapChars.coerceIn(0, (targetChars / 2).coerceAtLeast(0))
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < normalized.length && chunks.size < maxChunks) {
            val end = findChunkEnd(normalized, start, targetChars)
            val slice = normalized.substring(start, end).trim()
            if (slice.isNotEmpty()) {
                chunks.add(slice)
            }
            if (end >= normalized.length) break
            val nextStart = adjustStartForSurrogate(normalized, (end - safeOverlap).coerceAtLeast(start + 1))
            start = if (nextStart > start) nextStart else end
        }
        return chunks
    }

    fun truncateSurrogateSafe(
        text: String,
        maxChars: Int,
    ): String {
        if (text.length <= maxChars) return text
        var end = maxChars.coerceAtLeast(0)
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) {
            end -= 1
        }
        return text.substring(0, end).trimEnd()
    }

    fun selectMrlDimension(
        supportedDimensions: List<Int>,
        targetDimension: Int = DEFAULT_MRL_DIMENSION,
    ): Int? = targetDimension.takeIf { supportedDimensions.size > 1 && it in supportedDimensions }

    private fun findChunkEnd(
        text: String,
        start: Int,
        targetChars: Int,
    ): Int {
        val rawEnd = (start + targetChars).coerceAtMost(text.length)
        if (rawEnd >= text.length) return text.length

        val minBreak = start + (targetChars / 2)
        val sentenceBreak = findLastBoundary(text, rawEnd, minBreak) { it == '.' || it == '\n' }
        val wordBreak =
            if (sentenceBreak > 0) {
                sentenceBreak
            } else {
                findLastBoundary(text, rawEnd, minBreak) { it.isWhitespace() }
            }
        val chosen = if (wordBreak > start) wordBreak else rawEnd
        return if (chosen > start && Character.isHighSurrogate(text[chosen - 1])) chosen - 1 else chosen
    }

    private fun findLastBoundary(
        text: String,
        rawEnd: Int,
        minBreak: Int,
        predicate: (Char) -> Boolean,
    ): Int {
        for (i in rawEnd downTo minBreak + 1) {
            if (predicate(text[i - 1])) return i
        }
        return -1
    }

    private fun adjustStartForSurrogate(
        text: String,
        index: Int,
    ): Int {
        if (index in 1 until text.length && Character.isLowSurrogate(text[index])) {
            return index + 1
        }
        return index
    }
}

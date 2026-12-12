package dev.omnikit.feature.pdf.engine

/**
 * Parses 1-based page range strings like "1-3, 5, 8-10" into 0-based page indices.
 */
object PdfPageRangeParser {
    fun parse(
        expression: String,
        pageCount: Int,
    ): List<Int> {
        require(pageCount > 0) { "PDF has no pages." }
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return (0 until pageCount).toList()

        val result = linkedSetOf<Int>()
        val tokens = trimmed.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        require(tokens.isNotEmpty()) { "Enter at least one page number." }

        for (token in tokens) {
            if (token.contains('-')) {
                val parts = token.split('-')
                require(parts.size == 2) { "Invalid range: $token" }
                val start = parts[0].trim().toIntOrNull() ?: error("Invalid page number in: $token")
                val end = parts[1].trim().toIntOrNull() ?: error("Invalid page number in: $token")
                require(start in 1..pageCount && end in 1..pageCount && start <= end) {
                    "Range $token is outside 1..$pageCount."
                }
                for (p in start..end) result.add(p - 1)
            } else {
                val page = token.toIntOrNull() ?: error("Invalid page number: $token")
                require(page in 1..pageCount) { "Page $page is outside 1..$pageCount." }
                result.add(page - 1)
            }
        }
        return result.toList()
    }
}

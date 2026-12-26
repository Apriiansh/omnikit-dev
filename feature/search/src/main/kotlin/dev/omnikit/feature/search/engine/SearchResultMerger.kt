package dev.omnikit.feature.search.engine

import dev.omnikit.feature.search.data.SearchHit
import dev.omnikit.feature.search.data.SearchResultItem
import kotlin.math.roundToInt

/**
 * Deduplicates search chunks by file URI and merges semantic and keyword hits.
 */
object SearchResultMerger {
    const val DEFAULT_LIMIT = 30

    fun merge(
        semanticHits: List<SearchHit>,
        keywordHits: List<SearchHit>,
        limit: Int = DEFAULT_LIMIT,
    ): List<SearchResultItem> {
        val bestSemanticByUri = LinkedHashMap<String, SearchHit>()
        for (hit in semanticHits) {
            val current = bestSemanticByUri[hit.fileUri]
            val score = hit.semanticScore ?: Double.NEGATIVE_INFINITY
            val currentScore = current?.semanticScore ?: Double.NEGATIVE_INFINITY
            if (current == null || score > currentScore) {
                bestSemanticByUri[hit.fileUri] = hit
            }
        }

        val sortedSemantic =
            bestSemanticByUri.values
                .sortedByDescending { it.semanticScore ?: Double.NEGATIVE_INFINITY }
                .map { hit ->
                    SearchResultItem(
                        fileUri = hit.fileUri,
                        fileName = hit.fileName,
                        mimeType = hit.mimeType,
                        snippet = hit.snippet,
                        matchPercent = hit.semanticScore?.let(::normalizePercent),
                    )
                }

        val seenUris = bestSemanticByUri.keys.toMutableSet()
        val appendedKeyword = mutableListOf<SearchResultItem>()
        for (hit in keywordHits) {
            if (seenUris.add(hit.fileUri)) {
                appendedKeyword.add(
                    SearchResultItem(
                        fileUri = hit.fileUri,
                        fileName = hit.fileName,
                        mimeType = hit.mimeType,
                        snippet = hit.snippet,
                        matchPercent = null,
                    ),
                )
            }
        }

        return (sortedSemantic + appendedKeyword).take(limit)
    }

    private fun normalizePercent(score: Double): Int = (score * 100.0).roundToInt().coerceIn(0, 100)
}

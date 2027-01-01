package com.spectro.app.features.search.data

import com.spectro.app.features.home.data.HomeItem
import com.spectro.app.features.home.data.HomeItemKind

// Scores and filters YouTube Music search results so irrelevant/semantic-drift songs and
// unofficial covers do not outrank the original artist while preserving YouTube Music's popularity order.
internal object SearchRelevance {
    private val FillerWords = setOf(
        "dari", "oleh", "dan", "yang", "lagu", "musik", "by", "from", "the", "song", "music",
        "ft", "feat", "featuring", "official", "video", "audio", "lirik", "lyrics"
    )

    private val DerivativeMarkers = listOf(
        "cover", "karaoke", "slowed", "reverb", "sped up", "speed up", "nightcore",
        "8d audio", "bass boosted", "bass boost", "tutorial", "piano cover", "guitar cover",
        "drum cover", "vocal cover", "ai cover", "acoustic cover", "fancam", "parody",
        "reaction", "lirik terjemahan", "terjemahan", "koplo", "jedag jedug", "backing track",
        "fingerstyle", "synthesia", "instrumental", "tribute", "made famous by",
        "originally performed by", "in the style of", "bootleg", "mashup", "music box",
        "lullaby", "piano version", "guitar version", "violin version", "cello version",
        "ukulele cover", "saxophone cover", "chipmunk", "tiktok version", "viral tiktok",
        "live at", "live session"
    )

    private val ShortBoundaryMarkers = listOf("8d", "remix", "flip")

    private fun normalize(text: String): String =
        text.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    internal fun queryTokens(query: String): List<String> {
        val raw = normalize(query).split(" ").filter { it.length >= 2 }
        val filtered = raw.filterNot { it in FillerWords }
        return if (filtered.isNotEmpty()) filtered else raw
    }

    private fun tokenMatches(token: String, normText: String, words: Set<String>): Boolean {
        if (token in words) return true
        // Only allow prefix matching for longer tokens so short words ("la", "in", "on") do not cause false positives
        if (token.length >= 4) {
            return words.any { it.startsWith(token) } || (token.length >= 5 && normText.contains(token))
        }
        return false
    }

    private fun isDerivative(item: HomeItem, queryNorm: String): Boolean {
        val titleLower = item.title.lowercase()
        val artistLower = (item.artists.joinToString(" ") + " " + (item.author ?: "")).lowercase()
        val combined = "$titleLower $artistLower"
        if (DerivativeMarkers.any { marker -> combined.contains(marker) && !queryNorm.contains(marker) }) {
            return true
        }
        val combinedWords = normalize(combined).split(" ").toSet()
        return ShortBoundaryMarkers.any { marker -> marker in combinedWords && !queryNorm.split(" ").contains(marker) }
    }

    private fun scoreItem(item: HomeItem, queryNorm: String, tokens: List<String>, originalIndex: Int = 0): Int {
        if (tokens.isEmpty()) return 0

        val titleNorm = normalize(item.title)
        val artistNorm = normalize((item.artists + listOfNotNull(item.author)).joinToString(" "))
        val metaNorm = normalize(listOfNotNull(item.lineText, item.typeText).joinToString(" "))
        val fullNorm = "$titleNorm $artistNorm $metaNorm".trim()

        val titleWords = titleNorm.split(" ").filter { it.isNotEmpty() }.toSet()
        val artistWords = artistNorm.split(" ").filter { it.isNotEmpty() }.toSet()
        val fullWords = fullNorm.split(" ").filter { it.isNotEmpty() }.toSet()

        var matchedTitle = 0
        var matchedArtist = 0
        var matchedAny = 0

        for (token in tokens) {
            val inTitle = tokenMatches(token, titleNorm, titleWords)
            val inArtist = tokenMatches(token, artistNorm, artistWords)
            val inAny = inTitle || inArtist || tokenMatches(token, fullNorm, fullWords)
            if (inTitle) matchedTitle++
            if (inArtist) matchedArtist++
            if (inAny) matchedAny++
        }

        if (matchedAny == 0) return 0

        var score = matchedAny * 120
        score += matchedTitle * 70
        score += matchedArtist * 70

        val allTokensMatched = matchedAny == tokens.size
        // Strong bonus only when every meaningful query token matched across title + artist
        if (allTokensMatched) {
            score += 600
        }

        // Exact title+artist match or exact title match (only full bonus when all tokens matched or query is single-token)
        val titlePlusArtist = "$titleNorm $artistNorm".trim()
        val artistPlusTitle = "$artistNorm $titleNorm".trim()
        if (titlePlusArtist == queryNorm || artistPlusTitle == queryNorm) {
            score += 500
        } else if (titleNorm == queryNorm && (allTokensMatched || tokens.size == 1)) {
            score += 300
        } else if (allTokensMatched && titleNorm.isNotEmpty() && queryNorm.contains(titleNorm) && titleNorm.length >= 3) {
            score += 200
        } else if (allTokensMatched && titleNorm.startsWith(tokens.first())) {
            score += 80
        }

        // Preserve YouTube Music's own popularity/original-artist ordering among matching candidates
        val rankBonus = ((25 - originalIndex.coerceAtMost(25)) * 6)
        score += rankBonus

        // Strongly penalize covers/edits/live tributes unless user explicitly asked for them
        if (isDerivative(item, queryNorm)) {
            score -= 650
        } else if (item.kind == HomeItemKind.Song && !item.isVideoType) {
            score += 50
        }

        return score.coerceAtLeast(1)
    }

    fun refine(query: String, page: SearchPage, category: SearchCategory): SearchPage {
        val tokens = queryTokens(query)
        if (tokens.isEmpty()) return page
        val queryNorm = normalize(query)

        val scoredItems = page.items.mapIndexed { index, item ->
            Triple(item, scoreItem(item, queryNorm, tokens, index), index)
        }
        val matchedItems = scoredItems.filter { it.second > 0 }

        val topScore = page.topMatch?.let { scoreItem(it, queryNorm, tokens, originalIndex = 0) } ?: 0
        val hasStrongMatches = matchedItems.any { it.second >= 600 } || matchedItems.size >= 2 || topScore >= 600

        if (!hasStrongMatches && matchedItems.isEmpty() && topScore == 0) {
            // Descriptive / mood / genre search (no literal token overlap): keep YouTube's results untouched
            return page
        }

        val filteredTop = page.topMatch?.takeIf { topScore > 0 || !hasStrongMatches }

        val rankedPool = if (hasStrongMatches) {
            matchedItems
                .sortedWith(compareByDescending<Triple<HomeItem, Int, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
        } else {
            scoredItems
                .sortedWith(compareByDescending<Triple<HomeItem, Int, Int>> { it.second > 0 }.thenByDescending { it.second }.thenBy { it.third })
                .map { it.first }
        }

        // Only replace YouTube's topMatch if it is missing, irrelevant, derivative, or clearly outscored on token coverage
        var finalTop = filteredTop
        var finalItems = rankedPool
        if (category == SearchCategory.All) {
            val bestCandidate = rankedPool.firstOrNull()
            val bestScore = bestCandidate?.let { scoreItem(it, queryNorm, tokens, originalIndex = 0) } ?: 0
            if (finalTop == null && bestCandidate != null) {
                finalTop = bestCandidate
                finalItems = rankedPool.filterNot { it.id == bestCandidate.id }
            } else if (finalTop != null && bestCandidate != null &&
                ((isDerivative(finalTop, queryNorm) && !isDerivative(bestCandidate, queryNorm)) ||
                    (bestScore >= topScore + 300 && !isDerivative(bestCandidate, queryNorm)))
            ) {
                finalTop = bestCandidate
                finalItems = rankedPool.filterNot { it.id == bestCandidate.id }
            }
        }

        return page.copy(topMatch = finalTop, items = finalItems)
    }
}

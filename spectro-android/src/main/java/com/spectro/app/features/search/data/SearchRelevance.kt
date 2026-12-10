package com.spectro.app.features.search.data

import com.spectro.app.features.home.data.HomeItem
import com.spectro.app.features.home.data.HomeItemKind

// Scores and filters YouTube Music search results so irrelevant/semantic-drift songs (e.g. unrelated seasonal songs) do not pollute exact searches
internal object SearchRelevance {
    private val FillerWords = setOf(
        "dari", "oleh", "dan", "yang", "lagu", "musik", "by", "from", "the", "song", "music",
        "ft", "feat", "featuring", "official", "video", "audio", "lirik", "lyrics"
    )

    private val DerivativeMarkers = listOf(
        "cover", "karaoke", "slowed", "reverb", "sped up", "speed up", "nightcore",
        "8d audio", "bass boosted", "tutorial", "piano cover", "guitar cover",
        "drum cover", "vocal cover", "ai cover", "fancam", "parody", "reaction",
        "lirik terjemahan", "terjemahan", "koplo", "jedag jedug", "backing track",
        "fingerstyle", "synthesia", "instrumental"
    )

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

    private fun isDerivative(item: HomeItem, queryNorm: String): Boolean {
        val titleLower = item.title.lowercase()
        val artistLower = (item.artists.joinToString(" ") + " " + (item.author ?: "")).lowercase()
        val combined = "$titleLower $artistLower"
        return DerivativeMarkers.any { marker ->
            combined.contains(marker) && !queryNorm.contains(marker)
        }
    }

    private fun scoreItem(item: HomeItem, queryNorm: String, tokens: List<String>): Int {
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
            val inTitle = token in titleWords || titleNorm.contains(token)
            val inArtist = token in artistWords || artistNorm.contains(token)
            val inAny = inTitle || inArtist || (token in fullWords || fullNorm.contains(token))
            if (inTitle) matchedTitle++
            if (inArtist) matchedArtist++
            if (inAny) matchedAny++
        }

        if (matchedAny == 0) return 0

        var score = matchedAny * 100
        score += matchedTitle * 80
        score += matchedArtist * 60

        // All meaningful query tokens matched across title + artist
        if (matchedAny == tokens.size) {
            score += 500
        }

        // Exact title match (or query equals "title artist" / "artist title")
        if (titleNorm == queryNorm || "$titleNorm $artistNorm".trim() == queryNorm || "$artistNorm $titleNorm".trim() == queryNorm) {
            score += 1000
        } else if (titleNorm.isNotEmpty() && queryNorm.contains(titleNorm) && titleNorm.length >= 3) {
            score += 350
        } else if (titleNorm.startsWith(tokens.first())) {
            score += 150
        }

        // Prefer official songs/albums/artists over derivative covers/edits unless user asked for them
        if (isDerivative(item, queryNorm)) {
            score -= 450
        } else if (item.kind == HomeItemKind.Song && !item.isVideoType) {
            score += 40
        }

        return score.coerceAtLeast(1)
    }

    fun refine(query: String, page: SearchPage, category: SearchCategory): SearchPage {
        val tokens = queryTokens(query)
        if (tokens.isEmpty()) return page
        val queryNorm = normalize(query)

        val scoredItems = page.items.mapIndexed { index, item ->
            Triple(item, scoreItem(item, queryNorm, tokens), index)
        }
        val matchedItems = scoredItems.filter { it.second > 0 }

        // If YouTube Music returned matches for the user's words, drop unrelated zero-overlap items
        // (such as "Merry Christmas, Please Don't Call - Bleachers" when searching "December Neck Deep").
        val topScore = page.topMatch?.let { scoreItem(it, queryNorm, tokens) } ?: 0
        val hasStrongMatches = matchedItems.any { it.second >= 500 } || matchedItems.size >= 2 || topScore >= 500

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

        // If topMatch is missing/irrelevant or is a derivative upload while an exact official match exists, promote best match
        var finalTop = filteredTop
        var finalItems = rankedPool
        if (category == SearchCategory.All) {
            val bestCandidate = rankedPool.firstOrNull()
            val bestScore = bestCandidate?.let { scoreItem(it, queryNorm, tokens) } ?: 0
            if (finalTop == null && bestCandidate != null) {
                finalTop = bestCandidate
                finalItems = rankedPool.filterNot { it.id == bestCandidate.id }
            } else if (finalTop != null && bestCandidate != null && isDerivative(finalTop, queryNorm) && !isDerivative(bestCandidate, queryNorm) && bestScore >= topScore) {
                finalTop = bestCandidate
                finalItems = rankedPool.filterNot { it.id == bestCandidate.id }
            }
        }

        return page.copy(topMatch = finalTop, items = finalItems)
    }
}

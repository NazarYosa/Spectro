package com.spectro.app.core.playback

// Android context and web storage
import android.content.Context
import android.webkit.CookieManager
// Collections
import java.util.concurrent.ConcurrentHashMap
// Coroutines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
// JSON parsing
import org.json.JSONObject
// Project resources
import com.spectro.app.core.innertube.InnerTubeClient
import com.spectro.app.features.home.data.ArtistJoiners
import com.spectro.app.features.home.data.HomeParser
import com.spectro.app.features.home.data.VideoTypes
import com.spectro.app.features.settings.data.ContentPrefs
import com.spectro.app.core.innertube.MusicOrigin
import com.spectro.app.core.innertube.VisitorStore
import com.spectro.app.core.innertube.YouTubeSession
import com.spectro.app.core.innertube.arrayAt
import com.spectro.app.core.innertube.deviceLocale
import com.spectro.app.core.innertube.objectAt
import com.spectro.app.core.innertube.objects
import com.spectro.app.core.innertube.stringAt
import com.spectro.app.features.auth.data.Entry
import com.spectro.app.features.auth.data.EntryStore
import com.spectro.app.core.history.PlayHistory

// Prefix of the endless radio YouTube Music builds from a song
internal const val RadioPrefix = "RDAMVM"

// Units of a duration such as 3:45 or 1:02:30
private const val SecondsPerMinute = 60L
private const val SecondsPerHour = 3600L
private const val MillisPerSecond = 1000L

// The mark that ends the artists in the line under a song
private const val BylineDivider = "\u2022"

// How many more times a radio is asked when it comes back empty or fails, and how long it waits before each one
private const val RadioRetries = 2
private const val RadioRetryMillis = 600L

// Prefix of the id of the page of an album
private const val AlbumPagePrefix = "MPRE"

// Official audio vs user-generated upload types
private const val OfficialAudioType = "MUSIC_VIDEO_TYPE_ATV"
private const val UploadType = "MUSIC_VIDEO_TYPE_UGC"

// How the queue should be populated when starting playback of a track
enum class RadioMode {
    SpectroSmart,
    YouTubeMusicMix
}

// Pages a song leads to, the ids of its artists and of its album when it has one, with the name of the album
class TrackLinks(
    // The artists in the order the song shows them, each with its name and its id, empty when the artist has no page
    val artists: List<Pair<String, String>>,
    val albumId: String?,
    val albumName: String? = null,
    // The name of the song as YouTube Music shows it
    val title: String? = null,
    // True for a video someone uploaded, whose artists are the channel and not the ones of the song
    val isUpload: Boolean = false
) {}

// One page of a radio, with what is needed to ask the next one
class RadioPage(
    val tracks: List<PlayableTrack>,
    val playlistId: String,
    val continuation: String?
)

private data class CandidateTrack(
    val track: PlayableTrack,
    val albumName: String?,
    val isUgc: Boolean,
    val isOfficialAudio: Boolean,
    val rawRank: Int
)

private class RawRadioPage(
    val candidates: List<CandidateTrack>,
    val playlistId: String,
    val continuation: String?
)

private fun cleanTitle(title: String): String =
    title.lowercase()
        .replace(Regex("""\s*[\(\[](feat\.|ft\.|official|video|audio|lyrics|hd|remix).*?[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""[^a-z0-9]"""), "")
        .trim()

private val ExcludedKeywords = listOf(
    "cover", "karaoke", "instrumental", "acoustic", "slowed", "reverb",
    "sped up", "speed up", "tribute", "parody", "remake", "guitar cover",
    "piano cover", "drum cover", "vocal cover", "ai cover", "fancam",
    "reaction", "live at", "live from", "live in", "unreleased", "snippet",
    "teaser", "full album", "1 hour", "1hour", "loop", "bass boosted",
    "nightcore", "8d audio", "tiktok version", "live concert", "live performance",
    "mashup", "aesthetic", "edit", "tutorial", "fingerstyle", "short", "shorts",
    "synthesia", "chords", "backing track", "whatsapp status", "status video",
    "top nhạc", "kompilasi", "compilation", "kumpulan lagu",
    "only the best part", "best part", "intro only", "outro", "jedag jedug", "koplo"
)

private fun isDerivativeOrJunk(candidate: CandidateTrack, seedTitle: String?): Boolean {
    if (candidate.isUgc) return true
    val title = candidate.track.title
    val artist = candidate.track.artist
    val lowerTitle = title.lowercase()
    val lowerArtist = (artist ?: "").lowercase()
    val lowerSeed = (seedTitle ?: "").lowercase()
    if (ExcludedKeywords.any { kw -> !lowerSeed.contains(kw) && (lowerTitle.contains(kw) || lowerArtist.contains(kw)) }) return true
    if (!lowerSeed.contains("live")) {
        if (lowerTitle.contains("(live") || lowerTitle.contains("[live") || lowerTitle.contains("live version") || lowerTitle.contains("live audio")) {
            return true
        }
    }
    if (seedTitle != null) {
        val cSeed = cleanTitle(seedTitle)
        val cTarget = cleanTitle(title)
        if (cSeed.isNotEmpty() && (cSeed == cTarget || cSeed.contains(cTarget) || cTarget.contains(cSeed))) return true
    }
    return false
}

// Scores and tiers candidates so established, recognizable studio hits and familiar artists stay in the top Up Next slots
// while rotating recently-queued tracks so every play produces a fresh, different sequence.
private fun organizePopularQueue(
    candidates: List<CandidateTrack>,
    seedArtist: String?,
    familiarArtists: Set<String> = emptySet(),
    recentIds: Set<String> = emptySet()
): List<PlayableTrack> {
    if (candidates.size <= 1) return candidates.map { it.track }

    val normalizedSeedArtist = (seedArtist ?: "").lowercase().trim()
    val artistFrequency = mutableMapOf<String, Int>()
    for (c in candidates) {
        val primary = (c.track.artist ?: "").lowercase().split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()
        if (primary.isNotEmpty()) artistFrequency[primary] = (artistFrequency[primary] ?: 0) + 1
    }

    val scored = candidates.map { c ->
        val titleLower = c.track.title.lowercase().trim()
        val artistLower = (c.track.artist ?: "").lowercase().trim()
        val primaryArtist = artistLower.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()
        val albumLower = (c.albumName ?: "").lowercase().trim()

        val isSeedArtist = normalizedSeedArtist.isNotEmpty() &&
            (artistLower.contains(normalizedSeedArtist) || normalizedSeedArtist.contains(artistLower))
        val isFamiliarArtist = familiarArtists.isNotEmpty() &&
            familiarArtists.any { fam -> fam.length >= 2 && (artistLower.contains(fam) || fam.contains(primaryArtist)) }
        val hasStudioAlbum = albumLower.isNotEmpty() && albumLower != "single" && albumLower != titleLower
        val freq = artistFrequency[primaryArtist] ?: 1

        var score = (50 - c.rawRank).coerceAtLeast(0) * 8
        if (c.isOfficialAudio) score += 120
        if (hasStudioAlbum) score += 280
        if (isSeedArtist) score += 160
        if (isFamiliarArtist) score += 360
        if (freq >= 2) score += 160
        if (!hasStudioAlbum && !isSeedArtist && !isFamiliarArtist && freq == 1) score -= 180
        if (c.track.id in recentIds) score -= 260
        if (c.track.artworkUrl != null) score += 20

        Triple(c, score, isSeedArtist)
    }.sortedByDescending { it.second }

    var seedArtistCount = 0
    val artistTotalCount = mutableMapOf<String, Int>()
    val topHitsPool = mutableListOf<PlayableTrack>()
    val midHitsPool = mutableListOf<PlayableTrack>()
    val deepPool = mutableListOf<PlayableTrack>()

    for ((c, _, isSeedArtist) in scored) {
        val primary = (c.track.artist ?: "").lowercase().split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()
        val count = artistTotalCount[primary] ?: 0
        if (primary.isNotEmpty() && count >= 3) {
            deepPool.add(c.track)
            continue
        }
        if (primary.isNotEmpty()) artistTotalCount[primary] = count + 1

        if (isSeedArtist) {
            if (seedArtistCount < 2 && topHitsPool.size < 12) {
                seedArtistCount++
                topHitsPool.add(c.track)
            } else if (midHitsPool.size < 14) {
                midHitsPool.add(c.track)
            } else {
                deepPool.add(c.track)
            }
        } else {
            when {
                topHitsPool.size < 10 -> topHitsPool.add(c.track)
                midHitsPool.size < 14 -> midHitsPool.add(c.track)
                else -> deepPool.add(c.track)
            }
        }
    }

    // Windowed shuffle preserves tier quality while ensuring every replay produces a fresh sequence
    val shuffledTop = topHitsPool.shuffled()
    val shuffledMid = midHitsPool.shuffled()
    val shuffledDeep = deepPool.shuffled()

    fun interleave(tracks: List<PlayableTrack>, initialArtist: String?): List<PlayableTrack> {
        val result = mutableListOf<PlayableTrack>()
        val pool = tracks.toMutableList()
        var lastArtist = (initialArtist ?: "").lowercase().trim()

        while (pool.isNotEmpty()) {
            var pickIdx = pool.indexOfFirst { t ->
                val a = (t.artist ?: "").lowercase().trim()
                a.isNotEmpty() && !lastArtist.contains(a) && !a.contains(lastArtist)
            }
            if (pickIdx == -1) pickIdx = 0
            val chosen = pool.removeAt(pickIdx)
            result.add(chosen)
            lastArtist = (chosen.artist ?: "").lowercase().trim()
        }
        return result
    }

    val primaryCurated = interleave(shuffledTop, seedArtist)
    val afterPrimary = primaryCurated.lastOrNull()?.artist ?: seedArtist
    val midCurated = interleave(shuffledMid, afterPrimary)
    val afterMid = midCurated.lastOrNull()?.artist ?: afterPrimary
    val deepCurated = interleave(shuffledDeep, afterMid)

    return primaryCurated + midCurated + deepCurated
}

// The radio of a song, the queue YouTube Music plays after it, adapted from Metrolist (GPL-3.0)
internal object RadioQueue {
    // Rolling in-memory history of recently queued track IDs so replaying the same song always yields a fresh queue
    private val recentMixHistory = ArrayDeque<String>()
    private val recentSmartHistory = ArrayDeque<String>()
    private const val RecentHistoryCap = 120
    private const val MixWindowSize = 6

    private fun snapshot(history: ArrayDeque<String>): Set<String> = synchronized(history) { history.toSet() }

    private fun remember(history: ArrayDeque<String>, tracks: List<PlayableTrack>) {
        synchronized(history) {
            for (t in tracks.take(20)) {
                history.remove(t.id)
                history.addLast(t.id)
                while (history.size > RecentHistoryCap) history.removeFirst()
            }
        }
    }

    private suspend fun familiarArtistsOf(context: Context): Set<String> = withContext(Dispatchers.IO) {
        runCatching {
            val top = PlayHistory.topArtistTexts(context, 40)
            val followed = PlayHistory.followedArtistNames(context)
            (top + followed)
                .flatMap { it.split(",", "&", "feat.", "ft.") }
                .map { it.trim().lowercase() }
                .filter { it.length >= 2 }
                .toSet()
        }.getOrDefault(emptySet())
    }

    // Shuffles YouTube Music's native mix in small local windows and rotates recently-heard tracks so every play feels fresh
    private fun freshNativeMix(tracks: List<PlayableTrack>, recentIds: Set<String>): List<PlayableTrack> {
        val (fresh, seen) = tracks.partition { it.id !in recentIds }
        val shuffledFresh = fresh.chunked(MixWindowSize).flatMap { it.shuffled() }
        val shuffledSeen = seen.chunked(MixWindowSize).flatMap { it.shuffled() }
        return shuffledFresh + shuffledSeen
    }

    // First page of the radio of a song, which starts with the song itself
    // YouTube sometimes answers with a radio that has only the song itself, or fails, so it is asked again a few times, as Metrolist (GPL-3.0) does
    suspend fun start(context: Context, videoId: String, mode: RadioMode = RadioMode.SpectroSmart): Result<RadioPage> {
        var result = page(context, videoId, RadioPrefix + videoId, continuation = null)
        for (attempt in 0 until RadioRetries) {
            if (result.getOrNull()?.let { it.candidates.size > 1 } == true) break
            delay(RadioRetryMillis)
            result = page(context, videoId, RadioPrefix + videoId, continuation = null)
        }
        val familiarArtists = if (mode == RadioMode.SpectroSmart) familiarArtistsOf(context) else emptySet()
        return result.map { originalPage ->
            val allCandidates = originalPage.candidates
            val currentCandidate = allCandidates.firstOrNull { it.track.id == videoId } ?: allCandidates.firstOrNull()
            val currentTrack = currentCandidate?.track

            if (mode == RadioMode.YouTubeMusicMix) {
                // Native YouTube Music Mix/Radio with staggered window freshness & anti-repeat rotation
                val seenIds = mutableSetOf<String>()
                if (currentTrack != null) seenIds.add(currentTrack.id)
                val remaining = allCandidates.map { it.track }.filter { seenIds.add(it.id) }
                val freshRemaining = freshNativeMix(remaining, snapshot(recentMixHistory))
                remember(recentMixHistory, freshRemaining)

                val nativeQueue = mutableListOf<PlayableTrack>()
                if (currentTrack != null) nativeQueue.add(currentTrack)
                nativeQueue.addAll(freshRemaining)

                return@map RadioPage(
                    tracks = nativeQueue,
                    playlistId = originalPage.playlistId,
                    continuation = originalPage.continuation
                )
            }

            val seedTitle = currentTrack?.title
            val seenKeys = mutableSetOf<String>()
            val seenIds = mutableSetOf<String>()
            if (currentTrack != null) {
                seenIds.add(currentTrack.id)
                val k = cleanTitle(currentTrack.title)
                if (k.isNotEmpty()) seenKeys.add(k)
            }

            val validRemaining = allCandidates.filter { it.track.id != currentTrack?.id }
                .filter { candidate ->
                    if (candidate.track.id in seenIds) return@filter false
                    val key = cleanTitle(candidate.track.title)
                    if (key.isNotEmpty() && key in seenKeys) return@filter false
                    if (isDerivativeOrJunk(candidate, seedTitle)) return@filter false
                    seenIds.add(candidate.track.id)
                    if (key.isNotEmpty()) seenKeys.add(key)
                    true
                }

            val organizedRemaining = organizePopularQueue(
                candidates = validRemaining,
                seedArtist = currentTrack?.artist,
                familiarArtists = familiarArtists,
                recentIds = snapshot(recentSmartHistory)
            )
            remember(recentSmartHistory, organizedRemaining)

            val curatedQueue = mutableListOf<PlayableTrack>()
            if (currentTrack != null) {
                curatedQueue.add(currentTrack)
            }
            curatedQueue.addAll(organizedRemaining)

            RadioPage(
                tracks = curatedQueue,
                playlistId = originalPage.playlistId,
                continuation = originalPage.continuation
            )
        }
    }

    // The page after the last one asked
    suspend fun more(
        context: Context,
        videoId: String,
        playlistId: String,
        continuation: String,
        mode: RadioMode = RadioMode.SpectroSmart
    ): Result<RadioPage> {
        var result = page(context, videoId, playlistId, continuation)
        for (attempt in 0 until RadioRetries) {
            if (result.isSuccess) break
            delay(RadioRetryMillis)
            result = page(context, videoId, playlistId, continuation)
        }
        val familiarArtists = if (mode == RadioMode.SpectroSmart) familiarArtistsOf(context) else emptySet()
        return result.map { nextPage ->
            if (mode == RadioMode.YouTubeMusicMix) {
                val fresh = freshNativeMix(nextPage.candidates.map { it.track }.distinctBy { it.id }, snapshot(recentMixHistory))
                remember(recentMixHistory, fresh)
                return@map RadioPage(
                    tracks = fresh,
                    playlistId = nextPage.playlistId,
                    continuation = nextPage.continuation
                )
            }

            val seenKeys = mutableSetOf<String>()
            val filtered = nextPage.candidates.filter { candidate ->
                val key = cleanTitle(candidate.track.title)
                if (key.isNotEmpty() && key in seenKeys) return@filter false
                if (isDerivativeOrJunk(candidate, null)) return@filter false
                if (key.isNotEmpty()) seenKeys.add(key)
                true
            }
            val organized = organizePopularQueue(
                candidates = filtered,
                seedArtist = null,
                familiarArtists = familiarArtists,
                recentIds = snapshot(recentSmartHistory)
            )
            remember(recentSmartHistory, organized)
            RadioPage(
                tracks = organized,
                playlistId = nextPage.playlistId,
                continuation = nextPage.continuation
            )
        }
    }

    // Pages already worked out, so a second tap on the same song does not ask again
    private val linksCache = ConcurrentHashMap<String, TrackLinks>()

    // The pages of a song when they are already known, so a tap can open them at once
    fun cachedLinks(videoId: String): TrackLinks? = linksCache[videoId]

    // The artists and the album of a song, read from its own entry at the start of its radio
    suspend fun links(context: Context, videoId: String): Result<TrackLinks> {
        linksCache[videoId]?.let { return Result.success(it) }

        return InnerTubeClient.next(currentSession(context), videoId, RadioPrefix + videoId).mapCatching { response ->
            val renderer = response.objectAt(
                "contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer",
                "watchNextTabbedResultsRenderer", "tabs", 0, "tabRenderer", "content",
                "musicQueueRenderer", "content", "playlistPanelRenderer"
            )?.arrayAt("contents").objects()
                ?.mapNotNull { it.optJSONObject("playlistPanelVideoRenderer") ?: it.objectAt("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer") }
                ?.firstOrNull { it.stringAt("videoId") == videoId }
                ?: throw IllegalStateException("Song not in the answer")

            val runs = renderer.arrayAt("longBylineText", "runs").objects()
            val albumRun = runs.firstOrNull { run ->
                run.stringAt("navigationEndpoint", "browseEndpoint", "browseId")?.startsWith(AlbumPagePrefix) == true
            }
            val albumId = albumRun?.stringAt("navigationEndpoint", "browseEndpoint", "browseId")

            // The artists come before the album, the words that join them are not artists, and one without a page keeps an empty id
            val artists = runs
                .takeWhile { run ->
                    run.optString("text").trim() != BylineDivider &&
                        run.stringAt("navigationEndpoint", "browseEndpoint", "browseId")?.startsWith(AlbumPagePrefix) != true
                }
                .mapNotNull { run ->
                    val text = run.optString("text")
                    val id = run.stringAt("navigationEndpoint", "browseEndpoint", "browseId")
                    if (id == null && text.trim().lowercase() in ArtistJoiners) null else text.trim() to id.orEmpty()
                }
                .filter { it.first.isNotEmpty() }
                .distinctBy { it.first }

            TrackLinks(
                artists = artists,
                albumId = albumId,
                albumName = albumRun?.stringAt("text")?.trim(),
                title = renderer.stringAt("title", "runs", 0, "text")?.trim(),
                isUpload = renderer.stringAt(
                    "navigationEndpoint", "watchEndpoint", "watchEndpointMusicSupportedConfigs",
                    "watchEndpointMusicConfig", "musicVideoType"
                ) == UploadType
            ).also { linksCache[videoId] = it }
        }
    }

    // Asks a page of the queue and reads its songs
    private suspend fun page(context: Context, videoId: String, playlistId: String, continuation: String?): Result<RawRadioPage> =
        InnerTubeClient.next(currentSession(context), videoId, playlistId, continuation).mapCatching { response ->
            val panel = response.objectAt("continuationContents", "playlistPanelContinuation")
                ?: response.objectAt(
                    "contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer",
                    "watchNextTabbedResultsRenderer", "tabs", 0, "tabRenderer", "content",
                    "musicQueueRenderer", "content", "playlistPanelRenderer"
                )
                ?: throw IllegalStateException("No queue in the answer")

            // A signed in answer wraps most rows with the other version of the same recording, so a video is swapped for its song when there is one
            val rows = panel.arrayAt("contents").objects().mapIndexedNotNull { idx, row ->
                val wrapper = row.optJSONObject("playlistPanelVideoWrapperRenderer")
                val primary = (row.optJSONObject("playlistPanelVideoRenderer")
                    ?: wrapper?.objectAt("primaryRenderer", "playlistPanelVideoRenderer"))?.let { candidateOf(it, idx) }
                    ?: return@mapIndexedNotNull null
                val song = wrapper?.arrayAt("counterpart").objects()
                    .mapNotNull { it.objectAt("counterpartRenderer", "playlistPanelVideoRenderer")?.let { c -> candidateOf(c, idx) } }
                    .firstOrNull { !it.track.isVideo }
                if (primary.track.isVideo && primary.track.id != videoId && song != null) song else primary
            }.filter { !ContentPrefs.hideExplicit || !it.track.isExplicit || it.track.id == videoId }

            // The radio plays songs, the video the user chose stays, and a page with no song at all is kept as it came
            val songs = rows.filter { !it.track.isVideo || it.track.id == videoId }

            RawRadioPage(
                candidates = if (songs.any { it.track.id != videoId }) songs else rows,
                playlistId = panel.stringAt("playlistId") ?: playlistId,
                continuation = panel.arrayAt("continuations").objects().firstNotNullOfOrNull { next ->
                    next.stringAt("nextRadioContinuationData", "continuation")
                        ?: next.stringAt("nextContinuationData", "continuation")
                }
            )
        }

    // A song of the queue, with its largest picture and metadata signals for popularity tiering
    private fun candidateOf(renderer: JSONObject, rawRank: Int): CandidateTrack? {
        val id = renderer.stringAt("videoId") ?: return null
        val title = renderer.stringAt("title", "runs", 0, "text") ?: return null
        val musicVideoType = renderer.stringAt(
            "navigationEndpoint", "watchEndpoint", "watchEndpointMusicSupportedConfigs",
            "watchEndpointMusicConfig", "musicVideoType"
        )
        val longRuns = renderer.arrayAt("longBylineText", "runs").objects()
        val albumName = longRuns.firstOrNull { run ->
            run.stringAt("navigationEndpoint", "browseEndpoint", "browseId")?.startsWith(AlbumPagePrefix) == true
        }?.stringAt("text")?.trim()

        val track = PlayableTrack(
            id = id,
            title = title,
            artist = renderer.arrayAt("shortBylineText", "runs").objects()
                .joinToString("") { it.optString("text") }
                .ifBlank { null },
            artworkUrl = renderer.arrayAt("thumbnail", "thumbnails").objects().lastOrNull()?.stringAt("url"),
            durationMs = renderer.stringAt("lengthText", "runs", 0, "text")?.let(::parseTime) ?: 0L,
            isVideo = musicVideoType in VideoTypes,
            isExplicit = HomeParser.hasExplicitBadge(renderer.arrayAt("badges"))
        )

        return CandidateTrack(
            track = track,
            albumName = albumName,
            isUgc = musicVideoType == UploadType,
            isOfficialAudio = musicVideoType == OfficialAudioType,
            rawRank = rawRank
        )
    }

    // A duration such as 3:45 or 1:02:30 in milliseconds, empty when the text is not one
    private fun parseTime(text: String): Long? {
        val parts = text.trim().split(':').map { it.toLongOrNull() ?: return null }

        val seconds = when (parts.size) {
            2 -> parts[0] * SecondsPerMinute + parts[1]
            3 -> parts[0] * SecondsPerHour + parts[1] * SecondsPerMinute + parts[2]
            else -> return null
        }
        return seconds * MillisPerSecond
    }

    // The same identity the Home uses, with the account when the user signed in with Google
    private suspend fun currentSession(context: Context): YouTubeSession {
        val locale = deviceLocale()
        val cookies = if (EntryStore(context).entry.first() == Entry.Google) {
            withContext(Dispatchers.Main) { CookieManager.getInstance().getCookie(MusicOrigin) }
        } else {
            null
        }
        return YouTubeSession(cookies = cookies, visitorData = VisitorStore(context).get(locale), locale = locale)
    }
}

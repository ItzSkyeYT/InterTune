/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import com.dd3boh.outertune.models.MediaMetadata
import io.ktor.client.plugins.ResponseException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The automatic lookup's walk through the providers, apart from Android so it can be tested. */
object LyricsLookup {

    /**
     * The lyrics for each song [metadata] names, looked up again only when the song changes.
     *
     * By song rather than by metadata object. Every MediaMetadata carries a random field, so a second
     * copy of the song already playing, from a queue rebuilt around it for instance, never compares
     * equal, and would cancel the lookup in progress only to start the same one again.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> bySong(metadata: Flow<MediaMetadata?>, lookUp: suspend (MediaMetadata) -> T): Flow<T> =
        metadata.distinctUntilChangedBy { it?.id }.flatMapLatest { song ->
            if (song != null) flowOf(lookUp(song)) else emptyFlow()
        }

    /**
     * The album to ask the lyrics sources with: [known], the player's, when it names one, else the first of [lookups]
     * that does, each given [waitMs] at most; a lookup that fails or takes longer is passed over. A song tapped in a
     * search's top result reaches the player with no album, and Better Lyrics keeps its lyrics under the album too (its
     * cache key), so it never found them there: Stray Kids' "Holiday" answered with "DO IT" and 401 without (8 Dec 2026).
     */
    suspend fun albumFor(known: String?, waitMs: Long, vararg lookups: suspend () -> String?): String? {
        known?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        for (lookup in lookups) {
            val found = try {
                withTimeoutOrNull(waitMs) { lookup() }
            } catch (e: CancellationException) {
                // The lookup as a whole was cancelled (another song): that goes on up. Anything else is this one failing.
                currentCoroutineContext().ensureActive()
                null
            } catch (e: Exception) {
                null
            }
            found?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    /**
     * The song's length in seconds: [known] when the player has it, or else the first real length
     * [lengths] gives within [waitMs], or -1 when none comes.
     */
    suspend fun awaitLength(known: Int, lengths: Flow<Int>, waitMs: Long): Int {
        if (known > 0) return known
        return withTimeoutOrNull(waitMs) { lengths.firstOrNull { it > 0 } } ?: -1
    }

    /**
     * What [firstFound] came back with.
     *
     * [answered] says whether any provider actually said something about this song, rather than
     * simply being unreachable. A song looked up while offline gets a failure from every provider,
     * indistinguishable by shape from "this song has no lyrics" unless something keeps the two
     * apart, and [lyrics] alone cannot: both are null. Only [answered] lets the caller tell the two
     * apart and skip remembering "not found" for a song nobody was actually asked about yet.
     *
     * [missed]: a source that may have the song could not be asked ([outOfReach]). "None" is then what the others say for
     * now, not to be remembered for good: on a train, one source answering between two tunnels was enough to mark a song
     * as having no lyrics, for ever, though LRCLIB had never been reached.
     */
    data class Outcome(val lyrics: String?, val answered: Boolean, val missed: Boolean = false)

    /**
     * A provider's failure that means it never actually asked anywhere: a precondition it needs
     * was not met, such as KuGou with no known length to check its timings against (see
     * [KuGouLyricsProvider.getLyrics]). Distinct from an ordinary failure exactly so [firstFound]
     * does not count it as the provider having answered, the same reason an [IOException] does not.
     */
    class NotAsked(message: String) : Exception(message)

    /**
     * A provider's failure that says nothing about the song, and would say the same if asked again: Better Lyrics' for a
     * song in no cache of its, YouTube's for captions it gives nobody any more. No answer, as every [IOException] is
     * none, but no source out of reach either: a song is not looked up again at each play for its sake.
     */
    class NoWord(message: String) : IOException(message)

    /**
     * Whether [failure] is a source that could not be asked about the song: no connection, a timeout, nothing to check its
     * timings against yet ([NotAsked]), or a server turning everybody away ([status] 429, or 500 and up).
     */
    internal fun outOfReach(failure: Throwable?, status: Int? = (failure as? ResponseException)?.response?.status?.value): Boolean = when {
        failure is NoWord -> false
        failure is IOException || failure is NotAsked -> true
        else -> status != null && (status == 429 || status >= 500)
    }

    /**
     * Asks each provider in turn and returns the first timed lyrics any of them has.
     *
     * Plain words do not end the search, since a later provider may have the same song timed; the
     * first plain words found are returned only when nobody has timed ones. Every provider is
     * asked until then, whatever the earlier ones did, including throwing.
     */
    suspend fun firstFound(
        providers: List<LyricsProvider>,
        query: LyricsQuery,
        readable: (String) -> Boolean = { true },
        onFailure: (LyricsProvider, Throwable) -> Unit,
    ): Outcome {
        var plain: String? = null
        var answered = false
        var missed = false
        for (provider in providers) {
            currentCoroutineContext().ensureActive()
            if (plain != null && !provider.offersSynced) continue
            val result = try {
                provider.getLyrics(query)
            } catch (e: Exception) {
                Result.failure(e)
            }
            // The providers wrap their requests in runCatching, which also catches this lookup being
            // cancelled and hands it back as an ordinary failure. Without this check a cancelled
            // lookup went on to every later provider, each of which failed at once and was logged,
            // and then stored "not found" for a song nobody had finished looking up.
            currentCoroutineContext().ensureActive()
            val failure = result.exceptionOrNull()
            // A network failure (no connection, DNS, a timeout: the IOException family) is the
            // provider never being reached, not it answering "no lyrics". A NotAsked failure is a
            // provider skipping itself outright because a precondition it needs was not met, which
            // made no request either, and a server turning everybody away has said nothing of the song.
            // Anything else, success or not, is a real answer.
            if (outOfReach(failure)) missed = true else if (failure !is IOException) answered = true
            val text = result.getOrNull()
            if (text.isNullOrBlank()) {
                onFailure(provider, failure ?: IllegalStateException("${provider.name} gave empty lyrics"))
                continue
            }
            // An answer the app cannot read, such as TTML in a form the parser does not know, is no
            // lyrics: the next source is asked instead of the markup being kept and shown.
            if (!readable(text)) {
                onFailure(provider, IllegalStateException("${provider.name} gave lyrics that could not be read"))
                continue
            }
            if (LyricsMatch.isSynced(text)) return Outcome(text, answered)
            if (plain == null) plain = text
        }
        return Outcome(plain, answered, missed = plain == null && missed)
    }

    /**
     * Everything the providers offer for the lyrics search, given as it arrives: each provider asked
     * side by side and on its own, so one that fails or is slow no longer ends the search for the
     * others. It used to walk them in turn and stop at the first that threw: LRCLIB answered 503 for
     * "Get Lucky" by "Pharrell Williams, Daft Punk, Nile Rodgers", and the search said "Lyrics not
     * found" over the lyrics on the screen (his report of 1 Nov 2026). The same words from two
     * providers are offered once.
     */
    suspend fun all(
        providers: List<LyricsProvider>,
        query: LyricsQuery,
        onFailure: (LyricsProvider, Throwable) -> Unit,
        onFound: (LyricsProvider, String) -> Unit,
    ) = coroutineScope {
        val seen = HashSet<String>()
        for (provider in providers) {
            launch {
                try {
                    provider.getAllLyrics(query) { text ->
                        val words = text.trim()
                        if (words.isNotEmpty() && synchronized(seen) { seen.add(words) }) onFound(provider, text)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A provider that caught the search being stopped hands it back as a failure.
                    ensureActive()
                    onFailure(provider, e)
                }
            }
        }
    }
}

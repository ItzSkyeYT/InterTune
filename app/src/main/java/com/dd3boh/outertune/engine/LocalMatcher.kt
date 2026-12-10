/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.migration.SearchRefused
import com.dd3boh.outertune.migration.WantedTrack
import com.dd3boh.outertune.migration.score
import com.dd3boh.outertune.playback.StandIn
import com.dd3boh.outertune.together.fileTags
import com.dd3boh.outertune.together.idInFileName
import com.dd3boh.outertune.utils.RelatedShelf
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.pages.RelatedPage
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException

/**
 * The 0.14 engine's local part (Unreleased.NEW_ENGINE; experiments/features/local-recs/DESIGN.md): each file on the phone
 * once to the YouTube Music song it is, so that a file gets YouTube's similar songs as a streamed song does, and the
 * engine's pool can hand out files from them. Before this a file got no list at all (SIGNALS.md, section 11): someone who
 * plays mostly their own files got little from Quick picks (his rule of 22 Nov 2026: local listeners first-class).
 *
 * The rules are the room's (together/PhoneSongs, playback/StandIn), so one rule says "this file is that song" in the app:
 * nothing of the file but its tags ([fileTags]: never its name, never its path); the YouTube id a file carries first,
 * taken when the lengths agree; else one search by title and first artist, and only a result with the same title, the
 * same artists or first artist, a length within about 3% and, among those, the file's album when its tags name one
 * ([StandIn.ranked]). A file that is surely no song found is kept as such, and so is one with nothing to look with, so
 * neither is asked again every day.
 *
 * Plain Kotlin: no Android, no Room. LocalMatchWork reads the files and keeps the answers. Internal, as StandIn is.
 */
internal object LocalMatcher {
    /** Looked for: nothing found is surely the same recording. */
    const val NONE = 0

    /** Found by its tags: title, artists, length within a few seconds, its album first. */
    const val BY_TAGS = 1

    /** Found by the YouTube id it carries (its name or its tags), the same length. */
    const val BY_ID = 2

    /** Nothing to look with: no title of its own, no artist, or no length. Never asked. */
    const val NO_TAGS = 3

    private const val DAY = 24L * 60 * 60 * 1000

    /** A file with no song found is looked for again after this: YouTube Music's catalogue grows. */
    const val NONE_RETRY_MS = 60 * DAY

    /** A file's similar songs are asked again after this, as a streamed song's are (MusicService's RELATED_STALE_MS). */
    const val LIST_STALE_MS = 90 * DAY

    /** The most requests a pass makes: a look is one, an id asked one, a list two. */
    const val PASS_ASKS = 40

    /** And a day: a library of two thousand files is through in about a week. */
    const val DAY_ASKS = 400

    /** Between two requests, slower than the import's 400 ms: nobody is waiting on these. */
    const val SPACING_MS = 1_500L

    /** A YouTube video id: eleven letters, digits, dashes and underscores. */
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

    /** A file as the matcher reads it (LocalMatchSql.FILES). */
    data class File(
        val id: String,
        val title: String,
        /** Its artists in the order its tags name them. */
        val artists: List<String>,
        val album: String?,
        /** Its length in seconds, 0 or less when not known. */
        val seconds: Int,
        val path: String?,
        val liked: Boolean = false,
        /** When it was last heard for half a minute or more; null never. */
        val heardAt: Long? = null,
        /** When it came into the library, as stored. */
        val addedAt: Long? = null,
    ) {
        /** One the listener plays or likes, whose similar songs a row can be built around. */
        val seedLike: Boolean get() = heardAt != null || liked
    }

    /** What is kept of a file (local_match). */
    data class Kept(val youtubeId: String?, val how: Int, val tags: Int, val matchedAt: Long, val listAt: Long = 0)

    /** What a file's tags let it be looked for with, the rooms' rule ([fileTags]); null without a length, which nothing passes without. */
    fun wanted(f: File): StandIn.Wanted? =
        fileTags(f.title, f.artists, f.seconds, f.album, f.path)?.takeIf { it.durationSeconds != null }

    /** A key of everything the file is looked for with: a tag changed, or a YouTube id in a new name, and it is looked for again. */
    fun tagsKey(f: File): Int = listOf(
        f.title.trim(), f.artists.joinToString("\u0001") { it.trim() }, f.album?.trim().orEmpty(), f.seconds.coerceAtLeast(0).toString(),
        idInFileName(f.path).orEmpty(),
    ).joinToString("\u0000").hashCode()

    /** [id] when it reads as a YouTube video's id. */
    fun videoId(id: String?): String? = id?.trim()?.takeIf { VIDEO_ID.matches(it) }

    /**
     * The song among [found] that surely is the file [wanted] says, or null. A clean and an explicit take of one song
     * both pass and a file does not say which it is: the explicit one, the album's own more often than not (the rooms').
     */
    fun pick(wanted: StandIn.Wanted, found: List<SongItem>): SongItem? =
        StandIn.ranked(wanted, emptySet(), found).firstOrNull()
            ?: StandIn.ranked(StandIn.Wanted(wanted.title, wanted.artists, wanted.durationSeconds, wanted.album, explicit = true), emptySet(), found).firstOrNull()

    /** How close [song] is to [wanted], the import's total (TrackMatch), kept as how sure. */
    fun scoreOf(wanted: StandIn.Wanted, song: SongItem): Double =
        score(WantedTrack(wanted.title, wanted.artists.joinToString(" "), wanted.durationSeconds), song).total

    /**
     * Whether the song under the id a file carries is the file's recording by its length, as the room takes it: a name
     * that only looks like an id, or a file cut short, is not taken for it. Where either length is not known, the file's
     * word is taken.
     */
    fun sameLength(seconds: Int, song: SongItem): Boolean =
        seconds <= 0 || song.duration == null ||
            score(WantedTrack(song.title, "", seconds), song).duration >= StandIn.MIN_DURATION

    /** A list to ask for: a matched [file] and its song. */
    data class ListDue(val file: File, val youtubeId: String)

    /** What a pass has to do: the lists of matched files to ask for first, then the files to look for. */
    data class Plan(val lists: List<ListDue>, val matches: List<File>) {
        val isEmpty: Boolean get() = lists.isEmpty() && matches.isEmpty()
    }

    /**
     * The work [files] leave to do at [now], given what is [kept]: the files heard most lately first, then the liked
     * ones, then the newest in the library. A file is looked for when it never was, when its tags changed, and when no
     * song was found for it [NONE_RETRY_MS] ago; never again with the same tags otherwise, a file with no tags included.
     * A matched file played or liked has its similar songs asked for when it has none, or none newer than [LIST_STALE_MS].
     */
    fun plan(files: List<File>, kept: Map<String, Kept>, now: Long): Plan {
        val order = compareByDescending<File> { it.heardAt ?: Long.MIN_VALUE }
            .thenByDescending { it.liked }
            .thenByDescending { it.addedAt ?: Long.MIN_VALUE }
            .thenBy { it.id }
        val lists = ArrayList<ListDue>()
        val matches = ArrayList<File>()
        for (f in files.sortedWith(order)) {
            val k = kept[f.id]
            if (k == null || k.tags != tagsKey(f) || (k.how == NONE && now - k.matchedAt !in 0 until NONE_RETRY_MS)) {
                matches += f
                continue
            }
            val id = k.youtubeId ?: continue
            if ((k.how == BY_TAGS || k.how == BY_ID) && f.seedLike && (k.listAt <= 0 || now - k.listAt !in 0 until LIST_STALE_MS)) {
                lists += ListDue(f, id)
            }
        }
        return Plan(lists, matches)
    }
}

/**
 * One pass of the matcher over a [LocalMatcher.Plan]: the lists due first, then the files to look for, a matched file
 * played or liked having its list asked for at once. At most [budget] requests ([run]), [spacingMs] apart, and none once
 * [mayAsk] says no (the switch off, YouTube refusing this network): a request that is refused or fails ends the pass,
 * and the file it was for is left as it was, for the next pass. Nothing about a file is written that its answer does not
 * say. The requests and the writes are handed in, so the JVM tests run it whole.
 */
internal class LocalMatchPass(
    /** YouTube Music's songs for a query, asked as a visitor. Throws when the search fails, [SearchRefused] when refused. */
    private val search: suspend (String) -> List<SongItem>,
    /** YouTube Music's song for a video id, signed out; null when it has none. Throws when the ask fails. */
    private val songById: suspend (String) -> SongItem?,
    /** The video id in the tags of the file at a path (SongFileIds), read from its first bytes, or null. */
    private val idInTags: suspend (String) -> String?,
    /** YouTube Music's related page of a song, as a visitor; null when it has none. Throws when it fails. Two requests. */
    private val related: suspend (String) -> RelatedPage?,
    /** False once nothing may be asked: the switch turned off, YouTube refusing this network. */
    private val mayAsk: () -> Boolean,
    private val store: Store,
    private val now: () -> Long = System::currentTimeMillis,
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val spacingMs: Long = LocalMatcher.SPACING_MS,
) {
    /** Where the answers go (local_match, related_song_map, song_version_map in the app). */
    interface Store {
        /** [file] is [youtubeId], or none ([how] NONE or NO_TAGS), looked for with [tags] at [at]. */
        fun matched(file: LocalMatcher.File, youtubeId: String?, how: Int, score: Double, tags: Int, at: Long)

        /** [file]'s similar songs, from [youtubeId]'s related page: [songs] kept as RelatedShelf keeps them, [versions] its other performances. */
        fun listed(file: LocalMatcher.File, youtubeId: String, songs: List<SongItem>, versions: List<String>, at: Long)
    }

    /** Why a pass ended before its plan did. */
    enum class Stop { BUDGET, OFF, REFUSED, FAILED }

    /** What a pass did, in counts only: no title goes into a log (a report can be posted in public). */
    data class Done(
        val byTags: Int = 0, val byId: Int = 0, val none: Int = 0, val noTags: Int = 0, val lists: Int = 0,
        val asks: Int = 0, val stopped: Stop? = null,
    ) {
        override fun toString(): String =
            "$byTags found by their tags, $byId by the id they carry, $none with none surely the same, $noTags with no tags, " +
                "$lists lists, $asks requests" + (stopped?.let { ", stopped: ${it.name.lowercase()}" } ?: "")
    }

    private class Ended(val why: Stop) : Exception()

    private var asks = 0
    private var asked = false

    private suspend fun <T> ask(cost: Int, budget: Int, block: suspend () -> T): T {
        if (asks + cost > budget) throw Ended(Stop.BUDGET)
        if (!mayAsk()) throw Ended(Stop.OFF)
        if (asked) wait(spacingMs)
        // After the pause and not before it: the switch may have gone off, or YouTube started refusing, meanwhile.
        if (!mayAsk()) throw Ended(Stop.OFF)
        asked = true
        asks += cost
        return block()
    }

    suspend fun run(plan: LocalMatcher.Plan, budget: Int): Done {
        var byTags = 0; var byId = 0; var none = 0; var noTags = 0; var lists = 0
        var stopped: Stop? = null
        try {
            for (due in plan.lists) {
                list(due.file, due.youtubeId, budget)
                lists++
            }
            for (file in plan.matches) {
                val tags = LocalMatcher.tagsKey(file)
                val wanted = LocalMatcher.wanted(file)
                val carried = LocalMatcher.videoId(idInFileName(file.path))
                    ?: file.path?.let { path -> LocalMatcher.videoId(quietly { idInTags(path) }) }
                if (wanted == null && carried == null) {
                    // Nothing to look with, and nothing asked: kept so, until its tags change.
                    store.matched(file, null, LocalMatcher.NO_TAGS, 0.0, tags, now())
                    noTags++
                    continue
                }
                var answer: Pair<SongItem, Int>? = null
                var idFailed = false
                if (carried != null) {
                    val song = try {
                        ask(1, budget) { songById(carried) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Ended) {
                        throw e
                    } catch (e: Exception) {
                        // An ask that failed is not YouTube's word: the tags are looked for, as the room does.
                        idFailed = true
                        null
                    }
                    if (song != null && song.id == carried && LocalMatcher.sameLength(file.seconds, song)) answer = song to LocalMatcher.BY_ID
                }
                if (answer == null && wanted == null) {
                    // Its id told nothing and it has no tags to look with: none for now, unless the ask failed.
                    if (idFailed) throw Ended(Stop.FAILED)
                    store.matched(file, null, LocalMatcher.NONE, 0.0, tags, now())
                    none++
                    continue
                }
                if (answer == null) {
                    val found = try {
                        ask(1, budget) { search(wanted!!.query) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Ended) {
                        throw e
                    } catch (e: SearchRefused) {
                        throw Ended(Stop.REFUSED)
                    } catch (e: Exception) {
                        throw Ended(Stop.FAILED)
                    }
                    answer = LocalMatcher.pick(wanted!!, found)?.let { it to LocalMatcher.BY_TAGS }
                }
                if (answer == null) {
                    store.matched(file, null, LocalMatcher.NONE, 0.0, tags, now())
                    none++
                    continue
                }
                val (song, how) = answer
                val score = if (how == LocalMatcher.BY_ID) 1.0 else LocalMatcher.scoreOf(wanted!!, song)
                store.matched(file, song.id, how, score, tags, now())
                if (how == LocalMatcher.BY_ID) byId++ else byTags++
                // A file played or liked has its similar songs at once, while the pass has room for them.
                if (file.seedLike && asks + 2 <= budget) {
                    list(file, song.id, budget)
                    lists++
                }
            }
        } catch (e: Ended) {
            stopped = e.why
        }
        return Done(byTags, byId, none, noTags, lists, asks, stopped)
    }

    /** [file]'s similar songs from [youtubeId]'s related page, kept by the rule a streamed song's are (RelatedShelf). */
    private suspend fun list(file: LocalMatcher.File, youtubeId: String, budget: Int) {
        val page = try {
            ask(2, budget) { related(youtubeId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Ended) {
            throw e
        } catch (e: Exception) {
            throw Ended(Stop.FAILED)
        }
        // Turned off while it was asked: nothing of it is kept.
        if (!mayAsk()) throw Ended(Stop.OFF)
        val songs = page?.let { RelatedShelf.kept(it.songs, youtubeId, file.title) }.orEmpty()
        val versions = page?.otherPerformances.orEmpty().map { it.id }.filter { it != youtubeId }.distinct()
        store.listed(file, youtubeId, songs, versions, now())
    }

    /** [block]'s answer, or null whatever goes wrong in it: reading a file's tags is no request, and says nothing when it fails. */
    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

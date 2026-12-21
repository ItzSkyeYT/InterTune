/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import com.dd3boh.outertune.lyrics.LyricsMatch
import com.dd3boh.outertune.savedtwice.SavedTwice
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.SearchSummary
import com.zionhuang.innertube.pages.SearchSummaryPage
import java.text.Normalizer
import java.util.Locale

/** A song that can go first: neither a video nor a podcast episode. */
private val YTItem.isPlainSong: Boolean
    get() = this is SongItem && !isVideoSong && musicVideoType != MUSIC_VIDEO_TYPE_PODCAST_EPISODE

/**
 * The song searched for first on the All page of a search (OnlineSearchViewModel.showSummary),
 * just above its music video.
 *
 * Searching a song ("sharp dressed man", his S25U, 6 Dec 2026) opened on the music video YouTube
 * puts on top, with the song itself further down. His ask: the first results of a song search
 * should be the songs, not music videos.
 *
 * So when the top result is a music video and its own song is on the page, that one song moves to
 * the very top, above the video: from among the few things YouTube lists under the top result, or
 * else from the first section of songs. Its own song is a plain song (not a video, not an episode)
 * of the same name as the app compares songs (SavedTwice.name: no case, no "(Official Video)" or
 * "(2008 Remaster)"), by the same first artist: the same page, or the same name where one has none.
 * Everything else stays where YouTube put it, covers of the same title among them, and a page
 * without the video's song is left as sent. A top result that is a song, an artist, an album or a
 * playlist is what was searched for and stays first, but for the song the words name, below. The
 * Songs, Videos and other chips are untouched: this is for the summary page only.
 *
 * Until 11 Dec 2026 a top section of nothing but videos went under the whole first section of
 * songs, and one mixing the two listed its songs first: a cover could open the page, or a song
 * YouTube lists under the top result go above it ("Thunderstruck", where T.N.T. was one).
 *
 * And first of all, when the [words] searched are a song's name and then its artists, the way a
 * recognised song's search is made, the song they name goes first, over a song or a video on top
 * that is not as surely it ([NamedSong]): the recognition of MONTAGEM POLYCHROME on his S25U
 * (20 Dec 2026) opened on PHONK 47's "(SUPER SLOWED)" re-upload, the artists' own songs lower down.
 */
fun SearchSummaryPage.songsFirst(words: String? = null): SearchSummaryPage {
    val top = summaries.firstOrNull() ?: return this
    val first = top.items.firstOrNull() as? SongItem ?: return this
    words?.let { NamedSong(it).first(this, top, first) }?.let { return it }
    val video = first.takeIf { it.isVideoSong } ?: return this
    val listedUnder = top.items.drop(1).firstOrNull { it.isSongOf(video) }
    if (listedUnder != null) {
        return copy(summaries = listOf(top.copy(items = listOf(listedUnder) + top.items.filter { it !== listedUnder })) + summaries.drop(1))
    }
    val songs = summaries.drop(1).firstOrNull { section ->
        section.items.isNotEmpty() && section.items.all { it.isPlainSong }
    } ?: return this
    val song = songs.items.firstOrNull { it.isSongOf(video) } ?: return this
    return copy(summaries = summaries.mapNotNull { section ->
        when {
            section === top -> section.copy(items = listOf(song) + section.items)
            section === songs -> section.copy(items = section.items.filter { it !== song }).takeIf { it.items.isNotEmpty() }
            else -> section
        }
    })
}

/**
 * The song that search [words] name, when they are a song's name and then its artists:
 * "MONTAGEM POLYCHROME NTLXSQ?, ?VLNS?, RONVXER & TRXSHBXY", as Recognised.searchQuery makes them.
 *
 * A song on the page is named by them when its artists are the last of the words, all of them or
 * its first few (Shazam can leave a guest out), in any order, and the words before are its name:
 * then it is the song itself. Its artists' own version of it is next: the same name once an aside
 * made only of words like slowed, sped up or remix is left out ("(Super Slowed)"). An upload by
 * anybody else is neither, whatever it is called, and so is any other song of the artists'.
 *
 * Names are compared as words ([searchWords]): letters folded to their plain form, without case,
 * accents or apostrophes, split at spaces, commas, "&", brackets and dashes. Every other mark stays
 * in its word, so "?VLNS?" is not "VLNS", and a name made only of marks is not empty.
 */
private class NamedSong(words: String) {
    private val asked = searchWords(words)
    private val askedBare = searchWords(withoutVersion(words))

    /**
     * [page] with the song the words name at the head of its [top] section, when [first], the top
     * result, is not as surely that song; or null, for the page as it is.
     */
    fun first(page: SearchSummaryPage, top: SearchSummary, first: SongItem): SearchSummaryPage? {
        val atTop = sureness(first)
        if (atTop == ITSELF) return null
        // Everything after the top result, in the page's order: what YouTube lists under it, then the sections.
        val song = page.summaries.asSequence().flatMap { it.items.asSequence() }
            .filter { it is SongItem && it.isPlainSong && it.id != first.id }
            .map { it as SongItem }
            .map { it to sureness(it) }
            .filter { (_, sure) -> sure > atTop }
            // The surest, and of two as sure the one YouTube lists first.
            .maxByOrNull { (_, sure) -> sure }?.first ?: return null
        return page.copy(summaries = page.summaries.mapNotNull { section ->
            val rest = section.items.filter { it !== song }
            when {
                section === top -> section.copy(items = listOf(song) + rest)
                rest.size == section.items.size -> section
                else -> section.copy(items = rest).takeIf { it.items.isNotEmpty() }
            }
        })
    }

    /** [ITSELF], [THEIR_VERSION], or 0 for a song the words do not name. */
    private fun sureness(song: SongItem): Int {
        val artists = song.artists.map { it.name.replace(CHANNEL_SUFFIX, "") }
        val name = before(asked, artists) ?: return 0
        val title = LyricsMatch.cleanTitle(LyricsMatch.dropArtistPrefix(song.title, artists))
        if (searchWords(title) == name) return ITSELF
        val bare = searchWords(withoutVersion(title))
        return if (bare.isNotEmpty() && bare == before(askedBare, artists)) THEIR_VERSION else 0
    }

    /**
     * The [words] before [artists]' names at their end, all of them or the first few, or null when
     * the words do not end with them or have nothing before them.
     */
    private fun before(words: List<String>, artists: List<String>): List<String>? {
        for (count in artists.size downTo 1) {
            val names = artists.take(count).flatMap(::searchWords)
            if (names.isEmpty() || names.size >= words.size) continue
            if (words.takeLast(names.size).sorted() == names.sorted()) return words.dropLast(names.size)
        }
        return null
    }

    private companion object {
        const val ITSELF = 2
        const val THEIR_VERSION = 1

        /** "Paramore - Topic" and "ParamoreVEVO" are Paramore's own channels on YouTube. */
        val CHANNEL_SUFFIX = Regex("""(?:\s+-\s+topic|vevo)\s*$""", RegexOption.IGNORE_CASE)

        /** An aside in brackets, a mismatched pair too: "(ULTRA SLOWED}". */
        val ASIDE = Regex("""[(\[{]([^()\[\]{}]*)[)\]}]""")

        /** What makes a version of a recording rather than another song, said in an aside. */
        val VERSION = setOf(
            "slowed", "slow", "super", "ultra", "hyper", "extra", "sped", "speed", "up", "reverb", "nightcore", "daycore",
            "remix", "remixed", "rmx", "mix", "edit", "version", "extended", "radio", "original", "8d", "bass", "boosted", "tiktok",
        )

        /** [text] without its asides made only of [VERSION] words. */
        fun withoutVersion(text: String): String = text.replace(ASIDE) { aside ->
            val said = searchWords(aside.groupValues[1])
            if (said.isNotEmpty() && said.all { it in VERSION }) " " else aside.value
        }
    }
}

private val PARTS = Regex("""[\s,;:&+/\\|()\[\]{}<>"“”„«»·•‧∙.\-‐‑‒–—―_~=]+""")
private val MARKS = Regex("""\p{M}+""")
private val APOSTROPHES = Regex("""['’‘`´]""")

/** Words that only join names: "feat.", "x", "and". */
private val JOINS = setOf("feat", "ft", "featuring", "with", "x", "×", "and", "vs")

/**
 * A name as [NamedSong] compares it, word by word: "NTLXSQ?, ?VLNS?, RONVXER & TRXSHBXY" is
 * ntlxsq?, ?vlns?, ronvxer, trxshbxy. Letters drawn in another style or width are their plain
 * selves ("𝙈𝙊𝙉𝙏𝘼𝙂𝙀𝙈" is montagem), accents and apostrophes go, and the words that only join names.
 */
internal fun searchWords(text: String): List<String> =
    Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(APOSTROPHES, "")
        .split(PARTS)
        .filter { it.isNotEmpty() && it !in JOINS }

/** Whether this is [video]'s own song, as [songsFirst] reads it. */
private fun YTItem.isSongOf(video: SongItem): Boolean {
    if (this !is SongItem || !isPlainSong) return false
    val name = SavedTwice.name(title, artists.map { it.name })
    if (name.isEmpty() || name != SavedTwice.name(video.title, video.artists.map { it.name })) return false
    val artist = artists.firstOrNull() ?: return false
    val videoArtist = video.artists.firstOrNull() ?: return false
    return if (artist.id != null && videoArtist.id != null) artist.id == videoArtist.id
    else SavedTwice.fold(artist.name).let { it.isNotEmpty() && it == SavedTwice.fold(videoArtist.name) }
}

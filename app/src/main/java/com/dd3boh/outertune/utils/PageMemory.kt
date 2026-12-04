/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.models.ItemsPage
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YouTubeLocale
import com.zionhuang.innertube.pages.ArtistPage
import com.zionhuang.innertube.pages.SearchSummaryPage

/**
 * YouTube's last answer for an artist's page and for a search, kept while the app runs, so the page opened again shows
 * at once and is brought up to date by the request that follows, as an album in the database already is
 * (Unreleased.PAGES_KEPT; experiments/features/speed-1203/LOADING.md: 0.9 to 1.1 s from a page's link to its content,
 * nearly all of it YouTube's one answer, on every visit).
 *
 * The answers as YouTube sent them: what a block or the AI filter hides is taken out as the page is shown, as for an
 * answer just come. Under the language, the country and the account they were asked in, so a page is never shown in
 * another one's place. In memory only, a few dozen of each, the longest unopened going first.
 */
object PageMemory {
    const val ARTISTS = 24
    const val SEARCHES = 48

    /** A bounded shelf of pages by key; the page least recently opened or kept makes room. */
    class Shelf<V : Any>(private val max: Int) {
        private val pages = object : LinkedHashMap<String, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean = size > max
        }

        @Synchronized fun get(key: String): V? = pages[key]
        @Synchronized fun put(key: String, page: V) { pages[key] = page }
        @Synchronized fun size(): Int = pages.size
    }

    val artists = Shelf<ArtistPage>(ARTISTS)
    val searches = Shelf<SearchSummaryPage>(SEARCHES)
    val searchItems = Shelf<ItemsPage>(SEARCHES)
    val playlists = Shelf<KeptPlaylist>(ARTISTS)

    /**
     * A YouTube playlist as its page had it: its header, its songs as sent (its first page and every page scrolled or
     * loaded in after it), the token to go on from, and how many of the songs were its first page.
     */
    data class KeptPlaylist(val playlist: PlaylistItem, val songs: List<SongItem>, val continuation: String?, val firstPage: Int)

    /**
     * The playlist after the request that brings a kept copy up to date: the songs already loaded stay, after the first
     * page as it came now, when that first page came back with the same songs; a first page that changed is a playlist
     * that changed, and the page starts again from it.
     */
    fun updated(kept: KeptPlaylist?, playlist: PlaylistItem, firstPage: List<SongItem>, continuation: String?): KeptPlaylist =
        if (kept != null && kept.songs.take(kept.firstPage).map { it.id } == firstPage.map { it.id })
            kept.copy(playlist = playlist, songs = firstPage + kept.songs.drop(kept.firstPage))
        else KeptPlaylist(playlist, firstPage, continuation, firstPage.size)

    /** What the page is and what it was asked in: [what] (an id, or a search's words and chip), the language and country, the account (0 signed out). */
    fun key(what: String, locale: YouTubeLocale, account: Int): String = "$what\n${locale.hl}\n${locale.gl}\n$account"

    /** The key for [what] as YouTube would be asked now. */
    fun key(what: String): String = key(what, YouTube.locale, accountNow())

    /** 0 signed out, else a number for the account signed in (its sync id), as Quick picks' kept row tells them apart. */
    private fun accountNow(): Int {
        if (YouTube.cookie?.contains("SAPISID") != true) return 0
        return (YouTube.dataSyncId.orEmpty().ifEmpty { "signed in" }).hashCode().let { if (it == 0) 1 else it }
    }
}

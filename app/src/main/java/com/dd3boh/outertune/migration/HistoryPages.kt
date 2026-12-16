/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

/**
 * A service's history read page after page, from the newest play back (Last.fm's pages, ListenBrainz's max_ts), for
 * bringing a person's plays into InterTune's history (his ask of 16 Dec 2026). Plain Kotlin: the pages come from [fetch].
 */
object HistoryPages {
    /** What was gathered: the plays that began after the last time, oldest first, and whether older ones were left. */
    data class Gathered(val plays: List<PastPlay>, val newestStartMs: Long?, val leftOlder: Boolean)

    /**
     * The plays that began after [sinceMs], [most] at most, the newest kept when there are more: pages are asked for from
     * [first] on (null for the first page) while they hold plays after [sinceMs]. A page that could not be read ends the
     * walk with what was gathered, and so does a page with nothing after [sinceMs], or the last page.
     */
    suspend fun gather(first: Long?, sinceMs: Long, most: Int, fetch: suspend (Long?) -> PastPlays.Page?): Gathered {
        val out = ArrayList<PastPlay>()
        var cursor = first
        var pages = 0
        while (out.size < most && pages < MAX_PAGES) {
            val page = fetch(cursor) ?: break
            pages++
            val newer = page.plays.filter { it.startedAtMs > sinceMs }
            out += newer
            val next = page.next
            if (newer.size < page.plays.size || newer.isEmpty() || next == null || next == cursor) break
            cursor = next
        }
        val kept = out.distinct().sortedByDescending { it.startedAtMs }
        return Gathered(kept.take(most).sortedBy { it.startedAtMs }, kept.firstOrNull()?.startedAtMs, kept.size > most)
    }

    /** A walk never goes on past this many pages (200 plays a page on Last.fm: 100,000 plays), whatever a service says. */
    const val MAX_PAGES = 500
}

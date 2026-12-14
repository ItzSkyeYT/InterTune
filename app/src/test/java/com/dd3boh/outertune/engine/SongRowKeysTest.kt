/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.utils.SongVersions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A song row keeps its base title and version key once worked out (12 Dec 2026, home-fast-014: a third of a pull's build
 * on a large library went in working them out again for every song, two or three times a build): the same values as
 * SongVersions.baseTitle and versionKey, never part of what the row is, and the version groups and the pool's door made
 * from them the same as before.
 */
class SongRowKeysTest {
    private val titles = listOf(
        "Africa" to "Toto", "Africa (Live)" to "Toto", "Toto - Africa" to "Toto", "Sunflower" to "Post Malone", "Sunflower" to "Rex Orange County",
        "Pizza Hotline - Automata | MOTORSLICE OST" to "Pizza Hotline", "BEHEMOTH - SUPER SLOWED & REVERBED" to null, "(Intro)" to "Someone",
        "Don't Stop Me Now - Remastered 2011" to "Queen", "Dreiton - C418 - Slowed + Reverb" to "C418", "Ünïcödé — Song" to "Ärtist",
    )

    @Test
    fun `a row's base title and version key are the functions' own, kept, and left out of what the row is`() {
        for ((i, tv) in titles.withIndex()) {
            val (title, artist) = tv
            val row = SongRow("s$i", title, "a$i", artist)
            assertEquals(SongVersions.baseTitle(title, artist), row.baseTitle)
            assertEquals(versionKey(title, artist), row.versionKey)
            // Worked out once: the same string the second time.
            assertSame(row.versionKey, row.versionKey)
            // Not part of the row: a copy, or an equal row whose keys were never asked, is equal, and a copy asks again.
            val fresh = SongRow("s$i", title, "a$i", artist)
            assertEquals(fresh, row)
            assertEquals(fresh.hashCode(), row.hashCode())
            val liked = row.copy(liked = true)
            assertEquals(row.versionKey, liked.versionKey)
            if (row.versionKey.isNotEmpty()) assertNotSame(row.versionKey, liked.versionKey)
        }
    }

    @Test
    fun `version groups and the pool's door read the rows' own keys and group as before`() {
        val rows = titles.mapIndexed { i, (t, a) -> SongRow("s$i", t, "a$i", a) }
        val links = listOf(VersionLink("s3", "s5"))
        val groups = VersionGroups(rows, links)
        // Before: groups made from the functions, by hand.
        val byBase = rows.filter { SongVersions.baseTitle(it.title, it.artistName).isNotEmpty() }.groupBy { SongVersions.baseTitle(it.title, it.artistName) }
        for (same in byBase.values) for (r in same) assertTrue(groups.sameGroup(same.first().id, r.id))
        assertTrue(groups.sameGroup("s3", "s5"))
        assertTrue(!groups.sameGroup("s0", "s3"))
        val input = EngineInput(now = 0, songs = rows.associateBy { it.id }, listens = emptyList(), edges = emptyList(),
            exclusions = listOf(ExclusionRow(1, "s0")))
        val door = PoolDoor(input)
        // A ban by title and artist: the live Africa by Toto goes with it, Sunflower by another artist does not.
        assertTrue(!door.keeps("s1"))
        assertTrue(door.keeps("s4"))
        assertEquals(versionKey("Africa (Live)", "Toto"), door.keyOf(rows[1]))
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 0.14 engine's local part (experiments/features/local-recs/DESIGN.md): which YouTube Music song a file on the phone is,
 * by the room's rules, and what a pass has left to do. The cost of a wrong match is somebody's file standing for a remix,
 * a live take or another artist's song in every list built from it, so what is not surely the file's recording is none.
 */
class LocalMatcherTest {
    private val day = 86_400_000L
    private val now = 1_791_000_000_000L
    private val folder = "/storage/emulated/0/Music/Mel Boro/Daft Punk"

    private fun file(
        id: String = "LSa1b2c3d4",
        title: String = "Instant Crush",
        artists: List<String> = listOf("Daft Punk", "Julian Casablancas"),
        album: String? = "Random Access Memories",
        seconds: Int = 337,
        path: String? = "$folder/05 Instant Crush.flac",
        liked: Boolean = false,
        heardAt: Long? = null,
        addedAt: Long? = null,
    ) = LocalMatcher.File(id, title, artists, album, seconds, path, liked, heardAt, addedAt)

    private fun result(
        id: String, title: String = "Instant Crush", seconds: Int? = 337, artists: List<String> = listOf("Daft Punk", "Julian Casablancas"),
        album: String? = null, explicit: Boolean = false,
    ) = SongItem(
        id = id, title = title, artists = artists.map { Artist(name = it, id = null) }, album = album?.let { Album(it, "MPREb_$it") },
        duration = seconds, thumbnail = "", explicit = explicit,
    )

    @Test
    fun `a file is looked for by its tags alone, never by its name or its folder`() {
        val wanted = LocalMatcher.wanted(file())!!
        assertEquals("Instant Crush Daft Punk", wanted.query)
        assertEquals(337, wanted.durationSeconds)
        assertEquals("Random Access Memories", wanted.album)
        for (part in listOf("storage", "Music", "Mel", "Boro", "05", "flac")) assertFalse(part, part in wanted.query)
        // Untagged, a file is titled by its name, with or without its extension; an artist the phone doesn't know is "<unknown>".
        val untagged = listOf(
            file(title = "05 Instant Crush"), file(title = "05 Instant Crush.flac"), file(artists = listOf("<unknown>")),
            file(artists = listOf(" ")), file(artists = emptyList()), file(title = " "), file(path = null),
            // With no length nothing passes (StandIn.MIN_DURATION), so nothing is asked.
            file(seconds = 0), file(seconds = -1),
        )
        for (f in untagged) assertNull(f.toString(), LocalMatcher.wanted(f))
    }

    @Test
    fun `only the same recording is taken`() {
        val wanted = LocalMatcher.wanted(file())!!
        for (title in listOf("Instant Crush (Slowed)", "Instant Crush (Live)", "Instant Crush (Skrillex Remix)", "Instant Crush - Sped Up")) {
            assertNull(title, LocalMatcher.pick(wanted, listOf(result("VERSION0001", title))))
        }
        // Somebody else's, and the radio edit, which reads as the same title and is another length.
        assertNull(LocalMatcher.pick(wanted, listOf(result("COVER000001", artists = listOf("Karaoke Hits")))))
        assertNull(LocalMatcher.pick(wanted, listOf(result("RADIOEDIT01", "Instant Crush (Radio Edit)", 210))))
        // A few seconds between two uploads of one recording do not matter, and the first artist alone is enough.
        assertEquals("RIGHTSONG01", LocalMatcher.pick(wanted, listOf(result("VERSION0001", "Instant Crush (Live)"), result("RIGHTSONG01", seconds = 340)))?.id)
        assertEquals("FIRSTONLY01", LocalMatcher.pick(wanted, listOf(result("FIRSTONLY01", artists = listOf("Daft Punk"))))?.id)
    }

    @Test
    fun `the file's album decides between two that pass, and of a clean and an explicit take the explicit one`() {
        val wanted = LocalMatcher.wanted(file())!!
        val found = listOf(result("COMPILATION", album = "Hits 2013"), result("ALBUMTRACK1", album = "Random Access Memories"))
        assertEquals("ALBUMTRACK1", LocalMatcher.pick(wanted, found)?.id)
        // A file without an album tag takes the closest, then YouTube's order.
        assertEquals("COMPILATION", LocalMatcher.pick(LocalMatcher.wanted(file(album = null))!!, found)?.id)
        // Both pass and the file does not say which it is: the explicit one, as the room plays it.
        val takes = listOf(result("CLEANTAKE01"), result("EXPLICIT001", explicit = true))
        assertEquals("EXPLICIT001", LocalMatcher.pick(wanted, takes)?.id)
    }

    @Test
    fun `how sure is the import's total, and 1 for the same recording to the second`() {
        val wanted = LocalMatcher.wanted(file())!!
        assertEquals(1.0, LocalMatcher.scoreOf(wanted, result("RIGHTSONG01")), 1e-9)
        val off = LocalMatcher.scoreOf(wanted, result("FADED00001", seconds = 347))
        assertTrue(off.toString(), off in 0.84..0.9999)
    }

    @Test
    fun `the id a file carries is its song only at its length, and taken at its word where a length is missing`() {
        assertTrue(LocalMatcher.sameLength(337, result("CARRIED0001", seconds = 339)))
        assertFalse("a file cut short", LocalMatcher.sameLength(120, result("CARRIED0001", seconds = 337)))
        assertTrue(LocalMatcher.sameLength(0, result("CARRIED0001", seconds = 337)))
        assertTrue(LocalMatcher.sameLength(337, result("CARRIED0001", seconds = null)))
        assertEquals("aKiAkAnE_01", LocalMatcher.videoId(" aKiAkAnE_01 "))
        assertNull(LocalMatcher.videoId("not an id"))
        assertNull(LocalMatcher.videoId(null))
    }

    @Test
    fun `a file is looked for again when what it is looked for with changes, and not when it only moved`() {
        val key = LocalMatcher.tagsKey(file())
        assertEquals(key, LocalMatcher.tagsKey(file()))
        assertEquals("a moved file is the same song", key, LocalMatcher.tagsKey(file(path = "/storage/emulated/0/Download/05 Instant Crush.flac")))
        for (changed in listOf(
            file(title = "Instant Crush (feat. Julian Casablancas)"), file(artists = listOf("Julian Casablancas", "Daft Punk")),
            file(album = "Random Access Memories (10th Anniversary Edition)"), file(album = null), file(seconds = 338),
            file(path = "$folder/Instant Crush [aKiAkAnE_01].opus"),
        )) assertNotEquals(changed.toString(), key, LocalMatcher.tagsKey(changed))
    }

    @Test
    fun `a pass takes the files heard lately first, then the liked, then the newest`() {
        val files = listOf(
            file("LSold000001", addedAt = 10), file("LSnew000001", addedAt = 20), file("LSliked0001", liked = true),
            file("LSheardlong", heardAt = now - 90 * day), file("LSheardnow1", heardAt = now - day),
        )
        assertEquals(listOf("LSheardnow1", "LSheardlong", "LSliked0001", "LSnew000001", "LSold000001"), LocalMatcher.plan(files, emptyMap(), now).matches.map { it.id })
    }

    @Test
    fun `an answer kept stands until the tags change, and none is asked again after its days`() {
        val f = file(heardAt = now - day)
        val tags = LocalMatcher.tagsKey(f)
        fun kept(how: Int, at: Long, id: String? = null, listAt: Long = now - day, key: Int = tags) =
            mapOf(f.id to LocalMatcher.Kept(id, how, key, at, listAt))
        assertTrue(LocalMatcher.plan(listOf(f), kept(LocalMatcher.BY_TAGS, now - day, "RIGHTSONG01"), now).isEmpty)
        assertTrue(LocalMatcher.plan(listOf(f), kept(LocalMatcher.BY_ID, now - 400 * day, "RIGHTSONG01", listAt = now - day), now).isEmpty)
        assertTrue("no tags, never asked", LocalMatcher.plan(listOf(f), kept(LocalMatcher.NO_TAGS, now - 400 * day), now).isEmpty)
        assertTrue(LocalMatcher.plan(listOf(f), kept(LocalMatcher.NONE, now - LocalMatcher.NONE_RETRY_MS + day), now).isEmpty)
        assertEquals(listOf(f), LocalMatcher.plan(listOf(f), kept(LocalMatcher.NONE, now - LocalMatcher.NONE_RETRY_MS - day), now).matches)
        // New tags, a new look, whatever was found before.
        assertEquals(listOf(f), LocalMatcher.plan(listOf(f), kept(LocalMatcher.BY_TAGS, now - day, "RIGHTSONG01", key = tags + 1), now).matches)
        assertEquals(listOf(f), LocalMatcher.plan(listOf(f), kept(LocalMatcher.NO_TAGS, now - day, key = tags + 1), now).matches)
        // A clock put back is no reason to wait for ever.
        assertEquals(listOf(f), LocalMatcher.plan(listOf(f), kept(LocalMatcher.NONE, now + day), now).matches)
    }

    @Test
    fun `a matched file played or liked has its similar songs asked for when it has none or they are old`() {
        val heard = file("LSheard0001", heardAt = now - day)
        val liked = file("LSliked0001", liked = true)
        val neither = file("LSneither01")
        val files = listOf(heard, liked, neither)
        fun keep(listAt: Long, how: Int = LocalMatcher.BY_TAGS) =
            files.associate { it.id to LocalMatcher.Kept("YT_" + it.id.removePrefix("LS"), how, LocalMatcher.tagsKey(it), now - day, listAt) }
        val due = LocalMatcher.plan(files, keep(0), now)
        assertEquals(listOf("LSheard0001", "LSliked0001"), due.lists.map { it.file.id })
        assertEquals(listOf("YT_heard0001", "YT_liked0001"), due.lists.map { it.youtubeId })
        assertTrue(due.matches.isEmpty())
        assertTrue(LocalMatcher.plan(files, keep(now - LocalMatcher.LIST_STALE_MS + day), now).isEmpty)
        assertEquals(2, LocalMatcher.plan(files, keep(now - LocalMatcher.LIST_STALE_MS - day), now).lists.size)
        assertEquals(2, LocalMatcher.plan(files, keep(0, LocalMatcher.BY_ID), now).lists.size)
        // A file with no song has no list to ask for.
        val none = files.associate { it.id to LocalMatcher.Kept(null, LocalMatcher.NONE, LocalMatcher.tagsKey(it), now - day) }
        assertTrue(LocalMatcher.plan(files, none, now).isEmpty)
    }

    @Test
    fun `the answers' codes are the ones the queries name`() {
        assertEquals(listOf(0, 1, 2, 3), listOf(LocalMatcher.NONE, LocalMatcher.BY_TAGS, LocalMatcher.BY_ID, LocalMatcher.NO_TAGS))
        assertTrue("how IN (1, 2)" in com.dd3boh.outertune.db.daos.LocalMatchSql.TWINS)
        assertTrue("how != 3" in com.dd3boh.outertune.db.daos.LocalMatchSql.ASKS_SINCE)
        // As often as a streamed song's list is asked again (MusicService's RELATED_STALE_MS).
        val service = java.io.File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        assertTrue("private const val RELATED_STALE_MS = 90L * 24 * 60 * 60 * 1000" in service)
        assertEquals(90L * 24 * 60 * 60 * 1000, LocalMatcher.LIST_STALE_MS)
    }
}

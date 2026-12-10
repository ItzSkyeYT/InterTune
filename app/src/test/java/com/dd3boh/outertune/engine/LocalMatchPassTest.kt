/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.migration.SearchRefused
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.pages.RelatedPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * One pass of the matcher over the files on the phone (the 0.14 engine's local part, experiments/features/local-recs/
 * DESIGN.md), with YouTube and the database stood in for: what is asked, in what order, how often, what is kept, and that
 * nothing of a file but its tags, or the YouTube id it carries, ever goes out.
 */
class LocalMatchPassTest {
    private val day = 86_400_000L
    private val now = 1_791_000_000_000L
    private val folder = "/storage/emulated/0/Music/Mel Boro/Daft Punk"

    private val searches = mutableListOf<String>()
    private val idAsks = mutableListOf<String>()
    private val relatedAsks = mutableListOf<String>()
    private val waits = mutableListOf<Long>()
    private val order = mutableListOf<String>()
    private var results: (String) -> List<SongItem> = { emptyList() }
    private var catalogue: (String) -> SongItem? = { null }
    private var tagIds: (String) -> String? = { null }
    private var pages: (String) -> RelatedPage? = { null }
    private var allowed = true

    private data class Kept(val fileId: String, val youtubeId: String?, val how: Int, val score: Double)
    private data class Listed(val fileId: String, val youtubeId: String, val songs: List<String>, val versions: List<String>)

    private val kept = mutableListOf<Kept>()
    private val listed = mutableListOf<Listed>()

    private val store = object : LocalMatchPass.Store {
        override fun matched(file: LocalMatcher.File, youtubeId: String?, how: Int, score: Double, tags: Int, at: Long) {
            assertEquals(LocalMatcher.tagsKey(file), tags)
            assertEquals(now, at)
            kept += Kept(file.id, youtubeId, how, score)
        }

        override fun listed(file: LocalMatcher.File, youtubeId: String, songs: List<SongItem>, versions: List<String>, at: Long) {
            listed += Listed(file.id, youtubeId, songs.map { it.id }, versions)
        }
    }

    private fun pass() = LocalMatchPass(
        search = { query -> searches += query; order += "search"; results(query) },
        songById = { id -> idAsks += id; order += "id"; catalogue(id) },
        idInTags = { path -> tagIds(path) },
        related = { id -> relatedAsks += id; order += "related"; pages(id) },
        mayAsk = { allowed },
        store = store,
        now = { now },
        wait = { waits += it },
        spacingMs = 1_500,
    )

    private fun run(plan: LocalMatcher.Plan, budget: Int = LocalMatcher.PASS_ASKS) = runBlocking { pass().run(plan, budget) }

    private fun look(vararg files: LocalMatcher.File) = LocalMatcher.Plan(emptyList(), files.toList())

    private fun file(
        id: String = "LSa1b2c3d4",
        title: String = "Instant Crush",
        path: String? = "$folder/05 Instant Crush.flac",
        seconds: Int = 337,
        heardAt: Long? = null,
        liked: Boolean = false,
    ) = LocalMatcher.File(id, title, listOf("Daft Punk", "Julian Casablancas"), "Random Access Memories", seconds, path, liked, heardAt)

    private fun result(id: String, title: String = "Instant Crush", seconds: Int? = 337, artists: List<String> = listOf("Daft Punk", "Julian Casablancas")) =
        SongItem(id = id, title = title, artists = artists.map { Artist(name = it, id = null) }, album = null, duration = seconds, thumbnail = "")

    private fun page(songs: List<SongItem>, others: List<SongItem> = emptyList()) = RelatedPage(songs, emptyList(), emptyList(), emptyList(), others)

    @Test
    fun `a file with nothing to look with asks nothing and is kept so`() {
        val done = run(look(file(title = "05 Instant Crush"), file("LSnolength", seconds = 0)))
        assertTrue(searches.isEmpty() && idAsks.isEmpty() && relatedAsks.isEmpty())
        assertEquals(listOf(Kept("LSa1b2c3d4", null, LocalMatcher.NO_TAGS, 0.0), Kept("LSnolength", null, LocalMatcher.NO_TAGS, 0.0)), kept)
        assertEquals(2, done.noTags)
        assertEquals(0, done.asks)
        assertNull(done.stopped)
    }

    @Test
    fun `a tagged file is looked for once by title and first artist, and kept with how sure`() {
        results = { listOf(result("VERSION0001", "Instant Crush (Live)"), result("RIGHTSONG01")) }
        val done = run(look(file()))
        assertEquals(listOf("Instant Crush Daft Punk"), searches)
        assertEquals(listOf(Kept("LSa1b2c3d4", "RIGHTSONG01", LocalMatcher.BY_TAGS, 1.0)), kept)
        // Neither played nor liked: no list to ask for yet.
        assertTrue(relatedAsks.isEmpty())
        assertEquals(1, done.byTags)
        assertEquals(1, done.asks)
    }

    @Test
    fun `a file whose results are all other recordings is kept as having none`() {
        results = { listOf(result("VERSION0001", "Instant Crush (Live)"), result("COVER000001", artists = listOf("Karaoke Hits"))) }
        val done = run(look(file()))
        assertEquals(listOf(Kept("LSa1b2c3d4", null, LocalMatcher.NONE, 0.0)), kept)
        assertEquals(1, done.none)
    }

    @Test
    fun `the id a file carries comes first, by its name or its tags, and its tags are looked for only when it says nothing`() {
        catalogue = { id -> if (id == "aKiAkAnE_01" || id == "TAGGEDID001") result(id, seconds = 338) else if (id == "SHORTONE001") result(id, seconds = 120) else null }
        results = { listOf(result("RIGHTSONG01")) }
        tagIds = { path -> if (path.endsWith("tagged.opus")) "TAGGEDID001" else null }
        run(look(
            file("LSbyname001", path = "$folder/Instant Crush [aKiAkAnE_01].opus"),
            file("LSbytags001", path = "$folder/tagged.opus"),
            // Another length than the file: not its song, so its tags are looked for.
            file("LSshort0001", path = "$folder/Instant Crush [SHORTONE001].opus"),
            // An id YouTube Music has no song for, the same.
            file("LSunknown01", path = "$folder/Instant Crush [UNKNOWNID01].opus"),
        ))
        assertEquals(listOf("aKiAkAnE_01", "TAGGEDID001", "SHORTONE001", "UNKNOWNID01"), idAsks)
        assertEquals(2, searches.size)
        assertEquals(
            listOf(
                Kept("LSbyname001", "aKiAkAnE_01", LocalMatcher.BY_ID, 1.0), Kept("LSbytags001", "TAGGEDID001", LocalMatcher.BY_ID, 1.0),
                Kept("LSshort0001", "RIGHTSONG01", LocalMatcher.BY_TAGS, 1.0), Kept("LSunknown01", "RIGHTSONG01", LocalMatcher.BY_TAGS, 1.0),
            ),
            kept,
        )
    }

    @Test
    fun `an ask by id that fails is not taken for an answer`() {
        catalogue = { throw IOException("no network") }
        results = { listOf(result("RIGHTSONG01")) }
        run(look(file(path = "$folder/Instant Crush [aKiAkAnE_01].opus")))
        // Looked for by its tags instead, as the room does.
        assertEquals(listOf(Kept("LSa1b2c3d4", "RIGHTSONG01", LocalMatcher.BY_TAGS, 1.0)), kept)
        // With no tags to fall back on, the file is left for the next pass, not kept as having no song.
        kept.clear()
        val done = run(look(file(title = "Instant Crush [aKiAkAnE_01]", path = "$folder/Instant Crush [aKiAkAnE_01].opus")))
        assertTrue(kept.isEmpty())
        assertEquals(LocalMatchPass.Stop.FAILED, done.stopped)
        // And one YouTube Music has no song for is none, with no search: there is nothing to search with.
        catalogue = { null }
        searches.clear()
        run(look(file(title = "Instant Crush [aKiAkAnE_01]", path = "$folder/Instant Crush [aKiAkAnE_01].opus")))
        assertEquals(listOf(Kept("LSa1b2c3d4", null, LocalMatcher.NONE, 0.0)), kept)
        assertTrue(searches.isEmpty())
    }

    @Test
    fun `a played or liked file gets its similar songs at once, kept by the rule a streamed song's are`() {
        results = { listOf(result("RIGHTSONG01")) }
        pages = {
            page(
                listOf(
                    result("RIGHTSONG01"), result("OTHER000001", "One More Time", 320, listOf("Daft Punk")), result("OTHER000001", "One More Time", 320, listOf("Daft Punk")),
                    result("SELFVERSION", "Instant Crush (Slowed)"), result("OTHER000002", "Get Lucky", 369, listOf("Daft Punk")),
                ),
                others = listOf(result("LIVE0000001", "Instant Crush (Live)"), result("RIGHTSONG01")),
            )
        }
        val done = run(look(file("LSheard0001", heardAt = now - day), file("LSliked0001", liked = true)))
        assertEquals(listOf("search", "related", "search", "related"), order)
        assertEquals(listOf("RIGHTSONG01", "RIGHTSONG01"), relatedAsks)
        val songs = listOf("OTHER000001", "OTHER000002")
        assertEquals(
            listOf(Listed("LSheard0001", "RIGHTSONG01", songs, listOf("LIVE0000001")), Listed("LSliked0001", "RIGHTSONG01", songs, listOf("LIVE0000001"))),
            listed,
        )
        assertEquals(2, done.lists)
        assertEquals(6, done.asks)
        // A page YouTube does not have is asked, and nothing comes of it but the note that it was.
        listed.clear()
        pages = { null }
        run(LocalMatcher.Plan(listOf(LocalMatcher.ListDue(file(heardAt = now - day), "RIGHTSONG01")), emptyList()))
        assertEquals(listOf(Listed("LSa1b2c3d4", "RIGHTSONG01", emptyList(), emptyList())), listed)
    }

    @Test
    fun `the lists due come before the files to look for`() {
        results = { listOf(result("RIGHTSONG01")) }
        pages = { page(listOf(result("OTHER000001", "One More Time", 320, listOf("Daft Punk")))) }
        run(LocalMatcher.Plan(listOf(LocalMatcher.ListDue(file("LSmatched01", heardAt = now - day), "RIGHTSONG01")), listOf(file("LSnew000001"))))
        assertEquals(listOf("related", "search"), order)
    }

    @Test
    fun `requests are spaced, the budget holds, and a list is not begun without room for both its requests`() {
        results = { listOf(result("RIGHTSONG01")) }
        var done = run(look(file("LSone000001"), file("LStwo000001"), file("LSthree0001")), budget = 2)
        assertEquals(2, searches.size)
        assertEquals("one pause, between the two", listOf(1_500L), waits)
        assertEquals(listOf("LSone000001", "LStwo000001"), kept.map { it.fileId })
        assertEquals(LocalMatchPass.Stop.BUDGET, done.stopped)
        assertEquals(2, done.asks)
        // A played file matched with one request left: its list waits for the next pass, where the plan has it due.
        kept.clear(); searches.clear()
        done = run(look(file("LSheard0001", heardAt = now - day)), budget = 2)
        assertEquals(1, kept.size)
        assertTrue(relatedAsks.isEmpty())
        assertNull(done.stopped)
        done = run(LocalMatcher.Plan(listOf(LocalMatcher.ListDue(file(heardAt = now - day), "RIGHTSONG01")), emptyList()), budget = 1)
        assertTrue(relatedAsks.isEmpty())
        assertEquals(LocalMatchPass.Stop.BUDGET, done.stopped)
    }

    @Test
    fun `a refusal or a failure ends the pass, and the file it was for is left for the next one`() {
        results = { throw SearchRefused() }
        assertEquals(LocalMatchPass.Stop.REFUSED, run(look(file(), file("LSnext00001"))).stopped)
        assertEquals(1, searches.size)
        assertTrue(kept.isEmpty())
        results = { throw IOException("no network") }
        assertEquals(LocalMatchPass.Stop.FAILED, run(look(file())).stopped)
        assertTrue(kept.isEmpty())
        pages = { throw IOException("no network") }
        assertEquals(LocalMatchPass.Stop.FAILED, run(LocalMatcher.Plan(listOf(LocalMatcher.ListDue(file(heardAt = now - day), "RIGHTSONG01")), emptyList())).stopped)
        assertTrue(listed.isEmpty())
    }

    @Test
    fun `nothing is asked once it may not be, and a list that comes back after it was turned off is not kept`() {
        allowed = false
        results = { listOf(result("RIGHTSONG01")) }
        val done = run(look(file("LSuntagged1", title = "05 Instant Crush"), file()))
        assertTrue(searches.isEmpty())
        // A file with no tags asks nothing, so it is kept all the same.
        assertEquals(listOf("LSuntagged1"), kept.map { it.fileId })
        assertEquals(LocalMatchPass.Stop.OFF, done.stopped)
        allowed = true
        pages = { allowed = false; page(listOf(result("OTHER000001", "One More Time", 320, listOf("Daft Punk")))) }
        assertEquals(LocalMatchPass.Stop.OFF, run(LocalMatcher.Plan(listOf(LocalMatcher.ListDue(file(heardAt = now - day), "RIGHTSONG01")), emptyList())).stopped)
        assertTrue(listed.isEmpty())
    }

    @Test
    fun `nothing of a file's name or folder goes out`() {
        results = { listOf(result("RIGHTSONG01")) }
        catalogue = { id -> result(id, seconds = 337) }
        pages = { page(emptyList()) }
        run(look(
            file("LSuntagged1", title = "05 Instant Crush"), file("LSheard0001", heardAt = now - day),
            file("LScarried01", path = "$folder/Instant Crush [aKiAkAnE_01].opus", liked = true),
        ))
        val sent = searches + idAsks + relatedAsks
        assertTrue(sent.isNotEmpty())
        for (word in listOf("storage", "Music", "Mel", "Boro", "05", ".flac", ".opus", "/")) {
            assertFalse("$word went out in $sent", sent.any { word in it })
        }
    }
}

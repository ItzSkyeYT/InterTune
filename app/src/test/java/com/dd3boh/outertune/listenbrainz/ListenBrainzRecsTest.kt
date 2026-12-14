/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.listenbrainz

import com.dd3boh.listenbrainz.models.MadeForYou
import com.dd3boh.listenbrainz.models.PlaylistTrack
import com.dd3boh.listenbrainz.models.Recommended
import com.dd3boh.listenbrainz.models.RecommendedRecording
import com.dd3boh.listenbrainz.models.RecordingName
import com.dd3boh.outertune.migration.ImportMatcher
import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.SongItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

/**
 * ListenBrainz's picks for a connected account (Unreleased.LB_RECS, ListenBrainzRecs): which of its playlists the
 * shelf shows, how their songs become songs to play (the import's matching, a confident match only, the rest counted),
 * the never-heard picks and where they go in Discover, what is kept between runs, and where the app wires it.
 *
 * The playlists and recordings are the ones ListenBrainz gave on 23 Nov 2026 for a public account (the module's
 * ListenBrainzRecommendationsTest reads the answers themselves), as its reader makes them; the YouTube results are
 * made up in the shape a search gives.
 */
class ListenBrainzRecsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    /** When the answers were asked. */
    private val now = at("2026-11-23T12:00:00Z")

    private val daily = MadeForYou("b3c266c5-a45c-4c8c-88cf-35a5a39826dd", "Daily Jams for example_listener, 2026-11-23 Mon", "daily-jams", at("2026-11-22T23:02:57.778Z"), at("2026-12-06T23:02:51.268Z"))
    private val exploration = MadeForYou("55f2a01f-3974-46ca-8461-a8a84886eba4", "Weekly Exploration for example_listener, week of 2026-08-24 Mon", "weekly-exploration", at("2026-08-23T22:13:00.700Z"), at("2026-09-06T22:12:57.892Z"))
    private val jams = MadeForYou("54cc305b-f68e-4ab8-a2b9-3188727a3b5b", "Weekly Jams for example_listener, week of 2026-08-24 Mon", "weekly-jams", at("2026-08-23T22:07:21.126Z"), at("2026-09-06T22:07:08.989Z"))
    private val jamsBefore = MadeForYou("97311398-1604-4bb3-8a6e-435e5e241dd2", "Weekly Jams for example_listener, week of 2026-08-17 Mon", "weekly-jams", at("2026-08-16T22:07:13.829Z"), at("2026-08-30T22:07:10.725Z"))
    private val explorationBefore = MadeForYou("865982ba-7d21-48f5-81ce-893a3f341faa", "Weekly Exploration for example_listener, week of 2026-07-28 Tue", "weekly-exploration", at("2026-07-28T12:24:12.184Z"), at("2026-08-11T12:24:12.180Z"))
    private val discoveries = MadeForYou("3c8f40f3-0e59-4275-8b86-8f3d3588b4d8", "Top Discoveries of 2025 for example_listener", "top-discoveries-of-2025", at("2026-02-22T10:42:29.813Z"), null)
    private val missed = MadeForYou("b0a1c836-9635-4080-a676-a48a9b74b853", "Top Missed Recordings of 2025 for example_listener", "top-missed-recordings-of-2025", at("2026-02-22T10:26:09.147Z"), null)
    private val discoveriesBefore = MadeForYou("ab38c78b-e6a2-4ce3-8d16-e87afa8d70d3", "Top Discoveries of 2024 for example_listener", "top-discoveries-of-2024", at("2026-02-22T08:46:22.037Z"), null)

    /** ListenBrainz's list on 23 Nov 2026, in its order. */
    private val listed = listOf(daily, exploration, jams, jamsBefore, explorationBefore, discoveries, missed, discoveriesBefore)

    /** The first three songs of that Daily Jams. */
    private val particles = PlaylistTrack("e6c231a6-4e82-47e7-b8e2-8bd5d92b4474", "Particles", listOf("Ólafur Arnalds"), "Island Songs", 235_000)
    private val higherGround = PlaylistTrack("868cdd62-00a9-4fe9-afbd-74ec9f8901fd", "Higher Ground", listOf("ODESZA", "Naomi Wild"), null, 215_130)
    private val coldEarth = PlaylistTrack("28b58f86-dc23-4745-ba8d-1964f2c1c23a", "Cold Earth", listOf("Boards of Canada"), null, 222_466)

    private fun found(id: String, title: String, artist: String, seconds: Int) =
        SongItem(id = id, title = title, artists = listOf(Artist(artist, "UC$id")), album = Album("An album", "MPRE$id"), duration = seconds, thumbnail = "https://lh3.googleusercontent.com/$id")

    // ---- Which playlists

    @Test
    fun `the shelf takes the newest of each kind still current, then the newest year's two`() {
        // On 23 Nov 2026 the weekly ones had not been made since August, and ListenBrainz had let them go in September.
        assertEquals(listOf(daily, missed, discoveries), LbRecs.chosen(listed, now))
        // While they were current: today's first, then the week's, the newer of two Weekly Jams.
        val august = at("2026-08-25T12:00:00Z")
        assertEquals(listOf(daily, exploration, jams, missed, discoveries), LbRecs.chosen(listed, august))
        assertEquals(emptyList<MadeForYou>(), LbRecs.chosen(emptyList(), now))
        // A kind it may add one day is not shown until it is known.
        assertEquals(emptyList<MadeForYou>(), LbRecs.chosen(listOf(daily.copy(kind = "something-new"), discoveriesBefore.copy(kind = null)), now))
    }

    @Test
    fun `a playlist's name is ListenBrainz's own, without whom and when`() {
        assertEquals("Daily Jams", LbRecs.shortName(daily.title))
        assertEquals("Weekly Exploration", LbRecs.shortName(exploration.title))
        assertEquals("Top Missed Recordings of 2025", LbRecs.shortName(missed.title))
        assertEquals("Something else", LbRecs.shortName("Something else"))
    }

    // ---- A playlist to play

    @Test
    fun `a playlist is on the shelf once each song was looked for, with the ones not found counted`() {
        var state = LbRecs.listed(RecsState("example_listener"), LbRecs.chosen(listed, now), now)
        assertEquals(listOf(null, null, null), state.playlists.map { it.tracks })
        state = LbRecs.withTracks(state, daily.mbid, listOf(particles, higherGround, coldEarth), now)
        assertEquals(listOf(particles.mbid, higherGround.mbid, coldEarth.mbid), LbRecs.waiting(state))
        assertTrue(LbRecs.shelf(state).isEmpty())

        state = LbRecs.looked(state, particles.mbid!!, found("p", "Particles", "Ólafur Arnalds", 235), now)
        state = LbRecs.looked(state, higherGround.mbid!!, found("h", "Higher Ground", "ODESZA", 215), now)
        // Not yet: a card that grew while it was looked at would say less than it has.
        assertTrue(LbRecs.shelf(state).isEmpty())
        state = LbRecs.looked(state, coldEarth.mbid!!, null, now)

        val card = LbRecs.shelf(state).single()
        assertEquals(daily.mbid, card.mbid)
        assertEquals("Daily Jams", card.name)
        assertEquals(listOf("p", "h"), card.songs.map { it.id })
        assertEquals(1, card.missing)
        assertTrue(LbRecs.waiting(state).isEmpty())

        // Listed again later, it keeps its songs and asks for nothing more.
        val again = LbRecs.listed(state, LbRecs.chosen(listed, now + LbRecs.LIST_EVERY_MS), now + LbRecs.LIST_EVERY_MS)
        assertEquals(listOf(particles.mbid, higherGround.mbid, coldEarth.mbid), again.playlists.first().tracks)
        assertEquals(LbRecs.shelf(state), LbRecs.shelf(again))
    }

    @Test
    fun `a song met in another playlist is not looked for twice, and a playlist with nothing found is not shown`() {
        var state = LbRecs.listed(RecsState("example_listener"), listOf(daily, missed), now)
        state = LbRecs.withTracks(state, daily.mbid, listOf(particles, coldEarth), now)
        state = LbRecs.looked(state, particles.mbid!!, found("p", "Particles", "Ólafur Arnalds", 235), now)
        state = LbRecs.looked(state, coldEarth.mbid!!, null, now)
        state = LbRecs.withTracks(state, missed.mbid, listOf(coldEarth, particles), now)
        assertTrue(LbRecs.waiting(state).isEmpty())
        assertEquals(listOf("Daily Jams", "Top Missed Recordings of 2025"), LbRecs.shelf(state).map { it.name })

        val nothing = LbRecs.withTracks(state, missed.mbid, listOf(coldEarth), now)
        assertEquals(listOf("Daily Jams"), LbRecs.shelf(nothing).map { it.name })
    }

    @Test
    fun `songs are found the import's way, and one it would ask about is left out`() = runBlocking<Unit> {
        val song = KeptSong("Particles", listOf("Ólafur Arnalds"), 235_000, found = null, lookedAt = null, heldAt = now)
        assertEquals(235, LbRecs.wanted(song).durationSeconds)
        val right = found("p", "Particles", "Ólafur Arnalds", 235)
        val live = found("l", "Particles (Live)", "Ólafur Arnalds", 290)
        assertEquals("p", LbRecs.foundIn(ImportMatcher(search = { listOf(live, right) }, wait = {}).resolve(LbRecs.wanted(song)))?.id)
        // The live take alone: the import would put it to the listener, so here it is not found.
        assertNull(LbRecs.foundIn(ImportMatcher(search = { listOf(live) }, wait = {}).resolve(LbRecs.wanted(song))))
        // Nor with no length to tell versions apart, however good the name.
        assertNull(LbRecs.foundIn(ImportMatcher(search = { listOf(right) }, wait = {}).resolve(LbRecs.wanted(song.copy(durationMs = null)))))
        // Two artists as two, as the import scores them: each together, and the first alone.
        assertEquals(listOf("ODESZA", "Naomi Wild"), LbRecs.wanted(KeptSong(higherGround.title, higherGround.artists, higherGround.durationMs, null, null, now)).artists)
    }

    // ---- The picks for Discover

    @Test
    fun `only recordings never listened to are picked, best first`() {
        val recordings = (0 until 60).map { i ->
            RecommendedRecording(mbid = "%08d-0000-4000-8000-000000000000".format(i), score = 1.0 - i / 100.0, lastListened = if (i in listOf(27, 28, 44)) null else "2025-10-10T21:01:44.000Z")
        }
        val recommended = Recommended(madeAt = 1787653608L, total = 1000, recordings = recordings)
        assertEquals(listOf(27, 28, 44).map { recordings[it].mbid }, LbRecs.neverHeard(recommended))
        assertEquals(emptyList<String>(), LbRecs.neverHeard(null))
        val many = Recommended(1L, 300, (0 until 300).map { RecommendedRecording("%08d-0000-4000-8000-000000000000".format(it), 0.5, null) })
        assertEquals(LbRecs.PICKS_KEPT, LbRecs.neverHeard(many).size)

        // Kept are those named; ListenBrainz knew no name for the third.
        val wanted = LbRecs.neverHeard(recommended)
        val names = mapOf(
            wanted[0] to RecordingName(wanted[0], "The Shape of Memory", listOf("Max Cooper"), 278_268),
            wanted[1] to RecordingName(wanted[1], "Japan (Satin Jackets remix)", listOf("Tycho", "Saint Sinner"), 237_419),
        )
        var state = LbRecs.listed(RecsState("example_listener"), listOf(daily), now)
        state = LbRecs.withTracks(state, daily.mbid, listOf(particles), now)
        state = LbRecs.picked(state, recommended, wanted, names, now)
        assertEquals(wanted.take(2), state.picks)
        assertEquals(1787653608L, state.madeAt)
        assertEquals(now, state.askedAt)
        // The shelf's songs are looked for first, then the picks.
        assertEquals(listOf(particles.mbid) + wanted.take(2), LbRecs.waiting(state))

        state = LbRecs.looked(state, wanted[0], found("s", "The Shape of Memory", "Max Cooper", 278), now)
        state = LbRecs.looked(state, wanted[1], null, now)
        assertEquals(listOf("s"), LbRecs.picks(state).map { it.id })

        // None made yet (204): no picks, and asked again tomorrow.
        val none = LbRecs.picked(state, null, emptyList(), emptyMap(), now)
        assertTrue(none.picks.isEmpty())
        assertEquals(0L, none.madeAt)
        assertFalse(LbRecs.due(none.askedAt, LbRecs.PICKS_EVERY_MS, now + 1))
        assertTrue(LbRecs.due(none.askedAt, LbRecs.PICKS_EVERY_MS, now + LbRecs.PICKS_EVERY_MS))
    }

    @Test
    fun `in Discover the engine's own cards come first, ListenBrainz's after them`() {
        val engine = (1..20).map { "e$it" }
        val theirs = (1..10).map { "l$it" }
        // A full row: ListenBrainz has its last column of four.
        assertEquals(engine.take(16) + theirs.take(4), LbRecs.intoDiscover(engine, theirs))
        // A thin one: ListenBrainz fills the rest.
        assertEquals(engine.take(10) + theirs, LbRecs.intoDiscover(engine.take(10), theirs))
        assertEquals(engine.take(18) + theirs.take(2), LbRecs.intoDiscover(engine.take(18), theirs.take(2)))
        // Nothing from ListenBrainz: the row as it was.
        assertEquals(engine, LbRecs.intoDiscover(engine + listOf("e21", "e22"), emptyList()))
        // Alone, a full column at least, as the engine needs its minimum.
        assertEquals(theirs, LbRecs.intoDiscover(emptyList(), theirs))
        assertEquals(emptyList<String>(), LbRecs.intoDiscover(emptyList(), theirs.take(3)))
        assertEquals((1..30).map { "l$it" }.take(20), LbRecs.intoDiscover(emptyList(), (1..30).map { "l$it" }))
    }

    // ---- Kept between runs

    @Test
    fun `what is kept comes back as it was, and a file of another version is none`() {
        var state = LbRecs.listed(RecsState("example_listener"), listOf(daily, missed), now)
        state = LbRecs.withTracks(state, daily.mbid, listOf(particles, higherGround, coldEarth), now)
        state = LbRecs.looked(state, particles.mbid!!, found("p", "Particles", "Ólafur Arnalds", 235).copy(explicit = true, musicVideoType = "MUSIC_VIDEO_TYPE_ATV"), now)
        state = LbRecs.looked(state, higherGround.mbid!!, null, now)
        state = state.copy(askedAt = now, madeAt = 1787653608L, picks = listOf(coldEarth.mbid!!))

        val file = File(folder.root, ListenBrainzRecs.FILE)
        LbRecsStore.write(file, state)
        assertEquals(state, LbRecsStore.read(file))
        assertFalse(File(file.path + ".new").exists())

        assertNull(LbRecsStore.decode(LbRecsStore.encode(state).replace("\"version\":1", "\"version\":2")))
        assertNull(LbRecsStore.decode("not json"))
        assertNull(LbRecsStore.read(File(folder.root, "none.json")))
    }

    @Test
    fun `a song nothing has held for a month is let go`() {
        val later = now + 1_000
        var state = LbRecs.listed(RecsState("example_listener"), listOf(daily), now)
        state = LbRecs.withTracks(state, daily.mbid, listOf(particles), now)
        state = state.copy(songs = state.songs + ("gone" to KeptSong("Gone", listOf("Someone"), null, null, now, heldAt = later - LbRecs.HELD_MS)) +
            ("recent" to KeptSong("Recent", listOf("Someone"), null, null, now, heldAt = later - LbRecs.HELD_MS + 1)))
        val pruned = LbRecs.pruned(state, later)
        assertEquals(setOf(particles.mbid, "recent"), pruned.songs.keys)
        assertEquals(later, pruned.songs.getValue(particles.mbid!!).heldAt)
    }

    @Test
    fun `asked again only when due, and at once when the clock went back`() {
        assertTrue(LbRecs.due(0L, LbRecs.LIST_EVERY_MS, now))
        assertFalse(LbRecs.due(now, LbRecs.LIST_EVERY_MS, now + LbRecs.LIST_EVERY_MS - 1))
        assertTrue(LbRecs.due(now, LbRecs.LIST_EVERY_MS, now + LbRecs.LIST_EVERY_MS))
        assertTrue(LbRecs.due(now, LbRecs.LIST_EVERY_MS, now - 1))
    }

    @Test
    fun `only a connected account is asked about`() {
        assertEquals("example_listener", ListenBrainzRecs.connectedOf("b5d5a3e2-7f41-4c2e-9a1d-3c6f0e8d4a71", " example_listener "))
        assertNull(ListenBrainzRecs.connectedOf("", "example_listener"))
        assertNull(ListenBrainzRecs.connectedOf(null, "example_listener"))
        assertNull(ListenBrainzRecs.connectedOf("b5d5a3e2-7f41-4c2e-9a1d-3c6f0e8d4a71", " "))
    }

    // ---- Where the app has it

    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun code(path: String) = File(sources, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `nothing is asked, kept or drawn without the flag, a debug one`() {
        assertTrue("val LB_RECS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"" in code("constants/Unreleased.kt"))
        val recs = code("listenbrainz/ListenBrainzRecs.kt")
        assertTrue(recs.substringAfter("fun refresh() {").trimStart().startsWith("if (!Unreleased.LB_RECS) return"))
        assertTrue("if (Unreleased.LB_RECS) scope.launch {" in recs)
        assertTrue("listenBrainzShelf.takeIf { Unreleased.LB_RECS && it.isNotEmpty() }" in code("ui/screens/HomeScreen.kt"))
        assertTrue("if (!Unreleased.LB_RECS) return emptyList()" in code("viewmodels/HomeViewModel.kt"))
    }

    @Test
    fun `the token says only whether an account is connected, and disconnecting forgets everything`() {
        val recs = code("listenbrainz/ListenBrainzRecs.kt")
        val uses = recs.lines().filter { "ListenBrainzTokenKey" in it && !it.trimStart().startsWith("import ") }
        assertEquals(2, uses.size)
        assertTrue(uses.joinToString("\n"), uses.all { "connectedOf(" in it })
        val forget = recs.substringAfter("private fun forget() {").substringBefore("\n    }")
        for (gone in listOf("_shelf.value = emptyList()", "_picks.value = emptyList()", "file.delete()")) assertTrue(gone, gone in forget)
        assertTrue(".collect { user -> if (user == null) forget() else refresh() }" in recs)
        // The stand-in account to see it with is the debug app's alone.
        assertTrue("private fun debugAccount(): String? = if (!BuildConfig.DEBUG) null else runCatching {" in recs)
    }

    @Test
    fun `the shelf sits under the rows of the listener's own listening, and Discover keeps the engine's cards first`() {
        val home = code("ui/screens/HomeScreen.kt")
        val keep = home.indexOf("item(key = \"keep_grid\"")
        val shelf = home.indexOf("item(key = \"listenbrainz_row\", contentType = HOME_ROW)")
        val account = home.indexOf("item(key = \"account_title\"")
        assertTrue("$keep < $shelf < $account", keep in 0 until shelf && shelf < account)
        assertTrue("origin = PlayOrigin.HOME_ROW" in home.substring(shelf, account))
        val model = code("viewmodels/HomeViewModel.kt")
        // The rows' rules are one copy since Home's step 3 (home/HomeTidy.kt), which today's pass calls with Discover's pools.
        val rules = code("home/HomeTidy.kt")
        assertTrue(Regex("""LbRecs\.intoDiscover\(\s*songRow\(pass, block\.library\(songs\), again, fresh = true, maxPerArtist = PER_ARTIST\),\s*songRow\(pass, block\.library\(listenBrainz\), again, fresh = true, maxPerArtist = PER_ARTIST\),\s*\)""").containsMatchIn(rules))
        assertTrue("rows.discover(pass, discoverPool, listenBrainzPool, discoverWanted(), againIds)" in model)
        assertTrue("\"lb\"" in model && "LISTENBRAINZ_REASON -> stringResource(R.string.reason_listenbrainz)" in home)
    }

    @Test
    fun `its words are held from translators, with their French`() {
        fun texts(folder: String) = File("src/main/res/$folder/strings-ot.xml").readText()
        for (folder in listOf("values", "values-fr")) {
            val text = texts(folder)
            for (name in listOf("listenbrainz_recs_title", "reason_listenbrainz")) {
                assertTrue("$name in $folder", Regex("""<string name="$name" translatable="false">[^<]+</string>""").containsMatchIn(text))
            }
            assertTrue("listenbrainz_recs_missing in $folder", "<plurals name=\"listenbrainz_recs_missing\" translatable=\"false\">" in text)
            assertFalse('—' in text.substringAfter("name=\"listenbrainz_recs_title\"").substringBefore("</plurals>"))
        }
    }
}

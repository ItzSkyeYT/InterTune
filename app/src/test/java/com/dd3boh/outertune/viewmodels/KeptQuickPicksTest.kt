/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import com.dd3boh.outertune.constants.QuickPicksSource
import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.BrowseEndpoint
import com.zionhuang.innertube.pages.HomePage
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Quick picks shown at once from the row it showed last (KeptQuickPicks, Unreleased.KEPT_QUICK_PICKS, his word of
 * 4 Dec 2026: "the quick picks loading is painfully slow and just shows the shadow layout"). The same cards in the same
 * order, only under the source and the account they were built for, and the new row swapped in under no finger.
 */
class KeptQuickPicksTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun song(n: Int) = SongItem(
        id = "video$n",
        title = "Song $n",
        artists = listOf(Artist(name = "Artist $n", id = "UCartist$n"), Artist(name = "Guest", id = null)),
        album = if (n % 2 == 0) Album(name = "Album $n", id = "MPREb_$n") else null,
        duration = 180 + n,
        thumbnail = "https://lh3.googleusercontent.com/cover$n=w120-h120-l90-rj",
        explicit = n == 3,
        endpoint = WatchEndpoint(
            videoId = "video$n", playlistId = "RDAMVMvideo$n", params = "wAEB",
            watchEndpointMusicSupportedConfigs = WatchEndpoint.WatchEndpointMusicSupportedConfigs(
                WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig(if (n == 2) "MUSIC_VIDEO_TYPE_OMV" else "MUSIC_VIDEO_TYPE_ATV")
            ),
        ),
        setVideoId = if (n == 5) "set5" else null,
        musicVideoType = if (n == 2) "MUSIC_VIDEO_TYPE_OMV" else "MUSIC_VIDEO_TYPE_ATV",
    )

    private val youtubeRow = (1..20).map(::song)

    private fun kept(yt: List<SongItem>? = youtubeRow, local: List<String>? = null, source: QuickPicksSource = QuickPicksSource.YOUTUBE, account: Int = 0) =
        KeptQuickPicks.Saved(
            source = source.name, account = account, shownSource = if (yt != null) 1 else 0, engineFallback = 0,
            savedAt = 1_764_844_800_000L, yt = yt, localIds = local,
        )

    @Test
    fun `YouTube's row comes back the same cards in the same order`() {
        val back = KeptQuickPicks.decode(KeptQuickPicks.encode(kept()))
        assertNotNull(back)
        // What a card draws and what a tap or its menu plays from: the id, the title, the artists with their ids, the
        // album, the length, the cover, the explicit mark, whether it is a video, and the way YouTube said to play it.
        assertEquals(youtubeRow, back!!.yt)
        assertEquals(QuickPicksSource.YOUTUBE.name, back.source)
        assertEquals(1, back.shownSource)
        assertEquals(1_764_844_800_000L, back.savedAt)
        assertNull(back.localIds)
    }

    @Test
    fun `a row of the library's songs is kept as its ids, in order, and read back from the database`() {
        // A library row can hold songs on the phone: their covers and their paths are the database's, never copied.
        val ids = listOf("local:/storage/emulated/0/Music/a.flac", "video7", "video3")
        val back = KeptQuickPicks.decode(KeptQuickPicks.encode(kept(yt = null, local = ids, source = QuickPicksSource.LIBRARY)))
        assertEquals(ids, back!!.localIds)
        assertNull(back.yt)
        assertEquals(0, back.shownSource)
    }

    @Test
    fun `a row is shown again only under the source and the account it was built for, and only with songs`() {
        val saved = kept(account = 42)
        assertTrue(KeptQuickPicks.usable(saved, QuickPicksSource.YOUTUBE, account = 42))
        assertFalse("another source", KeptQuickPicks.usable(saved, QuickPicksSource.LIBRARY, account = 42))
        assertFalse("signed out since", KeptQuickPicks.usable(saved, QuickPicksSource.YOUTUBE, account = 0))
        assertFalse("another account", KeptQuickPicks.usable(saved, QuickPicksSource.YOUTUBE, account = 7))
        assertFalse("the row turned off", KeptQuickPicks.usable(kept(source = QuickPicksSource.OFF), QuickPicksSource.OFF, account = 0))
        // The library's own row comes from the phone in a moment, drawn afresh each load: nothing stands in for it.
        assertFalse("the library's own source", KeptQuickPicks.usable(kept(yt = null, local = listOf("a"), source = QuickPicksSource.LIBRARY), QuickPicksSource.LIBRARY, account = 0))
        // The engine's row and Try both's wait on a build or on YouTube, as YouTube's own does.
        assertTrue(KeptQuickPicks.usable(kept(yt = null, local = listOf("a"), source = QuickPicksSource.ENGINE), QuickPicksSource.ENGINE, account = 0))
        assertTrue(KeptQuickPicks.usable(kept(source = QuickPicksSource.COMPARE), QuickPicksSource.COMPARE, account = 0))
        assertFalse("nothing in it", KeptQuickPicks.usable(kept(yt = emptyList()), QuickPicksSource.YOUTUBE, account = 0))
        assertFalse("no file", KeptQuickPicks.usable(null, QuickPicksSource.YOUTUBE, account = 0))
    }

    @Test
    fun `the account is a number made from the sign-in, never the address itself`() {
        assertEquals(0, KeptQuickPicks.accountOf(cookie = "", dataSyncId = "", email = ""))
        // A cookie without the sign-in's part is a visitor's: signed out.
        assertEquals(0, KeptQuickPicks.accountOf(cookie = "YSC=abc; VISITOR_INFO1_LIVE=xyz", dataSyncId = "", email = ""))
        val one = KeptQuickPicks.accountOf(cookie = "SAPISID=a/b; HSID=c", dataSyncId = "117||", email = "someone@example.com")
        val two = KeptQuickPicks.accountOf(cookie = "SAPISID=a/b; HSID=c", dataSyncId = "118||", email = "someone@example.com")
        assertTrue(one != 0 && two != 0 && one != two)
        assertEquals(one, KeptQuickPicks.accountOf(cookie = "SAPISID=new; HSID=d", dataSyncId = "117||", email = "someone@example.com"))
        val text = KeptQuickPicks.encode(kept(account = one))
        assertFalse(text.contains("someone@example.com"))
        assertFalse(text.contains("117||"))
    }

    @Test
    fun `a damaged file or one of another version is no row, never a crash`() {
        assertNull(KeptQuickPicks.decode(""))
        assertNull(KeptQuickPicks.decode("{"))
        assertNull(KeptQuickPicks.decode("[]"))
        assertNull(KeptQuickPicks.decode("""{"v":1,"source":"YOUTUBE"}"""))
        val text = KeptQuickPicks.encode(kept())
        assertNull(KeptQuickPicks.decode(text.replace("\"v\":${KeptQuickPicks.VERSION}", "\"v\":${KeptQuickPicks.VERSION + 1}")))
        assertNull(KeptQuickPicks.decode(text.take(text.length / 2)))
    }

    @Test
    fun `written whole or not at all, and cleared when the row settles empty`() {
        val dir = folder.newFolder()
        assertNull(KeptQuickPicks.read(dir))
        KeptQuickPicks.write(dir, kept())
        assertEquals(youtubeRow.map { it.id }, KeptQuickPicks.read(dir)!!.yt!!.map { it.id })
        // A write cut short leaves its temporary file, never a half file under the real name.
        File(dir, KeptQuickPicks.FILE + ".tmp").writeText("{\"v\":1,")
        assertEquals(youtubeRow.map { it.id }, KeptQuickPicks.read(dir)!!.yt!!.map { it.id })
        KeptQuickPicks.write(dir, kept(yt = youtubeRow.take(3)))
        assertEquals(3, KeptQuickPicks.read(dir)!!.yt!!.size)
        KeptQuickPicks.clear(dir)
        assertNull(KeptQuickPicks.read(dir))
    }

    private val moods = listOf(
        HomePage.Chip("Podcasts", BrowseEndpoint("FEmusic_home", params = "ggMPOg1uX1BmNzc2V2p0YXJ5"), BrowseEndpoint("FEmusic_home")),
        HomePage.Chip("Energize", BrowseEndpoint("FEmusic_home", params = "ggMPOg1uX1JOQWZFeDByc2Jm"), null),
        HomePage.Chip("Relax", null, null),
    )

    @Test
    fun `the feed's mood chips come back the same, with what a tap asks for`() {
        val back = KeptQuickPicks.decodeChips(KeptQuickPicks.encodeChips(KeptQuickPicks.Chips(account = 42, language = "en GB", chips = moods)))
        assertEquals(moods, back!!.chips)
        assertTrue(KeptQuickPicks.chipsUsable(back, account = 42, language = "en GB"))
        // Another account, another language or country (the chips' words and what they ask for are the feed's): not these.
        assertFalse(KeptQuickPicks.chipsUsable(back, account = 0, language = "en GB"))
        assertFalse(KeptQuickPicks.chipsUsable(back, account = 42, language = "fr FR"))
        assertFalse(KeptQuickPicks.chipsUsable(back.copy(chips = emptyList()), account = 42, language = "en GB"))
        assertNull(KeptQuickPicks.decodeChips("{\"v\":1}"))
        assertNull(KeptQuickPicks.decodeChips("chips"))
    }

    @Test
    fun `the chips are written whole beside the row, and read back`() {
        val dir = folder.newFolder()
        assertNull(KeptQuickPicks.readChips(dir))
        KeptQuickPicks.writeChips(dir, KeptQuickPicks.Chips(account = 0, language = "en GB", chips = moods))
        assertEquals(moods, KeptQuickPicks.readChips(dir)!!.chips)
        KeptQuickPicks.clearChips(dir)
        assertNull(KeptQuickPicks.readChips(dir))
    }

    @Test
    fun `the grid takes a row at once when nothing is on screen or the cards are the same`() {
        val a = listOf("a", "b", "c")
        assertTrue(KeptQuickPicks.swapsNow(shown = null, next = a, held = true))
        assertTrue(KeptQuickPicks.swapsNow(shown = a, next = listOf("a", "b", "c"), held = true))
        // The skeleton again (another source chosen in Settings): nothing to keep in place.
        assertTrue(KeptQuickPicks.swapsNow(shown = a, next = null, held = true))
    }

    @Test
    fun `a different row waits while a finger is on Home or a list moves`() {
        val a = listOf("a", "b", "c")
        assertFalse(KeptQuickPicks.swapsNow(shown = a, next = listOf("c", "b", "a"), held = true))
        assertFalse(KeptQuickPicks.swapsNow(shown = a, next = emptyList(), held = true))
        assertTrue(KeptQuickPicks.swapsNow(shown = a, next = listOf("c", "b", "a"), held = false))
    }

    @Test
    fun `a pull's circle turns while its load runs and until the row it brought is on screen`() {
        // 8 Dec 2026, his "the spinner spins, goes away and then 5s later the new things appear".
        val kept = listOf("a", "b", "c")
        val pulled = listOf("d", "e", "f")
        // Loading: the circle turns, whatever the grid shows.
        assertTrue(KeptQuickPicks.circleTurns(loading = true, pulled = true, shown = kept, next = kept))
        assertTrue(KeptQuickPicks.circleTurns(loading = true, pulled = false, shown = kept, next = kept))
        // The pulled row is in but still waits for the finger to leave Home: the circle goes on turning.
        assertTrue(KeptQuickPicks.circleTurns(loading = false, pulled = true, shown = kept, next = pulled))
        // The pulled row on screen: it stops.
        assertFalse(KeptQuickPicks.circleTurns(loading = false, pulled = true, shown = pulled, next = pulled))
        assertFalse(KeptQuickPicks.circleTurns(loading = false, pulled = true, shown = null, next = null))
        // Nobody pulled: a row waiting for the finger after a start or a rebuild shows no circle, which would claim
        // work nobody asked for.
        assertFalse(KeptQuickPicks.circleTurns(loading = false, pulled = false, shown = kept, next = pulled))
    }
}

/** Where the screen and the view model hold to it, read from their sources as written. */
class KeptQuickPicksScreenTest {
    private fun code(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//").trim() }

    private val screen = code("ui/screens/HomeScreen.kt")
    private val model = code("viewmodels/HomeViewModel.kt")

    @Test
    fun `the skeleton is drawn only when there is no row to show, and not while the kept one is read`() {
        assertTrue(screen.contains("} else if (if (Unreleased.KEPT_QUICK_PICKS) fill == null else quickPicksLoading && ytPicks == null) {"))
        assertTrue(screen.contains("if (Unreleased.KEPT_QUICK_PICKS && !keptQuickPicksRead) item(key = \"quick_picks_loading\", contentType = \"quick_picks_reading\") {"))
        // Until this load's row is ready, the kept one fills the grid.
        assertTrue(screen.contains("else keptQuickPicks?.let { QuickPicksFill(it.yt, it.local, it.shownSource, it.engineFallback, kept = true) }"))
        assertTrue(screen.contains("settledFill != null -> settledFill\nelse -> keptFill"))
    }

    @Test
    fun `a different row waits for no finger on Home and no list moving`() {
        assertTrue(screen.contains("val fill = if (!Unreleased.KEPT_QUICK_PICKS || KeptQuickPicks.swapsNow(heldFill?.ids, liveFill?.ids, held = true)) liveFill else heldFill"))
        assertTrue(screen.contains("snapshotFlow { fingerOnHome || lazylistState.isScrollInProgress || quickPicksLazyGridState.isScrollInProgress }.first { !it }"))
        assertTrue(screen.contains("modifier = if (Unreleased.KEPT_QUICK_PICKS) Modifier.fingerOn { fingerOnHome = it } else Modifier,"))
        // And the row goes back to its first column only when its cards change, not when the new row confirms the kept one.
        assertTrue(screen.contains("if (Unreleased.KEPT_QUICK_PICKS) LaunchedEffect(fill?.ids) { if (fill != null) quickPicksLazyGridState.scrollToItem(0) }"))
    }

    @Test
    fun `the mood chips are on screen from the first frame, the last feed's until this one's, so the row never drops`() {
        // 4 Dec 2026: the feed's chips came in above Quick picks a second after the kept row and pushed it down 132 px.
        assertTrue(screen.contains("chips = (homePage?.chips ?: if (Unreleased.KEPT_QUICK_PICKS) keptChips else null)?.mapNotNull { it to it.title } ?: emptyList(),"))
        // Kept as the feed lands, read back with the kept row.
        assertTrue(model.contains("if (Unreleased.KEPT_QUICK_PICKS) keepChips(merged.chips)"))
        assertTrue(model.contains("keptChips.value = KeptQuickPicks.readChips(context.filesDir)?.takeIf { KeptQuickPicks.chipsUsable(it, accountNow(), languageNow()) }?.chips"))
    }

    @Test
    fun `an engine with nothing, YouTube's shelf standing in, leaves the kept row up until the feed is in`() {
        // A new install's engine has no listening to build from and stands YouTube's shelf in; the row used to settle
        // empty before the feed came, and the kept row gave way to the empty text for a second before the songs.
        assertTrue(model.contains("val waitsOnFeed = Unreleased.KEPT_QUICK_PICKS && ytShelfWanted() && quickPicks.value.isNullOrEmpty()"))
        assertTrue(model.contains("if (source != QuickPicksSource.YOUTUBE && !waitsOnFeed) quickPicksLoading.value = false"))
    }

    @Test
    fun `a kept row of the engine's or Try both's is shown but never recorded as a build, and only a settled row is kept`() {
        val shown = model.substringAfter("fun quickPicksShown(").substringBefore("shownBuildIds = ids")
        assertTrue(shown.contains("if (Unreleased.KEPT_QUICK_PICKS && !kept) keepShown(source, ids, ytSongs)"))
        assertTrue(shown.contains("if (kept && (source == 2 || source == 3)) return"))
        // The screen tells it only of a row on screen, never of the skeleton.
        assertTrue(screen.contains("LaunchedEffect(fill) { if (fill != null) viewModel.quickPicksShown(fill.shownSource, shownPicks, kept = fill.kept, ytSongs = fill.yt) }"))
    }

    @Test
    fun `the kept row stays for the whole visit and lets go only for a row the listener asked for`() {
        // His pick of 4 Dec 2026: nothing moves during a visit; the new row waits for the next start or a pull.
        val model = code("viewmodels/HomeViewModel.kt")
        val screen = code("ui/screens/HomeScreen.kt")
        // Held once the kept row is on screen, and never held again in a visit once let go.
        assertTrue(model.contains("if (kept) holdKeptRow()"))
        assertTrue(model.contains("if (Unreleased.KEPT_QUICK_PICKS && !keptRowLetGo) keptRowHeld.value = true"))
        // A forced load (a pull, a chip, a setting) and a song excluded let it go; an automatic rebuild does not.
        assertTrue(model.contains("fun refresh(force: Boolean = false, localOnly: Boolean = false) {\nif (force) letKeptRowGo()"))
        assertTrue(model.contains("tidyRows()\nletKeptRowGo()\nrefresh()"))
        assertTrue(model.contains("{ lastEngineBuildAt = 0L; refresh(localOnly = quickPicksSource() == QuickPicksSource.ENGINE) }"))
        // It goes once that load's row has settled, so the new row comes in one step (HomePullTest has where).
        assertTrue(model.contains("if (keptRowGoesThisPass) letKeptRowGoNow()"))
        // While held, the screen shows the kept row, and the row the load settled is kept for the next start.
        assertTrue(screen.contains("keptRowHeld && keptFill != null -> keptFill\nsettledFill != null -> settledFill"))
        assertTrue(screen.contains("viewModel.keepForNextStart(settled.shownSource, settled.ids, settled.yt)"))
        assertTrue(model.contains("if (Unreleased.KEPT_QUICK_PICKS) keepShown(shownSource, ids, ytSongs)"))
    }
}

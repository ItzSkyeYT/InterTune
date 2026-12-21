/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A page under its big cover (Unreleased.COVER_PAGES, #289) fades into the player's own background while one of its
 * songs plays, so that the player opens over the same picture: it has to be drawn with the player's numbers. Read from
 * both sources, as LyricsVideoShadeTest reads the player's for the lyrics video.
 */
class CoverPageTest {

    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `the page's playing background is drawn with the player's own numbers`() {
        val player = source("ui/player/Player.kt")
        val page = source("ui/screens/CoverPage.kt")
        for (line in listOf(
            "val glassT = if (liquidGlass) glassIntensity.coerceIn(0f, 1f) else 0f",
            "val stockOverlayAlpha = if (useDarkTheme) 0.4f else 0.55f",
            "lerp(stockOverlayAlpha, 0f, glassT)",
            "val artworkAlpha = lerp(1f, 0.5f, glassT)",
            "val gradientAlpha = lerp(0.8f, 0.4f, glassT)",
            "val blurRadius = lerp(if (useDarkTheme) 150f else 100f, 100f, glassT).dp",
            "val sigma = with(LocalDensity.current) { blurRadius.toPx() } * 0.57735f + 0.5f",
            "rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)",
            "rememberPreference(PlayerLiquidGlassKey, defaultValue = false)",
            ".background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))",
            "tap = playerConnection.service.levelTap,",
        )) {
            assertTrue("Player.kt no longer has: $line", player.contains(line))
            assertTrue("CoverPage.kt no longer draws as the player does: $line", page.contains(line))
        }
    }

    @Test
    fun `the page decides the background as the player does`() {
        val player = source("ui/player/Player.kt")
        val page = source("ui/screens/CoverPage.kt")
        for (line in listOf(
            "if (playerBackground == PlayerBackgroundStyle.LIVING && !Unreleased.LIVING_BACKGROUND) DEFAULT_PLAYER_BACKGROUND",
            "else BatteryUse.playerBackground(playerBackground, LocalBatteryMode.current, DEFAULT_PLAYER_BACKGROUND)",
            "val effectivePlayerBackground = if (chosenPlayerBackground == PlayerBackgroundStyle.BLUR && LocalConfiguration.current.smallestScreenWidthDp >= 600) {",
        )) assertTrue("Player.kt changed how it picks its background, and drawnPlayerBackground follows it: $line", player.contains(line))
        assertTrue(page.contains("val chosen = if (stored == PlayerBackgroundStyle.LIVING && !Unreleased.LIVING_BACKGROUND) DEFAULT_PLAYER_BACKGROUND"))
        assertTrue(page.contains("else BatteryUse.playerBackground(stored, mode, DEFAULT_PLAYER_BACKGROUND)"))
        assertTrue(page.contains("return if (chosen == PlayerBackgroundStyle.BLUR && smallestScreenWidthDp >= 600) PlayerBackgroundStyle.GRADIENT else chosen"))
    }

    @Test
    fun `the theme and the background need Dynamic theme, the background a player background of the cover`() {
        val page = source("ui/screens/CoverPage.kt")
        assertTrue(page.contains("if (!dynamic || cover == null) {"))
        assertTrue(page.contains("return style.takeIf { dynamic && it != PlayerBackgroundStyle.FOLLOW_THEME }"))
        // Colours remembered from an earlier visit only while Dynamic theme is on.
        assertTrue(page.contains("mutableStateOf(cover?.takeIf { dynamic }?.let { CoverColoursMemory.app[it] } ?: CoverColours.NONE)"))
    }

    /** The code of every source file, by its path under outertune/, without its comments. */
    private val sources: Map<String, String> by lazy {
        val root = File("src/main/java/com/dd3boh/outertune")
        root.walkTopDown().filter { it.extension == "kt" }.associate { file ->
            file.relativeTo(root).path to file.readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
                .lines().joinToString("\n") { it.substringBefore("//") }
        }
    }

    @Test
    fun `hearts on the pages under a big cover have the colour of the icons beside them, and only there`() {
        // #289: "make the heart icon monochrome like the other two". The rows' hearts (Icon.Favorite), and the page's
        // own heart button on an album and on a YouTube Music playlist.
        assertTrue(source("ui/component/items/Items.kt").contains(
            "tint = if (LocalPlainHearts.current) LocalContentColor.current else MaterialTheme.colorScheme.error,"
        ))
        assertTrue(source("ui/screens/AlbumScreen.kt").contains(
            "tint = if (albumWithSongsLocal.album.bookmarkedAt != null && !LocalPlainHearts.current) MaterialTheme.colorScheme.error else LocalContentColor.current"
        ))
        assertTrue(source("ui/screens/playlist/OnlinePlaylistScreen.kt").contains(
            "tint = if (dbPlaylist?.playlist?.bookmarkedAt != null && !LocalPlainHearts.current) MaterialTheme.colorScheme.error else LocalContentColor.current"
        ))
        // Provided by the five pages (a shared playlist's too), always from the flag: without it every heart is red, as before. LocalPlaylistScreen
        // and OnlinePlaylistScreen are in CoverPageTheme with the flag off too, so the hearts must not ride on that.
        val provides = Regex("""LocalPlainHearts\s+provides\s+([^)\s]+)""")
        val providers = sources.flatMap { (path, code) -> provides.findAll(code).map { path to it.groupValues[1] } }
        assertEquals(
            setOf(
                "ui/screens/AlbumScreen.kt", "ui/screens/playlist/LocalPlaylistScreen.kt",
                "ui/screens/playlist/OnlinePlaylistScreen.kt", "ui/screens/playlist/AutoPlaylistScreen.kt",
                "ui/screens/playlist/SharedPlaylistScreen.kt",
            ),
            providers.map { it.first }.toSet(),
        )
        for ((path, value) in providers) assertEquals("$path provides LocalPlainHearts from something else", "Unreleased.COVER_PAGES", value)
        // No other way in: false by default.
        assertTrue(source("ui/component/items/Items.kt").contains("val LocalPlainHearts = staticCompositionLocalOf { false }"))
    }

    @Test
    fun `Liked songs, Downloaded and the favourite artists' list get the big header under the flag, and the old one without`() {
        val page = source("ui/screens/playlist/AutoPlaylistScreen.kt")
        assertTrue(page.contains("val header = if (Unreleased.COVER_PAGES) bigHeader else oldHeader"))
        assertTrue(page.contains("BigCoverHeader("))
        // No cover: the app's own colours, and the player's background only (no soft gradient without a cover's colours).
        assertTrue(page.contains("CoverPageTheme(null) {"))
        assertTrue(page.contains("backdrop, CoverColours.NONE, { lazyListState.headerScrolled() }, mediaMetadata?.takeIf { playingHere },"))
        assertTrue(page.contains("val backdrop = if (Unreleased.COVER_PAGES) rememberCoverPageBackdrop() else null"))
        // Play and Shuffle are the same buttons under either header, with Smart Shuffle's list for Liked songs.
        assertTrue(page.contains("buttons = { if (songs.isNotEmpty()) listButtons() },"))
        assertEquals(2, Regex("""listButtons\(\)""").findAll(page).count())
        val buttons = page.substringAfter("val listButtons: @Composable RowScope.() -> Unit = {").substringBefore("val oldHeader = @Composable {")
        assertEquals(2, Regex("""smartList = smartList,""").findAll(buttons).count())
        // The count says itself once, on the big header's line, as on the other playlists' pages.
        assertTrue(page.contains("if (!Unreleased.COVER_PAGES) stickyHeader("))
    }

    @Test
    fun `an album's songs are listed by AlbumNumbers under the flag, each heading an item keyed by its disc`() {
        val page = source("ui/screens/AlbumScreen.kt")
        assertTrue(page.contains("is AlbumNumbers.Row.Disc -> item(key = \"disc-\${row.disc}\", contentType = \"disc heading\") {"))
        // The link's song is scrolled to by its row, the headings above it counted.
        assertTrue(page.contains("val item = if (Unreleased.COVER_PAGES) rows.indexOfFirst { it is AlbumNumbers.Row.Song && it.index == index } else index"))
        // The rows are worked out only with the flag on.
        assertTrue(page.contains("if (!Unreleased.COVER_PAGES) emptyList<AlbumNumbers.Row>()"))
    }

    @Test
    fun `an album's songs are one thin line each with the length at the end, under the flag only`() {
        // His pick of 20 Dec 2026 (2B, Apple Music's way): the length at the end of the row, the download mark beside it,
        // a line under the title only for artists who aren't the album's.
        assertTrue(source("ui/screens/AlbumScreen.kt").contains("lengthAtEnd = Unreleased.COVER_PAGES,"))
        val rowsAsking = sources.filterValues { Regex("""\blengthAtEnd = """).containsMatchIn(it) }.keys
        assertEquals(setOf("ui/screens/AlbumScreen.kt"), rowsAsking)
        val row = source("ui/component/items/SongItems.kt")
        assertTrue(row.contains("lengthAtEnd: Boolean = false,"))
        assertTrue(row.contains("subtitle = if (lengthAtEnd) {\n                song.artists.joinToString { it.name }.takeIf { showArtists }\n            } else joinByBullet("))
        assertTrue(row.contains("if (showDownloadIcon && !song.song.isLocal && !lengthAtEnd) {"))
        assertTrue(row.contains("minHeight = if (lengthAtEnd) ThinListItemHeight else null,"))
        // Every other list keeps its rows as they are, 64 dp and fixed.
        assertTrue(source("ui/component/items/Items.kt").contains(
            "internal fun Modifier.listItemHeight(min: Dp?): Modifier = if (min == null) height(ListItemHeight) else heightIn(min = min)"
        ))
        assertTrue(source("constants/Dimensions.kt").contains("val ThinListItemHeight = 56.dp"))
        // The mark and the number fit the thin row, with the 6 dp round a row's picture.
        assertTrue(source("ui/screens/CoverPage.kt").contains("private val TrackNumberHeight = ThinListItemHeight - 12.dp"))
    }

    @Test
    fun `the player's background is there at once on a page opened while one of its songs plays`() {
        // Ti-Die, 16 Dec 2026: it faded in over a second after the page opened, the page's songs coming a moment after
        // its first frame. Until the page knows them, and on its first answer then, it is drawn as it is.
        val page = source("ui/screens/CoverPage.kt")
        assertFalse(page.contains("animateFloatAsState"))
        assertTrue(page.contains("val fade = remember { Animatable(shown) }"))
        assertTrue(page.contains("if (settled) {\n            fade.animateTo(shown, tween(PLAYING_FADE_MS))\n        } else {\n            fade.snapTo(shown)\n            settled = known\n        }"))
        // Each page says when it knows its songs; an album knows its own songs from the first frame by their album.
        assertTrue(source("ui/screens/AlbumScreen.kt").contains("known = albumWithSongs != null)"))
        assertTrue(source("ui/screens/AlbumScreen.kt").contains("playing.album?.id == viewModel.albumId || albumWithSongs?.songs?.any { it.id == playing.id } == true"))
        assertTrue(source("ui/screens/playlist/LocalPlaylistScreen.kt").contains("known = playlistWithSongs.first != null,"))
        assertTrue(source("ui/screens/playlist/OnlinePlaylistScreen.kt").contains("known = playlist != null,"))
        assertTrue(source("ui/screens/playlist/AutoPlaylistScreen.kt").contains("known = songs.isNotEmpty(),"))
        // The Gradient's colours are remembered for the app's run too, so they are there with it.
        assertTrue(page.contains("var colors by remember(song.id) { mutableStateOf(cover?.let { CoverColoursMemory.playing[it] }?.gradient.orEmpty()) }"))
    }

    @Test
    fun `the soft wash fades in only when its colours are read as the page opens`() {
        // His yes of 20 Dec 2026: not on every open. Remembered colours (CoverColoursMemory) are there with the cover.
        val page = source("ui/screens/CoverPage.kt")
        assertTrue(page.contains("val shown = remember { Animatable(if (fadeIn) 0f else 1f) }"))
        assertTrue(page.contains("SoftGradient(colours.gradient, colours.readNow, scrolled)"))
        assertTrue(page.contains("colours = read.copy(readNow = colours.gradient.isEmpty())"))
        // What is remembered is the colours alone, never marked as read now.
        assertTrue(page.contains("CoverColoursMemory.app[cover] = read\n"))
        assertEquals(false, CoverColours(null, emptyList()).readNow)
    }
}

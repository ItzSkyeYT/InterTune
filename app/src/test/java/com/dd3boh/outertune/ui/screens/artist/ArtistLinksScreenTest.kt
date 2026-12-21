/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.artist

import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.artistlinks.ArtistChannels
import com.dd3boh.outertune.artistlinks.MusicBrainz
import com.dd3boh.outertune.viewmodels.ArtistLinksState.Why
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * Socials and support on an artist's page and on its own screen (Unreleased.ARTIST_LINKS): where the row stands, who asks
 * MusicBrainz, how a link opens and what the texts are. Reads the source, as the others here do.
 */
class ArtistLinksScreenTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")
    private fun source(path: String) = File(sources, path).readText()

    /** The code alone, without the comments, which name what is not there. */
    private fun code(path: String) = source(path).replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("// ") }

    @Test
    fun `the row stands under About, or right under Shuffle and Radio, and before the songs either way`() {
        val page = code("ui/screens/artist/ArtistScreen.kt")
        val head = page.indexOf("artistHead()\n")
        val alone = page.indexOf("if (linksRow != null && (showLocal || !hasAbout(artistPage))) {\n                    item(key = \"links\") { linksRow() }")
        val library = page.indexOf("if (librarySongs.isNotEmpty()) {")
        val about = page.indexOf("below = linksRow,")
        val sections = page.indexOf("artistPage?.sections?.fastForEachIndexed")
        assertTrue("$head $alone $library $about $sections", head in 1 until alone && alone < library && library < about && about < sections)
        // Once on the page, never twice: where About is drawn, the row alone is not.
        assertTrue("if (!showLocal && artistPage != null && hasAbout(artistPage)) {" in page)
        val drawn = code("ui/screens/artist/ArtistAbout.kt")
        assertTrue("under More", drawn.indexOf("R.string.artist_about_more") < drawn.indexOf("below()"))
    }

    @Test
    fun `an artist of files is not promised anything to follow`() {
        assertTrue("canBeAsked = ArtistChannels.of(viewModel.artistId, channel).all.isNotEmpty()," in code("ui/screens/artist/ArtistScreen.kt"))
        assertTrue("if (canBeAsked) R.string.artist_links_line else R.string.artist_links_search_bandcamp" in code("ui/screens/artist/ArtistLinksScreen.kt"))
        // An id made up for a file's artist, an upload's, and a channel's.
        assertTrue(ArtistChannels.of("LAxmUheihq", null).all.isEmpty())
        assertTrue(ArtistChannels.of("FEmusic_library_privately_owned_artist_detailb_1", null).all.isEmpty())
        assertEquals(1, ArtistChannels.of("UC5voZL17OfUOvy8EcCGHZog", "UC5voZL17OfUOvy8EcCGHZog").all.size)
    }

    @Test
    fun `only the screen asks MusicBrainz, never the artist's page or anything else`() {
        val askers = sources.walkTopDown().filter { it.extension == "kt" && it.parentFile.name != "artistlinks" }
            .filter { Regex("""\b(ArtistLinksSource|MusicBrainz\(|linksOf\()""").containsMatchIn(code(it.relativeTo(sources).path)) }
            .map { it.relativeTo(sources).path }.toSet()
        assertEquals(setOf("viewmodels/ArtistLinksViewModel.kt"), askers)
        for (page in listOf("ui/screens/artist/ArtistScreen.kt", "viewmodels/ArtistViewModel.kt", "ui/screens/artist/ArtistAbout.kt")) {
            assertFalse(page, "MusicBrainz" in code(page) || "ArtistLinksViewModel" in code(page))
        }
        // Asked as it opens, and when Retry or the connection coming back ask.
        val model = code("viewmodels/ArtistLinksViewModel.kt")
        assertTrue(Regex("""init \{\s+ask\(\)\s+}""").containsMatchIn(model))
    }

    @Test
    fun `every link opens outside the app, and a phone that can't open one doesn't crash`() {
        val screen = code("ui/screens/artist/ArtistLinksScreen.kt")
        assertEquals(1, Regex("""openUri\(""").findAll(screen).count())
        assertTrue("val open: (String) -> Unit = { address -> runCatching { uriHandler.openUri(address) } }" in screen)
    }

    @Test
    fun `no connection, a busy MusicBrainz and a silent one are each said for what they are, with Retry`() {
        assertEquals(Why.OFFLINE, Why.of(MusicBrainz.Busy(), online = false))
        assertEquals(Why.BUSY, Why.of(MusicBrainz.Busy(), online = true))
        assertEquals(Why.SILENT, Why.of(IOException("timeout"), online = true))
        val screen = code("ui/screens/artist/ArtistLinksScreen.kt")
        for ((why, words) in listOf("OFFLINE" to "error_no_internet", "BUSY" to "artist_links_busy", "SILENT" to "artist_links_no_answer")) {
            assertTrue(why, "ArtistLinksState.Why.$why -> R.string.$words" in screen)
        }
        assertTrue("onRetry = viewModel::ask," in screen && "onRetry = onRetry," in screen)
    }

    @Test
    fun `what comes and goes fades where it stands, and nothing slides over anything`() {
        val screen = code("ui/screens/artist/ArtistLinksScreen.kt")
        assertEquals("one way for every piece", 1, Regex("""animateItem\(""").findAll(screen).count())
        assertTrue("Modifier.animateItem(fadeInSpec = tween(FADE_IN_MS, delayMillis = FADE_OUT_MS), placementSpec = null, fadeOutSpec = tween(FADE_OUT_MS))" in screen)
    }

    @Test
    fun `their picture is the one their page already loaded, so that it's there offline`() {
        assertTrue("model = artistPagePicture(thumbnail)," in code("ui/screens/artist/ArtistScreen.kt"))
        val screen = code("ui/screens/artist/ArtistLinksScreen.kt")
        assertTrue("thumbnail = picture?.let(::artistPagePicture)," in screen && "pixels = null," in screen)
    }

    @Test
    fun `the search on Bandcamp is for artists of that name`() {
        assertEquals("https://bandcamp.com/search?q=Sub%20Focus&item_type=b", bandcampSearch("Sub Focus"))
        assertEquals("https://bandcamp.com/search?q=AC%2FDC%20%26%20friends%3F&item_type=b", bandcampSearch("AC/DC & friends?"))
        assertEquals("https://bandcamp.com/search?q=%E7%B1%B3%E6%B4%A5%E7%8E%84%E5%B8%AB&item_type=b", bandcampSearch("米津玄師"))
    }

    @Test
    fun `the networks are five to a line, and fewer where a name in large text needs more than a fifth`() {
        // "SoundCloud", the longest of them, is 65.5dp wide in the usual size (measured on the emulator, 21 Dec 2026).
        assertEquals("a phone 360dp wide", 5, networksAcross(336.dp, 65.5.dp))
        assertEquals("a tablet's half", 5, networksAcross(600.dp, 65.5.dp))
        assertEquals("the smallest phones", 4, networksAcross(296.dp, 65.5.dp))
        assertEquals("text at 1.3", 3, networksAcross(336.dp, 85.2.dp))
        assertEquals("text at 2 on a small one", 2, networksAcross(296.dp, 128.dp))
        assertEquals("never none", 1, networksAcross(40.dp, 128.dp))
        assertEquals("a short name still has its round button", 5, networksAcross(336.dp, 10.dp))
    }

    @Test
    fun `the texts are there in English and French, held from translators, all of them used`() {
        fun texts(folder: String) = Regex("""<string name="(artist_links[a-z_]*)" translatable="false">(.*?)</string>""")
            .findAll(File("src/main/res/$folder/strings-ot.xml").readText()).associate { it.groupValues[1] to it.groupValues[2] }
        val english = texts("values")
        val french = texts("values-fr")
        assertEquals(19, english.size)
        assertEquals("open to translators, or without its French", english.keys, french.keys)
        // Every one of them held: none of the names is written another way.
        for (folder in listOf("values", "values-fr")) {
            assertEquals(19, Regex("""name="artist_links""").findAll(File("src/main/res/$folder/strings-ot.xml").readText()).count())
        }
        val screen = code("ui/screens/artist/ArtistLinksScreen.kt")
        for (name in english.keys) assertTrue("$name is used by nothing", Regex("""R\.string\.$name\b""").containsMatchIn(screen))
        for ((name, words) in english + french.mapKeys { it.key + " (fr)" }) {
            assertFalse("$name has a long dash", '—' in words || '–' in words)
            assertTrue("$name is long: $words", words.length <= 80)
        }
        // His words, of the picture he said yes to.
        assertEquals("The money goes to them. InterTune gets nothing.", english["artist_links_paid"])
        assertEquals("On Bandcamp, most of what you pay goes to the artist.", english["artist_links_paid_bandcamp"])
    }

    @Test
    fun `every place has a picture, and each mark is drawn like Material's icons, in 24 by 24`() {
        val marks = File("src/main/res/drawable").listFiles().orEmpty().filter { it.name.startsWith("brand_") }.map { it.name.removeSuffix(".xml") }.toSet()
        val used = Regex("""R\.drawable\.(brand_[a-z]+)""").findAll(source("ui/screens/artist/ArtistLinksScreen.kt")).map { it.groupValues[1] }.toSet()
        assertEquals(marks, used)
        for (mark in marks) {
            val drawing = File("src/main/res/drawable/$mark.xml").readText()
            assertTrue(mark, "android:viewportWidth=\"24\"" in drawing && "android:viewportHeight=\"24\"" in drawing && "android:width=\"24dp\"" in drawing)
        }
    }
}

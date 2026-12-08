/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.scanners

import com.dd3boh.outertune.utils.scanners.TagNames.Mark
import com.dd3boh.outertune.utils.scanners.TagNames.Rules
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * How a local file's artist and genre tags are read with Unreleased.TAGS_KEEP_AMPERSAND on (TagNames), on tags
 * as files carry them. Every scanner cut at "&" and "," before (ArtistCredit.fromTag): Simon & Garfunkel was two
 * artists and R&B the genres R and B.
 */
class TagNamesTest {

    private val default = Rules.DEFAULT

    /** One tag value, read as a file with a single ARTIST value is. */
    private fun artists(tag: String, rules: Rules = default) = TagNames.artists(listOf(tag), emptyList(), rules)

    private fun genres(tag: String) = TagNames.genres(listOf(tag))

    // ---- kept whole by default ----

    @Test
    fun `band names with an ampersand, a comma, a plus or a slash are one artist by default`() {
        for (name in listOf(
            "Simon & Garfunkel", "Earth, Wind & Fire", "Tyler, The Creator", "Crosby, Stills, Nash & Young",
            "Florence + the Machine", "AC/DC", "MAMAMOO+", "Little Feat", "Daft Punk",
        )) {
            assertEquals(name, listOf(name), artists(name))
        }
    }

    @Test
    fun `a genre is one genre whatever marks it holds but a semicolon`() {
        for (genre in listOf(
            "R&B", "Drum & Bass", "Rock & Roll", "Hip-Hop/Rap", "R&B/Soul", "Singer/Songwriter",
            "Folk, World, & Country", "Stage & Screen",
        )) {
            assertEquals(genre, listOf(genre), genres(genre))
        }
    }

    // ---- still cut ----

    @Test
    fun `a semicolon and feat or ft still cut by default`() {
        assertEquals(listOf("Calvin Harris", "Dua Lipa"), artists("Calvin Harris; Dua Lipa"))
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), artists("Daft Punk feat. Pharrell Williams"))
        assertEquals(listOf("Eminem", "Rihanna"), artists("Eminem ft. Rihanna"))
        assertEquals(listOf("Major Lazer", "MØ"), artists("Major Lazer featuring MØ"))
        assertEquals(listOf("Rihanna", "Drake"), artists("Rihanna FEAT. Drake"))
        assertEquals(listOf("Gorillaz", "De La Soul", "Gruff Rhys"), artists("Gorillaz feat. De La Soul; Gruff Rhys"))
        // With no space after the dot, as every reader cut it before.
        assertEquals(listOf("Eminem", "Rihanna"), artists("Eminem ft.Rihanna"))
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), artists("Daft Punk feat.Pharrell Williams"))
        assertEquals(listOf("Rock", "Pop"), genres("Rock; Pop"))
    }

    @Test
    fun `a feat in brackets takes its brackets with it`() {
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), artists("Daft Punk (feat. Pharrell Williams)"))
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), artists("Daft Punk [ft. Pharrell Williams]"))
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), artists("Daft Punk (featuring Pharrell Williams)"))
    }

    @Test
    fun `feat or ft without a dot is part of a name wherever it stands`() {
        assertEquals(listOf("Little Feat"), artists("Little Feat"))
        assertEquals(listOf("Daft Punk"), artists("Daft Punk"))
        assertEquals(listOf("Aftermath"), artists("Aftermath"))
        // Followed by more of the tag: the first reading of feat. cut "Little" off these.
        assertEquals(listOf("Little Feat & Friends"), artists("Little Feat & Friends"))
        assertEquals(listOf("Little Feat with Emmylou Harris"), artists("Little Feat with Emmylou Harris"))
        assertEquals(listOf("Little Feat", "Bonnie Raitt"), artists("Little Feat feat. Bonnie Raitt"))
        assertEquals(listOf("Juniel", "FT Island"), artists("Juniel feat. FT Island"))
        // Nor is a feat with no dot cut between two names: no reader cut it before either.
        assertEquals(listOf("Rihanna Feat Drake"), artists("Rihanna Feat Drake"))
    }

    // ---- clean-up ----

    @Test
    fun `names are trimmed, empty ones dropped and each kept once in any capitals`() {
        assertEquals(listOf("The Weeknd"), artists(" The Weeknd ; "))
        assertEquals(listOf("Beyoncé", "JAY-Z"), artists("Beyoncé; JAY-Z; beyoncé"))
        assertEquals(emptyList<String>(), artists(""))
        assertEquals(emptyList<String>(), TagNames.split(null, default))
        assertEquals(emptyList<String>(), TagNames.artists(emptyList(), emptyList(), default))
        assertEquals(emptyList<String>(), TagNames.genres(listOf(" ", "")))
    }

    // ---- a file's own list ----

    @Test
    fun `a file that lists its artists one by one is read as it is`() {
        assertEquals(listOf("Simon", "Garfunkel"), TagNames.artists(listOf("Simon", "Garfunkel"), emptyList(), default))
        val commas = Rules(Mark.entries.toSet())
        assertEquals(
            listOf("Earth, Wind & Fire", "The Emotions"),
            TagNames.artists(listOf("Earth, Wind & Fire", "The Emotions"), emptyList(), commas),
        )
    }

    @Test
    fun `Picard's ARTISTS list wins over its ARTIST`() {
        // Picard writes ARTIST as a credit and ARTISTS as the list: two artists, not the credit as a third.
        assertEquals(
            listOf("Calvin Harris", "Dua Lipa"),
            TagNames.artists(listOf("Calvin Harris & Dua Lipa"), listOf("Calvin Harris", "Dua Lipa"), default),
        )
        // An ARTISTS tag of one value, in a file with no ARTIST, is cut like any single value.
        assertEquals(listOf("Calvin Harris", "Dua Lipa"), TagNames.artists(emptyList(), listOf("Calvin Harris; Dua Lipa"), default))
    }

    @Test
    fun `an ARTISTS tag of one value gives way to the ARTIST credit`() {
        // Picard in ID3v2.3 joins the list with "/" in one value: read as a name it lost both artists.
        assertEquals(
            listOf("Daft Punk", "Pharrell Williams"),
            TagNames.artists(listOf("Daft Punk feat. Pharrell Williams"), listOf("Daft Punk/Pharrell Williams"), default),
        )
        // And never cut at "/": AC/DC stays one, in both tags.
        assertEquals(listOf("AC/DC"), TagNames.artists(listOf("AC/DC"), listOf("AC/DC"), default))
        assertEquals(listOf("AC/DC"), TagNames.artists(emptyList(), listOf("AC/DC"), default))
        // FFmpeg's text of an ARTISTS list of two is a list too; of one, it gives way as well.
        assertEquals(
            listOf("Simon & Garfunkel", "Art Garfunkel"),
            TagNames.artists(listOf("x"), listOf("Simon & Garfunkel;Art Garfunkel"), default, listed = false),
        )
        assertEquals(
            listOf("Daft Punk", "Pharrell Williams"),
            TagNames.artists(listOf("Daft Punk feat. Pharrell Williams"), listOf("Daft Punk/Pharrell Williams"), default, listed = false),
        )
    }

    @Test
    fun `a file's list of genres is read as it is`() {
        assertEquals(listOf("Electronic", "Funk / Soul"), TagNames.genres(listOf("Electronic", "Funk / Soul")))
    }

    @Test
    fun `FFmpeg's texts are each a whole tag and each cut`() {
        // FFmpeg writes a tag's values out in one text, "A;B": nothing there is a list of names.
        assertEquals(
            listOf("Calvin Harris", "Dua Lipa", "Simon & Garfunkel"),
            TagNames.artists(listOf("Calvin Harris;Dua Lipa", "Simon & Garfunkel"), emptyList(), default, listed = false),
        )
        assertEquals(listOf("Rock", "Pop", "R&B"), TagNames.genres(listOf("Rock;Pop", " R&B"), listed = false))
    }

    // ---- his choices ----

    /** &, comma, / and + ticked besides the defaults, with four names under Never split. */
    private val his = Rules(
        Mark.entries.toSet(),
        listOf("Earth, Wind & Fire", "Tyler, The Creator", "AC/DC", "Simon & Garfunkel"),
    )

    @Test
    fun `with every mark ticked a tag is cut at each, but never inside a name kept whole`() {
        assertEquals(listOf("Calvin Harris", "Dua Lipa"), artists("Calvin Harris & Dua Lipa", his))
        assertEquals(listOf("Kygo", "Selena Gomez"), artists("Kygo, Selena Gomez", his))
        assertEquals(listOf("Rihanna", "Drake"), artists("Rihanna/Drake", his))
        assertEquals(listOf("Rihanna", "Drake"), artists("Rihanna + Drake", his))
        assertEquals(listOf("Earth, Wind & Fire", "The Emotions"), artists("Earth, Wind & Fire, The Emotions", his))
        assertEquals(listOf("Tyler, The Creator", "Kali Uchis"), artists("Tyler, The Creator feat. Kali Uchis", his))
        // Not on the list: cut.
        assertEquals(listOf("Hall", "Oates"), artists("Hall & Oates", his))
    }

    @Test
    fun `a serial comma leaves no empty name and no lone ampersand`() {
        assertEquals(listOf("Hoax", "So What", "Dynamite MC"), artists("Hoax, So What, & Dynamite MC", his))
        // With the comma alone ticked, the "&" left at the start of the last name goes too.
        assertEquals(listOf("Hoax", "So What", "Dynamite MC"), artists("Hoax, So What, & Dynamite MC", Rules(setOf(Mark.COMMA))))
    }

    @Test
    fun `a name kept whole is found in any capitals and keeps the file's own spelling`() {
        assertEquals(listOf("earth, wind & fire"), artists("earth, wind & fire", his))
        assertEquals(listOf("AC/DC Tribute Band"), artists("AC/DC Tribute Band", his))
        // At word edges only: "Hall" kept whole does not keep "Hallelujah Choir & Band" whole.
        assertEquals(listOf("Hallelujah Choir", "Band"), artists("Hallelujah Choir & Band", Rules(setOf(Mark.AMPERSAND), listOf("Hall"))))
        assertEquals(listOf("Little Feat", "Bonnie Raitt"), artists("Little Feat feat. Bonnie Raitt", Rules(setOf(Mark.FEAT), listOf("Little Feat"))))
    }

    @Test
    fun `genres come out the same whatever is ticked`() {
        // The marks are the artists': the same text is cut as an artist tag and whole as a genre.
        assertEquals(listOf("Folk", "World", "Country"), artists("Folk, World, & Country", his))
        assertEquals(listOf("Rhythm", "Blues"), artists("Rhythm & Blues", his))
        for (genre in listOf("R&B", "Drum & Bass", "Hip-Hop/Rap", "Folk, World, & Country", "Rhythm & Blues", "Dance + Electronic")) {
            assertEquals(genre, listOf(genre), genres(genre))
        }
    }

    @Test
    fun `nothing ticked keeps a tag whole`() {
        assertEquals(listOf("Calvin Harris; Dua Lipa"), artists("Calvin Harris; Dua Lipa", Rules(emptySet())))
    }

    // ---- linking at a rescan ----

    @Test
    fun `a name is linked to the stored one of the very same name only`() {
        assertEquals("Rock", TagNames.sameName("Rock", listOf("Hard Rock", "Rock & Roll", "Rock")) { it })
        assertNull(TagNames.sameName("Rock", listOf("Hard Rock")) { it })
        assertEquals("R&B", TagNames.sameName("r&b", listOf("R", "R&B/Soul", "R&B")) { it })
        assertNull(TagNames.sameName("Daryl Hall", listOf("Daryl Hall & John Oates")) { it })
        // The same spelling first, then any capitals.
        assertEquals("AC/DC", TagNames.sameName("AC/DC", listOf("Ac/Dc", "AC/DC")) { it })
    }

    // ---- the two settings ----

    @Test
    fun `the marks a stored text gives`() {
        assertEquals(setOf(Mark.SEMICOLON, Mark.FEAT), TagNames.marksFrom(null))
        assertEquals(emptySet<Mark>(), TagNames.marksFrom(""))
        assertEquals(setOf(Mark.SEMICOLON, Mark.FEAT), TagNames.marksFrom("; x feat"))
        assertEquals(Mark.entries.toSet(), TagNames.marksFrom("+ / , & feat ;"))
        assertEquals("; feat", TagNames.DEFAULT_MARKS)
        assertEquals("; feat & , / +", TagNames.marksToStore(Mark.entries.toSet()))
        for (marks in listOf(emptySet(), setOf(Mark.COMMA), Mark.entries.toSet())) {
            assertEquals(marks, TagNames.marksFrom(TagNames.marksToStore(marks)))
        }
    }

    @Test
    fun `the names a stored text gives, one a line`() {
        assertEquals(emptyList<String>(), TagNames.namesFrom(null))
        assertEquals(
            listOf("AC/DC", "Simon & Garfunkel"),
            TagNames.namesFrom("  AC/DC \n\nSimon & Garfunkel\nac/dc\n"),
        )
        assertEquals("AC/DC\nSimon & Garfunkel", TagNames.namesToStore(listOf(" AC/DC", "Simon & Garfunkel", "AC/DC", "")))
        assertEquals(Rules(setOf(Mark.COMMA), listOf("AC/DC")), TagNames.rulesFrom(",", "AC/DC"))
        assertEquals(Rules.DEFAULT, TagNames.rulesFrom(null, null))
    }

    // ---- the full rescan a save owes ----

    @Test
    fun `each save leaves a mark of its own`() {
        assertEquals(1_000L, TagNames.owedAfter(null, 1_000L))
        assertEquals(2_000L, TagNames.owedAfter(1_000L, 2_000L))
        // Two saves in the same millisecond, or a clock put back: never the same mark twice.
        assertEquals(1_001L, TagNames.owedAfter(1_000L, 1_000L))
        assertEquals(5_001L, TagNames.owedAfter(5_000L, 1_000L))
    }

    @Test
    fun `the rescan waits until the scanner is let go, or idle for a while`() = runBlocking {
        val state = MutableStateFlow(-1)
        withTimeout(5_000) { TagNames.awaitScannerFree(state, settleMs = 1_000) }
        // A scan under way, with the moment at 0 between two of its steps: still waiting.
        state.value = 2
        val waiting = async { TagNames.awaitScannerFree(state, settleMs = 1_000) }
        delay(200)
        state.value = 0
        yield()
        state.value = 3
        delay(200)
        assertFalse("it ran during a scan", waiting.isCompleted)
        // Left at 0 for good, as the YouTube Music lookup after the scan at launch can leave it.
        state.value = 0
        withTimeout(5_000) { waiting.await() }
    }
}

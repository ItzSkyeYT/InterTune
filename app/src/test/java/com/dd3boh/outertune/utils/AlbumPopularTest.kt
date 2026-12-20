/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.AlbumPopular.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dots of an album's page under its big cover (#289): the two most played songs, one when the second has under half
 * the first's plays, the heart and the library mark in their place, and YouTube Music's counts read as numbers.
 *
 * The counts are Random Access Memories' own page as YouTube Music wrote it on 27 Nov 2026, signed out, in English,
 * French, German and Japanese (experiments/features/album-page-289/probe_album.py; the saved answers are in
 * innertube's resources/album). The units are the ones the phone's number formats give for those languages.
 */
class AlbumPopularTest {

    private val english = mapOf("K" to 1_000L, "M" to 1_000_000L, "B" to 1_000_000_000L, "T" to 1_000_000_000_000L)
    private val french = mapOf("k" to 1_000L, "M" to 1_000_000L, "Md" to 1_000_000_000L, "Bn" to 1_000_000_000_000L)
    private val german = mapOf("Mio." to 1_000_000L, "Mrd." to 1_000_000_000L, "Bio." to 1_000_000_000_000L)
    private val japanese = mapOf("万" to 10_000L, "億" to 100_000_000L, "兆" to 1_000_000_000_000L)

    // The album's 13 songs, in its order.
    private val en = listOf("55M plays", "28M plays", "96M plays", "41M plays", "1.2B plays", "391M plays", "36M plays",
        "1.9B plays", "16M plays", "11M plays", "21M plays", "42M plays", "23M plays")
    private val millions = listOf(55L, 28, 96, 41, 1200, 391, 36, 1900, 16, 11, 21, 42, 23).map { it * 1_000_000 }

    @Test
    fun `YouTube Music's counts read as numbers, in each language`() {
        assertEquals(millions, PlayCounts.read(en, english, '.'))
        val fr = en.map { it.replace(".", ",").replace("B plays", " Md lectures").replace("M plays", " M lectures") }
        assertEquals("1,2 Md lectures", fr[4])
        assertEquals(millions, PlayCounts.read(fr, french, ','))
        val de = listOf("55 Mio. Wiedergaben", "1,2 Mrd. Wiedergaben", "391 Mio. Wiedergaben")
        assertEquals(listOf(55_000_000L, 1_200_000_000L, 391_000_000L), PlayCounts.read(de, german, ','))
        val ja = listOf("再生回数 5554万 回", "再生回数 12億 回", "再生回数 3.9億 回")
        assertEquals(listOf(55_540_000L, 1_200_000_000L, 390_000_000L), PlayCounts.read(ja, japanese, '.'))
    }

    @Test
    fun `a count without a unit is a plain number, and a row without one stays empty`() {
        assertEquals(listOf(950L, 12_000L, null, 1_234L), PlayCounts.read(listOf("950 plays", "12K plays", null, "1,234 plays"), english, '.'))
    }

    @Test
    fun `counts that cannot all be read alike give none, never a wrong order`() {
        // Thousands written with a unit the phone does not know beside millions it does: 431 thousand is not 431.
        val mixed = listOf("431 Tsd. Wiedergaben", "1,2 Mio. Wiedergaben", "980 Tsd. Wiedergaben")
        assertEquals(listOf(null, null, null), PlayCounts.read(mixed, german, ','))
        // The same unknown unit on every row is the same scale on every row, so the order holds.
        val same = listOf("431 Tsd. Wiedergaben", "980 Tsd. Wiedergaben", "12 Tsd. Wiedergaben")
        assertEquals(listOf(431L, 980L, 12L), PlayCounts.read(same, german, ','))
        assertEquals(listOf(null, null), PlayCounts.read(listOf("no count", null), english, '.'))
    }

    @Test
    fun `the two most played get a dot, the second only with half the first's plays`() {
        // Get Lucky 1.9B and Instant Crush 1.2B: two dots.
        assertEquals(setOf(7, 4), AlbumPopular.picks(millions))
        // 1.9B against 0.9B: under half, one dot.
        assertEquals(setOf(7), AlbumPopular.picks(millions.toMutableList().also { it[4] = 900_000_000 }))
        // Exactly half is not under half.
        assertEquals(setOf(0, 1), AlbumPopular.picks(listOf(10L, 5L, 1L)))
        // Ties keep the album's order.
        assertEquals(setOf(1, 2), AlbumPopular.picks(listOf(3L, 7L, 7L, 7L)))
    }

    @Test
    fun `no dot without plays, and none on a single`() {
        assertEquals(emptySet<Int>(), AlbumPopular.picks(listOf(null, null, null, null)))
        assertEquals(emptySet<Int>(), AlbumPopular.picks(listOf(0L, 0L, 0L)))
        assertEquals("one song played", setOf(2), AlbumPopular.picks(listOf(0L, null, 4L, 0L)))
        assertEquals("a single of two songs", emptySet<Int>(), AlbumPopular.picks(listOf(1_000L, 900L)))
    }

    @Test
    fun `one mark per row, the heart first, then the library, then the dot`() {
        assertEquals(Mark.HEART, AlbumPopular.mark(liked = true, inLibrary = true, isLocal = false, picked = true))
        assertEquals(Mark.LIBRARY, AlbumPopular.mark(liked = false, inLibrary = true, isLocal = false, picked = true))
        assertEquals(Mark.DOT, AlbumPopular.mark(liked = false, inLibrary = false, isLocal = false, picked = true))
        assertEquals(Mark.NONE, AlbumPopular.mark(liked = false, inLibrary = false, isLocal = false, picked = false))
        // Every file is in the library: on an album of files the dot shows through.
        assertEquals(Mark.DOT, AlbumPopular.mark(liked = false, inLibrary = true, isLocal = true, picked = true))
        assertEquals(Mark.HEART, AlbumPopular.mark(liked = true, inLibrary = true, isLocal = true, picked = false))
    }

    @Test
    fun `a song names its artists only when they are not the album's`() {
        val credit = AlbumPopular.albumCredit(listOf("Daft Punk"), emptyList())
        assertFalse(AlbumPopular.namesArtists(listOf("Daft Punk"), credit))
        assertFalse("case aside", AlbumPopular.namesArtists(listOf("daft punk "), credit))
        assertTrue(AlbumPopular.namesArtists(listOf("Daft Punk", "Julian Casablancas"), credit))
        assertTrue(AlbumPopular.namesArtists(listOf("Pharrell Williams"), credit))
        assertFalse("a song that names nobody", AlbumPopular.namesArtists(emptyList(), credit))
        // An album of files that names no artist goes by what most of its songs say.
        val files = AlbumPopular.albumCredit(emptyList(), listOf(listOf("Mira Tolland"), listOf("Mira Tolland"), listOf("Mira Tolland", "Ode")))
        assertEquals(setOf("mira tolland"), files)
        assertTrue(AlbumPopular.namesArtists(listOf("Mira Tolland", "Ode"), files))
    }

    @Test
    fun `on one line a song adds its artists only for someone neither the album's nor in its title`() {
        // His pick of 20 Dec 2026, Apple Music's way: a feat. stays in the title, a line under it only for a song by
        // someone else (a compilation's).
        val credit = AlbumPopular.albumCredit(listOf("Daft Punk"), emptyList())
        assertFalse(AlbumPopular.namesArtistsBesideTitle("Within", listOf("Daft Punk"), credit))
        assertFalse(AlbumPopular.namesArtistsBesideTitle("Instant Crush (feat. Julian Casablancas)", listOf("Daft Punk", "Julian Casablancas"), credit))
        assertFalse(
            "every name in the title, case aside",
            AlbumPopular.namesArtistsBesideTitle("Get Lucky (feat. PHARRELL WILLIAMS and Nile Rodgers)", listOf("Daft Punk", "Pharrell Williams", "Nile Rodgers"), credit),
        )
        assertTrue("one name the title leaves out", AlbumPopular.namesArtistsBesideTitle("Get Lucky (feat. Pharrell Williams)", listOf("Daft Punk", "Pharrell Williams", "Nile Rodgers"), credit))
        // Someone else's song, as a compilation has them.
        val various = AlbumPopular.albumCredit(listOf("Various Artists"), emptyList())
        assertTrue(AlbumPopular.namesArtistsBesideTitle("Hello", listOf("Adele"), various))
        // A name inside another word is not in the title.
        val files = AlbumPopular.albumCredit(listOf("Mira Tolland"), emptyList())
        assertTrue(AlbumPopular.namesArtistsBesideTitle("Episode", listOf("Mira Tolland", "Ode"), files))
        assertFalse(AlbumPopular.namesArtistsBesideTitle("Salt (feat. Ode)", listOf("Mira Tolland", "Ode"), files))
        assertFalse("a song that names nobody", AlbumPopular.namesArtistsBesideTitle("Salt", emptyList(), files))
        // Files often name two artists in one ("Mira Tolland & Ode"): each of them is looked for.
        assertFalse(AlbumPopular.namesArtistsBesideTitle("Salt (feat. Ode)", listOf("Mira Tolland & Ode"), files))
        assertFalse(AlbumPopular.namesArtistsBesideTitle("Salt (feat. Ode)", listOf("Mira Tolland feat. Ode"), files))
        assertTrue(AlbumPopular.namesArtistsBesideTitle("Salt", listOf("Mira Tolland & Ode"), files))
        // A duo on someone else's album keeps its line.
        assertTrue(AlbumPopular.namesArtistsBesideTitle("The Boxer", listOf("Simon & Garfunkel"), various))
    }

    @Test
    fun `counts go to the songs by their titles, as the two pages list other videos of the same songs`() {
        val rows = listOf("Give Life Back to Music" to 55L, "The Game of Love" to 28L, "Giorgio by Moroder" to 96L)
        assertEquals(listOf(55L, 28L, 96L), AlbumPopular.playsFor(rows.map { it.first }, rows))
        // A song missing from the stored list, and one stored in another order.
        assertEquals(listOf(96L, 55L), AlbumPopular.playsFor(listOf("Giorgio by Moroder", "give life back to music"), rows))
        assertEquals(listOf(null, 28L), AlbumPopular.playsFor(listOf("Within", "The Game of Love"), rows))
        // A title twice takes each row once.
        val twice = listOf("Intro" to 5L, "Song" to 9L, "Intro" to 2L)
        assertEquals(listOf(5L, 2L, 9L), AlbumPopular.playsFor(listOf("Intro", "Intro", "Song"), twice))
    }
}

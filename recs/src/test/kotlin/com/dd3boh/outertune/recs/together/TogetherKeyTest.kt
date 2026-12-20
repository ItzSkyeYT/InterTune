/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The phone must make exactly the keys the lists were exported with, or a song is simply not found: TogetherKey against
 * experiments/features/recs-model/together_key.py, over golden-keys.tsv (written by export_lists.py golden: YouTube's
 * ways of naming songs, the rules' corners, and ListenBrainz's own names across the whole popularity range).
 */
class TogetherKeyTest {
    private val dir = File("src/test/resources/together")

    private fun unescape(s: String): String? {
        if (s == "\\N") return null
        val b = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                b.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] })
                i += 2
            } else {
                b.append(c)
                i++
            }
        }
        return b.toString()
    }

    @Test
    fun `every golden name gives the Python keys and hashes`() {
        val lines = File(dir, "golden-keys.tsv").readLines().filter { it.isNotEmpty() && !it.startsWith("#") }
        assertTrue("the golden file is there and full: ${lines.size}", lines.size > 400)
        val wrong = ArrayList<String>()
        for (line in lines) {
            val cells = line.split('\t')
            val title = unescape(cells[0])!!
            val artist = unescape(cells[1])
            val base = unescape(cells[2])
            val want = cells.drop(3).chunked(2).map { it[0] to it[1].toLong() }
            val got = TogetherKey.keys(title, artist).map { it to TogetherKey.hash(it) }
            if (got != want) wrong += "$title | $artist: want $want, got $got"
            val gotBase = TogetherKey.baseKey(title, artist)
            if (gotBase != base) wrong += "$title | $artist: base key want $base, got $gotBase"
        }
        assertEquals("keys that differ from together_key.py", emptyList<String>(), wrong)
    }

    @Test
    fun `the fast path for plain titles gives what the full rules give`() {
        val names = File(dir, "golden-keys.tsv").readLines().filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split('\t').let { c -> unescape(c[0])!! to unescape(c[1]) } }
        // Each name as it is, and as YouTube might give it: shouted, with a note, with a featured artist, a dash, a pipe.
        val variants = names.flatMap { (t, a) ->
            listOf(t to a, t.uppercase() to a, "$t (Official Video)" to a, "$t feat. Someone" to a, "${a ?: "X"} - $t" to a,
                "$t | Film" to a, "$t Official MV" to a, t to "$a & Other", t to "${a}, Other", t to "$a x Other")
        }
        var simple = 0
        for ((t, a) in variants) {
            assertEquals("$t | $a", TogetherKey.keys(t, a, fast = false), TogetherKey.keys(t, a, fast = true))
            assertEquals("$t | $a", TogetherKey.baseKey(t, a, fast = false), TogetherKey.baseKey(t, a, fast = true))
            assertEquals("$t | $a", TogetherKey.keysAndBase(t, a), TogetherKey.keys(t, a, fast = false) to TogetherKey.baseKey(t, a, fast = false))
            if ('(' !in t && '-' !in t) simple++
        }
        assertTrue("both paths were taken: $simple simple of ${variants.size}", simple in 1 until variants.size)
    }

    @Test
    fun `the fold table is the Python one`() {
        val python = File(dir, "fold-table.txt").readText()
        assertEquals(python, TogetherFold.PAIRS)
        assertEquals(0, TogetherFold.PAIRS.length % 2)
    }

    @Test
    fun `what YouTube adds to a title is taken off, and what makes another recording stays`() {
        val k = { t: String, a: String? -> TogetherKey.key(t, a) }
        assertEquals("queen — bohemian rhapsody", k("Queen – Bohemian Rhapsody (Official Video Remastered)", "Queen"))
        assertEquals("taylor swift — patient zero", k("Taylor Swift - Patient Zero (Official Music Video)", "Taylor Swift"))
        assertEquals("rihanna — stay", k("Stay (feat. Mikky Ekko)", "Rihanna"))
        assertEquals("the beatles — hey jude", k("Hey Jude - Remastered 2015", "The Beatles"))
        assertEquals("daft punk — get lucky", k("Get Lucky (feat. Pharrell Williams & Nile Rodgers) - Radio Edit", "Daft Punk"))
        assertEquals("katseye — hootie frutti", k("KATSEYE (캣츠아이) 'Hootie Frutti' Official MV", "KATSEYE"))
        assertEquals("billie eilish — bad guy", k("Bad Guy - Billie Eilish", "Billie Eilish"))
        // Other recordings are other keys.
        assertEquals("a — song live", k("Song feat. X (Live)", "A"))
        assertEquals("x — song acoustic version", k("Song (Acoustic Version)", "X"))
        assertEquals("taylor swift — love story taylor s version", k("Love Story (Taylor's Version)", "Taylor Swift"))
        // Accents and full-width letters fold; the first artist is the key's.
        assertEquals(k("Halo", "Beyonce"), k("Beyoncé - Halo", "Beyoncé"))
        assertEquals("bts — love", k("ＬＯＶＥ", "ＢＴＳ"))
        assertEquals("the kid laroi — stay", k("STAY", "The Kid LAROI & Justin Bieber"))
        assertEquals("lil nas x — old town road", k("Old Town Road", "Lil Nas X & Jack Harlow"))
        assertNull(k("Title", null))
        assertNull(k("  ", "Nobody"))
    }

    @Test
    fun `a label's upload of Someone - Song is also found as Someone's Song`() {
        assertEquals(
            listOf("fede vigevani — club misterio backrooms", "club misterio — backrooms"),
            TogetherKey.keys("Club Misterio - BACKROOMS (Video Oficial)", "Fede Vigevani"),
        )
        assertEquals(listOf("queen — bohemian rhapsody"), TogetherKey.keys("Queen - Bohemian Rhapsody", "Queen"))
    }

    @Test
    fun `a base key finds a version the file holds only as the plain song`() {
        assertEquals("simon — the sound of silence", TogetherKey.baseKey("The Sound of Silence (Electric Version)", "Simon & Garfunkel"))
        assertEquals("ado — うっせぇわ", TogetherKey.baseKey("うっせぇわ - Usseewa", "Ado"))
        assertNull("no different from the key", TogetherKey.baseKey("Love Story", "Taylor Swift"))
        assertNull("nothing left", TogetherKey.baseKey("(Live)", "X"))
        assertEquals("soda stereo — de musica ligera", TogetherKey.key("De Música Ligera (Remasterizado 2007)", "Soda Stereo"))
    }

    @Test
    fun `the hash is FNV-1a 64 over UTF-8`() {
        // FNV-1a 64's published values for "" and "a".
        assertEquals(-3750763034362895579L, TogetherKey.hash(""))
        assertEquals(0xaf63dc4c8601ec8cuL.toLong(), TogetherKey.hash("a"))
        assertTrue(TogetherKey.hash("bts — love") != TogetherKey.hash("bts — love "))
    }
}

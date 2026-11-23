/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.parseLrc
import org.akanework.gramophone.logic.utils.parseTtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

/**
 * Unison as a lyrics source (Unreleased.LYRICS_UNISON), on answers it gave by video id on 23 Nov 2026
 * (src/test/resources/lyrics/unison): its JSON, markup, timings, ids and submitters as they came, the sung words
 * replaced by invented ones and the lyrics cut to their first lines.
 */
class UnisonLyricsTest {

    private fun json(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/lyrics/unison/$name")) { "missing $name" }.use { it.readBytes().decodeToString() }

    private fun answer(name: String): Unison.Answer = requireNotNull(Unison.answerOf(json(name))) { "$name was not read" }

    private val espresso = "espresso-ttml-word.json"
    private val idol = "idol-ttml-composer.json"
    private val firstLove = "first-love-ttml-composer.json"
    private val bohemian = "bohemian-ttml-agent-text.json"
    private val animal = "animal-ttml-word.json"
    private val hotel = "hotel-california-lrc.json"
    private val danse = "derniere-danse-plain.json"

    private fun query(title: String, vararg artists: String, duration: Int, id: String = "kIft-LUHHVA") =
        LyricsQuery(id = id, title = title, artists = artists.toList(), duration = duration)

    private fun ttmlLines(text: String): List<SemanticLyrics.LyricLine> {
        val read = parseTtml(null, text, KXmlParser())
        assertTrue("the TTML was not read as timed lines", read is SemanticLyrics.SyncedLyrics)
        return (read as SemanticLyrics.SyncedLyrics).text
    }

    // ---- what is asked ----

    @Test
    fun `it is asked by video id, and by title, artist, length and album`() {
        val byVideo = Unison.videoAddress("kIft-LUHHVA")
        assertEquals("https://unison.betterlyrics.org/lyrics?v=kIft-LUHHVA", byVideo.toString())
        val byTitle = Unison.titleAddress("Paper Boats", "The Puddles", 201, "Rain")
        assertEquals("/lyrics", byTitle.encodedPath)
        assertEquals("Paper Boats", byTitle.queryParameter("song"))
        assertEquals("The Puddles", byTitle.queryParameter("artist"))
        assertEquals("201", byTitle.queryParameter("duration"))
        assertEquals("Rain", byTitle.queryParameter("album"))
        val bare = Unison.titleAddress("Paper Boats", "The Puddles", -1, " ")
        assertNull(bare.queryParameter("duration"))
        assertNull(bare.queryParameter("album"))
    }

    @Test
    fun `it names the app and nothing of the listener's`() {
        assertTrue(Unison.USER_AGENT.startsWith("InterTune"))
        assertFalse("@" in Unison.USER_AGENT)
    }

    @Test
    fun `an answer gives the song, its words and who submitted them, and nothing comes from an odd one`() {
        val read = answer(espresso)
        assertEquals("kIft-LUHHVA", read.videoId)
        assertEquals("Espresso", read.song)
        assertEquals("Sabrina Carpenter", read.artist)
        assertEquals("kustine", read.submitter)
        assertEquals("e5df7ee309db56c495f8d7ab0bd7f59a8b7890622f4212a2c3f8aa36cbd0fdef", read.submitterKey)
        assertTrue(LyricsMatch.isTtml(read.lyrics))
        assertNull(Unison.answerOf("""{"success":false,"error":"Not found","code":"NOT_FOUND"}"""))
        assertNull(Unison.answerOf("""{"success":true,"data":{"song":"Paper Boats","lyrics":"  "}}"""))
        assertNull(Unison.answerOf("<html>busy</html>"))
    }

    // ---- the answer to the app's word-timed format ----

    @Test
    fun `word timings reach the app's lines, from every kind of TTML Unison sends`() {
        // Apple's own form, read as it comes.
        val first = ttmlLines(Unison.lyricsOf(answer(espresso))).first()
        assertTrue(first.text.startsWith("Paper "))
        assertEquals(8_835uL, first.start)
        assertEquals(8_835uL..9_155uL, first.words!!.first().timeRange)

        // Better Lyrics' Composer: minutes and seconds under its own namespace, which the reader takes the Apple way.
        val idolLines = ttmlLines(Unison.lyricsOf(answer(idol)))
        assertEquals(8, idolLines.size)
        assertEquals(589uL, idolLines.first().start)
        assertEquals(589uL..1_395uL, idolLines.first().words!!.first().timeRange)
        assertTrue(idolLines.all { !it.words.isNullOrEmpty() })

        // An agent with no id, named in its own text, stopped the reader, and the times are counted from the start of the song.
        val bohemianRaw = answer(bohemian).lyrics
        assertNull(runCatching { parseTtml(null, bohemianRaw, KXmlParser()) }.getOrNull())
        val second = ttmlLines(Unison.lyricsOf(answer(bohemian)))[1]
        assertTrue(second.text.startsWith("Window "))
        assertEquals(3_725uL, second.start)
        // From the line's start (3725 + 3725) it would be lit seven seconds in.
        assertEquals(3_725uL..4_140uL, second.words!!.first().timeRange)

        val animalFirst = ttmlLines(Unison.lyricsOf(answer(animal))).first()
        assertEquals(278uL..2_012uL, animalFirst.words!!.single().timeRange)
    }

    @Test
    fun `a TTML document the reader already takes is handed on as it came`() {
        for (name in listOf(espresso, idol, firstLove, animal)) assertEquals(name, answer(name).lyrics, Unison.readable(answer(name).lyrics))
        assertEquals(answer(hotel).lyrics, Unison.readable(answer(hotel).lyrics))
    }

    @Test
    fun `LRC and plain words are handed on as they are, and the credit after them is no line`() {
        val lrc = Unison.lyricsOf(answer(hotel))
        assertTrue(lrc.startsWith("[02:19.10]Paper boats lantern river kettle\n"))
        assertTrue(LyricsMatch.isSynced(lrc))
        val withCredit = parseLrc(lrc, true, true) as SemanticLyrics.SyncedLyrics
        val without = parseLrc(answer(hotel).lyrics, true, true) as SemanticLyrics.SyncedLyrics
        assertEquals(without.text.map { it.text to it.start }, withCredit.text.map { it.text to it.start })

        val plain = Unison.lyricsOf(answer(danse))
        assertFalse(LyricsMatch.isSynced(plain))
        val words = parseLrc(plain, true, true)
        assertTrue(words is SemanticLyrics.UnsyncedLyrics)
        assertEquals(parseLrc(answer(danse).lyrics, true, true)!!.unsyncedText, words!!.unsyncedText)
        assertEquals("Chimney ladder saucer biscuit", words.unsyncedText.last().first)
    }

    // ---- a wrong song refused ----

    @Test
    fun `the right song is taken, and a live, another artist's or another length's is refused`() {
        assertTrue(Unison.fits(answer(espresso), query("Espresso", "Sabrina Carpenter", duration = 177)))
        assertFalse("another artist's song of that name", Unison.fits(answer(espresso), query("Espresso", "The Puddles", duration = 177)))

        // Unison's own match leaves out what is in brackets, and answered a live upload with the studio lyric.
        assertFalse(Unison.fits(answer(bohemian), query("Bohemian Rhapsody (Live Aid)", "Queen", duration = 149)))
        assertTrue("no length to hold the studio lyric to", Unison.fits(answer(bohemian), query("Bohemian Rhapsody", "Queen", duration = 355)))
        assertFalse(Unison.fits(answer(hotel), query("Hotel California (Live)", "Eagles", duration = 417)))
        assertTrue(Unison.fits(answer(hotel), query("Hotel California", "Eagles", duration = 391)))

        // Its TTML says how long the recording it was timed on is: 158.5 s, not the music video's 192 s.
        assertEquals(158.52, Unison.lengthOf(answer(animal))!!, 0.001)
        assertFalse(Unison.fits(answer(animal), query("Animal", "KATSEYE", duration = 192)))
        assertTrue(Unison.fits(answer(animal), query("Animal", "KATSEYE", duration = 158)))
        assertTrue(Unison.fits(answer(idol), query("アイドル", "YOASOBI", duration = 213)))
    }

    /** Unison answering with the saved answers named, or with [titleAnswer] as it is, each request written down. */
    private inner class Fake(
        private val video: String? = null,
        private val title: String? = null,
        private val failure: IOException? = null,
        private val titleAnswer: String? = null,
    ) : Unison.Requests {
        val asked = mutableListOf<String>()
        override suspend fun byVideo(videoId: String): String? {
            asked += "v $videoId"
            failure?.let { throw it }
            return video?.let { json(it) }
        }
        override suspend fun byTitle(title: String, artist: String, durationSec: Int, album: String?): String? {
            asked += "song $title / $artist / $durationSec"
            return titleAnswer ?: this.title?.let { json(it) }
        }
    }

    /** The saved answer [name] with other words. */
    private fun withLyrics(name: String, lyrics: String): String {
        val root = Json.parseToJsonElement(json(name)).jsonObject
        val data = JsonObject(root.getValue("data").jsonObject + ("lyrics" to JsonPrimitive(lyrics)))
        return JsonObject(root + ("data" to data)).toString()
    }

    @Test
    fun `the song's own video is asked first, and the title only when it has nothing that fits`() = runBlocking {
        val first = Fake(video = espresso, title = animal)
        val found = Unison.lookUp(query("Espresso", "Sabrina Carpenter", duration = 177), first).getOrThrow()
        assertEquals(listOf("v kIft-LUHHVA"), first.asked)
        assertEquals("kIft-LUHHVA", UnisonCredit.of(found)?.videoId)

        val none = Fake(video = null, title = animal)
        val byTitle = Unison.lookUp(query("Animal", "KATSEYE", duration = 158, id = "vOfyxPRunFM"), none).getOrThrow()
        assertEquals(listOf("v vOfyxPRunFM", "song Animal / KATSEYE / 158"), none.asked)
        assertEquals("EdamameWSoy", UnisonCredit.of(byTitle)?.submitter)

        // The video's lyric is the studio recording's: refused, and the title asked.
        val wrong = Fake(video = bohemian, title = null)
        assertTrue(Unison.lookUp(query("Bohemian Rhapsody (Live Aid)", "Queen", duration = 149, id = "BSTsnWoslP4"), wrong).isFailure)
        assertEquals(2, wrong.asked.size)
    }

    @Test
    fun `with no length the title is not asked, and a song of the phone's own is asked by title only`() = runBlocking {
        val noLength = Fake(video = null, title = animal)
        val result = Unison.lookUp(query("Animal", "KATSEYE", duration = -1, id = "vOfyxPRunFM"), noLength)
        assertTrue(result.exceptionOrNull() is NoSuchElementException)
        assertEquals(listOf("v vOfyxPRunFM"), noLength.asked)

        val local = Fake(video = espresso, title = animal)
        Unison.lookUp(query("Animal", "KATSEYE", duration = 158, id = "LSab12cd34"), local).getOrThrow()
        assertEquals(listOf("song Animal / KATSEYE / 158"), local.asked)
    }

    @Test
    fun `plain words from the video wait while the title is asked, which may have the song timed`() = runBlocking {
        val q = query("Dernière danse", "Indila", duration = 213, id = "cKE4wJMcAkc")
        val plainOnly = Fake(video = danse, title = null)
        val words = Unison.lookUp(q, plainOnly).getOrThrow()
        assertFalse(LyricsMatch.isSynced(words))
        assertEquals("Paper boats lantern river", words.lines().first())
        assertEquals(2, plainOnly.asked.size)

        // Another submission of the same song, timed by line: it wins over the plain words.
        val timed = Fake(video = danse, titleAnswer = withLyrics(danse, "[00:12.00]Paper boats lantern river\n[00:15.50]Kettle window"))
        val found = Unison.lookUp(q, timed).getOrThrow()
        assertTrue(found.startsWith("[00:12.00]Paper boats lantern river"))
        assertEquals("DeepTrebleDrop", UnisonCredit.of(found)?.submitter)
    }

    @Test
    fun `Unison not reached is no answer about the song`() = runBlocking {
        val down = Fake(failure = IOException("Unison answered 429"))
        assertTrue(Unison.lookUp(query("Espresso", "Sabrina Carpenter", duration = 177), down).exceptionOrNull() is IOException)
    }

    @Test
    fun `the lyrics search offers the video's lyric and the title's, and fails only with nothing found`() = runBlocking {
        val offered = mutableListOf<String>()
        Unison.everything(LyricsQuery.typed("kIft-LUHHVA", "Animal", "KATSEYE", null, -1), Fake(video = espresso, title = animal)) { offered += it }
        assertEquals(listOf("kIft-LUHHVA", "vOfyxPRunFM"), offered.map { UnisonCredit.of(it)?.videoId })

        val down = Fake(title = null, failure = IOException("Unison answered 503"))
        assertTrue(runCatching { Unison.everything(LyricsQuery.typed("kIft-LUHHVA", "Animal", "KATSEYE", null, -1), down) {} }.exceptionOrNull() is IOException)
        val halfDown = Fake(title = animal, failure = IOException("Unison answered 503"))
        Unison.everything(LyricsQuery.typed("kIft-LUHHVA", "Animal", "KATSEYE", null, -1), halfDown) {}
    }

    // ---- the credit, carried with the lyrics ----

    @Test
    fun `the credit and its two links travel in the lyrics, whatever their form`() {
        for (name in listOf(espresso, idol, firstLove, bohemian, hotel, danse)) {
            val read = answer(name)
            val credit = UnisonCredit.of(Unison.lyricsOf(read))
            assertEquals(name, UnisonCredit(read.videoId, read.submitter, read.submitterKey), credit)
        }
        val credit = UnisonCredit.of(Unison.lyricsOf(answer(espresso)))!!
        assertEquals("https://unison.betterlyrics.org/song/kIft-LUHHVA", credit.songLink)
        assertEquals("kustine", credit.submitter)
        assertEquals("https://unison.betterlyrics.org/curator/e5df7ee309db56c495f8d7ab0bd7f59a8b7890622f4212a2c3f8aa36cbd0fdef", credit.submitterLink)

        // After a TTML document, in a comment: still TTML, still timed.
        val ttml = Unison.lyricsOf(answer(espresso))
        assertTrue(ttml.trimEnd().endsWith("-->"))
        assertTrue(LyricsMatch.isTtml(ttml) && LyricsMatch.isSynced(ttml))
        // Lyrics from elsewhere have none.
        assertNull(UnisonCredit.of(answer(hotel).lyrics))
    }

    @Test
    fun `a submitter's name of any kind comes back whole, and never breaks the tag`() {
        val name = "Zoë ]; --x% [ok]\nnext"
        val tagged = UnisonCredit("a-b--c_d", name, "k3y").appendTo("<tt xmlns=\"http://www.w3.org/ns/ttml\"><head/><body/></tt>")
        val comment = tagged.substringAfter("<!--").substringBeforeLast("-->")
        assertFalse("--" in comment)
        assertEquals(UnisonCredit("a-b--c_d", name, "k3y"), UnisonCredit.of(tagged))
        // An address made from what is not an id is no link: Unison itself, or none.
        assertEquals(UnisonCredit.SITE, UnisonCredit("../x", null, null).songLink)
        assertNull(UnisonCredit("abc", "Someone", "a/b").submitterLink)
        assertEquals("Someone", UnisonCredit.of(UnisonCredit(null, "Someone", null).appendTo("Paper boats"))?.submitter)
    }

    @Test
    fun `the lines read from kept lyrics carry their credit to the lyrics view, and only theirs`() {
        val kept = Unison.lyricsOf(answer(hotel))
        val lines = readKeptLyrics(kept, true, true)
        assertNotNull(lines)
        assertEquals("MellowSnareStrike", KeptCredits.of(lines)?.submitter)
        // The same lines read from lyrics with no credit, edited by hand for one, have none.
        val untagged = readKeptLyrics(answer(hotel).lyrics, true, true)
        assertEquals(lines, untagged)
        assertNull(KeptCredits.of(untagged))
        assertNull(KeptCredits.of(null))
        // Search lyrics shows the words alone.
        assertFalse("[unison:" in lyricsPreview(kept))
        assertEquals(answer(danse).lyrics, lyricsPreview(Unison.lyricsOf(answer(danse))))
    }

    @Test
    fun `the credit's words are the licence's, in English and in French, and the view puts them after the last line`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        // The licence's own words: "Lyrics from Unison", then the README's "submitted by" the submitter.
        assertTrue("<string name=\"lyrics_unison_credit\" translatable=\"false\">Lyrics from Unison</string>" in english)
        assertTrue("<string name=\"lyrics_unison_submitted_by\" translatable=\"false\">submitted by %1\$s</string>" in english)
        for (name in listOf("lyrics_unison_credit", "lyrics_unison_submitted_by", "lyrics_source_unison", "lyrics_source_unison_line")) {
            assertTrue("$name has no French", "<string name=\"$name\"" in french)
        }
        assertTrue("%1\$s</string>" in french.substringAfter("<string name=\"lyrics_unison_submitted_by\""))

        val view = File("src/main/java/com/dd3boh/outertune/ui/component/Lyrics.kt").readText()
        assertTrue("val credit = remember(lyricsModel) { KeptCredits.of(lyricsModel) }" in view)
        // After the lines, so that each line keeps its place in the list, which the view scrolls to by number.
        assertTrue(view.indexOf("LyricsCreditLine(") > view.indexOf("itemsIndexed("))
        val kept = File("src/main/java/com/dd3boh/outertune/lyrics/KeptLyrics.kt").readText()
        assertTrue("readKeptLines(text, trim, multiline)?.also { KeptCredits.note(it, text) }" in kept)
        val helper = File("src/main/java/com/dd3boh/outertune/lyrics/LyricsHelper.kt").readText()
        assertTrue("UnisonLyricsProvider.ID to UnisonLyricsProvider," in helper)
    }
}

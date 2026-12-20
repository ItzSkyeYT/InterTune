/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.content.Context
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.parseTtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

/**
 * NetEase Cloud Music as a lyrics source: which of its songs is taken, what is made of its lyrics, and what is
 * refused. The answers in src/test/resources/lyrics/netease are NetEase's own, from the measurement of 23 Nov 2026
 * and two fetched by hand that day, as it sent them: the search lists, the credits and header lines, every timing
 * and mark of punctuation. The sung words are swapped for invented ones, the translations and their translators
 * left out, and each answer cut after its first lines (experiments/features/lyrics-netease/build_fixtures.py).
 */
class NetEaseLyricsProviderTest {

    private fun saved(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/lyrics/netease/$name")) { "missing $name" }.readBytes().decodeToString()

    private fun query(title: String, vararg artists: String, duration: Int) =
        LyricsQuery(id = "x", title = title, artists = artists.toList(), duration = duration)

    private fun names(title: String, vararg artists: String) = NetEase.Names(listOf(title), artists.toList())

    /** NetEase as its saved answers. A song with no saved lyrics answers as NetEase does for one it has none for. */
    private inner class Saved(private val searches: Map<String, String>, private val answers: Map<Long, String> = emptyMap()) :
        NetEaseLyricsProvider.Requests {
        val asked = mutableListOf<String>()

        override suspend fun search(keyword: String): String {
            asked += "search $keyword"
            return searches[keyword] ?: error("no saved search for \"$keyword\"")
        }

        override suspend fun lyrics(id: Long): String {
            asked += "lyrics $id"
            return answers[id] ?: saved("lyric-uncollected.json")
        }
    }

    private fun home() = Saved(
        mapOf("Home Michael Bublé" to saved("search-home.json")),
        mapOf(22064607L to saved("lyric-home.json"), 27588038L to saved("lyric-home-duet.json")),
    )

    /** NetEase in the lookup's walk, answering from [requests]. */
    private fun provider(requests: NetEaseLyricsProvider.Requests) = object : LyricsProvider {
        override val name = NetEaseLyricsProvider.name
        override val linesHeldBack = NetEaseLyricsProvider.linesHeldBack
        override fun isEnabled(context: Context) = true
        override suspend fun getLyrics(query: LyricsQuery) = NetEaseLyricsProvider.lookUp(query, requests)
    }

    private fun answering(source: String, text: String) = object : LyricsProvider {
        override val name = source
        override fun isEnabled(context: Context) = true
        override suspend fun getLyrics(query: LyricsQuery) = Result.success(text)
    }

    /** TTML read as the app reads it (SemanticLyrics' parseTtml), with the XML parser a JVM test has. */
    private fun lines(ttml: String): List<SemanticLyrics.LyricLine> {
        assertTrue(LyricsMatch.isTtml(ttml))
        assertTrue(LyricsMatch.isSynced(ttml))
        return (parseTtml(null, ttml, KXmlParser()) as SemanticLyrics.SyncedLyrics).text
    }

    /** Each word of a line with its time, as the app lights it. */
    private fun words(line: SemanticLyrics.LyricLine) = line.words.orEmpty().map { line.text.substring(it.charRange) to it.timeRange }

    private fun yrc(answer: String): List<String> =
        Json.parseToJsonElement(answer).jsonObject["yrc"]!!.jsonObject["lyric"]!!.jsonPrimitive.content.lines().filter { it.isNotBlank() }

    @Test
    fun `Home is Michael Bublé's own, not his Christmas duet a second closer in length`() = runBlocking {
        // The duet with Blake Shelton has other words ("Christmas" for "summer"), and NetEase's search lists it
        // 0.9 s from the song where his own recording is 1.5 s away.
        val netEase = home()
        val found = NetEaseLyricsProvider.lookUp(query("Home", "Michael Bublé", duration = 228), netEase).getOrThrow()
        assertEquals(listOf("search Home Michael Bublé", "lyrics 22064607"), netEase.asked)
        assertEquals(
            listOf(22064607L, 25880360L, 2663759683L, 27588038L),
            NetEase.closest(NetEase.songs(saved("search-home.json")), query("Home", "Michael Bublé", duration = 228)).map { it.id },
        )
        assertEquals("Paper boats along", lines(found).first().text)
    }

    @Test
    fun `a featured artist the title names is not someone else`() {
        val closer = NetEase.Song(1, "Closer", listOf("The Chainsmokers", "Halsey"), 244.96)
        assertFalse(NetEase.namesOthers(closer, query("Closer (feat. Halsey)", "The Chainsmokers", duration = 245)))
        assertTrue(NetEase.namesOthers(closer, query("Closer", "The Chainsmokers", duration = 245)))
        assertFalse(NetEase.namesOthers(closer, query("Closer", "The Chainsmokers", "Halsey", duration = 245)))
    }

    @Test
    fun `each word keeps the time NetEase gives it, read by the app as words timed one by one`() {
        val answer = saved("lyric-home.json")
        val got = lines(NetEase.read(answer, names("Home", "Michael Bublé"))!!.timedByWord!!)
        val written = yrc(answer).filter { it.startsWith("[") }
        assertEquals(10, written.size)
        assertEquals(written.size, got.size)
        val piece = Regex("""\((\d+),(\d+),-?\d+\)""")
        for ((line, yrcLine) in got.zip(written)) {
            val rest = yrcLine.substringAfter("]")
            val marks = piece.findAll(rest).toList()
            // The pieces with letters are the words, each at its own start; the marks of punctuation are not words.
            val starts = marks.mapIndexedNotNull { i, mark ->
                val text = rest.substring(mark.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: rest.length)
                mark.groupValues[1].toULong().takeIf { text.any(Char::isLetterOrDigit) }
            }
            assertEquals(yrcLine, starts, line.words!!.map { it.timeRange.first })
            assertEquals(yrcLine, Regex("""^\[(\d+),""").find(yrcLine)!!.groupValues[1].toULong(), line.start)
        }
        // [15480,1710](15480,570,0)Paper (16050,540,0)boats (16590,600,0)along
        assertEquals(listOf("Paper" to 15480uL..16050uL, "boats" to 16050uL..16590uL, "along" to 16590uL..17190uL), words(got[0]))
        assertEquals(17190uL, got[0].end)
        // ...(20580,720,0)Pebble(21300,60,0).(21360,60,0).(21420,60,0). : the dots go with the word before them.
        assertEquals("Kettle Window garden Pebble...", got[2].text)
        assertEquals("Pebble..." to 20580uL..21300uL, words(got[2]).last())
        assertEquals(21480uL, got[2].end)
        // [23520,5820](23520,770,0).(24290,770,0).(25060,770,0).(25830,1200,0)maple : and with the word after them at the start.
        assertEquals("...maple Velvet", got[4].text)
        assertEquals(listOf("...maple" to 25830uL..27030uL, "Velvet" to 27030uL..29340uL), words(got[4]))
        assertEquals(23520uL, got[4].start)
    }

    @Test
    fun `punctuation joins the word it touches and is never lit on its own`() {
        // [0,4050](0,405,0)Orchard(405,405,0), (810,405,0)chimney(1215,405,0), ... (2430,405,0)saucer (2835,405,0)（(3240,405,0)biscuit(3645,405,0)）
        val answer = saved("lyric-sunflower.json")
        val first = lines(NetEase.read(answer, names("Sunflower (Spider-Man: Into the Spider-Verse)", "Post Malone", "Swae Lee"))!!.timedByWord!!)[0]
        assertEquals("Orchard, chimney, ladder, saucer （biscuit）", first.text)
        assertEquals(
            listOf("Orchard," to 0uL..405uL, "chimney," to 810uL..1215uL, "ladder," to 1620uL..2025uL, "saucer" to 2430uL..2835uL, "（biscuit）" to 3240uL..3645uL),
            words(first),
        )
    }

    @Test
    fun `the credits and the Title - Artist lines NetEase puts before the lyrics are taken off`() {
        val duet = NetEase.read(saved("lyric-home-duet.json"), NetEase.Names(listOf("Home"), listOf("Michael Bublé", "Blake Shelton")))!!
        // Before it: two credits in JSON, "Home （Michael Bublé）-Blake Shelton /Michael Bublé（可·布雷）" and "Lyrics by ：Alan Chang /...".
        val sung = lines(duet.timedByWord!!)
        assertEquals("River Kettle window", sung.first().text)
        assertEquals(15480uL, sung.first().start)
        assertEquals("[00:15.698]Orchard Chimney ladder", duet.timedByLine!!.lines().first())
        for (text in listOf(duet.timedByWord!!, duet.timedByLine!!)) {
            for (gone in listOf("Lyrics by", "Blake Shelton", "Bubl", "作词", "作曲", "ALAN CHANG", "{")) assertFalse(gone, gone in text.replace("<tt ", ""))
        }

        // "Album:Another Joyous Occasion", "Title:Superstition" and "Stevie Wonder" alone, then an empty line.
        val superstition = NetEase.read(saved("lyric-superstition.json"), names("Superstition", "Stevie Wonder"))!!
        assertEquals("Candle meadow,", lines(superstition.timedByWord!!).first().text)
        assertEquals("[00:30.05]Orchard chimney,", superstition.timedByLine!!.lines().first())
        for (gone in listOf("Album", "Title", "Stevie Wonder", "Occasion")) {
            assertFalse(gone, gone in superstition.timedByWord!!)
            assertFalse(gone, gone in superstition.timedByLine!!)
        }
    }

    @Test
    fun `what is a credit and what is a line of the song`() {
        for (credit in listOf("作词 : Paul Simon", "编曲：Sinéad O'Connor/Nellee Hooper", "Lyrics by ：Alan Chang", "Written by：Richard Z. Kruspe",
            "Song : Levels", "Artist: Avicii", "Music & Lyrics by: Someone", "작사 : 누군가")) {
            assertTrue(credit, NetEase.isCredit(credit))
        }
        // A colon in a line of words is not a credit.
        for (line in listOf("She's coming in 12:30 flight", "Look: I was gonna go easy on you", "Wiz Khalifa (YG):", "Paper boats along the gutter")) {
            assertFalse(line, NetEase.isCredit(line))
        }
        val promises = NetEase.Names(listOf("Promises (Skrillex & Nero Remix)"), listOf("Nero"))
        assertTrue(promises.isHeader("Promises （诺）（&Nero Remix ）-Nero"))
        assertTrue(promises.isHeader("Nero"))
        assertFalse("the title alone may be the first line sung", promises.isHeader("Promises"))
    }

    @Test
    fun `an instrumental is no lyrics, by NetEase's mark or by its note`() = runBlocking {
        val awake = saved("lyric-awake.json")
        assertNull(NetEase.read(awake, names("Awake", "Tycho")))
        assertTrue(awake.contains("\"pureMusic\":true,"))
        assertNull("the note alone", NetEase.read(awake.replace("\"pureMusic\":true,", ""), names("Awake", "Tycho")))
        // NetEase answered the same for the three recordings its search lists within three seconds.
        val netEase = Saved(mapOf("Awake Tycho" to saved("search-awake.json")), mapOf(27859673L to awake, 1305820578L to awake, 28728277L to awake))
        assertTrue(NetEaseLyricsProvider.lookUp(query("Awake", "Tycho", duration = 285), netEase).isFailure)
        assertEquals(listOf("search Awake Tycho", "lyrics 1305820578", "lyrics 28728277"), netEase.asked)
    }

    @Test
    fun `credits alone are no lyrics, nor fewer than four lines`() {
        assertNull(NetEase.read(saved("lyric-sorry-credits.json"), names("Sorry", "Beyoncé")))
        assertNull(NetEase.read(saved("lyric-uncollected.json"), names("Sorry", "Beyoncé")))
        // The first lines of a real answer, its two credits and so many lines after them.
        val written = yrc(saved("lyric-home.json"))
        fun cut(lines: Int) = """{"code":200,"yrc":{"version":4,"lyric":${JsonPrimitive(written.take(2 + lines).joinToString("\n"))}}}"""
        assertEquals(4, NetEase.MIN_LINES)
        assertNull(NetEase.read(cut(3), names("Home", "Michael Bublé")))
        assertEquals(4, lines(NetEase.read(cut(4), names("Home", "Michael Bublé"))!!.timedByWord!!).size)
    }

    @Test
    fun `lyrics timed only by line wait behind the sources after NetEase, beat plain words, and are offered in the search`() = runBlocking {
        val song = query("Enjoy the Silence", "Depeche Mode", duration = 373)
        val netEase = Saved(mapOf("Enjoy the Silence Depeche Mode" to saved("search-enjoy-the-silence.json")), mapOf(27336496L to saved("lyric-enjoy-the-silence.json")))
        val lines = NetEaseLyricsProvider.lookUp(song, netEase).getOrThrow()
        assertEquals(listOf("search Enjoy the Silence Depeche Mode", "lyrics 27336496"), netEase.asked)
        assertTrue(LyricsMatch.isSynced(lines))
        assertFalse(LyricsMatch.isTtml(lines))
        assertTrue(NetEaseLyricsProvider.linesHeldBack)

        // A source after it with timed lyrics answers, as it did before NetEase was asked.
        val lrcLib = "[00:04.80]The line timing LRCLIB has"
        val walk = LyricsLookup.firstFound(listOf(provider(netEase), answering("LrcLib", lrcLib)), song) { _, _ -> }
        assertEquals(lrcLib, walk.lyrics)
        assertTrue(walk.answered)

        // Plain words before it and nothing timed after it: its lines, not the plain words (19 Dec 2026).
        val nothing = object : LyricsProvider {
            override val name = "LrcLib"
            override fun isEnabled(context: Context) = true
            override suspend fun getLyrics(query: LyricsQuery) = Result.failure<String>(NoSuchElementException("none"))
        }
        val held = LyricsLookup.firstFound(listOf(answering("Better Lyrics", "Biscuit marble feather"), provider(netEase), nothing), song) { _, _ -> }
        assertEquals(lines, held.lyrics)

        // In the search, its lines, without the "Artist-Title" line and the empty lines before the first words.
        val offered = mutableListOf<String>()
        NetEaseLyricsProvider.offer(song, netEase) { offered += it }
        assertEquals(1, offered.size)
        assertEquals("[00:04.87]Biscuit marble feather", offered.single().lines().first())
        assertFalse("Depeche Mode" in offered.single())
        assertTrue(LyricsMatch.isSynced(offered.single()))
    }

    @Test
    fun `words timed one by one come before the line timing of the sources after NetEase`() = runBlocking {
        val walk = LyricsLookup.firstFound(
            listOf(provider(home()), answering("LrcLib", "[00:15.48]Paper boats along")),
            query("Home", "Michael Bublé", duration = 228),
        ) { _, _ -> }
        assertTrue(LyricsMatch.isTtml(walk.lyrics!!))
    }

    @Test
    fun `no song of the search is taken when none is this one, and the title alone is not searched`() = runBlocking {
        // NetEase lists BTS's two live recordings, Ailee's cover and others' songs of the name, none within three seconds.
        val dynamite = query("Dynamite", "BTS", duration = 200)
        val netEase = Saved(mapOf("Dynamite BTS" to saved("search-dynamite-bts.json")))
        assertTrue(NetEaseLyricsProvider.lookUp(dynamite, netEase).isFailure)
        assertEquals(listOf("search Dynamite BTS"), netEase.asked)
        val listed = NetEase.songs(saved("search-dynamite-bts.json"))
        assertEquals(8, listed.size)
        assertTrue(listed.any { it.name == "Dynamite (Live)" && it.artists == listOf("BTS (防弹少年团)") })
        assertEquals(emptyList<NetEase.Song>(), NetEase.closest(listed, dynamite))
    }

    @Test
    fun `with no length to check its timings against, NetEase is not asked`() = runBlocking {
        val result = NetEaseLyricsProvider.getLyrics(query("Home", "Michael Bublé", duration = -1))
        assertTrue(result.exceptionOrNull() is LyricsLookup.NotAsked)
    }

    @Test
    fun `it asks NetEase's web interface with no account`() {
        assertEquals("https://music.163.com/api/search/get", NetEase.searchAddress().toString())
        val form = NetEase.searchForm("Home Michael Bublé")
        assertEquals(mapOf("s" to "Home Michael Bublé", "type" to "1", "limit" to "8", "offset" to "0"), (0 until form.size).associate { form.name(it) to form.value(it) })
        val lyrics = NetEase.lyricsAddress(22064607)
        assertEquals("music.163.com", lyrics.host)
        assertEquals("/api/song/lyric/v1", lyrics.encodedPath)
        assertEquals("22064607", lyrics.queryParameter("id"))
        for (version in listOf("lv", "tv", "yv")) assertEquals("-1", lyrics.queryParameter(version))
    }

    @Test
    fun `a refusal or a page that is not JSON is the service not working, not an answer about the song`() {
        // Made up, in the shapes NetEase refuses with: its own code in place of 200, or a page that is not JSON.
        assertThrows(IOException::class.java) { NetEase.songs("""{"code":-460,"message":"Cheating"}""") }
        assertThrows(IOException::class.java) { NetEase.songs("<html>busy</html>") }
        assertThrows(IOException::class.java) { NetEase.read("""{"code":503}""", names("Home", "Michael Bublé")) }
        assertEquals(emptyList<NetEase.Song>(), NetEase.songs("""{"result":{"songCount":0},"code":200}"""))
    }

    @Test
    fun `words with marks of their own are written so the parser reads them back`() {
        // Invented words. "&" and "<" in TTML are markup unless they are written as such.
        val line = NetEase.yrcLines("[1000,3000](1000,500,0)Rock (1500,500,0)& (2000,500,0)roll (2500,500,0)<3")
        val ttml = NetEase.ttml(line + NetEase.yrcLines("[5000,500](5000,500,0)again"))
        assertEquals("Rock & roll <3", lines(ttml).first().text)
        assertEquals(listOf("Rock", "roll", "<3"), words(lines(ttml).first()).map { it.first })
    }
}

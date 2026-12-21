/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * MusicBrainz as the Socials and support screen asks it, over a network and a clock of the test's own: found by the
 * artist's channel and never by name, one request a second, and a busy answer waited out before it is said.
 */
class MusicBrainzTest {
    private val page = "UC5voZL17OfUOvy8EcCGHZog"
    private val subFocus = "8cf49f40-b8fe-4a63-b4ea-f922d6145bb4"

    private fun saved(name: String) = File("src/test/resources/artist-links/$name.json").readText()

    /** A reply of the pretended MusicBrainz: its status, what it says, and how long it asks to be left alone. */
    private class Say(val code: Int, val body: String = "", val retryAfter: String? = null)

    /** MusicBrainz pretended: [answer] to each request, in order, on a clock that only the app's waits move. */
    private inner class Pretend(private val answer: (Request) -> Say) {
        var time = 5_000_000L
        val asked = CopyOnWriteArrayList<Request>()
        val at = CopyOnWriteArrayList<Long>()
        private val network = Interceptor { chain ->
            asked += chain.request()
            at += time
            val say = answer(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_2).code(say.code).message("")
                .apply { say.retryAfter?.let { header("Retry-After", it) } }.body(say.body.toResponseBody()).build()
        }
        val brainz = MusicBrainz(OkHttpClient.Builder().addInterceptor(network).build(), userAgent = "InterTune/test ( somewhere )", now = { time }, pause = { time += it })

        fun links(name: String, page: String? = this@MusicBrainzTest.page, subscribe: String? = null) =
            runBlocking { brainz.linksOf(ArtistChannels.of(page, subscribe), name) }
    }

    private fun Request.isLookup() = url.encodedPath == "/ws/2/url"

    @Test
    fun `the artist is found by their channel, then their links are asked for by their id`() {
        val mb = Pretend { if (it.isLookup()) Say(200, saved("lookup-sub-focus")) else Say(200, saved("artist-sub-focus")) }
        val links = mb.links("Sub Focus")
        assertEquals(subFocus, links.artist)
        assertEquals(1, links.of(LinkPart.SUPPORT).size)
        assertEquals(5, links.of(LinkPart.SOCIALS).size)
        assertEquals(2, links.of(LinkPart.CONCERTS).size)

        assertEquals(2, mb.asked.size)
        val (lookup, artist) = mb.asked.map { it.url }
        assertEquals("musicbrainz.org", lookup.host)
        assertTrue(lookup.isHttps && artist.isHttps)
        assertEquals(listOf("https://music.youtube.com/channel/$page", "https://www.youtube.com/channel/$page"), lookup.queryParameterValues("resource"))
        assertEquals("artist-rels", lookup.queryParameter("inc"))
        assertEquals("/ws/2/artist/$subFocus", artist.encodedPath)
        assertEquals("url-rels", artist.queryParameter("inc"))
        for (request in mb.asked) {
            assertEquals("json", request.url.queryParameter("fmt"))
            assertEquals("InterTune/test ( somewhere )", request.header("User-Agent"))
            assertNull("nothing of the listener's goes along", request.header("Cookie") ?: request.header("Authorization"))
        }
    }

    @Test
    fun `an artist MusicBrainz doesn't have by their channel is not looked for by name`() {
        val mb = Pretend { Say(200, saved("lookup-nobody")) }
        assertEquals(ArtistLinks.NONE, mb.links("Sub Focus", subscribe = "UCIu53jZHgqRNt2wuOW-AbCd"))
        // One request, with both channels in it, and that is all.
        assertEquals(1, mb.asked.size)
        assertEquals(4, mb.asked.single().url.queryParameterValues("resource").size)
        assertFalse(mb.asked.any { "focus" in it.url.toString().lowercase() })
        // The same when it answers "not found" and not an empty list.
        val gone = Pretend { Say(404, """{"error":"Not Found"}""") }
        assertEquals(ArtistLinks.NONE, gone.links("Sub Focus"))
        assertEquals(1, gone.asked.size)
    }

    @Test
    fun `no request ever carries the artist's name`() {
        for (lookup in listOf("lookup-sub-focus", "lookup-nobody")) {
            val mb = Pretend { if (it.isLookup()) Say(200, saved(lookup)) else Say(200, saved("artist-sub-focus")) }
            mb.links("Sub Focus")
            for (request in mb.asked) assertFalse(request.url.toString(), Regex("sub.{0,3}focus", RegexOption.IGNORE_CASE).containsMatchIn(request.url.toString()))
        }
        // Nor does the code have a way to: MusicBrainz's search is only ever opened in the browser, by the person.
        val code = File("src/main/java/com/dd3boh/outertune/artistlinks/MusicBrainz.kt").readText()
        assertFalse("ws/2/artist?query" in code || "ws/2/artist/?query" in code)
        assertEquals("get() is given the two addresses made from ids alone", 2, Regex("""\bget\((lookup\(channels\)|links\(artist\))\)""").findAll(code).count())
        assertEquals("and nothing else calls it", 2, Regex("""(?<!fun )\bget\(""").findAll(code).count())
    }

    @Test
    fun `an artist with no channel is not asked about at all`() {
        val mb = Pretend { Say(200, saved("lookup-sub-focus")) }
        for (id in listOf("LAabcdefgh", "FEmusic_library_privately_owned_artist_detailb_1", "UCshort", "", null)) assertEquals(ArtistLinks.NONE, mb.links("Sub Focus", page = id))
        assertTrue(mb.asked.isEmpty())
    }

    @Test
    fun `the Subscribe button's channel finds an artist, when their name says the same`() {
        val bts = Pretend { if (it.isLookup()) Say(200, saved("lookup-bts")) else Say(200, """{"relations":[]}""") }
        // BTS's page is not on MusicBrainz, the channel its Subscribe button is for is.
        assertEquals("0d79fe8e-ba27-4859-bb8c-2f255f346853", bts.links("BTS", "UC9vrvNSL3xcWGSkV86REBSg", "UCLkAepWjdylmXSltofFvsYQ").artist)
        // YOASOBI's is filed as Ayase's, half of the duo: their links would be his.
        val yoasobi = Pretend { if (it.isLookup()) Say(200, saved("lookup-yoasobi")) else throw AssertionError("asked for Ayase's links") }
        assertEquals(ArtistLinks.NONE, yoasobi.links("YOASOBI", "UCI6B8NkZKqlFWoiC_xE-hzA", "UCvpredjG93ifbCP1Y77JyFA"))
    }

    @Test
    fun `out of several artists at one address only the one of that name counts, and nobody when none is or two are`() {
        fun person(n: Int, name: String) = MusicBrainz.Person("0000000$n-0000-0000-0000-000000000000", name, name)
        val channels = ArtistChannels.of(page, null)
        val address = "https://music.youtube.com/channel/$page"
        fun whose(vararg people: MusicBrainz.Person) = MusicBrainz.whose(mapOf(address to people.toList()), channels, "Sub Focus")
        assertEquals("one alone is them, whatever they are called there", person(1, "Nick Douwma").id, whose(person(1, "Nick Douwma")))
        assertEquals(person(2, "Sub Focus").id, whose(person(1, "Nick Douwma"), person(2, "Sub Focus")))
        assertNull(whose(person(1, "Nick Douwma"), person(2, "Culture Shock")))
        assertNull(whose(person(1, "Sub Focus"), person(2, "Sub Focus")))
        assertNull(whose())
    }

    @Test
    fun `a relation that is over, or not of the channel's owner, names nobody`() {
        fun lookup(type: String, ended: Boolean) =
            """{"resource":"https://music.youtube.com/channel/$page","relations":[{"type":"$type","ended":$ended,"artist":{"id":"$subFocus","name":"Sub Focus","sort-name":"Sub Focus"}}]}"""
        fun found(answer: String) = MusicBrainz.whose(MusicBrainz.artistsAt(answer), ArtistChannels.of(page, null), "Sub Focus")
        // One address alone comes as itself, not in a list.
        assertEquals(subFocus, found(lookup("youtube music", false)))
        assertEquals(subFocus, found(lookup("youtube", false)))
        assertNull(found(lookup("youtube music", true)))
        assertNull(found(lookup("fanpage", false)))
        assertNull("not an id", found(lookup("youtube", false).replace(subFocus, "../../../evil")))
    }

    @Test
    fun `two requests are a second apart at least, whichever screens ask`() {
        val mb = Pretend { if (it.isLookup()) Say(200, saved("lookup-sub-focus")) else Say(200, saved("artist-sub-focus")) }
        runBlocking { List(4) { async { mb.brainz.linksOf(ArtistChannels.of(page, null), "Sub Focus") } }.awaitAll() }
        assertEquals(8, mb.at.size)
        assertTrue("${mb.at}", mb.at.zipWithNext().all { (a, b) -> b - a >= MusicBrainz.SPACING_MS })
        assertEquals("and no slower than that", 7 * MusicBrainz.SPACING_MS, mb.at.last() - mb.at.first())
    }

    @Test
    fun `a busy answer is waited out, longer each time, and then said`() {
        var busy = 2
        val mb = Pretend { if (busy-- > 0) Say(503, """{"error": "The MusicBrainz web server is currently busy."}""", "1") else if (it.isLookup()) Say(200, saved("lookup-sub-focus")) else Say(200, saved("artist-sub-focus")) }
        assertEquals("answered at the third try", subFocus, mb.links("Sub Focus").artist)
        assertEquals(4, mb.asked.size)
        assertEquals("as long as it says, then longer, then a second between the two questions", listOf(1_000L, 1_500L, 1_000L), mb.at.zipWithNext { a, b -> b - a })

        val always = Pretend { Say(503, "", "1") }
        assertThrows(MusicBrainz.Busy::class.java) { always.links("Sub Focus") }
        assertEquals(MusicBrainz.TRIES, always.asked.size)
        // Retry, at once: it still leaves MusicBrainz the time it asked for.
        val told = always.time
        assertThrows(MusicBrainz.Busy::class.java) { always.links("Sub Focus") }
        assertTrue(always.at[MusicBrainz.TRIES] - told >= 1_000)
        // Too many requests is the same thing said otherwise.
        assertThrows(MusicBrainz.Busy::class.java) { Pretend { Say(429) }.links("Sub Focus") }
    }

    @Test
    fun `whenever it is asked, a question gets one of the answers MusicBrainz gives out every two seconds`() {
        // 21 Dec 2026, 40 requests at random moments: so many answers for everybody, gone 1.3 s into the two. Then an hour
        // busier still, where they are gone after half a second.
        for ((goneAt, tries) in listOf(1_300L to 2, 500L to 4)) for (start in 0L until 2_000L step 50) {
            var asked = 0
            lateinit var mb: Pretend
            mb = Pretend { asked++; if (mb.time % 2_000 >= goneAt) Say(503, "", "1") else Say(200, saved("lookup-nobody")) }
            mb.time = 4_000_000L + start
            assertEquals(ArtistLinks.NONE, mb.links("Sub Focus"))
            assertTrue("asked $start ms into the two seconds: $asked times", asked <= tries)
        }
    }

    @Test
    fun `a slip of its own is asked again too, and only said when it doesn't stop`() {
        // 21 Dec 2026, on the emulator: an error for Sub Focus and an answer cut short for another, and both there a moment later.
        val slips = ArrayDeque(listOf<() -> Say>({ Say(502) }, { throw IOException("stream was reset: INTERNAL_ERROR") }, { Say(503, "", "1") }))
        val mb = Pretend { slips.removeFirstOrNull()?.invoke() ?: if (it.isLookup()) Say(200, saved("lookup-sub-focus")) else Say(200, saved("artist-sub-focus")) }
        assertEquals(subFocus, mb.links("Sub Focus").artist)
        assertEquals("four for the first question, one for the second", 5, mb.asked.size)
        assertTrue("${mb.at}", mb.at.zipWithNext().all { (a, b) -> b - a >= MusicBrainz.SPACING_MS })

        // What is said in the end is the last thing that happened.
        val down = Pretend { Say(502) }
        assertEquals(502, assertThrows(MusicBrainz.Refused::class.java) { down.links("Sub Focus") }.code)
        assertEquals(MusicBrainz.TRIES, down.asked.size)
        val cut = Pretend { throw IOException("stream was reset") }
        assertEquals("stream was reset", assertThrows(IOException::class.java) { cut.links("Sub Focus") }.message)
        assertEquals(MusicBrainz.TRIES, cut.asked.size)
    }

    @Test
    fun `a question it doesn't take is not put to it again`() {
        val mb = Pretend { Say(400, """{"error":"Invalid mbid."}""") }
        assertEquals(400, assertThrows(MusicBrainz.Refused::class.java) { mb.links("Sub Focus") }.code)
        assertEquals(1, mb.asked.size)
    }

    @Test
    fun `nobody watches the page look for much longer than twelve seconds`() {
        // Each request held for the fifteen seconds the client gives it: one is enough.
        lateinit var held: Pretend
        held = Pretend { held.time += 15_000; throw IOException("timeout") }
        val start = held.time
        assertThrows(IOException::class.java) { held.links("Sub Focus") }
        assertEquals(1, held.asked.size)
        assertEquals(15_000, held.time - start)
        // Quick failures use all their tries in that time.
        val quick = Pretend { Say(500) }
        val from = quick.time
        assertThrows(IOException::class.java) { quick.links("Sub Focus") }
        assertTrue(quick.time - from < MusicBrainz.PATIENCE_MS)
    }

    @Test
    fun `told to stay away for minutes, it says so and asks nothing until they are over`() {
        val mb = Pretend { Say(503, "", "120") }
        assertThrows(MusicBrainz.Busy::class.java) { mb.links("Sub Focus") }
        assertEquals("nobody is made to watch a page for two minutes", 1, mb.asked.size)
        assertThrows(MusicBrainz.Busy::class.java) { mb.links("Sub Focus") }
        assertEquals(1, mb.asked.size)
        mb.time += 121_000
        assertThrows(MusicBrainz.Busy::class.java) { mb.links("Sub Focus") }
        assertEquals(2, mb.asked.size)
    }

    @Test
    fun `what is no answer is never taken for an artist without links`() {
        // An error of its own, a page of a hotel's Wi-Fi, a list where an object is due, nothing.
        for (say in listOf(Say(500), Say(200, "<html>Sign in to continue</html>"), Say(200, "[]"), Say(200, ""))) {
            val failure = assertThrows(IOException::class.java) { Pretend { say }.links("Sub Focus") }
            assertFalse("not said to be busy", failure is MusicBrainz.Busy)
        }
        val offline = MusicBrainz(OkHttpClient.Builder().addInterceptor { throw IOException("no network") }.build(), userAgent = "x", now = { 0 }, pause = {})
        assertThrows(IOException::class.java) { runBlocking { offline.linksOf(ArtistChannels.of(page, null), "Sub Focus") } }
    }

    @Test
    fun `the pages opened in the browser are the artist's and a search, both MusicBrainz's`() {
        assertEquals("https://musicbrainz.org/artist/$subFocus", MusicBrainz.page(subFocus))
        assertEquals("https://musicbrainz.org/search?query=Simon%20%26%20Garfunkel&type=artist&method=indexed", MusicBrainz.search("Simon & Garfunkel"))
    }
}

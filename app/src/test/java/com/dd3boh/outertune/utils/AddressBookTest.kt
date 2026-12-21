/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.constants.Links
import com.dd3boh.outertune.constants.WikiLinks
import com.dd3boh.outertune.together.NostrEvent
import com.dd3boh.outertune.together.RoomCode
import com.dd3boh.outertune.together.Secp256k1
import com.dd3boh.outertune.together.TogetherSession
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.NOW
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.SEQ
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.key
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.pair
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.sign
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Collections
import java.util.Properties
import kotlin.concurrent.thread

/**
 * The signed address book (AddressBook, his yes of 3 Dec 2026): every outside address in one document signed with
 * the maintainer's key, so leaving a platform is one signed edit. Today's addresses stay exactly as they were until
 * a book says otherwise; a book changes only the fields it gives as they should be; the newest believed wins and
 * stands; no key, no Nostr. Keys made here for the test, as in SignedDocumentTest, and the book tools/announce makes.
 */
class AddressBookTest {

    private val main = pair()
    private val stranger = pair()
    private val keys = listOf(key(main, spare = false))

    private val services = Properties().apply { File("../services.properties").reader().use { load(it) } }
    private fun words(name: String) = services.getProperty(name).split(' ').filter { it.isNotBlank() }
    private val newsHosts = words("polls.gistUrl") + words("polls.mirrors")
    private val today = AddressBook.builtIn(newsHosts, words("polls.lastResort"), services.getProperty("polls.countUrl"), TogetherSession.PUBLIC_RELAYS)

    private fun book(fields: String, seq: Long = SEQ, expires: String = "2027-02-13T12:00:00Z") =
        """{"kind":"addresses","seq":$seq,"expires":"$expires"${if (fields.isEmpty()) "" else ",$fields"}}"""

    private fun open(body: String, highest: Long = 0, now: Long = NOW) =
        SignedDocument.open(body, SignedDocument.ADDRESSES, keys, highest, emptySet(), now)

    // ---- today's addresses ---------------------------------------------------------------------------------------

    @Test
    fun `today's addresses are the ones the app had written, word for word`() {
        // As fix-0131 (3dafb01bb) wrote them: Links.kt, WikiLinks.kt, RoomCode.kt, ShareLinks.kt, ReportRelay.kt,
        // Donors.kt, UpdateChecker.kt, AboutScreen.kt, SetupWizard.kt, PlayerFrag.kt, and services.properties.
        assertEquals("https://github.com/ItzSkyeYT/InterTune", today.code)
        assertEquals("https://github.com/ItzSkyeYT/InterTune/issues", today.issues)
        assertEquals("https://github.com/ItzSkyeYT/InterTune/discussions", today.forum)
        assertEquals("https://github.com/ItzSkyeYT/InterTune/releases", today.releases)
        assertEquals(listOf("https://api.github.com/repos/ItzSkyeYT/InterTune/releases/latest"), today.releasesApi)
        assertEquals(listOf("https://intertune.app/news/latest.json"), today.update)
        assertEquals(listOf("https://intertune.app/news/donors.json"), today.donors)
        assertEquals(listOf("https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/README.md"), today.donorsReadme)
        assertEquals(listOf("https://intertune.app/api/report"), today.report)
        assertEquals("https://intertune.app/wiki/", today.wiki)
        assertEquals("https://intertune.app/s/", today.share)
        assertEquals("https://intertune.app/together/", today.room)
        assertEquals("https://hosted.weblate.org/engage/intertune/", today.translate)
        assertEquals("intertune.dev@gmail.com", today.mail)
        assertEquals(listOf(NamedAddress("Discord", "https://discord.gg/68jmqhMjXk")), today.community)
        assertEquals(
            listOf(NamedAddress("Ko-fi", "https://ko-fi.com/intertune"), NamedAddress("GitHub Sponsors", "https://github.com/sponsors/ItzSkyeYT")),
            today.donate,
        )
        // The news's hosts and the counter as services.properties gives them, the book beside the news on each.
        assertEquals(
            listOf(
                "https://intertune.app/news/polls.json",
                "https://intertune-count.intertune.workers.dev/news/polls.json",
            ),
            today.news.drop(1),
        )
        assertTrue(today.news[0].startsWith("https://gist.githubusercontent.com/ItzSkyeYT/") && today.news[0].endsWith("/raw/polls.json"))
        assertEquals(listOf("https://gitlab.com/itzskyeyt/intertune-news/-/raw/main/news/polls.json"), today.newsLastResort)
        assertEquals(today.news.map { it.removeSuffix("polls.json") + "addresses.json" }, today.book)
        assertEquals(listOf("https://gitlab.com/itzskyeyt/intertune-news/-/raw/main/news/addresses.json"), today.bookLastResort)
        assertEquals("https://intertune-count.intertune.workers.dev", today.count)
        // The relays Listen together uses, and no Nostr key: nothing is asked of Nostr.
        assertEquals(TogetherSession.PUBLIC_RELAYS, today.nostr)
        assertEquals("", today.nostrKey)
    }

    @Test
    fun `with no book every place in the app reads today's address`() {
        // In a test, as in a fork's build, no book is ever in force, and the news's hosts are services.properties'
        // only in InterTune's own build (BuiltInKeys).
        val current = AddressBook.current
        assertEquals(AddressBook.builtIn(emptyList(), emptyList(), "", TogetherSession.PUBLIC_RELAYS), current)
        assertEquals("https://github.com/ItzSkyeYT/InterTune", Links.REPO)
        assertEquals("https://github.com/ItzSkyeYT/InterTune/issues", Links.ISSUES)
        assertEquals("https://github.com/ItzSkyeYT/InterTune/discussions", Links.DISCUSSIONS)
        assertEquals("https://github.com/ItzSkyeYT/InterTune/releases", Links.RELEASES)
        assertEquals("https://hosted.weblate.org/engage/intertune/", Links.TRANSLATE)
        assertEquals("intertune.dev@gmail.com", Links.EMAIL)
        assertEquals("https://intertune.app/wiki/", WikiLinks.HOME)
        assertEquals("https://intertune.app/wiki/audio-offload/", WikiLinks.AUDIO_OFFLOAD)
        assertEquals("https://intertune.app/wiki/head-tracking/", WikiLinks.HEAD_TRACKING)
        assertEquals("https://intertune.app/s/", ShareLinks.PAGE)
        assertEquals(listOf("https://intertune.app/together/"), RoomCode.WEB_LINKS)
        assertEquals(listOf("https://intertune.app/s/"), AddressBook.sharePages)
        assertTrue(AddressBook.onGitHub(current.code))
    }

    // ---- reading a book ------------------------------------------------------------------------------------------

    @Test
    fun `a book's fields replace today's, one by one, and the rest stay`() {
        val moved = AddressBook.read(
            book(
                """"code":"https://codeberg.org/intertune/InterTune","issues":"https://codeberg.org/intertune/InterTune/issues",
                "community":[{"name":"Matrix","url":"https://matrix.to/#/#intertune:matrix.org"}],
                "news":["https://intertune.org/news/polls.json"],"share":"https://intertune.org/s/","nostrKey":"${"ab".repeat(32)}"""".trimIndent()
            ),
            today,
        )
        assertEquals("https://codeberg.org/intertune/InterTune", moved.code)
        assertEquals("https://codeberg.org/intertune/InterTune/issues", moved.issues)
        assertEquals(listOf(NamedAddress("Matrix", "https://matrix.to/#/#intertune:matrix.org")), moved.community)
        assertEquals(listOf("https://intertune.org/news/polls.json"), moved.news)
        assertEquals("https://intertune.org/s/", moved.share)
        assertEquals("ab".repeat(32), moved.nostrKey)
        // Everything else as today.
        assertEquals(
            today.copy(
                code = moved.code, issues = moved.issues, community = moved.community, news = moved.news, share = moved.share,
                nostrKey = moved.nostrKey,
            ),
            moved,
        )
        assertTrue(!AddressBook.onGitHub(moved.code))
        assertEquals("codeberg.org", AddressBook.siteName(moved.code))
    }

    @Test
    fun `a field that is not what it should be keeps today's, and the rest of the book still counts`() {
        val read = AddressBook.read(
            book(
                """"code":"http://github.com/ItzSkyeYT/InterTune","issues":"javascript:alert(1)","forum":"https://intertune.app@evil.example/",
                "news":["ftp://intertune.org/polls.json","not an address"],"update":"https://one.example/latest.json",
                "share":"https://intertune.org/s/?x=1","room":"https://intertune.org/together/#here","mail":"not a mail",
                "nostr":["https://relay.example","wss://"],"nostrKey":"XYZ","translate":"https://t.example/ with space",
                "wiki":"https://wiki.example/w","releases":"https://codeberg.org/intertune/InterTune/releases"""".trimIndent()
            ),
            today,
        )
        assertEquals(today.code, read.code)
        assertEquals(today.issues, read.issues)
        assertEquals("an address with a user before its host", today.forum, read.forum)
        assertEquals(today.news, read.news)
        assertEquals("a list given as a single address", today.update, read.update)
        assertEquals(today.share, read.share)
        assertEquals(today.room, read.room)
        assertEquals(today.mail, read.mail)
        assertEquals(today.nostr, read.nostr)
        assertEquals(today.nostrKey, read.nostrKey)
        assertEquals(today.translate, read.translate)
        // A folder without its slash gets one; the good field beside the bad ones counts.
        assertEquals("https://intertune.org/news/polls.json", AddressBook.page("https://intertune.org/news/polls.json"))
        assertNull("a | is not written in an address", AddressBook.page("https://intertune.org/a|b"))
        assertEquals("what follows the # is the page's own", "https://matrix.to/#/#intertune:matrix.org", AddressBook.page("https://matrix.to/#/#intertune:matrix.org"))
        assertNull("a folder has no #", AddressBook.folder("https://intertune.org/s/#x"))
        assertEquals("https://wiki.example/w/", read.wiki)
        assertEquals("https://codeberg.org/intertune/InterTune/releases", read.releases)
    }

    @Test
    fun `roots lose the slash at their end, folders gain one, relays are wss and mail is an address`() {
        val read = AddressBook.read(
            book(
                """"issues":"https://codeberg.org/i/InterTune/issues/","count":"https://count.example/",
                "share":"https://intertune.org/share","nostr":["wss://relay.example","wss://relay.example","wss://nos.example/path"],
                "mail":"hello@intertune.org","nostrKey":"${"AB".repeat(32)}"""".trimIndent()
            ),
            today,
        )
        assertEquals("https://codeberg.org/i/InterTune/issues", read.issues)
        assertEquals("https://count.example", read.count)
        assertEquals("https://intertune.org/share/", read.share)
        assertEquals(listOf("wss://relay.example", "wss://nos.example/path"), read.nostr)
        assertEquals("hello@intertune.org", read.mail)
        assertEquals("ab".repeat(32), read.nostrKey)
    }

    @Test
    fun `an empty list empties only the lists that may be empty`() {
        val read = AddressBook.read(
            book(
                """"news":[],"update":[],"donors":[],"report":[],"addresses":[],
                "newsLastResort":[],"addressesLastResort":[],"releasesApi":[],"donorsReadme":[],"community":[],"donate":[],"nostr":[]"""
                    .trimIndent()
            ),
            today,
        )
        // Always somewhere to go.
        assertEquals(today.news, read.news)
        assertEquals(today.update, read.update)
        assertEquals(today.donors, read.donors)
        assertEquals(today.report, read.report)
        assertEquals(today.book, read.book)
        // A platform left: asked no more, shown no more.
        for (list in listOf(read.newsLastResort, read.bookLastResort, read.releasesApi, read.donorsReadme, read.community, read.donate, read.nostr)) {
            assertTrue(list.toString(), list.isEmpty())
        }
    }

    @Test
    fun `a list with nothing good in it keeps today's, a list keeps its order without repeats and stops at its most`() {
        val many = (1..12).map { "\"https://h$it.example/polls.json\"" }
        val read = AddressBook.read(
            book(
                """"news":["https://b.example/polls.json","https://a.example/polls.json","https://b.example/polls.json",${many.joinToString(",")}],
                "update":["http://x.example/latest.json"],"donate":[{"name":"","url":"https://x.example"},{"url":"https://y.example"},{"name":"Liberapay","url":"http://z.example"}],
                "community":[{"name":"Matrix","url":"https://m.example"},{"name":"Matrix too","url":"https://m.example"},{"name":"${"x".repeat(41)}","url":"https://n.example"}]"""
                    .trimIndent()
            ),
            today,
        )
        assertEquals(AddressBook.MOST_HOSTS, read.news.size)
        assertEquals(listOf("https://b.example/polls.json", "https://a.example/polls.json", "https://h1.example/polls.json"), read.news.take(3))
        assertEquals(today.update, read.update)
        assertEquals("no way to give that is one", today.donate, read.donate)
        assertEquals(listOf(NamedAddress("Matrix", "https://m.example")), read.community)
    }

    @Test
    fun `what is not a book keeps today's whole`() {
        assertEquals(today, AddressBook.read(null, today))
        assertEquals(today, AddressBook.read("not a document", today))
        assertEquals(today, AddressBook.read("[]", today))
        assertEquals(today, AddressBook.read(book(""), today))
    }

    // ---- which book --------------------------------------------------------------------------------------------

    @Test
    fun `the newest book believed wins, wherever it is`() {
        val older = sign(main, book(""""code":"https://old.example/"""", seq = SEQ))
        val newer = sign(main, book(""""code":"https://new.example/"""", seq = SEQ + 60))
        val walk = runBlocking {
            SignedSources.best(listOf("one", "two", "three"), {
                when (it) {
                    "one" -> SignedSources.Fetched.Text(older)
                    "two" -> SignedSources.Fetched.Failed("HTTP 404")
                    else -> SignedSources.Fetched.Text(newer)
                }
            }) { open(it) }
        }
        assertEquals(2, walk.found!!.index)
        assertEquals("https://new.example/", AddressBook.read(walk.found!!.accepted.payload, today).code)
        // And one older than the book already taken is refused.
        assertEquals(SignedDocument.Refused("older than one already taken", true), open(older, highest = SEQ + 1))
    }

    @Test
    fun `only the maintainer's book of this kind is believed`() {
        assertEquals(SignedDocument.Refused("signed with a key this build does not know", true), open(sign(stranger, book(""))))
        // The news cannot pass for a book, nor a book for the news.
        assertEquals(SignedDocument.Refused("not a addresses document", true), open(sign(main, SignedDocumentTest.payload())))
        assertEquals(
            SignedDocument.Refused("not a news document", true),
            SignedDocument.open(sign(main, book("")), SignedDocument.NEWS, keys, 0, emptySet(), NOW),
        )
        assertTrue(open(sign(main, book(""))) is SignedDocument.Accepted)
    }

    @Test
    fun `an expired book is refused, and the one in force stands past its date`() {
        assertEquals(SignedDocument.Refused("expired", true), open(sign(main, book(""""code":"https://x.example/"""", expires = "2026-11-15T11:00:00Z"))))
        // Taken while in date: reading it never looks at the date, so a phone offline for a year keeps where things are.
        val taken = (open(sign(main, book(""""code":"https://x.example/""""))) as SignedDocument.Accepted).payload
        assertEquals("https://x.example/", AddressBook.read(taken, today).code)
    }

    @Test
    fun `a book stands while its key is one of this build's and not withdrawn, the spare's always`() {
        val spare = key(pair(), spare = true)
        val withSpare = keys + spare
        assertTrue(AddressBook.stands(keys[0].id, emptySet(), withSpare))
        assertTrue(!AddressBook.stands(keys[0].id, setOf(keys[0].id), withSpare))
        assertTrue(AddressBook.stands(spare.id, setOf(spare.id), withSpare))
        assertTrue("a key this build does not hold", !AddressBook.stands("0123456789abcdef", emptySet(), withSpare))
        // The built-in keys by default.
        assertTrue(AddressBook.stands(SigningKeys.BUILT_IN[0].id, emptySet()))
    }

    @Test
    fun `of two books the higher number wins, the first on a tie`() {
        val a = SignedDocument.Accepted("a", SEQ, 0, "k", emptySet())
        val b = SignedDocument.Accepted("b", SEQ + 1, 0, "k", emptySet())
        assertEquals(b, AddressBook.newer(a, b))
        assertEquals(b, AddressBook.newer(b, a))
        assertEquals(a, AddressBook.newer(a, a.copy(payload = "c")))
        assertEquals(a, AddressBook.newer(a, null))
        assertEquals(b, AddressBook.newer(null, b))
        assertNull(AddressBook.newer(null, null))
    }

    // ---- where the book is asked -------------------------------------------------------------------------------

    @Test
    fun `the book lives beside the news, and a moved book never strands a phone`() {
        assertEquals("https://x.example/news/addresses.json", AddressBook.beside("https://x.example/news/polls.json"))
        assertNull(AddressBook.beside("https://x.example/news/other.json"))
        // Today: the three at once, GitLab after, as the news.
        val (first, then) = AddressBook.hostsOf(today, today)
        assertEquals(today.book, first)
        assertEquals(today.bookLastResort, then)
        // A book that moved itself: its hosts first; its last resort, then today's hosts not asked yet, only after.
        val moved = AddressBook.read(
            book(""""addresses":["https://new.example/addresses.json","${today.book[1]}"],"addressesLastResort":["https://last.example/addresses.json"]"""),
            today,
        )
        val (movedFirst, movedThen) = AddressBook.hostsOf(moved, today)
        assertEquals(listOf("https://new.example/addresses.json", today.book[1]), movedFirst)
        assertEquals(listOf("https://last.example/addresses.json") + today.book.filter { it != today.book[1] } + today.bookLastResort, movedThen)
    }

    @Test
    fun `where an older address book said that the book is, is asked last`() {
        // On a phone that had followed a move this version was made before.
        val kept = book(""""code":"https://moved.example/","addresses":["https://moved.example/addresses.json"],"addressesLastResort":["https://last.example/addresses.json"]""")
        val before = AddressBook.placesBefore(kept, today)
        assertEquals(listOf("https://moved.example/addresses.json", "https://last.example/addresses.json"), before)
        val (first, then) = AddressBook.hostsOf(today, today, before)
        assertEquals(today.book, first)
        assertEquals(today.bookLastResort + before, then)
        // A book that moved nothing names today's places, which are not asked twice.
        assertEquals(today.bookLastResort, AddressBook.hostsOf(today, today, AddressBook.placesBefore(book(""), today)).second)
        assertEquals(emptyList<String>(), AddressBook.placesBefore(null, today))
        // The addresses in use come from the signed book (KeptDocumentsTest).
        val source = File("src/main/java/com/dd3boh/outertune/utils/AddressBook.kt").readText()
        assertEquals(1, Regex("""\[SignedAddressesKey\]""").findAll(source).count())
        assertTrue("val before = placesBefore(settings[SignedAddressesKey], builtInHere())" in source)
    }

    @Test
    fun `past the book's own hosts only when they gave nothing, and not because no book was ever put up`() {
        // Every host said it has no such file: no book yet, GitLab has none either, and is not asked at each check.
        assertTrue(!AddressBook.askFurther(found = false, missing = 3, asked = 3))
        // One host gone (no such name, refused, a page that is no book): the others are asked.
        assertTrue(AddressBook.askFurther(found = false, missing = 2, asked = 3))
        assertTrue(AddressBook.askFurther(found = false, missing = 0, asked = 3))
        assertTrue(AddressBook.askFurther(found = false, missing = 0, asked = 0))
        // A phone that had a book knows there is one: its hosts all saying no have gone wrong, and the others are asked.
        assertTrue(AddressBook.askFurther(found = false, missing = 3, asked = 3, had = true))
        // A book found: nobody else is asked.
        assertTrue(!AddressBook.askFurther(found = true, missing = 0, asked = 3))
        assertTrue(!AddressBook.askFurther(found = true, missing = 0, asked = 3, had = true))
    }

    // ---- Nostr -------------------------------------------------------------------------------------------------

    /** Relays on this machine: each opens at once and hands over [events], then says it has sent them all. */
    private class Relays(private val events: List<NostrEvent>) : WebSocket.Factory {
        val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            asked += request.url.toString()
            val socket = object : WebSocket {
                override fun request() = request
                override fun queueSize() = 0L
                override fun send(text: String) = true
                override fun send(bytes: ByteString) = false
                override fun close(code: Int, reason: String?) = true
                override fun cancel() = Unit
            }
            thread(isDaemon = true) {
                val opened = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(101).message("Switching Protocols").build()
                listener.onOpen(socket, opened)
                for (event in events) {
                    listener.onMessage(socket, buildJsonArray { add(JsonPrimitive("EVENT")); add(JsonPrimitive("room")); add(event.toJson()) }.toString())
                }
                listener.onMessage(socket, """["EOSE","room"]""")
            }
            return socket
        }
    }

    private val project = Secp256k1.newSecretKey()
    private val projectKey = NostrEvent.signed(project, 1, emptyList(), "").pubkey
    private fun event(content: String, secret: ByteArray = project, kind: Int = NostrBook.KIND, d: String = NostrBook.D_TAG) =
        NostrEvent.signed(secret, kind, listOf(listOf("d", d)), content)

    @Test
    fun `no project key, no Nostr, not one relay is even asked`() {
        val relays = Relays(listOf(event(sign(main, book("")))))
        val found = runBlocking { NostrBook.fetch(TogetherSession.PUBLIC_RELAYS, "", ::open, { relays }, windowMs = 50) }
        assertNull(found)
        assertTrue(relays.asked.isEmpty())
        assertNull(runBlocking { NostrBook.fetch(emptyList(), projectKey, ::open, { relays }, windowMs = 50) })
        assertTrue(relays.asked.isEmpty())
    }

    @Test
    fun `on Nostr, only the project key's book is taken, the newest signed one`() {
        val good = sign(main, book(""""code":"https://nostr.example/"""", seq = SEQ + 5))
        val forgedEvent = event(sign(main, book(""""code":"https://forged.example/"""", seq = SEQ + 9))).copy(content = "changed")
        val events = listOf(
            event(sign(main, book(""""code":"https://older.example/"""", seq = SEQ))),
            event(good),
            // Another key's event, the right d tag and a book the maintainer signed: not the project's.
            event(sign(main, book(""""code":"https://elsewhere.example/"""", seq = SEQ + 20)), secret = Secp256k1.newSecretKey()),
            // The project's key, another d tag or kind.
            event(sign(main, book(""""code":"https://other-d.example/"""", seq = SEQ + 21)), d = "intertune/other"),
            event(sign(main, book(""""code":"https://other-kind.example/"""", seq = SEQ + 22)), kind = 1),
            // The project's key, but a book the maintainer did not sign.
            event(sign(stranger, book(""""code":"https://stranger.example/"""", seq = SEQ + 23))),
            // Changed after it was signed.
            forgedEvent,
        )
        val taken = NostrBook.newest(events, projectKey, ::open)!!
        assertEquals(SEQ + 5, taken.seq)
        assertEquals("https://nostr.example/", AddressBook.read(taken.payload, today).code)

        // And over relays on this machine: asked with the filter of the project's key, the newest taken.
        val relays = Relays(events)
        val fetched = runBlocking { NostrBook.fetch(listOf("wss://one.example", "wss://two.example"), projectKey, ::open, { relays }, windowMs = 1_500) }
        assertEquals(SEQ + 5, fetched?.seq)
        assertEquals(setOf("https://one.example/", "https://two.example/"), relays.asked.toSet())
        val filter = NostrBook.filter(projectKey)
        assertEquals(listOf(projectKey), (filter["authors"] as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content })
        assertEquals(listOf(NostrBook.D_TAG), (filter["#d"] as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content })
        assertEquals(30078L, (filter["kinds"] as kotlinx.serialization.json.JsonArray)[0].jsonPrimitive.long)
    }

    // ---- the links that came before a move -----------------------------------------------------------------------

    @Test
    fun `links shared before a move still open, and the new page's too`() {
        val pages = listOf("https://intertune.org/share/", "https://intertune.app/s/")
        val bohemian = YouTubeLink.Video("BSTsnWoslP4", null)
        assertEquals(bohemian, YouTubeLink.parse("https://intertune.org/share/v/BSTsnWoslP4#t=Bohemian%20Rhapsody", pages))
        assertEquals(bohemian, YouTubeLink.parse("https://www.intertune.org/share/#v=BSTsnWoslP4", pages))
        assertEquals(bohemian, YouTubeLink.parse("https://intertune.app/s/v/BSTsnWoslP4", pages))
        assertNull(YouTubeLink.parse("https://intertune.org/s/v/BSTsnWoslP4", pages))
        assertNull(YouTubeLink.parse("https://intertune.org/share/card/BSTsnWoslP4.jpg", pages))
        // A page at the root of its site, beside today's on the same site: the longer folder decides.
        val root = listOf("https://intertune.app/", "https://intertune.app/s/")
        assertEquals(bohemian, YouTubeLink.parse("https://intertune.app/s/v/BSTsnWoslP4", root))
        assertEquals(bohemian, YouTubeLink.parse("https://intertune.app/v/BSTsnWoslP4", root))

        val code = RoomCode.generate()
        val rooms = listOf("https://intertune.org/together/", "https://intertune.app/together/")
        assertEquals(code, RoomCode.parse("https://intertune.org/together/#${code.raw}", rooms))
        assertEquals(code, RoomCode.parse("https://intertune.app/together/#${code.raw}", rooms))
        assertTrue(RoomCode.isInviteLink("https://intertune.org/together/#${code.raw}", rooms))
        assertTrue(!RoomCode.isInviteLink("https://intertune.org/together/#${code.raw}"))
    }

    // ---- the tool and the app hold the same format ---------------------------------------------------------------

    @Test
    fun `the book tools announce makes opens here and reads as today's`() {
        val dir = File("src/test/resources/signed")
        val fixture = Json.parseToJsonElement(File(dir, "test-keys.json").readText()).jsonObject
        val made = listOf(SignedDocument.key(fixture["main"]!!.jsonObject["spki"]!!.jsonPrimitive.content, spare = false))
        val now = fixture["now"]!!.jsonPrimitive.long * 1000 + 3_600_000
        val taken = SignedDocument.open(File(dir, "addresses.json").readText(), SignedDocument.ADDRESSES, made, 0, emptySet(), now)
        assertTrue(taken.toString(), taken is SignedDocument.Accepted)
        // The fixture gives every field as today has it, but the news's and its own hosts (services.properties'), so
        // reading it changes nothing at all.
        val payload = (taken as SignedDocument.Accepted).payload
        assertEquals(today, AddressBook.read(payload, today))
        val fields = Json.parseToJsonElement(payload).jsonObject.keys
        for (field in listOf("update", "releasesApi", "donors", "donorsReadme", "report", "count", "community", "forum", "code", "releases",
            "issues", "donate", "wiki", "translate", "mail", "share", "room", "nostr")) assertTrue("the fixture gives $field", field in fields)
    }
}

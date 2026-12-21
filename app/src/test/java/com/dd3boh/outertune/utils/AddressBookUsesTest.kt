/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Collections

/**
 * Where the app reads the signed address book (AddressBook): the update check asks every place it names at once, a
 * report goes to its relays in turn, and each use reads the book in force, which is loaded at the start and asked for
 * with the news.
 */
class AddressBookUsesTest {

    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    private fun update(code: Int, from: String) =
        UpdateChecker.Update(code, "v$code", "https://$from/page", "https://$from/a-release-$code.apk", 1, "")

    @Test
    fun `the update check asks every API and the signed copies at once`() {
        val asked = Collections.synchronizedList(mutableListOf<String>())
        val started = System.nanoTime()
        val (bodies, signed) = runBlocking {
            askEveryHost(
                listOf("https://api.one.example/latest", "https://api.two.example/latest", "https://api.three.example/latest"),
                { url ->
                    asked += url
                    Thread.sleep(700)
                    if ("two" in url) null else "release of $url"
                },
            ) {
                asked += "signed"
                Thread.sleep(700)
                update(106, "intertune.app")
            }
        }
        val seconds = (System.nanoTime() - started) / 1e9
        assertEquals(setOf("https://api.one.example/latest", "https://api.two.example/latest", "https://api.three.example/latest", "signed"), asked.toSet())
        // In the order of the book, whichever answered first.
        assertEquals(listOf("release of https://api.one.example/latest", null, "release of https://api.three.example/latest"), bodies)
        assertEquals(106, signed?.versionCode)
        // Four hosts that each take 0.7 s cost about 0.7 s together, not 2.8.
        assertTrue("took $seconds s", seconds < 2.0)
    }

    @Test
    fun `a host that fails is no answer, and none at all is said`() {
        val (bodies, signed) = runBlocking { askEveryHost(listOf("https://a.example"), { error("no network") }) { null } }
        assertEquals(listOf(null), bodies)
        assertNull(signed)
        // A book that empties the API list (GitHub gone) asks the signed copies alone.
        val (none, alone) = runBlocking { askEveryHost(emptyList(), { error("never asked") }) { update(105, "intertune.app") } }
        assertTrue(none.isEmpty())
        assertEquals(105, alone?.versionCode)
    }

    @Test
    fun `of the releases the APIs gave, the highest wins, the first on a tie`() {
        val github = update(105, "github.com")
        val codeberg = update(106, "codeberg.org")
        assertEquals(codeberg, newestRelease(listOf(github, null, codeberg)))
        assertEquals(github, newestRelease(listOf(github, update(105, "codeberg.org"))))
        assertNull(newestRelease(listOf(null, null)))
        assertNull(newestRelease(emptyList()))
    }

    @Test
    fun `a report goes to the next relay only when one is not there, never twice`() {
        fun send(vararg outcomes: ReportRelay.Outcome): Pair<ReportRelay.Outcome, List<String>> {
            val tried = mutableListOf<String>()
            val relays = outcomes.indices.map { "https://relay$it.example/api/report" }
            val outcome = ReportRelay.inTurn(relays) { url -> tried += url; outcomes[relays.indexOf(url)] }
            return outcome to tried
        }
        val sent = ReportRelay.Outcome.Sent(12, "https://github.com/x/y/issues/12")
        // Not there: no such name, refused, no such page, a server's error page. The next is asked.
        for (gone in listOf("UnknownHostException", "ConnectException", "SSLHandshakeException", "HTTP 404", "HTTP 502")) {
            val (outcome, tried) = send(ReportRelay.Outcome.Failed(gone), sent)
            assertEquals(gone, sent, outcome)
            assertEquals(2, tried.size)
        }
        // An answer of the relay's own, or a wait cut short: the report may be filed already, so no other relay.
        for (answered in listOf("too many", "too long", "build", "github", "unreadable answer", "SocketTimeoutException", "InterruptedIOException")) {
            val (outcome, tried) = send(ReportRelay.Outcome.Failed(answered), sent)
            assertEquals(answered, ReportRelay.Outcome.Failed(answered), outcome)
            assertEquals(1, tried.size)
        }
        assertEquals(sent to listOf("https://relay0.example/api/report"), send(sent, ReportRelay.Outcome.Held))
        assertEquals(ReportRelay.Outcome.Held, send(ReportRelay.Outcome.Held, sent).first)
        // None there: the last one's word.
        assertEquals(ReportRelay.Outcome.Failed("HTTP 404"), send(ReportRelay.Outcome.Failed("ConnectException"), ReportRelay.Outcome.Failed("HTTP 404")).first)
    }

    @Test
    fun `every use reads the book in force`() {
        val checker = source("utils/UpdateChecker.kt")
        assertTrue(checker.contains("val book = AddressBook.current"))
        assertTrue(checker.contains("askEveryHost(book.releasesApi, ::releaseFrom) { signedLatest(book.update) }"))
        assertTrue(checker.contains("releaseUrl = AddressBook.current.releases,"))
        val donors = source("utils/Donors.kt")
        assertTrue(donors.contains("val github = book.donorsReadme.map { url ->"))
        assertTrue(donors.contains("SignedSources.newest(context, book.donors, SignedDocument.DONORS, SignedDonorsSeqKey)"))
        assertTrue(source("utils/ReportRelay.kt").contains("inTurn(AddressBook.current.report) { url ->"))
        val polls = source("constants/Polls.kt")
        assertTrue(polls.contains("get() = AddressBook.current.news"))
        assertTrue(polls.contains("get() = AddressBook.current.newsLastResort"))
        assertTrue(polls.contains("val COUNT_URL: String get() = AddressBook.current.count"))
        assertTrue(source("utils/ShareLinks.kt").contains("val PAGE: String get() = AddressBook.current.share"))
        assertTrue(source("together/RoomCode.kt").contains("val webLink: String get() = \"\${AddressBook.current.room}#\$raw\""))
        assertTrue(source("utils/YouTubeLink.kt").contains("fun parse(text: String, sharePages: List<String> = AddressBook.sharePages, lists: Boolean = Unreleased.SHARE_PLAYLIST): YouTubeLink? {"))
        val links = source("constants/Links.kt")
        for (line in listOf("val REPO: String get() = AddressBook.current.code", "val ISSUES: String get() = AddressBook.current.issues",
            "val DISCUSSIONS: String get() = AddressBook.current.forum", "val TRANSLATE: String get() = AddressBook.current.translate",
            "val EMAIL: String get() = AddressBook.current.mail")) assertTrue(line, links.contains(line))
        assertTrue(source("constants/WikiLinks.kt").contains("val HOME: String get() = AddressBook.current.wiki"))
        val about = source("ui/screens/settings/AboutScreen.kt")
        assertTrue(about.contains("val code = AddressBook.current.code"))
        assertTrue(about.contains("AddressBook.current.community.forEachIndexed { i, place ->"))
        assertTrue(source("ui/screens/SetupWizard.kt").contains("val code = AddressBook.current.code"))
        assertTrue(source("ui/screens/settings/fragments/PlayerFrag.kt").contains("get() = \"\${com.dd3boh.outertune.constants.Links.ISSUES}/new?labels=head+tracking"))
    }

    @Test
    fun `the book is loaded at the start and asked for with the news, as often`() {
        val app = source("App.kt")
        val verify = app.indexOf("BuiltInKeys.verify(this)")
        val load = app.indexOf("AddressBook.load(this)")
        assertTrue("loaded right after the keys are checked", verify in 0 until load && app.substring(verify, load).count { it == '\n' } <= 2)
        val checker = source("utils/PollChecker.kt")
        // After the rate limit and the offline check, beside the news, never holding it back.
        val rateLimit = checker.indexOf("return@withContext restoreFromCache()\n        }\n\n        // The gist")
        val refresh = checker.indexOf("GlobalScope.launch(Dispatchers.IO) { AddressBook.refresh(context, now) }")
        val news = checker.indexOf("val walk = SignedSources.best(hosts")
        assertTrue(rateLimit in 0 until refresh && refresh < news)
        assertEquals(1, Regex("""AddressBook\.refresh\(""").findAll(checker).count())
        // A key withdrawn takes its book with it.
        assertTrue(source("utils/SignedSources.kt").contains("revoked?.let { AddressBook.withdrawn(context, it) }"))
    }
}

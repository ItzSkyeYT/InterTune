/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.listenbrainz

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Reading what ListenBrainz made for a user (ListenBrainzRecommendations), against its own answers
 * with no network: the addresses, that no token goes, what each answer becomes, and the pace it
 * shares with the listens.
 *
 * The answers in resources/listenbrainz-recs are ListenBrainz's, asked on 23 Nov 2026 of a public
 * account's public endpoints with no token, then cut to their first rows (8 playlists, 12 songs, 60
 * recordings) and the account's name replaced by example_listener. The 204 and 404 answers are put
 * together from the API documentation (users/api/recommendation.html, core.html), not seen live.
 */
class ListenBrainzRecommendationsTest {

    private val app = ListenBrainz.App("InterTune", "0.14.0", "https://github.com/ItzSkyeYT/InterTune")

    private fun answer(name: String) = javaClass.getResource("/listenbrainz-recs/$name")!!.readText()

    private class Sent(val method: HttpMethod, val url: String, val authorization: String?, val userAgent: String?, val body: String, val at: Long)

    private inner class Fixture(private val server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) {
        var now = 0L
        val sleeps = mutableListOf<Long>()
        val sent = mutableListOf<Sent>()
        val gate = Gate(now = { now }, sleep = { sleeps += it; now += it })
        val http = HttpClient(MockEngine { request ->
            sent += Sent(
                method = request.method,
                url = request.url.toString(),
                authorization = request.headers[HttpHeaders.Authorization],
                userAgent = request.headers[HttpHeaders.UserAgent],
                body = (request.body as? TextContent)?.text ?: "",
                at = now,
            )
            server(this, request)
        })
        val lb = ListenBrainzRecommendations(app = app, client = http, gate = gate)
    }

    private fun MockRequestHandleScope.reply(status: HttpStatusCode, body: String, vararg headers: Pair<String, String>) =
        respond(body, status, headersOf(*(listOf(HttpHeaders.ContentType to "application/json") + headers).map { it.first to listOf(it.second) }.toTypedArray()))

    private fun <T> Result<T>.failure(): ListenBrainzException =
        exceptionOrNull() as? ListenBrainzException ?: error("expected a ListenBrainzException, got $this")

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    // The playlists made for someone

    @Test
    fun thePlaylistsMadeForSomeoneAreAskedByTheirNameAloneWithNoToken() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, answer("recommendations.json")) }
        val made = f.lb.playlists("example_listener").getOrThrow()

        val sent = f.sent.single()
        assertEquals(HttpMethod.Get, sent.method)
        assertEquals("https://api.listenbrainz.org/1/user/example_listener/playlists/recommendations", sent.url)
        // Public on ListenBrainz: the token, which opens the whole account, has no reason to go.
        assertNull(sent.authorization)
        assertEquals("InterTune/0.14.0 ( https://github.com/ItzSkyeYT/InterTune )", sent.userAgent)

        assertEquals(8, made.size)
        val daily = made.first()
        assertEquals("b3c266c5-a45c-4c8c-88cf-35a5a39826dd", daily.mbid)
        assertEquals("Daily Jams for example_listener, 2026-11-23 Mon", daily.title)
        assertEquals("daily-jams", daily.kind)
        assertEquals(at("2026-11-22T23:02:57.778Z"), daily.createdAt)
        // Written with no offset, which is UTC.
        assertEquals(at("2026-12-06T23:02:51.268Z"), daily.expiresAt)
        assertEquals(
            listOf("daily-jams", "weekly-exploration", "weekly-jams", "weekly-jams", "weekly-exploration", "top-discoveries-of-2025", "top-missed-recordings-of-2025", "top-discoveries-of-2024"),
            made.map { it.kind },
        )
        // The yearly ones stay: no time to go.
        val yearly = made.single { it.kind == "top-discoveries-of-2025" }
        assertEquals("Top Discoveries of 2025 for example_listener", yearly.title)
        assertNull(yearly.expiresAt)
    }

    @Test
    fun aNameWithASpaceOrASlashStaysOnePartOfTheAddress() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, """{"count":0,"offset":0,"playlist_count":0,"playlists":[]}""") }
        assertEquals(emptyList<Any>(), f.lb.playlists("some one/é").getOrThrow())
        assertEquals("https://api.listenbrainz.org/1/user/some%20one%2F%C3%A9/playlists/recommendations", f.sent.single().url)
        // And no name at all is not asked.
        assertTrue(f.lb.playlists("  ").failure() is ListenBrainzException.Refused)
        assertEquals(1, f.sent.size)
    }

    // A playlist's songs

    @Test
    fun aPlaylistsSongsComeInItsOrderWithTheirArtistsLengthsAndIds() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, answer("daily-jams.json")) }
        val tracks = f.lb.playlist("B3C266C5-A45C-4C8C-88CF-35A5A39826DD").getOrThrow()

        val sent = f.sent.single()
        assertEquals("https://api.listenbrainz.org/1/playlist/b3c266c5-a45c-4c8c-88cf-35a5a39826dd", sent.url)
        assertNull(sent.authorization)

        assertEquals(12, tracks.size)
        val first = tracks.first()
        assertEquals("Particles", first.title)
        assertEquals(listOf("Ólafur Arnalds"), first.artists)
        assertEquals("Island Songs", first.album)
        assertEquals(235_000L, first.durationMs)
        assertEquals("e6c231a6-4e82-47e7-b8e2-8bd5d92b4474", first.mbid)
        // A credit of two is two artists, as the import scores them (each and the first alone).
        assertEquals("Higher Ground", tracks[1].title)
        assertEquals(listOf("ODESZA", "Naomi Wild"), tracks[1].artists)
        assertEquals(listOf("Particles", "Higher Ground", "Cold Earth", "Dayvan Cowboy"), tracks.take(4).map { it.title })
    }

    @Test
    fun aPlaylistWithoutTheArtistsListedTakesItsCreditAndAnOldStyleId() = runBlocking<Unit> {
        // The shape JSPF also allows: one identifier, no extension. Put together, not seen live.
        val f = Fixture {
            reply(HttpStatusCode.OK, """{"playlist":{"title":"x","track":[
                {"title":"Song","creator":"A & B","identifier":"https://musicbrainz.org/recording/9e866291-4231-473f-9e47-f16fb0a607da","duration":null},
                {"title":"","creator":"Nobody"},
                {"title":"No artist"}
            ]}}""")
        }
        val tracks = f.lb.playlist("b3c266c5-a45c-4c8c-88cf-35a5a39826dd").getOrThrow()
        assertEquals(1, tracks.size)
        assertEquals(listOf("A & B"), tracks.single().artists)
        assertEquals("9e866291-4231-473f-9e47-f16fb0a607da", tracks.single().mbid)
        assertNull(tracks.single().durationMs)
    }

    @Test
    fun somethingThatIsNotAPlaylistsIdIsNeverPutInAnAddress() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, answer("daily-jams.json")) }
        assertTrue(f.lb.playlist("../user/someone").failure() is ListenBrainzException.Refused)
        assertTrue(f.sent.isEmpty())
    }

    // The recommended recordings

    @Test
    fun theRecommendedRecordingsComeBestFirstSayingWhichWereNeverHeard() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, answer("cf-recordings.json")) }
        val recommended = f.lb.recordings("example_listener", count = 60).getOrThrow()!!

        assertEquals("https://api.listenbrainz.org/1/cf/recommendation/user/example_listener/recording?count=60", f.sent.single().url)
        assertNull(f.sent.single().authorization)
        // 25 Aug 2026: the model ListenBrainz last made, three months before these were asked.
        assertEquals(1787653608L, recommended.madeAt)
        assertEquals(1000, recommended.total)
        assertEquals(60, recommended.recordings.size)
        assertEquals("5b44c236-cbb0-4e54-a8b1-c344b76e1b8f", recommended.recordings.first().mbid)
        assertEquals(0.08296605944633484, recommended.recordings.first().score, 1e-12)
        assertEquals("2025-10-10T21:01:44.000Z", recommended.recordings.first().lastListened)
        // Most were heard already; three of these sixty never were.
        assertEquals(listOf(27, 28, 44), recommended.recordings.withIndex().filter { it.value.lastListened == null }.map { it.index })
        assertTrue(recommended.recordings.zipWithNext().all { (a, b) -> a.score >= b.score })
    }

    @Test
    fun noRecommendationsYetIsAnAnswerNotAFailure() = runBlocking<Unit> {
        // "204 No Content – Recommendations for the user haven't been generated, empty response will be returned"
        val f = Fixture { respond("", HttpStatusCode.NoContent) }
        val recommended = f.lb.recordings("newcomer")
        assertTrue(recommended.isSuccess)
        assertNull(recommended.getOrThrow())
    }

    @Test
    fun aCountIsKeptWithinWhatListenBrainzGives() = runBlocking<Unit> {
        val f = Fixture { respond("", HttpStatusCode.NoContent) }
        f.lb.recordings("someone", count = 5000)
        f.lb.recordings("someone", count = 0)
        assertEquals(listOf("count=1000", "count=1"), f.sent.map { it.url.substringAfter("?") })
    }

    // Their names

    @Test
    fun namesAreAskedInOnePostWithTheArtistsAndNothingElse() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, answer("metadata.json")) }
        val ids = listOf(
            "3f483b9f-ce72-431e-b0f3-b1042459d462", "DB66924F-49EE-4D86-B565-2D86B82FED2D",
            "4a8392cc-1594-41ab-88fe-2437663668ed", "5b44c236-cbb0-4e54-a8b1-c344b76e1b8f",
            "not an id", "3f483b9f-ce72-431e-b0f3-b1042459d462",
        )
        val names = f.lb.names(ids).getOrThrow()

        val sent = f.sent.single()
        assertEquals(HttpMethod.Post, sent.method)
        // With its last slash: the address ListenBrainz gives, which a redirect would not carry a POST to.
        assertEquals("https://api.listenbrainz.org/1/metadata/recording/", sent.url)
        assertNull(sent.authorization)
        assertEquals(
            """{"recording_mbids":["3f483b9f-ce72-431e-b0f3-b1042459d462","db66924f-49ee-4d86-b565-2d86b82fed2d","4a8392cc-1594-41ab-88fe-2437663668ed","5b44c236-cbb0-4e54-a8b1-c344b76e1b8f"],"inc":"artist"}""",
            sent.body,
        )

        assertEquals(4, names.size)
        val japan = names.getValue("db66924f-49ee-4d86-b565-2d86b82fed2d")
        assertEquals("Japan (Satin Jackets remix)", japan.title)
        assertEquals(listOf("Tycho", "Saint Sinner"), japan.artists)
        assertEquals(237_419L, japan.durationMs)
        assertEquals("The Shape of Memory", names.getValue("3f483b9f-ce72-431e-b0f3-b1042459d462").title)
    }

    @Test
    fun nothingToNameIsNoRequest() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.OK, "{}") }
        assertEquals(emptyMap<String, Any>(), f.lb.names(listOf("not an id")).getOrThrow())
        assertTrue(f.sent.isEmpty())
    }

    // Failures

    @Test
    fun aUserItDoesNotKnowIsAFailureToTryAgainLater() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.NotFound, """{"code":404,"error":"Cannot find user: nobody"}""") }
        val failure = f.lb.playlists("nobody").failure()
        assertTrue(failure is ListenBrainzException.Unavailable)
        assertEquals(404, (failure as ListenBrainzException.Unavailable).status)
        assertEquals("Cannot find user: nobody", failure.message)
    }

    @Test
    fun anAnswerOfAnotherShapeIsNoAnswerNeverACrash() = runBlocking<Unit> {
        for (body in listOf("<html>busy</html>", """{"playlists":"none"}""", "[]", """{"payload":{}}""")) {
            val f = Fixture { reply(HttpStatusCode.OK, body) }
            assertTrue(body, f.lb.playlists("someone").failure() is ListenBrainzException.Unavailable)
            assertTrue(body, f.lb.recordings("someone").failure() is ListenBrainzException.Unavailable)
            assertTrue(body, f.lb.playlist("b3c266c5-a45c-4c8c-88cf-35a5a39826dd").failure() is ListenBrainzException.Unavailable)
        }
    }

    @Test
    fun aRefusalForTooManyRequestsSaysHowLongToWait() = runBlocking<Unit> {
        val f = Fixture { reply(HttpStatusCode.TooManyRequests, """{"code":429,"error":"Too many requests"}""", "X-RateLimit-Remaining" to "0", "X-RateLimit-Reset-In" to "7") }
        val failure = f.lb.playlists("someone").failure()
        assertTrue(failure is ListenBrainzException.RateLimited)
        assertEquals(7_000L, (failure as ListenBrainzException.RateLimited).retryAfterMs)
    }

    // The pace

    @Test
    fun theReadsWaitTheirTurnWithTheListensOneASecondAndASpentWindowOut() = runBlocking<Unit> {
        var answered = 0
        val f = Fixture { request ->
            answered++
            when {
                request.url.encodedPath.endsWith("validate-token") ->
                    reply(HttpStatusCode.OK, """{"code":200,"message":"Token valid.","valid":true,"user_name":"example_listener"}""", "X-RateLimit-Remaining" to "0", "X-RateLimit-Reset-In" to "5")
                else -> reply(HttpStatusCode.OK, answer("recommendations.json"), "X-RateLimit-Remaining" to "28", "X-RateLimit-Reset-In" to "9")
            }
        }
        // The listens' client and this one at the same gate, as the app has them (Gate.shared).
        val listens = ListenBrainz(app = app, client = f.http, gate = f.gate)
        listens.validateToken("b5d5a3e2-7f41-4c2e-9a1d-3c6f0e8d4a71").getOrThrow()
        f.lb.playlists("example_listener").getOrThrow()
        f.lb.playlists("example_listener").getOrThrow()
        assertEquals(3, answered)
        // The window the token check spent is waited out, then a second between requests.
        assertEquals(listOf(5_000L, 1_000L), f.sleeps)
        assertEquals(listOf(0L, 5_000L, 6_000L), f.sent.map { it.at })
    }

    // Times

    @Test
    fun timesAreReadWithTheirOffsetOrAsUtcWithout() {
        assertEquals(at("2026-11-22T23:02:57.778Z"), RecommendationsJson.instant("2026-11-22T23:02:57.778110+00:00"))
        assertEquals(at("2026-08-23T20:07:21.126Z"), RecommendationsJson.instant("2026-08-23T22:07:21.126678+02:00"))
        assertEquals(at("2026-12-06T23:02:51.268Z"), RecommendationsJson.instant("2026-12-06T23:02:51.268054"))
        assertNull(RecommendationsJson.instant("next Monday"))
        assertNull(RecommendationsJson.instant(null))
    }
}

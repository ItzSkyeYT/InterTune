/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.net.ConnectivityManager
import androidx.media3.common.PlaybackException
import com.dd3boh.outertune.constants.AudioQuality
import com.dd3boh.outertune.constants.PlaybackAuthMode
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.Recovery
import com.dd3boh.outertune.utils.StreamOrder.Memory
import com.dd3boh.outertune.utils.cipher.ChallengeSolver
import com.dd3boh.outertune.utils.cipher.PlayerScript
import com.dd3boh.outertune.utils.potoken.PoTokenResult
import com.zionhuang.innertube.AddressPolicy
import com.zionhuang.innertube.PlayerAnswers
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.ResponseContext
import com.zionhuang.innertube.models.Thumbnails
import com.zionhuang.innertube.models.YouTubeClient
import com.zionhuang.innertube.models.response.PlayerResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The player's own walk of the chain, with answers written here in place of YouTube's.
 *
 * StreamOrderTest says which client is asked first. This runs the walk itself, the code a song
 * goes through, for the cases that cannot be had on a phone on demand: the client that served the
 * last song refusing this one, no network, an app without a visitorData. Signed out, but for the
 * one test that says otherwise. The signature timestamp and the po tokens that the account's
 * client and a web client are asked with come from here too, as the answers do: the real ones
 * are a request to YouTube and a WebView.
 */
/** A /player request that never answers. */
private object Hang

/**
 * [answer] as YouTube's text carries it, with the SABR streaming address an OK answer of VISIONOS
 * has and our model does not read: what PlayerAnswers keeps for a start over SABR.
 */
private fun sabrText(answer: PlayerResponse): String {
    val tree = Json.encodeToJsonElement(PlayerResponse.serializer(), answer).jsonObject
    val streaming = tree["streamingData"] as? JsonObject ?: return tree.toString()
    val withSabr = JsonObject(streaming + ("serverAbrStreamingUrl" to JsonPrimitive("https://rr1---sn-test.googlevideo.com/videoplayback?sabr=1")))
    return JsonObject(tree + ("streamingData" to withSabr)).toString()
}

class ChainWalkTest {
    /** Synthetic, in the shape YouTube issues them. */
    private val visitor = "CgtURVNUVklTSVRPUiiA98TVBjIECgJGUg%3D%3D"
    private val newVisitor = "CgtORVdWSVNJVE9SWSiA98TVBjIECgJGUg%3D%3D"

    /** What the account's po tokens are made for when YouTube.dataSyncId is "ACCOUNT-DATASYNC-ID": the id as YouTube Music's page writes it (#419). */
    private val accountSession = "ACCOUNT-DATASYNC-ID||"

    private val bot = "Sign in to confirm you’re not a bot"

    /** The main client's refusal as a phone set to French gets it, which the throttle does not read. */
    private val botInFrench = "Connectez-vous pour confirmer que vous n’êtes pas un robot"

    private val stored = mutableListOf<String>()
    private val adopted = mutableListOf<String>()

    /** Never asked anything that matters here: a framework object whose methods all answer false or null. */
    private val connectivity: ConnectivityManager = run {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, ConnectivityManager::class.java) as ConnectivityManager
    }

    @Before
    fun fresh() {
        YouTube.cookie = null
        YouTube.dataSyncId = null
        YouTube.visitorData = visitor
        YTPlayerUtils.authMode = PlaybackAuthMode.WHEN_REFUSED
        // The chain as it was without VISIONOS's other identities, which the tests that are about them put in.
        YTPlayerUtils.identitiesInChain = false
        // The web client's video stream as the debug build has it, which the tests run as: on.
        YTPlayerUtils.videoStreamInChain = Unreleased.WEB_VIDEO_STREAM
        YTPlayerUtils.askWebClientFirst = false
        YTPlayerUtils.forgetWhatTheTrialLearned()
        YTPlayerUtils.streamMemory = Memory()
        YTPlayerUtils.onStreamMemoryChanged = { stored += it }
        YTPlayerUtils.onVisitorDataFound = { adopted += it }
        YTPlayerUtils.onLateRefusal = { id, client, _ -> lateRefusals += "$id $client" }
        RouteTimes.reset()
        RemoteRoutes.current = null
        HedgeBudget.shared = HedgeBudget()
        YTPlayerUtils.forgetWarming()
        YTPlayerUtils.forgetGoneInARow()
        NetworkPace.forget()
    }

    /** The probe's own clock, put back after each test that moves it. */
    private val realProbeClock = YTPlayerUtils.probeClock

    /** What the checks that answered after the walk went on reported: "video client". */
    private val lateRefusals = java.util.Collections.synchronizedList(mutableListOf<String>())

    @After
    fun leaveNothingBehind() {
        YTPlayerUtils.probeClock = realProbeClock
        YouTube.cookie = null
        YouTube.dataSyncId = null
        YouTube.visitorData = null
        YTPlayerUtils.authMode = PlaybackAuthMode.WHEN_REFUSED
        YTPlayerUtils.identitiesInChain = Unreleased.VISIONOS_IDENTITIES
        YTPlayerUtils.videoStreamInChain = Unreleased.WEB_VIDEO_STREAM
        YTPlayerUtils.askWebClientFirst = false
        YTPlayerUtils.forgetWhatTheTrialLearned()
        YTPlayerUtils.streamMemory = Memory()
        YTPlayerUtils.onStreamMemoryChanged = null
        YTPlayerUtils.onVisitorDataFound = null
        YTPlayerUtils.onLateRefusal = null
        RouteTimes.reset()
        RemoteRoutes.current = null
        YTPlayerUtils.forgetGoneInARow()
        YTPlayerUtils.forgetWarming()
        NetworkPace.forget()
        Throttle.clear("the test is over")
    }

    /**
     * What the clients say, each in turn and the last one again after that, and what each one's url
     * gets: by the client its host names, or by [headOf] when a test has to see the whole address.
     *
     * [playerScript] and [solver] are the experiment's. A walk without the experiment has neither,
     * and fails if it asks for one: that is what holds it to "exactly as before".
     */
    private class Script(
        private val says: Map<String, List<Any>>,
        private val heads: Map<String, Int?> = emptyMap(),
        private val headOf: ((String) -> Int?)? = null,
        private val playerScript: PlayerScript? = null,
        private val scriptWanted: Boolean = playerScript != null,
        private val solver: (suspend (List<String>, List<String>) -> ChallengeSolver.Solved)? = null,
        /** Whether the build has the solver's files. Without them the web client is not in the chain, as in every walk before it was. */
        private val canSolve: Boolean = false,
        /** How long each client's check takes to answer, by the client its host names. */
        private val headTakes: Map<String, Long> = emptyMap(),
        /** How long each client's n step takes, by the client its host names. */
        private val decipherTakes: Map<String, Long> = emptyMap(),
        /** The same, on a thread of its own that nothing can stop, as NewPipe's fetch runs in the app. */
        private val decipherBlocks: Map<String, Long> = emptyMap(),
        /** How each client's n step fails, by the client its host names. */
        private val decipherFails: Map<String, Throwable> = emptyMap(),
        /** Whether the network in use costs data. */
        private val metered: Boolean = false,
        /**
         * The clients whose answers are kept for a start over SABR, as YouTube.player keeps them:
         * none unless a test says so, so that every other walk ends as it always did.
         */
        private val sabrFrom: Set<String> = emptySet(),
        /** False: SabrOver makes no start, as while YouTube has turned down the song's last two (SabrStarts.restsUntil). */
        private val sabrGives: Boolean = true,
        /** The sessions whose po tokens the page fails to make. */
        private val noTokensFor: Set<String> = emptySet(),
        /** The session's token by the session it is made for, where a test tells them apart (#419). Any other session gets [SESSION_TOKEN]. */
        private val sessionTokens: Map<String, String> = emptyMap(),
    ) : YTPlayerUtils.Wire {
        /** The answers kept for a start over SABR, this walk's and any a test put there before it. */
        val answers = PlayerAnswers()

        override fun answers(): PlayerAnswers = answers

        /** A start over SABR asked for: the answer it is made from, the stream, the song it is paced by, and whether for a download. */
        class SabrAsked(val answer: PlayerAnswers.Answer, val data: YTPlayerUtils.PlaybackData, val clockId: String, val forDownload: Boolean)

        val sabrAsked = mutableListOf<SabrAsked>()

        override fun overSabr(answer: PlayerAnswers.Answer, data: YTPlayerUtils.PlaybackData, clockId: String, forDownload: Boolean): YTPlayerUtils.PlaybackData? {
            sabrAsked += SabrAsked(answer, data, clockId, forDownload)
            if (!sabrGives) return null
            return data.copy(streamUrl = "sabr://${answer.videoId}?itag=${data.format.itag}&lmt=0")
        }
        /** Every n step started, by the client its host names. */
        val deciphered = java.util.Collections.synchronizedList(mutableListOf<String>())

        /** An app client's address as it came: none in these tests carries a cipher, and an n is left as it is. */
        override suspend fun decipher(format: PlayerResponse.StreamingData.Format, videoId: String): String? {
            val url = format.url ?: return null
            val host = url.substringAfter("://").substringBefore('.')
            deciphered += host
            decipherFails[host]?.let { throw it }
            decipherBlocks[host]?.let { ms ->
                return kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).async { Thread.sleep(ms); url }.await()
            }
            decipherTakes[host]?.let { delay(it) }
            return url
        }

        val askedOf = mutableListOf<String>()

        /** The second tries on a new connection, by client name. */
        val freshTries = java.util.Collections.synchronizedList(mutableListOf<String>())

        /** Every address a check was made of, in order. */
        val checked = mutableListOf<String>()

        /** How often the solver was asked, and with what. */
        val solved = mutableListOf<Pair<List<String>, List<String>>>()

        /** What each client's request carried, for the ones that got any: the signature timestamp and the player po token. */
        val timestamps = mutableMapOf<String, Int>()
        val playerTokens = mutableMapOf<String, String>()

        /** The version each client was asked under, and which of them were asked as YouTube Music's own page asks. */
        val versions = mutableMapOf<String, String>()
        val askedAsWebPage = mutableListOf<String>()

        /** Every wait the experiment made between two tries of its address. Nothing is waited here. */
        val paused = mutableListOf<Long>()

        /** Whether each client asked could have carried the account, and what the po tokens were made for. */
        val couldCarryTheAccount = mutableMapOf<String, Boolean>()
        val tokensMadeFor = mutableListOf<String?>()

        /** The same, ask by ask: one client name can be asked twice, as a visitor and as the account. */
        val carriedInOrder = mutableListOf<Pair<String, Boolean>>()
        private val turn = mutableMapOf<String, Int>()

        override suspend fun player(
            videoId: String,
            playlistId: String?,
            client: YouTubeClient,
            signatureTimestamp: Int?,
            webPlayerPot: String?,
            hlOverride: String?,
            policy: AddressPolicy?,
            asNewVisitor: Boolean,
            asWebPage: Boolean,
            fresh: Boolean,
        ): Result<PlayerResponse> {
            if (fresh) freshTries += client.clientName
            // An identity of VISIONOS under the name the chain gives it: to YouTube both are VISIONOS.
            val own = when (client) {
                YouTubeClient.VISIONOS_1_04 -> "VISIONOS_104"
                YouTubeClient.VISIONOS_SAFARI -> "VISIONOS_SAFARI"
                else -> client.clientName
            }
            val name = if (asNewVisitor) "$own as a new visitor" else own
            askedOf += name
            signatureTimestamp?.let { timestamps[name] = it }
            webPlayerPot?.let { playerTokens[name] = it }
            versions[name] = client.clientVersion
            couldCarryTheAccount[name] = client.loginSupported
            carriedInOrder += name to client.loginSupported
            if (client.clientName == "WEB_REMIX") webRequestOut.countDown()
            if (asWebPage) askedAsWebPage += name
            val lines = says[name] ?: error("$name was not expected to be asked")
            val at = turn.getOrDefault(name, 0)
            turn[name] = at + 1
            var said = lines[minOf(at, lines.lastIndex)]
            if (said === Hang) awaitCancellation()
            if (said is Late) {
                delay(said.ms)
                said = said.answer
            }
            if (said is PlayerResponse && own in sabrFrom) answers.put(PlayerAnswers.Answer(videoId, client, sabrText(said)))
            return when (said) {
                is Throwable -> Result.failure(said)
                else -> Result.success(said as PlayerResponse)
            }
        }

        /** Every address checked with the longer try a network taken for slow gets, in order. */
        val patientChecks = java.util.Collections.synchronizedList(mutableListOf<String>())

        override suspend fun head(url: String, patient: Boolean): Int? {
            checked += url
            if (patient) patientChecks += url
            val client = url.substringAfter("://").substringBefore('.')
            headTakes[client]?.let { delay(it) }
            headOf?.let { return it(url) }
            return if (client in heads) heads[client] else 200
        }

        /** The length each address's HEAD gives, by the address: none unless a test says. Only the web client's video stream's is read. */
        var lengthOf: (String) -> Long? = { null }

        override suspend fun headAndLength(url: String, patient: Boolean): YTPlayerUtils.Head? =
            head(url, patient)?.let { YTPlayerUtils.Head(it, lengthOf(url)) }

        /** A read from far in gets what the check got, unless a test says otherwise. */
        var readsPast: ((String) -> Int?)? = null

        /** The same by where the read starts as well, for a test where that decides (#420). Asked before [readsPast]. */
        var readsAt: ((String, Long) -> Int?)? = null
        val readPastOf = mutableListOf<String>()
        val readFrom = mutableListOf<Long>()

        override suspend fun pause(ms: Long) {
            paused += ms
        }

        override fun cpn(): String = CPN

        override fun readPast(url: String, from: Long): Int? {
            readPastOf += url
            readFrom += from
            readsAt?.let { return it(url, from) }
            readsPast?.let { return it(url) }
            headOf?.let { return it(url) }
            val client = url.substringAfter("://").substringBefore('.')
            return if (client in heads) heads[client] else 200
        }

        /** How often the player script was asked for. Counted here, since the walk takes a failure to get one for there being none. */
        var scriptsAskedFor = 0

        override suspend fun playerScript(): PlayerScript? {
            scriptsAskedFor++
            check(scriptWanted) { "the player script was not expected to be asked for" }
            return playerScript
        }

        override suspend fun solve(script: PlayerScript, signatures: List<String>, ns: List<String>): ChallengeSolver.Solved {
            assertSame("solved against the script the request's timestamp came from", playerScript, script)
            solved += signatures to ns
            return (solver ?: error("the solver was not expected to be asked"))(signatures, ns)
        }

        override fun canSolve(): Boolean = canSolve

        /** How often the solver was started ahead of the web client's turn. */
        var warmed = 0

        override fun warmSolver() {
            warmed++
        }

        /** How often the web client was got ready because VISIONOS rests or comes after it. */
        var webWarmed = 0

        /** How often the idle connections were let go after a cut. */
        var cuts = 0

        override fun connectionsCut() {
            cuts++
        }

        override fun warmWeb() {
            webWarmed++
        }

        override fun metered(connectivityManager: ConnectivityManager): Boolean = metered

        override fun signatureTimestamp(videoId: String): Int? = TIMESTAMP

        /**
         * Whether each making of the po tokens saw the web client's request go out before it was
         * done. It waits for that a moment: made before the request, as they once were, it waits
         * in vain and says so here.
         */
        val tokensSawTheRequest = mutableListOf<Boolean>()
        private val webRequestOut = CountDownLatch(1)

        override fun poTokens(videoId: String, sessionId: String?): PoTokenResult? {
            tokensSawTheRequest += webRequestOut.await(2, TimeUnit.SECONDS)
            tokensMadeFor += sessionId
            // As the app's own wire: none for no session (getWebClientPoTokenOrNull), and none
            // where a test has the page fail.
            if (sessionId == null || sessionId in noTokensFor) return null
            return PoTokenResult(VIDEO_TOKEN, sessionTokens[sessionId] ?: SESSION_TOKEN)
        }

        companion object {
            /** What NewPipeExtractor reads, for the account's client. */
            const val TIMESTAMP = 20_375
            const val VIDEO_TOKEN = "token-made-for-the-video"
            const val SESSION_TOKEN = "token-made-for-the-session"
            const val CPN = "0123456789abcdef"
        }
    }

    private fun refused(reason: String, status: String = "LOGIN_REQUIRED", carrying: String? = visitor) = PlayerResponse(
        responseContext = ResponseContext(visitorData = carrying, serviceTrackingParams = null),
        playabilityStatus = PlayerResponse.PlayabilityStatus(status, reason),
        playerConfig = null,
        streamingData = null,
        videoDetails = null,
        playbackTracking = null,
    )

    /** A playable answer whose stream url names [client], so [Script.head] knows whose it is. */
    private fun playable(client: String, loudness: Double, seconds: String) = PlayerResponse(
        responseContext = ResponseContext(visitorData = visitor, serviceTrackingParams = null),
        playabilityStatus = PlayerResponse.PlayabilityStatus("OK", null),
        playerConfig = PlayerResponse.PlayerConfig(PlayerResponse.PlayerConfig.AudioConfig(loudnessDb = loudness, perceptualLoudnessDb = null)),
        streamingData = PlayerResponse.StreamingData(
            formats = null,
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.Format(
                    itag = 251, url = "https://$client.example/videoplayback?itag=251", mimeType = "audio/webm; codecs=\"opus\"",
                    bitrate = 140_000, width = null, height = null, contentLength = 3_000_000, quality = "tiny", fps = null,
                    qualityLabel = null, averageBitrate = null, audioQuality = null, approxDurationMs = null,
                    audioSampleRate = 48_000, audioChannels = 2, loudnessDb = null, lastModified = null, signatureCipher = null,
                )
            ),
            expiresInSeconds = 21_540,
        ),
        videoDetails = PlayerResponse.VideoDetails(
            videoId = "TESTVIDEO01", title = "A song", author = "Somebody", channelId = "UCtest", lengthSeconds = seconds,
            musicVideoType = null, viewCount = "1", thumbnail = Thumbnails(emptyList()),
        ),
        playbackTracking = null,
    )

    /** [answer] with an n in every address, which NewPipe's step has to work out from the player script. */
    private fun withN(answer: PlayerResponse) = answer.copy(
        streamingData = answer.streamingData?.let { data -> data.copy(adaptiveFormats = data.adaptiveFormats.map { it.copy(url = it.url + "&n=Zx9qLmNoPqRs") }) },
    )

    /** ktor's 5xx, made without its constructor, which wants a live response. Only its type is read. */
    private fun serverError(): Throwable {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, io.ktor.client.plugins.ServerResponseException::class.java) as Throwable
    }

    /** [answer] with every address taken out of it, which is what a client that only streams over SABR gives. */
    private fun withoutAddress(answer: PlayerResponse) = answer.copy(
        streamingData = answer.streamingData?.let { data -> data.copy(adaptiveFormats = data.adaptiveFormats.map { it.copy(url = null) }) },
    )


    /** An answer that comes after [ms]. */
    private class Late(val ms: Long, val answer: Any)

    private fun walk(script: Script) = walkSong("TESTVIDEO01", script)

    private fun walkSong(videoId: String, script: Script) = runBlocking {
        YTPlayerUtils.playerResponseForPlayback(videoId, null, AudioQuality.HIGH, connectivity, script)
    }

    private fun remembering(worked: String, vararg refused: String) {
        val now = System.currentTimeMillis()
        YTPlayerUtils.streamMemory = Memory(worked, refused.associateWith { now - 60_000 })
    }

    /** 8 Oct 2026 as every phone saw it. */
    private val today = mapOf(
        "ANDROID_VR" to listOf(refused(bot)),
        "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
    )

    @Test
    fun `with nothing remembered the chain is walked as written, and what it found is kept`() {
        val script = Script(today)
        val data = walk(script).getOrThrow()

        assertEquals(listOf("ANDROID_VR", "VISIONOS"), script.askedOf)
        assertEquals("ANDROID_VR LOGIN_REQUIRED, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertTrue(data.validated)
        assertEquals("VISIONOS", YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("ANDROID_VR"), YTPlayerUtils.streamMemory.refusedAt.keys)
        assertEquals(1, stored.size)
        assertEquals(YTPlayerUtils.streamMemory, StreamOrder.decode(stored.single()))
    }

    @Test
    fun `the next song is asked of the client that served, and of nobody else`() {
        walk(Script(today)).getOrThrow()
        stored.clear()
        val script = Script(today)
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS"), script.askedOf)
        assertEquals("VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertEquals("VISIONOS", YTPlayerUtils.lastStreamClient)
        // Everything the song needs is in the one answer: the main client was never asked.
        assertEquals(5.0, data.audioConfig?.effectiveLoudnessDb)
        assertEquals("200", data.videoDetails?.lengthSeconds)
        assertNull(data.playbackTracking)
        assertEquals("nothing changed, so nothing is stored", emptyList<String>(), stored)
    }

    @Test
    fun `when the client that served is refused the others are asked as written, and the one that serves is kept`() {
        remembering("VISIONOS", "ANDROID_VR")
        // The day it turns round: VISIONOS's url fails its check and ANDROID_VR plays again.
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201")),
            ),
            heads = mapOf("VISIONOS" to 403),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR"), script.askedOf)
        assertEquals("VISIONOS OK, HEAD 403, ANDROID_VR OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://ANDROID_VR.example/"))
        // The main client was asked and its answer carries them, so its numbers are the ones used.
        assertEquals(3.0, data.audioConfig?.effectiveLoudnessDb)
        assertEquals("201", data.videoDetails?.lengthSeconds)
        assertEquals("ANDROID_VR", YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("VISIONOS"), YTPlayerUtils.streamMemory.refusedAt.keys)
        // And the song after it starts with ANDROID_VR, which is the chain as written.
        val next = Script(mapOf("ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201"))))
        walk(next).getOrThrow()
        assertEquals(listOf("ANDROID_VR"), next.askedOf)
    }

    @Test
    fun `a song no client can play is asked of every one of them, and changes nothing about who is first`() {
        remembering("VISIONOS", "ANDROID_VR")
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val script = Script(mapOf("VISIONOS" to listOf(gone), "ANDROID_VR" to listOf(refused(botInFrench)), "IOS" to listOf(gone)))
        val result = walk(script)

        assertTrue(result.isFailure)
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS"), script.askedOf)
        assertEquals("VISIONOS UNPLAYABLE, ANDROID_VR LOGIN_REQUIRED, IOS UNPLAYABLE", YTPlayerUtils.lastStreamTrail)
        assertEquals("This video is not available", result.exceptionOrNull()?.message)
        assertEquals("VISIONOS", YTPlayerUtils.streamMemory.worked)
        val next = Script(today)
        walk(next).getOrThrow()
        assertEquals(listOf("VISIONOS"), next.askedOf)
    }

    @Test
    fun `offline the first request fails the song at once, as the main client's always did`() {
        remembering("VISIONOS", "ANDROID_VR")
        val before = YTPlayerUtils.streamMemory
        val noNetwork = UnknownHostException("Unable to resolve host")
        val result = walk(Script(mapOf("VISIONOS" to listOf(noNetwork))))

        assertSame(noNetwork, result.exceptionOrNull())
        assertEquals("VISIONOS no answer", YTPlayerUtils.lastStreamTrail)
        assertEquals("a client the network never reached is not remembered as refused", before, YTPlayerUtils.streamMemory)
        // With nothing remembered the first request is the main client's, and it ends the same way.
        YTPlayerUtils.streamMemory = Memory()
        val script = Script(mapOf("ANDROID_VR" to listOf(noNetwork)))
        assertSame(noNetwork, walk(script).exceptionOrNull())
        assertEquals(listOf("ANDROID_VR"), script.askedOf)
    }

    @Test
    fun `with no stream check answered VISIONOS's address goes to the player unchecked, and IOS is never asked`() {
        remembering("VISIONOS", "ANDROID_VR")
        // 8 Oct 2026 on the emulator, with every connection to a stream refused while YouTube
        // itself still answered. It used to walk on to IOS and play its address, which stops at
        // 512 KB; VISIONOS's plays to the end when it plays at all.
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("VISIONOS" to null, "IOS" to null),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS"), script.askedOf)
        assertEquals("VISIONOS OK, HEAD failed, played unchecked", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertFalse(data.validated)
        // A check that could not be made says nothing of the client, so VISIONOS is still first.
        assertEquals("VISIONOS", YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("ANDROID_VR"), YTPlayerUtils.streamMemory.refusedAt.keys)
        val next = Script(today)
        val after = walk(next).getOrThrow()
        assertEquals(listOf("VISIONOS"), next.askedOf)
        assertTrue(after.validated)
    }

    @Test
    fun `a check that hangs costs the song a few seconds, not a walk of the chain`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.headWaitMs = 100
        val script = Script(
            says = mapOf("VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
            headTakes = mapOf("VISIONOS" to 2_000L),
        )
        val started = System.nanoTime()
        val data = walk(script).getOrThrow()
        val tookMs = (System.nanoTime() - started) / 1_000_000

        assertTrue("waited the check's 100 ms, not its 2 s: took $tookMs ms", tookMs < 1_500)
        assertEquals(listOf("VISIONOS"), script.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertFalse(data.validated)
        assertEquals("VISIONOS OK, HEAD failed, played unchecked", YTPlayerUtils.lastStreamTrail)
    }

    @Test
    fun `IOS's address is never played unchecked, and with VISIONOS refused the song fails as before`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.headWaitMs = 100
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR as a new visitor" to listOf(refused(botInFrench, carrying = newVisitor)),
            ),
            heads = mapOf("VISIONOS" to 403),
            headTakes = mapOf("IOS" to 2_000L),
        )
        val result = walk(script)

        assertEquals("YouTube refused the stream (HTTP 403)", result.exceptionOrNull()?.message)
        assertTrue(lateRefusals.isEmpty())
    }

    @Test
    fun `an app client's check that never answers, with nothing refused, fails the song as a timeout to try again`() {
        // IOS served the last song; VISIONOS calls this one gone in words that are not the song's own.
        remembering("IOS", "ANDROID_VR", "VISIONOS")
        val script = Script(
            says = mapOf(
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "VISIONOS" to listOf(refused("This video is not available", status = "UNPLAYABLE")),
            ),
            heads = mapOf("IOS" to null),
        )
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is StepTimedOut)
        assertTrue("a timeout to MusicService, as it always mapped them", failure is java.net.SocketTimeoutException)
    }

    @Test
    fun `a check that answers 403 after the walk went on forgets the address, once, and a late 200 says nothing`() {
        RouteTimes.headWaitMs = 50
        for ((late, told) in listOf(403 to listOf("TESTVIDEO01 VISIONOS"), 200 to emptyList())) {
            lateRefusals.clear()
            remembering("VISIONOS", "ANDROID_VR")
            val script = Script(
                says = mapOf("VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
                heads = mapOf("VISIONOS" to late),
                headTakes = mapOf("VISIONOS" to 300L),
            )
            assertFalse(walk(script).getOrThrow().validated)
            val until = System.nanoTime() + 3_000_000_000L
            while (lateRefusals.size < told.size && System.nanoTime() < until) Thread.sleep(20)
            Thread.sleep(400)
            assertEquals("late $late", told, lateRefusals.toList())
            assertEquals("a late refusal is a strike", if (late == 403) 1 else null, YTPlayerUtils.streamMemory.strikes["VISIONOS"])
        }
    }

    @Test
    fun `a late refusal of a stand-in's address names the song the player asked for`() {
        RouteTimes.headWaitMs = 50
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf("VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
            heads = mapOf("VISIONOS" to 403),
            headTakes = mapOf("VISIONOS" to 300L),
        )
        // The player asked for ASKEDSONG01; the walk is for the other upload standing in for it.
        val data = runBlocking(YTPlayerUtils.RouteWish("ASKEDSONG01", emptySet(), null)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.getOrThrow()
        assertFalse(data.validated)
        val until = System.nanoTime() + 3_000_000_000L
        while (lateRefusals.isEmpty() && System.nanoTime() < until) Thread.sleep(20)
        assertEquals("the address is kept under the asked-for id, and only that one is forgotten", listOf("ASKEDSONG01 VISIONOS"), lateRefusals.toList())
    }

    @Test
    fun `a first client whose request never answers costs the song its limit, and the next client serves`() {
        // 20 Oct 2026: VISIONOS's /player hung 30 s on a dropped connection and the song stopped.
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerCapMs = 150
        val script = Script(
            mapOf("VISIONOS" to listOf(Hang), "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201"))),
        )
        val started = System.nanoTime()
        val data = walk(script).getOrThrow()
        val tookMs = (System.nanoTime() - started) / 1_000_000

        assertTrue("given up after its 150 ms: took $tookMs ms", tookMs < 2_000)
        assertEquals(listOf("VISIONOS", "ANDROID_VR"), script.askedOf)
        assertEquals("VISIONOS no answer, ANDROID_VR OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://ANDROID_VR.example/"))
        assertFalse("our own cut is not YouTube's word", Throttle.isBlocked)
        assertFalse("nor a refusal of VISIONOS", "VISIONOS" in YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `two clients in a row that do not answer make the walk patient with the rest`() {
        YTPlayerUtils.identitiesInChain = true
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerCapMs = 120
        RouteTimes.playerSlowCapMs = 1_000
        // VISIONOS_104 answers at 1.5 times the short limit: only a patient walk hears it.
        val script = Script(
            mapOf(
                "VISIONOS" to listOf(Hang),
                "ANDROID_VR" to listOf(Hang),
                "VISIONOS_104" to listOf(Late(180, playable("VISIONOS_104", loudness = 5.0, seconds = "200"))),
            ),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "VISIONOS_104"), script.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS_104.example/"))
    }

    @Test
    fun `an n step that does not answer costs its client the song, and the next is asked`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.decipherWaitMs = 100
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201")),
            ),
            decipherTakes = mapOf("VISIONOS" to 3_000L),
        )
        val started = System.nanoTime()
        val data = walk(script).getOrThrow()
        val tookMs = (System.nanoTime() - started) / 1_000_000

        assertTrue("took $tookMs ms", tookMs < 2_000)
        assertEquals("VISIONOS OK, address not deciphered (no answer), ANDROID_VR OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://ANDROID_VR.example/"))
    }

    @Test
    fun `once an n step of a walk did not answer, the next names of VISIONOS do not wait for the same script`() {
        YTPlayerUtils.identitiesInChain = true
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.decipherWaitMs = 200
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(withN(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "VISIONOS_104" to listOf(withN(playable("VISIONOS_104", loudness = 5.0, seconds = "200"))),
                "VISIONOS_SAFARI" to listOf(withN(playable("VISIONOS_SAFARI", loudness = 5.0, seconds = "200"))),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            // NewPipe's fetch of the script hangs, on its own thread, as on 20 Oct 2026.
            decipherBlocks = mapOf("VISIONOS" to 3_000L, "VISIONOS_104" to 3_000L, "VISIONOS_SAFARI" to 3_000L),
        )
        val data = walk(script).getOrThrow()

        assertEquals("one wait for the script, not one per name", listOf("VISIONOS"), script.deciphered.filter { it.startsWith("VISIONOS") })
        assertTrue(data.streamUrl.startsWith("https://IOS.example/"))
        for (name in listOf("VISIONOS", "VISIONOS_104", "VISIONOS_SAFARI")) {
            assertNull("no answer is no strike: $name", YTPlayerUtils.streamMemory.strikes[name])
        }
    }

    @Test
    fun `a walk whose only trouble was a player script that never came fails as a timeout, to be tried again`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.decipherWaitMs = 100
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(withN(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(withN(playable("IOS", loudness = 5.0, seconds = "200"))),
            ),
            decipherBlocks = mapOf("VISIONOS" to 2_000L, "IOS" to 2_000L),
        )
        val failure = walk(script).exceptionOrNull()
        assertTrue("a timeout, which the player tries again: $failure", failure is StepTimedOut)
    }

    @Test
    fun `an n step that failed for want of a network is no answer, and no strike`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(withN(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
                "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201")),
            ),
            decipherFails = mapOf("VISIONOS" to java.net.UnknownHostException("www.youtube.com")),
        )
        val data = walk(script).getOrThrow()

        assertTrue(data.streamUrl.startsWith("https://ANDROID_VR.example/"))
        assertEquals("VISIONOS OK, address not deciphered (no answer), ANDROID_VR OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertNull(YTPlayerUtils.streamMemory.strikes["VISIONOS"])
        assertFalse("VISIONOS" in YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `YouTube's own server error on player is no strike against the client`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            mapOf(
                "VISIONOS" to listOf(serverError()),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
        )
        walk(script).getOrThrow()
        assertNull(YTPlayerUtils.streamMemory.strikes["VISIONOS"])
        assertFalse("VISIONOS" in YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `with the remote switch for unchecked play off, no address is played unchecked, even at the end`() {
        remembering("VISIONOS", "ANDROID_VR")
        RemoteRoutes.read("""{"playback": {"v": 1, "id": "careful", "uncheckedPlay": false}}""", 100, System.currentTimeMillis())
        try {
            val script = Script(
                says = mapOf(
                    "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                    "ANDROID_VR" to listOf(refused(botInFrench)),
                    "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                ),
                heads = mapOf("VISIONOS" to null, "IOS" to null),
            )
            val result = walk(script)
            assertTrue("switched off from afar, nothing unchecked is played: ${result.getOrNull()?.streamUrl}", result.isFailure)
        } finally {
            RemoteRoutes.current = null
        }
    }

    @Test
    fun `after a request cut at its limit, the next client is asked on a new connection`() {
        remembering("VISIONOS", "ANDROID_VR")
        // No second try within the limit: the cut itself is what is looked at.
        RouteTimes.playerFreshMs = 10_000
        RouteTimes.playerCapMs = 150
        val script = Script(mapOf("VISIONOS" to listOf(Hang), "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201"))))
        walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR"), script.askedOf)
        assertEquals("the connection the cut request was on is not trusted with the next one", listOf("ANDROID_VR"), script.freshTries.toList())
        assertEquals("the idle ones beside it are let go", 1, script.cuts)

        // The quiet retry a moment later goes out fresh too, outside the second tries' budget.
        val retry = Script(mapOf("ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201"))))
        walk(retry).getOrThrow()
        assertEquals(listOf("ANDROID_VR"), retry.freshTries.toList())
    }

    @Test
    fun `a network found slow stays slow for the next song`() {
        YTPlayerUtils.identitiesInChain = true
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerCapMs = 120
        RouteTimes.playerSlowCapMs = 1_000
        fun slowly(name: String) = Late(180, playable(name, loudness = 5.0, seconds = "200"))
        walk(Script(mapOf("VISIONOS" to listOf(Hang), "ANDROID_VR" to listOf(Hang), "VISIONOS_104" to listOf(slowly("VISIONOS_104"))))).getOrThrow()

        val next = Script(listOf("ANDROID_VR", "VISIONOS", "VISIONOS_104", "VISIONOS_SAFARI", "IOS").associateWith { listOf<Any>(slowly(it)) })
        walk(next).getOrThrow()
        assertEquals("the first client asked is heard with the long limit", 1, next.askedOf.size)
    }

    @Test
    fun `a client that is slow every time is not asked twice for every song`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerFreshMs = 50
        RouteTimes.playerCapMs = 2_000
        fun slowButFine() = Script(mapOf("VISIONOS" to listOf(Late(150, playable("VISIONOS", loudness = 5.0, seconds = "200")))))
        repeat(3) { walk(slowButFine()).getOrThrow() }
        // A new minute: the budget is not what holds the second try back.
        HedgeBudget.shared = HedgeBudget()
        val last = slowButFine()
        walk(last).getOrThrow()
        assertEquals("after three slow answers that came, the second try waits longer", emptyList<String>(), last.freshTries.toList())
    }

    @Test
    fun `a walk that runs out of time plays the VISIONOS address it kept rather than nothing`() {
        // VISIONOS rests, so its silent check does not play at once: the walk goes on past it.
        val now = System.currentTimeMillis()
        YTPlayerUtils.streamMemory = Memory(null, mapOf("VISIONOS" to now - 60_000), mapOf("VISIONOS" to 1))
        RouteTimes.headWaitMs = 200
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            headTakes = mapOf("VISIONOS" to 5_000L, "IOS" to 5_000L),
        )
        // Two silent checks of 200 ms each do not fit in 300 ms; the first left an address to play.
        val data = runBlocking {
            withinResolveTime(limitMs = 300) {
                YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
            }
        }.getOrThrow()
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertFalse(data.validated)
    }

    @Test
    fun `a route the player failed on for this song is asked last, and still asked`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("IOS" to 403),
        )
        val data = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", setOf("VISIONOS"), null)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.getOrThrow()

        assertEquals(listOf("ANDROID_VR", "IOS", "VISIONOS"), script.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals("the walk names the route that served", "VISIONOS", data.client)
    }

    @Test
    fun `mid-song, the stream the player has bytes of is taken when the client offers it`() {
        remembering("VISIONOS", "ANDROID_VR")
        val answer = playable("VISIONOS", loudness = 5.0, seconds = "200").let { a ->
            val opus = a.streamingData!!.adaptiveFormats.single()
            val aac = opus.copy(itag = 140, mimeType = "audio/mp4; codecs=\"mp4a.40.2\"", bitrate = 130_000, contentLength = 2_000_000, url = "https://VISIONOS.example/videoplayback?itag=140")
            a.copy(streamingData = a.streamingData!!.copy(adaptiveFormats = listOf(opus, aac)))
        }
        fun walkWanting(sameStream: Pair<Int, Long>?) = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", emptySet(), sameStream)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, Script(mapOf("VISIONOS" to listOf(answer))))
        }.getOrThrow()

        assertEquals("without a wish, the usual pick", 251, walkWanting(null).format.itag)
        assertEquals(140, walkWanting(140 to 2_000_000L).format.itag)
        assertEquals("another length is another stream: the usual pick", 251, walkWanting(140 to 1_999_999L).format.itag)
    }

    @Test
    fun `VISIONOS resting after a strike is asked after its other names, and in its place once its half hour is over`() {
        YTPlayerUtils.identitiesInChain = true
        val now = System.currentTimeMillis()
        val serves = mapOf(
            "ANDROID_VR" to listOf(refused(botInFrench)),
            "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
        )
        YTPlayerUtils.streamMemory = Memory("VISIONOS_104", mapOf("ANDROID_VR" to now - 60_000, "VISIONOS" to now - 60_000), mapOf("ANDROID_VR" to 3, "VISIONOS" to 1))
        val resting = Script(serves)
        walk(resting).getOrThrow()
        assertEquals(listOf("VISIONOS_104"), resting.askedOf)

        YTPlayerUtils.streamMemory = Memory("VISIONOS_104", mapOf("ANDROID_VR" to now - 60_000, "VISIONOS" to now - 31 * 60_000), mapOf("ANDROID_VR" to 3, "VISIONOS" to 1))
        val rested = Script(serves)
        walk(rested).getOrThrow()
        assertEquals(listOf("ANDROID_VR", "VISIONOS"), rested.askedOf)
        assertEquals("it served again, and its strike is gone", null, YTPlayerUtils.streamMemory.strikes["VISIONOS"])
    }

    @Test
    fun `a song a client calls gone is no strike against it`() {
        remembering("VISIONOS", "ANDROID_VR")
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        walk(Script(mapOf("VISIONOS" to listOf(gone), "ANDROID_VR" to listOf(refused(botInFrench)), "IOS" to listOf(gone))))
        assertFalse("VISIONOS" in YTPlayerUtils.streamMemory.refusedAt.keys)
        assertFalse("IOS" in YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `a resting VISIONOS whose check did not answer is still played when no client's check passes, never IOS's`() {
        val now = System.currentTimeMillis()
        YTPlayerUtils.streamMemory = Memory("IOS", mapOf("ANDROID_VR" to now - 60_000, "VISIONOS" to now - 60_000), mapOf("ANDROID_VR" to 3, "VISIONOS" to 1))
        val script = Script(
            says = mapOf(
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("IOS" to null, "VISIONOS" to null),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("IOS", "ANDROID_VR", "VISIONOS"), script.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertFalse(data.validated)
        assertEquals("IOS OK, HEAD failed, ANDROID_VR LOGIN_REQUIRED, VISIONOS OK, HEAD failed, played unchecked", YTPlayerUtils.lastStreamTrail)
    }

    @Test
    fun `with a remote block taking VISIONOS out, VISIONOS is never asked`() {
        YTPlayerUtils.identitiesInChain = true
        remembering("VISIONOS", "ANDROID_VR")
        RemoteRoutes.read("""{"playback": {"v": 1, "id": "closed", "disabled": ["VISIONOS"]}}""", 100, System.currentTimeMillis())
        try {
            val script = Script(
                mapOf(
                    "ANDROID_VR" to listOf(refused(botInFrench)),
                    "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
                ),
            )
            val data = walk(script).getOrThrow()
            assertEquals(listOf("ANDROID_VR", "VISIONOS_104"), script.askedOf)
            assertTrue(data.streamUrl.startsWith("https://VISIONOS_104.example/"))
        } finally {
            RemoteRoutes.current = null
        }
    }

    @Test
    fun `with the remote switch for unchecked play off, a silent check walks on as before`() {
        remembering("VISIONOS", "ANDROID_VR")
        RemoteRoutes.read("""{"playback": {"v": 1, "id": "careful", "uncheckedPlay": false}}""", 100, System.currentTimeMillis())
        try {
            val script = Script(
                says = mapOf(
                    "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                    "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201")),
                ),
                heads = mapOf("VISIONOS" to null),
            )
            val data = walk(script).getOrThrow()
            assertEquals(listOf("VISIONOS", "ANDROID_VR"), script.askedOf)
            assertTrue(data.streamUrl.startsWith("https://ANDROID_VR.example/"))
            assertTrue(data.validated)
        } finally {
            RemoteRoutes.current = null
        }
    }

    @Test
    fun `a request that hangs is asked again on a new connection at its hedge time, and that answer plays`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerFreshMs = 50
        RouteTimes.playerCapMs = 2_000
        val script = Script(mapOf("VISIONOS" to listOf(Hang, playable("VISIONOS", loudness = 5.0, seconds = "200"))))
        val started = System.nanoTime()
        val data = walk(script).getOrThrow()
        val tookMs = (System.nanoTime() - started) / 1_000_000

        assertTrue("the fresh try answered, not the cap: $tookMs ms", tookMs < 1_500)
        assertEquals(listOf("VISIONOS", "VISIONOS"), script.askedOf)
        assertEquals(listOf("VISIONOS"), script.freshTries.toList())
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
    }

    @Test
    fun `while YouTube refuses the network no second try is made`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerFreshMs = 30
        RouteTimes.playerCapMs = 150
        Throttle.trip("the test")
        val script = Script(mapOf("VISIONOS" to listOf(Hang), "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201"))))
        walk(script).getOrThrow()
        // Each client asked once. ANDROID_VR goes out on a new connection after the cut, which is
        // a new handshake, not a second request: see poolSuspect.
        assertEquals(listOf("VISIONOS", "ANDROID_VR"), script.askedOf)
        assertFalse("VISIONOS" in script.freshTries)
    }

    /**
     * 8 Oct 2026, 19:05, a Pixel 5 installed minutes before: the main client refused as ever, and
     * VISIONOS and IOS each answering OK with an address its check then got 403 for.
     */
    private fun everyAddressRefused(mainSays: String) = Script(
        says = mapOf(
            "ANDROID_VR" to listOf(refused(mainSays)),
            "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            "ANDROID_VR as a new visitor" to listOf(refused(mainSays, carrying = newVisitor)),
        ),
        heads = mapOf("VISIONOS" to 403, "IOS" to 403),
    )

    @Test
    fun `a first song whose every address is refused is walked once more with a new visitorData, and then fails with the status`() {
        val script = everyAddressRefused(bot)
        val result = walk(script)

        assertTrue(result.isFailure)
        assertEquals(
            listOf("ANDROID_VR", "VISIONOS", "IOS", "ANDROID_VR as a new visitor", "ANDROID_VR", "VISIONOS", "IOS"),
            script.askedOf,
        )
        assertEquals("ANDROID_VR LOGIN_REQUIRED, VISIONOS OK, HEAD 403, IOS OK, HEAD 403", YTPlayerUtils.lastStreamTrail)
        // No client said why, so the status is all there is to say.
        assertEquals("YouTube refused the stream (HTTP 403)", result.exceptionOrNull()?.message)
        // The visitorData that changed nothing is given up again, and none is stored.
        assertEquals(visitor, YouTube.visitorData)
        assertEquals(emptyList<String>(), adopted)
        // Nobody served, so nobody is first for the next song: it is walked as written too.
        assertNull(YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("ANDROID_VR", "VISIONOS", "IOS"), YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `the main client's refusal alone does not reach the throttle, whatever the phone's language`() {
        // That evening Home said "YouTube has paused this connection" and held recommendations,
        // downloads and sync for five minutes. No client that serves music had given the bot
        // check: the words were the main client's, which it gives for every song on every
        // network. They reached the throttle whenever a chain failed, and on a phone set to
        // English only, since the main client is asked in the phone's language and the throttle
        // reads English.
        walk(everyAddressRefused(bot))
        assertFalse("an English phone", Throttle.isBlocked)

        YTPlayerUtils.streamMemory = Memory()
        walk(everyAddressRefused(botInFrench))
        assertFalse("a French phone", Throttle.isBlocked)
    }

    @Test
    fun `a song that is simply unavailable does not back the app off`() {
        // What Throttle.looksLikeBlock is careful about, one region locked track stopping the
        // whole library, happened by this road on every English phone.
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val script = Script(mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(gone), "IOS" to listOf(gone)))

        val result = walk(script)

        assertEquals("This video is not available", result.exceptionOrNull()?.message)
        assertFalse(Throttle.isBlocked)
    }

    @Test
    fun `the bot check from a client that serves music does reach the throttle, in either language`() {
        // The fallback clients are asked in English whatever the phone is set to, so this was
        // already the same on every phone. It is here so that it stays.
        for (mainSays in listOf(bot, botInFrench)) {
            Throttle.clear("the next phone")
            YTPlayerUtils.streamMemory = Memory()
            YouTube.visitorData = visitor
            val script = Script(
                mapOf(
                    "ANDROID_VR" to listOf(refused(mainSays)),
                    "VISIONOS" to listOf(refused(bot)),
                    "IOS" to listOf(refused(bot)),
                    "ANDROID_VR as a new visitor" to listOf(refused(mainSays, carrying = newVisitor)),
                )
            )

            assertTrue(walk(script).isFailure)
            assertTrue("the main client said: $mainSays", Throttle.isBlocked)
        }
    }

    // A song that is gone is its own kind of failure, for StandIns to act on. The words stay.

    @Test
    fun `a song every serving client calls gone fails as unavailable, in the words it failed with before`() {
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val script = Script(mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(gone), "IOS" to listOf(gone)))

        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertEquals("This video is not available", failure?.message)
        assertEquals(listOf("ANDROID_VR", "VISIONOS", "IOS"), script.askedOf)
    }

    // Song after song called gone is the connection, not the songs (issue #28): from the second
    // in a row, a new visitorData is tried, as for the bot check.

    private val goneWords = refused("This video is not available", status = "UNPLAYABLE")

    private fun everyClientCallsItGone() = Script(mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(goneWords), "IOS" to listOf(goneWords)))

    @Test
    fun `the second song in a row every client calls gone is walked again with a new visitorData, and plays when that mends it`() {
        val first = everyClientCallsItGone()
        assertTrue(walkSong("TESTVIDEO01", first).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        assertFalse("one song called gone is a song that is gone", "ANDROID_VR as a new visitor" in first.askedOf)

        val second = Script(
            mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS" to listOf(goneWords, playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "IOS" to listOf(goneWords),
                "ANDROID_VR as a new visitor" to listOf(refused("This video is not available", status = "UNPLAYABLE", carrying = newVisitor)),
            )
        )
        val data = walkSong("TESTVIDEO02", second).getOrThrow()

        assertTrue("ANDROID_VR as a new visitor" in second.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals(newVisitor, YouTube.visitorData)
        assertTrue("kept, signed out", newVisitor in adopted)
    }

    @Test
    fun `a song that plays ends the run, and the next song called gone is not walked again`() {
        walkSong("TESTVIDEO01", everyClientCallsItGone())
        val plays = Script(
            mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")), "IOS" to listOf(goneWords))
        )
        walkSong("TESTVIDEO02", plays).getOrThrow()

        val third = everyClientCallsItGone()
        assertTrue(walkSong("TESTVIDEO03", third).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        assertFalse("ANDROID_VR as a new visitor" in third.askedOf)
    }

    @Test
    fun `a second song called gone that a new visitorData does not mend fails as unavailable, and the app keeps its visitorData`() {
        walkSong("TESTVIDEO01", everyClientCallsItGone())
        val second = Script(
            mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS" to listOf(goneWords),
                "IOS" to listOf(goneWords),
                "ANDROID_VR as a new visitor" to listOf(refused("This video is not available", status = "UNPLAYABLE", carrying = newVisitor)),
            )
        )

        val failure = walkSong("TESTVIDEO02", second).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertTrue("ANDROID_VR as a new visitor" in second.askedOf)
        assertEquals(visitor, YouTube.visitorData)
        assertTrue(adopted.isEmpty())
    }

    @Test
    fun `an OK whose address is refused does not keep a song every other client calls gone from failing as unavailable`() {
        // Issue #29: IOS answered OK for a song the others called "not available", then had its
        // address refused, and the song failed with YouTube's raw words instead of as gone.
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val script = Script(
            says = mapOf(
                "ANDROID_VR" to listOf(gone),
                "VISIONOS" to listOf(gone),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR as a new visitor" to listOf(refused("This video is not available", status = "UNPLAYABLE", carrying = newVisitor)),
            ),
            heads = mapOf("IOS" to 403),
        )

        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertEquals("This video is not available", failure?.message)
    }

    @Test
    fun `refused addresses, the bot check and a client that could not be reached are not a song that is gone`() {
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val scripts = listOf(
            everyAddressRefused(bot),
            Script(
                mapOf(
                    "ANDROID_VR" to listOf(refused(bot)),
                    "VISIONOS" to listOf(refused(bot)),
                    "IOS" to listOf(refused(bot)),
                    "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                )
            ),
            Script(mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(gone), "IOS" to listOf(UnknownHostException("no address")))),
        )
        for (script in scripts) {
            Throttle.clear("the next case")
            YTPlayerUtils.streamMemory = Memory()
            YouTube.visitorData = visitor
            val failure = walk(script).exceptionOrNull()
            assertTrue(failure != null)
            assertFalse(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        }
    }

    @Test
    fun `a failure YouTube answered with does not end the song, the rest of the chain is asked`() {
        remembering("VISIONOS", "ANDROID_VR")
        // Standing for an HTTP status or a body the app cannot read: not the network's doing.
        val script = Script(mapOf("VISIONOS" to listOf(IllegalStateException("400")), "ANDROID_VR" to listOf(playable("ANDROID_VR", 3.0, "201"))))
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR"), script.askedOf)
        assertEquals("VISIONOS no answer, ANDROID_VR OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://ANDROID_VR.example/"))
        assertEquals("ANDROID_VR", YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("VISIONOS"), YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `an app without a visitorData asks the main client first whatever it remembers, and takes the one its answer carries`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.visitorData = null
        val script = Script(today)
        walk(script).getOrThrow()

        assertEquals(listOf("ANDROID_VR", "VISIONOS"), script.askedOf)
        assertEquals(visitor, YouTube.visitorData)
        assertEquals(listOf(visitor), adopted)
    }

    @Test
    fun `a refused VISIONOS still earns its try with a new visitorData, and that try starts with VISIONOS`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                // Refused with the visitorData the app has, served with the new one.
                "VISIONOS" to listOf(refused(bot), playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(botInFrench)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
            ),
            heads = mapOf("IOS" to 403),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID_VR as a new visitor", "VISIONOS"), script.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals(newVisitor, YouTube.visitorData)
        assertEquals("VISIONOS", YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("ANDROID_VR", "IOS"), YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    /** The script the experiment's client is asked with. Its text is not read here: the stand-in solver needs none. */
    private val playerScript = PlayerScript(id = "0a1b2c3d", text = "not read in these tests", signatureTimestamp = 20_381)

    /**
     * A playable answer as a web client gives it: the address in a cipher, and an n in the address.
     * On a stream host of YouTube's, which is the only kind a solved address is taken from, and
     * its first name is what [Script.head] knows it by.
     */
    private fun ciphered() = playable("WEB_REMIX", loudness = 4.0, seconds = "200").let { answer ->
        val inner = "https://web-remix.googlevideo.com/videoplayback?itag=251&n=ISSUED"
        val cipher = "s=SCRAMBLED&sp=sig&url=" + URLEncoder.encode(inner, "UTF-8")
        answer.copy(
            streamingData = answer.streamingData?.let { data ->
                data.copy(adaptiveFormats = data.adaptiveFormats.map { it.copy(url = null, signatureCipher = cipher) })
            },
        )
    }

    /** What [ciphered] comes to once [solving] has answered, before any po token is put on it. */
    private val deciphered = "https://web-remix.googlevideo.com/videoplayback?itag=251&n=SOLVED&sig=UNSCRAMBLED"

    /** [deciphered] as the experiment asks for it: with [token] on it, if any, and the play's name after. */
    private fun asked(token: String?) = deciphered + (token?.let { "&pot=$it" } ?: "") + "&cpn=${Script.CPN}"

    private val solving: suspend (List<String>, List<String>) -> ChallengeSolver.Solved = { signatures, ns ->
        ChallengeSolver.Solved(signatures.associateWith { "UNSCRAMBLED" }, ns.associateWith { "SOLVED" })
    }

    /** As on any phone in October 2026, with the experiment's switch on: VISIONOS served last and would be asked first. */
    private fun experimentOn(): Memory {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.askWebClientFirst = true
        return YTPlayerUtils.streamMemory
    }

    @Test
    fun `with the experiment on the web client is asked first, with the timestamp of the script its address is then solved against`() {
        val before = experimentOn()
        val script = Script(mapOf("WEB_REMIX" to listOf(ciphered())), playerScript = playerScript, solver = solving)
        val data = walk(script).getOrThrow()

        assertEquals(listOf("WEB_REMIX"), script.askedOf)
        // The script's own timestamp, not the one NewPipeExtractor reads for the account's client.
        assertEquals(playerScript.signatureTimestamp, script.timestamps["WEB_REMIX"])
        assertEquals("no token in the request: the one made for the video is for the address", null, script.playerTokens["WEB_REMIX"])
        assertEquals("asked as the page asks", listOf("WEB_REMIX"), script.askedAsWebPage)
        assertEquals("and under the page's version of today, not the app's of March 2025", "1.20260707.12.00", script.versions["WEB_REMIX"])
        assertEquals(listOf(listOf("SCRAMBLED") to listOf("ISSUED")), script.solved)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals("one check, since the first token passed at once", 1, script.checked.size)
        assertEquals("and no waiting", emptyList<Long>(), script.paused)
        assertEquals("the tokens were made while the request was out, not before it", listOf(true), script.tokensSawTheRequest)
        assertEquals("WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals("WEB_REMIX", YTPlayerUtils.lastStreamClient)
        assertTrue(data.validated)
        assertEquals("nothing is remembered of it", before, YTPlayerUtils.streamMemory)
        assertEquals("nothing changed, so nothing is stored", emptyList<String>(), stored)
    }

    @Test
    fun `an address the video's token leaves refused, at once and six seconds on, is tried with the session's, and the one that served goes first for the next song`() {
        experimentOn()
        fun script() = Script(
            says = mapOf("WEB_REMIX" to listOf(ciphered())),
            headOf = { url -> if ("&pot=${Script.SESSION_TOKEN}&" in url) 200 else 403 },
            playerScript = playerScript,
            solver = solving,
        )
        val first = script()
        val data = walk(first).getOrThrow()

        assertEquals(listOf(asked(Script.VIDEO_TOKEN), asked(Script.VIDEO_TOKEN), asked(Script.SESSION_TOKEN)), first.checked)
        assertEquals("one wait, before the first token's second try", listOf(StartAds.SETTLE_MS), first.paused)
        assertEquals(asked(Script.SESSION_TOKEN), data.streamUrl)
        assertEquals("WEB_REMIX OK, HEAD 200 with the session's token, after 6 s", YTPlayerUtils.lastStreamTrail)

        val second = script()
        walk(second).getOrThrow()
        assertEquals(listOf(asked(Script.SESSION_TOKEN)), second.checked)
        assertEquals(emptyList<Long>(), second.paused)
    }

    @Test
    fun `signed in, the web client is asked as the account, and as a visitor when nothing is to be asked as the account`() {
        experimentOn()
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        fun script() = Script(mapOf("WEB_REMIX" to listOf(ciphered())), playerScript = playerScript, solver = solving)

        val asAccount = script()
        walk(asAccount).getOrThrow()
        assertEquals("WEB_REMIX (account) OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals(true, asAccount.couldCarryTheAccount["WEB_REMIX"])
        assertEquals("its tokens are the account's", listOf<String?>(accountSession), asAccount.tokensMadeFor)

        YTPlayerUtils.authMode = PlaybackAuthMode.NEVER
        val asVisitor = script()
        val data = walk(asVisitor).getOrThrow()
        assertEquals("WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals("no cookie goes with it", false, asVisitor.couldCarryTheAccount["WEB_REMIX"])
        assertEquals("its tokens are the visitor's", listOf<String?>(visitor), asVisitor.tokensMadeFor)
        assertEquals("asked as the page asks all the same", listOf("WEB_REMIX"), asVisitor.askedAsWebPage)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
    }

    @Test
    fun `an address refused at once and served six seconds on is played as it was first asked for`() {
        experimentOn()
        var tries = 0
        val script = Script(
            says = mapOf("WEB_REMIX" to listOf(ciphered())),
            headOf = { if (tries++ == 0) 403 else 200 },
            playerScript = playerScript,
            solver = solving,
        )
        script.readsPast = { 403 }
        val data = walk(script).getOrThrow()

        assertEquals(listOf(asked(Script.VIDEO_TOKEN), asked(Script.VIDEO_TOKEN)), script.checked)
        assertEquals(listOf(StartAds.SETTLE_MS), script.paused)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals("WEB_REMIX OK, HEAD 200 with the video's token, after 6 s", YTPlayerUtils.lastStreamTrail)
        assertEquals("the refused try was also read from, at its end and then at its start", listOf(3_000_000L - 16, 0L), script.readFrom)
    }

    @Test
    fun `an answer with fifteen seconds of ads before the song has its address tried a third time, once they would be over`() {
        experimentOn()
        val ad = Json.parseToJsonElement(
            """{"adPlacementRenderer":{"config":{"adPlacementConfig":{"kind":"AD_PLACEMENT_KIND_START"}},
                "renderer":{"instreamVideoAdRenderer":{"playerVars":"length_seconds=15"}}}}""",
        ).jsonObject
        var tries = 0
        val script = Script(
            says = mapOf("WEB_REMIX" to listOf(ciphered().copy(adPlacements = listOf(ad)))),
            headOf = { if (tries++ < 2) 403 else 200 },
            playerScript = playerScript,
            solver = solving,
        )
        script.readsPast = { 403 }
        val data = walk(script).getOrThrow()

        assertEquals(List(3) { asked(Script.VIDEO_TOKEN) }, script.checked)
        assertEquals("six seconds, then to a second past the ad's fifteen", listOf(6_000L, 10_000L), script.paused)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals("WEB_REMIX OK, HEAD 200 with the video's token, after 16 s", YTPlayerUtils.lastStreamTrail)
    }

    @Test
    fun `a check that could not be made is the connection's, and is neither waited on nor tried with another token`() {
        experimentOn()
        val script = Script(
            says = mapOf(
                "WEB_REMIX" to listOf(ciphered()),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            headOf = { url -> if ("web-remix" in url) null else 200 },
            playerScript = playerScript,
            solver = solving,
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf(asked(Script.VIDEO_TOKEN), "https://VISIONOS.example/videoplayback?itag=251"), script.checked)
        assertEquals(emptyList<Long>(), script.paused)
        assertEquals(emptyList<String>(), script.readPastOf)
        assertEquals("WEB_REMIX OK, HEAD failed with the video's token, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
    }

    @Test
    fun `an address refused with every token and with none costs the experiment its turn, and the chain is asked as ever`() {
        val before = experimentOn()
        val script = Script(
            says = mapOf(
                "WEB_REMIX" to listOf(ciphered()),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("web-remix" to 403),
            playerScript = playerScript,
            solver = solving,
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("WEB_REMIX", "VISIONOS"), script.askedOf)
        assertEquals(
            listOf(
                asked(Script.VIDEO_TOKEN),
                asked(Script.VIDEO_TOKEN),
                asked(Script.SESSION_TOKEN),
                asked(null),
                "https://VISIONOS.example/videoplayback?itag=251",
            ),
            script.checked,
        )
        assertEquals("the other tokens are not waited for again", listOf(StartAds.SETTLE_MS), script.paused)
        assertEquals("WEB_REMIX OK, HEAD 403 with no token, after 6 s, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        // No token on an address that is not a web client's.
        assertEquals("https://VISIONOS.example/videoplayback?itag=251", data.streamUrl)
        assertEquals("VISIONOS", YTPlayerUtils.lastStreamClient)
        assertEquals(before, YTPlayerUtils.streamMemory)
    }

    @Test
    fun `an address a HEAD request refuses and a read from far in is served from counts as served, and the trail says how`() {
        experimentOn()
        val script = Script(
            says = mapOf("WEB_REMIX" to listOf(ciphered())),
            heads = mapOf("web-remix" to 403),
            playerScript = playerScript,
            solver = solving,
        )
        script.readsPast = { url -> if ("&pot=${Script.SESSION_TOKEN}&" in url) 206 else 403 }
        val data = walk(script).getOrThrow()

        assertEquals(asked(Script.SESSION_TOKEN), data.streamUrl)
        assertEquals("WEB_REMIX OK, HEAD 206 with the session's token, after 6 s, by a read at its end", YTPlayerUtils.lastStreamTrail)
        // The video's token twice, each refused at its end and so read at its start too, then the session's, served at its end.
        assertEquals(listOf(3_000_000L - 16, 0L, 3_000_000L - 16, 0L, 3_000_000L - 16), script.readFrom)
    }

    @Test
    fun `a solver that fails, or leaves a value unsolved, costs the experiment its turn and no more`() {
        val failing: suspend (List<String>, List<String>) -> ChallengeSolver.Solved = { _, _ -> error("the solver's two files are not in this build") }
        val halfway: suspend (List<String>, List<String>) -> ChallengeSolver.Solved = { signatures, _ ->
            ChallengeSolver.Solved(signatures.associateWith { "UNSCRAMBLED" }, emptyMap())
        }
        // What NewPipeExtractor's n function did on 9 Oct 2026: the value handed back as it came.
        val idle: suspend (List<String>, List<String>) -> ChallengeSolver.Solved = { signatures, ns ->
            ChallengeSolver.Solved(signatures.associateWith { "UNSCRAMBLED" }, ns.associateWith { it })
        }
        for (solver in listOf(failing, halfway, idle)) {
            experimentOn()
            val script = Script(
                says = mapOf(
                    "WEB_REMIX" to listOf(ciphered()),
                    "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                ),
                playerScript = playerScript,
                solver = solver,
            )
            val data = walk(script).getOrThrow()

            assertEquals(listOf("WEB_REMIX", "VISIONOS"), script.askedOf)
            assertEquals("WEB_REMIX OK, address not deciphered, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
            assertEquals("nothing of the web client's was fetched", listOf("https://VISIONOS.example/videoplayback?itag=251"), script.checked)
            assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        }
    }

    @Test
    fun `a solver that never answers is given up on when its time is over, and the song goes on`() {
        experimentOn()
        YTPlayerUtils.trialLimitMs = 150
        val script = Script(
            says = mapOf(
                "WEB_REMIX" to listOf(ciphered()),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            playerScript = playerScript,
            solver = { _, _ -> awaitCancellation() },
        )
        val started = System.nanoTime()
        val data = walk(script).getOrThrow()
        val tookMs = (System.nanoTime() - started) / 1_000_000

        assertTrue("given up on after its 150 ms, not waited for: took $tookMs ms", tookMs < 5_000)
        assertEquals("WEB_REMIX OK, address not deciphered, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
    }

    @Test
    fun `without a player script the web client is not asked at all`() {
        val before = experimentOn()
        val script = Script(
            says = mapOf("VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
            playerScript = null,
            scriptWanted = true,
        )
        walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS"), script.askedOf)
        assertEquals("WEB_REMIX not asked, no player script, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertEquals(before, YTPlayerUtils.streamMemory)
    }

    @Test
    fun `a web client whose answer has no address in it costs its turn and the chain is asked as ever`() {
        val before = experimentOn()
        val script = Script(
            says = mapOf(
                "WEB_REMIX" to listOf(withoutAddress(playable("WEB_REMIX", loudness = 4.0, seconds = "200"))),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            playerScript = playerScript,
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("WEB_REMIX", "VISIONOS"), script.askedOf)
        assertEquals("WEB_REMIX OK, no address, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertEquals("https://VISIONOS.example/videoplayback?itag=251", data.streamUrl)
        assertEquals(before, YTPlayerUtils.streamMemory)
    }

    @Test
    fun `what the experiment's client is refused with is not the chain's, and the song fails with what the chain's own clients said`() {
        experimentOn()
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        // The web client gives the bot check, which from a client of the chain would back the app off.
        val script = Script(
            says = mapOf("WEB_REMIX" to listOf(refused(bot)), "VISIONOS" to listOf(gone), "ANDROID_VR" to listOf(refused(botInFrench)), "IOS" to listOf(gone)),
            playerScript = playerScript,
        )
        val failure = walk(script).exceptionOrNull()

        assertEquals(listOf("WEB_REMIX", "VISIONOS", "ANDROID_VR", "IOS"), script.askedOf)
        assertEquals("This video is not available", failure?.message)
        assertFalse("the experiment's refusal was not told to the throttle", Throttle.isBlocked)
    }

    // --- The web client as one of the chain's own (Unreleased.WEB_FALLBACK), in a build with the solver. ---

    /** The day VISIONOS's addresses are refused: it and IOS answer and fail their check, the main client gives the bot check, and the web client's address is there to be solved. */
    private fun visionosRefusedAndTheWebClientThere(playerScript: PlayerScript? = this.playerScript, newVisitor: Any = refused(bot, carrying = this.newVisitor)) = Script(
        says = mapOf(
            "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            "ANDROID_VR" to listOf(refused(bot)),
            "ANDROID_VR as a new visitor" to listOf(newVisitor),
            "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            "WEB_REMIX" to listOf(ciphered()),
        ),
        heads = mapOf("VISIONOS" to 403, "IOS" to 403),
        playerScript = playerScript,
        scriptWanted = true,
        solver = solving,
        canSolve = true,
    )

    @Test
    fun `while VISIONOS rests the web client is got ready, once in ten minutes, and not while VISIONOS serves`() {
        remembering("VISIONOS_104", "ANDROID_VR", "VISIONOS")
        YTPlayerUtils.identitiesInChain = true
        fun script() = Script(
            says = mapOf("VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200"))),
            canSolve = true,
        )
        val first = script()
        walk(first).getOrThrow()
        assertEquals(1, first.webWarmed)
        val second = script()
        walk(second).getOrThrow()
        assertEquals("not again so soon", 0, second.webWarmed)

        YTPlayerUtils.forgetWarming()
        remembering("VISIONOS", "ANDROID_VR")
        val serves = Script(says = mapOf("VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))), canSolve = true)
        walk(serves).getOrThrow()
        assertEquals(0, serves.webWarmed)
    }

    @Test
    fun `a song VISIONOS serves costs what it always did with the web client in the chain`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf("VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS"), script.askedOf)
        assertEquals("no po token was made", emptyList<String?>(), script.tokensMadeFor)
        assertEquals("and no player script fetched", 0, script.scriptsAskedFor)
        assertEquals("nor the solver started", 0, script.warmed)
        assertEquals("VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
    }

    @Test
    fun `the day VISIONOS is refused a new visitorData is tried first, and then the web client serves by itself`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = visionosRefusedAndTheWebClientThere()
        val data = walk(script).getOrThrow()

        assertEquals(
            listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID_VR as a new visitor", "VISIONOS", "ANDROID_VR", "WEB_REMIX"),
            script.askedOf,
        )
        assertEquals("VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals("asked as the page asks, with the script's own timestamp", listOf("WEB_REMIX"), script.askedAsWebPage)
        assertEquals(playerScript.signatureTimestamp, script.timestamps["WEB_REMIX"])
        assertNull("and with no token in the request", script.playerTokens["WEB_REMIX"])
        // The new visitorData mended nothing for VISIONOS, so the one the app had stays.
        assertEquals(visitor, YouTube.visitorData)
        assertEquals(emptyList<String>(), adopted)
        assertEquals("the solver was started while the new visitorData was being tried", 1, script.warmed)
        // It is remembered as the client that served, where the experiment's never is.
        assertEquals("WEB_REMIX", YTPlayerUtils.streamMemory.worked)
        assertTrue(YTPlayerUtils.streamMemory.refusedAt.keys.containsAll(setOf("VISIONOS", "ANDROID_VR")))
        assertFalse("a song that played is no reason to back off", Throttle.isBlocked)
    }

    @Test
    fun `the song after that is asked of the web client and of nobody else`() {
        remembering("VISIONOS", "ANDROID_VR")
        walk(visionosRefusedAndTheWebClientThere()).getOrThrow()

        val next = visionosRefusedAndTheWebClientThere()
        val data = walk(next).getOrThrow()
        assertEquals(listOf("WEB_REMIX"), next.askedOf)
        assertEquals("the script once for the song", 1, next.scriptsAskedFor)
        assertEquals("WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
    }

    @Test
    fun `a refused VISIONOS that a new visitorData mends never reaches the web client`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refused(bot), playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("IOS" to 403),
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID_VR as a new visitor", "VISIONOS"), script.askedOf)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals("the new one is kept, having served", newVisitor, YouTube.visitorData)
        assertEquals(emptyList<String?>(), script.tokensMadeFor)
        assertEquals("neither a token nor the player script was needed", 0, script.scriptsAskedFor)
    }

    @Test
    fun `when no new visitorData can be had the chain is asked once more, and the web client gets its turn`() {
        remembering("VISIONOS", "ANDROID_VR")
        // The main client's answer to a request without a visitorData carries none.
        val script = visionosRefusedAndTheWebClientThere(newVisitor = refused(bot, carrying = null))
        val data = walk(script).getOrThrow()

        assertEquals(
            listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID_VR as a new visitor", "VISIONOS", "ANDROID_VR", "WEB_REMIX"),
            script.askedOf,
        )
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals(visitor, YouTube.visitorData)
    }

    @Test
    fun `without a player script the chain's web client is passed over, and the song fails as it would have`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = visionosRefusedAndTheWebClientThere(playerScript = null)
        val failure = walk(script).exceptionOrNull()

        assertEquals(
            listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID_VR as a new visitor", "VISIONOS", "ANDROID_VR", "IOS"),
            script.askedOf,
        )
        assertEquals("VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX not asked, no player script, IOS OK, HEAD 403", YTPlayerUtils.lastStreamTrail)
        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
    }

    @Test
    fun `the chain's web client refused as well fails the song with the status, and what it was refused with counts`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "WEB_REMIX" to listOf(ciphered()),
            ),
            heads = mapOf("VISIONOS" to 403, "IOS" to 403, "web-remix" to 403),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val failure = walk(script).exceptionOrNull()

        assertEquals(
            "VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX OK, HEAD 403 with no token, after 6 s, IOS OK, HEAD 403",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
        assertTrue("remembered as refused, like any client of the chain", "WEB_REMIX" in YTPlayerUtils.streamMemory.refusedAt)
    }

    @Test
    fun `signed in, the chain's web client is still asked as a visitor, so that it can be remembered`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        val script = visionosRefusedAndTheWebClientThere()
        val data = walk(script).getOrThrow()

        assertEquals("WEB_REMIX", script.askedOf.last())
        assertEquals("no cookie goes with it", false, script.couldCarryTheAccount["WEB_REMIX"])
        assertTrue("its tokens are a visitor's: ${script.tokensMadeFor}", script.tokensMadeFor.none { it == accountSession || it == "ACCOUNT-DATASYNC-ID" } && script.tokensMadeFor.size == 1)
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("WEB_REMIX OK, HEAD 200 with the video's token"))
        assertEquals("WEB_REMIX", YTPlayerUtils.streamMemory.worked)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
    }

    @Test
    fun `with the developer's switch VISIONOS is taken for refused without its address being asked for, and the trail says so`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.takeVisionosForRefused(true)
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "WEB_REMIX" to listOf(ciphered()),
            ),
            heads = mapOf("IOS" to 403),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS OK, HEAD 403 with the developer's switch on, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX OK, HEAD 200 with the video's token",
            YTPlayerUtils.lastStreamTrail,
        )
        assertTrue("no request went out for VISIONOS's address", script.checked.none { "VISIONOS" in it })
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals("WEB_REMIX", YTPlayerUtils.streamMemory.worked)

        // Switched off, VISIONOS is asked again at once: nothing is left of a refusal that never was.
        stored.clear()
        YTPlayerUtils.takeVisionosForRefused(false)
        assertEquals(Memory(), YTPlayerUtils.streamMemory)
        assertEquals("and the stored copy is emptied with it", listOf(""), stored)
        val after = Script(mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))), canSolve = true)
        walk(after).getOrThrow()
        assertEquals("ANDROID_VR LOGIN_REQUIRED, VISIONOS OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
    }

    @Test
    fun `a song the clients before it call gone is asked of the web client once, and is called gone when it says so too`() {
        // Issue #82: YouTube Music's web client plays songs the others call "not available", so
        // it is asked before a song is called gone. Its own word for a song that is gone, "Video
        // unavailable", is not counted: the song is called gone in the first client's words.
        remembering("VISIONOS", "ANDROID_VR")
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(gone),
                "ANDROID_VR" to listOf(refused(bot)),
                "WEB_REMIX" to listOf(refused("Video unavailable", status = "UNPLAYABLE")),
                "IOS" to listOf(gone),
            ),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val failure = walk(script).exceptionOrNull()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "WEB_REMIX", "IOS"), script.askedOf)
        assertEquals("as a visitor", listOf("WEB_REMIX" to false), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertTrue("the song is called gone, so that its other copy is looked for: $failure", failure is YTPlayerUtils.SongUnavailable)
        assertEquals("This video is not available", failure?.message)
        assertEquals("VISIONOS UNPLAYABLE, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX UNPLAYABLE, IOS UNPLAYABLE", YTPlayerUtils.lastStreamTrail)
        assertEquals("nothing learned of the web client for the songs after", "VISIONOS", YTPlayerUtils.streamMemory.worked)
        assertFalse("WEB_REMIX" in YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    @Test
    fun `a song the clients before it call gone plays when the web client serves it, and the web client is not asked first after that`() {
        // Issue #82: kynPZKHJixA, UNPLAYABLE to VISIONOS and ANDROID_VR, played whole from
        // WEB_REMIX on the emulator (5 Nov 2026). Its own turn, before IOS.
        remembering("VISIONOS", "ANDROID_VR")
        val gone = refused("This video is not available", status = "UNPLAYABLE")
        val script = Script(
            says = mapOf("VISIONOS" to listOf(gone), "ANDROID_VR" to listOf(gone), "WEB_REMIX" to listOf(ciphered())),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "WEB_REMIX"), script.askedOf)
        assertEquals("VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertTrue(data.validated)
        assertEquals("one song only the web client plays does not make it the first asked", "VISIONOS", YTPlayerUtils.streamMemory.worked)
    }

    @Test
    fun `whatever else the web client answers before a song is called gone, the song is called gone on what the others said, and nothing of it is counted`() {
        // The bot check, no answer at all, an OK whose address is refused: none says the song is
        // there to be had, and none goes to the throttle or to StreamOrder.
        for (webSays in listOf<Any>(refused(bot), UnknownHostException("no address"), ciphered())) {
            Throttle.clear("the next case")
            YTPlayerUtils.forgetGoneInARow()
            remembering("VISIONOS", "ANDROID_VR")
            val gone = refused("This video is not available", status = "UNPLAYABLE")
            val script = Script(
                says = mapOf("VISIONOS" to listOf(gone), "ANDROID_VR" to listOf(gone), "WEB_REMIX" to listOf(webSays), "IOS" to listOf(gone)),
                heads = mapOf("web-remix" to 403),
                playerScript = playerScript,
                solver = solving,
                canSolve = true,
            )
            val failure = walk(script).exceptionOrNull()

            assertTrue("$webSays: $failure", failure is YTPlayerUtils.SongUnavailable)
            assertEquals("This video is not available", failure?.message)
            assertEquals("$webSays: asked once", 1, script.askedOf.count { it == "WEB_REMIX" })
            assertFalse("$webSays: nothing told to the throttle", Throttle.isBlocked)
            assertEquals("$webSays: nothing learned of it", "VISIONOS", YTPlayerUtils.streamMemory.worked)
            assertFalse("$webSays: no strike", "WEB_REMIX" in YTPlayerUtils.streamMemory.refusedAt.keys)
        }
    }

    // --- VISIONOS under its two other identities (Unreleased.VISIONOS_IDENTITIES). ---

    /** What a client YouTube no longer takes under this version is told, for every song at once. */
    private val retired = refused("The following content is not available on this app.. Watch on the latest version of YouTube.", status = "UNPLAYABLE")

    @Test
    fun `when VISIONOS is turned down as it is said here, the same client said another way is asked next and serves`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.identitiesInChain = true
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(retired),
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
            ),
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        // The main client in between, as after any client that served last and no longer does.
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "VISIONOS_104"), script.askedOf)
        assertEquals("under NewPipe's version, as the chain's client and no copy of it", "1.04", script.versions["VISIONOS_104"])
        assertEquals("VISIONOS UNPLAYABLE, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 OK, HEAD 200", YTPlayerUtils.lastStreamTrail)
        assertEquals("VISIONOS_104", YTPlayerUtils.lastStreamClient)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS_104.example/"))
        assertEquals("no new visitorData was asked for, and nothing of the web client's made", 0, script.scriptsAskedFor)
        assertEquals("it is the one asked first from now on", "VISIONOS_104", YTPlayerUtils.streamMemory.worked)

        val next = Script(mapOf("VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200"))), canSolve = true)
        walk(next).getOrThrow()
        assertEquals(listOf("VISIONOS_104"), next.askedOf)
    }

    @Test
    fun `the second identity is asked when the first is turned down too`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.identitiesInChain = true
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(retired),
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS_104" to listOf(retired),
                "VISIONOS_SAFARI" to listOf(playable("VISIONOS_SAFARI", loudness = 5.0, seconds = "200")),
            ),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "VISIONOS_104", "VISIONOS_SAFARI"), script.askedOf)
        assertEquals("its version is the app's own, its user agent a browser's", YouTubeClient.VISIONOS.clientVersion, script.versions["VISIONOS_SAFARI"])
        assertTrue(data.streamUrl.startsWith("https://VISIONOS_SAFARI.example/"))
    }

    @Test
    fun `a bot check is every identity's, so a new visitorData is tried as before and the identities are asked again with it`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.identitiesInChain = true
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refused(bot), playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "VISIONOS_104" to listOf(refused(bot)),
                "VISIONOS_SAFARI" to listOf(refused(bot)),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("IOS" to 403),
        )
        val data = walk(script).getOrThrow()

        assertEquals(
            listOf("VISIONOS", "ANDROID_VR", "VISIONOS_104", "VISIONOS_SAFARI", "IOS", "ANDROID_VR as a new visitor", "VISIONOS"),
            script.askedOf,
        )
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals(newVisitor, YouTube.visitorData)
    }

    @Test
    fun `with every identity refused the web client still gets its turn, after them and after the new visitorData`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.identitiesInChain = true
        val refusedAddress = playable("VISIONOS", loudness = 5.0, seconds = "200")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refusedAddress),
                "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
                "VISIONOS_SAFARI" to listOf(playable("VISIONOS_SAFARI", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "WEB_REMIX" to listOf(ciphered()),
            ),
            heads = mapOf("VISIONOS" to 403, "VISIONOS_104" to 403, "VISIONOS_SAFARI" to 403, "IOS" to 403),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 OK, HEAD 403, VISIONOS_SAFARI OK, HEAD 403, WEB_REMIX OK, HEAD 200 with the video's token",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertEquals("WEB_REMIX", YTPlayerUtils.streamMemory.worked)
    }

    @Test
    fun `the developer's other switch takes only this app's VISIONOS for refused, and the next identity is heard taking over`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.identitiesInChain = true
        YTPlayerUtils.takeVisionosForRefused(true, onlyAsSaidHere = true)
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
            ),
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS OK, HEAD 403 with the developer's switch on, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 OK, HEAD 200",
            YTPlayerUtils.lastStreamTrail,
        )
        assertTrue(data.streamUrl.startsWith("https://VISIONOS_104.example/"))
        assertEquals("no new visitorData was needed, the song having played", listOf("VISIONOS", "ANDROID_VR", "VISIONOS_104"), script.askedOf)

        YTPlayerUtils.takeVisionosForRefused(false, onlyAsSaidHere = true)
        assertEquals("switched off, nothing is left of the refusal that never was", Memory(), YTPlayerUtils.streamMemory)
    }

    @Test
    fun `the developer's switch takes every identity of VISIONOS for refused, as the day the client itself is closed`() {
        remembering("VISIONOS", "ANDROID_VR")
        YTPlayerUtils.identitiesInChain = true
        YTPlayerUtils.takeVisionosForRefused(true)
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
                "VISIONOS_SAFARI" to listOf(playable("VISIONOS_SAFARI", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "WEB_REMIX" to listOf(ciphered()),
            ),
            heads = mapOf("IOS" to 403),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        walk(script).getOrThrow()

        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("WEB_REMIX OK, HEAD 200 with the video's token"))
        assertTrue("no request went out for any VISIONOS address", script.checked.none { "VISIONOS" in it })
    }

    @Test
    fun `while the experiment asks the web client first it is not in the chain a second time`() {
        experimentOn()
        val script = Script(
            says = mapOf(
                "WEB_REMIX" to listOf(ciphered()),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("web-remix" to 403),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        walk(script).getOrThrow()
        assertEquals(listOf("WEB_REMIX", "VISIONOS"), script.askedOf)
    }

    @Test
    fun `signed in, the account's client is asked last and with a signature timestamp, and nothing is remembered of it`() {
        YouTube.cookie = "SAPISID=made-up"
        // The day after VISIONOS: its address and IOS's fail their check, and the account's is all that is left.
        val script = Script(
            says = mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID" to listOf(playable("ANDROID", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("VISIONOS" to 403, "IOS" to 403),
        )
        val data = walk(script).getOrThrow()

        assertEquals(listOf("ANDROID_VR", "VISIONOS", "IOS", "ANDROID"), script.askedOf)
        assertEquals(
            "ANDROID_VR LOGIN_REQUIRED, VISIONOS OK, HEAD 403, IOS OK, HEAD 403, ANDROID (account) OK, HEAD 200",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals(mapOf("ANDROID" to Script.TIMESTAMP), script.timestamps)
        // No client of this chain asks with a po token, so none is made and none is sent.
        assertEquals(emptyMap<String, String>(), script.playerTokens)
        assertTrue(data.streamUrl.startsWith("https://ANDROID.example/"))
        assertNull("a song the account served is not a reason to ask as the account first", YTPlayerUtils.streamMemory.worked)
        assertEquals(setOf("ANDROID_VR", "VISIONOS", "IOS"), YTPlayerUtils.streamMemory.refusedAt.keys)
    }

    /** What every client said of DNR's song on 17 Oct 2026 (iatafGmv2Iw), the account's included in 0.11. */
    private val ageGate = "Sign in to confirm your age"

    @Test
    fun `signed in, a song behind the age gate is asked at the end of the web client as the account, and plays`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refused(ageGate)),
                "ANDROID_VR" to listOf(refused(ageGate)),
                "IOS" to listOf(refused(ageGate)),
                // The chain's own web client as a visitor, then the same client as the account.
                "WEB_REMIX" to listOf(refused(ageGate), ciphered()),
            ),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, " +
                "WEB_REMIX (account) OK, HEAD 200 with the video's token",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("ANDROID as the account is not asked: YouTube answers it 400", false, "ANDROID" in script.askedOf)
        assertEquals("the visitor's web client carried no cookie, the account's did", listOf("WEB_REMIX" to false, "WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertEquals("both asked as the page asks", listOf("WEB_REMIX", "WEB_REMIX"), script.askedAsWebPage)
        assertEquals("the account's tokens are made for the account, the visitor's for the visitor", setOf<String?>(visitor, accountSession), script.tokensMadeFor.toSet())
        assertEquals(2, script.tokensMadeFor.size)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertTrue(data.validated)
        assertTrue("a song the account served is not a reason to ask as the account first", YTPlayerUtils.streamMemory.worked?.contains("account") != true)
    }

    @Test
    fun `with playback always as the account, the web client as the account is asked first`() {
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        YTPlayerUtils.authMode = PlaybackAuthMode.ALWAYS
        val script = Script(
            says = mapOf("ANDROID_VR" to listOf(refused(bot)), "WEB_REMIX" to listOf(ciphered())),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        // The main client first, as with every chain walked as written, and then the account.
        assertEquals(listOf("ANDROID_VR" to false, "WEB_REMIX" to true), script.carriedInOrder)
        assertEquals("ANDROID_VR LOGIN_REQUIRED, WEB_REMIX (account) OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals(listOf<String?>(accountSession), script.tokensMadeFor)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
    }

    // --- #332 (0.13.1, signed in): a song behind the age gate, every client "Sign in to confirm
    // your age", the account's web client OK, and then "HEAD 403 with no token" at once and six
    // seconds on, "the video's token of 0 characters, the session's of 0": the song failed. The
    // sign-in had no dataSyncId kept, and the account's tokens were made for it, so for nobody:
    // none at all, not even the video's, which needs no session. ---

    /** The age gate signed in, as #332's walk went, with the stream host refusing an address that carries no token. */
    private fun ageGateWithTheAccount(noTokensFor: Set<String> = emptySet()) = Script(
        says = mapOf(
            "VISIONOS" to listOf(refused(ageGate)),
            "ANDROID_VR" to listOf(refused(ageGate)),
            "IOS" to listOf(refused(ageGate)),
            // The chain's own web client as a visitor, then the same client as the account.
            "WEB_REMIX" to listOf(refused(ageGate), ciphered()),
        ),
        headOf = { url -> if ("&pot=" in url) 200 else 403 },
        playerScript = playerScript,
        solver = solving,
        canSolve = true,
        noTokensFor = noTokensFor,
    )

    @Test
    fun `signed in with no dataSyncId kept, the account's web stream carries the video's token, and the song plays`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = null
        val script = ageGateWithTheAccount()
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, " +
                "WEB_REMIX (account) OK, HEAD 200 with the video's token",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("the visitor's web client carried no cookie, the account's did", listOf("WEB_REMIX" to false, "WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertEquals("one set of tokens, the visitor's, which the account has too: none made for nobody", listOf<String?>(visitor), script.tokensMadeFor)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertTrue(data.validated)
        assertEquals("no wait for an ad that is not there: the first try passed", emptyList<Long>(), script.paused)
    }

    @Test
    fun `a blank dataSyncId is no session either`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = ""
        val script = ageGateWithTheAccount()
        val data = walk(script).getOrThrow()

        assertEquals(listOf<String?>(visitor), script.tokensMadeFor)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
    }

    @Test
    fun `when the account's own tokens cannot be made, its address carries the video's token of the visitor's page, never the visitor's session's`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        val script = ageGateWithTheAccount(noTokensFor = setOf(accountSession))
        val data = walk(script).getOrThrow()

        assertEquals("both were asked for", setOf<String?>(visitor, accountSession), script.tokensMadeFor.toSet())
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("WEB_REMIX (account) OK, HEAD 200 with the video's token"))
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertTrue("the visitor's session's token is never tried as the account's", script.checked.none { "&pot=${Script.SESSION_TOKEN}&" in it })
    }

    // --- #419 (0.13.5, signed in): the age gate, the account's web client OK with both tokens made
    // (the video's of 124 characters, the session's of 140), and every try refused 403, then the
    // song failed. The session's was made for the id as the sign-in keeps it, without the "||"
    // YouTube Music's page writes after it; yt-dlp makes a signed-in stream token for the page's
    // DATASYNC_ID whole. Here YouTube takes only a token made for the session as the page names it. ---

    @Test
    fun `signed in, where the video's token is refused, the account's address plays with a session token made for its id as the page writes it`() {
        remembering("VISIONOS", "ANDROID_VR")
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        val boundToTheAccount = "token-made-for-the-account-session"
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refused(ageGate)),
                "ANDROID_VR" to listOf(refused(ageGate)),
                "IOS" to listOf(refused(ageGate)),
                // The chain's own web client as a visitor, then the same client as the account.
                "WEB_REMIX" to listOf(refused(ageGate), ciphered()),
            ),
            headOf = { url -> if ("&pot=$boundToTheAccount&" in url) 200 else 403 },
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
            sessionTokens = mapOf(accountSession to boundToTheAccount),
        )
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, " +
                "WEB_REMIX (account) OK, HEAD 200 with the session's token, after 6 s",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("the account's made for its id with the bars, the visitor's for the visitor", setOf<String?>(visitor, accountSession), script.tokensMadeFor.toSet())
        assertEquals(asked(boundToTheAccount), data.streamUrl)
        assertTrue(data.validated)
    }

    // --- #420 (0.13.5, signed in, songs only Music Premium members may play): every visitor client
    // UNPLAYABLE, the account's web client OK, its address HEAD 403 and served 16 bytes 2 MB in with
    // the video's token, "found working stream", and the player's load refused at once, three times.
    // YouTube serves an address whose token it does not take for about 70 s of music and refuses at
    // once any request that reaches further, the player's from 0 to the end included
    // (experiments/bugs/403-420, probe_start_vs_far.py, probe_cap_by_time.py). A Premium account's
    // 256 kbps stream is 2 MB in at 65 s. ---

    /** What every visitor client says of such a song, from France on 10 Dec 2026 (OUTPUT-song-reasons.txt there). */
    private val premiumWords = "This video is only available to Music Premium members"
    private val premiumOnly = refused(premiumWords, status = "UNPLAYABLE")

    /** [ciphered] as a Premium account's 256 kbps stream of a 200 s song. */
    private fun ciphered256() = ciphered().let { answer ->
        answer.copy(
            streamingData = answer.streamingData?.let { data ->
                data.copy(adaptiveFormats = data.adaptiveFormats.map { it.copy(bitrate = 256_000, contentLength = 6_400_000) })
            },
        )
    }

    /** How far YouTube serves [ciphered256] with a token it does not take: 70 s of its 200. */
    private val servedFor70s = 70L * 6_400_000 / 200

    private fun premiumSongWithTheAccount(mainSays: PlayerResponse = premiumOnly, headOf: (String) -> Int?) = Script(
        says = mapOf(
            "VISIONOS" to listOf(premiumOnly),
            "ANDROID_VR" to listOf(mainSays),
            "IOS" to listOf(premiumOnly),
            "WEB_REMIX" to listOf(ciphered256()),
            "ANDROID_VR as a new visitor" to listOf(refused(premiumWords, status = "UNPLAYABLE", carrying = newVisitor)),
        ),
        headOf = headOf,
        playerScript = playerScript,
        solver = solving,
        canSolve = true,
    )

    @Test
    fun `signed in, an address served 2 MB in and refused at its end is not taken for working, and the session's token is tried`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        val script = premiumSongWithTheAccount { url -> if ("&pot=${Script.SESSION_TOKEN}&" in url) 200 else 403 }
        script.readsAt = { url, from -> if ("&pot=${Script.SESSION_TOKEN}&" in url || from + 16 <= servedFor70s) 206 else 403 }
        val data = walk(script).getOrThrow()

        assertEquals(asked(Script.SESSION_TOKEN), data.streamUrl)
        assertEquals(
            "VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, IOS UNPLAYABLE, WEB_REMIX (account) OK, HEAD 200 with the session's token, after 6 s",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals(listOf(asked(Script.VIDEO_TOKEN), asked(Script.VIDEO_TOKEN), asked(Script.SESSION_TOKEN)), script.checked)
        // The video's token at once and 6 s on: each read at its end, the last 16 bytes, where the
        // player's request ends, and refused there, at its start too, for the log (#419).
        assertEquals(listOf(6_400_000L - 16, 0L, 6_400_000L - 16, 0L), script.readFrom)
        assertTrue(data.validated)
    }

    @Test
    fun `signed in, an address no token gets served to its end never goes to the player`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        val script = premiumSongWithTheAccount { 403 }
        script.readsAt = { _, from -> if (from + 16 <= servedFor70s) 206 else 403 }
        val failure = walk(script).exceptionOrNull()

        // Every token, then none, and the song ends as it did before the account was asked: in the
        // words of the clients before it (AccountBeforeGone). It used to be handed to the player
        // with the video's token, "HEAD 206 ... by a read past 512 KB", and refused there at once.
        assertEquals(
            listOf(asked(Script.VIDEO_TOKEN), asked(Script.VIDEO_TOKEN), asked(Script.SESSION_TOKEN), asked(null)),
            script.checked,
        )
        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertEquals(premiumWords, failure?.message)
        assertEquals(
            "VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, IOS UNPLAYABLE, WEB_REMIX (account) OK, HEAD 403 with no token, after 6 s",
            YTPlayerUtils.lastStreamTrail,
        )
    }

    @Test
    fun `the main client refusing a Premium-only song in the phone's language is no strike`() {
        // ANDROID_VR is asked in the app's language: its "Premium only" came in French, which the strike rule
        // does not read, and every such song gave it one (97 in #420's log). The clients asked in English
        // said why, so it is the song's refusal.
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        val inFrench = refused("Cette vidéo n'est disponible que pour les membres Music Premium", status = "UNPLAYABLE")
        val script = premiumSongWithTheAccount(mainSays = inFrench) { url -> if ("&pot=${Script.SESSION_TOKEN}&" in url) 200 else 403 }
        script.readsAt = { url, from -> if ("&pot=${Script.SESSION_TOKEN}&" in url || from + 16 <= servedFor70s) 206 else 403 }
        val before = YTPlayerUtils.streamMemory.strikes["ANDROID_VR"]
        val data = walk(script).getOrThrow()

        assertTrue(data.validated)
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty(), "ANDROID_VR UNPLAYABLE" in YTPlayerUtils.lastStreamTrail.orEmpty())
        assertEquals("no new strike for the song's own refusal", before, YTPlayerUtils.streamMemory.strikes["ANDROID_VR"])
    }

    @Test
    fun `an app without a visitorData makes the web client's tokens for the one the main client's answer brought`() {
        YouTube.visitorData = null
        val script = Script(
            says = mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS" to listOf(refused(ageGate)),
                "WEB_REMIX" to listOf(ciphered()),
            ),
            headOf = { url -> if ("&pot=" in url) 200 else 403 },
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(script).getOrThrow()

        assertEquals(visitor, YouTube.visitorData)
        assertEquals("made for the visitorData taken in this walk, not for none", listOf<String?>(visitor), script.tokensMadeFor)
        assertEquals("ANDROID_VR LOGIN_REQUIRED, VISIONOS LOGIN_REQUIRED, WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
    }

    // --- Signed in, a song every client calls gone is asked of the account before it is called so. ---
    // 21 Oct 2026, his phone: a radio song tapped 13 times, every client "This video is not
    // available" in 0.6 s, and the account never asked: the web client is passed over once the
    // clients before it call a song gone, and the account's turn is on the web client.

    private fun signedIn() {
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
    }

    /** Every client calls the song gone; [account] is what the web client says as the account. */
    private fun goneButFor(account: Any, heads: Map<String, Int?> = emptyMap()) = Script(
        says = mapOf(
            "VISIONOS" to listOf(goneWords),
            "ANDROID_VR" to listOf(goneWords),
            "IOS" to listOf(goneWords),
            "WEB_REMIX" to listOf(account),
            "ANDROID_VR as a new visitor" to listOf(refused("This video is not available", status = "UNPLAYABLE", carrying = newVisitor)),
        ),
        heads = heads,
        playerScript = playerScript,
        solver = solving,
        canSolve = true,
    )

    @Test
    fun `signed in, a song every client calls gone is asked of the account, and plays when the account is served`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        val script = goneButFor(ciphered())
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, IOS UNPLAYABLE, WEB_REMIX (account) OK, HEAD 200 with the video's token",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("the visitor's web client is still passed over, the account asked", listOf("WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertEquals("with tokens made for the account", listOf<String?>(accountSession), script.tokensMadeFor)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertTrue(data.validated)
        assertTrue("a song the account served is not a reason to ask as the account first", YTPlayerUtils.streamMemory.worked?.contains("account") != true)
    }

    @Test
    fun `signed in, a song the account calls gone as well is called gone, once asked, with the account's word on it`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        val script = goneButFor(goneWords)
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertEquals("in the words of the first client, as before", "This video is not available", failure?.message)
        assertTrue("the account said so too", (failure as YTPlayerUtils.SongUnavailable).byTheAccountToo)
        assertEquals(listOf("WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertEquals("VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, IOS UNPLAYABLE, WEB_REMIX (account) UNPLAYABLE", YTPlayerUtils.lastStreamTrail)
        assertFalse("a song that is gone does not back the app off", Throttle.isBlocked)
    }

    @Test
    fun `signed out, a song the clients before it call gone is asked of the web client as a visitor, and plays when it is served`() {
        // It used to be called gone with the web client never asked (issue #82).
        remembering("VISIONOS", "ANDROID_VR")
        val script = goneButFor(ciphered())
        val data = walk(script).getOrThrow()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "WEB_REMIX"), script.askedOf)
        assertEquals("as a visitor", listOf("WEB_REMIX" to false), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertTrue(data.validated)
    }

    @Test
    fun `signed out, a song every client calls gone, the web client too, is called gone with no account's word on it`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = goneButFor(refused("Video unavailable", status = "UNPLAYABLE"))
        val failure = walk(script).exceptionOrNull()

        assertEquals(listOf("VISIONOS", "ANDROID_VR", "WEB_REMIX", "IOS"), script.askedOf)
        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertFalse("no account to have said anything", (failure as YTPlayerUtils.SongUnavailable).byTheAccountToo)
    }

    @Test
    fun `signed out, the web client is asked once in a walk before a song is called gone, and once every few minutes while songs in a row are`() {
        var now = 1_000_000L
        YTPlayerUtils.probeClock = { now }
        val gone = refused("Video unavailable", status = "UNPLAYABLE")
        assertTrue(walkSong("TESTVIDEO01", goneButFor(gone)).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        // The second song in a row called gone is walked twice (issue #28): the web client once.
        val second = goneButFor(gone)
        assertTrue(walkSong("TESTVIDEO02", second).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        assertTrue("walked again with a new visitorData: ${second.askedOf}", "ANDROID_VR as a new visitor" in second.askedOf)
        assertEquals("the web client once, in the first pass: ${second.askedOf}", 1, second.askedOf.count { it == "WEB_REMIX" })
        // A connection YouTube turns away calls every song gone (issues #28, #376, #380). The web client, the rung kept
        // for that day, is asked of the third song once,
        val third = goneButFor(gone)
        assertTrue(walkSong("TESTVIDEO03", third).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        assertEquals("the web client once: ${third.askedOf}", 1, third.askedOf.count { it == "WEB_REMIX" })
        // not of every song after it,
        now += StreamCheck.WEB_PROBE_EVERY_MS - 1
        val fourth = goneButFor(ciphered())
        assertTrue(walkSong("TESTVIDEO04", fourth).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        assertFalse("the web client was asked again too soon: ${fourth.askedOf}", "WEB_REMIX" in fourth.askedOf)
        // and again once the time has passed: it serves, as a visitor, and the run is over.
        now += 1
        val fifth = goneButFor(ciphered())
        val data = walkSong("TESTVIDEO05", fifth).getOrThrow()
        assertEquals("as a visitor", listOf("WEB_REMIX" to false), fifth.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertTrue(data.validated)
        // The songs after ask it by the usual rule, at once.
        val sixth = goneButFor(ciphered())
        walkSong("TESTVIDEO06", sixth).getOrThrow()
        assertEquals(sixth.askedOf.toString(), 1, sixth.askedOf.count { it == "WEB_REMIX" })
    }

    @Test
    fun `signed in, the account is not asked when another client's request got no answer, and the song is not called gone`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        // What has become of the song is open: the network's path, not the account's (Recovery).
        val script = Script(
            says = mapOf("VISIONOS" to listOf(goneWords), "ANDROID_VR" to listOf(goneWords), "IOS" to listOf(UnknownHostException("no address")), "WEB_REMIX" to listOf(ciphered())),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val failure = walk(script).exceptionOrNull()

        assertFalse("the account was not asked: ${script.carriedInOrder}", script.carriedInOrder.any { it.second })
        assertTrue(failure != null)
        assertFalse(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
    }

    @Test
    fun `signed in, the account is asked once in a walk, though the walk goes round again with a new visitorData`() {
        signedIn()
        assertTrue(walkSong("TESTVIDEO01", goneButFor(goneWords)).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
        // The second song in a row called gone is walked twice (issue #28).
        val second = goneButFor(goneWords)
        val failure = walkSong("TESTVIDEO02", second).exceptionOrNull()

        assertTrue("walked again with a new visitorData: ${second.askedOf}", "ANDROID_VR as a new visitor" in second.askedOf)
        assertEquals("the account once, in the first pass: ${second.carriedInOrder}", 1, second.carriedInOrder.count { it == ("WEB_REMIX" to true) })
        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable && failure.byTheAccountToo)
    }

    @Test
    fun `whatever else the account answers, the song is called gone on what the other clients said, and nothing of the account's answer is counted`() {
        // The bot check, the age gate, no answer at all, an OK whose address is refused: none of
        // them says the song is there to be had. The account's own refusals go to no throttle.
        for (accountSays in listOf<Any>(refused(bot), refused(ageGate), UnknownHostException("no address"), ciphered())) {
            Throttle.clear("the next case")
            YTPlayerUtils.forgetGoneInARow()
            remembering("VISIONOS", "ANDROID_VR")
            signedIn()
            val script = goneButFor(accountSays, heads = mapOf("web-remix" to 403))
            val failure = walk(script).exceptionOrNull()

            assertTrue("$accountSays: $failure", failure is YTPlayerUtils.SongUnavailable)
            assertEquals("This video is not available", failure?.message)
            assertFalse("$accountSays: the account did not say it is gone", (failure as YTPlayerUtils.SongUnavailable).byTheAccountToo)
            assertEquals("$accountSays: asked once", 1, script.carriedInOrder.count { it == ("WEB_REMIX" to true) })
            assertFalse("$accountSays: nothing told to the throttle", Throttle.isBlocked)
        }
    }

    @Test
    fun `signed in, the account is not asked while two other songs in a row were called gone, the visitor's web client is, and the account is again once a song plays`() {
        // A connection YouTube turns away (issues #28, #376, #380) calls every song gone: the account is not asked once
        // more for each of them, and the web client as a visitor is, now and then (StreamCheck.webProbeDue).
        signedIn()
        walkSong("TESTVIDEO01", goneButFor(goneWords))
        walkSong("TESTVIDEO02", goneButFor(goneWords))
        val third = goneButFor(ciphered())
        walkSong("TESTVIDEO03", third).getOrThrow()

        assertFalse("the account was asked: ${third.carriedInOrder}", third.carriedInOrder.any { it.second })
        assertTrue("the visitor's web client was not asked: ${third.carriedInOrder}", ("WEB_REMIX" to false) in third.carriedInOrder)

        // A song that plays ends the run, and the account is asked again.
        val after = goneButFor(ciphered())
        walkSong("TESTVIDEO04", after).getOrThrow()
        assertTrue(after.carriedInOrder.toString(), ("WEB_REMIX" to true) in after.carriedInOrder)
    }

    // --- The developer's "YouTube turns the connection away" (FaultInjection.Mode.TURNED_AWAY): the day of issues #376 and #380, played out. ---

    @Test
    fun `with the connection turned away on purpose every client answers the song is gone, and the web client asked for real plays it`() {
        remembering("VISIONOS", "ANDROID_VR")
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.TURNED_AWAY)
        try {
            // Every client would serve; the walk may use only the web client's answer, asked for real.
            val script = Script(
                says = mapOf(
                    "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                    "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201")),
                    "WEB_REMIX" to listOf(ciphered()),
                    "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                ),
                playerScript = playerScript,
                solver = solving,
                canSolve = true,
            )
            val data = walk(script).getOrThrow()

            assertEquals(listOf("VISIONOS", "ANDROID_VR", "WEB_REMIX"), script.askedOf)
            assertEquals("as a visitor, and for real", listOf("WEB_REMIX" to false), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
            assertEquals("VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, WEB_REMIX OK, HEAD 200 with the video's token", YTPlayerUtils.lastStreamTrail)
            assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
            assertTrue(data.validated)
            assertEquals("one song the web client played teaches StreamOrder nothing", "VISIONOS", YTPlayerUtils.streamMemory.worked)
        } finally {
            FaultInjection.set(FaultInjection.Mode.NONE)
        }
    }

    @Test
    fun `with the connection turned away on purpose, signed in, the account's web client is the one asked for real`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.TURNED_AWAY)
        try {
            val script = Script(
                says = mapOf(
                    "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                    "ANDROID_VR" to listOf(playable("ANDROID_VR", loudness = 3.0, seconds = "201")),
                    "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                    "WEB_REMIX" to listOf(ciphered()),
                ),
                playerScript = playerScript,
                solver = solving,
                canSolve = true,
            )
            val data = walk(script).getOrThrow()

            assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS", "WEB_REMIX"), script.askedOf)
            assertEquals("the account's, not the visitor's", listOf("WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
            assertEquals("with tokens made for the account", listOf<String?>(accountSession), script.tokensMadeFor)
            assertEquals(
                "VISIONOS UNPLAYABLE, ANDROID_VR UNPLAYABLE, IOS UNPLAYABLE, WEB_REMIX (account) OK, HEAD 200 with the video's token",
                YTPlayerUtils.lastStreamTrail,
            )
            assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        } finally {
            FaultInjection.set(FaultInjection.Mode.NONE)
        }
    }

    @Test
    fun `a walk for another copy of the song is not asked of the account, only the song's own`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        val script = goneButFor(ciphered())
        val failure = runBlocking(YTPlayerUtils.OfAnotherCopy()) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SongUnavailable)
        assertFalse("WEB_REMIX" in script.askedOf)
    }

    @Test
    fun `the same song called gone again and again is one song, and is never walked again with a new visitorData`() {
        // Issue #28's rule is about songs in a row. His thirteen taps on one song are not a run.
        signedIn()
        repeat(13) { tap ->
            val again = goneButFor(goneWords)
            assertTrue(walkSong("TESTVIDEO01", again).exceptionOrNull() is YTPlayerUtils.SongUnavailable)
            assertFalse("tap ${tap + 1}: ${again.askedOf}", "ANDROID_VR as a new visitor" in again.askedOf)
        }
        // Another song called gone after it is the second of a run, and gets its try.
        val another = goneButFor(goneWords)
        walkSong("TESTVIDEO02", another)
        assertTrue(another.askedOf.toString(), "ANDROID_VR as a new visitor" in another.askedOf)
    }

    // --- A slow link: the check's longer try, and a refusal the player met where the check said nothing. ---

    @Test
    fun `on a network taken for slow, the web client's check gets the longer try, and an app client's never`() {
        // The web client never plays unchecked, so a check that cannot answer in 3 s, a new
        // connection's four or five round trips at 0.7 s and more, cost it every song.
        remembering("WEB_REMIX", "ANDROID_VR", "VISIONOS")
        fun web() = Script(says = mapOf("WEB_REMIX" to listOf(ciphered())), playerScript = playerScript, solver = solving, canSolve = true)
        NetworkPace.foundSlow()
        val slow = web()
        walk(slow).getOrThrow()
        assertEquals(listOf(asked(Script.VIDEO_TOKEN)), slow.patientChecks.toList())

        NetworkPace.forget()
        val quick = web()
        walk(quick).getOrThrow()
        assertEquals("not while the network answers in time", emptyList<String>(), quick.patientChecks.toList())

        NetworkPace.foundSlow()
        remembering("VISIONOS", "ANDROID_VR")
        val app = Script(today)
        walk(app).getOrThrow()
        assertEquals("VISIONOS plays unchecked when its check is late: it waits as before", emptyList<String>(), app.patientChecks.toList())
    }

    @Test
    fun `when the player was refused VISIONOS's unchecked address, its next silent check is taken for refused and a new visitorData is tried`() {
        // Issue #17 on a slow link: the visitorData distrusted, so every VISIONOS address is
        // refused, and no check answers in time to say so. The player got the 403 instead, and
        // the walk after it used to hand the player the same refused address again, unchecked.
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
            ),
            heads = mapOf("VISIONOS" to null, "IOS" to null),
        )
        val data = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", setOf("VISIONOS"), null, refusedByPlayer = setOf("VISIONOS"))) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.getOrThrow()

        assertTrue("a new visitorData was asked for: ${script.askedOf}", "ANDROID_VR as a new visitor" in script.askedOf)
        assertEquals(newVisitor, YouTube.visitorData)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertFalse(data.validated)
        assertNull("taken for refused on the player's word, which is no strike", YTPlayerUtils.streamMemory.strikes["VISIONOS"])
    }

    // --- A new visitorData on a slow link, and a pass with one cut off by the resolve's limit. ---

    @Test
    fun `on a network taken for slow, a new visitorData is waited for as long as the walk's own requests`() {
        remembering("VISIONOS", "ANDROID_VR")
        RouteTimes.playerCapMs = 100
        RouteTimes.playerSlowCapMs = 1_000
        NetworkPace.foundSlow()
        // Every answer at 40 ms, under the short limit and slow enough not to end the slow spell;
        // the main client's answer that carries a new visitorData at 300 ms, past the short limit.
        fun late(answer: Any) = Late(40, answer)
        val script = Script(
            mapOf(
                "VISIONOS" to listOf(late(refused(bot)), late(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
                "ANDROID_VR" to listOf(late(refused(bot))),
                "IOS" to listOf(late(refused(bot))),
                "ANDROID_VR as a new visitor" to listOf(Late(300, refused(bot, carrying = newVisitor))),
            ),
        )
        val data = walk(script).getOrThrow()

        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals(newVisitor, YouTube.visitorData)
    }

    @Test
    fun `a pass with a new visitorData cut off by the resolve's limit puts the old one back, and the next song does not pay for another`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            mapOf(
                "VISIONOS" to listOf(refused(bot), Hang),
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
            ),
        )
        val cut = runCatching {
            runBlocking { withinResolveTime(limitMs = 400) { YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script) } }
        }.exceptionOrNull()
        assertTrue("cut by the limit: $cut", cut is StepTimedOut)
        assertTrue("the second pass was under way", "ANDROID_VR as a new visitor" in script.askedOf)
        // The walk is cancelled from outside, and lets go of the new visitorData as it stops.
        val until = System.nanoTime() + 2_000_000_000L
        while (YouTube.visitorData != visitor && System.nanoTime() < until) Thread.sleep(20)
        assertEquals("the visitorData the app had is back", visitor, YouTube.visitorData)

        val next = Script(
            mapOf(
                "VISIONOS" to listOf(refused(bot)),
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
            ),
        )
        walk(next)
        assertFalse("the try that came to nothing is not made again at once: ${next.askedOf}", "ANDROID_VR as a new visitor" in next.askedOf)
    }

    @Test
    fun `a refusal in the player of the account's address does not rest the account, and playback always as the account stays so`() {
        YouTube.cookie = "SAPISID=made-up"
        YouTube.dataSyncId = "ACCOUNT-DATASYNC-ID"
        YTPlayerUtils.authMode = PlaybackAuthMode.ALWAYS
        remembering("VISIONOS", "ANDROID_VR")
        // A 403 mid-song on the account's checked address, as MusicService.changeRoute reports it.
        // Struck, the account rested half an hour and VISIONOS served every song as a visitor.
        YTPlayerUtils.strike("WEB_REMIX (account)", "load refused (HTTP 403)")
        assertNull(YTPlayerUtils.streamMemory.strikes["WEB_REMIX (account)"])
        assertFalse("WEB_REMIX (account)" in YTPlayerUtils.streamMemory.refusedAt.keys)

        val script = Script(
            says = mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "WEB_REMIX" to listOf(ciphered()),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            ),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        walk(script).getOrThrow()
        assertEquals("still asked as the account first", "WEB_REMIX" to true, script.carriedInOrder.first { it.first != "ANDROID_VR" })
    }

    @Test
    fun `on mobile data the web client is not got ready ahead, even while VISIONOS rests`() {
        // A WebView, its po tokens and maybe the player script, every ten minutes, for a client
        // that may never be asked: on a network that costs data, only when its turn comes.
        remembering("VISIONOS_104", "ANDROID_VR", "VISIONOS")
        YTPlayerUtils.identitiesInChain = true
        val script = Script(
            says = mapOf("VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200"))),
            canSolve = true,
            metered = true,
        )
        walk(script).getOrThrow()
        assertEquals(0, script.webWarmed)
    }

    @Test
    fun `an OK answer in words that call the song gone, whose address passes, plays and leaves what the others said`() {
        // Never seen, cheap to guard: no strike was noted for such an answer, so none is taken
        // back when its address passes. The last one noted, another client's, used to go instead,
        // or with none noted the walk threw and the song ended as "Unknown error".
        val oddlyWorded = playable("VISIONOS", loudness = 5.0, seconds = "200").copy(
            playabilityStatus = PlayerResponse.PlayabilityStatus("OK", "This video is not available"),
        )
        val script = Script(mapOf("ANDROID_VR" to listOf(refused(bot)), "VISIONOS" to listOf(oddlyWorded)))
        val data = walk(script).getOrThrow()
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertTrue("ANDROID_VR's refusal is still remembered", "ANDROID_VR" in YTPlayerUtils.streamMemory.refusedAt.keys)

        remembering("VISIONOS", "ANDROID_VR")
        assertTrue("asked first, with nothing noted before it", walk(Script(mapOf("VISIONOS" to listOf(oddlyWorded)))).isSuccess)
    }

    // ---- SABR, the last rung ----

    /** Every direct address refused, as on the day they stop: each client's check gets 403. */
    private fun refusedEverywhere(vararg instead: Pair<String, List<Any>>, sabrFrom: Set<String> = setOf("VISIONOS"), sabrGives: Boolean = true) = Script(
        says = mapOf(
            "ANDROID_VR" to listOf(refused(bot)),
            "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
        ) + instead,
        heads = mapOf("VISIONOS" to 403, "VISIONOS_104" to 403, "VISIONOS_SAFARI" to 403, "IOS" to 403),
        sabrFrom = sabrFrom,
        sabrGives = sabrGives,
    )

    @Test
    fun `SABR takes over a walk YouTube turned down, from this walk's VISIONOS answer`() {
        val script = refusedEverywhere()
        val data = walk(script).getOrThrow()
        assertTrue(data.streamUrl.startsWith("sabr://"))
        val asked = script.sabrAsked.single()
        assertEquals(YouTubeClient.VISIONOS, asked.answer.client)
        assertEquals("paced by the song played", "TESTVIDEO01", asked.clockId)
        assertFalse(asked.forDownload)
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty(), YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("VISIONOS SABR OK"))
    }

    @Test
    fun `a song YouTube turned down over SABR twice in a row is given no third start, and the walk ends in its own words`() {
        // Issue #138: SabrOver makes no start while the song rests (SabrRefusedTwiceTest). The walk
        // used to come back to this rung at every load and every quiet retry, sixteen times a song.
        val script = refusedEverywhere(sabrGives = false)
        val failure = walk(script).exceptionOrNull()
        assertEquals("the rung asked for the answer it had, and was given nothing", 1, script.sabrAsked.size)
        assertEquals("the walk's own error, as without SABR", "YouTube refused the stream (HTTP 403)", failure?.message)
        assertTrue("YouTube's word, not a want of an answer: $failure", failure is PlaybackException && !StreamOrder.networkDidNotAnswer(failure))
        // As the loader hands it to the player, which then stops or skips: no quiet retry walks here again.
        val stopped = androidx.media3.exoplayer.ExoPlaybackException.createForSource(
            androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException(failure!!),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertEquals(Recovery.Kind.FINAL, Recovery.kind(stopped))
    }

    @Test
    fun `SABR may take over only what YouTube turned down, never a walk that heard nothing or a song it calls gone`() {
        assertTrue("the bot check", YTPlayerUtils.sabrMayTakeOver(PlaybackException(bot, null, PlaybackException.ERROR_CODE_REMOTE_ERROR)))
        assertTrue("every address refused", YTPlayerUtils.sabrMayTakeOver(PlaybackException("YouTube refused the stream (HTTP 403)", null, PlaybackException.ERROR_CODE_REMOTE_ERROR)))
        assertTrue("a sign-in asked for, in words of its own or the bot check's", YTPlayerUtils.sabrMayTakeOver(YTPlayerUtils.SignInWanted("Please sign in")))
        // An OK answer with no direct address in it, which is what a client that streams only over SABR gives.
        assertTrue("no address given", YTPlayerUtils.sabrMayTakeOver(Exception("Missing stream expire time")))
        assertFalse("no network", YTPlayerUtils.sabrMayTakeOver(UnknownHostException("music.youtube.com")))
        assertFalse("our own limit", YTPlayerUtils.sabrMayTakeOver(StepTimedOut("stream check", 3_000)))
        assertFalse("YouTube's own server failing", YTPlayerUtils.sabrMayTakeOver(serverError()))
        assertFalse("a song YouTube calls gone", YTPlayerUtils.sabrMayTakeOver(YTPlayerUtils.SongUnavailable("This video is not available")))
        assertFalse(YTPlayerUtils.sabrMayTakeOver(null))
    }

    @Test
    fun `a walk that heard nothing is not taken over by SABR, and mid-song goes back to the player to be tried again`() {
        // Every check silent and nothing played unchecked: the stream servers are not answering,
        // and SABR would ask the same network. Mid-song this goes back to media3, which tries the
        // walk again while the buffer plays (Recovery.resolveFailed, 21 Oct 2026).
        RouteTimes.headWaitMs = 50
        RemoteRoutes.current = RemoteRoutes.Block("unchecked-off", emptyList(), emptyList(), Long.MAX_VALUE, hedge = true, uncheckedPlay = false, watchdog = true)
        val script = Script(
            says = mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("VISIONOS" to null, "IOS" to null),
            sabrFrom = setOf("VISIONOS"),
        )
        val failure = walk(script).exceptionOrNull()
        assertTrue("the network's: $failure", failure != null && StreamOrder.networkDidNotAnswer(failure))
        assertEquals("no start over SABR", 0, script.sabrAsked.size)
        val error = PlaybackException("Timeout", failure, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        assertTrue(Recovery.resolveFailed(1_500_000, failure!!, error) is Recovery.ResolveNoAnswer)
    }

    @Test
    fun `an answer from before this walk is never started from`() {
        // VISIONOS gave no answer this time, and IOS's address was refused: the only VISIONOS
        // answer kept is one of two hours ago, its streaming address long dead.
        RouteTimes.playerCapMs = 150
        val script = refusedEverywhere("VISIONOS" to listOf(Hang))
        script.answers.put(
            PlayerAnswers.Answer(
                "TESTVIDEO01", YouTubeClient.VISIONOS, sabrText(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                at = System.currentTimeMillis() - 2 * 3_600_000L,
            )
        )
        val result = walk(script)
        assertEquals(0, script.sabrAsked.size)
        assertEquals("the walk's own error, as without SABR", "YouTube refused the stream (HTTP 403)", result.exceptionOrNull()?.message)
    }

    @Test
    fun `VISIONOS's other identities keep their own answers, and SABR starts from the newest OK one, as the identity that got it`() {
        YTPlayerUtils.identitiesInChain = true
        val script = refusedEverywhere(
            // OK the first time, the bot check under the new visitorData.
            "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"), refused(bot)),
            "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
            "VISIONOS_SAFARI" to listOf(refused(bot)),
            sabrFrom = setOf("VISIONOS", "VISIONOS_104", "VISIONOS_SAFARI"),
        )
        walk(script).getOrThrow()
        assertEquals(YouTubeClient.VISIONOS_1_04, script.sabrAsked.single().answer.client)
        assertEquals(
            "no refusal took an OK answer's place",
            setOf(YouTubeClient.VISIONOS, YouTubeClient.VISIONOS_1_04),
            script.answers.of("TESTVIDEO01", "VISIONOS").map { it.client }.toSet(),
        )
    }

    @Test
    fun `mid-song, SABR is asked for the stream the player has bytes of`() {
        val both = playable("VISIONOS", loudness = 5.0, seconds = "200").let { a ->
            val opus = a.streamingData!!.adaptiveFormats.single()
            val aac = opus.copy(itag = 140, mimeType = "audio/mp4; codecs=\"mp4a.40.2\"", bitrate = 130_000, contentLength = 2_000_000, url = "https://VISIONOS.example/videoplayback?itag=140")
            a.copy(streamingData = a.streamingData!!.copy(adaptiveFormats = listOf(opus, aac)))
        }
        val script = refusedEverywhere("VISIONOS" to listOf(both))
        val data = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", emptySet(), 140 to 2_000_000L)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.getOrThrow()
        assertEquals("the encoding the player has bytes of", 140, script.sabrAsked.single().data.format.itag)
        assertEquals(140, data.format.itag)
    }

    @Test
    fun `a stand-in's stream over SABR is paced by the song the player asked for`() {
        val script = refusedEverywhere()
        runBlocking(YTPlayerUtils.RouteWish("ASKEDSONG01", emptySet(), null)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.getOrThrow()
        val asked = script.sabrAsked.single()
        assertEquals("the player's clock names the song it plays", "ASKEDSONG01", asked.clockId)
        assertEquals("the start is the stand-in's own", "TESTVIDEO01", asked.answer.videoId)
    }

    @Test
    fun `with the maintainer's switch off, SABR takes nothing over and the walk ends as it always did`() {
        RemoteRoutes.current = RemoteRoutes.Block("sabr-off", emptyList(), emptyList(), Long.MAX_VALUE, hedge = true, uncheckedPlay = true, watchdog = true, sabr = false)
        val script = refusedEverywhere()
        val result = walk(script)
        assertEquals(0, script.sabrAsked.size)
        assertEquals("YouTube refused the stream (HTTP 403)", result.exceptionOrNull()?.message)
    }

    // --- Issue #124: YouTube wanting a sign-in, and the walk saying so. ---
    // 10 Nov 2026, a Pixel 7 Pro on a VPN, signed in: VISIONOS (under its three names), ANDROID_VR,
    // the web client as a visitor and IOS all answered LOGIN_REQUIRED, the web client as the account
    // answered OK with an address the app could not decipher, and the walk ended in that last
    // answer as "Missing stream expire time", which the player showed as "Unknown error".

    /** A solver that hands n back as it came, as NewPipeExtractor's did on 9 Oct 2026: the address stays ciphered. */
    private val idleSolver: suspend (List<String>, List<String>) -> ChallengeSolver.Solved = { signatures, ns ->
        ChallengeSolver.Solved(signatures.associateWith { "UNSCRAMBLED" }, ns.associateWith { it })
    }

    /** What the log of #124 shows every anonymous route answering, and the account's web client, whose cipher is left as it is. */
    private fun everyRouteAsksForASignIn() = Script(
        says = mapOf(
            "VISIONOS" to listOf(refused(bot)),
            "ANDROID_VR" to listOf(refused(bot)),
            "VISIONOS_104" to listOf(refused(bot)),
            "VISIONOS_SAFARI" to listOf(refused(bot)),
            // The chain's own web client as a visitor, then the same client as the account.
            "WEB_REMIX" to listOf(refused(bot), ciphered()),
            "IOS" to listOf(refused(bot)),
            "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
        ),
        playerScript = playerScript,
        solver = idleSolver,
        canSolve = true,
    )

    @Test
    fun `signed in on a VPN, every route asks for a sign-in and the account's address cannot be deciphered, the walk says what YouTube asked`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        val script = everyRouteAsksForASignIn()
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SignInWanted)
        assertEquals("YouTube's own words, which the throttle and the error screen read", bot, failure?.message)
        assertTrue(YTPlayerUtils.isSignInWanted(failure))
        assertFalse("not the bare error the listener can only call unknown", failure?.message.orEmpty().contains("expire time"))
        assertTrue(
            YTPlayerUtils.lastStreamTrail.orEmpty(),
            YTPlayerUtils.lastStreamTrail.orEmpty().endsWith(
                "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 LOGIN_REQUIRED, VISIONOS_SAFARI LOGIN_REQUIRED, " +
                    "WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, WEB_REMIX (account) OK, address not deciphered"
            ),
        )
        assertEquals("the account's web client was asked, as the account", listOf("WEB_REMIX" to false, "WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertTrue("the throttle hears it, as it hears the bot check", Throttle.isBlocked)
    }

    @Test
    fun `the player's quiet retries leave it alone, and SABR may still take it over`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        val failure = walk(everyRouteAsksForASignIn()).exceptionOrNull()!!

        val stopped = androidx.media3.exoplayer.ExoPlaybackException.createForSource(
            androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException(failure),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertEquals(Recovery.Kind.FINAL, Recovery.kind(stopped))
        assertTrue("YouTube answered and turned the direct addresses down", YTPlayerUtils.sabrMayTakeOver(failure))
        assertFalse("and it is not a song that is gone", YTPlayerUtils.isUnavailableSong(failure))
    }

    @Test
    fun `signed out, every route asking for a sign-in ends as YouTube's words, found as a sign-in wanted`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            mapOf(
                "VISIONOS" to listOf(refused(bot)),
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
            )
        )
        val failure = walk(script).exceptionOrNull()

        assertEquals(bot, failure?.message)
        assertTrue(YTPlayerUtils.isSignInWanted(failure))
    }

    @Test
    fun `an OK with no address after a sign-in was asked for is a sign-in wanted, whatever the last client was`() {
        remembering("VISIONOS", "ANDROID_VR")
        // The bot check from IOS, then VISIONOS's OK that holds no address at all, which is what a client that streams only over SABR gives.
        YTPlayerUtils.streamMemory = Memory("IOS", mapOf("ANDROID_VR" to System.currentTimeMillis() - 60_000, "VISIONOS" to System.currentTimeMillis() - 60_000))
        val script = Script(
            mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(refused(bot)),
                "VISIONOS" to listOf(withoutAddress(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
            )
        )
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SignInWanted)
        assertEquals("IOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, VISIONOS OK, no address", YTPlayerUtils.lastStreamTrail)
    }

    @Test
    fun `an OK with nothing to fetch after no sign-in was asked for ends as it always did`() {
        remembering("VISIONOS", "ANDROID_VR")
        // Nothing here asks for a sign-in: the main client's bot check is its own and routine, and VISIONOS says something else.
        val script = Script(
            mapOf(
                "VISIONOS" to listOf(refused("Something went wrong", status = "ERROR")),
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(withoutAddress(playable("IOS", loudness = 5.0, seconds = "200"))),
            )
        )
        val failure = walk(script).exceptionOrNull()

        assertFalse(failure.toString(), failure is YTPlayerUtils.SignInWanted)
        assertEquals("Missing stream expire time", failure?.message)
        assertFalse(YTPlayerUtils.isSignInWanted(failure))
    }

    // --- Issue #400: a song private to the account. ---
    // 7 Dec 2026, 0.13.5 on a Galaxy S25 Ultra, signed in, no VPN: song after song every client
    // answered LOGIN_REQUIRED, the account's web client answered OK, "address not deciphered (the
    // address is not on a stream host)", and the walk ended as "Missing stream expire time", which
    // the player showed as "Unknown error". The song, bNJGurV6fV4, is a private video: asked as a
    // visitor on 8 Dec, VISIONOS said "Please sign in" and the web client "This video is private"
    // (experiments/features/fix-400/OUTPUT-2.txt). A song uploaded to YouTube Music is one, and
    // InnerTubeX finds the account's address for such a song on YouTube's own site.

    /** VISIONOS's words for a private video, and the web client's: both LOGIN_REQUIRED. */
    private val pleaseSignIn = "Please sign in"
    private val privateVideo = "This video is private"

    /** The account's answer for a song private to it: OK, and its address in a cipher as every web client's is, at [inner]. */
    private fun accountAnswerAt(inner: String) = playable("WEB_REMIX", loudness = 4.0, seconds = "200").let { answer ->
        val cipher = "s=SCRAMBLED&sp=sig&url=" + URLEncoder.encode(inner, "UTF-8")
        answer.copy(
            streamingData = answer.streamingData?.let { data ->
                data.copy(adaptiveFormats = data.adaptiveFormats.map { it.copy(url = null, signatureCipher = cipher) })
            },
        )
    }

    /** The account's address for a private song on no host the app fetches from: neither a stream host nor an upload's. */
    private fun privateToTheAccount() = accountAnswerAt("https://rr1---sn-test.example.org/videoplayback?itag=251&n=ISSUED")

    /** The account's address for a song somebody uploaded to YouTube Music, on YouTube's own site, as InnerTubeX finds them (#282). */
    private fun uploadForTheAccount() = accountAnswerAt("https://rr1---sn-test.c.youtube.com/videoplayback?itag=251&n=ISSUED")

    /** [uploadForTheAccount] solved, with the account's video token and the play's name on it, as it is fetched. */
    private val uploadAsked =
        "https://rr1---sn-test.c.youtube.com/videoplayback?itag=251&n=SOLVED&sig=UNSCRAMBLED&pot=${Script.VIDEO_TOKEN}&cpn=${Script.CPN}"

    /**
     * #400's walk: every route turns the song down in [routes]' words, the web client as a visitor
     * calling it private, the main client with its routine bot check, and [account] is what the
     * account's web client says.
     */
    private fun privateSong(
        account: Any = privateToTheAccount(),
        routes: String = pleaseSignIn,
        solver: suspend (List<String>, List<String>) -> ChallengeSolver.Solved = solving,
    ) = Script(
        says = mapOf(
            "VISIONOS" to listOf(refused(routes)),
            "ANDROID_VR" to listOf(refused(bot)),
            "VISIONOS_104" to listOf(refused(routes)),
            "VISIONOS_SAFARI" to listOf(refused(routes)),
            // The chain's own web client as a visitor, then the same client as the account.
            "WEB_REMIX" to listOf(refused(if (routes == pleaseSignIn) privateVideo else routes), account),
            "IOS" to listOf(refused(routes)),
            // Only after the bot check from VISIONOS: see resolveWithNewVisitor.
            "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
        ),
        playerScript = playerScript,
        solver = solver,
        canSolve = true,
    )

    @Test
    fun `signed in, a song the account is given off the stream hosts fails as a private song, where it read Unknown error`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        val script = privateSong()
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.PrivateSong)
        assertFalse("not the bare error the listener can only call unknown", failure?.message.orEmpty().contains("expire time"))
        assertEquals(
            "the trail of #400, word for word",
            "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 LOGIN_REQUIRED, VISIONOS_SAFARI LOGIN_REQUIRED, " +
                "WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, WEB_REMIX (account) OK, address not deciphered",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("the account's web client was asked, as the account", listOf("WEB_REMIX" to false, "WEB_REMIX" to true), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertEquals("an address off the stream hosts is never fetched, not even for its check", emptyList<String>(), script.checked)
        assertEquals("nor solved: the song fails at once", emptyList<Pair<List<String>, List<String>>>(), script.solved)
        // Neither a sign-in wanted nor a song that is gone: the network is fine and the song is there.
        assertFalse(YTPlayerUtils.isSignInWanted(failure))
        assertFalse(YTPlayerUtils.isUnavailableSong(failure))
        assertFalse("the throttle hears nothing of it", Throttle.isBlocked)
        // YouTube's word on the song: the player does not try it again by itself.
        val stopped = androidx.media3.exoplayer.ExoPlaybackException.createForSource(
            androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException(failure!!),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertTrue("found where the player hands it over", YTPlayerUtils.isPrivateSong(stopped))
        assertEquals(Recovery.Kind.FINAL, Recovery.kind(stopped))
    }

    @Test
    fun `with playback always as the account, a private song says so too, not the last refusal's raw words`() {
        signedIn()
        YTPlayerUtils.authMode = PlaybackAuthMode.ALWAYS
        // The account first, then the visitors, each turning the song down: issue #282's walk, which ended in "This video is private".
        val script = Script(
            says = mapOf(
                "ANDROID_VR" to listOf(refused(bot)),
                "WEB_REMIX" to listOf(privateToTheAccount(), refused(privateVideo)),
                "VISIONOS" to listOf(refused(pleaseSignIn)),
                "IOS" to listOf(refused(privateVideo)),
            ),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.PrivateSong)
        assertEquals(listOf("WEB_REMIX" to true, "WEB_REMIX" to false), script.carriedInOrder.filter { it.first == "WEB_REMIX" })
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty(), YTPlayerUtils.lastStreamTrail.orEmpty().contains("WEB_REMIX (account) OK, address not deciphered"))
    }

    @Test
    fun `the bot check from the routes is still said as YouTube wanting a sign-in, whatever the account was given`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        // #124's network, which YouTube turns away: that is the news, and the throttle has to hear it.
        val failure = walk(privateSong(routes = bot)).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.SignInWanted)
        assertFalse(YTPlayerUtils.isPrivateSong(failure))
        assertTrue(Throttle.isBlocked)
    }

    @Test
    fun `an account's address on a stream host that could not be deciphered is not taken for a private song`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        // The same refusals, and the account's address where every address is, with n handed back as asked.
        val failure = walk(privateSong(account = ciphered(), solver = idleSolver)).exceptionOrNull()

        assertFalse(failure.toString(), YTPlayerUtils.isPrivateSong(failure))
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty(), YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("WEB_REMIX (account) OK, address not deciphered"))
    }

    @Test
    fun `signed out, the web client given an upload's address neither fetches it nor calls the song private, only the account's does`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refused(pleaseSignIn)),
                "ANDROID_VR" to listOf(refused(bot)),
                "WEB_REMIX" to listOf(uploadForTheAccount()),
                "IOS" to listOf(refused(pleaseSignIn)),
            ),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val failure = walk(script).exceptionOrNull()

        assertFalse(failure.toString(), YTPlayerUtils.isPrivateSong(failure))
        assertEquals("an upload's address goes with the account's cookie, so a visitor's is never fetched", emptyList<String>(), script.checked)
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty(), YTPlayerUtils.lastStreamTrail.orEmpty().contains("WEB_REMIX OK, address not deciphered"))
    }

    @Test
    fun `an app client given an upload's address does not take it either`() {
        remembering("VISIONOS", "ANDROID_VR")
        val upload = playable("VISIONOS", loudness = 5.0, seconds = "200").let { a ->
            a.copy(streamingData = a.streamingData!!.copy(adaptiveFormats = a.streamingData!!.adaptiveFormats.map { it.copy(url = "https://rr1---sn-test.c.youtube.com/videoplayback?itag=251") }))
        }
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(upload),
                "ANDROID_VR" to listOf(refused(bot)),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
        )
        val data = walk(script).getOrThrow()

        assertTrue(data.streamUrl.startsWith("https://IOS.example/"))
        assertTrue("never fetched: ${script.checked}", script.checked.none { "youtube.com" in it })
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty(), YTPlayerUtils.lastStreamTrail.orEmpty().startsWith("VISIONOS OK, address not deciphered"))
    }

    // #400's log after the private song: "routes: ANDROID_VR rests until 02:57 (4 strikes: refused)",
    // VISIONOS_104 and VISIONOS_SAFARI the same (3 strikes, from the run's three private songs), and
    // "VISIONOS rests until 21:27 (1 strike: refused)". IOS took none: its words were the gone song's.

    /**
     * #400's private song as its log and the probes have it (experiments/features/fix-400/OUTPUT-2.txt
     * and OUTPUT-3.txt): VISIONOS under its three names and the main client "Please sign in", the
     * web client as a visitor and IOS "This video is private", the account's address off the stream hosts.
     */
    private fun privateSongAsLogged(account: Any = privateToTheAccount(), heads: Map<String, Int?> = emptyMap()) = Script(
        says = mapOf(
            "VISIONOS" to listOf(refused(pleaseSignIn)),
            "ANDROID_VR" to listOf(refused(pleaseSignIn)),
            "VISIONOS_104" to listOf(refused(pleaseSignIn)),
            "VISIONOS_SAFARI" to listOf(refused(pleaseSignIn)),
            "WEB_REMIX" to listOf(refused(privateVideo), account),
            "IOS" to listOf(refused(privateVideo)),
        ),
        heads = heads,
        playerScript = playerScript,
        solver = solving,
        canSolve = true,
    )

    @Test
    fun `a private song rests no route, and the next song starts on VISIONOS, its silent check played as ever`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        val before = YTPlayerUtils.streamMemory
        val failure = walk(privateSongAsLogged()).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.PrivateSong)
        assertEquals(
            "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 LOGIN_REQUIRED, VISIONOS_SAFARI LOGIN_REQUIRED, " +
                "WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, WEB_REMIX (account) OK, address not deciphered",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("no route took a strike for the song", before, YTPlayerUtils.streamMemory)
        assertEquals("and nothing new was stored", emptyList<String>(), stored)

        // The next song, an ordinary one. VISIONOS served last and is asked first, as it would be
        // resting; what a strike would have cost is its address played when its check is silent,
        // which a resting VISIONOS's is not, and the web client got ready for nothing.
        val next = Script(
            says = mapOf(
                "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
                "ANDROID_VR" to listOf(refused(bot)),
                "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
                "VISIONOS_SAFARI" to listOf(playable("VISIONOS_SAFARI", loudness = 5.0, seconds = "200")),
                "WEB_REMIX" to listOf(ciphered()),
                "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            ),
            heads = mapOf("VISIONOS" to null),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        val data = walk(next).getOrThrow()

        assertEquals(listOf("VISIONOS"), next.askedOf)
        assertEquals("VISIONOS OK, HEAD failed, played unchecked", YTPlayerUtils.lastStreamTrail)
        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals(0, next.webWarmed)
    }

    // --- Issue #282: a song somebody uploaded to YouTube Music, played as the account. ---

    @Test
    fun `signed in, an upload the account is given on YouTube's own site plays from there, and no route takes a strike for it`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        val before = YTPlayerUtils.streamMemory
        val script = privateSongAsLogged(account = uploadForTheAccount())
        val data = walk(script).getOrThrow()

        assertEquals(
            "VISIONOS LOGIN_REQUIRED, ANDROID_VR LOGIN_REQUIRED, VISIONOS_104 LOGIN_REQUIRED, VISIONOS_SAFARI LOGIN_REQUIRED, " +
                "WEB_REMIX LOGIN_REQUIRED, IOS LOGIN_REQUIRED, WEB_REMIX (account) OK, HEAD 200 with the video's token",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals("solved as any web client's address", listOf(listOf("SCRAMBLED") to listOf("ISSUED")), script.solved)
        assertEquals(listOf(uploadAsked), script.checked)
        assertEquals(uploadAsked, data.streamUrl)
        assertTrue(data.validated)
        assertEquals("the routes' sign-ins were the song's, and nothing is remembered of the account", before, YTPlayerUtils.streamMemory)
    }

    @Test
    fun `an upload its host refuses still ends as a private song, and no route takes a strike for it`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        val before = YTPlayerUtils.streamMemory
        val script = privateSongAsLogged(account = uploadForTheAccount(), heads = mapOf("rr1---sn-test" to 403))
        val failure = walk(script).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.PrivateSong)
        assertTrue(
            YTPlayerUtils.lastStreamTrail.orEmpty(),
            YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("IOS LOGIN_REQUIRED, WEB_REMIX (account) OK, HEAD 403 with no token, after 6 s"),
        )
        assertTrue("its address was asked for, with the tokens a web address is tried with", script.checked.isNotEmpty() && script.checked.all { it.startsWith("https://rr1---sn-test.c.youtube.com/") })
        assertFalse("not in the words of the clients that were never to have it", YTPlayerUtils.isSignInWanted(failure))
        assertEquals(before, YTPlayerUtils.streamMemory)
    }

    @Test
    fun `in a private song's walk the bot check is still a strike, the main client's included`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        // #400's walk with the main client's routine bot check in place of its sign-in.
        val failure = walk(privateSong()).exceptionOrNull()

        assertTrue(failure.toString(), failure is YTPlayerUtils.PrivateSong)
        val memory = YTPlayerUtils.streamMemory
        assertEquals("the bot check is a strike, as ever", 2, memory.strikes["ANDROID_VR"])
        assertEquals("and the only one", setOf("ANDROID_VR"), memory.refusedAt.keys)
        assertEquals("VISIONOS", memory.worked)
    }

    @Test
    fun `a walk that ends any other way counts a sign-in asked for as a strike, as before`() {
        remembering("VISIONOS", "ANDROID_VR")
        signedIn()
        YTPlayerUtils.identitiesInChain = true
        // VISIONOS and the main client ask for a sign-in and VISIONOS's next name serves: no private song.
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(refused(pleaseSignIn)),
                "ANDROID_VR" to listOf(refused(pleaseSignIn)),
                "VISIONOS_104" to listOf(playable("VISIONOS_104", loudness = 5.0, seconds = "200")),
            ),
            playerScript = playerScript,
            solver = solving,
            canSolve = true,
        )
        walk(script).getOrThrow()

        val memory = YTPlayerUtils.streamMemory
        assertEquals(1, memory.strikes["VISIONOS"])
        assertEquals(2, memory.strikes["ANDROID_VR"])
        assertEquals("VISIONOS_104", memory.worked)
    }

    // ---- a video in several languages (#151) ----

    /**
     * VISIONOS's answer for a video with a machine dub and its original, both as Opus 251, the dub
     * listed first and the larger, as for the podcast episode of OriginalAudioTest. The xtags are
     * YouTube's own for the two: acont=dubbed-auto, lang=it and acont=original, lang=en-US.
     */
    private fun dubbedAnswer() = playable("VISIONOS", loudness = 5.0, seconds = "200").let { a ->
        val opus = a.streamingData!!.adaptiveFormats.single()
        val dub = opus.copy(
            bitrate = 147_000, contentLength = 3_300_000, lastModified = 1L,
            xtags = "ChQKBWFjb250EgtkdWJiZWQtYXV0bwoKCgRsYW5nEgJpdA",
            audioTrack = PlayerResponse.StreamingData.Format.AudioTrack("it.10", "Italian", false),
        )
        val original = opus.copy(
            bitrate = 145_000, contentLength = 3_000_000, lastModified = 2L,
            xtags = "ChEKBWFjb250EghvcmlnaW5hbAoNCgRsYW5nEgVlbi1VUw",
            audioTrack = PlayerResponse.StreamingData.Format.AudioTrack("en-US.4", "English (US) original", true),
        )
        a.copy(streamingData = a.streamingData!!.copy(adaptiveFormats = listOf(dub, original)))
    }

    @Test
    fun `a video in several languages plays in its original, not in the larger dub`() {
        remembering("VISIONOS", "ANDROID_VR")
        val data = walk(Script(mapOf("VISIONOS" to listOf(dubbedAnswer())))).getOrThrow()
        assertEquals("en-US.4", data.format.audioTrack?.id)
        assertEquals(3_000_000L, data.format.contentLength)
    }

    @Test
    fun `mid-song in a dub, the dub the player has bytes of is carried on with`() {
        remembering("VISIONOS", "ANDROID_VR")
        fun walkWanting(sameStream: Pair<Int, Long>?) = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", emptySet(), sameStream)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, Script(mapOf("VISIONOS" to listOf(dubbedAnswer()))))
        }.getOrThrow()

        // A song begun in the dub before this was mended: the rest of it is the same stream, never two languages in one copy.
        assertEquals("it.10", walkWanting(251 to 3_300_000L).format.audioTrack?.id)
        assertEquals("from its start, the original", "en-US.4", walkWanting(null).format.audioTrack?.id)
    }

    @Test
    fun `over SABR too, the original is what is asked for`() {
        val script = refusedEverywhere("VISIONOS" to listOf(dubbedAnswer()))
        val data = walk(script).getOrThrow()
        assertTrue(data.streamUrl.startsWith("sabr://"))
        assertEquals("en-US.4", script.sabrAsked.single().data.format.audioTrack?.id)
        assertEquals("en-US.4", data.format.audioTrack?.id)
    }

    // ---- the web client's video stream, itag 18 (Unreleased.WEB_VIDEO_STREAM, 8 Dec 2026) ----

    /** The video stream's address as the web client's answer issues it, on a host of its own so that [Script.head] tells it from the audio's. */
    private val videoIssued = "https://web-remix-video.googlevideo.com/videoplayback?itag=18&n=VIDEO-ISSUED"

    /** What it comes to once [solving] has answered, as it is asked for and played: a cpn and no po token. */
    private val videoAsked = "https://web-remix-video.googlevideo.com/videoplayback?itag=18&n=SOLVED&sig=UNSCRAMBLED&cpn=${Script.CPN}"

    /** Its length, which only its HEAD says: the official video's of OUTPUT-3. */
    private val videoLength = 17_493_467L

    /** [answer] with the video stream in its formats: ciphered as a web client's audio is, or at [url] as it stands. */
    private fun withVideo(answer: PlayerResponse, url: String? = null) = answer.copy(
        streamingData = answer.streamingData?.copy(
            formats = listOf(
                PlayerResponse.StreamingData.Format(
                    itag = 18, url = url, mimeType = "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
                    bitrate = 389_363, width = 640, height = 360, contentLength = null, quality = "medium", fps = 25,
                    qualityLabel = "360p", averageBitrate = null, audioQuality = "AUDIO_QUALITY_LOW", approxDurationMs = "359491",
                    audioSampleRate = 44_100, audioChannels = 2, loudnessDb = null, lastModified = null,
                    signatureCipher = if (url == null) "s=VIDEO-SCRAMBLED&sp=sig&url=" + URLEncoder.encode(videoIssued, "UTF-8") else null,
                ),
            ),
        ),
    )

    /**
     * 8 Dec 2026 on the Dell's emulator: VISIONOS's and IOS's addresses refused, the main client
     * the bot check, the web client OK and its audio address answering [audio] with every token,
     * its video stream [video].
     */
    private fun webAudioRefused(audio: Int? = 403, video: Int? = 200) = Script(
        says = mapOf(
            "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200")),
            "ANDROID_VR" to listOf(refused(bot)),
            "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
            "IOS" to listOf(playable("IOS", loudness = 5.0, seconds = "200")),
            "WEB_REMIX" to listOf(withVideo(ciphered())),
        ),
        heads = mapOf("VISIONOS" to 403, "IOS" to 403, "web-remix" to audio, "web-remix-video" to video),
        playerScript = playerScript,
        solver = solving,
        canSolve = true,
    ).apply { lengthOf = { url -> videoLength.takeIf { "web-remix-video" in url } } }

    @Test
    fun `the web client's audio refused with every token, the song plays from its video stream, its length from the HEAD`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = webAudioRefused()
        val data = walk(script).getOrThrow()

        assertEquals(
            listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID_VR as a new visitor", "VISIONOS", "ANDROID_VR", "WEB_REMIX"),
            script.askedOf,
        )
        assertEquals("its signature and n in the audio's round of the solver", listOf(listOf("SCRAMBLED", "VIDEO-SCRAMBLED") to listOf("ISSUED", "VIDEO-ISSUED")), script.solved)
        // Every token once, at once: with a video stream to fall back on, the audio is not waited for 6 s first (his
        // pick of 20 Dec 2026, since YouTube's change of 18 Dec refuses it then just the same).
        assertEquals(
            "asked once the audio was refused with every token, with a cpn and no token",
            listOf(asked(Script.VIDEO_TOKEN), asked(Script.SESSION_TOKEN), asked(null), videoAsked),
            script.checked.takeLast(4),
        )
        assertEquals("no pause before the video stream", emptyList<Long>(), script.paused)
        assertEquals(videoAsked, data.streamUrl)
        assertEquals(18, data.format.itag)
        assertEquals("the format names none, the HEAD gave it", videoLength, data.format.contentLength)
        assertTrue(data.validated)
        assertEquals("WEB_REMIX", data.client)
        assertEquals(
            "VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX OK, HEAD 403 with no token, its video stream (itag 18) HEAD 200",
            YTPlayerUtils.lastStreamTrail,
        )
        // At its end since #420, and at its start.
        assertEquals("each refused try was read at its end and at its start", List(3) { listOf(3_000_000L - 16, 0L) }.flatten(), script.readFrom)
        // It served, so it is first for the next song, as when its audio serves.
        assertEquals("WEB_REMIX", YTPlayerUtils.streamMemory.worked)
    }

    @Test
    fun `the web client's audio served, its video stream is never asked`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = webAudioRefused(audio = 200)
        val data = walk(script).getOrThrow()

        assertEquals(251, data.format.itag)
        assertEquals(asked(Script.VIDEO_TOKEN), data.streamUrl)
        assertTrue("nothing of the video stream fetched: ${script.checked}", script.checked.none { "web-remix-video" in it })
        assertTrue(YTPlayerUtils.lastStreamTrail.orEmpty().endsWith("WEB_REMIX OK, HEAD 200 with the video's token"))
    }

    @Test
    fun `the video stream refused too, the song fails as it did, and the trail says what both got`() {
        remembering("VISIONOS", "ANDROID_VR")
        val failure = walk(webAudioRefused(video = 403)).exceptionOrNull()

        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
        assertEquals(
            "VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX OK, HEAD 403 with no token, its video stream (itag 18) HEAD 403, IOS OK, HEAD 403",
            YTPlayerUtils.lastStreamTrail,
        )
        assertTrue("remembered as refused, like any client of the chain", "WEB_REMIX" in YTPlayerUtils.streamMemory.refusedAt)
    }

    @Test
    fun `never the video stream of an app client, whose answer has one too`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = Script(
            says = mapOf(
                "VISIONOS" to listOf(withVideo(playable("VISIONOS", loudness = 5.0, seconds = "200"), url = "https://VISIONOS-video.example/videoplayback?itag=18")),
                "ANDROID_VR" to listOf(refused(bot)),
                "ANDROID_VR as a new visitor" to listOf(refused(bot, carrying = newVisitor)),
                "IOS" to listOf(withVideo(playable("IOS", loudness = 5.0, seconds = "200"), url = "https://IOS-video.example/videoplayback?itag=18")),
            ),
            heads = mapOf("VISIONOS" to 403, "IOS" to 403),
        )
        val failure = walk(script).exceptionOrNull()

        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
        assertTrue("no video stream fetched: ${script.checked}", script.checked.none { "itag=18" in it })
    }

    @Test
    fun `never the video stream of the experiment's client`() {
        experimentOn()
        val script = Script(
            says = mapOf("WEB_REMIX" to listOf(withVideo(ciphered())), "VISIONOS" to listOf(playable("VISIONOS", loudness = 5.0, seconds = "200"))),
            heads = mapOf("web-remix" to 403, "web-remix-video" to 200),
            playerScript = playerScript,
            solver = solving,
        )
        val data = walk(script).getOrThrow()

        assertTrue(data.streamUrl.startsWith("https://VISIONOS.example/"))
        assertEquals("not even solved", listOf(listOf("SCRAMBLED") to listOf("ISSUED")), script.solved)
        assertTrue(script.checked.none { "web-remix-video" in it })
    }

    @Test
    fun `with the flag off the walk is the one of before, the video stream neither solved nor asked`() {
        YTPlayerUtils.videoStreamInChain = false
        remembering("VISIONOS", "ANDROID_VR")
        val script = webAudioRefused()
        val failure = walk(script).exceptionOrNull()

        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
        assertEquals(
            "VISIONOS OK, HEAD 403, ANDROID_VR LOGIN_REQUIRED, WEB_REMIX OK, HEAD 403 with no token, after 6 s, IOS OK, HEAD 403",
            YTPlayerUtils.lastStreamTrail,
        )
        assertEquals(listOf(listOf("SCRAMBLED") to listOf("ISSUED")), script.solved)
        assertTrue(script.checked.none { "web-remix-video" in it })
    }

    @Test
    fun `a download's walk never takes the video stream, which it would save`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = webAudioRefused()
        val failure = runBlocking {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script, forDownload = true)
        }.exceptionOrNull()

        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
        assertEquals(listOf(listOf("SCRAMBLED") to listOf("ISSUED")), script.solved)
        assertTrue(script.checked.none { "web-remix-video" in it })
    }

    @Test
    fun `a receiver's walk never takes the video stream either`() {
        remembering("VISIONOS", "ANDROID_VR")
        val script = webAudioRefused()
        val failure = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", emptySet(), null, audioOnly = true)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.exceptionOrNull()

        assertEquals("YouTube refused the stream (HTTP 403)", failure?.message)
        assertTrue(script.checked.none { "web-remix-video" in it })
    }

    @Test
    fun `mid-song, the video stream the player has bytes of is asked first, and the audio when it is refused`() {
        fun walkWanting(script: Script) = runBlocking(YTPlayerUtils.RouteWish("TESTVIDEO01", emptySet(), 18 to videoLength)) {
            YTPlayerUtils.playerResponseForPlayback("TESTVIDEO01", null, AudioQuality.HIGH, connectivity, script)
        }.getOrThrow()

        // Its audio would serve: the rest of the song comes from the stream the player is reading all the same.
        remembering("WEB_REMIX", "VISIONOS", "ANDROID_VR")
        val served = webAudioRefused(audio = 200)
        val data = walkWanting(served)
        assertEquals(listOf("WEB_REMIX"), served.askedOf)
        assertEquals("no audio check, no wait", listOf(videoAsked), served.checked)
        assertEquals(emptyList<Long>(), served.paused)
        assertEquals(18, data.format.itag)
        assertEquals(videoLength, data.format.contentLength)
        assertEquals("WEB_REMIX OK, its video stream (itag 18) HEAD 200, the stream the player has bytes of", YTPlayerUtils.lastStreamTrail)

        // Refused, the song goes on with its audio, as it would with any other client.
        YTPlayerUtils.forgetWhatTheTrialLearned()
        remembering("WEB_REMIX", "VISIONOS", "ANDROID_VR")
        val refusedFirst = webAudioRefused(audio = 200, video = 403)
        val audio = walkWanting(refusedFirst)
        assertEquals(listOf(videoAsked, asked(Script.VIDEO_TOKEN)), refusedFirst.checked)
        assertEquals(251, audio.format.itag)
        assertEquals(
            "WEB_REMIX OK, HEAD 200 with the video's token, its video stream (itag 18) HEAD 403, the stream the player has bytes of",
            YTPlayerUtils.lastStreamTrail,
        )
    }
}

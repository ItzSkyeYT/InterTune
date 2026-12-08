/*
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.utils

import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.PlaybackException
import com.dd3boh.outertune.constants.AudioQuality
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.DecoderDeath
import com.dd3boh.outertune.playback.ListenReporting
import com.dd3boh.outertune.utils.YTPlayerUtils.MAIN_CLIENT
import com.dd3boh.outertune.utils.YTPlayerUtils.STREAM_FALLBACK_CLIENTS
import com.dd3boh.outertune.utils.YTPlayerUtils.streamStatus
import com.dd3boh.outertune.utils.cipher.ChallengeSolver
import com.dd3boh.outertune.utils.cipher.PlayerScript
import com.dd3boh.outertune.utils.cipher.PlayerScripts
import com.dd3boh.outertune.utils.cipher.SolverFiles
import com.dd3boh.outertune.utils.cipher.StreamCipher
import com.dd3boh.outertune.utils.cipher.WebViewChallengeSolver
import com.dd3boh.outertune.utils.potoken.PoTokenGenerator
import com.dd3boh.outertune.utils.potoken.PoTokenResult
import com.dd3boh.outertune.App
import com.zionhuang.innertube.AddressPolicy
import com.zionhuang.innertube.NewPipeUtils
import com.zionhuang.innertube.PlayerAnswers
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.YouTubeClient
import com.zionhuang.innertube.models.YouTubeClient.Companion.ANDROID
import com.dd3boh.outertune.constants.PlaybackAuthMode
import com.zionhuang.innertube.models.YouTubeClient.Companion.ANDROID_VR_NO_AUTH
import com.zionhuang.innertube.models.YouTubeClient.Companion.IOS
import com.zionhuang.innertube.models.YouTubeClient.Companion.TVHTML5
import com.zionhuang.innertube.models.YouTubeClient.Companion.TVHTML5_SIMPLY_EMBEDDED_PLAYER
import com.zionhuang.innertube.models.YouTubeClient.Companion.VISIONOS
import com.zionhuang.innertube.models.YouTubeClient.Companion.WEB_REMIX
import com.zionhuang.innertube.models.response.PlayerResponse
import com.zionhuang.innertube.utils.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

object YTPlayerUtils {

    private const val TAG = "YTPlayerUtils"

    // The base of the check's client and the web client's reads. OkHttp's defaults kept an idle
    // connection five minutes, the trap a dropped connection set on 20 Oct 2026: see RouteTimes.
    private val httpClient = OkHttpClient.Builder()
        .proxy(YouTube.proxy)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .connectionPool(okhttp3.ConnectionPool(4, RouteTimes.IDLE_MS, TimeUnit.MILLISECONDS))
        // A stream server that gives no answer: the address's second server instead (StreamNodes,
        // #353). First, so that a fault made on purpose below it is met as a real one would be.
        .addInterceptor(StreamNodes.interceptor)
        .build()

    /**
     * The check of a stream goes over the family its address was issued to, and a web client's
     * with its page's headers, as the player then fetches it: see [StreamFamily.Calls].
     */
    private val streamCalls = StreamFamily.Calls(httpClient)

    /**
     * The check's own calls: a stream server that does not answer is given up in seconds, and
     * asked once more on a new connection. With OkHttp's defaults a check that hung took 20 to 30
     * s before the next client was tried, and a song could sit silent for a minute while every
     * client's check hung in turn (his phone, 20 Oct 2026: the network fine, a fresh connection
     * answered at once). No connection is kept between checks, so a stuck one is never reused.
     */
    private val checkCalls = StreamFamily.Calls(
        httpClient.newBuilder()
            .connectTimeout(RouteTimes.HEAD_TRY_MS, TimeUnit.MILLISECONDS)
            .readTimeout(RouteTimes.HEAD_TRY_MS, TimeUnit.MILLISECONDS)
            .callTimeout(RouteTimes.HEAD_TRY_MS, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS))
            // A check made to hang on purpose, in a debug build only: see FaultInjection.
            .apply { if (FaultInjection.enabled) addInterceptor(FaultInjection.interceptor(FaultInjection.Target.CHECK)) }
            .build()
    )

    /**
     * The same with the longer try a network taken for slow gives the clients that never play
     * unchecked, the web client and the account's on it: see RouteTimes.HEAD_SLOW_TRY_MS.
     */
    private val patientCheckCalls = StreamFamily.Calls(
        httpClient.newBuilder()
            .connectTimeout(RouteTimes.HEAD_SLOW_TRY_MS, TimeUnit.MILLISECONDS)
            .readTimeout(RouteTimes.HEAD_SLOW_TRY_MS, TimeUnit.MILLISECONDS)
            .callTimeout(RouteTimes.HEAD_SLOW_TRY_MS, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS))
            .apply { if (FaultInjection.enabled) addInterceptor(FaultInjection.interceptor(FaultInjection.Target.CHECK)) }
            .build()
    )

    private val poTokenGenerator = PoTokenGenerator()

    /** For work a song is not made to wait for the end of: see poTokens in [Walk]. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * The main client is the first one written in the chain, and its answer is preferred for
     * metadata when it has been asked.
     * Do not prefer other clients for this because it can result in inconsistent metadata.
     * For example other clients can have different normalization targets (loudnessDb).
     *
     * It is not asked for every song any more: see [StreamOrder]. On 8 Oct 2026 it had been
     * refused as a bot on every song for weeks, and a refusal carries nothing a song needs. What
     * was read from its answer is now read from whichever answer carries it (see the end of
     * [Walk.ended]), and the one thing only it is asked for, a visitorData when the app has none,
     * still puts it first.
     *
     * [com.zionhuang.innertube.models.YouTubeClient.ANDROID_VR_NO_AUTH] is what we use, because it
     * is the one that reliably serves streams here.
     *
     * The note that used to sit here, saying WEB_REMIX "should be preferred because it is the only
     * client which provides the correct metadata (like loudnessDb) and premium formats", is out of
     * date and was actively misleading. Two things changed under it:
     * - WEB_REMIX fails the poToken check on /player when it is asked without a token, as it was
     *   here, and returns UNPLAYABLE, so it provided nothing at all. See
     *   [playerResponseForMetadata]. Asked with one it answers: see [playerResponseAsAccount].
     * - ANDROID_VR_NO_AUTH stopped returning audioConfig, which is why loudness is read from the
     *   client that actually served the audio rather than from this one.
     */
    private val MAIN_CLIENT: YouTubeClient = ANDROID_VR_NO_AUTH

    /**
     * Clients used for fallback streams in case the streams of the main client do not work.
     */
    private val STREAM_FALLBACK_CLIENTS: Array<YouTubeClient> = arrayOf(
        /**
         * First on purpose. YouTube began requiring a proof-of-origin token from ANDROID_VR and
         * IOS in August 2026; without one they serve roughly 1MB and then 403 forever, which is
         * the "Source error (2004)" that cut every song off partway through. VISIONOS is exempt,
         * so it plays a track to the end.
         *
         * Every client's url gets the [streamStatus] check, the last one's included. It used to go
         * to the player unchecked, which is how a refused VISIONOS became IOS's 403 on every song
         * (see [StreamCheck.accept]). Keep this ahead of IOS all the same: IOS urls fail that check.
         */
        VISIONOS,
        // Could not parse deobfuscation function
//        WEB_REMIX,
//        ANDROID,
//        TVHTML5,
//        TVHTML5_SIMPLY_EMBEDDED_PLAYER,
        IOS, // recent api changes produce error 403 after 30 seconds
    )


    /**
     * Which client last produced a stream url, and whether it was asked as the account.
     *
     * Recorded for the error report and nothing else. This chain has been rebuilt repeatedly as
     * YouTube changed what it enforces, and every rebuild was worked out from scratch because a
     * report says "Source error (2004)" and never which of three clients produced the url that
     * then 403'd. Now it does.
     *
     * One value for the app rather than one per song: what a report needs is what was serving at
     * the moment it broke.
     */
    @Volatile
    var lastStreamClient: String? = null
        private set

    /**
     * What every client in the chain answered for the last song resolved, for the error report:
     * "ANDROID_VR LOGIN_REQUIRED, VISIONOS LOGIN_REQUIRED, IOS OK, HEAD 403".
     *
     * [lastStreamClient] names the client that ended the chain and nothing about the ones before
     * it, and for a 403 the ones before it are the story: issue #17 reported IOS's 403, and the
     * cause was VISIONOS turning the request down one step earlier.
     */
    @Volatile
    var lastStreamTrail: String? = null
        private set

    /**
     * For StandIns, whose lookup for one song is several walks. The report's chain would be the
     * last of them, a copy's, under an error that is the song's own; it is given them all.
     */
    internal fun reportTrail(trail: String) {
        lastStreamTrail = trail
        Log.d(TAG, "lookup: $trail")
    }

    /**
     * Receives a visitorData taken from a /player answer because the app had none, so it can be
     * saved and the next launch starts with one. Set by App, which owns the stored value.
     */
    @Volatile
    var onVisitorDataFound: ((String) -> Unit)? = null

    /**
     * Which client served the last song and when the others were refused, for [StreamOrder] to
     * decide who is asked first. Set by App from the stored value at launch.
     */
    @Volatile
    var streamMemory: StreamOrder.Memory = StreamOrder.Memory()

    /**
     * Receives [streamMemory] as [StreamOrder.encode] writes it whenever a song has changed it, so
     * the next launch starts with the client that served in this one. Set by App, which owns the
     * stored value. A song served by the same client as the one before changes nothing, so this
     * is called when the chain was walked and not for every song.
     */
    @Volatile
    var onStreamMemoryChanged: ((String) -> Unit)? = null

    /**
     * Every client a song can be asked of, in the order written: the main one, the fallbacks and
     * the one that carries the account. For StreamChainProbe, which asks each of them what it
     * answers today, so that it cannot ask another list than this one.
     */
    internal val chainClients: List<YouTubeClient>
        get() = listOf(MAIN_CLIENT) + STREAM_FALLBACK_CLIENTS + AUTH_CLIENT

    /**
     * How a client is asked and a stream url checked: YouTube and a HEAD request. Handed down to
     * the walk the way FamilyChoice.resolve is handed its attempt, so that ChainWalkTest can walk
     * the chain with answers of its own and no network.
     *
     * What a web client's request needs comes over it as well, the signature timestamp and the
     * po tokens. The first is read from YouTube's player script and the second made in a WebView,
     * so without them here no walk with the account's client or a web client in it could be run
     * in a test.
     */
    internal interface Wire {
        /** [asNewVisitor] asks without any visitorData, for the new one the answer then carries. */
        suspend fun player(
            videoId: String,
            playlistId: String?,
            client: YouTubeClient,
            signatureTimestamp: Int?,
            webPlayerPot: String?,
            hlOverride: String?,
            policy: AddressPolicy?,
            asNewVisitor: Boolean = false,
            /** As YouTube Music's own page asks, for the experiment's client: see InnerTube.player. */
            asWebPage: Boolean = false,
            /** A second try, on a new connection: see hedged. */
            fresh: Boolean = false,
        ): Result<PlayerResponse>

        /**
         * The status a HEAD request for [url] gets, or null when none came. Suspends, so that
         * a walk that stops waiting for it really stops it. [patient] gives each try
         * RouteTimes.HEAD_SLOW_TRY_MS in place of HEAD_TRY_MS: see checkTrialAddress.
         */
        suspend fun head(url: String, patient: Boolean = false): Int?

        /**
         * The same check with the length the answer gave, for an address whose format names none:
         * the web client's video stream (see [VIDEO_STREAM_ITAG]). Null when no answer came; its
         * length null when it said none.
         */
        suspend fun headAndLength(url: String, patient: Boolean = false): Head? = head(url, patient)?.let { Head(it, null) }

        fun signatureTimestamp(videoId: String): Int?

        /**
         * An app client's address with its signature and n undone, through NewPipeExtractor, or
         * null when that failed. Suspends so that the walk can stop waiting for it: the first of
         * a process fetches YouTube's player script, and that fetch once hung with nothing said.
         * Throws an IOException when the network failed on the way: that is no answer, not a refusal.
         */
        suspend fun decipher(format: PlayerResponse.StreamingData.Format, videoId: String): String? = findUrlOrNull(format, videoId)

        fun poTokens(videoId: String, sessionId: String?): PoTokenResult?

        /**
         * YouTube's player script with the signature timestamp read from it, for the experiment's
         * web client: see [PlayerScripts]. Null when there is none to be had.
         */
        suspend fun playerScript(): PlayerScript?

        /**
         * The status of a read of sixteen bytes starting at [from] in [url], or null when it could
         * not be made. For the experiment's client, to see whether a HEAD request tells the truth
         * about a web client's address as it does about an app client's.
         */
        fun readPast(url: String, from: Long): Int?

        /** Waits, for the experiment's client: an address refused at once is tried again later. See [StartAds]. */
        suspend fun pause(ms: Long)

        /** The name a play goes by on every fetch of its stream: see [StreamCipher.withCpn]. */
        fun cpn(): String

        /** The signature and n of a web client's address solved against [script]: see [ChallengeSolver]. */
        suspend fun solve(script: PlayerScript, signatures: List<String>, ns: List<String>): ChallengeSolver.Solved

        /** Whether this build has a solver at all. Without one the web client is not in the chain: see [WEB_FALLBACK_CLIENT]. */
        fun canSolve(): Boolean

        /** Starts getting the solver ready, for a web client whose turn is a pass away: see [warmWebClient]. Does not wait. */
        fun warmSolver()

        /** Gets the web client ready, po tokens too, the day it may be needed: see [webMayBeNeeded]. Does not wait. */
        fun warmWeb() {}

        /** Whether the network in use costs the listener data: nothing is got ready ahead of its turn on one. */
        fun metered(connectivityManager: ConnectivityManager): Boolean =
            runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)

        /** A /player request was cut by our deadline: the idle connections beside it are let go. See [poolCut]. */
        fun connectionsCut() {}

        /** The player answers kept for a start over SABR, as YouTube.player keeps them: see PlayerAnswers. */
        fun answers(): PlayerAnswers = YouTube.playerAnswers

        /**
         * [data], the stream the walk chose, started over SABR from [answer] instead of a direct
         * address, paced by where the player is in [clockId] or for a download: see SabrOver. Null
         * when it cannot be had that way.
         */
        fun overSabr(answer: PlayerAnswers.Answer, data: PlaybackData, clockId: String, forDownload: Boolean): PlaybackData? =
            com.dd3boh.outertune.playback.sabr.SabrOver.over(answer, data, clockId, forDownload)
    }

    private object Live : Wire {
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
        ): Result<PlayerResponse> =
            if (FaultInjection.hangsPlayer(client.clientName, client === VISIONOS) && !fresh) {
                // Made to hang on purpose, in a debug build only: see FaultInjection.
                delay(FaultInjection.PLAYER_HANG_MS)
                Result.failure(java.net.SocketTimeoutException("fault injection: /player hung"))
            } else if (asNewVisitor) {
                YouTube.player(videoId, playlistId, client, visitorData = null, addressPolicy = policy, fresh = fresh)
            } else {
                YouTube.player(
                    videoId, playlistId, client, signatureTimestamp, webPlayerPot,
                    hlOverride = hlOverride, addressPolicy = policy, asWebPage = asWebPage, fresh = fresh,
                )
            }

        override suspend fun head(url: String, patient: Boolean): Int? = streamStatus(url, patient)

        override suspend fun headAndLength(url: String, patient: Boolean): Head? = streamHead(url, patient)

        override fun signatureTimestamp(videoId: String): Int? = getSignatureTimestampOrNull(videoId)

        // Apart from the walk, which stops waiting after RouteTimes.DECIPHER_WAIT_MS: a blocking
        // read in NewPipe's client goes on until its own limit, on a thread of its own.
        override suspend fun decipher(format: PlayerResponse.StreamingData.Format, videoId: String): String? =
            background.async { findUrlOrNull(format, videoId) }.await()

        override fun poTokens(videoId: String, sessionId: String?): PoTokenResult? = getWebClientPoTokenOrNull(videoId, sessionId)

        override suspend fun playerScript(): PlayerScript? = playerScripts.current()

        override fun readPast(url: String, from: Long): Int? = try {
            val request = okhttp3.Request.Builder().url(url).header("Range", "bytes=$from-${from + 15}").build()
            streamCalls.newCall(request).execute().use { it.code }
        } catch (e: Exception) {
            null
        }

        override suspend fun pause(ms: Long) {
            // A wait for the ads YouTube put before the song is the song's, not the network's:
            // it does not count against the resolve's time. See withinResolveTime.
            allowFor(ms)
            delay(ms)
        }

        override fun cpn(): String = StreamCipher.newCpn()

        override suspend fun solve(script: PlayerScript, signatures: List<String>, ns: List<String>): ChallengeSolver.Solved =
            challengeSolver.solve(script, signatures, ns)

        override fun canSolve(): Boolean = solverIsInThisBuild

        override fun warmSolver() = warmWebClient(tokensToo = false)

        override fun warmWeb() = warmWebClient(tokensToo = true)

        override fun connectionsCut() = YouTube.forgetIdleConnections()
    }

    /** Looked up once: the solver's two files are in a build or they are not. */
    private val solverIsInThisBuild: Boolean by lazy {
        runCatching {
            val there = App.instance.assets.list(WebViewChallengeSolver.LIB_ASSET.substringBefore('/')).orEmpty().toSet()
            listOf(WebViewChallengeSolver.LIB_ASSET, WebViewChallengeSolver.CORE_ASSET).all { it.substringAfter('/') in there }
        }.getOrDefault(false)
    }

    /** Adds what one pass learned to [streamMemory], and hands it on to be stored if that changed it. */
    private fun rememberAsked(asked: List<StreamOrder.Asked>, why: String = "refused") {
        if (asked.isEmpty()) return
        val now = System.currentTimeMillis()
        val (before, changed) = synchronized(this) {
            val before = streamMemory
            val after = StreamOrder.remember(before, asked, now)
            if (after == before) return
            streamMemory = after
            before to after
        }
        // Each new strike says how long its client now rests: see StreamOrder.REST_MS.
        for (client in changed.strikes.keys) {
            val strikes = changed.strikes[client] ?: continue
            if (before.strikes[client] == strikes && before.refusedAt[client] == changed.refusedAt[client]) continue
            StreamOrder.restsUntil(changed, client, now)?.let { until -> Log.i(TAG, StepLog.rests(client, clockOf(until), strikes, why)) }
        }
        onStreamMemoryChanged?.invoke(StreamOrder.encode(changed))
    }

    private fun clockOf(at: Long): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(at))

    /**
     * A strike on [label] from outside the walk: its address, passed or played unchecked, was
     * refused later, by the late check or by the player within the song. Returns how long the
     * client now rests, in words, for the log. The walk only ever heard the check, so a client
     * whose addresses the player was refused stayed first song after song (FAILURE-MAP H).
     *
     * Never the account's, which is remembered nowhere, here as in the walk: see
     * StreamOrder.remember. Struck, "WEB_REMIX (account)" rested half an hour after one 403
     * within a song, and with playback always as the account the songs meanwhile were asked as a
     * visitor of VISIONOS.
     */
    fun strike(label: String, why: String): String? {
        rememberAsked(listOf(StreamOrder.Asked(label, worked = false, asAccount = isAccountLabel(label))), why)
        val memory = streamMemory
        val strikes = memory.strikes[label] ?: return null
        val minutes = StreamOrder.restMs(memory, label) / 60_000
        return (if (minutes >= 60) "${minutes / 60} h" else "$minutes min") + " ($strikes ${if (strikes == 1) "strike" else "strikes"})"
    }

    /**
     * Whether playback may ask as the signed-in account, set from the preference by MusicService.
     *
     * Volatile and not read from the datastore here: this runs on every song and
     * dataStore.get blocks.
     */
    @Volatile
    var authMode: PlaybackAuthMode = PlaybackAuthMode.WHEN_REFUSED

    /**
     * The client that carries the account.
     *
     * ANDROID rather than WEB_REMIX, which is the other unrestricted login-capable one: WEB_REMIX
     * needs a po token on /player and answers UNPLAYABLE without one, as the note on
     * [MAIN_CLIENT] records. The embedded TVHTML5 player is deliberately not here. It is the
     * client people reach for to walk past an age gate without an account at all, and that is not
     * what this is for.
     */
    private val AUTH_CLIENT: YouTubeClient = ANDROID

    /**
     * An experiment (Unreleased.WEB_CLIENT_FIRST): the client asked before the whole chain while
     * [askWebClientFirst] is on.
     *
     * WEB_REMIX, because it is what the forks that no longer rest on VISIONOS alone ask, and
     * because everything it needs is already passed along here: the signature timestamp, the
     * player po token in the request and the streaming one on the address. What the experiment is
     * for is to see how far its address gets: whether [findUrlOrNull] can decipher it, and what
     * the check then answers.
     *
     * On 9 Oct 2026 it got as far as the cipher. Asked with the timestamp and a token made on
     * the device, and asked with neither, WEB_REMIX answered OK, and every audio address in the
     * answer came in a signatureCipher. NewPipeExtractor, which does the deciphering for every
     * other client, no longer finds the signature function in YouTube's player script ("Could
     * not find deobfuscation function with any of the known patterns"), so the trail read
     * "WEB_REMIX OK, address not deciphered" and VISIONOS served the song.
     *
     * So this client's address does not go to NewPipeExtractor. It is read by [StreamCipher] and
     * solved by a [ChallengeSolver] against a player script the app fetches itself
     * ([PlayerScripts]), whose signature timestamp is the one its request carries. That got it a
     * deciphered address, on the emulator and on a phone, and the stream host refused it with
     * 403 whatever token it carried (9 Oct 2026).
     *
     * Since then it is asked and fetched the way the apps that play from this client do it
     * (InnerTubeX, ArchiveTune, yt-dlp, read on 9 and 10 Oct 2026). What is different about it
     * from every other client, and only while the switch is on:
     * - it is asked with the script's timestamp, and not asked at all when no script could be had;
     * - it is asked as YouTube Music's page asks (see InnerTube.player's asWebPage), under the
     *   page's version of today, and with no po token in the request: a token made for the video
     *   is for the address, and one that has been in the request is not to be used there;
     * - its address carries that token, encoded, and a cpn, and is fetched with the page's
     *   headers: see [StreamCipher.withPot], [StreamCipher.withCpn] and [WebStreamHeaders];
     * - an address refused at once is tried again when the ad the answer puts before the song
     *   would be over, and only then with the other tokens: see [checkTrialAddress];
     * - none of its refusals is counted, for the throttle or for the error a failed song shows.
     * The script and the solving together get [trialLimitMs] for a song and no more. When they
     * run out, or the solver fails, the step reads "address not deciphered" as before and the
     * chain is asked. The waiting is on top of that, and is what holding a song for an
     * experiment costs: [StartAds.LONGEST_MS] at the very most.
     *
     * Whether the address plays now is what is still to be seen. The solver's files are not in
     * the tree: see [WebViewChallengeSolver].
     *
     * Nothing is remembered of it (see chainDone in [Walk]), so switching it off leaves the
     * order as it was, and the rest of the chain is asked as ever when it gives no stream.
     */
    private val TRIAL_CLIENT: YouTubeClient = WEB_REMIX.copy(clientVersion = TRIAL_CLIENT_VERSION)

    /** What yt-dlp and InnerTubeX ask WEB_REMIX as in October 2026. The app's own WEB_REMIX is of March 2025. */
    private const val TRIAL_CLIENT_VERSION = "1.20260707.12.00"

    /**
     * [TRIAL_CLIENT] for a listener who is signed in and has set that playback is never asked as
     * the account ([authMode]): the same client without the account's cookie, its po tokens made
     * for the visitor. That is also all a listener who is not signed in is to YouTube, so it
     * shows on a signed-in phone what such a listener gets.
     */
    private val TRIAL_CLIENT_AS_VISITOR: YouTubeClient = TRIAL_CLIENT.copy(loginSupported = false)

    /**
     * VISIONOS as two other projects say it (Unreleased.VISIONOS_IDENTITIES), each with the name
     * the trail and [StreamOrder] know it by: see [YouTubeClient.VISIONOS_1_04]. Written after
     * VISIONOS and before the web client: the same client under another version costs one request
     * and no WebView. To YouTube each is VISIONOS, so a bot check on one is taken as VISIONOS
     * refused, and a new visitorData is tried as it would be for VISIONOS itself.
     */
    private val VISIONOS_IDENTITIES: List<Pair<YouTubeClient, String>> = listOf(
        YouTubeClient.VISIONOS_1_04 to "VISIONOS_104",
        YouTubeClient.VISIONOS_SAFARI to "VISIONOS_SAFARI",
    )

    /** Whether they are in the chain. A variable for the tests, most of which walk the chain as it was without them. */
    @Volatile
    internal var identitiesInChain: Boolean = Unreleased.VISIONOS_IDENTITIES

    /**
     * YouTube Music's web client as one of the chain's own (Unreleased.WEB_FALLBACK): written
     * after VISIONOS, so it is asked by itself on the day VISIONOS gives no stream, and first for
     * the songs after that for as long as it serves ([StreamOrder]).
     *
     * It is [TRIAL_CLIENT] in everything about how it is asked, deciphered and fetched, and
     * always as a visitor. A client asked as the account is never remembered by [StreamOrder],
     * so as the account it would be reached only at the end of a refused walk, song after song.
     * What differs from the experiment's: its answers count, for the throttle and for the error
     * a failed song shows, as any fallback client's do, and what it gave is remembered.
     *
     * A refused VISIONOS is first tried again with a new visitorData. That mends the common case
     * in two requests (issue #17), where this needs a player script, a po token and a WebView:
     * see [resolveWithNewVisitor]. Nothing of the three is fetched or made before its turn
     * comes, so a song VISIONOS serves costs what it always did.
     *
     * Only in a build that has the solver's files ([Wire.canSolve]), and not while the
     * experiment's switch asks the same client first.
     */
    private val WEB_FALLBACK_CLIENT: YouTubeClient = TRIAL_CLIENT.copy(loginSupported = false)

    /**
     * The client that carries the account, in a build that can solve a web client's address
     * ([Wire.canSolve]) and while the experiment's switch is off: YouTube Music's web client with
     * the account's cookie, asked and solved as [WEB_FALLBACK_CLIENT] is, with po tokens made for
     * the account's session rather than the visitor's.
     *
     * [AUTH_CLIENT], ANDROID with the same cookie, is answered HTTP 400 by YouTube on every song
     * seen since September 2026, so a signed-in listener never got a song only an account may
     * play: DNR's age-restricted song of 17 Oct 2026 read "ANDROID (account) no answer" after
     * three "Sign in to confirm your age". This one played whole songs as an account on the
     * Pixel 5 on 10 Oct 2026, as the experiment's client ("WEB_REMIX (account) OK, HEAD 200").
     * A copy, so that the walk can tell it from the experiment's own.
     */
    private val ACCOUNT_WEB_CLIENT: YouTubeClient = TRIAL_CLIENT.copy()

    /**
     * The web client's video stream (Unreleased.WEB_VIDEO_STREAM): the one stream of its answer
     * that holds both, in its formats where the others are adaptive, a 360p H.264 video and the
     * song's AAC at about 96 kbps, in one MP4.
     *
     * On 8 Dec 2026 the Dell's emulator had every app client turn the connection away, and the
     * web client's audio address refused with the video's token, the session's and none. From the
     * PC as a visitor with no token, that audio address answered HEAD 403, its first 16 bytes 206
     * and a read at 2 MB 403, YouTube's cap for a token it does not take, while the same answer's
     * itag 18 played whole: HEAD 200, and 206 at its start, middle and end, for an official video
     * and an art track, over IPv4 and IPv6 (experiments/features/web-403-1208, OUTPUT-3). yt-dlp
     * asks no stream token for it either.
     *
     * So, for the chain's web client and the account's only, once their audio address is refused
     * with every token: this stream, solved in the same round as the audio's and checked with a
     * cpn and no token. It passes, and the song plays from it, its length the HEAD's, since the
     * format names none; and mid-song it is taken first when it is the stream the player has
     * bytes of (RouteWish.sameStream). Never for a download, a receiver, a cast's AAC or the
     * experiment's client (see playerResponseForPlayback), and never an upload's. The player is
     * built not to decode its video, and the song cache never keeps it (MusicService).
     */
    const val VIDEO_STREAM_ITAG = 18

    /** Whether the web client's video stream may be played from: Unreleased.WEB_VIDEO_STREAM. A variable for the tests that walk the chain without it. */
    @Volatile
    internal var videoStreamInChain: Boolean = Unreleased.WEB_VIDEO_STREAM

    /** [answer]'s video stream, from its formats: see [VIDEO_STREAM_ITAG]. Null when it has none. */
    private fun videoStreamOf(answer: PlayerResponse): PlayerResponse.StreamingData.Format? =
        answer.streamingData?.formats?.firstOrNull { it.itag == VIDEO_STREAM_ITAG }

    /**
     * Whether [url] is the web client's video stream: its itag names it. The song cache keeps
     * nothing of one (MusicService), so a download, a cast or an export taken from the cache never
     * has its video.
     */
    fun isVideoStreamAddress(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) &&
            url.substringAfter('?', "").substringBefore('#').split('&').any { it == "itag=$VIDEO_STREAM_ITAG" }

    /** The video stream's address as it was asked for, what its check got, and its format with the length the check gave. */
    private class VideoCheck(val url: String, val status: Int?, val format: PlayerResponse.StreamingData.Format)

    /**
     * The web client's video stream asked for as its player would: with a cpn and no po token,
     * the page's headers going on by the address's c (WebStreamHeaders). [theSameStream]: asked
     * first, as the stream the player has bytes of, where otherwise it is asked once the audio was
     * refused. Never the address in the log.
     */
    private suspend fun checkVideoStream(
        videoId: String,
        client: YouTubeClient,
        address: String,
        format: PlayerResponse.StreamingData.Format,
        wire: Wire,
        patient: Boolean,
        theSameStream: Boolean,
    ): VideoCheck {
        val asked = StreamCipher.withCpn(address, wire.cpn())
        val head = wire.headAndLength(asked, patient)
        Log.i(TAG, StepLog.videoStream(videoId, client.clientName, head?.status, head?.length, theSameStream))
        return VideoCheck(asked, head?.status, format.copy(contentLength = head?.length ?: format.contentLength))
    }

    /** The developer options' switch for [TRIAL_CLIENT], set from the preference by MusicService. */
    @Volatile
    var askWebClientFirst: Boolean = false

    /** The developer's "Stream over SABR only": see Unreleased.SABR. Set by MusicService in a debug build. */
    @Volatile
    var sabrOnly: Boolean = false

    /**
     * The developer's "Take every direct address for refused": the day direct addresses stop,
     * played out on purpose, so that SABR's rung can be seen taking over. Debug builds only.
     */
    @Volatile
    var everyDirectRefused: Boolean = false

    /**
     * How long the player script and the solving may take for one song, together, before the
     * experiment's client is given up on. The po token is allowed twenty seconds and a /player
     * request thirty, so this holds a song for less than the chain already can.
     */
    const val TRIAL_LIMIT_MS = 12_000L

    /**
     * Where a web client's address is read when its HEAD is refused and its length is not known:
     * well past the 512 KB a capped app client's address serves. With a length it is read at its
     * end: see [checkTrialAddress].
     */
    private const val PAST = 2L * 1024 * 1024

    /** [TRIAL_LIMIT_MS], and something shorter in the tests that run out of it on purpose. */
    @Volatile
    internal var trialLimitMs = TRIAL_LIMIT_MS

    /** For the experiment's client only. Neither is made until the switch has been on for a song. */
    private val solverFiles by lazy { SolverFiles(File(App.instance.cacheDir, "solver")) }
    private val playerScripts by lazy {
        PlayerScripts(PlayerScripts.over(httpClient.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()), files = solverFiles)
    }
    private val challengeSolver: ChallengeSolver by lazy { WebViewChallengeSolver(App.instance, solverFiles) }

    private val warming = AtomicBoolean(false)

    /**
     * Gets the chain's web client ready ahead of its turn: the player script fetched or taken
     * up from the last run, the solver's page opened and the script cut down, and with
     * [tokensToo] the page that makes its po tokens, for the visitor. A first song asked of it
     * cold waited 4.4 s on a Pixel 5 and a later one 0.9 s (10 Oct 2026), and this is that
     * difference, paid while nobody waits.
     *
     * Only ever in the background, one at a time, and only where the web client is in the chain.
     */
    private fun warmWebClient(tokensToo: Boolean) {
        if (!Unreleased.WEB_FALLBACK || !solverIsInThisBuild) return
        if (!warming.compareAndSet(false, true)) return
        background.launch {
            try {
                runCatching { playerScripts.current()?.let { challengeSolver.warm(it) } }
                if (tokensToo) {
                    // The visitorData is read from the settings a moment after launch.
                    var waited = 0
                    while (YouTube.visitorData?.let { StreamCheck.looksLikeVisitorData(it) } != true && waited++ < 50) delay(100)
                    YouTube.visitorData?.takeIf { StreamCheck.looksLikeVisitorData(it) }?.let { getWebClientPoTokenOrNull(WARM_VIDEO, it) }
                }
            } finally {
                warming.set(false)
            }
        }
    }

    /** Not a video: a name for the token the page is made to mint when it is only being got ready. */
    private const val WARM_VIDEO = "aaaaaaaaaaa"

    /**
     * At launch, once [streamMemory] is read: when the web client served the last song it is the
     * one the next will be asked of, so it is got ready now. On any other day this does nothing.
     */
    fun warmIfTheWebClientServedLast() {
        if (streamMemory.worked == WEB_FALLBACK_CLIENT.clientName) warmWebClient(tokensToo = true)
    }

    /** A po token a web client's stream address can carry, by what it was made for. */
    private enum class Pot(val words: String) {
        VIDEO("the video's token"),
        SESSION("the session's token"),
        NONE("no token"),
    }

    /** The token the experiment's client was last served with, tried first for the next song. In memory only. */
    @Volatile
    private var potThatServed: Pot? = null

    /** For the tests, each of which starts as a new process does. */
    internal fun forgetWhatTheTrialLearned() {
        potThatServed = null
        trialLimitMs = TRIAL_LIMIT_MS
        visionosTakenForRefused = false
        ownVisionosTakenForRefused = false
        lastSwapFailedAt = 0L
    }

    /**
     * The developer options' "Take VISIONOS for refused" (Unreleased.WEB_FALLBACK): while it is
     * on, VISIONOS's address is taken for refused with 403 without being asked for, so a song
     * goes down the rest of the chain as it would on the day VISIONOS stops. Everything else is
     * as it would be that day, what [StreamOrder] remembers included, which is how the song
     * after the first comes to be asked of the web client at once.
     */
    @Volatile
    internal var visionosTakenForRefused = false
        private set

    /**
     * The same for VISIONOS as this app says it and not for its other identities
     * ([VISIONOS_IDENTITIES]), which are then heard taking over: the developer options' "Take
     * this app's VISIONOS for refused".
     */
    @Volatile
    internal var ownVisionosTakenForRefused = false
        private set

    /**
     * Sets [visionosTakenForRefused], or with [onlyAsSaidHere] [ownVisionosTakenForRefused].
     * Switched off, what [StreamOrder] remembers is forgotten: it holds a VISIONOS refused that
     * never was, and would keep VISIONOS waiting for hours.
     */
    fun takeVisionosForRefused(on: Boolean, onlyAsSaidHere: Boolean = false) {
        val was = if (onlyAsSaidHere) ownVisionosTakenForRefused else visionosTakenForRefused
        if (onlyAsSaidHere) ownVisionosTakenForRefused = on else visionosTakenForRefused = on
        if (was && !on) {
            synchronized(this) { streamMemory = StreamOrder.Memory() }
            onStreamMemoryChanged?.invoke("")
            Log.i(TAG, "VISIONOS is asked again, and which client served last is forgotten")
        }
    }

    /** What checking the experiment's address came to: the address as it was last asked for, what it got, with which token and how. */
    private class TrialCheck(val url: String, val status: Int?, val pot: Pot, val how: String)

    /**
     * The experiment's address, asked for the way a page that plays it would ask.
     *
     * The address gets a po token and a cpn ([StreamCipher.withPot], [StreamCipher.withCpn]) and
     * is checked with a HEAD request and, when that is refused, a read of its last 16 bytes, which
     * is what says whether the song would play: on 9 Oct 2026 nothing said yet whether HEAD means
     * for a web client what it means for an app client. A read that is served counts as served.
     * One that is refused is followed by a read of the first 16 bytes, for the log alone: see
     * [StepLog.firstBytes].
     *
     * At its end, and no longer 2 MB in (#420). YouTube serves an address whose po token it does
     * not take for about 70 s of music, and refuses at once any request that reaches further: a
     * visitor's address on 10 Dec 2026 was served 60 s in and refused 80 s in at 133 kbps, served
     * 60 s in and refused 100 s in (0.6 MB) at 51 kbps, and refused HEAD, "bytes=0-" and the whole
     * file at once while it served its first megabyte. The player asks from the start to the end
     * (StreamRange), so the end is what decides. 2 MB in is 65 s of a Premium account's 256 kbps
     * stream: the read there was served, the song called working, and the player refused at once,
     * three times. Without a length, 2 MB in as before.
     *
     * The first token ([potsToTry]: the video's, unless another served the last song) is tried
     * at once, then again after the pauses [StartAds.pausesMs] gives for the ads [answer] puts
     * before the song, since a web client's address is refused for as long as those would run.
     * Only an address still refused then is tried with the other tokens, once each: by that time
     * no ad can be the reason. A check that could not be made ends it, as the connection's doing.
     *
     * Everything it sees goes to the log by what it is and never by the address: how long the
     * ads are, how long the tokens are, and every answer with its token and its time.
     *
     * [patient] on a network taken for slow: each HEAD try gets RouteTimes.HEAD_SLOW_TRY_MS. A
     * web client's address never plays unchecked, and on a link where a new connection's four or
     * five round trips took more than 3 s its check never passed: a song only the account may
     * play stopped there, and the day VISIONOS is refused, every song would.
     *
     * [settle] false: every token at once and no pause, when the answer has a video stream to fall
     * back on (VIDEO_STREAM_ITAG). Since YouTube's change of 18 Dec 2026 the audio is refused at
     * once and after 6 s alike (#484, #490), and the song waited those 6 s for nothing before its
     * video stream played (his pick of 20 Dec 2026).
     */
    private suspend fun checkTrialAddress(
        videoId: String,
        client: YouTubeClient,
        address: String,
        length: Long?,
        answer: PlayerResponse,
        videoPot: String?,
        sessionPot: String?,
        wire: Wire,
        patient: Boolean = false,
        settle: Boolean = true,
    ): TrialCheck {
        val pots = potsToTry(videoPot, sessionPot)
        val cpn = wire.cpn()
        val adMs = StartAds.waitMs(answer.adPlacements, answer.adSlots)
        // Its last 16 bytes, where the player's request ends: see above.
        val end = length?.takeIf { it > 16 }?.let { it - 16 }
        val from = end ?: PAST
        val where = if (end != null) "at its end" else "past 512 KB"
        Log.i(
            TAG,
            "[$videoId] [${client.clientName}] " +
                (if (adMs > 0) "${adMs / 1000} s of ads before the song in the answer" else "no ad before the song in the answer") +
                ", the video's token of ${videoPot?.length ?: 0} characters, the session's of ${sessionPot?.length ?: 0}",
        )

        suspend fun tried(kind: Pot, pot: String?, afterMs: Long): TrialCheck {
            val url = StreamCipher.withCpn(StreamCipher.withPot(address, pot), cpn)
            val at = if (afterMs > 0) "after ${afterMs / 1000} s" else "at once"
            var status = wire.head(url, patient)
            Log.i(TAG, "[$videoId] [${client.clientName}] HEAD ${status ?: "failed"} with ${kind.words}, $at")
            var byReading = false
            if (status != null && !StreamCheck.accept(status)) {
                val past = wire.readPast(url, from)
                Log.i(TAG, "[$videoId] [${client.clientName}] a read $where got ${past ?: "no answer"} with ${kind.words}, $at")
                if (past != null && StreamCheck.accept(past)) {
                    status = past
                    byReading = true
                } else {
                    // And its first 16 bytes, which tell a token YouTube does not take (served at the
                    // start, refused past 512 KB) from an address refused as it stands (refused at the
                    // start too). The Dell's emulator could not tell them apart on 8 Dec 2026.
                    val start = wire.readPast(url, 0L)
                    Log.i(TAG, StepLog.firstBytes(videoId, client.clientName, start, past, kind.words, at))
                }
            }
            val how = listOfNotNull(kind.words, at.takeIf { afterMs > 0 }, "by a read $where".takeIf { byReading })
            return TrialCheck(url, status, kind, how.joinToString(", "))
        }
        fun settles(check: TrialCheck) = check.status == null || StreamCheck.accept(check.status)

        val (firstKind, firstPot) = pots.first()
        var waitedMs = 0L
        var last: TrialCheck? = null
        for (pause in if (settle) StartAds.pausesMs(adMs) else listOf(0L)) {
            if (pause > 0) {
                wire.pause(pause)
                waitedMs += pause
            }
            last = tried(firstKind, firstPot, waitedMs).also { if (settles(it)) return it }
        }
        for ((kind, pot) in pots.drop(1)) {
            last = tried(kind, pot, waitedMs).also { if (settles(it)) return it }
        }
        return checkNotNull(last)
    }

    /**
     * The po tokens to try the experiment's address with, in order, each with its name.
     *
     * Which one YouTube wants there is not settled, and the sources disagree. The player has
     * always put the session's on (made for the visitorData, or signed in for the account's
     * dataSyncId), which is yt-dlp's rule too, unless an experiment flag in the web page says
     * the token is bound to the video (fetch_po_token in its _video.py). The Android apps that
     * play from WEB_REMIX today bind it to the video: Metrolist's table says so, and ArchiveTune
     * changed to that on 18 Aug 2026. And yt-dlp marks the token as not needed at all for a
     * Premium account. So: the video's first, as the newer evidence from this very client, then
     * the session's, then none, and whichever passed the check is first next time. A wrong guess
     * costs one refused HEAD request, and the log says which token got which answer.
     *
     * The video's token is used here and nowhere else: InnerTubeX notes that a token bound to the
     * video "must not be reused by the player request", and the experiment's request carries none.
     */
    private fun potsToTry(videoPot: String?, sessionPot: String?): List<Pair<Pot, String?>> {
        val all = listOfNotNull(
            videoPot?.let { Pot.VIDEO to it },
            sessionPot?.let { Pot.SESSION to it },
            Pot.NONE to null,
        )
        return all.sortedBy { if (it.first == potThatServed) 0 else 1 }
    }

    /**
     * The fallback chain, with the account appended or promoted depending on the setting.
     *
     * Appended rather than inserted, in the usual case: the anonymous clients are what works
     * almost always, and the authenticated one is only reached once they have all failed, which
     * is precisely the age gate. When YouTube is already refusing this address, anonymous is the
     * thing being refused, so it goes first instead and the anonymous attempts stop being the
     * reason the refusal persists.
     */
    private fun streamClients(isLoggedIn: Boolean, webInChain: Boolean = false, accountOnWeb: Boolean = false): List<YouTubeClient> {
        // After VISIONOS its other identities, then the web client, all ahead of IOS, whose
        // addresses never pass their check.
        val written = STREAM_FALLBACK_CLIENTS.toList()
        val identities = if (identitiesInChain) VISIONOS_IDENTITIES.map { it.first } else emptyList()
        val base = written.take(1) + identities + listOfNotNull(WEB_FALLBACK_CLIENT.takeIf { webInChain }) + written.drop(1)
        if (!isLoggedIn || authMode == PlaybackAuthMode.NEVER) return base
        // The web client where it can be solved: see ACCOUNT_WEB_CLIENT.
        val account = if (accountOnWeb) ACCOUNT_WEB_CLIENT else AUTH_CLIENT
        if (!account.loginSupported) return base
        return when {
            authMode == PlaybackAuthMode.ALWAYS || Throttle.isBlocked -> listOf(account) + base
            else -> base + account
        }
    }

    /**
     * Every client that serves music turned the song itself down: see [StreamCheck.unavailableSong].
     * A PlaybackException with the code this failure always had, so nothing that maps a failure
     * changes. Its words are the first such client's, where they used to be the last client
     * asked's: each of them says the song is gone, which the last asked, when that is the main
     * client, need not. Its type is for StandIns, which looks for the same recording under
     * another id.
     *
     * [byTheAccountToo]: signed in, the account was asked as well and called the song gone too,
     * a second word from another identity: see [AccountBeforeGone]. StandIns then sets the song
     * aside at once, where on the visitor's word alone it waits for the second time (GoneSongs).
     */
    class SongUnavailable(reason: String?, val byTheAccountToo: Boolean = false) : PlaybackException(reason, null, PlaybackException.ERROR_CODE_REMOTE_ERROR)

    /**
     * Put round a walk StandIns makes for another id than the song's own: a stand-in's, or a copy
     * a search found. The account is asked before the song itself is called gone, never before
     * each of its copies is: one more request, and po tokens made for each id, for an upload
     * nobody asked for by name. See [StreamCheck.asksAccountBeforeGone].
     */
    class OfAnotherCopy : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<OfAnotherCopy>
    }

    /**
     * What one walk knows of the account asked before a song is called gone, over every pass of
     * it (the second, with a new visitorData) and both address families: it is asked once in a
     * walk. See [StreamCheck.asksAccountBeforeGone].
     *
     * What it answers there counts only if it plays the song or calls it gone too. Anything else,
     * no answer, an error, the bot check, the age gate, an OK whose address is refused, is left
     * out of what the walk counts, for the throttle, for the error and for whether the song is
     * gone, and the song ends as it did before the account was asked: gone, on the word of the
     * clients before it. Those answers belong to the account, not to the song, and the paths they
     * would take (the player's retry, the throttle, the other address family) are the ones a song
     * every client called gone was never sent down.
     */
    private class AccountBeforeGone(val ofAnotherCopy: Boolean) {
        /** Asked as the account in this walk, wherever it stood in the chain and whatever it said. */
        var asked = false

        /** It answered in YouTube's words for a song that is gone: see [SongUnavailable.byTheAccountToo]. */
        var saidGone = false

        /**
         * YouTube Music's web client asked as a visitor in this walk, wherever it stood and
         * whatever it said. Where the walk has no account on the web client, it is the one asked
         * before a song is called gone, on the same terms: see [StreamCheck.asksWebBeforeGone].
         * Neither teaches StreamOrder anything then: a song only the web client plays must not
         * make it the first asked for every song after.
         */
        var webAsked = false
    }

    /**
     * YouTube's words for a song that is gone, said of song after song with nothing served
     * between them: the connection turned away in those words, not songs that are gone (issue
     * #28, a phone signed in, every song "This video is not available"). Its own type, and no
     * [SongUnavailable] among its causes, so that the player says what it is in the listener's
     * language and nothing takes the songs for gone: see StandIns, which decides it.
     */
    class ConnectionTurnedAway(youtubeSaid: String?) :
        PlaybackException("YouTube turned the connection away: $youtubeSaid", null, PlaybackException.ERROR_CODE_REMOTE_ERROR)

    /** Whether [error] is a [ConnectionTurnedAway], or was caused by one, as [isUnavailableSong] looks. */
    fun isConnectionTurnedAway(error: Throwable?): Boolean {
        var t = error
        var depth = 0
        while (t != null && depth++ < 8) {
            if (t is ConnectionTurnedAway) return true
            t = t.cause
        }
        return false
    }

    /**
     * The walk found no stream because YouTube turned it away for a sign-in: the routes that
     * answered all said so (see [StreamCheck.signInWanted]), which is the usual lot of a VPN or a
     * shared connection. Thrown where the walk would end in "Missing stream expire time" or
     * another bare Exception, which the listener can only read as an unknown error (issue #124).
     * A PlaybackException with the code this failure always had, carrying YouTube's own words, so
     * that nothing that maps a failure changes: the throttle and the error screen read the bot
     * check in them. Its type is for the words that are not the bot check's.
     */
    class SignInWanted(youtubeSaid: String?) :
        PlaybackException(youtubeSaid?.takeIf { it.isNotBlank() } ?: StreamCheck.SIGN_IN_WORDS, null, PlaybackException.ERROR_CODE_REMOTE_ERROR)

    /**
     * The walk found no stream because the song is private to the account: every other client
     * turned it down, and the account's web client was given it at an address on none of
     * YouTube's stream hosts ([StreamCipher.onStreamHost]), and that gave nothing either. An
     * upload's address on YouTube's own site is fetched with the account's cookie
     * ([StreamCipher.isUploadAddress]), and this is the end when its host refused it; any other
     * such address is on no host the app fetches from.
     *
     * Issue #400, 0.13.5 signed in: song after song every client answered LOGIN_REQUIRED (to a
     * visitor YouTube calls it "This video is private"), the account's web client answered OK,
     * its address was refused as not on a stream host, and the walk ended in that last answer as
     * "Missing stream expire time", which the player showed as "Unknown error". A
     * PlaybackException with the code that failure had, and no cause: Recovery takes it for
     * YouTube's word on the song. The player says what it is by its type: see [isPrivateSong].
     */
    class PrivateSong :
        PlaybackException("YouTube gives this song to the account only, at an address off its stream hosts", null, PlaybackException.ERROR_CODE_REMOTE_ERROR)

    /** Whether [error] is a [PrivateSong], or was caused by one, looked for as [isSignInWanted] looks. */
    fun isPrivateSong(error: Throwable?): Boolean {
        var t = error
        var depth = 0
        while (t != null && depth++ < 8) {
            if (t is PrivateSong) return true
            t = t.cause
        }
        return false
    }

    /**
     * Whether [error] is YouTube turning the request down for a sign-in: a [SignInWanted], or the
     * bot check's words, anywhere among its causes. It reaches the player inside a loader's
     * "unexpected" exception inside ExoPlayer's source error, so the causes are looked down, a few
     * deep and no further.
     */
    fun isSignInWanted(error: Throwable?): Boolean {
        var t = error
        var depth = 0
        while (t != null && depth++ < 8) {
            if (t is SignInWanted) return true
            t = t.cause
        }
        return Throttle.isBlock(error)
    }

    /**
     * Whether [error] is a [SongUnavailable], or was caused by one. It reaches the player inside
     * a loader's "unexpected" exception inside ExoPlayer's source error, so the type is looked
     * for down the causes, a few deep and no further.
     */
    fun isUnavailableSong(error: Throwable?): Boolean {
        var t = error
        var depth = 0
        while (t != null && depth++ < 8) {
            if (t is SongUnavailable) return true
            t = t.cause
        }
        return false
    }

    data class PlaybackData(
        val audioConfig: PlayerResponse.PlayerConfig.AudioConfig?,
        val videoDetails: PlayerResponse.VideoDetails?,
        val playbackTracking: PlayerResponse.PlaybackTracking?,
        val format: PlayerResponse.StreamingData.Format,
        val streamUrl: String,
        val streamExpiresInSeconds: Int,
        /**
         * Whether [streamUrl] answered a status check. The last fallback client's is taken without
         * one, and those are the streams known to play a megabyte and then refuse, so anything
         * that gives up a good copy for this stream checks it first.
         */
        val validated: Boolean = false,
        /** The client that gave [streamUrl], as the walk names it: the route a failure in the player is the fault of. */
        val client: String? = null,
    )

    /**
     * What the player wants of one song's resolve, carried in the coroutine's context so that
     * StandIns, which walks the chain for it, need not know: the routes it failed on lately,
     * asked last (see SongRoutes), and, mid-song, the stream it has bytes of, so the rest comes
     * in the same encoding when any client offers it.
     *
     * [refusedByPlayer]: the routes whose address, played unchecked, the player was refused for
     * this song under the visitorData the app has now. The walk's first pass takes VISIONOS's
     * silent check for the same refusal: see Walk.served.
     *
     * [audioOnly]: the stream is for a receiver (the cast server's resolver), which is never sent
     * the web client's video stream ([VIDEO_STREAM_ITAG]): a TV would show its video, and a
     * speaker may not take an MP4 with a video track. For every walk of the song, a stand-in's too.
     */
    class RouteWish(
        val videoId: String,
        val avoid: Set<String>,
        val sameStream: Pair<Int, Long>?,
        val refusedByPlayer: Set<String> = emptySet(),
        val audioOnly: Boolean = false,
    ) : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<RouteWish>
    }

    /** What one pass of the chain learned, for [playerResponseForPlayback] to act on. */
    private class ChainNotes {
        /** VISIONOS gave the bot check, or answered with a url that failed the check. */
        var visionosRefused = false

        /** The chain's web client was passed over, VISIONOS being refused and a new visitorData still to be tried. */
        var webHeld = false
        var gotStream = false

        /**
         * The bot check a fallback client answered with, for the throttle. Never the main client's:
         * ANDROID_VR gives it for every song on a healthy network, so its words say nothing about
         * the connection. It used to be counted here, and as the main client is asked in the
         * phone's language while the throttle reads English, any song that failed on a phone set
         * to English, a region locked one included, held Home, downloads and sync for five minutes.
         */
        var blocked: PlayerResponse.PlayabilityStatus? = null

        /** A fallback client gave the bot check. Set as the walk goes, so a walk that throws still says so. */
        var fallbackBlocked = false

        fun tellThrottle() {
            if (gotStream) Throttle.note("OK", null) else blocked?.let { Throttle.note(it.status, it.reason) }
        }
    }

    /** When a try with a new visitorData last failed too, in elapsed realtime; 0 if none has. */
    @Volatile
    private var lastSwapFailedAt = 0L

    /**
     * The songs every client called gone since a stream last resolved, oldest first. One such
     * song is a song that is gone. Another straight after is more likely the connection: YouTube
     * says "This video is not available" to a session it has stopped serving as readily as of a
     * song (issue #28), and no catalogue loses two songs in a row. So from the second, the walk
     * is tried once more with a visitorData YouTube has just issued, as for the bot check: see
     * [resolveWithNewVisitor]. StandIns stops believing the run at its third.
     */
    private val goneInARow = LinkedHashSet<String>()

    /** What [goneInARow] learns from one song's outcome: a stream ends the run, the song called gone joins it. */
    private fun noteOutcome(videoId: String, result: Result<PlaybackData>) {
        synchronized(goneInARow) {
            when {
                // The run is over, and the next one's web client is asked at its start: see StreamCheck.webProbeDue.
                result.isSuccess -> {
                    goneInARow.clear()
                    webProbedAt = 0L
                }
                result.exceptionOrNull() is SongUnavailable -> {
                    goneInARow.remove(videoId)
                    goneInARow += videoId
                    while (goneInARow.size > GONE_IN_A_ROW_KEPT) goneInARow.remove(goneInARow.first())
                }
            }
        }
    }

    /** Whether a song other than [videoId] was called gone by every client since a stream last resolved. */
    private fun anotherGoneBefore(videoId: String): Boolean = othersGoneInARow(videoId) > 0

    /** How many songs other than [videoId] were called gone by every client since a stream last resolved. */
    private fun othersGoneInARow(videoId: String): Int = synchronized(goneInARow) { goneInARow.count { it != videoId } }

    private const val GONE_IN_A_ROW_KEPT = 16

    /** For tests: a run of songs called gone left by one test does not reach the next. */
    internal fun forgetGoneInARow() {
        synchronized(goneInARow) { goneInARow.clear() }
        webProbedAt = 0L
    }

    /**
     * When YouTube Music's web client was last asked of a song while the connection was being turned away, on
     * [probeClock]; 0 if it has not been in this run. See StreamCheck.webProbeDue.
     */
    @Volatile
    private var webProbedAt = 0L

    /** The clock of [webProbedAt] (elapsed realtime, ms), a variable for the tests. */
    @Volatile
    internal var probeClock: () -> Long = { SystemClock.elapsedRealtime() }

    /** How long since the web client was last asked so, null when it has not been: see StreamCheck.webProbeDue. */
    private fun sinceWebProbeMs(): Long? = webProbedAt.takeIf { it != 0L }?.let { probeClock() - it }

    /** Which address family worked on which network, for [FamilyChoice]. In memory only. */
    @Volatile
    private var familyMemory: FamilyChoice.Memory? = null

    /**
     * The network in use, for [FamilyChoice], or null when there is no choice to make: no network
     * known, or a proxy, whose own connection decides the family.
     */
    private fun currentNetwork(connectivityManager: ConnectivityManager?): FamilyChoice.Network? {
        if (YouTube.proxy != null) return null
        return runCatching {
            val cm = connectivityManager ?: App.instance.getSystemService(ConnectivityManager::class.java)
            val network = cm.activeNetwork ?: return null
            val addresses = cm.getLinkProperties(network)?.linkAddresses?.map { it.address } ?: return null
            FamilyChoice.networkOf(network.networkHandle, addresses)
        }.getOrNull()
    }

    /**
     * One /player request over the family [FamilyChoice] picks, and over the other one when the
     * first is refused with the bot check. For the single requests outside the stream chain, which
     * would otherwise go over a family the chain already knows is refused and trip the throttle.
     *
     * [remember] false leaves [familyMemory] as it was: for a request whose client the chain never
     * asks, so that what one odd client was told does not change the family every song starts on.
     */
    private suspend fun playerOverBestFamily(
        remember: Boolean = true,
        request: suspend (AddressPolicy?) -> Result<PlayerResponse>,
    ): Result<PlayerResponse> {
        val outcome = FamilyChoice.resolve(currentNetwork(null), familyMemory, SystemClock.elapsedRealtime()) { policy ->
            val answer = request(policy)
            FamilyChoice.Attempt(
                answer,
                ok = answer.isSuccess,
                refused = Throttle.looksLikeBlock(answer.getOrNull()?.playabilityStatus?.reason),
            )
        }
        if (remember) familyMemory = outcome.memory
        return outcome.chosen.value
    }

    /**
     * Custom player response intended to use for playback.
     * Metadata like audioConfig and videoDetails are from [MAIN_CLIENT] when it was asked and its
     * answer carries them, and from the client that served the stream otherwise.
     * Format & stream can be from [MAIN_CLIENT] or [STREAM_FALLBACK_CLIENTS].
     *
     * The chain over the address family [FamilyChoice] picks, and once more over the other family
     * when the bot check refused it there. The throttle hears the outcome once both are done, so a
     * refusal the other family clears never trips the back off.
     *
     * [preferredMime] limits the streams to one type, for casting to a receiver that does not play
     * the one the player would take (Opus in WebM): `audio/mp4` gets AAC. Null, as the player and
     * downloads always pass it, changes nothing.
     */
    suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferredMime: String? = null,
        /** A download's walk: SABR, if it is reached, is paced for a download (SabrOver.downloadClock). */
        forDownload: Boolean = false,
    ): Result<PlaybackData> = playerResponseForPlayback(videoId, playlistId, audioQuality, connectivityManager, Live, preferredMime, forDownload)

    /** The same over a [Wire] of the caller's own. */
    internal suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String?,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        wire: Wire,
        preferredMime: String? = null,
        forDownload: Boolean = false,
    ): Result<PlaybackData> {
        // The answers this walk gets come after this, and only those are started over SABR from.
        val walkBegan = System.currentTimeMillis()
        val trails = mutableListOf<String>()
        val asked = kotlinx.coroutines.currentCoroutineContext()[RouteWish]
        val wish = asked?.takeIf { it.videoId == videoId }
        // The song the player asked for, which a stand-in's walk is not: its address is kept
        // under this id, and a late refusal has to name it to be forgotten.
        val songId = asked?.videoId ?: videoId
        // Each step's time, over every pass, for the one line the song gets: see StepLog.
        val steps = mutableListOf<String>()
        // The account before the song is called gone, once over every pass: see AccountBeforeGone.
        val account = AccountBeforeGone(ofAnotherCopy = kotlinx.coroutines.currentCoroutineContext()[OfAnotherCopy] != null)
        // Whether the web client's video stream may be played from: for the phone's own player
        // only. Never a download's, which would save its video, nor a cast's AAC (audio/mp4
        // asked), nor a receiver's (RouteWish.audioOnly). See VIDEO_STREAM_ITAG.
        val videoStreamOk = videoStreamInChain && !forDownload && preferredMime == null && asked?.audioOnly != true
        val started = System.nanoTime()
        val outcome = FamilyChoice.resolve(
            currentNetwork(connectivityManager),
            familyMemory,
            SystemClock.elapsedRealtime(),
        ) { policy ->
            if (policy?.only == true) {
                Log.i(TAG, "[$videoId] refused over ${policy.first.other.label}, trying ${policy.first.label}")
            }
            // Cleared first, so a pass that fails before writing its own does not report the last song's.
            lastStreamTrail = null
            val (result, notes) = resolveWithNewVisitor(videoId, playlistId, audioQuality, connectivityManager, policy, wire, preferredMime, steps, wish, songId, account, videoStreamOk)
            trails += listOfNotNull(policy?.first?.label, lastStreamTrail).joinToString(": ")
            FamilyChoice.Attempt(result to notes, ok = result.isSuccess, refused = result.isFailure && notes.fallbackBlocked)
        }
        familyMemory = outcome.memory
        lastStreamTrail = trails.filter { it.isNotEmpty() }.joinToString("; ").ifEmpty { null }
        val (result, notes) = outcome.chosen.value
        notes.tellThrottle()
        val tookMs = (System.nanoTime() - started) / 1_000_000
        if (result.isSuccess) Log.i(TAG, StepLog.resolved(videoId, tookMs, steps))
        else Log.w(TAG, StepLog.unresolved(videoId, tookMs, steps))
        // SABR, the last rung (Unreleased.SABR_RUNG, and the maintainer's switch RemoteRoutes.sabr):
        // YouTube turned every direct address down, and a VISIONOS answer this walk got can still be
        // streamed over SABR, so the song plays from that instead of failing. Only on YouTube's
        // word: see sabrMayTakeOver. After the walk's own line, which says how the direct addresses
        // fared; the rung says its own.
        val failure = result.exceptionOrNull()
        if (result.isFailure && Unreleased.SABR_RUNG && RemoteRoutes.sabr && sabrMayTakeOver(failure)) {
            sabrRung(videoId, songId, walkBegan, audioQuality, connectivityManager, preferredMime, wish?.sameStream, forDownload, wire)
                ?.let { return Result.success(it) }
        } else if (result.isFailure && Unreleased.SABR_RUNG && !isUnavailableSong(failure)) {
            Log.i(
                TAG,
                if (!RemoteRoutes.sabr) "[$videoId] not tried over SABR: the maintainer's block has it off"
                else "[$videoId] no answer to go on: not tried over SABR, the player asks again",
            )
        }
        return result
    }

    /**
     * Whether a walk that failed with [failure] may be taken over by SABR: YouTube answered and
     * turned the direct addresses down (refused them, gave the bot check, gave none). Never for
     * want of an answer, no network, a timeout, YouTube's own server failing: SABR asks the same
     * network, and mid-song such a failure goes back to the player, which tries the walk again
     * while the buffer plays (Recovery.resolveFailed). Taken over by SABR, a Wi-Fi blip ended in a
     * start from an old answer instead. Never for a song YouTube calls gone.
     */
    internal fun sabrMayTakeOver(failure: Throwable?): Boolean =
        failure != null && !isUnavailableSong(failure) && !StreamOrder.networkDidNotAnswer(failure)

    /**
     * The song over SABR from a VISIONOS answer this walk got (kept since [since]), its format
     * chosen as the walk chooses one ([findFormat]): mid-song the stream the player has bytes of
     * when it is offered ([sameStream]), or the resolver would drop the cached part and start the
     * song over in another encoding. The newest answer that was OK, asked for as the identity that
     * got it (VISIONOS and its other identities each keep their own). Paced by the song the player
     * asked for ([songId]), which a stand-in's walk is not: by the stand-in's id the clock read 0
     * for the whole song. Null when there is no such answer or it cannot be streamed that way
     * (SabrOver says why in the log).
     */
    private fun sabrRung(
        videoId: String,
        songId: String,
        since: Long,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferredMime: String?,
        sameStream: Pair<Int, Long>?,
        forDownload: Boolean,
        wire: Wire,
    ): PlaybackData? {
        for (answer in wire.answers().of(videoId, VISIONOS.clientName, since)) {
            val ours = runCatching { YouTube.decodePlayerAnswer(answer.text) }.getOrNull() ?: continue
            if (ours.playabilityStatus.status != "OK") continue
            val format = findFormat(ours, audioQuality, connectivityManager, preferredMime, sameStream) ?: continue
            val expires = ours.streamingData?.expiresInSeconds ?: continue
            val asked = PlaybackData(ours.playerConfig?.audioConfig, ours.videoDetails, ours.playbackTracking, format, streamUrl = "", streamExpiresInSeconds = expires)
            val started = wire.overSabr(answer, asked, songId, forDownload) ?: continue
            // The client's own name between the brackets, as the walk's lines have it.
            val label = labelOf(answer.client, isLoggedIn = false)
            Log.i(TAG, "[$videoId] [$label] every direct address refused: playing over SABR")
            lastStreamTrail = listOfNotNull(lastStreamTrail, "$label SABR OK").joinToString(", ")
            return started
        }
        return null
    }

    /**
     * One pass of the chain, and when VISIONOS turned it down, one more with a visitorData YouTube
     * has only just issued: see [StreamCheck.mayRetryWithNewVisitor]. Returns what the pass that
     * counts learned, for the caller to tell the throttle.
     */
    private suspend fun resolveWithNewVisitor(
        videoId: String,
        playlistId: String?,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        policy: AddressPolicy?,
        wire: Wire,
        preferredMime: String?,
        steps: MutableList<String> = mutableListOf(),
        wish: RouteWish? = null,
        songId: String = videoId,
        account: AccountBeforeGone = AccountBeforeGone(ofAnotherCopy = false),
        // The web client's video stream: see playerResponseForPlayback.
        videoStreamOk: Boolean = false,
    ): Pair<Result<PlaybackData>, ChainNotes> {
        val sinceFailedSwap = lastSwapFailedAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }
        // While a new visitorData may still be tried, a refused VISIONOS keeps the web client
        // waiting for the pass that tries it: see WEB_FALLBACK_CLIENT.
        val holdWeb = StreamCheck.mayRetryWithNewVisitor(visionosRefused = true, sinceFailedSwap)
        val first = ChainNotes()
        // What the player was refused is the first pass's to know: with a new visitorData the
        // question is a new one. See RouteWish.refusedByPlayer.
        val result = resolveOnce(
            videoId, playlistId, audioQuality, connectivityManager, first, policy, wire, holdWeb, preferredMime, steps, wish, songId,
            refusedByPlayer = wish?.refusedByPlayer.orEmpty(),
            account = account,
            videoStreamOk = videoStreamOk,
        )
        // Every client called this song gone, and another before it with nothing served between:
        // taken for the connection, and given the same try as the bot check (see goneInARow).
        val goneAgain = result.exceptionOrNull() is SongUnavailable && anotherGoneBefore(videoId)
        if (result.isSuccess || !StreamCheck.mayRetryWithNewVisitor(first.visionosRefused || goneAgain, sinceFailedSwap)) {
            noteOutcome(videoId, result)
            return result to first
        }
        val previous = YouTube.visitorData
        val fresh = mintVisitorData(videoId, policy, wire)?.takeIf { it != previous }
        if (fresh == null && !first.webHeld) {
            noteOutcome(videoId, result)
            return result to first
        }

        if (fresh != null) {
            Log.i(
                TAG,
                if (first.visionosRefused) "[$videoId] VISIONOS refused, trying again with a visitorData YouTube has just issued"
                else "[$videoId] every client called this song gone, as they did the one before it: trying again with a visitorData YouTube has just issued",
            )
            YouTube.visitorData = fresh
        } else {
            // No new one to be had, and the web client was kept back for a pass that now cannot
            // differ in anything else. It gets its turn all the same.
            Log.i(TAG, "[$videoId] VISIONOS refused and no new visitorData to be had, asking again with the web client")
        }
        val second = ChainNotes()
        steps += "new visitorData"
        // Settled once the second pass has said whether the new one mended anything. Cut off
        // before that by the resolve's limit, the walk used to leave the new one in place, the
        // account's own replaced when signed in, and no failed try noted, so the next song paid
        // for the whole double walk again: the one the app had is put back, and the try noted.
        var settled = false
        try {
            val retried = resolveOnce(videoId, playlistId, audioQuality, connectivityManager, second, policy, wire, preferredMime = preferredMime, steps = steps, wish = wish, songId = songId, account = account, videoStreamOk = videoStreamOk)
            if (fresh != null && retried.isSuccess && !second.visionosRefused) {
                lastSwapFailedAt = 0L
                // Kept for good only when signed out. Signed in, the stored one came from the
                // account's own sign-in page and goes with its cookie, so this one lasts until the
                // app restarts, and a bad stored one costs one extra pass per launch.
                if (YouTube.cookie == null) onVisitorDataFound?.invoke(fresh)
            } else if (fresh != null) {
                // Refused again, or the song came from another client with VISIONOS as refused as
                // before: the new one mended nothing, so the one the app had stays.
                YouTube.visitorData = previous
                lastSwapFailedAt = swapFailedNow()
            }
            settled = true
            noteOutcome(videoId, retried)
            return retried to second
        } finally {
            if (!settled && fresh != null) {
                YouTube.visitorData = previous
                lastSwapFailedAt = swapFailedNow()
            }
        }
    }

    /** Elapsed realtime for [lastSwapFailedAt], never its 0 for none: a test's clock reads 0. */
    private fun swapFailedNow(): Long = SystemClock.elapsedRealtime().coerceAtLeast(1L)

    /**
     * A visitorData YouTube has only just issued: the main client asked without one, whose answer
     * carries a new one whatever it says. sw.js_data would do as well, but it is the very fetch
     * that failed at every launch in issue #17.
     */
    private suspend fun mintVisitorData(videoId: String, policy: AddressPolicy?, wire: Wire): String? {
        // As long as the walk's own requests on a network taken for slow: where /player takes
        // over 5 s, no new visitorData could ever be had, and issue #17's recovery never ran.
        val capMs = if (NetworkPace.isSlow()) RouteTimes.playerSlowCapMs else RouteTimes.playerCapMs
        val answer = try {
            hedged("/player", RouteTimes.playerFreshMs, capMs, mayHedge = { false }) { _ ->
                wire.player(videoId, null, MAIN_CLIENT, null, null, null, policy, asNewVisitor = true, fresh = poolSuspect())
            }
        } catch (e: StepTimedOut) {
            poolCut(wire)
            Result.failure(e)
        }
        return answer
            .onFailure { Throttle.noteFailure(it) }
            .getOrNull()
            ?.responseContext?.visitorData
            ?.takeIf { StreamCheck.looksLikeVisitorData(it) }
    }

    /** What the n step gave, so that a null address can be told from no answer at all. */
    private class Deciphered(val address: String?)

    /** An address handed over, or kept, without its check's answer, and the check still running. */
    private class Unchecked(
        val format: PlayerResponse.StreamingData.Format,
        val url: String,
        val expiresInSeconds: Int?,
        val answer: PlayerResponse?,
        val client: YouTubeClient,
        val label: String,
        val check: Deferred<Int?>?,
        val trailAt: Int,
    )

    /**
     * Told when the check of an address handed to the player unchecked comes back refused: the
     * song the player asked for (not a stand-in's id), the client the walk knew it by, and the
     * address refused. Set by MusicService, which forgets the address, if it is still the one
     * kept, so the player's next open of the song asks afresh. See StreamCheck.playsUnchecked.
     */
    @Volatile
    var onLateRefusal: ((songId: String, client: String, address: String) -> Unit)? = null

    /** When the web client was last got ready because it may be needed: once every 10 minutes at most. */
    @Volatile
    private var webWarmedAt = 0L

    private fun webMayBeNeeded(order: List<String>): Boolean {
        val now = System.currentTimeMillis()
        val web = order.indexOf(WEB_FALLBACK_CLIENT.clientName)
        val visionos = order.indexOf(VISIONOS.clientName)
        val wanted = StreamOrder.isResting(streamMemory, VISIONOS.clientName, now) || (web >= 0 && (visionos < 0 || web < visionos))
        if (!wanted || now - webWarmedAt in 0 until 10 * 60 * 1000L) return false
        webWarmedAt = now
        return true
    }

    /** For the tests, each of which starts as a new process does. */
    internal fun forgetWarming() {
        webWarmedAt = 0L
        poolSuspectUntil = 0L
    }

    /**
     * Until when (System.nanoTime) the kept connections to YouTube's API are not trusted, after
     * a /player request on one of them did not answer. A request our deadline cut is cancelled,
     * not timed out, so OkHttp never learns its connection is dead, and the rest idle beside it
     * on a network that dropped them are no better. The next client and the quiet retry used to
     * take them, and only a second try on a fresh connection got out, within its budget. For
     * [RouteTimes.POOL_SUSPECT_MS] every /player goes out on a new connection instead: a new
     * handshake, never an extra request.
     */
    @Volatile
    private var poolSuspectUntil = 0L

    private fun poolSuspect(): Boolean = poolSuspectUntil != 0L && System.nanoTime() < poolSuspectUntil

    private fun poolCut(wire: Wire) {
        poolSuspectUntil = System.nanoTime() + RouteTimes.POOL_SUSPECT_MS * 1_000_000
        runCatching { wire.connectionsCut() }
    }

    /** The name the walk, the trail and StreamOrder know [client] by. */
    private fun labelOf(client: YouTubeClient, isLoggedIn: Boolean): String {
        // An identity of VISIONOS by its own name: to YouTube it is VISIONOS, here it is not the same entry.
        val name = VISIONOS_IDENTITIES.firstOrNull { it.first === client }?.second ?: client.clientName
        return if (client.loginSupported && isLoggedIn) "$name$AS_ACCOUNT" else name
    }

    /** What [labelOf] puts after the name of a client asked as the account. */
    private const val AS_ACCOUNT = " (account)"

    /** Whether [label] names a client asked as the account: see [labelOf]. */
    private fun isAccountLabel(label: String): Boolean = label.endsWith(AS_ACCOUNT)

    /** Whether an address of [label] whose check did not answer may go to the player. */
    private fun mayPlayUnchecked(label: String): Boolean =
        StreamCheck.playsUnchecked(label, resting = StreamOrder.isResting(streamMemory, label, System.currentTimeMillis()), allowedRemotely = RemoteRoutes.uncheckedPlay)

    /** Waits out the check of an address played unchecked: a refusal arriving late forgets it. */
    private fun watchLate(videoId: String, songId: String, unchecked: Unchecked) {
        val check = unchecked.check ?: return
        background.launch {
            val late = check.await() ?: return@launch
            when (StreamCheck.verdict(late)) {
                StreamCheck.Verdict.REFUSED -> {
                    val rest = strike(unchecked.label, "late HEAD $late")
                    Log.w(TAG, StepLog.lateRefusal(videoId, unchecked.label, late, rest))
                    onLateRefusal?.invoke(songId, unchecked.label, unchecked.url)
                }
                else -> Log.i(TAG, StepLog.lateAnswer(videoId, unchecked.label, late))
            }
        }
    }

    /**
     * One pass of the chain: which clients are asked, in what order and with which sessions, and
     * then a [Walk] that asks them.
     *
     * The walk is a class of its own, its steps functions of their own, because as one function
     * this was too big for a debug build: 69,638 dex code units there (14 Dec 2026), and the
     * interpreter of a debuggable app counts no further than 65,535 into a function. A debug app
     * resumed past that after a wait died natively in libart, at 19 of 20 cold starts on the
     * emulator. Releases, made smaller by R8, were at 28,000 to 30,000.
     */
    private suspend fun resolveOnce(
        videoId: String,
        playlistId: String?,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        notes: ChainNotes,
        policy: AddressPolicy?,
        wire: Wire,
        // The chain's web client is passed over once VISIONOS has been refused in this pass: see resolveWithNewVisitor.
        holdWeb: Boolean = false,
        preferredMime: String? = null,
        // Each step with its time, for the line the song gets: see StepLog.
        steps: MutableList<String> = mutableListOf(),
        wish: RouteWish? = null,
        // The song the player asked for: see playerResponseForPlayback.
        songId: String = videoId,
        // The first pass's: see RouteWish.refusedByPlayer.
        refusedByPlayer: Set<String> = emptySet(),
        // The walk's, shared by its passes: see AccountBeforeGone.
        account: AccountBeforeGone = AccountBeforeGone(ofAnotherCopy = false),
        // Whether the web client's video stream may be played from: see playerResponseForPlayback.
        videoStreamOk: Boolean = false,
    ): Result<PlaybackData> = runCatchingCancellable {
        Log.d(TAG, "Playback info requested: $videoId")

        /**
         * This is required for some clients to get working streams however
         * it should not be forced for the [MAIN_CLIENT] because the response of the [MAIN_CLIENT]
         * is required even if the streams won't work from this client.
         * This is why it is allowed to be null.
         */
        // Both of these are expensive and both were being thrown away. InnerTube gates the
        // signature timestamp on client.useSignatureTimestamp and the po token on
        // client.useWebPoTokens, and none of the clients this actually calls sets either, so every
        // song paid for a NewPipe signature extraction and a WebView po token that were dropped
        // before the request left. The po token generator is the worse of the two: it makes two
        // POSTs of its own to youtube.com, from the same address already in trouble.
        //
        // Keyed off the client list rather than hardcoded off, so putting a client that does use
        // them back in the chain starts generating them again on its own.
        val isLoggedIn = YouTube.cookie != null
        // The experiment: see TRIAL_CLIENT. Its client is asked only when there is a player
        // script to ask it with, and the script and the solving share one allowance of time.
        // Without the account when nothing is to be asked as it: see TRIAL_CLIENT_AS_VISITOR.
        val trialOn = Unreleased.WEB_CLIENT_FIRST && askWebClientFirst
        val trialAsVisitor = isLoggedIn && authMode == PlaybackAuthMode.NEVER
        val trialWanted = (if (trialAsVisitor) TRIAL_CLIENT_AS_VISITOR else TRIAL_CLIENT).takeIf { trialOn }
        // The web client as one of the chain's own: see WEB_FALLBACK_CLIENT.
        val webInChain = Unreleased.WEB_FALLBACK && !trialOn && wire.canSolve()
        // The account on the web client: see ACCOUNT_WEB_CLIENT.
        val accountOnWeb = !trialOn && wire.canSolve()
        val streamClients = streamClients(isLoggedIn, webInChain, accountOnWeb)
        val chain = listOf(MAIN_CLIENT) + streamClients
        // The order and the clients taken out by the maintainer's block, while one is in force:
        // see RemoteRoutes. It can never leave the chain without a client that serves whole songs.
        val chainLabels = chain.map { labelOf(it, isLoggedIn) }
        val playerClients =
            if (chainLabels.distinct().size != chainLabels.size) chain
            else RemoteRoutes.applyNow(chainLabels).map { chain[chainLabels.indexOf(it)] }
        // The player script, and the time it and the solving share: see WalkScript.
        val script = WalkScript(wire)
        val trial = trialWanted?.takeIf { script.playerScript() != null }

        // The client that served the last song is asked first, and the others as they are written
        // when it gives no stream: see StreamOrder. Clients are known there by the names the trail
        // gives them. Two with one name could not be told apart, so such a chain is asked as
        // written.
        fun label(client: YouTubeClient): String = labelOf(client, isLoggedIn)
        val written = playerClients.map { label(it) }
        val hasVisitorData = YouTube.visitorData?.let { StreamCheck.looksLikeVisitorData(it) } == true
        val ordered =
            if (written.distinct().size != written.size) playerClients
            else StreamOrder.order(written, streamMemory, System.currentTimeMillis(), hasVisitorData)
                .map { playerClients[written.indexOf(it)] }
        // The day VISIONOS rests or the maintainer's block puts the web client before it, the web
        // client is got ready now, so its first song does not pay 4.4 s of cold WebView. Never
        // otherwise: a WebView costs memory. Nor on a network that costs data: a WebView, its po
        // tokens and maybe the player script, every ten minutes while VISIONOS rests after one
        // late or in-song 403, for a client that may never be asked. There it gets ready on its turn.
        if (webInChain && !wire.metered(connectivityManager) && webMayBeNeeded(playerClients.map { label(it) })) wire.warmWeb()
        // The routes the player failed on for this song lately, asked last and never left out:
        // see SongRoutes. A retry then starts somewhere else.
        val avoid = wish?.avoid.orEmpty()
        val routed = if (avoid.isEmpty()) ordered else ordered.filterNot { label(it) in avoid } + ordered.filter { label(it) in avoid }
        if (avoid.isNotEmpty()) Log.i(TAG, "[$videoId] asked last for this song: ${avoid.sorted().joinToString(" ")}")
        // The experiment's client before all of them, whatever is remembered: see TRIAL_CLIENT.
        val clients = listOfNotNull(trial) + routed

        // The account's session, which its po tokens are made for: its dataSyncId. A sign-in kept
        // without one (the sign-in page goes back by itself before YouTube Music's page has
        // loaded, and a cookie can be entered by hand) had its tokens made for nobody, so none at
        // all, not even the video's, which needs no session: the account's web stream went out
        // bare and was refused 403 on every try (#332, a song behind the age gate). Without one
        // the account's tokens are the walk's own, made for the visitor: the video's token is the
        // same whichever page made it, and it is the one that served as the account. The id as
        // YouTube Music's page writes it, with its "||": see StreamCheck.accountSessionForTokens (#419).
        val accountSession = StreamCheck.accountSessionForTokens(YouTube.dataSyncId?.takeIf { isLoggedIn })
        val sessionId =
            if (accountSession != null && !webInChain && !(trial != null && trialAsVisitor)) {
                // signed in sessions use dataSyncId as identifier
                accountSession
            } else {
                // signed out sessions use visitorData as identifier, and so does a web client
                // that asks as a visitor, the chain's always and the experiment's when nothing
                // is asked as the account: the po tokens made are theirs and nobody else's
                YouTube.visitorData
            }

        Log.d(
            TAG,
            "[$videoId] isLoggedIn: $isLoggedIn, clients: ${clients.joinToString { label(it).substringBefore(' ') }}" +
                    if (ordered.first() !== playerClients.first()) " (${label(ordered.first())} served last)" else "",
        )

        Walk(
            videoId, playlistId, audioQuality, connectivityManager, notes, policy, wire, holdWeb, preferredMime, steps, wish, songId,
            refusedByPlayer, account,
            isLoggedIn = isLoggedIn, script = script, trialWanted = trialWanted, trial = trial, clients = clients,
            accountSession = accountSession, sessionId = sessionId, videoStreamOk = videoStreamOk,
        ).walk()
    }

    /**
     * The player script of one pass of [resolveOnce], asked for once and only when a web client
     * is: at once for the experiment's, which is not asked at all without one, and for the
     * chain's when its turn comes. The script and the solving share one allowance of time, the
     * experiment's: see TRIAL_CLIENT.
     */
    private class WalkScript(private val wire: Wire) {
        private var trialLeftMs = trialLimitMs
        suspend fun <T> withinTrialTime(work: suspend () -> T): T? {
            if (trialLeftMs <= 0) return null
            val started = System.nanoTime()
            return withTimeoutOrNull(trialLeftMs) { work() }
                .also { trialLeftMs -= (System.nanoTime() - started) / 1_000_000 }
        }

        private var scriptAsked = false
        private var scriptHad: PlayerScript? = null
        suspend fun playerScript(): PlayerScript? {
            if (!scriptAsked) {
                scriptAsked = true
                scriptHad = withinTrialTime { runCatchingCancellable { wire.playerScript() }.getOrNull() }
            }
            return scriptHad
        }
    }

    /**
     * The walk of one pass of [resolveOnce]: the clients it chose, asked in turn ([turn]) until one
     * gives an address that passes its check, and what the pass came to ([ended]). What the clients
     * answered, and what the walk made of it, is kept here as it goes.
     */
    private class Walk(
        val videoId: String,
        val playlistId: String?,
        val audioQuality: AudioQuality,
        val connectivityManager: ConnectivityManager,
        val notes: ChainNotes,
        val policy: AddressPolicy?,
        val wire: Wire,
        val holdWeb: Boolean,
        val preferredMime: String?,
        val steps: MutableList<String>,
        val wish: RouteWish?,
        val songId: String,
        val refusedByPlayer: Set<String>,
        val account: AccountBeforeGone,
        val isLoggedIn: Boolean,
        val script: WalkScript,
        trialWanted: YouTubeClient?,
        val trial: YouTubeClient?,
        val clients: List<YouTubeClient>,
        val accountSession: String?,
        val sessionId: String?,
        /** Whether the web client's video stream may be played from: see playerResponseForPlayback. */
        val videoStreamOk: Boolean = false,
    ) {
        fun msSince(from: Long) = (System.nanoTime() - from) / 1_000_000

        /** The name the walk, the trail and StreamOrder know [client] by: see [labelOf]. */
        fun label(client: YouTubeClient): String = labelOf(client, isLoggedIn)

        // Worked out on first use rather than up front. The authenticated client asks for a
        // signature timestamp and usually sits at the end of the chain never being reached, so
        // computing this because it is merely in the list would charge every song for an
        // extraction that nothing reads. NewPipe caches the player script, so the first client
        // that genuinely needs it pays once.
        var signatureTimestamp: Int? = null
        var signatureTimestampResolved = false
        fun signatureTimestampFor(client: YouTubeClient): Int? {
            if (!client.useSignatureTimestamp) return null
            if (!signatureTimestampResolved) {
                signatureTimestamp = wire.signatureTimestamp(videoId)
                signatureTimestampResolved = true
            }
            return signatureTimestamp
        }

        // The po tokens, made once and only when a client that carries one is asked. They used
        // to be made before anything was asked, for any chain with such a client in it, which
        // with the web client in the chain would be for every song VISIONOS serves.
        //
        // A web client's are made while its request is out and its address is being solved:
        // the token rides on the address and not in the request, so nothing has to wait for it
        // but the check. On a phone that hid 0.3 s of every song behind the 0.8 s of the other
        // two, and 1.5 s of the first song of a process (10 Oct 2026). Not a child of this walk:
        // a walk that ends without needing them must not wait for a WebView to finish.
        var pots: Deferred<PoTokenResult?>? = null
        // Read when they are started, not when the walk began: a visitorData the main client's
        // answer brought this walk (see visitorDataToAdopt below) is theirs to be made for.
        var potsSession: String? = null
        fun startPoTokens() {
            if (pots != null) return
            val session = sessionId ?: YouTube.visitorData
            potsSession = session
            pots = background.async { runCatching { wire.poTokens(videoId, session) }.getOrNull() }
        }
        // Waited for RouteTimes.PO_TOKEN_WAIT_MS at most in all, the WebView keeping its own
        // 20 s for the next song: a token that is late is not waited for again in this walk.
        var tokensDue = 0L
        suspend fun Deferred<PoTokenResult?>.inTime(): PoTokenResult? {
            if (tokensDue == 0L) tokensDue = System.nanoTime() + RouteTimes.poTokenWaitMs * 1_000_000
            val left = (tokensDue - System.nanoTime()) / 1_000_000
            return if (isCompleted) await() else if (left <= 0) null else withTimeoutOrNull(left) { await() }
        }
        // Said once a walk for each set, with why. The line used to depend on whether the tokens
        // were first asked for there, and a web client's never were, so a report read "the
        // video's token of 0 characters" and nothing else (#332).
        val saidNone = mutableSetOf<String>()
        fun sayNone(whose: String, tokens: Deferred<PoTokenResult?>, session: String?) {
            if (!saidNone.add(whose)) return
            val why = when {
                session == null -> "there is no session to make it for"
                tokens.isCompleted -> "none could be made"
                else -> "none came within ${RouteTimes.poTokenWaitMs / 1000} s"
            }
            Log.w(TAG, "[$videoId] No po token$whose: $why")
        }
        suspend fun poTokens(): PoTokenResult? {
            startPoTokens()
            val tokens = checkNotNull(pots)
            return tokens.inTime().also { if (it == null) sayNone("", tokens, potsSession) }
        }
        // The web client as the account carries tokens made for the account's session, as the
        // experiment's did when it played as the account. The walk's own are the visitor's
        // whenever the chain's web client is in it, and then the account's are made apart. With
        // no session of the account's to make them for, the account has the walk's own.
        var accountPots: Deferred<PoTokenResult?>? = null
        val accountTokensApart = accountSession != null && accountSession != sessionId
        fun startTokensFor(client: YouTubeClient) {
            if (client !== ACCOUNT_WEB_CLIENT || !accountTokensApart) return startPoTokens()
            if (accountPots == null) accountPots = background.async { runCatching { wire.poTokens(videoId, accountSession) }.getOrNull() }
        }
        /** The video's token and the session's that [client]'s address is tried with, either null when there is none. */
        suspend fun tokensFor(client: YouTubeClient): Pair<String?, String?> {
            if (client !== ACCOUNT_WEB_CLIENT || !accountTokensApart) return poTokens().let { it?.playerRequestPoToken to it?.streamingDataPoToken }
            startTokensFor(client)
            val tokens = checkNotNull(accountPots)
            val own = tokens.inTime()
            if (own != null) return own.playerRequestPoToken to own.streamingDataPoToken
            sayNone(" for the account", tokens, accountSession)
            // The account's own came to nothing, late behind the visitor's page or failed: the
            // video's token of the walk's own, when they were started and come in what is left
            // of the wait, is as good, since the video's token is the same whichever page made
            // it. Never the visitor's session's.
            val walks = pots?.inTime()
            return walks?.playerRequestPoToken to null
        }

        // A refusal from one client is not a refusal from YouTube. ANDROID_VR answers "Sign in to
        // confirm you're not a bot" on nearly every song and VISIONOS then serves it 150 ms later,
        // and reporting each of those to the throttle tripped the back off (which drops history
        // pings, downloads, sync and Home loads for as long as it lasts) and counted a strike, so
        // a genuine block later started at the top of the ladder. So: network failures are still
        // reported as they happen, but a block is only reported once the whole chain has failed,
        // only when a client that serves music gave it (see ChainNotes.blocked), and a working
        // stream from any client clears it.
        var blockedStatus: PlayerResponse.PlayabilityStatus? = null
        fun PlayerResponse.rememberBlock() {
            if (blockedStatus == null && Throttle.looksLikeBlock(playabilityStatus.reason)) {
                blockedStatus = playabilityStatus
            }
        }

        // The main client's answer, once it has been asked. It stays null for a song the client that
        // served the last one serves too, which is nearly all of them.
        var mainPlayerResponse: PlayerResponse? = null

        var format: PlayerResponse.StreamingData.Format? = null
        var streamUrl: String? = null
        var validated = false
        var streamExpiresInSeconds: Int? = null

        var streamPlayerResponse: PlayerResponse? = null
        var lastClient: YouTubeClient? = null
        // The best explanation any fallback client gave, kept because streamPlayerResponse is
        // overwritten every iteration and the last client is free to fail outright. Five Hours went
        // VISIONOS "UNPLAYABLE - This video is not available", IOS the same, then ANDROID returned
        // nothing at all, and the reason two clients had already supplied was dropped on the floor
        // in favour of "Unknown error". The main client is left out: ANDROID_VR gives the bot check
        // on nearly every song, so its reason says nothing about why this one failed.
        var explained: PlayerResponse.PlayabilityStatus? = null
        // What a fallback client said when it turned the request down outright, and the status the
        // last refused url got. Together they explain a chain that found urls and had every one
        // refused, where the reason is the cause and the status only its symptom.
        var fallbackRefusal: PlayerResponse.PlayabilityStatus? = null
        var refusedStatus: Int? = null
        // The most recent fallback client's own failure (a dropped connection, a timeout). Thrown
        // as itself when no fallback client explained anything, so MusicService can map it to no
        // connection or a timeout.
        var lastFallbackFailure: Throwable? = null
        // Whether one of those failures leaves it open what has become of the song: see
        // StreamCheck.leavesSongOpen.
        var songLeftOpen = false
        // Every fallback client's answer, for StreamCheck.unavailableSong.
        val fallbackSaid = mutableListOf<PlayerResponse.PlayabilityStatus>()
        val trail = mutableListOf<String>()
        init {
            if (trialWanted != null && trial == null) {
                // Without the script there is no timestamp to ask with and nothing to solve against.
                trail += "${label(trialWanted)} not asked, no player script"
                Log.w(TAG, "[$videoId] [${trialWanted.clientName}] not asked: the player script could not be had")
            }
        }
        // What each client asked gave, for StreamOrder to remember. A client the network never
        // reached, or whose url could not be checked, is left out: nothing was learned of it.
        val asked = mutableListOf<StreamOrder.Asked>()
        // The main client's refusal in words not read, and where in [asked] it goes should it be a strike: see
        // StreamOrder.songsOwnRefusal, decided in chainDone once the clients asked in English have spoken.
        var mainHeld: Pair<Int, StreamOrder.Asked>? = null
        // A check that did not answer, and the first VISIONOS address it left unchecked: see
        // StreamCheck.verdict and the end of the loop.
        var checkUnanswered = false
        var candidate: Unchecked? = null
        // Clients in a row whose /player did not answer in time, and whether the network is taken
        // for slow: by this walk, or by one in the last few minutes (see NetworkPace).
        var timedOutInARow = 0
        var slowNetwork = NetworkPace.isSlow()
        // Whether the last n step was given up for want of an answer, not failed.
        var decipherUnanswered = false
        // Whether any n step of this walk went unanswered. Every app client's goes through the
        // one player script, so the next would wait as long for the same fetch: 8 s per VISIONOS
        // name took the walk past its limit before the web client, which needs no NewPipe, was asked.
        var nStepUnanswered = false
        // Whether the account's web client, at its turn, was given an address on none of the
        // stream hosts: the song is private to the account. See PrivateSong.
        var accountOffStreamHost = false
        // The clients that turned the song down for a sign-in, not with the bot check: see privateSong after the loop.
        val askedForSignIn = mutableSetOf<String>()
        // For each client asked, where its own answer went in fallbackSaid when it was OK: see turn.
        var saidOkAt = -1

        // Says what was asked and answered, and remembers it. Whichever client the loop ended on,
        // successfully or not, and also when a failure ends it early, so a song that failed is
        // reported with the client that failed rather than with nothing.
        fun chainDone() {
            lastStreamClient = lastClient?.let { label(it) }
            lastStreamTrail = trail.joinToString(", ")
            Log.d(TAG, "[$videoId] chain: $lastStreamTrail")
            mainHeld?.let { (at, held) ->
                if (StreamOrder.songsOwnRefusal(fallbackSaid)) Log.d(TAG, "[$videoId] ${held.client}: the song's own refusal, no strike")
                else asked.add(at.coerceAtMost(asked.size), held)
                mainHeld = null
            }
            // Not the experiment's client: remembered, it would be looked for in a chain that
            // does not have it once the switch is off again.
            rememberAsked(if (trial == null) asked else asked.filterNot { it.client == label(trial) })
        }

        suspend fun walk(): PlaybackData {
            for ((clientIndex, client) in clients.withIndex()) {
                if (!turn(clientIndex, client)) break
            }

            // No client's check passed, and a VISIONOS address whose check did not answer was kept:
            // it plays rather than nothing. The last client's address used to be taken unchecked
            // instead, and signed out that is IOS's, which stops at 512 KB.
            if (streamUrl == null) candidate?.let { kept ->
                format = kept.format
                streamUrl = kept.url
                streamExpiresInSeconds = kept.expiresInSeconds
                streamPlayerResponse = kept.answer
                lastClient = kept.client
                validated = false
                trail[kept.trailAt] = StreamCheck.trailStep(kept.label, "OK", null, checked = true, note = "played unchecked")
                Log.w(TAG, StepLog.playedUnchecked(videoId, kept.label, RouteTimes.headWaitMs))
                watchLate(videoId, songId, kept)
            }

            return ended(format, streamUrl, streamExpiresInSeconds, streamPlayerResponse)
        }

        /**
         * The turn of [client], the walk's [clientIndex]th: false when the walk ends with it, true
         * when the next client is asked (the loop's break and continue).
         */
        suspend fun turn(clientIndex: Int, client: YouTubeClient): Boolean {
            // A VISIONOS address is in hand and the next client could not be heard and checked
            // in what is left of the resolve: the address plays, after the loop. Cut off from
            // outside, the walk used to lose it and the song with it, though it held a playable
            // address after 3 s.
            val left = resolveTimeLeft()
            if (candidate != null && left != null && left < RouteTimes.playerCapMs + RouteTimes.headWaitMs) {
                Log.w(TAG, "[$videoId] ${StepLog.limit(left)} left of the resolve, too little for ${label(client)}: the address in hand plays")
                return false
            }
            // reset for each client
            decipherUnanswered = false
            format = null
            streamUrl = null
            streamExpiresInSeconds = null

            // the main client's streams are tried like any other's, in whatever place it is asked
            val isMain = client === MAIN_CLIENT
            if (isMain) {
                Log.d(TAG, "Trying client: ${client.clientName}")
            } else {
                Log.d(TAG, "Trying fallback client: ${client.clientName}")

                if (client.loginRequired && !isLoggedIn) {
                    // skip client if it requires login but user is not logged in
                    return true
                }
            }
            // The account asked only because every client before it called the song gone: what it
            // says counts only if it plays the song or calls it gone too. See AccountBeforeGone.
            var beforeGone = false
            if (client === WEB_FALLBACK_CLIENT || client === ACCOUNT_WEB_CLIENT) {
                beforeGone = webTurn(client) ?: return true
            }
            lastClient = client
            val clientLabel = label(client)
            val asAccount = client.loginSupported && isLoggedIn
            // The experiment's client, of which nothing is counted: see TRIAL_CLIENT.
            val isTrial = client === trial
            if (asAccount && !isTrial) account.asked = true
            if (client === WEB_FALLBACK_CLIENT) account.webAsked = true
            if (beforeGone) {
                Log.i(TAG, "[$videoId] every client before it called the song gone: asking ${if (asAccount) "the account" else "YouTube Music's web client"} before calling it so")
            }
            // Where this client's own answer went in fallbackSaid when it was OK, so that an OK whose
            // address is then refused can be taken back (see the refusal below).
            saidOkAt = -1
            // A web client, the experiment's or the chain's: asked, deciphered and checked the same way.
            val isWeb = isTrial || client === WEB_FALLBACK_CLIENT || client === ACCOUNT_WEB_CLIENT
            if (isWeb) startTokensFor(client)

            // hl=en whatever the app's language. Throttle and the error screen know the bot
            // check and the age gate only by YouTube's English wording, and a fallback client's
            // reason is what they read. Any other reason is shown on the error screen as
            // YouTube wrote it, so a song refused for its own sake now reads in English there.
            // The main client keeps the app's hl: nothing in its answer is shown or read, its
            // routine bot check least of all (see ChainNotes.blocked).
            val askedAt = System.nanoTime()
            val timestamp = if (isWeb) script.playerScript()?.signatureTimestamp else signatureTimestampFor(client)
            val playerPot = if (isWeb || !client.useWebPoTokens) null else poTokens()?.playerRequestPoToken
            // A deadline on the request, where it used to have ktor's 30 s: see RouteTimes. The
            // last client of a walk, and every client once two in a row ran out, get the longer
            // one, so a network that is only slow still plays.
            val capMs = if (slowNetwork || clientIndex == clients.lastIndex) RouteTimes.playerSlowCapMs else RouteTimes.playerCapMs
            // RouteTimes.PLAYER_FRESH_MS, or later where answers are slow but come: see NetworkPace.
            val hedgeAfterMs = NetworkPace.hedgeAfter(RouteTimes.playerFreshMs, capMs)
            val answered =
                try {
                    // A second try of the same client on a new connection at hedgeAfterMs, within
                    // the budget: see hedged and HedgeBudget. Never the experiment's client.
                    hedged(
                        "/player", hedgeAfterMs, capMs,
                        mayHedge = { !isTrial && HedgeBudget.mayHedge(HedgeBudget.Kind.PLAYER, videoId) },
                        settles = { answer -> answer.isSuccess || !StreamOrder.networkDidNotAnswer(answer.exceptionOrNull()) },
                        onHedge = { Log.i(TAG, StepLog.freshTry(videoId, clientLabel, "/player", hedgeAfterMs)) },
                    ) { fresh ->
                        val sent = System.nanoTime()
                        // While the kept connections are not trusted, never one of them: see poolSuspect.
                        val hedgeTry = fresh && !poolSuspect()
                        wire.player(
                            videoId, playlistId, client,
                            // The timestamp of the very script its address will be solved against.
                            timestamp,
                            // None for a web client: its token is for the address. See TRIAL_CLIENT.
                            playerPot,
                            hlOverride = if (isMain) null else "en", policy = policy,
                            asWebPage = isWeb,
                            fresh = fresh || poolSuspect(),
                        ).also {
                            if (fresh) Log.i(TAG, StepLog.freshAnswered(videoId, clientLabel, "/player", msSince(sent)))
                            // The second try answered where the first did not: that one's connection is dead.
                            if (hedgeTry && it.isSuccess) poolCut(wire)
                        }
                    }
                } catch (e: StepTimedOut) {
                    Log.w(TAG, StepLog.timedOut(videoId, clientLabel, "/player", capMs))
                    poolCut(wire)
                    Result.failure(e)
                }
            // A connection turned away, faked in a debug build: every client but the two web ones
            // is answered the song is gone, before the walk judges the answer, so all that follows
            // (the probe, the new visitorData, the error) runs as it would that day. See
            // FaultInjection.Mode.TURNED_AWAY.
            val result = FaultInjection.turnedAway(answered, askedForReal = client === WEB_FALLBACK_CLIENT || client === ACCOUNT_WEB_CLIENT)
            result.onFailure { if (!isTrial && !beforeGone) Throttle.noteFailure(it) }
            // Two clients in a row that did not answer in time: the network is slow, not dead,
            // and the rest of the walk gets the longer limit. Said once.
            if (result.exceptionOrNull() is StepTimedOut && capMs == RouteTimes.playerCapMs) {
                if (++timedOutInARow >= RouteTimes.SLOW_AFTER && !slowNetwork) {
                    slowNetwork = true
                    NetworkPace.foundSlow()
                    Log.i(TAG, StepLog.slowNetwork(videoId, RouteTimes.playerSlowCapMs))
                }
            } else if (result.isSuccess) {
                timedOutInARow = 0
                if (!isTrial) {
                    // A slow answer takes the network for slow, or keeps it so: see NetworkPace.
                    val wasSlow = NetworkPace.isSlow()
                    NetworkPace.answered(msSince(askedAt))
                    if (!wasSlow && NetworkPace.isSlow()) Log.i(TAG, StepLog.slowAnswer(videoId, clientLabel, msSince(askedAt)))
                }
            }
            steps += StepLog.asked(clientLabel, result.getOrNull()?.playabilityStatus?.status, msSince(askedAt))
            streamPlayerResponse = result.getOrNull()
            result.exceptionOrNull()?.let { failure ->
                val unreached = StreamOrder.networkDidNotAnswer(failure)
                // Asked before a song is called gone, a client teaches StreamOrder nothing: see AccountBeforeGone.
                if (!unreached && !beforeGone) asked += StreamOrder.Asked(clientLabel, worked = false, asAccount)
                // No network at all ends the song at once, at the main client or the first
                // request of all, so offline the error comes quickly. Anything else, a timeout
                // above all, goes on to the next client: one request that did not answer said
                // nothing of the others (20 Oct 2026: VISIONOS hung 30 s and the song stopped).
                // See StreamOrder.endsWalkAtOnce.
                if ((isMain || clientIndex == 0) && StreamOrder.endsWalkAtOnce(failure)) {
                    trail += StreamCheck.trailStep(clientLabel, null, null, checked = false)
                    chainDone()
                    throw failure
                }
                if (!isTrial && !beforeGone) {
                    lastFallbackFailure = failure
                    if (StreamCheck.leavesSongOpen(unreached, asAccount)) songLeftOpen = true
                }
                Log.d(TAG, "[$videoId] $clientLabel: the request failed, ${StreamCheck.failureForLog(failure)}")
            }
            // Noted as having given no stream, until its url passes the check below.
            // A song YouTube calls gone, region locked or age gated says nothing of the client:
            // no strike. See StreamOrder.strikes.
            if (streamPlayerResponse != null && !beforeGone && StreamOrder.strikes(streamPlayerResponse?.playabilityStatus?.reason)) {
                val struck = StreamOrder.Asked(clientLabel, worked = false, asAccount)
                // The main client answers in the app's language (hlOverride above), whose words for a song that is gone
                // StreamOrder.strikes does not read: a refusal of the song (UNPLAYABLE, ERROR) is held until the clients
                // asked in English have answered (#420: ANDROID_VR rested with 97 strikes, one per Premium-only song,
                // refused in French). A sign-in asked for (the bot check above all) is the client's: a strike at once.
                if (isMain && StreamOrder.mayBeTheSongs(streamPlayerResponse?.playabilityStatus)) mainHeld = asked.size to struck
                else asked += struck
            }
            // A sign-in asked for in words other than the bot check's: the song's, should the walk
            // end as a private song. See privateSong after the loop.
            streamPlayerResponse?.playabilityStatus
                ?.takeIf { it.status == "LOGIN_REQUIRED" && !Throttle.looksLikeBlock(it.reason) }
                ?.let { askedForSignIn += clientLabel }
            if (!isMain && !isTrial && !beforeGone) streamPlayerResponse?.rememberBlock()
            // The account calling the song gone, wherever it stood in the chain: see SongUnavailable.byTheAccountToo.
            if (asAccount && !isTrial && streamPlayerResponse?.playabilityStatus?.let { it.status != "OK" && StreamCheck.saysGone(it.reason) } == true) {
                account.saidGone = true
            }

            if (isMain) {
                mainPlayerResponse = streamPlayerResponse
                // Without a visitorData YouTube issued, VISIONOS refuses every song and the chain
                // ends in IOS's 403 (issue #17: sw.js_data failed at every launch). The main client
                // has just answered, and its answer carries a fresh one whatever it said, so take
                // that before VISIONOS is asked. See StreamCheck.visitorDataToAdopt. An app without
                // one always asks the main client first: StreamOrder.order sees to that.
                StreamCheck.visitorDataToAdopt(YouTube.visitorData, streamPlayerResponse?.responseContext?.visitorData)
                    ?.let { found ->
                        Log.i(TAG, "[$videoId] no usable visitorData, taking the one ${MAIN_CLIENT.clientName}'s answer carried")
                        YouTube.visitorData = found
                        onVisitorDataFound?.invoke(found)
                    }
            } else if (!isTrial && !beforeGone) {
                streamPlayerResponse?.playabilityStatus?.let {
                    if (it.status == "OK") saidOkAt = fallbackSaid.size
                    fallbackSaid += it
                }
                if (Throttle.looksLikeBlock(streamPlayerResponse?.playabilityStatus?.reason)) notes.fallbackBlocked = true
                streamPlayerResponse?.playabilityStatus
                    ?.takeIf { it.status != null && it.status != "OK" && explained == null }
                    ?.let { explained = it }
                streamPlayerResponse?.playabilityStatus
                    ?.takeIf { it.status != null && it.status != "OK" && fallbackRefusal == null }
                    ?.let { fallbackRefusal = it }
            }
            val isVisionos = client.clientName == VISIONOS.clientName
            if (isVisionos && Throttle.looksLikeBlock(streamPlayerResponse?.playabilityStatus?.reason)) {
                notes.visionosRefused = true
            }
            trail += StreamCheck.trailStep(clientLabel, streamPlayerResponse?.playabilityStatus?.status, null, checked = false)

            Log.d(TAG, "[$videoId] stream client: ${client.clientName}, " +
                    "playabilityStatus: ${streamPlayerResponse?.playabilityStatus?.let {
                        it.status + (it.reason?.let { " - $it" } ?: "")
                    }}")

            return served(client, clientLabel, isWeb, isTrial, beforeGone, asAccount, isVisionos, streamPlayerResponse)
        }

        /**
         * Whether YouTube Music's web client, the visitor's or the account's, is asked at its turn:
         * null when it is passed over, and otherwise whether it is asked only because every client
         * before it called the song gone.
         */
        suspend fun webTurn(client: YouTubeClient): Boolean? {
            var beforeGone = false
            // How many songs before it were called gone, when this is the visitor's probe of a turned-away connection.
            var probeOf: Int? = null
            // A song every client asked before it calls gone used to be taken for gone for the
            // web client too, and passed over here, sparing a player script. It is not always
            // so: YouTube Music's own web client plays songs the others call "not available"
            // (issue #82). So the web client is asked, once, before the song is called gone:
            // as the account where the walk has the account's web client, which may be served
            // what a visitor is not, and as a visitor where it has not. See
            // StreamCheck.asksAccountBeforeGone and StreamCheck.asksWebBeforeGone.
            if (fallbackSaid.isNotEmpty() && fallbackSaid.all { it.status != "OK" && StreamCheck.saysGone(it.reason) }) {
                val goneBefore = othersGoneInARow(videoId)
                // While the connection is being turned away the account is spared, and the visitor's web client is
                // asked now and then instead (issues #376, #380): see StreamCheck.webProbeDue.
                val probing = client === WEB_FALLBACK_CLIENT && StreamCheck.webProbeDue(goneBefore, sinceWebProbeMs())
                beforeGone = when {
                    client === ACCOUNT_WEB_CLIENT -> StreamCheck.asksAccountBeforeGone(
                        fallbackSaid, unreached = songLeftOpen, askedAlready = account.asked, ofAnotherCopy = account.ofAnotherCopy,
                        othersGoneInARow = goneBefore,
                    )
                    // The account's turn comes: the same web client, asked as more than a visitor. Not while the
                    // connection is turned away, when the account is spared and the visitor's probe goes instead.
                    ACCOUNT_WEB_CLIENT in clients && !probing -> false
                    else -> StreamCheck.asksWebBeforeGone(
                        fallbackSaid, unreached = songLeftOpen, askedAlready = account.webAsked, ofAnotherCopy = account.ofAnotherCopy,
                        othersGoneInARow = goneBefore, probeDue = probing,
                    )
                }
                if (!beforeGone) return null
                if (probing) probeOf = goneBefore
            }
            // Held, the account's as well: asked in this pass it would serve every song as the
            // account, and the visitor's web client, the one that can be remembered, would
            // never be reached.
            if (holdWeb && notes.visionosRefused) {
                // A new visitorData comes first: see resolveWithNewVisitor. The pass that
                // tries it may come to the web client, whose solver is started meanwhile.
                notes.webHeld = true
                wire.warmSolver()
                return null
            }
            if (script.playerScript() == null) {
                // Without the script there is no timestamp to ask with and nothing to solve against.
                trail += "${label(client)} not asked, no player script"
                Log.w(TAG, "[$videoId] [${client.clientName}] not asked: the player script could not be had")
                return null
            }
            // Counted only once it is really asked: held or without a script it is due at the next song still.
            probeOf?.let { gone ->
                webProbedAt = probeClock().coerceAtLeast(1L)
                Log.i(TAG, "[$videoId] $gone songs in a row called gone: YouTube Music's web client asked as a visitor, " +
                    "as it is once every ${StreamCheck.WEB_PROBE_EVERY_MS / 60_000} minutes while the connection is turned away")
            }
            return beforeGone
        }

        /**
         * What [client]'s answer, [streamPlayerResponse], gives when it is OK: its address, read or
         * solved, then checked. False when the walk ends with it, as [turn].
         */
        suspend fun served(
            client: YouTubeClient,
            clientLabel: String,
            isWeb: Boolean,
            isTrial: Boolean,
            beforeGone: Boolean,
            asAccount: Boolean,
            isVisionos: Boolean,
            streamPlayerResponse: PlayerResponse?,
        ): Boolean {
            // process current client response
            if (streamPlayerResponse?.playabilityStatus?.status == "OK") {
                val format =
                    findFormat(
                        streamPlayerResponse,
                        audioQuality,
                        connectivityManager,
                        preferredMime,
                        wish?.sameStream,
                    ) ?: return true
                this.format = format
                // What kept a web client's address from being deciphered, for the log: see StreamCipher.whyNotSolved.
                var notDeciphered: String? = null
                // The account's own web client given an upload's address: see StreamCipher.isUploadAddress.
                var accountUpload = false
                // The web client's video stream solved with its audio, its address and its format, for
                // when the audio is refused: see VIDEO_STREAM_ITAG.
                var video: Pair<String, PlayerResponse.StreamingData.Format>? = null
                val address =
                    if (isWeb) {
                        // A web client's address is read here and solved by the solver, in what
                        // is left of its time: see TRIAL_CLIENT.
                        val asIssued = StreamCipher.read(format.url, format.signatureCipher)
                        // An upload's address is taken from the account's own web client and from
                        // no other client (#282, #400).
                        val forTheAccount = client === ACCOUNT_WEB_CLIENT
                        val onStreamHost = asIssued?.let { StreamCipher.onStreamHost(it) } == true
                        accountUpload = forTheAccount && asIssued != null && StreamCipher.isUploadAddress(asIssued.url)
                        // The chain's web client's and the account's alone, never with an upload, and on a stream host.
                        val videoStream = videoStreamOf(streamPlayerResponse)
                            ?.takeIf { videoStreamOk && !accountUpload && (client === WEB_FALLBACK_CLIENT || client === ACCOUNT_WEB_CLIENT) }
                        val videoIssued = videoStream?.let { StreamCipher.read(it.url, it.signatureCipher) }?.takeIf { StreamCipher.onStreamHost(it) }
                        // An address that is not fetched is not solved either: the song fails at
                        // once, and for that reason (#400).
                        val answers = asIssued?.takeIf { it.needsSolving && (onStreamHost || accountUpload) }?.let {
                            script.withinTrialTime {
                                runCatchingCancellable {
                                    // The video stream's signature and n in the same round, where there is one.
                                    wire.solve(
                                        checkNotNull(script.playerScript()),
                                        listOfNotNull(it.signature, videoIssued?.signature).distinct(),
                                        listOfNotNull(it.n, videoIssued?.n).distinct(),
                                    )
                                }
                                    // Only what kind of failure: its words are the solver's own.
                                    .onFailure { failure -> Log.w(TAG, "[$videoId] the solver gave nothing (${failure.javaClass.simpleName})") }
                                    .getOrNull()
                            }
                        }
                        if (asIssued == null) {
                            notDeciphered = "the cipher could not be read"
                            null
                        } else {
                            // Not before a song is called gone, where what the account says counts only
                            // if it plays the song or calls it gone too: see AccountBeforeGone.
                            if (forTheAccount && !beforeGone && !onStreamHost) accountOffStreamHost = true
                            if (videoStream != null && videoIssued != null) {
                                StreamCipher.solved(
                                    videoIssued,
                                    signature = videoIssued.signature?.let { answers?.signatures?.get(it) },
                                    n = videoIssued.n?.let { answers?.ns?.get(it) },
                                )?.let { video = it to videoStream }
                            }
                            val signature = asIssued.signature?.let { answers?.signatures?.get(it) }
                            val n = asIssued.n?.let { answers?.ns?.get(it) }
                            StreamCipher.solved(asIssued, signature = signature, n = n, forTheAccount = forTheAccount).also { solvedAddress ->
                                if (solvedAddress == null) {
                                    notDeciphered =
                                        if ((onStreamHost || accountUpload) && asIssued.needsSolving && answers == null) "the solver gave no answer"
                                        else StreamCipher.whyNotSolved(asIssued, signature, n, forTheAccount)
                                }
                            }
                        }
                    } else {
                        val decipheredAt = System.nanoTime()
                        val chosen = format
                        val needsScript = StreamCipher.read(chosen.url, chosen.signatureCipher)?.needsSolving == true
                        val got =
                            if (nStepUnanswered && needsScript) null
                            else try {
                                withTimeoutOrNull(RouteTimes.decipherWaitMs) { Deciphered(wire.decipher(chosen, videoId)) }
                            } catch (e: java.io.IOException) {
                                // The network failed while the script was fetched: no answer, as a timeout is.
                                Log.w(TAG, "[$videoId] [${client.clientName}] the n step got no answer (${e.javaClass.simpleName})")
                                null
                            }
                        decipherUnanswered = got == null
                        if (got == null && needsScript) nStepUnanswered = true
                        steps += StepLog.deciphered(msSince(decipheredAt), answered = got != null)
                        // An upload's address goes with the account's cookie, so it is never taken
                        // from a client asked as a visitor: see StreamCipher.isUploadAddress.
                        got?.address?.takeUnless { StreamCipher.isUploadAddress(it) }
                    }
                if (address == null) {
                    // Playable, and nothing the player could fetch. Said in the trail, where this
                    // step otherwise reads as a client that served.
                    val lacking = when {
                        format.url == null && format.signatureCipher == null -> StreamCheck.NO_ADDRESS
                        decipherUnanswered -> StreamCheck.NOT_DECIPHERED_IN_TIME
                        else -> StreamCheck.NOT_DECIPHERED
                    }
                    trail[trail.lastIndex] = StreamCheck.trailStep(clientLabel, "OK", null, checked = false, lacking = lacking)
                    // An n step that did not answer is the connection's, not the client's: no strike.
                    if (decipherUnanswered && asked.lastOrNull()?.client == clientLabel) asked.removeAt(asked.lastIndex)
                    Log.w(TAG, "[$videoId] [${client.clientName}] answered OK, $lacking${notDeciphered?.let { " ($it)" }.orEmpty()}")
                    return true
                }
                streamExpiresInSeconds =
                    streamPlayerResponse.streamingData?.expiresInSeconds ?: return true

                // The family the check goes over, for the log: see StreamFamily. A refusal over
                // the family /player was asked over is the client's or the visitor's, and no
                // longer something a fetch from another address could explain.
                val issuedTo = StreamFamily.of(address)?.label ?: "no family it names"
                // Its check given the longer try on a network taken for slow: a web client's never plays unchecked.
                val patient = slowNetwork || NetworkPace.isSlow()
                // The developer's switch that takes every direct address for refused, the video stream's
                // as much as any: see everyDirectRefused.
                val everyRefused = Unreleased.SABR && everyDirectRefused
                // The web client's video stream (VIDEO_STREAM_ITAG): asked first mid-song when it is the stream
                // the player has bytes of, as findFormat takes an adaptive one, and otherwise once its audio
                // is refused with every token.
                val videoAt = video?.takeIf { !everyRefused }
                val videoFirst = videoAt != null && wish?.sameStream?.first == VIDEO_STREAM_ITAG
                var videoCheck = if (videoAt != null && videoFirst) {
                    checkVideoStream(videoId, client, videoAt.first, videoAt.second, wire, patient, theSameStream = true)
                } else null
                // An address carries one po token or none and is checked once, but for a web
                // client's: see checkTrialAddress.
                val trialCheck =
                    if (!isWeb || StreamCheck.accept(videoCheck?.status)) null
                    else tokensFor(client).let { (videoPot, sessionPot) ->
                        checkTrialAddress(
                            videoId, client, address, format.contentLength, streamPlayerResponse,
                            videoPot, sessionPot, wire,
                            patient = patient,
                            // With a video stream to play, no 6 s wait on the audio first.
                            settle = videoAt == null || videoFirst,
                        )
                    }
                if (videoAt != null && !videoFirst && StreamCheck.verdict(trialCheck?.status) == StreamCheck.Verdict.REFUSED) {
                    videoCheck = checkVideoStream(videoId, client, videoAt.first, videoAt.second, wire, patient, theSameStream = false)
                }
                // The video stream, when its check passed: the song plays from it.
                val videoServed = videoCheck?.takeIf { StreamCheck.accept(it.status) }
                val checked = videoServed?.url
                    ?: trialCheck?.url
                    ?: StreamCipher.withPot(address, if (client.useWebPoTokens) poTokens()?.streamingDataPoToken else null)
                // The developer's switch: see visionosTakenForRefused. Said in the trail, so a
                // report made with it on cannot be read as YouTube's doing.
                val pretended = (isVisionos && visionosTakenForRefused) || (client === VISIONOS && ownVisionosTakenForRefused) ||
                    (Unreleased.SABR && everyDirectRefused)
                if (pretended) Log.w(TAG, "[$videoId] [${client.clientName}] its address is taken for refused: the developer's switch is on")
                val checkedAt = System.nanoTime()
                // The check runs apart from the walk, which waits for it a few seconds and no
                // more: an address whose check has not answered by then may still be played (see
                // StreamCheck.playsUnchecked), and the check goes on in the background to forget
                // it if the answer, when it comes, is a refusal. See watchLate.
                var stillChecking: Deferred<Int?>? = null
                val status = when {
                    // Before the web client's own check: this one takes every address for refused.
                    everyRefused -> 403
                    videoServed != null -> videoServed.status
                    trialCheck != null -> trialCheck.status
                    pretended -> 403
                    else -> {
                        val check = background.async { withTimeoutOrNull(RouteTimes.headLateMs) { wire.head(checked) } }
                        withTimeoutOrNull(RouteTimes.headWaitMs) { check.await() }
                            .also { if (!check.isCompleted) stillChecking = check }
                    }
                }
                val verdict = StreamCheck.verdict(status)
                steps += StepLog.checked(status, msSince(checkedAt))
                val carried = trialCheck?.pot
                streamUrl = checked
                // The video stream's check after the audio's, when it was asked: see StreamCheck.videoStreamStep.
                val videoNote = videoCheck?.let { StreamCheck.videoStreamStep(it.status, theSameStream = videoFirst) }
                trail[trail.lastIndex] =
                    if (trialCheck == null && videoServed != null) StreamCheck.trailStep(clientLabel, "OK", null, checked = false, note = videoNote)
                    else StreamCheck.trailStep(
                        clientLabel, "OK", if (videoServed != null) trialCheck?.status else status, checked = true,
                        with = trialCheck?.how ?: "the developer's switch on".takeIf { pretended },
                        note = videoNote,
                    )
                // For StreamOrder the client served or was refused by what the check answered. A
                // check that could not be made says more of the connection than of the client, so
                // nothing is remembered of it, even when its url is played. The client's own note
                // goes, when it made one: an OK in words that call the song gone made none (see
                // StreamOrder.strikes), and the last one noted, another client's, went instead.
                if (asked.lastOrNull()?.client == clientLabel) asked.removeAt(asked.lastIndex)
                // Not a client asked before a song is called gone: one song only YouTube Music's web
                // client plays must not make it the first asked for every song after (StreamOrder).
                if (status != null && !beforeGone) {
                    asked += StreamOrder.Asked(clientLabel, worked = verdict == StreamCheck.Verdict.PASS, asAccount)
                }
                if (verdict == StreamCheck.Verdict.PASS) {
                    // The video stream played: its format, with the length its check gave, is what the
                    // song's row and the player are told of.
                    // The walk's own, which the answer is made from: the local one is the audio's.
                    if (videoServed != null) this.format = videoServed.format
                    val servedFrom = videoServed?.let { StreamFamily.of(it.url)?.label ?: "no family it names" } ?: issuedTo
                    // working stream found
                    // The client's own name between the brackets, one word: tools/release-check/smoke.py reads this line.
                    Log.i(TAG, "[$videoId] [${clientLabel.substringBefore(' ')}] found working stream ($status), address issued to $servedFrom")
                    validated = true
                    // The token that served the audio, never the video stream's none.
                    if (isWeb && videoServed == null) potThatServed = carried
                    return false
                }
                // The player was refused an address of VISIONOS for this song a moment ago, under
                // this visitorData, played unchecked, and this check has said nothing either: taken
                // for that refusal, so that a new visitorData is tried after this pass (issue #17
                // on a link where no check answers in time). The walk used to hand the player the
                // same refused address again, unchecked, and the song was given up without a new
                // visitorData ever being tried. No strike: the check itself never answered.
                if (verdict == StreamCheck.Verdict.NO_ANSWER && isVisionos && !isTrial && refusedByPlayer.any { it in StreamCheck.UNCHECKED_OK }) {
                    trail[trail.lastIndex] = StreamCheck.trailStep(clientLabel, "OK", null, checked = true, note = "refused by the player before")
                    Log.w(TAG, "[$videoId] [${clientLabel.substringBefore(' ')}] its check did not answer, and the player was refused this song's VISIONOS address: taken for refused")
                    if (saidOkAt in fallbackSaid.indices && fallbackSaid[saidOkAt].status == "OK") {
                        fallbackSaid.removeAt(saidOkAt)
                        saidOkAt = -1
                    }
                    refusedStatus = 403
                    notes.visionosRefused = true
                    streamUrl = null
                    return true
                }
                if (verdict == StreamCheck.Verdict.NO_ANSWER) {
                    // No answer is the connection's, not YouTube's: see StreamCheck.verdict.
                    if (!isTrial && !beforeGone) checkUnanswered = true
                    val unchecked = Unchecked(format, checked, streamExpiresInSeconds, streamPlayerResponse, client, clientLabel, stillChecking, trail.lastIndex)
                    if (!isWeb && mayPlayUnchecked(clientLabel)) {
                        trail[trail.lastIndex] = StreamCheck.trailStep(clientLabel, "OK", null, checked = true, note = "played unchecked")
                        Log.w(TAG, StepLog.playedUnchecked(videoId, clientLabel, RouteTimes.headWaitMs))
                        Log.i(TAG, "[$videoId] [${clientLabel.substringBefore(' ')}] found working stream (unchecked), address issued to $issuedTo")
                        validated = false
                        watchLate(videoId, songId, unchecked)
                        return false
                    }
                    // Kept, for a walk that ends with nothing better: VISIONOS's address, which
                    // plays to the end, rather than none. See after the loop.
                    // Never with the maintainer's switch off: see RemoteRoutes.uncheckedPlay.
                    if (!isWeb && clientLabel in StreamCheck.UNCHECKED_OK && candidate == null && RemoteRoutes.uncheckedPlay) candidate = unchecked
                    Log.w(TAG, "[$videoId] [${clientLabel.substringBefore(' ')}] its check did not answer, address issued to $issuedTo")
                    streamUrl = null
                    return true
                }
                Log.w(TAG, "[$videoId] [${clientLabel.substringBefore(' ')}] got bad http status code $status, address issued to $issuedTo")
                // An OK whose address is refused says nothing of the song: it no longer stands in
                // the way of the others calling it gone. IOS answers OK for songs every other client
                // calls unavailable, then has its address refused (issue #29, 19 Oct 2026), and the
                // song failed with YouTube's raw words instead of being looked for under another id.
                // Not so the account's upload refused by its host: the song is the account's, and
                // the walk ends as a private song (see privateSong after the loop), not in the words
                // of the clients that were never to have it.
                if (!accountUpload && saidOkAt in fallbackSaid.indices && fallbackSaid[saidOkAt].status == "OK") {
                    fallbackSaid.removeAt(saidOkAt)
                    saidOkAt = -1
                }
                if (!isTrial && !beforeGone && !accountUpload) {
                    refusedStatus = status
                    if (isVisionos) notes.visionosRefused = true
                }
                streamUrl = null
            }
            return true
        }

        /**
         * What the walk came to, once no client is asked any more: the address found, or the failure
         * that says best why there is none. [format], [streamUrl], [streamExpiresInSeconds] and
         * [streamPlayerResponse] are the walk's own, as the last client asked, or the address kept,
         * left them.
         */
        fun ended(
            format: PlayerResponse.StreamingData.Format?,
            streamUrl: String?,
            streamExpiresInSeconds: Int?,
            streamPlayerResponse: PlayerResponse?,
        ): PlaybackData {
            // The account was given the song at an address on none of the stream hosts: the song is
            // private to it, one uploaded to YouTube Music above all (issues #282 and #400). Not over
            // the bot check, which is the network's (#124). Known before what was asked is remembered:
            // the routes' sign-ins asked for it were the song's, and are no strike, whether the upload
            // then played or not (#400's log: after three private songs VISIONOS's other identities
            // rested 6 h). The bot check, the main client's included, is one as always.
            val privateToTheAccount = accountOffStreamHost && fallbackSaid.none { it.status != "OK" && Throttle.looksLikeBlock(it.reason) }
            if (privateToTheAccount) asked.removeAll { !it.worked && it.client in askedForSignIn }
            // And nothing played: the host refused the account's upload, or the address was on no host
            // the app fetches from. A private song, unless one of the endings said before it below.
            val privateSong = privateToTheAccount && streamUrl == null &&
                StreamCheck.unavailableSong(fallbackSaid, unreached = songLeftOpen) == null &&
                refusedStatus == null && !checkUnanswered && !nStepUnanswered

            // Written before the throws below, so a failure is reported with the client that failed.
            chainDone()

            // For the throttle, which playerResponseForPlayback tells once it knows whether a second
            // pass is needed and how it went.
            notes.gotStream = streamUrl != null
            notes.blocked = blockedStatus

            // The song itself turned down by every client that serves music: its own kind of failure,
            // in the words of the first of them, and with the account's word when it said so too.
            if (streamUrl == null) {
                StreamCheck.unavailableSong(fallbackSaid, unreached = songLeftOpen)?.let { gone ->
                    throw SongUnavailable(gone.reason ?: gone.status, byTheAccountToo = account.saidGone)
                }
            }

            // Every url the chain produced was refused by its check. Say why in the words of the client
            // that turned the request down, rather than "Could not find stream url".
            refusedStatus?.let { status ->
                if (streamUrl == null) {
                    throw PlaybackException(
                        StreamCheck.refusalMessage(fallbackRefusal?.reason, status),
                        null,
                        PlaybackException.ERROR_CODE_REMOTE_ERROR,
                    )
                }
            }

            // No address refused and none answered for: the connection's doing, a timeout for the
            // player to try again, and not "Could not find stream url".
            if (streamUrl == null && checkUnanswered) {
                throw StepTimedOut("stream check", RouteTimes.headWaitMs)
            }
            // The same for the n step: the player script that did not come is the network's doing,
            // where "Missing stream expire time" used to stop the song for good.
            if (streamUrl == null && nStepUnanswered) {
                throw StepTimedOut("n step", RouteTimes.decipherWaitMs)
            }
            // A private song (see privateSong above) is said so, where the walk ended in whatever came
            // last: "Missing stream expire time" with the account asked last, and the last refusal's
            // raw words with playback always as the account.
            if (privateSong) {
                throw PrivateSong()
            }

            if (streamPlayerResponse == null) {
                // A fallback client's reason first, then its own failure, then the generic error: see
                // StreamCheck.resolveOnceFailure.
                when (val failure = StreamCheck.resolveOnceFailure(explained, lastFallbackFailure)) {
                    is StreamCheck.ChainFailure.Explained -> throw PlaybackException(
                        failure.message,
                        null,
                        PlaybackException.ERROR_CODE_REMOTE_ERROR,
                    )
                    is StreamCheck.ChainFailure.LastFailure -> throw failure.cause
                    StreamCheck.ChainFailure.Unknown -> throw Exception("Bad stream player response")
                }
            }
            if (streamPlayerResponse.playabilityStatus.status != "OK") {
                throw PlaybackException(
                    streamPlayerResponse.playabilityStatus.reason,
                    null,
                    PlaybackException.ERROR_CODE_REMOTE_ERROR
                )
            }
            // The last client answered OK and gave nothing to fetch (an address that could not be
            // deciphered, none at all), after the others had turned the request down for a sign-in:
            // that is the story, and the bare errors below are not. Issue #124.
            if (streamExpiresInSeconds == null || format == null || streamUrl == null) {
                StreamCheck.signInWanted(fallbackSaid)?.let { throw SignInWanted(it) }
            }
            if (streamExpiresInSeconds == null) {
                throw Exception("Missing stream expire time")
            }
            if (format == null) {
                throw Exception("Could not find format")
            }
            if (streamUrl == null) {
                throw Exception("Could not find stream url")
            }

            // Never the url itself: its query carries the address it was issued to, which is the
            // listener's own, and logcat gets pasted into issues as it is. See StreamCheck.urlForLog.
            Log.d(TAG, "[$videoId] stream url: ${StreamCheck.urlForLog(streamUrl)}")

            /**
             * Loudness for volume normalisation.
             *
             * [MAIN_CLIENT] is documented above as the source of metadata, but ANDROID_VR returns no
             * playerConfig.audioConfig at all, so taking it only from there leaves loudness null on
             * every track and normalisation silently does nothing. The client that actually served the
             * stream does return one, so fall back to it.
             *
             * Preference order matters: the main client stays first so that if it ever starts sending
             * audioConfig again we use its numbers, since normalisation targets can differ per client
             * and mixing a target from one with a measurement from another would be wrong.
             *
             * Now that the main client is not asked for every song (see [StreamOrder]), its answer is
             * there only when the walk reached it, and then it is preferred as before. Each number
             * comes whole from one answer, so nothing is mixed either way.
             */
            val audioConfig = mainPlayerResponse?.playerConfig?.audioConfig
                ?: streamPlayerResponse.playerConfig?.audioConfig

            // The main client's details when it gave any, which a refusal does not, and the serving
            // client's otherwise. Only the length is read from them (MusicService.recoverSong), and
            // without them that asked VISIONOS for it in a request of its own.
            val videoDetails = mainPlayerResponse?.videoDetails ?: streamPlayerResponse.videoDetails

            // The main client's or none, as it always was: a refusal carries none, so none has been
            // the rule for weeks. It goes into a column of the format row that nothing reads, and
            // another client's is not put there in its place: a play is reported with an address
            // asked for at the time (see playerResponseForMetadata).
            val playbackTracking = mainPlayerResponse?.playbackTracking

            return PlaybackData(
                audioConfig,
                videoDetails,
                playbackTracking,
                format,
                streamUrl,
                streamExpiresInSeconds,
                validated,
                client = lastClient?.let { label(it) },
            )
        }
    }

    /**
     * Simple player response intended to use for metadata only.
     * Stream URLs of this response might not work so don't use them.
     */
    /**
     * WEB_REMIX used to serve this, and stopped. YouTube tightened the poToken requirement on the
     * web /player endpoint, so the request now comes back UNPLAYABLE ("The page needs to be
     * reloaded") with no playbackTracking at all. That is silent: MusicService reads
     * `playbackTracking?.videostatsPlaybackUrl?.baseUrl` and the `playbackUrl?.let { }` below it
     * simply does nothing when it is null, so registerPlayback never fires and nothing reaches the
     * user's YouTube history. No error, no log.
     *
     * Probed directly against the API rather than guessed. With a fresh visitorData:
     *   WEB_REMIX                -> UNPLAYABLE, no playbackTracking
     *   WEB_REMIX + sts          -> byte-identical, so signatureTimestamp is NOT the problem
     *   ANDROID_VR (MAIN_CLIENT) -> LOGIN_REQUIRED, which is why the old comment here said
     *                               ANDROID_VR does not work with history
     *   VISIONOS                 -> OK, real videostatsPlaybackUrl
     *
     * VISIONOS it is. This path is metadata only, its stream urls are never used, and the only
     * other caller just wants videoDetails.lengthSeconds, which VISIONOS also returns.
     *
     * What that probe never tried is WEB_REMIX with a po token, and that was all it lacked: see
     * [playerResponseAsAccount], which a signed-in listener's play asks first since October 2026,
     * because an address from this request names nobody. This one is still what a play reports
     * to when that gives no address or is not made, and what a song's length is asked of.
     */
    suspend fun playerResponseForMetadata(
        videoId: String,
        playlistId: String? = null,
    ): Result<PlayerResponse> =
        // hl=en: noteThrottle hands the reason to Throttle.looksLikeBlock, which knows the bot
        // check only in English. Nothing here shows the reason.
        playerOverBestFamily { policy ->
            YouTube.player(videoId, playlistId, client = VISIONOS, hlOverride = "en", addressPolicy = policy)
        }.noteThrottle()

    /**
     * What the account's request came to: the answer, when one came in time, and what the request
     * was made with. For the line the log gets and for the check in developer options, which is
     * why it keeps the time each part took.
     */
    class AccountAnswer(
        /** YouTube's answer or the failure to get one. Null when the time ran out first. */
        val answer: Result<PlayerResponse>?,
        /** What the request had to be asked without: the timestamp, the token, or both. */
        val without: Set<ListenReporting.AccountStep>,
        /** What it was waiting for when the time ran out, and null when it answered in time. */
        val outOfTimeAt: ListenReporting.AccountStep?,
        /** How long each part took, of those that were finished. */
        val steps: Map<ListenReporting.AccountStep, Long>,
        val tookMs: Long,
    ) {
        /** The address a play is reported to, when the answer carried one. */
        val address: String?
            get() = answer?.let { addressIn(it) }
    }

    /** The address a play is reported to, from a /player answer that carries one. */
    fun addressIn(answer: Result<PlayerResponse>): String? =
        answer.getOrNull()?.playbackTracking?.videostatsPlaybackUrl?.baseUrl?.takeIf { it.isNotBlank() }

    /** Where the account's request has got to, written as it goes and read when its time is up. */
    private class AccountProgress {
        @Volatile
        var at = ListenReporting.AccountStep.SIGNATURE_TIMESTAMP
        val without: MutableSet<ListenReporting.AccountStep> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val steps = java.util.concurrent.ConcurrentHashMap<ListenReporting.AccountStep, Long>()
    }

    /**
     * /player asked as the account, for the address a play is reported to and for nothing else.
     * See [ListenReporting.addressRequests] for when, and [ListenReporting.ACCOUNT_ADDRESS_CLIENT]
     * for why this client.
     *
     * The request above is a visitor's, VISIONOS taking no cookie, so the address it hands back
     * names nobody, and a brand account's channel is named nowhere in the report that follows.
     * This one carries the cookie and onBehalfOfUser, so its address is issued to the channel that
     * is signed in. It is AsterTune's request (commit 6ea96c90): WEB_REMIX with the signature
     * timestamp and a player po token, the token made for the video once the WebView has made one
     * for the session. Without the token YouTube answers UNPLAYABLE and no address. The request
     * is sent all the same when the timestamp or the token could not be had, as theirs is, and
     * [AccountAnswer.without] says so for the log.
     *
     * All of it within [limitMs], after which the caller uses the visitor's address: see
     * [ListenReporting.answerWithin]. The timestamp is read from the player's script and the token
     * comes out of a WebView, and neither may hold a finished play back.
     *
     * It is kept away from what the stream chain has learned, because its client is one the chain
     * never asks:
     * - The throttle is not told. One client's refusal is not YouTube's, and the visitor's
     *   request that follows a refusal tells the throttle what it always has.
     * - It goes over the address family the chain found to work, and what it finds is forgotten.
     */
    suspend fun playerResponseAsAccount(
        videoId: String,
        limitMs: Long = ListenReporting.ACCOUNT_ADDRESS_LIMIT_MS,
    ): AccountAnswer {
        val started = System.nanoTime()
        fun since(from: Long) = (System.nanoTime() - from) / 1_000_000
        val progress = AccountProgress()
        val answer = ListenReporting.answerWithin(limitMs) {
            var stepStarted = System.nanoTime()
            fun stepDone(step: ListenReporting.AccountStep, next: ListenReporting.AccountStep?, missing: Boolean = false) {
                progress.steps[step] = since(stepStarted)
                if (missing) progress.without += step
                if (next != null) progress.at = next
                stepStarted = System.nanoTime()
            }

            val signatureTimestamp = getSignatureTimestampOrNull(videoId)
            stepDone(ListenReporting.AccountStep.SIGNATURE_TIMESTAMP, ListenReporting.AccountStep.PO_TOKEN, missing = signatureTimestamp == null)

            // The identifier the stream chain would use, so that a chain that asks for a token
            // again finds the same WebView and not one made for another session.
            val session = StreamCheck.accountSessionForTokens(YouTube.dataSyncId?.takeIf { YouTube.cookie != null }) ?: YouTube.visitorData
            val webPlayerPot = getWebClientPoTokenOrNull(videoId, session)?.playerRequestPoToken
            stepDone(ListenReporting.AccountStep.PO_TOKEN, ListenReporting.AccountStep.ANSWER, missing = webPlayerPot == null)

            playerOverBestFamily(remember = false) { policy ->
                YouTube.player(
                    videoId,
                    client = ListenReporting.ACCOUNT_ADDRESS_CLIENT,
                    signatureTimestamp = signatureTimestamp,
                    webPlayerPot = webPlayerPot,
                    hlOverride = "en",
                    addressPolicy = policy,
                )
            }.also { stepDone(ListenReporting.AccountStep.ANSWER, null) }
        }
        return AccountAnswer(
            // A failure of the work itself and a failed request are the same to the caller.
            answer = answer?.fold(onSuccess = { it }, onFailure = { Result.failure(it) }),
            without = progress.without.toSet(),
            outOfTimeAt = if (answer == null) progress.at else null,
            steps = progress.steps.toMap(),
            tookMs = since(started),
        )
    }

    /** Outcome of a loudness lookup. Distinguishes "no value exists" from "the request failed". */
    sealed interface LoudnessResult {
        data class Found(val loudnessDb: Double) : LoudnessResult

        /** A client answered with no loudness, or a value outside the plausible range, and no other client had one. */
        data object Unavailable : LoudnessResult

        /** Network or server problem, or every client turned the song away. Worth retrying later; NOT worth writing anything for. */
        data class Failed(val cause: Throwable?) : LoudnessResult
    }

    /**
     * The clients a song's loudness is asked of, in this order, the next only when the ones before
     * gave none ([loudnessFor]). Each is asked anonymously: no cookie, no signature timestamp and
     * no poToken.
     *
     * VISIONOS first, as it always was: probed directly it is the client that answers, where
     * WEB_REMIX returns UNPLAYABLE on the poToken check and ANDROID_VR returns LOGIN_REQUIRED. Then
     * its two other identities ([VISIONOS_IDENTITIES]): the same client to YouTube, said the way
     * other projects say it, which is how it gets through on a day its own way is turned away. Then
     * IOS, whose streams are refused but whose answer carries the loudness (the stream probe of
     * 8 Oct 2026: experiments/features/stream-first-try/NOTES.md).
     *
     * Not ANDROID_VR: it sends no audioConfig even when it plays (see [MAIN_CLIENT]), so its OK
     * would say that a song has no loudness when it has. Not the web client: asked without a
     * poToken it is turned away, and a refusal carries no loudness.
     */
    internal val LOUDNESS_CLIENTS: List<YouTubeClient> = listOf(VISIONOS, YouTubeClient.VISIONOS_1_04, YouTubeClient.VISIONOS_SAFARI, IOS)

    /**
     * Fetches just the loudness for one video id, without touching playback.
     *
     * [LOUDNESS_CLIENTS] in turn, the next only when the one before gave no loudness: turned away,
     * failed, or answered without it. [pace] is asked before each request, with whether it is one
     * of the extra clients, and may hold it or say no: LoudnessRepair keeps the extra ones to a pace
     * (LoudnessPacing). Each request has [timeoutMs].
     *
     * Unavailable only when a client answered without loudness and none had it. A refusal carries
     * no loudness whatever the song has, and this used to take VISIONOS turned away for a song with
     * none: the repair then said "no volume information on YouTube" of every song it asked, and
     * asked about none of them again until the app was restarted. That is Failed now, and the song
     * is asked again at the next run.
     *
     * Nothing here is written to the database and no stream is resolved, so a failure costs only
     * the requests. The caller decides what to do about each outcome.
     */
    suspend fun loudnessFor(videoId: String, timeoutMs: Long, pace: suspend (extra: Boolean) -> Boolean): LoudnessResult =
        loudnessFromClients(LOUDNESS_CLIENTS, pace) { client ->
            // hl=en for the same reason as playerResponseForMetadata. LoudnessRepair's batch is
            // exactly the background work the back off exists to stop on a refused network.
            withTimeoutOrNull(timeoutMs) {
                playerOverBestFamily { policy ->
                    YouTube.player(videoId, client = client, hlOverride = "en", addressPolicy = policy)
                }.noteThrottle()
            } ?: Result.failure(TimeoutException("${labelOf(client, isLoggedIn = false)} gave no answer in $timeoutMs ms"))
        }

    /** The walk of [loudnessFor] over [clients], its requests made by [ask], so that a test can answer them. */
    internal suspend fun loudnessFromClients(
        clients: List<YouTubeClient>,
        pace: suspend (extra: Boolean) -> Boolean,
        ask: suspend (YouTubeClient) -> Result<PlayerResponse>,
    ): LoudnessResult {
        var answeredWithout = false
        var lastError: Throwable? = null
        for ((index, client) in clients.withIndex()) {
            if (!pace(index > 0)) break
            val answer = ask(client)
            val response = answer.getOrNull()
            if (response == null) {
                lastError = answer.exceptionOrNull()
                continue
            }
            val db = response.playerConfig?.audioConfig?.effectiveLoudnessDb
            // Same sanity band the player applies. Observed range over 3178 real rows is -16.5 to
            // +12.6, so anything outside this is not a loudness figure and must not be stored.
            if (db != null && db.isFinite() && db in -60.0..40.0) return LoudnessResult.Found(db)
            val status = response.playabilityStatus
            // An answer that plays and has no loudness says the song has none, unless another
            // client has it: one client's silence is not the song's.
            if (status.status == "OK") answeredWithout = true
            else lastError = IllegalStateException("${labelOf(client, isLoggedIn = false)} answered ${status.status}: ${status.reason.orEmpty()}")
        }
        return if (answeredWithout) LoudnessResult.Unavailable else LoudnessResult.Failed(lastError)
    }

    /** Prints what YouTube offered and what was taken, in the debug app and the Preview (their run logs keep it). */
    private val TRACE_FORMATS = com.dd3boh.outertune.BuildConfig.DEV_BUILD

    private fun findFormat(
        playerResponse: PlayerResponse,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferredMime: String? = null,
        // Mid-song, the stream the player has bytes of: taken whenever it is offered, so the rest
        // of the song is the same encoding. See RouteWish.
        sameStream: Pair<Int, Long>? = null,
    ): PlayerResponse.StreamingData.Format? {
        val offered = playerResponse.streamingData?.adaptiveFormats
            ?.filter { it.isAudio && (preferredMime == null || it.mimeType.startsWith(preferredMime)) }
        if (offered.isNullOrEmpty()) return null
        // For a video offered in several languages, which one plays and why (#151). Said in every
        // build: it is what a report of the wrong language is read by. Nothing for a song.
        fun say(taken: PlayerResponse.StreamingData.Format?, kept: Boolean = false) {
            OriginalAudio.said(offered, taken, kept)?.let { Log.i(TAG, "[${playerResponse.videoDetails?.videoId}] $it") }
        }
        if (sameStream != null) {
            // Whatever its language: the rest of a song begun in a dub is that dub, never two in one copy.
            offered.firstOrNull { it.itag == sameStream.first && it.contentLength == sameStream.second }?.let {
                say(it, kept = true)
                return it
            }
        }
        // The streams in the language the video was made in. AudioPick keeps to them by itself;
        // here so that the trace below lists what the quality is chosen among.
        val audioFormats = OriginalAudio.of(offered)
        if (TRACE_FORMATS) {
            android.util.Log.d(
                "YTPlayerUtils",
                "quality=$audioQuality offered=" + audioFormats.joinToString {
                    "${it.itag}:${it.mimeType.substringBefore(';')}@${it.bitrate}"
                },
            )
        }

        // The tiers are AudioPick's: Highest and High count Opus at what it is worth to the ear
        // (#57) and never drop on mobile data; Low takes the smallest, and Auto on metered data the
        // middle one (#88). Among the AAC streams alone once this phone's Opus decoder has failed
        // (#381, DecoderDeath), and among the Opus ones once its AAC decoder has, and no Opus one (#478).
        val aacFirst = DecoderDeath.aacFirst
        val opusFirst = DecoderDeath.opusFirst
        return AudioPick.choose(audioFormats, audioQuality, connectivityManager.isActiveNetworkMetered, aacFirst, opusFirst).also {
            if (TRACE_FORMATS) {
                android.util.Log.d(
                    "YTPlayerUtils",
                    "quality=$audioQuality took=${it?.itag}@${it?.bitrate} metered=${connectivityManager.isActiveNetworkMetered}" +
                        if (aacFirst) " aacFirst" else if (opusFirst) " opusFirst" else "",
                )
            }
            say(it)
        }
    }

    /**
     * The status a HEAD request for the stream url gets, or null when the request itself fails.
     *
     * 2xx means the url plays to the end. IOS and ANDROID urls answer 403 here while still serving
     * the first 512 KB of a ranged GET, so a url that fails this check fails partway through the
     * song, not at the start. [StreamCheck.accept] turns the answer into a decision.
     */
    private suspend fun streamStatus(url: String, patient: Boolean = false): Int? = streamHead(url, patient)?.status

    /** What a HEAD request for a stream answered: its status, and the length it gave, null when it gave none. */
    internal class Head(val status: Int, val length: Long?)

    /** [streamStatus] with the length the answer gave: see [Wire.headAndLength]. */
    private suspend fun streamHead(url: String, patient: Boolean = false): Head? {
        // The second try starts at RouteTimes.HEAD_FRESH_MS beside the first when the budget
        // allows, and after it otherwise, as it always did. The check's client keeps no
        // connection, so every try is on a new one. [patient]: see Wire.head.
        val tryMs = if (patient) RouteTimes.HEAD_SLOW_TRY_MS else RouteTimes.HEAD_TRY_MS
        var hedgedYet = false
        val first = try {
            hedged(
                "HEAD", RouteTimes.headFreshMs, 2 * tryMs,
                mayHedge = { HedgeBudget.mayHedge(HedgeBudget.Kind.HEAD, url) },
                settles = { it != null },
                onHedge = { hedgedYet = true },
            ) { fresh -> headTry(url, if (fresh) 2 else 1, patient) }
        } catch (e: StepTimedOut) {
            null
        }
        return first ?: if (hedgedYet) null else headTry(url, 2, patient)
    }

    /** One HEAD request, its status and length or null; each failed try is logged with its time. */
    private suspend fun headTry(url: String, attempt: Int, patient: Boolean = false): Head? {
        val started = System.nanoTime()
        return try {
            val request = okhttp3.Request.Builder().head().url(url).build()
            (if (patient) patientCheckCalls.newCall(request) else checkCalls.newCall(request)).await().use {
                Head(it.code, it.header("Content-Length")?.toLongOrNull()?.takeIf { length -> length > 0 })
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Each failed try, with its time: the first one used to say nothing, and a slow
            // start could not be explained (FAILURE-MAP weakness 10).
            val ms = (System.nanoTime() - started) / 1_000_000
            Log.w(TAG, "HEAD try $attempt of 2 failed after ${StepLog.seconds(ms)}: ${StreamCheck.failureForLog(e)}")
            if (attempt == 2) reportException(e)
            null
        }
    }

    /**
     * Wrapper around the [NewPipeUtils.getSignatureTimestamp] function which reports exceptions
     */
    private fun getSignatureTimestampOrNull(
        videoId: String
    ): Int? {
        return NewPipeUtils.getSignatureTimestamp(videoId)
            .onFailure {
                reportException(it)
            }
            .getOrNull()
    }

    /**
     * Wrapper around the [NewPipeUtils.getStreamUrl] function which reports exceptions
     */
    private fun findUrlOrNull(
        format: PlayerResponse.StreamingData.Format,
        videoId: String
    ): String? {
        val result = NewPipeUtils.getStreamUrl(format, videoId)
        val failure = result.exceptionOrNull() ?: return result.getOrNull()
        // The network failed while the script was fetched: thrown, so the walk takes it for no
        // answer and strikes no client. NewPipe keeps no such failure, nothing to clear.
        if (failure is java.io.IOException) throw failure
        reportException(failure)
        // What NewPipe failed to read it keeps for the life of the process: cleared, at most
        // every 10 minutes, so the next song tries the script again.
        if (NewPipeUtils.clearAfterFailure()) Log.w(TAG, "[$videoId] the n step failed, NewPipe's player script is fetched again for the next song")
        return null
    }

    /**
     * Wrapper around the [PoTokenGenerator.getWebClientPoToken] function which reports exceptions
     */
    private fun getWebClientPoTokenOrNull(videoId: String, sessionId: String?): PoTokenResult? {
        if (sessionId == null) {
            // A warning, so that a report has it: a release build has no debug lines.
            Log.w(TAG, "[$videoId] No session identifier to make a po token for")
            return null
        }
        try {
            return poTokenGenerator.getWebClientPoToken(videoId, sessionId)
        } catch (e: Exception) {
            reportException(e)
        }
        return null
    }
}

/**
 * Runs the call on OkHttp's own threads and suspends until it answers. Cancelling the coroutine
 * cancels the call, which a blocking execute() never noticed: a walk that gave up on a check left
 * it holding a thread and a connection until its own limits ran out.
 */
internal suspend fun okhttp3.Call.await(): okhttp3.Response = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : okhttp3.Callback {
        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
            continuation.resume(response) { _, value, _ -> value.close() }
        }

        override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
            if (continuation.isActive) continuation.resumeWith(Result.failure(e))
        }
    })
}

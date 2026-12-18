package com.zionhuang.innertube

import com.zionhuang.innertube.models.Context
import com.zionhuang.innertube.models.YouTubeClient
import com.zionhuang.innertube.models.YouTubeLocale
import com.zionhuang.innertube.models.body.*
import com.zionhuang.innertube.utils.parseCookieString
import com.zionhuang.innertube.utils.sha1
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.compression.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponsePipeline
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.util.encodeBase64
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.net.Proxy
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Provide access to InnerTube endpoints.
 * For making HTTP requests, not parsing response.
 */
class InnerTube {
    private var httpClient = createClient()

    var locale = YouTubeLocale(
        gl = Locale.getDefault().country,
        hl = Locale.getDefault().toLanguageTag()
    )
    var visitorData: String? = null
    var dataSyncId: String? = null
    var cookie: String? = null
        set(value) {
            field = value
            cookieMap = if (value == null) emptyMap() else parseCookieString(value)
        }
    private var cookieMap = emptyMap<String, String>()

    /**
     * The account a request is made on behalf of (context.user.onBehalfOfUser): [dataSyncId], but
     * only while the cookie proves a sign-in. YouTube Music's page gives a signed-out visitor a
     * DATASYNC_ID too ("V2e6a5248||"), and a request that names one with no sign-in behind it is
     * answered 401, "missing required authentication credential". Every radio start names the
     * account, so somebody who had once opened the sign-in page and left it had every radio
     * refused, while search and Home worked (Val, 4 Nov 2026).
     */
    val accountId: String?
        get() = dataSyncId?.takeIf { it.isNotBlank() && "SAPISID" in cookieMap }

    /** Whether the cookie holds a sign-in, whatever channel of it the app uses. */
    val signedIn: Boolean
        get() = "SAPISID" in cookieMap

    var proxy: Proxy? = null
        set(value) {
            field = value
            httpClient.close()
            httpClient = createClient()
            familyClients.values.forEach { it.close() }
            familyClients.clear()
            freshClients.values.forEach { it.close() }
            freshClients.clear()
        }

    /**
     * One client per [AddressPolicy], made when first asked for.
     *
     * Separate clients rather than one with a switch: OkHttp reuses a pooled connection for any
     * request to the same host, so a client that had connected over IPv6 would go on sending over
     * IPv6 whatever it was told afterwards.
     */
    private val familyClients = ConcurrentHashMap<AddressPolicy, HttpClient>()

    /**
     * The client for [policy], or the ordinary one when there is none or a proxy is set. Through a
     * proxy the proxy picks the family, and pinning the lookup of its own name would only break it.
     */
    private fun clientFor(policy: AddressPolicy?): HttpClient =
        if (policy == null || proxy != null) httpClient
        else familyClients.computeIfAbsent(policy) { createClient(it) }

    /**
     * Clients that keep no connection, one per policy, made when first asked for: a second try of
     * /player goes out on a new connection, never on the pooled one the first may be stuck on.
     * On 20 Oct 2026 a request on a connection the network had dropped never answered, and the
     * same request on a new one answered at once, every time.
     */
    private val freshClients = ConcurrentHashMap<Any, HttpClient>()
    private val noPolicy = Any()

    private fun freshClientFor(policy: AddressPolicy?): HttpClient {
        val effective = policy.takeIf { proxy == null }
        return freshClients.computeIfAbsent(effective ?: noPolicy) { createClient(effective, fresh = true) }
    }

    var useLoginForBrowse: Boolean = false

    /**
     * The pool every client but the fresh ones keeps its connections in, one for all of them so
     * that they can be let go of at once: see [forgetIdleConnections]. A connection is kept for
     * one family only, since the family's lookup is part of what it is kept under.
     */
    private val sharedPool = okhttp3.ConnectionPool(5, 5, java.util.concurrent.TimeUnit.SECONDS)

    /**
     * Closes every idle kept connection. A request our own deadline cut was cancelled, not timed
     * out, so OkHttp never learned that its connection was dead; on a network that dropped one
     * connection silently the others idle beside it are no better, and the next client and the
     * quiet retry took them.
     */
    fun forgetIdleConnections() {
        runCatching { sharedPool.evictAll() }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun createClient(policy: AddressPolicy? = null, fresh: Boolean = false) = HttpClient(OkHttp) {
        // The app's timing of the requests (NetHooks), on a test phone only: nothing otherwise.
        engine { config { eventListenerFactory(NetHooks.factory) } }

        expectSuccess = true

        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            })
        }

        install(ContentEncoding) {
            gzip(0.9F)
            deflate(0.8F)
        }

        // There was no timeout at all, so a request that never answered never failed either. A
        // refresh makes nineteen of these, and one of them hanging pinned the whole load: the
        // songs arrived, the spinner kept turning, and because the spinner is also the guard
        // against two loads at once, pulling again did nothing until the app was restarted.
        // Generous rather than snappy, because a slow connection is not a broken one.
        install(HttpTimeout) {
            connectTimeoutMillis = NetworkPatience.connectTimeoutMs(false)
            socketTimeoutMillis = NetworkPatience.socketTimeoutMs(false)
            requestTimeoutMillis = NetworkPatience.requestTimeoutMs(false)
        }

        // A weak connection is not a dead one: a request refused or whose name was not found is asked
        // again, twice, with a growing pause (NetworkPatience), before anything calls YouTube
        // unreachable; never offline, after a wait that ran out, or for the request that starts a song.
        // The longer waits of a weak network are set on each request, in ytClient.
        install(HttpRequestRetry) {
            maxRetries = NetworkPatience.MAX_RETRIES
            retryOnExceptionIf { request, cause ->
                NetworkPatience.shouldRetry(cause, request.url.encodedPath)
            }
            delayMillis { retry -> NetworkPatience.backoffMs(retry) }
        }

        // A connection left idle is not used again after a few seconds. One the network dropped
        // without a word took the next request and never answered, so a song waited the whole
        // timeout and then failed with "unexpected error" (his phone, 20 Oct 2026); a new
        // connection answered at once.
        engine {
            config {
                // A fresh client keeps nothing: each request on a connection of its own.
                if (fresh) connectionPool(okhttp3.ConnectionPool(0, 1, java.util.concurrent.TimeUnit.SECONDS))
                else connectionPool(sharedPool)
                // An HTTP/2 connection that stopped answering is found by OkHttp itself, and failed,
                // rather than handed every request multiplexed onto it.
                if (!fresh) pingInterval(10, java.util.concurrent.TimeUnit.SECONDS)
            }
        }

        if (proxy != null) {
            engine {
                proxy = this@InnerTube.proxy
            }
        } else if (policy != null) {
            engine {
                config(keepToFamily(policy))
            }
        }

        defaultRequest {
            url(YouTubeClient.API_URL_YOUTUBE_MUSIC)
        }
    }.also { client ->
        // How long an answer takes to read and turn into objects, for the app's timing (NetHooks.decoded).
        client.responsePipeline.intercept(HttpResponsePipeline.Receive) {
            val hook = NetHooks.decoded
            if (hook == null) {
                proceed()
                return@intercept
            }
            val start = System.nanoTime()
            proceed()
            runCatching {
                hook(context.request.url.encodedPath, NetHooks.keyOf(context.request), start, System.nanoTime(), Thread.currentThread().name)
            }
        }
    }

    private fun HttpRequestBuilder.ytClient(client: YouTubeClient, setLogin: Boolean = false) {
        if (NetworkPatience.weak) {
            timeout {
                connectTimeoutMillis = NetworkPatience.connectTimeoutMs()
                socketTimeoutMillis = NetworkPatience.socketTimeoutMs()
                requestTimeoutMillis = NetworkPatience.requestTimeoutMs()
            }
        }
        contentType(ContentType.Application.Json)
        headers {
            append("X-Goog-Api-Format-Version", "1")
            append("X-YouTube-Client-Name", client.clientId /* Not a typo. The Client-Name header does contain the client id. */)
            append("X-YouTube-Client-Version", client.clientVersion)
            append("X-Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
            append("Referer", YouTubeClient.REFERER_YOUTUBE_MUSIC)
            if (setLogin && client.loginSupported) {
                cookie?.let { cookie ->
                    append("cookie", cookie)
                    if ("SAPISID" !in cookieMap) return@let
                    val currentTime = System.currentTimeMillis() / 1000
                    val sapisidHash = sha1("$currentTime ${cookieMap["SAPISID"]} ${YouTubeClient.ORIGIN_YOUTUBE_MUSIC}")
                    append("Authorization", "SAPISIDHASH ${currentTime}_${sapisidHash} SAPISID1PHASH ${currentTime}_${sapisidHash} SAPISID3PHASH ${currentTime}_${sapisidHash}")
                }
            }
        }
        userAgent(client.userAgent)
        parameter("prettyPrint", false)
    }

    suspend fun search(
        client: YouTubeClient,
        query: String? = null,
        params: String? = null,
        continuation: String? = null,
        // True asks as a visitor whatever useLoginForBrowse says. See searchRequest.
        anonymous: Boolean = false,
    ) = httpClient.post("search") {
        searchRequest(client, query, params, continuation, anonymous)
    }

    /**
     * What a search sends, apart from where it goes.
     *
     * [anonymous] leaves the account out of it even when the app browses as the account: no
     * cookie, no Authorization, and nobody the request is on behalf of. The visitor's id and the
     * locale stay, as on every request of somebody signed out. It is for the library import,
     * whose hundreds of lookups are not searches the account made.
     *
     * Apart from [search] so that what goes out can be read without a network.
     */
    fun HttpRequestBuilder.searchRequest(
        client: YouTubeClient,
        query: String?,
        params: String?,
        continuation: String?,
        anonymous: Boolean,
    ) {
        val asAccount = useLoginForBrowse && !anonymous
        ytClient(client, setLogin = asAccount)
        setBody(
            SearchBody(
                context = client.toContext(
                    locale,
                    visitorData,
                    if (asAccount) accountId else null
                ),
                query = query,
                params = params
            )
        )
        parameter("continuation", continuation)
        parameter("ctoken", continuation)
    }

    suspend fun player(
        client: YouTubeClient,
        videoId: String,
        playlistId: String?,
        signatureTimestamp: Int?,
        webPlayerPot: String?,
        // Null asks as a visitor YouTube has never seen, and the answer carries a new visitorData.
        visitorData: String? = this.visitorData,
        // Null keeps this.locale.hl. YouTube writes playabilityStatus.reason in whatever hl the
        // request carried, and the app's own hl follows the user's content language, so a refusal
        // came back in French or German with nothing in the app able to recognise it as one. The
        // callers that pass "en" are in YTPlayerUtils: resolveOnce, playerResponseForMetadata and
        // loudnessFor.
        hlOverride: String? = null,
        // Null connects the way every other call does. See AddressPolicy.
        addressPolicy: AddressPolicy? = null,
        // The request as YouTube Music's own page makes it: the Origin and the visitor's id among
        // the headers, and in the body the three fields the page sends and the app never has. For
        // the experiment's web client (YTPlayerUtils.TRIAL_CLIENT). False changes nothing.
        asWebPage: Boolean = false,
        // A second try, on a new connection: see freshClients.
        fresh: Boolean = false,
    ) = (if (fresh) freshClientFor(addressPolicy) else clientFor(addressPolicy)).post("player") {
        ytClient(client, setLogin = true)
        if (asWebPage) {
            headers {
                append("Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
                visitorData?.let { append("X-Goog-Visitor-Id", it) }
            }
        }
        setBody(
            PlayerBody(
                context = client.toContext(locale, visitorData, accountId, hlOverride).let {
                    if (client.isEmbedded) {
                        it.copy(
                            thirdParty = Context.ThirdParty(
                                embedUrl = "https://www.youtube.com/watch?v=${videoId}"
                            )
                        )
                    } else it
                },
                videoId = videoId,
                playlistId = playlistId,
                playbackContext = if (client.useSignatureTimestamp && signatureTimestamp != null) {
                    PlayerBody.PlaybackContext(
                        PlayerBody.PlaybackContext.ContentPlaybackContext(
                            signatureTimestamp,
                            html5Preference = "HTML5_PREF_WANTS".takeIf { asWebPage },
                        ),
                        adPlaybackContext = PlayerBody.PlaybackContext.AdPlaybackContext().takeIf { asWebPage },
                    )
                } else null,
                serviceIntegrityDimensions = if (client.useWebPoTokens && webPlayerPot != null) {
                    PlayerBody.ServiceIntegrityDimensions(webPlayerPot)
                } else null,
                videoCheckOk = true.takeIf { asWebPage },
            )
        )
    }

    suspend fun registerPlayback(
        url: String,
        cpn: String,
        playlistId: String?,
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
    ) = httpClient.get(url) {
        ytClient(client, true)
        parameter("ver", "2")
        parameter("c", client.clientName)
        parameter("cpn", cpn)

        if (playlistId != null) {
            parameter("list", playlistId)
            parameter("referrer", "https://music.youtube.com/playlist?list=$playlistId")
        }
    }

    suspend fun browse(
        client: YouTubeClient,
        browseId: String? = null,
        params: String? = null,
        continuation: String? = null,
        setLogin: Boolean = false,
        // True asks as a visitor whatever setLogin and useLoginForBrowse say. See browseRequest.
        anonymous: Boolean = false,
    ) = httpClient.post("browse") {
        browseRequest(client, browseId, params, continuation, setLogin, anonymous)
    }

    /**
     * What a browse sends, apart from where it goes, as [searchRequest]. [anonymous] leaves the account out of it: no
     * cookie, no Authorization, nobody the request is on behalf of; the visitor's id and the locale stay. For the related
     * songs of a file's match (the app's LocalMatchWork), which are not the account's listening.
     */
    fun HttpRequestBuilder.browseRequest(
        client: YouTubeClient,
        browseId: String?,
        params: String?,
        continuation: String?,
        setLogin: Boolean,
        anonymous: Boolean,
    ) {
        val asAccount = !anonymous && (setLogin || useLoginForBrowse)
        ytClient(client, setLogin = asAccount)
        setBody(
            BrowseBody(
                context = client.toContext(
                    locale,
                    visitorData,
                    if (asAccount) accountId else null
                ),
                browseId = browseId,
                params = params,
                continuation = continuation
            )
        )
    }

    suspend fun next(
        client: YouTubeClient,
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String? = null,
    ) = httpClient.post("next") {
        nextRequest(client, videoId, playlistId, playlistSetVideoId, index, params, continuation)
    }

    /** What a next (a radio, a queue's continuation) sends, apart from where it goes, as [searchRequest]. */
    fun HttpRequestBuilder.nextRequest(
        client: YouTubeClient,
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String? = null,
    ) {
        ytClient(client, setLogin = true)
        setBody(
            NextBody(
                context = client.toContext(locale, visitorData, accountId),
                videoId = videoId,
                playlistId = playlistId,
                playlistSetVideoId = playlistSetVideoId,
                index = index,
                params = params,
                continuation = continuation
            )
        )
    }

    /**
     * A video's Most replayed heat map, and nothing else: the plain YouTube `next` (the WEB
     * client; YouTube Music's own answers carry none), masked down to the one list, about 2 KB on
     * the wire where the whole answer is about 55. A video with no heat map (under about 50,000
     * views) comes back with the path empty. See [heatMapRequest].
     */
    suspend fun heatMap(videoId: String) = httpClient.post("next") { heatMapRequest(videoId) }

    /**
     * What [heatMap] sends, apart from where it goes, so that it can be read without a network:
     * as a visitor, whatever account the app is signed in to (no cookie, no Authorization, nobody
     * it is on behalf of), with the visitor's id and the locale as on every request of somebody
     * signed out.
     */
    fun HttpRequestBuilder.heatMapRequest(videoId: String) {
        ytClient(YouTubeClient.WEB, setLogin = false)
        headers { append("X-Goog-FieldMask", HEAT_MAP_MASK) }
        setBody(
            NextBody(
                context = YouTubeClient.WEB.toContext(locale, visitorData, null),
                videoId = videoId,
                playlistId = null,
                playlistSetVideoId = null,
                index = null,
                params = null,
                continuation = null,
            )
        )
    }

    /**
     * [next] as a visitor, for a radio that [next] could not have: no cookie, no Authorization, no
     * account named, and [visitorData] as the visitor's id (null for a visitor YouTube has never
     * seen, whose answer then carries a new one). Asked only after [next] failed or gave nothing.
     */
    suspend fun nextAsVisitor(
        client: YouTubeClient,
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String?,
        visitorData: String?,
    ) = httpClient.post("next") {
        visitorNextRequest(client, videoId, playlistId, playlistSetVideoId, index, params, continuation, visitorData)
    }

    /** What [nextAsVisitor] sends, apart from where it goes, so that a test can read it. */
    fun HttpRequestBuilder.visitorNextRequest(
        client: YouTubeClient,
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String?,
        visitorData: String?,
    ) {
        ytClient(client, setLogin = false)
        setBody(
            NextBody(
                context = client.toContext(locale, visitorData, null),
                videoId = videoId,
                playlistId = playlistId,
                playlistSetVideoId = playlistSetVideoId,
                index = index,
                params = params,
                continuation = continuation,
            )
        )
    }

    /**
     * YouTube's own watch-next (www.youtube.com, not YouTube Music), as a visitor: for a client of
     * YouTube's (WEB, ANDROID_VR) asked for the mix of a song, whose answer holds the mix as a
     * playlist panel. NewPipe asks a mix so (YoutubeMixPlaylistExtractor). Asked only when YouTube
     * Music gave a radio nothing.
     */
    suspend fun watchNext(
        client: YouTubeClient,
        videoId: String,
        playlistId: String,
        params: String?,
        visitorData: String?,
    ) = httpClient.post(YouTubeClient.API_URL_YOUTUBE + "next") {
        watchNextRequest(client, videoId, playlistId, params, visitorData)
    }

    /**
     * What [watchNext] sends, apart from where it goes. The headers a probe from a refused
     * connection got answers with (experiments/features/radio-fallback/probe): the client's name
     * and version, its user agent and the visitor's id; nothing of YouTube Music's, and no account.
     */
    fun HttpRequestBuilder.watchNextRequest(
        client: YouTubeClient,
        videoId: String,
        playlistId: String,
        params: String?,
        visitorData: String?,
    ) {
        contentType(ContentType.Application.Json)
        headers {
            append("X-Goog-Api-Format-Version", "1")
            append("X-YouTube-Client-Name", client.clientId)
            append("X-YouTube-Client-Version", client.clientVersion)
            visitorData?.let { append("X-Goog-Visitor-Id", it) }
        }
        userAgent(client.userAgent)
        parameter("prettyPrint", false)
        setBody(
            NextBody(
                context = client.toContext(locale, visitorData, null),
                videoId = videoId,
                playlistId = playlistId,
                playlistSetVideoId = null,
                index = null,
                params = params,
                continuation = null,
            )
        )
    }

    suspend fun getSearchSuggestions(
        client: YouTubeClient,
        input: String,
    ) = httpClient.post("music/get_search_suggestions") {
        ytClient(client)
        setBody(
            GetSearchSuggestionsBody(
                context = client.toContext(locale, visitorData, null),
                input = input
            )
        )
    }

    suspend fun getQueue(
        client: YouTubeClient,
        videoIds: List<String>?,
        playlistId: String?,
    ) = httpClient.post("music/get_queue") {
        ytClient(client)
        setBody(
            GetQueueBody(
                context = client.toContext(locale, visitorData, null),
                videoIds = videoIds,
                playlistId = playlistId
            )
        )
    }

    suspend fun getTranscript(
        client: YouTubeClient,
        videoId: String,
    ) = httpClient.post("https://music.youtube.com/youtubei/v1/get_transcript") {
        parameter("key", "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX3")
        headers {
            append("Content-Type", "application/json")
        }
        setBody(
            GetTranscriptBody(
                context = client.toContext(locale, null, null),
                params = "\n${11.toChar()}$videoId".encodeBase64()
            )
        )
    }

    suspend fun getSwJsData() = httpClient.get("https://music.youtube.com/sw.js_data")

    suspend fun accountMenu(client: YouTubeClient) = httpClient.post("account/account_menu") {
        ytClient(client, setLogin = true)
        setBody(AccountMenuBody(client.toContext(locale, visitorData, accountId)))
    }

    /**
     * The channels the sign-in can act as, the account's own and its Brand Accounts' (YouTube.accountChannels): YouTube's
     * own channel switcher, asked on www.youtube.com as YouTube's site asks it and as InnerTubeX does
     * (innertubex/, InnerTube.accountsList). See [accountsListRequest].
     */
    suspend fun accountsList() = httpClient.post { accountsListRequest() }

    /**
     * What [accountsList] sends, where it goes included, so that a test can read it: the account's cookie, with its
     * SAPISIDHASH made for www.youtube.com, the site it goes to. Nobody is named as the one it is on behalf of, so the
     * list is every channel whichever one the app uses now (InnerTubeX's changelog, 0.1.x: with the active account named,
     * not every account could be listed).
     */
    fun HttpRequestBuilder.accountsListRequest() {
        val client = YouTubeClient.WEB_SIGNED_IN
        if (NetworkPatience.weak) {
            timeout {
                connectTimeoutMillis = NetworkPatience.connectTimeoutMs()
                socketTimeoutMillis = NetworkPatience.socketTimeoutMs()
                requestTimeoutMillis = NetworkPatience.requestTimeoutMs()
            }
        }
        url(YouTubeClient.API_URL_YOUTUBE + "account/accounts_list")
        contentType(ContentType.Application.Json)
        headers {
            append("X-Goog-Api-Format-Version", "1")
            append("X-YouTube-Client-Name", client.clientId)
            append("X-YouTube-Client-Version", client.clientVersion)
            append("Origin", YouTubeClient.ORIGIN_YOUTUBE)
            append("X-Origin", YouTubeClient.ORIGIN_YOUTUBE)
            append("Referer", YouTubeClient.REFERER_YOUTUBE)
            // The first Google account of the sign-in, the one every other request goes out as.
            append("X-Goog-AuthUser", "0")
            visitorData?.let { append("X-Goog-Visitor-Id", it) }
            cookie?.let { cookie ->
                append("cookie", cookie)
                signedInAuthorization(YouTubeClient.ORIGIN_YOUTUBE)?.let { append("Authorization", it) }
            }
        }
        userAgent(client.userAgent)
        parameter("prettyPrint", false)
        setBody(AccountsListBody(context = client.toContext(locale, visitorData, null)))
    }

    /**
     * The Authorization a signed-in request to [origin] carries, as [ytClient] makes it for YouTube Music: the hash of
     * the SAPISID cookie, the time and the site. Null with no sign-in in the cookie.
     */
    private fun signedInAuthorization(origin: String): String? {
        val sapisid = cookieMap["SAPISID"] ?: return null
        val currentTime = System.currentTimeMillis() / 1000
        val sapisidHash = sha1("$currentTime $sapisid $origin")
        return "SAPISIDHASH ${currentTime}_${sapisidHash} SAPISID1PHASH ${currentTime}_${sapisidHash} SAPISID3PHASH ${currentTime}_${sapisidHash}"
    }

    suspend fun likeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = httpClient.post("like/like") {
        ytClient(client, setLogin = true)
        setBody(
            LikeBody(
                context = client.toContext(locale, visitorData, accountId),
                target = LikeBody.Target.VideoTarget(videoId)
            )
        )
    }

    suspend fun unlikeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = httpClient.post("like/removelike") {
        ytClient(client, setLogin = true)
        setBody(
            LikeBody(
                context = client.toContext(locale, visitorData, accountId),
                target = LikeBody.Target.VideoTarget(videoId)
            )
        )
    }

    /**
     * YouTube Music's thumbs down. It takes the place of a like the song had, as the button does on
     * YouTube Music, and [unlikeVideo] (removelike) takes either away.
     */
    suspend fun dislikeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = httpClient.post("like/dislike") {
        ytClient(client, setLogin = true)
        setBody(
            LikeBody(
                context = client.toContext(locale, visitorData, accountId),
                target = LikeBody.Target.VideoTarget(videoId)
            )
        )
    }

    suspend fun subscribeChannel(
        client: YouTubeClient,
        channelId: String,
    ) = httpClient.post("subscription/subscribe") {
        ytClient(client, setLogin = true)
        setBody(
            SubscribeBody(
                context = client.toContext(locale, visitorData, accountId),
                channelIds = listOf(channelId)
            )
        )
    }

    suspend fun unsubscribeChannel(
        client: YouTubeClient,
        channelId: String,
    ) = httpClient.post("subscription/unsubscribe") {
        ytClient(client, setLogin = true)
        setBody(
            SubscribeBody(
                context = client.toContext(locale, visitorData, accountId),
                channelIds = listOf(channelId)
            )
        )
    }

    suspend fun likePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = httpClient.post("like/like") {
        ytClient(client, setLogin = true)
        setBody(
            LikeBody(
                context = client.toContext(locale, visitorData, accountId),
                target = LikeBody.Target.PlaylistTarget(playlistId)
            )
        )
    }

    suspend fun unlikePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = httpClient.post("like/removelike") {
        ytClient(client, setLogin = true)
        setBody(
            LikeBody(
                context = client.toContext(locale, visitorData, accountId),
                target = LikeBody.Target.PlaylistTarget(playlistId)
            )
        )
    }

    suspend fun addToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
    ) = httpClient.post("browse/edit_playlist") {
        ytClient(client, setLogin = true)
        setBody(
            EditPlaylistBody(
                context = client.toContext(locale, visitorData, accountId),
                playlistId = playlistId.removePrefix("VL"),
                actions = listOf(
                    Action.AddVideoAction(addedVideoId = videoId)
                )
            )
        )
    }

    suspend fun addPlaylistToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        addPlaylistId: String,
    ) = httpClient.post("browse/edit_playlist") {
        ytClient(client, setLogin = true)
        setBody(
            EditPlaylistBody(
                context = client.toContext(locale, visitorData, accountId),
                playlistId = playlistId.removePrefix("VL"),
                actions = listOf(
                    Action.AddPlaylistAction(addedFullListId = addPlaylistId)
                )
            )
        )
    }

    suspend fun removeFromPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
        setVideoId: String,
    ) = httpClient.post("browse/edit_playlist") {
        ytClient(client, setLogin = true)
        setBody(
            EditPlaylistBody(
                context = client.toContext(locale, visitorData, accountId),
                playlistId = playlistId.removePrefix("VL"),
                actions = listOf(
                    Action.RemoveVideoAction(
                        removedVideoId = videoId,
                        setVideoId = setVideoId,
                    )
                )
            )
        )
    }

    suspend fun moveSongPlaylist(
        client: YouTubeClient,
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String,
    ) = httpClient.post("browse/edit_playlist") {
        ytClient(client, setLogin = true)
        setBody(
            EditPlaylistBody(
                context = client.toContext(locale, visitorData, accountId),
                playlistId = playlistId,
                actions = listOf(
                    Action.MoveVideoAction(
                        movedSetVideoIdSuccessor = successorSetVideoId,
                        setVideoId = setVideoId,
                    )
                )

            )
        )
    }

    suspend fun createPlaylist(
        client: YouTubeClient,
        title: String,
    ) = httpClient.post("playlist/create") {
        ytClient(client, true)
        setBody(
            CreatePlaylistBody(
                context = client.toContext(locale, visitorData, accountId),
                title = title
            )
        )
    }

    suspend fun renamePlaylist(
        client: YouTubeClient,
        playlistId: String,
        name: String,
    ) = httpClient.post("browse/edit_playlist") {
        ytClient(client, setLogin = true)
        setBody(
            EditPlaylistBody(
                context = client.toContext(locale, visitorData, accountId),
                playlistId = playlistId,
                actions = listOf(
                    Action.RenamePlaylistAction(
                        playlistName = name
                    )
                )
            )
        )
    }

    suspend fun deletePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = httpClient.post("playlist/delete") {
        ytClient(client, setLogin = true)
        setBody(
            PlaylistDeleteBody(
                context = client.toContext(locale, visitorData, accountId),
                playlistId = playlistId
            )
        )
    }

    companion object {
        /**
         * The one path [heatMap] asks for, as the X-Goog-FieldMask header: the list of markers under
         * frameworkUpdates.entityBatchUpdate.mutations[].payload.macroMarkersListEntity, whose
         * markerType is MARKER_TYPE_HEATMAP (100 markers of startMillis, durationMillis and
         * intensityScoreNormalized). Read the markers, not the "Most replayed" label beside them.
         */
        const val HEAT_MAP_MASK = "frameworkUpdates.entityBatchUpdate.mutations.payload.macroMarkersListEntity.markersList"
    }
}

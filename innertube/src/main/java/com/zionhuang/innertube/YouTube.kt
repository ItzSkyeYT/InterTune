package com.zionhuang.innertube

import com.zionhuang.innertube.models.AccountInfo
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.BrowseEndpoint
import com.zionhuang.innertube.models.GridRenderer
import com.zionhuang.innertube.models.MusicCarouselShelfRenderer
import com.zionhuang.innertube.models.MusicShelfRenderer
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.PlaylistPanelRenderer
import com.zionhuang.innertube.models.SearchSuggestions
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.Tabs
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.models.YouTubeClient
import com.zionhuang.innertube.models.YouTubeClient.Companion.ANDROID_VR_NO_AUTH
import com.zionhuang.innertube.models.YouTubeClient.Companion.WEB
import com.zionhuang.innertube.models.YouTubeClient.Companion.WEB_REMIX
import com.zionhuang.innertube.models.YouTubeLocale
import com.zionhuang.innertube.models.getContinuation
import com.zionhuang.innertube.models.getItems
import com.zionhuang.innertube.models.response.AccountMenuResponse
import com.zionhuang.innertube.models.response.BrowseResponse
import com.zionhuang.innertube.models.response.CreatePlaylistResponse
import com.zionhuang.innertube.models.response.GetQueueResponse
import com.zionhuang.innertube.models.response.GetSearchSuggestionsResponse
import com.zionhuang.innertube.models.response.GetTranscriptResponse
import com.zionhuang.innertube.models.response.NextResponse
import com.zionhuang.innertube.models.response.PlayerResponse
import com.zionhuang.innertube.models.response.SearchResponse
import com.zionhuang.innertube.pages.AlbumPage
import com.zionhuang.innertube.pages.ArtistItemsContinuationPage
import com.zionhuang.innertube.pages.ArtistItemsPage
import com.zionhuang.innertube.pages.ArtistPage
import com.zionhuang.innertube.pages.BrowseResult
import com.zionhuang.innertube.pages.ExplorePage
import com.zionhuang.innertube.pages.HistoryPage
import com.zionhuang.innertube.pages.HomePage
import com.zionhuang.innertube.pages.LibraryContinuationPage
import com.zionhuang.innertube.pages.LibraryPage
import com.zionhuang.innertube.pages.MoodAndGenres
import com.zionhuang.innertube.pages.NewReleaseAlbumPage
import com.zionhuang.innertube.pages.NextPage
import com.zionhuang.innertube.pages.NextResult
import com.zionhuang.innertube.pages.PageHelper
import com.zionhuang.innertube.pages.PlaylistContinuationPage
import com.zionhuang.innertube.pages.PlaylistPage
import com.zionhuang.innertube.pages.RelatedPage
import com.zionhuang.innertube.pages.SearchPage
import com.zionhuang.innertube.pages.SearchResult
import com.zionhuang.innertube.pages.SearchSuggestionPage
import com.zionhuang.innertube.pages.SearchSummary
import com.zionhuang.innertube.pages.SearchSummaryPage
import com.zionhuang.innertube.pages.WatchPlaylistPage
import com.zionhuang.innertube.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.Proxy
import kotlin.random.Random

/**
 * Parse useful data with [InnerTube] sending requests.
 * Modified from [ViMusic](https://github.com/vfsfitvnm/ViMusic)
 */
object YouTube {
    private val innerTube = InnerTube()

    var locale: YouTubeLocale
        get() = innerTube.locale
        set(value) {
            innerTube.locale = value
        }
    var visitorData: String?
        get() = innerTube.visitorData
        set(value) {
            innerTube.visitorData = value
        }
    var dataSyncId: String?
        get() = innerTube.dataSyncId
        set(value) {
            innerTube.dataSyncId = value
        }
    var cookie: String?
        get() = innerTube.cookie
        set(value) {
            innerTube.cookie = value
        }
    var proxy: Proxy?
        get() = innerTube.proxy
        set(value) {
            innerTube.proxy = value
        }
    var useLoginForBrowse: Boolean
        get() = innerTube.useLoginForBrowse
        set(value) {
            innerTube.useLoginForBrowse = value
        }

    /**
     * Where NewPipe's client keeps what YouTube lets it keep, YouTube's player script above all:
     * a folder in the app's cache. Read once, when NewPipe is first used, so it is set before the
     * first song. Null keeps nothing.
     */
    @Volatile
    var newPipeCacheDir: File? = null

    /**
     * Asked before every request that changes the signed-in account: likes, saved albums and
     * playlists, subscriptions, and playlist creation and edits. The app points it at its own rule
     * (signed in, and sync set to read and write), so "Read only" holds even at a call site that
     * forgot to check. Left alone, nothing is refused.
     */
    @Volatile
    var accountWritesAllowed: () -> Boolean = { true }

    class AccountWriteRefused : IllegalStateException("Not signed in, or sync is read only")

    private fun requireAccountWrites() {
        if (!accountWritesAllowed()) throw AccountWriteRefused()
    }

    /**
     * The Most replayed heat map of [videoId], as YouTube's answer in JSON for the caller to read:
     * one masked WEB `next`, asked as a visitor (InnerTube.heatMap).
     */
    suspend fun heatMap(videoId: String): Result<String> = runCatchingCancellable {
        innerTube.heatMap(videoId).bodyAsText()
    }

    suspend fun searchSuggestions(query: String): Result<SearchSuggestions> = runCatching {
        val response = innerTube.getSearchSuggestions(WEB_REMIX, query).body<GetSearchSuggestionsResponse>()
        SearchSuggestions(
            queries = response.contents?.getOrNull(0)?.searchSuggestionsSectionRenderer?.contents?.mapNotNull { content ->
                content.searchSuggestionRenderer?.suggestion?.runs?.joinToString(separator = "") { it.text }
            }.orEmpty(),
            recommendedItems = response.contents?.getOrNull(1)?.searchSuggestionsSectionRenderer?.contents?.mapNotNull {
                it.musicResponsiveListItemRenderer?.let { renderer ->
                    SearchSuggestionPage.fromMusicResponsiveListItemRenderer(renderer)
                }
            }.orEmpty()
        )
    }

    suspend fun searchSummary(query: String): Result<SearchSummaryPage> = runCatching {
        searchSummaryOf(innerTube.search(WEB_REMIX, query).body<SearchResponse>())
    }

    /** A kept answer of [searchSummary]'s read back as it reads it, for a test to parse YouTube's real answer offline. */
    fun decodeSearchSummary(text: String): SearchSummaryPage =
        searchSummaryOf(answerJson.decodeFromString<SearchResponse>(text))

    private fun searchSummaryOf(response: SearchResponse): SearchSummaryPage {
        val sections = response.contents?.tabbedSearchResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents.orEmpty()

        val summaries = mutableListOf<SearchSummary>()
        for (content in sections) {
            when {
                content.musicCardShelfRenderer != null -> {
                    val top = SearchSummaryPage.fromMusicCardShelfRenderer(content.musicCardShelfRenderer)
                    // An artist's card lists their songs without naming them again.
                    val cardArtist = (top as? ArtistItem)?.let { Artist(name = it.title, id = it.id) }
                    val items = listOfNotNull(top)
                        .plus(
                            content.musicCardShelfRenderer.contents
                                ?.mapNotNull { it.musicResponsiveListItemRenderer }
                                ?.mapNotNull { SearchSummaryPage.fromMusicResponsiveListItemRenderer(it, cardArtist) }
                                .orEmpty()
                        )
                        .distinctBy { it.id }
                    if (items.isNotEmpty()) {
                        summaries += SearchSummary(
                            title = content.musicCardShelfRenderer.header?.musicCardShelfHeaderBasicRenderer?.title?.runs?.firstOrNull()?.text ?: "",
                            items = items
                        )
                    }
                }

                content.musicShelfRenderer != null -> {
                    val items = content.musicShelfRenderer.contents?.getItems()
                        ?.mapNotNull { SearchSummaryPage.fromMusicResponsiveListItemRenderer(it) }
                        ?.distinctBy { it.id }
                        .orEmpty()
                    if (items.isNotEmpty()) {
                        summaries += SearchSummary(
                            title = content.musicShelfRenderer.title?.runs?.firstOrNull()?.text ?: "",
                            items = items
                        )
                    }
                }

                // Newer responses wrap individual results in itemSectionRenderer instead of
                // titled shelves; group those items by type into separate summary sections.
                content.itemSectionRenderer != null -> {
                    val items = content.itemSectionRenderer.contents?.getItems()
                        ?.mapNotNull { SearchSummaryPage.fromMusicResponsiveListItemRenderer(it) }
                        .orEmpty()
                    summaries += groupSearchItemsByType(items)
                }
            }
        }

        // Merge sections that share the same title (e.g. items split across many itemSectionRenderers).
        val merged = summaries
            .filter { it.items.isNotEmpty() }
            .groupBy { it.title }
            .map { (title, group) -> SearchSummary(title = title, items = group.flatMap { it.items }.distinctBy { it.id }) }

        return SearchSummaryPage(summaries = merged)
    }

    /**
     * The kind each row of the flat answer is, as YouTube labels it ("Song •", "Video •", "Episode •"): a music video
     * or an upload is a video and a podcast episode an episode, not a song. All of them were "Songs", so the section
     * under that title held the uploads and episodes too ("sharp dressed man", 8 Dec 2026: three uploads right under
     * the 2008 Remaster), and SongsFirst found no section of songs to put first.
     */
    private fun groupSearchItemsByType(items: List<YTItem>): List<SearchSummary> =
        items.groupBy { item ->
            when (item) {
                is SongItem -> when {
                    item.isVideoSong -> SearchSummary.VIDEOS
                    item.musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE -> SearchSummary.EPISODES
                    else -> SearchSummary.SONGS
                }
                is AlbumItem -> "Albums"
                is ArtistItem -> "Artists"
                is PlaylistItem -> "Playlists"
                else -> "Other"
            }
        }.map { (title, group) -> SearchSummary(title = title, items = group) }

    /**
     * [anonymous] makes the search as a visitor even when the app browses as the account
     * ([useLoginForBrowse]): the library import asks that way, see InnerTube.searchRequest.
     */
    suspend fun search(query: String, filter: SearchFilter, anonymous: Boolean = false): Result<SearchResult> = runCatching {
        val response = innerTube.search(WEB_REMIX, query, filter.value, anonymous = anonymous).body<SearchResponse>()
        val sections = response.contents?.tabbedSearchResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents.orEmpty()

        // The last section that actually carries results, rather than whichever section happens
        // to come last. lastOrNull() was chosen to step over a leading "did you mean" section and
        // it does that, but it also bets that nothing is ever appended after the results, and the
        // bet loses in silence: every link in the chain was a safe call ending in orEmpty(), so a
        // miss is an empty list inside a *successful* Result, which is indistinguishable from
        // YouTube not having the song. That bet has already been lost once here, when a Comments
        // tab appeared and every related lookup went quiet (606937534), and c2abf3324 taught
        // searchSummary that results now sometimes arrive wrapped in an itemSectionRenderer
        // rather than a titled shelf. This function is twenty lines below it and was never told.
        val shelf = sections.lastOrNull { it.musicShelfRenderer != null }?.musicShelfRenderer
        val rows = shelf?.contents
            ?: sections.lastOrNull { it.itemSectionRenderer != null }?.itemSectionRenderer?.contents

        SearchResult(
            items = rows?.getItems()?.mapNotNull {
                SearchPage.toYTItem(it)
            }.orEmpty(),
            continuation = shelf?.continuations?.getContinuation()
        )
    }

    suspend fun searchContinuation(continuation: String): Result<SearchResult> = runCatching {
        val response = innerTube.search(WEB_REMIX, continuation = continuation).body<SearchResponse>()
        SearchResult(
            items = response.continuationContents?.musicShelfContinuation?.contents
                ?.mapNotNull {
                    SearchPage.toYTItem(it.musicResponsiveListItemRenderer)
                }!!,
            continuation = response.continuationContents.musicShelfContinuation.continuations?.getContinuation()
        )
    }

    suspend fun album(browseId: String, withSongs: Boolean = true): Result<AlbumPage> = runCatching {
        val response = innerTube.browse(WEB_REMIX, browseId).body<BrowseResponse>()
        val playlistId = response.microformat?.microformatDataRenderer?.urlCanonical?.substringAfterLast('=')!!
        // A playlist page with nothing on it no longer fails the album (see albumPage). Any other
        // failure still does, as before: a request that did not get through says nothing about
        // the album, and its own page would give the music videos in place of the songs.
        val listed = if (withSongs) {
            albumSongs(playlistId).getOrElse { if (it is EmptyPlaylistPage) null else throw it }
        } else null
        albumPage(browseId, response, listed, withSongs)
    }

    /**
     * An album page from its browse response, with [listedSongs], the songs its playlist page
     * listed (null when that page had no list at all).
     *
     * The playlist page (VL + the album's OLAK5uy_ id) is where the songs have always come from,
     * and some albums' playlist pages are empty: no contents, just a microformat saying noindex.
     * The same playlist on youtube.com says why: none of the album's audio tracks is available.
     * On 30 Sep that was so for one of the two "Five More Hours" albums, MPREb_dDFLAnEcWVu ("1
     * unavailable video is hidden"), and one of the two YOASOBI THE BOOK 2 albums,
     * MPREb_oNAdr9eUOfS ("8 unavailable videos are hidden"), in English and French alike, whatever
     * the client version, and for none of 30 albums found by searching. albumSongs then failed on
     * a !!, and this with it, so the album page never opened and Stats, the library and the menus
     * never filled those albums in.
     *
     * The album's own page still lists its songs, in the shelf under its header, so they are read
     * from there instead. That shelf gives a song's music video wherever it has one, even when the
     * audio track is there (the other "Five More Hours" lists Syo-kNPln-Q on its playlist page and
     * the video j3CaHeakZF4 on its own), which is why it is only the fallback; for these albums the
     * video is all there is to play. Its rows often name no artist and have no cover of their own,
     * so they take the album's. Where neither page gives a song the album still comes back, with
     * none, rather than failing.
     */
    internal fun albumPage(
        browseId: String,
        response: BrowseResponse,
        listedSongs: List<SongItem>?,
        withSongs: Boolean = true,
    ): AlbumPage {
        val playlistId = response.microformat?.microformatDataRenderer?.urlCanonical?.substringAfterLast('=')!!
        val album = AlbumItem(
            browseId = browseId,
            playlistId = playlistId,
            title = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer?.title?.runs?.firstOrNull()?.text!!,
            artists = PageHelper.artistsIn(response.contents.twoColumnBrowseResultsRenderer.tabs.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer?.straplineTextOne?.runs)!!,
            year = response.contents.twoColumnBrowseResultsRenderer.tabs.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer?.subtitle?.runs?.lastOrNull()?.text?.toIntOrNull(),
            thumbnail = response.contents.twoColumnBrowseResultsRenderer.tabs.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer?.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull()?.url!!,
        )
        return AlbumPage(
            album = album,
            songs = when {
                !withSongs -> emptyList()
                !listedSongs.isNullOrEmpty() -> listedSongs
                else -> AlbumPage.getSongs(response, album)
            },
            shelf = response.contents.twoColumnBrowseResultsRenderer.secondaryContents?.sectionListRenderer?.contents?.getOrNull(1)
                ?.musicCarouselShelfRenderer?.let(AlbumPage::getShelf),
        )
    }

    /** A playlist page that answered with no list of songs at all. See albumPage. */
    private class EmptyPlaylistPage(playlistId: String) :
        IllegalStateException("VL$playlistId has no musicPlaylistShelfRenderer")

    /**
     * The songs an album's playlist page lists. Fails when the page has no list at all, as it
     * does when none of the album's songs is available (see albumPage), with EmptyPlaylistPage;
     * that was a bare NullPointerException from a !! here. Album radio and an OLAK5uy_ link still
     * fail on such an album, as they did.
     */
    suspend fun albumSongs(playlistId: String): Result<List<SongItem>> = runCatching {
        var response = innerTube.browse(WEB_REMIX, "VL$playlistId").body<BrowseResponse>()
        val shelf = AlbumPage.playlistShelf(response) ?: throw EmptyPlaylistPage(playlistId)
        val songs = shelf.contents.getItems()
            .mapNotNull {
                AlbumPage.getSong(it)
            }
            .toMutableList()
        var continuation = shelf.contents.getContinuation()
        while (continuation != null) {
            response = innerTube.browse(
                client = WEB_REMIX,
                continuation = continuation,
            ).body<BrowseResponse>()
            val continuationItems = response.onResponseReceivedActions?.firstOrNull()
                ?.appendContinuationItemsAction?.continuationItems
            if (continuationItems != null) {
                songs += continuationItems.getItems().mapNotNull { AlbumPage.getSong(it) }
            }
            continuation = response.continuationContents?.musicPlaylistShelfContinuation?.continuations?.getContinuation()
        }
        songs
    }

    suspend fun artist(browseId: String): Result<ArtistPage> = runCatching {
        artistPage(browseId, innerTube.browse(WEB_REMIX, browseId).body<BrowseResponse>())
    }

    /**
     * An artist's page from its browse response, apart from the request so that saved responses
     * can be read offline (ArtistAboutTest).
     */
    fun artistPage(browseId: String, response: BrowseResponse): ArtistPage {
        val header = response.header?.musicImmersiveHeaderRenderer
        val sectionContents = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents
        // The same text is in the head and in the About shelf at the foot of the page. A page
        // with another kind of head has it only in the shelf.
        val descriptionRuns = header?.description?.runs
            ?: sectionContents?.firstNotNullOfOrNull { it.musicDescriptionShelfRenderer }?.description?.runs
        return ArtistPage(
            artist = ArtistItem(
                id = browseId,
                title = response.header?.musicImmersiveHeaderRenderer?.title?.runs?.firstOrNull()?.text
                    ?: response.header?.musicVisualHeaderRenderer?.title?.runs?.firstOrNull()?.text
                    ?: response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text!!,
                thumbnail = response.header?.musicImmersiveHeaderRenderer?.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl()
                    ?: response.header?.musicVisualHeaderRenderer?.foregroundThumbnail?.musicThumbnailRenderer?.getThumbnailUrl()
                    ?: response.header?.musicDetailHeaderRenderer?.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl(),
                channelId = response.header?.musicImmersiveHeaderRenderer?.subscriptionButton?.subscribeButtonRenderer?.channelId,
                playEndpoint = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                    ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicShelfRenderer
                    ?.contents?.firstOrNull()?.musicResponsiveListItemRenderer?.overlay?.musicItemThumbnailOverlayRenderer
                    ?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint,
                shuffleEndpoint = response.header?.musicImmersiveHeaderRenderer?.playButton?.buttonRenderer?.navigationEndpoint?.watchEndpoint
                    ?: response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer
                        ?.contents?.firstOrNull()?.musicShelfRenderer?.contents?.firstOrNull()?.musicResponsiveListItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint,
                radioEndpoint = response.header?.musicImmersiveHeaderRenderer?.startRadioButton?.buttonRenderer?.navigationEndpoint?.watchEndpoint
            ),
            sections = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents
                ?.mapNotNull(ArtistPage::fromSectionListRendererContent)!!,
            descriptionParts = ArtistPage.descriptionParts(descriptionRuns),
            subscriberCount = header?.subscriptionButton?.subscribeButtonRenderer?.subscriberCountText
                ?.runs?.joinToString("") { it.text }?.trim()?.ifEmpty { null },
            monthlyListeners = header?.monthlyListenerCount?.runs?.joinToString("") { it.text }?.trim()?.ifEmpty { null },
        )
    }

    suspend fun artistItems(endpoint: BrowseEndpoint): Result<ArtistItemsPage> = runCatching {
        val response = innerTube.browse(WEB_REMIX, endpoint.browseId, endpoint.params).body<BrowseResponse>()
        val gridRenderer = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.gridRenderer
        if (gridRenderer != null) {
            ArtistItemsPage(
                title = gridRenderer.header?.gridHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                items = gridRenderer.items.mapNotNull {
                    it.musicTwoRowItemRenderer?.let { renderer ->
                        ArtistItemsPage.fromMusicTwoRowItemRenderer(renderer)
                    }
                },
                continuation = gridRenderer.continuations?.getContinuation()
            )
        } else {
            // A page with no header still lists its songs, and a page that has neither a grid nor a shelf
            // says so: both used to end in a bare NullPointerException, shown as "Unknown error" (#119, an
            // artist's videos, three such lines in the report and nothing to tell them apart).
            val shelf = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
                ?.musicPlaylistShelfRenderer
                ?: throw IllegalStateException("artist items: the page has neither a grid nor a playlist shelf")
            ArtistItemsPage(
                title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                items = shelf.contents.getItems().mapNotNull {
                        ArtistItemsPage.fromMusicResponsiveListItemRenderer(it)
                    },
                continuation = shelf.contents.getContinuation()
            )
        }
    }

    suspend fun artistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage> = runCatching {
        val response = innerTube.browse(WEB_REMIX, continuation = continuation).body<BrowseResponse>()

        when {
            response.continuationContents?.gridContinuation != null -> {
                val gridContinuation = response.continuationContents.gridContinuation
                ArtistItemsContinuationPage(
                    items = gridContinuation.items.mapNotNull {
                        it.musicTwoRowItemRenderer?.let { renderer ->
                            ArtistItemsPage.fromMusicTwoRowItemRenderer(renderer)
                        }
                    },
                    continuation = gridContinuation.continuations?.getContinuation()
                )
            }

            response.continuationContents?.musicPlaylistShelfContinuation != null -> {
                val musicPlaylistShelfContinuation = response.continuationContents.musicPlaylistShelfContinuation
                ArtistItemsContinuationPage(
                    items = musicPlaylistShelfContinuation.contents.getItems().mapNotNull {
                        ArtistItemsPage.fromMusicResponsiveListItemRenderer(it)
                    },
                    continuation = musicPlaylistShelfContinuation.continuations?.getContinuation()
                )
            }

            else -> {
                val continuationItems = response.onResponseReceivedActions?.firstOrNull()
                    ?.appendContinuationItemsAction?.continuationItems
                ArtistItemsContinuationPage(
                    items = continuationItems?.getItems()?.mapNotNull {
                        ArtistItemsPage.fromMusicResponsiveListItemRenderer(it)
                    }!!,
                    continuation = continuationItems.getContinuation()
                )
            }
        }
    }

    suspend fun playlist(playlistId: String): Result<PlaylistPage> = runCatching {
        val response = innerTube.browse(
            client = WEB_REMIX,
            browseId = "VL$playlistId",
            setLogin = true
        ).body<BrowseResponse>()

        playlistPageOf(playlistId, response)
    }

    /** A kept answer of [playlist]'s read back as it reads it, for a test to parse YouTube's real answer offline. */
    fun decodePlaylistPage(playlistId: String, text: String): PlaylistPage =
        playlistPageOf(playlistId, answerJson.decodeFromString<BrowseResponse>(text))

    private fun playlistPageOf(playlistId: String, response: BrowseResponse): PlaylistPage {
        val base = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
        val header = base?.musicResponsiveHeaderRenderer ?: base?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicResponsiveHeaderRenderer

        val editable = base?.musicEditablePlaylistDetailHeaderRenderer != null

        // Wherever the header's buttons put them, and in its newer form through frameworkUpdates (headerEndpoints).
        val endpoints = PlaylistPage.headerEndpoints(header?.buttons, response.frameworkUpdates)

        return PlaylistPage(
            playlist = PlaylistItem(
                id = playlistId,
                title = header?.title?.runs?.firstOrNull()?.text ?: "",
                author = header?.straplineTextOne?.runs?.firstOrNull()?.let {
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId
                    )
                },
                songCountText = PageHelper.songCountIn(header?.secondSubtitle?.runs),
                thumbnail = response.background?.musicThumbnailRenderer?.getThumbnailUrl(),
                playEndpoint = endpoints.play,
                shuffleEndpoint = endpoints.shuffle,
                radioEndpoint = endpoints.radio,
                isEditable = editable
            ),
            songs = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
                ?.contents?.firstOrNull()?.musicPlaylistShelfRenderer?.contents?.getItems()?.mapNotNull {
                    PlaylistPage.fromMusicResponsiveListItemRenderer(it)
                } ?: emptyList(),
            songsContinuation = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
                ?.contents?.firstOrNull()?.musicPlaylistShelfRenderer?.contents?.getContinuation(),
            continuation = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
                ?.continuations?.getContinuation()
        )
    }

    suspend fun playlistContinuation(continuation: String) = runCatching {
        val response = innerTube.browse(
            client = WEB_REMIX,
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        val musicPlaylistShelfContinuation = response.continuationContents?.musicPlaylistShelfContinuation
        if (musicPlaylistShelfContinuation != null) {
            PlaylistContinuationPage(
                songs = musicPlaylistShelfContinuation.contents.getItems().mapNotNull {
                    PlaylistPage.fromMusicResponsiveListItemRenderer(it)
                },
                continuation = musicPlaylistShelfContinuation.continuations?.getContinuation()
            )
        } else {
            val continuationItems = response.onResponseReceivedActions?.firstOrNull()
                ?.appendContinuationItemsAction?.continuationItems
            PlaylistContinuationPage(
                songs = continuationItems?.getItems()?.mapNotNull {
                        PlaylistPage.fromMusicResponsiveListItemRenderer(it)
                    } ?: emptyList(),
                continuation = continuationItems?.getContinuation()
            )
        }
    }

    suspend fun home(continuation: String? = null, params: String? = null): Result<HomePage> = runCatching {
        if (continuation != null) {
            return@runCatching homeContinuation(continuation).getOrThrow()
        }

        val response = innerTube.browse(WEB_REMIX, browseId = "FEmusic_home", params = params).body<BrowseResponse>()
        val continuation = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.continuations?.getContinuation()
        val sectionListRender = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
            val sections = sectionListRender?.contents!!
            .mapNotNull { it.musicCarouselShelfRenderer }
            .mapNotNull {
                HomePage.Section.fromMusicCarouselShelfRenderer(it)
            }.toMutableList()
        val chips = sectionListRender?.header?.chipCloudRenderer?.chips?.mapNotNull { HomePage.Chip.fromChipCloudChipRenderer(it) }
        HomePage(chips, sections, continuation)
    }

    private suspend fun homeContinuation(continuation: String): Result<HomePage> = runCatching {
        val response =
            innerTube.browse(WEB_REMIX, continuation = continuation).body<BrowseResponse>()
        val continuation =
            response.continuationContents?.sectionListContinuation?.continuations?.getContinuation()
        HomePage(
            null,
            response.continuationContents?.sectionListContinuation?.contents
            ?.mapNotNull { it.musicCarouselShelfRenderer }
            ?.mapNotNull {
                HomePage.Section.fromMusicCarouselShelfRenderer(it)
            }.orEmpty(), continuation
        )
    }

    suspend fun explore(): Result<ExplorePage> = runCatching {
        val response = innerTube.browse(WEB_REMIX, browseId = "FEmusic_explore").body<BrowseResponse>()
        ExplorePage(
            newReleaseAlbums = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.find {
                it.musicCarouselShelfRenderer?.header?.musicCarouselShelfBasicHeaderRenderer?.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.browseId == "FEmusic_new_releases_albums"
            }?.musicCarouselShelfRenderer?.contents
                ?.mapNotNull { it.musicTwoRowItemRenderer }
                ?.mapNotNull(NewReleaseAlbumPage::fromMusicTwoRowItemRenderer).orEmpty(),
            moodAndGenres = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.find {
                it.musicCarouselShelfRenderer?.header?.musicCarouselShelfBasicHeaderRenderer?.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.browseId == "FEmusic_moods_and_genres"
            }?.musicCarouselShelfRenderer?.contents
                ?.mapNotNull { it.musicNavigationButtonRenderer }
                ?.mapNotNull(MoodAndGenres.Companion::fromMusicNavigationButtonRenderer)
                .orEmpty()
        )
    }

    suspend fun newReleaseAlbums(): Result<List<AlbumItem>> = runCatching {
        val response = innerTube.browse(WEB_REMIX, browseId = "FEmusic_new_releases_albums").body<BrowseResponse>()
        response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.gridRenderer?.items
            ?.mapNotNull { it.musicTwoRowItemRenderer }
            ?.mapNotNull(NewReleaseAlbumPage::fromMusicTwoRowItemRenderer)
            .orEmpty()
    }

    suspend fun moodAndGenres(): Result<List<MoodAndGenres>> = runCatching {
        val response = innerTube.browse(WEB_REMIX, browseId = "FEmusic_moods_and_genres").body<BrowseResponse>()
        response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents!!
            .mapNotNull(MoodAndGenres.Companion::fromSectionListRendererContent)
    }

    suspend fun browse(browseId: String, params: String?): Result<BrowseResult> = runCatching {
        val response = innerTube.browse(WEB_REMIX, browseId = browseId, params = params).body<BrowseResponse>()
        BrowseResult(
            title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text,
            items = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.mapNotNull { content ->
                when {
                    content.gridRenderer != null -> {
                        BrowseResult.Item(
                            title = content.gridRenderer.header?.gridHeaderRenderer?.title?.runs?.firstOrNull()?.text,
                            items = content.gridRenderer.items
                                .mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                                .mapNotNull(RelatedPage.Companion::fromMusicTwoRowItemRenderer)
                        )
                    }

                    content.musicCarouselShelfRenderer != null -> {
                        BrowseResult.Item(
                            title = content.musicCarouselShelfRenderer.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.firstOrNull()?.text,
                            items = content.musicCarouselShelfRenderer.contents
                                .mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
                                .mapNotNull(RelatedPage.Companion::fromMusicTwoRowItemRenderer)
                        )
                    }

                    else -> null
                }
            }.orEmpty()
        )
    }

    suspend fun library(browseId: String, tabIndex: Int = 0) = runCatching {
        val response = innerTube.browse(
            client = WEB_REMIX,
            browseId = browseId,
            setLogin = true
        ).body<BrowseResponse>()

        val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs

        val contents = if (tabs != null && tabIndex in tabs.indices) {
            tabs[tabIndex].tabRenderer.content?.sectionListRenderer?.contents?.firstOrNull()
        }
        else {
            null
        }

        when {
            contents?.gridRenderer != null -> {
                LibraryPage(
                    items = contents.gridRenderer.items
                        .mapNotNull (GridRenderer.Item::musicTwoRowItemRenderer)
                        .mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) },
                    continuation = contents.gridRenderer.continuations?.getContinuation()
                )
            }

            else -> { // contents?.musicShelfRenderer != null
                // Was `!!`, which made "a shape we did not expect" indistinguishable from a crash.
                // An empty page is the honest answer and lets the caller carry on.
                LibraryPage(
                    items = contents?.musicShelfRenderer?.contents.orEmpty()
                        .mapNotNull (MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                        .mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) },
                    continuation = contents?.musicShelfRenderer?.continuations?.getContinuation()
                )
            }
        }
    }

    suspend fun libraryContinuation(continuation: String) = runCatching {
        val response = innerTube.browse(
            client = WEB_REMIX,
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        val contents = response.continuationContents

        when {
            contents?.gridContinuation != null -> {
                LibraryContinuationPage(
                    items = contents.gridContinuation.items
                        .mapNotNull (GridRenderer.Item::musicTwoRowItemRenderer)
                        .mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) },
                    continuation = contents.gridContinuation.continuations?.getContinuation()
                )
            }

            else -> { // contents?.musicShelfContinuation != null
                LibraryContinuationPage(
                    items = contents?.musicShelfContinuation?.contents.orEmpty()
                        .mapNotNull (MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                        .mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) },
                    continuation = contents?.musicShelfContinuation?.continuations?.getContinuation()
                )
            }
        }
    }

    suspend fun libraryRecentActivity(): Result<LibraryPage> = runCatching {
        val continuation = LibraryFilter.FILTER_RECENT_ACTIVITY.value

        val response = innerTube.browse(
            client = WEB_REMIX,
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        val items = response.continuationContents?.sectionListContinuation?.contents?.firstOrNull()
            ?.gridRenderer?.items!!.mapNotNull {
                it.musicTwoRowItemRenderer?.let { renderer ->
                    LibraryPage.fromMusicTwoRowItemRenderer(renderer)
                }
            }.toMutableList()

        /*
         * We need to fetch the artist page when accessing the library because it allows to have
         * a proper playEndpoint, which is needed to correctly report the playing indicator in
         * the home page.
         *
         * Despite this, we need to use the old thumbnail because it's the proper format for a
         * square picture, which is what we need.
         */
        items.forEachIndexed { index, item ->
            if (item is ArtistItem)
                items[index] = artist(item.id).getOrNull()?.artist!!.copy(thumbnail = item.thumbnail)
        }

        LibraryPage(
            items = items,
            continuation = null
        )
    }

    suspend fun musicHistory() = runCatching {
        val response = innerTube.browse(
            client = WEB_REMIX,
            browseId = "FEmusic_history",
            setLogin = true
        ).body<BrowseResponse>()

        HistoryPage(
            sections = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents
                ?.mapNotNull {
                    it.musicShelfRenderer?.let { musicShelfRenderer ->
                        HistoryPage.fromMusicShelfRenderer(musicShelfRenderer)
                    }
                }
        )
    }

    suspend fun likeVideo(videoId: String, like: Boolean) = runCatching {
        requireAccountWrites()
        if (like)
            innerTube.likeVideo(WEB_REMIX, videoId)
        else
            innerTube.unlikeVideo(WEB_REMIX, videoId)
    }

    /** The thumbs down; [likeVideo] with false takes it back, as it takes back a like. */
    suspend fun dislikeVideo(videoId: String) = runCatching {
        requireAccountWrites()
        innerTube.dislikeVideo(WEB_REMIX, videoId)
    }

    suspend fun likePlaylist(playlistId: String, like: Boolean) = runCatching {
        requireAccountWrites()
        if (like)
            innerTube.likePlaylist(WEB_REMIX, playlistId)
        else
            innerTube.unlikePlaylist(WEB_REMIX, playlistId)
    }

    suspend fun subscribeChannel(channelId: String, subscribe: Boolean) = runCatching {
        requireAccountWrites()
        if (subscribe)
            innerTube.subscribeChannel(WEB_REMIX, channelId)
        else
            innerTube.unsubscribeChannel(WEB_REMIX, channelId)
    }

    suspend fun getChannelId(browseId: String): String {
        artist(browseId).onSuccess {
            return it.artist.channelId ?: ""
        }
        return ""
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String) = runCatching {
        requireAccountWrites()
        innerTube.addToPlaylist(WEB_REMIX, playlistId, videoId)
    }

    suspend fun addPlaylistToPlaylist(playlistId: String, addPlaylistId: String) = runCatching {
        requireAccountWrites()
        innerTube.addPlaylistToPlaylist(WEB_REMIX, playlistId, addPlaylistId)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String) = runCatching {
        requireAccountWrites()
        innerTube.removeFromPlaylist(WEB_REMIX, playlistId, videoId, setVideoId)
    }

    suspend fun moveSongPlaylist(playlistId: String, setVideoId: String, successorSetVideoId: String) = runCatching {
        requireAccountWrites()
        innerTube.moveSongPlaylist(WEB_REMIX, playlistId, setVideoId, successorSetVideoId)
    }

    /**
     * The new playlist's id. A failure (offline, throttled, signed out, read only) comes back as a
     * failed Result: this used to throw out of a runBlocking, and the dialog calling it had nothing
     * to catch it, so creating a synced playlist offline crashed the app.
     */
    suspend fun createPlaylist(title: String): Result<String> = runCatching {
        requireAccountWrites()
        innerTube.createPlaylist(WEB_REMIX, title).body<CreatePlaylistResponse>().playlistId
    }

    suspend fun renamePlaylist(playlistId: String, name: String) = runCatching {
        requireAccountWrites()
        innerTube.renamePlaylist(WEB_REMIX, playlistId, name)
    }

    suspend fun deletePlaylist(playlistId: String) = runCatching {
        requireAccountWrites()
        innerTube.deletePlaylist(WEB_REMIX, playlistId)
    }

    /** Closes every idle connection to YouTube's API: see InnerTube.forgetIdleConnections. */
    fun forgetIdleConnections() = innerTube.forgetIdleConnections()

    suspend fun player(
        videoId: String,
        playlistId: String? = null,
        client: YouTubeClient,
        signatureTimestamp: Int? = null,
        webPlayerPot: String? = null,
        visitorData: String? = this.visitorData,
        // English makes a refusal reason recognisable whatever the app's language, so Throttle
        // and the error screen can classify it. Null keeps the app's own hl, which the main client
        // is still asked in. The callers that pass "en" are in YTPlayerUtils: resolveOnce,
        // playerResponseForMetadata and loudnessFor.
        hlOverride: String? = null,
        // Which address family to ask over. Null leaves it to the system, as for every other call.
        addressPolicy: AddressPolicy? = null,
        // As YouTube Music's own page asks: see InnerTube.player.
        asWebPage: Boolean = false,
        // On a connection of its own, never one kept from before: see InnerTube.player.
        fresh: Boolean = false,
    ): Result<PlayerResponse> = runCatchingCancellable {
        // Read as text first, so that the answer can be kept for a start over SABR (playerAnswers),
        // and decoded with the settings the client's own content negotiation uses.
        val text = innerTube.player(client, videoId, playlistId, signatureTimestamp, webPlayerPot, visitorData, hlOverride, addressPolicy, asWebPage, fresh)
            .bodyAsText()
        answerJson.decodeFromString<PlayerResponse>(text).also {
            playerAnswers.put(PlayerAnswers.Answer(videoId, client, text))
        }
    }

    /** The last player answers as text: see [PlayerAnswers]. */
    val playerAnswers = PlayerAnswers()

    /** A kept answer read back into our model, as [player] reads it. */
    fun decodePlayerAnswer(text: String): PlayerResponse = answerJson.decodeFromString<PlayerResponse>(text)

    private val answerJson = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /**
     * Reports a play to the account's history. The value is the HTTP status YouTube answered with,
     * a refusal included: this client throws on anything but a 2xx, and a play YouTube turned away
     * used to end as a stack trace that quoted the whole address. A failure is a report that got
     * no answer at all.
     */
    suspend fun registerPlayback(playlistId: String? = null, playbackTracking: String): Result<Int> = runCatching {
        val cpn = (1..16).map {
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"[Random.Default.nextInt(
                0,
                64
            )]
        }.joinToString("")

        val playbackUrl = playbackTracking.replace(
            "https://s.youtube.com",
            "https://music.youtube.com",
        )

        try {
            innerTube.registerPlayback(
                url = playbackUrl,
                playlistId = playlistId,
                cpn = cpn
            ).status.value
        } catch (e: ResponseException) {
            e.response.status.value
        }
    }

    /**
     * The watch-next tabs used to be exactly [Up next, Lyrics, Related], and the parser read them
     * by position. YouTube now inserts a Comments tab before Related, so position 2 lands on a tab
     * with no browse endpoint and every related-songs lookup silently returned nothing. Match the
     * tab by its browse id prefix instead (MPLY = lyrics, MPTR = related), which is what the ids
     * have always carried, and only fall back to the old positions when no tab matches.
     */
    private fun List<Tabs.Tab>.lyricsEndpoint(): BrowseEndpoint? =
        tabEndpoint("MPLY", 1)

    private fun List<Tabs.Tab>.relatedEndpoint(): BrowseEndpoint? =
        tabEndpoint("MPTR", 2)

    private fun List<Tabs.Tab>.tabEndpoint(browseIdPrefix: String, legacyIndex: Int): BrowseEndpoint? =
        firstNotNullOfOrNull { tab ->
            tab.tabRenderer.endpoint?.browseEndpoint?.takeIf { it.browseId.startsWith(browseIdPrefix) }
        } ?: getOrNull(legacyIndex)?.tabRenderer?.endpoint?.browseEndpoint

    suspend fun next(endpoint: WatchEndpoint, continuation: String? = null): Result<NextResult> = runCatching {
        val response = innerTube.next(
            WEB_REMIX,
            endpoint.videoId,
            endpoint.playlistId,
            endpoint.playlistSetVideoId,
            endpoint.index,
            endpoint.params,
            continuation).body<NextResponse>()
        val result = nextResult(response, endpoint)

        // load automix items
        queueIn(response)?.contents?.lastOrNull()?.automixPreviewVideoRenderer?.content?.automixPlaylistVideoRenderer?.navigationEndpoint?.watchPlaylistEndpoint?.let { watchPlaylistEndpoint ->
            return@runCatching next(watchPlaylistEndpoint).getOrThrow().let { more ->
                more.copy(
                    title = result.title,
                    items = result.items + more.items,
                    lyricsEndpoint = result.lyricsEndpoint,
                    relatedEndpoint = result.relatedEndpoint,
                    currentIndex = result.currentIndex,
                    endpoint = watchPlaylistEndpoint
                )
            }
        }
        result
    }

    /** The queue a watch-next answer holds: a continuation's, or the Up next tab's. */
    private fun queueIn(response: NextResponse): PlaylistPanelRenderer? =
        response.continuationContents?.playlistPanelContinuation
            ?: response.contents.singleColumnMusicWatchNextResultsRenderer.tabbedRenderer
                .watchNextTabbedResultsRenderer.tabs.firstOrNull()?.tabRenderer?.content?.musicQueueRenderer
                ?.content?.playlistPanelRenderer

    /**
     * What [next] reads in one watch-next answer, before the automix it may end on is asked for.
     * No network, so that a test can hand it an answer.
     *
     * An answer with no queue in it is a queue with no songs, and nothing to name one after.
     * YouTube answers so for an id that is no video, and it answered so for every song on a phone
     * it would play nothing to (issue #28). Read through `!!` it was a NullPointerException with no
     * message, and every tap showed "plr: null" beside the player's own error. The song tapped is
     * in the player already, and an empty answer leaves it there as the whole queue (QueueStart).
     */
    fun nextResult(response: NextResponse, endpoint: WatchEndpoint): NextResult {
        val tabs = response.contents.singleColumnMusicWatchNextResultsRenderer.tabbedRenderer.watchNextTabbedResultsRenderer.tabs
        val playlistPanelRenderer = queueIn(response)
        val title = playlistPanelRenderer?.let {
            tabs.firstOrNull()?.tabRenderer?.content?.musicQueueRenderer
                ?.header?.musicQueueHeaderRenderer?.subtitle?.runs?.firstOrNull()?.text
        }
        val items = playlistPanelRenderer?.contents.orEmpty().mapNotNull { content ->
            content.playlistPanelVideoRenderer
                ?.let(NextPage::fromPlaylistPanelVideoRenderer)
                ?.let { it to content.playlistPanelVideoRenderer.selected }
        }
        return NextResult(
            title = title,
            items = items.map { it.first },
            currentIndex = items.indexOfFirst { it.second }.takeIf { it != -1 },
            lyricsEndpoint = tabs.lyricsEndpoint(),
            relatedEndpoint = tabs.relatedEndpoint(),
            continuation = playlistPanelRenderer?.continuations?.getContinuation(),
            endpoint = endpoint
        )
    }

    /**
     * [next] as a visitor: no cookie and no account named, with [visitorData] as the visitor's id.
     * For a radio whose [next] was refused or gave nothing but its own song: a sign-in YouTube no
     * longer takes, an account id sent with no cookie (Val, 4 Nov 2026: 401 on every radio while
     * search worked), a visitorData YouTube distrusts. The automix the answer may end on is asked
     * for the same way, as [next] asks for it.
     */
    suspend fun nextAsVisitor(endpoint: WatchEndpoint, visitorData: String?): Result<NextResult> = runCatchingCancellable {
        suspend fun ask(e: WatchEndpoint) = innerTube.nextAsVisitor(
            WEB_REMIX, e.videoId, e.playlistId, e.playlistSetVideoId, e.index, e.params, null, visitorData,
        ).body<NextResponse>()
        val response = ask(endpoint)
        val result = nextResult(response, endpoint)
        val automix = queueIn(response)?.contents?.lastOrNull()?.automixPreviewVideoRenderer?.content
            ?.automixPlaylistVideoRenderer?.navigationEndpoint?.watchPlaylistEndpoint
            ?: return@runCatchingCancellable result
        val more = nextResult(ask(automix), automix)
        more.copy(
            title = result.title,
            items = result.items + more.items,
            lyricsEndpoint = result.lyricsEndpoint,
            relatedEndpoint = result.relatedEndpoint,
            currentIndex = result.currentIndex,
            endpoint = automix,
        )
    }

    /**
     * YouTube's own mix of [videoId], asked of www.youtube.com by [client] as a visitor, for a radio
     * YouTube Music would not give. WEB asks for the mix NewPipe asks for ("RD" + the id, with
     * params OAE%3D), any other client for YouTube Music's radio list ("RDAMVM" + the id). From three
     * Tor exits on 4 Nov 2026, where YouTube Music's own radio came back with its first song alone
     * or 403: WEB's mix answered all three times (25 songs), ANDROID_VR's two times in three. Fails
     * when the answer holds no mix.
     */
    suspend fun mix(videoId: String, client: YouTubeClient, visitorData: String? = this.visitorData): Result<NextResult> = runCatchingCancellable {
        val web = client.clientName == WEB.clientName
        val playlistId = if (web) "RD$videoId" else "RDAMVM$videoId"
        val text = innerTube.watchNext(client, videoId, playlistId, if (web) "OAE%3D" else null, visitorData).bodyAsText()
        WatchPlaylistPage.parse(Json.parseToJsonElement(text).jsonObject, WatchEndpoint(videoId = videoId, playlistId = playlistId))
            ?: throw NoMixException(client.clientName)
    }

    class NoMixException(client: String) : IllegalStateException("$client answered with no mix")

    /**
     * A visitorData YouTube issues now, to this connection: [ANDROID_VR_NO_AUTH]'s /player asked
     * without one, whose answer carries a new one whatever it says (YTPlayerUtils mints its own
     * so for the stream walk). /player answered from every Tor exit tried where YouTube Music's
     * radio did not. The answer is not kept for anything else.
     */
    suspend fun issuedVisitorData(videoId: String): Result<String> = runCatchingCancellable {
        innerTube.player(ANDROID_VR_NO_AUTH, videoId, null, null, null, visitorData = null)
            .body<PlayerResponse>().responseContext.visitorData
            ?.takeIf { VISITOR_DATA_REGEX.containsMatchIn(it) }
            ?: throw IllegalStateException("no visitorData in the answer")
    }

    suspend fun lyrics(endpoint: BrowseEndpoint): Result<String?> = runCatching {
        val response = innerTube.browse(WEB_REMIX, endpoint.browseId, endpoint.params).body<BrowseResponse>()
        response.contents?.sectionListRenderer?.contents?.firstOrNull()?.musicDescriptionShelfRenderer?.description?.runs?.firstOrNull()?.text
    }

    suspend fun related(endpoint: BrowseEndpoint): Result<RelatedPage> = runCatching {
        val response = innerTube.browse(WEB_REMIX, endpoint.browseId).body<BrowseResponse>()
        val songs = mutableListOf<SongItem>()
        val otherPerformances = mutableListOf<SongItem>()
        val albums = mutableListOf<AlbumItem>()
        val artists = mutableListOf<ArtistItem>()
        val playlists = mutableListOf<PlaylistItem>()
        // The page has five carousel shelves: songs you might also like, recommended playlists,
        // other performances of the same song, similar artists, and the artist. Only two of them
        // hold song rows, and the second is by definition versions of the seed. Told apart by
        // position among the song-row shelves rather than by title, because titles are localised:
        // the order was checked identical in English, French and Japanese on 11 Sep 2026. If a
        // third song shelf ever appears it lands in otherPerformances, which is the safe way to be
        // wrong: a few fewer candidates, never a variant passed off as a recommendation.
        var songShelvesSeen = 0
        response.contents?.sectionListRenderer?.contents?.forEach { sectionContent ->
            val shelfContents = sectionContent.musicCarouselShelfRenderer?.contents
            val target = if (shelfContents?.any { it.musicResponsiveListItemRenderer != null } == true) {
                if (songShelvesSeen++ == 0) songs else otherPerformances
            } else songs
            shelfContents?.forEach { content ->
                when (val item = content.musicResponsiveListItemRenderer?.let(RelatedPage.Companion::fromMusicResponsiveListItemRenderer)
                    ?: content.musicTwoRowItemRenderer?.let(RelatedPage.Companion::fromMusicTwoRowItemRenderer)) {
                    is SongItem -> if (content.musicResponsiveListItemRenderer?.overlay
                            ?.musicItemThumbnailOverlayRenderer?.content
                            ?.musicPlayButtonRenderer?.playNavigationEndpoint
                            ?.watchEndpoint?.watchEndpointMusicSupportedConfigs
                            ?.watchEndpointMusicConfig?.musicVideoType == MUSIC_VIDEO_TYPE_ATV
                    ) target.add(item)

                    is AlbumItem -> albums.add(item)
                    is ArtistItem -> artists.add(item)
                    is PlaylistItem -> playlists.add(item)
                    null -> {}
                }
            }
        }
        RelatedPage(songs, albums, artists, playlists, otherPerformances)
    }

    suspend fun queue(videoIds: List<String>? = null, playlistId: String? = null): Result<List<SongItem>> = runCatching {
        if (videoIds != null) {
            assert(videoIds.size <= MAX_GET_QUEUE_SIZE) // Max video limit
        }
        innerTube.getQueue(WEB_REMIX, videoIds, playlistId).body<GetQueueResponse>().queueDatas
            .mapNotNull {
                it.content.playlistPanelVideoRenderer?.let { renderer ->
                    NextPage.fromPlaylistPanelVideoRenderer(renderer)
                }
            }
    }

    suspend fun transcript(videoId: String): Result<String> = runCatching {
        val response = innerTube.getTranscript(WEB, videoId).body<GetTranscriptResponse>()
        response.actions?.firstOrNull()?.updateEngagementPanelAction?.content?.transcriptRenderer?.body?.transcriptBodyRenderer?.cueGroups?.joinToString(separator = "\n") { group ->
            val time = group.transcriptCueGroupRenderer.cues[0].transcriptCueRenderer.startOffsetMs
            val text = group.transcriptCueGroupRenderer.cues[0].transcriptCueRenderer.cue.simpleText
                .trim('♪')
                .trim(' ')
            "[%02d:%02d.%03d]$text".format(time / 60000, (time / 1000) % 60, time % 1000)
        }!!
    }

    suspend fun visitorData(): Result<String> = runCatching {
        Json.parseToJsonElement(innerTube.getSwJsData().bodyAsText().substring(5))
            .jsonArray[0]
            .jsonArray[2]
            .jsonArray.first {
                (it as? JsonPrimitive)?.contentOrNull?.let { candidate ->
                    VISITOR_DATA_REGEX.containsMatchIn(candidate)
                } ?: false
            }
            .jsonPrimitive.content
    }

    suspend fun accountInfo(): Result<AccountInfo> = runCatching {
        innerTube.accountMenu(WEB_REMIX).body<AccountMenuResponse>()
            .actions[0].openPopupAction.popup.multiPageMenuRenderer
            .header?.activeAccountHeaderRenderer
            ?.toAccountInfo()!!
    }

    @JvmInline
    value class SearchFilter(val value: String) {
        companion object {
            val FILTER_SONG = SearchFilter("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
            val FILTER_VIDEO = SearchFilter("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D")
            val FILTER_ALBUM = SearchFilter("EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D")
            val FILTER_ARTIST = SearchFilter("EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D")
            val FILTER_FEATURED_PLAYLIST = SearchFilter("EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D")
            val FILTER_COMMUNITY_PLAYLIST = SearchFilter("EgeKAQQoAEABagoQAxAEEAoQCRAF")
        }
    }

    @JvmInline
    value class LibraryFilter(val value: String) {
        companion object {
            val FILTER_RECENT_ACTIVITY = LibraryFilter("4qmFsgIrEhdGRW11c2ljX2xpYnJhcnlfbGFuZGluZxoQZ2dNR0tnUUlCaEFCb0FZQg%3D%3D")
            val FILTER_RECENTLY_PLAYED = LibraryFilter("4qmFsgIrEhdGRW11c2ljX2xpYnJhcnlfbGFuZGluZxoQZ2dNR0tnUUlCUkFCb0FZQg%3D%3D")
            val FILTER_PLAYLISTS_ALPHABETICAL = LibraryFilter("4qmFsgIrEhdGRW11c2ljX2xpa2VkX3BsYXlsaXN0cxoQZ2dNR0tnUUlBUkFBb0FZQg%3D%3D")
            val FILTER_PLAYLISTS_RECENTLY_SAVED = LibraryFilter("4qmFsgIrEhdGRW11c2ljX2xpa2VkX3BsYXlsaXN0cxoQZ2dNR0tnUUlBQkFCb0FZQg%3D%3D")
        }
    }

    const val MAX_GET_QUEUE_SIZE = 1000

    private val VISITOR_DATA_REGEX = Regex("^Cg[t|s]")
}

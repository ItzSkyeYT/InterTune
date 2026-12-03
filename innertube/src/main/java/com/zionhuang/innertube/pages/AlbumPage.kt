package com.zionhuang.innertube.pages

import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.MusicCarouselShelfRenderer
import com.zionhuang.innertube.models.MusicPlaylistShelfRenderer
import com.zionhuang.innertube.models.MusicResponsiveHeaderRenderer
import com.zionhuang.innertube.models.MusicResponsiveListItemRenderer
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.getItems
import com.zionhuang.innertube.models.oddElements
import com.zionhuang.innertube.models.response.BrowseResponse
import com.zionhuang.innertube.models.splitBySeparator
import com.zionhuang.innertube.utils.parseTime

/**
 * A row of albums under an album's songs, with the title YouTube gives it. For an album that has other versions it's
 * "Other versions". For one that has none, YouTube sends "Releases for you" in the same place, other artists' albums,
 * and the page called those "Other versions" too (#311).
 */
data class AlbumShelf(
    val title: String,
    val albums: List<AlbumItem>,
)

data class AlbumPage(
    val album: AlbumItem,
    val songs: List<SongItem>,
    /** The row of other albums under the songs, or null when there is none. */
    val shelf: AlbumShelf?,
    /** The rows of the album's own page with what they say of their plays ([trackPlays]), empty where it has none. */
    val plays: List<TrackPlays> = emptyList(),
) {
    /**
     * A row of an album's own page: its title, and its play count as the page words it in the language asked
     * ("1.2B plays", "1,2 Md lectures", "再生回数 12億 回"), null where the row says none. Only that page has the counts:
     * the playlist page the songs are read from has the album's name in that column, and it often lists other videos
     * of the same songs, so a count is matched to a song by its title, not by its id.
     */
    data class TrackPlays(val title: String, val plays: String?)

    companion object {
        fun getPlaylistId(response: BrowseResponse): String? {
            var playlistId = response.microformat?.microformatDataRenderer?.urlCanonical?.substringAfterLast('=')
            if (playlistId == null)
            {
                playlistId = response.header?.musicDetailHeaderRenderer?.menu?.menuRenderer?.topLevelButtons?.firstOrNull()
                    ?.buttonRenderer?.navigationEndpoint?.watchPlaylistEndpoint?.playlistId
            }
            return playlistId
        }

        fun getTitle(response: BrowseResponse): String? {
            val title = getHeader(response)?.title ?: response.header?.musicDetailHeaderRenderer?.title
            return title?.runs?.firstOrNull()?.text
        }

        fun getYear(response: BrowseResponse): Int? {
            val title = getHeader(response)?.subtitle ?: response.header?.musicDetailHeaderRenderer?.subtitle
            return title?.runs?.lastOrNull()?.text?.toIntOrNull()
        }

        fun getThumbnail(response: BrowseResponse): String? {
            return response.background?.musicThumbnailRenderer?.getThumbnailUrl() ?: response.header?.musicDetailHeaderRenderer?.thumbnail
                ?.croppedSquareThumbnailRenderer?.getThumbnailUrl()
        }

        fun getArtists(response: BrowseResponse): List<Artist> {
            val artists = getHeader(response)?.straplineTextOne?.runs?.oddElements()?.map {
                Artist(
                    name = it.text,
                    id = it.navigationEndpoint?.browseEndpoint?.browseId
                )
            } ?: response.header?.musicDetailHeaderRenderer?.subtitle?.runs?.splitBySeparator()?.getOrNull(1)?.oddElements()?.map {
                Artist(
                    name = it.text,
                    id = it.navigationEndpoint?.browseEndpoint?.browseId
                )
            } ?: emptyList()

            return artists
        }

        private fun getHeader(response: BrowseResponse): MusicResponsiveHeaderRenderer? {
            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs
                ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val section =
                tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            val header = section?.musicResponsiveHeaderRenderer
            return header
        }

        /** A row of albums with YouTube's own title for it, as an artist's page has them: none without a title or an album. */
        fun getShelf(renderer: MusicCarouselShelfRenderer): AlbumShelf? {
            val title = renderer.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.joinToString("") { it.text }
            val albums = renderer.contents.mapNotNull { it.musicTwoRowItemRenderer }
                .mapNotNull(NewReleaseAlbumPage::fromMusicTwoRowItemRenderer)
            return if (title.isNullOrBlank() || albums.isEmpty()) null else AlbumShelf(title, albums)
        }

        /**
         * The shelf of songs on an album's playlist page (VL + its playlist id), or null when the
         * page has none, which some albums' pages now do: see YouTube.albumPage.
         */
        fun playlistShelf(response: BrowseResponse): MusicPlaylistShelfRenderer? =
            response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
                ?.contents?.firstOrNull()?.musicPlaylistShelfRenderer

        /**
         * The songs an album's own page lists, under its header, for when its playlist page lists
         * none. Its rows often name no artist, where the playlist page names one on every row (a
         * compilation's name theirs, a single's and THE BOOK 2's do not, not even the featured
         * one), and have no cover of their own, so a row that names nobody takes the album's
         * artists and every row the album's cover.
         */
        fun getSongs(response: BrowseResponse, album: AlbumItem): List<SongItem> {
            val shelfRenderer = ownShelf(response)

            val songs = shelfRenderer?.contents?.getItems()?.mapNotNull {
                getSong(it, album)
            }?.map { song ->
                if (song.artists.isEmpty()) song.copy(artists = album.artists.orEmpty()) else song
            }
            return songs ?: emptyList()
        }

        /** The shelf of songs under an album's own header, or null when its page has none. */
        private fun ownShelf(response: BrowseResponse) =
            (response.contents?.singleColumnBrowseResultsRenderer?.tabs ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs)
                ?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents
                ?.firstNotNullOfOrNull { it.musicShelfRenderer }
                ?: response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer?.contents
                    ?.firstNotNullOfOrNull { it.musicShelfRenderer }

        /**
         * What the rows of an album's own page say of their plays, in its order (TrackPlays). The count is the third
         * column, a plain text with a digit in it; on the playlist page that column is a link to the album, and a row
         * with no count there has none.
         */
        fun trackPlays(response: BrowseResponse): List<TrackPlays> =
            ownShelf(response)?.contents?.getItems().orEmpty().mapNotNull { row ->
                val title = row.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                    ?.joinToString("") { it.text }?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val third = row.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs.orEmpty()
                val plays = third.singleOrNull()?.takeIf { run -> run.navigationEndpoint == null && run.text.any { it.isDigit() } }?.text
                TrackPlays(title, plays)
            }

        fun getSong(renderer: MusicResponsiveListItemRenderer, album: AlbumItem? = null): SongItem? {
            return SongItem(
                // Some albums return tracks without playlistItemData; the videoId then lives only
                // in the overlay play button (or navigationEndpoint). Ported from ArchiveTune.
                id = renderer.playlistItemData?.videoId
                    ?: renderer.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint?.videoId
                    ?: renderer.navigationEndpoint?.watchEndpoint?.videoId
                    ?: return null,
                title = PageHelper.extractRuns(renderer.flexColumns, "MUSIC_VIDEO").firstOrNull()?.text ?: return null,
                artists = PageHelper.extractRuns(renderer.flexColumns, "MUSIC_PAGE_TYPE_ARTIST").map{
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId
                    )
                },
                album = album?.let {
                    Album(it.title, it.browseId)
                } ?: renderer.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.let { run ->
                    run.navigationEndpoint?.browseEndpoint?.browseId?.let { browseId ->
                        Album(
                            name = run.text,
                            id = browseId
                        )
                    }
                },
                duration = renderer.fixedColumns?.firstOrNull()
                    ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
                    ?.text?.parseTime() ?: return null,
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl()
                    ?: album?.thumbnail
                    ?: return null,
                explicit = renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null
            )
        }
    }
}
package com.zionhuang.innertube.pages

import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.MusicMultiRowListItemRenderer
import com.zionhuang.innertube.models.MusicResponsiveListItemRenderer
import com.zionhuang.innertube.models.MusicShelfRenderer
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.Run
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.models.getContinuation
import com.zionhuang.innertube.models.response.BrowseResponse
import com.zionhuang.innertube.models.splitBySeparator

/**
 * One episode of a podcast as its page lists it. [song] is what plays: the show stands as its artist,
 * with the show's page (MPSP) as the artist's id, so every link to the artist lands on the podcast.
 */
data class PodcastEpisode(
    val song: SongItem,
    /** When it came out, in YouTube's words in the app's language: "3d ago", "Nov 25", "il y a 3 j". */
    val date: String?,
    /** Its length as YouTube writes it for an episode: "24 min", "1 hr 16 min", "1 h 16 min". */
    val durationText: String?,
    /** The show notes, as one text. */
    val notes: String?,
)

/** A podcast's page: the show (a playlist to YouTube), what it says about itself, and its episodes, newest first. */
data class PodcastPage(
    val podcast: PlaylistItem,
    val description: String?,
    val episodes: List<PodcastEpisode>,
    /** The next page of episodes, 100 at a time, or null at the last. */
    val continuation: String?,
) {
    /** The show as its episodes credit it, for the pages that come after this one. */
    val show: Artist
        get() = showArtist(podcast.id, podcast.title)

    companion object {
        /** The browse id of a podcast's page: MPSP and the show's playlist id. */
        const val PREFIX = "MPSP"

        /** Whether [browseId] opens a podcast's page: an episode's show, as its artist, links there. */
        fun isPodcastId(browseId: String?): Boolean = browseId?.startsWith(PREFIX) == true

        /** The show's playlist id, from either the page's browse id or the playlist id itself. */
        fun showId(id: String): String = id.removePrefix(PREFIX)

        /** The show, as an episode's artist: its name, and its page's browse id. */
        fun showArtist(showId: String, title: String): Artist = Artist(name = title, id = PREFIX + showId(showId))

        private fun List<Run>?.text(): String? = this?.joinToString("") { it.text }?.trim()?.takeIf { it.isNotEmpty() }

        /**
         * The first page of [showId], from YouTube's answer to a browse of MPSP and the id. Null when the answer is
         * no podcast's page: no header, and no episode.
         */
        fun from(showId: String, response: BrowseResponse): PodcastPage? {
            val id = showId(showId)
            val header = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content
                ?.sectionListRenderer?.contents?.firstNotNullOfOrNull { it.musicResponsiveHeaderRenderer }
            val title = header?.title?.runs.text()
            val shelf = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
                ?.contents?.firstNotNullOfOrNull { it.musicShelfRenderer }
            if (header == null && shelf == null) return null
            val podcast = PlaylistItem(
                id = id,
                title = title ?: "",
                // The maker, linked to their channel when YouTube says which.
                author = header?.straplineTextOne?.runs?.firstOrNull()?.let {
                    Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                },
                songCountText = null,
                thumbnail = header?.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl()
                    ?: response.background?.musicThumbnailRenderer?.getThumbnailUrl(),
                playEndpoint = null,
                shuffleEndpoint = null,
                radioEndpoint = null,
                podcast = true,
            )
            val show = showArtist(id, podcast.title)
            return PodcastPage(
                podcast = podcast,
                description = header?.description?.musicDescriptionShelfRenderer?.description?.runs.text(),
                episodes = episodes(shelf?.contents, show),
                continuation = shelf?.continuations?.getContinuation() ?: shelf?.contents?.getContinuation(),
            )
        }

        /** The next page of episodes, from YouTube's answer to a browse with the last page's continuation. */
        fun continuation(response: BrowseResponse, show: Artist?): PodcastContinuationPage {
            val shelf = response.continuationContents?.musicShelfContinuation
            if (shelf != null) {
                return PodcastContinuationPage(
                    episodes = episodes(shelf.contents, show),
                    continuation = shelf.continuations?.getContinuation() ?: shelf.contents?.getContinuation(),
                )
            }
            // The other shape a list's next page comes in (as a playlist's can).
            val items = response.onResponseReceivedActions?.firstOrNull()?.appendContinuationItemsAction?.continuationItems
            return PodcastContinuationPage(episodes = episodes(items, show), continuation = items?.getContinuation())
        }

        /**
         * When an episode came out, from its line on a podcast's page: "111K views • 3d ago", "111 k vues • il y a 3 j".
         * The date is the last part. Not by PageHelper.isCount, which takes "3d ago" and "il y a 3 j" for counts by their
         * shape (a number, then a short word): a line of one part is taken as a date only when it does not read as one,
         * so a count alone is never shown as a date.
         */
        fun date(runs: List<Run>?): String? {
            val parts = runs?.splitBySeparator()?.filter { it.isNotEmpty() } ?: return null
            val last = parts.lastOrNull() ?: return null
            if (parts.size == 1 && PageHelper.isCount(last)) return null
            return last.text()
        }

        fun episodes(contents: List<MusicShelfRenderer.Content>?, show: Artist?): List<PodcastEpisode> =
            contents.orEmpty().mapNotNull { it.musicMultiRowListItemRenderer?.let { row -> episode(row, show) } }
                .distinctBy { it.song.id }

        /** One row of the page, or null for a row with no episode to play. */
        fun episode(renderer: MusicMultiRowListItemRenderer, show: Artist?): PodcastEpisode? {
            val watch = renderer.onTap?.watchEndpoint
            val id = watch?.videoId ?: return null
            val date = date(renderer.subtitle?.runs)
            return PodcastEpisode(
                song = SongItem(
                    id = id,
                    title = renderer.title?.runs.text() ?: return null,
                    artists = listOfNotNull(show),
                    album = null,
                    duration = null,
                    thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                    endpoint = watch,
                    // From a podcast's page it is an episode, whatever the endpoint leaves out.
                    musicVideoType = watch.watchEndpointMusicSupportedConfigs?.watchEndpointMusicConfig?.musicVideoType
                        ?: MUSIC_VIDEO_TYPE_PODCAST_EPISODE,
                    published = date,
                ),
                date = date,
                // " • 24 min": the length is the part after the bullet.
                durationText = renderer.playbackProgress?.musicPlaybackProgressRenderer?.durationText?.runs
                    ?.splitBySeparator()?.lastOrNull { it.isNotEmpty() }.text(),
                notes = renderer.description?.runs.text(),
            )
        }

        /**
         * A podcast in search results: "Podcast • New York Times Podcasts" in All, the maker alone under the
         * Podcasts chip. A playlist with [PlaylistItem.podcast], under the show's playlist id.
         */
        fun searchRow(renderer: MusicResponsiveListItemRenderer): PlaylistItem? {
            val browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null
            val byline = renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs.orEmpty()
            // The maker is the linked part, or the last part when nothing is linked.
            val maker = byline.firstOrNull { it.navigationEndpoint?.browseEndpoint != null }
                ?: byline.splitBySeparator().lastOrNull { it.isNotEmpty() }?.firstOrNull()
            return PlaylistItem(
                id = showId(browseId),
                title = renderer.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs.text() ?: return null,
                author = maker?.let { Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId) },
                songCountText = null,
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                playEndpoint = renderer.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer
                    ?.playNavigationEndpoint?.watchPlaylistEndpoint,
                shuffleEndpoint = null,
                radioEndpoint = null,
                podcast = true,
            )
        }

        /**
         * An episode in search results, whose second column is its date and its show: "2d ago • The Daily" under the
         * Episodes chip, "Jul 27 • The Daily" in All once the "Episode" label is off ([parts], split at the bullets).
         * The show is its artist, never the date, which a song's row would have read as one.
         */
        fun searchEpisode(renderer: MusicResponsiveListItemRenderer, parts: List<List<Run>>): SongItem? {
            val showAt = parts.indexOfFirst { part -> part.any { it.navigationEndpoint?.browseEndpoint != null } }
            val show = parts.getOrNull(showAt)?.firstOrNull { it.navigationEndpoint?.browseEndpoint != null }
            // The part just before the show, unlinked. Not by PageHelper.isCount, which takes "2d ago" for a count.
            val date = parts.getOrNull(showAt - 1)?.takeIf { part -> part.isNotEmpty() && part.all { it.navigationEndpoint == null } }.text()
            return SongItem(
                id = renderer.playlistItemData?.videoId ?: return null,
                title = renderer.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text ?: return null,
                artists = listOfNotNull(show?.let { Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId) }),
                album = null,
                duration = null,
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                explicit = renderer.badges?.any { it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE" } == true,
                musicVideoType = renderer.musicVideoType ?: MUSIC_VIDEO_TYPE_PODCAST_EPISODE,
                published = date,
            )
        }
    }
}

data class PodcastContinuationPage(
    val episodes: List<PodcastEpisode>,
    val continuation: String?,
)

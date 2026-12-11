package com.zionhuang.innertube.pages

import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.MusicCardShelfRenderer
import com.zionhuang.innertube.models.MusicResponsiveListItemRenderer
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.models.clean
import com.zionhuang.innertube.models.musicVideoType
import com.zionhuang.innertube.models.splitBySeparator
import com.zionhuang.innertube.utils.parseTime

data class SearchSummary(
    val title: String,
    val items: List<YTItem>,
) {
    companion object {
        /** The titles YouTube.searchSummary gives the rows of a flat answer, by kind; a titled shelf keeps YouTube's own. */
        const val SONGS = "Songs"
        const val VIDEOS = "Videos"
        const val EPISODES = "Episodes"
    }
}

data class SearchSummaryPage(
    val summaries: List<SearchSummary>,
) {
    companion object {
        /**
         * The top result of a search: the card's own item, which YouTube leaves out of the rows under it. So it is
         * kept whenever the card says what it is and its name, even with a part missing: no picture where expected,
         * no artist where expected, no Shuffle or Mix button. Each of those used to drop it, and the card's few
         * extras then stood in its place: "Thunderstruck" on his S25U (11 Dec 2026) opened on T.N.T., one of them,
         * and AC/DC's Thunderstruck was nowhere. A playlist's card had its title only in a header, which the flat
         * answer has none of ("breakcore bangers", 9 Dec), so every playlist on top was dropped.
         */
        fun fromMusicCardShelfRenderer(renderer: MusicCardShelfRenderer): YTItem? {
            val subtitle = renderer.subtitle.runs?.splitBySeparator()
            // Where a tap on the card goes, which its title links to as well.
            val onTap = renderer.onTap.takeIf { it.watchEndpoint != null || it.browseEndpoint != null }
                ?: renderer.title.runs?.firstOrNull()?.navigationEndpoint
                ?: return null
            val thumbnail = renderer.thumbnail.let {
                it.musicThumbnailRenderer ?: it.croppedSquareThumbnailRenderer ?: it.musicAnimatedThumbnailRenderer?.backupRenderer
            }?.getThumbnailUrl()
            return when {
                onTap.watchEndpoint != null -> {
                    val id = onTap.watchEndpoint.videoId ?: return null
                    SongItem(
                        musicVideoType = onTap.watchEndpoint.musicVideoType,
                        id = id,
                        title = renderer.title.runs?.firstOrNull()?.text ?: return null,
                        artists = PageHelper.artistsIn(subtitle?.getOrNull(1))?.takeIf { it.isNotEmpty() }
                            ?: PageHelper.artists(renderer.subtitle.runs),
                        album = subtitle?.getOrNull(2)?.firstOrNull()?.takeIf { it.navigationEndpoint?.browseEndpoint != null }?.let {
                            Album(
                                name = it.text,
                                id = it.navigationEndpoint?.browseEndpoint?.browseId!!
                            )
                        },
                        duration = subtitle?.lastOrNull()?.firstOrNull()?.text?.parseTime(),
                        // The video's own picture when the card's is in no form read here.
                        thumbnail = thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                        explicit = renderer.subtitleBadges?.find {
                            it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                        } != null
                    )
                }

                onTap.browseEndpoint?.isArtistEndpoint == true -> {
                    ArtistItem(
                        id = onTap.browseEndpoint.browseId,
                        title = renderer.title.runs?.firstOrNull()?.text ?: return null,
                        thumbnail = thumbnail,
                        shuffleEndpoint = renderer.buttons
                            .find { it.buttonRenderer.icon?.iconType == "MUSIC_SHUFFLE" }
                            ?.buttonRenderer?.command?.watchPlaylistEndpoint,
                        radioEndpoint = renderer.buttons
                            .find { it.buttonRenderer.icon?.iconType == "MIX" }
                            ?.buttonRenderer?.command?.watchPlaylistEndpoint,
                    )
                }

                onTap.browseEndpoint?.isAlbumEndpoint == true -> {
                    AlbumItem(
                        browseId = onTap.browseEndpoint.browseId,
                        playlistId = renderer.buttons.firstNotNullOfOrNull { it.buttonRenderer.command?.anyWatchEndpoint?.playlistId }
                            ?: return null,
                        title = renderer.title.runs?.firstOrNull()?.text ?: return null,
                        artists = PageHelper.artistsIn(subtitle?.getOrNull(1)),
                        year = null,
                        thumbnail = thumbnail ?: return null,
                        explicit = renderer.subtitleBadges?.find {
                            it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                        } != null
                    )
                }

                onTap.browseEndpoint?.isPlaylistEndpoint == true -> {
                    PlaylistItem(
                        id = onTap.browseEndpoint.browseId.removePrefix("VL"),
                        title = renderer.title.runs?.joinToString(separator = "") { it.text }?.takeIf { it.isNotEmpty() }
                            ?: renderer.header?.musicCardShelfHeaderBasicRenderer?.title?.runs?.joinToString(separator = "") { it.text }
                            ?: return null,
                        // Who made it, as a song's artist is read: "Playlist • giovana".
                        author = PageHelper.artistsIn(subtitle?.getOrNull(1))?.firstOrNull(),
                        songCountText = null,
                        thumbnail = thumbnail,
                        playEndpoint = renderer.buttons.find { it.buttonRenderer.icon?.iconType == "PLAY_ARROW" }
                            ?.buttonRenderer?.command?.watchPlaylistEndpoint,
                        shuffleEndpoint = renderer.buttons.find { it.buttonRenderer.icon?.iconType == "MUSIC_SHUFFLE" }
                            ?.buttonRenderer?.command?.watchPlaylistEndpoint,
                        radioEndpoint = null
                    )
                }

                else -> null
            }
        }

        /** A song's length as YouTube writes it: 3:22, or 1:02:45. */
        private val LENGTH = Regex("\\d{1,2}(:\\d{2}){1,2}")

        /**
         * @param cardArtist the artist a top result card is about, for the songs listed under it.
         *   Those rows leave the artist out because the card already names it, so their second
         *   column is only "Song • 5:38". With the type label cleaned off, the length was all that
         *   was left in the artist's place, and every one read "5:38 • 5:38" (seen 25 Sep).
         * @param labelled whether the row's second column starts with the kind of thing it is
         *   ("Song • rivoices"), as a search result's does. A list shelf on Home (Quick picks)
         *   has none: "rivoices • 6.5M plays". There the first part, unlinked, was taken for that
         *   label and dropped, and the play count after it stood where the artist goes: "Bad
         *   Times" by "70M plays" (19 Nov 2026), "soulless (Slowed)" by "6.5M plays" (2 Dec).
         */
        fun fromMusicResponsiveListItemRenderer(
            renderer: MusicResponsiveListItemRenderer,
            cardArtist: Artist? = null,
            labelled: Boolean = true,
        ): YTItem? {
            val secondaryLine = renderer.flexColumns.getOrNull(1)
                ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.splitBySeparator()
                ?: return null
            val thirdLine = renderer.flexColumns.getOrNull(2)
                ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.splitBySeparator()
                ?: emptyList()
            val listRun = (secondaryLine + thirdLine).let { if (labelled) it.clean() else it }
            return when {
                renderer.isSong -> {
                    val first = listRun.getOrNull(0)
                    val noArtist = first != null && first.size == 1 && first[0].navigationEndpoint == null &&
                        LENGTH.matches(first[0].text.trim())
                    val episode = renderer.isPodcastEpisode
                    SongItem(
                        musicVideoType = renderer.musicVideoType,
                        id = renderer.playlistItemData?.videoId ?: return null,
                        title = renderer.flexColumns.firstOrNull()
                            ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                            ?.firstOrNull()?.text ?: return null,
                        artists = when {
                            // The show, not the date that comes first and read as the artist.
                            episode -> listRun.drop(1).flatten().filter { it.navigationEndpoint?.browseEndpoint != null }.take(1).map {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            }
                            noArtist -> listOfNotNull(cardArtist)
                            else -> PageHelper.artistsIn(first) ?: return null
                        },
                        // The part after the artist, past a count: on Home the count comes first ("rivoices • 6.5M plays").
                        album = listRun.drop(1).firstOrNull { !PageHelper.isCount(it) }?.firstOrNull()?.takeIf { !episode && it.navigationEndpoint?.browseEndpoint != null }?.let {
                            Album(
                                name = it.text,
                                id = it.navigationEndpoint?.browseEndpoint?.browseId!!
                            )
                        },
                        duration = secondaryLine.lastOrNull()?.firstOrNull()?.text?.parseTime(),
                        thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                        explicit = renderer.badges?.find {
                            it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                        } != null
                    )
                }

                renderer.isArtist -> {
                    ArtistItem(
                        id = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null,
                        title = renderer.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text ?: return null,
                        thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                        shuffleEndpoint = renderer.menu?.menuRenderer?.items
                            ?.find { it.menuNavigationItemRenderer?.icon?.iconType == "MUSIC_SHUFFLE" }
                            ?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint ?: return null,
                        radioEndpoint = renderer.menu.menuRenderer.items
                            .find { it.menuNavigationItemRenderer?.icon?.iconType == "MIX" }
                            ?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint ?: return null
                    )
                }

                renderer.isAlbum -> {
                    AlbumItem(
                        browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null,
                        playlistId = renderer.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchPlaylistEndpoint?.playlistId ?: return null,
                        title = renderer.flexColumns.firstOrNull()
                            ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                            ?.firstOrNull()?.text ?: return null,
                        artists = PageHelper.artistsIn(secondaryLine.getOrNull(1)) ?: return null,
                        year = secondaryLine.getOrNull(2)?.firstOrNull()?.text?.toIntOrNull(),
                        thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                        explicit = renderer.badges?.find {
                            it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                        } != null
                    )
                }

                renderer.isPlaylist -> {
                    PlaylistItem(
                        id = renderer.navigationEndpoint?.browseEndpoint?.browseId?.removePrefix("VL") ?: return null,
                        title = renderer.flexColumns.firstOrNull()
                            ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                            ?.firstOrNull()?.text ?: return null,
                        author = secondaryLine.getOrNull(1)?.firstOrNull()?.let {
                            Artist(
                                name = it.text,
                                id = it.navigationEndpoint?.browseEndpoint?.browseId
                            )
                        } ?: return null,
                        songCountText = renderer.flexColumns.getOrNull(1)
                            ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                            ?.lastOrNull()?.text ?: return null,
                        thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                        playEndpoint = renderer.overlay?.musicItemThumbnailOverlayRenderer?.content
                            ?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchPlaylistEndpoint ?: return null,
                        shuffleEndpoint = renderer.menu?.menuRenderer?.items
                            ?.find { it.menuNavigationItemRenderer?.icon?.iconType == "MUSIC_SHUFFLE" }
                            ?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint ?: return null,
                        radioEndpoint = renderer.menu.menuRenderer.items
                            .find { it.menuNavigationItemRenderer?.icon?.iconType == "MIX" }
                            ?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint ?: return null
                    )
                }

                else -> null
            }
        }
    }
}

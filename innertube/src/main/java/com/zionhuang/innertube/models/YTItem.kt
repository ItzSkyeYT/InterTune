package com.zionhuang.innertube.models

sealed class YTItem {
    abstract val id: String
    abstract val title: String
    abstract val thumbnail: String?
    abstract val explicit: Boolean
    abstract val shareLink: String
}

data class Artist(
    val name: String,
    val id: String?,
)

data class Album(
    val name: String,
    val id: String,
)

data class SongItem(
    override val id: String,
    override val title: String,
    val artists: List<Artist>,
    val album: Album? = null,
    val duration: Int? = null,
    override val thumbnail: String,
    override val explicit: Boolean = false,
    val endpoint: WatchEndpoint? = null,
    val setVideoId: String? = null,
    /**
     * What YouTube says the song is: an album's audio track (MUSIC_VIDEO_TYPE_ATV), a music video
     * (OMV), an upload (UGC) or an episode. Null where the list it came from does not say.
     */
    val musicVideoType: String? = null,
    /**
     * When a podcast episode came out, in YouTube's own words in the app's language ("2d ago", "Jul 27",
     * "15 avr."). Null for a song, and for an episode where the list it came from does not say.
     */
    val published: String? = null,
) : YTItem() {
    override val shareLink: String
        get() = "https://music.youtube.com/watch?v=$id"

    private val saysEpisode: Boolean
        get() = musicVideoType == WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_PODCAST_EPISODE

    /**
     * A podcast episode, by the video type YouTube's lists give it (not by the "Episode" label, which is in the listener's
     * language), unless it is credited to an artist's or a channel's page (UC...): an episode belongs to its show. The
     * lists call many nightcore, slowed and sped up uploads episodes, which the player then plays as videos: 41 such
     * songs looked at on 14 Dec 2026, none with a show, and 14 real episodes, all with one.
     */
    val isEpisode: Boolean
        get() = saysEpisode && artists.none { it.id?.startsWith("UC") == true }

    /** A music video or an upload, not an album's audio track. Unknown counts as a song. */
    val isVideoSong: Boolean
        get() = musicVideoType == WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_OMV ||
            musicVideoType == WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_UGC ||
            (saysEpisode && !isEpisode)
}

data class AlbumItem(
    val browseId: String,
    val playlistId: String,
    override val id: String = browseId,
    override val title: String,
    val artists: List<Artist>?,
    val year: Int? = null,
    override val thumbnail: String,
    override val explicit: Boolean = false,
) : YTItem() {
    override val shareLink: String
        get() = "https://music.youtube.com/playlist?list=$playlistId"
}

data class PlaylistItem(
    override val id: String,
    override val title: String,
    val author: Artist?,
    val songCountText: String?,
    override val thumbnail: String?,
    val playEndpoint: WatchEndpoint?,
    val shuffleEndpoint: WatchEndpoint?,
    val radioEndpoint: WatchEndpoint?,
    val isEditable: Boolean = false,
    /**
     * A podcast (a show) rather than a list of songs. To YouTube it is a playlist, with the same id
     * and the same Save to library, so it stays one here; its page is the podcast's, not the playlist's.
     */
    val podcast: Boolean = false,
) : YTItem() {
    override val explicit: Boolean
        get() = false
    override val shareLink: String
        get() = "https://music.youtube.com/playlist?list=$id"
}

data class ArtistItem(
    override val id: String,
    override val title: String,
    override val thumbnail: String?,
    val channelId: String? = null,
    val playEndpoint: WatchEndpoint? = null,
    val shuffleEndpoint: WatchEndpoint?,
    val radioEndpoint: WatchEndpoint?,
) : YTItem() {
    override val explicit: Boolean
        get() = false
    override val shareLink: String
        get() = "https://music.youtube.com/channel/$id"
}

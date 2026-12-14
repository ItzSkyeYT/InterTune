package com.zionhuang.innertube.models

import kotlinx.serialization.Serializable

/**
 * One episode on a podcast's page: the cover, the title, "111K views • 3d ago", the show notes and
 * the length ("24 min", or "1 hr 16 min"), as the page's list draws them. The episode plays from
 * [onTap]'s watch endpoint. Only the fields the app reads; YouTube sends many more.
 */
@Serializable
data class MusicMultiRowListItemRenderer(
    val title: Runs? = null,
    val subtitle: Runs? = null,
    val description: Runs? = null,
    val thumbnail: ThumbnailRenderer? = null,
    val onTap: NavigationEndpoint? = null,
    val playbackProgress: PlaybackProgress? = null,
) {
    @Serializable
    data class PlaybackProgress(
        val musicPlaybackProgressRenderer: MusicPlaybackProgressRenderer? = null,
    ) {
        /** YouTube's own progress is the account's and is not read: only the episode's length, as it writes it. */
        @Serializable
        data class MusicPlaybackProgressRenderer(
            val durationText: Runs? = null,
        )
    }
}

package com.dd3boh.outertune.playback.queues

import com.dd3boh.outertune.models.MediaMetadata

class ListQueue(
    override val playlistId: String? = null,
    val title: String? = null,
    val items: List<MediaMetadata>,
    override val startShuffled: Boolean = false,
    val startIndex: Int = 0,
    /**
     * Where the song at [startIndex] starts, in ms, read only when the list is played resuming (QueueStart): a link's Play
     * from 1:30 does. A play from the top ignores it (the Living blur sample passes one without resuming).
     */
    val position: Long = 0L,
    /**
     * The library playlist this queue is started from, for Mix (Unreleased.AUTOMIX_EDITOR): that
     * playlist's switch decides whether the queue mixes. Not [playlistId], which marks a radio.
     */
    val mixPlaylistId: String? = null,
    /** The song at [startIndex] was picked out of the list: see [Queue.songPicked]. */
    override val songPicked: Boolean = false,
    /**
     * The list this queue is started from, for Smart Shuffle (Unreleased.SMART_SHUFFLE): one of SmartShuffle's keys, a
     * playlist, Liked songs, an album or a list from YouTube, whose plus keeps a song in it. Null for any other start,
     * which gets no third step of the shuffle button. Passed only with the flag on.
     */
    val smartList: String? = null,
) : Queue {
    override val preloadItem: MediaMetadata? = null
    override suspend fun getInitialStatus() = Queue.Status(title, items, startIndex, position)
    override fun hasNextPage(): Boolean = false
    override suspend fun nextPage() = throw UnsupportedOperationException()
}

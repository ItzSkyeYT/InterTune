package com.dd3boh.outertune.playback.queues

import com.dd3boh.outertune.models.MediaMetadata

class ListQueue(
    override val playlistId: String? = null,
    val title: String? = null,
    val items: List<MediaMetadata>,
    override val startShuffled: Boolean = false,
    val startIndex: Int = 0,
    /** Where the song at [startIndex] starts, in ms, when the list is played resuming (QueueStart): a link's time. */
    val position: Long = 0L,
    /**
     * The library playlist this queue is started from, for Mix (Unreleased.AUTOMIX_EDITOR): that
     * playlist's switch decides whether the queue mixes. Not [playlistId], which marks a radio.
     */
    val mixPlaylistId: String? = null,
    /** The song at [startIndex] was picked out of the list: see [Queue.songPicked]. */
    override val songPicked: Boolean = false,
) : Queue {
    override val preloadItem: MediaMetadata? = null
    override suspend fun getInitialStatus() = Queue.Status(title, items, startIndex, position)
    override fun hasNextPage(): Boolean = false
    override suspend fun nextPage() = throw UnsupportedOperationException()
}

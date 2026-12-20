package com.dd3boh.outertune.models

import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.fastSumBy
import androidx.media3.common.C
import com.dd3boh.outertune.constants.PlayOrigin

/**
 * @param title Queue title (and UID)
 * @param queue List of media items
 */
data class MultiQueueObject(
    val id: Long,
    var title: String,
    /**
     * The order of songs are dynamic. This should not be accessed from outside QueueBoard.
     */
    val queue: MutableList<MediaMetadata>,
    var shuffled: Boolean = false,
    var queuePos: Int = -1, // position of current song
    var lastSongPos: Long = C.TIME_UNSET,
    var index: Int, // order of queue
    /**
     * Song id to start watch endpoint
     */
    var playlistId: String? = null,
    /** A PlayOrigin code: how this queue was started. */
    var origin: Int = 0,
    var originSlot: Int = -1,
    /** False when the listener has asked that this queue not teach the engine. */
    var learn: Boolean = true,
    /** The current run: one play of this queue from the tap that started it. */
    var runId: Long = 0,
) {

    /**
     * The data class's own equals, field for field, but for one thing: songs not read yet
     * (SavedSongs) are the same only as themselves, and are never read to be compared. The list of
     * queues is compared that way at each of its changes (the player's sheet and the queue sheet keep
     * it as a key), and after a board built again a queue held as a plain list on one side would have
     * the other side's songs read for it, on the main thread, every saved queue in turn.
     *
     * A field added to the class goes in here and in [hashCode] too (SavedSongsTest counts them).
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MultiQueueObject) return false
        return id == other.id && title == other.title && sameSongs(queue, other.queue) && shuffled == other.shuffled &&
            queuePos == other.queuePos && lastSongPos == other.lastSongPos && index == other.index &&
            playlistId == other.playlistId && origin == other.origin && originSlot == other.originSlot &&
            learn == other.learn && runId == other.runId
    }

    /** The data class's own, every field; songs not read yet stand for themselves alone (SavedSongs.hashCode). */
    override fun hashCode(): Int {
        var h = id.hashCode()
        h = 31 * h + title.hashCode()
        h = 31 * h + queue.hashCode()
        h = 31 * h + shuffled.hashCode()
        h = 31 * h + queuePos
        h = 31 * h + lastSongPos.hashCode()
        h = 31 * h + index
        h = 31 * h + (playlistId?.hashCode() ?: 0)
        h = 31 * h + origin
        h = 31 * h + originSlot
        h = 31 * h + learn.hashCode()
        h = 31 * h + runId.hashCode()
        return h
    }

    private fun sameSongs(a: MutableList<MediaMetadata>, b: MutableList<MediaMetadata>): Boolean {
        if (a === b) return true
        if ((a is SavedSongs && !a.isRead) || (b is SavedSongs && !b.isRead)) return false
        return a == b
    }

    /**
     * A queue made by hand says where it began, and starts a run of its own. Add to queue, then
     * Create queue or a queue from the list, builds the queue with QueueBoard.addQueue and loads it
     * into the player without going through playQueue, so it used to keep origin 0 and every
     * listen from it read "not recorded". A queue saved before origins were kept says nothing
     * either, and picking it by hand is where it begins now. A queue that already says where it
     * began keeps that, and a null [origin] changes nothing.
     *
     * It does not mark the listener's choice as playQueue does (MusicService.userChoicePending), and
     * does not need to: loading another queue reaches the player as a playlist change, which starts
     * the autoplay depth again on its own (AutoplayDepth.next). A queue that loads under the song
     * already playing makes no transition at all, so a mark set there would wait for the next one and
     * count the song that plays on after it as chosen.
     */
    fun startedByHand(origin: PlayOrigin?, now: Long) {
        if (origin == null || this.origin != PlayOrigin.UNKNOWN.code) return
        this.origin = origin.code
        runId = now
    }

    /**
     * Retrieve the current queue in list form, with shuffle state taken in account
     *
     * @return A copy of the Metadata list
     */
    fun getCurrentQueueShuffled(): MutableList<MediaMetadata> {
        return if (shuffled) {
            val shuffledQueue = ArrayList<MediaMetadata>()
            shuffledQueue.addAll(queue)
            shuffledQueue.sortBy { it.shuffleIndex }
            shuffledQueue
        } else {
            queue
        }
    }

    /**
     * The songs' ids in the queue's own order, shuffle aside: the playlist's order for a queue
     * started from one. A copy, for Crossfade's rule (AutomixController).
     */
    fun songIds(): List<String> = queue.map { it.id }

    /**
     * Retrieve the song at current position in the queue
     */
    fun getCurrentSong(): MediaMetadata? {
        validateQueuePos()
        return queue[queuePos]
    }

    /**
     * Retrieve a song given a song ID. Returns null if no song is found.
     *
     * Read only, and null rather than a throw: it is called off the main thread (the player's
     * loader at every open, the song cache, the cast server) while the main thread may be removing
     * a song. Through getCurrentSong it used to repair the queue's place in passing, which in that
     * moment switched the shuffle off and moved the queue to its start, and a list shrinking under
     * the read threw, which failed that song's load.
     *
     * Null as well for a saved queue whose songs have not been read (SavedSongs), and they are not
     * read for it: the player has never held that queue, and its callers then go by the song's own
     * row, as for a song not in the queue. A read on the loader's thread would hold it on the database.
     */
    fun findSong(mediaId: String): MediaMetadata? = runCatching {
        val songs = songsIfRead() ?: return@runCatching null
        songs.getOrNull(queuePos)?.takeIf { it.id == mediaId } ?: songs.fastFirstOrNull { it.id == mediaId }
    }.getOrNull()

    /**
     * Whether this queue's songs are in memory: false for a saved queue whose songs have not been
     * read yet (SavedSongs). They are read the first time anything asks for them.
     */
    val songsRead: Boolean get() = queue.let { it !is SavedSongs || it.isRead }

    /** The songs as they are in memory; null for a saved queue whose songs have not been read. Reads nothing. */
    private fun songsIfRead(): List<MediaMetadata>? = queue.let { if (it is SavedSongs) it.readOrNull() else it }

    /**
     * The song at [queuePos] in the stored order, as the queue stands: a place out of range is not
     * repaired, and gives null. Null too for a saved queue whose songs have not been read, which the
     * player has never held. Reads nothing.
     */
    fun songAtPlaceIfRead(): MediaMetadata? = songsIfRead()?.getOrNull(queuePos)

    /**
     * Returns the index of current queue position considering shuffle state
     */
    fun getQueuePosShuffled(): Int {
        validateQueuePos()
        return if (shuffled) {
            queue[queuePos].shuffleIndex
        } else {
            queuePos
        }
    }

    fun setCurrentQueuePos(index: Int) {
        // An index that names no song here is left out rather than stored. It comes from a list
        // the player holds that is not this queue, such as one a car started, and stored it read
        // as corruption later: validateQueuePos then threw the shuffle away, and shuffling read
        // past the end of the list.
        if (index !in queue.indices) return
        if (getQueuePosShuffled() != index) {

            /**
             * queuePos will always track the index of the song in the unsorted queue, *even* if queue is shuffled.
             * To get the real queuePos of the song, look at the shuffleIndex value that equals the index provided
             */
            val newQueuePos = if (shuffled) {
                queue.indexOfFirst { it.shuffleIndex == index }
            } else {
                index
            }

            if (newQueuePos >= 0) queuePos = newQueuePos
        }
    }

    fun validateQueuePos() {
        if (queuePos < 0 || queuePos >= queue.size) { // I don't even...
            // possible issues with migrating some queues, notably from 0.7.4 to newer versions. Reset shuffle parts
            queue.fastForEachIndexed { index, s -> s.shuffleIndex = index }
            shuffled = false
            queuePos = 0
        }
    }

    /**
     * Retrieve the total duration of all songs
     *
     * @return Duration in seconds
     */
    fun getDuration(): Int {
        return queue.fastSumBy {
            it.duration // seconds
        }
    }

    /**
     * Get the length of the queue
     */
    fun getSize() = queue.size

    /**
     * The number of songs as the list of queues shows it: for a saved queue whose songs have not
     * been read (SavedSongs), the count saved, without reading them. What decides goes by [getSize],
     * which reads them: the count saved can be more than the songs left, when a song deleted from the
     * library took its queue rows with it.
     */
    fun shownSize(): Int = queue.let { if (it is SavedSongs && !it.isRead) it.savedSize else it.size }

    /** [getDuration] as the list of queues shows it, without reading the songs: as [shownSize]. */
    fun shownDuration(): Int = queue.let { if (it is SavedSongs && !it.isRead) it.savedDuration else getDuration() }

    /**
     * This queue with its own copy of the song list, for a save that runs on another thread while
     * the player keeps changing the queue. Take it on the thread that changes the queue.
     *
     * The songs are copied too, not only the list: QueueBoard renumbers their shuffleIndex in
     * place when one is removed, and a save still writing shared songs could store the new
     * numbers against the old order, which restores as a shuffle with gaps or repeats.
     */
    fun snapshot() = copy(queue = songsSnapshot())

    /** The song list alone, copied the same way, for a save that reads the rest when it runs. */
    fun songsSnapshot(): MutableList<MediaMetadata> = queue.mapTo(ArrayList(queue.size)) { it.copy() }

    fun replaceAll(mediaList: List<MediaMetadata>) {
        queue.clear()
        queue.addAll(mediaList)
    }

    /**
     * Shuffles the play order (each song's shuffleIndex; the stored order stays as it is) and turns
     * [shuffled] on. With [keepCurrent] the current song goes first and every other song is
     * shuffled after it: shuffle pressed while a song plays, or a song picked out of a list while
     * shuffle is on. Without it any song can come first, and that one becomes the current song,
     * from its start: a list's Shuffle button. [order] is the new place of each stored song in play
     * order, a shuffle of 0 until the size unless a test gives one.
     *
     * QueueBoard.shuffle's own steps, moved here so that a test can hold them (QueueShuffleTest):
     * the board needs a live MusicService.
     */
    fun shufflePlayOrder(keepCurrent: Boolean, order: List<Int> = queue.indices.shuffled()) {
        if (queue.isEmpty()) return
        // A stale position read past the end of the list here and crashed the app.
        validateQueuePos()
        val currentSong = queue[queuePos]
        queue.fastForEachIndexed { index, s -> s.shuffleIndex = order[index] }
        if (keepCurrent) {
            val first = queue.find { it.shuffleIndex == 0 }
            if (first != null && currentSong != first) {
                currentSong.shuffleIndex = first.shuffleIndex.also { first.shuffleIndex = currentSong.shuffleIndex }
            }
            queuePos = queue.indexOf(currentSong)
        } else {
            queuePos = queue.indexOf(queue.fastFirstOrNull { it.shuffleIndex == 0 })
            lastSongPos = C.TIME_UNSET
        }
        shuffled = true
    }

    /**
     * [songs] in place of every song this queue holds, as a list played afresh: in the list's order
     * from the song at [startIndex], or, when [shuffled], in a shuffled order that begins with that
     * song when [startFirst] (a song picked out of a list while shuffle is on) and with any song
     * otherwise (a list's Shuffle button).
     *
     * In the list's order whatever this queue was before. Replacing the songs used to keep the old
     * flag, so a list started again under the title of a queue that had been shuffled played in the
     * list's order with shuffle showing on, which is what issue #42 reported, and the next press of
     * the button turned shuffle "off" over an order that had never been shuffled.
     */
    fun refill(songs: List<MediaMetadata>, startIndex: Int, shuffled: Boolean, startFirst: Boolean = false) {
        songs.fastForEachIndexed { index, s -> s.shuffleIndex = index }
        replaceAll(songs)
        queuePos = startIndex
        this.shuffled = false
        if (shuffled) shufflePlayOrder(keepCurrent = startFirst)
    }

    /**
     * Takes [songs] out of this queue, wherever they stand, and keeps [queuePos] on the current song,
     * which is never taken. The very objects, not songs equal to them: a song put in with Play next
     * can be in the list as well, and only the one put in goes. Returns whether any was taken.
     */
    fun takeOut(songs: Collection<MediaMetadata>): Boolean {
        var any = false
        for (song in songs) {
            val at = getCurrentQueueShuffled().indexOfFirst { it === song }
            val current = getQueuePosShuffled()
            if (at < 0 || at == current) continue
            if (removeAtPlayIndex(at, current)) any = true
        }
        return any
    }

    /**
     * The current song moved in the queue's own order, shuffle aside, to right after [after] (the very object), or to
     * the start when that is null or not in the queue; the play order of a shuffled queue does not change. Smart
     * Shuffle going off on one of its songs (SmartShuffle.off): once shuffle is off, that song plays on and the list
     * goes on in its own order from [after], where a song put in while shuffled waited at the end of it.
     */
    fun parkAfter(after: MediaMetadata?) {
        if (queue.isEmpty()) return
        validateQueuePos()
        val song = queue.removeAt(queuePos)
        val at = if (after == null) 0 else queue.indexOfFirst { it === after } + 1
        queue.add(at, song)
        queuePos = at
    }

    /**
     * The place in play order straight after the current song, which is where Play next inserts.
     *
     * [playerIndex] is the player's currentMediaItemIndex, or null while the player holds nothing.
     * After a restart the saved queue only goes into the player on play, and an empty player
     * reports index 0 whatever song the queue is on, so going by it put the songs behind the
     * queue's first song instead of after the restored one. This queue's own position is the one
     * to go by then.
     */
    fun playNextIndex(playerIndex: Int?): Int = (playerIndex ?: getQueuePosShuffled()) + 1

    /**
     * Inserts [songs] at [index] in play order (the shuffled play order when [shuffled], the
     * stored order otherwise), and keeps [queuePos] naming the same current song. An index past
     * the end appends. The queue gets copies of [songs], each with its own uid, unless [copy] is
     * false: then the very objects go in, for a caller that hands the player the same ones and has
     * made sure none of them is in the queue already.
     */
    fun insertAtPlayIndex(index: Int, songs: List<MediaMetadata>, copy: Boolean = true) {
        val listPos = index.coerceIn(0, getSize())

        // Copies, because a caller can hand back songs this queue already holds: Play next on songs
        // selected in the queue sheet before play, or Add to queue on the song playing, with this
        // queue chosen. The same object then sat in the queue twice. Numbering it for its new place
        // moved the song rather than adding it again in a shuffled queue, and the queue sheet, which
        // keys its rows on the song, closed the app on two rows with the same key.
        val added = if (copy) songs.map { it.copy(composeUidWorkaround = Math.random()) } else songs

        // Everything from that place on in play order moves along to make room.
        if (shuffled) {
            val songsAfter = getCurrentQueueShuffled()
            songsAfter.subList(listPos, songsAfter.size).forEach {
                it.shuffleIndex += added.size
            }
        }

        added.fastForEachIndexed { i, s -> s.shuffleIndex = listPos + i }

        if (shuffled) {
            // A shuffled queue keeps new songs at the end of its stored order and places them in
            // play order through shuffleIndex alone, so the current song keeps its stored index
            // and queuePos still names it. queuePos used to be moved on as well, by the number of
            // songs added, on top of the shift the current song's shuffleIndex had just had. That
            // named a song further down the play order, and when no song held the doubled index
            // the lookup threw and the app closed.
            queue.addAll(added)
        } else {
            queue.addAll(listPos, added)
            // Inserting at or before the current song pushes it along the stored order.
            if (getQueuePosShuffled() >= listPos) {
                queuePos += added.size
            }
        }
    }

    /**
     * Puts [song] in the place of the song at [index] in play order, the songs around it where they
     * were and [queuePos] on the same current song, which itself is never replaced. [song] goes in
     * as it is, not a copy, so the player can be handed the very object the queue holds (the
     * adaptive queue's edits check both sides by its uid). Returns whether it was done.
     */
    fun replaceAtPlayIndex(index: Int, song: MediaMetadata, currentPlayIndex: Int): Boolean {
        if (index !in queue.indices || index == getQueuePosShuffled()) return false
        if (!removeAtPlayIndex(index, currentPlayIndex)) return false
        insertAtPlayIndex(index, listOf(song), copy = false)
        return true
    }

    /**
     * Removes the song at [index] in play order (the shuffled play order when [shuffled], the
     * stored order otherwise), and keeps [queuePos] naming the same current song afterward.
     *
     * [currentPlayIndex] is the player's currentMediaItemIndex. It is consulted only when the
     * playing song itself is removed.
     *
     * When that song is the one removed, [lastSongPos] goes with it: the song that follows starts
     * from its top.
     *
     * Returns whether a song was removed. An index that names no song removes nothing. As with
     * every read of the position, a queuePos that is already out of range is repaired first
     * (validateQueuePos), which turns shuffle off.
     */
    fun removeAtPlayIndex(index: Int, currentPlayIndex: Int): Boolean {
        var newQueuePos = getQueuePosShuffled()
        // The lookup gives the removed song's stored index. Compared with queuePos, which is
        // still the playing song's stored index at this point, it says whether the playing song
        // survived and where it now sits. A removed slot before it shifts it down by one, a later
        // one leaves it alone, and removing the playing song itself needs a new one picked below.
        val removedStoredIndex = if (shuffled) {
            queue.indexOfFirst { it.shuffleIndex == index }
        } else if (index in queue.indices) {
            index
        } else {
            -1
        }
        if (removedStoredIndex < 0) return false
        queue.removeAt(removedStoredIndex)

        getCurrentQueueShuffled().fastForEachIndexed { i, s -> s.shuffleIndex = i }

        if (removedStoredIndex < queuePos) {
            // A song stored before the current one's own slot left: that slot shifted down by one.
            queuePos--
        } else if (removedStoredIndex > queuePos) {
            // Nothing before the current song's own stored slot moved.
        } else {
            // The playing song itself was removed. After renumbering, the song that followed it
            // sits at index, which is where the player moves too. The clamp below covers removing
            // the last one.
            //
            // The resume point was the removed song's. A queue the player holds has it dropped by
            // the player's own change of song (ResumePoint.afterTransition); a queue the player
            // holds nothing of, the saved one before play after a restart, has no such change, and
            // the next play would start the song that follows at the removed song's point.
            lastSongPos = C.TIME_UNSET
            if (index < currentPlayIndex) {
                // The player was already past it, out of step with the board.
                newQueuePos--
            }

            if (newQueuePos >= getSize()) {
                newQueuePos = getSize() - 1
            } else if (newQueuePos < 0) {
                newQueuePos = 0
            }
            // queuePos is still the stale pre-removal stored index here, and can be out of range
            // now that the list shrank. Clamp it in place first so the validateQueuePos call
            // inside setCurrentQueuePos sees a valid index and does not reset shuffle before the
            // line below gets to pick the real new position.
            if (queuePos >= queue.size) queuePos = queue.size - 1
            if (queuePos < 0) queuePos = 0
            // newQueuePos is a place in play order, and queuePos indexes the stored order, which
            // a shuffled queue does not play in. Written straight in, it named another song as
            // the current one, and the next Play next or Add to queue restarted that song from 0.
            setCurrentQueuePos(newQueuePos)
        }

        return true
    }
}
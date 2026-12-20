/*
 * Copyright (C) 2025 O⁠ute⁠rTu⁠ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.playback

import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.util.fastForEachIndexed
import androidx.datastore.preferences.core.edit
import androidx.media3.common.C
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.PlayingQueueKey
import com.dd3boh.outertune.constants.QUEUE_DEBUG
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.db.daos.playingQueueAt
import com.dd3boh.outertune.db.entities.QueueEntity
import com.dd3boh.outertune.extensions.currentMetadata
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.extensions.move
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.models.SavedSongs
import com.dd3boh.outertune.utils.ActivityLog
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.PriorityBlockingQueue
import kotlin.math.max
import kotlin.math.min


/**
 * Multiple queues manager. Methods will not automatically (re)load queues into the player unless
 * otherwise explicitly stated.
 */
class QueueBoard(
    private val player: MusicService,
    val masterQueues: SnapshotStateList<MultiQueueObject> = mutableStateListOf(),
    queues: MutableList<MultiQueueObject> = ArrayList(),
    private var maxQueues: Int,
    /** The id of the queue playing (PlayingQueueKey), for the board to start on it. */
    playingId: Long? = null,
) {
    private val TAG = QueueBoard::class.simpleName.toString()

    private var masterIndex = -1 // current queue index, assigned at the end of init
    var detachedHead = false

    init {
        masterQueues.clear()
        if (maxQueues < 0) {
            maxQueues = 1
        }
        if (!queues.isEmpty()) {
            masterQueues.addAll(queuesKept(queues, maxQueues, playingId))
        }
        // One queue per id: two boards built at the same moment on this same shared list could each
        // clear it and add the saved queues, leaving every queue in twice, and the list of queues then
        // crashed on the repeated id (#46).
        val seen = HashSet<Long>()
        masterQueues.retainAll { seen.add(it.id) }
        // Must be computed AFTER masterQueues is filled. As a property initializer this ran first,
        // reading the size before this block cleared and refilled the SAME list instance, because
        // MusicService threads the previous board's list back in. On a cold start that previous
        // board is empty, so the index came out -1 while N queues then loaded, leaving the board
        // pointing at nothing.
        //
        // By its id, not as the last queue: the list keeps the order it is dragged into (move), so
        // a queue dragged below the one playing came back as the one playing.
        masterIndex = playingQueueAt(masterQueues.map { it.id }, playingId)
    }

    /**
     * ========================
     * Data structure management
     * ========================
     */


    /**
     * Regenerate indexes of queues to reflect their position
     */
    private fun regenerateIndexes() {
        masterQueues.fastForEachIndexed { index, q -> q.index = index }
    }

    /**
     * Push this queue to top of the master queue list, and track set this as current queue
     *
     * @param item
     */
    private fun bubbleUp(item: MultiQueueObject) = bubbleUp(masterQueues.indexOf(item))

    /**
     * Push this queue at index to top of the master queue list, and track set this as current queue.
     *
     * @param index
     */
    private fun bubbleUp(index: Int) {
        if (index < 0 || index >= masterQueues.size) {
            Log.w(TAG, "Bubble up index out of bounds")
            return
        }

        val item = masterQueues[index]
        masterQueues.remove(item)
        masterQueues.add(item)
        masterIndex = masterQueues.size - 1

        regenerateIndexes()
        saveAllQueues(masterQueues)
    }

    /**
     * Add a new queue to the QueueBoard, or add to a queue if it exists.
     *
     * Depending on the circumstances, there can be varying behaviour.
     * 1. Queue does not exist: Queue is added as a new queue.
     * 2. Queue exists, and the contents are a perfect match (by songID): Current position (queuePos)
     *      index is updated. Queue itself is not modified.
     * 3. Queue exists, contents are different:
     *      delta is true: Extra items are added to the old queue. Current position is updated.
     *      delta is false: Items are added to the end of the queue, see 4.
     * 4. Items are purely added into the queue: Current position is NOT updated.
     *      When delta is false, this is "add mode". A new "+" suffix queue is spawned if it doesn't
     *      exist, and items are added to the end of the queue. We want queues with titles to represent
     *      the source (title), while the "+" suffix denotes a custom user queue where "anything goes".
     *
     * or add songs to queue it exists (and forceInsert is not true).
     *
     * @param title Title (id) of the queue
     * @param mediaList List of items to add
     * @param player Player object
     * @param shuffled Whether to load a shuffled queue into the player
     * @param forceInsert When mediaList contains one item, force an insert instead of jumping to an
     *      item if it exists
     * @param replace Replace all items in the queue. This overrides forceInsert, delta
     * @param delta Takes not effect if forceInsert is false. Setting this to true will add only new
     *      songs, false will add all songs
     * @param continuationEndpoint An endpoint and continuation separated with \n if this is a queue that supports
     *      continuation, else null
     * @param startIndex Index/position to instantiate the new queue with. This value takes no effect
     * if the queue already exists
     * @param origin Where the queue began, for a queue made by hand outside playQueue: a new one,
     * or one that says nothing yet, takes it, with a run of its own. A queue that already says
     * where it began keeps that. Null for the callers that set it on the queue themselves. With
     * PlayOrigin.QUEUE, the menus' Add to queue, the songs are noted as the listener's ([noteAddedByHand]).
     * @param startFirst With [shuffled]: the song at [startIndex] plays first and the others are
     * shuffled after it, for a song picked out of a list while shuffle is on (QueueStart). Without
     * it a shuffled queue begins on any song, as a list's Shuffle button asks.
     *
     * @return Boolean whether a full reload of player items should be done. In some cases it may be possible to enqueue
     *      without interrupting playback. Currently this is only supported when adding to extension queues
     */
    fun addQueue(
        title: String,
        mediaList: List<MediaMetadata?>,
        shuffled: Boolean = false,
        forceInsert: Boolean = false,
        replace: Boolean = false,
        delta: Boolean = true,
        continuationEndpoint: String? = null,
        startIndex: Int = 0,
        origin: PlayOrigin? = null,
        startFirst: Boolean = false,
    ): MultiQueueObject? {
        if (QUEUE_DEBUG)
            Log.d(
                TAG,
                "Adding to queue \"$title\". medialist size = ${mediaList.size}. forceInsert/replace/delta/startIndex = $forceInsert/$replace/$delta/$startIndex"
            )

        if (mediaList.isEmpty()) {
            return null
        }
        // The menus' Add to queue is the listener's act, whichever branch below takes it: recorded for the 0.14 engine
        // (0.13.5). Nothing else gives this origin to addQueue.
        if (origin == PlayOrigin.QUEUE) ActivityLog.noteAll(player, player.database, mediaList.mapNotNull { it?.id }, SignalKind.ADD_TO_QUEUE)

        val match = masterQueues.firstOrNull { it.title == title } // look for matching queue. Title is uid
        if (match != null) { // found an existing queue
            // Before any branch saves it, so the saved queue says it too.
            match.startedByHand(origin, System.currentTimeMillis())
            // Titles ending in "+​" (u200B) signify a extension queue
            val anyExts = masterQueues.firstOrNull { it.title == match.title + " +\u200B" }
            if (replace) { // force replace
                if (QUEUE_DEBUG)
                    Log.d(TAG, "Adding to queue: Replacing all queue items")

                // In the list's order unless asked to shuffle, whatever the queue was before: see
                // MultiQueueObject.refill.
                match.refill(mediaList.filterNotNull(), startIndex, shuffled, startFirst)
                // A shuffle here went through shuffle(), which also puts the queue on top.
                if (shuffled) bubbleUp(match)

                match.playlistId = continuationEndpoint

                saveQueueSongs(match)
                return match
            }

            // don't add songs to the queue if it's just one EXISTING song AND the new medialist is a subset of what we have
            // UNLESS forced to
            val containsAll = mediaList.all { s -> match.queue.any { s?.id == it.id } } // if is subset
            if (containsAll && match.getSize() == mediaList.size && !forceInsert) { // jump to song, don't add
                if (QUEUE_DEBUG)
                    Log.d(TAG, "Adding to queue: jump only")
                // find the song in existing queue song, track the index to jump to
                val findSong = match.queue.firstOrNull { it.id == mediaList[startIndex]?.id }
                if (findSong != null) {
                    match.queuePos = match.queue.indexOf(findSong)
                    // no need update index in db, onMediaItemTransition() has alread done it
                }
                if (shuffled) {
                    shuffle(match, startFirst, true)
                    match.queuePos = match.queue.indexOf(match.queue.find { it.shuffleIndex == 0 })
                }

                match.playlistId = continuationEndpoint

                saveQueue(match)
                return match
            } else if (delta) {
                if (QUEUE_DEBUG)
                    Log.d(TAG, "Adding to queue: delta additive")

                // Number only the songs being appended, carrying on past the highest shuffle index
                // the queue already holds. This used to renumber the whole incoming list by its own
                // positions and then append the missing songs with those numbers, so in a shuffled
                // queue that had lost a few songs the new ones landed on indexes the remaining songs
                // already held, and the top indexes were left empty. Play order is a sort on these
                // numbers, so the wrong track started, and once playback reached an index nobody
                // held, validateQueuePos took it for corruption and threw the shuffle away. The
                // songs already in the queue keep their numbers: that is the order being heard.
                val newSongs = mediaList.filterNotNull().filter { s -> match.queue.none { s.id == it.id } }
                var nextShuffleIndex = (match.queue.maxOfOrNull { it.shuffleIndex } ?: -1) + 1
                newSongs.forEach { it.shuffleIndex = nextShuffleIndex++ }

                // add only the songs that are not already in the queue
                match.queue.addAll(newSongs)

                // find the song in existing queue song, track the index to jump to
                val findSong = match.queue.firstOrNull { it.id == mediaList[startIndex]?.id }
                if (findSong != null) {
                    match.queuePos = match.queue.indexOf(findSong) // track the index we jumped to
                }
                if (shuffled) {
                    shuffle(match, startFirst, true)
                    match.queuePos = match.queue.indexOf(match.queue.find { it.shuffleIndex == 0 })
                }

                match.playlistId = continuationEndpoint

                saveQueueSongs(match)
                return match
            } else if (match.playlistId != null) {
                // A radio stays a radio. Picked in Add to queue, it used to get the songs at the end
                // of everything it held and lose its continuation, so it stopped topping itself up
                // and keeping up to date, and became a list named after it with a "+". The songs go
                // where the swipe's add to the end puts them now: after the listener's own songs
                // ahead and before the radio's (MusicService.addToQueue).
                if (QUEUE_DEBUG)
                    Log.d(TAG, "Adding to queue: into a radio")
                player.addToQueue(match, mediaList.filterNotNull())
                return match
            } else if (match.title.endsWith("+\u200B") || anyExts != null) { // this queue is an already an extension queue
                if (QUEUE_DEBUG)
                    Log.d(TAG, "Adding to queue: extension queue additive")
                // add items to existing queue unconditionally
                if (anyExts != null) {
                    noteAddedByHand(anyExts, mediaList, origin)
                    addSongsToQueue(anyExts, Int.MAX_VALUE, mediaList.filterNotNull(), saveToDb = false)
                    if (shuffled) {
                        shuffle(anyExts, false, true)
                        anyExts.queuePos = anyExts.queue.indexOf(anyExts.queue.find { it.shuffleIndex == 0 })
                        anyExts.playlistId = continuationEndpoint
                    }
                } else {
                    noteAddedByHand(match, mediaList, origin)
                    addSongsToQueue(match, Int.MAX_VALUE, mediaList.filterNotNull(), saveToDb = false)
                    if (shuffled) {
                        shuffle(match, false, true)
                        match.queuePos = match.queue.indexOf(match.queue.find { it.shuffleIndex == 0 })
                        match.playlistId = continuationEndpoint
                    }
                }

                match.playlistId = continuationEndpoint

                // rewrite queue
                saveQueueSongs(anyExts ?: match)

                return match
            } else { // make new extension queue
                if (QUEUE_DEBUG)
                    Log.d(TAG, "Adding to queue: extension queue rename + extension queue additive")
                // add items to existing queue unconditionally
                noteAddedByHand(match, mediaList, origin)
                addSongsToQueue(match, Int.MAX_VALUE, mediaList.filterNotNull(), saveToDb = false)
                if (shuffled) {
                    shuffle(match, false, true)
                    match.queuePos = match.queue.indexOf(match.queue.find { it.shuffleIndex == 0 })
                }

                match.title = "${match.title} +\u200B"
                match.playlistId = continuationEndpoint

                // rewrite queue
                saveQueueSongs(match)

                return match
            }
        } else {
            // add entirely new queue
            // Precondition(s): radio queues never include local songs
            if (masterQueues.size >= maxQueues) {
                deleteQueue(masterQueues.first())
            }
            val q = ArrayList(mediaList.filterNotNull())
            q.fastForEachIndexed { index, s ->
                s?.shuffleIndex = index
            }

            val newQueue = MultiQueueObject(
                QueueEntity.generateQueueId(),
                title,
                q,
                false,
                startIndex,
                -1,
                masterQueues.size,
                continuationEndpoint
            )
            newQueue.startedByHand(origin, System.currentTimeMillis())
            // In the run it has just been given, which its first song makes current.
            noteAddedByHand(newQueue, q, origin)
            masterQueues.add(newQueue)
            if (shuffled) {
                shuffle(masterQueues.size - 1, startFirst, true)
                newQueue.queuePos = newQueue.queue.indexOf(newQueue.queue.find { it.shuffleIndex == 0 })
            }

            saveQueueSongs(newQueue)
            return newQueue
        }
    }


    /**
     * [mediaList] went into [q] with a menu's Add to queue, [origin] PlayOrigin.QUEUE: the songs are
     * the listener's, noted so in [q]'s run before they load (MusicService.notePutInByHand). Nothing
     * for addQueue's other callers, playQueue's starts and the car's lists, which pass no origin. A
     * radio picked there goes through MusicService.addToQueue, which notes them itself.
     */
    private fun noteAddedByHand(q: MultiQueueObject, mediaList: List<MediaMetadata?>, origin: PlayOrigin?) {
        if (origin == PlayOrigin.QUEUE) player.notePutInByHand(q, mediaList.mapNotNull { it?.id })
    }

    /**
     * Add songs to end of CURRENT QUEUE & update it in the player
     */
    fun enqueueEnd(mediaList: List<MediaMetadata>) {
        getCurrentQueue()?.let {
            addSongsToQueue(it, Int.MAX_VALUE, mediaList)
        }
    }

    /**
     * Add songs to queue object & update it in the player, given an index to insert at
     */
    fun addSongsToQueue(
        q: MultiQueueObject,
        pos: Int,
        mediaList: List<MediaMetadata>,
        saveToDb: Boolean = true,
    ) {
        Log.d(TAG, "Inserting at position: $pos")

        // The index bookkeeping lives on MultiQueueObject so it can be unit tested, as with
        // removeSong: see QueueBoardAddSongsTest.
        q.insertAtPlayIndex(pos, mediaList)

        // Only into a player that already holds something. After a restart the player stays empty
        // until play is pressed, and the play button loads the saved queue from where its song
        // stopped. Loading it here instead started that song from the top and saved the queue
        // that way, so the point where it had stopped was lost for good.
        if (player.activePlayer.currentMediaItem != null) {
            setCurrQueue(q, false)
        } else {
            player.unloadedQueueChanged.value += 1
        }

        if (saveToDb) {
            saveQueueSongs(q)
        }

    }

    /**
     * [songs] put into [q] right after the song it starts on, in play order, while [q] is still to
     * be loaded (QueueStart, between addQueue and setCurrQueue): nothing is asked of the player,
     * which gets them with the rest of the queue. Saved. Returns the copies the queue now holds.
     */
    fun putInAfterStart(q: MultiQueueObject, songs: List<MediaMetadata>): List<MediaMetadata> {
        if (songs.isEmpty()) return emptyList()
        val at = q.playNextIndex(null)
        q.insertAtPlayIndex(at, songs)
        saveQueueSongs(q)
        return q.getCurrentQueueShuffled().subList(at, at + songs.size).toList()
    }

    /**
     * [songs], the very objects, taken out of [q], a queue the player is not playing, while it is
     * still on the board: one dropped meanwhile is not saved back. Saved.
     */
    fun takeOut(q: MultiQueueObject, songs: List<MediaMetadata>) {
        if (masterQueues.none { it === q }) return
        if (q.takeOut(songs)) saveQueueSongs(q)
    }

    /**
     * Removes song from the current queue
     *
     * @param index Index of item
     */
    fun removeCurrentQueueSong(index: Int): Boolean {
        val q = getCurrentQueue()
        if (q == null) {
            return false
        }
        return removeSong(q, index)
    }


    /**
     * Removes song from the queue
     *
     * @param item Queue
     * @param index Index of item
     */
    fun removeSong(item: MultiQueueObject, index: Int): Boolean {
        // The bookkeeping (renumbering shuffleIndex, keeping queuePos on the current song or
        // falling back to a play-order neighbour when the current song itself was removed) lives
        // on MultiQueueObject: this class needs a live MusicService to construct, so it cannot be
        // unit tested directly, while MultiQueueObject.removeAtPlayIndex can be, and is, in
        // QueueBoardRemoveSongTest.
        val removed = item.removeAtPlayIndex(index, player.activePlayer.currentMediaItemIndex)
        if (removed) saveQueueSongs(item)
        return removed
    }

    /**
     * [song] put back into [q] at [pos] in play order, where a removal from the queue sheet took it out
     * and Undo brings it back (ui/player/QueueUndo). Saved. The player is the caller's to hand the copy
     * returned here, the one the queue now holds, so that both hold the same song; nothing is loaded
     * again, and the queue's place stays on the song it was on (insertAtPlayIndex).
     */
    fun putBack(q: MultiQueueObject, pos: Int, song: MediaMetadata): MediaMetadata {
        val at = pos.coerceIn(0, q.getSize())
        q.insertAtPlayIndex(at, listOf(song))
        saveQueueSongs(q)
        return q.getCurrentQueueShuffled()[at]
    }

    /**
     * The adaptive queue's edits to the current queue in one go: each replaces, takes out or puts in
     * songs at a place in play order, after checking that the board and the player both hold the
     * song the plan was made for (its uid, composeUidWorkaround). The player is edited item by item,
     * so nothing reloads and the song playing never moves; the queue is saved once at the end, where
     * removing song by song saved it once a song.
     *
     * Board first, then the player, as a removal from the queue sheet does. A player call that
     * throws has its board edit undone and ends the pass there: a board and a player out of step
     * write the player's place into the board at the next song change, and the next load of the
     * queue then starts the wrong song. Places before [notBefore], the end of the locked head worked
     * out again now, are never edited. Main thread. Returns what was done, the songs put in as the
     * queue holds them.
     */
    fun applyAdaptive(q: MultiQueueObject, edits: List<AdaptiveEdit>, notBefore: Int): List<AdaptiveEdit> {
        val exo = player.activePlayer
        val done = applyAdaptiveEdits(q, object : EditablePlayer {
            override fun uidAt(index: Int) = runCatching { exo.getMediaItemAt(index).metadata?.composeUidWorkaround }.getOrNull()
            override fun replace(index: Int, song: MediaMetadata) = exo.replaceMediaItem(index, song.toMediaItem())
            override fun remove(index: Int) = exo.removeMediaItem(index)
            override fun add(index: Int, songs: List<MediaMetadata>) = exo.addMediaItems(index, songs.map { it.toMediaItem() })
        }, edits, notBefore, exo.currentMediaItemIndex) { line, e -> if (e == null) Log.d(TAG, line) else Log.w(TAG, line, e) }
        if (done.isNotEmpty()) saveQueueSongs(q)
        return done
    }

    /**
     * Deletes a queue
     *
     * @param item
     */
    fun deleteQueue(item: MultiQueueObject): Int {
        if (QUEUE_DEBUG)
            Log.d(TAG, "DELETING QUEUE ${item.title}")

        val match = masterQueues.firstOrNull { it.title == item.title }
        if (match != null) {
            val deleted = masterQueues.indexOf(match)
            masterQueues.remove(match)
            masterIndex = masterIndexAfterDelete(deleted, masterIndex, masterQueues.size)
            // The queue playing may have been this one: the queue current now is noted instead.
            notePlaying()
            // And it is the one loaded next: its songs read now, on the lane, when they are not yet.
            getCurrentQueue()?.takeIf { !it.songsRead }?.let { next ->
                coroutineScope.launch {
                    runCatching { (next.queue as? SavedSongs)?.readNow() }.onFailure { Log.w(TAG, "Could not read the songs of queue ${next.title} ahead", it) }
                }
            }

            // In line with the saves (see saveDispatcher): a save of this queue asked for before
            // the delete, still waiting its turn, would otherwise put the row back after it.
            coroutineScope.launch {
                player.database.deleteQueue(match.id)
            }
        } else {
            Log.w(TAG, "Cannot find queue to delete: ${item.title}")
        }

        return masterQueues.size
    }

    /**
     * [q], a queue deleted when the last of its songs were taken out by hand (the queue sheet's dropIfEmptied), back
     * on the board holding them again: that removal's Undo. Saved again as a queue added is, made current and loaded
     * into the player on the song it was on, from where it was in it (setCurrQueue); the caller says whether it plays.
     * Not when the board holds a queue of its id or title again, or has no room left for it. Main thread. Returns
     * whether it came back.
     */
    fun bringBack(q: MultiQueueObject): Boolean {
        if (q.queue.isEmpty() || masterQueues.size >= maxQueues) return false
        if (masterQueues.any { it.id == q.id || it.title == q.title }) return false
        masterQueues.add(q)
        regenerateIndexes()
        // In line with the saves, after the delete that took it (see saveDispatcher).
        saveQueueSongs(q)
        setCurrQueue(q)
        return true
    }


    /**
     * Un-shuffles current queue
     *
     * @return New current position tracker
     */
    fun unShuffleCurrent() = unShuffle(masterIndex)

    /**
     * Un-shuffles a queue
     *
     * @return New current position tracker
     */
    fun unShuffle(index: Int): Int {
        val item = masterQueues.getOrNull(index) ?: return 0
        if (item.shuffled) {
            if (QUEUE_DEBUG)
                Log.d(TAG, "Un-shuffling queue ${item.title}")

            item.shuffled = false
        }
        saveQueueSongs(item)
        bubbleUp(item)
        return item.queuePos
    }

    /**
     * Shuffles current queue
     */
    fun shuffleCurrent(preserveCurrent: Boolean = true, bypassSaveToDb: Boolean = false) =
        shuffle(masterIndex, preserveCurrent, bypassSaveToDb)


    /**
     * Shuffles a queue
     *
     * If shuffle is enabled, it will pull from the shuffled queue, if shuffle is not enabled, it pulls from the
     * un-shuffled queue
     *
     * @param index
     * @param preserveCurrent True will push the currently playing song to the top of the queue. False will
     *      fully shuffle everything.
     * @param bypassSaveToDb By default, the queue will be saved after shuffling. In some cases it may be necessary
     *      to avoid this behaviour
     *
     * @return New current position tracker
     */
    fun shuffle(
        q: MultiQueueObject,
        preserveCurrent: Boolean = true,
        bypassSaveToDb: Boolean = false
    ) = shuffle(masterQueues.indexOf(q), preserveCurrent, bypassSaveToDb)

    /**
     * Shuffles a queue
     *
     * If shuffle is enabled, it will pull from the shuffled queue, if shuffle is not enabled, it pulls from the
     * un-shuffled queue
     *
     * @param index
     * @param preserveCurrent True will push the currently playing song to the top of the queue. False will
     *      fully shuffle everything.
     * @param bypassSaveToDb By default, the queue will be saved after shuffling. In some cases it may be necessary
     *      to avoid this behaviour
     *
     * @return New current position tracker
     */
    fun shuffle(
        index: Int,
        preserveCurrent: Boolean = true,
        bypassSaveToDb: Boolean = false
    ): Int {
        val item = masterQueues.getOrNull(index) ?: return 0
        if (item.queue.isEmpty()) return 0
        if (QUEUE_DEBUG)
            Log.d(TAG, "Shuffling queue ${item.title}")

        // shuffle & push the current song to top if requested to
        item.shufflePlayOrder(keepCurrent = preserveCurrent)

        if (!bypassSaveToDb) {
            saveQueueSongs(item)
        }
        bubbleUp(item)
        return item.queuePos
    }

    /**
     * Move a queue in masterQueues
     *
     * @param fromIndex Song to move
     * @param toIndex Destination
     *
     * @return New current position tracker
     */
    fun move(fromIndex: Int, toIndex: Int) {
        // update current position only if the move will affect it
        if (masterIndex >= min(fromIndex, toIndex) && masterIndex <= max(fromIndex, toIndex)) {
            if (fromIndex == masterIndex) {
                masterIndex = toIndex
            } else if (masterIndex == toIndex) {
                if (masterIndex < fromIndex) {
                    masterIndex++
                } else {
                    masterIndex--
                }
            } else if (toIndex > masterIndex) {
                masterIndex--
            } else {
                masterIndex++
            }
        }

        masterQueues.move(fromIndex, toIndex)
        regenerateIndexes()
        saveAllQueues(masterQueues)
    }


    /**
     * Move a song in the current queue
     *
     * @param fromIndex Song to move
     * @param toIndex Destination
     * @param currentMediaItemIndex Index of now playing song
     *
     * @return New current position tracker
     */
    fun moveSong(fromIndex: Int, toIndex: Int) =
        getCurrentQueue()?.let { moveSong(it, fromIndex, toIndex) }

    /**
     * Move a song, given a queue.
     *
     * @param queue Queue to operate on
     * @param fromIndex Song to move
     * @param toIndex Destination
     *
     * @return New current position tracker
     */
    private fun moveSong(
        queue: MultiQueueObject,
        fromIndex: Int,
        toIndex: Int,
    ): Int {
        // No index while the player holds nothing: before play after a restart, when the queue
        // sheet moves songs in the stored queue. The player's index then reads 0.
        val playerIndex = player.activePlayer.takeIf { it.mediaItemCount > 0 }?.currentMediaItemIndex
        val newQueuePos = moveInPlayOrder(queue, fromIndex, toIndex, playerIndex)

        saveQueueSongs(queue)

        if (QUEUE_DEBUG)
            Log.d(TAG, "Moved item from $fromIndex to $toIndex, the queue's place is now $newQueuePos")
        return newQueuePos
    }


    /**
     * =================
     * Player management
     * =================
     */

    /**
     * Get all copy of all queues
     */
    fun getAllQueues() = masterQueues.toImmutableList()


    /**
     * Get the index of the current queue
     */
    fun getMasterIndex() = masterIndex

    /**
     * Retrieve the current queue
     *
     * @return Queue object (entire object)
     */
    fun getCurrentQueue(): MultiQueueObject? {
        if (masterQueues.isEmpty()) {
            return null
        }
        // This used to repair the index and then still return null, so the first caller after a
        // bad index got nothing even though real queues existed, and only the second call worked.
        // That is what turned a stale index into a queue that would not load until you tapped
        // play twice.
        if (masterIndex !in masterQueues.indices) {
            Log.w(TAG, "masterIndex $masterIndex out of bounds (size ${masterQueues.size}), resetting")
            masterIndex = masterQueues.size - 1
        }
        return masterQueues[masterIndex]
    }

    fun renameQueue(queue: MultiQueueObject, newName: String) {
        val found = masterQueues.any { it == queue }
        if (found) {
            val oldIndex = masterQueues.indexOf(queue)
            val q = masterQueues.removeAt(oldIndex)
            masterQueues.add(oldIndex, q.copy(title = newName))

            if (QUEUE_DEBUG)
                Log.d(TAG, "Renamed queue from \"${queue.title}\" to \"$newName\"")
        }
    }

    /**
     * Load a queue into the media player
     *
     * @param index Index of queue
     * @param shouldResume Set to true for the player should resume playing at the current song's last save position or
     * false to start from the beginning.
     * @return New current position tracker
     */
    fun setCurrQueue(index: Int, shouldResume: Boolean = true): MultiQueueObject? {
        return try {
            val q = masterQueues[index]
            setCurrQueue(q, shouldResume)
            return q
        } catch (e: IndexOutOfBoundsException) {
            null
        }
    }

    /**
     * The current queue made to start again from its first song when it had played to its end
     * (ResumePoint.playFrom), for Play on an empty player, before the queue is loaded into it. True when it was.
     */
    fun startOverIfEnded(): Boolean {
        val q = getCurrentQueue()?.takeIf { it.queue.isNotEmpty() } ?: return false
        val songs = q.getCurrentQueueShuffled()
        val at = q.getQueuePosShuffled()
        val start = ResumePoint.playFrom(at, songs.size, q.lastSongPos, songs.getOrNull(at)?.duration ?: 0)
        if (start == at to q.lastSongPos) return false
        Log.i(TAG, "Queue ${q.title} had played to its end: Play starts it again from its first song")
        q.setCurrentQueuePos(start.first)
        q.lastSongPos = start.second
        return true
    }

    /**
     * Load the current queue into the media player
     *
     * @param shouldResume Set to true for the player should resume playing at the current song's last save position or
     * false to start from the beginning.
     * @return New current position tracker
     */
    fun setCurrQueue(shouldResume: Boolean = true): MultiQueueObject? {
        val q = getCurrentQueue()
        setCurrQueue(q, shouldResume)
        return q
    }

    /**
     * Load a queue into the media player. This should ran exclusively on the main thread.
     *
     * @param item Queue object
     * @param shouldResume Set to true for the player should resume playing at the current song's last save position or
     * false to start from the beginning.
     * @param origin For a queue picked by hand in the queue sheet, a choice made now: the same
     * rule as addQueue's, so a queue that says nothing yet takes it, with a run of its own, and one
     * that already says where it began keeps that. Null when the caller is not picking a queue.
     * @return New current position tracker
     */
    fun setCurrQueue(item: MultiQueueObject?, shouldResume: Boolean = true, origin: PlayOrigin? = null): Int? {
        Log.d(
            TAG,
            "Loading queue ${item?.title ?: "null"} into player. Shuffle state = ${item?.shuffled}"
        )

        if (item == null || item.queue.isEmpty()) {
            player.activePlayer.setMediaItems(ArrayList())
            return null
        }
        // Before the songs load, since their first transition reads the queue's origin, and
        // before bubbleUp, which saves every queue, so the saved one says it too.
        item.startedByHand(origin, System.currentTimeMillis())

        // I have no idea why this value gets reset to 0 by the end... but ig this works
        val queuePos = item.getQueuePosShuffled()
        val lastSongPos = if (shouldResume) item.lastSongPos else C.TIME_UNSET
        val realQueuePos = item.queuePos
        masterIndex = masterQueues.indexOf(item)

        val mediaItems: MutableList<MediaMetadata> = item.getCurrentQueueShuffled()

        Log.d(
            TAG, "Setting current queue. in bounds: ${queuePos >= 0 && queuePos < mediaItems.size}, " +
                    "queuePos: $queuePos, real queuePos: ${realQueuePos}, lastSongPos: $lastSongPos" +
                    "ids: ${player.activePlayer.currentMetadata?.id}, ${mediaItems[queuePos].id}"
        )
        /**
         * current playing == jump target, do seamlessly
         */
        val seamlessSupported = (queuePos < mediaItems.size)
                && player.activePlayer.currentMetadata?.id == mediaItems[queuePos].id
        if (seamlessSupported) {
            Log.d(TAG, "Trying seamless queue switch. Is first song?: ${queuePos == 0}")
            val playerIndex = player.activePlayer.currentMediaItemIndex

            if (queuePos == 0) {
                val playerItemCount = player.activePlayer.mediaItemCount
                // player.activePlayer.replaceMediaItems seems to stop playback so we
                // remove all songs except the currently playing one and then add the list of new items
                if (playerIndex < playerItemCount - 1) {
                    player.activePlayer.removeMediaItems(playerIndex + 1, playerItemCount)
                }
                if (playerIndex > 0) {
                    player.activePlayer.removeMediaItems(0, playerIndex)
                }
                // add all songs except the first one since it is already present and playing
                player.activePlayer.addMediaItems(mediaItems.drop(1).map { it.toMediaItem() })
            } else {
                // replace items up to current playing, then replace items after current
                player.activePlayer.replaceMediaItems(
                    0, playerIndex,
                    mediaItems.subList(0, queuePos).map { it.toMediaItem() })
                player.activePlayer.replaceMediaItems(
                    queuePos + 1, Int.MAX_VALUE,
                    mediaItems.subList(queuePos + 1, mediaItems.size).map { it.toMediaItem() })
            }
        } else {
            Log.d(TAG, "Seamless is not supported. Loading songs in directly")
            player.activePlayer.setMediaItems(mediaItems.map { it.toMediaItem() }, queuePos, lastSongPos)
        }

        bubbleUp(item)
        if (player.activePlayer.shuffleModeEnabled != item.shuffled) {
            player.activePlayer.shuffleModeEnabled = item.shuffled
        }
        // A queue loaded under the song already playing makes no transition, and a radio becomes
        // one only here, once its full queue replaces the queue of one: the fold follows at once,
        // and the song goes on in the queue's run (Start radio on the song playing).
        if (seamlessSupported) player.carriedOnInto(item)
        player.refreshAdaptiveTail()
        return queuePos
    }

    /**
     * Make a queue current without loading it into the player, for a list that someone else is
     * about to hand the player: Android Auto, or any controller that plays by id.
     *
     * addQueue never makes a queue current. The app's own play paths do that when they load the
     * queue, but these lists reach the player through media3, so the board went on calling the old
     * queue current. Every song change then wrote the car's position into that queue, radio topped
     * it up and reloaded it over the car's music, and shuffle swapped the car's music for it.
     */
    fun setCurrQueueWithoutLoading(item: MultiQueueObject) = bubbleUp(item)

    /**
     * [q]'s songs read now when they are not yet (SavedSongs), on the save lane and off the main
     * thread, for a caller that knows they come next: a queue tapped in the list of queues, one
     * picked in Add to queue, a start of that title (QueueStart). Without it the first look at them
     * reads them there and then, on the main thread. A read that fails is logged and left for that
     * first look to try again.
     */
    suspend fun songsReady(q: MultiQueueObject?) {
        val songs = q?.queue as? SavedSongs ?: return
        if (songs.isRead) return
        try {
            withContext(saveDispatcher + onLane.asContextElement(true)) { songs.readNow() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the songs of queue ${q?.title} ahead", e)
        }
    }

    /** [songsReady] for the queue of [title] and its own queue of songs added ("$title +"), which addQueue adds to. */
    suspend fun songsReady(title: String) {
        songsReady(masterQueues.firstOrNull { it.title == title })
        songsReady(masterQueues.firstOrNull { it.title == "$title +\u200B" })
    }

    /**
     * The queue that is current once [item] is deleted (deleteQueue): the one current now, or when
     * [item] is that one, the one that takes its place. For its songs to be read before the delete.
     */
    fun queueAfterDeleting(item: MultiQueueObject): MultiQueueObject? {
        val deleted = masterQueues.indexOfFirst { it.title == item.title }
        if (deleted < 0) return getCurrentQueue()
        val after = masterQueues.filterIndexed { i, _ -> i != deleted }
        return after.getOrNull(masterIndexAfterDelete(deleted, masterIndex, after.size))
    }

    /**
     * The current queue loaded into the player as setCurrQueue() loads it, once its songs are read:
     * at once when they are, and otherwise after they are read off the main thread, on [scope], unless
     * another queue was made current meanwhile. Only for a player that holds nothing meanwhile: a
     * queue emptied by hand, deleted with its last song (the queue sheet's dropIfEmptied).
     */
    fun setCurrQueueWhenRead(scope: CoroutineScope) {
        val next = getCurrentQueue()
        if (next == null || next.songsRead) {
            setCurrQueue()
            return
        }
        scope.launch(Dispatchers.Main.immediate) {
            songsReady(next)
            if (getCurrentQueue() === next) setCurrQueue()
        }
    }

    /**
     * Update the current position index of the current queue
     *
     * @param index
     */
    fun setCurrQueuePosIndex(index: Int) {
        getCurrentQueue()?.let {
            it.setCurrentQueuePos(index)
            saveQueue(it)
        }
    }


    /**
     * ========================
     * Database sync management
     * ========================
     */

    class PriorityJob(val priority: Int, val job: Job) : Comparable<PriorityJob> {
        override fun compareTo(other: PriorityJob): Int = this.priority - other.priority
    }

    // Filled on the player's thread and walked by databaseDispatcher on IO, so lists that take both
    // at once: a plain PriorityQueue's last() threw ConcurrentModificationException when a save came
    // in during the walk (a shuffle saves the songs), and the app closed with the shuffle unsaved
    // (#236). This one's walk goes over a copy, and its adds and clears hold its own lock.
    val queueEntity = PriorityBlockingQueue<PriorityJob>()
    val queueSongMap = PriorityBlockingQueue<PriorityJob>()
    var jobActive = Mutex()
    // One save at a time, in the order they were asked for: see saveDispatcher.
    val coroutineScope = CoroutineScope(saveDispatcher + saveFailed + onLane.asContextElement(true))

    /**
     * Execute the most recent save request, with a 5 second delay from function call
     */
    private suspend fun databaseDispatcher() {
        Log.d(TAG, "Starting database save task")
        if (jobActive.isLocked) {
            Log.d(TAG, "Database save task is already active, aborting")
            return
        }

        jobActive.withLock {
            while (queueEntity.isNotEmpty() || queueSongMap.isNotEmpty()) {
                // A suspending wait, not runBlocking around one. This is already a suspend function
                // running on the IO dispatcher, and the runBlocking parked one of its threads for
                // the full five seconds on every pass.
                //
                // The wait does not debounce anything, and that is known. Every save job below is
                // launched with CoroutineStart.DEFAULT, so it has already reached the database by
                // the time this picks one and calls start() on it. Making them LAZY looks like the
                // obvious repair but would lose saves: saveQueueSongs for two different queues
                // share one list and only one of them would run, last() walks heap order so a
                // saveAllQueues at priority -1 sits at the front and loses to an older job, a save
                // that lands just as this loop exits is stranded because its own dispatcher sees
                // the lock and returns, shutdown() clears whatever is still waiting, and a process
                // killed inside the five seconds takes the pending save with it. Saving at once is
                // the safe behaviour until this is rebuilt as a real per-queue coalescer.
                delay(5000L)
                Log.d(TAG, "Running database save task")

                // saving songs nukes the queue entity in the process, about it shouldn't matter since are same queue object
                if (!queueSongMap.isEmpty()) {
                    queueSongMap.last().job.start()
                    queueSongMap.clear()
                    continue
                }

                if (!queueEntity.isEmpty()) {
                    queueEntity.last().job.start()
                    queueEntity.clear()
                    continue
                }
            }
        }
        Log.d(TAG, "Exiting database save task")
    }

    fun shutdown() {
        queueSongMap.clear()
        queueEntity.clear()
    }

    private fun saveQueueSongs(mq: MultiQueueObject) {
        // A saved queue whose songs were never read has none to write: its rows are its songs
        // (SavedSongs). Its row alone, or the save would read every song to write it back as it is.
        if (!mq.songsRead) return saveQueue(mq)
        if (player.persistentQueue) {
            // The songs are copied here, on the player's thread: the save walks the list on IO, and
            // the live list shrinking under it crashed with an index past its end (24 Sep). Only
            // the songs. The position is read when the save runs, as before, or a save that lands
            // after a quicker position update would write the older position back over it.
            val songs = mq.songsSnapshot()
            queueSongMap.add(
                PriorityJob(
                    0,
                    coroutineScope.launch(start = CoroutineStart.DEFAULT) {
                        player.database.saveQueue(mq.copy(queue = songs))
                    }
                )
            )
            CoroutineScope(Dispatchers.IO + saveFailed).launch {
                databaseDispatcher()
            }
        }
    }

    /**
     * Whether this queue teaches the recommendation engine.
     *
     * Applied backwards as well as forwards: the listens this queue has already produced are
     * marked too, so a one-off queue, the party playlist, the songs put on for someone else, can be
     * pulled out after the fact rather than only before anyone thought of it. The flag lives on
     * the queue, so it survives a restart and covers everything the queue goes on to play.
     */
    fun setQueueLearns(mq: MultiQueueObject, learn: Boolean) {
        mq.learn = learn
        saveQueue(mq)
        player.database.query {
            runCatching { setQueueLearns(mq.id, learn) }
                .onFailure { Log.w(TAG, "Could not update learn flag on listens", it) }
        }
    }

    private fun saveQueue(mq: MultiQueueObject) {
        // Held rather than fetched. setCurrQueuePosIndex calls this on the application looper
        // every time the current position changes, which is every song, and the guard used to be
        // a blocking read of the preferences file.
        if (player.persistentQueue) {
            queueEntity.add(
                PriorityJob(
                    0,
                    coroutineScope.launch(start = CoroutineStart.DEFAULT) {
                        player.database.updateQueue(mq)
                    }
                )
            )
            CoroutineScope(Dispatchers.IO + saveFailed).launch {
                databaseDispatcher()
            }
        }
    }

    /**
     * Notes the queue playing by its id (PlayingQueueKey), which the next start goes by: the list
     * keeps the order it is dragged into, so the last queue in it need not be the one playing. Only
     * when it changed, on the save scope, whose handler logs a write that fails (a full phone). Not
     * with Persistent queue off, which saves no queue either.
     */
    private fun notePlaying() {
        if (!player.persistentQueue) return
        val id = masterQueues.getOrNull(masterIndex)?.id ?: return
        if (player.dataStore[PlayingQueueKey] == id) return
        coroutineScope.launch { player.dataStore.edit { it[PlayingQueueKey] = id } }
    }

    private fun saveAllQueues(mq: MutableList<MultiQueueObject>) {
        if (player.persistentQueue) {
            // First, so it is under way before the save of the list: a start that finds the new
            // order has to find the queue playing noted with it.
            notePlaying()
            // The list is copied here, on the player's thread, as saveQueueSongs copies the songs.
            // The save walks it on IO, and bubbleUp moving a queue to the top in the meantime threw
            // ConcurrentModificationException there: a shuffle followed by loading the queue does
            // two bubbleUps in a row.
            val queues = queuesToSave(mq)
            queueEntity.add(
                // we select most recent task, therefore "lowest" numeric priority at the end of the list == "highest" priority
                PriorityJob(
                    -1,
                    coroutineScope.launch(start = CoroutineStart.DEFAULT) {
                        player.database.updateAllQueues(queues)
                    }
                )
            )
            CoroutineScope(Dispatchers.IO + saveFailed).launch {
                databaseDispatcher()
            }
        }
    }

    companion object {

        /**
         * Runs the queue saves one at a time, in the order they were asked for, and deletes with
         * them.
         *
         * saveAllQueues hands its save the list as it was when it was called, so saves have to land
         * in that order: one that ran late would write an older order of the queues back, or
         * delete the row of a queue added after it was taken. The same goes for the songs
         * saveQueueSongs copies, and a save that landed after a delete would put the queue back.
         * Shared by every board, since initQueue replaces the board while the old one's saves may
         * still be running.
         */
        private val saveDispatcher = Dispatchers.IO.limitedParallelism(1)

        /** True on a thread while it runs a job of the save lane: see [readOnLane]. */
        private val onLane = ThreadLocal<Boolean>()

        /**
         * [read], the read of a saved queue's songs (SavedSongs, through QueueDao.readQueue), on the
         * save lane, the caller waiting for it: after every save already asked for, so that a queue a
         * board built again (Max queues, a scan) reads is the one the old board's last save wrote, and
         * one read at a time, so that a second read of the same queue finds it done. Asked on the lane
         * itself, as a save or a read ahead does, it runs at once: waiting for the lane there would wait
         * for ever. Asked on the main thread it is said in the log, since that is a path [songsReady] does
         * not cover yet.
         */
        fun readOnLane(read: () -> Unit) {
            if (onLane.get() == true) return read()
            if (Looper.myLooper() == Looper.getMainLooper()) {
                Log.w("QueueBoard", "A saved queue's songs read on the main thread", Throwable("asked here"))
            }
            runBlocking(saveDispatcher + onLane.asContextElement(true)) { read() }
        }

        /**
         * A save or delete that fails (a full phone fails them all) is logged: on a scope with no
         * handler it would end the app.
         */
        private val saveFailed = CoroutineExceptionHandler { _, e -> Log.e("QueueBoard", "Saving the queues failed", e) }
    }

}

/** The player's half of the adaptive queue's edits, as QueueBoard.applyAdaptive drives it. */
internal interface EditablePlayer {
    /** The uid (composeUidWorkaround) of the song the player holds at [index], null for none. */
    fun uidAt(index: Int): Double?
    fun replace(index: Int, song: MediaMetadata)
    fun remove(index: Int)
    fun add(index: Int, songs: List<MediaMetadata>)
}

/**
 * [edits] made to [q] and to [player] in step (QueueBoard.applyAdaptive): replacements and songs
 * taken out from the highest place down, so none moves a place still to be edited, then the songs
 * put in. Each is checked first: at or after [notBefore] and past [current], and each side holding
 * the song it was planned for there, or the song just before the place where songs go in, by its
 * own uid. Board first, then the player; when the player refuses, the board edit is undone and
 * nothing more is done. Returns what was done, with the songs put in as the queue holds them.
 * [log] hears each edit left out or refused.
 */
internal fun applyAdaptiveEdits(
    q: MultiQueueObject,
    player: EditablePlayer,
    edits: List<AdaptiveEdit>,
    notBefore: Int,
    current: Int,
    log: (String, Throwable?) -> Unit = { _, _ -> },
): List<AdaptiveEdit> {
    val done = ArrayList<AdaptiveEdit>()
    fun holds(i: Int, uid: Double, playerUid: Double) =
        q.getCurrentQueueShuffled().getOrNull(i)?.composeUidWorkaround == uid && player.uidAt(i) == playerUid
    for (edit in edits.filter { it !is AdaptiveEdit.Insert }.sortedByDescending { it.index }) {
        if (edit.index < notBefore || edit.index <= current) {
            log("Adaptive queue: abandoned (edit #${edit.index} is in the locked head now)", null)
            continue
        }
        when (edit) {
            is AdaptiveEdit.Replace -> {
                if (!holds(edit.index, edit.uid, edit.playerUid)) { log("Adaptive queue: abandoned (edit #${edit.index} moved)", null); continue }
                val before = q.getCurrentQueueShuffled()[edit.index]
                val song = edit.song.copy(composeUidWorkaround = Math.random())
                if (!q.replaceAtPlayIndex(edit.index, song, current)) continue
                try {
                    player.replace(edit.index, song)
                } catch (e: Exception) {
                    q.replaceAtPlayIndex(edit.index, before, current)
                    log("Adaptive queue: the player would not take a replacement, the pass stops here", e)
                    return done
                }
                done += edit.copy(song = song)
            }
            is AdaptiveEdit.Drop -> {
                if (!holds(edit.index, edit.uid, edit.playerUid)) { log("Adaptive queue: abandoned (edit #${edit.index} moved)", null); continue }
                val before = q.getCurrentQueueShuffled()[edit.index]
                if (!q.removeAtPlayIndex(edit.index, current)) continue
                try {
                    player.remove(edit.index)
                } catch (e: Exception) {
                    q.insertAtPlayIndex(edit.index, listOf(before), copy = false)
                    log("Adaptive queue: the player would not let a song go, the pass stops here", e)
                    return done
                }
                done += edit
            }
            is AdaptiveEdit.Insert -> {}
        }
    }
    for (edit in edits.filterIsInstance<AdaptiveEdit.Insert>()) {
        val at = edit.index
        // Put in after the song the plan saw before that place, and nowhere else.
        if (at < notBefore || at <= current || !holds(at - 1, edit.afterUid, edit.afterPlayerUid)) {
            log("Adaptive queue: abandoned (the place for #$at moved)", null)
            continue
        }
        q.insertAtPlayIndex(at, edit.songs)
        val added = q.getCurrentQueueShuffled().subList(at, at + edit.songs.size).toList()
        try {
            player.add(at, added)
        } catch (e: Exception) {
            repeat(added.size) { q.removeAtPlayIndex(at, current) }
            log("Adaptive queue: the player would not take the new songs, the pass stops here", e)
            return done
        }
        done += edit.copy(songs = added)
    }
    return done
}

/**
 * One edit of the adaptive queue to the current queue, at [index] in play order. The uids are the
 * songs' composeUidWorkaround as the plan saw them, the board's and the player's. The two are
 * usually one: the player's items carry the board's own MediaMetadata objects. Not after the board
 * is read again from the database while a song plays (MusicService.initQueue, after a scan or a new
 * Max queues), which makes every song a new object with a new uid while the player keeps its own
 * until the queue next loads: checked against one uid, every edit then failed for most of a radio.
 * So each side is checked against its own. See QueueBoard.applyAdaptive.
 */
sealed interface AdaptiveEdit {
    val index: Int

    /** [song] in place of the song with [uid] on the board and [playerUid] in the player. */
    data class Replace(override val index: Int, val uid: Double, val song: MediaMetadata, val playerUid: Double = uid) : AdaptiveEdit

    /** The song with [uid] on the board and [playerUid] in the player taken out. */
    data class Drop(override val index: Int, val uid: Double, val playerUid: Double = uid) : AdaptiveEdit

    /** [songs] put in at [index], right after the song with [afterUid] on the board and [afterPlayerUid] in the player. */
    data class Insert(
        override val index: Int,
        val afterUid: Double,
        val songs: List<MediaMetadata>,
        val afterPlayerUid: Double = afterUid,
    ) : AdaptiveEdit
}

/**
 * Where the current queue is once the queue at [deleted] has gone, from a list that now holds
 * [sizeAfter] queues.
 *
 * Only a queue above the current one moves it up. Deleting the current queue lands on the one
 * before it, or on the new first one when it was first, and nothing is current only once nothing
 * is left. It used to move up one on every delete, so deleting a queue listed below the one
 * playing made the queue above it current: from then on each song change saved its position into
 * that queue, and radio added its songs there.
 */
internal fun masterIndexAfterDelete(deleted: Int, current: Int, sizeAfter: Int): Int {
    if (sizeAfter <= 0 || current < 0) return -1
    val index = if (deleted <= current) current - 1 else current
    return index.coerceIn(0, sizeAfter - 1)
}

/**
 * The saved [queues] a board built for at most [max] keeps, in the list's order: the last ones,
 * and the queue playing ([playingId]) wherever it stands. Only that one can be found above the last
 * ones, once it has been dragged up the list; dropping it when Max queues went down left the music
 * without its queue, and each song change then saved its place into another one.
 */
internal fun queuesKept(queues: List<MultiQueueObject>, max: Int, playingId: Long?): List<MultiQueueObject> {
    if (max <= 0) return emptyList()
    val from = (queues.size - max).coerceAtLeast(0)
    val playing = queues.indexOfFirst { it.id == playingId }
    if (playing !in 0 until from) return queues.subList(from, queues.size)
    return listOf(queues[playing]) + queues.subList(from + 1, queues.size)
}

/**
 * The queues for saveAllQueues to write: a copy of the list, taken on the thread that changes it,
 * so the save can walk it on IO while the list itself goes on changing.
 *
 * Only the list is copied, not the queues in it, so each queue's position is still read when the
 * save runs. A position copied here could land after a newer one written by another save and put
 * the older one back, which is why saveQueueSongs copies only the songs too.
 */
internal fun queuesToSave(queues: List<MultiQueueObject>): List<MultiQueueObject> = queues.toList()


/**
 * Moves the song at [fromIndex] to [toIndex] in [queue]'s play order, and keeps the queue's place on
 * the song it was on. Returns that place, in play order.
 *
 * [playerIndex] is the player's index of the song playing, or null while the player holds nothing:
 * before play after a restart, when the queue sheet shows the stored queue and its rows can be
 * dragged. The queue's own place names the song that will play then. The player's index, which
 * reads 0 when it is empty, counted the first song as playing, so a move across the one that was
 * to play left the place on the song before or after it.
 */
internal fun moveInPlayOrder(queue: MultiQueueObject, fromIndex: Int, toIndex: Int, playerIndex: Int?): Int {
    val items = queue.getCurrentQueueShuffled()
    var newQueuePos = queue.getQueuePosShuffled()
    val currentMediaItemIndex = playerIndex ?: newQueuePos

    // update current position only if the move will affect it
    if (currentMediaItemIndex >= min(fromIndex, toIndex) && currentMediaItemIndex <= max(fromIndex, toIndex)) {
        if (fromIndex == currentMediaItemIndex) {
            newQueuePos = toIndex
        } else if (currentMediaItemIndex == toIndex) {
            if (currentMediaItemIndex < fromIndex) {
                newQueuePos++
            } else {
                newQueuePos--
            }
        } else if (toIndex > currentMediaItemIndex) {
            newQueuePos--
        } else {
            newQueuePos++
        }
    }

    // I like to move it move it
    if (queue.shuffled) {
        items.move(fromIndex, toIndex)
        items.fastForEachIndexed { index, s ->
            // items is a copy of queue.queue, assume all objects will exist *once* only
            queue.queue.find { it == s }?.shuffleIndex = index
        }
    } else {
        queue.queue.move(fromIndex, toIndex)
    }
    queue.getCurrentQueueShuffled().fastForEachIndexed { index, s -> s.shuffleIndex = index }
    // setCurrentQueuePos takes a place in play order, so it runs once the play order is
    // renumbered. A shuffled queue's stored order does not change on a move, so its current
    // song keeps its stored place, and writing the play position there named another song as
    // current.
    queue.setCurrentQueuePos(newQueuePos)
    return newQueuePos
}

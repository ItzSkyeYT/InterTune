/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.util.Log
import com.dd3boh.outertune.engine.HeardSet
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.playback.queues.Queue
import com.zionhuang.innertube.models.BrowseEndpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The steps of MusicService.playQueue, from the tap to the queue being in the player.
 *
 * They are here, apart from the service, so that a test can hold their order to account: the
 * queue board and the player both need a live MusicService, and [Target] is the little of the two
 * that these steps use.
 *
 * A queue that names the tapped song ([Queue.preloadItem], which a song tapped on Home or in
 * search gives) puts that song in the player alone, as a queue of one, and then asks for the rest
 * over the network: the radio's other songs, which join around it when they arrive.
 *
 * The song is started as soon as it is in the player, beside that request and not after it. A
 * player that has played before is prepared already and has always loaded the song from that
 * moment. One that has not, for the first song after a start or the one after an error, used to
 * sit idle until the answer came: 1.7 s of the 5.0 and 6.5 s from the tap to sound measured on
 * 7 Oct 2026, where later songs took 2.1 to 3.0 s. And when the answer failed the song never
 * started at all.
 *
 * The last tap wins. The answer is a second or two away, longer on a poor connection, and another
 * song or list can be asked for in that time. Each run takes a number as it begins, and one that
 * comes back from a wait to find a later number asks nothing more of the board or the player. An
 * earlier tap's answer used to be loaded whenever it came: over the song tapped after it, which
 * its own answer then started again from the top, or for good when the answers came the other
 * way round.
 *
 * A pause stands. The song started at the tap can be paused again before the answer comes, by the
 * listener, by the sleep timer or by another app taking the sound for good. The answer then loads
 * the rest of the queue round it and leaves it paused; it used to set playWhenReady once more,
 * and the song played on a second after it was stopped. A song the app itself stopped because it
 * failed is the exception and gets its second try ([wantsToPlay]): with Skip on error on it has
 * no next song to skip to yet, and that try is what gets that listener their music.
 *
 * A radio that YouTube answers with nothing but the song it was started from goes on from the
 * songs related to that song ([filled]). It used to stop after it: the queue held that one song,
 * and a queue of one never asks for a next page.
 *
 * A radio YouTube gives nothing at all, however it is asked (RadioLadder), goes on from the app's
 * own picks ([Target.localRadio], LocalRadio), and so does a radio of one with no related songs to
 * fill it: the queue says so ([Target.pickedByInterTune]). The service gives none in a build without
 * Unreleased.RADIO_FALLBACK, and a radio YouTube refused is then the song alone, as before.
 *
 * A song picked out of a list ([Queue.songPicked]: a row tapped in a playlist, an album, the
 * library) plays first, and the rest of the list follows the shuffle button as it was at the tap:
 * shuffled after the song while shuffle is on, which it stays, and in the list's order while it is
 * off. It used to play the list in its own order from the song, whatever the button said, and turn
 * shuffle off with it, or leave it showing on over that order when the list refilled a queue of
 * its own title that had been shuffled (issue #42). A list's Play and Shuffle buttons say
 * themselves how the list is to play and are no picks. In debug builds a pick also keeps the songs
 * put in with Play next that have not played yet, right after the picked song ([PlayNextWaiting]).
 *
 * A Discover pick's queue holds only songs never heard ([NeverHeardQueue]): what the listener knows is
 * read once as the song tapped starts, the answer keeps the song tapped and the songs never heard, and
 * more of the radio's pages, then the songs related to the one tapped, are asked for while too few
 * pass ([keptNeverHeard]). Every start tells the queue whether it is one ([Target.keepNeverHeard]).
 */
internal class QueueStart(private val service: Target) {

    /**
     * The number of the run that began last. Read and written on the main thread only, where every
     * run begins and where it comes back to after each wait, in the order the taps were made.
     */
    private var lastStart = 0L

    /**
     * A start that does not go through [run] has been made: a song tapped in a listening room, which plays in the queue
     * playing (RoomTap). A run still waiting for its answer is dropped, as for a newer tap: its answer would load over
     * that song. Main thread.
     */
    fun drop() {
        lastStart++
    }

    /** What the steps ask of the service. Every call is made on the main thread. */
    interface Target {
        /** True once the service is being torn down: nothing more is asked of it after that. */
        val destroyed: Boolean

        /** The title of a queue that neither the caller nor the queue's answer has named. */
        val untitled: String

        /** Returns once there is a queue board to add to. */
        suspend fun boardReady()

        /**
         * Returns once the songs of the board's queue of [title], when there is one, are read
         * (QueueBoard.songsReady): a saved queue's songs are read when first needed (SavedSongs), and
         * addQueue, adding to them, would otherwise read them on the main thread.
         */
        suspend fun songsReady(title: String) {}

        /** QueueBoard.addQueue. */
        fun addQueue(
            title: String,
            items: List<MediaMetadata>,
            shuffled: Boolean,
            replace: Boolean,
            startIndex: Int,
            continuationEndpoint: String?,
            startFirst: Boolean = false,
        ): MultiQueueObject?

        /**
         * Whether shuffle is on as the listener sees it: the player's flag, or while the player
         * holds nothing (after a cold start, or once the mini player was swiped away) that of the
         * queue the board would load, whose flag the shuffle button shows meanwhile.
         */
        val shuffleOn: Boolean

        /**
         * Whether Smart Shuffle is on in the queue playing as the listener sees it (Unreleased.SMART_SHUFFLE): a song
         * picked out of a list while it shows keeps it, as a pick keeps shuffle. Always false without the flag.
         */
        val smartShuffleOn: Boolean get() = false

        /**
         * The songs put in with Play next that are still waiting in the queue playing, for a pick
         * to keep (PlayNextWaiting). Null when there are none, and always while
         * Unreleased.PLAY_NEXT_STAYS is off. Never throws.
         */
        fun playNextWaiting(): PlayNextWaiting.Taken?

        /**
         * [taken] put into [queue], the queue just made for a pick and not loaded yet, right after
         * the picked song, and taken out of the queue they waited in when that is another one.
         * Never throws: whatever fails leaves [queue] as the list made it.
         */
        fun keepPlayNext(queue: MultiQueueObject, taken: PlayNextWaiting.Taken)

        /**
         * [ids], songs of [queue] the listener put in by hand, noted so in its run before it is
         * loaded: Play next or Add to queue with no queue to go to, whose songs play as a queue of
         * their own (AdaptiveQueue.Heard.putInByHand). Never throws.
         */
        fun putInByHand(queue: MultiQueueObject, ids: List<String>) {}

        /** Whether the board holds a queue of this title. */
        fun hasQueue(title: String): Boolean

        /** QueueBoard.deleteQueue, for the queue of this title when the board holds one. */
        fun dropQueue(title: String)

        /** QueueBoard.renameQueue. */
        fun renameQueue(queue: MultiQueueObject, title: String)

        /** QueueBoard.setCurrQueue: loads the queue into the player. */
        fun setCurrQueue(queue: MultiQueueObject?, shouldResume: Boolean)

        /** Prepares the player, which does nothing to one already prepared, and sets playWhenReady. */
        fun start(playWhenReady: Boolean)

        /** Whether the player means to play now: see [wantsToPlay]. */
        val wantsToPlay: Boolean

        /**
         * The songs stored as related to [seed] when it last played (related_song_map), in
         * YouTube's order, or none. Asks nothing of the network, and never throws.
         */
        suspend fun storedRelated(seed: MediaMetadata): List<MediaMetadata>

        /**
         * The songs on YouTube's related page for [seed], read from [endpoint], the radio's answer's
         * own link to it, without what the content switches hide. None without a link or when the
         * page fails; never throws.
         */
        suspend fun fetchRelated(seed: MediaMetadata, endpoint: BrowseEndpoint?): List<MediaMetadata>

        /**
         * The app's own radio from [seed] (LocalRadio), for when YouTube gave it nothing. Asks
         * nothing of the network, and never throws; none in a build without the fallback.
         */
        suspend fun localRadio(seed: MediaMetadata): List<MediaMetadata> = emptyList()

        /** What the queue of [seed]'s own radio is called. */
        fun localRadioTitle(seed: MediaMetadata): String = seed.title

        /** [queue] was loaded with the app's own picks after its first song: for the queue's line. */
        fun pickedByInterTune(queue: MultiQueueObject) {}

        /**
         * Every song the listener knows, read once from the database for the queue of a Discover
         * pick (NeverHeardQueue, EngineSql.KNOWN_SONGS). Nothing when the read fails; never throws.
         */
        suspend fun knownSongs(): HeardSet = HeardSet.EMPTY

        /**
         * [queue] kept to [heard] from now on, or with null to nothing (NeverHeardQueues): every start
         * says which, since a queue of the same title is refilled and reused. Never throws.
         */
        fun keepNeverHeard(queue: MultiQueueObject, heard: HeardSet?) {}
    }

    /**
     * @param origin A PlayOrigin code.
     * @param beforeStart runs right before each time the player is told to start this queue (once
     * for a list; for a queue that starts early on its first song, then again for the whole queue),
     * and never for a start dropped or failed before that. Mix links the current queue to its
     * playlist there, so its stage is in the chain for the queue's first song: linked after the
     * start, the first song played without it and its change into the second always stayed plain.
     * @param smartStart runs right after [beforeStart], each time, with whether this start keeps Smart Shuffle on: a song
     * picked out of a list while it showed (Unreleased.SMART_SHUFFLE). The queue is linked to its list there.
     * @param byHand the listener put the queue's songs in by hand (Play next or Add to queue with no
     * queue to go to): they are noted so ([Target.putInByHand]) before the queue loads.
     * @param neverHeard a Discover pick: the queue holds only songs never heard ([NeverHeardQueue]).
     * @return whether this queue was started: false for a start dropped for a newer one or for a
     * service torn down, so the caller leaves alone the queue that plays.
     * @throws Exception whatever the queue's answer failed with. The caller reports it.
     */
    suspend fun run(
        queue: Queue,
        playWhenReady: Boolean,
        shouldResume: Boolean,
        replace: Boolean,
        isRadio: Boolean,
        title: String?,
        origin: Int,
        originSlot: Int,
        runId: Long,
        beforeStart: () -> Unit = {},
        byHand: Boolean = false,
        neverHeard: Boolean = false,
        smartStart: (keep: Boolean) -> Unit = {},
    ): Boolean {
        val number = ++lastStart
        var queueTitle = title
        var q: MultiQueueObject? = null
        val preloadItem = queue.preloadItem
        // Suspends here instead of blocking the caller, usually a click handler on the main
        // thread; ahead of the preload addQueue so the board exists before anything is added to
        // it.
        service.boardReady()
        // The board can wait for another caller's load or for a pending queue save, and the
        // service can be torn down meanwhile.
        if (service.destroyed) return false
        // Or something else was asked for meanwhile, and this one's song is never loaded.
        if (number != lastStart) return false
        // Read before the board is asked anything, as the button showed it at the tap: see the
        // class note. Only for a pick; the Shuffle button's own list starts on any song.
        val pickedShuffled = queue.songPicked && !queue.startShuffled && service.shuffleOn
        // And Smart Shuffle with it, as the button showed it at the tap.
        val pickedSmart = pickedShuffled && service.smartShuffleOn
        if (preloadItem != null) {
            // The temporary title is this tap's alone, so a queue still under it goes first. It is
            // an earlier tap's: one whose answer failed, which leaves its song there alone, or
            // one whose answer has yet to come and will be dropped when it does. Found by that
            // title, it used to be given this song as well, and as the board keeps one resume
            // point for a queue, this song was loaded where the other had stopped: 1:35 into a
            // song tapped a moment ago, or past its end, where it ended as it started.
            if (title == null) service.dropQueue(PRELOAD_TITLE)
            // A queue of this title that is added to, not replaced, has its songs read first. Both
            // checks again after the wait, as after every wait here.
            if (!replace) {
                service.songsReady(queueTitle ?: PRELOAD_TITLE)
                if (service.destroyed || number != lastStart) return false
            }
            q = service.addQueue(
                queueTitle ?: PRELOAD_TITLE,
                listOf(preloadItem),
                shuffled = queue.startShuffled,
                replace = replace,
                startIndex = 0,
                continuationEndpoint = null // fulfilled later on after initial status
            )
            q?.origin = origin
            q?.originSlot = originSlot
            q?.runId = runId
            service.setCurrQueue(q, true)
            // Started now, while the rest is asked for. Only here, with a song of this queue in
            // the player: a queue that names none leaves the player holding the queue before it,
            // and starting that would play the old song.
            beforeStart()
            smartStart(pickedSmart)
            service.start(playWhenReady)
        }

        // What the listener knows, read once for a Discover pick's queue while its song starts.
        val heard = if (neverHeard) service.knownSongs() else null
        if (service.destroyed || number != lastStart) return false
        q?.let { service.keepNeverHeard(it, heard) }

        val answer = try {
            withContext(Dispatchers.IO) { queue.getInitialStatus() }
        } catch (e: Exception) {
            // An answer that failed for something no longer wanted is not the listener's to hear
            // about: what they asked for after it reports for itself.
            if (number != lastStart) return false
            if (e is CancellationException) throw e
            // A radio YouTube gave nothing goes on from the app's own picks, when it has any; the
            // failure is reported only when it has none, as it always was.
            val own = if (isRadio && preloadItem != null) ownRadio(preloadItem) else null
            if (service.destroyed || number != lastStart) return false
            own ?: throw e
        }
        // The same after the network wait. Nothing below suspends but the filling of a radio of
        // one and the read of a saved queue's songs before they are added to, which check both
        // again, and onDestroy runs on the same main thread, so it cannot slip in between.
        if (service.destroyed) return false
        // Nor can another tap. One made during the wait has the player now, or will have it when
        // its own answer comes, and this answer is dropped whole: it is not loaded, and it leaves
        // no queue of its own on the board.
        if (number != lastStart) {
            Log.d(TAG, "playQueue: Queue initial status dropped, another queue was asked for since")
            return false
        }
        val whole = if (isRadio && preloadItem != null && answer.items.size == 1) {
            filled(answer, preloadItem) { !service.destroyed && number == lastStart } ?: return false
        } else {
            answer
        }
        val initialStatus = if (heard == null) whole
            else keptNeverHeard(whole, preloadItem, queue, heard, isRadio) { !service.destroyed && number == lastStart } ?: return false
        // The queue of one goes once the full queue is loaded, where a queue of the answer's title
        // is on the board already: the board fills that one, and renaming the queue of one as
        // well left two queues of one name, one of them a single song. A radio started twice
        // was enough. Only when there are songs to fill it with: an empty answer leaves the queue
        // of one as the song's own, and it takes the title as it always has.
        var spent = false
        // do not find a title if an override is provided
        if ((title == null) && initialStatus.title != null) {
            queueTitle = initialStatus.title

            if (preloadItem != null && q != null) {
                spent = !initialStatus.items.isEmpty() && service.hasQueue(queueTitle)
                if (!spent) service.renameQueue(q, queueTitle)
            }
        }

        Log.d(TAG, "playQueue: Queue initial status item count: ${initialStatus.items.size}")
        if (!initialStatus.items.isEmpty()) {
            // A saved queue of this title that the list is added to, not put in place of, has its
            // songs read first (SavedSongs): addQueue compares the list with them, or adds to them.
            if (!(replace || preloadItem != null)) {
                service.songsReady(queueTitle ?: service.untitled)
                if (service.destroyed || number != lastStart) return false
            }
            val (items, start) = initialStatus.withPreload(preloadItem)
            // The artists of the song this queue starts from count as chosen in it (AiFilter.forQueue).
            items.getOrNull(start)?.let { song -> AiFilter.startedFrom(song.artists.map { it.id }) }
            // Taken before the board is asked for the list: a list of the playing queue's own
            // title refills that queue, and the songs put in with Play next went with its old
            // songs. A pick names no song early (a ListQueue), so nothing has changed the board
            // since the tap.
            val waiting = if (queue.songPicked) service.playNextWaiting() else null
            val full = service.addQueue(
                queueTitle ?: service.untitled,
                items,
                shuffled = queue.startShuffled || pickedShuffled,
                replace = replace || preloadItem != null,
                startIndex = start,
                continuationEndpoint = if (isRadio) items.takeLast(4).shuffled().first().id else null, // yq?.getContinuationEndpoint()
                startFirst = pickedShuffled,
            )
            full?.origin = origin
            full?.originSlot = originSlot
            full?.runId = runId
            if (full != null) service.keepNeverHeard(full, heard)
            // Into the queue before it is loaded, so the player gets them with the rest of it.
            if (full != null && waiting != null) service.keepPlayNext(full, waiting)
            // Noted before the load as well, which is the first of them becoming current.
            if (full != null && byHand) service.putInByHand(full, items.map { it.id })
            // A list that starts its song part way in, played resuming (a link's Play from 1:30, Unreleased.YOUTUBE_LINKS):
            // from there, and not from where a queue of the same title stopped last. Only resuming, the one load that reads
            // it: set on a play from the top (the Living blur sample passes a position without resuming), the saved queue
            // would come back after a crash part way into a song that had started at the top.
            if (full != null && shouldResume && initialStatus.position > 0) full.lastSongPos = initialStatus.position
            service.setCurrQueue(full, shouldResume)
            if (full != null && initialStatus.fromInterTune) service.pickedByInterTune(full)
            // After the load, so the song is never without a queue.
            if (spent) service.dropQueue(PRELOAD_TITLE)
        }

        // For a queue that had no song to start with, this is its start. After an early start the
        // player is prepared already, and a song that failed to load meanwhile gets its second try
        // here. What it does not do then is play a song paused since the tap: see the class note.
        beforeStart()
        smartStart(pickedSmart)
        service.start(if (preloadItem != null) playWhenReady && service.wantsToPlay else playWhenReady)
        return true
    }

    /**
     * [status], a radio's answer that holds nothing but [seed], with the songs related to [seed]
     * after it: the list stored when it last played, and YouTube's related page only when none is
     * stored. The radio's next page is then asked from one of them, as from YouTube's own songs.
     * Unchanged when there are none, which leaves the radio of one as it always was. Null when
     * [wanted] says, after either wait, that this start is no longer wanted.
     */
    private suspend fun filled(status: Queue.Status, seed: MediaMetadata, wanted: () -> Boolean): Queue.Status? {
        val stored = service.storedRelated(seed)
        if (!wanted()) return null
        val related = stored.ifEmpty { service.fetchRelated(seed, status.relatedEndpoint) }
        if (!wanted()) return null
        // The song itself, a version of it, or a song listed twice joins no more than it would
        // from any other page.
        val more = RadioPage.fresh(related, status.items + seed)
        Log.d(TAG, "playQueue: Radio answered with its own song alone, ${more.size} related songs after it")
        if (more.isNotEmpty()) return status.copy(items = status.items + more, mediaItemIndex = 0)
        // Nothing related either: the app's own picks, when it has any.
        val own = RadioPage.fresh(service.localRadio(seed), status.items + seed)
        if (!wanted()) return null
        if (own.isEmpty()) return status
        Log.d(TAG, "playQueue: Radio of one, ${own.size} of the app's own picks after it")
        return status.copy(items = status.items + own, mediaItemIndex = 0, fromInterTune = true)
    }

    /**
     * [status] kept to the songs [heard] does not know, the song it starts from staying ([seed], the
     * song tapped), for a Discover pick's queue. While fewer than [NeverHeardQueue.ENOUGH] are left,
     * the radio's next pages, a few at most, and then the songs related to [seed] as [filled] reads
     * them. Says in the log how many it passed over. Null when [wanted] says, after a wait, that this
     * start is no longer wanted.
     */
    private suspend fun keptNeverHeard(status: Queue.Status, seed: MediaMetadata?, queue: Queue, heard: HeardSet, isRadio: Boolean, wanted: () -> Boolean): Queue.Status? {
        var (kept, passedOver) = NeverHeardQueue.status(status, heard, seed?.id)
        fun few() = kept.items.count { it.id != seed?.id } < NeverHeardQueue.ENOUGH
        var pages = 0
        while (few() && pages < NeverHeardQueue.MORE_PAGES && queue.hasNextPage()) {
            val page = try {
                withContext(Dispatchers.IO) { queue.nextPage() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "playQueue: Discover queue, a next page failed", e)
                break
            }
            if (!wanted()) return null
            pages++
            val more = NeverHeardQueue.keep(RadioPage.fresh(page, kept.items + listOfNotNull(seed)), heard)
            passedOver += more.passedOver
            kept = kept.copy(items = kept.items + more.songs)
        }
        if (few() && isRadio && seed != null) {
            val stored = service.storedRelated(seed)
            if (!wanted()) return null
            val related = stored.ifEmpty { service.fetchRelated(seed, status.relatedEndpoint) }
            if (!wanted()) return null
            val more = NeverHeardQueue.keep(RadioPage.fresh(related, kept.items + seed), heard)
            passedOver += more.passedOver
            kept = kept.copy(items = kept.items + more.songs)
        }
        // The song tapped is where the queue starts, before what was found for it (withPreload puts
        // it in the place the answer starts from, over whatever song is there).
        if (seed != null && kept.items.isNotEmpty() && kept.items.none { it.id == seed.id }) kept = kept.copy(items = listOf(seed) + kept.items, mediaItemIndex = 0)
        Log.i(TAG, "playQueue: " + NeverHeardQueue.said("its start", kept.items.count { it.id != seed?.id }, passedOver, pages))
        return kept
    }

    /**
     * [seed]'s radio from the app's own picks, for a radio YouTube gave nothing: [seed] and then
     * them, under [Target.localRadioTitle]. Null when there are none.
     */
    private suspend fun ownRadio(seed: MediaMetadata): Queue.Status? {
        val own = RadioPage.fresh(service.localRadio(seed), listOf(seed))
        Log.d(TAG, "playQueue: Radio failed, ${own.size} of the app's own picks")
        if (own.isEmpty()) return null
        return Queue.Status(service.localRadioTitle(seed), listOf(seed) + own, 0, fromInterTune = true)
    }

    companion object {
        // These lines were MusicService's own and are read under its tag when a start is timed.
        private const val TAG = "MusicService"

        /** What the queue of one is called until the queue's answer names it. */
        const val PRELOAD_TITLE = "Radio\u2060temp"

        /**
         * A queue's title as the queue sheet shows it. The queue of one keeps [PRELOAD_TITLE] for
         * good when the answer failed, and the sheet said "Radiotemp" over the song left alone
         * (Val's screen, Discord, 1 Nov 2026): it is shown as that song instead. [song] is asked
         * only then.
         */
        fun shownTitle(title: String, song: () -> String?): String =
            if (title == PRELOAD_TITLE) song() ?: title else title

        /**
         * Whether a player means to play. One the app paused because a song failed still does:
         * to the player that pause and the listener's are the same playWhenReady false, and only
         * the listener's is to be left alone.
         */
        fun wantsToPlay(playWhenReady: Boolean, stoppedByError: Boolean) = playWhenReady || stoppedByError
    }
}

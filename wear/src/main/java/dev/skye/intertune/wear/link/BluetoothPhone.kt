/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import dev.skye.intertune.wear.AwayReason
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.PairingState
import dev.skye.intertune.wear.Phone
import dev.skye.intertune.wear.Problem
import dev.skye.intertune.wear.covers.Covers
import dev.skye.intertune.wearlink.Art
import dev.skye.intertune.wearlink.Control
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.FailReason
import dev.skye.intertune.wearlink.Failed
import dev.skye.intertune.wearlink.GetArt
import dev.skye.intertune.wearlink.GetHome
import dev.skye.intertune.wearlink.GetList
import dev.skye.intertune.wearlink.Hello
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.Message
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.OutputKind
import dev.skye.intertune.wearlink.Play
import dev.skye.intertune.wearlink.PlayQueueItem
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.Repeat
import dev.skye.intertune.wearlink.Search
import dev.skye.intertune.wearlink.SearchResults
import dev.skye.intertune.wearlink.Volume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The phone over Bluetooth, as the screens read it (see [Phone]): what [PhoneLink] hears, kept as
 * Compose state, with the last of it on disk so the app opens on it while it connects. A tap
 * shows at once (play, pause, like, the volume, a start), and the phone's next word is the truth.
 * Main thread.
 */
internal class BluetoothPhone(context: Context, private val store: PhoneStore, coversDir: File) : Phone {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clock: () -> Long = SystemClock::elapsedRealtime

    override var status: LinkStatus by mutableStateOf(LinkStatus.Connecting)
        private set
    override var nowPlaying: NowPlaying? by mutableStateOf(null)
        private set
    override var nowPlayingAt: Long by mutableLongStateOf(clock())
        private set
    override var home: Home? by mutableStateOf(null)
        private set
    override var notice: Problem? by mutableStateOf(null)
        private set
    override var pairing: PairingState by mutableStateOf(PairingState.Idle)
        private set
    override var paired: Boolean by mutableStateOf(true)
        private set
    override var phoneModel: String? by mutableStateOf(null)
        private set
    override val drawnCovers: Boolean get() = false

    private val lists = mutableStateMapOf<Ref, ListPage>()
    private val listProblems = mutableStateMapOf<Ref, Problem>()
    private val loadingMore = HashSet<Ref>()
    private val searches = mutableStateMapOf<String, SearchResults>()
    private val searchProblems = mutableStateMapOf<String, Problem>()

    private val covers = Covers(coversDir, scope) { artId, px -> askArt(artId, px) }

    init {
        // The last of what the phone said, shown while the link comes up: what played stands still
        // until the phone says it plays.
        scope.launch {
            val kept = withContext(Dispatchers.IO) { Triple(store.nowPlaying(), store.home(), store.lists()) }
            if (nowPlaying == null) kept.first?.let { nowPlaying = it.copy(playing = false, positionAgeMs = 0) }
            if (home == null) home = kept.second
            for (page in kept.third) if (page.ref !in lists) lists[page.ref] = page
        }
    }

    // What PhoneLink tells it.

    fun keptLoaded(kept: KeptPairing?) {
        paired = kept != null
        phoneModel = kept?.peerDevice?.ifEmpty { null }
        if (kept == null) status = LinkStatus.PhoneAway(AwayReason.NOT_PAIRED)
    }

    fun connecting() {
        if (status !is LinkStatus.OnPhone) status = LinkStatus.Connecting
    }

    fun opened(peer: Hello) {
        status = LinkStatus.OnPhone
        paired = true
        phoneModel = peer.device.ifEmpty { phoneModel }
    }

    fun away(reason: AwayReason) {
        status = LinkStatus.PhoneAway(reason)
    }

    /** The app closed the link itself, off screen or long on the dim screen. */
    fun closedHere() {
        status = LinkStatus.PhoneAway(AwayReason.UNKNOWN)
    }

    fun nowPlayingArrived(next: NowPlaying) {
        val pending = pendingStart
        if (pending != null) {
            val started = next.song?.ref?.id == pending.songId || next.queueVersion != pending.queueVersion
            if (!started) {
                latestFromPhone = next
                return
            }
            pendingStart = null
            main.removeCallbacks(startTimedOut)
        }
        latestFromPhone = null
        show(next)
        // Kept for the next opening at each new song, and now and then for the place in it.
        val now = clock()
        if (next.song?.ref != savedSong || now - savedAt > SAVE_EVERY_MS) {
            savedSong = next.song?.ref
            savedAt = now
            scope.launch(Dispatchers.IO) { store.save(next) }
        }
    }

    private var savedSong: Ref? = null
    private var savedAt = Long.MIN_VALUE / 2

    private fun show(next: NowPlaying) {
        // The crown's own steps stand for a moment over the phone's echo of older ones.
        val local = nowPlaying
        nowPlaying = if (local != null && clock() - lastNotchAt < ECHO_MS && next.volumeMax == local.volumeMax) next.copy(volume = local.volume) else next
        nowPlayingAt = clock()
    }

    // Pairing.

    fun pairingLooking() {
        pairing = PairingState.Looking
    }

    fun pairingDigits(digits: String) {
        pairing = PairingState.Compare(digits)
    }

    fun pairingAwaitPhone() {
        pairing = PairingState.AwaitPhone
    }

    fun pairingDone(kept: KeptPairing) {
        pairing = PairingState.Done
        paired = true
        phoneModel = kept.peerDevice.ifEmpty { null }
        status = LinkStatus.Connecting
    }

    fun pairingRefused() {
        pairing = PairingState.Mismatch
    }

    fun pairingNoPhone() {
        pairing = PairingState.NoPhone
    }

    fun pairingNeedsPermission() {
        pairing = PairingState.NeedsPermission
    }

    fun pairingBluetoothOff() {
        pairing = PairingState.BluetoothOff
    }

    fun pairingStopped() {
        if (pairing != PairingState.Done) pairing = PairingState.Idle
    }

    fun forgotten() {
        paired = false
        phoneModel = null
        status = LinkStatus.PhoneAway(AwayReason.NOT_PAIRED)
        nowPlaying = null
        home = null
        lists.clear()
        searches.clear()
        scope.launch(Dispatchers.IO) { store.clear() }
    }

    // The screens' side.

    override fun requestHome() {
        PhoneLink.ask({ GetHome(it) }, onAnswer = { answer ->
            if (answer is Home) {
                home = answer
                scope.launch(Dispatchers.IO) { store.save(answer) }
            }
        })
    }

    override fun list(ref: Ref): ListPage? = lists[ref]

    override fun problem(ref: Ref): Problem? = listProblems[ref]

    override fun requestList(ref: Ref) {
        // The queue from the song playing, as the queue sheet shows it.
        val from = if (ref.kind == Ref.Kind.QUEUE) nowPlaying?.queueIndex?.coerceAtLeast(0) ?: 0 else 0
        val asked = PhoneLink.ask({ GetList(it, ref, from) }, onAnswer = { answer ->
            when (answer) {
                is ListPage -> {
                    listProblems.remove(ref)
                    lists[ref] = answer
                    scope.launch(Dispatchers.IO) { store.save(answer) }
                }
                is Failed -> listProblems[ref] = problemOf(answer.reason)
                else -> listProblems[ref] = Problem.NOT_FOUND
            }
        }, onFail = { if (ref !in lists) listProblems[ref] = it })
        if (asked) listProblems.remove(ref)
    }

    override fun loadMore(ref: Ref) {
        val loaded = lists[ref] ?: return
        if (loaded.from + loaded.items.size >= loaded.total || !loadingMore.add(ref)) return
        val from = loaded.from + loaded.items.size
        val asked = PhoneLink.ask({ GetList(it, ref, from) }, onAnswer = { answer ->
            loadingMore.remove(ref)
            val now = lists[ref]
            if (answer is ListPage && now != null && answer.from == now.from + now.items.size) {
                lists[ref] = now.copy(items = now.items + answer.items, total = answer.total)
            }
        }, onFail = { loadingMore.remove(ref) })
        if (!asked) loadingMore.remove(ref)
    }

    override fun search(text: String): SearchResults? = searches[text]

    override fun searchProblem(text: String): Problem? = searchProblems[text]

    override fun requestSearch(text: String) {
        if (text in searches) return
        val asked = PhoneLink.ask({ Search(it, text) }, onAnswer = { answer ->
            when (answer) {
                is SearchResults -> {
                    searchProblems.remove(text)
                    // A few searches are kept, the newest.
                    if (searches.size >= MOST_SEARCHES) searches.keys.firstOrNull()?.let { searches.remove(it) }
                    searches[text] = answer
                }
                is Failed -> searchProblems[text] = problemOf(answer.reason)
                else -> searchProblems[text] = Problem.NOT_FOUND
            }
        }, onFail = { searchProblems[text] = it })
        if (asked) searchProblems.remove(text)
    }

    override fun control(action: ControlAction) {
        val now = nowPlaying
        val songId = now?.song?.ref?.id.orEmpty()
        if (!PhoneLink.ask({ Control(it, action, songId) }, onAnswer = {})) return
        if (now == null) return
        // Shown at once; the phone's next word is the truth.
        val at = now.positionAt(clock() - nowPlayingAt)
        val shown = when (action) {
            ControlAction.PLAY -> now.copy(playing = true, positionMs = at, positionAgeMs = 0)
            ControlAction.PAUSE -> now.copy(playing = false, positionMs = at, positionAgeMs = 0)
            ControlAction.LIKE -> now.copy(liked = true)
            ControlAction.UNLIKE -> now.copy(liked = false)
            ControlAction.SHUFFLE_ON -> now.copy(shuffle = true)
            ControlAction.SHUFFLE_OFF -> now.copy(shuffle = false)
            ControlAction.REPEAT_OFF -> now.copy(repeat = Repeat.OFF)
            ControlAction.REPEAT_ALL -> now.copy(repeat = Repeat.ALL)
            ControlAction.REPEAT_ONE -> now.copy(repeat = Repeat.ONE)
            ControlAction.ADD_TO_LIBRARY -> now.copy(inLibrary = true)
            ControlAction.REMOVE_FROM_LIBRARY -> now.copy(inLibrary = false)
            else -> return
        }
        if (action == ControlAction.PLAY || action == ControlAction.PAUSE) {
            nowPlaying = shown
            nowPlayingAt = clock()
        } else {
            nowPlaying = shown
        }
    }

    // The crown's steps, added up and sent at most every [VOLUME_EVERY_MS], shown at once.

    private var volumeSteps = 0
    private var volumeSentAt = 0L
    private var volumeOwed = false
    private var lastNotchAt = Long.MIN_VALUE / 2

    private val sendVolume = Runnable {
        volumeOwed = false
        val steps = volumeSteps
        volumeSteps = 0
        if (steps != 0) {
            PhoneLink.ask({ Volume(it, steps) }, onAnswer = {})
            volumeSentAt = clock()
        }
    }

    override fun volume(steps: Int) {
        val now = nowPlaying ?: return
        if (now.volumeMax <= 0 || steps == 0) return
        // A receiver's volume runs to 100 and the phone moves it five a step, as its own keys do.
        val perStep = if (now.outputKind == OutputKind.CAST_SCREEN || now.outputKind == OutputKind.CAST_SPEAKER) 5 else 1
        nowPlaying = now.copy(volume = (now.volume + steps * perStep).coerceIn(0, now.volumeMax))
        lastNotchAt = clock()
        volumeSteps += steps
        if (!volumeOwed) {
            volumeOwed = true
            main.postDelayed(sendVolume, (volumeSentAt + VOLUME_EVERY_MS - clock()).coerceAtLeast(0))
        }
    }

    // Starts: the tapped row shows at once, still, until the phone names it.

    private class PendingStart(val songId: String, val queueVersion: Int, val before: NowPlaying?)

    private var pendingStart: PendingStart? = null
    private var latestFromPhone: NowPlaying? = null

    private val startTimedOut = Runnable { startFailed() }
    private val noticeOver = Runnable { notice = null }

    override fun play(ref: Ref, startIndex: Int, startSongId: String, shuffle: Boolean, origin: Origin, slot: Int) {
        val before = latestFromPhone ?: nowPlaying
        val asked = PhoneLink.ask(
            { Play(it, ref, startIndex, startSongId, shuffle, origin, slot) },
            onAnswer = { answer -> if (answer !is dev.skye.intertune.wearlink.Done) startFailed() },
            onFail = { startFailed() },
        )
        if (!asked) return
        val song = tapped(ref, startIndex, startSongId, shuffle) ?: return
        pendingStart = PendingStart(song.ref.id, before?.queueVersion ?: -1, before)
        main.removeCallbacks(startTimedOut)
        main.postDelayed(startTimedOut, START_LIMIT_MS)
        nowPlaying = NowPlaying(
            song = song,
            playing = false,
            durationMs = song.durationMs,
            volume = before?.volume ?: 0,
            volumeMax = before?.volumeMax ?: 0,
            colors = before?.colors,
            outputKind = before?.outputKind ?: OutputKind.UNKNOWN,
            outputName = before?.outputName.orEmpty(),
        )
        nowPlayingAt = clock()
    }

    /** The song a start will begin with, when the watch can tell: the song tapped, or the row tapped in a list. */
    private fun tapped(ref: Ref, startIndex: Int, startSongId: String, shuffle: Boolean): Item? {
        if (ref.kind == Ref.Kind.SONG) {
            return lists.values.asSequence().flatMap { it.items }.plus(searches.values.flatMap { it.items }).plus(home?.sections?.flatMap { it.items }.orEmpty())
                .firstOrNull { it.ref == ref }
        }
        if (shuffle || startSongId.isEmpty()) return null
        return lists[ref]?.items?.getOrNull(startIndex)?.takeIf { it.ref.id == startSongId }
    }

    /** The phone did not start it: back to what it said last, and a word for a moment. */
    private fun startFailed() {
        val pending = pendingStart
        pendingStart = null
        main.removeCallbacks(startTimedOut)
        if (pending != null) {
            (latestFromPhone ?: pending.before).let {
                nowPlaying = it
                nowPlayingAt = clock()
            }
            latestFromPhone = null
        }
        notice = Problem.DID_NOT_START
        main.removeCallbacks(noticeOver)
        main.postDelayed(noticeOver, NOTICE_MS)
    }

    override fun playQueueItem(index: Int) {
        val songId = lists[Ref(Ref.Kind.QUEUE)]?.let { page -> page.items.getOrNull(index - page.from)?.ref?.id }.orEmpty()
        PhoneLink.ask({ PlayQueueItem(it, index, songId) }, onAnswer = {})
    }

    override fun retry() = PhoneLink.retry()

    // Covers.

    override fun cover(artId: String, px: Int): ImageBitmap? = covers.get(artId, px)

    override fun requestCover(artId: String, px: Int) = covers.request(artId, px)

    private fun askArt(artId: String, px: Int): Boolean = PhoneLink.ask({ GetArt(it, artId, px) }, onAnswer = { answer ->
        when {
            answer is Art && answer.bytes.isNotEmpty() -> covers.arrived(artId, px, answer.bytes)
            answer is Failed && answer.reason == FailReason.NOT_FOUND -> covers.missing(artId, px)
            else -> covers.failed(artId, px)
        }
    }, onFail = { covers.failed(artId, px) })

    // Pairing, from the pairing page.

    override fun startPairing() = PhoneLink.startPairing()

    override fun confirmPairing(accepted: Boolean) = PhoneLink.confirmPairing(accepted)

    override fun stopPairing() {
        PhoneLink.stopPairing()
        pairing = PairingState.Idle
    }

    override fun forgetPhone() = PhoneLink.forget()

    private fun problemOf(reason: FailReason): Problem = when (reason) {
        FailReason.NO_NETWORK -> Problem.NO_NETWORK
        FailReason.NOT_FOUND -> Problem.NOT_FOUND
        else -> Problem.TIMED_OUT
    }

    private companion object {
        const val ECHO_MS = 1_000L
        const val VOLUME_EVERY_MS = 100L
        const val START_LIMIT_MS = 8_000L
        const val NOTICE_MS = 3_000L
        const val MOST_SEARCHES = 10
        const val SAVE_EVERY_MS = 30_000L
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Parcelable
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.wear.compose.foundation.SwipeToDismissKeys
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.SwipeToDismissBox
import dev.skye.intertune.wear.pairing.PairingScreen
import dev.skye.intertune.wear.pairing.YourPhoneScreen
import dev.skye.intertune.wear.sample.SamplePhone
import dev.skye.intertune.wear.ui.ListScreen
import dev.skye.intertune.wear.ui.LocalPhone
import dev.skye.intertune.wear.ui.MoreScreen
import dev.skye.intertune.wear.ui.NothingPlayingScreen
import dev.skye.intertune.wear.ui.NowPlayingLook
import dev.skye.intertune.wear.ui.NowPlayingScreen
import dev.skye.intertune.wear.ui.QueueScreen
import dev.skye.intertune.wear.ui.SearchScreen
import dev.skye.intertune.wear.ui.StartScreen
import dev.skye.intertune.wear.ui.StatusTimeText
import dev.skye.intertune.wear.ui.VolumeScreen
import dev.skye.intertune.wear.ui.WATCH_41MM
import dev.skye.intertune.wear.ui.WaitingScreen
import dev.skye.intertune.wear.ui.WearTheme
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.Repeat
import kotlinx.coroutines.flow.first

/** A screen of the watch app. Start is at the bottom of the stack and everything else opens on top. */
sealed interface Screen {
    data object Start : Screen

    data object NowPlaying : Screen

    data object Queue : Screen

    data object More : Screen

    data object Volume : Screen

    /** A playlist, an album, Liked songs, or every playlist. */
    data class Browse(val ref: Ref) : Screen

    data class Search(val query: String) : Screen

    /** Pairing with the phone, once, with six digits. */
    data object Pairing : Screen

    /** The phone this watch is paired with, and Forget this phone. */
    data object YourPhone : Screen
}

/**
 * The stack of screens. A few screens deep at most, so a list does the job of a navigation library.
 * Each entry has a key of its own, so the same screen twice in the stack keeps two states.
 */
@Stable
class Navigator(first: List<Screen>) {
    class Entry(val screen: Screen, val key: Long)

    private var nextKey = 0L
    private val entries = mutableStateListOf<Entry>().apply { first.forEach { add(Entry(it, nextKey++)) } }
    private var firstSongSeen = false

    /** The screens, Start first; reading it in a composable redraws on every change. */
    val stack: List<Entry> get() = entries

    fun push(screen: Screen) {
        entries.add(Entry(screen, nextKey++))
    }

    /** Takes the top screen off, unless it is the last; returns it so its saved state can go too. */
    fun pop(): Entry? = if (entries.size > 1) entries.removeAt(entries.lastIndex) else null

    /** Now playing after starting something: back down to it when it is in the stack, on top otherwise. */
    fun showNowPlaying(): List<Entry> {
        val at = entries.indexOfLast { it.screen == Screen.NowPlaying }
        if (at < 0) {
            push(Screen.NowPlaying)
            return emptyList()
        }
        val removed = entries.subList(at + 1, entries.size).toList()
        repeat(removed.size) { entries.removeAt(entries.lastIndex) }
        return removed
    }

    /**
     * The phone has said for the first time that a song is there. The app opens on Now playing when
     * the phone has a queue, but over the link that word comes a moment after the app opened, so
     * Now playing goes on top then: once, and only if nothing else was opened in the meantime.
     */
    fun firstSongArrived() {
        if (firstSongSeen) return
        firstSongSeen = true
        if (entries.size == 1 && entries[0].screen == Screen.Start) push(Screen.NowPlaying)
    }
}

/** What a search of the made-up phone opens with: its results are the pictures' own. */
const val SAMPLE_QUERY = "glass"

/** The key the watch's voice and keyboard input hands the words back under. */
private const val SEARCH_WORDS = "search"

/**
 * The watch's own voice and keyboard input, as the system offers it to every app on Wear OS: the
 * remote input activity, given one RemoteInput, which hands back the words.
 */
private fun searchInput(label: String): Intent =
    Intent("android.support.wearable.input.action.REMOTE_INPUT").putExtra(
        "android.support.wearable.input.extra.REMOTE_INPUTS",
        arrayOf<Parcelable>(RemoteInput.Builder(SEARCH_WORDS).setLabel(label).build()),
    )

/**
 * The watch app: Now playing over Start when the phone has a queue, Start alone when it has none.
 * Swipe right goes back one screen, and out of the app from Start, as everywhere on Wear OS.
 * [dim] is true while the watch has dimmed its screen with the app on it.
 */
@Composable
fun WearApp(phone: Phone, look: NowPlayingLook = NowPlayingLook.COVER_BEHIND, dim: Boolean = false) {
    val navigator = remember { Navigator(if (phone.nowPlaying?.song != null) listOf(Screen.Start, Screen.NowPlaying) else listOf(Screen.Start)) }
    // Over the link, what plays is known a moment after the app opened, not as it opens.
    LaunchedEffect(navigator) {
        snapshotFlow { phone.nowPlaying?.song != null }.first { it }
        navigator.firstSongArrived()
    }
    val saved = rememberSaveableStateHolder()
    val context = LocalContext.current
    val back = {
        navigator.pop()?.let {
            // Leaving the pairing page stops the looking, and a pairing under way goes with it.
            if (it.screen == Screen.Pairing) phone.stopPairing()
            saved.removeState(it.key)
        }
    }
    val toNowPlaying = { navigator.showNowPlaying().forEach { saved.removeState(it.key) } }
    val current = navigator.stack.last()
    val previous = navigator.stack.getOrNull(navigator.stack.lastIndex - 1)
    // Both Search buttons open the watch's own voice and keyboard input; the words go to the phone.
    val words = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(SEARCH_WORDS)?.toString()?.trim()
        if (!text.isNullOrEmpty()) navigator.push(Screen.Search(text))
    }
    val searchLabel = stringResource(R.string.search_hint)
    val onSearch: () -> Unit = {
        if (phone is SamplePhone) {
            navigator.push(Screen.Search(SAMPLE_QUERY))
        } else {
            try {
                words.launch(searchInput(searchLabel))
            } catch (e: ActivityNotFoundException) {
                Log.w("PhoneLink", "This watch has no voice and keyboard input to search with")
            }
        }
    }

    CompositionLocalProvider(LocalPhone provides phone) {
        WearTheme(phone.nowPlaying?.colors) {
            AppScaffold(timeText = { StatusTimeText(phone.status, dim = dim) }) {
                if (dim) {
                    // The dim screen, whatever was on top: what plays, in grey and outlines, with
                    // nothing moving, so little of the screen is lit. The screens underneath leave
                    // off drawing; they keep their place in the stack and how far they were
                    // scrolled, and the one on top comes back as the watch wakes.
                    NowPlayingScreen(phone.nowPlaying, phone.nowPlayingAt, phone.status, dim = true)
                } else {
                    BackHandler(enabled = previous != null) { back() }
                    SwipeToDismissBox(
                        onDismissed = { back() },
                        state = rememberSwipeToDismissBoxState(),
                        backgroundKey = previous?.key ?: SwipeToDismissKeys.Background,
                        contentKey = current.key,
                        userSwipeEnabled = previous != null,
                    ) { isBackground ->
                        val entry = if (isBackground) previous else current
                        if (entry != null) {
                            saved.SaveableStateProvider(entry.key) {
                                ScreenContent(
                                    entry.screen, phone, look, navigator, toNowPlaying,
                                    onAway = { reason -> onAway(context, phone, navigator, reason) },
                                    onSearch = onSearch,
                                    back = { back() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenContent(
    screen: Screen,
    phone: Phone,
    look: NowPlayingLook,
    navigator: Navigator,
    toNowPlaying: () -> Unit,
    onAway: (AwayReason) -> Unit,
    onSearch: () -> Unit,
    back: () -> Unit,
) {
    val nowPlaying = phone.nowPlaying
    val playingId = nowPlaying?.song?.ref?.id
    val status = phone.status
    when (screen) {
        Screen.Start -> {
            AskWhenConnected(status) { phone.requestHome() }
            // Not paired, or the phone no longer knows this watch: the one way on is to pair.
            val unpaired = !phone.paired || (status as? LinkStatus.PhoneAway)?.reason == AwayReason.NOT_PAIRED
            StartScreen(
                home = phone.home,
                nowPlaying = nowPlaying,
                status = status,
                onNowPlaying = toNowPlaying,
                onQuickPick = { song, slot ->
                    // As on the phone: a radio from the song, counted as a Quick picks tap; the song
                    // already playing plays or pauses instead.
                    if (song.ref.id == playingId) {
                        phone.control(if (nowPlaying?.playing == true) ControlAction.PAUSE else ControlAction.PLAY)
                    } else {
                        phone.play(song.ref, origin = Origin.QUICK_PICKS, slot = slot)
                    }
                    toNowPlaying()
                },
                onList = { navigator.push(Screen.Browse(it.ref)) },
                onAllPlaylists = { navigator.push(Screen.Browse(Ref(Ref.Kind.ALL_PLAYLISTS))) },
                onRadio = {
                    phone.play(it.ref, origin = Origin.RADIO)
                    toNowPlaying()
                },
                onSearch = onSearch,
                onRetry = phone::retry,
                paired = !unpaired,
                phoneModel = phone.phoneModel,
                onPair = { navigator.push(Screen.Pairing) },
                onYourPhone = { navigator.push(Screen.YourPhone) },
            )
        }
        Screen.Pairing -> PairingScreen(
            state = phone.pairing,
            onPair = phone::startPairing,
            onAnswer = phone::confirmPairing,
            onDone = {
                back()
                // Paired: on to what plays, as the design has it, when the phone has said already.
                if (phone.nowPlaying?.song != null) toNowPlaying()
            },
        )
        Screen.YourPhone -> YourPhoneScreen(
            model = phone.phoneModel,
            onForget = {
                phone.forgetPhone()
                back()
            },
        )
        Screen.NowPlaying -> NowPlayingScreen(
            nowPlaying = nowPlaying,
            receivedAt = phone.nowPlayingAt,
            status = status,
            look = look,
            onPlay = { phone.control(if (it) ControlAction.PLAY else ControlAction.PAUSE) },
            onPrevious = { phone.control(ControlAction.PREVIOUS) },
            onNext = { phone.control(ControlAction.NEXT) },
            onLike = { phone.control(if (it) ControlAction.LIKE else ControlAction.UNLIKE) },
            onQueue = { navigator.push(Screen.Queue) },
            onMore = { navigator.push(Screen.More) },
            onVolume = phone::volume,
            onAway = onAway,
            notice = phone.notice,
        )
        Screen.Queue -> {
            val queue = Ref(Ref.Kind.QUEUE)
            AskWhenConnected(status) { phone.requestList(queue) }
            val page = phone.list(queue)
            if (page == null) {
                WaitingScreen(status, phone.problem(queue), onRetry = { retry(phone, status) { phone.requestList(queue) } })
            } else {
                QueueScreen(
                    page = page,
                    playingIndex = nowPlaying?.queueIndex ?: -1,
                    status = status,
                    onJump = {
                        phone.playQueueItem(it)
                        toNowPlaying()
                    },
                    onRetry = phone::retry,
                )
            }
        }
        Screen.More -> if (nowPlaying?.song == null) {
            // The queue was emptied on the phone while this was open.
            NothingPlayingScreen(status, onRetry = phone::retry)
        } else {
            MoreScreen(
                nowPlaying = nowPlaying,
                onShuffle = { on -> phone.control(if (on) ControlAction.SHUFFLE_ON else ControlAction.SHUFFLE_OFF) },
                onRepeat = { repeat ->
                    phone.control(
                        when (repeat) {
                            Repeat.OFF -> ControlAction.REPEAT_OFF
                            Repeat.ALL -> ControlAction.REPEAT_ALL
                            Repeat.ONE -> ControlAction.REPEAT_ONE
                        },
                    )
                },
                onStartRadio = {
                    phone.control(ControlAction.START_RADIO)
                    toNowPlaying()
                },
                onLibrary = { add -> phone.control(if (add) ControlAction.ADD_TO_LIBRARY else ControlAction.REMOVE_FROM_LIBRARY) },
                onVolume = { navigator.push(Screen.Volume) },
            )
        }
        Screen.Volume -> if (nowPlaying?.song == null) {
            NothingPlayingScreen(status, onRetry = phone::retry)
        } else {
            VolumeScreen(nowPlaying.volume, nowPlaying.volumeMax, onVolume = phone::volume)
        }
        is Screen.Browse -> {
            AskWhenConnected(status, screen.ref) { phone.requestList(screen.ref) }
            val page = phone.list(screen.ref)
            if (page == null) {
                WaitingScreen(status, phone.problem(screen.ref), onRetry = { retry(phone, status) { phone.requestList(screen.ref) } })
            } else {
                val origin = if (screen.ref.kind == Ref.Kind.ALBUM) Origin.ALBUM else Origin.PLAYLIST
                ListScreen(
                    page = page,
                    playingSongId = playingId,
                    status = status,
                    onPlay = {
                        phone.play(screen.ref, origin = origin)
                        toNowPlaying()
                    },
                    onShuffle = {
                        phone.play(screen.ref, shuffle = true, origin = origin)
                        toNowPlaying()
                    },
                    onSong = { index, song ->
                        phone.play(screen.ref, startIndex = index, startSongId = song.ref.id, origin = origin)
                        toNowPlaying()
                    },
                    onList = { navigator.push(Screen.Browse(it.ref)) },
                    onLoadMore = { phone.loadMore(screen.ref) },
                    onRetry = phone::retry,
                )
            }
        }
        is Screen.Search -> {
            AskWhenConnected(status, screen.query) { phone.requestSearch(screen.query) }
            val results = phone.search(screen.query)
            if (results == null) {
                WaitingScreen(status, phone.searchProblem(screen.query), onRetry = { retry(phone, status) { phone.requestSearch(screen.query) } })
            } else {
                SearchScreen(
                    results = results,
                    playingSongId = playingId,
                    status = status,
                    onSong = {
                        phone.play(it.ref, origin = Origin.SEARCH)
                        toNowPlaying()
                    },
                    onList = { navigator.push(Screen.Browse(it.ref)) },
                    onArtist = {
                        phone.play(it.ref, origin = Origin.SEARCH)
                        toNowPlaying()
                    },
                    onRetry = phone::retry,
                )
            }
        }
    }
}

/**
 * Asks the phone for what a screen shows: when the screen opens with the link up, and again each
 * time the link comes back after being away. Whether that goes to the phone or is answered from
 * a copy already on the watch is the link's to decide.
 */
@Composable
private fun AskWhenConnected(status: LinkStatus, key: Any? = null, ask: () -> Unit) {
    val connected = status == LinkStatus.OnPhone
    val latest by rememberUpdatedState(ask)
    LaunchedEffect(connected, key) {
        if (connected) latest()
    }
}

/**
 * The way out of "Phone away": Bluetooth's settings when Bluetooth is off, the pairing page when
 * the watch is not paired (the watch's own Bluetooth settings cannot pair it with InterTune on the
 * phone), another try otherwise.
 */
private fun onAway(context: Context, phone: Phone, navigator: Navigator, reason: AwayReason) {
    when (reason) {
        AwayReason.BLUETOOTH_OFF -> try {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            phone.retry()
        }
        AwayReason.NOT_PAIRED -> navigator.push(Screen.Pairing)
        else -> phone.retry()
    }
}

/** Try again on a screen whose answer did not come: the link first if it is down, the question again if it is up. */
private fun retry(phone: Phone, status: LinkStatus, ask: () -> Unit) {
    if (status == LinkStatus.OnPhone) ask() else phone.retry()
}

@Preview(name = "The app as it opens", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun WearAppPreview() = WearApp(remember { SamplePhone() })

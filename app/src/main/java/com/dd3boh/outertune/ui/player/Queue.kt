/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 O⁠ute⁠rTu⁠ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.ui.component.wheelTick
import com.dd3boh.outertune.ui.component.hapticsLive
import androidx.compose.ui.platform.LocalView
import android.os.SystemClock
import androidx.compose.ui.focus.focusProperties
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.utils.ActivityLog
import android.content.res.Configuration
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Timeline
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.LocalAppScope
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.screens.mix.MixNextLine
import com.dd3boh.outertune.ui.screens.mix.MixQueueChip
import com.dd3boh.outertune.constants.CONTENT_TYPE_SONG
import com.dd3boh.outertune.constants.InsetsSafeE
import com.dd3boh.outertune.constants.InsetsSafeS
import com.dd3boh.outertune.constants.InsetsSafeSE
import com.dd3boh.outertune.constants.InsetsSafeSTE
import com.dd3boh.outertune.constants.InsetsSafeT
import com.dd3boh.outertune.constants.ListItemHeight
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.LockQueueKey
import com.dd3boh.outertune.constants.MiniPlayerHeight
import com.dd3boh.outertune.constants.PlayerHorizontalPadding
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.constants.SeekIncrement
import com.dd3boh.outertune.constants.SeekIncrementKey
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.PlaylistSongMap
import com.dd3boh.outertune.extensions.mediaItems
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.extensions.move
import com.dd3boh.outertune.extensions.supportsWideScreen
import com.dd3boh.outertune.extensions.toMediaItem
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import com.dd3boh.outertune.together.guestArranges
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.constants.SyncMode
import com.dd3boh.outertune.constants.YtmSyncModeKey
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.addAndSay
import com.dd3boh.outertune.extensions.toEnum
import com.dd3boh.outertune.utils.NotSaved
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.ui.component.BottomSheet
import com.dd3boh.outertune.ui.component.BottomSheetState
import com.dd3boh.outertune.ui.component.BufferedSheetScrollConnection
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.playback.AdaptiveNote
import com.dd3boh.outertune.playback.AdaptiveQueue
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Radio
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.FailedNote
import com.dd3boh.outertune.ui.component.openProxySetting
import com.dd3boh.outertune.playback.QueueStart
import com.dd3boh.outertune.ui.component.Feel
import com.dd3boh.outertune.ui.component.FloatingFooter
import com.dd3boh.outertune.ui.component.SelectHeader
import com.dd3boh.outertune.ui.component.buttonFeel
import com.dd3boh.outertune.ui.component.repeatFeel
import com.dd3boh.outertune.ui.component.felt
import com.dd3boh.outertune.ui.component.SwipeToRemoveBox
import com.dd3boh.outertune.ui.component.SwipeToRemoveState
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.LongPressLabel
import com.dd3boh.outertune.ui.component.button.ResizableIconButton
import com.dd3boh.outertune.ui.component.items.MediaMetadataListItem
import com.dd3boh.outertune.ui.dialog.TextFieldDialog
import com.dd3boh.outertune.ui.menu.PlayerMenu
import com.dd3boh.outertune.ui.menu.QueueMenu
import com.dd3boh.outertune.utils.QueueToPlaylist
import com.dd3boh.outertune.utils.queueLengthText
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import com.dd3boh.outertune.ui.utils.GlassSpec
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.utils.LocalGlassPlain
import com.dd3boh.outertune.ui.utils.plainPanel
import com.dd3boh.outertune.ui.utils.STILL_ALPHA
import com.dd3boh.outertune.ui.utils.ellipsisLetterSpacing
import com.dd3boh.outertune.ui.utils.stillGlass
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.LocalDateTime
import kotlin.math.roundToInt
import com.dd3boh.outertune.utils.Toaster

/** The adaptive queue's note in words: see AdaptiveNote. */
@Composable
private fun adaptiveNoteText(note: AdaptiveNote.Note): String = when (note.kind) {
    AdaptiveNote.Kind.LIKE -> pluralStringResource(R.plurals.adaptive_note_like, note.count, note.count, note.title.orEmpty())
    AdaptiveNote.Kind.AFTER_SKIP -> pluralStringResource(R.plurals.adaptive_note_after_skip, note.count, note.count)
    AdaptiveNote.Kind.HABITS -> pluralStringResource(R.plurals.adaptive_note_habits, note.count, note.count)
    AdaptiveNote.Kind.FINISH -> pluralStringResource(R.plurals.adaptive_note_finish, note.count, note.count)
    AdaptiveNote.Kind.DROPPED -> pluralStringResource(R.plurals.adaptive_note_dropped, note.count, note.count)
}

/**
 * Songs shown beyond the one playing while the far end is being chosen.
 *
 * Four, matching what the planner leaves untouched, so everything on screen is genuinely settled
 * and nothing listed can be taken away while somebody is looking at it.
 */
private const val ADAPTIVE_VISIBLE_AHEAD = 4

/**
 * How a dragged row comes and goes from beside the held row (QueueHeld.beside): the spring the reorder library puts a row
 * down with, so that let go the two of them make one straight way to its place.
 */
private val HandGlide = spring<Float>(stiffness = Spring.StiffnessMediumLow)

/** What Smart Shuffle's one-tap keep did (Unreleased.SMART_SHUFFLE): kept in the playlist [Kept.name], not, or the picker instead. */
private sealed interface SmartOneTap {
    data class Kept(val name: String) : SmartOneTap
    data object NotKept : SmartOneTap
    data object Picker : SmartOneTap
}

/**
 * What one removal by hand (a swipe, or the pill's Remove from queue) told the rest of the app, for its Undo to
 * take back: the adaptive queue's note of each song taken out (MusicService.noteRemovedByHand), and the time
 * the listening log's REMOVED_FROM_QUEUE rows were noted from. And for a removal that takes every song the queue
 * has: the queue as it stood before ([whole]), and the queue itself once it went with them ([dropped]).
 */
private class RemovalNotes(val at: Long, val whole: QueueUndo.Whole? = null) {
    val removals = ArrayList<AdaptiveQueue.Heard.Removal>()
    var dropped: QueueUndo.Dropped? = null
    /** Smart Shuffle's songs the removal turned down with Not this one (Unreleased.SMART_SHUFFLE), its Undo taking it back. */
    val notThis = ArrayList<MediaMetadata>()
}

/**
 * How far the finger can go past the top of the queue, in a scroll that moved the list first,
 * before the queue's sheet comes down with it (BufferedSheetScrollConnection): all the way. A
 * quick scroll up through a long queue runs on past the top, and with no room the rest of that
 * movement dragged the queue shut, or a flick threw it shut; one song's row of room (64 dp) was
 * not enough. So a scroll that started in the list never closes the queue, however far or fast it
 * runs on: closing it takes a pull that starts with the list at its top, which moves the queue at
 * once, as before.
 */
internal val QueueOvershootBuffer = Dp.Infinity

/**
 * A pull down that starts with the queue at its top, as every pull does on a queue too short to
 * scroll (Auto queue shows only a few songs ahead): the queue stays put for the first 48 dp of it,
 * so a small movement of the finger never closes it.
 */
internal val QueuePullDeadZone = 48.dp

/**
 * How far the queue itself has to have come down before a flick throws it shut, a song's row.
 * Short of that, letting go puts it back open; a slow drag past halfway still closes it.
 */
internal val QueueFlingAfter = 64.dp

/**
 * Puts the list at [index] once its rows reach that far, and says whether it did. Rows just put
 * into the list are laid out a frame later, and a scroll asked for before then is cut to the top.
 * Done once per opening, that was never put right, so the queue opened at its first song instead
 * of the one playing (his report, 26 Oct 2026). A few songs stay in sight above it: see
 * [queueRowsAbove].
 */
internal suspend fun LazyListState.scrollToWhenLaidOut(index: Int): Boolean {
    if (index < 0) return false
    withTimeoutOrNull(2_000) { snapshotFlow { layoutInfo.totalItemsCount }.first { it > index } } ?: return false
    val info = layoutInfo
    val visible = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
    val above = queueRowsAbove(visible, info.visibleItemsInfo.firstOrNull()?.size ?: 0)
    scrollToItem((index - above).coerceAtLeast(0))
    return true
}

/**
 * How many songs show above the one playing when the queue opens (#80, 4 Nov 2026): about a third
 * of the list in sight, rounded, three at most, so what came before it is there without scrolling.
 * Cut down instead of rounded, the Pixel 5 showed two, a hair short of the reporter's three. None
 * before the rows are laid out.
 */
internal fun queueRowsAbove(visibleHeight: Int, rowHeight: Int): Int =
    if (visibleHeight <= 0 || rowHeight <= 0) 0 else (visibleHeight * 0.3f / rowHeight).roundToInt().coerceIn(0, 3)

/**
 * The queue's own link from a list to its sheet, with [QueueOvershootBuffer]. Only the queue has
 * it: the player's sheet keeps preUpPostDownNestedScrollConnection over its artwork and lyrics, and
 * the cast picker its own pull, as they were. The queue is the long list that gets scrolled fast,
 * where running into its top closed the sheet by accident. One for each list, since it holds the
 * state of the gesture it is in. Null without a sheet (the tablet's side pane).
 */
@Composable
private fun rememberQueueSheetScroll(queueState: BottomSheetState?): NestedScrollConnection? {
    val density = LocalDensity.current
    return remember(queueState, density) {
        queueState?.let {
            with(density) {
                BufferedSheetScrollConnection(it, QueueOvershootBuffer.toPx(), QueuePullDeadZone.toPx(), QueueFlingAfter.toPx())
            }
        }
    }
}

@Composable
fun QueueSheet(
    state: BottomSheetState,
    onTerminate: () -> Unit,
    playerBottomSheetState: BottomSheetState,
    onBackgroundColor: Color,
    navController: NavController,
    modifier: Modifier = Modifier,
    /**
     * Whether the collapsed sheet shows its handle, the arrow that pulls it up. Off when the queue
     * opens from a button instead, where the sheet collapses to nothing and only ever comes up
     * from that button.
     */
    showHandle: Boolean = true,
    /**
     * Whether the open sheet is laid out for a small window: the bar at its bottom has no
     * transport controls, which the player has a back press away, and keeps the queue's title to
     * one line. On a keypad phone those two took all the height and left none for the songs.
     */
    compact: Boolean = false,
    /**
     * What the player draws behind itself, the artwork and its gradient, for the bar at the foot
     * of the queue to be a pane of glass over (Liquid glass). The sheet itself stays one colour.
     * Null for the bar as it was.
     */
    backdrop: LayerBackdrop? = null,
    glassIntensity: Float = 1f,
    /**
     * Whether Back from the open queue closes the whole player and leaves the queue open in it, so
     * that the player opens on the queue next time (queueBack). Off, Back puts the queue down. A
     * selection or a search in it is left first either way, by its own handlers further in.
     */
    backClosesPlayer: Boolean = false,
) {
    Log.v("QueueSheet", "Q-1")
    val haptic = LocalHapticFeedback.current
    BottomSheet(
        state = state,
        backMoves = if (backClosesPlayer) playerBottomSheetState else state,
        background = {
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))
                    .fillMaxSize()
            )
        },
        modifier = modifier,
        collapsedContent = {
            Log.v("QueueSheet", "Q-2")
            if (showHandle) Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
            ) {
                IconButton(onClick = {
                    state.expandSoft()
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                }) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandLess,
                        tint = onBackgroundColor,
                        // The arrow under the player that opens the queue had no name either.
                        contentDescription = stringResource(R.string.queue),
                    )
                }
            }
        },
    ) {
        QueueContent(
            queueState = state,
            onTerminate = onTerminate,
            playerState = playerBottomSheetState,
            navController = navController,
            compact = compact,
            backdrop = backdrop,
            glassIntensity = glassIntensity,
        )
    }
}

@Composable
fun QueueScreen(
    onTerminate: () -> Unit,
    playerBottomSheetState: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)
                    .add(WindowInsets(bottom = MiniPlayerHeight))
            )
    ) {
        QueueContent(
            onTerminate = onTerminate,
            playerState = playerBottomSheetState,
            navController = navController
        )
    }
}

@OptIn(FlowPreview::class)
@Composable
fun BoxScope.QueueContent(
    queueState: BottomSheetState? = null,
    playerState: BottomSheetState,
    onTerminate: () -> Unit,
    navController: NavController,
    /**
     * Show only the up-next song list, without the saved-queues panel beside it.
     *
     * For the tablet player's side pane. That pane is already half the screen, so the normal
     * landscape split would squeeze the up-next list into a quarter of the display, and picking a
     * different saved queue belongs with the rest of the queue management in the slide-up sheet
     * rather than permanently occupying the player.
     */
    songsOnly: Boolean = false,
    /** Whether to lay the bar at the bottom out for a small window, see [QueueSheet]. */
    compact: Boolean = false,
    /** For the bar's controls as glass, see [QueueSheet]. */
    backdrop: LayerBackdrop? = null,
    glassIntensity: Float = 1f,
) {
    Log.v("QueueContent", "QC-1")
    val context = LocalContext.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val qb = playerConnection.service.queueBoard

    // preferences
    var lockQueue by rememberPreference(LockQueueKey, defaultValue = false)

    // Listen together: a guest that follows plays the room's queue, which only the person in control changes
    // (queueIsTheRooms). Its songs are not dragged, swiped away or removed here, and a line says whose they are. Only
    // those two are read from the room's status, through derivedStateOf: the status changes four times a second while
    // a guest follows a room that plays (its drift), and the whole queue would be composed again each time.
    val room by playerConnection.service.together.collectAsState()
    val roomStatus = room?.status?.collectAsState()
    val roomsQueue by remember(roomStatus) {
        derivedStateOf { roomStatus?.value.let { queueIsTheRooms(inRoom = it != null, leading = it?.leading == true, ownWay = it?.ownWay == true) } }
    }
    val roomLeaderName by remember(roomStatus) { derivedStateOf { roomStatus?.value?.leaderName } }
    // InterTune's developer in control: his name lit in the line (TogetherDev).
    val roomLeaderDev by remember(roomStatus) { derivedStateOf { roomStatus?.value?.members?.any { it.leader && it.dev } == true } }
    // Unless the host lets everyone change the queue and the person in control takes a guest's changes (guestArranges):
    // then a guest moves and removes songs here as ever, all but the one playing, and each change goes to the person in
    // control (TogetherSession.arrangeMoved, arrangeRemoved), whose next queue brings it to everyone.
    val roomArranges by remember(roomStatus) { derivedStateOf { roomStatus?.value?.let(::guestArranges) == true } }
    val roomReadOnly = roomsQueue && !roomArranges

    // player
    val currentWindowIndex by playerConnection.currentWindowIndex.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val playbackState by playerConnection.playbackState.collectAsState()

    // player controls
    val shuffleModeEnabled by playerConnection.shuffleModeEnabled.collectAsState()
    // With Smart Shuffle (Unreleased.SMART_SHUFFLE) the button's third look, and its name; without it, Shuffle's two,
    // from the player's shuffle alone, and nothing of Smart Shuffle's is read.
    val shuffleStep = if (Unreleased.SMART_SHUFFLE) playerConnection.shuffleStep.collectAsState().value
        else SmartShuffle.step(shuffleModeEnabled, smart = false)
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    // A guest who listens in a room: the bar's transport shown disabled, its play button a mute (RoomListen).
    val roomListens by playerConnection.roomListens.collectAsState()
    val roomMuteButton by playerConnection.roomMuteButton.collectAsState()
    val roomMuted by playerConnection.roomMuted.collectAsState()
    val repeatMode by playerConnection.repeatMode.collectAsState()
    val seekIncrement by rememberEnumPreference(
        key = SeekIncrementKey,
        defaultValue = SeekIncrement.OFF
    )

    // ui
    val wideScreen = context.supportsWideScreen()
    val landscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE && wideScreen

    val queueWindows by playerConnection.queueWindows.collectAsState()
    // Songs put into the restored queue before play, which the fallback list below shows.
    val unloadedQueueChanged by playerConnection.service.unloadedQueueChanged.collectAsState()

    // multi queue vars
    val fallBackQueue = if (queueWindows.isEmpty()) qb.getCurrentQueue() else null
    // The list of queues opens from its button only. It used to open by itself whenever the player
    // held nothing yet, after an update or a restart and on the first frame or two of an opening,
    // and then put a list of queues where the songs should be.
    var mqExpand by remember { mutableStateOf(false) }
    var detachedHead by remember { mutableStateOf(fallBackQueue != null) }
    var detachedQueue by remember { mutableStateOf<MultiQueueObject?>(fallBackQueue) }

    /**
     * The queue the fallback seeded us with, captured alongside the remembers above, and again
     * when the board comes to hold another object for it (the effect under exitDetachHead's).
     *
     * Used to tell "we are detached because nothing had loaded yet" apart from "the user picked a
     * queue to preview". Only the first is safe to clear automatically.
     */
    var fallbackSeed by remember { mutableStateOf(fallBackQueue, referentialEqualityPolicy()) }
    // The queue the player will play, shown before play after a restart. The player holds nothing
    // yet, so these rows are the queue board's own: they can be dragged, and a move goes to the
    // board alone, which saves it. A queue picked from the list to look at is not this one.
    val movesStoredQueue = detachedHead && detachedQueue != null && detachedQueue === fallbackSeed && queueWindows.isEmpty()
    // The bar's controls work for the player's queue and for that stored queue before play: the first
    // tap loads it, as the mini player's play does (#127: after a restart they were all greyed out and
    // did nothing). Only a queue picked from the list to look at leaves them off.
    val barWorks = !detachedHead || movesStoredQueue
    // The shown queue's place, read again when the stored queue is said to have changed: a move
    // there takes the place along with the song that will play, and the lit row has to follow it.
    val detachedPlace = remember(detachedQueue, unloadedQueueChanged) { detachedQueue?.getQueuePosShuffled() }
    val detachedSongs = remember(detachedQueue, unloadedQueueChanged) { QueueRows.of(detachedQueue?.getCurrentQueueShuffled().orEmpty()) }
    // Filled as the sheet is composed, and not only by the effect further down, which runs a frame later: on an
    // opening the list of queues showed empty, "No queues" and then its rows, and the queue playing was lit a
    // moment after the others (15 Nov 2026, a phone on its side). The effect still keeps both up to date.
    val queuesKnown by playerConnection.service.qbInit.collectAsState()
    val mutableQueues = remember {
        mutableStateListOf<MultiQueueObject>().apply { if (queuesKnown) addAll(qb.getAllQueues().distinctBy { it.id }) }
    }
    var playingQueue by remember { mutableIntStateOf(if (queuesKnown) qb.getAllQueues().indexOf(qb.getCurrentQueue()) else -1) }


    /**
     * SONG LIST
     */
    val mutableSongs = remember { mutableStateListOf<MediaMetadata>() }
    // Which of the player's lists mutableSongs was last filled from, by the effect that fills it.
    var songsFrom by remember { mutableStateOf<List<Timeline.Window>?>(null) }
    // Which queue the list was last put at its playing song for. Null until this opening's first.
    var scrolledFor by remember { mutableStateOf<String?>(null) }
    val lazySongsListState = rememberLazyListState()

    // multiselect
    var inSelectMode by remember {
        mutableStateOf(false)
    }
    val selectedItems = remember { mutableStateListOf<Int>() }
    val onExitSelectionMode = {
        inSelectMode = false
        selectedItems.clear()
    }
    // A swipe on a picked song moves every picked row on screen as one, and they go together (#141, Ti-Die's
    // extra: "allow swiping away an entire selection, the same way you'd do with one song"). The rows it took
    // stay slid out while the list lets them go: the selection is cleared as they leave, which must not bring
    // them back to rest on their way out. Back at rest for the next selection, or an Undo.
    val pickedSwipe = remember { SwipeToRemoveState() }
    var pickedLeaving by remember { mutableStateOf(emptySet<Int>()) }
    val pickedSwipeRests = {
        pickedLeaving = emptySet()
        pickedSwipe.rest()
    }

    fun exitDetachHead() {
        detachedHead = false
        detachedQueue = null // detachedQueue should only exist in detached mode
        onExitSelectionMode()
    }

    /**
     * A queue with nothing left in it once songs were taken out goes, as the queue list's own Delete
     * takes one: the next queue is loaded, paused, or with no queue left the player closes. It used
     * to stay, empty: the sheet said "No queues" over a bar still naming it "1 / 0", the mini player
     * stayed on with no song and no cover (a tester's screenshot, 9 Nov 2026), and its last songs
     * came back at the next start, since an empty queue is never saved.
     *
     * So it still goes at once, and the removal's Undo brings it back (his pick of 19 Nov 2026,
     * Select all included): the queue that went is handed back, emptied, with the one current
     * after it, and is held aside while the message shows (offerUndo). Nothing empty stays on
     * screen meanwhile, and an app closed meanwhile starts without it, as if the message had gone.
     */
    val dropIfEmptied: () -> QueueUndo.Dropped? = drop@{
        val emptied = qb.getCurrentQueue()?.takeIf { it.getSize() == 0 } ?: return@drop null
        playerConnection.player.pause()
        val remainingQueues = qb.deleteQueue(emptied)
        // The queue now current, once its songs are read: a saved queue's are read when first needed
        // (SavedSongs), off the main thread here, the player holding nothing meanwhile.
        qb.setCurrQueueWhenRead(playerConnection.scope)
        exitDetachHead()
        if (remainingQueues < 1) onTerminate()
        QueueUndo.Dropped(emptied, qb.getCurrentQueue()?.id)
    }
    // The queue as it stands, when a removal is about to take [count] songs and that is every song it has: for the
    // Undo of a queue that goes with them. Read before the first song goes, while the player is still on its song.
    val wholeBefore: (Int) -> QueueUndo.Whole? = { count ->
        qb.getCurrentQueue()?.takeIf { it.getSize() in 1..count }?.let { q ->
            val loaded = playerConnection.player.mediaItemCount > 0
            QueueUndo.Whole.of(
                q,
                position = if (loaded) playerConnection.player.currentPosition else q.lastSongPos,
                playing = loaded && playerConnection.player.playWhenReady,
            )
        }
    }
    // Undo for songs taken out by hand: a swipe, the pill's button and the menu's entry (the owner's pick of 11 Nov
    // 2026, after testers hit Remove from queue by mistake). A small message says for a few seconds what went,
    // and Undo puts the songs back where they were, in order, into the queue they came out of: the queue board
    // first, which saves, then the player when it holds the queue, or the saved queue alone before play, as a
    // removal does. What is playing, and where it is, are not asked about: the player moves its own place along
    // as songs come in above it, and the queue keeps its place on the song it was on.
    val snackbarHostState = LocalSnackbarHostState.current
    val undoLabel = stringResource(R.string.undo)
    // The message is the app's (MainActivity draws it over the player) and is shown from the app's scope. From
    // this sheet's own scope it went with the sheet: the sheet's content is there only while it is open, so
    // putting the queue down (a drag, Back, closing the player) cancelled the scope, Material cleared the message
    // at once, ten seconds early, and the songs could no longer be put back. So Undo works on the queue board and
    // the player, which the sheet reads its rows from when it opens again; this sheet's own copy of the rows is
    // kept in step only while the sheet is still there.
    val appScope = LocalAppScope.current
    val sheetHere = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { sheetHere[0] = false } }
    // Undo of a removal that took every song a queue had, the queue gone with them (dropIfEmptied): it comes back
    // as it stood, every song in its place, on the song it was on and from where it was in it, and plays on if it
    // was playing. Only while nothing else has been put on meanwhile: the queue current after it went, or none, is
    // still the current one. The rows follow the player when the sheet is there.
    val bringBackDropped: (QueueUndo.Dropped, QueueUndo.Whole, List<QueueUndo.Taken<MediaMetadata>>, RemovalNotes) -> Unit = back@{ dropped, whole, taken, notes ->
        if (qb.getCurrentQueue()?.id != dropped.after) return@back
        QueueUndo.refill(dropped.queue, whole)
        if (!qb.bringBack(dropped.queue)) return@back
        pickedSwipeRests()
        if (whole.playing) {
            // As a queue picked from the list starts: prepare() first, for a player stopped meanwhile.
            playerConnection.player.prepare()
            playerConnection.player.playWhenReady = true
        }
        for (removal in notes.removals.asReversed()) playerConnection.service.notePutBackByHand(removal)
        for (t in taken) ActivityLog.takeBack(database, t.song.id, SignalKind.REMOVED_FROM_QUEUE, notes.at)
        for (song in notes.notThis) playerConnection.service.smartNotThisUndone(song)
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    // The removal also told the adaptive queue (its artists a skip, its title turned down, its mark as put in
    // by hand gone) and the listening log (REMOVED_FROM_QUEUE): Undo takes those back too, or in a radio the
    // next pass found the song turned down and put a fresh pick in its place.
    val putBackTaken: (Long, List<QueueUndo.Taken<MediaMetadata>>, RemovalNotes) -> Unit = put@{ queueId, taken, notes ->
        val queue = qb.getCurrentQueue()?.takeIf { it.id == queueId } ?: return@put
        // Songs a swipe of the picked ones took come back at rest, not slid out.
        pickedSwipeRests()
        val loaded = playerConnection.player.mediaItemCount > 0
        for (at in QueueUndo.insertions(taken, queue.getSize())) {
            val held = qb.putBack(queue, at.place, at.song)
            if (loaded) playerConnection.player.addMediaItem(at.place, held.toMediaItem())
            if (sheetHere[0]) mutableSongs.add(at.place.coerceIn(0, mutableSongs.size), held)
        }
        for (removal in notes.removals.asReversed()) playerConnection.service.notePutBackByHand(removal)
        for (t in taken) ActivityLog.takeBack(database, t.song.id, SignalKind.REMOVED_FROM_QUEUE, notes.at)
        for (song in notes.notThis) playerConnection.service.smartNotThisUndone(song)
        if (!loaded) playerConnection.storedQueueEdited()
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    val offerUndo: (Long?, List<QueueUndo.Taken<MediaMetadata>>, RemovalNotes) -> Unit = offer@{ queueId, taken, notes ->
        if (queueId == null || taken.isEmpty()) return@offer
        // A queue that went with its last songs (dropIfEmptied) is held here for its Undo, as it stood before; any
        // other is still on the board, the current one, with songs in it to put these back among.
        val whole = notes.whole?.takeIf { notes.dropped?.queue?.id == queueId }
        if (whole == null) qb.getCurrentQueue()?.takeIf { it.id == queueId && it.getSize() > 0 } ?: return@offer
        val message = if (taken.size == 1) {
            context.getString(R.string.queue_removed_one, taken[0].song.title)
        } else {
            context.resources.getQuantityString(R.plurals.queue_removed_songs, taken.size, taken.size)
        }
        appScope.launch {
            // A second removal while the bar shows replaces it: only the last can be undone.
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                val dropped = notes.dropped
                if (whole != null && dropped != null) bringBackDropped(dropped, whole, taken, notes) else putBackTaken(queueId, taken, notes)
            }
        }
    }
    // Undo ends here

    // The songs picked, taken out of the queue in one go, each as a swipe takes one: the last place
    // first, so the places still to go keep their songs. Offered where the rows are the queue being
    // listened to: unlocked, and the one playing or the one that will play before play after a
    // restart (movesStoredQueue), not another queue looked at from the list. Before play the player
    // holds nothing, and it is not asked to remove what it does not hold: the songs come out of the
    // queue board alone, as a drag moves them, and the song on the mini player is read from the
    // board again, since the one it showed may be among them. A song in the queue twice shows both
    // rows picked, so both go. Not in the room's queue on a guest that may not change it (roomReadOnly): they came back.
    val removeSelected: (() -> Unit)? = if (lockQueue || roomReadOnly || (detachedHead && !movesStoredQueue)) null else {
        {
            val picked = selectedItems.toSet()
            val places = mutableSongs.indices.filter { mutableSongs[it].hashCode() in picked }.sortedDescending()
            val loaded = playerConnection.player.mediaItemCount > 0
            val queueId = qb.getCurrentQueue()?.id
            val taken = ArrayList<QueueUndo.Taken<MediaMetadata>>()
            val notes = RemovalNotes(at = System.currentTimeMillis(), whole = wholeBefore(places.size))
            for (place in places) {
                val song = mutableSongs.getOrNull(place) ?: continue
                // Never the song the room plays, on a guest, nor those before it: what plays now and what has played are
                // the person in control's (roomRowFixed).
                if (roomRowFixed(roomReadOnly, roomArranges, place, currentWindowIndex)) continue
                if (qb.removeCurrentQueueSong(place)) {
                    notes.removals += playerConnection.service.noteRemovedByHand(song)
                    ActivityLog.note(context, database, song.id, SignalKind.REMOVED_FROM_QUEUE)
                    if (loaded) playerConnection.player.removeMediaItem(place)
                    mutableSongs.removeAt(place)
                    taken += QueueUndo.Taken(place, song)
                    if (roomArranges) room?.arrangeRemoved(song.id)
                }
            }
            notes.dropped = dropIfEmptied()
            if (!loaded) playerConnection.storedQueueEdited()
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            // Not on a guest: the next queue from the person in control would take an Undo back.
            if (!roomArranges) offerUndo(queueId, taken, notes)
            onExitSelectionMode()
        }
    }
    // A picked row swiped away (#141): the picked songs go as the menu's Remove from queue takes them, with its
    // Undo. It says yes when songs went, and the rows stay slid out; when none could go, they slide back.
    val removePickedSwiped: () -> Boolean = swipe@{
        val remove = removeSelected ?: return@swipe false
        val before = mutableSongs.size
        pickedLeaving = selectedItems.toSet()
        remove()
        val went = mutableSongs.size < before
        if (!went) pickedLeaving = emptySet()
        went
    }
    // The rows it took are gone from the list well within a second; then it rests for the next selection.
    LaunchedEffect(pickedLeaving) {
        if (pickedLeaving.isEmpty()) return@LaunchedEffect
        delay(1_000)
        pickedSwipeRests()
    }

    // search
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    var searchQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    // Derived rather than remembered against mutableSongs. That is one list object whatever it
    // holds, so a remembered filter only ever ran again when the query changed, and results
    // outlived the queue they came from.
    val filteredSongs by remember {
        derivedStateOf {
            val text = searchQuery.text
            if (text.isEmpty()) mutableSongs.toList()
            else mutableSongs.filter { song ->
                song.title.contains(text, ignoreCase = true)
                        || song.artists.fastAny { it.name.contains(text, ignoreCase = true) }
            }
        }
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching && (queueState == null || queueState.isExpanded)) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(query) {
        snapshotFlow { searchQuery }.debounce { 300L }.collectLatest {
            if (searchQuery.text != query.text) {
                searchQuery = query
            }
        }
    }

    if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    } else if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    }


    // With Liquid glass on (a backdrop handed in), the list runs on under the bar: it is the picture
    // the bar's pane looks through, and the bar's height is the room left under its last row.
    // Upright that list is the songs, on its side the queues, which is what the bar stands under
    // there. Where the bar stands goes by Liquid glass alone, whatever the pane is drawn as.
    val listUnderBar = backdrop != null
    var barHeight by remember { mutableStateOf(0.dp) }

    // reorder
    // A drag has moved its row on screen, and the queue has not been told: it is once the row is let go.
    var dragMoved by remember { mutableStateOf(false) }
    val hand = remember { QueueHand() }
    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazySongsListState,
        // No status bar on top: the song list stops at its edge (see songList). At the foot the bar of controls counts
        // where the list runs on under it: a drag scrolled the list only once the finger was over the glass, past the
        // song held above it, and a row let go there lay under the bar. A row's height at each edge, the held row's.
        scrollThresholdPadding = WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            .union(WindowInsets(bottom = if (listUnderBar && !landscape) barHeight else 0.dp))
            .add(WindowInsets(top = ListItemHeight, bottom = ListItemHeight))
            .asPaddingValues()
    ) { from, to ->
        // Positions in the queue, found by the rows' keys. The indices handed over are the list's,
        // which need not be the queue's: when the adaptive queue's note sat above the songs as a
        // row of its own, every move landed one song off, and dragging the last song up asked for
        // a position past the end of the queue and crashed. A row added to the list later must not
        // bring that back.
        val fromIndex = mutableSongs.indexOfFirst { QueueRows.key(it) == from.key }
        val toIndex = mutableSongs.indexOfFirst { QueueRows.key(it) == to.key }
        if (fromIndex < 0 || toIndex < 0) return@rememberReorderableLazyListState
        dragMoved = true
        mutableSongs.move(fromIndex, toIndex)
    }
    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging && dragMoved) {
            // The queue as it is by now, the player's or, before the first play, the saved one: a song can have started,
            // come in or gone while the row was in hand (QueueRows.dropped).
            val loaded = playerConnection.player.mediaItemCount > 0
            val now = QueueRows.of(
                if (loaded) playerConnection.queueWindows.value.mapNotNull { it.mediaItem.metadata }
                else qb.getCurrentQueue()?.getCurrentQueueShuffled().orEmpty()
            )
            QueueRows.dropped(now, mutableSongs, hand.row)?.let { (from, to) ->
                qb.moveSong(from, to)
                if (loaded) {
                    playerConnection.player.moveMediaItem(from, to)
                } else {
                    // Nothing the player reports says the stored queue changed: the artwork
                    // strip and this sheet read it from the queue board again.
                    playerConnection.service.unloadedQueueChanged.value += 1
                }
                val at = mutableSongs.indexOfFirst { QueueRows.key(it) == hand.row }
                // Where the listener put it, the adaptive queue leaves it.
                mutableSongs.getOrNull(at)?.id?.let { playerConnection.service.noteMovedByHand(it) }
                // A guest that may change the room's queue: the person in control moves it there too (Arrange).
                if (roomArranges) mutableSongs.getOrNull(at)?.id?.let { room?.arrangeMoved(it, after = mutableSongs.getOrNull(at - 1)?.id) }
            }
            // Cleared either way. A drag dropped where it started used to leave it set, and
            // the next drag then moved from where the last one had begun.
            dragMoved = false
        }
    }

    val lazyQueuesListState = rememberLazyListState()
    var dragInfoEx by remember {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    val reorderableStateEx = rememberReorderableLazyListState(
        lazyListState = lazyQueuesListState,
        scrollThresholdPadding = WindowInsets.systemBars.add(
            WindowInsets(top = ListItemHeight, bottom = ListItemHeight)
        ).asPaddingValues()
    ) { from, to ->
        // Found by the rows' keys, as the songs are above, rather than trusting the list's indices.
        val fromIndex = mutableQueues.indexOfFirst { it.id == from.key }
        val toIndex = mutableQueues.indexOfFirst { it.id == to.key }
        if (fromIndex < 0 || toIndex < 0) return@rememberReorderableLazyListState
        val currentDragInfo = dragInfoEx
        dragInfoEx = if (currentDragInfo == null) {
            fromIndex to toIndex
        } else {
            currentDragInfo.first to toIndex
        }
        mutableQueues.move(fromIndex, toIndex)
    }
    LaunchedEffect(reorderableStateEx.isAnyItemDragging) {
        if (!reorderableStateEx.isAnyItemDragging) {
            dragInfoEx?.let { (from, to) ->
                qb.move(from, to)
                dragInfoEx = null
            }
        }
    }

    // Helpers
    /**
     * Undo the detached state that the fallback seeds on first composition.
     *
     * queueWindows is a flow, so it is empty for the first composition or two even when something
     * is already playing. That makes fallBackQueue non-null, which seeds detachedHead true. The
     * remember holding it has no key, so when the real queue arrives a moment later the value is
     * never reconsidered: the song list stays in detached mode, and detached mode disables
     * drag-to-reorder. The handles were therefore missing on every open, and came back only after
     * switching to another queue and back, because that path calls exitDetachHead.
     *
     * Only clears a detach the user did not ask for, hence the identity check against the seed.
     */
    LaunchedEffect(queueWindows.isEmpty()) {
        if (queueWindows.isNotEmpty() && detachedHead && detachedQueue === fallbackSeed) {
            exitDetachHead()
        }
    }

    /**
     * The saved queue shown before play is the board's own object, and stays the board's.
     *
     * The board is built again from the database, with new objects, whenever the music service
     * is: with nothing loaded the service ends when the app is left and a new one starts when the
     * app comes back (and after a scan, or for a new Max queues). A sheet left open across that
     * went on showing the object it was seeded with, while Remove from queue, a swipe and a drag
     * all go to the board's current queue. So the picked songs left the saved queue, the rows came
     * straight back from the old object and the bar still counted them: "the remove from queue
     * doesn't work" (a tester's video, 10 Nov 2026), and the next try took out whichever songs
     * stood at those places by then. The old object is swapped for the board's as soon as they
     * differ. A selection is of the old rows and goes with them, as when the player's list changes.
     *
     * Only the seed: a queue picked from the list to look at is not the board's current one.
     */
    val seedReplacedBy = fallBackQueue?.takeIf { detachedHead && detachedQueue === fallbackSeed && it !== fallbackSeed }
    SideEffect {
        if (seedReplacedBy != null) {
            fallbackSeed = seedReplacedBy
            detachedQueue = seedReplacedBy
            onExitSelectionMode()
        }
    }

    /**
     * How much of the queue is worth showing when the far end is being chosen as you listen.
     *
     * A few songs, not a few dozen. The point of showing any is that what comes next is settled
     * and can be relied on; past that the list would be describing decisions that have not been
     * made yet.
     */
    val adaptiveTailActive by playerConnection.service.adaptiveTailActive.collectAsState()

    // Read from the live list on every composition, not remembered. A remembered copy keyed on the
    // list's size went stale on a drag, which reorders without changing the count: the rows kept
    // the old order while the queue had the new one, so swiping a row away removed the song that
    // was now at that position rather than the one on screen, and tapping one played it. A change
    // to the hidden tail needs no key either: dropping songs changes the player's timeline, which
    // refills mutableSongs.
    //
    // Counted from the furthest song this queue has reached, not from the one playing. Counted from
    // the one playing, going back to the first song folded away every song played since, and they
    // seemed to vanish. See AdaptiveQueue.settledThrough.
    val reachedInQueue by playerConnection.service.reachedInQueue.collectAsState()
    // The songs the listener put in or moved by hand: shown with the songs ahead, not folded away
    // with the radio's (AdaptiveQueue.shownInSheet).
    val byHandInQueue by playerConnection.service.byHandInQueue.collectAsState()
    // What the adaptive queue last changed, said under the songs on show, and the songs it put in
    // that have not played, marked in their rows. Only for the live queue of a radio.
    val adaptivePicks by playerConnection.service.adaptivePicks.collectAsState()
    val adaptiveNote by playerConnection.service.adaptiveNote.collectAsState()
    val adaptiveSaying = adaptiveTailActive && !isSearching && detachedQueue == null
    // Why the radio or mix this queue was to become did not start, said under the song it left
    // alone: Val's queue of one ("Radiotemp", 1/1, Discord, 1 Nov 2026) said nothing at all.
    val radioStopped by playerConnection.service.radioStopped.collectAsState()
    // A radio YouTube gave nothing, going on from the app's own picks (LocalRadio): said under its
    // songs, so nobody takes them for YouTube's.
    val radioFromInterTune by playerConnection.service.radioFromInterTune.collectAsState()
    // The preview the sheet shows while the player holds nothing yet (after an update or a
    // restart, until something plays) is of the queue that is playing: its far end is folded
    // away like the live queue's, from the song it is at, not shown in full. Another queue looked
    // at from the list of queues still shows all of it.
    val previewOfPlaying = detachedQueue != null && detachedQueue?.id == qb.getCurrentQueue()?.id
    val foldTail = adaptiveTailActive && !isSearching && (detachedQueue == null || previewOfPlaying)
    // Smart Shuffle (Unreleased.SMART_SHUFFLE): its songs in the queue playing, marked, each with a plus to keep it and a
    // minus for Not this one, and a line under the song playing when it found nothing to mix in. For the queue playing,
    // and for the one that will play before play after a restart, which comes back marked. Read only with the flag.
    val smartPicks = if (Unreleased.SMART_SHUFFLE) playerConnection.service.smartPicks.collectAsState().value else emptySet()
    val smartOn = Unreleased.SMART_SHUFFLE && playerConnection.service.smartOn.collectAsState().value
    val smartList = if (Unreleased.SMART_SHUFFLE) playerConnection.service.smartList.collectAsState().value else null
    val smartNothing = if (Unreleased.SMART_SHUFFLE) playerConnection.service.smartNothing.collectAsState().value else null
    val smartSaying = Unreleased.SMART_SHUFFLE && !isSearching && (detachedQueue == null || previewOfPlaying)
    // Why it found nothing to mix in, while it is on: said under the song playing.
    val smartNone = smartNothing.takeIf { smartSaying && smartOn }
    // The songs the list shows. mutableSongs is filled from the player's list by the effect below,
    // which runs only once the frame the player's list changed in has been drawn. In that frame the
    // song playing, what the queue has reached and so the fold were new already, and the songs
    // were not. Back in the app after the phone was locked with the queue open, the far end had
    // been changed meanwhile, and that frame put the new fold over the old songs: songs the queue
    // no longer held showed for a moment, then the right ones (his note of 30 Oct 2026). Until the
    // effect has caught up, the list shows the player's own songs, worked out in the same frame as
    // the fold. A drag (a row moved before the player is told) and a swipe (the row taken out before
    // the player says so) still show mutableSongs, as before.
    val playerSongs = remember(queueWindows) { QueueRows.of(queueWindows.mapNotNull { it.mediaItem.metadata }) }
    // The row in the listener's hand, until the queue was told where it went. The player's list can change meanwhile,
    // as it does whenever a song starts: the row stays where the finger has it (QueueRows.withDrag).
    val dragged = hand.row.takeIf { reorderableState.isAnyItemDragging || dragMoved }
    val songs = QueueRows.onShow(mutableSongs, playerSongs, caughtUp = songsFrom === queueWindows, preview = detachedQueue != null || fallBackQueue != null, dragged = dragged)
    val visibleSongs: List<MediaMetadata> =
        if (!foldTail) songs
        else {
            val playing = detachedQueue?.getQueuePosShuffled() ?: currentWindowIndex
            val settled = detachedQueue?.let { AdaptiveQueue.settledThrough(it.getQueuePosShuffled(), songs, { it.id }, reachedInQueue) }
                ?: AdaptiveQueue.settledThrough(currentWindowIndex, songs, { it.id }, reachedInQueue)
            songs.take(AdaptiveQueue.shownInSheet(settled, playing, songs, { it.id }, byHandInQueue, ADAPTIVE_VISIBLE_AHEAD))
        }
    val hiddenTailCount = if (isSearching) 0 else songs.size - visibleSongs.size
    // Where the song playing stands in the list on screen, or in a queue the player does not hold the song that one is
    // on: by its row's own name, not by its place in the queue (QueueRows.placeIn). A row dragged past it moves it one
    // place on screen before the player hears of it, and the row beside it was lit meanwhile, as if it played.
    val playingPlace = QueueHeld.place(detachedHead, detachedPlace, currentWindowIndex)
    val playingAt = QueueRows.placeIn(songs, (if (detachedHead) detachedSongs else playerSongs).getOrNull(playingPlace), near = playingPlace)

    // Refreshed while searching as well, and only the scroll waits for the search to close. It
    // used to stop here during a search, so Start radio from a result replaced the queue while the
    // results still showed the old one, and a tap or a swipe on them then acted on the new queue at
    // the old positions. Not keyed on the search itself, since opening one must not clear a
    // selection made before it.
    //
    // The list is put at the song playing once: when the sheet opens, and again when it comes to
    // show another queue. It used to be put there on every run of this, and this runs whenever
    // the player's list changes in any way, which it does each time a song starts (its length
    // becomes known). So a list somebody had scrolled jumped back with every new song, and with
    // every song removed or moved.
    // Also when the place of the song playing becomes known: on opening it can arrive after the list.
    LaunchedEffect(queueWindows, detachedQueue, unloadedQueueChanged, currentWindowIndex == -1) { // add to songs list & scroll
        if (detachedQueue != null) {
            val shown = QueueRows.withDrag(QueueRows.of(detachedQueue!!.getCurrentQueueShuffled()), mutableSongs, dragged)
            if (!QueueRows.same(shown, mutableSongs)) {
                mutableSongs.apply {
                    clear()
                    addAll(shown)
                }
            }
            val showing = "detached " + detachedQueue!!.id
            if (!isSearching && scrolledFor != showing) {
                // Marked done only once the list was really put there: see scrollToWhenLaidOut.
                val at = detachedQueue!!.getQueuePosShuffled()
                if (mutableSongs.size > at && lazySongsListState.scrollToWhenLaidOut(at)) scrolledFor = showing
            }
            return@LaunchedEffect
        }
        // fallback queue, for before user plays any song
        if (fallBackQueue != null) {
            return@LaunchedEffect
        }

        // Each row under a name of its own that it keeps: see QueueRows. A list that comes back
        // the same, as it does when only a song's length was learned, is left alone, and so is a
        // selection made in it. A row being dragged keeps the place the finger has given it.
        val shown = QueueRows.withDrag(playerSongs, mutableSongs, dragged)
        if (!QueueRows.same(shown, mutableSongs)) {
            mutableSongs.apply {
                clear()
                addAll(shown)
            }
            // A selection is of the list as it was: cleared with it, as it always was.
            selectedItems.clear()
        }
        songsFrom = queueWindows

        val showing = "playing " + qb.getCurrentQueue()?.id
        // Not before the song playing is in the list: queueWindows can still be empty on the
        // first run after opening, and a scroll then went to the top and counted as done.
        if (currentWindowIndex != -1 && !isSearching && scrolledFor != showing && mutableSongs.size > currentWindowIndex) {
            if (lazySongsListState.scrollToWhenLaidOut(currentWindowIndex)) scrolledFor = showing
        }
    }


    LaunchedEffect(Unit) {
        combine(snapshotFlow { qb.masterQueues.toList() }, playerConnection.service.qbInit) { updatedList, init ->
            updatedList to init
        }.collect { (updatedList, init) ->
            Log.d("Queue.kt", "Trigger loading queue. init = $init")
            if (init) {
                mutableQueues.clear()
                // Never two with the same id: the list keys queues by it (#46).
                mutableQueues.addAll(qb.getAllQueues().distinctBy { it.id })
                playingQueue = updatedList.indexOf(qb.getCurrentQueue())
            }
        }
    }

    /**
     * SAVE THE SHOWN QUEUE AS A PLAYLIST
     *
     * Non-null while the naming dialog is open, holding the name it was opened with. The default name
     * needs the library's playlist names, which live in the database, so it is worked out in the
     * coroutine that opens the dialog rather than by watching a flow the sheet has no other use for.
     */
    var saveQueueName by remember { mutableStateOf<String?>(null) }

    saveQueueName?.let { proposedName ->
        TextFieldDialog(
            icon = { Icon(imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
            title = { Text(text = stringResource(R.string.save_queue_as_playlist)) },
            initialTextFieldValue = TextFieldValue(proposedName, TextRange(proposedName.length)),
            onDismiss = { saveQueueName = null },
            onDone = { name ->
                // The list the sheet renders is the order the user is looking at, shuffled or not, so
                // it is the list that is saved. The queue itself is left alone.
                val songs = mutableSongs.toList()
                coroutineScope.launch(Dispatchers.IO) {
                    val playlist = PlaylistEntity(
                        name = name,
                        browseId = null,
                        bookmarkedAt = LocalDateTime.now(),
                        isEditable = true,
                        isLocal = true
                    )
                    val saved = runCatching {
                        database.transactionNow {
                            // A radio queue holds songs the song table has never seen, and the map's
                            // foreign key needs them there first.
                            songs.forEach { if (!songExists(it.id)) insert(it) }
                            insert(playlist)
                            val at = System.currentTimeMillis()
                            QueueToPlaylist.positions(songs.map { it.id }).forEach { (songId, position) ->
                                insert(PlaylistSongMap(playlistId = playlist.id, songId = songId, position = position, addedAt = at))
                            }
                        }
                    }.onFailure { Log.w("Queue.kt", "Could not save the queue as a playlist", it) }.isSuccess
                    if (saved) {
                        withContext(Dispatchers.Main) {
                            Toaster.show(context, context.getString(R.string.saved_as_playlist, name), Toast.LENGTH_SHORT)
                        }
                    }
                }
            }
        )
    }

    val queueHeader: @Composable ColumnScope.(Modifier) -> Unit = { modifier ->
        Log.v("QueueContent", "QC-mq_a")

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.queues_title),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ResizableIconButton(
                    icon = if (lockQueue) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    onClick = {
                        lockQueue = !lockQueue
                    },
                )

                if (!landscape) {
                    ResizableIconButton(
                        icon = Icons.Rounded.Close,
                        onClick = {
                            mqExpand = false
                            exitDetachHead()
                        },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }
        }
    }

    val queueList: @Composable ColumnScope.(PaddingValues) -> Unit = { contentPadding ->
        Log.v("QueueContent", "QC-mq_b")
        LaunchedEffect(mqExpand) { // scroll to queue
            if (mqExpand && playingQueue >= 0) {
                lazyQueuesListState.animateScrollToItem(playingQueue)
                if (currentWindowIndex != -1) {
                    lazySongsListState.scrollToItem(currentWindowIndex)
                }
            }
        }

        if (mutableQueues.isEmpty()) {
            Text(text = stringResource(R.string.queues_empty))
        }

        val queuesScroll = rememberQueueSheetScroll(queueState)
        LazyColumn(
            state = lazyQueuesListState,
            contentPadding = contentPadding,
            modifier = if (queuesScroll != null) Modifier.nestedScroll(queuesScroll) else Modifier
        ) {
            itemsIndexed(
                items = mutableQueues,
                key = { _, item -> item.id }
            ) { index, mq ->
                ReorderableItem(
                    state = reorderableStateEx,
                    // The same key as the list's. It was the queue's hash, which changes whenever
                    // the queue does and never matched a row, so a saved queue could not be dragged.
                    key = mq.id
                ) {
                    Row( // wrapper
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (playingQueue == index) {
                                    MaterialTheme.colorScheme.tertiary.copy(0.3f)
                                } else if (detachedHead && detachedQueue == mq) {
                                    MaterialTheme.colorScheme.tertiary.copy(0.1f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .combinedClickable(
                                onClick = {
                                    // Tapping a queue switches to it and plays it. It used to only
                                    // preview the queue in detached mode and wait for a second tap
                                    // on the play button in the Songs header, which is not what a
                                    // tap on a queue reads as, and detached mode also disables
                                    // drag-to-reorder while you sit in it.
                                    if (playingQueue == index) {
                                        // Already the playing queue, so there is nothing to switch
                                        // to: close the list of queues and show its songs. Before
                                        // anything was played since the app started, the player holds
                                        // none of them yet, so the songs stay on the preview of this
                                        // queue, with the play button in the Songs header.
                                        mqExpand = false
                                        if (queueWindows.isEmpty()) {
                                            detachedQueue = mq
                                            detachedHead = true
                                        } else {
                                            exitDetachHead()
                                        }
                                    } else {
                                        coroutineScope.launch(Dispatchers.Main) {
                                            isSearching = false
                                            // Its songs read first, off the main thread, when they
                                            // are not yet (SavedSongs); a queue gone meanwhile is not played.
                                            qb.songsReady(mq)
                                            if (qb.masterQueues.none { it === mq }) return@launch
                                            qb.setCurrQueue(mq, origin = PlayOrigin.QUEUE)
                                            // prepare() first, else it cannot start after playback
                                            // was stopped by an auto-skip on error.
                                            playerConnection.player.prepare()
                                            playerConnection.player.playWhenReady = true
                                            exitDetachHead()
                                        }
                                    }
                                },
                                onLongClick = {
                                    menuState.show {
                                        QueueMenu(
                                            navController = navController,
                                            mq = mq,
                                            onDismiss = menuState::dismiss
                                        )
                                    }
                                }
                            )
                    ) {
                        Row( // row contents (wrapper is needed for margin)
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(horizontal = 40.dp, vertical = 8.dp)
                                .fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.weight(1f, false)
                            ) {
                                if (!lockQueue) {
                                    ResizableIconButton(
                                        icon = Icons.Rounded.Close,
                                        onClick = {
                                            val wasPlaying = playingQueue == index
                                            // The queue that takes the place of the one playing has its
                                            // songs read before the delete, off the main thread
                                            // (SavedSongs), then the delete and its load go as one, as
                                            // before: at once when they are read already.
                                            playerConnection.scope.launch(Dispatchers.Main.immediate) {
                                                if (wasPlaying) qb.songsReady(qb.queueAfterDeleting(mq))
                                                val remainingQueues =
                                                    qb.deleteQueue(mq)
                                                if (wasPlaying) {
                                                    qb.setCurrQueue()
                                                }
                                                exitDetachHead()
                                                if (remainingQueues < 1) {
                                                    onTerminate.invoke()
                                                }
                                            }
                                        },
                                    )
                                }
                                Text(
                                    text = "${index + 1}. ${QueueStart.shownTitle(mq.title) { mq.getCurrentQueueShuffled().firstOrNull()?.title }}",
                                    maxLines = 1,
                                    overflow = TextOverflow.MiddleEllipsis,
                                    // Cut in the middle with spaced letters, this closed the app on a Huawei (#456).
                                    letterSpacing = ellipsisLetterSpacing(),
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 0.dp)
                                )
                            }

                            if (!lockQueue) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = null,
                                    modifier = Modifier.draggableHandle()
                                )
                            }
                        }
                    }
                }
            }
        }
        LazyColumnScrollbar(
            state = lazyQueuesListState,
        )
    }

    val songHeader: @Composable ColumnScope.(Modifier) -> Unit = { modifier ->
        Log.v("QueueContent", "QC-s_a")
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .fillMaxWidth()
                // The tablet's pane (songsOnly) lines its title up with what is around it: its letters start
                // over the songs' pictures, 14dp in (the row's 8dp and the picture's 6dp), and their top is level
                // with the player's cover, 24dp down (the 24sp letters start 4dp into their line); the lock
                // stands over the songs' drag handles. Upright and in the queue's sheet, as it always was.
                .then(
                    if (songsOnly) Modifier.padding(start = 14.dp, top = 20.dp, end = 24.dp, bottom = 8.dp)
                    else Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.songs),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // The switch of the playlist this queue came from, so Mix can be turned off here.
                if (Unreleased.AUTOMIX_EDITOR) MixQueueChip(Modifier.padding(start = 12.dp))
            }

            // The lock normally lives in the saved-queues header, which songsOnly hides. Locking
            // is what gates drag-to-reorder, so without it here the tablet pane can be stuck
            // locked with no way to unlock and reordering just stops working, with nothing on
            // screen explaining why. Sits outside the detached/search choice below because both
            // of those branches occupy the same slot and would otherwise hide it.
            if (songsOnly) {
                ResizableIconButton(
                    icon = if (lockQueue) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    onClick = {
                        lockQueue = !lockQueue
                    },
                )
            }

            // play the detached queue
            if (detachedHead) {
                ResizableIconButton(
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        coroutineScope.launch(Dispatchers.Main) {
                            // change to this queue, seek to the item clicked on
                            qb.setCurrQueue(detachedQueue, origin = PlayOrigin.QUEUE)
                            playerConnection.player.prepare() // else cannot click to play after auto-skip onError stop
                            playerConnection.player.playWhenReady = true
                            exitDetachHead()
                        }
                    }
                )
            } else if (!isSearching && !(songsOnly && landscape)) {
                // The landscape layout with songsOnly (the tablet's queue pane) never draws
                // searchBar(), so there the button only hid the drag handles, with no field to
                // type in. The portrait layout draws searchBar() whatever songsOnly says, so a
                // songsOnly pane that falls back to it (tablet UI forced on in a narrow window)
                // keeps the button.
                ResizableIconButton(
                    icon = Icons.Rounded.Search,
                    onClick = {
                        isSearching = true
                    }
                )
            }
        }
    }

    // A song's ⋮: in its row, and on the playing song's row held at the edge of the list (#81). It
    // opens on the song's own row with its heart (#219): a song of the queue is liked from here.
    fun showSongMenu(song: MediaMetadata) {
        menuState.show {
            PlayerMenu(
                mediaMetadata = song,
                navController = navController,
                playerBottomSheetState = playerState,
                onDismiss = {
                    menuState.dismiss()
                },
                songHeader = true,
            )
        }
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
    }

    // Smart Shuffle's plus (SmartShuffle.keep): its song kept in the list the queue came from, in one tap where the Add to
    // playlist picker would offer that playlist, liked for Liked songs, and through the picker anywhere else. The only way
    // a song goes into a playlist from the queue, and only on the listener's tap: a tick for a moment, said to a screen
    // reader, then a plain row where it stands (MusicService.smartKept). Only a keep that landed ticks: a write that
    // failed, or a song left out, is said by the add itself, and the song stays Smart Shuffle's, its plus there to try
    // again. From the app's scope, so a sheet put down meanwhile still leaves the song kept.
    //
    // What each tick says, by song, from the keep until its buttons have faded out.
    var smartTicked by remember { mutableStateOf(emptyMap<String, String>()) }
    // The songs whose plus was tapped and whose keep has not landed: marked in the tap itself, before anything is
    // launched, so that a second quick tap does nothing. Run twice, a keep put the song in the playlist twice, or liked
    // it and took the like back. Let go of when the picker opens instead, or the keep fails.
    var smartKeeping by remember { mutableStateOf(emptySet<String>()) }
    var smartPickerFor by remember { mutableStateOf<MediaMetadata?>(null) }
    val smartKeptNow: (MediaMetadata, String) -> Unit = { song, said ->
        smartTicked = smartTicked + (song.id to said)
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        appScope.launch {
            delay(SMART_TICK_MS)
            playerConnection.service.smartKept(song)
            // Its buttons fade out with the tick still on them, and a little after, so the fade is never cut.
            delay(SMART_FADE_MS + 100L)
            smartTicked = smartTicked - song.id
            smartKeeping = smartKeeping - song.id
        }
    }
    val keepSmart: (MediaMetadata) -> Unit = tap@{ song ->
        if (song.id in smartKeeping) return@tap
        smartKeeping = smartKeeping + song.id
        val notKept = { smartKeeping = smartKeeping - song.id }
        when (val keep = SmartShuffle.keep(smartList)) {
            SmartShuffle.Keep.Picker -> {
                notKept()
                smartPickerFor = song
            }
            SmartShuffle.Keep.Like -> appScope.launch {
                val liked = withContext(Dispatchers.IO) {
                    try {
                        // Its row first, which the like is kept on, as the player's menu writes a song before liking it.
                        database.transactionNow { insert(song) }
                        // Liked, and never a like taken back as the heart's toggle would.
                        playerConnection.service.smartLike(song.id)
                    } catch (e: Exception) {
                        NotSaved.say(context, e)
                        false
                    }
                }
                if (liked) smartKeptNow(song, context.getString(R.string.smart_shuffle_kept_liked)) else notKept()
            }
            is SmartShuffle.Keep.IntoPlaylist -> appScope.launch {
                // As the picker reads it: with YouTube Music synced read only it offers the phone's own playlists alone.
                val readOnlySync = context.dataStore[YtmSyncModeKey].toEnum(defaultValue = SyncMode.RW) == SyncMode.RO
                val done = withContext(Dispatchers.IO) {
                    try {
                        val playlist = database.playlist(keep.id).first() ?: return@withContext SmartOneTap.Picker
                        val entity = playlist.playlist
                        if (!SmartShuffle.oneTap(entity.bookmarkedAt != null, entity.isLocal, entity.isEditable, readOnlySync)) return@withContext SmartOneTap.Picker
                        database.transactionNow { insert(song) }
                        // In it already (the listener added it elsewhere meanwhile): kept all the same, and not twice.
                        val already = database.playlistDuplicates(playlist.id, listOf(song.id)).isNotEmpty()
                        // Else kept only once it is written: addAndSay calls onAdded only then.
                        var wrote = false
                        if (!already) addAndSay(context, database, playlist, listOf(song.id), onAdded = { wrote = true })
                        if (wrote) ActivityLog.note(context, database, song.id, SignalKind.ADD_TO_PLAYLIST)
                        if (already || wrote) SmartOneTap.Kept(entity.name) else SmartOneTap.NotKept
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        NotSaved.say(context, e)
                        SmartOneTap.NotKept
                    }
                }
                when (done) {
                    is SmartOneTap.Kept -> smartKeptNow(song, context.getString(R.string.smart_shuffle_kept, done.name))
                    SmartOneTap.NotKept -> notKept()
                    SmartOneTap.Picker -> {
                        notKept()
                        smartPickerFor = song
                    }
                }
            }
        }
    }
    // What the plus says to a screen reader: where it keeps the song.
    val smartKeepName = if (!Unreleased.SMART_SHUFFLE) "" else when (SmartShuffle.keep(smartList)) {
        is SmartShuffle.Keep.IntoPlaylist -> stringResource(R.string.smart_shuffle_keep, qb.getCurrentQueue()?.title.orEmpty())
        SmartShuffle.Keep.Like -> stringResource(R.string.smart_shuffle_keep_liked)
        SmartShuffle.Keep.Picker -> stringResource(R.string.add_to_playlist)
    }
    smartPickerFor?.let { song ->
        AddToPlaylistDialog(
            navController = navController,
            songIds = listOf(song.id),
            onPreAdd = { _ ->
                // Written before this returns, as the player's menu does: the add needs the row (#62).
                database.transactionNow { insert(song) }
                ActivityLog.note(context, database, song.id, SignalKind.ADD_TO_PLAYLIST)
                listOf(song.id)
            },
            // Called on the database's thread once it is in, and only then.
            onAdded = { playlist ->
                val said = context.getString(R.string.smart_shuffle_kept, playlist.playlist.name)
                appScope.launch(Dispatchers.Main) { smartKeptNow(song, said) }
            },
            onDismiss = { smartPickerFor = null },
        )
    }

    // On its side the songs run to the foot of the screen, under the navigation bar: the song held
    // at their bottom stays above it (#81). Upright, the bar of controls at the foot leaves the room.
    val heldBottomRoom = if (landscape) WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() else 0.dp

    val songList: @Composable ColumnScope.(PaddingValues) -> Unit = { contentPadding ->
        Log.v("QueueContent", "QC-s_b")
        val songsScroll = rememberQueueSheetScroll(queueState)
        // The space for the status bar sits outside the list, so a row scrolled up is cut at the
        // status bar's edge instead of passing under the clock (Pixel 5, 5 Nov 2026). At rest the
        // first row is where it was.
        val listDirection = LocalLayoutDirection.current
        val thumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()

        // The song playing, held at the edge the list scrolled away from (#81): see QueueHeld. Its
        // room at the foot is the bar's that floats over the list there, or on its side the
        // navigation bar's (heldBottomRoom).
        val heldRoom = maxOf(contentPadding.calculateBottomPadding(), heldBottomRoom)
        val heldRoomPx = with(density) { heldRoom.roundToPx() }
        val rowPx = with(density) { ListItemHeight.roundToPx() }
        // Before the first play after a restart the list is the saved queue the player will play (movesStoredQueue),
        // detached only because the player holds nothing yet: its song is held at its saved place (#338).
        val placed = if (movesStoredQueue) scrolledFor == "detached " + detachedQueue?.id
            else scrolledFor == "playing " + qb.getCurrentQueue()?.id
        val dragging = reorderableState.isAnyItemDragging
        val playingInHand = dragging && hand.row == visibleSongs.getOrNull(playingAt)?.let(QueueRows::key)
        val heldSong = visibleSongs.getOrNull(playingAt)
            ?.takeIf { QueueHeld.holds(isSearching, inSelectMode, detachedHead && !movesStoredQueue, playingInHand, placed) }
        val heldAt = if (heldSong != null) playingAt else -1

        // The wheel (Ti-Die, #testers 26 Nov 2026): a light tick as each row crosses the middle under the finger or a
        // fling, none when the app moves the list itself (QueueWheel). The setting decides what it feels like.
        val wheel = remember { QueueWheel() }
        val wheelHaptic = LocalHapticFeedback.current
        val wheelView = LocalView.current
        val wheelLive = remember { hapticsLive(wheelView.context) }
        LaunchedEffect(lazySongsListState) {
            if (!Unreleased.HAPTICS_FEEL) return@LaunchedEffect
            snapshotFlow {
                val info = lazySongsListState.layoutInfo
                QueueWheel.middleRow(
                    info.visibleItemsInfo.map { QueueWheel.Row(it.index, it.offset, it.size) },
                    info.viewportStartOffset,
                    info.viewportEndOffset,
                )
            }.collect { middle ->
                if (wheel.crossed(middle, SystemClock.uptimeMillis())) wheelHaptic.wheelTick(wheelView, wheelLive)
            }
        }
        val heldEdge by remember(heldAt, heldRoomPx, rowPx) {
            derivedStateOf {
                val info = lazySongsListState.layoutInfo
                QueueHeld.edge(
                    // The song's row alone, without the Mix's line under it (MixNextLine).
                    laid = info.visibleItemsInfo.map { QueueHeld.Laid(it.index, it.offset, minOf(it.size, rowPx)) },
                    playing = heldAt,
                    top = 0,
                    bottom = info.viewportEndOffset - heldRoomPx,
                )
            }
        }
        // A dragged row stops beside the song held, not under it, and glides back under the finger once that song is in
        // the list again, or to its place once let go: see QueueHeld.beside. Read as the row is drawn, so a drag composes
        // nothing for it.
        val besideTop = animateFloatAsState(if (dragging && heldEdge == QueueHeld.Edge.TOP) 1f else 0f, HandGlide, label = "besideTop")
        val besideFoot = animateFloatAsState(if (dragging && heldEdge == QueueHeld.Edge.BOTTOM) 1f else 0f, HandGlide, label = "besideFoot")
        val besideHeld = remember(heldRoomPx, rowPx) {
            Modifier.graphicsLayer {
                translationY = if (besideTop.value == 0f && besideFoot.value == 0f) 0f else QueueHeld.beside(
                    at = hand.top,
                    height = size.height,
                    row = rowPx.toFloat(),
                    top = 0f,
                    bottom = (lazySongsListState.layoutInfo.viewportEndOffset - heldRoomPx).toFloat(),
                    overTop = besideTop.value,
                    overBottom = besideFoot.value,
                )
            }
        }

        // Over the songs while they are the room's on a guest, in the status bar's room above them, and still while they
        // scroll. Not a row of the list: that is out of sight whenever the queue opens on its song, and the list's places
        // are the queue's (the opening scroll, the song held at an edge).
        val roomLine = roomsQueue && (!detachedHead || movesStoredQueue)
        // The status bar's room over the songs, in the colour of the song held under it and of the bar at the foot
        // (Ti-Die, #testers 23 Nov 2026: "this header ... the same accent color as the song/bottom"). Only at the top of
        // the sheet: under the search field the results keep that room below it, and on its side or with the queues
        // open the list has none.
        val headerBand = if (isSearching) Modifier else Modifier.queueHeaderBand(MaterialTheme.colorScheme.secondaryContainer, contentPadding.calculateTopPadding())
        if (roomLine) {
            QueueRoomLine(
                leaderName = roomLeaderName,
                leaderDev = roomLeaderDev,
                modifier = headerBand.padding(
                    start = contentPadding.calculateStartPadding(listDirection),
                    top = contentPadding.calculateTopPadding(),
                    end = contentPadding.calculateEndPadding(listDirection),
                ),
            )
        }
        Box(
            modifier = Modifier
                .then(if (roomLine) Modifier else headerBand)
                .padding(top = if (roomLine) 0.dp else contentPadding.calculateTopPadding())
                .movesListFromHeldRow(lazySongsListState, wheel)
        ) {
        LazyColumn(
            state = lazySongsListState,
            contentPadding = PaddingValues(
                start = contentPadding.calculateStartPadding(listDirection),
                end = contentPadding.calculateEndPadding(listDirection),
                bottom = contentPadding.calculateBottomPadding(),
            ),
            modifier = (if (songsScroll != null) Modifier.nestedScroll(songsScroll) else Modifier).nestedScroll(wheel.connection)
        ) {
            if ((if (isSearching) filteredSongs else songs).isEmpty()) {
                item {
                    EmptyPlaceholder(
                        icon = Icons.Rounded.MusicNote,
                        text = stringResource(if (isSearching) R.string.no_results_found else R.string.queues_empty),
                        modifier = Modifier.animateItem()
                    )
                }
            }

            itemsIndexed(
                items = if (isSearching) filteredSongs else visibleSongs,
                key = { _, item -> QueueRows.key(item) },
                contentType = { _, _ -> CONTENT_TYPE_SONG }
            ) { displayIndex, window ->
                // The lambda hands back a position in the list being displayed, and every use of
                // it below means a position in the queue. Those are the same list until a search
                // narrows it, and then they are not: filteredSongs is a filter, so row 0 of two
                // results is whatever row 0 of the whole queue was. Tapping a result played the
                // wrong song and swiping one away removed the wrong song, which is the worse half
                // because it is not obvious and not undoable.
                //
                // visibleSongs is safe by construction, being a prefix of the same list, so this
                // only resolves while searching. Resolved once here rather than at nine call sites.
                val index = if (isSearching) {
                    mutableSongs.indexOf(window).takeIf { it >= 0 } ?: displayIndex
                } else {
                    displayIndex
                }
                // Read when the swipe asks to remove the row, not when it was composed: an index kept
                // from then goes stale. Removing a song shifts every later one down without changing
                // its key, and a second swipe then removed the song after the one swiped.
                val currentIndex by rememberUpdatedState(index)
                // The row dragged, or on its way down after it (QueueHand).
                val rowKey = QueueRows.key(window)
                val inHand by remember(rowKey) { derivedStateOf { hand.row == rowKey } }
                // Not moved or swiped away: the room's queue on a guest that may not change it, and on one that may, the
                // song the room plays and those before it, and no song moves in among them (roomRowFixed).
                val roomFixed = roomRowFixed(roomReadOnly, roomArranges, index, currentWindowIndex)
                ReorderableItem(
                    state = reorderableState,
                    key = QueueRows.key(window),
                    modifier = if (inHand) besideHeld else Modifier,
                    enabled = !roomFixed,
                ) {
                    // Asked once the finger has let go of the row far enough along and clearly sideways,
                    // and the row has slid out (SwipeToRemoveBox), the same either way. False leaves the
                    // song where it is, and the row slides back.
                    val removeSwiped: () -> Boolean = swipe@{
                        // Read once, so the removal and the log below agree on the row.
                        val swipedIndex = currentIndex
                        // A row whose song has already left the queue (a search result stays on
                        // screen until the results refresh) has no place of its own any more,
                        // and a swipe on it must not take another song with it.
                        if (mutableSongs.getOrNull(swipedIndex) != window) return@swipe false
                        val queueId = qb.getCurrentQueue()?.id
                        val notes = RemovalNotes(at = System.currentTimeMillis(), whole = wholeBefore(1))
                        val removed = qb.removeCurrentQueueSong(swipedIndex)
                        if (removed) {
                            mutableSongs.getOrNull(swipedIndex)?.let { notes.removals += playerConnection.service.noteRemovedByHand(it) }
                            mutableSongs.getOrNull(swipedIndex)?.id?.let { ActivityLog.note(context, database, it, SignalKind.REMOVED_FROM_QUEUE) }
                            // One of Smart Shuffle's, by its minus or a swipe: Not this one, never suggested for this
                            // list again, which its Undo takes back.
                            if (smartSaying && window.id in smartPicks) {
                                playerConnection.service.smartNotThis(window)
                                notes.notThis += window
                            }
                            val loaded = playerConnection.player.mediaItemCount > 0
                            if (loaded) playerConnection.player.removeMediaItem(swipedIndex)
                            mutableSongs.removeAt(swipedIndex)
                            if (roomArranges) room?.arrangeRemoved(window.id)
                            notes.dropped = dropIfEmptied()
                            if (!loaded) playerConnection.storedQueueEdited()
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            // Not on a guest: the next queue from the person in control would take an Undo back.
                            if (!roomArranges) offerUndo(queueId, listOf(QueueUndo.Taken(swipedIndex, window)), notes)
                        }
                        removed
                    }

                    val onCheckedChange: (Boolean) -> Unit = {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        if (it) {
                            selectedItems.add(window.hashCode())
                        } else {
                            selectedItems.remove(window.hashCode())
                        }
                    }

                    // The row of the song playing, lit (below), with the held row's bar around it.
                    val playingRow = heldEdge == QueueHeld.Edge.NONE && index == playingAt
                    val content = @Composable {
                        MediaMetadataListItem(
                            mediaMetadata = window,
                            // Not while the song is held at an edge (#81): the held row wears it then. What
                            // is left of this row in sight is under that one, and the rest passes under
                            // the bar at the foot, where its highlight showed the song a second time.
                            isActive = playingRow,
                            isPlaying = isPlaying && !detachedHead,
                            isNew = adaptiveSaying && window.id in adaptivePicks,
                            smartPick = smartSaying && window.id in smartPicks,
                            trailingContent = {
                                if (inSelectMode) {
                                    Checkbox(
                                        checked = window.hashCode() in selectedItems,
                                        onCheckedChange = onCheckedChange
                                    )
                                } else {
                                    // While it is Smart Shuffle's, and while its tick fades out once kept: no other row
                                    // has any of it.
                                    if (smartSaying && (window.id in smartPicks || window.id in smartTicked)) {
                                        val isPick = window.id in smartPicks
                                        AnimatedVisibility(
                                            visible = isPick,
                                            enter = fadeIn(),
                                            exit = fadeOut(tween(SMART_FADE_MS)) + shrinkHorizontally(tween(SMART_FADE_MS)),
                                        ) {
                                            SmartShuffleButtons(
                                                kept = smartTicked[window.id],
                                                keeping = window.id in smartKeeping,
                                                keepName = smartKeepName,
                                                // Hidden as the handles are, where a swipe could not take it either.
                                                dropShown = !lockQueue && !roomFixed && (!detachedHead || movesStoredQueue),
                                                onKeep = { keepSmart(window) },
                                                // Not while its keep is on its way, nor once kept, as the buttons fade out.
                                                onDrop = { if (isPick && window.id !in smartKeeping) removeSwiped() },
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showSongMenu(window) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(R.string.options)
                                        )
                                    }
                                    // Not over search results, as in a playlist: the results are not redrawn
                                    // after a move, so a second drag started from rows that were no longer
                                    // where they showed. Nor in the room's queue on a guest, where it may not be changed (roomFixed).
                                    if (!lockQueue && !roomFixed && (!detachedHead || movesStoredQueue) && !isSearching) {
                                        Icon(
                                            imageVector = Icons.Rounded.DragHandle,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .padding(end = 16.dp)
                                                .draggableHandle(
                                                    // Where the row stands as the finger takes it: see QueueHand.
                                                    onDragStarted = {
                                                        lazySongsListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowKey }
                                                            ?.let { hand.takes(rowKey, it.offset) }
                                                    },
                                                    dragGestureDetector = hand.drag,
                                                )
                                        )
                                    }
                                }
                            },
                            isSelected = inSelectMode && window.hashCode() in selectedItems,
                            preferredSize = thumbnailSize,
                            modifier = Modifier
                                .fillMaxWidth()
                                // Across the whole row and square, as the held row's bar, so the song keeps its shape
                                // as it is held at an edge (Ti-Die, #testers 23 Nov 2026: "*always* edge to edge"). Its
                                // own rounded highlight, the same colour, melts into it. In the row: a swipe takes it along.
                                .then(if (playingRow) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                                .combinedClickable(
                                    onClick = {
                                        if (inSelectMode) {
                                            onCheckedChange(window.hashCode() !in selectedItems)
                                        } else {
                                            coroutineScope.launch(Dispatchers.Main) {
                                                // The song on the row, where it stands now, never the row's place as it was
                                                // drawn (QueueRows.placeOf): one put in, moved or taken out since leaves another
                                                // song there, and the tap played that one. Gone since, the tap plays nothing.
                                                val player = playerConnection.player
                                                val at = QueueRows.placeOf(
                                                    window,
                                                    if (detachedHead) detachedQueue?.getCurrentQueueShuffled().orEmpty() else player.mediaItems.map { it.metadata },
                                                    index,
                                                )
                                                if (at == null) {
                                                    Log.i("Queue.kt", "A song tapped in the queue had left it: nothing played")
                                                } else if (at == player.currentMediaItemIndex && !detachedHead) {
                                                    playerConnection.togglePlayPause()
                                                } else {
                                                    if (detachedHead) {
                                                        detachedQueue?.setCurrentQueuePos(at)
                                                        playerConnection.service.askedFor(window.id)
                                                        qb.setCurrQueue(detachedQueue, false, origin = PlayOrigin.QUEUE)
                                                    } else {
                                                        playerConnection.markUserChoice(window.id); player.seekToDefaultPosition(at)
                                                    }
                                                    playerConnection.player.prepare() // else cannot click to play after auto-skip onError stop
                                                    playerConnection.player.playWhenReady = true
                                                    exitDetachHead()
                                                }
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        if (!inSelectMode) {
                                            // From rest, wherever the last selection's swipe left it.
                                            pickedSwipeRests()
                                            inSelectMode = true
                                            selectedItems.add(window.hashCode())
                                        }
                                    }
                                )
                        )
                    }

                    // While songs are picked, a picked row swipes them all away together, every picked row on
                    // screen moving under the finger (#141), and a row not picked does not swipe.
                    val swipesPicked = Unreleased.QUEUE_SWIPE_PICKED && inSelectMode && window.hashCode() in selectedItems
                    val ownSwipe = remember { SwipeToRemoveState() }

                    // A column, as the item lays its content over itself: under the song playing
                    // in a Mix queue, the next change in a line that is not swiped with the row. Around
                    // it, the playing row's bar over the list's room at its sides, which the held row's covers.
                    Column(
                        modifier = Modifier.playingRowSides(
                            on = playingRow,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            start = contentPadding.calculateStartPadding(listDirection),
                            end = contentPadding.calculateEndPadding(listDirection),
                            height = ListItemHeight,
                            swiped = { (if (swipesPicked || window.hashCode() in pickedLeaving) pickedSwipe else ownSwipe).offset != 0f },
                        )
                    ) {
                        // Before play after a restart too (movesStoredQueue), as Remove from queue is: the songs
                        // leave the saved queue alone, the player holding nothing yet. Not in the room's queue on a
                        // guest, where it may not be changed (roomFixed).
                        if (!lockQueue && !roomFixed && (!inSelectMode || Unreleased.QUEUE_SWIPE_PICKED) && (!detachedHead || movesStoredQueue)) {
                            SwipeToRemoveBox(
                                onRemove = if (swipesPicked) removePickedSwiped else removeSwiped,
                                state = if (swipesPicked || window.hashCode() in pickedLeaving) pickedSwipe else ownSwipe,
                                enabled = !inSelectMode || swipesPicked,
                                content = { content() }
                            )
                        } else {
                            content()
                        }
                        if (Unreleased.AUTOMIX_EDITOR && index == playingAt && !detachedHead && !isSearching) {
                            MixNextLine(songs = mutableSongs, index = index, navController = navController)
                        }
                        // Smart Shuffle found nothing to mix in: said under the song playing, where the sheet opens, and
                        // not at the foot of the list, hundreds of rows down in a long playlist (SmartShuffleNothingLine).
                        if (smartNone != null && index == playingAt && !detachedHead && !isSearching) {
                            SmartShuffleNothingLine(smartNone)
                        }
                    }
                }
            }

            // What is past the end of the list, and why it is not shown.
            //
            // The planning has been working all along: it replaced eighteen of forty six upcoming
            // songs in a single pass. Nobody could tell, because the queue still presented forty
            // six songs as though they were settled. Showing a fixed list that is quietly being
            // rewritten is worse than not rewriting it, so the far end is not shown at all, and
            // this says what is happening there instead.
            //
            // And what the last change was, in its first line, while that change stands: "3 new
            // picks after your skip". It used to be a row of its own above the songs, which said
            // "Tuned to this session" over playlists and albums too, put the list's scroll one row
            // above the song playing, and was off screen whenever the sheet opened at that song.
            val stopped = radioStopped?.takeIf { !isSearching && detachedQueue == null && it.queueId == qb.getCurrentQueue()?.id }
            if (stopped != null) {
                item(key = "radio-stopped", contentType = "radio-stopped") {
                    // Its buttons lead away from the player: the sheets go down on the way, or the
                    // page opened under them unseen.
                    FailedNote(
                        kind = stopped.kind,
                        onSignIn = {
                            navController.navigate("login")
                            queueState?.collapseSoft()
                            playerState.collapseSoft()
                        },
                        onRetry = stopped.retry,
                        onProxy = {
                            openProxySetting()
                            queueState?.collapseSoft()
                            playerState.collapseSoft()
                        },
                        margin = 8.dp,
                    )
                }
            }

            if (radioFromInterTune != null && !isSearching && detachedQueue == null && radioFromInterTune == qb.getCurrentQueue()?.id) {
                item(key = "radio-from-intertune", contentType = "radio-from-intertune") {
                    // As the adaptive queue's line below: a picture, then two short lines.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Radio,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.radio_from_intertune_title),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.radio_from_intertune_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            val note = adaptiveNote.takeIf { adaptiveSaying }
            if (hiddenTailCount > 0 || note != null) {
                item(key = "adaptive-tail", contentType = "adaptive-tail") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column {
                            // Two lines: the reason is the end of the note, and on one line it
                            // was what got cut, in French and at a larger font in English.
                            Text(
                                text = note?.let { adaptiveNoteText(it) } ?: stringResource(R.string.adaptive_tail_title),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (hiddenTailCount > 0) {
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.adaptive_tail_hidden,
                                        hiddenTailCount,
                                        hiddenTailCount,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (heldSong != null && heldEdge != QueueHeld.Edge.NONE) {
            QueueHeldRow(
                song = heldSong,
                edge = heldEdge,
                isPlaying = isPlaying,
                isNew = adaptiveSaying && heldSong.id in adaptivePicks,
                thumbnailSize = thumbnailSize,
                smartPick = smartSaying && heldSong.id in smartPicks,
                rowPadding = PaddingValues(
                    start = contentPadding.calculateStartPadding(listDirection),
                    end = contentPadding.calculateEndPadding(listDirection),
                ),
                // Where the queue puts the song when it opens on it, a few songs above it. Not under a row being
                // dragged, for a second finger on it: the list would go from under the first.
                onShowPlaying = {
                    if (!dragging) {
                        coroutineScope.launch { lazySongsListState.scrollToWhenLaidOut(heldAt) }
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                },
                onMenu = { if (!dragging) showSongMenu(heldSong) },
                modifier = if (heldEdge == QueueHeld.Edge.TOP) Modifier.align(Alignment.TopCenter)
                else Modifier.align(Alignment.BottomCenter).padding(bottom = heldRoom),
            )
        }
        } // the list and the song held over it
        LazyColumnScrollbar(
            state = lazySongsListState,
        )
    }

    val searchBar: @Composable ColumnScope.() -> Unit = {
        Log.v("QueueContent", "QC-searchbar")
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (isSearching && !detachedHead) {
                        isSearching = false
                        query = TextFieldValue()
                    } else {
                        navController.navigateUp()
                    }
                },
                modifier = Modifier.padding(start = 16.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null
                )
            }
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.search),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        }
    }

    // The list as the bar's pane of glass sees it (listUnderBar).
    val listBackdrop = if (listUnderBar) rememberLayerBackdrop() else null
    // Battery use on Saver: the pane keeps its shape and place, frosted still, and the list is not
    // recorded for it (LocalGlassStill).
    val glassStill = LocalGlassStill.current
    // Liquid glass drawn without the glass (LocalGlassPlain): the same pane in the same place, a plain
    // panel as the dock is, and the list is not recorded for it either.
    val glassPlain = LocalGlassPlain.current

// queue info + player controls
    val bottomNav: @Composable ColumnScope.() -> Unit = {
        Log.v("QueueContent", "QC-nav")

        val barInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End)
        val barShape = RoundedCornerShape(28.dp)
        // The list runs on under the pane, and it is glass over that, as the dock is over a page.
        val paneBackdrop = if (listUnderBar) listBackdrop else backdrop
        val barTint = when {
            paneBackdrop == null -> Color.Transparent
            // The dock's own tint: there are words behind this pane.
            listUnderBar -> GlassSpec(paneBackdrop, glassIntensity.coerceIn(0f, 1f)).tint()
            // Thinner: nothing behind it but the cover out of focus.
            else -> GlassSpec(paneBackdrop, glassIntensity.coerceIn(0f, 1f)).tint(min = 0.3f)
        }
        Column(
            modifier = Modifier
                // The selection pill floats over the bar by its height, glass or not.
                .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                .then(
                    if (paneBackdrop != null) {
                        // One pane of glass standing clear of the edges, as the dock does.
                        Modifier
                            .windowInsetsPadding(barInsets)
                            .padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 8.dp)
                            .then(
                                if (glassPlain) Modifier.plainPanel(barShape)
                                else Modifier.glassPane(paneBackdrop, glassIntensity, barShape, barTint, glassStill, MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp).copy(alpha = STILL_ALPHA))
                            )
                            .clip(barShape)
                            .fillMaxWidth()
                    } else {
                        Modifier
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .fillMaxWidth()
                            .windowInsetsPadding(barInsets)
                    }
                )
                // Not a stop for the arrow keys, or the buttons inside could never be reached:
                // focus only moves between siblings. Back closes the queue from the keys.
                .focusProperties { canFocus = false }
                .clickable {
                    queueState?.collapseSoft()
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
        ) {
            // queue info
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(24.dp, 12.dp)
            ) {
                // queue title and show multiqueue button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(12.dp))
                        .padding(2.dp)
                        .weight(1f)
                        .clickable(enabled = !landscape && !queueWindows.isEmpty()) {
                            mqExpand = !mqExpand
                            if (mqExpand) {
                                exitDetachHead()
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                ) {
                    Text(
                        text = (detachedQueue ?: mutableQueues.getOrNull(playingQueue))
                            ?.let { shown -> QueueStart.shownTitle(shown.title) { shown.getCurrentQueueShuffled().firstOrNull()?.title } }
                            ?: "",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = if (compact) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    val saveQueueDescription = stringResource(R.string.save_queue_as_playlist)
                    val queueFallbackName = stringResource(R.string.queue_default_name)
                    LongPressLabel(saveQueueDescription) {
                        ResizableIconButton(
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            enabled = mutableSongs.isNotEmpty(),
                            onClick = {
                                val title = (detachedQueue ?: mutableQueues.getOrNull(playingQueue))
                                    ?.let { shown -> QueueStart.shownTitle(shown.title) { shown.getCurrentQueueShuffled().firstOrNull()?.title } }
                                coroutineScope.launch(Dispatchers.IO) {
                                    val names = database.playlists(PlaylistFilter.LIBRARY, PlaylistSortType.NAME, true)
                                        .first().map { it.playlist.name }
                                    val proposed = QueueToPlaylist.defaultName(title, names, queueFallbackName)
                                    withContext(Dispatchers.Main) { saveQueueName = proposed }
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            },
                            modifier = Modifier
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                                .semantics { contentDescription = saveQueueDescription }
                        )
                    }
                    ResizableIconButton(
                        icon = if (mqExpand) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        enabled = !landscape && !queueWindows.isEmpty(),
                        onClick = {
                            mqExpand = !mqExpand
                            if (mqExpand) {
                                exitDetachHead()
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        },
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    fun getQueueLengths(): List<Int> {
                        return if (!detachedHead) {
                            queueWindows.map { it.mediaItem.metadata?.duration ?: -1 }
                        } else detachedQueue?.queue?.map { it.duration } ?: emptyList()
                    }

                    fun getQueuePositionStr(): String {
                        return if (!detachedHead) {
                            "${currentWindowIndex + 1} / ${queueWindows.size}"
                        } else {
                            detachedQueue?.let {
                                "${it.getQueuePosShuffled() + 1} / ${it.getSize()}"
                            } ?: "–/–"
                        }
                    }
                    Text(
                        text = getQueuePositionStr(),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text(
                        text = queueLengthText(getQueueLengths()),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // player controls
            if (queueState != null && !compact) {
                val iconButtonColor = MaterialTheme.colorScheme.onSecondaryContainer
                PlaybackOrder {
                    Row(
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PlayerHorizontalPadding)
                    ) {
                        // A guest following a room plays the room's order: shuffle and repeat say who decides (RoomOnBar.kt).
                        val orderHeld by rememberOrderHeld(playerConnection)
                        Box(modifier = Modifier.weight(1f)) {
                            // Shuffle and repeat say what they are on a long press, their state too ("Repeat
                            // off"), by the name screen readers hear (Niko, 11 Nov 2026).
                            LongPressLabel(shuffleName(shuffleStep), Modifier.align(Alignment.Center)) {
                                // The player's look, the same in the queue's own buttons (ShuffleLook, 19 Nov 2026).
                                ShuffleButton(
                                    step = shuffleStep,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .padding(4.dp)
                                        .named(shuffleName(shuffleStep)),
                                    color = iconButtonColor,
                                    enabled = barWorks && !orderHeld,
                                    onClick = {
                                        if (orderHeld) return@ShuffleButton sayOrderHeld(context, playerConnection)
                                        // As the player's: under Strong as a like, read before the tap turns it.
                                        val feel = buttonFeel(turnsOff = shuffleModeEnabled)
                                        playerConnection.loadQueueIfEmpty()
                                        playerConnection.triggerShuffle()
                                        haptic.felt(feel, HapticFeedbackType.SegmentFrequentTick)
                                    }
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            LongPressLabel(stringResource(R.string.widget_previous), Modifier.align(Alignment.Center)) {
                                                            ResizableIconButton(
                                                                icon = Icons.Rounded.SkipPrevious,
                                                                modifier = Modifier
                                                                    .size(32.dp)
                                                                    .named(stringResource(R.string.widget_previous)),
                                                                color = iconButtonColor,
                                                                enabled = barWorks && (canSkipPrevious || movesStoredQueue),
                                                                onClick = {
                                                                    // Cold start: the saved queue is not in the player yet, and a
                                                                    // skip in an empty player goes nowhere. As the full player does.
                                                                    playerConnection.loadQueueIfEmpty().seekToPrevious()
                                                                    haptic.felt(Feel.FIRM, HapticFeedbackType.SegmentFrequentTick)
                                                                }
                                                            )
                            }
                        }

                        if (seekIncrement != SeekIncrement.OFF) {
                            Box(modifier = Modifier.weight(1f)) {
                                LongPressLabel(seekBackName(), Modifier.align(Alignment.Center)) {
                                                                    ResizableIconButton(
                                                                        icon = Icons.Rounded.FastRewind,
                                                                        modifier = Modifier
                                                                            .size(32.dp)
                                                                            .named(seekBackName()),
                                                                        enabled = barWorks && !roomListens,
                                                                        onClick = {
                                                                            playerConnection.loadQueueIfEmpty().let { it.seekTo(it.currentPosition - seekIncrement.millisec) }
                                                                        }
                                                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Box(modifier = Modifier.weight(1f)) {
                            val playName = if (roomMuteButton) muteName(roomMuted) else playPauseName(isPlaying && playbackState != STATE_ENDED)
                            LongPressLabel(playName, Modifier.align(Alignment.Center)) {
                                                            ResizableIconButton(
                                                                icon = when {
                                                                    roomMuteButton -> if (roomMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
                                                                    playbackState == STATE_ENDED -> Icons.Rounded.Replay
                                                                    isPlaying -> Icons.Rounded.Pause
                                                                    else -> Icons.Rounded.PlayArrow
                                                                },
                                                                modifier = Modifier
                                                                    .size(36.dp)
                                                                    .named(playName),
                                                                color = iconButtonColor,
                                                                enabled = barWorks,
                                                                onClick = {
                                                                    if (playbackState == STATE_ENDED && !roomMuteButton) {
                                                                        playerConnection.player.seekTo(0, 0)
                                                                        playerConnection.player.playWhenReady = true
                                                                    } else {
                                                                        playerConnection.togglePlayPause()
                                                                    }
                                                                    // play/pause is slightly harder haptic
                                                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                                                }
                                                            )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        if (seekIncrement != SeekIncrement.OFF) {
                            Box(modifier = Modifier.weight(1f)) {
                                LongPressLabel(seekForwardName(), Modifier.align(Alignment.Center)) {
                                                                    ResizableIconButton(
                                                                        icon = Icons.Rounded.FastForward,
                                                                        modifier = Modifier
                                                                            .size(32.dp)
                                                                            .named(seekForwardName()),
                                                                        enabled = barWorks && !roomListens,
                                                                        onClick = {
                                                                            playerConnection.loadQueueIfEmpty().let { it.seekTo(it.currentPosition + seekIncrement.millisec) }
                                                                        }
                                                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            LongPressLabel(stringResource(R.string.widget_next), Modifier.align(Alignment.Center)) {
                                                            ResizableIconButton(
                                                                icon = Icons.Rounded.SkipNext,
                                                                modifier = Modifier
                                                                    .size(32.dp)
                                                                    .named(stringResource(R.string.widget_next)),
                                                                color = iconButtonColor,
                                                                enabled = barWorks && (canSkipNext || movesStoredQueue),
                                                                onClick = {
                                                                    playerConnection.skipToNext()
                                                                    haptic.felt(Feel.FIRM, HapticFeedbackType.SegmentFrequentTick)
                                                                }
                                                            )
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            LongPressLabel(repeatName(repeatMode), Modifier.align(Alignment.Center)) {
                                // The player's lit box, the same in the queue's own buttons (his pick 3B, 15 Nov 2026).
                                RepeatButton(
                                    mode = repeatMode,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .padding(4.dp)
                                        .named(repeatName(repeatMode)),
                                    color = iconButtonColor,
                                    enabled = barWorks && !orderHeld,
                                    onClick = {
                                        if (orderHeld) return@RepeatButton sayOrderHeld(context, playerConnection)
                                        // As the player's: only the tap from off turns it on, into one and back off is the pop.
                                        val feel = repeatFeel(repeatMode)
                                        playerConnection.toggleRepeat()
                                        haptic.felt(feel, HapticFeedbackType.SegmentFrequentTick)
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // The pill a selection shows: the one the lists use (FloatingFooter around SelectHeader), not a row
    // of the bar. The bar keeps the queue's title, its place and its length while songs are picked.
    // Upright it floats over the bar; on its side at the foot of the songs, on their half of the
    // screen; searching there is no bar, and it floats at the foot of the window. Remove from queue
    // is an item of its menu, and a swipe on a picked row takes them too (#141).
    val selectionPill: @Composable () -> Unit = {
        // Searching, it counts and selects the results, as the headers under the search field did.
        val counted = if (isSearching) filteredSongs else (detachedQueue?.getCurrentQueueShuffled() ?: mutableSongs)
        val selectable = if (isSearching) filteredSongs else mutableSongs
        // The bar stands under the songs upright and not searching; its height holds the system bar.
        val overBar = !landscape && !isSearching
        Box(Modifier.fillMaxHeight().fillMaxWidth(if (landscape && !songsOnly) 0.5f else 1f)) {
            FloatingFooter(
                visible = inSelectMode,
                insets = WindowInsets.safeDrawing.only(
                    if (overBar) WindowInsetsSides.Horizontal else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                ),
                lift = if (overBar) barHeight else 0.dp,
            ) {
                SelectHeader(
                    navController = navController,
                    selectedItems = selectedItems.mapNotNull { uidHash -> counted.find { it.hashCode() == uidHash } },
                    totalItemCount = counted.size,
                    onSelectAll = {
                        selectedItems.clear()
                        selectedItems.addAll(selectable.map { it.hashCode() })
                    },
                    onDeselectAll = { selectedItems.clear() },
                    menuState = menuState,
                    onDismiss = onExitSelectionMode,
                    onRemoveFromQueue = removeSelected,
                )
            }
        }
    }

// finally render ui
    if (landscape) {
        Row {
            // song header & song list
            Column(
                modifier = if (songsOnly) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(0.5f)
            ) {
                songHeader(Modifier.windowInsetsPadding(InsetsSafeSTE))
                songList(InsetsSafeS.asPaddingValues())
            }

            if (!songsOnly) {

            Spacer(Modifier.width(8.dp))

            // multiqueue list & navbar
            Box(modifier = Modifier.fillMaxHeight()) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxHeight()
                    // As upright: what the pane looks through, the fill in the picture, the pane outside it.
                    .then(
                        if (listBackdrop != null) Modifier
                            // Not recorded while the glass is still, or drawn plain: the pane does not read it then.
                            .then(if (glassStill || glassPlain) Modifier else Modifier.layerBackdrop(listBackdrop))
                            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))
                        else Modifier
                    )
            ) {
                // Its own, not the one queueList gives the list inside this column: both are in
                // the way of that list's scroll, and one connection in both places would see every
                // movement twice.
                val paneScroll = rememberQueueSheetScroll(queueState)
                Column(
                    modifier = (if (paneScroll != null) Modifier.nestedScroll(paneScroll) else Modifier)
                        .fillMaxWidth()
                        .weight(1f, false)
                ) {
                    if (isSearching) {
                        Spacer(Modifier.windowInsetsPadding(InsetsSafeT))
                        searchBar()
                    } else {
                        queueHeader(Modifier.windowInsetsPadding(InsetsSafeSTE))
                        queueList(
                            if (listUnderBar) InsetsSafeE.asPaddingValues().plusBottom(barHeight, LocalLayoutDirection.current)
                            else InsetsSafeE.asPaddingValues()
                        )
                    }
                }

                // nav bar
                if (!isSearching && !listUnderBar) {
                    bottomNav()
                }
            }
            if (!isSearching && listUnderBar) {
                Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                    bottomNav()
                }
            }
            } // the queues' half
            } // songsOnly
        }
    } else {
        Log.v("QueueContent", "QC-2.1")
        // queue contents
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                // What the pane of glass over the foot of the list looks through. The fill comes
                // after, so that it is in the picture: a lens over nothing draws nothing. The
                // pane is not in this column, which a layer's own reader must never be.
                .then(
                    if (listBackdrop != null) Modifier
                        .then(if (glassStill || glassPlain) Modifier else Modifier.layerBackdrop(listBackdrop))
                        .background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))
                    else Modifier
                )
        ) {
            Log.v("QueueContent", "QC-2.2")
            Column(
                modifier = Modifier.weight(1f, false)
            ) {
                Log.v("QueueContent", "QC-2.3")
                // multiqueue list
                AnimatedVisibility(
                    visible = isSearching,
                    modifier = Modifier
                        .windowInsetsPadding(InsetsSafeT)
                ) {
                    Log.v("QueueContent", "QC-2.4a")
                    // In a Column: AnimatedVisibility lays its children on top of each other, so
                    // the spacer was drawn over the search field and its back arrow.
                    Column {
                        Spacer(Modifier.windowInsetsPadding(InsetsSafeT))
                        searchBar()
                    }
                }

                AnimatedVisibility(mqExpand && !isSearching) {
                    Log.v("QueueContent", "QC-2.4b")
                    // why cant i just put everything in one column???
                    Column {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight(0.4f)
                        ) {
                            queueHeader(Modifier.windowInsetsPadding(InsetsSafeSTE))
                            queueList(InsetsSafeSE.asPaddingValues())
                        }
                        Spacer(Modifier.height(12.dp))
                        songHeader(Modifier.windowInsetsPadding(InsetsSafeSE)) // song header
                    }
                }

                val songListInsets = if (mqExpand) {
                    InsetsSafeSE
                } else {
                    InsetsSafeSTE
                }
                val songListPadding = songListInsets.asPaddingValues()
                val direction = LocalLayoutDirection.current
                // Room for the last song to come up clear of the pane.
                songList(if (listUnderBar && !isSearching) songListPadding.plusBottom(barHeight, direction) else songListPadding) // song list
            }

            // nav bar
            if (!isSearching && !listUnderBar) {
                bottomNav()
            }
        }
        if (!isSearching && listUnderBar) {
            Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                bottomNav()
            }
        }
    }

    // Over everything else: it floats over the list and the bar.
    selectionPill()
}

/**
 * The bar at the foot of the queue as one pane of glass: the dock's recipe, over [backdrop], under
 * a wash of [tint] that keeps what is written on it readable.
 */
private fun Modifier.glassPane(backdrop: LayerBackdrop, intensity: Float, shape: Shape, tint: Color, still: Boolean, stillFill: Color): Modifier {
    // Still on Saver (LocalGlassStill): the same pane, frosted, nothing behind it read.
    if (still) return this.stillGlass { shape }.background(stillFill, shape).background(tint, shape)
    val glass = GlassSpec(backdrop, intensity.coerceIn(0f, 1f))
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(glass.blur.toPx())
                lens(
                    refractionHeight = 20f.dp.toPx() * glass.lensT,
                    refractionAmount = 28f.dp.toPx() * glass.lensT,
                    depthEffect = true,
                )
            },
        )
        // After the backdrop, not in its onDrawSurface, which would paint a square patch (MainActivity's dock says why).
        .background(tint, shape)
}

/** These paddings with [more] added at the foot: the room a list leaves for a bar that floats over its last rows. */
private fun PaddingValues.plusBottom(more: Dp, direction: LayoutDirection) = PaddingValues(
    start = calculateStartPadding(direction),
    top = calculateTopPadding(),
    end = calculateEndPadding(direction),
    bottom = calculateBottomPadding() + more,
)

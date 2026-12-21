/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.ui.component.ProblemReportDialog
import com.dd3boh.outertune.ui.component.PlayerErrorReport
import com.dd3boh.outertune.ui.dialog.TogetherSheet
import com.dd3boh.outertune.together.TogetherSession
import com.dd3boh.outertune.together.seekHeldLine
import com.dd3boh.outertune.utils.Toaster
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Group
import com.dd3boh.outertune.playback.PlayerConnection
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.LocalBatteryMode
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.snapshotFlow
import com.dd3boh.outertune.ui.menu.episodeLink
import com.dd3boh.outertune.ui.menu.rememberShareLink
import com.dd3boh.outertune.utils.ShareLinks
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberUpdatedState
import com.dd3boh.outertune.ui.utils.LocalAppBackdrop
import com.dd3boh.outertune.ui.utils.LocalPlainDock
import com.dd3boh.outertune.ui.utils.LocalGlassPlain
import com.dd3boh.outertune.ui.utils.plainPanel
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.utils.stillGlass
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.CoverBlur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.dd3boh.outertune.constants.PlayerButtonsStyle
import com.dd3boh.outertune.constants.PlayerButtonsStyleKey
import com.dd3boh.outertune.constants.PlayerMenuPlaceKey
import com.dd3boh.outertune.constants.PlayerPinsKey
import com.dd3boh.outertune.constants.QueueButtonKey
import com.dd3boh.outertune.constants.OutputPillKey
import com.dd3boh.outertune.constants.QueueBackClosesPlayerKey
import com.dd3boh.outertune.constants.QueueLeftOpenKey
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.dd3boh.outertune.ui.component.LongPressLabel
import com.dd3boh.outertune.ui.component.SeekRumble
import com.dd3boh.outertune.ui.component.hapticsLive
import com.dd3boh.outertune.ui.component.segmentTick
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.ui.component.Feel
import com.dd3boh.outertune.ui.component.buttonFeel
import com.dd3boh.outertune.ui.component.repeatFeel
import com.dd3boh.outertune.ui.component.felt
import com.dd3boh.outertune.ui.component.rememberSleepTimerState
import com.dd3boh.outertune.ui.component.openProxySetting
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.DpSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import com.dd3boh.outertune.ui.component.SleepTimerDialog
import androidx.compose.material.icons.rounded.Timer
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.utils.ActivityLog
import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.Configuration
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import com.dd3boh.outertune.ui.utils.ScreenRate
import com.dd3boh.outertune.ui.utils.dpadSeekTarget
import com.dd3boh.outertune.ui.utils.ticksSlowly
import com.dd3boh.outertune.ui.utils.blockFocusWhen
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Player.STATE_READY
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.toBitmap
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.DEFAULT_PLAYER_BACKGROUND
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DarkModeKey
import com.dd3boh.outertune.constants.MiniPlayerHeight
import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import com.dd3boh.outertune.constants.PlayerBackgroundStyleKey
import com.dd3boh.outertune.constants.LivingColours
import com.dd3boh.outertune.constants.LivingColoursKey
import com.dd3boh.outertune.constants.LivingSmoothingKey
import com.dd3boh.outertune.constants.LivingStrengthKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.constants.PlayerHorizontalPadding
import com.dd3boh.outertune.constants.QueuePeekHeight
import com.dd3boh.outertune.constants.SeekIncrement
import com.dd3boh.outertune.constants.SeekIncrementKey
import com.dd3boh.outertune.constants.ShowLyricsKey
import com.dd3boh.outertune.constants.SwipeToSkipKey
import com.dd3boh.outertune.constants.TabletUiKey
import com.dd3boh.outertune.constants.SwipeToDismissPlayerKey
import com.dd3boh.outertune.constants.PlayerGlassIntensityKey
import com.dd3boh.outertune.constants.PlayerLiquidGlassKey
import com.dd3boh.outertune.constants.PlayerHideStatusBarKey
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.extensions.supportsWideScreen
import com.dd3boh.outertune.extensions.tabMode
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.playback.SavedQueueShown
import com.dd3boh.outertune.ui.component.BottomSheet
import com.dd3boh.outertune.ui.component.BottomSheetState
import com.dd3boh.outertune.ui.component.LocalQueueSheet
import com.dd3boh.outertune.ui.component.button.ResizableIconButton
import com.dd3boh.outertune.ui.component.dismissedAnchor
import com.dd3boh.outertune.ui.component.rememberBottomSheetState
import com.dd3boh.outertune.ui.menu.PlayerMenu
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.TourTargets
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.ui.theme.extractGradientColors
import com.dd3boh.outertune.ui.utils.SnapLayoutInfoProvider
import com.dd3boh.outertune.ui.utils.readingDirection
import com.dd3boh.outertune.utils.coilCoroutine
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberNullablePreference
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.max

@SuppressLint("UnusedBoxWithConstraintsScope")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun BottomSheetPlayer(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val TAG = "BottomSheetPlayer"
    Log.v(TAG, "PLR-1")

    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    // A menu pulled all the way up hides all of the player: what moves behind it can stand still (BottomSheetMenu).
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val menuHidesPlayer by remember(menuState, windowWidth) { derivedStateOf { menuState.coversWindow(windowWidth) } }
    val context = LocalContext.current
    val database = LocalDatabase.current

    // The error screen's ways out of YouTube wanting a sign-in lead away from the player: the sheet
    // goes down on the way, or the page opens under it unseen (as the queue's notes do).
    val leaveForSignIn = remember(navController, state) {
        {
            navController.navigate("login")
            state.collapseSoft()
        }
    }
    val leaveForProxy = remember(state) {
        {
            openProxySetting()
            state.collapseSoft()
        }
    }
    // Report a problem opened from the error screen, kept here, where the player held either way reads it.
    // The error screen kept it itself, and that screen sits at another place on a phone on its side, so
    // turning the phone while the page was open closed it. Open until it is closed, with the error it was
    // opened for, even if the player has moved on from that error meanwhile.
    var errorReport by remember { mutableStateOf<PlayerErrorReport?>(null) }
    val reportError: (PlayerErrorReport) -> Unit = remember { { report: PlayerErrorReport -> errorReport = report } }
    errorReport?.let { report -> ProblemReportDialog(onDismiss = { errorReport = null }, playerError = report) }

    // Focus follows the sheet for the keys: opened from the mini player, it lands on play and
    // pause; closed again, it goes back to the mini player's title. Left alone it vanished with
    // whichever half had just been taken away, and the next key press had nowhere to start from.
    // The effect that moves it is below the queue's sheet, which it has to ask about.
    val inputModeManager = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    val sheetLayoutDirection = LocalLayoutDirection.current
    val playPauseFocus = remember { FocusRequester() }
    val miniPlayerFocus = remember { FocusRequester() }

    val playbackState by playerConnection.playbackState.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val repeatMode by playerConnection.repeatMode.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    // A podcast episode is played and marked, never liked (Unreleased.PODCASTS): its hearts are greyed in their places.
    val isEpisode by playerConnection.isEpisode.collectAsState()

    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    // A guest who listens in a room: the transport shown disabled, the play button a mute (RoomListen, 26 Nov 2026).
    val roomListens by playerConnection.roomListens.collectAsState()
    val roomMuteButton by playerConnection.roomMuteButton.collectAsState()
    val roomMuted by playerConnection.roomMuted.collectAsState()

    val qbInit by playerConnection.service.qbInit.collectAsState()
    val swipeToSkip by rememberPreference(SwipeToSkipKey, defaultValue = false)
    val queueWindows by playerConnection.queueWindows.collectAsState()
    val shuffleOn by playerConnection.shuffleModeEnabled.collectAsState()
    // Songs put into the restored queue before play, which only the queue board knows about.
    val unloadedQueueChanged by playerConnection.service.unloadedQueueChanged.collectAsState()
    // The songs either side of this one, for the artwork strip, worked out again whenever the queue,
    // the song, shuffle or repeat changes. They used to be read straight off the player while the
    // screen drew. With the music paused nothing redraws the screen once the queue has loaded after
    // a launch, so the strip held the current song alone and a swipe had nowhere to go.
    val (previousMediaMetadata, nextMediaMetadata) = remember(swipeToSkip, qbInit, queueWindows, mediaMetadata, shuffleOn, repeatMode, unloadedQueueChanged) {
        val none = Pair<MediaMetadata?, MediaMetadata?>(null, null)
        if (!swipeToSkip) return@remember none
        val player = playerConnection.player
        val timeline = player.currentTimeline
        // Repeat one would make the song its own neighbour; the player treats it as off when
        // skipping, and so does the strip.
        val mode = if (repeatMode == REPEAT_MODE_ONE) REPEAT_MODE_OFF else repeatMode
        if (!timeline.isEmpty) {
            val index = player.currentMediaItemIndex
            fun at(i: Int): MediaMetadata? =
                i.takeIf { it != C.INDEX_UNSET && it != index }?.let { player.getMediaItemAt(it).metadata }
            return@remember Pair(at(timeline.getPreviousWindowIndex(index, mode, shuffleOn)), at(timeline.getNextWindowIndex(index, mode, shuffleOn)))
        }
        // After a cold start the player is empty until something is played: the restored queue
        // sits in the queue board and only goes into the player on play. The neighbours come
        // from there meanwhile.
        val queue = playerConnection.service.queueBoard.getCurrentQueue() ?: return@remember none
        val songs = queue.getCurrentQueueShuffled()
        val position = queue.getQueuePosShuffled()
        if (position !in songs.indices) return@remember none
        fun around(step: Int): MediaMetadata? {
            val i = position + step
            return when {
                i in songs.indices -> songs[i]
                mode == REPEAT_MODE_ALL && songs.size > 1 -> songs[(i + songs.size) % songs.size]
                else -> null
            }
        }
        Pair(around(-1), around(1))
    }
    // Keyed by song in the strip, so a neighbour that is the same song as this one (a queue with a
    // song twice in a row, or either side of this one) is left out rather than crashing it. When
    // both neighbours are one song, a two-song queue on repeat, next is the one kept: forward is
    // the swipe people make, and dropping it left that queue with no working swipe at all.
    val nextInStrip = nextMediaMetadata?.takeIf { it.id != mediaMetadata?.id }
    val previousInStrip = previousMediaMetadata?.takeIf { it.id != mediaMetadata?.id && it.id != nextInStrip?.id }
    // The same list for as long as the three songs are, so the strip is not composed again for a
    // list that only looks new.
    val mediaItems = remember(previousInStrip, mediaMetadata, nextInStrip) { listOfNotNull(previousInStrip, mediaMetadata, nextInStrip) }
    val currentMediaIndex = if (previousInStrip != null) 1 else 0


    val playerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = DEFAULT_PLAYER_BACKGROUND
    )

    val glassIntensity by rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)
    val livingStrength by rememberPreference(LivingStrengthKey, defaultValue = LivingField.DEFAULT_STRENGTH)
    val livingSmoothing by rememberPreference(LivingSmoothingKey, defaultValue = LivingField.DEFAULT_SMOOTHING)
    val livingColours by rememberEnumPreference(LivingColoursKey, defaultValue = LivingColours.MAIN)

    val liquidGlass by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)
    val swipeToDismissPlayer by rememberPreference(SwipeToDismissPlayerKey, defaultValue = true)
    // Battery use on Saver: the glass keeps its shapes and places and is drawn still, so the
    // player's background is not recorded for it and nothing blurs or bends it (LocalGlassStill).
    val glassStill = LocalGlassStill.current
    // Liquid glass drawn without the glass (LocalGlassPlain, Unreleased.GLASS_LAYOUT_PLAIN): the bar of five buttons keeps
    // its place and size as a plain panel, the other buttons take their look with Liquid glass off, and the background
    // is not recorded, since nothing reads it then.
    val glassPlain = LocalGlassPlain.current

    val seekIncrement by rememberEnumPreference(
        key = SeekIncrementKey,
        defaultValue = SeekIncrement.OFF
    )

    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val isSystemInDarkTheme = isSystemInDarkTheme()
    // As the app's theme is: dark on Battery use's Saver whatever was picked (BatteryUse.darkTheme).
    val batteryMode = LocalBatteryMode.current
    val useDarkTheme = remember(darkTheme, isSystemInDarkTheme, batteryMode) {
        BatteryUse.darkTheme(if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON, batteryMode)
    }

    val onBackgroundColor = onPlayerBackground(playerBackground, useDarkTheme)

    var showLyrics by rememberPreference(ShowLyricsKey, defaultValue = false)
    val buttonsStyle by rememberEnumPreference(PlayerButtonsStyleKey, defaultValue = PlayerButtonsStyle.CLASSIC)
    // The buttons kept outside the menu, per place (PlayerPins, issue #27): today's until chosen.
    val pinsRaw by rememberPreference(PlayerPinsKey, "")
    val pins = remember(pinsRaw) { PlayerPins.read(pinsRaw) }
    // Where the three-dots button stands, top or bottom, and always one of the two (MenuPlaces): the style's old place until chosen.
    val menuPlaceRaw by rememberPreference(PlayerMenuPlaceKey, "")
    val menuAtTop = MenuPlaces.read(menuPlaceRaw, buttonsStyle) == MenuPlace.TOP
    val menuAtBottom = !menuAtTop
    val queueAsButton by rememberPreference(QueueButtonKey, defaultValue = false)
    // Back from the queue closes the whole player, and the player opens where it was left (#30).
    val queueBackClosesPlayer by rememberPreference(QueueBackClosesPlayerKey, defaultValue = false)
    var queueLeftOpen by rememberPreference(QueueLeftOpenKey, defaultValue = false)
    // The pill under the controls naming where the music plays. With CAST_AT_TOP (his pick of 15 Nov
    // 2026) it is a switch that is off, and the cast button stands at the top right instead.
    val outputPillSwitch by rememberPreference(OutputPillKey, defaultValue = false)
    val outputPill = !Unreleased.CAST_AT_TOP || outputPillSwitch

    // Read again on a new song as well as on a new state, since the loop below only reads while the
    // player is ready. A song changed while the one before was still loading kept that song's place
    // and length under the new title until the new one played. ExoPlayer hides it, having no length
    // while it loads, so the song's own fills in below; a cast receiver has one all along, and two
    // quick skips while casting showed the first song's length for the second.
    val songId = mediaMetadata?.id
    // A restored song shows where it stopped until it is loaded into the player, which on a cold
    // start is not until play or a tap on a control (see PlayerConnection.restoredPosition).
    val restoredPosition by playerConnection.restoredPosition.collectAsState()
    // Read anew as that goes: kept from the empty player, the 0 was shown for half a second as Shuffle loaded the
    // saved queue (review of 29 Nov 2026).
    var position by rememberSaveable(playbackState, songId, restoredPosition == null) {
        mutableLongStateOf(playerConnection.player.currentPosition)
    }
    var duration by rememberSaveable(playbackState, songId, restoredPosition == null) {
        mutableLongStateOf(playerConnection.player.duration)
    }
    // The seek bar's faint rumble while it is dragged (Unreleased.HAPTICS_MORE, #176), and below Android 14 its
    // stand-in (segmentTick).
    val seekRumble = remember { SeekRumble() }
    val tickLive = remember { hapticsLive(context) }
    var sliderPosition by remember {
        mutableStateOf<Long?>(null)
    }

    // Asked for, and not read here. The position moves twice a second while a song plays, and read
    // in this body it had the whole sheet composed again each time, on every screen: the mini
    // player, the strip of covers and every control. Only the seek bar and the mini player's line
    // ask for it now (SeekBar, MiniPlayer).
    val shownPosition: () -> Long = { restoredPosition ?: position }
    // The song's own length while the player has none: before a restored song is loaded, and while
    // any song is still loading, when the bar used to drop to the start and the length went blank.
    val shownDuration = if (duration == C.TIME_UNSET) {
        mediaMetadata?.duration?.takeIf { it > 0 }?.let { it * 1000L } ?: duration
    } else {
        duration
    }

    var gradientColors by remember {
        mutableStateOf<List<Color>>(emptyList())
    }


    /**
     * Background style actually used, which is not always the one the user picked.
     *
     * BLUR draws the cover art stretched across the whole window with ContentScale.FillBounds,
     * from a 100px source. On a phone that is about a 10x upscale and the blur hides it. On a
     * 2560px wide tablet it is a 25x upscale, and FillBounds also squashes a square cover into a
     * 16:10 box, so it reads as a blocky stretched mess rather than a background.
     *
     * On big screens the gradient is simply the better picture: it is built from the artwork's own
     * colours, so it still feels like the album, and it cannot pixelate because there are no pixels
     * to stretch. The preference is left alone, so a phone keeps whatever was chosen.
     */
    // LIVING is a prototype: a build that does not offer it does not draw it either, wherever the
    // preference came from (a backup made on a build that does). Battery use on Saver draws Blur in
    // its place, about half a core less while the player is open, and keeps the setting as it is.
    val chosenPlayerBackground =
        if (playerBackground == PlayerBackgroundStyle.LIVING && !Unreleased.LIVING_BACKGROUND) DEFAULT_PLAYER_BACKGROUND
        else BatteryUse.playerBackground(playerBackground, LocalBatteryMode.current, DEFAULT_PLAYER_BACKGROUND)
    // Blur is swapped for the Gradient on a tablet only, where the blurred cover would be stretched over a big
    // window. Not on a phone on its side: its window is then as wide as a small tablet's, and it kept its Blur
    // upright but showed the Gradient sideways, or nothing at all (Niko, #testers, 18 Nov 2026).
    val effectivePlayerBackground = if (chosenPlayerBackground == PlayerBackgroundStyle.BLUR && LocalConfiguration.current.smallestScreenWidthDp >= 600) {
        PlayerBackgroundStyle.GRADIENT
    } else {
        chosenPlayerBackground
    }

    // gradient colours
    LaunchedEffect(mediaMetadata, effectivePlayerBackground) {
        // Keyed on the EFFECTIVE style. Keying on the raw preference would mean a tablet that has
        // BLUR selected never extracts any colours, and then renders a gradient of nothing.
        // Not skipped under Android's battery saver either: the Gradient then had no colours and the player went
        // black (18 Nov 2026). One palette of a 100px cover per song costs next to nothing, and Battery use's
        // Saver already takes the costly backgrounds away.
        if (effectivePlayerBackground != PlayerBackgroundStyle.GRADIENT) {
            return@LaunchedEffect
        }

        withContext(coilCoroutine) {
            val result = context.imageLoader.execute(
                ImageRequest.Builder(context)
                    .data(mediaMetadata?.getThumbnailModel(ART_PREVIEW_PX, ART_PREVIEW_PX))
                    .allowHardware(false)
                    .build()
            )

            val bitmap = result.image?.toBitmap()?.extractGradientColors()
            // A cover that cannot be read still gives a gradient: the plain grey of a cover with no colour.
            gradientColors = bitmap ?: gradientColors.ifEmpty { NO_COVER_GRADIENT }
        }
    }

    // Twice a second, and only while somebody can see it. Composition is not disposed when the
    // screen goes off, so a bare LaunchedEffect here polled the player all night on any device
    // left playing: 7200 reads an hour to move a progress bar nobody was looking at. STARTED
    // rather than RESUMED because the mini player is still visible behind a dialog or a partially
    // covering screen, and the bar should keep moving there.
    //
    // Keyed on the song as well, exactly as position and duration are: the loop writes into the
    // state it started with, and a new song makes new state. ExoPlayer goes on from a song into the
    // next one it has already buffered without leaving READY, so a loop keyed on the state alone
    // went on writing into the old song's state, and the time and both progress bars stood still
    // from the change of song until the next pause, seek or buffering.
    val lifecycleOwner = LocalLifecycleOwner.current
    // Loaded but not prepared, as when Shuffle or a seek puts the saved queue into the player before the first play
    // after a restart: nothing was read then, and the time stood still through a seek (the end-to-end test of
    // 29 Nov 2026). Never with an empty player, which has nothing to read.
    val loadedUnprepared = playbackState == STATE_IDLE && restoredPosition == null && queueWindows.isNotEmpty()
    LaunchedEffect(playbackState, songId, lifecycleOwner, loadedUnprepared) {
        if (playbackState != STATE_READY && !loadedUnprepared) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(500)
                position = playerConnection.player.currentPosition
                duration = playerConnection.player.duration
            }
        }
    }

    LaunchedEffect(qbInit, playerConnection.service.queueBoard.masterQueues.toList()) {
        Log.d(TAG, "Queues changed. qbInit = $qbInit")
        // Down, or on its way down: a queue that comes while the rule below is taking the sheet
        // down (a song from the widget or a link, played as the app opens) brings it back up.
        if (qbInit && !playerConnection.service.queueBoard.masterQueues.isEmpty() && (state.isDismissed || state.anchor == dismissedAnchor)) {
            Log.d(TAG, "Triggering sheet collapseSoft")
            state.collapseSoft()
        }
    }

    // And down again when it is up over nothing to play. Android brings a closed app's screen back
    // with the sheet where it was left, and with Persistent queue off no queue comes back with it:
    // the mini player then sat there with Play, Next and Previous doing nothing, until it was
    // swiped away (a tester, 10 Nov 2026; SavedQueueShown).
    val sheetOverNothing = SavedQueueShown.sheetOverNothing(
        queuesRead = qbInit,
        queues = playerConnection.service.queueBoard.masterQueues.size,
        songShown = mediaMetadata != null,
        sheetUp = state.anchor != dismissedAnchor,
    )
    LaunchedEffect(sheetOverNothing) {
        if (sheetOverNothing) {
            Log.d(TAG, "The sheet is up over nothing to play: dismissed")
            state.dismiss()
        }
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tabMode = rememberTabMode()
    val wideScreen = context.supportsWideScreen()

    /**
     * The two-pane landscape layout, i.e. the only configuration that actually has the artwork
     * competing with the controls for height. tabMode and narrow (<600dp) landscape both fall
     * through to the stacked portrait layout, which already reserved the queue peek correctly and
     * must not be perturbed.
     */
    val landscapeTwoPane = isLandscape && !tabMode && wideScreen

    /**
     * A tablet in landscape, which is the case with width to spare for a permanent queue pane.
     *
     * tabMode is already "tablet sized AND landscape", so this is just tabMode with the intent
     * spelled out at the point of use.
     */
    val tabletTwoPane = tabMode


    // ignoringVisibility so hiding the bars in immersive landscape does not change this bound and
    // rebuild the sheet state mid-gesture. See the matching note in MainActivity.
    val bottomBarsInset = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()

    /**
     * The collapsed queue sheet is [QueuePeekHeight] taller than the peek it actually needs, and
     * [QueueSheet] pins its expand arrow to the *top* of that strip. On a phone held upright,
     * spending 96dp on it costs little. In landscape the whole player is 384dp tall and the
     * artwork is height-constrained, so those extra 48dp come straight out of the artwork while
     * leaving the arrow floating in the middle of the transport controls.
     *
     * Landscape therefore collapses to exactly the peek. Safe: [rememberBottomSheetState] already
     * defaults collapsedBound to dismissedBound, and a slow release below the collapsed midpoint
     * can only collapse this sheet, because QueueSheet passes no onDismiss. With the two bounds
     * equal, that range is the single point where the sheet already rests. Velocity-based dismiss
     * is unaffected.
     *
     * No queue peek on a tablet either: the queue is permanently in the side pane, so reserving a
     * strip for a preview of it wastes the bottom of the screen, squashes the artwork (which is
     * sized by the height left over) and pushes the handle up into the middle of nowhere.
     *
     * The player keeps the same space clear at the bottom whether the queue opens from the sheet
     * or from its button. Giving the strip back when the button took over let everything above it
     * drop, 96dp in portrait, and the controls are pressed from memory, so turning the button on
     * must not move them.
     *
     * A small window, a keypad phone's screen or a floating window, has no room for the strip at
     * all, so there it is gone and the queue opens from a button among the controls as well as
     * from a swipe up. See [playerQueueLayout].
     */
    val queueLayout = playerQueueLayout(
        windowHeight = state.expandedBound,
        bottomInset = bottomBarsInset,
        landscape = isLandscape,
        twoPane = landscapeTwoPane || tabletTwoPane,
        queueAsButton = queueAsButton,
        songLoaded = mediaMetadata != null,
        outputRow = Unreleased.CASTING,
    )
    val queueReserve = queueLayout.reserve
    val compactPlayer = queueLayout.compact

    /**
     * With the queue on a button the sheet collapses to nothing at all: it sits wholly below the
     * screen, so the player has no handle and no pull-up gesture at the bottom, and the button is
     * the only way up. Opened, it is the same sheet with the same queue in it, and back or a drag
     * down puts it away again.
     *
     * Only while a song is loaded. The button sits with the controls, which are not drawn without
     * one, so a queue emptied by swiping its last song away left the player with no controls and,
     * with the handle gone as well, no way to the saved queues. The handle comes back until
     * something is loaded again, and since the player keeps queueReserve clear either way, nothing
     * moves when it does.
     */
    // A tablet's two panes collapse it to nothing, as with the queue on a button: the queue's arrow stands in the player's
    // column (tabletColumn), and a strip at the foot of the screen lay over the bottom of the controls and the queue's pane.
    val queueSheetState = rememberBottomSheetState(
        dismissedBound = if (tabletTwoPane) 0.dp else queueLayout.sheetDismissed,
        expandedBound = state.expandedBound,
        collapsedBound = if (tabletTwoPane) 0.dp else queueLayout.sheetCollapsed,
        // Down, unless it was left open with Back from the queue closing the player: see below.
        initialAnchor = queueSheetStartAnchor(queueBackClosesPlayer, queueLeftOpen)
    )

    // Living blur as the glass over it sees it, less often than the screen does while neither sheet moves (LivingGlass).
    val livingGlass = if (Unreleased.GLASS_RESTS) rememberLivingGlass {
        state.isExpanded && (queueSheetState.isCollapsed || queueSheetState.isExpanded || queueSheetState.isDismissed)
    } else null
    val playerBackdrop = if (livingGlass != null) rememberLayerBackdrop(onDraw = livingGlass.record) else rememberLayerBackdrop()

    // With Back from the queue closing the player, the player opens where it was left, on the
    // queue or not, after a restart as well as before one: where the queue's sheet was last sent
    // is stored here and seeds it at start. Nothing is stored with the switch off, and the sheet
    // starts down then, as it always has.
    LaunchedEffect(queueBackClosesPlayer, queueSheetState.anchor) {
        queueLeftOpenToStore(queueBackClosesPlayer, queueSheetState.anchor)?.let { open ->
            if (open != queueLeftOpen) queueLeftOpen = open
        }
    }

    // Most of the way up over the player, which is then closed to the keys.
    val queueCovers by remember(queueSheetState) { derivedStateOf { queueSheetState.progress >= 0.5f } }

    // Whether the title and artists may scroll to show the rest of themselves: only with the player open and
    // nothing over it (scrollOnceInSight). The tablet's queue pane never expands the sheet, so it stops nothing.
    val marqueeRuns = state.isExpanded && !queueCovers

    // Focus following the sheet, see playPauseFocus. Not to play and pause when the player opens
    // on the queue, which Back from the queue closing the player leaves open in it: they are
    // closed to the keys under the queue, which asks for focus itself as the player opens.
    // Connected's room circle by the title (connectedButtons) slides out from under the pair the first time it can be
    // seen arrive: the player open with no sheet over it (a sheet is a window of its own, so the player's loses the
    // focus), so a room started from a sheet or from Home is seen arriving as the sheet goes or the player opens (his
    // word of 20 Nov 2026: "when you join the circle slides in ... so it looks smooth"). Held here, where it lives while
    // the player is collapsed and its full view is not drawn. Once there it stays, through every opening of the room
    // after, and through a room coming back with a new music service (MusicService.togetherComing).
    val circleRoom by playerConnection.service.together.collectAsState()
    val circleRoomComing by playerConnection.service.togetherComing.collectAsState()
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    var roomCircleShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(circleRoom != null, state.isExpanded, windowFocused, circleRoomComing) {
        when {
            circleRoom == null && (circleRoomComing || !playerConnection.isAlive) -> Unit
            circleRoom == null -> roomCircleShown = false
            !roomCircleShown && state.isExpanded && windowFocused -> {
                delay(300)
                roomCircleShown = true
            }
        }
    }

    var sheetWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state.isExpanded, state.isCollapsed) {
        val keys = inputModeManager.inputMode == InputMode.Keyboard
        if (state.isExpanded) {
            sheetWasOpen = true
            if (keys && !queueCovers) runCatching { playPauseFocus.requestFocus() }
        } else if (state.isCollapsed && sheetWasOpen) {
            sheetWasOpen = false
            if (keys) runCatching { miniPlayerFocus.requestFocus() }
        }
    }

    // A text field left with the focus under the player kept its cursor's round handle drawn over
    // the player, the handle being a little window of its own (Ti-Die, #167). As soon as the player
    // comes up the focus leaves it; with the keys, the effect above moves it to play and pause.
    // Only a sheet that has been at rest comes up: a state made anew for new bounds can read above
    // its collapsed height for a moment with nobody moving it (SheetRise, #351).
    LaunchedEffect(state) {
        val rise = SheetRise()
        snapshotFlow { state.progress > 0f }
            .collect { above ->
                if (rise.up(above) && inputModeManager.inputMode != InputMode.Keyboard) focusManager.clearFocus()
                else if (above) Log.d(TAG, "The sheet reads above its collapsed height before it has been at rest: the page keeps its focus")
            }
    }

    // Nothing may move while the queue is on screen. The service does the re-planning on a
    // background thread and has no idea what is visible, so the screen tells it.
    //
    // queueSheetState stays expanded when the player sheet collapses or is dismissed over it, so
    // the player's own state is part of the answer. The tablet's queue pane shows the same rows
    // without ever expanding this sheet, so tabletTwoPane counts as the queue being on screen.
    //
    // And only while the app is on screen. A sheet left open when the phone was locked or another
    // app came up stayed "open" for as long as the activity lived, so the queue could not change
    // all evening; now the screen going off closes it as far as the service is concerned.
    //
    // From the moment the sheet leaves its rest, not once it is all the way up: see queueSheetUp.
    val screenLifecycle by lifecycleOwner.lifecycle.currentStateAsState()
    val onScreen = screenLifecycle.isAtLeast(Lifecycle.State.STARTED)
    val queueUp by remember(queueSheetState) { derivedStateOf { queueSheetUp(queueSheetState.progress) } }
    LaunchedEffect(queueUp, tabletTwoPane, state.isCollapsed, state.isDismissed, onScreen) {
        playerConnection.service.queueSheetOpen = computeQueueSheetOpen(
            queueSheetUp = queueUp,
            tabletTwoPane = tabletTwoPane,
            playerCollapsed = state.isCollapsed,
            playerDismissed = state.isDismissed,
            onScreen = onScreen,
        )
    }

    DisposableEffect(Unit) {
        onDispose { playerConnection.service.queueSheetOpen = false }
    }

    /**
     * Whether landscape is in lean-back mode, with the system bars hidden.
     *
     * Latched rather than derived straight from `state.isExpanded`, which is true only at the exact
     * expanded bound and therefore flips false on the very first pixel of a drag. That put the
     * system bars back mid-gesture, and since they carry window insets the entire player relaid out
     * underneath the finger: the artwork visibly disappeared the moment you started dragging and
     * came back smaller. The same thing happened in reverse while opening.
     *
     * So: enter when fully expanded, leave only once the sheet has actually settled at collapsed or
     * dismissed, and hold the current value for everything in between. Insets then change once, at
     * a moment when the layout is already changing anyway, instead of twice per gesture.
     */
    var immersiveLandscape by remember { mutableStateOf(false) }
    LaunchedEffect(isLandscape, state.isExpanded, state.isCollapsed, state.isDismissed) {
        immersiveLandscape = when {
            !isLandscape -> false
            state.isExpanded -> true
            state.isCollapsed || state.isDismissed -> false
            else -> immersiveLandscape // mid-drag, hold
        }
    }

    /**
     * Whether lean-back hides the system bars: on a phone on its side, and not on a tablet (Landscape.tablet: its short
     * side 600dp or more, the rule its layout goes by), which keeps its status bar and taskbar with the player open (his
     * answer of 3 Dec 2026). The screen still stays on while it plays (landscapeKeepAwake), as before.
     */
    val hideBars = immersiveLandscape && !LocalLandscape.current.tablet

    /**
     * Landscape with the player open is a lean-back "now playing" mode: hide the system bars, since
     * the user is looking at artwork rather than reading. An edge swipe brings them back
     * transiently, and onDispose restores them so collapsing or rotating cannot strand the user
     * without a status bar.
     *
     * Gated on [state].isExpanded so the mini player does not take over the screen.
     */
    /**
     * Upright, the switch in Look and feel hides the status bar alone while the player is open (dvd in #testers, his
     * yes of 10 Dec 2026, Unreleased.PLAYER_HIDE_STATUS_BAR), latched as [immersiveLandscape] is: set when fully open,
     * cleared once the sheet has settled closed, held mid-drag, so the insets change once and never under the finger.
     */
    val hideStatusBar by rememberPreference(PlayerHideStatusBarKey, defaultValue = false)
    var openFully by remember { mutableStateOf(false) }
    LaunchedEffect(state.isExpanded, state.isCollapsed, state.isDismissed) {
        openFully = when {
            state.isExpanded -> true
            state.isCollapsed || state.isDismissed -> false
            else -> openFully // mid-drag, hold
        }
    }
    val statusBarHidden = Unreleased.PLAYER_HIDE_STATUS_BAR && hideStatusBar && openFully && !immersiveLandscape

    val currentView = LocalView.current
    DisposableEffect(hideBars, statusBarHidden) {
        val controller = (currentView.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, currentView)
        }

        when {
            hideBars -> {
                controller?.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller?.hide(WindowInsetsCompat.Type.systemBars())
            }
            statusBarHidden -> {
                controller?.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller?.show(WindowInsetsCompat.Type.navigationBars())
                controller?.hide(WindowInsetsCompat.Type.statusBars())
            }
            else -> controller?.show(WindowInsetsCompat.Type.systemBars())
        }

        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    /**
     * This composable's two reasons to keep the screen on, contributed to [KeepScreenOnController]
     * rather than written to View.keepScreenOn directly. It is one boolean on one View, so two
     * independent writers race: whichever disposes last wins and silently clears the other's
     * request, which is exactly how a recognition listen elsewhere used to get its keep-awake
     * cleared by an unrelated play/pause here. The holder ORs every owner's reasons together
     * instead, and each owner only ever adds or removes its own.
     *
     * The lyrics reason counts only while this player sheet is actually open (not collapsed or
     * dismissed): showLyrics is a persisted preference that outlives the sheet, and without this
     * gate it kept the screen on everywhere in the app, forever, once lyrics had ever been shown.
     *
     * [isPlaying] is part of the landscape condition on purpose. "Landscape holds the screen awake"
     * is about watching playback, and a player left paused overnight in landscape would otherwise
     * hold the screen on until the battery died. Lyrics keep it awake whether or not anything is
     * playing.
     */
    val lyricsKeepAwake = showLyrics && !state.isCollapsed && !state.isDismissed
    val landscapeKeepAwake = immersiveLandscape && isPlaying
    DisposableEffect(currentView, lyricsKeepAwake, landscapeKeepAwake) {
        KeepScreenOnController.set(currentView, KeepScreenOnReason.LYRICS, lyricsKeepAwake)
        KeepScreenOnController.set(currentView, KeepScreenOnReason.IMMERSIVE_LANDSCAPE, landscapeKeepAwake)
        onDispose {
            KeepScreenOnController.set(currentView, KeepScreenOnReason.LYRICS, false)
            KeepScreenOnController.set(currentView, KeepScreenOnReason.IMMERSIVE_LANDSCAPE, false)
        }
    }


    // On its side the mini player is a panel of its upright width under the second half of the
    // page, not a bar the width of the screen, and on a tablet one in the middle of the page
    // (Landscape.floatingMini). Null upright, where the sheet is the whole width as before.
    val landscapeWindow = LocalLandscape.current
    val miniPlayerSpan = if (landscapeWindow.panelMini) {
        val insets = LocalPlayerAwareWindowInsets.current
        with(LocalDensity.current) {
            landscapeWindow.panelSpan(
                left = insets.getLeft(this, sheetLayoutDirection).toDp(),
                right = insets.getRight(this, sheetLayoutDirection).toDp(),
                rtl = sheetLayoutDirection == LayoutDirection.Rtl,
            )
        }
    } else null

    // The player's menu, from its three-dots button wherever that stands, over the queue's strip too (menuInCorner,
    // after the queue's sheet). The small Classic player's one row (queue, timer, like, menu) has no cast button, pinned
    // or not: its menu offers Cast then, or the cast sheet could not be opened from the player there (26 Nov 2026).
    var castOffScreen by remember { mutableStateOf(false) }
    val showPlayerMenu: () -> Unit = {
        menuState.show {
            PlayerMenu(
                mediaMetadata = mediaMetadata,
                navController = navController,
                playerBottomSheetState = state,
                onDismiss = menuState::dismiss,
                castOffScreen = castOffScreen,
            )
        }
    }

    // Chromatic shock ripple, adapted from notK50BML/OuterTune. Wraps the whole sheet so the
    // refraction crosses the background and the controls together, which is what makes the
    // rainbow fringing show up along element edges. Gated on the player being expanded, so the
    // mini player never pays for it, and a no-op below API 33.
    BottomSheet(
        state = state,
        modifier = modifier,
        background = {
            Log.v(TAG, "PLR-2.1")
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))
                    .fillMaxSize()
                    // Publishes the artwork and gradient we already draw as a backdrop so the glass
                    // panel can refract it. Capturing here keeps this self-contained: no MainActivity
                    // change, and the lens only ever sees pixels the player itself drew. Not while the
                    // glass is still, or drawn without the glass, when nothing reads it.
                    .then(if (glassStill || glassPlain) Modifier else Modifier.layerBackdrop(playerBackdrop))
            ) {
                // "Glass" look, requested in upstream #1282. The one-off
                // pre_rel-0.10.1-b1-glass build differed from stock only in this background: it
                // dropped the flat overlay wash, halved the gradient, put the blurred artwork at
                // half alpha and used a single blur radius. Rather than ship a second app, all four
                // are interpolated by `glassIntensity`, so 0f reproduces stock 0.10.1 exactly and
                // 1f reproduces that build exactly.
                // Rides the single Liquid glass switch. This half needs no RuntimeShader, so it
                // still works below API 33 where the refraction cannot.
                val glassT = if (liquidGlass) glassIntensity.coerceIn(0f, 1f) else 0f

                val stockOverlayAlpha = if (useDarkTheme) 0.4f else 0.55f
                val overlayColor = (if (useDarkTheme) Color.Black else Color.White)
                    .copy(alpha = lerp(stockOverlayAlpha, 0f, glassT))
                val artworkAlpha = lerp(1f, 0.5f, glassT)
                val gradientAlpha = lerp(0.8f, 0.4f, glassT)
                val blurRadius = lerp(if (useDarkTheme) 150f else 100f, 100f, glassT).dp
                if (effectivePlayerBackground == PlayerBackgroundStyle.LIVING) {
                    // Not inside the AnimatedContent below: it turns one cover's colours into the
                    // next one's by itself, and a crossfade would restart its motion at every song.
                    LivingBackground(
                        // The small cover the player draws first (Thumbnail): its colours come with it, before the sharp one.
                        cover = mediaMetadata?.getThumbnailModel(ART_PREVIEW_PX, ART_PREVIEW_PX),
                        tap = playerConnection.service.levelTap,
                        playing = isPlaying,
                        onScreen = !state.isCollapsed && !state.isDismissed,
                        covered = queueHidesBackground(playerExpanded = state.isExpanded, queueSheetExpanded = queueSheetState.isExpanded) ||
                                menuHidesPlayer,
                        strength = livingStrength,
                        smoothing = livingSmoothing,
                        colours = livingColours,
                        // its own, not a modifier's: that one costs a buffer the size of the
                        // screen at every redraw
                        alpha = artworkAlpha,
                        // Only where there is glass, and it is drawn from what is behind it.
                        glass = livingGlass?.takeIf { liquidGlass && !glassStill && !glassPlain },
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(overlayColor)
                    )
                }

                AnimatedContent(
                    targetState = mediaMetadata,
                    transitionSpec = {
                        fadeIn(tween(1000)).togetherWith(fadeOut(tween(1000)))
                    }
                ) { metadata ->
                    if (effectivePlayerBackground == PlayerBackgroundStyle.BLUR) {
                        Log.v(TAG, "PLR-2.2a")
                        // Blurred once, on the thumbnail (CoverBlur), and no longer by the GPU on
                        // every frame the window draws. Its spread is the GPU blur's sigma (Skia's
                        // 0.57735 r + 0.5) as a share of the window it is stretched over.
                        val window = LocalWindowInfo.current.containerSize
                        val sigma = with(LocalDensity.current) { blurRadius.toPx() } * 0.57735f + 0.5f
                        val blurred = remember(metadata, sigma, window) {
                            ImageRequest.Builder(context)
                                .data(metadata?.getThumbnailModel(ART_PREVIEW_PX, ART_PREVIEW_PX))
                                .size(100, 100)
                                .transformations(
                                    CoverBlur(sigma / window.width.coerceAtLeast(1), sigma / window.height.coerceAtLeast(1))
                                )
                                .build()
                        }
                        AsyncImage(
                            model = blurred,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(artworkAlpha)
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(overlayColor)
                        )
                    }
                }

                AnimatedContent(
                    targetState = gradientColors,
                    transitionSpec = {
                        fadeIn(tween(1000)).togetherWith(fadeOut(tween(1000)))
                    }
                ) { colors ->
                    if (effectivePlayerBackground == PlayerBackgroundStyle.GRADIENT && colors.size >= 2) {
                        Log.v(TAG, "PLR-2.2b")
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(colors), alpha = gradientAlpha)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(overlayColor)
                        )
                    }
                }

                if (playerBackground != PlayerBackgroundStyle.FOLLOW_THEME && showLyrics) {
                    Log.v(TAG, "PLR-2.2c")
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (useDarkTheme) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.5f))
                    )
                }
            }
        },
        // Transparent under glass: the collapsed sheet otherwise paints a solid fill over
        // exactly the region the dock refracts, so ~70% of what the dock would show is flat colour.
        // Only when the app backdrop exists, though, not whenever the setting is on: the rail
        // layout and anything below API 33 have none, the mini player then draws no panel of its
        // own, and a transparent sheet left its title lying over the list underneath.
        // Floating on a tablet it always draws a panel of its own, and the page goes on under it and beside it.
        collapsedBackgroundColor = if ((liquidGlass && LocalAppBackdrop.current != null) || LocalPlainDock.current || landscapeWindow.floatingMini) Color.Transparent
        else MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
        // performFling only dismisses when this is non-null and falls back to collapse() when it
        // is not, so withholding the callback is what actually prevents the dismiss. BottomSheet
        // reads it through rememberUpdatedState, without which toggling this at runtime would not
        // reach the already-running gesture coroutine.
        onDismiss = if (swipeToDismissPlayer) {
            { playerConnection.softKillPlayer() }
        } else null,
        // Belt and braces on top of that: with the dismiss off, the mini player should not budge
        // downwards either, rather than sliding away and springing back as if it were about to go.
        pinAtCollapsed = !swipeToDismissPlayer,
        collapsedSpan = miniPlayerSpan,
        // Docked on a tablet, the bar is solid down to the foot of the screen: nothing of the page shows under it.
        collapsedSolid = landscapeWindow.dockedMini,
        // Floating on a tablet, the player opens out of the panel, from its place and its size.
        floatingPane = if (landscapeWindow.floatingMini) miniPane() else null,
        collapsedContent = {
            MiniPlayer(
                position = shownPosition,
                duration = shownDuration,
                onExpand = state::expandSoft,
                expandFocusRequester = miniPlayerFocus,
            )
        }
    ) {
        Log.v(TAG, "PLR-3.1")

        // For the tour, whose AirPlay stop points at the cast button by the title: the player says it
        // is up as a screen does (Tour.ROUTE_NOW_PLAYING), from the moment it starts to open.
        DisposableEffect(Unit) {
            TourTargets.screenArrived(Tour.ROUTE_NOW_PLAYING)
            onDispose { TourTargets.screenLeft(Tour.ROUTE_NOW_PLAYING) }
        }

        val lol: @Composable BoxScope.() -> Unit = {
            /**
             * Landscape gets a tighter gutter and a larger type scale. In landscape the controls
             * share the width with the artwork, so the column is narrow and the default 32dp
             * gutter wastes space the progress bar and title want; the screen also sits further
             * from the eye than a held phone, so the text runs a size up.
             *
             * Hoisted to this scope because both [controlsContent] and the two-pane landscape
             * column need them.
             *
             * A small window has a narrower gutter, so the title has the width and the controls
             * have room to breathe.
             */
            val landscapePlayer = isLandscape && !tabMode
            val hPadding = when {
                // A tablet's column is exactly as wide as its cover, and everything under the cover keeps its edges.
                tabletTwoPane -> 0.dp
                compactPlayer -> CompactPlayerGutter
                landscapePlayer -> 24.dp
                else -> PlayerHorizontalPadding
            }
            val titleSize = if (landscapePlayer) 25.sp else TextUnit.Unspecified
            val artistSize = if (landscapePlayer) 19.sp else TextUnit.Unspecified

            /**
             * Transport controls run larger in landscape, where there is room for them, and
             * smaller in a small window, where there is not. See [playerControlSizes].
             *
             * Lyrics do not change them. The play button used to drop to 56dp whenever lyrics were
             * showing, to give the lyrics a little more height, and the controls jumping to a smaller
             * size as lyrics came up read as the player shrinking its buttons. The lyrics take the
             * artwork's place, which is plenty of room without the controls giving any up.
             */
            val controlSizes = playerControlSizes(landscapePlayer = landscapePlayer, compact = compactPlayer, tablet = tabletTwoPane)
            val transportIconSize = controlSizes.transportIcon
            val playButtonSize = controlSizes.playButton

            // Sleep timer, lyrics and the menu one tap away on the player itself, not only inside
            // the menu (yuuichi-s #54). The timer's fields are Compose state, so the buttons follow it.
            val (sleepTimerOn, sleepTimerLeft) = rememberSleepTimerState(playerConnection)
            var showSleepTimerDialog by remember { mutableStateOf(false) }
            if (showSleepTimerDialog) {
                SleepTimerDialog(playerConnection) { showSleepTimerDialog = false }
            }

            // A listening room's button, only while one is on. It opens the room, and the menu stays
            // last (his word of 17 Oct 2026). With ROOM_AT_FREE_END it goes at the free end of its
            // row, where nothing is pushed, so the buttons never move when a room starts or ends (his
            // rule of 15 Nov 2026); without it, as in a release, right before the menu in both styles.
            val room by playerConnection.service.together.collectAsState()
            val inRoom = room != null
            var showRoom by rememberSaveable { mutableStateOf(false) }
            if (showRoom) TogetherSheet(onDismiss = { showRoom = false })

            // The menu's entries among this style's pins, with their dialogs over the player
            // (PinActions). A room's own button stands apart only while the room is not pinned.
            // In Classic the ones drawn: beside the queue's circle the one furthest out gives way, and counted here
            // all the same, a pinned Listen together left a room with no button at all (review of 29 Nov 2026).
            val stylePins = remember(pins, buttonsStyle, queueLayout.queueButton) {
                if (buttonsStyle == PlayerButtonsStyle.CLASSIC)
                    PlayerPins.fit(PinPlace.CLASSIC, pins[PinPlace.CLASSIC].orEmpty(), PlayerPins.classicMost(queueLayout.queueButton)).toSet()
                else (pins[PinPlace.CONNECTED_TITLE].orEmpty() + pins[PinPlace.CONNECTED_ROW].orEmpty()).toSet()
            }
            // The cast button as one of the player's buttons (PlayerPin.CAST), wherever there is casting. A tablet's two
            // panes had theirs at the top right of the cover's pane, which their one column (tabletColumn) has no corner for.
            val castLook = rememberCastLook()
            val castShown = castLook != null
            val pinActions = rememberPinActions(mediaMetadata, navController, state, stylePins, inRoom, openRoom = { showRoom = true }, cast = castLook.takeIf { castShown })
            val roomApart = inRoom && PlayerPin.LISTEN_TOGETHER !in stylePins
            // Where that button goes, as said above; a pinned room's button is its pin, in the pins' place.
            val roomAtFreeEnd = roomApart && Unreleased.ROOM_AT_FREE_END
            val roomBeforeMenu = roomApart && !Unreleased.ROOM_AT_FREE_END
            // Connected's room button sits by the title, at the free end of the pair, in the normal player (his pick
            // of 19 Nov 2026): the row under the controls never takes it, so nothing there moves or narrows when a
            // room starts or ends, at any width. A full row on a 360 dp phone had no room for it even hung at 42 dp,
            // and every button moved and narrowed from 56 to 52 dp. The pair is anchored at the end, so share and
            // like stay where they are and the title is one segment narrower while the room lasts. A pinned room is
            // its pin and stays in the pins' place. A small player keeps it in its row, counted in with the others.
            val roomByTitle = roomApart && !compactPlayer

            // Glass for the connected buttons whenever the player has it: they are separate buttons,
            // apart from the transport buttons' bar. Drawn without the glass, their look with it off.
            val buttonBackdrop = if (liquidGlass && !glassPlain) playerBackdrop else null

            val shareLink = rememberShareLink()
            val shareSong: () -> Unit = {
                mediaMetadata?.let { song ->
                    // A file on the phone has no link to share: its Share is greyed, and says why if reached anyway.
                    if (song.isLocal) {
                        Toaster.show(context, R.string.pin_not_for_local)
                        return@let
                    }
                    ActivityLog.note(context, database, song.id, SignalKind.SHARE)
                    // A podcast episode's own link, YouTube Music's (Unreleased.PODCASTS): the song page is for music.
                    shareLink(if (isEpisode) episodeLink(song) else ShareLinks.song(song.id, song.title, song.artists.map { it.name }, song.duration, song.album != null)) {}
                }
            }

            // The heart on a podcast episode (Unreleased.PODCASTS): greyed in its place, and a tap says why, as a greyed
            // pin's does; a like it had before podcasts came can still be taken back (MusicService.toggleLike).
            val likeSong: () -> Unit = {
                if (isEpisode && currentSong?.song?.liked != true) Toaster.show(context, R.string.pin_not_for_episode)
                else playerConnection.toggleLike()
            }

            // With the queue on a button, this is the only way the queue sheet comes up.
            val openQueue: () -> Unit = {
                queueSheetState.expandSoft()
                // With more haptics the button it is on ticks, as every button of the player does.
                if (!Unreleased.HAPTICS_MORE) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            }

            // Classic: circles beside the title. Tertiary on the timer while it runs, and a
            // tap then opens its sheet, as the menu's entry does. With the queue on a button it comes
            // first, so like and the menu stay where they always were at the end of the row.
            val queueCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = rememberVectorPainter(Icons.AutoMirrored.Rounded.QueueMusic),
                    contentDescription = stringResource(R.string.queue),
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                    onClick = openQueue
                )
            }
            val timerCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = rememberVectorPainter(Icons.Rounded.Timer),
                    contentDescription = stringResource(R.string.sleep_timer),
                    container = if (sleepTimerOn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    content = if (sleepTimerOn) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                    onClick = { showSleepTimerDialog = true }
                )
            }
            val likeCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = painterResource(if (currentSong?.song?.liked == true) R.drawable.favorite else R.drawable.favorite_border),
                    contentDescription = likeName(currentSong?.song?.liked == true),
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                    onClick = likeSong,
                    // Under Strong a like is two clicks, taking it back the pop.
                    tap = if (currentSong?.song?.liked == true) Feel.POP else Feel.DOUBLE,
                    greyed = isEpisode && currentSong?.song?.liked != true,
                )
            }
            val roomCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = rememberVectorPainter(Icons.Rounded.Group),
                    contentDescription = stringResource(R.string.together_in_room),
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                    onClick = { showRoom = true }
                )
            }
            // The cast button as 0.13 draws it, filled in the timer's on colour while a receiver plays and saying where it plays.
            val castCircle: @Composable () -> Unit = {
                castLook?.let { cast ->
                    PlayerCircleButton(
                        painter = rememberVectorPainter(cast.icon),
                        contentDescription = cast.description,
                        container = if (cast.casting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        content = if (cast.casting) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                        onClick = cast.open,
                        modifier = Modifier.tourTarget(Tour.PLAYER_CAST),
                    )
                }
            }
            val menuCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = rememberVectorPainter(Icons.Rounded.MoreVert),
                    contentDescription = stringResource(R.string.options),
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                    onClick = showPlayerMenu
                )
            }

            // Lyrics on and off, as the connected row's button has always done it.
            val toggleLyrics: () -> Unit = {
                if (!showLyrics) mediaMetadata?.id?.let { ActivityLog.note(context, database, it, SignalKind.LYRICS) }
                showLyrics = !showLyrics
            }
            val shareCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = rememberVectorPainter(Icons.Rounded.Share),
                    nudge = SHARE_NUDGE,
                    contentDescription = stringResource(R.string.share),
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                    onClick = shareSong
                )
            }
            val lyricsCircle: @Composable () -> Unit = {
                PlayerCircleButton(
                    painter = rememberVectorPainter(Icons.Rounded.Lyrics),
                    contentDescription = stringResource(R.string.toggle_lyrics),
                    container = if (showLyrics) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    content = if (showLyrics) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                    onClick = toggleLyrics,
                    on = showLyrics,
                    // It opens and closes the lyrics, so under Strong it clicks as cast and the menu do (Ti-Die, 23 Nov 2026).
                    tap = Feel.FIRM,
                )
            }
            val pinCircle: @Composable (PlayerPin) -> Unit = { pin -> PinGreyed(pinActions.unavailable(pin)) {
                when (pin) {
                    PlayerPin.SHARE -> shareCircle()
                    PlayerPin.LYRICS -> lyricsCircle()
                    PlayerPin.TIMER -> timerCircle()
                    PlayerPin.LIKE -> likeCircle()
                    PlayerPin.CAST -> castCircle()
                    else -> {
                        val on = pinActions.on(pin)
                        val busy = pinActions.busy(pin)
                        PlayerCircleButton(
                            painter = pinPainter(pin, on, busy),
                            contentDescription = pinLabel(pin, on, busy),
                            container = if (on) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                            content = if (on) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                            onClick = { pinActions.run(pin) },
                        )
                    }
                }
            } }

            /** Classic's pins by the title, as many as fit there beside the queue's circle or without it. */
            fun classicPins(queueCircle: Boolean): List<PlayerPin> =
                PlayerPins.fit(PinPlace.CLASSIC, pins[PinPlace.CLASSIC].orEmpty(), PlayerPins.classicMost(queueCircle))
                    .filter(pinActions.shown)

            val classicButtons: @Composable RowScope.() -> Unit = {
                Log.v(TAG, "PLR-3.xa")
                Spacer(modifier = Modifier.width(10.dp))

                // A room's circle, with ROOM_AT_FREE_END, first: the row stands at the end of its
                // line, beside the title or at the top of the column, so its first place is the free
                // end, and the circle there leaves the timer, the heart and the menu where they were.
                if (roomAtFreeEnd) {
                    roomCircle()
                    Spacer(modifier = Modifier.width(7.dp))
                }
                if (queueLayout.queueButton) {
                    queueCircle()
                    Spacer(modifier = Modifier.width(7.dp))
                }
                classicPins(queueCircle = queueLayout.queueButton).forEach { pin ->
                    pinCircle(pin)
                    Spacer(modifier = Modifier.width(7.dp))
                }
                // Without it, as in a release, right before the menu.
                if (roomBeforeMenu) {
                    roomCircle()
                    Spacer(modifier = Modifier.width(7.dp))
                }
                if (menuAtTop) menuCircle()
            }

            // Where the buttons by the title stand in this layout, and there is always a place: see titleButtonsPlace.
            val titleButtons = titleButtonsPlace(
                landscape = isLandscape,
                tablet = tabletTwoPane,
                wide = wideScreen,
                small = compactPlayer,
                style = buttonsStyle,
            )

            /**
             * Classic's four circles in a small window, two in a column on each side of the cover:
             * queue and sleep timer on the left, like and the menu on the right. The window is
             * wider than it is tall there, so the cover is held back by height, and a row of the
             * circles above the title took height the cover could have had. On a keypad, left and
             * right from the cover reach them.
             */
            val classicBesideCover = titleButtons == TitleButtonsPlace.BESIDE_COVER
            val classicSideColumn: @Composable (Boolean) -> Unit = { left ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The queue first and the menu last with the pins between, half on each side, and a
                    // listening room's circle while one is on: see classicSideColumns.
                    val pinned = classicPins(queueCircle = true)
                    val (onLeft, onRight) = classicSideColumns(pinned, roomApart, roomAtFreeEnd = Unreleased.ROOM_AT_FREE_END, menu = menuAtTop)
                    for (circle in if (left) onLeft else onRight) {
                        when (circle) {
                            SideCircle.Queue -> queueCircle()
                            SideCircle.Room -> roomCircle()
                            SideCircle.Menu -> menuCircle()
                            is SideCircle.Pin -> pinCircle(circle.pin)
                        }
                    }
                }
            }

            // Connected: share and like beside the title as one pair, round on the outside and
            // nearly square where they meet. A local file has no link to share, so it gets like alone.
            // Connected's pair by the title: share and like as they have always been, and the timer
            // and lyrics in share's colours while off, their own while on.
            val titleSegment: @Composable (PlayerPin, Shape) -> Unit = { pin, shape -> PinGreyed(pinActions.unavailable(pin)) {
                val liked = currentSong?.song?.liked == true
                when (pin) {
                    PlayerPin.SHARE -> PlayerActionSegment(
                        painter = rememberVectorPainter(Icons.Rounded.Share),
                        nudge = SHARE_NUDGE,
                        contentDescription = stringResource(R.string.share),
                        shape = shape,
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = shareSong,
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                    )
                    PlayerPin.LIKE -> PlayerActionSegment(
                        painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                        contentDescription = likeName(liked),
                        shape = shape,
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                        onClick = likeSong,
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                        tap = if (liked) Feel.POP else Feel.DOUBLE,
                        greyed = isEpisode && !liked,
                    )
                    PlayerPin.TIMER -> PlayerActionSegment(
                        painter = rememberVectorPainter(Icons.Rounded.Timer),
                        contentDescription = stringResource(R.string.sleep_timer),
                        shape = shape,
                        container = if (sleepTimerOn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondaryContainer,
                        content = if (sleepTimerOn) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { showSleepTimerDialog = true },
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                    )
                    PlayerPin.LYRICS -> PlayerActionSegment(
                        painter = rememberVectorPainter(Icons.Rounded.Lyrics),
                        contentDescription = stringResource(R.string.toggle_lyrics),
                        shape = shape,
                        container = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        content = if (showLyrics) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = toggleLyrics,
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                        on = showLyrics,
                        // Opens and closes the lyrics: as cast and the menu under Strong.
                        tap = Feel.FIRM,
                    )
                    // In share's colours, the timer's on colour while a receiver plays.
                    PlayerPin.CAST -> castLook?.let { cast ->
                        PlayerActionSegment(
                            painter = rememberVectorPainter(cast.icon),
                            contentDescription = cast.description,
                            shape = shape,
                            container = if (cast.casting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondaryContainer,
                            content = if (cast.casting) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = cast.open,
                            backdrop = buttonBackdrop,
                            glassIntensity = glassIntensity,
                            modifier = Modifier.tourTarget(Tour.PLAYER_CAST),
                        )
                    }
                    else -> {
                        val on = pinActions.on(pin)
                        val busy = pinActions.busy(pin)
                        PlayerActionSegment(
                            painter = pinPainter(pin, on, busy),
                            contentDescription = pinLabel(pin, on, busy),
                            shape = shape,
                            container = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                            content = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = { pinActions.run(pin) },
                            backdrop = buttonBackdrop,
                            glassIntensity = glassIntensity,
                        )
                    }
                }
            } }

            val connectedButtons: @Composable RowScope.() -> Unit = {
                Log.v(TAG, "PLR-3.xa")
                Spacer(modifier = Modifier.width(10.dp))

                val titlePins = pins[PinPlace.CONNECTED_TITLE].orEmpty().filter(pinActions.shown)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.offset(y = 4.dp)
                ) {
                    // The room's own circle (roomByTitle), out of the pair so it reads as something extra and not one
                    // of the pinned buttons (Ti-Die, his yes of 20 Nov 2026). It slides out from under the pair as a
                    // room starts, and back under it as it ends; the pair does not move.
                    AnimatedVisibility(
                        visible = roomCircleShown && roomByTitle,
                        enter = expandHorizontally(expandFrom = Alignment.End) + slideInHorizontally { it },
                        exit = shrinkHorizontally(shrinkTowards = Alignment.End) + slideOutHorizontally { it },
                    ) {
                        Row {
                            PlayerActionSegment(
                                painter = rememberVectorPainter(Icons.Rounded.Group),
                                contentDescription = stringResource(R.string.together_in_room),
                                shape = CircleShape,
                                circle = true,
                                container = MaterialTheme.colorScheme.primary,
                                content = MaterialTheme.colorScheme.onPrimary,
                                onClick = { showRoom = true },
                                backdrop = buttonBackdrop,
                                glassIntensity = glassIntensity,
                            )
                            if (titlePins.isNotEmpty() || menuAtTop) Spacer(Modifier.width(RoomCircleGap))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(ConnectedButtonGap)) {
                        val titleCount = titlePins.size + if (menuAtTop) 1 else 0
                        titlePins.forEachIndexed { i, pin ->
                            titleSegment(pin, connectedShape(first = i == 0, last = i == titleCount - 1))
                        }
                        // The three-dots button at the top: the pair's last segment, in share's colours.
                        if (menuAtTop) {
                            PlayerActionSegment(
                                painter = rememberVectorPainter(Icons.Rounded.MoreVert),
                                contentDescription = stringResource(R.string.options),
                                shape = connectedShape(first = titlePins.isEmpty(), last = true),
                                container = MaterialTheme.colorScheme.secondaryContainer,
                                content = MaterialTheme.colorScheme.onSecondaryContainer,
                                onClick = showPlayerMenu,
                                backdrop = buttonBackdrop,
                                glassIntensity = glassIntensity,
                            )
                        }
                    }
                }
            }

            val actionButtons = if (buttonsStyle == PlayerButtonsStyle.CONNECTED) connectedButtons else classicButtons

            /**
             * Whether the buttons by the title sit beside it, sharing its line, or in a row above
             * it. titleButtonsPlace says which, in every layout.
             *
             * Always in portrait. Phone landscape used to put them in a row above the title, and a
             * long title then ran on right underneath share and like, touching them wherever the
             * short landscape screen left no gap. Connected keeps its pair beside the title there
             * too now, which also hands that row's height back to the controls. Classic keeps its
             * row at the top of the two-pane column, lined up with the artwork, and narrow
             * landscape keeps the buttons above the title.
             *
             * A tablet in landscape has them beside the title too, as upright: its left pane is the
             * upright player's column. It used to show them nowhere unless Classic's queue circle
             * needed them, so a tablet had no like button, and in Classic, the default, no
             * three-dots button either: nothing on its player opened the menu (a Galaxy Tab S9 FE,
             * on Discord, 3 Dec 2026). Its cast button stays at the top right (castShown), so there
             * is still only one.
             *
             * A small window puts Classic's circles beside the cover instead (see classicBesideCover):
             * four circles beside the title left the title a few letters on a keypad phone, and a
             * row of them above it took height from the cover. Connected's pair stays beside the
             * title, with the queue in the row under the controls.
             */
            val buttonsAboveTitle = titleButtons == TitleButtonsPlace.ABOVE_TITLE
            val buttonsBesideTitle = titleButtons == TitleButtonsPlace.BESIDE_TITLE

            // Lyrics, the sleep timer and the menu under the transport controls, filled while the
            // thing they control is on. The timer shows what is left, so a running timer is visible
            // without opening anything, and a tap on it cancels, as the menu's entry does. With the
            // queue on a button it is the first of the row, in front of lyrics, the other button
            // that opens a view, and the whole row is centred with it in (#142). A small player
            // always has it, so there it is simply one of four, all centred together.
            val quickActions: @Composable () -> Unit = {
                val inactive = onBackgroundColor.copy(alpha = 0.12f)
                val rowPins = pins[PinPlace.CONNECTED_ROW].orEmpty().filter(pinActions.shown)
                // The room's segment is in this row only in a small player (roomInRow): the normal player has it by
                // the title (roomByTitle). Here it is counted in with the rest, first with ROOM_AT_FREE_END, else right
                // before the menu, and the row is centred with it in.
                val roomInRow = roomApart && !roomByTitle
                val rowRoomFirst = roomAtFreeEnd && roomInRow
                val rowRoomBeforeMenu = roomBeforeMenu && roomInRow
                val actionWidth = if (compactPlayer) {
                    compactQuickActionWidth(
                        rowWidth = windowWidth() - hPadding * 2,
                        // The queue, the pins, the room while one is on, and the menu.
                        count = rowPins.size + 1 + (if (menuAtBottom) 1 else 0) + (if (roomApart) 1 else 0),
                        gap = ConnectedButtonGap,
                        preferred = QuickActionWidth,
                    )
                } else QuickActionWidth
                // Every button of the row in the order drawn, so the first is round at its start and the last at its end
                // whether the three-dots button is the last of them or stands at the top.
                val rowTotal = (if (rowRoomFirst) 1 else 0) + (if (queueLayout.queueButton) 1 else 0) + rowPins.size +
                    (if (rowRoomBeforeMenu) 1 else 0) + (if (menuAtBottom) 1 else 0)
                fun shapeAt(index: Int): RoundedCornerShape = connectedShape(first = index == 0, last = index == rowTotal - 1)
                val queueAt = if (rowRoomFirst) 1 else 0
                val pinsAt = queueAt + if (queueLayout.queueButton) 1 else 0
                val roomBeforeMenuAt = pinsAt + rowPins.size
                val menuAt = roomBeforeMenuAt + if (rowRoomBeforeMenu) 1 else 0
                val queueSegment: @Composable () -> Unit = {
                    PlayerActionSegment(
                        painter = rememberVectorPainter(Icons.AutoMirrored.Rounded.QueueMusic),
                        contentDescription = stringResource(R.string.queue),
                        shape = shapeAt(queueAt),
                        container = inactive,
                        filled = false,
                        content = onBackgroundColor,
                        width = actionWidth,
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                        onClick = openQueue,
                    )
                }
                val roomSegment: @Composable (Int) -> Unit = { at ->
                    PlayerActionSegment(
                        painter = rememberVectorPainter(Icons.Rounded.Group),
                        contentDescription = stringResource(R.string.together_in_room),
                        shape = shapeAt(at),
                        container = MaterialTheme.colorScheme.primary,
                        filled = true,
                        content = MaterialTheme.colorScheme.onPrimary,
                        width = actionWidth,
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                        onClick = { showRoom = true },
                    )
                }
                // No room's segment hangs off this row any more (CentredRow's hangingFirst is not asked for): in the
                // normal player it is by the title, and a small player counts it in with the rest.
                // Nothing in it, with the three-dots button at the top and nothing else here, is no row.
                if (rowTotal > 0) CentredRow(
                    gap = ConnectedButtonGap,
                    gutter = hPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPadding)
                        .padding(top = ConnectedRowGap.above(compactPlayer, tablet = tabletTwoPane))
                ) {
                    if (rowRoomFirst) roomSegment(0)
                    if (queueLayout.queueButton) queueSegment()
                    rowPins.forEachIndexed { i, pin ->
                        val shape = shapeAt(pinsAt + i)
                        val liked = currentSong?.song?.liked == true
                        PinGreyed(pinActions.unavailable(pin)) { when (pin) {
                            PlayerPin.LYRICS -> PlayerActionSegment(
                                painter = rememberVectorPainter(Icons.Rounded.Lyrics),
                                contentDescription = stringResource(R.string.toggle_lyrics),
                                shape = shape,
                                container = if (showLyrics) MaterialTheme.colorScheme.primary else inactive,
                                filled = showLyrics,
                                content = if (showLyrics) MaterialTheme.colorScheme.onPrimary else onBackgroundColor,
                                width = actionWidth,
                                backdrop = buttonBackdrop,
                                glassIntensity = glassIntensity,
                                onClick = toggleLyrics,
                                on = showLyrics,
                                // Opens and closes the lyrics: as cast and the menu under Strong.
                                tap = Feel.FIRM,
                            )
                            PlayerPin.TIMER -> PlayerActionSegment(
                                painter = rememberVectorPainter(Icons.Rounded.Timer),
                                contentDescription = stringResource(R.string.sleep_timer),
                                shape = shape,
                                container = if (sleepTimerOn) MaterialTheme.colorScheme.tertiary else inactive,
                                filled = sleepTimerOn,
                                content = if (sleepTimerOn) MaterialTheme.colorScheme.onTertiary else onBackgroundColor,
                                width = actionWidth,
                                label = if (sleepTimerOn && sleepTimerLeft > 0) makeTimeString(sleepTimerLeft) else null,
                                backdrop = buttonBackdrop,
                                glassIntensity = glassIntensity,
                                onClick = { showSleepTimerDialog = true },
                            )
                            PlayerPin.SHARE -> PlayerActionSegment(
                                painter = rememberVectorPainter(Icons.Rounded.Share),
                                nudge = SHARE_NUDGE,
                                contentDescription = stringResource(R.string.share),
                                shape = shape,
                                container = inactive,
                                filled = false,
                                content = onBackgroundColor,
                                width = actionWidth,
                                backdrop = buttonBackdrop,
                                glassIntensity = glassIntensity,
                                onClick = shareSong,
                            )
                            PlayerPin.LIKE -> PlayerActionSegment(
                                painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                                contentDescription = likeName(liked),
                                shape = shape,
                                container = if (liked) MaterialTheme.colorScheme.primary else inactive,
                                filled = liked,
                                content = if (liked) MaterialTheme.colorScheme.onPrimary else onBackgroundColor,
                                width = actionWidth,
                                backdrop = buttonBackdrop,
                                glassIntensity = glassIntensity,
                                onClick = likeSong,
                                tap = if (liked) Feel.POP else Feel.DOUBLE,
                                greyed = isEpisode && !liked,
                            )
                            PlayerPin.CAST -> castLook?.let { cast ->
                                PlayerActionSegment(
                                    painter = rememberVectorPainter(cast.icon),
                                    contentDescription = cast.description,
                                    shape = shape,
                                    container = if (cast.casting) MaterialTheme.colorScheme.primary else inactive,
                                    filled = cast.casting,
                                    content = if (cast.casting) MaterialTheme.colorScheme.onPrimary else onBackgroundColor,
                                    width = actionWidth,
                                    backdrop = buttonBackdrop,
                                    glassIntensity = glassIntensity,
                                    onClick = cast.open,
                                    modifier = Modifier.tourTarget(Tour.PLAYER_CAST),
                                )
                            }
                            else -> {
                                val on = pinActions.on(pin)
                                val busy = pinActions.busy(pin)
                                PlayerActionSegment(
                                    painter = pinPainter(pin, on, busy),
                                    contentDescription = pinLabel(pin, on, busy),
                                    shape = shape,
                                    container = if (on) MaterialTheme.colorScheme.primary else inactive,
                                    filled = on,
                                    content = if (on) MaterialTheme.colorScheme.onPrimary else onBackgroundColor,
                                    width = actionWidth,
                                    backdrop = buttonBackdrop,
                                    glassIntensity = glassIntensity,
                                    onClick = { pinActions.run(pin) },
                                )
                            }
                        } }
                    }
                    if (rowRoomBeforeMenu) roomSegment(roomBeforeMenuAt)
                    if (menuAtBottom) PlayerActionSegment(
                        painter = rememberVectorPainter(Icons.Rounded.MoreVert),
                        contentDescription = stringResource(R.string.options),
                        shape = shapeAt(menuAt),
                        container = inactive,
                        filled = false,
                        content = onBackgroundColor,
                        width = actionWidth,
                        backdrop = buttonBackdrop,
                        glassIntensity = glassIntensity,
                        onClick = showPlayerMenu,
                    )
                }
            }

            val controlsContent: @Composable ColumnScope.(MediaMetadata) -> Unit = { mediaMetadata ->
                Log.v(TAG, "PLR-3.xb")
                val playPauseRoundness by animateDpAsState(
                    targetValue = if (isPlaying) controlSizes.playingCorner else controlSizes.pausedCorner,
                    animationSpec = tween(durationMillis = 100, easing = LinearEasing),
                    label = "playPauseRoundness"
                )

                // Action buttons for landscape, above the title. The two-pane layout hoists these
                // to the top of its controls column instead, so this only covers narrow landscape,
                // which still uses the stacked layout, and Classic in a small window.
                if (buttonsAboveTitle) {
                    Row(
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = hPadding, end = hPadding, bottom = if (compactPlayer) 8.dp else 16.dp)
                    ) {
                        actionButtons()
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPadding)
                ) {
                    // The title and artists only ever get the width left of the buttons. They
                    // scroll when they do not fit, and fade out at the end rather than stopping
                    // mid-letter against the first button.
                    Column(modifier = Modifier.weight(1f)) {
                        // The title scrolls, and fades, in the direction of its own letters. In
                        // the app's direction a title written the other way began at its far
                        // end: "…Julian Casablancas)" in the Arabic app. The column still puts
                        // it on the app's side.
                        CompositionLocalProvider(
                            LocalLayoutDirection provides readingDirection(mediaMetadata.title, LocalLayoutDirection.current)
                        ) {
                            Text(
                                text = mediaMetadata.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontSize = titleSize,
                                color = onBackgroundColor,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fadeWhenClipped()
                                    .scrollOnceInSight(marqueeRuns, delayMillis = 3000)
                                    .clickable(enabled = mediaMetadata.album != null) {
                                        haptic.tapTick()
                                        navController.navigate("album/${mediaMetadata.album!!.id}")
                                        state.collapseSoft()
                                    }
                            )
                        }

                        Row(modifier = Modifier.fadeWhenClipped()) {
                            mediaMetadata.artists.fastForEachIndexed { index, artist ->
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = artistSize,
                                    color = onBackgroundColor,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .scrollOnceInSight(marqueeRuns, delayMillis = 5000)
                                        .clickable(enabled = artist.id != null) {
                                            haptic.tapTick()
                                            mediaMetadata?.id?.let { ActivityLog.note(context, database, it, SignalKind.ARTIST_PAGE) }
                                            navController.navigate("artist/${artist.id}")
                                            state.collapseSoft()
                                        }
                                )

                                if (index != mediaMetadata.artists.lastIndex) {
                                    // One line even when squeezed to nothing by a long name before
                                    // it, or it wraps and makes the artist line taller.
                                    Text(
                                        text = ", ",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontSize = artistSize,
                                        color = onBackgroundColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (buttonsBesideTitle) {
                        actionButtons()
                    }
                }

                PlaybackOrder {
                    SeekBar(
                        position = shownPosition,
                        duration = shownDuration,
                        sliderPosition = { sliderPosition },
                        onSlide = {
                            sliderPosition = it
                            // A tick for each move was too granular to feel right; one each fortieth of
                            // the bar the finger travels is a faint rumble (#176).
                            if (Unreleased.HAPTICS_MORE && seekRumble.tick(it, shownDuration)) {
                                haptic.segmentTick(currentView, tickLive, frequent = true)
                            }
                            // A click as the bar hits its start or its end, where the click on letting go used to be,
                            // under Strong a tad softer than the volume's (Ti-Die, 23 Nov 2026).
                            if (Unreleased.HAPTICS_MORE && seekRumble.hitsEnd(it, shownDuration)) {
                                haptic.segmentTick(currentView, tickLive, strong = Feel.EDGE)
                            }
                        },
                        onSlideDone = {
                            seekRumble.reset()
                            sliderPosition?.let {
                                if (playerConnection.player.currentMediaItem == null) {
                                    // Nothing is loaded yet, so there is nothing to seek: move where
                                    // the restored song will start instead, whether or not it already
                                    // had a saved point (restoredPosition is null when the process died
                                    // before ever pausing, since ResumePoint.afterTransition leaves the
                                    // saved position at TIME_UNSET for an ordinary song change).
                                    playerConnection.service.queueBoard.getCurrentQueue()?.lastSongPos = it
                                    playerConnection.restoredPosition.value = it
                                } else {
                                    playerConnection.player.seekTo(it)
                                    position = it
                                }
                            }
                            // No haptic on letting go: after the ticks it felt odd (Ti-Die, 20 Nov 2026). The ends click instead.
                            sliderPosition = null
                        },
                        // Android took the finger, a back swipe from the edge above all: the song stays where it was (#499).
                        onSlideCancel = {
                            seekRumble.reset()
                            sliderPosition = null
                        },
                        // From the keys, left and right seek in steps of a few seconds, which a
                        // whole song's worth of one percent nudges was not. Up and down move on
                        // rather than nudging the slider, which would otherwise hold on to focus.
                        onKey = onKey@{ event ->
                            val forward = when (event.key) {
                                Key.DirectionRight -> true
                                Key.DirectionLeft -> false
                                Key.DirectionUp, Key.DirectionDown -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        focusManager.moveFocus(
                                            if (event.key == Key.DirectionUp) FocusDirection.Up else FocusDirection.Down
                                        )
                                    }
                                    return@onKey true
                                }
                                else -> return@onKey false
                            }
                            if (event.type == KeyEventType.KeyDown && playerConnection.player.currentMediaItem != null) {
                                val target = dpadSeekTarget(playerConnection.player.currentPosition, shownDuration, forward)
                                playerConnection.player.seekTo(target)
                                position = target
                            }
                            true
                        },
                        gutter = hPadding,
                        color = onBackgroundColor,
                        below = controlSizes.gapAboveTransport,
                        room = room,
                    )

                    // The bar's glass is a layer of its own behind the buttons, the row's size and in its
                    // place, not a modifier of the row: the glass library draws its rim after whatever is
                    // inside the glass, so the rim crossed the play button, which is as tall as the bar, at
                    // its top and bottom edges (dvd, 13 Nov 2026). Drawn first, the rim is under the button.
                    // There whenever Liquid glass is on: "Group the player buttons", which took the bar away,
                    // went in 0.13 (his ask of 27 Nov 2026), and everyone has its default.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPadding)
                    ) {
                        if (liquidGlass) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .then(
                                        if (glassPlain) {
                                            // Drawn without the glass: the same bar in the same place, a plain panel as the dock is.
                                            Modifier.plainPanel(RoundedCornerShape(32.dp))
                                        } else if (glassStill) {
                                            // The same bar, still: its rim and shadow, and a light wash where the lens was.
                                            Modifier.stillGlass { RoundedCornerShape(32.dp) }.background(onBackgroundColor.copy(alpha = 0.10f), RoundedCornerShape(32.dp))
                                        } else {
                                            Modifier.drawBackdrop(
                                                backdrop = playerBackdrop,
                                                shape = { RoundedCornerShape(32.dp) },
                                                effects = {
                                                    blur(4f.dp.toPx())
                                                    lens(
                                                        refractionHeight = 24f.dp.toPx() * glassIntensity,
                                                        refractionAmount = 32f.dp.toPx() * glassIntensity,
                                                        depthEffect = true,
                                                        chromaticAberration = true
                                                    )
                                                }
                                            )
                                        }
                                    )
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val shuffleModeEnabled by playerConnection.shuffleModeEnabled.collectAsState()
                            // With Smart Shuffle (Unreleased.SMART_SHUFFLE) a third look, in the same place and size;
                            // without it, Shuffle's two, from the player's shuffle alone.
                            val shuffleStep = if (Unreleased.SMART_SHUFFLE) playerConnection.shuffleStep.collectAsState().value
                                else SmartShuffle.step(shuffleModeEnabled, smart = false)
                            // A guest following a room plays the room's order: shuffle and repeat say who decides (RoomOnBar.kt).
                            val orderHeld by rememberOrderHeld(playerConnection)

                            Box(modifier = Modifier.weight(1f)) {
                                // Off is the plain shuffle icon, on stands on repeat's lit box (ShuffleLook, 19 Nov 2026).
                                ShuffleButton(
                                    step = shuffleStep,
                                    modifier = Modifier
                                        .size(transportIconSize)
                                        .padding(4.dp)
                                        .align(Alignment.Center)
                                        .named(shuffleName(shuffleStep)),
                                    color = onBackgroundColor,
                                    // Shown disabled while this phone only listens in a room (RoomListen).
                                    enabled = !orderHeld,
                                    // After a cold start the player holds nothing and shows the saved queue: the
                                    // first tap loads it, as skip and play do, and as the queue's own bar does (#127).
                                    // Read straight from the player, the button stayed greyed out until play.
                                    onClick = {
                                        if (orderHeld) return@ShuffleButton sayOrderHeld(context, playerConnection)
                                        // Under Strong as a like: read before the tap turns it.
                                        val feel = buttonFeel(turnsOff = shuffleModeEnabled)
                                        playerConnection.loadQueueIfEmpty()
                                        playerConnection.triggerShuffle()
                                        haptic.felt(feel, HapticFeedbackType.SegmentFrequentTick)
                                    }
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                ResizableIconButton(
                                    icon = Icons.Rounded.SkipPrevious,
                                    enabled = canSkipPrevious,
                                    modifier = Modifier
                                        .size(transportIconSize)
                                        .align(Alignment.Center)
                                        .named(stringResource(R.string.widget_previous)),
                                    color = onBackgroundColor,
                                    onClick = {
                                        playerConnection.loadQueueIfEmpty().seekToPrevious()
                                        haptic.felt(Feel.FIRM, HapticFeedbackType.SegmentFrequentTick)
                                    }
                                )
                            }

                            if (seekIncrement != SeekIncrement.OFF) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ResizableIconButton(
                                        icon = Icons.Rounded.FastRewind,
                                        enabled = !roomListens,
                                        modifier = Modifier
                                            .size(transportIconSize)
                                            .align(Alignment.Center)
                                            .named(seekBackName()),
                                        color = onBackgroundColor,
                                        onClick = {
                                            playerConnection.loadQueueIfEmpty().let { it.seekTo(it.currentPosition - seekIncrement.millisec) }
                                        }
                                    )
                                }
                            }

                            Spacer(Modifier.width(PlayButtonGap))

                            Box(
                                modifier = Modifier
                                    .size(playButtonSize)
                                    .animateContentSize()
                                    .clip(RoundedCornerShape(playPauseRoundness))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .focusRequester(playPauseFocus)
                                    .clickable {
                                        // One call. Loading the saved queue never prepares, and the
                                        // toggle used to flip playWhenReady instead of starting, so this
                                        // took up to three taps to make a sound. See the connection.
                                        playerConnection.togglePlayPause()
                                        // play/pause is slightly harder haptic
                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    }
                            ) {
                                Image(
                                    // A guest who listens in a room mutes here, in step with the room: the button's place,
                                    // size and colour stay, only what it shows and does changes (RoomListen).
                                    imageVector = when {
                                        roomMuteButton -> if (roomMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
                                        playbackState == STATE_ENDED -> Icons.Rounded.Replay
                                        isPlaying -> Icons.Rounded.Pause
                                        else -> Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (roomMuteButton) muteName(roomMuted) else playPauseName(isPlaying && playbackState != STATE_ENDED),
                                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimary),
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(controlSizes.playIcon)
                                )
                            }

                            Spacer(Modifier.width(PlayButtonGap))

                            if (seekIncrement != SeekIncrement.OFF) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ResizableIconButton(
                                        icon = Icons.Rounded.FastForward,
                                        enabled = !roomListens,
                                        modifier = Modifier
                                            .size(transportIconSize)
                                            .align(Alignment.Center)
                                            .named(seekForwardName()),
                                        color = onBackgroundColor,
                                        onClick = {
                                            //ExoPlayer seek increment can only be set in builder
                                            //playerConnection.player.seekForward()
                                            playerConnection.loadQueueIfEmpty().let { it.seekTo(it.currentPosition + seekIncrement.millisec) }
                                        }
                                    )
                                }
                            }



                            Box(modifier = Modifier.weight(1f)) {
                                ResizableIconButton(
                                    icon = Icons.Rounded.SkipNext,
                                    enabled = canSkipNext,
                                    modifier = Modifier
                                        .size(transportIconSize)
                                        .align(Alignment.Center)
                                        .named(stringResource(R.string.widget_next)),
                                    color = onBackgroundColor,
                                    onClick = {
                                        // Cold start: the restored queue is only in the queue board until
                                        // something loads it into the player, same as Previous and Play above.
                                        playerConnection.skipToNext()
                                        haptic.felt(Feel.FIRM, HapticFeedbackType.SegmentFrequentTick)
                                    }
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                // Off is the plain repeat icon, all and one stand on a lit box (his pick 3B, 15 Nov 2026).
                                RepeatButton(
                                    mode = repeatMode,
                                    modifier = Modifier
                                        .size(transportIconSize)
                                        .padding(4.dp)
                                        .align(Alignment.Center)
                                        .named(repeatName(repeatMode)),
                                    color = onBackgroundColor,
                                    // A setting of the player's: an empty one takes it too, and loading the saved queue
                                    // leaves it as it is. Shown disabled while this phone only listens in a room.
                                    enabled = !orderHeld,
                                    onClick = {
                                        if (orderHeld) return@RepeatButton sayOrderHeld(context, playerConnection)
                                        // Off, all, one, off: only the tap from off turns it on. Into one and back off is the pop.
                                        val feel = repeatFeel(repeatMode)
                                        playerConnection.toggleRepeat()
                                        haptic.felt(feel, HapticFeedbackType.SegmentFrequentTick)
                                    }
                                )
                            }
                        }
                    }
                }

                if (buttonsStyle == PlayerButtonsStyle.CONNECTED) quickActions()
                // Classic has no row under its controls. Put at the bottom, the three-dots button stands over the queue's
                // strip, in its right corner, the Output button then in the left one (menuInCorner, after the queue's
                // sheet), which moves nothing; a row of its own here lifted the controls by 60dp. Only where there is
                // no strip under the controls (a small window, the two panes, a phone on its side) does it stand alone
                // here, centred, where Connected's row stands.
                else if (menuAtBottom && queueLayout.outputRoom == 0.dp) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPadding)
                            .padding(top = ConnectedRowGap.above(compactPlayer))
                    ) { menuCircle() }
                }
            }


            if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE && !tabMode && wideScreen) {
                val vPadding = max(
                    WindowInsets.safeDrawing.getTop(LocalDensity.current),
                    WindowInsets.safeDrawing.getBottom(LocalDensity.current)
                )
                // Floor this. It is derived from safeDrawing, which collapses to zero once the
                // system bars are hidden, and with no floor the artwork expands flush to the top
                // edge and its rounded corners get clipped by the display.
                val vPaddingDp = with(LocalDensity.current) { vPadding.toDp() }.coerceAtLeast(16.dp)

                /**
                 * How much bottom room the lyrics view must leave clear of the collapsed queue
                 * sheet, same amount the controls column reserves below. The artwork does not
                 * need this (see the Row comment above), but the lyrics view's close/more row
                 * sits in the same bottom corner and was landing right under the queue's expand
                 * arrow.
                 */
                val queueClearance = (queueReserve - vPaddingDp).coerceAtLeast(0.dp)
                val verticalInsets = WindowInsets(left = 0.dp, top = vPaddingDp, right = 0.dp, bottom = vPaddingDp)
                BoxWithConstraints(
                    modifier = Modifier
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).add(verticalInsets)
                        )
                        .fillMaxSize()
                ) {
                val controlsWidth = landscapeControlsWidth(
                    available = maxWidth,
                    playButton = playButtonSize,
                    slots = if (seekIncrement != SeekIncrement.OFF) 6 else 4,
                    gutter = hPadding,
                )
                // The cover is the size the phone shows it upright and no bigger, see landscapeCoverSide.
                // The controls beside it keep their column, so nothing but the cover changes.
                val coverSide = landscapeCoverSide(LocalConfiguration.current.smallestScreenWidthDp.dp)
                Row(modifier = Modifier.fillMaxSize()) {
                    // The queue sheet's peek is reserved on the controls column alone, not on this
                    // Row. The arrow is horizontally centred on the window, well clear of the
                    // artwork's half, so making the artwork dodge it vertically only wasted height.
                    // CenterStart rather than Center: the artwork hugs the inner edge instead of
                    // floating in the middle of its half.
                    BoxWithConstraints(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .nestedScroll(state.preUpPostDownNestedScrollConnection)
                    ) {
                        Log.v(TAG, "PLR-3.2a")
                        if (!swipeToSkip) {
                            Thumbnail(
                                sliderPositionProvider = { sliderPosition },
                                modifier = Modifier
//                                .width(horizontalLazyGridItemWidth)
                                    .animateContentSize(),
                                showLyricsOnClick = true,
                                customMediaMetadata = mediaMetadata,
                                maxSide = coverSide,
                                lyricsBottomPadding = queueClearance,
                                onSignIn = leaveForSignIn,
                                onProxy = leaveForProxy,
                                onReport = reportError,
                            )
                        } else {
                            SwipeableArtwork(
                                mediaItems = mediaItems,
                                currentIndex = currentMediaIndex,
                                scrollable = state.isExpanded,
                                expanded = state.isExpanded,
                                contentPadding = PaddingValues(vertical = 16.dp),
                                onSkip = { forward -> skipFromArtwork(playerConnection, forward) },
                            ) {
                                Thumbnail(
                                    sliderPositionProvider = { sliderPosition },
                                    modifier = Modifier
                                        .width(maxWidth)
                                        .animateContentSize(),
                                    showLyricsOnClick = true,
                                    customMediaMetadata = it,
                                    maxSide = coverSide,
                                    lyricsBottomPadding = queueClearance,
                                    onSignIn = leaveForSignIn,
                                    onProxy = leaveForProxy,
                                    onReport = reportError,
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            // The same width, lyrics or not. Lyrics used to narrow this column to
                            // make their pane wider, which squeezed the glass bar and packed the
                            // transport buttons closer together, so the controls looked smaller
                            // with lyrics on. The lyrics now simply take the artwork's place.
                            .width(controlsWidth)
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                            // Only this column dodges the queue sheet's peek; the artwork does not
                            // need to, since the arrow is centred on the window and never reaches
                            // the artwork's half. The collapsed sheet covers queueReserve up from
                            // the bottom of the screen, and the Row already keeps vPaddingDp of that
                            // clear, so only the difference is taken here. Taking all of it again
                            // cost 16dp of a height that is only 384dp on a 1440p phone, and that
                            // was enough to crush the row of buttons under the controls.
                            .padding(bottom = queueClearance)
                    ) {
                        // Classic's buttons sit at the very top of the column rather than riding
                        // the centred block, so they line up with the top of the artwork.
                        // Connected's pair sits beside the title instead, see buttonsBesideTitle.
                        if (titleButtons == TitleButtonsPlace.TOP_OF_COLUMN) {
                            Row(
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = hPadding)
                            ) {
                                actionButtons()
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        mediaMetadata?.let {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.shrinkToFitHeight()
                            ) {
                                controlsContent(it)
                            }
                        }

                        Spacer(Modifier.weight(1f))
                    }
                }
                }
            } else {
                /**
                 * Two panes on a tablet: player on the left, the up-next queue on the right.
                 *
                 * A tablet in landscape is excluded from the phone's landscape layout by tabMode,
                 * so it falls through to this stacked one and the artwork, title and controls end
                 * up spread across a 2560px width with the entire right half empty. Splitting the
                 * width and putting the queue in the space it was wasting is the whole change; the
                 * player column below is untouched apart from being handed half the room.
                 *
                 * Not a Row on phones. This branch is also what portrait and small landscape use,
                 * and they have no width to spare.
                 */
                Row(modifier = Modifier.fillMaxSize()) {
                    val coverBox: @Composable (Modifier) -> Unit = { boxModifier -> BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = boxModifier
                            .nestedScroll(state.preUpPostDownNestedScrollConnection)
                    ) {
                        Log.v(TAG, "PLR-3.2b")
                        if (compactPlayer && !compactCoverFits(maxHeight)) {
                            // No room for a cover worth the name, so none rather than a sliver.
                        } else if (!swipeToSkip) {
                            Thumbnail(
                                // A tablet's column can leave the lyrics in the cover's place under 200dp (960x600 dp,
                                // Connected): there too their fades take a quarter of the height and not 64dp at each
                                // end, which met in the middle and left one line in sight (lyricsFadeLength).
                                smallWindow = compactPlayer || tabletTwoPane,
                                modifier = Modifier
//                                .width(horizontalLazyGridItemWidth)
                                    .animateContentSize(),
                                sliderPositionProvider = { sliderPosition },
                                showLyricsOnClick = true,
                                customMediaMetadata = mediaMetadata,
                                onSignIn = leaveForSignIn,
                                onProxy = leaveForProxy,
                                onReport = reportError,
                            )
                        } else {
                            SwipeableArtwork(
                                mediaItems = mediaItems,
                                currentIndex = currentMediaIndex,
                                scrollable = state.isExpanded,
                                expanded = state.isExpanded,
                                // A tablet's column keeps its own room around the cover (tabletColumn).
                                modifier = Modifier.padding(vertical = if (tabletTwoPane) 0.dp else queueLayout.artworkPadding),
                                onSkip = { forward -> skipFromArtwork(playerConnection, forward) },
                            ) {
                                Thumbnail(
                                    smallWindow = compactPlayer || tabletTwoPane,
                                    modifier = Modifier
                                        .width(maxWidth)
                                        .animateContentSize(),
                                    sliderPositionProvider = { sliderPosition },
                                    showLyricsOnClick = true,
                                    customMediaMetadata = it,
                                    onSignIn = leaveForSignIn,
                                    onProxy = leaveForProxy,
                                    onReport = reportError,
                                )
                            }
                        }

                    } }
                    if (tabletTwoPane) {
                        /**
                         * A tablet's player: one column, as the leading apps lay it out on a tablet on its side (YouTube
                         * Music, Apple Music, Spotify). The cover as big as the height allows, and under it the title's
                         * line, the seek bar, the controls and the queue's arrow, all exactly as wide as the cover, the
                         * whole column in the middle of its half with the same room above and below (tabletColumn).
                         * Spread over the half instead, the title and the seek bar ran past the cover's edges, and a cover
                         * given room above and below for its gaps stood in the middle of them, small and floating.
                         */
                        // The controls' height under the cover, as last laid out: the cover is sized from it.
                        var controlsHeight by remember(buttonsStyle) {
                            mutableStateOf(tabletControlsEstimate(connected = buttonsStyle == PlayerButtonsStyle.CONNECTED, sizes = controlSizes))
                        }
                        val density = LocalDensity.current
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                                // Under the same edge as the queue's pane beside it (safe drawing: a notch as well as the
                                // status bar), so the two halves start on one line. The cover's own padding for the status
                                // bar adds nothing more.
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                        ) {
                            val column = tabletColumn(
                                paneWidth = maxWidth,
                                paneHeight = maxHeight,
                                // Under the cover: the gap and the controls. The queue's arrow stands under the queue's pane.
                                under = TabletCoverGap + controlsHeight,
                                controlsMin = transportMinWidth(playButtonSize, slots = if (seekIncrement != SeekIncrement.OFF) 6 else 4),
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                // A pane too short for the column (the tablet layout put on a phone on its side) shrinks it as
                                // a block rather than cutting off the controls at its foot.
                                modifier = Modifier
                                    .width(column.width)
                                    .shrinkToFitHeight()
                            ) {
                                // The column's width and the cover's height: the cover is a square in its middle, and the
                                // lyrics that take its place have the column's width, the title's line and the seek bar's.
                                if (column.cover >= CompactCoverMinHeight) coverBox(Modifier.size(width = column.width, height = column.cover))
                                Spacer(Modifier.height(TabletCoverGap))
                                val controlsFor = mediaMetadata
                                if (controlsFor != null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onSizeChanged { controlsHeight = with(density) { it.height.toDp() } }
                                    ) {
                                        // Connected's buttons a tenth smaller, as the transport is (playerControlSizes): the
                                        // cover is the big thing on a tablet (his pick of 19 Dec 2026, B of two pictures).
                                        CompositionLocalProvider(LocalPlayerSegmentScale provides TabletSegmentScale) {
                                            controlsContent(controlsFor)
                                        }
                                    }
                                }
                            }
                        }
                    } else Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                            // Less the half of the queue's strip that its arrow gave up: the controls stand in it.
                            .padding(bottom = queueReserve - queueLayout.outputRoom)
                    ) {
                    if (classicBesideCover) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = hPadding)
                        ) {
                            if (classicSideColumnsFit(maxHeight)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    classicSideColumn(true)
                                    coverBox(Modifier.weight(1f).fillMaxHeight())
                                    classicSideColumn(false)
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    DisposableEffect(Unit) {
                                        castOffScreen = true
                                        onDispose { castOffScreen = false }
                                    }
                                    queueCircle()
                                    timerCircle()
                                    likeCircle()
                                    if (menuAtTop) menuCircle()
                                }
                            }
                        }
                    } else {
                        coverBox(Modifier.weight(1f))
                    }

                    // Shrunk as a block when the window is too short for them, as the landscape
                    // column already was. A pop-up window was short enough for the Column to hand
                    // the whole shortfall to whatever came last: the lyrics, timer and menu row
                    // came out a few pixels tall, or, a few dp shorter, the play button squashed
                    // into a pill and that row gone. The cover above had already given up all its
                    // height by then, so the top of the block also keeps clear of the status bar,
                    // which the cover had been covering for.
                    val controlsFor = mediaMetadata
                    if (controlsFor != null) {
                        val statusBar = WindowInsets.systemBars.getTop(LocalDensity.current)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.shrinkToFitHeight(keepClearAtTop = statusBar)
                        ) {
                            controlsContent(controlsFor)
                            // A small player keeps this gap in queueReserve instead, outside the
                            // block, so the queue's grab strip over it never covers a control
                            // when the block has to shrink.
                            if (!compactPlayer) Spacer(Modifier.height(24.dp))
                        }
                        // Nothing under them upright: the controls stand in the half of the queue's strip that its
                        // arrow gave up, 48dp lower than 0.12 had them (his pick of 27 Nov 2026 from pictures of both,
                        // as on the 0.13 line before 25 Nov), whether the Output button is on or off. The pill, and
                        // Classic's three-dots button put at the bottom, are laid over the strip's corners instead
                        // (menuInCorner, after the queue's sheet), so switching either moves nothing.
                    } else {
                        Spacer(Modifier.height(24.dp))
                    }
                }

                    // The right pane. Same list the queue sheet shows, so there is one queue
                    // implementation rather than two that drift apart.
                    if (tabletTwoPane) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)
                                )
                        ) {
                            // The queue's arrow under the queue's own pane, where it opens what it belongs to, and not under
                            // the player's column, whose cover has that height instead (his pick of 19 Dec 2026): the list
                            // ends above it. The queue's sheet has no strip of its own on a tablet (queueSheetState).
                            val queueArrow = queueLayout.showHandle
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .then(if (queueArrow) Modifier
                                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                        .padding(bottom = TabletQueueArrowRoom)
                                    else Modifier)
                            ) {
                                QueueContent(
                                    playerState = state,
                                    onTerminate = {
                                        state.dismiss()
                                        playerConnection.service.queueBoard.detachedHead = false
                                    },
                                    navController = navController,
                                    // Up next only. Choosing a different saved queue stays in the
                                    // slide-up sheet, where the rest of queue management lives.
                                    songsOnly = true
                                )
                            }
                            if (queueArrow) IconButton(
                                onClick = {
                                    queueSheetState.expandSoft()
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandLess,
                                    tint = onBackgroundColor,
                                    contentDescription = stringResource(R.string.queue),
                                )
                            }
                        }
                    }
                }
            }

        }
        // Closed to the keys while the queue is open over it (queueCovers). Focus goes into the
        // queue as it opens and back to play and pause as it closes, since what had it is gone each
        // time and Compose would look for a new start in the closed part first.
        //
        // Into the queue only once the player is open as well. A queue left open in a closed player
        // (Back from the queue closing the player) is composed, unseen, whenever the player is not
        // at rest as the mini player: on its way there, or swiped away. It would take the keys'
        // focus from the screen under it. It goes in as the player opens on it.
        val queueFocus = remember { FocusRequester() }
        var queueWasOpen by remember { mutableStateOf(false) }
        LaunchedEffect(queueSheetState.isExpanded, queueSheetState.isCollapsed, state.isExpanded) {
            val keys = inputModeManager.inputMode == InputMode.Keyboard
            if (queueSheetState.isExpanded) {
                queueWasOpen = true
                if (keys && state.isExpanded) runCatching { queueFocus.requestFocus() }
            } else if (queueSheetState.isCollapsed && queueWasOpen) {
                queueWasOpen = false
                if (keys && state.isExpanded) runCatching { playPauseFocus.requestFocus() }
            }
        }
        Box(Modifier.fillMaxSize().blockFocusWhen(queueCovers)) {
            CompositionLocalProvider(LocalQueueSheet provides queueSheetState) { lol() }
        }

        QueueSheet(
            modifier = Modifier.focusRequester(queueFocus),
            state = queueSheetState,
            playerBottomSheetState = state,
            onTerminate = {
                state.dismiss()
                playerConnection.service.queueBoard.detachedHead = false
            },
            onBackgroundColor = onBackgroundColor,
            navController = navController,
            showHandle = queueLayout.showHandle && !tabletTwoPane,
            compact = queueLayout.compactSheet,
            backdrop = if (liquidGlass && Unreleased.GLASS_QUEUE) playerBackdrop else null,
            glassIntensity = glassIntensity,
            backClosesPlayer = queueBack(queueBackClosesPlayer, compact = queueLayout.compactSheet, tabletPane = tabletTwoPane) == QueueBack.CLOSE_PLAYER,
        )

        // Upright, the controls stand in the half of the queue's strip that its arrow gave up (his pick of 27 Nov 2026),
        // so nothing has a row under them: where the music is coming out, with the Output button on, and Classic's
        // three-dots button put at the bottom are laid over the strip's bottom corners instead, as the pill is on a
        // phone on its side, and never reach the arrow in its middle: a long name is cut short. Switching either moves
        // none of the controls, and the pill never moves the three-dots button. Drawn after the queue's sheet, whose
        // collapsed strip would take their taps, and gone once the queue is most of the way up.
        val menuInCorner = buttonsStyle == PlayerButtonsStyle.CLASSIC && menuAtBottom
        if ((outputPill || menuInCorner) && queueLayout.outputRoom > 0.dp && !tabletTwoPane && mediaMetadata != null && !queueCovers) {
            // The pill has the bottom right corner, or the bottom left one, mirrored, where Classic's three-dots button
            // stands in the right (27 Nov 2026; Spotify keeps its device picker at the bottom left): beside the button
            // it had too little of the half for "This phone", cut to "This p..." on a 448dp screen.
            if (outputPill) OutputButton(
                tint = onBackgroundColor,
                wide = false,
                backdrop = if (liquidGlass && !glassPlain) playerBackdrop else null,
                glassIntensity = glassIntensity,
                modifier = Modifier
                    .align(if (menuInCorner) Alignment.BottomStart else Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + if (menuInCorner) WindowInsetsSides.Start else WindowInsetsSides.End))
                    .padding(start = if (menuInCorner) 24.dp else 0.dp, end = if (menuInCorner) 0.dp else 24.dp, bottom = 10.dp)
                    .widthIn(max = windowWidth() / 2 - 24.dp - 32.dp)
            )
            // In a slot as tall as the pill, so that the two are level and the pill moves it by nothing: in one row with
            // the pill, which centred them, it rose 4dp each time the pill came on. PlayerCircleButton sits 5dp low, for
            // the title's row it was made for: centred in its slot here.
            if (menuInCorner) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))
                    .padding(end = 24.dp, bottom = 10.dp)
                    .height(OutputPillHeight)
            ) {
                Box(Modifier.offset(y = (-5).dp)) {
                    PlayerCircleButton(
                        painter = rememberVectorPainter(Icons.Rounded.MoreVert),
                        contentDescription = stringResource(R.string.options),
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                        onClick = showPlayerMenu,
                    )
                }
            }
        }

        // Where the music is coming out, on a phone on its side, where there is no row for it
        // under the controls: laid over the bottom right corner, under the play row with Classic
        // buttons and under the row of buttons with Connected ones, so that nothing moves for it
        // in a window with no height to give. A pill there even while casting: a bar would cover
        // the controls.
        //
        // Drawn after the queue's sheet. Its collapsed strip lies across the bottom of the window,
        // and under it the pill was seen and could not be pressed: the tap opened the queue. Gone
        // once the queue is most of the way up. Not on a small upright window, where that corner
        // is the play row's. Only with the Output button on: the cast button is one of the player's
        // buttons, in a narrow window on its side too (above the title there).
        if (outputPill && isLandscape && queueLayout.outputRoom == 0.dp && !tabletTwoPane && mediaMetadata != null && !queueCovers) {
            OutputButton(
                tint = onBackgroundColor,
                wide = false,
                backdrop = if (liquidGlass && !glassPlain) playerBackdrop else null,
                glassIntensity = glassIntensity,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))
                    .padding(end = 24.dp, bottom = 10.dp)
            )
        }
        // The cast sheet, one for the whole player, whichever button opened it.
        CastPickerHost()
    }
}

/** The room a 48dp icon button leaves around its 24dp icon, to line the icon itself up with what is beside it. */
private val IconButtonInset = 12.dp

/** Under a tablet's queue pane, the queue's arrow: its 48dp button, the list ending above it. */
private val TabletQueueArrowRoom = 48.dp

/** The room in a tablet's player column at its sides: from the pane's edges to the column at the least. */
internal val TabletColumnGap = 24.dp

/** The least room above a tablet's player column and under it: the cover has every dp more (19 Dec 2026). */
internal val TabletColumnRoom = 16.dp

/** Between a tablet's cover and the title's line under it. */
internal val TabletCoverGap = 20.dp

/** Connected's buttons on a tablet, against a phone's: a tenth smaller, as the transport is (playerControlSizes). */
internal const val TabletSegmentScale = 0.9f

/** A tablet's player column ([tabletColumn]): how wide it is, its cover's side, and the room above it and below it. */
internal data class TabletColumn(val width: Dp, val cover: Dp, val room: Dp)

/**
 * The player in a tablet's half as one column ([paneWidth] by [paneHeight]): the cover as big as the height allows once
 * [under] (everything below the cover's bottom edge: the gap, the title's line, the seek bar and the controls) has its
 * room, never nearer than [TabletColumnRoom] to the top or the bottom nor [TabletColumnGap] to a side, and the column
 * exactly as wide as the cover, so the title's line, the seek bar and the controls share its edges. Where the cover would
 * be narrower than the controls need ([controlsMin], [transportMinWidth]) the column has that width and the cover stands
 * in its middle. The room left over is the same above the column as below it.
 */
internal fun tabletColumn(paneWidth: Dp, paneHeight: Dp, under: Dp, controlsMin: Dp): TabletColumn {
    val widest = (paneWidth - TabletColumnGap * 2).coerceAtLeast(0.dp)
    val cover = minOf(paneHeight - TabletColumnRoom * 2 - under, widest).coerceAtLeast(0.dp)
    val width = maxOf(cover, minOf(controlsMin, widest))
    return TabletColumn(width = width, cover = cover, room = ((paneHeight - cover - under) / 2).coerceAtLeast(0.dp))
}

/**
 * The narrowest the transport controls are laid out: their [slots] at [LandscapeTransportSlot] each, the slot they get
 * on a phone at the least, and the play button with its gaps between them.
 */
internal fun transportMinWidth(playButton: Dp, slots: Int): Dp = LandscapeTransportSlot * slots + playButton + PlayButtonGap * 2

/**
 * The height of a tablet's controls under the cover before they are first laid out: the title's line, the seek bar and its
 * times, the gap and the transport controls, and Connected's row under them, its buttons a tenth smaller there
 * ([TabletSegmentScale]). Measured once laid out, so a larger font only corrects it a frame later.
 */
internal fun tabletControlsEstimate(connected: Boolean, sizes: PlayerControlSizes): Dp =
    52.dp + 48.dp + 16.dp + sizes.gapAboveTransport + sizes.playButton +
        if (connected) ConnectedRowGap.above(compact = false, tablet = true) + PlayerSegmentHeight * TabletSegmentScale else 0.dp

/** The side gutter of a small player, Material's margin for a compact window. */
private val CompactPlayerGutter = 16.dp

/** The space either side of the play button, between it and its neighbours' slots. */
private val PlayButtonGap = 8.dp

/**
 * The width the landscape player gives each transport button's slot wherever the screen has room
 * for it: the 42dp icon and 7dp either side, so neighbours never touch and the outer buttons stay
 * clear of the glass bar's rounded ends.
 */
private val LandscapeTransportSlot = 56.dp

/**
 * How wide the landscape player's controls column is, out of the [available] width it shares with
 * the artwork.
 *
 * Half, or more where half cannot give each of the transport bar's [slots] buttons a full
 * [LandscapeTransportSlot] beside the play button. Half is not always enough: a phone that only
 * just counts as wide gives the bar under 300dp, and the buttons then crowd together until the
 * outer ones run into the bar's rounded ends. Never more than 62%, though, and that limit wins, so
 * the artwork, or the lyrics in its place, always keeps a proper share of the screen.
 *
 * With the usual four buttons that keeps every icon at full size on the narrowest two-pane row,
 * about 520dp, and gives full slots from 600dp. With the seek buttons on, six buttons get full
 * slots only from about 780dp, which a 1440p phone has, and below about 645dp their icons shrink
 * to fit. That is still never less than the even split gave them, and letting the buttons win
 * there would leave the lyrics a quarter of the width or less.
 *
 * Lyrics play no part in it, so the controls are the same with them on or off.
 */
internal fun landscapeControlsWidth(available: Dp, playButton: Dp, slots: Int, gutter: Dp): Dp {
    val needed = LandscapeTransportSlot * slots + playButton + PlayButtonGap * 2 + gutter * 2
    return (available / 2).coerceAtLeast(needed).coerceAtMost(available * 0.62f)
}

/** The Gradient's colours for a cover that cannot be read, the same greys extractGradientColors falls back to. */
private val NO_COVER_GRADIENT = listOf(Color(0xFF595959), Color(0xFF0D0D0D))

/**
 * The side of the cover on a phone on its side: the cover the same phone shows upright, which is
 * the screen's short side less the player's gutter on either side.
 *
 * On its side the cover took all the height the window had, all but 16dp above and below, where
 * upright it has 32dp of margin all round, and beside the controls it looked huge (15 Nov 2026).
 * It is held to this, and to the room it is given if that is less. Where the strip of covers that
 * swipes to skip is on, it already came out at this size, by the 16dp that strip adds above and
 * below, and it still does.
 */
internal fun landscapeCoverSide(shortSide: Dp, gutter: Dp = PlayerHorizontalPadding): Dp =
    (shortSide - gutter * 2).coerceAtLeast(0.dp)

/** Where the buttons by the title stand, Classic's circles or Connected's pair: see [titleButtonsPlace]. */
internal enum class TitleButtonsPlace {
    /** On the title's line, after it. */
    BESIDE_TITLE,

    /** In a row of their own above the title. */
    ABOVE_TITLE,

    /** At the top of the controls' column, level with the top of the cover. */
    TOP_OF_COLUMN,

    /** In two columns, one on each side of the cover. */
    BESIDE_COVER,
}

/**
 * Where the player puts the buttons by the title in each of its layouts. There is always a place:
 * they hold like, the pins and, by default in Classic, the three-dots button, which nothing else on
 * the player has.
 *
 * Upright, beside the title. A tablet on its side ([tablet], the tablet layout) the same, its left
 * pane being the upright player's column: until 3 Dec 2026 it had them nowhere, unless Classic's
 * queue circle needed them. A phone on its side wide enough for two panes ([wide]) has Connected's
 * pair beside the title and Classic's circles at the top of the controls' column, and one too
 * narrow for them a row above the title. A small window ([small], only ever upright) puts Classic's
 * circles on each side of the cover.
 */
internal fun titleButtonsPlace(landscape: Boolean, tablet: Boolean, wide: Boolean, small: Boolean, style: PlayerButtonsStyle): TitleButtonsPlace = when {
    small && style == PlayerButtonsStyle.CLASSIC -> TitleButtonsPlace.BESIDE_COVER
    !landscape || tablet -> TitleButtonsPlace.BESIDE_TITLE
    !wide -> TitleButtonsPlace.ABOVE_TITLE
    style == PlayerButtonsStyle.CONNECTED -> TitleButtonsPlace.BESIDE_TITLE
    else -> TitleButtonsPlace.TOP_OF_COLUMN
}

/**
 * Whether some queue list is genuinely on screen right now, i.e. whether the adaptive queue must
 * hold what it has shown rather than replan it out from under somebody looking at it.
 *
 * True while the queue sheet is up ([queueSheetUp]), or while the tablet's permanent queue pane is
 * showing (it has no sheet to expand), but never while the player itself is collapsed or dismissed:
 * the queue sheet's own state does not reset when the player sheet collapses under it, so without
 * this the flag could get stuck true after the player closes.
 *
 * Nor while the app is off the screen ([onScreen]: the activity at least started). Nothing about
 * the sheet changes when the phone is locked over it, so the flag stayed true until the activity
 * went, and no pass ran however many songs played with the screen off.
 */
internal fun computeQueueSheetOpen(
    queueSheetUp: Boolean,
    tabletTwoPane: Boolean,
    playerCollapsed: Boolean,
    playerDismissed: Boolean,
    onScreen: Boolean = true,
): Boolean = (queueSheetUp || tabletTwoPane) && !playerCollapsed && !playerDismissed && onScreen

/**
 * Whether the queue's sheet is anywhere above its rest, from its [progress] (BottomSheetState: 0 at
 * rest, 1 all the way up): on its way up, open, held part way by a finger or a back gesture, or on
 * its way down. Its songs are in sight and under a finger from the moment it rises. Counted as on
 * screen only once all the way up, which the sheet reaches at the very end of its spring, a pass
 * that landed while it rose or was held changed the songs the person was touching: an automatic
 * pick tapped as the sheet came up went, and another song took its row (his bug of 12 Dec 2026).
 */
internal fun queueSheetUp(progress: Float): Boolean = progress > 0f

/**
 * Whether the queue hides all of what the player draws behind itself, so that a background which
 * moves can stand still for as long: the player fully open and the queue's sheet fully open over
 * it. The sheet is one flat colour from edge to edge and lets nothing through. Its bar, when
 * that is a pane of glass, looks through the queue's own list and not through the player
 * (QueueContent's listBackdrop).
 *
 * Fully open and nothing less, on both counts: a sheet on its way up or down is see-through
 * for part of the way, and the background shows.
 */
internal fun queueHidesBackground(playerExpanded: Boolean, queueSheetExpanded: Boolean): Boolean =
    playerExpanded && queueSheetExpanded

/**
 * A title or artist too long for its place scrolls once to show the rest of itself, and only while the player is in
 * sight ([runs]). Under the queue, or with the player folded into the mini player, that one scroll of a long title
 * redrew the whole window at 90 frames a second for up to 26 s with nobody to see it (Pixel 5, 3 Dec 2026). Back in
 * sight, it scrolls once again after [delayMillis].
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.scrollOnceInSight(runs: Boolean, delayMillis: Int): Modifier =
    if (runs) basicMarquee(iterations = 1, initialDelayMillis = delayMillis) else this

/**
 * Lays the content out at its natural height, and when that is more than there is room for,
 * shrinks all of it evenly to fit rather than letting the last rows be squashed.
 *
 * The landscape controls are a column of fixed heights, and a Column hands out height in order,
 * so whatever comes last took the whole shortfall: on a 1440p phone at a larger screen zoom,
 * about 340dp tall, the buttons under the controls came out less than half their height. Scaled
 * as a block they lose a few percent each instead, and where everything fits nothing is touched.
 *
 * [keepClearAtTop] is height in px, the status bar's, that a block which has to shrink stays under.
 */
private fun Modifier.shrinkToFitHeight(keepClearAtTop: Int = 0): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    val room = constraints.maxHeight - keepClearAtTop
    if (!constraints.hasBoundedHeight || placeable.height <= room) {
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val scale = room.coerceAtLeast(1).toFloat() / placeable.height
        layout(placeable.width, constraints.maxHeight) {
            placeable.placeWithLayer(0, keepClearAtTop) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
        }
    }
}

// Wide enough apart to read as separate buttons that belong together, not one slab with a seam.
private val ConnectedButtonGap = 6.dp

/** Between the room's own circle and the buttons by the title: twice the pair's own gap, so it reads as apart. */
private val RoomCircleGap = 12.dp
private val QuickActionWidth = 56.dp

/** Material 3 Expressive connected buttons: fully round on the group's outer ends, 8dp between. */
private fun connectedShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val round = CornerSize(50)
    val inner = CornerSize(8.dp)
    return RoundedCornerShape(
        topStart = if (first) round else inner,
        bottomStart = if (first) round else inner,
        topEnd = if (last) round else inner,
        bottomEnd = if (last) round else inner,
    )
}

/**
 * A row of buttons centred in its width as a whole, placed exactly as a Row centred and spaced [gap]
 * apart would place them, so it has as much space before its first button as after its last.
 *
 * The queue button, when it is on, is the first of them like any other: leaving it out of the
 * centring put the others in the middle and the whole row to the left of it (#142). A row wider
 * than its space reaches into the [gutter] beside it, evenly on both sides and no nearer than
 * [QuickRowEdgeMargin] to the edge of the screen, and past that its icon-only buttons give up a
 * little width each, down to what an icon needs, see [fitQuickActionWidths]. Nothing is shifted to
 * one side.
 */
@Composable
private fun CentredRow(
    gap: Dp,
    gutter: Dp,
    modifier: Modifier = Modifier,
    /**
     * Whether the first button hangs off the start of the others, which are centred as they are
     * without it (quickRowPositionsHanging): a listening room's, so that the others never move as a
     * room starts and ends. It takes no width from them, and hangs at an icon's width where its own
     * reaches too far (quickRowWidths). In a row with no room even for that, it is centred with
     * them after all.
     */
    hangingFirst: Boolean = false,
    buttons: @Composable () -> Unit,
) {
    Layout(content = buttons, modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        // Each button is measured once, at the width it is drawn at. Measuring one twice in a pass
        // closes the app, and that is what a row too wide for its room did, in the landscape player
        // or a window shared with another app: the buttons that give way were measured again (#157,
        // #158, #162). The width a button takes of itself is its intrinsic width, which may be asked
        // any number of times, and no wider than the row.
        val natural = IntArray(measurables.size) { measurables[it].maxIntrinsicWidth(loose.maxHeight).coerceAtMost(loose.maxWidth) }
        val gapPx = gap.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth
        else natural.sum() + gapPx * (natural.size - 1).coerceAtLeast(0)

        // Only a row too wide for its room gives other widths, and only to the buttons that give way. A
        // hung first button takes nothing from the others, and hangs at an icon's width where its own
        // reaches too far: see quickRowWidths.
        val fitted = quickRowWidths(natural, gap, width, gutter, hangingFirst)
        val widths = fitted.widths
        val placeables = measurables.mapIndexed { i, measurable ->
            measurable.measure(if (widths[i] == natural[i]) loose else loose.copy(minWidth = widths[i], maxWidth = widths[i]))
        }
        val placed = IntArray(placeables.size) { placeables[it].width }
        val positions = (if (fitted.hung) quickRowPositionsHanging(placed, gap, width, gutter, layoutDirection) else null)
            ?: quickRowPositions(placed, gap, width, layoutDirection)
        val height = constraints.constrainHeight(placeables.maxOfOrNull { it.height } ?: 0)

        layout(width, height) {
            placeables.forEachIndexed { index, placeable -> placeable.place(positions[index], 0) }
        }
    }
}

/**
 * Fades out the end of a line that is too long for its space, and leaves a line that fits alone.
 *
 * The title and artists scroll as a marquee, which clips them hard at the edge of their space. With
 * buttons beside the title that edge is only a few dp from the first button, so a long title
 * stopped mid-letter right against it and looked as if it carried on underneath. Fading its last
 * stretch shows the line ending short of the buttons instead.
 */
private fun Modifier.fadeWhenClipped(length: Dp = 24.dp): Modifier = this then FadeWhenClippedElement(length)

private data class FadeWhenClippedElement(val length: Dp) : ModifierNodeElement<FadeWhenClippedNode>() {
    override fun create() = FadeWhenClippedNode(length)

    override fun update(node: FadeWhenClippedNode) {
        node.length = length
        node.invalidateDraw()
    }
}

private class FadeWhenClippedNode(var length: Dp) : Modifier.Node(), LayoutModifierNode, DrawModifierNode {
    private var clipped = false

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        // A marquee gives the whole width of its text as its widest size while laying itself out
        // no wider than it is allowed, so the two differ exactly when the line is cut short. A row
        // of them adds theirs up, which covers the artists as well as the title.
        val clippedNow = measurable.maxIntrinsicWidth(placeable.height) > placeable.width
        if (clippedNow != clipped) {
            clipped = clippedNow
            invalidateDraw()
        }
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun ContentDrawScope.draw() {
        if (!clipped || size.width <= 0f) {
            drawContent()
            return
        }
        val fade = length.toPx().coerceAtMost(size.width)
        val mask = if (layoutDirection == LayoutDirection.Ltr) {
            Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width)
        } else {
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade)
        }
        // The mask has to act on this line alone, so the line is drawn into a layer of its own
        // and the mask keeps only as much of it as the gradient allows.
        drawContext.canvas.saveLayer(size.toRect(), Paint())
        drawContent()
        drawRect(brush = mask, blendMode = BlendMode.DstIn)
        drawContext.canvas.restore()
    }
}

/**
 * The seek bar and the two times under it, as the player has always drawn them: laid straight
 * into the column they stand in, so nothing about them moves or changes size.
 *
 * Here because they are what changes twice a second while a song plays. [position] and
 * [sliderPosition] are read here and nowhere above, so that each tick composes this alone, and
 * not the whole sheet round it as it did when the player read the position itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(
    position: () -> Long,
    duration: Long,
    sliderPosition: () -> Long?,
    onSlide: (Long) -> Unit,
    onSlideDone: () -> Unit,
    onSlideCancel: () -> Unit,
    onKey: (KeyEvent) -> Boolean,
    gutter: Dp,
    color: Color,
    /** The room under the times, down to the buttons: part of the strip a drag is taken on. */
    below: Dp,
    /** The listening room this phone is in: a guest's bar may be held (RoomOnBar.kt). */
    room: TogetherSession? = null,
) {
    val shown = sliderPosition() ?: position()
    val whole = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat())
    // A guest whose host lets only the person in control move in the song (RoomSettings): the bar keeps its place, size
    // and look, moves nothing, and a touch says why once the finger lifts. Ti-Die, #testers 22 Nov 2026: "itd be cool
    // either to have the timeline be disabled or have a playhead showing the group's time area"; his pick: locked.
    val held by rememberSeekHeld(room)
    val context = LocalContext.current
    val roomNow by rememberUpdatedState(room)
    val sayHeld = { roomNow?.let { Toaster.show(context, seekHeldLine(context, it.status.value)) } }
    val seekInteraction = remember { MutableInteractionSource() }
    // The bar's own height, under which a drag must go across to be the bar's.
    var barBottom by remember { mutableIntStateOf(0) }
    // Ticking on by itself, the bar is drawn on from where it was last laid out (SeekTicks): laid out anew twice a second, its
    // thumb had the screen at its fastest each time. Pressed or moved it is laid out at each step, as it is everywhere else.
    var barWide by remember { mutableIntStateOf(0) }
    val pressed by seekInteraction.collectIsPressedAsState()
    val dragged by seekInteraction.collectIsDraggedAsState()
    val ticks = remember(duration) { SeekTicks() }
    val drawnOn = ScreenRate.asks(LocalBatteryMode.current)
    val laid = if (drawnOn) ticks.laid(shown, moved = sliderPosition() != null || pressed || dragged) else shown
    val drawn = remember(duration) { SliderState(value = shown.toFloat(), valueRange = whole) }
    drawn.value = shown.toFloat()
    // The bar, its times and the room under them take a drag (SeekDrag.kt): the bar alone was 48 dp
    // to catch. Half the bar thumb's 4 dp width, inside the side padding, is where the track starts.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ticksSlowly()
            .seekDrag(
                duration,
                trackInset = gutter + 2.dp,
                rtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
                barBottom = { barBottom.toFloat() },
                onSlide = { if (!held) onSlide(it) },
                onSlideDone = { if (held) sayHeld() else onSlideDone() },
                onSlideCancel = { if (!held) onSlideCancel() },
            )
    ) {
    Slider(
        value = laid.toFloat(),
        valueRange = whole,
        onValueChange = { if (!held) onSlide(it.toLong()) },
        onValueChangeFinished = { if (held) sayHeld() else onSlideDone() },
        // Material 3 Expressive: a bar thumb standing clear of a thick track, with the
        // stop dot at the end, the same slider the backup settings already use.
        interactionSource = seekInteraction,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = seekInteraction,
                modifier = if (drawnOn) Modifier.graphicsLayer {
                    translationX = SeekTicks.shift(laid, drawn.value.toLong(), duration, track = barWide - 4.dp.roundToPx())
                } else Modifier,
                thumbSize = DpSize(4.dp, 36.dp),
            )
        },
        track = { sliderState ->
            // Drawn on, the line has a state of its own, which knows no thumb: half the thumb's width is in the gap then.
            val drawnHere = drawnOn && laid != shown
            SliderDefaults.Track(
                sliderState = if (drawnHere) drawn else sliderState,
                modifier = Modifier.height(14.dp),
                thumbTrackGapSize = if (drawnHere) 7.dp else 5.dp,
                trackInsideCornerSize = 4.dp,
            )
        },
        modifier = Modifier
            .padding(horizontal = gutter)
            // Shown disabled while this phone only listens in a room (RoomListen, 26 Nov 2026): same place and size.
            .alpha(if (held) HELD_BAR_ALPHA else 1f)
            // Where the song is, for TalkBack: the slider itself only knows where it was laid out.
            .then(if (drawnOn) Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat().coerceIn(whole), whole) } else Modifier)
            .onSizeChanged { barBottom = it.height }
            .onSizeChanged { barWide = it.width }
            .onPreviewKeyEvent { event ->
                // Held, left and right move nothing and say why; up and down still move on.
                if (held && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)) {
                    if (event.type == KeyEventType.KeyDown) sayHeld()
                    true
                } else onKey(event)
            }
    )

    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter + 4.dp)
    ) {
        Text(
            text = makeTimeString(shown),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        // Nothing between the two: the row sets them apart. A spacer there moved whenever the time got wider.
        Text(
            text = if (duration != C.TIME_UNSET) makeTimeString(duration) else "",
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    Spacer(Modifier.height(below))
    }
}

/**
 * Whether the player lays itself out for a tablet on its side, as Context.tabMode says: read from
 * the setting as it changes and from the configuration the screen is composed with. The player
 * used to ask the setting each time it was composed, which it no longer is twice a second, and a
 * change of the setting would then have waited for something else to compose it.
 */
@Composable
internal fun rememberTabMode(): Boolean {
    val configuration = LocalConfiguration.current
    val forced by rememberNullablePreference(TabletUiKey)
    return tabMode(configuration.smallestScreenWidthDp, configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, forced)
}

/** The classic player button: a 36dp circle, sitting a little low to line up with the title. */
/**
 * Share's glyph is centred by its box, but two of its three dots are on the right, so in a round
 * button it looks pushed right: on the S25U on 27 Oct 2026 its ink sat 1.6 dp right of the middle.
 */
private val SHARE_NUDGE = (-1).dp

/**
 * A button that turns something on and off, as lyrics: TalkBack says it as a switch, with Android's own
 * "On" or "Off", where the picture says it only by its colour. It said "Toggle lyrics" the same either way.
 * Nothing for [on] null, a button that only does something.
 */
private fun Modifier.onOffState(on: Boolean?): Modifier =
    if (on == null) this else semantics {
        role = Role.Switch
        toggleableState = ToggleableState(on)
    }

/** How a button that can do nothing for the song draws its icon: Material's disabled content, as PinGreyed fades a pin. */
private const val DISABLED_ICON_ALPHA = 0.38f

@Composable
private fun PlayerCircleButton(
    painter: Painter,
    contentDescription: String?,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    nudge: Dp = 0.dp,
    /** For a button that turns something on and off, whether it is on ([onOffState]); null for one that only acts. */
    on: Boolean? = null,
    /** What a tap feels like under the Vibration setting's Strong (Haptics): a like's own, else as [buttonFeel] says of [on]. */
    tap: Feel = buttonFeel(turnsOff = on),
    /** On the circle itself: the tour's mark, for the cast button (Tour.PLAYER_CAST). */
    modifier: Modifier = Modifier,
    /** Greyed in its place at its size, as a greyed pin is, its tap left to say why: the heart on a podcast episode. */
    greyed: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    // A long press says the button's own name (LongPressLabel), nothing shown otherwise. The label's box
    // takes the place of the circle, offset as it was.
    OptionalLongPressLabel(contentDescription, Modifier.offset(y = 5.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(container)
                .clickable {
                    haptic.tapTick(tap)
                    onClick()
                }
                .onOffState(on)
        ) {
            Icon(
                painter = painter,
                contentDescription = contentDescription,
                tint = if (greyed) content.copy(alpha = DISABLED_ICON_ALPHA) else content,
                modifier = Modifier.offset(x = nudge).size(24.dp)
            )
        }
    }
}

/** A segment of Connected's groups: its height, a round one's side. */
internal val PlayerSegmentHeight = 40.dp

/** How much smaller Connected's segments are drawn here: 1 on a phone, [TabletSegmentScale] in a tablet's column. */
internal val LocalPlayerSegmentScale = compositionLocalOf { 1f }

/** One segment of a connected group: an icon, and a short label beside it when there is one. */
@Composable
private fun PlayerActionSegment(
    painter: Painter,
    contentDescription: String?,
    shape: Shape,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    width: Dp = 44.dp,
    label: String? = null,
    backdrop: LayerBackdrop? = null,
    glassIntensity: Float = 1f,
    /** Whether [container] is a real fill (on, or a primary action) rather than the idle wash. */
    filled: Boolean = true,
    /** Moves the icon sideways, for a glyph whose weight is off its middle ([SHARE_NUDGE]). */
    nudge: Dp = 0.dp,
    /** For a button that turns something on and off, whether it is on ([onOffState]); null for one that only acts. */
    on: Boolean? = null,
    /** What a tap feels like under the Vibration setting's Strong (Haptics): a like's own, else as [buttonFeel] says of [on]. */
    tap: Feel = buttonFeel(turnsOff = on),
    /** A round button of its own, as high as it is wide: the room's beside the buttons by the title. */
    circle: Boolean = false,
    /** On the segment itself: the tour's mark, for the cast button (Tour.PLAYER_CAST). */
    modifier: Modifier = Modifier,
    /** Greyed in its place at its size, as a greyed pin is, its tap left to say why: the heart on a podcast episode. */
    greyed: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val k = LocalPlayerSegmentScale.current
    // A long press says the button's own name (LongPressLabel), nothing shown otherwise.
    OptionalLongPressLabel(contentDescription) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .then(if (circle) Modifier.size(PlayerSegmentHeight * k) else Modifier.height(PlayerSegmentHeight * k).widthIn(min = width * k))
                .clip(shape)
                .then(
                    // Frosted, with no lens, highlight or shadow. Those draw a bright rim, and at this
                    // size the rim made the buttons read as empty outlines. So this is only the blur and
                    // vibrancy, clipped to the shape, under the button's colour: a filled button keeps
                    // most of its fill, an idle one gets a wash.
                    // Still on Saver (LocalGlassStill): the same fill and wash, nothing behind them blurred.
                    if (backdrop != null) Modifier
                        .then(if (LocalGlassStill.current) Modifier else Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { shape },
                            effects = {
                                vibrancy()
                                blur(lerp(16f, 6f, glassIntensity.coerceIn(0f, 1f)).dp.toPx())
                            },
                            // The library's default highlight and shadow are the rim.
                            highlight = { null },
                            shadow = { null },
                        ))
                        .background(
                            if (filled) container.copy(alpha = lerp(0.95f, 0.8f, glassIntensity.coerceIn(0f, 1f)))
                            else content.copy(alpha = 0.16f)
                        )
                    else Modifier.background(container)
                )
                .clickable {
                    haptic.tapTick(tap)
                    onClick()
                }
                .onOffState(on)
                .padding(horizontal = if (circle) 0.dp else 10.dp * k)
        ) {
            Icon(
                painter = painter,
                contentDescription = contentDescription,
                tint = if (greyed) content.copy(alpha = DISABLED_ICON_ALPHA) else content,
                modifier = Modifier.offset(x = nudge).size(22.dp * k)
            )
            if (label != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * The artwork as a strip of this song and its neighbours, swiped sideways to change song.
 *
 * A drag that comes to rest on another song plays it. That is decided when the scroll stops after a
 * drag, not from a frame-late look at the scroll offset, which could miss the moment the snap
 * finished; and programmatic scrolls, the strip following a song change, never count.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableArtwork(
    mediaItems: List<MediaMetadata>,
    currentIndex: Int,
    scrollable: Boolean,
    expanded: Boolean,
    onSkip: (forward: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    item: @Composable (MediaMetadata) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val latestIndex by rememberUpdatedState(currentIndex)
    val latestOnSkip by rememberUpdatedState(onSkip)

    // Whether the strip is on its way to the song after a change. Cleared only when it gets there,
    // so a touch that stops it partway can be told from a swipe.
    val following = remember { booleanArrayOf(false) }

    // Follows the song: when it changes, the strip moves to it. Animated only while the player is
    // open, where the animation can run.
    LaunchedEffect(mediaItems.getOrNull(currentIndex)?.id, currentIndex) {
        following[0] = true
        if (expanded) gridState.animateScrollToItem(currentIndex) else gridState.scrollToItem(currentIndex)
        following[0] = false
    }

    LaunchedEffect(gridState) {
        var dragged = false
        launch {
            gridState.interactionSource.interactions.collect { if (it is DragInteraction.Start) dragged = true }
        }
        snapshotFlow { gridState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) return@collect
            val wasDrag = dragged
            dragged = false
            val landed = gridState.firstVisibleItemIndex
            when {
                // A touch landing while the strip followed a song change, a tap on the cover just
                // after next was pressed, stopped it partway. Counted as a swipe, it went back.
                wasDrag && following[0] -> {
                    following[0] = false
                    launch { gridState.animateScrollToItem(latestIndex) }
                }
                wasDrag && landed != latestIndex -> latestOnSkip(landed > latestIndex)
                // Moved by something other than a finger, TalkBack's scroll or a mouse wheel: back
                // to the song that is playing, rather than another's cover left on screen. In a
                // child job, so a drag cancelling it cannot end this collector.
                landed != latestIndex || gridState.firstVisibleItemScrollOffset != 0 ->
                    launch { gridState.animateScrollToItem(latestIndex) }
            }
        }
    }

    val snap = remember(gridState) {
        SnapLayoutInfoProvider(
            lazyGridState = gridState,
            positionInLayout = { layoutSize, itemSize -> layoutSize / 2f - itemSize / 2f }
        )
    }
    LazyHorizontalGrid(
        state = gridState,
        rows = GridCells.Fixed(1),
        contentPadding = contentPadding,
        flingBehavior = rememberSnapFlingBehavior(snap),
        userScrollEnabled = scrollable,
        modifier = modifier
    ) {
        items(items = mediaItems, key = { it.id }) { item(it) }
    }
}

/**
 * What a swipe on the artwork does: the next or the previous song. On a cold start the player is
 * still empty, so the restored queue goes into it first, as the previous button does.
 */
private fun skipFromArtwork(playerConnection: PlayerConnection, forward: Boolean) {
    val player = playerConnection.loadQueueIfEmpty()
    if (forward) player.seekToNext() else player.seekToPreviousMediaItem()
}

/** [LongPressLabel] when the button has a name to say, the plain button when it has none. */
@Composable
private fun OptionalLongPressLabel(label: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (label.isNullOrBlank()) Box(modifier) { content() } else LongPressLabel(label, modifier, content)
}

/** How a seek bar held in a room is drawn: as Material draws a disabled control's content. */
private const val HELD_BAR_ALPHA = 0.38f

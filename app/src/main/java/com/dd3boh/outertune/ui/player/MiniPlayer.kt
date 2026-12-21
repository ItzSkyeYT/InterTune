/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 O﻿ute﻿rTu﻿ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import com.dd3boh.outertune.ui.utils.LocalPlainDock
import com.dd3boh.outertune.ui.utils.plainPanel
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.MiniPlayerHeight
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.ui.component.button.IconButton
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.util.lerp
import com.dd3boh.outertune.constants.PlayerGlassIntensityKey
import com.dd3boh.outertune.ui.utils.LocalAppBackdrop
import com.dd3boh.outertune.ui.utils.ticksSlowly
import com.dd3boh.outertune.ui.utils.keyboardClickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.dd3boh.outertune.ui.utils.rememberGlassSpec
import com.dd3boh.outertune.ui.utils.stillGlass
import com.dd3boh.outertune.utils.rememberPreference
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.ScreenshotHold
import com.dd3boh.outertune.ui.utils.Landscape
import com.dd3boh.outertune.ui.component.FloatingPane
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/**
 * [position] is asked where the song is each time the progress line is drawn. Handed in as a
 * number, it had the whole bar composed again at every tick of the player's clock, twice a second
 * on every screen, for a line two pixels high that is drawn without composing anything.
 */
@Composable
fun MiniPlayer(
    position: () -> Long,
    duration: Long,
    modifier: Modifier = Modifier,
    /** Opens the player from the keys: the centre key on the title. Touch opens it from the sheet around this. */
    onExpand: () -> Unit = {},
    /** Lets the player hand focus back to the title when it closes. */
    expandFocusRequester: FocusRequester = remember { FocusRequester() },
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val playbackState by playerConnection.playbackState.collectAsState()
    val error by playerConnection.error.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()

    val glass = rememberGlassSpec()
    val glassOn = glass != null
    // Below Android 13 with Liquid glass on, or Liquid glass drawn without the glass on any Android
    // (GlassPlaces): the same floating panel, a plain pane instead of glass.
    val plain = !glassOn && LocalPlainDock.current
    val floats = glassOn || plain
    val glassShape = RoundedCornerShape(24.dp)
    // Slightly more opaque than the dock: this panel carries two lines of text over whatever the
    // library happens to be showing, so it is the first place a section heading bleeds through.
    val glassTint = glass?.tint(min = 0.66f, max = 0.98f) ?: Color.Transparent

    // On its side the sheet has already put this panel clear of the rail and the cutout, at its
    // upright width (Landscape.panelSpan), and the insets again would squeeze it.
    val placedBySheet = LocalLandscape.current.panelMini
    // Docked on a tablet (Landscape.dockedMini): the bar is the width of the page, and the song and its buttons keep a
    // phone's width in its middle.
    val docked = LocalLandscape.current.dockedMini
    // Floating on a tablet (Landscape.floatingMini) without the glass or the plain pane: a panel of its own, in the bar's
    // colour with a hairline round it, the page going on under it and beside it (his B of 20 Dec 2026).
    val tabletPanel = LocalLandscape.current.floatingMini && !floats
    // The line is drawn left to right in any language (PlaybackOrder); the cover is on the right in a right-to-left one.
    val coverOnRight = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            // Inset clearance first, then the panel's own gutter.
            .then(
                if (placedBySheet) Modifier
                else Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
            )
            .then(if (docked) Modifier.wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = Landscape.PanelMaxWidth) else Modifier)
//            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp))
            .then(
                if (glassOn) {
                    Modifier
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        // Still on Saver: the same panel, a frosted pane, nothing behind it read (GlassSpec.still).
                        .then(if (glass!!.still) Modifier.stillGlass { glassShape }.background(glass.stillFill(), glassShape) else Modifier.drawBackdrop(
                            backdrop = glass.backdrop,
                            shape = { glassShape },
                            effects = {
                                vibrancy()
                                blur(glass.blur.toPx())
                                // 12/24 rather than a symmetric rim: the panel is 60dp tall, so a
                                // 24dp rim from both edges would leave no flat centre.
                                lens(
                                    refractionHeight = 12f.dp.toPx() * glass.lensT,
                                    refractionAmount = 24f.dp.toPx() * glass.lensT,
                                    depthEffect = true,
                                    chromaticAberration = true
                                )
                            }
                        ))
                        .background(glassTint, glassShape)
                } else if (plain) {
                    Modifier
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .plainPanel(glassShape, shadow = 4.dp)
                } else if (tabletPanel) {
                    Modifier
                        .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp), TabletPanelShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, TabletPanelShape)
                } else Modifier
            )
    ) {
        // Where the line stands. It stays there while One UI takes a long screenshot (ScreenshotHold), and the song's
        // place is not even asked then, so that its ticks draw nothing.
        val lineAt = remember { longArrayOf(-1L) }
        PlaybackOrder {
            LinearProgressIndicator(
                progress = {
                    if (!ScreenshotHold.held || lineAt[0] < 0) lineAt[0] = position()
                    (lineAt[0].toFloat() / duration).coerceIn(0f, 1f)
                },
                drawStopIndicator = { },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        when {
                            floats -> Modifier.padding(horizontal = 20.dp)
                            // Docked, the bar has no edge of its own for the line to end at: it runs under the song and
                            // its buttons only (DockedLineStart, DockedLineEnd). The tablet's floating panel too.
                            docked || tabletPanel -> if (coverOnRight) Modifier.absolutePadding(left = DockedLineEnd, right = DockedLineStart)
                            else Modifier.absolutePadding(left = DockedLineStart, right = DockedLineEnd)
                            else -> Modifier
                        }
                    )
                    // On the tablet's panel, clear of its hairline and its rounded corners (TabletPanelLineLift).
                    .then(if (tabletPanel) Modifier.padding(bottom = TabletPanelLineLift) else Modifier)
                    .height(2.dp)
                    .then(if (floats) Modifier.clip(CircleShape) else Modifier)
                    .ticksSlowly()
                    .align(Alignment.BottomCenter),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // Was `modifier`, re-applying the caller's modifier that the outer Box already
            // consumed. Inert while nothing passed one; not inert once the glass lands above.
            modifier = Modifier.fillMaxSize(),
        ) {
            // The title's own colour: the buttons sit on the same panel and read as well as it does.
            // onSecondaryContainer made them black on the black panel on a Pixel 11 Pro (#104).
            val iconButtonColor = MaterialTheme.colorScheme.onSurface
            Box(
                Modifier
                    .weight(1f)
                    .focusRequester(expandFocusRequester)
                    .keyboardClickable(onExpand)
            ) {
                mediaMetadata?.let {
                    MiniMediaInfo(
                        mediaMetadata = it,
                        error = error,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }

            // In a row of their own, so that they keep their order where the page does not.
            PlaybackOrder {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The mini player had play and next and nothing to go back with, so the only way
                    // to hear something again was to open the full player or reach for the headset. It
                    // takes width from the title, which is the point of the row, so it is the narrower of
                    // the two jobs that loses out: the text truncates a little sooner. In a window too
                    // narrow to spare that width the title wins, see miniPlayerShowsPrevious.
                    if (miniPlayerShowsPrevious(windowWidth())) IconButton(
                        enabled = canSkipPrevious,
                        onClick = {
                            if (playerConnection.player.currentMediaItem == null) {
                                playerConnection.service.queueBoard.setCurrQueue()
                                playerConnection.player.playWhenReady = true
                            }
                            playerConnection.player.seekToPrevious()
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.skip_previous),
                            tint = iconButtonColor.copy(alpha = (if (canSkipPrevious) 1f else 0.5f)),
                            contentDescription = stringResource(R.string.widget_previous)
                        )
                    }

                    // A guest who listens in a room: a mute in the play button's place (RoomListen, 26 Nov 2026).
                    val muteButton by playerConnection.roomMuteButton.collectAsState()
                    val muted by playerConnection.roomMuted.collectAsState()
                    IconButton(
                        onClick = {
                            // Same three-tap bug as the full player. The connection loads the saved queue
                            // into an empty player, then prepares, rewinds when ended, and plays.
                            playerConnection.togglePlayPause()
                        }
                    ) {
                        Icon(
                            imageVector = when {
                                muteButton -> if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
                                playbackState == Player.STATE_ENDED -> Icons.Rounded.Replay
                                isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            tint = iconButtonColor,
                            // The three buttons were bare pictures: a screen reader had nothing to read out
                            // for them, and nothing that drives the app by what is on screen could find
                            // them. They are named as the widget names its own.
                            contentDescription = when {
                                muteButton -> stringResource(if (muted) R.string.together_unmute else R.string.together_mute)
                                else -> stringResource(if (isPlaying) R.string.widget_pause else R.string.widget_play)
                            }
                        )
                    }

                    IconButton(
                        enabled = canSkipNext,
                        onClick = {
                            if (playerConnection.player.currentMediaItem == null) {
                                playerConnection.service.queueBoard.setCurrQueue()
                                playerConnection.player.playWhenReady = true
                            }
                            playerConnection.skipToNext(playerConnection.player)
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.skip_next),
                            tint = iconButtonColor.copy(alpha = (if (canSkipNext) 1f else 0.5f)),
                            contentDescription = stringResource(R.string.widget_next)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Where a docked mini player's line (Landscape.dockedMini) starts and ends: under the cover's edge, 12dp in
 * (MiniMediaInfo's 6dp and the cover's own 6dp), and under the outer arrow's, 17.5dp in from the other side (its 48dp
 * button's 12dp round the 24dp icon, then the arrow's own 5.5dp inside it: Next's, or Previous's at the left in a
 * right-to-left language). Across the bar's whole 440dp it stuck out 12dp past the cover and 17.5dp past the arrow
 * (3 Dec 2026).
 */
internal val DockedLineStart = 12.dp
internal val DockedLineEnd = 17.5.dp

/**
 * A tablet's floating mini player without the glass or the plain pane (Landscape.floatingMini): its corners, the sheet's own
 * as it opens and concentric with the cover inside it (6dp corners, 8 to 12dp in).
 */
internal val TabletPanelCorner = 16.dp
internal val TabletPanelShape = RoundedCornerShape(TabletPanelCorner)

/** How far above that panel's foot its line runs: off its hairline, and inside its rounded corners at either end. */
internal val TabletPanelLineLift = 2.dp

/**
 * The pane a tablet's floating mini player draws in its box, which the player grows out of as it opens (BottomSheet's
 * floatingPane): the glass's or the plain pane's (8dp in from the sides, 2dp from top and foot, glassShape's 24dp corners),
 * or the tablet's own panel, the whole box with [TabletPanelShape]'s corners. The glass is there where the app's backdrop
 * is, as MiniPlayer's glassOn has it.
 */
@Composable
fun miniPane(): FloatingPane =
    if (LocalAppBackdrop.current != null || LocalPlainDock.current) FloatingPane(insetX = 8.dp, insetY = 2.dp, radius = 24.dp)
    else FloatingPane(insetX = 0.dp, insetY = 0.dp, radius = TabletPanelCorner)

@Composable
fun MiniMediaInfo(
    mediaMetadata: MediaMetadata,
    error: PlaybackException?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val playerConnection = LocalPlayerConnection.current
    val isWaitingForNetwork by playerConnection?.waitingForNetworkConnection?.collectAsState(initial = false)
        ?: remember { mutableStateOf(false) }

    val px = (ListThumbnailSize.value * density.density).roundToInt()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        // A plain Box: the size of the cover is known (px, above), and nothing in it asks for
        // its constraints.
        Box(
            modifier = Modifier
                .padding(6.dp)
                .size(48.dp)
        ) {
            AsyncImage(
                model = mediaMetadata.getThumbnailModel(px, px),
                contentDescription = null,
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(ThumbnailCornerRadius))
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = error != null || isWaitingForNetwork,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    Modifier
                        .background(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(ThumbnailCornerRadius)
                        )
                ) {
                    if (isWaitingForNetwork) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(24.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .align(Alignment.Center)
                        )
                    }
                }
            }

            // A room's or a cast's sign on the cover's corner, wherever the app is (CAST_AT_TOP).
            if (Unreleased.CAST_AT_TOP) MiniPlayerBadge()
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        ) {
            // Each line reads in the direction of its own letters. As a line of the app's
            // direction a title written the other way lost its first letter where it was cut
            // short: "nstant Crush (feat.…" in the Arabic app. The column keeps it on its side.
            val ownDirection = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
            // The bar's height is fixed. At the phone's largest text the artist's line was cut in half under the title
            // (14 Dec 2026): there the two lines stand closer and stop growing where both still show whole. At any size
            // they fit at, they are as they always were.
            val density = LocalDensity.current
            val lines = MiniPlayerLines.of(density.fontScale, with(density) { ownDirection.lineHeight.takeIf { it.isSp }?.toDp()?.value })
            CompositionLocalProvider(LocalDensity provides if (lines.scale == null) density else Density(density.density, lines.scale)) {
                val style = if (lines.scale == null) ownDirection else ownDirection.copy(lineHeight = MiniPlayerLines.TIGHT.em)
                Text(
                    text = mediaMetadata.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = style,
                )
                Text(
                    text = mediaMetadata.artists.joinToString { it.name },
                    color = MaterialTheme.colorScheme.secondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = style,
                )
            }
        }
    }
}

/**
 * The size of the mini player's two lines, title and artist, in a bar of a fixed height ([MiniPlayerHeight]).
 *
 * @param scale the text size they are drawn at instead of the phone's, with lines [TIGHT] high; null where the two lines
 *   fit as they are, which is every size but the largest ones.
 */
internal data class MiniPlayerLines(val scale: Float?) {
    companion object {
        /** A line's height when the two stand close, in its own letters' size: room for accents above and tails below. */
        const val TIGHT = 1.2f

        /** The title's and the artist's sizes together, in sp. */
        private const val BOTH_SP = 16f + 12f

        /** The bar's height without the line of progress at its foot, in dp. */
        val ROOM = MiniPlayerHeight.value - 2f

        /** For the phone's text size [fontScale] and a line's height as the theme has it there, [lineDp] (null: it has none). */
        fun of(fontScale: Float, lineDp: Float?): MiniPlayerLines {
            val needed = 2 * (lineDp ?: (BOTH_SP / 2 * fontScale * 1.5f))
            // As much over as never showed: the bar's height itself, which the lines are centred in.
            if (needed <= MiniPlayerHeight.value + 2f) return MiniPlayerLines(null)
            return MiniPlayerLines(minOf(fontScale, ROOM / (BOTH_SP * TIGHT)))
        }
    }
}

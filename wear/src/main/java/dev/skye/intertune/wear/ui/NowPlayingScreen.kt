/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.IconToggleButtonDefaults
import androidx.wear.compose.material3.LevelIndicator
import androidx.wear.compose.material3.LevelIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.touchTargetAwareSize
import dev.skye.intertune.wear.AwayReason
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.Problem
import dev.skye.intertune.wear.R
import dev.skye.intertune.wear.sample.SampleData
import dev.skye.intertune.wearlink.NowPlaying
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How Now playing looks while awake: the song's cover behind it all (A), or black (B), the two looks the pictures offer. */
enum class NowPlayingLook { COVER_BEHIND, BLACK }

/**
 * The song on the phone and its controls. Every control keeps its place and size in every state
 * (playing, phone away, the dim screen): what changes is only whether it is lit.
 *
 * Positions are from the screen's centre, as in the design's pictures of the 41 mm watch, so the
 * 45 mm watch gets the same layout with more air above and below.
 */
@Composable
fun NowPlayingScreen(
    nowPlaying: NowPlaying?,
    receivedAt: Long,
    status: LinkStatus,
    modifier: Modifier = Modifier,
    look: NowPlayingLook = NowPlayingLook.COVER_BEHIND,
    dim: Boolean = false,
    onPlay: (Boolean) -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onLike: (Boolean) -> Unit = {},
    onQueue: () -> Unit = {},
    onMore: () -> Unit = {},
    onVolume: (Int) -> Unit = {},
    onAway: (AwayReason) -> Unit = {},
    clock: () -> Long = SystemClock::elapsedRealtime,
    notice: Problem? = null,
) {
    val away = status as? LinkStatus.PhoneAway
    val song = nowPlaying?.song
    // Lit only while the phone is on the line: a song kept from before stays dimmed while it connects.
    val live = status == LinkStatus.OnPhone && song != null
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    // What the system scrolls for one notch of the crown, so a notch is a step of volume.
    val notch = remember(context) { ViewConfiguration.get(context).scaledVerticalScrollFactor.coerceAtLeast(1f) }
    val crown = remember { CrownTurns() }
    // A clock of its own: grey on the dim screen, and with nothing under it over the cover.
    ScreenScaffold(timeText = { StatusTimeText(status, dim = dim, overPicture = true) }) {
        Box(
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .then(if (live && !dim && volumeRange(nowPlaying?.volumeMax ?: 0) != null) Modifier.crownVolume(notch, crown, onVolume) else Modifier),
        ) {
            if (look == NowPlayingLook.COVER_BEHIND && live && !dim) {
                // Drawn once per song, with no blur and no movement: a still picture under a veil.
                CoverBackdrop(song.artId, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Veil))
            }
            if (!dim) {
                val progress by rememberSongProgress(nowPlaying, receivedAt, clock)
                val gap = clockGapHalf(screenWidth(), LocalDensity.current.fontScale)
                CircularProgressIndicator(
                    progress = { if (live) progress else 0f },
                    modifier = Modifier.fillMaxSize().padding(2.dp),
                    startAngle = 270f + gap,
                    endAngle = 270f - gap,
                    colors = ProgressIndicatorDefaults.colors(
                        indicatorColor = colors.primary,
                        trackColor = when {
                            !live -> colors.onSurface.copy(alpha = 0.12f)
                            look == NowPlayingLook.COVER_BEHIND -> Color.White.copy(alpha = 0.22f)
                            else -> colors.primary.copy(alpha = 0.24f)
                        },
                    ),
                    strokeWidth = 4.dp,
                )
            }
            Words(nowPlaying, status, dim, onAway, notice)
            if (!dim) {
                Controls(nowPlaying, enabled = live, onPlay, onPrevious, onNext, onLike, onQueue, onMore)
                VolumeLevel(nowPlaying, Modifier.align(Alignment.CenterStart))
            } else if (live) {
                // Only for a song the phone is known to play or hold: the mark says which.
                DimMark(playing = nowPlaying?.playing == true, modifier = Modifier.fromCentre(y = 2.dp).size(56.dp))
            }
        }
    }
}

/** The veil over the cover: 60% black in the middle to 90% at the edge, so white text reads on any cover. */
private val Veil = Brush.radialGradient(0f to Color.Black.copy(alpha = 0.6f), 0.4f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.9f))

@Composable
private fun Line(text: String, style: TextStyle, color: Color, width: Dp) {
    // One line, cut with an ellipsis, never scrolling: a scrolling title redraws every frame.
    Text(text, Modifier.widthIn(max = width), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}

/**
 * The words between the clock and the play button: the song and its artist, why nothing shows, or
 * what is wrong while the phone is away. They stand [WORDS_BOTTOM] dp above the centre and grow
 * upwards, away from the controls. When large text leaves no room under the clock for two lines,
 * the artist goes: the title is what a glance needs.
 */
@Composable
private fun Words(nowPlaying: NowPlaying?, status: LinkStatus, dim: Boolean, onAway: (AwayReason) -> Unit, notice: Problem?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val screen = screenWidth()
    val room = wordsRoom(screen, LocalDensity.current.fontScale)
    val song = nowPlaying?.song
    val away = status as? LinkStatus.PhoneAway
    if (away != null && !dim) {
        AwayButton(away.reason, onAway, screen, room)
        return
    }
    val first = when {
        away != null -> stringResource(R.string.phone_away)
        // Before the phone's first word, nothing is known yet: not the same as nothing playing.
        song == null -> stringResource(if (status == LinkStatus.Connecting) R.string.status_connecting else R.string.nothing_playing)
        else -> song.title
    }
    // A word from the phone for a moment, such as a start it did not make, stands where the artist was.
    val second = if (notice != null && !dim) problemWords(notice) else song?.artist?.takeIf { away == null }
    val firstStyle = fitted(type.titleMedium, room)
    val firstHeight = heightOf(firstStyle)
    val secondHeight = heightOf(type.bodyMedium)
    val withSecond = second != null && firstHeight + secondHeight <= room
    Column(Modifier.fromCentre(y = -WORDS_BOTTOM.dp, anchor = 1f), horizontalAlignment = Alignment.CenterHorizontally) {
        val above = if (withSecond) secondHeight else 0f
        Line(first, firstStyle, if (dim) DimColors.title else colors.onSurface, lineWidth(screen, WORDS_BOTTOM + above + firstHeight / 2))
        if (withSecond) {
            Line(second!!, type.bodyMedium, if (dim) DimColors.artist else if (notice != null) colors.error else colors.onSurfaceVariant, lineWidth(screen, WORDS_BOTTOM + secondHeight / 2))
        }
    }
}

/**
 * Where the title was while the phone is away: what is wrong, then the way out, all one button at
 * least 48 dp tall. The way out may take two lines; when they and "Phone away" do not both fit
 * under the clock, "Phone away" goes, since the clock's crossed-out phone says it too.
 */
@Composable
private fun AwayButton(reason: AwayReason, onAway: (AwayReason) -> Unit, screen: Dp, room: Float) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    // Every way out but Bluetooth's tries the link again, once what it says is done.
    val retries = reason != AwayReason.BLUETOOTH_OFF
    val action = stringResource(
        when (reason) {
            AwayReason.UNKNOWN -> R.string.try_again
            AwayReason.BLUETOOTH_OFF -> R.string.turn_on_bluetooth
            AwayReason.NOT_PAIRED -> R.string.pair_with_phone
            AwayReason.APP_CLOSED -> R.string.open_on_phone
            AwayReason.UPDATE_PHONE -> R.string.update_phone
            AwayReason.UPDATE_WATCH -> R.string.update_watch
        },
    )
    val headlineHeight = heightOf(type.titleMedium)
    val actionStyle = type.labelMedium
    val actionHeight = heightOf(actionStyle)
    // The words are measured, since French and large text make them longer. Short ones fit on a
    // line with the icon that says a tap tries again; longer ones take two lines, as many as fit
    // under the clock, and the whole width there.
    val measurer = rememberTextMeasurer()
    val oneLine = lineWidth(screen, WORDS_BOTTOM + actionHeight / 2)
    val twoLines = lineWidth(screen, WORDS_BOTTOM + actionHeight * 1.5f)
    val most = (room / actionHeight).toInt().coerceIn(1, 2)
    val iconRoom = AWAY_ICON + 4.dp
    val (lines, withIcon) = remember(action, actionStyle, oneLine, twoLines, most, retries, density) {
        val alone = with(density) { measurer.measure(action, actionStyle, maxLines = 1, softWrap = false).size.width.toDp() }
        when {
            retries && alone + iconRoom <= oneLine -> 1 to true
            alone <= oneLine || most == 1 -> 1 to false
            else -> measurer.measure(action, actionStyle, maxLines = 2, constraints = Constraints(maxWidth = with(density) { twoLines.roundToPx() })).lineCount to false
        }
    }
    val width = when {
        withIcon -> oneLine - iconRoom
        lines == 1 -> oneLine
        else -> twoLines
    }
    val withHeadline = headlineHeight + lines * actionHeight <= room
    val words = (if (withHeadline) headlineHeight else 0f) + lines * actionHeight
    // What the words leave of the 48 dp tap target reaches as far above them as below.
    val reach = max(0f, MIN_TAP_TARGET - words) / 2
    Column(
        Modifier
            .fromCentre(y = (reach - WORDS_BOTTOM).dp, anchor = 1f)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button) { onAway(reason) }
            .padding(horizontal = 8.dp, vertical = reach.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (withHeadline) {
            Line(stringResource(R.string.phone_away), type.titleMedium, colors.onSurface, lineWidth(screen, WORDS_BOTTOM + lines * actionHeight + headlineHeight / 2))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (withIcon) {
                Icon(painterResource(R.drawable.refresh), contentDescription = null, modifier = Modifier.size(AWAY_ICON), tint = colors.primary)
                Spacer(Modifier.width(4.dp))
            }
            Text(
                action,
                Modifier.widthIn(max = width),
                style = actionStyle,
                color = colors.primary,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A line's height in dp, the font size setting included. */
@Composable
private fun heightOf(style: TextStyle): Float = with(LocalDensity.current) { style.lineHeight.toDp().value }

/** [style] made smaller when even one line of it is taller than [room], never below 80%. */
@Composable
private fun fitted(style: TextStyle, room: Float): TextStyle {
    val height = heightOf(style)
    if (height <= room) return style
    val k = (room / height).coerceAtLeast(0.8f)
    return style.copy(fontSize = style.fontSize * k, lineHeight = style.lineHeight * k)
}

/**
 * How wide a line of words may be with its middle [fromCentre] dp above the centre: 140 dp as in
 * the pictures, or less where the round screen narrows, so a long title is cut before it runs under
 * the ring. It matters with large text, which pushes the words up towards the narrow top.
 */
private fun lineWidth(screen: Dp, fromCentre: Float): Dp {
    // Inside the ring, which is 2 dp in from the edge and 4 dp wide, with 4 dp to spare each side.
    val inside = screen.value / 2 - 6f
    return minOf(140f, 2 * sqrt(max(0f, inside * inside - fromCentre * fromCentre)) - 8f).dp
}

/**
 * The height there is for words between the clock and the play button, in dp: from just under the
 * clock's lowest point down to where the words stand, [WORDS_BOTTOM] above the centre. The clock's
 * digits stand on a circle [CLOCK_PADDING] plus [CLOCK_ASCENT] in from the edge, so the two ends of
 * the clock dip lowest, and larger text takes a wider arc, which dips further. Within 29 dp of the
 * middle this puts the clock's foot 22.5 dp down at 1.0 and 26.4 at 1.24; the renders measure 22.5
 * and 25.
 */
internal fun wordsRoom(screen: Dp, fontScale: Float): Float {
    val radius = screen.value / 2
    val baseline = radius - CLOCK_PADDING - CLOCK_ASCENT * fontScale
    val clockFoot = radius - baseline * cos(Math.toRadians(clockHalfSweep(screen, fontScale).toDouble())).toFloat()
    return radius - WORDS_BOTTOM - (clockFoot + CLOCK_CLEARANCE)
}

/** Where the words stand: their foot this far above the centre, 5 dp over the play button. */
private const val WORDS_BOTTOM = 31f

/** TimeText's padding from the edge, and how far under it the clock's digits stand at 15 sp. */
private const val CLOCK_PADDING = 2f
private const val CLOCK_ASCENT = 15f

/** Space kept between the clock's foot and the words. */
private const val CLOCK_CLEARANCE = 3f

/** Material's smallest tap target. */
private const val MIN_TAP_TARGET = 48f

private val AWAY_ICON = 18.dp

@Composable
private fun Controls(
    nowPlaying: NowPlaying?,
    enabled: Boolean,
    onPlay: (Boolean) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLike: (Boolean) -> Unit,
    onQueue: () -> Unit,
    onMore: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val playing = nowPlaying?.playing == true
    // The skips and the two small buttons in white, as on the phone's player: the song's colour is
    // kept for the play button, the ring and a liked heart.
    val plain = IconButtonDefaults.iconButtonColors(contentColor = colors.onSurface)
    val tonal = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.surfaceContainer, contentColor = colors.onSurface)
    IconButton(onClick = onPrevious, modifier = Modifier.fromCentre(x = (-58).dp, y = 2.dp).size(48.dp), enabled = enabled, colors = plain) {
        Icon(painterResource(R.drawable.skip_previous), stringResource(R.string.previous), Modifier.size(30.dp))
    }
    FilledIconButton(onClick = { onPlay(!playing) }, modifier = Modifier.fromCentre(y = 2.dp).size(56.dp), enabled = enabled) {
        Icon(
            painterResource(if (playing) R.drawable.pause else R.drawable.play),
            stringResource(if (playing) R.string.pause else R.string.play),
            Modifier.size(32.dp),
        )
    }
    IconButton(onClick = onNext, modifier = Modifier.fromCentre(x = 58.dp, y = 2.dp).size(48.dp), enabled = enabled, colors = plain) {
        Icon(painterResource(R.drawable.skip_next), stringResource(R.string.next), Modifier.size(30.dp))
    }
    val liked = nowPlaying?.liked == true
    IconToggleButton(
        checked = liked,
        onCheckedChange = onLike,
        modifier = Modifier.fromCentre(x = (-44).dp, y = 54.dp).touchTargetAwareSize(36.dp),
        enabled = enabled,
        colors = IconToggleButtonDefaults.colors(
            checkedContainerColor = colors.surfaceContainer,
            checkedContentColor = colors.primary,
            uncheckedContainerColor = colors.surfaceContainer,
            uncheckedContentColor = colors.onSurfaceVariant,
        ),
        // One shape whether liked or not: the heart fills, the button does not change.
        shapes = IconToggleButtonDefaults.shapes(),
    ) {
        Icon(painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border), stringResource(R.string.like), Modifier.size(20.dp))
    }
    FilledTonalIconButton(onClick = onQueue, modifier = Modifier.fromCentre(y = 54.dp).touchTargetAwareSize(36.dp), enabled = enabled, colors = tonal) {
        Icon(painterResource(R.drawable.queue_music), stringResource(R.string.queue), Modifier.size(20.dp))
    }
    FilledTonalIconButton(onClick = onMore, modifier = Modifier.fromCentre(x = 44.dp, y = 54.dp).touchTargetAwareSize(36.dp), enabled = enabled, colors = tonal) {
        Icon(painterResource(R.drawable.more_vert), stringResource(R.string.more), Modifier.size(20.dp))
    }
}

/** The play or pause mark on the dim screen: outlines only, where the play button is when awake. */
@Composable
private fun DimMark(playing: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(1.5.dp.toPx())
        drawCircle(DimColors.ring, radius = size.minDimension / 2 - 1.dp.toPx(), style = stroke)
        val c = center
        if (playing) {
            val bar = Size(6.dp.toPx(), 22.dp.toPx())
            val corner = CornerRadius(1.dp.toPx())
            drawRoundRect(DimColors.mark, Offset(c.x - 9.5.dp.toPx(), c.y - 11.dp.toPx()), bar, corner, style = stroke)
            drawRoundRect(DimColors.mark, Offset(c.x + 3.5.dp.toPx(), c.y - 11.dp.toPx()), bar, corner, style = stroke)
        } else {
            val path = Path().apply {
                moveTo(c.x - 6.dp.toPx(), c.y - 11.dp.toPx())
                lineTo(c.x + 11.dp.toPx(), c.y)
                lineTo(c.x - 6.dp.toPx(), c.y + 11.dp.toPx())
                close()
            }
            drawPath(path, DimColors.mark, style = stroke)
        }
    }
}

/** Turns of the crown not yet worth a whole step. */
private class CrownTurns {
    var turned = 0f
}

/**
 * The crown sets the phone's volume, a step for each notch, as the watch's own media controls do,
 * so the habit carries over. A crown that turns smoothly sends fractions of a notch, which add up.
 */
private fun Modifier.crownVolume(notch: Float, crown: CrownTurns, onVolume: (Int) -> Unit): Modifier = this
    .onRotaryScrollEvent { event ->
        crown.turned += event.verticalScrollPixels / notch
        val steps = crown.turned.toInt()
        if (steps != 0) {
            crown.turned -= steps
            onVolume(steps)
        }
        true
    }
    .requestFocusOnHierarchyActive()
    .focusable()

/** The volume, on the edge while it changes, gone 2 s after the last change. */
@Composable
private fun VolumeLevel(nowPlaying: NowPlaying?, modifier: Modifier) {
    val volume = nowPlaying?.volume ?: return
    val top = nowPlaying.volumeMax.takeIf { it > 0 } ?: return
    var shown by remember { mutableIntStateOf(volume) }
    var visible by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(volume) {
        if (volume == shown) return@LaunchedEffect
        shown = volume
        visible = 1f
        delay(2_000)
        visible = 0f
    }
    val alpha by animateFloatAsState(visible, label = "volume")
    if (alpha > 0f) {
        LevelIndicator(
            value = { volume / top.toFloat() },
            modifier = modifier.graphicsLayer { this.alpha = alpha },
            colors = LevelIndicatorDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary),
        )
    }
}

/**
 * How far through the song it is, from the phone's last word, moved on once a second while it
 * plays. Each tick waits for a frame first, and Compose draws none while the screen is off or the
 * app is out of sight, so the clock stops then and costs nothing.
 */
@Composable
private fun rememberSongProgress(nowPlaying: NowPlaying?, receivedAt: Long, clock: () -> Long): State<Float> =
    produceState(fractionOf(nowPlaying, clock() - receivedAt), nowPlaying, receivedAt) {
        if (nowPlaying?.playing != true) return@produceState
        while (true) {
            withFrameMillis { }
            value = fractionOf(nowPlaying, clock() - receivedAt)
            delay(1_000)
        }
    }

private fun fractionOf(nowPlaying: NowPlaying?, sinceReceived: Long): Float {
    if (nowPlaying == null || nowPlaying.durationMs <= 0) return 0f
    return nowPlaying.positionAt(sinceReceived) / nowPlaying.durationMs.toFloat()
}

/**
 * Half the clock's own arc, in degrees: its phone mark, the dot and "10:09" make about 70 dp at
 * 15 sp, on a baseline 16 dp in from the edge, and Material never lets it take more than 70 degrees.
 */
internal fun clockHalfSweep(screen: Dp, fontScale: Float): Float {
    val baseline = screen.value / 2 - 16f
    return Math.toDegrees((70f * fontScale / baseline).toDouble()).toFloat().coerceAtMost(70f) / 2
}

/** Half the gap the ring leaves at the top for the clock, in degrees: the clock's arc and 7 more on each side. */
internal fun clockGapHalf(screen: Dp, fontScale: Float): Float = (clockHalfSweep(screen, fontScale) + 7f).coerceAtLeast(24f)

/**
 * Lays an element out over the whole screen and places it [x] and [y] from the centre: its
 * middle there, or with [anchor] 1 its bottom edge, so a title that grows with the font size
 * grows upwards, away from the controls.
 */
private fun Modifier.fromCentre(x: Dp = 0.dp, y: Dp = 0.dp, anchor: Float = 0.5f): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(
            constraints.maxWidth / 2 + x.roundToPx() - placeable.width / 2,
            constraints.maxHeight / 2 + y.roundToPx() - (placeable.height * anchor).roundToInt(),
        )
    }
}

// Previews, on the made-up song of the design's pictures.

@Composable
private fun NowPlayingPreview(status: LinkStatus = LinkStatus.OnPhone, look: NowPlayingLook = NowPlayingLook.COVER_BEHIND, dim: Boolean = false) {
    val nowPlaying = SampleData.nowPlaying
    WearTheme(nowPlaying.colors) {
        AppScaffold(timeText = { StatusTimeText(status) }) {
            NowPlayingScreen(nowPlaying, receivedAt = 0L, status = status, look = look, dim = dim, clock = { 0L })
        }
    }
}

@Preview(name = "Now playing, A: the cover behind", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun NowPlayingCoverPreview() = NowPlayingPreview()

@Preview(name = "Now playing, B: black", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun NowPlayingBlackPreview() = NowPlayingPreview(look = NowPlayingLook.BLACK)

@Preview(name = "Now playing, phone away", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun NowPlayingAwayPreview() = NowPlayingPreview(status = LinkStatus.PhoneAway())

@Preview(name = "Now playing, dim screen", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun NowPlayingDimPreview() = NowPlayingPreview(dim = true)

@Preview(name = "Now playing, 45 mm", device = WATCH_45MM, showSystemUi = true)
@Composable
private fun NowPlayingLargePreview() = NowPlayingPreview()

/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.component

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.BatteryModeKey
import com.dd3boh.outertune.constants.LyricClickable
import com.dd3boh.outertune.constants.LyricAutoScrollKey
import com.dd3boh.outertune.constants.LyricFontSizeKey
import com.dd3boh.outertune.constants.LyricKaraokeEnable
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.LyricLatinKey
import com.dd3boh.outertune.constants.LyricsBlurKey
import com.dd3boh.outertune.constants.LyricsWordsLookKey
import com.dd3boh.outertune.constants.LyricUpdateSpeed
import com.dd3boh.outertune.constants.LyricsPosition
import com.dd3boh.outertune.constants.LyricsTextPositionKey
import com.dd3boh.outertune.constants.LyricsTimingKey
import com.dd3boh.outertune.constants.ShowLyricsKey
import com.dd3boh.outertune.constants.Speed
import com.dd3boh.outertune.db.entities.LyricsEntity
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.instrumentalLyric
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.isNoLyrics
import com.dd3boh.outertune.lyrics.KeptCredits
import com.dd3boh.outertune.lyrics.LyricsShare
import com.dd3boh.outertune.lyrics.LyricsTiming
import com.dd3boh.outertune.lyrics.LyricsLatin
import com.dd3boh.outertune.lyrics.TagLyrics
import com.dd3boh.outertune.lyrics.latinTools
import com.dd3boh.outertune.lyrics.LyricsVideoPlan
import com.dd3boh.outertune.lyrics.translate.LyricsTranslation
import com.dd3boh.outertune.ui.screens.settings.fragments.LyricsTranslateProviderDialog
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.playback.MusicLevels
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.shimmer.ShimmerHost
import com.dd3boh.outertune.ui.component.shimmer.TextPlaceholder
import com.dd3boh.outertune.ui.menu.LyricsMenu
import com.dd3boh.outertune.ui.utils.fadingEdge
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.utils.LrcUtils
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.SemanticLyrics.LyricLine
import java.io.File
import kotlin.time.Duration.Companion.seconds
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.node.Ref
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.media3.common.Player
import com.dd3boh.outertune.lyrics.LyricsClock
import com.dd3boh.outertune.lyrics.LyricsMoments
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import com.dd3boh.outertune.utils.Toaster

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun Lyrics(
    sliderPositionProvider: () -> Long?,
    modifier: Modifier = Modifier,
    /** The small player's lyrics view, where the fades are kept short; see [lyricsFadeLength]. */
    smallWindow: Boolean = false,
    /**
     * Invoked when the user taps the "lyrics not found" state. There is nothing to read and nothing
     * to seek to, so the tap that got them here should also get them back to the artwork rather
     * than leaving them on a dead screen that only the menu can escape.
     */
    onNoLyricsClick: (() -> Unit)? = null,
    /**
     * Extra room left clear below the close/more button row, on top of its own padding. Used by
     * the landscape two-pane player, where this view's bottom corner would otherwise sit under
     * the collapsed queue sheet's expand arrow.
     */
    bottomPadding: Dp = 0.dp,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val density = LocalDensity.current
    var (showLyrics, onShowLyricsChange) = rememberPreference(ShowLyricsKey, false)
    val landscapeOffset = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val lyricsTextPosition by rememberEnumPreference(LyricsTextPositionKey, LyricsPosition.CENTER)
    val lyricsFontSize by rememberPreference(LyricFontSizeKey, 20)

    val lyricsClickable by rememberPreference(LyricClickable, true)
    val lyricsAutoScroll by rememberPreference(LyricAutoScrollKey, true)
    val lyricsFancy by rememberPreference(LyricKaraokeEnable, false)
    // Word by word stands still only with Saver picked by hand in Battery use (BatteryUse.holdsWordByWord): it draws
    // only while the lyrics are open, so the phone's battery saver leaves it on.
    val pickedBatteryMode by rememberEnumPreference(BatteryModeKey, BatteryUse.DEFAULT)
    val wordsHeld = BatteryUse.holdsWordByWord(pickedBatteryMode)
    val lyricsUpdateSpeed by rememberEnumPreference(LyricUpdateSpeed, Speed.MEDIUM)
    var lyricRefreshRate = lyricsUpdateSpeed.toLrcRefreshMillis()
    val showLatin by rememberPreference(LyricLatinKey, false)
    // Progressive blur, the debug app's trial (LyricsBlur): how strong, or null for the lines as they are.
    val blurStored by rememberPreference(LyricsBlurKey, "")
    val blur = if (Unreleased.LYRICS_BLUR) LyricsBlur.strengthOf(blurStored) else null
    // The looks of the line sung word by word that are being compared, the debug app's (LyricsWordsLook): one, or null for the app's own way.
    val wordsLookStored by rememberPreference(LyricsWordsLookKey, "")
    val wordsLook = if (Unreleased.LYRICS_WORDS_LOOKS) LyricsWordsLook.of(wordsLookStored) else null

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    // How far this song's lines are moved against it (LyricsTiming), set in the timing bar. The
    // bar's own value leads while it is open and after, the setting being written only once the
    // slider rests, so the lines never jump back while the write is under way.
    val timingSaved by rememberPreference(LyricsTimingKey, "")
    val timing: LyricsTimingEdit = viewModel()
    val songId = mediaMetadata?.id
    val shiftMs = if (songId != null && timing.song == songId) timing.shiftMs else LyricsTiming.shiftOf(timingSaved, songId)
    val shiftNow by rememberUpdatedState(shiftMs)
    val timingOpen = timing.open && songId != null && timing.song == songId

    // NOTE: lyricsModel is the current display lyrics that is updated by playerLyrics AND/OR manually
    val playerLyrics by playerConnection.currentLyrics.collectAsState(initial = null)
    var lyricsModel by remember { mutableStateOf(playerLyrics?.second) }
    // The song the lyrics on screen are of. The last song's stay up while the next one's are looked
    // up, and Lyrics timing is offered only over the playing song's own: a move made against the
    // old lines was saved for the new song and applied to its own lyrics once they came.
    var lyricsSong by remember { mutableStateOf(playerLyrics?.first) }

    val lines: SnapshotStateList<LyricLine> = remember { mutableStateListOf<LyricLine>() }

    val isSynced = remember(lyricsModel) {
        lyricsModel is SemanticLyrics.SyncedLyrics
    }
    // Who to thank for these lyrics, when they are Unison's (UnisonCredit): shown under their last line.
    val credit = remember(lyricsModel) { KeptCredits.of(lyricsModel) }

    LaunchedEffect(playerLyrics) {
        lyricsModel = playerLyrics?.second
        lyricsSong = playerLyrics?.first
    }

    // The details of the song the lyrics on screen are of, for a card of their lines: kept from while it played, since
    // the next song starts before its lyrics come and the last one's lines are still up (VicRattlehead, 10 Dec 2026: a
    // card shared in that moment had the next song's title and cover over the last one's lines).
    var lyricsSongDetails by remember { mutableStateOf<MediaMetadata?>(null) }
    LaunchedEffect(mediaMetadata, lyricsSong) {
        if (mediaMetadata != null && mediaMetadata?.id == lyricsSong) lyricsSongDetails = mediaMetadata
    }

    // Lines picked to share as a picture, or with synced lyrics a video, by their place in
    // [lines]. Picking starts with a long press on a line, or from the menu, and ends with Share,
    // the cross, Back, or other lyrics.
    // Kept outside this view (LyricsPicking): the player makes it anew when it turns between its
    // upright and its sideways layout, and a turn of the phone lost the picks and the dialog.
    val keep: LyricsPicking = viewModel()
    var picking by keep::picking
    val picked = keep.picked
    // The picked lines, while their picture is shown before it is sent, their video, and the song
    // they are from. That song, and not whichever plays: a video can take longer to make than
    // what is left of the song, and the next one's lyrics coming up does not close the dialog.
    var cardLines by keep::cardLines
    var cardVideo by keep::cardVideo
    var cardSong by keep::cardSong
    val mostLines = pluralStringResource(R.plurals.lyrics_pick_most, LyricsShare.MOST_LINES, LyricsShare.MOST_LINES)
    val mostForVideo = pluralStringResource(
        R.plurals.lyrics_pick_most_video_minutes, LyricsShare.MOST_LINES, LyricsShare.MOST_LINES, (LyricsVideoPlan.LONGEST_MS / 60_000).toInt(),
    )

    /**
     * The lines with their times in the song, as the timing bar moved them, for a video of them; none
     * for lyrics that are not synced. With word by word on, their words too, which the video then
     * lights one by one as this view does (Unreleased.LYRICS_VIDEO_WORDS).
     */
    fun timedLines(): List<LyricsVideoPlan.Timed>? = if (!isSynced) null else lines.map { line ->
        LyricsVideoPlan.Timed(
            line.text, LyricsTiming.songPosition(line.start.toLong(), shiftNow), LyricsTiming.songPosition(line.end.toLong(), shiftNow), line.isTranslated,
            words = if (!Unreleased.LYRICS_VIDEO_WORDS || !lyricsFancy) emptyList() else line.words.orEmpty().map { word ->
                LyricsVideoPlan.Word(
                    word.charRange.first, word.charRange.last + 1,
                    LyricsTiming.songPosition(word.timeRange.first.toLong(), shiftNow), LyricsTiming.songPosition(word.timeRange.last.toLong(), shiftNow),
                )
            },
        )
    }

    /** The video of the lines at [chosen], or null where there can be none. */
    fun videoOf(chosen: Collection<Int>): LyricsVideoPlan.Clip? =
        timedLines()?.let { LyricsVideoPlan.clip(it, chosen, playerConnection.player.duration.takeIf { ms -> ms > 0 }) }

    // How long the picked lines' video is, for the picking bar: worked out when the picks change,
    // not on each of the view's ticks.
    val pickedVideoMs by remember(isSynced) { derivedStateOf { if (picked.isEmpty()) null else videoOf(picked)?.durationMs } }

    fun stopPicking() {
        picking = false
        picked.clear()
    }

    /**
     * A line tapped or long pressed while picking: see [LyricsShare.toggle]. As many lines as a
     * picture takes, or with synced lyrics as many as a video does, whichever is more.
     */
    fun pick(index: Int) {
        val fits: (List<Int>) -> Boolean = { chosen -> chosen.size <= LyricsShare.MOST_LINES || videoOf(chosen) != null }
        when (val result = LyricsShare.toggle(picked.toList(), index, lines.map { it.text }, fits)) {
            is LyricsShare.Pick.Picked -> {
                picked.clear()
                picked.addAll(result.lines)
            }

            LyricsShare.Pick.Full -> Toaster.show(context, if (isSynced) mostForVideo else mostLines, Toast.LENGTH_SHORT)

            LyricsShare.Pick.Empty -> Unit
        }
    }

    LaunchedEffect(lyricsModel) {
        lines.clear()
        // Picks belong to the lyrics they were made in, and other lyrics end the picking. The same
        // ones coming back, as they do when the view is made anew, keep it; none yet is no change.
        if (lyricsModel != null && keep.pickedIn != lyricsModel) {
            picking = false
            picked.clear()
            keep.pickedIn = lyricsModel
        }
        lyricsModel?.let { model ->
            // What kind they are is asked of the lyrics in hand, here and in lyricsLines, and not
            // read from isSynced. That is the answer the view had when it started this, and these
            // can be other lyrics by the time it runs: two songs' lyrics coming between two
            // frames, synced ones then plain ones, had the plain ones taken for synced here, and
            // the app closed (#146, #148).
            lines.addAll(lyricsLines(model))
            if (model is SemanticLyrics.SyncedLyrics && lyricsFancy && model.text.fastAny { it.words != null }) {
                lyricRefreshRate = lyricsUpdateSpeed.toLrcRefreshMillis()
            } else {
                lyricRefreshRate = Speed.SLOW.toLrcRefreshMillis()
            }
        }
    }

    // Show in Latin letters: each line's Latin version (LyricsLatin), worked out once for the lyrics
    // on screen and off the main thread, so that scrolling only looks it up. It is kept with the
    // lyrics it was made from, so that none is shown under the next song's lines while theirs are
    // worked out. A translation in the file gets none: it is not what is sung.
    var latin by remember { mutableStateOf<Pair<SemanticLyrics, Map<String, String>>?>(null) }
    LaunchedEffect(lyricsModel, showLatin) {
        val model = lyricsModel
        val tools = latinTools()
        if (!showLatin || tools == null || model == null || isNoLyrics(model)) {
            latin = null
            return@LaunchedEffect
        }
        val sung = if (model is SemanticLyrics.SyncedLyrics) {
            model.text.filterNot { it.isTranslated }.map { it.text }
        } else {
            model.unsyncedText.map { it.first }
        }
        // With its flag, kana and hangul as they are said (LyricsLatin's asSaid).
        latin = model to withContext(Dispatchers.Default) { LyricsLatin.of(sung, tools, asSaid = Unreleased.LYRICS_LATIN_AS_SAID) }
    }
    val latinLines = latin?.takeIf { it.first === lyricsModel }?.second

    // Translate lyrics (Unreleased.LYRICS_TRANSLATE): the AI's translation of the lyrics on screen, asked only while
    // they are seen; null without the flag, the switch or a key (LyricsTranslateView). Where it shows under a line, a
    // translation that came in the file steps aside, so that a line never carries two.
    val translation = if (Unreleased.LYRICS_TRANSLATE) rememberLyricsTranslation(lyricsModel, mediaMetadata) else null
    val translatedLines = translation?.lines?.takeIf { it.isNotEmpty() }
    val translationFade: () -> Float = translation?.fade ?: NoTranslationFade
    var translateProviderOpen by remember { mutableStateOf(false) }

    val textColor = MaterialTheme.colorScheme.secondary
    val prevTextColor = MaterialTheme.colorScheme.primary
    val pickedColor = textColor.copy(alpha = 0.16f)
    val lineIndication = LocalIndication.current

    var currentLineIndex by remember {
        mutableIntStateOf(-1)
    }
    // Because LaunchedEffect has delay, which leads to inconsistent with current line color and scroll animation,
    // we use deferredCurrentLineIndex when user is scrolling
    var deferredCurrentLineIndex by rememberSaveable {
        mutableIntStateOf(0)
    }

    var lastPreviewTime by rememberSaveable {
        mutableLongStateOf(0L)
    }
    var isSeeking by remember {
        mutableStateOf(false)
    }
    // Where the lines are, as the lines read it: written only when it reaches a moment that changes
    // how one of them looks (LyricsMoments), so that between two of those nothing is composed. It
    // was written at every read, and every line on screen was composed again at each: eight times
    // a second, thirty word by word.
    var currentPos by remember { mutableLongStateOf(0L) }
    // Where the lines are at the frame being drawn, for a line lit word by word, which reads it
    // only as it draws.
    var drawnPos by remember { mutableLongStateOf(0L) }

    // Where the song is between two of the player's own readings (LyricsClock): what the line and
    // the lit word follow, so that they come on the frame they are sung on and not up to a quarter
    // of a second after. Started again whenever the song stops running on in real time or jumps,
    // and the loop below is woken to look at once.
    val clock = remember { LyricsClock() }
    val woken = remember { Channel<Unit>(Channel.CONFLATED) }
    fun restartClock(why: LyricsClock.Why = LyricsClock.Why.JUMP) {
        val player = playerConnection.player
        clock.restart(player.currentPosition, System.nanoTime(), player.isPlaying, player.playbackParameters.speed, why)
        woken.trySend(Unit)
    }
    DisposableEffect(playerConnection) {
        val player = playerConnection.player
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val why = when {
                    events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_MEDIA_ITEM_TRANSITION) -> LyricsClock.Why.JUMP
                    events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && !player.playWhenReady -> LyricsClock.Why.PAUSE
                    events.containsAny(
                        Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                    ) -> LyricsClock.Why.CHANGE
                    else -> return
                }
                restartClock(why)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    /** Where the lines are at [drawnAt]: the seek bar's place while it is dragged, else the song's by the clock, read anew, moved by the timing. */
    fun lyricsAt(drawnAt: Long, sliderPosition: Long?): Long {
        clock.read(playerConnection.player.currentPosition, System.nanoTime())
        return LyricsTiming.lyricsPosition(sliderPosition ?: clock.at(drawnAt), shiftNow)
    }

    // Every 125 ms, or with word-by-word karaoke every 33 ms by default and 16 ms at the fastest
    // setting, so this more than anything has to know when to stop. Composition is not disposed
    // when the screen goes off, and the player is often left open on the lyrics when the phone
    // goes into a pocket, so a bare LaunchedEffect here kept reading the player for as long as the
    // music played: 28,800 wakeups an hour at the slowest, over 100,000 at the default karaoke
    // speed, to highlight lines nobody could see. It is gated the same way as the mini player's
    // position poll, STARTED rather than RESUMED because the lyrics are still on screen behind a
    // dialog and should keep moving there.
    //
    // Paused, nothing moves, but the old loop still woke on every tick only to find that out and
    // go round again. It now waits on isPlaying instead, which costs nothing until playback
    // resumes. The .value check keeps that wait off the hot path, since first() subscribes to the
    // flow every time it is called. The tap-to-seek handler below writes currentLineIndex and
    // currentPos itself, so a tap while paused still moves the highlight at once.
    //
    // The read now comes before the delay rather than after it, so coming back from either of
    // those catches up at once: turning the screen back on shows the line being sung, not the one
    // that was playing when it went off. Reading straight away is safe because the effect above
    // that fills lines is keyed on the same lyricsModel, is launched first, and never suspends,
    // so lines is already full by the time this runs. That ordering matters: findCurrentLineIndex
    // throws on an empty list, and the old loop never had to care because it slept first.
    //
    // In the last moments before a line changes, and until the clock has caught one of the
    // player's wakes, it looks at every frame instead, and reads the song as it stands at that
    // frame (LyricsClock.wait), so that the line changes on the frame it is sung on. A pause, a
    // seek or a change of speed wakes it at once.
    val lifecycleOwner = LocalLifecycleOwner.current
    // Started again with each player connection: the app makes a new one every time it comes back
    // to the front and stops the old one listening. Kept on the old one, a song paused when the app
    // went away left this waiting for an old "playing" that never came, and the lines stood still
    // while the song played on, until the lyrics were closed and opened again.
    LaunchedEffect(lyricsModel, lifecycleOwner, playerConnection) {
        // Asked of the lyrics as they are now, as it is where the lines are filled: isSynced is
        // the view's answer from before this ran, and the cast that stood here would have closed
        // the app on plain lyrics come since, the same way. isSynced stays in the test, so that
        // the song is followed in no case where it was not before.
        val synced = lyricsModel as? SemanticLyrics.SyncedLyrics
        if (!isSynced || synced == null || synced.text.isEmpty()) {
            currentLineIndex = -1
            return@LaunchedEffect
        }
        // Once now, paused too, for the same reason the read below may come at once. Next on a
        // paused player brings the next song's lines up while the loop waits for the music, and
        // the last song's line number, past the end of shorter lyrics, closed the app at the next
        // touch on them.
        LyricsTiming.lyricsPosition(sliderPositionProvider() ?: playerConnection.player.currentPosition, shiftNow).let { at ->
            currentLineIndex = findCurrentLineIndex(lines, at)
            currentPos = at
            drawnPos = at
        }
        val moments = LyricsMoments(lines)
        /** One look at where the song is, for a frame drawn at [drawnAt]: what to show, and how long until the next. */
        fun follow(drawnAt: Long): Long {
            val sliderPosition = sliderPositionProvider()
            isSeeking = sliderPosition != null
            val at = lyricsAt(drawnAt, sliderPosition)
            currentLineIndex = findCurrentLineIndex(lines, at)
            if (moments.passed(at) != moments.passed(currentPos)) currentPos = at
            drawnPos = at
            return clock.wait(System.nanoTime(), moments.untilNext(at), sliderPosition != null, lyricRefreshRate)
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            restartClock()
            var byFrame = false
            while (isActive) {
                if (!playerConnection.isPlaying.value) {
                    // Where it stopped, once, then nothing until it plays again.
                    follow(System.nanoTime())
                    playerConnection.isPlaying.first { it }
                }
                val wait = if (byFrame) withFrameNanos { frame -> follow(frame) } else follow(System.nanoTime())
                byFrame = wait == 0L
                if (!byFrame) withTimeoutOrNull(wait) { woken.receive() }
            }
        }
    }

    // A move of the timing shows at once, paused too, where the loop above waits for the music.
    LaunchedEffect(shiftMs) {
        if (!isSynced || lines.isEmpty()) return@LaunchedEffect
        val at = lyricsAt(System.nanoTime(), sliderPositionProvider())
        currentLineIndex = findCurrentLineIndex(lines, at)
        currentPos = at
        drawnPos = at
        woken.trySend(Unit)
    }

    LaunchedEffect(isSeeking, lastPreviewTime) {
        if (isSeeking) {
            lastPreviewTime = 0L
        } else if (lastPreviewTime != 0L) {
            delay(LyricsPreviewTime)
            lastPreviewTime = 0L
        }
    }

    val lazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Look C: the lines under the one being sung follow it one after the other (LyricsCarry), and
    // the music is measured while the look is up, for the words' nod, as the Living blur has it measured.
    val carried = wordsLook == LyricsWordsLook.C && isSynced && lyricsFancy && !wordsHeld
    val carry = remember { LyricsCarry() }
    val levels = remember { FloatArray(MusicLevels.VALUES) }
    DisposableEffect(carried, playerConnection) {
        val tap = playerConnection.service.levelTap
        if (carried) tap.watch()
        onDispose { if (carried) tap.unwatch() }
    }

    // The blur is there only while the view follows the song: a scroll by hand clears it at its
    // first move, until the view goes back to the song's line, and so does picking lines.
    val blurFollows by remember { derivedStateOf { lastPreviewTime == 0L && !keep.picking } }
    val blurSteps by remember { derivedStateOf { LyricsBlur.steps(lines.map { it.isTranslated }) } }

    /** Opens the timing bar on [song], where its lyrics are now, when it is the song playing. */
    fun startTiming(song: String) {
        // The live song, not the one the lyrics menu was opened on, which it keeps. Tapped after
        // the next song began, this opened nothing, and the bar came up by itself when the old
        // song came back.
        if (song != playerConnection.mediaMetadata.value?.id) return
        timing.song = song
        timing.shiftMs = LyricsTiming.shiftOf(timingSaved, song)
        timing.open = true
    }

    /** Closes the timing bar, keeping where it left the song's lyrics. */
    fun stopTiming() {
        timing.open = false
        val song = timing.song ?: return
        val shift = timing.shiftMs
        // NonCancellable, as in rememberPreference: the view can be gone before the write is done.
        scope.launch(NonCancellable) { context.keepLyricsShift(song, shift) }
    }

    /** Lyrics picked anew for [song] start as they come: a move made for the old ones does not fit them. */
    fun forgetTiming(song: String) {
        if (timing.song == song) timing.shiftMs = 0L
        scope.launch(NonCancellable) { context.keepLyricsShift(song, 0L) }
    }

    // The bar's value is written once the slider rests: a process ended with the bar left open
    // keeps it, without a write for every step of a drag.
    LaunchedEffect(timing.song, timing.shiftMs) {
        val song = timing.song ?: return@LaunchedEffect
        val shift = timing.shiftMs
        if (LyricsTiming.shiftOf(timingSaved, song) == shift) return@LaunchedEffect
        delay(600)
        context.keepLyricsShift(song, shift)
    }

    // Another song coming up closes the bar on the one it was moving.
    LaunchedEffect(songId) {
        if (timing.open && timing.song != songId) stopTiming()
    }

    /**
     * Brings line [index] up from under the picking bar, where a long press near the foot of a
     * short view leaves it (a phone on its side, large text), so that the line just picked is seen.
     */
    fun keepClearOfBar(index: Int) {
        val layout = lazyListState.layoutInfo
        val line = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val lineFoot = line.offset + line.size - layout.viewportStartOffset
        val barTop = layout.viewportEndOffset - layout.viewportStartOffset -
            with(density) { (PickBarRoom + bottomPadding).toPx() }
        if (lineFoot > barTop) scope.launch { lazyListState.animateScrollBy(lineFoot - barTop) }
    }

    // A finger resting on the lines: the view does not start scrolling to the song's line under
    // it, which would take the line being pressed away from under the finger. Its scrolling is
    // also a glide that leaves touches alone (glideToItem), so that in a quick part of a song (a
    // line a second) a long press on a line starts picking, where one in four was lost.
    var fingerDown by remember { mutableStateOf(false) }
    // With "Follow the song" off, the lines are placed on the song's line once, when they come up,
    // and from then on stay where the listener leaves them. Once for each lyrics: [lines] is one
    // list for as long as the view is open, refilled in place, and remembered against it this was
    // never forgotten, so from the second song on the lines came up wherever the last ones were left.
    var placedOnce by remember(lyricsModel) { mutableStateOf(false) }

    LaunchedEffect(currentLineIndex, lastPreviewTime, picking, fingerDown, lyricsAutoScroll) {
        /**
         * Count number of new lines in a lyric
         */
        fun countNewLine(str: String) = str.count { it == '\n' }

        /**
         * Calculate the lyric offset Based on how many lines (\n chars)
         */
        fun calculateOffset() = with(density) {
            // Never past the lines: an index that is not theirs counts no new line.
            val text = lines.getOrNull(currentLineIndex)?.text.orEmpty()
            if (landscapeOffset) {
                16.dp.toPx().toInt() * countNewLine(text) // landscape sits higher by default
            } else {
                20.dp.toPx().toInt() * countNewLine(text)
            }
        }

        // Nothing moves under a finger, or while lines are picked. Once the finger is lifted, or
        // the picking ends, the song's line is scrolled to again.
        if (!isSynced || picking || fingerDown) return@LaunchedEffect
        // Placed already, and not to follow the song: the view stays where it is, and only the lit
        // line keeps up, the one lit while the seek bar is dragged too.
        if (!lyricsAutoScroll && placedOnce) {
            deferredCurrentLineIndex = currentLineIndex
            return@LaunchedEffect
        }
        if (currentLineIndex != -1) {
            deferredCurrentLineIndex = currentLineIndex
            if (lastPreviewTime == 0L) {
                // Only once it is made, as below. Counted while the last song's lines were still
                // being scrolled by hand, it was used up, and the next song's lyrics stayed where
                // the old ones had been left.
                placedOnce = true
                if (isSeeking) {
                    lazyListState.scrollToItem(
                        currentLineIndex,
                        with(density) { 36.dp.toPx().toInt() } + calculateOffset())
                } else {
                    lazyListState.glideToItem(
                        currentLineIndex,
                        with(density) { 36.dp.toPx().toInt() } + calculateOffset(),
                        carry.takeIf { carried })
                }
            }
        } else if (lastPreviewTime == 0L) {
            // Before the first line, as after a seek back into the song's opening: the view goes
            // back to where the first line will be sung, with no line lit, and follows the song
            // from there. It used to stay on the line it had last shown (reported 18 Oct 2026).
            // With "Follow the song" off this is the lines' one placement.
            placedOnce = true
            deferredCurrentLineIndex = -1
            if (isSeeking) {
                lazyListState.scrollToItem(0, with(density) { 36.dp.toPx().toInt() })
            } else {
                lazyListState.glideToItem(0, with(density) { 36.dp.toPx().toInt() }, carry.takeIf { carried })
            }
        }
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 12.dp)
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding = WindowInsets.systemBars
                .only(WindowInsetsSides.Top)
                .add(WindowInsets(top = maxHeight / 2, bottom = maxHeight / 2))
                .asPaddingValues(),
            modifier = Modifier
                // The lines scroll up under the status bar: clear there, and fading in under it,
                // where a line used to stand half lit behind the clock (seen on the Pixel 5, 5 Nov 2026).
                .fadingEdge(
                    top = lyricsFadeLength(maxHeight, smallWindow),
                    bottom = lyricsFadeLength(maxHeight, smallWindow),
                    topClear = WindowInsets.systemBars.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding(),
                )
                // Only watched, on the way in, and left for the lines and the list to act on.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        fingerDown = true
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            fingerDown = false
                        }
                    }
                }
                .nestedScroll(remember {
                    object : NestedScrollConnection {
                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource
                        ): Offset {
                            lastPreviewTime = System.currentTimeMillis()
                            return super.onPostScroll(consumed, available, source)
                        }

                        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                            lastPreviewTime = System.currentTimeMillis()
                            return super.onPostFling(consumed, available)
                        }
                    }
                })
        ) {
            val displayedCurrentLineIndex = if (isSeeking) deferredCurrentLineIndex else currentLineIndex

            if (lyricsModel == null) {
                item {
                    ShimmerHost {
                        repeat(10) {
                            Box(
                                contentAlignment = when (lyricsTextPosition) {
                                    LyricsPosition.LEFT -> Alignment.CenterStart
                                    LyricsPosition.CENTER -> Alignment.Center
                                    LyricsPosition.RIGHT -> Alignment.CenterEnd
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 4.dp)
                            ) {
                                TextPlaceholder()
                            }
                        }
                    }
                }
            } else if (!isNoLyrics(lyricsModel)) {
                val maxW = maxWidth - 48.dp
                val blurFontPx = with(density) { lyricsFontSize.sp.toPx() }
                itemsIndexed(
                    items = lines,
                    contentType = { _, _ -> LYRICS_LINE },
                ) { index, item ->
                    // A translation that came in the file steps aside where the AI's shows under the line it belongs
                    // to, and stays where the AI left that line as it was (LYRICS_TRANSLATE).
                    if (item.isTranslated && translatedLines != null) {
                        val sungAt = (index - 1 downTo 0).firstOrNull { !lines[it].isTranslated }
                        if (sungAt != null && LyricsTranslation.under(lines[sungAt].text, translatedLines) != null) return@itemsIndexed
                    }
                    var lyricFontSizeAdjusted = lyricsFontSize
                    if (item.speaker?.isBackground == true) {
                        lyricFontSizeAdjusted = (lyricFontSizeAdjusted * 0.75).toInt()
                    }
                    if (item.isTranslated) {
                        lyricFontSizeAdjusted = (lyricFontSizeAdjusted * 0.75).toInt()
                    }
                    // Its Latin version goes under it at the size of a translation's line.
                    val itemLatin = remember(item.text, item.isTranslated, latinLines) {
                        if (item.isTranslated) null else latinLines?.let { LyricsLatin.under(item.text, it) }
                    }
                    val latinSize = (lyricFontSizeAdjusted * 0.75).toInt()
                    // Its translation goes under it and its Latin version, at the same size (LYRICS_TRANSLATE).
                    val itemTranslation = remember(item.text, item.isTranslated, translatedLines) {
                        if (item.isTranslated) null else translatedLines?.let { LyricsTranslation.under(item.text, it)?.joinToString("\n") }
                    }

                    // Whether the song is in this line, and whether it is done with it. Worked out
                    // from where the lines are, but kept as those two alone, so that a line is
                    // composed again when one of them changes for it, and not for its neighbours.
                    val inLine by remember(item) { derivedStateOf { currentPos.toULong() in item.start..item.end + 100.toULong() } }
                    val doneWith by remember(item) { derivedStateOf { currentPos.toULong() > (item.end + 100.toULong()) } }

                    // Look C: the line being sung at full size and the others a little smaller.
                    val aroundSize = if (!carried) null else animateFloatAsState(
                        targetValue = if (index == displayedCurrentLineIndex || (index == displayedCurrentLineIndex + 1 && item.isTranslated)) 1f else LyricsWords.AROUND,
                        animationSpec = tween(LyricsWords.AROUND_MS),
                        label = "lyricsLineSize",
                    )
                    val isPicked = picking && index in picked
                    // Unsynced lines touch, so picked ones side by side are lit as one block.
                    val joinsAbove = isPicked && !isSynced && (index - 1) in picked
                    val joinsBelow = isPicked && !isSynced && (index + 1) in picked
                    val seeks = isSynced && lyricsClickable
                    // How far out of focus the line is (LyricsBlur): by its steps from the line
                    // being sung while the view follows the song, and not at all otherwise.
                    val lineBlur = if (blur == null) null else rememberLineBlur(
                        if (isSynced && lyricsAutoScroll && blurFollows) {
                            blur.radius(LyricsBlur.distance(blurSteps, index, displayedCurrentLineIndex), blurFontPx)
                        } else {
                            0f
                        }
                    )
                    Column(
                        horizontalAlignment = when (lyricsTextPosition) {
                            LyricsPosition.LEFT -> Alignment.Start
                            LyricsPosition.CENTER -> Alignment.CenterHorizontally
                            LyricsPosition.RIGHT -> Alignment.End
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (aroundSize == null) Modifier else Modifier.graphicsLayer {
                                    scaleX = aroundSize.value
                                    scaleY = aroundSize.value
                                    // From the side the lines are set on, where their text starts.
                                    val side = 24.dp.toPx() / size.width.coerceAtLeast(1f)
                                    transformOrigin = TransformOrigin(
                                        when (lyricsTextPosition) {
                                            LyricsPosition.LEFT -> side
                                            LyricsPosition.CENTER -> 0.5f
                                            LyricsPosition.RIGHT -> 1f - side
                                        },
                                        0.5f,
                                    )
                                    // A line under the one being sung follows the view a little later than the line above it.
                                    translationY = carry.lag(index - displayedCurrentLineIndex, carry.frame)
                                }
                            )
                            .padding(
                                start = 24.dp,
                                // Unsynced lines touch, with the room above and below them that the
                                // one block they were had.
                                top = when {
                                    !isSynced -> if (index == 0) 8.dp else 0.dp
                                    item.isTranslated -> 0.dp
                                    else -> 8.dp
                                },
                                end = 24.dp,
                                bottom = when {
                                    !isSynced -> if (index == lines.lastIndex) 8.dp else 0.dp
                                    item.isTranslated -> 16.dp
                                    else -> 8.dp
                                },
                            )
                            // A picked line is lit from behind, out past its edges, so that
                            // nothing moves when it is picked.
                            .drawBehind {
                                if (isPicked) {
                                    val sideways = 12.dp.toPx()
                                    val spill = (if (isSynced) 4.dp else 2.dp).toPx()
                                    val round = CornerRadius(12.dp.toPx())
                                    val top = if (joinsAbove) CornerRadius.Zero else round
                                    val bottom = if (joinsBelow) CornerRadius.Zero else round
                                    drawPath(
                                        Path().apply {
                                            addRoundRect(
                                                RoundRect(
                                                    left = -sideways,
                                                    top = if (joinsAbove) 0f else -spill,
                                                    right = size.width + sideways,
                                                    bottom = size.height + if (joinsBelow) 0f else spill,
                                                    topLeftCornerRadius = top,
                                                    topRightCornerRadius = top,
                                                    bottomRightCornerRadius = bottom,
                                                    bottomLeftCornerRadius = bottom,
                                                )
                                            )
                                        },
                                        color = pickedColor,
                                    )
                                }
                            }
                            // we allow clicking on blank lyrics, ignore item.isClickable
                            // A long press picks the line to share, on lyrics of any kind; while
                            // picking a tap does too, and does not seek.
                            .combinedClickable(
                                interactionSource = null,
                                indication = if (picking || seeks) lineIndication else null,
                                onLongClick = {
                                    if (!picking) {
                                        picked.clear()
                                        picking = true
                                    }
                                    pick(index)
                                    keepClearOfBar(index)
                                },
                                onClick = {
                                    if (picking) {
                                        pick(index)
                                    } else if (seeks) {
                                        playerConnection.player.seekTo(LyricsTiming.songPosition(item.start.toLong(), shiftNow))
                                        currentLineIndex = index
                                        currentPos = item.start.toLong()
                                        drawnPos = item.start.toLong()
                                        lastPreviewTime = 0L
                                        haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                    }
                                },
                            )
                    ) {
                        if (inLine && lyricsFancy && item.words != null && !wordsHeld && !picking) { // word by word
                            // The line's words with their times, each where it stands in its text: the line is
                            // lit from them where each word stands (#165), the app's own way or in the look being
                            // compared (LyricsWordsLook); and for C how far each nods, weighed against the music
                            // as the word starts.
                            val pieces = remember(item) { LyricsWords.pieces(item.text, item.words) }
                            val nods = remember(pieces, wordsLook) { if (wordsLook == LyricsWordsLook.C) FloatArray(pieces.size) { -1f } else null }

                            // Lit as the frames are drawn, at where the song is at each one: the line
                            // asks for every frame while it is being sung and the music plays. Started
                            // again with each player connection, as the lines' own clock above is.
                            LaunchedEffect(playerConnection, nods) {
                                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                    while (isActive) {
                                        if (!playerConnection.isPlaying.value) playerConnection.isPlaying.first { it }
                                        withFrameNanos { frame -> drawnPos = lyricsAt(frame, sliderPositionProvider()) }
                                        if (nods != null) LyricsWords.weigh(pieces, nods, drawnPos) {
                                            levels.takeIf { playerConnection.service.levelTap.now(it) }
                                        }
                                    }
                                }
                            }

                            if (pieces.isNotEmpty()) {
                                LyricsWordsLine(
                                    look = wordsLook,
                                    text = item.text,
                                    pieces = pieces,
                                    lineEndMs = item.end.toLong(),
                                    fontSize = lyricFontSizeAdjusted.sp,
                                    color = textColor,
                                    textAlign = when (lyricsTextPosition) {
                                        LyricsPosition.LEFT -> TextAlign.Left
                                        LyricsPosition.CENTER -> TextAlign.Center
                                        LyricsPosition.RIGHT -> TextAlign.Right
                                    },
                                    at = { drawnPos },
                                    weights = nods,
                                )
                            } else {
                                // No word of the line has its letters in the text: lit across the line by its
                                // time, in rows of its own, as before.
                                val style = LocalTextStyle.current.copy(
                                    fontSize = lyricsFontSize.sp,
                                    color = textColor,
                                    fontWeight = FontWeight.Bold
                                )
                                // Measured once for the line. It was measured again at every read of the
                                // song, a word at a time.
                                val textMeasurer = rememberTextMeasurer()
                                val lyricLines = remember(item, style, maxW, textMeasurer, density) {
                                    karaokeLines(item, splitTextToLines(item.text, style, maxW, textMeasurer, density))
                                }
                                lyricLines.forEach {
                                    HorizontalReveal(
                                        progress = { calculateLineProgress(it, drawnPos) },
                                        modifier = Modifier
                                    ) {
                                        Text(
                                            text = it.text,
                                            fontSize = lyricFontSizeAdjusted.sp,
                                            color = textColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            // The words are timed on the line itself; its Latin version is shown whole while it is sung.
                            itemLatin?.let { pairs ->
                                Text(
                                    text = pairs.mapNotNull { it.second }.joinToString("\n"),
                                    fontSize = latinSize.sp,
                                    color = textColor,
                                    textAlign = when (lyricsTextPosition) {
                                        LyricsPosition.LEFT -> TextAlign.Left
                                        LyricsPosition.CENTER -> TextAlign.Center
                                        LyricsPosition.RIGHT -> TextAlign.Right
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            // Its translation stays whole under it too.
                            itemTranslation?.let { translated ->
                                LyricsTranslationLine(
                                    text = translated,
                                    fontSize = latinSize.sp,
                                    color = textColor,
                                    textAlign = when (lyricsTextPosition) {
                                        LyricsPosition.LEFT -> TextAlign.Left
                                        LyricsPosition.CENTER -> TextAlign.Center
                                        LyricsPosition.RIGHT -> TextAlign.Right
                                    },
                                    dimmed = 1f,
                                    fade = translationFade,
                                )
                            }


                        } else { // regular
                            val isConsumed = doneWith
                            val isHighlighted =
                                ((index == displayedCurrentLineIndex || (index == displayedCurrentLineIndex + 1 && item.isTranslated)))
                            val lineColor = if (isConsumed && !isHighlighted) prevTextColor else textColor
                            val lineAlpha = if (picking) {
                                // The picked lines stand out from the rest, whichever is being sung.
                                if (isPicked) 1f else 0.45f
                            } else if (!isSynced || isHighlighted) {
                                1f
                            } else if (isConsumed) {
                                0.6f
                            } else {
                                0.5f
                            }
                            // The text as it was laid out, which a line out of focus is drawn from (LyricsBlur).
                            val laidOut = remember { Ref<TextLayoutResult>() }
                            Text(
                                text = remember(item.text, itemLatin, latinSize) { withLatin(item.text, itemLatin, latinSize) },
                                fontSize = lyricFontSizeAdjusted.sp,
                                color = lineColor,
                                textAlign = when (lyricsTextPosition) {
                                    LyricsPosition.LEFT -> TextAlign.Left
                                    LyricsPosition.CENTER -> TextAlign.Center
                                    LyricsPosition.RIGHT -> TextAlign.Right
                                },
                                fontWeight = FontWeight.Bold,
                                onTextLayout = { result -> laidOut.value = result },
                                // Without the blur's trial, the line behind its dimming, as ever.
                                modifier = if (lineBlur == null) {
                                    Modifier.alpha(lineAlpha)
                                } else {
                                    Modifier.lyricsLineBlur({ lineBlur.value }, lineAlpha, lineColor) { laidOut.value }
                                }
                            )
                            itemTranslation?.let { translated ->
                                LyricsTranslationLine(
                                    text = translated,
                                    fontSize = latinSize.sp,
                                    color = lineColor,
                                    textAlign = when (lyricsTextPosition) {
                                        LyricsPosition.LEFT -> TextAlign.Left
                                        LyricsPosition.CENTER -> TextAlign.Center
                                        LyricsPosition.RIGHT -> TextAlign.Right
                                    },
                                    dimmed = lineAlpha,
                                    fade = translationFade,
                                )
                            }
                        }
                    }
                }
                // Unison's credit, under the last line: its licence asks for it wherever its lyrics show.
                // After the lines, so each line keeps its place in the list.
                if (credit != null && lines.isNotEmpty()) {
                    item(contentType = "credit") {
                        LyricsCreditLine(
                            credit = credit,
                            color = textColor.copy(alpha = 0.6f),
                            fontSize = (lyricsFontSize * 0.6f).sp,
                            textAlign = when (lyricsTextPosition) {
                                LyricsPosition.LEFT -> TextAlign.Left
                                LyricsPosition.CENTER -> TextAlign.Center
                                LyricsPosition.RIGHT -> TextAlign.Right
                            },
                        )
                    }
                }
            }
        }

        if (isNoLyrics(lyricsModel)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (onNoLyricsClick != null) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onNoLyricsClick
                            )
                        } else Modifier
                    )
            ) {
                Text(
                    // A source says the song has no words: say so, where the others say none were found.
                    text = stringResource(
                        if (lyricsModel == instrumentalLyric && Unreleased.INSTRUMENTAL_LINE) R.string.lyrics_instrumental else R.string.lyrics_not_found
                    ),
                    fontSize = lyricsFontSize.sp,
                    color = textColor,
                    textAlign = when (lyricsTextPosition) {
                        LyricsPosition.LEFT -> TextAlign.Left
                        LyricsPosition.CENTER -> TextAlign.Center
                        LyricsPosition.RIGHT -> TextAlign.Right
                    },
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                )
            }
        }

        mediaMetadata?.let { mediaMetadata ->
            // While lines are picked the view's own two buttons give way to the bar that shares
            // them: neither closing the lyrics nor their menu is what anybody picking lines is after.
            // The timing bar takes their place the same way while the lyrics are being moved.
            if (picking) LyricsPickBar(
                picked = picked.size,
                videoMs = pickedVideoMs,
                onCancel = ::stopPicking,
                onShare = {
                    // The lines' own song, not one that started since (lyricsSongDetails).
                    cardSong = lyricsSongDetails?.takeIf { it.id == lyricsSong } ?: mediaMetadata
                    cardVideo = videoOf(picked)
                    cardLines = LyricsShare.pickedLines(lines.map { it.text }, picked)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 12.dp, bottom = bottomPadding)
            ) else if (timingOpen) LyricsTimingBar(
                shiftMs = shiftMs,
                onShift = { timing.shiftMs = it },
                onDone = ::stopTiming,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 12.dp, bottom = bottomPadding)
            ) else Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = bottomPadding)
            ) {
                // Translate lyrics' button, left of the two below, which keep their place (LYRICS_TRANSLATE).
                if (translation != null) LyricsTranslateButton(translation, textColor)
                IconButton(
                    onClick = {
                        haptic.tapTick()
                        onShowLyricsChange(false)
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.toggle_lyrics),
                        tint = textColor
                    )
                }
                IconButton(
                    onClick = {
                        haptic.tapTick()
                        menuState.show {
                            LyricsMenu(
                                lyricsProvider = {
                                    withContext(Dispatchers.IO) {
                                        var dbLyric = playerConnection.service.database.lyrics(mediaMetadata.id).first()

                                        // eye bleach to try to load local file for editor
                                        if (dbLyric == null && mediaMetadata.localPath != null) {
                                            (LrcUtils.loadLyricsFile(File(mediaMetadata.localPath)) ?: TagLyrics.read(mediaMetadata.localPath))?.let {
                                                dbLyric = LyricsEntity(mediaMetadata.id, it)
                                            }
                                        }

                                        dbLyric
                                    }
                                },
                                mediaMetadataProvider = { mediaMetadata },
                                onRefreshRequest = {
                                    lyricsModel = it
                                    lyricsSong = mediaMetadata.id
                                },
                                onDismiss = menuState::dismiss,
                                shownLines = {
                                    lines.map { it.text }.takeIf { lyricsModel != null && !isNoLyrics(lyricsModel) }
                                },
                                onPickLines = {
                                    picked.clear()
                                    picking = true
                                },
                                picksForVideo = isSynced,
                                onAdjustTiming = if (isSynced && lyricsSong == mediaMetadata.id) ({ startTiming(mediaMetadata.id) }) else null,
                                onOtherLyrics = ::forgetTiming,
                                onTranslateAgain = translation?.again,
                            )
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = stringResource(R.string.options),
                        tint = textColor
                    )
                }
            }

            // Why the translation did not come, over the foot of the lyrics and clear of the buttons (LYRICS_TRANSLATE).
            val translateFailure = translation?.failure
            if (translation != null && translateFailure != null && !picking && !timingOpen) {
                LyricsTranslateNote(
                    failure = translateFailure,
                    keyless = translation.keyless,
                    onProvider = { translateProviderOpen = true },
                    onRetry = translation.retry,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomPadding + 48.dp),
                )
            }
            if (translateProviderOpen) LyricsTranslateProviderDialog(onDismiss = { translateProviderOpen = false })

            cardLines?.let { chosen ->
                LyricsCardDialog(
                    lines = chosen,
                    song = cardSong ?: mediaMetadata,
                    video = cardVideo,
                    onDismiss = {
                        cardLines = null
                        cardVideo = null
                    },
                    onShared = {
                        cardLines = null
                        cardVideo = null
                        stopPicking()
                    },
                )
            }
        }
    }

    // Both step aside while the queue sheet over the lyrics takes Back. Its handler is there from
    // the moment the player opens, so these, put in place later, came first: one Back with the
    // queue up closed the timing bar hidden under it, and the queue stayed.
    val queueTakesBack = LocalQueueSheet.current?.takesBack == true
    // Back closes the timing bar too, composed before the picking's so that picking started over
    // the bar ends first.
    if (timingOpen) BackHandler(enabled = !queueTakesBack, onBack = ::stopTiming)
    // Back stops the picking before it closes anything. Composed only while picking, which makes it
    // the newest, so it comes before the player sheet's own.
    if (picking) BackHandler(enabled = !queueTakesBack, onBack = ::stopPicking)
}

/**
 * [content] twice, the second over the first and lit from the start up to [progress] of its width.
 *
 * [progress] is asked as the line is drawn, at each frame while it is being sung. It used to be a
 * number eased to over 100 ms, which had the lit words a tenth of a second behind the song on top
 * of the time it took to read the song.
 */
@Composable
fun HorizontalReveal(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    backgroundAlpha: Float = 0.5f,
    rtl: Boolean = false,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier.padding(start = 1.dp)) {
        Box(modifier = Modifier.alpha(backgroundAlpha)) {
            content()
        }

        Box(
            modifier = Modifier
                .graphicsLayer {
                    clip = true
                    shape = RectangleShape
                }
                .drawWithContent {
                    val clipWidth = size.width * progress().coerceIn(0f, 1f)
                    val left = if (!rtl) 0f else size.width - clipWidth
                    val right = if (!rtl) clipWidth else size.width
                    clipRect(left, 0f, right, size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            content()
        }
    }
}

/**
 * The lines the view shows for [lyrics]: synced lyrics' own, and for plain ones a line each with
 * no times, as synced lyrics have, so that one can be picked to share. Those stand with no room
 * between them in the view, and read as the one block they were.
 *
 * Which of the two they are is asked of the lyrics themselves. "Lyrics not found" is plain lyrics
 * too (LyricsEntity.uninitializedLyric).
 */
internal fun lyricsLines(lyrics: SemanticLyrics): List<LyricLine> = when (lyrics) {
    is SemanticLyrics.SyncedLyrics -> lyrics.text
    is SemanticLyrics.UnsyncedLyrics -> lyrics.unsyncedText.map { (text, _) ->
        LyricLine(text, 0L.toULong(), 0L.toULong(), null, null, false)
    }
}

/**
 * [item] cut into the lines [split] gives, each with its own words and times, for lighting word by
 * word one line after the other.
 *
 * Only for a line none of whose words has its letters in its text: every other line lit word by
 * word is lit where each word stands (LyricsWords.place). The words are handed to the lines here by
 * counting spaces, which a word timed as two syllables throws off (#165).
 */
internal fun karaokeLines(item: LyricLine, split: List<String>): List<LyricLine> {
    val lyricLines = ArrayList<LyricLine>()
    val itemWords = item.words
    if (split.size > 1 && itemWords != null) {
        var from = 0
        for (i in split) {
            // Two throws lived here, and the coerce on the old subList
            // call only looked like it covered them.
            //
            // `from = to` took the uncoerced value, so once the wrapped
            // lines held more words than the timing data does, from walked
            // past words.size and the next subList threw fromIndex > size.
            // Word counts disagree easily: splitTextToLines wraps on
            // rendered width, and one timed word can carry punctuation or
            // an elision that the split counts as two.
            //
            // And when the coerce did bite, it produced an empty slice,
            // whose first() and last() then threw NoSuchElementException.
            // A line with no timing left is still a line worth showing, so
            // it keeps the parent's range rather than being dropped.
            val to = (from + i.split(' ').size).coerceAtMost(itemWords.size)
            val words: MutableList<SemanticLyrics.Word> =
                if (from < to) itemWords.subList(from, to)
                else mutableListOf()
            lyricLines.add(
                if (words.isEmpty()) {
                    item.copy(text = i, words = mutableListOf())
                } else {
                    item.copy(
                        text = i,
                        start = words.first().timeRange.start,
                        end = words.last().timeRange.endInclusive,
                        words = words
                    )
                }
            )
            from = to
        }
    } else {
        lyricLines.add(item)
    }
    return lyricLines
}

/**
 * [text] in lines no wider than [maxWidth] in [style], a word at a time, as the lines lit word by
 * word are laid out. Not composable: the caller keeps the answer for the line (remember), where it
 * was worked out again at every read of the song.
 */
fun splitTextToLines(
    text: String,
    style: TextStyle,
    maxWidth: Dp,
    textMeasurer: TextMeasurer,
    density: Density,
): List<String> {
    val words = text.split(" ")
    val lines = mutableListOf<String>()
    var currentLine = ""

    for (word in words) {
        val tentativeLine = if (currentLine.isEmpty()) word else "$currentLine $word"
        val tentativeWidth = with(density) {
            textMeasurer.measure(
                tentativeLine, style,
            ).size.width.toDp()
        }

        if (tentativeWidth < maxWidth) {
            currentLine = tentativeLine
        } else {
            lines.add(currentLine)
            currentLine = word
        }
    }

    if (currentLine.isNotEmpty()) {
        lines.add(currentLine)
    }

    return lines
}

/**
 * [text] as the lyrics view shows it: as it is, or with each of its lines' Latin version under it
 * in [latin] (LyricsLatin.under), smaller, as a translation's line is.
 */
private fun withLatin(text: String, latin: List<Pair<String, String?>>?, latinSize: Int): AnnotatedString {
    if (latin == null) return AnnotatedString(text)
    return buildAnnotatedString {
        latin.forEachIndexed { i, (line, inLatin) ->
            if (i > 0) append('\n')
            append(line)
            if (inLatin != null) {
                append('\n')
                withStyle(SpanStyle(fontSize = latinSize.sp)) { append(inLatin) }
            }
        }
    }
}

/**
 * Get current position in lyric line list
 */
fun findCurrentLineIndex(lines: List<LyricLine>, position: Long): Int {
    for (index in lines.indices) {
        if (lines[index].start > (position).toUInt()) {
            return if (index > 0 && lines[index - 1].isTranslated) index - 2 else index - 1
        }
    }
    return if (lines[lines.lastIndex].isTranslated) lines.lastIndex - 1 else lines.lastIndex
}

/**
 * How far across [line] to light at [currentPositionMs], from 0 to 1: a share counted in words, the
 * same share for every word whatever its length. Only for a line whose words cannot be placed in its
 * text (karaokeLines); every other line lit word by word is lit where each word stands (LyricsWords),
 * since this share lit words not sung yet and fell short of words sung (#165).
 */
fun calculateLineProgress(line: LyricLine, currentPositionMs: Long): Float {
    val words = line.words
    val startMs = line.start.toLong()
    val endMs = line.end.toLong()

    // by line if no words are available
    if (words.isNullOrEmpty()) {
        return when {
            currentPositionMs < startMs -> 0f
            currentPositionMs > endMs -> 1f // add buffer so lyric line animation completes
            else -> (currentPositionMs - startMs).toFloat() / (endMs - startMs).toFloat()
        }
    }

    // progress based on words
    val currentMs = currentPositionMs.toULong()
    var completedWords = 0
    var partialProgress = 0f

    return when {
        currentPositionMs < startMs -> 0f
        currentPositionMs > endMs -> 1f // add buffer so lyric line animation completes
        else -> {
            for (i in words.indices) {
                val word = words[i]
                val start = word.timeRange.first
                val end = word.timeRange.last

                if (currentMs < start) {
                    break // we're before this word
                } else if (currentMs in word.timeRange) {
                    val wordDuration = (end - start).coerceAtLeast(1u).toFloat()
                    partialProgress = (currentMs - start).toFloat() / wordDuration
                    completedWords = i
                    break
                } else {
                    completedWords++
                }
            }

            val totalWords = words.size.toFloat()
            var progress = (completedWords + partialProgress) / totalWords
            progress.coerceIn(0f, 1f)
        }
    }
}

const val animateScrollDuration = 300L

/** What the picking bar takes at the foot of the lyrics view: its own height and a little room over it. */
private val PickBarRoom = 64.dp

/** The kind of item a line of the lyrics is, so the view reuses one line's composition for the next. */
private const val LYRICS_LINE = "line"
val LyricsPreviewTime = 7.seconds

/**
 * The lines being picked to share, and the picture or video of them waiting to be sent, with the
 * lyrics they were picked in: kept outside the lyrics view, which the player makes anew when it
 * turns between its upright and its sideways layout, so that a turn of the phone keeps them.
 */
class LyricsPicking : ViewModel() {
    var picking by mutableStateOf(false)
    val picked = mutableStateListOf<Int>()
    var pickedIn: SemanticLyrics? = null
    var cardLines by mutableStateOf<List<String>?>(null)
    var cardVideo by mutableStateOf<LyricsVideoPlan.Clip?>(null)
    var cardSong by mutableStateOf<MediaMetadata?>(null)
}

/**
 * The lyrics timing bar, kept outside the lyrics view like [LyricsPicking] so that a turn of the
 * phone keeps it open: whether it is, and the song it last moved with how far, which leads over
 * the setting until another song is moved.
 */
class LyricsTimingEdit : ViewModel() {
    var open by mutableStateOf(false)
    var song by mutableStateOf<String?>(null)
    var shiftMs by mutableLongStateOf(0L)
}

/** Keeps [shiftMs] as [song]'s lyrics timing, read and written in one edit so that no other song's is lost. */
private suspend fun Context.keepLyricsShift(song: String, shiftMs: Long) {
    dataStore.edit { it[LyricsTimingKey] = LyricsTiming.withShift(it[LyricsTimingKey].orEmpty(), song, shiftMs) }
}

/**
 * Scrolls to item [index], [offset] pixels past its top, on the spring animateScrollToItem uses,
 * but by handing the list each step itself. A list that scrolls under its own power takes the
 * next touch on it for a drag that stops the scroll, and the line under the finger never hears of
 * it; one moved this way is never scrolling, so a touch is a touch on what it lands on. An item
 * that is not laid out is jumped to.
 */
private suspend fun LazyListState.glideToItem(index: Int, offset: Int, carry: LyricsCarry? = null) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        scrollToItem(index, offset)
        return
    }
    var moved = 0f
    if (carry == null) {
        animate(0f, (item.offset + offset).toFloat(), animationSpec = spring()) { value, _ ->
            moved += dispatchRawDelta(value - moved)
        }
        return
    }
    // Look C: each step is told to [carry], which holds the lines under the sung one back by it for a moment.
    try {
        animate(0f, (item.offset + offset).toFloat(), animationSpec = spring()) { value, _ ->
            val by = dispatchRawDelta(value - moved)
            moved += by
            carry.moved(System.nanoTime(), by)
        }
    } finally {
        // Those lines are still on their way once the view has arrived, or was stopped on its way.
        withContext(NonCancellable) {
            while (carry.busy(System.nanoTime())) withFrameNanos { carry.moved(System.nanoTime(), 0f) }
        }
    }
}

/**
 * How far the lyrics fade out at the top and bottom of a view [height] tall.
 *
 * 64dp. In the small player ([smallWindow]: a keypad phone or a floating window) never more than
 * a quarter of the height: in the 100dp or so it has for lyrics, two full fades met in the middle
 * and left every line faded out. Everywhere else it stays 64dp whatever the height, since an
 * ordinary phone's lyrics view can be as short as 200dp with some player settings.
 */
internal fun lyricsFadeLength(height: Dp, smallWindow: Boolean): Dp =
    if (smallWindow) minOf(64.dp, height / 4) else 64.dp

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.mix

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.LineBreak
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.MixPlaylistsKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.mix.edit.SongPair
import com.dd3boh.outertune.mix.edit.TransitionSpec
import com.dd3boh.outertune.mix.RegionKind
import com.dd3boh.outertune.mix.auto.SongEnd
import com.dd3boh.outertune.mix.pill.AnalysedPlanner
import com.dd3boh.outertune.mix.pill.HeardChanges
import com.dd3boh.outertune.mix.pill.MixRowLine
import com.dd3boh.outertune.mix.pill.PairPlanner
import com.dd3boh.outertune.mix.pill.Pill
import com.dd3boh.outertune.mix.pill.PillSong
import com.dd3boh.outertune.mix.pill.Pills
import com.dd3boh.outertune.mix.pill.PlainReason
import com.dd3boh.outertune.playback.automix.AutomixPace
import com.dd3boh.outertune.playback.automix.AutomixSchedule
import com.dd3boh.outertune.playback.automix.MixStores
import com.dd3boh.outertune.playback.automix.MixSwitches
import com.dd3boh.outertune.ui.component.ExplainButton
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where the title column of a song row starts (ListItem in Items.kt: the row's 8 dp, the
 * thumbnail's 6 dp each side, the title's own 6 dp): a pill begins there, under the song it leaves.
 */
private val PillStart = 8.dp + 6.dp + ListThumbnailSize + 6.dp + 6.dp

/** A library song as a pill's side. Its length is in seconds, and 0 or less while not known. */
fun Song.pillSong() = PillSong(id, song.albumId ?: album?.id, if (song.duration > 0) song.duration * 1000L else -1)

/** Whether [playlistId]'s Mix switch is on. Off for every playlist until switched on. */
@Composable
fun rememberMixOn(playlistId: String?): Boolean {
    val on by rememberPreference(MixPlaylistsKey, defaultValue = emptySet())
    return MixSwitches.isOn(on, playlistId)
}

/**
 * What keeps every change plain right now, from the player and the settings (MusicService.mixBlocker).
 * Some of it moves with no event to follow (a sleep timer, casting), so it is looked at again every
 * two seconds while the page is shown; the page draws again only when the answer changes.
 */
@Composable
fun rememberMixBlocker(): PlainReason? {
    val playerConnection = LocalPlayerConnection.current ?: return null
    val repeat by playerConnection.repeatMode.collectAsState()
    var blocker by remember { mutableStateOf(playerConnection.service.mixBlocker()) }
    LaunchedEffect(repeat) {
        while (true) {
            blocker = playerConnection.service.mixBlocker()
            delay(2_000)
        }
    }
    return blocker
}

/** Every saved change, by its pair, read again whenever one is saved or forgotten. */
@Composable
fun rememberSavedTransitions(): Map<SongPair, TransitionSpec> {
    val context = LocalContext.current
    val changes by MixStores.changes.collectAsState()
    val saved by produceState(emptyMap<SongPair, TransitionSpec>(), changes) {
        value = withContext(Dispatchers.IO) {
            runCatching { MixStores.transitions(context).all().associateBy { it.pair } }.getOrDefault(emptyMap())
        }
    }
    return saved
}

/**
 * Auto for each pair of [songs] in their order, as far as it is known: what Auto did when the
 * change was last heard (MixStores.heard), or else Auto's own pick from what the analysis cache
 * holds of the first song's end and the second song's opening. A pair neither heard nor analysed
 * says Auto: nothing is read ahead only to fill a pill. Worked out off the main thread, again
 * whenever a change is heard, saved or analysed.
 */
@Composable
fun rememberMixPlanner(songs: List<PillSong>): PairPlanner {
    val context = LocalContext.current
    val changes by MixStores.changes.collectAsState()
    val planner by produceState<PairPlanner>(PairPlanner.NOT_YET, changes, songs) {
        value = withContext(Dispatchers.IO) {
            val heard = MixStores.heard(context)
            val cache = MixStores.analysis(context)
            val fixes = runCatching { MixStores.beatFixes(context).all() }.getOrDefault(emptyMap())
            val albums = songs.associate { it.id to it.albumId }
            val tails = HashMap<String, SongEnd?>()
            val heads = HashMap<String, SongEnd?>()
            fun tail(id: String) = tails.getOrPut(id) { cache.get(id, RegionKind.TAIL) }
            fun head(id: String) = heads.getOrPut(id) { cache.get(id, RegionKind.HEAD) }
            val pairs = songs.zipWithNext { a, b -> SongPair(a.id, b.id) }
            val choices = AnalysedPlanner.plan(pairs, ::tail, ::head, { fixes[it] }, { albums[it] })
            // This phone's pace as playback keeps it, as playback reads it: a saved change it cannot
            // hold in time plays plain, and its pill says so.
            val pace = AutomixPace.read(context.filesDir) ?: AutomixPace()
            val tailEnds = tails.mapNotNull { (id, end) -> end?.let { id to it } }.toMap()
            PacedPlanner(AnalysedPlanner(HeardPlanner(heard, changes), choices, tailEnds), pace) { id -> tailEnds[id]?.songMs }
        }
    }
    return planner
}

/**
 * [planner] on this phone's [pace]: a saved change whose end the phone cannot hold in time
 * ([AutomixSchedule.savedLead], as playback decides it) is said "too far for this phone". The
 * song's length is taken as analysed ([lengthOf], to the ms, as playback and the editor have it)
 * where its end was, the playlist's whole seconds otherwise: a change the editor placed just inside
 * the limit read as too far on a length a fraction of a second longer.
 */
internal class PacedPlanner(
    private val planner: PairPlanner,
    private val pace: AutomixPace,
    private val lengthOf: (String) -> Double? = { null },
) : PairPlanner by planner {
    override fun heldInTime(spec: TransitionSpec, aDurationMs: Long): Boolean {
        val length = lengthOf(spec.a.song)?.takeIf { it > 0 } ?: aDurationMs.takeIf { it > 0 }?.toDouble() ?: return true
        return AutomixSchedule.savedLead(spec, length, pace)?.fits != false
    }
}

/** The memory as it stood at one count of [MixStores.changes]: a new value each time, so what shows it draws again. */
private data class HeardPlanner(val heard: HeardChanges, val version: Int) : PairPlanner by heard

/**
 * The playlist menu's "Mix: on" or "Mix: off" (DESIGN.md 2.4): whether the switch is on, and what
 * flips it. The menu closes as it is tapped, so the write must not end with the menu.
 */
@Composable
fun rememberMixMenuSwitch(playlistId: String): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on = rememberMixOn(playlistId)
    return on to { scope.launch(NonCancellable) { MixSwitches.set(context, playlistId, !on) } }
}

/**
 * The Mix row of a library playlist, under Play and Shuffle (DESIGN.md 2.4): the switch, and one
 * grey line under it saying what Mix is doing here. Only with Unreleased.AUTOMIX_EDITOR and two
 * songs or more, and off until it is switched on.
 */
@Composable
fun MixRow(
    playlistId: String,
    songCount: Int,
    modifier: Modifier = Modifier,
) {
    if (!Unreleased.AUTOMIX_EDITOR || songCount < 2) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val on = rememberMixOn(playlistId)
    val playingHere = playerConnection.service.mixPlaylistId.collectAsState().value == playlistId
    val shuffled by playerConnection.shuffleModeEnabled.collectAsState()
    val blocker = rememberMixBlocker()
    val line = MixRowLine.of(on = on, shuffled = shuffled && playingHere, blocker = blocker)
    val title = stringResource(R.string.mix)

    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                // The whole row is the switch, as in the settings; the (i) keeps its own touch.
                .toggleable(value = on, role = Role.Switch) { wanted ->
                    scope.launch(NonCancellable) { MixSwitches.set(context, playlistId, wanted) }
                }
                .padding(vertical = 8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mix),
                contentDescription = null,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(MixWords.rowLine(line)),
                    // Even lines where it takes two: in a tablet's header column (HeaderTop) its last word stood alone,
                    // "set." (3 Dec 2026).
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExplainButton(title = title, body = stringResource(R.string.mix_explain))
            Spacer(Modifier.width(4.dp))
            Switch(checked = on, onCheckedChange = null)
        }
        val settings = (line as? MixRowLine.Blocked)?.let { MixWords.blockedSetting(it.reason) }
        if (settings != null) {
            TextButton(
                onClick = { MixWords.openSetting(settings) },
                // Under the line's words: the icon and its gap before them.
                modifier = Modifier.padding(start = 32.dp),
            ) {
                Text(stringResource(R.string.settings))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * The line under a song of a Mix playlist, naming the change into the next song (DESIGN.md 2.4,
 * 2.5). A tap opens the editor on that pair; a long press offers the editor, Back to Auto and a
 * plain change, headed by the two songs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MixPillLine(
    from: PillSong,
    to: PillSong,
    fromTitle: String,
    toTitle: String,
    saved: TransitionSpec?,
    blocker: PlainReason?,
    planner: PairPlanner,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val pair = SongPair(from.id, to.id)
    val pill = Pills.of(from, to, saved, blocker, planner)
    val described = MixWords.described(pill, fromTitle, toTitle)
    var menu by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .padding(start = PillStart),
    ) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .height(24.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClickLabel = stringResource(R.string.mix_edit_transition),
                        onClick = { navController.openMixEditor(pair) },
                        onLongClickLabel = stringResource(R.string.options),
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menu = true
                        },
                    )
                    // Said once, whole: both songs and the move, not the pill's words a second time.
                    .clearAndSetSemantics { contentDescription = described }
                    .padding(horizontal = 10.dp),
            ) {
                if (pill.edited) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = MixWords.text(pill),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Text(
                    text = stringResource(R.string.mix_pair, fromTitle, toTitle),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.mix_edit_transition)) },
                    onClick = {
                        menu = false
                        navController.openMixEditor(pair)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.mix_back_to_auto)) },
                    enabled = saved != null,
                    onClick = {
                        menu = false
                        MixStores.changeTransitions(scope, context, failed = { Toaster.show(context, R.string.error_unknown, Toast.LENGTH_LONG) }) { it.delete(pair) }
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.mix_plain_for_these)) },
                    enabled = saved?.plain != true && from.id != to.id,
                    onClick = {
                        menu = false
                        MixStores.changeTransitions(scope, context, failed = { Toaster.show(context, R.string.error_unknown, Toast.LENGTH_LONG) }) {
                            it.put(Pills.plainSpec(pair, saved))
                        }
                    },
                )
            }
        }
    }
}

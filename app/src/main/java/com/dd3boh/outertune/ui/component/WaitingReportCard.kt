/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.PlayerConnection
import com.dd3boh.outertune.playback.Recovery
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.ui.player.playerErrorReport
import com.dd3boh.outertune.utils.PlayItAgain
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.UpdateFirst
import com.dd3boh.outertune.utils.WaitingReport
import com.dd3boh.outertune.utils.WaitingReports
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The first open after an update, for a report kept on Update (Unreleased.UPDATE_FIRST): "Your report from 0.13.5 is
 * waiting. Does it still happen in 0.14?" Yes opens Report a problem with it under this version's report, which files
 * only on a tap on Send. No deletes it and sends nothing, not even a count. A playback report whose log names its song
 * has Play it again first, which checks it by playing it ([playItAgain]); any other has Show me when its steps name a
 * screen, which goes back there and asks "Still happening?" in a bar ([UpdateFirstHost]). Nothing shows without such a
 * report.
 */
@Composable
fun WaitingReportCardIfAny(modifier: Modifier = Modifier) {
    if (!Unreleased.UPDATE_FIRST) return
    val context = LocalContext.current
    val connection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val check by CheckAgain.state.collectAsState()
    // In a listening room a play is the room's (its host's, or a guest's who controls it): no song played for a check.
    val inRoom = connection?.service?.together?.collectAsState()?.value != null
    var waiting by remember { mutableStateOf<WaitingReport?>(null) }
    var reporting by remember { mutableStateOf(false) }
    // Read again whenever a check ends: Play it again may have found it fixed, or sent it with the error it met.
    LaunchedEffect(check) {
        waiting = withContext(Dispatchers.IO) { WaitingReports.read(context) }
            ?.takeIf { WaitingReports.askNow(it, BuildConfig.VERSION_CODE) }
    }
    val report = waiting ?: return
    val how = UpdateFirst.checkFor(report)
    // Show me's bar is asking the same question: the card steps aside until it is answered, one question on screen.
    if (check is CheckAgain.Asking) return
    NoteCard(
        icon = Icons.Rounded.Update,
        title = stringResource(R.string.update_first_waiting, report.versionName, BuildConfig.VERSION_NAME),
        body = stringResource(if (how == UpdateFirst.Check.PlayAgain) R.string.update_first_play_again_body else R.string.update_first_waiting_body),
        modifier = modifier,
    ) {
        // Once: while the song plays again, its answer is on the way.
        if (how == UpdateFirst.Check.PlayAgain && connection != null && !inRoom && check !is CheckAgain.Replaying) {
            NoteButton(stringResource(R.string.update_first_play_again)) { playItAgain(report, connection, database, context) }
        }
        // Back to where it happened, or its page named, and the bar asks there.
        if (how is UpdateFirst.Check.ShowMe && check !is CheckAgain.Asking) {
            NoteButton(stringResource(R.string.update_first_show_me)) { CheckAgain.state.value = CheckAgain.Asking(report, how.where) }
        }
        NoteButton(stringResource(R.string.update_first_yes)) { reporting = true }
        NoteButton(stringResource(R.string.update_first_no)) {
            WaitingReports.forget(context)
            CheckAgain.state.value = null
            waiting = null
            Toaster.show(context, R.string.update_first_fixed, Toast.LENGTH_SHORT)
        }
    }
    if (reporting) ProblemReportDialog(
        onDismiss = {
            reporting = false
            // Sent: the report went with it, and the card with it, and a check under way (Show me's bar, Play it again)
            // with them. Closed without sending: the question stays.
            if (WaitingReports.read(context) == null) {
                waiting = null
                CheckAgain.state.value = null
            }
        },
        waiting = report,
    )
}

/**
 * The checks after an update that outlive Home's card (Unreleased.UPDATE_FIRST): a song played again for a kept playback
 * report and what it came to, and Show me's bar. In memory only: the kept report itself is WaitingReports', and a check
 * ends with the app.
 */
object CheckAgain {
    sealed interface State {
        val report: WaitingReport
    }

    /**
     * Show me: back to [where] (once, [went] then), and a bar over every page asks "Still happening?" until it is answered
     * ([UpdateFirstHost]).
     */
    data class Asking(override val report: WaitingReport, val where: UpdateFirst.Where, val went: Boolean = false) : State

    /** Play it again: the song plays from just before where it failed, and is looked at ([PlayItAgain.Watch]). */
    data class Replaying(override val report: WaitingReport) : State

    /** It failed the same way: Report a problem opens with both errors ([UpdateFirstHost]), and sends only on a tap. */
    data class StillFails(override val report: WaitingReport, val error: PlayerErrorReport) : State

    val state = MutableStateFlow<State?>(null)
}

/**
 * Play it again for [report] (Unreleased.UPDATE_FIRST): its song from just before where it failed, looked at until it
 * fails the same way (Report a problem opens with both errors, sent only on a tap), plays 15 s past that point ("It plays
 * now. Nothing was sent.", and the kept report is forgotten), or fails another way or is left (nothing is said, and the
 * question stays on Home). In the player connection's scope, so a turned phone or another page does not end it.
 */
internal fun playItAgain(report: WaitingReport, connection: PlayerConnection, database: MusicDatabase, context: Context) {
    val plan = PlayItAgain.planOf(report) ?: return
    if (CheckAgain.state.value is CheckAgain.Replaying || connection.service.together.value != null) return
    val replaying = CheckAgain.Replaying(report)
    CheckAgain.state.value = replaying
    val app = context.applicationContext
    connection.scope.launch {
        // The song's own row first, as the library knows it; YouTube's answer when the phone kept none.
        val song = withContext(Dispatchers.IO) {
            runCatching { database.song(plan.songId).first()?.toMediaMetadata() }.getOrNull()
                ?: YouTube.queue(listOf(plan.songId)).getOrNull()?.firstOrNull { it.id == plan.songId }?.toMediaMetadata()
        }
        if (song == null) {
            Toaster.show(app, R.string.update_first_play_again_failed, Toast.LENGTH_LONG)
            if (CheckAgain.state.value === replaying) CheckAgain.state.value = null
            return@launch
        }
        val began = SystemClock.elapsedRealtime()
        val watch = PlayItAgain.Watch(plan)
        val player = connection.player
        // An error the player meets between two looks: skip on error may have moved on by the next one.
        var met: PlaybackException? = null
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                met = error
                watch.failed(signatureOf(error))
            }
        }
        player.addListener(listener)
        try {
            connection.playQueue(
                ListQueue(title = song.title, items = listOf(song), position = plan.startMs),
                // From just before the point (QueueStart reads the list's position on a resuming start); the top for 0.
                shouldResume = plan.startMs > 0,
                // A check, not a song picked anywhere: nothing for the recommendations to learn from where it began.
                origin = PlayOrigin.UNKNOWN,
            )
            while (true) {
                delay(PlayItAgain.LOOK_MS)
                // Answered on Home meanwhile (No, it's fixed): nothing more to find.
                if (CheckAgain.state.value !== replaying) return@launch
                val error = player.playerError?.takeIf { it.timestampMs >= began }
                val verdict = watch.see(
                    song = player.currentMediaItem?.mediaId,
                    positionMs = player.currentPosition,
                    duration = player.duration.takeIf { it > 0 },
                    error = error?.let(::signatureOf),
                    paused = !player.playWhenReady,
                    sinceMs = SystemClock.elapsedRealtime() - began,
                )
                if (verdict == PlayItAgain.Verdict.WAIT) continue
                // Sent from Home's Yes while it played, or answered there: nothing is left to say about it.
                val kept = withContext(Dispatchers.IO) { WaitingReports.read(app) }
                if (CheckAgain.state.value !== replaying) return@launch
                if (kept == null) {
                    CheckAgain.state.value = null
                    return@launch
                }
                when (verdict) {
                    PlayItAgain.Verdict.WAIT -> Unit
                    PlayItAgain.Verdict.STILL_FAILS -> {
                        // The error it stopped on, or the one it skipped past.
                        CheckAgain.state.value = (error ?: met)?.let { CheckAgain.StillFails(report, playerErrorReport(it, plan.songId)) }
                    }
                    PlayItAgain.Verdict.PLAYS_NOW -> {
                        withContext(Dispatchers.IO) { WaitingReports.forget(app) }
                        Toaster.show(app, R.string.update_first_plays_now, Toast.LENGTH_LONG)
                        CheckAgain.state.value = null
                    }
                    PlayItAgain.Verdict.OTHER_ERROR, PlayItAgain.Verdict.LEFT -> CheckAgain.state.value = null
                }
                return@launch
            }
        } finally {
            player.removeListener(listener)
        }
    }
}

/** A player error as Play it again compares it: its code's name and the HTTP status ([UpdateFirst.playbackSignature]). */
private fun signatureOf(error: PlaybackException) = UpdateFirst.playbackSignature(error.errorCodeName, Recovery.status(error))

/**
 * What the checks after an update show wherever the app is (Unreleased.UPDATE_FIRST), drawn by the activity over every
 * page and the player: Show me's way back ([onGo] a page by its route, [onOpenPlayer] the player) and its bar, "Still
 * happening?", where the app's messages stand ([modifier]); and Report a problem with both errors when Play it again
 * failed the same way.
 */
@Composable
fun UpdateFirstHost(onGo: (String) -> Unit, onOpenPlayer: () -> Unit, modifier: Modifier = Modifier) {
    if (!Unreleased.UPDATE_FIRST) return
    val context = LocalContext.current
    val check by CheckAgain.state.collectAsState()
    // Show me, once: back to the page, or the player opened. A page with an id is only named, in the bar.
    LaunchedEffect(check) {
        val asking = check as? CheckAgain.Asking ?: return@LaunchedEffect
        if (asking.went) return@LaunchedEffect
        when (val where = asking.where) {
            is UpdateFirst.Where.Screen -> onGo(where.route)
            UpdateFirst.Where.Player -> onOpenPlayer()
            is UpdateFirst.Where.Named -> Unit
        }
        CheckAgain.state.value = asking.copy(went = true)
    }
    var reporting by remember { mutableStateOf<WaitingReport?>(null) }
    val asking = check as? CheckAgain.Asking
    // The last one asked, so the bar leaves with its words on it.
    var shown by remember { mutableStateOf(asking) }
    if (asking != null) shown = asking
    AnimatedVisibility(
        visible = asking != null && reporting == null,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = fadeOut(),
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
    ) {
        shown?.let { bar ->
            StillHappeningBar(
                page = (bar.where as? UpdateFirst.Where.Named)?.page,
                // Report a problem with the kept report under this one, sent only on a tap on Send.
                onYes = { reporting = bar.report },
                onNo = {
                    WaitingReports.forget(context)
                    CheckAgain.state.value = null
                    Toaster.show(context, R.string.update_first_fixed, Toast.LENGTH_SHORT)
                },
            )
        }
    }
    reporting?.let { report ->
        ProblemReportDialog(
            // Sent, or closed: the bar's question is answered either way; one not sent still waits on Home.
            onDismiss = {
                reporting = null
                if (CheckAgain.state.value is CheckAgain.Asking) CheckAgain.state.value = null
            },
            waiting = report,
        )
    }
    (check as? CheckAgain.StillFails)?.let { fails ->
        ProblemReportDialog(
            onDismiss = { CheckAgain.state.value = null },
            playerError = fails.error,
            waiting = fails.report,
            playedAgain = true,
        )
    }
}

/** "Still happening?", with the page it was on when that one can't be gone back to, and the two answers. */
@Composable
private fun StillHappeningBar(page: UpdateFirst.Page?, onYes: () -> Unit, onNo: () -> Unit) {
    val answer = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)
    Snackbar(
        actionOnNewLine = true,
        action = {
            Row {
                TextButton(onClick = onYes, colors = answer) { Text(stringResource(R.string.update_first_yes)) }
                TextButton(onClick = onNo, colors = answer) { Text(stringResource(R.string.update_first_no)) }
            }
        },
    ) {
        // Said by TalkBack as it comes.
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(R.string.update_first_still_happening), style = MaterialTheme.typography.titleSmall)
            if (page != null) Text(stringResource(pageWords(page)), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The page a problem was on, named: its id was never kept. */
internal fun pageWords(page: UpdateFirst.Page): Int = when (page) {
    UpdateFirst.Page.ALBUM -> R.string.update_first_was_album
    UpdateFirst.Page.ARTIST -> R.string.update_first_was_artist
    UpdateFirst.Page.PLAYLIST -> R.string.update_first_was_playlist
}

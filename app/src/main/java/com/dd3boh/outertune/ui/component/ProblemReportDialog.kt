/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import android.content.ClipData
import android.content.ClipboardManager
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.os.SystemClock
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import android.util.Log
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.rememberCoroutineScope
import com.dd3boh.outertune.utils.ReportRelay
import com.dd3boh.outertune.utils.ReportWay
import com.dd3boh.outertune.utils.rememberEnumPreference
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.dd3boh.outertune.utils.BuiltInKeys
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Links
import com.dd3boh.outertune.constants.ReportWayKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.PlayHealth
import com.dd3boh.outertune.playback.StopReasons
import com.dd3boh.outertune.testerlock.TesterLock
import com.dd3boh.outertune.utils.PhoneState
import com.dd3boh.outertune.utils.ProblemLog
import com.dd3boh.outertune.utils.ReportExtras
import com.dd3boh.outertune.utils.ReportSettings
import com.dd3boh.outertune.utils.ReportTrail
import com.dd3boh.outertune.utils.RunLogs
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.installedFrom
import com.dd3boh.outertune.utils.scanners.ScanCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.dd3boh.outertune.utils.Toaster
import androidx.compose.material.icons.rounded.Update
import com.dd3boh.outertune.constants.LastVersionCodeKey
import com.dd3boh.outertune.constants.LastVersionKey
import com.dd3boh.outertune.utils.InstallSource
import com.dd3boh.outertune.utils.UpdateChecker
import com.dd3boh.outertune.utils.UpdateFirst
import com.dd3boh.outertune.utils.WaitingReport
import com.dd3boh.outertune.utils.WaitingReports
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.utils.installSource

/** GitHub turns down a very long address, and what led up to the fault is what the form is for. */
private const val FORM_LOG_LIMIT = 5000

/**
 * The whole link to the bug form at most. Signed out of GitHub, the form sends you to its sign-in page with the
 * whole link escaped once more inside it. Measured on 27 Oct 2026: a link of 4,851 characters still opens; 5,081
 * gets "Whoops, something went wrong!" from the sign-in page; from about 5,500 GitHub drops the link and the form
 * comes up empty after signing in. 6,000, right for someone signed in (26 Oct), failed in both ways.
 */
internal const val FORM_LINK_LIMIT = 4500

/**
 * The sign-in address at most, which holds the form's link escaped a second time (ProblemLog.signInLength). Signed out
 * of GitHub, the sign-in page answers 500 from about 6,900 (measured 15 Nov 2026 with filler links: 6,805 opens, 7,061
 * fails); a log full of spaces and colons reaches that with a link of 4,430, well under FORM_LINK_LIMIT. 6,600 keeps a margin.
 */
internal const val FORM_SIGN_IN_LIMIT = 6600

/** What happened, as typed, in the form's link at most: the rest of the link is the log's. */
internal const val FORM_WHAT_LIMIT = 1000

/** Logs listed before "Show older": this run's and the three before it. */
private const val FIRST_SHOWN = 4

/**
 * One log to choose from: this run's, read from the phone's log as the page opens, or an earlier
 * run's, read from its file ([RunLogs]). Only this run's carries the stops nobody asked for: they
 * are dated, and they outlive the run they ended. Where the app came from is asked once for all
 * of them: Android keeps only the latest install's.
 */
/** The forms in .github/ISSUE_TEMPLATE the report opens: everyone's, and the testers' own. */
private const val BUG_FORM = "bug_report.yml"
private const val TESTER_FORM = "tester_report.yml"
// The ids of the "What happened" box in each form: .github/ISSUE_TEMPLATE/*.yml.
private const val BUG_WHAT_KEY = "what-happens"
private const val TESTER_WHAT_KEY = "what"

private class LogChoice(
    val run: RunLogs.Run?,
    val excerpt: ProblemLog.Excerpt,
    val stops: List<String>,
    val installedFrom: String,
    val phoneNow: String,
    val playback: String? = null,
    /** What the last local scan did with the files it found ([ScanCount]): this run's only, its numbers are kept in memory. */
    val scan: String? = null,
    /** The settings that bear on the problem and the steps before it ([ReportExtras]): empty and null without Unreleased.REPORT_PLUS. */
    val settings: List<String> = emptyList(),
    val trail: String? = null,
    /** A build for testers names the tester who sends the report: their number, never their code. Null in every other build. */
    val testerNumber: Int? = null,
    /** The newest run in which something went wrong ([latestProblemFirst]): listed first, picked, and marked. */
    val latestProblem: Boolean = false,
    /**
     * The newest run in which something went wrong, when it is from an older build than the one installed: listed
     * after "Now", not picked, and marked as from an older version ([reportOrder]).
     */
    val olderProblem: Boolean = false,
) {
    val version: String get() = run?.versionName ?: BuildConfig.VERSION_NAME
    val build: String get() = run?.build ?: ProblemLog.build()
    val hasExtras: Boolean get() = settings.isNotEmpty() || trail != null
    fun report(): String = ProblemLog.report(
        excerpt, build = build, installedFrom = installedFrom, phoneNow = phoneNow, playback = playback, stops = stops, started = run?.started,
        testerNumber = testerNumber,
        scan = scan, settings = settings, trail = trail,
    )
}

/**
 * The player's error, opened from its error screen: [lines] for the report's heading (the error, the
 * client the stream came from, what each client answered), the error in [full] for its end, and the
 * issue's [title] when it is sent. For update first's Play it again (Unreleased.UPDATE_FIRST), in memory
 * only: the song the error was on ([songId]), kept with the report only when its log names it already,
 * and the error's [code] by name and [httpStatus], which a play after the update is compared by.
 */
class PlayerErrorReport(
    val lines: List<String>,
    val full: String,
    val title: String,
    val songId: String? = null,
    val code: String? = null,
    val httpStatus: Int? = null,
)

/**
 * The last thing that went wrong, as the app noted it, to copy or to take to the bug form.
 *
 * Opened from About. The log is read when this opens and shown before anything is done with it:
 * it names the songs that were playing, and the person decides whether it leaves the phone. See
 * [ProblemLog]. With [Unreleased.PREVIOUS_LOGS], the earlier runs the app kept are listed above it,
 * the newest first and picked, so a fault from before an update can be sent too.
 */
@Composable
fun ProblemReportDialog(
    onDismiss: () -> Unit,
    /**
     * Opened from the player's error screen (7 Nov 2026: whoever meets an error there can send it
     * in a tap): this run's report carries it, and the issue is named after it.
     */
    playerError: PlayerErrorReport? = null,
    /**
     * The report kept on Update before the last update (Unreleased.UPDATE_FIRST), opened from Home's question after
     * the person said it still happens: it goes under this one, which says so on its first line, and goes once sent.
     */
    waiting: WaitingReport? = null,
    /** Opened because Play it again failed the same way after the update: the page says so on top. */
    playedAgain: Boolean = false,
) {
    val context = LocalContext.current
    // Where the song stopped on the error this page was opened from, as it opens: Play it again starts just before it.
    val connection = LocalPlayerConnection.current
    val failedAt = remember(playerError) {
        playerError?.songId?.let { id -> connection?.player?.takeIf { it.currentMediaItem?.mediaId == id }?.currentPosition }
    }
    // Update first: the newest version, asked of intertune.app once as the page opens (Mel's yes of 11 Dec 2026), and
    // the one the update check stored. Not for a report filed after an update: that one has been updated.
    var newerKnown by remember { mutableStateOf<Pair<Int, String>?>(null) }
    // The report kept on Update by this version, when Android then refused the update: the card says why.
    var refused by remember { mutableStateOf<WaitingReport?>(null) }
    val fromFdroid = remember { context.installSource() == InstallSource.F_DROID }
    LaunchedEffect(Unit) {
        if (!Unreleased.UPDATE_FIRST || waiting != null) return@LaunchedEffect
        if (!UpdateFirst.ownBuild(BuildConfig.BUILD_TYPE, BuiltInKeys.official)) return@LaunchedEffect
        refused = withContext(Dispatchers.IO) { WaitingReports.read(context) }
            ?.takeIf { it.versionCode == BuildConfig.VERSION_CODE && it.refused != null }
        val asked = runCatching { UpdateChecker(context.applicationContext).newestForReport() }.getOrNull()
        val stored = runCatching {
            context.dataStore.get(LastVersionCodeKey, -1) to context.dataStore.get(LastVersionKey, "")
        }.getOrNull()
        newerKnown = UpdateFirst.newer(listOf(asked?.let { it.versionCode to it.versionName }, stored), BuildConfig.VERSION_CODE)
    }
    var choices by remember { mutableStateOf<List<LogChoice>?>(null) }
    var picked by rememberSaveable { mutableIntStateOf(0) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        choices = withContext(Dispatchers.IO) {
            // This run's file when one is kept: the phone's log may have turned over since the start.
            val lines = (if (Unreleased.PREVIOUS_LOGS) RunLogs.now() else null) ?: ProblemLog.read()
            val installedFrom = context.installedFrom()
            // The connection and the battery as they are now, asked once: an earlier run's own are in its lines.
            val phoneNow = PhoneState.read(context).describe()
            // How playback has gone since the app started: this run's only, see PlayHealth.
            val playback = PlayHealth.thisRun.describe(SystemClock.elapsedRealtime())
            // Whoever sends a report from a build for testers: their number, for every run listed, since it is the sender's.
            val tester = TesterLock.testerNumber(context)
            // What the last local scan did with the files it found: this run's only, see ScanCount (#413).
            val scan = ScanCount.last?.describe()
            // The settings that bear on the problem and the steps before it: this run's steps only, an earlier run's are gone.
            val plus = Unreleased.REPORT_PLUS
            val prefs = context.dataStore.current
            val at = System.currentTimeMillis()
            val facts = { area: ReportSettings.Area -> reportFacts(context, area) }
            val excerptNow = ProblemLog.excerpt(lines)
            val extrasNow = if (plus) ReportExtras.forLog(lines, excerptNow, prefs, ReportTrail.thisRun, at, facts) else null
            val now = LogChoice(
                null, excerptNow, StopReasons.read(context), installedFrom, phoneNow, playback,
                scan = scan, testerNumber = tester, settings = extrasNow?.settings.orEmpty(), trail = extrasNow?.steps,
            )
            val earlier = if (Unreleased.PREVIOUS_LOGS) {
                RunLogs.earlier(context).map {
                    val run = RunLogs.read(it)
                    val excerpt = ProblemLog.excerpt(run)
                    val extras = if (plus) ReportExtras.forLog(run, excerpt, prefs, null, at, facts) else null
                    LogChoice(it, excerpt, emptyList(), installedFrom, phoneNow, testerNumber = tester, settings = extras?.settings.orEmpty())
                }
            } else emptyList()
            // The newest run in which something went wrong comes first and is the one picked: a
            // report sent right after the app was opened again showed a run with nothing in it
            // (#97, 7 Nov 2026), while the fault was in the run before. Only when it is of the build
            // installed: a fault of an older build is not what a report from this one is about, and
            // went out stamped with the old version (15 Nov 2026). Then "Now" stays picked, and the
            // older fault is listed after it, marked.
            val order = reportOrder(listOf(now) + earlier, { it.excerpt.faultAt != null }, { it.version == BuildConfig.VERSION_NAME })
            order.items.mapIndexed { i, c -> if (i == order.marked) c.marked(order.older) else c }
        }
    }
    val all = choices
    val choice = all?.getOrNull(picked)
    val found = choice?.excerpt
    // The player's error goes with this run's report only: an earlier run's log is not where it happened.
    val withPlayer = playerError != null && choice != null && choice.run == null
    val baseText = remember(choice, playerError) {
        choice?.report()?.let { if (withPlayer) ProblemLog.withPlayerError(it, playerError!!.lines, playerError.full) else it }
    }
    val faultLine = found?.faultAt?.let { found.lines.getOrNull(it) }
    val newer = newerKnown
    val updateCard = baseText != null && waiting == null && UpdateFirst.showCard(
        Unreleased.UPDATE_FIRST, UpdateFirst.ownBuild(BuildConfig.BUILD_TYPE, BuiltInKeys.official), newer,
        UpdateFirst.aboutUpdate(faultLine?.tag, baseText),
    )
    // What is shown is what goes: marked as not updated under the card, or with the report from before the update under it.
    val refusal = refused?.refused?.let { name -> UpdateFirst.Refusal.entries.firstOrNull { it.name == name } }
    val text = remember(baseText, updateCard, newer, waiting, refused) {
        val kept = refused
        when {
            baseText == null -> null
            waiting != null -> UpdateFirst.afterUpdate(baseText, waiting.text, waiting.versionName, BuildConfig.VERSION_NAME)
            updateCard && newer != null && kept != null && refusal != null -> UpdateFirst.refusedReport(
                baseText, kept.text, kept.versionName, UpdateFirst.refusedLine(newer.second, refusal, kept.refusedWhy),
            )
            updateCard && newer != null -> UpdateFirst.marked(baseText, UpdateFirst.notUpdatedLine(newer.second, fromFdroid))
            else -> baseText
        }
    }
    val saveAndUpdate = {
        val kind = if (withPlayer) UpdateFirst.Kind.PLAYBACK else UpdateFirst.Kind.OTHER
        val first = if (withPlayer) playerError?.title else faultLine?.let { "${it.tag}: ${it.message}" }
        val kept = baseText.orEmpty()
        val player = playerError?.takeIf { withPlayer }
        // Play it again's song, only when the report's own log names it already: nothing new is kept for it.
        val song = player?.songId?.takeIf { UpdateFirst.namesSong(kept, it) }
        WaitingReports.save(
            context,
            WaitingReport(
                text = kept,
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                at = System.currentTimeMillis(),
                kind = kind,
                // A playback error by its code and HTTP status, as a play after the update is compared.
                signature = player?.code?.let { UpdateFirst.playbackSignature(it, player.httpStatus) }
                    ?: UpdateFirst.signature(kind, kept, first),
                newerName = newer?.second.orEmpty(),
                songId = song,
                atMs = song?.let { failedAt },
            ),
        )
        openUpdate(context, fromFdroid)
        onDismiss()
    }

    // Send to InterTune (Unreleased.REPORT_RELAY): the report goes to intertune.app, which files the issue
    // and gives back its link (ReportRelay). A fork keeps Copy only (FORKS.md).
    val relay = Unreleased.REPORT_RELAY && BuiltInKeys.official
    // Anonymous, or with the person's GitHub account: the way picked last time comes up first (ReportWayKey).
    var way by rememberEnumPreference(ReportWayKey, ReportWay.ANONYMOUS)
    val withGitHub = relay && way == ReportWay.GITHUB
    // What happened and how to reach them, kept until a report is sent: see ReportDraft.
    val words = rememberReportWords()
    var sending by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<ReportRelay.Outcome?>(null) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    // A failed send says so at the top, and the page goes there: the box under which it stood was out of sight.
    LaunchedEffect(outcome) { if (outcome is ReportRelay.Outcome.Failed) scroll.animateScrollTo(0) }
    // The report kept before the update went with this one: it is not asked about again.
    LaunchedEffect(outcome) {
        if ((waiting != null || refused != null) && (outcome is ReportRelay.Outcome.Sent || outcome == ReportRelay.Outcome.Held)) {
            withContext(Dispatchers.IO) { WaitingReports.forget(context) }
        }
    }
    when (val done = outcome) {
        is ReportRelay.Outcome.Sent -> return SentDialog(done, onDismiss)
        ReportRelay.Outcome.Held -> return HeldDialog(onDismiss)
        // The site holds a crash as known only from the crash page ("Crash: " titles); here, only held.
        is ReportRelay.Outcome.Known -> return HeldDialog(onDismiss)
        else -> Unit
    }

    val openForm: () -> Unit = {
        // The form's own boxes, by their ids in .github/ISSUE_TEMPLATE: a tester's report goes to
        // the testers' short form with their number in it, every other one to the bug form.
        val tester = choice?.testerNumber
        val form = "${Links.ISSUES}/new".toUri().buildUpon()
            .appendQueryParameter("template", if (tester != null) TESTER_FORM else BUG_FORM)
            .appendQueryParameter("build", choice?.build ?: ProblemLog.build())
            .apply { if (tester != null) appendQueryParameter("tester", tester.toString()) }
            .appendQueryParameter("device", ProblemLog.device())
            // What they typed above, into the form's own box for it: the testers' form names it what,
            // the bug form what-happens (ReportWayTest reads both files).
            .apply { if (relay && words.what.isNotBlank()) appendQueryParameter(if (tester != null) TESTER_WHAT_KEY else BUG_WHAT_KEY, words.what.trim().take(FORM_WHAT_LIMIT)) }
            .build()
        // The log as much as the link holds: see FORM_LINK_LIMIT.
        val room = FORM_LINK_LIMIT - form.toString().length - "&logs=".length
        // The same link escaped again, as the sign-in page holds it: see FORM_SIGN_IN_LIMIT.
        val signInRoom = FORM_SIGN_IN_LIMIT - ProblemLog.SIGN_IN_ADDRESS - ProblemLog.signInLengthOfLink("$form&logs=")
        val uri = form.buildUpon()
            .appendQueryParameter("logs", ProblemLog.fittedForLink(text.orEmpty(), room, FORM_LOG_LIMIT, signInRoom))
            .build()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.problem_report_title)) },
        text = {
            // One scroll for the words, the list and the log together, so the buttons stay on a
            // short screen. The log's long lines scroll sideways by themselves.
            Column(Modifier.verticalScroll(scroll)) {
                (outcome as? ReportRelay.Outcome.Failed)?.let {
                    SendFailedNote(it)
                    Spacer(Modifier.height(12.dp))
                }
                if (updateCard && newer != null) {
                    UpdateFirstCard(newer.second, fromFdroid, refusal, onUpdate = saveAndUpdate)
                    Spacer(Modifier.height(12.dp))
                }
                if (waiting != null) {
                    Text(
                        if (playedAgain) stringResource(R.string.update_first_still_fails, BuildConfig.VERSION_NAME, waiting.versionName)
                        else stringResource(R.string.update_first_old_under, waiting.versionName)
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    stringResource(
                        when {
                            found == null -> R.string.problem_report_reading
                            withPlayer -> R.string.problem_report_player
                            found.lines.isEmpty() -> if (choice?.run == null) R.string.problem_report_empty else R.string.problem_report_nothing_then
                            found.faultAt == null -> if (choice?.run == null) R.string.problem_report_none else R.string.problem_report_none_then
                            else -> R.string.problem_report_found
                        }
                    )
                )
                if (choice?.hasExtras == true) {
                    Spacer(Modifier.height(8.dp))
                    // The steps are this run's; a run before it, or a quiet one, has its settings only.
                    Text(stringResource(if (choice.trail != null) R.string.problem_report_extras else R.string.problem_report_extras_settings))
                }
                // From the player's error the report is that error's: no list of earlier runs to choose among.
                if (all != null && all.size > 1 && playerError == null) {
                    Spacer(Modifier.height(12.dp))
                    LogList(all, picked, showAll, onPick = { picked = it }, onShowAll = { showAll = true })
                }
                if (relay && text != null && words.back) {
                    Spacer(Modifier.height(12.dp))
                    ReportWayChoice(way, onPick = { way = it })
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = words.what,
                        onValueChange = words::typeWhat,
                        label = { Text(stringResource(R.string.problem_report_what)) },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // GitHub knows who files there: the way to reach someone is for anonymous reports only.
                    if (!withGitHub) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = words.contact,
                            onValueChange = words::typeContact,
                            label = { Text(stringResource(R.string.problem_report_contact)) },
                            placeholder = { Text(stringResource(R.string.problem_report_contact_hint)) },
                            supportingText = { Text(stringResource(R.string.problem_report_contact_note)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        // A send that failed says so on its own line: on the contact box it read as if
                        // that box were wrong (7 Nov 2026), when the site had turned the build away.
                        if (outcome is ReportRelay.Outcome.Failed) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.problem_report_send_failed),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                if (text != null && (found?.lines?.isNotEmpty() == true || choice?.hasExtras == true || withPlayer)) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                    if (Unreleased.REPORT_FILE) ShareReportFile(text)
                }
            }
        },
        confirmButton = {
            if (withGitHub) Button(enabled = text != null, onClick = openForm) {
                Text(stringResource(R.string.problem_report_form))
            }
            else if (relay) Button(
                enabled = text != null && !sending,
                onClick = {
                    sending = true
                    scope.launch {
                        val result = ReportRelay.send(
                            build = choice?.build ?: ProblemLog.build(),
                            device = ProblemLog.device(),
                            report = text.orEmpty(),
                            title = (if (withPlayer) playerError?.title else null) ?: ReportRelay.title(found) ?: words.what.lineSequence().firstOrNull()?.trim(),
                            contact = words.contact,
                            what = words.what,
                        )
                        if (result is ReportRelay.Outcome.Failed) Log.w("ProblemReport", "Not sent: ${result.why}")
                        // Filed, or kept by the site for a look: the words went with it.
                        else words.sent()
                        outcome = result
                        sending = false
                    }
                },
            ) {
                if (sending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                // Under the update card, one tap away: the report says it was not updated. F-Droid's copy sends as usual, marked.
                else Text(stringResource(if (updateCard && !fromFdroid) R.string.update_first_send_anyway else R.string.problem_report_send))
            }
            // A fork's reports are its own: no form on InterTune's tracker (FORKS.md). Copy stays.
            else if (BuiltInKeys.official) TextButton(enabled = text != null, onClick = openForm) {
                Text(stringResource(R.string.problem_report_form))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = text != null,
                    onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("InterTune log", text.orEmpty()))
                        // Android 13 and later show their own confirmation for every copy.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toaster.show(context, R.string.problem_report_copied, Toast.LENGTH_SHORT)
                        }
                    }
                ) { Text(stringResource(R.string.problem_report_copy)) }
                if (!relay) TextButton(onClick = onDismiss) { Text(stringResource(R.string.problem_report_close)) }
            }
        },
    )
}

/**
 * Anonymous or with GitHub, for Report a problem and the crash page: two segments, and under them one
 * line on what the picked way means. The pick is kept by the caller (ReportWayKey).
 */
@Composable
internal fun ReportWayChoice(way: ReportWay, onPick: (ReportWay) -> Unit) {
    Column {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ReportWay.entries.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = way == option,
                    onClick = { onPick(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, ReportWay.entries.size),
                ) {
                    Text(
                        stringResource(if (option == ReportWay.ANONYMOUS) R.string.report_way_anonymous else R.string.report_way_github),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(if (way == ReportWay.ANONYMOUS) R.string.report_way_anonymous_note else R.string.report_way_github_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The words for a failed send: why it failed and what to do about it ([ReportRelay.reason]). */
internal fun failedText(reason: ReportRelay.Reason): Int = when (reason) {
    ReportRelay.Reason.BUILD -> R.string.problem_report_failed_build
    ReportRelay.Reason.NETWORK -> R.string.problem_report_failed_network
    ReportRelay.Reason.BUSY -> R.string.problem_report_failed_busy
    ReportRelay.Reason.TOO_LONG -> R.string.problem_report_failed_long
    ReportRelay.Reason.SITE -> R.string.problem_report_failed_site
    ReportRelay.Reason.OTHER -> R.string.problem_report_send_failed
}

/** A send that did not go: the reason and the fix, in the error colour, at the top where it is seen. */
@Composable
internal fun SendFailedNote(failed: ReportRelay.Outcome.Failed) {
    Text(
        stringResource(failedText(ReportRelay.reason(failed.why))),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** After Send to InterTune: the issue's number and its link, which anyone can follow without an account. */
@Composable
internal fun SentDialog(sent: ReportRelay.Outcome.Sent, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
        title = { Text(stringResource(R.string.problem_report_sent, sent.number)) },
        text = {
            Column {
                Text(stringResource(R.string.problem_report_sent_body))
                Spacer(Modifier.height(12.dp))
                Text(sent.url.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, sent.url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                onDismiss()
            }) { Text(stringResource(R.string.problem_report_open_issue, sent.number)) }
        },
        dismissButton = {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("InterTune report", sent.url))
                // Android 13 and later show their own confirmation for every copy.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toaster.show(context, R.string.problem_report_copied, Toast.LENGTH_SHORT)
                }
            }) { Text(stringResource(R.string.problem_report_copy_link)) }
        },
    )
}

/** After Send to InterTune, when the site keeps the report for a look before it goes on GitHub. */
@Composable
internal fun HeldDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.problem_report_title)) },
        text = { Text(stringResource(R.string.problem_report_held)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.problem_report_close)) } },
    )
}

/** [this], marked as the newest run in which something went wrong, or, [older], as one from an older version. */
private fun LogChoice.marked(older: Boolean) =
    LogChoice(run, excerpt, stops, installedFrom, phoneNow, playback, scan, settings, trail, testerNumber = testerNumber, latestProblem = !older, olderProblem = older)

/**
 * [items], newest first, with the newest that [hasProblem] moved to the front, and its place there
 * (0), or -1 when none has one and the order is left as it was.
 */
internal fun <T> latestProblemFirst(items: List<T>, hasProblem: (T) -> Boolean): Pair<List<T>, Int> =
    reportOrder(items, hasProblem) { true }.let { it.items to it.marked }

/** How the logs are listed: [items] in order, which is [marked], and whether it is [older] than the build installed (then not first). */
internal class ReportOrder<T>(val items: List<T>, val marked: Int, val older: Boolean)

/**
 * [items], newest first, the first of them this run's: the newest that [hasProblem] is marked. From the build
 * installed ([fromThisBuild]) it moves to the front, where it is picked. From an older build it is not what a report
 * from this one is about: this run's stays first, and it goes right after it, still in sight, marked as older. Nothing
 * with a problem leaves the order as it was, and marks nothing.
 */
internal fun <T> reportOrder(items: List<T>, hasProblem: (T) -> Boolean, fromThisBuild: (T) -> Boolean): ReportOrder<T> {
    val at = items.indexOfFirst(hasProblem)
    if (at < 0) return ReportOrder(items, -1, false)
    val problem = items[at]
    val rest = items.filterIndexed { i, _ -> i != at }
    if (fromThisBuild(problem) || rest.isEmpty()) return ReportOrder(listOf(problem) + rest, 0, false)
    return ReportOrder(listOf(rest.first(), problem) + rest.drop(1), 1, true)
}

/** The logs to choose from, this run's first; the picked one stands out, and is shown even among the older. */
@Composable
private fun LogList(choices: List<LogChoice>, picked: Int, showAll: Boolean, onPick: (Int) -> Unit, onShowAll: () -> Unit) {
    val context = LocalContext.current
    val shown = shownLogs(choices.size, picked, showAll)
    Column(Modifier.selectableGroup()) {
        shown.forEach { i ->
            val choice = choices[i]
            val selected = i == picked
            val ink = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected = selected, onClick = { onPick(i) }, role = Role.RadioButton)
                    .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            ) {
                RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(title(context, choice), style = MaterialTheme.typography.bodyLarge, color = ink)
                    Text(
                        summary(context, choice),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) ink else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (choice.latestProblem) {
                        Text(
                            stringResource(R.string.problem_report_latest_problem),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (choice.olderProblem) {
                        Text(
                            stringResource(R.string.problem_report_older_problem),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        if (shown.size < choices.size) {
            TextButton(onClick = onShowAll) { Text(stringResource(R.string.problem_report_older)) }
        }
    }
}

/** What is not a setting but bears on an area, to sit beside its settings: whether the microphone is allowed, for recognition. */
private fun reportFacts(context: Context, area: ReportSettings.Area): List<String> =
    if (area == ReportSettings.Area.RECOGNITION) {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        listOf(if (allowed) "microphone allowed" else "microphone not allowed")
    } else emptyList()

/** Which of [count] logs are listed: all of them, or the first [FIRST_SHOWN] and the picked one. */
internal fun shownLogs(count: Int, picked: Int, showAll: Boolean): List<Int> =
    if (showAll || count <= FIRST_SHOWN) (0 until count).toList()
    else (0 until FIRST_SHOWN).toList().let { if (picked in it) it else it + picked }

private fun title(context: Context, choice: LogChoice): String = choice.run?.let {
    DateUtils.formatDateTime(context, it.started.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
} ?: context.getString(R.string.problem_report_now)

/** The version, and whether and when something went wrong: "0.12 · went wrong at 14:02". */
private fun summary(context: Context, choice: LogChoice): String {
    val excerpt = choice.excerpt
    val at = excerpt.faultAt
    return when {
        excerpt.lines.isEmpty() -> context.getString(R.string.problem_report_no_lines, choice.version)
        at == null -> context.getString(R.string.problem_report_no_fault, choice.version)
        else -> context.getString(R.string.problem_report_went_wrong, choice.version, excerpt.lines[at].time.take(5))
    }
}

/**
 * Update first (Unreleased.UPDATE_FIRST): [newer] is out and may fix this. Update keeps the report and goes to the
 * update ([onUpdate]); F-Droid's copy goes to its F-Droid page, which gets the version a few days later, so its words
 * say it may send now. The page's own Send stays under the card, as Send anyway.
 */
@Composable
internal fun UpdateFirstCard(newer: String, fromFdroid: Boolean, refusal: UpdateFirst.Refusal? = null, onUpdate: () -> Unit) {
    // Android refused the update this report was kept for: why, and no Update, which would only be refused again.
    if (refusal != null) return NoteCard(
        icon = Icons.Rounded.Update,
        title = stringResource(R.string.update_first_refused_title, newer),
        body = stringResource(
            when (refusal) {
                UpdateFirst.Refusal.BLOCKED -> R.string.update_first_refused_blocked
                UpdateFirst.Refusal.SIGNATURE -> R.string.update_first_refused_signature
                UpdateFirst.Refusal.ANDROID -> R.string.update_first_refused_android
                UpdateFirst.Refusal.OTHER -> R.string.update_first_refused_other
            },
            newer,
        ),
        margin = 0.dp,
    ) {}
    NoteCard(
        icon = Icons.Rounded.Update,
        title = stringResource(R.string.update_first_title, newer),
        body = stringResource(if (fromFdroid) R.string.update_first_body_fdroid else R.string.update_first_body),
        margin = 0.dp,
    ) {
        NoteButton(stringResource(if (fromFdroid) R.string.update_prompt_fdroid else R.string.crash_newer_update), onUpdate)
    }
}

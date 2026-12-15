/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 O‌ute‌rTu‌ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.player

import android.annotation.SuppressLint
import android.content.ClipData
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.rounded.BugReport
import com.dd3boh.outertune.ui.component.ProblemReportDialog
import com.dd3boh.outertune.ui.component.PlayerErrorReport
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackException
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.YouTubeRefusal
import com.dd3boh.outertune.constants.DEFAULT_PLAYER_BACKGROUND
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DarkModeKey
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.constants.PlayerBackgroundStyleKey
import com.dd3boh.outertune.ui.component.rememberSignedIn
import com.dd3boh.outertune.ui.utils.fadingEdge
import com.dd3boh.outertune.utils.ErrorText
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.Throttle
import com.dd3boh.outertune.utils.YTPlayerUtils
import com.dd3boh.outertune.playback.StreamAnswer
import com.dd3boh.outertune.playback.DownloadNotOnPhone
import com.dd3boh.outertune.playback.Recovery
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.utils.installedFrom
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.dd3boh.outertune.utils.Toaster

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun ThumbnailPlaybackError(
    error: PlaybackException,
    retry: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Where the way out of YouTube wanting a sign-in leads, both away from the player: the login
     * page and the proxy setting. The caller takes the sheet down on the way (BottomSheetPlayer),
     * or the page opens under it unseen.
     */
    onSignIn: () -> Unit = {},
    onProxy: () -> Unit = {},
    /**
     * Where Report opens Report a problem with this error, when the caller keeps that page open itself:
     * the player does, so a phone turned while the page is open keeps it (this screen sits at another
     * place on a phone on its side, and what it remembers starts again there). Null, the screen opens
     * the page itself.
     */
    onReport: ((PlayerErrorReport) -> Unit)? = null,
) {
    val clipboardManager = LocalClipboard.current
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    // The song the error is about, for what its stream's server sent at its start (StreamAnswer).
    val song = playerConnection?.player?.currentMediaItem?.mediaId

    val playerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = DEFAULT_PLAYER_BACKGROUND
    )
    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val isSystemInDarkTheme = isSystemInDarkTheme()
    // As the app's theme is: dark on Battery use's Saver whatever was picked (BatteryUse.darkTheme).
    val batteryMode = LocalBatteryMode.current
    val useDarkTheme = remember(darkTheme, isSystemInDarkTheme, batteryMode) {
        BatteryUse.darkTheme(if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON, batteryMode)
    }

    val textColor = onPlayerBackground(playerBackground, useDarkTheme)

    // Decomposing what the user actually saw, "Source error (2000): Unexpected P: Sign in to
    // confirm you're not a bot": "Source error" is ExoPlaybackException, 2000 is
    // ERROR_CODE_IO_UNSPECIFIED, "Unexpected P" is a minified class name, and only the tail carries
    // any information. Branching on errorCode would never fire, because the code set when the
    // response is rejected does not survive the re-wrap. Walk the cause chain instead.
    //
    // And YouTube asking for a sign-in, which is what the bot check and a LOGIN_REQUIRED from every
    // route come to: it used to end as "Unknown error" when the walk's last answer was an OK with
    // no address (issue #124). Signed out the way out is to sign in, and signed in the account
    // was asked already, so what is left is the network.
    val isYouTubeBusy = remember(error) { YTPlayerUtils.isSignInWanted(error) }
    val signedIn = rememberSignedIn()
    // The other thing that arrives wearing the same unreadable wrapper, and the far more common
    // one: a single song YouTube age gates. Nothing is wrong with the app, the network or the
    // account, and the raw text says none of that.
    val isAgeGated = remember(error) { Throttle.isAgeGated(error) }
    // And a song YouTube no longer serves, which every client turned down and no other copy of
    // the recording could stand in for: "Unexpected SongUnavailable" under the same wrapper.
    val isGone = remember(error) { YTPlayerUtils.isUnavailableSong(error) }
    // And a song private to the account, one uploaded to YouTube Music above all, which YouTube
    // gives the account from a server the app does not play from (#400, where it read "Unknown error").
    val isPrivate = remember(error) { YTPlayerUtils.isPrivateSong(error) }
    // And what came back not being audio at all ("Source error (3003): None of the available
    // extractors ... could read the stream"): said plainly, with what usually causes it.
    val isNotAudio = remember(error) { ErrorText.isNotAudio(error) }
    // And a song counted as downloaded that is not all there on the phone, offline: it said "No
    // network connection", which was true and told nothing (#179).
    val isDownloadNotOnPhone = remember(error) { DownloadNotOnPhone.isIt(error) }
    // And a download the player cannot read, as 0.12.11 could make them (#327, #397): it read as not audio, blaming a VPN
    // or an ad blocker for a song that never left the phone. Said so, with Download again (DamagedDownload).
    val isDamagedDownload = remember(error, song) { playerConnection?.service?.isDamagedDownload(song, error) == true }
    // Download again is tapped once for this error: what it asked for is under way.
    var askedAgain by remember(error) { mutableStateOf(false) }
    // With Unreleased.REFUSALS_SAY_WHY: whether YouTube itself refused the song, and how (YouTubeRefusal).
    // A refusal says why and its way out, and has no Report: a report of one can only be closed (his
    // decision of 7 Dec 2026). A failure of ours keeps it. Without the flag, never one.
    val refusal = remember(error) { if (Unreleased.REFUSALS_SAY_WHY) YouTubeRefusal.of(error) else null }

    var showStackTrace by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp)
            .fadingEdge(vertical = 64.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(64.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Text(
                text = if (isYouTubeBusy) {
                    if (signedIn) stringResource(R.string.err_youtube_busy) else stringResource(R.string.err_sign_in_wanted)
                } else if (isAgeGated) {
                    // Signed out, signing in is the only way to it (#330); signed in, the account was asked already.
                    if (signedIn) stringResource(R.string.err_age_restricted) else stringResource(R.string.err_age_sign_in)
                } else if (isGone) {
                    // With the flag, which way it is gone, in YouTube's own words: not in this country, taken
                    // off YouTube, for paying members. Else, or with nothing more said, the line it always had.
                    goneLine(refusal)?.let { stringResource(it) } ?: stringResource(R.string.err_song_unavailable)
                } else if (isPrivate) {
                    stringResource(R.string.err_private_song)
                } else if (isDamagedDownload) {
                    stringResource(R.string.err_download_damaged)
                } else if (refusal == YouTubeRefusal.Kind.TURNED_AWAY) {
                    // Song after song called gone, taken for the connection (issue #28): its toast's words.
                    stringResource(R.string.error_connection_turned_away)
                } else if (isNotAudio) {
                    stringResource(R.string.err_not_audio)
                } else if (isDownloadNotOnPhone) {
                    stringResource(R.string.err_download_not_on_phone)
                } else {
                    // What the error says of itself goes through ErrorText, here and below: a
                    // connection that failed names the phone's own address, and this screen is
                    // what gets photographed and pasted.
                    ErrorText.playerLine(error, stringResource(R.string.error_unknown))
                },
                color = textColor,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        // The way out of it: Log in for who is signed out, when YouTube wants a sign-in and when the
        // song is age-restricted, and the proxy setting, where a network YouTube turns away can be
        // left behind. Before Retry, which tries the same thing again.
        if (isYouTubeBusy || (isAgeGated && !signedIn)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!signedIn) {
                    TextButton(onClick = onSignIn) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_login),
                            color = textColor,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                if (isYouTubeBusy) {
                    TextButton(onClick = onProxy) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.region_note_proxy),
                            color = textColor,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
        // The way out of a damaged download, and the only place one is ever removed for it: Download again, tapped. The
        // download goes as Remove download takes it (a file in a download folder only when proven InterTune's, its toast
        // saying why one stays), the song is downloaded again, and it plays once that is under way, if it is still the
        // song stopped on here.
        if (isDamagedDownload) {
            val downloadUtil = LocalDownloadUtil.current
            // Faded once tapped, as a button that is off: its colours are the player's own, which the button's off look leaves alone.
            val againColor = textColor.copy(alpha = if (askedAgain) 0.38f else 1f)
            TextButton(
                enabled = !askedAgain,
                onClick = {
                    val player = playerConnection?.player
                    val damaged = player?.currentMediaItem?.metadata
                    if (player != null && damaged != null) {
                        askedAgain = true
                        downloadUtil.downloadAgain(damaged) {
                            if (player.currentMediaItem?.mediaId == damaged.id && player.playerError != null) retry()
                        }
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = againColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.download_again),
                    color = againColor,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        // The ways out of YouTube's other refusals, with the flag: the proxy setting for a connection it
        // turns away song after song and for a song it keeps from this country, Log in for a song for
        // paying members when signed out. A sign-in wanted and the age gate have theirs in the row above.
        val otherRefusal = refusal?.takeIf { !isYouTubeBusy && !isAgeGated }
        val refusalSignIn = otherRefusal != null && !signedIn && YouTubeRefusal.signInHelps(otherRefusal)
        val refusalProxy = otherRefusal != null && YouTubeRefusal.proxyHelps(otherRefusal)
        if (refusalSignIn || refusalProxy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (refusalSignIn) WayOut(Icons.Rounded.AccountCircle, R.string.action_login, textColor, onSignIn)
                if (refusalProxy) WayOut(Icons.Rounded.Public, R.string.region_note_proxy, textColor, onProxy)
            }
        }
        // The retry this screen is handed was never drawn: the play button was the only way to try
        // again, and nothing said so. Beside it, Report: the error, which client served the song and
        // what each one answered, straight into Report a problem, anonymous or with GitHub (7 Nov 2026).
        // Not for YouTube's own refusals, with the flag: the line above says why, and the way out is beside it.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = retry) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.retry),
                    color = textColor,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (refusal == null) TextButton(onClick = { if (onReport != null) onReport(playerErrorReport(error, song)) else reporting = true }) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.player_error_report),
                    color = textColor,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        if (reporting) ProblemReportDialog(onDismiss = { reporting = false }, playerError = playerErrorReport(error, song))
        // Copying used to be a hidden tap on the stack trace itself, which meant nobody found it
        // and bug reports arrived as photographs of a screen. It is a button now, and it says when
        // it has worked.
        val copyDetails = {
            val systemInfo = buildString {
                appendLine("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | ${BuildConfig.FLAVOR}")
                appendLine("${BuildConfig.APPLICATION_ID} | ${BuildConfig.BUILD_TYPE}")
                appendLine("${Build.BRAND} ${Build.DEVICE} (${Build.MODEL})")
                appendLine("Installed from: ${context.installedFrom()}")
                appendLine("Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT} (${Build.ID})")
                streamLines(song).forEach { appendLine(it) }
            }
            // The lines about the app and the phone go in as they are. Only the error's own words
            // are given to ErrorText, which would take a version for an address.
            val report = "InterTune player error\n\n" + systemInfo + "\n" + ErrorText.playerLine(error) +
                    "\n\n" + ErrorText.of(error)
            clipboardManager.nativeClipboard.setPrimaryClip(
                ClipData.newPlainText("InterTune player error", AnnotatedString(report))
            )
            Toaster.show(context, R.string.copied, Toast.LENGTH_SHORT)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedVisibility(!showStackTrace) {
                TextButton(
                    onClick = { showStackTrace = true }
                ) {
                    Text(
                        text = stringResource(R.string.tap_show_more),
                        color = textColor,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            TextButton(onClick = copyDetails) {
                Text(
                    text = stringResource(R.string.err_copy_details),
                    color = textColor,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        AnimatedVisibility(showStackTrace) {
            Text(
                text = ErrorText.of(error),
                color = textColor,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(top = 64.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { copyDetails() })
                    },
            )
        }
        Spacer(Modifier.height(64.dp))
    }
}

/**
 * Which of the player clients produced the url. Without it a report of a 403 partway through a song
 * says nothing about which of three clients to go and look at, and that is the question every one
 * of these has turned out to be. And what every client answered on the way there: the one that ended
 * the chain is rarely the cause (issue #17 reported IOS's 403, and VISIONOS had refused first). For a
 * song looked for under another id, every walk of that lookup: see StandIns.
 */
internal fun streamLines(mediaId: String? = null): List<String> = listOfNotNull(
    "stream client: ${YTPlayerUtils.lastStreamClient ?: "unknown"}",
    "stream chain: ${YTPlayerUtils.lastStreamTrail ?: "unknown"}",
    // What the server sent at the song's start: see StreamAnswer.
    StreamAnswer.of(mediaId)?.let { "stream answer: $it" },
)

/** The player's [error] for Report a problem: its line and the stream's, the error in full, and the issue's name. */
internal fun playerErrorReport(error: PlaybackException, mediaId: String? = null) = PlayerErrorReport(
    lines = listOf("Player error: ${ErrorText.playerLine(error)}") + streamLines(mediaId),
    full = ErrorText.of(error),
    title = "Player error: ${error.errorCodeName}",
    songId = mediaId,
    code = error.errorCodeName,
    httpStatus = Recovery.status(error),
)

/**
 * The line for a song every client called gone, when YouTube's words say which way ([YouTubeRefusal.goneKind]):
 * not in this country, taken off YouTube, for paying members. Null when they say no more than gone, and always
 * without Unreleased.REFUSALS_SAY_WHY, which leaves the screen no refusal: its own line then, as before.
 */
internal fun goneLine(refusal: YouTubeRefusal.Kind?): Int? = when (refusal) {
    YouTubeRefusal.Kind.REGION -> R.string.err_song_region
    YouTubeRefusal.Kind.REMOVED -> R.string.err_song_removed
    YouTubeRefusal.Kind.PAID -> R.string.err_song_paid
    else -> null
}

/** One way out under the error, drawn as Log in and the proxy setting are in the row of a sign-in wanted. */
@Composable
private fun WayOut(icon: ImageVector, words: Int, color: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(words),
            color = color,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

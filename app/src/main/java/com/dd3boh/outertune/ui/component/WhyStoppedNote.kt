/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.NoAccounts
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.ui.screens.search.searchLibraryLabel
import com.dd3boh.outertune.utils.WhyStopped
import com.dd3boh.outertune.utils.WhyStopped.Cause
import com.dd3boh.outertune.utils.YouTubeRegion
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.VpnState
import com.dd3boh.outertune.utils.rememberPreference

/**
 * Why search, a radio, a mix or Home stopped loading, with the button that fixes it, where the
 * listener meets it (WhyStopped): a sign-in YouTube no longer accepts, with Sign in again, or a
 * connection that does not reach YouTube, with Retry and the proxy switch.
 *
 * The look of [RegionNote] ([NoteCard]), since it is the same kind of thing: a word from the app
 * about why something is missing. [onRetry] null leaves Retry out, for Home, which loads again by
 * itself once the sign-in changes and has its pull. [onSearchLibrary], for a search that did not
 * reach YouTube (FailedNote, Unreleased.LOCAL_FILES_SEARCH), adds the library's search for the same
 * words after the others.
 */
@Composable
fun WhyStoppedNote(
    cause: Cause,
    onSignIn: () -> Unit,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onProxy: () -> Unit = ::openProxySetting,
    margin: Dp = NoteMargin,
    onSearchLibrary: (() -> Unit)? = null,
) {
    when (cause) {
        Cause.SIGN_IN -> NoteCard(
            icon = Icons.Rounded.NoAccounts,
            title = stringResource(R.string.why_stopped_sign_in_title),
            body = stringResource(R.string.why_stopped_sign_in_body),
            modifier = modifier,
            margin = margin,
        ) {
            if (onRetry != null) NoteButton(stringResource(R.string.retry), onRetry)
            NoteButton(stringResource(R.string.why_stopped_sign_in_again), onSignIn)
        }

        Cause.UNREACHABLE -> NoteCard(
            icon = Icons.Rounded.CloudOff,
            title = stringResource(R.string.why_stopped_unreachable_title),
            // A VPN is named only when one is on.
            body = stringResource(
                if (VpnState.active(LocalContext.current)) R.string.why_stopped_unreachable_body
                else R.string.why_stopped_unreachable_body_plain
            ),
            modifier = modifier,
            margin = margin,
        ) {
            NoteButton(stringResource(R.string.region_note_proxy), onProxy)
            if (onRetry != null) NoteButton(stringResource(R.string.retry), onRetry)
            if (onSearchLibrary != null) NoteButton(searchLibraryLabel(stringResource(R.string.search_library)), onSearchLibrary)
        }

        Cause.REGION -> RegionNote(onProxy = onProxy, onDone = null, modifier = modifier, margin = margin)
    }
}

/** Signed in as the Account page has it, followed as the sign-in changes. */
@Composable
fun rememberSignedIn(): Boolean {
    val cookie by rememberPreference(InnerTubeCookieKey, defaultValue = "")
    return WhyStopped.signedIn(cookie)
}

/**
 * Asks a page's request again when the sign-in changes while the page shows a failure: back from
 * Sign in again, the page fills by itself, as Home does.
 */
@Composable
fun RetryWhenSignInChanges(failed: Boolean, retry: () -> Unit) {
    val cookie by rememberPreference(InnerTubeCookieKey, defaultValue = "")
    val onOpen = remember { cookie }
    val stillFailed by rememberUpdatedState(failed)
    val ask by rememberUpdatedState(retry)
    LaunchedEffect(cookie) {
        if (cookie != onOpen && stillFailed) ask()
    }
}

/**
 * In place of [LoadFailed] on a page whose request failed with [kind]: the note for its cause,
 * or [LoadFailed] as it was when the cause is not clear. For a closed country the region's note
 * stands over [LoadFailed], as on the album page since #68; [region] false leaves that to a note
 * the page shows anyway (search, Home). [onRetry] null draws nothing when no cause is clear.
 *
 * [onSearchLibrary], from a search on YouTube Music (Unreleased.LOCAL_FILES_SEARCH), is offered
 * beside Retry when the search failed for want of a connection (WhyStopped.noConnection): with no
 * network, where [LoadFailed] says so, or with no answer from YouTube, where its note says so. The
 * library needs neither.
 */
@Composable
fun FailedNote(
    kind: WhyStopped.Kind?,
    onSignIn: () -> Unit,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    region: Boolean = true,
    onProxy: () -> Unit = ::openProxySetting,
    margin: Dp = NoteMargin,
    onSearchLibrary: (() -> Unit)? = null,
) {
    val seen by YouTubeRegion.seen.collectAsState()
    val online = LocalNetworkConnected.current
    val cause = WhyStopped.cause(
        kind,
        signedIn = rememberSignedIn(),
        online = online,
        regionClosed = region && YouTubeRegion.closed(seen),
    )
    val library = onSearchLibrary?.takeIf { WhyStopped.noConnection(kind, online) }
    when (cause) {
        Cause.SIGN_IN, Cause.UNREACHABLE -> WhyStoppedNote(cause, onSignIn, onRetry, modifier, onProxy, margin, onSearchLibrary = library)
        Cause.REGION -> Column(modifier) {
            RegionNote(onProxy = onProxy, onDone = null, margin = margin)
            if (onRetry != null) LoadFailed(onRetry = onRetry)
        }

        null -> if (onRetry != null) LoadFailed(onRetry = onRetry, modifier = modifier, onSearchLibrary = library)
    }
}

/**
 * Over the songs an album page already had, when asking YouTube for the album failed with [kind]:
 * the note for the cause when it is clear, as [FailedNote] has it, and otherwise that the album did
 * not load, with Retry. The album itself stays as it is stored, whatever the failure
 * (AlbumViewModel).
 */
@Composable
fun KeptAlbumNote(
    kind: WhyStopped.Kind,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seen by YouTubeRegion.seen.collectAsState()
    val cause = WhyStopped.cause(
        kind,
        signedIn = rememberSignedIn(),
        online = LocalNetworkConnected.current,
        regionClosed = YouTubeRegion.closed(seen),
    )
    if (cause != null) {
        WhyStoppedNote(cause, onSignIn, onRetry, modifier)
    } else {
        NoteCard(
            icon = Icons.Rounded.Album,
            title = stringResource(R.string.album_not_loaded_title),
            body = stringResource(R.string.album_not_loaded_body),
            modifier = modifier,
        ) {
            NoteButton(stringResource(R.string.retry), onRetry)
        }
    }
}

/**
 * The note on Home for the last clear failure anywhere ([YouTubeTrouble]): the sign-in or the
 * connection. A closed country has its own note there already ([RegionNoteIfClosed]).
 */
@Composable
fun WhyStoppedNoteIfAny(
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kind by YouTubeTrouble.kind.collectAsState()
    val cause = WhyStopped.cause(kind, signedIn = rememberSignedIn(), online = LocalNetworkConnected.current, regionClosed = false)
    when (cause) {
        // Home loads again by itself when the sign-in changes, so Retry is only for the connection.
        Cause.SIGN_IN -> WhyStoppedNote(cause, onSignIn, onRetry = null, modifier = modifier)
        // Home does not need YouTube to be there: a line, not a card, and not at all while what
        // plays is on the phone (a local file or a download). The fuller note is on the pages
        // that are empty without YouTube.
        Cause.UNREACHABLE -> if (!rememberPlayingOnPhone()) UnreachableLine(onRetry, modifier)
        else -> Unit
    }
}

/** Whether the song playing is a local file or a download, so nothing about it needs the network. */
@Composable
private fun rememberPlayingOnPhone(): Boolean {
    val connection = LocalPlayerConnection.current ?: return false
    val metadata by connection.mediaMetadata.collectAsState()
    val isPlaying by connection.isPlaying.collectAsState(false)
    val downloads by LocalDownloadUtil.current.downloads.collectAsState()
    val song = metadata ?: return false
    return isPlaying && (song.isLocal || song.id in downloads)
}

/**
 * YouTube was not reached: one quiet line with Retry, as wide as the page's notes. The lyrics' translation says its
 * own [text] in it when its provider was not reached (Unreleased.LYRICS_TRANSLATE).
 */
@Composable
internal fun UnreachableLine(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.why_stopped_unreachable_title),
) {
    val onCard = MaterialTheme.colorScheme.onTertiaryContainer
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NoteMargin, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(start = 14.dp, end = 4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = onCard,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = onCard,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
        NoteButton(stringResource(R.string.retry), onRetry)
    }
}

/**
 * The card of [RegionNote] and [AutoBlockerNote]: the app's own colour, a round picture, a title
 * and a few words, and its buttons under the words so they wrap in a large font or a long
 * language.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteCard(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    margin: Dp = NoteMargin,
    buttons: @Composable () -> Unit,
) {
    val onCard = MaterialTheme.colorScheme.onTertiaryContainer
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = margin, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 14.dp, end = 8.dp, bottom = 4.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = onCard,
                    // The first line is level with the middle of the picture beside it.
                    modifier = Modifier.padding(top = 10.dp, end = 6.dp),
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = onCard,
                    modifier = Modifier.padding(top = 4.dp, end = 6.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    buttons()
                }
            }
        }
    }
}

/** The space either side of a note: Home's and the pages'. The queue's rows stand 8 dp in, and its note with them. */
internal val NoteMargin = 12.dp

@Composable
internal fun NoteButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
    ) {
        Text(text)
    }
}

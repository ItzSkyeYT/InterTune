/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.Problem
import dev.skye.intertune.wear.R

/**
 * A screen whose answer has not come from the phone yet, which takes well under a second over the
 * link; or, while the phone is away, the note with Try again. Words rather than a spinner: nothing
 * moves, so nothing is redrawn while it waits.
 */
@Composable
fun WaitingScreen(status: LinkStatus, problem: Problem? = null, onRetry: () -> Unit = {}) {
    when {
        status is LinkStatus.PhoneAway -> NoteScreen(stringResource(R.string.cant_reach_phone), onRetry)
        problem != null -> NoteScreen(problemWords(problem), onRetry.takeIf { problem != Problem.NOT_FOUND })
        else -> NoteScreen(stringResource(R.string.asking_phone))
    }
}

/** What the watch says when an answer did not come, in a few words. */
@Composable
fun problemWords(problem: Problem): String = stringResource(
    when (problem) {
        Problem.TIMED_OUT -> R.string.cant_reach_phone
        Problem.NO_NETWORK -> R.string.phone_offline
        Problem.NOT_FOUND -> R.string.not_found
        Problem.DID_NOT_START -> R.string.did_not_start
    },
)

/** More or Volume when the phone's queue was emptied while it was open, or before the phone has said. */
@Composable
fun NothingPlayingScreen(status: LinkStatus, onRetry: () -> Unit = {}) {
    when (status) {
        is LinkStatus.PhoneAway -> NoteScreen(stringResource(R.string.cant_reach_phone), onRetry)
        LinkStatus.Connecting -> NoteScreen(stringResource(R.string.status_connecting))
        LinkStatus.OnPhone -> NoteScreen(stringResource(R.string.nothing_playing))
    }
}

/** A few words in the middle of the screen, and a small Try again under them when [onRetry] is given. */
@Composable
private fun NoteScreen(words: String, onRetry: (() -> Unit)? = null) {
    ScreenScaffold {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                words,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (onRetry != null) {
                Spacer(Modifier.height(4.dp))
                CompactButton(
                    onClick = onRetry,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(painterResource(R.drawable.refresh), contentDescription = null, modifier = Modifier.size(ButtonDefaults.SmallIconSize)) },
                    label = { Text(stringResource(R.string.try_again), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

@Preview(name = "Waiting for the phone", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun WaitingPreview() {
    WearTheme(null) {
        AppScaffold(timeText = { StatusTimeText(LinkStatus.OnPhone) }) { WaitingScreen(LinkStatus.OnPhone) }
    }
}

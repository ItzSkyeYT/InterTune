/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.TogetherNameKey
import com.dd3boh.outertune.playback.PlayerConnection
import com.dd3boh.outertune.together.DoorAsk
import com.dd3boh.outertune.together.DoorDesk
import com.dd3boh.outertune.together.DoorLink
import com.dd3boh.outertune.together.DoorPool
import com.dd3boh.outertune.together.ListenRequests
import com.dd3boh.outertune.together.listenRequestFrom
import com.dd3boh.outertune.utils.NotificationAsk
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Who asks to listen together, at the top of the Listen together sheet, with a room or without: a card for each, with its own
 * Let in and Not now (ListenRequests). While a sheet is up the requests are there, and the app's message doesn't say them a
 * second time.
 */
@Composable
internal fun ListenRequestCards(requests: ListenRequests?) {
    requests ?: return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    DisposableEffect(requests) {
        requests.sheets++
        onDispose { requests.sheets-- }
    }
    val waiting by requests.waiting.collectAsState()

    // Opening a room with no name set asks for one first, as Start does: the friend sees it there. The one who was tapped is
    // kept meanwhile: theirs can be over by the end, and somebody else on the sheet in their place.
    var tapped by remember { mutableStateOf<DoorDesk.Request?>(null) }
    tapped?.let { request ->
        NameBeforeRoomDialog(
            onDismiss = { tapped = null },
            onContinue = { name ->
                tapped = null
                scope.launch {
                    context.dataStore.edit { it[TogetherNameKey] = name }
                    requests.letIn(request)
                }
            },
        )
    }

    // Those who were there too, until their card has left with its words still on it.
    val atOpen = remember { waiting }
    val cards = remember { mutableStateListOf<DoorDesk.Request>().apply { addAll(waiting) } }
    LaunchedEffect(waiting) {
        val all = (cards + waiting).distinct().sortedWith(DoorDesk.ORDER)
        if (all != cards.toList()) {
            cards.clear()
            cards.addAll(all)
        }
    }
    cards.toList().forEach { request ->
        key(request.from) {
            val here = remember { MutableTransitionState(request in atOpen) }.apply { targetState = request in waiting }
            LaunchedEffect(here.isIdle, here.currentState) { if (here.isIdle && !here.currentState && request !in requests.waiting.value) cards.remove(request) }
            AnimatedVisibility(visibleState = here, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                RequestCard(
                    request,
                    place = waiting.indexOf(request),
                    onNotNow = { requests.notNow(request) },
                    onLetIn = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        scope.launch {
                            if (needsName(context.dataStore.data.first()[TogetherNameKey])) tapped = request else requests.letIn(request)
                        }
                    },
                )
            }
        }
    }
}

/** [place]: where it stands among those who wait, under none when its request is over. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequestCard(request: DoorDesk.Request, place: Int, onNotNow: () -> Unit, onLetIn: () -> Unit) {
    // As on a proposal's card: a tap already on its way to what was here before lands on nothing. A card moves up as the one
    // above it is answered, under a finger that may tap twice.
    var armed by remember(place) { mutableStateOf(false) }
    LaunchedEffect(place) {
        delay(PROPOSAL_TAP_GUARD_MS)
        armed = place >= 0
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 10.dp, bottom = 6.dp)) {
            // Said by TalkBack as it comes.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(Icons.Rounded.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.listen_request_title, request.name), style = MaterialTheme.typography.titleMedium,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listenRequestFrom(LocalContext.current, request),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                TextButton(onClick = { if (armed) onNotNow() }) { Text(stringResource(R.string.together_proposal_later)) }
                FilledTonalButton(onClick = { if (armed) onLetIn() }) { Text(stringResource(R.string.listen_request_let_in)) }
            }
        }
    }
}

/**
 * Somebody asks while InterTune is in front: the app's own message says who, and its button opens the Listen together sheet
 * ([onOpen]), where the answer is given (his word of 14 Dec 2026). Not while the sheet is up, which has it. Out of the app
 * it is a notification (RequestNotice); back in, the message comes while they still wait. Past what a few friends make, one
 * message stands for all who wait quietly (DoorDesk).
 */
@Composable
internal fun ListenRequestMessage(connection: PlayerConnection?, messages: SnackbarHostState, onOpen: () -> Unit) {
    val requests = connection?.service?.listenRequests ?: return
    val waiting = requests.waiting.collectAsState().value
    val heard = waiting.lastOrNull { !it.quiet }
    val request = heard ?: waiting.firstOrNull() ?: return
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    if (!inFront || requests.sheets > 0) return
    val open by rememberUpdatedState(onOpen)
    val words = stringResource(R.string.listen_request_title, request.name)
    val answer = stringResource(R.string.listen_request_answer)
    LaunchedEffect(heard?.from) {
        if (messages.showSnackbar(words, actionLabel = answer, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) open()
    }
}

/**
 * The friend's side, opened by the Listen together button on somebody's Discord profile (DoorLink): asks them, waits, and
 * joins by itself once let in. Handed the player rather than reading LocalPlayerConnection, as the invite's dialog is.
 */
@Composable
internal fun ListenAskDialog(ask: DoorLink.Ask, playerConnection: PlayerConnection?, onDone: () -> Unit) {
    playerConnection ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val session by playerConnection.service.together.collectAsState()
    // Whom to name: the one whose profile it was in the question, and the host, who answers, after that.
    val friend = stringResource(R.string.listen_ask_friend)
    val host = ask.name ?: friend

    var line by remember { mutableStateOf<DoorAsk?>(null) }
    val latest by rememberUpdatedState(line)
    DisposableEffect(Unit) { onDispose { latest?.end() } }
    val state = line?.state?.collectAsState()?.value

    suspend fun start() {
        line?.end()
        line = DoorAsk(ask.door, togetherName(context), ask.via, togetherRelays(context), DoorPool.client, MainScope()).also { it.start() }
    }

    // Let in: the room is joined without another question, the one who asked having asked for it.
    LaunchedEffect(state, playerConnection) {
        val room = (state as? DoorAsk.State.LetIn)?.room ?: return@LaunchedEffect
        // A service that has stopped holds no room: the next one, a moment later, comes with a connection of its own.
        if (!playerConnection.isAlive) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        playerConnection.service.startTogether(room, owner = false, relays = togetherRelays(context), name = togetherName(context))
        NotificationAsk.atUse()
        onDone()
    }

    var askingName by remember { mutableStateOf(false) }
    if (askingName) {
        NameBeforeRoomDialog(
            onDismiss = { askingName = false },
            onContinue = { name ->
                askingName = false
                scope.launch {
                    context.dataStore.edit { it[TogetherNameKey] = name }
                    start()
                }
            },
        )
        return
    }

    val busy = state == DoorAsk.State.Asking || state == DoorAsk.State.Rings || state is DoorAsk.State.LetIn
    AlertDialog(
        onDismissRequest = onDone,
        // A tap beside it takes nothing back while somebody is being asked: that is Cancel's, and Back's.
        properties = DialogProperties(dismissOnClickOutside = !busy),
        // Longer words stretched it to the edges of the screen.
        modifier = Modifier.padding(horizontal = 24.dp),
        icon = { Icon(Icons.Rounded.Group, contentDescription = null) },
        title = {
            Text(
                if (ask.via != null) stringResource(R.string.listen_ask_title_guest, ask.via)
                else stringResource(R.string.listen_ask_title, host)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (busy) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(14.dp))
                    }
                    Text(said(askLine(state, throughGuest = ask.via != null), host))
                }
                if (session?.owner == true && state == null) {
                    Text(stringResource(R.string.together_join_closes_yours), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            // A no is a no: asking again at once would only be told so again (DoorDesk.HOLD_MS).
            if (!busy && state != DoorAsk.State.NotNow) TextButton(enabled = playerConnection.isAlive, onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch {
                    if (needsName(context.dataStore.data.first()[TogetherNameKey])) askingName = true else start()
                }
            }) { Text(stringResource(if (state == null) R.string.listen_ask_ask else R.string.listen_ask_again)) }
        },
        dismissButton = {
            TextButton(onClick = onDone) {
                Text(stringResource(if (state == null || busy) android.R.string.cancel else R.string.explain_close))
            }
        },
    )
}

/** What the dialog says as the asking stands at [state], null before it starts. */
@StringRes
internal fun askLine(state: DoorAsk.State?, throughGuest: Boolean): Int = when (state) {
    null -> if (throughGuest) R.string.listen_ask_body_guest else R.string.listen_ask_body
    DoorAsk.State.Asking -> R.string.listen_ask_asking
    // Let in: joined a moment later, with a message of the room's own.
    DoorAsk.State.Rings, is DoorAsk.State.LetIn -> R.string.listen_ask_asked
    DoorAsk.State.NotNow -> R.string.listen_ask_not_now
    DoorAsk.State.NoAnswer -> R.string.listen_ask_no_answer
    DoorAsk.State.Nobody -> R.string.listen_ask_nobody
    DoorAsk.State.NoLine -> R.string.listen_ask_no_line
}

/** [text] with [name] in it, its first letter a capital: "your friend", for a link with no name, can open the sentence. */
@Composable
private fun said(@StringRes text: Int, name: String): String =
    stringResource(text, name).replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

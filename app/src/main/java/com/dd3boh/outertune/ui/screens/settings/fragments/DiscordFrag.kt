/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.DiscordHidePausedKey
import com.dd3boh.outertune.constants.DiscordWayKey
import com.dd3boh.outertune.constants.Links
import com.dd3boh.outertune.constants.ListenRequestsGuestsKey
import com.dd3boh.outertune.constants.ListenRequestsKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.discord.AddonStanding
import com.dd3boh.outertune.discord.DiscordAccount
import com.dd3boh.outertune.discord.DiscordAddon
import com.dd3boh.outertune.discord.DiscordSignIn
import com.dd3boh.outertune.discord.DiscordWay
import com.dd3boh.outertune.ui.component.ExplainedSwitchPreference
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.dialog.togetherAvailable
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.utils.NotificationAsk
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The Discord sign-in, for the card and the sign-in page. */
@HiltViewModel
class DiscordViewModel @Inject constructor(private val account: DiscordAccount) : ViewModel() {
    val signIn: StateFlow<DiscordSignIn> = account.state

    init {
        account.load()
    }

    fun signOut() = account.signOut()

    suspend fun keep(token: String): Result<String> = account.keep(token)
}

/**
 * Discord, under ListenBrainz in Account and sync (Unreleased.DISCORD_PRESENCE): Show what I play on Discord, off until
 * turned on, its (i) listing what goes to Discord.
 *
 * Once it is on, its two ways are under it, one of them chosen (DiscordWay). With the Discord app comes first, is the one
 * recommended, and the one the switch turns on: where InterTune for Discord is missing, its row says so and leads to it.
 * With your Discord account is only ever picked here, beside the line on what it risks: Discord doesn't allow apps to
 * sign in as the person.
 *
 * Under them, while the account is the way or a sign-in is still kept: Sign in to Discord, which opens Discord's own page
 * (discord_login); Signed in as the account, which signs out at a tap, as Last.fm's and ListenBrainz's rows disconnect;
 * or, once Discord has ended the sign-in itself, that, leading to the page again. The switch turned off, or the other way
 * picked, keeps the sign-in, and the row to end it stays in sight.
 *
 * Then, while one of the ways is chosen: Hide it while paused, off until turned on, which takes the song off the profile
 * a few seconds into a pause, whichever way it went (PresencePlan).
 */
@Composable
fun ColumnScope.DiscordFrag(navController: NavController) {
    val model: DiscordViewModel = hiltViewModel()
    val signIn by model.signIn.collectAsState()
    val (way, setWay) = rememberEnumPreference(DiscordWayKey, DiscordWay.OFF)
    val known = signIn !is DiscordSignIn.Unknown

    ExplainedSwitchPreference(
        modifier = Modifier.settingRow(R.string.discord_show),
        title = stringResource(R.string.discord_show),
        explanation = stringResource(R.string.discord_show_explain),
        icon = { Icon(Icons.Rounded.Headphones, null) },
        checked = way != DiscordWay.OFF,
        onCheckedChange = { on -> setWay(if (on) DiscordWay.APP else DiscordWay.OFF) },
    )
    AnimatedVisibility(visible = way != DiscordWay.OFF) {
        // One group of two for TalkBack, which says which is chosen and that it is one of two.
        Column(Modifier.selectableGroup()) {
            PreferenceEntry(
                modifier = Modifier.settingRow(R.string.discord_way_app).way(way == DiscordWay.APP) { setWay(DiscordWay.APP) },
                title = { Text(stringResource(R.string.discord_way_app)) },
                description = stringResource(R.string.discord_way_app_description),
                content = { AddonNeeded() },
                icon = { RadioButton(selected = way == DiscordWay.APP, onClick = null) },
                iconAlignment = Alignment.Top,
                onClick = null,
            )
            PreferenceEntry(
                modifier = Modifier.settingRow(R.string.discord_way_account).way(way == DiscordWay.SIGNED_IN) { setWay(DiscordWay.SIGNED_IN) },
                title = { Text(stringResource(R.string.discord_way_account)) },
                description = stringResource(R.string.discord_risk),
                icon = { RadioButton(selected = way == DiscordWay.SIGNED_IN, onClick = null) },
                iconAlignment = Alignment.Top,
                onClick = null,
            )
        }
    }
    // Slides in, as Log out does under the YouTube account, once the sign-in is known: no row flashes by before.
    AnimatedVisibility(visible = known && (way == DiscordWay.SIGNED_IN || signIn is DiscordSignIn.SignedIn)) {
        when (val state = signIn) {
            is DiscordSignIn.SignedIn -> PreferenceEntry(
                title = { Text(stringResource(R.string.discord_signed_in_as, state.name)) },
                description = stringResource(R.string.discord_sign_out_description),
                icon = { Icon(Icons.Rounded.LinkOff, null) },
                onClick = { model.signOut() },
            )
            DiscordSignIn.RefusedByDiscord -> PreferenceEntry(
                title = { Text(stringResource(R.string.discord_signed_out)) },
                description = stringResource(R.string.discord_signed_out_description),
                icon = { Icon(Icons.Rounded.LinkOff, null) },
                onClick = { navController.navigate("discord_login") },
            )
            else -> PreferenceEntry(
                modifier = Modifier.settingRow(R.string.discord_sign_in),
                title = { Text(stringResource(R.string.discord_sign_in)) },
                icon = { Icon(Icons.Rounded.Link, null) },
                onClick = { navController.navigate("discord_login") },
            )
        }
    }
    AnimatedVisibility(visible = way != DiscordWay.OFF) {
        val (hidePaused, setHidePaused) = rememberPreference(DiscordHidePausedKey, defaultValue = false)
        SwitchPreference(
            modifier = Modifier.settingRow(R.string.discord_hide_paused),
            title = { Text(stringResource(R.string.discord_hide_paused)) },
            icon = { Icon(Icons.Rounded.PauseCircle, null) },
            checked = hidePaused,
            onCheckedChange = setHidePaused,
        )
    }
    if (Unreleased.LISTEN_REQUESTS && togetherAvailable) {
        AnimatedVisibility(visible = way != DiscordWay.OFF) {
            Column { ListenRequestRows() }
        }
    }
}

/**
 * Who may ask to listen together (ListenRequests): anyone who sees the profile, until it is switched off, which stops the
 * links given out until then for good. And whether the rooms hosted here are on their guests' profiles too, the same switch
 * as in the room (RoomOnProfilesSwitch).
 */
@Composable
private fun ListenRequestRows() {
    val (asks, setAsks) = rememberPreference(ListenRequestsKey, defaultValue = true)
    val (guests, setGuests) = rememberPreference(ListenRequestsGuestsKey, defaultValue = false)
    // Somebody who asks while InterTune isn't open is a notification: Android's question, once (NotificationAsk).
    LaunchedEffect(asks) { if (asks) NotificationAsk.atUse() }
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.discord_let_ask),
        title = { Text(stringResource(R.string.discord_let_ask)) },
        description = stringResource(R.string.discord_let_ask_explain),
        icon = { Icon(Icons.Rounded.Group, null) },
        checked = asks,
        onCheckedChange = setAsks,
    )
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.discord_let_ask_guests),
        title = { Text(stringResource(R.string.discord_let_ask_guests)) },
        description = stringResource(R.string.discord_let_ask_guests_explain),
        icon = { Icon(Icons.Rounded.Groups, null) },
        checked = guests,
        onCheckedChange = setGuests,
    )
}

/** A row that is one of the two ways: the whole of it is the radio button, for a tap and for TalkBack. */
private fun Modifier.way(chosen: Boolean, pick: () -> Unit) = selectable(selected = chosen, role = Role.RadioButton, onClick = pick)

/**
 * Under the Discord app's way: what is missing for it, and where to get it; or that the phone put it to sleep, and the way
 * to wake it. Nothing once InterTune for Discord is there and awake, which is heard as it happens (DiscordAddon.standings)
 * and read again each time the card is seen, so coming back from installing or opening it finds the row as it should be.
 */
@Composable
private fun AddonNeeded() {
    val context: Context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val standing by remember { DiscordAddon.standings(context) }.collectAsStateWithLifecycle(initialValue = null)
    @StringRes val needed = when (standing) {
        AddonStanding.MISSING -> R.string.discord_addon_missing
        AddonStanding.NOT_OURS -> R.string.discord_addon_not_ours
        AddonStanding.ASLEEP -> R.string.discord_addon_asleep
        AddonStanding.READY, null -> return
    }
    Column {
        Text(
            text = stringResource(needed),
            style = MaterialTheme.typography.titleSmall,
            color = if (standing == AddonStanding.NOT_OURS) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        // Under the line it answers, its words in line with the row's: the button keeps its own padding to be easy to hit.
        val asleep = standing == AddonStanding.ASLEEP
        TextButton(
            onClick = { if (asleep) DiscordAddon.open(context) else uriHandler.openUri(Links.DISCORD_ADDON) },
            modifier = Modifier.offset(x = (-12).dp),
        ) {
            Text(stringResource(if (asleep) R.string.discord_addon_open else R.string.discord_addon_get))
        }
    }
}

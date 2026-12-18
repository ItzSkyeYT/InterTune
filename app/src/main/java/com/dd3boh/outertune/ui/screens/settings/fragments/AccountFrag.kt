/*
 * Copyright (C) 2025 O‌ute‌rTu‌ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */
package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.dd3boh.outertune.App.Companion.forgetAccount
import com.dd3boh.outertune.LocalAppScope
import com.dd3boh.outertune.LocalSyncUtils
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.AccountChannelHandleKey
import com.dd3boh.outertune.constants.AccountChannelsKey
import com.dd3boh.outertune.constants.AccountEmailKey
import com.dd3boh.outertune.constants.AccountNameKey
import com.dd3boh.outertune.constants.DataSyncIdKey
import com.dd3boh.outertune.constants.AccountNoticeSeenKey
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.constants.UseLoginForBrowse
import com.dd3boh.outertune.constants.VisitorDataKey
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.dialog.ChannelDialog
import com.dd3boh.outertune.ui.dialog.ChannelPicture
import com.dd3boh.outertune.ui.dialog.InfoLabel
import com.dd3boh.outertune.ui.dialog.TextFieldDialog
import com.dd3boh.outertune.utils.AccountChannels
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.rememberPreference
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.utils.parseCookieString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScope.AccountFrag(navController: NavController) {
    val context = LocalContext.current

    val (accountName, onAccountNameChange) = rememberPreference(AccountNameKey, "")
    val (accountEmail, onAccountEmailChange) = rememberPreference(AccountEmailKey, "")
    val (accountChannelHandle, onAccountChannelHandleChange) = rememberPreference(AccountChannelHandleKey, "")
    val (innerTubeCookie, onInnerTubeCookieChange) = rememberPreference(InnerTubeCookieKey, "")
    val (visitorData, onVisitorDataChange) = rememberPreference(VisitorDataKey, "")
    val (dataSyncId, onDataSyncIdChange) = rememberPreference(DataSyncIdKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        "SAPISID" in parseCookieString(innerTubeCookie)
    }
    // The note under these rows says what signing in can cost. Whoever signs in from here has had
    // it before them, so the dialog that says it to people signed in earlier is not owed to them.
    val (_, setAccountNoticeSeen) = rememberPreference(AccountNoticeSeenKey, defaultValue = false)

    // The account's YouTube channels, its own and its Brand Accounts', and the one the app uses
    // (AccountChannels). Kept, so the row is there at once, and asked again each time this page
    // opens signed in: a channel made or left since, and an account signed in before the app asked.
    val channelsKept by rememberPreference(AccountChannelsKey, "")
    val channels = remember(channelsKept) { AccountChannels.decode(channelsKept) }
    val channelInUse = remember(channels, dataSyncId) { AccountChannels.inUse(channels, dataSyncId) }
    var showChannels by remember { mutableStateOf(false) }
    val appScope = LocalAppScope.current
    val syncUtils = LocalSyncUtils.current
    LaunchedEffect(innerTubeCookie) {
        if (isLoggedIn && Unreleased.CHANNEL_SWITCHER) withContext(Dispatchers.IO) { AccountChannels.refresh(context.dataStore) }
    }

    // temp vars
    var showToken: Boolean by remember {
        mutableStateOf(false)
    }
    var showTokenEditor by remember {
        mutableStateOf(false)
    }

    PreferenceEntry(
        modifier = Modifier.tourTarget(Tour.SETTING_LOGIN).settingRow(R.string.login),
        title = { Text(if (isLoggedIn) accountName else stringResource(R.string.login)) },
        description = if (isLoggedIn) {
            accountEmail.takeIf { it.isNotEmpty() }
                ?: accountChannelHandle.takeIf { it.isNotEmpty() }
        } else null,
        icon = { Icon(Icons.Rounded.Person, null) },
        onClick = {
            setAccountNoticeSeen(true)
            navController.navigate("login")
        }
    )
    // The row used to snap in and out on login and logout.
    AnimatedVisibility(isLoggedIn) {
        Column {
            // Which channel of the account the app uses, where there is more than one. It comes in,
            // rather than snapping, when the list asked for as the page opens brings a second one.
            AnimatedVisibility(Unreleased.CHANNEL_SWITCHER && AccountChannels.choice(channels)) {
                PreferenceEntry(
                    modifier = Modifier.settingRow(R.string.youtube_channel),
                    title = { Text(stringResource(R.string.youtube_channel)) },
                    description = channelInUse?.name,
                    icon = { ChannelPicture(url = channelInUse?.thumbnailUrl, size = 24.dp) },
                    onClick = { showChannels = true },
                )
            }
            PreferenceEntry(
                modifier = Modifier.settingRow(R.string.action_logout),
                title = { Text(stringResource(R.string.action_logout)) },
                icon = { Icon(Icons.AutoMirrored.Rounded.Logout, null) },
                onClick = {
                    forgetAccount(context)
                }
            )
        }
    }
    InfoLabel(text = stringResource(R.string.account_notice_body))

    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.token_hidden),
        title = {
            if (showToken) {
                Text(stringResource(R.string.token_shown))
                Text(
                    text = if (isLoggedIn) innerTubeCookie else stringResource(R.string.not_logged_in),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Light,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1 // just give a preview so user knows it's at least there
                )
            } else {
                Text(stringResource(R.string.token_hidden))
            }
        },
        onClick = {
            if (showToken == false) {
                showToken = true
            } else {
                showTokenEditor = true
            }
        },
    )


    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */

    // Another channel picked: every request is its from now on, Home and the account's page load
    // again as it (AccountChannels.use), and its library comes in an automatic sync started now.
    if (showChannels) {
        ChannelDialog(
            channels = channels,
            selected = channelInUse,
            onPick = { channel ->
                showChannels = false
                if (AccountChannels.idOf(dataSyncId) != channel.id) {
                    appScope.launch {
                        AccountChannels.use(context.dataStore, channel)
                        syncUtils.startAutoSync()
                    }
                }
            },
            onDismiss = { showChannels = false },
        )
    }

    if (showTokenEditor) {
        val text =
            "***INNERTUBE COOKIE*** =${innerTubeCookie}\n\n***VISITOR DATA*** =${visitorData}\n\n***DATASYNC ID*** =${dataSyncId}\n\n***ACCOUNT NAME*** =${accountName}\n\n***ACCOUNT EMAIL*** =${accountEmail}\n\n***ACCOUNT CHANNEL HANDLE*** =${accountChannelHandle}"
        TextFieldDialog(
            modifier = Modifier,
            initialTextFieldValue = TextFieldValue(text),
            onDone = { data ->
                // Signing in by hand, with the same note on the page behind this dialog.
                setAccountNoticeSeen(true)
                data.split("\n").forEach {
                    if (it.startsWith("***INNERTUBE COOKIE*** =")) {
                        onInnerTubeCookieChange(it.substringAfter("***INNERTUBE COOKIE*** ="))
                    } else if (it.startsWith("***VISITOR DATA*** =")) {
                        onVisitorDataChange(it.substringAfter("***VISITOR DATA*** ="))
                    } else if (it.startsWith("***DATASYNC ID*** =")) {
                        onDataSyncIdChange(it.substringAfter("***DATASYNC ID*** ="))
                    } else if (it.startsWith("***ACCOUNT NAME*** =")) {
                        onAccountNameChange(it.substringAfter("***ACCOUNT NAME*** ="))
                    } else if (it.startsWith("***ACCOUNT EMAIL*** =")) {
                        onAccountEmailChange(it.substringAfter("***ACCOUNT EMAIL*** ="))
                    } else if (it.startsWith("***ACCOUNT CHANNEL HANDLE*** =")) {
                        onAccountChannelHandleChange(it.substringAfter("***ACCOUNT CHANNEL HANDLE*** ="))
                    }
                }
            },
            onDismiss = { showTokenEditor = false },
            singleLine = false,
            maxLines = 20,
            // The cookie line alone, as onDone saves it: empty (no account, the other lines edited)
            // or one that signs in. The whole text was parsed instead, and the answer ignored.
            isInputValid = { text ->
                val cookie = text.lineSequence().firstOrNull { it.startsWith("***INNERTUBE COOKIE*** =") }
                    ?.substringAfter("***INNERTUBE COOKIE*** =").orEmpty()
                text.isNotEmpty() && (cookie.isEmpty() || "SAPISID" in parseCookieString(cookie))
            },
            extraContent = {
                InfoLabel(text = stringResource(R.string.token_adv_login_description))
            }
        )
    }
}

@Composable
fun ColumnScope.AccountExtrasFrag() {
    val (useLoginForBrowse, onUseLoginForBrowseChange) = rememberPreference(UseLoginForBrowse, true)

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.use_login_for_browse),
        title = { Text(stringResource(R.string.use_login_for_browse)) },
        description = stringResource(R.string.use_login_for_browse_desc),
        icon = { Icon(Icons.Rounded.Person, null) },
        checked = useLoginForBrowse,
        onCheckedChange = {
            YouTube.useLoginForBrowse = it
            onUseLoginForBrowseChange(it)
        }
    )
}

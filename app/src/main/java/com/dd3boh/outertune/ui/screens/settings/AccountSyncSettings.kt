/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 O‌ute‌rTu‌ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.screens.settings

import com.dd3boh.outertune.ui.component.FloatingTopBar

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.component.ColumnWithContentPadding
import com.dd3boh.outertune.ui.component.PreferenceGroupTitle
import com.dd3boh.outertune.ui.screens.settings.fragments.AccountExtrasFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.AccountFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.DiscordFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.LastFmFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.ListenBrainzFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.SyncAutoFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.SyncManualFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.SyncParamsFrag

@SuppressLint("PrivateResource")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSyncSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    ColumnWithContentPadding(
        modifier = Modifier.fillMaxHeight(),
        columnModifier = Modifier
            .padding(horizontal = 16.dp)
    ) {
        PreferenceGroupTitle(
            title = stringResource(R.string.account)
        )

        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            AccountFrag(navController)
        }
        Spacer(modifier = Modifier.height(16.dp))

        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            AccountExtrasFrag()
        }
        Spacer(modifier = Modifier.height(16.dp))

        PreferenceGroupTitle(
            title = stringResource(R.string.grp_lastfm)
        )
        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            LastFmFrag(navController)
        }
        Spacer(modifier = Modifier.height(16.dp))

        // In place of Last.fm, whose API wants a paid plan from 1 Dec 2026.
        if (Unreleased.LISTENBRAINZ) {
            PreferenceGroupTitle(
                title = stringResource(R.string.grp_listenbrainz)
            )
            ElevatedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                ListenBrainzFrag()
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // What plays, on the person's Discord profile, after the services that keep what was played.
        if (Unreleased.DISCORD_PRESENCE) {
            PreferenceGroupTitle(
                title = stringResource(R.string.grp_discord)
            )
            ElevatedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                DiscordFrag(navController)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        PreferenceGroupTitle(
            title = stringResource(R.string.grp_sync)
        )

        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            SyncAutoFrag()
        }
        Spacer(modifier = Modifier.height(16.dp))

        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            SyncManualFrag()
        }
        Spacer(modifier = Modifier.height(16.dp))

        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            SyncParamsFrag()
        }
    }

    FloatingTopBar(title = stringResource(R.string.grp_account_sync), navController = navController)
}


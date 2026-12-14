/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_ONE
import com.dd3boh.outertune.R
import com.dd3boh.outertune.playback.SmartShuffle

/**
 * What a screen reader says for the player's own buttons, which are pictures with nothing
 * written on them. The mini player's three were named in 0.11.1; the full player's shuffle,
 * previous, play, next, repeat and heart, and the same row in the queue, had no name at all.
 * The words are the ones the notification's buttons already carry, so they are translated.
 */
internal fun Modifier.named(name: String): Modifier = semantics {
    contentDescription = name
    role = Role.Button
}

/**
 * The two buttons that jump back and on within the song, shown when a seek step is set. In
 * Media3's own words for them, the ones its notification buttons carry, so they are translated.
 */
@Composable
internal fun seekBackName(): String = stringResource(androidx.media3.session.R.string.media3_controls_seek_back_description)

@Composable
internal fun seekForwardName(): String = stringResource(androidx.media3.session.R.string.media3_controls_seek_forward_description)

/** Shuffle is said as it stands, like the picture: on or off. */
@Composable
internal fun shuffleName(on: Boolean): String =
    stringResource(if (on) R.string.action_shuffle_on else R.string.action_shuffle_off)

/** The same with Smart Shuffle's third step (Unreleased.SMART_SHUFFLE): "Smart Shuffle on". */
@Composable
internal fun shuffleName(step: SmartShuffle.Step): String = when (step) {
    SmartShuffle.Step.SMART -> stringResource(R.string.action_shuffle_smart)
    else -> shuffleName(step != SmartShuffle.Step.OFF)
}

/** Repeat as it stands: off, the queue, or the one song. */
@Composable
internal fun repeatName(mode: Int): String = stringResource(
    when (mode) {
        REPEAT_MODE_ALL -> R.string.repeat_mode_all
        REPEAT_MODE_ONE -> R.string.repeat_mode_one
        else -> R.string.repeat_mode_off
    }
)

/** The heart says what a tap on it does. The one at the head of an album, a playlist or an artist says it too. */
@Composable
internal fun likeName(liked: Boolean): String =
    stringResource(if (liked) R.string.action_remove_like else R.string.action_like)

/** The play button of a guest who listens in a room (RoomListen) says what a tap on it does: mute, or unmute. */
@Composable
internal fun muteName(muted: Boolean): String =
    stringResource(if (muted) R.string.together_unmute else R.string.together_mute)

/** Play says what a tap on it does. Ended, a tap plays again. */
@Composable
internal fun playPauseName(playing: Boolean): String =
    stringResource(if (playing) R.string.widget_pause else R.string.widget_play)

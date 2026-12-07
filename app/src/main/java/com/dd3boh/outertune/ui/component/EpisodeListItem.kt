/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.podcasts.EpisodeProgress
import com.dd3boh.outertune.ui.component.items.ItemThumbnail
import com.dd3boh.outertune.utils.joinByBullet
import com.zionhuang.innertube.pages.PodcastEpisode

/**
 * One episode on a podcast's page (Unreleased.PODCASTS), as YouTube Music lists them: its cover, its title on two lines,
 * its notes on two, and one line under them, "3d ago • 24 min" while new, "3d ago • 13 min left" with a thin bar once
 * started, "3d ago • Played" with a check once finished. The one playing has the playing bars on its cover, as a song.
 */
@Composable
fun EpisodeListItem(
    episode: PodcastEpisode,
    place: EpisodeEntity?,
    isActive: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    trailingContent: @Composable RowScope.() -> Unit = {},
) {
    val state = EpisodeProgress.state(place)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(if (isActive) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
            .padding(vertical = 6.dp)
    ) {
        ItemThumbnail(
            thumbnailUrl = episode.song.thumbnail,
            isActive = isActive,
            isPlaying = isPlaying,
            shape = RoundedCornerShape(ThumbnailCornerRadius),
            // An episode's picture is a video's frame: filled, as YouTube Music crops it.
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .padding(6.dp)
                .size(ListThumbnailSize)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = episode.song.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            episode.notes?.let { notes ->
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state == EpisodeProgress.State.Played) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                // Where it stands first, then when it came out: on a narrow line the date is what gets cut, never the
                // time left ("Il reste 1 h 16 min" at font 1.3).
                Text(
                    text = joinByBullet(stateLine(state, episode.durationText), episode.date),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val fraction = (state as? EpisodeProgress.State.Started)?.fraction
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth(0.5f)
                        .height(3.dp),
                )
            }
        }
        trailingContent()
    }
}

/** What the line says after the date: its length while new, the time left once started, Played once finished. */
@Composable
private fun stateLine(state: EpisodeProgress.State, durationText: String?): String? = when (state) {
    EpisodeProgress.State.New -> durationText
    EpisodeProgress.State.Played -> stringResource(R.string.podcast_played)
    is EpisodeProgress.State.Started -> state.minutesLeft?.let { stringResource(R.string.podcast_time_left, minutesText(it)) } ?: durationText
}

/** "24 min", "1 hr 16 min", "2 hr" on the hour: in YouTube's own way in each language. */
@Composable
fun minutesText(minutes: Int): String {
    val (hours, rest) = EpisodeProgress.hoursAndMinutes(minutes)
    return when {
        hours == 0 -> stringResource(R.string.podcast_minutes, rest)
        rest == 0 -> stringResource(R.string.podcast_hours, hours)
        else -> stringResource(R.string.podcast_hours_minutes, hours, rest)
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.skye.intertune.wear.R
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.Ref

/** Covers in a row are this big, as Material 3's large icon in a button. */
val RowCoverSize = 32.dp

/**
 * One row of a list: a cover or an icon on the left, a title and a second line. Every list on the
 * watch is made of these, so the Start screen, a playlist, the queue and search results read the same.
 */
@Composable
fun TransformingLazyColumnItemScope.ItemButton(
    title: String,
    second: String?,
    spec: TransformationSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    titleColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    // One line for a song or a list, cut short as on the phone; two for the words of an action.
    titleLines: Int = 1,
    leading: (@Composable BoxScope.() -> Unit)? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().transformedHeight(this, spec),
        enabled = enabled,
        colors = colors,
        contentPadding = if (leading != null) ButtonDefaults.ButtonWithLargeIconContentPadding else ButtonDefaults.ContentPadding,
        transformation = SurfaceTransformation(spec),
        icon = leading,
        secondaryLabel = second?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(title, color = titleColor, maxLines = titleLines, overflow = TextOverflow.Ellipsis) },
    )
}

/**
 * A song. The one playing wears the song's colour and a small play mark on its cover, never the
 * sound bars: in InterTune those mean song recognition.
 */
@Composable
fun TransformingLazyColumnItemScope.SongRow(
    song: Item,
    playing: Boolean,
    spec: TransformationSpec,
    onClick: () -> Unit,
    enabled: Boolean = true,
    second: String = song.artist,
) {
    ItemButton(
        title = song.title,
        second = second,
        spec = spec,
        onClick = onClick,
        enabled = enabled,
        titleColor = if (playing) MaterialTheme.colorScheme.primary else Color.Unspecified,
        leading = { PlayingCover(song.artId, playing) },
    )
}

@Composable
private fun PlayingCover(artId: String, playing: Boolean) {
    Box(Modifier.size(RowCoverSize)) {
        Cover(artId, RowCoverSize)
        if (playing) {
            val colors = MaterialTheme.colorScheme
            Box(
                Modifier
                    .offset(18.dp, 18.dp)
                    .size(15.dp)
                    .border(1.5.dp, colors.surfaceContainer, CircleShape)
                    .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.play), contentDescription = null, modifier = Modifier.size(12.dp), tint = colors.onPrimary)
            }
        }
    }
}

/** A playlist, an album or Liked songs, with how many songs it holds. */
@Composable
fun TransformingLazyColumnItemScope.ListRow(list: Item, spec: TransformationSpec, onClick: () -> Unit, enabled: Boolean = true) {
    val liked = list.ref.kind == Ref.Kind.LIKED_SONGS
    ItemButton(
        title = if (liked) stringResource(R.string.liked_songs) else list.title,
        second = songCount(list.songCount),
        spec = spec,
        onClick = onClick,
        enabled = enabled,
        leading = {
            if (liked) {
                IconSlot(R.drawable.favorite)
            } else {
                Cover(list.artId, RowCoverSize)
            }
        },
    )
}

/** A radio to start: from a song (the one playing, most often) or from an artist. */
@Composable
fun TransformingLazyColumnItemScope.RadioRow(radio: Item, playingSongId: String?, spec: TransformationSpec, onClick: () -> Unit, enabled: Boolean = true) {
    val second = when {
        radio.ref.kind == Ref.Kind.ARTIST -> stringResource(R.string.artist)
        radio.ref.id == playingSongId -> stringResource(R.string.song_playing)
        else -> radio.artist
    }
    ItemButton(title = radio.title, second = second, spec = spec, onClick = onClick, enabled = enabled, leading = { IconSlot(R.drawable.radio) })
}

/** An icon where a cover would be, so it lines up with the covers above and below it. */
@Composable
fun IconSlot(icon: Int, tint: Color = MaterialTheme.colorScheme.primary) {
    Box(Modifier.size(RowCoverSize), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = tint)
    }
}

@Composable
fun TransformingLazyColumnItemScope.Header(text: String, spec: TransformationSpec, second: String? = null) {
    ListHeader(
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
    ) {
        if (second == null) {
            Text(text)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text)
                Text(second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun songCount(count: Int): String = pluralStringResource(R.plurals.n_songs, count, count)

/**
 * While the phone is away: what the list below is (the last copy the phone sent), in words that
 * may take two or three lines, and a small button to try again.
 */
fun TransformingLazyColumnScope.awayNote(words: Int, spec: TransformationSpec, onRetry: () -> Unit) {
    item(contentType = "away") {
        ListHeader(
            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
            transformation = SurfaceTransformation(spec),
        ) {
            Text(
                stringResource(words),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    item(contentType = "away") {
        CompactButton(
            onClick = onRetry,
            modifier = Modifier.transformedHeight(this, spec),
            transformation = SurfaceTransformation(spec),
            colors = ButtonDefaults.filledTonalButtonColors(),
            icon = { Icon(painterResource(R.drawable.refresh), contentDescription = null, modifier = Modifier.size(ButtonDefaults.SmallIconSize)) },
            label = { Text(stringResource(R.string.try_again), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }
}

/**
 * The words on a button at the bottom edge, with an icon in front when both fit on one line. A
 * long word (French, or large text) drops the icon, and if it still does not fit it is drawn a
 * little smaller, never broken in the middle.
 */
@Composable
fun EdgeLabel(text: String, icon: Int? = null) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        fun widthOf(words: String) = with(density) { measurer.measure(words, style, maxLines = 1, softWrap = false).size.width.toDp() }
        val withIcon = icon != null && widthOf(text) + EdgeIconRoom <= maxWidth
        val longestWord = text.split(' ').maxOf { widthOf(it) }
        val shrink = if (longestWord > maxWidth) (maxWidth / longestWord).coerceAtLeast(0.75f) else 1f
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (withIcon) {
                Icon(painterResource(icon!!), contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(6.dp))
            }
            val sized = if (shrink < 1f && style.fontSize.isSpecified && style.lineHeight.isSpecified) {
                style.copy(fontSize = style.fontSize * shrink, lineHeight = style.lineHeight * shrink)
            } else {
                style
            }
            Text(text, textAlign = TextAlign.Center, style = sized)
        }
    }
}

private val EdgeIconRoom = 30.dp

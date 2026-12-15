/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.search

import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.view.textclassifier.TextClassifier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.SuggestionItemHeight
import com.dd3boh.outertune.together.RoomCode
import com.dd3boh.outertune.ui.component.SearchBarIconOffsetX
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.utils.OtherLink
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.YouTubeLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Link you copied" at the top of an empty search (Unreleased.YOUTUBE_LINKS), the way Chrome offers one in its address
 * bar (ClipboardImpl.java, clipboard_recent_content.cc): a link copied in the last 3 minutes, until it's opened.
 *
 * From Android 12 the phone says "InterTune pasted from your clipboard" whenever an app reads what was copied, and not
 * when it only asks what kind of thing it is. So as the search opens only the kind is looked at: text Android's own
 * classifier is sure is a link. What was copied is read on a tap, a paste the person asked for. Android 8 to 11 say
 * nothing: the text is read as the search opens, and only a link that opens something is offered. Android 7 doesn't say
 * when something was copied, so nothing is offered there. Looked at only while the search is open, read off the main
 * thread, never a file a clip points at, and sent nowhere.
 */
object CopiedLink {
    /** How long after the copy a link is offered: Chrome's time on Android. */
    const val FRESH_MS = 3 * 60 * 1000L

    /** The classifier's confidence over which Chrome takes text for a link (ClipboardImpl.hasUrl). */
    const val LINK_SCORE = 0.99f

    /**
     * What the phone says of what was copied, as [look] reads it. [linkScore] is the classifier's confidence that the text
     * is a link, from Android 12, null until it has looked. [text] is read before Android 12 only.
     */
    data class Facts(
        /** Android's version: Build.VERSION.SDK_INT. */
        val sdk: Int,
        /** When it was copied, in System.currentTimeMillis's time; 0 where Android doesn't say. */
        val copiedAt: Long,
        /** Plain text. */
        val isText: Boolean,
        /** Marked a link by the app it was copied from (text/uri-list). */
        val isLinkType: Boolean = false,
        /** Marked sensitive by the app it was copied from, a password manager say. */
        val sensitive: Boolean = false,
        val linkScore: Float? = null,
        val text: String? = null,
    )

    /**
     * Whether to offer what [facts] say was copied, at [now], when the copy opened last was made at [usedAt]. Before
     * Android 12, a link a tap opens ([opens]), a room's invite with them: rooms are there on every Android the row is.
     */
    fun offer(facts: Facts, now: Long, usedAt: Long?): Boolean {
        // Android 7 doesn't say when something was copied: an old link would be offered for ever.
        if (facts.sdk < Build.VERSION_CODES.O || facts.copiedAt <= 0) return false
        // Opened once already: not offered again.
        if (facts.copiedAt == usedAt) return false
        if (now - facts.copiedAt !in 0..FRESH_MS) return false
        if (facts.sensitive) return false
        return if (facts.sdk >= Build.VERSION_CODES.S) {
            facts.isLinkType || (facts.isText && (facts.linkScore ?: 0f) > LINK_SCORE)
        } else {
            (facts.isText || facts.isLinkType) && facts.text?.let { opens(it) } != null
        }
    }

    /** A YouTube address written with no https:// in front, as chats show them: youtu.be/..., www.youtube.com/watch?v=... */
    private val BARE_YOUTUBE = Regex("""^(?:(?:www\.|m\.|music\.)?youtube\.com|youtu\.be)/""", RegexOption.IGNORE_CASE)

    /**
     * What a tap on the row opens for [copied], or null when it opens nothing, which is said and never searched as words:
     * the text when it holds a link the app opens (YouTubeLink.parse) or, with [rooms], a room's invite (RoomCode.inviteIn);
     * else the same with https:// in front of a bare YouTube address, which the classifier takes for a link and parse
     * doesn't.
     */
    fun opens(copied: String, rooms: Boolean = true): String? {
        val text = copied.trim()
        if (YouTubeLink.parse(text) != null || (rooms && RoomCode.inviteIn(text) != null)) return text
        // A song of another music service, found on YouTube Music once opened (Unreleased.SHARE_ANY_LINK).
        if (Unreleased.SHARE_ANY_LINK && OtherLink.parse(text) != null) return text
        if (!BARE_YOUTUBE.containsMatchIn(text)) return null
        return "https://$text".takeIf { YouTubeLink.parse(it) != null }
    }

    /** When the copy opened last was made: kept while the app runs, so it isn't offered again. */
    @Volatile
    var usedAt: Long? = null

    /** The schemes of a clip's address that are read as a link: never content:// or file://, which would open a file. */
    private val LINK_SCHEMES = setOf("http", "https", YouTubeLink.OWN_SCHEME)

    /**
     * What the phone says of what was copied now, as [offer] needs it, or null when nothing was. Asks only what kind of
     * thing it is from Android 12, where reading it would say so on screen; reads the text before that, a text or a
     * link only. Off the main thread.
     */
    fun look(clipboard: ClipboardManager): Facts? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val description = clipboard.primaryClipDescription ?: return null
        val score = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            description.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE
        ) {
            description.getConfidenceScore(TextClassifier.TYPE_URL)
        } else {
            null
        }
        val isText = description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)
        val isLinkType = description.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST)
        return Facts(
            sdk = Build.VERSION.SDK_INT,
            copiedAt = description.timestamp,
            isText = isText,
            isLinkType = isLinkType,
            // ClipDescription.EXTRA_IS_SENSITIVE, named from Android 13: apps set it before that too.
            sensitive = description.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true,
            linkScore = score,
            // Read here before Android 12 only, where the phone says nothing of it, and only a text or a link: a picture
            // or a file is never read.
            text = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && (isText || isLinkType)) read(clipboard) else null,
        )
    }

    /**
     * What was copied, read now: before Android 12 as the search opens, from Android 12 only on a tap; off the main thread
     * both times. Its text, or the address it is when that's a web or app link: a clip that points at a file is never
     * opened.
     */
    fun read(clipboard: ClipboardManager): String? {
        val item = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
        val text = item.text?.toString() ?: item.uri?.takeIf { it.scheme?.lowercase() in LINK_SCHEMES }?.toString()
        return text?.trim()?.takeIf { it.isNotEmpty() }
    }
}

/** The link offered, read when it's used: see [CopiedLink]. */
@Stable
class CopiedLinkOffer internal constructor(
    /** When it was copied. */
    val copiedAt: Long,
    /** The text, read already before Android 12; null from Android 12, where it's read on the tap. */
    private val text: String?,
    private val clipboard: ClipboardManager,
) {
    /** Taken by a tap, either way in: the row goes. */
    var gone by mutableStateOf(false)
        private set

    /** Taken, on the tap, by the arrow as much as the row: the row goes, and this copy isn't offered again. */
    fun take() {
        CopiedLink.usedAt = copiedAt
        gone = true
    }

    /** What was copied, for the tap: read now from Android 12. Off the main thread. */
    fun read(): String? = text ?: CopiedLink.read(clipboard)
}

/**
 * The link copied in the last 3 minutes, while this is composed (the search open), or null. Looked at as the search
 * opens and again as the app comes back with it open: Android 10 and later show an app the clipboard only while its
 * window has focus, and a link copied in another app meanwhile is the one people want.
 */
@Composable
fun rememberCopiedLink(): CopiedLinkOffer? {
    val context = LocalContext.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var offer by remember { mutableStateOf<CopiedLinkOffer?>(null) }
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@LaunchedEffect
        val facts = withContext(Dispatchers.IO) { runCatching { CopiedLink.look(clipboard) }.getOrNull() }
        offer = facts?.takeIf { CopiedLink.offer(it, System.currentTimeMillis(), CopiedLink.usedAt) }
            ?.let { CopiedLinkOffer(it.copiedAt, it.text, clipboard) }
    }
    return offer?.takeIf { !it.gone }
}

/**
 * The row in its place over the search's lists, while [shown] (nothing typed). It comes a moment after the search opens,
 * so it opens and fades in, and goes the same way: a row that pops in pushes the history down at once. A tap takes the
 * offer, the row's or the arrow's, then [onOpen] or [onFill] reads it.
 */
@Composable
fun CopiedLinkSlot(
    offer: CopiedLinkOffer?,
    shown: Boolean,
    onOpen: (CopiedLinkOffer) -> Unit,
    onFill: (CopiedLinkOffer) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = offer != null && shown,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        CopiedLinkRow(
            onOpen = { offer?.let { it.take(); onOpen(it) } },
            onFill = { offer?.let { it.take(); onFill(it) } },
            modifier = modifier,
        )
    }
}

/** "Link you copied", in the look of the search history's rows: a tap opens it, the arrow puts it in the field. */
@Composable
fun CopiedLinkRow(
    onOpen: () -> Unit,
    onFill: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(SuggestionItemHeight)
            .clickable(onClick = onOpen)
            .padding(end = SearchBarIconOffsetX)
    ) {
        Icon(
            Icons.Rounded.ContentPaste,
            contentDescription = null,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .alpha(0.5f)
        )
        Text(
            text = stringResource(R.string.copied_link),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onFill,
            modifier = Modifier.alpha(0.5f)
        ) {
            // Named for TalkBack, which read it as a bare "Button": it puts the link in the field to edit.
            Icon(
                Icons.Rounded.ArrowOutward,
                contentDescription = stringResource(R.string.edit)
            )
        }
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.LyricsTranslateAddressKey
import com.dd3boh.outertune.constants.LyricsTranslateButtonKey
import com.dd3boh.outertune.constants.LyricsTranslateLanguageKey
import com.dd3boh.outertune.constants.LyricsTranslateModelKey
import com.dd3boh.outertune.constants.LyricsTranslateOnKey
import com.dd3boh.outertune.constants.LyricsTranslateProviderKey
import com.dd3boh.outertune.constants.LyricsTranslateShownKey
import com.dd3boh.outertune.constants.SYSTEM_DEFAULT
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.isNoLyrics
import com.dd3boh.outertune.lyrics.translate.LyricsTranslate
import com.dd3boh.outertune.lyrics.translate.LyricsTranslating
import com.dd3boh.outertune.lyrics.translate.LyricsTranslation
import com.dd3boh.outertune.lyrics.translate.TranslateFailure
import com.dd3boh.outertune.lyrics.translate.TranslateProviders
import com.dd3boh.outertune.lyrics.translate.TranslateSetup
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.rememberPreference
import org.akanework.gramophone.logic.utils.SemanticLyrics

/**
 * Translate lyrics as the lyrics view has it (Unreleased.LYRICS_TRANSLATE), for the lyrics on screen: whether the
 * Translate button is on, the translation to show under the lines, and what is going on with it.
 *
 * @param lines each line's translation by the line, while the button is on and one is there for these lyrics.
 * @param fade how far the translation has faded in, read as it is drawn: from nothing as it comes from the provider.
 * @param again asks the provider again for these lyrics (Translate again in the lyrics menu); null with none shown.
 * @param keyless the provider needs no key (Kilo): its limit is an hour's, for everyone behind one address, and no credit.
 */
internal class LyricsTranslationNow(
    val shown: Boolean,
    val lines: Map<String, String>?,
    val asking: Boolean,
    val failure: TranslateFailure?,
    val fade: () -> Float,
    val toggle: () -> Unit,
    val retry: () -> Unit,
    val again: (() -> Unit)?,
    val keyless: Boolean,
)

/**
 * Translate lyrics for [lyrics], the lyrics on screen, of [song]: null while the switch in Settings is off, while
 * Translate button is off in the lyrics' menu (off by default: the button is there only once it's switched on there),
 * or while no key is kept, so the view has no button and nothing is asked; and on "Lyrics not found", which has nothing
 * to translate.
 *
 * The provider is asked only while the lyrics are seen: the player open, and the app in front. The view is composed
 * only while the player is open (BottomSheet draws its content only then), and it stays composed in the background,
 * where a song that changes is translated only from what is kept. When it is asked is TranslateAsking's: once the
 * lyrics have stayed on screen a moment, one request at a time, never without a connection.
 */
@Composable
internal fun rememberLyricsTranslation(lyrics: SemanticLyrics?, song: MediaMetadata?): LyricsTranslationNow? {
    val context = LocalContext.current
    val on by rememberPreference(LyricsTranslateOnKey, false)
    val button by rememberPreference(LyricsTranslateButtonKey, false)
    val (shown, onShownChange) = rememberPreference(LyricsTranslateShownKey, false)
    val provider by rememberPreference(LyricsTranslateProviderKey, "")
    val otherAddress by rememberPreference(LyricsTranslateAddressKey, "")
    val model by rememberPreference(LyricsTranslateModelKey, "")
    val language by rememberPreference(LyricsTranslateLanguageKey, "")
    val key = remember { LyricsTranslate.key(context) }
    val keySet by key.set.collectAsState()
    val keyVersion by key.version.collectAsState()
    val saves by LyricsTranslate.saves.collectAsState()
    val translating: LyricsTranslating = viewModel()
    val appLanguage = rememberAppTranslateLanguage()
    val setup = TranslateSetup(
        provider = provider,
        address = TranslateProviders.addressOf(provider, otherAddress).orEmpty(),
        model = model.trim(),
        language = language.ifBlank { appLanguage },
        keyVersion = keyVersion,
        saves = saves,
    )

    val sheet = LocalPlayerSheet.current
    val playerOpen by remember(sheet) { derivedStateOf { sheet == null || (!sheet.isCollapsed && !sheet.isDismissed) } }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val seen = playerOpen && lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val online = LocalNetworkConnected.current

    val sung = remember(lyrics) { LyricsTranslation.sung(lyrics) }
    // Since when these lyrics are on screen with this setup: they are asked for only once they have stayed a moment.
    // A Save in AI provider starts it again, so the request goes with the model just saved and not the one before it,
    // whose setting can come a moment after the Save.
    val seenSince = remember(sung, seen, setup) { SystemClock.elapsedRealtime() }
    val ready = on && button && keySet && setup.usable
    val retries = translating.retries
    LaunchedEffect(sung, ready, shown, setup, seen, online, retries) {
        if (!ready) {
            translating.stop()
            return@LaunchedEffect
        }
        if (shown && sung.isNotEmpty()) {
            translating.follow(context, sung, song?.title, song?.artists?.joinToString { it.name }, setup, seen, online, seenSince)
        }
    }

    // Fades in as it comes from the provider; a translation kept on the phone shows at once.
    val fade = remember { Animatable(1f) }
    val arrivals = translating.arrivals
    LaunchedEffect(arrivals) {
        if (arrivals == 0) return@LaunchedEffect
        fade.snapTo(0f)
        fade.animateTo(1f, tween(FADE_MS))
    }

    if (!on || !button || !keySet || (lyrics != null && isNoLyrics(lyrics))) return null
    val these = remember(sung, setup.language) { LyricsTranslation.cacheKey(LyricsTranslation.linesToAsk(sung), setup.language) }
    // What the translation says is about the lyrics on screen alone: a request or a failure of the song before is not
    // shown over the next one's lines.
    val mine = shown && translating.forKey == these
    val lines = translating.lines.takeIf { mine }
    return LyricsTranslationNow(
        shown = shown,
        lines = lines,
        asking = shown && translating.askingFor == these,
        failure = translating.failure.takeIf { mine },
        fade = { fade.value },
        toggle = { onShownChange(!shown) },
        retry = translating::again,
        again = if (!lines.isNullOrEmpty()) translating::again else null,
        keyless = setup.preset?.keyless == true,
    )
}

/** How long a translation takes to fade in as it comes. */
private const val FADE_MS = 450

/** A translation that does not fade: all there. */
internal val NoTranslationFade: () -> Float = { 1f }

/** The language "like the app" is: the one its words are in, English where it has none of the phone's. */
@Composable
internal fun rememberAppTranslateLanguage(): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        LyricsTranslation.forApp(AppLanguage.choiceFor(locale?.toLanguageTag()).takeIf { it != SYSTEM_DEFAULT })
    }
}

/**
 * The Translate button (文A), beside the lyrics' close and menu buttons, left of them so they keep their place. Off,
 * the plain icon as strong as theirs; on, it stands on the lit box the player's Repeat has (RepeatLook), and a ring
 * turns round it while the provider is asked. Told to TalkBack as Material's toggle button is, on or off, and as
 * translating while the provider is asked: the ring is the button's, not a thing of its own.
 */
@Composable
internal fun LyricsTranslateButton(now: LyricsTranslationNow, color: Color) {
    val haptic = LocalHapticFeedback.current
    val box = MaterialTheme.colorScheme.primary
    val translating = stringResource(R.string.lyrics_translating)
    Box(contentAlignment = Alignment.Center) {
        IconToggleButton(
            checked = now.shown,
            onCheckedChange = {
                haptic.tapTick()
                now.toggle()
            },
            modifier = Modifier
                .semantics { if (now.asking) stateDescription = translating }
                .drawBehind {
                    if (now.shown) {
                        val side = BOX_SIDE.toPx()
                        drawRoundRect(
                            color = box,
                            topLeft = Offset((size.width - side) / 2, (size.height - side) / 2),
                            size = Size(side, side),
                            cornerRadius = CornerRadius(side * BOX_CORNER),
                        )
                    }
                },
        ) {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = stringResource(R.string.lyrics_translation),
                tint = if (now.shown) MaterialTheme.colorScheme.onPrimary else color,
            )
        }
        if (now.asking) {
            CircularProgressIndicator(
                color = color,
                strokeWidth = 2.dp,
                modifier = Modifier
                    .size(RING)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/** The lit box behind the icon: about Repeat's, which reaches a little past its icon. */
private val BOX_SIDE = 34.dp

/** Its corner as a share of its side, Repeat's (RepeatLook.BOX_CORNER). */
private const val BOX_CORNER = 12f / 38f

/** The ring that turns round the box while the provider is asked. */
private val RING = 42.dp

/**
 * A line's translation, under it and under its Latin line: the Latin line's size, regular weight under the bold
 * lyrics, in the line's colour and dimming, set out like the lines. Read the way its own letters go
 * (TextDirection.Content), so Arabic or Hebrew reads right to left in an app in any language.
 */
@Composable
internal fun LyricsTranslationLine(
    text: String,
    fontSize: TextUnit,
    color: Color,
    textAlign: TextAlign,
    dimmed: Float,
    fade: () -> Float,
) {
    Text(
        text = text,
        fontSize = fontSize,
        color = color,
        fontWeight = FontWeight.Normal,
        textAlign = textAlign,
        style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        // The fade is read as the line is drawn, so it composes nothing while it runs.
        modifier = Modifier.graphicsLayer { alpha = dimmed * fade() },
    )
}

/**
 * Why the lyrics on screen have no translation, over their foot (NoteCard, the app's notes): the cause in plain words,
 * Retry, and AI provider where a key, a model or these lyrics were turned down, or a [keyless] provider's free limit is
 * reached. No connection is the quiet line Home has for it, not a card: songs translated before still show, and the rest
 * wait for the connection.
 */
@Composable
internal fun LyricsTranslateNote(
    failure: TranslateFailure,
    keyless: Boolean,
    onProvider: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val freeLimit = failure == TranslateFailure.LIMIT && keyless
    val (icon, title, body) = when (failure) {
        TranslateFailure.OFFLINE -> {
            UnreachableLine(onRetry, modifier, text = stringResource(R.string.lyrics_translate_err_offline_title))
            return
        }
        TranslateFailure.KEY -> Triple(Icons.Rounded.Key, R.string.lyrics_translate_err_key_title, R.string.lyrics_translate_err_key_body)
        TranslateFailure.SETUP -> Triple(Icons.Rounded.Tune, R.string.lyrics_translate_err_setup_title, R.string.lyrics_translate_err_setup_body)
        TranslateFailure.SONG -> Triple(Icons.Rounded.SubtitlesOff, R.string.lyrics_translate_err_song_title, R.string.lyrics_translate_err_song_body)
        TranslateFailure.LIMIT ->
            if (freeLimit) Triple(Icons.Rounded.HourglassEmpty, R.string.lyrics_translate_err_limit_free_title, R.string.lyrics_translate_err_limit_free_body)
            else Triple(Icons.Rounded.HourglassEmpty, R.string.lyrics_translate_err_limit_title, R.string.lyrics_translate_err_limit_body)
        TranslateFailure.PROVIDER -> Triple(Icons.Rounded.ErrorOutline, R.string.lyrics_translate_err_provider_title, R.string.lyrics_translate_err_provider_body)
    }
    NoteCard(icon = icon, title = stringResource(title), body = stringResource(body), modifier = modifier) {
        NoteButton(stringResource(R.string.retry), onRetry)
        // Where the fix is another key, another model or another provider.
        if (freeLimit || failure == TranslateFailure.KEY || failure == TranslateFailure.SETUP || failure == TranslateFailure.SONG) {
            NoteButton(stringResource(R.string.lyrics_translate_provider), onProvider)
        }
    }
}

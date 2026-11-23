/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.lyrics.UnisonCredit

/**
 * The credit lyrics from Unison carry (UnisonCredit), as one quiet line under their last line, where music apps put
 * "Written by": "Lyrics from Unison · submitted by" the submitter, each part a link that opens in the browser, to the
 * lyric's page and to the submitter's. Unison's licence asks for it wherever its lyrics show.
 */
@Composable
fun LyricsCreditLine(
    credit: UnisonCredit,
    color: Color,
    fontSize: TextUnit,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val from = stringResource(R.string.lyrics_unison_credit)
    val by = credit.submitter?.let { stringResource(R.string.lyrics_unison_submitted_by, it) }
    val text = remember(credit, from, by, uriHandler) {
        buildAnnotatedString {
            fun linked(url: String?, words: String) {
                if (url == null) {
                    append(words)
                    return
                }
                withLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)),
                        // Wrapped, since a phone with nothing that opens the address would otherwise throw on the tap.
                        linkInteractionListener = { runCatching { uriHandler.openUri(url) } },
                    )
                ) { append(words) }
            }
            linked(credit.songLink, from)
            if (by != null) {
                append(" · ")
                linked(credit.submitterLink, by)
            }
        }
    }
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        textAlign = textAlign,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)
    )
}

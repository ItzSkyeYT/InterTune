/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The lyrics view's translation (Unreleased.LYRICS_TRANSLATE), kept outside the view as LyricsPicking is: the player
 * makes the view anew when it turns between its upright and its sideways layout, and a turn of the phone kept neither
 * the translation nor its request.
 *
 * For the lyrics on screen, the translation kept on the phone shows at once, offline too. Without one, and only
 * while the lyrics are seen, the provider is asked, one request at a time; a song that changes cancels the request of
 * the last one. A request already sent when the player closes is let finish and kept, so it was not paid for in vain.
 * A key or a model turned down stops the asking until the setup changes; a provider that says to wait is not asked
 * again for a minute.
 */
class LyricsTranslating : ViewModel() {
    /** The lyrics [lines] are the translation of (LyricsTranslation.cacheKey), or null for none yet. */
    var forKey by mutableStateOf<String?>(null)
        private set

    /** Each line's translation by the line, for the lyrics of [forKey]; null while there is none. */
    var lines by mutableStateOf<Map<String, String>?>(null)
        private set

    /** Counted up each time a translation comes from the provider, for the view to fade it in. */
    var arrivals by mutableIntStateOf(0)
        private set

    /** True while the provider is asked. */
    var asking by mutableStateOf(false)
        private set

    /** Why the last request failed, for the note over the lyrics, or null. */
    var failure by mutableStateOf<TranslateFailure?>(null)
        private set

    private var job: Job? = null
    private var jobKey: String? = null

    /** The setup a key or a model was turned down with: nothing is asked with it again. */
    private var stoppedAt: TranslateSetup? = null

    /** Until when the provider said to wait, on the clock that counts from the phone's start. */
    private var waitUntil = 0L

    /** The last lyrics wanted, for Retry and Translate again. */
    private var last: Ask? = null

    private class Ask(val context: Context, val sung: List<String>, val title: String?, val artist: String?, val setup: TranslateSetup)

    /**
     * The translation of [sung], the sung lines of the lyrics on screen, with [setup]: the one kept at once, else the
     * provider's when [mayAsk] (the lyrics are seen) and nothing holds it back. [title] and [artist] go with the lines.
     */
    fun want(context: Context, sung: List<String>, title: String?, artist: String?, setup: TranslateSetup, mayAsk: Boolean) {
        start(Ask(context.applicationContext, sung, title, artist, setup), mayAsk, again = false)
    }

    /** Asks the provider again for the last lyrics wanted, past the translation kept and any wait: Retry, Translate again. */
    fun again() {
        last?.let { start(it, mayAsk = true, again = true) }
    }

    /** Stops a request under way: the switch was turned off, or the key removed. */
    fun stop() {
        job?.cancel()
        job = null
        jobKey = null
        asking = false
    }

    private fun start(ask: Ask, mayAsk: Boolean, again: Boolean) {
        last = ask
        val asked = LyricsTranslation.linesToAsk(ask.sung)
        val key = LyricsTranslation.cacheKey(asked, ask.setup.language)
        if (!again && key == forKey && lines != null) return
        if (!again && key == jobKey && job?.isActive == true) return
        stop()
        if (key != forKey) {
            forKey = key
            lines = null
            // A key or a model turned down is still turned down; anything else was about the last lyrics.
            if (failure != TranslateFailure.KEY && failure != TranslateFailure.SETUP) failure = null
        }
        jobKey = key
        job = viewModelScope.launch {
            try {
                translate(ask, asked, key, mayAsk, again)
            } finally {
                if (jobKey == key) asking = false
            }
        }
    }

    private suspend fun translate(ask: Ask, asked: List<String>, key: String, mayAsk: Boolean, again: Boolean) {
        if (asked.isEmpty()) {
            lines = emptyMap()
            return
        }
        val cache = LyricsTranslate.cache(ask.context)
        if (!again) {
            val kept = withContext(Dispatchers.IO) { cache.read(key) }
            if (kept != null) {
                lines = kept.lines
                failure = null
                return
            }
        }
        if (!mayAsk || !ask.setup.usable) return
        if (again) {
            stoppedAt = null
            waitUntil = 0L
        }
        if (stoppedAt == ask.setup) return
        stoppedAt = null
        val wait = waitUntil - SystemClock.elapsedRealtime()
        if (wait > 0) delay(wait)
        val secret = withContext(Dispatchers.IO) { LyricsTranslate.key(ask.context).open() } ?: return
        asking = true
        failure = null
        val language = LyricsTranslation.languageName(ask.setup.language)
        val translated = LinkedHashMap<String, String>()
        for (part in LyricsTranslation.asks(asked)) {
            val body = LyricsTranslation.body(ask.setup.model, part, language, ask.title, ask.artist)
            when (val answer = LyricsTranslate.client.translate(ask.setup.address, secret, body, ask.setup.preset)) {
                is TranslateClient.Answer.Ok -> translated += LyricsTranslation.read(answer.value, part)
                    ?: return failed(TranslateFailure.SETUP, ask.setup)
                is TranslateClient.Answer.Failed -> return failed(answer.failure, ask.setup)
            }
        }
        withContext(Dispatchers.IO) { cache.write(key, TranslateCache.Kept(ask.setup.model, translated)) }
        lines = translated
        failure = null
        asking = false
        arrivals += 1
    }

    private fun failed(kind: TranslateFailure, setup: TranslateSetup) {
        failure = kind
        asking = false
        when (kind) {
            TranslateFailure.KEY, TranslateFailure.SETUP -> stoppedAt = setup
            TranslateFailure.LIMIT -> waitUntil = SystemClock.elapsedRealtime() + WAIT_MS
            TranslateFailure.OFFLINE, TranslateFailure.PROVIDER -> Unit
        }
    }

    private companion object {
        /** How long a provider that said to wait is left alone. */
        const val WAIT_MS = 60_000L
    }
}

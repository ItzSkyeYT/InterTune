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
 * The view's effect follows the lyrics on screen ([follow]): the translation kept on the phone shows at once, offline
 * too, and without one the provider is asked when [TranslateAsking] says, which decides everything about when. A
 * request, once sent, is not cancelled when the song changes or the player closes: it finishes and is kept, so it was
 * not paid for in vain, and the next lyrics wait for it. Only turning Translate lyrics off or taking the key away
 * drops it ([stop]).
 */
class LyricsTranslating : ViewModel() {
    /** The lyrics on screen (LyricsTranslation.cacheKey): what [lines] and [failure] are about. */
    var forKey by mutableStateOf<String?>(null)
        private set

    /** Each line's translation by the line, for the lyrics of [forKey]; null while there is none. */
    var lines by mutableStateOf<Map<String, String>?>(null)
        private set

    /** Counted up each time a translation of the lyrics on screen comes from the provider, for the view to fade it in. */
    var arrivals by mutableIntStateOf(0)
        private set

    /** The lyrics the provider is being asked for, or null. */
    var askingFor by mutableStateOf<String?>(null)
        private set

    /** Why the lyrics of [forKey] have no translation, for the note over them, or null. */
    var failure by mutableStateOf<TranslateFailure?>(null)
        private set

    /** Counted up by Retry and Translate again, for the view's effect to follow the lyrics on screen anew. */
    var retries by mutableIntStateOf(0)
        private set

    private val rules = TranslateAsking()

    /** The request under way, and the lyrics it is for. */
    private var sending: Job? = null
    private var sendingKey: String? = null

    /** The lyrics Retry or Translate again was asked for, until the view's effect follows them. */
    private var againFor: String? = null

    private class Ask(
        val context: Context,
        val asked: List<String>,
        val title: String?,
        val artist: String?,
        val setup: TranslateSetup,
        val key: String,
    )

    /**
     * Follows [sung], the sung lines of the lyrics on screen, with [setup]: shows the translation kept, or asks the
     * provider when [TranslateAsking] says and waits for its answer. [seen] says whether the lyrics are on screen,
     * since [seenSince] (SystemClock.elapsedRealtime), and [online] whether the phone has a connection. Run by the
     * view's effect, which cancels it when any of these change; a request it sent goes on.
     */
    suspend fun follow(
        context: Context,
        sung: List<String>,
        title: String?,
        artist: String?,
        setup: TranslateSetup,
        seen: Boolean,
        online: Boolean,
        seenSince: Long,
    ) {
        val asked = LyricsTranslation.linesToAsk(sung)
        val key = LyricsTranslation.cacheKey(asked, setup.language)
        if (key != forKey) {
            forKey = key
            lines = null
            failure = null
        }
        val again = againFor == key
        againFor = null
        if (asked.isEmpty()) {
            lines = emptyMap()
            return
        }
        if (!again) {
            if (lines != null) return
            val kept = withContext(Dispatchers.IO) { LyricsTranslate.cache(context).read(key) }
            if (kept != null) {
                lines = kept.lines
                failure = null
                return
            }
        }
        val ask = Ask(context.applicationContext, asked, title, artist, setup, key)
        while (true) {
            val busy = sending?.isActive == true
            when (val step = rules.next(key, setup, seen, online, busy, SystemClock.elapsedRealtime(), seenSince, again)) {
                TranslateAsking.Step.Idle -> return
                is TranslateAsking.Step.Held -> {
                    failure = step.failure
                    return
                }
                TranslateAsking.Step.Behind -> {
                    val theirs = sendingKey == key
                    sending?.join()
                    // These lyrics' own request, sent before they left the screen and came back: what it brought, or
                    // why it brought nothing, is shown by now.
                    if (theirs && !again) return
                }
                is TranslateAsking.Step.Wait -> {
                    failure = step.failure
                    delay(step.ms)
                }
                TranslateAsking.Step.Ask -> {
                    failure = null
                    send(ask).join()
                    return
                }
            }
        }
    }

    /**
     * Retry, and Translate again in the lyrics menu: the lyrics on screen are asked for again at once, past the
     * translation kept and whatever held them back, a key or a model turned down included.
     */
    fun again() {
        val key = forKey ?: return
        rules.lift(key)
        failure = null
        againFor = key
        retries += 1
    }

    /** Translate lyrics turned off, or its key taken away: the request under way is dropped, and nothing shows. */
    fun stop() {
        sending?.cancel()
        sending = null
        sendingKey = null
        askingFor = null
        failure = null
    }

    /**
     * Sends [ask]'s request and keeps what comes back: shown while its lyrics are still the ones on screen, and kept on
     * the phone either way. In the ViewModel's own scope, so a song that changes does not cancel it.
     */
    private fun send(ask: Ask): Job {
        val job = viewModelScope.launch {
            askingFor = ask.key
            try {
                when (val outcome = translate(ask)) {
                    // The keystore could not open the key this time: nothing was sent, and the next lyrics try again.
                    null -> Unit
                    is TranslateClient.Answer.Ok -> {
                        withContext(Dispatchers.IO) {
                            LyricsTranslate.cache(ask.context).write(ask.key, TranslateCache.Kept(ask.setup.model, outcome.value))
                        }
                        rules.answered(ask.setup)
                        if (forKey == ask.key) {
                            lines = outcome.value
                            failure = null
                            arrivals += 1
                        }
                    }
                    is TranslateClient.Answer.Failed -> {
                        rules.failed(ask.key, ask.setup, outcome.failure, SystemClock.elapsedRealtime())
                        if (forKey == ask.key) failure = outcome.failure
                    }
                }
            } finally {
                if (askingFor == ask.key) askingFor = null
            }
        }
        sending = job
        sendingKey = ask.key
        return job
    }

    /** The provider's translation of [ask]'s lines, or why none came; null when the key cannot be opened this time. */
    private suspend fun translate(ask: Ask): TranslateClient.Answer<Map<String, String>>? {
        val secret = withContext(Dispatchers.IO) { LyricsTranslate.key(ask.context).open() } ?: return null
        val language = LyricsTranslation.languageName(ask.setup.language)
        val translated = LinkedHashMap<String, String>()
        for (part in LyricsTranslation.asks(ask.asked)) {
            val body = LyricsTranslation.body(
                ask.setup.model, part, language, ask.title, ask.artist, noThinking = ask.setup.preset?.noThinking == true,
            )
            when (val answer = LyricsTranslate.client.translate(ask.setup.address, secret, body, ask.setup.preset)) {
                // Under half the lines answered: the model did not do what it was asked, for these lyrics.
                is TranslateClient.Answer.Ok -> translated += LyricsTranslation.read(answer.value, part)
                    ?: return TranslateClient.Answer.Failed(TranslateFailure.SONG, 200)
                is TranslateClient.Answer.Failed -> return answer
            }
        }
        return TranslateClient.Answer.Ok(translated)
    }
}

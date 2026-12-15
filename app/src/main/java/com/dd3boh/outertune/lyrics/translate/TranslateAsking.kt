/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

/**
 * When the provider is asked for the lyrics on screen, and what a failure holds back (Unreleased.LYRICS_TRANSLATE).
 * Plain Kotlin, so every rule here runs in a unit test; LyricsTranslating follows it. Times are on one clock, the
 * phone's since it started.
 *
 * - Lyrics are asked for once they have stayed on screen a moment ([DWELL_MS]): skipping through songs with the lyrics
 *   open sends none of them, so nobody pays for answers that are thrown away.
 * - One request at a time: the one under way finishes, and is kept, before the next goes.
 * - With no connection nothing is sent, and the quiet line says so.
 * - A key or a model turned down ([TranslateFailure.KEY], [TranslateFailure.SETUP]) holds every song back, with its
 *   note on each, until the setup changes (AI provider saved again counts) or Retry.
 * - A limit ([TranslateFailure.LIMIT]) holds the asking back a minute.
 * - Lyrics turned down, or an answer that could not be read ([TranslateFailure.SONG]), hold back those lyrics alone
 *   until Retry: the next song is asked as usual. No answer, or the provider's own trouble, hold nothing back.
 */
class TranslateAsking {

    /** What to do for the lyrics on screen. */
    sealed interface Step {
        /** Nothing for now: they are not on screen, or there is nothing to ask with. */
        data object Idle : Step

        /** [failure] holds these lyrics back: its note shows, and nothing is sent. */
        data class Held(val failure: TranslateFailure) : Step

        /** Another request is under way: wait for it to end, then ask again. */
        data object Behind : Step

        /** Wait [ms], then ask again; [failure]'s note shows meanwhile, or none while the lyrics are only new on screen. */
        data class Wait(val ms: Long, val failure: TranslateFailure?) : Step

        /** Send the request now. */
        data object Ask : Step
    }

    /** The setup a key or a model was turned down with, and which of the two. */
    private var stoppedAt: TranslateSetup? = null
    private var stoppedBy: TranslateFailure? = null

    /** The setup a provider said to wait with, and until when. */
    private var waitingAt: TranslateSetup? = null
    private var waitUntil = 0L

    /** The lyrics turned down with [refusedAt], or whose answer could not be read. */
    private var refusedAt: TranslateSetup? = null
    private val refused = HashSet<String>()

    /**
     * The step for [lyrics] (LyricsTranslation.cacheKey), which have no translation kept, with [setup]: [seen] whether
     * they are on screen, since [seenSince]; [online] whether the phone has a connection; [busy] whether a request is
     * under way; [again] for Retry and Translate again, which do not wait for the moment on screen.
     */
    fun next(
        lyrics: String,
        setup: TranslateSetup,
        seen: Boolean,
        online: Boolean,
        busy: Boolean,
        now: Long,
        seenSince: Long,
        again: Boolean = false,
    ): Step {
        if (!setup.usable) return Step.Idle
        val stop = stoppedBy
        if (stop != null && stoppedAt == setup) return Step.Held(stop)
        if (refusedAt == setup && lyrics in refused) return Step.Held(TranslateFailure.SONG)
        if (!seen) return Step.Idle
        if (!online) return Step.Held(TranslateFailure.OFFLINE)
        if (busy) return Step.Behind
        if (waitingAt == setup && now < waitUntil) return Step.Wait(waitUntil - now, TranslateFailure.LIMIT)
        val onScreen = now - seenSince
        if (!again && onScreen < DWELL_MS) return Step.Wait((DWELL_MS - onScreen).coerceAtMost(DWELL_MS), null)
        return Step.Ask
    }

    /** The request for [lyrics] with [setup] failed with [failure] at [now]: what that holds back from here on. */
    fun failed(lyrics: String, setup: TranslateSetup, failure: TranslateFailure, now: Long) {
        when (failure) {
            TranslateFailure.KEY, TranslateFailure.SETUP -> {
                stoppedAt = setup
                stoppedBy = failure
            }

            TranslateFailure.LIMIT -> {
                waitingAt = setup
                waitUntil = now + WAIT_MS
            }

            TranslateFailure.SONG -> {
                if (refusedAt != setup) {
                    refused.clear()
                    refusedAt = setup
                }
                refused += lyrics
            }

            // That song's alone, and asked again the next time it is on screen.
            TranslateFailure.OFFLINE, TranslateFailure.PROVIDER -> Unit
        }
    }

    /** A translation came with [setup]: a wait the provider asked for is over. */
    fun answered(setup: TranslateSetup) {
        if (waitingAt == setup) waitUntil = 0L
    }

    /** Retry or Translate again for [lyrics]: nothing holds them back any more, a key or a model turned down included. */
    fun lift(lyrics: String) {
        stoppedAt = null
        stoppedBy = null
        waitUntil = 0L
        refused -= lyrics
    }

    companion object {
        /** How long lyrics stay on screen before they are asked for: a skip through songs sends none of them. */
        const val DWELL_MS = 2_500L

        /** How long a provider that said to wait is left alone. */
        const val WAIT_MS = 60_000L
    }
}

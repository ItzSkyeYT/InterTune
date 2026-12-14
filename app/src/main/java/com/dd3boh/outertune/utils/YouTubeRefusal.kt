/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

/**
 * Whether the song the player stopped on was refused by YouTube itself, and how: the player then says
 * why and offers the way out, without its Report button (Unreleased.REFUSALS_SAY_WHY). His decision of
 * 7 Dec 2026: a report of YouTube's own refusal (a song gone or taken down, not in this country, the
 * age gate, a connection turned away) can only be closed, while a failure on our side (a decoder, a
 * 403 on our own request, a server that does not answer, a parse error) keeps the button, since such
 * reports found #332/#347, #353, #381 and #392 in one week.
 *
 * Only what the app tells apart already counts, by the checks the player's screen, its toast and the
 * quiet retries go by (Recovery.kind): a sign-in wanted, the bot check among it
 * ([YTPlayerUtils.isSignInWanted]), the age gate ([Throttle.isAgeGated]), song after song called gone,
 * which StandIns took for the connection ([YTPlayerUtils.isConnectionTurnedAway]), and a song every
 * client called gone ([YTPlayerUtils.isUnavailableSong]), told apart further by the words YouTube gave
 * for it ([goneKind]). Anything else is null and keeps its report: a refusal is named only when it is
 * clear. YouTube's words for a song that some clients called gone and others did not are not one: that
 * mix has been our own doing before (issue #29), and the song fails with them as before. Nor is a song
 * private to an account, which InterTune can't play yet (issue #400).
 *
 * Nothing of Android here, so that it is tested on the JVM (YouTubeRefusalTest).
 */
object YouTubeRefusal {
    enum class Kind {
        /** YouTube wants a sign-in to play from this network: the bot check, or LOGIN_REQUIRED from every route (issue #124). */
        SIGN_IN,

        /** One song YouTube age-restricts (#330, #347). */
        AGE,

        /** Song after song called gone, which StandIns no longer believed: the connection turned away (issue #28). */
        TURNED_AWAY,

        /** Gone in YouTube's words for a country: not offered here, or blocked here. */
        REGION,

        /** Taken off YouTube: removed, on a copyright claim, or with its channel closed. Never a private song: see [goneKind]. */
        REMOVED,

        /** For paying members only. */
        PAID,

        /** Gone, YouTube saying no more than that, and a song set aside as gone, which YouTube was not asked of again. */
        UNAVAILABLE,
    }

    /**
     * The refusal [error] is, wherever the player has it among its causes, or null for anything else. In the
     * order the player's toast tells them (MusicService.onPlayerError): a connection turned away first, which
     * the others never are.
     */
    fun of(error: Throwable?): Kind? = when {
        error == null -> null
        YTPlayerUtils.isConnectionTurnedAway(error) -> Kind.TURNED_AWAY
        YTPlayerUtils.isSignInWanted(error) -> Kind.SIGN_IN
        Throttle.isAgeGated(error) -> Kind.AGE
        YTPlayerUtils.isUnavailableSong(error) -> goneKind(goneWords(error))
        else -> null
    }

    /**
     * YouTube's words for a song every client called gone, the first client's: what the
     * [YTPlayerUtils.SongUnavailable] among [error]'s causes says. A few causes deep and no further, as
     * [YTPlayerUtils.isUnavailableSong] looks.
     */
    private fun goneWords(error: Throwable?): String? =
        generateSequence(error) { it.cause }.take(8).firstOrNull { it is YTPlayerUtils.SongUnavailable }?.message

    /**
     * Which way a song is gone, by YouTube's [words] for it: a country first ("The uploader has not made this
     * video available in your country", "... who has blocked it in your country on copyright grounds"), then
     * taken off YouTube, then for paying members. Anything else, "This video is not available" above all,
     * says no more than that it is gone.
     *
     * A private song is no refusal, null: YouTube says "This video is private" to a visitor of a song private
     * to an account, one uploaded to YouTube Music above all, and InterTune can't play those yet, signed in
     * either (issue #400). That is ours until it can, and keeps its report.
     */
    internal fun goneKind(words: String?): Kind? {
        val w = words?.lowercase() ?: return Kind.UNAVAILABLE
        return when {
            PRIVATE_WORDS.any { it in w } -> null
            REGION_WORDS.any { it in w } -> Kind.REGION
            REMOVED_WORDS.any { it in w } -> Kind.REMOVED
            PAID_WORDS.any { it in w } -> Kind.PAID
            else -> Kind.UNAVAILABLE
        }
    }

    /**
     * Whether the proxy setting is a way out of [kind]: a connection YouTube turns away, for a sign-in or
     * song after song, and a song it keeps from this country.
     */
    fun proxyHelps(kind: Kind): Boolean = kind == Kind.SIGN_IN || kind == Kind.TURNED_AWAY || kind == Kind.REGION

    /**
     * Whether signing in is a way out of [kind] for someone signed out: YouTube asks for an account, for one
     * old enough, or for a paying one.
     */
    fun signInHelps(kind: Kind): Boolean = kind == Kind.SIGN_IN || kind == Kind.AGE || kind == Kind.PAID

    // Each a part of StreamCheck's words for a song that is gone, which decided that it is (StreamCheck.saysGone).
    private val PRIVATE_WORDS = listOf("video is private", "private video")
    private val REGION_WORDS = listOf("available in your country", "blocked it in your country")
    private val REMOVED_WORDS = listOf("has been removed", "copyright removal request", "no longer available", "terminated")
    private val PAID_WORDS = listOf("requires payment", "only available to")
}

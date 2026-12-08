/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.response.PlayerResponse
import io.ktor.client.plugins.ResponseException

/**
 * What the HEAD check on a stream url decides, kept out of YTPlayerUtils so it can be tested
 * without a network.
 *
 * A HEAD request is what separates a url that plays to the end from one that does not. Probed on
 * 27 Sep 2026 against the same song: VISIONOS answers 200 and serves every byte, while IOS and
 * ANDROID, without the proof of origin token YouTube began requiring from them in August 2026,
 * answer 403, serve the first 512 KB of a ranged GET (about 30 seconds of audio) and refuse
 * everything after it.
 */
object StreamCheck {
    /** How long after a failed try with a new visitorData before trying one again. */
    const val NEW_VISITOR_RETRY_MS = 10 * 60 * 1000L

    /** What a stream check came to: see [verdict]. */
    enum class Verdict { PASS, REFUSED, NO_ANSWER }

    /**
     * What the check of a stream url says: [Verdict.PASS] for a 2xx, [Verdict.REFUSED] for any
     * other status YouTube sent, and [Verdict.NO_ANSWER] for null, a check that could not be made
     * (no connection, a timeout).
     *
     * The last two used to be one: a check that timed out sent the walk to the next client as a
     * refusal did, and on 20 Oct 2026 a song sat silent for a minute while each client's check
     * hung in turn, the network carrying /player in 0.2 s all the while. A refusal is YouTube's
     * word on a client; no answer is the connection's, and says nothing of the address.
     */
    fun verdict(status: Int?): Verdict = when (status) {
        null -> Verdict.NO_ANSWER
        in 200..299 -> Verdict.PASS
        else -> Verdict.REFUSED
    }

    /** Whether a url whose check got [status] passed it. */
    fun accept(status: Int?): Boolean = verdict(status) == Verdict.PASS

    /**
     * The clients whose address plays a song to its end without a po token: VISIONOS under each
     * of its names. Probed on 27 Sep 2026; IOS and ANDROID stop at 512 KB.
     */
    val UNCHECKED_OK = setOf("VISIONOS", "VISIONOS_104", "VISIONOS_SAFARI")

    /** Every client that serves whole songs: VISIONOS's names and the web client. The chain always keeps one. */
    val FULL_STREAM = UNCHECKED_OK + "WEB_REMIX"

    /**
     * Whether an address whose check got no answer goes to the player all the same, from the
     * client the walk knows as [label].
     *
     * Only VISIONOS's, whose addresses play to the end when they play at all, and only while the
     * client is not resting after a refusal ([resting]) and the remote switch allows it
     * ([allowedRemotely], see RemoteRoutes). Never IOS's or ANDROID's, which stop at 512 KB, and
     * never a web client's, whose check is part of how it is asked. The player has its own
     * limits, and a check still running in the background forgets an address it finds refused.
     */
    fun playsUnchecked(label: String, resting: Boolean, allowedRemotely: Boolean): Boolean =
        label in UNCHECKED_OK && !resting && allowedRemotely

    /**
     * The message when the chain produced urls and every one of them was refused.
     *
     * [reason] is what a fallback client said when it turned the request down outright, such as
     * VISIONOS's "Sign in to confirm you're not a bot". That is the cause, the 403 only its
     * symptom, and it is also the wording Throttle and the error screen recognise.
     */
    fun refusalMessage(reason: String?, status: Int): String =
        reason?.takeIf { it.isNotBlank() } ?: "YouTube refused the stream (HTTP $status)"

    /** YouTube's status for a request it will not answer without an account. */
    private const val LOGIN_REQUIRED = "LOGIN_REQUIRED"

    /**
     * The bot check in YouTube's own words, for a walk that was turned away for a sign-in in
     * words of its own or none (see [signInWanted]): the throttle and the error screen read
     * these.
     */
    const val SIGN_IN_WORDS = "Sign in to confirm you’re not a bot"

    /**
     * The words a walk that found no stream fails with when YouTube turned it away for a sign-in,
     * or null when it did not. [said] is what the fallback clients answered, as the walk kept it.
     *
     * Issue #124: on a VPN, signed in, five routes answered LOGIN_REQUIRED and the account's web
     * client answered OK with an address the app could not decipher. The walk ended in that last
     * answer, "Missing stream expire time", and the listener read "Unknown error" for every song,
     * where the five routes had said what was the matter.
     *
     * Two things count, and only these:
     *  - The bot check by its words, from any one client ([Throttle.looksLikeBlock], the rule the
     *    throttle goes by): the others in the same walk may well say something else of the song.
     *  - LOGIN_REQUIRED from every client that refused, in whatever words YouTube wrote it, so that
     *    a change of wording does not turn it back into an unknown error. Not the age gate, which
     *    is one song's, nor a song that is gone or private, which sign-in words go with too.
     * A mixed answer, some asking for a sign-in and some saying something else, is not clear, and
     * is left to the words the walk ends in.
     */
    fun signInWanted(said: List<PlayerResponse.PlayabilityStatus>): String? {
        val refused = said.filter { it.status != "OK" }
        refused.firstOrNull { Throttle.looksLikeBlock(it.reason) }?.let { return it.reason }
        if (refused.isNotEmpty() && refused.all { it.status == LOGIN_REQUIRED && !Throttle.looksLikeAgeGate(it.reason) && !saysGone(it.reason) }) {
            return refused.first().reason?.takeIf { it.isNotBlank() } ?: SIGN_IN_WORDS
        }
        return null
    }

    /**
     * The visitorData to take from a /player answer, or null to keep the one the app has.
     *
     * VISIONOS clears the bot check only with a visitorData YouTube issued: none at all, or one it
     * does not recognise, gets "Sign in to confirm you're not a bot", and the chain then falls
     * through to IOS. The app fetches its one from sw.js_data at launch and never again, and in
     * issue #17 that fetch failed at every launch ("Failed to get visitorData."), so there was
     * none and every song ended in IOS's 403. Every /player answer carries a fresh one in
     * responseContext, refusals included, and VISIONOS accepts it (probed 27 Sep 2026).
     *
     * Only replaces what is not a visitorData at all: nothing, blank, and the "null" and
     * "undefined" that an old bug and a failed sign-in capture leave behind. Every one YouTube
     * issues starts Cgs or Cgt (a protobuf whose first field is the 11 character visitor id), so a
     * value that does is kept, even if it has stopped working.
     */
    fun visitorDataToAdopt(current: String?, offered: String?): String? {
        if (current != null && looksLikeVisitorData(current)) return null
        return offered?.takeIf { looksLikeVisitorData(it) }
    }

    fun looksLikeVisitorData(value: String) = value.startsWith("Cgt") || value.startsWith("Cgs")

    /**
     * What the account's po tokens are made for: its id as YouTube Music's page writes it
     * (DATASYNC_ID), with "||" after it for the account itself, or null when there is no id.
     *
     * The sign-in keeps the id without the "||" (LoginScreen), and the account's session token
     * was made for that, where the page names the session with them. yt-dlp makes a signed-in
     * stream token for the page's DATASYNC_ID whole (_base.py _extract_data_sync_id,
     * "USER_SESSION_ID||"), and bgutil, the provider it recommends, mints it as given. So where
     * YouTube binds the stream to the session and not the video, no token the account had could
     * serve: #419, every try refused 403.
     */
    fun accountSessionForTokens(dataSyncId: String?): String? =
        dataSyncId?.takeIf { it.isNotBlank() }?.let { if ("||" in it) it else "$it||" }

    /**
     * Whether a chain VISIONOS turned down is worth one more try with a visitorData YouTube has only
     * just issued. [msSinceFailedSwap] is how long ago the last such try failed too, null if none has.
     *
     * A visitorData issued while YouTube distrusted the network stays distrusted after the network
     * is fine again: VISIONOS answers OK and its urls fail the check, every time (6 of 6 on
     * 27 Sep 2026, over IPv4 and IPv6 alike), while a new one passes. 0.10.9.5 kept its
     * visitorData forever, so a phone that got a bad one stayed on IOS's 403 for good.
     *
     * After a failed try, not again for [NEW_VISITOR_RETRY_MS]: a network YouTube is refusing
     * outright refuses every visitorData, and each try is two more requests to it.
     */
    fun mayRetryWithNewVisitor(visionosRefused: Boolean, msSinceFailedSwap: Long?): Boolean =
        visionosRefused && (msSinceFailedSwap == null || msSinceFailedSwap >= NEW_VISITOR_RETRY_MS)

    /** A playable answer whose address came in a cipher that could not be undone. */
    const val NOT_DECIPHERED = "address not deciphered"

    /** The same when the n step did not answer in time: the connection's doing, not YouTube's script. */
    const val NOT_DECIPHERED_IN_TIME = "address not deciphered (no answer)"

    /** A playable answer with no address in it at all, which is a client that streams over SABR only. */
    const val NO_ADDRESS = "no address"

    /**
     * One client's part of the error report's trail, as in "VISIONOS OK, HEAD 200".
     *
     * [lacking] is why a playable answer gave the player nothing to fetch, [NOT_DECIPHERED] or
     * [NO_ADDRESS]. Without it such a step read "WEB_REMIX OK", which is what a client that
     * served reads like before its check.
     *
     * [with] is the po token the checked address carried, in words, for the one client whose
     * address is tried with more than one: "WEB_REMIX OK, HEAD 200 with the video's token".
     */
    fun trailStep(
        client: String,
        playability: String?,
        head: Int?,
        checked: Boolean,
        lacking: String? = null,
        with: String? = null,
        /** What was done with an address whose check did not answer: "played unchecked". */
        note: String? = null,
    ): String =
        buildString {
            append(client).append(' ').append(playability ?: "no answer")
            if (lacking != null) append(", ").append(lacking)
            if (checked) append(", HEAD ").append(head?.toString() ?: "failed")
            if (checked && with != null) append(" with ").append(with)
            if (note != null) append(", ").append(note)
        }

    /**
     * The web client's video stream in its step of the trail (YTPlayerUtils.VIDEO_STREAM_ITAG),
     * after what its audio's check got: "WEB_REMIX OK, HEAD 403 with no token, after 6 s, its
     * video stream (itag 18) HEAD 200". [theSameStream]: asked first, mid-song, as the stream the
     * player has bytes of.
     */
    fun videoStreamStep(head: Int?, theSameStream: Boolean = false): String =
        "its video stream (itag 18) HEAD ${head?.toString() ?: "failed"}" + if (theSameStream) ", the stream the player has bytes of" else ""

    /** What [resolveOnceFailure] decided to do about a chain that produced no usable stream. */
    sealed interface ChainFailure {
        /** A fallback client's own explanation: its reason, or its bare status without one. */
        data class Explained(val message: String) : ChainFailure

        /** The last fallback client's own failure (dropped connection, timeout): rethrow as is. */
        data class LastFailure(val cause: Throwable) : ChainFailure

        /** Nothing explained anything and nothing failed either. */
        data object Unknown : ChainFailure
    }

    /**
     * Decides what to throw when no client produced a response the player could use at all (the
     * separate case of a client answering and its url then being refused is
     * [refusalMessage]'s).
     *
     * Order matters. A fallback client's explanation is what a person can act on, so it wins:
     * Five Hours (4f963e5f4) had VISIONOS and IOS both say "This video is not available", then
     * ANDROID's /player call failed, and the reason the first two gave is the one to show. The
     * last client's own failure is thrown only when nothing explained anything, so a chain whose
     * fallback calls all failed reaches MusicService's no-connection and timeout mapping instead
     * of "Bad stream player response".
     */
    fun resolveOnceFailure(
        explained: PlayerResponse.PlayabilityStatus?,
        lastFallbackFailure: Throwable?,
    ): ChainFailure = when {
        // status is a non-null String on the model itself; reason is the friendlier one when a
        // client gave one, and status is still something rather than nothing when it did not.
        explained != null -> ChainFailure.Explained(explained.reason ?: explained.status)
        lastFallbackFailure != null -> ChainFailure.LastFailure(lastFallbackFailure)
        else -> ChainFailure.Unknown
    }

    /**
     * YouTube's words for a song nobody asking this way is served: taken down, made private, not
     * licensed in this country, for paying members only.
     *
     * Matched on text, like the bot check, and for the same reason. The status does not tell "this
     * song is gone" from "this client is no longer welcome": YouTube answers a client it has
     * retired with UNPLAYABLE as well, for every song at once, and reading that as the song being
     * gone would have the app looking for another copy of everything it is asked to play.
     *
     * A song taken down on a copyright claim reads "It was removed following a copyright removal
     * request by ..." (30 Nov 2026: the answer of five of the six clients asked, while YouTube Music's
     * web client says "Video unavailable"). No other word here is in that sentence: it showed as a
     * raw error, and no other copy of the song was looked for.
     */
    private val GONE = listOf(
        "video is not available", "video unavailable", "video is unavailable",
        "video is private", "private video",
        "has been removed", "copyright removal request", "no longer available", "terminated",
        "available in your country", "blocked it in your country",
        "requires payment", "only available to",
    )

    /** Words for the client being turned away, whatever else the sentence says of the video. */
    private val NOT_THE_SONG = listOf("on this app", "on this device", "latest version", "update")

    fun saysGone(reason: String?): Boolean {
        val r = reason?.lowercase() ?: return false
        return GONE.any { it in r } && NOT_THE_SONG.none { it in r }
    }

    /**
     * What a walk that found no stream says of the song itself: the first fallback client's
     * answer, when every fallback client asked did answer, none with a stream to try, and each in
     * words that mean the song is gone. Null for everything else: a client the network did not
     * reach ([unreached]), one that answered OK and had its address refused, the bot check, the
     * age gate, words not known. A song is called gone on YouTube's say alone, never on a guess.
     */
    fun unavailableSong(
        fallbacks: List<PlayerResponse.PlayabilityStatus>,
        unreached: Boolean,
    ): PlayerResponse.PlayabilityStatus? =
        fallbacks.firstOrNull()?.takeIf { !unreached && fallbacks.all { it.status != "OK" && saysGone(it.reason) } }

    /**
     * Whether the account is asked of a song at its turn, the last of the walk, where it used to be
     * passed over because every client before it called the song gone: when what they said would
     * call it gone ([unavailableSong] of [anonymous], [unreached] as there), the account has not
     * been asked yet in this walk ([askedAlready]: a walk can go round again with a new
     * visitorData), and the walk is for the song itself, not for another copy of it
     * ([ofAnotherCopy], a stand-in's or a search's).
     *
     * On 21 Oct 2026 a song every client called "not available" was tapped thirteen times on a
     * phone signed in, and never asked of the account, which YouTube Music may well play.
     *
     * Never when a request went unanswered or a client said anything but YouTube's words for a
     * song that is gone, the bot check above all: the song is not called gone then either, and
     * those keep their own ways (the player's retry, a new visitorData, the throttle).
     *
     * Nor while [othersGoneInARow], the other songs called gone since a stream last resolved,
     * are [ACCOUNT_SPARED_AFTER] or more: a connection YouTube turns away calls every song gone
     * (issue #28), and the account would be one more request for each of them, made with po
     * tokens and a player script, at the moment the app is being turned away.
     */
    fun asksAccountBeforeGone(
        anonymous: List<PlayerResponse.PlayabilityStatus>,
        unreached: Boolean,
        askedAlready: Boolean,
        ofAnotherCopy: Boolean,
        othersGoneInARow: Int,
    ): Boolean = !askedAlready && !ofAnotherCopy && othersGoneInARow < ACCOUNT_SPARED_AFTER &&
        unavailableSong(anonymous, unreached) != null

    /** How many other songs called gone in a row spare the account: see [asksAccountBeforeGone]. */
    const val ACCOUNT_SPARED_AFTER = 2

    /**
     * Whether YouTube Music's web client is asked of a song as a visitor at its turn, where it used
     * to be passed over because every client before it called the song gone: on the same terms as
     * the account ([asksAccountBeforeGone]), for a walk that has no account on the web client.
     *
     * YouTube's other clients call some songs "not available" that YouTube Music's web client plays
     * whole: issue #82's kynPZKHJixA, UNPLAYABLE to VISIONOS and ANDROID_VR from France and as the
     * US, played from WEB_REMIX on the emulator (5 Nov 2026). A song called gone is passed over
     * now, whatever the listener's skip setting (GoneSkip), so the word has to be every client's.
     */
    fun asksWebBeforeGone(
        anonymous: List<PlayerResponse.PlayabilityStatus>,
        unreached: Boolean,
        askedAlready: Boolean,
        ofAnotherCopy: Boolean,
        othersGoneInARow: Int,
        /** Whether the visitor's probe of a turned-away connection is due: see [webProbeDue]. */
        probeDue: Boolean = false,
    ): Boolean = asksAccountBeforeGone(anonymous, unreached, askedAlready, ofAnotherCopy, othersGoneInARow) ||
        (probeDue && !askedAlready && !ofAnotherCopy && unavailableSong(anonymous, unreached) != null)

    /**
     * Whether YouTube Music's web client is asked, as a visitor, of a song every client before it called gone while the
     * connection is being turned away ([othersGoneInARow] at [ACCOUNT_SPARED_AFTER] or more), where it used to be
     * spared as the account is: once, then once every [WEB_PROBE_EVERY_MS] ([sinceLastProbeMs], null when it has not
     * been asked so in this run). The account stays spared.
     *
     * On 5 Dec 2026 two phones were turned away by every other client, "This video is not available" song after song
     * (issues #376 and #380, 11 of 12 songs and 46 of 103 failing), and the web client, the rung kept for the day
     * YouTube stops serving the others, was not asked once two songs in a row had failed. One that serves ends the
     * run: a stream clears the count, and the songs after ask it again by the usual rule.
     */
    fun webProbeDue(othersGoneInARow: Int, sinceLastProbeMs: Long?): Boolean =
        // A clock that went back (elapsed realtime cannot on a phone; a test's frozen clock reads 0) counts as just asked.
        othersGoneInARow >= ACCOUNT_SPARED_AFTER && (sinceLastProbeMs == null || sinceLastProbeMs >= WEB_PROBE_EVERY_MS)

    /** How often a turned-away connection's web client is asked at most: see [webProbeDue]. */
    const val WEB_PROBE_EVERY_MS = 3 * 60_000L

    /**
     * Whether a fallback client's failed request leaves it open what has become of the song, for
     * [unavailableSong]'s unreached.
     *
     * A request the network did not carry does, whoever asked: nothing was heard. So does an
     * error YouTube answered to a client that asks as any visitor would, which might have been
     * the one to serve the song. An error answered to the request made as the account does not.
     * It used to, and on a phone signed in that is what kept a song that was gone from being
     * looked for at all: the three clients before it each said "This video is not available",
     * the account's got an error within a tenth of a second, and the song failed as it always
     * had. That request had nothing to play either way, so the song's other copy costs nothing.
     */
    fun leavesSongOpen(networkDidNotAnswer: Boolean, asAccount: Boolean): Boolean = networkDidNotAnswer || !asAccount

    /**
     * A failed request for the log: what kind of failure, and the status YouTube gave when it
     * gave one. Never the failure's own words, which quote the address asked and its answer.
     */
    fun failureForLog(failure: Throwable): String =
        failure.javaClass.simpleName + ((failure as? ResponseException)?.response?.status?.value?.let { " $it" } ?: "")

    private val HOST_NAME = Regex("""[A-Za-z0-9.-]{1,253}""")
    private val NUMBER = Regex("""\d{1,12}""")
    private val MIME_TYPE = Regex("""[A-Za-z]{1,12}/[A-Za-z0-9-]{1,16}""")

    /**
     * What the log may say about a stream url: its host, the itag, mime and expire it names, and
     * how many parameters it carries. Never the url itself. Logcat is pasted whole into issues and
     * chats, Log.d is not stripped from a release build here, and the query says who is listening:
     * ip is the address the url was issued to, beside the signature that makes it play.
     *
     * The three values are repeated only as a number, a type and a number, so nothing else gets
     * into the log under their names.
     */
    fun urlForLog(url: String): String {
        val host = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':')
        val parameters = url.substringAfter('?', "").substringBefore('#').split('&').filter { it.isNotEmpty() }
        fun value(name: String) = parameters.firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")
        return listOfNotNull(
            host.takeIf { HOST_NAME.matches(it) } ?: "no host",
            value("itag")?.takeIf { NUMBER.matches(it) }?.let { "itag $it" },
            value("mime")?.replace("%2F", "/", ignoreCase = true)?.takeIf { MIME_TYPE.matches(it) }?.let { "mime $it" },
            value("expire")?.takeIf { NUMBER.matches(it) }?.let { "expire $it" },
            "parameters: ${parameters.size}",
        ).joinToString(", ")
    }
}

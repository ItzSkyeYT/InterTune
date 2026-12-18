/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import kotlin.random.Random

/**
 * Discord's gateway protocol as a machine: what happens goes in, what to do comes out. The socket is DiscordGateway's,
 * the clock, the timers and the sign-in DiscordPresence's, so the protocol is tested whole without any of them
 * (GatewayMachineTest). Main thread.
 *
 * The rules are Discord's (docs.discord.food, Topics > Gateway; Discord's developer docs, Gateway), as Kizzy's and
 * Metrolist's gateways follow them:
 * - HELLO gives the beat. The first beat comes after a random part of it, then one each interval. A beat with no
 *   acknowledgement by the next one means a dead line: it is closed with 4000, which keeps the session, and resumed.
 * - A session is resumed where it can be (RESUME at the address READY gave, checked: DiscordApp.resumeAddress), and
 *   identified afresh where it cannot.
 * - Op 7 resumes at once. Op 9 identifies again after 1 to 5 s, or resumes when Discord says the session can be.
 * - Closed by Discord: 4004 is a sign-in Discord refuses (no retry), 4008 is too much too fast (a minute's wait),
 *   4003, 4005, 4007 and 4009 lose the session (identify again), 4010 to 4014 are mistakes no quick retry mends (stop,
 *   until [reset]: PresenceDriver resets it a long while on, as an app restart would), and anything else, or a network
 *   gone, resumes.
 * - Each retry waits longer, 1, 2, 4 s and on, a minute at most, with a random part, and only while the line is still
 *   wanted; READY starts the waits again from a second.
 * - The line is never kept for its own sake: [drop] closes it with 1000, which ends the session and takes its activity
 *   off the profile at once.
 * - A line wanted only to clear what shows ([onlyResume]) may resume the session that shows it, but never makes a new
 *   one: a new session never showed anything, and would download a whole READY for nothing. Where the session is gone,
 *   its activity went with it, and the line closes ([Action.Lost]).
 */
class GatewayMachine(private val random: Random = Random.Default) {

    enum class Phase {
        /** No socket, none wanted. */
        CLOSED,

        /** A socket asked for, not open yet. */
        CONNECTING,

        /** Open, waiting for HELLO. */
        HELLO,

        /** IDENTIFY sent, waiting for READY. */
        IDENTIFYING,

        /** RESUME sent, waiting for RESUMED. */
        RESUMING,

        /** The session carries a presence. */
        READY,

        /** Op 9 heard: identifying again, or resuming, on the same socket after a moment. */
        INVALID,

        /** No socket: waiting to connect again. */
        WAITING,

        /** Discord closed for a reason no quick retry mends: nothing opens again until [reset]. */
        STOPPED,
    }

    enum class Timer { BEAT, RETRY, AGAIN }

    sealed interface Frame {
        data object Identify : Frame
        data class Resume(val sessionId: String, val seq: Long) : Frame
        data class Heartbeat(val seq: Long?) : Frame
    }

    sealed interface Action {
        /** Open a socket to [url], the one before given up. */
        data class Connect(val url: String) : Action

        data class Send(val frame: Frame) : Action

        /** Close the socket with [code]: 1000 ends the session, 4000 keeps it to resume. */
        data class Close(val code: Int) : Action

        /** Call [timer] with that timer at [at] or after; a new one replaces the one before. */
        data class Wake(val timer: Timer, val at: Long) : Action

        /** The session carries a presence from now on: [fresh] for a new one, which shows nothing yet. */
        data class Ready(val fresh: Boolean) : Action

        /** Discord gave this session another status: what shows goes again with it. */
        data object StatusChanged : Action

        /** Discord refused the sign-in (4004). */
        data object SignedOut : Action

        /** Discord closed for a reason no quick retry mends (4010 to 4014). */
        data object Stopped : Action

        /**
         * Only a clear waited, and the session that showed the activity is gone, with the activity: the line is closed
         * (a [Close] first, where a socket is) in place of a new session, and nothing shows.
         */
        data object Lost : Action
    }

    var phase = Phase.CLOSED
        private set

    /**
     * This session's status as Discord gave it (READY, SESSIONS_REPLACE), sent back with each presence so that the
     * person's own Invisible, Idle or Do Not Disturb stays theirs; "unknown", for Discord to give, until it has.
     */
    var status: String = GatewayFrames.UNKNOWN_STATUS
        private set

    /** Whether a presence can be sent now. */
    val ready: Boolean get() = phase == Phase.READY

    /** Whether a socket is open or on its way. */
    val hasSocket: Boolean get() = phase in SOCKET

    private var wanted = false

    /** Whether a new session may be made (IDENTIFY): not while the line is wanted only to clear ([onlyResume]). */
    private var mayIdentify = true
    private var sessionId: String? = null
    private var seq: Long? = null
    private var resumeUrl: String? = null
    private var interval = DEFAULT_INTERVAL_MS
    private var acked = true
    private var beatAt: Long? = null
    private var retryAt: Long? = null
    private var againAt: Long? = null
    private var attempt = 0

    /** Whether there is a session to resume. */
    private val canResume: Boolean get() = sessionId != null && seq != null

    /** The line is wanted, to show something: connects when there is none, and may make a new session. */
    fun want(): List<Action> {
        wanted = true
        mayIdentify = true
        if (phase != Phase.CLOSED) return emptyList()
        return connect()
    }

    /**
     * Only a clear waits: the session there is may be resumed to send it, but no new one is made until [want]. A line on
     * its way to a new session already is given up ([Action.Lost]): the session that showed the activity is gone, and
     * the activity with it.
     */
    fun onlyResume(): List<Action> {
        mayIdentify = false
        val makingSession = when (phase) {
            Phase.IDENTIFYING -> true
            Phase.CONNECTING, Phase.HELLO, Phase.WAITING, Phase.INVALID -> !canResume
            else -> false
        }
        return if (wanted && makingSession) lose() else emptyList()
    }

    /**
     * The line is no longer wanted: closed with 1000, which ends the session and takes its activity away at once. A
     * machine Discord stopped stays stopped.
     */
    fun drop(): List<Action> {
        wanted = false
        val hadSocket = hasSocket
        forgetSession()
        beatAt = null
        retryAt = null
        againAt = null
        attempt = 0
        if (phase != Phase.STOPPED) phase = Phase.CLOSED
        return if (hadSocket) listOf(Action.Close(NORMAL)) else emptyList()
    }

    /**
     * Back to the start from any phase, a stop included, as a machine made new: for a new sign-in, or a line that stuck
     * (PresenceDriver's safety net). The old line's timers do nothing from now on.
     */
    fun reset(): List<Action> {
        val actions = drop()
        phase = Phase.CLOSED
        status = GatewayFrames.UNKNOWN_STATUS
        return actions
    }

    /** The socket is open. */
    fun opened(): List<Action> {
        if (phase == Phase.CONNECTING) phase = Phase.HELLO
        return emptyList()
    }

    /** A message heard on the socket, at [now]. */
    fun heard(m: GatewayMessage, now: Long): List<Action> {
        if (phase !in OPEN) return emptyList()
        if (m.op == GatewayFrames.DISPATCH) m.seq?.let { seq = it }
        return when (m.op) {
            GatewayFrames.HELLO -> hello(m, now)
            GatewayFrames.HEARTBEAT_ACK -> {
                acked = true
                emptyList()
            }
            // Discord asks for a beat now: given, and the beats go on as they were.
            GatewayFrames.HEARTBEAT -> listOf(Action.Send(Frame.Heartbeat(seq)))
            GatewayFrames.DISPATCH -> dispatch(m)
            GatewayFrames.RECONNECT -> restart()
            GatewayFrames.INVALID_SESSION -> invalid(m.resumable, now)
            else -> emptyList()
        }
    }

    /** The socket closed at [now]: [code] is Discord's close code, null when the connection failed or dropped. */
    fun closed(code: Int?, now: Long): List<Action> {
        if (!hasSocket) return emptyList()
        beatAt = null
        againAt = null
        if (!wanted) {
            forgetSession()
            phase = Phase.CLOSED
            return emptyList()
        }
        // A connection that failed has no code: it is resumed, as a dropped network is.
        val c = code ?: NO_CODE
        when (c) {
            SIGN_IN_REFUSED -> {
                forgetSession()
                wanted = false
                phase = Phase.CLOSED
                return listOf(Action.SignedOut)
            }
            in STOP_CODES -> {
                forgetSession()
                phase = Phase.STOPPED
                return listOf(Action.Stopped)
            }
            in NEW_SESSION_CODES -> forgetSession()
        }
        // Only a clear waits, and the session went with the socket: no new one is made for it.
        if (!mayIdentify && !canResume) {
            phase = Phase.CLOSED
            return lose()
        }
        phase = Phase.WAITING
        val at = now + if (c == RATE_LIMITED) RATE_LIMITED_WAIT_MS else backoff()
        retryAt = at
        return listOf(Action.Wake(Timer.RETRY, at))
    }

    /** A timer set by [Action.Wake] has come, at [now]. One that is stale, or early, does nothing. */
    fun timer(timer: Timer, now: Long): List<Action> = when (timer) {
        Timer.BEAT -> beat(now)
        Timer.RETRY -> retry(now)
        Timer.AGAIN -> again(now)
    }

    private fun hello(m: GatewayMessage, now: Long): List<Action> {
        if (phase != Phase.HELLO) return emptyList()
        interval = m.heartbeatInterval?.takeIf { it in 1_000L..600_000L } ?: DEFAULT_INTERVAL_MS
        acked = true
        val start = begin()
        // Given up: no beat for a line that is closing.
        if (!hasSocket) return start
        val first = now + (interval * random.nextDouble()).toLong()
        beatAt = first
        return start + Action.Wake(Timer.BEAT, first)
    }

    /** RESUME where there is a session to resume, IDENTIFY otherwise, or the line given up where no new session may be made. */
    private fun begin(): List<Action> {
        val id = sessionId
        val last = seq
        if (id != null && last != null) {
            phase = Phase.RESUMING
            return listOf(Action.Send(Frame.Resume(id, last)))
        }
        if (!mayIdentify) return lose()
        forgetSession()
        phase = Phase.IDENTIFYING
        return listOf(Action.Send(Frame.Identify))
    }

    private fun dispatch(m: GatewayMessage): List<Action> = when (m.type) {
        "READY" -> {
            sessionId = m.sessionId
            resumeUrl = DiscordApp.resumeAddress(m.resumeUrl)
            status = sessionStatus(m.statuses) ?: GatewayFrames.UNKNOWN_STATUS
            phase = Phase.READY
            attempt = 0
            listOf(Action.Ready(fresh = true))
        }
        "RESUMED" -> {
            phase = Phase.READY
            attempt = 0
            listOf(Action.Ready(fresh = false))
        }
        "SESSIONS_REPLACE" -> {
            val given = sessionStatus(m.statuses)
            if (given != null && given != status) {
                status = given
                if (phase == Phase.READY) listOf(Action.StatusChanged) else emptyList()
            } else emptyList()
        }
        else -> emptyList()
    }

    /** This session's status among [statuses], as one InterTune may send back. */
    private fun sessionStatus(statuses: Map<String, String>): String? = sessionId?.let { sendable(statuses[it]) }

    /** A dead line, or Discord asking for a new one (op 7): closed keeping the session, and resumed at once. */
    private fun restart(): List<Action> {
        beatAt = null
        againAt = null
        if (!mayIdentify && !canResume) return lose()
        return listOf(Action.Close(KEEP_SESSION)) + connect()
    }

    private fun invalid(resumable: Boolean, now: Long): List<Action> {
        if (!resumable) {
            forgetSession()
            // Only a clear waits: the session that showed the activity is gone, and the activity with it.
            if (!mayIdentify) return lose()
        }
        phase = Phase.INVALID
        val at = now + 1_000L + (4_000L * random.nextDouble()).toLong()
        againAt = at
        return listOf(Action.Wake(Timer.AGAIN, at))
    }

    private fun beat(now: Long): List<Action> {
        val at = beatAt ?: return emptyList()
        if (now < at || phase !in BEATING) return emptyList()
        if (!acked) return restart()
        acked = false
        val next = now + interval
        beatAt = next
        return listOf(Action.Send(Frame.Heartbeat(seq)), Action.Wake(Timer.BEAT, next))
    }

    private fun retry(now: Long): List<Action> {
        val at = retryAt ?: return emptyList()
        if (now < at || phase != Phase.WAITING) return emptyList()
        retryAt = null
        if (!wanted) {
            phase = Phase.CLOSED
            return emptyList()
        }
        return connect()
    }

    private fun again(now: Long): List<Action> {
        val at = againAt ?: return emptyList()
        if (now < at || phase != Phase.INVALID) return emptyList()
        againAt = null
        return begin()
    }

    /**
     * Opens a socket: where the session can be resumed when there is one, the gateway itself otherwise; or gives the line
     * up where only a new session would do and none may be made.
     */
    private fun connect(): List<Action> {
        val resuming = canResume
        if (!resuming && !mayIdentify) return lose()
        phase = Phase.CONNECTING
        return listOf(Action.Connect(if (resuming) resumeUrl ?: DiscordApp.GATEWAY else DiscordApp.GATEWAY))
    }

    /** The line given up, closed with 1000 where a socket is: the session that showed the activity is gone. */
    private fun lose(): List<Action> = drop() + Action.Lost

    private fun forgetSession() {
        sessionId = null
        seq = null
        resumeUrl = null
    }

    /** The wait before the next try: 1 s, 2 s, 4 s and on, a minute at most, each between half of it and all of it. */
    private fun backoff(): Long {
        val full = minOf(MAX_WAIT_MS, 1_000L shl minOf(attempt, 6))
        attempt++
        return full / 2 + (full / 2 * random.nextDouble()).toLong()
    }

    companion object {
        const val NO_CODE = -1
        const val NORMAL = 1000
        const val KEEP_SESSION = 4000
        const val SIGN_IN_REFUSED = 4004
        const val RATE_LIMITED = 4008
        const val RATE_LIMITED_WAIT_MS = 60_000L
        const val MAX_WAIT_MS = 60_000L
        const val DEFAULT_INTERVAL_MS = 41_250L
        val NEW_SESSION_CODES = setOf(4003, 4005, 4007, 4009)
        val STOP_CODES = 4010..4014

        private val SOCKET = setOf(Phase.CONNECTING, Phase.HELLO, Phase.IDENTIFYING, Phase.RESUMING, Phase.READY, Phase.INVALID)
        private val OPEN = setOf(Phase.HELLO, Phase.IDENTIFYING, Phase.RESUMING, Phase.READY, Phase.INVALID)
        private val BEATING = setOf(Phase.IDENTIFYING, Phase.RESUMING, Phase.READY, Phase.INVALID)

        /**
         * A status as Discord reported it for one of the account's sessions, as InterTune may send it back: Discord's own
         * four, offline (how an invisible session is reported) as invisible, and nothing else.
         */
        fun sendable(received: String?): String? = when (received) {
            "online", "idle", "dnd", "invisible" -> received
            "offline" -> "invisible"
            else -> null
        }
    }
}

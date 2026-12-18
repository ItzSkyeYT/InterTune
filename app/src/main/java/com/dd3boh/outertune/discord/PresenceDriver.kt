/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.util.Log
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.together.JoinOffer

/**
 * What Discord presence does, decided in plain Kotlin so a whole run is tested with stand-ins (PresenceDriverTest): when
 * the line opens and closes, what goes on it and when, and what is cleared. DiscordPresence hands it what happens (the
 * settings, the player's events, what the line says, the timers it asked for, the sign-in read, a cover come) and does
 * what it asks through [Host]. Main thread, one input at a time.
 *
 * It holds the plan for what the player does (PresencePlan), the pace of updates (PresencePacer) and the protocol
 * (GatewayMachine): what shows from this session, what waits to go (the latest only), and the sign-in, held only while
 * the line is wanted and let go with it. Under the machine is a safety net ([watch]): a line that stays down while
 * something waits to show is made again from nothing after a while, as an app restart makes it.
 */
internal class PresenceDriver(
    private val host: Host,
    /** The buttons' words, in the app's language. */
    private val labels: PresenceLabels,
    private val machine: GatewayMachine = GatewayMachine(),
    private val pacer: PresencePacer = PresencePacer(),
    /** InterTune's application at Discord: without it there is no picture, no button, and no cover is asked for. */
    private val applicationId: String = DiscordApp.APPLICATION_ID,
) {
    /** What the driver asks of the phone: the player, the line, the timers and the sign-in. Main thread. */
    interface Host {
        /** Follows the player's events, or stops following them. */
        fun follow(on: Boolean)

        /** What the player is doing now. Its [PlayerSnapshot.pausedAt] is the driver's to set. */
        fun player(): PlayerSnapshot

        /** Opens a socket to [url], the one before given up. */
        fun open(url: String)

        /** Sends [text] on the socket there is; false when there is none. */
        fun send(text: String): Boolean

        /** Closes the socket there is with [code]. */
        fun close(code: Int)

        /** Whether what the socket numbered [socket] said still counts. */
        fun isCurrent(socket: Long): Boolean

        /** Hands [input] back at [at], on the driver's clock, in place of the one waiting under [key]. */
        fun wake(key: Any, at: Long, input: Input)

        /** Every wake still waiting, forgotten. */
        fun cancelWakes()

        /** Reads the sign-in off the main thread and hands it back as [Input.Token] with [asked]. */
        fun readToken(asked: Int)

        /** The key Discord gave for the cover at [url], if it has given one. */
        fun cachedCover(url: String): String?

        /** Asks Discord for the cover at [url] with [token], off the main thread; [Input.Cover] once it has come. */
        fun askCover(url: String, token: String)

        /** The number Discord serves the application's picture [name] by, once known (DiscordCovers.art). */
        fun cachedArt(name: String): String?

        /** Asks Discord for the numbers of the application's pictures, off the main thread; [Input.Cover] once they came. */
        fun askArt()

        /** Discord refused the sign-in (4004). */
        fun refused()

        /** The vault had no sign-in to give after all. */
        fun notKept()
    }

    sealed interface Input {
        data class Settings(val settings: PresenceSettings) : Input
        data object Played : Input
        data class Heard(val socket: Long, val heard: DiscordGateway.Heard) : Input
        data class Timer(val timer: GatewayMachine.Timer) : Input
        data object Tick : Input

        /**
         * The sign-in read for a connection: [token] null when none is kept, [failed] for a failure that may pass (the
         * Keystore busy). Not a data class: its text would show the sign-in.
         */
        class Token(val token: String?, val failed: Boolean, val asked: Int) : Input
        data object Cover : Input

        /**
         * Where the Listen together button leads, while it leads anywhere (DoorPlan.offer); null otherwise. Not a data
         * class: whoever has the link can ask, so its text never shows it.
         */
        class Join(val offer: JoinOffer?) : Input
    }

    /** What waits to go to Discord: the latest only. */
    private sealed interface Waiting {
        data class Show(val activity: PresenceActivity) : Waiting
        data object Clear : Waiting
    }

    private var settings = PresenceSettings(on = false, signedIn = false, historyPaused = false)
    private var listening = false
    private var snapshot: PlayerSnapshot? = null
    private var pausedAt: Long? = null

    /** The sign-in, held only while the line is wanted. */
    private var token: String? = null
    private var tokenAsked = 0
    private var connectTo: String? = null

    /** What Discord shows from this session, and with which status. */
    private var shown: PresenceActivity? = null
    private var shownStatus: String? = null
    private var waiting: Waiting? = null

    /** Since when nothing shows on a line that is up. */
    private var idleSince: Long? = null

    /** Since when something has waited to show on a line that is not ready: the safety net's clock ([watch]). */
    private var notReadySince: Long? = null

    /** Paused for a moment (Plan.Hold): what shows stays as it is, and nothing new goes. */
    private var holding = false
    private var coverAsked: String? = null
    private var coverWaitEnds = 0L
    private var artAskedAt: Long? = null
    private var ended = false

    /** The Listen together button, null while it leads nowhere. */
    private var join: JoinOffer? = null

    private val coversEnabled: Boolean get() = applicationId.isNotEmpty()

    /** Where the protocol stands: for a test. */
    val phase: GatewayMachine.Phase get() = machine.phase

    /** [input], at [now] on the clock the timers go by. */
    fun handle(input: Input, now: Long) {
        if (ended) return
        when (input) {
            is Input.Settings -> settingsChanged(input.settings, now)
            Input.Played -> if (listening) read(now)
            // What a socket given up said before it was is not acted on.
            is Input.Heard -> if (host.isCurrent(input.socket)) when (val heard = input.heard) {
                DiscordGateway.Heard.Opened -> act(machine.opened())
                is DiscordGateway.Heard.Message -> act(machine.heard(heard.message, now))
                is DiscordGateway.Heard.Closed -> {
                    // Closed by Discord with a code: a warning, which a phone that hides an app's info lines keeps (his
                    // S25U, 17 Dec 2026: a line that died could not be read back), and so does Report a problem.
                    val code = heard.code
                    if (code != null) Log.w(TAG, "Discord's line closed: $code") else Log.i(TAG, "Discord's line closed: dropped")
                    act(machine.closed(heard.code, now))
                }
            }
            is Input.Timer -> act(machine.timer(input.timer, now))
            is Input.Token -> tokenRead(input, now)
            is Input.Join -> join = input.offer
            Input.Tick, Input.Cover -> Unit
        }
        decide(now)
    }

    /** The music service ends: what shows goes at once, the line closes, and the player is no longer followed. */
    fun end(now: Long) {
        if (ended) return
        ended = true
        if (listening) host.follow(false)
        listening = false
        closeLine(now)
    }

    private fun settingsChanged(new: PresenceSettings, now: Long) {
        settings = new
        // A line Discord stopped starts again with the next sign-in, at once, without its long wait (watch).
        if (!settings.signedIn && machine.phase == GatewayMachine.Phase.STOPPED) act(machine.reset())
        val follow = settings.on && settings.signedIn && !settings.historyPaused
        if (follow && !listening) {
            host.follow(true)
            listening = true
            read(now)
        } else if (!follow && listening) {
            host.follow(false)
            listening = false
            snapshot = null
            pausedAt = null
        }
    }

    /** What the player is doing now, and since when it has stopped going: paused, or held back by a call. */
    private fun read(now: Long) {
        val s = host.player()
        pausedAt = if (s.going) null else pausedAt ?: now
        snapshot = s.copy(pausedAt = pausedAt)
    }

    private fun decide(now: Long) {
        if (ended) return
        val song = snapshot?.song
        val cover = if (coversEnabled) song?.cover?.let(host::cachedCover) else null
        val plan = PresencePlan.plan(snapshot, settings, now, labels, join = join, cover = cover, applicationId = applicationId, art = host::cachedArt)
        holding = plan is Plan.Hold
        when (plan) {
            Plan.Close -> {
                closeLine(now)
                return
            }
            Plan.Clear -> {
                waiting = if (shown != null) Waiting.Clear else null
                // Only a clear waits: the session that shows the song may be resumed to send it, but no new session is
                // made for it, which would show nothing anyway (GatewayMachine.onlyResume).
                if (waiting == Waiting.Clear) act(machine.onlyResume())
            }
            is Plan.Hold -> host.wake(HOLD, plan.until, Input.Tick)
            is Plan.Show -> {
                waiting = Waiting.Show(plan.activity)
                act(machine.want())
                askCover(song, now)
                askArt(now)
            }
        }
        flush(now)
        watch(now)
    }

    /**
     * The safety net under the line, whatever state it sticks in. The machine brings a line back by itself, but one still
     * not ready [STUCK_MS] after something began to wait to show is made again from nothing, as an app restart makes it
     * (17 Dec 2026: his status went while the music played on, and came back only when he restarted the app). A line
     * Discord stopped (4010 to 4014) gets [STOPPED_WAIT_MS], so Discord is asked a few times an hour at most. The clock
     * stops only once the line is ready or let go: a stopped line keeps it while nothing shows, so a song much later
     * brings the line back at once.
     */
    private fun watch(now: Long) {
        if (machine.ready) {
            notReadySince = null
            return
        }
        if (waiting !is Waiting.Show) return
        var since = notReadySince ?: now
        if (now - since >= stuckAfter()) {
            Log.w(TAG, "Discord's line not ready for ${(now - since) / 60_000} min (${machine.phase}): made again")
            act(machine.reset())
            act(machine.want())
            since = now
        }
        notReadySince = since
        host.wake(STUCK, since + stuckAfter(), Input.Tick)
    }

    /** How long the line may stay not ready before [watch] makes it again: longer for a line Discord stopped. */
    private fun stuckAfter(): Long = if (machine.phase == GatewayMachine.Phase.STOPPED) STOPPED_WAIT_MS else STUCK_MS

    /** Sends what waits, when the line is ready and the pace allows. */
    private fun flush(now: Long) {
        val w = waiting
        if (w == null && shown == null) {
            idle(now)
            return
        }
        idleSince = null
        if (w == null || !machine.ready) return
        when (w) {
            is Waiting.Show -> {
                if (w.activity.same(shown) && shownStatus == machine.status) {
                    waiting = null
                    return
                }
                if (holding) return
                // A cover, or the pictures' numbers, asked for a moment ago: the card waits for them a little, then goes.
                coverWaitUntil(now)?.let {
                    host.wake(COVER, it, Input.Tick)
                    return
                }
                val slot = pacer.nextSlot(now)
                if (slot > now) {
                    host.wake(PACE, slot, Input.Tick)
                    return
                }
                if (!sendPresence(w.activity)) return
                pacer.sent(now)
                shown = w.activity
                shownStatus = machine.status
                waiting = null
            }
            Waiting.Clear -> {
                if (shown == null) {
                    waiting = null
                    idle(now)
                    return
                }
                // Discord takes no more updates for a while: closing the line takes the activity away at once.
                if (pacer.full(now)) {
                    closeLine(now)
                    return
                }
                val slot = pacer.nextSlot(now)
                if (slot > now) {
                    host.wake(PACE, slot, Input.Tick)
                    return
                }
                if (!sendPresence(null)) return
                pacer.sent(now)
                shown = null
                shownStatus = null
                waiting = null
                idle(now)
            }
        }
    }

    /**
     * Nothing shows and nothing waits. A line that is up stays [LINGER_MS], so music back soon needs no new session, then
     * closes; one still on its way, or waiting to come back, is not wanted any more. One Discord stopped has no socket to
     * close, and keeps the time it has been down, so the next try waits no longer than it must ([watch]).
     */
    private fun idle(now: Long) {
        when {
            machine.ready -> {
                val since = idleSince ?: now.also { idleSince = it }
                if (now - since >= LINGER_MS) closeLine(now) else host.wake(LINGER, since + LINGER_MS, Input.Tick)
            }
            machine.phase != GatewayMachine.Phase.CLOSED && machine.phase != GatewayMachine.Phase.STOPPED -> closeLine(now)
        }
    }

    /**
     * The line closed with 1000, which ends the session and takes its activity away at once; a clear first where Discord
     * takes one now.
     */
    private fun closeLine(now: Long) {
        if (shown != null && machine.ready && !pacer.full(now)) {
            if (sendPresence(null)) pacer.sent(now)
        }
        act(machine.drop())
        letGo()
    }

    /**
     * [activity] sent as what shows from this session, none to clear it, with the status Discord gave the session; false
     * when there is no line. The debug app says what went, to be read with adb (logcat -s DiscordPresence): the frame holds
     * no sign-in, and each button's address is cut at its #, where a door's key is (GatewayFrames.loggable). A debug line
     * of this tag reaches no report or run log, which keep its warnings only (ProblemLog, RunLogs).
     */
    private fun sendPresence(activity: PresenceActivity?): Boolean {
        if (!host.send(GatewayFrames.presence(activity, machine.status))) return false
        if (BuildConfig.DEV_BUILD) Log.d(TAG, "Sent to Discord: ${GatewayFrames.presence(activity?.let(GatewayFrames::loggable), machine.status)}")
        return true
    }

    /** Everything of the line let go, the sign-in with it: nothing shows, nothing waits, no timer runs. */
    private fun letGo() {
        shown = null
        shownStatus = null
        waiting = null
        idleSince = null
        notReadySince = null
        token = null
        connectTo = null
        tokenAsked++
        host.cancelWakes()
    }

    private fun act(actions: List<GatewayMachine.Action>) {
        for (action in actions) when (action) {
            is GatewayMachine.Action.Connect -> connect(action.url)
            is GatewayMachine.Action.Send -> frame(action.frame)?.let { host.send(it) }
            is GatewayMachine.Action.Close -> host.close(action.code)
            is GatewayMachine.Action.Wake -> host.wake(action.timer, action.at, Input.Timer(action.timer))
            is GatewayMachine.Action.Ready -> {
                Log.i(TAG, if (action.fresh) "Discord's line is ready" else "Discord's line is back")
                // A new session shows nothing yet; a resumed one still shows what it did.
                if (action.fresh) {
                    shown = null
                    shownStatus = null
                }
            }
            // What shows goes again with the status Discord gave: flush sees the status changed.
            GatewayMachine.Action.StatusChanged -> if (waiting == null) shown?.let { waiting = Waiting.Show(it) }
            GatewayMachine.Action.SignedOut -> {
                shown = null
                token = null
                // Known here at once, so nothing connects again before the card has heard it.
                settings = settings.copy(signedIn = false)
                host.refused()
            }
            GatewayMachine.Action.Stopped -> {
                Log.w(TAG, "Discord stopped the line: tried again ${STOPPED_WAIT_MS / 60_000} min on")
                shown = null
                token = null
            }
            // The session that showed the song is gone at Discord, and the song with it: nothing is left to clear.
            GatewayMachine.Action.Lost -> {
                Log.i(TAG, "Discord's session ended, and what it showed with it")
                letGo()
            }
        }
    }

    /** Opens the socket, once the sign-in is read off the main thread for a line that has none yet. */
    private fun connect(url: String) {
        if (token != null) {
            host.open(url)
            return
        }
        connectTo = url
        host.readToken(++tokenAsked)
    }

    private fun tokenRead(input: Input.Token, now: Long) {
        val url = connectTo
        if (input.asked != tokenAsked || url == null || machine.phase != GatewayMachine.Phase.CONNECTING) return
        connectTo = null
        if (input.failed) {
            // The Keystore busy for a moment: tried again later as a line that failed to open is, the sign-in still kept.
            act(machine.closed(null, now))
            return
        }
        val read = input.token
        if (read == null) {
            // Nothing kept after all: signed out, and nothing to connect with.
            settings = settings.copy(signedIn = false)
            host.notKept()
            closeLine(now)
            return
        }
        token = read
        host.open(url)
    }

    private fun frame(frame: GatewayMachine.Frame): String? = when (frame) {
        GatewayMachine.Frame.Identify -> token?.let(GatewayFrames::identify)
        is GatewayMachine.Frame.Resume -> token?.let { GatewayFrames.resume(it, frame.sessionId, frame.seq) }
        is GatewayMachine.Frame.Heartbeat -> GatewayFrames.heartbeat(frame.seq)
    }

    /** Asks Discord for the cover of [song] once, while the line has its sign-in; the card waits [COVER_WAIT_MS] for it. */
    private fun askCover(song: PresenceSong?, now: Long) {
        val cover = song?.cover ?: return
        if (!coversEnabled || coverAsked == cover || host.cachedCover(cover) != null) return
        val t = token ?: return
        coverAsked = cover
        coverWaitEnds = now + COVER_WAIT_MS
        host.askCover(cover, t)
    }

    /**
     * Asks Discord for the numbers of the application's pictures (the logo, the pause sign) while they are wanted and not
     * known, at most once in [ART_RETRY_MS]; the card waits [COVER_WAIT_MS] for them, as for a cover.
     */
    private fun askArt(now: Long) {
        if (!coversEnabled || host.cachedArt(DiscordApp.LOGO_ASSET) != null) return
        val at = artAskedAt
        if (at != null && now - at < ART_RETRY_MS) return
        artAskedAt = now
        host.askArt()
    }

    private fun coverWaitUntil(now: Long): Long? {
        val art = artAskedAt?.let { it + COVER_WAIT_MS }?.takeIf { now < it && host.cachedArt(DiscordApp.LOGO_ASSET) == null }
        val cover = snapshot?.song?.cover
        val forCover = coverWaitEnds.takeIf { cover != null && coverAsked == cover && host.cachedCover(cover) == null && now < it }
        return listOfNotNull(art, forCover).maxOrNull()
    }

    companion object {
        private const val TAG = "DiscordPresence"

        /** How long a line with nothing to show stays up, so music back soon needs no new session. */
        const val LINGER_MS = 2 * 60 * 1000L

        /**
         * How long a line may stay not ready while something waits to show, before it is made again from nothing
         * ([watch]): well over the machine's longest wait (a minute) and a socket's timeouts, so a line on its way back
         * is left to come back.
         */
        const val STUCK_MS = 5 * 60 * 1000L

        /** The same for a line Discord stopped (4010 to 4014), which no quick retry mends: one try in that while at most. */
        const val STOPPED_WAIT_MS = 15 * 60 * 1000L

        /** How long the card waits for a cover asked for, before it goes with the logo. */
        const val COVER_WAIT_MS = 1_500L

        /** How long after asking for the pictures' numbers in vain they are asked for again. */
        const val ART_RETRY_MS = 60_000L

        private const val HOLD = "hold"
        private const val PACE = "pace"
        private const val COVER = "cover"
        private const val LINGER = "linger"
        private const val STUCK = "stuck"
    }
}

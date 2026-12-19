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
 * What goes to InterTune for Discord and when (DiscordWay.APP), decided in plain Kotlin so a whole run is tested with
 * stand-ins (AddonDriverTest), as PresenceDriver decides it for the sign-in's line. The plan is the same one
 * (PresencePlan), and so is the pace (PresencePacer). Main thread, one input at a time.
 *
 * The add-on is bound only while something shows: bound as a song starts to show, and let go as soon as nothing does, so
 * that Android can end it and nothing of it lingers. While it is bound and gone (it stopped, or was updated), Android may
 * bring it back by itself; when it hasn't by the next try, it is let go and bound afresh, each try waiting longer, a
 * minute at most. Back, it is handed what shows again.
 */
internal class AddonDriver(
    private val host: Host,
    /** The buttons' words, in the app's language. */
    private val labels: PresenceLabels,
    private val pacer: PresencePacer = PresencePacer(),
) {
    /** What the driver asks of the phone: the player, the add-on and the timers. Main thread. */
    interface Host {
        /** Follows the player's events, or stops following them. */
        fun follow(on: Boolean)

        /** What the player is doing now. Its [PlayerSnapshot.pausedAt] is the driver's to set. */
        fun player(): PlayerSnapshot

        /** Binds the add-on's service: [Input.Connected] once it is there. Nothing happens when it isn't ours to bind. */
        fun bind()

        /** Lets the service go, whether it ever came or not. */
        fun unbind()

        /** Hands [activity] to the add-on, null to take down what shows; false when the add-on isn't there. */
        fun send(activity: PresenceActivity?): Boolean

        /** Hands [input] back at [at], on the driver's clock, in place of the one waiting under [key]. */
        fun wake(key: Any, at: Long, input: Input)

        /** Every wake still waiting, forgotten. */
        fun cancelWakes()
    }

    /**
     * [on]: the add-on is the way chosen. [ready]: it is installed, and ours (AddonStanding.ours). [awake]: the phone hasn't
     * put it to sleep (AddonStanding.ASLEEP). Asleep, it is tried all the same, each try waiting longer, since not every
     * phone may say when it wakes; one that says so has it bound at once. [hidePaused]: Hide it while paused, which takes
     * the song down once a pause's grace is over (PresencePlan).
     */
    data class Settings(val on: Boolean, val ready: Boolean, val historyPaused: Boolean, val awake: Boolean = true, val hidePaused: Boolean = false) {
        /** What plays goes this way. */
        val wanted: Boolean get() = on && ready && !historyPaused
    }

    sealed interface Input {
        data class Changed(val settings: Settings) : Input
        data object Played : Input

        /**
         * Where the Listen together button leads, while it leads anywhere (DoorPlan.offer); null otherwise. Not a data
         * class: whoever has the link can ask, so its text never shows it.
         */
        class Join(val offer: JoinOffer?) : Input

        /** The add-on's service is there. */
        data object Connected : Input

        /** The add-on's service went. */
        data object Lost : Input
        data object Tick : Input
    }

    private var settings = Settings(on = false, ready = false, historyPaused = false)
    private var listening = false
    private var snapshot: PlayerSnapshot? = null
    private var pausedAt: Long? = null
    private var join: JoinOffer? = null

    /** Whether the service was asked for and not let go since, and whether it is there. */
    private var bound = false
    private var connected = false
    private var connectedAt = 0L

    /** When it is bound afresh if it isn't there by then, and how many times it was. */
    private var retryAt: Long? = null
    private var tries = 0

    /** What the add-on shows, and what waits to go to it: the latest only. */
    private var shown: PresenceActivity? = null
    private var waiting: PresenceActivity? = null
    private var ended = false

    /** [input], at [now] on the clock the timers go by. */
    fun handle(input: Input, now: Long) {
        if (ended) return
        when (input) {
            is Input.Changed -> changed(input.settings, now)
            Input.Played -> if (listening) read(now)
            is Input.Join -> join = input.offer
            Input.Connected -> if (bound) {
                connected = true
                connectedAt = now
                retryAt = null
                // Just started, or started again: it shows nothing yet.
                shown = null
            }
            // Said once for each time it was there: Android can report one loss twice, and one that never came has its wait.
            Input.Lost -> if (connected) {
                // One that stayed a while starts the waits again from the first.
                if (now - connectedAt >= STEADY_MS) tries = 0
                connected = false
                shown = null
                waitToRetry(now)
            }
            Input.Tick -> Unit
        }
        decide(now)
    }

    /** The music service ends: what shows goes at once, the add-on is let go, and the player is no longer followed. */
    fun end(now: Long) {
        if (ended) return
        ended = true
        if (listening) host.follow(false)
        listening = false
        letGo(now)
    }

    private fun changed(new: Settings, now: Long) {
        if (new.awake && !settings.awake && !connected) {
            retryAt = null
            tries = 0
        }
        settings = new
        val follow = new.wanted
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
        when (val plan = PresencePlan.planForAddon(snapshot, settings.wanted, now, labels, join, hidePaused = settings.hidePaused)) {
            // Nothing is kept up for a quick return, as the sign-in's line is: binding again costs next to nothing.
            Plan.Close, Plan.Clear -> letGo(now)
            // What shows stays as it is, and what waited to go does not any more.
            is Plan.Hold -> {
                waiting = null
                host.wake(HOLD, plan.until, Input.Tick)
            }
            is Plan.Show -> {
                waiting = plan.activity
                bind(now)
                send(now)
            }
        }
    }

    /** Binds the service where it isn't, or binds it afresh once it has had its time to come. */
    private fun bind(now: Long) {
        if (connected) return
        val at = retryAt
        if (at != null && now < at) return
        if (bound) host.unbind()
        bound = true
        host.bind()
        waitToRetry(now)
    }

    private fun waitToRetry(now: Long) {
        val at = now + minOf(MAX_WAIT_MS, FIRST_WAIT_MS shl minOf(tries, 5))
        tries++
        retryAt = at
        host.wake(RETRY, at, Input.Tick)
    }

    /** Sends what waits, once the add-on is there and the pace allows. */
    private fun send(now: Long) {
        val w = waiting ?: return
        if (!connected) return
        if (w.same(shown)) {
            waiting = null
            return
        }
        val slot = pacer.nextSlot(now)
        if (slot > now) {
            host.wake(PACE, slot, Input.Tick)
            return
        }
        // Not there after all: it is about to be said lost.
        if (!host.send(w)) return
        // For the debug app, to be read with adb (logcat -s DiscordPresence), addresses cut at their # as on the sign-in's line.
        if (BuildConfig.DEV_BUILD) Log.d(TAG, "Handed to InterTune for Discord: ${AddonWire.encode(GatewayFrames.loggable(w))}")
        pacer.sent(now)
        shown = w
        waiting = null
    }

    /** Nothing shows: the add-on takes down what it shows, and is let go. */
    private fun letGo(now: Long) {
        waiting = null
        if (!bound) return
        // Never held back by the pace, since letting go takes the song down anyway; counted all the same.
        if (connected && shown != null && host.send(null)) pacer.sent(now)
        host.unbind()
        if (BuildConfig.DEV_BUILD) Log.d(TAG, "InterTune for Discord let go")
        bound = false
        connected = false
        shown = null
        retryAt = null
        tries = 0
        host.cancelWakes()
    }

    companion object {
        private const val TAG = "DiscordPresence"

        /** The wait for the service before it is bound afresh: this, doubled at each try, [MAX_WAIT_MS] at most. */
        const val FIRST_WAIT_MS = 2_000L
        const val MAX_WAIT_MS = 60_000L

        /** There this long, the add-on is taken to be well, and its next loss waits the least again. */
        const val STEADY_MS = 30_000L

        private const val HOLD = "hold"
        private const val PACE = "pace"
        private const val RETRY = "retry"
    }
}

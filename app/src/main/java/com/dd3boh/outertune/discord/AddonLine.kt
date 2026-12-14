/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.util.Log
import androidx.core.net.toUri

/**
 * The line to InterTune for Discord: its service, bound by its own name and spoken to over a Messenger (AddonWire). When
 * it is bound and what is said is AddonDriver's. Main thread.
 *
 * Who it talks to is checked twice (DiscordAddon): before the service is bound, so that nothing of somebody else's app is
 * started, and again once it answers, before a word is said to it.
 *
 * Each song carries a Messenger of InterTune's own ([alive]), on which nothing is ever said: the add-on watches it, and
 * takes the song down the moment InterTune's process is gone, whoever else may be holding its service.
 */
internal class AddonLine(private val context: Context, private val heard: (AddonDriver.Input) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val alive = Messenger(main)
    private var connection: Connection? = null

    /** The knocks so far. Each has an intent of its own, or Android answers it from what it keeps, without the add-on. */
    private var knocks = 0

    /**
     * Binds the service, the one before let go. Nothing is bound when the add-on isn't there or isn't ours. Asleep, it is
     * asked for all the same: plain Android says no, and a phone that wakes it for that is welcome to.
     */
    fun bind() {
        unbind()
        if (!DiscordAddon.standing(context).ours) return
        val mine = Connection()
        connection = mine
        val asked = runCatching {
            context.bindService(Intent().setComponent(DiscordAddon.component), mine, Context.BIND_AUTO_CREATE)
        }.onFailure { Log.w(TAG, "InterTune for Discord can't be bound: ${it.javaClass.simpleName}") }.getOrDefault(false)
        // Android asks for the unbind even where it said no.
        if (!asked) unbind()
    }

    /** Lets the service go. Nothing it says from now on is heard. */
    fun unbind() {
        val mine = connection ?: return
        connection = null
        runCatching { context.unbindService(mine) }
    }

    /** Hands [activity] over, null for a clear; false when the service isn't there. */
    fun send(activity: PresenceActivity?): Boolean {
        val service = connection?.service ?: return false
        knock()
        val message = Message.obtain(null, if (activity == null) AddonWire.CLEAR else AddonWire.SHOW)
        if (activity != null) message.data = Bundle().apply { putString(AddonWire.SONG, AddonWire.encode(activity)) }
        message.replyTo = alive
        return try {
            service.send(message)
            true
        } catch (e: RemoteException) {
            // Its process has just gone; Android says so to the connection next.
            false
        }
    }

    /**
     * Wakes the add-on for what is about to be said to it. Samsung's phones freeze an app that isn't on screen, even one held
     * bound by an app that plays: on his S25U (14 Dec 2026) the add-on was frozen a minute after its screen was left, and
     * each song waited until it was opened again. What thaws it there, by the phone's own log, is a new bind, and for some
     * six seconds, where a song takes less than one. So each message comes with a bind of its own, let go after [KNOCK_MS].
     */
    private fun knock() {
        val knock = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) = Unit
            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        val intent = Intent(AddonWire.KNOCK).setComponent(DiscordAddon.component).setData("knock:${++knocks}".toUri())
        val asked = runCatching { context.bindService(intent, knock, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        // Android asks for the unbind even where it said no.
        val letGo = Runnable { runCatching { context.unbindService(knock) } }
        if (asked) main.postDelayed(letGo, KNOCK_MS) else letGo.run()
    }

    private inner class Connection : ServiceConnection {
        var service: Messenger? = null
            private set

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (connection !== this) return
            if (name != DiscordAddon.component || !DiscordAddon.standing(context).ours) {
                Log.w(TAG, "What answered isn't InterTune for Discord: nothing is sent")
                unbind()
                return
            }
            service = Messenger(binder)
            heard(AddonDriver.Input.Connected)
        }

        override fun onServiceDisconnected(name: ComponentName) = lost()

        // Updated or stopped for good: this connection never comes back, and the driver binds afresh.
        override fun onBindingDied(name: ComponentName) = lost()

        override fun onNullBinding(name: ComponentName) = lost()

        private fun lost() {
            if (connection !== this) return
            service = null
            heard(AddonDriver.Input.Lost)
        }
    }

    private companion object {
        const val TAG = "DiscordPresence"

        /** How long a knock holds the add-on: past what it needs to hand a song to Discord, a new connection included. */
        const val KNOCK_MS = 8_000L
    }
}

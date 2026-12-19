/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.content.Context
import androidx.media3.common.Player
import com.dd3boh.outertune.constants.DiscordHidePausedKey
import com.dd3boh.outertune.constants.DiscordWayKey
import com.dd3boh.outertune.constants.PauseListenHistoryKey
import com.dd3boh.outertune.discord.AddonDriver.Input
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * What plays, handed to InterTune for Discord (DiscordWay.APP), over one music service's player: the Android side of an
 * [AddonDriver], which decides everything in plain Kotlin and is tested whole. One actor on the main thread, as the
 * sign-in's line is: the settings, the player's events, the Listen together button, the timers and the add-on's coming and going
 * reach the driver through one channel, one at a time. Nothing here signs in, and nothing goes over the network.
 */
internal class AddonRun(private val context: Context, private val playing: Playing) : AddonDriver.Host {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val inputs = Channel<Input>(Channel.UNLIMITED)
    private val line = AddonLine(context) { inputs.trySend(it) }
    private val wakes = Wakes(scope)
    private val driver = AddonDriver(this, playing.labels)
    private var ended = false

    /** Every event of the player, as a whole: what it is doing is read again then. */
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            inputs.trySend(Input.Played)
        }
    }

    fun begin() {
        scope.launch {
            launch {
                wants().collect {
                    playing.goes(DiscordWay.APP, it.wanted)
                    inputs.send(Input.Changed(it))
                }
            }
            launch { playing.offers.collect { inputs.send(Input.Join(it)) } }
            for (input in inputs) driver.handle(input, presenceClock())
        }
    }

    fun end() {
        if (ended) return
        ended = true
        driver.end(presenceClock())
        scope.cancel()
        inputs.close()
    }

    /**
     * Whether this is the way, where the add-on stands, Pause listen history and Hide it while paused. Android is asked
     * about the add-on only once it is the way, and says then when it is installed, updated, removed, or put to sleep by
     * the phone.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun wants(): Flow<AddonDriver.Settings> =
        context.dataStore.data
            .map { Triple(DiscordWay.of(it[DiscordWayKey]), it[PauseListenHistoryKey] ?: false, it[DiscordHidePausedKey] ?: false) }
            .distinctUntilChanged()
            .flatMapLatest { (way, historyPaused, hidePaused) ->
                if (way != DiscordWay.APP || historyPaused) flowOf(way.forAddon(ready = false, historyPaused = historyPaused, hidePaused = hidePaused))
                else DiscordAddon.standings(context).map {
                    way.forAddon(ready = it.ours, historyPaused = false, awake = it != AddonStanding.ASLEEP, hidePaused = hidePaused)
                }
            }
            .distinctUntilChanged()

    override fun follow(on: Boolean) = playing.follow(on, listener)

    override fun player(): PlayerSnapshot = playing.snapshot()

    override fun bind() = line.bind()

    override fun unbind() = line.unbind()

    override fun send(activity: PresenceActivity?): Boolean = line.send(activity)

    override fun wake(key: Any, at: Long, input: Input) = wakes.set(key, at) { inputs.trySend(input) }

    override fun cancelWakes() = wakes.cancel()
}

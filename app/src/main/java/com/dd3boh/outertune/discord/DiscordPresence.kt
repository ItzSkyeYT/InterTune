/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.DiscordHidePausedKey
import com.dd3boh.outertune.constants.DiscordWayKey
import com.dd3boh.outertune.constants.PauseListenHistoryKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.discord.PresenceDriver.Input
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.podcasts.Episodes
import com.dd3boh.outertune.together.JoinOffer
import com.dd3boh.outertune.ui.utils.resize
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Discord Rich Presence (Unreleased.DISCORD_PRESENCE): while music plays, the person's Discord profile shows Listening to
 * InterTune with the song, its artists, the album, the cover and the time bar, and nothing once it stops.
 *
 * It gets there one of two ways, the person's choice (DiscordWay), each with a run of its own that never knows of the
 * other: handed to InterTune for Discord, the add-on, which gives it to the Discord app on the phone (AddonRun,
 * AddonDriver); or on InterTune's own line to Discord, signed in as the person (SignedInRun, PresenceDriver). Each asks
 * only whether it is the way: changing from one to the other ends the first at once and starts the second.
 *
 * The music service attaches its player once it is built and detaches it as it ends. The player is the service's routed
 * one, so the phone and a cast alike are followed. With Discord off, or listen history paused, nothing listens to the
 * player, no line is open and no request goes anywhere: only the settings are watched, for the switch.
 *
 * Others see two buttons under the song (PresencePlan): Listen together, where they ask the person to listen together, with
 * how many are in the room while there is one (ListenRequests); and Open in InterTune, the song's share page.
 */
@Singleton
class DiscordPresence @Inject constructor(
    @ApplicationContext private val context: Context,
    private val account: DiscordAccount,
) {
    private var signedIn: SignedInRun? = null
    private var addon: AddonRun? = null

    private val _on = MutableStateFlow(false)
    /**
     * Whether what plays goes to the person's profile: one of the two ways is picked and ready, and listen history isn't
     * paused. False with no music service.
     */
    val on: StateFlow<Boolean> = _on

    /**
     * Follows [player] from now on, in place of any before, and [offers], where the Listen together button leads (null for
     * no button). Main thread. Returns at once without the flag.
     */
    fun attach(player: Player, offers: Flow<JoinOffer?>) {
        if (!Unreleased.DISCORD_PRESENCE) return
        detach()
        val playing = Playing(context, player, offers, _on)
        signedIn = SignedInRun(context, account, playing).also { it.begin() }
        addon = AddonRun(context, playing).also { it.begin() }
    }

    /** The music service ends: what shows goes at once, whichever way it went. Main thread. */
    fun detach() {
        signedIn?.end()
        signedIn = null
        addon?.end()
        addon = null
        _on.value = false
    }
}

/** The clock the drivers and their timers go by: it goes on while the phone sleeps. */
internal fun presenceClock(): Long = SystemClock.elapsedRealtime()

/** A driver's timers on [scope], each under its own key: a new one takes the place of the one before it. */
internal class Wakes(private val scope: CoroutineScope) {
    private val waiting = HashMap<Any, Job>()

    /** Runs [then] at [at], by [presenceClock]. */
    fun set(key: Any, at: Long, then: () -> Unit) {
        waiting.remove(key)?.cancel()
        waiting[key] = scope.launch {
            delay((at - presenceClock()).coerceAtLeast(0L))
            then()
        }
    }

    fun cancel() {
        waiting.values.forEach { it.cancel() }
        waiting.clear()
    }
}

/**
 * What plays, read for both ways to Discord: one music service's player, and [offers], where the Listen together button
 * leads. [on] is told whether what plays goes there by either way. Main thread.
 */
internal class Playing(
    context: Context,
    private val player: Player,
    val offers: Flow<JoinOffer?>,
    private val on: MutableStateFlow<Boolean>,
) {
    private val goes = HashSet<DiscordWay>()

    /** What plays goes to the profile by [way] now, or no more. */
    fun goes(way: DiscordWay, now: Boolean) {
        if (now) goes += way else goes -= way
        on.value = goes.isNotEmpty()
    }

    /** The buttons' words, in the app's language. */
    val labels = PresenceLabels(
        listenTogether = context.getString(R.string.discord_listen_together),
        // Read without its number, which PresencePlan.joinWords puts in.
        listenTogetherWith = context.getString(R.string.discord_listen_together_with),
        openInApp = context.getString(R.string.discord_open_in_app),
        paused = context.getString(R.string.discord_paused),
    )

    /** [listener] hears every event of the player from now on, or no more. */
    fun follow(on: Boolean, listener: Player.Listener) {
        if (on) player.addListener(listener) else player.removeListener(listener)
    }

    /** What the player is doing now. */
    fun snapshot(): PlayerSnapshot = PlayerSnapshot(
        song = player.currentMediaItem?.metadata?.let(::songOf),
        meansToPlay = player.playWhenReady,
        state = when (player.playbackState) {
            Player.STATE_BUFFERING -> PlayState.BUFFERING
            Player.STATE_READY -> PlayState.READY
            Player.STATE_ENDED -> PlayState.ENDED
            else -> PlayState.IDLE
        },
        positionMs = player.currentPosition,
        durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
        speed = player.playbackParameters.speed,
        readAt = System.currentTimeMillis(),
        pausedAt = null,
        // A call has the sound: the player still means to play, and Discord is told it paused.
        held = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,
    )

    private fun songOf(meta: MediaMetadata): PresenceSong {
        val artists = meta.artists.map { it.name }
        val local = meta.isLocal
        return PresenceSong(
            id = meta.id,
            title = meta.title,
            artists = artists,
            album = meta.album?.title?.takeIf { it.isNotBlank() },
            cover = if (local) null else meta.thumbnailUrl?.resize(PresencePlan.COVER_PX, PresencePlan.COVER_PX)?.takeIf { it.startsWith("https://") },
            page = if (local) null else ShareLinks.song(meta.id, meta.title, artists, meta.duration, meta.album != null).page,
            local = local,
            knownLengthMs = meta.duration.takeIf { it > 0 }?.let { it * 1000L } ?: 0L,
            // An episode goes to nobody outside (PodcastsKeptOutTest), Discord included.
            episode = Unreleased.PODCASTS && (Episodes.isKnown(meta.id) || Episodes.says(meta)),
        )
    }
}

/**
 * InterTune's own line to Discord, signed in as the person (DiscordWay.SIGNED_IN), over one music service's player: the
 * Android side of a [PresenceDriver], which decides everything in plain Kotlin and is tested whole.
 *
 * One actor on the main thread: what happens (the settings, a snapshot of the player at each of its events, the socket
 * (DiscordGateway), the timers, the sign-in read and the covers (DiscordCovers)) goes through one channel to the driver,
 * one at a time. The sign-in is read from the vault as the line connects, held while the line is wanted and let go with
 * it; it is never logged, and goes only to discord.com and the gateway. No wake lock is taken.
 */
private class SignedInRun(
    private val context: Context,
    private val account: DiscordAccount,
    private val playing: Playing,
) : PresenceDriver.Host {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val inputs = Channel<Input>(Channel.UNLIMITED)

    // Made the first time the line is wanted: with Discord off, not even a client is built.
    private val gateway by lazy { DiscordGateway(DiscordHttp.client) { socket, heard -> inputs.trySend(Input.Heard(socket, heard)) } }
    private val covers by lazy { DiscordCovers(DiscordHttp.client) }
    private val wakes = Wakes(scope)
    private val driver = PresenceDriver(this, playing.labels)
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
                    playing.goes(DiscordWay.SIGNED_IN, it.wanted)
                    inputs.send(Input.Settings(it))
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
     * Whether this is the way, the sign-in, Pause listen history and Hide it while paused. The sign-in is read only once it
     * is the way, so otherwise nothing asks the Keystore.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun wants(): Flow<PresenceSettings> =
        context.dataStore.data
            .map { Triple(DiscordWay.of(it[DiscordWayKey]), it[PauseListenHistoryKey] ?: false, it[DiscordHidePausedKey] ?: false) }
            .distinctUntilChanged()
            .flatMapLatest { (way, historyPaused, hidePaused) ->
                if (way != DiscordWay.SIGNED_IN || historyPaused) flowOf(way.forSignIn(signedIn = false, historyPaused = historyPaused, hidePaused = hidePaused))
                else {
                    account.load()
                    account.state.map { way.forSignIn(signedIn = it is DiscordSignIn.SignedIn, historyPaused = false, hidePaused = hidePaused) }
                }
            }
            .distinctUntilChanged()

    override fun follow(on: Boolean) = playing.follow(on, listener)

    override fun player(): PlayerSnapshot = playing.snapshot()

    override fun open(url: String) = gateway.open(url)

    override fun send(text: String): Boolean = gateway.send(text)

    override fun close(code: Int) = gateway.close(code)

    override fun isCurrent(socket: Long): Boolean = gateway.isCurrent(socket)

    override fun wake(key: Any, at: Long, input: Input) = wakes.set(key, at) { inputs.trySend(input) }

    override fun cancelWakes() = wakes.cancel()

    override fun readToken(asked: Int) {
        scope.launch(Dispatchers.IO) {
            // A failure that may pass (the Keystore busy) is told apart from no sign-in kept.
            val read = runCatching { account.token() }
            inputs.trySend(Input.Token(read.getOrNull(), read.isFailure, asked))
        }
    }

    override fun cachedCover(url: String): String? = covers.cached(url)

    override fun askCover(url: String, token: String) {
        scope.launch(Dispatchers.IO) {
            if (covers.fetch(url, token) != null) inputs.trySend(Input.Cover)
        }
    }

    override fun cachedArt(name: String): String? = covers.art(name)

    override fun askArt() {
        scope.launch(Dispatchers.IO) {
            if (covers.fetchArt()) inputs.trySend(Input.Cover)
        }
    }

    override fun refused() = account.refusedByDiscord()

    override fun notKept() = account.notKept()
}

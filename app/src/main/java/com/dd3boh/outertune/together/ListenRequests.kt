/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.dd3boh.outertune.constants.ListenRequestsGuestsKey
import com.dd3boh.outertune.constants.ListenRequestsKey
import com.dd3boh.outertune.constants.TogetherNameKey
import com.dd3boh.outertune.playback.MusicService
import com.dd3boh.outertune.ui.dialog.togetherName
import com.dd3boh.outertune.ui.dialog.togetherRelays
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Asking to listen together, on the phone that is asked (Unreleased.LISTEN_REQUESTS): keeps this phone's door open while it
 * should be (DoorPlan), shows who asks, and gives the person's answer. Let in brings them into the room this phone hosts,
 * or opens one.
 *
 * Who asks shows where the person is (his word of 14 Dec 2026): in InterTune, a message that opens the Listen together
 * sheet, where Let in and Not now are (ui/dialog/ListenRequest); elsewhere a notification with the same two (RequestNotice),
 * which comes too once InterTune is left while somebody waits.
 *
 * One for each music service, from its player's start to its end, on the main thread. With nothing going to Discord and no
 * guest's profile to offer the room on, no line is open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ListenRequests(
    private val service: MusicService,
    private val player: Player,
    /** Whether what plays goes to the person's Discord profile (DiscordPresence.on). */
    private val presence: StateFlow<Boolean>,
) {
    private data class Kept(val asks: Boolean, val guests: Boolean, val name: String?)
    private data class Now(val kept: Kept, val presence: Boolean, val playing: Boolean, val room: DoorPlan.Room?) {
        /** What plays goes to the person's own profile, and requests are allowed. */
        val mine: Boolean get() = presence && kept.asks
    }
    private class Key(val secret: ByteArray, val door: Door)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val memory = DoorMemory(File(service.noBackupFilesDir, DoorMemory.FILE))
    private val notice = RequestNotice(service)
    private val playing = MutableStateFlow(false)
    private var now: Now? = null
    private var key: Key? = null
    private var line: DoorLine? = null
    private var lineWatch: Job? = null
    private var reached = false
    private var letting = false

    private val _waiting = MutableStateFlow<DoorDesk.Request?>(null)
    /** The request the person is asked about now. */
    val waiting: StateFlow<DoorDesk.Request?> = _waiting

    private val _offer = MutableStateFlow<JoinOffer?>(null)
    /** The Listen together button on the person's own profile (DiscordPresence); null for none. */
    val offer: StateFlow<JoinOffer?> = _offer

    private val _forGuests = MutableStateFlow<Door?>(null)
    /** This phone's door, for the profiles of the guests in its room while the host lets them have it (RoomSettings.door). */
    val forGuests: StateFlow<Door?> = _forGuests

    private val _mine = MutableStateFlow(false)
    /** Whether this phone's own profile can have the button: a guest's word to its host (TogetherMessage.Here.shows). */
    val mine: StateFlow<Boolean> = _mine

    /** How many Listen together sheets are on screen: the request is on the sheet then, and no message says it too. */
    var sheets by mutableIntStateOf(0)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            playing.value = player.playWhenReady && (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
        }
    }

    /** The notification's buttons, for as long as this lasts: one left from before a restart answers nothing. */
    private val answered = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val request = waiting.value?.takeIf { it.from == intent.getStringExtra(RequestNotice.EXTRA_FROM) } ?: return
            if (intent.getStringExtra(RequestNotice.EXTRA_ANSWER) == RequestNotice.LET_IN) letIn(request) else notNow(request)
        }
    }

    fun begin() {
        notice.clear()
        player.addListener(listener)
        ContextCompat.registerReceiver(service, answered, IntentFilter(RequestNotice.action(service)), ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            // Looked at again as a request is over too: the music may have stopped while it waited.
            combine(kept(), presence, playingLately(), room(), waiting) { kept, presence, playing, room, _ -> Now(kept, presence, playing, room) }
                .collect { follow(it) }
        }
    }

    fun end() {
        player.removeListener(listener)
        runCatching { service.unregisterReceiver(answered) }
        close()
        notice.clear()
        scope.cancel()
    }

    private fun kept(): Flow<Kept> = service.dataStore.data
        .map { Kept(it[ListenRequestsKey] ?: true, it[ListenRequestsGuestsKey] ?: false, it[TogetherNameKey]?.trim()?.takeIf(String::isNotEmpty)) }
        .distinctUntilChanged()

    /** Playing, or stopped less than [LINGER_MS] ago: a pause between two songs doesn't shut the door. */
    private fun playingLately(): Flow<Boolean> = playing
        .transformLatest { on ->
            if (!on) delay(LINGER_MS)
            emit(on)
        }
        .onStart { emit(false) }
        .distinctUntilChanged()

    private fun room(): Flow<DoorPlan.Room?> = service.together.flatMapLatest { session ->
        session?.status?.map { status ->
            DoorPlan.Room(
                hosts = session.owner,
                locked = status.roomLocked,
                people = status.others + 1,
                guestShows = status.members.any { it.shows },
                door = status.settings?.door,
                host = status.members.firstOrNull { it.owner }?.name,
            )
        } ?: flowOf(null)
    }.distinctUntilChanged()

    private suspend fun follow(new: Now) {
        // Switched off: the links given out until now stop for good. On again, the door is a new one.
        if (now?.kept?.asks == true && !new.kept.asks) {
            close()
            key = null
            withContext(Dispatchers.IO) { memory.forget() }
        }
        now = new
        val stand = DoorPlan.stand(new.mine, new.playing, new.kept.guests, new.room)
        if (key == null && (stand == DoorPlan.Stand.OPEN || new.kept.guests)) {
            key = withContext(Dispatchers.IO) { memory.secret().let { Key(it, Door.of(it)) } }
        }
        _mine.value = new.mine
        _forGuests.value = key?.door?.takeIf { new.kept.guests }
        when {
            stand == DoorPlan.Stand.OPEN -> if (line == null) open()
            stand == DoorPlan.Stand.SHUT || waiting.value == null -> close()
        }
        tell()
    }

    private suspend fun open() {
        val key = key ?: return
        val opened = DoorLine(key.secret, key.door, togetherRelays(service).take(RELAYS), DoorPool.client, scope, showing = ::show)
        line = opened
        opened.start()
        lineWatch = scope.launch {
            opened.connected.collectLatest { relays ->
                // A phone that changes networks is back in a moment: the button doesn't come and go with it.
                if (relays == 0) delay(LOST_MS)
                reached = relays > 0
                tell()
            }
        }
        Log.i(TAG, "Open to requests to listen together")
    }

    private fun close() {
        val closing = line ?: return
        line = null
        lineWatch?.cancel()
        reached = false
        closing.stop()
        Log.i(TAG, "Closed to requests to listen together")
    }

    private fun tell() {
        val now = now ?: return
        _offer.value = DoorPlan.offer(now.mine, key?.door?.takeIf { reached }, now.kept.name, now.room)
    }

    private fun show(request: DoorDesk.Request?) {
        _waiting.value = request
        notice.follow(request, inFront = appInFront())
    }

    /** Brings the one who asks into the room this phone hosts, or into a new one. Nothing for a request that is over. */
    fun letIn(request: DoorDesk.Request) {
        if (letting || waiting.value !== request) return
        letting = true
        scope.launch {
            try {
                val code = service.together.value?.takeIf { it.owner && !it.status.value.roomLocked }?.code
                    ?: service.startTogether(RoomCode.generate(), owner = true, relays = togetherRelays(service), name = togetherName(service))?.code
                line?.answer(request, if (code != null) DoorWord.LetIn(code) else DoorWord.NotNow)
            } finally {
                letting = false
            }
        }
    }

    fun notNow(request: DoorDesk.Request) {
        if (!letting) line?.answer(request, DoorWord.NotNow)
    }

    /** Whether [door] is this phone's own: the person tapped their own button. */
    fun isOwn(door: Door): Boolean = key?.door == door

    companion object {
        private const val TAG = "Together"

        /** The room's relays this many of, the first ones, carry a door's line: who asks says it to all of them. */
        private const val RELAYS = 4
        private const val LINGER_MS = 120_000L
        private const val LOST_MS = 30_000L

        /** The notification's tap: the app opens with the Listen together sheet, where the request is (MainActivity). */
        const val OPEN_LINK = DoorLink.APP_LINK + "requests"
    }
}

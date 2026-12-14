/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** One end of the talk at a door, over the rooms' relays: hears what is sealed for [own], whose secret half is [secret], and says words to another key. */
internal class DoorPool(
    private val secret: ByteArray,
    own: Door,
    relays: List<String>,
    client: WebSocket.Factory,
    private val scope: CoroutineScope,
    clock: () -> Long,
    private val heard: (event: NostrEvent, word: DoorWord, live: Boolean) -> Unit,
) {
    private val pool = RelayPool(
        urls = relays,
        filter = buildJsonObject {
            put("kinds", JsonArray(listOf(JsonPrimitive(DoorWord.KIND))))
            put("#t", JsonArray(listOf(JsonPrimitive(own.tag))))
            // Wide enough for a phone whose clock is off by minutes: a relay goes by it for what comes live too.
            put("since", (System.currentTimeMillis() - CLOCKS_APART_MS) / 1000)
        },
        client = client,
        scope = scope,
        clock = clock,
        mostAMinute = MOST_A_MINUTE,
    )
    private val listening = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        pool.events.collect { incoming ->
            val event = incoming.event
            if (event.kind != DoorWord.KIND || event.content.length > LONGEST) return@collect
            // Slow (Secp256k1): never on the main thread.
            val word = withContext(Dispatchers.Default) { PairSeal.open(secret, event.pubkey, event.content) }?.let(DoorWord::decode)
            if (word != null) heard(event, word, incoming.live)
        }
    }

    val connected: StateFlow<Int> get() = pool.connected

    fun start() = pool.start()

    /** Says [word] to the one with [to], [times] times over: what is said as a relay drops reaches nobody. */
    fun say(to: Door, word: DoorWord, times: Int = 1): Job = scope.launch {
        repeat(times) { n ->
            if (n > 0) delay(AGAIN_MS)
            val event = withContext(Dispatchers.Default) {
                PairSeal.seal(secret, to.key, word.encode())?.let { NostrEvent.signed(secret, DoorWord.KIND, listOf(listOf("t", to.tag)), it) }
            }
            if (event != null) pool.publish(event)
        }
    }

    fun stop() {
        listening.cancel()
        pool.stop()
    }

    companion object {
        private const val AGAIN_MS = 1_500L

        /** A door's words are short: a longer one is nobody's. */
        private const val LONGEST = 2_000

        /** Far more than people asking make, and little enough for a phone to check. */
        const val MOST_A_MINUTE = 120

        /** How far apart two phones' clocks may be. */
        const val CLOCKS_APART_MS = 600_000L

        /**
         * For the doors' lines: a door can wait for an hour without a word, and a phone network or a relay drops a line that
         * long silent without saying so. The ping keeps it, and shows when it is gone.
         */
        val client: OkHttpClient by lazy { OkHttpClient.Builder().pingInterval(50, TimeUnit.SECONDS).build() }
    }
}

/**
 * The asked phone's end: hears who asks at [door], rings back, and says the person's answer (DoorDesk). [showing] is called
 * with the request the person is to be asked about, or null for none, as it changes, and every couple of seconds while
 * somebody waits: InterTune may have left the screen meanwhile. Main thread.
 */
internal class DoorLine(
    secret: ByteArray,
    door: Door,
    relays: List<String>,
    client: WebSocket.Factory,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val showing: (DoorDesk.Request?) -> Unit,
) {
    private val desk = DoorDesk()
    private var looking: Job? = null
    private val pool = DoorPool(secret, door, relays, client, scope, clock) { event, word, live -> heard(event, word, live) }

    /** How many relays carry the line: with none, nobody who asks is heard. */
    val connected: StateFlow<Int> get() = pool.connected

    fun start() = pool.start()

    private fun heard(event: NostrEvent, word: DoorWord, live: Boolean) {
        when (word) {
            is DoorWord.Ask -> {
                // What a relay kept, or hands on again later, is no one waiting now.
                if (!live || abs(System.currentTimeMillis() / 1000 - event.createdAt) * 1000 > DoorPool.CLOCKS_APART_MS) return
                val back = desk.heard(event.pubkey, word, clock())
                if (back == null) Log.i(TAG, "Too many requests to listen: one passed over")
                else Door.of(event.pubkey)?.let { pool.say(it, back) }
            }
            DoorWord.Gone -> desk.gone(event.pubkey)
            else -> return
        }
        look()
    }

    /** The person's answer to [request]. False when it was over already. */
    fun answer(request: DoorDesk.Request, word: DoorWord): Boolean {
        if (!desk.answer(request, word, clock())) return false
        Door.of(request.from)?.let { pool.say(it, word, times = 2) }
        look()
        return true
    }

    private fun look() {
        showing(desk.showing)
        if (desk.showing != null && looking?.isActive != true) looking = scope.launch {
            while (desk.showing != null) {
                delay(LOOK_MS)
                desk.expire(clock())
                showing(desk.showing)
            }
        }
    }

    /** The door closes: whoever still waits is told Not now, then the line ends. */
    fun stop() {
        looking?.cancel()
        val waiting = desk.clear()
        showing(null)
        if (waiting.isEmpty()) pool.stop() else scope.launch {
            waiting.forEach { request -> Door.of(request.from)?.let { pool.say(it, DoorWord.NotNow).join() } }
            pool.stop()
        }
    }

    private companion object {
        const val TAG = "Together"
        const val LOOK_MS = 2_000L
    }
}

/**
 * The asking phone's end: asks at [door] as [name] until it rings there, then waits for the answer, with a key made for
 * this one time. Only the door's own word counts. It asks again now and then while it waits, so that an answer which never
 * came through, or came while the phone had put the app to sleep, is said again (DoorDesk). Main thread.
 */
internal class DoorAsk(
    private val door: Door,
    name: String,
    via: String?,
    private val relays: List<String>,
    private val client: WebSocket.Factory,
    scope: CoroutineScope,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    sealed interface State {
        data object Asking : State

        /** The person is being asked. */
        data object Rings : State
        class LetIn(val room: RoomCode) : State
        data object NotNow : State

        /** The person didn't answer. */
        data object NoAnswer : State

        /** Nobody at the door: the music stopped, the phone is off, or the link is an old one. */
        data object Nobody : State

        /** This phone reached no relay at all. */
        data object NoLine : State
    }

    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val ask = DoorWord.Ask(name, via)
    private val _state = MutableStateFlow<State>(State.Asking)
    val state: StateFlow<State> = _state
    private var pool: DoorPool? = null

    fun start() {
        scope.launch {
            val secret = Secp256k1.newSecretKey()
            val me = withContext(Dispatchers.Default) { Door.of(secret) }
            val pool = DoorPool(secret, me, relays, client, scope, clock) { event, word, _ -> if (event.pubkey == door.key) heard(word) }
            this@DoorAsk.pool = pool
            pool.start()
            val from = clock()
            var reached = false
            while (_state.value == State.Asking) {
                if (clock() - from >= NOBODY_MS) _state.value = if (reached) State.Nobody else State.NoLine
                else if (pool.connected.value > 0) {
                    reached = true
                    pool.say(door, ask)
                    stays(State.Asking, ASK_AGAIN_MS)
                } else stays(State.Asking, LOOK_MS)
            }
            val rang = clock()
            while (_state.value == State.Rings) {
                stays(State.Rings, STILL_HERE_MS)
                val waited = clock() - rang
                if (_state.value != State.Rings) break
                if (waited >= DoorDesk.PATIENCE_MS) _state.value = State.NoAnswer
                // Not once the request is about to be over there: it would ring a second time.
                else if (waited < DoorDesk.PATIENCE_MS - STILL_HERE_MS) pool.say(door, ask)
            }
            pool.stop()
        }
    }

    /** Waits while the state is [state], [ms] at most. */
    private suspend fun stays(state: State, ms: Long) {
        withTimeoutOrNull(ms) { _state.first { it != state } }
    }

    private fun heard(word: DoorWord) {
        if (_state.value != State.Asking && _state.value != State.Rings) return
        when (word) {
            DoorWord.Rings -> _state.value = State.Rings
            is DoorWord.LetIn -> _state.value = State.LetIn(word.room)
            DoorWord.NotNow -> _state.value = State.NotNow
            else -> Unit
        }
    }

    /** Done with, answered or not: one still waiting is taken back, so the person isn't asked for nobody. */
    fun end() {
        val waiting = _state.value == State.Asking || _state.value == State.Rings
        val line = pool
        if (!waiting || line == null) {
            line?.stop()
            scope.cancel()
        } else scope.launch {
            line.say(door, DoorWord.Gone).join()
            line.stop()
            scope.cancel()
        }
    }

    companion object {
        const val ASK_AGAIN_MS = 4_000L
        const val STILL_HERE_MS = 10_000L
        const val NOBODY_MS = 20_000L
        private const val LOOK_MS = 250L
    }
}

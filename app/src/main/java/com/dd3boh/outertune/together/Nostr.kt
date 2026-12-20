/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** One Nostr event (NIP-01), as relays pass them around. */
data class NostrEvent(
    val id: String,
    val pubkey: String,
    val createdAt: Long,
    val kind: Int,
    val tags: List<List<String>>,
    val content: String,
    val sig: String,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("pubkey", pubkey)
        put("created_at", createdAt)
        put("kind", kind)
        put("tags", buildJsonArray { tags.forEach { t -> add(buildJsonArray { t.forEach { add(JsonPrimitive(it)) } }) } })
        put("content", content)
        put("sig", sig)
    }

    /** Whether the id is the hash of the event and the signature is its author's. */
    fun valid(): Boolean = runCatching {
        val hash = Secp256k1.sha256(serialize(pubkey, createdAt, kind, tags, content).toByteArray())
        hash.toHex() == id && Secp256k1.verify(pubkey.hexToBytes(), hash, sig.hexToBytes())
    }.getOrDefault(false)

    companion object {
        /** Builds and signs an event with the session's [secret] key. */
        fun signed(
            secret: ByteArray,
            kind: Int,
            tags: List<List<String>>,
            content: String,
            createdAt: Long = System.currentTimeMillis() / 1000,
        ): NostrEvent {
            val pubkey = Secp256k1.publicKey(secret).toHex()
            val hash = Secp256k1.sha256(serialize(pubkey, createdAt, kind, tags, content).toByteArray())
            return NostrEvent(hash.toHex(), pubkey, createdAt, kind, tags, content, Secp256k1.sign(secret, hash).toHex())
        }

        /** The exact text an event's id is the hash of: `[0,pubkey,created_at,kind,tags,content]`, NIP-01's escaping. */
        internal fun serialize(pubkey: String, createdAt: Long, kind: Int, tags: List<List<String>>, content: String): String =
            buildString {
                append("[0,\"").append(pubkey).append("\",").append(createdAt).append(',').append(kind).append(",[")
                tags.forEachIndexed { i, t ->
                    if (i > 0) append(',')
                    append('[')
                    t.forEachIndexed { j, v ->
                        if (j > 0) append(',')
                        quote(v)
                    }
                    append(']')
                }
                append("],")
                quote(content)
                append(']')
            }

        private fun StringBuilder.quote(s: String) {
            append('"')
            for (c in s) when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
            append('"')
        }

        /**
         * Whether the relay's message [text] carries an event by [key], read without parsing it: its first `"pubkey"`
         * field names that key. In a room's own words only the event's own field can: everything else in them is hex,
         * base64 or a number, so the words of anyone else never match; a message that does not say is left to be read.
         */
        internal fun byAuthor(text: String, key: String): Boolean {
            var i = text.indexOf("\"pubkey\"")
            if (i < 0) return false
            i += 8
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length || text[i] != ':') return false
            i++
            while (i < text.length && text[i].isWhitespace()) i++
            return i + key.length + 2 <= text.length && text[i] == '"' && text.startsWith(key, i + 1) && text[i + 1 + key.length] == '"'
        }

        /** The event in a relay's `["EVENT", sub, {...}]`, or null. */
        fun parse(o: JsonObject): NostrEvent? = runCatching {
            NostrEvent(
                id = o["id"]!!.jsonPrimitive.content,
                pubkey = o["pubkey"]!!.jsonPrimitive.content,
                createdAt = o["created_at"]!!.jsonPrimitive.longOrNull ?: return null,
                kind = o["kind"]!!.jsonPrimitive.intOrNull ?: return null,
                tags = o["tags"]!!.jsonArray.map { t -> t.jsonArray.map { it.jsonPrimitive.content } },
                content = o["content"]!!.jsonPrimitive.content,
                sig = o["sig"]!!.jsonPrimitive.content,
            )
        }.getOrNull()
    }
}

/**
 * An event as a relay handed it on: [live] when it came after the relay had sent everything it kept for the subscription
 * (its EOSE), false for one of those kept ones. Rooms use an ephemeral kind that relays should pass on and never keep,
 * but some keep it for a while all the same, and hand a new subscriber the room's last words: a guest who joined just
 * after its host closed the room heard the host's last beats as if the room were alive, and waited on a ghost of the
 * host (his two phones, 21 Nov 2026). What a relay kept is from before this phone came: it tells who made the room and
 * whether it was closed, and never that anyone is there now.
 */
class Incoming(val event: NostrEvent, val live: Boolean)

/**
 * Several Nostr relays at once, all carrying one subscription. Every event is sent to every
 * connected relay, or to a few for a room's beat (BeatRelays), and each one arriving is handed on
 * once, so a room keeps working while any one relay does. A dropped connection comes back after a
 * growing pause, from a second again once it had stayed up a while (RelayRetry).
 */
class RelayPool(
    private val urls: List<String>,
    private val filter: JsonObject,
    /** An OkHttpClient, or a test's own. */
    private val client: WebSocket.Factory,
    private val scope: CoroutineScope,
    /** Milliseconds that only go forward: a test's own, or the JVM's. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    /**
     * What each relay may hand on: for a line whose tag is public, a door's (DoorPool), where anyone could keep the phone busy
     * with signatures to check and spend its data. A room's has no such limit.
     */
    private val limit: Limit? = null,
    /** The relay with this address is left alone for a while: it went over [limit]. Called from its own thread. */
    private val onLimit: (relay: String) -> Unit = {},
    /**
     * The key this phone signs as, a room's: its own words, which most relays hand back to whoever sent them, are
     * dropped before they are read at all (no filter can leave them out: NIP-01 has no "not by"). Null keeps them.
     */
    private val own: String? = null,
) {
    /** More than [events] or [bytes] in a minute from one relay, and it is left alone for [awayMs]: by then it has cost its data, read or not. */
    class Limit(val events: Int, val bytes: Int, val awayMs: Long)

    private val sockets = ConcurrentHashMap<String, WebSocket>()
    private val seen = Collections.synchronizedSet(LinkedHashSet<String>())
    private val _events = MutableSharedFlow<Incoming>(extraBufferCapacity = 64)
    val events: SharedFlow<Incoming> = _events

    /**
     * When each open socket asked for the room (its REQ), in [clock]'s milliseconds, until it says it has sent all it
     * kept (EOSE): from then on what it hands on is live. A relay that never says so is taken as live [CAUGHT_UP_MS]
     * after it was asked.
     */
    private val askedAt = ConcurrentHashMap<WebSocket, Long>()

    private val _connected = MutableStateFlow(0)
    /** How many relays are connected right now. */
    val connected: StateFlow<Int> = _connected

    @Volatile private var running = false

    /**
     * The reconnect each dropped relay waits for, one at most. Set from OkHttp's threads and cancelled from the main one:
     * a plain list there could throw on the main thread as a relay failed during a stop, and it kept one job for every
     * reconnect for as long as the room lasted.
     */
    private val retries = ConcurrentHashMap<String, Job>()

    /** By relay, when each author's word last came through it live, by [clock]: what BeatRelays picks by. From OkHttp's threads. */
    private val heardThrough = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    /** The relays that handed this phone its own words back: they pass words on. */
    private val echoes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The relays the last beat went to, to say only when they change. */
    @Volatile private var fewLast: List<String> = emptyList()

    fun start() {
        running = true
        urls.forEach { connect(it, 0) }
    }

    fun stop() {
        running = false
        retries.values.forEach { it.cancel() }
        retries.clear()
        sockets.values.forEach { it.close(1000, null) }
        sockets.clear()
        askedAt.clear()
        heardThrough.clear()
        _connected.value = 0
    }

    /**
     * Sends [event] to every connected relay, or to [most] of them, those that carry the room best (BeatRelays); how many
     * it went to.
     */
    fun publish(event: NostrEvent, most: Int? = null): Int {
        val text = buildJsonArray { add(JsonPrimitive("EVENT")); add(event.toJson()) }.toString()
        remember(event.id)
        val to = if (most == null) sockets.values.toList() else few(most)
        return to.count { it.send(text) }
    }

    /** The sockets of the [most] connected relays that carry the room best: see BeatRelays. */
    private fun few(most: Int): List<WebSocket> {
        // containsKey, not `in`: on a ConcurrentHashMap that is its old contains(), which looks among the values.
        val picked = BeatRelays.pick(urls.filter { sockets.containsKey(it) }, heardThrough, echoes, clock(), most)
        if (picked != fewLast) {
            fewLast = picked
            Log.i(TAG, "The beat goes to ${picked.joinToString()}")
        }
        return picked.mapNotNull { sockets[it] }
    }

    /** [url] handed this phone its own word back. */
    private fun echoed(url: String) {
        if (echoes.add(url)) Log.i(TAG, "$url hands this phone its own words back: dropped unread")
    }

    /** A live word of [author]'s came through [url]. Strangers can write under any tag: only the last while's are kept. */
    private fun heard(url: String, author: String) {
        val through = heardThrough.computeIfAbsent(url) { ConcurrentHashMap() }
        val now = clock()
        through[author] = now
        if (through.size > HEARD_KEPT) {
            through.values.removeIf { now - it > BeatRelays.CARRIES_MS }
            if (through.size > HEARD_KEPT) {
                through.clear()
                through[author] = now
            }
        }
    }

    private fun remember(id: String): Boolean = synchronized(seen) {
        if (!seen.add(id)) return false
        if (seen.size > SEEN_KEPT) seen.iterator().run { next(); remove() }
        true
    }

    private fun connect(url: String, attempt: Int) {
        if (!running) return
        val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            /** When this connection opened, by [clock]; null while it has not: see [RelayRetry.attemptAfter]. */
            @Volatile var openedAt: Long? = null

            /** Left alone for going over [limit]: its end is no failure to try again after. */
            @Volatile var leftAlone = false
            private var minute = Long.MIN_VALUE
            private var events = 0
            private var bytes = 0L

            /** Whether [text] is more than this relay may hand on in this minute. From its own thread alone. */
            private fun over(text: String): Boolean {
                val limit = limit ?: return false
                val now = clock() / 60_000
                if (now != minute) {
                    minute = now
                    events = 0
                    bytes = 0
                }
                bytes += text.length
                return ++events > limit.events || bytes > limit.bytes
            }

            override fun onOpen(webSocket: WebSocket, response: Response) {
                openedAt = clock()
                sockets[url] = webSocket
                // Opened after the room stopped (still connecting as it did, so the stop never saw it): closed now. Kept,
                // it went on receiving the room and showing the relay this phone, with nothing left to end it. Looked
                // at after it is in [sockets], so that a stop at this very moment closes it either here or there.
                if (!running) {
                    sockets.remove(url, webSocket)
                    webSocket.close(1000, null)
                    return
                }
                _connected.value = sockets.size
                askedAt[webSocket] = clock()
                webSocket.send(buildJsonArray { add(JsonPrimitive("REQ")); add(JsonPrimitive(SUB)); add(filter) }.toString())
                Log.i(TAG, "Connected to $url")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (leftAlone) return
                if (over(text)) {
                    leftAlone = true
                    Log.i(TAG, "$url hands on too much: left alone for a while")
                    webSocket.cancel()
                    lost(url, webSocket, 0, waitMs = limit!!.awayMs)
                    onLimit(url)
                    return
                }
                // This phone's own word, handed back: most relays send each word to everyone listening, its sender too, and
                // a room's beat came back that way at half the download of the one in control (RESULT.md, 15 Dec 2026).
                // Dropped here, before it is read at all; it shows only that the relay passes words on (BeatRelays).
                if (own != null && NostrEvent.byAuthor(text, own)) {
                    echoed(url)
                    return
                }
                val message = runCatching { Json.parseToJsonElement(text) as JsonArray }.getOrNull() ?: return
                if (message.size >= 3 && message[0].jsonPrimitive.content == "EVENT") {
                    val event = (message[2] as? JsonObject)?.let(NostrEvent::parse) ?: return
                    // A relay that writes its words its own way, the drop above passed over.
                    if (event.pubkey == own) {
                        echoed(url)
                        return
                    }
                    val live = caughtUp(webSocket)
                    // Every relay passes each event on: a copy of one already taken is not checked again. Which relays
                    // bring whose words is what the beat goes by (BeatRelays).
                    if (event.id in seen) {
                        if (live) heard(url, event.pubkey)
                        return
                    }
                    // Only what its author signed, as itself: a relay could resend any member's sealed word under a new
                    // id or another key, and a suggestion was queued again, a proposal asked again, someone gone kept on
                    // the list (review of 0.13, 18 Nov 2026). Before it is remembered, so a forged copy cannot shut
                    // out the real one.
                    if (!event.valid()) return
                    if (remember(event.id)) {
                        if (live) heard(url, event.pubkey)
                        _events.tryEmit(Incoming(event, live = live))
                    }
                } else if (message.size >= 2 && message[0].jsonPrimitive.content == "EOSE") {
                    // All it kept is sent: what comes next from this relay is live.
                    askedAt.remove(webSocket)
                } else if (message.isNotEmpty() && message[0].jsonPrimitive.content == "NOTICE") {
                    Log.i(TAG, "$url says: ${message.getOrNull(1)?.jsonPrimitive?.content}")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!leftAlone) lost(url, webSocket, RelayRetry.attemptAfter(attempt, openedAt, clock()))
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (leftAlone) return
                Log.i(TAG, "$url failed: ${t.message}")
                lost(url, webSocket, RelayRetry.attemptAfter(attempt, openedAt, clock()))
            }
        })
        if (!running) socket.cancel()
    }

    /** Whether what [socket] hands on now is live: it said EOSE, or was asked long enough ago ([CAUGHT_UP_MS]). */
    private fun caughtUp(socket: WebSocket): Boolean {
        val asked = askedAt[socket] ?: return true
        if (clock() - asked < CAUGHT_UP_MS) return false
        askedAt.remove(socket)
        return true
    }

    private fun lost(url: String, socket: WebSocket, attempt: Int, waitMs: Long = RelayRetry.waitMs(attempt)) {
        askedAt.remove(socket)
        if (sockets[url] === socket) sockets.remove(url)
        _connected.value = sockets.size
        if (!running) return
        retries.put(url, scope.launch {
            delay(waitMs)
            connect(url, attempt + 1)
        })?.cancel()
    }

    companion object {
        private const val TAG = "RelayPool"
        private const val SUB = "room"
        private const val SEEN_KEPT = 2_000

        /** The authors kept a relay, for the beat's choice: a room holds a few, anyone else writing under its tag goes. */
        private const val HEARD_KEPT = 64

        /** A relay that has not said EOSE this long after it was asked is taken to have sent all it kept. */
        const val CAUGHT_UP_MS = 5_000L
    }
}

/**
 * How long a dropped relay waits before it is asked again. Each try that fails waits twice as long as the one before, a
 * second at first and half a minute at most. A connection that had stayed up a while starts again from a second: the
 * count only ever grew, so after one long outage in a room (a tunnel, Wi-Fi to mobile data) every later drop left it deaf
 * for up to half a minute, longer than a guest waits for the one in control (scan of 0.13, 26 Nov 2026).
 */
internal object RelayRetry {
    /** Up this long, a connection was a working one. */
    const val STEADY_MS = 30_000L

    /** The try a connection lost at [now] counts as: its own [attempt], or the first again when it opened [STEADY_MS] before. */
    fun attemptAfter(attempt: Int, openedAt: Long?, now: Long): Int =
        if (openedAt != null && now - openedAt >= STEADY_MS) 0 else attempt

    /** The wait after the try [attempt] was lost: 1 s, 2 s, 4 s and on, 30 s at most. */
    fun waitMs(attempt: Int): Long = minOf(30_000L, 1_000L shl minOf(attempt, 5))
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.playback.MusicService
import dev.skye.intertune.wearlink.ByeReason
import dev.skye.intertune.wearlink.Codec
import dev.skye.intertune.wearlink.FailReason
import dev.skye.intertune.wearlink.Failed
import dev.skye.intertune.wearlink.Hello
import dev.skye.intertune.wearlink.KeyBook
import dev.skye.intertune.wearlink.Link
import dev.skye.intertune.wearlink.LinkPump
import dev.skye.intertune.wearlink.Message
import dev.skye.intertune.wearlink.Protocol
import dev.skye.intertune.wearlink.Role
import dev.skye.intertune.wearlink.StreamTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/**
 * One watch on the line: the socket, the link over it, the requests it makes and the pushes of
 * what plays. The link is read on a thread of its own and written on another, in order; what it
 * says is handled on the main thread, where the hub and the player are.
 *
 * A connection has [READY_MS] to open a session, or the pairing's own time while the two screens
 * show their digits, and is closed otherwise, so a socket that says nothing is never kept.
 */
internal class WatchConnection(
    private val context: Context,
    private val socket: BluetoothSocket,
    keys: KeyBook,
    private val covers: WatchCovers,
    private val hub: Hub,
) {
    /** What the connection asks of the hub, and tells it. Called on the main thread. */
    interface Hub {
        fun onDigits(connection: WatchConnection, digits: String, watch: Hello)
        fun onPaired(connection: WatchConnection, event: Link.Event.Paired)
        fun onOpen(connection: WatchConnection)
        fun onClosed(connection: WatchConnection, why: Link.Why)

        /** The music service, binding it first if need be; null when it cannot be had. */
        suspend fun service(): MusicService?
    }

    /** The watch's Bluetooth address, which needs no permission to read. */
    val address: String = runCatching { socket.remoteDevice.address }.getOrDefault("")

    /** The watch's Hello and its key id, once the session is open. */
    var watch: Hello? = null
        private set
    var keyId: ByteArray? = null
        private set

    val isOpen: Boolean get() = watch != null && !finished

    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "WatchLink-write").apply { isDaemon = true } }
    private val link = Link(Protocol.hello(Role.PHONE, BuildConfig.VERSION_NAME, Build.MODEL.orEmpty()), keys)
    private val pump = LinkPump(link, StreamTransport(socket.inputStream, socket.outputStream) { runCatching { socket.close() } }) { event ->
        main.post { handle(event) }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val bridge = CompletableDeferred<WatchBridge?>()
    private val waiting = AtomicInteger(0)
    private var nowPlaying: WatchNowPlaying? = null
    private var finished = false

    private val tooSlow = Runnable {
        Log.i(TAG, "A watch did not open a session in time, closed")
        close(ByeReason.CLOSING)
    }

    fun start() {
        Thread({ pump.run() }, "WatchLink-read").apply { isDaemon = true }.start()
        main.postDelayed(tooSlow, READY_MS)
    }

    /** The person's answer to the six digits, from the pairing dialog. */
    fun confirmPairing(accepted: Boolean) = write { pump.confirmPairing(accepted) }

    fun send(message: Message) = write { pump.send(message) }

    /** Says goodbye and closes; the socket goes in any case after a moment, even when a write hangs. */
    fun close(reason: ByeReason = ByeReason.CLOSING) {
        write { pump.close(reason) }
        main.postDelayed({ runCatching { socket.close() } }, CLOSE_MS)
    }

    private fun write(block: () -> Unit) {
        try {
            writer.execute(block)
        } catch (e: RejectedExecutionException) {
            // Closed already: nothing more goes out.
        }
    }

    private fun handle(event: Link.Event) {
        if (finished) return
        when (event) {
            is Link.Event.PairDigits -> {
                // Comparing digits takes a person: the pairing's own limit applies, kept by the hub.
                main.removeCallbacks(tooSlow)
                hub.onDigits(this, event.digits, event.peer)
            }
            is Link.Event.Paired -> {
                main.postDelayed(tooSlow, READY_MS)
                hub.onPaired(this, event)
            }
            is Link.Event.Open -> {
                main.removeCallbacks(tooSlow)
                watch = event.peer
                keyId = link.peerKeyId
                Log.i(TAG, "A session is open with ${event.peer.device}, watch app ${event.peer.appVersion}")
                hub.onOpen(this)
                begin()
            }
            is Link.Event.Received -> request(event.message)
            is Link.Event.Closed -> finish(event.why)
        }
    }

    /** Once open: the service, then the answers and the pushes of what plays. */
    private fun begin() = scope.launch {
        val service = hub.service()
        if (service == null) {
            Log.w(TAG, "The music service could not be had for a watch")
            bridge.complete(null)
            close(ByeReason.CLOSING)
            return@launch
        }
        bridge.complete(WatchBridge(context, service, covers))
        nowPlaying = WatchNowPlaying(context, service, scope, ::send).also { it.start() }
    }

    private fun request(message: Message) {
        val id = message.requestId
        if (id == 0 || !Codec.isRequest(Codec.typeOf(message))) return
        // A watch that asks faster than the phone answers is told so, rather than queued without end.
        if (waiting.incrementAndGet() > MOST_WAITING) {
            waiting.decrementAndGet()
            send(Failed(id, FailReason.BUSY))
            return
        }
        scope.launch {
            try {
                val bridge = withTimeoutOrNull(SERVICE_MS) { bridge.await() }
                send(bridge?.answer(message) ?: Failed(id, FailReason.BUSY))
            } finally {
                waiting.decrementAndGet()
            }
        }
    }

    private fun finish(why: Link.Why) {
        if (finished) return
        finished = true
        main.removeCallbacks(tooSlow)
        Log.i(TAG, "A watch's link closed: $why")
        nowPlaying?.stop()
        nowPlaying = null
        bridge.complete(null)
        scope.cancel()
        writer.shutdown()
        runCatching { socket.close() }
        hub.onClosed(this, why)
    }

    private companion object {
        const val TAG = "WatchLink"

        /** How long a connection has to open its session. */
        const val READY_MS = 10_000L

        /** How long a goodbye is given before the socket is closed regardless. */
        const val CLOSE_MS = 2_000L

        /** How long a request waits for the music service to be had. */
        const val SERVICE_MS = 8_000L

        /** Requests answered at once at most; more get Failed(BUSY). */
        const val MOST_WAITING = 16
    }
}

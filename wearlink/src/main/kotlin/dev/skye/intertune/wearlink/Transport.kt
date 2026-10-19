/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A stream of bytes both ways: a Bluetooth socket now, a TCP socket later, piped streams in the
 * tests. The link lays its frames on it and asks nothing else of it.
 */
interface Transport : Closeable {
    /** Reads what has arrived into [buffer], waiting until something has: the count, or -1 at the end. */
    fun read(buffer: ByteArray): Int

    fun write(bytes: ByteArray)
}

/** A [Transport] over a socket's two streams. [onClose] closes the socket itself, which ends a read under way. */
class StreamTransport(
    private val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit = {},
) : Transport {
    private val closed = AtomicBoolean(false)

    override fun read(buffer: ByteArray): Int = input.read(buffer)

    override fun write(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        output.write(bytes)
        output.flush()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            onClose()
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
        }
    }
}

/**
 * Runs a [Link] over a [Transport]: [run] reads until the link closes, on a thread the caller
 * provides, so this module still starts no thread of its own; [send], [confirmPairing] and [close]
 * may be called from any thread. Every call into the link and every write happens under one lock,
 * so frames go out in the order they were sealed.
 *
 * [onEvent] is called on the reading thread, or on the thread that confirmed or closed, never
 * under the lock, and the link's end is told exactly once: as the [Link.Event.Closed] the link
 * gave, or [Link.Why.ClosedHere] for a [close] from this side.
 */
class LinkPump(
    private val link: Link,
    private val transport: Transport,
    private val onEvent: (Link.Event) -> Unit,
) {
    private val lock = Any()
    private val closedTold = AtomicBoolean(false)

    /** Whether the link has opened and not closed. */
    val isOpen: Boolean get() = link.isOpen

    /** Reads until the link closes or the stream ends, then closes the transport. */
    fun run() {
        try {
            synchronized(lock) { writeLocked(link.start()) }
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = try {
                    transport.read(buffer)
                } catch (e: IOException) {
                    -1
                }
                if (count == 0) continue
                val out = synchronized(lock) {
                    val output = if (count < 0) link.end() else link.receive(buffer, 0, count)
                    writeLocked(output.reply)
                    output
                }
                tell(out.events)
                if (count < 0 || link.isClosed) break
            }
        } finally {
            closeTransport()
            // A link that a failed write ended has nothing left to read: the stream is closed.
            if (!closedTold.get()) tell(synchronized(lock) { link.end() }.events)
        }
    }

    /** Sends [message] on an open link; false when the link is not open, or the write failed. */
    fun send(message: Message): Boolean = synchronized(lock) {
        if (!link.isOpen) return false
        writeLocked(link.send(message))
    }

    /** The person's answer to the six digits; see [Link.confirmPairing]. */
    fun confirmPairing(accepted: Boolean) {
        val out = synchronized(lock) {
            link.confirmPairing(accepted).also { writeLocked(it.reply) }
        }
        tell(out.events)
        // A no ends the link; the goodbye is written, so the stream can go.
        if (link.isClosed) closeTransport()
    }

    /** Says goodbye and closes the stream, which ends [run]. */
    fun close(reason: ByeReason = ByeReason.CLOSING) {
        val said = synchronized(lock) {
            val bye = link.close(reason)
            writeLocked(bye)
            bye.isNotEmpty()
        }
        closeTransport()
        if (said) tell(listOf(Link.Event.Closed(Link.Why.ClosedHere(reason))))
    }

    /** Writes [bytes], holding the lock; a failed write closes the stream, which the reader sees as its end. */
    private fun writeLocked(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        return try {
            transport.write(bytes)
            true
        } catch (e: IOException) {
            closeTransport()
            false
        }
    }

    private fun closeTransport() {
        runCatching { transport.close() }
    }

    private fun tell(events: List<Link.Event>) {
        for (event in events) {
            if (event is Link.Event.Closed && !closedTold.compareAndSet(false, true)) continue
            onEvent(event)
        }
    }

    private companion object {
        /** A read takes what has arrived, up to this: a cover of 20 KB in one or two. */
        const val BUFFER_BYTES = 16 * 1024
    }
}

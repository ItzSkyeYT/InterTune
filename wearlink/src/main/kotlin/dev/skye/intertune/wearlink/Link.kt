/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.io.ByteArrayOutputStream

/**
 * One end of the link between the phone and the watch, without a socket or a thread of its own.
 * The caller writes to the stream what [start], [send] and [close] return, and hands [receive]
 * whatever the stream delivers. The rules of the conversation live here (Hello first, the version
 * step, an answer to what cannot be read, a goodbye on bad bytes), so they are the same on both
 * sides and run in tests on the PC.
 */
class Link(private val ours: Hello) {
    sealed interface Event {
        /** The other side said Hello, and the two speak [version]. */
        data class Open(val version: Int, val peer: Hello) : Event

        data class Received(val message: Message) : Event

        /** The link is over: nothing more is read, and nothing more should be sent. */
        data class Closed(val why: Why) : Event
    }

    sealed interface Why {
        /** The other side said goodbye. */
        data class PeerLeft(val reason: ByeReason) : Why

        /** The two share no version, and [update] is the side to update. */
        data class UpdateNeeded(val update: Role) : Why

        /** Bytes that are not this protocol, or this protocol out of order. */
        data class Broken(val detail: String) : Why

        /** The stream ended without a goodbye: out of range, or the other app was stopped. */
        data object Ended : Why
    }

    /** What one call produced: events for the app, and bytes for the other side (often none). */
    class Output(val events: List<Event>, val reply: ByteArray)

    private enum class State { WAITING, OPEN, CLOSED }

    private val reader = FrameReader()
    private var state = State.WAITING
    private var peer: Hello? = null

    /** The version both speak, once the link is open; 0 before. */
    var version = 0
        private set

    val isOpen: Boolean get() = state == State.OPEN

    /** This side's Hello, the first bytes it writes. */
    fun start(): ByteArray = encode(ours)

    /** Takes the bytes that arrived from the other side. */
    fun receive(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Output {
        if (state == State.CLOSED) return Output(emptyList(), EMPTY)
        val events = ArrayList<Event>()
        val reply = ByteArrayOutputStream()
        val frames = try {
            reader.read(bytes, offset, length)
        } catch (e: LinkException) {
            return broken(e.message ?: e.reason.name, events, reply)
        }
        for (frame in frames) {
            val message = try {
                Codec.decode(frame)
            } catch (e: LinkException) {
                return broken(e.message ?: e.reason.name, events, reply)
            }
            if (state == State.WAITING) {
                if (message !is Hello) return broken("type ${Codec.typeOf(message)} before Hello", events, reply)
                hello(message, events, reply)
            } else {
                when (message) {
                    is Hello -> return broken("a second Hello", events, reply)
                    is Bye -> {
                        state = State.CLOSED
                        events += Event.Closed(Why.PeerLeft(message.reason))
                    }
                    else -> dispatch(message, events, reply)
                }
            }
            if (state == State.CLOSED) break
        }
        return Output(events, reply.toByteArray())
    }

    /** Called when the stream has ended. */
    fun end(): Output {
        if (state == State.CLOSED) return Output(emptyList(), EMPTY)
        state = State.CLOSED
        val why = try {
            reader.end()
            Why.Ended
        } catch (e: LinkException) {
            Why.Broken(e.message ?: e.reason.name)
        }
        return Output(listOf(Event.Closed(why)), EMPTY)
    }

    /** The bytes for [message], which this side must be allowed to send, on an open link. */
    fun send(message: Message): ByteArray {
        check(state == State.OPEN) { "the link is not open" }
        val sender = Codec.senderOf(Codec.typeOf(message))
        require(message !is Hello && (sender == null || sender == ours.role)) {
            "a ${ours.role} does not send ${message::class.simpleName}"
        }
        return encode(message)
    }

    /** Says goodbye: the bytes to write before closing the stream, none when already closed. */
    fun close(reason: ByeReason = ByeReason.CLOSING): ByteArray {
        if (state == State.CLOSED) return EMPTY
        state = State.CLOSED
        return encode(Bye(reason))
    }

    private fun hello(theirs: Hello, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        if (theirs.role == Role.UNKNOWN || theirs.role == ours.role || theirs.lowest < 1 || theirs.lowest > theirs.highest) {
            broken("a Hello from ${theirs.role} speaking ${theirs.lowest} to ${theirs.highest}", events, reply)
            return
        }
        when (val agreement = agree(ours, theirs)) {
            is Agreement.Speak -> {
                state = State.OPEN
                version = agreement.version
                peer = theirs
                events += Event.Open(agreement.version, theirs)
            }
            is Agreement.NoCommonVersion -> {
                state = State.CLOSED
                reply.write(encode(Bye(ByeReason.NO_COMMON_VERSION)))
                events += Event.Closed(Why.UpdateNeeded(agreement.update))
            }
        }
    }

    /**
     * Passes on what this side can read. A request it cannot read (an unknown type, or one the
     * other side should not send) is answered with Unsupported, so the other side is not left
     * waiting; anything else it cannot read is dropped, since answering an answer could go on forever.
     */
    private fun dispatch(message: Message, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        val type = Codec.typeOf(message)
        val sender = Codec.senderOf(type)
        val readable = message !is UnknownMessage && (sender == null || sender == peer?.role)
        when {
            readable -> events += Event.Received(message)
            message.requestId != 0 && (message is UnknownMessage || Codec.isRequest(type)) ->
                reply.write(encode(Unsupported(message.requestId, type)))
        }
    }

    private fun broken(detail: String, events: MutableList<Event>, reply: ByteArrayOutputStream): Output {
        state = State.CLOSED
        // Said in case the other side can still read it, so it can tell a fault from going out of range.
        reply.write(encode(Bye(ByeReason.PROTOCOL_ERROR)))
        events += Event.Closed(Why.Broken(detail))
        return Output(events, reply.toByteArray())
    }

    private fun encode(message: Message): ByteArray = Frames.encode(Codec.encode(message))

    private companion object {
        val EMPTY = ByteArray(0)
    }
}

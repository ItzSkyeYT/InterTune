/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.KeyPair
import java.security.PublicKey
import java.security.SecureRandom

/**
 * One end of the link between the phone and the watch, without a socket or a thread of its own.
 * The caller writes to the stream what [start], [send], [confirmPairing] and [close] return, and
 * hands [receive] whatever the stream delivers. The rules of the conversation live here, so they
 * are the same on both sides and run in tests on the PC:
 *
 * 1. Both say Hello, and speak the newest version both know.
 * 2. A watch with keys sends [Open]; the phone answers with its own when it knows the watch, and
 *    from then on every frame either way is sealed with the session's keys. The phone does
 *    nothing for whoever connected until the watch's first sealed frame, [Ready], has opened.
 * 3. A watch that is pairing sends [PairStart] instead; the two swap keys, both screens show six
 *    digits, and once both people have said they match, the link carries straight on as in 2.
 *
 * Anything out of that order, a frame that does not open, or an unsealed frame on a sealed link
 * closes the link: after one, the stream cannot be trusted to be in step.
 */
class Link(
    private val ours: Hello,
    private val keys: KeyBook,
    private val random: SecureRandom = SecureRandom(),
) {
    sealed interface Event {
        /** The session is open: the two speak [version], and [peer] is the other side's Hello. */
        data class Open(val version: Int, val peer: Hello) : Event

        /** A pairing has reached its six [digits], which the person compares with the other screen's. */
        data class PairDigits(val digits: String, val peer: Hello) : Event

        /**
         * Both people said the digits match: the keys to keep. The link goes on to open a session
         * with them by itself, so [Open] follows on the same connection.
         */
        class Paired(val pairing: KeyPairing, val peer: Hello) : Event {
            val peerKey: ByteArray get() = pairing.peer.encoded
            override fun toString(): String = "Paired(${peer.device})"
        }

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

        /** One side does not know the other's key, or the phone was asked to pair while it was not pairing. */
        data object NotPaired : Why

        /** Someone said the digits did not match, or cancelled: nothing of the pairing is kept. */
        data object PairingRefused : Why

        /** This side said goodbye itself. Given by [LinkPump], never by the link. */
        data class ClosedHere(val reason: ByeReason) : Why
    }

    /** What one call produced: events for the app, and bytes for the other side (often none). */
    class Output(val events: List<Event>, val reply: ByteArray)

    private enum class State {
        /** Before the other side's Hello. */
        HELLO,

        /** The watch has sent Open and waits for the phone's; the phone waits for Open or PairStart. */
        OPENING,

        /** The phone has answered Open and waits for the watch's first sealed frame. */
        READY,

        /** The watch has sent PairStart and waits for the phone's key. */
        PAIR_KEY,

        /** The phone has sent its key and waits for the watch's. */
        PAIR_REVEAL,

        /** The digits are out; both people's answers are awaited. */
        PAIR_CONFIRM,
        OPEN,
        CLOSED,
    }

    private val reader = FrameReader()

    // Read by isOpen from any thread; everything else here runs under the caller's one lock.
    @Volatile private var state = State.HELLO
    private var peer: Hello? = null

    private var sealer: Sealer? = null
    private var opener: Opener? = null

    /** Whether a sealed frame has come from the other side yet: before one, a plain goodbye is still heard. */
    private var peerSealed = false

    // The session being opened.
    private var session: KeyPairing? = null
    private var ownNonce = EMPTY

    // A pairing under way.
    private var pairOwn: KeyPair? = null
    private var pairOwnNonce = EMPTY
    private var pairPeerKey: PublicKey? = null
    private var pairPeerKeyBytes = EMPTY
    private var pairPeerNonce = EMPTY
    private var commitment = EMPTY
    private var saidYes = false
    private var heardYes = false

    /** The pairing just made on this connection, which the phone takes the watch's Open by. */
    private var justPaired: KeyPairing? = null

    /** The version both speak, once the other side's Hello is in; 0 before. */
    var version = 0
        private set

    /** The id the other side goes by in this session, once it is open: which watch, or which phone. */
    @Volatile
    var peerKeyId: ByteArray? = null
        private set

    val isOpen: Boolean get() = state == State.OPEN
    val isClosed: Boolean get() = state == State.CLOSED

    /** Whether the six digits are out and this side's answer is awaited. */
    val awaitsConfirmation: Boolean get() = state == State.PAIR_CONFIRM && !saidYes

    /** This side's Hello, the first bytes it writes. */
    fun start(): ByteArray = encode(ours)

    /** Takes the bytes that arrived from the other side. */
    fun receive(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Output {
        if (state == State.CLOSED) return Output(emptyList(), EMPTY)
        val events = ArrayList<Event>()
        val reply = ByteArrayOutputStream()
        val frames = try {
            reader.readRaw(bytes, offset, length)
        } catch (e: LinkException) {
            return broken(e.message ?: e.reason.name, events, reply)
        }
        for (raw in frames) {
            val message = try {
                read(raw)
            } catch (e: LinkException) {
                return broken(e.message ?: e.reason.name, events, reply)
            } catch (e: GeneralSecurityException) {
                return broken("a sealed frame that does not open", events, reply)
            }
            if (raw.kind != Frames.KIND_SEALED && opener != null && (peerSealed || message !is Bye)) {
                return broken("an unsealed ${Codec.typeOf(message)} on a sealed link", events, reply)
            }
            handle(message, events, reply)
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
        val type = Codec.typeOf(message)
        val sender = Codec.senderOf(type)
        require(!Codec.isLinkMessage(type) && message !is Bye && (sender == null || sender == ours.role)) {
            "a ${ours.role} does not send ${message::class.simpleName}"
        }
        return encode(message)
    }

    /**
     * The person's answer once the six digits are shown. A yes waits for the other side's, and
     * when both are in, [Event.Paired] comes out and the session opens on the same connection. A
     * no ends the link here and there, and nothing is kept.
     */
    fun confirmPairing(accepted: Boolean): Output {
        if (state != State.PAIR_CONFIRM || saidYes) return Output(emptyList(), EMPTY)
        val events = ArrayList<Event>()
        val reply = ByteArrayOutputStream()
        reply.write(encode(PairConfirm(accepted)))
        if (!accepted) {
            reply.write(encode(Bye(ByeReason.PAIRING_REFUSED)))
            state = State.CLOSED
            forgetPairing()
            events += Event.Closed(Why.PairingRefused)
        } else {
            saidYes = true
            if (heardYes) paired(events, reply)
        }
        return Output(events, reply.toByteArray())
    }

    /** Says goodbye: the bytes to write before closing the stream, none when already closed. */
    fun close(reason: ByeReason = ByeReason.CLOSING): ByteArray {
        if (state == State.CLOSED) return EMPTY
        state = State.CLOSED
        forgetPairing()
        return encode(Bye(reason))
    }

    /** The message in [raw], opened first when sealed. */
    private fun read(raw: RawFrame): Message {
        if (raw.kind != Frames.KIND_SEALED) return Codec.decode(Frames.decode(raw.kind, raw.body))
        val opener = opener ?: throw LinkException(LinkException.Reason.FRAME_KIND, "a sealed frame before the session's keys")
        val inner = opener.open(raw)
        peerSealed = true
        if (inner.isEmpty()) throw LinkException(LinkException.Reason.FRAME_TOO_SHORT, "an empty sealed frame")
        val kind = inner[0].toInt()
        if (kind == Frames.KIND_SEALED) throw LinkException(LinkException.Reason.FRAME_KIND, "a sealed frame inside a sealed frame")
        return Codec.decode(Frames.decode(kind, inner, 1, inner.size))
    }

    private fun handle(message: Message, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        if (message is Bye) {
            state = State.CLOSED
            forgetPairing()
            events += Event.Closed(
                when (message.reason) {
                    ByeReason.NOT_PAIRED -> Why.NotPaired
                    ByeReason.PAIRING_REFUSED -> Why.PairingRefused
                    else -> Why.PeerLeft(message.reason)
                },
            )
            return
        }
        when (state) {
            State.HELLO -> {
                if (message !is Hello) {
                    broken("type ${Codec.typeOf(message)} before Hello", events, reply)
                    return
                }
                hello(message, events, reply)
            }
            State.OPENING -> when {
                ours.role == Role.WATCH && message is Open -> phoneOpened(message, events, reply)
                ours.role == Role.PHONE && message is Open -> watchOpens(message, events, reply)
                ours.role == Role.PHONE && message is PairStart -> pairStart(message, events, reply)
                else -> outOfOrder(message, events, reply)
            }
            State.READY -> {
                if (message !is Ready) {
                    outOfOrder(message, events, reply)
                    return
                }
                state = State.OPEN
                session = null
                events += Event.Open(version, peer!!)
            }
            State.PAIR_KEY -> if (message is PairKey) pairKey(message, events, reply) else outOfOrder(message, events, reply)
            State.PAIR_REVEAL -> if (message is PairReveal) pairReveal(message, events, reply) else outOfOrder(message, events, reply)
            State.PAIR_CONFIRM -> {
                if (message !is PairConfirm || heardYes) {
                    outOfOrder(message, events, reply)
                    return
                }
                if (!message.accepted) {
                    state = State.CLOSED
                    forgetPairing()
                    events += Event.Closed(Why.PairingRefused)
                    return
                }
                heardYes = true
                if (saidYes) paired(events, reply)
            }
            State.OPEN -> when {
                Codec.isLinkMessage(Codec.typeOf(message)) -> broken("type ${Codec.typeOf(message)} on an open link", events, reply)
                else -> dispatch(message, events, reply)
            }
            State.CLOSED -> Unit
        }
    }

    private fun outOfOrder(message: Message, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        broken("type ${Codec.typeOf(message)} while ${state.name.lowercase()}", events, reply)
    }

    private fun hello(theirs: Hello, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        if (theirs.role == Role.UNKNOWN || theirs.role == ours.role || theirs.lowest < 1 || theirs.lowest > theirs.highest) {
            broken("a Hello from ${theirs.role} speaking ${theirs.lowest} to ${theirs.highest}", events, reply)
            return
        }
        when (val agreement = agree(ours, theirs)) {
            is Agreement.Speak -> {
                version = agreement.version
                peer = theirs
                state = State.OPENING
                if (ours.role == Role.WATCH) watchBegins(events, reply)
            }
            is Agreement.NoCommonVersion -> {
                state = State.CLOSED
                reply.write(encode(Bye(ByeReason.NO_COMMON_VERSION)))
                events += Event.Closed(Why.UpdateNeeded(agreement.update))
            }
        }
    }

    /** The watch, once the versions agree: a pairing when Pair was tapped, a session with the phone it knows otherwise. */
    private fun watchBegins(events: MutableList<Event>, reply: ByteArrayOutputStream) {
        if (keys.pairingOpen) {
            val own = Keys.newPair()
            pairOwn = own
            pairOwnNonce = nonce()
            reply.write(encode(PairStart(Pairing.commitment(own.public.encoded, pairOwnNonce))))
            state = State.PAIR_KEY
            return
        }
        val pairing = keys.pairFor(null)
        if (pairing == null) {
            notPaired(events, reply)
            return
        }
        sendOpen(pairing, reply)
    }

    private fun sendOpen(pairing: KeyPairing, reply: ByteArrayOutputStream) {
        session = pairing
        ownNonce = nonce()
        reply.write(encode(Open(pairing.ownId, ownNonce)))
        state = State.OPENING
    }

    /** The watch hears the phone's Open: the phone it knows, so the session's keys can be made. */
    private fun phoneOpened(theirs: Open, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        val pairing = session ?: return outOfOrder(theirs, events, reply)
        if (theirs.nonce.size != Keys.NONCE_BYTES) {
            broken("an Open with ${theirs.nonce.size} random bytes", events, reply)
            return
        }
        if (!theirs.keyId.contentEquals(pairing.peerId)) {
            notPaired(events, reply)
            return
        }
        val keys = SessionKeys.derive(pairing.own.private, pairing.peer, watchNonce = ownNonce, phoneNonce = theirs.nonce)
        sealer = Sealer(keys.watchToPhone, Seal.WATCH_TO_PHONE)
        opener = Opener(keys.phoneToWatch, Seal.PHONE_TO_WATCH)
        // Sealed already: the phone learns the keys work from it opening.
        reply.write(encode(Ready))
        peerKeyId = pairing.peerId
        state = State.OPEN
        session = null
        events += Event.Open(version, peer!!)
    }

    /** The phone hears a watch's Open: answered with its own when the watch is known, refused otherwise. */
    private fun watchOpens(theirs: Open, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        if (theirs.nonce.size != Keys.NONCE_BYTES || theirs.keyId.size != Keys.KEY_ID_BYTES) {
            broken("an Open with ${theirs.keyId.size} and ${theirs.nonce.size} bytes", events, reply)
            return
        }
        val pairing = justPaired?.takeIf { it.peerId.contentEquals(theirs.keyId) } ?: keys.pairFor(theirs.keyId)
        if (pairing == null) {
            notPaired(events, reply)
            return
        }
        justPaired = null
        ownNonce = nonce()
        // The answer goes out plain, as the watch's came; everything after it is sealed.
        reply.write(encode(Open(pairing.ownId, ownNonce)))
        val keys = SessionKeys.derive(pairing.own.private, pairing.peer, watchNonce = theirs.nonce, phoneNonce = ownNonce)
        sealer = Sealer(keys.phoneToWatch, Seal.PHONE_TO_WATCH)
        opener = Opener(keys.watchToPhone, Seal.WATCH_TO_PHONE)
        peerKeyId = pairing.peerId
        state = State.READY
    }

    /** The phone hears a watch start a pairing, which it takes only while its pairing dialog is open. */
    private fun pairStart(theirs: PairStart, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        if (!keys.pairingOpen) {
            notPaired(events, reply)
            return
        }
        if (theirs.commitment.size != 32) {
            broken("a commitment of ${theirs.commitment.size} bytes", events, reply)
            return
        }
        commitment = theirs.commitment
        val own = Keys.newPair()
        pairOwn = own
        pairOwnNonce = nonce()
        reply.write(encode(PairKey(own.public.encoded, pairOwnNonce)))
        state = State.PAIR_REVEAL
    }

    /** The watch hears the phone's key, reveals its own and works out the digits. */
    private fun pairKey(theirs: PairKey, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        val own = pairOwn ?: return outOfOrder(theirs, events, reply)
        if (!takePeerKey(theirs.publicKey, theirs.nonce, events, reply)) return
        reply.write(encode(PairReveal(own.public.encoded, pairOwnNonce)))
        val digits = Pairing.digits(own.public.encoded, theirs.publicKey, pairOwnNonce, theirs.nonce)
        state = State.PAIR_CONFIRM
        events += Event.PairDigits(digits, peer!!)
    }

    /** The phone hears the watch's key, checks it is the one promised, and works out the digits. */
    private fun pairReveal(theirs: PairReveal, events: MutableList<Event>, reply: ByteArrayOutputStream) {
        val own = pairOwn ?: return outOfOrder(theirs, events, reply)
        if (!takePeerKey(theirs.publicKey, theirs.nonce, events, reply)) return
        if (!Pairing.commitment(theirs.publicKey, theirs.nonce).contentEquals(commitment)) {
            broken("a key that is not the one promised", events, reply)
            return
        }
        val digits = Pairing.digits(theirs.publicKey, own.public.encoded, theirs.nonce, pairOwnNonce)
        state = State.PAIR_CONFIRM
        events += Event.PairDigits(digits, peer!!)
    }

    private fun takePeerKey(key: ByteArray, nonce: ByteArray, events: MutableList<Event>, reply: ByteArrayOutputStream): Boolean {
        if (nonce.size != Keys.NONCE_BYTES) {
            broken("a pairing with ${nonce.size} random bytes", events, reply)
            return false
        }
        pairPeerKey = try {
            Keys.publicKey(key)
        } catch (e: GeneralSecurityException) {
            broken("a pairing key that is not a P-256 key", events, reply)
            return false
        }
        pairPeerKeyBytes = key
        pairPeerNonce = nonce
        return true
    }

    /** Both said yes: the keys are the app's to keep, and the link goes on to open a session with them. */
    private fun paired(events: MutableList<Event>, reply: ByteArrayOutputStream) {
        val pairing = KeyPairing(pairOwn!!, pairPeerKey!!)
        forgetPairing()
        events += Event.Paired(pairing, peer!!)
        if (ours.role == Role.WATCH) {
            sendOpen(pairing, reply)
        } else {
            justPaired = pairing
            state = State.OPENING
        }
    }

    private fun forgetPairing() {
        pairOwn = null
        pairOwnNonce = EMPTY
        pairPeerKey = null
        pairPeerKeyBytes = EMPTY
        pairPeerNonce = EMPTY
        commitment = EMPTY
        saidYes = false
        heardYes = false
    }

    private fun notPaired(events: MutableList<Event>, reply: ByteArrayOutputStream) {
        state = State.CLOSED
        reply.write(encode(Bye(ByeReason.NOT_PAIRED)))
        events += Event.Closed(Why.NotPaired)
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
        forgetPairing()
        // Said in case the other side can still read it, so it can tell a fault from going out of range.
        reply.write(encode(Bye(ByeReason.PROTOCOL_ERROR)))
        events += Event.Closed(Why.Broken(detail))
        return Output(events, reply.toByteArray())
    }

    /** For the tests: [frame] as this side's next frame, sealed once the session has keys, which [send] would never write. */
    internal fun forge(frame: Frame): ByteArray = sealer?.seal(frame) ?: Frames.encode(frame)

    internal fun forge(message: Message): ByteArray = forge(Codec.encode(message))

    private fun nonce(): ByteArray = ByteArray(Keys.NONCE_BYTES).also { random.nextBytes(it) }

    /** Sealed once the session has keys, plain before. */
    private fun encode(message: Message): ByteArray {
        val frame = Codec.encode(message)
        return sealer?.seal(frame) ?: Frames.encode(frame)
    }

    private companion object {
        val EMPTY = ByteArray(0)
    }
}

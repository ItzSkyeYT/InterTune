/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

/**
 * Everything the phone and the watch say to each other, version 1: the remote half. The watch asks
 * and the phone does; the phone also tells the watch, unasked, what is playing.
 *
 * A request carries an id of the watch's choosing, from 1 up, and the one answer to it names that
 * id in [requestId]. A message nobody asked for carries 0. Type numbers and field numbers are in
 * [Codec], the only place that knows the wire.
 */
sealed interface Message {
    /** The id of this request, or of the request this answers; 0 for neither. */
    val requestId: Int get() = 0
}

// Both ways.

/**
 * The first message each side sends, before anything else. The two speak the newest version both
 * know (see [agree]), and an older side that shares none says what to update.
 */
data class Hello(
    val role: Role,
    /** The oldest protocol version this side still speaks. */
    val lowest: Int,
    /** The newest protocol version this side speaks. */
    val highest: Int,
    /** The app's own version, such as "0.13", for the screen that says what to update. */
    val appVersion: String = "",
    /** The device's model, as the system names it. Never a name a person gave the device. */
    val device: String = "",
) : Message

data class Bye(val reason: ByeReason = ByeReason.CLOSING) : Message

// The link's own, between Hello and everything else: pairing once, then opening each session with
// the keys pairing left. [Link] handles these itself and never passes them to the app.

/**
 * A watch that has no keys starts a pairing: a hash of the public key and the random bytes it will
 * send in [PairReveal]. Sent before it has seen the phone's, so it cannot pick its key afterwards
 * to make the six digits come out as someone in the middle wants.
 */
class PairStart(val commitment: ByteArray) : Message {
    override fun equals(other: Any?): Boolean = other is PairStart && other.commitment.contentEquals(commitment)
    override fun hashCode(): Int = commitment.contentHashCode()
    override fun toString(): String = "PairStart(${commitment.size} bytes)"
}

/** The phone's answer to [PairStart], only while its pairing dialog is open: its new public key and random bytes. */
class PairKey(val publicKey: ByteArray, val nonce: ByteArray) : Message {
    override fun equals(other: Any?): Boolean = other is PairKey && other.publicKey.contentEquals(publicKey) && other.nonce.contentEquals(nonce)
    override fun hashCode(): Int = publicKey.contentHashCode() * 31 + nonce.contentHashCode()
    override fun toString(): String = "PairKey(${publicKey.size} + ${nonce.size} bytes)"
}

/** The watch's key and random bytes, which the phone checks against the [PairStart] that promised them. */
class PairReveal(val publicKey: ByteArray, val nonce: ByteArray) : Message {
    override fun equals(other: Any?): Boolean = other is PairReveal && other.publicKey.contentEquals(publicKey) && other.nonce.contentEquals(nonce)
    override fun hashCode(): Int = publicKey.contentHashCode() * 31 + nonce.contentHashCode()
    override fun toString(): String = "PairReveal(${publicKey.size} + ${nonce.size} bytes)"
}

/** What the person tapped on this side once the six digits were shown: "They match", or not. */
data class PairConfirm(val accepted: Boolean) : Message

/**
 * Opens a session on a paired link: who this side is (the first bytes of a hash of its public
 * key) and fresh random bytes, from which both sides work out the session's keys. The watch
 * sends it first and the phone answers with its own.
 */
class Open(val keyId: ByteArray, val nonce: ByteArray) : Message {
    override fun equals(other: Any?): Boolean = other is Open && other.keyId.contentEquals(keyId) && other.nonce.contentEquals(nonce)
    override fun hashCode(): Int = keyId.contentHashCode() * 31 + nonce.contentHashCode()
    override fun toString(): String = "Open(${keyId.size} + ${nonce.size} bytes)"
}

/**
 * The watch's first sealed frame: the session's keys work, and the phone may start. Until it
 * arrives the phone does nothing for whoever connected, so a stranger with an old key id gets no
 * further than the handshake.
 */
data object Ready : Message

// Watch to phone. Each is answered once: with its data, with Done or Failed, or with Unsupported.

/** A control, for the song [songId] the watch showed, so a late like never lands on the next song. */
data class Control(
    override val requestId: Int,
    val action: ControlAction,
    val songId: String = "",
) : Message

/** The phone's volume, up or down by [steps]: the crown's turns since the last one, added up. */
data class Volume(override val requestId: Int, val steps: Int) : Message

data class GetHome(override val requestId: Int) : Message

/** A page of a list, from row [from]: at most [PAGE_SIZE] rows come back. */
data class GetList(override val requestId: Int, val ref: Ref, val from: Int = 0) : Message

/** A search, done by the phone: YouTube Music and the library, as the phone's own search box. */
data class Search(override val requestId: Int, val text: String) : Message

/**
 * Starts [ref] on the phone. For a list, [startIndex] is the row tapped and [startSongId] the song
 * the watch showed there, so the phone can tell when the list changed under the watch; [origin]
 * and [slot] say where the tap was, as the phone's own taps record it.
 */
data class Play(
    override val requestId: Int,
    val ref: Ref,
    val startIndex: Int = 0,
    val startSongId: String = "",
    val shuffle: Boolean = false,
    val origin: Origin = Origin.UNKNOWN,
    val slot: Int = 0,
) : Message

/** Jumps to a row of the queue, checked against the song the watch showed there. */
data class PlayQueueItem(override val requestId: Int, val index: Int, val songId: String = "") : Message

/** A cover, as a JPEG [sizePx] wide. */
data class GetArt(override val requestId: Int, val artId: String, val sizePx: Int) : Message

// Phone to watch.

/**
 * What is playing on the phone, sent right after Hello and then on each change, never more than
 * four times a second. Position is not sent as it moves: the watch runs the clock from here, as
 * every controller of the phone's session already does.
 */
data class NowPlaying(
    /** The song, or null when the phone has nothing in its queue. */
    val song: Item?,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    /**
     * How long before sending the phone read [positionMs]. An age rather than a time of day, so the
     * watch never compares its clock with the phone's: it counts from when this arrived.
     */
    val positionAgeMs: Long = 0,
    val durationMs: Long = 0,
    /** The playback speed, sent to a thousandth. */
    val speed: Float = 1f,
    val liked: Boolean = false,
    val inLibrary: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    /** The queue's name, such as the playlist it came from. */
    val queueTitle: String = "",
    /** Goes up whenever the queue changes, so the watch knows its copy is out of date. */
    val queueVersion: Int = 0,
    val queueIndex: Int = 0,
    val queueSize: Int = 0,
    val volume: Int = 0,
    val volumeMax: Int = 0,
    /** The song's colours, or null for InterTune's own. */
    val colors: SongColors? = null,
    /** Where the phone sends the music. */
    val outputKind: OutputKind = OutputKind.UNKNOWN,
    /** What the phone's own output button says, such as "This phone" or "Living room TV". */
    val outputName: String = "",
) : Message {
    /**
     * Where the song is [sinceReceivedMs] after this arrived on the watch: still, when paused, and
     * moving at [speed] when playing, never outside the song.
     */
    fun positionAt(sinceReceivedMs: Long): Long {
        val moved = if (playing) ((positionAgeMs + sinceReceivedMs.coerceAtLeast(0)) * speed).toLong() else 0L
        val position = positionMs + moved
        return if (durationMs > 0) position.coerceIn(0, durationMs) else position.coerceAtLeast(0)
    }
}

data class Home(override val requestId: Int, val sections: List<Section>) : Message

/**
 * A page of a list: rows [from] onwards of [total], at most [PAGE_SIZE] of them. The heading
 * comes with every page, so whichever page arrives first can draw it.
 */
data class ListPage(
    override val requestId: Int,
    val ref: Ref,
    val title: String,
    /** What the phone shows under the title, such as an album's artist. */
    val subtitle: String = "",
    val artId: String = "",
    val total: Int = 0,
    val totalDurationMs: Long = 0,
    val from: Int = 0,
    val items: List<Item> = emptyList(),
) : Message

/** Songs first, then albums and playlists, then artists, as the watch shows them. */
data class SearchResults(override val requestId: Int, val query: String, val items: List<Item>) : Message

/** A cover. Its bytes travel as the frame's attachment rather than inside the message. */
class Art(override val requestId: Int, val artId: String, val sizePx: Int, val bytes: ByteArray) : Message {
    override fun equals(other: Any?): Boolean =
        other is Art && other.requestId == requestId && other.artId == artId && other.sizePx == sizePx &&
            other.bytes.contentEquals(bytes)

    override fun hashCode(): Int = ((requestId * 31 + artId.hashCode()) * 31 + sizePx) * 31 + bytes.contentHashCode()

    override fun toString(): String = "Art(requestId=$requestId, artId=$artId, sizePx=$sizePx, ${bytes.size} bytes)"
}

data class Done(override val requestId: Int) : Message

data class Failed(override val requestId: Int, val reason: FailReason, val text: String = "") : Message

/** The answer to a request of a [type] this side does not know. */
data class Unsupported(override val requestId: Int, val type: Int) : Message

/**
 * A message of a type this version cannot read, from a newer peer. Only ever made by [Codec.decode];
 * [Link] answers it with [Unsupported] and passes it to nobody.
 */
data class UnknownMessage(val type: Int, override val requestId: Int) : Message

/** Rows in one page of a list. */
const val PAGE_SIZE = 25

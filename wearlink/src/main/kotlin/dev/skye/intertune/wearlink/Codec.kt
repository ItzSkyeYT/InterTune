/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import kotlin.math.roundToInt

/**
 * Messages to frames and back. A message is its type number, then its fields (see [Wire]).
 *
 * The numbers here are the protocol: a type number or a field number is never reused, and never
 * given a new meaning. A new optional field needs no new protocol version; a changed meaning does.
 * Field 1 of every message is its [Message.requestId], so even a message of an unknown type can be
 * answered with [Unsupported] naming the right request.
 */
object Codec {
    // Both ways.
    const val HELLO = 1
    const val BYE = 2

    // The link's own, before a session opens.
    const val PAIR_START = 3
    const val PAIR_KEY = 4
    const val PAIR_REVEAL = 5
    const val PAIR_CONFIRM = 6
    const val OPEN = 7
    const val READY = 8

    // Watch to phone.
    const val CONTROL = 10
    const val VOLUME = 11
    const val GET_HOME = 12
    const val GET_LIST = 13
    const val SEARCH = 14
    const val PLAY = 15
    const val PLAY_QUEUE_ITEM = 16
    const val GET_ART = 17

    // Phone to watch.
    const val NOW_PLAYING = 30
    const val HOME = 31
    const val LIST_PAGE = 32
    const val SEARCH_RESULTS = 33
    const val ART = 34
    const val DONE = 35
    const val FAILED = 36
    const val UNSUPPORTED = 37

    private const val REQUEST_ID = 1

    /** The type number of [message] on the wire. */
    fun typeOf(message: Message): Int = when (message) {
        is Hello -> HELLO
        is Bye -> BYE
        is PairStart -> PAIR_START
        is PairKey -> PAIR_KEY
        is PairReveal -> PAIR_REVEAL
        is PairConfirm -> PAIR_CONFIRM
        is Open -> OPEN
        is Ready -> READY
        is Control -> CONTROL
        is Volume -> VOLUME
        is GetHome -> GET_HOME
        is GetList -> GET_LIST
        is Search -> SEARCH
        is Play -> PLAY
        is PlayQueueItem -> PLAY_QUEUE_ITEM
        is GetArt -> GET_ART
        is NowPlaying -> NOW_PLAYING
        is Home -> HOME
        is ListPage -> LIST_PAGE
        is SearchResults -> SEARCH_RESULTS
        is Art -> ART
        is Done -> DONE
        is Failed -> FAILED
        is Unsupported -> UNSUPPORTED
        is UnknownMessage -> message.type
    }

    /**
     * Which side may send a message of [type]: null for either, and for a type this version does not
     * know. Done, Failed and Unsupported go either way, since a later version may have the phone ask
     * the watch something too. PairConfirm and Open go either way because each side sends its own.
     */
    fun senderOf(type: Int): Role? = when (type) {
        in CONTROL..GET_ART, PAIR_START, PAIR_REVEAL, READY -> Role.WATCH
        NOW_PLAYING, HOME, LIST_PAGE, SEARCH_RESULTS, ART, PAIR_KEY -> Role.PHONE
        else -> null
    }

    /**
     * Whether a message of [type] belongs to the link itself (Hello, the pairing, the opening of a
     * session), which [Link] reads and writes on its own and never hands to the app or takes from it.
     */
    fun isLinkMessage(type: Int): Boolean = type == HELLO || type in PAIR_START..READY

    /** Whether a message of [type] is a request, which the other side waits to see answered. */
    fun isRequest(type: Int): Boolean = type in CONTROL..GET_ART

    fun encode(message: Message): Frame {
        require(message !is UnknownMessage) { "an unknown message is never sent" }
        val w = WireWriter()
        w.varint(typeOf(message).toLong())
        w.int(REQUEST_ID, message.requestId)
        when (message) {
            is Hello -> {
                w.int(2, message.role.wire)
                w.int(3, message.lowest)
                w.int(4, message.highest)
                w.string(5, message.appVersion)
                w.string(6, message.device)
            }
            is Bye -> w.int(2, message.reason.wire)
            is PairStart -> w.bytes(2, message.commitment)
            is PairKey -> {
                w.bytes(2, message.publicKey)
                w.bytes(3, message.nonce)
            }
            is PairReveal -> {
                w.bytes(2, message.publicKey)
                w.bytes(3, message.nonce)
            }
            is PairConfirm -> w.bool(2, message.accepted)
            is Open -> {
                w.bytes(2, message.keyId)
                w.bytes(3, message.nonce)
            }
            is Ready -> Unit
            is Control -> {
                w.int(2, message.action.wire)
                w.string(3, message.songId)
            }
            is Volume -> w.signed(2, message.steps)
            is GetHome -> Unit
            is GetList -> {
                w.ref(2, message.ref)
                w.int(3, message.from)
            }
            is Search -> w.string(2, message.text)
            is Play -> {
                w.ref(2, message.ref)
                w.int(3, message.startIndex)
                w.string(4, message.startSongId)
                w.bool(5, message.shuffle)
                w.int(6, message.origin.wire)
                w.int(7, message.slot)
            }
            is PlayQueueItem -> {
                w.int(2, message.index)
                w.string(3, message.songId)
            }
            is GetArt -> {
                w.string(2, message.artId)
                w.int(3, message.sizePx)
            }
            is NowPlaying -> {
                message.song?.let { w.item(2, it) }
                w.bool(3, message.playing)
                w.long(4, message.positionMs)
                w.long(5, message.positionAgeMs)
                w.long(6, message.durationMs)
                // In thousandths away from normal speed, since the wire has only whole numbers and a
                // missing field must read as its default: normal speed, not a stopped song.
                w.signed(7, (message.speed * 1000).roundToInt() - 1000)
                w.bool(8, message.liked)
                w.bool(9, message.inLibrary)
                w.bool(10, message.shuffle)
                w.int(11, message.repeat.wire)
                w.string(12, message.queueTitle)
                w.int(13, message.queueVersion)
                w.int(14, message.queueIndex)
                w.int(15, message.queueSize)
                w.int(16, message.volume)
                w.int(17, message.volumeMax)
                message.colors?.let { colors ->
                    w.message(18) {
                        bits(1, colors.primary)
                        bits(2, colors.onPrimary)
                        bits(3, colors.container)
                        bits(4, colors.onContainer)
                    }
                }
                w.int(19, message.outputKind.wire)
                w.string(20, message.outputName)
            }
            is Home -> message.sections.forEach { section ->
                w.message(2) {
                    int(1, section.kind.wire)
                    string(2, section.title)
                    section.items.forEach { item(3, it) }
                }
            }
            is ListPage -> {
                w.ref(2, message.ref)
                w.string(3, message.title)
                w.string(4, message.subtitle)
                w.string(5, message.artId)
                w.int(6, message.total)
                w.long(7, message.totalDurationMs)
                w.int(8, message.from)
                message.items.forEach { w.item(9, it) }
            }
            is SearchResults -> {
                w.string(2, message.query)
                message.items.forEach { w.item(3, it) }
            }
            is Art -> {
                w.string(2, message.artId)
                w.int(3, message.sizePx)
            }
            is Done -> Unit
            is Failed -> {
                w.int(2, message.reason.wire)
                w.string(3, message.text)
            }
            is Unsupported -> w.int(2, message.type)
            is UnknownMessage -> Unit
        }
        return Frame(w.toByteArray(), (message as? Art)?.bytes)
    }

    /** Reads a frame's message. A type this version does not know comes back as [UnknownMessage]. */
    fun decode(frame: Frame): Message {
        val reader = WireReader(frame.message)
        val typeNumber = reader.varint()
        if (typeNumber < 0 || typeNumber > Int.MAX_VALUE) throw malformed("type number $typeNumber")
        val type = typeNumber.toInt()
        val f = Fields(frame.message, reader.position)
        val id = f.int(REQUEST_ID)
        return when (type) {
            HELLO -> Hello(
                role = wireEnum(f.int(2), Role.UNKNOWN),
                lowest = f.int(3),
                highest = f.int(4),
                appVersion = f.string(5),
                device = f.string(6),
            )
            BYE -> Bye(wireEnum(f.int(2), ByeReason.CLOSING))
            PAIR_START -> PairStart(f.bytes(2))
            PAIR_KEY -> PairKey(f.bytes(2), f.bytes(3))
            PAIR_REVEAL -> PairReveal(f.bytes(2), f.bytes(3))
            PAIR_CONFIRM -> PairConfirm(f.bool(2))
            OPEN -> Open(f.bytes(2), f.bytes(3))
            READY -> Ready
            CONTROL -> Control(id, wireEnum(f.int(2), ControlAction.UNKNOWN), f.string(3))
            VOLUME -> Volume(id, f.signed(2))
            GET_HOME -> GetHome(id)
            GET_LIST -> GetList(id, f.ref(2), f.int(3))
            SEARCH -> Search(id, f.string(2))
            PLAY -> Play(
                requestId = id,
                ref = f.ref(2),
                startIndex = f.int(3),
                startSongId = f.string(4),
                shuffle = f.bool(5),
                origin = wireEnum(f.int(6), Origin.UNKNOWN),
                slot = f.int(7),
            )
            PLAY_QUEUE_ITEM -> PlayQueueItem(id, f.int(2), f.string(3))
            GET_ART -> GetArt(id, f.string(2), f.int(3))
            NOW_PLAYING -> NowPlaying(
                song = f.message(2)?.toItem(),
                playing = f.bool(3),
                positionMs = f.long(4),
                positionAgeMs = f.long(5),
                durationMs = f.long(6),
                speed = (f.signed(7) + 1000) / 1000f,
                liked = f.bool(8),
                inLibrary = f.bool(9),
                shuffle = f.bool(10),
                repeat = wireEnum(f.int(11), Repeat.OFF),
                queueTitle = f.string(12),
                queueVersion = f.int(13),
                queueIndex = f.int(14),
                queueSize = f.int(15),
                volume = f.int(16),
                volumeMax = f.int(17),
                colors = f.message(18)?.let { SongColors(it.bits(1), it.bits(2), it.bits(3), it.bits(4)) },
                outputKind = wireEnum(f.int(19), OutputKind.UNKNOWN),
                outputName = f.string(20),
            )
            HOME -> Home(id, f.messages(2).map { s ->
                Section(wireEnum(s.int(1), Section.Kind.UNKNOWN), s.string(2), s.messages(3).map { it.toItem() })
            })
            LIST_PAGE -> ListPage(
                requestId = id,
                ref = f.ref(2),
                title = f.string(3),
                subtitle = f.string(4),
                artId = f.string(5),
                total = f.int(6),
                totalDurationMs = f.long(7),
                from = f.int(8),
                items = f.messages(9).map { it.toItem() },
            )
            SEARCH_RESULTS -> SearchResults(id, f.string(2), f.messages(3).map { it.toItem() })
            ART -> Art(id, f.string(2), f.int(3), frame.attachment ?: ByteArray(0))
            DONE -> Done(id)
            FAILED -> Failed(id, wireEnum(f.int(2), FailReason.UNKNOWN), f.string(3))
            UNSUPPORTED -> Unsupported(id, f.int(2))
            else -> UnknownMessage(type, id)
        }
    }

    private fun WireWriter.ref(field: Int, ref: Ref) = message(field) {
        int(1, ref.kind.wire)
        string(2, ref.id)
    }

    private fun Fields.ref(field: Int): Ref =
        message(field)?.let { Ref(wireEnum(it.int(1), Ref.Kind.UNKNOWN), it.string(2)) } ?: Ref(Ref.Kind.UNKNOWN)

    private fun WireWriter.item(field: Int, item: Item) = message(field) {
        ref(1, item.ref)
        string(2, item.title)
        string(3, item.artist)
        int(4, item.songCount)
        long(5, item.durationMs)
        string(6, item.artId)
    }

    private fun Fields.toItem(): Item = Item(
        ref = ref(1),
        title = string(2),
        artist = string(3),
        songCount = int(4),
        durationMs = long(5),
        artId = string(6),
    )
}

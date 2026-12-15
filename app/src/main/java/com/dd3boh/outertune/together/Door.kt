/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import com.dd3boh.outertune.utils.AddressBook
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Asking to listen together (Unreleased.LISTEN_REQUESTS): the Listen together button on somebody's Discord profile. Whoever
 * taps it asks at that person's door; the person is asked in turn, and Let in hands over a room's code, so nobody gets in
 * who wasn't let in (his word of 14 Dec 2026). A room's own link, which lets in whoever has it, is never on a profile.
 *
 * A door is a key pair of the asked phone's, made once and kept (DoorMemory), and its link carries the public half, which
 * everyone who sees the profile has. So a request is sealed for the door, and its answer for a key the asker made for this
 * one time (PairSeal), and both are signed (NostrEvent): somebody else with the link can ask too, but reads neither a
 * request nor its answer, and can't answer in the person's place. Both phones speak over the relays rooms use, which see
 * that something was said at a door, every word as long as the next ([DoorWord.encode]), and not what.
 */
class Door private constructor(val key: String) {
    /** What the relays file the words for this key under. */
    val tag: String = Secp256k1.sha256("intertune/door/$key".toByteArray()).toHex().take(32)

    override fun equals(other: Any?) = other is Door && other.key == key
    override fun hashCode() = key.hashCode()

    /** Never the key: a log can be posted in public, and whoever has the key can ask. */
    override fun toString() = "a door"

    companion object {
        /** The door with the public [key], as its link or a host's word says it; null when that is no key. */
        fun of(key: String?): Door? =
            key?.lowercase()?.takeIf { it.length == 64 && it.all { c -> c in "0123456789abcdef" } }?.let(::Door)

        /** The door whose secret half is [secret]. Slow (Secp256k1): off the main thread. */
        internal fun of(secret: ByteArray): Door = Door(Secp256k1.publicKey(secret).toHex())
    }
}

/**
 * This phone's door, kept in the app's no-backup storage as a room's key is (RoomMemory): restored on another phone, two
 * phones would answer at it. Forgotten as the person turns requests off, so that the links given out until then stop.
 */
internal class DoorMemory(private val file: File) {
    /** The door's secret half: the one kept, or a new one, kept from now on. */
    @Synchronized
    fun secret(): ByteArray = kept() ?: Secp256k1.newSecretKey().also { key -> runCatching { file.writeText(key.toHex()) } }

    @Synchronized
    fun forget() {
        runCatching { file.delete() }
    }

    private fun kept(): ByteArray? = runCatching { file.readText().trim() }.getOrNull()?.let(Door::of)?.key?.hexToBytes()

    companion object {
        const val FILE = "door.txt"
    }
}

/** The address behind the button. */
object DoorLink {
    /** The app's own form, behind the page's button. */
    const val APP_LINK = "intertune://listen/"

    /** Between the door and the names: an encoded name never has one. */
    private const val PART = '~'

    /** What Discord takes as a button's address at most (PresencePlan.URL_MAX). */
    const val LENGTH_MAX = 512

    private const val LETTERS = 24
    private const val LETTERS_FEW = 12

    /**
     * The page a request starts at, beside the [rooms]' own (AddressBook). With a path of its own, which the versions from
     * before requests leave to the browser, where the page says what asking needs: under /together/ they took it for a
     * room's invite, and said only that it couldn't be opened.
     */
    private fun page(rooms: String) = rooms.removeSuffix("together/") + "listen/"

    /**
     * The link to [door], with the [name] its person goes by in rooms for the asker's question; [via], on a guest's profile
     * that offers its host's door, is the guest's. Null or blank for none. After a #, as a room's code is, so that neither
     * the site's log nor a link preview ever has it. Long names in letters that take several bytes are cut to fit.
     */
    fun of(door: Door, name: String?, via: String? = null): String {
        fun link(letters: Int) = buildString {
            append(page(AddressBook.current.room)).append('#').append(door.key)
            listOf(name, via).map { it?.let(::spoken)?.cut(letters).orEmpty() }.dropLastWhile { it.isEmpty() }
                .forEach { append(PART).append(URLEncoder.encode(it, "UTF-8").replace("+", "%20")) }
        }
        return link(LETTERS).takeIf { it.length <= LENGTH_MAX } ?: link(LETTERS_FEW)
    }

    /** How a link may say [name]: cut as [of] cuts it. */
    fun forms(name: String): Set<String> = setOf(name.cut(LETTERS), name.cut(LETTERS_FEW))

    /** Whose door a link leads to: the names it says, if any ([of]). */
    class Ask(val door: Door, val name: String?, val via: String?)

    /** The door [link] leads to, in the app's own form or a web one beside the rooms' [webLinks]; null for any other link. */
    fun parse(link: String, webLinks: List<String> = RoomCode.WEB_LINKS): Ask? {
        val value = link.trim()
        val prefix = (listOf(APP_LINK) + webLinks.map(::page)).firstOrNull { value.startsWith(it, ignoreCase = true) } ?: return null
        val parts = value.substring(prefix.length).removePrefix("#").takeWhile { it !in "/?#&" }.split(PART)
        fun name(at: Int) = parts.getOrNull(at)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.let(::spoken)
        return Ask(Door.of(parts[0]) ?: return null, name(1), name(2))
    }
}

/**
 * A name from outside as it may be shown: one line, nothing that turns the text round or that can't be seen, [MARKS_MOST] marks on
 * a letter and 40 letters at most; null when nothing to see is left. Whoever asks writes their own.
 */
internal fun spoken(name: String): String? {
    val out = StringBuilder()
    var marks = 0
    var seen = false
    var at = 0
    while (at < name.length) {
        val c = name.codePointAt(at)
        at += Character.charCount(c)
        when (Character.getType(c).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK -> if (++marks <= MARKS_MOST) out.appendCodePoint(c)
            // Of those that are never seen, the joiners alone: they make one picture of several, and words of Persian and Hindi.
            Character.FORMAT -> if (c in JOINERS) out.appendCodePoint(c)
            Character.SURROGATE, Character.PRIVATE_USE -> Unit
            else -> {
                marks = 0
                if (Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c) || c in BLANKS) out.append(' ')
                else {
                    out.appendCodePoint(c)
                    seen = true
                }
            }
        }
    }
    fun String.bare() = trim { it.code in JOINERS }
    return if (seen) out.split(' ').map { it.bare() }.filter { it.isNotEmpty() }.joinToString(" ").cut(40).bare() else null
}

private const val MARKS_MOST = 3

/** Zero width non-joiner and joiner. */
private val JOINERS = 0x200C..0x200D

/** Letters with nothing to see: the Hangul fillers and the empty Braille pattern. */
private val BLANKS = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)

/** The first [most] characters, one that takes two units counted as one and never cut in half. */
private fun String.cut(most: Int): String =
    if (codePointCount(0, length) <= most) this else substring(0, offsetByCodePoints(0, most)).trim()

/** What is said at a door, each a short JSON text; one this version doesn't know is null, and passed over. */
internal sealed interface DoorWord {
    /** [name] asks to listen, [via] the profile of a guest of the person's. Said again while it waits, with the same key. */
    class Ask(val name: String, val via: String?) : DoorWord

    /** The asker gave up. */
    data object Gone : DoorWord

    /** The person is being asked: the asker knows that somebody is there. */
    data object Rings : DoorWord

    class LetIn(val room: RoomCode) : DoorWord

    data object NotNow : DoorWord

    /** With spaces after it to a length every word has: by that alone a relay could tell Let in from Not now. */
    fun encode(): String = json().let { it + " ".repeat(Math.floorMod(-it.toByteArray().size, SAID_LENGTH)) }

    private fun json(): String = buildJsonObject {
        when (val word = this@DoorWord) {
            is Ask -> {
                put("t", "ask"); put("name", word.name)
                word.via?.let { put("via", it) }
            }
            Gone -> put("t", "gone")
            Rings -> put("t", "rings")
            is LetIn -> {
                put("t", "in"); put("room", word.room.raw)
            }
            NotNow -> put("t", "no")
        }
    }.toString()

    companion object {
        /** Ephemeral, as a room's words are (TogetherMessage.KIND): relays pass it on and don't keep it. A number of its own. */
        const val KIND = 21431

        /** More than the longest request takes: two names of 40 letters, four bytes each. */
        const val SAID_LENGTH = 512

        fun decode(text: String): DoorWord? = runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            fun s(key: String) = o[key]?.jsonPrimitive?.contentOrNull
            when (s("t")) {
                "ask" -> Ask(s("name")?.let(::spoken) ?: return null, s("via")?.let(::spoken))
                "gone" -> Gone
                "rings" -> Rings
                "in" -> LetIn(RoomCode.parse(s("room")) ?: return null)
                "no" -> NotNow
                else -> null
            }
        }.getOrNull()
    }
}

/**
 * Who asks at this phone's door, and how loudly the person is told: plain Kotlin, tested whole (DoorTest). Everyone who asks is
 * heard, and waits on their own for [PATIENCE_MS], when their phone stops waiting too: one at a time, a friend behind a stranger
 * nobody answered was on the screen for two seconds (the review of 14 Dec 2026). Anyone who sees the profile can ask, so what
 * has a limit is the noise: [LOUD_MOST] requests in [WINDOW_MS] make themselves heard, and one by a name told Not now in the
 * last [HOLD_MS] doesn't. The others wait on the Listen together sheet like any, the [MOST] newest of them.
 */
internal class DoorDesk(
    /** The guest in this phone's room whom an asker says it came by, as they are called; null where nobody is ([Request.via]). */
    private val guest: (String) -> String? = { it },
    /** Whether the room somebody was let into is still open to them. */
    private val stands: (RoomCode) -> Boolean = { true },
) {
    /**
     * Somebody who asks: the name they say, the guest whose profile they came by, if one is there ([via]; [elsewhere] where they
     * said one who isn't), and their key for this one time. [quiet]: it waits, and nothing calls the person to it.
     */
    class Request(val name: String, val via: String?, val elsewhere: Boolean, val from: String, val heardAt: Long, val quiet: Boolean)

    private class Answer(val word: DoorWord, val at: Long)

    private val line = ArrayList<Request>()

    /** When the requests that were heard came, for [WINDOW_MS]. */
    private val loud = ArrayDeque<Long>()

    /** The names told Not now, and when. */
    private val turnedDown = HashMap<String, Long>()

    /** What each asker was told, for one that asks again because the answer never reached it. */
    private val answers = HashMap<String, Answer>()

    /** When each asker was last told anything. */
    private val told = HashMap<String, Long>()

    /** Everyone the person is asked about, in an order that holds: those that were heard first, then the quiet ones. */
    val waiting: List<Request> get() = line.sortedWith(ORDER)

    /** What to say back to the [ask] of the one with the key [from]; null for nothing: it was told a moment ago. */
    fun heard(from: String, ask: DoorWord.Ask, now: Long): DoorWord? {
        expire(now)
        // Let in, but that room is over or locked by now: it asks anew.
        if ((answers[from]?.word as? DoorWord.LetIn)?.let { stands(it.room) } == false) answers.remove(from)
        val answer = answers[from]?.word
        if (answer == null && line.none { it.from == from }) {
            val quiet = loud.size >= LOUD_MOST || ask.name.lowercase() in turnedDown
            if (!quiet) loud.addLast(now)
            if (line.size >= MOST) line.remove(line.firstOrNull { it.quiet } ?: line.first())
            val via = ask.via?.let(guest)
            line.add(Request(ask.name, via, elsewhere = ask.via != null && via == null, from, now, quiet))
        }
        // Each word costs a signature here, and goes to every relay.
        if (told[from].let { it != null && now - it < TELL_AGAIN_MS }) return null
        told[from] = now
        return answer ?: DoorWord.Rings
    }

    /** The person's answer to [request], which is over then. False when it was over already. */
    fun answer(request: Request, word: DoorWord, now: Long): Boolean {
        if (!line.remove(request)) return false
        answers[request.from] = Answer(word, now)
        if (word == DoorWord.NotNow) turnedDown[request.name.lowercase()] = now
        // Somebody let in was no noise: the next one is heard too.
        else if (!request.quiet) loud.removeLastOrNull()
        return true
    }

    /** The one with the key [from] gave up. */
    fun gone(from: String) {
        line.removeAll { it.from == from }
    }

    fun expire(now: Long) {
        line.removeAll { now - it.heardAt >= PATIENCE_MS }
        answers.values.removeAll { now - it.at >= PATIENCE_MS }
        told.values.removeAll { now - it >= PATIENCE_MS }
        turnedDown.values.removeAll { now - it >= HOLD_MS }
        while (loud.isNotEmpty() && now - loud.first() >= WINDOW_MS) loud.removeFirst()
    }

    /** The door closes: those who still wait, taken off the line. */
    fun clear(): List<Request> = line.toList().also { line.clear() }

    companion object {
        /** How long a request waits for its answer, on both phones. */
        const val PATIENCE_MS = 120_000L
        const val MOST = 10
        const val LOUD_MOST = 3
        const val WINDOW_MS = 600_000L
        const val HOLD_MS = 600_000L

        /** Less than the asker's phone lets pass before it asks again ([DoorAsk.ASK_AGAIN_MS]). */
        const val TELL_AGAIN_MS = 3_000L

        val ORDER: Comparator<Request> = compareBy<Request> { it.quiet }.thenBy { it.heardAt }
    }
}

/** The Listen together button on a profile: where it leads, and how many are in the room, 0 while there is none. */
data class JoinOffer(val link: String, val people: Int) {
    /** Never the link: a log can be posted in public, and whoever has the link can ask. */
    override fun toString() = "JoinOffer(people=$people)"
}

/**
 * When this phone's door is open, and what the button on the person's own profile leads to: plain Kotlin, tested whole
 * (DoorTest). Always a door, never a room (his words of 14 Dec 2026: rooms "locked by default to public joining, aka
 * discord joining, but let anyone else join with the link"). A locked room has no button, and a guest's profile has its
 * host's door, once the host lets guests' profiles have it.
 */
internal object DoorPlan {
    /**
     * The room this phone is in: [people] with this phone; [showing]: the guests who show what plays on Discord, by name; [door]
     * and [host]: whose it is, as the host says it; [hostAway]: whose host isn't there now, to answer anybody.
     */
    data class Room(
        val hosts: Boolean, val locked: Boolean, val people: Int, val showing: List<String>, val door: Door?, val host: String?,
        val hostAway: Boolean = false,
    ) {
        /** The guest an asker says it came by, as they are called here: only the asker says so, in the link's shorter form. */
        fun guestCalled(via: String): String? = showing.firstOrNull { name -> spoken(name).let { it != null && via in DoorLink.forms(it) } }
    }

    /** [IDLE]: the music stopped, so it closes once nobody waits for an answer. [SHUT]: at once. */
    enum class Stand { OPEN, IDLE, SHUT }

    /** [mine]: what plays goes to the person's own profile, and requests are allowed. [guests]: the host's switch for its guests' profiles. */
    fun stand(mine: Boolean, playing: Boolean, guests: Boolean, room: Room?): Stand = when {
        room != null && (!room.hosts || room.locked) -> Stand.SHUT
        room != null && guests && room.showing.isNotEmpty() -> Stand.OPEN
        !mine -> Stand.SHUT
        playing -> Stand.OPEN
        else -> Stand.IDLE
    }

    /** The button on the person's own profile. [own]: this phone's door while a relay carries its line; [name]: theirs in rooms. */
    fun offer(mine: Boolean, own: Door?, name: String?, room: Room?): JoinOffer? = when {
        !mine || room?.locked == true -> null
        room == null -> own?.let { JoinOffer(DoorLink.of(it, name), people = 0) }
        room.hosts -> own?.let { JoinOffer(DoorLink.of(it, name), room.people) }
        else -> room.door?.takeIf { !room.hostAway }?.let { JoinOffer(DoorLink.of(it, room.host, via = name), room.people) }
    }
}

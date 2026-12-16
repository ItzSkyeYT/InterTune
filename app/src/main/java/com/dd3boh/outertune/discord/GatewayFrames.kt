/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What one message of Discord's gateway says, as far as InterTune reads it: its op, its sequence number and its event's
 * name, and for four kinds of message the few fields that matter. Nothing else of a message is kept, or even built.
 */
data class GatewayMessage(
    val op: Int,
    val seq: Long? = null,
    val type: String? = null,
    /** HELLO: how often to beat, in ms. */
    val heartbeatInterval: Long? = null,
    /** INVALID_SESSION: whether the session can still be resumed. */
    val resumable: Boolean = false,
    /** READY: this session's id. */
    val sessionId: String? = null,
    /** READY: where to resume it, as Discord gave it: DiscordApp.resumeAddress decides whether it is used. */
    val resumeUrl: String? = null,
    /** READY (its sessions) and SESSIONS_REPLACE: the status of each session of the account, by the session's id. */
    val statuses: Map<String, String> = emptyMap(),
)

/**
 * The frames InterTune sends to the gateway, and the reading of what comes back (docs.discord.food, Topics > Gateway
 * Events; Kizzy's and Metrolist's gateways send the same shapes).
 */
object GatewayFrames {
    const val DISPATCH = 0
    const val HEARTBEAT = 1
    const val IDENTIFY = 2
    const val PRESENCE_UPDATE = 3
    const val RESUME = 6
    const val RECONNECT = 7
    const val INVALID_SESSION = 9
    const val HELLO = 10
    const val HEARTBEAT_ACK = 11

    /**
     * LAZY_USER_NOTES, NO_AFFINE_USER_IDS, DEDUPE_USER_OBJECTS and USER_SETTINGS_PROTO: what Discord's own clients ask
     * for to get a smaller READY. Nothing of READY is read but three fields.
     */
    const val CAPABILITIES = 531

    /** Guilds bigger than this come without their offline members: fewer and smaller events. */
    const val LARGE_THRESHOLD = 50

    /** Sent while Discord has not said the session's own status: Discord then gives it the account's (docs.discord.food, Presence). */
    const val UNKNOWN_STATUS = "unknown"

    /**
     * IDENTIFY: the sign-in, and InterTune by its own name, never posing as Discord's apps. The session starts with no
     * activity and a status for Discord to give, and away (afk), so the phone's own Discord app keeps its notifications.
     */
    fun identify(token: String): String = buildJsonObject {
        put("op", IDENTIFY)
        putJsonObject("d") {
            put("token", token)
            put("capabilities", CAPABILITIES)
            putJsonObject("properties") {
                put("os", "Android")
                put("browser", DiscordApp.NAME)
                put("device", "")
            }
            putJsonObject("presence") {
                put("status", UNKNOWN_STATUS)
                put("since", 0)
                putJsonArray("activities") {}
                put("afk", true)
            }
            put("compress", false)
            put("large_threshold", LARGE_THRESHOLD)
        }
    }.toString()

    /** RESUME: the session again, from the last sequence number heard. */
    fun resume(token: String, sessionId: String, seq: Long): String = buildJsonObject {
        put("op", RESUME)
        putJsonObject("d") {
            put("token", token)
            put("session_id", sessionId)
            put("seq", seq)
        }
    }.toString()

    /** HEARTBEAT, with the last sequence number heard, null before any. */
    fun heartbeat(seq: Long?): String = buildJsonObject {
        put("op", HEARTBEAT)
        if (seq == null) put("d", JsonNull) else put("d", seq)
    }.toString()

    /**
     * PRESENCE_UPDATE: [activity] as the session's one activity, none to clear it. The [status] is the one Discord gave
     * this session (GatewayMachine.status): InterTune never picks one. Away (afk), as at IDENTIFY.
     */
    fun presence(activity: PresenceActivity?, status: String): String = buildJsonObject {
        put("op", PRESENCE_UPDATE)
        putJsonObject("d") {
            put("since", 0)
            putJsonArray("activities") { if (activity != null) add(activityJson(activity)) }
            put("status", status)
            put("afk", true)
        }
    }.toString()

    /**
     * [a] as a log line may show it: each button's address cut at its #, after which a door's link holds its key, with
     * which anyone can ask there, and a song's page the song's names. What goes to Discord is [a] itself.
     */
    fun loggable(a: PresenceActivity): PresenceActivity =
        a.copy(buttons = a.buttons.map { b -> if ('#' in b.url) b.copy(url = b.url.substringBefore('#') + "#…") else b })

    private fun activityJson(a: PresenceActivity): JsonObject = buildJsonObject {
        put("name", DiscordApp.NAME)
        // Listening.
        put("type", 2)
        // The member list shows the details, the song, in place of "Listening to InterTune".
        if (a.details != null) put("status_display_type", 2)
        a.details?.let { put("details", it) }
        a.state?.let { put("state", it) }
        val start = a.start
        val end = a.end
        if (start != null || end != null) {
            putJsonObject("timestamps") {
                start?.let { put("start", it) }
                end?.let { put("end", it) }
            }
        }
        val image = a.largeImage
        if (image != null) {
            putJsonObject("assets") {
                put("large_image", image)
                a.largeText?.let { put("large_text", it) }
                a.smallImage?.let { put("small_image", it) }
                a.smallText?.let { put("small_text", it) }
            }
        }
        // The labels others see, and where each leads, in the same order.
        if (a.buttons.isNotEmpty()) {
            putJsonArray("buttons") { a.buttons.forEach { add(it.label) } }
            putJsonObject("metadata") { putJsonArray("button_urls") { a.buttons.forEach { add(it.url) } } }
        }
        a.applicationId?.let { put("application_id", it) }
    }

    /**
     * What [text] says, or null when it is not a message of the gateway. Read in one pass without building it: a READY can
     * run to megabytes for an account in many servers, and only three of its fields are wanted. Other events give their
     * op, sequence number and name alone.
     */
    fun read(text: String): GatewayMessage? = runCatching { Reader(text).message() }.getOrNull()

    private class Malformed : RuntimeException()

    /** The fields of a message's "d" that are wanted, whatever the message: which of them count is decided by its op and name. */
    private class Data(
        val interval: Long? = null,
        val resumable: Boolean = false,
        val sessionId: String? = null,
        val resumeUrl: String? = null,
        val statuses: Map<String, String> = emptyMap(),
    )

    /** A cursor over JSON that reads what it is asked for and steps over the rest, strings and all, without recursion. */
    private class Reader(private val text: String) {
        private var at = 0

        fun message(): GatewayMessage? {
            var op: Int? = null
            var seq: Long? = null
            var type: String? = null
            var payload = Data()
            objectKeys { key ->
                when (key) {
                    "op" -> op = number()?.toIntOrNull()
                    "s" -> seq = number()?.toLongOrNull()
                    "t" -> type = stringOrNull()
                    "d" -> payload = data()
                    else -> skip()
                }
            }
            space()
            if (at != text.length) throw Malformed()
            val code = op ?: return null
            return when {
                code == HELLO -> GatewayMessage(code, seq, type, heartbeatInterval = payload.interval)
                code == INVALID_SESSION -> GatewayMessage(code, seq, type, resumable = payload.resumable)
                code == DISPATCH && type == "READY" ->
                    GatewayMessage(code, seq, type, sessionId = payload.sessionId, resumeUrl = payload.resumeUrl, statuses = payload.statuses)
                code == DISPATCH && type == "SESSIONS_REPLACE" -> GatewayMessage(code, seq, type, statuses = payload.statuses)
                else -> GatewayMessage(code, seq, type)
            }
        }

        private fun data(): Data = when (peek()) {
            '{' -> dataObject()
            // SESSIONS_REPLACE: the account's sessions.
            '[' -> Data(statuses = sessions())
            't', 'f' -> Data(resumable = number() == "true")
            else -> {
                skip()
                Data()
            }
        }

        private fun dataObject(): Data {
            var interval: Long? = null
            var sessionId: String? = null
            var resumeUrl: String? = null
            var statuses: Map<String, String> = emptyMap()
            objectKeys { key ->
                when (key) {
                    "heartbeat_interval" -> interval = number()?.toDoubleOrNull()?.toLong()
                    "session_id" -> sessionId = stringOrNull()
                    "resume_gateway_url" -> resumeUrl = stringOrNull()
                    "sessions" -> statuses = if (peek() == '[') sessions() else {
                        skip()
                        emptyMap()
                    }
                    else -> skip()
                }
            }
            return Data(interval = interval, sessionId = sessionId, resumeUrl = resumeUrl, statuses = statuses)
        }

        /** An array of sessions: each one's id and status, the rest of it stepped over. */
        private fun sessions(): Map<String, String> {
            val found = LinkedHashMap<String, String>()
            arrayItems {
                if (peek() == '{') {
                    var id: String? = null
                    var status: String? = null
                    objectKeys { key ->
                        when (key) {
                            "session_id" -> id = stringOrNull()
                            "status" -> status = stringOrNull()
                            else -> skip()
                        }
                    }
                    val i = id
                    val s = status
                    if (i != null && s != null) found[i] = s
                } else skip()
            }
            return found
        }

        private fun space() {
            while (at < text.length && (text[at] == ' ' || text[at] == '\n' || text[at] == '\r' || text[at] == '\t')) at++
        }

        private fun peek(): Char {
            space()
            if (at >= text.length) throw Malformed()
            return text[at]
        }

        private fun expect(c: Char) {
            if (peek() != c) throw Malformed()
            at++
        }

        private inline fun objectKeys(each: (String) -> Unit) {
            expect('{')
            if (peek() == '}') {
                at++
                return
            }
            while (true) {
                if (peek() != '"') throw Malformed()
                val key = string()
                expect(':')
                each(key)
                when (peek()) {
                    ',' -> at++
                    '}' -> {
                        at++
                        return
                    }
                    else -> throw Malformed()
                }
            }
        }

        private inline fun arrayItems(each: () -> Unit) {
            expect('[')
            if (peek() == ']') {
                at++
                return
            }
            while (true) {
                each()
                when (peek()) {
                    ',' -> at++
                    ']' -> {
                        at++
                        return
                    }
                    else -> throw Malformed()
                }
            }
        }

        /** A string's value; anything else stepped over, as null. */
        private fun stringOrNull(): String? = if (peek() == '"') string() else {
            skip()
            null
        }

        /** A number, true, false or null as it is written; null for a string, an object or an array, stepped over. */
        private fun number(): String? {
            val c = peek()
            if (c == '"' || c == '{' || c == '[') {
                skip()
                return null
            }
            val start = at
            while (at < text.length && text[at] !in ",}] \n\r\t") at++
            if (at == start) throw Malformed()
            return text.substring(start, at)
        }

        private fun string(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (at >= text.length) throw Malformed()
                val c = text[at++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (at >= text.length) throw Malformed()
                        when (val e = text[at++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (at + 4 > text.length) throw Malformed()
                                out.append(text.substring(at, at + 4).toIntOrNull(16)?.toChar() ?: throw Malformed())
                                at += 4
                            }
                            else -> throw Malformed()
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        /** Steps over one value of any kind. */
        private fun skip() {
            when (peek()) {
                '"' -> skipString()
                '{', '[' -> {
                    var depth = 0
                    while (at < text.length) {
                        when (text[at]) {
                            '"' -> {
                                skipString()
                                continue
                            }
                            '{', '[' -> depth++
                            '}', ']' -> if (--depth == 0) {
                                at++
                                return
                            }
                        }
                        at++
                    }
                    throw Malformed()
                }
                else -> number()
            }
        }

        private fun skipString() {
            at++
            while (at < text.length) {
                when (text[at]) {
                    '\\' -> at += 2
                    '"' -> {
                        at++
                        return
                    }
                    else -> at++
                }
            }
            throw Malformed()
        }
    }
}

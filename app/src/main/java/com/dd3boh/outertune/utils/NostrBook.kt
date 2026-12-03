/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.together.NostrEvent
import com.dd3boh.outertune.together.RelayPool
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import java.util.Collections

/**
 * The address book on Nostr relays, for the day every host of it is gone: the same signed addresses.json, published
 * by the project's own Nostr key as an app's replaceable data (kind 30078, d tag "intertune/addresses"), so a relay
 * keeps the newest one only. Asked of the relays Listen together uses (AddressBook's "nostr"), with the book's other
 * hosts.
 *
 * The Nostr key only finds the book among everything a relay holds. The book is believed for the maintainer's own
 * signature inside it (SignedDocument), as from any host: a relay, or whoever took the Nostr key, can serve nothing
 * else. With no project key (none yet: a new identity, his yes first) nothing is asked of Nostr at all.
 */
object NostrBook {
    /** An app's own data, replaceable (NIP-78): one per key and d tag, the newest. */
    const val KIND = 30078
    const val D_TAG = "intertune/addresses"

    /** How long the relays have to hand over what they keep. In the background, with the news check. */
    const val WINDOW_MS = 6_000L

    /** What the relays are asked for: the book's event of [pubkey]. */
    fun filter(pubkey: String): JsonObject = buildJsonObject {
        put("kinds", buildJsonArray { add(JsonPrimitive(KIND)) })
        put("authors", buildJsonArray { add(JsonPrimitive(pubkey)) })
        put("#d", buildJsonArray { add(JsonPrimitive(D_TAG)) })
        put("limit", 4)
    }

    /**
     * Of [events], the newest book to believe: an event of [pubkey], of [KIND] with the d tag [D_TAG], signed by that
     * key, whose content [open] believes (the signed addresses.json). Null when there is none.
     */
    fun newest(events: List<NostrEvent>, pubkey: String, open: (String) -> SignedDocument.Result): SignedDocument.Accepted? =
        events.asSequence()
            .filter { it.pubkey == pubkey && it.kind == KIND && it.tags.any { t -> t.size >= 2 && t[0] == "d" && t[1] == D_TAG } }
            .filter { it.valid() }
            .mapNotNull { open(it.content) as? SignedDocument.Accepted }
            .fold(null as SignedDocument.Accepted?) { best, next -> AddressBook.newer(best, next) }

    /**
     * The newest book on [relays], or null. Nothing is asked without a key ([pubkey] empty) or without relays: no
     * connection is even opened. The relays are given [windowMs] together, then let go.
     */
    suspend fun fetch(
        relays: List<String>,
        pubkey: String,
        open: (String) -> SignedDocument.Result,
        client: () -> WebSocket.Factory = { OkHttpClient() },
        windowMs: Long = WINDOW_MS,
    ): SignedDocument.Accepted? {
        if (pubkey.isEmpty() || relays.isEmpty()) return null
        val events = coroutineScope {
            val found = Collections.synchronizedList(mutableListOf<NostrEvent>())
            val pool = RelayPool(relays, filter(pubkey), client(), this)
            val listening = launch(start = CoroutineStart.UNDISPATCHED) { pool.events.collect { found += it.event } }
            pool.start()
            delay(windowMs)
            pool.stop()
            listening.cancel()
            synchronized(found) { found.toList() }
        }
        return newest(events, pubkey, open)
    }
}

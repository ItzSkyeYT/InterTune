/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * What InterTune says to InterTune for Discord (DiscordAddon): two messages over its service's Messenger, [SHOW] with the
 * song as a short JSON text and [CLEAR] with nothing. The add-on reads the same format (its HandOver.kt), and the sample
 * both sides are tested with is one file, kept the same in both repositories: hand-over.jsonl.
 *
 * A song: "v" is [VERSION]; "title", "artists" and "album" as the profile shows them; "cover" the cover's https address,
 * left out for the person's own files, for which the add-on shows InterTune's logo; "start" and "end" the time bar, by the
 * wall clock in ms; "buttons" up to two, each a "label" and the "url" it opens; "paused", only while the song is paused
 * (no time bar then), the word its pause sign says when pointed at, in the app's language: the add-on puts its own pause
 * sign in the corner of the cover, as it puts its own logo there over a song's cover. What has no value is left out, and
 * a side that meets a name it doesn't know steps over it, so a newer one can add to it.
 */
object AddonWire {
    const val VERSION = 1

    /** The messages, by Message.what. */
    const val SHOW = 1
    const val CLEAR = 2

    /** Where a SHOW's Bundle holds the song's text. */
    const val SONG = "song"

    /** The action of a bind that only wakes the add-on (AddonLine.knock): letting it go takes no song down there. */
    const val KNOCK = "dev.skye.intertune.discord.KNOCK"

    /** The longest address Discord's library takes for a picture (its ActivityAssets: 1 to 300 characters). */
    const val COVER_MAX = 300

    /** [a] as it is handed over. The logo's name stays here: the add-on has its own application, and knows its own logo. */
    fun encode(a: PresenceActivity): String = buildJsonObject {
        put("v", VERSION)
        a.details?.let { put("title", it) }
        a.state?.let { put("artists", it) }
        a.largeText?.let { put("album", it) }
        a.largeImage?.takeIf { it.startsWith("https://") }?.let { put("cover", it) }
        a.start?.let { put("start", it) }
        a.end?.let { put("end", it) }
        if (a.smallImage == DiscordApp.PAUSED_ASSET) put("paused", a.smallText ?: "Paused")
        if (a.buttons.isNotEmpty()) putJsonArray("buttons") {
            a.buttons.forEach { button ->
                addJsonObject {
                    put("label", button.label)
                    put("url", button.url)
                }
            }
        }
    }.toString()
}

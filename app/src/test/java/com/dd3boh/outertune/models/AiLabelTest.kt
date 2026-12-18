/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * YouTube Music's own AI label (AiLabel), read from answers YouTube gave on 18 Dec 2026 to the probe
 * (experiments/features/ai-filter/label-1218): a song of The Velvet Sundown's, labelled, and an ordinary song, not.
 */
class AiLabelTest {

    private val labelled = """{"currentVideoEndpoint":{"watchEndpoint":{"videoId":"eQJ9IWoclhk"}},"playerOverlays":{"playerOverlayRenderer":{"subtitleBadges":[{"musicInlineBadgeRenderer":{"onTap":{"elementsCommand":{"showActionSheetCommand":{"listOption":[{"type":{"componentType":{"model":{"musicInfoPanelDetailsModel":{"infoPanelDetailsViewModel":{"bodyText":{"commandRuns":[{"onTap":{"innertubeCommand":{"urlEndpoint":{"url":"//support.google.com/youtube/answer/15447836?hl=en"}}}}]}}}}}}}]}}}}}]}}}"""
    private val clean = """{"currentVideoEndpoint":{"watchEndpoint":{"videoId":"dQw4w9WgXcQ"}},"playerOverlays":{"playerOverlayRenderer":{}}}"""

    @Test
    fun `YouTube's AI badge reads as labelled, no badge as not, an answer about another song or none as no answer`() {
        assertEquals(true, AiLabel.read(labelled, "eQJ9IWoclhk"))
        assertEquals(false, AiLabel.read(clean, "dQw4w9WgXcQ"))
        assertNull("about another song", AiLabel.read(labelled, "dQw4w9WgXcQ"))
        assertNull(AiLabel.read("not json", "eQJ9IWoclhk"))
        assertNull(AiLabel.read(null, "eQJ9IWoclhk"))
        assertEquals("a badge opening another page is no label", false, AiLabel.read(labelled.replace("15447836", "1234"), "eQJ9IWoclhk"))
        assertEquals("written with https:", true, AiLabel.read(labelled.replace("\"//support", "\"https://support"), "eQJ9IWoclhk"))
    }

    @Test
    fun `it asks as the Android Music app, signed out, in the listener's language`() {
        val body = Json.parseToJsonElement(AiLabel.body("eQJ9IWoclhk", "fr", "FR")).jsonObject
        assertEquals("eQJ9IWoclhk", body["videoId"]!!.jsonPrimitive.content)
        val client = body["context"]!!.jsonObject["client"]!!.jsonObject
        assertEquals("ANDROID_MUSIC", client["clientName"]!!.jsonPrimitive.content)
        assertEquals(AiLabel.CLIENT_VERSION, client["clientVersion"]!!.jsonPrimitive.content)
        assertEquals("fr" to "FR", client["hl"]!!.jsonPrimitive.content to client["gl"]!!.jsonPrimitive.content)
        assertEquals(setOf("videoId", "context"), body.keys)
        val bare = Json.parseToJsonElement(AiLabel.body("x", "", null)).jsonObject["context"]!!.jsonObject["client"]!!.jsonObject
        assertFalse("no language when the app has none", bare.containsKey("hl") || bare.containsKey("gl"))
    }
}

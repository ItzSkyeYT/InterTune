/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.zionhuang.innertube.InnerTube
import com.zionhuang.innertube.models.YouTubeClient
import com.zionhuang.innertube.models.body.BrowseBody
import io.ktor.client.request.HttpRequestBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A browse can be asked as a visitor (InnerTube.browseRequest's anonymous, YouTube.related's), as a search can: no cookie,
 * no Authorization, nobody it is on behalf of, even for somebody signed in who browses as the account. For what is not the
 * account's listening: the related songs of a file on the phone's match (the 0.14 engine's local part). Every other
 * browse is as it was.
 */
class RelatedAsVisitorTest {

    private fun client(signedIn: Boolean) = InnerTube().apply {
        visitorData = "visitor-1"
        if (signedIn) {
            dataSyncId = "channel-1"
            cookie = "SID=one; SAPISID=two"
            useLoginForBrowse = true
        }
    }

    private fun browse(client: InnerTube, anonymous: Boolean) = HttpRequestBuilder().apply {
        with(client) { browseRequest(YouTubeClient.WEB_REMIX, "MPTRt_related", null, null, setLogin = false, anonymous = anonymous) }
    }

    /** Whose request the body says it is, as the client writes it. */
    private fun HttpRequestBuilder.onBehalfOf(): String? = Json {
        explicitNulls = false
        encodeDefaults = true
    }.encodeToJsonElement(BrowseBody.serializer(), body as BrowseBody)
        .jsonObject["context"]!!.jsonObject["user"]!!.jsonObject["onBehalfOfUser"]?.jsonPrimitive?.content

    @Test
    fun `asked as a visitor, a browse names no account even when the app browses as one`() {
        val visitor = browse(client(signedIn = true), anonymous = true)
        assertNull(visitor.headers["cookie"])
        assertNull(visitor.headers["Authorization"])
        assertNull(visitor.onBehalfOf())
        assertEquals("MPTRt_related", (visitor.body as BrowseBody).browseId)
    }

    @Test
    fun `every other browse is as it was`() {
        val account = browse(client(signedIn = true), anonymous = false)
        assertEquals("channel-1", account.onBehalfOf())
        assertTrue(account.headers["Authorization"].orEmpty().startsWith("SAPISIDHASH "))
        assertNull(browse(client(signedIn = false), anonymous = false).onBehalfOf())
    }
}

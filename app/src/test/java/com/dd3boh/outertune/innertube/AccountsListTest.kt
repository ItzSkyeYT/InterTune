/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.innertube

import com.zionhuang.innertube.InnerTube
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.AccountChannel
import com.zionhuang.innertube.models.body.AccountsListBody
import com.zionhuang.innertube.utils.sha1
import io.ktor.client.request.HttpRequestBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The channels of a signed-in Google account, its own and its Brand Accounts', read from YouTube's channel switcher
 * (account/accounts_list) as YouTube.accountChannels reads it. A listener's account has three, and the app used the
 * first, which was empty, with his music on the second (18 Dec 2026).
 *
 * The answer in resources/accounts is written by hand in the shape YouTube's switcher is read in by InnerTubeX
 * (innertubex/, AccountsListResponse), YouTube.js and SimpMusic, with made-up names and ids: no account with several
 * channels was signed in where it was written.
 */
class AccountsListTest {

    private fun fixture(name: String) =
        requireNotNull(javaClass.getResourceAsStream("/accounts/$name")) { "missing fixture $name" }.readBytes().decodeToString()

    private val three by lazy { YouTube.decodeAccountChannels(fixture("accounts-list-three-channels.json")) }

    private val own = "100000000000000000001"
    private val records = "100000000000000000002"
    private val podcasts = "100000000000000000003"

    @Test
    fun `the account's three channels are read, in YouTube's order`() {
        assertEquals(listOf("Ada Lovelace", "Ada Plays Records", "Ada's Podcasts"), three.map { it.name })
        assertEquals(listOf("@adalovelace", "@adaplaysrecords", null), three.map { it.handle })
        // A channel without a handle has its line all the same.
        assertEquals("12 subscribers", three[2].byline)
    }

    @Test
    fun `a Brand Account is named by its page id, the account's own channel by the account's id`() {
        // What the sign-in page keeps of DATASYNC_ID ("<channel>||<account>"), its first part, for each of them.
        assertEquals(listOf(own, records, podcasts), three.map { it.id })
        assertEquals(listOf(null, records, podcasts), three.map { it.pageId })
        // A Brand Account's first part is its page id: the same id either way.
        three.filter { it.pageId != null }.forEach { assertEquals(it.pageId, it.id) }
    }

    @Test
    fun `the one YouTube has in use is marked, and only that one`() {
        assertEquals(listOf(true, false, false), three.map { it.isSelected })
    }

    @Test
    fun `each picture is the largest, and one written without its scheme gets https`() {
        assertEquals("https://yt3.ggpht.com/fixture-own=s88-c-k-c0x00ffffff-no-rj", three[0].thumbnailUrl)
        assertEquals("https://yt3.ggpht.com/fixture-records=s88-c-k-c0x00ffffff-no-rj", three[1].thumbnailUrl)
    }

    @Test
    fun `a channel of another Google account of the same sign-in is left out`() {
        // The app's requests go out as the first account (no X-Goog-AuthUser), and never as Grace's (authuser=1).
        assertFalse(three.any { it.name == "Grace Hopper" })
        assertEquals(3, three.size)
    }

    @Test
    fun `names written as runs read as names written whole`() {
        val runs = YouTube.decodeAccountChannels(menu(item(name = """{"runs":[{"text":"Ada "},{"text":"Plays"}]}""", id = "b||a")))
        assertEquals("Ada Plays", runs.single().name)
        assertEquals("b", runs.single().id)
    }

    @Test
    fun `the switcher's page reads as its menu`() {
        val ownItem = item(name = """{"simpleText":"Own"}""", id = "a||", selected = true)
        val brandItem = item(name = """{"simpleText":"Brand"}""", id = "b||a", pageId = "b")
        val contents = listOf("""{"buttonRenderer":{}}""", "{\"accountItemRenderer\":$ownItem}", "{\"accountItemRenderer\":$brandItem}")
        val page = YouTube.decodeAccountChannels(
            "{\"actions\":[{\"updateChannelSwitcherPageAction\":{\"page\":{\"channelSwitcherPageRenderer\":{\"contents\":[" +
                contents.joinToString(",") + "]}}}}]}"
        )
        assertEquals(listOf("Own", "Brand"), page.map { it.name })
        assertEquals(listOf("a", "b"), page.map { it.id })
        assertEquals(listOf(true, false), page.map { it.isSelected })
    }

    @Test
    fun `a channel that cannot be used, one with nothing to call it and one listed twice are not offered`() {
        val channels = YouTube.decodeAccountChannels(
            menu(
                item(name = """{"simpleText":"Own"}""", id = "a||"),
                item(name = """{"simpleText":"Shut"}""", id = "c||a", disabled = true),
                item(name = null, id = "d||a"),
                item(name = """{"simpleText":"Own again"}""", id = "a||"),
            )
        )
        assertEquals(listOf("Own"), channels.map { it.name })
    }

    @Test
    fun `a Brand Account without a sync id is named by its page id, the account's own without either by nobody`() {
        val channels = YouTube.decodeAccountChannels(
            menu(item(name = """{"simpleText":"Own"}""", id = null), item(name = """{"simpleText":"Brand"}""", id = null, pageId = "b"))
        )
        assertEquals(listOf("", "b"), channels.map { it.id })
    }

    @Test
    fun `an answer with no channel in it is none`() {
        for (answer in listOf(
            "{}",
            """{"actions":[]}""",
            """{"actions":[{}, {"unknownAction":{}}, {"getMultiPageMenuAction":{}}, {"updateChannelSwitcherPageAction":{}}]}""",
            """{"actions":[{"getMultiPageMenuAction":{"menu":{"multiPageMenuRenderer":{"sections":[{"accountSectionListRenderer":{}}]}}}}]}""",
        )) {
            assertEquals(answer, emptyList<AccountChannel>(), YouTube.decodeAccountChannels(answer))
        }
    }

    // What is sent

    private fun client(cookie: String?) = InnerTube().apply {
        visitorData = "visitor-1"
        dataSyncId = records
        this.cookie = cookie
    }

    private fun request(client: InnerTube) = HttpRequestBuilder().apply { with(client) { accountsListRequest() } }

    @Test
    fun `the list is asked of YouTube's own site, signed in, with the hash made for that site`() {
        val request = request(client("SID=one; SAPISID=two"))
        val url = request.url.build()
        assertEquals("https", url.protocol.name)
        assertEquals("www.youtube.com", url.host)
        assertEquals("/youtubei/v1/account/accounts_list", url.encodedPath)
        assertEquals("https://www.youtube.com", request.headers["X-Origin"])
        assertEquals("https://www.youtube.com", request.headers["Origin"])
        assertEquals("0", request.headers["X-Goog-AuthUser"])
        assertEquals("SID=one; SAPISID=two", request.headers["cookie"])
        // SAPISIDHASH <time>_<sha1 of "<time> <SAPISID> <origin>">: made for www.youtube.com, not YouTube Music.
        val authorization = request.headers["Authorization"].orEmpty()
        val (time, hash) = Regex("""^SAPISIDHASH (\d+)_([0-9a-f]+) """).find(authorization)!!.destructured
        assertEquals(sha1("$time two https://www.youtube.com"), hash)
    }

    @Test
    fun `the list names nobody it is asked on behalf of, so every channel is in it`() {
        val body = request(client("SID=one; SAPISID=two")).body as AccountsListBody
        val sent = Json { explicitNulls = false; encodeDefaults = true }.encodeToJsonElement(AccountsListBody.serializer(), body).jsonObject
        assertNull(sent["context"]!!.jsonObject["user"]!!.jsonObject["onBehalfOfUser"])
        assertEquals("ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER", sent["requestType"]!!.jsonPrimitive.content)
        assertEquals("SWITCHING_USERS_FULL", sent["callCircumstance"]!!.jsonPrimitive.content)
        assertEquals("WEB", sent["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]!!.jsonPrimitive.content)
    }

    @Test
    fun `signed out, nothing is asked`() {
        assertFalse(client(null).signedIn)
        assertFalse(client("YSC=abc; VISITOR_INFO1_LIVE=def").signedIn)
        assertTrue(client("SID=one; SAPISID=two").signedIn)
        val youTube = File("../innertube/src/main/java/com/zionhuang/innertube/YouTube.kt").readText()
        assertTrue("if (!innerTube.signedIn) return@runCatchingCancellable emptyList()" in youTube)
    }

    @Test
    fun `a channel is used the way the app already names an account, never by a header of its own`() {
        // The picked channel's id goes where the sign-in page's DATASYNC_ID went, and every request names it as
        // context.user.onBehalfOfUser (InnerTube.accountId), as upstream's "Pass dataSyncId to context to handle
        // brand accounts" (4ec6f6c74) set up. No X-Goog-PageId: nothing reads a page id on its own.
        val inner = File("../innertube/src/main/java/com/zionhuang/innertube/InnerTube.kt").readText()
        assertFalse("X-Goog-PageId" in inner)
        val client = File("../innertube/src/main/java/com/zionhuang/innertube/models/YouTubeClient.kt").readText()
        assertTrue("onBehalfOfUser = if (loginSupported) dataSyncId else null" in client)
    }

    /** A switcher's menu holding [items], one Google account's. */
    private fun menu(vararg items: String): String {
        val contents = items.joinToString(",") { "{\"accountItem\":$it}" }
        return "{\"actions\":[{\"getMultiPageMenuAction\":{\"menu\":{\"multiPageMenuRenderer\":{\"sections\":[" +
            "{\"accountSectionListRenderer\":{\"contents\":[{\"accountItemSectionRenderer\":{\"contents\":[" +
            contents +
            "]}}]}}]}}}}]}"
    }

    /** One channel as the switcher writes it: [id] is its DATASYNC_ID token, whole. */
    private fun item(name: String?, id: String?, pageId: String? = null, selected: Boolean = false, disabled: Boolean = false): String {
        val signIn = "https://www.youtube.com/signin?action_handle_signin=true&authuser=0" + (pageId?.let { "&pageid=$it" } ?: "")
        val tokens = listOfNotNull(
            "{\"accountSigninToken\":{\"signinUrl\":\"$signIn\"}}",
            id?.let { "{\"datasyncIdToken\":{\"datasyncIdToken\":\"$it\"}}" },
            pageId?.let { "{\"pageIdToken\":{\"pageId\":\"$it\"}}" },
        )
        val fields = listOfNotNull(
            name?.let { "\"accountName\":$it" },
            "\"isSelected\":$selected",
            "\"isDisabled\":$disabled",
            "\"serviceEndpoint\":{\"selectActiveIdentityEndpoint\":{\"supportedTokens\":[" + tokens.joinToString(",") + "]}}",
        )
        return "{" + fields.joinToString(",") + "}"
    }
}

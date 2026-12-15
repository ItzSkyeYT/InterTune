/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.utils.PageFilter
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Discord sign-in page's rules (DiscordLoginPage, PageFilter.forDiscord): which pages mean signed in, the sign-in as
 * the page hands it back, and what the page may load.
 */
class DiscordLoginPageTest {

    private val token = listOf("MTIzNDU2Nzg5MDEyMzQ1Njc4", "GhIjKl", "abcdefghijklmnopqrstuvwxyz0123456789AB").joinToString(".")

    @Test
    fun `Discord's app means signed in, its sign-in steps do not`() {
        for (url in listOf("https://discord.com/channels/@me", "https://discord.com/app", "https://discord.com/channels/1234/5678", "https://discord.com/app/", "https://ptb.discord.com/channels/@me")) {
            assertTrue(url, DiscordLoginPage.signedInPage(url))
        }
        for (url in listOf(
            "https://discord.com/login", "https://discord.com/register", "https://discord.com/verify", "https://discord.com/",
            "https://discord.com/application", "http://discord.com/channels/@me", "https://discord.com.evil.example/channels/@me",
            "https://evil.example/discord.com/app", "https://discord.com:8443/app", "about:blank", "", null,
        )) {
            assertFalse("$url", DiscordLoginPage.signedInPage(url))
        }
        assertTrue(DiscordLoginPage.isDiscordPage(DiscordLoginPage.ADDRESS))
        assertFalse("a link off Discord is followed", DiscordLoginPage.isDiscordPage("https://support.example.com/"))
        assertFalse(DiscordLoginPage.isDiscordPage("intent://discord#Intent;end"))
    }

    @Test
    fun `the sign-in comes out of the page's answer, quoted once or twice`() {
        // Discord keeps it as a JSON string, and evaluateJavascript hands back the stored string as JSON again.
        val stored = "\"$token\""
        assertEquals(token, DiscordLoginPage.tokenFrom(JsonPrimitive(stored).toString()))
        assertEquals(token, DiscordLoginPage.tokenFrom(JsonPrimitive(token).toString()))
        val older = "mfa.abcdefghijklmnopqrstuvwxyz0123456789_-ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        assertEquals(older, DiscordLoginPage.tokenFrom(JsonPrimitive("\"$older\"").toString()))
    }

    @Test
    fun `no answer, an empty one and junk are refused`() {
        for (answer in listOf(
            null, "", " ", "null", "\"\"", "\"\\\"\\\"\"", "{}", "[]", "42", "true", "\"hello world\"", "\"<script>alert(1)</script>\"",
            "\"a.b\"", JsonPrimitive("$token\nmore").toString(), JsonPrimitive("$token\" onload=\"x").toString(), "\"${token}", "not json",
        )) {
            assertNull("$answer", DiscordLoginPage.tokenFrom(answer))
        }
    }

    @Test
    fun `the script reads the page's storage through a new frame and calls nothing of the app`() {
        val script = DiscordLoginPage.READ_SCRIPT
        assertTrue("createElement('iframe')" in script)
        assertTrue("localStorage.getItem('token')" in script)
        assertTrue("frame.remove()" in script)
        assertFalse("Android." in script)
    }

    @Test
    fun `the page loads Discord's hosts and its two checks, and nothing of Discord's counting`() {
        for ((host, path) in listOf(
            "discord.com" to "/login", "discord.com" to "/assets/app.js", "cdn.discordapp.com" to "/avatars/1/a.png",
            "media.discordapp.net" to "/x", "discord.gg" to "/invite", "hcaptcha.com" to "/1/api.js", "newassets.hcaptcha.com" to "/captcha/v1",
            "challenges.cloudflare.com" to "/turnstile/v0/api.js", "discord.com" to "/api/v9/auth/login", "discord.com" to "/api/v9/scienceless",
        )) {
            assertTrue("$host$path", PageFilter.discordAllows("https", host, path))
        }
        for ((scheme, host, path) in listOf(
            Triple("https", "discord.com", "/api/v9/science"), Triple("https", "discord.com", "/api/science"),
            Triple("https", "discord.com", "/api/v10/science"), Triple("https", "discord.com", "/error-reporting-proxy/web"),
            Triple("https", "www.google-analytics.com", "/collect"), Triple("https", "evildiscord.com", "/"),
            Triple("https", "discord.com.evil.example", "/login"), Triple("http", "discord.com", "/login"),
            Triple("https", null, "/"), Triple(null, "discord.com", "/login"),
        )) {
            assertFalse("$scheme://$host$path", PageFilter.discordAllows(scheme, host, path))
        }
        // What is not the web goes through, as on the Last.fm page.
        assertTrue(PageFilter.discordAllows("data", null, null))
        assertTrue(PageFilter.discordAllows("blob", "discord.com", "/x"))
    }

    @Test
    fun `Motorola's web view gets Chrome's own agent`() {
        assertEquals(
            "Mozilla/5.0 (Linux; Android 14; moto g54 5G) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36",
            DiscordLoginPage.plainChrome(
                "Mozilla/5.0 (Linux; Android 14; moto g54 5G; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36",
            ),
        )
    }

    @Test
    fun `the page is given the height of the screen, without which Discord's is white`() {
        val screen = java.io.File("src/main/java/com/dd3boh/outertune/ui/screens/DiscordLoginScreen.kt").readText()
        assertTrue("layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)" in screen)
    }
}

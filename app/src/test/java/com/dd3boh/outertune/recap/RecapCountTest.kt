/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Recap opened" is counted as a banner's first opening is: a bare number on the dashboard. The
 * sending itself (PollChecker) runs on org.json and the network, which the JVM tests stub, so its
 * rules are read from the source, as ReleasedFlagsTest reads the flags.
 */
class RecapCountTest {
    private val pollChecker = File("src/main/java/com/dd3boh/outertune/utils/PollChecker.kt").readText()

    /** The body of the function [name] in PollChecker, up to the next one. */
    private fun body(name: String): String {
        val start = pollChecker.indexOf("fun $name(")
        assertTrue("PollChecker has no $name", start >= 0)
        val next = Regex("""\n    (suspend |private |internal )*fun """).find(pollChecker, start + 1)?.range?.first ?: pollChecker.length
        return pollChecker.substring(start, next)
    }

    @Test
    fun `the count carries the four fields of a banner's first opening, and no id`() {
        val data = RecapCount.data(2026, "0.13")
        assertEquals(listOf("poll", "poll_id", "type", "version"), data.keys.toList())
        assertEquals("InterTune Recap 2026", data["poll"])
        assertEquals("recap-2026", data["poll_id"])
        assertEquals("recap", data["type"])
        assertFalse("id" in data)
    }

    @Test
    fun `it is sent as a banner's opening is, once per install, and only with Count this install on`() {
        val recap = body("recapOpened")
        val banner = body("viewed")
        // The same event, written down first through the same record of what was opened.
        assertTrue("Polls.UMAMI_VIEW_EVENT" in recap && "Polls.UMAMI_VIEW_EVENT" in banner)
        assertTrue("firstOpening(RecapCount.id(year))" in recap)
        assertTrue("firstOpening(id)" in banner)
        // Only for someone who said yes to being counted (29 Nov 2026; for everyone from 24 Oct until then), asked
        // before anything is written down: a no records nothing, and a later yes counts the next opening.
        val asked = recap.indexOf("if (!context.dataStore.get(UsageCountEnabledKey, false)) return@withContext")
        assertTrue("the Recap's count does not ask for Count this install", asked >= 0)
        assertTrue("asked after something was written", asked < recap.indexOf("firstOpening(RecapCount.id(year))"))
        // Neither news nor questions stands for that yes.
        assertFalse("the Recap's count asks for news", "AnnouncementsEnabledKey" in recap || "PollsEnabledKey" in recap)
        // Not in a build without the maintainer's keys.
        assertTrue("Polls.isConfigured" in recap)
        // Nothing but RecapCount's fields: no install's name, as the usage count sends.
        assertFalse(".put(\"id\"" in recap)
        assertTrue("RecapCount.data(year, BuildConfig.VERSION_NAME)" in recap)
    }

    @Test
    fun `the same send as every other event, with the fixed User-Agent and no id`() {
        val send = body("send")
        assertTrue(".header(\"User-Agent\", USER_AGENT)" in send)
        assertFalse(".put(\"id\"" in send)
        // InterTune's own counter since 14 Nov 2026, with Umami's way of sending (the count and the polls alike).
        assertTrue("\${Polls.COUNT_URL}/api/send" in send)
    }
}

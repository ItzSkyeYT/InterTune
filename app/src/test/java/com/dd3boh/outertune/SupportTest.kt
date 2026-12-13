/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * About > Support InterTune: donations go through InterTune's Ko-fi (8 Nov 2026), crypto through a
 * direct message on the Discord server; no wallet address of any kind is written into the app.
 */
class SupportTest {

    @Test
    fun `About has the row, the note opens the Discord server, and its words are in English and French`() {
        val about = File("src/main/java/com/dd3boh/outertune/ui/screens/settings/AboutScreen.kt").readText()
        assertTrue(about.contains("R.string.support_title"))
        val dialog = File("src/main/java/com/dd3boh/outertune/ui/dialog/SupportDialog.kt").readText()
        // The ways to give and the community where the signed address book says (AddressBook), today's until one does.
        assertTrue(dialog.contains("book.donate.forEachIndexed { i, way ->"))
        assertTrue(dialog.contains("uriHandler.openUri(way.url)"))
        assertTrue(dialog.contains("book.community.forEach { place ->"))
        assertTrue(dialog.contains("uriHandler.openUri(place.url)"))
        val today = com.dd3boh.outertune.utils.AddressBook.current
        // Ko-fi first, the big button, then GitHub Sponsors beside it (his ask of 21 Nov 2026), on his own account's page.
        assertEquals(listOf("https://ko-fi.com/intertune", "https://github.com/sponsors/ItzSkyeYT"), today.donate.map { it.url })
        assertEquals(listOf("Ko-fi", "GitHub Sponsors"), today.donate.map { it.name })
        assertEquals(listOf("https://discord.gg/68jmqhMjXk", "https://www.instagram.com/intertune.official/"), today.community.map { it.url })
        // Each in the app's own words while it is the one it is today.
        assertTrue(dialog.contains("AddressBook.isNamed(way, AddressBook.KO_FI) -> stringResource(R.string.support_kofi)"))
        assertTrue(dialog.contains("AddressBook.isNamed(way, AddressBook.GITHUB_SPONSORS) -> stringResource(R.string.support_github)"))
        assertTrue(dialog.contains("AddressBook.isNamed(place, AddressBook.DISCORD)) stringResource(R.string.support_discord)"))
        for (path in listOf("src/main/res/values/strings-ot.xml", "src/main/res/values-fr/strings-ot.xml")) {
            val strings = File(path).readText()
            for (name in listOf("support_title", "support_text", "support_discord", "support_kofi", "support_github", "support_thanks")) {
                assertTrue("$name missing from $path", strings.contains("name=\"$name\""))
            }
            val text = Regex("""name="support_text">([^<]*)<""").find(strings)!!.groupValues[1]
            assertTrue("$path: the note names Ko-fi", "Ko-fi" in text)
            assertTrue("$path: and GitHub Sponsors", "GitHub Sponsors" in text)
            assertTrue("$path: and Discord, for crypto", "Discord" in text && "crypto" in text)
        }
        assertFalse("no donor's name is written into the app", File("src/main/java/com/dd3boh/outertune/constants/Links.kt").readText().contains("SUPPORTERS"))
    }

    @Test
    fun `each one who gave has a line of their own under the thanks`() {
        val dialog = File("src/main/java/com/dd3boh/outertune/ui/dialog/SupportDialog.kt").readText()
        assertTrue(dialog.contains("donors.forEach"))
        assertTrue("the names come from the README", dialog.contains("Donors.refresh(context)"))
        assertFalse("the names are a list, not one line", dialog.contains("joinToString"))
        assertTrue("a long list scrolls inside the note", dialog.contains("verticalScroll"))
        for (path in listOf("src/main/res/values/strings-ot.xml", "src/main/res/values-fr/strings-ot.xml")) {
            val thanks = Regex("""name="support_thanks">([^<]*)<""").find(File(path).readText())!!.groupValues[1]
            assertFalse("$path: the names go below the thanks, not inside it", thanks.contains("%1"))
            assertTrue("$path: the thanks leads into the list", thanks.trimEnd().endsWith(":"))
        }
    }

    @Test
    fun `no wallet address is written into the app`() {
        for (path in listOf("constants/Links.kt", "utils/AddressBook.kt")) {
            val links = File("src/main/java/com/dd3boh/outertune/$path").readText()
            assertFalse(path, Regex("""\bbc1[a-z0-9]{20,}|\b[13][a-km-zA-HJ-NP-Z1-9]{25,34}\b""").containsMatchIn(links))
        }
    }
}

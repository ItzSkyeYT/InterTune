/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Whose InterTune for Discord is (DiscordAddon): an app of its name counts only with a certificate of the list, and
 * nothing is said to one before that is known. The check on a real phone, with a copy signed by somebody else, is the
 * emulator's (experiments/features/discord-presence/addon).
 */
class DiscordAddonTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private val ours = DiscordAddon.CERTIFICATES.first()

    /** A certificate of somebody else's, one letter away from ours. */
    private val theirs = (if (ours.first() == '0') "1" else "0") + ours.drop(1)

    @Test
    fun `an app of its name counts only with a certificate of the list`() {
        assertEquals("not installed", AddonStanding.MISSING, DiscordAddon.standing(null as Set<String>?))
        assertEquals(AddonStanding.READY, DiscordAddon.standing(setOf(ours)))
        assertEquals("signed by somebody else", AddonStanding.NOT_OURS, DiscordAddon.standing(setOf(theirs)))
        assertEquals("a certificate that can't be read", AddonStanding.NOT_OURS, DiscordAddon.standing(emptySet()))
        // A key changed along the way keeps its past: ours in it proves whoever signs now had ours.
        assertEquals(AddonStanding.READY, DiscordAddon.standing(setOf(theirs, ours)))
    }

    @Test
    fun `put to sleep by the phone, it is ours still, and somebody else's is never more than that`() {
        assertEquals(AddonStanding.ASLEEP, DiscordAddon.standing(setOf(ours), asleep = true))
        assertEquals(AddonStanding.NOT_OURS, DiscordAddon.standing(setOf(theirs), asleep = true))
        assertEquals(AddonStanding.MISSING, DiscordAddon.standing(null as Set<String>?, asleep = true))
        assertEquals("what may be handed a song", setOf(AddonStanding.READY, AddonStanding.ASLEEP), AddonStanding.entries.filter { it.ours }.toSet())
    }

    @Test
    fun `its sleep is heard where the phone says so, and read again where it doesn't`() {
        val addon = File(sources, "discord/DiscordAddon.kt").readText()
        for (change in listOf("ADDED", "REPLACED", "REMOVED", "CHANGED")) assertTrue(change, "addAction(Intent.ACTION_PACKAGE_$change)" in addon)
        assertTrue("COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED" in addon)
        // The card reads it again each time it is seen, as on the way back from opening the add-on; the service at each bind.
        val card = File(sources, "ui/screens/settings/fragments/DiscordFrag.kt").readText()
        assertTrue("DiscordAddon.standings(context) }.collectAsStateWithLifecycle(" in card)
        assertTrue("DiscordAddon.standing(context)" in File(sources, "discord/AddonLine.kt").readText().substringAfter("fun bind() {").substringBefore("\n    }"))
    }

    @Test
    fun `the list is short, and written as the phone's certificates are read`() {
        // BuiltInKeys.signingCerts: SHA-256, small letters, nothing between them. In another form nothing would ever match.
        assertTrue(DiscordAddon.CERTIFICATES.isNotEmpty())
        for (certificate in DiscordAddon.CERTIFICATES) assertTrue(certificate, Regex("[0-9a-f]{64}").matches(certificate))
    }

    @Test
    fun `nothing is bound or said before the check`() {
        val line = File(sources, "discord/AddonLine.kt").readText()
        val bind = line.substringAfter("fun bind() {").substringBefore("\n    }")
        val check = bind.indexOf("if (!DiscordAddon.standing(context).ours) return")
        assertTrue("bound before it is known to be ours: $bind", check >= 0 && check < bind.indexOf("bindService("))
        val connected = line.substringAfter("private inner class Connection").substringAfter("override fun onServiceConnected(").substringBefore("\n        }")
        val again = connected.indexOf("!DiscordAddon.standing(context).ours")
        assertTrue("spoken to before it is checked again: $connected", again >= 0 && again < connected.indexOf("service = Messenger(binder)"))
        // Bound by its own name, never by what it answers to, and in this one place of the app. The knock that wakes it goes
        // only where the line is there already, checked, and says nothing.
        assertTrue("setComponent(DiscordAddon.component)" in bind)
        val send = line.substringAfter("fun send(activity: PresenceActivity?): Boolean {").substringBefore("\n    }")
        assertTrue(send, send.indexOf("val service = connection?.service ?: return false") in 0 until send.indexOf("knock()"))
        val knock = line.substringAfter("private fun knock() {").substringBefore("\n    }")
        assertTrue(knock, "setComponent(DiscordAddon.component)" in knock && "override fun onServiceConnected(name: ComponentName, binder: IBinder) = Unit" in knock)
        assertEquals("bound in two places, both above", 2, Regex("""context\.bindService\(""").findAll(line).count())
        val binders = sources.walkTopDown().filter { it.extension == "kt" && "DiscordAddon.component" in it.readText() }.map { it.name }.toList()
        assertEquals(listOf("AddonLine.kt"), binders)
    }

    @Test
    fun `the app names the add-on's package, without which Android 11 and later show it nothing of it`() {
        // In the main manifest, so that the debug app and his Preview both have it.
        val queries = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("queries")
        val packages = (0 until queries.length).flatMap { i ->
            val named = (queries.item(i) as Element).getElementsByTagName("package")
            (0 until named.length).map { (named.item(it) as Element).getAttribute("android:name") }
        }
        assertTrue(packages.toString(), DiscordAddon.PACKAGE in packages)
        for (part in listOf(DiscordAddon.SERVICE, DiscordAddon.SCREEN)) assertTrue(part, part.startsWith(DiscordAddon.PACKAGE + "."))
    }

    @Test
    fun `the add-on is woken before each message, by a bind of its own that takes nothing down`() {
        // The add-on's side of the same word: PresenceService.onUnbind lets a KNOCK go without clearing the song.
        assertEquals("dev.skye.intertune.discord.KNOCK", AddonWire.KNOCK)
        val line = File(sources, "discord/AddonLine.kt").readText()
        val send = line.substringAfter("fun send(activity: PresenceActivity?): Boolean {").substringBefore("\n    }")
        assertTrue(send, "knock()" in send && send.indexOf("knock()") < send.indexOf("service.send(message)"))
        val knock = line.substringAfter("private fun knock() {").substringBefore("\n    }")
        assertTrue("an intent of its own each time", "setData(\"knock:${'$'}{++knocks}\".toUri())" in knock)
        assertTrue("let go again", "postDelayed(letGo, KNOCK_MS)" in knock)
    }
}

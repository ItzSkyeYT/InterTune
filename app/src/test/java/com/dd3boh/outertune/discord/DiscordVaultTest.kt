/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The Discord sign-in kept on the phone (DiscordVault), with a stand-in for the Keystore: a key of its own per "phone",
 * so a file from another phone cannot be opened, as it cannot with the Keystore.
 */
class DiscordVaultTest {

    @get:Rule
    val temp = TemporaryFolder()

    private class FakeSealer(var phone: Int = 1) : Sealer {
        var forgotten = 0
        override fun seal(plain: ByteArray): ByteArray = byteArrayOf(phone.toByte()) + plain.map { (it.toInt() xor 0x5A).toByte() }
        override fun open(sealed: ByteArray): ByteArray? =
            if (sealed.isEmpty() || sealed[0] != phone.toByte()) null
            else sealed.drop(1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun forget() {
            forgotten++
        }
    }

    private val token = listOf("MTIzNDU2Nzg5MDEyMzQ1Njc4", "GhIjKl", "abcdefghijklmnopqrstuvwxyz0123456789AB").joinToString(".")

    @Test
    fun `a sign-in kept is read back, and its file holds it sealed`() {
        val sealer = FakeSealer()
        val folder = File(temp.root, "discord")
        val vault = DiscordVault(folder, sealer)
        assertNull(vault.read())
        vault.keep(token, "Ada")
        val read = vault.read()!!
        assertEquals(token, read.token)
        assertEquals("Ada", read.name)
        val bytes = File(folder, DiscordVault.ACCOUNT).readBytes()
        assertFalse("the sign-in is in the file as it is", token in String(bytes, Charsets.ISO_8859_1))
        // Its text never shows the token, should a line ever log it.
        assertFalse(token in read.toString())
        // Kept again for another account: the new one.
        vault.keep("$token-2", "Grace")
        assertEquals("Grace", vault.read()!!.name)
    }

    @Test
    fun `another phone's file is signed out, and deleted`() {
        val sealer = FakeSealer(phone = 1)
        val folder = File(temp.root, "discord")
        DiscordVault(folder, sealer).keep(token, "Ada")
        // The file copied to another phone, whose Keystore has another key.
        val elsewhere = FakeSealer(phone = 2)
        val vault = DiscordVault(folder, elsewhere)
        assertNull(vault.read())
        assertFalse(File(folder, DiscordVault.ACCOUNT).exists())
        assertEquals(1, elsewhere.forgotten)
        // A file that is not a sign-in at all, likewise.
        File(folder, DiscordVault.ACCOUNT).writeBytes(byteArrayOf(2, 1, 2, 3))
        assertNull(vault.read())
        assertFalse(File(folder, DiscordVault.ACCOUNT).exists())
    }

    @Test
    fun `forget deletes the file and the key`() {
        val sealer = FakeSealer()
        val folder = File(temp.root, "discord")
        val vault = DiscordVault(folder, sealer)
        vault.keep(token, "Ada")
        vault.forget()
        assertFalse(File(folder, DiscordVault.ACCOUNT).exists())
        assertEquals(1, sealer.forgotten)
        assertNull(vault.read())
    }

    @Test
    fun `Discord's refusal is marked, without the sign-in, until the next one`() {
        val vault = DiscordVault(File(temp.root, "discord"), FakeSealer())
        vault.keep(token, "Ada")
        vault.markRefused()
        assertTrue(vault.refused())
        assertNull(vault.read())
        val mark = File(File(temp.root, "discord"), DiscordVault.REFUSED)
        assertArrayEquals("the mark holds nothing", ByteArray(0), mark.readBytes())
        vault.keep(token, "Ada")
        assertFalse(vault.refused())
        vault.markRefused()
        vault.clearRefused()
        assertFalse(vault.refused())
    }

    @Test
    fun `nothing is written beside the vault's own folder, the settings least of all`() {
        val root = temp.root
        val vault = DiscordVault(File(root, "discord"), FakeSealer())
        vault.keep(token, "Ada")
        vault.read()
        vault.markRefused()
        vault.keep(token, "Ada")
        val written = root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).path }.toSet()
        assertEquals(setOf("discord/account"), written)
    }
}

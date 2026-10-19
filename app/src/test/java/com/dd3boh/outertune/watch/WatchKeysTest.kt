/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.Keys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The watches a phone paired with, kept in a file and read back as they were. */
class WatchKeysTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun watch(n: Int) = KeptPairing(
        own = Keys.newPair(),
        peerKey = Keys.newPair().public.encoded,
        peerDevice = "Pixel Watch $n",
        address = "AA:BB:CC:DD:EE:0$n",
        pairedAt = 1_000L * n,
    )

    @Test
    fun `four watches are kept and read back by a phone that starts again`() {
        val file = File(folder.root, "watch-link/watches.bin")
        val watches = (1..4).map(::watch)
        val keys = WatchKeys(file)
        watches.forEach(keys::put)
        val again = WatchKeys(file)
        assertEquals(watches.map { it.peerDevice }, again.all().map { it.peerDevice })
        for (watch in watches) {
            val found = again.find(watch.peerKeyId)!!
            assertArrayEquals(watch.own.private.encoded, found.own.private.encoded)
            assertEquals(watch.address, found.address)
        }
    }

    @Test
    fun `forgetting a watch removes it and only it`() {
        val file = File(folder.root, "watches.bin")
        val keys = WatchKeys(file)
        val watches = (1..3).map(::watch)
        watches.forEach(keys::put)
        val gone = keys.remove(watches[1].peerKeyId)
        assertEquals("Pixel Watch 2", gone?.peerDevice)
        assertNull(keys.find(watches[1].peerKeyId))
        assertEquals(listOf("Pixel Watch 1", "Pixel Watch 3"), WatchKeys(file).all().map { it.peerDevice })
        assertNull(keys.remove(watches[1].peerKeyId))
    }

    @Test
    fun `a fifth watch makes the oldest go, and a watch paired again replaces itself`() {
        val keys = WatchKeys(File(folder.root, "watches.bin"))
        val watches = (1..5).map(::watch)
        watches.forEach(keys::put)
        assertEquals(WatchKeys.MOST, keys.all().size)
        assertNull(keys.find(watches[0].peerKeyId))
        keys.put(KeptPairing(watches[4].own, watches[4].peerKey, "Pixel Watch 5, again", pairedAt = 9_000))
        assertEquals(WatchKeys.MOST, keys.all().size)
        assertEquals("Pixel Watch 5, again", keys.find(watches[4].peerKeyId)?.peerDevice)
    }

    @Test
    fun `a watch that pairs again replaces its old keys, and keeps its association`() {
        val keys = WatchKeys(File(folder.root, "watches.bin"))
        val first = watch(1)
        keys.put(first)
        keys.update(first.peerKeyId) { it.copy(associationId = 7) }
        // The same watch, by its address, with new keys after it forgot the phone.
        val again = KeptPairing(Keys.newPair(), Keys.newPair().public.encoded, "Pixel Watch 1", first.address, pairedAt = 5_000)
        keys.put(again)
        assertEquals(1, keys.all().size)
        assertNull(keys.find(first.peerKeyId))
        assertEquals(7, keys.find(again.peerKeyId)?.associationId)
    }

    @Test
    fun `the association's id is kept with its watch`() {
        val keys = WatchKeys(File(folder.root, "watches.bin"))
        val watch = watch(1)
        keys.put(watch)
        keys.update(watch.peerKeyId) { it.copy(associationId = 42) }
        assertEquals(42, WatchKeys(File(folder.root, "watches.bin")).find(watch.peerKeyId)?.associationId)
    }

    @Test
    fun `a file that cannot be read is set aside, not written over`() {
        val file = File(folder.root, "watches.bin")
        file.writeBytes(byteArrayOf(8, 9, 10))
        assertTrue(WatchKeys(file).all().isEmpty())
        assertTrue(File(folder.root, "watches.bin.unreadable").isFile)
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

/** The keys a pairing makes, written to a file and read back as they were. */
class KeysTest {

    @Test
    fun `a P-256 public key is 91 bytes, and reads back as itself`() {
        val pair = Keys.newPair()
        val bytes = pair.public.encoded
        assertEquals(Keys.PUBLIC_KEY_BYTES, bytes.size)
        assertArrayEquals(bytes, Keys.publicKey(bytes).encoded)
        assertArrayEquals(pair.private.encoded, Keys.privateKey(pair.private.encoded).encoded)
    }

    @Test
    fun `a key id is the first eight bytes of the key's hash, the same every time`() {
        val bytes = Keys.newPair().public.encoded
        assertEquals(Keys.KEY_ID_BYTES, Keys.id(bytes).size)
        assertArrayEquals(Keys.id(bytes), Keys.id(bytes.copyOf()))
        assertArrayEquals(Keys.sha256(bytes).copyOf(8), Keys.id(bytes))
    }

    @Test
    fun `a key of another curve, or bytes that are no key, are refused`() {
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp384r1")) }.generateKeyPair()
        for (bytes in listOf(other.public.encoded, ByteArray(91), ByteArray(0), byteArrayOf(0x30, 0x03, 1, 2, 3))) {
            try {
                Keys.publicKey(bytes)
                fail("took ${bytes.size} bytes for a key")
            } catch (expected: GeneralSecurityException) {
            }
        }
    }

    @Test
    fun `four pairings go into a file and come back, keys and all`() {
        val kept = (1..4).map { n ->
            KeptPairing(
                own = Keys.newPair(),
                peerKey = Keys.newPair().public.encoded,
                peerDevice = "Pixel Watch $n",
                address = "AA:BB:CC:DD:EE:0$n",
                appId = "dev.skye.intertune.preview",
                associationId = n * 10,
                pairedAt = 1_760_000_000_000L + n,
            )
        }
        val back = KeptPairings.decode(KeptPairings.encode(kept))
        assertEquals(4, back.size)
        for ((before, after) in kept.zip(back)) {
            assertArrayEquals(before.own.public.encoded, after.own.public.encoded)
            assertArrayEquals(before.own.private.encoded, after.own.private.encoded)
            assertArrayEquals(before.peerKey, after.peerKey)
            assertArrayEquals(before.peerKeyId, after.peerKeyId)
            assertEquals(before.peerDevice, after.peerDevice)
            assertEquals(before.address, after.address)
            assertEquals(before.appId, after.appId)
            assertEquals(before.associationId, after.associationId)
            assertEquals(before.pairedAt, after.pairedAt)
        }
    }

    @Test
    fun `keys read back still agree on a session`() {
        val watch = Keys.newPair()
        val phone = Keys.newPair()
        val keptOnWatch = KeptPairings.decode(KeptPairings.encode(listOf(KeptPairing(watch, phone.public.encoded)))).single()
        val keptOnPhone = KeptPairings.decode(KeptPairings.encode(listOf(KeptPairing(phone, watch.public.encoded)))).single()
        val nw = ByteArray(16) { 1 }
        val np = ByteArray(16) { 2 }
        val atWatch = SessionKeys.derive(keptOnWatch.own.private, keptOnWatch.toKeyPairing().peer, nw, np)
        val atPhone = SessionKeys.derive(keptOnPhone.own.private, keptOnPhone.toKeyPairing().peer, nw, np)
        assertArrayEquals(atWatch.watchToPhone, atPhone.watchToPhone)
        assertArrayEquals(atWatch.phoneToWatch, atPhone.phoneToWatch)
        assertTrue("the two directions have keys of their own", !atWatch.watchToPhone.contentEquals(atWatch.phoneToWatch))
    }

    @Test
    fun `an empty file is no pairings, and a file that is not one is refused`() {
        assertEquals(emptyList<KeptPairing>(), KeptPairings.decode(ByteArray(0)))
        try {
            KeptPairings.decode(byteArrayOf(8, 7))
            fail("read a file of another format")
        } catch (expected: LinkException) {
        }
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The six digits, worked out the same on both sides and only there. */
class PairingTest {

    private val watchKey = ByteArray(91) { it.toByte() }
    private val phoneKey = ByteArray(91) { (it + 100).toByte() }
    private val watchNonce = ByteArray(16) { (it * 3).toByte() }
    private val phoneNonce = ByteArray(16) { (it * 5).toByte() }

    @Test
    fun `six digits, the same for the same keys, and different for another key`() {
        val digits = Pairing.digits(watchKey, phoneKey, watchNonce, phoneNonce)
        assertTrue(digits, Regex("[0-9]{6}").matches(digits))
        assertEquals(digits, Pairing.digits(watchKey.copyOf(), phoneKey.copyOf(), watchNonce.copyOf(), phoneNonce.copyOf()))
        val otherPhone = phoneKey.copyOf().also { it[50] = (it[50] + 1).toByte() }
        assertNotEquals(digits, Pairing.digits(watchKey, otherPhone, watchNonce, phoneNonce))
        // The watch's key and the phone's are not interchangeable.
        assertNotEquals(digits, Pairing.digits(phoneKey, watchKey, watchNonce, phoneNonce))
    }

    @Test
    fun `small numbers keep their leading zeros`() {
        // Worked through nonces until the hash gave a number under 100 000: the same every run.
        val small = (0 until 100_000).asSequence()
            .map { i -> ByteArray(16).also { Frames.putInt(it, 0, i) } }
            .map { nonce -> Pairing.digits(watchKey, phoneKey, nonce, phoneNonce) }
            .first { it.startsWith("0") }
        assertEquals(6, small.length)
        assertEquals(small.substring(0, 3) + " " + small.substring(3), Pairing.grouped(small))
    }

    @Test
    fun `the commitment is a hash of the key and the nonce together`() {
        val commitment = Pairing.commitment(watchKey, watchNonce)
        assertEquals(32, commitment.size)
        assertTrue(commitment.contentEquals(Keys.sha256(watchKey + watchNonce)))
        assertTrue(!commitment.contentEquals(Pairing.commitment(watchKey, phoneNonce)))
    }

    @Test
    fun `a pairing through a stranger in the middle shows two different numbers`() {
        // The stranger pairs with each side as the other, so each side sees the stranger's key: the
        // watch's digits come from its key and the stranger's, the phone's from the stranger's and its own.
        val strangerKey = ByteArray(91) { (it + 7).toByte() }
        val strangerNonce = ByteArray(16) { (it + 9).toByte() }
        val onWatch = Pairing.digits(watchKey, strangerKey, watchNonce, strangerNonce)
        val onPhone = Pairing.digits(strangerKey, phoneKey, strangerNonce, phoneNonce)
        assertNotEquals(onWatch, onPhone)
    }
}

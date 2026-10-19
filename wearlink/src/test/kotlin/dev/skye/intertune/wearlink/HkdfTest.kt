/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Test

/** RFC 5869's own test cases for SHA-256, appendix A.1 to A.3. */
class HkdfTest {

    private fun hex(text: String): ByteArray = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

    private fun check(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int, prk: String, okm: String) {
        val extracted = Hkdf.extract(salt, ikm)
        assertEquals(prk, extracted.hex())
        assertEquals(okm, Hkdf.expand(extracted, info, length).hex())
    }

    @Test
    fun `case 1, the basic one`() = check(
        ikm = ByteArray(22) { 0x0b },
        salt = ByteArray(13) { it.toByte() },
        info = ByteArray(10) { (0xf0 + it).toByte() },
        length = 42,
        prk = "077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5",
        okm = "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
    )

    @Test
    fun `case 2, long inputs and outputs`() = check(
        ikm = ByteArray(80) { it.toByte() },
        salt = ByteArray(80) { (0x60 + it).toByte() },
        info = ByteArray(80) { (0xb0 + it).toByte() },
        length = 82,
        prk = "06a6b88c5853361a06104c9ceb35b45cef760014904671014a193f40c15fc244",
        okm = "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c" +
            "59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71" +
            "cc30c58179ec3e87c14c01d5c1f3434f1d87",
    )

    @Test
    fun `case 3, no salt and no info`() = check(
        ikm = ByteArray(22) { 0x0b },
        salt = ByteArray(0),
        info = ByteArray(0),
        length = 42,
        prk = "19ef24a32c717b167f33a91d6f648bdf96596776afdb6377ac434c1c293ccb04",
        okm = "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
    )

    @Test
    fun `the case 1 bytes, checked against the hex written out`() {
        assertEquals(hex("000102030405060708090a0b0c").toList(), ByteArray(13) { it.toByte() }.toList())
    }
}

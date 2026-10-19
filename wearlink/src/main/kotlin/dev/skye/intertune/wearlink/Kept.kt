/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.security.KeyPair

/**
 * One pairing as a side keeps it, in a file of its own that no backup takes: its own key pair,
 * the other side's public key, and what the screens and the next connection need to know of the
 * other side.
 */
class KeptPairing(
    val own: KeyPair,
    /** The other side's public key, as it arrived. */
    val peerKey: ByteArray,
    /** The other side's model, from its Hello, such as "Pixel Watch 4". Never a name a person gave it. */
    val peerDevice: String = "",
    /** The other side's Bluetooth address: the phone the watch connects to, the watch the phone's association names. */
    val address: String = "",
    /** On the watch: which phone app answered, one of [ServiceIds.PHONE_APPS]. */
    val appId: String = "",
    /** On the phone: the system's id for the companion association with this watch, 0 for none. */
    val associationId: Int = 0,
    /** When the two paired, in milliseconds since 1970. */
    val pairedAt: Long = 0,
) {
    val peerKeyId: ByteArray get() = Keys.id(peerKey)

    /** The keys as [Link] wants them; throws when the stored key is no longer a key. */
    fun toKeyPairing(): KeyPairing = KeyPairing(own, Keys.publicKey(peerKey))

    fun copy(
        peerDevice: String = this.peerDevice,
        address: String = this.address,
        appId: String = this.appId,
        associationId: Int = this.associationId,
    ) = KeptPairing(own, peerKey, peerDevice, address, appId, associationId, pairedAt)
}

/**
 * The file format of the kept pairings: the link's own wire format, a list of records, so a newer
 * app can add a field without an older one losing the file. The private keys are PKCS#8, the
 * public ones X.509, as the platform writes them.
 */
object KeptPairings {
    private const val FORMAT = 1

    fun encode(pairings: List<KeptPairing>): ByteArray = WireWriter().apply {
        int(1, FORMAT)
        for (kept in pairings) {
            message(2) {
                bytes(1, kept.own.public.encoded)
                bytes(2, kept.own.private.encoded)
                bytes(3, kept.peerKey)
                string(4, kept.peerDevice)
                string(5, kept.address)
                string(6, kept.appId)
                int(7, kept.associationId)
                long(8, kept.pairedAt)
            }
        }
    }.toByteArray()

    /** The pairings in [bytes]; throws on a file that is not one, so a broken file is never taken for an empty one. */
    fun decode(bytes: ByteArray): List<KeptPairing> {
        if (bytes.isEmpty()) return emptyList()
        val fields = Fields(bytes)
        val format = fields.int(1)
        if (format != FORMAT) throw malformed("a file of format $format")
        return fields.messages(2).map { f ->
            KeptPairing(
                own = KeyPair(Keys.publicKey(f.bytes(1)), Keys.privateKey(f.bytes(2))),
                peerKey = f.bytes(3).also { Keys.publicKey(it) },
                peerDevice = f.string(4),
                address = f.string(5),
                appId = f.string(6),
                associationId = f.int(7),
                pairedAt = f.long(8),
            )
        }
    }
}

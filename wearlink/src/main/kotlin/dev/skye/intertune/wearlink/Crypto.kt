/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * The pairing and the sealing of frames, in what java.security and javax.crypto give on Android and
 * on the PC alike, so nothing here is a dependency and all of it runs in the tests. The Bluetooth
 * bond already keeps other devices out; this keeps out other apps on either device, which can open
 * a socket to the same service id, and it is what a link over Wi-Fi will rely on entirely.
 */

/** HKDF with SHA-256 (RFC 5869), written out: two short functions over HMAC, which the platform has. */
object Hkdf {
    private const val HASH = 32

    /** A pseudorandom key from [ikm]. An empty salt is a hash's length of zeros, as the RFC says. */
    fun extract(salt: ByteArray, ikm: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        // The platform refuses an empty key, and HMAC pads a short key with zeros anyway.
        mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(HASH) else salt, "HmacSHA256"))
        return mac.doFinal(ikm)
    }

    /** [length] bytes of key from [prk], for the purpose named by [info]. */
    fun expand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 0..255 * HASH) { "HKDF gives at most ${255 * HASH} bytes, not $length" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArray(length)
        var previous = ByteArray(0)
        var done = 0
        var block = 1
        while (done < length) {
            mac.update(previous)
            mac.update(info)
            mac.update(block.toByte())
            previous = mac.doFinal()
            val take = minOf(previous.size, length - done)
            previous.copyInto(out, done, 0, take)
            done += take
            block++
        }
        return out
    }
}

/** The keys a pairing makes and keeps: P-256, with the public half sent as X.509. */
object Keys {
    /** An X.509 P-256 public key with its point uncompressed, as both platforms write one. */
    const val PUBLIC_KEY_BYTES = 91

    /** The random bytes each side adds to a pairing and to each session. */
    const val NONCE_BYTES = 16

    /** How a side is named in [Open]: the first bytes of a hash of its public key. */
    const val KEY_ID_BYTES = 8

    /** P-256's order, which tells its keys from those of any other curve. */
    private val P256_ORDER = BigInteger("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551", 16)

    /** A new key pair, made at each pairing and kept until that pairing is forgotten. */
    fun newPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

    /** The public key in [bytes], which must be a P-256 key; anything else throws. */
    fun publicKey(bytes: ByteArray): PublicKey {
        val key = try {
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
        } catch (e: RuntimeException) {
            // Some providers throw their own unchecked exceptions on bytes that are not a key at all.
            throw GeneralSecurityException("not a public key", e)
        }
        if (key !is ECPublicKey || key.params.order != P256_ORDER) throw GeneralSecurityException("not a P-256 key")
        return key
    }

    fun privateKey(bytes: ByteArray): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))

    /** The id a side goes by in [Open]: the first [KEY_ID_BYTES] of SHA-256 of its public key's bytes. */
    fun id(publicKey: ByteArray): ByteArray = sha256(publicKey).copyOf(KEY_ID_BYTES)

    internal fun sha256(vararg parts: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { digest.update(it) }
        return digest.digest()
    }
}

/** The arithmetic of a pairing, the same on both sides. */
object Pairing {
    private val DIGITS_LABEL = "InterTune pairing 1".toByteArray(Charsets.UTF_8)

    /** What the watch promises before it sees the phone's key: SHA-256 of its key and its random bytes. */
    fun commitment(watchKey: ByteArray, watchNonce: ByteArray): ByteArray = Keys.sha256(watchKey, watchNonce)

    /**
     * The six digits both screens show: the first four bytes of a hash of both keys and both
     * nonces, as an unsigned number, modulo a million, with its leading zeros. They match only
     * when both sides saw the same two keys, which someone in the middle cannot arrange: the
     * watch's key was promised before the phone's was seen, and the phone's before the watch's.
     */
    fun digits(watchKey: ByteArray, phoneKey: ByteArray, watchNonce: ByteArray, phoneNonce: ByteArray): String {
        val hash = Keys.sha256(DIGITS_LABEL, watchKey, phoneKey, watchNonce, phoneNonce)
        val number = Frames.getInt(hash, 0).toLong() and 0xFFFF_FFFFL
        return (number % 1_000_000).toString().padStart(6, '0')
    }

    /** "123456" as the screens show it, "123 456", the two halves kept on one line. */
    fun grouped(digits: String): String = if (digits.length == 6) digits.substring(0, 3) + ' ' + digits.substring(3) else digits
}

/** One side's half of a pairing: its own key pair and the other side's public key. */
class KeyPairing(val own: KeyPair, val peer: PublicKey) {
    /** The id this side goes by in [Open]. */
    val ownId: ByteArray get() = Keys.id(own.public.encoded)

    /** The id the other side goes by. */
    val peerId: ByteArray get() = Keys.id(peer.encoded)
}

/**
 * What [Link] asks about keys. On the phone, [pairFor] looks a watch up by its id; on the watch
 * it is asked with null and answers with its one phone.
 */
interface KeyBook {
    fun pairFor(peerKeyId: ByteArray?): KeyPairing?

    /** Whether this side is pairing now: the phone's pairing dialog is open, the watch's Pair was tapped. */
    val pairingOpen: Boolean
}

/** The two keys of a session, one for each direction, from the stored keys and the session's nonces. */
internal class SessionKeys(val watchToPhone: ByteArray, val phoneToWatch: ByteArray) {
    companion object {
        private val WATCH_TO_PHONE = "InterTune watch link 1 watch to phone".toByteArray(Charsets.UTF_8)
        private val PHONE_TO_WATCH = "InterTune watch link 1 phone to watch".toByteArray(Charsets.UTF_8)

        fun derive(own: PrivateKey, peer: PublicKey, watchNonce: ByteArray, phoneNonce: ByteArray): SessionKeys {
            val shared = KeyAgreement.getInstance("ECDH").run {
                init(own)
                doPhase(peer, true)
                generateSecret()
            }
            val prk = Hkdf.extract(watchNonce + phoneNonce, shared)
            return SessionKeys(Hkdf.expand(prk, WATCH_TO_PHONE, 32), Hkdf.expand(prk, PHONE_TO_WATCH, 32))
        }
    }
}

/**
 * How frames are sealed: AES-256-GCM with a 128-bit tag. The nonce is never sent: it is the
 * direction and a count of the frames sent that way in this session, which both sides keep, so a
 * frame replayed, dropped or swapped no longer opens. The frame's length and kind byte are the
 * associated data, so they cannot be changed either.
 */
object Seal {
    const val TAG_BYTES = 16
    const val WATCH_TO_PHONE = 1
    const val PHONE_TO_WATCH = 2

    internal fun nonce(direction: Int, counter: Long): ByteArray {
        val nonce = ByteArray(12)
        Frames.putInt(nonce, 0, direction)
        Frames.putInt(nonce, 4, (counter ushr 32).toInt())
        Frames.putInt(nonce, 8, counter.toInt())
        return nonce
    }
}

/** Seals the frames one side sends, in order. Used by one thread at a time: the sender's. */
internal class Sealer(key: ByteArray, private val direction: Int) {
    private val key = SecretKeySpec(key, "AES")
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private var counter = 0L

    /** The sealed frame, length and kind included, ready to write. */
    fun seal(frame: Frame): ByteArray {
        val plain = Frames.encode(frame)
        val inner = plain.size - 4
        require(inner <= Frames.MAX_SEALED_INNER) { "a frame of $inner bytes, over the ${Frames.MAX_SEALED_INNER} that fit sealed" }
        check(counter < Long.MAX_VALUE) { "the session sent all the frames it can" }
        val length = 1 + inner + Seal.TAG_BYTES
        val out = ByteArray(4 + length)
        Frames.putInt(out, 0, length)
        out[4] = Frames.KIND_SEALED.toByte()
        // Set up afresh for every frame, with the next count, so no nonce is ever used twice.
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(Seal.TAG_BYTES * 8, Seal.nonce(direction, counter++)))
        cipher.updateAAD(out, 0, 5)
        cipher.doFinal(plain, 4, inner, out, 5)
        return out
    }
}

/** Opens the frames the other side sent, in order. Used only by the thread that reads. */
internal class Opener(key: ByteArray, private val direction: Int) {
    private val key = SecretKeySpec(key, "AES")
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private var counter = 0L

    /** The frame inside [sealed], kind byte first; throws when it does not open as the next frame. */
    fun open(sealed: RawFrame): ByteArray {
        if (sealed.body.size < Seal.TAG_BYTES) throw GeneralSecurityException("a sealed frame too short for its tag")
        val header = ByteArray(5)
        Frames.putInt(header, 0, 1 + sealed.body.size)
        header[4] = Frames.KIND_SEALED.toByte()
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(Seal.TAG_BYTES * 8, Seal.nonce(direction, counter)))
        cipher.updateAAD(header)
        val plain = cipher.doFinal(sealed.body)
        counter++
        return plain
    }
}

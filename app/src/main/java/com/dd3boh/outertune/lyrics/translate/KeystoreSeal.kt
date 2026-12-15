/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The phone's seal for the provider's key ([TranslateKey]): AES-GCM with a key of the Android keystore that never
 * leaves it, made the first time a key is kept. Sealed on one phone, the key cannot be opened on another, nor after
 * the keystore is reset: [open] then says Never. A keystore that fails for another reason says NotNow, and the key
 * stays. Every failure is said, never a key kept or read in the clear.
 */
object KeystoreSeal : KeySeal {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "lyrics-translate"
    private const val CIPHER = "AES/GCM/NoPadding"

    // The first byte of a sealed key, so that another way of sealing could come later and tell the two apart.
    private const val FORM: Byte = 1

    @Synchronized
    override fun seal(plain: ByteArray): ByteArray? = runCatching {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secret(make = true))
        val iv = cipher.iv
        byteArrayOf(FORM, iv.size.toByte()) + iv + cipher.doFinal(plain)
    }.getOrNull()

    @Synchronized
    override fun open(sealed: ByteArray): KeySeal.Opened {
        // Not a key this app sealed: it never opens.
        if (sealed.size <= 2 || sealed[0] != FORM) return KeySeal.Opened.Never
        val ivSize = sealed[1].toInt()
        if (ivSize !in 12..16 || sealed.size <= 2 + ivSize) return KeySeal.Opened.Never
        return try {
            // No keystore key by that name: the keystore was reset, or this is another phone.
            val key = secret(make = false) ?: return KeySeal.Opened.Never
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 2, ivSize))
            KeySeal.Opened.Key(cipher.doFinal(sealed, 2 + ivSize, sealed.size - 2 - ivSize))
        } catch (_: AEADBadTagException) {
            // The seal does not match the keystore's key: made anew since, so this one never opens.
            KeySeal.Opened.Never
        } catch (_: Exception) {
            KeySeal.Opened.NotNow
        }
    }

    private fun secret(make: Boolean): SecretKey? {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!make) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}

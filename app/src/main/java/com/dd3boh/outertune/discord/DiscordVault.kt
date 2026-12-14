/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What seals the Discord sign-in: Android's Keystore on the phone ([KeystoreSealer]), a stand-in in a test. */
interface Sealer {
    /** [plain] sealed, the key made first when there is none. */
    fun seal(plain: ByteArray): ByteArray

    /**
     * [sealed] opened; null when it never can be: another phone's file, a key that is gone, a file that was changed. A
     * failure that may pass (the Keystore busy) throws instead.
     */
    fun open(sealed: ByteArray): ByteArray?

    /** The key deleted. */
    fun forget()
}

/**
 * The Discord sign-in on this phone: the token and the account's name, sealed with [sealer] in one file, [folder]/account,
 * under noBackupFilesDir, which no backup takes: not Android's, and not the app's own, which carries the settings and
 * the library (BackupWriter, SignIns), and the sign-in is never a setting. A copy of the file is no use without the key,
 * which never leaves the phone's Keystore. Nothing of it goes to a log or a report.
 */
class DiscordVault(private val folder: File, private val sealer: Sealer) {

    /** A kept sign-in. Its text never shows the token, so a stray log line cannot either. */
    class SignIn(val token: String, val name: String) {
        override fun toString(): String = "SignIn(name=$name)"
    }

    private val file get() = File(folder, ACCOUNT)
    private val refusedMark get() = File(folder, REFUSED)

    /** The sign-in kept, or null. A file that can never be opened is deleted, with the key: that is signed out. */
    @Synchronized
    fun read(): SignIn? {
        val f = file
        if (!f.exists()) return null
        val opened = sealer.open(f.readBytes())
        val signIn = opened?.let(::decode)
        if (signIn == null) forget()
        return signIn
    }

    /** Keeps [token] as the sign-in of the account [name], in place of any before; Discord's refusal is forgotten. */
    @Synchronized
    fun keep(token: String, name: String) {
        folder.mkdirs()
        val sealed = sealer.seal(encode(token, name))
        val next = File(folder, "$ACCOUNT.new")
        next.writeBytes(sealed)
        if (!next.renameTo(file)) {
            file.delete()
            if (!next.renameTo(file)) {
                next.delete()
                error("the sign-in could not be kept")
            }
        }
        refusedMark.delete()
    }

    /** The sign-in deleted, file and key. */
    @Synchronized
    fun forget() {
        file.delete()
        File(folder, "$ACCOUNT.new").delete()
        runCatching { sealer.forget() }
    }

    /** Discord refused the sign-in: forgotten, with a mark (no secret in it) so the card can say so after a restart too. */
    @Synchronized
    fun markRefused() {
        forget()
        folder.mkdirs()
        refusedMark.createNewFile()
    }

    /** Whether Discord refused the last sign-in, and none was made since. */
    fun refused(): Boolean = refusedMark.exists()

    /** The refusal's mark gone: signed out by the person. */
    fun clearRefused() {
        refusedMark.delete()
    }

    private fun encode(token: String, name: String): ByteArray = buildJsonObject {
        put("v", 1)
        put("token", token)
        put("name", name)
    }.toString().toByteArray(Charsets.UTF_8)

    private fun decode(bytes: ByteArray): SignIn? = runCatching {
        val o = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject ?: return null
        val token = (o["token"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() } ?: return null
        val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        SignIn(token, name)
    }.getOrNull()

    companion object {
        const val ACCOUNT = "account"
        const val REFUSED = "refused"
    }
}

/**
 * The Keystore's AES-256-GCM key [alias]. It asks for no unlock (no user check), so the music service reads the sign-in
 * with the screen off. It never leaves the Keystore.
 */
class KeystoreSealer(private val alias: String = ALIAS) : Sealer {

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun key(make: Boolean): SecretKey? {
        (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
        if (!make) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    override fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(make = true))
        val iv = cipher.iv
        return byteArrayOf(VERSION, iv.size.toByte()) + iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray? {
        if (sealed.size < 2 || sealed[0] != VERSION) return null
        val ivSize = sealed[1].toInt()
        if (ivSize !in 12..16 || sealed.size < 2 + ivSize + TAG_BYTES) return null
        val key = key(make = false) ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, sealed, 2, ivSize))
        return try {
            cipher.doFinal(sealed, 2 + ivSize, sealed.size - 2 - ivSize)
        } catch (e: AEADBadTagException) {
            null
        }
    }

    override fun forget() {
        keyStore().deleteEntry(alias)
    }

    companion object {
        const val ALIAS = "discord_presence"
        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VERSION: Byte = 1
        private const val TAG_BYTES = 16
    }
}

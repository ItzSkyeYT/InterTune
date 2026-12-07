/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * What seals the provider's key on the phone, and opens it again: the phone's keystore in the app ([KeystoreSeal]),
 * a stand-in in the unit tests, which have no keystore.
 */
interface KeySeal {
    /** [plain] sealed, or null when this phone cannot seal it. */
    fun seal(plain: ByteArray): ByteArray?

    /** [sealed] opened, or why not: see [Opened]. */
    fun open(sealed: ByteArray): Opened

    /** What opening a sealed key came to. */
    sealed interface Opened {
        class Key(val plain: ByteArray) : Opened

        /** It can never be opened here: sealed on another phone, or by a keystore since reset. */
        data object Never : Opened

        /** The keystore failed this time, and may not the next: the key stays. */
        data object NotNow : Opened
    }
}

/**
 * The listener's key for their AI provider (Unreleased.LYRICS_TRANSLATE), sealed by [seal] in a [file] of its own.
 *
 * Never in the settings, which the app's own backups carry to folders and chats: the file is in the app's no-backup
 * folder, out of every backup and every move to a new phone, as DevKey's reasoning has it. There is no plain-text
 * fallback: a phone that cannot seal it does not keep it. It is opened only for a request, never shown or logged, and
 * one that can never be opened here (restored on another phone, a keystore reset) counts as no key and is deleted. A
 * keystore that fails once leaves it as it is.
 */
class TranslateKey(private val file: File, private val seal: KeySeal) {
    private val isSet = MutableStateFlow(file.isFile)
    private val changes = MutableStateFlow(0)

    /** Whether a key is kept, as it changes. Says nothing of the key itself. */
    val set: StateFlow<Boolean> = isSet.asStateFlow()

    /** Counted up at each change of the key: a key turned down is not asked with again until it changes. */
    val version: StateFlow<Int> = changes.asStateFlow()

    /** Keeps [key], and says whether it could: nothing is kept when the phone cannot seal it. */
    @Synchronized
    fun put(key: String): Boolean {
        val plain = key.trim()
        if (plain.isEmpty()) return false
        val sealed = runCatching { seal.seal(plain.toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return false
        val written = runCatching {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".part")
            part.writeBytes(sealed)
            if (!part.renameTo(file)) {
                part.delete()
                error("not kept")
            }
        }.isSuccess
        if (written) changed(set = true)
        return written
    }

    /**
     * The key, opened for a request, or null when none is kept or the one kept cannot be opened: deleted when it never
     * can be here, kept when the keystore only failed this time.
     */
    @Synchronized
    fun open(): String? {
        if (!file.isFile) return null
        val sealed = runCatching { file.readBytes() }.getOrNull() ?: return null
        return when (val opened = runCatching { seal.open(sealed) }.getOrDefault(KeySeal.Opened.NotNow)) {
            is KeySeal.Opened.Key -> String(opened.plain, Charsets.UTF_8)
            KeySeal.Opened.Never -> {
                clear()
                null
            }
            KeySeal.Opened.NotNow -> null
        }
    }

    /** Takes the key off the phone. */
    @Synchronized
    fun clear() {
        file.delete()
        changed(set = false)
    }

    private fun changed(set: Boolean) {
        isSet.value = set
        changes.value += 1
    }
}

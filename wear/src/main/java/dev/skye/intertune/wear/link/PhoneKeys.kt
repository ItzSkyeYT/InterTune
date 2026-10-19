/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import android.util.Log
import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.KeptPairings
import java.io.File

/**
 * The one phone this watch paired with: the watch's key pair, the phone's public key, its address,
 * the phone app that answered and its model. In the no-backup folder, so no backup ever carries
 * the keys to another watch. Written beside itself and renamed into place.
 */
internal class PhoneKeys(private val file: File) {
    private var loaded = false
    private var kept: KeptPairing? = null

    @Synchronized
    fun get(): KeptPairing? {
        if (!loaded) {
            kept = read()
            loaded = true
        }
        return kept
    }

    @Synchronized
    fun save(pairing: KeptPairing) {
        file.parentFile?.mkdirs()
        val part = File(file.parentFile, "${file.name}.part")
        part.writeBytes(KeptPairings.encode(listOf(pairing)))
        if (!part.renameTo(file)) {
            part.delete()
            throw java.io.IOException("could not write $file")
        }
        kept = pairing
        loaded = true
    }

    @Synchronized
    fun forget() {
        file.delete()
        kept = null
        loaded = true
    }

    private fun read(): KeptPairing? {
        if (!file.isFile) return null
        return try {
            KeptPairings.decode(file.readBytes()).firstOrNull()
        } catch (e: Exception) {
            Log.w(TAG, "The phone's keys could not be read, the watch will need to pair again", e)
            runCatching { file.renameTo(File(file.parentFile, "${file.name}.unreadable")) }
            null
        }
    }

    private companion object {
        const val TAG = "PhoneLink"
    }
}

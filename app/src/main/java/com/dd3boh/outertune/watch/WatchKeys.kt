/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.util.Log
import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.KeptPairings
import java.io.File

/**
 * The watches this phone paired with, at most [MOST]: for each its public key, the phone's own key
 * pair for it, its model and Bluetooth address, and the companion association's id. In the app's
 * no-backup folder, so neither Backup and restore nor Android's own backup ever carries the keys
 * to another phone. Written whole to a file beside it and renamed over it, so a write cut short
 * never leaves half a file.
 *
 * Read by the link's reading threads and written from IO, so every call holds the object's lock;
 * the file is a few hundred bytes.
 */
internal class WatchKeys(private val file: File) {
    private var kept: List<KeptPairing>? = null

    @Synchronized
    fun all(): List<KeptPairing> = kept ?: load().also { kept = it }

    @Synchronized
    fun find(peerKeyId: ByteArray): KeptPairing? = all().firstOrNull { it.peerKeyId.contentEquals(peerKeyId) }

    /**
     * Keeps [pairing], in place of one with the same watch key or the same watch: a watch paired
     * again replaces itself, and keeps the system's association it had. Past [MOST] the oldest goes.
     */
    @Synchronized
    fun put(pairing: KeptPairing) {
        val sameWatch = all().filter { it.peerKeyId.contentEquals(pairing.peerKeyId) || (pairing.address.isNotEmpty() && it.address.equals(pairing.address, ignoreCase = true)) }
        val associationId = pairing.associationId.takeIf { it != 0 } ?: sameWatch.firstOrNull { it.associationId != 0 }?.associationId ?: 0
        val others = all() - sameWatch.toSet()
        save((others + pairing.copy(associationId = associationId)).sortedBy { it.pairedAt }.takeLast(MOST))
    }

    /** Forgets the watch [peerKeyId]: its keys are gone, and it must pair again. */
    @Synchronized
    fun remove(peerKeyId: ByteArray): KeptPairing? {
        val gone = find(peerKeyId) ?: return null
        save(all().filterNot { it === gone })
        return gone
    }

    @Synchronized
    fun update(peerKeyId: ByteArray, change: (KeptPairing) -> KeptPairing) {
        val list = all()
        if (list.none { it.peerKeyId.contentEquals(peerKeyId) }) return
        save(list.map { if (it.peerKeyId.contentEquals(peerKeyId)) change(it) else it })
    }

    private fun load(): List<KeptPairing> {
        if (!file.isFile) return emptyList()
        return try {
            KeptPairings.decode(file.readBytes())
        } catch (e: Exception) {
            // A file that cannot be read is kept aside rather than written over, and the watches
            // pair again: losing a pairing is a nuisance, losing the clue to why is worse.
            Log.w(TAG, "The paired watches could not be read, they will need to pair again", e)
            runCatching { file.renameTo(File(file.parentFile, "${file.name}.unreadable")) }
            emptyList()
        }
    }

    private fun save(list: List<KeptPairing>) {
        file.parentFile?.mkdirs()
        val part = File(file.parentFile, "${file.name}.part")
        part.writeBytes(KeptPairings.encode(list))
        if (!part.renameTo(file)) {
            part.delete()
            throw java.io.IOException("could not write $file")
        }
        kept = list
    }

    companion object {
        private const val TAG = "WatchLink"

        /** A phone pairs with at most this many watches. */
        const val MOST = 4
    }
}

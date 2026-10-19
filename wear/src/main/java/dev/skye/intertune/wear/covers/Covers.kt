/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.covers

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The covers the phone sent, by art id and size: decoded pictures in memory, about [MEMORY_BYTES]
 * of them, and the phone's small JPEGs on disk, at most [DISK_BYTES], the oldest going first. A
 * cover is decoded off the main thread at the size it is drawn and readied for drawing before it
 * is shown, so a list scrolling past it never decodes anything. Main thread.
 */
internal class Covers(private val dir: File, private val scope: CoroutineScope, private val fetch: (artId: String, px: Int) -> Boolean) {
    private val shown = mutableStateMapOf<String, ImageBitmap>()
    private val order = ArrayDeque<String>()
    private var bytes = 0L

    /** Asked of the disk or the phone and not answered yet, so a cover is never asked twice at once. */
    private val asked = HashSet<String>()

    /** How often a cover was asked again after the phone did not give it: a busy phone gets a second and a third chance. */
    private val retried = HashMap<String, Int>()

    fun get(artId: String, px: Int): ImageBitmap? = shown[key(artId, px)]

    /** The cover from the disk when it is there, from the phone otherwise. */
    fun request(artId: String, px: Int) {
        if (artId.isEmpty()) return
        val key = key(artId, px)
        if (key in shown || !asked.add(key)) return
        scope.launch {
            val kept = withContext(Dispatchers.IO) { runCatching { file(artId, px).takeIf { it.isFile }?.readBytes() }.getOrNull() }
            val picture = kept?.let { withContext(Dispatchers.Default) { decode(it) } }
            if (picture != null) {
                put(key, picture)
                asked.remove(key)
                retried.remove(key)
            } else if (!fetch(artId, px)) {
                // Not on the line: asked again next time a screen wants it.
                asked.remove(key)
            }
        }
    }

    /** A cover the phone sent: kept on disk, decoded, and shown. */
    fun arrived(artId: String, px: Int, jpeg: ByteArray) {
        val key = key(artId, px)
        scope.launch {
            val picture = withContext(Dispatchers.Default) { decode(jpeg) }
            asked.remove(key)
            retried.remove(key)
            if (picture != null) put(key, picture)
            withContext(Dispatchers.IO) {
                runCatching {
                    dir.mkdirs()
                    val out = file(artId, px)
                    val part = File(dir, "${out.name}.part")
                    part.writeBytes(jpeg)
                    if (!part.renameTo(out)) part.delete()
                    trim(dir, DISK_BYTES)
                }.onFailure { Log.w(TAG, "Could not keep a cover: ${it.message}") }
            }
        }
    }

    /** The phone has no cover for it: nothing more is asked until a screen asks anew. */
    fun missing(artId: String, px: Int) {
        asked.remove(key(artId, px))
    }

    /**
     * The phone did not answer, or was too busy to, as when a list asks for all its
     * rows at once: asked again a little later, twice at most, then left until a screen asks anew.
     */
    fun failed(artId: String, px: Int) {
        val key = key(artId, px)
        asked.remove(key)
        val tries = retried[key] ?: 0
        if (tries >= 2) return
        retried[key] = tries + 1
        scope.launch {
            kotlinx.coroutines.delay(1_500L * (tries + 1))
            request(artId, px)
        }
    }

    private fun put(key: String, picture: ImageBitmap) {
        if (shown.put(key, picture) == null) {
            order.addLast(key)
            bytes += picture.width.toLong() * picture.height * 4
        }
        while (bytes > MEMORY_BYTES && order.size > 1) {
            val old = order.removeFirst()
            shown.remove(old)?.let { bytes -= it.width.toLong() * it.height * 4 }
        }
    }

    private fun decode(jpeg: ByteArray): ImageBitmap? = runCatching {
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.also { it.prepareToDraw() }?.asImageBitmap()
    }.getOrNull()

    private fun key(artId: String, px: Int) = "$artId@$px"

    private fun file(artId: String, px: Int) = File(dir, "${name(artId)}_$px.jpg")

    /** A file name for an art id: every id has its own, and none can step out of the folder. */
    private fun name(artId: String): String =
        Base64.encodeToString(artId.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING).take(120)

    companion object {
        private const val TAG = "PhoneLink"
        const val MEMORY_BYTES = 4L * 1024 * 1024
        const val DISK_BYTES = 8L * 1024 * 1024

        /** Deletes the oldest covers in [dir] until what is left is at most [cap] bytes. */
        fun trim(dir: File, cap: Long) {
            val files = dir.listFiles()?.filter { it.name.endsWith(".jpg") } ?: return
            for (name in overCap(files.map { Kept(it.name, it.length(), it.lastModified()) }, cap)) File(dir, name).delete()
        }

        /** A kept cover, as the cap weighs it. */
        data class Kept(val name: String, val bytes: Long, val modified: Long)

        /** The covers to delete, oldest first, so that the rest come to at most [cap] bytes. */
        fun overCap(files: List<Kept>, cap: Long): List<String> {
            var total = files.sumOf { it.bytes }
            val out = ArrayList<String>()
            for (file in files.sortedBy { it.modified }) {
                if (total <= cap) break
                total -= file.bytes
                out += file.name
            }
            return out
        }
    }
}

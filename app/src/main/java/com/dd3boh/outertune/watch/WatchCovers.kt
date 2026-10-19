/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.core.graphics.scale
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dd3boh.outertune.playback.coverModels
import com.dd3boh.outertune.ui.utils.coverAddresses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The covers a watch asks for: found the way the car's are (coverModels), or from a picture the
 * connection was shown with a search result, fetched once by Coil at the size the watch draws,
 * cut to the middle square and kept as a small JPEG: under 20 KB for a whole screen, under 4 KB
 * for a row. Nothing but the four kinds of [WatchArt] is ever served.
 */
internal class WatchCovers(private val context: Context) {
    private val dir = File(context.cacheDir, "watch-art")

    /** Covers are fetched a few at a time, so a list's rows never queue a dozen downloads at once. */
    private val fetching = Semaphore(4)

    /** The JPEG for [artId] at about [sizePx] across, or null when there is none to give. [known] is a web address already in hand. */
    suspend fun cover(artId: String, sizePx: Int, known: String?): ByteArray? = withContext(Dispatchers.IO) {
        val (kind, id) = WatchArt.parse(artId) ?: return@withContext null
        val (px, most) = WatchArt.limits(sizePx)
        val out = File(dir.apply { mkdirs() }, "${kind}_${name(id)}_$px.jpg")
        if (out.length() > 0) return@withContext runCatching { out.readBytes() }.getOrNull()
        fetching.withPermit {
            withTimeoutOrNull(FETCH_MS) { make(kind, id, px, most, known) }
        }?.also { bytes ->
            // Beside it, then moved into place, so a second request never reads half a file.
            runCatching {
                val part = File(dir, "${out.name}.${System.nanoTime()}.part")
                part.writeBytes(bytes)
                if (!part.renameTo(out)) part.delete()
                trim()
            }
        }
    }

    private suspend fun make(kind: String, id: String, px: Int, most: Int, known: String?): ByteArray? {
        val models = known?.let { coverAddresses(it, px) }.orEmpty() + runCatching { coverModels(context, kind, id, px) }.getOrDefault(emptyList())
        for (model in models.distinct()) {
            val bitmap = runCatching {
                context.imageLoader.execute(ImageRequest.Builder(context).data(model).allowHardware(false).size(px, px).build()).image?.toBitmap()
            }.onFailure { Log.w(TAG, "A cover for the watch could not be loaded", it) }.getOrNull() ?: continue
            return jpeg(square(bitmap, px), most)
        }
        return null
    }

    /** The middle of [bitmap], square and [px] across: much of YouTube's artwork is wide. */
    private fun square(bitmap: Bitmap, px: Int): Bitmap {
        val side = minOf(bitmap.width, bitmap.height)
        val cropped = if (bitmap.width == bitmap.height) bitmap
        else Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        return if (cropped.width != px) cropped.scale(px, px) else cropped
    }

    /** A JPEG of at most [most] bytes: the quality comes down first, then the size, never below half. */
    private fun jpeg(bitmap: Bitmap, most: Int): ByteArray? {
        var picture = bitmap
        repeat(3) {
            for (quality in QUALITIES) {
                val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
                if (bytes.size <= most) return bytes
            }
            picture = picture.scale((picture.width * 0.8f).toInt().coerceAtLeast(16), (picture.height * 0.8f).toInt().coerceAtLeast(16))
        }
        return null
    }

    /** At most a few hundred covers are kept; the oldest go first. */
    private fun trim() {
        val files = dir.listFiles()?.filter { it.name.endsWith(".jpg") } ?: return
        if (files.size <= MOST_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MOST_FILES + MOST_FILES / 5).forEach { it.delete() }
    }

    /** A file name for an id: every id has its own, and none can step out of the folder. */
    private fun name(id: String): String =
        Base64.encodeToString(id.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING).take(120)

    private companion object {
        const val TAG = "WatchLink"
        const val FETCH_MS = 8_000L
        const val MOST_FILES = 500
        val QUALITIES = intArrayOf(85, 75, 65, 55, 45, 35)
    }
}

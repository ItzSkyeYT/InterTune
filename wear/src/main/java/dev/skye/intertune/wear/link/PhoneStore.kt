/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import android.util.Base64
import dev.skye.intertune.wearlink.Codec
import dev.skye.intertune.wearlink.FrameReader
import dev.skye.intertune.wearlink.Frames
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.Message
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Ref
import java.io.File

/**
 * The last of what the phone said, kept on the watch so the app opens on it while it connects,
 * and shows it under "Phone away": what played, Home, and the first pages of the last
 * [MOST_LISTS] lists. Each is one message in the link's own format, so nothing here has a format
 * of its own to get wrong. Read and written on IO.
 */
internal class PhoneStore(private val dir: File) {
    fun nowPlaying(): NowPlaying? = read(File(dir, NOW_PLAYING)) as? NowPlaying

    fun home(): Home? = read(File(dir, HOME)) as? Home

    fun lists(): List<ListPage> =
        dir.listFiles()?.filter { it.name.startsWith(LIST) }?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { read(it) as? ListPage }.orEmpty()

    fun save(nowPlaying: NowPlaying) = write(File(dir, NOW_PLAYING), nowPlaying)

    fun save(home: Home) = write(File(dir, HOME), home)

    /** A list's first page; past [MOST_LISTS] the oldest goes. The queue is the phone's of the moment, and not kept. */
    fun save(page: ListPage) {
        if (page.ref.kind == Ref.Kind.QUEUE) return
        write(File(dir, LIST + name(page.ref)), page.copy(requestId = 0))
        val lists = dir.listFiles()?.filter { it.name.startsWith(LIST) } ?: return
        lists.sortedByDescending { it.lastModified() }.drop(MOST_LISTS).forEach { it.delete() }
    }

    /** Everything, as when the watch forgets its phone. */
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun read(file: File): Message? = runCatching {
        if (!file.isFile) return null
        FrameReader().read(file.readBytes()).singleOrNull()?.let { Codec.decode(it) }
    }.getOrNull()

    private fun write(file: File, message: Message) {
        runCatching {
            dir.mkdirs()
            val part = File(dir, "${file.name}.part")
            part.writeBytes(Frames.encode(Codec.encode(message)))
            if (!part.renameTo(file)) part.delete()
        }
    }

    private fun name(ref: Ref): String =
        Base64.encodeToString("${ref.kind.wire}/${ref.id}".toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING).take(120)

    private companion object {
        const val NOW_PLAYING = "now-playing"
        const val HOME = "home"
        const val LIST = "list-"
        const val MOST_LISTS = 10
    }
}

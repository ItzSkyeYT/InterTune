/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * A download's reads, each failure told to [failed] with the song it is of, before media3 tries again: a refused
 * address is forgotten in time for the next try (DownloadUtil.readFailed, #355). The failure itself goes on as it was.
 */
@OptIn(UnstableApi::class)
class ReadsTold(private val upstream: DataSource, private val failed: (id: String?, error: IOException) -> Unit) : DataSource {
    private var id: String? = null

    class Factory(private val upstream: DataSource.Factory, private val failed: (id: String?, error: IOException) -> Unit) : DataSource.Factory {
        override fun createDataSource(): DataSource = ReadsTold(upstream.createDataSource(), failed)
    }

    private inline fun <T> told(read: () -> T): T = try {
        read()
    } catch (e: IOException) {
        failed(id, e)
        throw e
    }

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        id = dataSpec.key
        return told { upstream.open(dataSpec) }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = told { upstream.read(buffer, offset, length) }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()
}

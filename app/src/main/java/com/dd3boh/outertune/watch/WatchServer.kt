/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.util.Log
import java.io.IOException
import java.util.UUID

/**
 * The phone listening for a watch: a Bluetooth socket under the service id of this build of the
 * app, so the release, the preview and the debug build can each listen on one phone. A listening
 * socket uses no radio until a watch connects; the watch is bonded to the phone already, so the
 * socket is encrypted with that bond and asks for no pairing of its own. Closing it ends the wait.
 */
internal class WatchServer(
    private val adapter: BluetoothAdapter,
    private val uuid: UUID,
    private val onSocket: (BluetoothSocket) -> Unit,
) {
    @Volatile private var listening: BluetoothServerSocket? = null

    val isOpen: Boolean get() = listening != null

    /**
     * Starts listening; false when Bluetooth is off or refuses. The hub calls this only once it has
     * checked the permission itself, which in a debug or preview build is in the manifest and in a
     * release is never asked for, since the code runs only with Unreleased.WATCH_LINK on.
     */
    @SuppressLint("MissingPermission")
    fun open(): Boolean {
        if (listening != null) return true
        val socket = try {
            adapter.listenUsingRfcommWithServiceRecord(NAME, uuid)
        } catch (e: IOException) {
            Log.w(TAG, "Could not listen for a watch: ${e.message}")
            return false
        } catch (e: SecurityException) {
            Log.w(TAG, "Not allowed to listen for a watch: ${e.message}")
            return false
        }
        listening = socket
        Thread({ accept(socket) }, "WatchLink-accept").apply { isDaemon = true }.start()
        Log.i(TAG, "Listening for a watch")
        return true
    }

    fun close() {
        val socket = listening ?: return
        listening = null
        runCatching { socket.close() }
        Log.i(TAG, "No longer listening for a watch")
    }

    private fun accept(socket: BluetoothServerSocket) {
        while (listening === socket) {
            val watch = try {
                socket.accept()
            } catch (e: IOException) {
                // Closed by close(), or Bluetooth went off: either way the wait is over.
                break
            }
            onSocket(watch)
        }
        if (listening === socket) listening = null
    }

    private companion object {
        const val TAG = "WatchLink"

        /** The name the socket's record goes by, which only devices bonded to the phone can read. */
        const val NAME = "InterTune"
    }
}

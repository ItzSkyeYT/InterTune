/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.ServiceIds
import java.io.IOException

/**
 * Reaches the phone over Bluetooth: the phone the watch is bonded with already, so no scan, no
 * location, and no new pairing prompt from the system. Paired, the watch goes straight to the
 * phone and the phone app it paired with; pairing, it tries every bonded phone under each phone
 * app's service id, release first. Runs on the link's own thread: a connect blocks.
 */
internal class PhoneFinder(private val context: Context) {
    /** A phone and the phone app on it to try. */
    data class Target(val address: String, val appId: String)

    sealed interface Result {
        class Connected(val socket: BluetoothSocket, val target: Target) : Result

        data class Failed(val why: TryResult) : Result
    }

    private val main = Handler(Looper.getMainLooper())

    private fun adapter(): BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Whether the watch may make Bluetooth connections: asked at pairing on Wear OS 4 and later, given with the app on Wear OS 3. */
    fun permitted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** What stands in the way before any try, or null when a try can be made. */
    fun obstacle(): TryResult? {
        val adapter = adapter() ?: return TryResult.BLUETOOTH_OFF
        if (!permitted()) return TryResult.NO_PERMISSION
        return if (adapter.isEnabled) null else TryResult.BLUETOOTH_OFF
    }

    /**
     * The phones to try: the one paired with, under the app it paired with, or while pairing every
     * bonded phone under every phone app, the one paired with before first.
     */
    @SuppressLint("MissingPermission")
    fun targets(kept: KeptPairing?, pairing: Boolean): List<Target> {
        if (!pairing) {
            if (kept == null || kept.address.isEmpty()) return emptyList()
            return listOf(Target(kept.address, kept.appId.ifEmpty { ServiceIds.PHONE_APPS.first() }))
        }
        val adapter = adapter() ?: return emptyList()
        if (!permitted()) return emptyList()
        val phones = try {
            adapter.bondedDevices.orEmpty()
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE }
                .map { it.address }
        } catch (e: SecurityException) {
            emptyList()
        }
        val ordered = phones.sortedByDescending { it.equals(kept?.address, ignoreCase = true) }
        return ordered.flatMap { address -> ServiceIds.PHONE_APPS.map { Target(address, it) } }
    }

    /**
     * Tries [targets] in turn and gives the first that answers. A target is given
     * [LinkPolicy.TRY_LIMIT_MS] before its socket is closed from the main thread, which ends the
     * connect; a refusal sooner than [LinkPolicy.REFUSED_WITHIN_MS] means the phone is there with
     * nothing listening.
     */
    @SuppressLint("MissingPermission")
    fun connect(targets: List<Target>): Result {
        obstacle()?.let { return Result.Failed(it) }
        if (targets.isEmpty()) return Result.Failed(TryResult.NOT_PAIRED)
        val adapter = adapter() ?: return Result.Failed(TryResult.BLUETOOTH_OFF)
        var worst = TryResult.AWAY
        var anyRefused = false
        for (target in targets) {
            val socket = try {
                adapter.getRemoteDevice(target.address).createRfcommSocketToServiceRecord(ServiceIds.rfcomm(target.appId))
            } catch (e: Exception) {
                // An address no longer valid, or Bluetooth went in the meantime.
                Log.w(TAG, "No socket for a phone: ${e.message}")
                continue
            }
            val watchdog = Runnable { runCatching { socket.close() } }
            main.postDelayed(watchdog, LinkPolicy.TRY_LIMIT_MS)
            val started = SystemClock.elapsedRealtime()
            try {
                socket.connect()
                main.removeCallbacks(watchdog)
                Log.i(TAG, "Reached the phone (${target.appId}) in ${SystemClock.elapsedRealtime() - started} ms")
                return Result.Connected(socket, target)
            } catch (e: IOException) {
                main.removeCallbacks(watchdog)
                runCatching { socket.close() }
                val elapsed = SystemClock.elapsedRealtime() - started
                val result = Failure.ofConnect(elapsed)
                Log.i(TAG, "No answer under ${target.appId} after $elapsed ms: ${if (result == TryResult.REFUSED) "nothing listening" else "out of reach"}")
                if (result == TryResult.REFUSED) anyRefused = true
            } catch (e: SecurityException) {
                main.removeCallbacks(watchdog)
                runCatching { socket.close() }
                return Result.Failed(TryResult.NO_PERMISSION)
            }
        }
        // A phone that refused under one app id was there: that says more than a silence under another.
        if (anyRefused) worst = TryResult.REFUSED
        return Result.Failed(worst)
    }

    private companion object {
        const val TAG = "PhoneLink"
    }
}

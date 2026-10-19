/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.annotation.SuppressLint
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.getSystemService

/**
 * On Android 12 and later: the phone's association with a paired watch, which lets the system
 * keep InterTune listening while the watch is near, and start music from the background when the
 * watch asks. One question from the system, once per watch; Forget this watch takes it back.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal object WatchCompanion {
    private const val TAG = "WatchLink"

    fun available(context: Context): Boolean = context.getSystemService<CompanionDeviceManager>() != null

    /**
     * Asks the system to associate the watch at [address]: the system's own dialog comes up, which
     * [launch] is handed to start, and [done] is told the association's id (0 when the system gives
     * none, as before Android 13) or null when it was refused or failed.
     */
    fun associate(context: Context, address: String, launch: (IntentSender) -> Unit, done: (Int?) -> Unit) {
        val manager = context.getSystemService<CompanionDeviceManager>() ?: return done(null)
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address).build())
            .setSingleDevice(true)
            .build()
        val main = Handler(Looper.getMainLooper())
        val callback = object : CompanionDeviceManager.Callback() {
            @RequiresApi(Build.VERSION_CODES.TIRAMISU)
            override fun onAssociationPending(intentSender: IntentSender) = launch(intentSender)

            // Android 12's callback, which 13 replaced with onAssociationPending.
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onDeviceFound(intentSender: IntentSender) = launch(intentSender)

            @RequiresApi(Build.VERSION_CODES.TIRAMISU)
            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                Log.i(TAG, "The watch is associated (${associationInfo.id})")
                done(associationInfo.id)
            }

            override fun onFailure(error: CharSequence?) {
                Log.w(TAG, "The watch could not be associated: $error")
                done(null)
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                manager.associate(request, context.mainExecutor, callback)
            } else {
                @Suppress("DEPRECATION")
                manager.associate(request, callback, main)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "The system would not ask to associate the watch", e)
            done(null)
        }
    }

    /** Whether the system holds an association with [address] for this app. */
    fun isAssociated(context: Context, address: String): Boolean {
        val manager = context.getSystemService<CompanionDeviceManager>() ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                manager.myAssociations.any { it.deviceMacAddress?.toString().equals(address, ignoreCase = true) }
            } else {
                @Suppress("DEPRECATION")
                manager.associations.any { it.equals(address, ignoreCase = true) }
            }
        }.getOrDefault(false)
    }

    /** Has the system tell [WatchCompanionService] when the watch comes and goes. */
    @SuppressLint("MissingPermission")
    fun observe(context: Context, address: String, associationId: Int) {
        val manager = context.getSystemService<CompanionDeviceManager>() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 36 && associationId > 0) {
                manager.startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(associationId).build())
            } else {
                @Suppress("DEPRECATION")
                manager.startObservingDevicePresence(address)
            }
            Log.i(TAG, "Watching for the watch's presence")
        }.onFailure { Log.w(TAG, "Could not watch for the watch's presence", it) }
    }

    /** Takes the association back: the system no longer keeps InterTune for this watch. */
    @SuppressLint("MissingPermission")
    fun forget(context: Context, address: String, associationId: Int) {
        val manager = context.getSystemService<CompanionDeviceManager>() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 36 && associationId > 0) {
                manager.stopObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(associationId).build())
            } else {
                @Suppress("DEPRECATION")
                manager.stopObservingDevicePresence(address)
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && associationId > 0) {
                manager.disassociate(associationId)
            } else {
                @Suppress("DEPRECATION")
                manager.disassociate(address)
            }
        }.onFailure { Log.w(TAG, "Could not take the watch's association back", it) }
    }
}

/**
 * What the system binds while an associated watch is near (Android 12 and later), which is
 * nearly all day for a watch that is worn. While it is bound the hub holds the phone listening;
 * nothing else runs here. Declared only in the debug and preview manifests.
 */
@RequiresApi(Build.VERSION_CODES.S)
class WatchCompanionService : CompanionDeviceService() {
    /** The watches near, by association or address: the system can say the same twice. */
    private val near = HashSet<String>()

    override fun onCreate() {
        super.onCreate()
        WatchLink.init(applicationContext)
    }

    @RequiresApi(36)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        val key = "id:${event.associationId}"
        when (event.event) {
            DevicePresenceEvent.EVENT_BT_CONNECTED, DevicePresenceEvent.EVENT_BLE_APPEARED -> came(key)
            DevicePresenceEvent.EVENT_BT_DISCONNECTED, DevicePresenceEvent.EVENT_BLE_DISAPPEARED -> went(key)
        }
    }

    // Android 13 to 15's callbacks, which 16 replaced with onDevicePresenceEvent.
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) came("id:${associationInfo.id}")
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) went("id:${associationInfo.id}")
    }

    // Android 12's, which 13 replaced with the two above.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onDeviceAppeared(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) came(address)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onDeviceDisappeared(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) went(address)
    }

    override fun onDestroy() {
        near.clear()
        WatchLink.release(WatchLink.HOLDER_COMPANION)
        super.onDestroy()
    }

    private fun came(key: String) {
        if (near.add(key) && near.size == 1) {
            Log.i(TAG, "The watch is near: listening for it")
            WatchLink.hold(WatchLink.HOLDER_COMPANION)
        }
    }

    private fun went(key: String) {
        if (near.remove(key) && near.isEmpty()) {
            Log.i(TAG, "The watch went away")
            WatchLink.release(WatchLink.HOLDER_COMPANION)
        }
    }

    private companion object {
        const val TAG = "WatchLink"
    }
}

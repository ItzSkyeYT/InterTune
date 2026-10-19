/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.MusicService
import dev.skye.intertune.wearlink.ByeReason
import dev.skye.intertune.wearlink.Hello
import dev.skye.intertune.wearlink.KeyBook
import dev.skye.intertune.wearlink.KeyPairing
import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.Link
import dev.skye.intertune.wearlink.Pairing
import dev.skye.intertune.wearlink.ServiceIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * The phone's side of the watch link, with Unreleased.WATCH_LINK on: whether the phone listens,
 * the watches on the line, the pairing the settings page shows, and the music service they are
 * served from.
 *
 * The phone listens only while something holds it ([HOLDER_SERVICE] while the music service
 * runs, [HOLDER_COMPANION] while an associated watch is near, [HOLDER_PAIRING] while the pairing
 * dialog is open), Bluetooth is on, the permission is given, and there is a watch to listen for:
 * one paired, or the pairing dialog open. With the last holder gone, every watch is told goodbye.
 *
 * All of its state is the main thread's.
 */
@SuppressLint("StaticFieldLeak")
internal object WatchLink : WatchConnection.Hub {
    private const val TAG = "WatchLink"
    const val HOLDER_SERVICE = "service"
    const val HOLDER_COMPANION = "companion"
    const val HOLDER_PAIRING = "pairing"

    /** At most this many watches on the line at once. */
    private const val MOST_CONNECTIONS = 4

    /** How long the pairing dialog listens before it says no watch answered. */
    const val PAIRING_MS = 120_000L

    /** What the settings page shows of a pairing under way. */
    sealed interface PairingStep {
        data object Off : PairingStep

        /** The dialog is open and the phone listens: "Open InterTune on your watch and tap Pair." */
        data object Waiting : PairingStep

        /** Both screens show [digits]; the person compares them. */
        data class Compare(val digits: String, val watch: String) : PairingStep

        /** This side said they match; the watch's tick is awaited. */
        data class AwaitWatch(val digits: String, val watch: String) : PairingStep

        data class Paired(val watch: String, val address: String, val keyId: List<Byte>) : PairingStep

        /** Someone said no: nothing was kept anywhere. */
        data object Refused : PairingStep

        /** The dialog listened for its whole time and no watch answered. */
        data object NoAnswer : PairingStep
    }

    /** Why the phone cannot listen for a watch, for the settings page to say. */
    enum class Problem { NEEDS_NEARBY, BLUETOOTH_OFF, NO_BLUETOOTH }

    /** A paired watch as the settings page lists it. */
    data class Watch(val keyId: List<Byte>, val model: String, val address: String, val connected: Boolean, val associated: Boolean, val behind: Boolean)

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val keys by lazy { WatchKeys(File(File(app.noBackupFilesDir, "watch-link"), "watches.bin")) }
    private val covers by lazy { WatchCovers(app) }

    private val holders = HashSet<String>()
    private var server: WatchServer? = null
    private val connections = ArrayList<WatchConnection>()

    /** Read by the links' reading threads, through [keyBook]. */
    @Volatile private var pairingOpen = false
    private var pairingWith: WatchConnection? = null

    private val serviceFlow = MutableStateFlow<MusicService?>(null)
    private var binding: ServiceConnection? = null

    private val _pairing = MutableStateFlow<PairingStep>(PairingStep.Off)
    val pairing: StateFlow<PairingStep> = _pairing.asStateFlow()

    private val _watches = MutableStateFlow<List<Watch>>(emptyList())
    val watches: StateFlow<List<Watch>> = _watches.asStateFlow()

    private val _problem = MutableStateFlow<Problem?>(null)
    val problem: StateFlow<Problem?> = _problem.asStateFlow()

    /** The keys as the links ask for them, from their reading threads. */
    private val keyBook = object : KeyBook {
        override fun pairFor(peerKeyId: ByteArray?): KeyPairing? =
            peerKeyId?.let { id -> runCatching { keys.find(id)?.toKeyPairing() }.getOrNull() }

        override val pairingOpen: Boolean get() = this@WatchLink.pairingOpen
    }

    private var bluetoothWatched = false
    private val bluetoothChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> update()
                // The listening socket dies with Bluetooth; it is opened again when Bluetooth is back.
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    closeServer()
                    connections.toList().forEach { it.close(ByeReason.CLOSING) }
                    update()
                }
            }
        }
    }

    /** Two minutes with no watch: the dialog says so. A comparison under way is left to finish. */
    private val pairingOver = Runnable {
        if (_pairing.value == PairingStep.Waiting) {
            _pairing.value = PairingStep.NoAnswer
            endPairing(keepStep = true)
        }
    }

    private val pairingLetGo = Runnable { release(HOLDER_PAIRING) }

    /** Watches that answered with a protocol too old to talk to, by address, for "Update the watch app". */
    private val behind = HashSet<String>()

    fun init(context: Context) {
        if (!Unreleased.WATCH_LINK || ::app.isInitialized) return
        app = context.applicationContext
    }

    /** MusicService has started: it holds the phone listening, and serves the watches. */
    fun serviceUp(service: MusicService) {
        if (!Unreleased.WATCH_LINK) return
        init(service)
        serviceFlow.value = service
        hold(HOLDER_SERVICE)
    }

    fun serviceDown(service: MusicService) {
        if (!Unreleased.WATCH_LINK || serviceFlow.value !== service) return
        serviceFlow.value = null
        // A watch served by a service that is going has nothing more to be served from.
        connections.toList().forEach { it.close(ByeReason.CLOSING) }
        release(HOLDER_SERVICE)
    }

    fun hold(holder: String) = onMain {
        if (!::app.isInitialized) return@onMain
        if (holders.add(holder)) Log.i(TAG, "Held by $holder")
        if (!bluetoothWatched) {
            bluetoothWatched = runCatching {
                ContextCompat.registerReceiver(app, bluetoothChanged, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            }.isSuccess
        }
        update()
    }

    fun release(holder: String) = onMain {
        if (!holders.remove(holder)) return@onMain
        Log.i(TAG, "Let go by $holder")
        if (holders.isEmpty()) {
            if (bluetoothWatched) runCatching { app.unregisterReceiver(bluetoothChanged) }
            bluetoothWatched = false
            connections.toList().forEach { it.close(ByeReason.CLOSING) }
        }
        update()
    }

    /** Whether the phone may and should listen, and listening or not accordingly. Main thread. */
    private fun update() {
        if (!::app.isInitialized) return
        refreshWatches()
        val adapter = adapter()
        _problem.value = when {
            adapter == null -> Problem.NO_BLUETOOTH
            !permitted(app) -> Problem.NEEDS_NEARBY
            !adapter.isEnabled -> Problem.BLUETOOTH_OFF
            else -> null
        }
        val wanted = holders.isNotEmpty() && _problem.value == null && (pairingOpen || keys.all().isNotEmpty())
        if (wanted && server?.isOpen != true) {
            closeServer()
            server = WatchServer(adapter!!, ServiceIds.rfcomm(app.packageName)) { socket -> main.post { accepted(socket) } }
                .also { if (!it.open()) server = null }
        } else if (!wanted) {
            closeServer()
        }
    }

    private fun closeServer() {
        server?.close()
        server = null
    }

    private fun accepted(socket: BluetoothSocket) {
        if (server == null || connections.size >= MOST_CONNECTIONS) {
            Log.i(TAG, "A watch connected while the phone was not taking one, closed")
            runCatching { socket.close() }
            return
        }
        Log.i(TAG, "A watch connected")
        val connection = WatchConnection(app, socket, keyBook, covers, this)
        connections += connection
        connection.start()
    }

    // The connections tell the hub.

    override fun onDigits(connection: WatchConnection, digits: String, watch: Hello) {
        // One pairing at a time: a second watch trying at the same moment waits for its next try.
        val step = _pairing.value
        if (!pairingOpen || (pairingWith != null && pairingWith !== connection) || step !is PairingStep.Waiting) {
            connection.close(ByeReason.NOT_PAIRED)
            return
        }
        pairingWith = connection
        _pairing.value = PairingStep.Compare(digits, watch.device)
        Log.i(TAG, "Pairing with ${watch.device}: the digits are on both screens")
    }

    override fun onPaired(connection: WatchConnection, event: Link.Event.Paired) {
        val kept = KeptPairing(
            own = event.pairing.own,
            peerKey = event.peerKey,
            peerDevice = event.peer.device,
            address = connection.address,
            pairedAt = System.currentTimeMillis(),
        )
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { keys.put(kept) }.onFailure { Log.w(TAG, "Could not keep a watch's keys", it) } }
            refreshWatches()
        }
        _pairing.value = PairingStep.Paired(event.peer.device, connection.address, kept.peerKeyId.toList())
        Log.i(TAG, "Paired with ${event.peer.device}")
        pairingWith = null
        endPairing(keepStep = true)
    }

    override fun onOpen(connection: WatchConnection) {
        val id = connection.keyId
        // The same watch on a newer connection: the older one is left behind by it.
        connections.filter { it !== connection && id != null && it.keyId?.contentEquals(id) == true }.forEach { it.close(ByeReason.CLOSING) }
        bindService()
        refreshWatches()
    }

    override fun onClosed(connection: WatchConnection, why: Link.Why) {
        connections.remove(connection)
        if (connection === pairingWith) {
            pairingWith = null
            when {
                why is Link.Why.PairingRefused -> {
                    _pairing.value = PairingStep.Refused
                    endPairing(keepStep = true)
                }
                // Cut off in the middle: the watch tries again by itself, so the dialog waits on.
                _pairing.value is PairingStep.Compare || _pairing.value is PairingStep.AwaitWatch -> if (pairingOpen) _pairing.value = PairingStep.Waiting
            }
        }
        if (why is Link.Why.UpdateNeeded && why.update == dev.skye.intertune.wearlink.Role.WATCH) behind.add(connection.address)
        if (connections.none { it.isOpen }) unbindService()
        refreshWatches()
    }

    override suspend fun service(): MusicService? {
        serviceFlow.value?.let { return it }
        bindService()
        return withTimeoutOrNull(8_000) { serviceFlow.filterNotNull().first() }
    }

    /**
     * While a watch is on the line the music service stays bound, so it does not stop under the
     * watch; let go with the last watch, so it stops as it always has when nobody uses it.
     */
    private fun bindService() {
        if (binding != null) return
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                (service as? MusicService.MusicBinder)?.service?.let { if (serviceFlow.value == null) serviceFlow.value = it }
            }

            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        val bound = runCatching { app.bindService(Intent(app, MusicService::class.java), connection, Context.BIND_AUTO_CREATE) }
            .onFailure { Log.w(TAG, "Could not bind the music service for a watch", it) }.getOrDefault(false)
        if (bound) binding = connection
    }

    private fun unbindService() {
        val connection = binding ?: return
        binding = null
        runCatching { app.unbindService(connection) }
    }

    // The settings page.

    /** Opens the pairing dialog's listening, for [PAIRING_MS] at most. */
    fun startPairing(context: Context) {
        if (!Unreleased.WATCH_LINK) return
        init(context)
        pairingOpen = true
        pairingWith = null
        _pairing.value = PairingStep.Waiting
        main.removeCallbacks(pairingOver)
        main.removeCallbacks(pairingLetGo)
        main.postDelayed(pairingOver, PAIRING_MS)
        hold(HOLDER_PAIRING)
        Log.i(TAG, "Pairing: listening for a watch for two minutes")
    }

    /** The person's answer to the digits on the phone. */
    fun confirmPairing(accepted: Boolean) {
        val connection = pairingWith ?: return
        val step = _pairing.value as? PairingStep.Compare ?: return
        connection.confirmPairing(accepted)
        if (accepted) {
            _pairing.value = PairingStep.AwaitWatch(step.digits, step.watch)
        } else {
            _pairing.value = PairingStep.Refused
            pairingWith = null
            endPairing(keepStep = true)
        }
    }

    /** The dialog was closed: the phone stops pairing, and a pairing under way goes with it. */
    fun stopPairing() {
        if (!::app.isInitialized) return
        pairingWith?.takeIf { _pairing.value !is PairingStep.Paired }?.close(ByeReason.PAIRING_REFUSED)
        pairingWith = null
        endPairing()
    }

    private fun endPairing(keepStep: Boolean = false) {
        main.removeCallbacks(pairingOver)
        pairingOpen = false
        if (!keepStep) _pairing.value = PairingStep.Off
        // Released a moment later: a watch just paired opens its session on this connection
        // while the service it needs is being bound.
        main.removeCallbacks(pairingLetGo)
        main.postDelayed(pairingLetGo, 15_000)
    }

    /** Forget this watch: its keys go, its association too, and it must pair again. */
    fun forget(keyId: List<Byte>) {
        val id = keyId.toByteArray()
        connections.filter { it.keyId?.contentEquals(id) == true }.forEach { it.close(ByeReason.NOT_PAIRED) }
        scope.launch {
            val gone = withContext(Dispatchers.IO) { runCatching { keys.remove(id) }.getOrNull() }
            if (gone != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && gone.address.isNotEmpty()) {
                WatchCompanion.forget(app, gone.address, gone.associationId)
            }
            Log.i(TAG, "Forgot ${gone?.peerDevice}")
            update()
        }
    }

    /** The watch [keyId] is associated now, with [associationId] (0 before Android 13), and is watched for. */
    fun associated(keyId: List<Byte>, associationId: Int) {
        val id = keyId.toByteArray()
        scope.launch {
            val kept = withContext(Dispatchers.IO) {
                runCatching {
                    keys.update(id) { it.copy(associationId = associationId) }
                    keys.find(id)
                }.getOrNull()
            } ?: return@launch
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) WatchCompanion.observe(app, kept.address, associationId)
            refreshWatches()
        }
    }

    /** The settings page opened: what it shows is read afresh, the Bluetooth state and the permission among it. */
    fun refresh(context: Context) {
        if (!Unreleased.WATCH_LINK) return
        init(context)
        onMain { update() }
    }

    private fun refreshWatches() {
        if (!::app.isInitialized) return
        scope.launch {
            val all = withContext(Dispatchers.IO) { runCatching { keys.all() }.getOrDefault(emptyList()) }
            _watches.value = all.map { kept ->
                val id = kept.peerKeyId
                Watch(
                    keyId = id.toList(),
                    model = kept.peerDevice,
                    address = kept.address,
                    connected = connections.any { it.isOpen && it.keyId?.contentEquals(id) == true },
                    associated = kept.associationId != 0 || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && kept.address.isNotEmpty() && WatchCompanion.isAssociated(app, kept.address)),
                    behind = kept.address in behind,
                )
            }
        }
    }

    private fun adapter(): BluetoothAdapter? = app.getSystemService<BluetoothManager>()?.adapter

    /** Whether the app may use Bluetooth connections: asked for on Android 12 and later, given with the manifest before. */
    fun permitted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** The digits as both screens show them. */
    fun grouped(digits: String): String = Pairing.grouped(digits)

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }
}

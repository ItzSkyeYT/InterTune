/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.skye.intertune.wear.AwayReason
import dev.skye.intertune.wear.Problem
import dev.skye.intertune.wearlink.ByeReason
import dev.skye.intertune.wearlink.KeptPairing
import dev.skye.intertune.wearlink.KeyBook
import dev.skye.intertune.wearlink.KeyPairing
import dev.skye.intertune.wearlink.Link
import dev.skye.intertune.wearlink.LinkPump
import dev.skye.intertune.wearlink.Message
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Protocol
import dev.skye.intertune.wearlink.Role
import dev.skye.intertune.wearlink.StreamTransport
import java.io.File

/**
 * The watch's one link to the phone. It is wanted while the app is in front, and on the dim
 * screen, and tries to reach the phone then only: three tries as the app opens, one when an open
 * link drops, none in the background. It closes 30 s after the app leaves the screen, or 10
 * minutes into the dim screen. Requests go out with ids from 1, and one with no answer in 10 s
 * has its screen say the phone cannot be reached.
 *
 * Its state is the main thread's. Connecting, which blocks, and every write happen on its own
 * thread, "PhoneLink", and the link is read on "PhoneLink-read".
 */
@SuppressLint("StaticFieldLeak")
internal object PhoneLink {
    private const val TAG = "PhoneLink"

    private lateinit var app: Context
    private lateinit var keys: PhoneKeys
    private lateinit var finder: PhoneFinder
    lateinit var phone: BluetoothPhone
        private set

    private val main = Handler(Looper.getMainLooper())
    private val worker: Handler by lazy { Handler(HandlerThread("PhoneLink").apply { start() }.looper) }
    private val policy = LinkPolicy(SystemClock::elapsedRealtime)

    private enum class Phase { IDLE, TRYING, LINKED, OPEN }

    private var phase = Phase.IDLE
    private var pump: LinkPump? = null
    private var target: PhoneFinder.Target? = null

    private var onScreen = false
    private var dim = false

    /** While the pairing page looks for the phone. Read by the link's reading thread through [keyBook]. */
    @Volatile private var pairing = false
    private var pairingUntil = 0L

    private var nextId = 1

    /** Counts the tries, so the answer of one given up on is never taken for the next one's. */
    private var attempt = 0

    private class Waiting(val onAnswer: (Message) -> Unit, val onFail: (Problem) -> Unit, val timeout: Runnable)

    private val waiting = HashMap<Int, Waiting>()

    private val keyBook = object : KeyBook {
        override fun pairFor(peerKeyId: ByteArray?): KeyPairing? = runCatching { keys.get()?.toKeyPairing() }.getOrNull()

        override val pairingOpen: Boolean get() = pairing
    }

    private val nextTry = Runnable { tryNow() }
    /** The app left the screen half a minute ago, or dimmed ten minutes ago: the link goes, and a pairing with it. */
    private val closeNow = Runnable {
        if (pairing) {
            pairing = false
            phone.pairingStopped()
        }
        closeLink(ByeReason.CLOSING)
    }

    /** The phone as the screens read it; made once per process. */
    fun init(context: Context): BluetoothPhone {
        if (!::app.isInitialized) {
            app = context.applicationContext
            keys = PhoneKeys(File(File(app.noBackupFilesDir, "phone-link"), "phone.bin"))
            finder = PhoneFinder(app)
            phone = BluetoothPhone(app, PhoneStore(File(app.filesDir, "phone")), File(app.cacheDir, "covers"))
            worker.post {
                val kept = keys.get()
                main.post { phone.keptLoaded(kept) }
            }
        }
        return phone
    }

    /** The app came on screen, or left it. */
    fun wanted(onScreen: Boolean) {
        this.onScreen = onScreen
        scheduleClose()
        if (onScreen && phase == Phase.IDLE) {
            main.removeCallbacks(nextTry)
            main.postDelayed(nextTry, policy.open())
        }
    }

    /** The watch dimmed its screen with the app on it, or woke. */
    fun dim(dim: Boolean) {
        this.dim = dim
        scheduleClose()
        if (!dim && onScreen && phase == Phase.IDLE) {
            main.removeCallbacks(nextTry)
            main.postDelayed(nextTry, policy.open())
        }
    }

    /** Try again, after "Phone away". */
    fun retry() {
        if (phase != Phase.IDLE) return
        main.removeCallbacks(nextTry)
        main.postDelayed(nextTry, policy.open())
    }

    // Pairing.

    /** Pair was tapped: every bonded phone is tried under every phone app, every 3 s for 2 minutes. */
    fun startPairing() {
        pairing = true
        pairingUntil = SystemClock.elapsedRealtime() + LinkPolicy.PAIRING_FOR_MS
        phone.pairingLooking()
        Log.i(TAG, "Pairing: looking for the phone's pairing page")
        when (phase) {
            // A try under way is let go: its answer is closed when it comes.
            Phase.IDLE, Phase.TRYING -> {
                phase = Phase.IDLE
                tryNow()
            }
            // An open link first ends, and the pairing's tries follow from its end.
            Phase.LINKED, Phase.OPEN -> closeLink(ByeReason.CLOSING)
        }
    }

    fun stopPairing() {
        if (!pairing) return
        pairing = false
        // A pairing under way, not yet paired, goes with the page.
        if (phase == Phase.LINKED) closeLink(ByeReason.PAIRING_REFUSED)
    }

    fun confirmPairing(accepted: Boolean) {
        val p = pump ?: return
        worker.post { p.confirmPairing(accepted) }
        if (accepted) phone.pairingAwaitPhone()
    }

    /** Forget this phone: its keys go, and it is told so. */
    fun forget() {
        val p = pump
        worker.post {
            p?.close(ByeReason.NOT_PAIRED)
            keys.forget()
            main.post { phone.forgotten() }
        }
        Log.i(TAG, "Forgot the phone")
    }

    // Requests.

    /**
     * Sends the request [make] makes with its id; [onAnswer] gets the phone's answer, [onFail]
     * why none came. False when the link is not open: nothing is queued for later, since the
     * screens ask again as the link comes back.
     */
    fun ask(make: (id: Int) -> Message, onAnswer: (Message) -> Unit, onFail: (Problem) -> Unit = {}): Boolean {
        val p = pump
        if (phase != Phase.OPEN || p == null) return false
        val id = nextId
        nextId = if (nextId == Int.MAX_VALUE) 1 else nextId + 1
        val message = make(id)
        val timeout = Runnable { waiting.remove(id)?.onFail?.invoke(Problem.TIMED_OUT) }
        waiting[id] = Waiting(onAnswer, onFail, timeout)
        main.postDelayed(timeout, LinkPolicy.REQUEST_LIMIT_MS)
        worker.post {
            if (!p.send(message)) {
                main.post {
                    waiting.remove(id)?.let {
                        main.removeCallbacks(it.timeout)
                        it.onFail(Problem.TIMED_OUT)
                    }
                }
            }
        }
        return true
    }

    // The tries.

    private fun tryNow() {
        main.removeCallbacks(nextTry)
        if (phase != Phase.IDLE) return
        if (pairing && SystemClock.elapsedRealtime() > pairingUntil) {
            pairing = false
            phone.pairingNoPhone()
            return
        }
        if (!pairing && (!onScreen || !policy.mayTry())) return
        val kept = keys.get()
        if (!pairing && kept == null) {
            phone.away(AwayReason.NOT_PAIRED)
            return
        }
        finder.obstacle()?.let { obstacle ->
            if (pairing) {
                pairing = false
                if (obstacle == TryResult.BLUETOOTH_OFF) phone.pairingBluetoothOff() else phone.pairingNeedsPermission()
            } else {
                phone.away(Failure.away(obstacle))
            }
            return
        }
        phase = Phase.TRYING
        val forPairing = pairing
        if (!forPairing) policy.trying()
        phone.connecting()
        val thisTry = ++attempt
        worker.post {
            val result = finder.connect(finder.targets(kept, forPairing))
            main.post { tried(result, thisTry) }
        }
    }

    private fun tried(result: PhoneFinder.Result, thisTry: Int) {
        if (phase != Phase.TRYING || thisTry != attempt) {
            (result as? PhoneFinder.Result.Connected)?.socket?.let { runCatching { it.close() } }
            return
        }
        when (result) {
            is PhoneFinder.Result.Connected -> {
                // Left the screen while the try was under way: nothing to keep it for.
                if (!onScreen && !pairing) {
                    phase = Phase.IDLE
                    runCatching { result.socket.close() }
                    return
                }
                start(result.socket, result.target)
            }
            is PhoneFinder.Result.Failed -> {
                phase = Phase.IDLE
                if (pairing) {
                    main.postDelayed(nextTry, LinkPolicy.PAIRING_EVERY_MS)
                    return
                }
                val next = policy.failed()
                if (next == null) phone.away(Failure.away(result.why)) else main.postDelayed(nextTry, next)
            }
        }
    }

    private fun start(socket: BluetoothSocket, target: PhoneFinder.Target) {
        phase = Phase.LINKED
        this.target = target
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull().orEmpty()
        val link = Link(Protocol.hello(Role.WATCH, version, Build.MODEL.orEmpty()), keyBook)
        lateinit var self: LinkPump
        self = LinkPump(link, StreamTransport(socket.inputStream, socket.outputStream) { runCatching { socket.close() } }) { event ->
            main.post { if (pump === self) onEvent(event) }
        }
        pump = self
        Thread({ self.run() }, "PhoneLink-read").apply { isDaemon = true }.start()
    }

    private fun onEvent(event: Link.Event) {
        when (event) {
            is Link.Event.PairDigits -> phone.pairingDigits(event.digits)
            is Link.Event.Paired -> paired(event)
            is Link.Event.Open -> {
                phase = Phase.OPEN
                policy.opened()
                Log.i(TAG, "The session is open with ${event.peer.device}, phone app ${event.peer.appVersion}")
                phone.opened(event.peer)
                scheduleClose()
            }
            is Link.Event.Received -> received(event.message)
            is Link.Event.Closed -> closed(event.why)
        }
    }

    private fun paired(event: Link.Event.Paired) {
        val at = target ?: return
        pairing = false
        val kept = KeptPairing(
            own = event.pairing.own,
            peerKey = event.peerKey,
            peerDevice = event.peer.device,
            address = at.address,
            appId = at.appId,
            pairedAt = System.currentTimeMillis(),
        )
        worker.post { runCatching { keys.save(kept) }.onFailure { Log.w(TAG, "Could not keep the phone's keys", it) } }
        Log.i(TAG, "Paired with ${event.peer.device} (${at.appId})")
        phone.pairingDone(kept)
    }

    private fun received(message: Message) {
        if (message is NowPlaying) {
            phone.nowPlayingArrived(message)
            return
        }
        val id = message.requestId
        if (id == 0) return
        waiting.remove(id)?.let {
            main.removeCallbacks(it.timeout)
            it.onAnswer(message)
        }
    }

    private fun closed(why: Link.Why) {
        val wasOpen = phase == Phase.OPEN
        phase = Phase.IDLE
        pump = null
        main.removeCallbacks(closeNow)
        Log.i(TAG, "The link closed: $why")
        // Nothing more will answer: each screen waiting says so.
        val left = waiting.values.toList()
        waiting.clear()
        left.forEach {
            main.removeCallbacks(it.timeout)
            it.onFail(Problem.TIMED_OUT)
        }
        if (why is Link.Why.PairingRefused) {
            if (pairing) {
                pairing = false
                phone.pairingRefused()
            }
            phone.away(AwayReason.NOT_PAIRED)
            return
        }
        if (pairing) {
            // The phone's pairing page may not be open yet: the next try is in a moment.
            main.postDelayed(nextTry, if (why is Link.Why.ClosedHere) 0 else LinkPolicy.PAIRING_EVERY_MS)
            return
        }
        if (why is Link.Why.ClosedHere) {
            phone.closedHere()
            return
        }
        Failure.away(why)?.let {
            phone.away(it)
            return
        }
        if (!onScreen) {
            phone.closedHere()
            return
        }
        val next = if (wasOpen) policy.dropped() else policy.failed()
        if (next == null) phone.away(AwayReason.UNKNOWN) else main.postDelayed(nextTry, next)
    }

    private fun scheduleClose() {
        main.removeCallbacks(closeNow)
        LinkPolicy.closeAfter(onScreen, dim)?.let { main.postDelayed(closeNow, it) }
    }

    private fun closeLink(reason: ByeReason) {
        main.removeCallbacks(nextTry)
        when (phase) {
            Phase.TRYING -> phase = Phase.IDLE
            Phase.LINKED, Phase.OPEN -> pump?.let { p -> worker.post { p.close(reason) } }
            Phase.IDLE -> Unit
        }
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.extensions.isInternetConnected
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repairs songs whose stored loudness is missing, so loudness normalisation can level them.
 *
 * WHY THIS EXISTS. Normalisation only ever attenuates, so a track with no stored loudness cannot be
 * levelled at all. Until it is repaired it falls back to a presumed value, which keeps it from
 * blaring but is a guess. This puts the real number back.
 *
 * WHAT IT WILL NOT DO, each of which is a way this could have gone badly wrong:
 *  - It never touches songs that simply have no format row. Those are not broken; a format row is
 *    written with loudness the first time a song is played. Confusing the two would have meant
 *    tens of thousands of requests instead of a few hundred.
 *  - It never writes any column except loudnessDb, via a targeted UPDATE guarded on IS NULL.
 *  - It never repairs the song that is currently playing. After the presumed-loudness fallback an
 *    unrepaired track sits at heavy attenuation, so writing its real value mid-track would make it
 *    jump louder under the listener. It is picked up on the next run instead.
 *  - It never asks the clients after VISIONOS faster than [pacing] lets it, nor at all while
 *    YouTube is refusing the network (LoudnessPacing).
 *  - It never runs without the user asking, and it stops the moment they say stop.
 */
@Singleton
class LoudnessRepair @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /**
     * Incremented for every run. A cancelled coroutine keeps unwinding after cancel() returns, so
     * without this its finally block can publish a stale "stopped" result over the state of a run
     * the user has already started. Only the run holding the current token may publish.
     */
    private val generation = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Ids that answered "no loudness available" this session.
     *
     * Kept so pressing the button again does not re-ask the same hopeless questions. Deliberately
     * in memory only: a restart is a cheap and obvious way for the user to force a full retry, and
     * it needs no new preference key.
     */
    private val unavailable = mutableSetOf<String>()

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    sealed interface State {
        data object Idle : State
        data class Running(val done: Int, val total: Int, val repaired: Int) : State
        data class Finished(
            val repaired: Int,
            val unavailable: Int,
            val failed: Int,
            val stoppedEarly: Boolean,
        ) : State

        data object Offline : State
        data object NothingToDo : State

        /** Too many consecutive failures. Almost always rate limiting, so it stops rather than digs in. */
        data class Blocked(val repaired: Int) : State
    }

    /**
     * Still working, including the part after cancel() where it is unwinding.
     *
     * [Job.isActive] is the obvious spelling and the wrong one. Cancelling flips it to false at
     * once, while the coroutine keeps going until it reaches a suspension point and then runs its
     * catch block, which is where the stopped-early result is published from. Between those two
     * moments isActive says "not running" about a run that is still holding the network and still
     * writing to [unavailable], so [start] would happily begin a second one alongside it.
     *
     * isCompleted is false for both active and cancelling, and true only once the body has
     * actually finished, which is the question being asked here. A null job, meaning nothing has
     * ever run, compares false and is correctly not running.
     */
    val isRunning: Boolean get() = job?.isCompleted == false

    /**
     * Provides the id that must not be touched, because it is playing right now.
     *
     * A provider rather than a value, so it is read fresh for every song instead of being captured
     * once when the scan starts.
     */
    @Volatile
    var nowPlayingIdProvider: () -> String? = { null }

    /**
     * The pace of the clients a song's lookup asks after VISIONOS gave no loudness: over this run,
     * and over the last minute whichever run that was. See LoudnessPacing.
     */
    private val pacing = LoudnessPacing()

    fun start() {
        if (isRunning) return
        val token = generation.incrementAndGet()
        _state.value = State.Running(done = 0, total = 0, repaired = 0)
        pacing.newRun()

        // Publishes only if this run is still the current one.
        fun publish(s: State) {
            if (generation.get() == token) _state.value = s
        }

        job = scope.launch {
            var repaired = 0
            var unavailableCount = 0
            var failed = 0
            var consecutiveFailures = 0

            try {
                if (!context.isInternetConnected()) {
                    publish(State.Offline)
                    return@launch
                }

                // Called straight on the database, which delegates to the DAO. Note query {} is
                // fire and forget on an executor and returns Unit, so it cannot be used to read.
                val candidates = database.formatIdsMissingLoudness()
                    .filterNot { it in unavailable }

                if (candidates.isEmpty()) {
                    publish(nothingLeftState(unavailableCount))
                    return@launch
                }

                Log.i(TAG, "Repairing loudness for ${candidates.size} songs")
                publish(State.Running(0, candidates.size, 0))

                candidates.forEachIndexed { index, id ->
                    if (!isActive) return@forEachIndexed

                    // Leave the playing track alone. See the class comment.
                    if (id == nowPlayingIdProvider()) {
                        publish(State.Running(index + 1, candidates.size, repaired))
                        return@forEachIndexed
                    }

                    when (val result = YTPlayerUtils.loudnessFor(id, REQUEST_TIMEOUT_MS) { extra -> turnFor(extra) }) {
                        is YTPlayerUtils.LoudnessResult.Found -> {
                            consecutiveFailures = 0
                            // Checked again rather than relying on the check before the request:
                            // the lookup can take a while, several clients at their pace, and the
                            // queue may have moved onto this very song while it was in flight.
                            if (id != nowPlayingIdProvider() &&
                                database.fillMissingLoudness(id, result.loudnessDb) > 0
                            ) {
                                repaired++
                            }
                        }

                        is YTPlayerUtils.LoudnessResult.Unavailable -> {
                            consecutiveFailures = 0
                            unavailable += id
                            unavailableCount++
                        }

                        // Every client turned it away or failed, a request out of time included.
                        is YTPlayerUtils.LoudnessResult.Failed -> {
                            failed++
                            consecutiveFailures++
                            if (consecutiveFailures >= FAILURE_ABORT_THRESHOLD) {
                                Log.w(TAG, "Stopping: $consecutiveFailures failures in a row")
                                publish(State.Blocked(repaired))
                                return@launch
                            }
                        }
                    }

                    publish(State.Running(index + 1, candidates.size, repaired))

                    // Paced on purpose. These are sequential anonymous requests against YouTube's
                    // player endpoint and the point is to be unremarkable, not fast. A few hundred
                    // songs at this rate is about a minute.
                    if (index < candidates.lastIndex) delay(REQUEST_GAP_MS)
                }

                publish(
                    State.Finished(
                        repaired = repaired,
                        unavailable = unavailableCount,
                        failed = failed,
                        stoppedEarly = !isActive,
                    )
                )
                Log.i(TAG, "Loudness repair done: $repaired repaired, $unavailableCount unavailable, $failed failed, ${pacing.extrasThisRun} requests to other clients")
            } catch (e: Exception) {
                // Cancellation lands here too; report what was achieved rather than losing it.
                Log.w(TAG, "Loudness repair ended early", e)
                publish(State.Finished(repaired, unavailableCount, failed, stoppedEarly = true))
            }
        }
    }

    /**
     * Holds a request of a song's lookup until [pacing] lets it go, and says whether it may go at
     * all. A song's first request always goes; another client is not asked while YouTube is
     * refusing this network, nor once this run has asked as many as it may.
     */
    private suspend fun turnFor(extra: Boolean): Boolean {
        while (true) {
            when (val turn = pacing.turn(SystemClock.elapsedRealtime(), extra, Throttle.isBlocked)) {
                LoudnessPacing.Turn.Go -> return true
                LoudnessPacing.Turn.Stop -> return false
                is LoudnessPacing.Turn.Wait -> delay(turn.ms)
            }
        }
    }

    /**
     * Distinguishes "there is genuinely nothing missing" from "everything left already answered
     * that it has no loudness". The settings count cannot tell them apart, because an unavailable
     * song keeps its null row, so without this the row would claim every song is fine while still
     * advertising a number.
     */
    private fun nothingLeftState(unavailableCount: Int): State =
        if (unavailable.isEmpty()) State.NothingToDo
        else State.Finished(repaired = 0, unavailable = unavailable.size, failed = 0, stoppedEarly = false)

    /**
     * Asks it to stop. It is not stopped when this returns.
     *
     * The job is deliberately kept rather than dropped. Nulling it here was the same bug as
     * reading isActive: it made [isRunning] answer false while the old run was still unwinding,
     * so the toggle in settings could start a second run over the top of the first. The reference
     * stays until [start] replaces it, and the cancelled run publishes what it managed to do.
     */
    fun cancel() {
        job?.cancel()
    }

    /** Clears a finished result so the settings row returns to its resting state. */
    fun acknowledge() {
        if (!isRunning) _state.value = State.Idle
    }

    companion object {
        private const val TAG = "LoudnessRepair"

        /**
         * Gap between requests, in milliseconds.
         *
         * Not tuned for speed. 355 songs at this rate is roughly 2 minutes, which is a reasonable
         * price for never being the reason an account gets rate limited.
         */
        private const val REQUEST_GAP_MS = 350L

        /** How long each request of a song's lookup may take: each client's, not the lookup's as a whole. */
        private const val REQUEST_TIMEOUT_MS = 15_000L

        /**
         * Consecutive failures before giving up entirely.
         *
         * A handful of songs failing is normal, they may be region locked or withdrawn. A long
         * unbroken run of failures means something systemic, most likely rate limiting, and
         * hammering it hundreds more times is the worst possible response.
         */
        private const val FAILURE_ABORT_THRESHOLD = 8
    }
}

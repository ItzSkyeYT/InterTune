/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dd3boh.outertune.R
import com.dd3boh.outertune.extensions.currentMetadata
import com.dd3boh.outertune.extensions.shouldShowPlayButton
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.playback.CastSession
import com.dd3boh.outertune.playback.MusicService
import com.dd3boh.outertune.cast.CastProtocol
import com.dd3boh.outertune.ui.player.LocalOutput
import com.dd3boh.outertune.ui.theme.CoverAccent
import com.dd3boh.outertune.ui.theme.extractThemeSource
import com.google.material.color.hct.Hct
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.OutputKind
import dev.skye.intertune.wearlink.Repeat
import dev.skye.intertune.wearlink.SongColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What plays, told to one watch: right after its session opens, then on each change, never more
 * than four times a second and never for the position alone (see [PushGate]). The song is the
 * player's, or after a cold start the saved queue's, which is what the phone's own player shows
 * then. Its colours are worked out from the cover as the phone's player works out its own.
 *
 * Main thread. Listens to the player, the volume, the outputs and the cast while it runs, and
 * to nothing once [stop] is called.
 */
internal class WatchNowPlaying(
    private val context: Context,
    private val service: MusicService,
    private val scope: CoroutineScope,
    private val send: (NowPlaying) -> Unit,
) : Player.Listener {
    private val gate = PushGate(minGapMs = 250, clock = SystemClock::elapsedRealtime)
    private val audio = context.getSystemService<AudioManager>()
    private val main = Handler(Looper.getMainLooper())

    /** Goes up at each change of the queue's songs, so the watch knows its copy of the queue is old. */
    private var queueVersion = 1
    private var seekPending = false

    private var songId: String? = null
    private var liked = false
    private var inLibrary = false
    private var rowJob: Job? = null

    private var colors: SongColors? = null
    private var colorsJob: Job? = null

    /** Until then a song change waits for its colours, so the watch changes colour once, not twice. */
    private var colorsDeadline = 0L
    private var holding = false

    private var castJob: Job? = null
    private var running = false

    private val volumeChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) == AudioManager.STREAM_MUSIC) changed()
        }
    }
    private var volumeRegistered = false

    private val outputs = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = changed()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = changed()
    }

    fun start() {
        if (running) return
        running = true
        service.player.addListener(this)
        volumeRegistered = runCatching {
            ContextCompat.registerReceiver(context, volumeChanged, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        runCatching { audio?.registerAudioDeviceCallback(outputs, main) }
        castJob = service.castSession?.let { cast -> scope.launch { cast.state.collect { changed() } } }
        gate.reset()
        changed()
    }

    fun stop() {
        if (!running) return
        running = false
        service.player.removeListener(this)
        if (volumeRegistered) runCatching { context.unregisterReceiver(volumeChanged) }
        volumeRegistered = false
        runCatching { audio?.unregisterAudioDeviceCallback(outputs) }
        castJob?.cancel()
        rowJob?.cancel()
        colorsJob?.cancel()
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) queueVersion++
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) seekPending = true
    }

    override fun onEvents(player: Player, events: Player.Events) = changed()

    /** Something may have changed: worked out again, and told if it did. */
    private fun changed() {
        if (!running) return
        val song = song()
        if (song?.id != songId) newSong(song)
        // A new song waits a moment for its colours, then goes without them; they follow.
        if (colorsJob?.isActive == true && SystemClock.elapsedRealtime() < colorsDeadline) {
            if (!holding) {
                holding = true
                scope.launch {
                    delay((colorsDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(1))
                    holding = false
                    changed()
                }
            }
            return
        }
        val state = build(song)
        // A seek is told, and so is a clock the watch ran on while the song buffered, once it is
        // more than a moment out: nothing else about the position is.
        val seek = seekPending || gate.drift(state) > DRIFT_MS
        seekPending = false
        decide(gate.offer(state, seek))
    }

    private fun decide(decision: PushGate.Decision) {
        when (decision) {
            is PushGate.Decision.Now -> send(decision.nowPlaying)
            is PushGate.Decision.Later -> scope.launch {
                delay(decision.delayMs)
                if (running) decide(gate.due(build(song())))
            }
            PushGate.Decision.Nothing -> Unit
        }
    }

    private fun newSong(song: MediaMetadata?) {
        songId = song?.id
        liked = song?.liked == true
        inLibrary = song?.inLibrary != null
        rowJob?.cancel()
        colorsJob?.cancel()
        colors = null
        if (song == null) return
        // Liked and in the library as the database has them now, followed while the song plays.
        rowJob = scope.launch {
            service.database.song(song.id).collect { row ->
                if (row == null) return@collect
                liked = row.song.liked
                inLibrary = row.song.inLibrary != null
                changed()
            }
        }
        colorsDeadline = SystemClock.elapsedRealtime() + COLORS_WAIT_MS
        colorsJob = scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { colorsOf(song) }.onFailure { Log.w(TAG, "No colours for the watch: ${it.message}") }.getOrNull() }
            if (songId == song.id) {
                colors = found
                // Told at once, even before the wait is over.
                colorsDeadline = 0
                changed()
            }
        }
    }

    /** The song the phone's player shows: the player's, or the saved queue's before anything is loaded. */
    private fun song(): MediaMetadata? =
        service.player.currentMetadata ?: runCatching { service.queueBoard.getCurrentQueue()?.getCurrentSong() }.getOrNull()

    private fun build(song: MediaMetadata?): NowPlaying {
        val player = service.player
        val loaded = player.currentMediaItem != null
        val queue = service.queueBoard.getCurrentQueue()
        val duration = player.duration.takeIf { loaded && it != C.TIME_UNSET && it > 0 } ?: ((song?.duration ?: 0).coerceAtLeast(0) * 1000L)
        val (volume, volumeMax) = volume(player)
        val (outputKind, outputName) = output()
        return NowPlaying(
            song = song?.toItem(),
            // As the phone's own play button: buffering still counts as playing.
            playing = loaded && !player.shouldShowPlayButton(),
            positionMs = if (loaded) player.currentPosition.coerceAtLeast(0) else queue?.lastSongPos?.takeIf { it > 0 } ?: 0,
            positionAgeMs = 0,
            durationMs = duration,
            speed = player.playbackParameters.speed,
            liked = liked,
            inLibrary = inLibrary,
            shuffle = if (loaded) player.shuffleModeEnabled else queue?.shuffled == true,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> Repeat.ALL
                Player.REPEAT_MODE_ONE -> Repeat.ONE
                else -> Repeat.OFF
            },
            queueTitle = queue?.title.orEmpty(),
            queueVersion = queueVersion,
            queueIndex = if (loaded) player.currentMediaItemIndex else runCatching { queue?.getQueuePosShuffled() }.getOrNull()?.coerceAtLeast(0) ?: 0,
            queueSize = if (loaded) player.mediaItemCount else queue?.getSize() ?: 0,
            volume = volume,
            volumeMax = volumeMax,
            colors = colors,
            outputKind = outputKind,
            outputName = outputName,
        )
    }

    /**
     * The phone's music volume and its top, or a receiver's 0 to 100 while casting; no range at
     * all from a receiver that keeps its own volume.
     */
    private fun volume(player: Player): Pair<Int, Int> {
        if (service.isCasting) {
            val top = player.deviceInfo.maxVolume
            return if (top > 0) player.deviceVolume.coerceIn(0, top) to top else 0 to 0
        }
        val manager = audio ?: return 0 to 0
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC) to manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    /** Where the music goes, in the words the phone's own output button uses. */
    private fun output(): Pair<OutputKind, String> {
        val casting = service.castSession?.state?.value as? CastSession.State.Casting
        if (casting != null) {
            val device = casting.device
            val screen = when (device.protocol) {
                CastProtocol.FCAST -> true
                CastProtocol.DLNA -> false
                // As the cast picker draws them: a screen unless the device says it only plays sound.
                CastProtocol.CHROMECAST, CastProtocol.AIRPLAY -> !device.audioOnly
            }
            return (if (screen) OutputKind.CAST_SCREEN else OutputKind.CAST_SPEAKER) to device.name
        }
        val local = LocalOutput.of(
            audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().map { it.type to it.productName?.toString().orEmpty() },
        )
        val kind = when (local.kind) {
            LocalOutput.Kind.PHONE -> OutputKind.PHONE
            LocalOutput.Kind.BLUETOOTH -> OutputKind.BLUETOOTH
            LocalOutput.Kind.WIRED -> OutputKind.WIRED
            LocalOutput.Kind.OTHER -> OutputKind.OTHER
        }
        val name = local.name ?: context.getString(
            when (local.kind) {
                LocalOutput.Kind.WIRED -> R.string.output_wired
                LocalOutput.Kind.OTHER -> R.string.output_cable
                else -> R.string.output_this_phone
            },
        )
        return kind to name
    }

    /**
     * The song's four colours from its cover, as MainActivity works out the phone's own: the
     * 100 px thumbnail, its theme colour, and the dark scheme CoverAccent makes of it.
     */
    private suspend fun colorsOf(song: MediaMetadata): SongColors? {
        val model = song.getThumbnailModel(100, 100) ?: return null
        val bitmap = context.imageLoader.execute(ImageRequest.Builder(context).data(model).allowHardware(false).build()).image?.toBitmap() ?: return null
        val scheme = CoverAccent.scheme(Hct.fromInt(bitmap.extractThemeSource().toArgb()), dark = true)
        return SongColors(scheme.primary, scheme.onPrimary, scheme.primaryContainer, scheme.onPrimaryContainer)
    }

    private companion object {
        const val TAG = "WatchLink"
        const val COLORS_WAIT_MS = 300L
        const val DRIFT_MS = 1_500L
    }
}

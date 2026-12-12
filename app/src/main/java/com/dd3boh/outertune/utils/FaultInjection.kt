/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.PersistableBundle
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import com.dd3boh.outertune.BuildConfig
import com.zionhuang.innertube.models.ResponseContext
import com.zionhuang.innertube.models.response.PlayerResponse
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Faults made on purpose, for debug builds only: the developer options' "DEBUG: Make playback
 * fail" row. How a phone shows that the player keeps the music going through a server that does
 * not answer, without waiting for a bad day like 20 Oct 2026.
 *
 * In memory only, off at every start, and never in a release: [enabled] is the build's own flag,
 * and nothing is added to any client or decoder when it is off.
 */
@OptIn(UnstableApi::class)
object FaultInjection {
    enum class Mode(val words: String) {
        NONE("Off"),
        HEAD_HANGS("The stream check hangs"),
        PLAYER_HANGS_VISIONOS("/player hangs for VISIONOS"),
        STREAM_STOPS("The stream stops after 1 MB, once"),
        STREAM_403("The stream gets 403 after 1 MB"),
        SONG_GONE("The next song fetched is gone from YouTube"),
        SONG_NOT_HERE("The next song fetched isn't available in your country"),
        TURNED_AWAY("YouTube turns the connection away"),
        NOT_AUDIO("The stream answers with a page, not audio"),
        FIRST_NODE_SILENT("The stream's own server gives no answer"),
        EVERY_NODE_SILENT("No server of the stream gives an answer"),
        DECODER_DIES("The Opus decoder dies 15 s into a song"),
        SITE_KNOWS_CRASH("The site knows the crash reported, fixed in the next version"),
    }

    /** Where an interceptor sits. */
    enum class Target { CHECK, STREAM }

    private const val TAG = "FaultInjection"
    private const val ONE_MB = 1024L * 1024

    /** How long a /player request made to hang waits before it fails, as ktor's own limit once did. */
    const val PLAYER_HANG_MS = 30_000L

    /** How much sound an Opus decoder puts out before [Mode.DECODER_DIES] has it die: see [DyingDecoder]. */
    const val DECODER_LIFE_US = 15_000_000L

    /** Only the debug app and the Preview have the row, and only they obey it. */
    @Volatile
    internal var enabled: Boolean = BuildConfig.DEV_BUILD

    @Volatile
    var mode: Mode = Mode.NONE
        private set

    private val delivered = AtomicLong(0)
    private val stalled = AtomicBoolean(false)

    @Volatile
    private var refused: String? = null

    /** The song [Mode.SONG_GONE] fell on: see [callsGone]. */
    @Volatile
    private var gone: String? = null

    fun set(mode: Mode) {
        if (!enabled) return
        this.mode = mode
        delivered.set(0)
        stalled.set(false)
        refused = null
        gone = null
        Log.w(TAG, "fault injection: ${mode.words}")
    }

    /**
     * YouTube's words for the song [callsGone] fails: gone, or, with [Mode.SONG_NOT_HERE], not offered in this country,
     * which the player's refusal note (Unreleased.REFUSALS_SAY_WHY) names with its own words and no report button.
     */
    fun goneWords(): String =
        if (mode == Mode.SONG_NOT_HERE) "The uploader has not made this video available in your country (fault injection)"
        else "This video is not available (fault injection)"

    /**
     * Whether the player's fetch of [videoId] fails as a song every client calls gone
     * ([Mode.SONG_GONE]): the first song whose stream is fetched once the mode is on, and from
     * then on that one only, so that a queue can be played up to it and past it, as past a real
     * one (issue #82, GoneSkip). Put a song next with Play next after choosing the mode.
     */
    fun callsGone(videoId: String): Boolean {
        if (!enabled || (mode != Mode.SONG_GONE && mode != Mode.SONG_NOT_HERE)) return false
        val first = synchronized(this) { gone ?: videoId.also { gone = it } }
        if (first == videoId) Log.w(TAG, "fault injection: $videoId is called gone")
        return first == videoId
    }

    /**
     * A cold start from a media button, slowed or emptied (issue #98). The row above is lost with
     * the process, so this one is a file in the app's own files, written from the shell while the
     * app is closed: `adb shell run-as <debug package> sh -c 'echo "slow 12000" > files/fault-resume'`.
     * "slow <ms>" holds the resumption that long, "empty" finds no saved queue, and "nohold" with
     * either leaves out the placeholder notification of MediaButtonStart, as before it.
     * "slowcreate <ms>" holds MusicService.onCreate that long before anything else, a service that
     * starts slowly (issue #229's first road: the guard's look must still come before Android's
     * time is up). "refreshonstop" has the app swiped away send the notification's buttons again
     * just after the service stopped, before media3 has heard of the pause, which has media3 ask a
     * service that is gone for the foreground (issue #345); with "nohold" the start that comes of it
     * is left alone too, as before MusicService.settleStartSelf. "holdmain <ms>" holds the main
     * thread that long as the resumption hands its queue to media3, the phone of issue #414: media3's
     * notification and the guard's look wait behind it, and the side look must meet the start.
     * Removed with `rm files/fault-resume`. Read only by a debug build.
     */
    class ResumeFault(
        val delayMs: Long,
        val empty: Boolean,
        val noHold: Boolean,
        val createDelayMs: Long = 0L,
        val refreshOnStop: Boolean = false,
        val holdMainMs: Long = 0L,
    )

    fun resumeFault(context: Context): ResumeFault? {
        if (!enabled) return null
        val text = runCatching { File(context.filesDir, "fault-resume").takeIf { it.isFile }?.readText() }.getOrNull() ?: return null
        return resumeFaultOf(text)?.also { Log.w(TAG, "fault injection: resumption ${text.trim()}") }
    }

    /** The words of files/fault-resume, read; null when there are none. */
    internal fun resumeFaultOf(text: String): ResumeFault? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        fun msAfter(word: String) = words.indexOf(word).takeIf { it >= 0 }?.let { words.getOrNull(it + 1)?.toLongOrNull() } ?: 0L
        return ResumeFault(
            delayMs = msAfter("slow"), empty = "empty" in words, noHold = "nohold" in words, createDelayMs = msAfter("slowcreate"),
            refreshOnStop = "refreshonstop" in words, holdMainMs = msAfter("holdmain"),
        )
    }

    /** The songs [setAside] named "gone": see [goneAgain]. */
    private val stillGone: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * Songs to set aside as gone when the player's service starts, so that a phone can show what a
     * play somebody starts does with one (AskedFor): it asks YouTube once more. One song id a line,
     * written from the shell while the app is closed, the song played once before so the library
     * has its row: `adb shell run-as <debug package> sh -c 'echo <song id> > files/fault-set-aside'`.
     * Each is noted as YouTube calling it gone on the account's word with no copy found would note
     * it. An id followed by "gone" is also called gone again whenever it is asked for, until the app
     * is closed ([goneAgain]): a song that really is gone. The file is read once and removed. Read
     * only by a debug build.
     */
    fun setAside(context: Context): List<String> {
        if (!enabled) return emptyList()
        val file = File(context.filesDir, "fault-set-aside")
        val text = runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull() ?: return emptyList()
        file.delete()
        val lines = setAsideOf(text)
        lines.filter { it.second }.forEach { stillGone += it.first }
        Log.w(TAG, "fault injection: set aside as gone: ${lines.joinToString { (id, gone) -> if (gone) "$id (called gone again)" else id }}")
        return lines.map { it.first }
    }

    /** The lines of files/fault-set-aside, read: each song id, and whether "gone" follows it. */
    internal fun setAsideOf(text: String): List<Pair<String, Boolean>> = text.lines().mapNotNull { line ->
        val words = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        words.firstOrNull()?.takeIf { it.matches(SONG_ID) }?.let { it to (words.getOrNull(1) == "gone") }
    }

    /** Whether [videoId] is a song [setAside] named "gone", which every walk of it is to call gone again. */
    fun goneAgain(videoId: String): Boolean = enabled && videoId in stillGone

    private val SONG_ID = Regex("[A-Za-z0-9_-]{6,32}")

    /** Whether a /player request of [client] is to hang. */
    fun hangsPlayer(clientName: String, isVisionosItself: Boolean): Boolean =
        enabled && mode == Mode.PLAYER_HANGS_VISIONOS && clientName == "VISIONOS" && isVisionosItself

    /**
     * [answer], a client's /player answer as the walk is to judge it. In [Mode.TURNED_AWAY] it is
     * the song gone in YouTube's words, whatever really came back, so the day every client turned
     * the connection away (issues #376 and #380) can be played out on an emulator and the fix for
     * it watched: the walk goes on to ask YouTube Music's web client as a visitor, at once and
     * then every few minutes, exactly as it did that day. The web clients ([askedForReal]: the
     * chain's and the account's) are asked for real, being the ones that still played. A request
     * that never got an answer stays the network's: the fault is in YouTube's answers, not in the
     * connection.
     */
    fun turnedAway(answer: Result<PlayerResponse>, askedForReal: Boolean): Result<PlayerResponse> =
        if (enabled && mode == Mode.TURNED_AWAY && !askedForReal && answer.isSuccess) Result.success(turnedAwayAnswer) else answer

    /** What [Mode.TURNED_AWAY] answers in a client's place: the song gone, as every client said on 5 Dec 2026. */
    private val turnedAwayAnswer = PlayerResponse(
        responseContext = ResponseContext(visitorData = null, serviceTrackingParams = null),
        playabilityStatus = PlayerResponse.PlayabilityStatus("UNPLAYABLE", "This video is not available"),
        playerConfig = null,
        streamingData = null,
        videoDetails = null,
        playbackTracking = null,
    )

    /** Added to a client only when [enabled]. */
    fun interceptor(target: Target): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val now = mode
        when {
            !enabled || now == Mode.NONE -> chain.proceed(request)
            target == Target.CHECK && now == Mode.HEAD_HANGS && request.method == "HEAD" -> {
                // A server that takes the request and never answers: given up on only by a
                // cancel or the read limit, as a real one is.
                hang(chain)
                throw SocketTimeoutException("fault injection: the check hung")
            }
            // A server that never takes the connection (#353): an address's own, which its second
            // server stands in for (StreamNodes), or every one. On the check and on the player alike.
            (now == Mode.FIRST_NODE_SILENT || now == Mode.EVERY_NODE_SILENT) && silent(request, now) -> {
                Log.w(TAG, "fault injection: no answer from the stream's server")
                throw SocketTimeoutException("fault injection: failed to connect to a stream host")
            }
            target == Target.STREAM && now == Mode.STREAM_403 && request.url.toString() == refused ->
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden (fault injection)")
                    .body("".toResponseBody(null))
                    .build()
            // What a network, a VPN or an ad blocker answering in YouTube's place sends: a page with a
            // 200, which no extractor reads (a Discord report of 7 Nov 2026, "Source error (3003)").
            target == Target.STREAM && now == Mode.NOT_AUDIO ->
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/html")
                    .body("<!doctype html><html><body><h1>This site is blocked</h1><p>fault injection</p></body></html>".toResponseBody(null))
                    .build()
            target == Target.STREAM && (now == Mode.STREAM_STOPS || now == Mode.STREAM_403) -> {
                val response = chain.proceed(request)
                val body = response.body ?: return@Interceptor response
                response.newBuilder().body(Counted(body, chain, request.url.toString(), now)).build()
            }
            else -> chain.proceed(request)
        }
    }

    /** Whether [request] goes to a server [mode] makes silent: the address's own, or any stream server. */
    internal fun silent(request: okhttp3.Request, mode: Mode): Boolean {
        if (request.method != "GET" && request.method != "HEAD") return false
        return when (mode) {
            Mode.FIRST_NODE_SILENT -> StreamNodes.second(request.url) != null
            Mode.EVERY_NODE_SILENT -> request.url.host.endsWith(".googlevideo.com", ignoreCase = true)
            else -> false
        }
    }

    /**
     * The player's decoders, each Opus one wrapped so that [Mode.DECODER_DIES] can have it die as
     * c2.android.opus.decoder died on a Redmi 9 (#381): see [DyingDecoder]. Set on the service's
     * renderers only when [enabled].
     */
    fun codecs(real: MediaCodecAdapter.Factory): MediaCodecAdapter.Factory = MediaCodecAdapter.Factory { configuration ->
        val codec = real.createAdapter(configuration)
        if (configuration.format.sampleMimeType == MimeTypes.AUDIO_OPUS) DyingDecoder(codec) else codec
    }

    /**
     * An Opus decoder that, in [Mode.DECODER_DIES], dies once it has put out [DECODER_LIFE_US] of
     * sound since it started or was last flushed (a seek): 15 s into a song played from its start.
     * As the issue's did, from MediaCodec itself as a buffer is given back, which media3 takes for
     * the codec's own failure and stops the player on with its error 4003, "Decoder failed"; dead,
     * it cannot be flushed either ("Disable failed" in the issue's log). The real codec is given its
     * buffer back first and let go of as usual. Every call is passed on by hand: Kotlin's `by`
     * would leave out the interface's default methods.
     */
    internal class DyingDecoder(private val real: MediaCodecAdapter) : MediaCodecAdapter {
        /** The time of the first buffer put out since the start or the last flush, and of the latest. */
        private var firstUs: Long? = null
        private var lastUs = 0L
        @Volatile
        private var dead = false

        /** An IllegalStateException from MediaCodec, which media3 knows a codec's own failure by (MediaCodecRenderer.isMediaCodecException). */
        private fun died(where: String) = IllegalStateException("fault injection: the decoder died").apply {
            stackTrace = arrayOf(StackTraceElement("android.media.MediaCodec", where, null, -2)) + stackTrace
        }

        override fun dequeueOutputBufferIndex(bufferInfo: MediaCodec.BufferInfo): Int =
            real.dequeueOutputBufferIndex(bufferInfo).also {
                if (it >= 0) {
                    lastUs = bufferInfo.presentationTimeUs
                    if (firstUs == null) firstUs = lastUs
                }
            }

        override fun releaseOutputBuffer(index: Int, render: Boolean) {
            real.releaseOutputBuffer(index, render)
            val first = firstUs ?: return
            if (!dead && enabled && mode == Mode.DECODER_DIES && lastUs - first >= DECODER_LIFE_US) {
                dead = true
                Log.w(TAG, "fault injection: the Opus decoder dies after ${(lastUs - first) / 1000} ms of sound")
                throw died("releaseOutputBuffer")
            }
        }

        override fun flush() {
            if (dead) throw died("native_flush")
            firstUs = null
            real.flush()
        }

        override fun release() = real.release()
        override fun dequeueInputBufferIndex(): Int = real.dequeueInputBufferIndex()
        override fun getOutputFormat(): MediaFormat = real.outputFormat
        override fun getInputBuffer(index: Int): ByteBuffer? = real.getInputBuffer(index)
        override fun getOutputBuffer(index: Int): ByteBuffer? = real.getOutputBuffer(index)
        override fun queueInputBuffer(index: Int, offset: Int, size: Int, presentationTimeUs: Long, flags: Int) =
            real.queueInputBuffer(index, offset, size, presentationTimeUs, flags)
        override fun queueSecureInputBuffer(index: Int, offset: Int, info: CryptoInfo, presentationTimeUs: Long, flags: Int) =
            real.queueSecureInputBuffer(index, offset, info, presentationTimeUs, flags)
        override fun releaseOutputBuffer(index: Int, renderTimeStampNs: Long) = real.releaseOutputBuffer(index, renderTimeStampNs)
        override fun setOnFrameRenderedListener(listener: MediaCodecAdapter.OnFrameRenderedListener, handler: Handler) =
            real.setOnFrameRenderedListener(listener, handler)
        override fun registerOnBufferAvailableListener(listener: MediaCodecAdapter.OnBufferAvailableListener): Boolean =
            real.registerOnBufferAvailableListener(listener)
        override fun setOutputSurface(surface: Surface) = real.setOutputSurface(surface)
        @RequiresApi(35)
        override fun detachOutputSurface() = real.detachOutputSurface()
        override fun setParameters(params: Bundle) = real.setParameters(params)
        override fun setVideoScalingMode(scalingMode: Int) = real.setVideoScalingMode(scalingMode)
        override fun needsReconfiguration(): Boolean = real.needsReconfiguration()
        @RequiresApi(26)
        override fun getMetrics(): PersistableBundle = real.metrics
    }

    /**
     * The site's answer to a report while [Mode.SITE_KNOWS_CRASH] is on, given in place of sending anything: held, as a
     * crash it knows (issue #414) fixed in the version after this one ([nextVersion]), so the crash page's update note
     * can be seen with no report filed. Null otherwise, and always in a release build.
     */
    fun siteAnswer(): String? =
        if (enabled && mode == Mode.SITE_KNOWS_CRASH) {
            """{"held":true,"known":{"issue":414,"fixedIn":"${nextVersion(BuildConfig.VERSION_NAME)}"}}"""
        } else {
            null
        }

    /** The version after [name] by its numbers, its last part plus one: "0.13.6" for "0.13.5" or "0.13.5-debug". */
    internal fun nextVersion(name: String): String {
        val parts = Regex("""^\d{1,4}(\.\d{1,4}){0,3}""").find(name.trim())?.value?.split('.')?.map { it.toInt() }
            ?: return "999.0"
        return (parts.dropLast(1) + (parts.last() + 1)).joinToString(".")
    }

    /**
     * A mode of the row above set from the shell, for a run with nobody at the screen: the mode's
     * name in files/fault-mode, written while the app is closed:
     * `adb shell run-as <debug package> sh -c 'echo FIRST_NODE_SILENT > files/fault-mode'`. Read as
     * the player's service starts, and kept until removed (`rm files/fault-mode`). Read only by a
     * debug build.
     */
    fun modeFromFile(context: Context) {
        if (!enabled) return
        val text = runCatching { File(context.filesDir, "fault-mode").takeIf { it.isFile }?.readText()?.trim() }.getOrNull() ?: return
        Mode.entries.firstOrNull { it.name == text }?.let(::set)
    }

    private fun hang(chain: Interceptor.Chain) {
        val until = System.nanoTime() + chain.readTimeoutMillis().coerceAtLeast(1_000) * 1_000_000L
        while (System.nanoTime() < until) {
            if (chain.call().isCanceled()) throw IOException("Canceled")
            Thread.sleep(100)
        }
    }

    private class Counted(
        private val body: ResponseBody,
        private val chain: Interceptor.Chain,
        private val url: String,
        private val mode: Mode,
    ) : ResponseBody() {
        private val source: BufferedSource by lazy {
            object : ForwardingSource(body.source()) {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (delivered.get() >= ONE_MB) {
                        if (mode == Mode.STREAM_STOPS && stalled.compareAndSet(false, true)) {
                            Log.w(TAG, "fault injection: the stream stops coming in")
                            hang(chain)
                            throw SocketTimeoutException("fault injection: the stream stopped")
                        }
                        if (mode == Mode.STREAM_403 && refused == null) {
                            refused = url
                            Log.w(TAG, "fault injection: this address is refused from now on")
                            throw IOException("fault injection: connection reset before the 403")
                        }
                    }
                    val read = super.read(sink, byteCount)
                    if (read > 0) delivered.addAndGet(read)
                    return read
                }
            }.buffer()
        }

        override fun contentType() = body.contentType()

        override fun contentLength() = body.contentLength()

        override fun source(): BufferedSource = source

        override fun close() = body.close()
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.dd3boh.outertune.engine.PlayedTogether
import com.dd3boh.outertune.engine.PlayedTogetherFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * Fetching a pinned file, as the played-together lists' is fetched (Unreleased.PLAYED_TOGETHER): to a part file beside
 * its place, carried on from where it stopped (a Range request; a server that sends the whole file again starts it over),
 * then checked against its pinned size and SHA-256, unpacked, checked again, and only then renamed into place. A file
 * that does not check out is deleted, never read. Plain functions over OkHttp, so the tests run them against a local
 * server.
 */
object PinnedFetch {
    enum class Outcome {
        /** Fetched whole and checked. */
        DONE,

        /** Cut off (no connection, a timeout, stopped): the part is kept, the next try carries on from it. */
        CUT,

        /** The server refused (a 4xx or 5xx other than a resumable range's end): asked again later. */
        REFUSED,

        /** Fetched whole and not the pinned file: deleted. */
        WRONG,
    }

    /**
     * [url] into [part], carried on from [part]'s length, until it holds [bytes] bytes whose SHA-256 is [sha256].
     * [progress] hears the bytes held so far; [stopped] is asked between chunks.
     */
    fun fetch(
        client: OkHttpClient,
        url: String,
        part: File,
        bytes: Long,
        sha256: String,
        stopped: () -> Boolean = { false },
        progress: (Long) -> Unit = {},
    ): Outcome {
        part.parentFile?.mkdirs()
        if (part.length() > bytes) part.delete()
        var have = part.length()
        if (have < bytes) {
            val request = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
            try {
                client.newCall(request).execute().use { response ->
                    val append = when {
                        response.code == 206 && have > 0 -> true
                        response.code == 200 -> false
                        // Asked from the end of a whole part: nothing left to send.
                        response.code == 416 && have == bytes -> true
                        else -> return Outcome.REFUSED
                    }
                    if (!append) have = 0
                    val body = response.body ?: return Outcome.CUT
                    FileOutputStream(part, append).use { out ->
                        val input = body.byteStream()
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (stopped()) return Outcome.CUT
                            val n = input.read(buf)
                            if (n < 0) break
                            if (have + n > bytes) {
                                // More than the pinned file: not it.
                                out.close()
                                part.delete()
                                return Outcome.WRONG
                            }
                            out.write(buf, 0, n)
                            have += n
                            progress(have)
                        }
                    }
                }
            } catch (e: IOException) {
                return Outcome.CUT
            }
        }
        if (part.length() < bytes) return Outcome.CUT
        if (sha256Of(part) != sha256) {
            part.delete()
            return Outcome.WRONG
        }
        return Outcome.DONE
    }

    /**
     * [gz] unpacked to [target], through a temporary file checked against [bytes] and [sha256] before it is renamed into
     * place; [gz] deleted either way. False when the unpacked file is not the pinned one, which is deleted too.
     */
    fun unpack(gz: File, target: File, bytes: Long, sha256: String): Boolean {
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            GZIPInputStream(gz.inputStream().buffered(), 64 * 1024).use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > bytes) return false
                        out.write(buf, 0, n)
                    }
                }
            }
            if (tmp.length() != bytes || sha256Of(tmp) != sha256) return false
            target.delete()
            return tmp.renameTo(target)
        } catch (e: IOException) {
            return false
        } finally {
            tmp.delete()
            gz.delete()
        }
    }

    fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * The played-together file's download (Unreleased.PLAYED_TOGETHER): after the listener's yes only (the card above Quick
 * picks or Settings > Recommendations), on Wi-Fi, as one unique WorkManager job, so it waits for Wi-Fi, carries on after
 * the app is closed and tries again after a cut. What it is doing, for the screens: [state].
 */
object PlayedTogetherWork {
    private const val TAG = "PlayedTogether"
    private const val WORK = "played_together"

    sealed interface State {
        /** Not on the phone, nothing asked. */
        data object None : State

        /** Asked for, waiting for Wi-Fi (or for its turn). */
        data object Waiting : State

        /** Under way: [have] of [of] bytes. */
        data class Getting(val have: Long, val of: Long) : State

        /** On the phone, checked. */
        data object Ready : State

        /** The last try fetched a file that is not the pinned one, or the server refused: tried again on the next yes. */
        data class Failed(val wrongFile: Boolean) : State
    }

    private val _state = MutableStateFlow<State>(State.None)
    val state: StateFlow<State> = _state

    /** What the screens show now: the file's own presence first, then what the job said, then whether one waits. */
    fun refresh(context: Context) {
        if (PlayedTogether.ready(context)) {
            _state.value = State.Ready
            return
        }
        val current = _state.value
        if (current is State.Getting || current is State.Failed) return
        val waiting = runCatching {
            WorkManager.getInstance(context).getWorkInfosForUniqueWork(WORK).get(2, TimeUnit.SECONDS)
                .any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }
        }.getOrDefault(false)
        _state.value = if (waiting) State.Waiting else State.None
    }

    /** The listener said yes: get it, on Wi-Fi. */
    fun start(context: Context) {
        if (!PlayedTogether.on() || PlayedTogether.ready(context)) return refresh(context)
        val request = OneTimeWorkRequestBuilder<PlayedTogetherWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresStorageNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        _state.value = State.Waiting
    }

    /** Cancel, or Remove: the job stopped, then (Remove) the file and its parts gone. */
    fun stop(context: Context, remove: Boolean) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        if (remove) PlayedTogether.remove(context)
        _state.value = State.None
        refresh(context)
    }

    /** The job's own steps: fetch, check, unpack, check, put in place. */
    internal suspend fun download(context: Context, client: OkHttpClient, stopped: () -> Boolean): PinnedFetch.Outcome = withContext(Dispatchers.IO) {
        if (PlayedTogether.ready(context)) return@withContext PinnedFetch.Outcome.DONE
        val target = PlayedTogetherFile.file(context)
        val part = File(target.parentFile, PlayedTogetherFile.NAME + ".gz.part")
        _state.value = State.Getting(part.length(), PlayedTogetherFile.GZ_BYTES)
        val got = PinnedFetch.fetch(client, PlayedTogetherFile.URL, part, PlayedTogetherFile.GZ_BYTES, PlayedTogetherFile.GZ_SHA256, stopped) {
            _state.value = State.Getting(it, PlayedTogetherFile.GZ_BYTES)
        }
        if (got != PinnedFetch.Outcome.DONE) {
            Log.w(TAG, "The played-together file: $got")
            _state.value = if (got == PinnedFetch.Outcome.CUT) State.Waiting else State.Failed(wrongFile = got == PinnedFetch.Outcome.WRONG)
            return@withContext got
        }
        if (!PinnedFetch.unpack(part, target, PlayedTogetherFile.BYTES, PlayedTogetherFile.SHA256)) {
            Log.w(TAG, "The played-together file did not unpack to the pinned one")
            _state.value = State.Failed(wrongFile = true)
            return@withContext PinnedFetch.Outcome.WRONG
        }
        PlayedTogether.arrived()
        _state.value = State.Ready
        PinnedFetch.Outcome.DONE
    }

    internal val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }
}

/**
 * Runs [PlayedTogetherWork]'s download. No @HiltWorker, as LocalMatchWorker: WorkManager's default factory builds it. A cut
 * is tried again (WorkManager's backoff, the part kept); a refusal or a wrong file ends it until the next yes.
 */
class PlayedTogetherWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!PlayedTogether.on()) return Result.success()
        return when (PlayedTogetherWork.download(applicationContext, PlayedTogetherWork.client) { isStopped }) {
            PinnedFetch.Outcome.DONE -> Result.success()
            PinnedFetch.Outcome.CUT -> if (isStopped) Result.success() else Result.retry()
            PinnedFetch.Outcome.REFUSED, PinnedFetch.Outcome.WRONG -> Result.failure(workDataOf("why" to "refused"))
        }
    }
}

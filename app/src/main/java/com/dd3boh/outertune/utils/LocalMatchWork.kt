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
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dd3boh.outertune.constants.LocalFilesSimilarKey
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.LocalMatch
import com.dd3boh.outertune.db.entities.RelatedSongMap
import com.dd3boh.outertune.db.entities.SongVersionMap
import com.dd3boh.outertune.engine.LocalMatchPass
import com.dd3boh.outertune.engine.LocalMatcher
import com.dd3boh.outertune.migration.ImportSearch
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.downloadManager.SongFileIds
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Similar songs for your files (the 0.14 engine's local part, Unreleased.NEW_ENGINE; experiments/features/local-recs/
 * DESIGN.md): the files on the phone looked up on YouTube Music a few at a time (LocalMatcher, LocalMatchPass), and the
 * similar songs of those played or liked written against the file's own id, as a streamed song's are (recoverSong), so
 * the engine's pool reads them with no new source.
 *
 * On Wi-Fi with the battery not low only: every [EVERY_HOURS] hours from the app's start ([follow]), and a pass soon
 * after a scan or the switch turned on ([soon]). Every request goes as a visitor, never the account's: the search
 * (ImportSearch, as the import's and the room's), the id a file carries (get_queue sends no account), the match's
 * page and its related songs (nextAsVisitor, related as a visitor). Never the file, its name or its path.
 */
object LocalMatchWork {
    private const val TAG = "LocalMatch"

    /**
     * On unless turned off: his call (the design page). Only where it does something: the 0.14 engine, local media on, a
     * file with tags, on Wi-Fi. Local-only listeners can turn it off, and then nothing about a file is sent.
     */
    const val DEFAULT_ON = true

    /** Every two hours, which keeps a pass at a minute of work and a day under [LocalMatcher.DAY_ASKS]. */
    const val EVERY_HOURS = 2L

    /** A pass soon after a scan or the switch: once the app's own start-up requests are out of the way. */
    const val SOON_SECONDS = 30L

    private const val PERIODIC = "local_match"
    private const val SOON = "local_match_soon"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Whether Similar songs for your files is on, as [stored]. */
    fun on(stored: Boolean?): Boolean = stored ?: DEFAULT_ON

    /** Whether the engine's input points edges at files (LocalTwins): the flag and the switch. */
    fun twins(context: Context): Boolean = Unreleased.NEW_ENGINE && on(context.dataStore[LocalFilesSimilarKey])

    /** Whether files may be looked up now: the flag, the switch and local media. */
    fun allowed(context: Context): Boolean =
        twins(context) && context.dataStore.get(LocalLibraryEnableKey, true)

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.UNMETERED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** At the app's start: the passes while it is on, none while it is off. Off the main thread. */
    fun follow(context: Context) {
        val work = WorkManager.getInstance(context)
        if (!allowed(context)) {
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(SOON)
            return
        }
        val request = PeriodicWorkRequestBuilder<LocalMatchWorker>(EVERY_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints())
            .build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** A pass soon: new files after a scan, or the switch just turned on. Nothing while it is off. */
    fun soon(context: Context) {
        if (!allowed(context)) return
        val request = OneTimeWorkRequestBuilder<LocalMatchWorker>()
            .setInitialDelay(SOON_SECONDS, TimeUnit.SECONDS)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.KEEP, request)
        follow(context)
    }

    /** Turned off: no pass from now, and the one under way stops at its next request. */
    fun stop(context: Context) {
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(PERIODIC)
        work.cancelUniqueWork(SOON)
    }

    /** One pass at a time, whichever work started it. */
    internal val lock = Mutex()

    /** One pass: what the files leave to do, within the day's requests. Null when there was nothing to do. */
    internal suspend fun pass(context: Context, database: MusicDatabase, stopped: () -> Boolean = { false }): LocalMatchPass.Done? {
        val now = System.currentTimeMillis()
        val budget = minOf(LocalMatcher.PASS_ASKS, LocalMatcher.DAY_ASKS - database.localAsksSince(now - DAY_MS))
        if (budget <= 0) {
            Log.i(TAG, "Files on the phone: the day's requests are spent, the next pass goes on")
            return null
        }
        val artists = database.localFileArtists().groupBy({ it.songId }, { it.name })
        val files = database.localFiles().map {
            LocalMatcher.File(it.id, it.title, artists[it.id].orEmpty(), it.album, it.duration, it.localPath, it.liked, it.heardAt, it.addedAt)
        }
        val kept = database.localMatches().associate { it.songId to LocalMatcher.Kept(it.youtubeId, it.how, it.tags, it.matchedAt, it.listAt) }
        val plan = LocalMatcher.plan(files, kept, now)
        if (plan.isEmpty) return null
        val done = LocalMatchPass(
            search = ImportSearch::songs,
            songById = { id -> YouTube.queue(listOf(id)).getOrThrow().firstOrNull { it.id == id } },
            idInTags = { path -> File(path).takeIf { it.isFile }?.let { file -> file.inputStream().buffered().use { SongFileIds.read(file.name, it) } } },
            related = { id ->
                YouTube.nextAsVisitor(WatchEndpoint(videoId = id), YouTube.visitorData).getOrThrow().relatedEndpoint
                    ?.let { YouTube.related(it, anonymous = true).getOrThrow() }
            },
            mayAsk = { !stopped() && !Throttle.isBlocked && allowed(context) },
            store = RoomStore(database),
        ).run(plan, budget)
        // Counts only: a report can be posted in public, and a title says what somebody listens to.
        Log.i(TAG, "Files on the phone: ${files.size}, ${plan.matches.size} to look for, ${plan.lists.size} lists due; $done")
        return done
    }

    /** The answers, written as recoverSong writes a streamed song's list. */
    private class RoomStore(private val database: MusicDatabase) : LocalMatchPass.Store {
        override fun matched(file: LocalMatcher.File, youtubeId: String?, how: Int, score: Double, tags: Int, at: Long) {
            database.transactionNow {
                val before = localMatch(file.id)
                val sameSong = youtubeId != null && before?.youtubeId == youtubeId
                // Another song now, or none: what was written from the one before goes with it.
                if (before?.youtubeId != null && !sameSong) {
                    deleteRelated(file.id)
                    dropFileVersions(file.id)
                }
                upsertLocalMatch(LocalMatch(file.id, youtubeId, how, score, tags, at, listAt = if (sameSong) before?.listAt ?: 0L else 0L))
                // The file and its song are one song to the engine (VersionGroups), as YouTube's other performances are.
                if (youtubeId != null) insertVersionMap(listOf(SongVersionMap(songId = file.id, versionId = youtubeId, fetchedAt = at)))
            }
        }

        override fun listed(file: LocalMatcher.File, youtubeId: String, songs: List<SongItem>, versions: List<String>, at: Long) {
            database.transactionNow {
                // Still that song: a scan or another pass may have changed it while the page was asked for.
                if (localMatch(file.id)?.youtubeId != youtubeId) return@transactionNow
                deleteRelated(file.id)
                songs.map { it.toMediaMetadata() }
                    .onEach { insert(it) }
                    .forEach { insert(RelatedSongMap(songId = file.id, relatedSongId = it.id, fetchedAt = at)) }
                insertVersionMap((versions + youtubeId).distinct().map { SongVersionMap(songId = file.id, versionId = it, fetchedAt = at) })
                setLocalListAt(file.id, at)
            }
        }
    }
}

/**
 * Runs [LocalMatchWork]'s passes. Same shape as ListenBrainzWorker: no @HiltWorker, the database through an entry point,
 * so WorkManager's default factory builds it. Every outcome is a success: a pass stopped by YouTube or the network is
 * taken up by the next, and a retry would only wake the phone sooner to ask again.
 */
class LocalMatchWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun database(): MusicDatabase
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!LocalMatchWork.allowed(applicationContext)) return@withContext Result.success()
        val database = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).database()
        LocalMatchWork.lock.withLock {
            try {
                LocalMatchWork.pass(applicationContext, database) { isStopped }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // A full phone, a database closed by a restore: the next pass tries again.
                Log.w("LocalMatch", "A pass over the files on the phone failed: ${e.javaClass.simpleName}")
            }
        }
        Result.success()
    }
}

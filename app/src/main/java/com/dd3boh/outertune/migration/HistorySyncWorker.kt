/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dd3boh.outertune.constants.ListenBrainzBringPlaysKey
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.listenbrainz.ListenBrainzSender
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Bring my plays into InterTune, in the background (HistorySync): once when the switch is turned on, then twice a day while
 * it is on, with a connection. Same shape as ListenBrainzWorker: no @HiltWorker, its parts through an entry point.
 */
class HistorySyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun database(): MusicDatabase
        fun sender(): ListenBrainzSender
    }

    override suspend fun doWork(): Result {
        if (!applicationContext.dataStore.get(ListenBrainzBringPlaysKey, false)) return Result.success()
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        return try {
            HistorySync(applicationContext, deps.database(), deps.sender()).run()
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val NOW = "history_sync_now"
        private const val TWICE_A_DAY = "history_sync"

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** The switch turned on: a run now, and one every twelve hours after. */
        fun start(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.enqueueUniqueWork(
                NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<HistorySyncWorker>().setConstraints(online)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build(),
            )
            wm.enqueueUniquePeriodicWork(
                TWICE_A_DAY, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<HistorySyncWorker>(12, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }

        /** The switch turned off, or the account disconnected: nothing more is brought in. */
        fun stop(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(NOW)
            wm.cancelUniqueWork(TWICE_A_DAY)
        }
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.constants.DEFAULT_PLAYER_BACKGROUND
import com.dd3boh.outertune.constants.Polls
import com.dd3boh.outertune.constants.SettingsCountDueKey
import com.dd3boh.outertune.constants.SettingsCountEnabledKey
import com.dd3boh.outertune.constants.SettingsCountSentAtKey
import com.dd3boh.outertune.constants.SettingsCountSentTextKey
import com.dd3boh.outertune.constants.SettingsCountSentWeekKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.UsageCountEnabledKey
import com.dd3boh.outertune.constants.UsageCountLastAtKey
import com.dd3boh.outertune.constants.UsageCountLastDayKey
import com.dd3boh.outertune.extensions.isInternetConnected
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * The weekly settings count on the phone: what is stored for it, the look that sends it, and the
 * schedule of those looks. What a report is: SettingsCount. When it goes: SettingsCountTiming.
 *
 * A look runs on its own, from WorkManager, at the moment planned for it, and never because the app
 * was opened: the daily count goes then. Each look plans the next one, a random moment of the coming
 * week once a report has gone. The switch off cancels the looks, and a look that finds it off sends
 * nothing and plans nothing.
 *
 * Its own request, to its own address (POST /api/settings), with nothing in it but the report's text:
 * no id, no install name, a User-Agent that is the same for everyone. Kept apart from ActiveCount on
 * purpose; they share only the counter.
 */
object SettingsCountSender {
    private const val TAG = "SettingsCount"
    private const val WORK_NAME = "settings_count"

    /** The look asked for by the switch turned on, or setup's yes: the first report goes at once. */
    internal const val SOON = "soon"

    /** Whether this build counts settings at all: the flag, and a counter to send to (a fork has none). */
    val inThisBuild: Boolean get() = Unreleased.SETTINGS_COUNT && Polls.isConfigured

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** The same for everyone, so it tells nothing: not even the HTTP library's version, which OkHttp's own would. */
    private const val USER_AGENT = "InterTune"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** The settings file as the report reads it: each setting's name and its value. */
    private fun stored(prefs: Preferences): Map<String, Any?> = prefs.asMap().entries.associate { (key, value) -> key.name to value }

    /** The report as it would go now. The same text the page shows before anything has gone. */
    fun reportNow(prefs: Preferences): SettingsCount.Report =
        SettingsCount.report(stored(prefs), BuildConfig.VERSION_NAME, SettingsCount.counted(DEFAULT_PLAYER_BACKGROUND))

    /** What See what's sent shows: the last report as it went, or the next one as it would go now. */
    fun shown(prefs: Preferences): SettingsCount.Shown =
        SettingsCount.shown(prefs[SettingsCountSentTextKey], prefs[SettingsCountSentAtKey]) { reportNow(prefs) }

    private fun state(prefs: Preferences) = SettingsCountState(
        enabled = prefs[SettingsCountEnabledKey],
        sentWeek = prefs[SettingsCountSentWeekKey],
        sentAt = prefs[SettingsCountSentAtKey],
        due = prefs[SettingsCountDueKey],
        daily = SettingsCountTiming.Daily(
            on = prefs[UsageCountEnabledKey] == true,
            lastDay = prefs[UsageCountLastDayKey],
            lastAt = prefs[UsageCountLastAtKey],
        ),
    )

    /** One look, from the worker: the report if it is due, what went kept for the page, and the next look planned. */
    suspend fun look(context: Context, soon: Boolean = false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val outcome = SettingsCountRun.look(
            on = inThisBuild,
            state = state(context.dataStore.current).copy(soon = soon),
            now = now,
            zone = ZoneId.systemDefault(),
            random = Random.Default,
            report = { reportNow(context.dataStore.current) },
            post = { text -> post(context, text) },
        )
        withContext(NonCancellable) {
            context.dataStore.edit {
                outcome.sent?.let { sent ->
                    it[SettingsCountSentTextKey] = sent
                    it[SettingsCountSentAtKey] = outcome.sentAt ?: now
                    it[SettingsCountSentWeekKey] = outcome.sentWeek ?: SettingsCountTiming.week(now)
                }
                val due = outcome.due
                if (due != null) it[SettingsCountDueKey] = due else it.remove(SettingsCountDueKey)
            }
        }
        if (outcome.sent != null) Log.i(TAG, "Sent the week's settings count")
        val next = outcome.next
        // Read again: the switch may have gone off while this looked, and off plans nothing.
        if (next == null || context.dataStore[SettingsCountEnabledKey] != true) WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        else {
            // After this look, as the next in its chain: replacing the chain from inside it would stop this one.
            // A report that was to go at once and could not be sent stays at once for the next try.
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request(next - now, soon && outcome.failed))
        }
    }

    /** Sends [text] as it is, and says what the counter did with it. Never while the switch is off. */
    private fun post(context: Context, text: String): SettingsCountPosted {
        // Read again here: the switch may have gone off since the look began.
        if (context.dataStore[SettingsCountEnabledKey] != true || !inThisBuild) return SettingsCountPosted.FAILED
        if (!context.isInternetConnected()) return SettingsCountPosted.FAILED
        return runCatching {
            client.newCall(
                Request.Builder()
                    .url("${Polls.COUNT_URL}/api/settings")
                    .header("User-Agent", USER_AGENT)
                    .post(text.toRequestBody(JSON))
                    .build()
            ).execute().use { response ->
                SettingsCountPosted.of(response.code).also {
                    if (it != SettingsCountPosted.TAKEN) Log.w(TAG, "The counter did not take the settings count: HTTP ${response.code}, $it")
                }
            }
        }.getOrElse {
            Log.w(TAG, "The settings count could not be sent, will try again later: ${ErrorText.withoutAddresses(it.toString())}")
            SettingsCountPosted.FAILED
        }
    }

    private fun request(delayMillis: Long, soon: Boolean = false): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<SettingsCountWorker>()
            .setInitialDelay(delayMillis.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(SOON to soon))
            // No point looking at a moment when nothing could be sent.
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()

    /**
     * Puts the looks in step with the switch: none while it is off (or this build has no count), and
     * while it is on the one planned, or a first one now, which plans the week. A look already
     * planned is kept. [on] is the value just chosen, for a caller that has only now written it:
     * a read of the file straight after the write may still find the old one.
     */
    fun apply(context: Context, on: Boolean? = null) {
        val appContext = context.applicationContext
        val enabled = on ?: (appContext.dataStore[SettingsCountEnabledKey] == true)
        runCatching {
            val manager = WorkManager.getInstance(appContext)
            if (!inThisBuild || !enabled) {
                manager.cancelUniqueWork(WORK_NAME)
            } else if (on == true) {
                // Just turned on: a look now, which sends the first report at once (SettingsCountTiming.plan).
                manager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request(0L, soon = true))
            } else {
                val due = appContext.dataStore[SettingsCountDueKey]
                val delay = if (due == null) 0L else due - System.currentTimeMillis()
                manager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request(delay))
            }
        }.onFailure { Log.w(TAG, "Could not plan the settings count", it) }
    }
}

/** Whether setup puts the settings count's question: in a build that counts settings (SettingsCountSender.inThisBuild). */
fun settingsCountAskable(): Boolean = SettingsCountSender.inThisBuild

/** The settings count's look, run by WorkManager at the moment it was planned for (SettingsCountSender). */
class SettingsCountWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { SettingsCountSender.look(applicationContext, inputData.getBoolean(SettingsCountSender.SOON, false)) }
            .onFailure { Log.w("SettingsCount", "The look failed", it) }
        return Result.success()
    }
}

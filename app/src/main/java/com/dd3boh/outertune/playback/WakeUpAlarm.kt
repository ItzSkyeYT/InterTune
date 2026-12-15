/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.WakeUpArmedKey
import com.dd3boh.outertune.constants.WakeUpKey
import com.dd3boh.outertune.constants.WakeUpTimeKey
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * The alarm behind Wake up to music ([WakeUp], #435). An alarm clock's alarm (setAlarmClock): Android never moves it,
 * wakes the phone from its deepest sleep for it, shows the alarm icon until it goes off, and lets it start the player
 * with the app closed. From Android 12 it needs "Alarms & reminders" turned on for the app ([allowed]).
 *
 * What is armed is kept in the settings beside it, since Android forgets every alarm at a restart ([WakeUpReceiver]).
 */
internal object WakeUpAlarm {
    const val TAG = "WakeUp"
    const val EXTRA_AT = "wake_up_at"

    /** On the player's start: it is the wake-up's, so it fades in and is watched (MusicService.wakeUp). */
    private const val EXTRA_WAKE_UP = "wake_up"
    private const val REQUEST = 4350

    fun action(context: Context): String = context.packageName + ".WAKE_UP"

    /** Whether Android lets the app set an alarm for an exact time: always before Android 12, its own switch from there. */
    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** The sleep timer stopped the music at [stoppedAt]: the wake-up is armed, when the switch is on. False when Android refuses the alarm. */
    suspend fun arm(context: Context, stoppedAt: Instant = Instant.now()): Boolean {
        val settings = context.dataStore.data.first()
        if (settings[WakeUpKey] != true) return true
        val at = WakeUp.nextWake(stoppedAt.atZone(ZoneId.systemDefault()), WakeUp.timeOf(settings[WakeUpTimeKey])).toInstant().toEpochMilli()
        context.dataStore.edit { it[WakeUpArmedKey] = at }
        val set = set(context, at)
        Log.i(TAG, "armed for ${Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()}: ${if (set) "the alarm is set" else "Android refuses the alarm"}")
        return set
    }

    /** Nothing is to start any more: [why] for the log. */
    suspend fun disarm(context: Context, why: String) {
        if (armed(context) == WakeUp.NONE) return
        Log.i(TAG, "disarmed: $why")
        context.dataStore.edit { it[WakeUpArmedKey] = WakeUp.NONE }
        cancel(context)
    }

    suspend fun armed(context: Context): Long = context.dataStore.data.first()[WakeUpArmedKey] ?: WakeUp.NONE

    fun set(context: Context, atMs: Long): Boolean {
        if (!allowed(context)) return false
        val show = PendingIntent.getActivity(context, REQUEST, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return try {
            context.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(atMs, show), operation(context, atMs))
            true
        } catch (e: SecurityException) {
            // Turned off in Android's settings between the question and the alarm.
            Log.w(TAG, "Android refused the alarm", e)
            false
        }
    }

    private fun cancel(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(operation(context, WakeUp.NONE))

    /** One alarm at a time: the extras don't tell two of these apart, so a new one takes the old one's place. */
    private fun operation(context: Context, atMs: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST,
        Intent(context, WakeUpReceiver::class.java).setAction(action(context)).putExtra(EXTRA_AT, atMs),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * Starts the player as a headset's play button does with the app closed: the service restores the saved queue at the
     * place it was paused at and plays it, within Android's time for such a start ([MediaButtonStart]).
     */
    fun play(context: Context) {
        val press = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setClass(context, MusicService::class.java)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
            .putExtra(EXTRA_WAKE_UP, true)
        ContextCompat.startForegroundService(context, MediaButtonStart.markHanded(press))
    }

    fun isWakeUp(intent: Intent?): Boolean = runCatching { intent?.getBooleanExtra(EXTRA_WAKE_UP, false) == true }.getOrDefault(false)
}

/**
 * Hears the wake-up's alarm, and sets it again after a restart of the phone or when "Alarms & reminders" is turned back
 * on (Android cancels the alarms of an app it is turned off for).
 */
class WakeUpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Unreleased.WAKE_UP) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    WakeUpAlarm.action(app) -> wake(app, intent.getLongExtra(WakeUpAlarm.EXTRA_AT, WakeUp.NONE))
                    Intent.ACTION_BOOT_COMPLETED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> setAgain(app)
                }
            } catch (e: Exception) {
                Log.w(WakeUpAlarm.TAG, "Could not handle ${intent.action}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun wake(context: Context, alarmMs: Long) {
        val settings = context.dataStore.data.first()
        val armed = settings[WakeUpArmedKey] ?: WakeUp.NONE
        val verdict = WakeUp.onAlarm(armed, alarmMs, System.currentTimeMillis(), settings[WakeUpKey] == true)
        Log.i(WakeUpAlarm.TAG, "the alarm went off: $verdict")
        when (verdict) {
            WakeUp.Verdict.EARLY -> WakeUpAlarm.set(context, armed)
            WakeUp.Verdict.OFF, WakeUp.Verdict.NOT_ARMED -> Unit
            WakeUp.Verdict.LATE -> context.dataStore.edit { it[WakeUpArmedKey] = WakeUp.NONE }
            WakeUp.Verdict.PLAY -> {
                // Cleared first: the music that starts now is the wake-up's, and finds nothing armed to call off.
                context.dataStore.edit { it[WakeUpArmedKey] = WakeUp.NONE }
                if (MusicService.isRunning || ResumingMediaButtonReceiver.hasSavedQueue(context)) WakeUpAlarm.play(context)
                else WakeUpNotice.show(context, WakeUpNotice.Why.NOTHING_TO_PLAY, armed)
            }
        }
    }

    private suspend fun setAgain(context: Context) {
        val settings = context.dataStore.data.first()
        val armed = settings[WakeUpArmedKey] ?: WakeUp.NONE
        if (armed == WakeUp.NONE) return
        if (WakeUp.atBoot(armed, System.currentTimeMillis(), settings[WakeUpKey] == true)) {
            Log.i(WakeUpAlarm.TAG, "set again: ${if (WakeUpAlarm.set(context, armed)) "yes" else "Android refuses the alarm"}")
        } else {
            context.dataStore.edit { it[WakeUpArmedKey] = WakeUp.NONE }
        }
    }
}

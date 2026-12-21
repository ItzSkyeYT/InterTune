/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.RecognisePauseOnSpeakerKey
import com.dd3boh.outertune.playback.MusicService
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * "Around you" from Quick Settings: the song in the room named without leaving the app in front.
 * His rule of 20 Dec 2026, for everyone: "YT should stay in foreground always and never be
 * minimised by the listening being started". A screen with nothing on it, opened over that app
 * without telling it the person is leaving ([OVER_THE_APP]), that starts one listen of the
 * microphone and closes: the app in front goes on where it was, and the song comes as a
 * notification, as the Song on this phone tile's does ([RecognitionService.startInRoom]).
 *
 * The tiles used to open InterTune's recognition screen for this, which sent the app in front
 * away. From Android 14 a microphone service can start only with the app in front, and for that
 * moment this screen is the app in front. The recognition screen, opened from inside InterTune
 * or from the home screen button, listens as it always has.
 *
 * Before the listen, what it needs: the microphone, asked over the playing app when it is
 * missing, and from Android 13 the permission to post notifications, its only way to give the
 * song. A listen already going is left alone.
 */
@AndroidEntryPoint
class RoomListenActivity : ComponentActivity() {

    @Inject
    lateinit var engine: RecognitionEngine

    /** Before Android 13 the app's language is ours to apply (AppLanguage); later the platform has done it. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        when {
            granted[Manifest.permission.RECORD_AUDIO] == false -> refuseWithoutMicrophone()
            !canNotify() -> refuseWithoutNotifications()
            else -> listen()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Brought back by a rotation while Android's question is up: that question is still the one.
        if (savedInstanceState != null) return
        val missing = needed().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        when {
            missing.isNotEmpty() -> permissions.launch(missing.toTypedArray())
            !canNotify() -> refuseWithoutNotifications()
            else -> listen()
        }
    }

    private fun needed(): List<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun canNotify() = NotificationManagerCompat.from(this).areNotificationsEnabled()

    /**
     * The listen, the microphone allowed: started while this screen is in front, and the screen
     * closes at once. No suspension in between, so nothing is left over the app in front.
     */
    private fun listen() {
        if (engine.running.value) {
            // A listen of a playlist's, of the screen's or of a tile's is going: its notification is
            // where it is seen and stopped, and this tap only says that it listens.
            Log.i(TAG, "A listen is already going: it carries on")
            Toaster.show(this, R.string.recognition_service_title)
            finish()
            return
        }
        // InterTune's own music on the phone's speaker would be all the microphone names: paused
        // first, by the rule the screen pauses it by (RecognitionScreen's pauseForTheRoom).
        if (dataStore.get(RecognisePauseOnSpeakerKey, true) && !AudioRoute.playbackIsPrivate(this)) {
            MusicService.alive()?.let { service ->
                runCatching { if (service.player.isPlaying) service.player.pause() }
                    .onFailure { Log.w(TAG, "Could not pause the music for the listen", it) }
            }
        }
        // Set before the service starts, so it does not take the engine's not running yet for a
        // listen that is over (RecognitionService); and let go if Android will not start it.
        PhoneAudio.awaitingStart = true
        runCatching { RecognitionService.startInRoom(this) }.onFailure {
            PhoneAudio.awaitingStart = false
            Log.w(TAG, "Android would not start the listen", it)
        }
        finish()
    }

    /**
     * The microphone refused: said, and InterTune's page in Android's settings opened once Android
     * no longer asks by itself (refused twice), as the Song on this phone tile does.
     */
    private fun refuseWithoutMicrophone() {
        Toaster.show(this, R.string.recognition_room_needs_permission, Toast.LENGTH_LONG)
        if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            MicrophoneSettings.open(this, ownTask = true)
        }
        finish()
    }

    /**
     * Notifications off: the song would be found and never shown. Said, and the app's notification
     * settings opened once Android no longer asks by itself (refused twice, or turned off there).
     */
    private fun refuseWithoutNotifications() {
        Toaster.show(this, R.string.recognition_phone_needs_notifications, Toast.LENGTH_LONG)
        val androidStillAsks = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        if (!androidStillAsks) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        finish()
    }

    companion object {
        private const val TAG = "RoomListenActivity"

        /** Over the app in front, which goes on playing and comes back when this closes ([OVER_THE_APP]). */
        fun intent(context: Context): Intent = Intent(context, RoomListenActivity::class.java)
            .addFlags(OVER_THE_APP)
    }
}

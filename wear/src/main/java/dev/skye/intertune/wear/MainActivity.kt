/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.wear.ambient.AmbientLifecycleObserver
import dev.skye.intertune.wear.link.PhoneLink

/**
 * The watch app's one activity. It draws, and holds the link to the phone open while it is in
 * front: no service, no alarm, nothing running once it has been gone half a minute.
 */
class MainActivity : ComponentActivity() {
    /** Whether the watch has dimmed its screen with the app on it. */
    private var dim by mutableStateOf(false)

    // On Wear OS 6 and later an app that targets SDK 36 stays on the dim screen, still running, so
    // it has to know when the screen dims to draw its dim form; on older watches this also keeps
    // the app on the dim screen rather than a blurred still of it. The system shifts the picture
    // now and then by itself against burn-in.
    private val ambient = AmbientLifecycleObserver(
        this,
        object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                dim = true
                PhoneLink.dim(true)
            }

            override fun onExitAmbient() {
                dim = false
                PhoneLink.dim(false)
            }
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambient)
        val phone = PhoneLink.init(applicationContext)
        // The link is wanted while the app is in front, and let go 30 s after it leaves.
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> PhoneLink.wanted(true)
                    Lifecycle.Event.ON_STOP -> PhoneLink.wanted(false)
                    else -> Unit
                }
            },
        )
        setContent {
            WearApp(phone, dim = dim)
        }
    }
}

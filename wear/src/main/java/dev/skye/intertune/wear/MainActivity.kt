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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.ambient.AmbientLifecycleObserver
import dev.skye.intertune.wear.sample.SamplePhone

/** The watch app's one activity. It only draws: no service, no alarm, nothing running once it closes. */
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
            }

            override fun onExitAmbient() {
                dim = false
            }
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambient)
        setContent {
            // Made-up songs until the link to the phone exists: nothing here talks to anything yet.
            val phone = remember { SamplePhone() }
            WearApp(phone, dim = dim)
        }
    }
}

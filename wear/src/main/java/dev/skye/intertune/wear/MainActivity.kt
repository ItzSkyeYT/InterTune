/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import dev.skye.intertune.wear.sample.SamplePhone

/** The watch app's one activity. It only draws: no service, no alarm, nothing running once it closes. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Made-up songs until the link to the phone exists: nothing here talks to anything yet.
            val phone = remember { SamplePhone() }
            WearApp(phone)
        }
    }
}

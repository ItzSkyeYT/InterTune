/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The link on a Discord profile, intertune.app/listen/ (DoorLink), opens the builds that can ask (Unreleased.LISTEN_REQUESTS). In
 * a release that can't, the app would open and do nothing: there the browser has it, and the page asks by itself.
 */
class ListenLinkPlaceTest {
    private fun takes(build: String) = "android:pathPrefix=\"/listen/\"" in File("src/$build/AndroidManifest.xml").readText()

    @Test
    fun `the debug app and the Preview take it, and a release leaves it to the browser`() {
        assertTrue(takes("debug"))
        assertTrue(takes("preview"))
        assertFalse(takes("main"))
        assertFalse(takes("release"))
    }
}

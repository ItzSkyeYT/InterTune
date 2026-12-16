/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

/** The player's error line keeps the reason and drops media3's "Unexpected <class>:", a letter or two in a release. */
class PlayerLineTest {
    private fun line(cause: Throwable?) =
        ErrorText.playerLine(PlaybackException("Source error", cause, PlaybackException.ERROR_CODE_IO_UNSPECIFIED), "Unknown error")

    @Test
    fun `the reason alone, as the line takes it`() {
        assertEquals("No network connection", ErrorText.reason("Unexpected k0: No network connection"))
        assertEquals("This video is not available", ErrorText.reason("Unexpected SongUnavailable: This video is not available"))
        assertEquals(null, ErrorText.reason("Unexpected k0"))
        assertEquals("Response code: 403", ErrorText.reason("Response code: 403"))
        assertEquals("Unexpectedly short", ErrorText.reason("Unexpectedly short"))
        assertEquals(null, ErrorText.reason(null))
    }

    @Test
    fun `the reason is kept, the scrambled class name is not`() {
        assertEquals("Source error (2000): No network connection", line(IOException("Unexpected k0: No network connection")))
        assertEquals("Source error (2000): Please sign in", line(IOException("Unexpected Z: Please sign in")))
        assertEquals("Source error (2000): This video is not available", line(IOException("Unexpected SongUnavailable: This video is not available")))
    }

    @Test
    fun `a reason that is only the class name says what is unknown, and other reasons are left as they are`() {
        assertEquals("Source error (2000): Unknown error", line(IOException("Unexpected k0")))
        assertEquals("Source error (2000): Response code: 403", line(IOException("Response code: 403")))
        assertEquals("Source error (2000): Unknown error", line(null))
    }
}

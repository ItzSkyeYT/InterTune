/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The line under the Recap's minutes: 31 minutes once were "1 hour of music" (29 Nov 2026). */
class RecapHoursTest {
    @Test
    fun `less than an hour of listening has no line of hours`() {
        for (minutes in listOf(30L, 31L, 59L)) assertNull("$minutes minutes", Recaps.wholeHours(minutes))
    }

    @Test
    fun `an hour or more is said to the nearest hour`() {
        val said = mapOf(60L to 1, 89L to 1, 90L to 2, 150L to 3, 1439L to 24)
        for ((minutes, hours) in said) assertEquals("$minutes minutes", hours, Recaps.wholeHours(minutes))
    }
}

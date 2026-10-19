/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionsTest {

    private fun watch(lowest: Int, highest: Int) = Hello(Role.WATCH, lowest, highest)
    private fun phone(lowest: Int, highest: Int) = Hello(Role.PHONE, lowest, highest)

    /** Both sides work it out on their own, and must come to the same answer. */
    private fun both(watch: Hello, phone: Hello): Agreement {
        val fromWatch = agree(watch, phone)
        assertEquals(fromWatch, agree(phone, watch))
        return fromWatch
    }

    @Test
    fun `1 and 1 speak 1`() {
        assertEquals(Agreement.Speak(1), both(watch(1, 1), phone(1, 1)))
    }

    @Test
    fun `a watch on 1 and a phone on 2 speak 1, either way round`() {
        assertEquals(Agreement.Speak(1), both(watch(1, 1), phone(1, 2)))
        assertEquals(Agreement.Speak(1), both(watch(1, 2), phone(1, 1)))
    }

    @Test
    fun `two sides on 2 that still speak 1 speak 2`() {
        assertEquals(Agreement.Speak(2), both(watch(1, 2), phone(1, 2)))
    }

    @Test
    fun `with nothing in common, the side behind is the one to update`() {
        // A phone that dropped version 1, and a watch that only has it: the watch is behind.
        assertEquals(Agreement.NoCommonVersion(Role.WATCH), both(watch(1, 1), phone(2, 2)))
        // The other way round: the phone is behind.
        assertEquals(Agreement.NoCommonVersion(Role.PHONE), both(watch(2, 3), phone(1, 1)))
    }

    @Test
    fun `this build speaks version 1`() {
        assertEquals(Hello(Role.WATCH, 1, 1, "0.13", "Pixel Watch 4"), Protocol.hello(Role.WATCH, "0.13", "Pixel Watch 4"))
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class ServiceIdsTest {

    /**
     * Worked out apart from Java, with Python's MD5 and the version bits set by hand, and written
     * down. A phone and a watch from different builds find each other only while these stay put.
     */
    @Test
    fun `each phone app listens under the same id in every build`() {
        assertEquals(UUID.fromString("e7b841ba-25bd-3441-90d5-ce61a5fe5482"), ServiceIds.rfcomm("dev.skye.intertune"))
        assertEquals(UUID.fromString("4b302dc1-f4aa-3ad9-b625-a5b8808fd5cb"), ServiceIds.rfcomm("dev.skye.intertune.preview"))
        assertEquals(UUID.fromString("17a8957e-20b8-3e13-a86f-4a6ddc6539b6"), ServiceIds.rfcomm("dev.skye.intertune.debug"))
    }

    @Test
    fun `the release, preview and debug apps listen apart, release first`() {
        assertEquals("dev.skye.intertune", ServiceIds.PHONE_APPS.first())
        assertEquals(3, ServiceIds.PHONE_APPS.map { ServiceIds.rfcomm(it) }.toSet().size)
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * Attribution's "Show all contributors" opened OuterTune's contributors (Niko and Ti-Die saw it, 1 Dec 2026). It opens
 * InterTune's now, which counts everyone in the history, OuterTune's and InnerTune's people among them; they stay
 * credited by name above it. Its address comes from the address book (AddressGuardTest).
 */
class AttributionContributorsTest {

    @Test
    fun `on GitHub, the code's contributors page`() {
        assertEquals("https://github.com/ItzSkyeYT/InterTune/graphs/contributors", contributorsPage("https://github.com/ItzSkyeYT/InterTune"))
        assertEquals("https://github.com/ItzSkyeYT/InterTune/graphs/contributors", contributorsPage("https://github.com/ItzSkyeYT/InterTune/"))
    }

    @Test
    fun `anywhere else, the code's own page`() {
        assertEquals("https://example.org/intertune/InterTune", contributorsPage("https://example.org/intertune/InterTune"))
    }

    @Test
    fun `the screen no longer opens OuterTune's contributors for InterTune's`() {
        val screen = File("src/main/java/com/dd3boh/outertune/ui/screens/settings/AttributionScreen.kt").readText()
        assertFalse(screen.contains("OuterTune/OuterTune/graphs/contributors"))
    }
}

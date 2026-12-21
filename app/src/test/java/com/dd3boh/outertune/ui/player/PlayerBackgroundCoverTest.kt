/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * On a slow connection the player shows a small cover first and the sharp one over it when it lands (Thumbnail). The
 * backgrounds and the theme asked for a small copy of their own at another size, a download apart, so Living blur kept
 * the last song's colours while the new cover was already on screen (his report, 21 Dec 2026). They all take the copy
 * the player draws first.
 */
class PlayerBackgroundCoverTest {
    private val main = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `Living blur, the gradient, the blur and the theme take the small cover the player draws first`() {
        val small = "getThumbnailModel(ART_PREVIEW_PX, ART_PREVIEW_PX)"
        val player = File(main, "ui/player/Player.kt").readText()
        assertEquals("the gradient, Living blur and the blur", 3, player.split(small).size - 1)
        assertFalse("getThumbnailModel(100" in player)
        assertTrue(small in File(main, "MainActivity.kt").readText())
        // The one the player draws first, under the sharp one.
        val first = File(main, "ui/player/Thumbnail.kt").readText().substringAfter("Low resolution underlay").substringBefore("getThumbnailModel(artPx")
        assertTrue(Regex("""getThumbnailModel\(\s*ART_PREVIEW_PX,\s*ART_PREVIEW_PX\s*\)""").containsMatchIn(first))
    }
}

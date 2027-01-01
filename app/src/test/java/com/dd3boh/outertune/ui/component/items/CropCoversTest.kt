/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component.items

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Crop covers to square (#174): off by default, and with it on every cover drawn in a square is cropped,
 * while a wide tile keeps the whole picture. Read from the source, as ThumbnailsLaidOutOnceTest does.
 */
class CropCoversTest {

    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `it is off until switched on, where it is read and where it is set`() {
        val read = "rememberPreference(CropCoversKey, defaultValue = false)"
        assertTrue(source("MainActivity.kt").contains(read))
        assertTrue(source("ui/screens/settings/fragments/AppearanceFrag.kt").contains(read))
        assertTrue(source("ui/component/items/Items.kt").contains("if (LocalCropCovers.current) ContentScale.Crop else ContentScale.Fit"))
    }

    @Test
    fun `a wide tile keeps the whole cover`() {
        val tile = source("ui/component/items/Items.kt").substringAfter("fun YouTubeGridItem(").substringBefore("fun YouTubeCardItem(")
        assertTrue(tile.contains("contentScale = if (thumbnailRatio == 1f) coverScale() else ContentScale.Fit,"))
    }

    @Test
    fun `the covers drawn without ItemThumbnail follow it too, in the player as in a list`() {
        assertTrue(source("ui/component/items/Items.kt").contains("contentScale: ContentScale = coverScale(),"))
        val drawnApart = mapOf(
            "ui/component/items/SongItems.kt" to 1,
            "ui/menu/SongMenu.kt" to 1,
            "ui/menu/YouTubeSongMenu.kt" to 1,
            "ui/player/CastPicker.kt" to 1,
            "ui/player/MiniPlayer.kt" to 1,
            "ui/player/Thumbnail.kt" to 2,
            "ui/screens/AlbumScreen.kt" to 1,
            "ui/screens/HomeScreen.kt" to 2,
            "ui/screens/SavedTwiceScreen.kt" to 1,
            "ui/screens/mix/MixEditorScreen.kt" to 1,
            "ui/screens/mix/MixSimpleSheet.kt" to 1,
            "ui/screens/playlist/OnlinePlaylistScreen.kt" to 1,
            "ui/screens/settings/fragments/LivingBlurSample.kt" to 1,
            "ui/screens/settings/fragments/LivingBlurTune.kt" to 1,
        )
        for ((path, covers) in drawnApart) {
            assertEquals(path, covers, Regex("""contentScale = coverScale\(\),""").findAll(source(path)).count())
        }
    }

    @Test
    fun `a file's own wide cover is cut before it is scaled, and kept apart from the whole one`() {
        val loader = source("utils/CoilBitmapLoader.kt")
        assertTrue(loader.indexOf("if (data.fill) {") in 0 until loader.indexOf("image = image.scale(realX, realY)"))
        assertTrue(loader.contains("if (data.fill) \";fill\" else \"\""))
    }

    @Test
    fun `a file's cover is cut only where it is cropped, so nothing changes with it off`() {
        assertTrue(source("utils/CoilBitmapLoader.kt").contains("val fill: Boolean = false)"))
        assertTrue(source("ui/component/items/Items.kt").contains("fill = contentScale == ContentScale.Crop)"))
        val asked = File("src/main/java").walk().filter { it.extension == "kt" && it.readText().contains("fill = LocalCropCovers.current") }
        assertEquals(
            setOf(
                "SongItems.kt", "SongMenu.kt", "SavedTwiceScreen.kt", "Thumbnail.kt", "MiniPlayer.kt", "AlbumScreen.kt",
                "LivingBlurSample.kt", "LivingBlurTune.kt",
            ),
            asked.map { it.name }.toSet()
        )
    }
}

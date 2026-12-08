/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * #363 (0.13.1, a Motorola edge 30), #299 (0.12.11, a Redmi Note 5 Pro) and #108 (0.12.9, a Redmi Note 8), all on
 * Android 15: "cannot use a recycled source in createBitmap", in MediaSession.setMetadata, as the first song started.
 *
 * Their MediaMetadata.java has its lines 970 and 996 where custom Android 15 builds with the patch "Media: Limit Max
 * album artwork bitmap size" have them (RisingOS, Lunaris, AxionOS and others; AOSP's are 970 and 985). There the
 * session keeps covers up to config_maxBitmapSizePx, 480 pixels, and not config_mediaMetadataBitmapMaxSize, 320 dp, and
 * its scaleBitmap frees the cover it scaled. media3 puts one bitmap under two keys, so the session scaled it for the
 * first, freed it, and threw scaling it for the second. 0.12.10's copy at each ask (#108) could not help: both keys
 * hold the one copy. The app sized covers to 320 dp, 880 pixels and more, so every cover was scaled there.
 */
class SessionCoverLimitTest {

    private val rom = mapOf(ROM_SESSION_COVER_LIMIT to 480)
    private val aosp = mapOf(AOSP_SESSION_COVER_LIMIT to 880)

    private fun limit(integers: Map<String, Int>, dimensions: Map<String, Int>) =
        sessionCoverLimitPx(integer = { integers[it] }, dimensionPx = { dimensions[it] })

    @Test
    fun `the names are the ones the phones' sessions read`() {
        assertEquals("config_maxBitmapSizePx", ROM_SESSION_COVER_LIMIT)
        assertEquals("config_mediaMetadataBitmapMaxSize", AOSP_SESSION_COVER_LIMIT)
    }

    @Test
    fun `on a build with the patch the session's own limit in pixels is the one`() {
        // it keeps config_mediaMetadataBitmapMaxSize too, and its session never reads it
        assertEquals(480, limit(rom, aosp))
    }

    @Test
    fun `on Android as Google makes it the dimension is the limit`() {
        assertEquals(880, limit(emptyMap(), aosp))
    }

    @Test
    fun `of two the smaller, so that neither session can have anything to scale`() {
        assertEquals(880, limit(mapOf(ROM_SESSION_COVER_LIMIT to 1200), aosp))
    }

    @Test
    fun `a phone that names no limit, or nothing sensible, gives none`() {
        assertNull(limit(emptyMap(), emptyMap()))
        assertNull(limit(mapOf(ROM_SESSION_COVER_LIMIT to 0), mapOf(AOSP_SESSION_COVER_LIMIT to -1)))
        assertEquals(480, limit(rom, mapOf(AOSP_SESSION_COVER_LIMIT to 0)))
    }

    @Test
    fun `the cover handed out is what the app asks for, or less where the session keeps less`() {
        val wanted = sessionArtPx(2.75f)
        assertEquals(880, wanted)
        assertEquals(480, coverPx(wanted, 480))
        assertEquals(880, coverPx(wanted, 880))
        assertEquals(880, coverPx(wanted, 1280))
        assertEquals(880, coverPx(wanted, null))
        assertEquals(880, coverPx(wanted, 0))
    }

    @Test
    fun `every cover fitted to the limit is within it, whatever its shape`() {
        val px = coverPx(sessionArtPx(3.5f), 480)
        for ((w, h) in listOf(1280 to 720, 720 to 1280, 2000 to 2000, 481 to 300, 500 to 481, 4000 to 10)) {
            val (fw, fh) = systemCoverSize(w, h, px) ?: (w to h)
            assertTrue("$w x $h -> $fw x $fh", fw <= px && fh <= px)
        }
        assertNull("one within it is left as it is", systemCoverSize(480, 480, px))
    }

    /** A bitmap as far as the patched session's build() sees it. */
    private class Picture(val width: Int, val height: Int) {
        var freed = false
    }

    /**
     * The patched MediaMetadata.Builder.build(), as those builds have it: each bitmap over the limit is replaced by a
     * scaled copy and then freed (scaleBitmap's bmp.recycle()), and scaling a freed one throws.
     */
    private fun patchedBuild(keys: Map<String, Picture>, limit: Int): Map<String, Picture> {
        val out = keys.toMutableMap()
        for ((key, bmp) in keys) {
            if (bmp.height > limit || bmp.width > limit) {
                if (bmp.freed) throw IllegalArgumentException("cannot use a recycled source in createBitmap")
                out[key] = Picture(minOf(bmp.width, limit), minOf(bmp.height, limit))
                bmp.freed = true
            }
        }
        return out
    }

    /** What media3 1.8.0 hands the session: the one cover under both keys (LegacyConversions). */
    private fun media3Metadata(cover: Picture) =
        linkedMapOf("android.media.metadata.DISPLAY_ICON" to cover, "android.media.metadata.ALBUM_ART" to cover)

    @Test
    fun `the cover the app sized to 320 dp closes the app on such a build`() {
        val before = sessionArtPx(2.75f)
        try {
            patchedBuild(media3Metadata(Picture(before, before)), 480)
            fail("the second key's scale should have met the freed cover")
        } catch (e: IllegalArgumentException) {
            assertEquals("cannot use a recycled source in createBitmap", e.message)
        }
    }

    @Test
    fun `the cover sized to what the session keeps is never scaled there, so never freed`() {
        val px = coverPx(sessionArtPx(2.75f), limit(rom, aosp))
        val cover = Picture(px, px)
        val built = patchedBuild(media3Metadata(cover), 480)
        assertFalse(cover.freed)
        assertTrue(built.values.all { it === cover })
    }

    private fun code(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText().lines()
        .map { it.substringBefore("//") }
        .filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("/*") }
        .joinToString("\n")

    private val loader = code("utils/SessionBitmapLoader.kt")

    @Test
    fun `the loader sizes every cover to the session's limit`() {
        assertTrue(loader.contains("private val artPx get() = coverPx(sessionArtPx(density), systemKeeps)"))
        assertTrue(loader.contains("sessionCoverLimitPx(context.resources)"))
        assertTrue("read by name from Android's own resources", Regex("""getIdentifier\(name, "integer", "android"\)""").containsMatchIn(loader))
        assertTrue(Regex("""getIdentifier\(name, "dimen", "android"\)""").containsMatchIn(loader))
    }

    @Test
    fun `each copy handed out is brought within the limit too`() {
        val body = loader.substringAfter("private fun forTheSystem(").lines().take(4).joinToString("\n")
        assertTrue(body.contains("systemCoverSize(kept.width, kept.height, artPx)"))
    }

    @Test
    fun `the stand-in is never larger than what it is asked for`() {
        val noCover = loader.substringAfter("internal fun noCover(").substringBefore("Bitmap.createBitmap(")
        assertTrue(noCover.contains("px.coerceIn(1, 1024)"))
        assertFalse("no floor above the limit", noCover.contains("coerceIn(96"))
    }
}

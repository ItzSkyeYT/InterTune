/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.scanners

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Songs on the phone are read by their paths: the scanners open each file by path
 * (ParcelFileDescriptor.open), and the player plays it from its path. Android 10 runs an app that
 * targets it or later under scoped storage, where a path to a file another app wrote cannot be
 * opened, unless the app asks for the old way with requestLegacyExternalStorage. Without it the
 * local library found no song on Android 10 ("Some songs couldn't be read") and a song already in
 * it did not play. Upstream OuterTune fixed the same in 44ae23618, "app: Fix file access on Q".
 * Android 11 and later read paths through their own storage again and ignore the flag, but not when
 * it is new: an update that asks for it where the version before did not has the app's storage and
 * music permissions taken away (revokeStoragePermissionsIfScopeExpanded), and every song on the phone
 * fails with "Permission denied" (#298, seen on the emulators of Android 11 and 17: granted before the
 * update, not after it). So only Android 10 is asked, by a value that changes with Android's version.
 */
class AndroidTenReadsPathsTest {

    private val application: String = File("src/main/AndroidManifest.xml").readText()
        .substringAfter("<application")
        .substringBefore(">")

    /** What each values folder that has the switch says, by the Android version it starts at (0: every version). */
    private val asked: Map<Int, String> = File("src/main/res").listFiles()!!
        .filter { it.name.startsWith("values") && File(it, "storage_access.xml").exists() }
        .associate { folder ->
            val from = if (folder.name == "values") 0 else folder.name.removePrefix("values-v").toInt()
            from to Regex("""<bool name="request_legacy_storage">(\w+)</bool>""")
                .find(File(folder, "storage_access.xml").readText())!!.groupValues[1]
        }

    private fun askedOn(api: Int): String = asked.getValue(asked.keys.filter { it <= api }.max())

    @Test
    fun `Android 10 lets the app read the phone's storage by path`() {
        assertTrue(
            "the app asks by Android's version (has: $application)",
            "android:requestLegacyExternalStorage=\"@bool/request_legacy_storage\"" in application,
        )
        assertEquals("true", askedOn(29))
    }

    @Test
    fun `no other Android is asked, so no update takes the music permission away`() {
        for (api in (24..28) + (30..40)) assertEquals("API $api", "false", askedOn(api))
    }

    @Test
    fun `the scanners still open the songs by their paths, which is why`() {
        // Should the scanners move to MediaStore or the picked folder's own uris, the flag can go.
        for (scanner in listOf("TagLibScanner", "FFmpegScanner")) {
            val code = File("src/main/java/com/dd3boh/outertune/utils/scanners/$scanner.kt").readText()
            assertTrue("$scanner opens its files another way now", "ParcelFileDescriptor.open(file," in code)
        }
    }
}

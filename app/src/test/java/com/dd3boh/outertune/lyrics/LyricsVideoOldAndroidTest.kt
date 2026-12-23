/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #513: with the released app no lyrics video could be made on Android 7 to 11. R8 had joined two of
 * Transformer's classes with others and read their LogSessionId, which those phones don't have, back
 * from a shared field. The rules in proguard-rules.pro keep the two apart; only the built APK shows
 * that it worked (tools/release-check/old_android_casts.py).
 */
class LyricsVideoOldAndroidTest {
    @Test
    fun `the classes that carry Android 12's LogSessionId are not joined with others`() {
        val rules = File("proguard-rules.pro").readText()
        for (name in listOf("DefaultAssetLoaderFactory", "ExoPlayerAssetLoader\$Factory")) {
            val full = "androidx.media3.transformer.$name"
            assertTrue(full, rules.contains("-keep,allowshrinking,allowobfuscation class $full { *; }"))
            // Renamed, or without the field, in another Media3: the rule would then keep nothing.
            val fields = Class.forName(full, false, javaClass.classLoader).declaredFields.map { it.type.name }
            assertTrue("$full still has the field", "android.media.metrics.LogSessionId" in fields)
        }
    }
}

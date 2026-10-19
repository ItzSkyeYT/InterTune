/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Properties

/**
 * The remote half of the watch app reaches nothing but the phone, over the Bluetooth bond it has
 * already: no internet of its own, so no radio of the watch's woken for it and nothing fetched
 * behind the phone's back, and no scan. This holds it to that until the Wi-Fi step decides
 * otherwise, in the merged manifest too, where a library could add a permission without a line
 * here changing.
 */
class ManifestTest {

    /** The manifest the APK gets, every library's merged in; AGP names it for unit tests. */
    private fun mergedManifest(): File {
        val config = javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")
        assertTrue("unit tests are given Android resources (unitTests.isIncludeAndroidResources)", config != null)
        val path = Properties().apply { config!!.use { load(it) } }.getProperty("android_merged_manifest")
        assertTrue("the test config names the merged manifest", path != null)
        return File(path!!).also { assertTrue("$it exists", it.isFile) }
    }

    private fun permissions(manifest: File): List<String> =
        Regex("""<uses-permission(?:-sdk-23)?\s[^>]*android:name="([^"]+)"""").findAll(manifest.readText()).map { it.groupValues[1] }.toList()

    @Test
    fun `the watch app has no internet permission, nor does any library give it one`() {
        for (manifest in listOf(File("src/main/AndroidManifest.xml"), mergedManifest())) {
            assertFalse("INTERNET in $manifest", "android.permission.INTERNET" in permissions(manifest))
        }
    }

    @Test
    fun `it asks for the Bluetooth connection to the phone and nothing beyond what its libraries need to run`() {
        // Compose and AndroidX add one permission of their own, signature-protected and private to
        // the app. The two Bluetooth ones reach the phone. Anything more is a change that should be
        // made here on purpose.
        val others = permissions(mergedManifest()).filterNot { it == "dev.skye.intertune.wear.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" || it == "dev.skye.intertune.wear.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" }
        assertEquals(listOf("android.permission.BLUETOOTH", "android.permission.BLUETOOTH_CONNECT"), others.sorted())
    }

    @Test
    fun `the old Bluetooth permission stops at Wear OS 3, and nothing asks to scan or to know where the watch is`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val legacy = manifest.substringAfter("\"android.permission.BLUETOOTH\"").substringBefore("/>")
        assertTrue("android:maxSdkVersion=\"30\"" in legacy)
        for (manifestFile in listOf(File("src/main/AndroidManifest.xml"), mergedManifest())) {
            val asked = permissions(manifestFile)
            assertFalse("android.permission.BLUETOOTH_SCAN" in asked)
            assertFalse(asked.any { it.contains("LOCATION") })
        }
    }

    @Test
    fun `the watch's own library behind the dim screen is named, and not required`() {
        // AmbientLifecycleObserver works through the wearable library every Wear OS watch carries.
        // androidx.wear's manifest names it; without the entry the activity would fail as it opens.
        val manifest = mergedManifest().readText()
        assertTrue(Regex("""<uses-library\s+android:name="com\.google\.android\.wearable"\s+android:required="false"""").containsMatchIn(manifest))
    }

    @Test
    fun `it is a watch app that still needs the phone`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:name=\"android.hardware.type.watch\""))
        assertTrue(Regex("""com\.google\.android\.wearable\.standalone"\s+android:value="false"""").containsMatchIn(manifest))
    }
}

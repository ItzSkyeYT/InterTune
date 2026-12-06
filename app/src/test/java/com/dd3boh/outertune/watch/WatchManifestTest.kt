/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The watch link asks for Bluetooth connections and the companion permissions in debug and
 * preview builds only, where Unreleased.WATCH_LINK is on: a release, F-Droid's among them, asks
 * for nothing new, and has no service the system could bind.
 */
class WatchManifestTest {

    private val src = File("src")

    private val linkOnly = listOf(
        "android.permission.BLUETOOTH_CONNECT",
        "android.permission.REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE",
        "android.permission.REQUEST_COMPANION_RUN_IN_BACKGROUND",
        "android.permission.REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND",
        "com.dd3boh.outertune.watch.WatchCompanionService",
    )

    /** A manifest without its comments, so a sentence naming a permission is not taken for it. */
    private fun manifest(build: String): String =
        File(src, "$build/AndroidManifest.xml").takeIf { it.isFile }?.readText().orEmpty().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

    @Test
    fun `the main manifest has none of the watch link`() {
        val main = manifest("main")
        for (name in linkOnly) assertFalse("$name in the main manifest", "\"$name\"" in main)
        // The old Bluetooth permission, which before Android 12 is all a connection needs.
        assertFalse(Regex("""android:name="android\.permission\.BLUETOOTH"""").containsMatchIn(main))
    }

    @Test
    fun `debug and preview builds have all of it`() {
        for (build in listOf("debug", "preview")) {
            val manifest = manifest(build)
            for (name in linkOnly) assertTrue("$name missing from $build", "\"$name\"" in manifest)
            val legacy = manifest.substringAfter("\"android.permission.BLUETOOTH\"", "").substringBefore("/>")
            assertTrue("$build's old Bluetooth permission is not limited to Android 11", "android:maxSdkVersion=\"30\"" in legacy)
            val service = manifest.substringAfter("WatchCompanionService\"", "").substringBefore("</service>")
            assertTrue("$build's companion service can be bound by anything", "android.permission.BIND_COMPANION_DEVICE_SERVICE" in service)
        }
    }

    @Test
    fun `a release has none of it, and userdebug reads release's manifest`() {
        val release = manifest("release")
        for (name in linkOnly) assertFalse("$name in the release manifest", "\"$name\"" in release && "tools:node=\"remove\"" !in release.substringAfter("\"$name\"").substringBefore("/>"))
        val build = File("build.gradle.kts").readText()
        val userdebug = build.substringAfter("getByName(\"userdebug\")", "").substringBefore("}")
        assertTrue("userdebug no longer takes release's manifest", "manifest.srcFile(\"src/release/AndroidManifest.xml\")" in userdebug)
        // And no flavour or build type of its own brings the link's manifest back.
        assertFalse(File(src, "userdebug/AndroidManifest.xml").exists())
    }

    @Test
    fun `the services that run in the foreground still name their type, which lint can no longer see`() {
        // Lint's ForegroundServiceType check reads the build type's manifest, not the merged one:
        // the debug and preview manifests repeat these types with the same values, and this reads
        // the main one, where they are declared.
        val main = manifest("main")
        for ((service, type) in listOf(
            ".recognition.RecognitionService" to "microphone|mediaProjection",
            ".playback.MusicService" to "mediaPlayback",
            ".playback.ExoDownloadService" to "dataSync",
        )) {
            val entry = main.substringAfter("android:name=\"$service\"", "").substringBefore(">")
            assertTrue("$service has no foreground type", "android:foregroundServiceType=\"$type\"" in entry)
        }
        // The watch link's service is bound by the system and never runs in the foreground.
        for (build in listOf("debug", "preview")) {
            val service = manifest(build).substringAfter("WatchCompanionService\"", "").substringBefore("</service>")
            assertFalse("foregroundServiceType" in service)
        }
    }

    @Test
    fun `the preview build type still takes the debug build's settings and its own folder`() {
        // Why the lines are written twice: a build type reads the folder of its own name.
        val build = File("build.gradle.kts").readText()
        assertTrue("initWith(getByName(\"debug\"))" in build.substringAfter("create(\"preview\")").substringBefore("}"))
    }
}

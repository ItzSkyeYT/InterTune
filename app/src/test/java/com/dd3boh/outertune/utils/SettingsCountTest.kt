/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The weekly settings count's report (SettingsCount): only the settings of its short list, only
 * those not at their default, only values of the set each one names, and the text that goes is
 * the text that is shown.
 */
class SettingsCountTest {
    private val counted = SettingsCount.counted()
    private val keys = counted.map { it.key }

    // ---- the list ----

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private val preferenceKeys = File(sources, "constants/PreferenceKeys.kt").readText()

    /** Every key of the settings file: its stored name, its name in the code and its kind ("boolean", "string", ...). */
    private val allKeys: List<Triple<String, String, String>> =
        Regex("""val (\w+) = (\w+)PreferencesKey\("([^"]+)"\)""").findAll(preferenceKeys)
            .map { Triple(it.groupValues[3], it.groupValues[1], it.groupValues[2]) }.toList()

    @Test
    fun `the list is short, once each, and every name is a setting of the settings file of the right kind`() {
        assertTrue("${keys.size}", keys.size in 40..110)
        assertEquals(keys.size, keys.toSet().size)
        val kinds = allKeys.associate { (stored, _, kind) -> stored to kind }
        for (setting in counted) {
            val kind = kinds[setting.key] ?: error("${setting.key} is not a key of PreferenceKeys.kt")
            when (setting) {
                is SettingsCount.OnOff -> assertEquals(setting.key, "boolean", kind)
                is SettingsCount.Choice -> assertEquals(setting.key, "string", kind)
            }
        }
    }

    @Test
    fun `nothing on the list can hold anything personal or tie a report to anyone`() {
        // An account, a name, an address, a folder, something typed, a history, an id: none of them.
        val never = listOf(
            "cookie", "token", "session", "account", "email", "name", "user", "channel", "visitor", "datasync", "url",
            "path", "folder", "dir", "relay", "proxy", "history", "search", "id", "lastfm", "listenbrainz", "together",
            "recent", "custom", "order", "hidden", "blocked", "country", "language", "gains", "headphone",
            "count", "seen", "last", "cache", "queue" + "s", "version", "pins",
        )
        for (key in keys) {
            val words = key.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").lowercase().split(' ')
            for (word in never) assertFalse("$key has '$word' in its name", word in words)
        }
        // Nor the count's own keys, nor the daily count's.
        val own = allKeys.filter { (_, code, _) -> code.startsWith("SettingsCount") || code.startsWith("UsageCount") }.map { it.first }
        assertTrue(own.size >= 8)
        assertTrue(own.none { it in keys })
        // No numbers, no text: switches and named choices only.
        assertTrue(counted.all { it is SettingsCount.OnOff || it is SettingsCount.Choice })
    }

    @Test
    fun `the counter takes every report the app can make`() {
        // Its own rules (count/worker.js in the bot's repo): a setting's name, a version, the size of a report.
        val name = Regex("""^[a-z][A-Za-z0-9]{0,59}$""")
        val version = Regex("""^[0-9A-Za-z][0-9A-Za-z.+_-]{0,39}$""")
        for (key in keys) assertTrue(key, name.matches(key))
        assertTrue(keys.size <= 150)
        // A release's version, and a tester preview's (publish-preview.sh stamps -preview.<yyyyMMdd.HHmm>).
        val release = Regex("""versionName = "([^"]+)"""").find(File("build.gradle.kts").readText())!!.groupValues[1]
        val preview = "$release-preview.20261203.1015"
        for (sent in listOf(release, preview)) assertTrue(sent, version.matches(sent))
        // The longest report there can be, every setting changed, is far under its 8 KB.
        val all = counted.associate { setting ->
            setting.key to when (setting) {
                is SettingsCount.OnOff -> !setting.default
                is SettingsCount.Choice -> setting.choices.filter { it != setting.default }.maxBy { it.length }
            }
        }
        val bytes = SettingsCount.report(all, preview).text.toByteArray().size
        assertTrue("$bytes bytes", bytes <= 8 * 1024)
    }

    @Test
    fun `a choice only ever names an enum's own names`() {
        for (setting in counted.filterIsInstance<SettingsCount.Choice>()) {
            assertTrue(setting.key, setting.default in setting.choices)
            for (choice in setting.choices) assertTrue("${setting.key}: $choice", Regex("""^[A-Z][A-Z0-9_]{0,31}$""").matches(choice))
        }
    }

    // ---- the defaults are the app's ----

    /** The app's code, but for the lines that write a setting, which are not where it is read. */
    private val code: String = sources.walkTopDown()
        .filter { it.extension == "kt" && it.name != "PreferenceKeys.kt" && it.name != "SettingsCount.kt" }
        .flatMap { it.readLines() }
        .filter { ".save(" !in it && "edit" !in it }
        .joinToString("\n")

    /** The defaults the code gives [key] where it reads it: after the key's name, on one line or the next. */
    private fun defaultsInCode(key: String): List<String> {
        val token = """([A-Za-z_][A-Za-z_0-9.]*|-?\d+)"""
        val forms = listOf(
            Regex("""\b$key\b\]\s*\?:\s*$token"""),
            Regex("""\b$key\b\]\.toEnum\(\s*(?:defaultValue\s*=\s*)?$token"""),
            Regex("""\b$key\b\s*,\s*(?:defaultValue\s*=\s*)?$token"""),
        )
        return forms.flatMap { form -> form.findAll(code).map { it.groupValues[1] }.toList() }
    }

    /** A default as the list writes it: the constants the code names, worked out. */
    private fun valueOf(token: String): String = when (token.removeSuffix(".name")) {
        "Animations.SWITCH_DEFAULT", "SWITCH_DEFAULT" -> "true"
        "SleepTimerDefaults.FADE_ENABLED" -> "true"
        "SleepTimerDefaults.LET_SONG_FINISH" -> "false"
        "BatteryUse.FOLLOW_PHONE_DEFAULT" -> "true"
        "BatteryUse.DEFAULT" -> "BALANCED"
        "Vibration.DEFAULT" -> "STRONG"
        "ShareLinks.START" -> "ASK"
        else -> token.removeSuffix(".name").substringAfterLast('.')
    }

    @Test
    fun `each default is the one the screens and the readers of the setting use`() {
        val names = allKeys.associate { (stored, codeName, _) -> stored to codeName }
        for (setting in counted) {
            val name = names.getValue(setting.key)
            // The player's background depends on the phone (DEFAULT_PLAYER_BACKGROUND): the caller hands it in.
            if (setting.key == "playerBackgroundStyle") {
                assertEquals(listOf("DEFAULT_PLAYER_BACKGROUND"), defaultsInCode(name).filter { it.contains("BACKGROUND") }.distinct())
                continue
            }
            // Quick picks' source: what setup stores for every new install, not what is read with nothing stored.
            if (setting.key == "quickPicksSource") {
                val choice = setting as SettingsCount.Choice
                assertEquals(listOf("YOUTUBE"), defaultsInCode(name).map(::valueOf).filter { it in choice.choices }.distinct())
                val newInstall = File(sources, "constants/Settings.kt").readText()
                    .substringAfter("fun applyNewInstallDefaults(").substringBefore("\n}\n")
                assertTrue(newInstall, "prefs[QuickPicksSourceKey] = QuickPicksSource.${choice.default}.name" in newInstall)
                continue
            }
            val found = defaultsInCode(name).filter { it != "defaultValue" && it != "key" }.map(::valueOf)
            when (setting) {
                is SettingsCount.OnOff -> {
                    val literals = found.filter { it == "true" || it == "false" }
                    assertTrue("$name is read with no default anywhere", literals.isNotEmpty())
                    assertEquals("$name: ${setting.default} here, $literals in the code", emptyList<String>(), literals.filter { it != setting.default.toString() })
                }
                is SettingsCount.Choice -> {
                    val named = found.filter { it in setting.choices }
                    assertTrue("$name is read with no default anywhere ($found)", named.isNotEmpty())
                    assertEquals("$name: ${setting.default} here, $named in the code", emptyList<String>(), named.filter { it != setting.default })
                }
            }
        }
    }

    @Test
    fun `a new install's Quick picks source, stored by setup, is no change, and nothing stored is never sent`() {
        assertTrue(SettingsCount.report(mapOf("quickPicksSource" to "ENGINE"), "0.14").settings.isEmpty())
        assertTrue(SettingsCount.report(emptyMap(), "0.14").settings.isEmpty())
        assertEquals(listOf("quickPicksSource" to "YOUTUBE"), SettingsCount.report(mapOf("quickPicksSource" to "YOUTUBE"), "0.14").settings)
        assertEquals(listOf("quickPicksSource" to "OFF"), SettingsCount.report(mapOf("quickPicksSource" to "OFF"), "0.14").settings)
    }

    @Test
    fun `the player's background is at its default as the phone has it`() {
        val gradient = SettingsCount.counted(PlayerBackgroundStyle.GRADIENT)
        val stored = mapOf<String, Any?>("playerBackgroundStyle" to "GRADIENT")
        assertTrue(SettingsCount.report(stored, "0.14", gradient).settings.isEmpty())
        assertEquals(listOf("playerBackgroundStyle" to "GRADIENT"), SettingsCount.report(stored, "0.14").settings)
    }

    // ---- what a report says ----

    @Test
    fun `nothing at its default is sent, and a fresh install sends only the version`() {
        assertTrue(SettingsCount.report(emptyMap(), "0.14").settings.isEmpty())
        val atDefaults = counted.associate { setting ->
            setting.key to when (setting) {
                is SettingsCount.OnOff -> setting.default
                is SettingsCount.Choice -> setting.default
            }
        }
        assertTrue(SettingsCount.report(atDefaults, "0.14").settings.isEmpty())
        assertEquals("{\n  \"version\": \"0.14\",\n  \"settings\": {}\n}", SettingsCount.report(emptyMap(), "0.14").text)
    }

    @Test
    fun `what is changed is sent, its name and its value, in the list's order`() {
        val stored = mapOf<String, Any?>(
            "audioQuality" to "HIGH", "darkMode" to "ON", "pureBlack" to true, "batteryMode" to "SAVER",
            "playerButtonsStyle" to "CONNECTED", "audioNormalization" to false,
        )
        assertEquals(
            listOf(
                "darkMode" to "ON", "pureBlack" to true, "playerButtonsStyle" to "CONNECTED",
                "audioQuality" to "HIGH", "batteryMode" to "SAVER", "audioNormalization" to false,
            ),
            SettingsCount.report(stored, "0.14").settings,
        )
    }

    /** The message of the counter's own test (count/test_count.py in the bot's repo), character for character. */
    private val example = """
        {
          "version": "0.14",
          "settings": {
            "darkMode": "ON",
            "playerButtonsStyle": "CONNECTED",
            "audioQuality": "HIGH",
            "batteryMode": "SAVER",
            "skipSilence": true
          }
        }
    """.trimIndent()

    @Test
    fun `the text is the counter's example word for word`() {
        val stored = mapOf<String, Any?>(
            "audioQuality" to "HIGH", "darkMode" to "ON", "batteryMode" to "SAVER", "playerButtonsStyle" to "CONNECTED", "skipSilence" to true,
        )
        assertEquals(example, SettingsCount.report(stored, "0.14").text)
    }

    @Test
    fun `nothing off the list is ever sent, whatever the settings file holds`() {
        // Every key of the settings file, each holding something it should never send: a name, a folder,
        // an address, a cookie, numbers, and for the list's own switches and choices the wrong kind of value.
        val planted = listOf("Mel Boro", "content://com.android.externalstorage.documents/tree/primary%3AMusic", "SAPISID=secret",
            "203.0.113.7:1080", "3f1c2b9e-1a2b-4c3d-8e9f-0a1b2c3d4e5f")
        for (round in planted.indices) {
            val stored = HashMap<String, Any?>()
            for ((at, key) in allKeys.withIndex()) {
                stored[key.first] = when ((at + round) % 5) {
                    0 -> planted[round]
                    1 -> 123456789L
                    2 -> 42
                    3 -> setOf(planted[round], "x")
                    else -> 3.5f
                }
            }
            val report = SettingsCount.report(stored, "0.14")
            assertTrue("$round: ${report.settings}", report.settings.isEmpty())
            for (word in planted) assertFalse(word in report.text)
        }
        // And the list's own settings with values each knows: only those, only as they are.
        val stored = HashMap<String, Any?>()
        allKeys.forEach { stored[it.first] = planted[0] }
        for (setting in counted) {
            stored[setting.key] = when (setting) {
                is SettingsCount.OnOff -> !setting.default
                is SettingsCount.Choice -> setting.choices.first { it != setting.default }
            }
        }
        val report = SettingsCount.report(stored, "0.14")
        assertEquals(keys, report.settings.map { it.first })
        for ((key, value) in report.settings) {
            when (val setting = counted.first { it.key == key }) {
                is SettingsCount.OnOff -> assertTrue(key, value is Boolean)
                is SettingsCount.Choice -> assertTrue(key, value in setting.choices)
            }
        }
        assertFalse(planted[0] in report.text)
        // The text has these settings and the version, and nothing else.
        val json = Json.parseToJsonElement(report.text).jsonObject
        assertEquals(setOf("version", "settings"), json.keys)
        assertEquals(keys.toSet(), json.getValue("settings").jsonObject.keys)
    }

    @Test
    fun `a stored value the list does not know is no change`() {
        // An old enum name, or one edited by hand into a backup: the app reads its default, and the report says nothing.
        assertNull(SettingsCount.report(mapOf("darkMode" to "SEPIA"), "0.14").settings.firstOrNull())
        assertNull(SettingsCount.report(mapOf("darkMode" to "on"), "0.14").settings.firstOrNull())
        assertNull(SettingsCount.report(mapOf("pureBlack" to "true"), "0.14").settings.firstOrNull())
        assertNull(SettingsCount.report(mapOf("audioQuality" to 2), "0.14").settings.firstOrNull())
    }

    @Test
    fun `the text is JSON, a setting a line, and its version is quoted safely`() {
        val stored = counted.associate { setting ->
            setting.key to when (setting) {
                is SettingsCount.OnOff -> !setting.default
                is SettingsCount.Choice -> setting.choices.first { it != setting.default }
            }
        }
        val text = SettingsCount.report(stored, "0.14.0-preview.\"1\"\\").text
        val json = Json.parseToJsonElement(text) as JsonObject
        assertEquals("0.14.0-preview.\"1\"\\", json.getValue("version").jsonPrimitive.content)
        val settings = json.getValue("settings").jsonObject
        for (setting in counted) {
            val sent = settings.getValue(setting.key) as JsonPrimitive
            when (setting) {
                is SettingsCount.OnOff -> assertEquals(!setting.default, sent.booleanOrNull)
                is SettingsCount.Choice -> assertTrue(sent.isString)
            }
        }
        // One line each, so that the page shows it as it is and it can still be read.
        assertEquals(counted.size + 5, text.lines().size)
        assertTrue(text.lines().all { it.length <= 64 })
        assertEquals("\"a\\u0001\\n\"", SettingsCount.quoted("a\u0001\n"))
    }

    // ---- the page shows what went ----

    @Test
    fun `the page shows the last report as it went, and before the first one the next as it would go`() {
        val sent = SettingsCount.report(mapOf("darkMode" to "ON"), "0.14").text
        val shown = SettingsCount.shown(sent, 1_764_756_000_000L) { error("not made once one has gone") }
        assertSame(sent, shown.text)
        assertEquals(1_764_756_000_000L, shown.sentAt)
        val next = SettingsCount.report(mapOf("pureBlack" to true), "0.14")
        val before = SettingsCount.shown(null, null) { next }
        assertEquals(next.text, before.text)
        assertNull(before.sentAt)
    }
}

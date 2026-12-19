/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Discord presence hangs on one flag, Unreleased.DISCORD_PRESENCE, in the debug app and his Preview, read where it was written:
 * without it there is no card, no page, no search entry, and the music service never makes the presence. And the
 * sign-in it keeps goes nowhere but Discord: never in a log, a backup or the settings, never handed to the page.
 * Read from the source, as ReleasedFlagsTest does, since a flag is a constant of the build.
 */
class DiscordPresenceGateTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private val discord = File(sources, "discord")

    /** The text without its comments. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { line ->
            // A // inside a string ("https://...") is not a comment.
            var inString = false
            var i = 0
            var cut = line.length
            while (i < line.length) {
                val c = line[i]
                if (c == '\\' && inString) i++
                else if (c == '"') inString = !inString
                else if (!inString && line.startsWith("//", i)) {
                    cut = i
                    break
                }
                i++
            }
            line.substring(0, cut)
        }

    private fun code(file: File) = code(file.readText())

    private fun readers(): Set<String> = sources.walkTopDown()
        .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
        .filter { Regex("""Unreleased\.DISCORD_PRESENCE\b""").containsMatchIn(code(it)) }
        .map { it.relativeTo(sources).path }
        .toSet()

    private fun assertWritten(path: String, written: String) =
        assertTrue("$path no longer has `$written` as it was", written in code(File(sources, path)).lines().map { it.trim() })

    /** Every file of the feature: the discord folder (both ways), the card and the page. */
    private val featureFiles: List<File> =
        discord.walkTopDown().filter { it.extension == "kt" }.toList() +
            File(sources, "ui/screens/DiscordLoginScreen.kt") +
            File(sources, "ui/screens/settings/fragments/DiscordFrag.kt")

    @Test
    fun `the flag is in the debug app and his Preview alone, and no release has it`() {
        val unreleased = code(File(sources, "constants/Unreleased.kt"))
        val value = Regex("""^\s*val DISCORD_PRESENCE = (.+?)\s*$""", RegexOption.MULTILINE).find(unreleased)?.groupValues?.get(1)
        assertEquals("BuildConfig.BUILD_TYPE == \"debug\" || BuildConfig.BUILD_TYPE == \"preview\"", value)
        val released = File("src/test/java/com/dd3boh/outertune/constants/ReleasedFlagsTest.kt").readText()
            .substringAfter("private val inEveryBuild = setOf(").substringBefore(")")
        assertFalse("DISCORD_PRESENCE is among the flags every build has", "\"DISCORD_PRESENCE\"" in released)
    }

    @Test
    fun `the flag is read where it was written, and nowhere else`() {
        assertEquals(
            setOf(
                // The card in Account and sync, its entries in the search of Settings, and the sign-in page's route.
                "ui/screens/settings/AccountSyncSettings.kt",
                "ui/screens/settings/SettingsIndex.kt",
                "ui/navigation/AppNavGraph.kt",
                // The service makes the presence only with it, and the presence itself checks it again.
                "playback/MusicService.kt",
                "discord/DiscordPresence.kt",
            ),
            readers(),
        )
        val service = code(File(sources, "playback/MusicService.kt"))
        val made = service.substringAfter("if (Unreleased.DISCORD_PRESENCE) {\n", "").substringBefore("\n        }\n")
        assertTrue(made, "val presence = discordPresence.get()" in made && "presence.attach(player, listenRequests?.offer ?: flowOf(null))" in made)
        assertEquals("made and ended there, and nowhere else", 2, Regex("""discordPresence\.get\(\)""").findAll(service).count())
        assertWritten("playback/MusicService.kt", "if (Unreleased.DISCORD_PRESENCE) discordPresence.get().detach()")
        assertWritten("ui/screens/settings/AccountSyncSettings.kt", "if (Unreleased.DISCORD_PRESENCE) {")
        assertWritten("ui/navigation/AppNavGraph.kt", "if (Unreleased.DISCORD_PRESENCE) {")
        assertWritten("discord/DiscordPresence.kt", "if (!Unreleased.DISCORD_PRESENCE) return")
        // The service holds it lazily, so nothing of it is made without the flag.
        assertWritten("playback/MusicService.kt", "lateinit var discordPresence: dagger.Lazy<DiscordPresence>")
        val index = File(sources, "ui/screens/settings/SettingsIndex.kt").readLines().filter { "R.string.discord_" in it }
        assertEquals("the switch, its two ways, the sign-in, Hide it while paused, and who may ask to listen (DoorTest)", 7, index.size)
        assertTrue(index.toString(), index.all { "there = Unreleased.DISCORD_PRESENCE" in it })
        // The route sits inside the flag's check.
        val nav = code(File(sources, "ui/navigation/AppNavGraph.kt"))
        val gate = nav.indexOf("if (Unreleased.DISCORD_PRESENCE) {")
        val route = nav.indexOf("screen(\"discord_login\")")
        assertTrue(gate in 0 until route && nav.substring(gate, route).count { it == '}' } == 0)
    }

    @Test
    fun `off by default, and the switch turns on the Discord app's way, never the sign-in`() {
        assertTrue("val DiscordWayKey = stringPreferencesKey(\"discordWay\")" in File(sources, "constants/PreferenceKeys.kt").readText())
        val card = code(File(sources, "ui/screens/settings/fragments/DiscordFrag.kt"))
        assertTrue("rememberEnumPreference(DiscordWayKey, DiscordWay.OFF)" in card)
        // A setting never written is off in both lines too (DiscordWay.of).
        for (run in listOf("discord/DiscordPresence.kt", "discord/AddonRun.kt")) assertTrue(run, "DiscordWay.of(it[DiscordWayKey])" in code(File(sources, run)))
        assertTrue("onCheckedChange = { on -> setWay(if (on) DiscordWay.APP else DiscordWay.OFF) }," in card)
        // The sign-in's way is set in one place of the app: the tap on its own row, whose line says what it risks. And by
        // the move of the old switch, for whoever had picked it (DiscordWayTest).
        val sets = Regex("""setWay\(DiscordWay\.SIGNED_IN\)""")
        assertEquals(1, sets.findAll(card).count())
        val row = card.substringAfter("settingRow(R.string.discord_way_account)").substringBefore("onClick = null")
        assertTrue(row, sets.containsMatchIn(row) && "description = stringResource(R.string.discord_risk)" in row)
        val writers = sources.walkTopDown().filter { it.extension == "kt" && Regex("""\[DiscordWayKey] = """).containsMatchIn(code(it)) }.map { it.name }.toSet()
        assertEquals(setOf("DiscordWay.kt", "DiscordAccount.kt"), writers)
    }

    @Test
    fun `Hide it while paused is off until turned on, and both ways read it as the card does`() {
        assertTrue("rememberPreference(DiscordHidePausedKey, defaultValue = false)" in code(File(sources, "ui/screens/settings/fragments/DiscordFrag.kt")))
        for (run in listOf("discord/DiscordPresence.kt", "discord/AddonRun.kt")) {
            val read = code(File(sources, run))
            assertTrue(run, "it[DiscordHidePausedKey] ?: false" in read)
            // Handed to the line whatever it waits on, the sign-in or the add-on's standing.
            assertEquals(run, 2, Regex("""hidePaused = hidePaused\b""").findAll(read).count())
        }
    }

    @Test
    fun `the Discord app's way comes first on the card, and says what it needs and where to get it`() {
        val card = code(File(sources, "ui/screens/settings/fragments/DiscordFrag.kt"))
        assertTrue(card.indexOf("stringResource(R.string.discord_way_app)") in 0 until card.indexOf("stringResource(R.string.discord_way_account)"))
        assertTrue("AddonStanding.MISSING -> R.string.discord_addon_missing" in card)
        assertTrue("AddonStanding.NOT_OURS -> R.string.discord_addon_not_ours" in card)
        assertTrue("AddonStanding.ASLEEP -> R.string.discord_addon_asleep" in card)
        assertTrue("if (asleep) DiscordAddon.open(context) else uriHandler.openUri(Links.DISCORD_ADDON)" in card)
        assertTrue("uriHandler.openUri(Links.DISCORD_ADDON)" in card)
        for (folder in listOf("values" to "Recommended", "values-fr" to "Recommandé")) {
            val text = Regex("""<string name="discord_way_app_description"[^>]*>([^<]*)</string>""").find(File("src/main/res/${folder.first}/strings-ot.xml").readText())!!.groupValues[1]
            assertTrue(text, text.startsWith(folder.second + "."))
        }
    }

    @Test
    fun `no log line names the sign-in`() {
        val call = Regex("""\b(Log\.[a-z]+|println|print|Timber\.[a-z]+)\s*\(""")
        val offenders = mutableListOf<String>()
        for (file in featureFiles) {
            val text = code(file)
            for (m in call.findAll(text)) {
                val open = m.range.last
                var depth = 0
                var end = open
                while (end < text.length) {
                    if (text[end] == '(') depth++
                    if (text[end] == ')' && --depth == 0) break
                    end++
                }
                val args = text.substring(open, end + 1)
                if (Regex("""(?i)token|authorization|signIn\.|\.token""").containsMatchIn(args)) offenders += "${file.name}: $args"
            }
        }
        assertTrue(offenders.joinToString("\n"), offenders.isEmpty())
        // And no exception made here carries it either.
        for (file in featureFiles) {
            val text = code(file)
            for (m in Regex("""(IOException|IllegalStateException|RuntimeException|error)\(([^)]*)\)""").findAll(text)) {
                assertFalse("${file.name}: ${m.value}", Regex("""(?i)\btoken\b""").containsMatchIn(m.groupValues[2]))
            }
        }
    }

    @Test
    fun `what goes to Discord is logged in the debug app and the Preview alone, every address cut at its #`() {
        // Each presence frame goes through one place, which logs it only in those two and only as GatewayFrames.loggable
        // makes it: a room's link holds the room's code after its #, which lets whoever has it in.
        val driver = code(File(discord, "PresenceDriver.kt"))
        assertEquals("presence frames are sent from more than one place", 1, Regex("""host\.send\(GatewayFrames\.presence\(""").findAll(driver).count())
        val logged = driver.lines().filter { "Log." in it && "presence(" in it }.map { it.trim() }
        assertEquals(
            listOf("if (BuildConfig.DEV_BUILD) Log.d(TAG, \"Sent to Discord: \${GatewayFrames.presence(activity?.let(GatewayFrames::loggable), machine.status)}\")"),
            logged,
        )
        // So does what is handed to the add-on, in the same form.
        val addon = code(File(discord, "AddonDriver.kt"))
        assertEquals("songs are handed over from more than one place", 1, Regex("""host\.send\(w\)""").findAll(addon).count())
        val handed = addon.lines().filter { "Log." in it && "encode(" in it }.map { it.trim() }
        assertEquals(
            listOf("if (BuildConfig.DEV_BUILD) Log.d(TAG, \"Handed to InterTune for Discord: \${AddonWire.encode(GatewayFrames.loggable(w))}\")"),
            handed,
        )
        // Nowhere else in the feature does a log line show an activity, a button or an address.
        for (file in featureFiles) {
            val lines = code(file).lines().map { it.trim() }.filter { Regex("""\bLog\.[a-z]\(""").containsMatchIn(it) }
            for (line in lines - logged.toSet() - handed.toSet()) {
                assertFalse("${file.name}: $line", Regex("""(?i)activity|button|url|link|room""").containsMatchIn(line.substringAfter("Log.")))
            }
        }
    }

    @Test
    fun `the page gives Discord's page no way to call the app`() {
        val page = code(File(sources, "ui/screens/DiscordLoginScreen.kt"))
        assertFalse(page, "addJavascriptInterface" in page)
        assertFalse("JavascriptInterface" in page)
        assertTrue("PageFilter.forDiscord(request)" in page)
    }

    @Test
    fun `what the sign-in page leaves is cleared from the web storage, local storage included`() {
        // Discord's page keeps the sign-in in its local storage. WebStorage.deleteOrigin clears Web SQL, IndexedDB and file
        // systems, never local storage, so alone it would leave the sign-in behind, unsealed, for the next visit to find:
        // every clear goes through DiscordPageData, which clears the web storage of every page.
        for (file in featureFiles) assertFalse("${file.name} clears with deleteOrigin", "deleteOrigin" in code(file))
        val account = code(File(discord, "DiscordAccount.kt"))
        val clear = account.substringAfter("object DiscordPageData")
        assertTrue(clear, "WebStorage.getInstance().deleteAllData()" in clear)
        assertTrue(clear, "removeAllCookies" in clear)
        // Before the page opens, which is loaded only after it; as the page closes; and on sign out.
        val page = code(File(sources, "ui/screens/DiscordLoginScreen.kt"))
        assertTrue("the page is not loaded after the clear", Regex("""DiscordPageData\.clear \{[^}]*loadUrl\(DiscordLoginPage\.ADDRESS\)""").containsMatchIn(page))
        assertEquals("the page is loaded somewhere else too", 1, Regex("""\bloadUrl\(""").findAll(page).count())
        assertTrue("the page's close does not clear", Regex("""onRelease = \{[^}]*DiscordPageData\.clear\(\)""").containsMatchIn(page))
        assertTrue("sign out does not clear the page", "DiscordPageData.clear()" in account.substringBefore("object DiscordPageData"))
    }

    @Test
    fun `every address in the discord folder is Discord's`() {
        val address = Regex("""(https?|wss?)://[^\s"'$)]+""")
        val found = discord.walkTopDown().filter { it.extension == "kt" }
            .flatMap { file -> address.findAll(code(file)).map { file.name to it.value } }.toList()
        // Discord's sign-in page, its API and its gateway.
        assertTrue("the addresses could not be read", found.size >= 3)
        val discordHosts = Regex("""^(https://discord\.com(/.*)?|wss://gateway\.discord\.gg/.*)$""")
        val others = found.filterNot { (_, url) -> discordHosts.matches(url) }
        assertEquals(emptyList<Pair<String, String>>(), others)
        // The user agent names InterTune by its code's page, from the address book (AddressGuardTest), as Unison's does.
        assertTrue("val USER_AGENT: String get() = \"InterTune (\${Links.REPO})\"" in File(discord, "DiscordApp.kt").readText())
    }

    @Test
    fun `the sign-in is in no backup and never a setting`() {
        val files = File(sources, "utils/BackupWriter.kt").readText().substringAfter("val FILES").substringBefore("\n")
        assertFalse(files, Regex("(?i)discord").containsMatchIn(files))
        val signIns = File(sources, "utils/BackupParts.kt").readText().substringAfter("object SignIns").substringBefore("val KEYS")
        assertFalse(signIns, Regex("(?i)discord").containsMatchIn(signIns))
        // The vault is under noBackupFilesDir, which neither Android's backup nor the app's takes.
        assertTrue("File(context.noBackupFilesDir, FOLDER)" in code(File(discord, "DiscordAccount.kt")))
        // The only Discord settings are the way chosen and Hide it while paused.
        val keys = File(sources, "constants/PreferenceKeys.kt").readLines().filter { Regex("(?i)discord").containsMatchIn(it) && it.trimStart().startsWith("val ") }
        assertEquals(
            listOf("val DiscordWayKey = stringPreferencesKey(\"discordWay\")", "val DiscordHidePausedKey = booleanPreferencesKey(\"discordHidePaused\")"),
            keys.map { it.trim() },
        )
    }

    @Test
    fun `every text of the feature is held from translators, with French beside it`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        val names = Regex("""<string name="((discord_[a-z_]+)|grp_discord)"""").findAll(english).map { it.groupValues[1] }.toList()
        assertTrue(names.toString(), names.size >= 14)
        for (name in names) {
            assertTrue("$name is open to translators", "<string name=\"$name\" translatable=\"false\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\" translatable=\"false\">" in french)
        }
        // The search's own words are open to translators, as every search word is (SettingsSearchTest), French beside them.
        assertTrue("<string name=\"search_words_discord\">" in english)
        assertTrue("<string name=\"search_words_discord\">" in french)
        // Every text the feature's code names is there.
        val used = featureFiles.flatMap { file -> Regex("""R\.string\.(discord_[a-z_]+|grp_discord)""").findAll(code(file)).map { it.groupValues[1] }.toList() }.toSet()
        assertTrue((used - names.toSet()).toString(), names.containsAll(used))
        // No dash of the long kind in them.
        for (text in listOf(english, french)) {
            val ours = Regex("""<string name="(?:discord_[a-z_]+|grp_discord|search_words_discord)"[^>]*>([^<]*)</string>""").findAll(text).map { it.groupValues[1] }
            assertTrue(ours.filter { '—' in it }.toList().toString(), ours.none { '—' in it })
        }
    }
}

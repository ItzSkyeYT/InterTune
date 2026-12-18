/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AccountChannelsKey
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.utils.SignIns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The account's YouTube channels (AccountChannels), wired where they are used: the row in Account settings, the
 * question at sign-in, the pages and the sync that follow a pick, and the sign-out and the backups that take the list
 * with the account. What the row and the question look like, and a pick on an account with several channels, need a
 * phone signed in to one.
 */
class YouTubeChannelWiringTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The source without its comments, so that a sentence naming a call is not taken for the call. */
    private fun code(path: String) = File(sources, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("// ") }

    private val frag by lazy { code("ui/screens/settings/fragments/AccountFrag.kt") }
    private val login by lazy { code("ui/screens/LoginScreen.kt") }

    @Test
    fun `the row is under the signed-in account, only with a choice to make, and found by the search and by a link`() {
        val signedIn = frag.substringAfter("AnimatedVisibility(isLoggedIn) {").substringBefore("InfoLabel(")
        val row = signedIn.substringAfter("AnimatedVisibility(Unreleased.CHANNEL_SWITCHER && AccountChannels.choice(channels)) {", "")
        assertTrue("the row is not drawn only with a choice to make", row.isNotEmpty())
        assertTrue("Modifier.settingRow(R.string.youtube_channel)" in row)
        assertTrue("title = { Text(stringResource(R.string.youtube_channel)) }" in row)
        // The channel in use, by its picture and its name.
        assertTrue("description = channelInUse?.name" in row && "ChannelPicture(url = channelInUse?.thumbnailUrl" in row)
        // Before Log out.
        assertTrue(signedIn.indexOf("R.string.youtube_channel") < signedIn.indexOf("R.string.action_logout"))
        val entry = SETTINGS_INDEX.single { it.title == R.string.youtube_channel }
        assertEquals(Tour.ROUTE_ACCOUNT, entry.route)
        // Lit in its place while it is not drawn: the account's own row.
        assertEquals(R.string.login, entry.under)
        assertEquals("youtube-channel", SettingLinks.IDS[R.string.youtube_channel])
    }

    @Test
    fun `the list is asked again as the page opens signed in, and kept`() {
        assertTrue("LaunchedEffect(innerTubeCookie) {" in frag)
        assertTrue("if (isLoggedIn && Unreleased.CHANNEL_SWITCHER) withContext(Dispatchers.IO) { AccountChannels.refresh(context.dataStore) }" in frag)
        assertTrue("rememberPreference(AccountChannelsKey, \"\")" in frag)
    }

    @Test
    fun `a pick from the row uses the channel, then starts the sync, on scopes leaving the page does not stop`() {
        val pick = frag.substringAfter("onPick = { channel ->").substringBefore("onDismiss")
        assertTrue("if (AccountChannels.idOf(dataSyncId) != channel.id) {" in pick)
        assertTrue("appScope.launch {" in pick)
        assertTrue(pick.indexOf("AccountChannels.use(context.dataStore, channel)") in 0 until pick.indexOf("syncUtils.startAutoSync()"))
        val sync = code("utils/SyncUtils.kt")
        assertTrue("fun startAutoSync() {\n        scope.launch { tryAutoSync() }" in sync)
    }

    @Test
    fun `the sign-in asks once, only with a choice to make, and waits for the answer before it goes back`() {
        val keep = login.substringAfter("fun keepSignIn(cookie: String) {").substringBefore("fun pickChannel(")
        assertTrue("val askChannels = id != null && id != channelsAskedFor" in keep)
        assertTrue("if (askChannels) channelsAskedFor = id" in keep)
        assertTrue("YouTube.accountChannels()" in keep)
        assertTrue("AccountChannels.choice(channels) && !left" in keep)
        // The list of the account signed in before goes, whatever this one's comes to.
        assertTrue("if (listed != null) AccountChannels.keep(it, listed) else it.remove(AccountChannelsKey)" in keep)
        val back = login.substringAfter("LaunchedEffect(goingBackFor) {").substringBefore("leave()\n")
        assertTrue("channelQuestion == null && mayGoBack(shownFor, loaded = state.loaded, answered = state.answered && listed)" in back)
    }

    @Test
    fun `put away, the question keeps the channel YouTube has in use`() {
        val dialog = login.substringAfter("channelQuestion?.let { question ->").substringBefore("BackHandler(")
        assertTrue("val youTubes = AccountChannels.youTubesPick(question.channels)" in dialog)
        assertTrue("selected = youTubes" in dialog)
        assertTrue("onDismiss = { pickChannel(question, youTubes) }" in dialog)
        assertTrue("explain = true" in dialog)
    }

    @Test
    fun `the page's own id and name never take the place of a channel picked on it`() {
        val pick = login.substringAfter("fun pickChannel(").substringBefore("fun landedOn(")
        assertTrue("channelPicked = true" in pick)
        assertTrue("AccountChannels.use(store, channel)" in pick)
        val retrieve = login.substringAfter("fun onRetrieveDataSyncId(").substringBefore("}, \"Android\")")
        assertTrue(retrieve.indexOf("if (channelPicked) return@post") in 0 until retrieve.indexOf("keep { it[DataSyncIdKey] = newDataSyncId"))
        // The page loads twice and asks who the account is each time: the second answer can come after the pick.
        val keep = login.substringAfter("fun keepSignIn(cookie: String) {").substringBefore("fun pickChannel(")
        assertTrue("if (account != null && !channelPicked) {" in keep)
    }

    @Test
    fun `another channel is told before it is written, and the pages loaded as the one before load again`() {
        val channels = code("utils/AccountChannels.kt")
        val use = channels.substringAfter("suspend fun use(").substringBefore("suspend fun refresh(")
        val written = use.indexOf("store.edit { write(it, channel) }")
        assertTrue(use.indexOf("YouTube.dataSyncId = channel.id") in 0 until written)
        // Then what a new sign-in clears, as App's collector of the cookie does, and the pages are told.
        for (after in listOf("YouTubeTrouble.signInChanged()", "RadioAnswers.forget()", "changed.tryEmit(Unit)")) {
            assertTrue(after, use.indexOf(after) > written)
        }
        // Home is the channel's, and so is the account's page.
        val home = code("viewmodels/HomeViewModel.kt")
        assertTrue("it[ContentLanguageKey].orEmpty(), it[ContentCountryKey].orEmpty(),\n                        it[DataSyncIdKey].orEmpty()," in home)
        assertTrue("AccountChannels.changes.collect { load() }" in code("viewmodels/AccountViewModel.kt"))
    }

    @Test
    fun `a liked sync that saw the channel change does not unlike or remember anything as the new one`() {
        val sync = code("utils/SyncUtils.kt")
        val liked = sync.substringAfter("private suspend fun likedSongs(").substringBefore("suspend fun syncRemoteSongs(")
        assertTrue(liked.indexOf("val readAs = LikedSync.accountKey(") in 0 until liked.indexOf("YouTube.playlist(\"LM\")"))
        assertTrue(").takeIf { it == readAs }" in liked)
    }

    @Test
    fun `the list goes with the account, out on sign-out and in a backup only with the sign-in`() {
        val forget = code("App.kt").substringAfter("fun forgetAccount(context: Context) {").substringBefore("Handler(Looper.getMainLooper())")
        assertTrue("settings.remove(AccountChannelsKey)" in forget)
        val youTube = SignIns.SERVICES.single { it.first() == InnerTubeCookieKey }
        assertTrue(AccountChannelsKey in youTube)
    }

    // The words

    private val held = listOf("youtube_channel", "youtube_channel_explain")

    private fun texts(folder: String): Map<String, String> {
        val file = File("src/main/res/$folder/strings-ot.xml").readText()
        return held.associateWith { name ->
            val found = Regex("""<string name="$name" translatable="false">([^<]*)</string>""").find(file)
            assertNotNull("$folder: $name is missing or open to translators", found)
            found!!.groupValues[1]
        }
    }

    @Test
    fun `the row and the question are held from translators, in English and in French`() {
        assertEquals("YouTube channel", texts("values")["youtube_channel"])
        assertEquals("Chaîne YouTube", texts("values-fr")["youtube_channel"])
        val english = texts("values")
        val french = texts("values-fr")
        for (name in held) assertNotEquals(name, english[name], french[name])
    }

    @Test
    fun `each says it in two short sentences at most, plainly`() {
        for (folder in listOf("values", "values-fr")) {
            for ((name, text) in texts(folder)) {
                assertTrue("$folder $name: $text", Regex("[.!?](?=\\s|$)").findAll(text).count() <= 2)
                assertFalse("$folder $name: $text", text.contains('—') || text.contains('–') || text.contains(';'))
                assertTrue("$folder $name: $text", text.length <= 120)
            }
        }
        // His French: the app is "InterTune" or "l'appli", never "l'application".
        assertFalse(texts("values-fr").values.any { "application" in it })
    }

    @Test
    fun `no other language has them yet, where translators would find them`() {
        val others = File("src/main/res").listFiles { f -> f.isDirectory && f.name.startsWith("values-") && f.name != "values-fr" }!!
        for (dir in others) {
            val file = File(dir, "strings-ot.xml").takeIf { it.exists() } ?: continue
            val text = file.readText()
            for (name in held) assertFalse("${dir.name} has $name", "name=\"$name\"" in text)
        }
    }

    @Test
    fun `the channel choice stays in debug and tester builds until it has been seen working`() {
        val unreleased = File("src/main/java/com/dd3boh/outertune/constants/Unreleased.kt").readText()
        assertTrue("val CHANNEL_SWITCHER = BuildConfig.PREVIEW_FEATURES" in unreleased)
        val login = File("src/main/java/com/dd3boh/outertune/ui/screens/LoginScreen.kt").readText()
        assertTrue("val channels = if (!askChannels || !Unreleased.CHANNEL_SWITCHER) null else {" in login)
        val index = File("src/main/java/com/dd3boh/outertune/ui/screens/settings/SettingsIndex.kt").readText()
        assertTrue("R.string.youtube_channel, under = R.string.login, words = listOf(R.string.search_words_youtube_channel), there = Unreleased.CHANNEL_SWITCHER)" in index)
    }
}

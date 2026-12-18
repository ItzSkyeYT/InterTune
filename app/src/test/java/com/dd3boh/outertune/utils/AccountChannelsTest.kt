/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.dd3boh.outertune.constants.AccountChannelHandleKey
import com.dd3boh.outertune.constants.AccountChannelsKey
import com.dd3boh.outertune.constants.AccountEmailKey
import com.dd3boh.outertune.constants.AccountNameKey
import com.dd3boh.outertune.constants.DataSyncIdKey
import com.dd3boh.outertune.constants.LastFullSyncKey
import com.dd3boh.outertune.constants.LastLikeSongSyncKey
import com.dd3boh.outertune.constants.LastPlaylistSyncKey
import com.zionhuang.innertube.models.AccountChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which of the account's YouTube channels the app uses (AccountChannels): the one whose id DataSyncIdKey holds, which
 * every request names as the one it is made on behalf of. Picking one puts its id there, with its name and handle, and
 * sends the channel before's sync times away so its library comes at once.
 */
class AccountChannelsTest {

    private val own = AccountChannel("111", "Ada Lovelace", "@adalovelace", "@adalovelace", "https://example.test/own", isSelected = true, pageId = null)
    private val records = AccountChannel("222", "Ada Plays Records", "@adaplaysrecords", null, "https://example.test/records", isSelected = false, pageId = "222")
    private val podcasts = AccountChannel("333", "Ada's Podcasts", null, "12 subscribers", null, isSelected = false, pageId = "333")
    private val three = listOf(own, records, podcasts)

    @Test
    fun `the channels kept read back as they were`() {
        assertEquals(three, AccountChannels.decode(AccountChannels.encode(three)))
        // The account's own channel with no id of its own, a name with quotes in it.
        val odd = listOf(own.copy(id = "", name = "Ada \"the first\" Lovelace", handle = null))
        assertEquals(odd, AccountChannels.decode(AccountChannels.encode(odd)))
    }

    @Test
    fun `what cannot be read is none, and a channel without its id or name is left out`() {
        for (text in listOf(null, "", "  ", "not json", "{}", "[1, 2]")) assertEquals("$text", emptyList<AccountChannel>(), AccountChannels.decode(text))
        val good = AccountChannels.encode(listOf(records)).removeSurrounding("[", "]")
        assertEquals(listOf(records), AccountChannels.decode("[{\"name\":\"No id\"}, {\"id\":\"9\"}, $good]"))
    }

    @Test
    fun `there is a choice only with two channels or more`() {
        assertFalse(AccountChannels.choice(emptyList()))
        assertFalse(AccountChannels.choice(listOf(own)))
        assertTrue(AccountChannels.choice(listOf(own, records)))
        assertTrue(AccountChannels.choice(three))
    }

    @Test
    fun `the id is read as App reads it for every request`() {
        assertEquals("222", AccountChannels.idOf("222"))
        assertEquals("111", AccountChannels.idOf("111||"))
        // An install from before the sign-in page cut the id kept it whole, and App names the second part.
        assertEquals("111", AccountChannels.idOf("222||111"))
        assertEquals("", AccountChannels.idOf(null))
        assertEquals("", AccountChannels.idOf(""))
    }

    @Test
    fun `the channel in use is the one of the id kept`() {
        assertSame(records, AccountChannels.inUse(three, "222"))
        assertSame(own, AccountChannels.inUse(three, "111"))
        assertSame(own, AccountChannels.inUse(three, "111||"))
    }

    @Test
    fun `an id the list does not know is shown as the channel YouTube has in use, and nothing when it has none`() {
        // No id kept: the sign-in page gave none, and YouTube answers as the account's default.
        assertSame(own, AccountChannels.inUse(three, ""))
        assertSame(own, AccountChannels.inUse(three, "999"))
        assertNull(AccountChannels.inUse(listOf(records, podcasts), "999"))
        assertNull(AccountChannels.inUse(emptyList(), "111"))
    }

    @Test
    fun `the question at sign-in starts on YouTube's own pick, or the first channel`() {
        assertSame(own, AccountChannels.youTubesPick(listOf(records, own)))
        assertSame(records, AccountChannels.youTubesPick(listOf(records, podcasts)))
        assertNull(AccountChannels.youTubesPick(emptyList()))
    }

    @Test
    fun `picking another channel names it in every request, with its name and handle, and its library comes at once`() {
        val prefs = mutablePreferencesOf(
            DataSyncIdKey to "111", AccountNameKey to "Ada Lovelace", AccountEmailKey to "ada@example.com",
            AccountChannelHandleKey to "@adalovelace", LastFullSyncKey to 100L, LastLikeSongSyncKey to 100L, LastPlaylistSyncKey to 100L,
        )
        AccountChannels.write(prefs, records)
        assertEquals("222", prefs[DataSyncIdKey])
        assertEquals("Ada Plays Records", prefs[AccountNameKey])
        assertEquals("@adaplaysrecords", prefs[AccountChannelHandleKey])
        // The address is the Google account's, whichever channel it acts as.
        assertEquals("ada@example.com", prefs[AccountEmailKey])
        // The sync times were the channel before's.
        assertNull(prefs[LastFullSyncKey])
        assertNull(prefs[LastLikeSongSyncKey])
        assertNull(prefs[LastPlaylistSyncKey])
    }

    @Test
    fun `a channel without a handle leaves none behind`() {
        val prefs = mutablePreferencesOf(DataSyncIdKey to "222", AccountChannelHandleKey to "@adaplaysrecords")
        AccountChannels.write(prefs, podcasts)
        assertEquals("", prefs[AccountChannelHandleKey])
    }

    @Test
    fun `picking the channel already in use keeps its sync times`() {
        val prefs = mutablePreferencesOf(DataSyncIdKey to "111||", LastFullSyncKey to 100L)
        AccountChannels.write(prefs, own)
        assertEquals("111", prefs[DataSyncIdKey])
        assertEquals(100L, prefs[LastFullSyncKey])
    }

    @Test
    fun `the list is kept as YouTube gave it, and an answer with none keeps none`() {
        val prefs = mutablePreferencesOf()
        AccountChannels.keep(prefs, three)
        assertEquals(three, AccountChannels.decode(prefs[AccountChannelsKey]))
        AccountChannels.keep(prefs, emptyList())
        assertNull(prefs[AccountChannelsKey])
    }
}

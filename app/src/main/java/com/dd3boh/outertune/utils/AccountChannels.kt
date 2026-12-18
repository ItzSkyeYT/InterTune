/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.AccountChannelHandleKey
import com.dd3boh.outertune.constants.AccountChannelsKey
import com.dd3boh.outertune.constants.AccountNameKey
import com.dd3boh.outertune.constants.DataSyncIdKey
import com.dd3boh.outertune.constants.LastAlbumSyncKey
import com.dd3boh.outertune.constants.LastArtistSyncKey
import com.dd3boh.outertune.constants.LastFullSyncKey
import com.dd3boh.outertune.constants.LastLibSongSyncKey
import com.dd3boh.outertune.constants.LastLikeSongSyncKey
import com.dd3boh.outertune.constants.LastPlaylistSyncKey
import com.dd3boh.outertune.constants.LastRecentActivitySyncKey
import com.dd3boh.outertune.playback.RadioAnswers
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.AccountChannel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The YouTube channels of the signed-in Google account, its own and its Brand Accounts', and the one the app uses. A
 * listener wrote on 18 Dec 2026: three channels on his account, InterTune on the first, which was empty, his music on
 * the second, and no way to choose.
 *
 * A request is made as a channel by naming its id as context.user.onBehalfOfUser. The app already did that with the
 * DATASYNC_ID the sign-in page hands over (DataSyncIdKey, App's collector, InnerTube.accountId), which is the channel
 * YouTube's page was on, the account's own after a fresh sign-in. Picking a channel stores its id there instead, with
 * its name and handle in place of the account's, so everything asked of YouTube from then on is that channel's: Home,
 * the library and its sync, likes, playlists and history. Asked at sign-in when there is more than one (LoginScreen),
 * and from Account settings (AccountFrag).
 */
object AccountChannels {

    /** The last sync times, which were the channel before's: the new one syncs at once, as a new account does. */
    private val SYNC_TIMES = listOf(
        LastFullSyncKey, LastLikeSongSyncKey, LastLibSongSyncKey, LastAlbumSyncKey,
        LastArtistSyncKey, LastPlaylistSyncKey, LastRecentActivitySyncKey,
    )

    private val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Said each time another channel is picked ([use]). A page loaded from YouTube loads again as the new one, so the
     * account's page, which Account settings is opened from, is not the channel before's when it is gone back to. Home
     * has its own watch, of the id itself (HomeViewModel).
     */
    val changes: SharedFlow<Unit> = changed.asSharedFlow()

    /** Whether there is anything to choose: the row in Account settings and the question at sign-in need two channels. */
    fun choice(channels: List<AccountChannel>): Boolean = channels.size > 1

    /**
     * The id requests name now, from what DataSyncIdKey holds: the same reading App applies before handing it to
     * YouTube, for an id kept whole ("<channel>||<account>") by an install from before the sign-in page cut it.
     */
    fun idOf(stored: String?): String {
        val id = stored.orEmpty()
        return (id.takeIf { !it.contains("||") }
            ?: id.takeIf { it.endsWith("||") }?.substringBefore("||")
            ?: id.substringAfter("||")).trim()
    }

    /**
     * The channel requests are made as, with [stored] the id DataSyncIdKey holds: the one of that id, or else the one
     * YouTube itself has in use, which is the one an id the list does not know gets (none, after a sign-in whose page
     * gave none). Null when neither is listed.
     */
    fun inUse(channels: List<AccountChannel>, stored: String?): AccountChannel? {
        val id = idOf(stored)
        return channels.firstOrNull { it.id == id } ?: channels.firstOrNull { it.isSelected }
    }

    /** What the question at sign-in starts on: the channel YouTube itself has in use, or the first it lists. */
    fun youTubesPick(channels: List<AccountChannel>): AccountChannel? =
        channels.firstOrNull { it.isSelected } ?: channels.firstOrNull()

    /**
     * Picking [channel], written into [prefs]: its id for every request, and its name and handle where the account's
     * were. The address stays: it is the Google account's, whichever channel it acts as. A channel other than the one in
     * use also takes the last sync times away, which were the channel before's, so its library comes at the next sync.
     */
    fun write(prefs: MutablePreferences, channel: AccountChannel) {
        val another = idOf(prefs[DataSyncIdKey]) != channel.id
        prefs[DataSyncIdKey] = channel.id
        prefs[AccountNameKey] = channel.name
        prefs[AccountChannelHandleKey] = channel.handle.orEmpty()
        if (another) SYNC_TIMES.forEach { prefs.remove(it) }
    }

    /** [channels] kept as the account's, for the row in Account settings. An answer with none keeps none. */
    fun keep(prefs: MutablePreferences, channels: List<AccountChannel>) {
        if (channels.isEmpty()) prefs.remove(AccountChannelsKey) else prefs[AccountChannelsKey] = encode(channels)
    }

    /**
     * Uses [channel] from now on. YouTube is told before the write: App's collector hands it the new id a moment after
     * it, and a request made between the two, the sync that follows a pick above all, would still be the channel
     * before's. Then what a new sign-in clears (App's collector of the cookie): what YouTube said of the channel before,
     * and the radios' memory of how it answered.
     */
    suspend fun use(store: DataStore<Preferences>, channel: AccountChannel) {
        YouTube.dataSyncId = channel.id
        store.edit { write(it, channel) }
        YouTubeTrouble.signInChanged()
        RadioAnswers.forget()
        changed.tryEmit(Unit)
    }

    /**
     * Asks YouTube for the account's channels and keeps them ([keep]). Null when the request failed, and then what was
     * kept stays: a connection that drops does not take the row away.
     */
    suspend fun refresh(store: DataStore<Preferences>): List<AccountChannel>? {
        val channels = YouTube.accountChannels().onFailure { reportException(it) }.getOrNull() ?: return null
        store.edit { keep(it, channels) }
        return channels
    }

    fun encode(channels: List<AccountChannel>): String = buildJsonArray {
        for (channel in channels) add(buildJsonObject {
            put("id", channel.id)
            put("name", channel.name)
            channel.handle?.let { put("handle", it) }
            channel.byline?.let { put("byline", it) }
            channel.thumbnailUrl?.let { put("picture", it) }
            if (channel.isSelected) put("selected", true)
            channel.pageId?.let { put("pageId", it) }
        })
    }.toString()

    /** What [encode] wrote. A channel it cannot read is left out, and text that is not a list is none. */
    fun decode(text: String?): List<AccountChannel> {
        if (text.isNullOrBlank()) return emptyList()
        val array = runCatching { Json.parseToJsonElement(text).jsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            runCatching {
                val o = element.jsonObject
                fun text(key: String) = o[key]?.jsonPrimitive?.contentOrNull
                AccountChannel(
                    id = text("id")!!,
                    name = text("name")!!,
                    handle = text("handle"),
                    byline = text("byline"),
                    thumbnailUrl = text("picture"),
                    isSelected = o["selected"]?.jsonPrimitive?.booleanOrNull ?: false,
                    pageId = text("pageId"),
                )
            }.getOrNull()
        }
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.AccountChannelHandleKey
import com.dd3boh.outertune.constants.AccountEmailKey
import com.dd3boh.outertune.constants.AccountNameKey
import com.dd3boh.outertune.constants.CachedPollsJsonKey
import com.dd3boh.outertune.constants.DataSyncIdKey
import com.dd3boh.outertune.constants.DonorsCacheKey
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.constants.KeptAddressesKey
import com.dd3boh.outertune.constants.KeptDonorsKey
import com.dd3boh.outertune.constants.KeptNewsKey
import com.dd3boh.outertune.constants.KeptUpdateKey
import com.dd3boh.outertune.constants.KeptWithdrawalKey
import com.dd3boh.outertune.constants.LastAssetSizeKey
import com.dd3boh.outertune.constants.LastChangelogKey
import com.dd3boh.outertune.constants.LastDownloadUrlKey
import com.dd3boh.outertune.constants.LastFmSessionKey
import com.dd3boh.outertune.constants.LastFmUsernameKey
import com.dd3boh.outertune.constants.LastNotifiedUpdateCodeKey
import com.dd3boh.outertune.constants.LastPollFetchKey
import com.dd3boh.outertune.constants.LastReleaseUrlKey
import com.dd3boh.outertune.constants.LastUpdateCheckKey
import com.dd3boh.outertune.constants.LastVersionCodeKey
import com.dd3boh.outertune.constants.LastVersionKey
import com.dd3boh.outertune.constants.ListenBrainzTokenKey
import com.dd3boh.outertune.constants.ListenBrainzUserKey
import com.dd3boh.outertune.constants.PollFetchVersionKey
import com.dd3boh.outertune.constants.RevokedSigningKeysKey
import com.dd3boh.outertune.constants.SignedAddressesKey
import com.dd3boh.outertune.constants.SignedAddressesKeyIdKey
import com.dd3boh.outertune.constants.SignedAddressesSeqKey
import com.dd3boh.outertune.constants.SignedDonorsSeqKey
import com.dd3boh.outertune.constants.SignedNewsKey
import com.dd3boh.outertune.constants.SignedNewsSeqKey
import com.dd3boh.outertune.constants.SignedUpdateSeqKey
import com.dd3boh.outertune.constants.UpdateAvailableKey
import com.dd3boh.outertune.constants.UpdateSnoozeUntilKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * What one backup file holds, picked on the backup sheet. The account sign-ins are off unless asked
 * for: a backup file sits in a folder or a chat, and anyone who has it could use the accounts in it
 * (his yes, 4 Nov 2026). The scheduled backup always takes the defaults.
 */
data class BackupParts(
    val library: Boolean = true,
    val settings: Boolean = true,
    /** The photos chosen as playlist covers. They belong to the library's playlists, so they go with it. */
    val photos: Boolean = true,
    /** The sign-ins live in the settings, so they go only with them. */
    val signIns: Boolean = false,
) {
    /** Whether the file holds anything a restore can use. */
    val anything: Boolean get() = library || settings
}

/** The settings that sign in to an account: YouTube Music's, Last.fm's and ListenBrainz's. */
object SignIns {
    /**
     * Each account's settings, which go together, the one that signs in first: YouTube's cookie,
     * Last.fm's session, ListenBrainz's token. One account's name is never kept with another's key.
     */
    val SERVICES: List<List<Preferences.Key<String>>> = listOf(
        listOf(InnerTubeCookieKey, DataSyncIdKey, AccountNameKey, AccountEmailKey, AccountChannelHandleKey),
        listOf(LastFmSessionKey, LastFmUsernameKey),
        listOf(ListenBrainzTokenKey, ListenBrainzUserKey),
    )

    val KEYS: List<Preferences.Key<String>> = SERVICES.flatten()

    fun without(prefs: Preferences): Preferences =
        prefs.toMutablePreferences().apply { KEYS.forEach { remove(it) } }.toPreferences()

    /**
     * A restored backup's settings, with each account this phone is signed in to kept when the
     * backup has no sign-in of its own for it: a restore must not sign anybody out. A backup that
     * holds a sign-in brings it, for that account alone: one with YouTube's used to sign the phone
     * out of ListenBrainz too. A name without its key is no sign-in (Last.fm's after a disconnect).
     */
    fun keptOver(restored: Preferences, current: Preferences): Preferences =
        restored.toMutablePreferences().apply {
            for (service in SERVICES) {
                val signsIn = service.first()
                if (!restored[signsIn].isNullOrBlank() || current[signsIn].isNullOrBlank()) continue
                for (setting in service) {
                    val phone = current[setting]
                    if (phone != null) this[setting] = phone else remove(setting)
                }
            }
        }.toPreferences()
}

/**
 * What belongs to this phone and not to a backup: the address book, the news, the donors, the newest version found, when it
 * last asked for each, and what it has said of that version (the one notified of, and when to remind of it). The phone
 * keeps its own, and a new phone asks for its own at its first check.
 *
 * The signed documents ([SIGNED]) may come with a backup, to a phone that has none: a new phone then finds InterTune where
 * the old one last did.
 */
object TakenByThisPhone {
    /** The signed documents (KeptDocuments). */
    val SIGNED: List<Preferences.Key<String>> = listOf(KeptNewsKey, KeptAddressesKey, KeptUpdateKey, KeptDonorsKey, KeptWithdrawalKey)

    /** This phone's own marks, and what was kept in [SIGNED]'s place before. */
    val OWN: List<Preferences.Key<*>> = listOf(
        LastPollFetchKey, PollFetchVersionKey, CachedPollsJsonKey, DonorsCacheKey,
        UpdateAvailableKey, LastVersionKey, LastVersionCodeKey, LastReleaseUrlKey, LastDownloadUrlKey, LastAssetSizeKey,
        LastChangelogKey, LastUpdateCheckKey, UpdateSnoozeUntilKey, LastNotifiedUpdateCodeKey,
        SignedAddressesKey, SignedAddressesKeyIdKey, SignedAddressesSeqKey, SignedNewsKey, SignedNewsSeqKey,
        SignedDonorsSeqKey, SignedUpdateSeqKey, RevokedSigningKeysKey,
    )

    /**
     * A restored backup's settings with this phone's own in place of the backup's: of [OWN], none where the phone has none;
     * of [SIGNED], the backup's then.
     */
    fun keptOver(restored: Preferences, current: Preferences): Preferences =
        restored.toMutablePreferences().apply {
            OWN.forEach { phones(it, current, orNone = true) }
            SIGNED.forEach { phones(it, current, orNone = false) }
        }.toPreferences()

    private fun <T> MutablePreferences.phones(key: Preferences.Key<T>, phone: Preferences, orNone: Boolean) {
        val value = phone[key]
        if (value != null) this[key] = value else if (orNone) remove(key)
    }
}

/**
 * A settings file's bytes, read and written by DataStore itself through a file of its own, so that
 * a backup can hold the settings without their sign-ins and a restore can put the phone's back.
 */
object SettingsFile {
    suspend fun encode(prefs: Preferences, dir: File): ByteArray = withStore(dir) { store, file ->
        store.edit { it.clear(); it += prefs }
        file.readBytes()
    }

    suspend fun decode(bytes: ByteArray, dir: File): Preferences = withStore(dir, bytes) { store, _ ->
        store.data.first()
    }

    /**
     * Puts [bytes] in the place of [file] in one step: written beside it and on the disk before the name changes, so that a
     * phone that is full, or that goes off on the way, keeps the settings it had. [open] is there for the test of a full one.
     */
    fun replace(file: File, bytes: ByteArray, open: (File) -> FileOutputStream = ::FileOutputStream) {
        // Under a name of its own: DataStore writes its changes beside the file too, as .tmp.
        val beside = File(file.path + ".restored")
        try {
            open(beside).use {
                it.write(bytes)
                it.fd.sync()
            }
            if (!beside.renameTo(file)) throw IOException("Could not move ${beside.name} to ${file.name}")
        } finally {
            beside.delete()
        }
    }

    // A new file every time: DataStore refuses two stores on one file in a process.
    private suspend fun <T> withStore(dir: File, bytes: ByteArray? = null, block: suspend (androidx.datastore.core.DataStore<Preferences>, File) -> T): T {
        val file = File(dir.apply { mkdirs() }, "settings-copy-${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            if (bytes != null) file.writeBytes(bytes)
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            return block(store, file)
        } finally {
            scope.cancel()
            file.delete()
        }
    }
}

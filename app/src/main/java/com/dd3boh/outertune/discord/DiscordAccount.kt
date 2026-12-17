/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.DiscordWayKey
import com.dd3boh.outertune.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Where the Discord sign-in stands. */
sealed interface DiscordSignIn {
    /** Not read from the phone yet. */
    data object Unknown : DiscordSignIn

    data object SignedOut : DiscordSignIn

    /** Signed in as [name], the account's display name. */
    data class SignedIn(val name: String) : DiscordSignIn

    /** Discord ended the sign-in itself: a password changed, the session ended there, the account locked. */
    data object RefusedByDiscord : DiscordSignIn
}

/**
 * The person's Discord sign-in (Unreleased.DISCORD_PRESENCE): made on Discord's page (DiscordLoginScreen), kept sealed
 * on the phone (DiscordVault), sent to Discord alone, and forgotten on Sign out or when Discord refuses it.
 *
 * Made only where the flag lets the card or the music service ask for it: nothing here runs without it.
 */
@Singleton
class DiscordAccount internal constructor(
    private val vault: DiscordVault,
    private val http: Call.Factory,
    private val scope: CoroutineScope,
    /** After a sign out: Discord off where the sign-in was the way, and the page's leftovers cleared. */
    private val afterSignOut: suspend () -> Unit,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        DiscordVault(File(context.noBackupFilesDir, FOLDER), KeystoreSealer()),
        // The client is built at the first request, off the main thread: the music service makes this account as it
        // starts, with the switch off too, and nothing of the line should be built then.
        object : Call.Factory {
            override fun newCall(request: Request): Call = DiscordHttp.client.newCall(request)
        },
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
        {
            context.dataStore.edit { it[DiscordWayKey] = DiscordWay.afterSignOut(DiscordWay.of(it[DiscordWayKey])).name }
            withContext(Dispatchers.Main) { DiscordPageData.clear() }
        },
    )

    private val _state = MutableStateFlow<DiscordSignIn>(DiscordSignIn.Unknown)

    /** Where the sign-in stands; [DiscordSignIn.Unknown] until [load] has read it. */
    val state: StateFlow<DiscordSignIn> = _state

    private val loaded = AtomicBoolean(false)

    /** Reads what the phone keeps, once: the Keystore is asked off the main thread. */
    fun load() {
        if (!loaded.compareAndSet(false, true)) return
        scope.launch {
            val now = runCatching {
                val kept = vault.read()
                when {
                    kept != null -> DiscordSignIn.SignedIn(kept.name)
                    vault.refused() -> DiscordSignIn.RefusedByDiscord
                    else -> DiscordSignIn.SignedOut
                }
            }.getOrElse {
                // The Keystore busy: signed out for now, the file kept for the next start.
                Log.w(TAG, "The Discord sign-in could not be read now: ${it.javaClass.simpleName}")
                DiscordSignIn.SignedOut
            }
            _state.compareAndSet(DiscordSignIn.Unknown, now)
        }
    }

    /**
     * The sign-in, for the line as it connects and for a cover: read from the vault each time, held by nobody here. Null
     * when none is kept. A failure that may pass (the Keystore busy) throws, so it is never taken for a sign-out: the file
     * is still there. Blocking.
     */
    fun token(): String? = vault.read()?.token

    /**
     * A sign-in Discord's page handed over: Discord is asked whose it is (users/@me), which also proves it works, then it
     * is sealed. The account's name, or why not.
     */
    suspend fun keep(token: String): Result<String> = withContext(Dispatchers.IO) {
        val name = runCatching { whoIs(token) }.getOrElse { return@withContext Result.failure(it) }
        runCatching { vault.keep(token, name) }.getOrElse { return@withContext Result.failure(it) }
        loaded.set(true)
        _state.value = DiscordSignIn.SignedIn(name)
        Result.success(name)
    }

    /**
     * Signs out: at once on the card and for the presence, whose line closes with 1000 and takes the activity with it.
     * Then the session is ended at Discord (auth/logout, best effort), the file and the key deleted, the page's leftovers
     * cleared and, where the sign-in was the way, Discord turned off: through the Discord app, it goes on.
     */
    fun signOut() {
        loaded.set(true)
        _state.value = DiscordSignIn.SignedOut
        scope.launch {
            // The Keystore busy: the session stays at Discord, and is forgotten here all the same.
            val token = runCatching { token() }.getOrNull()
            if (token != null) runCatching { logout(token) }.onFailure { Log.i(TAG, "Discord's sign out not reached: ${it.javaClass.simpleName}") }
            vault.forget()
            vault.clearRefused()
            runCatching { afterSignOut() }
        }
    }

    /**
     * Discord refused the sign-in (the gateway's 4004): forgotten, and the card says so until the person signs in again.
     * Nothing when the person has signed out already, whose sign out Discord answers that way too.
     */
    fun refusedByDiscord() {
        if (_state.value !is DiscordSignIn.SignedIn) return
        _state.value = DiscordSignIn.RefusedByDiscord
        Log.w(TAG, "Discord ended the sign-in")
        // A file that can't be written (a full phone) must not take the app down: the card says it all the same.
        scope.launch { runCatching { vault.markRefused() } }
    }

    /** The vault had no sign-in to give after all (its file gone, its key lost by the Keystore): signed out. */
    fun notKept() {
        if (_state.value is DiscordSignIn.SignedIn) _state.value = DiscordSignIn.SignedOut
    }

    /** The account's display name, or its username without one. Blocking. */
    private fun whoIs(token: String): String {
        val request = Request.Builder()
            .url("${DiscordApp.API}/users/@me")
            .header("Authorization", token)
            .header("User-Agent", DiscordApp.USER_AGENT)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Discord answered ${response.code}")
            val o = Json.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject ?: throw IOException("no account")
            fun field(name: String) = (o[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
            return field("global_name") ?: field("username") ?: throw IOException("no account name")
        }
    }

    /** Ends the session at Discord. Blocking. */
    private fun logout(token: String) {
        val request = Request.Builder()
            .url("${DiscordApp.API}/auth/logout")
            .header("Authorization", token)
            .header("User-Agent", DiscordApp.USER_AGENT)
            .post("""{"provider":null,"voip_provider":null}""".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().close()
    }

    companion object {
        private const val TAG = "DiscordAccount"
        const val FOLDER = "discord"
    }
}

/**
 * What Discord's page leaves in the app's web view: cleared before and after each sign-in, and on sign out, so the
 * sealed vault is the only copy of the sign-in. Discord's page keeps it in its local storage.
 */
internal object DiscordPageData {
    /**
     * Main thread. The cookies of every page in the web view, then the web storage of every page, local storage included
     * (the app keeps no sign-in in either: the YouTube sign-in clears every cookie as it opens). WebStorage.deleteOrigin
     * would not do: it clears Web SQL, IndexedDB and file systems, never local storage. [then] runs once the cookies have
     * gone and the storage's clearing is asked for, for a page to be loaded after.
     */
    fun clear(then: () -> Unit = {}) {
        val storage = {
            runCatching { WebStorage.getInstance().deleteAllData() }
            then()
        }
        val cookies = runCatching { CookieManager.getInstance() }.getOrNull()
        if (cookies == null) {
            storage()
            return
        }
        runCatching {
            cookies.removeAllCookies {
                cookies.flush()
                storage()
            }
        }.onFailure { storage() }
    }
}

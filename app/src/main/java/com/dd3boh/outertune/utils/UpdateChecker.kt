/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.constants.DismissedUpdateCodeKey
import com.dd3boh.outertune.constants.LastUpdateCheckKey
import com.dd3boh.outertune.constants.LastAssetSizeKey
import com.dd3boh.outertune.constants.LastChangelogKey
import com.dd3boh.outertune.constants.LastDownloadUrlKey
import com.dd3boh.outertune.constants.LastReleaseUrlKey
import com.dd3boh.outertune.constants.LastVersionCodeKey
import com.dd3boh.outertune.constants.LastVersionKey
import com.dd3boh.outertune.constants.UpdateAvailableKey
import com.dd3boh.outertune.constants.UpdateCheckEnabledKey
import com.dd3boh.outertune.extensions.isInternetConnected
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the user when a newer InterTune release exists.
 *
 * This only ever reads a small JSON document. Fetching the new APK and handing it to Android's
 * installer is [UpdateInstaller]'s, and a copy installed by an F-Droid client is pointed at its
 * F-Droid page instead; see [InstallSource].
 *
 * Opt in. Nothing is fetched until the user turns it on, because a version check is a network
 * request to a third party that reveals roughly when the app is used. It asks GitHub and the signed
 * latest.json on intertune.app together (SignedDocument), and the newer version wins: every place the
 * address book names for them (AddressBook's releasesApi and update), all at once.
 */
@Singleton
class UpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class Update(
        val versionCode: Int,
        val versionName: String,
        /** The release page, for reading what changed. */
        val releaseUrl: String,
        /** The apk itself, for installing it without leaving the app. */
        val downloadUrl: String,
        /** Bytes, from the release metadata, so the download can show real progress. */
        val sizeBytes: Long,
        /** The release notes, shown in the prompt so the user knows what they are agreeing to. */
        val changelog: String,
    )

    private val _available = MutableStateFlow<Update?>(null)

    /**
     * The newer release, if there is one the user has not already skipped. A check they start
     * themselves offers a skipped one again ([shouldOffer]).
     */
    val available: StateFlow<Update?> = _available.asStateFlow()

    private val _lastCheckFailed = MutableStateFlow(false)

    /**
     * Whether the last check that asked GitHub got no usable answer: offline, a failed request, or
     * a non-success status such as the 403 rate limit. Cleared once a check gets an answer, and
     * left as it was by a check that returns early without asking (switched off, or inside the
     * rate limit floor). The Updates screen reads it after a null result to choose between its two
     * messages.
     */
    val lastCheckFailed: StateFlow<Boolean> = _lastCheckFailed.asStateFlow()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Looks for a newer release.
     *
     * [force] skips the opt in and the rate limit, for the manual "check now" button. The automatic
     * call on app open does not, because the GitHub API allows 60 unauthenticated requests an hour
     * per IP and everyone behind one carrier NAT shares that budget.
     *
     * [manual] is for the person's own tap on Check for updates, and changes only what is offered:
     * the version they skipped is offered again, the same as any other would be. The checks that
     * run by themselves leave it out and still pass over that version, and the skip is left as it
     * was ([shouldOffer]).
     */
    suspend fun check(force: Boolean = false, manual: Boolean = false): Update? = withContext(Dispatchers.IO) {
        // Debug builds only: the fake-update file stands in for a release, whatever the switch
        // says, so the whole install can be tried on an emulator. See FAKE_UPDATE_FILE.
        fakeUpdate()?.let { fake ->
            _available.value = fake
            return@withContext fake
        }
        // A fork never asks InterTune's releases: they are not its updates (FORKS.md).
        if (!BuiltInKeys.official) return@withContext null
        val store = context.dataStore
        if (!force && !store.get(UpdateCheckEnabledKey, false)) return@withContext null
        // Offline means the check could not be made, not that there is no update: show an update
        // a previous check already found, and let lastCheckFailed tell the caller.
        if (!context.isInternetConnected()) {
            _lastCheckFailed.value = true
            return@withContext restoreFromDisk()
        }

        val last = store.get(LastUpdateCheckKey, 0L)
        val now = System.currentTimeMillis()
        // A short floor rather than the old six hours. Opening the app should tell you the truth,
        // and one request per launch is nothing against GitHub's unauthenticated budget. The floor
        // only stops a pathological relaunch loop hammering it, and a last check ahead of the clock says nothing.
        if (!force && now - last in 0 until MIN_CHECK_INTERVAL_MS) {
            // Rebuild from disk rather than reporting the in-memory value. That value is null on
            // every process start, so opening the app inside the six hour window used to answer
            // "no update" even when one had already been found, and the Updates screen went blank.
            return@withContext restoreFromDisk()
        }

        // GitHub and the signed copy on intertune.app (SignedDocument), asked together every time, and the
        // newer version wins: a GitHub that still answers with an old release (an account locked, not
        // closed) cannot hide a newer one, and GitHub not answering (its rate limit, a block, the account
        // gone) is not the end of it. Every place the address book names for each, all at once (AddressBook).
        // Android installs an update only when it is signed like the app already there, wherever the apk
        // comes from, and UpdateInstaller has it install nothing but InterTune.
        val book = AddressBook.current
        val (bodies, fromSite) = askEveryHost(book.releasesApi, ::releaseFrom) { signedLatest(book.update) }
        if (bodies.all { it == null } && fromSite == null) {
            // A network that claims internet access can still fail here: a captive portal, a bad
            // DNS answer, a timeout, GitHub's rate limit. Treated like offline.
            Log.i(TAG, "Update check failed, leaving the last check time alone so it retries")
            _lastCheckFailed.value = true
            return@withContext restoreFromDisk()
        }

        // A request that reached here got a real answer, whatever it turns out to say.
        _lastCheckFailed.value = false

        // Only stamp the clock on a request that actually answered. Stamping on failure would make
        // a single flaky moment suppress checks for the whole interval.
        context.dataStore.edit { it[LastUpdateCheckKey] = now }

        val fromGitHub = newestRelease(bodies.map { body -> body?.let { runCatching { parse(it) }.getOrNull() } })
        val update = newerUpdate(fromGitHub, fromSite) ?: return@withContext null

        // Skipping is per version, so a newer one still gets through. And it holds back only the
        // checks that run by themselves: one the person starts offers the skipped version again.
        val skipped = store.get(DismissedUpdateCodeKey, -1)
        if (!shouldOffer(update.versionCode, BuildConfig.VERSION_CODE, skipped, manual)) {
            clearAvailable()
            return@withContext null
        }

        // The whole result, not just the name. Without the code and the url a restart cannot
        // rebuild what it found, and the rate limit below then reports "no update" until the next
        // check.
        context.dataStore.edit {
            it[UpdateAvailableKey] = true
            it[LastVersionKey] = update.versionName
            it[LastVersionCodeKey] = update.versionCode
            it[LastReleaseUrlKey] = update.releaseUrl
            it[LastDownloadUrlKey] = update.downloadUrl
            it[LastAssetSizeKey] = update.sizeBytes
            it[LastChangelogKey] = update.changelog
        }

        val aside = if (update.versionCode == skipped) ", skipped, offered because it was asked for" else ""
        Log.i(TAG, "Update available: ${update.versionName} (${update.versionCode})$aside")
        _available.value = update
        update
    }

    /**
     * The release found before: the one in hand, or else the one a check stored on the disk. For an
     * install that was left waiting while the app was away, whose process may have been ended since:
     * a check may not have answered yet, and never does while the checks are off.
     */
    suspend fun found(): Update? = _available.value ?: restoreFromDisk()

    /**
     * The last found release, read back from disk.
     *
     * Re-checked against the installed version and the skipped one, so an update that was found,
     * then installed or skipped, does not come back from the dead after a restart. Never as a
     * check the person started: a skipped version is offered again by asking GitHub for it. And
     * only while its page and its apk are where InterTune's are ([whereOursAre]).
     */
    private suspend fun restoreFromDisk(): Update? {
        val store = context.dataStore
        if (!store.get(UpdateAvailableKey, false)) return null
        val code = store.get(LastVersionCodeKey, -1)
        val name = store.get(LastVersionKey, "")
        val url = store.get(LastReleaseUrlKey, "")
        val apk = store.get(LastDownloadUrlKey, "")
        if (name.isEmpty() || url.isEmpty()) return null
        if (!shouldOffer(code, BuildConfig.VERSION_CODE, store.get(DismissedUpdateCodeKey, -1), manual = false)) return null

        val restored = Update(
            code, name, url, apk,
            store.get(LastAssetSizeKey, 0L),
            store.get(LastChangelogKey, ""),
        )
        val signed = KeptDocuments.read(store.current, SignedDocument.UPDATE)?.payload?.let(::latestUpdate)
        if (!whereOursAre(restored, AddressBook.current.releases, signed)) {
            Log.i(TAG, "The update found before is not where InterTune's are: left to the next check")
            return null
        }
        _available.value = restored
        return restored
    }

    /**
     * A newer version than the one running, made up from the fake-update file: always null in a
     * release. The apk is the one put in place by hand, so there is nothing to download.
     */
    private fun fakeUpdate(): Update? {
        val bytes = fakeUpdateBytes(context) ?: return null
        return Update(
            versionCode = BuildConfig.VERSION_CODE + 1,
            versionName = "${BuildConfig.VERSION_NAME}-test",
            releaseUrl = AddressBook.current.releases,
            downloadUrl = "",
            sizeBytes = bytes,
            changelog = "A test update from the fake-update file. Installing it puts the apk in the cache back over this build.",
        )
    }

    /** The newest version as the newest signed latest.json on [hosts] gives it, every one asked at once, or null. */
    private suspend fun signedLatest(hosts: List<String>): Update? =
        SignedSources.newest(context, hosts, SignedDocument.UPDATE)?.let(::latestUpdate)

    /**
     * What GitHub's API (or one shaped like it) at [url] says of the latest release, or null for no answer. Each
     * host's answer goes in the log by its name, as the signed copies' do (SignedSources), so a report shows every
     * place the check asked (the address book's smoke, 4 Dec 2026: only the signed copy showed).
     */
    private fun releaseFrom(url: String): String? = try {
        client.newCall(
            Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .build()
        ).execute().use { response ->
            Log.i(TAG, "releases: ${SignedSources.host(url)}: HTTP ${response.code}")
            if (!response.isSuccessful) null else response.body?.string()
        }
    } catch (e: java.io.IOException) {
        Log.i(TAG, "releases: ${SignedSources.host(url)}: ${e.javaClass.simpleName}")
        throw e
    }

    /** Forgets the pending update entirely, for when it has been installed. */
    suspend fun clearFound() = clearAvailable()

    /**
     * Skip this version: the checks that run by themselves stop raising this particular one. A later
     * one still will be, and so will this one for a check the person starts. Offering it that way
     * does not undo the skip.
     */
    suspend fun dismiss(versionCode: Int) {
        context.dataStore.edit {
            it[DismissedUpdateCodeKey] = versionCode
            it[UpdateAvailableKey] = false
        }
        _available.value = null
    }

    private suspend fun clearAvailable() {
        context.dataStore.edit { it[UpdateAvailableKey] = false }
        _available.value = null
    }

    /**
     * Reads the version out of the release JSON.
     *
     * The versionCode comes from the asset filename rather than the tag, because the tag is a
     * human string ("v0.10.1-intertune.8", "v0.10.2") that does not sort or compare. The build
     * writes the code into the filename, so it is the one number both sides agree on.
     */
    private fun parse(json: String): Update? {
        val release = JSONObject(json)
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null

        // Keep the asset itself, not just its version. The apk url and size are what let the app
        // download and install the update rather than sending the user to a browser.
        val assets = release.optJSONArray("assets") ?: return null
        var code = -1
        var downloadUrl = ""
        var size = 0L
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name")
            val match = ASSET_VERSION_CODE.find(name) ?: continue
            val assetCode = match.groupValues[1].toIntOrNull() ?: continue
            if (assetCode > code) {
                code = assetCode
                downloadUrl = asset.optString("browser_download_url")
                size = asset.optLong("size", 0L)
            }
        }
        if (code < 0 || downloadUrl.isEmpty()) return null

        return Update(
            versionCode = code,
            versionName = release.optString("tag_name").removePrefix("v"),
            releaseUrl = release.optString("html_url"),
            downloadUrl = downloadUrl,
            sizeBytes = size,
            changelog = release.optString("body"),
        )
    }

    private companion object {
        private const val TAG = "UpdateChecker"

        /** `InterTune-0.10.2-core-release-79.apk` -> 79 */
        private val ASSET_VERSION_CODE = Regex("""-release-(\d+)\.apk$""")

        /**
         * Two minutes.
         *
         * Was six hours, which meant reopening the app usually told you nothing. A check is one
         * small request and app launches are not frequent, so this now runs on essentially every
         * open. The floor exists only so that something relaunching the activity in a loop cannot
         * turn into a request storm.
         */
        private const val MIN_CHECK_INTERVAL_MS = 2 * 60 * 1000L
    }
}

/**
 * Whether a release found online is put in front of the person.
 *
 * Only one newer than the build that is running. And not the one they skipped ([skippedCode], -1
 * for none), except to a check they start themselves ([manual]): skipping quiets the checks that
 * run by themselves, on opening the app and in the background, and does not hide the version from
 * somebody who goes looking for it. A version newer than the skipped one is offered either way,
 * and being offered by hand does not undo the skip. Kept apart from [UpdateChecker] so the rule
 * is tested without a phone's storage or network.
 */
internal fun shouldOffer(latestCode: Int, installedCode: Int, skippedCode: Int, manual: Boolean): Boolean =
    latestCode > installedCode && (manual || latestCode != skippedCode)

/**
 * Whether the page and the apk of an [update] read back from the disk are where InterTune's are: under its [releases]
 * page, as the address book has it (AddressBook), or the ones the [signed] latest.json kept gives. One that is not is no
 * loss: the next check with a connection says again what there is.
 */
internal fun whereOursAre(update: UpdateChecker.Update, releases: String, signed: UpdateChecker.Update?): Boolean {
    val folder = releases.trimEnd('/') + "/"
    // Plain names under the folder: none of dots alone, nothing escaped.
    fun under(url: String) = url.startsWith(folder) && url.removePrefix(folder).split('/').all { part ->
        part.isNotEmpty() && part.any { it != '.' } && part.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "._~+-" }
    }
    return under(update.releaseUrl) && under(update.downloadUrl) ||
        signed != null && update.releaseUrl == signed.releaseUrl && update.downloadUrl == signed.downloadUrl
}

/**
 * Every place that tells the newest version, asked at once: each of [apis] (GitHub's API for the latest release, or
 * one shaped like it) through [fetchApi], and the signed copies through [signed]. What each API gave, in the order of
 * [apis] (null where it gave nothing), and what the signed copies gave. One host that hangs never makes the others
 * wait in line.
 */
internal suspend fun askEveryHost(
    apis: List<String>,
    fetchApi: (String) -> String?,
    signed: suspend () -> UpdateChecker.Update?,
): Pair<List<String?>, UpdateChecker.Update?> = coroutineScope {
    val asked = apis.map { url -> async(Dispatchers.IO) { runCatching { fetchApi(url) }.getOrNull() } }
    val site = async { signed() }
    asked.awaitAll() to site.await()
}

/** Of the releases the APIs gave, the highest version; the first API's on a tie. */
internal fun newestRelease(releases: List<UpdateChecker.Update?>): UpdateChecker.Update? =
    releases.filterNotNull().fold(null as UpdateChecker.Update?) { best, next -> if (best == null || next.versionCode > best.versionCode) next else best }

/**
 * Of the release GitHub gives and the one the signed latest.json gives, the newer by version code: GitHub's
 * when both name the same version (its release is what the other copies), and either alone when only one did.
 */
internal fun newerUpdate(github: UpdateChecker.Update?, site: UpdateChecker.Update?): UpdateChecker.Update? = when {
    github == null -> site
    site == null -> github
    site.versionCode > github.versionCode -> site
    else -> github
}

/**
 * The newest version as the signed latest.json gives it: what the GitHub release gives, the apk's address
 * and size included, or null when a field the prompt needs is missing. Its "releaseUrl" is where to read about
 * it and get it otherwise: the GitHub release page, or another page the day GitHub is gone.
 */
internal fun latestUpdate(payload: String): UpdateChecker.Update? = runCatching {
    val o = Json.parseToJsonElement(payload).jsonObject
    val apk = o["apk"]?.jsonObject
    UpdateChecker.Update(
        versionCode = o.getValue("versionCode").jsonPrimitive.int,
        versionName = o.getValue("versionName").jsonPrimitive.content.trim().ifEmpty { null }!!,
        releaseUrl = AnnouncementParser.webUrl(o.getValue("releaseUrl").jsonPrimitive.content)!!,
        downloadUrl = AnnouncementParser.webUrl(apk!!.getValue("url").jsonPrimitive.content)!!,
        sizeBytes = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L,
        changelog = o["changelog"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    )
}.getOrNull()

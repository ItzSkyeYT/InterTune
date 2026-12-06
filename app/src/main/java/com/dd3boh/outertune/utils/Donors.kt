/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.DonorsCacheKey
import com.dd3boh.outertune.constants.SignedDonorsSeqKey
import com.dd3boh.outertune.extensions.isInternetConnected
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The names under README > Donors, read from the README itself, so a name added there shows in
 * About > Support InterTune without an app update and no name is written into the app.
 *
 * A name is the bold text that opens a cell of the Donors table. The bold words around the table
 * (the thanks above it, "Want your name here?" below) sit outside any cell and are never taken.
 * The README is asked for when the note opens; the last list is kept in the settings store, so it
 * shows offline and while the request is out. The signed donors.json on intertune.app is asked at the
 * same time (SignedDocument), and wins when it adds names to the README's ([newerNames]); when
 * neither answers, the last list stands. Both where the address book says (AddressBook's donorsReadme
 * and donors), every copy at once.
 */
object Donors {
    private const val TAG = "Donors"

    private val heading = Regex("""(?m)^##\s+Donors\s*$""")
    private val nextHeading = Regex("""(?m)^##\s""")
    private val nameCell = Regex("""<td[^>]*>\s*<b>([^<]{1,60})</b>""")

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /** The names in the README's Donors section, in the order they are listed. */
    fun parse(readme: String): List<String> {
        val start = heading.find(readme) ?: return emptyList()
        val rest = readme.substring(start.range.last + 1)
        val section = rest.substring(0, nextHeading.find(rest)?.range?.first ?: rest.length)
        return nameCell.findAll(section)
            .map { unescape(it.groupValues[1]).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    private fun unescape(text: String) = text
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&amp;", "&")

    /** The list from the last time the README answered, or none. */
    suspend fun cached(context: Context): List<String> =
        context.dataStore.data.first()[DonorsCacheKey]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    /** Asks the README again; on any failure the last list stands. */
    suspend fun refresh(context: Context): List<String> = withContext(Dispatchers.IO) {
        // InterTune's donors, not a fork's (FORKS.md).
        if (!BuiltInKeys.official) return@withContext emptyList()
        val last = cached(context)
        if (!context.isInternetConnected()) return@withContext last
        // The README on GitHub and the signed copy on intertune.app (SignedDocument), asked together every
        // time: a README left behind (an account locked, not closed) cannot hide a newer donor. Every copy the
        // address book names, at once (AddressBook); of the READMEs, the first in its order that answers.
        val book = AddressBook.current
        val (readme, signed) = coroutineScope {
            val github = book.donorsReadme.map { url ->
                async {
                    runCatching {
                        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                            if (!response.isSuccessful) null else response.body?.string()
                        }
                    }.getOrNull()
                }
            }
            val site = async { SignedSources.newest(context, book.donors, SignedDocument.DONORS, SignedDonorsSeqKey)?.let(::signedNames) }
            github.awaitAll().firstOrNull { it != null } to site.await()
        }
        val names = newerNames(readme?.let(::parse), signed) ?: run {
            Log.i(TAG, "Neither the README nor its signed copy was read, keeping the last list of ${last.size}")
            return@withContext last
        }
        context.dataStore.edit { it[DonorsCacheKey] = names.joinToString("\n") }
        names
    }

    /**
     * The README's names, or the signed copy's when it holds every one of them and more. So a README left
     * behind cannot hide a newer donor, and a signed copy left behind (the README has moved on since, a name
     * added or changed) never wins. The README has no number of its own to set against the signed copy's,
     * so the lists themselves are compared. One alone is taken as it is.
     */
    internal fun newerNames(readme: List<String>?, signed: List<String>?): List<String>? = when {
        readme == null -> signed
        signed == null -> readme
        signed.size > readme.size && signed.containsAll(readme) -> signed
        else -> readme
    }

    /** The names in a signed donors.json, in its order, or null when it has no list. */
    internal fun signedNames(payload: String): List<String>? = runCatching {
        (Json.parseToJsonElement(payload).jsonObject["donors"] as JsonArray)
            .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim() }
            .filter { it.isNotEmpty() && it.length <= 60 }
            .distinct()
    }.getOrNull()
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The listener's AI provider's two calls (Unreleased.LYRICS_TRANSLATE): its models, when the AI provider dialog
 * connects, and a chat completion for a translation.
 *
 * A client of its own, with no logging interceptor: the key goes in the Authorization header and nowhere else, and
 * neither the lines, the answer nor the provider's own words are ever logged. A failure logs its kind and its status,
 * nothing more ([logLine]). A call is cancelled with the coroutine that made it, so the request of a song that
 * changes is dropped with it.
 */
class TranslateClient(private val http: OkHttpClient) {

    /** What a call came to: [Ok] with what was asked for, or [Failed] with why. */
    sealed interface Answer<out T> {
        data class Ok<T>(val value: T) : Answer<T>

        data class Failed(val failure: TranslateFailure, val status: Int?) : Answer<Nothing>
    }

    /**
     * The models of the provider at [address] for [key], which this checks: a key turned down is said here, and
     * nothing is kept. Ok(null) for an address of the listener's ([provider] null) that lists no models: its model's
     * name is typed in.
     */
    suspend fun models(address: String, key: String, provider: TranslateProvider?): Answer<List<String>?> {
        val failureOf = { status: Int -> TranslateFailure.ofConnect(status, provider) }
        provider?.keyCheck?.let { check ->
            val checked = text(get(check, key), "Key check", failureOf)
            if (checked is Answer.Failed) return checked
        }
        return when (val answer = text(get("$address/models", key), "Models", failureOf)) {
            is Answer.Ok -> TranslateProviders.modelsOf(answer.value)
                // The others it lists want a key, which nobody was asked for.
                ?.let { listed -> Answer.Ok(if (provider?.keyless == true) listed.filter(TranslateProviders::freeModel) else listed) }
                ?: if (provider == null) Answer.Ok(null) else Answer.Failed(TranslateFailure.SETUP, 200)
            is Answer.Failed -> if (provider == null && answer.status == 404) Answer.Ok(null) else answer
        }
    }

    /**
     * What the model wrote for [body] (LyricsTranslation.body) at [address], or why nothing came. An answer with
     * nothing written in it is a model or a filter that turned these words down: [TranslateFailure.SONG].
     */
    suspend fun translate(address: String, key: String, body: String, provider: TranslateProvider?): Answer<String> {
        val request = try {
            Request.Builder()
                .url("$address/chat/completions")
                .withKey(key)
                .post(body.toRequestBody(JSON))
                .build()
        } catch (_: IllegalArgumentException) {
            return failed("Translation", TranslateFailure.SETUP, null)
        }
        return when (val answer = text(request, "Translation") { status -> TranslateFailure.ofTranslation(status, provider) }) {
            is Answer.Ok -> LyricsTranslation.contentOf(answer.value)?.let { Answer.Ok(it) }
                ?: failed("Translation", TranslateFailure.SONG, 200)
            is Answer.Failed -> answer
        }
    }

    /** The key in its header, and no header at all for a provider that needs none ([TranslateProviders.NO_KEY]). */
    private fun Request.Builder.withKey(key: String): Request.Builder =
        if (key == TranslateProviders.NO_KEY) this else header("Authorization", "Bearer $key")

    private fun get(url: String, key: String): Request? = try {
        Request.Builder().url(url).withKey(key).get().build()
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * The answer's body for a 200, or the failure [failureOf] says its status is: Connect's and a translation's are
     * told apart (TranslateFailure). [what] names the call in the log.
     */
    private suspend fun text(request: Request?, what: String, failureOf: (Int) -> TranslateFailure): Answer<String> {
        if (request == null) return failed(what, TranslateFailure.SETUP, null)
        // The whole call off the caller's thread, its closing included: a refusal's answer is closed unread, and OkHttp
        // then reads the rest of it off the network to keep the connection, which Android stops on the main thread
        // (#475, #476, 17 Dec 2026: the Tester app closed after a model was refused).
        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).await().use { response ->
                    if (response.code == 200) {
                        Answer.Ok(response.body?.string().orEmpty())
                    } else {
                        // Only the status: the body can repeat the key.
                        failed(what, failureOf(response.code), response.code)
                    }
                }
            } catch (_: IOException) {
                failed(what, TranslateFailure.OFFLINE, null)
            }
        }
    }

    private fun failed(what: String, failure: TranslateFailure, status: Int?): Answer.Failed {
        Log.w(TAG, logLine(what, failure, status))
        return Answer.Failed(failure, status)
    }

    companion object {
        private const val TAG = "LyricsTranslate"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** The client the app uses: a translation can take a while to write, so it is given a minute and a half. */
        fun http(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()

        /** The one line a failure leaves in the log: which call, its kind and its status. */
        internal fun logLine(what: String, failure: TranslateFailure, status: Int?): String =
            "$what failed: $failure" + (status?.let { " ($it)" } ?: "")
    }
}

/** The call run on OkHttp's own threads, cancelled with the coroutine waiting for it. */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { _, value, _ -> value.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWith(Result.failure(e))
        }
    })
}

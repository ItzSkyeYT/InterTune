/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Report a problem's Send to InterTune: the report goes to intertune.app (where the address book says, AddressBook), which files it as an issue on
 * InterTune's GitHub with the InterTune bot as its author, and answers with the issue's number and link.
 * Issues are public, so the sender can follow theirs without an account (his idea and decisions of
 * 27 Oct 2026, after a report that could go neither to Discord, too long without Nitro, nor to GitHub's
 * form, too long a link for its sign-in page).
 *
 * A way to reach the sender, when given, travels beside the report and stays on the site: it is never
 * part of the issue. Only InterTune's own builds send (FORKS.md). The site's side is
 * tools/site/netlify/functions/report.mjs in the InterTune project; a report that looks like spam is
 * held there for a look, and a draft of the site files nothing and answers with issue 0.
 */
/**
 * The two ways a report goes from the app: [ANONYMOUS] through intertune.app ([ReportRelay]), no account
 * needed, or [GITHUB] through GitHub's own form, signed in with the person's account, where they get the
 * replies. Kept in ReportWayKey.
 */
enum class ReportWay { ANONYMOUS, GITHUB }

object ReportRelay {
    private const val MOST_TITLE = 120
    private const val MOST_CONTACT = 200
    private const val MOST_WHAT = 2000

    sealed interface Outcome {
        /** Filed as [number], to be followed at [url]. 0 only from a draft of the site, which files nothing. */
        data class Sent(val number: Int, val url: String) : Outcome

        /** Kept on the site for a look before it goes on GitHub. */
        data object Held : Outcome

        /**
         * Not filed: the site knows this crash, first reported as [issue], and InterTune [fixedIn], a version that is
         * out and newer than this one, fixes it. The crash page asks for the update first, as its own note does.
         */
        data class Known(val issue: Int, val fixedIn: String) : Outcome

        /** Not sent: no connection, or the site or GitHub said no. [why] is for the log only. */
        data class Failed(val why: String) : Outcome
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * What the site is sent: the report exactly as the page showed it, what the person wrote about it
     * (it goes in the issue's "What happens"), and the contact beside it, which never goes in the issue.
     */
    fun body(build: String, device: String, report: String, title: String?, contact: String?, what: String? = null): String =
        buildJsonObject {
            put("build", build)
            put("device", device)
            put("report", report)
            title?.trim()?.takeIf { it.isNotEmpty() }?.let { put("title", it.take(MOST_TITLE)) }
            what?.trim()?.takeIf { it.isNotEmpty() }?.let { put("what", it.take(MOST_WHAT)) }
            contact?.trim()?.takeIf { it.isNotEmpty() }?.let { put("contact", it.take(MOST_CONTACT)) }
        }.toString()

    /** The site's answer, from its status and its JSON; [running] is this app's version name. */
    fun outcome(status: Int, answer: String?, running: String = BuildConfig.VERSION_NAME): Outcome {
        val json = runCatching { Json.parseToJsonElement(answer.orEmpty()).jsonObject }.getOrNull()
        fun text(key: String) = json?.get(key)?.jsonPrimitive?.contentOrNull
        return when {
            status == 202 && json?.get("held")?.jsonPrimitive?.booleanOrNull == true -> known(json["known"], running) ?: Outcome.Held
            status == 201 -> {
                val number = json?.get("number")?.jsonPrimitive?.intOrNull
                val url = text("url")
                if (number != null && url != null) Outcome.Sent(number, url) else Outcome.Failed("unreadable answer")
            }
            else -> Outcome.Failed(text("error") ?: "HTTP $status")
        }
    }

    /**
     * The site's word that a held crash is known: its first [Outcome.Known.issue] and the version that is out and fixes
     * it. Null, so only held, when it says no more, says it badly, or names a version this one already is or passes
     * (the page would then say "InterTune 0.13.6 is out" to someone on 0.13.6).
     */
    private fun known(word: JsonElement?, running: String): Outcome.Known? {
        val known = word as? JsonObject ?: return null
        val issue = (known["issue"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it > 0 } ?: return null
        val fixedIn = (known["fixedIn"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?.takeIf { VERSION.matches(it) } ?: return null
        if (older(running, fixedIn) == false) return null
        return Outcome.Known(issue, fixedIn)
    }

    private val VERSION = Regex("""\d{1,4}(\.\d{1,4}){0,3}""")
    private val LEADING_VERSION = Regex("""^\d{1,4}(\.\d{1,4}){0,3}""")

    /**
     * Whether version [running] comes before [than], by their numbers ("0.13.5" of "0.13.5-preview.20261211.1300";
     * a missing part counts 0, so 0.13.6 and 0.13.6.0 are the same). Null when either has no numbers to compare.
     */
    internal fun older(running: String, than: String): Boolean? {
        fun parts(v: String) = LEADING_VERSION.find(v.trim())?.value?.split('.')?.map { it.toInt() }
        val a = parts(running) ?: return null
        val b = parts(than) ?: return null
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x < y
        }
        return false
    }

    /** Why a send failed, in the groups that each have their own words and their own fix. */
    enum class Reason { BUILD, NETWORK, BUSY, TOO_LONG, SITE, OTHER }

    /**
     * What the site's or the network's answer [why] (see [Outcome.Failed]) means for the person: no connection,
     * a build name the site turns away, too many reports today, a report too long, or the site or GitHub failing.
     */
    fun reason(why: String): Reason = when {
        why == "build" -> Reason.BUILD
        why == "too many" || why == "HTTP 429" -> Reason.BUSY
        why == "too long" || why == "HTTP 413" -> Reason.TOO_LONG
        why == "github" || why == "relay" || Regex("HTTP 5\\d\\d").matches(why) -> Reason.SITE
        why.endsWith("Exception") -> Reason.NETWORK
        else -> Reason.OTHER
    }

    /**
     * The fault the page found, as an issue's title: who wrote it and its own words, without the time. Cleaned as the
     * report's lines are ([ProblemLog.scrub]) and cut after that: half an address no longer reads as one.
     */
    fun title(excerpt: ProblemLog.Excerpt?): String? =
        excerpt?.faultAt?.let { excerpt.lines.getOrNull(it) }
            ?.let { ProblemLog.scrub("${it.tag.trim()}: ${it.message.trim()}") }?.take(MOST_TITLE)

    /**
     * Sends the report to the relays the address book names (AddressBook's report), in order: the next is tried only
     * when one is not there ([tryNext]), never after one has answered, so a report is filed once.
     */
    suspend fun send(build: String, device: String, report: String, title: String?, contact: String?, what: String? = null): Outcome =
        withContext(Dispatchers.IO) {
            if (!BuiltInKeys.official) return@withContext Outcome.Failed("not InterTune's own build")
            // A debug build's stand-in for the site (FaultInjection, "The site knows the crash reported"): nothing goes out.
            FaultInjection.siteAnswer()?.let { return@withContext outcome(202, it) }
            val json = body(build, device, report, title, contact, what)
            inTurn(AddressBook.current.report) { url ->
                try {
                    val request = Request.Builder()
                        .url(url)
                        .post(json.toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(request).execute().use { outcome(it.code, it.body?.string()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Outcome.Failed(e.javaClass.simpleName)
                }
            }
        }

    /** Each of [relays] in turn through [send], until one is there; the last one's outcome when none is. */
    internal inline fun inTurn(relays: List<String>, send: (String) -> Outcome): Outcome {
        var last: Outcome = Outcome.Failed("no relay")
        for (url in relays) {
            last = send(url)
            if (!tryNext(last)) return last
        }
        return last
    }

    /**
     * Whether a relay was not there, so the next one is asked: no connection to it at all (no such name, refused, a
     * certificate not its own), or an answer that is not the relay's (no such page, a server's error without the
     * relay's words). Never after an answer of its own (sent, held, too long, too many, a build turned away, even one
     * unreadable), nor after a wait cut short (a timeout): the report may be filed already, and filed twice is worse
     * than a send to try again.
     */
    internal fun tryNext(outcome: Outcome): Boolean {
        val why = (outcome as? Outcome.Failed)?.why ?: return false
        return (why.endsWith("Exception") && why != "SocketTimeoutException" && why != "InterruptedIOException") ||
            why == "HTTP 404" || why == "HTTP 405" || why == "HTTP 410" || Regex("HTTP 5\\d\\d").matches(why)
    }
}

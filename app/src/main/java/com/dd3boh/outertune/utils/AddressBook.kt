/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.Polls
import com.dd3boh.outertune.constants.RevokedSigningKeysKey
import com.dd3boh.outertune.constants.SignedAddressesKey
import com.dd3boh.outertune.constants.SignedAddressesKeyIdKey
import com.dd3boh.outertune.constants.SignedAddressesSeqKey
import com.dd3boh.outertune.together.TogetherSession
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

/** One of a list the app shows by name: a place the community meets, a way to give. */
data class NamedAddress(val name: String, val url: String)

/**
 * Every outside address InterTune uses, as one signed address book says them (AddressBook). A list is asked all at
 * once unless its own note says otherwise; "may be empty" marks the lists a book can empty, to stop asking there.
 */
data class Addresses(
    /** The news and questions (polls.json), asked at once: the newest signed copy wins. */
    val news: List<String>,
    /** Asked only when [news] gives nothing to believe. May be empty. */
    val newsLastResort: List<String>,
    /** The address book itself (addresses.json), "addresses" in a book: asked with the news, at once. */
    val book: List<String>,
    /** Asked only when [book] gives nothing, "addressesLastResort" in a book. May be empty. */
    val bookLastResort: List<String>,
    /** The newest version, signed (latest.json): every copy asked at once, with [releasesApi]. */
    val update: List<String>,
    /** The newest release as GitHub's API gives it, unsigned: every one asked at once, with [update]. May be empty. */
    val releasesApi: List<String>,
    /** The donors, signed (donors.json), asked at once. */
    val donors: List<String>,
    /** README > Donors, unsigned: asked at once, with [donors]. May be empty. */
    val donorsReadme: List<String>,
    /** Report a problem's Send to InterTune: tried in order, the next only when one is not there. */
    val report: List<String>,
    /** InterTune's own counter, without a slash at the end: the answers to questions, the daily count. */
    val count: String,
    /** Where the community meets: About and Support InterTune open these. May be empty. */
    val community: List<NamedAddress>,
    /** Help and support. */
    val forum: String,
    /** The code. */
    val code: String,
    /** The releases' page. */
    val releases: String,
    /** The issue tracker, without a slash at the end: its form is /new under it. */
    val issues: String,
    /** The ways to give, in Support InterTune, the first one the big button. May be empty. */
    val donate: List<NamedAddress>,
    /** The wiki, ending with a slash: its pages are under it. */
    val wiki: String,
    /** Translating the app. */
    val translate: String,
    /** The project's mail address, which About shows and copies. */
    val mail: String,
    /** The share page, ending with a slash. */
    val share: String,
    /** A room's web link, ending with a slash: the code comes after it. */
    val room: String,
    /** The Nostr relays asked for the address book, once there is a [nostrKey]. May be empty. */
    val nostr: List<String>,
    /** The project's Nostr key, 64 hex characters, or empty: no key, no Nostr. */
    val nostrKey: String,
    /** What leaves the phone, where it goes and when: the privacy page (18 Dec 2026), ending with a slash. */
    val privacy: String = "https://intertune.app/privacy/",
)

/**
 * The signed address book: one document, signed with the maintainer's key like the news (SignedDocument, kind
 * "addresses"), that says where every outside address the app uses is now. Leaving a platform (GitHub, the domain
 * intertune.app, Discord) is then one signed edit, and every installed app follows from its next news check (his
 * words of 3 Dec 2026: "always have an easy way off a platform if they ban us ... and redirect users that have the
 * app installed").
 *
 * Today's addresses are the built-in book ([builtIn]): nothing changes for anyone until a signed book says otherwise,
 * and then only the fields it gives. A field that is missing, or not what it should be (an address that is not
 * https, a relay that is not wss), keeps today's value; the rest of the book still counts. The newest book believed
 * is kept in the settings store and stands from then on, at every start, even when every host is gone later. It is
 * fetched with the news, as often, from its own hosts (addresses.json beside polls.json on each) and, once there is a
 * project Nostr key, from Nostr relays (NostrBook).
 *
 * This file is the only place in the app's code where InterTune's own addresses are written (AddressBookTest). The
 * news's own hosts and the counter are in services.properties (BuiltInKeys, Polls), the relays are Listen together's.
 * Written with tools/announce/announce.py addresses; the format is in docs/announcements.md.
 */
object AddressBook {
    private const val TAG = "AddressBook"

    // ---- today's addresses ------------------------------------------------------------------------------------

    private const val GITHUB = "https://github.com/ItzSkyeYT/InterTune"
    private const val SITE = "https://intertune.app"
    private const val SHARE = "$SITE/s/"
    private const val ROOM = "$SITE/together/"

    /**
     * InterTune for Discord's releases (Unreleased.DISCORD_PRESENCE). A stand-in: the add-on isn't published, so nothing is
     * there yet. Once it is, this becomes a field of the book like the others, so that a signed one can move it.
     */
    const val DISCORD_ADDON = "https://github.com/ItzSkyeYT/intertune-for-discord/releases"

    /** The names the app has words of its own for (support_discord, support_kofi, support_github, help_discord). */
    const val DISCORD = "Discord"
    const val INSTAGRAM = "Instagram"
    const val KO_FI = "Ko-fi"
    const val GITHUB_SPONSORS = "GitHub Sponsors"

    /**
     * The project's Nostr key, to find the book on Nostr relays: none yet. A new identity of the project, so his
     * yes first; until then, or until a signed book names one, nothing is asked of Nostr.
     */
    private const val NOSTR_KEY = ""

    /** The address book's file, beside polls.json on each host of the news. */
    const val FILE = "addresses.json"
    private const val NEWS_FILE = "polls.json"

    /**
     * Today's addresses, as the app had them written before the address book: the news's hosts ([newsHosts], and
     * [newsLastResort] after them), the counter ([count]) and the relays ([relays]) given by the build.
     */
    fun builtIn(newsHosts: List<String>, newsLastResort: List<String>, count: String, relays: List<String>) = Addresses(
        news = newsHosts,
        newsLastResort = newsLastResort,
        book = newsHosts.mapNotNull(::beside),
        bookLastResort = newsLastResort.mapNotNull(::beside),
        update = listOf("$SITE/news/latest.json"),
        releasesApi = listOf("https://api.github.com/repos/ItzSkyeYT/InterTune/releases/latest"),
        donors = listOf("$SITE/news/donors.json"),
        donorsReadme = listOf("https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/README.md"),
        report = listOf("$SITE/api/report"),
        count = count,
        // The community server: support, bug reports from people without a GitHub account, releases, crypto gifts. Then
        // InterTune's Instagram (13 Dec 2026, his "add everywhere"), shown by its name.
        community = listOf(NamedAddress(DISCORD, "https://discord.gg/68jmqhMjXk"), NamedAddress(INSTAGRAM, "https://www.instagram.com/intertune.official/")),
        forum = "$GITHUB/discussions",
        code = GITHUB,
        releases = "$GITHUB/releases",
        issues = "$GITHUB/issues",
        // InterTune's Ko-fi (8 Nov 2026), cards and PayPal; GitHub Sponsors on his own account beside it (21 Nov 2026).
        donate = listOf(
            NamedAddress(KO_FI, "https://ko-fi.com/intertune"),
            NamedAddress(GITHUB_SPONSORS, "https://github.com/sponsors/ItzSkyeYT"),
        ),
        wiki = "$SITE/wiki/",
        translate = "https://hosted.weblate.org/engage/intertune/",
        mail = "intertune.dev@gmail.com",
        share = SHARE,
        room = ROOM,
        nostr = relays,
        nostrKey = NOSTR_KEY,
        privacy = "$SITE/privacy/",
    )

    /** addresses.json in the folder of a news file (…/polls.json), or null for an address that is not one. */
    internal fun beside(newsFile: String): String? =
        if (newsFile.endsWith("/$NEWS_FILE")) newsFile.removeSuffix(NEWS_FILE) + FILE else null

    // ---- reading a book -----------------------------------------------------------------------------------------

    /** Hosts in one list at most: the hosts are asked at once. */
    const val MOST_HOSTS = 8
    const val MOST_RELAYS = 12
    const val MOST_NAMED = 6
    const val MOST_NAME = 40
    private const val MOST_CHARS = 2000

    private val MAIL = Regex("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,24}")
    private val NOSTR_KEY_FORM = Regex("[0-9a-f]{64}")

    /**
     * A believed book's [payload] read over [defaults], field by field: each field the book gives as it should be
     * replaces the default, each other one keeps it. Not a book at all: [defaults] whole.
     *
     * A list replaces the default with its good entries, in its order, without repeats, the first [MOST_HOSTS] (or
     * [MOST_RELAYS], [MOST_NAMED]); a list with none good keeps the default. Only the lists that may be empty can be
     * emptied, by an empty list: the last resorts, the unsigned GitHub copies, the community, the ways to give and the
     * relays. The news, the update, the donors, the book's own hosts and the report always have somewhere to go.
     */
    fun read(payload: String?, defaults: Addresses): Addresses {
        val o = payload?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return defaults
        return Addresses(
            news = o.list("news", defaults.news, ::page, MOST_HOSTS, mayBeEmpty = false),
            newsLastResort = o.list("newsLastResort", defaults.newsLastResort, ::page, MOST_HOSTS, mayBeEmpty = true),
            book = o.list("addresses", defaults.book, ::page, MOST_HOSTS, mayBeEmpty = false),
            bookLastResort = o.list("addressesLastResort", defaults.bookLastResort, ::page, MOST_HOSTS, mayBeEmpty = true),
            update = o.list("update", defaults.update, ::page, MOST_HOSTS, mayBeEmpty = false),
            releasesApi = o.list("releasesApi", defaults.releasesApi, ::page, MOST_HOSTS, mayBeEmpty = true),
            donors = o.list("donors", defaults.donors, ::page, MOST_HOSTS, mayBeEmpty = false),
            donorsReadme = o.list("donorsReadme", defaults.donorsReadme, ::page, MOST_HOSTS, mayBeEmpty = true),
            report = o.list("report", defaults.report, ::page, MOST_HOSTS, mayBeEmpty = false),
            count = o.single("count", defaults.count, ::root),
            community = o.named("community", defaults.community),
            forum = o.single("forum", defaults.forum, ::page),
            code = o.single("code", defaults.code, ::page),
            releases = o.single("releases", defaults.releases, ::page),
            issues = o.single("issues", defaults.issues, ::root),
            donate = o.named("donate", defaults.donate),
            wiki = o.single("wiki", defaults.wiki, ::folder),
            translate = o.single("translate", defaults.translate, ::page),
            mail = o.single("mail", defaults.mail, ::mail),
            share = o.single("share", defaults.share, ::folder),
            room = o.single("room", defaults.room, ::folder),
            nostr = o.list("nostr", defaults.nostr, ::relay, MOST_RELAYS, mayBeEmpty = true),
            nostrKey = o.single("nostrKey", defaults.nostrKey, ::nostrKey),
            privacy = o.single("privacy", defaults.privacy, ::folder),
        )
    }

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.single(name: String, default: String, check: (String) -> String?): String =
        text(name)?.let(check) ?: default

    private fun JsonObject.list(name: String, default: List<String>, check: (String) -> String?, most: Int, mayBeEmpty: Boolean): List<String> {
        val array = this[name] as? JsonArray ?: return default
        if (array.isEmpty()) return if (mayBeEmpty) emptyList() else default
        val good = array.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.let(check) }.distinct().take(most)
        return good.ifEmpty { default }
    }

    private fun JsonObject.named(name: String, default: List<NamedAddress>): List<NamedAddress> {
        val array = this[name] as? JsonArray ?: return default
        if (array.isEmpty()) return emptyList()
        val good = array.mapNotNull { entry ->
            val o = entry as? JsonObject ?: return@mapNotNull null
            val label = o.text("name")?.trim()?.takeIf { it.isNotEmpty() && it.length <= MOST_NAME && it.none(Char::isISOControl) }
            val url = o.text("url")?.let(::page)
            if (label == null || url == null) null else NamedAddress(label, url)
        }.distinctBy { it.url }.take(MOST_NAMED)
        return good.ifEmpty { default }
    }

    /** [value] when it is an https address with a host, and nothing hidden in it (no spaces, no user before the host). */
    internal fun page(value: String): String? = address(value, "https")

    /** A relay: the same with wss. */
    internal fun relay(value: String): String? = address(value, "wss")

    private fun address(value: String, scheme: String): String? {
        val text = value.trim()
        if (text.isEmpty() || text.length > MOST_CHARS || text.any { it.isWhitespace() || it.isISOControl() }) return null
        // Up to the #: what comes after it is the page's own and never reaches the host (matrix.to's rooms are
        // written in it, #/#room:server, with a second # that a strict reading refuses).
        val uri = runCatching { URI(text.substringBefore('#')) }.getOrNull() ?: return null
        if (!uri.scheme.equals(scheme, ignoreCase = true) || uri.host.isNullOrBlank() || uri.rawUserInfo != null) return null
        return text
    }

    /** A folder the app puts more after: an https address with no ? or #, ending with a slash (one is added). */
    internal fun folder(value: String): String? {
        val text = bare(value) ?: return null
        return if (text.endsWith("/")) text else "$text/"
    }

    /** A root the app puts /something after: an https address with no ? or #, the slashes at its end taken off. */
    internal fun root(value: String): String? = bare(value)?.trimEnd('/')

    private fun bare(value: String): String? {
        val text = page(value) ?: return null
        return if ('?' in text || '#' in text) null else text
    }

    internal fun mail(value: String): String? = value.trim().takeIf { it.length <= 254 && MAIL.matches(it) }

    internal fun nostrKey(value: String): String? = value.trim().lowercase().takeIf { NOSTR_KEY_FORM.matches(it) }

    // ---- the book in force ----------------------------------------------------------------------------------------

    /** A book taken: its payload, and the key that signed it. */
    private class Taken(val payload: String, val key: String)

    private data class Stamp(val taken: Taken?, val official: Boolean)

    @Volatile
    private var taken: Taken? = null

    @Volatile
    private var memo: Pair<Stamp, Addresses>? = null

    /** Today's addresses in this build: the news's hosts and the counter from services.properties, the rooms' relays. */
    private fun builtInHere(): Addresses =
        builtIn(Polls.BUILT_IN_SOURCES, Polls.BUILT_IN_LAST_RESORT, Polls.BUILT_IN_COUNT_URL, TogetherSession.PUBLIC_RELAYS)

    /**
     * The addresses to use now: the book in force read over today's. Today's alone until a book is taken, and always
     * in a build that is not InterTune's own (BuiltInKeys.official): a fork leaves InterTune's services alone and
     * never takes a book (FORKS.md). Read at each use, as BuiltInKeys' are.
     */
    val current: Addresses
        get() {
            val official = BuiltInKeys.official
            val stamp = Stamp(if (official) taken else null, official)
            memo?.let { (was, addresses) -> if (was == stamp) return addresses }
            val addresses = read(stamp.taken?.payload, builtInHere())
            memo = stamp to addresses
            return addresses
        }

    /** The share page's addresses a link is known by: the book's, and today's, so a link shared before a move still opens. */
    val sharePages: List<String> get() = listOf(current.share, SHARE).distinct()

    /** A room's web links the same way: the book's and today's, so an invite sent before a move still joins. */
    val roomPages: List<String> get() = listOf(current.room, ROOM).distinct()

    /** Whether [entry] is the one the app has words of its own for, by [name] ([DISCORD], [KO_FI], [GITHUB_SPONSORS]). */
    fun isNamed(entry: NamedAddress, name: String): Boolean = entry.name.equals(name, ignoreCase = true)

    /** Whether [url] is on GitHub, whose name and logo the code's button wears. */
    fun onGitHub(url: String): Boolean = host(url) in setOf("github.com", "www.github.com")

    /** The site's name for a button: [url]'s host without "www.". */
    fun siteName(url: String): String = host(url)?.removePrefix("www.") ?: url

    private fun host(url: String): String? = runCatching { URI(url.substringBefore('#')).host?.lowercase() }.getOrNull()

    /** Whether a book signed with [key] stands: one of this build's keys ([keys]), and not withdrawn since ([revoked]). */
    internal fun stands(key: String, revoked: Set<String>, keys: List<SignedDocument.Key> = SigningKeys.BUILT_IN): Boolean =
        keys.any { it.id == key && (it.spare || key !in revoked) }

    /** At the start, before anything reads an address: the book taken before, while its key stands. */
    fun load(context: Context) {
        val store = context.dataStore
        val payload = store[SignedAddressesKey] ?: return
        val key = store[SignedAddressesKeyIdKey] ?: return
        if (!stands(key, store.get(RevokedSigningKeysKey, emptySet()))) {
            Log.w(TAG, "The address book kept was signed with a key that no longer stands: today's addresses until a new one")
            return
        }
        taken = Taken(payload, key)
    }

    /**
     * Where the book is asked: its own hosts at once ([Addresses.book]); when they give nothing to believe ([askFurther]),
     * its last resort and today's hosts not asked yet. So a book naming hosts that are all gone later never strands a
     * phone while one of today's hosts still serves a newer book. Each host once at most.
     */
    internal fun hostsOf(book: Addresses, today: Addresses): Pair<List<String>, List<String>> {
        val first = book.book.distinct()
        return first to (book.bookLastResort + today.book + today.bookLastResort).distinct().filter { it !in first }
    }

    /**
     * Whether to ask past the book's own hosts: they gave nothing to believe ([found] false), and not because every
     * one of the [asked] said it has no such file ([missing], HTTP 404). That is no book put up yet, and the last
     * resort has none either: GitLab is not asked at every check for a file nobody wrote (it is not a CDN). A host
     * gone answers otherwise (no such name, refused, a page that is no book).
     */
    internal fun askFurther(found: Boolean, missing: Int, asked: Int): Boolean = !found && (asked == 0 || missing < asked)

    /** Of two books believed, the one with the higher number; [a] when they have the same. */
    internal fun newer(a: SignedDocument.Accepted?, b: SignedDocument.Accepted?): SignedDocument.Accepted? = when {
        a == null -> b
        b == null -> a
        b.seq > a.seq -> b
        else -> a
    }

    /**
     * Asks for a newer book, with the news check and as often (PollChecker): its hosts ([hostsOf]) and, with a project
     * key, the Nostr relays, all at once. The newest book believed is kept and is in force at once. Never throws: a
     * book not found leaves the one in force.
     */
    suspend fun refresh(context: Context, now: Long = System.currentTimeMillis()) {
        if (!BuiltInKeys.official) return
        runCatching {
            val store = context.dataStore
            val highest = store.get(SignedAddressesSeqKey, 0L)
            val revoked = store.get(RevokedSigningKeysKey, emptySet())
            val book = current
            val (hosts, lastResort) = hostsOf(book, builtInHere())
            val open = { body: String -> SignedDocument.open(body, SignedDocument.ADDRESSES, SigningKeys.BUILT_IN, highest, revoked, now) }
            val missing = AtomicInteger(0)
            val fetch = { url: String -> SignedSources.fetch(url).also { if (it == SignedSources.Fetched.Failed("HTTP 404")) missing.incrementAndGet() } }
            val (found, onNostr) = coroutineScope {
                val web = async {
                    val first = SignedSources.best(hosts, fetch, emptyList(), open)
                    first.notes.forEach { Log.i(TAG, it) }
                    if (!askFurther(first.found != null, missing.get(), hosts.size) || lastResort.isEmpty()) first.found?.accepted
                    else SignedSources.best(lastResort, fetch, emptyList(), open).also { last ->
                        last.notes.forEach { Log.i(TAG, "then $it") }
                    }.found?.accepted
                }
                val relays = async { runCatching { NostrBook.fetch(book.nostr, book.nostrKey, open) }.getOrNull() }
                web.await() to relays.await()
            }
            if (onNostr != null) Log.i(TAG, "Nostr: number ${onNostr.seq}")
            newer(found, onNostr)?.let { take(context, it) }
        }.onFailure { Log.w(TAG, "No address book this time: ${ErrorText.withoutAddresses(it.toString())}") }
    }

    private suspend fun take(context: Context, accepted: SignedDocument.Accepted) {
        if (taken?.payload != accepted.payload) {
            context.dataStore.edit {
                it[SignedAddressesKey] = accepted.payload
                it[SignedAddressesKeyIdKey] = accepted.key
            }
            taken = Taken(accepted.payload, accepted.key)
            Log.i(TAG, "Address book number ${accepted.seq} taken")
        }
        SignedSources.remember(context, accepted, SignedAddressesSeqKey)
    }

    /** A key withdrawn (SignedSources.remember): the book it signed is dropped, today's addresses until a new one. */
    suspend fun withdrawn(context: Context, revoked: Set<String>) {
        val book = taken ?: return
        if (stands(book.key, revoked)) return
        taken = null
        context.dataStore.edit {
            it.remove(SignedAddressesKey)
            it.remove(SignedAddressesKeyIdKey)
        }
        Log.w(TAG, "The address book's key was withdrawn: today's addresses until a new book")
    }
}

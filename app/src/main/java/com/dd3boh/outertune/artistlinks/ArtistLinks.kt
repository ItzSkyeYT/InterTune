/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import com.dd3boh.outertune.artistlinks.LinkPart.CONCERTS
import com.dd3boh.outertune.artistlinks.LinkPart.SOCIALS
import com.dd3boh.outertune.artistlinks.LinkPart.SUPPORT
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.Normalizer

/** The parts of the Socials and support screen, in its order (ArtistLinksScreen). */
enum class LinkPart { SUPPORT, SOCIALS, CONCERTS }

/**
 * Where a link of an artist's leads, in the order the screen shows them.
 *
 * A link counts only when MusicBrainz files it under one of [types] and it stands on one of [hosts]. The filing alone
 * is not enough: of a hundred of MusicBrainz's "patronage" links read on 21 Dec 2026, most were Patreon's and the rest
 * went to sites long gone, a library's catalogue and a clothes shop, and a row that says Ko-fi has to open Ko-fi.
 *
 * [label] is the place's own name, the same in every language; null for the artist's shop and website, which the app's
 * words name.
 */
enum class LinkPlace(val part: LinkPart, val label: String?, internal val types: Set<String>, internal vararg val hosts: String) {
    BANDCAMP(SUPPORT, "Bandcamp", setOf("bandcamp"), "bandcamp.com"),
    KO_FI(SUPPORT, "Ko-fi", TIPS, "ko-fi.com"),
    PATREON(SUPPORT, "Patreon", TIPS, "patreon.com"),
    BUY_ME_A_COFFEE(SUPPORT, "Buy Me a Coffee", TIPS, "buymeacoffee.com"),
    PAYPAL(SUPPORT, "PayPal", TIPS, "paypal.me", "paypal.com"),
    LIBERAPAY(SUPPORT, "Liberapay", TIPS, "liberapay.com"),
    TIPEEE(SUPPORT, "Tipeee", TIPS, "tipeee.com"),

    /** Their own shop, on their own domain only: see [LinkRules.ownDomain]. */
    SHOP(SUPPORT, null, setOf("purchase for mail-order", "purchase for download")),
    WEBSITE(SUPPORT, null, setOf(HOMEPAGE)),

    INSTAGRAM(SOCIALS, "Instagram", NETWORKS, "instagram.com"),
    YOUTUBE(SOCIALS, "YouTube", NETWORKS, "youtube.com"),
    X(SOCIALS, "X", NETWORKS, "x.com", "twitter.com"),
    FACEBOOK(SOCIALS, "Facebook", NETWORKS, "facebook.com"),
    TIKTOK(SOCIALS, "TikTok", NETWORKS, "tiktok.com"),
    SOUNDCLOUD(SOCIALS, "SoundCloud", NETWORKS, "soundcloud.com"),
    THREADS(SOCIALS, "Threads", NETWORKS, "threads.com", "threads.net"),
    BLUESKY(SOCIALS, "Bluesky", NETWORKS, "bsky.app"),
    TWITCH(SOCIALS, "Twitch", NETWORKS, "twitch.tv"),

    /** Run by anyone, on any address: the servers named after it ([LinkRules.isMastodon]) and a few known ones. */
    MASTODON(SOCIALS, "Mastodon", NETWORKS, "mas.to", "fosstodon.org", "hachyderm.io", "sonomu.club", "chaos.social", "kolektiva.social", "musician.social"),

    BANDSINTOWN(CONCERTS, "Bandsintown", setOf("bandsintown"), "bandsintown.com"),
    SONGKICK(CONCERTS, "Songkick", setOf("songkick"), "songkick.com");

    /** Whether money given there goes to the artist by the place's own way of working: Bandcamp and the tip pages. */
    val pays: Boolean get() = part == SUPPORT && this != SHOP && this != WEBSITE
}

/** What MusicBrainz files an artist's official website under. */
private const val HOMEPAGE = "official homepage"

/** What it files a tip page under: "patronage" now, "crowdfunding" for some of the older ones (that one is mostly campaigns). */
private val TIPS = setOf("patronage", "crowdfunding")

/** What it files a page on a network under: Twitch among the video channels. */
private val NETWORKS = setOf("social network", "youtube", "soundcloud", "video channel")

/** One of an artist's links as MusicBrainz has it: what it is filed under, and its address. */
data class FiledLink(val type: String, val address: String)

/** One of an artist's links as the screen shows it, its [address] an http or https one, as it was read and will be opened. */
data class ArtistLink(val place: LinkPlace, val address: String) {
    /** The address under the row's name: "subfocus.com", "ko-fi.com/someone" ([LinkRules.shown]). */
    val shown: String get() = address.toHttpUrlOrNull()?.let(LinkRules::shown) ?: address
}

/**
 * What MusicBrainz knows of an artist: their id there ([artist], null when it knows nobody by their channel) and their
 * [links], one for each place, in the screen's order.
 */
data class ArtistLinks(val artist: String?, val links: List<ArtistLink>) {
    fun of(part: LinkPart): List<ArtistLink> = links.filter { it.place.part == part }

    /** Whether a page that pays them is known. Without one the screen offers a search on Bandcamp. */
    val payable: Boolean get() = links.any { it.place.pays }

    companion object {
        val NONE = ArtistLinks(artist = null, links = emptyList())
    }
}

/** Which of MusicBrainz's links are shown, and as what: no network and no Android here, so it is tested on real answers. */
internal object LinkRules {
    /**
     * The links to show out of [filed], everything MusicBrainz has for an artist: one for each place, in the screen's
     * order. [name], the artist's as the app shows it, and [channels], their YouTube ids, only choose between two links
     * of the same artist to the same place ([sure]): whose links these are is settled before.
     */
    fun choose(filed: List<FiledLink>, name: String, channels: List<String>): List<ArtistLink> {
        val read = filed.mapNotNull { link -> read(link.address)?.let { link.type to it } }
        val homepages = read.filter { it.first == HOMEPAGE }.map { it.second }
        val website = homepages.filter { isWebsite(it) }.minByOrNull { site(it, name) }
        val domains = homepages.filter { isWebsite(it) }.mapNotNull { ownDomain(it, name) }
        val shop = read.filter { (type, url) -> type in LinkPlace.SHOP.types && domains.any { url on it } }
            .map { it.second }.filter { website == null || whole(it) != whole(website) }.minByOrNull { shop(it) }
        val placed = read.mapNotNull { (type, url) -> placeOf(type, url)?.let { it to url } }.groupBy({ it.first }, { it.second })
        return LinkPlace.entries.mapNotNull { place ->
            val url = when (place) {
                LinkPlace.WEBSITE -> website
                LinkPlace.SHOP -> shop
                else -> placed[place]?.minByOrNull { sure(it, name, channels) }
            }
            url?.let { ArtistLink(place, it.toString()) }
        }
    }

    /** An address that can be opened as a link: http or https, and with no name or password written in it. */
    private fun read(address: String): HttpUrl? =
        address.trim().toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }

    /** Whether the address is on [domain] itself or under it: "store.taylorswift.com" on "taylorswift.com". */
    private infix fun HttpUrl.on(domain: String) = host == domain || host.endsWith(".$domain")

    /**
     * The place an address filed under [type] leads to, or null for none of ours. An official website that is a page on
     * one of the places (an artist whose only site is their Bandcamp) is that place's. A place's front door is nobody's page.
     */
    private fun placeOf(type: String, url: HttpUrl): LinkPlace? = LinkPlace.entries.firstOrNull { place ->
        (type in place.types || type == HOMEPAGE) && (place.hosts.any { url on it } || (place == LinkPlace.MASTODON && isMastodon(url)))
    }?.takeUnless { place ->
        // An artist is a page of the place, or on Bandcamp a name before it.
        if (place == LinkPlace.BANDCAMP) url.host.removePrefix("www.") in place.hosts else url.pathSegments.all { it.isEmpty() }
    }

    /** mastodon.social/@name, mstdn.jp/@name: a server that says what it is, and a person on it. */
    private fun isMastodon(url: HttpUrl) =
        ("mastodon" in url.host || "mstdn" in url.host) && url.pathSegments.first().startsWith("@")

    /** How sure it is that a link is the artist's own main page on its network, the surest first. */
    private fun sure(url: HttpUrl, name: String, channels: List<String>): Int {
        val page = letters(url.host.removePrefix("www.").substringBefore('.').takeIf { url on "bandcamp.com" } ?: url.pathSegments.joinToString(""))
        val wanted = letters(name)
        return when {
            // The very channel of the page: of Taylor Swift's two on YouTube, nothing else says which is hers.
            url.pathSegments.any { it in channels } -> 0
            // The label's channel of videos: SubFocusVEVO beside SubFocus.
            "vevo" in page -> 4
            wanted.isEmpty() -> 3
            page == wanted -> 1
            wanted in page -> 2
            else -> 3
        }
    }

    // ---- the website and the shop ----

    /** Kept copies and places that are no website of theirs. Those of [LinkPlace] are shown as what they are. */
    private val NOT_A_WEBSITE = listOf("archive.org", "myspace.com")

    private fun isWebsite(url: HttpUrl) =
        NOT_A_WEBSITE.none { url on it } && LinkPlace.entries.none { place -> place.hosts.any { url on it } }

    /** Which of several official websites: their own domain first, then a site's front page, then a page on somebody else's. */
    private fun site(url: HttpUrl, name: String): Int = when {
        letters(name).let { it.length >= 3 && it in letters(url.host) } -> 0
        url.encodedPath == "/" -> 1
        else -> 2
    }

    /**
     * The domain that is the artist's own, going by their official website: "taylorswift.com" for www.taylorswift.com,
     * "tameimpala.com" for official.tameimpala.com. Null for a page on somebody else's site, a label's mostly
     * (ear-music.net/artists/babymetal), whose shop is not the artist's.
     */
    internal fun ownDomain(website: HttpUrl, name: String): String? {
        val host = website.host.removePrefix("www.")
        if (LABELS.any { it in host }) return null
        val parts = host.split('.')
        val wanted = letters(name)
        if (wanted.length >= 3) {
            val at = parts.indexOfLast { wanted in letters(it) }
            if (at >= 0 && isEnding(parts.drop(at + 1))) return parts.drop(at).joinToString(".")
        }
        return host.takeIf { website.encodedPath == "/" }
    }

    /** What is left after a domain's own name: "com", or "co.uk". */
    private fun isEnding(parts: List<String>) =
        parts.size == 1 || (parts.size == 2 && parts[1].length == 2 && parts[0] in setOf("co", "com", "net", "org", "ne", "or", "gen"))

    /**
     * The record companies' own shops, which give an artist a page or a name of their own (taylorswift.universal-music.de).
     * Their shops keep the money, and under these rows the screen says that it goes to the artist.
     */
    private val LABELS = listOf("universal-music", "universalmusic", "umusic", "sonymusic", "warnermusic", "ibighit", "weverse")

    /** Which of several shops of theirs: the shop itself before its copies for one country (storeuk., storeca.). */
    private fun shop(url: HttpUrl): Int = when {
        url.host.substringBefore('.') in SHOP_NAMES -> 0
        !hasOwnHost(url) -> 1
        else -> 2
    }

    private val SHOP_NAMES = listOf("store", "shop", "merch")

    /** Whether a shop has an address of its own, "store.taylorswift.com", not a page of the website. */
    private fun hasOwnHost(shop: HttpUrl) = SHOP_NAMES.any { shop.host.startsWith(it) }

    // ---- how an address is shown ----

    /**
     * An address as the screen shows it: no https://, no www. and nothing after a question mark. A shop with an address
     * of its own says whose it is by that alone, so the page of it that MusicBrainz names is left out.
     */
    fun shown(url: HttpUrl): String = if (url.query != null || hasOwnHost(url)) url.host.removePrefix("www.") else whole(url)

    private fun whole(url: HttpUrl): String {
        val page = url.pathSegments.filter { it.isNotEmpty() }
        // As it reads, unless something unseen is in it: a mark that turns the writing round would show another address.
        val plain = page.all { part -> part.none { it.category == CharCategory.FORMAT || it.category == CharCategory.CONTROL } }
        return (listOf(url.host.removePrefix("www.")) + if (plain) page else url.encodedPathSegments.filter { it.isNotEmpty() }).joinToString("/")
    }

    // ---- names ----

    /**
     * Whether an artist MusicBrainz calls [theirs], and files under [sortName], is the one the app calls [name]: the same
     * letters, or the sort name's words in any order ("Yonezu, Kenshi", whose name there is 米津玄師, for Kenshi Yonezu).
     * Only ever asked to refuse an artist found by a channel (MusicBrainz.whose), never to find one.
     */
    fun sameName(name: String, theirs: String, sortName: String): Boolean {
        val wanted = letters(name)
        if (wanted.isEmpty()) return name.trim().equals(theirs.trim(), ignoreCase = true)
        return wanted == letters(theirs) || wordsOf(name).let { it.isNotEmpty() && it == wordsOf(sortName) }
    }

    /** [text]'s letters and figures alone, small and without accents: how a name is written in an address. */
    private fun letters(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }

    private fun wordsOf(text: String): Set<String> = text.split(' ', ',', '-').map(::letters).filter { it.isNotEmpty() }.toSet()
}

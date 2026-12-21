/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import com.dd3boh.outertune.artistlinks.LinkPlace.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Which of MusicBrainz's links the Socials and support screen shows, and as what (LinkRules), on what MusicBrainz really
 * had for six artists on 21 Dec 2026 (src/test/resources/artist-links, trimmed to type, address and whether it's over).
 */
class LinkRulesTest {

    private fun answer(name: String) = File("src/test/resources/artist-links/artist-$name.json").readText()

    private fun linksOf(file: String, name: String, vararg channels: String): Map<LinkPlace, String> =
        LinkRules.choose(MusicBrainz.filed(answer(file)), name, channels.toList()).associate { it.place to it.address }

    private fun choose(name: String, vararg links: Pair<String, String>, channels: List<String> = emptyList()): Map<LinkPlace, String> =
        LinkRules.choose(links.map { FiledLink(it.first, it.second) }, name, channels).associate { it.place to it.address }

    @Test
    fun `Sub Focus has a website, five networks and two concert pages, and no page that pays him`() {
        val links = linksOf("sub-focus", "Sub Focus", "UC5voZL17OfUOvy8EcCGHZog")
        assertEquals(
            mapOf(
                WEBSITE to "http://www.subfocus.com/",
                INSTAGRAM to "https://www.instagram.com/subfocus/",
                // Not his label's channel of videos, SubFocusVEVO, beside it.
                YOUTUBE to "https://www.youtube.com/SubFocus",
                X to "https://twitter.com/subfocus",
                FACEBOOK to "https://www.facebook.com/subfocus",
                SOUNDCLOUD to "https://soundcloud.com/subfocus",
                BANDSINTOWN to "https://www.bandsintown.com/a/10457952",
                SONGKICK to "https://www.songkick.com/artists/517700",
            ),
            links,
        )
        // Beatport and Qobuz sell his music, and are no shop of his.
        assertFalse(ArtistLinks("id", links.map { ArtistLink(it.key, it.value) }).payable)
    }

    @Test
    fun `Taylor Swift's shop is her own, and none of her label's or the stores'`() {
        val filed = MusicBrainz.filed(answer("taylor-swift"))
        val shops = filed.filter { it.type == "purchase for mail-order" }.map { it.address }
        assertEquals("the answer has her own three among the label's and the stores'", 11, shops.size)
        val links = linksOf("taylor-swift", "Taylor Swift", "UCPC0L1d253x-KuMNwa05TpA", "UCqECaJ8Gagnn7YCbPEzWH6g")
        // The shop itself, not storeuk. or storeca., and never universal-music's, whose taylorswift. address looks like hers.
        assertEquals("https://store.taylorswift.com/collections/music-products", links[SHOP])
        assertEquals("https://www.taylorswift.com/", links[WEBSITE])
        // Of two channels with no name in their address, the one her page's Subscribe button is for: the other is the label's.
        assertEquals("https://www.youtube.com/channel/UCqECaJ8Gagnn7YCbPEzWH6g", links[YOUTUBE])
        assertEquals("https://www.threads.com/@taylorswift", links[THREADS])
        assertEquals("https://www.tiktok.com/@taylorswift", links[TIKTOK])
        // Weibo, VK, Snapchat, Tumblr and Dailymotion are there too, and are none of ours.
        assertEquals(setOf(SHOP, WEBSITE, INSTAGRAM, YOUTUBE, X, FACEBOOK, TIKTOK, SOUNDCLOUD, THREADS, BANDSINTOWN, SONGKICK), links.keys)
    }

    @Test
    fun `a record company's shop is never the artist's, even when the official website is a page of it`() {
        // A website that is the company's: its shop beside it would be taken for the artist's.
        assertNull(choose("BABYMETAL", "official homepage" to "https://www.ear-music.net/artists/babymetal/", "purchase for mail-order" to "https://shop.ear-music.net/babymetal")[SHOP])
        assertNull(choose("Taylor Swift", "official homepage" to "https://taylorswift.universal-music.de/", "purchase for mail-order" to "https://taylorswift.universal-music.de/shop")[SHOP])
        assertNull(choose("BTS", "official homepage" to "http://bts.ibighit.com/", "purchase for mail-order" to "https://bts.ibighit.com/shop")[SHOP])
        assertNull("no website, so nothing says the shop is theirs", choose("Someone", "purchase for mail-order" to "https://store.someone.com/")[SHOP])
        assertNull("another domain", choose("Sleeping With Sirens", "official homepage" to "https://sirensmusic.co/", "purchase for mail-order" to "https://sirensmerch.co/")[SHOP])
        assertNull("another artist's page on the same host for websites", choose("Someone", "official homepage" to "http://someone.free.fr/", "purchase for mail-order" to "http://label.free.fr/shop")[SHOP])
        assertNull("a domain that only ends like it", choose("Blur", "official homepage" to "http://www.blur.co.uk/", "purchase for mail-order" to "https://www.notblur.co.uk/")[SHOP])
        assertNull(choose("Blur", "official homepage" to "http://www.blur.co.uk/", "purchase for mail-order" to "https://www.amazon.co.uk/blur")[SHOP])
    }

    @Test
    fun `a shop on the artist's own domain is theirs, wherever on it`() {
        assertEquals("https://store.4kcarpet.com/category/music", linksOf("passengerprincess", "passengerprincess")[SHOP])
        assertEquals("https://shop.blur.co.uk/", choose("Blur", "official homepage" to "http://www.blur.co.uk/", "purchase for mail-order" to "https://shop.blur.co.uk/")[SHOP])
        assertEquals("https://shop.tameimpala.com/", choose("Tame Impala", "official homepage" to "https://official.tameimpala.com/", "purchase for mail-order" to "https://shop.tameimpala.com/")[SHOP])
        assertEquals("https://thirdworlds.net/shop", choose("Death Grips", "official homepage" to "https://thirdworlds.net/", "purchase for mail-order" to "https://thirdworlds.net/shop")[SHOP])
        // The website itself, filed as a shop too, is one row and not two.
        assertEquals(setOf(WEBSITE), choose("Someone", "official homepage" to "http://www.someone.com/", "purchase for mail-order" to "https://someone.com").keys)
    }

    @Test
    fun `whose domain it is, going by the official website`() {
        fun own(website: String, name: String) = LinkRules.ownDomain(website.toHttpUrl(), name)
        assertEquals("taylorswift.com", own("https://www.taylorswift.com/", "Taylor Swift"))
        assertEquals("tameimpala.com", own("https://official.tameimpala.com/", "Tame Impala"))
        assertEquals("pinkfloyd.com", own("https://www.pinkfloyd.com/home.php", "Pink Floyd"))
        assertEquals("beyonce.com", own("https://www.beyonce.com/", "Beyoncé"))
        assertEquals("uk.cave.town", own("https://uk.cave.town/", "Cavetown"))
        assertNull(own("https://www.ear-music.net/artists/babymetal/", "BABYMETAL"))
        assertNull(own("http://bts.ibighit.com/", "BTS"))
        assertEquals("a name of two letters is in every address: the website's own then", "iuofficial.com", own("https://www.iuofficial.com/", "IU"))
    }

    @Test
    fun `Bandcamp and the tip pages pay the artist, a campaign that is over doesn't`() {
        val palmer = linksOf("amanda-palmer", "Amanda Palmer")
        assertEquals("https://amandapalmer.bandcamp.com/", palmer[BANDCAMP])
        assertEquals("https://www.patreon.com/amandapalmer", palmer[PATREON])
        assertTrue(palmer.values.none { "kickstarter" in it })
        // Her own account and not her newspaper's, AFPwire, which comes first in the answer.
        assertEquals("https://twitter.com/amandapalmer", palmer[X])
        assertTrue(ArtistLinks("id", palmer.map { ArtistLink(it.key, it.value) }).payable)

        val tips = choose(
            "Someone",
            "patronage" to "https://liberapay.com/someone/", "patronage" to "https://www.paypal.me/someone", "patronage" to "https://www.buymeacoffee.com/someone",
            "crowdfunding" to "https://ko-fi.com/someone", "patronage" to "https://fr.tipeee.com/someone", "patronage" to "https://www.patreon.com/someone",
        )
        assertEquals("in the screen's order", listOf(KO_FI, PATREON, BUY_ME_A_COFFEE, PAYPAL, LIBERAPAY, TIPEEE), tips.keys.toList())
    }

    @Test
    fun `a link filed as a tip page counts only on a tip page's address`() {
        // All of these are filed under patronage on MusicBrainz, or could be by anyone.
        val odd = choose(
            "Someone",
            "patronage" to "https://data.bnf.fr/14853692/", "patronage" to "https://owslagoods.com/", "patronage" to "https://www.pledgemusic.com/artists/someone",
            "patronage" to "https://patreon.com.example.org/someone", "patronage" to "https://notko-fi.com/someone",
            // A name written before the address, to look like another one.
            "patronage" to "https://ko-fi.com@example.org/someone", "patronage" to "https://someone:secret@ko-fi.com/someone",
            "patronage" to "javascript:alert(1)", "patronage" to "intent://ko-fi.com/someone#Intent;scheme=https;end", "patronage" to "market://details?id=x", "patronage" to "",
            // The front door, nobody's page.
            "patronage" to "https://ko-fi.com/", "social network" to "https://www.instagram.com", "bandcamp" to "https://bandcamp.com/someone", "bandcamp" to "https://www.bandcamp.com/",
            // The right address filed as something else.
            "other databases" to "https://ko-fi.com/someone", "fanpage" to "https://www.facebook.com/someonefans",
        )
        assertEquals(emptyMap<LinkPlace, String>(), odd)
    }

    @Test
    fun `what is over is left out`() {
        val links = linksOf("tame-impala", "Tame Impala")
        // http://www.tameimpala.com/ and instagram.com/tame__impala are over.
        assertEquals("https://official.tameimpala.com/", links[WEBSITE])
        assertEquals("https://www.instagram.com/tameimpala/", links[INSTAGRAM])
        assertTrue(MusicBrainz.filed(answer("tame-impala")).none { "tame__impala" in it.address || it.address == "http://www.tameimpala.com/" })
    }

    @Test
    fun `the website is the artist's own before a page on their label's`() {
        assertEquals("https://www.babymetal.com/", linksOf("babymetal", "BABYMETAL")[WEBSITE])
        // Whatever the order they come in.
        assertEquals("https://www.babymetal.com/", choose("BABYMETAL", "official homepage" to "https://www.ear-music.net/artists/babymetal/", "official homepage" to "https://www.babymetal.com/")[WEBSITE])
        assertEquals("a page on another's site still says who they are", "https://www.ear-music.net/artists/babymetal/", choose("BABYMETAL", "official homepage" to "https://www.ear-music.net/artists/babymetal/")[WEBSITE])
        assertEquals("a kept copy is no website", emptyMap<LinkPlace, String>(), choose("Van Halen", "official homepage" to "https://web.archive.org/web/2009/http://www.van-halen.com/"))
        // An artist whose only site is their Bandcamp or their Facebook page.
        assertEquals(mapOf(BANDCAMP to "https://someone.bandcamp.com/"), choose("Someone", "official homepage" to "https://someone.bandcamp.com/"))
        assertEquals(mapOf(FACEBOOK to "https://www.facebook.com/someone"), choose("Someone", "official homepage" to "https://www.facebook.com/someone"))
    }

    @Test
    fun `the networks come in the screen's order, one button for each`() {
        val links = choose(
            "Someone",
            "social network" to "https://mastodon.social/@someone", "video channel" to "https://www.twitch.tv/someone", "social network" to "https://bsky.app/profile/someone.bsky.social",
            "social network" to "https://www.threads.net/@someone", "soundcloud" to "https://soundcloud.com/someone", "social network" to "https://www.tiktok.com/@someone",
            "social network" to "https://www.facebook.com/someone", "social network" to "https://x.com/someone", "youtube" to "https://www.youtube.com/@someone", "social network" to "https://www.instagram.com/someone/",
            "social network" to "https://www.instagram.com/someone_fans/", "video channel" to "https://vimeo.com/someone", "social network" to "https://www.snapchat.com/@someone",
        )
        assertEquals(listOf(INSTAGRAM, YOUTUBE, X, FACEBOOK, TIKTOK, SOUNDCLOUD, THREADS, BLUESKY, TWITCH, MASTODON), links.keys.toList())
        assertEquals("https://www.instagram.com/someone/", links[INSTAGRAM])
        // Not every /@name is Mastodon's: Snapchat has them too.
        assertNull(choose("Someone", "social network" to "https://www.snapchat.com/@someone")[MASTODON])
        assertEquals("https://mas.to/@someone", choose("Someone", "social network" to "https://mas.to/@someone")[MASTODON])
    }

    @Test
    fun `twitter's old address is X, and a name with nothing to compare keeps MusicBrainz's order`() {
        assertEquals("https://twitter.com/chkchkchk", choose("!!!", "social network" to "https://twitter.com/chkchkchk", "social network" to "https://twitter.com/other")[X])
        assertEquals("https://twitter.com/daokoofficial", choose("米津玄師", "social network" to "https://twitter.com/daokoofficial", "social network" to "https://twitter.com/hachi_08")[X])
    }

    @Test
    fun `an address is shown without what says nothing`() {
        fun shown(place: LinkPlace, address: String) = ArtistLink(place, address).shown
        assertEquals("subfocus.com", shown(WEBSITE, "http://www.subfocus.com/"))
        assertEquals("amandapalmer.bandcamp.com", shown(BANDCAMP, "https://amandapalmer.bandcamp.com/"))
        assertEquals("patreon.com/amandapalmer", shown(PATREON, "https://www.patreon.com/amandapalmer"))
        assertEquals("store.taylorswift.com", shown(SHOP, "https://store.taylorswift.com/collections/music-products"))
        assertEquals("a shop that is a page of the website says so", "someone.com/shop", shown(SHOP, "https://www.someone.com/shop/"))
        assertEquals("paypal.com", shown(PAYPAL, "https://www.paypal.com/cgi-bin/webscr?cmd=_s-xclick&hosted_button_id=X"))
        assertEquals("cafe.daum.net/BANGTAN", shown(WEBSITE, "http://cafe.daum.net/BANGTAN"))
        assertEquals("example.jp/米津", shown(WEBSITE, "https://example.jp/%E7%B1%B3%E6%B4%A5"))
        // A mark that turns the writing round is shown for what it is.
        assertEquals("ko-fi.com/%E2%80%AEenoemos", shown(KO_FI, "https://ko-fi.com/%E2%80%AEenoemos"))
    }

    @Test
    fun `a name is the same whatever its capitals, accents and order, and another name is not`() {
        assertTrue(LinkRules.sameName("Sub Focus", "Sub Focus", "Sub Focus"))
        assertTrue(LinkRules.sameName("BEYONCÉ", "Beyoncé", "Beyoncé"))
        assertTrue("sorted by the family name there", LinkRules.sameName("Kenshi Yonezu", "米津玄師", "Yonezu, Kenshi"))
        assertTrue(LinkRules.sameName("米津玄師", "米津玄師", "Yonezu, Kenshi"))
        assertTrue(LinkRules.sameName("!!!", "!!!", "!!!"))
        assertFalse(LinkRules.sameName("!!!", "???", "???"))
        assertFalse(LinkRules.sameName("YOASOBI", "Ayase", "Ayase"))
        assertFalse(LinkRules.sameName("Agust D", "BTS", "BTS"))
        assertFalse(LinkRules.sameName("", "Someone", "Someone"))
        assertFalse(LinkRules.sameName("Someone", "", ""))
    }
}

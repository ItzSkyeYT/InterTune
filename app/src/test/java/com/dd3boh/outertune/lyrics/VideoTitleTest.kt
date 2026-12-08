/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the lyrics lookup searches for when the song is a music video uploaded to YouTube. The titles
 * are rows of experiments/features/library-import/big/big-import-498.csv, public songs, as YouTube
 * Music names them.
 */
class VideoTitleTest {

    private fun search(title: String, vararg artists: String) =
        LyricsQuery(id = "x", title = title, artists = artists.toList(), duration = 200).searchTitle

    @Test
    fun `the song is taken out of a music video's title`() {
        // LRCLIB has each of these five timed; none was found with the title as it was.
        assertEquals("Ashke", search("Ashke (Music Video) Karan Aujla  | Mxrci  | Aujla Szn 1", "Karan Aujla"))
        assertEquals("Hootie Frutti", search("KATSEYE (캣츠아이) 'Hootie Frutti' Official MV", "KATSEYE"))
        assertEquals("Animal", search("KATSEYE (캣츠아이) \"Animal\" Official MV", "KATSEYE"))
        assertEquals(
            "MALLEPOOLA PALLAKI",
            search("MALLEPOOLA PALLAKI (Song) | Ravi Teja | GV Prakash | Dappu Srinu | Shiva Nirvana | Irumudi", "G.V. Prakash Kumar"),
        )
        assertEquals("GHOSTFACE KILLAH", search("GHOSTFACE KILLAH  (Official Video) | Sidhu Moose Wala | Mxrci | Navkaran Brar", "Sidhu Moose Wala"))
    }

    @Test
    fun `the words a video puts around its song come off`() {
        val yaalalo = arrayOf("Hesham Abdul Wahab", "Balaji Venugopal", "G. V. Prakash Kumar")
        assertEquals("Yaalalo Yaalalo", search("Full Video: Yaalalo Yaalalo | Irumudi | Ravi Teja | GV Prakash | Hesham | Shiva Nirvana", *yaalalo))
        assertEquals("YAALALO YAALALO", search("YAALALO YAALALO Video | Irumudi | Ravi Teja | GV Prakash | Hesham | Shiva Nirvana", *yaalalo))
        assertEquals("YAALALO YAALALO", search("YAALALO YAALALO Lyrical | Irumudi | Ravi Teja | GV Prakash | Hesham | Shiva Nirvana", *yaalalo))
        assertEquals(
            "MALLEPOOLA PALLAKI",
            search("MALLEPOOLA PALLAKI 8K VIDEO | RAVI TEJA | GV PRAKASH | DAPPU SRINU | IRUMUDI | AYYAPPA SONG", "G.V. Prakash Kumar"),
        )
        assertEquals(
            "Neno Butterfly",
            search("Neno Butterfly Full Video Song 4K | Vishwanath and Sons | Suriya, Mamitha Baiju | G.V. Prakash Kumar (feat. Suriya & Mamitha Baiju)", "Sublahshini"),
        )
        assertEquals(
            "Vaaroon Forever",
            search("Vaaroon Forever (Official Video) | Mirzapur The Movie | Shreya Ghoshal | Romy | Anand B | Ginny D", "Anand Bhaskar", "Ginny Diwan"),
        )
        assertEquals("Parvati", search("Parvati (Lyrical) | Jab Zid Pe Aa Gayi Parvati | Hanuman Ansh | Sadhu Tiwari | Shiv Parvati Song", "Times Music"))
        assertEquals("Ooroda Oththa Don", search("Ooroda Oththa Don - Lyric | Baththa | Vijay Sethupathi | @SaiAbhyankkar| Balaji Tharaneetharan", "Thamizh Aadhavan"))
        assertEquals(
            "लहंगा लहके लहके",
            search("Video | लहंगा लहके लहके | #Pawan Singh | Lehanga Lahke Lahke | #Shilpi Raj | New Bhojpuri Song 2026", "Neelkamal Singh", "Shilpi Raj"),
        )
        // A part that is only the artist is passed over too.
        assertEquals("Ashke", search("Karan Aujla | Ashke | Official Video", "Karan Aujla"))
    }

    @Test
    fun `what music videos add in brackets comes off as other version tags do`() {
        assertEquals("Song", LyricsMatch.cleanTitle("Song (MV)"))
        assertEquals("Song", LyricsMatch.cleanTitle("[M/V] Song"))
        assertEquals("Song", LyricsMatch.cleanTitle("Song (Official MV)"))
        assertEquals("Song", LyricsMatch.cleanTitle("Song (Lyrical)"))
        assertEquals("Song", LyricsMatch.cleanTitle("Song (Lyrical Video)"))
        assertEquals("Song", LyricsMatch.cleanTitle("Song (Full Video Song)"))
        assertEquals("Song", LyricsMatch.cleanTitle("Song (Video Song)"))
        assertEquals("Song", LyricsMatch.cleanTitle("Song [4K Video]"))
        assertEquals("Базовый минимум", LyricsMatch.cleanTitle("Базовый минимум (Премьера клипа)"))
        // Words that are part of a name stay.
        assertEquals("Song (Love Song)", LyricsMatch.cleanTitle("Song (Love Song)"))
        assertEquals("Swan Song", LyricsMatch.cleanTitle("Swan Song"))
    }

    @Test
    fun `a title that is not a video's is left as it was`() {
        // Songs with an album, among them every quote, slash, colon and bracket of the 498 rows.
        val fine = listOf(
            "Happy (From \"Despicable Me 2\")" to "Pharrell Williams",
            "\"Heroes\"" to "David Bowie",
            "Sweet Child O' Mine" to "Guns N' Roses",
            "Don't Stop Believin' (2022 Remaster)" to "Journey",
            "My Heart Will Go On (Love Theme from \"Titanic\")" to "Céline Dion",
            "Marea (we’ve lost dancing)" to "Fred again..",
            "Shakira: Bzrp Music Sessions, Vol. 53" to "Bizarrap",
            "神메뉴 God’s Menu" to "Stray Kids",
            "Take Me To Church (Live From Dermot O’Leary’s Saturday Sessions / 2016)" to "Hozier",
            "Blinding Lights x As It Was (but you're in a bathroom at a party)" to "Luke Muzzic",
            "Let It Go (From \"Frozen\"/Soundtrack Version)" to "Idina Menzel",
            "MALAMENTE (Cap.1: Augurio)" to "ROSALÍA",
            "Aura 10/10 (From \"Gaana Gang\")" to "Hiphop Tamizha",
            "Video Killed The Radio Star" to "The Buggles",
            "Home Video" to "Lewis Capaldi",
        )
        for ((title, artist) in fine) assertEquals(title, VideoTitle.song(title, listOf(artist)))
    }
}

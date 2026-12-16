/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.together.JoinOffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What is handed to InterTune for Discord (AddonWire), against hand-over.jsonl, the sample its own tests read: the same
 * file is in both repositories, so a change of the format on one side fails here or there until it is in both.
 */
class AddonWireTest {

    private val sample: List<String> = javaClass.getResource("/discord/hand-over.jsonl")!!.readText().trimEnd().lines()
    private val labels = PresenceLabels(listenTogether = "Listen together", listenTogetherWith = "Listen together · %d in the room", openInApp = "Open in InterTune")
    private val join = JoinOffer("https://intertune.app/together/#K7QXM2PA9DTE", people = 0)
    private val readAt = 1_700_000_000_000L

    private val youTube = PresenceSong(
        id = "dQw4w9WgXcQ",
        title = "Never Gonna Give You Up",
        artists = listOf("Rick Astley", " ", "Friends"),
        album = "Whenever You Need Somebody",
        cover = "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj",
        page = "https://intertune.app/s/v/dQw4w9WgXcQ#t=Never%20Gonna%20Give%20You%20Up",
        local = false,
        knownLengthMs = 213_000,
    )

    private fun playing(song: PresenceSong, positionMs: Long = 30_000, durationMs: Long = 213_000) =
        PlayerSnapshot(song, meansToPlay = true, state = PlayState.READY, positionMs = positionMs, durationMs = durationMs, speed = 1f, readAt = readAt, pausedAt = null)

    private fun handed(s: PlayerSnapshot, join: JoinOffer? = null, labels: PresenceLabels = this.labels): String =
        AddonWire.encode((PresencePlan.planForAddon(s, wanted = true, now = 0, labels = labels, join = join) as Plan.Show).activity)

    @Test
    fun `a YouTube song with both buttons, as the sample has it`() {
        assertEquals(sample[0], handed(playing(youTube), join))
    }

    @Test
    fun `a file of the person's own, with no length known, gives its words and no address at all`() {
        val own = PresenceSong(id = "LA0123", title = "Demo take 3", artists = listOf("Me"), album = "Tapes", cover = null, page = null, local = true, knownLengthMs = 0)
        assertEquals(sample[1], handed(playing(own, durationMs = -1)))
        assertFalse("http" in sample[1])
    }

    @Test
    fun `quotes, a backslash, an emoji and other scripts go as they are`() {
        val song = youTube.copy(
            id = "abcdefghijk", title = "Café \"del\" Mar \\ 😀", artists = listOf("椎名林檎", "אביב גפן"), album = null,
            cover = "https://lh3.googleusercontent.com/def=w544-h544-l90-rj", page = "https://intertune.app/s/v/abcdefghijk",
        )
        val french = PresenceLabels(listenTogether = "Écouter ensemble", listenTogetherWith = "Écouter ensemble · %d personnes", openInApp = "Ouvrir dans InterTune")
        assertEquals(sample[2], handed(playing(song, positionMs = 0), labels = french))
    }

    @Test
    fun `a paused song goes without its time bar, with the word for the pause sign and never a picture's name, as the sample has it`() {
        val paused = playing(youTube).copy(meansToPlay = false, pausedAt = 0)
        val activity = (PresencePlan.planForAddon(paused, wanted = true, now = PresencePlan.PAUSE_GRACE_MS, labels = labels, join = join) as Plan.Show).activity
        assertEquals(sample[3], AddonWire.encode(activity))
        // Playing, InterTune's logo is in the corner of the cover on the sign-in's line; the add-on puts its own there.
        assertEquals(
            setOf("v", "title", "artists", "album", "cover", "start", "end", "buttons"),
            Json.parseToJsonElement(handed(playing(youTube), join)).jsonObject.keys,
        )
    }

    @Test
    fun `the cover goes by its own address while Discord's library takes it, and is left out past that`() {
        val longest = "https://lh3.googleusercontent.com/".padEnd(AddonWire.COVER_MAX, 'x')
        assertTrue("\"cover\":\"$longest\"" in handed(playing(youTube.copy(cover = longest))))
        assertFalse("cover" in handed(playing(youTube.copy(cover = longest + "x"))))
        // InterTune's logo is its application's: the add-on has its own, and is never told a name of it.
        assertFalse(DiscordApp.LOGO_ASSET in handed(playing(youTube.copy(cover = null, page = null))))
    }

    @Test
    fun `no application of InterTune's is named, and the pictures and buttons go without one`() {
        val activity = (PresencePlan.planForAddon(playing(youTube), wanted = true, now = 0, labels = labels, join = join) as Plan.Show).activity
        assertEquals(null, activity.applicationId)
        assertEquals(youTube.cover, activity.largeImage)
        assertEquals(listOf("Listen together", "Open in InterTune"), activity.buttons.map { it.label })
        assertFalse("application" in AddonWire.encode(activity))
    }

    @Test
    fun `what a log line shows of it never holds what is after a link's #`() {
        val activity = (PresencePlan.planForAddon(playing(youTube), wanted = true, now = 0, labels = labels, join = join) as Plan.Show).activity
        val logged = AddonWire.encode(GatewayFrames.loggable(activity))
        assertFalse(logged, "K7QX" in logged)
        assertTrue(logged, "https://intertune.app/together/#…" in logged)
    }
}

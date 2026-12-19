/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.together.JoinOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the profile shows for what the player does (PresencePlan), and the pace of updates (PresencePacer).
 */
class PresencePlanTest {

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
    private val ownFile = PresenceSong(
        id = "LA0123",
        title = "Demo take 3",
        artists = listOf("Me"),
        album = "Tapes",
        cover = null,
        page = null,
        local = true,
        knownLengthMs = 61_000,
    )
    private val on = PresenceSettings(on = true, signedIn = true, historyPaused = false)
    private val readAt = 1_700_000_000_000L
    private val app = "1234567890"
    private val labels = PresenceLabels(listenTogether = "Listen together", listenTogetherWith = "Listen together · %d in the room", openInApp = "Open in InterTune")
    private val french = PresenceLabels(listenTogether = "Écouter ensemble", listenTogetherWith = "Écouter ensemble · %d personnes", openInApp = "Ouvrir dans InterTune", paused = "En pause")

    /** Where others ask, as DoorLink.of makes it: the door after the #. Nobody is in a room. */
    private val link = "https://intertune.app/listen/#${"ab12".repeat(16)}~Skye"
    private val door = JoinOffer(link, people = 0)

    private fun playing(
        song: PresenceSong? = youTube,
        positionMs: Long = 30_000,
        durationMs: Long = 213_000,
        speed: Float = 1f,
        state: PlayState = PlayState.READY,
        meansToPlay: Boolean = true,
        pausedAt: Long? = null,
    ) = PlayerSnapshot(song, meansToPlay, state, positionMs, durationMs, speed, readAt, pausedAt)

    private fun shown(plan: Plan): PresenceActivity = (plan as? Plan.Show)?.activity ?: error("not shown: $plan")

    @Test
    fun `playing shows the song, and buffering keeps it`() {
        val activity = shown(PresencePlan.plan(playing(), on, now = 0, labels = labels, applicationId = app))
        assertEquals("Never Gonna Give You Up", activity.details)
        assertEquals("the artists, empty names left out", "Rick Astley, Friends", activity.state)
        assertEquals("Whenever You Need Somebody", activity.largeText)
        assertEquals(app, activity.applicationId)
        assertTrue(PresencePlan.plan(playing(state = PlayState.BUFFERING), on, 0, labels) is Plan.Show)
        // Meant to play and buffering from the start (a song on its way): shown too.
        assertTrue(PresencePlan.plan(playing(positionMs = 0, state = PlayState.BUFFERING), on, 0, labels) is Plan.Show)
    }

    @Test
    fun `a pause holds what shows for 5 s, then shows the song as paused, with the pause sign in the corner and no time bar`() {
        val paused = playing(meansToPlay = false, pausedAt = 10_000)
        assertEquals(Plan.Hold(15_000), PresencePlan.plan(paused, on, now = 10_000, labels = labels, applicationId = app))
        assertEquals(Plan.Hold(15_000), PresencePlan.plan(paused, on, now = 14_999, labels = labels, applicationId = app))

        val cover = "mp:external/abc/https/lh3.googleusercontent.com/abc"
        val a = shown(PresencePlan.plan(paused, on, now = 15_000, labels = labels, cover = cover, applicationId = app))
        assertEquals("Never Gonna Give You Up", a.details)
        assertEquals("Rick Astley, Friends", a.state)
        assertEquals(cover, a.largeImage)
        assertEquals(DiscordApp.PAUSED_ASSET, a.smallImage)
        assertEquals("Paused", a.smallText)
        assertNull("no time bar while paused", a.start)
        assertNull(a.end)
        // It stays so for as long as the app is open: an hour later, the same.
        assertEquals(a, shown(PresencePlan.plan(paused, on, now = 3_615_000, labels = labels, cover = cover, applicationId = app)))
        assertEquals("En pause", shown(PresencePlan.plan(paused, on, now = 15_000, labels = french, cover = cover, applicationId = app)).smallText)

        // The cover not there yet, or a file of the person's own: the sign over the logo.
        val logo = shown(PresencePlan.plan(paused, on, now = 15_000, labels = labels, applicationId = app))
        assertEquals(listOf(DiscordApp.LOGO_ASSET, DiscordApp.PAUSED_ASSET), listOf(logo.largeImage, logo.smallImage))
        val own = shown(PresencePlan.plan(playing(song = ownFile, meansToPlay = false, pausedAt = 10_000), on, now = 15_000, labels = labels, applicationId = app))
        assertEquals(listOf(DiscordApp.LOGO_ASSET, DiscordApp.PAUSED_ASSET), listOf(own.largeImage, own.smallImage))

        // Without InterTune's application there are no pictures: the word goes before the artists.
        val words = shown(PresencePlan.plan(paused, on, now = 15_000, labels = labels, applicationId = ""))
        assertEquals("Paused · Rick Astley, Friends", words.state)
        assertNull(words.smallImage)
        assertNull(words.start)

        // Playing again: the time bar again, and InterTune's logo back in the corner.
        val again = shown(PresencePlan.plan(playing(), on, now = 20_000, labels = labels, cover = cover, applicationId = app))
        assertEquals(DiscordApp.LOGO_ASSET, again.smallImage)
        assertEquals(readAt - 30_000, again.start)

        assertEquals("paused before anything went since the app opened: nothing", Plan.Clear, PresencePlan.plan(playing(meansToPlay = false), on, 0, labels))
    }

    @Test
    fun `with Hide it while paused, a pause holds what shows for 5 s, then shows nothing either way, until the music goes again`() {
        val hide = on.copy(hidePaused = true)
        val cover = "mp:external/abc/https/lh3.googleusercontent.com/abc"
        val paused = playing(meansToPlay = false, pausedAt = 10_000)

        // The sign-in's line: a passing pause does not flicker, then nothing, for as long as the pause lasts.
        assertEquals(Plan.Hold(15_000), PresencePlan.plan(paused, hide, now = 10_000, labels = labels, cover = cover, applicationId = app))
        assertEquals(Plan.Hold(15_000), PresencePlan.plan(paused, hide, now = 14_999, labels = labels, cover = cover, applicationId = app))
        assertEquals(Plan.Clear, PresencePlan.plan(paused, hide, now = 15_000, labels = labels, cover = cover, applicationId = app))
        assertEquals(Plan.Clear, PresencePlan.plan(paused, hide, now = 3_615_000, labels = labels, cover = cover, applicationId = app))
        val held = playing(pausedAt = 10_000).copy(held = true)
        assertEquals("held back by a call, the same", Plan.Clear, PresencePlan.plan(held, hide, now = 15_000, labels = labels))
        // Playing again: the song and its time bar.
        assertEquals(readAt - 30_000, shown(PresencePlan.plan(playing(), hide, now = 20_000, labels = labels, cover = cover, applicationId = app)).start)

        // The add-on: the same.
        fun addon(s: PlayerSnapshot, now: Long, hidePaused: Boolean = true) =
            PresencePlan.planForAddon(s, wanted = true, now = now, labels = labels, hidePaused = hidePaused)
        assertEquals(Plan.Hold(15_000), addon(paused, now = 14_999))
        assertEquals(Plan.Clear, addon(paused, now = 15_000))
        assertEquals(Plan.Clear, addon(paused, now = 3_615_000))
        assertEquals(readAt - 30_000, shown(addon(playing(), now = 20_000)).start)

        // Off, as it is until turned on: the song as paused after the grace, both ways, as before.
        assertFalse(on.hidePaused)
        assertEquals(DiscordApp.PAUSED_ASSET, shown(PresencePlan.plan(paused, on, now = 15_000, labels = labels, cover = cover, applicationId = app)).smallImage)
        assertEquals(DiscordApp.PAUSED_ASSET, shown(PresencePlan.planForAddon(paused, wanted = true, now = 15_000, labels = labels)).smallImage)
        assertNull(shown(addon(paused, now = 15_000, hidePaused = false)).start)
        // Not the way, or listen history paused: the line closes, the switch on or not.
        assertEquals(Plan.Close, PresencePlan.plan(paused, hide.copy(historyPaused = true), now = 15_000, labels = labels))
        assertEquals(Plan.Close, PresencePlan.planForAddon(paused, wanted = false, now = 15_000, labels = labels, hidePaused = true))
    }

    @Test
    fun `a call holding the music back is a pause, though the player still means to play`() {
        val held = playing(pausedAt = 10_000).copy(held = true)
        assertTrue(held.meansToPlay)
        assertFalse(held.going)
        assertEquals(Plan.Hold(15_000), PresencePlan.plan(held, on, now = 10_000, labels = labels))
        assertNull("shown as paused through the call: no time bar", shown(PresencePlan.plan(held, on, now = 15_000, labels = labels)).start)
        // The call over: the song again.
        assertTrue(playing().going)
        assertTrue(PresencePlan.plan(playing(), on, now = 60_000, labels = labels) is Plan.Show)
    }

    @Test
    fun `a podcast episode shows nothing, as it goes to nobody`() {
        val episode = youTube.copy(title = "Episode 12: the interview", episode = true)
        assertEquals(Plan.Clear, PresencePlan.plan(playing(song = episode), on, 0, labels, applicationId = app))
        assertEquals(Plan.Clear, PresencePlan.plan(playing(song = episode, state = PlayState.BUFFERING), on, 0, labels))
        // The switch off is still a close, an episode or not.
        assertEquals(Plan.Close, PresencePlan.plan(playing(song = episode), on.copy(on = false), 0, labels))
    }

    @Test
    fun `ended, stopped or no song clears at once`() {
        assertEquals(Plan.Clear, PresencePlan.plan(playing(state = PlayState.ENDED), on, 0, labels))
        assertEquals(Plan.Clear, PresencePlan.plan(playing(state = PlayState.IDLE), on, 0, labels))
        assertEquals(Plan.Clear, PresencePlan.plan(playing(song = null), on, 0, labels))
        assertEquals(Plan.Clear, PresencePlan.plan(null, on, 0, labels))
    }

    @Test
    fun `the switch off, no sign-in, or listen history paused shows nothing, and the line closes`() {
        for (settings in listOf(on.copy(on = false), on.copy(signedIn = false), on.copy(historyPaused = true))) {
            assertEquals("$settings", Plan.Close, PresencePlan.plan(playing(), settings, 0, labels))
            assertEquals("$settings", Plan.Close, PresencePlan.plan(null, settings, 0, labels))
        }
    }

    @Test
    fun `through the add-on the same rules hold, and the pictures and buttons go without InterTune's application`() {
        fun plan(s: PlayerSnapshot?, wanted: Boolean = true, now: Long = 0, join: JoinOffer? = null) =
            PresencePlan.planForAddon(s, wanted, now, labels, join)

        val activity = shown(plan(playing(), join = door))
        assertEquals("the cover's own address", youTube.cover, activity.largeImage)
        assertEquals("Whenever You Need Somebody", activity.largeText)
        assertEquals(listOf(PresenceButton("Listen together", link), PresenceButton("Open in InterTune", youTube.page!!)), activity.buttons)
        assertNull("the add-on names its own application", activity.applicationId)
        // The words and the times are those of the sign-in's line.
        val line = shown(PresencePlan.plan(playing(), on, 0, labels, applicationId = app))
        assertEquals(listOf(line.details, line.state, line.start, line.end), listOf(activity.details, activity.state, activity.start, activity.end))

        val paused = playing(meansToPlay = false, pausedAt = 10_000)
        assertEquals(Plan.Hold(15_000), plan(paused, now = 10_000))
        val pausedThere = shown(plan(paused, now = 15_000))
        assertEquals(listOf(youTube.cover, DiscordApp.PAUSED_ASSET), listOf(pausedThere.largeImage, pausedThere.smallImage))
        assertNull(pausedThere.start)
        assertEquals(Plan.Clear, plan(playing(state = PlayState.ENDED)))
        assertEquals(Plan.Clear, plan(playing(song = youTube.copy(episode = true))))
        assertEquals(Plan.Clear, plan(null))
        assertEquals(Plan.Close, plan(playing(), wanted = false))

        // A file of the person's own: the logo, and nothing of its own but its words.
        val own = shown(plan(playing(song = ownFile), join = door))
        assertEquals(DiscordApp.LOGO_ASSET, own.largeImage)
        assertEquals(listOf(PresenceButton("Listen together", link)), own.buttons)
    }

    @Test
    fun `the time bar follows the position and the speed, and has no end without a length`() {
        val normal = shown(PresencePlan.plan(playing(), on, 0, labels))
        assertEquals(readAt - 30_000, normal.start)
        assertEquals(readAt + 183_000, normal.end)

        val faster = shown(PresencePlan.plan(playing(speed = 1.25f), on, 0, labels))
        assertEquals(readAt - 24_000, faster.start)
        assertEquals(readAt + 146_400, faster.end)

        val seeked = shown(PresencePlan.plan(playing(positionMs = 200_000), on, 0, labels))
        assertEquals(readAt - 200_000, seeked.start)
        assertEquals(readAt + 13_000, seeked.end)

        // The player does not know the length yet: the library's.
        val fromLibrary = shown(PresencePlan.plan(playing(durationMs = 0), on, 0, labels))
        assertEquals(readAt + 183_000, fromLibrary.end)

        val noLength = shown(PresencePlan.plan(playing(song = ownFile.copy(knownLengthMs = 0), durationMs = -1), on, 0, labels))
        assertEquals(readAt - 30_000, noLength.start)
        assertNull(noLength.end)

        val nonsenseSpeed = shown(PresencePlan.plan(playing(speed = Float.NaN), on, 0, labels))
        assertEquals(normal.start, nonsenseSpeed.start)
    }

    @Test
    fun `a file of the person's own shows the logo, no song button and no address of its own`() {
        val own = shown(PresencePlan.plan(playing(song = ownFile), on, 0, labels, cover = "mp:external/somebody-elses", applicationId = app))
        assertEquals(DiscordApp.LOGO_ASSET, own.largeImage)
        assertEquals("Tapes", own.largeText)
        assertTrue(own.buttons.isEmpty())
        val sent = GatewayFrames.presence(own, "online")
        assertFalse("an address of the person's own went out: $sent", "http" in sent || "mp:" in sent)

        // With a door to ask at, that button alone: the file has no YouTube id, so no page.
        val inRoom = shown(PresencePlan.plan(playing(song = ownFile), on, 0, labels, join = door, applicationId = app))
        assertEquals(listOf(PresenceButton("Listen together", link)), inRoom.buttons)
        assertFalse("intertune.app/s/" in GatewayFrames.presence(inRoom, "online"))
    }

    @Test
    fun `a YouTube song shows its cover once Discord has it, the logo until then, and Open in InterTune`() {
        val withCover = shown(PresencePlan.plan(playing(), on, 0, labels, cover = "mp:external/abc/https/lh3.googleusercontent.com/abc", applicationId = app))
        assertEquals("mp:external/abc/https/lh3.googleusercontent.com/abc", withCover.largeImage)
        assertEquals(listOf(PresenceButton("Open in InterTune", youTube.page!!)), withCover.buttons)
        // The logo in the cover's corner, as Spotify's (16 Dec 2026), named when pointed at.
        assertEquals(DiscordApp.LOGO_ASSET to "InterTune", withCover.smallImage to withCover.smallText)

        val waiting = shown(PresencePlan.plan(playing(), on, 0, french, cover = null, applicationId = app))
        assertEquals(DiscordApp.LOGO_ASSET, waiting.largeImage)
        assertEquals("no logo over the logo", null to null, waiting.smallImage to waiting.smallText)
        assertEquals(listOf(PresenceButton("Ouvrir dans InterTune", youTube.page!!)), waiting.buttons)

        // A key too long for Discord: the logo.
        val tooLong = shown(PresencePlan.plan(playing(), on, 0, labels, cover = "mp:" + "x".repeat(400), applicationId = app))
        assertEquals(DiscordApp.LOGO_ASSET, tooLong.largeImage)
    }

    @Test
    fun `without InterTune's application, words and the time bar alone`() {
        val bare = shown(PresencePlan.plan(playing(), on, 0, labels, join = door, cover = "mp:external/abc", applicationId = ""))
        assertNull(bare.largeImage)
        assertNull(bare.largeText)
        assertTrue("no button without the application, the door's neither", bare.buttons.isEmpty())
        assertNull(bare.applicationId)
        assertEquals("Never Gonna Give You Up", bare.details)
        assertEquals(readAt - 30_000, bare.start)
    }

    @Test
    fun `a text is cut at 128 units, never between the halves of one character, and a URL too long is dropped`() {
        val long = "a".repeat(126) + "😀" + "b".repeat(10)
        val cut = PresencePlan.text(long)!!
        assertTrue(cut.length <= PresencePlan.TEXT_MAX)
        assertTrue(cut.endsWith("…"))
        assertFalse("a lone half of a character", cut.any { Character.isHighSurrogate(it) } && !cut.contains("😀"))
        assertEquals("a".repeat(126) + "…", cut)
        // A pair that fits is kept whole.
        val fits = PresencePlan.text("a".repeat(125) + "😀" + "b".repeat(10))!!
        assertEquals("a".repeat(125) + "😀" + "…", fits)
        assertEquals("x".repeat(128), PresencePlan.text("x".repeat(128)))
        // Two units at least; nothing for nothing.
        assertEquals("X\u200B", PresencePlan.text("X"))
        assertNull(PresencePlan.text("   "))
        assertNull(PresencePlan.text(null))

        // A page too long for Discord (a long title in letters of several bytes each) keeps its id and loses its names.
        val longPage = youTube.copy(page = "https://intertune.app/s/v/dQw4w9WgXcQ#t=" + "%E3%81%82".repeat(70))
        assertEquals(
            listOf(PresenceButton("Open in InterTune", "https://intertune.app/s/v/dQw4w9WgXcQ")),
            shown(PresencePlan.plan(playing(song = longPage), on, 0, labels, applicationId = app)).buttons,
        )
        assertNull("too long even without its names", PresencePlan.songPage("https://intertune.app/s/v/" + "x".repeat(600)))
        assertNull("not over https", PresencePlan.songPage("http://intertune.app/s/v/dQw4w9WgXcQ"))
        // A door's link is never cut: its key is after the #. Too long, or not https, it is dropped.
        val tooLong = door.copy(link = "https://intertune.app/listen/" + "x".repeat(600) + "#ab12")
        assertEquals(listOf("Open in InterTune"), shown(PresencePlan.plan(playing(), on, 0, labels, join = tooLong, applicationId = app)).buttons.map { it.label })
        assertEquals(listOf("Open in InterTune"), shown(PresencePlan.plan(playing(), on, 0, labels, join = door.copy(link = "intertune://listen/ab12"), applicationId = app)).buttons.map { it.label })
        // A label over 32 units drops its button, the other stays.
        val longLabel = shown(PresencePlan.plan(playing(), on, 0, labels.copy(openInApp = "L".repeat(33)), join = door, applicationId = app))
        assertEquals(listOf(PresenceButton("Listen together", link)), longLabel.buttons)
        assertEquals("L".repeat(32), shown(PresencePlan.plan(playing(), on, 0, labels.copy(openInApp = " " + "L".repeat(32) + " "), applicationId = app)).buttons.single().label)
    }

    @Test
    fun `Listen together says how many are in the room from two on, in the words Discord has room for`() {
        fun words(people: Int, labels: PresenceLabels = this.labels) =
            shown(PresencePlan.plan(playing(), on, 0, labels, join = JoinOffer(link, people), applicationId = app)).buttons.first()
        assertEquals("no room", PresenceButton("Listen together", link), words(0))
        assertEquals("the host alone", PresenceButton("Listen together", link), words(1))
        assertEquals(PresenceButton("Listen together · 3 in the room", link), words(3))
        assertEquals("Listen together · 12 in the room", words(12).label)
        assertEquals("Écouter ensemble · 3 personnes", words(3, french).label)
        // Longer than a button's words may be: the button stays, without the number.
        assertEquals("Listen together", words(123).label)
        assertEquals("Écouter ensemble", words(3, french.copy(listenTogetherWith = "Écouter ensemble · %d personnes dans le salon")).label)
    }

    @Test
    fun `Listen together is the first of two buttons, and goes with the offer`() {
        val both = shown(PresencePlan.plan(playing(), on, 0, labels, join = door, applicationId = app))
        assertEquals(listOf(PresenceButton("Listen together", link), PresenceButton("Open in InterTune", youTube.page!!)), both.buttons)
        assertTrue(both.buttons.size <= PresencePlan.MAX_BUTTONS)
        // Nothing to offer any more (the room locks, requests are switched off): the button goes, and it is sent again.
        val after = shown(PresencePlan.plan(playing(), on, 0, labels, join = null, applicationId = app))
        assertEquals(listOf(PresenceButton("Open in InterTune", youTube.page!!)), after.buttons)
        assertFalse(after.same(both))
        // What a log line could show of a button never holds its address.
        assertFalse("K7QX" in both.buttons.toString())
    }

    @Test
    fun `two time bars a second apart are the same activity, three seconds apart they are not`() {
        val a = shown(PresencePlan.plan(playing(), on, 0, labels))
        assertTrue(a.same(a.copy(start = a.start!! + 1_500, end = a.end!! + 1_500)))
        assertFalse(a.same(a.copy(start = a.start!! + 3_000, end = a.end!! + 3_000)))
        assertFalse(a.same(a.copy(details = "Another")))
        assertFalse(a.same(null))
    }

    /** Updates as DiscordPresence sends them: the latest waits, and goes when the pacer gives it a slot. */
    private class Sender {
        val pacer = PresencePacer()
        val sent = mutableListOf<Pair<Long, Int>>()
        var waiting: Int? = null

        fun tick(now: Long) {
            val w = waiting ?: return
            if (pacer.nextSlot(now) > now) return
            pacer.sent(now)
            sent += now to w
            waiting = null
        }
    }

    @Test
    fun `ten skips in three seconds send the first song and the last`() {
        val sender = Sender()
        for (t in 0L..20_000L step 100) {
            if (t % 300 == 0L && t <= 2_700) sender.waiting = (t / 300).toInt()
            sender.tick(t)
        }
        assertEquals(listOf(0, 9), sender.sent.map { it.second })
        assertEquals(listOf(0L, PresencePacer.GAP_MS), sender.sent.map { it.first })
    }

    @Test
    fun `never more than 5 updates in 20 seconds`() {
        val sender = Sender()
        for (t in 0L..180_000L step 100) {
            sender.waiting = t.toInt()
            sender.tick(t)
        }
        val times = sender.sent.map { it.first }
        assertTrue(times.size > 20)
        for (start in times) {
            val inWindow = times.count { it >= start && it < start + 20_000 }
            assertTrue("$inWindow updates from $start", inWindow <= 5)
        }
        // And the clear's rule: once five are spent, the pacer says so.
        val pacer = PresencePacer()
        repeat(5) { pacer.sent(it * 4_000L) }
        assertTrue(pacer.full(16_000))
        assertTrue(pacer.nextSlot(16_000) >= 20_000)
        assertFalse(pacer.full(21_000))
    }

    @Test
    fun `on the sign-in's line the application's pictures go by Discord's numbers, and one not known yet is left out`() {
        // 17 Dec 2026, his profile: the pause sign sent by its name was an empty circle, since Discord serves an
        // application's pictures by number (404 by name, 200 by number). The add-on keeps the names: its library names them.
        val numbers = mapOf(DiscordApp.LOGO_ASSET to "1001", DiscordApp.PAUSED_ASSET to "1002")
        val cover = "mp:external/abc/https/lh3.googleusercontent.com/abc"
        val paused = playing(meansToPlay = false, pausedAt = 10_000)

        val sign = shown(PresencePlan.plan(paused, on, now = 15_000, labels = labels, cover = cover, applicationId = app, art = numbers::get))
        assertEquals(listOf(cover, "1002", "Paused"), listOf(sign.largeImage, sign.smallImage, sign.smallText))
        assertEquals("the sign says it: the artists alone", "Rick Astley, Friends", sign.state)
        val logo = shown(PresencePlan.plan(playing(), on, 0, labels, cover = cover, applicationId = app, art = numbers::get))
        assertEquals("1001" to "InterTune", logo.smallImage to logo.smallText)
        val own = shown(PresencePlan.plan(playing(song = ownFile), on, 0, labels, applicationId = app, art = numbers::get))
        assertEquals("the logo as a file's cover", "1001", own.largeImage)
        assertNull("no logo over the logo", own.smallImage)
        for (frame in listOf(sign, logo, own).map { GatewayFrames.presence(it, "online") }) {
            assertFalse("never a picture's name: $frame", "\"intertune\"" in frame || "\"paused\"" in frame)
        }

        // The numbers not known yet: no empty circle. The cover alone with the pause in words; a file's song in words alone.
        val unknown: (String) -> String? = { null }
        val words = shown(PresencePlan.plan(paused, on, now = 15_000, labels = labels, cover = cover, applicationId = app, art = unknown))
        assertEquals(listOf<String?>(cover, null, null), listOf(words.largeImage, words.smallImage, words.smallText))
        assertEquals("Paused · Rick Astley, Friends", words.state)
        val bare = shown(PresencePlan.plan(playing(song = ownFile), on, 0, labels, applicationId = app, art = unknown))
        assertNull(bare.largeImage)
        assertNull(bare.smallImage)
        assertTrue("the time bar still", bare.start != null)
    }
}

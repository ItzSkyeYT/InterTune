/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.response.PlayerResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class StreamCheckTest {
    @Test
    fun `a check tells a pass, a refusal and no answer apart`() {
        assertEquals(StreamCheck.Verdict.PASS, StreamCheck.verdict(200))
        assertEquals(StreamCheck.Verdict.PASS, StreamCheck.verdict(206))
        assertEquals(StreamCheck.Verdict.REFUSED, StreamCheck.verdict(403))
        assertEquals(StreamCheck.Verdict.REFUSED, StreamCheck.verdict(500))
        assertEquals(StreamCheck.Verdict.NO_ANSWER, StreamCheck.verdict(null))
        assertTrue(StreamCheck.accept(200))
        assertFalse(StreamCheck.accept(403))
        assertFalse("no answer is not a pass", StreamCheck.accept(null))
    }

    @Test
    fun `only VISIONOS's address is played without its check's answer, and not while it rests or the switch is off`() {
        for (label in listOf("VISIONOS", "VISIONOS_104", "VISIONOS_SAFARI")) {
            assertTrue(label, StreamCheck.playsUnchecked(label, resting = false, allowedRemotely = true))
        }
        // IOS and ANDROID stop at 512 KB; a web client's check is part of how it is asked.
        for (label in listOf("IOS", "ANDROID", "ANDROID_VR", "WEB_REMIX", "WEB_REMIX (account)")) {
            assertFalse(label, StreamCheck.playsUnchecked(label, resting = false, allowedRemotely = true))
        }
        assertFalse(StreamCheck.playsUnchecked("VISIONOS", resting = true, allowedRemotely = true))
        assertFalse(StreamCheck.playsUnchecked("VISIONOS", resting = false, allowedRemotely = false))
    }

    @Test
    fun `the refusal a client gave is the message, the status only without one`() {
        val bot = "Sign in to confirm you’re not a bot"
        assertEquals(bot, StreamCheck.refusalMessage(bot, 403))
        assertEquals("YouTube refused the stream (HTTP 403)", StreamCheck.refusalMessage(null, 403))
        assertEquals("YouTube refused the stream (HTTP 403)", StreamCheck.refusalMessage("  ", 403))
    }

    @Test
    fun `the message keeps what Throttle and the error screen look for`() {
        val message = StreamCheck.refusalMessage("Sign in to confirm you’re not a bot", 403)
        assertTrue(Throttle.looksLikeBlock(message))
    }

    @Test
    fun `a missing or broken visitorData is replaced by the one a player answer carried`() {
        // Synthetic, in the shape YouTube issues them: visitor id TESTVISITOR, region FR.
        val offered = "CgtURVNUVklTSVRPUiiA98TVBjIECgJGUg%3D%3D"
        // Issue #17: sw.js_data failed at every launch, so there was none at all.
        assertEquals(offered, StreamCheck.visitorDataToAdopt(null, offered))
        // And what a failed sign-in capture or an old bug leaves behind.
        for (broken in listOf("", "   ", "null", "undefined")) {
            assertEquals(broken, offered, StreamCheck.visitorDataToAdopt(broken, offered))
        }
    }

    @Test
    fun `a visitorData the app already has is kept`() {
        val offered = "CgtURVNUVklTSVRPUiiA98TVBjIECgJGUg%3D%3D"
        assertNull(StreamCheck.visitorDataToAdopt("CgtLRVBUVklTSVRPUiiA98TVBjIECgJGUg%3D%3D", offered))
        assertNull(StreamCheck.visitorDataToAdopt("CgswS0VQVFZJU0lUUiiA98TVBjIECgJGUg%3D%3D", offered))
    }

    @Test
    fun `nothing is adopted that does not look like a visitorData`() {
        for (offered in listOf(null, "", "undefined", "null", "hello")) {
            assertNull(offered, StreamCheck.visitorDataToAdopt(null, offered))
        }
    }

    @Test
    fun `the account's po tokens are made for its id as YouTube Music's page writes it, with the two bars`() {
        // #419 (0.13.5): the sign-in keeps the id without its "||", and the account's session
        // token was made for that, where YouTube Music's page names the session with them.
        assertEquals("ACCOUNT-DATASYNC-ID||", StreamCheck.accountSessionForTokens("ACCOUNT-DATASYNC-ID"))
        // One that has them already, as the token editor can keep it, stays as it is.
        assertEquals("ACCOUNT-DATASYNC-ID||", StreamCheck.accountSessionForTokens("ACCOUNT-DATASYNC-ID||"))
        assertEquals("CHANNEL-ID||ACCOUNT-ID", StreamCheck.accountSessionForTokens("CHANNEL-ID||ACCOUNT-ID"))
        // No id is no session: the walk then has the visitor's tokens (#332).
        for (none in listOf(null, "", "   ")) assertNull(none, StreamCheck.accountSessionForTokens(none))
    }

    @Test
    fun `a refused VISIONOS earns one try with a new visitorData`() {
        assertTrue(StreamCheck.mayRetryWithNewVisitor(visionosRefused = true, msSinceFailedSwap = null))
        // Refused for some other reason (a song that is not available, the network down): no.
        assertFalse(StreamCheck.mayRetryWithNewVisitor(visionosRefused = false, msSinceFailedSwap = null))
    }

    @Test
    fun `after a failed try, not again until the wait is over`() {
        val wait = StreamCheck.NEW_VISITOR_RETRY_MS
        assertFalse(StreamCheck.mayRetryWithNewVisitor(true, 0))
        assertFalse(StreamCheck.mayRetryWithNewVisitor(true, wait - 1))
        assertTrue(StreamCheck.mayRetryWithNewVisitor(true, wait))
        assertFalse(StreamCheck.mayRetryWithNewVisitor(false, wait * 3))
    }

    @Test
    fun `trail steps say what each client answered and what its url got`() {
        assertEquals("ANDROID_VR LOGIN_REQUIRED", StreamCheck.trailStep("ANDROID_VR", "LOGIN_REQUIRED", null, checked = false))
        assertEquals("VISIONOS OK, HEAD 200", StreamCheck.trailStep("VISIONOS", "OK", 200, checked = true))
        assertEquals("IOS OK, HEAD 403", StreamCheck.trailStep("IOS", "OK", 403, checked = true))
        assertEquals("IOS OK, HEAD failed", StreamCheck.trailStep("IOS", "OK", null, checked = true))
        assertEquals("ANDROID (account) no answer", StreamCheck.trailStep("ANDROID (account)", null, null, checked = false))
        // A web client's answer on 9 Oct 2026: playable, and its address in a cipher the app could
        // not undo. And one with no address at all, which is what a client that only streams
        // over SABR gives.
        assertEquals(
            "WEB_REMIX OK, address not deciphered",
            StreamCheck.trailStep("WEB_REMIX", "OK", null, checked = false, lacking = StreamCheck.NOT_DECIPHERED),
        )
        assertEquals("WEB OK, no address", StreamCheck.trailStep("WEB", "OK", null, checked = false, lacking = StreamCheck.NO_ADDRESS))
        // The experiment's client, whose address is tried with more than one po token.
        assertEquals(
            "WEB_REMIX OK, HEAD 200 with the video's token",
            StreamCheck.trailStep("WEB_REMIX", "OK", 200, checked = true, with = "the video's token"),
        )
    }

    @Test
    fun `a fallback client's explanation wins over the last client's dropped connection`() {
        // Five Hours (4f963e5f4): VISIONOS and IOS both answered UNPLAYABLE, then ANDROID's /player
        // call failed.
        val explained = PlayerResponse.PlayabilityStatus(status = "UNPLAYABLE", reason = "This video is not available")
        val dropped = IOException("Software caused connection abort")
        val failure = StreamCheck.resolveOnceFailure(explained, dropped)
        assertEquals(StreamCheck.ChainFailure.Explained("This video is not available"), failure)
    }

    @Test
    fun `a dropped connection with nothing explained still reaches MusicService as itself`() {
        val dropped = IOException("Software caused connection abort")
        val failure = StreamCheck.resolveOnceFailure(null, dropped)
        assertTrue(failure is StreamCheck.ChainFailure.LastFailure)
        assertSame(dropped, (failure as StreamCheck.ChainFailure.LastFailure).cause)
    }

    @Test
    fun `nothing explained and nothing failed is the generic unknown response`() {
        assertEquals(StreamCheck.ChainFailure.Unknown, StreamCheck.resolveOnceFailure(null, null))
    }

    @Test
    fun `a status without a reason is still explained by its bare status`() {
        val explained = PlayerResponse.PlayabilityStatus(status = "ERROR", reason = null)
        val failure = StreamCheck.resolveOnceFailure(explained, IOException("dropped"))
        assertEquals(StreamCheck.ChainFailure.Explained("ERROR"), failure)
    }

    // What the log may say about a stream url. Logcat is pasted whole into issues and chats.

    /** The shape of a stream url, with made-up values. The address is one set aside for examples. */
    private val streamUrl = "https://rr4---sn-25ge7nzr.googlevideo.com/videoplayback?expire=1759876543&ei=AbCdEfGhIjKlMnOp" +
        "&ip=203.0.113.57&id=o-AMadeUpStreamId&itag=251&source=youtube&requiressl=yes&mn=sn-25ge7nzr%2Csn-25glenl6" +
        "&gcr=fr&mime=audio%2Fwebm&clen=3433514&dur=212.061&lmt=1714871031251364&c=IOS&n=MadeUpNParam" +
        "&sparams=expire%2Cei%2Cip%2Cid%2Citag%2Csource&sig=AJfQdSswRQIhAMadeUpSignature" +
        "&lsparams=mn&lsig=AGluJ3MwRQIhAMadeUpLsig&pot=MadeUpPoToken"

    /** Whose address it is, what makes the url play, and anything that reads as a url at all. */
    private val neverLogged = listOf(
        "203.0.113.57", "AbCdEfGhIjKlMnOp", "o-AMadeUpStreamId", "MadeUpNParam", "AJfQdSswRQIhAMadeUpSignature",
        "AGluJ3MwRQIhAMadeUpLsig", "MadeUpPoToken", "sn-25glenl6", "http", "videoplayback", "?", "&", "=", "%",
    )

    @Test
    fun `a stream url is logged as its host, what the stream is and a count`() {
        val line = StreamCheck.urlForLog(streamUrl)
        assertEquals("rr4---sn-25ge7nzr.googlevideo.com, itag 251, mime audio/webm, expire 1759876543, parameters: 20", line)
        neverLogged.forEach { assertFalse("the line carries $it", it in line) }
    }

    @Test
    fun `the address a url was issued to is not logged, whichever family it is`() {
        // An IPv6 address the way the ip parameter writes one. 2001:db8:: is set aside for examples as well.
        val over6 = streamUrl.replace("ip=203.0.113.57", "ip=2001%3Adb8%3A85a3%3A%3A8a2e%3A370%3A7334")
        val line = StreamCheck.urlForLog(over6)
        assertEquals(StreamCheck.urlForLog(streamUrl), line)
        (neverLogged + listOf("db8", "85a3", "8a2e", "7334")).forEach { assertFalse("the line carries $it", it in line) }
    }

    @Test
    fun `a value that is not what its name says is left out`() {
        // Anything can be written after itag=, mime= and expire=. A number, a type and a number are
        // repeated, and nothing else gets into the log under their names.
        val odd = "https://rr4---sn-25ge7nzr.googlevideo.com/videoplayback" +
            "?itag=203.0.113.57&mime=text%2F203.0.113.57&expire=AJfQdSswRQIhAMadeUpSignature"
        assertEquals("rr4---sn-25ge7nzr.googlevideo.com, parameters: 3", StreamCheck.urlForLog(odd))
        // A url that says only some of the three is logged with those.
        assertEquals(
            "rr4---sn-25ge7nzr.googlevideo.com, itag 140, mime audio/mp4, parameters: 3",
            StreamCheck.urlForLog("https://rr4---sn-25ge7nzr.googlevideo.com/videoplayback?itag=140&mime=audio/mp4&sig=AJfQdSswRQIhAMadeUpSignature"),
        )
    }

    @Test
    fun `only the host is taken from the rest of a url, and nothing from what is not one`() {
        val host = "rr4---sn-25ge7nzr.googlevideo.com"
        assertEquals("$host, parameters: 0", StreamCheck.urlForLog("https://$host/videoplayback"))
        // Some stream urls write their parameters into the path. None of it is repeated.
        assertEquals(
            "$host, parameters: 0",
            StreamCheck.urlForLog("https://$host/videoplayback/expire/1759876543/ip/203.0.113.57/sig/AJfQdSswRQIhAMadeUpSignature"),
        )
        assertEquals("$host, itag 251, parameters: 1", StreamCheck.urlForLog("https://user:secret@$host:443/videoplayback?itag=251#ip=203.0.113.57&x=1"))
        // Not a url at all, or one with no name where the host goes: nothing of it is repeated.
        assertEquals("no host, parameters: 0", StreamCheck.urlForLog("ip-203.0.113.57"))
        assertEquals("no host, parameters: 1", StreamCheck.urlForLog("?ip=203.0.113.57"))
        assertEquals("no host, parameters: 0", StreamCheck.urlForLog("https://ip=203.0.113.57&sig=AJfQdSsw/videoplayback"))
    }

    @Test
    fun `the player logs the url it found through this`() {
        // That no line logs one as it is, here or anywhere, is NoIdentifiersInTheLogTest's to say.
        val player = File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readText()
        assertTrue("the stream url line was not found", "stream url: \${StreamCheck.urlForLog(streamUrl)}" in player)
    }

    // A song that is gone, as against a client that is turned away or a network that is not there.

    private fun said(status: String, reason: String?) = PlayerResponse.PlayabilityStatus(status, reason)

    @Test
    fun `YouTube's words for a song that is gone are read as that`() {
        for (reason in listOf(
            "This video is not available",
            "Video unavailable",
            "This video is unavailable",
            "This video is private",
            "Private video",
            "This video has been removed by the uploader",
            "It was removed following a copyright removal request by Some Label",
            "This video is no longer available because the YouTube account associated with this video has been terminated.",
            "The uploader has not made this video available in your country",
            "This video contains content from SME, who has blocked it in your country on copyright grounds",
            "This video requires payment to watch",
            "This video is only available to Music Premium members",
        )) assertTrue(reason, StreamCheck.saysGone(reason))
    }

    @Test
    fun `words for the client being turned away are not, nor the bot check, the age gate or nothing`() {
        for (reason in listOf(
            "The following content is not available on this app. Watch on the latest version of YouTube.",
            "This video is unavailable on this device",
            "Please update the app to watch this video",
            "Sign in to confirm you’re not a bot",
            "Sign in to confirm your age",
            "This live stream recording is not available.",
            "An error occurred. Please try again later.",
            "",
            null,
        )) assertFalse(reason.toString(), StreamCheck.saysGone(reason))
    }

    @Test
    fun `a song is gone when every client that serves music says so`() {
        val first = said("UNPLAYABLE", "This video is not available")
        assertSame(first, StreamCheck.unavailableSong(listOf(first, said("ERROR", "Video unavailable")), unreached = false))
        assertSame(first, StreamCheck.unavailableSong(listOf(first), unreached = false))
    }

    @Test
    fun `an error answered to the account's request does not keep a song from being called gone`() {
        // A signed-in phone, 9 Oct 2026, a liked song taken off YouTube: VISIONOS, ANDROID_VR and
        // IOS each said "This video is not available", and the client that asks as the account
        // got an error from YouTube in a tenth of a second. Held as doubt, that kept the song
        // from ever being looked for under the id it has now.
        assertFalse(StreamCheck.leavesSongOpen(networkDidNotAnswer = false, asAccount = true))
        val gone = said("UNPLAYABLE", "This video is not available")
        val open = StreamCheck.leavesSongOpen(networkDidNotAnswer = false, asAccount = true)
        assertSame(gone, StreamCheck.unavailableSong(listOf(gone, gone, gone), unreached = open))
    }

    @Test
    fun `a request nobody answered leaves the song open, whoever asked`() {
        assertTrue(StreamCheck.leavesSongOpen(networkDidNotAnswer = true, asAccount = true))
        assertTrue(StreamCheck.leavesSongOpen(networkDidNotAnswer = true, asAccount = false))
    }

    @Test
    fun `an error answered to a client that asks as any visitor leaves it open as well`() {
        // That client might have been the one to serve the song.
        assertTrue(StreamCheck.leavesSongOpen(networkDidNotAnswer = false, asAccount = false))
    }

    @Test
    fun `the walk goes by that, and not by any request having failed`() {
        val walk = java.io.File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readText()
        assertTrue("unreached = songLeftOpen" in walk)
        assertFalse("unreached = lastFallbackFailure != null" in walk)
        assertTrue("StreamCheck.leavesSongOpen(unreached, asAccount)" in walk)
    }

    @Test
    fun `a song is not called gone on anything less`() {
        val gone = said("UNPLAYABLE", "This video is not available")
        // Nobody was asked.
        assertNull(StreamCheck.unavailableSong(emptyList(), unreached = false))
        // One client was not reached: what it would have said is not known.
        assertNull(StreamCheck.unavailableSong(listOf(gone), unreached = true))
        // One client had the song and its address was refused: the song is there.
        assertNull(StreamCheck.unavailableSong(listOf(gone, said("OK", null)), unreached = false))
        // One client gave the bot check, or words nobody has seen: it is not the song's fault yet.
        assertNull(StreamCheck.unavailableSong(listOf(gone, said("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot")), unreached = false))
        assertNull(StreamCheck.unavailableSong(listOf(gone, said("UNPLAYABLE", "Something new")), unreached = false))
        assertNull(StreamCheck.unavailableSong(listOf(gone, said("UNPLAYABLE", null)), unreached = false))
        // A client YouTube has retired says UNPLAYABLE for every song there is.
        assertNull(
            StreamCheck.unavailableSong(
                listOf(said("UNPLAYABLE", "The following content is not available on this app. Watch on the latest version of YouTube.")),
                unreached = false,
            )
        )
    }
    @Test
    fun `a turned-away connection's web client is asked at once, then once every three minutes`() {
        // Issues #376 and #380: every other client called song after song gone, and the web client was never asked.
        assertFalse("one song gone is a song gone", StreamCheck.webProbeDue(othersGoneInARow = 0, sinceLastProbeMs = null))
        assertFalse(StreamCheck.webProbeDue(othersGoneInARow = 1, sinceLastProbeMs = null))
        assertTrue("two in a row: the connection", StreamCheck.webProbeDue(othersGoneInARow = 2, sinceLastProbeMs = null))
        assertTrue(StreamCheck.webProbeDue(othersGoneInARow = 15, sinceLastProbeMs = null))
        assertFalse("just asked", StreamCheck.webProbeDue(othersGoneInARow = 2, sinceLastProbeMs = 0))
        assertFalse(StreamCheck.webProbeDue(othersGoneInARow = 9, sinceLastProbeMs = StreamCheck.WEB_PROBE_EVERY_MS - 1))
        assertTrue(StreamCheck.webProbeDue(othersGoneInARow = 9, sinceLastProbeMs = StreamCheck.WEB_PROBE_EVERY_MS))
        assertFalse("a clock that went back: as if just asked", StreamCheck.webProbeDue(othersGoneInARow = 2, sinceLastProbeMs = -5))
    }

    @Test
    fun `the probe asks the web client only of a song every client called gone, once a walk, and never for another copy`() {
        val gone = listOf(said("UNPLAYABLE", "This video is not available"), said("UNPLAYABLE", "This video is not available"))
        fun asks(statuses: List<PlayerResponse.PlayabilityStatus> = gone, askedAlready: Boolean = false, ofAnotherCopy: Boolean = false, probeDue: Boolean = true) =
            StreamCheck.asksWebBeforeGone(statuses, unreached = false, askedAlready = askedAlready, ofAnotherCopy = ofAnotherCopy,
                othersGoneInARow = 5, probeDue = probeDue)
        assertTrue(asks())
        // Spared as before when the probe is not due, the account's terms.
        assertFalse(asks(probeDue = false))
        assertFalse(asks(askedAlready = true))
        assertFalse(asks(ofAnotherCopy = true))
        // The bot check is no song gone: its own ways (a new visitorData, the throttle) keep it.
        assertFalse(asks(statuses = listOf(said("UNPLAYABLE", "This video is not available"), said("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot"))))
        // Under two in a row the usual rule asks it, probe or not.
        assertTrue(StreamCheck.asksWebBeforeGone(gone, unreached = false, askedAlready = false, ofAnotherCopy = false, othersGoneInARow = 1))
    }
}

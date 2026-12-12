/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Play it again (Unreleased.UPDATE_FIRST), for a playback report kept before an update: offered only when the report's log
 * names the song already, played from just before where it failed, and judged by the same error code and HTTP status or
 * by 15 s past that point.
 */
class PlayItAgainTest {
    private val song = "iX_TFkut1PM"
    private val refused = UpdateFirst.playbackSignature("ERROR_CODE_IO_BAD_HTTP_STATUS", 403)
    private val log = "InterTune 0.13.5 (106, core release)\nPlayer error: Source error (2004): Response code: 403\n\n" +
        "The last fault and what led up to it:\n\n01:30:15.065 I/YTPlayerUtils: [$song] resolved in 1.20 s: VISIONOS OK 0.19 s\n" +
        ">>> here\n01:30:17.888 E/ExoPlayerImplInternal: Playback error"

    private fun kept(
        text: String = log,
        kind: UpdateFirst.Kind = UpdateFirst.Kind.PLAYBACK,
        songId: String? = song,
        atMs: Long? = 83_000L,
    ) = WaitingReport(
        text = text, versionName = "0.13.5", versionCode = 106, at = 1_765_000_000_000L, kind = kind, signature = refused,
        newerName = "0.14", songId = songId, atMs = atMs,
    )

    private val plan = PlayItAgain.Plan(song, failedAtMs = 83_000L, signature = refused)

    @Test
    fun `it is offered only for a playback report whose log names its song already`() {
        assertEquals(plan, PlayItAgain.planOf(kept()))
        // No id kept, or one the text does not name (it would be new data): no Play it again, the question only.
        assertNull(PlayItAgain.planOf(kept(songId = null)))
        assertNull(PlayItAgain.planOf(kept(text = log.replace(song, "the song"))))
        // A longer id that holds this one is another song.
        assertNull(PlayItAgain.planOf(kept(text = log.replace(song, "${song}xyz"))))
        // A crash or anything else is checked its own way.
        assertNull(PlayItAgain.planOf(kept(kind = UpdateFirst.Kind.OTHER)))
        assertNull(PlayItAgain.planOf(kept(kind = UpdateFirst.Kind.CRASH)))
        // Where it failed unknown: from the top.
        assertEquals(0L, PlayItAgain.planOf(kept(atMs = null))!!.failedAtMs)
    }

    @Test
    fun `it starts just before where it failed, or at the top`() {
        assertEquals(78_000L, plan.startMs)
        assertEquals(0L, plan.copy(failedAtMs = 3_000L).startMs)
        assertEquals(0L, plan.copy(failedAtMs = 0L).startMs)
    }

    @Test
    fun `15 s past the point where it failed, it plays now`() {
        val watch = PlayItAgain.Watch(plan)
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L))
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 83_000L, 240_000L, null, paused = false, sinceMs = 6_000L))
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 97_999L, 240_000L, null, paused = false, sinceMs = 20_000L))
        assertEquals(PlayItAgain.Verdict.PLAYS_NOW, watch.see(song, 98_000L, 240_000L, null, paused = false, sinceMs = 21_000L))
    }

    @Test
    fun `a failure near the end needs only the song to end`() {
        assertEquals(98_000L, plan.playsAt(240_000L))
        assertEquals(98_000L, plan.playsAt(null))
        val nearEnd = plan.copy(failedAtMs = 235_000L)
        assertEquals(238_000L, nearEnd.playsAt(240_000L))
        assertEquals(239_500L, plan.copy(failedAtMs = 239_500L).playsAt(240_000L))
        val watch = PlayItAgain.Watch(nearEnd)
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 230_000L, 240_000L, null, paused = false, sinceMs = 1_000L))
        assertEquals(PlayItAgain.Verdict.PLAYS_NOW, watch.see(song, 238_000L, 240_000L, null, paused = false, sinceMs = 9_000L))
    }

    @Test
    fun `the same error code and HTTP status, once the player stops on it, still fails`() {
        val watch = PlayItAgain.Watch(plan)
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L))
        // The player tries again quietly first: not the answer yet.
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 83_000L, 240_000L, refused, paused = false, sinceMs = 6_000L))
        assertEquals(PlayItAgain.Verdict.STILL_FAILS, watch.see(song, 83_000L, 240_000L, refused, paused = true, sinceMs = 9_000L))
    }

    @Test
    fun `another error code or HTTP status is not the same, and nothing is said`() {
        val gone = PlayItAgain.Watch(plan)
        gone.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L)
        val notFound = UpdateFirst.playbackSignature("ERROR_CODE_IO_BAD_HTTP_STATUS", 404)
        assertEquals(PlayItAgain.Verdict.OTHER_ERROR, gone.see(song, 83_000L, 240_000L, notFound, paused = true, sinceMs = 9_000L))
        val parse = PlayItAgain.Watch(plan)
        parse.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L)
        val notAudio = UpdateFirst.playbackSignature("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED", null)
        assertEquals(PlayItAgain.Verdict.OTHER_ERROR, parse.see(song, 83_000L, 240_000L, notAudio, paused = true, sinceMs = 9_000L))
    }

    @Test
    fun `skipped past its error, the error is the answer`() {
        val watch = PlayItAgain.Watch(plan)
        watch.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L)
        // Skip on error moves on before the next look; the player told the error as it came.
        watch.failed(refused)
        assertEquals(PlayItAgain.Verdict.STILL_FAILS, watch.see("next", 0L, 200_000L, null, paused = false, sinceMs = 6_000L))
    }

    @Test
    fun `an error the player got past is no answer`() {
        val watch = PlayItAgain.Watch(plan)
        watch.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L)
        watch.failed(refused)
        // Tried again quietly, and it plays on past the point.
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 84_000L, 240_000L, null, paused = false, sinceMs = 8_000L))
        assertEquals(PlayItAgain.Verdict.PLAYS_NOW, watch.see(song, 99_000L, 240_000L, null, paused = false, sinceMs = 23_000L))
    }

    @Test
    fun `left before the point, or never started, it is no answer`() {
        val picked = PlayItAgain.Watch(plan)
        picked.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L)
        assertEquals(PlayItAgain.Verdict.LEFT, picked.see("another", 0L, 200_000L, null, paused = false, sinceMs = 4_000L))
        val never = PlayItAgain.Watch(plan)
        assertEquals(PlayItAgain.Verdict.WAIT, never.see("before", 10_000L, 200_000L, null, paused = false, sinceMs = 5_000L))
        assertEquals(PlayItAgain.Verdict.LEFT, never.see("before", 40_000L, 200_000L, null, paused = false, sinceMs = 31_000L))
    }

    @Test
    fun `what the player held before the play began is no answer`() {
        val watch = PlayItAgain.Watch(plan)
        // The same song, already past the point from an earlier play: not seen before the point, so not begun.
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 120_000L, 240_000L, null, paused = false, sinceMs = 200L))
        // An error is only given from after the play began (the caller's job): then it starts from just before the point.
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 78_000L, 240_000L, null, paused = false, sinceMs = 1_000L))
        assertEquals(PlayItAgain.Verdict.PLAYS_NOW, watch.see(song, 98_500L, 240_000L, null, paused = false, sinceMs = 22_000L))
    }

    @Test
    fun `a failure at the very start needs 15 s of play`() {
        val start = plan.copy(failedAtMs = 0L)
        val watch = PlayItAgain.Watch(start)
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 0L, 240_000L, null, paused = false, sinceMs = 1_000L))
        assertEquals(PlayItAgain.Verdict.WAIT, watch.see(song, 14_500L, 240_000L, null, paused = false, sinceMs = 16_000L))
        assertEquals(PlayItAgain.Verdict.PLAYS_NOW, watch.see(song, 15_000L, 240_000L, null, paused = false, sinceMs = 16_500L))
    }

    @Test
    fun `a playback error is kept and compared by its code and HTTP status`() {
        assertEquals("PLAYBACK|ERROR_CODE_IO_BAD_HTTP_STATUS|403", refused)
        assertEquals(
            "PLAYBACK|ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED|-",
            UpdateFirst.playbackSignature("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED", null),
        )
        assertNotEquals(refused, UpdateFirst.playbackSignature("ERROR_CODE_IO_BAD_HTTP_STATUS", 410))
        assertEquals(UpdateFirst.Check.PlayAgain, UpdateFirst.checkFor(kept()))
    }

    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `Update keeps the song only when the report's own log names it, with where it failed`() {
        val page = source("ui/component/ProblemReportDialog.kt")
        assertTrue("val song = player?.songId?.takeIf { UpdateFirst.namesSong(kept, it) }" in page)
        assertTrue("songId = song," in page && "atMs = song?.let { failedAt }," in page)
        assertTrue("signature = player?.code?.let { UpdateFirst.playbackSignature(it, player.httpStatus) }" in page)
        // The player's error report carries them, in memory: its lines, which the report shows, are as they were.
        val screen = source("ui/player/ThumbnailPlaybackError.kt")
        assertTrue("songId = mediaId," in screen && "code = error.errorCodeName," in screen && "httpStatus = Recovery.status(error)," in screen)
    }

    @Test
    fun `Home's card plays it again, and the answer is shown wherever the app is, nothing sent by itself`() {
        val card = source("ui/component/WaitingReportCard.kt")
        assertTrue("NoteButton(stringResource(R.string.update_first_play_again)) { playItAgain(report, connection, database, context) }" in card)
        val playsNow = card.substringAfter("PlayItAgain.Verdict.PLAYS_NOW -> {").substringBefore("\n                    }")
        assertTrue(playsNow, "WaitingReports.forget(app)" in playsNow && "R.string.update_first_plays_now" in playsNow)
        // Still failing opens Report a problem with both errors; only its Send sends.
        assertTrue("playedAgain = true," in card)
        assertFalse("ReportRelay" in card)
        assertTrue("UpdateFirstHost(" in source("MainActivity.kt"))
    }

    @Test
    fun `it is not offered in a listening room, where a play is the room's`() {
        val card = source("ui/component/WaitingReportCard.kt")
        assertTrue("val inRoom = connection?.service?.together?.collectAsState()?.value != null" in card)
        assertTrue("if (how == UpdateFirst.Check.PlayAgain && connection != null && !inRoom && check !is CheckAgain.Replaying) {" in card)
        assertTrue("if (CheckAgain.state.value is CheckAgain.Replaying || connection.service.together.value != null) return" in card)
    }
}

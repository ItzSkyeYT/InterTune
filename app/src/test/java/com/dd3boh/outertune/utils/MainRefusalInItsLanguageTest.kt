package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.StreamOrder.Asked
import com.dd3boh.outertune.utils.StreamOrder.Memory
import com.zionhuang.innertube.models.response.PlayerResponse.PlayabilityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #420: the main client (ANDROID_VR) is asked in the app's language, so YouTube's words for a song that is gone came
 * in French, StreamOrder.strikes did not read them, and every Premium-only song gave it a strike (97 in the log, the
 * clients asked in the wrong order). Its refusal is now held and judged by what the clients asked in English said.
 */
class MainRefusalInItsLanguageTest {
    private fun said(status: String, reason: String?) = PlayabilityStatus(status, reason)

    @Test
    fun `a song the English clients call kept for Premium is the song's own refusal`() {
        assertTrue(StreamOrder.songsOwnRefusal(listOf(said("UNPLAYABLE", "This video is only available to Music Premium members"))))
    }

    @Test
    fun `gone, region locked or age gated in English is the song's too`() {
        assertTrue(StreamOrder.songsOwnRefusal(listOf(said("ERROR", "Video unavailable"))))
        assertTrue(StreamOrder.songsOwnRefusal(listOf(said("UNPLAYABLE", "The uploader has not made this video available in your country"))))
        assertTrue(StreamOrder.songsOwnRefusal(listOf(said("LOGIN_REQUIRED", "Sign in to confirm your age"))))
        // One English client saying so is enough, whatever the bot check said to another.
        assertTrue(StreamOrder.songsOwnRefusal(listOf(said("LOGIN_REQUIRED", "Sign in to confirm you're not a bot"), said("ERROR", "Video unavailable"))))
    }

    @Test
    fun `the main client still gets its strike when nothing in English blames the song`() {
        assertFalse("no client asked in English", StreamOrder.songsOwnRefusal(emptyList()))
        assertFalse("another client served it", StreamOrder.songsOwnRefusal(listOf(said("OK", null))))
        assertFalse("the bot check", StreamOrder.songsOwnRefusal(listOf(said("LOGIN_REQUIRED", "Sign in to confirm you're not a bot"))))
        assertFalse("the client turned away", StreamOrder.songsOwnRefusal(listOf(said("UNPLAYABLE", "This video is not available on this app"))))
    }

    @Test
    fun `only a refusal of the song is held, in whatever language`() {
        assertTrue(StreamOrder.mayBeTheSongs(said("UNPLAYABLE", "Cette vidéo n'est disponible que pour les membres Music Premium")))
        assertTrue(StreamOrder.mayBeTheSongs(said("ERROR", "Vidéo non disponible")))
    }

    @Test
    fun `a sign-in asked for and the bot check stay the main client's strike at once`() {
        // A private song's walk: the main client's bot check, then the English clients call the song private.
        assertFalse(StreamOrder.mayBeTheSongs(said("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot")))
        assertFalse(StreamOrder.mayBeTheSongs(said("LOGIN_REQUIRED", "Connectez-vous pour confirmer que vous n'êtes pas un robot")))
        assertFalse(StreamOrder.mayBeTheSongs(said("UNPLAYABLE", "Sign in to confirm you're not a bot")))
        assertFalse(StreamOrder.mayBeTheSongs(said("OK", null)))
        assertFalse(StreamOrder.mayBeTheSongs(null))
    }

    @Test
    fun `a held strike put back in its place counts as it did`() {
        val now = 1_000_000L
        val walk = listOf(Asked("ANDROID_VR", worked = false), Asked("VISIONOS", worked = false), Asked("IOS", worked = true))
        val held = walk.toMutableList().apply { removeAt(0) }.apply { add(0.coerceAtMost(size), walk[0]) }
        assertEquals(StreamOrder.remember(Memory(null, emptyMap(), emptyMap()), walk, now), StreamOrder.remember(Memory(null, emptyMap(), emptyMap()), held, now))
    }

    @Test
    fun `the main client's refusal is held, then judged before the walk is remembered`() {
        val code = File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readText()
        assertTrue("hlOverride = if (isMain) null else \"en\"" in code)
        assertTrue("if (isMain && StreamOrder.mayBeTheSongs(streamPlayerResponse?.playabilityStatus)) mainHeld = asked.size to struck" in code)
        val done = code.substringAfter("fun chainDone() {").substringBefore("\n        }\n")
        val judge = done.indexOf("StreamOrder.songsOwnRefusal(fallbackSaid)")
        assertTrue("chainDone judges the held strike", judge >= 0)
        assertTrue("before it remembers the walk", judge < done.indexOf("rememberAsked("))
        assertTrue("else asked.add(at.coerceAtMost(asked.size), held)" in done)
    }
}

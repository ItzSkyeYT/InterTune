/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.PersistableBundle
import android.view.Surface
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.CryptoInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import com.dd3boh.outertune.BuildConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * Faults made on purpose belong to debug builds and nowhere else. Read from the source, as the
 * other guards are, and tried with the switch off.
 */
class FaultInjectionTest {
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @After
    fun off() {
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.NONE)
    }

    @Test
    fun `the switch is the build's own debug flag`() {
        assertTrue(source("utils/FaultInjection.kt").contains("internal var enabled: Boolean = BuildConfig.DEV_BUILD"))
    }

    @Test
    fun `every client gets the interceptor only when the switch is on`() {
        for (path in listOf("utils/YTPlayerUtils.kt", "utils/StreamFamily.kt")) {
            val text = source(path)
            val calls = Regex("""FaultInjection\.interceptor\(""").findAll(text).count()
            val guarded = Regex("""if \(FaultInjection\.enabled\) addInterceptor\(FaultInjection\.interceptor\(""").findAll(text).count()
            assertTrue("$path has one", calls > 0)
            assertEquals(path, calls, guarded)
        }
    }

    @Test
    fun `the developer options' row is in a debug build only`() {
        val frag = source("ui/screens/settings/fragments/DeveloperFrag.kt")
        val row = frag.indexOf("FaultInjection.Mode.entries")
        val guard = frag.lastIndexOf("if (BuildConfig.DEV_BUILD) {", row)
        assertTrue(row > 0 && guard > 0)
        assertFalse("the guard is closed before the row", frag.substring(guard, row).contains("\n        }\n"))
    }

    @Test
    fun `a song made gone is the first one fetched once the mode is on, and that one only, until the mode is set again`() {
        assertFalse("not with the mode off", FaultInjection.callsGone("first"))
        FaultInjection.set(FaultInjection.Mode.SONG_GONE)
        assertTrue(FaultInjection.callsGone("first"))
        assertFalse(FaultInjection.callsGone("second"))
        assertTrue("and again, as a song that is gone is", FaultInjection.callsGone("first"))
        FaultInjection.set(FaultInjection.Mode.SONG_GONE)
        assertTrue("set again, the next one fetched", FaultInjection.callsGone("second"))
        FaultInjection.set(FaultInjection.Mode.NONE)
        assertFalse(FaultInjection.callsGone("second"))
        // Asked by the player's resolver, never by a walk for a download or the cast server's own.
        val resolve = source("playback/MusicService.kt").substringAfter("fun resolve(mediaId: String, position: Long, length: Long, ahead: Boolean = false)")
        assertTrue(resolve.contains("if (FaultInjection.callsGone(mediaId)) Result.failure(YTPlayerUtils.SongUnavailable("))
    }

    @Test
    fun `a song made not available here fails in YouTube's words for a country, which the refusal note names`() {
        FaultInjection.set(FaultInjection.Mode.SONG_NOT_HERE)
        assertTrue(FaultInjection.callsGone("first"))
        assertFalse(FaultInjection.callsGone("second"))
        assertEquals(YouTubeRefusal.Kind.REGION, YouTubeRefusal.goneKind(FaultInjection.goneWords()))
        FaultInjection.set(FaultInjection.Mode.SONG_GONE)
        assertEquals("plain gone keeps today's words", YouTubeRefusal.Kind.UNAVAILABLE, YouTubeRefusal.goneKind(FaultInjection.goneWords()))
        FaultInjection.set(FaultInjection.Mode.NONE)
        assertTrue(source("playback/MusicService.kt").contains("Result.failure(YTPlayerUtils.SongUnavailable(FaultInjection.goneWords()))"))
    }

    @Test
    fun `with the switch off nothing can be set and nothing hangs`() {
        FaultInjection.enabled = false
        FaultInjection.set(FaultInjection.Mode.PLAYER_HANGS_VISIONOS)
        assertEquals(FaultInjection.Mode.NONE, FaultInjection.mode)
        assertFalse(FaultInjection.hangsPlayer("VISIONOS", isVisionosItself = true))
        FaultInjection.set(FaultInjection.Mode.SONG_GONE)
        assertFalse("no song is made gone", FaultInjection.callsGone("first"))
    }

    @Test
    fun `only VISIONOS itself is made to hang, not its other identities`() {
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.PLAYER_HANGS_VISIONOS)
        assertTrue(FaultInjection.hangsPlayer("VISIONOS", isVisionosItself = true))
        assertFalse(FaultInjection.hangsPlayer("VISIONOS", isVisionosItself = false))
        assertFalse(FaultInjection.hangsPlayer("IOS", isVisionosItself = false))
    }

    @Test
    fun `the resumption's words, a slow onCreate among them, each read on its own`() {
        val slowCreate = FaultInjection.resumeFaultOf("slowcreate 12000")!!
        assertEquals(12_000L, slowCreate.createDelayMs)
        assertEquals("slowcreate is not slow", 0L, slowCreate.delayMs)
        val both = FaultInjection.resumeFaultOf(" slow 25000  nohold\n")!!
        assertEquals(25_000L, both.delayMs)
        assertEquals(0L, both.createDelayMs)
        assertTrue(both.noHold)
        assertFalse("the swipe's refresh only when asked for", both.refreshOnStop)
        // #345: the notification sent again just after the swipe's stop, with the guard of what comes of it or without.
        val refresh = FaultInjection.resumeFaultOf("refreshonstop nohold")!!
        assertTrue(refresh.refreshOnStop && refresh.noHold)
        assertEquals("no slow resumption with it", 0L, refresh.delayMs)
        assertTrue(FaultInjection.resumeFaultOf("refreshonstop")!!.let { it.refreshOnStop && !it.noHold && !it.empty })
        // #414: the main thread held as the queue goes back to media3, with a queue or none.
        val held = FaultInjection.resumeFaultOf("holdmain 35000 empty")!!
        assertEquals(35_000L, held.holdMainMs)
        assertTrue(held.empty && !held.noHold)
        assertEquals("nothing held unless asked", 0L, both.holdMainMs)
        assertEquals(null, FaultInjection.resumeFaultOf("  \n"))
    }

    @Test
    fun `the songs to set aside, one a line, each with or without "gone", and nothing that is not an id`() {
        assertEquals(
            listOf("dQw4w9WgXcQ" to false, "kJQP7kiw5Fk" to true),
            FaultInjection.setAsideOf("dQw4w9WgXcQ\n  kJQP7kiw5Fk   gone \n\nnot an id!\n"),
        )
        assertEquals(emptyList<Pair<String, Boolean>>(), FaultInjection.setAsideOf("  \n"))
        // Nothing is called gone again but what the file named, and with the switch off nothing at all.
        assertFalse(FaultInjection.goneAgain("dQw4w9WgXcQ"))
        val service = source("playback/MusicService.kt")
        val resolve = service.substringAfter("private val standIns by lazy").substringBefore("wanted = { id ->")
        assertTrue("only the player's own walks: never a download's", "if (FaultInjection.goneAgain(id)) Result.failure(" in resolve)
        assertTrue("applied as the service starts", "FaultInjection.setAside(this).forEach { id ->" in service.substringAfter("override fun onCreate() {"))
    }

    @Test
    fun `a slow onCreate is held before anything else, and only through the fault file`() {
        val service = java.io.File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        val onCreate = service.substringAfter("override fun onCreate() {").substringBefore("super.onCreate()")
        assertTrue("held first, before media3 or Hilt run", "FaultInjection.resumeFault(this)?.createDelayMs" in onCreate)
        assertEquals("the one sleep before super.onCreate is the fault's", 1, Regex("""Thread\.sleep\(""").findAll(onCreate).count())
    }

    /** A codec that hands out its buffers at the times given, and notes what is asked of it. */
    private class FakeCodec(private val times: ArrayDeque<Long>) : MediaCodecAdapter {
        val calls = mutableListOf<String>()
        override fun dequeueInputBufferIndex(): Int = -1
        override fun dequeueOutputBufferIndex(bufferInfo: MediaCodec.BufferInfo): Int {
            bufferInfo.presentationTimeUs = times.removeFirst()
            return 0
        }
        override fun getOutputFormat(): MediaFormat = throw UnsupportedOperationException()
        override fun getInputBuffer(index: Int): ByteBuffer? = null
        override fun getOutputBuffer(index: Int): ByteBuffer? = null
        override fun queueInputBuffer(index: Int, offset: Int, size: Int, presentationTimeUs: Long, flags: Int) = Unit
        override fun queueSecureInputBuffer(index: Int, offset: Int, info: CryptoInfo, presentationTimeUs: Long, flags: Int) = Unit
        override fun releaseOutputBuffer(index: Int, render: Boolean) {
            calls += "buffer back"
        }
        override fun releaseOutputBuffer(index: Int, renderTimeStampNs: Long) = Unit
        override fun flush() {
            calls += "flush"
        }
        override fun release() {
            calls += "release"
        }
        override fun setOnFrameRenderedListener(listener: MediaCodecAdapter.OnFrameRenderedListener, handler: Handler) = Unit
        override fun setOutputSurface(surface: Surface) = Unit
        override fun detachOutputSurface() = Unit
        override fun setParameters(params: Bundle) = Unit
        override fun setVideoScalingMode(scalingMode: Int) = Unit
        override fun needsReconfiguration(): Boolean = false
        override fun getMetrics(): PersistableBundle = PersistableBundle()
    }

    /** One buffer out and given back, as the audio renderer does with each. */
    private fun MediaCodecAdapter.oneBuffer() {
        dequeueOutputBufferIndex(MediaCodec.BufferInfo())
        releaseOutputBuffer(0, false)
    }

    @Test
    fun `an Opus decoder made to die dies once 15 s of its sound are out, as MediaCodec itself fails (#381)`() {
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.DECODER_DIES)
        // media3's first renderer offset: a decoder's times are not the song's own, so the 15 s are counted from its first.
        val start = 1_000_000_000_000L
        val real = FakeCodec(ArrayDeque(listOf(start, start + 5_000_000, start + 14_990_000, start + 15_000_000)))
        val codec = FaultInjection.DyingDecoder(real)
        repeat(3) { codec.oneBuffer() }
        val died = assertThrows(IllegalStateException::class.java) { codec.oneBuffer() }
        // How media3 tells a codec's own failure, which it turns into its error 4003 (MediaCodecRenderer.isMediaCodecException).
        assertEquals("android.media.MediaCodec", died.stackTrace.first().className)
        assertEquals("the buffer was given back first", 4, real.calls.count { it == "buffer back" })
        assertThrows("dead, it cannot be flushed either, as the issue's could not", IllegalStateException::class.java) { codec.flush() }
        assertFalse(real.calls.contains("flush"))
        codec.release()
        assertTrue("and it is let go of", real.calls.contains("release"))
    }

    @Test
    fun `a decoder dies only in that mode, and a seek's flush starts its 15 s again`() {
        FaultInjection.enabled = true
        val real = FakeCodec(ArrayDeque(listOf(0L, 20_000_000L, 30_000_000L, 44_990_000L, 45_000_000L)))
        val codec = FaultInjection.DyingDecoder(real)
        codec.oneBuffer()
        codec.oneBuffer()
        codec.flush()
        FaultInjection.set(FaultInjection.Mode.DECODER_DIES)
        codec.oneBuffer()
        codec.oneBuffer()
        assertThrows(IllegalStateException::class.java) { codec.oneBuffer() }
    }

    @Test
    fun `only an Opus decoder is made mortal, and only in a debug build's renderers`() {
        val format = { mime: String -> Format.Builder().setSampleMimeType(mime).build() }
        fun configuration(mime: String) = MediaCodecAdapter.Configuration.createForAudioDecoding(
            MediaCodecInfo.newInstance("c2.android.test.decoder", mime, mime, null, false, true, false, false, false),
            MediaFormat(), format(mime), null, null,
        )
        val made = FakeCodec(ArrayDeque())
        val codecs = FaultInjection.codecs { made }
        assertTrue(codecs.createAdapter(configuration(MimeTypes.AUDIO_OPUS)) is FaultInjection.DyingDecoder)
        assertSame(made, codecs.createAdapter(configuration(MimeTypes.AUDIO_AAC)))
        val service = source("playback/MusicService.kt")
        val wrapped = Regex("""override fun getCodecAdapterFactory\(\): MediaCodecAdapter\.Factory =\s+super\.getCodecAdapterFactory\(\)\.let \{ if \(FaultInjection\.enabled\) FaultInjection\.codecs\(it\) else it \}""")
        assertEquals("both of the service's renderer factories", 2, wrapped.findAll(service).count())
    }

    @Test
    fun `the site that knows the crash answers in place of sending, and only in a debug build`() {
        assertNull(FaultInjection.siteAnswer())
        FaultInjection.set(FaultInjection.Mode.SITE_KNOWS_CRASH)
        val answer = FaultInjection.siteAnswer()!!
        val next = FaultInjection.nextVersion(BuildConfig.VERSION_NAME)
        assertEquals(ReportRelay.Outcome.Known(414, next), ReportRelay.outcome(202, answer))
        // Given before the relays are tried: nothing reaches the site while the mode is on.
        val send = source("utils/ReportRelay.kt").substringAfter("suspend fun send(")
        assertTrue(send.indexOf("FaultInjection.siteAnswer()") in 0 until send.indexOf("inTurn(AddressBook.current.report)"))
        FaultInjection.enabled = false
        assertNull(FaultInjection.siteAnswer())
    }

    @Test
    fun `the next version is the last part plus one`() {
        assertEquals("0.13.6", FaultInjection.nextVersion("0.13.5"))
        assertEquals("0.13.6", FaultInjection.nextVersion("0.13.5-debug"))
        assertEquals("0.13.7", FaultInjection.nextVersion("0.13.6-preview.20261211.1300"))
        assertEquals("0.15", FaultInjection.nextVersion("0.14"))
        assertEquals("999.0", FaultInjection.nextVersion("dev"))
    }
}

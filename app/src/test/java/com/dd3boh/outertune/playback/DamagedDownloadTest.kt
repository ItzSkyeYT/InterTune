/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import com.dd3boh.outertune.playback.DamagedDownload.Source
import com.dd3boh.outertune.utils.YTPlayerUtils
import com.zionhuang.innertube.models.response.PlayerResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.UnknownHostException

/**
 * A damaged download says so and offers Download again (#327, #397).
 *
 * A song downloaded with 0.12.11, two streams joined in its file, failed at every play with "Source error (3003): None of
 * the available extractors ... could read the stream", and the player said what came back was not audio, blaming a VPN or
 * an ad blocker for a song that never left the phone ("stream client: unknown"). Now a download the player cannot parse
 * is called damaged, and Download again, tapped, removes it the way Remove download does and downloads it again. A song
 * from a stream keeps its old error, and nothing is removed without the tap.
 */
class DamagedDownloadTest {
    private val main = File("src/main/java/com/dd3boh/outertune")
    private val service = File(main, "playback/MusicService.kt").readText()
    private val screen = File(main, "ui/player/ThumbnailPlaybackError.kt").readText()
    private val downloads = File(main, "playback/DownloadUtil.kt").readText()

    /** What the player stopped on in both reports. */
    private fun asReported(): PlaybackException = ExoPlaybackException.createForSource(
        UnrecognizedInputFormatException("None of the available extractors (b, b, d, i, l, a) could read the stream.", android.net.Uri.EMPTY, emptyList()),
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    )

    private fun failure(code: Int, cause: Throwable = IOException("x")) = PlaybackException("Source error", cause, code)

    private val parsingCodes = listOf(
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    )

    @Test
    fun `a download the player cannot parse is a damaged one, the app's own and a file in a download folder`() {
        assertEquals(listOf(3001, 3002, 3003, 3004), parsingCodes)
        for (source in listOf(Source.DOWNLOAD, Source.FOLDER_FILE)) {
            assertTrue("$source, as reported", DamagedDownload.isIt(source, downloaded = true, asReported()))
            for (code in parsingCodes) assertTrue("$source, $code", DamagedDownload.isIt(source, downloaded = true, failure(code)))
            // Mid-song, a container that breaks off: the parser's own failure, under whatever code the player gave it.
            val underAnother = failure(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException("Unexpected", ParserException.createForMalformedContainer("broken cluster", null)))
            assertTrue("$source, a parser's failure under another code", DamagedDownload.isIt(source, downloaded = true, underAnother))
        }
    }

    @Test
    fun `the same error on a song from a stream keeps today's error, and so does the song cache and the person's own files`() {
        for (source in listOf(Source.STREAM, Source.SONG_CACHE, Source.LOCAL_FILE, null)) {
            assertFalse("$source, as reported", DamagedDownload.isIt(source, downloaded = true, asReported()))
            for (code in parsingCodes) assertFalse("$source, $code", DamagedDownload.isIt(source, downloaded = true, failure(code)))
        }
    }

    @Test
    fun `a download that fails another way is not called damaged`() {
        val others = listOf(
            failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, UnknownHostException("music.youtube.com")),
            failure(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND),
            failure(PlaybackException.ERROR_CODE_IO_NO_PERMISSION),
            failure(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS),
            failure(PlaybackException.ERROR_CODE_IO_UNSPECIFIED),
            failure(PlaybackException.ERROR_CODE_DECODING_FAILED),
            failure(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED),
        )
        for (source in listOf(Source.DOWNLOAD, Source.FOLDER_FILE)) {
            for (error in others) assertFalse("$source, ${error.errorCodeName}", DamagedDownload.isIt(source, downloaded = true, error))
        }
        for (error in others) assertFalse(error.errorCodeName, DamagedDownload.isUnreadable(error))
    }

    @Test
    fun `a download still on its way is not one yet`() {
        for (source in listOf(Source.DOWNLOAD, Source.FOLDER_FILE)) assertFalse(DamagedDownload.isIt(source, downloaded = false, asReported()))
    }

    @Test
    fun `where a song is read from is the resolver's answer, the caches' one told apart by the download cache`() {
        var asked = 0
        val inDownload = { holds: Boolean -> { asked++; holds } }
        val notAsked = { error("asked for an answer that is not the caches'") }
        assertEquals(Source.LOCAL_FILE, DamagedDownload.sourceOf(ResolvedSong.LocalFile(File("Song.mp3")), notAsked))
        assertEquals(Source.FOLDER_FILE, DamagedDownload.sourceOf(ResolvedSong.Downloaded(DocumentFile.fromFile(File("Song [aaaaaaaaaaa].mka"))), notAsked))
        val format = PlayerResponse.StreamingData.Format(
            itag = 251, url = null, mimeType = "audio/webm; codecs=\"opus\"", bitrate = 160_000, width = null, height = null, contentLength = null,
            quality = "tiny", fps = null, qualityLabel = null, averageBitrate = null, audioQuality = null, approxDurationMs = null,
            audioSampleRate = null, audioChannels = null, loudnessDb = null, lastModified = null, signatureCipher = null,
        )
        assertEquals(Source.STREAM, DamagedDownload.sourceOf(ResolvedSong.KnownStream("https://example.com/videoplayback", format), notAsked))
        val fetched = YTPlayerUtils.PlaybackData(null, null, null, format, "https://example.com/videoplayback", 3600)
        assertEquals(Source.STREAM, DamagedDownload.sourceOf(ResolvedSong.NewStream(fetched), notAsked))
        assertEquals(Source.DOWNLOAD, DamagedDownload.sourceOf(ResolvedSong.Cached, inDownload(true)))
        assertEquals(Source.SONG_CACHE, DamagedDownload.sourceOf(ResolvedSong.Cached, inDownload(false)))
        assertEquals(2, asked)
    }

    @Test
    fun `the player records where it reads each song from, at its own resolves, as the resolver tells the download cache`() {
        val factory = service.substringAfter("private fun createDataSourceFactory(").substringBefore("/**")
        assertTrue(factory, "if (forPlayer) playedFrom[mediaId] = DamagedDownload.sourceOf(resolved) {" in factory)
        assertTrue(factory, "downloadCache.holdsFrom(mediaId, dataSpec.position, if (dataSpec.length >= 0) dataSpec.length else 1)" in factory)
        // The resolver's own question, which gave the caches' answer for a download.
        val resolve = service.substringAfter("fun resolve(mediaId: String, position: Long, length: Long, ahead: Boolean = false): ResolvedSong {")
        assertTrue("downloadCache.holdsFrom(mediaId, position, if (length >= 0) length else 1)" in resolve)
        assertTrue(service.contains(
            "fun isDamagedDownload(mediaId: String?, error: PlaybackException): Boolean =\n" +
                "        mediaId != null && DamagedDownload.isIt(playedFrom[mediaId], downloadUtil.isDownloaded(mediaId), error)"
        ))
    }

    @Test
    fun `the error screen says it before the not-audio line, and draws Download again for it alone`() {
        assertTrue("val isDamagedDownload = remember(error, song) { playerConnection?.service?.isDamagedDownload(song, error) == true }" in screen)
        val privateAt = screen.indexOf("stringResource(R.string.err_private_song)")
        val damagedAt = screen.indexOf("stringResource(R.string.err_download_damaged)")
        val notAudioAt = screen.indexOf("stringResource(R.string.err_not_audio)")
        val rawAt = screen.indexOf("ErrorText.playerLine(")
        assertTrue("no sentence for a damaged download", damagedAt >= 0)
        assertTrue(privateAt in 0 until damagedAt && damagedAt < notAudioAt && notAudioAt < rawAt)
        assertTrue(screen.substringAfter("} else if (isDamagedDownload) {").trimStart().startsWith("stringResource(R.string.err_download_damaged)"))
        // The button, beside the others: only for a damaged download, before Retry and Report.
        val button = screen.substringAfter("        if (isDamagedDownload) {\n").substringBefore("\n        }\n")
        assertTrue(button, "stringResource(R.string.download_again)" in button)
        assertTrue(button, "imageVector = Icons.Rounded.Download" in button)
        assertTrue(screen.indexOf("        if (isDamagedDownload) {\n") < screen.indexOf("onClick = retry"))
    }

    @Test
    fun `Download again removes the download through Remove download, then downloads the song the usual way`() {
        val again = downloads.substringAfter("fun downloadAgain(song: MediaMetadata, then: () -> Unit = {}) {").substringBefore("\n    }\n")
        assertTrue(again, "DamagedDownload.again(" in again)
        assertTrue(again, "remove = { removeDownload(song.id) }" in again)
        // Removed once the map no longer has the song, and the new download under way once it has it again.
        assertTrue(again, "removed = { withTimeoutOrNull(AGAIN_WAIT_MS) { downloads.first { song.id !in it } } != null }" in again)
        assertTrue(again, "download = { download(song) }" in again)
        assertTrue(again, "underWay = { withTimeoutOrNull(AGAIN_WAIT_MS) { downloads.first { song.id in it } } != null }" in again)
        // No other way to a file: never past Remove download, which proves a file InterTune's before it deletes it.
        for (other in listOf("deleteSong(", "deleteFile(", "removeResource(", ".delete(", "sendRemoveDownload(")) assertFalse(again, other in again)
        // And Remove download is still the one that goes by DownloadOwnership.
        val remove = downloads.substringAfter("fun removeDownload(id: String) {").substringBefore("\n    }\n")
        assertTrue(remove, "deleteSong(id)" in remove)
        val delete = downloads.substringAfter("private fun deleteSong(id: String) {").substringBefore("\n    }\n")
        assertTrue(delete, "val removal = localMgr.deleteFile(id)" in delete)
        assertTrue(delete, "FileRemoval.NOT_OURS" in delete && "R.string.remove_download_not_ours" in delete)
        val folder = File(main, "playback/downloadManager/DirectoryMangerOt.kt").readText()
        assertTrue(folder.substringAfter("fun deleteFile(mediaId: String): FileRemoval {").contains("if (!verdict.mayDelete) {"))
    }

    @Test
    fun `Download again goes in order, and only once the removal is through is the song downloaded again`() = runBlocking {
        val steps = mutableListOf<String>()
        val done = DamagedDownload.again(
            remove = { steps += "remove" },
            removed = { steps += "removed?"; true },
            download = { steps += "download" },
            underWay = { steps += "under way?"; true },
            then = { steps += "play again" },
        )
        assertTrue(done)
        assertEquals(listOf("remove", "removed?", "download", "under way?", "play again"), steps)
    }

    @Test
    fun `a download that stays is never downloaded again over it, nor played again`() = runBlocking {
        val steps = mutableListOf<String>()
        val done = DamagedDownload.again(
            remove = { steps += "remove" },
            removed = { steps += "removed?"; false },
            download = { steps += "download" },
            underWay = { steps += "under way?"; true },
            then = { steps += "play again" },
        )
        assertFalse(done)
        assertEquals(listOf("remove", "removed?"), steps)
    }

    @Test
    fun `the song plays again only once its new download is under way, and only if it is still the one stopped on`() = runBlocking {
        val steps = mutableListOf<String>()
        val done = DamagedDownload.again(
            remove = { steps += "remove" },
            removed = { steps += "removed?"; true },
            download = { steps += "download" },
            underWay = { steps += "under way?"; false },
            then = { steps += "play again" },
        )
        assertTrue(done)
        assertEquals(listOf("remove", "removed?", "download", "under way?"), steps)
        val tap = screen.substringAfter("downloadUtil.downloadAgain(damaged) {").substringBefore("\n                        }\n")
        assertTrue(tap, "if (player.currentMediaItem?.mediaId == damaged.id && player.playerError != null) retry()" in tap)
    }

    @Test
    fun `nothing is removed without the tap`() {
        // Download again is asked in one place in the whole app: the button's tap on the error screen.
        val calls = main.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            Regex("""\.downloadAgain\(""").findAll(file.readText()).map { file.name }
        }.toList()
        assertEquals(listOf("ThumbnailPlaybackError.kt"), calls)
        val call = screen.indexOf("downloadUtil.downloadAgain(damaged)")
        val tap = screen.lastIndexOf("onClick = {", call)
        assertTrue("Download again is not asked in the button's tap", tap > screen.indexOf("        if (isDamagedDownload) {\n"))
        assertTrue(screen.substring(tap, call).contains("askedAgain = true"))
        // Telling the error, the screen's words and the toast, removes nothing.
        val onError = service.substringAfter("override fun onPlayerError(").substringBefore("override fun onPlayWhenReadyChanged(")
        val told = service.substringAfter("fun isDamagedDownload(").substringBefore("\n\n")
        val pure = File(main, "playback/DamagedDownload.kt").readText()
        for ((name, code) in listOf("onPlayerError" to onError, "isDamagedDownload" to told, "DamagedDownload" to pure)) {
            for (removal in listOf("removeDownload(", "downloadAgain(", "deleteFile(", "deleteSong(", "removeResource(", ".delete(")) {
                assertFalse("$name: $removal", removal in code)
            }
        }
        // BadCachedCopy, which throws out copies at the player's errors, still only touches the song cache.
        val badCopy = service.substringAfter("private val badCachedCopy = BadCachedCopy(").substringBefore("\n    )\n")
        assertTrue(badCopy, "playerCache.removeResource(id)" in badCopy)
        assertFalse(badCopy, "downloadCache" in badCopy || "downloadUtil" in badCopy)
    }

    @Test
    fun `the toast says it too, before the raw line`() {
        val onError = service.substringAfter("override fun onPlayerError(").substringBefore("override fun onPlayWhenReadyChanged(")
        assertTrue(onError.contains("isDamagedDownload(failedId, error)"))
        val words = onError.indexOf("getString(R.string.err_download_damaged)")
        assertTrue("no plain sentence for it in the toast", words >= 0)
        assertTrue(words < onError.indexOf("ErrorText.withoutAddresses(\"plr: "))
    }

    @Test
    fun `the words are in English and in French, short, held from translators with the reason`() {
        for (folder in listOf("values", "values-fr")) {
            val text = File("src/main/res/$folder/strings-ot.xml").readText()
            for (name in listOf("err_download_damaged", "download_again")) {
                val at = text.indexOf("<string name=\"$name\" translatable=\"false\">")
                assertTrue("$folder has no $name held from translators", at >= 0)
                // The comment just above the two of them says why.
                val comment = text.substring(text.lastIndexOf("<!--", at), at).substringBefore("-->")
                assertTrue("$folder/$name: no comment saying why it is held: $comment", comment.contains("held from translators", ignoreCase = true))
                val line = text.substring(at).substringAfter(">").substringBefore("</string>").replace("\\'", "'")
                assertFalse("$folder/$name has a dash or a semicolon", "—" in line || "–" in line || ";" in line)
                val sentences = line.split(Regex("""(?<=[.!?])\s+""")).filter { it.isNotBlank() }
                assertTrue("$folder/$name is ${sentences.size} sentences", sentences.size <= 2)
                // The error is the toast's too, on its two lines (ToastLengthTest reads every toast).
                assertTrue("$folder/$name is ${line.length} characters", line.length <= 70)
            }
        }
    }
}

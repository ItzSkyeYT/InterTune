package com.dd3boh.outertune.lyrics

import com.dd3boh.outertune.constants.EnableYouTubeCaptionsKey
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import android.content.Context
import com.zionhuang.innertube.YouTube
import io.ktor.client.plugins.ResponseException

object YouTubeSubtitleLyricsProvider : LyricsProvider {
    override val name = "YouTube Subtitle"
    override fun isEnabled(context: Context) = context.dataStore[EnableYouTubeCaptionsKey] ?: true

    /**
     * The video's captions. "Precondition check failed" (HTTP 400) is all YouTube has said to this request, whatever the
     * song, in every log kept since 13 Oct 2026 (64 of 64): no word about the song. Taken for one, it had "not found"
     * written down for good when none of the sources that have lyrics could be reached.
     */
    override suspend fun getLyrics(query: LyricsQuery): Result<String> {
        if (!query.onYouTube) return Result.failure(LyricsLookup.NoWord("A file on the phone has no captions on YouTube"))
        val captions = YouTube.transcript(query.id)
        val refused = (captions.exceptionOrNull() as? ResponseException)?.response?.status?.value == 400
        return if (refused) Result.failure(LyricsLookup.NoWord("YouTube gave no captions, as it does for every song (HTTP 400)")) else captions
    }
}

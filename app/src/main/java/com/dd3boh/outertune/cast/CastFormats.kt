/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.cast

/** What a receiver said about the types it plays. */
sealed interface FormatSupport {
    /**
     * It said nothing that helps: an FCast v3 receiver, which has no way to say, or a DLNA
     * renderer that lists only `*`. The song goes as it is, and one failure earns one retry as AAC.
     */
    data object Unknown : FormatSupport

    /**
     * It listed the types it takes, lower case and without parameters, and apart from them its
     * audio/L16 entries with the rates and channels they name ([pcm]), which raw audio is sent in.
     */
    data class Listed(val mimeTypes: Set<String>, val pcm: List<PcmOffer> = emptyList()) : FormatSupport
}

/** How one song goes to one receiver. */
sealed interface FormatChoice {
    /** As the app has it: the cached copy, the download, the file, or the stream it would play. */
    data object AsIs : FormatChoice

    /** Fetched again as AAC in MP4 (YouTube's itag 140), because the receiver will not take ours. */
    data object Aac : FormatChoice

    /**
     * Decoded on the phone and sent as raw audio, audio/L16 or WAV, to a renderer that takes
     * neither the song as it is nor AAC; [target] is what it listed of raw audio (PcmFormats.pick).
     */
    data class Pcm(val target: PcmTarget) : FormatChoice {
        override fun toString() = "Pcm"
    }

    /** Nothing this receiver lists can be made from this song. */
    data class Unplayable(val mimeType: String) : FormatChoice
}

/**
 * Opus where the receiver says it plays it, AAC otherwise, and raw audio where it takes neither.
 *
 * YouTube songs usually come as Opus in WebM, which every FCast receiver plays and most DLNA TVs,
 * AV receivers and speakers do not. YouTube also offers the same song as AAC in MP4, so a renderer
 * that lists MP4 and not WebM is sent that, and so is one that names AAC only by its bare names
 * (3 Nov 2026: a Zeppelin Wireless that plays M4A was refused every song). A local file has only
 * itself, so a renderer that does not list its type cannot be sent it as it is.
 *
 * Last comes raw audio, decoded on the phone (4 Nov 2026: a Zeppelin Wireless that lists only
 * audio/L16 and audio/L8). DLNA makes LPCM the one audio format every renderer must take, so this
 * reaches nearly every network speaker, a file on the phone included, at about 1.5 Mbit/s on the
 * Wi-Fi. Only for a renderer that listed it: one that said nothing gets the song as it is.
 */
object CastFormats {
    /** What an AAC fetch is served as. */
    const val AAC_MIME = "audio/mp4"

    /**
     * Types that name the same files. A renderer lists whichever spelling its firmware chose, and
     * a WebM file is Matroska, so a renderer that reads Matroska reads it too.
     */
    private val families: List<Set<String>> = listOf(
        setOf("audio/webm", "video/webm", "audio/x-matroska", "video/x-matroska", "audio/matroska", "video/matroska"),
        setOf("audio/mp4", "audio/x-m4a", "audio/m4a", "audio/x-mp4", "audio/mp4a", "video/mp4"),
        setOf("audio/mpeg", "audio/mp3", "audio/x-mp3", "audio/mpeg3", "audio/x-mpeg", "audio/mpg"),
        setOf("audio/flac", "audio/x-flac"),
        setOf("audio/ogg", "application/ogg", "audio/x-ogg", "audio/vorbis"),
        setOf("audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave"),
        setOf("audio/aac", "audio/aacp", "audio/x-aac", "audio/vnd.dlna.adts"),
        setOf("audio/aiff", "audio/x-aiff"),
    )

    /**
     * AAC under its bare names. Many renderers list only these and still play AAC in MP4, the M4A
     * files they are sold for: a DLNA profile such as AAC_ISO_320 is MP4 under the type audio/aac.
     */
    private val bareAac = setOf("audio/aac", "audio/aacp", "audio/x-aac", "audio/vnd.dlna.adts")

    /** Whether a receiver that listed [listed] is worth our AAC in MP4: it lists MP4, or names AAC its own way. */
    fun takesAac(listed: Set<String>): Boolean = plays(listed, AAC_MIME) || listed.any { it in bareAac }

    /**
     * The receiver's own name for [mimeType], for the track it is told about: some renderers refuse
     * a type they did not list in those words. The type itself where the receiver listed nothing like it.
     */
    fun spelling(listed: Set<String>, mimeType: String): String {
        // Raw audio's rate and channels are part of its type, and it is already in the renderer's words (PcmFormats.pick).
        if (PcmFormats.isL16(mimeType)) return mimeType.trim()
        val type = CastMime.bare(mimeType)
        if (type in listed) return type
        families.firstOrNull { type in it }?.let { family -> listed.firstOrNull { it in family }?.let { return it } }
        if (isAac(type)) listed.firstOrNull { it in bareAac }?.let { return it }
        return type
    }

    /** Whether a receiver that listed [listed] plays files of [mimeType]. */
    fun plays(listed: Set<String>, mimeType: String): Boolean {
        val type = CastMime.bare(mimeType)
        if (type in listed) return true
        val family = families.firstOrNull { type in it } ?: return false
        return listed.any { it in family }
    }

    /**
     * How a song of [mimeType] goes to a receiver with [support]. [canFetchAac] says whether an AAC
     * copy can be had at all: true for a YouTube song, false for a local file. [canDecode] says
     * whether raw audio may be sent (Unreleased.CAST_PCM): the song as it is first, then AAC, and
     * only when the renderer takes neither, raw audio, if it listed any.
     *
     * [refused] is what this receiver has shown it does not play, whatever it said: types it
     * failed and then played the same song as AAC. Its later songs of that type go as AAC
     * straight away rather than each failing first, which on a real receiver can take seconds.
     */
    fun choose(
        support: FormatSupport,
        mimeType: String,
        canFetchAac: Boolean,
        refused: Set<String> = emptySet(),
        canDecode: Boolean = false,
    ): FormatChoice {
        val aacInstead = canFetchAac && !isAac(mimeType) && CastMime.bare(mimeType) in refused
        return when (support) {
            FormatSupport.Unknown -> if (aacInstead) FormatChoice.Aac else FormatChoice.AsIs
            is FormatSupport.Listed -> when {
                aacInstead && takesAac(support.mimeTypes) -> FormatChoice.Aac
                plays(support.mimeTypes, mimeType) -> FormatChoice.AsIs
                isAac(mimeType) && takesAac(support.mimeTypes) -> FormatChoice.AsIs
                canFetchAac && !isAac(mimeType) && takesAac(support.mimeTypes) -> FormatChoice.Aac
                else -> PcmFormats.target(support)?.takeIf { canDecode }?.let { FormatChoice.Pcm(it) } ?: FormatChoice.Unplayable(CastMime.bare(mimeType))
            }
        }
    }

    /**
     * Whether a song the receiver failed to play is worth one more try as AAC: one sent as it is
     * from YouTube, to a receiver that never said what it plays or that takes AAC. A listed type
     * is no promise: a WebM file holds Opus, and a TV that lists Matroska or WebM for its videos
     * may have no Opus decoder (#423, 10 Dec 2026: a TCL TV stopped the same song twice, and no
     * AAC copy shows in its log). One that takes no AAC has nothing to retry with.
     */
    fun retryAsAac(support: FormatSupport, sent: FormatChoice, mimeType: String, canFetchAac: Boolean): Boolean {
        if (sent != FormatChoice.AsIs || !canFetchAac || isAac(mimeType)) return false
        return when (support) {
            FormatSupport.Unknown -> true
            is FormatSupport.Listed -> takesAac(support.mimeTypes)
        }
    }

    private fun isAac(mimeType: String) = plays(setOf(AAC_MIME), mimeType)
}

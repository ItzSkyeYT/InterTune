/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata

/**
 * Whether the cache holds the whole of [key]: its length is known and every byte of it is there.
 * A song skipped partway holds its start and nothing more, and a check over one chunk says yes to
 * it. The same test the Offline tab makes.
 */
fun Cache.holdsWhole(key: String): Boolean {
    val length = ContentMetadata.getContentLength(getContentMetadata(key))
    return length > 0 && isCached(key, 0, length)
}

/**
 * Whether something of [key] is known to be missing: all of it, its start, a piece between two others, or its end where
 * the length is known. What a finished download can be all the same (#496): one taken up partway with another stream
 * ended without its start, and before 0.11 Clear all downloads took the bytes and left the downloads finished. Pieces
 * that follow each other from the start with no length recorded are not called missing: nothing proves it.
 */
fun Cache.missesPart(key: String): Boolean {
    var held = 0L
    for (span in getCachedSpans(key)) {
        if (span.position > held) return true
        held = maxOf(held, span.position + span.length)
    }
    return held == 0L || held < ContentMetadata.getContentLength(getContentMetadata(key))
}

/**
 * Whether [key], a finished download that had [downloaded] bytes as it ended (media3's index keeps the number), has none
 * of them left: taken away since. Before 0.11 Clear all downloads did that, and so did the move into a folder, and both
 * left the download finished. One that failed has something left, or ended with nothing on record either.
 */
fun Cache.emptiedSince(key: String, downloaded: Long): Boolean = downloaded > 0L && getCachedSpans(key).isEmpty()

/**
 * Whether the cache holds the start of [key] but not all of it.
 *
 * Such a copy is only safe to carry on from with the very stream it came from. The cache knows a
 * song by its id alone, so a stream in another format (the quality setting or the network has
 * changed since) was written on from where the copy stops, and the file held two encodings.
 */
fun Cache.holdsPartFromStart(key: String): Boolean =
    getCachedLength(key, 0, 1) > 0 && !holdsWhole(key)

/**
 * Whether a cached part and a stream are the same file, as far as the song's format row can say:
 * the same itag and, where both lengths are known, the same number of bytes.
 *
 * The itag alone was the test, and it was enough while a song's bytes could only come from the
 * song's own id: one id, one itag, one file. A stand-in is another upload under the same itag
 * ([StandIns]), and carried on with it a part would hold the start of one upload and the rest of
 * another. Two uploads of a recording are never the same length to the byte.
 */
fun sameStream(partItag: Int?, partLength: Long?, itag: Int, length: Long): Boolean =
    partItag == itag && (partLength == null || partLength <= 0L || length <= 0L || partLength == length)

/**
 * The same itag and both lengths known and different: surely another file, an upload other than
 * the one the part came from, and not another quality of the same one, which has another itag.
 */
fun anotherUpload(partItag: Int?, partLength: Long?, itag: Int, length: Long): Boolean =
    partItag == itag && partLength != null && partLength > 0L && length > 0L && partLength != length

/**
 * A download taken up partway, judged by the length its own cache recorded as it began ([partLength]: the
 * download cache's content metadata, which media3 writes from the first answer's size; C.LENGTH_UNSET when it
 * never learnt it) against the stream it would be taken up from ([length]). Both known and different: the part
 * is another stream's, another quality or another upload, and finishing it would join two files in one. The
 * song's format row cannot tell, since the player rewrites it whenever it plays the song, at its own quality.
 */
fun partIsAnotherStream(partLength: Long, length: Long): Boolean = partLength > 0L && length > 0L && partLength != length

/**
 * Whether the address a player kept for a song (from an earlier play: StreamAddresses keeps them for
 * hours) may carry on a read past the start of a song it began from a download under way. The player
 * then holds the download's stream, header and index, and the address goes on with it only when it
 * streams the same file, as far as the song's format row ([rowItag], [rowLength], written by the
 * download as it began; null when it cannot be read, which says nothing against it) and the length the
 * download's cache recorded ([downloadLength], C.LENGTH_UNSET when it has none) can tell. With a
 * Download quality of its own the two differ, and the song was two streams joined where the
 * download's part ended.
 */
fun keptAddressGoesOn(rowItag: Int?, rowLength: Long?, downloadLength: Long, itag: Int, length: Long): Boolean =
    (rowItag == null || sameStream(rowItag, rowLength, itag, length)) && !partIsAnotherStream(downloadLength, length)

/** Whether two caches hold the same stream of a song, by the lengths each recorded: both known and equal. */
fun sameRecordedStream(a: Long, b: Long): Boolean = a > 0L && b > 0L && a == b

/**
 * Whether the cache holds [wanted] bytes of [key] from [position], or all that is left of the song
 * when less than that is. isCached asks for the whole range, and a song whole in the cache never
 * holds a whole chunk from inside its last one: a read begun there (a seek near the end, a retry, a
 * resume) was taken for a song the cache did not have, and offline failed as having no network (#179).
 */
fun Cache.holdsFrom(key: String, position: Long, wanted: Long): Boolean {
    if (isCached(key, position, wanted)) return true
    val length = ContentMetadata.getContentLength(getContentMetadata(key))
    if (length <= 0 || position >= length) return false
    val left = length - position
    return left < wanted && isCached(key, position, left)
}

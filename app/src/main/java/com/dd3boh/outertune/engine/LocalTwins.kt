/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * Files on the phone in the engine's graph (the 0.14 engine's local part, Unreleased.NEW_ENGINE, with Similar songs for
 * your files on): a related list that names a YouTube Music song the listener has as a file names the file. The file is
 * a library song, it plays with no network, and the stream of the same song never takes its card; and a file's own list,
 * from the song it was matched to (LocalMatcher), names the listener's other files the same way. So Quick picks can hand
 * out files not played lately from the lists, beside the new YouTube songs the same lists hold.
 *
 * No new source: the edges keep their bits, so the candidate pool tags them as the lists they came from (PoolSources).
 * That the file and its YouTube song are one song is the match's version link (song_version_map), which VersionGroups
 * reads with YouTube's own.
 */
object LocalTwins {
    /** A file ([fileId]) and the YouTube Music song it was matched to. */
    data class Twin(val fileId: String, val youtubeId: String)

    /**
     * Each matched YouTube id's file: one that can play now ([playable]), and of two files matched to one song, the one
     * with the smaller id, so a build is the same build every time.
     */
    fun files(twins: Collection<Twin>, playable: (String) -> Boolean): Map<String, String> {
        val out = HashMap<String, String>()
        for (t in twins) {
            if (!playable(t.fileId)) continue
            val had = out[t.youtubeId]
            if (had == null || t.fileId < had) out[t.youtubeId] = t.fileId
        }
        return out
    }

    /**
     * [edges] with every edge to a YouTube id of [files] pointing at its file, in the same order and with its bits. Where
     * that makes an edge a seed already has, the two are one edge with both lists' bits, as Both merges a pair two
     * sources list (RelatedSql.ENGINE_EDGES_ALL); and a file's own list never names the file itself. Every other edge is
     * left exactly as it was. Nothing to point at: [edges] itself.
     */
    fun apply(edges: List<Edge>, files: Map<String, String>): List<Edge> {
        if (files.isEmpty() || edges.none { it.songId in files }) return edges
        val out = ArrayList<Edge>(edges.size)
        val first = HashMap<String, Int>()
        val pointed = HashSet<String>()
        for (e in edges) {
            val file = files[e.songId]
            val song = file ?: e.songId
            if (file != null && song == e.seedId) continue
            val key = e.seedId + '\u0000' + song
            val at = first[key]
            if (at != null && (file != null || key in pointed)) {
                out[at] = out[at].copy(sources = out[at].sources or e.sources)
                if (file != null) pointed += key
                continue
            }
            if (at == null) first[key] = out.size
            if (file != null) pointed += key
            out += if (file != null) e.copy(songId = file) else e
        }
        return out
    }
}

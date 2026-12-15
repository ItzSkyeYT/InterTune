/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * A report kept on Update (Unreleased.UPDATE_FIRST), to ask after the update whether the problem still happens: the
 * report's text exactly as it would have gone, the version and the time, its kind and its signature (UpdateFirst). The
 * words typed and the way picked are kept already (ReportDraft, ReportWayKey).
 */
data class WaitingReport(
    val text: String,
    val versionName: String,
    val versionCode: Int,
    val at: Long,
    val kind: UpdateFirst.Kind,
    val signature: String,
    /** The version the person went to update to, for the question's words. */
    val newerName: String,
    /** Android refused the update ([UpdateFirst.Refusal]'s name), and what it said: null until then. */
    val refused: String? = null,
    val refusedWhy: String? = null,
    /**
     * Play it again's song: kept only for a playback report whose own log names it already ([UpdateFirst.namesSong]), so
     * it adds nothing the report doesn't hold. Null for any other report.
     */
    val songId: String? = null,
    /** Where that song stopped on its error, in ms: Play it again starts just before it. */
    val atMs: Long? = null,
)

/**
 * The one waiting report, in noBackupFilesDir like UpdaterNote: an update keeps it, and no backup or new phone gets it.
 * Gone once sent, once the person says it's fixed, or after [LASTS_MS]. Nothing here throws.
 */
object WaitingReports {
    const val FILE = "waiting-report.json"
    const val LASTS_MS = 7L * 24 * 60 * 60 * 1000

    fun save(dir: File, report: WaitingReport) {
        runCatching { File(dir, FILE).writeText(encode(report)) }
    }

    /**
     * The report kept, or null. One older than [LASTS_MS] at [now], from the future (a clock set back), or that cannot
     * be read is deleted as it is found.
     */
    fun read(dir: File, now: Long = System.currentTimeMillis()): WaitingReport? {
        val file = File(dir, FILE)
        if (!file.exists()) return null
        val report = runCatching { decode(file.readText()) }.getOrNull()
        if (report == null || now - report.at > LASTS_MS || report.at - now > LASTS_MS) {
            forget(dir)
            return null
        }
        return report
    }

    /** Sent, or fixed: the file goes, and nothing is sent for it. */
    fun forget(dir: File) {
        runCatching { File(dir, FILE).delete() }
    }

    /**
     * Android refused the update the report was kept for: noted on the report kept by this version ([runningCode]),
     * so Report a problem says why and offers Send anyway with the reason. Nothing without such a report.
     */
    fun noteRefused(dir: File, refusal: UpdateFirst.Refusal, message: String?, runningCode: Int, now: Long = System.currentTimeMillis()) {
        val kept = read(dir, now)?.takeIf { it.versionCode == runningCode } ?: return
        save(dir, kept.copy(refused = refusal.name, refusedWhy = message?.take(200)))
    }

    /** Whether the question is asked: the report was saved by an older version than the one running. */
    fun askNow(report: WaitingReport?, runningCode: Int): Boolean = report != null && report.versionCode < runningCode

    fun save(context: Context, report: WaitingReport) = save(context.noBackupFilesDir, report)
    fun read(context: Context): WaitingReport? = runCatching { read(context.noBackupFilesDir) }.getOrNull()
    fun forget(context: Context) = forget(context.noBackupFilesDir)
    fun noteRefused(context: Context, refusal: UpdateFirst.Refusal, message: String?, runningCode: Int) =
        runCatching { noteRefused(context.noBackupFilesDir, refusal, message, runningCode) }

    internal fun encode(r: WaitingReport): String = buildJsonObject {
        put("text", r.text)
        put("versionName", r.versionName)
        put("versionCode", r.versionCode)
        put("at", r.at)
        put("kind", r.kind.name)
        put("signature", r.signature)
        put("newerName", r.newerName)
        r.refused?.let { put("refused", it) }
        r.refusedWhy?.let { put("refusedWhy", it) }
        r.songId?.let { put("songId", it) }
        r.atMs?.let { put("atMs", it) }
    }.toString()

    internal fun decode(json: String): WaitingReport {
        val o = Json.parseToJsonElement(json).jsonObject
        return WaitingReport(
            text = o.getValue("text").jsonPrimitive.content,
            versionName = o.getValue("versionName").jsonPrimitive.content,
            versionCode = o.getValue("versionCode").jsonPrimitive.int,
            at = o.getValue("at").jsonPrimitive.long,
            kind = UpdateFirst.Kind.valueOf(o.getValue("kind").jsonPrimitive.content),
            signature = o.getValue("signature").jsonPrimitive.content,
            newerName = o.getValue("newerName").jsonPrimitive.content,
            refused = o["refused"]?.jsonPrimitive?.contentOrNull,
            refusedWhy = o["refusedWhy"]?.jsonPrimitive?.contentOrNull,
            songId = o["songId"]?.jsonPrimitive?.contentOrNull,
            atMs = o["atMs"]?.jsonPrimitive?.longOrNull,
        )
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

/**
 * Update first (Unreleased.UPDATE_FIRST, experiments/night-1212/DESIGN.md part (a)): with a newer version out, Report a
 * problem and the crash page say so on top, offer Update, and keep Send anyway one tap away under it. A report sent
 * without updating says so on its first line, and an F-Droid copy says its store may not have the version yet (his
 * answers of 11 Dec 2026). Kept apart from the pages so the rules are tested without a phone.
 */
object UpdateFirst {
    /** What a report is about, for the question after the update (WaitingReport). */
    enum class Kind { CRASH, PLAYBACK, OTHER }

    /**
     * Whether this build asks to update first: InterTune's own builds (not a fork), as released, and the debug app,
     * where a fake update (FAKE_UPDATE_FILE) stands in for a newer version. Not the Preview or the Tester app, whose
     * versions run ahead of the newest release.
     */
    fun ownBuild(buildType: String, official: Boolean): Boolean =
        official && (buildType == "release" || buildType == "debug")

    /**
     * The newest version known: the highest of [known] (the one the page asked intertune.app for as it opened, and the
     * one the update check stored), as a code and its name, when it is newer than [running]. A version the person skipped
     * still counts: the report may be about something it fixed.
     */
    fun newer(known: List<Pair<Int, String>?>, running: Int): Pair<Int, String>? =
        known.filterNotNull().filter { it.first > running && it.second.isNotBlank() }.maxByOrNull { it.first }

    /** The tags whose warnings mean the problem is the update itself: then updating first is no answer. */
    private val UPDATE_TAGS = setOf("UpdateInstaller", "UpdateChecker", "UpdatePrompt")

    /** Whether the report is about the update: its fault is the updater's, or the crash's trace goes through it. */
    fun aboutUpdate(faultTag: String?, report: String): Boolean =
        faultTag in UPDATE_TAGS || report.lineSequence().take(12).any { line -> UPDATE_TAGS.any { "outertune.utils.$it" in line } }

    /** Whether the page puts the update card on top. */
    fun showCard(flag: Boolean, ownBuild: Boolean, newer: Pair<Int, String>?, aboutUpdate: Boolean): Boolean =
        flag && ownBuild && newer != null && !aboutUpdate

    /** The first line of a report sent with the card up: it was not updated first, and why. */
    fun notUpdatedLine(newerName: String, fromFdroid: Boolean): String =
        if (fromFdroid) "Not updated: $newerName is out, and F-Droid may not have it yet (installed from F-Droid)."
        else "Not updated: $newerName is out, and this was sent without updating (Send anyway)."

    /** [report] with [line] on top, once. */
    fun marked(report: String, line: String): String =
        if (report.startsWith(line)) report else "$line\n$report"

    /** The first line of a report filed from the new version, after the person said it still happens. */
    fun stillHappensLine(from: String, to: String): String = "Still happens after updating from $from to $to."

    /** Between the new report and the one saved before the update. */
    fun oldReportHeader(from: String): String = "The report from $from, saved before updating:"

    /** The report filed after the update: the line, the new report, and the old one under it. */
    fun afterUpdate(newReport: String, oldReport: String, from: String, to: String): String =
        "${stillHappensLine(from, to)}\n${newReport.trimEnd()}\n\n${oldReportHeader(from)}\n${oldReport.trimEnd()}"

    /** Numbers, hex and ids in a line: they differ from one run to the next. */
    private val NUMBERS = Regex("""0x[0-9a-fA-F]+|[0-9a-fA-F]{8,}|\d+""")

    /** Classes whose names stay the same in every release: R8 renames the app's own. */
    private val PLATFORM = listOf("android.", "androidx.", "java.", "javax.", "kotlin.", "kotlinx.", "dalvik.", "libcore.")

    /** A step of the trail: "opened album", the last one names the screen. */
    private val OPENED = Regex("""\bopened ([A-Za-z_][\w-]*)""")

    /**
     * What tells one problem from another across versions, for the question after the update. A crash: the exception's
     * class when it is Android's, Java's or Kotlin's (R8 renames ours in every release), the rest of its first line with
     * numbers and ids taken out, and the last screen the trail names. Anything else: its first line of [firstLine] the same way.
     */
    fun signature(kind: Kind, report: String, firstLine: String? = null): String {
        val line = when (kind) {
            Kind.CRASH -> report.substringAfter("\n\n").lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            else -> firstLine.orEmpty()
        }.trim()
        val head = line.substringBefore(':').trim()
        val rest = line.substringAfter(':', "").trim()
        val cls = if (kind == Kind.CRASH) {
            if (PLATFORM.any { head.startsWith(it) }) head else "app"
        } else head
        val screen = OPENED.findAll(report).lastOrNull()?.groupValues?.get(1).orEmpty()
        return listOf(kind.name, cls, rest.replace(NUMBERS, "#"), screen).joinToString("|")
    }
}

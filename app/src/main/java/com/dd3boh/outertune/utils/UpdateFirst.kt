/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.pm.PackageInstaller

/**
 * Update first (Unreleased.UPDATE_FIRST, experiments/night-1212/DESIGN.md part (a)): with a newer version out, Report a
 * problem and the crash page say so on top, offer Update, and keep Send anyway one tap away under it. A report sent
 * without updating says so on its first line, and an F-Droid copy says its store may not have the version yet (Mel's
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

    /**
     * Why Android did not install the update: the phone blocked it (Auto Blocker, a setting), this copy is signed
     * otherwise than the new version, the new version needs a newer Android, or another reason Android gave.
     */
    enum class Refusal { BLOCKED, SIGNATURE, ANDROID, OTHER }

    /** The refusal in Android's [status] (PackageInstaller's) and its [message]. */
    fun refusalOf(status: Int, message: String?): Refusal {
        val words = message.orEmpty()
        return when {
            status == PackageInstaller.STATUS_FAILURE_BLOCKED -> Refusal.BLOCKED
            "UPDATE_INCOMPATIBLE" in words || "signature" in words.lowercase() -> Refusal.SIGNATURE
            "OLDER_SDK" in words || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> Refusal.ANDROID
            status == PackageInstaller.STATUS_FAILURE_CONFLICT && words.isBlank() -> Refusal.SIGNATURE
            else -> Refusal.OTHER
        }
    }

    /** The first line of a report sent after Android refused the update, with Android's own words when it gave some. */
    fun refusedLine(newerName: String, refusal: Refusal, message: String?): String {
        val why = when (refusal) {
            Refusal.BLOCKED -> "the phone blocked the install (Auto Blocker or a setting)"
            Refusal.SIGNATURE -> "this copy is not signed like the new one"
            Refusal.ANDROID -> "the new version needs a newer Android"
            Refusal.OTHER -> "Android refused the install"
        }
        val said = message?.trim()?.takeIf { it.isNotEmpty() }?.let { ": ${it.take(200)}" }.orEmpty()
        return "Not updated: $newerName is out, and $why$said."
    }

    /** The report sent after a refused update: marked with the reason, and the report kept on Update under it. */
    fun refusedReport(newReport: String, oldReport: String, from: String, line: String): String =
        "${marked(newReport.trimEnd(), line)}\n\n${oldReportHeader(from)}\n${oldReport.trimEnd()}"

    /** The first line of a report filed from the new version, after the person said it still happens. */
    fun stillHappensLine(from: String, to: String): String = "Still happens after updating from $from to $to."

    /** Between the new report and the one saved before the update. */
    fun oldReportHeader(from: String): String = "The report from $from, saved before updating:"

    /** The report filed after the update: the line, the new report, and the old one under it. */
    fun afterUpdate(newReport: String, oldReport: String, from: String, to: String): String =
        "${stillHappensLine(from, to)}\n${newReport.trimEnd()}\n\n${oldReportHeader(from)}\n${oldReport.trimEnd()}"

    /** Numbers, hex and ids in a line: they differ from one run to the next. */
    private val NUMBERS = Regex("""0x[0-9a-fA-F]+|[0-9a-fA-F]{8,}|\d+""")

    /**
     * A song's, a playlist's or a channel's id: eleven characters or more, letters with a digit among them. The same crash
     * on another song names another id, and is still the same crash.
     */
    private val IDS = Regex("""(?<![\w-])(?=[\w-]*\d)(?=[\w-]*[A-Za-z])[\w-]{11,}(?![\w-])""")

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
        return listOf(kind.name, cls, rest.replace(IDS, "#").replace(NUMBERS, "#"), screen).joinToString("|")
    }

    /**
     * Whether [crash], a crash after the update, is the one [kept] before it: kept as a crash by an older version than the
     * one running ([runningCode]), with the same signature. Both signatures are taken now from the two texts, never the one
     * stored, so the rule may change from one version to the next and still find the same crash. The same: the crash page
     * says so and sends both in one report. Not the same: the page is as it always was.
     */
    fun sameCrash(kept: WaitingReport?, crash: String?, runningCode: Int): Boolean =
        kept != null && crash != null && kept.kind == Kind.CRASH && WaitingReports.askNow(kept, runningCode) &&
            signature(Kind.CRASH, kept.text) == signature(Kind.CRASH, crash)

    /**
     * A player error as a playback report keeps it, and as Play it again compares it: the error code's name and the HTTP
     * status when it was one ("the same error code and HTTP status").
     */
    fun playbackSignature(code: String, httpStatus: Int?): String = "${Kind.PLAYBACK.name}|$code|${httpStatus ?: "-"}"

    /** Whether [text] names the song [songId] already, as a word of its own: a report's log names the songs it played. */
    fun namesSong(text: String, songId: String): Boolean =
        songId.isNotBlank() && Regex("""(?<![\w-])${Regex.escape(songId)}(?![\w-])""").containsMatchIn(text)

    /**
     * Whether Play it again can check [report]: a playback report whose own log names its song already, so that nothing
     * new is kept for it (WaitingReport.songId).
     */
    fun replayable(report: WaitingReport): Boolean =
        report.kind == Kind.PLAYBACK && report.songId != null && namesSong(report.text, report.songId)

    /** How Home's card checks a kept report after the update. */
    sealed interface Check {
        /** The question alone: Yes, send it, or No, it's fixed. A crash too, which the crash page also checks by itself. */
        data object Ask : Check

        /** Play it again: the song from just before where it failed (PlayItAgain). */
        data object PlayAgain : Check

        /** Show me: back to [where] it happened, and a bar asks "Still happening?". */
        data class ShowMe(val where: Where) : Check
    }

    /**
     * A crash is asked about (and checked by itself on the crash page), a playback report whose log names its song is played
     * again, one that names none shows the player, and anything else goes back to the screen its steps name, or is asked.
     */
    fun checkFor(report: WaitingReport): Check = when {
        report.kind == Kind.CRASH -> Check.Ask
        replayable(report) -> Check.PlayAgain
        report.kind == Kind.PLAYBACK -> Check.ShowMe(Where.Player)
        else -> showMe(problemScreen(report.text))?.let { Check.ShowMe(it) } ?: Check.Ask
    }

    /** Where Show me goes. */
    sealed interface Where {
        /** A page that needs no id, by its route in the app's navigation: Home, Library and its tabs, Search, a settings page. */
        data class Screen(val route: String) : Where

        /** The player, for a playback report whose log names no song to play again. */
        data object Player : Where

        /** A page that needs an id, which was never kept: only named. */
        data class Named(val page: Page) : Where
    }

    enum class Page { ALBUM, ARTIST, PLAYLIST }

    /** The pages that need no id, gone back to by their route alone; a settings page is one too ("settings/..."). */
    internal val SHOW_ME_ROUTES = setOf("home", "library", "songs", "folders", "artists", "albums", "playlists", "search", "history", "stats", "mood_and_genres")

    private val PLAYLISTS = setOf("online_playlist", "local_playlist", "auto_playlist")

    /** The way to Report a problem in About: the last screens before a report made from there, never where it happened. */
    private val WAY_TO_REPORT = setOf("settings", "settings/about")

    /** A step that opened a screen, as a report shows the steps ([ReportTrail.view]): "-1:02 opened album". */
    private val STEP_OPENED = Regex("""^[-+]?\d+:\d\d opened ([a-z][a-z_/]*)$""")

    /**
     * The screen a report's problem happened on, from its steps ([ReportTrail]): the last one opened before the fault, or
     * before the report when no fault was found, the way to Report a problem in About left out. Null for a report without
     * steps (an earlier run's has none) or without a screen among them.
     */
    fun problemScreen(report: String): String? {
        val lines = report.lines()
        val header = lines.indexOfFirst { it.startsWith(ReportTrail.HEADER_START) }
        if (header < 0) return null
        val steps = lines.drop(header + 1).takeWhile { it.isNotBlank() }
        val mark = steps.indexOfFirst { it.endsWith(">>> here") || it.endsWith(">>> now") }
        val screens = (if (mark < 0) steps else steps.take(mark)).mapNotNull { STEP_OPENED.matchEntire(it.trim())?.groupValues?.get(1) }
        val atFault = mark >= 0 && steps[mark].endsWith(">>> here")
        return (if (atFault) screens else screens.dropLastWhile { it in WAY_TO_REPORT }).lastOrNull()
    }

    /** Where Show me goes for [screen] ([problemScreen]): back there when it needs no id, only named when it does, or none. */
    fun showMe(screen: String?): Where? = when {
        screen == null -> null
        screen in SHOW_ME_ROUTES || screen == "settings" || screen.startsWith("settings/") -> Where.Screen(screen)
        screen == "album" -> Where.Named(Page.ALBUM)
        screen == "artist" || screen.startsWith("artist/") -> Where.Named(Page.ARTIST)
        screen in PLAYLISTS -> Where.Named(Page.PLAYLIST)
        else -> null
    }
}

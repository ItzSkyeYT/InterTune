/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.work.ExistingPeriodicWorkPolicy
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Names backup files and the temporary files they are written as, decides which old ones to
 * remove, whether a listing of the folder can be trusted, whether a run should write at all, and
 * whether the schedule is kept or replaced. Nothing in here needs a device, so it is tested.
 *
 * The name is the one the manual Backup entry has produced since the beginning, with [MARK] at its
 * end, which is what tells the two apart. Restore does not go by it: it reads whatever zip its
 * picker hands it. The timestamp is part of the name rather than read from the file system
 * because a folder chosen through the document picker does not promise reliable modification
 * times, and because a file copied elsewhere and back should still count as the age it says it is.
 */
object AutoBackupPolicy {
    private val stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
    private const val PARTIAL = ".partial"
    private const val INTERVAL_TAG = "auto_backup_interval_hours="

    /**
     * In the name of every backup the automatic one makes since 22 Dec 2026, and in no other. Up to 0.13.6 it named its
     * files as the manual Backup does, so Keep took a backup made by hand into the same folder for one of its own and
     * deleted it after a few more. What has no mark can be either, from then or from today, and stays.
     */
    private const val MARK = "_auto"

    /**
     * App name, database version, fourteen digit timestamp. The name is anchored to the app doing
     * the pruning, taken literally, because this shape is inherited from OuterTune and shared with
     * the debug build: a folder holding their files too must never have them counted or removed.
     *
     * Made by hand or, with the [MARK], by itself. Optionally followed by " (1)", " (2)" and so on,
     * which is what Android's own storage provider does to a name that is already taken instead of
     * refusing the file. Only that exact shape: a space, a number in brackets, nothing else.
     */
    private fun pattern(appName: String): Regex =
        Regex("^" + Regex.escape(appName) + """_(\d+)_(\d{14})(?:$MARK)?(?: \(\d+\))?\.backup$""")

    fun fileName(appName: String, dbVersion: Int, time: LocalDateTime): String =
        "${appName}_${dbVersion}_${time.format(stamp)}$MARK.backup"

    /** Only files written under [appName]: anything else in the folder is the user's and is never touched. */
    fun isBackup(appName: String, name: String): Boolean = pattern(appName).matches(name)

    /**
     * What a backup called [name] is written as until it is whole, then renamed from. It is not a
     * backup's name, so a half-written file is never counted towards Keep, even when the app is
     * killed mid-write and the file stays behind. It does not keep the file out of Restore, whose
     * picker asks only for application/octet-stream and reads any zip, whatever its name.
     */
    fun partialName(name: String): String = "$name$PARTIAL"

    /** A [partialName] of this app's, with the " (1)" Android's provider puts before the last dot. */
    private fun partialPattern(appName: String): Regex =
        Regex("^" + Regex.escape(appName) + """_(\d+)_(\d{14})(?:$MARK)?\.backup(?: \(\d+\))?""" + Regex.escape(PARTIAL) + "$")

    /**
     * Half-written backups under [appName] taken to be left over: what a run killed mid-write
     * leaves behind. Nobody else's are ever returned.
     *
     * In this process pruning never meets a write in progress, whatever its age, because the two
     * both hold AutoBackup.folderLock. The hour is for anything else writing under this app's
     * name, such as the app on another device syncing the same folder: only those started over an
     * hour before [now] by the time in their name are returned, since a write takes seconds. That
     * only holds within one time zone and away from a clock change. The name carries local
     * wall-clock time, so a write from a device in a zone behind this one, or one started just
     * before the clocks went forward, looks older than it is and can be taken for a leftover while
     * it is still being written.
     */
    fun leftoverPartials(appName: String, names: List<String>, now: LocalDateTime): List<String> {
        val ours = partialPattern(appName)
        // Same length digits, so comparing the text is comparing the time.
        val cutoff = now.minusHours(1).format(stamp)
        return names.filter { name -> ours.matchEntire(name)?.let { it.groupValues[2] < cutoff } == true }
    }

    /**
     * The automatic backups written under [appName] to delete so that at most [keep] of them remain,
     * oldest first by the time in the name. Only by the exact name the automatic backup gives: one
     * without the [MARK] can be somebody's own, and so can a numbered copy, which is what a file
     * manager makes of a backup somebody wants to keep. Those are neither counted nor deleted.
     *
     * Asking to keep none is refused and treated as one: a pruning step that could delete the file
     * it has just written would turn "back up automatically" into "delete my backups".
     */
    fun toDelete(appName: String, names: List<String>, keep: Int): List<String> {
        val automatic = Regex("^" + Regex.escape(appName) + """_\d+_(\d{14})$MARK\.backup$""")
        // Same length digits, so sorting the text is sorting the time.
        return names.mapNotNull { automatic.matchEntire(it) }
            .sortedBy { it.groupValues[1] }
            .dropLast(keep.coerceAtLeast(1))
            .map { it.value }
    }

    /**
     * What a Keep change the user agreed to deletes: what [toDelete] picks now, but only those of
     * them in [confirmed], the ones counted when they were asked. The folder can change in between,
     * and a backup written meanwhile puts one more over the line; that one waits for the next
     * backup's pruning rather than going without a word.
     */
    fun confirmedToDelete(appName: String, names: List<String>, keep: Int, confirmed: Set<String>): List<String> =
        toDelete(appName, names, keep).filter { it in confirmed }

    /**
     * Why a listing of the backup folder is not the whole folder, or null when it is. [loading]
     * and [error] are what the provider put in the listing cursor's extras under
     * DocumentsContract.EXTRA_LOADING and EXTRA_ERROR.
     *
     * A cloud provider such as Drive answers at once with what it has so far and says it is still
     * loading the rest, or, offline, answers with nothing, or with what it last saw, and an error.
     * Taken as the folder, either one can look like fewer backups than there are. The Keep check
     * then finds nothing to delete and saves a lower Keep without asking, and the next backup that
     * sees the whole folder deletes what nobody was told about. So both count as a folder that
     * could not be listed. Any error does, even an empty one, since a provider only sets it when
     * something went wrong.
     */
    fun incompleteListing(loading: Boolean, error: String?): String? = when {
        error != null -> "the provider reported an error" + if (error.isBlank()) "" else ": $error"
        loading -> "the provider is still loading it"
        else -> null
    }

    /** What letting go of the Keep slider at a new value does. */
    sealed interface KeepChange {
        /** The new value is saved and nothing is deleted now. */
        data object Save : KeepChange

        /** Ask before deleting [doomed], which is what the new value deletes from the folder as it is. */
        data class AskCount(val doomed: List<String>) : KeepChange

        /** Ask without a count: the folder could not be read, so nothing was counted. */
        data object AskUnknown : KeepChange
    }

    /**
     * What a Keep change from [oldKeep] to [newKeep] does. [count] is what AutoBackup.wouldDelete
     * finds in the folder at [newKeep], null when the folder could not be listed. It is only asked
     * for when the answer depends on it.
     *
     * Raising Keep, or leaving it, saves, without asking and without deleting anything at that
     * moment, whatever the folder holds and whether or not it can be read. The next backup prunes
     * to the saved Keep as it always has.
     *
     * Lowering it is the only change that deletes at once, and only after asking: with the number
     * when there are backups to lose, and without one when the folder could not be read (provider
     * offline, card removed, grant lost). That is not the same as nothing to lose, because the next
     * backup that reaches the folder deletes down to the new Keep. With nothing to lose it saves.
     *
     * Inline so that [count], which lists the folder, can suspend.
     */
    inline fun keepChange(oldKeep: Int, newKeep: Int, count: () -> List<String>?): KeepChange {
        if (newKeep >= oldKeep) return KeepChange.Save
        val doomed = count() ?: return KeepChange.AskUnknown
        return if (doomed.isEmpty()) KeepChange.Save else KeepChange.AskCount(doomed)
    }

    /**
     * Whether a run should write nothing, because the backup it is for has already been made.
     *
     * A scheduled run ([manual] false) is for one backup per interval. It writes nothing when the
     * last backup is younger than three quarters of [intervalHours]. WorkManager never starts a
     * period early, so a run that is due is always a whole interval after the last one and is never
     * caught by this; what is caught is a second start of the same period, which does happen: every
     * app launch used to force one, and WorkManager restarts a run it has stopped even when that run
     * went on to finish its file. The quarter is slack for a clock that was nudged, since skipping a
     * real run costs a whole extra interval without a backup. A last backup in the future means the
     * clock was moved back, and waiting for it to catch up could be months, so it counts as old.
     *
     * Back up now ([manual] true), which is also how a new folder gets its first backup
     * (AutoBackup.backUpToNewFolder), is for one backup in [folder] made after it was asked for at
     * [requestedAt]. It writes unless one that started at or after that moment has already
     * succeeded in [folder]. That happens when WorkManager starts the same request a second time,
     * and when a Back up now queued ahead of a new folder's backup wrote into the new folder. The
     * time alone is not enough: a Back up now that read the settings just before the folder
     * changed takes its start time only after checking that folder, which can be after the new
     * folder's backup was asked for, and it writes into the old folder. A request with no time on
     * it, from before this was recorded, always writes, and so does one when the last backup has
     * no folder on record.
     *
     * [lastBackupAt] is when the last successful backup started, 0 for never, and
     * [lastBackupFolder] the folder it went to, empty when none is on record. Scheduled runs go by
     * the interval alone and do not look at the folders.
     */
    fun shouldSkip(
        manual: Boolean,
        requestedAt: Long,
        lastBackupAt: Long,
        now: Long,
        intervalHours: Int,
        folder: String,
        lastBackupFolder: String,
    ): Boolean {
        if (lastBackupAt <= 0L) return false
        if (manual) {
            return requestedAt > 0L && lastBackupAt >= requestedAt &&
                lastBackupFolder.isNotEmpty() && lastBackupFolder == folder
        }
        val age = now - lastBackupAt
        if (age < 0L) return false
        val interval = TimeUnit.HOURS.toMillis(intervalHours.coerceAtLeast(1).toLong())
        return age < interval / 4 * 3
    }

    /**
     * Whether a change in Settings should make one backup in [folder] at once
     * (AutoBackup.backUpToNewFolder) instead of leaving it to the schedule. [wasOn] and [on] are
     * the switch before and after, [setFolder] the folder set before, and [lastBackupFolder] the
     * one the last recorded backup went to, empty when none is on record.
     *
     * Picking another folder while automatic backups are on: the schedule keeps its own time, so
     * the new folder would otherwise sit empty until the next backup is due, which can be a week
     * or a year away.
     *
     * Turning them on, with the switch or by picking the folder the switch asked for, when the last
     * backup went to another folder or none is on record. Turning on makes a new schedule whose
     * first run is due at once, but that run skips when the last backup is recent (shouldSkip),
     * wherever it went, so a folder it never reached stayed empty for a whole interval. When the
     * last backup did go to [folder], that run, or the backup already there, covers it. A backup
     * from before the folder was recorded counts as none on record, which costs at most one backup
     * more.
     *
     * When this and the schedule's first run both start, whichever takes the folder second
     * normally finds the other's backup and skips (shouldSkip), so the folder gets one backup, not
     * two. Normally, because the schedule's run only counts as that backup for this one when it
     * started writing after this one was asked for, which it almost always does, since WorkManager
     * has to start it first.
     */
    fun backUpAtOnce(wasOn: Boolean, on: Boolean, folder: String, setFolder: String, lastBackupFolder: String): Boolean {
        if (!on || folder.isBlank()) return false
        return if (wasOn) folder != setFolder else folder != lastBackupFolder
    }

    /**
     * The interval in hours to schedule automatic backups at, or null for no schedule: the switch
     * is off, or there is no folder to write to. [on], [folder] and [hours] are what the settings
     * hold, null where nothing has been saved.
     */
    fun scheduledHours(on: Boolean?, folder: String?, hours: Int?): Int? {
        if (on != true || folder.isNullOrBlank()) return null
        return (hours ?: AutoBackup.DEFAULT_INTERVAL_HOURS).coerceAtLeast(1)
    }

    /**
     * The tag the periodic schedule carries, saying which interval it was made for. WorkManager
     * 2.8.1 has no other way to ask (WorkInfo only gained the period in 2.9). It is stored with the
     * schedule in WorkManager's database, so changing its format replaces every schedule once.
     */
    fun intervalTag(hours: Int): String = "$INTERVAL_TAG$hours"

    /** The interval [intervalTag] put among [tags], or null when it is not there. */
    fun taggedInterval(tags: Collection<String>): Int? =
        tags.firstNotNullOfOrNull { tag ->
            if (tag.startsWith(INTERVAL_TAG)) tag.removePrefix(INTERVAL_TAG).toIntOrNull() else null
        }

    /**
     * How AutoBackup.schedule enqueues the schedule for an interval of [hours], given the tags of
     * the one there now ([scheduledTags], null when there is none).
     *
     * KEEP when the one there was made for [hours], which on almost every launch it was. Replacing
     * it (UPDATE) makes a run due at once in WorkManager 2.8.1, whatever the interval, and doing
     * that on every launch was a backup at every launch. KEEP also when there is none, where it
     * simply enqueues.
     *
     * UPDATE when it was made for another interval, or does not say (scheduled before the tag), so
     * that the schedule follows the settings, which are what the user sees. Restore is why: it
     * writes the backup's settings and restarts the app, and the schedule from before goes on at
     * the old interval while Settings shows the restored one. The launch after the restart puts
     * that right, as it would any other way the two came apart. The run a replace starts at once
     * still goes through shouldSkip.
     */
    fun schedulePolicy(scheduledTags: Collection<String>?, hours: Int): ExistingPeriodicWorkPolicy =
        if (scheduledTags == null || taggedInterval(scheduledTags) == hours) ExistingPeriodicWorkPolicy.KEEP
        else ExistingPeriodicWorkPolicy.UPDATE
}

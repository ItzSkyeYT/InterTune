/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.together.JoinOffer
import kotlin.math.abs

/** A song as the presence shows it, taken from the player's item by DiscordPresence. */
data class PresenceSong(
    val id: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    /** Its cover, an https address: a YouTube song's thumbnail at [PresencePlan.COVER_PX]. Null for the person's own files. */
    val cover: String?,
    /**
     * Its share page (ShareLinks.song, intertune.app/s/v/<id>), behind the Open in InterTune button: the app where it is
     * installed, the page where it isn't. Null for the person's own files, which have no YouTube id.
     */
    val page: String?,
    /** A file of the person's own: the logo stands for its cover, and nothing of it leads anywhere. */
    val local: Boolean,
    /** Its length as the library knows it, in ms, for when the player does not know it yet; 0 when nobody does. */
    val knownLengthMs: Long,
    /**
     * A podcast episode (Unreleased.PODCASTS), which is sent to nobody, as Last.fm and ListenBrainz hear nothing of one:
     * nothing shows while it plays.
     */
    val episode: Boolean = false,
)

/** The player's state, as Media3's Player names them. */
enum class PlayState { IDLE, BUFFERING, READY, ENDED }

/** What the player is doing, read on the main thread. */
data class PlayerSnapshot(
    /** The song it is on; null with an empty queue. */
    val song: PresenceSong?,
    /** Play when ready: the person means it to play, while it buffers too. */
    val meansToPlay: Boolean,
    val state: PlayState,
    val positionMs: Long,
    /** The player's length of the song in ms; 0 or less while it does not know it. */
    val durationMs: Long,
    val speed: Float,
    /** When it was read, by the wall clock in ms, which the time bar on Discord goes by. */
    val readAt: Long,
    /** When it stopped [going], by the plan's clock; null while it goes. */
    val pausedAt: Long?,
    /**
     * Android holds the music back though the player means to play it: a call has the sound (the audio focus lost for a
     * while), as Media3's playback suppression says. To Discord that is a pause, or a call of an hour showed the song
     * playing all through it.
     */
    val held: Boolean = false,
) {
    /** The person means the music to play now, buffering included: not paused, and not held back by a call. */
    val going: Boolean get() = meansToPlay && !held
}

/** The switch, whether a sign-in is kept, and Pause listen history; [hidePaused], Hide it while paused. */
data class PresenceSettings(val on: Boolean, val signedIn: Boolean, val historyPaused: Boolean, val hidePaused: Boolean = false) {
    /** What plays goes by the sign-in's line. */
    val wanted: Boolean get() = on && signedIn && !historyPaused
}

/** A button others see under the activity, and where it leads. */
data class PresenceButton(val label: String, val url: String) {
    /** Its text never shows the address: whoever has a door's link can ask there (DoorLink). */
    override fun toString(): String = "PresenceButton(label=$label)"
}

/** The words of the buttons others see, in the app's language. */
data class PresenceLabels(
    /** Behind it, the door where others ask to listen with the person (JoinOffer). */
    val listenTogether: String,
    /** The same once there are others in the room: %d of them, so that whoever joins can see (his word of 14 Dec 2026). */
    val listenTogetherWith: String,
    /** Behind it, the song's share page. */
    val openInApp: String,
    /** What the pause sign in the corner says when pointed at; with no application, it goes before the artists instead. */
    val paused: String = "Paused",
)

/**
 * One activity as it goes to Discord, inside Discord's limits already, whichever way it goes: GatewayFrames.presence writes
 * it for the sign-in's line, AddonWire.encode for the add-on.
 */
data class PresenceActivity(
    /** The song's title: what the member list shows. */
    val details: String?,
    /** Its artists. */
    val state: String?,
    /** The time bar: when the song started and when it ends, by the wall clock in ms. */
    val start: Long?,
    val end: Long?,
    /**
     * The cover, or the logo's name: the key Discord gave for it on the sign-in's line, its own https address for the
     * add-on. None without an application.
     */
    val largeImage: String?,
    /** The album, shown over the cover. */
    val largeText: String?,
    /**
     * InterTune's logo in the corner of the cover, as Spotify's is on its covers (his "Can we add icons to the discord RPC",
     * 16 Dec 2026): only over a song's own cover, never over the logo itself. The art asset's key, as [largeImage]'s logo.
     */
    val smallImage: String? = null,
    /** What the corner's logo says when pointed at. */
    val smallText: String? = null,
    /** [PresencePlan.MAX_BUTTONS] at most, Listen together first; none without an application. */
    val buttons: List<PresenceButton>,
    /** InterTune's application, on the sign-in's line; null for the add-on, which names its own. */
    val applicationId: String?,
) {
    /**
     * Whether [other] shows the same: the same words, picture and buttons, and a time bar no more than
     * [PresencePlan.SAME_TIMES_MS] apart, which a second of buffering moves and nobody would see.
     */
    fun same(other: PresenceActivity?): Boolean {
        if (other == null) return false
        return copy(start = null, end = null) == other.copy(start = null, end = null) &&
            near(start, other.start) && near(end, other.end)
    }

    private fun near(a: Long?, b: Long?): Boolean = if (a == null || b == null) a == b else abs(a - b) <= PresencePlan.SAME_TIMES_MS
}

/** What the presence should be now. */
sealed interface Plan {
    /** This activity shows. */
    data class Show(val activity: PresenceActivity) : Plan

    /** What shows stays as it is until [until] (a pause, for a while): then ask again. */
    data class Hold(val until: Long) : Plan

    /** Nothing shows; the line may stay a while for a quick return. */
    data object Clear : Plan

    /** Nothing shows, and no line is wanted at all: not this way, no sign-in or no add-on, or listen history is paused. */
    data object Close : Plan
}

/**
 * What the profile shows for what the player does, in plain Kotlin (tested in PresencePlanTest). The rules:
 *
 * - Playing, buffering included: the song, its artists, the album over the cover, and the time bar, which goes at the
 *   player's speed. A YouTube song shows its cover; a file of the person's own shows InterTune's logo: its words go, but
 *   no picture or link of it ever leaves the phone.
 * - Two buttons, which others see and the person doesn't (his wish of 12 Dec 2026): Listen together, where they ask to
 *   listen with the person, never a room's own link (DoorPlan), with how many are in the room while there is one; and Open
 *   in InterTune, the song's share page, which opens the app where it is installed and the page where it isn't, for a
 *   YouTube song only.
 * - Pictures and buttons belong to an application at Discord: on the sign-in's line InterTune's own
 *   (DiscordApp.APPLICATION_ID), without which words and the time bar go alone; the add-on has its own, always.
 * - Paused, or held back by a call: what shows stays [PAUSE_GRACE_MS], so a passing pause does not flicker, then the
 *   song shows as paused (his rule of 16 Dec 2026): no time bar, and the pause sign in the corner of its cover, until the
 *   music goes again or the app closes (DiscordPresence.detach). Paused before anything went since the app opened, as a
 *   queue the app brings back: nothing.
 * - Hide it while paused on (a tester's ask of 19 Dec 2026: Discord's phone app counts up on a paused card): nothing once
 *   that grace is over, until the music goes again.
 * - Ended, stopped, nothing in the queue, or a podcast episode, which goes to nobody: gone at once.
 * - Not the way chosen, no sign-in or no add-on, or Pause listen history on: nothing, and the line closes.
 *
 * Discord's limits (docs.discord.food, Presence; Metrolist's DiscordPresence): a text is 128 UTF-16 units at most and
 * is cut there, never between the two halves of one character; two buttons, a label of 32; an address 512 and an image
 * key 313, and one too long is dropped (a song's page first loses the names after its #, which only help the page).
 */
object PresencePlan {
    const val PAUSE_GRACE_MS = 5_000L
    const val TEXT_MAX = 128
    const val BUTTON_LABEL_MAX = 32
    const val MAX_BUTTONS = 2
    const val URL_MAX = 512
    const val IMAGE_KEY_MAX = 313

    /** Two time bars this close are the same one: see [PresenceActivity.same]. */
    const val SAME_TIMES_MS = 2_000L

    /** The size a YouTube song's cover is handed to Discord at. */
    const val COVER_PX = 544

    /**
     * The plan for [snapshot] with [settings] at [now] (the clock [PlayerSnapshot.pausedAt] is on). [labels] are the
     * buttons' words in the app's language; [join] where Listen together leads, while it leads anywhere (DoorPlan.offer);
     * [cover] the key Discord gave for the song's cover, if it has given one; [applicationId] InterTune's application,
     * without which there is no picture and no button at all; and [art] what each of the application's own pictures is
     * named by on this line: the sign-in's names it by the number Discord gave it (DiscordCovers.art), null while not known.
     */
    fun plan(
        snapshot: PlayerSnapshot?,
        settings: PresenceSettings,
        now: Long,
        labels: PresenceLabels,
        join: JoinOffer? = null,
        cover: String? = null,
        applicationId: String = DiscordApp.APPLICATION_ID,
        art: (String) -> String? = { it },
    ): Plan = plan(snapshot, settings.wanted, settings.hidePaused, now) { song, s, paused ->
        activity(song, s, labels, join, cover, applicationId, paused = paused, art = art)
    }

    /**
     * The plan for [snapshot] through the add-on at [now], while [wanted] (the add-on is the way, it is there, and listen
     * history isn't paused), and [hidePaused] as Hide it while paused is set. The cover goes by its own address, which
     * Discord's library takes as it is, and the pictures and buttons always go: the application they belong to is the
     * add-on's.
     */
    fun planForAddon(
        snapshot: PlayerSnapshot?,
        wanted: Boolean,
        now: Long,
        labels: PresenceLabels,
        join: JoinOffer? = null,
        hidePaused: Boolean = false,
    ): Plan = plan(snapshot, wanted, hidePaused, now) { song, s, paused ->
        activity(song, s, labels, join, cover = song.cover, applicationId = "", pictures = true, imageMax = AddonWire.COVER_MAX, paused = paused)
    }

    /**
     * When something shows, and when not: the same for both ways. [activity] makes what shows, paused or not; with
     * [hidePaused], nothing shows past a pause's grace.
     */
    private fun plan(
        snapshot: PlayerSnapshot?,
        wanted: Boolean,
        hidePaused: Boolean,
        now: Long,
        activity: (PresenceSong, PlayerSnapshot, Boolean) -> PresenceActivity,
    ): Plan {
        if (!wanted) return Plan.Close
        val s = snapshot ?: return Plan.Clear
        val song = s.song?.takeUnless { it.episode } ?: return Plan.Clear
        if (s.state == PlayState.IDLE || s.state == PlayState.ENDED) return Plan.Clear
        if (!s.going) {
            val until = (s.pausedAt ?: return Plan.Clear) + PAUSE_GRACE_MS
            return when {
                now < until -> Plan.Hold(until)
                hidePaused -> Plan.Clear
                else -> Plan.Show(activity(song, s, true))
            }
        }
        return Plan.Show(activity(song, s, false))
    }

    /**
     * The activity for [song] as [s] plays it. [pictures]: whether there is an application for a picture and buttons to
     * belong to; a [cover] longer than [imageMax] gives way to the logo. [paused]: no time bar, and the pause sign in the
     * corner, over the logo too; with no application for it, the pause's word before the artists. [art] names the
     * application's own pictures (the logo, the pause sign): by their names for the add-on, by Discord's numbers on the
     * sign-in's line; one not known (null) is left out, and the pause then goes in words as without an application.
     */
    fun activity(
        song: PresenceSong,
        s: PlayerSnapshot,
        labels: PresenceLabels,
        join: JoinOffer?,
        cover: String?,
        applicationId: String,
        pictures: Boolean = applicationId.isNotEmpty(),
        imageMax: Int = IMAGE_KEY_MAX,
        paused: Boolean = false,
        art: (String) -> String? = { it },
    ): PresenceActivity {
        val speed = s.speed.takeIf { it.isFinite() && it > 0f } ?: 1f
        val position = s.positionMs.coerceAtLeast(0L)
        val length = s.durationMs.takeIf { it > 0L } ?: song.knownLengthMs.takeIf { it > 0L }
        val start = s.readAt - (position / speed).toLong()
        val end = length?.let { s.readAt + ((it - position).coerceAtLeast(0L) / speed).toLong() }
        val logo = art(DiscordApp.LOGO_ASSET)
        val image = when {
            !pictures -> null
            !song.local && cover != null && cover.length <= imageMax -> cover
            else -> logo
        }
        // The buttons belong to an application, as the pictures do: without one, words and the time bar alone.
        val buttons = if (!pictures) emptyList() else listOfNotNull(
            join?.takeIf { joinable(it.link) }?.let { button(joinWords(labels, it.people), it.link) },
            if (song.local) null else songPage(song.page)?.let { button(labels.openInApp, it) },
        ).take(MAX_BUTTONS)
        val artists = song.artists.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
        val corner = when {
            image == null -> null
            paused -> art(DiscordApp.PAUSED_ASSET)
            image != logo -> logo
            else -> null
        }
        return PresenceActivity(
            details = text(song.title),
            // Paused with no pause sign to show (no application, or its number not known yet): the word before the artists.
            state = text(if (paused && corner == null) listOf(labels.paused.trim(), artists).filter { it.isNotEmpty() }.joinToString(" · ") else artists),
            start = if (paused) null else start,
            end = if (paused) null else end,
            largeImage = image,
            largeText = if (image != null) text(song.album) else null,
            smallImage = corner,
            smallText = when {
                corner == null -> null
                paused -> text(labels.paused)
                else -> DiscordApp.NAME
            },
            buttons = buttons,
            applicationId = applicationId.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * The words on the Listen together button: with how many are in the room once there are two, in what Discord takes as a
     * button's words. Too long for it (a language's longer words, a room of hundreds), the words alone: never no button.
     */
    fun joinWords(labels: PresenceLabels, people: Int): String {
        if (people < 2) return labels.listenTogether
        return labels.listenTogetherWith.format(people).takeIf { it.trim().length <= BUTTON_LABEL_MAX } ?: labels.listenTogether
    }

    /** Whether a button may carry [link]: over https and within Discord's length. */
    private fun joinable(link: String): Boolean = link.startsWith("https://") && link.length <= URL_MAX

    /**
     * A song's share page as a button may carry it: over https, within Discord's length. A page too long for it (a long
     * title in letters that take several bytes each) loses what follows its #, the names that help the page look the song
     * up on other services: its id, in the path, is what opens it, in the app and on the page.
     */
    fun songPage(page: String?): String? {
        val p = page?.takeIf { it.startsWith("https://") } ?: return null
        if (p.length <= URL_MAX) return p
        return p.substringBefore('#').takeIf { it.length <= URL_MAX }
    }

    /** A button with [label] trimmed, which Discord takes up to [BUTTON_LABEL_MAX] units; none for a label too long or empty. */
    private fun button(label: String, url: String): PresenceButton? =
        label.trim().takeIf { it.isNotEmpty() && it.length <= BUTTON_LABEL_MAX }?.let { PresenceButton(it, url) }

    /**
     * [value] inside Discord's limit: cut with an ellipsis at [TEXT_MAX] units, never between the two halves of one
     * character, and two units at least, which Discord asks of a text (a title of one letter gets an invisible space).
     * Null when there is nothing to say.
     */
    fun text(value: String?): String? {
        val t = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cut = if (t.length <= TEXT_MAX) t else {
            var end = TEXT_MAX - 1
            if (Character.isHighSurrogate(t[end - 1])) end--
            t.substring(0, end) + "…"
        }
        return if (cut.length < 2) cut + "\u200B" else cut
    }
}

/**
 * The pace of presence updates. Discord takes at most 5 in 20 s (docs.discord.food, Presence Update), so one goes every
 * [GAP_MS] at most, and never a sixth inside [WINDOW_MS], a little over 20 s for a margin. What waits for its turn is the
 * latest only (DiscordPresence keeps one update waiting), so a quick run of skips lands on the last song: ten skips in
 * three seconds send the first song and the last.
 */
class PresencePacer {
    private val sent = ArrayDeque<Long>()

    /** When the next update may go, by [now]: now, or later. */
    fun nextSlot(now: Long): Long {
        prune(now)
        var slot = now
        sent.lastOrNull()?.let { slot = maxOf(slot, it + GAP_MS) }
        if (sent.size >= LIMIT) slot = maxOf(slot, sent.first() + WINDOW_MS)
        return slot
    }

    /** Whether the window's updates are all used: a clear would wait a while, and closing the line clears at once. */
    fun full(now: Long): Boolean {
        prune(now)
        return sent.size >= LIMIT
    }

    /** One went at [now]. */
    fun sent(now: Long) {
        prune(now)
        sent.addLast(now)
    }

    private fun prune(now: Long) {
        while (sent.isNotEmpty() && now - sent.first() >= WINDOW_MS) sent.removeFirst()
    }

    companion object {
        const val LIMIT = 5
        const val WINDOW_MS = 21_000L
        const val GAP_MS = 4_000L
    }
}

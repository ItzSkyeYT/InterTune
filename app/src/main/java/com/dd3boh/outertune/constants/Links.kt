/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import com.dd3boh.outertune.utils.AddressBook

/**
 * The addresses this app sends people to, in one place.
 *
 * They were scattered across About, the head tracking row and a settings fragment, spelled out in
 * full each time, which is how three of them ended up pointing at three different parts of the
 * repository for the same purpose. InterTune's own are read from the signed address book
 * (AddressBook), so a move off a platform reaches them without an update; the community and the ways
 * to give are its lists (AddressBook.current.community, .donate).
 */
object Links {
    val REPO: String get() = AddressBook.current.code
    val ISSUES: String get() = AddressBook.current.issues
    val DISCUSSIONS: String get() = AddressBook.current.forum
    val RELEASES: String get() = AddressBook.current.releases

    /** Where InterTune for Discord, the add-on, is downloaded (DiscordFrag): not published yet. */
    const val DISCORD_ADDON = AddressBook.DISCORD_ADDON

    /** Weblate's page for newcomers to the project: pick a language and start. */
    val TRANSLATE: String get() = AddressBook.current.translate

    /** What leaves the phone, where and when: intertune.app/privacy/ (18 Dec 2026). */
    val PRIVACY: String get() = AddressBook.current.privacy

    /**
     * The AI filter's hand-made list, as the released code has it (AiArtistList.ASSET on visionos-fix), so
     * anyone can read what the filter goes by. A GitHub address: shown only while the code is there.
     */
    val AI_ARTISTS: String get() = "$REPO/blob/visionos-fix/app/src/main/assets/${com.dd3boh.outertune.models.AiArtistList.ASSET}"

    /** The project's own address, for whatever is not a bug or a translation. */
    val EMAIL: String get() = AddressBook.current.mail

    /** Where a ListenBrainz account's user token is, for pasting into the app (ListenBrainzFrag). */
    const val LISTENBRAINZ_SETTINGS = "https://listenbrainz.org/settings/"

    /**
     * Where a ListenBrainz account's email is verified: the page ListenBrainz's own refusal of
     * listens names for an account with no verified email (ListenBrainzFrag).
     */
    const val METABRAINZ_PROFILE = "https://metabrainz.org/profile"

}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import com.dd3boh.outertune.utils.AddressBook
import com.dd3boh.outertune.utils.BuiltInKeys

/**
 * Where polls come from and where answers go.
 *
 * Both of these end up in a public APK and there is no way around that: anything the app connects
 * to can be read out of the file or watched on the wire. So neither may ever be a home address.
 *
 * Polls are READ from a gist. The maintainer's own machine pushes to it with a token that stays on
 * that machine, so the app never learns anything about where the polls were written. It also means
 * polls keep serving from GitHub's CDN when that machine is off. Since 0.13 the document is signed
 * (SignedDocument), and the same file on two other hosts is asked at the same time ([SOURCES]), and on
 * a third only when those give nothing ([LAST_RESORT]).
 *
 * Answers are WRITTEN to InterTune's own counter, which has to be reachable to accept them. Never point
 * it at a home connection.
 */
object Polls {
    /**
     * Raw gist URL holding the poll list.
     *
     * Use the revision-less raw URL (gist.githubusercontent.com/<user>/<id>/raw/polls.json) so that
     * editing the gist is picked up without changing anything here.
     */
    val POLLS_URL: String get() = BuiltInKeys.pollsUrl

    /**
     * The hosts of the signed document asked every time: the gist, then polls.mirrors in
     * services.properties (intertune.app, the counter worker), each another company, so one account
     * closed or one host down does not silence the app. All are asked at once and the newest document
     * signed by the maintainer wins; this order only decides between copies with the same number.
     * Versions before 0.13 read the gist alone. The ones built in: a signed address book can move them
     * ([SOURCES]).
     */
    val BUILT_IN_SOURCES: List<String>
        get() = words(POLLS_URL + " " + BuiltInKeys.pollsMirrors)

    /**
     * Asked only when [BUILT_IN_SOURCES] give nothing to believe: GitLab (polls.lastResort), which hosts
     * code, not a CDN for every phone's every check.
     */
    val BUILT_IN_LAST_RESORT: List<String>
        get() = words(BuiltInKeys.pollsLastResort)

    /** The hosts asked: the address book's (AddressBook), the built-in ones until a signed book moves them. */
    val SOURCES: List<String>
        get() = AddressBook.current.news

    /** The last resort the same way. */
    val LAST_RESORT: List<String>
        get() = AddressBook.current.newsLastResort

    private fun words(list: String): List<String> = list.split(' ', '\n', '\t').map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * InterTune's own counter, no trailing slash: a Cloudflare worker (intertune-count) that takes
     * Umami's message shape at /api/send. The count moved there on 14 Nov 2026, when Umami Cloud's
     * free plan ran out. Nothing here resolves to the maintainer's own machine. The one built in: a
     * signed address book can move it ([COUNT_URL]).
     */
    val BUILT_IN_COUNT_URL: String get() = BuiltInKeys.countUrl

    /** The counter used: the address book's (AddressBook), the built-in one until a signed book moves it. */
    val COUNT_URL: String get() = AddressBook.current.count

    /** Umami website id that poll answers are recorded against. */
    val UMAMI_WEBSITE_ID: String get() = BuiltInKeys.umamiWebsiteId

    /**
     * Sent as the Umami `hostname`, which is a required field.
     *
     * A fixed string rather than anything from the device, because it is only there to satisfy the
     * schema and to keep app answers separate from any real website on the same instance.
     */
    const val UMAMI_HOSTNAME = "app.intertune"

    /** Umami event name. Everything else about the answer rides in the event's data object. */
    /** The longest text sent in one answer, the words of an "Other" choice included. */
    const val MAX_TEXT_CHARS = 400

    const val UMAMI_EVENT = "poll_answer"

    /**
     * Sent once per poll or announcement per install, the first time it is opened, so the
     * dashboard can say how many saw a question beside how many answered it.
     */
    const val UMAMI_VIEW_EVENT = "poll_view"

    /** True once the placeholders above have been filled in. Nothing runs until they are. */
    /**
     * True once the build supplied all three and this is the app signed with the release key (see
     * BuiltInKeys). Nothing runs until then, so a clone does not post its answers into these polls.
     */
    val isConfigured: Boolean
        get() = SOURCES.isNotEmpty() && COUNT_URL.isNotEmpty() && UMAMI_WEBSITE_ID.isNotEmpty()
}

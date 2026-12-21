/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import com.dd3boh.outertune.constants.KeptAddressesKey
import com.dd3boh.outertune.constants.KeptDonorsKey
import com.dd3boh.outertune.constants.KeptNewsKey
import com.dd3boh.outertune.constants.KeptUpdateKey
import com.dd3boh.outertune.constants.KeptWithdrawalKey
import com.dd3boh.outertune.constants.RevokedSigningKeysKey
import com.dd3boh.outertune.constants.SignedAddressesKey
import com.dd3boh.outertune.constants.SignedAddressesKeyIdKey
import com.dd3boh.outertune.constants.SignedAddressesSeqKey
import com.dd3boh.outertune.constants.SignedDonorsSeqKey
import com.dd3boh.outertune.constants.SignedNewsKey
import com.dd3boh.outertune.constants.SignedNewsSeqKey
import com.dd3boh.outertune.constants.SignedUpdateSeqKey

/**
 * The signed documents this phone has taken ([SignedDocument]), the newest of each kind, kept as they were signed and
 * checked whenever they are read: as the app starts, before anything goes by them, and before each new one is compared
 * with them.
 *
 * Everything that follows from a document comes from the kept one: the number a newer one must not be under is its own
 * ([highest]), and a signing key is withdrawn for as long as the document that withdrew it is there to say so
 * ([withdrawn]).
 *
 * - The clock is never asked here ([SignedDocument.check]). A phone whose clock is wrong goes on by what it had taken; its
 *   news alone is hidden, not lost, while the clock says it is past its date.
 * - What doesn't check is passed over and stays where it is until a signed one takes its place, so nothing is lost to a
 *   fault of the moment. Offline the addresses built into the version are used, and the check that an update always makes
 *   asks for the documents as soon as there is a connection.
 * - What was kept before them ([BEFORE]) is read no more. The places an older address book named are still asked, after the
 *   ones built in ([AddressBook.placesBefore]).
 */
object KeptDocuments {
    /** What was kept in their place before, but for the address book itself ([keep]): read by nothing any more. */
    val BEFORE: List<Preferences.Key<*>> = listOf(
        SignedNewsKey, SignedNewsSeqKey, SignedDonorsSeqKey, SignedUpdateSeqKey, SignedAddressesSeqKey, SignedAddressesKeyIdKey,
        RevokedSigningKeysKey,
    )

    /** The setting the newest [kind] document is kept in. */
    fun place(kind: String): Preferences.Key<String> = when (kind) {
        SignedDocument.NEWS -> KeptNewsKey
        SignedDocument.ADDRESSES -> KeptAddressesKey
        SignedDocument.UPDATE -> KeptUpdateKey
        SignedDocument.DONORS -> KeptDonorsKey
        else -> throw IllegalArgumentException("no place for a $kind document")
    }

    /** The [kind] document kept, checked again; null for none, and for one the maintainer did not sign or whose key is withdrawn. */
    fun read(prefs: Preferences, kind: String, keys: List<SignedDocument.Key> = SigningKeys.BUILT_IN): SignedDocument.Accepted? =
        prefs[place(kind)]?.let { SignedDocument.check(it, kind, keys, withdrawn(prefs, keys)) as? SignedDocument.Accepted }

    /** The number of the [kind] document kept, 0 for none: an older one is refused, so an old one is never served again. */
    fun highest(prefs: Preferences, kind: String, keys: List<SignedDocument.Key> = SigningKeys.BUILT_IN): Long =
        read(prefs, kind, keys)?.seq ?: 0L

    /** The signing keys withdrawn, by the document kept that says so: only the spare key can sign one. */
    fun withdrawn(prefs: Preferences, keys: List<SignedDocument.Key> = SigningKeys.BUILT_IN): Set<String> {
        val says = prefs[KeptWithdrawalKey] ?: return emptySet()
        return (SignedDocument.check(says, null, keys, emptySet()) as? SignedDocument.Accepted)?.revokes.orEmpty()
    }

    /**
     * Keeps [accepted], the [kind] document just taken, unless a newer one is kept already (two checks at once), and the
     * withdrawal it may hold. What was kept before goes ([BEFORE]), and the older address book once there is a new one.
     */
    fun keep(prefs: MutablePreferences, kind: String, accepted: SignedDocument.Accepted, keys: List<SignedDocument.Key> = SigningKeys.BUILT_IN) {
        if (accepted.revokes.isNotEmpty() && !withdrawn(prefs, keys).containsAll(accepted.revokes)) prefs[KeptWithdrawalKey] = accepted.signed
        if (accepted.seq >= highest(prefs, kind, keys)) prefs[place(kind)] = accepted.signed
        BEFORE.forEach { prefs.remove(it) }
        if (kind == SignedDocument.ADDRESSES) prefs.remove(SignedAddressesKey)
    }
}

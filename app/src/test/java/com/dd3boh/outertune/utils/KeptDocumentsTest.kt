/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.dd3boh.outertune.constants.KeptAddressesKey
import com.dd3boh.outertune.constants.KeptNewsKey
import com.dd3boh.outertune.constants.KeptWithdrawalKey
import com.dd3boh.outertune.constants.LastPollFetchKey
import com.dd3boh.outertune.constants.SignedAddressesKey
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.DAY
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.NOW
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.SEQ
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.base64
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.key
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.pair
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.payload
import com.dd3boh.outertune.utils.SignedDocumentTest.Companion.sign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the app keeps of the maintainer's documents is kept as he signed it and checked at every start (KeptDocuments): the
 * address book, the news, the newest version, the donors, the numbers and the withdrawn keys that follow from them. A clock
 * that is wrong takes none of them away.
 */
class KeptDocumentsTest {
    private val main = pair()
    private val spare = pair()
    private val stranger = pair()
    private val keys = listOf(key(main, spare = false), key(spare, spare = true))

    private fun taken(body: String, kind: String = SignedDocument.NEWS, now: Long = NOW, highest: Long = 0, revoked: Set<String> = emptySet()) =
        SignedDocument.open(body, kind, keys, highest, revoked, now)

    private fun keep(prefs: MutablePreferences, body: String, kind: String = SignedDocument.NEWS) =
        KeptDocuments.keep(prefs, kind, taken(body, kind) as SignedDocument.Accepted, keys)

    private fun read(prefs: Preferences, kind: String = SignedDocument.NEWS) = KeptDocuments.read(prefs, kind, keys)
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `a document taken is kept as it was signed, and reads back the same`() {
        for (kind in listOf(SignedDocument.NEWS, SignedDocument.ADDRESSES, SignedDocument.UPDATE, SignedDocument.DONORS)) {
            val prefs = mutablePreferencesOf()
            assertNull(read(prefs, kind))
            assertEquals(0L, KeptDocuments.highest(prefs, kind, keys))
            val body = sign(main, payload(kind = kind))
            keep(prefs, body, kind)
            assertEquals(taken(body, kind), read(prefs, kind))
            assertEquals(payload(kind = kind), read(prefs, kind)?.payload)
            assertEquals(SEQ, KeptDocuments.highest(prefs, kind, keys))
            // The signed part alone: what a host put beside it, the unsigned copy for old versions included, is not kept.
            val text = prefs[KeptDocuments.place(kind)]!!
            assertFalse(text, "Unsigned" in text)
            assertTrue(text, text.startsWith("""{"signed":{"key":"${keys[0].id}",""") && text.endsWith("\"}}"))
        }
    }

    @Test
    fun `what the maintainer did not sign is not believed, wherever it stands`() {
        val good = sign(main, payload())
        val changed = good.replace(base64(payload().toByteArray()), base64(payload().replace("Signed", "Changed").toByteArray()))
        for (text in listOf(changed, sign(stranger, payload()), sign(stranger, payload(), keyId = keys[0].id), payload(), "", "{}", "not a document")) {
            val prefs = mutablePreferencesOf(KeptNewsKey to text)
            assertNull(text, read(prefs))
            assertEquals(0L, KeptDocuments.highest(prefs, SignedDocument.NEWS, keys))
        }
        // Nor one of another kind in this one's place.
        assertNull(read(mutablePreferencesOf(KeptNewsKey to sign(main, payload(kind = "addresses")))))
        assertNotNull(read(mutablePreferencesOf(KeptNewsKey to good)))
    }

    @Test
    fun `a clock that is wrong takes nothing away from a phone`() {
        val prefs = mutablePreferencesOf()
        keep(prefs, sign(main, payload()))
        keep(prefs, sign(main, payload(kind = "addresses")), SignedDocument.ADDRESSES)
        // Neither the check nor the numbers ask the time: past the date, or years before it was signed, both stand.
        val check = source("utils/SignedDocument.kt").substringAfter("fun check(").substringBefore("\n    }\n")
        assertFalse(check, Regex("""\bnow\b|currentTimeMillis""").containsMatchIn(check))
        assertFalse("currentTimeMillis" in source("utils/KeptDocuments.kt"))
        assertNotNull(read(prefs, SignedDocument.ADDRESSES))
        // Only what is fetched is held to the clock, and only the news shown to its date, hidden meanwhile and not lost.
        assertTrue(taken(sign(main, payload()), now = 0) is SignedDocument.Refused)
        assertTrue(taken(sign(main, payload()), now = NOW + 365 * DAY * 1000) is SignedDocument.Refused)
        assertFalse(SignedDocument.inDate(read(prefs)?.payload, NOW + 365 * DAY * 1000))
        assertTrue(SignedDocument.inDate(read(prefs)?.payload, NOW))
        // A last check noted while the clock was ahead holds back no check after it is right again.
        assertTrue("if (!force && fetchedByThisBuild && now - last in 0 until MIN_FETCH_INTERVAL_MS) {" in source("utils/PollChecker.kt"))
        assertTrue("if (!force && now - last in 0 until MIN_CHECK_INTERVAL_MS) {" in source("utils/UpdateChecker.kt"))
    }

    @Test
    fun `an older document never takes a newer one's place, and the same one stays`() {
        val prefs = mutablePreferencesOf()
        keep(prefs, sign(main, payload(seq = SEQ + 10)))
        // Two checks at once: the slower one, with an older copy, comes last.
        keep(prefs, sign(main, payload(seq = SEQ)))
        assertEquals(SEQ + 10, KeptDocuments.highest(prefs, SignedDocument.NEWS, keys))
        assertTrue(taken(sign(main, payload(seq = SEQ + 9)), highest = SEQ + 10) is SignedDocument.Refused)
        keep(prefs, sign(main, payload(seq = SEQ + 10)))
        assertEquals(SEQ + 10, KeptDocuments.highest(prefs, SignedDocument.NEWS, keys))
    }

    @Test
    fun `a key is withdrawn by the document the spare signed, for good, and by nothing else`() {
        val revokes = ",\"revokes\":[\"${keys[0].id}\"]"
        val prefs = mutablePreferencesOf()
        keep(prefs, sign(main, payload(kind = "addresses", seq = SEQ + 5)), SignedDocument.ADDRESSES)
        keep(prefs, sign(spare, payload(extra = revokes)))
        assertEquals(setOf(keys[0].id), KeptDocuments.withdrawn(prefs, keys))
        // What the withdrawn key signed goes with it, and its number, so the next book is not held to it.
        assertNull(read(prefs, SignedDocument.ADDRESSES))
        assertEquals(0L, KeptDocuments.highest(prefs, SignedDocument.ADDRESSES, keys))
        assertNotNull(read(prefs))
        // The next news no longer says it, and it stands.
        keep(prefs, sign(spare, payload(seq = SEQ + 60)))
        assertEquals(setOf(keys[0].id), KeptDocuments.withdrawn(prefs, keys))
        // The main key cannot say it, nor a name in the settings.
        for (says in listOf(sign(main, payload(extra = revokes)), sign(stranger, payload(extra = revokes)), keys[0].id)) {
            assertEquals(emptySet<String>(), KeptDocuments.withdrawn(mutablePreferencesOf(KeptWithdrawalKey to says), keys))
        }
    }

    @Test
    fun `everything that goes by a document reads the kept one`() {
        val sources = File("src/main/java/com/dd3boh/outertune").walkTopDown().filter { it.extension == "kt" }
        // The older settings are named where they are taken away, and one of them for the places it names.
        for (name in KeptDocuments.BEFORE.map { it.name } + SignedAddressesKey.name) {
            val constant = Regex("""val (\w+) = \w+PreferencesKey\("$name"\)""").find(source("constants/PreferenceKeys.kt"))!!.groupValues[1]
            val users = sources.filter { Regex("""\b$constant\b""").containsMatchIn(it.readText()) }.map { it.name }.toSet()
            val may = setOf("PreferenceKeys.kt", "KeptDocuments.kt", "BackupParts.kt")
            assertEquals(constant, if (constant == "SignedAddressesKey") may + "AddressBook.kt" else may, users)
        }
        assertTrue("KeptDocuments.read(settings, SignedDocument.ADDRESSES)" in source("utils/AddressBook.kt").substringAfter("fun load(context: Context) {"))
        assertTrue(
            "KeptDocuments.read(dataStore.current, SignedDocument.NEWS)?.takeIf { System.currentTimeMillis() < it.expires }?.payload," in source("App.kt")
        )
        assertTrue("KeptDocuments.read(context.dataStore.current, SignedDocument.NEWS)?.payload" in source("utils/PollChecker.kt"))
        // And what is taken is kept before the time of the check is noted, or a death in between would lose it for hours.
        val check = source("utils/PollChecker.kt").substringAfter("val taken = walk.found?.accepted")
        assertTrue(check.indexOf("SignedSources.remember(context, taken, SignedDocument.NEWS)") in 0 until check.lastIndexOf("it[LastPollFetchKey] = now"))
        assertTrue(LastPollFetchKey in TakenByThisPhone.OWN)
    }

    @Test
    fun `a new phone finds its places by the backup's signed book, and its own comes first`() {
        val theirs = mutablePreferencesOf(KeptAddressesKey to "the backup's", KeptNewsKey to "the backup's")
        val fresh = TakenByThisPhone.keptOver(theirs, emptyPreferences())
        assertEquals("the backup's", fresh[KeptAddressesKey])
        val own = TakenByThisPhone.keptOver(theirs, mutablePreferencesOf(KeptAddressesKey to "this phone's"))
        assertEquals("this phone's", own[KeptAddressesKey])
        assertEquals("the backup's", own[KeptNewsKey])
    }
}

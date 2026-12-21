/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.TogetherColourKey
import com.dd3boh.outertune.constants.TogetherNameKey
import com.dd3boh.outertune.constants.TogetherPhotoKey
import com.dd3boh.outertune.ui.dialog.phoneModel
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.random.Random
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

/**
 * This phone's room profile, what a room shows of its person (Unreleased.ROOM_PROFILE): their name, their colour, and their
 * photo as kept, base64 text of a JPEG made and checked when it was chosen ([RoomProfileStore.photoOf] reads it), or none.
 */
data class RoomProfile(val name: String, val colour: Int, val photo: String? = null)

/** Where this phone's room profile is kept: in the settings, the name where it always was, beside it the colour. */
object RoomProfileStore {
    /** The profile as kept, and again at each change. A colour not picked yet shows as the name's: see [colour]. */
    fun flow(context: Context): Flow<RoomProfile> = context.dataStore.data.map(::of).distinctUntilChanged()

    fun of(prefs: Preferences): RoomProfile {
        val name = shownName(prefs[TogetherNameKey])
        return RoomProfile(name, RoomColours.of(prefs[TogetherColourKey], name), prefs[TogetherPhotoKey]?.takeIf { it.isNotEmpty() })
    }

    /**
     * The photo kept as [text], checked again as any photo from a room is (RoomPhoto.check): what goes out is what anyone would
     * take, even from settings a backup brought back. Null for none, or for one that doesn't pass.
     */
    fun photoOf(text: String?): ByteArray? {
        if (text.isNullOrEmpty() || text.length > RoomPhoto.MOST_TEXT) return null
        return (RoomPhoto.check(text.decodeBase64()?.toByteArray()) as? RoomPhoto.Clean)?.bytes
    }

    /** The name the others see for [stored]: cleaned (RoomName), else the phone's model, never its own name from Android's settings. */
    fun shownName(stored: String?): String = RoomName.clean(stored).takeIf { it.isNotEmpty() } ?: phoneModel()

    /**
     * The colour kept, or the first time one picked at random and kept (his pick of 20 Dec 2026: "a colour picked at random
     * the first time, already ticked in the box"): asked as the box opens and as a room starts.
     */
    suspend fun colour(context: Context, random: Random = Random.Default): Int {
        RoomColours.valid(context.dataStore.data.first()[TogetherColourKey])?.let { return it }
        var kept = 0
        context.dataStore.edit { prefs ->
            kept = RoomColours.valid(prefs[TogetherColourKey]) ?: random.nextInt(RoomColours.COUNT).also { prefs[TogetherColourKey] = it }
        }
        return kept
    }

    /**
     * What the box saves: [name], cleaned, none for the phone's model, [colour], and [photo] (a JPEG RoomPictures made, checked
     * again here) or none.
     */
    suspend fun save(context: Context, name: String, colour: Int, photo: ByteArray?) {
        val clean = RoomName.clean(name)
        val picture = (RoomPhoto.check(photo) as? RoomPhoto.Clean)?.bytes
        context.dataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(TogetherNameKey) else prefs[TogetherNameKey] = clean
            RoomColours.valid(colour)?.let { prefs[TogetherColourKey] = it }
            if (picture != null) prefs[TogetherPhotoKey] = picture.toByteString().base64() else prefs.remove(TogetherPhotoKey)
        }
    }
}

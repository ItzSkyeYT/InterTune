/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.ProfileEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Settings > Profiles (Unreleased.PROFILES): the people who listen on this phone, and who is listening now. Every write
 * goes on the database's own queue, one after another, so a switch tapped right after an add finds the new profile.
 */
@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val database: MusicDatabase,
) : ViewModel() {

    /** Every profile, the first made first; null until the database has answered. */
    val profiles: StateFlow<List<ProfileEntity>?> = database.profiles().stateIn(viewModelScope, SharingStarted.Lazily, null)

    /**
     * [id] listening from now on. Nothing stops: the song playing goes on and stays with whoever started it, and every
     * screen that reads a person's rows follows by itself (their reads go through the active profile's views).
     */
    fun switchTo(id: Long) = database.transaction { switchProfile(id) }

    fun add(name: String, colour: Int) = database.transaction {
        insertProfile(ProfileEntity(name = name.trim(), colour = colour, createdAt = System.currentTimeMillis()))
    }

    fun edit(id: Long, name: String, colour: Int) = database.transaction { editProfile(id, name.trim(), colour) }

    /** [id]'s counted plays, said in the question before it is deleted. */
    suspend fun playsOf(id: Long): Int = withContext(Dispatchers.IO) { database.playsOf(id) }

    /** [id] and everything that was its own (ProfilesDao.deleteProfile); never the last profile. */
    fun delete(id: Long) = database.transaction { deleteProfile(id) }
}

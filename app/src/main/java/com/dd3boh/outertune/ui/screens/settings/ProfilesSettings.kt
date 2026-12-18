/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AccountNameKey
import com.dd3boh.outertune.db.ProfileSql
import com.dd3boh.outertune.db.entities.ProfileEntity
import com.dd3boh.outertune.ui.component.ColumnWithContentPadding
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.ProfilesViewModel
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * The colours a profile's letter sits on, each dark enough for a white letter (4.4:1 or more): indigo first, which
 * profile 1 has (ProfileSql.FIRST_COLOUR), then teal, deep orange, pink, purple, green, blue and brown.
 */
val ProfileColours: List<Int> = listOf(
    ProfileSql.FIRST_COLOUR,
    0xFF00796B.toInt(),
    0xFFD84315.toInt(),
    0xFFD81B60.toInt(),
    0xFF8E24AA.toInt(),
    0xFF2E7D32.toInt(),
    0xFF1976D2.toInt(),
    0xFF8D6E63.toInt(),
)

/** The letter a profile shows: the first of its name, as one character even when it is an emoji. */
fun profileLetter(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    return trimmed.substring(0, trimmed.offsetByCodePoints(0, 1)).uppercase()
}

/** A profile's letter on its colour, in a circle. */
@Composable
fun ProfileLetter(name: String, colour: Int, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(colour)),
    ) {
        Text(
            text = profileLetter(name),
            color = Color.White,
            fontWeight = FontWeight.Medium,
            fontSize = (size.value * 0.45f).sp,
            maxLines = 1,
        )
    }
}

/**
 * Settings > Profiles (Unreleased.PROFILES): the people who listen on this phone. A line on what a profile keeps apart,
 * every profile with its letter, the one listening now marked, and Add a profile. A tap on a profile switches to it, at
 * once and with the music playing on; its pencil renames it, gives it another colour or deletes it, after a question
 * that says what goes. An unnamed profile (profile 1, everything recorded before there were profiles) shows as the
 * YouTube account's name, or as Me.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: ProfilesViewModel = hiltViewModel(),
) {
    val profiles by viewModel.profiles.collectAsState()
    val account by rememberPreference(AccountNameKey, "")
    val me = stringResource(R.string.profile_me)
    val listeningNow = stringResource(R.string.profile_listening_now)
    val editLabel = stringResource(R.string.profile_edit)
    fun shown(profile: ProfileEntity) = profile.name.ifBlank { account.ifBlank { me } }

    var editing by remember { mutableStateOf<ProfileEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    // The profile asked about, with its counted plays, read before the question is put.
    var deleting by remember { mutableStateOf<Pair<ProfileEntity, Int>?>(null) }
    val scope = rememberCoroutineScope()

    ColumnWithContentPadding(
        modifier = Modifier.fillMaxHeight(),
        columnModifier = Modifier.padding(horizontal = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.profiles_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            profiles.orEmpty().forEach { profile ->
                val name = shown(profile)
                PreferenceEntry(
                    modifier = Modifier.semantics { selected = profile.active },
                    title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    description = if (profile.active) listeningNow else null,
                    icon = { ProfileLetter(name, profile.colour) },
                    trailingContent = {
                        IconButton(onClick = { editing = profile }) {
                            Icon(Icons.Rounded.Edit, contentDescription = editLabel)
                        }
                    },
                    // The one listening is already it; another is switched to at once.
                    onClick = { if (!profile.active) viewModel.switchTo(profile.id) },
                )
            }
            PreferenceEntry(
                modifier = Modifier.settingRow(R.string.profile_add),
                title = { Text(stringResource(R.string.profile_add)) },
                description = stringResource(R.string.profile_add_description),
                icon = { Icon(Icons.Rounded.PersonAdd, null) },
                onClick = { adding = true },
            )
        }
    }

    FloatingTopBar(title = stringResource(R.string.profiles), navController = navController)

    if (adding) {
        // The next colour round, so two profiles made one after the other are told apart at a glance.
        val colour = ProfileColours[(profiles.orEmpty().size) % ProfileColours.size]
        ProfileDialog(
            heading = stringResource(R.string.profile_add),
            startName = "",
            unnamedAs = null,
            startColour = colour,
            onDismiss = { adding = false },
            onSave = { name, chosen ->
                viewModel.add(name, chosen)
                adding = false
            },
        )
    }

    editing?.let { profile ->
        ProfileDialog(
            heading = editLabel,
            startName = profile.name,
            // Profile 1 from before profiles may stay unnamed, and shows the account's name or Me.
            unnamedAs = if (profile.name.isBlank()) shown(profile) else null,
            startColour = profile.colour,
            onDismiss = { editing = null },
            onSave = { name, chosen ->
                viewModel.edit(profile.id, name, chosen)
                editing = null
            },
            // Never the last one: somebody is always listening.
            onDelete = if (profiles.orEmpty().size > 1) {
                {
                    editing = null
                    scope.launch { deleting = profile to viewModel.playsOf(profile.id) }
                }
            } else null,
        )
    }

    deleting?.let { (profile, plays) ->
        DeleteProfileDialog(
            name = shown(profile),
            plays = plays,
            onDismiss = { deleting = null },
            onDelete = {
                viewModel.delete(profile.id)
                deleting = null
            },
        )
    }
}

/**
 * Adding a profile, or changing one: its name, and its colour among [ProfileColours], with the letter as it will look.
 * [unnamedAs] is what an unnamed profile is shown as, which it may stay; a new one needs a name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileDialog(
    heading: String,
    startName: String,
    unnamedAs: String?,
    startColour: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by remember(startName) { mutableStateOf(startName) }
    var colour by remember(startColour) { mutableStateOf(startColour) }
    val canSave = name.isNotBlank() || unnamedAs != null
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        title = { Text(heading, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) },
        scrollable = true,
        buttonsStart = if (onDelete != null) {
            {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.profile_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        } else null,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = { onSave(name, colour) }, enabled = canSave) { Text(stringResource(R.string.save)) }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            ProfileLetter(name.ifBlank { unnamedAs.orEmpty() }, colour, size = 56.dp)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME) },
                label = { Text(stringResource(R.string.profile_name)) },
                placeholder = if (unnamedAs != null) { { Text(unnamedAs) } } else null,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.profile_colour),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            ProfileColours.forEach { choice ->
                val chosen = choice == colour
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(choice))
                        .then(if (chosen) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                        .semantics { selected = chosen }
                        .clickable(role = Role.RadioButton) { colour = choice },
                ) {
                    if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White)
                }
            }
        }
    }
}

/** The question before [name] is deleted, saying what goes with it ([plays] counted plays among it) and what stays. */
@Composable
private fun DeleteProfileDialog(name: String, plays: Int, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val count = pluralStringResource(R.plurals.stats_plays, plays, NumberFormat.getIntegerInstance().format(plays))
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        title = { Text(stringResource(R.string.profile_delete_title, name), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) },
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
    ) {
        Text(
            text = stringResource(R.string.profile_delete_body, count),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/** A name is a name, not a paragraph. */
private const val MAX_NAME = 40

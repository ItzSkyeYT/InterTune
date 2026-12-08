/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.TagKeepWholeKey
import com.dd3boh.outertune.constants.TagRescanOwedKey
import com.dd3boh.outertune.constants.TagSplitMarksKey
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.utils.editOrSay
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.scanners.TagNames
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** The marks of Split artists at in the dialog's order, each with a tag it cuts: names, the same in every language. */
private val MARK_EXAMPLES = listOf(
    TagNames.Mark.SEMICOLON to "Rihanna; Drake",
    TagNames.Mark.FEAT to "Rihanna feat. Drake",
    TagNames.Mark.AMPERSAND to "Rihanna & Drake",
    TagNames.Mark.COMMA to "Rihanna, Drake",
    TagNames.Mark.SLASH to "Rihanna/Drake",
    TagNames.Mark.PLUS to "Rihanna + Drake",
)

/**
 * The marks that also cut a band's name, each with a band it cuts: with one ticked, the dialog points to Never split,
 * naming the band of the first one. Names, the same in every language.
 */
private val BAND_EXAMPLES = listOf(
    TagNames.Mark.AMPERSAND to "Simon & Garfunkel",
    TagNames.Mark.COMMA to "Tyler, The Creator",
    TagNames.Mark.SLASH to "AC/DC",
    TagNames.Mark.PLUS to "Florence + the Machine",
)

/**
 * Split artists at and Never split, under Settings > Local media > Additional scanner settings (TagNames,
 * Unreleased.TAGS_KEEP_AMPERSAND): the marks a file's artist tag is cut at, and the names never cut. A file is read
 * again only at a full rescan, so a saved change owes one (TagRescanOwedKey), which the scanner card above runs at
 * once, as Auxio reloads its library on OK; Poweramp leaves it to a rescan by hand, which nobody thinks of. Cut short,
 * it runs again at the next visit or at the scan at launch.
 */
@Composable
fun ColumnScope.TagNamesFrag() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val storedMarks by rememberPreference(TagSplitMarksKey, defaultValue = TagNames.DEFAULT_MARKS)
    val storedNames by rememberPreference(TagKeepWholeKey, defaultValue = "")
    val marks = remember(storedMarks) { TagNames.marksFrom(storedMarks) }
    val names = remember(storedNames) { TagNames.namesFrom(storedNames) }
    var editingMarks by remember { mutableStateOf(false) }
    var editingNames by remember { mutableStateOf(false) }

    // The setting and the rescan it owes in one write, so that neither is kept without the other: a write that
    // failed owes nothing (editOrSay has said so).
    fun save(key: Preferences.Key<String>, value: String, rescan: Boolean) {
        coroutineScope.launch(NonCancellable) {
            context.editOrSay {
                it[key] = value
                if (rescan) it[TagRescanOwedKey] = TagNames.owedAfter(it[TagRescanOwedKey], System.currentTimeMillis())
            }
        }
    }

    val featLabel = stringResource(R.string.tag_names_feat)
    val none = stringResource(R.string.tag_names_none)
    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.tag_names_split),
        title = { Text(stringResource(R.string.tag_names_split)) },
        description = TagNames.Mark.entries.filter { it in marks }.joinToString(" · ") { markLabel(it, featLabel) }.ifEmpty { none },
        icon = { Icon(Icons.AutoMirrored.Rounded.CallSplit, null) },
        onClick = { editingMarks = true },
    )
    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.tag_names_keep),
        title = { Text(stringResource(R.string.tag_names_keep)) },
        icon = { Icon(Icons.AutoMirrored.Rounded.MergeType, null) },
        // As a row's value line, two lines at most: a long list would push the card down the page.
        content = {
            Text(
                text = names.joinToString(" · ").ifEmpty { none },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        onClick = { editingNames = true },
    )

    if (editingMarks) {
        TagMarksDialog(
            ticked = marks,
            featLabel = featLabel,
            onDismiss = { editingMarks = false },
            onSave = { chosen ->
                editingMarks = false
                if (chosen != marks) save(TagSplitMarksKey, TagNames.marksToStore(chosen), rescan = true)
            },
        )
    }
    if (editingNames) {
        KeepWholeDialog(
            names = names,
            onDismiss = { editingNames = false },
            onSave = { chosen ->
                editingNames = false
                val stored = TagNames.namesToStore(chosen)
                // A name only spelled another way is kept as typed, with no rescan: a name is found in any capitals.
                val sameNames = TagNames.namesFrom(stored).map { it.lowercase() }.toSet() == names.map { it.lowercase() }.toSet()
                if (stored != storedNames) save(TagKeepWholeKey, stored, rescan = !sameNames)
            },
        )
    }
}

/** A mark as the row and the dialog write it: the mark itself, or "feat. and ft.". */
private fun markLabel(mark: TagNames.Mark, featLabel: String): String =
    if (mark == TagNames.Mark.FEAT) featLabel else mark.stored

/**
 * Split artists at: a tick for each mark, the mark large with a tag it cuts under it, then what Save does, and once a
 * mark that cuts band names is ticked, where to keep such a band whole. Save hands over the marks ticked.
 */
@Composable
private fun TagMarksDialog(
    ticked: Set<TagNames.Mark>,
    featLabel: String,
    onDismiss: () -> Unit,
    onSave: (Set<TagNames.Mark>) -> Unit,
) {
    var chosen by remember { mutableStateOf(ticked) }
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        scrollable = true,
        // Padded to line up with the rows below, as the other dialogs of settings do.
        title = {
            Text(
                stringResource(R.string.tag_names_split),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        },
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
            TextButton(onClick = { onSave(chosen) }) {
                Text(stringResource(R.string.save))
            }
        },
    ) {
        MARK_EXAMPLES.forEach { (mark, example) ->
            TagMarkRow(
                label = markLabel(mark, featLabel),
                example = example,
                checked = mark in chosen,
                onChange = { on -> chosen = if (on) chosen + mark else chosen - mark },
            )
        }
        Text(
            text = stringResource(R.string.tag_names_rescan_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
        val band = BAND_EXAMPLES.firstOrNull { it.first in chosen }?.second
        if (band != null) {
            Text(
                text = stringResource(R.string.tag_names_keep_hint, band),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
            )
        }
    }
}

/** One mark: the box, then the mark large with its example small under it, the whole line a tap target. */
@Composable
private fun TagMarkRow(label: String, example: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.titleLarge)
            Text(example, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Never split: the names, each with its remove button, and a field to add one. A name typed and not added yet goes in
 * with Save, rather than being lost. Save hands over the list.
 */
@Composable
private fun KeepWholeDialog(names: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val chosen = remember { names.toMutableStateList() }
    var typed by remember { mutableStateOf("") }
    fun add() {
        val name = typed.trim()
        if (name.isNotEmpty() && chosen.none { it.equals(name, ignoreCase = true) }) chosen += name
        typed = ""
    }
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        scrollable = true,
        title = {
            Text(
                stringResource(R.string.tag_names_keep),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        },
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
            TextButton(
                onClick = {
                    add()
                    onSave(chosen.toList())
                }
            ) {
                Text(stringResource(R.string.save))
            }
        },
    ) {
        if (chosen.isEmpty()) {
            Text(
                text = stringResource(R.string.tag_names_keep_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        chosen.forEach { name ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
            ) {
                Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { chosen.remove(name) }) {
                    // The name said with it: TalkBack read "Remove" on every one.
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.tag_names_remove, name))
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
        ) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                label = { Text(stringResource(R.string.tag_names_keep_field)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { add() }, enabled = typed.isNotBlank()) {
                Text(stringResource(R.string.tag_names_add))
            }
        }
    }
}

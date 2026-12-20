/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.TogetherNameKey
import com.dd3boh.outertune.constants.TogetherPhotoKey
import com.dd3boh.outertune.together.RoomColours
import com.dd3boh.outertune.together.RoomName
import com.dd3boh.outertune.together.RoomPhoto
import com.dd3boh.outertune.together.RoomPictures
import com.dd3boh.outertune.together.RoomProfile
import com.dd3boh.outertune.together.RoomProfileStore
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Your room profile (Unreleased.ROOM_PROFILE, his pick of 20 Dec 2026, option C): the name the others in a room see, a photo
 * of your choosing or none, and one of eight colours for your circle without a photo and for the pill under your emojis,
 * with your circle beside the name as it will look. At your first room, in place of the name alone ([firstRoom]: Continue
 * goes on into the room), from your own circle in a room, and from Settings > Listen together (Save). The layout of the
 * Profiles dialog: the circle and the name, then what to pick, then the buttons. [onDone] has the name as kept, once it is.
 *
 * The photo comes from Android's photo picker, which asks for no permission and shows the app only the one picture chosen.
 * It is made anew here, small, with nothing of the file it came from (RoomPictures.make), and never picked for anyone.
 */
@Composable
internal fun RoomProfileDialog(firstRoom: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // What is kept, read as the box opens: the name as it was typed, the colour, picked at random the first time, the photo.
    val kept by produceState<Kept?>(null) {
        val prefs = context.dataStore.data.first()
        val photo = withContext(Dispatchers.Default) { RoomProfileStore.photoOf(prefs[TogetherPhotoKey]) }
        value = Kept(prefs[TogetherNameKey].orEmpty(), RoomProfileStore.colour(context), photo)
    }
    val start = kept ?: return
    var name by rememberSaveable { mutableStateOf(start.name) }
    var colour by rememberSaveable { mutableIntStateOf(start.colour) }
    var photo by rememberSaveable { mutableStateOf(start.photo) }
    var making by remember { mutableStateOf(false) }
    val picture by produceState<ImageBitmap?>(null, photo) { value = photo?.let { withContext(Dispatchers.Default) { photoPicture(it) } } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        making = true
        scope.launch {
            // On the colour where the picture is see-through: a logo shows on it as the letter would.
            val made = withContext(Dispatchers.IO) { RoomPictures.make(context.contentResolver, uri, RoomColours.FILLS[colour].toInt()) }
            making = false
            if (made != null) photo = made else Toaster.show(context, R.string.together_profile_photo_failed)
        }
    }
    // Left empty out of a first room, the phone's model is what the others see, as before.
    val model = remember { phoneModel() }
    val shown = RoomName.clean(name).ifEmpty { if (firstRoom) "" else model }
    val ready = !making && (!firstRoom || RoomName.clean(name).isNotEmpty())
    fun done() {
        if (!ready) return
        scope.launch {
            RoomProfileStore.save(context, name, colour, photo)
            onDone(RoomName.clean(name))
        }
    }
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        title = { Text(stringResource(R.string.together_profile_title), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) },
        scrollable = true,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = ::done, enabled = ready) {
                Text(stringResource(if (firstRoom) R.string.together_name_continue else R.string.save))
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            RoomCircle(shown, colour, size = 56.dp, photo = picture)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(RoomName.MOST) },
                placeholder = { Text(if (firstRoom) stringResource(R.string.together_name_setting) else model, maxLines = 1) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }),
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            FilledTonalButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !making,
            ) {
                if (making) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.together_profile_choose_photo))
            }
            if (photo != null && !making) {
                TextButton(onClick = { photo = null }) { Text(stringResource(R.string.together_profile_remove_photo)) }
            }
        }
        Text(
            text = stringResource(R.string.together_profile_colour),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        )
        // Two rows of four, as the box was drawn: eight in one line run off a phone's width.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = 4,
            modifier = Modifier.padding(horizontal = 16.dp).selectableGroup(),
        ) {
            for (choice in 0 until RoomColours.COUNT) {
                ColourDot(choice, chosen = choice == colour, onClick = { colour = choice })
            }
        }
        Text(
            text = stringResource(R.string.together_profile_photo_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )
    }
}

/** What the box opens with: the name as typed, the colour, the photo made when it was chosen. */
private class Kept(val name: String, val colour: Int, val photo: ByteArray?)

/** One colour to pick, 40 dp: the chosen one ringed and ticked. TalkBack reads it as "Colour 3 of 8", chosen or not. */
@Composable
private fun ColourDot(choice: Int, chosen: Boolean, onClick: () -> Unit) {
    val said = stringResource(R.string.together_profile_colour_of, choice + 1, RoomColours.COUNT)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(RoomColours.FILLS[choice]))
            .then(if (chosen) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
            .semantics {
                selected = chosen
                contentDescription = said
            }
            .clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(RoomColours.INKS[choice]))
    }
}

/**
 * Someone's circle in their room profile, [size] across: their [photo], or the first letters of [name] in the ink of their
 * [colour] (RoomColours). The box's own and the one in Settings; the room draws its people's itself (TogetherDialog's
 * Person), ring and star around them.
 */
@Composable
internal fun RoomCircle(name: String, colour: Int, size: Dp, modifier: Modifier = Modifier, photo: ImageBitmap? = null) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(RoomColours.FILLS[colour])),
    ) {
        if (photo != null) {
            Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        } else if (name.isNotEmpty()) {
            Text(
                initials(name),
                style = if (size >= 48.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium,
                color = Color(RoomColours.INKS[colour]),
                maxLines = 1,
                // Drawn only: the name beside it is what is read.
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/** [jpeg], a photo made on this phone (RoomPictures.make), as a picture to draw: checked and read as any photo from a room is. */
internal fun photoPicture(jpeg: ByteArray): ImageBitmap? =
    (RoomPhoto.check(jpeg) as? RoomPhoto.Clean)?.let(RoomPictures::picture)?.asImageBitmap()

/**
 * This phone's room profile as kept, and again as it changes; null until it is read. Its colour is picked first when none is
 * yet (RoomProfileStore.colour), so that the circle has the one colour from the start: shown before, the name's stood in for
 * a moment, and the box then opened on another (Settings, 20 Dec 2026).
 */
@Composable
internal fun rememberRoomProfile(): RoomProfile? {
    val context = LocalContext.current
    return produceState<RoomProfile?>(null, context) {
        RoomProfileStore.colour(context)
        RoomProfileStore.flow(context).collect { value = it }
    }.value
}

/** The picture of the photo kept as [text] (RoomProfile.photo), read off the main thread; null for none. */
@Composable
internal fun rememberKeptPhoto(text: String?): ImageBitmap? = produceState<ImageBitmap?>(null, text) {
    value = text?.let { withContext(Dispatchers.Default) { RoomProfileStore.photoOf(it)?.let(::photoPicture) } }
}.value

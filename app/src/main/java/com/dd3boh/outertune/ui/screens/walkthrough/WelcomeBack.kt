/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.walkthrough

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dd3boh.outertune.R
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.utils.LocalGlassPlain
import com.dd3boh.outertune.constants.PlayerLiquidGlassKey
import com.dd3boh.outertune.utils.rememberPreference
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue

/**
 * The welcome back page: what is new since somebody was last here, and a way to each thing.
 *
 * The tour points at controls, which is the right way to teach where a button is and no way at all
 * to say that there is a widget now, or a history, or a setting three screens down. After an update
 * a returning user used to get the tour's one or two new bubbles and nothing else. This is the page
 * those belong on: every new thing in a line, each with one button that leads to it.
 *
 * "Show me" does not describe the thing again. It closes this page and takes the tour to where the
 * thing lives, by the way somebody would go there themselves, and then comes back here. So the page
 * is the place to come back to, and what has been looked at is ticked off.
 *
 * The walk round Settings sits at the end whatever is new, because Settings is where people get
 * lost, and more so after an update has added to it.
 *
 * It does not open by itself. It is a whole page, and opening on it after every update put it
 * between somebody and their music. A line at the top of Home says it is there ([WelcomeBanner]),
 * and About has it at any time.
 *
 * A dialog over the app and not a destination, like the questions screen it comes after: the tour
 * it starts needs the real screens underneath, and a destination would be one of them.
 *
 * Its window is laid out over the whole screen (decorFitsSystemWindows = false). Left to fit
 * inside the system bars it stopped at the top of the navigation bar, and the app's own bar, which
 * is drawn under that, showed through below the page. So the page now reaches the bottom edge and
 * keeps its content clear of the bars itself. The top is left as it was, starting under the status
 * bar, so that nothing changes behind the status bar's icons.
 *
 * For a screen reader the window is named, each button says which thing it is for, since seven
 * buttons all reading "Show me" tell nobody apart, and the titles that head a group are headings.
 *
 * @param things what to list, newest first (newThingsFor)
 * @param seen the ids already looked at, kept until every new thing has been or the card is dismissed
 * @param returning false when it was opened from Settings by somebody who has not just updated,
 *   and the words then do not pretend otherwise
 */
@Composable
fun WelcomeBack(
    things: List<NewThing>,
    seen: Set<String>,
    returning: Boolean,
    onShow: (NewThing) -> Unit,
    onShowSettings: () -> Unit,
    onDone: () -> Unit,
) {
    // With Liquid glass on, the close button is frosted over the page itself: the page is a window
    // of its own, so it records its own content as the backdrop rather than the app's. Drawn without
    // the glass (LocalGlassPlain), the plain button in the same place, as with Liquid glass off.
    val liquidGlassOn by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)
    val liquidGlass = liquidGlassOn && !LocalGlassPlain.current
    val pageBackdrop = rememberLayerBackdrop()
    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
            windowTitle = stringResource(R.string.welcome_back_title),
        )
    ) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                // Not recorded while the glass is still (Battery use on Saver): the button does not read it then.
                .then(if (liquidGlass && !LocalGlassStill.current) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                .fillMaxSize()
                // Outside the scroll, so that nothing of the page is ever drawn under the
                // navigation bar. Inside it the room for the bar came only at the end of the
                // page, and until somebody had scrolled that far whatever stood at the bottom
                // edge lay under the bar: on a page a little longer than the screen that was
                // Done, with the gesture line through the word. The colour under the bar is the
                // surface's, which fills the window.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(vertical = 32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WavingHand,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(80.dp)
                    .padding(16.dp),
            )
            Text(
                text = stringResource(R.string.welcome_back_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .semantics { heading() }
            )
            Text(
                text = stringResource(if (returning) R.string.welcome_back_body else R.string.welcome_back_everything),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )

            // One block for each release, newest first, which is the order the list is in.
            var release: String? = null
            for (thing in things) {
                if (thing.release != release) {
                    release = thing.release
                    Text(
                        text = stringResource(R.string.welcome_back_release, thing.release),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 4.dp)
                            .semantics { heading() }
                    )
                }
                ThingCard(
                    icon = thing.icon,
                    title = stringResource(thing.title),
                    body = stringResource(thing.body),
                    action = when (thing.action) {
                        NewThingAction.ADD_WIDGET -> R.string.welcome_back_add_widget
                        // Where the tile cannot be asked for, the home screen button is.
                        NewThingAction.ADD_TILE ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) R.string.welcome_back_add_tile
                            else R.string.welcome_back_add_widget
                        NewThingAction.SHOW -> R.string.welcome_back_show
                        NewThingAction.NONE -> null
                    }?.let { stringResource(it) },
                    done = thing.id in seen,
                    onClick = { onShow(thing) },
                )
            }

            Spacer(Modifier.size(12.dp))
            ThingCard(
                icon = Icons.Rounded.Explore,
                title = stringResource(R.string.welcome_back_settings_title),
                body = stringResource(R.string.welcome_back_settings_body),
                action = stringResource(R.string.welcome_back_settings_show),
                done = SETTINGS_WALK in seen,
                // Not under any release's heading: it is a group of its own, of one.
                heading = true,
                onClick = onShowSettings,
            )

            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                Text(stringResource(R.string.welcome_back_done))
            }
        }
        // A way out that stays where it is, whatever has been scrolled: Done is at the very end of
        // the page, a long way down on a phone, and the page had no other button to leave it by
        // (his word, 14 Oct 2026). Over the page, so it has a background of its own.
        FilledTonalIconButton(
            onClick = onDone,
            colors = if (liquidGlass) IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Transparent)
            else IconButtonDefaults.filledTonalIconButtonColors(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(12.dp)
                .then(
                    // Frosted as the player's own buttons are: blur and vibrancy under a wash of the
                    // button's colour, and no rim, which made small controls read as outlines.
                    if (liquidGlass) Modifier
                        .clip(CircleShape)
                        // Still on Saver: the wash alone, nothing behind it blurred.
                        .then(if (LocalGlassStill.current) Modifier else Modifier.drawBackdrop(
                            backdrop = pageBackdrop,
                            shape = { CircleShape },
                            effects = {
                                vibrancy()
                                blur(10.dp.toPx())
                            },
                            highlight = { null },
                            shadow = { null },
                        ))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f), CircleShape)
                    else Modifier
                ),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.welcome_back_done))
        }
        }
    }
    }
}

/** The id the walk round Settings is ticked off under, beside the ids of the new things. */
const val SETTINGS_WALK = "settings_walk"

/**
 * The line at the top of Home that says there are new things to see, for somebody back after an
 * update (welcomeCardFor). The page above used to open by itself, and this is what is left of
 * that: it opens from here, or the cross sends the line away, and neither has to happen.
 *
 * The shape of the announcement's banner and the question's, which it sits with and can appear
 * beside, and a third colour for the reason those two differ: a notice, a question and a word
 * from the app itself should be told apart at a glance. One line where they have two, because
 * there is nothing to add to it. "See" is a button of its own, since the line does not say that
 * a tap opens anything, and the rest of the card opens the page as well, as theirs do.
 */
@Composable
fun WelcomeBanner(
    card: WelcomeCard,
    onSee: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val since = card.since
    val line = if (since != null) pluralStringResource(R.plurals.welcome_card_since, card.count, card.count, since)
    else pluralStringResource(R.plurals.welcome_card, card.count, card.count)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSee)
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WavingHand,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(22.dp),
                )
            }

            Text(
                text = line,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                // One line wherever it fits. A large font on a narrow phone gets a second.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp, end = 4.dp)
            )

            TextButton(
                onClick = onSee,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
            ) {
                Text(stringResource(R.string.welcome_card_see))
            }

            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.welcome_card_dismiss),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

/**
 * One thing: what it is, a sentence, and the one button that leads to it. Ticked once it has been
 * looked at, and the button stays, since looking twice is allowed.
 *
 * The button shows only [action], and is read out with the [title] after it. The tick is read as
 * the button's state and not as a picture inside it.
 *
 * The button stands under the words, at their start. Beside them it took a third of the card, and
 * the sentence ran down a narrow column four or five lines long (26 Nov 2026). The icon stands at
 * the top, beside the title, where a card with a button under its words would leave it floating.
 */
@Composable
private fun ThingCard(
    icon: ImageVector,
    title: String,
    body: String,
    action: String?,
    done: Boolean,
    heading: Boolean = false,
    onClick: () -> Unit,
) {
    val actionForThis = action?.let { stringResource(R.string.welcome_back_action_for, it, title) }
    val seenState = stringResource(R.string.welcome_back_seen)
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                // The title's first line centred on the icon: 24 of line height beside 28.
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = if (heading) Modifier.semantics { heading() } else Modifier,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (action != null && actionForThis != null) {
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = onClick,
                        modifier = Modifier
                            .widthIn(min = 64.dp)
                            .semantics {
                                contentDescription = actionForThis
                                if (done) stateDescription = seenState
                            }
                    ) {
                        if (done) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(action)
                    }
                }
            }
        }
    }
}

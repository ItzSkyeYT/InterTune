package com.dd3boh.outertune.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import com.dd3boh.outertune.ui.theme.cinematic.CinematicEmptyState

/**
 * The "nothing here" state every list uses.
 *
 * The drawing lives in [CinematicEmptyState]; this keeps the app's long-standing signature (a
 * drawable or a vector icon and one line of text) so the hundred call sites did not have to
 * change when the design system arrived. One implementation means a future change to the empty
 * state reaches all of them at once.
 */
@Composable
fun EmptyPlaceholder(
    @DrawableRes icon: Int,
    text: String,
    modifier: Modifier = Modifier,
) {
    CinematicEmptyState(
        painter = painterResource(icon),
        title = text,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
fun EmptyPlaceholder(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    CinematicEmptyState(
        icon = icon,
        title = text,
        modifier = modifier.fillMaxSize(),
    )
}

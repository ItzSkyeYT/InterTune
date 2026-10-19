/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.Phone
import dev.skye.intertune.wear.sample.SampleCovers
import kotlin.math.cos
import kotlin.math.sin

/**
 * A cover drawn by code: a colour field and one shape, on a 100 by 100 grid. The made-up phone of
 * the previews and the pictures shows these, so no real cover and nobody's library is ever in a
 * picture of the app.
 */
data class DrawnCover(val from: Color, val to: Color, val angle: Float, val shape: CoverShape)

sealed interface CoverShape {
    val color: Color

    data class Circle(val x: Float, val y: Float, val r: Float, override val color: Color) : CoverShape

    data class Box(val x: Float, val y: Float, val w: Float, val h: Float, val corner: Float, override val color: Color) : CoverShape

    /** A bar right across, turned by [rotation] degrees. */
    data class Band(val y: Float, val h: Float, val rotation: Float, override val color: Color) : CoverShape

    data class Diamond(val x: Float, val y: Float, val r: Float, override val color: Color) : CoverShape

    data class Triangle(val x: Float, val y: Float, val r: Float, override val color: Color) : CoverShape

    data class Ring(val x: Float, val y: Float, val r: Float, val width: Float, override val color: Color) : CoverShape
}

/** The phone the screens take covers from: none in a preview drawn without one, which draws the made-up set. */
val LocalPhone = staticCompositionLocalOf<Phone?> { null }

/** The size a row's cover is asked for, and a screen's: 32 dp at the watch's density, and the backdrop's. */
private const val ROW_PX = 64
private const val SCREEN_PX = 192

/**
 * The cover for [artId]: the phone's, once it has come, a plain tile until then; or with the
 * made-up phone, drawn by code from the made-up set, or one made from the id itself.
 */
@Composable
fun Cover(artId: String, size: Dp, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(size / 4)) {
    val phone = LocalPhone.current
    if (phone == null || phone.drawnCovers) {
        val cover = SampleCovers.forArt(artId)
        Canvas(modifier.size(size).clip(shape)) { drawCover(cover) }
        return
    }
    val px = if (size <= 48.dp) ROW_PX else SCREEN_PX
    PhoneCover(phone, artId, px, modifier.size(size).clip(shape))
}

/** The cover filling the screen behind Now playing (look A). */
@Composable
fun CoverBackdrop(artId: String, modifier: Modifier = Modifier) {
    val phone = LocalPhone.current
    if (phone == null || phone.drawnCovers) {
        val cover = SampleCovers.forArt(artId)
        Canvas(modifier.clip(RectangleShape)) { drawCover(cover) }
        return
    }
    PhoneCover(phone, artId, SCREEN_PX, modifier.clip(RectangleShape))
}

/** A cover the phone sends: asked for as it is first drawn, and again when the link comes back. */
@Composable
private fun PhoneCover(phone: Phone, artId: String, px: Int, modifier: Modifier) {
    val connected = phone.status == LinkStatus.OnPhone
    LaunchedEffect(artId, px, connected) { phone.requestCover(artId, px) }
    val picture = phone.cover(artId, px)
    if (picture != null) {
        Image(picture, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}

private fun DrawScope.drawCover(cover: DrawnCover) {
    val k = size.minDimension / 100f
    // The field runs along [angle] as a CSS gradient does: 0 upwards, 90 to the right.
    val radians = Math.toRadians(cover.angle - 90.0)
    val gx = (cos(radians) * 50).toFloat()
    val gy = (sin(radians) * 50).toFloat()
    drawRect(Brush.linearGradient(listOf(cover.from, cover.to), Offset((50 - gx) * k, (50 - gy) * k), Offset((50 + gx) * k, (50 + gy) * k)))
    when (val s = cover.shape) {
        is CoverShape.Circle -> drawCircle(s.color, s.r * k, Offset(s.x * k, s.y * k))
        is CoverShape.Box -> drawRoundRect(s.color, Offset(s.x * k, s.y * k), Size(s.w * k, s.h * k), CornerRadius(s.corner * k))
        is CoverShape.Band -> rotate(s.rotation, Offset(50 * k, 50 * k)) {
            drawRect(s.color, Offset(-20 * k, s.y * k), Size(140 * k, s.h * k))
        }
        is CoverShape.Diamond -> rotate(45f, Offset(s.x * k, s.y * k)) {
            drawRoundRect(s.color, Offset((s.x - s.r) * k, (s.y - s.r) * k), Size(2 * s.r * k, 2 * s.r * k), CornerRadius(3 * k))
        }
        is CoverShape.Triangle -> drawPath(
            Path().apply {
                moveTo(s.x * k, (s.y - s.r) * k)
                lineTo((s.x + s.r) * k, (s.y + s.r * 0.8f) * k)
                lineTo((s.x - s.r) * k, (s.y + s.r * 0.8f) * k)
                close()
            },
            s.color,
        )
        is CoverShape.Ring -> drawCircle(s.color, s.r * k, Offset(s.x * k, s.y * k), style = Stroke(s.width * k))
    }
}

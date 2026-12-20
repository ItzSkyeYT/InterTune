/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import com.dd3boh.outertune.utils.PlaylistCovers
import java.io.ByteArrayOutputStream

/**
 * The Android side of a room profile's photos (RoomPhoto, Unreleased.ROOM_PROFILE): one that came, read into a picture to draw,
 * and one's own, made from the picture the person chose. Off the main thread, both.
 */
object RoomPictures {
    /** The most pixels a chosen picture may have: a 200 megapixel camera's photo, past which it is no photo of anyone. */
    private const val MOST_PICKED_PIXELS = 200_000_000L

    /** The JPEG qualities a photo is made at, the best first, until it is no more than RoomPhoto.AIM_BYTES. */
    private val QUALITIES = listOf(85, 75, 65, 55, 45)

    /**
     * [clean], a photo [RoomPhoto.check] took, as a picture to draw, [RoomPhoto.SIDE] square; null when Android reads it any
     * other way than the check did (another kind, another size), or cannot. Its size is read first, without decoding it; then
     * it is decoded at most [RoomPhoto.MOST_SIDE] a side, never in Android's shared memory, and drawn again on a square of the
     * app's own, so that what the room keeps is a plain picture of the app's making whatever the file was.
     */
    fun picture(clean: RoomPhoto.Clean): Bitmap? = runCatching {
        val bytes = clean.bytes
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outMimeType != "image/jpeg" || bounds.outWidth != clean.width || bounds.outHeight != clean.height) return@runCatching null
        val options = BitmapFactory.Options().apply {
            inSampleSize = RoomPhoto.sampleFor(clean.width, clean.height, RoomPhoto.SIDE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
        try {
            if (decoded.width !in 1..RoomPhoto.MOST_SIDE || decoded.height !in 1..RoomPhoto.MOST_SIDE) return@runCatching null
            square(decoded, background = android.graphics.Color.BLACK)
        } finally {
            decoded.recycle()
        }
    }.getOrNull()

    /**
     * One's own photo for rooms, from the picture at [uri] the person chose in the photo picker: its size read first, without
     * decoding it, and none past [MOST_PICKED_PIXELS]; decoded at a fraction of its size; stood as the camera held it; its
     * middle square brought down to [RoomPhoto.SIDE] on [background] where it is see-through; and encoded again here as a
     * JPEG of about [RoomPhoto.AIM_BYTES], at the best quality that fits. Nothing of the file it came from goes with it: its
     * EXIF (where it was taken, the phone, the time), its colour profile, anything hidden in it. Then checked as every photo
     * from a room is, so that what goes out is what anyone would take. Null when it can't be read or made.
     */
    fun make(resolver: ContentResolver, uri: Uri, background: Int): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0 || width.toLong() * height > MOST_PICKED_PIXELS) return@runCatching null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        }.getOrNull() ?: 1
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = RoomPhoto.sampleFor(width, height, RoomPhoto.SIDE * 2)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } ?: return@runCatching null
        val turn = PlaylistCovers.turnFor(orientation)
        val standing = if (turn == PlaylistCovers.Turn(0, false)) decoded else {
            val matrix = Matrix().apply {
                postRotate(turn.degrees.toFloat())
                if (turn.mirror) postScale(-1f, 1f)
            }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        }
        val square = square(standing, background)
        if (standing !== decoded) standing.recycle()
        decoded.recycle()
        val made = try {
            encode(square)
        } finally {
            square.recycle()
        }
        (RoomPhoto.check(made) as? RoomPhoto.Clean)?.bytes
    }.getOrNull()

    /**
     * The middle square of [from], [RoomPhoto.SIDE] across, opaque on [background]: brought down by halves first, then the
     * rest of the way, so that a photo's fine lines don't turn to steps.
     */
    private fun square(from: Bitmap, background: Int): Bitmap {
        val crop = minOf(from.width, from.height)
        var current = Bitmap.createBitmap(from, (from.width - crop) / 2, (from.height - crop) / 2, crop, crop)
        while (current.width / 2 >= RoomPhoto.SIDE) {
            val half = Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true)
            if (current !== from) current.recycle()
            current = half
        }
        val side = RoomPhoto.SIDE
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(background)
            drawBitmap(current, Rect(0, 0, current.width, current.height), Rect(0, 0, side, side), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        if (current !== from) current.recycle()
        out.setHasAlpha(false)
        return out
    }

    /** [picture] as a JPEG of about RoomPhoto.AIM_BYTES: the best quality that fits, the last tried when none does. */
    private fun encode(picture: Bitmap): ByteArray {
        var made = ByteArray(0)
        for (quality in QUALITIES) {
            made = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (made.size <= RoomPhoto.AIM_BYTES) break
        }
        return made
    }
}

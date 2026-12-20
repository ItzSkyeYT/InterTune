/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random

/**
 * A room profile's photo, each way (his condition of 20 Dec 2026: "sanitise the pictures sent and received to prevent any
 * possible security risks"). Everyone with a room's code can write in it, so every photo that comes is hostile until it is
 * checked: too big, not a JPEG, cut short, a header that says it is huge, a picture that is huge, not a picture at all,
 * empty. What is taken is rebuilt from what a decoder needs: no EXIF, no comment, nothing after its end. And the words
 * that carry photos are read as warily (TogetherMessage.Photo, PhotoAsk, Here.photo).
 */
class RoomPhotoTest {

    init {
        System.setProperty("java.awt.headless", "true")
    }

    /** A real JPEG as Java writes one: baseline, JFIF, a picture of [width] by [height] with something in it. */
    private fun jpeg(width: Int, height: Int, gray: Boolean = false, progressive: Boolean = false, quality: Float = 0.8f): ByteArray {
        val image = BufferedImage(width, height, if (gray) BufferedImage.TYPE_BYTE_GRAY else BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(0x64479C)
        g.fillRect(0, 0, width, height)
        g.color = Color(0xFFDADC)
        g.fillOval(width / 4, height / 4, width / 2, height / 2)
        g.dispose()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam
            param.compressionMode = ImageWriteParam.MODE_EXPLICIT
            param.compressionQuality = quality
            if (progressive) param.progressiveMode = ImageWriteParam.MODE_DEFAULT
            writer.write(null, IIOImage(image, null, null), param)
        }
        writer.dispose()
        return out.toByteArray()
    }

    private fun clean(bytes: ByteArray?): RoomPhoto.Clean {
        val checked = RoomPhoto.check(bytes)
        assertTrue("refused: $checked", checked is RoomPhoto.Clean)
        return checked as RoomPhoto.Clean
    }

    private fun refused(bytes: ByteArray?): RoomPhoto.Refused {
        val checked = RoomPhoto.check(bytes)
        assertTrue("taken, and should not be", checked is RoomPhoto.Refused)
        return checked as RoomPhoto.Refused
    }

    /** Where the frame (SOF0) of [bytes] starts, its marker's 0xFF. */
    private fun frameAt(bytes: ByteArray): Int = (2 until bytes.size - 1).first { bytes[it] == 0xFF.toByte() && bytes[it + 1] == 0xC0.toByte() }

    /** A segment of [code] carrying [body]. */
    private fun segment(code: Int, body: ByteArray): ByteArray =
        byteArrayOf(0xFF.toByte(), code.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body

    /** [bytes] with [extra] put right after its start. */
    private fun withAfterStart(bytes: ByteArray, extra: ByteArray) = bytes.copyOfRange(0, 2) + extra + bytes.copyOfRange(2, bytes.size)

    private fun contains(haystack: ByteArray, needle: ByteArray) =
        (0..haystack.size - needle.size).any { at -> needle.indices.all { haystack[at + it] == needle[it] } }

    @Test
    fun `a photo as the app makes it is taken, and stays the same picture`() {
        for ((w, h) in listOf(128 to 128, 1 to 1, 16 to 9, 256 to 256, 200 to 120, 120 to 256)) {
            val photo = jpeg(w, h)
            val taken = clean(photo)
            assertEquals("$w x $h", w, taken.width)
            assertEquals("$w x $h", h, taken.height)
            // It still reads as the same picture.
            val read = ImageIO.read(ByteArrayInputStream(taken.bytes))
            assertEquals(w, read.width)
            assertEquals(h, read.height)
            // And a photo taken is taken again unchanged: what goes out is what anyone would take.
            assertArrayEquals(taken.bytes, clean(taken.bytes).bytes)
        }
        assertEquals(64, clean(jpeg(64, 64, gray = true)).width)
    }

    @Test
    fun `nothing at all is no photo`() {
        assertEquals(RoomPhoto.Refused.EMPTY, refused(null))
        assertEquals(RoomPhoto.Refused.EMPTY, refused(ByteArray(0)))
    }

    @Test
    fun `more than the most a photo can be is refused before it is read`() {
        assertEquals(RoomPhoto.Refused.TOO_BIG, refused(ByteArray(RoomPhoto.MOST_BYTES + 1) { 0xFF.toByte() }))
        // A real JPEG, made big with a comment: refused by its size, not let through for its looks.
        val big = withAfterStart(jpeg(64, 64), segment(0xFE, ByteArray(RoomPhoto.MOST_BYTES) { 'x'.code.toByte() }))
        assertTrue(big.size > RoomPhoto.MOST_BYTES)
        assertEquals(RoomPhoto.Refused.TOO_BIG, refused(big))
        assertEquals(RoomPhoto.Refused.TOO_BIG, refused(ByteArray(10_000_000)))
    }

    @Test
    fun `anything that does not start as a JPEG does is refused`() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(64)
        val webp = "RIFF$\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1) + ByteArray(64)
        val gif = "GIF89a".toByteArray() + ByteArray(64)
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".toByteArray()
        val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64)
        val heif = byteArrayOf(0, 0, 0, 0x18) + "ftypheic".toByteArray() + ByteArray(64)
        val bmp = "BM".toByteArray() + ByteArray(64)
        val text = "{\"t\":\"photo\"}".toByteArray()
        val almost = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x00) + ByteArray(64)
        for (bytes in listOf(png, webp, gif, svg, zip, heif, bmp, text, almost, byteArrayOf(0xFF.toByte()), byteArrayOf(0xFF.toByte(), 0xD8.toByte()))) {
            assertEquals(String(bytes.copyOfRange(0, minOf(8, bytes.size)), Charsets.ISO_8859_1), RoomPhoto.Refused.NOT_JPEG, refused(bytes))
        }
    }

    @Test
    fun `a photo cut short anywhere is refused`() {
        val photo = jpeg(96, 96)
        for (length in 3 until photo.size) {
            val checked = RoomPhoto.check(photo.copyOfRange(0, length))
            assertTrue("cut at $length of ${photo.size}: $checked", checked is RoomPhoto.Refused)
        }
    }

    @Test
    fun `a header that says the picture is huge is refused before anything decodes it`() {
        val photo = jpeg(64, 64)
        val frame = frameAt(photo)
        // The frame's height and width, as a bomb would say them: 65535 pixels a side, a few kilobytes of file.
        for ((h, w) in listOf(65535 to 65535, 257 to 64, 64 to 257, 30000 to 1, 1 to 30000)) {
            val bomb = photo.copyOf()
            bomb[frame + 5] = (h shr 8).toByte(); bomb[frame + 6] = h.toByte()
            bomb[frame + 7] = (w shr 8).toByte(); bomb[frame + 8] = w.toByte()
            assertEquals("$h x $w", RoomPhoto.Refused.TOO_LARGE, refused(bomb))
        }
        // None, as a file whose height comes later (DNL) says it: not taken either.
        val none = photo.copyOf()
        none[frame + 5] = 0; none[frame + 6] = 0
        assertEquals(RoomPhoto.Refused.NO_SIZE, refused(none))
    }

    @Test
    fun `a real picture larger than a photo of a room is refused`() {
        assertEquals(RoomPhoto.Refused.TOO_LARGE, refused(jpeg(300, 300)))
        assertEquals(RoomPhoto.Refused.TOO_LARGE, refused(jpeg(257, 100)))
        // Larger still, it is too big in bytes before anything else is looked at.
        assertTrue(RoomPhoto.check(jpeg(2000, 2000)) is RoomPhoto.Refused)
    }

    @Test
    fun `what is not a picture is refused, whatever it starts with`() {
        val random = Random(20_12_2026)
        repeat(500) {
            val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + random.nextBytes(random.nextInt(0, 4000))
            assertTrue(RoomPhoto.check(bytes) is RoomPhoto.Refused)
        }
        // A start, and the end straight after it.
        assertTrue(RoomPhoto.check(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())) is RoomPhoto.Refused)
    }

    @Test
    fun `location, the camera, comments and colour profiles never go, only what a decoder needs is kept`() {
        val exif = segment(0xE1, "Exif\u0000\u0000GPSLatitude 48.8566 N GPSLongitude 2.3522 E Pixel 5".toByteArray(Charsets.ISO_8859_1))
        val icc = segment(0xE2, "ICC_PROFILE\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(200) { 7 })
        val xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta>secret</x:xmpmeta>".toByteArray(Charsets.ISO_8859_1))
        val comment = segment(0xFE, "made by someone at home".toByteArray())
        val photo = jpeg(64, 64)
        val dressed = withAfterStart(photo, exif + icc + xmp + comment)
        val taken = clean(dressed)
        for (word in listOf("Exif", "GPS", "48.8566", "ICC_PROFILE", "xmpmeta", "secret", "made by", "JFIF")) {
            assertFalse(word, contains(taken.bytes, word.toByteArray()))
        }
        assertTrue(taken.bytes.size < photo.size)
        val read = ImageIO.read(ByteArrayInputStream(taken.bytes))
        assertEquals(64, read.width)
        // No application segment or comment at all, of any kind.
        var at = 2
        while (at + 4 <= taken.bytes.size) {
            val code = taken.bytes[at + 1].toInt() and 0xFF
            if (code == 0xDA) break
            assertFalse("segment 0x%02X kept".format(code), code in 0xE0..0xEF || code == 0xFE)
            at += 2 + (((taken.bytes[at + 2].toInt() and 0xFF) shl 8) or (taken.bytes[at + 3].toInt() and 0xFF))
        }
    }

    @Test
    fun `bytes after the end are left out, and a picture that is also a zip is only the picture`() {
        val photo = jpeg(48, 48)
        val polyglot = photo + byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "payload.dex".toByteArray() + ByteArray(300) { 1 }
        val taken = clean(polyglot)
        assertFalse(contains(taken.bytes, "payload".toByteArray()))
        assertEquals(0xD9, taken.bytes.last().toInt() and 0xFF)
        assertEquals(0xFF, taken.bytes[taken.bytes.size - 2].toInt() and 0xFF)
    }

    @Test
    fun `other kinds of JPEG than the app sends are refused`() {
        // Progressive, as Java writes it.
        assertEquals(RoomPhoto.Refused.UNSUPPORTED, refused(jpeg(64, 64, progressive = true)))
        val photo = jpeg(64, 64)
        val frame = frameAt(photo)
        // Extended, progressive, lossless, arithmetic-coded frames, by their marker.
        for (code in listOf(0xC1, 0xC2, 0xC3, 0xC5, 0xC9, 0xCA, 0xCB, 0xCD)) {
            val other = photo.copyOf()
            other[frame + 1] = code.toByte()
            assertEquals("0x%02X".format(code), RoomPhoto.Refused.UNSUPPORTED, refused(other))
        }
        // Twelve bits, four components (CMYK).
        val twelve = photo.copyOf().also { it[frame + 4] = 12 }
        assertEquals(RoomPhoto.Refused.UNSUPPORTED, refused(twelve))
        val four = photo.copyOf().also { it[frame + 9] = 4 }
        assertTrue(RoomPhoto.check(four) is RoomPhoto.Refused)
    }

    @Test
    fun `parts out of order, twice, or past their end are refused`() {
        val photo = jpeg(64, 64)
        val frame = frameAt(photo)
        val frameLength = ((photo[frame + 2].toInt() and 0xFF) shl 8) or (photo[frame + 3].toInt() and 0xFF)
        val frameBytes = photo.copyOfRange(frame, frame + 2 + frameLength)
        // A second frame.
        assertEquals(RoomPhoto.Refused.MALFORMED, refused(withAfterStart(photo, frameBytes)))
        // A segment whose length runs past the file's end.
        val long = photo.copyOf().also { it[frame + 2] = 0x7F; it[frame + 3] = 0xFF.toByte() }
        assertEquals(RoomPhoto.Refused.TRUNCATED, refused(long))
        // A length shorter than its own two bytes.
        val short = photo.copyOf().also { it[frame + 2] = 0; it[frame + 3] = 1 }
        assertEquals(RoomPhoto.Refused.MALFORMED, refused(short))
        // A scan before any frame.
        val scan = (2 until photo.size - 1).first { photo[it] == 0xFF.toByte() && photo[it + 1] == 0xDA.toByte() }
        val noFrame = photo.copyOfRange(0, frame) + photo.copyOfRange(frame + 2 + frameLength, photo.size)
        assertTrue(scan > frame)
        assertEquals(RoomPhoto.Refused.MALFORMED, refused(noFrame))
        // Thousands of empty comments: no photo has that many parts.
        val many = withAfterStart(photo, ByteArray(2_000 * 4) { i -> when (i % 4) { 0 -> 0xFF.toByte(); 1 -> 0xFE.toByte(); 2 -> 0; else -> 2 } })
        assertEquals(RoomPhoto.Refused.MALFORMED, refused(many))
    }

    @Test
    fun `a Huffman table that claims more codes than fit is refused`() {
        val photo = jpeg(64, 64)
        val table = (2 until photo.size - 1).first { photo[it] == 0xFF.toByte() && photo[it + 1] == 0xC4.toByte() }
        // Its count of codes one bit long: more than two can't be.
        val bogus = photo.copyOf().also { it[table + 5] = 3 }
        assertEquals(RoomPhoto.Refused.MALFORMED, refused(bogus))
    }

    @Test
    fun `whatever is done to a photo, the check never throws, and what it takes it takes again`() {
        val photo = jpeg(80, 80)
        val random = Random(1218)
        repeat(3_000) {
            val bent = photo.copyOf()
            repeat(random.nextInt(1, 6)) { bent[random.nextInt(2, bent.size)] = random.nextInt(256).toByte() }
            val checked = RoomPhoto.check(bent)
            if (checked is RoomPhoto.Clean) {
                assertTrue(checked.bytes.size <= bent.size)
                assertTrue(checked.width in 1..RoomPhoto.MOST_SIDE && checked.height in 1..RoomPhoto.MOST_SIDE)
                assertArrayEquals(checked.bytes, (RoomPhoto.check(checked.bytes) as RoomPhoto.Clean).bytes)
            }
        }
    }

    @Test
    fun `a photo is decoded at a fraction of its size, never smaller than it is needed`() {
        assertEquals(1, RoomPhoto.sampleFor(128, 128, 128))
        assertEquals(1, RoomPhoto.sampleFor(255, 400, 128))
        assertEquals(2, RoomPhoto.sampleFor(256, 256, 128))
        assertEquals(8, RoomPhoto.sampleFor(4000, 3000, 256))
        assertEquals(1, RoomPhoto.sampleFor(0, 0, 128))
        assertEquals(1, RoomPhoto.sampleFor(-5, 100, 128))
        assertTrue(RoomPhoto.sampleFor(Int.MAX_VALUE, Int.MAX_VALUE, 1) <= 1 shl 12)
    }

    @Test
    fun `a photo's mark is the same for the same photo in the same room, and another elsewhere`() {
        val photo = clean(jpeg(64, 64)).bytes
        val mark = RoomPhoto.mark("roomtag", photo)
        assertTrue(mark, RoomPhoto.isMark(mark))
        assertEquals(mark, RoomPhoto.mark("roomtag", photo.copyOf()))
        assertNotEquals(mark, RoomPhoto.mark("another", photo))
        assertNotEquals(mark, RoomPhoto.mark("roomtag", clean(jpeg(65, 64)).bytes))
        for (odd in listOf(null, "", "abc", "0123456789ABCDEF", "0123456789abcdeg", "0123456789abcdef0", " 123456789abcdef")) {
            assertFalse("$odd", RoomPhoto.isMark(odd))
        }
    }

    // ---- the words ----

    @Test
    fun `a photo goes in a word of its own, and comes back the same`() {
        val photo = clean(jpeg(128, 128)).bytes
        val word = TogetherMessage.encode(TogetherMessage.Photo(photo), sender = "me")
        assertTrue(word.length < RoomPhoto.MOST_TEXT + 100)
        val back = TogetherMessage.decodeFrom(word, "me") as TogetherMessage.Photo
        assertArrayEquals(photo, back.jpeg)
    }

    @Test
    fun `a photo word too long, not base64, or without its photo is dropped before its bytes are decoded`() {
        val long = "A".repeat(RoomPhoto.MOST_TEXT + 4)
        assertNull(TogetherMessage.decode("""{"t":"photo","img":"$long"}"""))
        assertNull(TogetherMessage.decode("""{"t":"photo","img":"%%%not base64%%%"}"""))
        assertNull(TogetherMessage.decode("""{"t":"photo"}"""))
        assertNull(TogetherMessage.decode("""{"t":"photo","img":12}"""))
        assertNull(TogetherMessage.decode("""{"t":"photo","img":""}"""))
        // What the bytes are is the check's to say (RoomPhoto.check), not the word's: a word says nothing of size or kind.
        val notAPhoto = TogetherMessage.decode("""{"t":"photo","img":"${"not a photo".toByteArray().toByteString().base64()}","type":"image/jpeg","w":1,"h":1}""")
        assertTrue(notAPhoto is TogetherMessage.Photo)
        assertTrue(RoomPhoto.check((notAPhoto as TogetherMessage.Photo).jpeg) is RoomPhoto.Refused)
    }

    @Test
    fun `asking for someone's photo names them, and nothing else`() {
        val word = TogetherMessage.encode(TogetherMessage.PhotoAsk("ab12"), sender = "me")
        assertEquals(TogetherMessage.PhotoAsk("ab12"), TogetherMessage.decodeFrom(word, "me"))
        assertNull(TogetherMessage.decode("""{"t":"photoask"}"""))
    }

    @Test
    fun `the word that says you're there carries the photo's mark, never the photo, and only a real mark is read`() {
        val mark = "0123456789abcdef"
        val with = TogetherMessage.encode(TogetherMessage.Here("Ana", owner = false, colour = 2, photo = mark))
        assertTrue(with, "\"photo\":\"$mark\"" in with)
        assertTrue(with.length < 200)
        assertEquals(mark, (TogetherMessage.decode(with) as TogetherMessage.Here).photo)
        assertFalse("\"photo\"" in TogetherMessage.encode(TogetherMessage.Here("Ana", owner = false)))
        for (odd in listOf("\"x\"", "\"0123456789ABCDEF\"", "12", "true", "\"${"a".repeat(5000)}\"")) {
            val here = TogetherMessage.decode("""{"t":"here","name":"Ana","owner":false,"photo":$odd}""") as TogetherMessage.Here
            assertNull(odd, here.photo)
        }
    }

    @Test
    fun `an InterTune before profiles drops the photo words unread, as any word it does not know`() {
        // decode is the same for every word: a kind it does not know is null, and the room passes over it before anything
        // else (TogetherSession.onEvent). The photo words are new kinds, so a build before them never reads one.
        assertNull(TogetherMessage.decode("""{"t":"photo2","img":"AAAA"}"""))
        val word = TogetherMessage.encode(TogetherMessage.Photo(clean(jpeg(32, 32)).bytes))
        assertTrue(word.startsWith("{\"t\":\"photo\""))
    }

    // ---- where a photo goes in the app ----

    private val main = java.io.File("src/main/java/com/dd3boh/outertune")
    private fun source(path: String) = java.io.File(main, path).readText()

    /** [text] without its comments, so that a sentence naming a call is not taken for one. */
    private fun code(text: String) = text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `a photo that came is checked before anything decodes it, off the main thread, and Android must read it as the check did`() {
        val session = code(source("together/TogetherSession.kt"))
        val take = session.substringAfter("private fun takePhoto(").substringBefore("\n    }\n")
        assertTrue(take, "withContext(Dispatchers.Default)" in take)
        assertTrue(take, take.indexOf("RoomPhoto.check(jpeg)") in 0 until take.indexOf("RoomPictures::picture"))
        // Only with the flag, and a few times a minute from each phone at most.
        assertTrue("is TogetherMessage.Photo -> if (Unreleased.ROOM_PROFILE && faces.mayLook(from, now)) takePhoto(from, message.jpeg)" in session)
        val pictures = code(source("together/RoomPictures.kt"))
        val picture = pictures.substringAfter("fun picture(").substringBefore("fun make(")
        assertTrue(picture, picture.indexOf("inJustDecodeBounds = true") in 0 until picture.indexOf("inSampleSize"))
        assertTrue(picture, "bounds.outMimeType != \"image/jpeg\" || bounds.outWidth != clean.width || bounds.outHeight != clean.height" in picture)
        // One's own goes through the same check before it is kept or sent.
        assertTrue("(RoomPhoto.check(made) as? RoomPhoto.Clean)?.bytes" in pictures)
    }

    @Test
    fun `nothing of a photo is written to storage, handed to another app, or logged`() {
        for (path in listOf("together/RoomPhoto.kt", "together/RoomPictures.kt")) {
            val text = code(source(path))
            for (call in listOf("File(", "FileOutputStream", "openFileOutput", "Intent(", "startActivity", "MediaStore", "insert(", "Log.", "println", "writeBytes")) {
                assertFalse("$call in $path", call in text)
            }
        }
        // The session says why a photo was refused by the reason's name and the start of the sender's key alone.
        val session = code(source("together/TogetherSession.kt"))
        val logged = Regex("""Log\.[a-z]\(TAG, "([^"]*photo[^"]*)"""").findAll(session).map { it.groupValues[1] }.toList()
        assertTrue(logged.toString(), logged.isNotEmpty())
        for (line in logged) assertFalse(line, "jpeg" in line || "bytes" in line || "mark" in line || "picture" in line)
        // Pictures that came live in the room's memory: none goes into the image cache, which keeps files.
        val dialog = code(source("ui/dialog/TogetherDialog.kt")) + code(source("ui/dialog/RisingReactions.kt"))
        assertFalse(Regex("""AsyncImage\([^)]*photo""").containsMatchIn(dialog))
    }

    @Test
    fun `the word that says you're there never carries the photo itself`() {
        val protocol = code(source("together/TogetherProtocol.kt"))
        val here = protocol.substringAfter("is Here -> buildJsonObject {").substringBefore("\n            }")
        assertTrue(here, "message.photo?.takeIf { RoomPhoto.isMark(it) }?.let { put(\"photo\", it) }" in here)
        assertFalse(here, "jpeg" in here || "base64" in here)
    }

    // ---- who shows which photo ----

    @Test
    fun `a photo is shown while its person says they have one, and asked for when it does not come`() {
        val faces = RoomFaces<String>()
        val mark = "0123456789abcdef"
        faces.said("ana", colour = 1, photo = mark, now = 0)
        assertNull(faces.pictureOf("ana"))
        // Not asked at once: it is on its way (PhotoOut.newcomer).
        assertEquals(emptyList<String>(), faces.toAsk(1_000))
        assertEquals(listOf("ana"), faces.toAsk(RoomFaces.ASK_AFTER_MS))
        faces.asked("ana", RoomFaces.ASK_AFTER_MS)
        assertEquals(emptyList<String>(), faces.toAsk(RoomFaces.ASK_AFTER_MS + 1_000))
        faces.got("ana", mark, "ana's photo")
        assertEquals("ana's photo", faces.pictureOf("ana"))
        assertEquals(emptyList<String>(), faces.toAsk(60_000))
        // Taken away: their next word says none, and none is shown.
        faces.said("ana", colour = 1, photo = null, now = 70_000)
        assertNull(faces.pictureOf("ana"))
        // A photo that comes late, after they said they have none, is not shown.
        faces.got("ana", mark, "late")
        assertNull(faces.pictureOf("ana"))
    }

    @Test
    fun `asking stops after a few tries, and never again for a photo that was refused`() {
        val faces = RoomFaces<String>()
        val mark = "00000000000000aa"
        faces.said("leo", colour = null, photo = mark, now = 0)
        var asked = 0
        var now = 0L
        while (now < 10 * 60_000L) {
            if ("leo" in faces.toAsk(now)) {
                faces.asked("leo", now)
                asked++
            }
            now += 1_000
        }
        assertEquals(RoomFaces.ASKS_MOST, asked)
        faces.said("zoe", colour = null, photo = mark, now = 0)
        faces.refused("zoe", mark)
        assertFalse("zoe" in faces.toAsk(60_000))
        // A new photo of theirs is asked for again.
        faces.said("zoe", colour = null, photo = "00000000000000bb", now = 60_000)
        assertTrue("zoe" in faces.toAsk(60_000 + RoomFaces.ASK_AFTER_MS))
    }

    @Test
    fun `no phone can make this one look at photos all the time`() {
        val faces = RoomFaces<String>()
        var took = 0
        for (now in 0L until 60_000L step 100) if (faces.mayLook("eve", now)) took++
        assertEquals(RoomFaces.LOOKS_EACH, took)
        // Many keys at once (a stranger with the code, coming in under new ones): all of them together, a few more.
        val all = (0 until 1_000).count { faces.mayLook("k$it", 120_000L + it) }
        assertEquals(RoomFaces.LOOKS_ALL, all)
    }

    @Test
    fun `only so many photos are held, and those of people gone are let go`() {
        val faces = RoomFaces<String>()
        for (i in 0 until 100) faces.got("k$i", "0123456789abcdef", "p$i")
        assertEquals(RoomFaces.HELD_MOST, (0 until 100).count { faces.pictureOf("k$it") != null })
        faces.keep(setOf("k0"))
        assertEquals("p0", faces.pictureOf("k0"))
        assertNull(faces.pictureOf("k1"))
    }

    // ---- when this phone's photo goes ----

    @Test
    fun `one's photo goes once for newcomers who come together, after a moment`() {
        val out = PhotoOut()
        out.newcomer(0)
        out.newcomer(200)
        out.newcomer(900)
        assertFalse(out.due(PhotoOut.NEWCOMER_WAIT_MS - 1))
        assertTrue(out.due(PhotoOut.NEWCOMER_WAIT_MS))
        assertFalse("to the few relays that carry the room", out.toEveryRelay)
        out.sent(PhotoOut.NEWCOMER_WAIT_MS)
        assertFalse(out.due(PhotoOut.NEWCOMER_WAIT_MS + 60_000))
    }

    @Test
    fun `as this phone joins, its photo goes once for everyone who was there, and once for each who comes after`() {
        val out = PhotoOut()
        out.joined(0)
        // The others there, heard for the first time one after the other: the same word reaches them all.
        out.joined(2_000)
        out.joined(9_000)
        assertFalse(out.due(PhotoOut.JOIN_WAIT_MS - 1))
        assertTrue(out.due(PhotoOut.JOIN_WAIT_MS))
        out.sent(PhotoOut.JOIN_WAIT_MS)
        out.joined(20_000)
        assertFalse(out.due(60_000))
        out.newcomer(60_000)
        assertTrue(out.due(60_000 + PhotoOut.NEWCOMER_WAIT_MS))
    }

    @Test
    fun `a change goes at once, an ask to every relay, and never more often than the gap`() {
        val out = PhotoOut()
        out.changed(10_000)
        assertTrue(out.due(10_000))
        out.sent(10_000)
        assertTrue(out.asked("ana", 11_000))
        assertFalse("within the gap", out.due(12_000))
        assertTrue(out.due(10_000 + PhotoOut.GAP_MS))
        assertTrue(out.toEveryRelay)
        out.sent(10_000 + PhotoOut.GAP_MS)
        assertFalse(out.toEveryRelay)
        // The same phone asking again soon is not answered again.
        assertFalse(out.asked("ana", 20_000))
        assertTrue(out.asked("ana", 11_000 + PhotoOut.ASK_EVERY_MS))
    }

    @Test
    fun `whatever others do, the photo goes a dozen times in ten minutes at most`() {
        val out = PhotoOut()
        var sent = 0
        var now = 0L
        while (now < PhotoOut.WINDOW_MS) {
            out.newcomer(now)
            out.asked("k$now", now)
            if (out.due(now)) {
                out.sent(now)
                sent++
            }
            now += 250
        }
        assertEquals(PhotoOut.MOST_IN_WINDOW, sent)
        // No photo any more: nothing goes.
        out.nothing()
        assertFalse(out.due(now + PhotoOut.WINDOW_MS))
    }
}

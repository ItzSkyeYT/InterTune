package com.dd3boh.outertune.utils

import android.content.Context
import com.dd3boh.outertune.R
import android.net.Uri
import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.ArtistEntity
import java.math.BigInteger
import java.security.MessageDigest
import kotlin.math.absoluteValue

/*
IMPORTANT: Put any string utils that require composable in outertne/ui/utils/StringUtils.kt
 */

fun makeTimeString(duration: Long?): String {
    if (duration == null || duration < 0) return ""
    var sec = duration / 1000
    val day = sec / 86400
    sec %= 86400
    val hour = sec / 3600
    sec %= 3600
    val minute = sec / 60
    sec %= 60
    return when {
        day > 0 -> "%d:%02d:%02d:%02d".format(day, hour, minute, sec)
        hour > 0 -> "%d:%02d:%02d".format(hour, minute, sec)
        else -> "%d:%02d".format(minute, sec)
    }
}

/**
 * The queue's total under its position. A song whose length YouTube never gave (-1, as some songs
 * the phone picks for a radio have) is left out of the sum, and a "+" then says the queue runs
 * longer than that, rather than a total that looks exact and is short.
 */
fun queueLengthText(lengths: List<Int>): String {
    val known = lengths.filter { it > 0 }
    if (known.isEmpty() && lengths.isNotEmpty()) return "–:––"
    val total = makeTimeString(known.sumOf { it.toLong() } * 1000L)
    return if (known.size < lengths.size) "$total+" else total
}

fun md5(str: String): String {
    val md = MessageDigest.getInstance("MD5")
    return BigInteger(1, md.digest(str.toByteArray())).toString(16).padStart(32, '0')
}

fun joinByBullet(vararg str: String?) =
    str.filterNot {
        it.isNullOrEmpty()
    }.joinToString(separator = " • ")

/** Spaces that already hold the words either side together: the no-break space, the figure space, the narrow one French numbers use. */
private val NON_BREAKING_SPACES = setOf('\u00A0', '\u2007', '\u202F')

/**
 * [facts] in one line as [joinByBullet] joins them, for a line that may wrap and must stay readable when it does (the
 * line under an album's title: "2013 • Electronic • 13 songs • 1 h 14 min"): it breaks only between two facts, never
 * inside one ("1 h" / "14 min", "Hip-" / "Hop"). Each fact's spaces become no-break spaces, a word joiner follows each
 * of its hyphens, and each bullet stays at the end of the fact before it, so the only space a line can break at is the
 * one after a bullet. Empty facts are left out.
 */
fun joinFacts(vararg facts: String?): String =
    facts.mapNotNull { fact -> fact?.trim()?.takeIf { it.isNotEmpty() } }
        .joinToString(separator = "\u00A0• ") { fact ->
            buildString {
                for (c in fact) {
                    append(if (c.isWhitespace() && c !in NON_BREAKING_SPACES) '\u00A0' else c)
                    if (c == '-') append('\u2060')
                }
            }
        }

fun String.urlEncode(): String = Uri.encode(this)

fun fixFilePath(path: String) = "/" + path.split('/').filterNot { it.isEmpty() }.joinToString("/") + "/"

/** The units [formatFileSize] writes, smallest first, where no language gives its own. */
val FILE_SIZE_UNITS = listOf("B", "KB", "MB", "GB", "TB", "PB")

/** A size in bytes as the settings show it: 1024 to a step, the unit from [units]. */
fun formatFileSize(sizeBytes: Long, units: List<String> = FILE_SIZE_UNITS): String {
    val prefix = if (sizeBytes < 0) "-" else ""
    var result: Long = sizeBytes.absoluteValue
    var unit = 0
    while (result > 900 && unit < units.lastIndex) {
        result /= 1024
        unit++
    }
    return "$prefix$result ${units[unit]}"
}

/**
 * [formatFileSize] in the app's language: French writes o, Ko, Mo and Go (R.array.file_size_units),
 * and a French screen said MB (seen in the look of 0.13's screens, 10 Nov 2026).
 */
fun formatFileSize(context: Context, sizeBytes: Long): String {
    val units = runCatching { context.resources.getStringArray(R.array.file_size_units).toList() }.getOrNull()
    return formatFileSize(sizeBytes, units?.takeIf { it.size == FILE_SIZE_UNITS.size } ?: FILE_SIZE_UNITS)
}

/*
 * Whacko methods
 */

/**
 * Find the matching string, if not found the closest super string
 */
fun closestMatch(query: String, stringList: List<ArtistEntity>): ArtistEntity? {
    // Check for exact match first

    val exactMatch = stringList.find { query.equals(it.name.lowercase(), true) }
    if (exactMatch != null) {
        return exactMatch
    }

    // Check for query as substring in any of the strings
    val substringMatches = stringList.filter { it.name.contains(query) }
    if (substringMatches.isNotEmpty()) {
        return substringMatches.minByOrNull { it.name.length }
    }

    return null
}

/**
 * Find the matching string, if not found the closest super string
 */
fun closestAlbumMatch(query: String, stringList: List<AlbumEntity>): AlbumEntity? {
    // Check for exact match first

    val exactMatch = stringList.find { query.equals(it.title, true) }
    if (exactMatch != null) {
        return exactMatch
    }

    // Check for query as substring in any of the strings
    val substringMatches = stringList.filter { it.title.contains(query) }
    if (substringMatches.isNotEmpty()) {
        return substringMatches.minByOrNull { it.title.length }
    }

    return null
}

/**
 * Convert a number to a string representation
 *
 * The value of the number is denoted with characters from A through J. A being 0, and J being 9. This is prefixed by
 * number of digits the number has (always 2 digits, in the same representation) and succeeded with a null terminator "0"
 * In format:
 * <digit tens><digit ones><value in string form>0
 *
 *
 * For example:
 * 100          -> ADBAA0 ("AD" is "03", which represents this is a AD 3 digit number, "BAA" is "100")
 * 101          -> ADBAB0
 * 1013         -> AEBABD0
 * 9            -> ABJ0
 * 111222333444 -> BCBBBCCCDDDEEE0
 */
fun numberToAlpha(l: Long): String {
    val alphabetMap = ('A'..'J').toList()
    val weh = if (l < 0) "0" else l.toString()
    val lengthStr = if (weh.length.toInt() < 10) {
        "0" + weh.length.toInt()
    } else {
        weh.length.toInt().toString()
    }

    return (lengthStr + weh + "\u0000").map {
        if (it == '\u0000') {
            "0"
        } else {
            alphabetMap[it.digitToInt()]
        }
    }.joinToString("")
}

/**
 * Compare two version‐strings, returning:
 *   > 0 if v1 > v2
 *   < 0 if v1 < v2
 *   = 0 if they’re considered equal
 */
fun compareVersion(v1: String, v2: String): Int {
    fun normalize(v: String) = v.substringBefore('-')
    val parts1 = normalize(v1).split('.').map { it.toIntOrNull() ?: 0 }
    val parts2 = normalize(v2).split('.').map { it.toIntOrNull() ?: 0 }

    val max = maxOf(parts1.size, parts2.size)
    for (i in 0 until max) {
        val n1 = parts1.getOrElse(i) { 0 }
        val n2 = parts2.getOrElse(i) { 0 }
        if (n1 != n2) return n1 - n2
    }
    return 0
}
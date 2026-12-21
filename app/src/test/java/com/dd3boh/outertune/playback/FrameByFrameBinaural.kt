/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.dd3boh.outertune.constants.Unreleased
import java.nio.ByteBuffer
import java.util.Arrays
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The spatial renderer as it was first written, and as it was until 21 December 2026: a frame at a
 * time, every harmonic tap by tap, without its comments, which are in [BinauralAudioProcessor].
 *
 * It says what the renderer has to sound like. [SameSoundTest] puts the same music through both.
 * Nothing in the app uses it, and it changes only when the sound itself is meant to.
 */
class FrameByFrameBinaural : BaseAudioProcessor() {
    @Volatile
    var enabled: Boolean = false
    @Volatile
    var thirdOrder: Boolean = true
    @Volatile
    var headYawRadians: Float = 0f
    @Volatile
    var headPose: FloatArray? = null
    @Volatile
    var fullSphere: Boolean = false
    @Volatile
    var stageWidthDegrees: Float = DEFAULT_STAGE_WIDTH
    @Volatile
    var strength: Float = 1f
    @Volatile
    var bassDirect: Boolean = false
    @Volatile
    var room: Float = 0f
    @Volatile
    var ambience: Float = 0f
    private var degree = IntArray(0)
    private var fromDifference = BooleanArray(0)
    private var factor = FloatArray(0)
    private var sourceChannel = IntArray(0)
    private var identityLeft = FloatArray(0)
    private var identityRight = FloatArray(0)
    private var encodeLeft = FloatArray(0)
    private var encodeRight = FloatArray(0)
    private var stepLeft = FloatArray(0)
    private var stepRight = FloatArray(0)
    private var speakerAzimuth = 0f
    private val rotated = FloatArray(3)
    private var correction = FloatArray(0)
    private val leftHistory = FloatArray(CORRECTION_RING)
    private val rightHistory = FloatArray(CORRECTION_RING)
    private var historyIndex = 0
    private val targetLeft = FloatArray(16)
    private val targetRight = FloatArray(16)
    private val dryLeft = FloatArray(RING)
    private val dryRight = FloatArray(RING)
    private var dryIndex = 0
    private var delaySamples = 0
    private var roomShare = 0f
    private var dryTurn = Float.NaN
    private val turnState = FloatArray(4)
    private var mixedBefore = false
    private var directBefore = false
    private var frameShare = 1f
    private var frameDirect = false
    private var frameMixed = false
    private var frameAir = false
    private val ears = FloatArray(2)
    private val lowPass = FloatArray(5)
    private val highPass = FloatArray(5)
    private var crossoverRate = -1
    private val lowState = FloatArray(8)
    private val highState = FloatArray(8)
    private val inputState = FloatArray(8)
    private val roomLeft = FloatArray(ROOM_RING)
    private val roomRight = FloatArray(ROOM_RING)
    private var roomIndex = 0
    private var roomKeep = 1f
    private var roomWeight = Float.NaN
    private var roomDull = 0f
    private val roomHigh = FloatArray(5)
    private val roomState = FloatArray(12)
    private var roomEncode = FloatArray(0)
    private var roomTarget = FloatArray(0)
    private var roomStep = FloatArray(0)
    private val roomDelay = IntArray(ROOM.size / 3)
    private var roomRate = -1
    private val apart = DirectAmbientSplit()
    private var airShare = 0f
    private var airLeft = 0f
    private var airRight = 0f
    private val airHeldLeft = FloatArray(CORRECTION_RING)
    private val airHeldRight = FloatArray(CORRECTION_RING)
    private val airState = FloatArray(8)
    private var airEncode = FloatArray(0)
    private var airTarget = FloatArray(0)
    private var airStep = FloatArray(0)
    private var airAzimuth = Float.NaN
    private var airTone = FloatArray(0)
    private var airIndex = 0
    private var surroundChannels = 0
    private var surroundWidth = Float.NaN
    private var surroundAzimuth = FloatArray(0)
    private var surroundEncode = FloatArray(0)
    private var surroundTarget = FloatArray(0)
    private var surroundStep = FloatArray(0)
    private var surroundHistory = FloatArray(0)
    private val surroundFrame = FloatArray(SurroundLayout.MOST)
    private val surroundToned = FloatArray(SurroundLayout.MOST)
    private val surroundOne = FloatArray(16)
    private val poseBuffer = FloatArray(4)
    private var harmonics = FloatArray(0)
    private var pairSin = IntArray(0)
    private var pairCos = IntArray(0)
    private var pairDegree = IntArray(0)
    private var filters = FloatArray(0)
    private var rings = FloatArray(0)
    private var active = 0
    private var taps = 0
    private var writeIndex = 0
    @Volatile
    var framesProcessed: Long = 0L
        private set
    private var gain = 1f
    private var appliedOrder = -1
    private var appliedSphere = false
    private var appliedWidth = Float.NaN
    private var appliedRate = -1
    private var rampYaw = 0f

    private fun buildLayout(order: Int, sphere: Boolean) {
        if (order == appliedOrder && sphere == appliedSphere) return
        appliedOrder = order
        appliedSphere = sphere
        val table = when {
            order >= 3 && sphere -> ORDER_3_FULL_LAYOUT
            order >= 3 -> ORDER_3_LAYOUT
            else -> ORDER_1_LAYOUT
        }
        active = table.size / 3
        degree = IntArray(active)
        fromDifference = BooleanArray(active)
        factor = FloatArray(active)
        sourceChannel = IntArray(active)
        if (harmonics.size != active) harmonics = FloatArray(active)
        for (i in 0 until active) {
            val acn = table[i * 3].toInt()
            val m = table[i * 3 + 1].toInt()
            sourceChannel[i] = acn
            degree[i] = m
            fromDifference[i] = m < 0
            factor[i] = table[i * 3 + 2]
        }
        val sinIdx = ArrayList<Int>()
        val cosIdx = ArrayList<Int>()
        val degs = ArrayList<Int>()
        for (i in 0 until active) {
            if (degree[i] <= 0) continue
            val partner = (0 until active).firstOrNull {
                degree[it] == -degree[i] && sourceChannel[it] + degree[i] * 2 == sourceChannel[i]
            } ?: continue
            cosIdx.add(i)
            sinIdx.add(partner)
            degs.add(degree[i])
        }
        pairCos = cosIdx.toIntArray()
        pairSin = sinIdx.toIntArray()
        pairDegree = degs.toIntArray()
        appliedWidth = Float.NaN
        appliedRate = -1
    }

    private fun applyWidth(degrees: Float) {
        val clamped = degrees.coerceIn(MIN_STAGE_WIDTH, MAX_STAGE_WIDTH)
        val widthChanged = clamped != appliedWidth
        if (!widthChanged && identityLeft.size == active) return
        appliedWidth = clamped
        speakerAzimuth = clamped * PI.toFloat() / 180f
        identityLeft = FloatArray(active)
        identityRight = FloatArray(active)
        encodeLeft = FloatArray(active)
        encodeRight = FloatArray(active)
        stepLeft = FloatArray(active)
        stepRight = FloatArray(active)
        encodeSpeakers(IDENTITY, identityLeft, identityRight)
        System.arraycopy(identityLeft, 0, encodeLeft, 0, active)
        System.arraycopy(identityRight, 0, encodeRight, 0, active)
        if (taps > 0 && filters.size == active * taps) {
            if (widthChanged) buildCorrection(appliedRate)
            gain = computeGain()
        }
    }

    private fun encodeSpeakers(pose: FloatArray, intoLeft: FloatArray, intoRight: FloatArray) {
        val w = pose[0]
        val rx = -pose[2]
        val ry = pose[1]
        val rz = -pose[3]
        val c = cos(speakerAzimuth)
        val s = sin(speakerAzimuth)
        rotate(w, rx, ry, rz, c, s, 0f, rotated)
        shInto(rotated, intoLeft)
        rotate(w, rx, ry, rz, c, -s, 0f, rotated)
        shInto(rotated, intoRight)
    }

    private fun rotate(w: Float, qx: Float, qy: Float, qz: Float, x: Float, y: Float, z: Float, into: FloatArray) {
        val tx = 2f * (qy * z - qz * y)
        val ty = 2f * (qz * x - qx * z)
        val tz = 2f * (qx * y - qy * x)
        into[0] = x + w * tx + (qy * tz - qz * ty)
        into[1] = y + w * ty + (qz * tx - qx * tz)
        into[2] = z + w * tz + (qx * ty - qy * tx)
    }

    private fun shInto(d: FloatArray, into: FloatArray) {
        val x = d[0]
        val y = d[1]
        val z = d[2]
        for (i in 0 until active) {
            into[i] = when (sourceChannel[i]) {
                0 -> 1f
                1 -> y
                2 -> z
                3 -> x
                4 -> SQRT3 * x * y
                5 -> SQRT3 * y * z
                6 -> (3f * z * z - 1f) * 0.5f
                7 -> SQRT3 * x * z
                8 -> SQRT3 * 0.5f * (x * x - y * y)
                9 -> SQRT58 * y * (3f * x * x - y * y)
                10 -> SQRT15 * x * y * z
                11 -> SQRT38 * y * (5f * z * z - 1f)
                12 -> z * (5f * z * z - 3f) * 0.5f
                13 -> SQRT38 * x * (5f * z * z - 1f)
                14 -> SQRT15 * 0.5f * z * (x * x - y * y)
                else -> SQRT58 * x * (x * x - 3f * y * y)
            }
        }
    }

    private fun computeGain(): Float {
        roomWeight = Float.NaN
        airTone = FloatArray(0)
        var energy = 0.0
        val mono = FloatArray(taps)
        for (t in 0 until taps) {
            var v = 0f
            for (i in 0 until active) {
                v += (identityLeft[i] + identityRight[i]) * filters[i * taps + t]
            }
            mono[t] = v
        }
        val effective = if (correction.isEmpty()) mono else FloatArray(taps + correction.size - 1).also { out ->
            for (a in mono.indices) for (b in correction.indices) out[a + b] += mono[a] * correction[b]
        }
        for (v in effective) energy += v.toDouble() * v
        var peak = 0
        for (t in effective.indices) if (abs(effective[t]) > abs(effective[peak])) peak = t
        delaySamples = peak.coerceAtMost(MASK)
        val rate = if (appliedRate > 0) appliedRate else 48000
        val w = 2.0 * PI * BASS_HZ / rate
        var re = 0.0
        var im = 0.0
        for (t in effective.indices) {
            re += effective[t] * cos(w * t)
            im -= effective[t] * sin(w * t)
        }
        val ahead = atan2(im, re) + w * peak
        val turn = atan2(sin(ahead), cos(ahead))
        dryTurn = if (turn > 0.2 && turn < PI - 0.05) {
            val corner = BASS_HZ / tan((PI - turn) / 2.0)
            val k = tan(PI * corner / rate)
            ((k - 1.0) / (k + 1.0)).toFloat()
        } else {
            Float.NaN
        }
        if (energy <= 0.0) return 1f
        return (1.0 / sqrt(energy)).toFloat()
    }

    private fun softClip(v: Float): Float {
        val a = abs(v)
        if (a <= KNEE) return v
        val over = (a - KNEE) / (1f - KNEE)
        val shaped = KNEE + (1f - KNEE) * (over / (1f + over))
        return if (v < 0f) -shaped else shaped
    }

    private fun buildFilters(rate: Int): Boolean {
        if (rate <= 0) return false
        if (rate == appliedRate) return true
        val source = if (appliedOrder >= 3) SadieHrir3.H else SadieHrir.H
        val sourceTaps = if (appliedOrder >= 3) SadieHrir3.TAPS else SadieHrir.TAPS
        val ratio = rate.toDouble() / SadieHrir.SAMPLE_RATE
        val length = ceil(sourceTaps * ratio).toInt()
        if (length < 8 || length > MAX_TAPS) return false
        appliedRate = rate
        taps = min(length, KEEP_TAPS)
        filters = FloatArray(active * taps)
        for (i in 0 until active) {
            resampleInto(source, sourceChannel[i] * sourceTaps, sourceTaps, ratio, i * taps)
        }
        rings = FloatArray(active * RING)
        buildCorrection(rate)
        gain = computeGain()
        clearTails()
        return true
    }

    private fun buildCorrection(sampleRate: Int) {
        if (taps <= 0 || active == 0) {
            correction = FloatArray(0)
            return
        }
        val mono = FloatArray(taps)
        for (t in 0 until taps) {
            var v = 0f
            for (i in 0 until active) v += (identityLeft[i] + identityRight[i]) * filters[i * taps + t]
            mono[t] = v
        }
        val smoothed = smoothed(strengths(mono), sampleRate)
        val nyquist = sampleRate / 2.0
        val inverse = DoubleArray(CORRECTION_BINS)
        var logSum = 0.0
        for (k in 0 until CORRECTION_BINS) {
            inverse[k] = 1.0 / max(smoothed[heldFlat(k, nyquist)], 1e-9)
            logSum += ln(inverse[k])
        }
        val mean = exp(logSum / CORRECTION_BINS)
        val limit = 10.0.pow(CORRECTION_LIMIT_DB / 20.0)
        for (k in 0 until CORRECTION_BINS) {
            inverse[k] = (inverse[k] / mean).coerceIn(1.0 / limit, limit)
        }
        correction = shaped(inverse)
    }

    private fun strengths(response: FloatArray): DoubleArray {
        val mag = DoubleArray(CORRECTION_BINS)
        for (k in 0 until CORRECTION_BINS) {
            var re = 0.0
            var im = 0.0
            for (t in response.indices) {
                val a = k * t
                re += response[t] * TURN[a and TURN_MASK]
                im -= response[t] * TURN[(a - CORRECTION_BINS / 2) and TURN_MASK]
            }
            mag[k] = sqrt(re * re + im * im)
        }
        return mag
    }

    private fun smoothed(mag: DoubleArray, sampleRate: Int): DoubleArray {
        val smoothed = DoubleArray(CORRECTION_BINS)
        val nyquist = sampleRate / 2.0
        val log = DoubleArray(CORRECTION_BINS) { ln(max(mag[it], 1e-9)) }
        for (k in 0 until CORRECTION_BINS) {
            val f = k * nyquist / CORRECTION_BINS
            if (f <= 0.0) { smoothed[k] = mag.getOrElse(1) { mag[0] }; continue }
            val lo = f / SIXTH_OCTAVE
            val hi = f * SIXTH_OCTAVE
            var sum = 0.0
            var n = 0
            for (j in 0 until CORRECTION_BINS) {
                val fj = j * nyquist / CORRECTION_BINS
                if (fj in lo..hi) { sum += log[j]; n++ }
            }
            smoothed[k] = if (n > 0) exp(sum / n) else max(mag[k], 1e-9)
        }
        return smoothed
    }

    private fun heldFlat(k: Int, nyquist: Double): Int {
        val f = k * nyquist / CORRECTION_BINS
        return when {
            f < CORRECTION_LOW_HZ -> (CORRECTION_LOW_HZ / nyquist * CORRECTION_BINS).toInt()
            f > CORRECTION_HIGH_HZ -> (CORRECTION_HIGH_HZ / nyquist * CORRECTION_BINS).toInt()
            else -> k
        }.coerceIn(0, CORRECTION_BINS - 1)
    }

    private fun shaped(gains: DoubleArray): FloatArray {
        val half = CORRECTION_TAPS / 2
        val out = FloatArray(CORRECTION_TAPS)
        for (t in 0 until CORRECTION_TAPS) {
            val d = t - half
            var v = gains[0]
            for (k in 1 until CORRECTION_BINS) v += 2.0 * gains[k] * TURN[(k * d) and TURN_MASK]
            val window = 0.5 - 0.5 * cos(2.0 * PI * t / (CORRECTION_TAPS - 1))
            out[t] = (v / (2 * CORRECTION_BINS) * window).toFloat()
        }
        return out
    }

    private fun fade(t: Int): Float {
        val from = taps - FADE_TAPS
        if (t < from) return 1f
        return (0.5 * (1.0 + cos(PI * (t - from) / FADE_TAPS))).toFloat()
    }

    private fun resampleInto(source: ShortArray, offset: Int, sourceTaps: Int, ratio: Double, into: Int) {
        if (ratio == 1.0) {
            for (t in 0 until taps) filters[into + t] = source[offset + t] / 32768f * fade(t)
            return
        }
        val cutoff = min(1.0, ratio)
        for (m in 0 until taps) {
            val at = m / ratio
            val centre = floor(at).toInt()
            var acc = 0.0
            for (k in centre - HALF_WIDTH + 1..centre + HALF_WIDTH) {
                if (k < 0 || k >= sourceTaps) continue
                val x = at - k
                acc += (source[offset + k] / 32768.0) * cutoff * sinc(cutoff * x) * window(x)
            }
            filters[into + m] = acc.toFloat() * fade(m)
        }
    }

    private fun sinc(x: Double): Double {
        if (x == 0.0) return 1.0
        val px = PI * x
        return sin(px) / px
    }

    private fun window(x: Double): Double {
        if (abs(x) >= HALF_WIDTH) return 0.0
        return 0.5 * (1.0 + cos(PI * x / HALF_WIDTH))
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!enabled) return AudioProcessor.AudioFormat.NOT_SET
        val channels = inputAudioFormat.channelCount
        if (channels != 2 && (!Unreleased.SURROUND_IN || SurroundLayout.azimuths(channels, DEFAULT_STAGE_WIDTH) == null)) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        buildLayout(if (thirdOrder) 3 else 1, fullSphere)
        applyWidth(stageWidthDegrees)
        if (!buildFilters(inputAudioFormat.sampleRate)) return AudioProcessor.AudioFormat.NOT_SET
        applyWidth(stageWidthDegrees)
        if (channels != 2) Log.d(TAG, "$channels channels in at ${inputAudioFormat.sampleRate} Hz: rendered as their own speakers, two ears out")
        return if (channels == 2) inputAudioFormat
        else AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, inputAudioFormat.encoding)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val frames = inputBuffer.remaining() / format.bytesPerFrame
        if (frames == 0) return
        val channels = format.channelCount
        val out = replaceOutputBuffer(frames * (format.bytesPerFrame / channels) * 2)
        applyWidth(stageWidthDegrees)
        val pose = headPose
        if (pose != null && pose.size == 4) {
            poseBuffer[0] = pose[0]; poseBuffer[1] = pose[1]
            poseBuffer[2] = pose[2]; poseBuffer[3] = pose[3]
            rampYaw = 0f
        } else {
            val target = headYawRadians
            val start = rampYaw
            var delta = wrapPi(target - start)
            val cap = MAX_YAW_RATE * frames / format.sampleRate
            delta = delta.coerceIn(-cap, cap)
            rampYaw = wrapPi(start + delta)
            val half = rampYaw * 0.5f
            poseBuffer[0] = cos(half); poseBuffer[1] = 0f
            poseBuffer[2] = 0f; poseBuffer[3] = sin(half)
        }
        if (channels != 2) {
            renderSurround(inputBuffer, out, frames, channels, format.encoding)
            inputBuffer.position(inputBuffer.limit())
            out.flip()
            framesProcessed += frames.toLong()
            return
        }
        val share = strength.coerceIn(0f, 1f)
        val direct = bassDirect
        val mixed = share < 1f || direct
        if (direct) buildCrossover(format.sampleRate)
        if (mixed && !mixedBefore) {
            Arrays.fill(dryLeft, 0f)
            Arrays.fill(dryRight, 0f)
            Arrays.fill(turnState, 0f)
        }
        if (direct && !directBefore) {
            Arrays.fill(lowState, 0f); Arrays.fill(highState, 0f); Arrays.fill(inputState, 0f); Arrays.fill(airState, 0f)
        }
        mixedBefore = mixed
        directBefore = direct
        encodeSpeakers(poseBuffer, targetLeft, targetRight)
        val inv = 1f / frames
        for (i in 0 until active) {
            stepLeft[i] = (targetLeft[i] - encodeLeft[i]) * inv
            stepRight[i] = (targetRight[i] - encodeRight[i]) * inv
        }
        val roomBefore = roomShare > 0f
        roomShare = room.coerceIn(0f, 1f)
        if (roomShare > 0f) {
            if (!roomBefore) {
                Arrays.fill(roomLeft, 0f)
                Arrays.fill(roomRight, 0f)
                Arrays.fill(roomState, 0f)
            }
            layOutRoom(format.sampleRate)
            if (roomWeight.isNaN()) roomWeight = weighRoom(format.sampleRate)
            roomKeep = 1f / sqrt(1f + roomShare * roomShare * roomWeight)
            encodeRoom(poseBuffer, roomTarget)
            for (k in roomStep.indices) roomStep[k] = (roomTarget[k] - roomEncode[k]) * inv
        }
        val airBefore = airShare > 0f
        airShare = ambience.coerceIn(0f, 1f)
        val air = airShare > 0f
        if (air) {
            if (!airBefore) {
                apart.reset()
                Arrays.fill(airHeldLeft, 0f)
                Arrays.fill(airHeldRight, 0f)
                Arrays.fill(airState, 0f)
            }
            layOutAir(format.sampleRate)
            encodeAir(poseBuffer, airTarget)
            for (k in airStep.indices) airStep[k] = (airTarget[k] - airEncode[k]) * inv
        }
        frameShare = share
        frameDirect = direct
        frameMixed = mixed
        frameAir = air
        when (format.encoding) {
            C.ENCODING_PCM_16BIT -> repeat(frames) {
                frame(inputBuffer.short / 32768f, inputBuffer.short / 32768f)
                out.putShort(toPcm16(ears[0]))
                out.putShort(toPcm16(ears[1]))
            }
            C.ENCODING_PCM_FLOAT -> repeat(frames) {
                frame(inputBuffer.float, inputBuffer.float)
                out.putFloat(ears[0])
                out.putFloat(ears[1])
            }
        }
        for (i in 0 until active) {
            encodeLeft[i] = targetLeft[i]
            encodeRight[i] = targetRight[i]
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
        framesProcessed += frames.toLong()
    }

    private fun frame(left: Float, right: Float) {
        var l = left
        var r = right
        if (frameAir) {
            apart.process(l, r)
            l = apart.directLeft; r = apart.directRight
            airLeft = apart.ambientLeft; airRight = apart.ambientRight
        }
        if (frameMixed) blend(l, r, frameShare, frameDirect) else render(l, r)
    }

    override fun onQueueEndOfStream() {
        val format = inputAudioFormat
        if (!frameAir || format.channelCount != 2) return
        val float = format.encoding == C.ENCODING_PCM_FLOAT
        if (!float && format.encoding != C.ENCODING_PCM_16BIT) return
        Arrays.fill(stepLeft, 0f); Arrays.fill(stepRight, 0f)
        Arrays.fill(roomStep, 0f); Arrays.fill(airStep, 0f)
        val frames = DirectAmbientSplit.DELAY
        val out = replaceOutputBuffer(frames * format.bytesPerFrame)
        repeat(frames) {
            frame(0f, 0f)
            if (float) {
                out.putFloat(ears[0]); out.putFloat(ears[1])
            } else {
                out.putShort(toPcm16(ears[0])); out.putShort(toPcm16(ears[1]))
            }
        }
        out.flip()
        framesProcessed += frames.toLong()
    }

    private fun render(rawL: Float, rawR: Float) {
        var l = rawL
        var r = rawR
        val tone = correction
        if (tone.isNotEmpty()) {
            val h = historyIndex
            leftHistory[h] = rawL
            rightHistory[h] = rawR
            var accL = 0f
            var accR = 0f
            for (t in tone.indices) {
                val k = (h - t) and CORRECTION_MASK
                accL += leftHistory[k] * tone[t]
                accR += rightHistory[k] * tone[t]
            }
            historyIndex = (h + 1) and CORRECTION_MASK
            l = accL
            r = accR
        }
        val room = roomShare > 0f
        if (room) {
            var wallL = rawL
            var wallR = rawR
            if (tone.isNotEmpty()) {
                val then = (historyIndex - 1 - CORRECTION_TAPS / 2) and CORRECTION_MASK
                wallL = leftHistory[then]
                wallR = rightHistory[then]
            }
            val at = roomIndex
            roomLeft[at] = roomBand(0, wallL)
            roomRight[at] = roomBand(3, wallR)
            l -= (1f - roomKeep) * roomBand(6, l)
            r -= (1f - roomKeep) * roomBand(9, r)
        }
        for (i in 0 until active) {
            harmonics[i] = l * encodeLeft[i] + r * encodeRight[i]
            encodeLeft[i] += stepLeft[i]
            encodeRight[i] += stepRight[i]
        }
        if (room) reflect()
        if (airShare > 0f) {
            val now = airIndex
            airHeldLeft[now] = airLeft
            airHeldRight[now] = airRight
            airIndex = (now + 1) and CORRECTION_MASK
            var aL = 0f
            var aR = 0f
            val shape = airTone
            for (t in shape.indices) {
                val then = (now - t) and CORRECTION_MASK
                aL += airHeldLeft[then] * shape[t]
                aR += airHeldRight[then] * shape[t]
            }
            var k = active
            for (i in 0 until active) {
                harmonics[i] += aL * airEncode[i] + aR * airEncode[k]
                airEncode[i] += airStep[i]
                airEncode[k] += airStep[k]
                k++
            }
        }
        decode()
    }

    private fun roomBand(from: Int, x: Float): Float {
        val state = roomState
        val y = roomHigh[0] * x + state[from]
        state[from] = roomHigh[1] * x - roomHigh[3] * y + state[from + 1]
        state[from + 1] = roomHigh[2] * x - roomHigh[4] * y
        state[from + 2] += roomDull * (y - state[from + 2])
        return state[from + 2]
    }

    private fun reflect() {
        val at = roomIndex
        roomIndex = (at + 1) and ROOM_MASK
        val walls = roomDelay.size
        for (wall in 0 until walls) {
            val level = ROOM[wall * 3 + 2] * roomShare * roomKeep
            val then = (at - roomDelay[wall]) and ROOM_MASK
            val fromLeft = roomLeft[then] * level
            val fromRight = roomRight[then] * level
            var k = wall * 2 * active
            for (i in 0 until active) {
                harmonics[i] += fromLeft * roomEncode[k] + fromRight * roomEncode[k + active]
                roomEncode[k] += roomStep[k]
                roomEncode[k + active] += roomStep[k + active]
                k++
            }
        }
    }

    private fun heard(encode: FloatArray, toned: Boolean, far: Boolean, rate: Int, fromHz: Double, toHz: Double): Double {
        val response = responseOf(encode, toned, far)
        var sum = 0.0
        for (k in 0 until WEIGH_POINTS) {
            val w = 2.0 * PI * fromHz * (toHz / fromHz).pow(k / (WEIGH_POINTS - 1.0)) / rate
            var re = 0.0
            var im = 0.0
            for (t in response.indices) {
                re += response[t] * cos(w * t)
                im -= response[t] * sin(w * t)
            }
            sum += re * re + im * im
        }
        return sum
    }

    private fun responseOf(encode: FloatArray, toned: Boolean, far: Boolean): FloatArray {
        if (taps <= 0 || filters.size != active * taps) return FloatArray(0)
        val plain = FloatArray(taps)
        for (i in 0 until active) {
            val v = if (far && fromDifference[i]) -encode[i] else encode[i]
            if (v == 0f) continue
            for (t in 0 until taps) plain[t] += v * filters[i * taps + t]
        }
        if (!toned || correction.isEmpty()) return plain
        return FloatArray(taps + correction.size - 1).also { out ->
            for (a in 0 until taps) for (b in correction.indices) out[a + b] += plain[a] * correction[b]
        }
    }

    private fun worthAt(angle: Float, into: FloatArray) {
        rotated[0] = cos(angle); rotated[1] = sin(angle); rotated[2] = 0f
        shInto(rotated, into)
    }

    private fun weighRoom(rate: Int): Float {
        val centred = FloatArray(active)
        for (i in 0 until active) centred[i] = identityLeft[i] + identityRight[i]
        val pair = heard(centred, toned = true, far = false, rate, ROOM_WEIGH_FROM_HZ, ROOM_WEIGH_TO_HZ)
        if (pair <= 0.0) return 0f
        var weight = 0.0
        for (wall in roomDelay.indices) {
            val angle = ROOM[wall * 3] * PI.toFloat() / 180f
            worthAt(angle, surroundOne)
            for (i in 0 until active) centred[i] = surroundOne[i]
            worthAt(-angle, surroundOne)
            for (i in 0 until active) centred[i] += surroundOne[i]
            weight += ROOM[wall * 3 + 2] * ROOM[wall * 3 + 2] * heard(centred, toned = false, far = false, rate, ROOM_WEIGH_FROM_HZ, ROOM_WEIGH_TO_HZ) / pair
        }
        return weight.toFloat()
    }

    private fun layOutAir(rate: Int) {
        val out = AIR_OUT_DEGREES * PI.toFloat() / 180f
        val angle = speakerAzimuth + airShare * (out - speakerAzimuth)
        val sized = airEncode.size == 2 * active
        if (sized && angle == airAzimuth && airTone.isNotEmpty()) return
        airAzimuth = angle
        airTone = toneAir(rate)
        if (!sized) {
            airEncode = FloatArray(2 * active)
            airTarget = FloatArray(2 * active)
            airStep = FloatArray(2 * active)
            encodeAir(IDENTITY, airEncode)
        }
    }

    private fun toneAir(rate: Int): FloatArray {
        val one = FloatArray(active)
        worthAt(speakerAzimuth, one)
        val pairNear = strengths(responseOf(one, toned = true, far = false))
        val pairFar = strengths(responseOf(one, toned = true, far = true))
        worthAt(airAzimuth, one)
        val airNear = strengths(responseOf(one, toned = false, far = false))
        val airFar = strengths(responseOf(one, toned = false, far = true))
        val pair = DoubleArray(CORRECTION_BINS) { sqrt(pairNear[it] * pairNear[it] + pairFar[it] * pairFar[it]) }
        val there = DoubleArray(CORRECTION_BINS) { sqrt(airNear[it] * airNear[it] + airFar[it] * airFar[it]) }
        val from = smoothed(pair, rate)
        val to = smoothed(there, rate)
        val nyquist = rate / 2.0
        val limit = 10.0.pow(CORRECTION_LIMIT_DB / 20.0)
        return shaped(DoubleArray(CORRECTION_BINS) {
            val k = heldFlat(it, nyquist)
            (from[k] / max(to[k], 1e-9)).coerceIn(1.0 / limit, limit)
        })
    }

    private fun encodeAir(pose: FloatArray, into: FloatArray) {
        val w = pose[0]
        val rx = -pose[2]
        val ry = pose[1]
        val rz = -pose[3]
        rotate(w, rx, ry, rz, cos(airAzimuth), sin(airAzimuth), 0f, rotated)
        shInto(rotated, surroundOne)
        System.arraycopy(surroundOne, 0, into, 0, active)
        rotate(w, rx, ry, rz, cos(airAzimuth), -sin(airAzimuth), 0f, rotated)
        shInto(rotated, surroundOne)
        System.arraycopy(surroundOne, 0, into, active, active)
    }

    private fun layOutRoom(rate: Int) {
        val size = roomDelay.size * 2 * active
        if (rate == roomRate && roomEncode.size == size) return
        if (rate != roomRate) {
            val w = 2.0 * PI * ROOM_FROM_HZ / rate
            val alpha = sin(w) / (2.0 * sqrt(0.5))
            val c = cos(w)
            val a0 = 1.0 + alpha
            roomHigh[0] = ((1.0 + c) / 2.0 / a0).toFloat(); roomHigh[1] = (-(1.0 + c) / a0).toFloat(); roomHigh[2] = roomHigh[0]
            roomHigh[3] = (-2.0 * c / a0).toFloat(); roomHigh[4] = ((1.0 - alpha) / a0).toFloat()
            roomDull = (1.0 - exp(-2.0 * PI * ROOM_DULL_HZ / rate)).toFloat()
            Arrays.fill(roomState, 0f)
        }
        roomRate = rate
        for (wall in roomDelay.indices) {
            roomDelay[wall] = (ROOM[wall * 3 + 1] * rate / 1000f).roundToInt().coerceIn(1, ROOM_MASK)
        }
        roomEncode = FloatArray(size)
        roomTarget = FloatArray(size)
        roomStep = FloatArray(size)
        encodeRoom(IDENTITY, roomEncode)
    }

    private fun encodeRoom(pose: FloatArray, into: FloatArray) {
        val w = pose[0]
        val rx = -pose[2]
        val ry = pose[1]
        val rz = -pose[3]
        for (wall in roomDelay.indices) {
            val angle = ROOM[wall * 3] * PI.toFloat() / 180f
            rotate(w, rx, ry, rz, cos(angle), sin(angle), 0f, rotated)
            shInto(rotated, surroundOne)
            System.arraycopy(surroundOne, 0, into, wall * 2 * active, active)
            rotate(w, rx, ry, rz, cos(angle), -sin(angle), 0f, rotated)
            shInto(rotated, surroundOne)
            System.arraycopy(surroundOne, 0, into, wall * 2 * active + active, active)
        }
    }

    private fun blend(rawL: Float, rawR: Float, share: Float, direct: Boolean) {
        val at = dryIndex
        val air = airShare > 0f
        dryLeft[at] = if (air) rawL + airLeft else rawL
        dryRight[at] = if (air) rawR + airRight else rawR
        val then = (at - delaySamples) and MASK
        val heldL = turned(0, dryLeft[then])
        val heldR = turned(2, dryRight[then])
        dryIndex = (at + 1) and MASK
        if (direct) {
            if (air) {
                airLeft = section(highPass, airState, 0, airLeft)
                airRight = section(highPass, airState, 4, airRight)
            }
            render(section(highPass, inputState, 0, rawL), section(highPass, inputState, 4, rawR))
            val keep = 1f - share
            val left = softClip(section(lowPass, lowState, 0, heldL) + share * ears[0] + keep * section(highPass, highState, 0, heldL))
            val right = softClip(section(lowPass, lowState, 4, heldR) + share * ears[1] + keep * section(highPass, highState, 4, heldR))
            ears[0] = left
            ears[1] = right
        } else {
            render(rawL, rawR)
            ears[0] = share * ears[0] + (1f - share) * heldL
            ears[1] = share * ears[1] + (1f - share) * heldR
        }
    }

    private fun turned(from: Int, x: Float): Float {
        val a = dryTurn
        if (a.isNaN()) return x
        val y = a * x + turnState[from] - a * turnState[from + 1]
        turnState[from] = x
        turnState[from + 1] = y
        return -y
    }

    private fun buildCrossover(rate: Int) {
        if (rate == crossoverRate) return
        crossoverRate = rate
        val w = 2.0 * PI * BASS_HZ / rate
        val alpha = sin(w) / (2.0 * sqrt(0.5))
        val c = cos(w)
        val a0 = 1.0 + alpha
        lowPass[0] = ((1.0 - c) / 2.0 / a0).toFloat(); lowPass[1] = ((1.0 - c) / a0).toFloat(); lowPass[2] = lowPass[0]
        highPass[0] = ((1.0 + c) / 2.0 / a0).toFloat(); highPass[1] = (-(1.0 + c) / a0).toFloat(); highPass[2] = highPass[0]
        for (half in arrayOf(lowPass, highPass)) {
            half[3] = (-2.0 * c / a0).toFloat()
            half[4] = ((1.0 - alpha) / a0).toFloat()
        }
        Arrays.fill(lowState, 0f); Arrays.fill(highState, 0f); Arrays.fill(inputState, 0f); Arrays.fill(airState, 0f)
    }

    private fun section(half: FloatArray, state: FloatArray, from: Int, x: Float): Float {
        var v = x
        var k = from
        repeat(2) {
            val y = half[0] * v + state[k]
            state[k] = half[1] * v - half[3] * y + state[k + 1]
            state[k + 1] = half[2] * v - half[4] * y
            v = y
            k += 2
        }
        return v
    }

    private fun decode() {
        val idx = writeIndex
        for (i in 0 until active) rings[i * RING + idx] = harmonics[i]
        var common = 0f
        var side = 0f
        for (i in 0 until active) {
            val base = i * RING
            val fbase = i * taps
            var acc = 0f
            val straight = min(taps, idx + 1)
            for (t in 0 until straight) acc += rings[base + idx - t] * filters[fbase + t]
            for (t in straight until taps) acc += rings[base + RING + idx - t] * filters[fbase + t]
            if (fromDifference[i]) side += acc else common += acc
        }
        writeIndex = (idx + 1) and MASK
        val c = common * gain
        val sd = side * gain
        ears[0] = softClip(c + sd)
        ears[1] = softClip(c - sd)
    }

    private fun layOutSurround(channels: Int) {
        val sized = surroundChannels == channels && surroundEncode.size == channels * active
        if (sized && surroundWidth == appliedWidth) return
        surroundAzimuth = SurroundLayout.azimuths(channels, appliedWidth) ?: return
        for (c in surroundAzimuth.indices) surroundAzimuth[c] = surroundAzimuth[c] * PI.toFloat() / 180f
        surroundWidth = appliedWidth
        if (!sized) {
            surroundChannels = channels
            surroundEncode = FloatArray(channels * active)
            surroundTarget = FloatArray(channels * active)
            surroundStep = FloatArray(channels * active)
            surroundHistory = FloatArray(channels * CORRECTION_RING)
            encodeSurround(IDENTITY, surroundEncode)
        }
    }

    private fun encodeSurround(pose: FloatArray, into: FloatArray) {
        val w = pose[0]
        val rx = -pose[2]
        val ry = pose[1]
        val rz = -pose[3]
        for (c in surroundAzimuth.indices) {
            rotate(w, rx, ry, rz, cos(surroundAzimuth[c]), sin(surroundAzimuth[c]), 0f, rotated)
            shInto(rotated, surroundOne)
            System.arraycopy(surroundOne, 0, into, c * active, active)
        }
    }

    private fun renderSurround(inputBuffer: ByteBuffer, out: ByteBuffer, frames: Int, channels: Int, encoding: Int) {
        layOutSurround(channels)
        if (surroundChannels != channels) {
            repeat(frames * 2) { if (encoding == C.ENCODING_PCM_FLOAT) out.putFloat(0f) else out.putShort(0) }
            return
        }
        encodeSurround(poseBuffer, surroundTarget)
        val inv = 1f / frames
        for (k in surroundStep.indices) surroundStep[k] = (surroundTarget[k] - surroundEncode[k]) * inv
        val tone = correction
        repeat(frames) {
            if (encoding == C.ENCODING_PCM_FLOAT) {
                for (c in 0 until channels) surroundFrame[c] = inputBuffer.float
            } else {
                for (c in 0 until channels) surroundFrame[c] = inputBuffer.short / 32768f
            }
            val toned = if (tone.isEmpty()) surroundFrame else {
                val h = historyIndex
                for (c in 0 until channels) {
                    val base = c * CORRECTION_RING
                    surroundHistory[base + h] = surroundFrame[c]
                    var acc = 0f
                    for (t in tone.indices) acc += surroundHistory[base + ((h - t) and CORRECTION_MASK)] * tone[t]
                    surroundToned[c] = acc
                }
                historyIndex = (h + 1) and CORRECTION_MASK
                surroundToned
            }
            for (i in 0 until active) {
                var v = 0f
                var k = i
                for (c in 0 until channels) {
                    v += toned[c] * surroundEncode[k]
                    surroundEncode[k] += surroundStep[k]
                    k += active
                }
                harmonics[i] = v
            }
            decode()
            if (encoding == C.ENCODING_PCM_FLOAT) {
                out.putFloat(ears[0])
                out.putFloat(ears[1])
            } else {
                out.putShort(toPcm16(ears[0]))
                out.putShort(toPcm16(ears[1]))
            }
        }
        System.arraycopy(surroundTarget, 0, surroundEncode, 0, surroundEncode.size)
    }

    private fun wrapPi(a: Float): Float = atan2(sin(a), cos(a))

    private fun toPcm16(v: Float): Short {
        val scaled = v * 32767f
        return when {
            scaled >= 32767f -> Short.MAX_VALUE
            scaled <= -32768f -> Short.MIN_VALUE
            else -> scaled.toInt().toShort()
        }
    }

    override fun onFlush() = clearTails()

    override fun onReset() = clearTails()

    private fun clearTails() {
        Arrays.fill(rings, 0f)
        Arrays.fill(leftHistory, 0f)
        Arrays.fill(rightHistory, 0f)
        Arrays.fill(surroundHistory, 0f)
        Arrays.fill(roomLeft, 0f)
        Arrays.fill(roomRight, 0f)
        Arrays.fill(roomState, 0f)
        roomIndex = 0
        apart.reset()
        Arrays.fill(airHeldLeft, 0f)
        Arrays.fill(airHeldRight, 0f)
        Arrays.fill(airState, 0f)
        airIndex = 0
        airLeft = 0f
        airRight = 0f
        Arrays.fill(dryLeft, 0f)
        Arrays.fill(dryRight, 0f)
        Arrays.fill(lowState, 0f)
        Arrays.fill(highState, 0f)
        Arrays.fill(inputState, 0f)
        Arrays.fill(turnState, 0f)
        dryIndex = 0
        historyIndex = 0
        writeIndex = 0
        framesProcessed = 0L
    }

    companion object {
        private const val TAG = "BinauralAudio"
        const val BASS_HZ = 120.0
        private val ROOM = floatArrayOf(
            65f, 6.5f, 0.45f,
            -55f, 11f, 0.32f,
            160f, 17f, 0.25f,
        )
        private const val ROOM_RING = 2048
        private const val ROOM_MASK = ROOM_RING - 1
        private const val ROOM_FROM_HZ = 400.0
        private const val ROOM_DULL_HZ = 3000.0
        private const val ROOM_WEIGH_FROM_HZ = 500.0
        private const val ROOM_WEIGH_TO_HZ = 3000.0
        private const val WEIGH_POINTS = 48
        const val AIR_OUT_DEGREES = 90f
        private const val RING = 1024
        private const val MASK = RING - 1
        private const val MAX_TAPS = RING / 2
        const val CORRECTION_TAPS = 63
        private const val CORRECTION_RING = 128
        private const val CORRECTION_MASK = CORRECTION_RING - 1
        private const val CORRECTION_BINS = 256
        private const val TURN_MASK = 2 * CORRECTION_BINS - 1
        private val TURN = DoubleArray(2 * CORRECTION_BINS) { cos(PI * it / CORRECTION_BINS) }
        private const val SIXTH_OCTAVE = 1.122462
        private const val CORRECTION_LOW_HZ = 60.0
        private const val CORRECTION_HIGH_HZ = 17000.0
        private const val CORRECTION_LIMIT_DB = 12.0
        private const val HALF_WIDTH = 16
        private const val KEEP_TAPS = 160
        private const val FADE_TAPS = 16
        private val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f)
        private const val SQRT3 = 1.7320508f
        private const val SQRT15 = 3.8729835f
        private const val SQRT38 = 0.6123724f
        private const val SQRT58 = 0.7905694f
        private const val KNEE = 0.85f
        const val MAX_YAW_RATE = 12.566371f
        const val DEFAULT_STAGE_WIDTH = 30f
        const val MIN_STAGE_WIDTH = 15f
        const val MAX_STAGE_WIDTH = 90f
        private val ORDER_1_LAYOUT = floatArrayOf(
            0f, 0f, 1f,
            1f, -1f, 1f,
            3f, 1f, 1f,
        )
        private val ORDER_3_FULL_LAYOUT = floatArrayOf(
            0f, 0f, 1f,
            2f, 0f, 1f,
            6f, 0f, -0.5f,
            12f, 0f, 1f,
            1f, -1f, 1f,
            3f, 1f, 1f,
            5f, -1f, 1f,
            7f, 1f, 1f,
            11f, -1f, -0.6123724f,
            13f, 1f, -0.6123724f,
            4f, -2f, 0.8660254f,
            8f, 2f, 0.8660254f,
            10f, -2f, 1f,
            14f, 2f, 1f,
            9f, -3f, 0.7905694f,
            15f, 3f, 0.7905694f,
        )
        private val ORDER_3_LAYOUT = floatArrayOf(
            0f, 0f, 1f,
            6f, 0f, -0.5f,
            1f, -1f, 1f,
            3f, 1f, 1f,
            11f, -1f, -0.6123724f,
            13f, 1f, -0.6123724f,
            4f, -2f, 0.8660254f,
            8f, 2f, 0.8660254f,
            9f, -3f, 0.7905694f,
            15f, 3f, 0.7905694f,
        )
    }
}

/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import java.io.ByteArrayOutputStream

/**
 * Protobuf's wire format written by hand, to make tombstones as Android's debuggerd writes them (tombstone.proto, a copy
 * in experiments/features/native-crash/aosp): field numbers and kinds as there.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, value: Long): ProtoWriter = apply { tag(field, 0); number(value) }
    fun varint(field: Int, value: Int): ProtoWriter = varint(field, value.toLong())
    fun string(field: Int, value: String): ProtoWriter = bytes(field, value.toByteArray())
    fun bytes(field: Int, value: ByteArray): ProtoWriter = apply { tag(field, 2); number(value.size.toLong()); out.write(value, 0, value.size) }
    fun message(field: Int, body: ProtoWriter.() -> Unit): ProtoWriter = bytes(field, ProtoWriter().apply(body).toByteArray())
    fun fixed64(field: Int, value: Long): ProtoWriter = apply { tag(field, 1); for (i in 0 until 8) out.write(((value ushr (8 * i)) and 0xFF).toInt()) }
    fun fixed32(field: Int, value: Int): ProtoWriter = apply { tag(field, 5); for (i in 0 until 4) out.write((value ushr (8 * i)) and 0xFF) }
    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = number(((field shl 3) or wire).toLong())

    private fun number(value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }
}

/** Tombstones for the tests, made as debuggerd makes them: TombstoneTest and NativeCrashTest read them. */
object TombstoneFixture {
    /** A frame of a tombstone's thread, as tombstone.proto's BacktraceFrame. */
    class F(val relPc: Long, val file: String, val function: String? = null, val offset: Long = 0, val buildId: String? = null)

    private fun ProtoWriter.frame(field: Int, f: F) = message(field) {
        varint(1, f.relPc)
        // pc, sp and the file's offset: never kept.
        varint(2, 0x70ca50000000L + f.relPc)
        varint(3, 0x70ca16985670L)
        f.function?.let { string(4, it) }
        varint(5, f.offset)
        string(6, f.file)
        varint(7, 0x1d4000)
        f.buildId?.let { string(8, it) }
    }

    /** SIGSEGV as the switch interpreter's crash of 14 Dec 2026 had it, with the memory beside the fault that is never read. */
    fun ProtoWriter.segv() {
        varint(1, 11)
        string(2, "SIGSEGV")
        varint(3, 2)
        string(4, "SEGV_ACCERR")
        varint(8, 1)
        varint(9, 0x70ca16994700L)
        message(10) { string(1, "fault"); string(2, "[anon:stack]"); bytes(4, "SECRET NEAR THE FAULT".toByteArray()) }
    }

    const val ART = "/apex/com.android.art/lib64/libart.so"
    const val ART_ID = "6f501445ab44be8f30fb680128550143"
    const val DEX = "[anon:dalvik-classes22.dex extrac...intertune.debug-FC3XlpTRVqHuuTmNZoFVeA==/base.apk]"
    const val FINGERPRINT = "google/sdk_gphone16k_x86_64/emu64xa16k:17/CP21.260330.005/15181570:user/dev-keys"

    /**
     * The 81 frames of the debug app's crash of 14 Dec 2026 (experiments/bugs/art-crash-1214, lane-debug-7755fb6d0-10.txt): its
     * first six as they were, then a Java frame every sixth among the interpreter's own.
     */
    val artCrash: List<F> = listOf(
        F(0x2365d9, ART, "void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)", 21705, ART_ID),
        F(0x210c55, ART, "ExecuteSwitchImplAsm", 5, ART_ID),
        F(0x1361f8, DEX, "com.dd3boh.outertune.utils.YTPlayerUtils.resolveOnce-p3iPjrY", 0),
        F(
            0x7350b1, ART,
            "art::interpreter::Execute(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame&, art::JValue, bool, bool) (.__uniq.112435418011751916792819755956732575238)",
            513, ART_ID,
        ),
        F(0x73d026, ART, "art::interpreter::ArtInterpreterToInterpreterBridge(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame*, art::JValue*)", 102, ART_ID),
        F(0x73eaf4, ART, "bool art::interpreter::DoCall<true>(art::ArtMethod*, art::Thread*, art::ShadowFrame&, art::Instruction const*, unsigned short, bool, art::JValue*)", 2484, ART_ID),
    ) + (6 until 81).map { i ->
        if (i % 6 == 2) F(0x130000L + i, DEX, "com.dd3boh.outertune.Step$i.invokeSuspend", 0)
        else F(0x200000L + i, ART, "art::interpreter::Step$i(art::Thread*)", i.toLong(), ART_ID)
    }

    /**
     * A tombstone as debuggerd writes it: the crashing thread [tid] after another one, with what must never reach a report
     * beside what may: registers, memory dumps, a backtrace note, memory maps, the log and open files naming songs.
     */
    fun tombstone(
        frames: List<F> = artCrash,
        tid: Int = 27666,
        threadName: String = "DefaultDispatch",
        abort: String? = null,
        cause: String? = null,
        arch: Int? = 3,
        signal: ProtoWriter.() -> Unit = { segv() },
    ): ByteArray = ProtoWriter().apply {
        arch?.let { varint(1, it) }
        string(2, FINGERPRINT)
        string(3, "0")
        string(4, "2026-12-14 20:54:08.167414313+0100")
        varint(5, 27642)
        varint(6, tid)
        varint(7, 10242)
        string(8, "u:r:untrusted_app:s0:c242,c256,c512,c768")
        string(9, "dev.skye.intertune.debug")
        message(10, signal)
        abort?.let { string(14, it) }
        cause?.let { message(15) { string(1, it) } }
        message(16) {
            varint(1, 27642)
            message(2) {
                varint(1, 27642)
                string(2, "main")
                frame(4, F(0x1234, "/apex/com.android.runtime/lib64/bionic/libc.so", "__epoll_pwait", 8, "c0ffee"))
            }
        }
        message(16) {
            varint(1, tid)
            message(2) {
                varint(1, tid)
                string(2, threadName)
                message(3) { string(1, "rax"); varint(2, 0x3b7f) }
                frames.forEach { frame(4, it) }
                message(5) { string(1, "rsp"); string(2, "[stack]"); varint(3, 0x7fff0000); bytes(4, "SECRET MEMORY OF THE STACK".toByteArray()) }
                string(7, "a backtrace note")
            }
        }
        message(17) { varint(1, 0x1000); varint(2, 0x2000); string(7, "/storage/emulated/0/Music/Secret Song.mp3") }
        message(18) {
            string(1, "main")
            message(2) { string(1, "12-14 20:54:07.900"); varint(2, 27642); string(5, "MusicService"); string(6, "playing Secret Song by Someone") }
        }
        message(19) { varint(1, 42); string(2, "/storage/emulated/0/Music/Secret.flac"); string(3, "unowned") }
        varint(20, 12)
        varint(22, 16384)
    }.toByteArray()
}

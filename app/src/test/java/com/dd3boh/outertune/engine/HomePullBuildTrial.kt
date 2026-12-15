/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.DefaultAdventurousness
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import kotlin.random.Random

/**
 * Where a pull's engine build spends its time on a large library (12 Dec 2026, home-fast-014: on the emulator's debug
 * app a pull's build took 51 s once its input was in). Gated on `ENGINE_REPLAY=<song.db>`: the library staged from public
 * data (experiments/features/speed-1203/stage_engine_library.py), never anyone's own. The build as the app makes it
 * under the 0.14 engine (HomeViewModel.buildEngineRow): the new Auto's parameters, built as Familiar first, its learned
 * order; each step timed, then the whole build sampled to name its hot spots.
 */
class HomePullBuildTrial {
    @Test
    fun `time a pull's build over a large library, and sample where it goes`() {
        val path = System.getenv("ENGINE_REPLAY"); assumeTrue("set ENGINE_REPLAY to run", !path.isNullOrBlank())
        DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
            val now = System.currentTimeMillis()
            fun <T> timed(name: String, block: () -> T): T { val t0 = System.nanoTime(); val r = block(); println("  %-22s %6d ms".format(name, (System.nanoTime() - t0) / 1_000_000)); return r }
            val input = timed("input (JDBC)") { JdbcEngineInput.load(db, now, tzOffsetMin = 60) }
            println("  ${input.songs.size} songs, ${input.listens.size} listens, ${input.edges.size} edges")
            val model = LearnedOrder.read(File("src/main/assets/${LearnedOrder.ASSET}").readText())
            println("  learned model read: ${model != null}")
            val p = NewAuto.params(EngineTuning.params(EngineTuning.parse("")).withFamiliarity(0.25), Lean.AUTO, true, DefaultAdventurousness)
            val stored = NewAuto.lean(Lean.AUTO, true)
            fun build(seed: Long) = EngineRow.build(input, p = p, dial = DefaultAdventurousness / 100.0, random = Random(seed), stored = stored, learned = model)
            timed("stats") { LibraryStats(input, p) }
            timed("groups") { VersionGroups(input.songs.values, input.versionLinks) }
            timed("heard") { EngineRow.heardOf(input) }
            for (s in 1L..3L) timed("build $s") { build(s) }
            // A sampler on the build's thread: the top frames of our own code, counted.
            val counts = HashMap<String, Int>()
            val self = Thread.currentThread()
            var running = true
            val sampler = Thread {
                while (running) {
                    val stack = self.stackTrace
                    val ours = stack.filter { it.className.startsWith("com.dd3boh") }.take(4).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                    if (ours.isNotEmpty()) counts.merge(ours, 1, Int::plus)
                    Thread.sleep(2)
                }
            }.apply { isDaemon = true; start() }
            val t0 = System.nanoTime()
            repeat(3) { build(10L + it) }
            running = false
            sampler.join()
            println("  sampled 3 builds, ${(System.nanoTime() - t0) / 1_000_000} ms, ${counts.values.sum()} samples; the top frames:")
            counts.entries.sortedByDescending { it.value }.take(25).forEach { println("    %5d  %s".format(it.value, it.key)) }
        }
    }
}

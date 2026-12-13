/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.DefaultAdventurousness
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.RankPrefilter
import com.dd3boh.outertune.recs.rank.TreeEnsemble
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Where a new process's first engine build goes (12 Dec 2026, home-cold-014: on the emulator's debug app a new process's
 * first build took 10 s of its thread's processor time, later ones 2.3 to 3.1 s). Gated on `ENGINE_REPLAY=<song.db>`, the
 * library staged from public data (experiments/features/speed-1203/stage_engine_library.py). The pull's build as the app
 * makes it under the 0.14 engine, in a fresh JVM of its own, step by step: once interpreted only (-Xint, the nearest this
 * PC has to a debuggable app's code before the compiler reaches it), once compiled as usual; then the interpreted build
 * sampled to name its hot spots.
 */
class ColdBuildTrial {
    @Test
    fun `a first build in a fresh JVM, step by step`() {
        val path = System.getenv("ENGINE_REPLAY"); assumeTrue("set ENGINE_REPLAY to run", !path.isNullOrBlank())
        val cp = System.getProperty("java.class.path")
        val java = System.getProperty("java.home") + "/bin/java"
        println("class path entries: ${cp.split(File.pathSeparator).size}")
        // Each mode a JVM of its own; ";" between modes, "|" between one mode's options. The default adds a mode nearer a
        // debuggable app's: the app's code and Kotlin's interpreted, the JDK's (Android's own, compiled ahead) compiled.
        val appInterpreted = "-XX:CompileCommand=quiet|-XX:CompileCommand=exclude,com.dd3boh.*::*|-XX:CompileCommand=exclude,kotlin.*::*"
        val modes = (System.getenv("COLD_MODES") ?: "-Xint;$appInterpreted;-Xmixed").split(";")
        for (mode in modes) {
            println("== $mode")
            val proc = ProcessBuilder(listOf(java) + mode.split("|") + listOf("-Xmx1g", "-cp", cp, ColdBuildMain::class.java.name, path, System.getenv("COLD_SAMPLE") ?: "1"))
                .redirectErrorStream(true).start()
            proc.inputStream.bufferedReader().forEachLine { println("  $it") }
            check(proc.waitFor(30, TimeUnit.MINUTES)) { "the child ran over half an hour" }
        }
    }
}

/** The child JVM: the input read, then one build cut into its steps, then the real build, timed (and sampled). */
object ColdBuildMain {
    /** This thread's processor time (java.lang.management, which the Android API the tests compile against does not show). */
    private val threadBean: Any = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val cpuTime = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
    private fun cpu(): Long = cpuTime.invoke(threadBean) as Long

    private inline fun <T> step(name: String, block: () -> T): T {
        val c0 = cpu(); val t0 = System.nanoTime()
        val r = block()
        println("%-34s %7d ms  cpu %7d ms".format(name, (System.nanoTime() - t0) / 1_000_000, (cpu() - c0) / 1_000_000))
        return r
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val path = args[0]
        val sample = args.getOrNull(1) == "1"
        DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
            val now = System.currentTimeMillis()
            val input = step("input (JDBC)") { JdbcEngineInput.load(db, now, tzOffsetMin = 60) }
            println("${input.songs.size} songs, ${input.listens.size} listens, ${input.edges.size} edges")
            val model: TreeEnsemble = step("model read") { LearnedOrder.read(File("src/main/assets/${LearnedOrder.ASSET}").readText())!! }
            val p = NewAuto.params(EngineTuning.params(EngineTuning.parse("")).withFamiliarity(0.25), Lean.AUTO, true, DefaultAdventurousness)
            val stored = NewAuto.lean(Lean.AUTO, true)
            val weights = Weights.PRIORS
            // The learned build's own steps, in its order (LearnedOrder.build), each on its own.
            step("[steps of one build]") { }
            val stats0 = step("pool: LibraryStats") { LibraryStats(input, p) }
            val lists = step("pool: lists") { PoolSources.lists(input, stats0) }
            val door = step("pool: door") { PoolDoor(input) }
            val pool = step("pool: gather") { com.dd3boh.outertune.recs.CandidatePool.gather(lists, door::keeps) }
            println("pool ${pool.size} songs, ${lists.size} lists")
            val groups0 = step("cand: VersionGroups (cold keys)") { VersionGroups(input.songs.values, input.versionLinks) }
            val ri = step("cand: rankInput") { LearnedOrder.rankInput(input, pool, p) }
            val features = step("cand: RankFeatures init") { RankFeatures(ri) }
            val heardWell = ri.played.mapTo(HashSet()) { it.songId }
            val heardWellGroups = heardWell.mapTo(HashSet()) { groups0.groupOf(it) }
            var n = 0
            val rows = ArrayList<DoubleArray>(); val isNew = ArrayList<Boolean>()
            step("cand: features of every song") {
                for (e in pool.all) {
                    val g = groups0.groupOf(e.songId)
                    val new = g !in heardWellGroups
                    if (!new && e.songId !in heardWell) continue
                    rows += features.of(e, new); isNew += new; n++
                }
            }
            println("candidates $n")
            step("cand: MixShare") { MixShare.of(input, groups0, p) }
            step("build: LibraryStats again") { LibraryStats(input, p) }
            val groups = step("build: VersionGroups again") { VersionGroups(input.songs.values, input.versionLinks) }
            val edgesBySeed = step("build: edges by seed") { input.edges.groupBy { it.seedId } }
            val referrersAll = step("build: referrers of all") {
                val r = HashMap<String, MutableList<String>>(); for (e in input.edges) r.getOrPut(e.songId) { ArrayList() }.add(e.seedId); r
            }
            val ctxAll = step("build: Features.Context") { Features.Context(stats0, groups, input, referrersAll, p) }
            val seeds = step("build: seeds") { SeedSampler(input, stats0, ctxAll, p, Random(1), Lean.FAMILIAR).sample() }
            val keep = step("build: prefilter") { RankPrefilter.DUMP.keep(rows, isNew.toBooleanArray()) }
            step("build: trees") { var s = 0.0; for (i in rows.indices) if (keep[i]) s += model.score(rows[i]); s }
            step("build: heardOf") { EngineRow.heardOf(input) }
            println("seeds ${seeds.size}, kept ${keep.count { it }}, edges by seed ${edgesBySeed.size}")
            // The real build, as the app makes it, three times: the first in this JVM's code as it stands now.
            for (s in 1..3) step("EngineRow.build $s") {
                EngineRow.build(input, weights = weights, p = p, dial = DefaultAdventurousness / 100.0, random = Random(s.toLong()), stored = stored, learned = model)
            }
            if (!sample) return
            val counts = HashMap<String, Int>()
            val self = Thread.currentThread()
            val running = java.util.concurrent.atomic.AtomicBoolean(true)
            val sampler = Thread {
                while (running.get()) {
                    val ours = self.stackTrace.filter { it.className.startsWith("com.dd3boh") }.take(3)
                        .joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                    if (ours.isNotEmpty()) counts.merge(ours, 1, Int::plus)
                    Thread.sleep(5)
                }
            }.apply { isDaemon = true; start() }
            step("EngineRow.build sampled") {
                EngineRow.build(input, weights = weights, p = p, dial = DefaultAdventurousness / 100.0, random = Random(9), stored = stored, learned = model)
            }
            running.set(false)
            sampler.join()
            val total = counts.values.sum()
            println("sampled: $total samples; the top frames")
            counts.entries.sortedByDescending { it.value }.take(30).forEach { println("  %5d %4.1f%%  %s".format(it.value, 100.0 * it.value / total, it.key)) }
            // By method alone (the frame on top), summed.
            val byTop = HashMap<String, Int>()
            for ((k, v) in counts) byTop.merge(k.substringBefore(" <").substringBeforeLast(':'), v, Int::plus)
            println("by method:")
            byTop.entries.sortedByDescending { it.value }.take(25).forEach { println("  %5d %4.1f%%  %s".format(it.value, 100.0 * it.value / total, it.key)) }
        }
    }
}

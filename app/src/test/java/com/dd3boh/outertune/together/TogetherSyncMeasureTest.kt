package com.dd3boh.outertune.together

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Prints the numbers of the room's follow loop with the relays' jitter, before (OldPolicy) and after, and with the lean
 * beat of 0.14 (BeatPace) against one every two seconds. See TogetherSyncSim.
 */
class TogetherSyncMeasureTest {
    private fun sims(startOffset: Long, spikes: Boolean, seconds: Int, skip: Int, lean: Boolean, seekAtS: Int?, policy: () -> Policy) =
        (1..30L).map { TogetherSyncSim(it, startOffset, spikes, policy(), pace = if (lean) BeatPace() else null, seekAtS = seekAtS).run(seconds, skip) }

    private fun row(label: String, startOffset: Long, spikes: Boolean, seconds: Int, skip: Int, lean: Boolean, seekAtS: Int? = null, policy: () -> Policy): String {
        val results = sims(startOffset, spikes, seconds, skip, lean, seekAtS, policy)
        val sp = results.map { it.speedPerMin }
        val sk = results.map { it.seeksPerMin }
        val back = results.map { it.backInStepAtS }
        return "%-40s speed changes/min mean %5.1f max %5.1f | seeks/min mean %.2f max %.2f | real gap ms mean %.0f p95 %.0f | back within 100 ms (s) median %.1f worst %.1f%s"
            .format(label, sp.average(), sp.max(), sk.average(), sk.max(), results.map { it.meanGapMs }.average(), results.map { it.p95GapMs }.average(), back.sorted()[back.size / 2], back.max(),
                if (back.any { it < 0 }) " (${back.count { it < 0 }} of 30 never)" else "")
    }

    @Test
    fun measure() {
        val out = StringBuilder()
        val runs = listOf<Triple<String, () -> Policy, Boolean>>(
            Triple("OLD", { OldPolicy() }, false),
            Triple("NEW", { NewPolicy() }, false),
            Triple("NEW, LEAN BEAT (0.14)", { NewPolicy() }, true),
        )
        for ((name, policy, lean) in runs) {
            out.appendLine("== $name")
            out.appendLine(row("in step (after 30 s)", 0, false, 630, 30, lean, policy = policy))
            out.appendLine(row("in step, late words (after 30 s)", 0, true, 630, 30, lean, policy = policy))
            out.appendLine(row("2 s behind (first 60 s)", -2_000, false, 60, 0, lean, policy = policy))
            out.appendLine(row("300 ms ahead (first 60 s)", 300, false, 60, 0, lean, policy = policy))
            out.appendLine(row("host seeks 30 s on at 120 s (after it)", 0, true, 240, 120, lean, seekAtS = 120, policy = policy))
        }
        println(out)
        System.getenv("SIM_OUT")?.let { File(it).writeText(out.toString()) }
    }

    @Test
    fun `a guest in step through the relays corrects rarely and never jumps, a guest off comes back`() {
        for (lean in listOf(false, true)) {
            val beat = if (lean) "the lean beat" else "a beat every 2 s"
            val inStep = sims(0, true, 630, 30, lean, null) { NewPolicy() }
            assertTrue("$beat: speed changes a minute: ${inStep.map { it.speedPerMin }.max()}", inStep.all { it.speedPerMin <= 3.0 })
            assertTrue(beat, inStep.map { it.speedPerMin }.average() <= 1.5)
            assertTrue("$beat: no jump in step", inStep.all { it.seeks == 0 })
            assertTrue("$beat: the real gap stays small", inStep.all { it.p95GapMs < 100 })
            val behind = sims(-2_000, false, 60, 0, lean, null) { NewPolicy() }
            assertTrue("$beat: 2 s behind, back in step within 10 s: ${behind.map { it.backInStepAtS }}", behind.all { it.backInStepAtS in 0.0..10.0 })
            assertTrue("$beat: one jump, not more", behind.all { it.seeks == 1 })
            val ahead = sims(300, false, 60, 0, lean, null) { NewPolicy() }
            assertTrue("$beat: 300 ms ahead, back in step within 30 s: ${ahead.map { it.backInStepAtS }}", ahead.all { it.backInStepAtS in 0.0..30.0 })
            assertTrue("$beat: by nudging, not a jump", ahead.all { it.seeks == 0 })
        }
    }

    @Test
    fun `after the host jumps in its song a guest is back with it as soon as with a beat every two seconds`() {
        // Said at once, then three quick beats (BeatPace): the line through the host's words starts over with as many points.
        // Late words included, 30 rooms each. A beat every 2 s has its slow ones too: 29 s at worst on 20 Dec 2026.
        val every2s = sims(0, true, 240, 120, lean = false, seekAtS = 120) { NewPolicy() }
        val lean = sims(0, true, 240, 120, lean = true, seekAtS = 120) { NewPolicy() }
        val back = lean.map { it.backInStepAtS - 120 }
        val before = every2s.map { it.backInStepAtS - 120 }
        assertTrue("back in step within 5 s of the jump, nearly always: $back", back.count { it in 0.0..5.0 } >= 27)
        assertTrue("the slowest no slower than with a beat every 2 s: ${back.max()} s, ${before.max()} s", back.all { it >= 0 } && back.max() <= before.max() + 5.0)
        assertTrue("one jump, the host's: ${lean.map { it.seeks }}", lean.all { it.seeks == 1 })
        fun median(xs: List<Double>) = xs.sorted()[xs.size / 2]
        assertTrue("median back after ${median(back)} s, with a beat every 2 s ${median(before)} s", median(back) <= median(before) + 1.0)
        assertTrue("the real gap after it: ${lean.map { it.p95GapMs }}", lean.map { it.p95GapMs }.average() <= every2s.map { it.p95GapMs }.average() * 1.5 + 10)
    }
}

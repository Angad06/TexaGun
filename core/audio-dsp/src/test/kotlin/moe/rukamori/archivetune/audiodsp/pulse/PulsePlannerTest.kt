package moe.rukamori.archivetune.audiodsp.pulse

import moe.rukamori.archivetune.audiodsp.Cue
import moe.rukamori.archivetune.audiodsp.MixFeatures
import moe.rukamori.archivetune.audiodsp.MixStyle
import moe.rukamori.archivetune.audiodsp.MixStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PulsePlannerTest {

    private fun env(len: Double, f: (Double) -> Double) =
        Envelope(listOf(Envelope.Seg(0.0, 0.05, DoubleArray((len / 0.05).toInt()) { f(it * 0.05) })))

    /** A steady track: drums on every beat, singing where [sings] says. */
    private fun side(
        len: Double, bpm: Double, sings: (Double) -> Boolean,
        outCues: List<Double> = emptyList(), inCues: List<Double> = emptyList(), drumShift: Double = 0.0,
        key: String = "", firstBar: Int? = null, rms: (Double) -> Double = { -15.0 },
    ): PulsePlanner.Side {
        val pulse = 60.0 / bpm
        val beats = generateSequence(0.0) { it + pulse }.takeWhile { it < len }.toList().toDoubleArray()
        val mix = MixFeatures(
            bpm = bpm, beatConfidence = 0.9, key = key, contentEnd = len,
            downbeats = firstBar?.let { b -> beats.filterIndexed { i, _ -> i % 4 == b }.toDoubleArray() } ?: DoubleArray(0), phrases = DoubleArray(0),
            curveT = DoubleArray(0), energy = DoubleArray(0), vocal = DoubleArray(0),
            inCues = inCues.map { Cue(it, 0.8, "pickup") }, outCues = outCues.map { Cue(it, 0.9, "outro") },
            coveredFrom = 0.0,
        )
        val p = PulseFeatures(
            pulseSec = pulse, pulseConfidence = 0.9, pulseSubdivision = 1, beats = beats,
            drumOnsets = beats.map { it + drumShift * pulse }.toDoubleArray(),
            rmsDb = env(len, rms), rhythmDb = env(len) { -20.0 },
            vocalDb = env(len) { if (sings(it)) -20.0 else -60.0 }, vocalFromModel = true,
        )
        return PulsePlanner.Side(mix, p, len)
    }

    private val outgoing = side(200.0, 120.0, { it < 168.0 }, outCues = listOf(176.0))

    @Test
    fun onlyTheOutgoingBendsItsTempo() {
        val inc = side(240.0, 124.0, { it >= 40.0 }, inCues = listOf(16.0))
        val plan = PulsePlanner.plan(outgoing, inc, "p")!!
        assertTrue(plan.qa.reason ?: "", plan.beatmatched)
        assertEquals(33, plan.outBeats.size)
        assertEquals(16, plan.cuePulse)
        // The incoming cue beat lands on pulse cuePulse, every one of the 33 beats pinned.
        assertEquals(nearestBeatMs(inc, 16.0), plan.inBeats[plan.cuePulse], 1e-6)
        val map = plan.outTempo!!
        // Incoming beats stay where they are (its own tempo); from the cue the outgoing's are pinned onto them.
        for (i in 16..32) assertEquals(plan.inBeats[i], map.targetAt(plan.outBeats[i]), 1e-6)
        assertEquals(124.0 / 120.0, map.rateAt(plan.outBeats[20]), 1e-6)
        // The outgoing keeps its own tempo until 3 s before the cue, then eases over.
        val rampStart = map.sourceMs.first()
        assertEquals(3000.0, plan.inBeats[16] - map.targetMs.first(), 1e-6)
        assertEquals(3000.0, plan.outBeats[16] - rampStart, 100.0)
        assertEquals(1.0, map.rateAt(rampStart - 1.0), 1e-9)
        assertTrue(map.rateAt(rampStart + 1.0) < 1.01)
        // Past the lock it holds the incoming's tempo for the fill.
        assertEquals(124.0 / 120.0, map.rateAt(plan.outBeats.last() + 5000.0), 1e-6)
        assertEquals(plan.inBeats.last() + 6480.0, plan.tailEndMs, 1e-6)
        assertEquals(VocalMode.TWO_STAGE, plan.inVocal.mode)
        assertEquals(40_000.0, plan.inVocal.lineStartMs, 50.0) // one 50 ms frame
        assertNotNull(plan.fill)
        assertTrue(plan.fill!!.level in PulsePlanner.MIN_FILL..PulsePlanner.MAX_FILL)
    }

    @Test
    fun waitsForTheOutgoingLineToEnd() {
        val out = side(200.0, 120.0, { it < 180.0 }, outCues = listOf(176.0))
        val plan = PulsePlanner.plan(out, side(240.0, 120.0, { false }, inCues = listOf(16.0)), "p")!!
        // First quiet beat at 180 s, then POST_VOCAL_HANDOFF_PULSES.
        assertEquals(182_000.0, plan.outBeats.last(), 1e-6)
        assertEquals(28, plan.cuePulse)
        assertEquals(VocalMode.NONE, plan.inVocal.mode)
    }

    @Test
    fun singerOnTheCueEntersInSync() {
        val plan = PulsePlanner.plan(outgoing, side(240.0, 120.0, { it >= 16.0 }, inCues = listOf(16.0)), "p")!!
        assertEquals(VocalMode.CUE_SYNC, plan.inVocal.mode)
        assertEquals(16_000.0, plan.inVocal.lineStartMs, 1.0)
        assertNull("no fill under a cue-sync entry", plan.fill)
    }

    @Test
    fun offGridDrumsRejectTheBeatmatch() {
        val inc = side(240.0, 120.0, { false }, inCues = listOf(16.0), drumShift = 0.4)
        val plan = PulsePlanner.plan(outgoing, inc, "p")!!
        assertFalse(plan.beatmatched)
        assertNull(plan.outTempo)
        val report = PulsePlanner.report(plan, "a", "b")
        assertTrue(report.getJSONObject("qa").getString("reason").contains("incoming"))
    }

    @Test
    fun incomingBassWaitsForTheCue() {
        val plan = PulsePlanner.plan(outgoing, side(240.0, 120.0, { false }, inCues = listOf(16.0)), "p")!!
        val cue = MixAutomation.cueBar(plan)
        assertEquals(0f, MixAutomation.incoming(plan, cue - 0.1, 0.0).low, 1e-6f)
        assertEquals(1f, MixAutomation.incoming(plan, cue + 0.6, 0.0).low, 1e-6f)
        assertEquals(1f, MixAutomation.outgoing(plan, 0.0, 0.0).low, 1e-6f)
        assertEquals(0f, MixAutomation.outgoing(plan, cue + 0.6, 0.0).low, 1e-6f)
        assertTrue(plan.loudnessDb.all { it in PulsePlanner.LOUDNESS_MIN_DB..PulsePlanner.LOUDNESS_MAX_DB })
    }

    @Test
    fun nothingOfTheIncomingBeforeTheTempoBends() {
        val plan = PulsePlanner.plan(outgoing, side(240.0, 124.0, { false }, inCues = listOf(16.0)), "p")!!
        val entry = MixAutomation.entryBar(plan)
        assertEquals(3000.0, (MixAutomation.cueBar(plan) - entry) * 4 * 500.0, 100.0)
        val before = MixAutomation.incoming(plan, entry, 0.0)
        assertEquals(0f, before.low + before.mid + before.high, 1e-6f)
        assertEquals(1f, MixAutomation.incoming(plan, MixAutomation.cueBar(plan), 0.0).mid, 1e-6f)
        assertEquals(StemMix.FULL, MixAutomation.outgoing(plan, entry, 0.0))
        for (i in 0..(entry * 4).toInt()) assertEquals(0.0, plan.loudnessDb[i], 0.0)
        assertTrue(plan.loudnessDb.drop((entry * 4).toInt() + 1).any { it != 0.0 })
    }

    @Test
    fun incomingBodyIsNeverHollowedOut() {
        val plan = PulsePlanner.plan(outgoing, side(240.0, 120.0, { false }, inCues = listOf(16.0)), "p")!!
        for (bars in listOf(0.0, MixAutomation.cueBar(plan), MixAutomation.LOCK_BARS))
            assertTrue(MixAutomation.incoming(plan, bars, 0.0).vocal >= MixAutomation.VOCAL_DUCK_FLOOR)
        assertEquals(1f, MixAutomation.incoming(plan, MixAutomation.LOCK_BARS + 1, 0.0).vocal, 1e-6f)
    }

    @Test
    fun bothSongsAreOnABarAtTheCue() {
        for (lineEnds in 152..164) for (bar in 0..3) {
            // The line ends within the 32 pulses the planner waits, on any beat; the incoming cue is off its bar by one or two.
            val out = side(200.0, 120.0, { it < lineEnds - 0.25 }, outCues = listOf(150.0), firstBar = bar)
            val inc = side(240.0, 124.0, { false }, inCues = listOf(16.0), firstBar = (bar + 1) % 4)
            val plan = PulsePlanner.plan(out, inc, "p")!!
            fun beat(s: PulsePlanner.Side, ms: Double) = PulsePlanner.nearest(s.pulse.beats, ms / 1000)
            assertEquals(bar, beat(out, plan.outBeats[plan.cuePulse]) % 4)
            assertEquals((bar + 1) % 4, beat(inc, plan.inBeats[plan.cuePulse]) % 4)
            assertTrue(plan.cuePulse in PulsePlanner.CUE_PULSE..PulsePlanner.MAX_CUE_PULSE)
            // Never before the line is over, never past the song's end.
            assertTrue(plan.outBeats[plan.cuePulse] >= (lineEnds - 0.5) * 1000)
            assertTrue(plan.outBeats.last() <= 200_000.0)
        }
    }

    @Test
    fun halfAndDoubleTimeAreTheSameTempo() {
        val none = { _: Double -> false }
        for ((o, i, step) in listOf(Triple(128.0, 70.0, 0.5), Triple(62.0, 120.0, 2.0), Triple(120.0, 124.0, 1.0))) {
            val inc = side(240.0, i, none, inCues = listOf(24.0))
            val plan = PulsePlanner.plan(side(200.0, o, none, outCues = listOf(150.0)), inc, "p")!!
            assertTrue("$o to $i: ${plan.qa.reason}", plan.beatmatched)
            assertEquals(step * 60_000 / i, plan.inBeats[20] - plan.inBeats[19], 1e-6)
            assertEquals(nearestBeatMs(inc, 24.0), plan.inBeats[plan.cuePulse], 1e-6)
        }
        // Really different tempos stay rejected.
        assertFalse(PulsePlanner.plan(side(200.0, 100.0, none, outCues = listOf(150.0)), side(240.0, 128.0, none, inCues = listOf(16.0)), "p")!!.beatmatched)
    }

    @Test
    fun clashingKeysOverlapOnTheirDrumsOnly() {
        fun plan(outKey: String, inKey: String) = PulsePlanner.plan(
            side(200.0, 120.0, { false }, outCues = listOf(176.0), key = outKey),
            side(240.0, 120.0, { false }, inCues = listOf(16.0), key = inKey), "p",
        )!!
        val clash = plan("C major", "F♯ major")
        val cue = MixAutomation.cueBar(clash)
        assertTrue(clash.beatmatched && clash.keyClash)
        assertNull(clash.fill)
        assertEquals(0f, MixAutomation.incoming(clash, cue - 0.5, 0.0).mid, 1e-6f)
        assertEquals(1f, MixAutomation.incoming(clash, cue, 0.0).mid, 1e-6f)
        assertEquals(0f, MixAutomation.outgoing(clash, cue + 1, 0.0).mid, 1e-6f)
        for (fits in listOf(plan("C major", "G major"), plan("C major", "A minor"), plan("C major", ""))) {
            assertFalse(fits.keyClash)
            assertNotNull(fits.fill)
            assertTrue(MixAutomation.incoming(fits, cue - 0.5, 0.0).mid > 0f)
        }
    }

    @Test
    fun aSongThatIsNotMixedPlaysToItsEnd() {
        fun out(rms: (Double) -> Double) = side(200.0, 120.0, { false }, rms = rms).pulse
        val inc = side(240.0, 100.0, { false }, rms = { if (it < 2.0) -90.0 else -15.0 }).pulse
        // Fades from 190 s at 5 dB a second: under -30 dB at 193 s, inaudible from 198 s on.
        val faded = PulsePlanner.playOut(out { if (it < 190) -15.0 else -15.0 - (it - 190) * 5 }, 200.0, inc)
        assertEquals(MixStyle.PLAY_OUT, faded.style)
        assertEquals(193_000.0, faded.triggerAtMs!!.toDouble(), 100.0)
        assertEquals(5_000.0, faded.durationMs.toDouble(), 150.0)
        assertEquals(1_950.0, faded.incomingStartMs.toDouble(), 51.0) // its leading silence skipped
        // Loud to the last second, then 4 s of silence: only the silence goes.
        val abrupt = PulsePlanner.playOut(out { if (it < 196) -15.0 else -90.0 }, 200.0, null)
        assertEquals(195_000.0, abrupt.triggerAtMs!!.toDouble(), 100.0)
        assertEquals(1_000L, abrupt.durationMs)
        assertEquals(0L, abrupt.incomingStartMs)
        // A quiet song is not one long ending; an ending never analysed is not guessed at.
        assertEquals(1_000L, PulsePlanner.playOut(out { -36.0 }, 200.0, inc).durationMs)
        assertEquals(298_700L, PulsePlanner.playOut(out { -15.0 }, 300.0, inc).triggerAtMs)
        // The new song opens as recorded, not faded in.
        assertEquals(1f, MixStyles.shape(MixStyle.PLAY_OUT, 0f, 0.5, 0.1, 0.0).second.gain, 0f)
    }

    private fun nearestBeatMs(s: PulsePlanner.Side, t: Double) = s.pulse.beats[PulsePlanner.nearest(s.pulse.beats, t)] * 1000
}

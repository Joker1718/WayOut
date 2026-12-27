// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 the WayOut project
package app.wayout

import app.wayout.engine.Throttle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The throttle classifier over synthetic cumulative-byte samples:
 * a clean steady road, a burst-then-plateau limiter, wandering
 * congestion, an upload-clean asymmetry, and a road too slow to
 * judge. Samples are (timeMs, cumulativeMeasuredBytes), the exact
 * shape measureLoad collects.
 */
class ThrottleTest {

    /** Cumulative bytes growing at a constant [rateMbps] for [totalMs]. */
    private fun line(rateMbps: Double, totalMs: Long, stepMs: Long = 100): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        val bytesPerStep = rateMbps * 1e6 / 8.0 * stepMs / 1000.0
        var t = 0L
        var bytes = 0.0
        while (t <= totalMs) {
            out.add(t to bytes.toLong())
            t += stepMs
            bytes += bytesPerStep
        }
        return out
    }

    /** [burstMbps] for [burstMs], then a flat [plateauMbps] limiter to [totalMs]. */
    private fun burstThenFlat(
        burstMbps: Double,
        plateauMbps: Double,
        burstMs: Long,
        totalMs: Long,
        stepMs: Long = 100,
    ): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        val burstStep = burstMbps * 1e6 / 8.0 * stepMs / 1000.0
        val plateauStep = plateauMbps * 1e6 / 8.0 * stepMs / 1000.0
        var t = 0L
        var bytes = 0.0
        while (t <= totalMs) {
            out.add(t to bytes.toLong())
            t += stepMs
            bytes += if (t <= burstMs) burstStep else plateauStep
        }
        return out
    }

    /** Congestion: rates wander between 8 and 14 Mbps in 400 ms swings. */
    private fun wandering(totalMs: Long): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        var t = 0L
        var bytes = 0.0
        while (t <= totalMs) {
            out.add(t to bytes.toLong())
            val swing = if ((t / 400) % 2 == 0L) 8.0 else 14.0
            bytes += swing * 1e6 / 8.0 * 0.1
            t += 100
        }
        return out
    }

    @Test
    fun cleanSteadyRoadIsNotSuspected() {
        // 20 Mbps steady: burst equals the plateau, so the clamp never fires.
        val v = Throttle.analyze(
            line(20.0, 8000), line(5.0, 8000), 40.0, listOf(45.0, 48.0, 44.0),
        )
        assertTrue(v.downloadMeasured)
        assertTrue(v.uploadMeasured)
        assertFalse(v.downloadSuspected)
        assertFalse(v.uploadSuspected)
        // Evidence computed but far from the inflation trigger.
        assertTrue(v.latencyInflation < Throttle.LATENCY_INFLATION)
    }

    @Test
    fun burstThenPinnedPlateauIsSuspected() {
        // 0.8 s at 50 Mbps, then a flat 1 Mbps limiter: the token-bucket shape.
        val dl = burstThenFlat(50.0, 1.0, burstMs = 800, totalMs = 8000)
        val v = Throttle.analyze(dl, line(4.0, 8000), 30.0, listOf(35.0))
        assertTrue(v.downloadMeasured)
        assertTrue(v.downloadSuspected)
        assertFalse(v.uploadSuspected)
        assertTrue(v.downloadBurstMbps > v.downloadPlateauMbps * Throttle.CLAMP_RATIO)
    }

    @Test
    fun uploadThrottleIsReportedSeparately() {
        val ul = burstThenFlat(20.0, 0.5, burstMs = 600, totalMs = 8000)
        val v = Throttle.analyze(line(30.0, 8000), ul, 25.0, emptyList())
        assertFalse(v.downloadSuspected)
        assertTrue(v.uploadSuspected)
        assertTrue(v.uploadBurstMbps > v.uploadPlateauMbps * Throttle.CLAMP_RATIO)
        // No loaded probes and idle latency present: inflation stays 0.
        assertTrue(v.latencyInflation == 0.0)
    }

    @Test
    fun wanderingCongestionIsNotSuspected() {
        // Burst/plateau ratio stays far below the clamp ratio.
        val v = Throttle.analyze(wandering(8000), wandering(8000), 40.0, emptyList())
        assertTrue(v.downloadMeasured)
        assertFalse(v.downloadSuspected)
    }

    @Test
    fun tooLittleDataIsMeasuredFalseAndNeverSuspected() {
        // 0.2 Mbps for 8 s moves 200 KB, under the 2 MiB floor.
        val v = Throttle.analyze(line(0.2, 8000), line(0.1, 8000), 0.0, emptyList())
        assertFalse(v.downloadMeasured)
        assertFalse(v.uploadMeasured)
        assertFalse(v.anySuspected)
    }

    @Test
    fun emptySamplesNeverCrash() {
        val v = Throttle.analyze(emptyList(), emptyList(), 0.0, emptyList())
        assertFalse(v.anyMeasured)
        assertFalse(v.anySuspected)
    }
}

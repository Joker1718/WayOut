// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 the WayOut project
package app.wayout.engine

/**
 * DPI speed-throttle verdict from SpeedTest phase samples. Pure JVM
 * math over (timeMs, cumulativeMeasuredBytes) pairs, unit-testable
 * without Android and without a live road.
 *
 * One signature is claimed, the common rate-limiter shape:
 * an initial burst near line speed, then a sustained plateau
 * held near a fixed rate (token bucket / policer). Congestion
 * does not look like that: its burst and sustained medians sit
 * close together while rates wander. So the verdict fires only
 * on clamp (burst >> sustained median); a road capped at a
 * constant rate with no visible burst reads as a slow road —
 * one 8-second test cannot honestly separate that from a clean
 * slow line, and this file refuses to pretend otherwise.
 * Latency inflation under load (shaper queueing) is reported as
 * supporting evidence only, never a sole trigger: congestion
 * inflates latency too.
 *
 * Thresholds are calibrated by reason, not device proof; the
 * detector is report-only, so a wrong verdict costs a line of
 * text, never a connection change. Mitigation stays in the
 * user's hands (tap to switch exit) and reuses Engine.nextExit.
 */
object Throttle {
    /** Sliding-window width for per-bucket throughput samples. */
    const val BUCKET_MS = 500L

    /** Ramp fraction cut before the sustained window, mirrors SpeedTest.RAMP_UP. */
    const val RAMP_FRACTION = 0.3

    /** Burst at or above this multiple of the sustained median reads as clamped. */
    const val CLAMP_RATIO = 1.8

    /** Minimum sustained window length before any throttle claim. */
    const val MIN_SUSTAINED_MS = 3_000L

    /**
     * Absolute noise floor for a phase's measured bytes; the real
     * gates are time-based (MIN_SUSTAINED_MS/SAMPLES). A byte floor
     * of MiB size would hide exactly the heavy throttles this
     * detector exists for: 1 Mbps over an 8 s phase moves ~1 MB.
     */
    const val MIN_MEASURED_BYTES = 256L * 1024

    /** Minimum sustained per-bucket samples for the median to mean anything. */
    const val MIN_SUSTAINED_SAMPLES = 4

    /** Loaded-vs-idle latency ratio reported as evidence when at or above this. */
    const val LATENCY_INFLATION = 2.5

    /**
     * Evidence-first verdict: flags plus the numbers behind them.
     * [latencyInflation] is 0.0 when it cannot be computed (no idle
     * latency or no loaded probes); the UI treats 0 as absent.
     */
    data class Verdict(
        val downloadMeasured: Boolean,
        val uploadMeasured: Boolean,
        val downloadSuspected: Boolean,
        val uploadSuspected: Boolean,
        val downloadBurstMbps: Double,
        val downloadPlateauMbps: Double,
        val uploadBurstMbps: Double,
        val uploadPlateauMbps: Double,
        val latencyInflation: Double,
    ) {
        val anySuspected: Boolean get() = downloadSuspected || uploadSuspected
        val anyMeasured: Boolean get() = downloadMeasured || uploadMeasured
    }

    fun analyze(
        downloadSamples: List<Pair<Long, Long>>,
        uploadSamples: List<Pair<Long, Long>>,
        idleLatencyMs: Double,
        loadedLatenciesMs: List<Double>,
    ): Verdict {
        val download = classify(downloadSamples)
        val upload = classify(uploadSamples)
        val inflation = if (idleLatencyMs > 0 && loadedLatenciesMs.isNotEmpty()) {
            median(loadedLatenciesMs) / idleLatencyMs
        } else {
            0.0
        }
        return Verdict(
            downloadMeasured = download.measured,
            uploadMeasured = upload.measured,
            downloadSuspected = download.suspected,
            uploadSuspected = upload.suspected,
            downloadBurstMbps = download.burstMbps,
            downloadPlateauMbps = download.plateauMbps,
            uploadBurstMbps = upload.burstMbps,
            uploadPlateauMbps = upload.plateauMbps,
            latencyInflation = inflation,
        )
    }

    private data class Phase(
        val measured: Boolean,
        val suspected: Boolean,
        val burstMbps: Double,
        val plateauMbps: Double,
    )

    private fun classify(samples: List<Pair<Long, Long>>): Phase {
        if (samples.size < 2) return Phase(false, false, 0.0, 0.0)
        val totalMs = samples.last().first
        val totalBytes = samples.last().second
        if (totalMs <= 0 || totalBytes < MIN_MEASURED_BYTES) {
            return Phase(false, false, 0.0, 0.0)
        }
        val rates = bucketRatesMbps(samples)
        if (rates.isEmpty()) return Phase(false, false, 0.0, 0.0)
        val rampCutMs = (totalMs * RAMP_FRACTION).toLong()
        val burst = rates.filter { it.first < rampCutMs }.maxOfOrNull { it.second } ?: 0.0
        val sustained = rates.filter { it.first >= rampCutMs }.map { it.second }
        val sustainedMs = totalMs - rampCutMs
        if (sustained.size < MIN_SUSTAINED_SAMPLES || sustainedMs < MIN_SUSTAINED_MS) {
            return Phase(false, false, burst, 0.0)
        }
        val plateau = median(sustained)
        if (plateau <= 0.0) return Phase(false, false, burst, plateau)
        val clamped = burst >= plateau * CLAMP_RATIO
        return Phase(true, clamped, burst, plateau)
    }

    /**
     * Sliding [BUCKET_MS]-window rates, stepped at the sample interval.
     * Overlapping windows smooth the per-100ms jitter of the raw
     * cumulative counter; the clamp ratio absorbs the smoothing.
     * ken: linear scan; index by time when n > 10k measured.
     */
    private fun bucketRatesMbps(samples: List<Pair<Long, Long>>): List<Pair<Long, Double>> {
        val out = ArrayList<Pair<Long, Double>>()
        var j = 0
        for (i in samples.indices) {
            val startMs = samples[i].first
            val targetMs = startMs + BUCKET_MS
            while (j < samples.size && samples[j].first < targetMs) j++
            if (j >= samples.size) break
            val elapsedSec = (samples[j].first - startMs) / 1000.0
            if (elapsedSec <= 0.0) continue
            val bits = (samples[j].second - samples[i].second).coerceAtLeast(0L) * 8.0
            out.add(startMs to bits / elapsedSec / 1e6)
        }
        return out
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }
}

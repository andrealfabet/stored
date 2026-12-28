package io.github.andrealfabet.stored.benchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.traceprocessor.TraceProcessor

/**
 * Unlock without the KDF (REQ-33.2, spec 5 ADR-36): from the end of `stored.unlock.pinKdf` to the end of the first
 * frame the RenderThread starts drawing after `stored.unlock.open` is done. Same definition as the manual
 * measurement in `docs/perf/2026-12-21-vault-foundation-baseline.md`.
 */
@OptIn(ExperimentalMetricApi::class)
class UnlockToFrameMetric : TraceMetric() {
    override fun getMeasurements(
        captureInfo: CaptureInfo,
        traceSession: TraceProcessor.Session,
    ): List<Measurement> {
        val row = traceSession.query(query(captureInfo.targetPackageName)).single()
        val nanos = checkNotNull(row.nullableLong("nanos")) { "The trace has no unlock followed by a frame" }
        return listOf(Measurement("unlockToFrameMs", nanos / NANOS_PER_MILLI))
    }

    // The sections are async, so they sit on tracks of the process; frames sit on the RenderThread's track.
    private fun query(packageName: String) =
        """
        WITH section AS (
            SELECT slice.name AS name, slice.ts + slice.dur AS end_ts
            FROM slice
            JOIN process_track ON slice.track_id = process_track.id
            JOIN process USING (upid)
            WHERE process.name = '$packageName' AND slice.dur > 0
        ),
        opened AS (SELECT MAX(end_ts) AS ts FROM section WHERE name = '$OPEN'),
        frame AS (
            SELECT slice.ts AS ts, slice.ts + slice.dur AS end_ts
            FROM slice
            JOIN thread_track ON slice.track_id = thread_track.id
            JOIN thread USING (utid)
            JOIN process USING (upid)
            WHERE process.name = '$packageName' AND thread.name = 'RenderThread' AND slice.name GLOB 'DrawFrame*'
        )
        SELECT
            (SELECT end_ts FROM frame WHERE ts >= (SELECT ts FROM opened) ORDER BY ts LIMIT 1)
            - (SELECT MAX(end_ts) FROM section WHERE name = '$PIN_KDF') AS nanos
        """.trimIndent()

    companion object {
        /** Section names of `SessionManager` in `:app`. */
        const val PIN_KDF = "stored.unlock.pinKdf"
        const val OPEN = "stored.unlock.open"
        private const val NANOS_PER_MILLI = 1_000_000.0
    }
}
